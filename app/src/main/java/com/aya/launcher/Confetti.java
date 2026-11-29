package com.aya.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.Random;

/**
 * Ekranı kaplayan yoğun renkli konfeti patlaması. Görsel dosyası yok; her parça canvas ile çizilir.
 * Üç dalga: ortadan dışa patlama, iki alt köşeden top atışı, üstten yağmur. Odak almaz, dokunmayı engellemez.
 */
final class Confetti extends View {
    private static final int N = 420;
    private static final float END = 5f;   // saniye
    private static final int[] COL = {
            0xFFFF3B5C, 0xFFFF9500, 0xFFFFD60A, 0xFF34C759, 0xFF00C7BE,
            0xFF30B0FF, 0xFF5E5CE6, 0xFFBF5AF2, 0xFFFF2D95, 0xFFFFFFFF};

    private final float[] x = new float[N], y = new float[N], vx = new float[N], vy = new float[N];
    private final float[] rot = new float[N], vr = new float[N], w = new float[N], h = new float[N];
    private final float[] ph = new float[N], fs = new float[N], dl = new float[N];
    private final int[] col = new int[N];
    private final byte[] grp = new byte[N], shp = new byte[N];
    private final boolean[] alive = new boolean[N], born = new boolean[N];
    private final Random rnd = new Random();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private boolean running;
    private int bw, bh;   // patlama başındaki ekran boyutu
    private float t, sc = 1f;
    private long last;

    // Animator yerine kare döngüsü: cihazda animasyonlar kapalıysa (geliştirici seçenekleri) da çalışır
    private final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!running) return;
            step();
            if (t >= END) { stop(); return; }
            postOnAnimation(this);
        }
    };

    Confetti(Context c) {
        super(c);
        setVisibility(INVISIBLE);   // GONE olursa ölçülmez, genişlik 0 kalır
        setFocusable(false);
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Patlamayı (yeniden) başlatır. */
    /** @return başlatılabildiyse true (görünüm henüz ölçülmediyse false) */
    boolean burst() {
        stop();
        int W = getWidth(), H = getHeight();
        if ((W == 0 || H == 0) && getParent() instanceof View) {
            W = ((View) getParent()).getWidth();
            H = ((View) getParent()).getHeight();
        }
        if (W == 0 || H == 0) return false;
        bw = W;
        bh = H;
        sc = H / 1080f;
        t = 0f;
        for (int i = 0; i < N; i++) {
            int g = i < 140 ? 0 : i < 245 ? 1 : i < 350 ? 2 : 3;
            grp[i] = (byte) g;
            dl[i] = g == 0 ? rnd.nextFloat() * .08f
                    : g == 3 ? .5f + rnd.nextFloat() * 1.6f
                    : .22f + rnd.nextFloat() * .35f;
            col[i] = COL[rnd.nextInt(COL.length)];
            int r = rnd.nextInt(10);
            shp[i] = (byte) (r < 6 ? 0 : r < 8 ? 1 : 2);   // dikdörtgen / daire / uzun serpantin
            if (shp[i] == 0) { w[i] = Ui.dp(5 + rnd.nextFloat() * 5); h[i] = Ui.dp(8 + rnd.nextFloat() * 8); }
            else if (shp[i] == 1) { w[i] = Ui.dp(6 + rnd.nextFloat() * 4); h[i] = w[i]; }
            else { w[i] = Ui.dp(2 + rnd.nextFloat()); h[i] = Ui.dp(18 + rnd.nextFloat() * 12); }
            ph[i] = rnd.nextFloat() * 6.2832f;
            fs[i] = 6f + rnd.nextFloat() * 8f;
            rot[i] = rnd.nextFloat() * 360f;
            vr[i] = (rnd.nextFloat() - .5f) * 900f;
            alive[i] = false;
            born[i] = false;
        }
        running = true;
        last = System.nanoTime();
        setVisibility(VISIBLE);
        postOnAnimation(loop);
        return true;
    }

    void stop() {
        running = false;
        removeCallbacks(loop);
        setVisibility(INVISIBLE);
    }

    private void spawn(int i, int W, int H) {
        float ang, sp;
        switch (grp[i]) {
            case 0:   // ortadan her yöne patlama
                x[i] = W / 2f + (rnd.nextFloat() - .5f) * W * .06f;
                y[i] = H * .5f + (rnd.nextFloat() - .5f) * H * .06f;
                ang = rnd.nextFloat() * 6.2832f;
                sp = (700f + rnd.nextFloat() * 1700f) * sc;
                vx[i] = (float) Math.cos(ang) * sp;
                vy[i] = (float) Math.sin(ang) * sp;
                break;
            case 1:   // sol alt köşeden yukarı-sağa
            case 2:   // sağ alt köşeden yukarı-sola
                ang = (float) Math.toRadians(35 + rnd.nextFloat() * 50);
                sp = (1300f + rnd.nextFloat() * 1300f) * sc;
                boolean left = grp[i] == 1;
                x[i] = left ? W * .03f : W * .97f;
                y[i] = H * .97f;
                vx[i] = (left ? 1 : -1) * (float) Math.cos(ang) * sp;
                vy[i] = -(float) Math.sin(ang) * sp;
                break;
            default:  // üstten yağmur
                x[i] = rnd.nextFloat() * W;
                y[i] = -30f * sc;
                vx[i] = (rnd.nextFloat() - .5f) * 120f * sc;
                vy[i] = (120f + rnd.nextFloat() * 220f) * sc;
                break;
        }
    }

    private void step() {
        long now = System.nanoTime();
        float dt = Math.min(.05f, (now - last) / 1e9f);
        last = now;
        t += dt;
        int W = bw, H = bh;
        float g = 850f * sc, drag = (float) Math.exp(-2f * dt), sway = 70f * sc;
        for (int i = 0; i < N; i++) {
            if (!born[i]) {
                if (t < dl[i]) continue;
                spawn(i, W, H);
                born[i] = true;
                alive[i] = true;
            }
            if (!alive[i]) continue;
            vy[i] += g * dt;
            vx[i] *= drag;
            vy[i] *= drag;
            x[i] += (vx[i] + (float) Math.sin(t * fs[i] * .5f + ph[i]) * sway) * dt;
            y[i] += vy[i] * dt;
            rot[i] += vr[i] * dt;
            if (y[i] > H + 80f * sc || x[i] < -200f || x[i] > W + 200f) alive[i] = false;
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (t < .25f) c.drawColor(Color.argb((int) (80 * (1f - t / .25f)), 255, 255, 255));   // patlama anında kısa parlama
        float fade = t > END - .9f ? Math.max(0f, (END - t) / .9f) : 1f;
        int al = (int) (255 * fade);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < N; i++) {
            if (!alive[i]) continue;
            p.setColor(col[i]);
            p.setAlpha(al);
            if (shp[i] == 1) {
                c.drawCircle(x[i], y[i], w[i] * .5f, p);
                continue;
            }
            float k = .25f + .75f * (float) Math.abs(Math.cos(t * fs[i] * .5f + ph[i]));   // takla atma etkisi
            c.save();
            c.translate(x[i], y[i]);
            c.rotate(rot[i]);
            rf.set(-w[i] * k / 2f, -h[i] / 2f, w[i] * k / 2f, h[i] / 2f);
            c.drawRect(rf, p);
            c.restore();
        }
    }
}
