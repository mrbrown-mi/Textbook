package com.textbook.pathyaboi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

public class ReaderActivity extends Activity {
    private PdfRenderer renderer;
    private ParcelFileDescriptor fd;
    private final Object renderLock = new Object();
    private PageView pageView;
    private TextView pageLabel, titleView, subView, sliderLabel;
    private OutlineIcon bookmarkBtn, bookmarkToolIcon;
    private OutlineIcon modeToolIcon; private TextView modeToolLabel; // v1.6 scrolling toggle
    private SeekBar slider;
    private LinearLayout topBar, bottomBar, penBar;
    private int page, pageCount;
    private String bookId, subject;
    private SharedPreferences prefs;
    private boolean night, chrome = true;
    // v1.5.1: fullscreen is separate from chrome. Tapping the page only
    // toggles chrome; system bars stay hidden until explicit exit.
    private boolean fullscreen;
    private Button exitFullBtn;
    private long lastFullBackAt;
    private boolean bnLang() { return "bn".equals(spStr("appLang", "en")); }
    private String L(String en, String bn) { return bnLang() ? bn : en; }
    private long sessionStart;
    private Bitmap currentBitmap;
    private boolean continuousMode;
    private float pageAspect = 1.35f;
    private final java.util.concurrent.ExecutorService renderExec =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private MediaRecorder recorder; private MediaPlayer player;
    private boolean recording; private long recordStart; private int recordPage;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private TextView voiceStatus, pageBubble; private boolean paperMode, keepAwake; private Button voiceRecBtn, voicePlayBtn;
    private static final int REQ_MIC = 77;

    private Object spRaw(String k) { try { return prefs.getAll().get(k); } catch (Throwable t) { return null; } }
    private int spInt(String k, int def) { return Logic.asInt(spRaw(k), def); }
    private long spLong(String k, long def) { return Logic.asLong(spRaw(k), def); }
    private boolean spBool(String k, boolean def) { return Logic.asBool(spRaw(k), def); }
    private String spStr(String k, String def) { String v = Logic.asString(spRaw(k), def); return v == null ? def : v; }
    private java.util.Set<String> spSet(String k) { return Logic.asStringSet(spRaw(k)); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        registerPredictiveBack(); // v1.0.5 predictive/gesture back
        prefs = getSharedPreferences("pathyaboi", MODE_PRIVATE);
        bookId = getIntent().getStringExtra("id");
        subject = getIntent().getStringExtra("subject");
        String path = getIntent().getStringExtra("path");
        int startPage = getIntent().getIntExtra("page", -1);
        night = spBool("night", false); paperMode = spBool("paperMode", false); keepAwake = spBool("keepAwake", true);
        if (keepAwake) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sessionStart = System.currentTimeMillis();

        // v1.2.1: vertical stack so the page sits BETWEEN the bars and
        // centres in the truly available area (was full-screen under chrome).
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(night ? 0xFF111827 : 0xFFF1F5F9);
        // status-bar inset: keep chrome below clock/icons
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(0, in.getSystemWindowInsetTop(), 0, in.getSystemWindowInsetBottom());
            return in;
        });

        pageView = new PageView(this);
        pageView.night = night; pageView.paperMode = paperMode;
        pageView.fitWidth = spBool("fitWidth", true);
        pageView.listener = new PageView.Listener() {
            public void onSwipe(int dir) {
                if (spreadActive()) stepSpread(dir); else goTo(page + dir);
            }
            public void onTapCenter() { /* v1.0.2: no fullscreen/chrome hiding */ }
            public void onStrokesChanged() { saveStrokes(); }
            public void onPageChanged(int p) {
                if (p != page) { page = p; updateLabels();
                    prefs.edit().putInt("page:" + bookId, page).apply(); }
            }
            public void onNeedPages(int center) { renderWindow(center); }
            public void onStrokesChangedFor(int p) { saveStrokesFor(p); }
        };

        // ---- top bar ----
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(barBg());
        topBar.setPadding(dp(6), dp(8), dp(6), dp(8));
        topBar.addView(topIconBtn("back", L("Back","ফিরুন"), v -> goHome()),
                new LinearLayout.LayoutParams(dp(44), dp(48)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(8), 0, dp(4), 0);
        titleView = tv(subject, 17, fg(), true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        try { titleView.setAutoSizeTextTypeUniformWithConfiguration(12, 17, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP); } catch (Throwable ignored) {}
        subView = tv("", 12.5f, subFg(), false);
        subView.setSingleLine(true);
        subView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(titleView); titles.addView(subView);
        topBar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        bookmarkBtn = new OutlineIcon(this, "bookmark", Color.WHITE);
        bookmarkBtn.setContentDescription(L("Bookmark or record","বুকমার্ক বা রেকর্ড"));
        LinearLayout bmWrap = new LinearLayout(this);
        bmWrap.setGravity(Gravity.CENTER);
        bmWrap.setBackground(circleBg(0x33FFFFFF));
        bmWrap.addView(bookmarkBtn, new LinearLayout.LayoutParams(dp(25), dp(25)));
        bmWrap.setOnClickListener(v -> bookmarkOptions());
        bmWrap.setOnLongClickListener(v -> { showBookmarks(); return true; });
        LinearLayout.LayoutParams bmlp = new LinearLayout.LayoutParams(dp(46), dp(46));
        bmlp.rightMargin = dp(6); topBar.addView(bmWrap, bmlp);
        ImageButton shareBtn = shareIconBtn(dp(24));
        shareBtn.setContentDescription(L("Share page as image","পৃষ্ঠা ছবি হিসেবে শেয়ার"));
        shareBtn.setOnClickListener(v -> sharePage());
        shareBtn.setBackground(circleBg(0x33FFFFFF));
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(dp(46), dp(46));
        shlp.rightMargin = dp(6); topBar.addView(shareBtn, shlp);
        TextView aa = tv("Aa", 19, Color.WHITE, true);
        aa.setGravity(Gravity.CENTER);
        aa.setBackground(circleBg(0x33FFFFFF));
        aa.setContentDescription(L("Reading settings","পড়ার সেটিংস"));
        aa.setOnClickListener(v -> textSettings());
        topBar.addView(aa, new LinearLayout.LayoutParams(dp(46), dp(46)));
        root.addView(topBar, new LinearLayout.LayoutParams(-1, -2));

        // ---- pen bar (highlight tools) ----
        penBar = buildPenBar();
        penBar.setVisibility(View.GONE);
        root.addView(penBar, new LinearLayout.LayoutParams(-1, -2));
        root.addView(pageView, new LinearLayout.LayoutParams(-1, 0, 1f));

        // ---- bottom bar ----
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setBackgroundColor(barBg());
        bottomBar.setPadding(dp(14), dp(8), dp(14), dp(10));

        LinearLayout sliderRow = new LinearLayout(this);
        sliderRow.setOrientation(LinearLayout.HORIZONTAL);
        sliderRow.setGravity(Gravity.CENTER_VERTICAL);
        sliderLabel = tv("", 13, fg(), false);
        slider = new SeekBar(this);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user) sliderLabel.setText(L("Page ","পৃষ্ঠা ") + (p + 1) + " / " + pageCount);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) { goTo(s.getProgress()); }
        });
        sliderRow.addView(sliderLabel);
        sliderRow.addView(slider, new LinearLayout.LayoutParams(0, -2, 1f));
        bottomBar.addView(sliderRow);

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.addView(toolBtn("grid", L("Thumbnails","ছোট ছবি"), v -> thumbnails()));
        tools.addView(toolBtn("contents", L("Contents","সূচি"), v -> contents()));
        tools.addView(toolBtn("pen", L("Highlight","হাইলাইট"), v -> togglePen()));
        // v1.5.4: Bookmark tool TOGGLES current page (was: opened list,
        // so tapping it could never add — Mohammad "Can't bookmark").
        // Long-press opens the saved-bookmarks list; Contents lists them too.
        View bmTool = toolBtn("bookmark", L("Bookmark","বুকমার্ক"), v -> toggleBookmark());
        bmTool.setOnLongClickListener(v -> { showBookmarks(); return true; });
        tools.addView(bmTool);
        // v1.6 Mohammad: no Text tool (three dots top = settings), no
        // bottom Share (top share only). Scrolling-mode toggle instead:
        // label/icon show the mode you switch TO.
        View modeTool = toolBtn("continuous", L("Continuous","টানা স্ক্রল"),
                v -> setContinuousMode(!continuousMode));
        modeToolIcon = (OutlineIcon) ((LinearLayout) modeTool).getChildAt(0);
        modeToolLabel = (TextView) ((LinearLayout) modeTool).getChildAt(1);
        tools.addView(modeTool);
        tools.addView(toolBtn("full", L("Full","পূর্ণ"), v -> enterFullscreen()));
        bottomBar.addView(tools);

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(0, dp(6), 0, 0);
        Button prev = pillBtn(L("‹  Previous","‹  আগের"), false);
        prev.setOnClickListener(v -> { if (spreadActive()) stepSpread(-1); else goTo(page - 1); });
        pageLabel = tv("", 15, fg(), true);
        pageLabel.setGravity(Gravity.CENTER);
        pageLabel.setPadding(dp(10), dp(8), dp(10), dp(8));
        pageLabel.setOnClickListener(v -> jumpDialog());
        Button next = pillBtn(L("Next Page  ›","পরের পৃষ্ঠা  ›"), true);
        next.setOnClickListener(v -> { if (spreadActive()) stepSpread(1); else goTo(page + 1); });
        nav.addView(prev, new LinearLayout.LayoutParams(0, dp(46), 1f));
        nav.addView(pageLabel, new LinearLayout.LayoutParams(dp(92), -2));
        nav.addView(next, new LinearLayout.LayoutParams(0, dp(46), 1f));
        bottomBar.addView(nav);
        bottomBar.setVisibility(View.GONE); root.addView(bottomBar, new LinearLayout.LayoutParams(-1, -2)); // v1.0.2 no bottom bar
        // Floating exit-fullscreen button, upper-right, always visible
        // while fullscreen (safe inset margins, above page + chrome).
        FrameLayout frame = new FrameLayout(this);
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        exitFullBtn = new Button(this);
        exitFullBtn.setText("✕");
        exitFullBtn.setTextSize(15);
        exitFullBtn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        exitFullBtn.setTextColor(Color.WHITE);
        exitFullBtn.setMinWidth(0); exitFullBtn.setMinimumWidth(0);
        exitFullBtn.setPadding(dp(10), 0, dp(10), 0);
        android.graphics.drawable.GradientDrawable eg =
                new android.graphics.drawable.GradientDrawable();
        eg.setColor(0xCC111827); eg.setCornerRadius(dp(22));
        eg.setStroke(dp(1), 0x66FFFFFF);
        exitFullBtn.setBackground(eg);
        exitFullBtn.setContentDescription(L("Exit full screen","পূর্ণ স্ক্রিন থেকে বের হন"));
        exitFullBtn.setOnClickListener(v -> exitFullscreen());
        exitFullBtn.setVisibility(View.GONE);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(dp(58), dp(44));
        elp.gravity = Gravity.TOP | Gravity.END;
        elp.topMargin = dp(16); elp.rightMargin = dp(14);
        frame.addView(exitFullBtn, elp);
        pageBubble = tv("", 13, Color.WHITE, true);
        pageBubble.setGravity(Gravity.CENTER);
        pageBubble.setBackground(circleBg(0xCC14532D));
        pageBubble.setPadding(dp(8), dp(6), dp(8), dp(6));
        pageBubble.setOnClickListener(v -> jumpDialog());
        FrameLayout.LayoutParams pblp = new FrameLayout.LayoutParams(-2, -2);
        pblp.gravity = Gravity.CENTER_VERTICAL | Gravity.END; pblp.rightMargin = dp(8);
        frame.addView(pageBubble, pblp);
        setContentView(frame);

        try {
            fd = ParcelFileDescriptor.open(new File(path), ParcelFileDescriptor.MODE_READ_ONLY);
            renderer = new PdfRenderer(fd);
            pageCount = renderer.getPageCount();
            prefs.edit().putInt("total:" + bookId, pageCount)
                    .putLong("opened:" + bookId, System.currentTimeMillis()).apply();
            page = Logic.clampPage(startPage >= 0 ? startPage
                    : spInt("page:" + bookId, 0), pageCount);
            slider.setMax(Math.max(0, pageCount - 1));
            try (PdfRenderer.Page first = renderer.openPage(0)) {
                pageAspect = (float) first.getHeight() / Math.max(1, first.getWidth());
            } catch (Exception ignored) {}
            if (!prefs.contains("reader102")) prefs.edit().putBoolean("continuous", true).putBoolean("reader102", true).apply();
            continuousMode = spBool("continuous", true);
            updateModeTool();
            loadAllStrokes();
            if (continuousMode) {
                pageView.setContinuous(true, pageCount, pageAspect, page);
                updateLabels(); renderWindow(page);
            } else render();
        } catch (Exception e) {
            Toast.makeText(this, L("Could not open this book. Please download again.","বইটি খোলা যায়নি। আবার ডাউনলোড করুন।"), Toast.LENGTH_LONG).show();
            finish();
        }
    }

    // v1.6 landscape open-book spread (single-page mode only;
    // continuous keeps vertical scrolling with capped page width).
    private boolean landscape() {
        return getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }
    private boolean spreadActive() { return !continuousMode && landscape() && pageCount > 1; }
    private void stepSpread(int dir) {
        int np = Logic.spreadStep(page, dir, pageCount);
        if (np != Logic.spreadLeft(page, pageCount) || page != np) { page = np; render(); }
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (renderer == null) return;
        if (continuousMode) { pageView.scrollToPage(page); updateLabels(); }
        else render(); // portrait single <-> landscape spread
    }
    private void updateModeTool() {
        if (modeToolIcon == null || modeToolLabel == null) return;
        // Shows the mode a tap switches TO.
        modeToolIcon.setKind(continuousMode ? "page" : "continuous");
        modeToolLabel.setText(continuousMode ? L("Single","এক পৃষ্ঠা") : L("Continuous","টানা স্ক্রল"));
    }
    private String pageRangeText() {
        if (spreadActive()) {
            int left = Logic.spreadLeft(page, pageCount);
            int right = Logic.spreadRight(page, pageCount);
            if (right >= 0) return (left + 1) + "–" + (right + 1);
            return String.valueOf(left + 1);
        }
        return String.valueOf(page + 1);
    }
    private int barBg() { return night ? 0xFF0B2E35 : 0xFF14424F; } // v1.0.2 reference teal
    private android.graphics.drawable.GradientDrawable circleBg(int color) { android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(24)); return g; }
    private int fg() { return 0xFFFFFFFF; }
    private int subFg() { return 0xFFC7D8DC; }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    private TextView tv(String t, float size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(size); v.setTextColor(color);
        if (bold) v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return v;
    }
    /** Mohammad's supplied curved-arrow share icon (assets/share_icon.png,
     *  transparent), tinted to the bar foreground (white in night mode). */
    private Bitmap shareBitmap() {
        try (java.io.InputStream in = getAssets().open("share_icon.png")) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) { return null; }
    }
    private ImageButton shareIconBtn(int iconDp) {
        ImageButton b = new ImageButton(this);
        Bitmap bm = shareBitmap();
        if (bm != null) b.setImageBitmap(bm);
        b.setColorFilter(Color.WHITE);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setBackgroundColor(Color.TRANSPARENT);
        int pad = Math.max(0, (dp(42) - iconDp) / 2);
        b.setPadding(pad, pad, pad, pad);
        return b;
    }
    private int iconColor() { return night ? 0xFF93C5FD : OutlineIcon.BLUE; }
    private View topIconBtn(String kind, String desc, View.OnClickListener click) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setGravity(Gravity.CENTER);
        OutlineIcon ic = new OutlineIcon(this, kind, kind.equals("back") ? Color.WHITE : iconColor());
        wrap.addView(ic, new LinearLayout.LayoutParams(dp(25), dp(25)));
        wrap.setContentDescription(desc);
        wrap.setOnClickListener(click);
        return wrap;
    }
    private View toolBtn(String kind, String label, View.OnClickListener click) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(1), dp(6), dp(1), dp(2));
        OutlineIcon i = new OutlineIcon(this, kind, iconColor());
        if (kind.equals("bookmark")) bookmarkToolIcon = i;
        TextView l = tv(label, 10.5f, subFg(), false); l.setGravity(Gravity.CENTER);
        l.setSingleLine(true); l.setPadding(0, dp(2), 0, 0);
        // v1.5.4: bounded width so auto-shrink engages — labels were
        // clipping (Thumbn…/Bookma…) at wrap-content width.
        try { l.setAutoSizeTextTypeUniformWithConfiguration(7, 11, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP); } catch (Throwable ignored) {}
        box.addView(i, new LinearLayout.LayoutParams(dp(24), dp(24)));
        box.addView(l, new LinearLayout.LayoutParams(-1, -2));
        box.setOnClickListener(click);
        box.setContentDescription(label);
        box.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        return box;
    }
    private Button pillBtn(String t, boolean primary) {
        Button b = new Button(this);
        b.setText(t); b.setTextSize(15);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setTextColor(primary ? Color.WHITE : 0xFF111827); // v1.0.4 dark on light (was white-on-light invisible)
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(primary ? 0xFF2563EB : 0xFFEEF2F7); g.setStroke(dp(1), 0xFFD7DEE8);
        g.setCornerRadius(dp(12));
        b.setBackground(g);
        b.setSingleLine(true);
        try { b.setAutoSizeTextTypeUniformWithConfiguration(11, 15, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP); } catch (Throwable ignored) {}
        return b;
    }
    private void enterFullscreen() {
        fullscreen = true; chrome = false; lastFullBackAt = 0; applyChrome();
        Toast.makeText(this, L("Full screen • tap ✕ top-right or press Back twice to exit",
                "পূর্ণ স্ক্রিন • বের হতে উপরে ডানে ✕ চাপুন বা দুবার Back চাপুন"),
                Toast.LENGTH_SHORT).show();
    }
    private void exitFullscreen() {
        fullscreen = false; chrome = true; lastFullBackAt = 0; applyChrome();
    }
    private void applyChrome() {
        topBar.setVisibility(View.VISIBLE);
        bottomBar.setVisibility(View.GONE);
        if (!chrome) penBar.setVisibility(View.GONE);
        else if (pageView.highlightMode) penBar.setVisibility(View.VISIBLE);
        if (exitFullBtn != null) {
            exitFullBtn.setVisibility(fullscreen ? View.VISIBLE : View.GONE);
            // Keep clear of the top bar when chrome is shown in fullscreen.
            FrameLayout.LayoutParams lp =
                    (FrameLayout.LayoutParams) exitFullBtn.getLayoutParams();
            lp.topMargin = dp(chrome ? 84 : 16);
            exitFullBtn.setLayoutParams(lp);
            exitFullBtn.bringToFront();
        }
        // System bars follow fullscreen only, never chrome taps.
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController c = getWindow().getInsetsController();
                if (c != null) {
                    if (!fullscreen) c.show(WindowInsets.Type.systemBars());
                    else { c.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                        c.hide(WindowInsets.Type.systemBars()); }
                }
            } else {
                getWindow().getDecorView().setSystemUiVisibility(!fullscreen
                        ? View.SYSTEM_UI_FLAG_VISIBLE
                        : View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                          | View.SYSTEM_UI_FLAG_FULLSCREEN
                          | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
            }
        } catch (Throwable ignored) {}
    }
    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has && fullscreen) applyChrome();
    }

    // ---- highlight pen bar ----
    private LinearLayout buildPenBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(night ? 0xFF1F2937 : 0xFFFFFBEB);
        bar.setPadding(dp(10), dp(6), dp(10), dp(6));
        int[] colors = {0x66FFEB3B, 0x664ADE80, 0x66F472B6, 0x6660A5FA, 0x66FB923C};
        String[] names = {"Yellow", "Green", "Pink", "Blue", "Orange"};
        for (int i = 0; i < colors.length; i++) {
            final int c = colors[i];
            View dot = new View(this);
            android.graphics.drawable.GradientDrawable dg =
                    new android.graphics.drawable.GradientDrawable();
            dg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            dg.setColor(c | 0xFF000000); dg.setStroke(dp(1), 0x33000000);
            dot.setBackground(dg);
            dot.setContentDescription(names[i] + " marker");
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(26), dp(26));
            dlp.setMargins(dp(6), dp(4), dp(6), dp(4)); dot.setLayoutParams(dlp);
            final String nm = names[i];
            dot.setOnClickListener(v -> { pageView.penColor = c; pageView.eraserMode = false;
                Toast.makeText(this, nm + " marker", Toast.LENGTH_SHORT).show(); });
            bar.addView(dot);
        }
        bar.addView(topIconBtn("eraser", L("Eraser","মুছুন"), v -> { pageView.eraserMode = true;
            Toast.makeText(this, L("Eraser — tap a highlight to remove","ইরেজার — হাইলাইটে চাপ দিন"), Toast.LENGTH_SHORT).show(); }),
                new LinearLayout.LayoutParams(dp(42), dp(42)));
        bar.addView(topIconBtn("undo", L("Undo","ফিরিয়ে নিন"), v -> { if (!pageView.undoStroke())
            Toast.makeText(this, L("Nothing to undo","ফিরিয়ে নেওয়ার কিছু নেই"), Toast.LENGTH_SHORT).show(); }),
                new LinearLayout.LayoutParams(dp(42), dp(42)));
        View clear = topIconBtn("trash", L("Clear highlights","হাইলাইট মুছুন"), v -> new AlertDialog.Builder(this)
                .setTitle(L("Clear highlights on this page?","এই পৃষ্ঠার হাইলাইট মুছবেন?"))
                .setPositiveButton(L("Clear","মুছুন"), (d, i) -> pageView.clearStrokes())
                .setNegativeButton(L("Cancel","বাতিল"), null).show());
        bar.addView(clear, new LinearLayout.LayoutParams(dp(42), dp(42)));
        Button done = pillBtn(L("Done","হয়ে গেছে"), true);
        done.setOnClickListener(v -> togglePen());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(84), dp(40));
        lp.leftMargin = dp(6);
        bar.addView(done, lp);
        return bar;
    }
    private void togglePen() {
        pageView.highlightMode = !pageView.highlightMode;
        if (pageView.highlightMode) { chrome = true; applyChrome(); penBar.setVisibility(View.VISIBLE);
            Toast.makeText(this, L("Draw on the page to highlight","হাইলাইট করতে পৃষ্ঠায় আঁকুন"), Toast.LENGTH_SHORT).show(); }
        else penBar.setVisibility(View.GONE);
    }
    private String hlKey() { return "hl:" + bookId + ":" + page; }
    private void saveStrokes() { saveStrokesFor(page); }
    private void saveStrokesFor(int p) {
        java.util.List<Logic.Stroke> list = (continuousMode || pageView.spread)
                ? pageView.strokesMap.get(p) : pageView.strokes;
        String enc = Logic.encodeStrokes(list == null ? new ArrayList<>() : list);
        SharedPreferences.Editor e = prefs.edit();
        String key = "hl:" + bookId + ":" + p;
        if (enc.isEmpty()) e.remove(key); else e.putString(key, enc);
        e.apply();
    }
    private void loadAllStrokes() {
        pageView.strokesMap.clear();
        String prefix = "hl:" + bookId + ":";
        for (java.util.Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            if (!e.getKey().startsWith(prefix)) continue;
            try {
                int p = Integer.parseInt(e.getKey().substring(prefix.length()));
                pageView.strokesMap.put(p, Logic.decodeStrokes(String.valueOf(e.getValue())));
            } catch (Exception ignored) {}
        }
    }

    private void goTo(int p) {
        int np = Logic.clampPage(p, pageCount);
        if (continuousMode) {
            page = np; pageView.scrollToPage(np); updateLabels();
            prefs.edit().putInt("page:" + bookId, page).apply();
            return;
        }
        if (np == page && currentBitmap != null) return;
        page = np; render();
    }
    private void renderWindow(int center) {
        if (!continuousMode || renderer == null) return;
        pageView.evictOutside(center);
        final int w = Math.min(1400, Math.max(700,
                (int) (getResources().getDisplayMetrics().widthPixels * 1.35f)));
        for (int p = Math.max(0, center - 1); p <= Math.min(pageCount - 1, center + 1); p++) {
            if (pageView.bitmaps.containsKey(p)) continue;
            final int fp = p;
            renderExec.execute(() -> {
                Bitmap bm = renderPage(fp, w);
                if (bm != null) runOnUiThread(() -> {
                    if (continuousMode && Math.abs(fp - page) <= 2)
                        pageView.setPageBitmap(fp, bm);
                });
            });
        }
    }
    private void updateLabels() {
        pageLabel.setText(pageRangeText() + " / " + pageCount);
        sliderLabel.setText(L("Page ","পৃষ্ঠা ") + pageRangeText() + " / " + pageCount);
        slider.setProgress(page);
        String extra = "";
        if (!spStr("note:" + bookId + ":" + page, "").isEmpty()) extra += L("  •  note","  •  নোট");
        if (!spStr("voice:" + bookId + ":" + page, "").isEmpty()) extra += L("  •  voice","  •  ভয়েস");
        subView.setText(L("Page ","পৃষ্ঠা ") + pageRangeText() + L(" of "," / ") + pageCount + extra);
        if (pageBubble != null) pageBubble.setText(pageRangeText() + "\n/ " + pageCount);
        updateBookmarkIcons();
    }
    private Bitmap renderPage(int p, int targetW) {
        synchronized (renderLock) {
            try (PdfRenderer.Page pg = renderer.openPage(p)) {
                int w = Math.max(120, targetW);
                int h = (int) (w * (float) pg.getHeight() / Math.max(1, pg.getWidth()));
                Bitmap bm = Bitmap.createBitmap(w, Math.min(h, 3200), Bitmap.Config.ARGB_8888);
                bm.eraseColor(Color.WHITE);
                pg.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bm;
            } catch (Exception e) { return null; }
        }
    }
    private void render() {
        if (renderer == null) return;
        if (spreadActive()) { renderSpread(); return; }
        int w = Math.min(1700, Math.max(800,
                (int) (getResources().getDisplayMetrics().widthPixels * 1.6f)));
        Bitmap bm = renderPage(page, w);
        if (bm == null) { Toast.makeText(this, L("Page could not be shown","পৃষ্ঠা দেখানো যায়নি"), Toast.LENGTH_SHORT).show(); return; }
        currentBitmap = bm;
        pageView.setBitmap(bm);
        pageView.setStrokes(Logic.decodeStrokes(spStr(hlKey(), "")));
        pageView.strokesMap.put(page, new ArrayList<>(pageView.strokes));
        pageLabel.setText(pageRangeText() + " / " + pageCount);
        sliderLabel.setText(L("Page ","পৃষ্ঠা ") + pageRangeText() + " / " + pageCount);
        slider.setProgress(page);
        subView.setText(L("Page ","পৃষ্ঠা ") + pageRangeText() + L(" of "," / ") + pageCount
                + (spStr("note:" + bookId + ":" + page, "").isEmpty() ? "" : L("  •  note","  •  নোট")));
        updateBookmarkIcons();
        prefs.edit().putInt("page:" + bookId, page).apply();
    }
    /** v1.6: render both pages of the spread; bookmark/note/voice/share
     *  act on the current (focus) page, highlight on the page drawn on. */
    private void renderSpread() {
        int left = Logic.spreadLeft(page, pageCount);
        int right = Logic.spreadRight(page, pageCount);
        int w = Math.min(1200, Math.max(650,
                (int) (getResources().getDisplayMetrics().widthPixels * 0.62f)));
        Bitmap bmL = renderPage(left, w);
        if (bmL == null) { Toast.makeText(this, L("Page could not be shown","পৃষ্ঠা দেখানো যায়নি"), Toast.LENGTH_SHORT).show(); return; }
        Bitmap bmR = right >= 0 ? renderPage(right, w) : null;
        currentBitmap = bmL;
        loadAllStrokes();
        pageView.setSpread(left, right, bmL, bmR,
                Logic.decodeStrokes(spStr("hl:" + bookId + ":" + left, "")),
                right >= 0 ? Logic.decodeStrokes(spStr("hl:" + bookId + ":" + right, "")) : null);
        pageLabel.setText(pageRangeText() + " / " + pageCount);
        sliderLabel.setText(L("Page ","পৃষ্ঠা ") + pageRangeText() + " / " + pageCount);
        slider.setProgress(page);
        subView.setText(L("Page ","পৃষ্ঠা ") + pageRangeText() + L(" of "," / ") + pageCount
                + (spStr("note:" + bookId + ":" + page, "").isEmpty() ? "" : L("  •  note","  •  নোট")));
        updateBookmarkIcons();
        prefs.edit().putInt("page:" + bookId, page).apply();
    }

    private void updateBookmarkIcons() {
        boolean marked = Logic.parseBookmarks(spStr("bm:" + bookId, "")).contains(page);
        if (bookmarkBtn != null) { bookmarkBtn.setFilled(marked); bookmarkBtn.setAlpha(marked ? 1f : 0.75f); }
        if (bookmarkToolIcon != null) bookmarkToolIcon.setFilled(marked);
    }
    private void toggleBookmark() {
        String csv = Logic.toggleBookmark(spStr("bm:" + bookId, ""), page);
        prefs.edit().putString("bm:" + bookId, csv).apply();
        if (continuousMode || spreadActive()) updateLabels(); else render();
        Toast.makeText(this, Logic.parseBookmarks(csv).contains(page)
                ? L("Bookmarked page ","বুকমার্ক পৃষ্ঠা ") + (page + 1) : L("Bookmark removed","বুকমার্ক সরানো হয়েছে"), Toast.LENGTH_SHORT).show();
    }
    /** v1.0.2: tap bookmark -> Record or Bookmark. */
    private void bookmarkOptions() {
        String[] items = {L("🎤  Record voice note","🎤  রেকর্ড করুন"), L("🔖  Bookmark this page","🔖  বুকমার্ক করুন")};
        new AlertDialog.Builder(this).setTitle(L("Page ","পৃষ্ঠা ") + (page + 1))
                .setItems(items, (d, i) -> { if (i == 0) voiceDialog(); else bookmarkSheet(); })
                .setNegativeButton(L("Cancel","বাতিল"), null).show();
    }
    private void bookmarkSheet() {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(6));
        boolean marked = Logic.parseBookmarks(spStr("bm:" + bookId, "")).contains(page);
        box.addView(tv(L("Current page: ","বর্তমান পৃষ্ঠা: ") + (page + 1) + " / " + pageCount, 15, 0xFF111827, true));
        EditText name = new EditText(this);
        name.setHint(L("Bookmark name (optional)","বুকমার্কের নাম (ঐচ্ছিক)")); name.setTextColor(0xFF111827); name.setHintTextColor(0xFF6B7280);
        name.setText(spStr("bmname:" + bookId + ":" + page, ""));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2); nlp.topMargin = dp(12);
        box.addView(name, nlp);
        TreeSet<Integer> set = Logic.parseBookmarks(spStr("bm:" + bookId, ""));
        if (!set.isEmpty()) {
            TextView list = tv(L("Saved: ","সংরক্ষিত: ") + set.toString(), 13, 0xFF6B7280, false);
            list.setPadding(0, dp(12), 0, 0); box.addView(list);
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(L("Bookmark","বুকমার্ক")).setView(box)
                .setPositiveButton(marked ? L("Update","আপডেট") : L("Save bookmark","বুকমার্ক সংরক্ষণ"), (d, i) -> {
                    TreeSet<Integer> cur = Logic.parseBookmarks(spStr("bm:" + bookId, ""));
                    SharedPreferences.Editor e = prefs.edit();
                    if (!cur.contains(page)) e.putString("bm:" + bookId, Logic.toggleBookmark(spStr("bm:" + bookId, ""), page));
                    String nm = name.getText().toString().trim();
                    if (nm.isEmpty()) e.remove("bmname:" + bookId + ":" + page);
                    else e.putString("bmname:" + bookId + ":" + page, nm);
                    e.apply(); updateLabels();
                    Toast.makeText(this, L("Bookmarked page ","বুকমার্ক পৃষ্ঠা ") + (page + 1), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(L("Cancel","বাতিল"), null);
        if (marked) b.setNeutralButton(L("Remove","সরান"), (d, i) -> toggleBookmark());
        b.show();
    }
    private void noteDialog() {
        String key = "note:" + bookId + ":" + page;
        EditText input = new EditText(this);
        input.setHint(L("Write a note for page ","পৃষ্ঠার জন্য নোট লিখুন ") + (page + 1)); input.setTextColor(0xFF111827); input.setHintTextColor(0xFF6B7280);
        input.setText(spStr(key, ""));
        input.setMinLines(3);
        new AlertDialog.Builder(this).setTitle(L("Note • Page ","নোট • পৃষ্ঠা ") + (page + 1)).setView(input)
                .setPositiveButton(L("Save","সংরক্ষণ"), (d, i) -> {
                    String t = input.getText().toString().trim();
                    SharedPreferences.Editor e = prefs.edit();
                    if (t.isEmpty()) e.remove(key); else e.putString(key, t);
                    // a note also bookmarks the page so it is easy to find
                    TreeSet<Integer> set = Logic.parseBookmarks(spStr("bm:" + bookId, ""));
                    if (!t.isEmpty() && !set.contains(page))
                        e.putString("bm:" + bookId, Logic.toggleBookmark(spStr("bm:" + bookId, ""), page));
                    e.apply(); if (continuousMode || spreadActive()) updateLabels(); else render();
                })
                .setNegativeButton(L("Cancel","বাতিল"), null).show();
    }
    private void showBookmarks() {
        TreeSet<Integer> set = Logic.parseBookmarks(spStr("bm:" + bookId, ""));
        if (set.isEmpty()) {
            Toast.makeText(this, L("No bookmarks yet. Tap Bookmark to add this page.","এখনো বুকমার্ক নেই। Bookmark চাপুন।"), Toast.LENGTH_SHORT).show(); return;
        }
        List<Integer> list = new ArrayList<>(set);
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            int p = list.get(i);
            String note = spStr("note:" + bookId + ":" + p, "");
            boolean hl = !spStr("hl:" + bookId + ":" + p, "").isEmpty();
            items[i] = L("Page ","পৃষ্ঠা ") + (p + 1) + (hl ? L("  • highlight","  • হাইলাইট") : "")
                    + (note.isEmpty() ? "" : "  —  " + (note.length() > 40 ? note.substring(0, 40) + "…" : note));
        }
        new AlertDialog.Builder(this).setTitle(L("Bookmarks","বুকমার্ক"))
                .setItems(items, (d, i) -> goTo(list.get(i)))
                .setNegativeButton(L("Close","বন্ধ"), null).show();
    }
    private void contents() {
        // PdfRenderer exposes no outline; honest contents = bookmarks + section jumps.
        List<String> labels = new ArrayList<>();
        List<Integer> targets = new ArrayList<>();
        TreeSet<Integer> set = Logic.parseBookmarks(spStr("bm:" + bookId, ""));
        for (int p : set) { labels.add(L("Bookmark — Page ","বুকমার্ক — পৃষ্ঠা ") + (p + 1)); targets.add(p); }
        for (int p = 0; p < pageCount; p += 10) {
            labels.add(L("Page ","পৃষ্ঠা ") + (p + 1) + " – " + Math.min(pageCount, p + 10));
            targets.add(p);
        }
        new AlertDialog.Builder(this)
                .setTitle(L("Contents","সূচি"))
                .setMessage(set.isEmpty() ? "This PDF has no chapter list. Jump by section:" : null)
                .setItems(labels.toArray(new String[0]), (d, i) -> goTo(targets.get(i)))
                .setNegativeButton(L("Close","বন্ধ"), null).show();
    }
    private void thumbnails() {
        ScrollView scroll = new ScrollView(this);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setPadding(dp(10), dp(10), dp(10), dp(10));
        scroll.addView(grid);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(L("Pages","পৃষ্ঠা")).setView(scroll)
                .setNegativeButton(L("Close","বন্ধ"), null).create();
        int cellW = (getResources().getDisplayMetrics().widthPixels - dp(60)) / 3;
        List<ImageView> cells = new ArrayList<>();
        for (int p = 0; p < pageCount; p++) {
            final int target = p;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            ImageView img = new ImageView(this);
            img.setBackgroundColor(0xFFE5E7EB);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cell.addView(img, new LinearLayout.LayoutParams(cellW, (int) (cellW * 1.35f)));
            TextView n = tv(String.valueOf(p + 1), 12, p == page ? 0xFF2563EB : 0xFF111827, p == page);
            n.setGravity(Gravity.CENTER);
            cell.addView(n);
            cell.setOnClickListener(v -> { dialog.dismiss(); goTo(target); });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            cell.setLayoutParams(lp);
            grid.addView(cell);
            cells.add(img);
        }
        dialog.show();
        new Thread(() -> {
            for (int p = 0; p < pageCount && dialog.isShowing(); p++) {
                Bitmap bm = renderPage(p, 220);
                final int idx = p;
                if (bm != null) runOnUiThread(() -> {
                    if (dialog.isShowing() && idx < cells.size()) cells.get(idx).setImageBitmap(bm);
                });
            }
        }).start();
    }
    /** v1.0.2 Aa reading-settings sheet (reference): page-turn style,
     *  night, paper colour, keep awake, brightness; extra tools below. */
    private void textSettings() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(14));
        scroll.addView(box);
        int ink = 0xFF111827, sub = 0xFF6B7280;
        box.addView(tv(L("Page turn style","পাতা উল্টানোর ধরন"), 15, sub, true));
        LinearLayout turn = new LinearLayout(this); turn.setOrientation(LinearLayout.HORIZONTAL);
        Button vert = pillBtn(L("↕  Up–Down","↕  উপর-নিচে"), continuousMode);
        Button horiz = pillBtn(L("↔  Left–Right","↔  ডানে-বামে"), !continuousMode);
        vert.setOnClickListener(v -> { if (!continuousMode) setContinuousMode(true); });
        horiz.setOnClickListener(v -> { if (continuousMode) setContinuousMode(false); });
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, dp(54), 1f); tp.topMargin = dp(8); tp.rightMargin = dp(6);
        LinearLayout.LayoutParams tp2 = new LinearLayout.LayoutParams(0, dp(54), 1f); tp2.topMargin = dp(8); tp2.leftMargin = dp(6);
        turn.addView(vert, tp); turn.addView(horiz, tp2); box.addView(turn);
        box.addView(tv(L("Eye comfort","চোখের আরাম"), 15, sub, true));
        box.addView(switchRow(L("🌙  Night mode","🌙  নাইট মোড"), L("Inverted colours, easy in dark","উল্টো রং, অন্ধকারে আরামদায়ক"), night, on -> {
            night = on; prefs.edit().putBoolean("night", on).apply(); recreate(); }));
        box.addView(switchRow(L("📜  Paper colour","📜  কাগজের রং"), L("Light yellow, less eye strain","হালকা হলুদ, চোখে কম চাপ"), paperMode, on -> {
            paperMode = on; pageView.paperMode = on; prefs.edit().putBoolean("paperMode", on).apply(); pageView.invalidate(); }));
        box.addView(switchRow(L("💡  Keep screen awake","💡  স্ক্রিন জেগে থাকুক"), L("Screen will not turn off while reading","পড়ার সময় স্ক্রিন বন্ধ হবে না"), keepAwake, on -> {
            keepAwake = on; prefs.edit().putBoolean("keepAwake", on).apply();
            if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }));
        TextView bl = tv(L("Brightness","উজ্জ্বলতা"), 15, sub, true); bl.setPadding(0, dp(14), 0, 0); box.addView(bl);
        SeekBar bright = new SeekBar(this); bright.setMax(100);
        float cur = getWindow().getAttributes().screenBrightness;
        bright.setProgress(cur < 0 ? 60 : (int) (cur * 100));
        bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (!user) return;
                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = Math.max(0.05f, p / 100f); getWindow().setAttributes(lp);
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        box.addView(bright);
        Button sysB = pillBtn(L("Use phone brightness","ফোনের নিজস্ব উজ্জ্বলতা ব্যবহার করুন"), false);
        sysB.setOnClickListener(v -> {
            android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = -1f; getWindow().setAttributes(lp); });
        box.addView(sysB, new LinearLayout.LayoutParams(-1, dp(48)));
        TextView tools = tv(L("Reader tools","রিডার"), 15, sub, true); tools.setPadding(0, dp(16), 0, dp(6)); box.addView(tools);
        String[][] rows = {
            {L("🖍  Highlight","🖍  হাইলাইট"), "pen"},
            {L("📝  Note on this page","📝  এই পৃষ্ঠায় নোট"), "note"},
            {L("▦  Thumbnails","▦  ছোট ছবি"), "thumb"},
            {L("☰  Contents","☰  সূচি"), "contents"},
            {L("🔖  Saved bookmarks","🔖  সংরক্ষিত বুকমার্ক"), "bmlist"},
            {L("↗  Go to page…","↗  পৃষ্ঠায় যান…"), "goto"}};
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(L("Reading settings","পড়ার সেটিংস")).setView(scroll)
                .setNegativeButton(L("Close","বন্ধ"), null).create();
        for (String[] r : rows) {
            Button btn = pillBtn(r[0], false); btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            btn.setPadding(dp(16), 0, dp(16), 0);
            btn.setOnClickListener(v -> { dialog.dismiss();
                if (r[1].equals("pen")) togglePen();
                else if (r[1].equals("note")) noteDialog();
                else if (r[1].equals("thumb")) thumbnails();
                else if (r[1].equals("contents")) contents();
                else if (r[1].equals("bmlist")) showBookmarks();
                else jumpDialog(); });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(50)); rp.topMargin = dp(6);
            box.addView(btn, rp);
        }
        dialog.show();
    }
    private View switchRow(String title, String desc, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(4), dp(12), dp(4), dp(12));
        LinearLayout texts = new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(tv(title, 16, 0xFF111827, true));
        texts.addView(tv(desc, 13, 0xFF6B7280, false));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.Switch sw = new android.widget.Switch(this); sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, checked) -> change.accept(checked));
        row.addView(sw);
        return row;
    }
    private void jumpDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("1 – " + pageCount); input.setTextColor(0xFF111827); input.setHintTextColor(0xFF6B7280);
        new AlertDialog.Builder(this).setTitle(L("Go to page","পৃষ্ঠায় যান")).setView(input)
                .setPositiveButton(L("Go","যান"), (d, i) -> {
                    try { goTo(Integer.parseInt(input.getText().toString().trim()) - 1); }
                    catch (Exception ignored) {}
                }).setNegativeButton(L("Cancel","বাতিল"), null).show();
    }

    private void setContinuousMode(boolean on) {
        continuousMode = on;
        prefs.edit().putBoolean("continuous", on).apply();
        updateModeTool();
        loadAllStrokes();
        if (on) {
            pageView.setContinuous(true, pageCount, pageAspect, page);
            updateLabels(); renderWindow(page);
            Toast.makeText(this, L("Continuous scrolling on","টানা স্ক্রল চালু"), Toast.LENGTH_SHORT).show();
        } else {
            pageView.setContinuous(false, pageCount, pageAspect, page);
            pageView.bitmaps.clear(); render();
            Toast.makeText(this, L("Single page mode","এক পৃষ্ঠা মোড"), Toast.LENGTH_SHORT).show();
        }
    }
    // ---- v1.5 share page as image (with highlights) ----
    private void sharePage() {
        final int p = page;
        Toast.makeText(this, L("Preparing image…","ছবি তৈরি হচ্ছে…"), Toast.LENGTH_SHORT).show();
        renderExec.execute(() -> {
            try {
                Bitmap bm = renderPage(p, 1600);
                if (bm == null) throw new Exception("render");
                Bitmap out = bm.copy(Bitmap.Config.ARGB_8888, true);
                Canvas canvas = new Canvas(out);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
                RectF r = new RectF(0, 0, out.getWidth(), out.getHeight());
                for (Logic.Stroke st : Logic.decodeStrokes(spStr("hl:" + bookId + ":" + p, ""))) {
                    if (st.pts.isEmpty()) continue;
                    paint.setColor(st.color);
                    paint.setStrokeWidth(Math.max(3f, st.width * r.width()));
                    Path path = new Path();
                    path.moveTo(st.pts.get(0)[0] * r.width(), st.pts.get(0)[1] * r.height());
                    for (int i = 1; i < st.pts.size(); i++)
                        path.lineTo(st.pts.get(i)[0] * r.width(), st.pts.get(i)[1] * r.height());
                    canvas.drawPath(path, paint);
                }
                File dir = new File(getCacheDir(), "shared"); dir.mkdirs();
                String name = "page_" + (p + 1) + "_" + System.currentTimeMillis() + ".jpg";
                File f = new File(dir, name);
                try (FileOutputStream fos = new FileOutputStream(f)) {
                    out.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                }
                Uri uri = Uri.parse("content://com.textbook.pathyaboi.share/" + name);
                runOnUiThread(() -> {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("image/jpeg");
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.putExtra(Intent.EXTRA_TEXT, subject + " • "
                            + L("Page ","পৃষ্ঠা ") + (p + 1));
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try { startActivity(Intent.createChooser(send,
                            L("Share page","পৃষ্ঠা শেয়ার করুন"))); }
                    catch (Exception e) { Toast.makeText(this,
                            L("No app to share with","শেয়ার করার অ্যাপ নেই"), Toast.LENGTH_SHORT).show(); }
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        L("Could not share this page","পৃষ্ঠা শেয়ার করা যায়নি"), Toast.LENGTH_SHORT).show());
            }
        });
    }
    // ---- v1.5 voice notes, max 60 seconds ----
    private File voiceFile(int p) {
        File dir = new File(getFilesDir(), "voice"); dir.mkdirs();
        return new File(dir, Logic.voiceFileName(bookId, p));
    }
    private void voiceDialog() {
        recordPage = page;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(8));
        voiceStatus = tv(voiceStatusText(), 15, 0xFF111827, false);
        box.addView(voiceStatus);
        voiceRecBtn = pillBtn(recording ? L("⏹  Stop","⏹  থামান")
                : L("Record (max 1 min)","রেকর্ড (সর্বোচ্চ ১ মিনিট)"), true);
        voiceRecBtn.setOnClickListener(v -> { if (recording) stopRecording(); else startRecording(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.topMargin = dp(14); box.addView(voiceRecBtn, lp);
        voicePlayBtn = pillBtn(L("▶  Play","▶  শুনুন"), false);
        voicePlayBtn.setOnClickListener(v -> togglePlay());
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, dp(48));
        lp2.topMargin = dp(10); box.addView(voicePlayBtn, lp2);
        new AlertDialog.Builder(this)
                .setTitle(L("Voice note • Page ","ভয়েস নোট • পৃষ্ঠা ") + (recordPage + 1))
                .setView(box)
                .setNeutralButton(L("Delete","মুছুন"), (d, i) -> deleteVoice(recordPage))
                .setNegativeButton(L("Close","বন্ধ"), (d, i) -> stopPlayer())
                .setOnDismissListener(d -> { if (recording) stopRecording(); stopPlayer(); })
                .show();
    }
    private String voiceStatusText() {
        String meta = spStr("voice:" + bookId + ":" + recordPage, "");
        if (recording) return L("● Recording… ","● রেকর্ড হচ্ছে… ")
                + Logic.formatDuration((int) ((System.currentTimeMillis() - recordStart) / 1000))
                + " / 1:00";
        if (meta.isEmpty() || !voiceFile(recordPage).exists())
            return L("No voice note on this page yet.","এই পৃষ্ঠায় এখনো ভয়েস নোট নেই।");
        int sec = Logic.asInt(meta.split("\\|")[0], 0);
        return L("Voice note saved • ","ভয়েস নোট সংরক্ষিত • ") + Logic.formatDuration(sec);
    }
    private void refreshVoiceUi() {
        if (voiceStatus != null) voiceStatus.setText(voiceStatusText());
        if (voiceRecBtn != null) voiceRecBtn.setText(recording
                ? L("⏹  Stop","⏹  থামান") : L("Record (max 1 min)","রেকর্ড (সর্বোচ্চ ১ মিনিট)"));
    }
    private void startRecording() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        try {
            stopPlayer();
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setAudioSamplingRate(44100);
            recorder.setMaxDuration(60000);
            recorder.setOutputFile(voiceFile(recordPage).getAbsolutePath());
            recorder.setOnInfoListener((mr, what, extra) -> {
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED)
                    runOnUiThread(this::stopRecording);
            });
            recorder.prepare(); recorder.start();
            recording = true; recordStart = System.currentTimeMillis();
            refreshVoiceUi();
            uiHandler.postDelayed(voiceTicker, 500);
        } catch (Exception e) {
            recording = false; releaseRecorder();
            Toast.makeText(this, L("Microphone could not start","মাইক্রোফোন চালু হয়নি"), Toast.LENGTH_SHORT).show();
        }
    }
    private final Runnable voiceTicker = new Runnable() {
        public void run() {
            if (!recording) return;
            if (System.currentTimeMillis() - recordStart >= 60000) { stopRecording(); return; }
            refreshVoiceUi(); uiHandler.postDelayed(this, 500);
        }
    };
    private void stopRecording() {
        if (!recording) return;
        recording = false; uiHandler.removeCallbacks(voiceTicker);
        int sec = Math.max(1, (int) Math.round((System.currentTimeMillis() - recordStart) / 1000.0));
        try { if (recorder != null) recorder.stop(); } catch (Exception ignored) {}
        releaseRecorder();
        File f = voiceFile(recordPage);
        if (f.exists() && f.length() > 0) {
            prefs.edit().putString("voice:" + bookId + ":" + recordPage,
                    Math.min(60, sec) + "|" + System.currentTimeMillis()).apply();
            // voice note also bookmarks the page, like text notes
            TreeSet<Integer> set = Logic.parseBookmarks(spStr("bm:" + bookId, ""));
            if (!set.contains(recordPage))
                prefs.edit().putString("bm:" + bookId,
                        Logic.toggleBookmark(spStr("bm:" + bookId, ""), recordPage)).apply();
            Toast.makeText(this, L("Voice note saved ✓","ভয়েস নোট সংরক্ষিত ✓"), Toast.LENGTH_SHORT).show();
        } else Toast.makeText(this, L("Recording was too short","রেকর্ড খুব ছোট ছিল"), Toast.LENGTH_SHORT).show();
        refreshVoiceUi(); updateLabels();
    }
    private void releaseRecorder() {
        try { if (recorder != null) recorder.release(); } catch (Exception ignored) {}
        recorder = null;
    }
    private void togglePlay() {
        if (player != null && player.isPlaying()) { player.pause();
            voicePlayBtn.setText(L("▶  Play","▶  শুনুন")); return; }
        if (player != null) { player.start();
            voicePlayBtn.setText(L("⏸  Pause","⏸  থামান")); return; }
        File f = voiceFile(recordPage);
        if (!f.exists()) { Toast.makeText(this,
                L("No voice note yet","এখনো ভয়েস নোট নেই"), Toast.LENGTH_SHORT).show(); return; }
        try {
            player = new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.setOnCompletionListener(mp -> { stopPlayer(); refreshVoiceUi();
                if (voicePlayBtn != null) voicePlayBtn.setText(L("▶  Play","▶  শুনুন")); });
            player.prepare(); player.start();
            voicePlayBtn.setText(L("⏸  Pause","⏸  থামান"));
        } catch (Exception e) { stopPlayer(); }
    }
    private void stopPlayer() {
        try { if (player != null) { player.stop(); player.release(); } } catch (Exception ignored) {}
        player = null;
    }
    private void deleteVoice(int p) {
        stopPlayer();
        try { voiceFile(p).delete(); } catch (Exception ignored) {}
        prefs.edit().remove("voice:" + bookId + ":" + p).apply();
        Toast.makeText(this, L("Voice note deleted","ভয়েস নোট মোছা হয়েছে"), Toast.LENGTH_SHORT).show();
        updateLabels();
    }
    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_MIC && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED)
            startRecording();
        else if (code == REQ_MIC) Toast.makeText(this,
                L("Microphone permission needed for voice notes","ভয়েস নোটের জন্য মাইক্রোফোন অনুমতি দরকার"),
                Toast.LENGTH_LONG).show();
    }

    /** v1.0.4 Back (arrow or system) returns to previous page (class/
     *  downloads/bookmarks as opened from), never forces Home/exit. */
    private void goHome() { finish(); }
    /** v1.0.5: predictive back (targetSdk 36) bypasses onBackPressed on
     *  Android 13+; register callback, keep onBackPressed as fallback.
     *  Dialogs/sheets are separate windows and receive back first. */
    private void registerPredictiveBack() {
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    () -> onBackPressed());
        }
    }
    @Override public void onBackPressed() {
        if (penBar != null && penBar.getVisibility() == View.VISIBLE) { togglePen(); return; }
        if (!fullscreen) { goHome(); return; }
        long now = System.currentTimeMillis();
        int action = Logic.fullscreenBackAction(lastFullBackAt, now);
        if (action == 2) { exitFullscreen(); return; }
        lastFullBackAt = now;
        // First back: popup. Second back (dialog key, within ~2s) exits;
        // Exit button exits at once, Stay cancels the double-back window.
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(L("Exit full screen?","পূর্ণ স্ক্রিন থেকে বের হবেন?"))
                .setMessage(L("Press Back again to exit full screen.",
                        "পূর্ণ স্ক্রিন থেকে বের হতে আবার Back চাপুন।"))
                .setPositiveButton(L("Exit","বের হন"), (di, i) -> exitFullscreen())
                .setNegativeButton(L("Stay","থাকুন"), (di, i) -> { lastFullBackAt = 0; })
                .create();
        d.setOnKeyListener((di, keyCode, ev) -> {
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK
                    && ev.getAction() == android.view.KeyEvent.ACTION_UP) {
                if (Logic.fullscreenBackAction(lastFullBackAt,
                        System.currentTimeMillis()) == 2) {
                    di.dismiss(); exitFullscreen();
                } else { lastFullBackAt = 0; di.dismiss(); }
                return true;
            }
            return false;
        });
        d.setOnDismissListener(di -> { if (fullscreen) applyChrome(); });
        d.show();
    }

    @Override protected void onPause() {
        super.onPause();
        if (recording) stopRecording(); // never keep the microphone open in the background
        long sec = (System.currentTimeMillis() - sessionStart) / 1000;
        if (sec >= 3 && sec < 6 * 3600) {
            long nowMs = System.currentTimeMillis();
            long today = Logic.localEpochDay(nowMs,
                    java.util.TimeZone.getDefault().getOffset(nowMs)); // v1.5.3 local day
            String dayKey = "studyDay:" + today;
            java.util.Set<String> days = new java.util.HashSet<>(
                    spSet("studyDays"));
            days.add(String.valueOf(today));
            prefs.edit()
                    .putLong("studyTotalSec", spLong("studyTotalSec", 0) + sec)
                    .putLong(dayKey, spLong(dayKey, 0) + sec)
                    .putStringSet("studyDays", days).apply();
        }
        sessionStart = System.currentTimeMillis();
    }
    @Override protected void onResume() { super.onResume(); sessionStart = System.currentTimeMillis(); }
    @Override protected void onDestroy() {
        if (recording) { recording = false; try { recorder.stop(); } catch (Exception ignored) {} }
        releaseRecorder(); stopPlayer(); renderExec.shutdownNow();
        super.onDestroy();
        try { if (renderer != null) renderer.close(); } catch (Exception ignored) {}
        try { if (fd != null) fd.close(); } catch (Exception ignored) {}
    }
}
