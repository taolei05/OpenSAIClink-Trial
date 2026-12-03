package org.opensaiclink.trial;

/** Image bounds and center-crop geometry, shared by import and drawing. */
final class WallpaperGeometry {
    static int[] bounded(int width,int height){
        if(width<=0||height<=0)throw new IllegalArgumentException("Invalid image size");
        double ratio=Math.min(1d,2560d/Math.max(width,height));
        return new int[]{Math.max(1,(int)Math.round(width*ratio)),Math.max(1,(int)Math.round(height*ratio))};
    }
    static float[] crop(int width,int height,int viewportWidth,int viewportHeight){
        if(width<=0||height<=0||viewportWidth<=0||viewportHeight<=0)throw new IllegalArgumentException("Invalid viewport");
        float scale=Math.max((float)viewportWidth/width,(float)viewportHeight/height);
        return new float[]{scale,(viewportWidth-width*scale)/2,(viewportHeight-height*scale)/2};
    }
}
