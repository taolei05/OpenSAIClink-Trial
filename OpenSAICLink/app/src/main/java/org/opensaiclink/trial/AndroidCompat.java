package org.opensaiclink.trial;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Insets;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Parcelable;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/** Version gates for APIs introduced after the Android 10 installation floor. */
final class AndroidCompat {
    private AndroidCompat(){}

    @SuppressWarnings("deprecation")
    static Rect screenBounds(Context context){
        if(Build.VERSION.SDK_INT>=30)return Api30.screenBounds(context);
        Display display=context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Point size=new Point();display.getRealSize(size);
        return new Rect(0,0,size.x,size.y);
    }

    @SuppressWarnings("deprecation")
    static Insets safeInsets(WindowInsets insets,boolean includeSystemBars){
        if(Build.VERSION.SDK_INT>=30)return Api30.safeInsets(insets,includeSystemBars);
        Insets bars=includeSystemBars?insets.getSystemWindowInsets():Insets.NONE;
        DisplayCutout cutout=insets.getDisplayCutout();
        if(cutout==null)return bars;
        return Insets.of(Math.max(bars.left,cutout.getSafeInsetLeft()),Math.max(bars.top,cutout.getSafeInsetTop()),
                Math.max(bars.right,cutout.getSafeInsetRight()),Math.max(bars.bottom,cutout.getSafeInsetBottom()));
    }

    @SuppressWarnings("deprecation")
    static void layoutUnderSystemBars(Activity activity){
        if(Build.VERSION.SDK_INT>=30)Api30.layoutUnderSystemBars(activity);
        else {
            View decor=activity.getWindow().getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()|View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    |View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @SuppressWarnings("deprecation")
    static void lightSystemBars(Activity activity,boolean light){
        if(Build.VERSION.SDK_INT>=30)Api30.lightSystemBars(activity,light);
        else {
            View decor=activity.getWindow().getDecorView();
            int mask=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~mask)|(light?mask:0));
        }
    }

    @SuppressWarnings("deprecation")
    static void hideSystemBars(Activity activity){
        layoutUnderSystemBars(activity);
        if(Build.VERSION.SDK_INT>=30)Api30.hideSystemBars(activity);
        else {
            View decor=activity.getWindow().getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()|View.SYSTEM_UI_FLAG_FULLSCREEN
                    |View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    static void registerReceiver(Context context,BroadcastReceiver receiver,IntentFilter filter,boolean exported){
        if(Build.VERSION.SDK_INT>=33)
            context.registerReceiver(receiver,filter,exported?Context.RECEIVER_EXPORTED:Context.RECEIVER_NOT_EXPORTED);
        else context.registerReceiver(receiver,filter);
    }

    @SuppressWarnings("deprecation")
    static <T extends Parcelable> T parcelableExtra(Intent intent,String key,Class<T> type){
        if(Build.VERSION.SDK_INT>=33)return intent.getParcelableExtra(key,type);
        Parcelable value=intent.getParcelableExtra(key);
        return type.isInstance(value)?type.cast(value):null;
    }

    static int usbPermissionFlags(){
        // USB permission results need fill-in extras; pending intents were mutable by default on R.
        return PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
    }

    static Intent screenCaptureIntent(MediaProjectionManager manager){
        if(Build.VERSION.SDK_INT>=34)return Api34.screenCaptureIntent(manager);
        return manager.createScreenCaptureIntent();
    }

    static Runnable registerBackCallback(Activity activity,Runnable callback){
        if(Build.VERSION.SDK_INT>=33)return Api33.registerBackCallback(activity,callback);
        return ()->{};
    }

    @TargetApi(30)
    private static final class Api30 {
        static Rect screenBounds(Context context){
            return context.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
        }
        static Insets safeInsets(WindowInsets insets,boolean includeSystemBars){
            return insets.getInsets(WindowInsets.Type.displayCutout()|(includeSystemBars?WindowInsets.Type.systemBars():0));
        }
        static void layoutUnderSystemBars(Activity activity){activity.getWindow().setDecorFitsSystemWindows(false);}
        static void lightSystemBars(Activity activity,boolean light){
            WindowInsetsController controller=activity.getWindow().getInsetsController();
            int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(controller!=null)controller.setSystemBarsAppearance(light?mask:0,mask);
        }
        static void hideSystemBars(Activity activity){
            WindowInsetsController controller=activity.getWindow().getInsetsController();
            if(controller!=null){
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.systemBars());
            }
        }
    }

    @TargetApi(33)
    private static final class Api33 {
        static Runnable registerBackCallback(Activity activity,Runnable action){
            OnBackInvokedCallback callback=action::run;
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,callback);
            return ()->activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(callback);
        }
    }

    @TargetApi(34)
    private static final class Api34 {
        static Intent screenCaptureIntent(MediaProjectionManager manager){
            return manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay());
        }
    }
}
