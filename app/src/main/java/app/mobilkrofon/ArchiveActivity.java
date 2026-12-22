package app.mobilkrofon;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.webkit.MimeTypeMap;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ArchiveActivity extends Activity {
    private static final int BG = 0xff101112, FG = 0xfff6f5f0, ACCENT = 0xffff623d,
            MUTED = 0xffb4b4b1, RULE = 0xff303133;
    private static final int DANGER = 0xffffaaa2;
    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final int EXPORT = 41;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ArrayList<Entry> records = new ArrayList<>(), results = new ArrayList<>();
    private LinearLayout root;
    private EditText search;
    private TextView status, play, elapsed;
    private SeekBar timeline;
    private Entry selected;
    private String folder, query = "";
    private boolean exportingText, seeking, prepared;
    private MediaPlayer player;
    private int pendingPosition;

    private static final class Entry {
        final File dir, audio, text;
        final JSONObject json;
        final String title, transcript, haystack, date;
        final long created, duration;

        Entry(File dir) throws Exception {
            this.dir = dir;
            json = new JSONObject(new String(Files.readAllBytes(new File(dir, "record.json").toPath()),
                    java.nio.charset.StandardCharsets.UTF_8));
            created = json.optLong("created", dir.lastModified());
            duration = Math.max(0, json.optLong("duration"));
            date = new SimpleDateFormat("d MMM yyyy  ·  HH:mm", TR).format(new Date(created));
            title = json.optString("title", date);
            transcript = json.optString("transcript").trim();
            haystack = Transcript.searchKey(title + "\n" + transcript);
            audio = localFile("audio");
            text = localFile("text");
        }

        private File localFile(String key) throws IOException {
            String name = json.optString(key);
            if (name.isEmpty() || !new File(name).getName().equals(name)) return null;
            File file = new File(dir, name);
            return file.isFile() && !Files.isSymbolicLink(file.toPath()) ? file : null;
        }

        String exportName(File file) {
            int dot = file.getName().lastIndexOf('.');
            return title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_") +
                    (dot < 0 ? "" : file.getName().substring(dot));
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        folder = getIntent().getStringExtra("folder");
        if (state != null) {
            exportingText = state.getBoolean("exportText");
            pendingPosition = state.getInt("position");
            query = state.getString("query", "");
        } else {
            String initial = getIntent().getStringExtra("query");
            if (initial != null) query = initial;
            pendingPosition = -1;
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        root = column();
        root.setBackgroundColor(BG);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets s = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(s.left + dp(20), s.top + dp(8), s.right + dp(20), s.bottom + dp(8));
            return insets;
        });
        setContentView(root);
        LinearLayout head = row();
        head.addView(action("←  Geri", v -> finish()));
        TextView heading = label(folder == null ? "Kayıtlar" : "Kayıt", 22, FG);
        heading.setAccessibilityHeading(true);
        heading.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        head.addView(heading, weight());
        root.addView(head);
        if (folder == null) buildList();
        else load();
    }

    private void buildList() {
        search = input("Başlıkta veya metinde ara");
        icon(search, android.R.drawable.ic_menu_search, MUTED);
        search.setText(query);
        root.addView(search);
        status = label("Yükleniyor…", 14, MUTED);
        status.setPadding(0, dp(12), 0, 0);
        root.addView(status);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, index, id) -> {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
            startActivity(new Intent(ArchiveActivity.this, ArchiveActivity.class)
                    .putExtra("folder", results.get(index).dir.getName()).putExtra("query", query));
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                query = Transcript.searchKey(s.toString().trim());
                filter();
                list.setSelection(0);
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (folder == null) load();
    }

    private void load() {
        io.execute(() -> {
            ArrayList<Entry> entries = new ArrayList<>();
            File base = new File(getFilesDir(), "recordings");
            File[] dirs = base.listFiles(File::isDirectory);
            if (dirs != null) for (File dir : dirs) {
                if (folder != null && !folder.equals(dir.getName())) continue;
                try {
                    if (!Files.isSymbolicLink(dir.toPath())) entries.add(new Entry(dir));
                } catch (Exception ignored) { /* Skip incomplete recordings. */ }
            }
            entries.sort((a, b) -> Long.compare(b.created, a.created));
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (folder == null) {
                    records.clear();
                    records.addAll(entries);
                    filter();
                } else if (entries.isEmpty()) {
                    toast("Kayıt açılamadı");
                    finish();
                } else {
                    selected = entries.get(0);
                    buildDetail(selected);
                }
            });
        });
    }

    private void filter() {
        results.clear();
        for (Entry e : records) if (e.haystack.contains(query)) results.add(e);
        status.setText(records.isEmpty() ? "Henüz kayıt yok" : results.isEmpty()
                ? "Eşleşme bulunamadı" : results.size() + " kayıt");
        adapter.notifyDataSetChanged();
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        public int getCount() { return results.size(); }
        public Entry getItem(int p) { return results.get(p); }
        public long getItemId(int p) { return p; }
        public View getView(int p, View view, ViewGroup parent) {
            LinearLayout cell = (LinearLayout) view;
            if (cell == null) {
                cell = column();
                LinearLayout line = row();
                LinearLayout item = column();
                line.addView(item, weight());
                TextView chevron = label("›", 24, MUTED);
                chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                chevron.setPadding(dp(12), dp(16), 0, 0);
                line.addView(chevron);
                cell.addView(line);
                cell.setTag(item);
                item.addView(label("", 18, FG));
                item.addView(label("", 14, MUTED));
                item.addView(label("", 14, ACCENT));
                for (int i = 0; i < 3; i++) {
                    TextView t = (TextView) item.getChildAt(i);
                    t.setSingleLine();
                    t.setEllipsize(TextUtils.TruncateAt.END);
                    t.setPadding(0, dp(i == 0 ? 16 : 5), 0, 0);
                }
                divider(cell);
            }
            LinearLayout item = (LinearLayout) cell.getTag();
            Entry e = getItem(p);
            ((TextView) item.getChildAt(0)).setText(e.title);
            ((TextView) item.getChildAt(1)).setText(e.date + "   ·   " + time(e.duration));
            TextView snippet = (TextView) item.getChildAt(2);
            int hit = query.isEmpty() ? -1 : Transcript.searchKey(e.transcript).indexOf(query);
            snippet.setVisibility(hit < 0 ? View.GONE : View.VISIBLE);
            if (hit >= 0) snippet.setText((hit > 16 ? "…" : "")
                    + e.transcript.substring(Math.max(0, hit - 16), Math.min(hit + 70, e.transcript.length())));
            return cell;
        }
    };

    private void buildDetail(Entry e) {
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = column();
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView title = label(e.title, 25, FG);
        title.setAccessibilityHeading(true);
        title.setPadding(0, dp(16), 0, dp(6));
        body.addView(title);
        body.addView(label(e.date, 14, MUTED));
        TextView rename = action("Yeniden adlandır", v -> rename(selected, title));
        icon(rename, android.R.drawable.ic_menu_edit, FG);
        TextView delete = action("Sil", v -> confirmDelete(selected), 0xff351e1e, 0xffa85551, DANGER);
        icon(delete, android.R.drawable.ic_menu_delete, DANGER);
        actionPair(body, "Kayıt işlemleri", rename, delete, false);
        if (e.audio != null) {
            divider(body);
            timeline = new SeekBar(this);
            timeline.setMax(toInt(e.duration));
            timeline.setMinimumHeight(dp(48));
            timeline.setContentDescription("Kayıtta ilerle");
            timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onStartTrackingTouch(SeekBar b) { seeking = true; }
                public void onStopTrackingTouch(SeekBar b) { seeking = false; seek(b.getProgress()); }
                public void onProgressChanged(SeekBar b, int n, boolean user) {
                    if (user && !seeking) seek(n);
                    else if (user) updateTime(n);
                }
            });
            body.addView(timeline);
            LinearLayout controls = row();
            play = action("Oynat", v -> toggle(), ACCENT, ACCENT, BG);
            icon(play, android.R.drawable.ic_media_play, BG);
            play.setEnabled(false);
            controls.addView(play);
            elapsed = label("", 15, MUTED);
            elapsed.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            controls.addView(elapsed, weight());
            body.addView(controls);
            addTimes(body, e.json.optJSONArray("cues"), true);
            addTimes(body, e.json.optJSONArray("marks"), false);
            seek(Math.max(0, pendingPosition));
            prepare(e.audio);
            fileActions(body, e.audio, "Ses");
            TextView shorten = action("Uzun sessizlikleri kısalt", v ->
                new AlertDialog.Builder(this).setTitle("Kısaltılmış kopya oluştur")
                    .setMessage("1,5 saniyeden uzun çok sessiz bölümler kısaltılır. Asıl kayıt ve metin aynı kalır. Yeni ses dosyası WAV olarak arşive eklenir.")
                    .setNegativeButton("Vazgeç",null)
                    .setPositiveButton("Oluştur",(d,n)->shorterCopy(e,v)).show());
            LinearLayout.LayoutParams full = new LinearLayout.LayoutParams(-1, -2);
            full.topMargin = dp(10);
            body.addView(shorten, full);
        }
        if (!e.transcript.isEmpty()) {
            divider(body);
            LinearLayout header = row();
            header.setPadding(0, dp(12), 0, dp(10));
            header.addView(label("Metin", 18, FG), weight());
            header.addView(action("Kopyala", v -> {
                getSystemService(ClipboardManager.class).setPrimaryClip(
                        ClipData.newPlainText(e.title, e.transcript));
                if (android.os.Build.VERSION.SDK_INT < 33) toast("Metin kopyalandı");
            }));
            body.addView(header);
            TextView transcript = label(e.transcript, 17, FG);
            transcript.setLineSpacing(dp(5), 1);
            JSONArray cues=e.json.optJSONArray("cues");
            if(e.audio!=null&&cues!=null&&cues.length()>0){
                android.text.SpannableString bodyText=new android.text.SpannableString(e.transcript);
                int offset=0;
                for(int i=0;i<cues.length();i++){
                    JSONObject cue=cues.optJSONObject(i);
                    if(cue==null)continue;
                    String phrase=cue.optString("text");
                    int pos=e.transcript.indexOf(phrase,offset);
                    if(pos<0||phrase.isEmpty())continue;
                    int at=toInt(cue.optLong("ms"));
                    offset=pos+phrase.length();
                    bodyText.setSpan(new android.text.style.ClickableSpan(){
                        @Override public void updateDrawState(android.text.TextPaint p){p.setUnderlineText(false);}
                        @Override public void onClick(View v){seek(at);if(prepared&&!player.isPlaying())toggle();}
                    },pos,offset,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                transcript.setText(bodyText);
                transcript.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
                TextView hint = label("Dinlemek için metne dokun", 14, ACCENT);
                hint.setPadding(0, 0, 0, dp(8));
                body.addView(hint);
            } else transcript.setTextIsSelectable(true);
            body.addView(transcript);
        }
        if (e.text != null) fileActions(body, e.text, "Metin");

    }

    private void shorterCopy(Entry entry,View button) {
        button.setEnabled(false);
        io.execute(()->{
            Take copy=new Take(this,true);
            copy.audio="WAV";
            File marker=new File(copy.dir,"importing");
            File raw=new File(copy.dir,"source.tmp");
            String message;
            try {
                copy.prepare();
                marker.createNewFile();
                AudioFiles.decode(this,Uri.fromFile(entry.audio),raw);
                if(Silence.shorten(raw,copy.pcm)){
                    copy.save();
                    message="Kısaltılmış ses arşive eklendi";
                }else message="Uzun sessizlik bulunamadı";
            } catch(Exception ex){message="Kopya oluşturulamadı";}
            finally {raw.delete();copy.pcm.delete();marker.delete();copy.dir.delete();}
            String result=message;
            runOnUiThread(()->{if(!isDestroyed()){button.setEnabled(true);toast(result);}});
        });
    }

    private void addTimes(LinearLayout body, JSONArray items, boolean matches) {
        if (items == null || (matches && query.isEmpty())) return;
        LinearLayout jumps = row();
        // Cue boundaries are arbitrary. Match phrases against the complete transcript.
        String full = matches ? Transcript.searchKey(selected.transcript) : "";
        int offset = 0, hit = matches ? full.indexOf(query) : -1;
        for (int i = 0; i < items.length(); i++) {
            long ms;
            if (matches) {
                JSONObject cue = items.optJSONObject(i);
                if (cue == null || hit < 0) break;
                offset += cue.optString("text").length() + 1;
                if (hit >= offset) continue;
                hit = full.indexOf(query, offset);
                ms = cue.optLong("ms");
                if (pendingPosition < 0) pendingPosition = toInt(ms);
            } else ms = items.optLong(i);
            int position = toInt(ms);
            TextView jump = action(time(position), v -> seek(position));
            jump.setContentDescription((matches ? "Eşleşmeye git, " : "İşarete git, ") + time(position));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            if (jumps.getChildCount() > 0) params.setMarginStart(dp(8));
            jumps.addView(jump, params);
        }
        if (jumps.getChildCount() == 0) return;
        section(body, matches ? "Eşleşmeler" : "İşaretler");
        HorizontalScrollView bar = new HorizontalScrollView(this);
        bar.addView(jumps);
        body.addView(bar);
    }

    private void prepare(File audio) {
        player = new MediaPlayer();
        player.setOnPreparedListener(p -> {
            if (p != player) return;
            prepared = true;
            timeline.setMax(Math.max(1, p.getDuration()));
            seek(pendingPosition);
            play.setEnabled(true);
        });
        player.setOnCompletionListener(p -> {
            if (p != player) return;
            play.setText("Oynat");
            icon(play, android.R.drawable.ic_media_play, BG);
            play.removeCallbacks(tick);
            seek(0);
        });
        player.setOnErrorListener((p, what, extra) -> {
            if (p == player) playbackError();
            return true;
        });
        try {
            player.setDataSource(audio.getAbsolutePath());
            player.prepareAsync();
        } catch (IOException | RuntimeException ex) { playbackError(); }
    }

    private void playbackError() {
        releasePlayer();
        play.setEnabled(false);
        play.setText("Ses açılamadı");
        play.setCompoundDrawablesRelative(null, null, null, null);
    }

    private void toggle() {
        if (!prepared) return;
        if (player.isPlaying()) {
            player.pause();
            play.setText("Oynat");
            icon(play, android.R.drawable.ic_media_play, BG);
            play.removeCallbacks(tick);
        } else {
            player.start();
            play.setText("Duraklat");
            icon(play, android.R.drawable.ic_media_pause, BG);
            play.post(tick);
        }
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!prepared || !player.isPlaying()) return;
            if (!seeking) {
                pendingPosition = player.getCurrentPosition();
                timeline.setProgress(pendingPosition);
                updateTime(pendingPosition);
            }
            play.postDelayed(this, 150);
        }
    };

    private void seek(int position) {
        pendingPosition = position;
        if (prepared) player.seekTo(position, MediaPlayer.SEEK_CLOSEST);
        timeline.setProgress(position);
        updateTime(position);
    }

    private void updateTime(int ms) {
        elapsed.setText(time(ms) + "  /  " + time(timeline.getMax()));
    }

    private void releasePlayer() {
        prepared = false;
        if (play != null) play.removeCallbacks(tick);
        if (player != null) player.release();
        player = null;
    }

    @Override protected void onPause() {
        if (prepared && player.isPlaying()) toggle();
        super.onPause();
    }

    @Override protected void onDestroy() {
        releasePlayer();
        io.shutdown();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("query", query);
        state.putInt("position", pendingPosition);
        state.putBoolean("exportText", exportingText);
        super.onSaveInstanceState(state);
    }

    private void fileActions(LinearLayout body, File file, String kind) {
        boolean isText = file.equals(selected.text);
        String ext = file.getName().substring(file.getName().lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        String mime = switch (ext) {
            case "srt" -> "application/x-subrip";
            case "vtt" -> "text/vtt";
            case "ogg" -> "audio/ogg";
            default -> isText ? "text/plain" : type != null ? type : "audio/" + ext;
        };
        TextView share = action("Paylaş", v -> {
            try {
                Uri uri = FileProvider.getUriForFile(this, "app.mobilkrofon.files", file,
                        selected.exportName(file));
                Intent send = new Intent(Intent.ACTION_SEND).setType(mime)
                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newUri(getContentResolver(), selected.title, uri));
                startActivity(Intent.createChooser(send, kind + " dosyasını paylaş"));
            } catch (RuntimeException ex) { toast("Dosya paylaşılamadı"); }
        });
        icon(share, android.R.drawable.ic_menu_share, FG);
        share.setContentDescription(kind + " dosyasını paylaş");
        TextView save = action("Kaydet", v -> {
            exportingText = isText;
            try {
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType(mime)
                        .putExtra(Intent.EXTRA_TITLE, selected.exportName(file)), EXPORT);
            } catch (RuntimeException ex) { toast("Dosya seçici açılamadı"); }
        });
        icon(save, android.R.drawable.ic_menu_save, FG);
        save.setContentDescription(kind + " dosyasını kaydet");
        actionPair(body, kind + " dosyası  ·  " + ext.toUpperCase(Locale.ROOT), share, save, true);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EXPORT || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        boolean text = exportingText;
        io.execute(() -> {
            try {
                Entry e = new Entry(new File(new File(getFilesDir(), "recordings"), folder));
                File source = text ? e.text : e.audio;
                if (source == null) throw new IOException();
                try (OutputStream out = getContentResolver().openOutputStream(uri, "w")) {
                    if (out == null) throw new IOException();
                    Files.copy(source.toPath(), out);
                }
                toast("Dosya kaydedildi");
            } catch (Exception ex) { toast("Dosya kaydedilemedi"); }
        });
    }

    private void rename(Entry e, TextView title) {
        EditText field = input("Kayıt adı");
        field.setText(title.getText());
        field.selectAll();
        new AlertDialog.Builder(this).setTitle("Yeniden adlandır").setView(field)
                .setNegativeButton("Vazgeç", null).setPositiveButton("Kaydet", (d, which) -> {
                    String name = field.getText().toString().trim();
                    if (name.isEmpty()) { toast("Ad boş olamaz"); return; }
                    io.execute(() -> {
                        try {
                            File target = new File(e.dir, "record.json");
                            File temp = new File(e.dir, "rename.tmp");
                            JSONObject updated = new JSONObject(e.json.toString()).put("title", name);
                            Files.write(temp.toPath(), updated.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                                    StandardCopyOption.REPLACE_EXISTING);
                            Entry refreshed = new Entry(e.dir);
                            runOnUiThread(() -> {
                                selected = refreshed;
                                title.setText(name);
                            });
                        } catch (Exception ex) { toast("Kayıt adı değiştirilemedi"); }
                    });
                }).show();
    }

    private void confirmDelete(Entry e) {
        AlertDialog confirm = new AlertDialog.Builder(this).setTitle("Kayıt silinsin mi?")
                .setMessage("“" + e.title + "” ve bu kayda ait tüm dosyalar kalıcı olarak silinecek.")
                .setNegativeButton("Vazgeç", null).setPositiveButton("Kalıcı olarak sil", (d, which) -> {
                    releasePlayer();
                    io.execute(() -> {
                        try {
                            File[] files = e.dir.listFiles();
                            if (files == null) throw new IOException();
                            for (File file : files) if (!file.isDirectory()) Files.delete(file.toPath());
                            Files.delete(e.dir.toPath());
                        } catch (IOException ex) { toast("Kayıt tamamen silinemedi"); }
                        runOnUiThread(this::finish);
                    });
                }).show();
        confirm.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(DANGER);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private void divider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(RULE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(1));
        p.topMargin = dp(16);
        parent.addView(line, p);
    }

    private TextView label(String text, int size, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (size >= 18) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private void section(LinearLayout body, String title) {
        TextView heading = label(title, 15, MUTED);
        heading.setAccessibilityHeading(true);
        heading.setPadding(0, dp(18), 0, dp(8));
        body.addView(heading);
    }

    private void actionPair(LinearLayout body, String title, TextView first, TextView second, boolean equal) {
        section(body, title);
        // At larger text sizes, give each action its own row instead of wrapping labels.
        first.measure(0, 0);
        second.measure(0, 0);
        int a = first.getMeasuredWidth(), b = second.getMeasuredWidth();
        int required = equal ? 2 * Math.max(a, b) : a + b;
        boolean stack = required + dp(10 + 40) > dp(getResources().getConfiguration().screenWidthDp);
        LinearLayout pair = stack ? column() : row();
        pair.addView(first, stack ? new LinearLayout.LayoutParams(-1, -2) : weight());
        LinearLayout.LayoutParams tail = stack ? new LinearLayout.LayoutParams(-1, -2)
                : equal ? weight() : new LinearLayout.LayoutParams(-2, -2);
        if (stack) tail.topMargin = dp(10);
        else tail.setMarginStart(dp(10));
        pair.addView(second, tail);
        body.addView(pair);
    }

    private void icon(TextView view, int resource, int color) {
        Drawable icon = getDrawable(resource).mutate();
        icon.setTint(color);
        icon.setBounds(0, 0, dp(22), dp(22));
        view.setCompoundDrawablePadding(dp(8));
        view.setCompoundDrawablesRelative(icon, null, null, null);
    }

    private TextView action(String text, View.OnClickListener click) {
        return action(text, click, 0xff242629, 0xff55595e, FG);
    }

    private TextView action(String text, View.OnClickListener click, int fill, int edge, int color) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setText(text);
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(color);
        button.setStateListAnimator(null);
        button.setElevation(0);
        ActionStyle.apply(button, fill, edge);
        button.setMinWidth(dp(64));
        button.setMinHeight(dp(48));
        button.setPadding(dp(12), dp(10), dp(12), dp(10));
        button.setOnClickListener(click);
        return button;
    }

    private EditText input(String hint) {
        EditText t = new EditText(this);
        t.setHint(hint);
        t.setSingleLine();
        t.setTextSize(16);
        t.setMinHeight(dp(54));
        t.setTextColor(FG);
        t.setHintTextColor(MUTED);
        return t;
    }

    private static LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, -2, 1); }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private static int toInt(long ms) { return (int) Math.max(0, Math.min(ms, Integer.MAX_VALUE)); }
    private static String time(long ms) {
        return String.format(TR, "%02d:%02d", ms / 60000, ms / 1000 % 60);
    }

    private void toast(String msg) {
        runOnUiThread(() -> Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show());
    }
}
