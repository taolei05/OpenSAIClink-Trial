package org.opensaiclink.trial;

import java.util.ArrayList;
import java.util.Arrays;

public final class WindowRotationTest {
    static int checks;
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("Window command check "+checks);}
    static final class Runner implements WindowRotationCommands.Runner {
        final boolean legacy;
        String fixed="default",mode="free";int direction;
        ArrayList<String> calls=new ArrayList<>();
        Runner(boolean legacy){this.legacy=legacy;}
        public String run(String... command){
            calls.add(String.join(" ",command));
            String op=command[1];
            if(op.equals("help"))return legacy?"set-user-rotation [free|lock]":"user-rotation [free|lock]";
            if(command[0].equals("/system/bin/settings"))return Integer.toString(direction);
            if(command[0].equals("/system/bin/dumpsys"))return "  Display: mDisplayId=0\n mUserRotationMode=USER_ROTATION_"+(mode.equals("free")?"FREE":"LOCKED")+" mUserRotation=ROTATION_"+(direction*90)+"\n  Display: mDisplayId=1\n mUserRotationMode=USER_ROTATION_LOCKED mUserRotation=ROTATION_270";
            if(op.equals("fixed-to-user-rotation") || op.equals("set-fix-to-user-rotation")){
                if(command.length==4)return fixed;
                fixed=command[4];return "";
            }
            if(op.equals("user-rotation")){
                if(command.length==4)return mode.equals("free")?"free":"lock "+direction;
                mode=command[4];if(mode.equals("lock"))direction=Integer.parseInt(command[5]);return "";
            }
            if(op.equals("set-user-rotation")){
                mode=command[2];if(mode.equals("lock"))direction=Integer.parseInt(command[5]);return "";
            }
            throw new AssertionError(Arrays.toString(command));
        }
    }
    public static void main(String[] args) throws Exception {
        for(boolean legacy:new boolean[]{false,true})for(int direction:new int[]{1,3}){
            Runner runner=new Runner(legacy);
            WindowRotationCommands commands=new WindowRotationCommands(runner,()->runner.fixed);
            ForcedRotation policy=new ForcedRotation(commands,direction);
            policy.off();check(runner.direction==direction);check(runner.mode.equals("lock"));check(runner.fixed.equals("enabled"));
            runner.direction=direction==1?3:1;runner.fixed="disabled";
            policy.enforce();check(runner.direction==direction);check(runner.fixed.equals("enabled"));
            policy.restore();check(runner.mode.equals("free"));check(runner.direction==0);check(runner.fixed.equals("default"));
            check(runner.calls.stream().filter(x->x.endsWith(" help")).count()==1);
            if(legacy)check(runner.calls.stream().anyMatch(x->x.equals("/system/bin/wm set-user-rotation lock -d 0 "+direction)));
        }
        check(WindowRotationCommands.userRotation("  Display: mDisplayId=7\n mUserRotationMode=USER_ROTATION_FREE mUserRotation=ROTATION_90\n  Display: mDisplayId=0\n mUserRotationMode=USER_ROTATION_LOCKED mUserRotation=ROTATION_270").equals("lock 3"));
        for(String invalid:new String[]{"", "Display: mDisplayId=1\n mUserRotationMode=USER_ROTATION_FREE mUserRotation=ROTATION_0", "Display: mDisplayId=0\n mUserRotationMode=UNKNOWN mUserRotation=ROTATION_0"}){
            try{WindowRotationCommands.userRotation(invalid);throw new AssertionError();}catch(IllegalStateException expected){checks++;}
        }
        Runner runner=new Runner(true);
        ForcedRotation failing=new ForcedRotation(new WindowRotationCommands(runner,()->{throw new Exception("Original policy unreadable");}),1);
        try{failing.off();throw new AssertionError();}catch(Exception expected){checks++;}
        check(runner.fixed.equals("default") && runner.direction==0 && runner.mode.equals("free"));
        System.out.println("PASS "+checks+" legacy/modern window commands and exact rotation recovery checks");
    }
}
