package org.opensaiclink.trial;

import android.content.Intent;
import android.os.IBinder;
import com.topjohnwu.superuser.ipc.RootService;

/** Root alternative to the Shizuku UserService; exposes the same bounded display-only IPC. */
public final class RootDisplayService extends RootService {
    private DisplayPowerService display;
    @Override public void onCreate(){display=new DisplayPowerService(this);}
    @Override public IBinder onBind(Intent intent){return display;}
    @Override public void onDestroy(){if(display!=null)display.destroy();}
}
