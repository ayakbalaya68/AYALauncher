package com.aya.launcher;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Aynı boyutlu çocukları satır satır dizer (satır başına {@link #cols} adet). Tek satır ortalanır; çok satırda hücreler soldan sağa dolar. */
final class FlowLayout extends ViewGroup {
    int cols = 1;

    FlowLayout(Context c) {
        super(c);
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override protected void onMeasure(int ws, int hs) {
        int n = getChildCount(), cw = 0, ch = 0;
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i);
            v.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
            cw = Math.max(cw, v.getMeasuredWidth());
            ch = Math.max(ch, v.getMeasuredHeight());
        }
        int rows = (n + cols - 1) / cols;
        // Yatay kaydırıcının içinde (UNSPECIFIED) tüm satır kadar genişler; aksi halde verilen genişliği doldurur.
        int w = MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED ? Math.min(cols, n) * cw : MeasureSpec.getSize(ws);
        setMeasuredDimension(w, rows * ch);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int n = getChildCount(), w = r - l, rows = (n + cols - 1) / cols;
        for (int i = 0; i < n; i += cols) {
            int cnt = Math.min(cols, n - i);
            View first = getChildAt(i);
            int cw = first.getMeasuredWidth(), chh = first.getMeasuredHeight();
            int x = (w - (rows == 1 ? cnt : cols) * cw) / 2, y = (i / cols) * chh;
            for (int j = 0; j < cnt; j++, x += cw) getChildAt(i + j).layout(x, y, x + cw, y + chh);
        }
    }
}
