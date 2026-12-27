package org.opensaiclink.trial;

/** Immediate pointer edges; a fixed deadline (never debounce) for movement without comm. */
final class TouchBatcher {
    static final long MOVE_WAIT_MS=8;
    interface Sink {void frame(Batch batch);}
    static final class Batch {
        final TouchFrames.Frame frame;final long receivedAt;
        Batch(TouchFrames.Frame frame,long receivedAt){this.frame=frame;this.receivedAt=receivedAt;}
    }
    private final TouchFrames desired=new TouchFrames();
    private final Sink sink;
    private long firstAt,deadline;
    private boolean dirty;
    TouchBatcher(Sink sink){this.sink=sink;}
    boolean accept(TouchInput.Event event,long now){
        if(event.action!=TouchInput.MOVE)flush();
        if(!desired.accept(event))return false;
        if(!dirty){dirty=true;firstAt=now;deadline=now+MOVE_WAIT_MS;}
        if(event.action!=TouchInput.MOVE)flush();
        return true;
    }
    long deadline(){return dirty?deadline:0;}
    void flush(){
        TouchFrames.Frame frame=desired.commit();
        long received=firstAt;dirty=false;deadline=0;
        if(frame!=null)sink.frame(new Batch(frame,received));
    }
    void clear(){desired.clear();dirty=false;deadline=0;}
}
