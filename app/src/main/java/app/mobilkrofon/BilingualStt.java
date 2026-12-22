package app.mobilkrofon;

import android.content.Context;
import android.content.res.AssetManager;

import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.Vad;
import com.k2fsa.sherpa.onnx.VadModelConfig;
import java.io.IOException;

final class BilingualStt {
    static final String FAST = "Türkçe";
    static final String AUTO = "Türkçe + İngilizce";

    static SpeechEngine open(Context context, boolean fast) throws Exception {
        if (fast) return new OfflineStt(context);
        AssetManager assets = context.getAssets();
        for (String name : new String[]{"encoder.onnx", "decoder.onnx", "tokens.txt", "silero.onnx"}) {
            try (var file = assets.open("moonshine/" + name)) {
                if (file.read() < 0) throw new IOException("Empty model asset: " + name);
            }
        }

        OfflineRecognizerConfig config = new OfflineRecognizerConfig();
        var model = config.getModelConfig();
        model.setNumThreads(2);
        model.setProvider("cpu");
        model.setTokens("moonshine/tokens.txt");
        model.getMoonshine().setEncoder("moonshine/encoder.onnx");
        model.getMoonshine().setMergedDecoder("moonshine/decoder.onnx");

        VadModelConfig detector = new VadModelConfig();
        detector.setSampleRate(16000);
        detector.setNumThreads(1);
        var silero = detector.getSileroVadModelConfig();
        silero.setModel("moonshine/silero.onnx");
        silero.setWindowSize(512);
        silero.setThreshold(0.45f);
        silero.setMinSpeechDuration(0.16f);
        silero.setMinSilenceDuration(0.50f);
        silero.setMaxSpeechDuration(7.5f);
        Vad vad = new Vad(assets, detector);
        try {
            return new MoonshineSession(vad, new OfflineRecognizer(assets, config));
        } catch (RuntimeException | Error error) {
            vad.release();
            throw error;
        }
    }
}
