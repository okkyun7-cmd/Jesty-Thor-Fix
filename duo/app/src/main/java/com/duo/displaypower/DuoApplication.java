/*
 * GPL-3.0-or-later
 * Application entry point so Shizuku binder receipt automatically binds UserService
 * after boot without requiring the user to open MainActivity.
 */
package com.duo.displaypower;

import android.app.Application;

public class DuoApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        ShizukuBridge.init(this);
    }
}
