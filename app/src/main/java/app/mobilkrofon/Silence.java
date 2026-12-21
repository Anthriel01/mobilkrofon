package app.mobilkrofon;

import java.io.*;

/** Trim only the middle of long quiet passages in an exported copy. 16 kHz mono PCM16. */
final class Silence {
    private static final int FRAME=640; // 20 ms
    private static final int LIMIT=75, EDGE=12;
    private Silence(){}
    static boolean shorten(File source, File dest) throws IOException {
        boolean changed=false;
        byte[] quiet=new byte[LIMIT*FRAME], block=new byte[FRAME];
        int frames=0;
        try (DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(source)));
             OutputStream out=new BufferedOutputStream(new FileOutputStream(dest))) {
            long remaining=source.length();
            while(remaining>0) {
                int n=(int)Math.min(FRAME,remaining);
                in.readFully(block,0,n);remaining-=n;
                int peak=0;
                for(int i=0;i+1<n;i+=2)
                    peak=Math.max(peak,Math.abs((block[i+1]<<8)|(block[i]&255)));
                if(peak<=160 && n==FRAME){
                    System.arraycopy(block,0,quiet,(frames%LIMIT)*FRAME,FRAME);
                    frames++;
                    if(frames==LIMIT){
                        out.write(quiet,0,EDGE*FRAME);
                        changed=true;
                    }
                }else{
                    flush(out,quiet,frames);
                    frames=0;
                    out.write(block,0,n);
                }
            }
            flush(out,quiet,frames);
        }
        return changed;
    }
    private static void flush(OutputStream out,byte[] data,int count) throws IOException {
        if(count<LIMIT)out.write(data,0,count*FRAME);
        else for(int j=count-EDGE;j<count;j++)out.write(data,(j%LIMIT)*FRAME,FRAME);
    }
}
