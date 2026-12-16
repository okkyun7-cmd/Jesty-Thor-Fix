/*
 * GPL-3.0-or-later
 * Manages Shizuku binder connection, oneway callback, and daemon-mode UserService lifecycle.
 */
package com.duo.displaypower;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;

import org.json.JSONObject;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import rikka.shizuku.Shizuku;

public final class ShizukuBridge {
    public enum State {
        UNAVAILABLE,
        NO_PERMISSION,
        CONNECTING,
        CONNECTED_SHELL,
        CONNECTED_ROOT
    }

    public interface Listener {
        void onBridgeUpdated();
    }

    private static volatile IDuoDisplayService remoteService;
    private static volatile State state = State.UNAVAILABLE;
    private static volatile Context appContext;
    private static final AtomicBoolean shizukuListenersRegistered = new AtomicBoolean(false);
    private static final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private static final Shizuku.OnBinderReceivedListener BINDER_RECEIVED_LISTENER =
            ShizukuBridge::refreshAndBind;

    private static final Shizuku.OnBinderDeadListener BINDER_DEAD_LISTENER = () -> {
        remoteService = null;
        state = State.UNAVAILABLE;
        Context ctx = appContext;
        if (ctx != null) {
            syncAppSideState(ctx);
        }
        notifyListeners();
    };

    private static final IDuoDisplayCallback REMOTE_CALLBACK = new IDuoDisplayCallback.Stub() {
        @Override
        public void onStateChanged(boolean lowerOff, String action) {
            Context ctx = appContext;
            if (ctx != null) {
                DuoPrefs.setDesiredOff(ctx, lowerOff);
                syncAppSideState(ctx);
            }
            notifyListeners();
        }
    };

    private static final Shizuku.UserServiceArgs SERVICE_ARGS = new Shizuku.UserServiceArgs(
            new ComponentName("com.duo.displaypower", DuoDisplayUserService.class.getName()))
            .daemon(true)
            .processNameSuffix("duo_display")
            .debuggable(false)
            .version(5);

    private static final ServiceConnection CONNECTION = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (binder == null || !binder.pingBinder()) {
                state = State.UNAVAILABLE;
                notifyListeners();
                return;
            }
            remoteService = IDuoDisplayService.Stub.asInterface(binder);
            try {
                int uid = remoteService.getUid();
                state = (uid == 0) ? State.CONNECTED_ROOT : State.CONNECTED_SHELL;
                remoteService.registerCallback(REMOTE_CALLBACK);
                if (appContext != null) {
                    remoteService.setEnabled(DuoPrefs.isEnabled(appContext));
                    remoteService.setWakePolicy(DuoPrefs.getWakePolicy(appContext));
                    remoteService.reconcileOnStart(DuoPrefs.isDesiredOff(appContext));
                    // Sync app's desiredOff from the live daemon's authoritative status.
                    String json = remoteService.getStatusJson();
                    if (json != null) {
                        JSONObject o = new JSONObject(json);
                        boolean daemonOff = o.optBoolean("desiredOff", false)
                                || "Off".equalsIgnoreCase(o.optString("dpms", "On"));
                        DuoPrefs.setDesiredOff(appContext, daemonOff);
                    }
                    syncAppSideState(appContext);
                }
            } catch (Exception e) {
                remoteService = null;
                state = State.UNAVAILABLE;
            }
            notifyListeners();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            remoteService = null;
            refreshState();
            notifyListeners();
        }
    };

    private ShizukuBridge() {}

    public static void init(Context ctx) {
        appContext = ctx.getApplicationContext();
        if (shizukuListenersRegistered.compareAndSet(false, true)) {
            try {
                Shizuku.addBinderReceivedListenerSticky(BINDER_RECEIVED_LISTENER);
                Shizuku.addBinderDeadListener(BINDER_DEAD_LISTENER);
            } catch (Throwable ignored) {}
        }
        refreshAndBind();
    }

    public static void addListener(Listener l) {
        listeners.addIfAbsent(l);
    }

    public static void removeListener(Listener l) {
        listeners.remove(l);
    }

    public static State getState() {
        return state;
    }

    public static boolean isConnected() {
        return remoteService != null && remoteService.asBinder().pingBinder();
    }

    public static void refreshAndBind() {
        refreshState();
        if (state == State.CONNECTING && !isConnected()) {
            try {
                Shizuku.bindUserService(SERVICE_ARGS, CONNECTION);
            } catch (Exception ignored) {
                state = State.UNAVAILABLE;
            }
        }
        notifyListeners();
    }

    private static void refreshState() {
        try {
            if (!Shizuku.pingBinder()) {
                state = State.UNAVAILABLE;
                remoteService = null;
                return;
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                state = State.NO_PERMISSION;
                remoteService = null;
                return;
            }
            if (isConnected()) {
                int uid = remoteService.getUid();
                state = (uid == 0) ? State.CONNECTED_ROOT : State.CONNECTED_SHELL;
            } else {
                state = State.CONNECTING;
            }
        } catch (Throwable t) {
            state = State.UNAVAILABLE;
            remoteService = null;
        }
    }

    public static void requestPermission(int requestCode) {
        try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(requestCode);
            }
        } catch (Throwable ignored) {}
    }

    public static String getStatusJson() {
        IDuoDisplayService svc = remoteService;
        if (svc == null) return null;
        try { return svc.getStatusJson(); } catch (Exception e) { return null; }
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        DuoPrefs.setEnabled(ctx, enabled);
        IDuoDisplayService svc = remoteService;
        if (svc != null) {
            try { svc.setEnabled(enabled); } catch (Exception ignored) {}
        }
        syncAppSideState(ctx);
        notifyListeners();
    }

    public static void setWakePolicy(Context ctx, String policy) {
        DuoPrefs.setWakePolicy(ctx, policy);
        IDuoDisplayService svc = remoteService;
        if (svc != null) {
            try { svc.setWakePolicy(policy); } catch (Exception ignored) {}
        }
        syncAppSideState(ctx);
        notifyListeners();
    }

    public static boolean setLowerPower(Context ctx, boolean off, String reason) {
        IDuoDisplayService svc = remoteService;
        if (svc == null) return false;
        try {
            boolean ok = svc.setLowerPower(off, reason);
            if (ok) {
                DuoPrefs.setDesiredOff(ctx, off);
                syncAppSideState(ctx);
            }
            notifyListeners();
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean shouldReapplyOnWake(Context ctx) {
        String policy = DuoPrefs.getWakePolicy(ctx);
        if (DuoPrefs.WAKE_ALWAYS_OFF.equals(policy)) return true;
        // Stock Retroid keeps lower display OFF across sleep->wake when user had it OFF.
        return DuoPrefs.WAKE_STOCK.equals(policy) && DuoPrefs.isDesiredOff(ctx);
    }

    public static void syncAppSideState(Context ctx) {
        boolean isOff = false;
        try {
            String json = getStatusJson();
            if (json != null) {
                JSONObject o = new JSONObject(json);
                isOff = "Off".equalsIgnoreCase(o.optString("dpms", "On"));
            }
        } catch (Exception ignored) {}

        DuoNotification.updateLowerOffNotification(ctx, isOff);

        boolean needWakeGuard = DuoPrefs.isEnabled(ctx)
                && shouldReapplyOnWake(ctx)
                && isConnected();
        Intent fgs = new Intent(ctx, WakeGuardService.class);
        if (needWakeGuard) {
            try { ctx.startForegroundService(fgs); } catch (Exception ignored) {}
        } else {
            ctx.stopService(fgs);
        }
    }

    private static void notifyListeners() {
        for (Listener l : listeners) {
            l.onBridgeUpdated();
        }
    }
}
