package org.opensaiclink.trial;

import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import rikka.shizuku.Shizuku;

/** App-side ownership of a short renewable display lease. All power IPC runs off the UI thread. */
final class ScreenOffController {
    static final String FORCE_LANDSCAPE="force_app_landscape";
    static volatile String state="物理熄屏待命（手动控制）";
    static volatile boolean active;
    static volatile long framesWhenOff;
    static volatile String checkResult="";
    static volatile String rotationState="强制横屏待命";
    static volatile boolean rotationActive,rotationCheck;
    private static String rotationWanted;
    private static Runnable rotationReady;
    private static volatile int rotationGeneration;
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private static final IBinder lifetime=new Binder();
    private static volatile IDisplayPower remote;
    private static Shizuku.UserServiceArgs args;
    private static boolean binding,wanted;
    private static volatile int generation;
    private static Context context;
    private static final Runnable beat=new Runnable() {
        public void run() {
            if(!active && !rotationActive) return;
            if(active && (!allowed() || !granted()))restore();
            if(rotationActive && (!rotationAllowed() || !granted()))releaseLandscape();
            int token=generation;
            int rt=rotationGeneration;
            io.execute(()->{
                try {
                    IDisplayPower service=remote;
                    if(active && (service==null || !service.heartbeat())) throw new IllegalStateException("Display lease expired");
                } catch(Exception e) { main.post(()->{if(token==generation) fail(e);}); }
                try {
                    IDisplayPower service=remote;
                    if(rotationActive && (service==null || !service.rotationHeartbeat()))main.post(()->{
                        if(rt==rotationGeneration){rotationActive=false;rotationWanted=null;rotationState="已离开应用，强制横屏已释放";}
                    });
                }catch(Exception e){main.post(()->{if(rt==rotationGeneration){releaseLandscape();rotationState="强制横屏失败";Trace.log("FORCED_ROTATION_ERROR",e.toString());}});}
            });
            if(active || rotationActive)main.postDelayed(this,2000);
        }
    };
    private static final ServiceConnection connection=new ServiceConnection() {
        public void onServiceConnected(ComponentName name,IBinder binder) {
            binding=false;remote=IDisplayPower.Stub.asInterface(binder);state="Shizuku 已就绪";
            if(wanted) switchOff();
            if(rotationWanted!=null)switchLandscape();
        }
        public void onServiceDisconnected(ComponentName name) {
            boolean interrupted=active || wanted;
            remote=null;binding=false;active=false;wanted=false;generation++;
            rotationActive=false;rotationWanted=null;rotationGeneration++;
            main.removeCallbacks(beat);state=interrupted?"熄屏服务已断开，请确认手机已亮屏":"熄屏服务待命";
            Trace.log("DISPLAY_POWER_DISCONNECTED",interrupted?"Display watchdog will release expired lease":"Idle display service released");
        }
    };
    static boolean granted() {
        try { return Shizuku.pingBinder() && !Shizuku.isPreV11()
                && Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED; }
        catch(RuntimeException e) { return false; }
    }
    static String permissionState() {
        try { return !Shizuku.pingBinder()?"Shizuku 未运行或尚未连接":granted()?"Shizuku 已授权":"请授权 Shizuku"; }
        catch(RuntimeException e) { return "Shizuku 暂不可用"; }
    }
    private static boolean allowed() {
        return context!=null && Status.capturing && Status.touchReady && !Status.huPaused
                && (Status.localTest || (Status.usbOpen && Status.configured))
                && !context.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    static void prepare(Context c) {
        context=c.getApplicationContext();
        if(!granted() || remote!=null || binding) return;
        args=new Shizuku.UserServiceArgs(new ComponentName(context,DisplayPowerService.class))
                .daemon(true).processNameSuffix("display-power").tag("projection-display").version(BuildConfig.VERSION_CODE*100+6);
        try { binding=true;Shizuku.bindUserService(args,connection); }
        catch(RuntimeException e) { binding=false;fail(e); }
    }
    static void turnOff(Context c) {
        context=c.getApplicationContext();
        if(!allowed()) { state="请先解锁手机并开始投屏";return; }
        if(!granted()) { state=permissionState()+"；沿用已有显示配置";return; }
        wanted=true;state="正在关闭手机物理屏幕…";
        if(remote==null) prepare(c);else switchOff();
    }
    private static void switchOff() {
        if(!wanted || !allowed()) return;
        int token=++generation;
        io.execute(()->{
            try {
                IDisplayPower service=remote;
                if(token!=generation || service==null) return;
                service.turnOff(lifetime);
                main.post(()->{
                    if(token!=generation) return;
                    framesWhenOff=Status.encoded.get();active=true;state="手机物理屏幕已关闭；正在继续采集";
                    Trace.log("DISPLAY_POWER_OFF","Shizuku main display power override; encoded="+Status.encoded.get());
                    main.removeCallbacks(beat);main.post(beat);
                });
            } catch(Exception e) { main.post(()->{if(token==generation) fail(e);}); }
        });
    }
    static void restore() {
        generation++;wanted=false;active=false;main.removeCallbacks(beat);if(rotationActive)main.post(beat);
        io.execute(()->{
            try {
                IDisplayPower service=remote;if(service!=null) service.restore();
                state="已恢复手机显示";Trace.log("DISPLAY_POWER_RESTORED","Released physical display override");
            } catch(Exception e) { state="亮屏恢复失败；等待熄屏保护自动恢复";Trace.log("DISPLAY_POWER_ERROR",e.toString()); }
        });
    }
    private static boolean rotationAllowed(){return context!=null && (rotationCheck || allowed())
            && !context.getSystemService(KeyguardManager.class).isKeyguardLocked();}
    static void holdLandscape(Context c,String pkg,Runnable ready) {
        context=c.getApplicationContext();
        if(!rotationAllowed() || !granted()){rotationState="需要 Shizuku 授权及有效投屏";ready.run();return;}
        rotationWanted=pkg;rotationReady=ready;
        if(remote==null)prepare(c);else switchLandscape();
        main.postDelayed(()->{
            if(rotationReady==ready){Runnable callback=rotationReady;releaseLandscape();rotationState="强制横屏超时，沿用应用方向";callback.run();}
        },7000);
    }
    private static void switchLandscape() {
        if(rotationWanted==null || !rotationAllowed())return;
        String pkg=rotationWanted;int token=++rotationGeneration;
        io.execute(()->{
            try {
                IDisplayPower service=remote;if(token!=rotationGeneration || service==null)return;
                service.holdLandscape(lifetime,pkg);
                main.post(()->{if(token==rotationGeneration){rotationActive=true;rotationState="已启用应用强制横屏";Trace.log("FORCED_ROTATION_ON","Landscape policy active for selected app");main.removeCallbacks(beat);main.post(beat);Runnable callback=rotationReady;rotationReady=null;if(callback!=null)callback.run();}});
            }catch(Exception e){main.post(()->{if(token==rotationGeneration){Runnable callback=rotationReady;releaseLandscape();rotationState="强制横屏失败，沿用应用方向";Trace.log("FORCED_ROTATION_ERROR",e.toString());if(callback!=null)callback.run();}});}
        });
    }
    static void releaseLandscape() {
        rotationGeneration++;rotationActive=false;rotationWanted=null;rotationReady=null;
        io.execute(()->{try{IDisplayPower service=remote;if(service!=null)service.releaseLandscape();rotationState="已恢复应用方向策略";}
            catch(Exception e){Trace.log("FORCED_ROTATION_RESTORE_ERROR",e.toString());}});
    }
    static void restoreAll(){restore();releaseLandscape();}
    private static void fail(Exception e) {
        restore();state="熄屏失败，沿用已有显示配置";Trace.log("DISPLAY_POWER_ERROR",e.toString());
    }
    private ScreenOffController() {}
}
