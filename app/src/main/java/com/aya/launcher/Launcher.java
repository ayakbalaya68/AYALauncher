package com.aya.launcher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.InputStream;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Launcher extends Activity {
    private static final int MATCH = -1, WRAP = -2;
    private static final String[] POPULAR = {
            "com.google.android.youtube.tv", "com.netflix.ninja", "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus", "com.spotify.tv.android", "com.plexapp.android", "org.xbmc.kodi",
            "com.android.vending", "com.android.tv.settings", "com.android.settings"};
    private static final int FAV_DEFAULT = 4;     // ilk kurulumda en çok 4 favori; sonrasını kullanıcı ekler/çıkarır
    private static final int WP_DEF = 4;          // varsayılan duvar kağıdı: internet kaynağı
    private static final String NET_DEF = "https://picsum.photos/1920/1080?random=1";
    private static final int[] IDLE_MS = {0, 15000, 30000, 60000};
    private static final int[] SLIDE_MS = {30000, 60000, 120000, 300000};
    private static final int GLASS = 0xC9151B29, GLASS_EDGE = 0x35FFFFFF;   // yarı saydam panel zemini ve kenarı
    private static final int RQ_PHOTO = 13, RQ_PERM = 7;

    private static boolean handlerSet;
    private boolean crashMode;
    private Prefs p;
    private Icons icons;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final ExecutorService wx = Executors.newSingleThreadExecutor();

    private FrameLayout root, content, drawer, panelHost;
    private Confetti confetti;
    private Pill pGear;
    private int upCount;      // ayarlar simgesindeyken art arda ▲ sayısı (gizli konfeti)
    private long upLast;
    private LinearLayout home, clockBox, pillRow, rowsBox, grid;
    private FlowLayout favRow;
    private TextView clockT, clockD, barTime, barDate;
    private LinearLayout barClock;
    private Pill pTv;
    private ScrollView gridScroll;
    private WallView wall;
    private Pill pNet, pApps;

    private List<App> apps = new ArrayList<>(), inputs = new ArrayList<>();
    private final Map<String, App> byKey = new HashMap<>();
    private final Map<String, TileView> dTiles = new HashMap<>();
    private String curSig = "";
    private boolean drawerOpen, panelOpen, idle, destroyed, resumed, dirty, forceRebuild;
    private String moveKey;
    private TileView moveTile;
    private int gridCols = 3;
    private static final int FAV_COLS = 6;   // favorilerde satır başına kart
    private TvInputManager tvm;
    private TvInputManager.TvInputCallback tvCb;
    private final Runnable reloadInR = this::reloadInputs;
    private Runnable panelBack;
    private View lastFocus;
    private String lastFavKey;
    private int sFocus, netType = 1, sw, sh;
    private int bw, bh, icoD;   // karo boyutları (dp), ekran genişliğine göre
    private volatile List<Uri> slides;
    private int slideIdx = -1;
    private volatile List<String> netList;   // internet kaynağından alınan görsel adresleri (yalnızca bellekte)
    private volatile String netSrc;
    private int netIdx = -1;
    private ConnectivityManager cm;
    private final ExecutorService upx = Executors.newSingleThreadExecutor();   // GitHub güncelleme denetimi / indirme
    private Row updRow;
    private ConnectivityManager.NetworkCallback ncb;

    // ───────────────────────────── yaşam döngüsü ─────────────────────────────

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.D = getResources().getDisplayMetrics().density;
        sw = getResources().getDisplayMetrics().widthPixels;
        sh = getResources().getDisplayMetrics().heightPixels;
        if (checkCrash()) return;
        p = new Prefs(this);
        // Satıra tam 5 afiş sığsın: (ekran dp - 2x48 kenar boşluğu) / 5 - karo çevresi (2x14)
        float wdp = sw / Ui.D;
        bw = Math.max(90, (int) (((wdp - 96f) / 5f - 28f) * .9f));
        bh = Math.round(bw * 9f / 16f);
        icoD = Math.round(bw * .62f);
        lastFavKey = p.s("last_fav_focus");
        Ui.accent = Ui.ACC[Math.abs(p.i("acc", 2)) % Ui.ACC.length];
        icons = new Icons(this);
        buildUi();
        loadCached();
        seedFavs();
        buildHome();
        wall.setPreset(p.i("wpg", 0));
        wall.setDim(p.i("dim", 2) / 10f);
        wall.setBlur(new int[]{0, 3, 6, 10, 15, 20}[Math.min(5, Math.max(0, p.i("wpblur", 0)))]);
        wall.setTransitions(p.i("wptrans", 1) != 0);
        applyWallpaper();
        reload();

        IntentFilter pkgFilter = filterOf(Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED,
                Intent.ACTION_PACKAGE_REPLACED, Intent.ACTION_PACKAGE_CHANGED);
        pkgFilter.addDataScheme("package");
        registerReceiver(pkgR, pkgFilter);
        focusFirst();
    }

    /** Önceki çökme varsa ekranda gösterir (true döner). Yoksa çökme kaydediciyi kurar. */
    private boolean checkCrash() {
        final File cf = new File(getFilesDir(), "crash.txt");
        if (!handlerSet) {
            handlerSet = true;
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
                try {
                    StringWriter w = new StringWriter();
                    e.printStackTrace(new PrintWriter(w));
                    try (FileOutputStream o = new FileOutputStream(cf)) { o.write(w.toString().getBytes("UTF-8")); }
                } catch (Throwable ignored) { }
                if (prev != null) prev.uncaughtException(t, e);
            });
        }
        if (!cf.exists()) return false;
        String txt = "?";
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            try (InputStream in = new java.io.FileInputStream(cf)) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            }
            txt = new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable ignored) { }
        cf.delete();
        if (txt.length() > 3500) txt = txt.substring(0, 3500);
        crashMode = true;
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        sv.setFocusable(true);
        sv.setPadding(Ui.dp(40), Ui.dp(30), Ui.dp(40), Ui.dp(30));
        TextView t = new TextView(this);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        t.setTypeface(Typeface.MONOSPACE);
        t.setText("CRASH LOG  (OK / Back = continue)\n\n" + txt);
        sv.addView(t);
        setContentView(sv);
        sv.requestFocus();
        return true;
    }

    @Override protected void onResume() {
        super.onResume();
        if (crashMode) return;
        resumed = true;
        registerReceiver(timeR, filterOf(Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED));
        tick();
        netStart();
        tvStart();
        if (dirty) { dirty = false; reload(); }
        restoreHomeFocus(false);
        scheduleSlide();
        armIdle();
        Updater.listener = () -> ui.post(this::updateUi);
        upx.execute(() -> {
            if (Updater.checkIfDue(this)) ui.post(() -> {
                if (!destroyed) toast(getString(R.string.upd_found, Updater.latest));
            });
            ui.post(this::updateUi);
        });
    }

    @Override protected void onPause() {
        if (crashMode) { super.onPause(); return; }
        resumed = false;
        try { unregisterReceiver(timeR); } catch (Exception ignored) { }
        netStop();
        tvStop();
        ui.removeCallbacks(slideR);
        ui.removeCallbacks(idleR);
        if (confetti != null) confetti.stop();
        if (lastFavKey != null) p.put("last_fav_focus", lastFavKey);   // her odak değişiminde değil, yalnızca burada yaz
        if (idle) setIdle(false);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (crashMode) { super.onDestroy(); return; }
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        if (scrollA != null) scrollA.cancel();
        try { unregisterReceiver(pkgR); } catch (Exception ignored) { }
        icons.shutdown();
        bg.shutdownNow();
        wx.shutdownNow();
        upx.shutdownNow();
        Updater.listener = null;
        super.onDestroy();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (crashMode) return;
        if (idle) setIdle(false);
        endMove();
        if (panelOpen) closePanel();
        if (drawerOpen) dismissDrawer();
        restoreHomeFocus(true);   // HOME ile dönüşte ilk karta atlamak yerine son favori kart
        armIdle();
    }

    private void rememberFav(View v) {
        if (v instanceof TileView && v.getParent() == favRow) lastFavKey = ((TileView) v).app.key;
    }

    /** Ana ekrana dönünce son favori karta odaklanır; yoksa ilk karta (force: odak doluysa bile). */
    private void restoreHomeFocus(boolean force) {
        ui.post(() -> {
            if (panelOpen || drawerOpen || (!force && !resumed)) return;
            if (lastFavKey != null && focusKey(lastFavKey)) return;
            if (force || getCurrentFocus() == null) focusFirst();
        });
    }

    @Override public void onUserInteraction() { if (crashMode) return; if (idle) setIdle(false); armIdle(); }

    private final BroadcastReceiver timeR = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { tick(); }
    };
    private final Runnable reloadR = this::reload;
    private final Runnable hideTopBarR = () -> {
        if (!idle && p != null && p.i("bar_hide_focus", 0) != 0 && !topBarHasFocus()) {
            if (pillRow != null) pillRow.animate().alpha(.22f).setDuration(220).start();
            if (barClock != null) barClock.animate().alpha(.22f).setDuration(220).start();
        }
    };
    private final BroadcastReceiver pkgR = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            icons.clear();
            forceRebuild = true;
            if (resumed) { ui.removeCallbacks(reloadR); ui.postDelayed(reloadR, 500); } else dirty = true;
        }
    };

    // ───────────────────────────── arayüz iskeleti ─────────────────────────────

    private static LinearLayout.LayoutParams ll(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    private static LinearLayout.LayoutParams ll(int w, int h, float wt) { return new LinearLayout.LayoutParams(w, h, wt); }
    private static FrameLayout.LayoutParams fl(int w, int h) { return new FrameLayout.LayoutParams(w, h); }

    private TextView tv(String s, float sp, boolean light) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp);
        t.setTypeface(Typeface.create(light ? "sans-serif-light" : "sans-serif-medium", Typeface.NORMAL));
        t.setShadowLayer(Ui.dp(6), 0, Ui.dp(2), 0x80000000);
        t.setIncludeFontPadding(false);
        return t;
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setClipChildren(false);
        wall = new WallView(this);
        root.addView(wall, fl(MATCH, MATCH));
        content = new FrameLayout(this);
        content.setClipChildren(false);
        root.addView(content, fl(MATCH, MATCH));
        root.addView(new GlassView(this, root), fl(MATCH, MATCH));   // kartlar arasında kayan cam plaka: içeriğin üstünde, panellerin altında

        home = new LinearLayout(this);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setClipChildren(false);
        content.addView(home, fl(MATCH, MATCH));

        // Matinee tarzı üst çubuk: solda saat+tarih cam kapsülü, sağda yuvarlak cam düğmeler; büyük saat altında.
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(Ui.dp(48), Ui.dp(24), Ui.dp(48), 0);
        top.setClipChildren(false);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);

        barClock = new LinearLayout(this);
        barClock.setOrientation(LinearLayout.HORIZONTAL);
        barClock.setGravity(Gravity.CENTER_VERTICAL);
        barClock.setBackground(Ui.glass(Ui.dp(21)));
        barClock.setPadding(Ui.dp(19), 0, Ui.dp(19), 0);
        barClock.setFocusable(false);
        barTime = new TextView(this);
        barTime.setTextColor(0xFFF7F8FC);
        barTime.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(25));
        barTime.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        barTime.setLetterSpacing(-.01f);
        barTime.setIncludeFontPadding(false);
        barDate = new TextView(this);
        barDate.setTextColor(0xB3F4F5FA);
        barDate.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(15));
        barDate.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        barDate.setIncludeFontPadding(false);
        barDate.setSingleLine(true);
        barClock.addView(barTime, ll(WRAP, WRAP));
        LinearLayout.LayoutParams dlp = ll(WRAP, WRAP);
        dlp.leftMargin = Ui.dp(12);
        barClock.addView(barDate, dlp);
        bar.addView(barClock, ll(WRAP, Ui.dp(42)));
        bar.addView(new View(this), ll(0, 1, 1f));

        pillRow = new LinearLayout(this);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        pillRow.setGravity(Gravity.CENTER_VERTICAL);
        pillRow.setClipChildren(false);
        pApps = addPill(Pill.APPS, getString(R.string.all_apps));
        pApps.setOnClickListener(v -> openDrawer());
        pTv = addPill(Pill.TV, getString(R.string.inputs));
        pTv.setOnClickListener(v -> showInputsPopup(pTv));
        pNet = addPill(Pill.WIFI, "Network");
        pNet.setOnClickListener(v -> startSafe(new Intent(Settings.ACTION_WIFI_SETTINGS), R.string.t_settings));
        Pill gear = addPill(Pill.GEAR, getString(R.string.settings));
        pGear = gear;
        gear.setOnClickListener(v -> openSettings(0));
        gear.setOnLongClickListener(v -> { startSafe(new Intent(Settings.ACTION_SETTINGS), R.string.t_settings); return true; });
        bar.addView(pillRow, ll(WRAP, WRAP));
        top.addView(bar, ll(MATCH, WRAP));

        clockBox = new LinearLayout(this);
        clockBox.setOrientation(LinearLayout.VERTICAL);
        clockT = tv("", 58, true);
        clockD = tv("", 17, false);
        clockD.setAlpha(.8f);
        clockBox.addView(clockT, ll(WRAP, WRAP));
        clockBox.addView(clockD, ll(WRAP, WRAP));
        LinearLayout.LayoutParams cbl = ll(WRAP, WRAP);
        cbl.topMargin = Ui.dp(10);
        top.addView(clockBox, cbl);
        refreshTopBar();
        home.addView(top, ll(MATCH, WRAP));

        home.addView(new View(this), ll(MATCH, 0, 1f));
        rowsBox = new LinearLayout(this);
        rowsBox.setOrientation(LinearLayout.VERTICAL);
        rowsBox.setClipChildren(false);
        rowsBox.setPadding(0, 0, 0, Ui.dp(18));
        home.addView(rowsBox, ll(MATCH, WRAP));

        buildDrawer();

        panelHost = new FrameLayout(this);
        panelHost.setVisibility(View.GONE);
        panelHost.setClickable(true);
        panelHost.setOnClickListener(v -> goBack());
        root.addView(panelHost, fl(MATCH, MATCH));

        confetti = new Confetti(this);                    // en üst katman: paneller ve çekmecenin de üstünde
        root.addView(confetti, fl(MATCH, MATCH));

        setContentView(root);
        getWindow().setBackgroundDrawable(null);
    }

    private Pill addPill(int type, String desc) {
        Pill pl = new Pill(this, type, desc);
        pl.setOnFocusChangeListener((v, has) -> {
            if (has) {
                recede(v);
                ui.removeCallbacks(hideTopBarR);
                if (pillRow != null) pillRow.animate().alpha(1f).setDuration(150).start();
                if (barClock != null) barClock.animate().alpha(1f).setDuration(150).start();
            } else {
                ui.removeCallbacks(hideTopBarR);
                ui.postDelayed(hideTopBarR, 650);
            }
        });
        LinearLayout.LayoutParams lp = ll(WRAP, WRAP);
        lp.leftMargin = Ui.dp(6);
        pillRow.addView(pl, lp);
        return pl;
    }

    private void buildDrawer() {
        drawer = new FrameLayout(this);
        drawer.setVisibility(View.GONE);
        drawer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xF2090D18, 0xFA05070D}));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        drawer.addView(col, fl(MATCH, MATCH));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(48), Ui.dp(26), Ui.dp(48), Ui.dp(6));
        head.addView(tv(getString(R.string.all_apps), 30, true), ll(0, WRAP, 1f));

        col.addView(head, ll(MATCH, WRAP));

        gridScroll = new ScrollView(this);
        gridScroll.setVerticalScrollBarEnabled(false);
        gridScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        gridScroll.setClipToPadding(false);
        gridScroll.setPadding(Ui.dp(34), Ui.dp(10), Ui.dp(34), Ui.dp(36));
        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        gridScroll.addView(grid, fl(MATCH, WRAP));
        col.addView(gridScroll, ll(MATCH, 0, 1f));
        content.addView(drawer, fl(MATCH, MATCH));
    }

    // ───────────────────────────── uygulama listesi ─────────────────────────────

    private void loadCached() {
        String c = p.s("cache");
        if (c == null || c.isEmpty()) return;
        List<App> l = new ArrayList<>();
        for (String line : c.split("\n")) {
            String[] x = line.split("\t");
            if (x.length == 3) l.add(App.app(x[0], x[1], x[2]));
        }
        setApps(l, new ArrayList<App>());
        curSig = sig(l, inputs);
    }

    private void setApps(List<App> a, List<App> in) {
        apps = a;
        inputs = in;
        byKey.clear();
        for (App x : a) byKey.put(x.key, x);
        for (App x : in) byKey.put(x.key, x);
    }

    private static String sig(List<App> a, List<App> in) {
        StringBuilder sb = new StringBuilder();
        for (App x : a) sb.append(x.key).append('\t').append(x.label).append('\n');
        for (App x : in) sb.append(x.key).append('\t').append(x.label).append('\n');
        return sb.toString();
    }

    private void reload() {
        if (destroyed) return;
        try {
            bg.execute(() -> {
                final List<App> a = queryApps();
                final List<App> in = queryInputs();
                ui.post(() -> { if (!destroyed) applyApps(a, in); });
            });
        } catch (Exception ignored) { }
    }

    private void applyApps(List<App> a, List<App> in) {
        if (a.isEmpty()) return;
        String s = sig(a, in);
        boolean ch = !s.equals(curSig) || forceRebuild;
        forceRebuild = false;
        curSig = s;
        setApps(a, in);
        StringBuilder sb = new StringBuilder();
        for (App x : a) sb.append(x.pkg).append('\t').append(x.cls).append('\t').append(x.label.replace('\t', ' ').replace('\n', ' ')).append('\n');
        p.put("cache", sb.toString());
        seedFavs();
        if (ch) {
            endMove();
            dTiles.clear();
            buildHome();
            if (drawerOpen) layoutGrid();
        }
    }

    private static IntentFilter filterOf(String... actions) {
        IntentFilter fl = new IntentFilter();
        for (String act : actions) fl.addAction(act);
        return fl;
    }

    private static void fire(Runnable r) { if (r != null) r.run(); }

    private List<App> queryApps() {
        PackageManager pm = getPackageManager();
        boolean tv = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK);
        String[] cats = tv
                ? new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}
                : new String[]{Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER};
        LinkedHashMap<String, App> m = new LinkedHashMap<>();
        for (String c : cats) {
            List<ResolveInfo> l = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(c), 0);
            for (ResolveInfo ri : l) {
                if (ri.activityInfo == null) continue;
                final String pk = ri.activityInfo.packageName, cls = ri.activityInfo.name;
                if (pk == null || cls == null || m.containsKey(pk) || pk.equals(getPackageName())) continue;
                CharSequence title = ri.loadLabel(pm);
                m.put(pk, App.app(pk, cls, title != null ? title.toString() : pk));
            }
        }
        List<App> out = new ArrayList<>(m.values());
        final Collator co = Collator.getInstance();
        Collections.sort(out, (x, y) -> co.compare(x.label, y.label));
        return out;
    }

    // ── TV girişleri: canlı izleme ──
    private void tvStart() {
        try {
            tvm = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
            if (tvm == null) return;
            if (tvCb == null) {
                tvCb = new TvInputManager.TvInputCallback() {
                    @Override public void onInputAdded(String id) { tvChanged(); }
                    @Override public void onInputRemoved(String id) { tvChanged(); }
                    @Override public void onInputUpdated(String id) { tvChanged(); }
                    @Override public void onTvInputInfoUpdated(TvInputInfo info) { tvChanged(); }
                };
            }
            tvm.registerCallback(tvCb, ui);
        } catch (Throwable ignored) { }
        reloadInputs();
    }

    private void tvStop() {
        ui.removeCallbacks(reloadInR);
        try { if (tvm != null && tvCb != null) tvm.unregisterCallback(tvCb); } catch (Throwable ignored) { }
    }

    private void tvChanged() {
        ui.removeCallbacks(reloadInR);
        ui.postDelayed(reloadInR, 400);
    }

    private void reloadInputs() {
        if (destroyed) return;
        try {
            bg.execute(() -> {
                final List<App> in = queryInputs();
                ui.post(() -> { if (!destroyed) applyInputs(in); });
            });
        } catch (Exception ignored) { }
    }

    private void applyInputs(List<App> in) {
        if (sig(new ArrayList<App>(), in).equals(sig(new ArrayList<App>(), inputs))) return;
        for (App x : inputs) byKey.remove(x.key);
        inputs = in;
        for (App x : in) byKey.put(x.key, x);
        curSig = sig(apps, inputs);
        buildHome();
    }

    private List<App> queryInputs() {
        List<App> vis = new ArrayList<>(), all = new ArrayList<>();
        try {
            TvInputManager t = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
            if (t == null) return vis;
            List<TvInputInfo> l = t.getTvInputList();
            if (l == null) return vis;
            for (TvInputInfo i : l) {
                try {
                    if (i == null || !i.isPassthroughInput()) continue;
                    App a = App.input(i.getId(), inLabel(i));
                    all.add(a);
                    boolean hidden = false;
                    try { hidden = i.isHidden(this); } catch (Throwable ignored) { }
                    if (!hidden) vis.add(a);
                } catch (Throwable ignored) { }
            }
        } catch (Throwable x) { return new ArrayList<>(); }
        // Üretici tüm girişleri "gizli" işaretlediyse satır boş kalmasın
        return vis.isEmpty() ? all : vis;
    }

    private String inLabel(TvInputInfo i) {
        try { CharSequence c = i.loadCustomLabel(this); if (c != null && c.length() > 0) return c.toString(); } catch (Throwable ignored) { }
        try { CharSequence c = i.loadLabel(this); if (c != null && c.length() > 0) return c.toString(); } catch (Throwable ignored) { }
        return "HDMI";
    }

    private void seedFavs() {
        if (p.s("fav") != null || apps.isEmpty()) return;
        List<String> f = new ArrayList<>();
        for (String k : POPULAR) if (byKey.containsKey(k) && f.size() < FAV_DEFAULT) f.add(k);
        for (App a : apps) { if (f.size() >= FAV_DEFAULT) break; if (!f.contains(a.key)) f.add(a.key); }
        p.putList("fav", f);
    }

    private Set<String> hid() { return new HashSet<>(p.list("hid")); }

    private List<App> favApps() {
        List<App> o = new ArrayList<>();
        Set<String> h = hid();
        for (String k : p.list("fav")) { App a = byKey.get(k); if (a != null && !h.contains(k)) o.add(a); }
        return o;
    }

    // ───────────────────────────── ana ekran ─────────────────────────────

    private TileView tile(final App a, int kind, boolean always, int cell, int dw, int dh) {
        TileView t = new TileView(this, a, kind, always, cell, dw, dh);
        t.setOnClickListener(v -> onTile(a, v));
        t.setOnLongClickListener(v -> {
            if (a.type == App.ALL) return false;
            openMenu(a, v);
            return true;
        });
        t.setOnFocusChangeListener(focusL);
        icons.bind(t);
        return t;
    }

    /** Favoriler'de odaklanan kartı öne çıkarır, son odağı hatırlar; ekran dışına çıkan kartı yumuşakça geri getirir. */
    private final View.OnFocusChangeListener focusL = (v, has) -> {
        if (has && v instanceof TileView) {
            recede(v);
            rememberFav(v);
            scrollIntoViewSmooth(v);
        }
    };

    private ValueAnimator scrollA;

    /** Yumuşak kaydırma: odak, yatayda favoriler satırını kartı ortaya getirerek,
     *  dikeyde çekmece ızgarasını yavaşlayan eğriyle kaydırarak takip eder. */
    private void scrollIntoViewSmooth(View v) {
        View par = (View) v.getParent();
        if (par instanceof HorizontalScrollView) {
            final HorizontalScrollView h = (HorizontalScrollView) par;
            int target = Math.max(0, par.getLeft() + v.getLeft() + v.getWidth() / 2 - h.getWidth() / 2);
            if (target != h.getScrollX()) {
                if (scrollA != null) scrollA.cancel();
                scrollA = ValueAnimator.ofInt(h.getScrollX(), target);
                scrollA.setDuration(300);
                scrollA.setInterpolator(new DecelerateInterpolator());
                scrollA.addUpdateListener(a -> h.scrollTo((Integer) a.getAnimatedValue(), 0));
                scrollA.start();
            }
            return;
        }
        ScrollView sv = null;
        for (View x = par; x != null; x = (x.getParent() instanceof View) ? (View) x.getParent() : null)
            if (x instanceof ScrollView) { sv = (ScrollView) x; break; }
        if (sv == null) return;
        int y = 0;
        for (View x = v; x != null && x != sv; x = (x.getParent() instanceof View) ? (View) x.getParent() : null) y += x.getTop();
        int top = y - Ui.dp(14), bottom = y + v.getHeight() + Ui.dp(14);
        int target = -1;
        if (top < sv.getScrollY()) target = top;
        else if (bottom > sv.getScrollY() + sv.getHeight()) target = bottom - sv.getHeight();
        if (target < 0) return;
        int max = sv.getChildAt(0) != null ? Math.max(0, sv.getChildAt(0).getHeight() - sv.getHeight()) : 0;
        target = Math.max(0, Math.min(target, max));
        if (target == sv.getScrollY()) return;
        final ScrollView s = sv;
        if (scrollA != null) scrollA.cancel();
        scrollA = ValueAnimator.ofInt(s.getScrollY(), target);
        scrollA.setDuration(300);
        scrollA.setInterpolator(new DecelerateInterpolator());
        scrollA.addUpdateListener(a -> s.scrollTo(0, (Integer) a.getAnimatedValue()));
        scrollA.start();
    }

    /** Favoriler satırında odaktaki kart öne çıkar; diğerleri hafif küçülüp soluklaşır. Odak başka yerdeyse hepsi normale döner. */
    private void recede(View v) {
        if (favRow == null) return;
        boolean inFav = v.getParent() == favRow;
        for (int i = 0; i < favRow.getChildCount(); i++) {
            View c = favRow.getChildAt(i);
            if (c instanceof TileView) {
                TileView tile = (TileView) c;
                tile.setCrispRecede(p.i("favicons", 0) == 0);
                tile.setRecede(inFav && c != v ? 1f : 0f);
            }
        }
    }

    /**
     * Favoriler. Ayar "favrows": 0 = orijinal (tek satır, sınırsız kart, ekrana sığmazsa yana kayar);
     * 1-3 = satır başına 6 kart, o kadar satır (6 / 12 / 18 kart). Satırlar soldan sağa dolar, 7. kart ikinci satırın
     * ilk hücresine gelir; kart boyutu ayara göre sabittir. Ayar favori sayısından küçükse yalnızca ilk 6 / 12 / 18 favori
     * gösterilir, kalanlar silinmez: satır sayısı artırılınca geri gelirler.
     */
    private FlowLayout addFavRow(String title, List<App> list) {
        if (title != null) {
            TextView h = tv(title.toUpperCase(Locale.getDefault()), 12, false);
            h.setLetterSpacing(.14f);
            h.setAlpha(.75f);
            LinearLayout.LayoutParams hp = ll(WRAP, WRAP);
            hp.leftMargin = Ui.dp(48);
            hp.topMargin = Ui.dp(6);
            rowsBox.addView(h, hp);
        }
        int n = list.size(), pref = p.i("favrows", 0);
        FlowLayout flow = new FlowLayout(this);
        if (pref == 0) {
            flow.cols = Math.max(1, n);
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
            hs.setClipToPadding(false);
            hs.setPadding(Ui.dp(34), 0, Ui.dp(34), 0);
            hs.setFillViewport(true);                       // kartlar ekrana sığıyorsa ortala; sığmıyorsa soldan başlayıp kaydır
            for (App a : list) flow.addView(tile(a, TileView.BANNER, false, 0, bw, bh));
            hs.addView(flow, fl(WRAP, WRAP));
            rowsBox.addView(hs, ll(MATCH, WRAP));
            return flow;
        }
        if (n > pref * FAV_COLS) list = list.subList(0, pref * FAV_COLS);
        float wdp = sw / Ui.D, availH = sh / Ui.D - (title != null ? 230f : 200f) - (p.i("clock", 2) != 2 ? 40f : 0f);   // üst çubuk, alt boşluk, odak büyümesi payı
        int rows = pref;
        int byWidth = (int) (((wdp - 68f) / FAV_COLS - 28f) * .9f);
        int byHeight = (int) ((availH / rows - 46f) * 16f / 9f);                      // karo yüksekliği: afiş + etiket alanı (46dp)
        int dw = Math.max(56, Math.min(bw, Math.min(byWidth, byHeight))), dh = Math.round(dw * 9f / 16f);
        flow.cols = FAV_COLS;
        for (App a : list) flow.addView(tile(a, TileView.BANNER, false, 0, dw, dh));
        rowsBox.addView(flow, ll(MATCH, WRAP));
        return flow;
    }

    private void buildHome() {
        String fk = lastFavKey;
        View cf = getCurrentFocus();
        if (cf instanceof TileView && inside(cf, rowsBox)) {
            TileView focusedTile = (TileView) cf;
            if (focusedTile.getParent() == favRow) fk = focusedTile.app.key;
        }
        rowsBox.removeAllViews();

        List<App> favs = favApps();
        List<App> row = new ArrayList<>(favs);
        String ft = p.i("showfav", 0) != 0 ? getString(R.string.favorites) : null;
        favRow = addFavRow(ft, row);
        for (int i = 0; i < favRow.getChildCount(); i++) ((TileView) favRow.getChildAt(i)).pulse = true;

        if (!panelOpen && !drawerOpen) {
            if (fk != null && focusKey(fk)) return;
            if (cf != null && inside(cf, rowsBox)) focusFirst();
        }
    }

    private static boolean inside(View v, View anc) {
        for (View x = v; x != null; x = (x.getParent() instanceof View) ? (View) x.getParent() : null) if (x == anc) return true;
        return false;
    }

    private boolean focusKey(String key) {
        if (favRow == null) return false;
        for (int i = 0; i < favRow.getChildCount(); i++) {
            TileView t = (TileView) favRow.getChildAt(i);
            if (t.app.key.equals(key)) { t.requestFocusFromTouch(); return true; }
        }
        return false;
    }

    private static boolean isArrow(int c) {
        return c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN
                || c == KeyEvent.KEYCODE_DPAD_LEFT || c == KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && !crashMode && !panelOpen && getCurrentFocus() == null) focusFirst();
    }

    private void focusFirst() {
        View v = null;
        if (drawerOpen) v = firstGridTile();
        else if (favRow != null && favRow.getChildCount() > 0) v = favRow.getChildAt(0);
        else v = pApps;
        if (v != null) v.requestFocusFromTouch();
    }

    private View firstGridTile() {
        if (grid.getChildCount() == 0) return null;
        View r = grid.getChildAt(0);
        return (r instanceof ViewGroup && ((ViewGroup) r).getChildCount() > 0) ? ((ViewGroup) r).getChildAt(0) : null;
    }

    private void restoreFocus() {
        View f = lastFocus;
        if (f != null && f.isAttachedToWindow() && f.getVisibility() == View.VISIBLE) f.requestFocusFromTouch();
        else focusFirst();
    }

    private void onTile(App a, View v) {
        if (a.type == App.ALL) { openDrawer(); return; }
        launch(a, v);
    }

    private void launch(App a, View v) {
        rememberFav(v);
        Bundle o = null;
        if (v != null && v.getWidth() > 0) {
            try { o = ActivityOptions.makeScaleUpAnimation(v, 0, 0, v.getWidth(), v.getHeight()).toBundle(); } catch (Exception ignored) { }
        }
        try {
            if (a.type == App.INPUT) {
                Uri u = TvContract.buildChannelUriForPassthroughInput(a.id);
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), o);
                } catch (Exception e1) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Exception e2) { toast(R.string.t_no_input); }
                }
                return;
            }
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.cn);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i, o);
        } catch (Exception e) {
            toast(R.string.t_unavailable);
        }
    }

    // ───────────────────────────── çekmece ─────────────────────────────

    private void layoutGrid() {
        for (int i = 0; i < grid.getChildCount(); i++) {
            View g = grid.getChildAt(i);
            if (g instanceof LinearLayout) ((LinearLayout) g).removeAllViews();
        }
        grid.removeAllViews();
        float wdp = sw / Ui.D;
        int cols = Math.max(3, (int) ((wdp - 68f) / (bw + 28f)));
        int cell = (int) ((wdp - 68f) / cols);          // hücreler satırı eşit doldurur
        Set<String> h = hid();
        LinearLayout row = null;
        int n = 0;
        gridCols = cols;
        for (App a : ordered(apps)) {
            if (h.contains(a.key)) continue;
            TileView t = dTiles.get(a.key);
            if (t == null) { t = tile(a, TileView.BANNER, false, cell, bw, bh); dTiles.put(a.key, t); }
            if (n % cols == 0) {
                row = new LinearLayout(this);
                row.setClipChildren(false);
                grid.addView(row, ll(WRAP, WRAP));
            }
            row.addView(t);
            n++;
        }
        if (n == 0) {
            TextView e = tv(getString(R.string.no_results), 18, false);
            e.setAlpha(.6f);
            e.setPadding(Ui.dp(14), Ui.dp(20), 0, 0);
            grid.addView(e);
        }
    }

    private void openDrawer() {
        if (drawerOpen) return;
        lastFocus = getCurrentFocus();
        drawerOpen = true;
        home.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        layoutGrid();
        gridScroll.scrollTo(0, 0);
        drawer.setAlpha(0f);
        drawer.setTranslationY(Ui.dp(36));
        drawer.setVisibility(View.VISIBLE);
        drawer.animate().alpha(1f).translationY(0).setDuration(210).setInterpolator(new DecelerateInterpolator()).start();
        View t = firstGridTile();
        if (t != null) t.requestFocusFromTouch();
    }

    private void dismissDrawer() {
        if (!drawerOpen) return;
        drawerOpen = false;
        endMove();
        home.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        drawer.animate().alpha(0f).translationY(Ui.dp(36)).setDuration(160).withEndAction(() -> {
            if (!drawerOpen) { drawer.setVisibility(View.GONE); grid.removeAllViews(); dTiles.clear(); }
        }).start();
        restoreFocus();
    }

    // ───────────────────────────── paneller (ayarlar / menüler) ─────────────────────────────

    private void showPanel(String title, List<Row> rows, boolean center, Runnable back, int focusIdx) {
        if (!panelOpen) lastFocus = getCurrentFocus();
        panelOpen = true;
        panelBack = back;
        panelHost.removeAllViews();
        panelHost.setBackgroundColor(center ? 0xA6000000 : 0x73000000);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        // Koyu cam panel: üstten alta hafif degrade, ince parlak kenar.
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xF7262433, 0xF8181722});
        bg.setCornerRadius(Ui.ps(28));
        bg.setStroke(Ui.dp(1), 0x40FFFFFF);
        box.setBackground(bg);
        box.setElevation(Ui.ps(24));
        box.setPadding(Ui.ps(16), Ui.ps(20), Ui.ps(16), Ui.ps(16));
        box.setClickable(true);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.ps(10), Ui.ps(2), Ui.ps(10), Ui.ps(12));
        View dot = new View(this);
        dot.setBackground(Ui.round(Ui.accent, Ui.ps(3), 0));
        LinearLayout.LayoutParams dlp = ll(Ui.ps(5), Ui.ps(20));
        dlp.rightMargin = Ui.ps(12);
        head.addView(dot, dlp);
        TextView t = tv(title, 15f, false);
        t.setShadowLayer(0, 0, 0, 0);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        t.setTextColor(0xFFF7F3FA);
        t.setLetterSpacing(.02f);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(t, ll(0, WRAP, 1f));
        box.addView(head, ll(MATCH, WRAP));
        View div = new View(this);
        div.setBackgroundColor(0x1FFFFFFF);
        LinearLayout.LayoutParams divLp = ll(MATCH, Math.max(1, Ui.dp(1)));
        divLp.setMargins(Ui.ps(8), 0, Ui.ps(8), Ui.ps(12));
        box.addView(div, divLp);
        ScrollView s = new ScrollView(this);
        s.setVerticalScrollBarEnabled(false);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (Row r : rows) {
            LinearLayout.LayoutParams rp = ll(MATCH, WRAP);
            rp.bottomMargin = Ui.ps(5);
            list.addView(r, rp);
        }
        s.addView(list, fl(MATCH, WRAP));
        int rowH = Ui.ps(50) + Ui.ps(5);
        int need = Math.max(Ui.ps(50), rows.size() * rowH);
        int avail = Math.max(Ui.ps(90), sh - Ui.dp(100) - Ui.ps(82));
        box.addView(s, ll(MATCH, Math.min(need, avail)));
        FrameLayout.LayoutParams lp = center ? fl(Ui.ps(400), WRAP) : fl(Ui.ps(450), WRAP);
        if (center) lp.gravity = Gravity.CENTER;
        else { lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL; lp.setMargins(0, Ui.dp(20), Ui.dp(32), Ui.dp(20)); }
        panelHost.addView(box, lp);
        if (panelHost.getVisibility() != View.VISIBLE) {
            panelHost.setAlpha(0f);
            panelHost.setVisibility(View.VISIBLE);
            panelHost.setTranslationY(Ui.ps(12));
            panelHost.setScaleX(0.97f);
            panelHost.setScaleY(0.97f);
            panelHost.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                    .setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
        }
        content.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (!rows.isEmpty()) rows.get(Math.max(0, Math.min(focusIdx, rows.size() - 1))).requestFocusFromTouch();
    }

    private void closePanel() {
        if (!panelOpen) return;
        panelOpen = false;
        panelBack = null;
        panelHost.animate().alpha(0f).translationY(Ui.ps(8)).scaleX(0.98f).scaleY(0.98f)
                .setDuration(190).setInterpolator(new DecelerateInterpolator()).withEndAction(() -> {
            if (!panelOpen) { panelHost.setVisibility(View.GONE); panelHost.removeAllViews(); }
        }).start();
        content.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        restoreFocus();
    }

    private void goBack() {
        if (panelOpen) { if (panelBack != null) panelBack.run(); else closePanel(); }
        else if (drawerOpen) dismissDrawer();
        else focusFirst();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { if (crashMode) recreate(); else goBack(); }

    private Row act(int res, Runnable r) { Row x = new Row(this, getString(res)); x.click = r; return x; }

    private Row sub(int res, String val, int idx, Runnable open) {
        Row x = new Row(this, getString(res));
        x.chev = true;
        x.value = val;
        x.click = () -> { sFocus = idx; open.run(); };
        return x;
    }

    private Row choice(int res, final String key, String[] nm, Runnable after) {
        return choice(res, key, 0, nm, after);
    }

    private Row choice(int res, final String key, final int def, String[] nm, Runnable after) {
        final Row x = new Row(this, getString(res));
        x.value = nm[Math.abs(p.i(key, def)) % nm.length];
        x.adj = d -> {
            int v = (p.i(key, def) + d + nm.length) % nm.length;
            p.put(key, v);
            x.value = nm[v];
            x.invalidate();
            fire(after);
        };
        return x;
    }

    private Row toggle(int res, final String key, int def, Runnable after) {
        final Row x = new Row(this, getString(res));
        x.sw = true;
        x.on = p.i(key, def) != 0;
        x.click = () -> {
            x.on = !x.on;
            p.put(key, x.on ? 1 : 0);
            x.invalidate();
            fire(after);
        };
        return x;
    }

    /** TV girişleri: favori kartlarına benzer yarı saydam, yumuşak açılan cam panel. */
    private void showInputsPopup(View anchor) {
        if (inputs == null || inputs.isEmpty()) {
            toast(R.string.t_no_inputs);
            return;
        }
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.ps(8), Ui.ps(8), Ui.ps(8), Ui.ps(8));
        list.setBackground(Ui.round(GLASS, Ui.ps(20), GLASS_EDGE));
        list.setElevation(Ui.ps(18));

        final PopupWindow popup = new PopupWindow(list, Ui.ps(250), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(Ui.round(0x00151B29, Ui.ps(20), 0x35FFFFFF));
        popup.setOutsideTouchable(true);
        popup.setClippingEnabled(true);
        popup.setElevation(Ui.ps(18));

        for (int i = 0; i < inputs.size(); i++) {
            final int index = i;
            TextView item = tv(inputs.get(i).label, 16f, false);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(Ui.ps(16), Ui.ps(13), Ui.ps(16), Ui.ps(13));
            item.setFocusable(true);
            item.setClickable(true);
            item.setBackground(Ui.round(0x24FFFFFF, Ui.ps(13), 0));
            item.setOnFocusChangeListener((v, focused) -> {
                v.setBackground(Ui.round(focused ? 0x554A90E2 : 0x24FFFFFF, Ui.ps(13), focused ? 0x665DA9FF : 0));
                v.animate().scaleX(focused ? 1.025f : 1f).scaleY(focused ? 1.025f : 1f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
            });
            item.setOnClickListener(v -> {
                popup.dismiss();
                if (index >= 0 && index < inputs.size()) launch(inputs.get(index), anchor);
            });
            list.addView(item, ll(MATCH, WRAP));
        }
        popup.setOnDismissListener(() -> restoreFocus());
        popup.setAnimationStyle(0);
        popup.showAsDropDown(anchor, 0, Ui.ps(8), Gravity.END);
        list.setAlpha(0f);
        list.setScaleX(.94f);
        list.setScaleY(.94f);
        list.setTranslationY(-Ui.ps(8));
        list.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
        if (list.getChildCount() > 0) list.getChildAt(0).requestFocus();
    }

    private void openSettings(int focus) {
        List<Row> rows = new ArrayList<>();
        // Sistem ayarları her zaman listenin en üstünde.
        rows.add(act(R.string.s_system, () -> startSafe(new Intent(Settings.ACTION_SETTINGS), R.string.t_settings)));
        rows.add(sub(R.string.s_clock, p.i("clock", 2) == 0 ? getString(R.string.clock_full) : p.i("clock", 2) == 1 ? getString(R.string.clock_time) : getString(R.string.clock_off), rows.size(), this::openClockSettings));
        rows.add(subLabel("Üst çubuk", "Saat, simgeler ve çerçeve", rows.size(), this::openTopBarSettings));
        rows.add(subLabel("Favoriler", "Satır sayısı, başlık ve boşta arayüz", rows.size(), this::openFavoritesSettings));
        final Row ac = new Row(this, getString(R.string.s_accent));
        ac.swatch = Ui.accent;
        ac.adj = d -> {
            int n = Ui.ACC.length, v = (p.i("acc", 2) + d + n) % n;
            p.put("acc", v);
            Ui.accent = Ui.ACC[v];
            ac.swatch = Ui.accent;
            Ui.inval(root);
        };
        rows.add(ac);
        rows.add(sub(R.string.s_wallpaper, "", rows.size(), this::openWallpaper));
        rows.add(sub(R.string.s_hidden, String.valueOf(hid().size()), rows.size(), this::openHidden));
        rows.add(sub(R.string.s_home, homeLabel(), rows.size(), this::openHomePicker));
        rows.add(subLabel("Otomatik başlatma", "Cihaz açılışı", rows.size(), this::openStartupSettings));
        updRow = new Row(this, getString(R.string.upd_title));
        updRow.click = this::onUpdateRow;
        rows.add(updRow);
        updateUi();
        showPanel(getString(R.string.settings), rows, false, null, focus);
    }

    private Row subLabel(String label, String value, int idx, Runnable open) {
        Row x = new Row(this, label);
        x.chev = true;
        x.value = value;
        x.click = () -> { sFocus = idx; open.run(); };
        return x;
    }

    // ── GitHub'dan kendini güncelleme (bkz. Updater) ──

    /** Ayarlar'daki güncelleme satırını ve dişli düğmedeki noktayı duruma göre yeniler. */
    private void updateUi() {
        if (destroyed) return;
        int st = Updater.state;
        boolean dot = st == Updater.AVAILABLE;
        if (pGear != null && pGear.badge != dot) { pGear.badge = dot; pGear.invalidate(); }
        if (updRow == null) return;
        String cur = Updater.installedName(this);
        switch (st) {
            case Updater.AVAILABLE: updRow.value = getString(R.string.upd_available, Updater.latest) + "  ●"; break;
            case Updater.DOWNLOADING: updRow.value = getString(R.string.upd_downloading, Updater.percent); break;
            case Updater.CONFIRMING: updRow.value = getString(R.string.upd_confirm); break;
            case Updater.FAILED: updRow.value = getString(R.string.upd_failed); break;
            case Updater.OFFLINE: updRow.value = getString(R.string.upd_offline); break;
            case Updater.UP_TO_DATE: updRow.value = getString(R.string.upd_current, cur); break;
            default: updRow.value = "v" + cur;
        }
        updRow.invalidate();
    }

    private void onUpdateRow() {
        int st = Updater.state;
        if (st == Updater.DOWNLOADING || st == Updater.CONFIRMING) return;
        boolean ready = st == Updater.AVAILABLE
                || (st == Updater.FAILED && Updater.latest != null && Updater.newer(Updater.latest, Updater.installedName(this)));
        if (ready) {
            if (!Updater.canInstall(this)) {
                // TV'ler çoğu zaman bu ekranı sunmaz; o zaman startSafe uyarı gösterir.
                toast(R.string.upd_need_perm);
                startSafe(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())), R.string.t_settings);
                return;
            }
            upx.execute(() -> Updater.install(this));
            return;
        }
        updRow.value = getString(R.string.upd_checking);
        updRow.invalidate();
        upx.execute(() -> { Updater.check(this); ui.post(this::updateUi); });
    }

    private void openClockSettings() {
        List<Row> rows = new ArrayList<>();
        rows.add(choice(R.string.s_clock, "clock", 2, new String[]{getString(R.string.clock_full), getString(R.string.clock_time), getString(R.string.clock_off)}, this::tick));
        showPanel(getString(R.string.s_clock), rows, false, () -> openSettings(sFocus), 0);
    }

    private void openStartupSettings() {
        List<Row> rows = new ArrayList<>();
        rows.add(toggleLabel("Cihaz başlarken aç", "boot_auto", 0, null));
        rows.add(subLabel("Açılacak uygulama", startupAppLabel(), rows.size(), this::openStartupAppPicker));
        rows.add(choiceLabel("Açmadan önce gecikme", "boot_delay", 0,
                new String[]{"Gecikme yok", "5 saniye", "10 saniye", "30 saniye"}, null));
        showPanel("Otomatik başlatma", rows, false, () -> openSettings(sFocus), 0);
    }

    private String startupAppLabel() {
        // Older installs may not have this preference yet; Prefs.s() returns null for missing keys.
        String pkg = p.s("boot_app");
        if (pkg == null || pkg.trim().isEmpty()) return "AYALauncher (varsayılan)";
        try {
            CharSequence label = getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(pkg, 0));
            return label == null || label.toString().trim().isEmpty()
                    ? "AYALauncher (varsayılan)" : label.toString();
        } catch (Throwable t) {
            // If the selected app was uninstalled or is no longer visible, fall back safely.
            return "AYALauncher (varsayılan)";
        }
    }

    private void openStartupAppPicker() {
        List<Row> rows = new ArrayList<>();
        rows.add(actLabel("AYALauncher (varsayılan)", () -> {
            p.put("boot_app", ""); openStartupSettings();
        }));
        Intent query = new Intent(Intent.ACTION_MAIN, null);
        query.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = getPackageManager().queryIntentActivities(query, 0);
        apps.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                String.valueOf(a.loadLabel(getPackageManager())), String.valueOf(b.loadLabel(getPackageManager()))));
        for (ResolveInfo ri : apps) {
            if (ri.activityInfo == null || getPackageName().equals(ri.activityInfo.packageName)) continue;
            String pkg = ri.activityInfo.packageName;
            CharSequence appLabel = ri.loadLabel(getPackageManager());
            String label = appLabel == null || appLabel.toString().trim().isEmpty()
                    ? pkg : appLabel.toString();
            rows.add(actLabel(label, () -> { p.put("boot_app", pkg); openStartupSettings(); }));
        }
        showPanel("Açılışta çalıştırılacak uygulama", rows, false, this::openStartupSettings, 0);
    }

    private void openFavoritesSettings() {
        List<Row> rows = new ArrayList<>();
        rows.add(toggle(R.string.s_title, "showfav", 0, this::buildHome));
        rows.add(choice(R.string.s_favrows, "favrows", 0, new String[]{getString(R.string.fav_scroll), getString(R.string.fav_cap, 1, FAV_COLS), getString(R.string.fav_cap, 2, 2 * FAV_COLS), getString(R.string.fav_cap, 3, 3 * FAV_COLS)}, this::buildHome));
        rows.add(choiceLabel("Uygulama ikon netliği", "favicons", 0, new String[]{"Net (Tüm uygulamalar gibi)", "Hafif soluk"}, this::buildHome));
        rows.add(choice(R.string.s_idle, "idle", 2, new String[]{getString(R.string.off), "15 s", "30 s", "60 s"}, this::armIdle));
        showPanel("Favoriler", rows, false, () -> openSettings(sFocus), 0);
    }

    private void openTopBarSettings() {
        List<Row> rows = new ArrayList<>();
        rows.add(toggleLabel("Saat", "bar_clock", 1, this::refreshTopBar));
        rows.add(toggleLabel("Uygulamalar", "bar_apps", 1, this::refreshTopBar));
        rows.add(toggleLabel("TV girişleri", "bar_tv", 1, this::refreshTopBar));
        rows.add(toggleLabel("Ağ", "bar_net", 1, this::refreshTopBar));
        rows.add(toggleLabel("Üst çubuk arka planını göster", "bar_frame", 0, this::refreshTopBar));
        rows.add(toggleLabel("Odaklanana kadar gizle", "bar_hide_focus", 0, this::refreshTopBar));
        showPanel("Üst çubuk", rows, false, () -> openSettings(sFocus), 0);
    }

    private Row toggleLabel(String label, String key, int def, Runnable after) {
        Row x = new Row(this, label);
        x.sw = true;
        x.on = p.i(key, def) != 0;
        x.click = () -> { x.on = !x.on; p.put(key, x.on ? 1 : 0); x.invalidate(); fire(after); };
        return x;
    }

    private boolean topBarHasFocus() {
        View f = getCurrentFocus();
        return f == pApps || f == pTv || f == pNet || f == pGear;
    }

    private void refreshTopBar() {
        if (pillRow == null) return;
        if (barClock != null) barClock.setVisibility(p.i("bar_clock", 1) != 0 ? View.VISIBLE : View.GONE);
        if (pApps != null) pApps.setVisibility(p.i("bar_apps", 1) != 0 ? View.VISIBLE : View.GONE);
        if (pTv != null) pTv.setVisibility(p.i("bar_tv", 1) != 0 ? View.VISIBLE : View.GONE);
        if (pNet != null) pNet.setVisibility(p.i("bar_net", 1) != 0 ? View.VISIBLE : View.GONE);
        if (pGear != null) pGear.setVisibility(View.VISIBLE); // Ayarlar hiçbir zaman kapatılamaz
        boolean frame = p.i("bar_frame", 0) != 0;
        if (frame) {
            GradientDrawable fb = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xA6202538, 0xB8141826});
            fb.setCornerRadius(Ui.dp(30));
            fb.setStroke(Ui.dp(1), 0x33FFFFFF);
            pillRow.setBackground(fb);
        } else pillRow.setBackground(null);
        pillRow.setPadding(frame ? Ui.dp(4) : 0, frame ? Ui.dp(2) : 0, frame ? Ui.dp(6) : 0, frame ? Ui.dp(2) : 0);
        boolean hide = p.i("bar_hide_focus", 0) != 0 && !topBarHasFocus();
        // Boşta ekranı gizleniyorsa üst çubuk da tamamen gizlensin.
        // Aksi durumda odak ayarına göre silik veya tam görünür kalsın.
        float barAlpha = idle ? 0f : (hide ? 0.22f : 1f);
        pillRow.animate().cancel();
        pillRow.setAlpha(barAlpha);
        if (barClock != null) {
            barClock.animate().cancel();
            barClock.setAlpha(barAlpha);
            Locale l = Locale.getDefault();
            boolean h24 = android.text.format.DateFormat.is24HourFormat(this);
            Date n = new Date();
            barTime.setText(new SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(l, h24 ? "Hm" : "hm"), l).format(n));
            barDate.setText(new SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(l, "EEEdMMM"), l).format(n));
        }
    }

    private void openWallpaper() { openWallpaper(0); }

    private void openWallpaper(int focus) {
        final String[] names = getResources().getStringArray(R.array.wp_names);
        final int mode = p.i("wp", WP_DEF);
        List<Row> rows = new ArrayList<>();

        final Row g = new Row(this, getString(R.string.wp_gradient));
        g.value = names[Math.abs(p.i("wpg", 0)) % names.length] + (mode == 0 ? "  ●" : "");
        g.adj = d -> {
            int n = names.length, v = (p.i("wpg", 0) + d + n) % n;
            p.put("wpg", v);
            p.put("wp", 0);
            wall.setPreset(v);
            applyWallpaper();
            ui.post(() -> openWallpaper(0));
        };
        g.click = () -> { p.put("wp", 0); applyWallpaper(); ui.post(() -> openWallpaper(0)); };
        rows.add(g);

        Row s = act(R.string.wp_system, () -> { p.put("wp", 1); applyWallpaper(); ui.post(() -> openWallpaper(1)); });
        s.value = mode == 1 ? "●" : "";
        rows.add(s);

        Row ph = act(R.string.wp_photo, this::pickPhoto);
        ph.value = mode == 2 ? "●" : "";
        rows.add(ph);

        String sbn = p.s("sbn");
        Row sl = act(R.string.wp_slide, this::pickFolder);
        sl.value = mode == 3 ? (sbn == null ? "●" : sbn + "  ●") : (sbn == null ? "" : sbn);
        rows.add(sl);

        // İnternetten: seçenek listesi yok, doğrudan Picsum rastgele görsel kaynağı uygulanır.
        Row nt = act(R.string.wp_net, () -> setNet(NET_DEF));
        nt.value = mode == 4 ? "●" : "";
        rows.add(nt);

        rows.add(choice(R.string.wp_interval, "si", new String[]{"30 s", "1 m", "2 m", "5 m"}, this::scheduleSlide));
        String[] dn = new String[7];
        for (int i = 0; i < 7; i++) dn[i] = (i * 10) + "%";
        rows.add(choice(R.string.wp_dim, "dim", dn, () -> wall.setDim(p.i("dim", 2) / 10f)));
        rows.add(choiceLabel("Duvar kâğıdı bulanıklığı", "wpblur", 0,
                new String[]{"Kapalı", "Hafif", "Az", "Orta", "Güçlü", "Çok güçlü"},
                () -> wall.setBlur(new int[]{0, 3, 6, 10, 15, 20}[Math.min(5, Math.max(0, p.i("wpblur", 0)))])));
        rows.add(toggleLabel("Döngü", "wploop", 1, this::scheduleSlide));
        showPanel(getString(R.string.s_wallpaper), rows, false, () -> openSettings(sFocus), focus);
    }

    // ── ana başlatıcı (varsayılan ana ekran uygulaması) ──
    // Android, uygulamanın kendini sessizce varsayılan yapmasına izin vermez; sistemin onay ekranı açılır.

    private ResolveInfo defaultHome() {
        try {
            return getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        } catch (Throwable t) { return null; }
    }

    private String homeLabel() {
        ResolveInfo ri = defaultHome();
        if (ri == null || ri.activityInfo == null || "android".equals(ri.activityInfo.packageName)) return getString(R.string.home_unset);
        try { return ri.loadLabel(getPackageManager()).toString(); } catch (Throwable t) { return ri.activityInfo.packageName; }
    }

    private Row choiceLabel(String label, final String key, final int def, String[] nm, Runnable after) {
        final Row x = new Row(this, label);
        x.value = nm[Math.abs(p.i(key, def)) % nm.length];
        x.adj = d -> {
            int v = (p.i(key, def) + d + nm.length) % nm.length;
            p.put(key, v);
            x.value = nm[v];
            x.invalidate();
            fire(after);
        };
        return x;
    }

    private void openStorageSettings() {
        List<Row> rows = new ArrayList<>();
        Row info = new Row(this, "Görseller");
        info.value = "Kalıcı dosya kaydı yok";
        rows.add(info);
        rows.add(actLabel("Görsel listesini yenile", () -> {
            netList = null; netSrc = null; netIdx = -1; slides = null; slideIdx = -1;
            wall.clear();
            applyWallpaper();
            toast("Görsel listesi yenilendi");
            openStorageSettings();
        }));
        showPanel("Depolama", rows, false, () -> openWallpaper(0), 0);
    }

    private Row actLabel(String label, Runnable action) {
        Row x = new Row(this, label);
        x.chev = true;
        x.click = action;
        return x;
    }

    private void openHomePicker() {
        // Yalnızca Android'in sistem ana ekran ayarlarını göster.
        // Kullanıcı varsayılan başlatıcıyı cihazın kendi ayarlarından seçer.
        List<Row> rows = new ArrayList<>();
        rows.add(act(R.string.home_sys, () ->
                startSafe(new Intent(Settings.ACTION_HOME_SETTINGS), R.string.t_home_manual)));
        showPanel(getString(R.string.s_home), rows, false, () -> openSettings(sFocus), 0);
    }

    private void openHidden() {
        List<Row> rows = new ArrayList<>();
        for (final String k : p.list("hid")) {
            App a = byKey.get(k);
            if (a == null) continue;
            Row r = new Row(this, a.label);
            r.click = () -> {
                List<String> h = p.list("hid");
                h.remove(k);
                p.putList("hid", h);
                buildHome();
                ui.post(this::openHidden);
            };
            rows.add(r);
        }
        if (rows.isEmpty()) rows.add(act(R.string.hidden_none, () -> openSettings(sFocus)));
        showPanel(getString(R.string.hidden_title), rows, false, () -> openSettings(sFocus), 0);
    }

    // ───────────────────────────── uygulama menüsü, taşıma, kısayol ─────────────────────────────

    private void openMenu(final App a, final View v) {
        List<Row> rows = new ArrayList<>();
        final boolean fav = p.list("fav").contains(a.key);
        rows.add(act(R.string.m_open, () -> { closePanel(); launch(a, v); }));
        if ((fav && v.getParent() == favRow) || (drawerOpen && a.type == App.APP)) rows.add(act(R.string.m_move, () -> { closePanel(); startMove(v); }));
        rows.add(act(fav ? R.string.m_fav_rem : R.string.m_fav_add, () -> {
            List<String> f = p.list("fav");
            if (!f.remove(a.key)) {
                int cap = p.i("favrows", 0) * FAV_COLS;          // 0: orijinal düzen (sınırsız)
                if (cap > 0 && favApps().size() >= cap) { closePanel(); toast(getString(R.string.t_fav_full, cap)); return; }
                f.add(a.key);
            }
            p.putList("fav", f);
            closePanel();
            buildHome();
        }));
        if (a.type == App.APP) {
            rows.add(act(R.string.m_hide, () -> {
                List<String> h = p.list("hid");
                if (!h.contains(a.key)) h.add(a.key);
                p.putList("hid", h);
                List<String> f = p.list("fav");
                if (f.remove(a.key)) p.putList("fav", f);
                closePanel();
                buildHome();
                if (drawerOpen) layoutGrid();
                ui.post(this::focusFirst);
            }));
            rows.add(act(R.string.m_info, () -> {
                closePanel();
                startSafe(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)), R.string.t_settings);
            }));
            rows.add(act(R.string.m_uninstall, () -> {
                closePanel();
                startSafe(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)), R.string.t_settings);
            }));
        }
        showPanel(a.label, rows, true, null, 0);
    }

    private void startMove(View v) {
        if (!(v instanceof TileView)) return;
        moveTile = (TileView) v;
        moveKey = moveTile.app.key;
        boolean vert = moveVert();
        moveTile.setMoving(true, vert);
        moveTile.requestFocusFromTouch();
        toast(vert ? R.string.moving_hint_grid : R.string.moving_hint);
    }

    /** Taşıma sırasında ▲ ▼ da kullanılabilir mi: çekmecede her zaman, favorilerde birden çok satır varsa. */
    private boolean moveVert() {
        return drawerOpen || (favRow != null && favRow.getChildCount() > favRow.cols);
    }

    private void endMove() {
        if (moveTile != null) moveTile.setMoving(false, false);
        moveTile = null;
        moveKey = null;
    }

    private void moveBy(int d) {
        if (moveTile == null || favRow == null) return;
        int idx = favRow.indexOfChild(moveTile), cnt = favRow.getChildCount();
        int n = Math.max(0, Math.min(cnt - 1, idx + d));   // satır atlarken (▲ ▼) son karta kadar kıstır
        if (idx < 0 || n == idx) return;
        favRow.removeView(moveTile);
        favRow.addView(moveTile, n);
        moveTile.requestFocusFromTouch();
        List<String> f = new ArrayList<>();
        for (int i = 0; i < favRow.getChildCount(); i++) {
            App a = ((TileView) favRow.getChildAt(i)).app;
            if (a.type != App.ALL) f.add(a.key);
        }
        for (String k : p.list("fav")) if (!f.contains(k)) f.add(k);   // eksik/gizli olanlar sona
        p.putList("fav", f);
    }

    /** Çekmecede kartı ızgara içinde taşır (◀ ▶ bir, ▲ ▼ bir satır). Sıra "ord" listesinde saklanır. */
    private void moveGrid(int dx, int dy) {
        if (moveTile == null || !drawerOpen) return;
        List<App> all = ordered(apps), vis = new ArrayList<>();
        Set<String> h = hid();
        for (App a : all) if (!h.contains(a.key)) vis.add(a);
        int i = -1;
        for (int k = 0; k < vis.size(); k++) if (vis.get(k).key.equals(moveKey)) { i = k; break; }
        if (i < 0) return;
        int n = Math.max(0, Math.min(vis.size() - 1, i + dx + dy * gridCols));
        if (n == i) return;
        List<String> full = new ArrayList<>();
        for (App a : all) full.add(a.key);
        full.remove(moveKey);
        int ti = full.indexOf(vis.get(n).key);
        full.add(n > i ? ti + 1 : ti, moveKey);
        p.putList("ord", full);
        layoutGrid();
        moveTile.requestFocusFromTouch();
    }

    /** Kayıtlı özel sıraya göre dizer; listede olmayan (yeni kurulan) uygulamalar A–Z olarak sona eklenir. */
    private List<App> ordered(List<App> src) {
        List<App> out = new ArrayList<>(src);
        List<String> o = p.list("ord");
        if (o.isEmpty()) return out;
        final Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < o.size(); i++) idx.put(o.get(i), i);
        Collections.sort(out, (x, y) -> {
            Integer ix = idx.get(x.key), iy = idx.get(y.key);
            return Integer.compare(ix == null ? Integer.MAX_VALUE : ix, iy == null ? Integer.MAX_VALUE : iy);
        });
        return out;
    }

    // ───────────────────────────── tuş yönetimi ─────────────────────────────

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (crashMode) {
            if (down && (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK)) { recreate(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (idle) { if (down) setIdle(false); armIdle(); return true; }
        if (down) armIdle();
        if (down && !panelOpen && getCurrentFocus() == null && isArrow(code)) {
            focusFirst();                      // telefon/emülatör: dokunma modundayken ilk ok tuşu odağı getirir
            return true;
        }

        if (moveKey != null) {
            if (down) {
                int dir = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (drawerOpen) moveGrid(dir, 0); else moveBy(dir);
                } else if (moveVert() && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
                    int dy = code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1;
                    if (drawerOpen) moveGrid(0, dy); else moveBy(dy * favRow.cols);
                } else endMove();
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_BACK) {
            if (down && e.getRepeatCount() == 0) goBack();
            return true;
        }
        if (down && e.getRepeatCount() == 0 && easterEgg(code)) return true;
        if (down && e.getRepeatCount() == 0 && !panelOpen) {
            if (code == KeyEvent.KEYCODE_MENU) { openSettings(0); return true; }
        }
        if (down && code == KeyEvent.KEYCODE_DPAD_DOWN && !drawerOpen && !panelOpen) {
            View f = getCurrentFocus();
            if (f instanceof TileView && f.focusSearch(View.FOCUS_DOWN) == null) { openDrawer(); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    /** Ayarlar simgesi odaktayken art arda 3 kez ▲ (aralarda 2 sn'den uzun beklemeden, başka tuşa basmadan) → konfeti. */
    private boolean easterEgg(int code) {
        boolean onGear = code == KeyEvent.KEYCODE_DPAD_UP && !panelOpen && !drawerOpen && pGear != null && (pGear.isFocused() || pGear.hasFocus());
        if (!onGear) { upCount = 0; return false; }
        long now = android.os.SystemClock.uptimeMillis();
        upCount = now - upLast <= 2000 ? upCount + 1 : 1;
        upLast = now;
        if (upCount < 3) return false;
        upCount = 0;
        if (confetti != null) confetti.burst();
        return true;
    }

    // ───────────────────────────── boşta gizleme ─────────────────────────────

    private final Runnable idleR = new Runnable() {
        @Override public void run() {
            if (drawerOpen || panelOpen || moveKey != null || !resumed) { armIdle(); return; }
            setIdle(true);
        }
    };

    private void armIdle() {
        ui.removeCallbacks(idleR);
        int m = Math.min(3, Math.max(0, p.i("idle", 2)));
        if (m > 0 && resumed) ui.postDelayed(idleR, IDLE_MS[m]);
    }

    private void setIdle(boolean b) {
        if (idle == b) return;
        idle = b;
        float a = b ? 0f : 1f;
        rowsBox.animate().alpha(a).setDuration(350).start();
        // refreshTopBar idle durumunu da hesaba katar; tick() üst çubuğu geri getiremez.
        refreshTopBar();
        wall.animUi(a);
    }

    // ───────────────────────────── saat & ağ ─────────────────────────────

    private void tick() {
        int m = p.i("clock", 2);
        clockBox.setVisibility(m == 2 ? View.GONE : View.VISIBLE);
        refreshTopBar();
        if (m == 2) return;
        Locale l = Locale.getDefault();
        boolean h24 = android.text.format.DateFormat.is24HourFormat(this);   // biçim her zaman sistemden (otomatik)
        Date n = new Date();
        clockT.setText(new SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(l, h24 ? "Hm" : "hm"), l).format(n));
        clockD.setVisibility(m == 0 ? View.VISIBLE : View.GONE);
        if (m == 0) clockD.setText(new SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(l, "EEEEdMMMM"), l).format(n));
    }

    private void netStart() {
        try {
            cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            ncb = new ConnectivityManager.NetworkCallback() {
                @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
                    netType = c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? 2 : 1;
                    ui.post(Launcher.this::netUi);
                }
                @Override public void onLost(Network n) { netType = 0; ui.post(Launcher.this::netUi); }
            };
            cm.registerDefaultNetworkCallback(ncb);
        } catch (Throwable t) { ncb = null; }
    }

    private void netStop() {
        try { if (cm != null && ncb != null) cm.unregisterNetworkCallback(ncb); } catch (Throwable ignored) { }
        ncb = null;
    }

    private void netUi() {
        pNet.type = netType == 0 ? Pill.OFF : netType == 2 ? Pill.ETH : Pill.WIFI;
        pNet.invalidate();
    }

    // ───────────────────────────── duvar kağıdı ─────────────────────────────

    private final Runnable slideR = () -> { applyWallpaper(); scheduleSlide(); };

    private void scheduleSlide() {
        ui.removeCallbacks(slideR);
        if (resumed && (p.i("wp", WP_DEF) == 3 || p.i("wp", WP_DEF) == 4)) {
            boolean canContinue;
            if (p.i("wploop", 1) != 0) canContinue = true;
            else if (p.i("wp", WP_DEF) == 3) canContinue = slides == null || slides.isEmpty() || slideIdx < slides.size() - 1;
            else canContinue = netList == null || netList.isEmpty() || netIdx < netList.size() - 1;
            if (canContinue) ui.postDelayed(slideR, SLIDE_MS[Math.min(3, Math.max(0, p.i("si", 0)))]);
        }
    }

    private void applyWallpaper() {
        final int mode = p.i("wp", WP_DEF);
        final String uri = p.s("wpu"), bid = p.s("sb"), net = netPref();
        if (mode == 0 || (mode == 2 && uri == null) || (mode == 3 && bid == null) || (mode == 4 && net == null)) {
            wall.clear();
            wall.setPreset(p.i("wpg", 0));
            scheduleSlide();
            return;
        }
        try {
            wx.execute(() -> {
                Bitmap b = null;
                try {
                    if (mode == 1) b = systemWp();
                    else if (mode == 2) b = decode(Uri.parse(uri));
                    else if (mode == 3) { Uri u = nextSlide(bid); if (u != null) b = decode(u); }
                    else b = nextNet(net);
                } catch (Throwable ignored) { }
                final Bitmap fb = b;
                ui.post(() -> { if (!destroyed && fb != null) wall.show(fb); });
            });
        } catch (Exception ignored) { }
        scheduleSlide();
    }

    private Bitmap systemWp() {
        Drawable d = WallpaperManager.getInstance(this).getDrawable();
        if (d == null) return null;
        Bitmap b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        int iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) { iw = sw; ih = sh; }
        float s = Math.max(sw / (float) iw, sh / (float) ih);
        c.translate((sw - iw * s) / 2f, (sh - ih * s) / 2f);
        c.scale(s, s);
        d.setBounds(0, 0, iw, ih);
        d.draw(c);
        try {
            Bitmap hb = b.copy(Bitmap.Config.HARDWARE, false);
            if (hb != null) { b.recycle(); return hb; }
        } catch (Throwable ignored) { }
        return b;
    }

    private Bitmap decode(Uri u) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
            int ss = 1;
            while (o.outWidth / (ss * 2) >= sw && o.outHeight / (ss * 2) >= sh) ss *= 2;
            for (int pass = 0; pass < 2; pass++) {
                BitmapFactory.Options d = new BitmapFactory.Options();
                d.inSampleSize = ss;
                d.inPreferredConfig = pass == 0 ? Bitmap.Config.HARDWARE : Bitmap.Config.RGB_565;
                try (InputStream in = getContentResolver().openInputStream(u)) {
                    Bitmap b = BitmapFactory.decodeStream(in, null, d);
                    if (b != null) return b;
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private String mediaPerm() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE";
    }

    private boolean hasMedia() { return checkSelfPermission(mediaPerm()) == PackageManager.PERMISSION_GRANTED; }

    private Uri nextSlide(String bid) {
        List<Uri> l = slides;
        if (l == null) {
            l = new ArrayList<>();
            if (hasMedia()) {
                try (Cursor c = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.Images.Media._ID}, MediaStore.Images.Media.BUCKET_ID + "=?", new String[]{bid}, null)) {
                    while (c != null && c.moveToNext())
                        l.add(android.content.ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)));
                } catch (Throwable ignored) { }
            }
            Collections.shuffle(l);
            slides = l;
            slideIdx = -1;
        }
        if (l.isEmpty()) return null;
        if (p.i("wploop", 1) == 0 && slideIdx >= l.size() - 1) return l.get(l.size() - 1);
        slideIdx = (slideIdx + 1) % l.size();
        return l.get(slideIdx);
    }

    // ── internetten duvar kağıdı (Reddit, GitHub deposu, Google Fotoğraflar albümü, görsel adresi) ──

    /** İnternet kaynağı sabittir; eski sürümlerde kaydedilmiş başka adresler yok sayılır. */
    private String netPref() { return NET_DEF; }

    private void setNet(String src) {
        src = src == null ? "" : src.trim();
        if (src.isEmpty()) return;
        p.put("net", src);
        p.put("wp", 4);
        netList = null;
        netSrc = null;
        netIdx = -1;
        applyWallpaper();
        openWallpaper(4);
    }

    /** Sıradaki internet görselini indirip çözer (arka plan iş parçacığı). Liste ilk kullanımda alınır. */
    private Bitmap nextNet(String src) {
        List<String> l = netList;
        if (l == null || !src.equals(netSrc)) {
            try { l = Net.list(src); } catch (Throwable t) { l = new ArrayList<>(); }
            if (l.isEmpty()) {
                netList = null;
                ui.post(() -> { if (!destroyed) toast(R.string.t_net_fail); });
                return null;
            }
            Collections.shuffle(l);
            netList = l;
            netSrc = src;
            netIdx = -1;
        }
        for (int t = 0; t < 3; t++) {
            if (p.i("wploop", 1) == 0 && netIdx >= l.size() - 1) return null;
            netIdx = (netIdx + 1) % l.size();
            try {
                Bitmap b = decodeBytes(Net.get(l.get(netIdx), 14_000_000));
                if (b != null) return b;
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private Bitmap decodeBytes(byte[] a) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(a, 0, a.length, o);
            int ss = 1;
            while (o.outWidth / (ss * 2) >= sw && o.outHeight / (ss * 2) >= sh) ss *= 2;
            for (int pass = 0; pass < 2; pass++) {
                BitmapFactory.Options d = new BitmapFactory.Options();
                d.inSampleSize = ss;
                d.inPreferredConfig = pass == 0 ? Bitmap.Config.HARDWARE : Bitmap.Config.RGB_565;
                try {
                    Bitmap b = BitmapFactory.decodeByteArray(a, 0, a.length, d);
                    if (b != null) return b;
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startPicker(i, RQ_PHOTO);
    }

    private void pickFolder() {
        if (!hasMedia()) { requestPermissions(new String[]{mediaPerm()}, RQ_PERM); return; }
        try {
            bg.execute(() -> {
                LinkedHashMap<String, String> names = new LinkedHashMap<>();
                Map<String, Integer> cnt = new HashMap<>();
                try (Cursor c = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.Images.Media.BUCKET_ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME}, null, null, null)) {
                    while (c != null && c.moveToNext()) {
                        String id = c.getString(0);
                        if (id == null) continue;
                        if (!names.containsKey(id)) { String n = c.getString(1); names.put(id, n == null ? "?" : n); cnt.put(id, 0); }
                        cnt.put(id, cnt.get(id) + 1);
                    }
                } catch (Throwable ignored) { }
                final LinkedHashMap<String, String> fn = names;
                final Map<String, Integer> fc = cnt;
                ui.post(() -> showFolders(fn, fc));
            });
        } catch (Exception ignored) { }
    }

    private void showFolders(Map<String, String> names, Map<String, Integer> cnt) {
        if (destroyed) return;
        List<Row> rows = new ArrayList<>();
        for (final Map.Entry<String, String> e : names.entrySet()) {
            Row r = new Row(this, e.getValue());
            r.value = String.valueOf(cnt.get(e.getKey()));
            r.click = () -> {
                p.put("sb", e.getKey());
                p.put("sbn", e.getValue());
                p.put("wp", 3);
                slides = null;
                applyWallpaper();
                openWallpaper(3);
            };
            rows.add(r);
        }
        if (rows.isEmpty()) { toast(R.string.t_no_folders); return; }
        showPanel(getString(R.string.wp_folders), rows, false, () -> openWallpaper(3), 0);
    }

    @Override public void onRequestPermissionsResult(int rc, String[] ps, int[] gr) {
        super.onRequestPermissionsResult(rc, ps, gr);
        if (rc != RQ_PERM) return;
        if (gr.length > 0 && gr[0] == PackageManager.PERMISSION_GRANTED) pickFolder(); else toast(R.string.t_perm);
    }

    // ───────────────────────────── seçici, yedek/geri yükleme ─────────────────────────────

    private void startPicker(Intent i, int rq) {
        try { startActivityForResult(i, rq); } catch (Exception e) { toast(R.string.t_no_picker); }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int rq, int rs, Intent d) {
        super.onActivityResult(rq, rs, d);
        if (rs != RESULT_OK || d == null || d.getData() == null) return;
        Uri u = d.getData();
        try {
            if (rq == RQ_PHOTO) {
                try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { }
                p.put("wpu", u.toString());
                p.put("wp", 2);
                applyWallpaper();
                openWallpaper(2);
            }
        } catch (Exception e) {
            toast(R.string.t_fail);
        }
    }

    // ───────────────────────────── küçük yardımcılar ─────────────────────────────

    private void startSafe(Intent i, int err) {
        try { startActivity(i); } catch (Exception e) { toast(err); }
    }

    private void toast(int res) { Toast.makeText(this, res, Toast.LENGTH_SHORT).show(); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
