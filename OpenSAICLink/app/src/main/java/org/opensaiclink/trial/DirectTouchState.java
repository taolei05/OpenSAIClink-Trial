package org.opensaiclink.trial;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Platform-independent construction and recovery of a two-pointer MotionEvent stream. */
final class DirectTouchState {
    static final int DOWN=0,UP=1,MOVE=2,CANCEL=3,POINTER_DOWN=5,POINTER_UP=6;
    static final long IDLE_MS=2000;
    interface Sink {void send(Event event) throws Exception;}
    static final class Point {
        final int id;final float x,y;
        Point(int id,float x,float y){this.id=id;this.x=x;this.y=y;}
    }
    static final class Event {
        final int action;final long downTime,eventTime;final List<Point> points;
        Event(int action,long downTime,long eventTime,List<Point> points){
            this.action=action;this.downTime=downTime;this.eventTime=eventTime;this.points=points;
        }
    }
    private final Sink sink;
    private final TreeMap<Integer,Point> held=new TreeMap<>();
    private long downTime,lastInput,lastTime;
    DirectTouchState(Sink sink){this.sink=sink;}
    synchronized boolean pending(){return !held.isEmpty();}
    synchronized void frame(int[] ids,float[] xs,float[] ys,boolean[] down,int width,int height,long now) throws Exception {
        try{
            if(ids==null || xs==null || ys==null || down==null || ids.length<1 || ids.length>2
                    || xs.length!=ids.length || ys.length!=ids.length || down.length!=ids.length || width<=0 || height<=0)
                throw new IllegalArgumentException("Invalid pointer snapshot");
            TreeMap<Integer,Point> next=new TreeMap<>();
            for(int i=0;i<ids.length;i++){
                if(ids[i]<0 || ids[i]>9 || !Float.isFinite(xs[i]) || !Float.isFinite(ys[i])
                        || xs[i]<0 || ys[i]<0 || xs[i]>=width || ys[i]>=height
                        || next.put(ids[i],new Point(ids[i],xs[i],ys[i]))!=null
                        || (!down[i] && !held.containsKey(ids[i])))throw new IllegalArgumentException("Invalid pointer");
            }
            if(!next.keySet().containsAll(held.keySet()))throw new IllegalArgumentException("Missing pointer release");
            int total=held.size();for(int id:next.keySet())if(!held.containsKey(id))total++;
            if(total>2)throw new IllegalArgumentException("Too many held pointers");
            now=Math.max(lastTime,now);lastInput=now;
            boolean edge=false;
            for(Point p:next.values())if(held.containsKey(p.id))held.put(p.id,p);
            for(Point p:next.values())if(!held.containsKey(p.id)){
                boolean first=held.isEmpty();if(first)downTime=now;
                held.put(p.id,p);emit(first?DOWN:POINTER_DOWN|(index(p.id)<<8),now);edge=true;
            }
            for(int i=0;i<ids.length;i++)if(!down[i]){
                emit(held.size()==1?UP:POINTER_UP|(index(ids[i])<<8),now);held.remove(ids[i]);edge=true;
            }
            if(!edge && !held.isEmpty())emit(MOVE,now);
            if(held.isEmpty())downTime=0;
        }catch(Exception error){
            try{cancel(now);}catch(Exception recovery){error.addSuppressed(recovery);}throw error;
        }
    }
    private int index(int id){return new ArrayList<>(held.keySet()).indexOf(id);}
    private void emit(int action,long now) throws Exception {
        lastTime=Math.max(lastTime,now);
        sink.send(new Event(action,downTime,lastTime,new ArrayList<>(held.values())));
    }
    synchronized void cancel(long now) throws Exception {
        if(held.isEmpty())return;
        emit(CANCEL,Math.max(now,lastTime));held.clear();downTime=0;
    }
    synchronized boolean expire(long now) throws Exception {
        if(!pending() || now-lastInput<IDLE_MS)return false;
        cancel(now);return true;
    }
}
