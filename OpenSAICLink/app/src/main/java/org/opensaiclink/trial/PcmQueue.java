package org.opensaiclink.trial;

import java.util.ArrayDeque;
import java.util.function.LongSupplier;

/** Used under VideoQueue's monitor so all USB channels retain one writer. */
final class PcmQueue {
    private static final int CAPACITY=6;
    private final ArrayDeque<Entry> frames=new ArrayDeque<>();
    private final LongSupplier clock;
    private long sequence,active;
    private int dataCount;
    long dropped;
    private static final class Entry {
        final WlFrame frame;
        final long time;
        final boolean data;
        Entry(WlFrame frame,long time,boolean data){this.frame=frame;this.time=time;this.data=data;}
    }
    PcmQueue(LongSupplier clock){this.clock=clock;}
    long begin(WlFrame mediaStart){
        if(active!=0 || !frames.isEmpty())return 0;
        checkMedia(mediaStart);
        active=++sequence;
        marker(mediaStart);marker(new WlFrame(17,PcmPacket.encode(new byte[0],PcmPacket.START)));
        return active;
    }
    boolean offer(long token,byte[] pcm){
        if(token==0 || token!=active)return false;
        if(pcm==null || pcm.length!=PcmPacket.CHUNK_BYTES)throw new IllegalArgumentException("Expected 20ms PCM chunk");
        expire();
        if(dataCount==CAPACITY){
            for(var it=frames.iterator();it.hasNext();){
                if(it.next().data){it.remove();dataCount--;dropped++;break;}
            }
        }
        frames.add(new Entry(new WlFrame(17,PcmPacket.encode(pcm,PcmPacket.DATA)),clock.getAsLong(),true));
        dataCount++;return true;
    }
    void end(long token,WlFrame mediaStop){
        if(token==0 || token!=active)return;
        checkMedia(mediaStop);
        active=0;
        for(var it=frames.iterator();it.hasNext();){
            if(it.next().data){it.remove();dropped++;}
        }
        dataCount=0;
        marker(new WlFrame(17,PcmPacket.encode(new byte[0],PcmPacket.END)));marker(mediaStop);
    }
    private void marker(WlFrame frame){
        if(frame==null || frame.type!=9 && frame.type!=17)throw new IllegalArgumentException("Invalid audio boundary");
        frames.add(new Entry(new WlFrame(frame.type,frame.payload.clone()),clock.getAsLong(),false));
    }
    private static void checkMedia(WlFrame frame){
        if(frame==null || frame.type!=9 || frame.payload==null)throw new IllegalArgumentException("Expected media-state control frame");
    }
    private void expire(){
        long now=clock.getAsLong();
        for(var it=frames.iterator();it.hasNext();){
            Entry entry=it.next();
            if(entry.data && now-entry.time>120){it.remove();dataCount--;dropped++;}
        }
    }
    boolean pending(){expire();return !frames.isEmpty();}
    WlFrame poll(){
        expire();Entry entry=frames.poll();
        if(entry==null)return null;
        if(entry.data)dataCount--;
        return entry.frame;
    }
    void close(){frames.clear();dataCount=0;active=0;}
}
