package app.mobilkrofon;

import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.util.Arrays;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class AudioFilesTest {
    @Rule public TemporaryFolder dir=new TemporaryFolder();
    @Test public void wavPreservesSamplesAndDuration() throws Exception {
        File pcm=dir.newFile(), wav=dir.newFile();
        byte[] oneSecond=new byte[32000];
        oneSecond[0]=3;oneSecond[31999]=4;
        Files.write(pcm.toPath(),oneSecond);
        AudioFiles.encode(pcm,wav,"WAV");
        byte[] data=Files.readAllBytes(wav.toPath());
        ByteBuffer h=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(32044,data.length);
        assertEquals(0x46464952,h.getInt(0));
        assertEquals(32036,h.getInt(4));
        assertEquals(0x45564157,h.getInt(8));
        assertEquals(1,h.getShort(22));
        assertEquals(16000,h.getInt(24));
        assertEquals(16,h.getShort(34));
        assertEquals(32000,h.getInt(40));
        assertArrayEquals(oneSecond,Arrays.copyOfRange(data,44,data.length));
    }
    @Test public void failedConversionKeepsPreviousFileAndSource() throws Exception {
        File pcm=dir.newFile(), out=dir.newFile();
        Files.write(pcm.toPath(),new byte[]{1,2});
        Files.write(out.toPath(),new byte[]{42});
        assertThrows(IOException.class,()->AudioFiles.encode(pcm,out,"INVALID"));
        assertThrows(IOException.class,()->AudioFiles.encode(pcm,pcm,"WAV"));
        assertArrayEquals(new byte[]{42},Files.readAllBytes(out.toPath()));
        assertArrayEquals(new byte[]{1,2},Files.readAllBytes(pcm.toPath()));
    }
    @Test public void incompleteSampleRejected() throws Exception {
        File pcm=dir.newFile();Files.write(pcm.toPath(),new byte[]{1});
        assertThrows(IOException.class,()->AudioFiles.encode(pcm,dir.newFile(),"WAV"));
    }
    @Test public void shortGapsRemainAndLongGapsKeepBothEdges() throws Exception {
        File pcm=dir.newFile(),out=dir.newFile();
        byte[] input=new byte[640*200];input[1]=12;input[640*50+1]=12;input[input.length-1]=12;
        Files.write(pcm.toPath(),input);
        assertTrue(Silence.shorten(pcm,out));
        assertEquals(640*(51+24+1),out.length());
        assertArrayEquals(input,Files.readAllBytes(pcm.toPath()));
        byte[] trimmed=Files.readAllBytes(out.toPath());
        assertEquals(12,trimmed[trimmed.length-1]);
        assertEquals(12,trimmed[640*50+1]);
    }
}
