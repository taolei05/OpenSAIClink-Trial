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
    private final DirectInputService input;
    private final WindowRotationCommands rotationCommands;
    private volatile long lastActivity=SystemClock.elapsedRealtime();
    private IBinder client;
    private final DisplayPowerLease lease=new DisplayPowerLease(new PhysicalPanel(),8000);
    private final RotationLease rotation;
    private long launchGrace;
    private final IBinder.DeathRecipient death=()->{ recover(); if(!pending()) System.exit(0); };

    public DisplayPowerService(Context context) {
        ownerUid=context.getApplicationInfo().uid;
        input=new DirectInputService(context);
        rotationCommands=new WindowRotationCommands(DisplayPowerService::command,this::legacyFixedPolicy);
        rotation=new RotationLease(this::newRotationPolicy,8000);
        Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(()->{
            try { maintain(); }
            catch(Exception e) { Log.e("OpenSAICLink","DISPLAY_WATCHDOG",e); }
        },1,1,TimeUnit.SECONDS);
    }
    private synchronized void maintain() throws Exception {
        long now=SystemClock.elapsedRealtime();
        try { lease.expire(now); } finally { rotation.expire(now); }
        if(rotation.pending() && now>launchGrace) {
            try { if(!rotation.target().equals(topPackage()))rotation.restore(); }
            catch(Exception e) { rotation.restore();throw e; }
        }
        if(!pending() && now-lastActivity>15000)System.exit(0);
    }
    private boolean pending(){return lease.pending() || rotation.pending() || input.pending();}
    @Override public boolean injectTouch(IBinder token,int[] ids,float[] xs,float[] ys,boolean[] down){
        enforceOwner();lastActivity=SystemClock.elapsedRealtime();return input.frame(token,ids,xs,ys,down);
    }
    @Override public void cancelTouch(){enforceOwner();input.cancel();}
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
    @Override public synchronized void holdLandscape(IBinder token,String pkg,int direction) {
        enforceOwner();
        if(pkg==null || pkg.length()>256 || !pkg.matches("[A-Za-z0-9_.]+"))throw new IllegalArgumentException("Invalid package");
        if(direction!=ProjectionDirection.LEFT && direction!=ProjectionDirection.RIGHT)throw new IllegalArgumentException("Invalid landscape direction");
        try {
            attach(token);
            long now=SystemClock.elapsedRealtime();
            boolean changed=rotation.hold(pkg,direction,now);lastActivity=now;
            if(changed)launchGrace=now+4000;
        }catch(Exception e){Log.e("OpenSAICLink","FORCED_ROTATION_APPLY_ERROR",e);throw new IllegalStateException("Cannot force landscape: "+e+(e.getCause()==null?"":" / "+e.getCause()),e);}
    }
    private RotationLease.Policy newRotationPolicy(String pkg,int direction){
        ForcedRotation display=new ForcedRotation(rotationCommands,direction);
        DisplayPowerLease.Panel panel=android.os.Build.VERSION.SDK_INT>=34
                ?new AppOrientation(pkg,display,new AndroidOrientationCompat()):display;
        return new RotationLease.Policy(){
            public void off() throws Exception {panel.off();}
            public void restore() throws Exception {panel.restore();}
            public void enforce() throws Exception {display.enforce();}
        };
    }
    @Override public synchronized boolean rotationHeartbeat() {
        enforceOwner();
        try{
            return rotation.heartbeat(SystemClock.elapsedRealtime());
        }
        catch(Exception e){throw new IllegalStateException("Rotation restoration pending",e);}
    }
    @Override public synchronized void releaseLandscape() {
        enforceOwner();
        try{rotation.restore();lastActivity=SystemClock.elapsedRealtime();}
        catch(Exception e){throw new IllegalStateException("Rotation restoration pending",e);}
    }
    private synchronized void recover() {
        input.cancel();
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
        String method=android.os.Build.VERSION.SDK_INT>=31?"getFocusedRootTaskInfo":"getFocusedStackInfo";
        Object task=api.getMethod(method).invoke(manager);
        if(task==null)return "";
        ComponentName top=(ComponentName)task.getClass().getField("topActivity").get(task);
        return top==null?"":top.getPackageName();
    }
    private String legacyFixedPolicy() throws Exception {
        Class<?> global=Class.forName("android.hardware.display.DisplayManagerGlobal");
        Object manager=global.getMethod("getInstance").invoke(null);
        Object info=global.getMethod("getDisplayInfo",int.class).invoke(manager,0);
        if(info==null)throw new IllegalStateException("Default display unavailable");
        String unique=(String)info.getClass().getField("uniqueId").get(info);
        String name=(String)info.getClass().getField("name").get(info);
        java.nio.file.Path path=java.nio.file.Paths.get("/data/system/display_settings.xml");
        byte[] data;
        try(java.io.InputStream input=java.nio.file.Files.newInputStream(path)){data=StreamBytes.readAtMost(input,2*1024*1024);}
        catch(java.nio.file.NoSuchFileException e){return "default";}
        if(data.length>=2*1024*1024)throw new IOException("Display settings too large");
        org.xmlpull.v1.XmlPullParser parser=android.util.Xml.newPullParser();
        parser.setInput(new java.io.ByteArrayInputStream(data),"UTF-8");
        String value=null;boolean portIdentifiers=false;
        for(int event=parser.getEventType();event!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT;event=parser.next()){
            if(event!=org.xmlpull.v1.XmlPullParser.START_TAG)continue;
            if(parser.getName().equals("config"))portIdentifiers="1".equals(parser.getAttributeValue(null,"identifier"));
            if(!parser.getName().equals("display"))continue;
            String identifier=parser.getAttributeValue(null,"name");
            if((portIdentifiers?"port:0":unique).equals(identifier) || name.equals(identifier))value=parser.getAttributeValue(null,"fixedToUserRotation");
        }
        if(value==null || value.equals("0"))return "default";
        if(value.equals("1"))return "disabled";
        if(value.equals("2"))return "enabled";
        throw new IllegalStateException("Unsupported saved fixed rotation policy");
    }
    static String command(String... args) throws Exception {
        Process process=new ProcessBuilder(args).redirectErrorStream(true).start();
        java.util.concurrent.FutureTask<byte[]> reader=new java.util.concurrent.FutureTask<>(()->StreamBytes.readAtMost(process.getInputStream(),2*1024*1024));
        Thread drain=new Thread(reader,"orientation-command");drain.setDaemon(true);drain.start();
        try {
            if(!process.waitFor(3,TimeUnit.SECONDS))throw new IOException("Orientation command timeout");
            byte[] data=reader.get(1,TimeUnit.SECONDS);
            if(data.length>=2*1024*1024)throw new IOException("Orientation response too large");
            String output=new String(data,StandardCharsets.UTF_8).trim();
            boolean help=args.length==2 && args[0].equals("/system/bin/wm") && args[1].equals("help")
                    && output.contains("Window manager") && output.contains("rotation");
            if((process.exitValue()!=0 && !help) || output.startsWith("Error") || output.contains("Exception"))
                throw new IOException("Window manager command rejected ("+process.exitValue()+"): "+output.substring(0,Math.min(400,output.length())));
            return output;
        }finally{process.destroy();}
    }
}
