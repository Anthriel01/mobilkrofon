package app.mobilkrofon;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.Assume;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Locale;

import static org.junit.Assert.*;

/** Runs on physical hardware only when explicitly invoked. Never opens a microphone. */
public class DeviceChecks {
    private Context app;
    private File dir, source;

    @Before public void setup() throws Exception {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        dir = Files.createTempDirectory(app.getCacheDir().toPath(), "codec-test").toFile();
        source = new File(dir, "tone.pcm");
        ByteBuffer samples = ByteBuffer.allocate(64000).order(ByteOrder.LITTLE_ENDIAN);
        for (int i=0; i<32000; i++)
            samples.putShort((short) (7000*Math.sin(i*2*Math.PI*440/16000)));
        Files.write(source.toPath(), samples.array());
    }

    @After public void clean() {
        if (dir==null) return;
        File[] files=dir.listFiles();
        if (files!=null) for (File f:files) f.delete();
        dir.delete();
    }

    private void roundTrip(String format) throws Exception {
        File encoded=new File(dir,"test."+format.toLowerCase(Locale.ROOT));
        AudioFiles.encode(source,encoded,format);
        assertTrue(encoded.length()>100);
        File recovered=new File(dir,"decoded.pcm");
        AudioFiles.decode(app,Uri.fromFile(encoded),recovered);
        assertEquals("decoded duration in ms",2000,recovered.length()/32,150);
        ByteBuffer pcm=ByteBuffer.wrap(Files.readAllBytes(recovered.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        int peak=0;
        while(pcm.remaining()>=2)peak=Math.max(peak,Math.abs((int)pcm.getShort()));
        assertTrue("unexpected silence",peak>1000);
        if(format.equals("WAV"))assertArrayEquals(Files.readAllBytes(source.toPath()),Files.readAllBytes(recovered.toPath()));
        if(format.equals("OGG")){
            File opus=new File(dir,"shared.opus");
            Files.copy(encoded.toPath(),opus.toPath());
            AudioFiles.decode(app,Uri.fromFile(opus),recovered);
            AudioFiles.encode(recovered,new File(dir,"converted.mp3"),"MP3");
            assertTrue(new File(dir,"converted.mp3").length()>8000);
        }
    }
    @Test public void wav() throws Exception {roundTrip("WAV");}
    @Test public void mp3() throws Exception {roundTrip("MP3");}
    @Test public void oggOpus() throws Exception {roundTrip("OGG");}
    @Test public void m4a() throws Exception {roundTrip("M4A");}

    @Test public void streamingTurkish() throws Exception {
        try (InputStream example=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("phrase.pcm")){
            Files.copy(example,source.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (FileNotFoundException missing) {
            Assume.assumeNoException("Generate the Turkish test fixture with scripts/make-test-phrase.ps1",missing);
        }
        ByteBuffer data=ByteBuffer.wrap(Files.readAllBytes(source.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        long start=SystemClock.elapsedRealtime();
        try(OfflineStt speech=new OfflineStt(app)){
            long ready=SystemClock.elapsedRealtime();
            short[] frame=new short[640];
            boolean partial=false;
            while(data.hasRemaining()){
                int n=Math.min(frame.length,data.remaining()/2);
                for(int i=0;i<n;i++)frame[i]=data.getShort();
                partial|=!speech.accept(frame,n).isEmpty();
            }
            String result=speech.finish().toLowerCase(Locale.forLanguageTag("tr"));
            Log.i("MobilCheck","loadMs="+(ready-start)+" decodeMs="+(SystemClock.elapsedRealtime()-ready)
                 +" audioMs="+source.length()/32+" sample="+result);
            assertTrue("No live text before finish",partial);
            assertTrue(result,result.contains("pasta tarifi"));
        }
    }
}
