package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** Striped menu surface with an inset, curved control shelf. */
public final class ChannelBackdrop extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wave = new Path();
    private LinearGradient surface, shelf;
    private final float d;

    public ChannelBackdrop(Context c, AttributeSet a) {
        super(c, a);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        d = getResources().getDisplayMetrics().density;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float y = h - 149f * d;
        float center = h - 91f * d;
        surface = new LinearGradient(0, 0, w, 0,
                new int[]{0xffe6e6e6, 0xfff0f0f0, 0xffe6e6e6}, null, Shader.TileMode.CLAMP);
        shelf = new LinearGradient(0, y, 0, h,
                new int[]{0xffd5d6da, 0xffdadbe0, 0xffcecfd7},
                new float[]{0f, .52f, 1f}, Shader.TileMode.CLAMP);
        wave.reset();
        wave.moveTo(-8*d, y);
        wave.lineTo(.153f*w, y);
        wave.cubicTo(.231f*w, y, .272f*w, center, .354f*w, center);
        wave.lineTo(.646f*w, center);
        wave.cubicTo(.728f*w, center, .769f*w, y, .847f*w, y);
        wave.lineTo(w+8*d, y);
        wave.lineTo(w+8*d, h+8*d);
        wave.lineTo(-8*d, h+8*d);
        wave.close();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setStyle(Paint.Style.FILL);
        p.setAlpha(255);
        p.setShader(surface);
        c.drawPaint(p);
        p.setShader(null);
        p.setStrokeWidth(1.3f*d);
        for (float y = 0; y < h; y += 4.7f*d) {
            p.setColor(0x55ffffff);
            c.drawLine(0, y, w, y, p);
            p.setColor(0x03000000);
            c.drawLine(0, y+1.6f*d, w, y+1.6f*d, p);
        }
        p.setAlpha(255);
        p.setShader(shelf);
        c.drawPath(wave, p);
        p.setShader(null);
        // Keep the soft shadow a constant distance from the contour, even below the clock.
        c.save();
        c.clipPath(wave);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0x04242835);
        for (int i=1; i<=14; i++) {
            p.setStrokeWidth(8f*d*i);
            c.drawPath(wave, p);
        }
        c.restore();
        p.setStrokeWidth(2.2f*d);
        p.setColor(0xff32bbee);
        c.drawPath(wave, p);
        drawInset(c, h);
        c.save();
        c.scale(-1, 1, w/2f, 0);
        drawInset(c, h);
        c.restore();
    }

    private void drawInset(Canvas c, int h) {
        float cy = h - 85*d;
        p.setStrokeWidth(4*d);
        p.setColor(0x23575a67);
        c.drawRoundRect(-86*d, cy-51*d, 145*d, cy+59*d, 55*d, 55*d, p);
        p.setColor(0x58ffffff);
        c.drawRoundRect(-86*d, cy-55*d, 141*d, cy+55*d, 55*d, 55*d, p);
    }
}
