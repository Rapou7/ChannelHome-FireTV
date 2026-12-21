package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/**
 * Translucent cyan Wii selection glow following the exact WiiShape squircle curve.
 * Cached in a hardware layer so sliding between channels stays locked at 60 fps.
 */
public class GlassView extends View {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specular = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final Path glowPath = new Path();
    private final float density;
    private int glowRgb = 0x00BFFF;
    private int glowAlpha = 0x80;

    public GlassView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(3.2f * density);
        rim.setColor(0xFF00BDF5);
        glow.setStyle(Paint.Style.STROKE);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    void setAccent(int argb) {
        if (argb == 0) {
            glowRgb = 0x00BFFF;
            glowAlpha = 0x80;
            rim.setColor(0xFF00BDF5);
        } else {
            glowRgb = argb & 0x00FFFFFF;
            glowAlpha = 0x70;
            int r = (((glowRgb >> 16) & 0xFF) + 255 * 2) / 3;
            int g = (((glowRgb >> 8) & 0xFF) + 255 * 2) / 3;
            int b = ((glowRgb & 0xFF) + 255 * 2) / 3;
            rim.setColor(0xE6000000 | (r << 16) | (g << 8) | b);
        }
        invalidate();
    }

    private final SpringAnimation slideX = new SpringAnimation(this, DynamicAnimation.TRANSLATION_X);
    private final SpringAnimation slideY = new SpringAnimation(this, DynamicAnimation.TRANSLATION_Y);
    private boolean tracking;
    private boolean motion;

    void configure(boolean animate, boolean advanced) {
        motion = animate;
        for (SpringAnimation spring : new SpringAnimation[]{slideX, slideY}) {
            spring.setSpring(new SpringForce().setStiffness(advanced ? 320f : 260f)
                    .setDampingRatio(advanced ? .76f : .58f));
        }
    }

    void follow(View card) {
        int[] tile = new int[2];
        int[] scene = new int[2];
        card.getLocationInWindow(tile);
        ((View) getParent()).getLocationInWindow(scene);
        int bleed = Math.round(12f * density);
        int w = card.getWidth() + bleed;
        int h = card.getHeight() + bleed;
        float x = tile[0] - scene[0] - bleed / 2f;
        float y = tile[1] - scene[1] - bleed / 2f;
        ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            setLayoutParams(lp);
        }
        if (motion && tracking) {
            // Retarget the same springs so rapid D-pad taps preserve velocity.
            slideX.animateToFinalPosition(x);
            slideY.animateToFinalPosition(y);
        } else {
            animate().cancel();
            setTranslationX(x);
            setTranslationY(y);
            if (motion) animate().alpha(1f).setDuration(180).start();
            else setAlpha(1f);
        }
        tracking = true;
    }

    void hideCursor(boolean fade) {
        slideX.cancel();
        slideY.cancel();
        tracking = false;
        animate().cancel();
        if (motion && fade) animate().alpha(0f).setDuration(160).start();
        else setAlpha(0f);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        fill.setShader(new LinearGradient(0, 0, 0, h, 0x0CFFFFFF, 0x12FFFFFF, Shader.TileMode.CLAMP));
        specular.setShader(new LinearGradient(0, 0, 0, h * 0.45f, 0x26FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        float inset = 6f * density;
        rect.set(inset, inset, w - inset, h - inset);
        WiiShape.squircle(path, rect.left, rect.top, rect.right, rect.bottom, WiiShape.EXP_TILE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (rect.width() <= 0f || rect.height() <= 0f) return;
        for (int i = 1; i <= 3; i++) {
            glow.setStrokeWidth(i * 2f * density);
            glow.setColor((glowAlpha / i) << 24 | glowRgb);
            float o = i * density;
            WiiShape.squircle(glowPath, rect.left - o, rect.top - o, rect.right + o, rect.bottom + o, WiiShape.EXP_TILE);
            canvas.drawPath(glowPath, glow);
        }

        canvas.drawPath(path, fill);

        canvas.save();
        canvas.clipRect(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.45f);
        canvas.drawPath(path, specular);
        canvas.restore();

        canvas.drawPath(path, rim);
    }
}
