package com.aya.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.animation.ValueAnimator;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import java.util.function.IntConsumer;

/** Ayar / menü satırı: etiket, değer, anahtar (switch), renk örneği veya ok. */
final class Row extends View {
    String label, value = "";
    boolean sw, on, chev;
    int swatch;
    Runnable click;
    IntConsumer adj;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float f;              // odak animasyonu 0..1
    private ValueAnimator va;

    Row(Context c, String label) {
        super(c);
        this.label = label;
        setFocusable(true);
        setClickable(true);
        setDefaultFocusHighlightEnabled(false);
        setOnClickListener(v -> {
            if (click != null) click.run();
            else if (adj != null) adj.accept(1);
        });
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.ps(50));
    }

    @Override protected void onFocusChanged(boolean gained, int dir, Rect prev) {
        super.onFocusChanged(gained, dir, prev);
        if (va != null) va.cancel();
        va = Ui.anim(f, gained ? 1f : 0f, 160, a -> { f = (float) a.getAnimatedValue(); invalidate(); });
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (va != null) va.cancel(); }

    @Override public boolean onKeyDown(int k, KeyEvent e) {
        if (adj != null && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            adj.accept(k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            return true;
        }
        return super.onKeyDown(k, e);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float rad = Ui.ps(16);
        // Cam satır: odak dışında sade, odakta vurgu rengine yumuşak geçiş + ince vurgu çerçevesi.
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.mix(0x14FFFFFF, Ui.mix(0xFF2E2D3A, Ui.accent, .30f), f));
        r.set(Ui.ps(2), Ui.ps(3), w - Ui.ps(2), h - Ui.ps(3));
        c.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.ps(.8f + .9f * f));
        p.setColor(Ui.mix(0x1FFFFFFF, Ui.alpha(Ui.accent, 235), f));
        c.drawRoundRect(r, rad, rad, p);
        if (f > .01f) {   // sol kenarda küçük vurgu çizgisi
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.alpha(Ui.accent, (int) (255 * f)));
            float bh = (h - Ui.ps(22)) * f;
            r.set(Ui.ps(7), h / 2f - bh / 2, Ui.ps(10), h / 2f + bh / 2);
            c.drawRoundRect(r, Ui.ps(2), Ui.ps(2), p);
        }
        int fg = 0xFFF8F4F7;
        int fg2 = Ui.mix(0xFFA9A6B4, 0xFFF4F0F8, f);
        float base = h / 2f + Ui.ps(5.5f);
        float right = w - Ui.ps(18);

        if (chev) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.ps(2));
            p.setColor(fg2);
            float cy = h / 2f, s = Ui.ps(5), dx = Ui.ps(3) * f;
            c.drawLine(right - s + dx, cy - s, right + dx, cy, p);
            c.drawLine(right + dx, cy, right - s + dx, cy + s, p);
            right -= Ui.ps(16);
        }
        if (sw) {
            float tw = Ui.ps(42), th = Ui.ps(24), cy = h / 2f;
            r.set(right - tw, cy - th / 2, right, cy + th / 2);
            p.setStyle(Paint.Style.FILL);
            p.setColor(on ? Ui.accent : 0x33FFFFFF);
            c.drawRoundRect(r, th / 2, th / 2, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(on ? right - th / 2 : right - tw + th / 2, cy, th / 2 - Ui.ps(3), p);
            right -= tw + Ui.ps(10);
        }
        if (swatch != 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.ps(2));
            p.setColor(Ui.alpha(0xFFFFFFFF, (int) (60 + 150 * f)));
            c.drawCircle(right - Ui.ps(10), h / 2f, Ui.ps(12), p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(swatch);
            c.drawCircle(right - Ui.ps(10), h / 2f, Ui.ps(9), p);
            right -= Ui.ps(30);
        }
        // "●" etiketi seçili seçeneği gösterir: metin yerine vurgu renginde nokta olarak çizilir.
        String val = value == null ? "" : value;
        boolean sel = val.endsWith("●");
        if (sel) {
            val = val.substring(0, val.length() - 1).trim();
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.accent);
            c.drawCircle(right - Ui.ps(5), h / 2f, Ui.ps(5), p);
            right -= Ui.ps(18);
        }
        p.setStyle(Paint.Style.FILL);
        p.setTextSize(Ui.pt(15));
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(fg2);
        if (!val.isEmpty()) {
            String v = TextUtils.ellipsize(val, new android.text.TextPaint(p), w * .4f, TextUtils.TruncateAt.END).toString();
            c.drawText(v, right, base, p);
            right -= p.measureText(v) + Ui.ps(12);
        }
        p.setTextSize(Ui.pt(16));
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(fg);
        float labelX = Ui.ps(18) + Ui.ps(4) * f;
        String l = TextUtils.ellipsize(label, new android.text.TextPaint(p), Math.max(Ui.ps(60), right - labelX - Ui.ps(8)), TextUtils.TruncateAt.END).toString();
        c.drawText(l, labelX, base, p);
    }
}
