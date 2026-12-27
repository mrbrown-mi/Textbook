package com.textbook.pathyaboi;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class LogicTest {
    static int passed, failed;
    static void ok(boolean c, String name) {
        if (c) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }

    public static void main(String[] args) throws Exception {
        // Flow
        ok(Logic.flowStep(0, "") == 0, "flow ask class");
        ok(Logic.flowStep(8, "") == 1, "flow ask version");
        ok(Logic.flowStep(8, "bn") == 2, "flow subjects bn");
        ok(Logic.flowStep(12, "en") == 2, "flow subjects en");
        ok(Logic.flowStep(13, "bn") == 0, "flow bad class");
        ok(Logic.flowStep(8, "xx") == 1, "flow bad version");

        // Reader
        ok(Logic.clampPage(-1, 10) == 0, "clamp low");
        ok(Logic.clampPage(99, 10) == 9, "clamp high");
        ok(Logic.clampPage(5, 0) == 0, "clamp empty");
        ok(Logic.toggleBookmark("", 3).equals("3"), "bm add");
        ok(Logic.toggleBookmark("3,7", 3).equals("7"), "bm remove");
        ok(Logic.toggleBookmark("7", 2).equals("2,7"), "bm sorted");
        ok(Logic.parseBookmarks("bad,4,,x").size() == 1, "bm parse junk");
        ok(Logic.isPdfHeader(new byte[]{'%','P','D','F','-'}), "pdf header");
        ok(!Logic.isPdfHeader(new byte[]{'<','h','t','m'}), "html not pdf");
        ok(Logic.classLabel(8, true).contains("শ্রেণি"), "bn label");
        ok(Logic.classLabel(8, false).equals("Class 8"), "en label");

        // Catalog integrity
        String tsv = new String(Files.readAllBytes(Paths.get(args[0])), "UTF-8");
        List<Logic.Book> books = Logic.parseCatalog(tsv);
        ok(books.size() > 100, "catalog size >100: " + books.size());
        Set<String> ids = new HashSet<>(), urls = new HashSet<>();
        int[][] counts = new int[13][2];
        for (Logic.Book b : books) {
            ok(ids.add(b.id()), "dup id " + b.id());
            urls.add(b.url);
            counts[b.cls][b.version.equals("bn") ? 0 : 1]++;
            ok(Logic.isValidUrl(b.url), "url " + b.url);
            ok(b.url.contains("gov.bd"), "official domain " + b.url);
            ok(b.fileName().endsWith(".pdf"), "filename");
        }
        for (int c = 1; c <= 12; c++) {
            ok(counts[c][0] >= 3, "class " + c + " bn books=" + counts[c][0]);
            ok(counts[c][1] >= 3, "class " + c + " en books=" + counts[c][1]);
            System.out.println("Class " + c + ": bn=" + counts[c][0] + " en=" + counts[c][1]);
        }

        // v1.1 highlights / progress / streak / search
        java.util.List<Logic.Stroke> strokes = new java.util.ArrayList<>();
        Logic.Stroke st = new Logic.Stroke(0x66FFEB3B, 0.035f);
        st.pts.add(new float[]{0.1f, 0.2f}); st.pts.add(new float[]{0.5f, 0.2f});
        strokes.add(st);
        String enc = Logic.encodeStrokes(strokes);
        java.util.List<Logic.Stroke> back = Logic.decodeStrokes(enc);
        ok(back.size() == 1 && back.get(0).pts.size() == 2, "stroke roundtrip");
        ok(back.get(0).color == 0x66FFEB3B, "stroke color");
        ok(Math.abs(back.get(0).pts.get(1)[0] - 0.5f) < 0.001, "stroke coord");
        ok(Logic.decodeStrokes("junk||x").isEmpty(), "stroke junk");
        ok(Logic.decodeStrokes("").isEmpty(), "stroke empty");
        float[] pg = Logic.toPage(150, 250, 50, 50, 200, 400);
        ok(Math.abs(pg[0] - 0.5f) < 0.001 && Math.abs(pg[1] - 0.5f) < 0.001, "toPage center");
        ok(Logic.toPage(-10, 9999, 50, 50, 200, 400)[0] == 0, "toPage clamp");
        ok(Logic.strokeNear(back, 0.5f, 0.21f, 0.03f) == 0, "eraser near");
        ok(Logic.strokeNear(back, 0.9f, 0.9f, 0.03f) == -1, "eraser far");
        ok(Logic.progressPercent(0, 90) == 1, "progress first");
        ok(Logic.progressPercent(89, 90) == 100, "progress done");
        ok(Logic.progressPercent(5, 0) == -1, "progress unknown");
        java.util.Set<Long> days = new java.util.HashSet<>(java.util.Arrays.asList(100L, 101L, 102L));
        ok(Logic.streak(days, 102) == 3, "streak today");
        ok(Logic.streak(days, 103) == 3, "streak yesterday");
        ok(Logic.streak(days, 105) == 0, "streak broken");
        Logic.Book sample = books.get(0);
        ok(Logic.matches(sample, ""), "search empty");
        ok(Logic.matches(sample, sample.subject.substring(0, 2)), "search subject");
        ok(!Logic.matches(sample, "zzzqqq"), "search miss");
        ok(Logic.subjectIcon("গণিত").equals("➗"), "icon math");
        ok(Logic.subjectIcon("English for Today").equals("🔤"), "icon english");
        ok(Logic.formatStudy(5400).contains("hrs"), "study format");
        // v1.1.1 launch smoke: wrong-typed / corrupt v1 prefs must never crash
        java.util.Map<String,Object> old = new java.util.HashMap<>();
        old.put("class", "8");            // String where int expected
        old.put("version", 1);            // int where String expected
        old.put("name", 42); old.put("avatar", true);
        old.put("night", "true"); old.put("fitWidth", 0);
        old.put("studyTotalSec", "3600"); old.put("studyDays", "100,101,bad");
        old.put("page:x", 12L); old.put("bm:x", 7);
        int launchCls = Logic.asInt(old.get("class"), 0);
        String launchVer = Logic.asString(old.get("version"), "");
        ok(launchCls == 8, "launch class from string");
        ok(Logic.flowStep(launchCls, launchVer) == 1, "launch flow asks version, no crash");
        ok(Logic.flowStep(Logic.asInt("junk", 0), Logic.asString(null, "")) == 0, "launch junk prefs");
        ok(Logic.asString(old.get("name"), "").equals("42"), "launch name coerced");
        ok(Logic.asBool(old.get("night"), false), "launch night from string");
        ok(!Logic.asBool(old.get("fitWidth"), true), "launch fitWidth from int");
        ok(Logic.asLong(old.get("studyTotalSec"), 0) == 3600, "launch study from string");
        ok(Logic.asStringSet(old.get("studyDays")).size() == 3, "launch days from csv");
        ok(Logic.asInt(old.get("page:x"), 0) == 12, "launch page from long");
        ok(Logic.parseBookmarks(Logic.asString(old.get("bm:x"), "")).contains(7), "launch bm coerced");
        ok(Logic.asInt(null, 5) == 5 && Logic.asLong(null, 5) == 5
                && Logic.asBool(null, true) && Logic.asString(null, "d").equals("d")
                && Logic.asStringSet(null).isEmpty(), "launch null prefs defaults");
        ok(Logic.parseCatalog(null).isEmpty() && Logic.parseCatalog("garbage").isEmpty(),
                "launch bad catalog empty not crash");
        // v1.1.2 white-screen regression: version spellings + flow always lands visible
        ok(Logic.normalizeVersion("bn").equals("bn"), "norm bn");
        ok(Logic.normalizeVersion("Bangla").equals("bn"), "norm Bangla");
        ok(Logic.normalizeVersion("বাংলা সংস্করণ").equals("bn"), "norm bangla script");
        ok(Logic.normalizeVersion("English").equals("en"), "norm English");
        ok(Logic.normalizeVersion("EN").equals("en"), "norm EN");
        ok(Logic.normalizeVersion(null).equals("") && Logic.normalizeVersion("xx").equals(""), "norm junk empty");
        ok(Logic.flowStep(8, Logic.normalizeVersion("Bangla")) == 2, "flow legacy Bangla to subjects");
        ok(Logic.flowStep(0, "bn") == 0, "flow no class asks class (picker must be visible)");
        // Structural: root children must never be height-0 without weight.
        try {
            String src = new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("src/com/textbook/pathyaboi/MainActivity.java")),
                    java.nio.charset.StandardCharsets.UTF_8);
            ok(!src.contains("lp(-1, 0)"), "structure: no lp(-1,0) zero-height root child");
            ok(src.contains("scroll(classPicker()), new LinearLayout.LayoutParams(-1, 0, 1f)"),
                    "structure: class picker weighted");
            ok(src.contains("scroll(versionPicker(cls())), new LinearLayout.LayoutParams(-1, 0, 1f)"),
                    "structure: version picker weighted");
            ok(src.contains("bottomNav(), new LinearLayout.LayoutParams(-1, dp(88))"),
                    "structure: floating pill nav fixed height");
            ok(src.contains("root.addView(c, new LinearLayout.LayoutParams(-1, 0, 1f))"),
                    "structure: fallback weighted visible");
            ok(!src.contains("root.setVisibility(View.INVISIBLE)"),
                    "structure: root never invisible");
            ok(src.contains("VERSION = \"1.0.0\""), "structure: version 1.0.0");
            // v1.2 batch structure
            ok(src.contains("downloadingCard") && src.contains("updateLive"),
                    "v1.2: live download card in Downloads");
            ok(src.contains("cancelDownload"), "v1.2: download cancel");
            ok(src.contains("ACTION_GET_CONTENT") && !src.contains("READ_EXTERNAL_STORAGE")
                    && !src.contains("READ_MEDIA_IMAGES"),
                    "v1.2: photo picker without storage permission");
            ok(src.contains("renderCover") && src.contains("coverExec"),
                    "v1.2: real cover rendered off main thread");
            ok(src.contains("chip.setSingleLine(true)"), "v1.2: class chips one line");
            ok(src.contains("subj.setMaxLines(2)"), "v1.6: home subject wraps 2 lines, no clip");
            ok(src.contains("ScaleType.FIT_CENTER"), "v1.2: banner art fit, not cropped");

            // v1.2.1 batch structure
            ok(src.contains("attachLongPress(card, b, null)")
                    && src.contains("attachLongPress(card, m.book, m)"),
                    "v1.2.1: long-press options on book cards");
            ok(src.contains("Delete download") && src.contains("bookDetails"),
                    "v1.2.1: delete + details in long-press menu");
            ok(!src.contains("TextView del = tv"), "v1.2.1: no visible trash on cards");
            ok(src.contains("Logic.coverAsset(b)"), "v1.2.1: bundled pre-download cover");
            ok(src.contains("gotoTab"), "v1.2.1: reader back lands Home");
            ok(src.contains("downloadChunked") && src.contains("public.php/webdav")
                    && src.contains("downloadSingleStream"),
                    "v1.2.1: parallel chunks with single-stream fallback");
            String rsrc = new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("src/com/textbook/pathyaboi/ReaderActivity.java")),
                    java.nio.charset.StandardCharsets.UTF_8);
            ok(rsrc.contains("onBackPressed") && rsrc.contains("goHome()"),
                    "v1.2.1: reader system back to Home");
            ok(rsrc.contains("root.addView(pageView, new LinearLayout.LayoutParams(-1, 0, 1f))"),
                    "v1.2.1: page between bars, weighted");
            String psrc = new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("src/com/textbook/pathyaboi/PageView.java")),
                    java.nio.charset.StandardCharsets.UTF_8);
            ok(psrc.contains("Logic.centeredTop"), "v1.2.1: page vertically centred");
        } catch (Exception e) { ok(false, "structure: source readable " + e); }
        // v1.2 logic: download percent + cover cache name
        ok(Logic.percent(0, 100) == 0 && Logic.percent(50, 100) == 50
                && Logic.percent(100, 100) == 100 && Logic.percent(200, 100) == 100
                && Logic.percent(5, 0) == 0 && Logic.percent(0, 0) == 0, "v1.2 percent clamp");
        Logic.Book cb = new Logic.Book(8, "bn", "-", "সাহিত্যপাঠ", "https://example.gov.bd/x.pdf");
        ok(Logic.coverName(cb).endsWith("_cover.jpg")
                && Logic.coverName(cb).equals(Logic.coverName(cb)), "v1.2 cover name stable");
        ok(!Logic.coverName(cb).equals(Logic.coverName(
                new Logic.Book(8, "bn", "-", "গণিত", "https://example.gov.bd/y.pdf"))),
                "v1.2 cover name distinct per book");

        // v1.2.1 logic: bundled cover asset from share token + page centring
        Logic.Book tok = new Logic.Book(1, "bn", "General", "আমার বাংলা বই",
                "https://drive.egovcloud.gov.bd/index.php/s/j2OipTMp0QihpIR/download");
        ok(Logic.coverAsset(tok).equals("covers/j2OipTMp0QihpIR.jpg"),
                "v1.2.1 cover asset token");
        Logic.Book samePdf = new Logic.Book(1, "en", "General", "Amar Bangla Boi",
                "https://drive.egovcloud.gov.bd/index.php/s/j2OipTMp0QihpIR/download");
        ok(Logic.coverAsset(samePdf).equals(Logic.coverAsset(tok)),
                "v1.2.1 same PDF shares cover");
        // every catalog row resolves a bundled cover asset path
        java.util.Set<String> coverAssets = new java.util.HashSet<>();
        for (Logic.Book b : books) coverAssets.add(Logic.coverAsset(b));
        ok(coverAssets.size() == urls.size(),
                "v1.2.1 one cover asset per unique PDF: " + coverAssets.size());
        ok(Logic.centeredTop(1000, 600) == 200, "v1.2.1 centre short page");
        ok(Logic.centeredTop(1000, 1000) == 0, "v1.2.1 exact page top 0");
        ok(Logic.centeredTop(1000, 1400) == 0, "v1.2.1 tall page scrolls from top");

        // v1.2.1 parallel download chunks
        ok(Logic.shareToken(tok.url).equals("j2OipTMp0QihpIR"), "v1.2.1 share token");
        ok(Logic.shareToken("https://example.com/x.pdf").isEmpty(), "v1.2.1 no token");
        ok(Logic.chunkCount(2 * 1048576) == 1 && Logic.chunkCount(8 * 1048576) == 2
                && Logic.chunkCount(40 * 1048576) == 4, "v1.2.1 chunk counts");
        long tot = 41893064L; long covered = 0; boolean contiguous = true;
        for (int i = 0; i < 4; i++) {
            long[] r = Logic.chunkRange(tot, 4, i);
            if (r[0] != covered) contiguous = false;
            covered = r[1] + 1;
        }
        ok(contiguous && covered == tot, "v1.2.1 chunks tile the file exactly");
        // v1.3.0: 2027 coming-soon books + NCTB 2027 detection
        ok(Logic.comingSoon2027(4, "bn").isEmpty()
                && Logic.comingSoon2027(4, "en").size() == 2
                && Logic.comingSoon2027(6, "en").size() == 2
                && Logic.comingSoon2027(8, "bn").isEmpty(), "v1.3.1 coming soon classes");
        // v1.3.1: Class 1-5 Bangla 2027 official tokens in catalog
        ok(books.size() == 348, "v1.3.1 catalog rows 348: " + books.size());
        ok(Logic.filter(books, 4, "bn").size() == 11, "v1.3.1 class4 bn 11 incl new 2027");
        ok(Logic.yearFor(4, "bn").equals("2027") && Logic.yearFor(4, "en").equals("2026")
                && Logic.yearFor(8, "bn").equals("2026"), "v1.3.1 yearFor");
        int y27 = 0; for (Logic.Book b : books) if (Logic.bookYear(b).equals("2027")) y27++;
        ok(y27 == 42, "v1.3.1 2027 rows 42: " + y27);
        ok(Logic.isComingSoon(Logic.comingSoon2027(6, "bn").get(0))
                && !Logic.isComingSoon(tok), "v1.3 coming soon not downloadable");
        ok(Logic.detect2027("২০২৭ শিক্ষাবর্ষের সকল স্তরের পাঠ্যপুস্তক")
                && !Logic.detect2027("২০২৬ শিক্ষাবর্ষের পাঠ্যপুস্তক")
                && !Logic.detect2027(null), "v1.3 detect 2027 list");
        ok(Logic.shouldCheck2027(0, 1000)
                && !Logic.shouldCheck2027(1000, 1000 + 3600000)
                && Logic.shouldCheck2027(1000, 1000 + 25L * 3600000), "v1.3 daily check throttle");
        String mainSrc = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/com/textbook/pathyaboi/MainActivity.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        ok(mainSrc.contains("maybeCheck2027") && mainSrc.contains("Check for 2027 books"),
                "v1.3 in-app 2027 check");
        // v1.4: stable filename (URL swap must not orphan downloads)
        Logic.Book b2026 = new Logic.Book(1,"bn","-","আমার বাংলা বই","https://x/s/OLD/download");
        Logic.Book b2027 = new Logic.Book(1,"bn","-","আমার বাংলা বই","https://x/s/NEW/download");
        ok(b2026.fileName().equals(b2027.fileName()), "v1.4 filename stable across URL swap");
        ok(!b2026.legacyFileName().equals(b2027.legacyFileName()), "v1.4 legacy name was URL-based");
        ok(Logic.parseAge("12")==12 && Logic.parseAge("১২")==12 && Logic.parseAge("2")==-1
                && Logic.parseAge("abc")==-1 && Logic.parseAge("")==-1, "v1.4 age validation");
        ok(mainSrc.contains("adoptDownloadedBooks") && mainSrc.contains("installDownload")
                && !mainSrc.contains("if (f.exists()) f.delete()"), "v1.4 never auto-delete saved book");
        ok(mainSrc.contains("pauseDownload") && mainSrc.contains("resumeDownload")
                && mainSrc.contains("pausedDl") && mainSrc.contains("restorePaused"),
                "v1.4 pause/resume persisted");
        ok(mainSrc.contains("appLang") && mainSrc.contains("আমার লাইব্রেরি"), "v1.4 app language");
        String lib = mainSrc.substring(mainSrc.indexOf("private View library()"),
                mainSrc.indexOf("private View libraryRow"));
        ok(!lib.contains("classChips") && !lib.contains("versionToggle") && !lib.contains("tabRow")
                && lib.contains("have(b)"), "v1.4 library downloaded only, no chips/tabs");
        String bm = mainSrc.substring(mainSrc.indexOf("private View bookmarks()"),
                mainSrc.indexOf("private View markCard"));
        ok(!bm.contains("classChips") && !bm.contains("m.book.cls != cls()"),
                "v1.4 bookmarks no class bar/filter");
        ok(mainSrc.contains("pickedClass") && mainSrc.contains("parseAge")
                && mainSrc.contains("gender[0]"), "v1.4 profile name/gender/age/class");
        ok(mainSrc.contains("app_icon.jpg"), "v1.4 home header icon");
        // v1.5 continuous reader geometry
        ok(Logic.continuousPage(0, 800, 1000, 14, 74) == 0
                && Logic.continuousPage(1014, 800, 1000, 14, 74) == 1
                && Logic.continuousPage(999999, 800, 1000, 14, 74) == 73,
                "v1.5 continuous current page");
        ok(Logic.continuousOffset(0, 1000, 14, 800, 74) == 0
                && Logic.continuousOffset(73, 1000, 14, 800, 74)
                   == 73 * 1014, "v1.5 continuous offset clamped");
        ok(Logic.clampZoom(0.5f) == 1f && Logic.clampZoom(9f) == 3f, "v1.5 zoom clamp");
        // v1.5 voice notes
        ok(Logic.voiceFileName("8|bn|-|x", 4).endsWith("_4.m4a")
                && Logic.voiceFileName("8|bn|-|x", 4).equals(Logic.voiceFileName("8|bn|-|x", 4))
                && !Logic.voiceFileName("8|bn|-|x", 4).equals(Logic.voiceFileName("8|bn|-|y", 4)),
                "v1.5 voice filename stable per book/page");
        ok(Logic.formatDuration(0).equals("0:00") && Logic.formatDuration(65).equals("1:05")
                && Logic.formatDuration(600).equals("10:00"), "v1.5 duration format");
        // v1.5 update check
        ok(Logic.compareVersion("v1.5.0", "1.4.0") > 0
                && Logic.compareVersion("1.5.0", "v1.5.0") == 0
                && Logic.compareVersion("v1.4.9", "1.5.0") < 0
                && Logic.compareVersion("v2", "1.9.9") > 0, "v1.5 version compare");
        String[] rel = Logic.parseGithubRelease(
            "{\"tag_name\":\"v1.6.0\",\"html_url\":\"https://github.com/mrbrown-mi/Textbook/releases/tag/v1.6.0\","
            + "\"body\":\"New\\nfeatures\",\"assets\":[{\"browser_download_url\":"
            + "\"https://github.com/mrbrown-mi/Textbook/releases/download/v1.6.0/Textbook.apk\"}]}");
        ok(rel != null && rel[0].equals("v1.6.0") && rel[1].endsWith("Textbook.apk")
                && rel[3].contains("New"), "v1.5 github release parse");
        ok(Logic.parseGithubRelease("{\"message\":\"Not Found\"}") == null
                && Logic.parseGithubRelease(null) == null, "v1.5 github 404 graceful");
        String readerSrc = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/com/textbook/pathyaboi/ReaderActivity.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        String pageSrc = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/com/textbook/pathyaboi/PageView.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        String manifest = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("AndroidManifest.xml")),
                java.nio.charset.StandardCharsets.UTF_8);
        ok(readerSrc.contains("WindowInsetsController") && readerSrc.contains("enterFullscreen()"),
                "v1.5 fullscreen hides system bars");
        ok(pageSrc.contains("drawContinuous") && pageSrc.contains("evictOutside")
                && readerSrc.contains("renderWindow") && readerSrc.contains("setContinuousMode"),
                "v1.5 continuous scroll windowed render");
        ok(pageSrc.contains("x < 0.22f") && pageSrc.contains("x > 0.78f"),
                "v1.5 tap edge prev/next");
        ok(readerSrc.contains("ACTION_SEND") && readerSrc.contains("FLAG_GRANT_READ_URI_PERMISSION")
                && manifest.contains("ShareProvider"), "v1.5 share page image");
        ok(mainSrc.contains("api.github.com/repos/mrbrown-mi/Textbook/releases/latest")
                && mainSrc.contains("Check for update"), "v1.5 update button");
        ok(readerSrc.contains("setMaxDuration(60000)") && readerSrc.contains("REQ_MIC")
                && manifest.contains("RECORD_AUDIO")
                && mainSrc.contains("voiceSec") && mainSrc.contains("toggleVoicePlay"),
                "v1.5 voice notes max 60s + bookmarks list");
        ok(mainSrc.contains("VERSION = \"1.0.0\""), "v1.0.0 version string");
        // v1.5.1 fullscreen exit: separate state, corner button, double back
        ok(Logic.fullscreenBackAction(0, 10000) == 1
                && Logic.fullscreenBackAction(9000, 10000) == 2
                && Logic.fullscreenBackAction(9000, 11000) == 2
                && Logic.fullscreenBackAction(7000, 10000) == 1,
                "v1.5.1 double-back window 2s");
        ok(readerSrc.contains("exitFullBtn") && readerSrc.contains("Gravity.TOP | Gravity.END")
                && readerSrc.contains("exitFullscreen()")
                && readerSrc.contains("enterFullscreen()"),
                "v1.5.1 exit button upper-right");
        ok(readerSrc.contains("if (!fullscreen) c.show") && !readerSrc.contains("setChrome(false)")
                && readerSrc.contains("onTapCenter() { chrome = !chrome; applyChrome(); }"),
                "v1.5.1 tap toggles chrome only, bars stay hidden");
        ok(readerSrc.contains("fullscreenBackAction(lastFullBackAt")
                && readerSrc.contains("Exit full screen?")
                && readerSrc.contains("if (!fullscreen) { goHome(); return; }"),
                "v1.5.1 back twice popup, outside back home");
        // v1.5.2: Bangla labels, share icon, floating pill nav
        ok(mainSrc.contains("L(\"Library\",\"লাইব্রেরি\")")
                && !mainSrc.contains("L(\"My Library\",\"আমার লাইব্রেরি\"), L(\"Bookmarks\""),
                "v1.5.2 nav Library short BN label");
        ok(mainSrc.contains("অফলাইনে আছে") && !mainSrc.contains("ডাউনলোড হয়েছে • অফলাইন"),
                "v1.5.2 downloaded chip short, fits");
        ok(readerSrc.contains("share_icon.png") && readerSrc.contains("shareIconBtn")
                && !readerSrc.contains("shareToolBtn") && !readerSrc.contains("\uD83D\uDCE4"),
                "v1.6 supplied share arrow top only, bottom share removed");
        ok(mainSrc.contains("navIndicator") && mainSrc.contains("positionNavIndicator")
                && mainSrc.contains("ValueAnimator") && mainSrc.contains("NavIconView")
                && mainSrc.contains("0xFFDBEAFE"),
                "v1.5.2 floating pill nav animated indicator outline icons");
        ok(mainSrc.contains("autoShrink(lb, 8, 11)"),
                "v1.5.2 nav labels one-line shrink EN/BN");

        // v1.5.3 nav shadow/transition, card fit, goal + day study
        ok(!mainSrc.contains("bar.setElevation") && mainSrc.contains("LayerDrawable")
                && mainSrc.contains("0x1F111827"), "v1.5.3 nav no elevation grey box, layered shadow");
        ok(mainSrc.contains("pendingTabDir") && mainSrc.contains("postDelayed")
                && mainSrc.contains("setDuration(320)") && mainSrc.contains("animate().alpha(1f)"),
                "v1.5.3 pill slide + screen fade/slide");
        ok(mainSrc.contains("LinearLayout.LayoutParams mp = lp(-1, -2)"),
                "v1.5.3 home card meta bounded width shrinks, no clip");
        ok(Logic.validGoalMin(1)==5 && Logic.validGoalMin(45)==45 && Logic.validGoalMin(9999)==600
                && Logic.GOAL_OPTIONS.length==6 && Logic.goalPercent(1800,60)==50
                && Logic.goalPercent(99999,60)==100, "v1.5.3 daily goal options/clamp/percent");
        ok(Logic.localEpochDay(0, 6*3600000)==0 && Logic.localEpochDay(86400000L-6*3600000L,6*3600000)==1
                && Logic.last7Days(100)[0]==94 && Logic.last7Days(100)[6]==100,
                "v1.5.3 local epoch day + last7");
        ok(mainSrc.contains("goalDialog()") && mainSrc.contains("dailyGoalMin")
                && mainSrc.contains("studyDaysDialog()") && mainSrc.contains("studyMigrated153")
                && mainSrc.contains("studyCard.setOnClickListener"),
                "v1.5.3 goal settable, tap study time day breakdown, migration");
        // v1.5.4 bookmark toggle + outline icons + label fit
        ok(readerSrc.contains("toolBtn(\"bookmark\", L(\"Bookmark\"")
                && readerSrc.contains("v -> toggleBookmark()")
                && readerSrc.contains("bmTool.setOnLongClickListener")
                && readerSrc.contains("updateBookmarkIcons()")
                && readerSrc.contains("bookmarkToolIcon.setFilled(marked)"),
                "v1.5.4 bookmark tool toggles page, filled state, long-press list");
        ok(!readerSrc.contains("toolBtn(\"\uD83D\uDD16\"")
                && !readerSrc.contains("toolBtn(\"text\""),
                "v1.6 bookmark toggles; Text tool removed from bottom bar");
        ok(readerSrc.contains("L(\"Thumbnails\"") && readerSrc.contains("setAutoSizeTextTypeUniformWithConfiguration(7, 11")
                && readerSrc.contains("box.addView(l, new LinearLayout.LayoutParams(-1, -2))"),
                "v1.5.4 reader tool labels bounded one-line shrink");
        String iconSrc = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/com/textbook/pathyaboi/OutlineIcon.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        ok(iconSrc.contains("class OutlineIcon") && iconSrc.contains("\"bookmark\"")
                && iconSrc.contains("\"globe\"") && iconSrc.contains("\"moon\"")
                && iconSrc.contains("Cap.ROUND"),
                "v1.5.4 shared blue outline icon set");
        ok(readerSrc.contains("new OutlineIcon(this, rows[i][0], iconColor())")
                && mainSrc.contains("new OutlineIcon(this, rows[i][0], BLUE)")
                && mainSrc.contains("menuRow(\"gear\"")
                && !readerSrc.contains("\uD83C\uDFA4") && !readerSrc.contains("\uD83D\uDCDD"),
                "v1.5.4 reader/preferences/menu outline icons, no mic/note emoji");
        // v1.6 onboarding (fresh only), spread, toolbar, transitions
        ok(Logic.needsOnboarding(false, 0) && !Logic.needsOnboarding(false, 8)
                && !Logic.needsOnboarding(true, 0) && !Logic.needsOnboarding(true, 8),
                "v1.6 onboarding fresh install only, existing users skip");
        ok(mainSrc.contains("Continue in English") && mainSrc.contains("চলো বাংলায় শুরু করি")
                && mainSrc.contains("languageOnboarding()") && mainSrc.contains("profileSetup()")
                && mainSrc.contains("setupDone") && mainSrc.contains("langChosen"),
                "v1.6 language cards then profile setup");
        ok(Logic.spreadLeft(0,90)==0 && Logic.spreadRight(0,90)==-1
                && Logic.spreadLeft(1,90)==1 && Logic.spreadRight(1,90)==2
                && Logic.spreadLeft(2,90)==1 && Logic.spreadLeft(35,90)==35
                && Logic.spreadRight(35,90)==36 && Logic.spreadLeft(89,90)==89
                && Logic.spreadRight(89,90)==-1,
                "v1.6 spread cover alone then pairs");
        ok(Logic.spreadStep(0,1,90)==1 && Logic.spreadStep(1,1,90)==3
                && Logic.spreadStep(3,-1,90)==1 && Logic.spreadStep(1,-1,90)==0
                && Logic.spreadStep(0,-1,90)==0 && Logic.spreadStep(89,1,90)==89,
                "v1.6 spread step turns pair, clamps ends");
        pageSrc = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/com/textbook/pathyaboi/PageView.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        ok(pageSrc.contains("setSpread") && pageSrc.contains("drawSpread")
                && pageSrc.contains("strokes2") && pageSrc.contains("spreadZoom")
                && readerSrc.contains("spreadActive()") && readerSrc.contains("renderSpread()")
                && readerSrc.contains("onConfigurationChanged"),
                "v1.6 landscape two-page spread, per-page highlight, zoom");
        ok(readerSrc.contains("updateModeTool()") && readerSrc.contains("modeToolLabel")
                && readerSrc.contains("setContinuousMode(!continuousMode)")
                && !readerSrc.contains("shareToolBtn"),
                "v1.6 bottom scrolling toggle shows target mode, no bottom share/text");
        ok(mainSrc.contains("buildProfileForm") && mainSrc.contains("paintGenderChoice")
                && mainSrc.contains("CHOOSE PROFILE PHOTO") && mainSrc.contains("r < 3")
                && mainSrc.contains("i <= 4"),
                "v1.6 edit profile redesign, class chips 4-per-row fit");
        ok(mainSrc.contains("dp(202)") && mainSrc.contains("pendingContentDir")
                && mainSrc.contains("switchVersion") && mainSrc.contains("% done"),
                "v1.6 welcome button inside, class/version transition, card text fit");
        // v1.6.1 user patch + fixes: aborted/storage/mic/cleartext
        ok(mainSrc.contains("volatile boolean aborted")
                && mainSrc.contains("dl.aborted = true; // stop siblings (not a user cancel)")
                && !mainSrc.contains("dl.cancelled = true; // stop siblings")
                && mainSrc.contains("if (dl.cancelled || dl.aborted)")
                && mainSrc.contains("dl.paused = false; dl.cancelled = false; dl.aborted = false; dl.conns.clear();"),
                "v1.6.1 chunk failure aborted not user-cancel, resume kept");
        ok(mainSrc.contains("getUsableSpace() < total * 2 + (16L << 20) - cachedBytes(book)")
                && mainSrc.contains("getUsableSpace() < total + (8L << 20) - cachedBytes(book)")
                && mainSrc.contains("Not enough storage space")
                && mainSrc.contains("e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()"),
                "v1.6.1 storage guard chunked+range, null error guard");
        ok(mainSrc.contains("dl.total = Math.max(conn.getContentLengthLong(), 0);")
                && mainSrc.contains("dl.total + (8L << 20) - (part.exists() ? part.length() : 0)")
                && mainSrc.contains("conn.disconnect();\n            throw new Exception(\"Not enough storage\");"),
                "v1.6.1 single-stream fallback storage guard from Content-Length");
        ok(readerSrc.contains("if (recording) stopRecording(); // never keep the microphone open in the background"),
                "v1.6.1 mic stops on reader pause");
        ok(manifest.contains("usesCleartextTraffic=\"false\"")
                && !manifest.contains("usesCleartextTraffic=\"true\"")
                && manifest.contains("android:configChanges=\"orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode|fontScale|layoutDirection|locale\""),
                "v1.6.1 cleartext off, MainActivity configChanges");
        ok(mainSrc.contains("onConfigurationChanged(android.content.res.Configuration c)")
                && mainSrc.contains("coverExec.shutdownNow();")
                && mainSrc.contains("stopVoicePlayer();\n        super.onDestroy();"),
                "v1.6.1 rotation rebuild + destroy cleanup");
        System.out.println("Catalog total=" + books.size() + " uniqueUrls=" + urls.size());
        System.out.println("Tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
