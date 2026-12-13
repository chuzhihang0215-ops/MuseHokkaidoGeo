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
 * 关键：写 SharedPreferences 必须走 Store.open()（MODE_WORLD_READABLE），
 * 否则 LSPosed 的 xposedsharedprefs 机制下 hook 进程读不到。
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

        buildUi();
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
