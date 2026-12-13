package com.chuzhihang.musehokkaido.hook;

import android.location.Address;

import com.chuzhihang.musehokkaido.core.Log;
import com.chuzhihang.musehokkaido.core.Settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * 反向地理编码 hook。
 *
 * Muse 会把坐标反查成地址再塞进提示词（"Current device location (lat, long, accuracy, address)"）。
 * 只改坐标的话，地址还是用户真实所在地，模型读提示词时会自相矛盾，回答容易露馅。
 *
 * 但不是所有 getFromLocation 都该改：
 *   - 查"当前位置"（坐标≈北海道）→ 换成北海道地址
 *   - 结果为空（离线/无网络时的常见情况）→ 补一个北海道地址
 *   - 查别的坐标（比如用户问某张照片拍摄地）→ 保留真实结果，别乱改
 */
public final class GeocoderHooks {

    private GeocoderHooks() {
    }

    public static void install(ClassLoader cl) {
        try {
            XposedBridge.hookAllMethods(android.location.Geocoder.class, "getFromLocation", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        Settings s = SettingsCache.get();
                        if (!s.enabled || !s.geocode) return;

                        Object r = param.getResult();
                        boolean empty = !(r instanceof List) || ((List<?>) r).isEmpty();
                        boolean nearFake = isNearQueriedCoords(param.args, s);

                        if (nearFake || empty) {
                            param.setResult(fakeAddress(s));
                            Diag.hitGeocoder();
                        }
                    } catch (Throwable t) {
                        Log.w("反向地理编码改写失败", t);
                    }
                }
            });
            Log.i("已 hook Geocoder.getFromLocation");
        } catch (Throwable t) {
            Log.w("hook Geocoder.getFromLocation 失败", t);
        }
    }

    /** getFromLocation(double lat, double lng, int maxResults) —— 判断查询点是否就是北海道的假坐标。 */
    private static boolean isNearQueriedCoords(Object[] args, Settings s) {
        if (args == null || args.length < 2) return false;
        if (!(args[0] instanceof Double) || !(args[1] instanceof Double)) return false;
        double lat = (Double) args[0];
        double lng = (Double) args[1];
        // 约 200 米以内算"查的就是当前位置"
        return Math.abs(lat - s.lat) < 0.002 && Math.abs(lng - s.lng) < 0.002;
    }

    /** 造一个北海道地址。字段按 Muse 会读的顺序填满，避免它拿到 null 就判「无地址」。 */
    private static List<Address> fakeAddress(Settings s) {
        Address a = new Address(Locale.JAPAN);
        a.setLatitude(s.lat);
        a.setLongitude(s.lng);
        a.setFeatureName(placeName(s));
        a.setLocality(placeName(s));
        a.setSubLocality(subName(s));
        a.setSubAdminArea(subName(s));
        a.setAdminArea("北海道");
        a.setCountryName("日本");
        a.setCountryCode("JP");
        a.setPostalCode(postalCode(s));
        a.setThoroughfare("大通西");
        a.setSubThoroughfare("1");
        try {
            a.setAddressLine(0, "北海道" + subName(s) + placeName(s));
        } catch (Throwable ignored) {
        }
        List<Address> out = new ArrayList<>(1);
        out.add(a);
        return out;
    }

    private static String placeName(Settings s) {
        String name = s.placeName == null ? "札幌" : s.placeName;
        int dot = name.indexOf('·');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String subName(Settings s) {
        String name = s.placeName == null ? "" : s.placeName;
        int dot = name.indexOf('·');
        return dot > 0 && dot + 1 < name.length() ? name.substring(dot + 1) : placeName(s);
    }

    private static String postalCode(Settings s) {
        String p = placeName(s);
        if (p.startsWith("小樽")) return "047-0031";
        if (p.startsWith("函馆")) return "040-0001";
        if (p.startsWith("旭川")) return "070-0030";
        if (p.startsWith("富良野")) return "076-0024";
        if (p.startsWith("二世谷")) return "048-1501";
        if (p.startsWith("洞爷湖")) return "049-5721";
        if (p.startsWith("钏路")) return "085-0015";
        if (p.startsWith("稚内")) return "097-0023";
        return "060-0042";
    }
}
