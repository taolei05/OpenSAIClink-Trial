package org.opensaiclink.trial;

/** A display direction belongs to one target until changed, released or expired. */
final class RotationLease {
    interface Policy extends DisplayPowerLease.Panel {void enforce() throws Exception;}
    interface Factory {Policy create(String packageName,int direction) throws Exception;}
    private final Factory factory;
    private final long timeout;
    private DisplayPowerLease lease;
    private Policy policy;
    private String packageName;
    private int direction;
    RotationLease(Factory factory,long timeout){this.factory=factory;this.timeout=timeout;}
    boolean hold(String target,int requested,long now) throws Exception {
        if(target==null || target.isEmpty())throw new IllegalArgumentException("Missing rotation target");
        if(requested!=ProjectionDirection.LEFT && requested!=ProjectionDirection.RIGHT)throw new IllegalArgumentException("Invalid landscape direction");
        if(pending() && target.equals(packageName) && requested==direction && heartbeat(now))return false;
        restore();
        policy=factory.create(target,requested);
        lease=new DisplayPowerLease(policy,timeout);
        packageName=target;direction=requested;
        lease.start(now);
        return true;
    }
    boolean heartbeat(long now) throws Exception {
        boolean alive=lease!=null && lease.heartbeat(now);
        if(alive)policy.enforce();
        return alive;
    }
    void expire(long now) throws Exception {if(lease!=null)lease.expire(now);}
    void restore() throws Exception {if(lease!=null)lease.restore();}
    boolean pending(){return lease!=null && lease.pending();}
    String target(){return packageName;}
}
