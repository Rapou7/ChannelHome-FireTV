package com.gathin.tvhome;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * In-activity channel preview. The static panel is cached separately from the animated arrows.
 *
 * Timings match koopthekoopa/wii-ipl (Wii Menu 4.3):
 *   - Open/close zoom: 28 frames @ 60 fps (467 ms)
 *   - Channel flip:    11 frames @ 60 fps (183 ms)
 *   - Button focus:    1.00 -> 1.10 (5 frames / 83 ms)
 *   - Button click:    1.10 -> 1.00 (2 frames) -> 1.10 (3 frames)
 */
final class ChannelPreview extends FrameLayout {
    private static final int BAR_DP = 128;
    private static final int EDGE_DP = 5;
    private static final long OPEN_ZOOM_MS = 467L;   // 28 frames @ 60fps (initChanZoomParam)
    private static final long CLOSE_ZOOM_MS = 467L;  // 28 frames @ 60fps
    private static final long LAUNCH_FADE_MS = 333L; // 20 frames @ 60fps (System::getFader / stopAllSound(20))
    private static final long ACTION_DELAY_MS = 50L;
    private static final long CH_CHANGE_HALF_MS = 183L; // 11 frames @ 60fps (ChangeOut/ChangeIn.brlan)
    private static final float BTN_FOCUS_SCALE = 1.10f; // FocusBtn_on.brlan: 1.00 -> 1.10

    // Exact Wii HermiteIntp(0, 1, 28, m0=0, m1=0) smoothstep curve: 3t^2 - 2t^3
    private static final TimeInterpolator HERMITE_EASE = t -> t * t * (3f - 2f * t);

    private final MainActivity activity;
    private final AppAdapter adapter;
    private final ChannelSounds sounds;
    private final Surround scrim;
    private final View menu;
    private ValueAnimator zoom;
    private float progress;
    private boolean launching;
    private int generation;
    private final FrameLayout panel;
    private final FrameLayout stage;
    private final ImageView bannerView;
    private final LinearLayout iconGroup;
    private final ImageView iconView;
    private final TextView iconLabel;
    private final TopRibbon topRibbon;
    private final WiiArrowView leftArrow;
    private final WiiArrowView rightArrow;
    private final View launchFader;
    private final Button backBtn;
    private final Button startBtn;
    private boolean changing;

    private final float d;
    private int panelW;
    private int panelH;
    private float originX;
    private float originY;
    private float originScaleX = 0.2f;
    private float originScaleY = 0.2f;
    private boolean motion = true;
    private int index;
    private boolean open;
    private boolean closing;

    ChannelPreview(MainActivity a, AppAdapter adapter) {
        super(a);
        this.activity = a;
        menu = a.findViewById(R.id.menuScene);
        this.adapter = adapter;
        this.sounds = a.sounds;
        this.d = a.getResources().getDisplayMetrics().density;
        Typeface font = a.getResources().getFont(R.font.outfit_medium);

        setElevation(40f * d);
        setVisibility(View.INVISIBLE); // retain measurements while closed
        setAlpha(0f);
        setClickable(true);
        setFocusable(false);

        scrim = new Surround(a);
        addView(scrim, new LayoutParams(-1, -1));

        panel = new FrameLayout(a);
        panel.setBackgroundColor(0xFFEEF3F6);
        panel.setLayerType(LAYER_TYPE_HARDWARE, null);
        LayoutParams panelLp = new LayoutParams(-1, -1, Gravity.CENTER);
        int edge = dp(EDGE_DP);
        panelLp.setMargins(edge, edge, edge, edge);
        addView(panel, panelLp);

        int barH = dp(BAR_DP);

        // Upper channel artwork canvas
        stage = new FrameLayout(a);
        stage.addView(new StageBackdrop(a), new LayoutParams(-1, -1));

        bannerView = new ImageView(a);
        bannerView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        stage.addView(bannerView, new LayoutParams(-1, -1));

        iconGroup = new LinearLayout(a);
        iconGroup.setOrientation(LinearLayout.VERTICAL);
        iconGroup.setGravity(Gravity.CENTER_HORIZONTAL);
        iconView = new ImageView(a);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconGroup.addView(iconView, new LinearLayout.LayoutParams(dp(156), dp(156)));
        iconLabel = new TextView(a);
        iconLabel.setTextColor(0xFF2F3E49);
        iconLabel.setTextSize(30);
        iconLabel.setSingleLine(true);
        iconLabel.setEllipsize(TextUtils.TruncateAt.END);
        iconLabel.setGravity(Gravity.CENTER);
        iconLabel.setTypeface(font);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(-2, -2);
        lblLp.topMargin = dp(20);
        iconGroup.addView(iconLabel, lblLp);
        LayoutParams igLp = new LayoutParams(-2, -2, Gravity.CENTER);
        igLp.topMargin = dp(10);
        stage.addView(iconGroup, igLp);

        // Curved Wii cyan top bar with channel title
        topRibbon = new TopRibbon(a, font);
        stage.addView(topRibbon, new LayoutParams(-1, dp(70), Gravity.TOP));

        // Left / right cyan chevron arrows to flip channels
        leftArrow = new WiiArrowView(a, true);
        leftArrow.setFocusable(false);
        leftArrow.setOnClickListener(v -> stepChannel(-1));
        LayoutParams laLp = new LayoutParams(dp(38), dp(62), Gravity.START | Gravity.CENTER_VERTICAL);
        laLp.leftMargin = dp(16);
        laLp.leftMargin += edge;
        laLp.bottomMargin = barH / 2;
        addView(leftArrow, laLp);

        rightArrow = new WiiArrowView(a, false);
        rightArrow.setFocusable(false);
        rightArrow.setOnClickListener(v -> stepChannel(1));
        LayoutParams raLp = new LayoutParams(dp(38), dp(62), Gravity.END | Gravity.CENTER_VERTICAL);
        raLp.rightMargin = dp(16);
        raLp.rightMargin += edge;
        raLp.bottomMargin = barH / 2;
        addView(rightArrow, raLp);

        LayoutParams stageLp = new LayoutParams(-1, -1);
        stageLp.bottomMargin = barH;
        panel.addView(stage, stageLp);

        // Cached brushed-silver Wii footer (1 bitmap draw per layout instead of 86 drawLine calls)
        SilverBar footer = new SilverBar(a);
        panel.addView(footer, new LayoutParams(-1, barH, Gravity.BOTTOM));

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        panel.addView(row, new LayoutParams(-1, barH, Gravity.BOTTOM));

        boolean es = a.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("es");
        backBtn = makeButton(a, row, es ? "Menú de Wii" : "Wii Menu");
        startBtn = makeButton(a, row, es ? "Comenzar" : "Start");

        backBtn.setOnClickListener(v -> close());
        startBtn.setOnClickListener(v -> launchCurrent());

        backBtn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return stepChannel(-1);
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return startBtn.requestFocus();
            return keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
        });
        startBtn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return stepChannel(1);
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return backBtn.requestFocus();
            return keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
        });

        panel.addView(new BezelStroke(a), new LayoutParams(-1, -1));

        // EGG::ColorFader default black screen fader on channel launch (iplSystem.cpp:616)
        launchFader = new View(a);
        launchFader.setBackgroundColor(Color.BLACK);
        launchFader.setAlpha(0f);
        addView(launchFader, new LayoutParams(-1, -1));

        // INVISIBLE participates in layout but is skipped during normal rendering.
        // Explicitly build the panel's GPU layer after the grid's first traversal.
        postDelayed(() -> {
            if (generation != 0 || !isAttachedToWindow() || !isHardwareAccelerated()
                    || panel.getWidth() == 0 || panel.getHeight() == 0) return;
            AppAdapter.Entry first = adapter.globalEntryAt(0);
            if (first != null) bindEntry(first);
            panel.postOnAnimation(() -> {
                if (generation == 0 && panel.isAttachedToWindow()) panel.buildLayer();
            });
        }, 650);
    }

    boolean isOpen() {
        return open;
    }

    void open(View tile, int globalPosition, boolean animate) {
        if (open || activity.isFinishing()) return;
        AppAdapter.Entry e = adapter.globalEntryAt(globalPosition);
        if (e == null) return;

        int session = ++generation;
        progress = 0f;
        open = true;
        launching = false;
        closing = false;
        changing = false;
        index = globalPosition;
        motion = animate;

        if (sounds != null) {
            sounds.play(sounds.click);
            sounds.fadeForPreview();
        }

        int screenW = getWidth() > 0 ? getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
        int screenH = getHeight() > 0 ? getHeight() : activity.getResources().getDisplayMetrics().heightPixels;
        int edge = dp(EDGE_DP);
        panelW = Math.max(1, screenW - edge * 2);
        panelH = Math.max(1, screenH - edge * 2);
        computeOriginFromTile(tile, screenW, screenH);

        scrim.animate().cancel();
        panel.animate().cancel();
        stage.animate().cancel();
        launchFader.animate().cancel();
        launchFader.setAlpha(0f);
        leftArrow.animate().cancel();
        rightArrow.animate().cancel();

        bindEntry(e);
        // Hide arrows during zoom-in; fade them in once STATE_NORMAL begins (iplChannelTitle.cpp:424-427).
        updateArrows();
        leftArrow.setAlpha(0f);
        rightArrow.setAlpha(0f);

        activity.setBackgroundFocusable(false);
        setVisibility(View.VISIBLE);
        setAlpha(1f);

        startBtn.requestFocus();
        applyButtonVisual(backBtn, false, false);
        applyButtonVisual(startBtn, true, false);

        stage.setAlpha(1f);
        if (motion) {
            applyZoom(0f);
            panel.setAlpha(1f / 255f); // populate its hardware layer before zooming
            // Give the artwork a traversal before starting the animation clock.
            panel.postOnAnimation(() -> {
                if (session != generation || !open || closing) return;
                if (sounds != null) sounds.play(sounds.preview);
                animateZoom(true);
            });
        } else {
            if (sounds != null) sounds.play(sounds.preview);
            applyZoom(1f);
            finishOpen();
        }
    }

    // ChannelSelect::setChanZoomOrtho interpolates a viewport, not a scale.
    // The title and grid share that projection throughout the 28-frame move.
    private void applyZoom(float t) {
        progress = t;
        float sx = ChannelProjection.scale(t, originScaleX);
        float sy = ChannelProjection.scale(t, originScaleY);
        menu.setScaleX(sx);
        menu.setScaleY(sy);
        menu.setTranslationX(-originX * t * sx);
        menu.setTranslationY(-originY * t * sy);
        panel.setTranslationX(originX * (1f - t) * sx);
        panel.setTranslationY(originY * (1f - t) * sy);
        panel.setScaleX(originScaleX * sx);
        panel.setScaleY(originScaleY * sy);
        panel.setAlpha(t);
        scrim.setWindow(getWidth() / 2f + panel.getTranslationX(),
                getHeight() / 2f + panel.getTranslationY(),
                panelW * panel.getScaleX() / 2f, panelH * panel.getScaleY() / 2f, t);
    }

    private void resetMenu() {
        menu.setTranslationX(0f);
        menu.setTranslationY(0f);
        menu.setScaleX(1f);
        menu.setScaleY(1f);
    }

    private void finishOpen() {
        resetMenu();
        leftArrow.animate().alpha(1f).setDuration(MenuTiming.ms(150)).start();
        rightArrow.animate().alpha(1f).setDuration(MenuTiming.ms(150)).start();
    }

    private void cancelZoom() {
        if (zoom == null) return;
        zoom.removeAllListeners();
        zoom.cancel();
        zoom = null;
    }

    private void animateZoom(boolean opening) {
        cancelZoom();
        zoom = ValueAnimator.ofFloat(progress, opening ? 1f : 0f);
        zoom.setInterpolator(HERMITE_EASE);
        zoom.setDuration(MenuTiming.ms(opening ? OPEN_ZOOM_MS : Math.round(CLOSE_ZOOM_MS * progress)));
        zoom.addUpdateListener(v -> applyZoom((float) v.getAnimatedValue()));
        zoom.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                zoom = null;
                if (opening) finishOpen();
                else finishClose();
            }
        });
        zoom.start();
    }

    private void computeOriginFromTile(View tile, int screenW, int screenH) {
        if (tile == null || tile.getWidth() <= 0 || tile.getHeight() <= 0) return;
        int[] loc = new int[2];
        tile.getLocationOnScreen(loc);
        originX = loc[0] + tile.getWidth() / 2f - screenW / 2f;
        originY = loc[1] + tile.getHeight() / 2f - screenH / 2f;
        originScaleX = Math.max(0.05f, tile.getWidth() / (float) panelW);
        originScaleY = Math.max(0.05f, tile.getHeight() / (float) panelH);
    }

    void close() {
        if (!open || closing) return;
        closing = true;
        if (sounds != null) sounds.play(sounds.click);
        int session = generation;
        cancelZoom();
        resetMenu();
        if (changing) {
            stage.animate().cancel();
            bindEntry(adapter.globalEntryAt(index));
            stage.setAlpha(1f);
            changing = false;
        }
        activity.syncPageForGlobal(index);

        if (!motion) {
            if (sounds != null) sounds.play(sounds.back);
            finishClose();
            return;
        }
        float backRest = backBtn.hasFocus() ? BTN_FOCUS_SCALE : 1.0f;
        backBtn.animate().cancel();
        backBtn.animate().scaleX(backRest * 0.91f).scaleY(backRest * 0.91f).setDuration(MenuTiming.ms(33))
                .withEndAction(() -> backBtn.animate().scaleX(backRest).scaleY(backRest).setDuration(MenuTiming.ms(50)).start())
                .start();
        // Hide arrows immediately on close (iplChannelTitle.cpp:551-553).
        leftArrow.animate().cancel();
        rightArrow.animate().cancel();
        leftArrow.setAlpha(0f);
        rightArrow.setAlpha(0f);
        computeOriginFromTile(activity.tileViewForGlobal(index), getWidth(), getHeight());
        applyZoom(progress);
        postDelayed(() -> {
            if (session != generation || !open || activity.isFinishing() || activity.isDestroyed()) return;
            if (sounds != null) sounds.play(sounds.back);
            animateZoom(false);
        }, ACTION_DELAY_MS);
    }

    void closeImmediate() {
        if (!open) return;
        scrim.animate().cancel();
        panel.animate().cancel();
        stage.animate().cancel();
        launchFader.animate().cancel();
        finishClose();
    }

    private void finishClose() {
        ++generation;
        cancelZoom();
        resetMenu();
        if (!launching && sounds != null && activity.hasWindowFocus()) sounds.resumeMenu();
        open = false;
        closing = false;
        changing = false;
        launchFader.setAlpha(0f);
        stage.setAlpha(1f);
        leftArrow.setAlpha(1f);
        rightArrow.setAlpha(1f);
        setVisibility(View.INVISIBLE);
        activity.setBackgroundFocusable(true);
        activity.focusGlobalSlot(index);
    }

    private void bindEntry(AppAdapter.Entry e) {
        if (e == null) return;
        topRibbon.setTitle(e.label);
        if (e.banner != null) {
            bannerView.setBackgroundColor(Color.TRANSPARENT);
            bannerView.setImageDrawable(e.banner);
            bannerView.setContentDescription(e.label);
            bannerView.setVisibility(View.VISIBLE);
            iconGroup.setVisibility(View.GONE);
        } else {
            bannerView.setBackgroundColor(Color.WHITE);
            bannerView.setImageDrawable(null);
            bannerView.setVisibility(View.VISIBLE);
            iconView.setImageDrawable(e.icon);
            iconLabel.setText(e.label);
            iconGroup.setVisibility(View.VISIBLE);
        }
    }

    private boolean stepChannel(int dir) {
        if (!open || closing || changing || progress < 1f) return true;
        int next = findNeighbor(index, dir);
        if (next == index) return true;
        if (sounds != null) sounds.play(sounds.page); // WSD_SELECT (iplChannelTitle.cpp:1030/1034)
        if (dir > 0) rightArrow.pulse();
        else leftArrow.pulse();
        index = next;
        AppAdapter.Entry e = adapter.globalEntryAt(index);
        if (!motion) {
            bindEntry(e);
            updateArrows();
            return true;
        }
        // ChangeOut (11f = 183ms) -> swap -> ChangeIn (11f = 183ms) into soft white.
        changing = true;
        stage.animate().cancel();
        stage.animate().alpha(0.05f).setDuration(MenuTiming.ms(CH_CHANGE_HALF_MS)).setInterpolator(HERMITE_EASE)
                .withEndAction(() -> {
                    if (!open || closing) { changing = false; return; }
                    bindEntry(e);
                    updateArrows();
                    stage.animate().alpha(1f).setDuration(MenuTiming.ms(CH_CHANGE_HALF_MS)).setInterpolator(HERMITE_EASE)
                            .withEndAction(() -> changing = false)
                            .start();
                })
                .start();
        return true;
    }

    private int findNeighbor(int from, int dir) {
        int n = adapter.globalCount();
        // ChannelTitle::searchChannel wraps and skips empty slots.
        for (int distance = 1; distance < n; distance++) {
            int i = ChannelProjection.neighbor(from, dir, distance, n);
            if (adapter.globalEntryAt(i) != null) return i;
        }
        return from;
    }

    private void updateArrows() {
        leftArrow.setShown(findNeighbor(index, -1) != index, false);
        rightArrow.setShown(findNeighbor(index, 1) != index, false);
    }

    private void launchCurrent() {
        if (!open || closing || changing || progress < 1f) return;
        int session = generation;
        AppAdapter.Entry e = adapter.globalEntryAt(index);
        if (e == null) return;
        closing = true;
        launching = true;
        activity.syncPageForGlobal(index);
        if (sounds != null) {
            sounds.pauseBgm();
            sounds.play(sounds.decide); // WIPL_SE_DECIDE, separate from BT_PUSH
        }
        if (!motion) {
            finishClose();
            adapter.launch(e);
            return;
        }
        startBtn.animate().cancel();
        startBtn.animate().scaleX(1.00f).scaleY(1.00f).setDuration(MenuTiming.ms(33))
                .withEndAction(() -> startBtn.animate().scaleX(BTN_FOCUS_SCALE).scaleY(BTN_FOCUS_SCALE).setDuration(MenuTiming.ms(50)).start())
                .start();
        postDelayed(() -> {
            if (session != generation || !open || activity.isFinishing() || activity.isDestroyed()) return;
            // Real Wii Menu plays only the button click + smooth black fadeout (no startup boot chime).
            launchFader.animate().alpha(1f).setDuration(MenuTiming.ms(LAUNCH_FADE_MS))
                    .setInterpolator(HERMITE_EASE)
                    .withEndAction(() -> {
                        adapter.launch(e);
                        postDelayed(() -> { if (session == generation) finishClose(); }, 90);
                    })
                    .start();
        }, ACTION_DELAY_MS);
    }

    private Button makeButton(MainActivity a, LinearLayout row, String label) {
        Button b = new Button(a);
        b.setSoundEffectsEnabled(false);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(30);
        b.setTypeface(a.getResources().getFont(R.font.outfit_regular));
        b.setStateListAnimator(null);
        b.setBackgroundResource(R.drawable.channel_button);
        b.setForeground(a.getDrawable(R.drawable.preview_gloss));
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setOnFocusChangeListener((v, focused) -> {
            if (focused && open && !closing && progress == 1f && sounds != null) {
                sounds.play(sounds.hover);
            }
            applyButtonVisual((Button) v, focused, motion);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(286), dp(88));
        lp.setMargins(dp(24), 0, dp(24), 0);
        row.addView(b, lp);
        return b;
    }

    private void applyButtonVisual(Button b, boolean focused, boolean animate) {
        b.setTextColor(focused ? 0xFF283742 : 0xff515151);
        float s = focused ? BTN_FOCUS_SCALE : 1f;
        b.animate().cancel();
        if (animate) {
            b.animate().scaleX(s).scaleY(s).setDuration(MenuTiming.ms(83)) // 5 frames @ 60fps
                    .setInterpolator(new DecelerateInterpolator()).start();
        } else {
            b.setScaleX(s);
            b.setScaleY(s);
        }
    }

    private int dp(int n) {
        return Math.round(n * d);
    }

    private static final class StageBackdrop extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private LinearGradient bg;

        StageBackdrop(Context c) {
            super(c);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            bg = new LinearGradient(0, 0, 0, h,
                    new int[]{0xFFF4F8FA, 0xFFECF1F5, 0xFFD9E3EA},
                    new float[]{0f, 0.72f, 1f}, Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(Canvas c) {
            p.setShader(bg);
            c.drawRect(0, 0, getWidth(), getHeight(), p);
        }
    }

    private static final class TopRibbon extends View {
        private final float d;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path ribbon = new Path();
        private LinearGradient grad;
        private String title = "";

        TopRibbon(Context c, Typeface font) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(1.5f * d);
            stroke.setColor(0xFF0E7BAE);
            text.setColor(0xFFEFFBFF);
            text.setTextSize(19 * d);
            text.setTextAlign(Paint.Align.RIGHT);
            text.setShadowLayer(2 * d, 0, 1 * d, 0x66064A6B);
            text.setTypeface(font);
        }

        void setTitle(String t) {
            title = t != null ? t : "";
            text.setTextScaleX(1f);
            float width = text.measureText(title);
            if (width > 210 * d) text.setTextScaleX(210 * d / width);
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float thin = 15 * d;
            float tabH = 61 * d;
            float curveStart = Math.max(0, w - 350 * d);
            float curveEnd = Math.max(0, w - 270 * d);
            float pad = 4 * d;
            ribbon.reset();
            ribbon.moveTo(-pad, -pad);
            ribbon.lineTo(w + pad, -pad);
            ribbon.lineTo(w + pad, tabH);
            ribbon.lineTo(curveEnd, tabH);
            ribbon.cubicTo(curveEnd - 34 * d, tabH, curveStart + 34 * d, thin, curveStart, thin);
            ribbon.lineTo(-pad, thin);
            ribbon.close();
            grad = new LinearGradient(0, 0, 0, tabH,
                    new int[]{0xFF34C4F5, 0xFF15A1DB, 0xFF128EC6},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(Canvas c) {
            fill.setShader(grad);
            c.drawPath(ribbon, fill);
            c.drawPath(ribbon, stroke);
            if (!title.isEmpty()) {
                c.drawText(title, getWidth() - 83 * d, 51 * d, text);
            }
        }
    }

    /** Draw directly into the cached panel without uploading a second footer bitmap. */
    private static final class SilverBar extends View {
        private final float d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private LinearGradient surface;

        SilverBar(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (w <= 0 || h <= 0) return;
            surface = new LinearGradient(0, 0, 0, h,
                    new int[]{0xffd8d8d5, 0xffe6e6e1, 0xffdfdfd9, 0xffc7c7c1},
                    new float[]{0f, .25f, .78f, 1f}, Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas cc) {
            int w = getWidth(), h = getHeight();
            p.setAlpha(255);
            p.setShader(surface);
            cc.drawRect(0, 0, w, h, p);
            p.setShader(null);
            p.setStrokeWidth(Math.max(1f, d * 0.7f));
            for (float y = 3 * d; y < h; y += 3 * d) {
                p.setColor(0x14000000);
                cc.drawLine(0, y, w, y, p);
                p.setColor(0x18FFFFFF);
                cc.drawLine(0, y + d, w, y + d, p);
            }
            p.setColor(0xFF6B7882);
            p.setStrokeWidth(1.5f * d);
            cc.drawLine(0, 0.75f * d, w, 0.75f * d, p);
            p.setColor(0xCCFFFFFF);
            p.setStrokeWidth(1f * d);
            cc.drawLine(0, 2.25f * d, w, 2.25f * d, p);
        }

    }

    /** Black outside the projected tile only, so the banner crossfades over the undimmed artwork. */
    private static final class Surround extends View {
        private final Paint ink = new Paint();
        private final android.graphics.RectF window = new android.graphics.RectF();

        Surround(Context c) { super(c); }

        void setWindow(float cx, float cy, float rx, float ry, float t) {
            window.set(cx-rx, cy-ry, cx+rx, cy+ry);
            ink.setAlpha(Math.round(t*255));
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), window.top, ink);
            c.drawRect(0, window.bottom, getWidth(), getHeight(), ink);
            c.drawRect(0, window.top, window.left, window.bottom, ink);
            c.drawRect(window.right, window.top, getWidth(), window.bottom, ink);
        }
    }

    private static final class BezelStroke extends View {
        private final float d;
        private final Paint outer = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path corners = new Path();
        private final Path outerPath = new Path();
        private final Path innerPath = new Path();

        BezelStroke(Context c) {
            super(c);
            this.d = c.getResources().getDisplayMetrics().density;
            outer.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float inset = d;
            WiiShape.squircle(outerPath, inset, inset, w - inset, h - inset, WiiShape.EXP_SCREEN);
            // Opaque bezel corners replace a full-screen alpha mask and saveLayer.
            corners.set(outerPath);
            corners.addRect(0, 0, w, h, Path.Direction.CW);
            corners.setFillType(Path.FillType.EVEN_ODD);
            float i2 = inset * 2.5f;
            WiiShape.squircle(innerPath, i2, i2, w - i2, h - i2, WiiShape.EXP_SCREEN);
        }

        @Override
        protected void onDraw(Canvas c) {
            outer.setStyle(Paint.Style.FILL);
            outer.setColor(Color.BLACK);
            c.drawPath(corners, outer);
            outer.setStyle(Paint.Style.STROKE);
            outer.setStrokeWidth(2.5f * d);
            outer.setColor(0xCC0D1419);
            c.drawPath(outerPath, outer);
            outer.setStrokeWidth(1f * d);
            outer.setColor(0x38FFFFFF);
            c.drawPath(innerPath, outer);
        }
    }
}
