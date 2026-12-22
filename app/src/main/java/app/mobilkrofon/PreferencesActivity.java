package app.mobilkrofon;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.Intent;
import android.provider.Settings;
import android.widget.Button;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Toolbar;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class PreferencesActivity extends Activity {
    private static final int BG = 0xff101112, INK = 0xfff6f5f0, ACCENT = 0xffff623d;
    private static final int DIM = 0xffb3b3b4, RULE = 0xff303133;
    private static final String[] SAVE = {"Ses + metin", "Yalnız ses", "Yalnız metin"};
    private static final String[] AUDIO = {"MP3", "WAV", "OGG", "M4A"};
    private static final String[] TEXT = {"TXT", "SRT", "VTT"};
    private SharedPreferences prefs;
    private LinearLayout body;
    private TextView captionHint;
    private Button bridge;
    private EditText dictionary;
    private final Runnable persistDictionary = () ->
            prefs.edit().putString("dictionary", dictionary.getText().toString()).apply();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = Take.prefs(this);
        LinearLayout page = column();
        page.setBackgroundColor(BG);
        page.setFocusableInTouchMode(true);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            page.setOnApplyWindowInsetsListener((view, insets) -> {
                var edges = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                return insets;
            });
        } else {
            page.setFitsSystemWindows(true);
        }
        Toolbar toolbar = new Toolbar(this);
        toolbar.setTitle("Ayarlar");
        toolbar.setTitleTextColor(INK);
        TypedValue up = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.homeAsUpIndicator, up, true);
        toolbar.setNavigationIcon(up.resourceId);
        toolbar.setNavigationContentDescription("Geri");
        toolbar.setNavigationOnClickListener(v -> finish());
        page.addView(toolbar, MATCH_PARENT, dp(60));

        ScrollView scroll = new ScrollView(this);
        scroll.setId(android.R.id.list);
        scroll.setVerticalScrollBarEnabled(false);
        body = column();
        body.setPadding(dp(22), 0, dp(22), dp(36));
        scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));

        heading("KAYIT");
        choice("Kaydedilecek içerik", "save", SAVE);
        choice("Ses biçimi", "audio", AUDIO);
        choice("Metin biçimi", "text", TEXT);
        body.addView(label("16 kHz · Mono\nSeçimler yeni kayıtlara uygulanır.", 13, DIM));
        heading("ÇEVRİMDIŞI DİKTE");
        choice("Model", "model", new String[]{BilingualStt.AUTO, BilingualStt.FAST});
        body.addView(label("Moonshine konuştuğun dili otomatik tanır. Yalnızca Türkçe için daha hafif SEDA’yı seçebilirsin.", 14, DIM));
        Switch captions = new Switch(this);
        captions.setText("Canlı altyazı");
        captions.setTextSize(17);
        captions.setTextColor(INK);
        captions.setMinHeight(dp(50));
        captions.setChecked(prefs.getBoolean("captions", true));
        captions.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("captions", checked).apply());
        body.addView(captions, MATCH_PARENT, WRAP_CONTENT);
        captionHint = label("", 14, DIM);
        updateCaptionHint();
        body.addView(captionHint);
        divider();
        heading("YÜZEN MİKROFON");
        if (Build.VERSION.SDK_INT >= 33) {
            bridge = new Button(this);
            bridge.setAllCaps(false);
            bridge.setTextSize(16);
            bridge.setTextColor(INK);
            bridge.setMinHeight(dp(52));
            action(bridge, v -> explainBridge(this));
            body.addView(bridge, MATCH_PARENT, WRAP_CONTENT);
            TextView hint = label("Önce yazı alanına dokun. Balonla konuşmayı başlatıp bitir. Balonla yaz açıksa metin imlece eklenir. Yalnız ses seçiliyse metin arşivlenmez.", 14, DIM);
            hint.setPadding(0, dp(8), 0, dp(8));
            body.addView(hint);
        }
        body.addView(label("Doğrudan yazma kapalıysa veya alan seçili değilse, arşivlenen metin panoya kopyalanır.", 14, DIM));
        heading("DÜZELTMELER");
        addDictionary();
        heading("MOBİLKROFON");
        Button info = new Button(this);
        info.setText("Bilgi ve lisanslar   ›");
        info.setTextSize(17);
        info.setAllCaps(false);
        info.setTextColor(INK);
        info.setPadding(dp(14), 0, dp(14), 0);
        info.setMinHeight(dp(56));
        info.setGravity(Gravity.CENTER_VERTICAL);
        action(info, v -> showNotices());
        body.addView(info, MATCH_PARENT, WRAP_CONTENT);
        setContentView(page);
    }

    @Override protected void onResume() {
        super.onResume();
        if (bridge != null) bridge.setText(DictationService.available()
                ? "Balonla yaz açık · Yönet" : "Balonla yaz’ı etkinleştir");
    }

    static void explainBridge(Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle("Balonla yaz")
                .setMessage("Android’in Erişilebilirlik ayarlarında “Mobilkrofon · Balonla yaz” hizmetini aç. Bu izin isteğe bağlıdır.\n\n"
                        + "Hizmet, balondan başlattığın dikte bitince seçili yazı alanına metin ekler. Seçili metin varsa değiştirir. Ekran içeriğini okumaz, tuşlarını izlemez ve mesaj göndermez.\n\n"
                        + "Parola alanlarına veya sonradan seçtiğin başka bir alana yazmaz. İzni aynı menüden kapatabilirsin.")
                .setPositiveButton("Erişilebilirliği aç", (dialog, which) -> {
                    try { activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    catch (android.content.ActivityNotFoundException unavailable) {
                        Toast.makeText(activity, "Ayarlar’dan Erişilebilirlik bölümünü aç.", Toast.LENGTH_LONG).show();
                    }
                }).setNegativeButton("Kapat", null).show();
    }

    private void choice(String title, String key, String[] options) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(dp(12),dp(8),dp(12),dp(8));
        row.addView(label(title, 17, INK), new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        TextView value = label(prefs.getString(key, options[0]), 16, ACCENT);
        value.setPadding(dp(12), 0, 0, 0);
        value.setMaxWidth(getResources().getDisplayMetrics().widthPixels / 2);
        row.addView(value);
        TextView arrow = label("›", 23, DIM);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.setPadding(dp(9),0,0,0);
        row.addView(arrow);
        action(row, v -> {
            String[] labels = options.clone();
            for (int i = 0; i < labels.length; i++) {
                labels[i] = switch (options[i]) {
                    case BilingualStt.AUTO -> "Türkçe + İngilizce · Moonshine Medium";
                    case BilingualStt.FAST -> "Türkçe · SEDA (hafif)";
                    case "MP3" -> "MP3 · 64 kbps";
                    case "WAV" -> "WAV · 16 bit PCM";
                    case "OGG" -> "OGG · Opus · 32 kbps";
                    case "M4A" -> "M4A · AAC · 48 kbps";
                    case "TXT" -> "TXT · Düz metin";
                    case "SRT" -> "SRT · Zaman kodlu altyazı";
                    case "VTT" -> "VTT · Web altyazısı";
                    default -> options[i];
                };
            }
            new AlertDialog.Builder(this).setTitle(title)
                    .setSingleChoiceItems(labels, Arrays.asList(options).indexOf(value.getText()),
                            (dialog, index) -> {
                                prefs.edit().putString(key, options[index]).apply();
                                value.setText(options[index]);
                                updateCaptionHint();
                                dialog.dismiss();
                            })
                    .setNegativeButton("Vazgeç", null).show();
        });
        var params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.bottomMargin = dp(8);
        body.addView(row, params);
    }

    private void updateCaptionHint() {
        captionHint.setText("Yalnız ses".equals(prefs.getString("save", SAVE[0]))
                ? "Altyazı açık olsa bile yalnızca ses kaydedilir. Metin saklanmaz."
                : "Konuşurken metni ekranda gösterir. Kapatsan da metin kaydedilir.");
    }

    private void addDictionary() {
        body.addView(label("Kişisel sözlük", 17, INK));
        TextView how = label("Her satıra yanlış=doğru biçiminde bir düzeltme yaz.", 14, DIM);
        how.setPadding(0, dp(6), 0, dp(10));
        body.addView(how);
        dictionary = new EditText(this);
        dictionary.setId(android.R.id.edit);
        dictionary.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        dictionary.setGravity(Gravity.START | Gravity.TOP);
        dictionary.setMinLines(3);
        dictionary.setTextSize(16);
        dictionary.setTextColor(INK);
        dictionary.setHintTextColor(0xff98999c);
        dictionary.setHint("git hap=GitHub\nmobil krofon=Mobilkrofon");
        dictionary.setText(prefs.getString("dictionary", ""));
        body.addView(dictionary, MATCH_PARENT, WRAP_CONTENT);
        TextView feedback = label("", 13, DIM);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(feedback);
        dictionary.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                dictionary.removeCallbacks(persistDictionary);
                dictionary.postDelayed(persistDictionary, 400);
                validateRules(s.toString(), feedback);
            }
        });
        validateRules(dictionary.getText().toString(), feedback);
    }

    private void validateRules(String value, TextView feedback) {
        String[] lines = value.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().isEmpty()) continue;
            String[] pair = lines[i].split("=", 2);
            if (pair.length < 2 || pair[0].trim().isEmpty() || pair[1].trim().isEmpty()) {
                feedback.setTextColor(ACCENT);
                feedback.setText((i + 1) + ". satır uygulanmaz. Örnek: git hap=GitHub");
                return;
            }
        }
        feedback.setTextColor(DIM);
        feedback.setText("Değişiklikler otomatik kaydedilir.");
    }

    @Override protected void onPause() {
        dictionary.removeCallbacks(persistDictionary);
        persistDictionary.run();
        super.onPause();
    }

    private void showNotices() {
        List<String> paths = new ArrayList<>();
        paths.add("seda/NOTICE.txt");
        paths.add("seda/LICENSE-sherpa-onnx.txt");
        paths.add("seda/LICENSE-onnxruntime.txt");
        paths.add("moonshine/NOTICE.txt");
        paths.add("moonshine/MIT.txt");
        paths.add("moonshine/LICENSE-silero.txt");
        try {
            String[] licenses = getAssets().list("licenses");
            if (licenses != null) {
                for (String name : licenses) paths.add("licenses/" + name);
            }
        } catch (IOException error) {
            Toast.makeText(this, "Ek lisanslar okunamadı.", Toast.LENGTH_SHORT).show();
        }
        String[] labels = paths.stream().map(p -> p.substring(p.indexOf('/') + 1)
                .replaceFirst("\\.(txt|md)$", "").replace('_', ' ')).toArray(String[]::new);
        labels[0] = "SEDA v0.2 · CC BY-SA 4.0";
        labels[3] = "QiTV Moonshine Medium · CC BY 4.0";
        labels[4] = "Moonshine · MIT";
        labels[5] = "Silero VAD · MIT";
        for (int i = 6; i < labels.length; i++) {
            if (labels[i].equals("LAME-COPYING")) labels[i] = "LAME · Lisans metni";
            if (labels[i].equals("LAME")) labels[i] = "LAME · MP3 kodlayıcı";
        }
        labels[1] = "sherpa-onnx · Apache 2.0";
        labels[2] = "ONNX Runtime · MIT";
        LinearLayout about = column();
        about.setPadding(dp(24), dp(20), dp(24), dp(12));
        about.addView(label("Mobilkrofon", 21, INK));
        TextView description = label("Ses kaydı ve Türkçe / İngilizce dikte. Konuşma, internet bağlantısı "
                + "gerektirmeden bu cihazda metne dönüştürülür.", 14, DIM);
        description.setPadding(0, dp(8), 0, dp(14));
        about.addView(description);
        about.addView(label("LİSANSLAR", 12, ACCENT));
        new AlertDialog.Builder(this)
                .setCustomTitle(about)
                .setItems(labels, (dialog, index) -> showLicense(paths.get(index), labels[index]))
                .setNegativeButton("Kapat", null).show();
    }

    private void showLicense(String path, String title) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getAssets().open(path), StandardCharsets.UTF_8))) {
            StringBuilder text = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) text.append(line).append('\n');
            TextView content = label(text.toString().trim(), 14, INK);
            content.setPadding(dp(22), dp(12), dp(22), dp(12));
            content.setTextIsSelectable(true);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(content);
            new AlertDialog.Builder(this).setTitle(title).setView(scroll)
                    .setPositiveButton("Kapat", null)
                    .setNegativeButton("Lisanslar", (d, i) -> showNotices()).show();
        } catch (IOException error) {
            Toast.makeText(this, "Lisans metni okunamadı.", Toast.LENGTH_SHORT).show();
        }
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private void heading(String title) {
        TextView heading = label(title, 12, ACCENT);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setLetterSpacing(0.12f);
        heading.setAccessibilityHeading(true);
        heading.setPadding(0, dp(24), 0, dp(6));
        body.addView(heading);
    }

    private void divider() {
        View line = new View(this);
        line.setBackgroundColor(RULE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, dp(1));
        params.bottomMargin = dp(12);
        body.addView(line, params);
    }

    private TextView label(CharSequence value, int size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setLineSpacing(dp(2), 1);
        return text;
    }

    private void action(View view, View.OnClickListener click) {
        ActionStyle.apply(view);
        view.setStateListAnimator(null);
        view.setElevation(0);
        view.setFocusable(true);
        view.setOnClickListener(click);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
