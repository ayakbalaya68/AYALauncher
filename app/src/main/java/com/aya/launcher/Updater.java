package com.aya.launcher;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * GitHub sürümlerinden kendini güncelleme (Matinee'nin SelfUpdater'ından uyarlandı, MIT).
 * Son sürüm GitHub API'sinden okunur; daha yeni bir AYA Launcher APK'sı indirilir, paket adı ve sürüm kodu
 * doğrulanır ve Android'in kendi kurulum ekranına verilir. Farklı anahtarla imzalanmış APK'yı Android reddeder.
 * Tüm ağ/dosya işleri çağıranın arka plan iş parçacığında yapılır.
 */
final class Updater {
    private Updater() {}

    static final String REPO = "ayakbalaya68/AYALauncher";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String DL_PREFIX = "https://github.com/" + REPO + "/releases/download/";
    private static final long INTERVAL_MS = 6 * 60 * 60_000L;
    private static final int TIMEOUT = 15_000;
    private static final String APK = "update.apk";

    static final int IDLE = 0, AVAILABLE = 1, DOWNLOADING = 2, CONFIRMING = 3, FAILED = 4, UP_TO_DATE = 5, OFFLINE = 6;

    static volatile int state = IDLE;
    static volatile int percent;
    static volatile String latest;          // GitHub'daki en yeni sürüm adı (ör. "1.4.0")
    private static volatile String apkUrl;
    private static long lastCheck;

    /** Arayüzün durum değişince yeniden çizilmesi için (ana iş parçacığına post edilmez; dinleyici kendisi post eder). */
    interface Listener { void changed(); }
    static volatile Listener listener;

    private static void set(int s) {
        state = s;
        Listener l = listener;
        if (l != null) l.changed();
    }

    /** Ana ekran her öne geldiğinde çağrılır; en çok 6 saatte bir GitHub'a sorar. */
    static boolean checkIfDue(Context c) {
        long now = SystemClock.elapsedRealtime();
        if (lastCheck != 0 && now - lastCheck < INTERVAL_MS) return false;
        return check(c);
    }

    /** Hemen sorar. Yeni sürüm bulunduysa true döner. */
    static synchronized boolean check(Context c) {
        if (state == DOWNLOADING || state == CONFIRMING) return false;
        try {
            String[] r = latestRelease();
            lastCheck = SystemClock.elapsedRealtime();
            if (r == null || !newer(r[0], installedName(c))) {
                latest = r == null ? null : r[0];
                set(UP_TO_DATE);
                return false;
            }
            boolean fresh = !r[0].equals(latest) || state != AVAILABLE;
            latest = r[0];
            apkUrl = r[1];
            set(AVAILABLE);
            return fresh;
        } catch (Throwable t) {
            set(OFFLINE);
            return false;
        }
    }

    /** "Bilinmeyen uygulamaları yükle" izni var mı? Yoksa çağıran sistem ayar ekranını açar. */
    static boolean canInstall(Context c) { return c.getPackageManager().canRequestPackageInstalls(); }

    /** İndirir, doğrular ve Android'in kurulum onayına verir. */
    static void install(Context c) {
        String url = apkUrl;
        if (url == null || state == DOWNLOADING) return;
        percent = 0;
        set(DOWNLOADING);
        File f = new File(c.getCacheDir(), APK);
        try {
            download(url, f);
            verify(c, f);
            commit(c, f);
            set(CONFIRMING);
        } catch (Throwable t) {
            set(FAILED);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    static void installFailed() { set(FAILED); }

    // ───────────── GitHub ─────────────

    /** {sürüm, apkAdresi} ya da henüz yayın yoksa null. */
    private static String[] latestRelease() throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(LATEST).openConnection();
        try {
            h.setConnectTimeout(TIMEOUT);
            h.setReadTimeout(TIMEOUT);
            h.setRequestProperty("Accept", "application/vnd.github+json");
            h.setRequestProperty("User-Agent", "AYALauncher-updater");
            int code = h.getResponseCode();
            if (code == 404) return null;
            if (code < 200 || code > 299) throw new IOException("HTTP " + code);
            JSONObject j;
            try (InputStream in = h.getInputStream()) { j = new JSONObject(read(in)); }
            catch (org.json.JSONException e) { throw new IOException("bozuk yanıt"); }
            String v = j.optString("tag_name").replaceFirst("^[vV]", "");
            if (parts(v) == null) return null;
            JSONArray a = j.optJSONArray("assets");
            if (a == null) return null;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null || !o.optString("name").endsWith(".apk")) continue;
                String u = o.optString("browser_download_url");
                if (u.startsWith(DL_PREFIX)) return new String[]{v, u};
            }
            return null;
        } finally { h.disconnect(); }
    }

    private static void download(String url, File to) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(TIMEOUT);
            h.setReadTimeout(TIMEOUT);
            h.setInstanceFollowRedirects(true);   // GitHub indirmeleri https → https yönlendirir
            int code = h.getResponseCode();
            if (code < 200 || code > 299) throw new IOException("HTTP " + code);
            long total = h.getContentLengthLong(), got = 0;
            int last = -1;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(to)) {
                byte[] b = new byte[64 * 1024];
                for (int n; (n = in.read(b)) > 0; ) {
                    out.write(b, 0, n);
                    got += n;
                    int pc = total > 0 ? (int) (got * 100 / total) : 0;
                    if (pc != last) { last = pc; percent = pc; Listener l = listener; if (l != null) l.changed(); }
                }
            }
            if (total > 0 && got != total) throw new IOException("eksik indirme");
        } finally { h.disconnect(); }
    }

    /** Yalnızca daha yeni bir AYA Launcher kurulmasına izin verir; imza denetimi Android'e bırakılır. */
    private static void verify(Context c, File f) throws IOException {
        PackageManager pm = c.getPackageManager();
        PackageInfo a = pm.getPackageArchiveInfo(f.getPath(), 0);
        if (a == null) throw new IOException("APK değil");
        if (!c.getPackageName().equals(a.packageName)) throw new IOException("başka uygulama");
        if (code(a) <= code(installed(c))) throw new IOException("daha yeni değil");
    }

    private static void commit(Context c, File f) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());
        sp.setSize(f.length());
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite(APK, 0, f.length())) {
                byte[] b = new byte[64 * 1024];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                s.fsync(out);
            }
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent st = PendingIntent.getBroadcast(c, id,
                    new Intent(c, UpdateReceiver.class).setPackage(c.getPackageName()), fl);
            s.commit(st.getIntentSender());
        }
    }

    // ───────────── yardımcılar ─────────────

    static String installedName(Context c) {
        try { String n = installed(c).versionName; return n == null ? "" : n; } catch (Throwable t) { return ""; }
    }

    private static PackageInfo installed(Context c) throws IOException {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0); }
        catch (PackageManager.NameNotFoundException e) { throw new IOException(e); }
    }

    @SuppressWarnings("deprecation")
    private static long code(PackageInfo i) { return Build.VERSION.SDK_INT >= 28 ? i.getLongVersionCode() : i.versionCode; }

    static boolean newer(String cand, String inst) {
        int[] a = parts(cand), b = parts(inst);
        if (a == null) return false;
        if (b == null) return true;
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0, y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int[] parts(String v) {
        if (v == null || v.isEmpty()) return null;
        String[] s = v.split("\\.");
        int[] o = new int[s.length];
        try { for (int i = 0; i < s.length; i++) o[i] = Integer.parseInt(s[i]); } catch (NumberFormatException e) { return null; }
        return o;
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16 * 1024];
        for (int n; (n = in.read(b)) > 0; ) {
            o.write(b, 0, n);
            if (o.size() > 2_000_000) throw new IOException("yanıt çok büyük");
        }
        return o.toString("UTF-8");
    }
}
