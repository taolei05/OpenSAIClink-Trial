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
        wm.rotation="unknown";
        try{mode.off();throw new AssertionError();}catch(Exception expected){}
        check(wm.ignore.equals("false"));check(wm.fixed.equals("default"));
        String dump="ChangeId(265464455; name=OVERRIDE_ANY_ORIENTATION; disabled; overridable)\n"
                +"ChangeId(266124927; name=OTHER; rawOverrides={other.app=true, test.app=false}; overridable)";
        check(AppOrientation.original(dump,265464455L,"test.app")==null);
        check(Boolean.FALSE.equals(AppOrientation.original(dump,266124927L,"test.app")));
        check(Boolean.TRUE.equals(AppOrientation.original(dump,266124927L,"other.app")));
        try{AppOrientation.original("unknown",265464455L,"test.app");throw new AssertionError();}catch(IllegalStateException expected){checks++;}
        try{AppOrientation.original("ChangeId(265464455; rawOverrides={test.app=versioned})",265464455L,"test.app");throw new AssertionError();}catch(IllegalStateException expected){checks++;}
        java.util.Map<Long,Boolean> overrides=new java.util.HashMap<>();overrides.put(266124927L,false);
        AppOrientation.Compat compat=new AppOrientation.Compat(){
            public String dump(){return dump;}
            public void put(long id,String pkg,Boolean enabled){if(enabled==null)overrides.remove(id);else overrides.put(id,enabled);}
        };
        wm.rotation="free";
        DisplayPowerLease appLease=new DisplayPowerLease(new AppOrientation("test.app",new ForcedRotation(wm),compat),8000);
        appLease.start(100);check(overrides.get(265464455L));check(overrides.get(266124927L));
        appLease.restore();check(!overrides.containsKey(265464455L));check(Boolean.FALSE.equals(overrides.get(266124927L)));check(wm.rotation.equals("free"));
        wm.fail=true;
        try{appLease.start(200);throw new AssertionError();}catch(Exception expected){checks++;}
        check(!overrides.containsKey(265464455L));check(Boolean.FALSE.equals(overrides.get(266124927L)));check(!appLease.pending());
        boolean[] failRestore={true};
        AppOrientation.Compat flaky=new AppOrientation.Compat(){
            public String dump(){return dump;}
            public void put(long id,String pkg,Boolean enabled)throws Exception{
                if(enabled==null && failRestore[0]){failRestore[0]=false;throw new Exception("Temporary restore error");}
                if(enabled==null)overrides.remove(id);else overrides.put(id,enabled);
                if(id==266124927L && Boolean.TRUE.equals(enabled))throw new Exception("Partially applied compatibility change");
            }
        };
        appLease=new DisplayPowerLease(new AppOrientation("test.app",new ForcedRotation(wm),flaky),8000);
        try{appLease.start(300);throw new AssertionError();}catch(Exception expected){checks++;}
        check(appLease.pending());check(Boolean.FALSE.equals(overrides.get(266124927L)));
        appLease.expire(8300);check(!appLease.pending());check(!overrides.containsKey(265464455L));
        System.out.println("PASS "+checks+" forced rotation restoration/partial failure/manual choice checks");
    }
}
