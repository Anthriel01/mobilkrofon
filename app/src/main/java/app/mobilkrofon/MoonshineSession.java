package app.mobilkrofon;

import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.Vad;
import java.util.Arrays;

/** One bounded, revisable phrase at a time. Only VAD endpoints become permanent. */
final class MoonshineSession implements SpeechEngine {
    private static final int RATE = 16000;
    private static final int LEAD = RATE / 3;
    private static final int MAX = RATE * 12;
    private final Vad vad;
    private final OfflineRecognizer recognizer;
    private final float[] window = new float[MAX];
    private float[] frame = new float[0];
    private int length, nextPreview = RATE * 3 / 2;
    private String stable = "", live = "";
    private boolean finished, closed;

    MoonshineSession(Vad vad, OfflineRecognizer recognizer) {
        this.vad = vad;
        this.recognizer = recognizer;
    }

    @Override public String accept(short[] samples, int count, boolean preview) {
        if (closed || finished) throw new IllegalStateException("Recording has ended");
        if (count < 0 || count > samples.length || count > RATE) throw new IllegalArgumentException("count");
        if (count == 0) return live;
        if (frame.length != count) frame = new float[count];
        for (int i = 0; i < count; i++) frame[i] = samples[i] / 32768f;
        if (length + count > MAX) {
            // Silero prefers a short pause after 7.5s. Force a boundary for unbroken speech.
            vad.flush();
            drain();
            length = 0;
        }
        System.arraycopy(frame, 0, window, length, count);
        length += count;
        vad.acceptWaveform(frame);
        drain();
        if (!vad.isSpeechDetected()) {
            if (length > LEAD) {
                System.arraycopy(window, length - LEAD, window, 0, LEAD);
                length = LEAD;
            }
        } else if (preview && length >= nextPreview) {
            live = append(decode(Arrays.copyOf(window, length)));
            // Increasing intervals limit repeated decoding of long phrases.
            nextPreview = length + (length < 4 * RATE ? RATE * 3 / 2 : RATE * 3);
        }
        return live;
    }

    private void drain() {
        while (!vad.empty()) {
            float[] samples = vad.front().getSamples();
            vad.pop();
            stable = append(decode(samples));
            live = stable;
            length = 0;
            nextPreview = RATE * 3 / 2;
        }
    }

    private String append(String phrase) {
        return phrase.isEmpty() ? stable : stable.isEmpty() ? phrase : stable + " " + phrase;
    }

    private String decode(float[] speech) {
        if (speech.length == 0) return "";
        OfflineStream stream = recognizer.createStream();
        try {
            if (stream.getPtr() == 0) throw new IllegalStateException("Cannot create Moonshine stream");
            // Moonshine reshapes PCM into 80-sample frames. VAD boundaries can land
            // anywhere, including the final partial frame when the user taps stop.
            // Leave a short trailing silence for the last syllable.
            int aligned = (speech.length + 79) / 80 * 80 + RATE * 16 / 100;
            stream.acceptWaveform(Arrays.copyOf(speech, aligned), RATE);
            recognizer.decode(stream);
            return recognizer.getResult(stream).getText().trim();
        } finally {
            stream.release();
        }
    }

    @Override public String finish() {
        if (closed) throw new IllegalStateException("Recognizer is closed");
        if (!finished) {
            finished = true;
            vad.flush();
            drain();
        }
        return stable;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        try { vad.release(); } finally { recognizer.release(); }
    }
}
