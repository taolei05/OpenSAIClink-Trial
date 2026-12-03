package org.opensaiclink.trial;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** A bounded audio-only event log; unrelated session logs and media files are never exported. */
public final class AudioLog {
    private static final Set<String> EVENTS=Set.of("START","CAPTURE_STARTED","CAPTURE_STOPPED","CAPTURE_ENDED",
            "USB_OPEN","USB_DETACHED","USB_CLOSED","HU_SOURCE","USB_TX_STALLED");
    private final File directory,current,previous;
    private final int limit;
    public AudioLog(File directory,int limitBytes){
        if(directory==null || limitBytes<1024)throw new IllegalArgumentException("Invalid audio log bounds");
        this.directory=directory;this.limit=limitBytes;
        current=new File(directory,"audio-session.log");previous=new File(directory,"audio-previous.log");
    }
    public static boolean accepts(String event){
        return event!=null && (event.startsWith("USB_AUDIO_") || EVENTS.contains(event));
    }
    public synchronized void log(String line)throws IOException{
        if(line==null)throw new IllegalArgumentException("Missing log line");
        if(!directory.isDirectory() && !directory.mkdirs())throw new IOException("Cannot create audio log directory");
        String clean=line.replace('\r',' ').replace('\n',' ');
        int length=Math.min(clean.length(),Math.min(3000,limit/4));
        if(length>0 && Character.isHighSurrogate(clean.charAt(length-1)))length--;
        byte[] bytes=(clean.substring(0,length)+"\n").getBytes(StandardCharsets.UTF_8);
        if(current.isFile() && current.length()+bytes.length>limit)
            Files.move(current.toPath(),previous.toPath(),StandardCopyOption.REPLACE_EXISTING);
        try(OutputStream out=new FileOutputStream(current,true)){out.write(bytes);}
    }
    public void export(OutputStream output,String snapshotJson)throws IOException{
        if(snapshotJson==null)throw new IllegalArgumentException("Missing audio snapshot");
        Map<String,byte[]> snapshot=new LinkedHashMap<>();
        synchronized(this){
            for(File file:new File[]{previous,current})
                if(file.isFile())snapshot.put(file.getName(),Files.readAllBytes(file.toPath()));
        }
        // A document provider can block on network I/O; never hold the logging monitor while writing to it.
        try(ZipOutputStream zip=new ZipOutputStream(output)){
            text(zip,"audio-state.json",snapshotJson);
            for(var entry:snapshot.entrySet()){
                zip.putNextEntry(new ZipEntry(entry.getKey()));zip.write(entry.getValue());
                zip.closeEntry();
            }
            text(zip,"README.txt","OpenSAICLink USB audio diagnostics\n"
                    +"Contains metadata and audio-related events only. No captured audio or screen recording.\n"
                    +"Playback attributes can be anonymized by Android; they do not prove capture eligibility.\n"
                    +"Acks and successful USB writes do not prove sound from the head unit.\n"
                    +"Dropped chunks include queue expiry, congestion and pending samples cleared at stop.\n");
        }
    }
    private static void text(ZipOutputStream zip,String name,String value)throws IOException{
        zip.putNextEntry(new ZipEntry(name));zip.write(value.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
    }
}
