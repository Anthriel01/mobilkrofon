package app.mobilkrofon;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Blocking file conversions. The recorder's interchange format is mono s16le, 16 kHz. */
public final class AudioFiles {
    private static final int RATE = 16_000;
    private static final int EOS = MediaCodec.BUFFER_FLAG_END_OF_STREAM;
    private AudioFiles() {}

    public static void encode(File pcm, File dest, String format) throws Exception {
        if (pcm.length() < 2 || (pcm.length() & 1) != 0) throw new IOException("Eksik ses kaydı.");
        if (pcm.getCanonicalFile().equals(dest.getCanonicalFile())) throw new IOException("Kaynak ve hedef aynı.");
        writeSafely(dest, output -> {
            switch (format) {
                case "WAV" -> wav(pcm, output);
                case "MP3" -> mp3(pcm, output);
                case "M4A", "OGG" -> compressed(pcm, output, format.equals("OGG"));
                default -> throw new IOException("Bilinmeyen kayıt biçimi.");
            }
        });
    }

    public static void decode(Context context, Uri uri, File pcm) throws Exception {
        writeSafely(pcm, output -> {
            MediaExtractor extractor = new MediaExtractor();
            File copy = null;
            try {
                try {
                    extractor.setDataSource(context, uri, null);
                } catch (IOException | IllegalArgumentException unavailable) {
                    // Some providers return a pipe instead of a seekable descriptor.
                    extractor.release();
                    extractor = new MediaExtractor();
                    copy = File.createTempFile("import-", ".tmp", context.getCacheDir());
                    try (InputStream src = context.getContentResolver().openInputStream(uri);
                         FileOutputStream out = new FileOutputStream(copy)) {
                        if (src == null) throw new IOException("Ses dosyası açılamadı.");
                        copyStream(src, out);
                    }
                    extractor.setDataSource(copy.getPath());
                }
                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    MediaFormat format = extractor.getTrackFormat(i);
                    String mime = format.getString(MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) {
                        extractor.selectTrack(i);
                        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(output), 65536)) {
                            decodeTrack(extractor, mime, format, new MonoWriter(out));
                        }
                        return;
                    }
                }
                throw new IOException("Dosyada okunabilir ses bulunamadı.");
            } finally {
                extractor.release();
                if (copy != null) copy.delete();
            }
        });
    }

    private interface Writer { void write(File output) throws Exception; }

    // An interrupted conversion never replaces an older successful export.
    private static void writeSafely(File dest, Writer writer) throws Exception {
        File temp = File.createTempFile("audio-", ".part", dest.getAbsoluteFile().getParentFile());
        try {
            writer.write(temp);
            if (temp.length() == 0) throw new IOException("Ses verisi alınamadı.");
            Files.move(temp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } finally {
            temp.delete();
        }
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) != -1; ) {
            checkCancelled();
            out.write(buffer, 0, n);
        }
    }

    private static void checkCancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("İşlem iptal edildi.");
    }

    private static void wav(File pcm, File output) throws IOException {
        long n = pcm.length();
        if (n > 0xffff_ffffL - 36) throw new IOException("WAV için kayıt 4 GB sınırını aşıyor.");
        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(0x46464952).putInt((int) (n + 36)).putInt(0x45564157); // RIFF, WAVE
        header.putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1); // fmt, PCM, mono
        header.putInt(RATE).putInt(2 * RATE).putShort((short) 2).putShort((short) 16);
        header.putInt(0x61746164).putInt((int) n); // data
        try (FileInputStream in = new FileInputStream(pcm);
             FileOutputStream out = new FileOutputStream(output)) {
            out.write(header.array());
            copyStream(in, out);
        }
    }

    private static native boolean encodeMp3(int inFd, int outFd);

    private static void mp3(File pcm, File output) throws IOException {
        try (ParcelFileDescriptor in = ParcelFileDescriptor.open(pcm, ParcelFileDescriptor.MODE_READ_ONLY);
             ParcelFileDescriptor out = ParcelFileDescriptor.open(output, ParcelFileDescriptor.MODE_READ_WRITE)) {
            System.loadLibrary("mobilkrofon_mp3");
            if (!encodeMp3(in.getFd(), out.getFd())) throw new IOException("MP3 kaydı tamamlanamadı.");
        } catch (UnsatisfiedLinkError error) {
            throw new IOException("MP3 kodlayıcı yüklenemedi.", error);
        }
    }

    private static void compressed(File pcm, File output, boolean opus) throws Exception {
        String mime = opus ? MediaFormat.MIMETYPE_AUDIO_OPUS : MediaFormat.MIMETYPE_AUDIO_AAC;
        // AAC-LC adds priming and padding in fixed 1024-sample blocks.
        // Use 32 kHz for AAC to halve the time occupied by each block.
        MediaFormat format = MediaFormat.createAudioFormat(mime, opus ? RATE : RATE*2, 1);
        format.setInteger(MediaFormat.KEY_BIT_RATE, opus ? 32000 : 48000);
        if (!opus) format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        int container = opus ? MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG : MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4;
        try (FileInputStream in = new FileInputStream(pcm)) {
            MediaMuxer muxer = new MediaMuxer(output.getPath(), container);
            try {
                class Encoder implements Pump {
                    final byte[] frame = new byte[opus ? 640 : 1024];
                    int previous;
                    long samples;
                    int track = -1;
                    boolean written;

                    public long read(ByteBuffer dst) throws IOException {
                        int n = in.read(frame, 0, Math.min(frame.length, opus ? dst.remaining() : dst.remaining()/2));
                        if (n < 0) return -1;
                        if ((n & 1) != 0 || n == 0) throw new IOException("Eksik PCM örneği.");
                        long timeUs = samples * 1_000_000L / RATE;
                        samples += n / 2;
                        if(opus)dst.put(frame,0,n);
                        else {
                            dst.order(ByteOrder.LITTLE_ENDIAN);
                            for(int i=0;i<n;i+=2){
                                int sample=(frame[i]&255)|(frame[i+1]<<8);
                                dst.putShort((short)((previous+sample)/2));
                                dst.putShort((short)sample);
                                previous=sample;
                            }
                        }
                        return timeUs;
                    }

                    public void format(MediaFormat encoded) {
                        track = muxer.addTrack(encoded);
                        muxer.start();
                    }

                    public void write(ByteBuffer data, MediaCodec.BufferInfo info) {
                        info.presentationTimeUs = Math.max(0L, info.presentationTimeUs);
                        muxer.writeSampleData(track, data, info);
                        written = true;
                    }
                }
                Encoder encoder = new Encoder();
                runCodec(MediaCodec.createEncoderByType(mime), format, MediaCodec.CONFIGURE_FLAG_ENCODE, encoder);
                if (!encoder.written) throw new IOException("Kodlayıcı ses üretmedi.");
                muxer.stop();
            } finally {
                muxer.release();
            }
        }
    }

    private static void decodeTrack(MediaExtractor extractor, String mime, MediaFormat format, MonoWriter sink)
            throws Exception {
        if (MediaFormat.MIMETYPE_AUDIO_RAW.equals(mime)) {
            sink.format(format);
            int capacity = Math.max(65536, Math.min(1048576, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 0)));
            ByteBuffer buf = ByteBuffer.allocateDirect(capacity);
            while (true) {
                checkCancelled();
                buf.clear();
                int count = extractor.readSampleData(buf, 0);
                if (count < 0) break;
                buf.position(0).limit(count);
                sink.accept(buf);
                if (!extractor.advance()) break;
            }
        } else {
            runCodec(MediaCodec.createDecoderByType(mime), format, 0, new Pump() {
                public long read(ByteBuffer dst) {
                    int size = extractor.readSampleData(dst, 0);
                    if (size < 0) return -1;
                    long pts = Math.max(0L, extractor.getSampleTime());
                    dst.position(size);
                    extractor.advance();
                    return pts;
                }

                public void format(MediaFormat decoded) throws IOException { sink.format(decoded); }
                public void write(ByteBuffer data, MediaCodec.BufferInfo info) throws IOException { sink.accept(data); }
            });
        }
        sink.finish();
    }

    private interface Pump {
        /** Fills dst up to its position. Returns a timestamp in microseconds or -1 at EOF. */
        long read(ByteBuffer dst) throws IOException;
        void format(MediaFormat format) throws IOException;
        void write(ByteBuffer data, MediaCodec.BufferInfo info) throws IOException;
    }

    private static void runCodec(MediaCodec codec, MediaFormat format, int flags, Pump pump) throws IOException {
        try {
            codec.configure(format, null, null, flags);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            long lastProgress = SystemClock.elapsedRealtime();
            long lastPts = 0;
            while (true) {
                checkCancelled();
                boolean sent = false;
                if (!inputDone) {
                    int index = codec.dequeueInputBuffer(1000);
                    if (index >= 0) {
                        ByteBuffer buffer = codec.getInputBuffer(index);
                        buffer.clear();
                        long pts = pump.read(buffer);
                        inputDone = pts < 0;
                        if (!inputDone) lastPts = pts;
                        codec.queueInputBuffer(index, 0, inputDone ? 0 : buffer.position(), lastPts, inputDone ? EOS : 0);
                        sent = true;
                    }
                }
                int index = codec.dequeueOutputBuffer(info, sent ? 0 : 10000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    pump.format(codec.getOutputFormat());
                } else if (index >= 0) {
                    try {
                        if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            ByteBuffer data = codec.getOutputBuffer(index);
                            data.position(info.offset).limit(info.offset + info.size);
                            pump.write(data, info);
                        }
                    } finally {
                        codec.releaseOutputBuffer(index, false);
                    }
                    if ((info.flags & EOS) != 0) return;
                }
                long now = SystemClock.elapsedRealtime();
                if (sent || index != MediaCodec.INFO_TRY_AGAIN_LATER) lastProgress = now;
                if (now - lastProgress > 15000) throw new IOException("Ses dönüştürme zaman aşımına uğradı.");
            }
        } finally {
            codec.release();
        }
    }

    /** Streaming channel mix and area resampling. Keep fractional samples across codec buffers. */
    private static final class MonoWriter {
        private final OutputStream out;
        private int rate, channels, encoding, phase;
        private long sum;

        MonoWriter(OutputStream out) { this.out = out; }

        void format(MediaFormat format) throws IOException {
            finish();
            rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            encoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            if (rate < 1000 || rate > 768000 || channels < 1 || channels > 32) {
                throw new IOException("Geçersiz ses örnekleme biçimi.");
            }
        }

        void accept(ByteBuffer data) throws IOException {
            data.order(ByteOrder.LITTLE_ENDIAN);
            int width = switch (encoding) {
                case AudioFormat.ENCODING_PCM_8BIT -> 1;
                case AudioFormat.ENCODING_PCM_16BIT -> 2;
                case AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3;
                case AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4;
                default -> throw new IOException("Desteklenmeyen PCM türü.");
            };
            if (channels <= 0 || data.remaining() % (channels * width) != 0) {
                throw new IOException("Ses verisi eksik.");
            }
            while (data.hasRemaining()) {
                int total = 0;
                for (int c = 0; c < channels; c++) {
                    total += switch (encoding) {
                        case AudioFormat.ENCODING_PCM_8BIT -> ((data.get() & 255) - 128) << 8;
                        case AudioFormat.ENCODING_PCM_16BIT -> data.getShort();
                        case AudioFormat.ENCODING_PCM_24BIT_PACKED -> { data.get(); yield data.getShort(); }
                        case AudioFormat.ENCODING_PCM_32BIT -> data.getInt() >> 16;
                        case AudioFormat.ENCODING_PCM_FLOAT ->
                                Math.max(-32768, Math.min(32767, Math.round(data.getFloat() * 32768)));
                        default -> throw new AssertionError();
                    };
                }
                int mono = total / channels;
                int pending = RATE;
                while (pending > 0) {
                    int span = Math.min(rate - phase, pending);
                    sum += (long) mono * span;
                    phase += span;
                    pending -= span;
                    if (phase == rate) finish();
                }
            }
        }

        void finish() throws IOException {
            if (phase == 0) return;
            int sample = (int) (sum / phase);
            out.write(sample & 255);
            out.write((sample >>> 8) & 255);
            sum = 0;
            phase = 0;
        }
    }
}
