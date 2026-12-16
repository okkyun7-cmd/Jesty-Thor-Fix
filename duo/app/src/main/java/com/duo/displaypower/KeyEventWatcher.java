/*
 * GPL-3.0-or-later
 * Event-driven blocking reader for EV_KEY 194 (KEY_F24) on the built-in Duo controller.
 * Never uses EVIOCGRAB (never consumes keys) and never polls in a loop.
 */
package com.duo.displaypower;

import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class KeyEventWatcher {
    private static final int INPUT_EVENT_SIZE_64 = 24; // 8B sec + 8B usec + 2B type + 2B code + 4B value
    private static final int EV_KEY = 1;
    private static final int KEY_F24 = 194;
    private static final long LONG_PRESS_MS = 500L;
    private static final long RETROID_SETTLE_MS = 300L;

    public interface Callback {
        void onStateChanged(boolean lowerOff, String action);
    }

    private final Callback callback;
    private volatile boolean running = false;
    private volatile boolean enabled = true;
    private volatile String currentDevicePath = null;
    private volatile FileInputStream activeStream = null;
    private Thread thread;

    public KeyEventWatcher(Callback callback) {
        this.callback = callback;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getCurrentDevicePath() {
        return currentDevicePath;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::runLoop, "DuoKeyWatcher");
        thread.setDaemon(true);
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        FileInputStream s = activeStream;
        if (s != null) {
            try { s.close(); } catch (Exception ignored) {}
        }
        if (thread != null) {
            thread.interrupt();
        }
    }

    private void runLoop() {
        byte[] buf = new byte[INPUT_EVENT_SIZE_64];
        ByteBuffer bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN);
        long downTimeMs = 0L;
        int downBlPower = -1;

        while (running) {
            String path = InputDeviceFinder.findBuiltInControllerEventPath();
            currentDevicePath = path;
            if (path == null) {
                try { Thread.sleep(2000); } catch (InterruptedException e) { break; }
                continue;
            }
            try (FileInputStream fis = new FileInputStream(path)) {
                activeStream = fis;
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
                    if (type != EV_KEY || code != KEY_F24) continue;

                    // Do nothing if upper display is off (device asleep).
                    if (!DuoHardware.isUpperDpmsOn()) {
                        downTimeMs = 0L;
                        downBlPower = -1;
                        continue;
                    }

                    long eventMs = bb.getLong(0) * 1000L + (bb.getLong(8) / 1000L);
                    if (value == 1) { // DOWN
                        downTimeMs = eventMs;
                        downBlPower = DuoHardware.readBlPower();
                    } else if (value == 0 && downTimeMs > 0L) { // UP (value == 2 repeat is ignored)
                        long holdMs = Math.max(0L, eventMs - downTimeMs);
                        int startBl = downBlPower;
                        downTimeMs = 0L;
                        downBlPower = -1;
                        if (enabled) {
                            handleKeyF24Up(holdMs, startBl);
                        }
                    }
                }
            } catch (Exception ignored) {
                activeStream = null;
                currentDevicePath = null;
                if (running) {
                    try { Thread.sleep(2000); } catch (InterruptedException e) { break; }
                }
            }
        }
    }

    private void handleKeyF24Up(long holdMs, int downBlPower) {
        if (!DuoHardware.isUpperDpmsOn()) {
            return;
        }
        if (!DuoHardware.isLowerDpmsOff()) {
            // Lower display is currently ON (dpms=On):
            // Wait 300 ms for Retroid firmware; escalate to True OFF ONLY if bl_power
            // transitioned 0 -> 1 during this key press (prevents short-tap false triggers
            // when bl_power was already 1).
            try { Thread.sleep(RETROID_SETTLE_MS); } catch (InterruptedException e) { return; }
            if (!DuoHardware.isUpperDpmsOn()) {
                return;
            }
            if (downBlPower == 0 && DuoHardware.readBlPower() == 1) {
                boolean ok = DuoHardware.applyLowerPower(true, "home_long_press_off");
                callback.onStateChanged(ok, ok ? "home_long_press_off:OK" : "home_long_press_off:FAIL");
            }
        } else {
            // Lower display is currently True OFF (dpms=Off):
            // Only restore on a real long press (>= 500 ms); ignore short Home taps.
            if (holdMs >= LONG_PRESS_MS) {
                boolean ok = DuoHardware.applyLowerPower(false, "home_long_press_on");
                callback.onStateChanged(!ok, ok ? "home_long_press_on:OK" : "home_long_press_on:FAIL");
            }
        }
    }
}
