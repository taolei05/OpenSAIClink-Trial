package org.opensaiclink.trial;

import android.Manifest;
import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.widget.*;
import java.io.*;

/** Phone-only opt-in controls. No audio starts merely by opening this page. */
public final class UsbAudioActivity extends Activity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private SettingsStore settings;
    private Switch playback;
    private TextView state,counts;
    private Button tone,stop;
    private boolean exporting;
    private final Runnable refresh=new Runnable(){
        @Override public void run(){update();main.postDelayed(this,500);}
    };
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);Trace.init(this);settings=new SettingsStore(this);
        GlassUi ui=new GlassUi(this);
        LinearLayout root=ui.column();ui.install(this,root);
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout body=ui.column();body.setPadding(ui.dp(20),ui.dp(16),ui.dp(20),ui.dp(24));scroll.addView(body);
        ui.add(body,ui.button("返回设置",false,v->finish()),52,0);
        ui.add(body,ui.text("USB 声音（试验）",28,ui.ink),-2,20);
        ui.add(body,ui.text("默认关闭。先测试车机是否出声，再尝试应用声音。蓝牙播放方式仍可继续使用。",15,ui.muted),-2,10);
        LinearLayout capture=ui.card();ui.add(body,capture,-2,18);
        playback=new Switch(this);playback.setText(R.string.usb_audio_playback);playback.setTextColor(ui.ink);playback.setTextSize(17);
        playback.setChecked(settings.option(UsbAudio.OPTION,false));capture.addView(playback);
        ui.add(capture,ui.text("开启后在下次投屏时采集允许共享的播放声音。不采集麦克风，不保存音频。导航播报、通话及受保护内容可能无法采集。",14,ui.muted),-2,10);
        playback.setOnClickListener(button->{
            if(!playback.isChecked()){disable();return;}
            playback.setChecked(false);
            if(Status.capturing){toast("请先停止投屏，再开启应用声音");return;}
            new AlertDialog.Builder(this).setTitle("开启应用声音采集？")
                    .setMessage("系统会请求名称为“录音”的权限，但本功能只采集允许共享的应用播放声音，不使用麦克风。还需要每次投屏的系统屏幕共享授权。\n\n车机兼容性尚待验证；未检测到声音时，视频投屏会继续运行。")
                    .setPositiveButton("继续",(d,w)->{
                        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)enable();
                        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);
                    }).setNegativeButton("取消",null).show();
        });
        LinearLayout test=ui.card();ui.add(body,test,-2,16);
        ui.add(test,ui.text("先验证 USB 音频链路",19,ui.ink),-2,0);
        ui.add(test,ui.text("连接车机并开始投屏后，可发送 3 秒低幅测试音。它不需要录音权限。是否出声需要你在车内确认。",14,ui.muted),-2,8);
        tone=ui.button("发送 3 秒 USB 测试音",true,v->confirmTone());ui.add(test,tone,56,14);
        stop=ui.button("停止并关闭 USB 声音",false,v->disable());ui.add(test,stop,56,10);
        state=ui.text("",16,ui.ink);ui.add(body,state,-2,20);
        counts=ui.text("",13,ui.muted);ui.add(body,counts,-2,8);
        ui.add(body,ui.text("发送成功或收到回执不代表扬声器已经出声。无声时可从设置页导出诊断日志，不会包含采集到的音频。",14,ui.muted),-2,12);
        ui.add(body,ui.button("导出声音诊断日志",false,v->exportAudio()),56,18);
        update();
    }
    private void exportAudio(){
        if(exporting){toast("正在导出，请稍候");return;}
        new AlertDialog.Builder(this).setTitle("导出声音诊断日志")
                .setMessage("包含手机型号与 Android 版本、声音采集权限、音量与输出设备类型、USB 音频发送统计、回执及错误。\n\n不包含音频内容、屏幕录像、蓝牙地址或设备序列号。无需连接车机即可导出。")
                .setPositiveButton("选择保存位置",(d,w)->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
                        .putExtra(Intent.EXTRA_TITLE,"OpenSAICLink-audio-"+System.currentTimeMillis()+".zip"),2))
                .setNegativeButton("取消",null).show();
    }
    @Override public void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=2 || result!=RESULT_OK || data==null || data.getData()==null)return;
        Uri destination=data.getData();exporting=true;
        new Thread(()->{
            try{
                String snapshot=AudioDiagnostics.snapshot(getApplicationContext());
                Trace.log("USB_AUDIO_EXPORT","Metadata and audio events only; no recorded content");
                try(OutputStream output=getContentResolver().openOutputStream(destination)){
                    if(output==null)throw new IOException("No destination stream");
                    Trace.exportAudio(output,snapshot);
                }
                main.post(()->{exporting=false;if(!isDestroyed())toast("声音诊断日志已保存");});
            }catch(Exception e){
                Trace.log("USB_AUDIO_EXPORT_ERROR",e.toString());
                main.post(()->{exporting=false;if(!isDestroyed())toast("导出失败，请重新选择保存位置");});
            }
        },"usb-audio-export").start();
    }
    private void enable(){
        settings.setOption(UsbAudio.OPTION,true);playback.setChecked(true);toast("已开启，下次投屏生效");update();
    }
    private void disable(){
        settings.setOption(UsbAudio.OPTION,false);playback.setChecked(false);
        if(Status.capturing || Status.audioActive)startService(new Intent(this,LinkService.class).setAction(LinkService.AUDIO_STOP));
        else Status.audioStage="USB 声音已关闭";
        update();
    }
    private void confirmTone(){
        if(!ready() || Status.audioActive){toast("请先连接车机、开始投屏并停止当前 USB 声音");return;}
        new AlertDialog.Builder(this).setTitle("发送 USB 测试音")
                .setMessage("请驻车并先调低车机音量。为区分 USB 与蓝牙声音，可暂时停止蓝牙音乐。\n\n将发送 3 秒 440Hz 测试音，请确认车机扬声器是否出声。")
                .setPositiveButton("发送",(d,w)->{
                    if(ready())startService(new Intent(this,LinkService.class).setAction(LinkService.AUDIO_TONE));
                    else toast("投屏状态已变化，请重新连接后测试");
                }).setNegativeButton("取消",null).show();
    }
    private boolean ready(){return Status.capturing && Status.usbOpen && Status.configured && !Status.huPaused;}
    private void update(){
        if(state==null)return;
        state.setText(!Status.capturing && settings.option(UsbAudio.OPTION,false)?"已开启，等待下次投屏":Status.audioStage);
        counts.setText(getString(R.string.usb_audio_counts,Status.audioCaptured.get(),Status.audioWritten.get(),Status.audioAcks.get()));
        tone.setEnabled(ready() && !Status.audioActive);tone.setAlpha(tone.isEnabled()?1f:.45f);
        stop.setEnabled(Status.audioActive || settings.option(UsbAudio.OPTION,false));
        playback.setChecked(settings.option(UsbAudio.OPTION,false));
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==1){
            if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED)enable();
            else{settings.setOption(UsbAudio.OPTION,false);playback.setChecked(false);toast("未授权，应用声音保持关闭；视频投屏不受影响");}
        }
    }
    private void toast(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    @Override public void onResume(){super.onResume();setRequestedOrientation(ProjectionRotation.activityOrientation(this,android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));main.post(refresh);}
    @Override public void onPause(){main.removeCallbacks(refresh);super.onPause();}
}
