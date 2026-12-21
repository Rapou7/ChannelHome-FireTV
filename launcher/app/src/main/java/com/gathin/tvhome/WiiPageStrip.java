package com.gathin.tvhome;

import android.animation.TimeInterpolator;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * True Wii Menu horizontal page strip (N_Ch_b / N_Ch_c / N_Ch_d in my_IplTop_a.brlyt):
 * ALL 4x3 pages stay permanently instantiated, hardware-cached, and placed side-by-side
 * so adjacent pages' REAL apps peek on the left/right edges and flipping pages slides the
 * entire strip in one GPU translation with zero unload/reload or snapshot hacks.
 */
public final class WiiPageStrip extends FrameLayout {
    private static final TimeInterpolator HERMITE = t -> t * t * (3f - 2f * t);
    private static final long PAGE_SLIDE_MS = 333L; // 20 frames @ 60fps (my_IplTop_a.brlan N_ChAll)
    private static final float MARGIN_H_DP = 75f;
    private static final float PAGE_GAP_DP = 0f;

    private final List<View[]> pageCards = new ArrayList<>();
    private final float d;
    private int currentPage;
    private int pageStride;
    private boolean animating;
    private AppAdapter adapter;
    private MainActivity host;
    private boolean animations = true;

    public WiiPageStrip(android.content.Context c, AttributeSet a) {
        super(c, a);
        this.d = c.getResources().getDisplayMetrics().density;
        setClipChildren(false);
        setClipToPadding(false);
        setSoundEffectsEnabled(false);
    }

    void init(MainActivity host, AppAdapter adapter, boolean animations) {
        this.host = host;
        this.adapter = adapter;
        this.animations = animations;
    }

    int currentPage() {
        return currentPage;
    }

    int pageCount() {
        return Math.max(1, pageCards.size());
    }

    boolean isAnimating() {
        return animating;
    }

    void rebuild() {
        if (adapter == null || host == null) return;
        int screenW = (getParent() instanceof View && ((View) getParent()).getWidth() > 0)
                ? ((View) getParent()).getWidth()
                : getWidth();
        int h = getHeight();
        if (screenW <= 0 || h <= 0) {
            post(this::rebuild);
            return;
        }
        animate().cancel();
        animating = false;
        removeAllViews();
        pageCards.clear();

        int cols = MainActivity.COLUMNS;
        int rows = AppAdapter.ROWS;
        int ps = cols * rows;
        int pages = adapter.pageCount();
        int marginH = Math.round(MARGIN_H_DP * d);
        int pageW = Math.max(1, screenW - 2 * marginH);
        pageStride = pageW + Math.round(PAGE_GAP_DP * d);

        // Expand this strip's own measured/layout width to span ALL pages so nothing is ever clipped at screenW!
        int totalW = Math.max(screenW, pages * pageStride + 2 * marginH);
        LayoutParams selfLp = (LayoutParams) getLayoutParams();
        if (selfLp != null && selfLp.width != totalW) {
            selfLp.width = totalW;
            selfLp.gravity = Gravity.TOP | Gravity.START;
            setLayoutParams(selfLp);
        }

        int cellW = pageW / cols;
        int rowH = Math.min(h / rows, Math.round(screenW * .118f));
        int tileW = cellW - Math.round(10f * d);
        int tileH = rowH - Math.round(8f * d);
        int topPad = (h - rows * rowH) / 2;

        LayoutInflater inf = LayoutInflater.from(host);


        for (int p = 0; p < pages; p++) {
            FrameLayout pageContainer = new FrameLayout(host);
            pageContainer.setClipChildren(false);
            pageContainer.setClipToPadding(false);
            LayoutParams pageLp = new LayoutParams(pageW, h, Gravity.TOP | Gravity.START);
            pageLp.leftMargin = marginH + p * pageStride;
            addView(pageContainer, pageLp);

            View[] cards = new View[ps];
            for (int s = 0; s < ps; s++) {
                int r = s / cols;
                int c = s % cols;
                int gpos = p * ps + s;
                AppAdapter.Entry e = adapter.globalEntryAt(gpos);

                View item = inf.inflate(R.layout.item_app, pageContainer, false);
                View card = item.findViewById(R.id.card);
                ImageView banner = item.findViewById(R.id.banner);
                ImageView icon = item.findViewById(R.id.icon);
                TextView label = item.findViewById(R.id.label);
                TextView name = item.findViewById(R.id.name);

                LayoutParams cardLp = (LayoutParams) card.getLayoutParams();
                cardLp.width = tileW;
                cardLp.height = tileH;
                card.setLayoutParams(cardLp);
                name.setVisibility(View.INVISIBLE);

                card.setOutlineProvider(null);
                card.setElevation(0f);
                card.setClipToOutline(false);
                card.setSoundEffectsEnabled(false);
                card.setLayerType(View.LAYER_TYPE_HARDWARE, null);

                LayoutParams itemLp = new LayoutParams(cellW, rowH, Gravity.TOP | Gravity.START);
                itemLp.leftMargin = c * cellW;
                itemLp.topMargin = topPad + r * rowH;
                pageContainer.addView(item, itemLp);

                cards[s] = card;

                if (e == null) {
                    card.setBackground(new WiiShape.SlotDrawable(d, true));
                    card.setForeground(null);
                    card.setFocusable(false);
                    card.setClickable(false);
                    banner.setVisibility(View.GONE);
                    icon.setVisibility(View.GONE);
                    label.setVisibility(View.GONE);
                } else {
                    card.setBackgroundColor(Color.TRANSPARENT);
                    card.setForeground(new WiiShape.SlotDrawable(d, false));
                    card.setFocusable(true);
                    card.setClickable(true);
                    if (e.banner != null) {
                        banner.setImageDrawable(e.banner);
                        banner.setVisibility(View.VISIBLE);
                        icon.setVisibility(View.GONE);
                        label.setVisibility(View.GONE);
                    } else {
                        card.setBackgroundColor(Color.WHITE);
                        banner.setVisibility(View.GONE);
                        icon.setImageDrawable(e.icon);
                        icon.setVisibility(View.VISIBLE);
                        label.setText(e.label);
                        label.setTextColor(0xFF2F3E49);
                        label.setVisibility(View.VISIBLE);
                    }
                    card.setContentDescription(e.label);
                    final int localPos = s;
                    final int globalIdx = gpos;
                    final AppAdapter.Entry entry = e;
                    card.setOnClickListener(v -> host.openPreview(v, globalIdx));
                    card.setOnLongClickListener(v -> {
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + entry.pkg));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        try { host.startActivity(i); } catch (ActivityNotFoundException ignored) {}
                        return true;
                    });
                    card.setOnKeyListener((v, keyCode, ev) -> {
                        if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                        if (keyCode != KeyEvent.KEYCODE_DPAD_UP && keyCode != KeyEvent.KEYCODE_DPAD_DOWN
                                && keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) {
                            return false;
                        }
                        return host.onTileVerticalKey(localPos, keyCode);
                    });
                    card.setOnFocusChangeListener((v, focused) -> {
                        if (focused) host.onTileFocused(localPos, v);
                    });
                }
            }
            pageCards.add(cards);
        }

        if (currentPage >= pageCount()) currentPage = pageCount() - 1;
        setTranslationX(-currentPage * pageStride);
        host.onPagesRebuilt();
    }

    void setPageImmediate(int page) {
        currentPage = Math.max(0, Math.min(page, pageCount() - 1));
        animate().cancel();
        animating = false;
        setTranslationX(-currentPage * pageStride);
    }

    void slideToPage(int page, Runnable onSettled) {
        int target = Math.max(0, Math.min(page, pageCount() - 1));
        if (target == currentPage || animating) return;
        currentPage = target;
        if (!animations || pageStride <= 0) {
            setTranslationX(-currentPage * pageStride);
            if (onSettled != null) onSettled.run();
            return;
        }
        animating = true;
        animate().cancel();
        animate().translationX(-currentPage * pageStride)
                .setDuration(MenuTiming.ms(PAGE_SLIDE_MS))
                .setInterpolator(HERMITE)
                .withEndAction(() -> {
                    animating = false;
                    if (onSettled != null) onSettled.run();
                })
                .start();
    }

    View cardAt(int page, int slot) {
        if (page < 0 || page >= pageCards.size()) return null;
        View[] cards = pageCards.get(page);
        if (slot < 0 || slot >= cards.length) return null;
        return cards[slot];
    }

    View cardForGlobal(int globalPos) {
        if (adapter == null || globalPos < 0 || globalPos >= adapter.globalCount()) return null;
        int ps = adapter.pageSize();
        return cardAt(globalPos / ps, globalPos % ps);
    }

    int focusableOnPage(int page, int preferred) {
        if (page < 0 || page >= pageCards.size()) return 0;
        View[] cards = pageCards.get(page);
        int p = Math.max(0, Math.min(preferred, cards.length - 1));
        if (cards[p] != null && cards[p].isFocusable()) return p;
        for (int i = p - 1; i >= 0; i--) if (cards[i] != null && cards[i].isFocusable()) return i;
        for (int i = p + 1; i < cards.length; i++) if (cards[i] != null && cards[i].isFocusable()) return i;
        return 0;
    }

    boolean isRealAt(int page, int slot) {
        View v = cardAt(page, slot);
        return v != null && v.isFocusable();
    }

    boolean hasRealInRow(int page, int row) {
        int cols = MainActivity.COLUMNS;
        for (int c = 0; c < cols; c++) {
            if (isRealAt(page, row * cols + c)) return true;
        }
        return false;
    }

    int lastRealInRow(int page, int row) {
        int cols = MainActivity.COLUMNS;
        for (int c = cols - 1; c >= 0; c--) {
            int idx = row * cols + c;
            if (isRealAt(page, idx)) return idx;
        }
        return focusableOnPage(page, 0);
    }
}
