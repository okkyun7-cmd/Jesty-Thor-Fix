package com.duo.displaypower;

import com.duo.displaypower.IDuoDisplayCallback;

interface IDuoDisplayService {
    boolean isAlive() = 1;
    int getUid() = 2;
    String getStatusJson() = 3;
    void setEnabled(boolean enabled) = 4;
    boolean setLowerPower(boolean off, String reason) = 5;
    void reconcileOnStart(boolean desiredOff) = 6;
    void registerCallback(IDuoDisplayCallback callback) = 7;
    void unregisterCallback(IDuoDisplayCallback callback) = 8;
    void setWakePolicy(String policy) = 9;
    void destroy() = 16777114;
}
