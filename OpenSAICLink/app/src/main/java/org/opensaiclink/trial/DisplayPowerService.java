package org.opensaiclink.trial;

import android.content.Context;
import android.content.ComponentName;
import android.os.Binder;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import java.io.IOException;

/** Shizuku UserService: only fixed main-display operations, no general shell API. */
public final class DisplayPowerService extends IDisplayPower.Stub {
    private final int ownerUid;
    private volatile long lastActivity=SystemClock.elapsedRealtime();
    private IBinder client;
    private final DisplayPowerLease lease=new DisplayPowerLease(new PhysicalPanel(),8000);
    private DisplayPowerLease rotation=new DisplayPowerLease(new ForcedRotation(DisplayPowerService::wm),8000);
    private String targetPackage;
    private long launchGrace;
    private final IBinder.DeathRecipient death=()->{ recover(); if(!pending()) System.exit(0); };

    public DisplayPowerService(Context context) {
        ownerUid=context.getApplicationInfo().uid;
        Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(()->{
            try { maintain(); }
            catch(Exception e) { Log.e("OpenSAICLink","DISPLAY_WATCHDOG",e); }
        },1,1,TimeUnit.SECONDS);
    }
    private synchronized void maintain() throws Exception {
        long now=SystemClock.elapsedRealtime();
        try { lease.expire(now); } finally { rotation.expire(now); }
        if(rotation.pending() && now>launchGrace) {
            try { if(!targetPackage.equals(topPackage()))rotation.restore(); }
            catch(Exception e) { rotation.restore();throw e; }
        }
        if(!pending() && now-lastActivity>15000)System.exit(0);
    }
    private boolean pending(){return lease.pending() || rotation.pending();}
    private void enforceOwner() { if(Binder.getCallingUid()!=ownerUid) throw new SecurityException("Wrong display client"); }
    @Override public synchronized void turnOff(IBinder token) {
        enforceOwner();
        try {
            attach(token);
            lease.start(SystemClock.elapsedRealtime());
            lastActivity=SystemClock.elapsedRealtime();
        } catch(Exception e) { recover(); throw new IllegalStateException("Display power off failed",e); }
    }
    @Override public boolean heartbeat() {
        enforceOwner();
        try { return lease.heartbeat(SystemClock.elapsedRealtime()); }
        catch(Exception e) { throw new IllegalStateException("Display lease expired",e); }
    }
    @Override public synchronized void restore() {
        enforceOwner();
        try { lease.restore();lastActivity=SystemClock.elapsedRealtime(); }
        catch(Exception e) { throw new IllegalStateException("Display restoration still pending",e); }
    }
    private void attach(IBinder token) throws Exception {
        if(token==null)throw new IllegalArgumentException("Missing recovery token");
        if(client!=token) { recover();token.linkToDeath(death,0);client=token; }
    }
    @Override public synchronized void holdLandscape(IBinder token,String pkg) {
        enforceOwner();
        if(pkg==null || pkg.length()>256 || !pkg.matches("[A-Za-z0-9_.]+"))throw new IllegalArgumentException("Invalid package");
        try {
            attach(token);
            rotation.restore();
            targetPackage=pkg;
            rotation=new DisplayPowerLease(new AppOrientation(pkg,new ForcedRotation(DisplayPowerService::wm),new AndroidOrientationCompat()),8000);
            rotation.start(SystemClock.elapsedRealtime());lastActivity=SystemClock.elapsedRealtime();
            launchGrace=lastActivity+4000;
        }catch(Exception e){Log.e("OpenSAICLink","FORCED_ROTATION_APPLY_ERROR",e);throw new IllegalStateException("Cannot force landscape: "+e+(e.getCause()==null?"":" / "+e.getCause()),e);}
    }
    @Override public synchronized boolean rotationHeartbeat() {
        enforceOwner();
        try{return rotation.heartbeat(SystemClock.elapsedRealtime());}
        catch(Exception e){throw new IllegalStateException("Rotation restoration pending",e);}
    }
    @Override public synchronized void releaseLandscape() {
        enforceOwner();
        try{rotation.restore();lastActivity=SystemClock.elapsedRealtime();}
        catch(Exception e){throw new IllegalStateException("Rotation restoration pending",e);}
    }
    private synchronized void recover() {
        try { lease.restore(); }
        catch(Exception e) { Log.e("OpenSAICLink","DISPLAY_RESTORE_ERROR",e); }
        try { rotation.restore(); }
        catch(Exception e) { Log.e("OpenSAICLink","FORCED_ROTATION_RESTORE_ERROR",e); }
        if(client!=null) { client.unlinkToDeath(death,0); client=null; }
        lastActivity=SystemClock.elapsedRealtime();
    }
    @Override public void destroy() { recover(); if(!pending()) System.exit(0); }
    private static String topPackage() throws Exception {
        IBinder binder=(IBinder)Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"activity_task");
        Class<?> api=Class.forName("android.app.IActivityTaskManager");
        Object manager=Class.forName("android.app.IActivityTaskManager$Stub").getMethod("asInterface",IBinder.class).invoke(null,binder);
        Object task=api.getMethod("getFocusedRootTaskInfo").invoke(manager);
        if(task==null)return "";
        ComponentName top=(ComponentName)task.getClass().getField("topActivity").get(task);
        return top==null?"":top.getPackageName();
    }
    private static String wm(String... args) throws Exception {
        ArrayList<String> command=new ArrayList<>();command.add("/system/bin/wm");java.util.Collections.addAll(command,args);
        return command(command.toArray(new String[0]));
    }
    static String command(String... args) throws Exception {
        Process process=new ProcessBuilder(args).redirectErrorStream(true).start();
        java.util.concurrent.FutureTask<byte[]> reader=new java.util.concurrent.FutureTask<>(()->process.getInputStream().readNBytes(2*1024*1024));
        Thread drain=new Thread(reader,"orientation-command");drain.setDaemon(true);drain.start();
        try {
            if(!process.waitFor(3,TimeUnit.SECONDS))throw new IOException("Orientation command timeout");
            byte[] data=reader.get(1,TimeUnit.SECONDS);
            if(data.length>=2*1024*1024)throw new IOException("Orientation response too large");
            String output=new String(data,StandardCharsets.UTF_8).trim();
            if(process.exitValue()!=0 || output.startsWith("Error") || output.contains("Exception"))throw new IOException("Window manager command rejected");
            return output;
        }finally{process.destroy();}
    }
}
