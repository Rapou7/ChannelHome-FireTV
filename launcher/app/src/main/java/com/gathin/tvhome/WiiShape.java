package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.widget.FrameLayout;
import java.util.HashMap;
import java.util.Map;

/**
 * Strictly convex CRT-screen / Wii squircle geometry + anti-aliased DST_IN mask container.
 * Using a cached ARGB alpha mask with PorterDuff.Mode.DST_IN gives smooth 8-bit subpixel
 * anti-aliased corners on Android 9 (API 28), unlike stencil Canvas.clipPath() which aliases.
 */
final class WiiShape {
    static final float EXP_TILE = 11.2f;
    static final float EXP_SCREEN = 9.5f;
    private static final int SEGMENTS = 128;
    private static final Map<String, Bitmap> MASK_CACHE = new HashMap<>();

    static void squircle(Path out, float left, float top, float right, float bottom, float exp) {
        out.reset();
        float w = right - left;
        float h = bottom - top;
        if (w <= 0f || h <= 0f) return;
        float cx = (left + right) * 0.5f;
        float cy = (top + bottom) * 0.5f;
        float rx = w * 0.5f;
        float ry = h * 0.5f;
        float p = 2f / exp;
        for (int i = 0; i < SEGMENTS; i++) {
            double a = (2.0 * Math.PI * i) / SEGMENTS;
            double ca = Math.cos(a);
            double sa = Math.sin(a);
            float x = cx + (float) (Math.copySign(Math.pow(Math.abs(ca), p), ca) * rx);
            float y = cy + (float) (Math.copySign(Math.pow(Math.abs(sa), p), sa) * ry);
            if (i == 0) out.moveTo(x, y);
            else out.lineTo(x, y);
        }
        out.close();
    }

    private static Bitmap getMask(int w, int h, float exp) {
        String key = w + "x" + h + "@" + Math.round(exp * 10f);
        Bitmap cached = MASK_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        if (MASK_CACHE.size() > 8) MASK_CACHE.clear();
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        Path path = new Path();
        // Tiny 0.5px inset keeps AA feather cleanly inside the bitmap bounds.
        squircle(path, 0.5f, 0.5f, w - 0.5f, h - 0.5f, exp);
        c.drawPath(path, p);
        MASK_CACHE.put(key, bmp);
        return bmp;
    }

    /** FrameLayout that masks all children + background with a razor-smooth AA squircle. */
    public static class SquircleLayout extends FrameLayout {
        private final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private float exp = EXP_TILE;
        private Bitmap mask;

        public SquircleLayout(Context c) {
            super(c);
            init();
        }

        public SquircleLayout(Context c, AttributeSet a) {
            super(c, a);
            init();
        }

        private void init() {
            maskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            setWillNotDraw(false);
        }

        void setExponent(float exp) {
            this.exp = exp;
            if (getWidth() > 0 && getHeight() > 0) {
                mask = getMask(getWidth(), getHeight(), exp);
            }
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w > 0 && h > 0) {
                mask = getMask(w, h, exp);
            }
        }

        @Override
        public void draw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (mask != null && w > 0 && h > 0) {
                int saved = canvas.saveLayer(0f, 0f, w, h, null);
                super.draw(canvas);
                canvas.drawBitmap(mask, 0f, 0f, maskPaint);
                canvas.restoreToCount(saved);
            } else {
                super.draw(canvas);
            }
        }
    }

    /** Smooth AA squircle drawable for a real tile's rim overlay or a scanlined empty Wii slot. */
    static final class SlotDrawable extends Drawable {
        private final float d;
        private final boolean empty;
        private final Path path = new Path();
        private final Path inner = new Path();
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint scan = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap scanTile;

        SlotDrawable(float density, boolean empty) {
            this.d = density;
            this.empty = empty;
            stroke.setStyle(Paint.Style.STROKE);
            innerStroke.setStyle(Paint.Style.STROKE);
            if (empty) {
                // Fine static over a soft scanline pattern, baked once per empty slot.
                int th = Math.max(2, Math.round(4.7f * density));
                scanTile = Bitmap.createBitmap(96, th * 12, Bitmap.Config.ARGB_8888);
                java.util.Random random = new java.util.Random(31);
                for (int y = 0; y < scanTile.getHeight(); y++) {
                    for (int x = 0; x < scanTile.getWidth(); x++) {
                        int v = random.nextInt(19) - 9 + ((y % th) < th/3 ? 9 : -4);
                        scanTile.setPixel(x, y, v > 0 ? (v * 5 << 24) | 0xffffff : -v << 24);
                    }
                }
                mark.setTextSize(34 * density);
                mark.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                mark.setTextAlign(Paint.Align.CENTER);
                mark.setColor(0x0d404040);
                scan.setShader(new BitmapShader(scanTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            }
        }

        @Override
        protected void onBoundsChange(android.graphics.Rect b) {
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            float inset = empty ? 0.75f * d : 1.0f * d;
            squircle(path, b.left + inset, b.top + inset, b.right - inset, b.bottom - inset, EXP_TILE);
            float ii = 2.0f * d;
            squircle(inner, b.left + ii, b.top + ii, b.right - ii, b.bottom - ii, EXP_TILE);
            if (empty) {
                fill.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{0xffcecece, 0xffd6d6d6, 0xffe9e9e9},
                        new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
                sheen.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{0x0CFFFFFF, 0x00FFFFFF, 0x09ffffff},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                stroke.setColor(0xffbcbcbc);
                stroke.setStrokeWidth(1.35f * d);
                innerStroke.setColor(0x66FFFFFF);
                innerStroke.setStrokeWidth(1.0f * d);
            } else {
                sheen.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{0x20FFFFFF, 0x00FFFFFF, 0x10002744},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                stroke.setColor(0xffbcbcbc);
                stroke.setStrokeWidth(1.65f * d);
                innerStroke.setColor(0x32FFFFFF);
                innerStroke.setStrokeWidth(0.9f * d);
            }
        }

        @Override
        public void draw(Canvas c) {
            if (empty) {
                c.drawPath(path, fill);
                c.drawPath(path, scan);
                c.drawText("Wii", getBounds().exactCenterX(), getBounds().exactCenterY()
                        - (mark.ascent() + mark.descent()) * .5f, mark);
                c.drawPath(inner, sheen);
                c.drawPath(inner, innerStroke);
                c.drawPath(path, stroke);
            } else {
                c.drawPath(path, sheen);
                c.drawPath(inner, innerStroke);
                c.drawPath(path, stroke);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
