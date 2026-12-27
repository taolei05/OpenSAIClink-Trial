package org.opensaiclink.trial;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.hardware.usb.*;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
public final class MainActivity extends Activity implements SessionController.Observer {
    private static final String USB_PERMISSION="org.opensaiclink.trial.USB_PERMISSION";
    private Runnable unregisterBackCallback=()->{};
    private GlassUi ui;
    private SettingsStore settings;
    private LinearLayout root,body,nav;
    private int tab,appPage;
    private HomeLayout draft,saved;
    private TextView connectionTitle,connectionHint,usbValue,touchValue,shareValue;
    private Button primary,stopButton;
    private final Handler touchHandler=new Handler(Looper.getMainLooper());
    private final Runnable touchRefresh=new Runnable(){public void run(){
        if(!resumed)return;
        updateConnection(SessionController.state.snapshot());touchHandler.postDelayed(this,1000);
    }};
    private boolean registered,resumed,autoHome,usbPending,exportVideo,wallpaperBusy,editingApps;
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){
            if(!USB_PERMISSION.equals(i.getAction()))return;
            usbPending=false;
            UsbAccessory a=AndroidCompat.parcelableExtra(i,UsbManager.EXTRA_ACCESSORY,UsbAccessory.class);
            if(a!=null && getSystemService(UsbManager.class).hasPermission(a))connect(a);
            else toast("\u672a\u83b7\u5f97 USB \u6388\u6743\uff0c\u8bf7\u91cd\u65b0\u8fde\u63a5");
            updateConnection(SessionController.state.snapshot());
        }
    }
    ;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        unregisterBackCallback=AndroidCompat.registerBackCallback(this,()->leaveDraft(this::finish));
        Trace.init(this);
        try{
            settings=new SettingsStore(this);
            saved=settings.layout();
            draft=saved;
        }
        catch(Exception e){
            new AlertDialog.Builder(this).setTitle("\u8bbe\u7f6e\u6682\u65f6\u65e0\u6cd5\u8bfb\u53d6").setMessage("\u539f\u914d\u7f6e\u5df2\u4fdd\u7559\uff0c\u8bf7\u5173\u95ed\u540e\u91cd\u65b0\u6253\u5f00\u5e94\u7528\u91cd\u8bd5\u3002").setPositiveButton("\u5173\u95ed",(d,w)->finish()).setCancelable(false).show();
            return;
        }
        if(state!=null){
            tab=state.getInt("tab");
            appPage=state.getInt("appPage");
            editingApps=state.getBoolean("editingApps");
            autoHome=state.getBoolean("autoHome");
            exportVideo=state.getBoolean("exportVideo");
            try{
                draft=HomeLayout.decode(state.getString("draft",saved.encode()));
                saved=HomeLayout.decode(state.getString("saved",saved.encode()));
            }
            catch(Exception ignored){
                draft=saved=settings.layout();
            }
        }
        else tab=getIntent().getIntExtra("tab",0);
        AndroidCompat.registerReceiver(this,receiver,new IntentFilter(USB_PERMISSION),false);
        registered=true;
        render();
        if(UsbManager.ACTION_USB_ACCESSORY_ATTACHED.equals(getIntent().getAction()))getWindow().getDecorView().post(this::findAccessory);
    }
    private void render(){
        if(settings==null)return;
        ui=new GlassUi(this);
        connectionTitle=null;
        primary=null;
        root=ui.column();
        ui.install(this,root);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        body=ui.column();
        body.setPadding(ui.dp(20),ui.dp(18),ui.dp(20),ui.dp(18));
        scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        ui.add(body,ui.text("OpenSAICLink",18,ui.ink),-2,0);
        if(tab==0)connectionPage();
        else if(tab==1)appsPage();
        else settingsPage();
        nav=new LinearLayout(this);
        nav.setPadding(ui.dp(10),ui.dp(6),ui.dp(10),ui.dp(8));
        nav.setBackground(ui.glass(false));
        String[] labels={
            "\u8fde\u63a5","\u5e94\u7528","\u8bbe\u7f6e"
        }
        ;
        for(int i=0;i<3;i++){
            final int selected=i;
            Button b=ui.button(labels[i],tab==i,v->switchTab(selected));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ui.dp(50),1);
            lp.setMargins(ui.dp(4),0,ui.dp(4),0);
            nav.addView(b,lp);
        }
        root.addView(nav,new LinearLayout.LayoutParams(-1,-2));
        updateConnection(SessionController.state.snapshot());
    }
    private void heading(String title,String hint){
        ui.add(body,ui.text(title,30,ui.ink),-2,22);
        if(!hint.isEmpty())ui.add(body,ui.text(hint,14,ui.muted),-2,8);
    }
    private void connectionPage(){
        connectionTitle=ui.text("\u8fde\u63a5\u4f60\u7684\u8f66\u673a",30,ui.ink);
        ui.add(body,connectionTitle,-2,22);
        connectionHint=ui.text("",14,ui.muted);
        ui.add(body,connectionHint,-2,8);
        LinearLayout hero=ui.card();
        TextView symbol=ui.text("\u624b\u673a  \u2500\u2500\u2500  \u8f66\u673a",25,ui.accent);
        symbol.setGravity(Gravity.CENTER);
        symbol.setPadding(0,ui.dp(24),0,ui.dp(24));
        hero.addView(symbol);
        TextView sub=ui.text("\u4f7f\u7528\u624b\u673a\u4e0a\u7684\u5730\u56fe\u4e0e\u5e38\u7528\u5e94\u7528",15,ui.muted);
        sub.setGravity(Gravity.CENTER);
        hero.addView(sub);
        ui.add(body,hero,-2,22);
        LinearLayout checks=ui.card();
        usbValue=checkRow(checks,"USB \u4e0e\u8f66\u673a",this::findAccessory);
        touchValue=checkRow(checks,"\u8f66\u673a\u89e6\u63a7 \u00b7 \u5fc5\u9700",this::touchRecovery);
        shareValue=checkRow(checks,"\u5c4f\u5e55\u5171\u4eab \u00b7 \u5fc5\u9700",null);
        ui.add(body,checks,-2,16);
        primary=ui.button("\u8fde\u63a5\u8f66\u673a",true,v->{
            SessionState.Snapshot s=SessionController.state.snapshot();
            if(s.projecting())startActivity(CarHomeActivity.intent(this));
            else if(!s.touch)touchRecovery();
            else if(!s.usb)findAccessory();
            else if(s.canStart())requestCapture();
        }
        );
        ui.add(body,primary,56,20);
        stopButton=ui.button("\u505c\u6b62\u6295\u5c4f",false,v->stopService(new Intent(this,LinkService.class)));
        ui.add(body,stopButton,50,10);
        ui.add(body,ui.button("\u9884\u89c8\u8f66\u8f7d\u4e3b\u9875",false,v->startActivity(CarHomeActivity.intent(this).putExtra("preview",true))),50,14);
        TextView usageNote=ui.text("\u4f7f\u7528\u8bf4\u660e\uff1a\u6295\u5c4f\u65f6\uff0c\u90e8\u5206\u56fe\u5c42\u4e0d\u4f1a\u5728\u8f66\u673a\u4e0a\u663e\u793a\uff1b\u90e8\u5206\u5e94\u7528\u9700\u8981\u5f00\u542f\u624b\u673a\u7684\u201c\u81ea\u52a8\u65cb\u8f6c\u5c4f\u5e55\u201d\u529f\u80fd\u3002",12,ui.muted);
        usageNote.setLineSpacing(ui.dp(3),1f);
        ui.add(body,usageNote,-2,12);
    }
    private TextView checkRow(LinearLayout parent,String title,Runnable action){
        LinearLayout r=new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0,ui.dp(15),0,ui.dp(15));
        r.addView(ui.text(title,15,ui.ink),new LinearLayout.LayoutParams(0,-2,1));
        TextView val=ui.text("",14,ui.accent);
        r.addView(val);
        if(action!=null)r.setOnClickListener(v->action.run());
        parent.addView(r);
        return val;
    }
    private void updateConnection(SessionState.Snapshot s){
        if(connectionTitle==null)return;
        connectionTitle.setText(SessionController.label(s));
        connectionHint.setText(!s.message.isEmpty()?s.message:s.projecting()?"\u624b\u673a\u5e94\u7528\u6b63\u5728\u663e\u793a\u5230\u8f66\u673a\uff0c\u968f\u65f6\u53ef\u8fd4\u56de\u4e3b\u9875\u3002":s.stage==SessionState.Stage.AUTHORIZING?"\u8bf7\u5728\u7cfb\u7edf\u5f39\u7a97\u4e2d\u9009\u62e9\u5171\u4eab\u6574\u4e2a\u5c4f\u5e55\u3002":"\u5148\u5f00\u542f\u8f66\u673a\u89e6\u63a7\uff0c\u518d\u8fde\u63a5\u6570\u636e\u7ebf\u5e76\u5f00\u59cb\u6295\u5c4f\u3002");
        usbValue.setText(s.configured?"\u5df2\u5c31\u7eea":s.usb?"\u7b49\u5f85\u8f66\u673a\u54cd\u5e94":usbPending?"\u7b49\u5f85\u6388\u6743":"\u672a\u8fde\u63a5");
        touchValue.setText(RemoteTouchService.enabled(this)?"已授权":"未授权");
        shareValue.setText(s.projecting()?"\u5171\u4eab\u4e2d":s.stage==SessionState.Stage.AUTHORIZING?"\u7b49\u5f85\u6388\u6743":"\u5f00\u59cb\u65f6\u6388\u6743");
        boolean busy=s.stage==SessionState.Stage.CONNECTING||s.stage==SessionState.Stage.AUTHORIZING||s.stage==SessionState.Stage.STARTING||s.stage==SessionState.Stage.STOPPING||usbPending;
        primary.setText(s.projecting()?"\u8fd4\u56de\u8f66\u8f7d\u4e3b\u9875":!s.touch?"\u5f00\u542f\u8f66\u673a\u89e6\u63a7":s.canStart()?"\u5f00\u59cb\u6295\u5c4f":busy?"\u8bf7\u7a0d\u5019\u2026":"\u8fde\u63a5\u8f66\u673a");
        primary.setEnabled(!busy);
        primary.setAlpha(busy?.45f:1f);
        boolean active=s.usb||s.stage==SessionState.Stage.CONNECTING||s.projecting();
        stopButton.setVisibility(active?View.VISIBLE:View.GONE);
        stopButton.setEnabled(s.stage!=SessionState.Stage.STOPPING);
    }
    private boolean dirty(){
        return draft!=null&&!draft.equals(saved);
    }
    private void appsPage(){
        heading("车载应用","左右滑动翻页，长按图标进入编辑");
        LinearLayout panel=ui.card();
        LinearLayout tools=new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.addView(ui.text("主页布局",17,ui.ink),new LinearLayout.LayoutParams(0,-2,1));
        if(editingApps)tools.addView(ui.button("完成",false,v->{editingApps=false;render();}),new LinearLayout.LayoutParams(ui.dp(72),ui.dp(40)));
        panel.addView(tools);
        AppPager pager=new AppPager(this,draft.visibleEditableCells(),3,true,this::editableAppTile);
        int rows=Math.min(3,(draft.size()+3)/3);
        ui.add(panel,pager,Math.max(1,rows)*120,8);
        TextView pages=ui.text("",13,ui.muted);
        pages.setGravity(Gravity.CENTER);
        pages.setMinHeight(ui.dp(40));
        int selectedPage=appPage;
        pager.observe(page->{appPage=page;pages.setText("‹  "+(page+1)+" / "+pager.pageCount()+"  ›");});
        pages.setOnClickListener(v->pager.showPage((pager.currentPage()+1)%pager.pageCount(),true));
        panel.addView(pages,new LinearLayout.LayoutParams(-1,-2));
        pager.showPage(selectedPage,false);
        ui.add(body,panel,-2,20);
        ui.add(body,ui.text(editingApps?"点击 × 从主页移除，点击完成退出编辑":"添加后自动保存，长按图标管理应用",13,ui.muted),-2,14);
        ui.add(body,ui.button("预览车载主页",false,v->leaveDraft(()->startActivity(CarHomeActivity.intent(this).putExtra("preview",true)))),50,10);
    }
    private View editableAppTile(int index){
        String pkg=draft.get(index);
        View tile=ui.tile(pkg,index,true,v->{
            if(pkg.isEmpty())pickApplication();else if(!editingApps)AppLauncher.open(this,pkg);
        },pkg.isEmpty()?null:v->{
            editingApps=true;
            render();
            return true;
        });
        if(!editingApps||pkg.isEmpty())return tile;
        FrameLayout wrapper=new FrameLayout(this);
        wrapper.addView(tile,new FrameLayout.LayoutParams(-1,-1));
        FrameLayout remove=new FrameLayout(this);
        TextView cross=ui.text("×",23,0xffffffff);
        cross.setGravity(Gravity.CENTER);
        cross.setIncludeFontPadding(false);
        android.graphics.drawable.GradientDrawable badge=new android.graphics.drawable.GradientDrawable();
        badge.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        badge.setColor(0xffe3434d);
        cross.setBackground(badge);
        remove.addView(cross,new FrameLayout.LayoutParams(ui.dp(28),ui.dp(28),Gravity.CENTER));
        remove.setContentDescription("移除 "+ui.appName(pkg,index));
        remove.setFocusable(true);
        remove.setOnClickListener(v->{
            HomeLayout next=draft.with(index,"");
            if(settings.save(next)){draft=saved=next;render();toast("已从主页移除");}
            else toast("保存失败，请重试");
        });
        wrapper.addView(remove,new FrameLayout.LayoutParams(ui.dp(48),ui.dp(48)));
        wrapper.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            View image=((LinearLayout)tile).getChildAt(0);
            remove.setX(Math.max(0,image.getRight()-ui.dp(24)));
            remove.setY(Math.max(0,image.getTop()-ui.dp(24)));
        });
        return wrapper;
    }
    private void pickApplication(){
        java.util.ArrayList<String> existing=new java.util.ArrayList<>();
        for(int i=0;i<draft.size();i++)existing.add(draft.get(i));
        startActivityForResult(new Intent(this,AppPickerActivity.class).putExtra("pick",true)
                .putStringArrayListExtra("existing_packages",existing),200);
    }
    private boolean saveDraft(){
        if(!settings.save(draft)){
            toast("\u4fdd\u5b58\u5931\u8d25\uff0c\u8bf7\u91cd\u8bd5");
            return false;
        }
        saved=draft;
        return true;
    }
    private void leaveDraft(Runnable next){
        if(!dirty()){
            next.run();
            return;
        }
        new AlertDialog.Builder(this).setTitle("\u4fdd\u5b58\u5e03\u5c40\u4fee\u6539\uff1f").setMessage("\u79bb\u5f00\u524d\u53ef\u4ee5\u4fdd\u5b58\u6216\u653e\u5f03\u8fd9\u6b21\u4fee\u6539\u3002").setPositiveButton("\u4fdd\u5b58",(d,w)->{
            if(saveDraft())next.run();
        }
        ).setNegativeButton("\u653e\u5f03",(d,w)->{
            draft=saved=settings.layout();
            next.run();
        }
        ).setNeutralButton("\u53d6\u6d88",null).show();
    }
    private void switchTab(int next){
        if(tab==next)return;
        leaveDraft(()->{
            tab=next;
            if(tab==1)draft=saved=settings.layout();
            render();
        }
        );
    }
    private void settingsPage(){
        heading("\u8bbe\u7f6e","");
        LinearLayout display=section("\u663e\u793a\u4e0e\u64cd\u4f5c");
        display.addView(ui.row("\u4e3b\u9898",themeLabel(),v->new AlertDialog.Builder(this).setTitle("\u4e3b\u9898").setSingleChoiceItems(new String[]{
            "\u8ddf\u968f\u7cfb\u7edf","\u6df1\u8272","\u6d45\u8272"
        }
        ,"dark".equals(settings.theme())?1:"light".equals(settings.theme())?2:0,(d,w)->{
            settings.theme(new String[]{
                "system","dark","light"
            }
            [w]);
            d.dismiss();
            render();
        }
        ).show()));
        display.addView(ui.row("车载壁纸",wallpaperBusy?"正在处理…":CarWallpaper.hasCustom(this)?"自定义":"默认",v->chooseWallpaper()));
        display.addView(ui.row("\u753b\u9762\u6bd4\u4f8b",settings.option("fill_display",false)?"\u94fa\u6ee1\u8f66\u673a":"\u5b8c\u6574\u663e\u793a",v->new AlertDialog.Builder(this).setTitle("\u753b\u9762\u6bd4\u4f8b").setSingleChoiceItems(new String[]{
            "\u5b8c\u6574\u663e\u793a\uff08\u4fdd\u7559\u6bd4\u4f8b\uff09","\u94fa\u6ee1\u8f66\u673a\uff08\u53ef\u80fd\u62c9\u5bbd\u753b\u9762\uff09"
        }
        ,settings.option("fill_display",false)?1:0,(d,w)->{
            settings.setOption("fill_display",w==1);
            d.dismiss();
            nextCaptureNotice();
            render();
        }
        ).show()));
        toggle(display,"\u60ac\u6d6e\u4e3b\u9875\u6309\u94ae","return_overlay",true,false);
        display.addView(ui.row(getString(R.string.projection_brightness),
                getString(R.string.brightness_percent,settings.projectionBrightness()),v->chooseBrightness()));
        toggle(display,getString(R.string.low_brightness_projection),ProjectionBrightness.LOW_BRIGHTNESS_OPTION,false,true);
        ui.add(display,ui.text(getString(R.string.low_brightness_projection_help),13,ui.muted),-2,4);
        display.addView(ui.row("特权方式",ScreenOffController.backendLabel(this),v->choosePrivilegeBackend()));
        display.addView(ui.row("物理熄屏与方向",ScreenOffController.granted()?"手动控制":"需授权",v->startActivity(new Intent(this,ScreenOffActivity.class))));
        display.addView(ui.row("车机触控方式",settings.option(RemoteTouchService.DIRECT_TOUCH,false)?ScreenOffController.backendLabel(this)+" 直接触控":"无障碍",v->chooseTouchChannel()));
        ui.add(display,ui.text("直接触控复用所选 Root 或 Shizuku 授权；仍须开启车机触控服务。特权通道未就绪或失败时，新的点击使用无障碍。",13,ui.muted),-2,4);
        toggle(display,"主页应用强制横屏（"+ScreenOffController.backendLabel(this)+"）",ScreenOffController.FORCE_LANDSCAPE,false,false);
        ui.add(display,ui.text("需授权所选的 Shizuku 或 Root。从投屏主页打开时按所选方向横屏，并尝试按横向全宽展开，退出后恢复。已运行的旧页面可能需退出后重新打开。",13,ui.muted),-2,4);
        toggle(display,"\u53cc\u6307\u7f29\u653e","multitouch",true,false);
        toggle(display,"\u4f18\u5148\u4f4e\u5ef6\u8fdf","responsive",true,true);
        int selectedFps=getSharedPreferences("trial",MODE_PRIVATE).getInt("projection_fps",0);
        display.addView(ui.row("投屏帧率",selectedFps==0?"跟随现有设置":selectedFps+" 帧",v->chooseProjectionFps()));
        toggle(display,"\u6295\u5c4f\u65f6\u81ea\u52a8\u65cb\u8f6c","landscape",true,false);
        display.addView(ui.row("横屏方向",ProjectionRotation.direction(this)==ProjectionDirection.LEFT?"左横屏":"右横屏",v->chooseDirection()));
        toggle(display,"锁定投屏方向",ProjectionRotation.LOCK_DIRECTION,false,false);
        ui.add(display,ui.text("左横屏：摄像头左、充电口右；右横屏相反。开启锁定后，本应用页面和投屏保持所选方向，主页应用强制横屏也使用同一方向。",13,ui.muted),-2,4);
        LinearLayout connection=section("\u8fde\u63a5");
        connection.addView(ui.row("恢复车机触控",RemoteTouchService.connectionLabel(this),v->touchRecovery()));
        connection.addView(ui.row("USB 声音（试验）",settings.option(UsbAudio.OPTION,false)?"下次投屏开启":"关闭",v->startActivity(new Intent(this,UsbAudioActivity.class))));
        connection.addView(ui.row("\u6743\u9650\u7ba1\u7406","",v->permissions()));
        connection.addView(ui.row("声音使用说明","",v->message("声音使用说明","默认通过手机与车机的蓝牙连接播放。USB 声音可在“USB 声音（试验）”中测试并开启，仅支持允许共享的应用声音。声音采集是复制播放内容，手机或蓝牙可能仍会出声。")));
        LinearLayout help=section("\u5e2e\u52a9\u4e0e\u8bca\u65ad");
        help.addView(ui.row("\u4f7f\u7528\u6307\u5357","",v->message("\u4f7f\u7528\u6307\u5357","1. \u5f00\u542f\u8f66\u673a\u89e6\u63a7\u5e76\u8fde\u63a5\u6570\u636e\u7ebf\u3002\n2. \u70b9\u51fb\u5f00\u59cb\u6295\u5c4f\uff0c\u5728\u7cfb\u7edf\u5f39\u7a97\u6388\u6743\u5171\u4eab\u6574\u4e2a\u5c4f\u5e55\u3002\n3. \u8fdb\u5165\u5730\u56fe\u6216\u5176\u4ed6\u5e94\u7528\uff0c\u70b9\u60ac\u6d6e\u4e3b\u9875\u8fd4\u56de\u3002\n4. \u505c\u6b62\u6295\u5c4f\u540e\u6062\u590d\u624b\u673a\u65b9\u5411\u3002\n\n\u624b\u673a\u539f\u684c\u9762\u4fdd\u6301\u7cfb\u7edf\u539f\u6765\u7684\u65b9\u5411\u3002")));
        Switch record=new Switch(this);
        record.setText("\u8bb0\u5f55\u4e0b\u4e00\u6b21\u6295\u5c4f\u95ee\u9898");
        record.setTextColor(ui.ink);
        record.setTextSize(15);
        record.setPadding(ui.dp(4),ui.dp(16),ui.dp(4),ui.dp(16));
        record.setChecked(settings.recordingArmed());
        record.setOnCheckedChangeListener((b,on)->{
            if(on)new AlertDialog.Builder(this).setTitle("\u5305\u542b\u5c4f\u5e55\u5f55\u5236\u7247\u6bb5\uff1f").setMessage("\u4e0b\u4e00\u6b21\u6295\u5c4f\u4f1a\u4fdd\u5b58\u6700\u591a 10 MiB \u7684\u753b\u9762\u7247\u6bb5\uff0c\u53ef\u80fd\u5305\u542b\u5c4f\u5e55\u4e0a\u7684\u4e2a\u4eba\u5185\u5bb9\u3002\u7ed3\u675f\u540e\u81ea\u52a8\u5173\u95ed\uff0c\u53ef\u5728\u5bfc\u51fa\u65f6\u9009\u62e9\u662f\u5426\u5305\u542b\u7247\u6bb5\u3002").setPositiveButton("\u5f00\u542f",(d,w)->settings.armRecording(true)).setNegativeButton("\u53d6\u6d88",(d,w)->{
                settings.armRecording(false);
                record.setChecked(false);
            }
            ).setOnCancelListener(d->{
                settings.armRecording(false);
                record.setChecked(false);
            }
            ).show();
            else settings.armRecording(false);
        }
        );
        help.addView(record);
        help.addView(ui.row("\u5bfc\u51fa\u8bca\u65ad",Trace.hasVideo()?"\u53ef\u9009\u5f55\u5c4f":"\u4ec5\u65e5\u5fd7",v->exportDialog()));
        help.addView(ui.row("\u5173\u4e8e",BuildConfig.VERSION_NAME,v->message("OpenSAICLink","\u7248\u672c "+BuildConfig.VERSION_NAME+"\n\u9762\u5411\u5df2\u9a8c\u8bc1\u7684 K80 / A7 \u8fde\u63a5\u65b9\u5f0f\u3002\n\u4ec5\u5728\u4f60\u6388\u6743\u540e\u5171\u4eab\u5c4f\u5e55\u548c\u6267\u884c\u8f66\u673a\u89e6\u63a7\u3002")));
    }
    private LinearLayout section(String name){
        LinearLayout card=ui.card();
        ui.add(card,ui.text(name,14,ui.muted),-2,0);
        ui.add(body,card,-2,18);
        return card;
    }
    private String themeLabel(){
        return "dark".equals(settings.theme())?"\u6df1\u8272":"light".equals(settings.theme())?"\u6d45\u8272":"\u8ddf\u968f\u7cfb\u7edf";
    }
    private void toggle(LinearLayout parent,String label,String key,boolean fallback,boolean next){
        Switch s=new Switch(this);
        s.setText(label);
        s.setTextColor(ui.ink);
        s.setTextSize(15);
        s.setPadding(ui.dp(4),ui.dp(15),ui.dp(4),ui.dp(15));
        s.setChecked(settings.option(key,fallback));
        s.setOnCheckedChangeListener((b,on)->{
            settings.setOption(key,on);
            if("return_overlay".equals(key))RemoteTouchService.refreshOrientation();
            if("multitouch".equals(key))RemoteTouchService.releaseCurrent();
            if("landscape".equals(key)){
                if(!on){settings.setOption(ProjectionRotation.LOCK_DIRECTION,false);ProjectionRotation.restore(this);}
                ProjectionRotation.settingsChanged(this);updateOrientation();render();
            }
            if(ProjectionRotation.LOCK_DIRECTION.equals(key)){
                if(on)settings.setOption("landscape",true);
                ProjectionRotation.settingsChanged(this);updateOrientation();render();
            }
            if(ScreenOffController.FORCE_LANDSCAPE.equals(key)){
                if(!on)ScreenOffController.releaseLandscape();
                else if(!ScreenOffController.granted())toast("请在物理熄屏与方向中授权 "+ScreenOffController.backendLabel(this));
            }
            if(next)nextCaptureNotice();
        }
        );
        parent.addView(s);
    }
    private void choosePrivilegeBackend(){
        new AlertDialog.Builder(this).setTitle("特权方式").setSingleChoiceItems(new String[]{"Shizuku","Root（已 Root 手机）"},
                ScreenOffController.useRoot(this)?1:0,(dialog,which)->{
                    ScreenOffController.selectBackend(this,which==1);dialog.dismiss();render();
                    if(!ScreenOffController.granted())toast("请打开“物理熄屏与方向”授权 "+ScreenOffController.backendLabel(this));
                }).setNegativeButton("取消",null).show();
    }
    private void chooseTouchChannel(){
        String[] choices={"无障碍（默认）",ScreenOffController.backendLabel(this)+" 直接触控"};
        new AlertDialog.Builder(this).setTitle("车机触控方式").setSingleChoiceItems(choices,
                settings.option(RemoteTouchService.DIRECT_TOUCH,false)?1:0,(dialog,which)->{
                    settings.setOption(RemoteTouchService.DIRECT_TOUCH,which==1);RemoteTouchService.releaseCurrent();
                    if(which==1){ScreenOffController.prepare(this);if(!ScreenOffController.granted())toast("请在“物理熄屏与方向”授权 "+ScreenOffController.backendLabel(this));}
                    dialog.dismiss();render();
                }).setNegativeButton("取消",null).show();
    }
    private void chooseProjectionFps(){
        int current=getSharedPreferences("trial",MODE_PRIVATE).getInt("projection_fps",0);
        new AlertDialog.Builder(this).setTitle("投屏帧率")
                .setSingleChoiceItems(new String[]{"跟随现有设置","最高 15 帧（省带宽）","最高 30 帧（更流畅）"},current==15?1:current==30?2:0,(dialog,which)->{
                    getSharedPreferences("trial",MODE_PRIVATE).edit().putInt("projection_fps",new int[]{0,15,30}[which]).apply();
                    dialog.dismiss();nextCaptureNotice();render();
                }).setNegativeButton("取消",null).show();
    }
    private void touchRecovery(){
        if(!RemoteTouchService.enabled(this)){openTouchSettings();return;}
        boolean connected=Status.touchReady;
        new AlertDialog.Builder(this).setTitle("恢复车机触控")
                .setMessage(connected?"先清除卡住的手势，再重新点击车机。若仍无反应，可进入系统设置，将本应用的车机触控关闭后重新开启。"
                        :"系统开关已开启，但触控服务尚未连接。请进入系统设置，将本应用的车机触控关闭后重新开启，返回后会自动更新状态。")
                .setPositiveButton(connected?"恢复触控":"打开触控设置",(d,w)->{
                    if(!connected || !RemoteTouchService.recoverRelay())openTouchSettings();
                    else toast("已清除等待中的手势，请重新点击车机");
                }).setNeutralButton("触控设置",(d,w)->openTouchSettings()).setNegativeButton("取消",null).show();
    }
    private void openTouchSettings(){
        openSettings(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }
    private void chooseDirection(){
        String[] labels={"左横屏（摄像头左，充电口右）","右横屏（摄像头右，充电口左）"};
        new AlertDialog.Builder(this).setTitle("横屏方向").setSingleChoiceItems(labels,
                ProjectionRotation.direction(this)==ProjectionDirection.LEFT?0:1,(dialog,which)->{
                    if(!ProjectionRotation.setDirection(this,which==0?ProjectionDirection.LEFT:ProjectionDirection.RIGHT)){
                        toast("保存方向失败，请重试");return;
                    }
                    dialog.dismiss();updateOrientation();render();
                }).setNegativeButton("取消",null).show();
    }
    private void updateOrientation(){
        int orientation=ProjectionRotation.activityOrientation(this,android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        if(getRequestedOrientation()!=orientation)setRequestedOrientation(orientation);
    }
    private void chooseBrightness(){
        int[] levels={5,10,20,30,40,50,60,70,80,90};
        String[] labels=new String[levels.length];
        int selected=-1;
        int current=settings.projectionBrightness();
        for(int i=0;i<levels.length;i++){
            labels[i]=getString(R.string.brightness_percent,levels[i]);
            if(levels[i]==current)selected=i;
        }
        new AlertDialog.Builder(this).setTitle(R.string.projection_brightness)
                .setSingleChoiceItems(labels,selected,(dialog,which)->{
                    settings.setProjectionBrightness(levels[which]);
                    dialog.dismiss();
                    nextCaptureNotice();
                    render();
                }).show();
    }
    private void chooseWallpaper(){
        if(wallpaperBusy){toast("正在处理壁纸，请稍候");return;}
        new AlertDialog.Builder(this).setTitle("车载壁纸").setItems(new String[]{"从手机选择图片","恢复默认壁纸","预览车载主页"},(dialog,which)->{
            if(which==0){
                try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),201);}
                catch(ActivityNotFoundException e){toast("未找到图片选择器");}
            }else if(which==1){
                try{CarWallpaper.clear(this);render();toast("已恢复默认壁纸");}
                catch(IOException e){toast("恢复失败，请重试");}
            }else startActivity(CarHomeActivity.intent(this).putExtra("preview",true));
        }).show();
    }
    private void importWallpaper(Uri uri){
        wallpaperBusy=true;
        render();
        new Thread(()->{
            boolean success;
            try{CarWallpaper.save(getApplicationContext(),uri);success=true;}
            catch(IOException|RuntimeException e){success=false;}
            final boolean saved=success;
            runOnUiThread(()->{
                wallpaperBusy=false;
                if(isFinishing()||isDestroyed())return;
                render();
                toast(saved?"壁纸已更新":"无法读取这张图片，请选择其他图片");
            });
        },"wallpaper-import").start();
    }
    private void nextCaptureNotice(){
        if(Status.capturing)toast("\u5df2\u4fdd\u5b58\uff0c\u4e0b\u6b21\u6295\u5c4f\u751f\u6548");
    }
    private void permissions(){
        new AlertDialog.Builder(this).setTitle("\u6743\u9650\u7ba1\u7406").setItems(new String[]{
            "\u8f66\u673a\u89e6\u63a7\uff08\u65e0\u969c\u788d\uff0c\u5fc5\u9700\uff09",getString(R.string.display_settings_permission),"\u6295\u5c4f\u901a\u77e5"
        }
        ,(d,w)->{
            if(w==0)touchRecovery();
            else if(w==1)openSettings(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+getPackageName())));
            else if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{
                Manifest.permission.POST_NOTIFICATIONS
            }
            ,12);
            else openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
        }
        ).show();
    }
    private void message(String title,String text){
        new AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("\u77e5\u9053\u4e86",null).show();
    }
    private void openSettings(Intent i){
        try{
            startActivity(i);
        }
        catch(Exception e){
            toast("\u8bf7\u5728\u7cfb\u7edf\u8bbe\u7f6e\u4e2d\u624b\u52a8\u6253\u5f00\u5bf9\u5e94\u6743\u9650");
        }
    }
    private void toast(String value){
        Toast.makeText(this,value,Toast.LENGTH_SHORT).show();
    }
    private void findAccessory(){
        SessionState.Snapshot s=SessionController.state.snapshot();
        if(s.stage==SessionState.Stage.STOPPING||s.stage==SessionState.Stage.CONNECTING||s.projecting()||s.stage==SessionState.Stage.AUTHORIZING||s.stage==SessionState.Stage.STARTING)return;
        UsbManager manager=getSystemService(UsbManager.class);
        UsbAccessory[] all=manager.getAccessoryList();
        if(all==null||all.length==0){
            toast("\u8bf7\u7528\u6570\u636e\u7ebf\u8fde\u63a5\u8f66\u673a\u5e76\u6253\u5f00 SAICLink");
            return;
        }
        UsbAccessory chosen=null;
        for(UsbAccessory a:all)if("WeLink".equals(a.getModel()))chosen=a;
        if(chosen==null){
            toast("\u672a\u53d1\u73b0\u652f\u6301\u7684\u8f66\u673a\u8fde\u63a5");
            return;
        }
        if(manager.hasPermission(chosen)){
            connect(chosen);
            return;
        }
        usbPending=true;
        updateConnection(s);
        manager.requestPermission(chosen,PendingIntent.getBroadcast(this,0,new Intent(USB_PERMISSION).setPackage(getPackageName()),AndroidCompat.usbPermissionFlags()));
    }
    private void connect(UsbAccessory a){
        if(!SessionController.state.connect())return;
        SessionController.publish();
        try{
            startForegroundService(new Intent(this,LinkService.class).setAction(LinkService.CONNECT).putExtra(UsbManager.EXTRA_ACCESSORY,a));
        }
        catch(Exception e){
            SessionController.state.ended(SessionState.Stage.ERROR,"\u8fde\u63a5\u672a\u542f\u52a8\uff0c\u8bf7\u56de\u5230\u5e94\u7528\u91cd\u8bd5");
            SessionController.publish();
            Trace.log("CONNECT_REQUEST_ERROR",e.toString());
        }
    }
    private void requestCapture(){
        if(!SessionController.state.authorize()){
            toast("\u8bf7\u5148\u8fde\u63a5\u8f66\u673a\u5e76\u5f00\u542f\u8f66\u673a\u89e6\u63a7");
            return;
        }
        SessionController.publish();
        try{
            MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);
            startActivityForResult(AndroidCompat.screenCaptureIntent(manager),100);
        }
        catch(Exception e){
            SessionController.state.cancelAuthorization();
            SessionController.publish();
            toast("\u65e0\u6cd5\u6253\u5f00\u5c4f\u5e55\u5171\u4eab\u6388\u6743");
        }
    }
    private void exportDialog(){
        CheckBox include=new CheckBox(this);
        include.setText("\u5305\u542b\u4e0a\u6b21\u5f55\u5c4f\u7247\u6bb5\uff08\u6700\u591a 10 MiB\uff09");
        include.setEnabled(Trace.hasVideo());
        new AlertDialog.Builder(this).setTitle("\u5bfc\u51fa\u8bca\u65ad").setMessage("\u9ed8\u8ba4\u53ea\u5bfc\u51fa\u8fde\u63a5\u65e5\u5fd7\u3002\u52fe\u9009\u540e\u5c06\u9644\u5e26\u4e0a\u6b21\u624b\u52a8\u8bb0\u5f55\u7684\u5c4f\u5e55\u7247\u6bb5\u3002").setView(include).setPositiveButton("\u9009\u62e9\u4fdd\u5b58\u4f4d\u7f6e",(d,w)->{
            exportVideo=include.isChecked();
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"OpenSAICLink-diagnostic-"+System.currentTimeMillis()+".zip"),101);
        }
        ).setNegativeButton("\u53d6\u6d88",null).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==201){
            if(result==RESULT_OK&&data!=null&&data.getData()!=null)importWallpaper(data.getData());
            return;
        }
        if(request==200&&result==RESULT_OK&&data!=null){
            java.util.ArrayList<String> packages=data.getStringArrayListExtra("packages");
            if(packages==null){
                packages=new java.util.ArrayList<>();
                String single=data.getStringExtra("package");
                if(single!=null)packages.add(single);
            }
            if(!packages.isEmpty()){
                HomeLayout next=draft.addAll(packages).available(pkg->getPackageManager().getLaunchIntentForPackage(pkg)!=null);
                if(settings.save(next)){draft=saved=next;render();}
                else toast("保存失败，请重试");
            }
        }
        else if(request==100){
            SessionState.Snapshot s=SessionController.state.snapshot();
            if(result!=RESULT_OK||data==null){
                SessionController.state.cancelAuthorization();
                SessionController.publish();
                return;
            }
            if(s.stage!=SessionState.Stage.AUTHORIZING||!s.touch||!s.configured||!s.usb){
                SessionController.state.cancelAuthorization();
                SessionController.publish();
                toast("\u8fde\u63a5\u6216\u89e6\u63a7\u72b6\u6001\u5df2\u53d8\u5316\uff0c\u8bf7\u91cd\u65b0\u5f00\u59cb");
                return;
            }
            autoHome=true;
            try{
                startForegroundService(new Intent(this,LinkService.class).setAction(LinkService.CAPTURE).putExtra(LinkService.GRANT,data).putExtra("result",result));
            }
            catch(Exception e){
                autoHome=false;
                SessionController.state.cancelAuthorization();
                SessionController.publish();
                toast("\u6295\u5c4f\u672a\u542f\u52a8\uff0c\u8bf7\u91cd\u8bd5");
            }
        }
        else if(request==101&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            final boolean include=exportVideo;
            Uri destination=data.getData();
            new Thread(()->{
                try(OutputStream out=getContentResolver().openOutputStream(destination)){
                    if(out==null)throw new IOException("No destination");
                    Trace.export(out,include);
                    runOnUiThread(()->toast("\u8bca\u65ad\u5305\u5df2\u4fdd\u5b58"));
                }
                catch(Exception e){
                    Trace.log("EXPORT_ERROR",e.toString());
                    runOnUiThread(()->toast("\u5bfc\u51fa\u5931\u8d25\uff0c\u8bf7\u91cd\u8bd5"));
                }
            }
            ,"diagnostic-export").start();
        }
    }
    public void changed(SessionState.Snapshot s){
        updateOrientation();
        updateConnection(s);
        if(resumed&&autoHome&&s.projecting()){
            autoHome=false;
            startActivity(CarHomeActivity.intent(this));
        }
        if(s.stage==SessionState.Stage.ERROR||s.stage==SessionState.Stage.DISCONNECTED||s.stage==SessionState.Stage.IDLE)autoHome=false;
    }
    @Override protected void onResume(){
        super.onResume();
        ProjectionRotation.recover(this);
        updateOrientation();
        ProjectionBrightness.recover(this);
        resumed=true;
        touchHandler.removeCallbacks(touchRefresh);touchHandler.post(touchRefresh);
        if(settings!=null){
            if(!dirty())draft=saved=settings.layout();
            render();
            SessionController.observe(this);
        }
    }
    @Override protected void onPause(){
        resumed=false;
        touchHandler.removeCallbacks(touchRefresh);
        SessionController.remove(this);
        super.onPause();
    }
    @Override public void onConfigurationChanged(Configuration cfg){
        super.onConfigurationChanged(cfg);
        updateOrientation();
        render();
    }
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);
        b.putInt("tab",tab);
        b.putInt("appPage",appPage);
        b.putBoolean("editingApps",editingApps);
        b.putBoolean("autoHome",autoHome);
        b.putBoolean("exportVideo",exportVideo);
        if(draft!=null){
            b.putString("draft",draft.encode());
            b.putString("saved",saved.encode());
        }
    }
    @SuppressWarnings("deprecation")
    @android.annotation.SuppressLint("GestureBackNavigation") // Legacy back; API 33+ uses the registered OnBackInvokedCallback.
    @Override public void onBackPressed(){
        leaveDraft(this::finish);
    }
    @Override protected void onDestroy(){
        touchHandler.removeCallbacks(touchRefresh);
        unregisterBackCallback.run();
        SessionController.remove(this);
        if(registered)unregisterReceiver(receiver);
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);
        setIntent(i);
        if(i.hasExtra("tab"))leaveDraft(()->{
            tab=i.getIntExtra("tab",0);
            render();
        }
        );
        if(UsbManager.ACTION_USB_ACCESSORY_ATTACHED.equals(i.getAction()))findAccessory();
    }
}
