package com.gathin.tvhome;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextClock;

/** TextClock that capitalizes the weekday (e.g. "lun. 21-12" -> "Lun. 21-12") like the Wii Menu. */
public class WiiDateView extends TextClock {
    private boolean transforming;

    public WiiDateView(Context c, AttributeSet a) {
        super(c, a);
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        if (!transforming && text != null && text.length() > 0) {
            char first = text.charAt(0);
            if (Character.isLowerCase(first)) {
                transforming = true;
                super.setText(Character.toUpperCase(first) + text.subSequence(1, text.length()).toString(), type);
                transforming = false;
                return;
            }
        }
        super.setText(text, type);
    }
}
