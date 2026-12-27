package org.opensaiclink.trial;

public final class TouchRelayHealthTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        TouchRelayHealth<Object> relay=new TouchRelayHealth<>();
        Object first=new Object(),second=new Object();
        check(relay.current()==null,"No ready service before Android binds it");
        relay.connect(first);long lost=relay.begin(first,100);
        check(relay.busy(first),"Gesture waits for the system callback");
        check(!relay.expire(first,1099),"Do not expire a callback early");
        check(relay.expire(first,1100),"Missing callback has a bounded wait");
        check(!relay.busy(first),"Next touch is no longer blocked after a missing callback");
        long next=relay.begin(first,1200);
        check(!relay.complete(first,lost),"Late callback must not complete a newer gesture");
        check(relay.busy(first),"New gesture remains in progress after a stale callback");
        check(relay.complete(first,next),"New gesture completes normally");
        check(!relay.expire(first,9999),"Completed gesture cannot time out later");
        long interrupted=relay.begin(first,10000);relay.reset(first);
        check(!relay.complete(first,interrupted),"Interrupt/rejection clears the callback generation");
        check(!relay.busy(first),"Interrupted gesture cannot wedge the input queue");
        long old=relay.begin(first,11000);relay.connect(second);
        check(relay.current()==second,"Newest service owns the touch relay");
        check(!relay.disconnect(first),"Old onDestroy/onUnbind cannot disconnect a new service");
        check(relay.current()==second,"New service stays reachable after old cleanup");
        long fresh=relay.begin(second,11010);relay.reset(first);
        check(!relay.complete(first,old),"Old service callback cannot mutate the new connection");
        check(!relay.expire(first,99999),"Old service timeout cannot expire the new connection");
        check(relay.busy(second),"Old service reset cannot clear the new dispatch");
        check(relay.complete(second,fresh),"New service dispatch still completes");
        check(relay.disconnect(second),"Current service unbind is reported immediately");
        check(relay.current()==null && !relay.busy(second),"No stale ready owner remains after unbind");
        check(!relay.disconnect(second),"Duplicate destroy after unbind is harmless");
        for(int i=0;i<50;i++){
            Object service=new Object();relay.connect(service);
            long token=relay.begin(service,i*2000L);
            check(relay.expire(service,i*2000L+1000),"Repeated missing result releases the queue");
            check(!relay.complete(service,token),"Expired result cannot execute queued input");
            long down=relay.begin(service,i*2000L+1001);
            check(relay.complete(service,down),"Fresh DOWN works after timeout");
            check(relay.disconnect(service),"Reconnect cycle releases ownership");
        }
        System.out.println("PASS "+checks+" touch relay missing-callback/unbind/reconnect/stale-owner checks");
    }
}
