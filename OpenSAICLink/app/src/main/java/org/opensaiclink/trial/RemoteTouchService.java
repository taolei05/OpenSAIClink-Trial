package org.opensaiclink.trial;
import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.graphics.*;
import android.os.*;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import java.util.*;
import java.util.concurrent.*;
/** User-enabled gesture relay. No window content or accessibility events are read. */
public final class RemoteTouchService extends AccessibilityService {
    private static final TouchRelayHealth<RemoteTouchService> relay=new TouchRelayHealth<>();
    private final Handler main=new Handler(Looper.getMainLooper());
    static final String DIRECT_TOUCH="direct_touch";
    static volatile String inputState="无障碍触控";
    private static final ThreadPoolExecutor inputIo=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(8),r->{Thread t=new Thread(r,"direct-touch");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private final TouchBatcher batcher=new TouchBatcher(this::enqueue);
    private final ArrayDeque<TouchBatcher.Batch> pending=new ArrayDeque<>();
    private IDisplayPower directService;
    private final TouchRoute route=new TouchRoute();
    private int directHeld;
    private long frameReceivedAt,submittedAt,lastTimingReport,timingFrames,maxTouchQueue,maxTouchResult;

    private final TreeMap<Integer,Pointer> strokes=new TreeMap<>();
    private boolean releasePending,connected;
    private ReturnOverlay returns;
    private String lastGeometry="";
    private static final class Pointer {
        final GestureDescription.StrokeDescription stroke;final float x,y;
        Pointer(GestureDescription.StrokeDescription stroke,float x,float y){this.stroke=stroke;this.x=x;this.y=y;}
    }
    private final Runnable expire=this::release,flushFallback=this::flush;
    private final Runnable gestureTimeout=()->{
        if(relay.expire(this,SystemClock.uptimeMillis())){
            if(route.direct()){route.failed(SystemClock.uptimeMillis());inputState="直接触控超时，等待下一次点击回退";}
            reset();Trace.log("TOUCH_TIMEOUT","Gesture callback missing; cleared relay, awaiting a new DOWN");
            updateReady();
        }
    };
    private final Runnable maintain=new Runnable(){@Override public void run(){
        if(!connected || relay.current()!=RemoteTouchService.this)return;
        updateReady();refreshRotation();if(!allowed())release();main.postDelayed(this,500);
    }};
    @Override protected void onServiceConnected(){
        super.onServiceConnected();Trace.init(this);
        RemoteTouchService previous=relay.current();relay.connect(this);
        if(previous!=null && previous!=this)previous.disconnected();
        reset();connected=true;
        if(returns==null)returns=new ReturnOverlay(this);
        updateReady();
        main.removeCallbacks(maintain);main.post(maintain);Trace.log("TOUCH_SERVICE","User enabled two-pointer relay");
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent ignored){}
    @Override public void onInterrupt(){release();}
    @Override public boolean onUnbind(Intent intent){disconnected();return super.onUnbind(intent);}
    @Override public void onDestroy(){disconnected();super.onDestroy();}
    private void disconnected(){
        connected=false;main.removeCallbacks(maintain);reset();
        if(returns!=null)returns.setEnabled(false,false);
        if(relay.disconnect(this)){
            ScreenOffController.restoreForTouchDisconnect();publishReady(false);
            Trace.log("TOUCH_SERVICE_DISCONNECTED","Gesture relay unbound; waiting for system reconnect");
        }
    }
    private static void publishReady(boolean ready){
        if(Status.touchReady!=ready){Status.touchReady=ready;SessionController.touch(ready);}
    }
    private void updateReady(){
        if(relay.current()!=this)return;
        boolean ready=false;
        try{
            AccessibilityServiceInfo info=getServiceInfo();
            ready=connected && info!=null && (info.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES)!=0;
        }catch(RuntimeException e){Trace.log("TOUCH_CONNECTION_ERROR",e.toString());}
        if(!ready)reset();publishReady(ready);
    }
    static boolean enabled(Context context){
        String value=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if(value==null)return false;
        ComponentName own=new ComponentName(context,RemoteTouchService.class);
        for(String entry:value.split(":"))if(own.equals(ComponentName.unflattenFromString(entry)))return true;
        return false;
    }
    static String connectionLabel(Context context){
        return Status.touchReady?"已连接":enabled(context)?"已开启，服务未连接":"去开启 ›";
    }
    static boolean recoverRelay(){
        RemoteTouchService service=relay.current();
        if(service==null)return false;
        service.main.post(()->{service.reset();service.route.allowRetry();service.updateReady();Trace.log("TOUCH_RECOVER","User reset pending gestures");});
        return true;
    }
    public static void deliver(TouchInput.Event event){
        long received=SystemClock.uptimeMillis();RemoteTouchService s=relay.current();
        if(s!=null)s.main.post(()->s.accept(event,received));
    }
    public static void deliverCommit(){RemoteTouchService s=relay.current();if(s!=null)s.main.post(s::flush);}
    public static void releaseCurrent(){RemoteTouchService s=relay.current();if(s!=null)s.main.post(()->{s.release();s.refreshRotation();});}
    public static void refreshOrientation(){RemoteTouchService s=relay.current();if(s!=null)s.main.post(s::refreshRotation);}
    static void noteUserInteraction(){
        RemoteTouchService s=relay.current();
        if(s!=null && s.returns!=null)s.returns.noteUserInteraction();
    }
    public static void back(){RemoteTouchService s=relay.current();if(s!=null)s.main.post(()->{if(s.allowed()){noteUserInteraction();s.release();s.performGlobalAction(GLOBAL_ACTION_BACK);}});}
    private boolean unlocked(){return !getSystemService(KeyguardManager.class).isKeyguardLocked();}
    private void refreshRotation(){
        boolean unlocked=unlocked();
        if(!unlocked && (ScreenOffController.active || ScreenOffController.rotationActive))ScreenOffController.restoreAll();
        boolean visible=connected && Status.capturing && !Status.localTest && !Status.huPaused && unlocked;
        boolean showHome=getSharedPreferences("trial",MODE_PRIVATE).getBoolean("return_overlay",true);
        if(returns!=null)returns.setEnabled(visible,showHome);
    }
    private boolean allowed(){return connected && relay.current()==this && Status.touchReady && Status.capturing && Status.usbOpen && Status.configured && !Status.huPaused
            && getSharedPreferences("trial",MODE_PRIVATE).getBoolean("touch",true) && unlocked();}
    private float[][] mapFrame(TouchFrames.Frame frame){
        Display display=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        if(display==null)return null;
        Point physical=new Point();display.getRealSize(physical);
        int vw=Status.width,vh=Status.height,cw=Status.contentWidth,ch=Status.contentHeight;
        boolean fill=Status.fillVideo;
        String geometry="video="+vw+"x"+vh+" content="+cw+"x"+ch+" physical="+physical+" rotation="+display.getRotation()+" fill="+fill;
        if(!geometry.equals(lastGeometry)){
            boolean held=directHeld>0 || !strokes.isEmpty();
            lastGeometry=geometry;Trace.async("TOUCH_GEOMETRY",geometry);
            if(held)return null;
        }
        float[][] mapped=new float[frame.points.size()][];
        for(int i=0;i<frame.points.size();i++){
            TouchFrames.Point point=frame.points.get(i);
            mapped[i]=TouchInput.map(new TouchInput.Event(0,point.x,point.y,point.id),vw,vh,cw,ch,physical.x,physical.y,fill);
            if(mapped[i]==null)return null;
            mapped[i][0]=Math.round(mapped[i][0]);mapped[i][1]=Math.round(mapped[i][1]);
        }
        return mapped;
    }
    private void accept(TouchInput.Event event,long received){
        if(!allowed()){release();return;}
        if(event.id!=0 && !getSharedPreferences("trial",MODE_PRIVATE).getBoolean("multitouch",true))return;
        if(!batcher.accept(event,received)){release();Trace.log("TOUCH_REJECT","Invalid transition or more than two pointers");return;}
        noteUserInteraction();
        if(batcher.deadline()!=0 && !main.hasCallbacks(flushFallback))main.postAtTime(flushFallback,batcher.deadline());
        main.removeCallbacks(expire);main.postDelayed(expire,2000);
    }
    private void flush(){main.removeCallbacks(flushFallback);batcher.flush();}
    private void enqueue(TouchBatcher.Batch batch){
        if(!batch.frame.transition && !pending.isEmpty() && !pending.peekLast().frame.transition)pending.removeLast();
        if(pending.size()>=32){release();Trace.log("TOUCH_REJECT","Input queue overflow; released all pointers");return;}
        pending.add(batch);drain();
    }
    private void drain(){
        if(relay.busy(this))return;
        if(releasePending || !allowed()){release();return;}
        TouchBatcher.Batch batch=pending.poll();if(batch==null)return;
        frameReceivedAt=batch.receivedAt;
        if(!route.chosen()){
            boolean requested=getSharedPreferences("trial",MODE_PRIVATE).getBoolean(DIRECT_TOUCH,false);
            directService=requested && route.canTry(SystemClock.uptimeMillis())?ScreenOffController.touchService(this):null;
            route.choose(requested,directService!=null,SystemClock.uptimeMillis());
            inputState=route.direct()?ScreenOffController.backendLabel(this)+" 直接触控":requested?"直接通道待就绪，使用无障碍":"无障碍触控";
        }
        try{
            float[][] mapped=mapFrame(batch.frame);
            if(mapped==null){release();Trace.async("TOUCH_REJECT","Geometry changed; awaiting a new DOWN");return;}
            if(route.direct())submitDirect(batch.frame,mapped);else drainFrame(batch.frame,mapped);
        }catch(RuntimeException e){
            reset();updateReady();Trace.log("TOUCH_BUILD_ERROR",e.toString());
        }
    }
    private void drainFrame(TouchFrames.Frame frame,float[][] mapped){
        boolean changed=frame.points.size()!=strokes.size();
        for(int i=0;i<frame.points.size();i++){
            TouchFrames.Point p=frame.points.get(i);float[] xy=mapped[i];Pointer prior=strokes.get(p.id);
            if(xy==null){release();Trace.log("TOUCH_REJECT","Geometry mismatch or outside content");return;}
            if(prior==null || !p.down || prior.x!=Math.round(xy[0]) || prior.y!=Math.round(xy[1]))changed=true;
        }
        if(!changed){drain();return;}
        GestureDescription.Builder gesture=new GestureDescription.Builder();
        TreeMap<Integer,Pointer> next=new TreeMap<>();Set<Integer> held=new HashSet<>();
        for(int i=0;i<frame.points.size();i++){
            TouchFrames.Point p=frame.points.get(i);float[] xy=mapped[i];
            xy[0]=Math.round(xy[0]);xy[1]=Math.round(xy[1]);
            Pointer previous=strokes.get(p.id);if(previous==null && !p.down){release();return;}
            Path path=new Path();
            if(previous==null)path.moveTo(xy[0],xy[1]);else {path.moveTo(previous.x,previous.y);path.lineTo(xy[0],xy[1]);}
            // Android requires the first step to contain only continuing pointers.
            // Add a new finger one millisecond later, with the same end time.
            GestureDescription.StrokeDescription stroke=previous==null
                    ?new GestureDescription.StrokeDescription(path,strokes.isEmpty()?0:1,strokes.isEmpty()?20:19,p.down)
                    :previous.stroke.continueStroke(path,0,20,p.down);
            gesture.addStroke(stroke);next.put(p.id,new Pointer(stroke,xy[0],xy[1]));if(p.down)held.add(p.id);
        }
        if(!next.keySet().containsAll(strokes.keySet())){release();return;}
        Status.touchMaxPointers=Math.max(Status.touchMaxPointers,next.size());submit(gesture.build(),next,held);
    }
    private void submit(GestureDescription gesture,TreeMap<Integer,Pointer> next,Set<Integer> held){
        submittedAt=SystemClock.uptimeMillis();
        long token=relay.begin(this,submittedAt);strokes.clear();strokes.putAll(next);
        main.removeCallbacks(gestureTimeout);main.postDelayed(gestureTimeout,TouchRelayHealth.RESULT_TIMEOUT_MS);
        try{
        boolean accepted=dispatchGesture(gesture,new GestureResultCallback(){
            @Override public void onCompleted(GestureDescription gesture){
                if(!relay.complete(RemoteTouchService.this,token))return;
                main.removeCallbacks(gestureTimeout);strokes.keySet().retainAll(held);recordTiming();
                route.completed(held.size());
                Status.touchDispatched.incrementAndGet();drain();
            }
            @Override public void onCancelled(GestureDescription gesture){
                if(!relay.complete(RemoteTouchService.this,token))return;reset();Trace.log("TOUCH_CANCELLED","Gesture interrupted by system or another input");
            }
        },main);
        if(!accepted){reset();updateReady();Trace.log("TOUCH_ERROR","dispatchGesture rejected");}
        }catch(RuntimeException e){reset();updateReady();Trace.log("TOUCH_DISPATCH_ERROR",e.toString());}
    }
    private void submitDirect(TouchFrames.Frame frame,float[][] mapped){
        int count=frame.points.size();int[] ids=new int[count];float[] xs=new float[count],ys=new float[count];boolean[] down=new boolean[count];
        for(int i=0;i<count;i++){
            TouchFrames.Point point=frame.points.get(i);float[] xy=mapped[i];
            if(xy==null){release();Trace.log("TOUCH_REJECT","Direct touch geometry changed");return;}
            ids[i]=point.id;xs[i]=Math.round(xy[0]);ys[i]=Math.round(xy[1]);down[i]=point.down;
        }
        IDisplayPower service=directService;
        submittedAt=SystemClock.uptimeMillis();long token=relay.begin(this,submittedAt);
        main.removeCallbacks(gestureTimeout);main.postDelayed(gestureTimeout,TouchRelayHealth.RESULT_TIMEOUT_MS);
        try{inputIo.execute(()->{
            if(!relay.waiting(this,token))return;
            boolean accepted=false;
            try{accepted=service.injectTouch(ScreenOffController.touchLifetime(),ids,xs,ys,down);}
            catch(Exception error){Trace.async("DIRECT_TOUCH_ERROR",error.toString());}
            boolean success=accepted;
            main.post(()->{
                if(!relay.complete(this,token))return;
                main.removeCallbacks(gestureTimeout);
                if(!success){route.failed(SystemClock.uptimeMillis());reset();inputState="直接触控失败，下一次点击使用无障碍";return;}
                directHeld=frame.held();Status.touchMaxPointers=Math.max(Status.touchMaxPointers,count);
                recordTiming();Status.touchDispatched.incrementAndGet();
                if(directHeld==0){directService=null;route.completed(0);}
                drain();
            });
        });}catch(RejectedExecutionException error){route.failed(SystemClock.uptimeMillis());reset();inputState="直接通道繁忙，下一次点击使用无障碍";}
    }
    private void cancelDirect(){
        IDisplayPower service=directService;directService=null;route.reset();directHeld=0;
        if(service!=null)try{inputIo.execute(()->{try{service.cancelTouch();}catch(Exception error){Trace.async("DIRECT_TOUCH_CANCEL_ERROR",error.toString());}});}
        catch(RejectedExecutionException error){Trace.async("DIRECT_TOUCH_CANCEL_ERROR","IPC queue busy; server watchdog will cancel");}
    }
    private void recordTiming(){
        long now=SystemClock.uptimeMillis();timingFrames++;
        maxTouchQueue=Math.max(maxTouchQueue,submittedAt-frameReceivedAt);maxTouchResult=Math.max(maxTouchResult,now-submittedAt);
        if(now-lastTimingReport>=5000){
            Trace.async("TOUCH_TIMING","channel="+inputState+" frames="+timingFrames+" maxQueueMs="+maxTouchQueue
                    +" maxResultMs="+maxTouchResult+" pending="+pending.size()+" sampledLogDrops="+Trace.droppedTouchLogs());
            lastTimingReport=now;timingFrames=0;maxTouchQueue=0;maxTouchResult=0;
        }
    }
    private void reset(){
        relay.reset(this);cancelDirect();releasePending=false;strokes.clear();pending.clear();batcher.clear();route.reset();
        main.removeCallbacks(expire);main.removeCallbacks(flushFallback);main.removeCallbacks(gestureTimeout);
    }
    private void release(){
        pending.clear();batcher.clear();main.removeCallbacks(expire);main.removeCallbacks(flushFallback);
        if(route.direct()){reset();return;}
        if(relay.current()!=this){reset();return;}
        if(relay.busy(this)){releasePending=true;return;}releasePending=false;if(strokes.isEmpty()){route.reset();return;}
        GestureDescription.Builder gesture=new GestureDescription.Builder();TreeMap<Integer,Pointer> next=new TreeMap<>();
        for(Map.Entry<Integer,Pointer> e:strokes.entrySet()){
            Pointer p=e.getValue();Path path=new Path();path.moveTo(p.x,p.y);
            GestureDescription.StrokeDescription stroke=p.stroke.continueStroke(path,0,1,false);
            gesture.addStroke(stroke);next.put(e.getKey(),new Pointer(stroke,p.x,p.y));
        }
        submit(gesture.build(),next,Collections.emptySet());
    }
}
