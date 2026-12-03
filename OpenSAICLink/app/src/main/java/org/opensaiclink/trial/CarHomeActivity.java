package org.opensaiclink.trial;
import android.app.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.os.*;
import android.view.*;
import android.widget.*;
public final class CarHomeActivity extends Activity implements SessionController.Observer {
    private GlassUi ui;
    private SettingsStore settings;
    private boolean preview;
    private int page;
    private CarHomeView home;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){
        public void run(){
            if(home!=null)home.updateStatus();
            handler.postDelayed(this,30000);
        }
    }
    ;
    public static Intent intent(Context c){
        return new Intent(c,CarHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        preview=getIntent().getBooleanExtra("preview",false);
        if(b!=null)page=b.getInt("page");
        setRequestedOrientation(ProjectionRotation.activityOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        settings=new SettingsStore(this);
        render();
    }
    private void render(){
        if(home!=null)page=home.currentPage();
        ui=new GlassUi(this);
        HomeLayout layout=settings.layout();
        home=new CarHomeView(this,ui,layout,preview,
                index->open(index,layout.get(index)),
                this::moveApplication,
                ()->startActivity(new Intent(this,MainActivity.class).putExtra("tab",2)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        home.showPage(page);
        setContentView(home);
        home.setOnApplyWindowInsetsListener((view,insets)->{
            android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.displayCutout());
            view.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            return insets;
        });
        WindowInsetsController controller=getWindow().getInsetsController();
        if(controller!=null){
            controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsets.Type.systemBars());
        }
    }
    private void open(int i,String pkg){
        if(i==HomeLayout.ALL){
            startActivity(new Intent(this,AppPickerActivity.class).putExtra("pick",false).putExtra("preview",preview));
            return;
        }
        AppLauncher.open(this,pkg);
    }
    private void moveApplication(int from,int to){
        HomeLayout current=settings.layout();
        if(from<0||from>=current.size()||to<0||to>current.size())return;
        if(!settings.save(current.move(from,to)))Toast.makeText(this,"保存失败，请重试",Toast.LENGTH_LONG).show();
        render();
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);
        setIntent(i);
        preview=i.getBooleanExtra("preview",false);
        render();
        changed(SessionController.state.snapshot());
    }
    @Override protected void onSaveInstanceState(Bundle b){
        b.putInt("page",home==null?page:home.currentPage());
        super.onSaveInstanceState(b);
    }
    @Override protected void onResume(){
        super.onResume();
        Status.carHomeVisible=true;
        RemoteTouchService.noteUserInteraction();
        render();
        handler.post(tick);
        SessionController.observe(this);
    }
    @Override protected void onPause(){
        Status.carHomeVisible=false;
        SessionController.remove(this);
        handler.removeCallbacks(tick);
        super.onPause();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        RemoteTouchService.noteUserInteraction();
        return super.dispatchTouchEvent(event);
    }
    public void changed(SessionState.Snapshot s){
        if(!preview&&!s.projecting()&&s.stage!=SessionState.Stage.STARTING){
            finish();
            return;
        }
        int orientation=ProjectionRotation.activityOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        if(getRequestedOrientation()!=orientation)setRequestedOrientation(orientation);
    }
}
