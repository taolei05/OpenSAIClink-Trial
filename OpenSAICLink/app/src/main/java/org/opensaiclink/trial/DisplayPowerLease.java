package org.opensaiclink.trial;

/** Bounds the lifetime of a physical display override independently of the app. */
final class DisplayPowerLease {
    interface Panel { void off() throws Exception; void restore() throws Exception; }
    private final Panel panel;
    private final long timeout;
    private boolean pending;
    private long deadline;
    DisplayPowerLease(Panel panel,long timeout) { this.panel=panel; this.timeout=timeout; }
    synchronized void start(long now) throws Exception {
        if(pending) { if(!heartbeat(now)) throw new IllegalStateException("Expired display lease"); return; }
        pending=true; deadline=now+timeout;
        try { panel.off(); }
        catch(Exception e) { try { restore(); } catch(Exception restore) { e.addSuppressed(restore); } throw e; }
    }
    synchronized boolean heartbeat(long now) throws Exception {
        expire(now);
        if(!pending) return false;
        deadline=now+timeout; return true;
    }
    synchronized void expire(long now) throws Exception { if(pending && now>=deadline) restore(); }
    synchronized void restore() throws Exception { if(pending) { panel.restore(); pending=false; } }
    synchronized boolean pending() { return pending; }
}
