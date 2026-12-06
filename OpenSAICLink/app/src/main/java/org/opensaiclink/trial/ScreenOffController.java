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
    static final String OPTION="shizuku_screen_off";
    static volatile String state="尚未启用物理熄屏";
    static volatile boolean active;
    static volatile long framesWhenOff;
    static volatile String checkResult="";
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
            if(!active) return;
            if(!allowed() || !granted()) { restore(); return; }
            int token=generation;
            io.execute(()->{
                try {
                    IDisplayPower service=remote;
                    if(service==null || !service.heartbeat()) throw new IllegalStateException("Display lease expired");
                } catch(Exception e) { main.post(()->{if(token==generation) fail(e);}); }
            });
            main.postDelayed(this,2000);
        }
    };
    private static final ServiceConnection connection=new ServiceConnection() {
        public void onServiceConnected(ComponentName name,IBinder binder) {
            binding=false;remote=IDisplayPower.Stub.asInterface(binder);state="Shizuku 已就绪";
            if(wanted) switchOff();
        }
        public void onServiceDisconnected(ComponentName name) {
            boolean interrupted=active || wanted;
            remote=null;binding=false;active=false;wanted=false;generation++;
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
                .daemon(true).processNameSuffix("display-power").tag("projection-display").version(BuildConfig.VERSION_CODE*100+2);
        try { binding=true;Shizuku.bindUserService(args,connection); }
        catch(RuntimeException e) { binding=false;fail(e); }
    }
    static void begin(Context c) {
        context=c.getApplicationContext();
        if(!new SettingsStore(c).option(OPTION,false)) return;
        int token=generation;
        main.postDelayed(()->{if(token==generation && allowed() && Status.encoded.get()>0) turnOff(c);},2000);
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
        generation++;wanted=false;active=false;main.removeCallbacks(beat);
        io.execute(()->{
            try {
                IDisplayPower service=remote;if(service!=null) service.restore();
                state="已恢复手机显示";Trace.log("DISPLAY_POWER_RESTORED","Released physical display override");
            } catch(Exception e) { state="亮屏恢复失败；等待熄屏保护自动恢复";Trace.log("DISPLAY_POWER_ERROR",e.toString()); }
        });
    }
    private static void fail(Exception e) {
        restore();state="熄屏失败，沿用已有显示配置";Trace.log("DISPLAY_POWER_ERROR",e.toString());
    }
    private ScreenOffController() {}
}
