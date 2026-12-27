package org.opensaiclink.trial;
import android.app.Application;
public final class FormalApplication extends Application {
    @Override public void onCreate(){
        super.onCreate();
        Trace.init(this);
        ProjectionRotation.recover(this);
        ProjectionBrightness.recover(this);
        try{
            new SettingsStore(this);
        }
        catch(RuntimeException e){
            Trace.log("MIGRATION_ERROR",e.toString());
        }
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks(){
            public void onActivityCreated(android.app.Activity activity,android.os.Bundle state){}
            public void onActivityStarted(android.app.Activity activity){}
            public void onActivityResumed(android.app.Activity activity){
                if(!(activity instanceof ScreenOffActivity.LandscapeProbe))ScreenOffController.localPage(activity,true);
            }
            public void onActivityPaused(android.app.Activity activity){
                if(!(activity instanceof ScreenOffActivity.LandscapeProbe))ScreenOffController.localPage(activity,false);
            }
            public void onActivityStopped(android.app.Activity activity){}
            public void onActivitySaveInstanceState(android.app.Activity activity,android.os.Bundle state){}
            public void onActivityDestroyed(android.app.Activity activity){}
        });
    }
}
