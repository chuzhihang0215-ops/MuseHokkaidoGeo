package com.chuzhihang.musehokkaido.core;

import java.util.Locale;

/**
 * 北海道常用地点坐标表。
 *
 * 全部取自 OpenStreetMap / 公开地理数据，保留 5 位小数（约 1 米精度）。
 * 默认札幌：大通公园，北海道厅附近，是日本北海道最有辨识度的市区坐标。
 */
public final class Places {

    public static final class Place {
        public final String name;
        public final double lat;
        public final double lng;
        public final double altitude;

        Place(String name, double lat, double lng, double altitude) {
            this.name = name;
            this.lat = lat;
            this.lng = lng;
            this.altitude = altitude;
        }

        @Override
        public String toString() {
            return String.format(Locale.US, "%s (%.5f, %.5f)", name, lat, lng);
        }
    }

    public static final Place SAPPORO = new Place("札幌·大通公园", 43.05900, 141.35300, 25d);
    public static final Place SAPPORO_STATION = new Place("札幌站", 43.06870, 141.35080, 22d);
    public static final Place OTARU = new Place("小樽·运河", 43.19910, 141.00360, 8d);
    public static final Place HAKODATE = new Place("函馆·元町", 41.76600, 140.71100, 30d);
    public static final Place ASAHIKAWA = new Place("旭川站", 43.76390, 142.35720, 110d);
    public static final Place FURANO = new Place("富良野·薰衣草田", 43.41830, 142.47670, 190d);
    public static final Place NISEKO = new Place("二世谷·滑雪场", 42.86190, 140.70400, 280d);
    public static final Place LAKE_TOYA = new Place("洞爷湖", 42.60200, 140.83600, 84d);
    public static final Place KUSHIRO = new Place("钏路·币舞桥", 42.98400, 144.37500, 5d);
    public static final Place WAKKANAI = new Place("稚内·宗谷岬", 45.52250, 141.93650, 12d);

    /** 顺序即设置页下拉顺序。 */
    public static final Place[] PRESETS = {
            SAPPORO, SAPPORO_STATION, OTARU, HAKODATE, ASAHIKAWA,
            FURANO, NISEKO, LAKE_TOYA, KUSHIRO, WAKKANAI
    };

    public static Place byIndex(int i) {
        if (i < 0 || i >= PRESETS.length) return SAPPORO;
        return PRESETS[i];
    }

    public static int indexOfName(String name) {
        if (name == null) return 0;
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i].name.equals(name)) return i;
        }
        return 0;
    }

    private Places() {
    }
}
