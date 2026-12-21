package com.gathin.tvhome;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Curved concave Wii Menu arrowhead chevron (matches native Dolphin screenshot),
 * with calm floating inward bob, edge slide, and select halo pulse.
 */
public final class WiiArrowView extends View {
    private static final TimeInterpolator HERMITE = t -> t * t * (3f - 2f * t);
    private static final long LOOP_TOTAL_MS = 1800L;
    private static final long SLIDE_MS = 220L;
    private static final long PULSE_MS = 460L;

    private boolean left;
    private boolean shown = true;
    private final float d;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerGloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path chevron = new Path();
    private float bobPx;
    private float pulseScale = 1f;
    private float pulseAlpha;
    private float pulseRadius;
    private ValueAnimator bobAnim;
    private ValueAnimator pulseAnim;

    public WiiArrowView(Context c, boolean left) {
        super(c);
        this.left = left;
        this.d = c.getResources().getDisplayMetrics().density;
        init();
    }

    public WiiArrowView(Context c, AttributeSet attrs) {
        super(c, attrs);
        this.d = c.getResources().getDisplayMetrics().density;
        init();
    }

    private void init() {
        setClickable(true);
        setSoundEffectsEnabled(false);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(1.45f * d);
        border.setStrokeJoin(Paint.Join.ROUND);
        border.setStrokeCap(Paint.Cap.ROUND);
        border.setColor(0xff1762a1);
        innerGloss.setStyle(Paint.Style.STROKE);
        innerGloss.setStrokeWidth(1.2f * d);
        innerGloss.setColor(0x70FFFFFF);
        setClipToOutline(false);
    }

    public void setDirection(boolean left) {
        if (this.left == left) return;
        this.left = left;
        rebuildPath(getWidth(), getHeight());
        invalidate();
    }

    public void setShown(boolean show, boolean animate) {
        float offX = (left ? -1f : 1f) * 90f * d;
        boolean changed = (show != shown);
        shown = show;
        animate().cancel();
        if (!animate) {
            setTranslationX(show ? 0f : offX);
            setAlpha(show ? 1f : 0f);
            setVisibility(show ? View.VISIBLE : View.INVISIBLE);
            setClickable(show);
            if (show) startBob(); else stopBob();
            return;
        }
        if (show) {
            setVisibility(View.VISIBLE);
            setClickable(true);
            if (changed) {
                setTranslationX(offX);
                setAlpha(0f);
            }
            animate().translationX(0f).alpha(1f).setDuration(MenuTiming.ms(SLIDE_MS))
                    .setInterpolator(HERMITE)
                    .withEndAction(this::startBob)
                    .start();
        } else {
            setClickable(false);
            stopBob();
            animate().translationX(offX).alpha(0f).setDuration(MenuTiming.ms(SLIDE_MS))
                    .setInterpolator(HERMITE)
                    .withEndAction(() -> {
                        if (!shown) setVisibility(View.INVISIBLE);
                    })
                    .start();
        }
    }

    public void pulse() {
        if (pulseAnim != null) pulseAnim.cancel();
        pulseAnim = ValueAnimator.ofFloat(0f, 1f);
        pulseAnim.setDuration(MenuTiming.ms(PULSE_MS));
        pulseAnim.addUpdateListener(anim -> {
            float t = anim.getAnimatedFraction();
            if (t < 0.14f) {
                float u = t / 0.14f;
                pulseAlpha = 0.85f * u;
                pulseScale = 1.0f - 0.16f * u;
                pulseRadius = 0.45f + 0.55f * u;
            } else if (t < 0.36f) {
                float u = (t - 0.14f) / 0.22f;
                pulseAlpha = 0.85f;
                pulseScale = 0.84f + 0.16f * u;
                pulseRadius = 1.0f;
            } else {
                float u = (t - 0.36f) / 0.64f;
                pulseAlpha = 0.85f * (1f - u);
                pulseScale = 1.0f;
                pulseRadius = 1.0f + 0.12f * u;
            }
            invalidate();
        });
        pulseAnim.start();
    }

    private void startBob() {
        if (!isShown() || (bobAnim != null && bobAnim.isRunning())) return;
        bobAnim = ValueAnimator.ofFloat(0f, 1f);
        bobAnim.setInterpolator(new android.view.animation.LinearInterpolator());
        bobAnim.setDuration(MenuTiming.ms(LOOP_TOTAL_MS));
        bobAnim.setRepeatCount(ValueAnimator.INFINITE);
        bobAnim.addUpdateListener(a -> {
            float t = a.getAnimatedFraction();
            float dir = left ? 1f : -1f;
            float maxBob = 3.0f * d;
            float wave = (float) (0.5 - 0.5 * Math.cos(2.0 * Math.PI * t));
            float next = Math.round(dir * maxBob * wave * 4f) / 4f;
            if (next != bobPx) {
                bobPx = next;
                invalidate();
            }
        });
        bobAnim.start();
    }

    private void stopBob() {
        if (bobAnim != null) {
            bobAnim.cancel();
            bobAnim = null;
        }
        bobPx = 0f;
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible && shown) startBob(); else stopBob();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (shown && getVisibility() == View.VISIBLE) startBob();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopBob();
        if (pulseAnim != null) {
            pulseAnim.cancel();
            pulseAnim = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        rebuildPath(w, h);
    }

    private void rebuildPath(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float padX = 5f * d;
        float padY = 6f * d;
        float cy = h * 0.5f;
        // Authentic Wii concave boomerang arrowhead (curved outer flanks + inward curved spine).
        chevron.reset();
        if (left) {
            float tipX = padX;
            float wingX = w - padX;
            float spineX = wingX - (wingX - tipX) * 0.29f;
            chevron.moveTo(wingX, padY);
            chevron.quadTo(tipX + (wingX - tipX) * 0.42f, cy - (cy - padY) * 0.38f, tipX, cy);
            chevron.quadTo(tipX + (wingX - tipX) * 0.42f, cy + (cy - padY) * 0.38f, wingX, h - padY);
            chevron.quadTo(spineX, cy, wingX, padY);
        } else {
            float tipX = w - padX;
            float wingX = padX;
            float spineX = padX + (tipX - wingX) * 0.28f;
            chevron.moveTo(wingX, padY);
            chevron.quadTo(wingX + (tipX - wingX) * 0.58f, cy - (cy - padY) * 0.38f, tipX, cy);
            chevron.quadTo(wingX + (tipX - wingX) * 0.58f, cy + (cy - padY) * 0.38f, wingX, h - padY);
            chevron.quadTo(spineX, cy, wingX, padY);
        }
        chevron.close();
        fill.setShader(new LinearGradient(0, padY, 0, h - padY,
                new int[]{0xff54c9ff, 0xffdcffff, 0xff47c4fa},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        float r = Math.max(w, h) * 0.70f;
        halo.setShader(new RadialGradient(w * 0.5f, cy, r,
                new int[]{0xE8FFFFFF, 0xA032CCFF, 0x0032CCFF},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;
        if (pulseAlpha > 0.01f) {
            c.save();
            c.translate(bobPx, 0f);
            c.scale(pulseRadius, pulseRadius, cx, cy);
            halo.setAlpha(Math.round(pulseAlpha * 255f));
            c.drawCircle(cx, cy, Math.max(getWidth(), getHeight()) * 0.70f, halo);
            c.restore();
        }
        c.save();
        c.translate(bobPx, 0f);
        c.scale(pulseScale, pulseScale, cx, cy);
        c.drawPath(chevron, fill);
        c.drawPath(chevron, border);
        c.restore();
    }
}
