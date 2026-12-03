package org.opensaiclink.trial;

/** AP31 music PCM profile, verified against the original phone APK; HU acceptance remains experimental. */
public final class PcmPacket {
    public static final int RATE=44100, CHUNK_BYTES=1764, START=1, DATA=0, END=2;
    public static final int TONE_CHUNKS=150;
    private PcmPacket(){}
    public static byte[] encode(byte[] pcm,int phase){
        if(pcm==null || phase<0 || phase>2 || (pcm.length&1)!=0 || pcm.length>8192
                || (phase==DATA?pcm.length==0:pcm.length!=0))
            throw new IllegalArgumentException("Invalid PCM16 packet");
        byte[] out=new byte[24+pcm.length];
        out[0]=(byte)0xaa;out[1]=0x55;out[2]=10;out[4]=1;
        littleInt(out,12,8+pcm.length);
        out[17]=(byte)phase;out[18]=1;out[19]=16;littleInt(out,20,RATE);
        System.arraycopy(pcm,0,out,24,pcm.length);return out;
    }
    private static void littleInt(byte[] out,int at,int value){
        for(int i=0;i<4;i++)out[at+i]=(byte)(value>>>(8*i));
    }
    /** Diagnostic only: a matching acknowledgement does not prove audible playback. */
    public static int reply(byte[] data){
        if(data==null || data.length!=12 || (data[0]&255)!=0xaa || data[1]!=0x55 || data[4]!=1)return -1;
        int command=(data[2]&255)|((data[3]&255)<<8);
        return command==40010 || command==40020?command:-1;
    }
    public static byte[] tone(int chunk){
        if(chunk<0 || chunk>=TONE_CHUNKS)throw new IllegalArgumentException("Tone is limited to three seconds");
        byte[] pcm=new byte[CHUNK_BYTES];
        int samples=CHUNK_BYTES/2,total=TONE_CHUNKS*samples;
        for(int i=0;i<samples;i++){
            int at=chunk*samples+i;
            double fade=Math.min(1.0,Math.min(at,total-1-at)/(RATE*.03));
            int value=(int)Math.round(1000*fade*Math.sin(2*Math.PI*440*at/RATE));
            pcm[i*2]=(byte)value;pcm[i*2+1]=(byte)(value>>8);
        }
        return pcm;
    }
}
