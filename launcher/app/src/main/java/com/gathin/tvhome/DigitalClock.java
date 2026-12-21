package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.widget.TextClock;

/**
 * Wii Menu style flat-bevel 7-segment clock with a smoothly pulsing colon (iplClock.cpp:150).
 * Matches the bold, soft-grey rectangular segments of the real Wii System Menu.
 */
public class DigitalClock extends TextClock {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path seg = new Path();
    // bit order: a(top), b(tr), c(br), d(bot), e(bl), f(tl), g(mid)
    private final int[] digits = {63, 6, 91, 79, 102, 109, 125, 7, 127, 111};
    private final Runnable colonTick = this::invalidate;

    public DigitalClock(Context c, AttributeSet a) {
        super(c, a);
        ink.setColor(0xFF9C9EA3);
        ink.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(colonTick);
        super.onDetachedFromWindow();
    }

    private void drawHSeg(Canvas c, float x, float y, float w, float t) {
        float r = t * 0.45f;
        c.drawRoundRect(x, y, x + w, y + t, r, r, ink);
    }

    private void drawVSeg(Canvas c, float x, float y, float h, float t) {
        float r = t * 0.45f;
        c.drawRoundRect(x, y, x + t, y + h, r, r, ink);
    }

    @Override
    protected void onDraw(Canvas c) {
        String s = getText().toString();
        float d = getResources().getDisplayMetrics().density;
        // Real Wii Menu colon blinks every 2s (iplClock.cpp:150) with a crisp, snappy fade.
        long ms = System.currentTimeMillis() % 2000L;
        float colonAlpha;
        if (ms < 800L) colonAlpha = 1f;
        else if (ms < 900L) colonAlpha = 1f - (ms - 800L) / 100f;
        else if (ms < 1700L) colonAlpha = 0f;
        else if (ms < 1800L) colonAlpha = (ms - 1700L) / 100f;
        else colonAlpha = 1f;

        // Exact proportions measured from real Wii Menu 19:15 close-up (scaled to dh = 36 dp).
        boolean hasMeridiem = s.contains(" ");
        float dh = 36f, dw = 23.8f, t = 5.4f;
        float digitGap = 4.2f;
        float colonSlot = 5.8f, colonGap = 7.8f;
        float totalW = 0f;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            int dval = Character.digit(ch, 10);
            if (dval >= 0) {
                totalW += dw;
                if (i + 1 < s.length() && Character.digit(s.charAt(i + 1), 10) >= 0) {
                    totalW += digitGap;
                }
            } else if (ch == ':') {
                totalW += colonGap + colonSlot + colonGap;
            } else {
                totalW += hasMeridiem ? 28f : 0f;
                break;
            }
        }

        c.save();
        c.scale(d, d);
        c.translate(getWidth() / d * 0.5f - totalW * 0.5f, 6f);
        ink.setTextSize(15f);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            int n = Character.digit(ch, 10);
            if (n >= 0) {
                ink.setAlpha(255);
                int mask = digits[n];
                float midY = (dh - t) * 0.5f;
                float inset = t * 0.92f;
                float hLen = dw - 2f * inset;
                if (n == 1) {
                    // Centered vertical segments inside the uniform Wii digit box.
                    float ox = (dw - t) * 0.5f;
                    float mid = dh * 0.5f;
                    float midGap = 1.1f;
                    drawVSeg(c, ox, 0.4f, mid - midGap - 0.4f, t);                     // b
                    drawVSeg(c, ox, mid + midGap, dh - 0.4f - (mid + midGap), t);      // c
                } else {
                    float vOff = t * 0.92f;
                    float vLen = midY - vOff + t * 0.08f;
                    if ((mask & 1) != 0)  drawHSeg(c, inset, 0f, hLen, t);                   // a
                    if ((mask & 2) != 0)  drawVSeg(c, dw - t, vOff, vLen, t);                // b
                    if ((mask & 4) != 0)  drawVSeg(c, dw - t, dh - vOff - vLen, vLen, t);    // c
                    if ((mask & 8) != 0)  drawHSeg(c, inset, dh - t, hLen, t);               // d
                    if ((mask & 16) != 0) drawVSeg(c, 0f, dh - vOff - vLen, vLen, t);        // e
                    if ((mask & 32) != 0) drawVSeg(c, 0f, vOff, vLen, t);                    // f
                    if ((mask & 64) != 0) drawHSeg(c, inset, midY, hLen, t);                 // g
                }
                c.translate(dw, 0f);
                if (i + 1 < s.length() && Character.digit(s.charAt(i + 1), 10) >= 0) {
                    c.translate(digitGap, 0f);
                }
            } else if (ch == ':') {
                c.translate(colonGap, 0f);
                int a = Math.round(colonAlpha * 255f);
                if (a > 0) {
                    ink.setAlpha(a);
                    float cx = colonSlot * 0.5f;
                    float r = colonSlot * 0.5f;
                    c.drawCircle(cx, dh * 0.297f, r, ink);
                    c.drawCircle(cx, dh * 0.703f, r, ink);
                    ink.setAlpha(255);
                }
                c.translate(colonSlot + colonGap, 0f);
            } else {
                ink.setAlpha(255);
                c.drawText(s.substring(i).trim(), 2f, dh - 2f, ink);
                break;
            }
        }
        c.restore();

        removeCallbacks(colonTick);
        long delay;
        if (ms < 800L) delay = 800L - ms;
        else if (ms < 900L) delay = 25L;
        else if (ms < 1700L) delay = 1700L - ms;
        else if (ms < 1800L) delay = 25L;
        else delay = 2000L - ms;
        postDelayed(colonTick, Math.max(16L, delay));
    }
}
