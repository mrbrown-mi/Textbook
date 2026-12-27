package com.textbook.pathyaboi;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** Pure logic: catalog parsing, flow, reader state. Unit-tested. */
public final class Logic {
    private Logic() {}

    public static final class Book {
        public final int cls; public final String version, group, subject, url;
        public Book(int cls, String version, String group, String subject, String url) {
            this.cls = cls; this.version = version; this.group = group;
            this.subject = subject; this.url = url;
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
                out.add(new Book(cls, ver, grp.isEmpty() ? "-" : grp, sub, url));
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
     *  maths + Class 5 English govt-mirror links not yet listed, stay 2026)
     *  plus English-version shared Amar Bangla/English for Today rows. */
    private static final java.util.Set<String> TOKENS_2027 = new java.util.HashSet<>(
            java.util.Arrays.asList(
            "054LZTgWIbqhxYP","3kSl35Sf3de2lBz","4HJY5bYE9hi10ks","6gXex7W4RmtnBdf",
            "6ujIm4nXNxnCy4C","9xsDpDN0RIFaBYU","GXNreEhTX04G7eu","ISyM8TLkvlnLbwE",
            "KTHfhsmONFfg0qa","MCGYiUxrIx1a6S2","NsvYCgwZe00kSFI","NvwjL2qwVto6PFX",
            "PWWhrEX4OFvRysl","SZ0gxEV66uujVod","WHLZqDgcBSmFWK0","XaCea7jS2XgvUK0",
            "diLZNqQ3tXHyS4o","euO5nFKVjCpkwVe","fqo2S6csgGWsYKp","gxkn43A5AFez21Z",
            "hD5YmIPykGYAO04","hZESsJa2E31uSld","hk19tsMKeSaj0wh","oW1941uaQemlRqd",
            "p0B26toBhry5qoV","sU50m3DezBzvDG3","sbUhK3dw6ZPM6KE","uqBs8YWrK62KKiM",
            "uqPxMysWNgsy5vv","w1LaMCER0crl7V6","x4WvS529tIBH0H2","yH48laFC7UcA40B",
            "z6wuc4MY2ZtXOQK"));
    public static String bookYear(Book b) {
        if (b == null || b.url == null) return "2027";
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
        if (cls == 4 && !bn) {
            out.add(new Book(4, version, "2027", bn ? "খেলাধুলা" : "Sports", ""));
            out.add(new Book(4, version, "2027", bn ? "বাংলাদেশের সংস্কৃতি" : "Culture of Bangladesh", ""));
        }
        if (cls == 6) {
            out.add(new Book(6, version, "2027", bn ? "আনন্দময় শিক্ষা" : "Learning with Happiness", ""));
            out.add(new Book(6, version, "2027", bn ? "আমার কারিগরি শিক্ষা" : "My Technical Education", ""));
        }
        return out;
    }
    public static boolean isComingSoon(Book b) {
        return b != null && (b.url == null || b.url.isEmpty());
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

    /** Flow: 0=ask class, 1=ask version, 2=subjects. */
    public static int flowStep(int savedClass, String savedVersion) {
        if (savedClass < 1 || savedClass > 12) return 0;
        if (!"bn".equals(savedVersion) && !"en".equals(savedVersion)) return 1;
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
        return "covers/" + (b == null ? "none" : b.fileName().replace(".pdf", "")) + ".jpg";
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
