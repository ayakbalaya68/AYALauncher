package com.aya.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import java.util.ArrayList;
import java.util.List;

final class Prefs {
    final SharedPreferences sp;

    Prefs(Context c) { sp = c.getSharedPreferences("aya_launcher", Context.MODE_PRIVATE); }

    int i(String k, int d) {
        try { return sp.getInt(k, d); } catch (ClassCastException e) { return d; }
    }
    String s(String k) { return sp.getString(k, null); }
    void put(String k, int v) { sp.edit().putInt(k, v).apply(); }
    void put(String k, String v) { sp.edit().putString(k, v).apply(); }

    List<String> list(String k) {
        ArrayList<String> o = new ArrayList<>();
        String v = sp.getString(k, "");
        if (v != null && !v.isEmpty()) for (String x : v.split("\n")) if (!x.isEmpty()) o.add(x);
        return o;
    }

    void putList(String k, List<String> l) { put(k, TextUtils.join("\n", l)); }
}
