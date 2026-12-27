package org.opensaiclink.trial;

/** Snapshot and restore only the window-manager policies changed by forced landscape. */
final class ForcedRotation implements DisplayPowerLease.Panel {
    interface Commands { String run(String... args) throws Exception; }
    private final Commands commands;
    private final int direction;
    private String oldFixed,oldRotation;
    ForcedRotation(Commands commands){this(commands,ProjectionDirection.LEFT);}
    ForcedRotation(Commands commands,int direction){
        if(direction!=ProjectionDirection.LEFT && direction!=ProjectionDirection.RIGHT)throw new IllegalArgumentException("Invalid landscape direction");
        this.commands=commands;this.direction=direction;
    }
    private String query(String operation) throws Exception {return commands.run(operation,"-d","0").trim();}
    public void off() throws Exception {
        String fixed=query("fixed-to-user-rotation"),rotation=query("user-rotation");
        if(!fixed.matches("default|enabled|disabled|enabled_if_no_auto_rotation")
                || !rotation.matches("free(?: [0-3])?|lock [0-3]"))throw new IllegalStateException("Unrecognized orientation policy");
        oldFixed=fixed;oldRotation=rotation;
        commands.run("fixed-to-user-rotation","-d","0","enabled");
        commands.run("user-rotation","-d","0","lock",Integer.toString(direction));
    }
    void enforce() throws Exception {
        if(oldRotation==null)return;
        if(!query("fixed-to-user-rotation").equals("enabled"))commands.run("fixed-to-user-rotation","-d","0","enabled");
        if(!query("user-rotation").equals("lock "+direction))commands.run("user-rotation","-d","0","lock",Integer.toString(direction));
    }
    public void restore() throws Exception {
        if(oldRotation==null)return;
        if(query("user-rotation").equals("lock "+direction)) {
            if(oldRotation.startsWith("free")){
                if(oldRotation.length()>4)commands.run("user-rotation","-d","0","lock",oldRotation.split(" ")[1]);
                commands.run("user-rotation","-d","0","free");
            }
            else commands.run("user-rotation","-d","0","lock",oldRotation.split(" ")[1]);
        }
        if(query("fixed-to-user-rotation").equals("enabled"))commands.run("fixed-to-user-rotation","-d","0",oldFixed);
        oldFixed=null;oldRotation=null;
    }
}
