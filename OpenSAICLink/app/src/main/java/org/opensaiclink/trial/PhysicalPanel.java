package org.opensaiclink.trial;

import android.annotation.SuppressLint;
import android.os.IBinder;
import android.system.Os;
import java.lang.reflect.Method;

/** Shell-only access. Display token acquisition follows scrcpy's Apache-2.0 documented workaround. */
@SuppressLint({"PrivateApi","SoonBlockedPrivateApi","BlockedPrivateApi"})
final class PhysicalPanel implements DisplayPowerLease.Panel {
    private IBinder token;
    private Method setPower;
    private void init() throws Exception {
        if(token!=null)return;
        Class<?> surface=Class.forName("android.view.SurfaceControl");
        Class<?> control=surface;
        try { control.getMethod("getPhysicalDisplayIds"); }
        catch(NoSuchMethodException ignored) {
            Class<?> factory=Class.forName("com.android.internal.os.ClassLoaderFactory");
            Method create=factory.getDeclaredMethod("createClassLoader",String.class,String.class,String.class,
                    ClassLoader.class,int.class,boolean.class,String.class);
            String path=Os.getenv("SYSTEMSERVERCLASSPATH");
            if(path==null || path.isEmpty())path="/system/framework/services.jar";
            ClassLoader loader=(ClassLoader)create.invoke(null,path,null,null,ClassLoader.getSystemClassLoader(),0,true,null);
            control=loader.loadClass("com.android.server.display.DisplayControl");
            Method load=Runtime.class.getDeclaredMethod("loadLibrary0",Class.class,String.class);load.setAccessible(true);
            load.invoke(Runtime.getRuntime(),control,"android_servers");
        }
        long[] ids=(long[])control.getMethod("getPhysicalDisplayIds").invoke(null);
        if(ids==null || ids.length!=1)throw new IllegalStateException("Only a single physical phone display is supported");
        IBinder found=(IBinder)control.getMethod("getPhysicalDisplayToken",long.class).invoke(null,ids[0]);
        if(found==null)throw new IllegalStateException("Physical display token missing");
        setPower=surface.getMethod("setDisplayPowerMode",IBinder.class,int.class);token=found;
    }
    public void off() throws Exception { init();setPower.invoke(null,token,0); }
    public void restore() throws Exception { if(token!=null)setPower.invoke(null,token,2); }
}
