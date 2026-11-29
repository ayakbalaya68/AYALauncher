package com.aya.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/**
 * Tek bir yüzen cam plaka: odak bir karttan ötekine (sağa, sola, yukarı, aşağı) geçerken plaka
 * yay gibi kayarak yeni kartın üstüne oturur. Yarı saydam dolgu, üstte parlak yansıma ve ince bir kenar çizgisi.
 *
 * Bağımlılık gerektirmez (androidx yok): küçük bir yay simülasyonunu Choreographer ile kendisi yürütür.
 * Hedef dikdörtgen her karede canlı hesaplanır; böylece satır yatayda ya da çekmece dikeyde kayarken
 * plaka kartından ayrılmaz. Yay yalnızca "plaka ile hedef arasındaki farkı" sıfıra çeker.
 */
final class GlassView extends View implements Choreographer.FrameCallback {
    private static final float K = 300f;                                  // daha belirgin yay hareketi
    private static final float C = 2f * .48f * (float) Math.sqrt(K);      // düşük sönüm: hedefi az geçer, birkaç kez titreşerek oturur

    private final ViewGroup host;
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LinearGradient fillG = new LinearGradient(0, 0, 0, 1, 0x3DFFFFFF, 0x12FFFFFF, Shader.TileMode.CLAMP);
    private final LinearGradient specG = new LinearGradient(0, 0, 0, 1, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
    private final Matrix mx = new Matrix();
    private final RectF rc = new RectF(), draw = new RectF();

    private TileView tile;
    private float tx, ty, tw, th, trad, anc = 1f;     // hedef (kök koordinatları) ve üst görünümlerin saydamlığı
    private float ox, oy, ow, oh, vx, vy, vw, vh;     // plaka − hedef farkı ve hızları
    private float crad, al, goal;                      // çizilen köşe yarıçapı, saydamlık, saydamlık hedefi
    private boolean ready, snap, pending;
    private long last;
    private float pa = -1f;                            // son çizilen saydamlık; dikdörtgen `draw` içinde (değişmediyse çizme)

    private final ViewTreeObserver.OnGlobalFocusChangeListener focusL = (o, n) -> {
        if (n instanceof TileView) follow((TileView) n); else hide();
    };
    // Sürekli kare döngüsü yok: kartı kıpırdatan her şey (kaydırma, yerleşim, kalp atışı ölçeği, saydamlık
    // animasyonu) ekranı yeniden çizdirir; çizimden hemen önce plakayı uyandırmak hepsini tek yerden karşılar.
    private final ViewTreeObserver.OnPreDrawListener preDrawL = () -> {
        if (tile != null) start();
        return true;
    };

    GlassView(Context c, ViewGroup host) {
        super(c);
        this.host = host;
        fillP.setStyle(Paint.Style.FILL);
        fillP.setShader(fillG);
        specP.setStyle(Paint.Style.FILL);
        specP.setShader(specG);
        rimP.setStyle(Paint.Style.STROKE);
        rimP.setStrokeWidth(Ui.dp(1.5f));
    }

    // ───────────────────────────── yaşam döngüsü ─────────────────────────────

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ViewTreeObserver observer = getViewTreeObserver();
        observer.addOnGlobalFocusChangeListener(focusL);
        observer.addOnPreDrawListener(preDrawL);
        sync();
    }

    @Override protected void onDetachedFromWindow() {
        ViewTreeObserver observer = getViewTreeObserver();
        if (observer.isAlive()) {
            observer.removeOnGlobalFocusChangeListener(focusL);
            observer.removeOnPreDrawListener(preDrawL);
        }
        stopFrames();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        if (v != VISIBLE) { stopFrames(); return; }
        sync();                                   // başka uygulamadan dönüş: odak yerinde, olay gelmez
        if (tile != null || al > 0f) start();
    }

    /** Pencerede o an odakta bir kart varsa plakayı ona oturtur. */
    private void sync() {
        View f = host.findFocus();
        if (f instanceof TileView) follow((TileView) f);
    }

    // ───────────────────────────── dışarıya açık ─────────────────────────────

    void follow(TileView t) {
        if (t == tile) { goal = 1f; start(); return; }
        boolean cont = ready && al > .02f;
        float l = tx + ox, tp = ty + oy, w = tw + ow, h = th + oh;
        tile = t;
        goal = 1f;
        if (cont && locate(t)) {
            // Plaka olduğu yerde kalır; yay farkı yeni kartın üstüne kadar kapatır.
            ox = l - tx; oy = tp - ty; ow = w - tw; oh = h - th;
        } else {
            snap = true;
            ready = false;
            ox = oy = ow = oh = vx = vy = vw = vh = 0f;
        }
        start();
    }

    void hide() {
        if (tile == null && goal == 0f) return;
        tile = null;
        goal = 0f;
        start();
    }

    // ───────────────────────────── kare döngüsü ─────────────────────────────

    private void start() {
        if (pending || getWindowVisibility() != VISIBLE) return;
        pending = true;
        last = 0;
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void stopFrames() {
        if (pending) Choreographer.getInstance().removeFrameCallback(this);
        pending = false;
    }

    /** Kartın plakasını kök (host) koordinatlarında hesaplar; kartı kaydıran üst görünümleri de hesaba katar. */
    private boolean locate(TileView t) {
        if (t.getWidth() == 0 || t.getHeight() == 0) return false;
        t.plateRect(rc);
        float x = t.getLeft() + t.getTranslationX(), y = t.getTop() + t.getTranslationY(), a = 1f;
        View cur = t;
        boolean ok = false;
        while (cur.getParent() instanceof View) {
            View par = (View) cur.getParent();
            x -= par.getScrollX();
            y -= par.getScrollY();
            if (par == host) { ok = true; break; }
            x += par.getLeft() + par.getTranslationX();
            y += par.getTop() + par.getTranslationY();
            a *= par.getAlpha();
            cur = par;
        }
        if (!ok) return false;
        tx = rc.left + x;
        ty = rc.top + y;
        tw = rc.width();
        th = rc.height();
        trad = t.plateRadius();
        anc = a;
        return true;
    }

    @Override public void doFrame(long ns) {
        pending = false;
        float dt = last == 0 ? 1f / 60f : Math.min(.034f, Math.max(.001f, (ns - last) / 1e9f));
        last = ns;

        TileView t = tile;
        if (t != null && !(t.isAttachedToWindow() && t.hasFocus() && t.isShown())) { t = tile = null; goal = 0f; }
        if (t != null && locate(t)) {
            if (snap) {                             // ilk gösterim: kayarak gelme, doğrudan kartın üstünde belir
                snap = false;
                ox = oy = ow = oh = vx = vy = vw = vh = 0f;
                crad = trad;
            }
            ready = true;
        }

        // Yay: plaka ile hedef arasındaki farkı sıfıra çeker.
        int n = Math.max(1, (int) Math.ceil(dt * 120f));
        float h = dt / n;
        for (int i = 0; i < n; i++) {
            vx += (-K * ox - C * vx) * h; ox += vx * h;
            vy += (-K * oy - C * vy) * h; oy += vy * h;
            vw += (-K * ow - C * vw) * h; ow += vw * h;
            vh += (-K * oh - C * vh) * h; oh += vh * h;
        }
        if (Math.abs(ox) + Math.abs(oy) + Math.abs(ow) + Math.abs(oh) < .4f
                && Math.abs(vx) + Math.abs(vy) + Math.abs(vw) + Math.abs(vh) < 4f) {
            ox = oy = ow = oh = vx = vy = vw = vh = 0f;
        }
        // Köşe yarıçapı da konumla birlikte hedefe oturur.
        crad += (trad - crad) * Math.min(1f, dt * 18f);
        al += (goal - al) * Math.min(1f, dt * 12f);
        if (Math.abs(goal - al) < .01f) al = goal;

        float l = tx + ox, tp = ty + oy, r = l + Math.max(0f, tw + ow), b = tp + Math.max(0f, th + oh);
        float a = al * anc;
        if (ready && (a != pa || l != draw.left || tp != draw.top || r != draw.right || b != draw.bottom)) {
            pa = a;
            draw.set(l, tp, r, b);
            invalidate();
        }
        boolean moving = Math.abs(ox) + Math.abs(oy) + Math.abs(ow) + Math.abs(oh) > .05f
                || Math.abs(vx) + Math.abs(vy) + Math.abs(vw) + Math.abs(vh) > .5f
                || Math.abs(goal - al) > .01f || Math.abs(trad - crad) > .1f;
        if (moving) start();       // sönme de bu döngüde biter: a = 0 olunca yukarıdaki çizim son kez temizler
    }

    // ───────────────────────────── çizim ─────────────────────────────

    @Override protected void onDraw(Canvas c) {
        if (!ready || pa <= .01f) return;
        float w = draw.width(), h = draw.height();
        if (w < 2f || h < 2f) return;
        int a = (int) (255 * Math.min(1f, pa));

        mx.setScale(1f, h);
        mx.postTranslate(0f, draw.top);
        fillG.setLocalMatrix(mx);
        fillP.setAlpha(a);
        c.drawRoundRect(draw, crad, crad, fillP);

        // Üstteki %45'lik yansıma: clipRect GPU'da kalır; altındaki yuvarlak dikdörtgen üst köşeleri yuvarlak tutar.
        mx.setScale(1f, h * .45f);
        mx.postTranslate(0f, draw.top);
        specG.setLocalMatrix(mx);
        specP.setAlpha(a);
        c.save();
        c.clipRect(draw.left, draw.top, draw.right, draw.top + h * .45f);
        c.drawRoundRect(draw, crad, crad, specP);
        c.restore();

        rimP.setColor(Ui.alpha(Ui.accent, (int) (255 * Math.min(1f, pa))));   // kenar: ayarlardaki vurgu rengi (odak rengi)
        c.drawRoundRect(draw, crad, crad, rimP);
    }
}
