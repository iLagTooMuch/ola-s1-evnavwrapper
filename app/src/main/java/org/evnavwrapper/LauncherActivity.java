package org.evnavwrapper;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Resolution-independent quick-pick launcher for OlaEVNavigation (scales identically across
 * 1280x768, 800x480, and any DPI using live container fractions instead of fixed px/dp).
 * Uses pure Android framework Views with zero external dependencies for minimal RAM footprint.
 */
public final class LauncherActivity extends Activity implements NavBridgeService.StatusListener {
    private static final int[][] DESTINATIONS = {
            {NavIpc.DEST_SEARCH, IconView.ICON_SEARCH},
            {NavIpc.DEST_RECENTS, IconView.ICON_RECENTS},
            {NavIpc.DEST_SAVED, IconView.ICON_SAVED},
            {NavIpc.DEST_RECEIVED, IconView.ICON_RECEIVED},
            {NavIpc.DEST_HYPERCHARGER, IconView.ICON_HYPERCHARGER},
            {NavIpc.DEST_FREE_ROAM, IconView.ICON_FREE_ROAM},
    };
    private static final String[] DEST_LABELS = {
            "Search",
            "Recents",
            "Saved",
            "Received",
            "Hypercharger",
            "Free Roam",
    };

    private static final class Palette {
        final boolean isDark;
        final int bg;
        final int surface;
        final int surfacePressed;
        final int border;
        final int textPrimary;
        final int textMuted;
        final int accent;
        final int accentSoft;
        final int accentText;
        final int warn;
        final int warnSoft;
        final int warnBorder;
        final int danger;
        final int dangerSoft;

        Palette(boolean isDark) {
            this.isDark = isDark;
            if (isDark) {
                bg = Color.parseColor("#0D1117");
                surface = Color.parseColor("#161D26");
                surfacePressed = Color.parseColor("#232E3D");
                border = Color.parseColor("#293444");
                textPrimary = Color.parseColor("#F3F6FA");
                textMuted = Color.parseColor("#94A3B8");
                accent = Color.parseColor("#22C55E");
                accentSoft = Color.parseColor("#153526");
                accentText = Color.parseColor("#4ADE80");
                warn = Color.parseColor("#FBBF24");
                warnSoft = Color.parseColor("#2C2210");
                warnBorder = Color.parseColor("#5C4619");
                danger = Color.parseColor("#F87171");
                dangerSoft = Color.parseColor("#351A1C");
            } else {
                bg = Color.parseColor("#F2F5F9");
                surface = Color.parseColor("#FFFFFF");
                surfacePressed = Color.parseColor("#E5ECF4");
                border = Color.parseColor("#CFD9E5");
                textPrimary = Color.parseColor("#101828");
                textMuted = Color.parseColor("#4B5563");
                accent = Color.parseColor("#16A34A");
                accentSoft = Color.parseColor("#DCFCE7");
                accentText = Color.parseColor("#15803D");
                warn = Color.parseColor("#B45309");
                warnSoft = Color.parseColor("#FEF3C7");
                warnBorder = Color.parseColor("#F59E0B");
                danger = Color.parseColor("#DC2626");
                dangerSoft = Color.parseColor("#FEE2E2");
            }
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable fullscreenReapplyRunnable = this::applyFullscreen;
    private final Runnable clockRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            applyPaletteAndTexts();
            scheduleClockRefresh();
        }
    };

    private LinearLayout root;
    private LinearLayout topBar;
    private TextView titleView;
    private TextView statusPill;
    private LinearLayout releaseBtn;
    private TextView releaseBtnText;
    private LinearLayout closeBtn;
    private IconView closeIcon;

    private LinearLayout noticeBar;
    private TextView noticeText;

    private LinearLayout gridContainer;
    private LinearLayout row1;
    private LinearLayout row2;
    private final LinearLayout[] destCards = new LinearLayout[DESTINATIONS.length];
    private final LinearLayout[] destIconBadges = new LinearLayout[DESTINATIONS.length];
    private final IconView[] destIcons = new IconView[DESTINATIONS.length];
    private final TextView[] destTexts = new TextView[DESTINATIONS.length];

    private LinearLayout themeCard;
    private TextView themeLabel;
    private LinearLayout segmentTrack;
    private final LinearLayout[] modeBtns = new LinearLayout[3];
    private final IconView[] modeIcons = new IconView[3];
    private final TextView[] modeTexts = new TextView[3];
    private LinearLayout autoTimesRow;
    private TextView lightTimeBtn;
    private TextView darkTimeBtn;
    private TextView themeNowHint;

    private LinearLayout bottomBar;
    private TextView hintText;

    private float lastUnit = -1f;
    private int lastW = 0;
    private int lastH = 0;
    private int insetLeft = 0;
    private int insetTop = 0;
    private int insetRight = 0;
    private int insetBottom = 0;
    private boolean navInstalled = true;
    private boolean launching = false;
    private String overrideStatus = null;
    private boolean overrideError = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_FULLSCREEN);

        navInstalled = isPackageInstalled(NavIpc.NAV_PACKAGE);
        buildUi();
        setContentView(root);
        attachInsetsListener();
        applyFullscreen();
        applyPaletteAndTexts();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyFullscreen();
        scheduleFullscreenReapply();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyFullscreen();
            scheduleFullscreenReapply();
        }
    }

    private void scheduleFullscreenReapply() {
        handler.removeCallbacks(fullscreenReapplyRunnable);
        // Android 13 SystemUI can ignore an early hide() during the launch transition.
        handler.postDelayed(fullscreenReapplyRunnable, 250L);
    }

    private void attachInsetsListener() {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l = 0;
            int t = 0;
            int r = 0;
            int b = 0;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // Only pad for bars that SystemUI refuses to hide; zero when truly fullscreen.
                Insets vis = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                l = vis.left;
                t = vis.top;
                r = vis.right;
                b = vis.bottom;
            }
            if (l != insetLeft || t != insetTop || r != insetRight || b != insetBottom) {
                insetLeft = l;
                insetTop = t;
                insetRight = r;
                insetBottom = b;
                if (lastW > 0 && lastH > 0) {
                    lastUnit = computeUnit(lastW, lastH);
                    applyScale(lastUnit, lastW, lastH);
                }
            }
            return insets;
        });
    }

    @SuppressWarnings("deprecation")
    private void applyFullscreen() {
        Window window = getWindow();
        window.clearFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN);
        window.addFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setStatusBarContrastEnforced(false);
        window.setNavigationBarContrastEnforced(false);

        // Intentionally never calls setHideOverlayWindows(true) so third-party overlay islands keep working.
        WindowManager.LayoutParams lp = window.getAttributes();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        window.setAttributes(lp);

        // Legacy immersive sticky flags (API 29 + custom SystemUI compatibility).
        View decor = window.getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        NavBridgeService.setStatusListener(this);
        navInstalled = isPackageInstalled(NavIpc.NAV_PACKAGE);
        launching = false;
        applyPaletteAndTexts();
        scheduleClockRefresh();
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(fullscreenReapplyRunnable);
        handler.removeCallbacks(clockRefreshRunnable);
        NavBridgeService.clearStatusListener(this);
        super.onStop();
    }

    private float computeUnit(int w, int h) {
        int availW = Math.max(1, w - insetLeft - insetRight);
        int availH = Math.max(1, h - insetTop - insetBottom);
        return Math.min(availH, availW * 0.6f);
    }

    private void buildUi() {
        root = new LinearLayout(this) {
            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                if (w > 0 && h > 0) {
                    lastW = w;
                    lastH = h;
                    final float unit = computeUnit(w, h);
                    if (Math.abs(unit - lastUnit) > 1f) {
                        lastUnit = unit;
                        post(() -> applyScale(unit, w, h));
                    }
                }
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 1. Top bar
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        titleView = makeText("EV Nav", true);
        topBar.addView(titleView);

        statusPill = makeText("Ready", true);
        statusPill.setSingleLine(true);
        topBar.addView(statusPill);

        View spacer = new View(this);
        topBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        releaseBtn = new LinearLayout(this);
        releaseBtn.setOrientation(LinearLayout.HORIZONTAL);
        releaseBtn.setGravity(Gravity.CENTER);
        releaseBtn.setClickable(true);
        releaseBtn.setFocusable(true);
        releaseBtnText = makeText("Release RAM", true);
        releaseBtnText.setSingleLine(true);
        releaseBtn.addView(releaseBtnText);
        releaseBtn.setOnClickListener(v -> {
            NavBridgeService.disconnect(this);
            launching = false;
            overrideStatus = null;
            overrideError = false;
            applyPaletteAndTexts();
        });
        topBar.addView(releaseBtn);

        closeBtn = new LinearLayout(this);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setClickable(true);
        closeBtn.setFocusable(true);
        closeIcon = new IconView(this, IconView.ICON_CLOSE, Color.WHITE);
        closeBtn.addView(closeIcon);
        closeBtn.setOnClickListener(v -> finish());
        topBar.addView(closeBtn);

        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.12f));

        // 2. Top retry notice banner
        noticeBar = new LinearLayout(this);
        noticeBar.setOrientation(LinearLayout.HORIZONTAL);
        noticeBar.setGravity(Gravity.CENTER);
        noticeText = makeText("Note: First launch may fail — if it does, just try again.", true);
        noticeText.setSingleLine(true);
        noticeText.setEllipsize(TextUtils.TruncateAt.END);
        noticeText.setGravity(Gravity.CENTER);
        noticeBar.addView(noticeText);

        root.addView(noticeBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.065f));

        // 3. Destination 2x3 quick-pick grid (excludes Geofence and TPMS)
        gridContainer = new LinearLayout(this);
        gridContainer.setOrientation(LinearLayout.VERTICAL);

        row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);

        for (int i = 0; i < DESTINATIONS.length; i++) {
            final int destOrdinal = DESTINATIONS[i][0];
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setClickable(true);
            card.setFocusable(true);

            LinearLayout badge = new LinearLayout(this);
            badge.setGravity(Gravity.CENTER);
            IconView icon = new IconView(this, DESTINATIONS[i][1], Color.WHITE);
            badge.addView(icon);

            TextView label = makeText(DEST_LABELS[i], true);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);

            card.addView(badge);
            card.addView(label);
            card.setOnClickListener(v -> onDestinationClicked(destOrdinal));

            destCards[i] = card;
            destIconBadges[i] = badge;
            destIcons[i] = icon;
            destTexts[i] = label;

            LinearLayout parentRow = (i < 3) ? row1 : row2;
            parentRow.addView(card, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }

        gridContainer.addView(row1, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        gridContainer.addView(row2, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(gridContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.525f));

        // 4. Theme selector card (Light / Dark / Auto with set times)
        themeCard = new LinearLayout(this);
        themeCard.setOrientation(LinearLayout.HORIZONTAL);
        themeCard.setGravity(Gravity.CENTER_VERTICAL);

        themeLabel = makeText("Theme", true);
        themeLabel.setSingleLine(true);
        themeCard.addView(themeLabel);

        segmentTrack = new LinearLayout(this);
        segmentTrack.setOrientation(LinearLayout.HORIZONTAL);
        segmentTrack.setGravity(Gravity.CENTER_VERTICAL);

        String[] modeNames = {"Light", "Dark", "Auto"};
        int[] modeIconIds = {IconView.ICON_SUN, IconView.ICON_MOON, IconView.ICON_AUTO};
        for (int i = 0; i < 3; i++) {
            final int mode = i;
            LinearLayout btn = new LinearLayout(this);
            btn.setOrientation(LinearLayout.HORIZONTAL);
            btn.setGravity(Gravity.CENTER);
            btn.setClickable(true);
            btn.setFocusable(true);

            IconView icon = new IconView(this, modeIconIds[i], Color.WHITE);
            TextView tv = makeText(modeNames[i], true);
            tv.setSingleLine(true);
            btn.addView(icon);
            btn.addView(tv);
            btn.setOnClickListener(v -> {
                ThemePrefs.setMode(this, mode);
                NavBridgeService.applyThemeIfRunning(this);
                applyPaletteAndTexts();
                scheduleClockRefresh();
            });

            modeBtns[i] = btn;
            modeIcons[i] = icon;
            modeTexts[i] = tv;
            segmentTrack.addView(btn, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        themeCard.addView(segmentTrack, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f));

        autoTimesRow = new LinearLayout(this);
        autoTimesRow.setOrientation(LinearLayout.HORIZONTAL);
        autoTimesRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);

        lightTimeBtn = makeText("Light 06:00", true);
        lightTimeBtn.setGravity(Gravity.CENTER);
        lightTimeBtn.setSingleLine(true);
        lightTimeBtn.setClickable(true);
        lightTimeBtn.setFocusable(true);
        lightTimeBtn.setOnClickListener(v -> pickTime(true));

        darkTimeBtn = makeText("Dark 18:00", true);
        darkTimeBtn.setGravity(Gravity.CENTER);
        darkTimeBtn.setSingleLine(true);
        darkTimeBtn.setClickable(true);
        darkTimeBtn.setFocusable(true);
        darkTimeBtn.setOnClickListener(v -> pickTime(false));

        themeNowHint = makeText("", false);
        themeNowHint.setGravity(Gravity.CENTER);
        themeNowHint.setSingleLine(true);

        autoTimesRow.addView(lightTimeBtn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        autoTimesRow.addView(darkTimeBtn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        autoTimesRow.addView(themeNowHint, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        themeCard.addView(autoTimesRow, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1.25f));

        root.addView(themeCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.205f));

        // 5. Bottom subtle info strip
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
        hintText = makeText("", false);
        hintText.setSingleLine(true);
        hintText.setEllipsize(TextUtils.TruncateAt.END);
        bottomBar.addView(hintText);
        root.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.085f));
    }

    private void applyScale(float unit, int width, int height) {
        int availW = Math.max(1, width - insetLeft - insetRight);
        int availH = Math.max(1, height - insetTop - insetBottom);
        int padH = Math.round(availW * 0.035f);
        int padV = Math.round(availH * 0.022f);
        int gap = Math.round(unit * 0.024f);
        int cardGap = Math.round(unit * 0.022f);
        int stroke = Math.max(1, Math.round(unit * 0.003f));

        root.setPadding(
                insetLeft + padH,
                insetTop + padV,
                insetRight + padH,
                insetBottom + Math.round(padV * 0.55f));

        // Top bar
        topBar.setPadding(0, 0, 0, Math.round(gap * 0.45f));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.064f);

        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pillLp.leftMargin = Math.round(unit * 0.03f);
        statusPill.setLayoutParams(pillLp);
        statusPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.031f);
        statusPill.setPadding(Math.round(unit * 0.026f), Math.round(unit * 0.009f),
                Math.round(unit * 0.026f), Math.round(unit * 0.009f));

        LinearLayout.LayoutParams relLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(unit * 0.076f));
        relLp.rightMargin = Math.round(unit * 0.02f);
        releaseBtn.setLayoutParams(relLp);
        releaseBtn.setPadding(Math.round(unit * 0.028f), 0, Math.round(unit * 0.028f), 0);
        releaseBtnText.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.030f);

        int closeSize = Math.round(unit * 0.076f);
        closeBtn.setLayoutParams(new LinearLayout.LayoutParams(closeSize, closeSize));
        int closeIconSize = Math.round(closeSize * 0.50f);
        closeIcon.setLayoutParams(new LinearLayout.LayoutParams(closeIconSize, closeIconSize));

        // Notice banner
        LinearLayout.LayoutParams noticeLp = (LinearLayout.LayoutParams) noticeBar.getLayoutParams();
        noticeLp.bottomMargin = Math.round(gap * 0.75f);
        noticeBar.setLayoutParams(noticeLp);
        noticeBar.setPadding(Math.round(unit * 0.025f), 0, Math.round(unit * 0.025f), 0);
        noticeText.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.028f);

        // Grid rows
        LinearLayout.LayoutParams row1Lp = (LinearLayout.LayoutParams) row1.getLayoutParams();
        row1Lp.bottomMargin = cardGap;
        row1.setLayoutParams(row1Lp);

        int badgeSize = Math.round(unit * 0.106f);
        int iconSize = Math.round(badgeSize * 0.54f);
        for (int i = 0; i < DESTINATIONS.length; i++) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) destCards[i].getLayoutParams();
            int col = i % 3;
            lp.leftMargin = (col == 0) ? 0 : cardGap / 2;
            lp.rightMargin = (col == 2) ? 0 : cardGap / 2;
            destCards[i].setLayoutParams(lp);
            destCards[i].setPadding(Math.round(unit * 0.018f), Math.round(unit * 0.016f),
                    Math.round(unit * 0.018f), Math.round(unit * 0.016f));

            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(badgeSize, badgeSize);
            badgeLp.bottomMargin = Math.round(unit * 0.02f);
            destIconBadges[i].setLayoutParams(badgeLp);
            destIcons[i].setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
            destTexts[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.042f);
        }

        // Theme bar
        LinearLayout.LayoutParams themeCardLp = (LinearLayout.LayoutParams) themeCard.getLayoutParams();
        themeCardLp.topMargin = gap;
        themeCard.setLayoutParams(themeCardLp);
        themeCard.setPadding(Math.round(unit * 0.03f), Math.round(unit * 0.02f),
                Math.round(unit * 0.03f), Math.round(unit * 0.02f));

        themeLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.038f);
        LinearLayout.LayoutParams tLabelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLabelLp.rightMargin = Math.round(unit * 0.03f);
        themeLabel.setLayoutParams(tLabelLp);

        int segPad = Math.round(unit * 0.01f);
        segmentTrack.setPadding(segPad, segPad, segPad, segPad);
        int modeIconSize = Math.round(unit * 0.040f);
        for (int i = 0; i < 3; i++) {
            LinearLayout.LayoutParams mIconLp = new LinearLayout.LayoutParams(modeIconSize, modeIconSize);
            mIconLp.rightMargin = Math.round(unit * 0.014f);
            modeIcons[i].setLayoutParams(mIconLp);
            modeTexts[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.035f);
        }

        LinearLayout.LayoutParams autoLp = (LinearLayout.LayoutParams) autoTimesRow.getLayoutParams();
        autoLp.leftMargin = Math.round(unit * 0.025f);
        autoTimesRow.setLayoutParams(autoLp);

        LinearLayout.LayoutParams lBtnLp = (LinearLayout.LayoutParams) lightTimeBtn.getLayoutParams();
        lBtnLp.rightMargin = Math.round(unit * 0.015f);
        lightTimeBtn.setLayoutParams(lBtnLp);
        lightTimeBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.031f);
        darkTimeBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.031f);
        themeNowHint.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.031f);

        hintText.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 0.026f);

        // Re-apply corner radii matching the computed scale.
        applyPaletteInternal(new Palette(ThemePrefs.resolveIsDark(this)), unit, stroke);
    }

    private void applyPaletteAndTexts() {
        boolean isDark = ThemePrefs.resolveIsDark(this);
        Palette p = new Palette(isDark);
        float unit = (lastUnit > 0f) ? lastUnit : Math.min(
                getResources().getDisplayMetrics().heightPixels,
                getResources().getDisplayMetrics().widthPixels * 0.6f);
        int stroke = Math.max(1, Math.round(unit * 0.003f));
        applyPaletteInternal(p, unit, stroke);
    }

    private void applyPaletteInternal(Palette p, float unit, int stroke) {
        getWindow().setBackgroundDrawable(new ColorDrawable(p.bg));
        root.setBackgroundColor(p.bg);
        titleView.setTextColor(p.textPrimary);

        int mode = ThemePrefs.getMode(this);
        boolean serviceRunning = NavBridgeService.isRunning();

        // Status pill
        String status;
        int pillBg;
        int pillFg;
        if (!navInstalled) {
            status = "OlaEVNav missing";
            pillBg = p.dangerSoft;
            pillFg = p.danger;
        } else if (overrideError && overrideStatus != null) {
            status = overrideStatus;
            pillBg = p.dangerSoft;
            pillFg = p.danger;
        } else if (launching) {
            status = "Opening…";
            pillBg = p.accentSoft;
            pillFg = p.accentText;
        } else if (serviceRunning) {
            status = "Active · " + (p.isDark ? "Dark" : "Light");
            pillBg = p.accentSoft;
            pillFg = p.accentText;
        } else {
            status = "Ready · " + (p.isDark ? "Dark" : "Light");
            pillBg = p.surface;
            pillFg = p.textMuted;
        }
        statusPill.setText(status);
        statusPill.setTextColor(pillFg);
        statusPill.setBackground(rounded(pillBg, unit * 0.05f, stroke, p.border));

        releaseBtn.setVisibility(serviceRunning ? View.VISIBLE : View.GONE);
        releaseBtnText.setTextColor(p.danger);
        releaseBtn.setBackground(stateRounded(p.dangerSoft, p.surfacePressed, unit * 0.03f, stroke, p.danger));

        closeIcon.setColor(p.textPrimary);
        closeBtn.setBackground(stateRounded(p.surface, p.surfacePressed, unit * 0.03f, stroke, p.border));

        // Top retry notice banner
        noticeText.setTextColor(p.warn);
        noticeBar.setBackground(rounded(p.warnSoft, unit * 0.025f, stroke, p.warnBorder));

        // Destination cards
        float cardRadius = unit * 0.04f;
        float badgeRadius = unit * 0.055f;
        for (int i = 0; i < DESTINATIONS.length; i++) {
            destCards[i].setAlpha(navInstalled ? 1f : 0.45f);
            destCards[i].setEnabled(navInstalled && !launching);
            destCards[i].setBackground(stateRounded(p.surface, p.surfacePressed, cardRadius, stroke, p.border));
            destIconBadges[i].setBackground(rounded(p.accentSoft, badgeRadius, 0, Color.TRANSPARENT));
            destIcons[i].setColor(p.accentText);
            destTexts[i].setTextColor(p.textPrimary);
        }

        // Theme card
        themeCard.setBackground(rounded(p.surface, unit * 0.04f, stroke, p.border));
        themeLabel.setTextColor(p.textPrimary);
        segmentTrack.setBackground(rounded(p.bg, unit * 0.032f, stroke, p.border));

        for (int i = 0; i < 3; i++) {
            boolean selected = (i == mode);
            if (selected) {
                modeBtns[i].setBackground(rounded(p.accent, unit * 0.026f, 0, Color.TRANSPARENT));
                int fg = Color.parseColor("#08140C");
                modeIcons[i].setColor(fg);
                modeTexts[i].setTextColor(fg);
            } else {
                modeBtns[i].setBackground(stateRounded(Color.TRANSPARENT, p.surfacePressed,
                        unit * 0.026f, 0, Color.TRANSPARENT));
                modeIcons[i].setColor(p.textMuted);
                modeTexts[i].setTextColor(p.textMuted);
            }
        }

        boolean isAuto = (mode == ThemePrefs.MODE_AUTO);
        lightTimeBtn.setVisibility(isAuto ? View.VISIBLE : View.GONE);
        darkTimeBtn.setVisibility(isAuto ? View.VISIBLE : View.GONE);
        themeNowHint.setVisibility(isAuto ? View.GONE : View.VISIBLE);

        if (isAuto) {
            lightTimeBtn.setText("Light " + ThemePrefs.formatMinutes(ThemePrefs.getLightStartMinutes(this)));
            darkTimeBtn.setText("Dark " + ThemePrefs.formatMinutes(ThemePrefs.getDarkStartMinutes(this)));
            lightTimeBtn.setTextColor(!p.isDark ? p.accentText : p.textPrimary);
            darkTimeBtn.setTextColor(p.isDark ? p.accentText : p.textPrimary);
            lightTimeBtn.setBackground(stateRounded(!p.isDark ? p.accentSoft : p.bg, p.surfacePressed,
                    unit * 0.028f, stroke, !p.isDark ? p.accent : p.border));
            darkTimeBtn.setBackground(stateRounded(p.isDark ? p.accentSoft : p.bg, p.surfacePressed,
                    unit * 0.028f, stroke, p.isDark ? p.accent : p.border));
        } else {
            themeNowHint.setText(mode == ThemePrefs.MODE_LIGHT ? "Always Light" : "Always Dark");
            themeNowHint.setTextColor(p.textMuted);
            themeNowHint.setBackground(rounded(p.bg, unit * 0.028f, stroke, p.border));
        }

        if (!navInstalled) {
            hintText.setText("Install com.olaelectric.olaevnavigation to launch maps");
            hintText.setTextColor(p.danger);
        } else if (overrideError && overrideStatus != null) {
            hintText.setText(overrideStatus + " · Tap any card to retry");
            hintText.setTextColor(p.danger);
        } else {
            hintText.setText("Bridge unbinds on Exit / Home to save RAM · Unmodified OlaEVNavigation");
            hintText.setTextColor(p.textMuted);
        }
    }

    private void onDestinationClicked(int destinationOrdinal) {
        if (!navInstalled || launching) {
            return;
        }
        launching = true;
        overrideStatus = null;
        overrideError = false;
        applyPaletteAndTexts();
        NavBridgeService.launchDestination(this, destinationOrdinal);
    }

    private void pickTime(final boolean forLightStart) {
        int current = forLightStart
                ? ThemePrefs.getLightStartMinutes(this)
                : ThemePrefs.getDarkStartMinutes(this);
        int dialogTheme = ThemePrefs.resolveIsDark(this)
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        TimePickerDialog dialog = new TimePickerDialog(
                this,
                dialogTheme,
                (view, hourOfDay, minute) -> {
                    int total = hourOfDay * 60 + minute;
                    if (forLightStart) {
                        ThemePrefs.setLightStartMinutes(this, total);
                    } else {
                        ThemePrefs.setDarkStartMinutes(this, total);
                    }
                    NavBridgeService.applyThemeIfRunning(this);
                    applyPaletteAndTexts();
                    scheduleClockRefresh();
                },
                current / 60,
                current % 60,
                true);
        dialog.setTitle(forLightStart ? "Light theme starts at" : "Dark theme starts at");
        dialog.show();
    }

    private void scheduleClockRefresh() {
        handler.removeCallbacks(clockRefreshRunnable);
        long delayMs = ThemePrefs.millisUntilNextTransition(this);
        if (delayMs > 0L) {
            handler.postDelayed(clockRefreshRunnable, delayMs);
        }
    }

    private boolean isPackageInstalled(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private TextView makeText(String text, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return tv;
    }

    private static GradientDrawable rounded(int fill, float radius, int strokeWidth, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (strokeWidth > 0) {
            d.setStroke(strokeWidth, strokeColor);
        }
        return d;
    }

    private static StateListDrawable stateRounded(
            int normal, int pressed, float radius, int strokeWidth, int strokeColor) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, rounded(pressed, radius, strokeWidth, strokeColor));
        s.addState(new int[]{android.R.attr.state_focused}, rounded(pressed, radius, strokeWidth, strokeColor));
        s.addState(new int[]{}, rounded(normal, radius, strokeWidth, strokeColor));
        return s;
    }

    @Override
    public void onConnecting() {
        launching = true;
        overrideError = false;
        overrideStatus = null;
        applyPaletteAndTexts();
    }

    @Override
    public void onLaunched() {
        launching = false;
        overrideError = false;
        overrideStatus = null;
        // Destroy the quick-pick UI immediately so only the tiny bridge service stays in memory.
        finish();
    }

    @Override
    public void onError(String message) {
        launching = false;
        overrideError = true;
        overrideStatus = message;
        applyPaletteAndTexts();
    }

    @Override
    public void onDisconnected() {
        launching = false;
        applyPaletteAndTexts();
    }
}
