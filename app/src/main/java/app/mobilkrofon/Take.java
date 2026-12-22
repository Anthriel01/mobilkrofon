package app.mobilkrofon;

import android.content.*;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

final class Take {
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("recorder", Context.MODE_PRIVATE);
    }
    final long created = System.currentTimeMillis();
    final File dir, pcm;
    String audio; final String text;
    final boolean keepAudio, keepText, listen;
    final Transcript transcript;
    final List<Long> marks = new CopyOnWriteArrayList<>();
    volatile long duration;
    volatile boolean paused, stop;
    final boolean imported;

    Take(Context c, boolean imported) {
        this(c, imported, false);
    }

    Take(Context c, boolean imported, boolean directDictation) {
        this.imported=imported;
        SharedPreferences p=prefs(c);
        String mode=p.getString("save","Ses + metin");
        keepAudio=imported || !"Yalnız metin".equals(mode);
        keepText=!imported && !"Yalnız ses".equals(mode);
        listen=!imported && (directDictation || keepText || p.getBoolean("captions",true));
        audio=p.getString("audio","MP3");
        text=p.getString("text","TXT");
        transcript=new Transcript(p.getString("dictionary",""));
        dir=new File(c.getFilesDir(),"recordings/"+UUID.randomUUID());
        pcm=new File(dir,"pending.pcm");
    }
    void prepare() throws IOException {
        Files.createDirectories(dir.toPath());
    }

    void save() throws Exception {
        duration = keepAudio && pcm.isFile() ? pcm.length()/32 : duration;
        boolean hasText=keepText && !transcript.text.isEmpty();
        if (!keepAudio && !hasText) throw new IOException("Konuşma algılanmadı");
        if (!keepAudio) prepare();
        String label = new SimpleDateFormat("dd MMM yyyy · HH.mm.ss", Locale.forLanguageTag("tr")).format(new Date(created));
        String base = "Mobilkrofon-"+created;
        String sound="", written="";
        JSONArray cues=new JSONArray();
        if (hasText) {
            written=base+"."+text.toLowerCase(Locale.ROOT);
            Files.write(new File(dir,written).toPath(),transcript.export(text,duration).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            for (Transcript.Cue cue:transcript.cues(duration))
                cues.put(new JSONObject().put("ms",cue.ms()).put("text",cue.text()));
        }
        if (keepAudio) {
            sound=base+"."+audio.toLowerCase(Locale.ROOT);
            File dest=new File(dir,sound);
            AudioFiles.encode(pcm,dest,audio);
            if (dest.length()<=0) throw new IOException("Boş ses dosyası");
        }
        JSONObject data=new JSONObject().put("title",(imported?"Dönüşüm · ":"")+label)
            .put("created",created).put("duration",duration).put("audio",sound).put("text",written)
            .put("transcript",hasText?transcript.text:"").put("cues",cues).put("marks",new JSONArray(marks));
        File tmp=new File(dir,"record.tmp");
        Files.write(tmp.toPath(),data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Files.move(tmp.toPath(),new File(dir,"record.json").toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        if (keepAudio) pcm.delete();
    }
}
