package org.opensaiclink.trial;

public final class ProjectionDirectionTest {
    private static int checks;
    private static void check(boolean value){checks++;if(!value)throw new AssertionError("Direction check "+checks);}
    public static void main(String[] args){
        check(ProjectionDirection.normalize(0)==ProjectionDirection.LEFT);
        check(ProjectionDirection.normalize(-1)==ProjectionDirection.LEFT);
        check(ProjectionDirection.normalize(99)==ProjectionDirection.LEFT);
        for(int direction:new int[]{ProjectionDirection.LEFT,ProjectionDirection.RIGHT}){
            int expected=direction==ProjectionDirection.LEFT?0:8;
            check(ProjectionDirection.landscapeOrientation(direction)==expected);
            check(ProjectionDirection.opposite(ProjectionDirection.opposite(direction))==direction);
            // A locked connection/settings page keeps the same direction after capture ends.
            for(boolean capturing:new boolean[]{false,true})for(boolean automatic:new boolean[]{false,true})
                for(int manual:new int[]{-1,0,1,8})for(int fallback:new int[]{-1,0,1,8})
                    check(ProjectionDirection.activityOrientation(capturing,automatic,true,direction,manual,fallback)==expected);
            check(ProjectionDirection.activityOrientation(false,true,false,direction,-1,-1)==-1);
            check(ProjectionDirection.activityOrientation(true,true,false,direction,-1,-1)==expected);
            check(ProjectionDirection.activityOrientation(true,true,false,direction,1,0)==1);
            check(ProjectionDirection.activityOrientation(false,false,false,direction,-1,0)==expected);
            check(ProjectionDirection.activityOrientation(true,false,false,direction,-1,-1)==-1);
        }
        System.out.println("PASS "+checks+" projection direction lock/disconnect/shared left-right checks");
    }
}
