package org.opensaiclink.trial;

import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.*;
import android.os.*;
import android.widget.*;
import rikka.shizuku.Shizuku;

/** Explicit opt-in and bounded local check; opening this page never turns the screen off. */
public final class ScreenOffActivity extends Activity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private TextView state;
    private int animation;
    private String rotationResult="";
    private final Shizuku.OnRequestPermissionResultListener permission=(code,result)->main.post(this::update);
    private final Runnable refresh=new Runnable(){public void run(){update();main.postDelayed(this,250);}};
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);Trace.init(this);
        GlassUi ui=new GlassUi(this);LinearLayout root=ui.column();ui.install(this,root);
        ScrollView scroll=new ScrollView(this);root.addView(scroll);
        LinearLayout body=ui.column();body.setPadding(ui.dp(20),ui.dp(16),ui.dp(20),ui.dp(24));scroll.addView(body);
        ui.add(body,ui.button("返回设置",false,v->finish()),52,0);
        ui.add(body,ui.text("物理熄屏与方向（"+ScreenOffController.backendLabel(this)+"）",25,ui.ink),-2,18);
        ui.add(body,ui.text("投屏不会自动熄屏。在手机操作完成后，点击悬浮“熄屏”或下方“立即熄屏”；需要时手动亮屏。不要用电源键锁屏代替。手机仍处于解锁状态。",15,ui.muted),-2,10);
        ui.add(body,ui.text("与“低亮保持投屏”共存时，物理熄屏优先；特权方式不可用时沿用低亮配置。停止投屏、车机切出或无障碍断开后恢复显示；应用异常退出由独立熄屏保护恢复。",14,ui.muted),-2,10);
        state=ui.text("",15,ui.ink);ui.add(body,state,-2,18);
        ui.add(body,ui.button("授权 "+ScreenOffController.backendLabel(this),true,v->authorize()),54,14);
        ui.add(body,ui.button("横屏铺满自检（5 秒）",false,v->checkLandscape()),54,10);
        ui.add(body,ui.button("本机熄屏自检（10 秒）",false,v->check()),54,10);
        ui.add(body,ui.button("立即熄屏（已投屏时）",false,v->ScreenOffController.turnOff(this)),54,10);
        ui.add(body,ui.button("恢复手机显示",false,v->ScreenOffController.restore()),54,10);
        ui.add(body,ui.text("本机自检会请求屏幕共享，只检查当前动态测试页的采集帧数，不保存音视频。它不能代替车机实际画面和触控验收。",13,ui.muted),-2,12);
        Shizuku.addRequestPermissionResultListener(permission);ScreenOffController.prepare(this);
    }
    private void authorize() {
        if(ScreenOffController.useRoot(this)){ScreenOffController.requestRoot(this);return;}
        try {
            if(!Shizuku.pingBinder()) { Toast.makeText(this,"请先在 Shizuku 中启动服务",Toast.LENGTH_LONG).show();return; }
            if(ScreenOffController.granted()) ScreenOffController.prepare(this);else Shizuku.requestPermission(30);
        } catch(RuntimeException e) { Toast.makeText(this,"无法请求 Shizuku 授权，请在 Shizuku 中检查",Toast.LENGTH_LONG).show(); }
    }
    private void check() {
        if(Status.capturing || Status.usbOpen) { Toast.makeText(this,"请先停止投屏并断开车机",Toast.LENGTH_SHORT).show();return; }
        if(!ScreenOffController.granted() || !Status.touchReady) { Toast.makeText(this,"请先授权 "+ScreenOffController.backendLabel(this)+" 并开启车机触控无障碍服务",Toast.LENGTH_LONG).show();return; }
        ScreenOffController.prepare(this);
        startActivityForResult(AndroidCompat.screenCaptureIntent(getSystemService(MediaProjectionManager.class)),31);
    }
    private void checkLandscape() {
        if(Status.capturing || Status.usbOpen || !ScreenOffController.granted() || ScreenOffController.rotationCheck){
            Toast.makeText(this,"请先授权 "+ScreenOffController.backendLabel(this)+" 并停止投屏",Toast.LENGTH_LONG).show();return;
        }
        ScreenOffController.rotationCheck=true;rotationResult="正在以固定竖屏页面测试横屏…";
        ScreenOffController.holdLandscape(this,getPackageName(),()->{
            if(!isFinishing() && ScreenOffController.rotationActive)startActivityForResult(new Intent(this,LandscapeProbe.class),32);
            else{rotationResult="未能应用横屏策略";ScreenOffController.rotationCheck=false;ScreenOffController.releaseLandscape();}
        });
    }
    @Override public void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==32){
            rotationResult=result==RESULT_OK && data!=null && data.getBooleanExtra("landscape",false)
                    && data.getIntExtra("rotation",-1)==ProjectionRotation.direction(this)
                    && data.getBooleanExtra("full_width",false)
                    ?"横屏铺满及方向自检通过；已恢复方向策略":"未确认横屏铺满与所选方向同时生效";
            ScreenOffController.rotationCheck=false;ScreenOffController.releaseLandscape();
        }
        if(request==31 && result==RESULT_OK && data!=null) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            main.postDelayed(()->getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON),15000);
            startForegroundService(new Intent(this,LinkService.class)
                    .setAction(LinkService.CAPTURE).putExtra("result",result).putExtra(LinkService.GRANT,data).putExtra("screen_off_check",true));
        }
    }
    private void update() {
        String text=ScreenOffController.permissionState()+"\n"+ScreenOffController.state
                +"\n"+ScreenOffController.rotationState+(rotationResult.isEmpty()?"":"\n"+rotationResult)
                +(Status.localTest?"\n动态测试 "+(++animation)+" · 编码帧 "+Status.encoded.get():"")
                +(ScreenOffController.checkResult.isEmpty()?"":"\n"+ScreenOffController.checkResult);
        if(!text.contentEquals(state.getText()))state.setText(text);
    }
    @Override public void onResume(){super.onResume();setRequestedOrientation(ProjectionRotation.activityOrientation(this,android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));main.post(refresh);}
    @Override public void onPause(){main.removeCallbacks(refresh);super.onPause();}
    @Override public void onConfigurationChanged(android.content.res.Configuration config){super.onConfigurationChanged(config);Trace.log("FORCED_ROTATION_CONFIG","orientation="+config.orientation);}
    @Override public void onDestroy(){
        if(ScreenOffController.rotationCheck && !isChangingConfigurations()){ScreenOffController.rotationCheck=false;ScreenOffController.releaseLandscape();}
        Shizuku.removeRequestPermissionResultListener(permission);super.onDestroy();
    }
    /** Newly created portrait activity exercises the same path as a newly opened external app. */
    public static final class LandscapeProbe extends Activity {
        private final Handler timer=new Handler(Looper.getMainLooper());
        @Override public void onCreate(Bundle state){
            super.onCreate(state);
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            GlassUi ui=new GlassUi(this);LinearLayout root=ui.column();ui.install(this,root);
            ui.add(root,ui.text("正在验证固定竖屏页面能否横屏，5 秒后自动返回",22,ui.ink),-2,24);
            timer.postDelayed(()->{
                boolean landscape=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
                android.view.Display display=getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY);
                int rotation=display==null?-1:display.getRotation();
                int windowWidth=getWindow().getDecorView().getWidth();
                int screenWidth=AndroidCompat.screenBounds(this).width();
                boolean fullWidth=landscape && screenWidth>0 && windowWidth>=screenWidth*.9f;
                Trace.log("FORCED_ROTATION_CHECK","landscape="+landscape+" rotation="+rotation+" selected="+ProjectionRotation.direction(this)
                        +" windowWidth="+windowWidth+" displayWidth="+screenWidth+" fullWidth="+fullWidth);
                setResult(RESULT_OK,new Intent().putExtra("landscape",landscape).putExtra("rotation",rotation).putExtra("full_width",fullWidth));finish();
            },5000);
        }
        @Override public void onDestroy(){timer.removeCallbacksAndMessages(null);super.onDestroy();}
    }
}
