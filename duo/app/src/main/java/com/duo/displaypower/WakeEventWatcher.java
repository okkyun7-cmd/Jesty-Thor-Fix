/*
 * GPL-3.0-or-later
 * Event-driven blocking watcher for wake events (pmic_pwrkey & hall_switch) inside
 * the Shizuku UserService. Zero polling, no EVIOCGRAB, works even when app UI is closed.
 */
package com.duo.displaypower;

import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class WakeEventWatcher {
    private static final int INPUT_EVENT_SIZE_64 = 24;
    private static final int EV_KEY = 1;
    private static final int EV_SW = 5;
    private static final int KEY_POWER = 116;
    private static final long WAKE_REAPPLY_DELAY_MS = 1200L;

    public interface Callback {
        void onWakeSettled();
    }

    private final Callback callback;
    private volatile boolean running = false;
    private ScheduledExecutorService scheduler;
    private volatile ScheduledFuture<?> pendingCheck;
    private volatile FileInputStream pwrStream;
    private volatile FileInputStream hallStream;
    private Thread pwrThread;
    private Thread hallThread;

    public WakeEventWatcher(Callback callback) {
        this.callback = callback;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "DuoWakeTimer");
            t.setDaemon(true);
            return t;
        });
        pwrThread = new Thread(() -> watchLoop("pmic_pwrkey", true), "DuoPwrKeyWatcher");
        pwrThread.setDaemon(true);
        pwrThread.start();

        hallThread = new Thread(() -> watchLoop("hall_switch", false), "DuoHallWatcher");
        hallThread.setDaemon(true);
        hallThread.start();
    }

    public void cancelPendingWake() {
        ScheduledFuture<?> f = pendingCheck;
        pendingCheck = null;
        if (f != null) f.cancel(false);
    }

    public synchronized void stop() {
        running = false;
        cancelPendingWake();
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        closeQuietly(pwrStream);
        closeQuietly(hallStream);
        if (pwrThread != null) pwrThread.interrupt();
        if (hallThread != null) hallThread.interrupt();
    }

    private void closeQuietly(FileInputStream s) {
        if (s != null) {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private void scheduleWakeCheck() {
        ScheduledExecutorService exec = scheduler;
        if (exec == null || exec.isShutdown()) return;
        ScheduledFuture<?> prev = pendingCheck;
        if (prev != null) prev.cancel(false);
        pendingCheck = exec.schedule(() -> {
            if (!running) return;
            callback.onWakeSettled();
        }, WAKE_REAPPLY_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    private void watchLoop(String deviceName, boolean isPowerKey) {
        byte[] buf = new byte[INPUT_EVENT_SIZE_64];
        ByteBuffer bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN);

        while (running) {
            String path = InputDeviceFinder.findEventPathByName(deviceName);
            if (path == null) {
                try { Thread.sleep(5000); } catch (InterruptedException e) { break; }
                continue;
            }
            try (FileInputStream fis = new FileInputStream(path)) {
                if (isPowerKey) pwrStream = fis; else hallStream = fis;
                while (running) {
                    int read = 0;
                    while (read < INPUT_EVENT_SIZE_64) {
                        int n = fis.read(buf, read, INPUT_EVENT_SIZE_64 - read);
                        if (n < 0) throw new java.io.EOFException();
                        read += n;
                    }
                    int type = bb.getShort(16) & 0xFFFF;
                    int code = bb.getShort(18) & 0xFFFF;
                    int value = bb.getInt(20);
                    if (isPowerKey) {
                        if (type == EV_KEY && code == KEY_POWER && value == 0) {
                            scheduleWakeCheck();
                        }
                    } else {
                        if (type == EV_SW) {
                            scheduleWakeCheck();
                        }
                    }
                }
            } catch (Exception ignored) {
                if (isPowerKey) pwrStream = null; else hallStream = null;
                if (running) {
                    try { Thread.sleep(3000); } catch (InterruptedException e) { break; }
                }
            }
        }
    }
}
