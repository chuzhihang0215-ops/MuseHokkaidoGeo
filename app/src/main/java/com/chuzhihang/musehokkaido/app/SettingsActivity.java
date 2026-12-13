package com.chuzhihang.musehokkaido.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.chuzhihang.musehokkaido.core.Places;
import com.chuzhihang.musehokkaido.core.Store;

/**
 * 模块设置页：选地点、改坐标、精度、几个开关。
 * 界面全用代码搭，不依赖布局资源和第三方库（体积小、编译快）。
 *
 * 读写都走 Store.open()（MODE_PRIVATE）；hook 进程通过 SettingsProvider 读，
 * 不再用已废弃的 XSharedPreferences。
 */
public class SettingsActivity extends Activity {

    private SharedPreferences sp;
    private LinearLayout content;
    private Spinner presetSpinner;
    private EditText etLat, etLng, etAlt, etAcc, etSpeed, etBearing;
    private CheckBox cbEnabled, cbFresh, cbGeocode, cbMock;
    private TextView modeHint;
    private SwitchState modeState;

    private enum SwitchState {PRESET, CUSTOM}

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = Store.open(this);

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        content.setPadding(pad, pad, pad, pad);
        scroll.addView(content);
        setContentView(scroll);

        // 清理历史遗留的 world-readable prefs（LSPosed 废弃警告的残留原因之一）
        PrefsFixer.fix(this);

        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshDiag();
    }

    /** 诊断面板：证明 hook 真的改了坐标，而不只是挂上了。 */
    private LinearLayout diagBox;
    private TextView diagText;

    private void buildDiagPanel() {
        addDivider();
        addSection("运行状态（在 Muse 里问一次位置后回来看）");

        diagText = new TextView(this);
        diagText.setTypeface(android.graphics.Typeface.MONOSPACE);
        diagText.setTextSize(12);
        diagText.setText("读取中…");
        diagText.setTextIsSelectable(true);
        diagText.setPadding(dp(8), dp(8), dp(8), dp(8));
        diagText.setBackgroundColor(0x11888888);
        content.addView(diagText);

        Button refresh = new Button(this);
        refresh.setText("刷新");
        content.addView(refresh);
        refresh.setOnClickListener(v -> refreshDiag());

        Button clear = new Button(this);
        clear.setText("清除诊断数据");
        content.addView(clear);
        clear.setOnClickListener(v -> {
            DiagReceiver.clear(this);
            toast("已清除");
            refreshDiag();
        });

        Button explain = new Button(this);
        explain.setText("怎么看这个结果");
        content.addView(explain);
        explain.setOnClickListener(v -> showHelp());
    }

    private void refreshDiag() {
        if (diagText == null) return;
        SharedPreferences sp = getSharedPreferences(DiagReceiver.FILE, MODE_PRIVATE);
        long updated = sp.getLong(DiagReceiver.K_UPDATED, 0);
        if (updated == 0) {
            diagText.setText("还没有收到数据。\n\n"
                    + "可能原因：\n"
                    + "1. 模块还没在 LSPosed 里启用，或作用域没勾 Muse\n"
                    + "2. 装完后还没打开过 Muse（强制停止再打开）\n"
                    + "3. 打开过 Muse 但还没触发定位（问它一句「我在哪」）\n\n"
                    + "做完以上步骤后点「刷新」。");
            return;
        }

        int hitLoc = sp.getInt(DiagReceiver.K_HIT_LOC, 0);
        int hitMgr = sp.getInt(DiagReceiver.K_HIT_MGR, 0);
        int hitGeo = sp.getInt(DiagReceiver.K_HIT_GEO, 0);
        int hitPerm = sp.getInt(DiagReceiver.K_HIT_PERM, 0);
        int hitMuse = sp.getInt(DiagReceiver.K_HIT_MUSE, 0);
        float realLat = sp.getFloat(DiagReceiver.K_REAL_LAT, 0);
        float realLng = sp.getFloat(DiagReceiver.K_REAL_LNG, 0);
        float fakeLat = sp.getFloat(DiagReceiver.K_FAKE_LAT, 0);
        float fakeLng = sp.getFloat(DiagReceiver.K_FAKE_LNG, 0);
        String place = sp.getString(DiagReceiver.K_PLACE, "");
        String layer = sp.getString(DiagReceiver.K_LAST_LAYER, "");
        long lastAt = sp.getLong(DiagReceiver.K_LAST_AT, 0);

        StringBuilder sb = new StringBuilder();
        sb.append("hook 安装：").append(sp.getString(DiagReceiver.K_INSTALL, "-")).append("\n");
        String src = sp.getString(DiagReceiver.K_SRC, "-");
        sb.append("设置来源：").append("provider".equals(src)
                ? "ContentProvider（现代通道）"
                : ("default".equals(src) ? "默认值（未读到设置）" : src)).append("\n");
        sb.append("最后命中：").append(layer).append("  ")
                .append(lastAt == 0 ? "" : new java.text.SimpleDateFormat("HH:mm:ss",
                        java.util.Locale.US).format(new java.util.Date(lastAt))).append("\n");
        sb.append("─────────────\n");
        sb.append("Location 层命中：").append(hitLoc).append(" 次\n");
        sb.append("LocationManager：").append(hitMgr).append(" 次\n");
        sb.append("权限放行：").append(hitPerm).append(" 次\n");
        sb.append("地址改写：").append(hitGeo).append(" 次\n");
        sb.append("Muse 业务层：").append(hitMuse).append(" 次\n");
        sb.append("─────────────\n");
        sb.append("改写前（真实）：\n  ").append(fmt(realLat)).append(", ").append(fmt(realLng)).append("\n");
        sb.append("改写后（北海道）：\n  ").append(fmt(fakeLat)).append(", ").append(fmt(fakeLng)).append("\n");
        sb.append("地点：").append(place).append("\n");
        sb.append("─────────────\n");

        if (hitLoc == 0 && hitMgr == 0) {
            sb.append("结论：❌ 还没抓到定位调用\n")
                    .append("请打开 Muse，问它\"我现在在哪\"，\n再回来点刷新。");
        } else if (hitLoc > 0) {
            boolean changed = Math.abs(realLat - fakeLat) > 0.0001
                    || Math.abs(realLng - fakeLng) > 0.0001;
            if (changed) {
                sb.append("结论：✅ 定位已成功改写\n")
                        .append("真实坐标被替换成了设置的北海道坐标。");
            } else {
                sb.append("结论：⚠️ 已拦截，但真实坐标和假坐标相同\n")
                        .append("可能你本来就在设定地点附近。");
            }
        } else {
            sb.append("结论：⚠️ 只命中 LocationManager 层\n")
                    .append("说明 Muse 走了 LocationManager 通道，\n")
                    .append("坐标应已被替换，可在 Muse 里验证。");
        }
        // 运行时发现的 hook 点（不依赖混淆名，Muse 更新后能自动重新找到）
        String discover = sp.getString(DiagReceiver.K_DISCOVER, null);
        if (discover != null && !discover.isEmpty()) {
            sb.append("\n══ 运行时发现的 hook 点 ══\n").append(discover);
        }
        diagText.setText(sb.toString());
    }

    private String fmt(float v) {
        if (v == 0f) return "-";
        return String.format(java.util.Locale.US, "%.5f", v);
    }

    private void showHelp() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("怎么看诊断结果")
                .setMessage("\"改写前（真实）\"是你手机实际的坐标，\n"
                        + "\"改写后\"是模块塞给 Muse 的北海道坐标。\n\n"
                        + "两者不同 = 生效。\n"
                        + "Location 层命中 > 0 = Muse 真的来取过位置。\n\n"
                        + "如果计数一直是 0，说明 Muse 还没触发定位，\n"
                        + "去 Muse 里问一句「我现在在哪」。\n\n"
                        + "最下面的「运行时发现的 hook 点」是模块从调用栈\n"
                        + "里找到的 Muse 真实代码位置 —— 不靠猜混淆名，\n"
                        + "Muse 更新后也能重新发现。")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void buildUi() {
        addTitle("Muse 北海道定位");
        addNote("把 Muse 的定位固定到日本北海道。改完设置后，Muse 需要重启（或退出重进）才生效。");
        addDivider();

        cbEnabled = new CheckBox(this);
        cbEnabled.setText("启用模块");
        cbEnabled.setChecked(sp.getBoolean(Store.K_ENABLED, true));
        content.addView(cbEnabled);
        addDivider();

        addSection("地点");
        modeHint = new TextView(this);
        content.addView(modeHint);

        presetSpinner = new Spinner(this);
        String[] names = new String[Places.PRESETS.length];
        for (int i = 0; i < Places.PRESETS.length; i++) {
            names[i] = Places.PRESETS[i].toString();
        }
        ArrayAdapter<String> ad = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, names);
        presetSpinner.setAdapter(ad);
        presetSpinner.setSelection(clamp(sp.getInt(Store.K_PRESET, 0), 0, names.length - 1));
        content.addView(presetSpinner);

        presetSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, android.view.View view, int pos, long id) {
                if (modeState != SwitchState.PRESET) return;
                Places.Place p = Places.byIndex(pos);
                setField(etLat, String.valueOf(p.lat));
                setField(etLng, String.valueOf(p.lng));
                setField(etAlt, String.valueOf(p.altitude));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        Button toggle = new Button(this);
        toggle.setText("切换到自定义坐标");
        content.addView(toggle);
        toggle.setOnClickListener(v -> {
            if (modeState == SwitchState.PRESET) {
                modeState = SwitchState.CUSTOM;
                toggle.setText("切换到预设地点");
            } else {
                modeState = SwitchState.PRESET;
                toggle.setText("切换到自定义坐标");
            }
            applyMode();
        });

        addSection("坐标");
        etLat = addField("纬度（lat）", String.valueOf(presetLat()), false);
        etLng = addField("经度（lng）", String.valueOf(presetLng()), false);
        etAlt = addField("海拔（米）", String.valueOf(presetAlt()), false);

        addSection("定位参数");
        etAcc = addField("精度（米，越小越精确）", String.valueOf(Store.accuracy(this)), false);
        etSpeed = addField("速度（m/s，0 = 静止）", String.valueOf(Store.speed(this)), false);
        etBearing = addField("朝向（0-359 度）", String.valueOf(Store.bearing(this)), false);

        addSection("开关");
        cbFresh = addCheck("时间戳恒为「刚刚」（推荐）", Store.forceFresh(this));
        cbGeocode = addCheck("地址也换成北海道（推荐）", Store.geocode(this));
        cbMock = addCheck("隐藏「模拟定位」标记", Store.hideMock(this));

        addDivider();
        Button save = new Button(this);
        save.setText("保存");
        content.addView(save);
        save.setOnClickListener(v -> saveAll());

        Button reset = new Button(this);
        reset.setText("恢复默认（札幌·大通公园）");
        content.addView(reset);
        reset.setOnClickListener(v -> resetAll());

        addDivider();
        TextView tip = new TextView(this);
        tip.setText("作用域：本模块只注入 com.facebook.aura（Muse）。\n"
                + "装好后到 LSPosed 里启用模块，勾选 Muse，然后强制停止 Muse 再打开。");
        content.addView(tip);

        buildDiagPanel();

        modeState = Store.mode(this) == 1 ? SwitchState.CUSTOM : SwitchState.PRESET;
        toggle.setText(modeState == SwitchState.PRESET ? "切换到自定义坐标" : "切换到预设地点");
        applyMode();
    }

    private void applyMode() {
        boolean preset = modeState == SwitchState.PRESET;
        presetSpinner.setEnabled(preset);
        if (etLat != null) etLat.setEnabled(!preset);
        if (etLng != null) etLng.setEnabled(!preset);
        if (etAlt != null) etAlt.setEnabled(!preset);
        if (modeHint != null) {
            modeHint.setText(preset
                    ? "从下面选一个北海道的地点，坐标会自动填好。"
                    : "手动输入坐标（预设选择不生效）。");
        }
        if (preset) {
            Places.Place p = Places.byIndex(presetSpinner == null ? 0 : presetSpinner.getSelectedItemPosition());
            setField(etLat, String.valueOf(p.lat));
            setField(etLng, String.valueOf(p.lng));
            setField(etAlt, String.valueOf(p.altitude));
        }
    }

    private double presetLat() {
        return Places.byIndex(sp.getInt(Store.K_PRESET, 0)).lat;
    }

    private double presetLng() {
        return Places.byIndex(sp.getInt(Store.K_PRESET, 0)).lng;
    }

    private double presetAlt() {
        return Places.byIndex(sp.getInt(Store.K_PRESET, 0)).altitude;
    }

    private void saveAll() {
        double lat = parse(etLat, 43.059);
        double lng = parse(etLng, 141.353);
        if (lat < -90 || lat > 90) {
            toast("纬度必须在 -90 ~ 90 之间");
            return;
        }
        if (lng < -180 || lng > 180) {
            toast("经度必须在 -180 ~ 180 之间");
            return;
        }
        if (Math.abs(lat) < 0.0001 && Math.abs(lng) < 0.0001) {
            toast("(0,0) 是无效坐标，换一个");
            return;
        }

        SharedPreferences.Editor ed = sp.edit();
        ed.putBoolean(Store.K_ENABLED, cbEnabled.isChecked());
        ed.putInt(Store.K_MODE, modeState == SwitchState.PRESET ? 0 : 1);
        ed.putInt(Store.K_PRESET, presetSpinner.getSelectedItemPosition());
        ed.putString(Store.K_LAT, String.valueOf(lat));
        ed.putString(Store.K_LNG, String.valueOf(lng));
        ed.putString(Store.K_ALT, String.valueOf(parse(etAlt, 25)));
        ed.putString(Store.K_ACCURACY, String.valueOf(parse(etAcc, 15)));
        ed.putString(Store.K_SPEED, String.valueOf(parse(etSpeed, 0)));
        ed.putString(Store.K_BEARING, String.valueOf(parse(etBearing, 0)));
        ed.putBoolean(Store.K_FRESH, cbFresh.isChecked());
        ed.putBoolean(Store.K_GEOCODE, cbGeocode.isChecked());
        ed.putBoolean(Store.K_FAKE_MOCK, cbMock.isChecked());
        ed.apply();

        toast("已保存。请强制停止 Muse 后重新打开生效。");
    }

    private void resetAll() {
        SharedPreferences.Editor ed = sp.edit();
        ed.clear();
        ed.apply();
        Places.Place p = Places.SAPPORO;
        ed.putBoolean(Store.K_ENABLED, true);
        ed.putInt(Store.K_MODE, 0);
        ed.putInt(Store.K_PRESET, 0);
        ed.putString(Store.K_LAT, String.valueOf(p.lat));
        ed.putString(Store.K_LNG, String.valueOf(p.lng));
        ed.putString(Store.K_ALT, String.valueOf(p.altitude));
        ed.putString(Store.K_ACCURACY, "15");
        ed.putString(Store.K_SPEED, "0");
        ed.putString(Store.K_BEARING, "0");
        ed.putBoolean(Store.K_FRESH, true);
        ed.putBoolean(Store.K_GEOCODE, true);
        ed.putBoolean(Store.K_FAKE_MOCK, true);
        ed.apply();

        recreate();
    }

    private double parse(EditText et, double def) {
        if (et == null) return def;
        String s = et.getText() == null ? "" : et.getText().toString();
        return Store.safeDouble(s, def);
    }

    private void setField(EditText et, String v) {
        if (et != null) et.setText(v);
    }

    private int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    // ── 简易控件构造 ──

    private void addTitle(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(22);
        tv.setPadding(0, 0, 0, dp(8));
        content.addView(tv);
    }

    private void addNote(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setAlpha(0.75f);
        tv.setPadding(0, 0, 0, dp(12));
        content.addView(tv);
    }

    private void addSection(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(16);
        tv.setPadding(0, dp(16), 0, dp(6));
        content.addView(tv);
    }

    private void addDivider() {
        android.view.View v = new android.view.View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        v.setBackgroundColor(0x33888888);
        v.setPadding(0, dp(12), 0, dp(12));
        content.addView(v);
    }

    private EditText addField(String label, String value, boolean password) {
        addSection(label);
        EditText et = new EditText(this);
        et.setText(value);
        et.setSingleLine(true);
        content.addView(et);
        return et;
    }

    private CheckBox addCheck(String label, boolean checked) {
        CheckBox cb = new CheckBox(this);
        cb.setText(label);
        cb.setChecked(checked);
        content.addView(cb);
        return cb;
    }
}
