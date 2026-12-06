package org.opensaiclink.trial;

import android.os.IBinder;
import java.util.Collections;
import java.util.Set;

/** Shell-side adapter for two orientation-only compatibility changes. */
final class AndroidOrientationCompat implements AppOrientation.Compat {
    public String dump() throws Exception {return DisplayPowerService.command("/system/bin/dumpsys","platform_compat");}
    public void put(long change,String pkg,Boolean enabled) throws Exception {
        IBinder binder=(IBinder)Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"platform_compat");
        Class<?> api=Class.forName("com.android.internal.compat.IPlatformCompat");
        Object manager=Class.forName("com.android.internal.compat.IPlatformCompat$Stub").getMethod("asInterface",IBinder.class).invoke(null,binder);
        if(enabled==null) {
            api.getMethod("clearOverrideForTest",long.class,String.class).invoke(manager,change,pkg);
        }else {
            Class<?> changes=Class.forName("android.compat.Compatibility$ChangeConfig");
            Set<Long> on=enabled?Collections.singleton(change):Collections.emptySet();
            Set<Long> off=enabled?Collections.emptySet():Collections.singleton(change);
            Object config=changes.getConstructor(Set.class,Set.class).newInstance(on,off);
            Class<?> wrapper=Class.forName("com.android.internal.compat.CompatibilityChangeConfig");
            Object overrides=wrapper.getConstructor(changes).newInstance(config);
            api.getMethod("setOverridesForTest",wrapper,String.class).invoke(manager,overrides,pkg);
        }
    }
}
