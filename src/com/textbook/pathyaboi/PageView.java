package com.textbook.pathyaboi;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

/** PDF page: fit-width/fit-page, pinch+double-tap zoom, pan, swipe/tap page turn,
 *  marker highlight strokes anchored in normalized page coordinates. */
public class PageView extends View {
    public interface Listener {
        void onSwipe(int dir);
        void onTapCenter();
        void onStrokesChanged();
        default void onPageChanged(int page) {}
        default void onNeedPages(int center) {}
        default void onStrokesChangedFor(int page) {}
    }
    // v1.5 continuous scrolling
    public boolean continuous;
    public int pageCount;
    public float aspect = 1.35f;
    public int currentPage;
    public final Map<Integer, Bitmap> bitmaps = new HashMap<>();
    public final Map<Integer, List<Logic.Stroke>> strokesMap = new HashMap<>();
    private float scrollY, panX, zoom = 1f;
    private OverScroller scroller;
    private int drawingPage = -1;
    public Listener listener;
    public boolean highlightMode, eraserMode, night, fitWidth = true, paperMode;
    public int penColor = 0x66FFEB3B;
    public float penWidth = 0.035f;

    private Bitmap bitmap;
    // v1.6 landscape open-book spread (single-page mode, landscape only)
    public boolean spread;
    public int spreadLeftPage, spreadRightPage = -1;
    private Bitmap bitmap2;
    public final List<Logic.Stroke> strokes2 = new ArrayList<>();
    private float spreadZoom = 1f, spreadPanX, spreadPanY;
    private int lastStrokePage = -1;
    private final Matrix matrix = new Matrix();
    private float scale = 1f;
    private final PointF last = new PointF();
    private boolean dragging, drawing;
    private Logic.Stroke current;
    public final List<Logic.Stroke> strokes = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;

    public PageView(Context c) {
        super(c);
        scroller = new OverScroller(c);
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                if (highlightMode) return false;
                // v1.0.4 pinch works in every mode (was single-page matrix
                // only, so continuous উপর-নিচে pinch did nothing).
                if (continuous) { zoomContinuous(d.getScaleFactor(), d.getFocusX(), d.getFocusY()); return true; }
                if (spread) { zoomSpread(d.getScaleFactor(), d.getFocusX(), d.getFocusY()); return true; }
                float ns = Math.max(1f, Math.min(5f, scale * d.getScaleFactor()));
                float f = ns / scale; scale = ns;
                matrix.postScale(f, f, d.getFocusX(), d.getFocusY());
                clampPan(); invalidate(); return true;
            }
        });
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (highlightMode) return false;
                if (continuous) {
                    if (zoom > 1.05f) zoomContinuous(1f / zoom, e.getX(), e.getY());
                    else zoomContinuous(2.2f, e.getX(), e.getY());
                    return true;
                }
                if (spread) {
                    if (spreadZoom > 1.05f) zoomSpread(1f / spreadZoom, e.getX(), e.getY());
                    else zoomSpread(2.2f, e.getX(), e.getY());
                    return true;
                }
                if (scale > 1.05f) resetZoom();
                else { scale = 2.2f; matrix.postScale(2.2f, 2.2f, e.getX(), e.getY()); clampPan(); invalidate(); }
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (highlightMode || scale > 1.05f || (continuous && zoom > 1.05f) || isSpreadZoomed()) return false;
                float x = e.getX() / Math.max(1, getWidth());
                if (x < 0.22f) { if (listener != null) listener.onSwipe(-1); }
                else if (x > 0.78f) { if (listener != null) listener.onSwipe(1); }
                else if (listener != null) listener.onTapCenter();
                return true;
            }
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (highlightMode) return false;
                if (continuous) {
                    // momentum scroll (zoomed or not); horizontal page-turn
                    // swipe never fires in continuous mode.
                    if (scroller != null && Math.abs(vy) > 400) {
                        scroller.fling(0, (int) scrollY, 0, (int) -vy, 0, 0,
                                0, (int) Math.max(0, maxScroll()));
                        invalidate(); return true;
                    }
                    return false;
                }
                if (scale <= 1.05f && !isSpreadZoomed() && listener != null
                        && Math.abs(vx) > 650 && Math.abs(vx) > Math.abs(vy) * 1.4f) {
                    listener.onSwipe(vx < 0 ? 1 : -1); return true;
                }
                return false;
            }
        });
    }

    public void setBitmap(Bitmap bm) { spread = false; bitmap2 = null; bitmap = bm; resetZoom(); }
    /** v1.6: two pages side by side. right=-1 -> cover/last page alone. */
    public void setSpread(int left, int right, Bitmap bmL, Bitmap bmR,
                          List<Logic.Stroke> sL, List<Logic.Stroke> sR) {
        spread = true; continuous = false;
        spreadLeftPage = left; spreadRightPage = right;
        bitmap = bmL; bitmap2 = bmR;
        strokes.clear(); if (sL != null) strokes.addAll(sL);
        strokes2.clear(); if (sR != null) strokes2.addAll(sR);
        spreadZoom = 1f; spreadPanX = 0; spreadPanY = 0; scale = 1f;
        invalidate();
    }
    public boolean isSpreadZoomed() { return spread && spreadZoom > 1.05f; }
    private void clampSpreadPan() {
        float mx = getWidth() * (spreadZoom - 1f) / 2f + getWidth() * 0.2f;
        float my = getHeight() * (spreadZoom - 1f) / 2f + getHeight() * 0.2f;
        spreadPanX = Math.max(-mx, Math.min(mx, spreadPanX));
        spreadPanY = Math.max(-my, Math.min(my, spreadPanY));
    }
    /** v1.0.4 zoom continuous keeping the focus point under the fingers. */
    public void zoomContinuous(float factor, float fx, float fy) {
        float oldW = pageW(), oldStride = pageH() + gap();
        float nz = Math.max(1f, Math.min(4f, zoom * factor));
        if (nz == zoom) { clampScroll(); invalidate(); return; }
        float u = oldW > 0 ? (fx - (getWidth() - oldW) / 2f - panX) / oldW : 0.5f;
        float contentY = scrollY + fy;
        zoom = nz;
        float newW = pageW(), newStride = pageH() + gap();
        panX = fx - (getWidth() - newW) / 2f - u * newW;
        scrollY = oldStride > 0 ? contentY * newStride / oldStride - fy : scrollY;
        if (zoom <= 1.001f) { zoom = 1f; panX = 0; }
        clampScroll(); invalidate();
    }
    public void zoomSpread(float factor, float fx, float fy) {
        float nz = Math.max(1f, Math.min(4f, spreadZoom * factor));
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float[] u = unzoomSpread(fx, fy);
        spreadZoom = nz;
        spreadPanX = fx - cx - (u[0] - cx) * spreadZoom;
        spreadPanY = fy - cy - (u[1] - cy) * spreadZoom;
        if (spreadZoom <= 1.001f) { spreadZoom = 1f; spreadPanX = 0; spreadPanY = 0; }
        clampSpreadPan(); invalidate();
    }
    public boolean isContinuousZoomed() { return continuous && zoom > 1.05f; }
    /** [leftRect, rightRect-or-null] in unzoomed view coords. */
    private RectF[] spreadRects() {
        float W = getWidth(), H = getHeight();
        float asp = bitmap != null ? (float) bitmap.getHeight() / Math.max(1, bitmap.getWidth()) : aspect;
        float gapPx = 10f * getResources().getDisplayMetrics().density;
        if (bitmap2 == null || spreadRightPage < 0) {
            float w = Math.min(W * 0.62f, H / asp), h = w * asp;
            if (h > H) { h = H; w = h / asp; }
            float x = (W - w) / 2f, y = (H - h) / 2f;
            return new RectF[]{new RectF(x, y, x + w, y + h), null};
        }
        float w = Math.min((W - gapPx) / 2f, H / asp), h = w * asp;
        if (h > H) { h = H; w = h / asp; }
        float x = (W - (2 * w + gapPx)) / 2f, y = (H - h) / 2f;
        return new RectF[]{new RectF(x, y, x + w, y + h),
                new RectF(x + w + gapPx, y, x + 2 * w + gapPx, y + h)};
    }
    private float[] unzoomSpread(float x, float y) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        return new float[]{cx + (x - cx - spreadPanX) / spreadZoom,
                cy + (y - cy - spreadPanY) / spreadZoom};
    }
    public void setStrokes(List<Logic.Stroke> s) {
        strokes.clear(); if (s != null) strokes.addAll(s); invalidate();
    }
    public void resetZoom() { scale = 1f; fit(); }
    public boolean isZoomed() { return scale > 1.05f; }
    public void setFitWidth(boolean fw) { fitWidth = fw; resetZoom(); }
    // ---- v1.5 continuous ----
    public void setContinuous(boolean on, int count, float asp, int start) {
        continuous = on; spread = false; bitmap2 = null; pageCount = count; if (asp > 0.2f && asp < 4f) aspect = asp;
        currentPage = Logic.clampPage(start, count); zoom = 1f; panX = 0;
        scrollY = Logic.continuousOffset(currentPage, pageH(), gap(), getHeight(), count);
        syncStrokes(); invalidate();
        if (on && listener != null) listener.onNeedPages(currentPage);
    }
    public float gap() { return 14f * getResources().getDisplayMetrics().density; }
    public float pageW() {
        float w = Math.max(1, getWidth());
        // v1.6 continuous in landscape: cap width so pages are not enormous
        if (getWidth() > getHeight() && aspect > 0)
            w = Math.min(w, getHeight() / aspect * 1.35f);
        return w * zoom;
    }
    public float pageH() { return pageW() * aspect; }
    private float maxScroll() {
        float total = pageCount * pageH() + Math.max(0, pageCount - 1) * gap();
        return Math.max(0, total - getHeight());
    }
    private void clampScroll() {
        scrollY = Math.max(0, Math.min(maxScroll(), scrollY));
        float excess = Math.max(0, (pageW() - getWidth()) / 2f);
        panX = Math.max(-excess, Math.min(excess, panX));
        int p = Logic.continuousPage(scrollY, getHeight(), pageH(), gap(), pageCount);
        if (p != currentPage) {
            currentPage = p; syncStrokes();
            if (listener != null) { listener.onPageChanged(p); listener.onNeedPages(p); }
        }
    }
    public void scrollToPage(int p) {
        currentPage = Logic.clampPage(p, pageCount);
        scrollY = Logic.continuousOffset(currentPage, pageH(), gap(), getHeight(), pageCount);
        syncStrokes(); invalidate();
        if (listener != null) listener.onNeedPages(currentPage);
    }
    public void setPageBitmap(int p, Bitmap bm) { if (bm != null) bitmaps.put(p, bm); invalidate(); }
    public void evictOutside(int center) {
        java.util.Iterator<Integer> it = bitmaps.keySet().iterator();
        while (it.hasNext()) if (Math.abs(it.next() - center) > 2) it.remove();
    }
    private void syncStrokes() {
        if (!continuous) return;
        List<Logic.Stroke> l = strokesMap.get(currentPage);
        if (l == null) { l = new ArrayList<>(); strokesMap.put(currentPage, l); }
        strokes.clear(); strokes.addAll(l);
    }
    /** Call after activity loads strokesMap / changes current page externally. */
    public void refreshStrokes() { syncStrokes(); invalidate(); }
    private RectF contRect(int p) {
        float w = pageW(), h = pageH();
        float x = (getWidth() - w) / 2f + panX;
        float y = p * (h + gap()) - scrollY;
        return new RectF(x, y, x + w, y + h);
    }
    @Override public void computeScroll() {
        if (continuous && scroller != null && scroller.computeScrollOffset()) {
            scrollY = scroller.getCurrY(); clampScroll(); invalidate();
        }
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh); if (spread) { clampSpreadPan(); invalidate(); } else if (continuous) { scrollY = Logic.continuousOffset(currentPage, pageH(), gap(), h, pageCount); clampScroll(); invalidate(); } else fit();
    }

    /** Base (unzoomed) page rect on screen. */
    private RectF baseRect() {
        if (bitmap == null || getWidth() == 0) return new RectF();
        float bw = bitmap.getWidth(), bh = bitmap.getHeight();
        float s = fitWidth ? getWidth() / bw
                : Math.min(getWidth() / bw, getHeight() / bh);
        float w = bw * s, h = bh * s;
        float x = (getWidth() - w) / 2f;
        // v1.2.1: page vertically centred in the available area (equal
        // top/bottom space); taller-than-screen pages start at top to scroll.
        float y = Logic.centeredTop(getHeight(), h);
        return new RectF(x, y, x + w, y + h);
    }
    private void fit() {
        if (bitmap == null || getWidth() == 0) return;
        RectF r = baseRect();
        matrix.setScale(r.width() / bitmap.getWidth(), r.height() / bitmap.getHeight());
        matrix.postTranslate(r.left, r.top);
        scale = 1f; invalidate();
    }
    /** Current page rect after zoom/pan (for stroke coordinate mapping). */
    public RectF pageRect() {
        if (bitmap == null) return new RectF();
        float[] pts = {0, 0, bitmap.getWidth(), bitmap.getHeight()};
        matrix.mapPoints(pts);
        return new RectF(pts[0], pts[1], pts[2], pts[3]);
    }
    private void clampPan() {
        RectF r = pageRect();
        float dx = 0, dy = 0;
        if (r.width() <= getWidth()) dx = (getWidth() - r.width()) / 2f - r.left;
        else if (r.left > 0) dx = -r.left;
        else if (r.right < getWidth()) dx = getWidth() - r.right;
        if (r.height() <= getHeight()) dy = (getHeight() - r.height()) / 2f - r.top;
        else if (r.top > 0) dy = -r.top;
        else if (r.bottom < getHeight()) dy = getHeight() - r.bottom;
        if (dx != 0 || dy != 0) matrix.postTranslate(dx, dy);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(night ? 0xFF111827 : paperMode ? 0xFFF5EEDD : 0xFFF1F5F9);
        if (continuous) { drawContinuous(canvas); return; }
        if (bitmap == null) return;
        if (spread) { drawSpread(canvas); return; }
        paint.reset(); paint.setAntiAlias(true); paint.setFilterBitmap(true);
        if (night) {
            ColorMatrix m = new ColorMatrix(new float[]{
                    -1,0,0,0,255, 0,-1,0,0,255, 0,0,-1,0,255, 0,0,0,1,0});
            paint.setColorFilter(new ColorMatrixColorFilter(m));
        } else if (paperMode) {
            paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                    1,0,0,0,10, 0,0.96f,0,0,4, 0,0,0.82f,0,-18, 0,0,0,1,0})));
        }
        // soft shadow card
        RectF r = pageRect();
        paint.setColor(0x22000000); paint.setColorFilter(null);
        canvas.drawRoundRect(r.left + 4, r.top + 6, r.right + 4, r.bottom + 6, 10, 10, paint);
        paint.setColor(Color.WHITE);
        if (night) {
            ColorMatrix m = new ColorMatrix(new float[]{
                    -1,0,0,0,255, 0,-1,0,0,255, 0,0,-1,0,255, 0,0,0,1,0});
            paint.setColorFilter(new ColorMatrixColorFilter(m));
        } else if (paperMode) {
            paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                    1,0,0,0,10, 0,0.96f,0,0,4, 0,0,0.82f,0,-18, 0,0,0,1,0})));
        }
        canvas.drawBitmap(bitmap, matrix, paint);
        paint.setColorFilter(null);
        // strokes, anchored to page rect so zoom/pan carries them
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        for (Logic.Stroke st : strokes) drawStroke(canvas, st, r);
        if (current != null) drawStroke(canvas, current, r);
    }
    private void drawSpread(Canvas canvas) {
        RectF[] rects = spreadRects();
        canvas.save();
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        canvas.translate(cx + spreadPanX, cy + spreadPanY);
        canvas.scale(spreadZoom, spreadZoom);
        canvas.translate(-cx, -cy);
        Bitmap[] bms = {bitmap, bitmap2};
        @SuppressWarnings("unchecked")
        List<Logic.Stroke>[] lists = new List[]{strokes, strokes2};
        int[] pages = {spreadLeftPage, spreadRightPage};
        for (int i = 0; i < 2; i++) {
            RectF r = rects[i];
            if (r == null || bms[i] == null) continue;
            paint.reset(); paint.setAntiAlias(true); paint.setFilterBitmap(true);
            paint.setColor(0x2A000000);
            canvas.drawRoundRect(r.left + 3, r.top + 5, r.right + 3, r.bottom + 5, 8, 8, paint);
            paint.setColor(Color.WHITE);
            if (night) {
                ColorMatrix m = new ColorMatrix(new float[]{
                        -1,0,0,0,255, 0,-1,0,0,255, 0,0,-1,0,255, 0,0,0,1,0});
                paint.setColorFilter(new ColorMatrixColorFilter(m));
            }
            canvas.drawBitmap(bms[i], null, r, paint);
            paint.setColorFilter(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            for (Logic.Stroke st : lists[i]) drawStroke(canvas, st, r);
            if (current != null && drawingPage == pages[i]) drawStroke(canvas, current, r);
        }
        // centre spine shading between the two pages
        if (rects[1] != null) {
            paint.reset(); paint.setAntiAlias(true);
            paint.setColor(0x1F000000);
            float sx = (rects[0].right + rects[1].left) / 2f;
            canvas.drawRect(sx - 3, rects[0].top, sx + 3, rects[0].bottom, paint);
        }
        canvas.restore();
    }
    private void drawContinuous(Canvas canvas) {
        float h = pageH(), stride = h + gap();
        int first = Math.max(0, (int) (scrollY / stride) - 1);
        int lastP = Math.min(pageCount - 1, (int) ((scrollY + getHeight()) / stride) + 1);
        for (int p = first; p <= lastP; p++) {
            RectF r = contRect(p);
            paint.reset(); paint.setAntiAlias(true); paint.setFilterBitmap(true);
            paint.setColor(0x22000000);
            canvas.drawRoundRect(r.left + 4, r.top + 6, r.right + 4, r.bottom + 6, 10, 10, paint);
            Bitmap bm = bitmaps.get(p);
            if (bm == null) {
                paint.setColor(night ? 0xFF1F2937 : Color.WHITE);
                canvas.drawRect(r, paint);
                paint.setColor(night ? 0xFF9CA3AF : 0xFF9CA3AF); paint.setTextSize(42f);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(String.valueOf(p + 1), r.centerX(), r.centerY(), paint);
                paint.setTextAlign(Paint.Align.LEFT);
            } else {
                paint.setColor(Color.WHITE);
                if (night) {
                    ColorMatrix m = new ColorMatrix(new float[]{
                            -1,0,0,0,255, 0,-1,0,0,255, 0,0,-1,0,255, 0,0,0,1,0});
                    paint.setColorFilter(new ColorMatrixColorFilter(m));
                }
                canvas.drawBitmap(bm, null, r, paint);
                paint.setColorFilter(null);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            List<Logic.Stroke> list = strokesMap.get(p);
            if (list != null) for (Logic.Stroke st : list) drawStroke(canvas, st, r);
            if (current != null && drawingPage == p) drawStroke(canvas, current, r);
        }
    }
    private void drawStroke(Canvas canvas, Logic.Stroke st, RectF r) {
        if (st.pts.isEmpty()) return;
        paint.setColor(st.color);
        paint.setStrokeWidth(Math.max(3f, st.width * r.width()));
        if (st.pts.size() == 1) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(r.left + st.pts.get(0)[0] * r.width(),
                    r.top + st.pts.get(0)[1] * r.height(), paint.getStrokeWidth() / 2f, paint);
            paint.setStyle(Paint.Style.STROKE);
            return;
        }
        Path path = new Path();
        path.moveTo(r.left + st.pts.get(0)[0] * r.width(), r.top + st.pts.get(0)[1] * r.height());
        for (int i = 1; i < st.pts.size(); i++)
            path.lineTo(r.left + st.pts.get(i)[0] * r.width(), r.top + st.pts.get(i)[1] * r.height());
        canvas.drawPath(path, paint);
    }

    public boolean undoStroke() {
        if (spread) {
            List<Logic.Stroke> list = lastStrokePage == spreadRightPage && !strokes2.isEmpty()
                    ? strokes2 : strokes;
            if (list.isEmpty()) return false;
            list.remove(list.size() - 1); persistStrokes(); invalidate();
            return true;
        }
        if (strokes.isEmpty()) return false;
        strokes.remove(strokes.size() - 1); persistStrokes(); invalidate();
        return true;
    }
    public void clearStrokes() {
        strokes.clear(); if (spread) strokes2.clear();
        persistStrokes(); invalidate();
    }
    private void persistStrokes() {
        if (spread) {
            strokesMap.put(spreadLeftPage, new ArrayList<>(strokes));
            if (listener != null) listener.onStrokesChangedFor(spreadLeftPage);
            if (spreadRightPage >= 0) {
                strokesMap.put(spreadRightPage, new ArrayList<>(strokes2));
                if (listener != null) listener.onStrokesChangedFor(spreadRightPage);
            }
        } else if (continuous) {
            strokesMap.put(currentPage, new ArrayList<>(strokes));
            if (listener != null) listener.onStrokesChangedFor(currentPage);
        } else if (listener != null) listener.onStrokesChanged();
    }

    private boolean highlightTouch(MotionEvent e, float[] p, List<Logic.Stroke> list) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastStrokePage = drawingPage;
                if (eraserMode) {
                    int i = Logic.strokeNear(list, p[0], p[1], 0.03f);
                    if (i >= 0) { list.remove(i); persistStrokes(); invalidate(); }
                } else {
                    current = new Logic.Stroke(penColor, penWidth);
                    current.pts.add(p); drawing = true; invalidate();
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (drawing && current != null) {
                    float[] lastPt = current.pts.get(current.pts.size() - 1);
                    float dx = p[0] - lastPt[0], dy = p[1] - lastPt[1];
                    if (dx * dx + dy * dy > 0.000004f) { current.pts.add(p); invalidate(); }
                } else if (eraserMode) {
                    int i = Logic.strokeNear(list, p[0], p[1], 0.03f);
                    if (i >= 0) { list.remove(i); persistStrokes(); invalidate(); }
                }
                break;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                if (drawing && current != null) {
                    list.add(current); current = null; drawing = false;
                    persistStrokes(); invalidate();
                }
                break;
        }
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (highlightMode) {
            RectF r;
            if (spread) {
                float[] u = unzoomSpread(e.getX(), e.getY());
                RectF[] rects = spreadRects();
                boolean rightSide = rects[1] != null && u[0] >= rects[1].left - 6;
                drawingPage = rightSide ? spreadRightPage : spreadLeftPage;
                r = rightSide ? rects[1] : rects[0];
                if (listener != null) listener.onPageChanged(drawingPage);
                float[] p = Logic.toPage(u[0], u[1], r.left, r.top, r.width(), r.height());
                return highlightTouch(e, p, rightSide ? strokes2 : strokes);
            }
            if (continuous) {
                float stride = pageH() + gap();
                drawingPage = Logic.clampPage((int) ((e.getY() + scrollY) / stride), pageCount);
                if (drawingPage != currentPage) { currentPage = drawingPage; syncStrokes();
                    if (listener != null) listener.onPageChanged(currentPage); }
                r = contRect(drawingPage);
            } else r = pageRect();
            float[] p = Logic.toPage(e.getX(), e.getY(), r.left, r.top, r.width(), r.height());
            return highlightTouch(e, p, strokes);
        }
        scaler.onTouchEvent(e); gestures.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (scroller != null) scroller.abortAnimation();
                last.set(e.getX(), e.getY()); dragging = true; break;
            case MotionEvent.ACTION_POINTER_DOWN:
                dragging = false; // pinch takes over, no jump
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                int up = e.getActionIndex(), keep = up == 0 ? 1 : 0;
                if (keep < e.getPointerCount()) last.set(e.getX(keep), e.getY(keep));
                dragging = true; break;
            }
            case MotionEvent.ACTION_MOVE:
                if (scaler.isInProgress()) { last.set(e.getX(), e.getY()); break; }
                if (continuous && dragging && e.getPointerCount() == 1) {
                    scrollY -= (e.getY() - last.y);
                    if (zoom > 1.05f) panX += (e.getX() - last.x);
                    clampScroll(); invalidate();
                } else if (spread && dragging && spreadZoom > 1.05f && e.getPointerCount() == 1) {
                    spreadPanX += e.getX() - last.x; spreadPanY += e.getY() - last.y;
                    clampSpreadPan(); invalidate();
                } else if (dragging && scale > 1.05f && e.getPointerCount() == 1) {
                    matrix.postTranslate(e.getX() - last.x, e.getY() - last.y);
                    clampPan(); invalidate();
                } else if (dragging && fitWidth && scale <= 1.05f && e.getPointerCount() == 1) {
                    // vertical scroll of tall fit-width page
                    RectF r = pageRect();
                    if (r.height() > getHeight()) {
                        matrix.postTranslate(0, e.getY() - last.y); clampPan(); invalidate();
                    }
                }
                last.set(e.getX(), e.getY()); break;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                dragging = false; break;
        }
        return true;
    }
}
