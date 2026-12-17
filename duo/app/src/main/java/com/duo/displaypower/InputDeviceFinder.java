/*
 * GPL-3.0-or-later
 * Finds the built-in Retroid Pocket Duo controller event node from /proc/bus/input/devices.
 * Matches ONLY Bus=0003, Vendor=2022, Product=3002, Name="Xbox Wireless Controller",
 * and virtual internal Sysfs path (/devices/virtual/input/...), excluding Bluetooth pads.
 */
package com.duo.displaypower;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class InputDeviceFinder {
    private static final Pattern EVENT_PATTERN = Pattern.compile("\\bevent(\\d+)\\b");

    private InputDeviceFinder() {}

    public static String findBuiltInControllerEventPath() {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/bus/input/devices"))) {
            String line;
            boolean busOk = false;
            boolean nameOk = false;
            boolean sysfsOk = false;
            String eventNode = null;

            while (true) {
                line = br.readLine();
                if (line == null || line.trim().isEmpty()) {
                    if (busOk && nameOk && sysfsOk && eventNode != null) {
                        return "/dev/input/" + eventNode;
                    }
                    if (line == null) break;
                    busOk = false;
                    nameOk = false;
                    sysfsOk = false;
                    eventNode = null;
                    continue;
                }
                if (line.startsWith("I:")) {
                    busOk = line.contains("Bus=0003")
                            && line.contains("Vendor=2022")
                            && line.contains("Product=3002");
                } else if (line.startsWith("N:")) {
                    nameOk = line.contains("Name=\"Xbox Wireless Controller\"");
                } else if (line.startsWith("S:")) {
                    sysfsOk = line.contains("Sysfs=/devices/virtual/input/")
                            && !line.toLowerCase().contains("bluetooth");
                } else if (line.startsWith("H:")) {
                    Matcher m = EVENT_PATTERN.matcher(line);
                    if (m.find()) {
                        eventNode = "event" + m.group(1);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Finds a built-in input device event path by exact Name="..." (e.g. pmic_pwrkey, hall_switch). */
    public static String findEventPathByName(String exactName) {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/bus/input/devices"))) {
            String line;
            boolean nameOk = false;
            String eventNode = null;
            String needle = "Name=\"" + exactName + "\"";

            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    if (nameOk && eventNode != null) {
                        return "/dev/input/" + eventNode;
                    }
                    nameOk = false;
                    eventNode = null;
                    continue;
                }
                if (line.startsWith("N:")) {
                    nameOk = line.contains(needle);
                } else if (line.startsWith("H:")) {
                    Matcher m = EVENT_PATTERN.matcher(line);
                    if (m.find()) {
                        eventNode = "event" + m.group(1);
                    }
                }
            }
            if (nameOk && eventNode != null) {
                return "/dev/input/" + eventNode;
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
