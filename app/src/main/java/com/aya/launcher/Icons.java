package com.aya.launcher;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Arka planda afiş/simge çizer, bellekte (LRU) tutar. Disk önbelleği yok: küçük ve hızlı. */
final class Icons {
    /** Supersample katı: simgeler bu çarpanla fazla çözünürlükte çizilir; odak büyütmesi (≈1.12x)
     *  simgeyi bulanıklaştırmasın diye küçülterek çizilir. 1.25 ≈ %56 daha bellek, netlik kazancı büyük. */
    static final float SS = 1.25f;
    static final class Img {
        final Bitmap bm; final boolean banner, label; final int tint;
        Img(Bitmap b, boolean ban, int t) { this(b, ban, t, false); }
        Img(Bitmap b, boolean ban, int t, boolean lbl) { bm = b; banner = ban; tint = t; label = lbl; }
    }

    private final PackageManager pm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService ex;
    private final LruCache<String, Img> cache;

    Icons(Context c) {
        pm = c.getPackageManager();
        int n = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
        ex = Executors.newFixedThreadPool(n);
        long mem = Runtime.getRuntime().maxMemory();
        cache = new LruCache<String, Img>((int) Math.min(24L << 20, mem / 6)) {
            @Override protected int sizeOf(String k, Img v) { return v.bm.getByteCount(); }
        };
    }

    void bind(final TileView t) {
        final App a = t.app;
        if (a.type != App.APP) return;
        final boolean ban = t.wantsBanner();
        final int w = ban ? t.tw : t.iconPx, h = ban ? t.th : t.iconPx;
        final String k = a.key + (ban ? "B" : "I") + w;
        Img i = cache.get(k);
        if (i != null) { t.setImg(i, false); return; }
        try {
            ex.execute(() -> {
                Img r = render(a, ban, w, h, t.iconPx);
                if (r == null) r = letterImg(a, w, h, ban);   // simge hiç çözülemediyse: harfli yedek, kart simsiz kalmasın
                if (r == null) return;
                final Img res = r;
                cache.put(k, res);
                ui.post(() -> t.setImg(res, true));
            });
        } catch (Exception ignored) { /* kapanırken */ }
    }

    void clear() { cache.evictAll(); }
    void shutdown() { ex.shutdownNow(); }

    /** Çizimin ortalama rengi -> koyu, doygun plaka rengi. */
    private static int plateTint(Drawable d) {
        Bitmap sm = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 16, 16);
        d.draw(new Canvas(sm));
        Bitmap avg = Bitmap.createScaledBitmap(sm, 1, 1, true);   // 16x16 -> 1x1: ortalama renk
        int px = avg.getPixel(0, 0);
        avg.recycle();
        sm.recycle();
        float[] hsv = new float[3];
        Color.colorToHSV(px, hsv);
        if (Color.alpha(px) < 30) { hsv[0] = 225f; hsv[1] = .35f; hsv[2] = .3f; }
        hsv[2] = Math.max(.24f, Math.min(.5f, hsv[2]));
        return Color.HSVToColor(hsv);
    }

    /** Simgenin kenarındaki opak piksellerin ortalaması = simgenin kendi zemin rengi. 0: bulunamadı. */
    private static int edgeColor(Drawable d, int iw, int ih) {
        int tw = 64, th = Math.max(8, Math.round(64f * ih / iw));
        Bitmap t = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, tw, th);
        d.draw(new Canvas(t));
        int ix = Math.max(1, tw / 25), iy = Math.max(1, th / 25);
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int k = 0; k < 4 * Math.max(tw, th); k++) {
            int x, y, m = k % 4, q = k / 4;
            if (m == 0) { x = ix + q % (tw - 2 * ix); y = iy; }
            else if (m == 1) { x = ix + q % (tw - 2 * ix); y = th - 1 - iy; }
            else if (m == 2) { x = ix; y = iy + q % (th - 2 * iy); }
            else { x = tw - 1 - ix; y = iy + q % (th - 2 * iy); }
            int px = t.getPixel(x, y);
            if (Color.alpha(px) >= 230) { r += Color.red(px); g += Color.green(px); b += Color.blue(px); n++; }
        }
        return n < 8 ? 0 : Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
    }

    /** Simge hiç çözülemezse (bellek yetersiz, bozuk paket…): degrade zemin + uygulamanın ilk harfi.
     *  Kart asla "simsiz" kalmasın diye modern bir yedek görünüm. */
    private Img letterImg(App a, int w, int h, boolean ban) {
        try {
            Bitmap bm = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0, 0, 0, h, 0xFF283252, 0xFF151B30, Shader.TileMode.CLAMP));
            float rad = Math.min(w, h) * .18f;
            c.drawRoundRect(0, 0, w, h, rad, rad, p);
            String letter = a.label != null && !a.label.isEmpty()
                    ? a.label.substring(0, 1).toUpperCase(Locale.getDefault()) : "?";
            p.setShader(null);
            p.setColor(0xFFF2F5FF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(h * .46f);
            p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText(letter, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, p);
            return new Img(bm, ban, 0xFF1E2538);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Bitmap ayır: bellek yetersizse null döner (çağıran 1x'e düşürür, çökme/simsiz kart olmaz). */
    private static Bitmap alloc(int w, int h) {
        try { return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); }
        catch (OutOfMemoryError e) { return null; }
    }

    private Img render(App a, boolean ban, int w, int h, int ip) {
        try {
            Drawable d = null;
            boolean real = false;
            if (ban) {
                try { d = pm.getActivityBanner(a.cn); } catch (Exception ignored) { }
                if (d == null) try { d = pm.getApplicationBanner(a.pkg); } catch (Exception ignored) { }
                real = d != null;
            }
            if (d == null) try { d = pm.getActivityIcon(a.cn); } catch (Exception ignored) { }
            if (d == null) d = pm.getDefaultActivityIcon();

            if (!ban) {
                // Küçük/simge karoları: kare simge + ortalama renkten plaka (TileView çizer).
                // SS katı çözünürlükte çizilir; TileView hedefe küçülterek çizer -> odakta net kalır.
                int ip2 = Math.max(1, Math.round(ip * SS));
                Bitmap bm = alloc(ip2, ip2);
                if (bm == null) { ip2 = ip; bm = alloc(ip2, ip2); }
                if (bm == null) return null;
                d.setBounds(0, 0, ip2, ip2);
                d.draw(new Canvas(bm));
                return new Img(bm, false, plateTint(d));
            }

            // Afiş karoları: her zaman kartın tamamını dolduran bir bitmap (SS katı çözünürlükte)
            int iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
            if (iw <= 0 || ih <= 0) { iw = w; ih = h; }
            float ar = iw / (float) ih;
            int bw2 = Math.max(1, Math.round(w * SS)), bh2 = Math.max(1, Math.round(h * SS));
            Bitmap bm = alloc(bw2, bh2);
            boolean ss = bm != null;
            if (!ss) { bw2 = w; bh2 = h; bm = alloc(bw2, bh2); }
            if (bm == null) return null;
            Canvas c = new Canvas(bm);
            if (ss) c.scale(SS, SS);                           // aşağısı tümüyle mantıksal (kart) koordinatlarında
            boolean wide = real && ar >= 1.45f && ar <= 2.3f;
            boolean needsLabel = !real;                       // afişi olmayan uygulamanın adı kartta yazsın
            if (wide) {
                float s = Math.max(w / (float) iw, h / (float) ih);        // 16:9'a yakın afiş: tam kapla
                c.translate((w - iw * s) / 2f, (h - ih * s) / 2f);
                c.scale(s, s);
                d.setBounds(0, 0, iw, ih);
                d.draw(c);
                return new Img(bm, true, 0, false);
            }
            // Simge / kare afiş: kartın İÇİNE sığdır (kesilmez), zemin simgenin kendi zemini
            float cy = h * (needsLabel ? .43f : .5f);                      // ad yazılacaksa simge biraz yukarıda
            float vis = h * (needsLabel ? .76f : .90f);                    // simgenin görünen kare boyu (büyük simge)
            Drawable bgL = null, fgL = null;
            if (d instanceof AdaptiveIconDrawable) {
                bgL = ((AdaptiveIconDrawable) d).getBackground();
                fgL = ((AdaptiveIconDrawable) d).getForeground();
            }
            if (bgL != null && fgL != null) {
                bgL.setBounds(0, 0, w, h);                                 // arka katman tüm kartı kaplar: dikişsiz
                bgL.draw(c);
                float sf = vis * 1.5f;                                     // ön katman 108dp tuvalde, görünen alan 72dp
                fgL.setBounds(Math.round(w / 2f - sf / 2f), Math.round(cy - sf / 2f), Math.round(w / 2f + sf / 2f), Math.round(cy + sf / 2f));
                fgL.draw(c);
            } else {
                int e = edgeColor(d, iw, ih);
                if (e == 0) e = plateTint(d);
                c.drawColor(e);                                            // düz zemin (degrade yok)
                float s = Math.min(w * .9f / iw, vis / ih);
                c.save();
                c.translate(w / 2f - iw * s / 2f, cy - ih * s / 2f);
                c.scale(s, s);
                d.setBounds(0, 0, iw, ih);
                d.draw(c);
                c.restore();
            }
            if (needsLabel) {
                Paint sc = new Paint();
                sc.setShader(new LinearGradient(0, h * .66f, 0, h, 0, 0x99000000, Shader.TileMode.CLAMP));
                c.drawRect(0, h * .66f, w, h, sc);
            }
            return new Img(bm, true, 0, needsLabel);
        } catch (Throwable t) {
            return null;
        }
    }
}
