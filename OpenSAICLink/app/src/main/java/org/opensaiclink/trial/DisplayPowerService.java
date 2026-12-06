package org.opensaiclink.trial;

import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Shizuku UserService: only fixed main-display operations, no general shell API. */
public final class DisplayPowerService extends IDisplayPower.Stub {
    private final int ownerUid;
    private volatile long lastActivity=SystemClock.elapsedRealtime();
    private IBinder client;
    private final DisplayPowerLease lease=new DisplayPowerLease(new PhysicalPanel(),8000);
    private final IBinder.DeathRecipient death=()->{ recover(); if(!lease.pending()) System.exit(0); };

    public DisplayPowerService(Context context) {
        ownerUid=context.getApplicationInfo().uid;
        Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(()->{
            try { maintain(); }
            catch(Exception e) { Log.e("OpenSAICLink","DISPLAY_WATCHDOG",e); }
        },1,1,TimeUnit.SECONDS);
    }
    private synchronized void maintain() throws Exception {
        long now=SystemClock.elapsedRealtime();lease.expire(now);
        if(!lease.pending() && now-lastActivity>15000)System.exit(0);
    }
    private void enforceOwner() { if(Binder.getCallingUid()!=ownerUid) throw new SecurityException("Wrong display client"); }
    @Override public synchronized void turnOff(IBinder token) {
        enforceOwner();
        if(token==null) throw new IllegalArgumentException("Missing recovery token");
        try {
            if(client!=token) { restore(); token.linkToDeath(death,0); client=token; }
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
        enforceOwner(); recover();
        if(lease.pending()) throw new IllegalStateException("Display restoration still pending");
    }
    private synchronized void recover() {
        try { lease.restore(); }
        catch(Exception e) { Log.e("OpenSAICLink","DISPLAY_RESTORE_ERROR",e); }
        if(client!=null) { client.unlinkToDeath(death,0); client=null; }
        lastActivity=SystemClock.elapsedRealtime();
    }
    @Override public void destroy() { recover(); if(!lease.pending()) System.exit(0); }
}
