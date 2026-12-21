package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

/** Channel effects, startup chime and looping music for the bundled or local sound pack. */
final class ChannelSounds {
    private static final float BGM_VOLUME = 0.36f;
    private static final float START_VOLUME = 0.35f;
    private static final long STARTUP_COOLDOWN_MS = 2 * 60_000L;
    private static final long BGM_FADE_DELAY_MS = 1600L;
    private static final long BGM_FADE_DURATION_MS = 1400L;
    private static final String PREFS = "channel_audio";
    private static final String KEY_LAST_START = "last_start_elapsed";

    private static final AudioAttributes MUSIC_ATTRS = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build();

    private final SoundPool pool = new SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
            .build();
    private final Context context;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer bgm;
    private MediaPlayer startup;
    private ValueAnimator bgmFade;
    private Runnable pendingBgm;
    final int hover, click, page, preview, back, balloon, decide;
    private int balloonStream;
    private long lastHover = -100L;
    private boolean released;

    ChannelSounds(Context c) {
        context = c;
        prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        hover = pool.load(c, R.raw.ch_hover, 1);
        click = pool.load(c, R.raw.ch_click, 1);
        page = pool.load(c, R.raw.ch_page, 1);
        preview = pool.load(c, R.raw.ch_preview, 1);
        back = pool.load(c, R.raw.ch_returning, 1);
        balloon = pool.load(c, R.raw.ch_balloon, 1);
        decide = pool.load(c, R.raw.ch_decide, 1);
    }

    void play(int id) {
        if (released || id == 0 || Settings.System.getInt(context.getContentResolver(),
                Settings.System.SOUND_EFFECTS_ENABLED, 1) == 0) return;
        // Gains are linear. Match short-term level rather than normalizing the
        // quiet tails of the confirmation chime and the reverse swells.
        float gain;
        if (id == hover) {
            long now = SystemClock.uptimeMillis();
            if (now - lastHover < 45L) return;
            lastHover = now;
            gain = .54f;
        } else if (id == click) gain = .49f;
        else if (id == page) gain = .41f;
        else if (id == preview) gain = .46f;
        else if (id == back) gain = .28f;
        else if (id == balloon) gain = .112f;
        else if (id == decide) gain = .16f;
        else return;

        if (balloonStream != 0 && id != hover) {
            pool.stop(balloonStream);
            balloonStream = 0;
        }
        int stream = pool.play(id, gain, gain, id == hover || id == balloon ? 1 : 2, 0, 1f);
        if (id == balloon) balloonStream = stream;
    }

    void onHomeResumed(boolean returnedFromApp) {
        if (Settings.System.getInt(context.getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, 1) == 0) {
            pauseBgm();
            return;
        }
        cancelScheduledAudio();
        if (returnedFromApp && shouldPlayStartup()) {
            playStartup();
            pendingBgm = () -> startBgmWithFade(BGM_FADE_DURATION_MS);
            handler.postDelayed(pendingBgm, BGM_FADE_DELAY_MS);
        } else {
            startBgm();
        }
    }

    private boolean shouldPlayStartup() {
        long now = SystemClock.elapsedRealtime();
        long last = prefs.getLong(KEY_LAST_START, -1L);
        if (last >= 0L && now >= last && (now - last) < STARTUP_COOLDOWN_MS) {
            return false;
        }
        prefs.edit().putLong(KEY_LAST_START, now).apply();
        return true;
    }

    private void playStartup() {
        stopStartup();
        try {
            startup = MediaPlayer.create(context, R.raw.ch_start, MUSIC_ATTRS, AudioManager.AUDIO_SESSION_ID_GENERATE);
            if (startup != null) {
                startup.setVolume(START_VOLUME, START_VOLUME);
                startup.setOnCompletionListener(mp -> stopStartup());
                startup.setOnErrorListener((mp, what, extra) -> {
                    stopStartup();
                    return true;
                });
                startup.start();
            }
        } catch (Exception ignored) {
            stopStartup();
        }
    }

    private void stopStartup() {
        try {
            if (startup != null) {
                startup.release();
                startup = null;
            }
        } catch (Exception ignored) {
            startup = null;
        }
    }

    private void cancelScheduledAudio() {
        if (pendingBgm != null) {
            handler.removeCallbacks(pendingBgm);
            pendingBgm = null;
        }
        if (bgmFade != null) {
            bgmFade.cancel();
            bgmFade = null;
        }
    }

    private void ensureBgm() {
        if (bgm == null) {
            bgm = MediaPlayer.create(context, R.raw.wii_bgm, MUSIC_ATTRS, AudioManager.AUDIO_SESSION_ID_GENERATE);
            if (bgm != null) {
                bgm.setLooping(true);
                bgm.setVolume(BGM_VOLUME, BGM_VOLUME);
            }
        }
    }

    void startBgm() {
        if (Settings.System.getInt(context.getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, 1) == 0) {
            pauseBgm();
            return;
        }
        try {
            cancelScheduledAudio();
            ensureBgm();
            if (bgm != null) {
                bgm.setVolume(BGM_VOLUME, BGM_VOLUME);
                if (!bgm.isPlaying()) bgm.start();
            }
        } catch (Exception ignored) {
        }
    }

    private void startBgmWithFade(long durationMs) {
        if (Settings.System.getInt(context.getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, 1) == 0) {
            return;
        }
        try {
            ensureBgm();
            if (bgm == null) return;
            bgm.setVolume(0f, 0f);
            if (!bgm.isPlaying()) bgm.start();
            bgmFade = ValueAnimator.ofFloat(0f, BGM_VOLUME);
            bgmFade.setDuration(MenuTiming.ms(durationMs));
            bgmFade.addUpdateListener(anim -> {
                float v = (float) anim.getAnimatedValue();
                try {
                    if (bgm != null) bgm.setVolume(v, v);
                } catch (Exception ignored) {
                }
            });
            bgmFade.start();
        } catch (Exception ignored) {
        }
    }

    // ChannelSelect::startChanTtlScene calls stopBGM(5). Keep our loop's position.
    void fadeForPreview() {
        float from = bgmFade == null ? BGM_VOLUME : (float) bgmFade.getAnimatedValue();
        cancelScheduledAudio();
        stopStartup();
        if (bgm == null || !bgm.isPlaying()) return;
        bgmFade = ValueAnimator.ofFloat(from, 0f);
        bgmFade.setDuration(MenuTiming.ms(83));
        bgmFade.addUpdateListener(anim -> {
            float v = (float) anim.getAnimatedValue();
            if (bgm != null) {
                bgm.setVolume(v, v);
                if (v == 0f && bgm.isPlaying()) bgm.pause();
            }
        });
        bgmFade.start();
    }

    void resumeMenu() {
        cancelScheduledAudio();
        startBgmWithFade(200);
    }

    void pauseBgm() {
        cancelScheduledAudio();
        stopStartup();
        try {
            if (bgm != null && bgm.isPlaying()) {
                bgm.pause();
            }
        } catch (Exception ignored) {
        }
    }

    void release() {
        released = true;
        cancelScheduledAudio();
        stopStartup();
        try {
            if (bgm != null) {
                bgm.release();
                bgm = null;
            }
        } catch (Exception ignored) {
        }
        pool.release();
    }
}
