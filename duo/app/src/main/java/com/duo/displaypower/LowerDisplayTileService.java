/*
 * GPL-3.0-or-later
 * Quick Settings Tile fallback for toggling lower display True OFF / ON.
 */
package com.duo.displaypower;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import org.json.JSONObject;

public class LowerDisplayTileService extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        ShizukuBridge.init(this);
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (!ShizukuBridge.isConnected()) {
            updateTile();
            return;
        }
        new Thread(() -> {
            boolean currentlyOff = isLowerCurrentlyOff();
            ShizukuBridge.setLowerPower(this, !currentlyOff, "qs_tile");
            updateTile();
        }).start();
    }

    private boolean isLowerCurrentlyOff() {
        try {
            String json = ShizukuBridge.getStatusJson();
            if (json != null) {
                return "Off".equalsIgnoreCase(new JSONObject(json).optString("dpms", "On"));
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        if (!ShizukuBridge.isConnected()) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setLabel("하단 화면");
            tile.setSubtitle("Shizuku 시작 필요");
            tile.updateTile();
            return;
        }
        new Thread(() -> {
            boolean isOff = false;
            boolean lowerFound = false;
            boolean inputMissing = false;
            try {
                String json = ShizukuBridge.getStatusJson();
                if (json != null) {
                    JSONObject o = new JSONObject(json);
                    isOff = "Off".equalsIgnoreCase(o.optString("dpms", "On"));
                    lowerFound = o.optBoolean("lowerDisplayFound", false);
                    String inputDev = o.optString("inputDevice", "none");
                    inputMissing = inputDev == null || inputDev.isEmpty() || "none".equals(inputDev);
                }
            } catch (Exception ignored) {}

            Tile t = getQsTile();
            if (t == null) return;
            t.setLabel("하단 화면");
            if (!lowerFound) {
                t.setState(Tile.STATE_UNAVAILABLE);
                t.setSubtitle("하단 디스플레이를 찾지 못함");
            } else {
                t.setState(isOff ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
                if (inputMissing) {
                    t.setSubtitle(isOff ? "진짜 꺼짐 (홈키 장치 없음)" : "홈키 입력 장치를 찾지 못함");
                } else {
                    t.setSubtitle(isOff ? "진짜 꺼짐 (True OFF)" : "켜짐");
                }
            }
            t.updateTile();
        }).start();
    }
}
