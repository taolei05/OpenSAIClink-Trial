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
    private SettingsStore settings;
    private TextView state;
    private Switch option;
    private int animation;
    private final Shizuku.OnRequestPermissionResultListener permission=(code,result)->main.post(this::update);
    private final Runnable refresh=new Runnable(){public void run(){update();main.postDelayed(this,250);}};
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);Trace.init(this);settings=new SettingsStore(this);
        GlassUi ui=new GlassUi(this);LinearLayout root=ui.column();ui.install(this,root);
        ScrollView scroll=new ScrollView(this);root.addView(scroll);
        LinearLayout body=ui.column();body.setPadding(ui.dp(20),ui.dp(16),ui.dp(20),ui.dp(24));scroll.addView(body);
        ui.add(body,ui.button("返回设置",false,v->finish()),52,0);
        ui.add(body,ui.text("物理熄屏投屏（Shizuku）",25,ui.ink),-2,18);
        ui.add(body,ui.text("关闭手机物理屏幕，保持系统运行。先解锁并开始投屏，再由应用熄屏；不要用电源键代替。手机仍处于解锁状态。",15,ui.muted),-2,10);
        option=new Switch(this);option.setText("投屏后自动关闭手机屏幕");option.setTextColor(ui.ink);option.setTextSize(16);
        option.setChecked(settings.option(ScreenOffController.OPTION,false));ui.add(body,option,-2,16);
        option.setOnCheckedChangeListener((b,on)->{
            settings.setOption(ScreenOffController.OPTION,on);
            if(!on) ScreenOffController.restore();
            Toast.makeText(this,on?"已保存，下次投屏生效":"已关闭物理熄屏",Toast.LENGTH_SHORT).show();
        });
        ui.add(body,ui.text("与“低亮保持投屏”共存时，物理熄屏优先；Shizuku 不可用时才沿用低亮配置。停止投屏、车机切出或无障碍断开后恢复显示；应用异常退出由独立熄屏保护恢复。",14,ui.muted),-2,10);
        state=ui.text("",15,ui.ink);ui.add(body,state,-2,18);
        ui.add(body,ui.button("授权 Shizuku",true,v->authorize()),54,14);
        ui.add(body,ui.button("本机熄屏自检（10 秒）",false,v->check()),54,10);
        ui.add(body,ui.button("立即熄屏（已投屏时）",false,v->ScreenOffController.turnOff(this)),54,10);
        ui.add(body,ui.button("恢复手机显示",false,v->ScreenOffController.restore()),54,10);
        ui.add(body,ui.text("本机自检会请求屏幕共享，只检查当前动态测试页的采集帧数，不保存音视频。它不能代替车机实际画面和触控验收。",13,ui.muted),-2,12);
        Shizuku.addRequestPermissionResultListener(permission);ScreenOffController.prepare(this);
    }
    private void authorize() {
        try {
            if(!Shizuku.pingBinder()) { Toast.makeText(this,"请先在 Shizuku 中启动服务",Toast.LENGTH_LONG).show();return; }
            if(ScreenOffController.granted()) ScreenOffController.prepare(this);else Shizuku.requestPermission(30);
        } catch(RuntimeException e) { Toast.makeText(this,"无法请求 Shizuku 授权，请在 Shizuku 中检查",Toast.LENGTH_LONG).show(); }
    }
    private void check() {
        if(Status.capturing || Status.usbOpen) { Toast.makeText(this,"请先停止投屏并断开车机",Toast.LENGTH_SHORT).show();return; }
        if(!ScreenOffController.granted() || !Status.touchReady) { Toast.makeText(this,"请先授权 Shizuku 并开启车机触控无障碍服务",Toast.LENGTH_LONG).show();return; }
        ScreenOffController.prepare(this);
        startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()),31);
    }
    @Override public void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==31 && result==RESULT_OK && data!=null) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            main.postDelayed(()->getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON),15000);
            startForegroundService(new Intent(this,LinkService.class)
                    .setAction(LinkService.CAPTURE).putExtra("result",result).putExtra(LinkService.GRANT,data).putExtra("screen_off_check",true));
        }
    }
    private void update() {
        String text=ScreenOffController.permissionState()+"\n"+ScreenOffController.state
                +(Status.localTest?"\n动态测试 "+(++animation)+" · 编码帧 "+Status.encoded.get():"")
                +(ScreenOffController.checkResult.isEmpty()?"":"\n"+ScreenOffController.checkResult);
        if(!text.contentEquals(state.getText()))state.setText(text);
    }
    @Override public void onResume(){super.onResume();main.post(refresh);}
    @Override public void onPause(){main.removeCallbacks(refresh);super.onPause();}
    @Override public void onDestroy(){Shizuku.removeRequestPermissionResultListener(permission);super.onDestroy();}
}
