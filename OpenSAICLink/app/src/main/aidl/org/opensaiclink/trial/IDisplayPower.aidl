package org.opensaiclink.trial;
interface IDisplayPower {
    void destroy() = 16777114;
    void turnOff(IBinder client) = 1;
    boolean heartbeat() = 2;
    void restore() = 3;
    void holdLandscape(IBinder client, String packageName, int direction) = 4;
    boolean rotationHeartbeat() = 5;
    void releaseLandscape() = 6;
}
