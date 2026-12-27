package org.opensaiclink.trial;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Per-package Android compat overrides, with the original raw overrides restored exactly. */
final class AppOrientation implements DisplayPowerLease.Panel {
    interface Compat {
        String dump() throws Exception;
        void put(long change,String pkg,Boolean enabled) throws Exception;
    }
    // Android ActivityInfo @Overridable changes. No process kill is required.
    // Request a landscape window, rather than NOSENSOR (the phone's natural portrait layout).
    // Fixed-to-user-rotation supplies the chosen physical left/right direction independently.
    // Resizable fullscreen windows must not remain in portrait size compatibility mode.
    private static final long[] CHANGES={265464455L,265451093L,265452344L,266124927L,265456536L,174042936L,181146395L};
    private static final boolean[] ENABLED={true,false,false,true,false,true,false};
    private final String pkg;
    private final ForcedRotation rotation;
    private final Compat compat;
    private final Boolean[] previous=new Boolean[CHANGES.length];
    private final boolean[] pending=new boolean[CHANGES.length];
    AppOrientation(String pkg,ForcedRotation rotation,Compat compat){this.pkg=pkg;this.rotation=rotation;this.compat=compat;}
    static Boolean original(String dump,long change,String pkg) {
        Matcher line=Pattern.compile("(?m)^ChangeId\\("+change+";[^\\r\\n]*").matcher(dump);
        if(!line.find())throw new IllegalStateException("Orientation compatibility change unavailable");
        Matcher raw=Pattern.compile("rawOverrides=\\{([^}]*)\\}").matcher(line.group());
        if(!raw.find())return null;
        for(String entry:raw.group(1).split(", ")) {
            int equals=entry.indexOf('=');
            if(equals<0 || !entry.substring(0,equals).equals(pkg))continue;
            String value=entry.substring(equals+1);
            if(!value.matches("true|false"))throw new IllegalStateException("Unsupported existing orientation override");
            return Boolean.valueOf(value);
        }
        return null;
    }
    public void off() throws Exception {
        String dump=compat.dump();
        for(int i=0;i<CHANGES.length;i++)previous[i]=original(dump,CHANGES[i],pkg);
        // Pin the physical display first so applying landscape window overrides cannot flip it.
        rotation.off();
        for(int i=0;i<CHANGES.length;i++) {
            pending[i]=true;compat.put(CHANGES[i],pkg,ENABLED[i]);
        }
    }
    public void restore() throws Exception {
        Exception error=null;
        for(int i=0;i<CHANGES.length;i++)if(pending[i]) {
            try{compat.put(CHANGES[i],pkg,previous[i]);pending[i]=false;}
            catch(Exception e){if(error==null)error=e;else error.addSuppressed(e);}
        }
        try{rotation.restore();}catch(Exception e){if(error==null)error=e;else error.addSuppressed(e);}
        if(error!=null)throw error;
    }
}
