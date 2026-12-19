package com.aya.launcher;

import android.animation.ValueAnimator;
import android.view.animation.LinearInterpolator;
import android.content.Context;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** Tek bir karo. Tamamen elle çiziliyor: tek View, sıfır alt görünüm, hızlı odak animasyonu. */
final class TileView extends View {
    static final int BANNER = 0, ICON = 1;

    final App app;
    final int kind, tw, th, iconPx;
    private final boolean always;
    private final int pad, vw, vh;
    private final float rad, grow;
    private final RectF r = new RectF(), r2 = new RectF();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path pa = new Path();
    private final Matrix mx = new Matrix();
    private final String lblBelow, lblIn;
    private Icons.Img img;
    private Shader plate;
    // Cam (seçili olmayan kartlar): arka plandan ışık alan buzlu yüzey, üstte yansıma, ince açık kenar.
    private Shader glass, sheen;
    // Cam gücü karta orantılı: açık renkli kartlar zaten parlak, onlara daha az buğu ve daha çok opaklık;
    // koyu kartlar daha belirgin cam alır. Kenar ve yansıma kart boyutuyla ölçeklenir.
    private float bannerA = .55f;  // seçili değilken afişin opaklığı (parlaklığa göre .50–.66)
    private float rimW;            // cam kenar kalınlığı (köşe yarıçapına oranlı)
    private int rimA;              // cam kenar saydamlığı
    private BitmapShader bs;
    private float f, imgA = 1f;
    private boolean moving, moveV;
    private float rc;   // 0 normal, 1 geride/soluk (Favoriler'de odak başka karttayken)
    private boolean crispRecede = true; // Favorilerde ikon netliği: kartın kendisi solsa da ikon tam opak kalabilir
    private ValueAnimator va, fa, ra, pulseAnim;
    /** true: odaktayken kalp atışı gibi hafifçe nabız atar (yalnızca favoriler satırı). */
    boolean pulse;
    private float pv;                           // kalp atışı eğrisi (0..1)

    TileView(Context c, App a, int kind, boolean always, int cellW, int dw, int dh) {
        super(c);
        app = a; this.kind = kind; this.always = always;
        tw = Ui.dp(dw); th = Ui.dp(dh);
        pad = Ui.dp(14);
        vw = Math.max(tw + 2 * pad, cellW > 0 ? Ui.dp(cellW) : 0);
        vh = pad + th + Ui.dp(32);
        iconPx = Math.round(Math.min(tw, th) * (kind == BANNER ? .58f : .74f));
        rad = Ui.dp(kind == BANNER ? 14 : 20);
        grow = kind == BANNER ? .075f : .09f;
        r.set((vw - tw) / 2f, pad, (vw + tw) / 2f, pad + th);

        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tp.setTextSize(Ui.dp(kind == BANNER ? 14 : 12.5f));
        tp.setColor(0xFFFFFFFF);
        tp.setShadowLayer(Ui.dp(3), 0, Ui.dp(1), 0xB0000000);
        lblBelow = TextUtils.ellipsize(a.label, tp, vw - Ui.dp(8), TextUtils.TruncateAt.END).toString();
        lblIn = TextUtils.ellipsize(a.label, tp, tw - Ui.dp(20), TextUtils.TruncateAt.END).toString();

        setPivotX(vw / 2f);
        setPivotY(pad + th / 2f);
        setFocusable(true);
        setClickable(true);
        setDefaultFocusHighlightEnabled(false);
        setContentDescription(a.label);
        buildPlate();
    }

    /** Plakanın, odak büyütmesi dahil, bu görünümün koordinatlarındaki dikdörtgeni (cam plaka bunun üstüne oturur). */
    void plateRect(RectF o) {
        float s = getScaleX(), px = getPivotX(), py = getPivotY();
        o.set(px + (r.left - px) * s, py + (r.top - py) * s, px + (r.right - px) * s, py + (r.bottom - py) * s);
    }

    float plateRadius() { return rad * getScaleX(); }

    boolean wantsBanner() { return kind == BANNER && app.type == App.APP; }

    void setImg(Icons.Img i, boolean animate) {
        img = i;
        buildPlate();
        bindShader();
        if (fa != null) fa.cancel();
        if (animate) {
            imgA = 0f;
            fa = Ui.anim(0f, 1f, 220, a -> { imgA = (float) a.getAnimatedValue(); invalidate(); });
        } else imgA = 1f;
        invalidate();
    }

    void setMoving(boolean m, boolean vert) { moving = m; moveV = m && vert; invalidate(); }

    private void applyScale() {
        float s = 1f + grow * f + .028f * pv * f - .07f * rc;
        setScaleX(s);
        setScaleY(s);
        setAlpha(crispRecede ? 1f : 1f - .5f * rc);
    }

    /** Favorilerde net ikonlar için kartın genel alfa solmasını devre dışı bırakır. */
    void setCrispRecede(boolean crisp) {
        crispRecede = crisp;
        applyScale();
    }

    /** Odaktaki karta göre geri çekil (1) ya da normale dön (0). */
    void setRecede(float target) {
        if (target == rc && (ra == null || !ra.isRunning())) return;
        if (ra != null) ra.cancel();
        ra = Ui.anim(rc, target, 200, a -> { rc = (float) a.getAnimatedValue(); applyScale(); });
    }

    private void buildPlate() {
        int base = app.type == App.APP ? (img != null && !img.banner ? img.tint : 0xFF1E2538)
                : app.type == App.INPUT ? 0xFF1B2A4A : 0xFF263052;
        // Favori kartlarının eski cam/şeffaf görünümü: arka planı tamamen kapatmak yerine alfa kullan.
        int top = Ui.alpha(Ui.mix(base, 0xFFFFFFFF, .08f), 205);
        int bottom = Ui.alpha(Ui.mix(base, 0xFF000000, .22f), 178);
        plate = new LinearGradient(0, r.top, 0, r.bottom, top, bottom, Shader.TileMode.CLAMP);
        // Cam: uygulamanın renginden yalnızca bir iz taşıyan, yukarıdan aşağı incelen yarı saydam beyaz.
        float lum = img != null && img.banner ? bannerLuma(img.bm) : luma(base);   // 0 koyu .. 1 açık
        float k = 1f - .55f * lum;                                // cam yoğunluğu
        int gTop = Ui.alpha(Ui.mix(0xFFFFFFFF, base, .25f), Math.round(88 * k));
        int gBot = Ui.alpha(Ui.mix(0xFFFFFFFF, base, .40f), Math.round(36 * k));
        glass = new LinearGradient(0, r.top, 0, r.bottom, gTop, gBot, Shader.TileMode.CLAMP);
        sheen = new LinearGradient(0, r.top, 0, r.top + th * .48f,
                Ui.alpha(0xFFFFFFFF, Math.round(80 * k)), 0x00FFFFFF, Shader.TileMode.CLAMP);
        bannerA = .50f + .16f * lum;
        rimW = Math.max(Ui.dp(1f), rad * .065f);
        rimA = Math.round(85 + 30 * (1f - lum));
    }

    /** Afişin ortalama parlaklığı: görsel 1 piksele küçültülüp okunur (kart başına bir kez). */
    private static float bannerLuma(android.graphics.Bitmap bm) {
        android.graphics.Bitmap one = android.graphics.Bitmap.createScaledBitmap(bm, 1, 1, true);
        float l = luma(one.getPixel(0, 0));
        if (one != bm) one.recycle();
        return l;
    }

    /** Algılanan parlaklık (0..1). */
    private static float luma(int c) {
        return (.299f * ((c >> 16) & 255) + .587f * ((c >> 8) & 255) + .114f * (c & 255)) / 255f;
    }

    private void bindShader() {
        if (img == null || !img.banner) { bs = null; return; }
        bs = new BitmapShader(img.bm, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mx.setScale(tw / (float) img.bm.getWidth(), th / (float) img.bm.getHeight());
        mx.postTranslate(r.left, r.top);
        bs.setLocalMatrix(mx);
        // Not: süzme (filtering) Paint'taki FILTER_BITMAP_FLAG ile zaten etkin; SS katı çözünürlük
        // kart boyutuna yumuşakça iner -> odakta net ama pürüzsüz.
    }

    private boolean labelInside() {
        return kind == BANNER && (app.type != App.APP || (img != null && img.label));
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(vw, vh); }

    @Override protected void onFocusChanged(boolean gained, int dir, Rect prev) {
        super.onFocusChanged(gained, dir, prev);
        if (va != null) va.cancel();
        va = Ui.anim(f, gained ? 1f : 0f, gained ? 150 : 110, a -> {
            f = (float) a.getAnimatedValue();
            applyScale();
            invalidate();
        });
        stopPulse();
        if (gained && pulse) startPulse();
    }

    /** Çift vuruşlu "kalp atışı" eğrisi: iki kısa yükseliş, ardından dinlenme. t: 0..1 */
    private static float beat(float t) {
        float a = (t - .20f) / .12f, b = (t - .50f) / .15f;      // geniş, yumuşak tepeler
        return (float) (Math.exp(-a * a) + .45 * Math.exp(-b * b));
    }

    private void startPulse() {
        pulseAnim = ValueAnimator.ofFloat(0f, 1f);
        pulseAnim.setDuration(3000);
        pulseAnim.setStartDelay(300);
        pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnim.setInterpolator(new LinearInterpolator());
        pulseAnim.addUpdateListener(a -> { pv = beat((float) a.getAnimatedValue()); applyScale(); invalidate(); });
        pulseAnim.start();
    }

    private void stopPulse() {
        if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
        pv = 0f;
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (va != null) va.cancel();
        if (fa != null) fa.cancel();
        if (ra != null) ra.cancel();
        stopPulse();
    }

    @Override protected void onDraw(Canvas c) {
        boolean inside = labelInside();
        // 0) seçili kartın arkasında yumuşak gölge (çok katmanlı, aşağı doğru kayık)
        if (f > .01f) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            float dy = Ui.dp(5);
            for (int i = 4; i >= 1; i--) {
                float e = i * Ui.dp(2.4f);
                r2.set(r.left - e, r.top - e + dy, r.right + e, r.bottom + e + dy);
                p.setColor((int) (f * 30) << 24);
                c.drawRoundRect(r2, rad + e, rad + e, p);
            }
        }
        // 1) plaka: seçili değilken cam, odaklandıkça dolu renkli plakaya geçer
        float g = 1f - f;                                        // cam oranı
        p.setStyle(Paint.Style.FILL);
        if (g > .01f) {
            p.setShader(glass);
            p.setAlpha((int) (255 * g));
            c.drawRoundRect(r, rad, rad, p);
        }
        if (f > .01f) {
            p.setShader(plate);
            p.setAlpha((int) (255 * f));
            c.drawRoundRect(r, rad, rad, p);
        }
        p.setShader(null);
        p.setAlpha(255);

        // 2) içerik
        float cx = r.centerX(), cy = inside ? r.top + th * .40f : r.centerY();
        if (app.type == App.APP) {
            if (img != null) {
                if (img.banner && bs != null) {
                    p.setShader(bs);
                    p.setAlpha((int) (255 * imgA * (bannerA + (1f - bannerA) * f)));
                    c.drawRoundRect(r, rad, rad, p);
                    p.setShader(null);
                } else {
                    // Süresiz örnekli bitmap hedefe küçülterek çizilir: odak büyütmesinde bile net kalır
                    p.setAlpha((int) (255 * imgA));
                    float half = iconPx / 2f;
                    r2.set(cx - half, cy - half, cx + half, cy + half);
                    c.drawBitmap(img.bm, null, r2, p);
                }
                p.setAlpha(255);
            }
        } else {
            float u = Math.min(tw, th) / 100f;
            c.save();
            c.translate(cx, cy);
            c.scale(u, u);
            p.setColor(0xFFFFFFFF);
            if (app.type == App.INPUT) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(3.2f);
                p.setStrokeCap(Paint.Cap.ROUND);
                r2.set(-19, -14, 19, 10);
                c.drawRoundRect(r2, 4, 4, p);
                c.drawLine(-9, 17, 9, 17, p);
            } else {
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) {
                    float x = (i & 1) == 0 ? -18 : 3, y = (i & 2) == 0 ? -18 : 3;
                    r2.set(x, y, x + 15, y + 15);
                    c.drawRoundRect(r2, 4, 4, p);
                }
            }
            c.restore();
            p.setStyle(Paint.Style.FILL);
        }

        // 3) cam yüzeyi: üst yarıda yumuşak yansıma ve ince açık kenar (seçili kartta kaybolur)
        if (g > .01f) {
            p.setShader(sheen);
            p.setAlpha((int) (255 * g));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(rimW);
            p.setColor(Ui.alpha(0xFFFFFFFF, (int) (rimA * g)));
            float h = rimW / 2f;
            r2.set(r.left + h, r.top + h, r.right - h, r.bottom - h);
            c.drawRoundRect(r2, rad - h, rad - h, p);
            p.setStyle(Paint.Style.FILL);
        }

        // 4) odak: gölge/bulut gibi yumuşak parıltı (çizgi yok). Kalp atışında hafifçe dağılıp toparlanır
        if (f > .01f) {
            float spread = 1f + .9f * pv, fade = 1f - .35f * pv;
            final int n = 9;
            final float step = Ui.dp(.85f) * spread;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(step * 1.6f);                       // komşu katmanlar üst üste biner: geçiş pürüzsüz
            for (int i = n - 1; i >= 0; i--) {                   // dıştan içe: kenara yaklaştıkça yoğunlaşır
                float e = (i + .5f) * step;
                float k = 1f - (i + .5f) / n;
                r2.set(r.left - e, r.top - e, r.right + e, r.bottom + e);
                p.setColor(Ui.alpha(Ui.accent, (int) (f * fade * 150f * k * k)));
                c.drawRoundRect(r2, rad + e, rad + e, p);
            }
            p.setStyle(Paint.Style.FILL);
        }

        // 5) taşıma okları
        if (moving) {
            p.setColor(Ui.accent);
            float s = Ui.dp(7), cyy = r.centerY();
            pa.reset();
            pa.moveTo(r.left - Ui.dp(5), cyy); pa.lineTo(r.left - Ui.dp(5) + s, cyy - s); pa.lineTo(r.left - Ui.dp(5) + s, cyy + s); pa.close();
            pa.moveTo(r.right + Ui.dp(5), cyy); pa.lineTo(r.right + Ui.dp(5) - s, cyy - s); pa.lineTo(r.right + Ui.dp(5) - s, cyy + s); pa.close();
            if (moveV) {
                float cxx = r.centerX();
                pa.moveTo(cxx, r.top - Ui.dp(5)); pa.lineTo(cxx - s, r.top - Ui.dp(5) + s); pa.lineTo(cxx + s, r.top - Ui.dp(5) + s); pa.close();
                pa.moveTo(cxx, r.bottom + Ui.dp(5)); pa.lineTo(cxx - s, r.bottom + Ui.dp(5) - s); pa.lineTo(cxx + s, r.bottom + Ui.dp(5) - s); pa.close();
            }
            c.drawPath(pa, p);
        }

        // 6) etiket
        if (inside) {
            tp.setAlpha(255);
            c.drawText(lblIn, cx, r.bottom - Ui.dp(13), tp);
        } else {
            float a = always ? 1f : f;
            if (a > .01f) {
                tp.setAlpha((int) (255 * a));
                c.drawText(lblBelow, vw / 2f, pad + th + Ui.dp(21), tp);
            }
        }
    }
}
