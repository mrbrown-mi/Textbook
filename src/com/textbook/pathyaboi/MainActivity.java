package com.textbook.pathyaboi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.animation.ValueAnimator;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.animation.DecelerateInterpolator;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.media.ExifInterface;
import android.media.MediaPlayer;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public class MainActivity extends Activity {
    static final String YEAR = "2026";
    static final String VERSION = "1.0.6";
    private static final int[] PALETTE = {
            0xFF2563EB, 0xFF059669, 0xFF7C3AED, 0xFFEA580C, 0xFFDC2626,
            0xFF0891B2, 0xFFDB2777, 0xFF65A30D, 0xFF4F46E5, 0xFF0D9488,
            0xFFD97706, 0xFFB45309};
    private static final int INK = 0xFF111827, SUB = 0xFF6B7280, BG = 0xFFF8FAFC, BLUE = 0xFF2563EB;

    private SharedPreferences prefs;
    private List<Logic.Book> catalog;
    // v1.0.1 remote catalog: book-list fixes without an app update.
    static final String REMOTE_CATALOG_URL =
            "https://raw.githubusercontent.com/mrbrown-mi/Textbook/main/catalog.tsv";
    private int catalogVersion = Logic.BUNDLED_CATALOG_VERSION;
    private String catalogDate = Logic.BUNDLED_CATALOG_DATE;
    private LinearLayout root, content;
    private int tab = 0; // 0 Home 1 Tools 2 Bookmarks 3 Downloads 4 Profile (v1.0.4 Library removed)
    private int toolPage = 0; // 0 menu 1 calc 2 number 3 percent 4 table 5 unit
    private int homeClass = 0; // v1.0.2 class page (0 = home sections)
    private String homeCategory = ""; // v1.0.2 guide category page
    private Logic.Book homeGuideBook; // v1.0.5 CQ|MCQ|Suggestion guide page
    private boolean splashDone = false;
    private final java.util.Set<String> collapsedSections = new java.util.HashSet<>();
    private String query = "";
    private int libraryTab = 0, bookmarkTab = 0;
    private final Set<String> downloading = new HashSet<>();
    // v1.2: live download state shown in Downloads/Home/Library (not toast-only)
    static final class Dl {
        Logic.Book book; volatile long total; volatile boolean cancelled; volatile boolean aborted;
        final java.util.concurrent.atomic.AtomicLong done =
                new java.util.concurrent.atomic.AtomicLong();
        final java.util.List<HttpURLConnection> conns =
                Collections.synchronizedList(new ArrayList<>());
        volatile long lastUi; volatile boolean paused;
    }
    static final class Live { ProgressBar bar; TextView label; Button btn; }
    private final Map<String, Dl> active = new LinkedHashMap<>();
    private final Map<String, java.util.List<Live>> liveViews = new HashMap<>();
    private final Map<String, Bitmap> coverMem = new HashMap<>();
    private final ExecutorService coverExec = Executors.newSingleThreadExecutor();
    private Bitmap customPhotoBmp;
    private static final int REQ_PHOTO = 42;
    private int pendingPage = -1;
    private boolean refocusSearch;
    private final Runnable searchTask = () -> { refocusSearch = true; showContent(false); };

    private boolean firstResume = true;
    // v1.5.2 floating pill nav: sliding selected indicator + outline icons
    private View navIndicator;
    private int pendingTabDir = 0, tabAnimToken = 0; // v1.5.3 transitions
    private int pendingContentDir = 0; // v1.6 class/version transition
    private NavIconView[] navIcons;
    private TextView[] navLabels;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("pathyaboi", MODE_PRIVATE);
        migrateLegacyPrefs();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setVisibility(View.VISIBLE);
        root.setAlpha(1f);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            // Clamp: insets can never push content off-screen.
            int top = Math.max(0, Math.min(in.getSystemWindowInsetTop(), dp(80)));
            int bot = Math.max(0, Math.min(in.getSystemWindowInsetBottom(), dp(64)));
            v.setPadding(0, top, 0, bot);
            return in;
        });
        setContentView(root);
        registerPredictiveBack(); // v1.0.5 predictive/gesture back
        root.requestApplyInsets();
        try {
            catalog = loadCatalog();
            adoptDownloadedBooks();
            restorePaused();
            showSplash();
            maybeCheckRemoteCatalog(false);
            maybeCheck2027(false);
        } catch (Throwable t) { showFallback(t); }
    }
    @Override protected void onResume() {
        super.onResume();
        if (firstResume) { firstResume = false; return; } // onCreate already showed
        // Reader back button asks for the Home section.
        if (prefs != null && prefs.contains("gotoTab")) {
            tab = Math.max(0, Math.min(4, spInt("gotoTab", 0)));
            prefs.edit().remove("gotoTab").apply();
        }
        if (root != null) try { show(); } catch (Throwable t) { showFallback(t); }
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (root != null) try { show(); } catch (Throwable t) { showFallback(t); }
    }
    /** v1.0.5 back: tool -> Tools menu; class/category -> Home sections;
     *  Tools/Bookmarks/Downloads/Profile -> Home; only Home exits.
     *  Open dialogs/sheets close first (their window gets back first).
     *  Root cause of v1.0.4 exit: targetSdk 36 enables predictive back,
     *  so Android 13+ gesture/button back no longer calls onBackPressed;
     *  it must be handled via OnBackInvokedCallback (registered in
     *  onCreate). onBackPressed stays as pre-13 fallback. */
    private boolean handleBack() {
        if (tab == 1 && toolPage != 0) { toolPage = 0; showContent(false); return true; }
        if (tab == 0 && homeGuideBook != null) {
            homeGuideBook = null; showContent(false); return true; // back to class page
        }
        if (tab == 0 && (homeClass > 0 || !homeCategory.isEmpty())) {
            homeClass = 0; homeCategory = ""; showContent(true); return true;
        }
        if (tab != 0) { selectTab(0); return true; }
        return false; // Home root: caller exits
    }
    @Override public void onBackPressed() {
        if (!handleBack()) super.onBackPressed();
    }
    private void registerPredictiveBack() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    () -> { if (!handleBack()) finish(); });
        }
    }
    @Override protected void onDestroy() {
        coverExec.shutdownNow();
        stopVoicePlayer();
        super.onDestroy();
    }
    /** Never crash on launch: minimal screen, downloads/data untouched. */
    private void showFallback(Throwable t) {
        try {
            root.removeAllViews();
            LinearLayout c = col(); c.setPadding(dp(24), dp(48), dp(24), dp(24));
            c.addView(tv("📚 পাঠ্য বই • Textbook", 22, INK, true));
            TextView msg = tv("Something went wrong opening the app.\nYour downloaded books are safe.",
                    16, SUB, false);
            msg.setPadding(0, dp(12), 0, dp(20)); c.addView(msg);
            Button retry = pill("Try again", true, BLUE);
            retry.setOnClickListener(v -> { try {
                catalog = loadCatalog(); adoptDownloadedBooks(); show();
            } catch (Throwable t2) { showFallback(t2); } });
            c.addView(retry, lp(-1, dp(52)));
            Button reset = pill("Reset class", false, BLUE);
            reset.setOnClickListener(v -> {
                prefs.edit().remove("class").remove("version").apply();
                tab = 0; try { show(); } catch (Throwable t2) { showFallback(t2); }
            });
            LinearLayout.LayoutParams rp = lp(-1, dp(52)); rp.topMargin = dp(12);
            c.addView(reset, rp);
            c.setVisibility(View.VISIBLE);
            root.addView(c, new LinearLayout.LayoutParams(-1, 0, 1f));
        } catch (Throwable ignored) {}
    }
    // Type-tolerant prefs: old/corrupt values can never crash launch.
    private Object spRaw(String k) { try { return prefs.getAll().get(k); } catch (Throwable t) { return null; } }
    private int spInt(String k, int def) { return Logic.asInt(spRaw(k), def); }
    private long spLong(String k, long def) { return Logic.asLong(spRaw(k), def); }
    private boolean spBool(String k, boolean def) { return Logic.asBool(spRaw(k), def); }
    private String spStr(String k, String def) { String v = Logic.asString(spRaw(k), def); return v == null ? def : v; }
    private Set<String> spSet(String k) { return Logic.asStringSet(spRaw(k)); }

    private String readAsset(String name) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                getAssets().open(name), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder(); String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        } catch (Exception e) { return ""; }
    }
    private Bitmap assetBitmap(String name) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getAssets().open(name)) { BitmapFactory.decodeStream(in, null, bounds); }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            while (bounds.outWidth / (o.inSampleSize * 2) >= 620
                    && bounds.outHeight / (o.inSampleSize * 2) >= 280) o.inSampleSize *= 2;
            try (InputStream in = getAssets().open(name)) { return BitmapFactory.decodeStream(in, null, o); }
        } catch (Throwable t) { return null; }
    }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    /** If an older build stored prefs under another file name, adopt them once. */
    private void migrateLegacyPrefs() {
        try {
            if (prefs.contains("class")) return;
            for (String name : new String[]{"textbook", "pathyaboi_prefs", "prefs", "main"}) {
                Map<String, ?> old = getSharedPreferences(name, MODE_PRIVATE).getAll();
                if (old == null || old.isEmpty() || !old.containsKey("class")) continue;
                SharedPreferences.Editor e = prefs.edit();
                for (Map.Entry<String, ?> en : old.entrySet()) {
                    Object v = en.getValue();
                    if (v instanceof Integer) e.putInt(en.getKey(), (Integer) v);
                    else if (v instanceof Long) e.putLong(en.getKey(), (Long) v);
                    else if (v instanceof Boolean) e.putBoolean(en.getKey(), (Boolean) v);
                    else if (v instanceof Float) e.putFloat(en.getKey(), (Float) v);
                    else if (v instanceof String) e.putString(en.getKey(), (String) v);
                }
                e.apply();
                return;
            }
        } catch (Throwable ignored) {}
    }
    private int cls() { int c = spInt("class", 0); return (c >= 1 && c <= 12) ? c : 0; }
    private String ver() { return "bn"; } // v1.0.2 English Version removed
    private boolean girl() { return "girl".equals(spStr("avatar", "boy")); }
    /** App display language, separate from book version. Default English. */
    private boolean bnLang() { return "bn".equals(spStr("appLang", "en")); }
    private String L(String en, String bn) { return bnLang() ? bn : en; }
    private String classText(int cl) { return bnLang() ? Logic.classLabel(cl, true) : "Class " + cl; }

    // ---------- small UI helpers ----------
    private TextView tv(String t, float size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(size); v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius));
        return g;
    }
    private GradientDrawable cardBg() {
        GradientDrawable g = rounded(Color.WHITE, 18);
        g.setStroke(dp(1), 0xFFE5E7EB);
        return g;
    }
    private LinearLayout col() { LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL); return l; }
    private LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, int l, int t, int r, int b) {
        p.setMargins(dp(l), dp(t), dp(r), dp(b)); return p;
    }
    private ScrollView scroll(View c) {
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.setVisibility(View.VISIBLE);
        // Explicit child size: full width, wrap height (never 0-height).
        s.addView(c, new FrameLayout.LayoutParams(-1, -2));
        return s;
    }
    private Button pill(String t, boolean primary, int color) {
        Button b = new Button(this);
        b.setText(t); b.setTextSize(14.5f); b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(primary ? Color.WHITE : INK);
        GradientDrawable bg = rounded(primary ? color : 0xFFEEF2F7, 12); if (!primary) bg.setStroke(dp(1), 0xFFD7DEE8); b.setBackground(bg);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        return b;
    }
    private File profilePhotoFile() { return new File(getFilesDir(), "profile_photo.jpg"); }
    private Bitmap avatarBitmap() {
        File f = profilePhotoFile();
        if (f.exists() && f.length() > 0) {
            if (customPhotoBmp == null) {
                try { customPhotoBmp = BitmapFactory.decodeFile(f.getAbsolutePath()); }
                catch (Throwable ignored) {}
            }
            if (customPhotoBmp != null) return customPhotoBmp;
        }
        return assetBitmap(girl() ? "avatar_girl.jpg" : "avatar_boy.jpg");
    }
    private ImageView avatarView(int sizeDp) {
        ImageView img = new ImageView(this);
        Bitmap bm = avatarBitmap();
        if (bm != null) img.setImageBitmap(bm);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setClipToOutline(true);
        img.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
        img.setLayoutParams(lp(dp(sizeDp), dp(sizeDp)));
        return img;
    }
    private EditText searchBox(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setText(query); e.setTextSize(15); e.setTextColor(INK); e.setHintTextColor(SUB);
        e.setSingleLine(true);
        GradientDrawable g = rounded(Color.WHITE, 14);
        g.setStroke(dp(1), 0xFFE5E7EB);
        e.setBackground(g);
        e.setPadding(dp(16), dp(12), dp(16), dp(12));
        e.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_menu_search, 0, 0, 0);
        e.setCompoundDrawablePadding(dp(8));
        if (refocusSearch) {
            refocusSearch = false;
            e.post(() -> { e.requestFocus(); e.setSelection(e.getText().length()); });
        }
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                String q = s.toString();
                if (!q.equals(query)) {
                    query = q;
                    e.removeCallbacks(searchTask);
                    e.postDelayed(searchTask, 350);
                }
            }
        });
        return e;
    }

    // ---------- shell ----------
    private void show() {
        if (catalog == null) catalog = new ArrayList<>();
        if (tab < 0 || tab > 4) tab = 0;
        int step = Logic.flowStep(cls(), ver());
        // v1.6 onboarding: fresh installs only. Anyone with a class from
        // an earlier version is an existing user — mark setup done, skip.
        if (cls() >= 1 && !spBool("setupDone", false))
            prefs.edit().putBoolean("setupDone", true).apply();
        boolean onboarding = Logic.needsOnboarding(spBool("setupDone", false), cls());
        root.removeAllViews();
        root.setVisibility(View.VISIBLE);
        root.setAlpha(1f);
        // v1.1.2 ROOT-CAUSE FIX: picker scroll views were added with
        // height 0 and NO weight in a vertical LinearLayout,
        // so the whole first-run screen measured 0px tall: pure white
        // blank, no fallback. Every root child now gets weight 1 (content)
        // or an explicit fixed height (bottom nav). Never height 0 alone.
        if (onboarding) {
            root.addView(scroll(spBool("langChosen", false)
                    ? profileSetup() : languageOnboarding()),
                    new LinearLayout.LayoutParams(-1, 0, 1f));
        } else if (step == 0) {
            root.addView(scroll(classPicker()), new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            content = col();
            root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
            root.addView(bottomNav(), new LinearLayout.LayoutParams(-1, dp(88)));
            showContent(true);
        }
        // Watchdog: if layout ever yields an invisible root child, rebuild
        // with the guaranteed-visible fallback instead of a white screen.
        root.post(() -> {
            try {
                if (root.getChildCount() == 0) { showFallback(null); return; }
                View first = root.getChildAt(0);
                if (root.getHeight() > 0 && first.getHeight() <= 0
                        && first.getVisibility() == View.VISIBLE) {
                    first.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
                    root.requestLayout();
                }
            } catch (Throwable ignored) {}
        });
    }
    private void showContent(boolean resetQuery) {
        if (content == null) { show(); return; }
        if (resetQuery) query = "";
        // preserve search focus text by rebuilding only body below search is complex;
        // rebuild whole tab but restore query text (cursor at end)
        liveViews.clear();
        content.removeAllViews();
        View body;
        switch (tab) {
            case 1: body = tools(); break;
            case 2: body = bookmarks(); break;
            case 3: body = downloads(); break;
            case 4: body = profile(); break;
            default: body = homeGuideBook != null ? guidePage(homeGuideBook)
                    : !homeCategory.isEmpty() ? categoryPage() : homeClass > 0 ? classPage(homeClass) : home(); break;
        }
        ScrollView sc = scroll(body);
        content.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));
        if (pendingTabDir != 0 || pendingContentDir != 0) {
            int dir = pendingTabDir != 0 ? pendingTabDir : pendingContentDir;
            pendingTabDir = 0; pendingContentDir = 0;
            sc.setAlpha(0f); sc.setTranslationX(dir * dp(28));
            sc.animate().alpha(1f).translationX(0f).setDuration(260)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }
    /** v1.5.2: floating white pill bar (Mohammad reference) — outline
     *  icons, grey unselected, selected blue inside a light-blue pill that
     *  slides between tabs. Labels short + one-line shrink EN/BN. */
    private View bottomNav() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(14), dp(8), dp(14), dp(14));
        FrameLayout bar = new FrameLayout(this);
        // v1.5.3: NO elevation (cast a clipped grey rectangle behind the
        // pill). Soft rounded shadow is drawn as a layer of the pill itself.
        GradientDrawable shadow = rounded(0x1F111827, 34);
        GradientDrawable pillBg = rounded(Color.WHITE, 34);
        LayerDrawable layers = new LayerDrawable(
                new android.graphics.drawable.Drawable[]{shadow, pillBg});
        layers.setLayerInset(0, dp(2), dp(4), dp(2), 0);
        layers.setLayerInset(1, 0, 0, 0, dp(4));
        bar.setBackground(layers);
        // sliding selected pill behind the items
        navIndicator = new View(this);
        navIndicator.setBackground(rounded(0xFFDBEAFE, 28));
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(56), dp(56));
        ip.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
        ip.leftMargin = dp(6);
        bar.addView(navIndicator, ip);
        LinearLayout nav = row();
        nav.setPadding(dp(6), dp(4), dp(6), dp(4));
        String[] labels = {L("Home","হোম"), L("Tools","টুলস"),
                L("Bookmarks","বুকমার্ক"), L("Downloads","ডাউনলোড"), L("Profile","প্রোফাইল")};
        navIcons = new NavIconView[5];
        navLabels = new TextView[5];
        for (int i = 0; i < 5; i++) {
            final int t = i;
            LinearLayout item = col();
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(1), dp(3), dp(1), dp(3));
            NavIconView ic = new NavIconView(i, tab == i ? BLUE : 0xFF6B7280, tab == i);
            navIcons[i] = ic;
            TextView lb = tv(labels[i], 11, tab == i ? BLUE : 0xFF6B7280, tab == i);
            lb.setGravity(Gravity.CENTER);
            lb.setSingleLine(true);
            lb.setEllipsize(TextUtils.TruncateAt.END);
            autoShrink(lb, 8, 11);
            navLabels[i] = lb;
            item.addView(ic, lp(dp(26), dp(26)));
            item.addView(lb, lp(-1, -2));
            item.setContentDescription(labels[i]);
            item.setOnClickListener(v -> selectTab(t));
            nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        bar.addView(nav, new FrameLayout.LayoutParams(-1, -1));
        wrap.addView(bar, new FrameLayout.LayoutParams(-1, dp(68)));
        bar.post(() -> positionNavIndicator(tab, false));
        return wrap;
    }
    private void positionNavIndicator(int t, boolean animate) {
        if (navIndicator == null || navIndicator.getParent() == null) return;
        View bar = (View) navIndicator.getParent();
        int w = bar.getWidth();
        if (w <= 0) { bar.post(() -> positionNavIndicator(t, animate)); return; }
        int cell = (w - dp(12)) / 5;
        int pillW = Math.max(dp(48), cell - dp(4));
        FrameLayout.LayoutParams ip = (FrameLayout.LayoutParams) navIndicator.getLayoutParams();
        if (ip.width != pillW) { ip.width = pillW; navIndicator.setLayoutParams(ip); }
        float target = dp(6) + t * cell + (cell - pillW) / 2f - ip.leftMargin;
        navIndicator.animate().cancel();
        if (!animate) { navIndicator.setTranslationX(target); return; }
        // v1.5.3: hardware view animator so the slide is actually seen
        navIndicator.animate().translationX(target).setDuration(320)
                .setInterpolator(new DecelerateInterpolator()).start();
    }
    private void selectTab(int t) {
        if (t == tab) { if (t == 1) toolPage = 0; showContent(true); return; }
        pendingTabDir = t > tab ? 1 : -1;
        tab = t;
        positionNavIndicator(t, true);
        if (navIcons != null) for (int i = 0; i < 5; i++) {
            navIcons[i].setState(i == t ? BLUE : 0xFF6B7280, i == t);
            navLabels[i].setTextColor(i == t ? BLUE : 0xFF6B7280);
            navLabels[i].setTypeface(i == t ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            navIcons[i].setScaleX(i == t ? 0.85f : 1f);
            navIcons[i].setScaleY(i == t ? 0.85f : 1f);
            navIcons[i].animate().scaleX(1f).scaleY(1f).setDuration(320).start();
        }
        // v1.5.3: heavy tab rebuild used to block the UI thread and eat the
        // pill slide. Start the slide first, rebuild a beat later.
        final int token = ++tabAnimToken;
        if (content != null) content.postDelayed(() -> {
            if (token == tabAnimToken) showContent(true);
        }, 70);
        else showContent(true);
    }
    /** Clean outline nav icons drawn to match the reference (no emoji). */
    private final class NavIconView extends View {
        private final int kind; private int color; private boolean filled;
        NavIconView(int kind, int color, boolean filled) {
            super(MainActivity.this); this.kind = kind; this.color = color; this.filled = filled;
        }
        void setState(int c, boolean f) { color = c; filled = f; invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), u = Math.min(w, h) / 24f;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color); p.setStyle(filled && kind == 4 ? Paint.Style.FILL : Paint.Style.STROKE);
            p.setStrokeWidth(1.9f * u); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            Path path = new Path();
            switch (kind) {
                case 0: // home
                    path.moveTo(4*u,11*u); path.lineTo(12*u,4*u); path.lineTo(20*u,11*u);
                    path.moveTo(6*u,9.5f*u); path.lineTo(6*u,20*u); path.lineTo(18*u,20*u); path.lineTo(18*u,9.5f*u);
                    path.moveTo(10*u,20*u); path.lineTo(10*u,14.5f*u); path.lineTo(14*u,14.5f*u); path.lineTo(14*u,20*u);
                    break;
                case 1: // tools: calculator
                    path.moveTo(6*u,3.5f*u); path.lineTo(18*u,3.5f*u); path.lineTo(18*u,20.5f*u);
                    path.lineTo(6*u,20.5f*u); path.close();
                    path.moveTo(8.5f*u,7*u); path.lineTo(15.5f*u,7*u);
                    cv.drawCircle(9*u,11*u,0.9f*u,p); cv.drawCircle(12*u,11*u,0.9f*u,p); cv.drawCircle(15*u,11*u,0.9f*u,p);
                    cv.drawCircle(9*u,14.5f*u,0.9f*u,p); cv.drawCircle(12*u,14.5f*u,0.9f*u,p); cv.drawCircle(15*u,14.5f*u,0.9f*u,p);
                    cv.drawCircle(9*u,18*u,0.9f*u,p); cv.drawCircle(12*u,18*u,0.9f*u,p); cv.drawCircle(15*u,18*u,0.9f*u,p);
                    break;
                case 2: // bookmark
                    path.moveTo(7*u,4*u); path.lineTo(17*u,4*u); path.lineTo(17*u,20*u);
                    path.lineTo(12*u,16*u); path.lineTo(7*u,20*u); path.close();
                    break;
                case 3: // download
                    path.moveTo(12*u,4*u); path.lineTo(12*u,15*u);
                    path.moveTo(7*u,10.5f*u); path.lineTo(12*u,15.5f*u); path.lineTo(17*u,10.5f*u);
                    path.moveTo(4.5f*u,18.5f*u); path.lineTo(4.5f*u,20*u); path.lineTo(19.5f*u,20*u); path.lineTo(19.5f*u,18.5f*u);
                    break;
                default: // profile
                    cv.drawCircle(12*u, 8*u, 3.6f*u, p);
                    if (filled) {
                        path.moveTo(5*u,20.5f*u); path.cubicTo(6*u,15.5f*u,9*u,13.8f*u,12*u,13.8f*u);
                        path.cubicTo(15*u,13.8f*u,18*u,15.5f*u,19*u,20.5f*u); path.close();
                    } else {
                        path.moveTo(5*u,20.5f*u); path.cubicTo(6*u,15.5f*u,9*u,13.8f*u,12*u,13.8f*u);
                        path.cubicTo(15*u,13.8f*u,18*u,15.5f*u,19*u,20.5f*u);
                    }
                    break;
            }
            cv.drawPath(path, p);
        }
    }

    // ---------- first-run pickers ----------
    private View pickerHeader(String title, String sub) {
        LinearLayout h = col();
        h.setPadding(dp(22), dp(34), dp(22), dp(10));
        h.addView(tv("📚  পাঠ্য বই • Textbook", 16, 0xFF059669, true));
        TextView t = tv(title, 30, INK, true); t.setPadding(0, dp(8), 0, dp(2));
        h.addView(t); h.addView(tv(sub, 15, SUB, false));
        return h;
    }
    /** v1.6 first install: language cards first (Mohammad's exact words). */
    private View languageOnboarding() {
        LinearLayout c = col();
        c.setPadding(dp(22), dp(40), dp(22), dp(24));
        ImageView logo = new ImageView(this);
        Bitmap bm = assetBitmap("app_icon.jpg");
        if (bm != null) logo.setImageBitmap(bm);
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logo.setClipToOutline(true);
        logo.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(18));
            }
        });
        LinearLayout logoRow = row(); logoRow.setGravity(Gravity.CENTER);
        logoRow.addView(logo, lp(dp(84), dp(84)));
        c.addView(logoRow);
        TextView title = tv("পাঠ্য বই • Textbook", 26, INK, true);
        title.setGravity(Gravity.CENTER); title.setPadding(0, dp(16), 0, dp(4));
        c.addView(title);
        TextView sub = tv("NCTB Class 1–12 • No ads\nশ্রেণি ১–১২ • বিজ্ঞাপন নেই", 14, SUB, false);
        sub.setGravity(Gravity.CENTER); sub.setPadding(0, 0, 0, dp(26));
        c.addView(sub);
        c.addView(bigChoice("Continue in English", "App language: English", BLUE,
                v -> { prefs.edit().putString("appLang", "en")
                        .putBoolean("langChosen", true).apply(); show(); }));
        c.addView(bigChoice("চলো বাংলায় শুরু করি", "অ্যাপের ভাষা: বাংলা", 0xFF059669,
                v -> { prefs.edit().putString("appLang", "bn")
                        .putBoolean("langChosen", true).apply(); show(); }));
        return c;
    }
    /** v1.6 first install step 2: profile setup, then Home. */
    private View profileSetup() {
        LinearLayout c = col();
        c.setPadding(dp(22), dp(30), dp(22), dp(24));
        c.addView(tv(L("Your profile", "তোমার প্রোফাইল"), 28, INK, true));
        TextView sub = tv(L("Name, gender, age and class — change anytime in Profile.",
                "নাম, লিঙ্গ, বয়স ও শ্রেণি — প্রোফাইল থেকে যেকোনো সময় বদলানো যাবে।"), 14, SUB, false);
        sub.setPadding(0, dp(6), 0, dp(14));
        c.addView(sub);
        final ProfileForm form = buildProfileForm(false);
        c.addView(form.view);
        Button save = pill(L("Start studying  📖", "পড়া শুরু করি  📖"), true, BLUE);
        save.setTextSize(16);
        LinearLayout.LayoutParams sp = lp(-1, dp(54)); sp.topMargin = dp(18);
        save.setOnClickListener(v -> {
            int age = form.ageOrError();
            if (age < 0) return;
            SharedPreferences.Editor e = prefs.edit()
                    .putString("name", form.nameIn.getText().toString().trim())
                    .putString("avatar", form.gender[0])
                    .putInt("class", form.pickedClass[0])
                    .putString("version", form.version[0])
                    .putBoolean("setupDone", true);
            if (age > 0) e.putInt("age", age); else e.remove("age");
            e.apply();
            tab = 0; show();
        });
        c.addView(save, sp);
        return c;
    }
    private View classPicker() {
        LinearLayout c = col();
        c.addView(pickerHeader(L("Which class?","কোন শ্রেণি?"), "তোমার শ্রেণি বেছে নাও • Class 1–12 • No ads"));
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setPadding(dp(16), dp(14), dp(16), dp(20));
        for (int i = 1; i <= 12; i++) {
            final int cl = i;
            Button btn = new Button(this);
            btn.setText(classText(i)); btn.setTextSize(17);
            btn.setTextColor(Color.WHITE); btn.setTypeface(Typeface.DEFAULT_BOLD);
            btn.setBackground(rounded(PALETTE[(i - 1) % PALETTE.length], 18));
            btn.setOnClickListener(v -> { prefs.edit().putInt("class", cl).putString("version", "bn").apply(); show(); });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 0; lp.height = dp(76);
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            btn.setLayoutParams(lp);
            grid.addView(btn);
        }
        c.addView(grid);
        return c;
    }
    private View bigChoice(String title, String sub, int color, View.OnClickListener click) {
        LinearLayout card = col();
        card.setPadding(dp(22), dp(24), dp(22), dp(24));
        card.setBackground(rounded(color, 22));
        card.addView(tv(title, 24, Color.WHITE, true));
        card.addView(tv(sub, 15, 0xFFE0F2FE, false));
        card.setOnClickListener(click);
        card.setLayoutParams(margins(lp(-1, -2), 20, 10, 20, 6));
        return card;
    }

    // ---------- shared pieces ----------
    private View classChips() {
        LinearLayout wrap = col();
        for (int r = 0; r < 2; r++) {
            LinearLayout line = row();
            for (int i = 1; i <= 6; i++) {
                final int cl = r * 6 + i;
                boolean sel = cl == cls();
                TextView chip = tv(classText(cl), 13f, sel ? Color.WHITE : INK, sel);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                autoShrink(chip, 10, 13);
                chip.setPadding(dp(2), 0, dp(2), 0);
                GradientDrawable g = rounded(sel ? BLUE : Color.WHITE, 20);
                if (!sel) g.setStroke(dp(1), 0xFFD1D5DB);
                chip.setBackground(g);
                chip.setOnClickListener(v -> {
                    if (cl == cls()) return;
                    // v1.6: chip pop + book list fade/slide by direction
                    pendingContentDir = cl > cls() ? 1 : -1;
                    v.animate().scaleX(1.12f).scaleY(1.12f).setDuration(90)
                            .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f)
                                    .setDuration(90).start()).start();
                    prefs.edit().putInt("class", cl).apply();
                    if (content != null) content.postDelayed(() -> showContent(false), 70);
                    else show();
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(40), 1f);
                p.setMargins(dp(3), dp(3), dp(3), dp(3));
                line.addView(chip, p);
            }
            wrap.addView(line);
        }
        wrap.setPadding(dp(14), dp(4), dp(14), dp(4));
        return wrap;
    }
    private int colorFor(Logic.Book b) {
        return PALETTE[Math.abs(b.subject.hashCode()) % PALETTE.length];
    }
    /** Single-line text that shrinks instead of wrapping (Bangla conjuncts stay whole). */
    private void autoShrink(TextView v, int minSp, int maxSp) {
        try {
            v.setAutoSizeTextTypeUniformWithConfiguration(minSp, maxSp, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
        } catch (Throwable ignored) {}
    }
    private TextView oneLineTitle(String t, float size, int color) {
        TextView v = tv(t, size, color, true);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        autoShrink(v, 10, (int) size);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, -2)); // v1.5.3 shrink needs bounded width
        return v;
    }
    private File coverFile(Logic.Book b) {
        File dir = new File(getFilesDir(), "covers");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, Logic.coverName(b));
    }
    /** Real book cover (PDF first page) once downloaded; colourful placeholder before. */
    private View cover(Logic.Book b, int wDp, int hDp) {
        int color = colorFor(b);
        FrameLayout frame = new FrameLayout(this);
        frame.setClipToOutline(true);
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(12));
            }
        });
        LinearLayout cov = col();
        cov.setGravity(Gravity.CENTER);
        cov.setBackground(rounded(color, 12));
        cov.setPadding(dp(5), dp(8), dp(5), dp(8));
        TextView icon = tv(Logic.subjectIcon(b.subject), wDp > 70 ? 30 : 24, Color.WHITE, false);
        icon.setGravity(Gravity.CENTER);
        TextView nm = tv(b.subject, 10.5f, Color.WHITE, true);
        nm.setGravity(Gravity.CENTER);
        nm.setSingleLine(true); nm.setEllipsize(TextUtils.TruncateAt.END);
        autoShrink(nm, 8, 11);
        TextView cl = tv("Class " + b.cls, 9.5f, 0xE6FFFFFF, false);
        cl.setGravity(Gravity.CENTER); cl.setSingleLine(true);
        cov.addView(icon); cov.addView(nm); cov.addView(cl);
        frame.addView(cov, new FrameLayout.LayoutParams(-1, -1));
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setVisibility(View.GONE);
        img.setTag(b.id());
        frame.addView(img, new FrameLayout.LayoutParams(-1, -1));
        frame.setLayoutParams(lp(dp(wDp), dp(hDp)));
        loadCover(b, img); // bundled real cover before download, rendered after
        return frame;
    }
    private void loadCover(Logic.Book b, ImageView img) {
        Bitmap mem = coverMem.get(b.id());
        if (mem != null) { img.setImageBitmap(mem); img.setVisibility(View.VISIBLE); return; }
        coverExec.execute(() -> {
            Bitmap bmp = null;
            try {
                File cf = coverFile(b);
                if (cf.exists() && cf.length() > 0)
                    bmp = BitmapFactory.decodeFile(cf.getAbsolutePath());
                if (bmp == null && !have(b)) {
                    // Pre-download: bundled real first-page cover from assets.
                    try (InputStream in = getAssets().open(Logic.coverAsset(b))) {
                        bmp = BitmapFactory.decodeStream(in);
                    } catch (Throwable ignored) {}
                }
                if (bmp == null && have(b)) {
                    bmp = renderCover(b);
                    if (bmp != null) {
                        try (FileOutputStream out = new FileOutputStream(cf)) {
                            bmp.compress(Bitmap.CompressFormat.JPEG, 82, out);
                        } catch (Exception ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
            if (bmp == null) return;
            final Bitmap fb = bmp;
            runOnUiThread(() -> {
                coverMem.put(b.id(), fb);
                if (b.id().equals(img.getTag())) {
                    img.setImageBitmap(fb); img.setVisibility(View.VISIBLE);
                }
            });
        });
    }
    /** Render PDF page 1 off the main thread (single-thread executor). */
    private Bitmap renderCover(Logic.Book b) {
        ParcelFileDescriptor fd = null; PdfRenderer r = null;
        try {
            fd = ParcelFileDescriptor.open(bookFile(b), ParcelFileDescriptor.MODE_READ_ONLY);
            r = new PdfRenderer(fd);
            if (r.getPageCount() < 1) return null;
            PdfRenderer.Page page = r.openPage(0);
            int w = 260;
            int h = Math.max(200, Math.min(380, w * page.getHeight() / Math.max(1, page.getWidth())));
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            bmp.eraseColor(Color.WHITE);
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            page.close();
            return bmp;
        } catch (Throwable t) { return null; }
        finally {
            try { if (r != null) r.close(); } catch (Exception ignored) {}
            try { if (fd != null) fd.close(); } catch (Exception ignored) {}
        }
    }
    private File bookFile(Logic.Book book) {
        File dir = new File(getFilesDir(), "books");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, book.fileName());
    }
    private boolean have(Logic.Book b) {
        File f = bookFile(b); return f.exists() && f.length() > 10240;
    }
    /** v1.4: adopt downloads orphaned by the old URL-hash filename.
     *  1) legacy name for current URL -> stable name. 2) orphan PDFs from
     *  pre-2027 URLs: match to books the user had opened (opened: pref)
     *  within same class+version when the pairing is unambiguous.
     *  Never deletes anything. */
    private void adoptDownloadedBooks() {
        try {
            File dir = new File(getFilesDir(), "books");
            if (!dir.exists()) return;
            // v1.0.5: combined নবম-দশম — copy class-10 downloads/prefs to
            // class-9 twins (copy, never move/delete, so nothing is lost)
            for (Logic.Book b : catalog) if (Logic.isClass10Twin(b)) {
                for (Logic.Book t : catalog)
                    if (t.cls == 9 && t.group.equals(b.group) && t.subject.equals(b.subject)) {
                        File src = bookFile(b), dst = bookFile(t);
                        if (src.exists() && src.length() > 10240 && !dst.exists()) {
                            try (java.io.FileInputStream in = new java.io.FileInputStream(src);
                                 java.io.FileOutputStream out = new java.io.FileOutputStream(dst)) {
                                byte[] buf = new byte[65536]; int n;
                                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                            } catch (Exception ignored) {}
                        }
                        android.content.SharedPreferences.Editor ed = prefs.edit();
                        for (String pre : new String[]{"page:", "bm:", "opened:", "total:", "dlTotal:"})
                            if (!prefs.contains(pre + t.id()) && prefs.contains(pre + b.id())) {
                                Object v = prefs.getAll().get(pre + b.id());
                                if (v instanceof Long) ed.putLong(pre + t.id(), (Long) v);
                                else if (v instanceof Integer) ed.putInt(pre + t.id(), (Integer) v);
                                else if (v instanceof String) ed.putString(pre + t.id(), (String) v);
                            }
                        ed.apply();
                        break;
                    }
            }
            java.util.Set<String> known = new HashSet<>();
            for (Logic.Book b : catalog) {
                known.add(b.fileName());
                File stable = new File(dir, b.fileName());
                File legacy = new File(dir, b.legacyFileName());
                if (!stable.exists() && legacy.exists() && legacy.length() > 10240
                        && !legacy.getName().equals(stable.getName()))
                    legacy.renameTo(stable);
                File lc = new File(new File(getFilesDir(), "covers"),
                        b.legacyFileName().replace(".pdf", "_cover.jpg"));
                File sc = coverFile(b);
                if (!sc.exists() && lc.exists()) lc.renameTo(sc);
            }
            File[] files = dir.listFiles();
            if (files == null) return;
            java.util.List<File> orphans = new ArrayList<>();
            for (File f : files)
                if (f.getName().startsWith("book_") && f.getName().endsWith(".pdf")
                        && !known.contains(f.getName()) && f.length() > 10240) orphans.add(f);
            if (orphans.isEmpty()) return;
            // candidate books: opened before, file missing
            java.util.Map<String, java.util.List<Logic.Book>> want = new HashMap<>();
            for (Logic.Book b : catalog)
                if (!have(b) && spLong("opened:" + b.id(), 0) > 0) {
                    String k = "book_" + b.cls + b.version + "_";
                    java.util.List<Logic.Book> l = want.get(k);
                    if (l == null) { l = new ArrayList<>(); want.put(k, l); }
                    l.add(b);
                }
            java.util.Map<String, java.util.List<File>> haveOrphans = new HashMap<>();
            for (File f : orphans) {
                String k = f.getName().substring(0, f.getName().lastIndexOf('_') + 1);
                java.util.List<File> l = haveOrphans.get(k);
                if (l == null) { l = new ArrayList<>(); haveOrphans.put(k, l); }
                l.add(f);
            }
            for (Map.Entry<String, java.util.List<Logic.Book>> e : want.entrySet()) {
                java.util.List<File> l = haveOrphans.get(e.getKey());
                if (l != null && l.size() == 1 && e.getValue().size() == 1)
                    l.get(0).renameTo(bookFile(e.getValue().get(0)));
            }
        } catch (Throwable ignored) {}
    }
    /** Paused downloads survive restart: rebuild from cached chunk parts. */
    private void restorePaused() {
        try {
            for (String id : spSet("pausedDl")) {
                for (Logic.Book b : catalog) {
                    if (!b.id().equals(id) || have(b) || active.containsKey(id)) continue;
                    Dl dl = new Dl(); dl.book = b; dl.paused = true;
                    dl.total = spLong("dlTotal:" + id, 0);
                    dl.done.set(cachedBytes(b));
                    active.put(id, dl);
                }
            }
        } catch (Throwable ignored) {}
    }
    private long cachedBytes(Logic.Book b) {
        File dir = new File(getFilesDir(), "books");
        long sum = 0;
        File[] files = dir.listFiles();
        if (files != null) for (File f : files)
            if (f.getName().startsWith(b.fileName() + ".part")) sum += f.length();
        return sum;
    }
    private void setPausedPref(String id, boolean paused) {
        java.util.Set<String> set = new HashSet<>(spSet("pausedDl"));
        if (paused) set.add(id); else set.remove(id);
        prefs.edit().putStringSet("pausedDl", set).apply();
    }
    private int totalPages(Logic.Book b) {
        // Cached only: ReaderActivity stores the count when a book is opened.
        // Opening PdfRenderer here put native PDF parsing on the launch path.
        return spInt("total:" + b.id(), 0);
    }
    private int progress(Logic.Book b) {
        return Logic.progressPercent(spInt("page:" + b.id(), 0), totalPages(b));
    }
    private String sizeText(long bytes) {
        return String.format(Locale.US, "%.1f MB", bytes / 2097152.0);
    }
    private ProgressBar progressBar(int pct, int color) {
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100); bar.setProgress(Math.max(0, pct));
        bar.getProgressDrawable().setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN);
        return bar;
    }

    // ---------- Home (v1.0.2 section tiles) ----------
    /** Welcome page only on opening, 2 seconds, then Home. */
    private void showSplash() {
        if (splashDone || cls() < 1) { show(); return; }
        splashDone = true;
        root.removeAllViews();
        LinearLayout c = col(); c.setGravity(Gravity.CENTER);
        c.setPadding(dp(24), dp(24), dp(24), dp(24));
        c.setBackground(rounded(0xFFF7F3EC, 0));
        String name = spStr("name", "").trim();
        TextView welcome = tv(name.isEmpty() ? L("Welcome!","স্বাগতম!")
                : L("Welcome back, ","আবার স্বাগতম, ") + name + "!", 28, INK, true);
        welcome.setGravity(Gravity.CENTER); c.addView(welcome);
        TextView ready = tv(L("Ready to learn?","শিখতে প্রস্তুত?") + "  " + classText(cls()), 16, 0xFF374151, false);
        ready.setGravity(Gravity.CENTER); ready.setPadding(0, dp(8), 0, dp(16)); c.addView(ready);
        ImageView art = new ImageView(this);
        Bitmap bm = assetBitmap(girl() ? "banner_girl.jpg" : "banner_boy.jpg");
        if (bm != null) art.setImageBitmap(bm);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        c.addView(art, lp(-1, dp(320)));
        Button study = pill(L("Let's study!  📖","পড়া শুরু করি!  📖"), true, BLUE);
        study.setOnClickListener(v -> show());
        LinearLayout.LayoutParams sp = lp(-1, dp(52)); sp.topMargin = dp(18);
        c.addView(study, sp);
        root.addView(c, new LinearLayout.LayoutParams(-1, 0, 1f));
        c.postDelayed(() -> { if (!isFinishing()) show(); }, 2000);
    }
    private View homeHeader() {
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(18), dp(14), dp(18), dp(8));
        ImageView logo = new ImageView(this);
        Bitmap logoBm = assetBitmap("app_icon.jpg");
        if (logoBm != null) logo.setImageBitmap(logoBm);
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logo.setClipToOutline(true);
        logo.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(12));
            }
        });
        head.addView(logo, lp(dp(48), dp(48)));
        LinearLayout ht = col(); ht.setPadding(dp(12), 0, 0, 0);
        ht.addView(tv("পাঠ্য বই • Textbook", 20, INK, true));
        ht.addView(tv(L("Classes 1 to 12 • NCTB 2027 • No ads","শ্রেণি ১–১২ • NCTB 2027 • বিজ্ঞাপন নেই"), 12.5f, SUB, false));
        head.addView(ht, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView av = avatarView(44);
        av.setOnClickListener(v -> selectTab(4));
        head.addView(av);
        return head;
    }
    private View home() {
        LinearLayout c = col();
        c.addView(homeHeader());
        c.addView(year2027Banner());
        EditText search = searchBox(L("Search textbooks, guides…","বই, গাইড খুঁজুন…"));
        search.setLayoutParams(margins(lp(-1, -2), 18, 2, 18, 8));
        c.addView(search);
        if (!query.trim().isEmpty()) {
            List<Logic.Book> books = new ArrayList<>();
            for (Logic.Book b : catalog)
                if (!Logic.isClass10Twin(b) && Logic.matches(b, query)) books.add(b);
            if (books.isEmpty()) c.addView(emptyText(L("No books match your search.","খোঁজের সঙ্গে কোনো বই মিলল না।")));
            c.addView(bookGrid(books));
            return c;
        }
        // Section 1: school guides Class 1-8 + scholarship (no madrasa)
        List<View> t1 = new ArrayList<>();
        for (int i = 1; i <= 8; i++) { final int cl = i;
            t1.add(tile(String.valueOf(i), classText(cl), PALETTE[(i - 1) % PALETTE.length], "",
                    v -> openClass(cl))); }
        t1.add(tile("🏆", L("Class 5 Scholarship","পঞ্চম বৃত্তি"), 0xFF7C3AED, "",
                v -> openCategory("britti5")));
        t1.add(tile("🏆", L("Class 8 Scholarship","অষ্টম বৃত্তি"), 0xFF0D9488, "",
                v -> openCategory("britti8")));
        c.addView(section("school", "🏫", L("School Guide","স্কুল গাইড"), "১০টি",
                L("Class 1 to 8","প্রথম থেকে অষ্টম শ্রেণি"), t1, 5));
        // Section 2: SSC
        List<View> t2 = new ArrayList<>();
        // v1.0.5: Class 9 and 10 share the same SSC textbooks — one page
        t2.add(tile("৯-১০", L("Class 9-10","নবম-দশম শ্রেণি"), 0xFF7C3AED, L("Update","আপডেট"), v -> openClass(9)));
        t2.add(tile("📝", "2027 Test Paper", 0xFFEA580C, L("New","নতুন"), v -> openCategory("test2027")));
        t2.add(tile("📝", L("Previous Test Paper","আগের টেস্ট পেপার"), 0xFFEA580C, "", v -> openCategory("testold")));
        t2.add(tile("📋", L("SSC Board Questions","SSC বোর্ড প্রশ্ন"), 0xFF0891B2, "", v -> openCategory("sscboard")));
        t2.add(tile("📋", "SSC Supplement", 0xFF7C3AED, L("New","নতুন"), v -> openCategory("sscsupp")));
        c.addView(section("ssc", "🎓", L("Class 9-10 & Question Bank","নবম-দশম ও প্রশ্ন ব্যাংক"), "৫টি",
                L("Guide • Test Paper • Board Questions","গাইড • টেস্ট পেপার • বোর্ড প্রশ্ন"), t2, 5));
        // Section 3: HSC
        List<View> t3 = new ArrayList<>();
        t3.add(tile("📖", L("Main Books","মূল বই"), 0xFFDB2777, "", v -> openClass(11)));
        t3.add(tile("📚", L("HSC Guide","HSC গাইড"), 0xFF2563EB, "", v -> openCategory("hscguide")));
        t3.add(tile("📝", "HSC Test Paper", 0xFF0891B2, "", v -> openCategory("hsctest")));
        t3.add(tile("📚", "HSC Supplement", 0xFF7C3AED, L("New","নতুন"), v -> openCategory("hscsupp")));
        t3.add(tile("📚", L("CQ+MCQ Guide","CQ+MCQ গাইড"), 0xFF059669, "CQ+MCQ", v -> openCategory("hsccqmcq")));
        t3.add(tile("🎯", L("Admission Preparation","ভর্তি প্রস্তুতি"), 0xFFDC2626, "", v -> openCategory("admission")));
        c.addView(section("hsc", "🏛", L("Higher Secondary (HSC)","উচ্চ মাধ্যমিক (HSC)"), "৬টি",
                L("Class 11 and 12","একাদশ ও দ্বাদশ শ্রেণি"), t3, 5));
        View pad = new View(this); pad.setLayoutParams(lp(-1, dp(18))); c.addView(pad);
        return c;
    }
    private void openClass(int cl) {
        int canon = Logic.canonicalClass(cl);
        int cur = spInt("class", 0);
        // Combined 9-10 page must not rewrite a class 9/10 profile
        if (!(canon == 9 && (cur == 9 || cur == 10)))
            prefs.edit().putInt("class", cl).apply();
        homeClass = canon; homeCategory = ""; homeGuideBook = null; tab = 0; showContent(true);
    }
    private void openCategory(String cat) {
        homeCategory = cat; homeClass = 0; homeGuideBook = null; tab = 0; showContent(true);
    }
    private View section(String key, String icon, String title, String count, String sub,
                         List<View> tiles, int cols) {
        LinearLayout wrap = col();
        LinearLayout head = row(); head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackground(rounded(0xFFE3EEFB, 18));
        head.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView ic = tv(icon, 22, INK, false); ic.setGravity(Gravity.CENTER);
        ic.setBackground(rounded(Color.WHITE, 24));
        head.addView(ic, lp(dp(48), dp(48)));
        LinearLayout texts = col(); texts.setPadding(dp(12), 0, 0, 0);
        texts.addView(oneLineTitle(title, 17, INK));
        texts.addView(tv(count + "  " + sub, 12.5f, SUB, false));
        head.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        boolean collapsed = collapsedSections.contains(key);
        TextView arrow = tv(collapsed ? "⌄" : "⌃", 20, BLUE, true);
        arrow.setGravity(Gravity.CENTER); arrow.setBackground(rounded(Color.WHITE, 22));
        head.addView(arrow, lp(dp(44), dp(44)));
        head.setOnClickListener(v -> {
            if (collapsed) collapsedSections.remove(key); else collapsedSections.add(key);
            showContent(false);
        });
        wrap.addView(head);
        if (!collapsed) {
            GridLayout grid = new GridLayout(this);
            grid.setColumnCount(cols);
            grid.setPadding(dp(2), dp(8), dp(2), dp(4));
            for (View t : tiles) {
                GridLayout.LayoutParams p = new GridLayout.LayoutParams();
                p.width = 0; p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                p.setMargins(dp(4), dp(4), dp(4), dp(4));
                t.setLayoutParams(p); grid.addView(t);
            }
            wrap.addView(grid);
        }
        wrap.setLayoutParams(margins(lp(-1, -2), 16, 8, 16, 4));
        return wrap;
    }
    private View tile(String glyph, String label, int color, String badge, View.OnClickListener click) {
        LinearLayout card = col(); card.setGravity(Gravity.CENTER);
        card.setBackground(cardBg()); card.setPadding(dp(4), dp(10), dp(4), dp(8));
        FrameLayout iconWrap = new FrameLayout(this);
        TextView ic = tv(glyph, 24, Color.WHITE, true); ic.setGravity(Gravity.CENTER);
        ic.setBackground(rounded(color, 16));
        iconWrap.addView(ic, new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.CENTER));
        if (!badge.isEmpty()) {
            TextView b = tv(badge, 9, Color.WHITE, true); b.setGravity(Gravity.CENTER);
            b.setBackground(rounded(0xFFEA580C, 8)); b.setPadding(dp(5), dp(2), dp(5), dp(2));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            iconWrap.addView(b, bp);
        }
        card.addView(iconWrap, lp(-1, dp(58)));
        TextView lab = tv(label, 12.5f, INK, true); lab.setGravity(Gravity.CENTER);
        lab.setMaxLines(2); lab.setEllipsize(TextUtils.TruncateAt.END); autoShrink(lab, 9, 12);
        lab.setPadding(0, dp(6), 0, 0);
        card.addView(lab, lp(-1, dp(34)));
        card.setOnClickListener(click);
        return card;
    }
    private View bookGrid(List<Logic.Book> books) {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        grid.setPadding(dp(12), dp(4), dp(12), dp(18));
        for (Logic.Book b : books) {
            View card = homeCard(b);
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = 0; p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            p.setMargins(dp(6), dp(6), dp(6), dp(6));
            card.setLayoutParams(p); grid.addView(card);
        }
        return grid;
    }
    /** Class page: each textbook alongside its respective guide. */
    private View classPage(int cl) {
        LinearLayout c = col();
        c.addView(backHeader((cl == 9 ? L("Class 9-10","নবম-দশম শ্রেণি") : classText(cl))
                + L(" — Textbooks & Guides"," — পাঠ্য বই ও গাইড")));
        EditText search = searchBox(L("Search in this class…","এই শ্রেণিতে খুঁজুন…"));
        search.setLayoutParams(margins(lp(-1, -2), 18, 2, 18, 8));
        c.addView(search);
        List<Logic.Book> texts = new ArrayList<>();
        for (Logic.Book b : Logic.filter(catalog, cl, "bn"))
            if (!Logic.isGuide(b) && Logic.matches(b, query)) texts.add(b);
        for (Logic.Book b : Logic.comingSoon2027(cl, "bn"))
            if (Logic.matches(b, query)) texts.add(b);
        if (texts.isEmpty()) c.addView(emptyText(L("No books match your search.","খোঁজের সঙ্গে কোনো বই মিলল না।")));
        for (Logic.Book b : texts) c.addView(subjectRow(b, Logic.guideFor(catalog, b)));
        // Guides in this class not paired to any textbook subject
        // (paired guides now open inside CQ|MCQ|Suggestion sections)
        List<Logic.Book> extra = new ArrayList<>();
        for (Logic.Book b : catalog)
            if (Logic.isGuide(b) && Logic.canonicalClass(b.cls) == cl && Logic.matches(b, query)
                    && !(Logic.guideCategory(b).equals("guide") && b.section.isEmpty())) {
                boolean paired = false;
                for (Logic.Book t : texts) if (Logic.guidesFor(catalog, t).contains(b)) { paired = true; break; }
                if (!paired) extra.add(b);
            }
        if (!extra.isEmpty()) {
            TextView h = tv(L("More guides","আরও গাইড"), 18, INK, true);
            h.setPadding(dp(20), dp(14), dp(20), dp(4)); c.addView(h);
            for (Logic.Book g : extra) c.addView(guideRow(g));
        }
        return c;
    }

    /** v1.0.3 clean class page: one white row per subject. */
    private View subjectRow(Logic.Book b, Logic.Book guide) {
        LinearLayout card = col(); card.setBackground(cardBg());
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout top = row(); top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(cover(b, 56, 76));
        LinearLayout mid = col(); mid.setPadding(dp(14), 0, 0, 0);
        TextView subj = tv(b.subject, 17, INK, true); // full name, wraps, never clipped
        mid.addView(subj);
        boolean soon = Logic.isComingSoon(b);
        String meta = soon ? L("2027 • New book","২০২৭ • নতুন বই")
                : Logic.bookYear(b) + " • PDF"
                  + (have(b) ? " • " + sizeText(bookFile(b).length()) + L(" • Offline"," • অফলাইন") : "")
                  + (guide != null ? L(" • Guide available"," • গাইড আছে") : "");
        TextView m = tv(meta, 12.5f, SUB, false); m.setPadding(0, dp(5), 0, 0);
        mid.addView(m);
        Dl dl = active.get(b.id());
        if (dl != null) {
            TextView dlLabel = tv(dlText(dl), 12, BLUE, true);
            dlLabel.setPadding(0, dp(7), 0, dp(3)); mid.addView(dlLabel);
            ProgressBar dlBar = progressBar(Logic.percent(dl.done.get(), dl.total), BLUE);
            mid.addView(dlBar, lp(-1, dp(8)));
            registerLive(b.id(), dlBar, dlLabel, null);
        }
        top.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(top);
        LinearLayout btns = row();
        Button textBtn = pill(soon ? L("Textbook","পাঠ্য বই") : have(b) ? L("Textbook ✓","পাঠ্য বই ✓")
                : L("Textbook","পাঠ্য বই"), true, soon ? 0xFF6B7280 : BLUE);
        textBtn.setSingleLine(true); autoShrink(textBtn, 11, 14);
        textBtn.setOnClickListener(v -> { if (soon) comingSoonToast(b); else openOrDownload(b); });
        btns.addView(textBtn, new LinearLayout.LayoutParams(0, dp(46), 1f));
        Button guideBtn;
        if (guide != null) {
            List<Logic.Book> guides = Logic.guidesFor(catalog, b);
            boolean anyHave = false;
            for (Logic.Book g : guides) if (have(g)) anyHave = true;
            guideBtn = pill(anyHave ? L("Guide ✓","গাইড ✓") : L("Guide","গাইড"), false, BLUE);
            guideBtn.setTextColor(BLUE);
            // v1.0.5: Guide opens CQ | MCQ | Suggestion sections page
            guideBtn.setOnClickListener(v -> { homeGuideBook = b; showContent(false); });
            attachLongPress(guideBtn, guide, null);
        } else {
            guideBtn = pill(L("Coming soon","শীঘ্রই আসছে"), true, 0xFFD1D5DB);
            guideBtn.setTextColor(0xFF6B7280); guideBtn.setEnabled(false);
        }
        guideBtn.setSingleLine(true); autoShrink(guideBtn, 11, 14);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        gp.leftMargin = dp(10); btns.addView(guideBtn, gp);
        LinearLayout.LayoutParams bp = lp(-1, -2); bp.topMargin = dp(12);
        card.addView(btns, bp);
        if (!soon) attachLongPress(card, b, null);
        card.setLayoutParams(margins(lp(-1, -2), 16, 6, 16, 6));
        return card;
    }
    private View guideRow(Logic.Book g) {
        LinearLayout card = row(); card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(cardBg()); card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.addView(cover(g, 48, 65));
        LinearLayout mid = col(); mid.setPadding(dp(14), 0, dp(10), 0);
        mid.addView(tv(g.subject, 15.5f, INK, true));
        TextView m = tv("PDF" + (have(g) ? " • " + sizeText(bookFile(g).length()) : ""), 12.5f, SUB, false);
        m.setPadding(0, dp(4), 0, 0); mid.addView(m);
        card.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        Button btn = pill(have(g) ? L("Guide ✓","গাইড ✓") : L("Guide","গাইড"), true, BLUE);
        btn.setSingleLine(true); autoShrink(btn, 11, 14);
        btn.setOnClickListener(v -> openOrDownload(g));
        card.addView(btn, lp(dp(104), dp(46)));
        attachLongPress(card, g, null);
        card.setLayoutParams(margins(lp(-1, -2), 16, 6, 16, 6));
        return card;
    }
    /** v1.0.5 guide page: CQ | MCQ | Suggestion sections for one
     *  textbook, files as available; missing section = শীঘ্রই আসছে. */
    private View guidePage(Logic.Book text) {
        LinearLayout c = col();
        c.addView(backHeader(text.subject + L(" — Guide"," — গাইড")));
        List<Logic.Book> guides = Logic.guidesFor(catalog, text);
        String[][] secs = {{"Chapter", L("Chapter Guide (CQ+MCQ)","অধ্যায় গাইড (CQ+MCQ)")},
                {"CQ", "CQ"}, {"MCQ", "MCQ"},
                {"Suggestion", L("Suggestion","সাজেশন")},
                {"Supplement", "Supplement"}, {"Test", L("Test Paper","টেস্ট পেপার")},
                {"Board", L("Board Questions","বোর্ড প্রশ্ন")}};
        for (String[] sec : secs) {
            boolean any = false;
            for (Logic.Book g : guides) if (Logic.guideSection(g).equals(sec[0])) any = true;
            boolean core = sec[0].equals("CQ") || sec[0].equals("MCQ") || sec[0].equals("Suggestion");
            if (!any && !core) continue; // optional section only when files exist
            TextView h = tv(sec[1], 18, INK, true);
            h.setPadding(dp(20), dp(16), dp(20), dp(4)); c.addView(h);
            for (Logic.Book g : guides)
                if (Logic.guideSection(g).equals(sec[0])) c.addView(guideRow(g));
            if (!any) {
                TextView soon = tv(L("Coming soon","শীঘ্রই আসছে"), 14, SUB, false);
                soon.setPadding(dp(20), dp(2), dp(20), dp(6)); c.addView(soon);
            }
        }
        View pad = new View(this); pad.setLayoutParams(lp(-1, dp(18))); c.addView(pad);
        return c;
    }
    private View categoryPage() {
        LinearLayout c = col();
        c.addView(backHeader(categoryTitle(homeCategory)));
        EditText search = searchBox(L("Search in this section…","এই বিভাগে খুঁজুন…"));
        search.setLayoutParams(margins(lp(-1, -2), 18, 2, 18, 8));
        c.addView(search);
        List<Logic.Book> books = new ArrayList<>();
        for (Logic.Book b : catalog)
            if (Logic.guideCategory(b).equals(homeCategory) && Logic.matches(b, query)) books.add(b);
        if (books.isEmpty()) {
            c.addView(emptyText(L("Coming soon.\nGuide files for this section are not available yet.",
                    "শীঘ্রই আসছে।\nএই বিভাগের গাইড এখনো পাওয়া যায়নি।")));
        } else {
            int shown = 0;
            for (Logic.Book b : books) { if (shown++ >= 200) break; c.addView(guideRow(b)); }
            if (books.size() > 200) c.addView(emptyText(L("Showing first 200 — search to find more.",
                    "প্রথম ২০০টি দেখানো হচ্ছে — আরও খুঁজতে সার্চ করুন।")));
        }
        return c;
    }
    private String categoryTitle(String cat) {
        switch (cat) {
            case "britti5": return L("Class 5 Scholarship","পঞ্চম বৃত্তি");
            case "britti8": return L("Class 8 Scholarship","অষ্টম বৃত্তি");
            case "test2027": return "2027 Test Paper";
            case "testold": return L("Previous Test Paper","আগের টেস্ট পেপার");
            case "sscboard": return L("SSC Board Questions","SSC বোর্ড প্রশ্ন");
            case "sscsupp": return "SSC Supplement";
            case "hscguide": return L("HSC Guide","HSC গাইড");
            case "hsctest": return "HSC Test Paper";
            case "hscsupp": return "HSC Supplement";
            case "hsccqmcq": return L("CQ+MCQ Guide","CQ+MCQ গাইড");
            case "admission": return L("Admission Preparation","ভর্তি প্রস্তুতি");
            default: return L("Guides","গাইড");
        }
    }
    private View backHeader(String title) {
        LinearLayout head = row(); head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(12), dp(14), dp(18), dp(8));
        TextView back = tv("‹", 30, BLUE, true); back.setGravity(Gravity.CENTER);
        back.setBackground(rounded(Color.WHITE, 22));
        back.setContentDescription(L("Back","ফিরুন"));
        back.setOnClickListener(v -> {
            if (homeGuideBook != null) { homeGuideBook = null; showContent(false); }
            else { homeClass = 0; homeCategory = ""; showContent(true); }
        });
        head.addView(back, lp(dp(44), dp(44)));
        TextView t = oneLineTitle(title, 19, INK); t.setPadding(dp(12), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        return head;
    }
    private View homeCard(Logic.Book b) {
        int color = colorFor(b);
        LinearLayout card = col();
        card.setBackground(cardBg());
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout top = row();
        top.addView(cover(b, 52, 71));
        LinearLayout mid = col(); mid.setPadding(dp(10), dp(2), 0, 0);
        // v1.6: subject wraps to 2 lines instead of clipping with …
        TextView subj = tv(b.subject, 15, INK, true);
        subj.setMaxLines(2); subj.setEllipsize(TextUtils.TruncateAt.END);
        autoShrink(subj, 11, 15);
        mid.addView(subj, lp(-1, dp(42)));
        boolean soon = Logic.isComingSoon(b);
        boolean have = !soon && have(b);
        TextView meta = tv(soon ? L("🆕 2027 new","🆕 ২০২৭ নতুন")
                : have ? "PDF • " + sizeText(bookFile(b).length())
                 : L("PDF • Download","PDF • ডাউনলোড"), 12, SUB, false);
        meta.setSingleLine(true); meta.setEllipsize(TextUtils.TruncateAt.END); autoShrink(meta, 9, 12);
        meta.setBackground(rounded(0xFFEFF6FF, 8));
        meta.setPadding(dp(7), dp(3), dp(7), dp(3));
        LinearLayout.LayoutParams mp = lp(-1, -2); mp.topMargin = dp(6); // v1.5.3 fit, no clip
        mid.addView(meta, mp);
        Dl dl = active.get(b.id());
        ProgressBar dlBar = null; TextView dlLabel = null;
        if (dl != null) {
            dlLabel = tv(dlText(dl), 12, BLUE, true);
            dlLabel.setSingleLine(true); autoShrink(dlLabel, 9, 12);
            dlLabel.setPadding(0, dp(8), 0, dp(2));
            mid.addView(dlLabel);
            dlBar = progressBar(Logic.percent(dl.done.get(), dl.total), BLUE);
            mid.addView(dlBar, lp(-1, dp(8)));
        } else {
            int pct = have ? progress(b) : -1;
            if (pct >= 0) {
                TextView pr = tv("⭐ " + pct + L("% done","% শেষ"), 12.5f, 0xFFD97706, false);
                pr.setSingleLine(true); autoShrink(pr, 10, 12);
                pr.setPadding(0, dp(8), 0, 0);
                mid.addView(pr, lp(-1, -2));
            } else if (have) {
                TextView pr = tv(L("⭐ Offline","⭐ অফলাইন"), 12.5f, 0xFF059669, false);
                pr.setSingleLine(true); autoShrink(pr, 10, 12);
                pr.setPadding(0, dp(8), 0, 0);
                mid.addView(pr, lp(-1, -2));
            }
        }
        top.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(top);
        Button read = pill(soon ? L("2027 • Coming soon","২০২৭ • শীঘ্রই আসছে")
                : dl != null ? "⬇ " + Logic.percent(dl.done.get(), dl.total) + "%"
                 : have ? L("📖  Read PDF","📖  PDF পড়ুন") : L("⬇  Download","⬇  ডাউনলোড"), true, soon ? 0xFF6B7280 : color);
        read.setSingleLine(true); autoShrink(read, 10, 14);
        if (dl != null) registerLive(b.id(), dlBar, dlLabel, read);
        read.setOnClickListener(v -> { if (soon) comingSoonToast(b); else openOrDownload(b); });
        LinearLayout.LayoutParams rp = lp(-1, dp(46)); rp.topMargin = dp(12);
        card.addView(read, rp);
        card.setOnClickListener(v -> { if (soon) comingSoonToast(b); else openOrDownload(b); });
        if (!soon) attachLongPress(card, b, null);
        return card;
    }
    private TextView emptyText(String t) {
        TextView v = tv(t, 15, SUB, false);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(24), dp(36), dp(24), dp(36));
        return v;
    }
    private TextView pageTitle(String t) {
        TextView v = tv(t, 26, INK, true);
        v.setSingleLine(true); v.setEllipsize(TextUtils.TruncateAt.END); autoShrink(v, 18, 26);
        v.setPadding(dp(20), dp(16), dp(20), dp(8));
        return v;
    }
    private View tabRow(String[] labels, int selected, java.util.function.IntConsumer pick) {
        LinearLayout line = row();
        line.setPadding(dp(14), dp(6), dp(14), dp(6));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = tv(labels[i], 13.5f, idx == selected ? BLUE : SUB, idx == selected);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            autoShrink(t, 10, 13);
            t.setPadding(dp(4), dp(10), dp(4), dp(10));
            if (idx == selected) {
                GradientDrawable g = rounded(0xFFEFF6FF, 10);
                t.setBackground(g);
            }
            t.setOnClickListener(v -> pick.accept(idx));
            line.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return line;
    }

    // ---------- Library / Downloads ----------
    private View library() {
        // v1.4 Mohammad: clean Library = search + downloaded books only.
        // No class chips, no version toggle, no tabs.
        LinearLayout c = col();
        c.addView(pageTitle(L("My Library", "আমার লাইব্রেরি")));
        EditText search = searchBox(L("Search downloaded books…", "ডাউনলোড করা বই খুঁজুন…"));
        search.setLayoutParams(margins(lp(-1, -2), 18, 2, 18, 8));
        c.addView(search);
        List<Logic.Book> books = new ArrayList<>();
        for (Logic.Book b : catalog)
            if (have(b) && Logic.matches(b, query)) books.add(b);
        Collections.sort(books, (a, b2) -> Long.compare(
                spLong("opened:" + b2.id(), 0), spLong("opened:" + a.id(), 0)));
        if (books.isEmpty()) {
            c.addView(emptyText(query.isEmpty()
                    ? L("No downloaded books yet.\nGo to Home, tap a book to download it —\nit will live here for offline reading.",
                        "এখনো কোনো বই ডাউনলোড হয়নি।\nহোমে গিয়ে বইয়ে ট্যাপ করে ডাউনলোড করুন —\nঅফলাইনে পড়ার জন্য এখানে থাকবে।")
                    : L("No downloaded book matches your search.", "খোঁজের সঙ্গে মিলে এমন ডাউনলোড করা বই নেই।")));
            Button goHome = pill(L("🏠  Go to Home", "🏠  হোমে যান"), true, BLUE);
            goHome.setOnClickListener(v -> selectTab(0));
            LinearLayout.LayoutParams gp = margins(lp(dp(200), dp(48)), 0, 4, 0, 16);
            gp.gravity = Gravity.CENTER_HORIZONTAL;
            c.addView(goHome, gp);
        }
        for (Logic.Book b : books) c.addView(libraryRow(b));
        // v1.0.2: English Version removed from catalog, but already
        // downloaded files are never deleted/hidden — show them here.
        java.util.Set<String> knownFiles = new HashSet<>();
        for (Logic.Book b : catalog) { knownFiles.add(b.fileName()); knownFiles.add(b.legacyFileName()); }
        File booksDir = new File(getFilesDir(), "books");
        File[] orphans = booksDir.listFiles((d, n) -> n.endsWith(".pdf") && !knownFiles.contains(n));
        if (orphans != null) for (File f : orphans) {
            if (f.length() <= 10240) continue;
            LinearLayout card = row(); card.setBackground(cardBg());
            card.setPadding(dp(14), dp(14), dp(14), dp(14)); card.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout mid = col();
            mid.addView(oneLineTitle(L("Downloaded book (previous version)","ডাউনলোড করা বই (আগের সংস্করণ)"), 15, INK));
            mid.addView(tv("PDF • " + sizeText(f.length()), 12.5f, SUB, false));
            card.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            Button read = pill(L("📖 Read PDF","📖 PDF পড়ুন"), true, BLUE);
            read.setOnClickListener(v -> {
                Intent i = new Intent(this, ReaderActivity.class);
                i.putExtra("id", "orphan:" + f.getName());
                i.putExtra("subject", L("Downloaded book","ডাউনলোড করা বই"));
                i.putExtra("path", f.getAbsolutePath());
                startActivity(i);
            });
            card.addView(read, lp(dp(118), dp(42)));
            card.setLayoutParams(margins(lp(-1, -2), 18, 6, 18, 6));
            c.addView(card);
        }
        View pad = new View(this); pad.setLayoutParams(lp(-1, dp(16)));
        c.addView(pad);
        return c;
    }
    private View libraryRow(Logic.Book b) {
        LinearLayout card = row();
        card.setBackground(cardBg());
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(cover(b, 66, 90));
        LinearLayout mid = col(); mid.setPadding(dp(14), 0, 0, 0);
        mid.addView(oneLineTitle(b.subject + " - " + classText(b.cls), 16, INK));
        boolean have = have(b);
        mid.addView(tv(L("NCTB Textbook • PDF","NCTB পাঠ্য বই • PDF")
                + (have ? " • " + sizeText(bookFile(b).length()) : "")
                + (ver().equals("bn") || !b.version.equals(ver()) ? "" : ""), 12.5f, SUB, false));
        int pct = have ? progress(b) : -1;
        if (pct >= 0) {
            ProgressBar bar = progressBar(pct, BLUE);
            LinearLayout.LayoutParams bp = lp(-1, dp(10));
            bp.topMargin = dp(10); bp.bottomMargin = dp(4);
            mid.addView(bar, bp);
            mid.addView(tv(L("Page ","পৃষ্ঠা ") + (spInt("page:" + b.id(), 0) + 1)
                    + " • " + pct + L("% completed","% শেষ"), 12.5f, SUB, false));
        }
        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(10), 0, 0);
        if (have) {
            // Delete lives in the long-press menu now (no trash icon on card).
            TextView chip = tv(L("✓ Offline","✓ অফলাইনে আছে"), 12, 0xFF374151, false);
            chip.setSingleLine(true); chip.setEllipsize(TextUtils.TruncateAt.END); autoShrink(chip, 9, 12);
            chip.setBackground(rounded(0xFFEFF6FF, 8));
            chip.setPadding(dp(8), dp(5), dp(8), dp(5));
            actions.addView(chip, new LinearLayout.LayoutParams(0, -2, 1f));
        } else {
            View sp0 = new View(this);
            actions.addView(sp0, new LinearLayout.LayoutParams(0, 1, 1f));
        }
        Dl dl = active.get(b.id());
        Button read = pill(dl != null ? "⬇ " + Logic.percent(dl.done.get(), dl.total) + "%"
                 : have ? L("📖 Read PDF","📖 PDF পড়ুন") : L("⬇ Download","⬇ ডাউনলোড"), true, BLUE);
        read.setSingleLine(true); autoShrink(read, 11, 14);
        read.setPadding(dp(6), dp(6), dp(6), dp(6));
        read.setOnClickListener(v -> openOrDownload(b));
        LinearLayout.LayoutParams readLp = lp(dp(118), dp(42));
        readLp.leftMargin = dp(8);
        actions.addView(read, readLp);
        if (dl != null) {
            TextView dlLabel = tv(dlText(dl), 12, BLUE, true);
            dlLabel.setSingleLine(true); autoShrink(dlLabel, 9, 12);
            ProgressBar dlBar = progressBar(Logic.percent(dl.done.get(), dl.total), BLUE);
            LinearLayout.LayoutParams bp2 = lp(-1, dp(8));
            bp2.topMargin = dp(4); bp2.bottomMargin = dp(4);
            mid.addView(dlLabel); mid.addView(dlBar, bp2);
            registerLive(b.id(), dlBar, dlLabel, read);
        }
        mid.addView(actions);
        card.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        card.setOnClickListener(v -> openOrDownload(b));
        attachLongPress(card, b, null);
        card.setLayoutParams(margins(lp(-1, -2), 18, 6, 18, 6));
        return card;
    }
    /** Long-press any book card: Read/Download, Delete, Bookmark, Details. */
    private void attachLongPress(View card, Logic.Book b, Mark mark) {
        card.setOnLongClickListener(v -> { bookOptions(b, mark); return true; });
    }
    private void bookOptions(Logic.Book b, Mark mark) {
        boolean have = have(b);
        boolean downloading = active.containsKey(b.id());
        int lastPage = spInt("page:" + b.id(), 0);
        boolean marked = Logic.parseBookmarks(spStr("bm:" + b.id(), "")).contains(lastPage);
        java.util.List<String> items = new ArrayList<>();
        java.util.List<String> codes = new ArrayList<>();
        items.add(downloading ? L("⬇  Downloading… view progress","⬇  ডাউনলোড হচ্ছে… অগ্রগতি দেখুন")
                 : have ? L("📖  Read PDF","📖  PDF পড়ুন") : L("⬇  Download","⬇  ডাউনলোড"));
        codes.add("open");
        if (have) { items.add(L("🗑  Delete download","🗑  ডাউনলোড মুছুন")); codes.add("delete"); }
        items.add(marked ? L("🔖  Remove bookmark (page ","🔖  বুকমার্ক সরান (পৃষ্ঠা ") + (lastPage + 1) + ")"
                : L("🔖  Bookmark page ","🔖  পৃষ্ঠা বুকমার্ক ") + (lastPage + 1));
        codes.add("bookmark");
        items.add(L("ℹ  Details","ℹ  বিস্তারিত")); codes.add("details");
        if (mark != null) { items.add(L("🗑  Remove saved page ","🗑  সংরক্ষিত পৃষ্ঠা সরান ") + (mark.page + 1)); codes.add("removeMark"); }
        new AlertDialog.Builder(this)
                .setTitle(b.subject + " • " + classText(b.cls))
                .setItems(items.toArray(new String[0]), (d, i) -> {
                    String code = codes.get(i);
                    if (code.equals("open")) openOrDownload(b);
                    else if (code.equals("delete")) deleteBook(b);
                    else if (code.equals("bookmark")) {
                        String csv = Logic.toggleBookmark(spStr("bm:" + b.id(), ""), lastPage);
                        prefs.edit().putString("bm:" + b.id(), csv).apply();
                        Toast.makeText(this, Logic.parseBookmarks(csv).contains(lastPage)
                                ? L("Bookmarked page ","বুকমার্ক পৃষ্ঠা ") + (lastPage + 1)
                                : L("Bookmark removed","বুকমার্ক সরানো হয়েছে"),
                                Toast.LENGTH_SHORT).show();
                        showContent(false);
                    } else if (code.equals("details")) bookDetails(b);
                    else if (code.equals("removeMark") && mark != null) removeMark(mark);
                })
                .setNegativeButton(L("Cancel","বাতিল"), null).show();
    }
    private void bookDetails(Logic.Book b) {
        boolean have = have(b);
        int total = totalPages(b);
        int pct = have ? progress(b) : -1;
        String msg = L("Subject: ","বিষয়: ") + b.subject
                + L("\nClass: ","\nশ্রেণি: ") + b.cls
                + L("\nType: ","\nধরন: ") + (Logic.isGuide(b) ? L("Guide","গাইড") : L("Textbook","পাঠ্য বই"))
                + (b.group == null || b.group.equals("-") || b.group.equals("General")
                        ? "" : L("\nGroup: ","\nবিভাগ: ") + b.group)
                + L("\nSize: ","\nআকার: ") + (have ? sizeText(bookFile(b).length()) + L(" (downloaded)"," (ডাউনলোড করা)")
                        : L("Not downloaded yet","এখনো ডাউনলোড হয়নি"))
                + L("\nPages: ","\nপৃষ্ঠা: ") + (total > 0 ? String.valueOf(total) : L("Open the book once to count","গুনতে একবার বই খুলুন"))
                + L("\nProgress: ","\nঅগ্রগতি: ") + (pct >= 0
                        ? pct + "% • " + L("last page ","শেষ পৃষ্ঠা ") + (spInt("page:" + b.id(), 0) + 1)
                        : L("Not started","শুরু হয়নি"))
                + L("\nSource: Official NCTB (","\nউৎস: অফিসিয়াল NCTB (") + Logic.bookYear(b) + ")";
        new AlertDialog.Builder(this)
                .setTitle(b.subject)
                .setMessage(msg)
                .setPositiveButton(have ? L("Read PDF","PDF পড়ুন") : L("Download","ডাউনলোড"), (d, i) -> openOrDownload(b))
                .setNegativeButton(L("Close","বন্ধ"), null).show();
    }
    private void deleteBook(Logic.Book b) {
        new AlertDialog.Builder(this)
                .setTitle(L("Delete downloaded book?","ডাউনলোড করা বই মুছবেন?"))
                .setMessage(b.subject + L(" — bookmarks, notes and highlights stay."," — বুকমার্ক, নোট ও হাইলাইট থাকবে।"))
                .setPositiveButton(L("Delete","মুছুন"), (d, i) -> {
                    bookFile(b).delete(); coverFile(b).delete(); coverMem.remove(b.id());
                    showContent(false);
                })
                .setNegativeButton(L("Cancel","বাতিল"), null).show();
    }
    private String dlText(Dl dl) {
        int pct = Logic.percent(dl.done.get(), dl.total);
        String head = dl.paused ? L("⏸ Paused", "⏸ থামানো আছে") : L("⬇ Downloading…", "⬇ ডাউনলোড হচ্ছে…");
        return dl.total > 0
                ? head + " " + pct + "%  •  " + sizeText(dl.done.get()) + " / " + sizeText(dl.total)
                : head + " " + sizeText(dl.done.get());
    }
    private void registerLive(String id, ProgressBar bar, TextView label, Button btn) {
        Live live = new Live(); live.bar = bar; live.label = label; live.btn = btn;
        java.util.List<Live> list = liveViews.get(id);
        if (list == null) { list = new ArrayList<>(); liveViews.put(id, list); }
        list.add(live);
    }
    private void updateLive(Dl dl) {
        java.util.List<Live> list = liveViews.get(dl.book.id());
        if (list == null) return;
        int pct = Logic.percent(dl.done.get(), dl.total);
        for (Live live : list) {
            if (live.bar != null) live.bar.setProgress(pct);
            if (live.label != null) live.label.setText(dlText(dl));
            if (live.btn != null) live.btn.setText("⬇ " + pct + "%");
        }
    }
    private View downloadingCard(Dl dl) {
        Logic.Book b = dl.book;
        LinearLayout card = row();
        card.setBackground(cardBg());
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(cover(b, 58, 78));
        LinearLayout mid = col(); mid.setPadding(dp(14), 0, dp(6), 0);
        mid.addView(oneLineTitle(b.subject, 16, INK));
        mid.addView(tv("Class " + b.cls + " • "
                + (Logic.isGuide(b) ? L("গাইড","গাইড") : "বাংলা সংস্করণ"), 12.5f, SUB, false));
        TextView label = tv(dlText(dl), 12.5f, BLUE, true);
        label.setSingleLine(true); autoShrink(label, 10, 12);
        label.setPadding(0, dp(8), 0, dp(4));
        mid.addView(label);
        ProgressBar bar = progressBar(Logic.percent(dl.done.get(), dl.total), BLUE);
        mid.addView(bar, lp(-1, dp(10)));
        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(10), 0, 0);
        Button pauseBtn = pill(dl.paused ? L("▶ Resume", "▶ আবার শুরু") : L("⏸ Pause", "⏸ থামান"),
                true, dl.paused ? 0xFF059669 : 0xFFD97706);
        pauseBtn.setSingleLine(true); autoShrink(pauseBtn, 11, 14);
        pauseBtn.setOnClickListener(v -> { if (dl.paused) resumeDownload(dl); else pauseDownload(dl); });
        actions.addView(pauseBtn, lp(dp(126), dp(40)));
        Button cancel = pill(L("✕ Cancel", "✕ বাতিল"), false, BLUE);
        cancel.setTextColor(0xFFDC2626);
        cancel.setSingleLine(true); autoShrink(cancel, 11, 14);
        cancel.setOnClickListener(v -> cancelDownload(dl));
        LinearLayout.LayoutParams cancelLp = lp(dp(104), dp(40));
        cancelLp.leftMargin = dp(8);
        actions.addView(cancel, cancelLp);
        mid.addView(actions);
        card.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        attachLongPress(card, b, null);
        card.setLayoutParams(margins(lp(-1, -2), 18, 6, 18, 6));
        registerLive(b.id(), bar, label, null);
        return card;
    }
    private void disconnectDl(Dl dl) {
        synchronized (dl.conns) {
            for (HttpURLConnection c : dl.conns)
                try { c.disconnect(); } catch (Exception ignored) {}
        }
    }
    /** Pause: stop connections, cached chunk parts stay for resume. */
    private void pauseDownload(Dl dl) {
        dl.paused = true;
        setPausedPref(dl.book.id(), true);
        if (dl.total > 0) prefs.edit().putLong("dlTotal:" + dl.book.id(), dl.total).apply();
        disconnectDl(dl);
        showContent(false);
    }
    private void resumeDownload(Dl dl) {
        dl.paused = false; dl.cancelled = false; dl.aborted = false; dl.conns.clear();
        setPausedPref(dl.book.id(), false);
        startDownloadThread(dl);
        showContent(false);
    }
    /** Cancel: remove from Downloads; cached parts kept, tap book to resume. */
    private void cancelDownload(Dl dl) {
        dl.cancelled = true; dl.paused = false;
        setPausedPref(dl.book.id(), false);
        active.remove(dl.book.id());
        downloading.remove(dl.book.id());
        disconnectDl(dl);
        showContent(false);
    }
    private View downloads() {
        LinearLayout c = col();
        c.addView(pageTitle(L("Downloads", "ডাউনলোড")));
        List<Logic.Book> books = new ArrayList<>();
        long total = 0;
        for (Logic.Book b : catalog)
            if (!Logic.isClass10Twin(b) && have(b)) { books.add(b); total += bookFile(b).length(); }
        TextView sub = tv(books.size() + L(" books saved offline • "," বই অফলাইনে আছে • ") + sizeText(total)
                + L("\nDownloaded books open without internet.","\nডাউনলোড করা বই ইন্টারনেট ছাড়াই খোলে।"), 14, SUB, false);
        sub.setPadding(dp(20), 0, dp(20), dp(10));
        c.addView(sub);
        if (!active.isEmpty()) {
            TextView sec = tv(L("Downloading / Paused", "ডাউনলোড হচ্ছে / থামানো"), 17, INK, true);
            sec.setPadding(dp(20), dp(4), dp(20), dp(2));
            c.addView(sec);
            for (Dl dl : new ArrayList<>(active.values())) c.addView(downloadingCard(dl));
            if (!books.isEmpty()) {
                TextView sec2 = tv(L("Saved offline", "অফলাইনে সংরক্ষিত"), 17, INK, true);
                sec2.setPadding(dp(20), dp(12), dp(20), dp(2));
                c.addView(sec2);
            }
        }
        if (books.isEmpty() && active.isEmpty())
            c.addView(emptyText(L("Nothing downloaded yet.\nOpen a book and it will be saved here.","এখনো কিছু ডাউনলোড হয়নি।\nবই খুললেই এখানে সংরক্ষিত হবে।")));
        for (Logic.Book b : books) c.addView(libraryRow(b));
        // v1.0.2: English Version removed from catalog, but already
        // downloaded files are never deleted/hidden — show them here.
        java.util.Set<String> knownFiles = new HashSet<>();
        for (Logic.Book b : catalog) { knownFiles.add(b.fileName()); knownFiles.add(b.legacyFileName()); }
        File booksDir = new File(getFilesDir(), "books");
        File[] orphans = booksDir.listFiles((d, n) -> n.endsWith(".pdf") && !knownFiles.contains(n));
        if (orphans != null) for (File f : orphans) {
            if (f.length() <= 10240) continue;
            LinearLayout card = row(); card.setBackground(cardBg());
            card.setPadding(dp(14), dp(14), dp(14), dp(14)); card.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout mid = col();
            mid.addView(oneLineTitle(L("Downloaded book (previous version)","ডাউনলোড করা বই (আগের সংস্করণ)"), 15, INK));
            mid.addView(tv("PDF • " + sizeText(f.length()), 12.5f, SUB, false));
            card.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            Button read = pill(L("📖 Read PDF","📖 PDF পড়ুন"), true, BLUE);
            read.setOnClickListener(v -> {
                Intent i = new Intent(this, ReaderActivity.class);
                i.putExtra("id", "orphan:" + f.getName());
                i.putExtra("subject", L("Downloaded book","ডাউনলোড করা বই"));
                i.putExtra("path", f.getAbsolutePath());
                startActivity(i);
            });
            card.addView(read, lp(dp(118), dp(42)));
            card.setLayoutParams(margins(lp(-1, -2), 18, 6, 18, 6));
            c.addView(card);
        }
        View pad = new View(this); pad.setLayoutParams(lp(-1, dp(16)));
        c.addView(pad);
        return c;
    }

    // ---------- v1.0.4 Tools (offline study tools) ----------
    private String calcExpr = "", numInput = "", pctA = "", pctB = "", tableInput = "7", unitInput = "1";
    private int unitCat = 0, unitFrom = 1, unitTo = 0;
    private View tools() {
        switch (toolPage) {
            case 1: return toolCalculator();
            case 2: return toolNumber();
            case 3: return toolPercent();
            case 4: return toolTable();
            case 5: return toolUnit();
            default: break;
        }
        LinearLayout c = col();
        c.addView(pageTitle(L("Tools", "টুলস")));
        TextView sub = tv(L("Study tools — works offline.", "পড়ার টুলস — অফলাইনেই চলে।"), 14, SUB, false);
        sub.setPadding(dp(20), 0, dp(20), dp(12)); c.addView(sub);
        String[][] items = {
            {"🧮", L("Calculator", "ক্যালকুলেটর"), L("Add, subtract, multiply, divide", "যোগ, বিয়োগ, গুণ, ভাগ"), "1"},
            {"🔢", L("Number conversion", "সংখ্যা রূপান্তর"), L("Bangla ↔ English digits and words", "বাংলা ↔ ইংরেজি সংখ্যা ও কথায়"), "2"},
            {"％", L("Percentage count", "শতকরা হিসাব"), L("Percent of, what percent, change", "শতকরা, কত শতাংশ, পরিবর্তন"), "3"},
            {"✖", L("Multiplication table", "নামতা"), L("Table 1 to 20 for any number", "যেকোনো সংখ্যার ১–২০ নামতা"), "4"},
            {"📐", L("Unit converter", "একক রূপান্তর"), L("Length, weight, area, volume, temperature", "দৈর্ঘ্য, ওজন, ক্ষেত্রফল, আয়তন, তাপমাত্রা"), "5"}};
        int[] colors = {BLUE, 0xFF059669, 0xFFEA580C, 0xFF7C3AED, 0xFF0891B2};
        for (int i = 0; i < items.length; i++) {
            final int page = Integer.parseInt(items[i][3]);
            LinearLayout card = row(); card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(cardBg()); card.setPadding(dp(16), dp(16), dp(16), dp(16));
            TextView ic = tv(items[i][0], 24, Color.WHITE, true); ic.setGravity(Gravity.CENTER);
            ic.setBackground(rounded(colors[i], 16));
            card.addView(ic, lp(dp(56), dp(56)));
            LinearLayout mid = col(); mid.setPadding(dp(14), 0, dp(8), 0);
            mid.addView(tv(items[i][1], 17, INK, true));
            TextView d = tv(items[i][2], 13, SUB, false); d.setPadding(0, dp(4), 0, 0); mid.addView(d);
            card.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            card.addView(tv("›", 26, SUB, true));
            card.setOnClickListener(v -> { toolPage = page; showContent(false); });
            card.setLayoutParams(margins(lp(-1, -2), 16, 6, 16, 6));
            c.addView(card);
        }
        View pad = new View(this); pad.setLayoutParams(lp(-1, dp(16))); c.addView(pad);
        return c;
    }
    private LinearLayout toolShell(String title) {
        LinearLayout c = col();
        LinearLayout head = row(); head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(12), dp(14), dp(18), dp(8));
        TextView back = tv("‹", 30, BLUE, true); back.setGravity(Gravity.CENTER);
        back.setBackground(rounded(Color.WHITE, 22));
        back.setContentDescription(L("Back to Tools", "টুলসে ফিরুন"));
        back.setOnClickListener(v -> { toolPage = 0; showContent(false); });
        head.addView(back, lp(dp(44), dp(44)));
        TextView t = oneLineTitle(title, 21, INK); t.setPadding(dp(12), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(head);
        return c;
    }
    private EditText toolInput(String hint, String value, boolean decimal) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setText(value); e.setTextSize(18); e.setTextColor(INK); e.setHintTextColor(SUB);
        e.setSingleLine(true);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | (decimal ? android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                           | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED : 0));
        GradientDrawable g = rounded(Color.WHITE, 14); g.setStroke(dp(1), 0xFFD7DEE8);
        e.setBackground(g); e.setPadding(dp(16), dp(12), dp(16), dp(12));
        e.setSelection(e.getText().length());
        return e;
    }
    private TextView resultBox(String text) {
        TextView v = tv(text, 17, INK, true);
        v.setBackground(rounded(0xFFEFF6FF, 14)); v.setPadding(dp(16), dp(14), dp(16), dp(14));
        return v;
    }
    private void onText(EditText e, java.util.function.Consumer<String> fn) {
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int cc) {}
            public void onTextChanged(CharSequence s, int a, int b, int cc) {}
            public void afterTextChanged(Editable s) { fn.accept(s.toString()); }
        });
    }
    private String num(double v) { String t = Logic.formatNumber(v); return bnLang() ? Logic.toBanglaDigits(t) : t; }

    private View toolCalculator() {
        LinearLayout c = toolShell(L("Calculator", "ক্যালকুলেটর"));
        LinearLayout card = col(); card.setBackground(cardBg()); card.setPadding(dp(16), dp(16), dp(16), dp(16));
        TextView display = tv(calcExpr.isEmpty() ? "0" : calcExpr, 30, INK, true);
        display.setGravity(Gravity.END); display.setSingleLine(true);
        display.setEllipsize(TextUtils.TruncateAt.START); autoShrink(display, 18, 30);
        display.setBackground(rounded(0xFFF8FAFC, 14)); display.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(display, lp(-1, dp(76)));
        TextView preview = tv("", 15, SUB, false); preview.setGravity(Gravity.END);
        preview.setPadding(dp(8), dp(6), dp(8), dp(2)); card.addView(preview);
        Runnable refresh = () -> {
            display.setText(calcExpr.isEmpty() ? "0" : calcExpr);
            double v = Logic.evalCalc(calcExpr);
            preview.setText(calcExpr.isEmpty() || Double.isNaN(v) ? "" : "= " + num(v));
        };
        String[][] keys = {{"C","(",")","÷"},{"7","8","9","×"},{"4","5","6","−"},{"1","2","3","+"},{"⌫","0",".","="}};
        for (String[] rowKeys : keys) {
            LinearLayout line = row();
            for (String k : rowKeys) {
                boolean op = "÷×−+=C⌫()".contains(k);
                Button b = pill(k, k.equals("="), BLUE);
                if (!k.equals("=") && op) b.setTextColor(BLUE);
                if (k.equals("C") || k.equals("⌫")) b.setTextColor(0xFFDC2626);
                b.setTextSize(20);
                b.setOnClickListener(v -> {
                    if (k.equals("C")) calcExpr = "";
                    else if (k.equals("⌫")) { if (!calcExpr.isEmpty()) calcExpr = calcExpr.substring(0, calcExpr.length() - 1); }
                    else if (k.equals("=")) { double r = Logic.evalCalc(calcExpr); if (!Double.isNaN(r)) calcExpr = Logic.formatNumber(r); }
                    else calcExpr += k;
                    refresh.run();
                });
                LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(0, dp(58), 1f);
                kp.setMargins(dp(4), dp(4), dp(4), dp(4)); line.addView(b, kp);
            }
            card.addView(line);
        }
        refresh.run();
        card.setLayoutParams(margins(lp(-1, -2), 16, 6, 16, 16));
        c.addView(card);
        return c;
    }
    private View toolNumber() {
        LinearLayout c = toolShell(L("Number conversion", "সংখ্যা রূপান্তর"));
        LinearLayout card = col(); card.setBackground(cardBg()); card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(tv(L("Write a number (Bangla or English digits)", "সংখ্যা লিখুন (বাংলা বা ইংরেজি অঙ্কে)"), 14, SUB, true));
        EditText in = toolInput(L("Example: 1250 or ১২৫০", "উদাহরণ: ১২৫০ বা 1250"), numInput, false);
        LinearLayout.LayoutParams ip = lp(-1, -2); ip.topMargin = dp(10); card.addView(in, ip);
        TextView out = resultBox(""); LinearLayout.LayoutParams op = lp(-1, -2); op.topMargin = dp(14); card.addView(out, op);
        Runnable refresh = () -> {
            String en = Logic.toEnglishDigits(numInput).replace(",", "").trim();
            if (en.isEmpty()) { out.setText(L("Result will show here.", "ফল এখানে দেখাবে।")); return; }
            try {
                long n = Long.parseLong(en);
                out.setText(L("English digits: ", "ইংরেজি অঙ্ক: ") + en
                        + L("\nBangla digits: ", "\nবাংলা অঙ্ক: ") + Logic.toBanglaDigits(en)
                        + L("\nIn words (English): ", "\nকথায় (ইংরেজি): ") + Logic.numberWordsEn(n)
                        + L("\nIn words (Bangla): ", "\nকথায় (বাংলা): ") + Logic.numberWordsBn(n));
            } catch (Exception e) { out.setText(L("Please write a whole number.", "পূর্ণ সংখ্যা লিখুন।")); }
        };
        onText(in, t -> { numInput = t; refresh.run(); });
        refresh.run();
        card.setLayoutParams(margins(lp(-1, -2), 16, 6, 16, 16));
        c.addView(card);
        return c;
    }
    private View toolPercent() {
        LinearLayout c = toolShell(L("Percentage count", "শতকরা হিসাব"));
        LinearLayout card = col(); card.setBackground(cardBg()); card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(tv(L("First number", "প্রথম সংখ্যা"), 14, SUB, true));
        EditText a = toolInput(L("Example: 25", "উদাহরণ: ২৫"), pctA, true);
        LinearLayout.LayoutParams ap = lp(-1, -2); ap.topMargin = dp(8); card.addView(a, ap);
        TextView lb = tv(L("Second number", "দ্বিতীয় সংখ্যা"), 14, SUB, true); lb.setPadding(0, dp(14), 0, 0); card.addView(lb);
        EditText b = toolInput(L("Example: 200", "উদাহরণ: ২০০"), pctB, true);
        LinearLayout.LayoutParams bp = lp(-1, -2); bp.topMargin = dp(8); card.addView(b, bp);
        TextView out = resultBox(""); LinearLayout.LayoutParams op = lp(-1, -2); op.topMargin = dp(14); card.addView(out, op);
        Runnable refresh = () -> {
            double x = Logic.parseNumber(pctA), y = Logic.parseNumber(pctB);
            if (Double.isNaN(x) || Double.isNaN(y)) { out.setText(L("Write both numbers.", "দুটি সংখ্যাই লিখুন।")); return; }
            out.setText(num(x) + L("% of ", "% এর মান ") + num(y) + " = " + num(Logic.percentOf(x, y))
                    + "\n" + num(x) + L(" is ", " হলো ") + num(y) + L(" of ", " এর ") + num(Logic.whatPercent(x, y)) + "%"
                    + L("\nChange from ", "\n") + num(x) + L(" to ", " থেকে ") + num(y) + L(": ", " পরিবর্তন: ")
                    + num(Logic.percentChange(x, y)) + "%");
        };
        onText(a, t -> { pctA = t; refresh.run(); });
        onText(b, t -> { pctB = t; refresh.run(); });
        refresh.run();
        card.setLayoutParams(margins(lp(-1, -2), 16, 6, 16, 16));
        c.addView(card);
        return c;
    }
    private View toolTable() {
        LinearLayout c = toolShell(L("Multiplication table", "নামতা"));
        LinearLayout card = col(); card.setBackground(cardBg()); card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(tv(L("Which number's table?", "কোন সংখ্যার নামতা?"), 14, SUB, true));
        EditText in = toolInput(L("Example: 7", "উদাহরণ: ৭"), tableInput, false);
        LinearLayout.LayoutParams ip = lp(-1, -2); ip.topMargin = dp(10); card.addView(in, ip);
        LinearLayout rows = col(); LinearLayout.LayoutParams rp = lp(-1, -2); rp.topMargin = dp(12);
        card.addView(rows, rp);
        Runnable refresh = () -> {
            rows.removeAllViews();
            double n = Logic.parseNumber(tableInput);
            if (Double.isNaN(n)) { rows.addView(tv(L("Write a number.", "সংখ্যা লিখুন।"), 15, SUB, false)); return; }
            for (int i = 1; i <= 20; i++) {
                TextView r = tv(num(n) + " × " + num(i) + " = " + num(n * i), 17, INK, i % 5 == 0);
                r.setPadding(dp(12), dp(8), dp(12), dp(8));
                if (i % 2 == 1) r.setBackground(rounded(0xFFF1F5F9, 10));
                rows.addView(r, lp(-1, -2));
            }
        };
        onText(in, t -> { tableInput = t; refresh.run(); });
        refresh.run();
        card.setLayoutParams(margins(lp(-1, -2), 16, 6, 16, 16));
        c.addView(card);
        return c;
    }
    private String[][] unitData() {
        // {categoryKey, unitKey, enLabel, bnLabel}
        switch (unitCat) {
            case 1: return new String[][]{{"weight","kg","Kilogram (kg)","কিলোগ্রাম"},{"weight","g","Gram (g)","গ্রাম"},{"weight","mg","Milligram (mg)","মিলিগ্রাম"},{"weight","tonne","Tonne","টন"},{"weight","mound","Mound (মন)","মন"},{"weight","seer","Seer (সের)","সের"},{"weight","pound","Pound (lb)","পাউন্ড"},{"weight","ounce","Ounce (oz)","আউন্স"}};
            case 2: return new String[][]{{"area","decimal","Decimal (শতাংশ)","শতাংশ (ডেসিমাল)"},{"area","katha","Katha (কাঠা)","কাঠা"},{"area","bigha","Bigha (বিঘা)","বিঘা"},{"area","acre","Acre (একর)","একর"},{"area","hectare","Hectare","হেক্টর"},{"area","sqft","Square foot","বর্গফুট"},{"area","sqm","Square metre","বর্গমিটার"},{"area","sqkm","Square km","বর্গকিমি"}};
            case 3: return new String[][]{{"volume","litre","Litre","লিটার"},{"volume","ml","Millilitre (ml)","মিলিলিটার"},{"volume","cubicm","Cubic metre","ঘনমিটার"},{"volume","gallon","Gallon","গ্যালন"}};
            case 4: return new String[][]{{"temp","C","Celsius (°C)","সেলসিয়াস (°C)"},{"temp","F","Fahrenheit (°F)","ফারেনহাইট (°F)"},{"temp","K","Kelvin (K)","কেলভিন (K)"}};
            default: return new String[][]{{"length","km","Kilometre (km)","কিলোমিটার"},{"length","m","Metre (m)","মিটার"},{"length","cm","Centimetre (cm)","সেন্টিমিটার"},{"length","mm","Millimetre (mm)","মিলিমিটার"},{"length","mile","Mile","মাইল"},{"length","yard","Yard (গজ)","গজ"},{"length","foot","Foot (ফুট)","ফুট"},{"length","inch","Inch (ইঞ্চি)","ইঞ্চি"}};
        }
    }
    private View toolUnit() {
        LinearLayout c = toolShell(L("Unit converter", "একক রূপান্তর"));
        String[] cats = {L("Length","দৈর্ঘ্য"), L("Weight","ওজন"), L("Area","ক্ষেত্রফল"), L("Volume","আয়তন"), L("Temperature","তাপমাত্রা")};
        LinearLayout chips = row(); chips.setPadding(dp(14), dp(4), dp(14), dp(8));
        for (int i = 0; i < cats.length; i++) {
            final int idx = i;
            TextView chip = tv(cats[i], 13, i == unitCat ? Color.WHITE : INK, i == unitCat);
            chip.setGravity(Gravity.CENTER); chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END); autoShrink(chip, 9, 13);
            chip.setBackground(rounded(i == unitCat ? BLUE : 0xFFEEF2F7, 14));
            chip.setPadding(dp(4), dp(10), dp(4), dp(10));
            chip.setOnClickListener(v -> { unitCat = idx; unitFrom = 0; unitTo = 1; showContent(false); });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
            cp.setMargins(dp(3), 0, dp(3), 0); chips.addView(chip, cp);
        }
        c.addView(chips);
        String[][] units = unitData();
        if (unitFrom >= units.length) unitFrom = 0;
        if (unitTo >= units.length) unitTo = Math.min(1, units.length - 1);
        LinearLayout card = col(); card.setBackground(cardBg()); card.setPadding(dp(16), dp(16), dp(16), dp(16));
        EditText in = toolInput(L("Value", "মান"), unitInput, true);
        card.addView(in, lp(-1, -2));
        TextView out = resultBox(""); LinearLayout.LayoutParams op = lp(-1, -2); op.topMargin = dp(14);
        Runnable refresh = () -> {
            double v = Logic.parseNumber(unitInput);
            String[][] u = unitData();
            double r = Logic.convertUnit(u[0][0], v, u[unitFrom][1], u[unitTo][1]);
            out.setText(Double.isNaN(v) ? L("Write a value.", "মান লিখুন।")
                    : num(v) + " " + (bnLang() ? u[unitFrom][3] : u[unitFrom][2])
                      + " = " + num(r) + " " + (bnLang() ? u[unitTo][3] : u[unitTo][2]));
        };
        // From / swap / To selectors (tap cycles unit, long list stays simple)
        LinearLayout sel = row(); sel.setGravity(Gravity.CENTER_VERTICAL);
        Button fromBtn = pill(bnLang() ? units[unitFrom][3] : units[unitFrom][2], false, BLUE);
        fromBtn.setTextColor(INK); fromBtn.setSingleLine(true); autoShrink(fromBtn, 10, 14);
        Button swap = pill("⇄", true, BLUE); swap.setTextSize(18);
        Button toBtn = pill(bnLang() ? units[unitTo][3] : units[unitTo][2], false, BLUE);
        toBtn.setTextColor(INK); toBtn.setSingleLine(true); autoShrink(toBtn, 10, 14);
        fromBtn.setOnClickListener(v -> unitPick(true));
        toBtn.setOnClickListener(v -> unitPick(false));
        swap.setOnClickListener(v -> { int t = unitFrom; unitFrom = unitTo; unitTo = t; showContent(false); });
        sel.addView(fromBtn, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams swp = lp(dp(52), dp(52)); swp.setMargins(dp(8), 0, dp(8), 0);
        sel.addView(swap, swp);
        sel.addView(toBtn, new LinearLayout.LayoutParams(0, dp(52), 1f));
        LinearLayout.LayoutParams sep = lp(-1, -2); sep.topMargin = dp(12);
        card.addView(sel, sep);
        card.addView(out, op);
        onText(in, t -> { unitInput = t; refresh.run(); });
        refresh.run();
        card.setLayoutParams(margins(lp(-1, -2), 16, 6, 16, 16));
        c.addView(card);
        return c;
    }
    private void unitPick(boolean from) {
        String[][] units = unitData();
        String[] labels = new String[units.length];
        for (int i = 0; i < units.length; i++) labels[i] = bnLang() ? units[i][3] : units[i][2];
        new AlertDialog.Builder(this)
                .setTitle(from ? L("From unit", "যে একক থেকে") : L("To unit", "যে এককে"))
                .setItems(labels, (d, i) -> { if (from) unitFrom = i; else unitTo = i; showContent(false); })
                .setNegativeButton(L("Cancel", "বাতিল"), null).show();
    }

    // ---------- Bookmarks / Notes / Highlights ----------
    private static final class Mark {
        Logic.Book book; int page; boolean bookmark, highlight; String note = ""; int voiceSec = -1;
    }
    private List<Mark> collectMarks() {
        Map<String, Mark> map = new java.util.LinkedHashMap<>();
        Map<String, Logic.Book> byId = new java.util.HashMap<>();
        for (Logic.Book b : catalog) byId.put(b.id(), b);
        for (Logic.Book b : catalog)
            for (int p : Logic.parseBookmarks(spStr("bm:" + b.id(), ""))) {
                Mark m = new Mark(); m.book = b; m.page = p; m.bookmark = true;
                map.put(b.id() + "@" + p, m);
            }
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            String k = e.getKey();
            boolean isNote = k.startsWith("note:"), isHl = k.startsWith("hl:");
            boolean isVoice = k.startsWith("voice:");
            if (!isNote && !isHl && !isVoice) continue;
            String rest = k.substring(isNote ? 5 : isVoice ? 6 : 3);
            int at = rest.lastIndexOf(':');
            if (at < 0) continue;
            Logic.Book b = byId.get(rest.substring(0, at));
            if (b == null) continue;
            int p;
            try { p = Integer.parseInt(rest.substring(at + 1)); } catch (Exception ex) { continue; }
            Mark m = map.get(b.id() + "@" + p);
            if (m == null) { m = new Mark(); m.book = b; m.page = p; map.put(b.id() + "@" + p, m); }
            if (isNote) m.note = String.valueOf(e.getValue());
            else if (isVoice) m.voiceSec = Logic.asInt(
                    String.valueOf(e.getValue()).split("\\|")[0], 0);
            else m.highlight = true;
        }
        List<Mark> out = new ArrayList<>(map.values());
        Collections.sort(out, (a, b) -> a.book.cls != b.book.cls
                ? a.book.cls - b.book.cls : a.page - b.page);
        return out;
    }
    private View bookmarks() {
        LinearLayout c = col();
        c.addView(pageTitle(L("Bookmarks", "বুকমার্ক")));
        EditText search = searchBox(L("Search bookmarks & notes…","বুকমার্ক ও নোট খুঁজুন…"));
        search.setLayoutParams(margins(lp(-1, -2), 18, 2, 18, 8));
        c.addView(search);
        c.addView(tabRow(new String[]{L("All Bookmarks","সব বুকমার্ক"), L("Pages","পৃষ্ঠা"),
                L("Notes","নোট"), L("Highlights","হাইলাইট")},
                bookmarkTab, i -> { bookmarkTab = i; showContent(false); }));
        List<Mark> marks = new ArrayList<>();
        for (Mark m : collectMarks()) {
            if (!Logic.matches(m.book, query)
                    && !m.note.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) continue;
            if (bookmarkTab == 1 && !m.bookmark) continue;
            if (bookmarkTab == 2 && m.note.isEmpty() && m.voiceSec < 0) continue;
            if (bookmarkTab == 3 && !m.highlight) continue;
            marks.add(m);
        }
        if (marks.isEmpty()) c.addView(emptyText(
                "Nothing saved yet.\nIn a book, tap 🔖 to bookmark, 🖍 to highlight,\n📝 to write a note."));
        for (Mark m : marks) c.addView(markCard(m));
        View pad = new View(this); pad.setLayoutParams(lp(-1, dp(16)));
        c.addView(pad);
        return c;
    }
    private View markCard(Mark m) {
        LinearLayout card = row();
        card.setBackground(cardBg());
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.addView(cover(m.book, 58, 78));
        LinearLayout mid = col(); mid.setPadding(dp(14), 0, 0, 0);
        String kind = m.voiceSec >= 0 ? L("🎤 Voice Note","🎤 ভয়েস নোট")
                : !m.note.isEmpty() && m.highlight ? "Bookmarked Highlight & Note"
                : !m.note.isEmpty() ? "Saved Note / Bookmark"
                : m.highlight ? "Highlighted Page" : "Bookmarked Page";
        mid.addView(tv(kind, 12.5f, SUB, false));
        mid.addView(oneLineTitle(m.book.subject + " • Page " + (m.page + 1), 16, INK));
        mid.addView(tv("Class " + m.book.cls + " • NCTB"
                + (m.book.version.equals("bn") ? " • বাংলা" : " • English"), 12.5f, SUB, false));
        if (!m.note.isEmpty()) {
            TextView n = tv("Saved note: " + m.note, 13.5f, 0xFF374151, false);
            n.setPadding(0, dp(6), 0, 0);
            mid.addView(n);
        }
        if (m.voiceSec >= 0) {
            TextView n = tv(L("🎤 Voice note • ","🎤 ভয়েস নোট • ")
                    + Logic.formatDuration(m.voiceSec), 13.5f, 0xFF374151, false);
            n.setPadding(0, dp(6), 0, 0);
            mid.addView(n);
        } else if (m.highlight) {
            TextView n = tv("🖍 Highlighted on this page", 13.5f, 0xFF374151, false);
            n.setPadding(0, dp(6), 0, 0);
            mid.addView(n);
        }
        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(10), 0, 0);
        TextView hint = tv("Long-press for options", 12, SUB, false);
        hint.setSingleLine(true); autoShrink(hint, 10, 12);
        actions.addView(hint, new LinearLayout.LayoutParams(0, -2, 1f));
        if (m.voiceSec >= 0) {
            Button play = pill("▶", false, BLUE);
            play.setContentDescription(L("Play voice note","ভয়েস নোট শুনুন"));
            play.setOnClickListener(v -> toggleVoicePlay(m, play));
            LinearLayout.LayoutParams playLp = lp(dp(52), dp(42));
            playLp.leftMargin = dp(8);
            actions.addView(play, playLp);
        }
        Button open = pill("Open Page  ↗", true, BLUE);
        open.setSingleLine(true); autoShrink(open, 11, 14);
        open.setPadding(dp(6), dp(6), dp(6), dp(6));
        open.setOnClickListener(v -> { pendingPage = m.page; openOrDownload(m.book); });
        LinearLayout.LayoutParams openLp = lp(dp(124), dp(42));
        openLp.leftMargin = dp(8);
        actions.addView(open, openLp);
        mid.addView(actions);
        card.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        attachLongPress(card, m.book, m);
        card.setLayoutParams(margins(lp(-1, -2), 18, 6, 18, 6));
        return card;
    }
    private void removeMark(Mark m) {
        new AlertDialog.Builder(this)
                .setTitle("Remove this saved page?")
                .setMessage(m.book.subject + " • Page " + (m.page + 1)
                        + "\nBookmark, note and highlights on this page will be removed.")
                .setPositiveButton("Remove", (d, i) -> {
                    SharedPreferences.Editor e = prefs.edit();
                    TreeSet<Integer> set = Logic.parseBookmarks(spStr("bm:" + m.book.id(), ""));
                    set.remove(m.page);
                    StringBuilder sb = new StringBuilder();
                    for (int p : set) { if (sb.length() > 0) sb.append(','); sb.append(p); }
                    e.putString("bm:" + m.book.id(), sb.toString());
                    e.remove("note:" + m.book.id() + ":" + m.page);
                    e.remove("hl:" + m.book.id() + ":" + m.page);
                    e.remove("voice:" + m.book.id() + ":" + m.page);
                    try { new File(new File(getFilesDir(), "voice"),
                            Logic.voiceFileName(m.book.id(), m.page)).delete(); }
                    catch (Exception ignored) {}
                    e.apply(); showContent(false);
                })
                .setNegativeButton("Cancel", null).show();
    }

    // ---------- Profile ----------
    private View profile() {
        LinearLayout c = col();
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(20), dp(16), dp(12), dp(4));
        head.addView(tv(L("Profile","প্রোফাইল"), 26, INK, true), new LinearLayout.LayoutParams(0, -2, 1f));
        OutlineIcon gear = new OutlineIcon(this, "gear", BLUE);
        gear.setContentDescription(L("App Preferences","অ্যাপ সেটিংস"));
        gear.setOnClickListener(v -> preferencesDialog());
        head.addView(gear, lp(dp(40), dp(40)));
        c.addView(head);

        LinearLayout card = col();
        card.setBackground(cardBg());
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(18), dp(20), dp(18), dp(18));
        ImageView profileAv = avatarView(92);
        profileAv.setOnClickListener(v -> photoOptions());
        card.addView(profileAv);
        TextView tapHint = tv(L("📷 Tap photo to change","📷 ছবি বদলাতে ট্যাপ করুন"), 12, BLUE, true);
        tapHint.setPadding(0, dp(6), 0, 0);
        tapHint.setOnClickListener(v -> photoOptions());
        card.addView(tapHint);
        String name = spStr("name", "").trim();
        TextView nm = tv(name.isEmpty() ? L("Student","শিক্ষার্থী") : name, 23, INK, true);
        nm.setPadding(0, dp(10), 0, dp(2));
        card.addView(nm);
        int age = spInt("age", 0);
        card.addView(tv(classText(cls()) + " • "
                + "বাংলা সংস্করণ"
                + (age > 0 ? " • " + L("Age ", "বয়স ") + age : "")
                + " • " + (girl() ? L("Girl", "মেয়ে") : L("Boy", "ছেলে")), 14, SUB, false));
        Button edit = pill(L("Edit Profile","প্রোফাইল সম্পাদনা"), false, BLUE);
        edit.setSingleLine(true); autoShrink(edit, 11, 14);
        edit.setTextColor(BLUE);
        edit.setOnClickListener(v -> editProfile());
        LinearLayout.LayoutParams ep = lp(dp(150), dp(44)); ep.topMargin = dp(12);
        card.addView(edit, ep);
        card.setLayoutParams(margins(lp(-1, -2), 18, 10, 18, 12));
        c.addView(card);

        // real stats — v1.5.3 Study Time = today, tap for day breakdown
        migrateStudyDays();
        long studySec = spLong("studyDay:" + todayEpochDay(), 0);
        int opened = 0, dl = 0, pctSum = 0, pctN = 0;
        for (Logic.Book b : catalog) {
            if (Logic.isClass10Twin(b)) continue;
            if (spLong("opened:" + b.id(), 0) > 0) opened++;
            if (have(b)) dl++;
            int p = progress(b);
            if (p >= 0 && spLong("opened:" + b.id(), 0) > 0) { pctSum += p; pctN++; }
        }
        int avg = pctN == 0 ? 0 : pctSum / pctN;
        LinearLayout stats = row();
        stats.setPadding(dp(14), 0, dp(14), dp(6));
        View studyCard = statCard("🕐", Logic.formatStudy(studySec), L("Study Time","পড়ার সময়"));
        studyCard.setOnClickListener(v -> studyDaysDialog());
        stats.addView(studyCard);
        stats.addView(statCard("📖", String.valueOf(opened), L("Books Read","পড়া বই")));
        stats.addView(statCard("🏆", avg + "%", L("Avg. Progress","গড় অগ্রগতি")));
        c.addView(stats);

        TextView sec = tv(L("My Learning Progress","আমার শেখার অগ্রগতি"), 19, INK, true);
        sec.setPadding(dp(20), dp(14), dp(20), dp(8));
        c.addView(sec);
        LinearLayout prog = col();
        prog.setBackground(cardBg());
        prog.setPadding(dp(18), dp(16), dp(18), dp(16));
        List<Logic.Book> classBooks = Logic.filter(catalog, Logic.canonicalClass(cls()), ver());
        int started = 0, classPct = 0;
        for (Logic.Book b : classBooks) {
            if (spLong("opened:" + b.id(), 0) > 0) {
                started++;
                int p = progress(b); if (p > 0) classPct += p;
            }
        }
        int syllabus = classBooks.isEmpty() ? 0 : classPct / classBooks.size();
        prog.addView(tv(classText(cls()) + L(" Syllabus Covered"," পাঠ্যক্রম শেষ"), 16, INK, true));
        ProgressBar bar = progressBar(syllabus, BLUE);
        LinearLayout.LayoutParams bp = lp(-1, dp(12));
        bp.topMargin = dp(10); bp.bottomMargin = dp(6);
        prog.addView(bar, bp);
        prog.addView(tv(syllabus + "% Completed (" + started + " of "
                + classBooks.size() + " subjects started)", 13, SUB, false));
        View div = new View(this); div.setBackgroundColor(0xFFE5E7EB);
        LinearLayout.LayoutParams dp2 = lp(-1, dp(1));
        dp2.topMargin = dp(14); dp2.bottomMargin = dp(14);
        prog.addView(div, dp2);
        LinearLayout goalHead = row();
        goalHead.setGravity(Gravity.CENTER_VERTICAL);
        goalHead.addView(tv(L("Daily Study Goal","দৈনিক পড়ার লক্ষ্য"), 16, INK, true),
                new LinearLayout.LayoutParams(0, -2, 1f));
        goalHead.addView(tv(L("✎ Set","✎ ঠিক করুন"), 13.5f, BLUE, true));
        goalHead.setOnClickListener(v -> goalDialog());
        prog.addView(goalHead);
        long today = todayEpochDay();
        long todaySec = spLong("studyDay:" + today, 0);
        Set<Long> days = new HashSet<>();
        for (String s : spSet("studyDays"))
            try { days.add(Long.parseLong(s)); } catch (Exception ignored) {}
        int streak = Logic.streak(days, today);
        LinearLayout goal = row();
        goal.setGravity(Gravity.CENTER_VERTICAL);
        goal.setPadding(0, dp(8), 0, 0);
        TextView goalText = tv("◐  " + (todaySec / 60) + " / " + dailyGoalMin()
                + L(" mins today", " মিনিট আজ")
                + " (" + Logic.goalPercent(todaySec, dailyGoalMin()) + "%)", 14, 0xFF374151, false);
        goalText.setSingleLine(true); autoShrink(goalText, 11, 14);
        goal.addView(goalText, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView streakText = tv(streak > 0
                ? streak + L("-Day Streak! 🔥", " দিনের ধারা! 🔥")
                : L("Start your streak today 🌱", "আজই ধারা শুরু করুন 🌱"), 14, 0xFFEA580C, true);
        streakText.setSingleLine(true); autoShrink(streakText, 11, 14);
        goal.addView(streakText);
        goal.setOnClickListener(v -> goalDialog());
        prog.addView(goal);
        ProgressBar goalBar = progressBar(Logic.goalPercent(todaySec, dailyGoalMin()), 0xFF059669);
        LinearLayout.LayoutParams gb = lp(-1, dp(10)); gb.topMargin = dp(8);
        prog.addView(goalBar, gb);
        prog.setLayoutParams(margins(lp(-1, -2), 18, 0, 18, 14));
        c.addView(prog);

        LinearLayout menu = col();
        menu.setBackground(cardBg());
        menu.setPadding(dp(6), dp(6), dp(6), dp(6));
        menu.addView(menuRow("download", L("My Downloaded Textbooks","আমার ডাউনলোড করা বই"), dl + L(" PDFs saved offline"," PDF অফলাইনে আছে"),
                v -> selectTab(3)));
        menu.addView(menuRow("bookmark", L("Bookmarks & Notes","বুকমার্ক ও নোট"), collectMarks().size() + L(" saved pages"," সংরক্ষিত পৃষ্ঠা"),
                v -> selectTab(2)));
        menu.addView(menuRow("gear", L("App Preferences","অ্যাপ সেটিংস"), L("Language, night mode, page fit, class & version","ভাষা, রাতের মোড, পৃষ্ঠা, শ্রেণি ও সংস্করণ"),
                v -> preferencesDialog()));
        menu.addView(menuRow("calendar", L("Check for 2027 books","২০২৭ বই খুঁজুন"),
                prefs.getBoolean("y2027found", false)
                        ? "2027 list found on NCTB — tap to open"
                        : "Class 1–5 Bangla 2027 in app • tap to check NCTB",
                v -> maybeCheck2027(true)));
        menu.addView(menuRow("download", L("Update book list","বইয়ের তালিকা আপডেট করুন"),
                L("Book list v","বইয়ের তালিকা v") + catalogVersion
                        + (catalogDate.isEmpty() ? "" : " • " + catalogDate)
                        + L(" • tap to check"," • চাপ দিয়ে খুঁজুন"),
                v -> maybeCheckRemoteCatalog(true)));
        menu.addView(menuRow("reset", L("Check for update","আপডেট খুঁজুন"),
                L("Version ","সংস্করণ ") + VERSION + L(" • via GitHub releases"," • GitHub রিলিজ থেকে"),
                v -> checkForUpdate()));
        menu.addView(menuRow("info", L("About পাঠ্য বই","পাঠ্য বই সম্পর্কে"), L("Version ","সংস্করণ ") + VERSION + L(" • No ads"," • বিজ্ঞাপন নেই"),
                v -> aboutDialog()));
        menu.setLayoutParams(margins(lp(-1, -2), 18, 0, 18, 20));
        c.addView(menu);
        return c;
    }

    // ---------- v1.5.3 day-based study time + daily goal ----------
    private long todayEpochDay() {
        long now = System.currentTimeMillis();
        return Logic.localEpochDay(now, java.util.TimeZone.getDefault().getOffset(now));
    }
    private void migrateStudyDays() {
        if (prefs.getBoolean("studyMigrated153", false)) return;
        long total = spLong("studyTotalSec", 0);
        Set<String> days = spSet("studyDays");
        SharedPreferences.Editor e = prefs.edit().putBoolean("studyMigrated153", true);
        if (days.isEmpty() && total > 0) { // existing total counts as today
            long today = todayEpochDay();
            e.putLong("studyDay:" + today, total)
             .putStringSet("studyDays", new HashSet<>(java.util.Collections.singletonList(String.valueOf(today))));
        }
        e.apply();
    }
    private int dailyGoalMin() { return Logic.validGoalMin(spInt("dailyGoalMin", 60)); }
    private String minsText(long sec) {
        long m = sec / 60;
        if (m < 60) return m + L(" mins", " মিনিট");
        return (m / 60) + L("h ", "ঘ ") + (m % 60) + L("m", "মি");
    }
    private void goalDialog() {
        final int cur = dailyGoalMin();
        String[] items = new String[Logic.GOAL_OPTIONS.length + 1];
        for (int i = 0; i < Logic.GOAL_OPTIONS.length; i++)
            items[i] = (Logic.GOAL_OPTIONS[i] == cur ? "● " : "○ ")
                    + Logic.GOAL_OPTIONS[i] + L(" minutes", " মিনিট");
        items[items.length - 1] = L("Custom…", "নিজের মতো…");
        new AlertDialog.Builder(this)
                .setTitle(L("Daily study goal", "দৈনিক পড়ার লক্ষ্য"))
                .setItems(items, (d, i) -> {
                    if (i < Logic.GOAL_OPTIONS.length) {
                        prefs.edit().putInt("dailyGoalMin", Logic.GOAL_OPTIONS[i]).apply();
                        showContent(false);
                    } else {
                        EditText in = new EditText(this);
                        in.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                        in.setHint(L("Minutes per day (5–600)", "প্রতিদিন মিনিট (৫–৬০০)")); in.setTextColor(INK); in.setHintTextColor(SUB);
                        in.setText(String.valueOf(cur)); in.setSelection(in.getText().length());
                        new AlertDialog.Builder(this)
                                .setTitle(L("Custom daily goal", "নিজের দৈনিক লক্ষ্য"))
                                .setView(in)
                                .setPositiveButton(L("Save", "সংরক্ষণ"), (d2, j) -> {
                                    try {
                                        int m = Logic.validGoalMin(Integer.parseInt(
                                                in.getText().toString().trim()));
                                        prefs.edit().putInt("dailyGoalMin", m).apply();
                                    } catch (Exception ignored) {}
                                    showContent(false);
                                })
                                .setNegativeButton(L("Cancel", "বাতিল"), null).show();
                    }
                })
                .setNegativeButton(L("Cancel", "বাতিল"), null).show();
    }
    private void studyDaysDialog() {
        migrateStudyDays();
        long today = todayEpochDay();
        long[] days = Logic.last7Days(today);
        long max = 1, total7 = 0;
        long[] secs = new long[7];
        for (int i = 0; i < 7; i++) {
            secs[i] = spLong("studyDay:" + days[i], 0);
            max = Math.max(max, secs[i]); total7 += secs[i];
        }
        LinearLayout box = col();
        box.setPadding(dp(22), dp(8), dp(22), dp(4));
        box.addView(tv(L("Today: ", "আজ: ") + minsText(secs[6])
                + "  •  " + L("Goal ", "লক্ষ্য ") + dailyGoalMin() + L(" mins", " মিনিট")
                + " (" + Logic.goalPercent(secs[6], dailyGoalMin()) + "%)", 15, INK, true));
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat(
                bnLang() ? "EEE d MMM" : "EEE d MMM", bnLang() ? new Locale("bn") : Locale.ENGLISH);
        for (int i = 6; i >= 0; i--) {
            LinearLayout r = row();
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(7), 0, dp(7));
            String label = i == 6 ? L("Today", "আজ")
                    : i == 5 ? L("Yesterday", "গতকাল")
                    : fmt.format(new java.util.Date(days[i] * 86400000L
                            - java.util.TimeZone.getDefault().getOffset(days[i] * 86400000L)));
            TextView lab = tv(label, 13, INK, i == 6);
            lab.setSingleLine(true); autoShrink(lab, 10, 13);
            r.addView(lab, new LinearLayout.LayoutParams(dp(92), -2));
            FrameLayout track = new FrameLayout(this);
            track.setBackground(rounded(0xFFDBEAFE, 6));
            View fill = new View(this);
            fill.setBackground(rounded(i == 6 ? BLUE : 0xFF93C5FD, 6));
            final float frac = secs[i] / (float) max; final long secI = secs[i];
            track.post(() -> fill.setLayoutParams(new FrameLayout.LayoutParams(
                    Math.max(secI > 0 ? dp(6) : 0, (int) (track.getWidth() * frac)), -1)));
            track.addView(fill, new FrameLayout.LayoutParams(0, -1));
            r.addView(track, new LinearLayout.LayoutParams(0, dp(14), 1f));
            TextView val = tv(minsText(secs[i]), 13, SUB, i == 6);
            val.setGravity(Gravity.END); val.setSingleLine(true); autoShrink(val, 10, 13);
            r.addView(val, new LinearLayout.LayoutParams(dp(74), -2));
            box.addView(r);
        }
        TextView tot = tv(L("Last 7 days: ", "শেষ ৭ দিন: ") + minsText(total7)
                + "  •  " + L("All time: ", "সব মিলিয়ে: ") + minsText(spLong("studyTotalSec", 0)),
                13.5f, SUB, false);
        tot.setPadding(0, dp(10), 0, dp(2));
        box.addView(tot);
        ScrollView sc = new ScrollView(this); sc.addView(box);
        new AlertDialog.Builder(this)
                .setTitle(L("Study time by day", "দিন অনুযায়ী পড়ার সময়"))
                .setView(sc)
                .setPositiveButton(L("Set daily goal", "দৈনিক লক্ষ্য ঠিক করুন"), (d, i) -> goalDialog())
                .setNegativeButton(L("Close", "বন্ধ করুন"), null).show();
    }
    private View statCard(String icon, String value, String label) {
        LinearLayout card = col();
        card.setBackground(cardBg());
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(8), dp(14), dp(8), dp(14));
        TextView val = tv(icon + "  " + value, 17, INK, true);
        val.setSingleLine(true); autoShrink(val, 12, 17); val.setGravity(Gravity.CENTER);
        card.addView(val);
        TextView lab = tv(label, 12, SUB, false);
        lab.setSingleLine(true); lab.setEllipsize(TextUtils.TruncateAt.END);
        autoShrink(lab, 9, 12); lab.setGravity(Gravity.CENTER);
        card.addView(lab);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        card.setLayoutParams(p);
        return card;
    }
    private View menuRow(String icon, String title, String sub, View.OnClickListener click) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(13), dp(10), dp(13));
        r.addView(new OutlineIcon(this, icon, BLUE), lp(dp(26), dp(26)));
        LinearLayout mid = col(); mid.setPadding(dp(14), 0, 0, 0);
        TextView mt = tv(title, 15.5f, INK, false);
        mt.setSingleLine(true); mt.setEllipsize(TextUtils.TruncateAt.END); autoShrink(mt, 12, 15);
        mid.addView(mt);
        TextView ms = tv(sub, 12.5f, SUB, false);
        ms.setSingleLine(true); ms.setEllipsize(TextUtils.TruncateAt.END); autoShrink(ms, 10, 12);
        mid.addView(ms);
        r.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(tv("›", 22, SUB, false));
        r.setOnClickListener(click);
        return r;
    }
    // v1.6 Edit Profile redesign (reference 6892): clean card, boy/girl
    // circles with blue ring + check badge, rounded inputs, class chips
    // 4-per-row so Class 10/11/12 always fit, outline photo button.
    private final class ProfileForm {
        View view; EditText nameIn, ageIn;
        final String[] gender = {"boy"};
        final int[] pickedClass = {1};
        final String[] version = {"bn"};
        int ageOrError() {
            String t = ageIn.getText().toString().trim();
            int age = t.isEmpty() ? 0 : Logic.parseAge(t);
            if (age < 0) ageIn.setError(L("Enter age 3–100", "বয়স ৩–১০০ দিন"));
            return age;
        }
    }
    private EditText profileInput(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setTextSize(16); e.setTextColor(INK);
        e.setSingleLine(true);
        GradientDrawable g = rounded(0xFFF8FAFC, 14);
        g.setStroke(dp(1), 0xFFE2E8F0);
        e.setBackground(g);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        return e;
    }
    private ProfileForm buildProfileForm(boolean withVersion) {
        ProfileForm f = new ProfileForm();
        f.gender[0] = girl() ? "girl" : "boy";
        f.pickedClass[0] = cls() >= 1 ? cls() : 1;
        f.version[0] = "bn";
        LinearLayout box = col();
        f.view = box;
        box.addView(tv(L("Name", "নাম"), 13, SUB, true));
        f.nameIn = profileInput(L("Student name", "শিক্ষার্থীর নাম"));
        f.nameIn.setText(spStr("name", ""));
        LinearLayout.LayoutParams np = lp(-1, -2); np.topMargin = dp(6);
        box.addView(f.nameIn, np);
        TextView genderLabel = tv(L("Gender", "লিঙ্গ"), 13, SUB, true);
        genderLabel.setPadding(0, dp(16), 0, dp(4));
        box.addView(genderLabel);
        LinearLayout avatars = row();
        avatars.setGravity(Gravity.CENTER);
        String[] genders = {"boy", "girl"};
        final FrameLayout[] rings = new FrameLayout[2];
        final TextView[] checks = new TextView[2];
        final TextView[] genderTexts = new TextView[2];
        for (int gi = 0; gi < 2; gi++) {
            final String a = genders[gi];
            LinearLayout cell = col();
            cell.setGravity(Gravity.CENTER);
            FrameLayout ring = new FrameLayout(this);
            rings[gi] = ring;
            ImageView img = new ImageView(this);
            Bitmap bm = assetBitmap("avatar_" + a + ".jpg");
            if (bm != null) img.setImageBitmap(bm);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setClipToOutline(true);
            img.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
            });
            FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(80), dp(80));
            ip.gravity = Gravity.CENTER;
            ring.addView(img, ip);
            TextView check = tv("✓", 13, Color.WHITE, true);
            check.setGravity(Gravity.CENTER);
            check.setBackground(rounded(BLUE, 12));
            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(24), dp(24));
            cp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            ring.addView(check, cp);
            checks[gi] = check;
            cell.addView(ring, lp(dp(92), dp(92)));
            TextView gt = tv(a.equals("boy") ? L("Boy", "ছেলে") : L("Girl", "মেয়ে"),
                    14, SUB, false);
            gt.setGravity(Gravity.CENTER);
            genderTexts[gi] = gt;
            cell.addView(gt, lp(-1, -2));
            cell.setPadding(dp(16), dp(4), dp(16), dp(4));
            cell.setOnClickListener(v -> {
                f.gender[0] = a;
                paintGenderChoice(rings, checks, genderTexts, genders, a);
            });
            avatars.addView(cell);
        }
        paintGenderChoice(rings, checks, genderTexts, genders, f.gender[0]);
        box.addView(avatars);
        TextView ageLabel = tv(L("Age", "বয়স"), 13, SUB, true);
        ageLabel.setPadding(0, dp(14), 0, dp(6));
        box.addView(ageLabel);
        f.ageIn = profileInput(L("Age in years (3–100)", "বয়স বছর (৩–১০০)"));
        f.ageIn.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        int savedAge = spInt("age", 0);
        if (savedAge > 0) f.ageIn.setText(String.valueOf(savedAge));
        box.addView(f.ageIn, lp(-1, -2));
        TextView classLabel = tv(L("Class", "শ্রেণি"), 13, SUB, true);
        classLabel.setPadding(0, dp(16), 0, dp(6));
        box.addView(classLabel);
        final TextView[] chips = new TextView[12];
        for (int r = 0; r < 3; r++) {
            LinearLayout line = row();
            for (int i = 1; i <= 4; i++) {
                final int cl = r * 4 + i;
                TextView chip = tv(classText(cl), 13, INK, false);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                autoShrink(chip, 10, 13);
                chips[cl - 1] = chip;
                chip.setOnClickListener(v -> {
                    f.pickedClass[0] = cl;
                    paintClassChips(chips, cl);
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(42), 1f);
                p.setMargins(dp(3), dp(3), dp(3), dp(3));
                line.addView(chip, p);
            }
            box.addView(line);
        }
        paintClassChips(chips, f.pickedClass[0]);
        return f;
    }
    private void paintGenderChoice(FrameLayout[] rings, TextView[] checks,
                                   TextView[] texts, String[] genders, String sel) {
        for (int k = 0; k < 2; k++) {
            boolean s2 = genders[k].equals(sel);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.TRANSPARENT);
            ring.setStroke(dp(s2 ? 3 : 1), s2 ? BLUE : 0xFFE5E7EB);
            rings[k].setBackground(ring);
            checks[k].setVisibility(s2 ? View.VISIBLE : View.INVISIBLE);
            texts[k].setText((s2 ? "● " : "○ ")
                    + (genders[k].equals("boy") ? L("Boy", "ছেলে") : L("Girl", "মেয়ে")));
            texts[k].setTextColor(s2 ? BLUE : SUB);
            texts[k].setTypeface(s2 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }
    private void paintClassChips(TextView[] chips, int sel) {
        for (int i = 0; i < 12; i++) {
            boolean s2 = i + 1 == sel;
            chips[i].setTextColor(s2 ? Color.WHITE : INK);
            chips[i].setTypeface(s2 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            chips[i].setBackground(rounded(s2 ? BLUE : 0xFFF1F5F9, 14));
        }
    }
    private void editProfile() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = col();
        box.setPadding(dp(22), dp(12), dp(22), dp(8));
        scroll.addView(box, new FrameLayout.LayoutParams(-1, -2));
        final ProfileForm form = buildProfileForm(false);
        box.addView(form.view);
        // outline photo button (reference 6892)
        Button choose = new Button(this);
        choose.setText(L("📷  CHOOSE PROFILE PHOTO", "📷  প্রোফাইল ছবি বেছে নিন"));
        choose.setTextSize(13.5f); choose.setTypeface(Typeface.DEFAULT_BOLD);
        choose.setTextColor(BLUE); choose.setSingleLine(true);
        autoShrink(choose, 10, 13);
        GradientDrawable og = rounded(Color.WHITE, 14);
        og.setStroke(dp(1), 0xFFBFDBFE);
        choose.setBackground(og);
        choose.setOnClickListener(v -> choosePhoto());
        LinearLayout.LayoutParams cp = lp(-1, dp(50)); cp.topMargin = dp(16);
        box.addView(choose, cp);
        if (profilePhotoFile().exists()) {
            Button remove = pill(L("Remove photo (use boy/girl art)", "ছবি সরান (ছেলে/মেয়ের ছবি ব্যবহার)"), false, BLUE);
            remove.setTextColor(0xFFDC2626);
            remove.setOnClickListener(v -> {
                profilePhotoFile().delete(); customPhotoBmp = null;
                showContent(false);
                Toast.makeText(this, L("Photo removed", "ছবি সরানো হয়েছে"), Toast.LENGTH_SHORT).show();
            });
            LinearLayout.LayoutParams rp2 = lp(-1, dp(44)); rp2.topMargin = dp(8);
            box.addView(remove, rp2);
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(L("Edit Profile", "প্রোফাইল সম্পাদনা")).setView(scroll)
                .setPositiveButton(L("Save", "সংরক্ষণ"), null)
                .setNegativeButton(L("Cancel", "বাতিল"), null).create();
        dialog.setOnShowListener(d -> {
            Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setTextColor(BLUE); save.setTypeface(Typeface.DEFAULT_BOLD);
            save.setOnClickListener(v -> {
                int age = form.ageOrError();
                if (age < 0) return;
                SharedPreferences.Editor e = prefs.edit()
                        .putString("name", form.nameIn.getText().toString().trim())
                        .putString("avatar", form.gender[0])
                        .putInt("class", form.pickedClass[0])
                        .putBoolean("setupDone", true);
                if (age > 0) e.putInt("age", age); else e.remove("age");
                e.apply();
                dialog.dismiss();
                show();
                Toast.makeText(this, L("Profile saved ✓", "প্রোফাইল সংরক্ষিত ✓"), Toast.LENGTH_SHORT).show();
            });
        });
        dialog.show();
    }
    private void photoOptions() {
        java.util.List<String> items = new ArrayList<>();
        items.add("📷  Choose photo from gallery");
        items.add("👦  Use boy art");
        items.add("👧  Use girl art");
        if (profilePhotoFile().exists()) items.add("🗑  Remove my photo");
        new AlertDialog.Builder(this).setTitle("Profile photo")
                .setItems(items.toArray(new String[0]), (d, i) -> {
                    if (i == 0) choosePhoto();
                    else if (i == 1 || i == 2) {
                        profilePhotoFile().delete(); customPhotoBmp = null;
                        prefs.edit().putString("avatar", i == 1 ? "boy" : "girl").apply();
                        showContent(false);
                    } else {
                        profilePhotoFile().delete(); customPhotoBmp = null;
                        showContent(false);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }
    /** System picker: no storage permission needed. */
    private void choosePhoto() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "Choose profile photo"), REQ_PHOTO);
        } catch (Exception e) {
            Toast.makeText(this, "No photo app found", Toast.LENGTH_SHORT).show();
        }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PHOTO || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        new Thread(() -> {
            boolean ok = saveProfilePhoto(uri);
            runOnUiThread(() -> {
                if (ok) {
                    customPhotoBmp = null;
                    show();
                    Toast.makeText(this, "Profile photo saved ✓", Toast.LENGTH_SHORT).show();
                } else Toast.makeText(this, "Could not use that photo", Toast.LENGTH_SHORT).show();
            });
        }).start();
    }
    /** Decode, honour EXIF rotation, centre-crop square, save app-private. */
    private boolean saveProfilePhoto(Uri uri) {
        try {
            int rotation = 0;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    int o = new ExifInterface(in).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                    if (o == ExifInterface.ORIENTATION_ROTATE_90) rotation = 90;
                    else if (o == ExifInterface.ORIENTATION_ROTATE_180) rotation = 180;
                    else if (o == ExifInterface.ORIENTATION_ROTATE_270) rotation = 270;
                }
            } catch (Exception ignored) {}
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            while (Math.min(bounds.outWidth, bounds.outHeight) / (o.inSampleSize * 2) >= 512)
                o.inSampleSize *= 2;
            Bitmap bmp;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, o);
            }
            if (bmp == null) return false;
            if (rotation != 0) {
                Matrix m = new Matrix(); m.postRotate(rotation);
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            }
            int side = Math.min(bmp.getWidth(), bmp.getHeight());
            Bitmap square = Bitmap.createBitmap(bmp,
                    (bmp.getWidth() - side) / 2, (bmp.getHeight() - side) / 2, side, side);
            Bitmap out = Bitmap.createScaledBitmap(square, 512, 512, true);
            try (FileOutputStream fos = new FileOutputStream(profilePhotoFile())) {
                out.compress(Bitmap.CompressFormat.JPEG, 88, fos);
            }
            return profilePhotoFile().length() > 0;
        } catch (Exception e) { return false; }
    }
    private void preferencesDialog() {
        // v1.5.4: custom rows, blue outline icons (reference 6886).
        boolean night = spBool("night", false);
        boolean fitW = spBool("fitWidth", true);
        String[][] rows = {
            {"globe", bnLang() ? "App language: বাংলা → English" : "App language: English → বাংলা"},
            {night ? "sun" : "moon", night ? L("Day mode in reader","রিডারে দিনের মোড")
                                           : L("Night mode in reader","রিডারে রাতের মোড")},
            {"fit", fitW ? L("Reader: fit whole page","রিডার: পুরো পৃষ্ঠা")
                         : L("Reader: fit width","রিডার: প্রস্থ অনুযায়ী")},
            {"swap", L("Change class","শ্রেণি বদলান")}};
        LinearLayout box = col();
        box.setPadding(dp(8), dp(6), dp(8), dp(6));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(L("App Preferences","অ্যাপ সেটিংস")).setView(box)
                .setNegativeButton(L("Close","বন্ধ করুন"), null).create();
        for (int i = 0; i < rows.length; i++) {
            final int idx = i;
            LinearLayout row = row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(13), dp(14), dp(13));
            row.addView(new OutlineIcon(this, rows[i][0], BLUE), lp(dp(27), dp(27)));
            TextView label = tv(rows[i][1], 16, INK, false);
            label.setPadding(dp(16), 0, 0, 0);
            label.setSingleLine(true); label.setEllipsize(TextUtils.TruncateAt.END);
            autoShrink(label, 12, 16);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (idx == 0) {
                    prefs.edit().putString("appLang", bnLang() ? "en" : "bn").apply();
                    show();
                    Toast.makeText(this, L("App language: English","অ্যাপের ভাষা: বাংলা"),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                else if (idx == 1) prefs.edit().putBoolean("night", !night).apply();
                else if (idx == 2) prefs.edit().putBoolean("fitWidth", !fitW).apply();
                else if (idx == 3) { prefs.edit().remove("class").apply(); homeClass = 0; homeCategory = ""; tab = 0; show(); return; }
                Toast.makeText(this, L("Saved ✓","সংরক্ষিত ✓"), Toast.LENGTH_SHORT).show();
            });
            box.addView(row);
            if (i < rows.length - 1) {
                View div = new View(this);
                div.setBackgroundColor(0xFFE5E7EB);
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, dp(1));
                dl.leftMargin = dp(57); dl.rightMargin = dp(8);
                box.addView(div, dl);
            }
        }
        dialog.show();
    }
    private void aboutDialog() {
        new AlertDialog.Builder(this)
                .setTitle("পাঠ্য বই • Textbook")
                .setMessage("Version " + VERSION + "\nClass 1–12 NCTB board books (Bangla version) and guides from nctbguide.com and talimit.net. "
                        + "No ads, no tracking.\n\n"
                        + "Independent app — not affiliated with NCTB. All books belong to the "
                        + "National Curriculum and Textbook Board (NCTB), Bangladesh, and are "
                        + "downloaded from the official NCTB source; guides from nctbguide.com and talimit.net. After download, books open offline.\n\n"
                        + "Book year: Class 1–5 Bangla version 2027, other classes 2026 "
                        + "until NCTB publishes their 2027 PDFs. The app checks NCTB daily.\n\n"
                        + "Built with Muse")
                .setPositiveButton("NCTB website", (d, i) -> {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://nctb.gov.bd"))); }
                    catch (Exception ignored) {}
                })
                .setNeutralButton(L("Check for update","আপডেট খুঁজুন"), (d, i) -> checkForUpdate())
                .setNegativeButton("Close", null).show();
    }
    // ---- v1.5 in-app update via GitHub releases (inactive until published) ----
    private MediaPlayer voicePlayer; private String voicePlayingKey = "";
    private void toggleVoicePlay(Mark m, Button btn) {
        String key = m.book.id() + "@" + m.page;
        try {
            if (voicePlayer != null && key.equals(voicePlayingKey)) {
                if (voicePlayer.isPlaying()) { voicePlayer.pause(); btn.setText("▶"); }
                else { voicePlayer.start(); btn.setText("⏸"); }
                return;
            }
            stopVoicePlayer();
            File f = new File(new File(getFilesDir(), "voice"),
                    Logic.voiceFileName(m.book.id(), m.page));
            if (!f.exists()) { Toast.makeText(this,
                    L("Voice note file missing","ভয়েস নোট ফাইল নেই"), Toast.LENGTH_SHORT).show(); return; }
            voicePlayer = new MediaPlayer();
            voicePlayer.setDataSource(f.getAbsolutePath());
            voicePlayer.setOnCompletionListener(mp -> { stopVoicePlayer(); btn.setText("▶"); });
            voicePlayer.prepare(); voicePlayer.start();
            voicePlayingKey = key; btn.setText("⏸");
        } catch (Exception e) { stopVoicePlayer(); }
    }
    private void stopVoicePlayer() {
        try { if (voicePlayer != null) { voicePlayer.stop(); voicePlayer.release(); } }
        catch (Exception ignored) {}
        voicePlayer = null; voicePlayingKey = "";
    }
    private void checkForUpdate() {
        Toast.makeText(this, L("Checking for update…","আপডেট খোঁজা হচ্ছে…"), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String[] rel = null; int code = -1;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(
                        "https://api.github.com/repos/mrbrown-mi/Textbook/releases/latest")
                        .openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(10000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "PathyaBoi/" + VERSION);
                code = c.getResponseCode();
                if (code == 200) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(
                            c.getInputStream(), StandardCharsets.UTF_8))) {
                        String line; while ((line = r.readLine()) != null) sb.append(line);
                    }
                    rel = Logic.parseGithubRelease(sb.toString());
                }
                c.disconnect();
            } catch (Exception ignored) {}
            final String[] fr = rel; final int fcode = code;
            runOnUiThread(() -> {
                if (fr == null) {
                    new AlertDialog.Builder(this)
                            .setTitle(L("Check for update","আপডেট খুঁজুন"))
                            .setMessage(fcode == 404
                                ? L("No update available yet.\n\nCurrent version: ",
                                    "এখনো কোনো আপডেট নেই।\n\nবর্তমান সংস্করণ: ") + VERSION
                                : L("Could not check for update. Please check internet and try again.\n\nCurrent version: ",
                                    "আপডেট খোঁজা যায়নি। ইন্টারনেট দেখে আবার চেষ্টা করুন।\n\nবর্তমান সংস্করণ: ") + VERSION)
                            .setPositiveButton(L("OK","ঠিক আছে"), null).show();
                    return;
                }
                if (Logic.compareVersion(fr[0], VERSION) <= 0) {
                    Toast.makeText(this, L("You have the latest version ✓ ",
                            "সর্বশেষ সংস্করণ আছে ✓ ") + VERSION, Toast.LENGTH_LONG).show();
                    return;
                }
                String notes = fr[3].length() > 600 ? fr[3].substring(0, 600) + "…" : fr[3];
                String url = !fr[1].isEmpty() ? fr[1] : fr[2];
                new AlertDialog.Builder(this)
                        .setTitle(L("Update available: ","আপডেট আছে: ") + fr[0])
                        .setMessage((notes.isEmpty() ? L("A new version is ready on GitHub.",
                                "GitHub-এ নতুন সংস্করণ তৈরি।") : notes)
                                + "\n\n" + L("Current: ","বর্তমান: ") + VERSION)
                        .setPositiveButton(L("Download update","আপডেট ডাউনলোড"), (d, i) -> {
                            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                            catch (Exception ignored) {}
                        })
                        .setNegativeButton(L("Later","পরে"), null).show();
            });
        }).start();
    }

    // ---------- 2027 catalog check ----------
    private void comingSoonToast(Logic.Book b) {
        Toast.makeText(this, b.subject + " — new 2027 book. NCTB has not "
                + "published its PDF yet; it will appear here when they do.",
                Toast.LENGTH_LONG).show();
    }
    private View year2027Banner() {
        boolean found = prefs.getBoolean("y2027found", false);
        TextView t = tv(found
                ? "🆕 2027 books are on NCTB! Class 1–5 Bangla 2027 now in app — tap to open nctb.gov.bd."
                : "📅 Class 1–5 Bangla: NCTB 2027 edition • other classes 2026, app checks NCTB daily.",
                12.5f, found ? Color.WHITE : 0xFF374151, found);
        t.setBackground(rounded(found ? 0xFF059669 : 0xFFFEF3C7, 14));
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setLayoutParams(margins(lp(-1, -2), 18, 4, 18, 4));
        t.setOnClickListener(v -> {
            if (found) {
                try { startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://nctb.gov.bd"))); } catch (Exception ignored) {}
            } else maybeCheck2027(true);
        });
        return t;
    }
    /** Fetch the official NCTB homepage (phone network) and look for the
     *  2027 book-list announcement. Never blocks launch; failure is silent
     *  unless the user tapped check. */

    /** Bundled catalog, or the cached remote one when it is newer.
     *  Offline/corrupt cache always falls back to bundled; downloads and
     *  library use stable book identities, so a list swap never orphans them. */
    private List<Logic.Book> loadCatalog() {
        String bundled = readAsset("catalog.tsv");
        List<Logic.Book> books = Logic.parseCatalog(bundled);
        catalogVersion = Logic.BUNDLED_CATALOG_VERSION;
        catalogDate = Logic.BUNDLED_CATALOG_DATE;
        try {
            File cache = new File(getFilesDir(), "catalog-remote.tsv");
            if (cache.isFile() && cache.length() > 0 && cache.length() <= 2097152) {
                String text = readFileText(cache);
                Logic.CatalogMeta meta = Logic.parseCatalogMeta(text);
                if (Logic.useCachedCatalog(meta.version, Logic.BUNDLED_CATALOG_VERSION)) {
                    List<Logic.Book> remote =
                            Logic.validateRemoteCatalog(text, Logic.BUNDLED_CATALOG_VERSION);
                    if (remote != null) {
                        books = remote;
                        catalogVersion = meta.version;
                        catalogDate = meta.date;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return books == null ? new ArrayList<>() : books;
    }
    private String readFileText(File f) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new FileInputStream(f), StandardCharsets.UTF_8))) {
            char[] buf = new char[8192]; int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
        }
        return sb.toString();
    }
    /** Fetch the remote catalog (GitHub raw). Any failure — offline, 404,
     *  bad format, older version — keeps the current list silently. */
    private void maybeCheckRemoteCatalog(boolean manual) {
        long now = System.currentTimeMillis();
        if (!manual && !Logic.shouldCheckCatalog(spLong("catalogChecked", 0), now)) return;
        if (manual) Toast.makeText(this, L("Checking for a new book list…",
                "নতুন বইয়ের তালিকা খুঁজছি…"), Toast.LENGTH_SHORT).show();
        final int currentVersion = catalogVersion;
        new Thread(() -> {
            String text = null; boolean reached = false;
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(REMOTE_CATALOG_URL).openConnection();
                conn.setConnectTimeout(15000); conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", "PathyaBoi/" + VERSION + " Android");
                if (conn.getResponseCode() == 200) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(
                            conn.getInputStream(), StandardCharsets.UTF_8))) {
                        char[] buf = new char[8192]; int n;
                        while ((n = r.read(buf)) > 0 && sb.length() <= 2097152) sb.append(buf, 0, n);
                    }
                    if (sb.length() <= 2097152) { text = sb.toString(); reached = true; }
                }
            } catch (Exception ignored) {
            } finally { if (conn != null) conn.disconnect(); }
            final List<Logic.Book> remote = text == null ? null
                    : Logic.validateRemoteCatalog(text, currentVersion);
            final Logic.CatalogMeta meta = text == null ? null : Logic.parseCatalogMeta(text);
            final boolean ok = reached;
            if (remote != null) {
                try { // cache last good catalog atomically (temp + rename)
                    File tmp = new File(getFilesDir(), "catalog-remote.tsv.tmp");
                    try (FileOutputStream out = new FileOutputStream(tmp)) {
                        out.write(text.getBytes(StandardCharsets.UTF_8));
                    }
                    File cache = new File(getFilesDir(), "catalog-remote.tsv");
                    if (!tmp.renameTo(cache)) { tmp.delete(); }
                } catch (Exception ignored) {}
            }
            runOnUiThread(() -> {
                prefs.edit().putLong("catalogChecked", System.currentTimeMillis()).apply();
                if (remote != null && meta != null) {
                    catalog = remote;
                    catalogVersion = meta.version;
                    catalogDate = meta.date;
                    adoptDownloadedBooks();
                    Toast.makeText(this, L("Book list updated ✓ v", "বইয়ের তালিকা আপডেট হয়েছে ✓ v")
                            + meta.version, Toast.LENGTH_LONG).show();
                    showContent(false);
                } else if (manual) {
                    Toast.makeText(this, !ok
                            ? L("Could not check — internet needed. Current book list kept.",
                                "খুঁজতে পারিনি — ইন্টারনেট লাগবে। বর্তমান তালিকাই আছে।")
                            : L("Book list is already up to date ✓",
                                "বইয়ের তালিকা ইতিমধ্যে সর্বশেষ ✓"),
                            Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void maybeCheck2027(boolean manual) {
        long now = System.currentTimeMillis();
        if (!manual && !Logic.shouldCheck2027(spLong("y2027checked", 0), now)) return;
        if (manual) Toast.makeText(this, "Checking NCTB for 2027 books…",
                Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            boolean found = false, ok = false;
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL("https://nctb.gov.bd/").openConnection();
                conn.setConnectTimeout(15000); conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", "PathyaBoi/" + VERSION + " Android");
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(
                        conn.getInputStream(), StandardCharsets.UTF_8))) {
                    char[] buf = new char[8192]; int n;
                    while ((n = r.read(buf)) > 0 && sb.length() < 600000) sb.append(buf, 0, n);
                }
                ok = true;
                found = Logic.detect2027(sb.toString());
            } catch (Exception ignored) {
            } finally { if (conn != null) conn.disconnect(); }
            final boolean f = found, o = ok;
            runOnUiThread(() -> {
                prefs.edit().putLong("y2027checked", System.currentTimeMillis())
                        .putBoolean("y2027found", f).apply();
                if (manual) Toast.makeText(this, !o
                        ? "Could not reach NCTB — check internet and try again."
                        : f ? "2027 books found on NCTB! 🎉"
                        : "No new 2027 list found yet. Class 1–5 Bangla already 2027 in app.",
                        Toast.LENGTH_LONG).show();
                if (tab == 0 || tab == 4) showContent(false);
            });
        }).start();
    }

    // ---------- download / open ----------
    private void openOrDownload(Logic.Book book) {
        File f = bookFile(book);
        if (have(book)) { openReader(book, f); return; }
        Dl existing = active.get(book.id());
        if (existing != null) {
            if (existing.paused) resumeDownload(existing);
            tab = 3; show(); return;
        }
        if (Logic.isDriveUrl(book.url) && !spBool("driveWarned:" + book.id(), false)) {
            new AlertDialog.Builder(this)
                    .setTitle(L("Large guide file","বড় গাইড ফাইল"))
                    .setMessage(L("Guide files can be large (some 50–200 MB). Wi-Fi is recommended. Download now?",
                            "গাইড ফাইল বড় হতে পারে (কিছু ৫০–২০০ MB)। Wi-Fi ব্যবহার করা ভালো। এখন ডাউনলোড করবেন?"))
                    .setPositiveButton(L("Download","ডাউনলোড"), (d, i) -> {
                        prefs.edit().putBoolean("driveWarned:" + book.id(), true).apply();
                        openOrDownload(book);
                    })
                    .setNegativeButton(L("Cancel","বাতিল"), null).show();
            return;
        }
        Dl dl = new Dl(); dl.book = book;
        active.put(book.id(), dl);
        downloading.add(book.id());
        showContent(false);
        startDownloadThread(dl);
    }
    private void startDownloadThread(Dl dl) {
        Logic.Book book = dl.book;
        File f = bookFile(book);
        downloading.add(book.id());
        new Thread(() -> {
            String error = null;
            try {
                downloadBook(book, f, dl);
            } catch (Exception e) {
                error = dl.paused ? "paused" : dl.cancelled ? "cancelled"
                        : (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            }
            final String err = error;
            runOnUiThread(() -> {
                downloading.remove(book.id());
                if (err == null) {
                    active.remove(book.id());
                    setPausedPref(book.id(), false);
                    coverFile(book).delete(); coverMem.remove(book.id());
                    Toast.makeText(this, L("Downloaded ✓", "ডাউনলোড হয়েছে ✓"), Toast.LENGTH_SHORT).show();
                    if (tab == 3) showContent(false);
                    else openReader(book, f);
                } else if ("paused".equals(err)) {
                    // stays in Downloads as Paused; cached parts kept
                    Toast.makeText(this, L("Paused — tap Resume to continue",
                            "থামানো হয়েছে — আবার শুরু চাপুন"), Toast.LENGTH_SHORT).show();
                    showContent(false);
                } else if ("cancelled".equals(err)) {
                    active.remove(book.id());
                    showContent(false);
                } else {
                    // failure: keep as paused so Resume retries from cached parts
                    dl.paused = true;
                    setPausedPref(book.id(), true);
                    if (dl.total > 0) prefs.edit().putLong("dlTotal:" + book.id(), dl.total).apply();
                    Toast.makeText(this, err.startsWith("Not enough storage")
                            ? L("Not enough storage space — free some space, then tap Resume.",
                                "পর্যাপ্ত স্টোরেজ নেই — জায়গা খালি করে আবার শুরু চাপুন।")
                            : L("Download stopped. Tap Resume to try again — saved part kept.",
                                "ডাউনলোড থেমেছে। আবার শুরু চাপুন — সংরক্ষিত অংশ আছে।"),
                            Toast.LENGTH_LONG).show();
                    showContent(false);
                }
            });
        }).start();
    }

    /** Faster download: the official egovcloud server throttles each
     *  connection (~200 KB/s measured) but its WebDAV endpoint honours
     *  Range, so 4 parallel chunks aggregate ~3x. Falls back to the plain
     *  single-stream share link if WebDAV/Range is unavailable.
     *  Chunk files persist, so cancel/resume keeps finished bytes. */
    private void downloadBook(Logic.Book book, File f, Dl dl) throws Exception {
        String token = Logic.shareToken(book.url);
        long total = token.isEmpty() ? -1 : probeWebdavTotal(token, dl);
        if (total > 10240 && Logic.chunkCount(total) > 1) {
            downloadChunked(book, f, dl, token, total);
        } else if (total > 10240) {
            downloadRangeSingle(book, f, dl, token, total);
        } else {
            downloadSingleStream(book, f, dl);
        }
        // Corrupt guard: paths above validate the merged temp file BEFORE
        // it replaces any saved book, so a bad re-download can never
        // delete a good downloaded book (v1.4).
        if (!isValidPdfFile(f)) throw new Exception("Not a valid PDF");
    }
    private boolean isValidPdfFile(File f) {
        try {
            if (f == null || !f.exists() || f.length() < 10240) return false;
            byte[] head = new byte[4];
            try (FileInputStream fis = new FileInputStream(f)) {
                return fis.read(head) >= 4 && Logic.isPdfHeader(head);
            }
        } catch (Exception e) { return false; }
    }
    /** Replace saved book only with a validated temp file. */
    private void installDownload(File temp, File f) throws Exception {
        if (!isValidPdfFile(temp)) throw new Exception("Not a valid PDF");
        File backup = new File(f.getParent(), f.getName() + ".bak");
        if (backup.exists()) backup.delete();
        if (f.exists() && !f.renameTo(backup)) throw new Exception("Save failed");
        if (!temp.renameTo(f)) {
            if (backup.exists()) backup.renameTo(f); // restore good book
            throw new Exception("Save failed");
        }
        if (backup.exists()) backup.delete();
    }
    private HttpURLConnection webdavConn(String token, Dl dl) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(
                "https://drive.egovcloud.gov.bd/public.php/webdav/").openConnection();
        conn.setConnectTimeout(20000); conn.setReadTimeout(60000);
        conn.setRequestProperty("User-Agent", "PathyaBoi/" + VERSION + " Android");
        String auth = android.util.Base64.encodeToString(
                (token + ":").getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);
        conn.setRequestProperty("Authorization", "Basic " + auth);
        dl.conns.add(conn);
        return conn;
    }
    /** Total size via 1-byte Range probe; -1 if Range/WebDAV unsupported. */
    private long probeWebdavTotal(String token, Dl dl) {
        HttpURLConnection conn = null;
        try {
            conn = webdavConn(token, dl);
            conn.setRequestProperty("Range", "bytes=0-0");
            conn.connect();
            if (conn.getResponseCode() != 206) return -1;
            String cr = conn.getHeaderField("Content-Range"); // bytes 0-0/TOTAL
            if (cr == null) return -1;
            int slash = cr.lastIndexOf('/');
            return Long.parseLong(cr.substring(slash + 1).trim());
        } catch (Exception e) { return -1; }
        finally { if (conn != null) conn.disconnect(); }
    }
    private void downloadChunked(Logic.Book book, File f, Dl dl,
                                 String token, long total) throws Exception {
        int n = Logic.chunkCount(total);
        dl.total = total;
        prefs.edit().putLong("dlTotal:" + book.id(), total).apply();
        if (f.getParentFile().getUsableSpace() < total * 2 + (16L << 20) - cachedBytes(book))
            throw new Exception("Not enough storage");
        File[] chunks = new File[n];
        long already = 0;
        // Adopt an old single-stream .part as the start of chunk 0.
        File part = new File(f.getParent(), f.getName() + ".part");
        File chunk0 = new File(f.getParent(), f.getName() + ".part0");
        if (part.exists() && !chunk0.exists()) part.renameTo(chunk0);
        for (int i = 0; i < n; i++) {
            chunks[i] = new File(f.getParent(), f.getName() + ".part" + i);
            long want = Logic.chunkRange(total, n, i)[1] - Logic.chunkRange(total, n, i)[0] + 1;
            if (chunks[i].exists() && chunks[i].length() > want) chunks[i].delete();
            if (chunks[i].exists()) already += chunks[i].length();
        }
        dl.done.set(already);
        runOnUiThread(() -> updateLive(dl));
        final Exception[] failure = new Exception[1];
        Thread[] threads = new Thread[n];
        for (int i = 0; i < n; i++) {
            final int idx = i;
            threads[i] = new Thread(() -> {
                try { downloadChunk(dl, token, total, n, idx, chunks[idx]); }
                catch (Exception e) {
                    synchronized (failure) { if (failure[0] == null) failure[0] = e; }
                    dl.aborted = true; // stop siblings (not a user cancel); bytes kept for resume
                    synchronized (dl.conns) {
                        for (HttpURLConnection c : dl.conns)
                            try { c.disconnect(); } catch (Exception ignored) {}
                    }
                }
            });
            threads[i].start();
        }
        for (Thread t : threads) t.join();
        if (failure[0] != null) throw failure[0];
        if (dl.done.get() != total) throw new Exception("Incomplete download");
        // merge chunks in order
        File merged = new File(f.getParent(), f.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(merged)) {
            byte[] buf = new byte[65536];
            for (File c : chunks) {
                try (FileInputStream in = new FileInputStream(c)) {
                    int r; while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                }
            }
        }
        if (merged.length() != total) throw new Exception("Incomplete download");
        installDownload(merged, f);
        for (File c : chunks) c.delete();
    }
    private void downloadChunk(Dl dl, String token, long total, int n,
                               int idx, File chunkFile) throws Exception {
        long[] range = Logic.chunkRange(total, n, idx);
        long have = chunkFile.exists() ? chunkFile.length() : 0;
        if (have >= range[1] - range[0] + 1) return; // chunk already complete
        HttpURLConnection conn = webdavConn(token, dl);
        conn.setRequestProperty("Range",
                "bytes=" + (range[0] + have) + "-" + range[1]);
        conn.connect();
        if (conn.getResponseCode() != 206) throw new Exception("Server " + conn.getResponseCode());
        try (InputStream in = conn.getInputStream();
             FileOutputStream out = new FileOutputStream(chunkFile, have > 0)) {
            byte[] buf = new byte[65536]; int r;
            while ((r = in.read(buf)) > 0) {
                if (dl.cancelled || dl.aborted) throw new Exception("cancelled");
                out.write(buf, 0, r);
                dl.done.addAndGet(r);
                maybeUpdateLive(dl);
            }
        }
        if (chunkFile.length() != range[1] - range[0] + 1)
            throw new Exception("Chunk incomplete");
    }
    /** Small book: single Range stream with resume from existing .part. */
    private void downloadRangeSingle(Logic.Book book, File f, Dl dl,
                                     String token, long total) throws Exception {
        dl.total = total;
        File part = new File(f.getParent(), f.getName() + ".part");
        if (f.getParentFile().getUsableSpace() < total + (8L << 20) - cachedBytes(book))
            throw new Exception("Not enough storage");
        long have = part.exists() ? Math.min(part.length(), total) : 0;
        dl.done.set(have);
        if (have < total) {
            HttpURLConnection conn = webdavConn(token, dl);
            conn.setRequestProperty("Range", "bytes=" + have + "-" + (total - 1));
            conn.connect();
            if (conn.getResponseCode() != 206) throw new Exception("Server " + conn.getResponseCode());
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(part, have > 0)) {
                byte[] buf = new byte[65536]; int r;
                while ((r = in.read(buf)) > 0) {
                    if (dl.cancelled) throw new Exception("cancelled");
                    out.write(buf, 0, r); dl.done.addAndGet(r); maybeUpdateLive(dl);
                }
            }
        }
        if (part.length() != total) throw new Exception("Incomplete download");
        installDownload(part, f);
    }
    /** Fallback: original single-stream share link (no Range there). */
    private void downloadSingleStream(Logic.Book book, File f, Dl dl) throws Exception {
        File part = new File(f.getParent(), f.getName() + ".part");
        HttpURLConnection conn = (HttpURLConnection) new URL(Logic.effectiveDownloadUrl(book.url)).openConnection();
        dl.conns.add(conn);
        conn.setConnectTimeout(20000); conn.setReadTimeout(60000);
        conn.setRequestProperty("User-Agent", "PathyaBoi/" + VERSION + " Android");
        conn.connect();
        if (conn.getResponseCode() != 200) throw new Exception("Server " + conn.getResponseCode());
        String ctype = conn.getContentType();
        if (ctype != null && ctype.toLowerCase(Locale.US).contains("text/html")) {
            conn.disconnect();
            throw new Exception("Guide file unavailable (Drive quota) — try again later");
        }
        dl.total = Math.max(conn.getContentLengthLong(), 0);
        // v1.6.1: same storage guard on the single-stream fallback, sized
        // from Content-Length (unknown length = cannot pre-check). The
        // existing .part is truncated by this path, so its bytes free up.
        if (dl.total > 0 && f.getParentFile().getUsableSpace()
                < dl.total + (8L << 20) - (part.exists() ? part.length() : 0)) {
            conn.disconnect();
            throw new Exception("Not enough storage");
        }
        dl.done.set(0);
        try (java.io.PushbackInputStream in = new java.io.PushbackInputStream(conn.getInputStream(), 8);
             FileOutputStream out = new FileOutputStream(part)) {
            byte[] head = new byte[4]; int hn = 0;
            while (hn < 4) { int r = in.read(head, hn, 4 - hn); if (r < 0) break; hn += r; }
            if (hn < 4 || !Logic.isPdfHeader(head)) {
                part.delete();
                throw new Exception("Guide file unavailable (Drive quota) — try again later");
            }
            in.unread(head, 0, hn);
            byte[] buf = new byte[65536]; int r;
            while ((r = in.read(buf)) > 0) {
                if (dl.cancelled) throw new Exception("cancelled");
                out.write(buf, 0, r); dl.done.addAndGet(r); maybeUpdateLive(dl);
            }
        }
        installDownload(part, f);
    }
    private void maybeUpdateLive(Dl dl) {
        long now = System.currentTimeMillis();
        if (now - dl.lastUi > 400) {
            dl.lastUi = now;
            runOnUiThread(() -> updateLive(dl));
        }
    }
    private void openReader(Logic.Book book, File f) {
        Intent i = new Intent(this, ReaderActivity.class);
        i.putExtra("id", book.id());
        i.putExtra("subject", book.subject);
        i.putExtra("path", f.getAbsolutePath());
        if (pendingPage >= 0) i.putExtra("page", pendingPage);
        pendingPage = -1;
        startActivity(i);
    }
}
