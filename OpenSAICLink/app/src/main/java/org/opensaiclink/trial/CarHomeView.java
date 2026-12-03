package org.opensaiclink.trial;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.BatteryManager;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.BiConsumer;

/** The car launcher surface; application selection and session state stay in the activity. */
final class CarHomeView extends LinearLayout {
    private static final int WHITE=0xfff7f9ff;
    private final GlassUi ui;
    private final HomeLayout layout;
    private final IntConsumer open;
    private final BiConsumer<Integer,Integer> move;
    private final TextView clock,battery;
    private final AppPager pager;
    private final TextView pageLabel;
    private final List<ImageView> gridIcons=new ArrayList<>();
    private int columns;

    CarHomeView(Context context,GlassUi ui,HomeLayout layout,boolean preview,
                IntConsumer open,BiConsumer<Integer,Integer> move,Runnable settings){
        super(context);
        this.ui=ui;
        this.layout=layout;
        this.open=open;
        this.move=move;
        setOrientation(HORIZONTAL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setBackground(CarWallpaper.background(context));

        LinearLayout dock=ui.column();
        dock.setGravity(Gravity.CENTER_HORIZONTAL);
        dock.setPadding(ui.dp(8),ui.dp(12),ui.dp(8),ui.dp(8));
        dock.setBackground(surface(0xc01a2435,22));
        LinearLayout.LayoutParams dockParams=new LinearLayout.LayoutParams(ui.dp(76),-1);
        dockParams.setMargins(ui.dp(12),ui.dp(12),0,ui.dp(12));
        addView(dock,dockParams);

        clock=label("",19);
        clock.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        dock.addView(clock,new LinearLayout.LayoutParams(-1,ui.dp(28)));
        battery=label("",11);
        battery.setTextColor(0xffd0d9eb);
        dock.addView(battery,new LinearLayout.LayoutParams(-1,ui.dp(20)));
        dock.addView(new View(context),new LinearLayout.LayoutParams(1,0,1));
        int shortcuts=0;
        for(int cell:layout.visibleEditableCells()){
            String pkg=layout.get(cell);
            if(pkg.isEmpty()||context.getPackageManager().getLaunchIntentForPackage(pkg)==null)continue;
            addDock(dock,pkg,cell,null,()->open.accept(cell));
            if(++shortcuts==2)break;
        }
        addDock(dock,"",-2,new SettingsIcon(),settings);
        dock.addView(new View(context),new LinearLayout.LayoutParams(1,0,1));
        addDock(dock,"#all",HomeLayout.ALL,new GlassUi.Symbol("grid",WHITE),()->open.accept(HomeLayout.ALL));

        LinearLayout content=ui.column();
        content.setPadding(ui.dp(14),ui.dp(14),ui.dp(20),ui.dp(10));
        addView(content,new LinearLayout.LayoutParams(0,-1,1));
        int[] applications=new int[layout.size()];
        for(int i=0;i<applications.length;i++)applications[i]=i;
        pager=new AppPager(context,applications,4,false,this::appTile);
        pager.onEmptyDrop(from->move.accept(from,layout.size()));
        columns=4;
        content.addView(pager,new LinearLayout.LayoutParams(-1,0,1));
        pageLabel=label("",12);
        pager.observe(page->{
            pageLabel.setText("‹  "+(page+1)+" / "+pager.pageCount()+"  ›");
            pageLabel.setContentDescription("第 "+(page+1)+" 页，共 "+pager.pageCount()+" 页");
        });
        pageLabel.setOnClickListener(v->pager.showPage((pager.currentPage()+1)%pager.pageCount(),true));
        content.addView(pageLabel,new LinearLayout.LayoutParams(-1,ui.dp(24)));
        TextView hint=label(layout.size()==0?"请在手机的应用页添加应用":preview?"主页预览 · 长按拖动调整顺序":"长按拖动调整顺序",11);
        hint.setTextColor(0xffd3d9e9);
        content.addView(hint,new LinearLayout.LayoutParams(-1,ui.dp(24)));
        updateStatus();
    }

    void updateStatus(){
        clock.setText(android.text.format.DateFormat.getTimeFormat(getContext()).format(new Date()));
        BatteryManager manager=getContext().getSystemService(BatteryManager.class);
        int percent=manager==null?-1:manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        battery.setText(percent>=0&&percent<=100?percent+"%":"");
    }

    private TextView label(String text,int size){
        TextView label=ui.text(text,size,WHITE);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setShadowLayer(ui.dp(2),0,ui.dp(1),0x88000000);
        return label;
    }

    private void addDock(LinearLayout dock,String pkg,int index,Drawable glyph,Runnable action){
        ImageView icon=icon(pkg,index,glyph);
        FrameLayout button=new FrameLayout(getContext());
        FrameLayout.LayoutParams imageParams=new FrameLayout.LayoutParams(ui.dp(34),ui.dp(34),Gravity.CENTER);
        button.addView(icon,imageParams);
        button.setBackground(surface(0x00ffffff,14));
        button.setContentDescription(index==-2?"设置":ui.appName(pkg,index));
        button.setFocusable(true);
        button.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,ui.dp(48));
        params.topMargin=ui.dp(4);
        dock.addView(button,params);
    }

    private ImageView icon(String pkg,int index,Drawable glyph){
        ImageView image=new ImageView(getContext());
        boolean placeholder=pkg.isEmpty()||glyph!=null||"#all".equals(pkg);
        image.setImageDrawable(glyph!=null?glyph:placeholder?
                new GlassUi.Symbol("plus",WHITE):ui.appIcon(pkg,index));
        if(placeholder){
            int color=index==HomeLayout.ALL||index<0?0x00ffffff:0xff3e567d;
            GradientDrawable background=new GradientDrawable();
            background.setColor(color);
            background.setCornerRadius(ui.dp(18));
            image.setBackground(background);
            int padding=ui.dp(glyph==null?8:2);
            image.setPadding(padding,padding,padding,padding);
        }
        image.setClipToOutline(placeholder);
        image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    int currentPage(){return pager.currentPage();}
    void showPage(int page){pager.showPage(page,false);}

    private View appTile(int index){
        String pkg=layout.get(index);
        LinearLayout tile=ui.column();
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(surface(0x00ffffff,22));
        ImageView image=icon(pkg,index,null);
        gridIcons.add(image);
        tile.addView(image,new LinearLayout.LayoutParams(ui.dp(64),ui.dp(64)));
        TextView name=label(ui.appName(pkg,index),17);
        LinearLayout.LayoutParams nameParams=new LinearLayout.LayoutParams(-1,-2);
        nameParams.topMargin=ui.dp(8);
        tile.addView(name,nameParams);
        tile.setContentDescription(ui.appName(pkg,index));
        tile.setFocusable(true);
        tile.setOnClickListener(v->open.accept(index));
        tile.setOnLongClickListener(v->v.startDragAndDrop(android.content.ClipData.newPlainText("application",Integer.toString(index)),new View.DragShadowBuilder(v),Integer.valueOf(index),0));
        tile.setOnDragListener((v,event)->{
            if(!(event.getLocalState() instanceof Integer))return false;
            switch(event.getAction()){
                case DragEvent.ACTION_DRAG_ENTERED:v.setAlpha(.6f);break;
                case DragEvent.ACTION_DRAG_EXITED:case DragEvent.ACTION_DRAG_ENDED:v.setAlpha(1);break;
                case DragEvent.ACTION_DROP:
                    int from=(Integer)event.getLocalState();
                    if(from!=index)move.accept(from,index);
                    break;
            }
            return true;
        });
        return tile;
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
        int height=MeasureSpec.getSize(heightSpec)-getPaddingTop()-getPaddingBottom();
        int count=width>=height?4:2;
        if(columns!=count){columns=count;gridIcons.clear();pager.setColumns(count);}
        int cellWidth=Math.max(1,width-ui.dp(122))/count;
        int cellHeight=Math.max(1,height-ui.dp(72))/(HomeLayout.PAGE_SIZE/count);
        int side=Math.max(ui.dp(40),Math.min(ui.dp(80),Math.min(cellWidth*3/5,cellHeight*3/5)));
        for(ImageView image:gridIcons){
            image.getLayoutParams().width=side;
            image.getLayoutParams().height=side;
        }
        super.onMeasure(widthSpec,heightSpec);
    }

    private Drawable surface(int color,int radius){
        GradientDrawable idle=new GradientDrawable();
        idle.setColor(color);
        idle.setCornerRadius(ui.dp(radius));
        GradientDrawable focused=new GradientDrawable();
        focused.setColor(0x33ffffff);
        focused.setCornerRadius(ui.dp(radius));
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},focused);
        states.addState(new int[]{},idle);
        GradientDrawable mask=new GradientDrawable();
        mask.setColor(WHITE);
        mask.setCornerRadius(ui.dp(radius));
        return new RippleDrawable(ColorStateList.valueOf(0x44ffffff),states,mask);
    }

    private static final class SettingsIcon extends Drawable {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas canvas){
            Rect bounds=getBounds();
            canvas.save();
            canvas.translate(bounds.left,bounds.top);
            canvas.scale(bounds.width()/48f,bounds.height()/48f);
            paint.setColor(WHITE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawCircle(24,24,13,paint);
            canvas.drawCircle(24,24,5,paint);
            for(int i=0;i<8;i++){
                canvas.drawLine(24,6,24,11,paint);
                canvas.rotate(45,24,24);
            }
            canvas.restore();
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
