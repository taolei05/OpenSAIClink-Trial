package org.opensaiclink.trial;

import java.util.ArrayList;
import java.util.List;

public final class TouchLatencyTest {
    static int checks;
    static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    static TouchInput.Event event(int action,int x,int id){return new TouchInput.Event(action,x,40,id);}
    static final class Input implements DirectTouchState.Sink {
        final List<DirectTouchState.Event> events=new ArrayList<>();boolean fail,failCancel;
        public void send(DirectTouchState.Event e) throws Exception {
            if(fail || (failCancel && e.action==DirectTouchState.CANCEL))throw new Exception("Injected failure");
            events.add(e);
        }
    }
    public static void main(String[] args) throws Exception {
        List<TouchBatcher.Batch> frames=new ArrayList<>();TouchBatcher batcher=new TouchBatcher(frames::add);
        check(batcher.accept(event(TouchInput.DOWN,10,0),0),"DOWN accepted");
        check(frames.size()==1 && frames.get(0).frame.points.get(0).x==10,"DOWN dispatched immediately at original coordinate");
        long maxWait=0;
        for(int t=1;t<=101;t+=5){
            if(batcher.deadline()!=0 && batcher.deadline()<=t){maxWait=Math.max(maxWait,t-batcher.deadline()+TouchBatcher.MOVE_WAIT_MS);batcher.flush();}
            check(batcher.accept(event(TouchInput.MOVE,10+t,0),t),"Continuous MOVE accepted without comm");
        }
        check(frames.size()>5 && maxWait<=12,"Continuous MOVE cannot starve a fixed flush deadline");
        batcher.accept(event(TouchInput.UP,999,0),102);
        TouchBatcher.Batch last=frames.get(frames.size()-1);
        check(last.frame.held()==0 && last.frame.points.get(0).x==111,"UP immediate and preserves last valid coordinate");
        check(batcher.deadline()==0,"No stale movement timer after UP");
        check(!batcher.accept(event(TouchInput.MOVE,10,0),103),"Orphan MOVE is rejected");
        for(int i=0;i<100;i++){
            batcher.accept(event(TouchInput.DOWN,i,0),200+i*2);batcher.accept(event(TouchInput.UP,i,0),201+i*2);
            check(frames.get(frames.size()-2).frame.held()==1 && frames.get(frames.size()-1).frame.held()==0,"Rapid taps preserve both edges");
        }
        batcher.accept(event(TouchInput.DOWN,10,0),500);batcher.accept(event(TouchInput.DOWN,20,1),501);
        check(frames.get(frames.size()-1).frame.held()==2,"Second finger edge preserved");
        batcher.accept(event(TouchInput.MOVE,30,0),502);batcher.accept(event(TouchInput.MOVE,40,1),503);batcher.flush();
        check(frames.get(frames.size()-1).frame.points.size()==2,"comm flush produces complete multi-pointer snapshot");
        batcher.clear();check(batcher.deadline()==0,"Release removes a pending fallback");

        Input sink=new Input();DirectTouchState touch=new DirectTouchState(sink);
        touch.frame(new int[]{0},new float[]{10},new float[]{20},new boolean[]{true},100,100,1000);
        touch.frame(new int[]{0,7},new float[]{11,30},new float[]{21,40},new boolean[]{true,true},100,100,1001);
        touch.frame(new int[]{0,7},new float[]{12,31},new float[]{22,41},new boolean[]{true,true},100,100,1002);
        touch.frame(new int[]{0,7},new float[]{12,31},new float[]{22,41},new boolean[]{false,true},100,100,1003);
        touch.frame(new int[]{7},new float[]{32},new float[]{42},new boolean[]{false},100,100,1004);
        int[] actions={0,5|(1<<8),2,6,1};
        check(sink.events.size()==actions.length,"One native event per normal snapshot");
        for(int i=0;i<actions.length;i++){
            check(sink.events.get(i).action==actions[i],"Correct action and action index");
            check(sink.events.get(i).downTime==1000,"All pointers share one downTime");
            check(sink.events.get(i).eventTime==1000+i,"Original native event cadence has no artificial twenty-ms hold");
        }
        check(!touch.pending(),"Final UP releases native pointers");
        touch.frame(new int[]{0},new float[]{10},new float[]{20},new boolean[]{true},100,100,2000);
        check(!touch.expire(3999),"Held touch not prematurely expired");
        check(touch.expire(4000) && !touch.pending(),"Lost client traffic cancels held touch");
        check(sink.events.get(sink.events.size()-1).action==3,"Timeout sends CANCEL");
        for(float invalid:new float[]{-1,100,Float.NaN,Float.POSITIVE_INFINITY}){
            try{touch.frame(new int[]{0},new float[]{invalid},new float[]{20},new boolean[]{true},100,100,5000);throw new AssertionError("Expected coordinate rejection");}
            catch(IllegalArgumentException expected){checks++;}
            check(!touch.pending(),"Rejected coordinate leaves no held finger");
        }
        touch.frame(new int[]{0},new float[]{10},new float[]{20},new boolean[]{true},100,100,6000);
        try{touch.frame(new int[]{1},new float[]{10},new float[]{20},new boolean[]{true},100,100,6001);throw new AssertionError("Expected missing pointer rejection");}
        catch(IllegalArgumentException expected){checks++;}
        check(!touch.pending(),"Malformed snapshot cancels the prior native stream");
        touch.frame(new int[]{0},new float[]{10},new float[]{20},new boolean[]{true},100,100,7000);
        sink.failCancel=true;
        try{touch.cancel(7001);throw new AssertionError("Expected cancellation failure");}catch(Exception expected){checks++;}
        check(touch.pending(),"Failed CANCEL retains recovery state");
        sink.failCancel=false;touch.cancel(7002);check(!touch.pending(),"CANCEL retry recovers held pointers");
        sink.fail=true;
        try{touch.frame(new int[]{0},new float[]{10},new float[]{20},new boolean[]{true},100,100,8000);throw new AssertionError("Expected injection failure");}catch(Exception expected){checks++;}
        check(touch.pending(),"Partial dispatch failure retains cancellation for retry");
        sink.fail=false;touch.cancel(8001);check(!touch.pending(),"Watchdog can recover after a partial dispatch failure");
        TouchRoute route=new TouchRoute();
        route.choose(true,false,0);check(!route.direct(),"Unavailable direct backend selects accessibility");
        route.choose(true,true,1);check(!route.direct(),"A backend becoming ready cannot steal a live gesture");
        route.completed(1);check(route.chosen(),"Held finger pins the backend");
        route.completed(0);route.choose(true,true,2);check(route.direct(),"Next gesture can select a ready direct backend");
        route.choose(false,false,3);check(route.direct(),"Live direct gesture never switches to accessibility");
        route.failed(4);check(!route.chosen(),"Failure ends the current route without replay");
        route.choose(true,true,5);check(!route.direct(),"Next DOWN falls back after direct failure");
        route.reset();route.choose(true,true,10004);check(route.direct(),"Direct retry allowed after bounded cooldown");
        route.failed(10005);route.allowRetry();route.choose(true,true,10006);check(route.direct(),"Explicit recovery can retry direct backend");
        for(String path:args){
            final long[] clock={0};final int[] injected={0};
            DirectTouchState replay=new DirectTouchState(e->{
                check(e.points.size()>=1 && e.points.size()<=2,"Real-trace native pointer count is valid");
                check(e.eventTime>=e.downTime,"Real-trace native timestamps are ordered");injected[0]++;
            });
            TouchBatcher packets=new TouchBatcher(batch->{
                int n=batch.frame.points.size();int[] ids=new int[n];float[] x=new float[n],y=new float[n];boolean[] down=new boolean[n];
                for(int i=0;i<n;i++){TouchFrames.Point point=batch.frame.points.get(i);ids[i]=point.id;x[i]=point.x;y[i]=point.y;down[i]=point.down;}
                try{replay.frame(ids,x,y,down,20000,20000,clock[0]);}catch(Exception failure){throw new AssertionError("Real-trace native stream failed: "+path,failure);}
            });
            for(String line:java.nio.file.Files.readAllLines(java.nio.file.Paths.get(path))){
                line=line.replace("\uFEFF","");
                int start=line.indexOf("motionevent");if(start<0)continue;
                clock[0]=java.time.LocalTime.parse(line.substring(0,12)).toNanoOfDay()/1000000;
                if(packets.deadline()!=0 && packets.deadline()<=clock[0])packets.flush();
                String text=line.substring(start);
                if(TouchInput.isCommit(text)){packets.flush();continue;}
                TouchInput.Event input=TouchInput.parse(text);if(input!=null)check(packets.accept(input,clock[0]),"Real-trace pointer transition accepted");
            }
            packets.flush();replay.cancel(clock[0]+1);check(!replay.pending() && injected[0]>0,"Real trace leaves no native pointers behind");
        }
        System.out.println("PASS "+checks+" bounded touch batching/native pointer stream/latency/recovery checks");
    }
}
