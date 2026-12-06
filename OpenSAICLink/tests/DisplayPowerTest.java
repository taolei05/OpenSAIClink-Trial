package org.opensaiclink.trial;

public final class DisplayPowerTest {
    private static int checks;
    private static void check(boolean value) { checks++; if (!value) throw new AssertionError(); }
    private static final class Panel implements DisplayPowerLease.Panel {
        boolean dark, failOff, failRestore;
        public void off() throws Exception {
            dark=true;
            if(failOff) throw new Exception("Partial display failure");
        }
        public void restore() throws Exception {
            if(failRestore) throw new Exception("Restore unavailable");
            dark=false;
        }
    }
    public static void main(String[] args) throws Exception {
        Panel panel=new Panel(); DisplayPowerLease lease=new DisplayPowerLease(panel,8000);
        lease.start(100); check(panel.dark);
        check(lease.heartbeat(4000)); lease.expire(9000); check(panel.dark);
        lease.expire(12000); check(!panel.dark); check(!lease.heartbeat(12001));
        lease.start(13000); lease.restore(); check(!panel.dark);
        lease.start(14000); check(!lease.heartbeat(22000)); check(!panel.dark);
        panel.failOff=true;
        try { lease.start(23000); throw new AssertionError(); } catch(Exception expected) {}
        check(!panel.dark);
        panel.failOff=false; lease.start(24000); panel.failRestore=true;
        try { lease.restore(); throw new AssertionError(); } catch(Exception expected) {}
        check(lease.pending()); panel.failRestore=false; lease.expire(33000);
        check(!lease.pending()); check(!panel.dark);
        System.out.println("PASS "+checks+" display lease expiry/partial failure/restore checks");
    }
}
