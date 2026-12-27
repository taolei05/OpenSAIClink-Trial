package org.opensaiclink.trial;

import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.os.Binder;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.lang.reflect.Method;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Fixed, UID-checked touch IPC. It never runs arbitrary commands. */
final class DirectInputService {
    private final Context context;
    private final DirectTouchState touch=new DirectTouchState(this::inject);
    private IBinder client;
    private int rotation=android.view.Surface.ROTATION_0;
    private Object manager;
    private Method inject,setDisplay;
    private final IBinder.DeathRecipient death=()->cancel();
    DirectInputService(Context context){
        this.context=context;
        Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"touch-watchdog");t.setDaemon(true);return t;})
                .scheduleWithFixedDelay(()->{
                    try{maintain();}catch(Exception e){Log.e("OpenSAICLink","DIRECT_TOUCH_RECOVERY",e);}
                },250,250,TimeUnit.MILLISECONDS);
    }
    synchronized boolean pending(){return touch.pending();}
    synchronized boolean frame(IBinder token,int[] ids,float[] xs,float[] ys,boolean[] down){
        long identity=Binder.clearCallingIdentity();
        try{
            if(token==null || !token.isBinderAlive())throw new IllegalArgumentException("Missing touch lifetime");
            if(context.getSystemService(KeyguardManager.class).isKeyguardLocked())throw new IllegalStateException("Phone locked");
            Display display=context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            if(display==null)throw new IllegalStateException("No main display");
            if(client!=token){
                touch.cancel(SystemClock.uptimeMillis());
                if(client!=null)client.unlinkToDeath(death,0);
                token.linkToDeath(death,0);client=token;
            }
            if(touch.pending() && rotation!=display.getRotation())throw new IllegalStateException("Display rotated during touch");
            Point size=new Point();display.getRealSize(size);rotation=display.getRotation();
            touch.frame(ids,xs,ys,down,size.x,size.y,SystemClock.uptimeMillis());return true;
        }catch(Exception e){
            cancel();Log.w("OpenSAICLink","DIRECT_TOUCH_REJECTED",e);return false;
        }finally{Binder.restoreCallingIdentity(identity);}
    }
    private synchronized void maintain() throws Exception {
        if(!touch.pending())return;
        if(context.getSystemService(KeyguardManager.class).isKeyguardLocked())touch.cancel(SystemClock.uptimeMillis());
        else touch.expire(SystemClock.uptimeMillis());
    }
    synchronized void cancel(){
        long identity=Binder.clearCallingIdentity();
        try{touch.cancel(SystemClock.uptimeMillis());}
        catch(Exception e){Log.e("OpenSAICLink","DIRECT_TOUCH_CANCEL",e);}
        finally{Binder.restoreCallingIdentity(identity);}
    }
    private void inject(DirectTouchState.Event event) throws Exception {
        if(manager==null){
            Class<?> api=Class.forName(android.os.Build.VERSION.SDK_INT>=34
                    ?"android.hardware.input.InputManagerGlobal":"android.hardware.input.InputManager");
            manager=api.getMethod("getInstance").invoke(null);
            inject=api.getMethod("injectInputEvent",InputEvent.class,int.class);
            setDisplay=MotionEvent.class.getMethod("setDisplayId",int.class);
        }
        int count=event.points.size();
        MotionEvent.PointerProperties[] properties=new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coords=new MotionEvent.PointerCoords[count];
        for(int i=0;i<count;i++){
            DirectTouchState.Point point=event.points.get(i);
            properties[i]=new MotionEvent.PointerProperties();properties[i].id=point.id;properties[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
            int action=event.action & MotionEvent.ACTION_MASK,index=(event.action & MotionEvent.ACTION_POINTER_INDEX_MASK)>>MotionEvent.ACTION_POINTER_INDEX_SHIFT;
            boolean released=action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL || (action==MotionEvent.ACTION_POINTER_UP && i==index);
            coords[i]=new MotionEvent.PointerCoords();coords[i].x=point.x;coords[i].y=point.y;coords[i].pressure=released?0:1;coords[i].size=1;
        }
        MotionEvent motion=MotionEvent.obtain(event.downTime,event.eventTime,event.action,count,properties,coords,
                0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        try{
            setDisplay.invoke(motion,Display.DEFAULT_DISPLAY);
            if(!Boolean.TRUE.equals(inject.invoke(manager,motion,0)))throw new IllegalStateException("Input injection rejected");
        }
        finally{motion.recycle();}
    }
}
