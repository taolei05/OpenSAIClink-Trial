package org.opensaiclink.trial;

import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import rikka.shizuku.Shizuku;
import com.topjohnwu.superuser.Shell;
import com.topjohnwu.superuser.ipc.RootService;

/** App-side ownership of a short renewable display lease. All power IPC runs off the UI thread. */
final class ScreenOffController {
    static final String FORCE_LANDSCAPE="force_app_landscape";
    private static final String BACKEND="privilege_backend";
    private static final String ROOT_CONSENT="root_authorization_requested";
    static volatile String state="物理熄屏待命（手动控制）";
    static volatile boolean active;
    static volatile long framesWhenOff;
    static volatile String checkResult="";
    static volatile String rotationState="强制横屏待命";
    static volatile boolean rotationActive,rotationCheck;
    private static String rotationWanted;
    private static Runnable rotationReady;
    private static volatile int rotationGeneration;
    private static boolean rotationApplying;
    private static String rotationDispatchedPackage;
    private static int rotationDispatchedDirection=-1;
    private static long rotationRequestId;
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private static final IBinder lifetime=new Binder();
    private static volatile IDisplayPower remote;
    private static Shizuku.UserServiceArgs args;
    private static boolean binding,wanted;
    private static boolean rootAuthorized,rootBinding,localPageResumed;
    private static boolean rootRequesting;
    private static int backendGeneration;
    private static final ServiceConnection rootConnection=new ServiceConnection(){
        public void onServiceConnected(ComponentName name,IBinder binder){
            rootBinding=false;
            if(!useRoot(context)){RootService.unbind(this);return;}
            remote=IDisplayPower.Stub.asInterface(binder);state="Root 已就绪";
            if(wanted)switchOff();
            if(rotationWanted!=null)switchLandscape();
            else holdLocalPage();
        }
        public void onServiceDisconnected(ComponentName name){
            rootBinding=false;
            if(!useRoot(context))return;
            remote=null;active=false;wanted=false;generation++;
            rotationActive=false;rotationApplying=false;rotationWanted=null;rotationGeneration++;rotationRequestId++;
            state="Root 服务已断开";main.removeCallbacks(beat);
        }
    };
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
            if(useRoot(context))return;
            binding=false;remote=IDisplayPower.Stub.asInterface(binder);state="Shizuku 已就绪";
            if(wanted) switchOff();
            if(rotationWanted!=null)switchLandscape();
        }
        public void onServiceDisconnected(ComponentName name) {
            if(useRoot(context))return;
            boolean interrupted=active || wanted;
            remote=null;binding=false;active=false;wanted=false;generation++;
            rotationActive=false;rotationApplying=false;rotationWanted=null;rotationGeneration++;rotationRequestId++;
            main.removeCallbacks(beat);state=interrupted?"熄屏服务已断开，请确认手机已亮屏":"熄屏服务待命";
            Trace.log("DISPLAY_POWER_DISCONNECTED",interrupted?"Display watchdog will release expired lease":"Idle display service released");
        }
    };
    static boolean granted() {
        if(useRoot(context))return rootAuthorized;
        try { return Shizuku.pingBinder() && !Shizuku.isPreV11()
                && Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED; }
        catch(RuntimeException e) { return false; }
    }
    static String permissionState() {
        if(useRoot(context))return rootAuthorized?(remote!=null?"Root 已授权并连接":"Root 已授权，服务待连接"):"请点击授权 Root，在超级用户管理器中允许本应用";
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
        if(useRoot(context)){
            if(!rootAuthorized && !rootRequesting && context.getSharedPreferences("trial",Context.MODE_PRIVATE).getBoolean(ROOT_CONSENT,false)){
                requestRoot(context);return;
            }
            if(!rootAuthorized || remote!=null || rootBinding)return;
            rootBinding=true;
            int token=backendGeneration;
            try{
                RootService.bind(new Intent(context,RootDisplayService.class).addCategory(RootService.CATEGORY_DAEMON_MODE),rootConnection);
                main.postDelayed(()->{if(token==backendGeneration && rootBinding){rootBinding=false;state="Root 服务连接超时，请重新授权";}},10000);
            }catch(RuntimeException e){rootBinding=false;fail(e);}
            return;
        }
        if(!granted() || remote!=null || binding) return;
        args=new Shizuku.UserServiceArgs(new ComponentName(context,DisplayPowerService.class))
                .daemon(true).processNameSuffix("display-power").tag("projection-display").version(BuildConfig.VERSION_CODE*100+7);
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
    private static boolean rotationAllowed(){return context!=null && (rotationCheck || allowed()
            || (localPageResumed && ProjectionRotation.isLocked(context))
            || (ProjectionRotation.isLocked(context) && Status.capturing && Status.touchReady && Status.usbOpen && Status.configured))
            && !context.getSystemService(KeyguardManager.class).isKeyguardLocked();}
    static void restoreForSourcePause(){restore();if(context==null || !ProjectionRotation.isLocked(context))releaseLandscape();}
    static void restoreForTouchDisconnect(){
        restore();
        if(Status.capturing || !localPageResumed || context==null || !ProjectionRotation.isLocked(context))releaseLandscape();
    }
    static void refreshLandscapeDirection(Context c){
        context=c.getApplicationContext();
        if(!ProjectionRotation.isLocked(context) && !Status.capturing && !rotationCheck){releaseLandscape();return;}
        if(rotationWanted!=null && rotationActive)switchLandscape();
        else holdLocalPage();
    }
    static boolean useRoot(Context c){return c!=null && "root".equals(c.getSharedPreferences("trial",Context.MODE_PRIVATE).getString(BACKEND,"shizuku"));}
    static String backendLabel(Context c){return useRoot(c)?"Root":"Shizuku";}
    static IDisplayPower touchService(Context c){
        context=c.getApplicationContext();
        if(remote==null)prepare(c);
        return granted()?remote:null;
    }
    static IBinder touchLifetime(){return lifetime;}
    static void selectBackend(Context c,boolean root){
        context=c.getApplicationContext();
        if(useRoot(context)==root)return;
        RemoteTouchService.releaseCurrent();
        restoreAll();
        IDisplayPower previous=remote;remote=null;binding=false;rootBinding=false;backendGeneration++;
        context.getSharedPreferences("trial",Context.MODE_PRIVATE).edit().putString(BACKEND,root?"root":"shizuku").apply();
        io.execute(()->{try{if(previous!=null){previous.restore();previous.releaseLandscape();}}catch(Exception e){Trace.log("PRIVILEGE_SWITCH_RESTORE",e.toString());}});
        try{RootService.unbind(rootConnection);}catch(RuntimeException ignored){}
        if(args!=null)try{Shizuku.unbindUserService(args,connection,false);}catch(RuntimeException ignored){}
        state=root?"Root 待授权":"Shizuku 待授权";rotationState="方向策略待命";
        if(granted())prepare(context);
    }
    static void requestRoot(Context c){
        context=c.getApplicationContext();
        if(!useRoot(context) || rootRequesting)return;
        rootRequesting=true;
        int token=backendGeneration;state="正在请求 Root 授权…";
        Shell.GetShellCallback callback=shell->{
            rootRequesting=false;
            if(token!=backendGeneration || !useRoot(context))return;
            rootAuthorized=shell.isRoot();
            context.getSharedPreferences("trial",Context.MODE_PRIVATE).edit().putBoolean(ROOT_CONSENT,rootAuthorized).apply();
            state=rootAuthorized?"Root 已授权，正在连接显示服务…":"Root 未授权，请在超级用户管理器中允许本应用";
            if(rootAuthorized)prepare(context);
        };
        io.execute(()->{
            try{
                Shell cached=Shell.getCachedShell();
                if(cached!=null && !cached.isRoot())cached.close();
                Shell.getShell(main::post,callback);
            }catch(Exception e){main.post(()->{rootRequesting=false;state="Root 授权失败，请在超级用户管理器中检查";Trace.log("ROOT_PERMISSION_ERROR",e.toString());});}
        });
    }
    static void localPage(Context c,boolean resumed){
        context=c.getApplicationContext();localPageResumed=resumed;
        if(resumed && useRoot(context) && !rootAuthorized)prepare(context);
        if(resumed)holdLocalPage();
        else main.postDelayed(()->{if(!localPageResumed && !Status.capturing && !rotationCheck)releaseLandscape();},500);
    }
    private static void holdLocalPage(){
        if(context==null || !localPageResumed || !ProjectionRotation.isLocked(context) || rotationCheck || !granted())return;
        // A local lifecycle callback must not replace an app request waiting to launch.
        if(Status.capturing && rotationWanted!=null && !context.getPackageName().equals(rotationWanted))return;
        if(sameRotationRequest(context.getPackageName(),ProjectionRotation.direction(context)) && (rotationActive || rotationApplying))return;
        holdLandscape(context,context.getPackageName(),()->{});
    }
    private static boolean sameRotationRequest(String pkg,int direction){
        return pkg.equals(rotationDispatchedPackage) && direction==rotationDispatchedDirection;
    }
    static void holdLandscape(Context c,String pkg,Runnable ready) {
        context=c.getApplicationContext();
        if(!rotationAllowed() || !granted()){rotationState="需要 Shizuku 授权及有效投屏";ready.run();return;}
        rotationWanted=pkg;rotationReady=ready;
        long request=++rotationRequestId;
        if(remote==null)prepare(c);else switchLandscape();
        main.postDelayed(()->{
            if(request==rotationRequestId && rotationReady!=null){Runnable callback=rotationReady;releaseLandscape();rotationState="强制横屏超时，沿用应用方向";callback.run();}
        },7000);
    }
    private static void switchLandscape() {
        if(rotationWanted==null || !rotationAllowed())return;
        String pkg=rotationWanted;int direction=ProjectionRotation.direction(context);
        if(sameRotationRequest(pkg,direction)){
            if(rotationApplying)return;
            if(rotationActive){Runnable callback=rotationReady;rotationReady=null;if(callback!=null)callback.run();return;}
        }
        int token=++rotationGeneration;
        rotationApplying=true;rotationDispatchedPackage=pkg;rotationDispatchedDirection=direction;
        io.execute(()->{
            try {
                IDisplayPower service=remote;if(token!=rotationGeneration || service==null)return;
                service.holdLandscape(lifetime,pkg,direction);
                main.post(()->{if(token==rotationGeneration){rotationApplying=false;rotationActive=true;rotationState="已锁定"+ProjectionRotation.directionLabel(context);Trace.log("FORCED_ROTATION_ON","Shared landscape direction="+direction);main.removeCallbacks(beat);main.post(beat);Runnable callback=rotationReady;rotationReady=null;if(callback!=null)callback.run();}});
            }catch(Exception e){main.post(()->{if(token==rotationGeneration){Runnable callback=rotationReady;releaseLandscape();rotationState="强制横屏失败，沿用应用方向";Trace.log("FORCED_ROTATION_ERROR",e.toString());if(callback!=null)callback.run();}});}
        });
    }
    static void releaseLandscape() {
        if(!rotationActive && !rotationApplying && rotationWanted==null)return;
        int token=++rotationGeneration;rotationRequestId++;
        rotationActive=false;rotationApplying=false;rotationWanted=null;rotationReady=null;
        rotationDispatchedPackage=null;rotationDispatchedDirection=-1;
        IDisplayPower service=remote;
        io.execute(()->{try{if(service!=null)service.releaseLandscape();main.post(()->{if(token==rotationGeneration)rotationState="已恢复应用方向策略";});}
            catch(Exception e){Trace.log("FORCED_ROTATION_RESTORE_ERROR",e.toString());}});
    }
    static void restoreAll(){restore();releaseLandscape();}
    private static void fail(Exception e) {
        restore();state="熄屏失败，沿用已有显示配置";Trace.log("DISPLAY_POWER_ERROR",e.toString());
    }
    private ScreenOffController() {}
}
