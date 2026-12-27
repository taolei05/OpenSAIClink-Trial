package org.opensaiclink.trial;

public final class ForcedRotationTest {
    static int checks;
    static void check(boolean value){checks++;if(!value)throw new AssertionError();}
    static class Wm implements ForcedRotation.Commands {
        String fixed="default",rotation="lock 0",ignore="false";
        boolean fail;
        public String run(String... a) throws Exception {
            String op=a[0];
            if(op.equals("get-ignore-orientation-request"))return "ignoreOrientationRequest "+ignore+" for displayId=0";
            if(a.length==3)return op.equals("user-rotation")?rotation:fixed;
            if(op.equals("fixed-to-user-rotation"))fixed=a[3];
            if(op.equals("set-ignore-orientation-request"))ignore=a[3];
            if(op.equals("user-rotation")) {
                if(fail) {fail=false;throw new Exception("Command failed after earlier changes");}
                rotation=a[3].equals("free")?"free":a[3]+" "+a[4];
            }
            return "";
        }
    }
    public static void main(String[] args) throws Exception {
        Wm wm=new Wm();ForcedRotation mode=new ForcedRotation(wm);
        mode.off();check(wm.fixed.equals("enabled"));check(wm.ignore.equals("false"));check(wm.rotation.equals("lock 1"));
        mode.restore();check(wm.fixed.equals("default"));check(wm.ignore.equals("false"));check(wm.rotation.equals("lock 0"));
        wm.rotation="free";mode.off();mode.restore();check(wm.rotation.equals("free"));
        wm.ignore="true";mode.off();check(wm.ignore.equals("true"));mode.restore();check(wm.ignore.equals("true"));wm.ignore="false";
        wm.fail=true;
        DisplayPowerLease lease=new DisplayPowerLease(mode,8000);
        try{lease.start(0);throw new AssertionError();}catch(Exception expected){}
        check(wm.fixed.equals("default"));check(wm.ignore.equals("false"));check(!lease.pending());
        mode.off();wm.rotation="lock 3";mode.restore();check(wm.rotation.equals("lock 3"));
        for(int direction:new int[]{ProjectionDirection.LEFT,ProjectionDirection.RIGHT}){
            wm.rotation="free";wm.fixed="disabled";
            ForcedRotation selected=new ForcedRotation(wm,direction);selected.off();
            check(wm.rotation.equals("lock "+direction));check(wm.fixed.equals("enabled"));
            // Simulate an external direction reset while the vehicle has switched sources.
            wm.rotation="lock "+ProjectionDirection.opposite(direction);wm.fixed="disabled";
            selected.enforce();check(wm.rotation.equals("lock "+direction));check(wm.fixed.equals("enabled"));
            selected.restore();check(wm.rotation.equals("free"));check(wm.fixed.equals("disabled"));
        }
        try{new ForcedRotation(wm,0);throw new AssertionError();}catch(IllegalArgumentException expected){checks++;}
        wm.fixed="default";
        wm.rotation="unknown";
        try{mode.off();throw new AssertionError();}catch(Exception expected){}
        check(wm.ignore.equals("false"));check(wm.fixed.equals("default"));
        String dump="ChangeId(265464455; name=OVERRIDE_ANY_ORIENTATION; disabled; overridable)\n"
                +"ChangeId(265451093; name=OVERRIDE_UNDEFINED_ORIENTATION_TO_NOSENSOR; disabled; overridable)\n"
                +"ChangeId(265452344; name=OVERRIDE_UNDEFINED_ORIENTATION_TO_PORTRAIT; disabled; overridable)\n"
                +"ChangeId(265456536; name=OVERRIDE_ORIENTATION_ONLY_FOR_CAMERA; disabled; overridable)\n"
                +"ChangeId(174042936; name=FORCE_RESIZE_APP; disabled; overridable)\n"
                +"ChangeId(181146395; name=FORCE_NON_RESIZE_APP; rawOverrides={test.app=true}; overridable)\n"
                +"ChangeId(266124927; name=OTHER; rawOverrides={other.app=true, test.app=false}; overridable)";
        check(AppOrientation.original(dump,265464455L,"test.app")==null);
        check(Boolean.FALSE.equals(AppOrientation.original(dump,266124927L,"test.app")));
        check(Boolean.TRUE.equals(AppOrientation.original(dump,266124927L,"other.app")));
        try{AppOrientation.original("unknown",265464455L,"test.app");throw new AssertionError();}catch(IllegalStateException expected){checks++;}
        try{AppOrientation.original("ChangeId(265464455; rawOverrides={test.app=versioned})",265464455L,"test.app");throw new AssertionError();}catch(IllegalStateException expected){checks++;}
        java.util.Map<Long,Boolean> overrides=new java.util.HashMap<>();overrides.put(266124927L,false);overrides.put(181146395L,true);
        AppOrientation.Compat compat=new AppOrientation.Compat(){
            public String dump(){return dump;}
            public void put(long id,String pkg,Boolean enabled){if(enabled==null)overrides.remove(id);else overrides.put(id,enabled);}
        };
        wm.rotation="free";
        DisplayPowerLease appLease=new DisplayPowerLease(new AppOrientation("test.app",new ForcedRotation(wm),compat),8000);
        appLease.start(100);check(overrides.get(265464455L));check(overrides.get(266124927L));
        check(!overrides.get(265451093L));check(!overrides.get(265452344L));check(!overrides.get(265456536L));
        check(overrides.get(174042936L));check(!overrides.get(181146395L));
        appLease.restore();check(!overrides.containsKey(265464455L));check(Boolean.FALSE.equals(overrides.get(266124927L)));check(wm.rotation.equals("free"));
        check(!overrides.containsKey(174042936L));check(Boolean.TRUE.equals(overrides.get(181146395L)));
        wm.fail=true;
        try{appLease.start(200);throw new AssertionError();}catch(Exception expected){checks++;}
        check(!overrides.containsKey(265464455L));check(Boolean.FALSE.equals(overrides.get(266124927L)));check(!appLease.pending());
        check(!overrides.containsKey(265451093L));check(!overrides.containsKey(265452344L));check(!overrides.containsKey(265456536L));
        for(int direction:new int[]{ProjectionDirection.LEFT,ProjectionDirection.RIGHT}){
            wm.rotation="free";
            boolean[] applying={true};
            AppOrientation.Compat ordered=new AppOrientation.Compat(){
                public String dump(){return dump;}
                public void put(long id,String pkg,Boolean enabled){
                    if(applying[0])check(wm.rotation.equals("lock "+direction) && wm.fixed.equals("enabled"));
                    if(enabled==null)overrides.remove(id);else overrides.put(id,enabled);
                }
            };
            appLease=new DisplayPowerLease(new AppOrientation("test.app",new ForcedRotation(wm,direction),ordered),8000);
            appLease.start(250);check(wm.rotation.equals("lock "+direction));
            check(!overrides.get(265451093L));check(overrides.get(266124927L));
            check(overrides.get(174042936L));check(!overrides.get(181146395L));
            applying[0]=false;appLease.restore();check(wm.rotation.equals("free"));check(overrides.size()==2);
        }
        boolean[] failRestore={true};
        AppOrientation.Compat flaky=new AppOrientation.Compat(){
            public String dump(){return dump;}
            public void put(long id,String pkg,Boolean enabled)throws Exception{
                if(enabled==null && failRestore[0]){failRestore[0]=false;throw new Exception("Temporary restore error");}
                if(enabled==null)overrides.remove(id);else overrides.put(id,enabled);
                if(id==265451093L && Boolean.FALSE.equals(enabled))throw new Exception("Partially applied compatibility change");
            }
        };
        appLease=new DisplayPowerLease(new AppOrientation("test.app",new ForcedRotation(wm),flaky),8000);
        try{appLease.start(300);throw new AssertionError();}catch(Exception expected){checks++;}
        check(appLease.pending());check(Boolean.FALSE.equals(overrides.get(266124927L)));
        appLease.expire(8300);check(!appLease.pending());check(!overrides.containsKey(265464455L));
        check(!overrides.containsKey(265451093L));check(overrides.size()==2);
        System.out.println("PASS "+checks+" forced rotation restoration/partial failure/manual choice checks");
    }
}
