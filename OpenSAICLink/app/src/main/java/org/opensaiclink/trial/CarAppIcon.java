package org.opensaiclink.trial;

import android.graphics.*;
import android.graphics.drawable.*;

/** A shared rounded-square mask without an extra icon background or outline. */
final class CarAppIcon extends Drawable {
    private final Drawable source;
    private final Path mask=new Path();
    private float radius;
    CarAppIcon(Drawable source){this.source=source.mutate();}
    @Override protected void onBoundsChange(Rect bounds){
        radius=Math.min(bounds.width(),bounds.height())*.24f;
        mask.reset();
        mask.addRoundRect(new RectF(bounds),radius,radius,Path.Direction.CW);
        if(source instanceof AdaptiveIconDrawable){
            AdaptiveIconDrawable adaptive=(AdaptiveIconDrawable)source;
            float inset=AdaptiveIconDrawable.getExtraInsetFraction();
            Rect layers=new Rect(Math.round(bounds.left-bounds.width()*inset),Math.round(bounds.top-bounds.height()*inset),
                    Math.round(bounds.right+bounds.width()*inset),Math.round(bounds.bottom+bounds.height()*inset));
            if(adaptive.getBackground()!=null)adaptive.getBackground().setBounds(layers);
            if(adaptive.getForeground()!=null)adaptive.getForeground().setBounds(layers);
        }else{
            int bleed=Math.max(1,Math.round(Math.min(bounds.width(),bounds.height())*.006f));
            source.setBounds(bounds.left-bleed,bounds.top-bleed,bounds.right+bleed,bounds.bottom+bleed);
        }
    }
    @Override public void draw(Canvas canvas){
        int saved=canvas.save();
        canvas.clipPath(mask);
        if(source instanceof AdaptiveIconDrawable){
            AdaptiveIconDrawable adaptive=(AdaptiveIconDrawable)source;
            if(adaptive.getBackground()!=null)adaptive.getBackground().draw(canvas);
            if(adaptive.getForeground()!=null)adaptive.getForeground().draw(canvas);
        }else source.draw(canvas);
        canvas.restoreToCount(saved);
    }
    @Override public int getIntrinsicWidth(){return Math.max(1,source.getIntrinsicWidth());}
    @Override public int getIntrinsicHeight(){return Math.max(1,source.getIntrinsicHeight());}
    @Override public void getOutline(Outline outline){outline.setRoundRect(getBounds(),radius);}
    @Override public void setAlpha(int alpha){
        source.setAlpha(alpha);
        if(source instanceof AdaptiveIconDrawable){
            AdaptiveIconDrawable adaptive=(AdaptiveIconDrawable)source;
            if(adaptive.getBackground()!=null)adaptive.getBackground().setAlpha(alpha);
            if(adaptive.getForeground()!=null)adaptive.getForeground().setAlpha(alpha);
        }
        invalidateSelf();
    }
    @Override public void setColorFilter(ColorFilter filter){source.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
