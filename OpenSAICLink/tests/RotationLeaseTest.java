package org.opensaiclink.trial;

import java.util.ArrayList;
import java.util.List;

public final class RotationLeaseTest {
    static int checks;
    static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    static final class Display implements RotationLease.Factory {
        int angle,applications,restores;
        final List<Integer> changes=new ArrayList<>();
        boolean failRestore;
        void show(int next){if(angle!=next){angle=next;changes.add(next);}}
        public RotationLease.Policy create(String pkg,int direction){
            int previous=angle;
            return new RotationLease.Policy(){
                public void off(){applications++;show(direction);}
                public void enforce(){show(direction);}
                public void restore() throws Exception {
                    if(failRestore)throw new Exception("Rotation restoration unavailable");
                    restores++;show(previous);
                }
            };
        }
    }
    public static void main(String[] args) throws Exception {
        for(int direction:new int[]{ProjectionDirection.LEFT,ProjectionDirection.RIGHT}){
            Display display=new Display();RotationLease lease=new RotationLease(display,8000);
            check(lease.hold("our.app",direction,0),"First direction request acquires the display");
            for(int resume=1;resume<=50;resume++)lease.hold("our.app",direction,resume*100);
            check(display.applications==1 && display.restores==0 && display.changes.size()==1,
                    "Repeated page resumes must not alternate portrait and landscape: "+display.changes);
            check(display.angle==direction,"Shared direction remains selected");
            check(lease.heartbeat(6000),"Duplicate requests keep the lease alive");
            display.show(ProjectionDirection.opposite(direction));lease.hold("our.app",direction,6100);
            check(display.angle==direction && display.restores==0,"Duplicate hold corrects external changes without restoring portrait");
            lease.restore();
            check(display.angle==0 && display.restores==1,"A real release restores the original portrait once");
            lease.hold("our.app",direction,7000);lease.expire(15000);
            check(!lease.pending() && display.angle==0,"Timeout still restores the display");
            check(lease.hold("our.app",direction,16000),"Expired request can acquire again");
            check(lease.hold("map.app",direction,16100),"New target transfers ownership");
            check(lease.target().equals("map.app"),"Ownership follows the selected application");
            int writes=display.applications;lease.hold("map.app",direction,16200);
            check(display.applications==writes,"Resuming the selected app does not rebuild its direction policy");
            check(lease.hold("map.app",ProjectionDirection.opposite(direction),16300),"User can explicitly change direction");
            check(display.angle==ProjectionDirection.opposite(direction),"Changed direction is applied");
            display.failRestore=true;
            try{lease.hold("other.app",direction,16400);throw new AssertionError("Restore failure must block transfer");}
            catch(Exception expected){checks++;}
            check(lease.pending() && lease.target().equals("map.app"),"Failed restore keeps the original ownership for retry");
            display.failRestore=false;lease.restore();check(!lease.pending() && display.angle==0,"Retry restores the original display");
        }
        System.out.println("PASS "+checks+" rotation lease duplicate resume/no-portrait-loop/recovery checks");
    }
}
