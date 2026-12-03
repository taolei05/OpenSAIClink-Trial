package org.opensaiclink.trial;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.Build;
import org.json.*;

/** Metadata only: never obtains samples or identifies another app's playback. */
final class AudioDiagnostics {
    private AudioDiagnostics(){}
    static String snapshot(Context context)throws JSONException{
        JSONObject json=new JSONObject().put("schema",1).put("exportedAtMillis",System.currentTimeMillis())
                .put("versionName",BuildConfig.VERSION_NAME).put("versionCode",BuildConfig.VERSION_CODE)
                .put("phoneManufacturer",Build.MANUFACTURER).put("phoneModel",Build.MODEL)
                .put("androidRelease",Build.VERSION.RELEASE).put("androidSdk",Build.VERSION.SDK_INT)
                .put("recordAudioPermission",context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)
                .put("playbackEnabled",new SettingsStore(context).option(UsbAudio.OPTION,false))
                .put("microphoneUsed",false).put("audioSamplesStored",false)
                .put("usbOpen",Status.usbOpen).put("huConfigured",Status.configured)
                .put("projectionActive",Status.capturing).put("huPaused",Status.huPaused)
                .put("audioActive",Status.audioActive).put("audioState",Status.audioStage)
                .put("capturedChunks",Status.audioCaptured.get()).put("nonSilentChunks",Status.audioNonSilent.get())
                .put("lastPeak",Status.audioPeak).put("usbAudioPacketsWritten",Status.audioWritten.get())
                .put("audioAcknowledgements",Status.audioAcks.get()).put("audioChunksDropped",Status.audioDropped)
                .put("maxUsbWriteMs",Status.maxWriteMs.get()).put("maxVideoQueueMs",Status.maxQueueMs.get())
                .put("audioProfile",new JSONObject().put("sampleRate",PcmPacket.RATE).put("channels",1)
                        .put("bitsPerSample",16).put("chunkMillis",20).put("maxQueuedChunks",6).put("maxQueueAgeMillis",120))
                .put("capturePolicyNote","Only MEDIA/GAME/UNKNOWN allowed by target apps; playback attributes may be anonymized. Acknowledgements do not prove audible output.");
        try{
            AudioManager manager=context.getSystemService(AudioManager.class);
            JSONObject system=new JSONObject().put("mode",manager.getMode())
                    .put("musicVolume",manager.getStreamVolume(AudioManager.STREAM_MUSIC))
                    .put("musicMaxVolume",manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
                    .put("musicMuted",manager.isStreamMute(AudioManager.STREAM_MUSIC))
                    .put("outputSampleRate",manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE))
                    .put("outputFramesPerBuffer",manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER));
            JSONArray outputs=new JSONArray();
            for(AudioDeviceInfo device:manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
                JSONArray rates=new JSONArray();for(int rate:device.getSampleRates())rates.put(rate);
                outputs.put(new JSONObject().put("type",device.getType()).put("sampleRates",rates));
            }
            JSONArray players=new JSONArray();
            for(AudioPlaybackConfiguration player:manager.getActivePlaybackConfigurations()){
                AudioAttributes attrs=player.getAudioAttributes();
                players.put(new JSONObject().put("usage",attrs.getUsage()).put("contentType",attrs.getContentType())
                        .put("capturePolicy",attrs.getAllowedCapturePolicy()));
                if(players.length()>=32)break;
            }
            json.put("systemAudio",system.put("outputs",outputs).put("anonymousPlaybackAttributes",players));
        }catch(Exception e){json.put("systemAudioSnapshotError",e.getClass().getSimpleName());}
        return json.toString(2);
    }
}
