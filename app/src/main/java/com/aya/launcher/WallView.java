package com.aya.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.RenderEffect;
import android.os.Build;
import android.view.View;

/** Duvar kağıdı: yerleşik gradyanlar veya fotoğraf (çapraz geçişli) + okunabilirlik gölgeleri. */
final class WallView extends View {
    // {üst-sol, orta, alt-sağ, parıltı}
    private static final int[][] G = {
            {0xFF0B1020, 0xFF141C3A, 0xFF1B0F33, 0xFF4C6FFF},
            {0xFF1A0B0F, 0xFF2D1218, 0xFF3B1A0C, 0xFFFF6A3D},
            {0xFF06130F, 0xFF0B2A22, 0xFF0A1F2E, 0xFF22C58B},
            {0xFF04121F, 0xFF0A2540, 0xFF0B3250, 0xFF29B6F6},
            {0xFF120A24, 0xFF24104A, 0xFF3A1456, 0xFFB06BFF},
            {0xFF0E0F12, 0xFF191B20, 0xFF22252C, 0xFF9AA4B2}};

    private Bitmap cur, next;
    private float fade, dim = .2f, ui = 1f;
    private int blurRadius = 0;
    private boolean transitions = true;
    private int preset;
    private Shader bg, glow1, glow2, topS, botS;
    private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG), fp = new Paint(), dp = new Paint(), sp = new Paint();
    private final Matrix m = new Matrix();
    private ValueAnimator fa, ua;

    WallView(Context c) { super(c); setWillNotDraw(false); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { build(); }

    private void build() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        int[] g = G[preset % G.length];
        bg = new LinearGradient(0, 0, w, h, new int[]{g[0], g[1], g[2]}, null, Shader.TileMode.CLAMP);
        glow1 = new RadialGradient(w * .8f, h * .15f, w * .55f, Ui.alpha(g[3], 95), Ui.alpha(g[3], 0), Shader.TileMode.CLAMP);
        glow2 = new RadialGradient(w * .1f, h, w * .5f, Ui.alpha(g[3], 60), Ui.alpha(g[3], 0), Shader.TileMode.CLAMP);
        topS = new LinearGradient(0, 0, 0, h * .3f, 0x99000000, 0, Shader.TileMode.CLAMP);
        botS = new LinearGradient(0, h * .4f, 0, h, 0, 0xE6000000, Shader.TileMode.CLAMP);
    }

    void setPreset(int i) { preset = i; build(); invalidate(); }
    void setDim(float d) { dim = d; invalidate(); }
    void setBlur(int radius) {
        blurRadius = Math.max(0, Math.min(24, radius));
        if (Build.VERSION.SDK_INT >= 31) {
            setRenderEffect(blurRadius == 0 ? null : RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP));
        }
        invalidate();
    }
    void setTransitions(boolean enabled) { transitions = enabled; }
    void clear() { if (fa != null) fa.cancel(); cur = null; next = null; invalidate(); }

    void show(Bitmap b) {
        if (b == null) return;
        if (fa != null) fa.cancel();            // onAnimationEnd -> cur = next
        if (!transitions) {
            cur = b; next = null; fade = 0f; invalidate(); return;
        }
        next = b;
        fade = 0f;
        fa = ValueAnimator.ofFloat(0f, 1f);
        fa.setDuration(cur == null ? 500 : 700);
        fa.addUpdateListener(a -> { fade = (float) a.getAnimatedValue(); invalidate(); });
        fa.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (next != null) { cur = next; next = null; }
                fade = 0f;
                invalidate();
            }
        });
        fa.start();
    }

    void animUi(float to) {
        if (ua != null) ua.cancel();
        ua = Ui.anim(ui, to, 350, a -> { ui = (float) a.getAnimatedValue(); invalidate(); });
    }

    private void fill(Canvas c, Shader s) { fp.setShader(s); c.drawRect(0, 0, getWidth(), getHeight(), fp); }

    private void bmp(Canvas c, Bitmap b, int a) {
        float s = Math.max(getWidth() / (float) b.getWidth(), getHeight() / (float) b.getHeight());
        m.setScale(s, s);
        m.postTranslate((getWidth() - b.getWidth() * s) / 2f, (getHeight() - b.getHeight() * s) / 2f);
        bp.setAlpha(a);
        c.drawBitmap(b, m, bp);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (bg == null) return;
        if (cur == null) { fill(c, bg); fill(c, glow1); fill(c, glow2); } else bmp(c, cur, 255);
        if (next != null) bmp(c, next, (int) (255 * fade));
        if (dim > 0f) {
            dp.setShader(null);
            dp.setColor(Color.argb((int) (dim * ui * 255), 0, 0, 0));
            c.drawRect(0, 0, w, h, dp);
        }
        sp.setShader(topS); sp.setAlpha((int) (255 * ui));
        c.drawRect(0, 0, w, h * .3f, sp);
        sp.setShader(botS); sp.setAlpha((int) (255 * ui));
        c.drawRect(0, h * .4f, w, h, sp);
    }
}
