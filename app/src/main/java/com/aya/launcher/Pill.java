package com.aya.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

/** Üst çubuktaki yuvarlak, elle çizilmiş simge düğmesi. */
final class Pill extends View {
    static final int SEARCH = 0, APPS = 1, WIFI = 2, ETH = 3, OFF = 4, GEAR = 5, TV = 6;

    int type;
    boolean badge;   // yeni sürüm için sağ üstte vurgu noktası
    private float f;
    private ValueAnimator va;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private static Path gear;

    Pill(Context c, int type, String desc) {
        super(c);
        this.type = type;
        setFocusable(true);
        setClickable(true);
        setDefaultFocusHighlightEnabled(false);
        setContentDescription(desc);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    private static Path gearPath() {
        if (gear == null) {
            Path g = new Path();
            g.addCircle(12, 12, 6.2f, Path.Direction.CW);
            for (int i = 0; i < 8; i++) {
                Path t = new Path();
                t.addRoundRect(10.4f, 3.0f, 13.6f, 7.4f, 0.8f, 0.8f, Path.Direction.CW);
                Matrix m = new Matrix();
                m.setRotate(i * 45f, 12, 12);
                t.transform(m);
                g.op(t, Path.Op.UNION);
            }
            Path h = new Path();
            h.addCircle(12, 12, 2.6f, Path.Direction.CW);
            g.op(h, Path.Op.DIFFERENCE);
            gear = g;
        }
        return gear;
    }

    @Override protected void onMeasure(int w, int h) { int s = Ui.dp(46); setMeasuredDimension(s, s); }

    @Override protected void onFocusChanged(boolean gained, int dir, Rect prev) {
        super.onFocusChanged(gained, dir, prev);
        if (va != null) va.cancel();
        va = Ui.anim(f, gained ? 1f : 0f, 130, a -> {
            f = (float) a.getAnimatedValue();
            setScaleX(1f + .06f * f);
            setScaleY(1f + .06f * f);
            invalidate();
        });
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (va != null) va.cancel(); }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, rr = Ui.dp(21);
        // Matinee tarzı cam düğme: odak dışında koyu cam + beyaz örtü + parlak kenar;
        // odakta neredeyse opak beyaza döner, simge koyulaşır (Matinee "Bright" stili).
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        if (f > .01f) {
            p.setColor(Ui.alpha(0xFF000000, (int) (70 * f)));
            c.drawCircle(cx, cy + Ui.dp(1.5f), rr, p);
        }
        p.setColor(Ui.mix(0x4D0E1220, 0xFFFFFFFF, f));
        c.drawCircle(cx, cy, rr, p);
        p.setShader(new LinearGradient(0, cy - rr, 0, cy + rr,
                Ui.mix(0x33FFFFFF, 0x00FFFFFF, f), Ui.mix(0x17FFFFFF, 0x24000000, f), Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rr, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(1));
        p.setShader(new LinearGradient(0, cy - rr, 0, cy + rr,
                Ui.mix(0x8CFFFFFF, 0xFFFFFFFF, f), Ui.mix(0x26FFFFFF, 0xCCFFFFFF, f), Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rr - Ui.dp(.5f), p);
        p.setShader(null);
        int fg = Ui.mix(0xF2FFFFFF, 0xFF0E1220, f);
        float s = Ui.dp(19) / 24f;
        c.save();
        c.translate(cx - 12 * s, cy - 12 * s);
        c.scale(s, s);
        p.setColor(fg);
        p.setStrokeWidth(2.2f);
        switch (type) {
            case SEARCH:
                p.setStyle(Paint.Style.STROKE);
                c.drawCircle(10.5f, 10.5f, 5.6f, p);
                c.drawLine(14.7f, 14.7f, 19.5f, 19.5f, p);
                break;
            case APPS:
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) {
                    float x = (i & 1) == 0 ? 4 : 13, y = (i & 2) == 0 ? 4 : 13;
                    r.set(x, y, x + 7, y + 7);
                    c.drawRoundRect(r, 1.8f, 1.8f, p);
                }
                break;
            case GEAR:
                p.setStyle(Paint.Style.FILL);
                c.drawPath(gearPath(), p);
                break;
            case TV:
                p.setStyle(Paint.Style.STROKE);
                r.set(4, 7, 20, 18);
                c.drawRoundRect(r, 2, 2, p);
                c.drawLine(9, 20, 15, 20, p);
                c.drawLine(12, 18, 12, 20, p);
                c.drawLine(8, 4, 12, 7, p);
                c.drawLine(16, 4, 12, 7, p);
                break;
            case ETH:
                p.setStyle(Paint.Style.STROKE);
                r.set(5, 5.5f, 19, 14);
                c.drawRoundRect(r, 2, 2, p);
                c.drawLine(9.5f, 14, 9.5f, 10.5f, p);
                c.drawLine(12, 14, 12, 10.5f, p);
                c.drawLine(14.5f, 14, 14.5f, 10.5f, p);
                c.drawLine(12, 14, 12, 19, p);
                c.drawLine(8, 19, 16, 19, p);
                break;
            default: { // WIFI / OFF
                if (type == OFF) p.setAlpha(110);
                p.setStyle(Paint.Style.STROKE);
                float[] rad = {5f, 9f, 13f};
                for (float q : rad) {
                    r.set(12 - q, 18.5f - q, 12 + q, 18.5f + q);
                    c.drawArc(r, -135, 90, false, p);
                }
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 18.8f, 1.8f, p);
                if (type == OFF) {
                    p.setColor(fg);
                    p.setStyle(Paint.Style.STROKE);
                    c.drawLine(4, 4, 20, 20, p);
                }
            }
        }
        c.restore();
        if (badge) {
            float bx = cx + rr * .72f, by = cy - rr * .72f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF0E1220);
            c.drawCircle(bx, by, Ui.dp(5.5f), p);
            p.setColor(Ui.accent);
            c.drawCircle(bx, by, Ui.dp(4f), p);
        }
    }
}
