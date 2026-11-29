package com.aya.launcher;

import android.content.ComponentName;

/** Ana ekranda gösterilen bir öğe: uygulama, TV girişi veya "Tüm uygulamalar" karosu. */
final class App {
    static final int APP = 0, INPUT = 1, ALL = 2;
    final int type;
    final String key, label, pkg, cls, id;
    final ComponentName cn;

    private App(int t, String key, String label, String pkg, String cls, String id) {
        this.type = t; this.key = key; this.label = label; this.pkg = pkg; this.cls = cls; this.id = id;
        this.cn = (pkg != null && cls != null) ? new ComponentName(pkg, cls) : null;
    }

    static App app(String pkg, String cls, String label) { return new App(APP, pkg, label, pkg, cls, null); }
    static App input(String id, String label) { return new App(INPUT, "in:" + id, label, null, null, id); }
    static App all(String label) { return new App(ALL, "*all", label, null, null, null); }
}
