package org.opensaiclink.trial;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.hardware.usb.*;
import android.os.*;
import android.provider.Settings;
import android.widget.Toast;

public final class LinkService extends Service {
    public static final String CONNECT="org.opensaiclink.trial.CONNECT";
    public static final String CAPTURE="org.opensaiclink.trial.CAPTURE";
    public static final String STOP="org.opensaiclink.trial.STOP";
    public static final String MAP="org.opensaiclink.trial.MAP";
    public static final String AUDIO_TONE="org.opensaiclink.trial.AUDIO_TONE";
    public static final String AUDIO_STOP="org.opensaiclink.trial.AUDIO_STOP";
    public static final String SESSION_STOPPED="org.opensaiclink.trial.SESSION_STOPPED";
    public static final String GRANT="grant";
    private final Handler main=new Handler(Looper.getMainLooper());
    private HandlerThread workerThread;
    private Handler worker;
    private AoaTransport transport;
    private WelinkSession session;
    private volatile ScreenEncoder encoder;
    private UsbAudio audio;
    private volatile boolean destroyed;
    private boolean receiverRegistered;
    private long lastVideo;
    private int ticks;
    private int audioRepliesLogged;
    private SessionState.Stage terminal=SessionState.Stage.IDLE;
    private String terminalMessage="";
    private final BroadcastReceiver detachReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(UsbManager.ACTION_USB_ACCESSORY_DETACHED.equals(intent.getAction())){
                Trace.log("USB_DETACHED","Accessory detached");stopWith(SessionState.Stage.DISCONNECTED,"\u6570\u636e\u7ebf\u5df2\u65ad\u5f00\uff0c\u8bf7\u91cd\u65b0\u8fde\u63a5");
            }
        }
    };
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(destroyed)return;
            ProjectionRotation.maintain(LinkService.this);
            long sent=Status.videoWritten.get();
            if(transport!=null && transport.isOpen() && Status.configured && sent==lastVideo)session.noUpdate();
            lastVideo=sent;
            if(transport!=null && transport.writeStallMillis()>3000){
                Trace.log("USB_TX_STALLED",transport.pendingWrite());stopWith(SessionState.Stage.ERROR,"\u4f20\u8f93\u6682\u65e0\u54cd\u5e94\uff0c\u8bf7\u62d4\u63d2\u6570\u636e\u7ebf\u540e\u91cd\u65b0\u8fde\u63a5");return;
            }
            if(++ticks%5==0)Trace.log("STATS","usb="+Status.usbOpen+" config="+Status.configured
                    +" capture="+Status.capturing+" pause="+Status.huPaused+" encoded="+Status.encoded.get()
                    +" videoWritten="+sent+" bytesWritten="+Status.bytesWritten.get()
                    +" videoPackets="+Status.videoPacketsWritten.get()
                    +" fps="+Status.encoderFps+" queueMs="+Status.queueMs+" maxQueueMs="+Status.maxQueueMs.get()
                    +" writeMs="+Status.writeMs+" maxWriteMs="+Status.maxWriteMs.get()
                    +" encodeAgeMs="+Status.encodeAgeMs+" maxEncodeAgeMs="+Status.maxEncodeAgeMs.get()
                    +" fill="+Status.fillVideo+" renderFrames="+Status.renderFrames.get()+" renderMs="+Status.renderMs+" maxRenderMs="+Status.maxRenderMs.get()
                    +" maxPointers="+Status.touchMaxPointers
                    +" touchRx="+Status.touchReceived.get()+" touchDone="+Status.touchDispatched.get()
                    +" dropped="+(transport==null?0:transport.dropped()));
            if(ticks%5==0 && (Status.audioActive || Status.audioWritten.get()>0))
                Trace.log("USB_AUDIO_STATS","state="+Status.audioStage+" captured="+Status.audioCaptured.get()
                        +" written="+Status.audioWritten.get()+" acks="+Status.audioAcks.get()
                        +" dropped="+(transport==null?0:transport.audioDropped()));
            if(transport!=null)Status.audioDropped=transport.audioDropped();
            main.postDelayed(this,1000);
        }
    };
    @Override public void onCreate(){
        super.onCreate();Trace.init(this);
        workerThread=new HandlerThread("wl-capture-owner");workerThread.start();worker=new Handler(workerThread.getLooper());
        NotificationChannel channel=new NotificationChannel("projection",getString(R.string.app_name),NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        AndroidCompat.registerReceiver(this,detachReceiver,new IntentFilter(UsbManager.ACTION_USB_ACCESSORY_DETACHED),true);
        receiverRegistered=true;main.post(tick);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration){
        super.onConfigurationChanged(configuration);
        if(android.os.Build.VERSION.SDK_INT<34)worker.post(()->{
            if(!destroyed && encoder!=null)encoder.refreshDisplayBounds();
        });
    }
    private void foreground(boolean projection){
        Intent open=projection?CarHomeActivity.intent(this):new Intent(this,MainActivity.class);
        PendingIntent content=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,LinkService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder notificationBuilder=new Notification.Builder(this,"projection")
                .setSmallIcon(android.R.drawable.presence_video_online).setContentTitle(getString(R.string.app_name))
                .setContentText(getString(projection?R.string.notification_capture:R.string.notification_usb))
                .setContentIntent(content).setOngoing(true).setVisibility(Notification.VISIBILITY_PUBLIC);
        if(projection)notificationBuilder.addAction(new Notification.Action.Builder(null,getString(R.string.car_return),content).build());
        Notification notification=notificationBuilder.addAction(new Notification.Action.Builder(null,getString(R.string.stop),stop).build()).build();
        int types=(Status.usbOpen?ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE:0)
                |(projection?ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION:0);
        if(types!=0)startForeground(10,notification,types);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        String action=intent.getAction();
        try{
            if(STOP.equals(action)){stopWith(SessionState.Stage.IDLE,"");return START_NOT_STICKY;}
            if(AUDIO_STOP.equals(action)){
                new SettingsStore(this).setOption(UsbAudio.OPTION,false);
                worker.post(()->stopAudio("USB 声音已关闭"));
                if(!Status.capturing && transport==null)stopSelf();
                return START_NOT_STICKY;
            }
            if(AUDIO_TONE.equals(action)){
                if(!Status.capturing || !Status.usbOpen || !Status.configured || Status.huPaused){
                    Status.audioStage="请先连接车机并开始投屏后测试声音";
                    Toast.makeText(this,Status.audioStage,Toast.LENGTH_LONG).show();
                    if(transport==null)stopSelf();
                }else worker.post(()->startAudio(true));
                return START_NOT_STICKY;
            }
            if(CONNECT.equals(action)){
                if(Status.capturing && Status.localTest)throw new IllegalStateException("Stop local test before USB connection");
                if(transport!=null && transport.isOpen())return START_NOT_STICKY;
                UsbAccessory accessory=AndroidCompat.parcelableExtra(intent,UsbManager.EXTRA_ACCESSORY,UsbAccessory.class);
                UsbManager manager=getSystemService(UsbManager.class);
                if(accessory==null || !manager.hasPermission(accessory))throw new SecurityException("USB permission missing");
                Status.usbOpen=true;foreground(false);Status.usbOpen=false;
                if(SessionController.state.snapshot().stage!=SessionState.Stage.CONNECTING){stopSelf();return START_NOT_STICKY;}
                worker.post(()->{try{if(!destroyed)connect(manager,accessory);}catch(Exception e){Trace.log("CONNECT_ERROR",e.toString());stopWith(SessionState.Stage.ERROR,"\u8fde\u63a5\u5931\u8d25\uff0c\u8bf7\u68c0\u67e5\u6570\u636e\u7ebf\u540e\u91cd\u8bd5");}});
            }else if(CAPTURE.equals(action)){
                if(!Status.touchReady)throw new IllegalStateException("Enable accessibility service before screen sharing");
                if(Status.capturing){Trace.log("CAPTURE_ALREADY_ACTIVE","Existing session retained");return START_NOT_STICKY;}
                boolean local=intent.getBooleanExtra("screen_off_check",false);
                if(local && (Status.usbOpen || !ScreenOffController.granted()))throw new IllegalStateException("Local screen-off check unavailable");
                if(local)ScreenOffController.checkResult="";
                if(!local && !(Status.usbOpen && Status.configured))throw new IllegalStateException("HU config required before capture");
                Intent grant=AndroidCompat.parcelableExtra(intent,GRANT,Intent.class);
                int result=intent.getIntExtra("result",Activity.RESULT_CANCELED);
                if(grant==null || result!=Activity.RESULT_OK)throw new SecurityException("Screen sharing grant missing");
                if(!local && !SessionController.state.start()){Trace.log("CAPTURE_REJECT","Session not ready");return START_NOT_STICKY;}
                SessionController.publish();Status.localTest=local;foreground(true);
                worker.post(()->startCapture(result,grant,local));
                if(local)main.postDelayed(()->{
                    long frames=Status.encoded.get()-ScreenOffController.framesWhenOff;
                    ScreenOffController.checkResult=ScreenOffController.active && frames>=30
                            ?"自检结束：熄屏后继续采集 "+frames+" 帧；车机画面待验证"
                            :"自检未通过或被中断：未确认熄屏期间持续采集";
                    Trace.log("DISPLAY_CHECK_ENDED","encoded="+Status.encoded.get()+"; car display untested");
                    stopWith(SessionState.Stage.IDLE,"");
                },12000);
            }else if(MAP.equals(action)){
                if(session!=null && Status.capturing)session.resume(intent.getStringExtra("package"));
            }
        }catch(Exception e){
            Trace.log("SERVICE_ERROR",e.toString());Status.stage="Error: "+e.getMessage();
            stopWith(SessionState.Stage.ERROR,"\u65e0\u6cd5\u5f00\u59cb\u8fde\u63a5\u6216\u6295\u5c4f\uff0c\u8bf7\u68c0\u67e5\u6743\u9650\u540e\u91cd\u8bd5");
        }
        return START_NOT_STICKY;
    }
    private void connect(UsbManager manager,UsbAccessory accessory)throws Exception{
        transport=new AoaTransport(new AoaTransport.Listener(){
            @Override public void frame(WlFrame frame){
                if(destroyed)return;
                if(frame.type==13 || frame.type==17){
                    int reply=PcmPacket.reply(frame.payload);
                    if(Status.audioWritten.get()>0 && audioRepliesLogged++<12)
                        Trace.log("USB_AUDIO_RX","type="+frame.type+" bytes="+frame.payload.length+" recognized="+(reply!=-1));
                    if(reply!=-1 && Status.audioWritten.get()>0){
                        Status.audioAcks.incrementAndGet();
                        Trace.log("USB_AUDIO_ACK","type="+frame.type+" command="+reply+"; audible output unconfirmed");
                    }
                }
                WelinkSession current=session;if(current!=null)current.receive(frame);
            }
            @Override public void closed(String reason){main.post(()->{
                Trace.log("USB_CLOSED",reason);stopWith(SessionState.Stage.DISCONNECTED,"\u8f66\u673a\u8fde\u63a5\u5df2\u7ed3\u675f\uff0c\u8bf7\u91cd\u65b0\u8fde\u63a5");
            });}
            @Override public void needKeyFrame(){ScreenEncoder current=encoder;if(current!=null)current.requestKeyFrame();}
        });
        session=new WelinkSession(transport,new WelinkSession.Listener(){
            @Override public void touch(TouchInput.Event event){RemoteTouchService.deliver(event);}
            @Override public void touchCommit(){RemoteTouchService.deliverCommit();}
            @Override public void back(){RemoteTouchService.back();}
            @Override public void configurationChanged(){
                SessionController.state.configured();SessionController.publish();
                main.post(()->{ScreenEncoder current=encoder;if(Status.capturing && current!=null){session.resume("");current.requestKeyFrame();}});
            }
            @Override public void sourceChanged(boolean paused){
                Status.huPaused=paused;transport.resetVideo();SessionController.state.pause(paused);SessionController.publish();
                if(paused)main.post(ScreenOffController::restoreForSourcePause);
                if(paused)RemoteTouchService.releaseCurrent();
                Trace.log("HU_SOURCE",paused?"Paused by head unit":"Resumed by head unit");
                ScreenEncoder current=encoder;if(!paused && current!=null)current.requestKeyFrame();
                worker.post(()->{
                    if(paused)stopAudio("车机切出，USB 声音已暂停");
                    else worker.postDelayed(()->startAudio(false),200);
                });
            }
        });
        Status.configured=false;Status.huPaused=false;
        Status.rxFrames.set(0);Status.bytesWritten.set(0);Status.videoWritten.set(0);Status.videoPacketsWritten.set(0);
        Status.touchReceived.set(0);Status.touchDispatched.set(0);
        Status.audioWritten.set(0);Status.audioCaptured.set(0);Status.audioAcks.set(0);Status.audioActive=false;
        Status.audioNonSilent.set(0);Status.audioPeak=0;Status.audioDropped=0;
        audioRepliesLogged=0;
        Status.audioStage=new SettingsStore(this).option(UsbAudio.OPTION,false)?"等待投屏后采集应用声音":"USB 声音已关闭";
        transport.open(manager,accessory);if(destroyed){transport.close();return;}Status.usbOpen=true;SessionController.state.usb();SessionController.publish();Status.stage="USB open; waiting for HU messages";
        Trace.log("USB_OPEN","manufacturer="+accessory.getManufacturer()+" model="+accessory.getModel()+" version="+accessory.getVersion());
        main.post(()->{if(!destroyed)foreground(false);});
    }
    private void startCapture(int result,Intent grant,boolean local){
        if(destroyed)return;
        try{
            if(!Status.touchReady)throw new IllegalStateException("Accessibility service disconnected before capture");
            getSharedPreferences("trial",MODE_PRIVATE).edit().putBoolean("touch",true).apply();
            if(encoder!=null)encoder.stop();
            Status.encoded.set(0);Status.videoWritten.set(0);Status.videoPacketsWritten.set(0);
            Status.maxQueueMs.set(0);Status.maxWriteMs.set(0);Status.maxEncodeAgeMs.set(0);
            Status.queueMs=0;Status.writeMs=0;Status.encodeAgeMs=0;
            Status.renderFrames.set(0);Status.maxRenderMs.set(0);Status.renderMs=0;Status.fillVideo=false;Status.touchMaxPointers=0;
            if(transport!=null)transport.resetVideo();
            if(local){Status.width=1280;Status.height=480;Status.fps=15;}
            Status.lowBrightnessProjection=new SettingsStore(this).option(ProjectionBrightness.LOW_BRIGHTNESS_OPTION,false);
            Status.capturing=true;Status.captureStage="Starting capture";
            Trace.log("PROJECTION_DISPLAY_MODE",Status.lowBrightnessProjection?"1% phone brightness; keep display awake; not screen off":"Configured phone brightness; normal sleep policy");
            if(!local)ProjectionRotation.apply(this);
            if(!local && Settings.System.canWrite(this)){
                ProjectionBrightness.dim(this);
            }else if(!local){
                main.post(()->{
                    if(!destroyed && Status.capturing){
                        Toast.makeText(this,R.string.display_settings_required,Toast.LENGTH_LONG).show();
                    }
                });
            }
            RemoteTouchService.refreshOrientation();
            encoder=new ScreenEncoder(this,worker,new ScreenEncoder.Listener(){
                @Override public void frame(byte[] data,boolean key){
                    if(destroyed)return;
                    if(Status.encoded.get()==1){SessionController.state.streaming();SessionController.publish();}
                    if(!local && Status.usbOpen && Status.configured && !Status.huPaused && transport!=null)transport.video(data,key);
                }
                @Override public void stopped(String reason){if(!destroyed){Trace.log("CAPTURE_ENDED",reason);stopWith(SessionState.Stage.DISCONNECTED,"\u5c4f\u5e55\u5171\u4eab\u5df2\u7ed3\u675f");}}
            });
            encoder.start(result,grant,Status.width,Status.height,Status.fps);
            if(destroyed){encoder.stop();Status.capturing=false;return;}
            Status.capturing=true;Status.captureStage=local?"Local capture active; USB not tested":"Capture active; car display needs visual check";
            main.post(()->{
                if(destroyed || !Status.capturing)return;
                if(local)main.postDelayed(()->{if(!destroyed && Status.localTest && Status.capturing)ScreenOffController.turnOff(this);},2000);
            });
            if(!local)main.postDelayed(()->{if(session!=null && Status.capturing)session.resume("");},1000);
            if(!local)worker.postDelayed(()->startAudio(false),1200);
        }catch(Exception e){
            Trace.log("CAPTURE_START_ERROR",e.toString());stopWith(SessionState.Stage.ERROR,"\u5c4f\u5e55\u5171\u4eab\u65e0\u6cd5\u542f\u52a8\uff0c\u8bf7\u91cd\u65b0\u6388\u6743\u540e\u91cd\u8bd5");
        }
    }
    private void startAudio(boolean tone){
        if(destroyed || !Status.capturing || !Status.usbOpen || !Status.configured || Status.huPaused || transport==null)return;
        if(!tone && !new SettingsStore(this).option(UsbAudio.OPTION,false))return;
        if(audio!=null && audio.running()){
            if(tone)main.post(()->Toast.makeText(this,"请先停止当前 USB 声音，再发送测试音",Toast.LENGTH_LONG).show());
            return;
        }
        try{
            audio=new UsbAudio(this,encoder==null?null:encoder.projection(),transport,tone);
            audio.start(tone);
        }catch(Exception e){
            Status.audioStage="USB 声音未启动："+e.getMessage();Trace.log("USB_AUDIO_UNAVAILABLE",e.toString());
            main.post(()->Toast.makeText(this,Status.audioStage,Toast.LENGTH_LONG).show());
        }
        SessionController.publish();
    }
    private void stopAudio(String reason){
        if(audio!=null){audio.stop(reason);audio=null;}
        Status.audioActive=false;Status.audioStage=reason;SessionController.publish();
    }
    private void stopWith(SessionState.Stage outcome,String message){main.post(()->{if(destroyed)return;terminal=outcome;terminalMessage=message;SessionController.state.stop();SessionController.publish();Status.capturing=false;RemoteTouchService.releaseCurrent();stopSelf();});}
    @Override public void onDestroy(){
        destroyed=true;main.removeCallbacksAndMessages(null);SessionController.state.stop();SessionController.publish();
        ScreenOffController.restoreAll();
        if(receiverRegistered)unregisterReceiver(detachReceiver);
        Status.capturing=false;Status.usbOpen=false;Status.configured=false;Status.localTest=false;Status.huPaused=false;Status.showCarHome=false;Status.lowBrightnessProjection=false;
        RemoteTouchService.releaseCurrent();
        sendBroadcast(new Intent(SESSION_STOPPED).setPackage(getPackageName()));
        new Thread(()->{
            worker.post(()->{
                try{
                    stopAudio("投屏已结束，USB 声音已停止");
                    if(transport!=null){transport.resetVideo();transport.drainAudio(200);}
                }catch(Exception e){Trace.log("USB_AUDIO_CLOSE_ERROR",e.toString());}
                finally{if(transport!=null)transport.close();}
                try{if(encoder!=null)encoder.stop();}
                catch(Exception e){Trace.log("CLOSE_CAPTURE_ERROR",e.toString());}
                finally{
                    ProjectionBrightness.restore(this);
                    ProjectionRotation.restore(this);
                    Status.stage="Stopped";Status.captureStage="Stopped";
                    SessionController.state.ended(terminal,terminalMessage);
                    SessionController.publish();workerThread.quitSafely();
                    Trace.log("SERVICE_STOPPED","Resources released");
                }
            });
        },"wl-session-close").start();
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
