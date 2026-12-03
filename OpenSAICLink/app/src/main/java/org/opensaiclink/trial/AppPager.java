package org.opensaiclink.trial;

import android.content.Context;
import android.os.Bundle;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Native scrolling, with eight application entries per snapped page. */
final class AppPager extends HorizontalScrollView {
    private final LinearLayout strip;
    private final List<LinearLayout> pages=new ArrayList<>();
    private final int[] cells;
    private final IntFunction<View> factory;
    private final boolean compact;
    private int columns,page;
    private boolean flung;
    private IntConsumer listener;
    private IntConsumer emptyDrop;
    private int dragDirection;
    private final Runnable turnPage=new Runnable(){
        @Override public void run(){
            if(dragDirection==0)return;
            showPage(page+dragDirection,true);
            postDelayed(this,800);
        }
    };

    AppPager(Context context,int[] cells,int columns,boolean compact,IntFunction<View> factory){
        super(context);
        this.cells=cells.clone();
        this.factory=factory;
        this.compact=compact;
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setFillViewport(true);
        strip=new LinearLayout(context);
        addView(strip,new FrameLayout.LayoutParams(-2,-1));
        setColumns(columns);
    }
    int pageCount(){return pages.size();}
    int currentPage(){return page;}
    void observe(IntConsumer listener){this.listener=listener;listener.accept(page);}
    void onEmptyDrop(IntConsumer handler){emptyDrop=handler;}
    void setColumns(int count){
        if(columns==count)return;
        columns=count;
        strip.removeAllViews();
        pages.clear();
        int total=Math.max(1,(cells.length+HomeLayout.PAGE_SIZE-1)/HomeLayout.PAGE_SIZE);
        int margin=Math.round(4*getResources().getDisplayMetrics().density);
        for(int p=0;p<total;p++){
            LinearLayout sheet=new LinearLayout(getContext());
            sheet.setOrientation(LinearLayout.VERTICAL);
            pages.add(sheet);
            strip.addView(sheet,new LinearLayout.LayoutParams(Math.max(1,getWidth()),-1));
            int rows=compact&&total==1?Math.max(1,(cells.length+count-1)/count):(HomeLayout.PAGE_SIZE+count-1)/count;
            for(int row=0;row<rows;row++){
                LinearLayout line=new LinearLayout(getContext());
                sheet.addView(line,new LinearLayout.LayoutParams(-1,0,1));
                for(int col=0;col<count;col++){
                    int slot=row*count+col,index=p*HomeLayout.PAGE_SIZE+slot;
                    View view=slot<HomeLayout.PAGE_SIZE&&index<cells.length?factory.apply(cells[index]):new View(getContext());
                    if(slot>=HomeLayout.PAGE_SIZE||index>=cells.length)view.setOnDragListener((v,event)->{
                        if(emptyDrop==null||!(event.getLocalState() instanceof Integer))return false;
                        if(event.getAction()==DragEvent.ACTION_DROP)emptyDrop.accept((Integer)event.getLocalState());
                        return true;
                    });
                    LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-1,1);
                    params.setMargins(margin,margin,margin,margin);
                    line.addView(view,params);
                }
            }
        }
        requestLayout();
    }
    void showPage(int target,boolean smooth){
        page=Math.max(0,Math.min(pages.size()-1,target));
        if(listener!=null)listener.accept(page);
        if(getWidth()>0){
            if(smooth)smoothScrollTo(page*getWidth(),0);else scrollTo(page*getWidth(),0);
        }
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec);
        for(LinearLayout sheet:pages)sheet.getLayoutParams().width=Math.max(1,width);
        super.onMeasure(widthSpec,heightSpec);
    }
    @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight){
        super.onSizeChanged(width,height,oldWidth,oldHeight);
        int selected=page;
        post(()->showPage(selected,false));
    }
    @Override protected void onScrollChanged(int x,int y,int oldX,int oldY){
        super.onScrollChanged(x,y,oldX,oldY);
        if(getWidth()>0){
            int current=Math.max(0,Math.min(pages.size()-1,Math.round((float)x/getWidth())));
            if(page!=current){page=current;if(listener!=null)listener.accept(page);}
        }
    }
    @Override public void fling(int velocity){
        flung=true;
        if(getWidth()==0)return;
        float position=(float)getScrollX()/getWidth();
        showPage(velocity>0?(int)Math.floor(position)+1:(int)Math.ceil(position)-1,true);
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN)flung=false;
        boolean handled=super.onTouchEvent(event);
        if((event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)&&!flung&&getWidth()>0)
            showPage(Math.round((float)getScrollX()/getWidth()),true);
        return handled;
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN)flung=false;
        return super.onInterceptTouchEvent(event);
    }
    @Override public boolean performAccessibilityAction(int action,Bundle arguments){
        if(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD&&page<pages.size()-1){showPage(page+1,true);return true;}
        if(action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD&&page>0){showPage(page-1,true);return true;}
        return super.performAccessibilityAction(action,arguments);
    }
    @Override public boolean dispatchDragEvent(DragEvent event){
        if(event.getAction()==DragEvent.ACTION_DRAG_LOCATION&&event.getLocalState() instanceof Integer){
            int edge=Math.round(36*getResources().getDisplayMetrics().density);
            int direction=event.getX()<edge?-1:event.getX()>getWidth()-edge?1:0;
            if(direction!=dragDirection){
                dragDirection=direction;
                removeCallbacks(turnPage);
                if(direction!=0)postDelayed(turnPage,600);
            }
        }else if(event.getAction()==DragEvent.ACTION_DROP||event.getAction()==DragEvent.ACTION_DRAG_ENDED){
            dragDirection=0;
            removeCallbacks(turnPage);
        }
        return super.dispatchDragEvent(event);
    }
    @Override protected void onDetachedFromWindow(){
        dragDirection=0;
        removeCallbacks(turnPage);
        super.onDetachedFromWindow();
    }
}
