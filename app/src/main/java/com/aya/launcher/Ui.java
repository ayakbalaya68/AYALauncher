package com.aya.launcher;

import android.animation.ValueAnimator;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

/** Ortak çizim/animasyon yardımcıları. */
final class Ui {
    private Ui() {}

    static float D = 1f;
    static final int[] ACC = {0xFF4C8DFF, 0xFF22C58B, 0xFFFF7A3D, 0xFFB06BFF, 0xFFFF4D8D, 0xFFFFC53D};
    static int accent = ACC[0];

    static final float PS = 0.68f;           // ayar/menü panelleri ölçeği
    static int dp(float v) { return Math.round(v * D); }
    static int ps(float v) { return Math.round(v * D * PS); }
    static int pt(float v) { return Math.round(v * D * 0.85f); }   // panel yazısı

    static int alpha(int c, int a) { return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

    static int mix(int a, int b, float t) {
        return Color.argb(
                (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static GradientDrawable round(int fill, float r, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    /** Matinee tarzı cam yüzey: koyu yarı saydam zemin, üstten alta beyaz örtü ve ince parlak kenar. */
    static android.graphics.drawable.Drawable glass(float r) {
        GradientDrawable base = new GradientDrawable();
        base.setColor(0x4D0E1220);
        base.setCornerRadius(r);
        GradientDrawable veil = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x33FFFFFF, 0x17FFFFFF});
        veil.setCornerRadius(r);
        veil.setStroke(dp(1), 0x4DFFFFFF);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, veil});
    }

    static void inval(View v) {
        v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) inval(g.getChildAt(i));
        }
    }

    static ValueAnimator anim(float from, float to, int ms, ValueAnimator.AnimatorUpdateListener l) {
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(ms);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(l);
        a.start();
        return a;
    }
}
