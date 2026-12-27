package org.opensaiclink.trial;

import java.util.ArrayList;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adapts the old Android 10/11 wm commands without guessing the original rotation policy. */
final class WindowRotationCommands implements ForcedRotation.Commands {
    interface Runner {String run(String... command) throws Exception;}
    interface FixedPolicy {String read() throws Exception;}
    private final Runner runner;
    private final FixedPolicy fixed;
    private Boolean legacy;
    WindowRotationCommands(Runner runner,FixedPolicy fixed){this.runner=runner;this.fixed=fixed;}
    public String run(String... args) throws Exception {
        if(legacy==null)legacy=runner.run("/system/bin/wm","help").contains("set-user-rotation");
        if(!legacy){
            ArrayList<String> command=new ArrayList<>();command.add("/system/bin/wm");Collections.addAll(command,args);
            String value=runner.run(command.toArray(new String[0]));
            if(args.length==3 && args[0].equals("user-rotation") && value.equals("free")){
                String saved=runner.run("/system/bin/settings","get","system","user_rotation").trim();
                if(!saved.matches("[0-3]"))throw new IllegalStateException("Unknown saved user rotation");
                return "free "+saved;
            }
            return value;
        }
        if(args.length==3){
            if(args[0].equals("fixed-to-user-rotation"))return fixed.read();
            if(args[0].equals("user-rotation"))return userRotation(runner.run("/system/bin/dumpsys","window","displays"));
        }
        if(args[0].equals("fixed-to-user-rotation") && args.length==4)
            return runner.run("/system/bin/wm","set-fix-to-user-rotation","-d","0",args[3]);
        if(args[0].equals("user-rotation") && args.length>=4){
            if(args[3].equals("free"))return runner.run("/system/bin/wm","set-user-rotation","free","-d","0");
            if(args.length==5 && args[3].equals("lock"))return runner.run("/system/bin/wm","set-user-rotation","lock","-d","0",args[4]);
        }
        throw new IllegalArgumentException("Unsupported rotation command");
    }
    static String userRotation(String dump){
        Matcher display=Pattern.compile("(?ms)^\\s*Display: mDisplayId=0\\b.*?(?=^\\s*Display: mDisplayId=|\\z)").matcher(dump);
        if(!display.find())throw new IllegalStateException("Default display rotation missing");
        Matcher rotation=Pattern.compile("mUserRotationMode=USER_ROTATION_(FREE|LOCKED)\\s+mUserRotation=ROTATION_(0|90|180|270)\\b").matcher(display.group());
        if(!rotation.find())throw new IllegalStateException("Unknown display rotation policy");
        int index=Integer.parseInt(rotation.group(2))/90;
        return (rotation.group(1).equals("FREE")?"free ":"lock ")+index;
    }
}
