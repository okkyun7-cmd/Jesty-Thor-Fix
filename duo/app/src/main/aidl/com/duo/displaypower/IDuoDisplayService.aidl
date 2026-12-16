package com.duo.displaypower;

import com.duo.displaypower.IDuoDisplayCallback;

interface IDuoDisplayService {
    boolean isAlive();
    int getUid();
    String getStatusJson();
    void setEnabled(boolean enabled);
    boolean setLowerPower(boolean off, String reason);
    void reconcileOnStart(boolean desiredOff);
    void registerCallback(IDuoDisplayCallback callback);
    void unregisterCallback(IDuoDisplayCallback callback);
    void destroy();
}
