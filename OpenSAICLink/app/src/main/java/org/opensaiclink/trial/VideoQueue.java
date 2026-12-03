package org.opensaiclink.trial;

import java.util.ArrayDeque;
import java.util.function.LongSupplier;

/** After congestion, discard dependent frames until a fresh IDR arrives. */
public final class VideoQueue {
    private final ArrayDeque<WlFrame> control = new ArrayDeque<>();
    private final ArrayDeque<Entry> video = new ArrayDeque<>();
    private static final class Entry {
        final WlFrame frame; final long time;
        Entry(byte[] bytes,long time){this.frame=new WlFrame(6,bytes);this.time=time;}
    }
    private final LongSupplier clock;
    private final PcmQueue audio;
    private boolean lastAudio;
    private WlFrame audioInFlight;
    private final long maxAgeMillis;
    public volatile long lastTakenAgeMillis;
    private final int capacity;
    private int videoBytes;
    private boolean waitingForKey = true;
    private boolean closed;
    public volatile long dropped;

    public VideoQueue(int capacity) { this(capacity,180,()->System.nanoTime()/1000000L); }
    public VideoQueue(int capacity,long maxAgeMillis,LongSupplier clock) {
        if(capacity<1 || maxAgeMillis<1)throw new IllegalArgumentException("Invalid video queue bounds");
        this.capacity=capacity;this.maxAgeMillis=maxAgeMillis;this.clock=clock;this.audio=new PcmQueue(clock);
    }
    private void expire(){
        if(!video.isEmpty() && clock.getAsLong()-video.peek().time>maxAgeMillis){
            dropped+=video.size();resetVideo();
        }
    }

    public synchronized void control(WlFrame frame) {
        if (closed) return;
        if (control.size() >= 128) throw new IllegalStateException("Control queue full");
        control.add(frame); notifyAll();
    }

    public synchronized boolean video(byte[] bytes, boolean key) {
        if (closed) return false;
        expire();
        if (bytes.length > WlFrame.MAX_PAYLOAD) { resetVideo(); dropped++; return false; }
        if (video.size() >= capacity || videoBytes + bytes.length > 4 * 1024 * 1024) {
            dropped += video.size(); resetVideo();
        }
        if (waitingForKey && !key) { dropped++; return false; }
        waitingForKey = false;
        video.add(new Entry(bytes,clock.getAsLong())); videoBytes += bytes.length;
        notifyAll(); return true;
    }

    public synchronized WlFrame take() throws InterruptedException {
        for(;;){
            if(closed)return null;
            if(!control.isEmpty())return control.remove();
            expire();
            if(audio.pending() && (!lastAudio || video.isEmpty())){
                lastAudio=true;audioInFlight=audio.poll();return audioInFlight;
            }
            if(!video.isEmpty()){
                Entry next=video.remove();videoBytes-=next.frame.payload.length;
                lastAudio=false;lastTakenAgeMillis=Math.max(0,clock.getAsLong()-next.time);return next.frame;
            }
            wait();
        }
    }

    public synchronized long beginAudio(WlFrame start){
        if(closed)return 0;
        long token=audio.begin(start);notifyAll();return token;
    }
    public synchronized boolean audio(long token,byte[] pcm){
        if(closed)return false;
        boolean accepted=audio.offer(token,pcm);notifyAll();return accepted;
    }
    public synchronized void endAudio(long token,WlFrame stop){
        if(!closed){audio.end(token,stop);notifyAll();}
    }
    public synchronized long audioDropped(){return audio.dropped;}
    public synchronized void written(WlFrame frame){
        if(audioInFlight==frame){audioInFlight=null;notifyAll();}
    }
    public synchronized void drainAudio(long timeoutMillis)throws InterruptedException{
        long deadline=System.nanoTime()+timeoutMillis*1000000L;
        while(!closed && (audio.pending() || audioInFlight!=null)){
            long remaining=deadline-System.nanoTime();
            if(remaining<=0)return;
            wait(Math.max(1,remaining/1000000L));
        }
    }

    public synchronized void resetVideo() {
        video.clear(); videoBytes = 0; waitingForKey = true;
    }

    public synchronized void close() {
        closed = true; control.clear(); resetVideo();audio.close();audioInFlight=null;notifyAll();
    }
}
