package org.opensaiclink.trial;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

public final class StreamBytesTest {
    private static int checks;
    private static void check(boolean value){checks++;if(!value)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        byte[] bytes=new byte[20000];
        for(int i=0;i<bytes.length;i++)bytes[i]=(byte)i;
        check(StreamBytes.readAtMost(new ByteArrayInputStream(bytes),0).length==0);
        check(StreamBytes.readAtMost(new ByteArrayInputStream(new byte[0]),10).length==0);
        check(Arrays.equals(bytes,StreamBytes.readAtMost(new ByteArrayInputStream(bytes),30000)));
        check(Arrays.equals(bytes,StreamBytes.readAtMost(new ByteArrayInputStream(bytes),bytes.length)));
        ByteArrayInputStream overflow=new ByteArrayInputStream(bytes);
        check(Arrays.equals(Arrays.copyOf(bytes,9000),StreamBytes.readAtMost(overflow,9000)));
        check(overflow.available()==11000);
        InputStream partial=new ByteArrayInputStream(bytes){
            @Override public synchronized int read(byte[] buffer,int offset,int length){return super.read(buffer,offset,Math.min(3,length));}
        };
        check(Arrays.equals(bytes,StreamBytes.readAtMost(partial,30000)));
        InputStream zeroRead=new ByteArrayInputStream(bytes){
            @Override public synchronized int read(byte[] buffer,int offset,int length){return 0;}
        };
        check(Arrays.equals(Arrays.copyOf(bytes,10),StreamBytes.readAtMost(zeroRead,10)));
        InputStream broken=new InputStream(){@Override public int read() throws IOException {throw new IOException("test failure");}};
        try{StreamBytes.readAtMost(broken,1);throw new AssertionError();}catch(IOException expected){checks++;}
        try{StreamBytes.readAtMost(overflow,-1);throw new AssertionError();}catch(IllegalArgumentException expected){checks++;}
        System.out.println("PASS "+checks+" bounded stream/short read/overflow/error checks");
    }
}
