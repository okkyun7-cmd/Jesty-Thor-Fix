/*
 * GPL-3.0-or-later
 * Minimal settings & status screen for Retroid Pocket Duo lower-display True OFF.
 */
package com.duo.displaypower;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONObject;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity implements ShizukuBridge.Listener {
    private static final int REQ_SHIZUKU = 1001;
    private static final int REQ_NOTIF = 1002;

    private TextView tvShizuku;
    private TextView tvHardware;
    private Button btnPerm;
    private Button btnOff;
    private Button btnOn;
    private Switch swEnabled;
    private RadioGroup rgWake;

    private final Shizuku.OnRequestPermissionResultListener permListener =
            (reqCode, grantResult) -> runOnUiThread(() -> {
                ShizukuBridge.refreshAndBind();
                render();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Shizuku.addRequestPermissionResultListener(permListener);
        ShizukuBridge.init(this);
        ShizukuBridge.addListener(this);
        setContentView(buildUi());
        requestNotificationPermissionIfNeeded();
        render();
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            try {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            } catch (Exception ignored) {
                // App functionality continues even if notification permission is denied.
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ShizukuBridge.refreshAndBind();
        render();
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener);
        ShizukuBridge.removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onBridgeUpdated() {
        runOnUiThread(this::render);
    }

    private ScrollView buildUi() {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Duo 하단 화면 True OFF");
        title.setTextSize(20f);
        root.addView(title);

        tvShizuku = new TextView(this);
        tvShizuku.setPadding(0, pad / 2, 0, pad / 4);
        root.addView(tvShizuku);

        TextView tvNotice = new TextView(this);
        tvNotice.setText("안내: Shizuku 권한은 이 앱에만 허용 권장\n복구: 전원 버튼으로 잠자기→깨우기");
        tvNotice.setTextSize(12f);
        tvNotice.setPadding(0, 0, 0, pad / 2);
        root.addView(tvNotice);

        btnPerm = new Button(this);
        btnPerm.setText("Shizuku 권한 요청 / 다시 연결");
        btnPerm.setOnClickListener(v -> {
            ShizukuBridge.requestPermission(REQ_SHIZUKU);
            ShizukuBridge.refreshAndBind();
            render();
        });
        root.addView(btnPerm);

        swEnabled = new Switch(this);
        swEnabled.setText("좌측 하단 홈키 길게 누르기 True OFF 사용");
        swEnabled.setChecked(DuoPrefs.isEnabled(this));
        swEnabled.setPadding(0, pad / 2, 0, pad / 4);
        swEnabled.setOnCheckedChangeListener((b, checked) -> ShizukuBridge.setEnabled(this, checked));
        root.addView(swEnabled);

        Switch swNotif = new Switch(this);
        swNotif.setText("하단 꺼짐 상태 알림 표시");
        swNotif.setChecked(DuoPrefs.isShowNotif(this));
        swNotif.setPadding(0, 0, 0, pad / 2);
        swNotif.setOnCheckedChangeListener((b, checked) -> {
            DuoPrefs.setShowNotif(this, checked);
            ShizukuBridge.syncAppSideState(this);
        });
        root.addView(swNotif);

        TextView tvWake = new TextView(this);
        tvWake.setText("화면 깨운 뒤 하단 동작:");
        root.addView(tvWake);

        rgWake = new RadioGroup(this);
        RadioButton rbStock = makeRadio("순정과 같게", 1);
        RadioButton rbOff = makeRadio("항상 다시 끄기 (깨운 뒤 1초 후 적용)", 2);
        RadioButton rbOn = makeRadio("항상 켜기", 3);
        rgWake.addView(rbStock);
        rgWake.addView(rbOff);
        rgWake.addView(rbOn);
        String curPolicy = DuoPrefs.getWakePolicy(this);
        rgWake.check(DuoPrefs.WAKE_ALWAYS_OFF.equals(curPolicy) ? 2
                : DuoPrefs.WAKE_ALWAYS_ON.equals(curPolicy) ? 3 : 1);
        rgWake.setOnCheckedChangeListener((g, id) -> {
            String p = (id == 2) ? DuoPrefs.WAKE_ALWAYS_OFF
                    : (id == 3) ? DuoPrefs.WAKE_ALWAYS_ON : DuoPrefs.WAKE_STOCK;
            DuoPrefs.setWakePolicy(this, p);
            ShizukuBridge.setWakePolicy(this, p);
        });
        root.addView(rgWake);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, pad / 2, 0, pad / 2);
        btnOff = new Button(this);
        btnOff.setText("하단 진짜 끄기");
        btnOff.setOnClickListener(v -> new Thread(() -> ShizukuBridge.setLowerPower(this, true, "ui_off")).start());
        btnOn = new Button(this);
        btnOn.setText("하단 켜기 (복구)");
        btnOn.setOnClickListener(v -> new Thread(() -> ShizukuBridge.setLowerPower(this, false, "ui_on")).start());
        row.addView(btnOff, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(btnOn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row);

        tvHardware = new TextView(this);
        tvHardware.setTextSize(13f);
        root.addView(tvHardware);

        sv.addView(root);
        return sv;
    }

    private RadioButton makeRadio(String text, int id) {
        RadioButton rb = new RadioButton(this);
        rb.setId(id);
        rb.setText(text);
        return rb;
    }

    private void render() {
        ShizukuBridge.State st = ShizukuBridge.getState();
        boolean ok = ShizukuBridge.isConnected();
        String stText;
        switch (st) {
            case CONNECTED_ROOT:
                stText = "Shizuku 상태: 연결됨 (root / UID 0)";
                break;
            case CONNECTED_SHELL:
                stText = "Shizuku 상태: 연결됨 (shell / UID 2000)";
                break;
            case NO_PERMISSION:
                stText = "Shizuku 상태: 권한 허용 필요";
                break;
            case CONNECTING:
                stText = "Shizuku 상태: 연결 중...";
                break;
            default:
                stText = "Shizuku 상태: Shizuku 시작 필요 (Wi-Fi 연결 또는 루트 스크립트)";
                break;
        }
        tvShizuku.setText(stText);
        btnOff.setEnabled(ok);
        btnOn.setEnabled(ok);
        swEnabled.setEnabled(ok);

        if (!ok) {
            tvHardware.setText("하단 화면 제어 비활성 (순정 동작 유지)");
            return;
        }
        new Thread(() -> {
            String json = ShizukuBridge.getStatusJson();
            String msg = "상태 조회 실패";
            if (json != null) {
                try {
                    JSONObject o = new JSONObject(json);
                    boolean lowerFound = o.optBoolean("lowerDisplayFound", false);
                    int lowerId = o.optInt("lowerDisplayId", -1);
                    String inputDev = o.optString("inputDevice", "none");
                    boolean inputMissing = inputDev == null || inputDev.isEmpty() || "none".equals(inputDev);

                    StringBuilder sb = new StringBuilder();
                    if (!lowerFound) {
                        sb.append("경고: 하단 디스플레이를 찾지 못함\n");
                    }
                    if (inputMissing) {
                        sb.append("경고: 홈키 입력 장치를 찾지 못함\n");
                    }
                    sb.append("하단 디스플레이: ")
                            .append(lowerFound ? ("id=" + lowerId + " (확인됨)") : "찾지 못함")
                            .append("\nDSI-2 dpms: ").append(o.optString("dpms"))
                            .append("\npanel1 bl_power: ").append(o.optInt("blPower"))
                            .append("\n입력 장치: ").append(inputMissing ? "홈키 입력 장치를 찾지 못함" : inputDev)
                            .append("\n마지막 동작: ").append(o.optString("lastAction"));
                    msg = sb.toString();
                } catch (Exception ignored) {}
            }
            String finalMsg = msg;
            runOnUiThread(() -> tvHardware.setText(finalMsg));
        }).start();
    }
}
