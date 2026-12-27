package org.opensaiclink.trial;

/** Current service ownership and a bounded wait for Android's gesture result. */
final class TouchRelayHealth<T> {
    static final long RESULT_TIMEOUT_MS=1000;
    private volatile T owner;
    private long sequence,deadline;
    private boolean busy;
    T current(){return owner;}
    synchronized void connect(T service){
        if(service==null)throw new IllegalArgumentException("Missing touch service");
        owner=service;sequence++;busy=false;
    }
    synchronized boolean disconnect(T service){
        if(owner!=service)return false;
        owner=null;sequence++;busy=false;return true;
    }
    synchronized long begin(T service,long now){
        if(owner!=service || busy)throw new IllegalStateException("Touch relay unavailable or busy");
        busy=true;deadline=now+RESULT_TIMEOUT_MS;return ++sequence;
    }
    synchronized boolean complete(T service,long token){
        if(owner!=service || !busy || token!=sequence)return false;
        busy=false;return true;
    }
    synchronized boolean busy(T service){return owner==service && busy;}
    synchronized boolean waiting(T service,long token){return owner==service && busy && token==sequence;}
    synchronized boolean expire(T service,long now){
        if(owner!=service || !busy || now<deadline)return false;
        reset(service);return true;
    }
    synchronized void reset(T service){if(owner==service){sequence++;busy=false;}}
}
