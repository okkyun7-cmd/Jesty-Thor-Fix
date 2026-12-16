#!/system/bin/sh
# Retroid Pocket Duo — Wi-Fi-less root script to start Shizuku once per boot.
# Strictly starts Shizuku only; does NOT modify any system settings, props, or files.

LOG="/sdcard/Download/shizuku-start.log"
TS="$(date '+%Y-%m-%d %H:%M:%S')"

# 1) Skip if Shizuku server is already running (avoid duplicate launch).
if pidof shizuku_server >/dev/null 2>&1 || ps -A 2>/dev/null | grep -q '[s]hizuku_server'; then
    echo "[$TS] SKIP: shizuku_server already running" >> "$LOG"
    exit 0
fi

# 2) Dynamically locate Shizuku's libshizuku.so via pm path (no hardcoded path).
APK_PATH="$(pm path moe.shizuku.privileged.api 2>/dev/null | head -n 1 | sed 's/^package://')"
if [ -z "$APK_PATH" ]; then
    echo "[$TS] FAIL: moe.shizuku.privileged.api not installed" >> "$LOG"
    exit 1
fi

BIN_PATH="$(dirname "$APK_PATH")/lib/arm64/libshizuku.so"
if [ ! -x "$BIN_PATH" ]; then
    echo "[$TS] FAIL: libshizuku.so not found or not executable at $BIN_PATH" >> "$LOG"
    exit 1
fi

# 3) Launch Shizuku using the exact same executable as Shizuku's "Start via ADB/root".
"$BIN_PATH" >/dev/null 2>&1
RC=$?
if [ "$RC" -eq 0 ]; then
    echo "[$TS] OK: started Shizuku ($BIN_PATH)" >> "$LOG"
else
    echo "[$TS] FAIL: libshizuku.so exited with rc=$RC ($BIN_PATH)" >> "$LOG"
fi
exit "$RC"
