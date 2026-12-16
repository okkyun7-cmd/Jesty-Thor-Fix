package com.duo.displaypower;

oneway interface IDuoDisplayCallback {
    void onStateChanged(boolean lowerOff, String action);
}
