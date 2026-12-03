package org.opensaiclink.trial;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.*;
import android.media.projection.MediaProjection;
import android.os.Process;
import android.os.SystemClock;
import java.nio.charset.StandardCharsets;

/** One optional music stream; never opens a microphone or stores audio samples. */
final class UsbAudio {
    static final String OPTION="usb_audio_playback";
    private final AoaTransport transport;
    private final long token;
    private final AudioRecord record;
    private Thread thread;
    private volatile boolean running=true;
    private volatile String stoppedReason="USB 声音已停止";

    static WlFrame mediaState(boolean start){
        String json="{\"moduleName\":\"WeLink\",\"version\":0,\"platform\":\"android\","
                +"\"command\":{\"method\":\"onMediaState\",\"extData\":{\"mediaState\":"+(start?1:2)+"}}}";
        return new WlFrame(9,json.getBytes(StandardCharsets.UTF_8));
    }
    UsbAudio(Context context,MediaProjection projection,AoaTransport transport,boolean tone)throws Exception{
        this.transport=transport;
        AudioRecord candidate=null;
        if(!tone){
            if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new SecurityException("请在设置中授权应用声音采集；视频投屏继续运行");
            if(projection==null)throw new IllegalStateException("屏幕共享未启动");
            AudioPlaybackCaptureConfiguration capture=new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).excludeUid(Process.myUid()).build();
            AudioFormat format=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(PcmPacket.RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build();
            int minimum=AudioRecord.getMinBufferSize(PcmPacket.RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(minimum<=0)throw new IllegalStateException("手机不支持 44.1kHz PCM 播放声音采集");
            candidate=new AudioRecord.Builder().setAudioPlaybackCaptureConfig(capture).setAudioFormat(format)
                    .setBufferSizeInBytes(Math.max(minimum,PcmPacket.CHUNK_BYTES*4)).build();
            if(candidate.getState()!=AudioRecord.STATE_INITIALIZED){candidate.release();throw new IllegalStateException("声音采集初始化失败");}
        }
        record=candidate;
        token=transport.beginAudio(mediaState(true));
        if(token==0){if(record!=null)record.release();throw new IllegalStateException("USB 声音正在停止，请稍后重试");}
    }
    void start(boolean tone){
        thread=new Thread(()->run(tone),"wl-usb-audio");thread.start();
    }
    private boolean allowed(){return running && Status.capturing && Status.usbOpen && Status.configured && !Status.huPaused;}
    private void run(boolean tone){
        Status.audioActive=true;
        Status.audioStage=tone?"正在发送 3 秒测试音；请确认车机是否出声":"正在采集应用声音；尚未检测到有效声音";
        Trace.log("USB_AUDIO_START",tone?"tone; PCM 44100 mono 16-bit":"playback capture; no microphone; no sample storage");
        try{
            if(!allowed())return;
            if(tone){
                long started=SystemClock.elapsedRealtime();
                int sent=0;
                for(int chunk=0;chunk<PcmPacket.TONE_CHUNKS && allowed();chunk++){
                    long due=started+chunk*20L;
                    long wait=due-SystemClock.elapsedRealtime();
                    if(wait>0)Thread.sleep(wait);
                    if(!allowed() || !transport.audio(token,PcmPacket.tone(chunk)))break;
                    sent++;
                }
                if(sent==PcmPacket.TONE_CHUNKS && allowed()){
                    // Let the final 20ms chunk play before END discards queued samples.
                    long wait=started+PcmPacket.TONE_CHUNKS*20L-SystemClock.elapsedRealtime();
                    if(wait>0)Thread.sleep(wait);
                }
                if(running)stoppedReason=sent==PcmPacket.TONE_CHUNKS && allowed()
                        ?"测试音发送结束，请确认车机是否实际出声":"投屏或 USB 状态变化，测试音提前停止";
            }else{
                record.startRecording();
                if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("声音采集未能开始");
                short[] samples=new short[PcmPacket.CHUNK_BYTES/2];
                byte[] pcm=new byte[PcmPacket.CHUNK_BYTES];
                int used=0;long lastSound=0;
                while(allowed()){
                    int count=record.read(samples,used,samples.length-used,AudioRecord.READ_BLOCKING);
                    if(count<0)throw new IllegalStateException("声音采集已结束，错误 "+count);
                    if(count==0){Thread.sleep(5);continue;}
                    used+=count;if(used<samples.length)continue;
                    int peak=0;
                    for(int i=0;i<samples.length;i++){
                        int value=samples[i];peak=Math.max(peak,Math.abs(value));
                        pcm[i*2]=(byte)value;pcm[i*2+1]=(byte)(value>>8);
                    }
                    Status.audioPeak=peak;
                    long now=SystemClock.elapsedRealtime();if(peak>8){lastSound=now;Status.audioNonSilent.incrementAndGet();}
                    Status.audioStage=lastSound>0 && now-lastSound<3000?"正在通过 USB 发送应用声音":"未检测到有效声音：请播放音乐，或检查应用是否允许采集";
                    Status.audioCaptured.incrementAndGet();
                    if(!allowed() || !transport.audio(token,pcm))break;
                    used=0;
                }
            }
        }catch(Exception e){
            if(running){stoppedReason="USB 声音已停止："+e.getMessage();Trace.log("USB_AUDIO_ERROR",e.toString());}
        }finally{
            running=false;
            if(record!=null){try{record.stop();}catch(Exception ignored){}record.release();}
            transport.endAudio(token,mediaState(false));
            Status.audioDropped=transport.audioDropped();
            Status.audioActive=false;Status.audioStage=stoppedReason;
            Trace.log("USB_AUDIO_STOP",stoppedReason+" written="+Status.audioWritten.get()+" dropped="+transport.audioDropped());
            SessionController.publish();
        }
    }
    boolean running(){return running;}
    void stop(String reason){
        stoppedReason=reason;running=false;
        if(record!=null)try{record.stop();}catch(Exception ignored){}
        if(thread!=null){
            thread.interrupt();
            if(thread!=Thread.currentThread())try{thread.join(600);}catch(InterruptedException e){Thread.currentThread().interrupt();}
        }
    }
}
