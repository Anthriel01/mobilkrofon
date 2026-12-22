package app.mobilkrofon;

import android.content.Context;
import android.content.res.AssetManager;

import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

import java.io.IOException;
import java.io.InputStream;

/** One recording per instance. Construct, feed, finish and close on the same worker. */
public final class OfflineStt implements SpeechEngine {
    private static final int RATE = 16_000;
    private static final String ENCODER = "seda/encoder.int8.onnx";
    private static final String DECODER = "seda/decoder.onnx";
    private static final String JOINER = "seda/joiner.int8.onnx";
    private static final String TOKENS = "seda/tokens.txt";

    private final OnlineRecognizer recognizer;
    private final OnlineStream stream;
    private float[] pcm = new float[0];
    private String previous = "";
    private String text = "";
    private boolean finished;
    private boolean closed;

    public OfflineStt(Context context) throws Exception {
        AssetManager assets = context.getAssets();
        // Fail before entering native code on builds missing model files.
        for (String path : new String[] {ENCODER, DECODER, JOINER, TOKENS}) {
            try (InputStream input = assets.open(path)) {
                if (input.read() < 0) throw new IOException("Empty model asset: " + path);
            }
        }

        OnlineRecognizerConfig config = new OnlineRecognizerConfig();
        config.getFeatConfig().setSampleRate(RATE);
        config.getFeatConfig().setFeatureDim(80);
        config.setDecodingMethod("greedy_search");
        config.setEnableEndpoint(true);
        config.getEndpointConfig().getRule2().setMinTrailingSilence(1.2f);

        OnlineModelConfig model = config.getModelConfig();
        model.setModelType("zipformer2");
        model.setProvider("cpu");
        model.setNumThreads(1);
        model.setTokens(TOKENS);
        OnlineTransducerModelConfig transducer = model.getTransducer();
        transducer.setEncoder(ENCODER);
        transducer.setDecoder(DECODER);
        transducer.setJoiner(JOINER);

        recognizer = new OnlineRecognizer(assets, config);
        try {
            stream = recognizer.createStream("");
            if (stream.getPtr() == 0) throw new IOException("Cannot create SEDA stream");
        } catch (IOException | RuntimeException | Error failure) {
            recognizer.release();
            throw failure;
        }
    }

    /** Accept signed 16-bit mono PCM at 16 kHz and return the entire current transcript. */
    @Override public String accept(short[] samples, int count, boolean preview) {
        if (closed || finished) throw new IllegalStateException("Recording has ended");
        if (count < 0 || count > samples.length) throw new IllegalArgumentException("count");
        if (count == 0) return text;
        if (pcm.length != count) pcm = new float[count];
        for (int i = 0; i < count; i++) pcm[i] = samples[i] / 32768f;
        stream.acceptWaveform(pcm, RATE);
        return decode();
    }

    private String decode() {
        while (recognizer.isReady(stream)) {
            recognizer.decode(stream);
            String segment = recognizer.getResult(stream).getText().trim();
            text = segment.isEmpty() ? previous
                    : previous.isEmpty() ? segment : previous + " " + segment;
            if (recognizer.isEndpoint(stream)) {
                previous = text;
                recognizer.reset(stream);
            }
        }
        return text;
    }

    public String finish() {
        if (finished) return text;
        if (closed) throw new IllegalStateException("Recognizer is closed");
        finished = true;
        // seda-v0.2 c32 needs 900 ms for the final chunk and right context.
        // These samples only enter the recognizer, never the saved recording.
        stream.acceptWaveform(new float[RATE * 9 / 10], RATE);
        stream.inputFinished();
        return decode();
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        try {
            stream.release();
        } finally {
            recognizer.release();
        }
    }
}
