package com.textbook.pathyaboi;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** Pure logic: catalog parsing, flow, reader state. Unit-tested. */
public final class Logic {
    private Logic() {}

    public static final class Book {
        public final int cls; public final String version, group, subject, url, year;
        public final String section, guideKey; // v1.0.5 optional cols 7-8, not in id()
        public Book(int cls, String version, String group, String subject, String url) {
            this(cls, version, group, subject, url, "");
        }
        public Book(int cls, String version, String group, String subject, String url, String year) {
            this(cls, version, group, subject, url, year, "", "");
        }
        public Book(int cls, String version, String group, String subject, String url, String year,
                    String section, String guideKey) {
            this.cls = cls; this.version = version; this.group = group;
            this.subject = subject; this.url = url;
            this.year = (year != null && year.matches("20\\d\\d")) ? year : "";
            this.section = section == null ? "" : section.trim();
            this.guideKey = guideKey == null ? "" : guideKey.trim();
        }
        public String id() { return cls + "|" + version + "|" + group + "|" + subject; }
        /** v1.4 BUGFIX: filename from the stable book identity, NOT the
         *  download URL. URL-hash names orphaned every downloaded book
         *  when the 2027 catalog swapped URLs (books "deleted themselves"). */
        public String fileName() {
            int h = id().hashCode();
            return "book_" + cls + version + "_" + Integer.toHexString(h & 0x7fffffff) + ".pdf";
        }
        /** Pre-v1.4 URL-hash filename, for adopting existing downloads. */
        public String legacyFileName() {
            int h = url.hashCode();
            return "book_" + cls + version + "_" + Integer.toHexString(h & 0x7fffffff) + ".pdf";
        }
    }

    public static List<Book> parseCatalog(String tsv) {
        List<Book> out = new ArrayList<>();
        if (tsv == null) return out;
        for (String line : tsv.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split("\t", -1);
            if (p.length < 5) continue;
            try {
                int cls = Integer.parseInt(p[0].trim());
                String ver = p[1].trim(), grp = p[2].trim(), sub = p[3].trim(), url = p[4].trim();
                if (cls < 1 || cls > 12) continue;
                if (!ver.equals("bn") && !ver.equals("en")) continue;
                if (sub.isEmpty() || !isValidUrl(url)) continue;
                String yr = p.length >= 6 ? p[5].trim() : "";
                String sec = p.length >= 7 ? p[6].trim() : "";
                String gk = p.length >= 8 ? p[7].trim() : "";
                out.add(new Book(cls, ver, grp.isEmpty() ? "-" : grp, sub, url, yr, sec, gk));
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    public static boolean isValidUrl(String u) {
        return u != null && (u.startsWith("https://") || u.startsWith("http://"))
                && u.length() > 12 && !u.contains(" ") && !u.contains("\t");
    }

    /** Official 2027 egovcloud tokens now in catalog: Class 1-5 Bangla
     *  (33 books incl. new Class 4 খেলাধুলা/বাংলাদেশের সংস্কৃতি; Class 1
     *  maths 2027 link fixed 2026-12-28; Class 5 English govt-mirror link
     *  not yet listed, stays 2026)
     *  plus English-version shared Amar Bangla/English for Today rows. */
    private static final java.util.Set<String> TOKENS_2027 = new java.util.HashSet<>(
            java.util.Arrays.asList(
            "054LZTgWIbqhxYP","3kSl35Sf3de2lBz","4HJY5bYE9hi10ks","6gXex7W4RmtnBdf",
            "6ujIm4nXNxnCy4C","9xsDpDN0RIFaBYU","GXNreEhTX04G7eu","ISyM8TLkvlnLbwE",
            "KTHfhsmONFfg0qa","MCGYiUxrIx1a6S2","NsvYCgwZe00kSFI","NvwjL2qwVto6PFX",
            "PWWhrEX4OFvRysl","SZ0gxEV66uujVod","WHLZqDgcBSmFWK0","XaCea7jS2XgvUK0",
            "diLZNqQ3tXHyS4o","euO5nFKVjCpkwVe","fqo2S6csgGWsYKp","gxkn43A5AFez21Z",
            "IoV2uRwHIsW3Xky","hD5YmIPykGYAO04","hZESsJa2E31uSld","hk19tsMKeSaj0wh","oW1941uaQemlRqd",
            "p0B26toBhry5qoV","sU50m3DezBzvDG3","sbUhK3dw6ZPM6KE","uqBs8YWrK62KKiM",
            "uqPxMysWNgsy5vv","w1LaMCER0crl7V6","x4WvS529tIBH0H2","yH48laFC7UcA40B",
            "z6wuc4MY2ZtXOQK"));
    public static String bookYear(Book b) {
        if (b == null) return "2027";
        if (b.year != null && !b.year.isEmpty()) return b.year;
        if (b.url == null) return "2027";
        for (String t : TOKENS_2027) if (b.url.contains("/s/" + t + "/")) return "2027";
        return "2026";
    }
    /** Headline year for a class/version selection. */
    public static String yearFor(int cls, String version) {
        return (cls >= 1 && cls <= 5 && "bn".equals(version)) ? "2027" : "2026";
    }
    /** New 2027 books whose official PDFs are not in catalog yet:
     *  Class 4 English version + Class 6 both versions. Coming soon only. */
    public static List<Book> comingSoon2027(int cls, String version) {
        List<Book> out = new ArrayList<>();
        boolean bn = "bn".equals(version);
        // v1.0.2: English Version removed; Class 4 new books already in catalog.
        if (cls == 6) {
            out.add(new Book(6, version, "2027", bn ? "আনন্দময় শিক্ষা" : "Learning with Happiness", ""));
            out.add(new Book(6, version, "2027", bn ? "আমার কারিগরি শিক্ষা" : "My Technical Education", ""));
        }
        return out;
    }
    public static boolean isComingSoon(Book b) {
        return b != null && (b.url == null || b.url.isEmpty());
    }
    /** v1.0.2 guide rows: group = "Guide:<category>", subject = guide title.
     *  Textbooks keep their NCTB group (General/Science/...). */
    public static boolean isGuide(Book b) {
        return b != null && b.group != null && b.group.startsWith("Guide:");
    }
    public static String guideCategory(Book b) {
        return isGuide(b) ? b.group.substring(6) : "";
    }
    /** v1.0.5: Class 9 and 10 share one SSC textbook set. Canonical
     *  page is class 9; class-10 rows stay in catalog (remote validator
     *  needs every class) but are duplicates in lists. */
    public static int canonicalClass(int cls) { return cls == 10 ? 9 : cls; }
    public static boolean isClass10Twin(Book b) {
        return b != null && b.cls == 10 && !isGuide(b);
    }
    /** Guide section: CQ, MCQ or Suggestion (explicit catalog col 7
     *  wins; otherwise classified from the real file title). */
    public static String guideSection(Book g) {
        if (g == null) return "Suggestion";
        String sec = g.section == null ? "" : g.section.trim();
        if (sec.equalsIgnoreCase("CQ")) return "CQ";
        if (sec.equalsIgnoreCase("MCQ")) return "MCQ";
        if (sec.equalsIgnoreCase("Suggestion")) return "Suggestion";
        if (sec.equalsIgnoreCase("Chapter")) return "Chapter";
        if (sec.equalsIgnoreCase("Supplement")) return "Supplement";
        if (sec.equalsIgnoreCase("Test")) return "Test";
        if (sec.equalsIgnoreCase("Board")) return "Board";
        if (sec.equalsIgnoreCase("Admission")) return "Admission";
        String t = g.subject.toUpperCase(java.util.Locale.ROOT);
        if (t.contains("MCQ")) return "MCQ";
        if (t.contains("CQ") || t.contains(" BQ") || t.contains("CHAPTER WISE")
                || t.contains("CHAPTERWISE")) return "CQ";
        return "Suggestion"; // SAQ, writing, gap, grammar, model, practice, suggestion
    }
    private static String guideBase(Book g) {
        String t = g.subject;
        int i = t.indexOf(" \u2013 ");
        if (i < 0) i = t.indexOf(" - ");
        return (i > 0 ? t.substring(0, i) : t).trim();
    }
    private static boolean guideMatches(Book g, Book text) {
        if (!g.guideKey.isEmpty()) return g.guideKey.equals(text.subject);
        String base = guideBase(g);
        if (base.equals(text.subject)) return true;
        // nctbguide titles name the short subject, textbooks the full one
        if (base.equals("\u09ac\u09be\u0982\u09b2\u09be"))
            return text.subject.contains("\u09ac\u09be\u0982\u09b2\u09be");
        if (base.equals("English")) return text.subject.startsWith("English");
        if (base.contains("\u0987\u09b8\u09b2\u09be\u09ae"))
            return text.subject.contains("\u0987\u09b8\u09b2\u09be\u09ae");
        if (base.equals("\u09ac\u09bf\u099c\u09cd\u099e\u09be\u09a8"))
            return text.subject.equals("\u09ac\u09bf\u099c\u09cd\u099e\u09be\u09a8")
                    || text.subject.equals("\u09aa\u09cd\u09b0\u09be\u09a5\u09ae\u09bf\u0995 \u09ac\u09bf\u099c\u09cd\u099e\u09be\u09a8");
        return g.subject.equals(text.subject) || g.subject.startsWith(text.subject + " ")
                || g.subject.startsWith(text.subject + "\u2014")
                || g.subject.startsWith(text.subject + "-");
    }
    /** All guide files for a textbook (CQ/MCQ/Suggestion), catalog order.
     *  The old Guide:guide alias rows duplicate a britti file URL and are
     *  excluded so no file shows twice. */
    public static List<Book> guidesFor(List<Book> all, Book text) {
        List<Book> out = new ArrayList<>();
        if (all == null || text == null || isGuide(text)) return out;
        java.util.Set<String> urls = new java.util.HashSet<>();
        for (Book g : all) {
            if (!isGuide(g) || canonicalClass(g.cls) != canonicalClass(text.cls)) continue;
            if (guideCategory(g).equals("guide") && g.section.isEmpty()) continue; // alias dup
            if (!guideMatches(g, text)) continue;
            if (urls.add(g.url)) out.add(g);
        }
        return out;
    }
    /** Guide paired with a textbook (first of guidesFor, for meta/✓). */
    public static Book guideFor(List<Book> all, Book text) {
        List<Book> gs = guidesFor(all, text);
        if (!gs.isEmpty()) return gs.get(0);
        if (all == null || text == null || isGuide(text)) return null;
        for (Book g : all) {
            if (!isGuide(g) || g.cls != text.cls) continue;
            if (g.subject.equals(text.subject) || g.subject.startsWith(text.subject + " ")
                    || g.subject.startsWith(text.subject + "\u2014") || g.subject.startsWith(text.subject + "-"))
                return g;
        }
        return null;
    }
    /** True when an NCTB page announces the 2027 academic-year book list. */
    public static boolean detect2027(String html) {
        if (html == null) return false;
        return html.contains("২০২৭ শিক্ষাবর্ষ") || html.contains("2027 শিক্ষাবর্ষ")
                || html.toLowerCase(java.util.Locale.ROOT).contains("2027 academic year");
    }
    /** Re-check NCTB at most once a day. */
    public static boolean shouldCheck2027(long lastCheckMs, long nowMs) {
        return lastCheckMs <= 0 || nowMs - lastCheckMs >= 24L * 3600 * 1000;
    }


    // ---- v1.0.1: remote catalog (book-list fixes without an app update) ----
    /** Remote catalog file format. Header lines in catalog.tsv:
     *  # pathyaboi-catalog-format: 1
     *  # pathyaboi-catalog-version: N   (only ever increases)
     *  # pathyaboi-catalog-date: YYYY-MM-DD
     *  Rows: class, version, group, subject, url, year(optional). */
    public static final int CATALOG_FORMAT = 1;
    public static final int BUNDLED_CATALOG_VERSION = 4;
    public static final String BUNDLED_CATALOG_DATE = "2026-12-28";
    public static final class CatalogMeta {
        public final int format, version; public final String date;
        public CatalogMeta(int format, int version, String date) {
            this.format = format; this.version = version; this.date = date == null ? "" : date;
        }
    }
    public static CatalogMeta parseCatalogMeta(String tsv) {
        int format = 0, version = 0; String date = "";
        if (tsv != null) for (String line : tsv.split("\n")) {
            String t = line.trim();
            if (!t.startsWith("#")) { if (!t.isEmpty()) break; else continue; }
            String body = t.substring(1).trim();
            int colon = body.indexOf(':'); if (colon < 0) continue;
            String key = body.substring(0, colon).trim(), val = body.substring(colon + 1).trim();
            try {
                if (key.equals("pathyaboi-catalog-format")) format = Integer.parseInt(val);
                else if (key.equals("pathyaboi-catalog-version")) version = Integer.parseInt(val);
                else if (key.equals("pathyaboi-catalog-date")) date = val;
            } catch (NumberFormatException ignored) {}
        }
        return new CatalogMeta(format, version, date);
    }
    /** Book URL only: https on gov.bd (NCTB textbooks) or nctbguide.com
     *  (guides, Mohammad's chosen source v1.0.2). A remote catalog can
     *  never point downloads at any other site. */
    public static boolean isOfficialBookUrl(String u) {
        if (u == null || !u.startsWith("https://")) return false;
        String rest = u.substring(8);
        int slash = rest.indexOf('/');
        String host = (slash >= 0 ? rest.substring(0, slash) : rest).toLowerCase(java.util.Locale.ROOT);
        int colon = host.indexOf(':'); if (colon >= 0) host = host.substring(0, colon);
        return host.equals("gov.bd") || host.endsWith(".gov.bd")
                || host.equals("nctbguide.com") || host.endsWith(".nctbguide.com")
                || host.equals("drive.google.com") || host.equals("drive.usercontent.google.com");
    }
    /** v1.0.6 talimit guides live on Google Drive. Extract file id
     *  from drive.google.com/file/d/ID/... or ?id=ID forms. */
    public static String driveFileId(String u) {
        if (u == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("drive\\.google\\.com/(?:file/d/|open\\?id=|uc\\?[^ ]*id=)([A-Za-z0-9_-]{10,})")
                .matcher(u);
        if (m.find()) return m.group(1);
        m = java.util.regex.Pattern.compile("drive\\.usercontent\\.google\\.com/download\\?[^ ]*id=([A-Za-z0-9_-]{10,})").matcher(u);
        return m.find() ? m.group(1) : "";
    }
    public static boolean isDriveUrl(String u) { return !driveFileId(u).isEmpty(); }
    /** Direct download with confirm=t (skips Drive virus-scan page);
     *  quota-blocked files still return HTML, caught by PDF check. */
    public static String effectiveDownloadUrl(String u) {
        String id = driveFileId(u);
        if (!id.isEmpty()) return "https://drive.usercontent.google.com/download?id=" + id
                + "&export=download&confirm=t";
        return u;
    }
    /** Validate a downloaded catalog before it may replace the current one.
     *  Returns its books, or null to keep the current catalog untouched:
     *  right format, newer version, near-complete rows for every class,
     *  unique book identities, official URLs only. */
    public static List<Book> validateRemoteCatalog(String tsv, int currentVersion) {
        if (tsv == null || tsv.length() < 1000 || tsv.length() > 2097152) return null;
        CatalogMeta meta = parseCatalogMeta(tsv);
        if (meta.format != CATALOG_FORMAT) return null;
        if (meta.version <= currentVersion) return null;
        List<Book> books = parseCatalog(tsv);
        if (books.size() < 150) return null; // v1.0.2 Bangla-only + guides
        java.util.Set<String> ids = new java.util.HashSet<>();
        boolean[] classSeen = new boolean[13];
        for (Book b : books) {
            if (!isOfficialBookUrl(b.url)) return null;
            if (!ids.add(b.id())) return null;
            classSeen[b.cls] = true;
        }
        for (int c = 1; c <= 12; c++) if (!classSeen[c]) return null;
        return books;
    }
    /** Cached remote catalog wins only when strictly newer than bundled,
     *  so an app update shipping a newer list is never rolled back. */
    public static boolean useCachedCatalog(int cachedVersion, int bundledVersion) {
        return cachedVersion > bundledVersion;
    }
    /** Check for a newer book list at most every 6 hours (small file). */
    public static boolean shouldCheckCatalog(long lastCheckMs, long nowMs) {
        return lastCheckMs <= 0 || nowMs - lastCheckMs >= 6L * 3600 * 1000;
    }

    public static List<Book> filter(List<Book> all, int cls, String version) {
        List<Book> out = new ArrayList<>();
        for (Book b : all) if (b.cls == cls && b.version.equals(version)) out.add(b);
        return out;
    }

    /** Accept any historical spelling of the version choice. */
    public static String normalizeVersion(String v) {
        if (v == null) return "";
        String s = v.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.equals("bn") || s.equals("bangla") || s.equals("bengali") || s.contains("বাংলা")) return "bn";
        if (s.equals("en") || s.equals("english") || s.contains("ইংরেজি")) return "en";
        return "";
    }

    // ---- v1.6 onboarding + landscape spread ----
    /** Fresh install only: no setup done and no class chosen yet.
     *  Existing users (class set in any earlier version) never see it. */
    public static boolean needsOnboarding(boolean setupDone, int savedClass) {
        return !setupDone && (savedClass < 1 || savedClass > 12);
    }
    /** Left page of the open-book spread containing page (0-based).
     *  Cover (page 1) stands alone; then 2-3, 4-5, ... like a real book. */
    public static int spreadLeft(int page, int count) {
        int p = clampPage(page, count);
        if (p == 0) return 0;
        return (p % 2 == 1) ? p : p - 1;
    }
    /** Right page of the spread, or -1 when the left page stands alone. */
    public static int spreadRight(int page, int count) {
        int left = spreadLeft(page, count);
        if (left == 0) return -1;
        return left + 1 < count ? left + 1 : -1;
    }
    /** First page of the next/previous spread (dir +1/-1), clamped. */
    public static int spreadStep(int page, int dir, int count) {
        int left = spreadLeft(page, count);
        if (dir > 0) {
            int next = left == 0 ? 1 : left + 2;
            return next < count ? next : left;
        }
        if (left == 0) return 0;
        return left <= 1 ? 0 : left - 2;
    }

    /** Flow: 0=ask class, 2=subjects. v1.0.2: no version step. */
    public static int flowStep(int savedClass, String savedVersion) {
        if (savedClass < 1 || savedClass > 12) return 0;
        return 2;
    }

    public static int clampPage(int page, int pageCount) {
        if (pageCount <= 0) return 0;
        return Math.max(0, Math.min(page, pageCount - 1));
    }

    /** Toggle bookmark in a sorted set stored as comma list. Returns new csv. */
    public static String toggleBookmark(String csv, int page) {
        TreeSet<Integer> set = parseBookmarks(csv);
        if (!set.remove(page)) set.add(page);
        StringBuilder sb = new StringBuilder();
        for (int p : set) { if (sb.length() > 0) sb.append(','); sb.append(p); }
        return sb.toString();
    }

    public static TreeSet<Integer> parseBookmarks(String csv) {
        TreeSet<Integer> set = new TreeSet<>();
        if (csv == null || csv.isEmpty()) return set;
        for (String s : csv.split(",")) {
            try { int p = Integer.parseInt(s.trim()); if (p >= 0) set.add(p); }
            catch (NumberFormatException ignored) {}
        }
        return set;
    }

    public static boolean isPdfHeader(byte[] b) {
        return b != null && b.length >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F';
    }

    public static String classLabel(int cls, boolean bangla) {
        String[] bn = {"","১ম","২য়","৩য়","৪র্থ","৫ম","৬ষ্ঠ","৭ম","৮ম","৯ম","১০ম","১১শ","১২শ"};
        if (bangla && cls >= 1 && cls <= 12) return bn[cls] + " শ্রেণি";
        return "Class " + cls;
    }

    // ---- v1.1: highlights, progress, streak, search ----
    /** One marker stroke in normalized page coords (0..1). */
    public static final class Stroke {
        public final int color; public final float width; // width as fraction of page width
        public final java.util.List<float[]> pts = new ArrayList<>();
        public Stroke(int color, float width) { this.color = color; this.width = width; }
    }
    /** Encode strokes: colorHex,width:x,y;x,y|colorHex,width:... */
    public static String encodeStrokes(java.util.List<Stroke> strokes) {
        StringBuilder sb = new StringBuilder();
        for (Stroke st : strokes) {
            if (st.pts.isEmpty()) continue;
            if (sb.length() > 0) sb.append('|');
            sb.append(Integer.toHexString(st.color)).append(',').append(st.width).append(':');
            for (int i = 0; i < st.pts.size(); i++) {
                if (i > 0) sb.append(';');
                sb.append(round4(st.pts.get(i)[0])).append(',').append(round4(st.pts.get(i)[1]));
            }
        }
        return sb.toString();
    }
    private static float round4(float v) { return Math.round(v * 10000f) / 10000f; }
    public static java.util.List<Stroke> decodeStrokes(String s) {
        java.util.List<Stroke> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split("\\|")) {
            try {
                int colon = part.indexOf(':'); if (colon < 0) continue;
                String[] head = part.substring(0, colon).split(",");
                Stroke st = new Stroke((int) Long.parseLong(head[0], 16), Float.parseFloat(head[1]));
                for (String pt : part.substring(colon + 1).split(";")) {
                    String[] xy = pt.split(",");
                    if (xy.length == 2) st.pts.add(new float[]{
                        clamp01(Float.parseFloat(xy[0])), clamp01(Float.parseFloat(xy[1]))});
                }
                if (!st.pts.isEmpty()) out.add(st);
            } catch (Exception ignored) {}
        }
        return out;
    }
    public static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }
    /** Screen point -> normalized page point given page rect on screen. */
    public static float[] toPage(float sx, float sy, float rx, float ry, float rw, float rh) {
        if (rw <= 0 || rh <= 0) return new float[]{0, 0};
        return new float[]{clamp01((sx - rx) / rw), clamp01((sy - ry) / rh)};
    }
    /** Index of stroke within tol (normalized) of point, or -1. */
    public static int strokeNear(java.util.List<Stroke> strokes, float x, float y, float tol) {
        for (int i = strokes.size() - 1; i >= 0; i--)
            for (float[] pt : strokes.get(i).pts) {
                float dx = pt[0] - x, dy = pt[1] - y;
                if (dx * dx + dy * dy <= tol * tol) return i;
            }
        return -1;
    }
    public static int progressPercent(int page, int total) {
        if (total <= 0) return -1;
        return Math.max(0, Math.min(100, (int) Math.round((page + 1) * 100.0 / total)));
    }
    /** Streak of consecutive study days ending today or yesterday. Days = epoch days. */
    public static int streak(java.util.Set<Long> days, long today) {
        long d = days.contains(today) ? today : today - 1;
        int n = 0; while (days.contains(d)) { n++; d--; } return n;
    }
    // ---- v1.5.3 day-based study time + daily goal ----
    public static final int[] GOAL_OPTIONS = {15,30,45,60,90,120};
    public static int validGoalMin(int m) { return Math.max(5, Math.min(600, m)); }
    /** Local calendar epoch-day for a timestamp (offset incl. DST at that instant). */
    public static long localEpochDay(long millis, int offsetMillis) {
        return Math.floorDiv(millis + offsetMillis, 86400000L);
    }
    /** Last 7 epoch-days ending today, oldest first. */
    public static long[] last7Days(long today) {
        long[] d = new long[7]; for (int i=0;i<7;i++) d[i]=today-6+i; return d;
    }
    public static int goalPercent(long todaySec, int goalMin) {
        if (goalMin<=0) return 0;
        return Math.max(0, Math.min(100, (int)Math.round(todaySec*100.0/(goalMin*60L))));
    }
    public static boolean matches(Book b, String q) {
        if (q == null || q.trim().isEmpty()) return true;
        String s = q.trim().toLowerCase(java.util.Locale.ROOT);
        return b.subject.toLowerCase(java.util.Locale.ROOT).contains(s)
            || b.group.toLowerCase(java.util.Locale.ROOT).contains(s)
            || ("class " + b.cls).contains(s);
    }
    public static String subjectIcon(String subject) {
        String s = subject.toLowerCase(java.util.Locale.ROOT);
        if (s.contains("গণিত") || s.contains("math")) return "➗";
        if (s.contains("বিজ্ঞান") || s.contains("science") || s.contains("পদার্থ") || s.contains("physics")
                || s.contains("রসায়ন") || s.contains("chemistry") || s.contains("জীব") || s.contains("biology")) return "🔬";
        if (s.contains("english")) return "🔤";
        if (s.contains("বাংলা") || s.contains("bangla") || s.contains("সাহিত্য")) return "📖";
        if (s.contains("তথ্য") || s.contains("ict") || s.contains("computer")) return "💻";
        if (s.contains("বাংলাদেশ") || s.contains("বিশ্ব") || s.contains("social") || s.contains("ভূগোল") || s.contains("geography")) return "🌍";
        if (s.contains("ইসলাম") || s.contains("islam") || s.contains("ধর্ম") || s.contains("religion")
                || s.contains("হিন্দু") || s.contains("বৌদ্ধ") || s.contains("খ্রিষ্ট")) return "🕌";
        if (s.contains("শারীরিক") || s.contains("physical") || s.contains("স্বাস্থ্য") || s.contains("health")) return "🏃";
        if (s.contains("কৃষি") || s.contains("agriculture")) return "🌱";
        if (s.contains("চারু") || s.contains("কারু") || s.contains("art")) return "🎨";
        if (s.contains("গার্হস্থ্য") || s.contains("home")) return "🏠";
        if (s.contains("হিসাব") || s.contains("accounting") || s.contains("ব্যবসায়") || s.contains("business")
                || s.contains("অর্থনীতি") || s.contains("economics") || s.contains("ফিন্যান্স") || s.contains("finance")) return "💼";
        if (s.contains("ইতিহাস") || s.contains("history")) return "🏛";
        return "📘";
    }
    // ---- v1.1.1: type-tolerant prefs reads (never crash on old/corrupt data) ----
    public static int asInt(Object v, int def) {
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof String) try { return Integer.parseInt(((String) v).trim()); } catch (Exception e) { return def; }
        return def;
    }
    public static long asLong(Object v, long def) {
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) try { return Long.parseLong(((String) v).trim()); } catch (Exception e) { return def; }
        return def;
    }
    public static boolean asBool(Object v, boolean def) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof String) return Boolean.parseBoolean(((String) v).trim());
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return def;
    }
    public static String asString(Object v, String def) {
        if (v == null) return def;
        return v instanceof String ? (String) v : String.valueOf(v);
    }
    public static java.util.Set<String> asStringSet(Object v) {
        java.util.Set<String> out = new java.util.HashSet<>();
        if (v instanceof java.util.Set) {
            for (Object o : (java.util.Set<?>) v) if (o != null) out.add(String.valueOf(o));
        } else if (v instanceof String && !((String) v).isEmpty()) {
            for (String part : ((String) v).split(",")) if (!part.trim().isEmpty()) out.add(part.trim());
        }
        return out;
    }
    // ---- v1.2: live download + real cover thumbnail ----
    /** Download percent 0..100; 0 when total unknown. */
    public static int percent(long done, long total) {
        if (total <= 0 || done <= 0) return 0;
        return (int) Math.max(0, Math.min(100, done * 100 / total));
    }
    /** Cached cover-thumbnail filename for a book (stable, distinct per book). */
    public static String coverName(Book b) {
        return b.fileName().replace(".pdf", "_cover.jpg");
    }
    /** Bundled pre-download cover asset: covers/<share-token>.jpg from the
     *  official egovcloud URL (.../s/<token>/download). Same PDF shared by
     *  several catalog rows shares one cover. Fallback: stable hash name. */
    public static String coverAsset(Book b) {
        String tok = shareToken(b == null ? "" : b.url);
        if (!tok.isEmpty()) return "covers/" + tok + ".jpg";
        return "covers/" + (b == null ? "none" : "url_" + Integer.toHexString(b.url.hashCode() & 0x7fffffff)) + ".jpg";
    }
    /** Share token from an egovcloud URL, or "" if none. */
    public static String shareToken(String url) {
        if (url == null) return "";
        int i = url.indexOf("/s/");
        if (i < 0) return "";
        String rest = url.substring(i + 3);
        int j = rest.indexOf('/');
        String tok = j >= 0 ? rest.substring(0, j) : rest;
        return tok.matches("[A-Za-z0-9_-]{6,}") ? tok : "";
    }
    /** Parallel connections for a download of this size (server throttles
     *  per connection, measured ~3x aggregate with 4 chunks). */
    public static int chunkCount(long total) {
        if (total < 4L * 1048576) return 1;
        if (total < 12L * 1048576) return 2;
        return 4;
    }
    /** [start, endInclusive] of chunk i of n covering total bytes. */
    public static long[] chunkRange(long total, int n, int i) {
        long size = (total + n - 1) / n;
        long start = size * i;
        long end = Math.min(total - 1, start + size - 1);
        return new long[]{start, end};
    }
    /** Top offset centring a page vertically; tall pages start at top (scroll). */
    public static float centeredTop(float viewH, float pageH) {
        return pageH < viewH ? (viewH - pageH) / 2f : 0f;
    }
    /** Age from profile input: 3..100 valid, else -1. Bangla digits ok. */
    public static int parseAge(String s) {
        if (s == null) return -1;
        StringBuilder sb = new StringBuilder();
        for (char c : s.trim().toCharArray()) {
            if (c >= '0' && c <= '9') sb.append(c);
            else if (c >= '\u09E6' && c <= '\u09EF') sb.append((char) ('0' + c - '\u09E6'));
            else return -1;
        }
        if (sb.length() == 0 || sb.length() > 3) return -1;
        int age = Integer.parseInt(sb.toString());
        return (age >= 3 && age <= 100) ? age : -1;
    }
    public static String formatStudy(long sec) {
        if (sec < 60) return sec + " sec";
        if (sec < 3600) return (sec / 60) + " mins";
        return String.format(java.util.Locale.US, "%.1f hrs", sec / 3600.0);
    }
    // ---- v1.0.4 study tools (offline, pure logic) ----
    public static String toBanglaDigits(String s){ if(s==null)return ""; StringBuilder b=new StringBuilder(); for(char c:s.toCharArray()) b.append(c>='0'&&c<='9'?(char)('\u09E6'+c-'0'):c); return b.toString(); }
    public static String toEnglishDigits(String s){ if(s==null)return ""; StringBuilder b=new StringBuilder(); for(char c:s.toCharArray()) b.append(c>='\u09E6'&&c<='\u09EF'?(char)('0'+c-'\u09E6'):c); return b.toString(); }
    public static double parseNumber(String s){ if(s==null) return Double.NaN; try{return Double.parseDouble(toEnglishDigits(s).replace(",","").trim());}catch(Exception e){return Double.NaN;} }
    public static String formatNumber(double v){ if(Double.isNaN(v)||Double.isInfinite(v))return "—"; if(v==Math.rint(v)&&Math.abs(v)<1e15)return String.valueOf((long)v); String t=String.format(java.util.Locale.US,"%.6f",v); while(t.contains(".")&&t.endsWith("0"))t=t.substring(0,t.length()-1); if(t.endsWith("."))t=t.substring(0,t.length()-1); return t; }
    /** Safe calculator: + - × ÷ * / % ^ parentheses, decimals, Bangla digits. NaN on error. */
    public static double evalCalc(String expr){
        if(expr==null||expr.trim().isEmpty()||expr.length()>200) return Double.NaN;
        String e=toEnglishDigits(expr).replace("×","*").replace("÷","/").replace("−","-").replace(",","");
        final int[] pos={0};
        java.util.function.Supplier<Double> parseExpr=new java.util.function.Supplier<Double>(){
            public Double get(){ double v=term(); while(true){ skip(); if(eat('+'))v+=term(); else if(eat('-'))v-=term(); else return v; } }
            double term(){ double v=power(); while(true){ skip(); if(eat('*'))v*=power(); else if(eat('/')){double d=power(); if(d==0)return Double.NaN; v/=d;} else if(eat('%')){double d=power(); if(d==0)return Double.NaN; v%=d;} else return v; } }
            double power(){ double v=atom(); skip(); if(eat('^')){double ex=power(); return Math.pow(v,ex);} return v; }
            double atom(){ skip(); if(eat('+'))return atom(); if(eat('-'))return -atom(); if(eat('(')){double v=get(); skip(); if(!eat(')'))return Double.NaN; return v;}
                int st=pos[0]; boolean dot=false,dig=false; while(pos[0]<e.length()){char c=e.charAt(pos[0]); if(c>='0'&&c<='9'){dig=true;pos[0]++;} else if(c=='.'&&!dot){dot=true;pos[0]++;} else break;}
                if(!dig)return Double.NaN; try{return Double.parseDouble(e.substring(st,pos[0]));}catch(Exception ex){return Double.NaN;} }
            void skip(){ while(pos[0]<e.length()&&e.charAt(pos[0])==' ')pos[0]++; }
            boolean eat(char c){ skip(); if(pos[0]<e.length()&&e.charAt(pos[0])==c){pos[0]++;return true;} return false; }
        };
        double v=parseExpr.get(); while(pos[0]<e.length()&&e.charAt(pos[0])==' ')pos[0]++;
        return pos[0]==e.length()&&!Double.isInfinite(v)?v:Double.NaN;
    }
    private static final String[] EN_ONES={"zero","one","two","three","four","five","six","seven","eight","nine","ten","eleven","twelve","thirteen","fourteen","fifteen","sixteen","seventeen","eighteen","nineteen"};
    private static final String[] EN_TENS={"","","twenty","thirty","forty","fifty","sixty","seventy","eighty","ninety"};
    private static String enBelow1000(long n){ StringBuilder b=new StringBuilder(); if(n>=100){b.append(EN_ONES[(int)(n/100)]).append(" hundred"); n%=100; if(n>0)b.append(" ");} if(n>=20){b.append(EN_TENS[(int)(n/10)]); if(n%10>0)b.append("-").append(EN_ONES[(int)(n%10)]);} else if(n>0)b.append(EN_ONES[(int)n]); return b.toString(); }
    public static String numberWordsEn(long n){ if(n<0)return "minus "+numberWordsEn(-n); if(n==0)return "zero"; String[] scales={"","thousand","million","billion","trillion"}; java.util.List<String> parts=new ArrayList<>(); int i=0; while(n>0&&i<scales.length){ long chunk=n%1000; if(chunk>0)parts.add(0,enBelow1000(chunk)+(scales[i].isEmpty()?"":" "+scales[i])); n/=1000;i++; } return String.join(" ",parts); }
    private static final String[] BN_ONES={"শূন্য","এক","দুই","তিন","চার","পাঁচ","ছয়","সাত","আট","নয়","দশ","এগারো","বারো","তেরো","চৌদ্দ","পনেরো","ষোলো","সতেরো","আঠারো","উনিশ","বিশ","একুশ","বাইশ","তেইশ","চব্বিশ","পঁচিশ","ছাব্বিশ","সাতাশ","আটাশ","উনত্রিশ","ত্রিশ","একত্রিশ","বত্রিশ","তেত্রিশ","চৌত্রিশ","পঁয়ত্রিশ","ছত্রিশ","সাঁইত্রিশ","আটত্রিশ","উনচল্লিশ","চল্লিশ","একচল্লিশ","বিয়াল্লিশ","তেতাল্লিশ","চুয়াল্লিশ","পঁয়তাল্লিশ","ছেচল্লিশ","সাতচল্লিশ","আটচল্লিশ","উনপঞ্চাশ","পঞ্চাশ","একান্ন","বাহান্ন","তিপ্পান্ন","চুয়ান্ন","পঞ্চান্ন","ছাপ্পান্ন","সাতান্ন","আটান্ন","উনষাট","ষাট","একষট্টি","বাষট্টি","তেষট্টি","চৌষট্টি","পঁয়ষট্টি","ছেষট্টি","সাতষট্টি","আটষট্টি","উনসত্তর","সত্তর","একাত্তর","বাহাত্তর","তিয়াত্তর","চুয়াত্তর","পঁচাত্তর","ছিয়াত্তর","সাতাত্তর","আটাত্তর","উনআশি","আশি","একাশি","বিরাশি","তিরাশি","চুরাশি","পঁচাশি","ছিয়াশি","সাতাশি","আটাশি","উননব্বই","নব্বই","একানব্বই","বিরানব্বই","তিরানব্বই","চুরানব্বই","পঁচানব্বই","ছিয়ানব্বই","সাতানব্বই","আটানব্বই","নিরানব্বই"};
    private static String bnBelow1000(long n){ StringBuilder b=new StringBuilder(); if(n>=100){b.append(BN_ONES[(int)(n/100)]).append(" শত"); n%=100; if(n>0)b.append(" ");} if(n>0)b.append(BN_ONES[(int)n]); return b.toString(); }
    /** Bangla words, lakh/crore system. */
    public static String numberWordsBn(long n){ if(n<0)return "ঋণাত্মক "+numberWordsBn(-n); if(n==0)return BN_ONES[0]; java.util.List<String> parts=new ArrayList<>(); long crore=n/10000000; n%=10000000; long lakh=n/100000; n%=100000; long hajar=n/1000; n%=1000; if(crore>0)parts.add(numberWordsBn(crore)+" কোটি"); if(lakh>0)parts.add(BN_ONES[(int)lakh]+" লক্ষ"); if(hajar>0)parts.add(BN_ONES[(int)hajar]+" হাজার"); if(n>0)parts.add(bnBelow1000(n)); return String.join(" ",parts); }
    public static double percentOf(double pct,double of){ return pct*of/100.0; }
    public static double whatPercent(double part,double total){ return total==0?Double.NaN:part*100.0/total; }
    public static double percentChange(double from,double to){ return from==0?Double.NaN:(to-from)*100.0/from; }
    /** Unit factors to base. Categories: length(m) weight(kg) area(sqm) volume(litre). Temp handled separately. */
    public static double unitFactor(String cat,String unit){
        java.util.Map<String,Double> m=new java.util.HashMap<>();
        if("length".equals(cat)){m.put("km",1000.0);m.put("m",1.0);m.put("cm",0.01);m.put("mm",0.001);m.put("mile",1609.344);m.put("yard",0.9144);m.put("foot",0.3048);m.put("inch",0.0254);}
        else if("weight".equals(cat)){m.put("tonne",1000.0);m.put("kg",1.0);m.put("g",0.001);m.put("mg",0.000001);m.put("pound",0.45359237);m.put("ounce",0.028349523125);m.put("mound",37.3242);m.put("seer",0.933105);}
        else if("area".equals(cat)){m.put("sqkm",1000000.0);m.put("hectare",10000.0);m.put("acre",4046.8564224);m.put("bigha",1337.803776);m.put("katha",66.8901888);m.put("decimal",40.468564224);m.put("sqm",1.0);m.put("sqft",0.09290304);}
        else if("volume".equals(cat)){m.put("litre",1.0);m.put("ml",0.001);m.put("cubicm",1000.0);m.put("gallon",3.785411784);}
        Double f=m.get(unit); return f==null?Double.NaN:f;
    }
    public static double convertUnit(String cat,double v,String from,String to){
        if("temp".equals(cat)){ double c="F".equals(from)?(v-32)*5/9:"K".equals(from)?v-273.15:v; return "F".equals(to)?c*9/5+32:"K".equals(to)?c+273.15:c; }
        double a=unitFactor(cat,from),b=unitFactor(cat,to); if(Double.isNaN(a)||Double.isNaN(b)||b==0)return Double.NaN; return v*a/b;
    }

    // ---- v1.5: continuous reader, voice notes, update check ----
    /** Page whose centre is nearest the viewport centre in continuous mode. */
    public static int continuousPage(float scroll, float viewH, float pageH, float gap, int count) {
        if (count <= 0 || pageH <= 0) return 0;
        float stride = pageH + gap;
        int p = (int) Math.floor((scroll + viewH / 2f) / stride);
        return clampPage(p, count);
    }
    /** Scroll offset that puts page p at the top (with small pad). */
    public static float continuousOffset(int p, float pageH, float gap, float viewH, int count) {
        if (count <= 0) return 0;
        float total = count * pageH + Math.max(0, count - 1) * gap;
        float max = Math.max(0, total - viewH);
        return Math.max(0, Math.min(max, p * (pageH + gap)));
    }
    public static float clampZoom(float z) { return Math.max(1f, Math.min(3f, z)); }
    /** Voice-note filename, stable per book+page, app-private. */
    public static String voiceFileName(String bookId, int page) {
        int h = (bookId == null ? "" : bookId).hashCode();
        return "voice_" + Integer.toHexString(h & 0x7fffffff) + "_" + Math.max(0, page) + ".m4a";
    }
    public static String formatDuration(int sec) {
        sec = Math.max(0, Math.min(3600, sec));
        return (sec / 60) + ":" + String.format(java.util.Locale.US, "%02d", sec % 60);
    }
    /** Compare dotted versions: >0 if a newer than b. Leading v ignored. */
    public static int compareVersion(String a, String b) {
        int[] x = versionParts(a), y = versionParts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = (i < x.length ? x[i] : 0) - (i < y.length ? y[i] : 0);
            if (d != 0) return d;
        }
        return 0;
    }
    private static int[] versionParts(String v) {
        if (v == null) return new int[0];
        String s = v.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.startsWith("v")) s = s.substring(1);
        java.util.List<Integer> out = new ArrayList<>();
        for (String part : s.split("[^0-9]+")) {
            if (part.isEmpty()) continue;
            try { out.add(Integer.parseInt(part)); } catch (Exception ignored) {}
            if (out.size() >= 4) break;
        }
        int[] r = new int[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }
    /** Fullscreen back: 1 = first press (hint/popup), 2 = second within 2s (exit). */
    public static int fullscreenBackAction(long lastAt, long now) {
        return (lastAt > 0 && now - lastAt <= 2000) ? 2 : 1;
    }
    /** Minimal GitHub latest-release parse: {tag, apkUrl, htmlUrl, notes} or null. */
    public static String[] parseGithubRelease(String json) {
        if (json == null || json.isEmpty()) return null;
        String tag = jsonString(json, "tag_name");
        if (tag.isEmpty()) return null;
        String html = jsonString(json, "html_url");
        String body = jsonString(json, "body");
        String apk = "";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.apk)\"").matcher(json);
        if (m.find()) apk = m.group(1).replace("\\/", "/");
        return new String[]{tag, apk, html, body};
    }
    private static String jsonString(String json, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"" + key + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").matcher(json);
        if (!m.find()) return "";
        return m.group(1).replace("\\n", "\n").replace("\\r", "")
                .replace("\\\"", "\"").replace("\\/", "/").replace("\\\\", "\\");
    }
}
