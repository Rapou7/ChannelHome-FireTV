package com.gathin.tvhome;

import android.content.Context;
import android.provider.Settings;

/** Preserve frame-based menu timing on Fire OS builds configured for accelerated transitions. */
final class MenuTiming {
    private static float correction = 1f;

    static void refresh(Context context) {
        float scale = Settings.Global.getFloat(context.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        // Keep disabled animations disabled, and respect slower accessibility settings.
        correction = scale > 0f && scale < 1f ? 1f / scale : 1f;
    }

    static long ms(long duration) {
        return Math.round(duration * correction);
    }
}
