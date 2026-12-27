package org.opensaiclink.trial;

/** Choose once per gesture; a failed direct stream is never replayed through another backend. */
final class TouchRoute {
    private int selected;
    private long retryAfter;
    boolean chosen(){return selected!=0;}
    boolean direct(){return selected==2;}
    boolean canTry(long now){return now>=retryAfter;}
    void choose(boolean requested,boolean available,long now){
        if(!chosen())selected=requested && available && canTry(now)?2:1;
    }
    void completed(int held){if(held==0)reset();}
    void failed(long now){retryAfter=now+10000;reset();}
    void allowRetry(){retryAfter=0;}
    void reset(){selected=0;}
}
