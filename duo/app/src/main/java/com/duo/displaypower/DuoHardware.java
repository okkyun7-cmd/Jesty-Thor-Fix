/*
 * GPL-3.0-or-later
 * Retroid Pocket Duo lower-display hardware helper (runs inside Shizuku UserService).
 * Strictly limited to: cmd display get-displays / power-off / power-reset (Display 2 only)
 * and read-only sysfs checks (DSI-1/DSI-2 dpms, panel1 bl_power).
 */
package com.duo.displaypower;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DuoHardware {
    public static final String UPPER_UNIQUE_ID = "local:4630947039571902866";
    public static final String LOWER_UNIQUE_ID = "local:4630946671160541331";

    private static final String DSI1_DPMS = "/sys/class/drm/card0-DSI-1/dpms";
    private static final String DSI2_DPMS = "/sys/class/drm/card0-DSI-2/dpms";
    private static final String PANEL1_BL_POWER = "/sys/class/backlight/panel1-backlight/bl_power";

    private static final Pattern DISPLAY_LINE = Pattern.compile(
            "Display id (\\d+):.*uniqueId \"([^\"]+)\"");

    private DuoHardware() {}

    public static final class DisplayIds {
        public final int upperId;
        public final int lowerId;
        public DisplayIds(int upperId, int lowerId) {
            this.upperId = upperId;
            this.lowerId = lowerId;
        }
    }

    /** Dynamically resolves current logical display IDs by uniqueId. */
    public static DisplayIds resolveDisplayIds() {
        String out = execWithTimeout("cmd", "display", "get-displays");
        if (out == null) return new DisplayIds(-1, -1);
        int upper = -1;
        int lower = -1;
        for (String line : out.split("\n")) {
            Matcher m = DISPLAY_LINE.matcher(line);
            if (m.find()) {
                int id = Integer.parseInt(m.group(1));
                String uid = m.group(2);
                if (UPPER_UNIQUE_ID.equals(uid)) upper = id;
                else if (LOWER_UNIQUE_ID.equals(uid)) lower = id;
            }
        }
        return new DisplayIds(upper, lower);
    }

    /**
     * Applies power-off or power-reset strictly to the lower display (LOWER_UNIQUE_ID).
     * Hard-blocks if lowerId is missing or matches upperId or 0.
     * Verifies DSI-2 dpms / bl_power and retries once on verification failure.
     */
    public static synchronized boolean applyLowerPower(boolean off, String reason) {
        DisplayIds ids = resolveDisplayIds();
        if (ids.lowerId <= 0 || ids.lowerId == ids.upperId) {
            return false;
        }
        String subcmd = off ? "power-off" : "power-reset";
        for (int attempt = 0; attempt < 2; attempt++) {
            String out = execWithTimeout("cmd", "display", subcmd, String.valueOf(ids.lowerId));
            if (out != null) {
                try { Thread.sleep(150); } catch (InterruptedException ignored) {}
                if (verifyState(off)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean verifyState(boolean expectedOff) {
        String dpms = readSysfs(DSI2_DPMS);
        int bl = readBlPower();
        if (expectedOff) {
            return "Off".equalsIgnoreCase(dpms) && bl == 4;
        } else {
            return "On".equalsIgnoreCase(dpms) && bl == 0;
        }
    }

    public static boolean isLowerDpmsOff() {
        return "Off".equalsIgnoreCase(readSysfs(DSI2_DPMS));
    }

    public static boolean isUpperDpmsOn() {
        return "On".equalsIgnoreCase(readSysfs(DSI1_DPMS));
    }

    public static String readLowerDpms() {
        String s = readSysfs(DSI2_DPMS);
        return s.isEmpty() ? "unknown" : s;
    }

    public static int readBlPower() {
        String s = readSysfs(PANEL1_BL_POWER);
        try { return Integer.parseInt(s); } catch (Exception e) { return -1; }
    }

    /** Updates the app's notification & saved desiredOff when the UI process was closed. */
    public static void notifyAppReceiver(boolean lowerOff) {
        execWithTimeout("am", "broadcast", "-f", "0x20", "-n",
                "com.duo.displaypower/.DuoNotifReceiver",
                "--ez", "lower_off", String.valueOf(lowerOff));
    }

    private static String readSysfs(String path) {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line = br.readLine();
            return line == null ? "" : line.trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static String execWithTimeout(String... cmd) {
        String[] full = new String[cmd.length + 2];
        full[0] = "timeout";
        full[1] = "10";
        System.arraycopy(cmd, 0, full, 2, cmd.length);
        Process p = null;
        try {
            p = new ProcessBuilder(full).redirectErrorStream(true).start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            int rc = p.waitFor();
            return rc == 0 ? sb.toString() : null;
        } catch (Exception e) {
            return null;
        } finally {
            if (p != null) p.destroy();
        }
    }
}
