package org.opensaiclink.trial;

/** Direction shared by local pages, system rotation and the Shizuku display policy. */
final class ProjectionDirection {
    static final int LEFT=1, RIGHT=3;
    static int normalize(int direction){return direction==RIGHT?RIGHT:LEFT;}
    static int opposite(int direction){return normalize(direction)==LEFT?RIGHT:LEFT;}
    // Values from ActivityInfo; keeping this policy independent of Android permits host regression.
    static int landscapeOrientation(int direction){return normalize(direction)==RIGHT?8:0;}
    static int activityOrientation(boolean capturing,boolean automatic,boolean locked,int direction,int manual,int fallback){
        if(locked)return landscapeOrientation(direction);
        if(capturing && manual!=-1)return manual;
        if(capturing && automatic)return landscapeOrientation(direction);
        if(fallback==0 || fallback==8)return landscapeOrientation(direction);
        return fallback;
    }
    private ProjectionDirection(){}
}
