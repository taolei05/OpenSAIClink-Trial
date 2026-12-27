package org.opensaiclink.trial;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Bounded command output reader using APIs available on Android 11. */
final class StreamBytes {
    private StreamBytes(){}
    static byte[] readAtMost(InputStream input,int limit) throws IOException {
        if(limit<0)throw new IllegalArgumentException("Negative byte limit");
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        byte[] buffer=new byte[Math.min(8192,limit)];
        while(output.size()<limit){
            int count=input.read(buffer,0,Math.min(buffer.length,limit-output.size()));
            if(count<0)break;
            if(count==0){
                int value=input.read();
                if(value<0)break;
                output.write(value);
            }else output.write(buffer,0,count);
        }
        return output.toByteArray();
    }
}
