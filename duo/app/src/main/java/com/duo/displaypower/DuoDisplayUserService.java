/*
 * GPL-3.0-or-later
 * Shizuku UserService (daemon mode, runs as shell UID 2000 or root UID 0).
 */
package com.duo.displaypower;

import android.os.Process;
import android.os.RemoteCallbackList;

public class DuoDisplayUserService extends IDuoDisplayService.Stub {
    private final KeyEventWatcher watcher;
    private final WakeEventWatcher wakeWatcher;
    private final RemoteCallbackList<IDuoDisplayCallback> callbacks = new RemoteCallbackList<>();
    private volatile boolean enabled = true;
    private volatile boolean desiredOff = false;
    private volatile boolean reconciled = false;
    private volatile String wakePolicy = "stock";
    private volatile String lastAction = "INIT";

    public DuoDisplayUserService() {
        this.watcher = new KeyEventWatcher((lowerOff, action) -> {
            if (this.wakeWatcher != null) {
                this.wakeWatcher.cancelPendingWake();
            }
            this.desiredOff = lowerOff;
            this.lastAction = action;
            broadcastState(lowerOff, action);
        });
        this.watcher.start();
        this.wakeWatcher = new WakeEventWatcher(this::handleWakeSettled);
        this.wakeWatcher.start();
    }

    private void handleWakeSettled() {
        if (!enabled) return;
        boolean shouldReapply = "always_off".equals(wakePolicy)
                || ("stock".equals(wakePolicy) && desiredOff);
        if (!shouldReapply) return;
        if (!DuoHardware.isUpperDpmsOn()) return;
        if (DuoHardware.isLowerDpmsOff()) return;
        boolean ok = DuoHardware.applyLowerPower(true, "wake_reapply");
        this.lastAction = ok ? "wake_reapply:OK" : "wake_reapply:FAIL";
        if (ok) {
            this.desiredOff = true;
        }
        broadcastState(DuoHardware.isLowerDpmsOff(), this.lastAction);
    }

    private synchronized void broadcastState(boolean lowerOff, String action) {
        int n = callbacks.beginBroadcast();
        int delivered = 0;
        for (int i = 0; i < n; i++) {
            try {
                callbacks.getBroadcastItem(i).onStateChanged(lowerOff, action);
                delivered++;
            } catch (Exception ignored) {}
        }
        callbacks.finishBroadcast();

        // If the app UI process was closed, notify DuoNotifReceiver so the status
        // notification stays accurate without background FGS restrictions.
        if (delivered == 0) {
            DuoHardware.notifyAppReceiver(lowerOff);
        }
    }

    @Override
    public boolean isAlive() {
        return true;
    }

    @Override
    public int getUid() {
        return Process.myUid();
    }

    @Override
    public String getStatusJson() {
        String dpms = DuoHardware.readLowerDpms();
        int bl = DuoHardware.readBlPower();
        String dev = watcher.getCurrentDevicePath();
        DuoHardware.DisplayIds ids = DuoHardware.resolveDisplayIds();
        boolean lowerFound = ids.lowerId > 0 && ids.lowerId != ids.upperId;
        return "{\"uid\":" + Process.myUid()
                + ",\"enabled\":" + enabled
                + ",\"desiredOff\":" + desiredOff
                + ",\"lowerDisplayFound\":" + lowerFound
                + ",\"lowerDisplayId\":" + ids.lowerId
                + ",\"dpms\":\"" + dpms + "\""
                + ",\"blPower\":" + bl
                + ",\"inputDevice\":\"" + (dev == null ? "none" : dev) + "\""
                + ",\"lastAction\":\"" + lastAction + "\"}";
    }

    @Override
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.watcher.setEnabled(enabled);
        this.lastAction = enabled ? "ENABLED" : "DISABLED";
    }

    @Override
    public boolean setLowerPower(boolean off, String reason) {
        if (this.wakeWatcher != null) {
            this.wakeWatcher.cancelPendingWake();
        }
        boolean ok = DuoHardware.applyLowerPower(off, reason);
        if (ok) {
            this.desiredOff = off;
        }
        this.lastAction = reason + (ok ? ":OK" : ":FAIL");
        broadcastState(DuoHardware.isLowerDpmsOff(), this.lastAction);
        return ok;
    }

    @Override
    public void reconcileOnStart(boolean appDesiredOff) {
        if (reconciled) {
            // Daemon is already live (e.g., app process restarted by WakeGuardService):
            // keep the daemon's authoritative state instead of overwriting it.
            return;
        }
        reconciled = true;
        this.desiredOff = appDesiredOff;
        if (!appDesiredOff && DuoHardware.isLowerDpmsOff()) {
            boolean ok = DuoHardware.applyLowerPower(false, "startup_reconcile");
            this.lastAction = ok ? "startup_reconcile:OK" : "startup_reconcile:FAIL";
            broadcastState(DuoHardware.isLowerDpmsOff(), this.lastAction);
        }
    }

    @Override
    public void setWakePolicy(String policy) {
        if (policy != null && !policy.isEmpty()) {
            this.wakePolicy = policy;
        }
    }

    @Override
    public void registerCallback(IDuoDisplayCallback callback) {
        if (callback != null) callbacks.register(callback);
    }

    @Override
    public void unregisterCallback(IDuoDisplayCallback callback) {
        if (callback != null) callbacks.unregister(callback);
    }

    @Override
    public void destroy() {
        watcher.stop();
        wakeWatcher.stop();
        callbacks.kill();
        System.exit(0);
    }
}
