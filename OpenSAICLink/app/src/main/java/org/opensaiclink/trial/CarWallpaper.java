package org.opensaiclink.trial;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;

/** Private, bounded image copy; no permanent access to the user's photo library. */
final class CarWallpaper {
    private static Bitmap cached;
    private static AtomicFile file(Context context){
        return new AtomicFile(new File(context.getFilesDir(),"car-wallpaper.jpg"));
    }
    static boolean hasCustom(Context context){return file(context).getBaseFile().exists();}

    static synchronized void save(Context context,Uri uri)throws IOException{
        Bitmap bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(),uri),(decoder,info,source)->{
            int[] size=WallpaperGeometry.bounded(info.getSize().getWidth(),info.getSize().getHeight());
            decoder.setTargetSize(size[0],size[1]);
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
        });
        AtomicFile destination=file(context);
        FileOutputStream stream=null;
        try{
            stream=destination.startWrite();
            if(!bitmap.compress(Bitmap.CompressFormat.JPEG,90,stream))throw new IOException("Image could not be saved");
            destination.finishWrite(stream);
            stream=null;
            cached=bitmap;
            bitmap=null;
        }finally{
            if(stream!=null)destination.failWrite(stream);
            if(bitmap!=null)bitmap.recycle();
        }
    }
    static synchronized void clear(Context context)throws IOException{
        file(context).delete();
        if(hasCustom(context))throw new IOException("Wallpaper could not be removed");
        cached=null;
    }
    static synchronized Drawable background(Context context){
        if(hasCustom(context)&&cached==null){
            try(InputStream stream=file(context).openRead()){
                cached=BitmapFactory.decodeStream(stream);
            }catch(IOException ignored){cached=null;}
        }
        return cached==null?context.getDrawable(R.drawable.car_home_wallpaper):new Cropped(cached);
    }
    private static final class Cropped extends Drawable {
        private final Bitmap bitmap;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final Matrix matrix=new Matrix();
        Cropped(Bitmap bitmap){this.bitmap=bitmap;}
        @Override protected void onBoundsChange(Rect bounds){
            if(bounds.isEmpty())return;
            float[] crop=WallpaperGeometry.crop(bitmap.getWidth(),bitmap.getHeight(),bounds.width(),bounds.height());
            matrix.setScale(crop[0],crop[0]);
            matrix.postTranslate(bounds.left+crop[1],bounds.top+crop[2]);
        }
        @Override public void draw(Canvas canvas){
            canvas.drawBitmap(bitmap,matrix,paint);
            canvas.drawColor(0x44000000);
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
