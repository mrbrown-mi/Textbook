package com.textbook.pathyaboi;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Clean blue outline icons (Mohammad reference 6883/6886): one consistent
 *  stroke, rounded caps/joins, drawn on a 24-unit grid. No emoji icons. */
public final class OutlineIcon extends View {
    public static final int BLUE = 0xFF2563EB;
    private String kind;
    private int color;
    private boolean filled;

    public OutlineIcon(Context c, String kind, int color) {
        super(c); this.kind = kind; this.color = color;
        setClickable(false); setFocusable(false);
    }
    public void setKind(String k) { kind = k; invalidate(); }
    public void setColor(int c) { color = c; invalidate(); }
    public void setFilled(boolean f) { filled = f; invalidate(); }
    public boolean isFilled() { return filled; }

    @Override protected void onDraw(Canvas cv) {
        float u = Math.min(getWidth(), getHeight()) / 24f;
        float ox = (getWidth() - 24 * u) / 2f, oy = (getHeight() - 24 * u) / 2f;
        cv.save(); cv.translate(ox, oy);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(filled ? Paint.Style.FILL : Paint.Style.STROKE);
        p.setStrokeWidth(1.8f * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Paint s = new Paint(p); s.setStyle(Paint.Style.STROKE);
        Path a = new Path();
        switch (kind) {
            case "back":
                a.moveTo(15*u,4*u); a.lineTo(8*u,12*u); a.lineTo(15*u,20*u); break;
            case "bookmark":
                a.moveTo(7*u,3.5f*u); a.lineTo(17*u,3.5f*u); a.lineTo(17*u,20.5f*u);
                a.lineTo(12*u,16.2f*u); a.lineTo(7*u,20.5f*u); a.close(); break;
            case "mic":
                a.addRoundRect(new RectF(9*u,3*u,15*u,14*u), 3*u,3*u, Path.Direction.CW);
                cv.drawPath(a, s); a.reset();
                a.moveTo(5.5f*u,11*u); a.cubicTo(5.5f*u,16*u,8.5f*u,18*u,12*u,18*u);
                a.cubicTo(15.5f*u,18*u,18.5f*u,16*u,18.5f*u,11*u);
                a.moveTo(12*u,18*u); a.lineTo(12*u,21*u);
                a.moveTo(8.5f*u,21*u); a.lineTo(15.5f*u,21*u); break;
            case "note":
                a.moveTo(6*u,3.5f*u); a.lineTo(15*u,3.5f*u); a.lineTo(19*u,7.5f*u);
                a.lineTo(19*u,20.5f*u); a.lineTo(6*u,20.5f*u); a.close();
                a.moveTo(15*u,3.5f*u); a.lineTo(15*u,7.5f*u); a.lineTo(19*u,7.5f*u);
                a.moveTo(9*u,12*u); a.lineTo(16*u,12*u);
                a.moveTo(9*u,15.5f*u); a.lineTo(14*u,15.5f*u);
                a.moveTo(16.5f*u,17.5f*u); a.lineTo(19.5f*u,14.5f*u); break;
            case "dots":
                Paint d = new Paint(p); d.setStyle(Paint.Style.FILL);
                cv.drawCircle(12*u,5*u,1.7f*u,d); cv.drawCircle(12*u,12*u,1.7f*u,d);
                cv.drawCircle(12*u,19*u,1.7f*u,d); cv.restore(); return;
            case "grid":
                for (int r = 0; r < 2; r++) for (int c = 0; c < 2; c++)
                    a.addRoundRect(new RectF((4+c*9)*u,(4+r*9)*u,(11+c*9)*u,(11+r*9)*u),
                            1.6f*u,1.6f*u, Path.Direction.CW);
                break;
            case "contents":
                a.moveTo(8.5f*u,6*u); a.lineTo(20*u,6*u);
                a.moveTo(8.5f*u,12*u); a.lineTo(20*u,12*u);
                a.moveTo(8.5f*u,18*u); a.lineTo(20*u,18*u);
                Paint dot = new Paint(p); dot.setStyle(Paint.Style.FILL);
                cv.drawCircle(4.5f*u,6*u,1.3f*u,dot); cv.drawCircle(4.5f*u,12*u,1.3f*u,dot);
                cv.drawCircle(4.5f*u,18*u,1.3f*u,dot); break;
            case "pen": // highlight marker, diagonal
                a.moveTo(14.5f*u,4.5f*u); a.lineTo(19.5f*u,9.5f*u);
                a.lineTo(10*u,19*u); a.lineTo(5*u,20*u); a.lineTo(6*u,15*u); a.close();
                a.moveTo(12.5f*u,6.5f*u); a.lineTo(17.5f*u,11.5f*u);
                a.moveTo(4*u,22*u); a.lineTo(13*u,22*u); break;
            case "full":
                a.moveTo(4*u,9*u); a.lineTo(4*u,4*u); a.lineTo(9*u,4*u);
                a.moveTo(15*u,4*u); a.lineTo(20*u,4*u); a.lineTo(20*u,9*u);
                a.moveTo(20*u,15*u); a.lineTo(20*u,20*u); a.lineTo(15*u,20*u);
                a.moveTo(9*u,20*u); a.lineTo(4*u,20*u); a.lineTo(4*u,15*u); break;
            case "eraser":
                a.moveTo(7*u,20*u); a.lineTo(20*u,20*u);
                a.moveTo(5*u,15.5f*u); a.lineTo(13.5f*u,5*u); a.lineTo(19*u,10.5f*u);
                a.lineTo(13*u,17.5f*u); a.lineTo(8*u,17.5f*u); a.close();
                a.moveTo(10*u,13*u); a.lineTo(15.5f*u,18.5f*u); break;
            case "undo":
                a.moveTo(9*u,6*u); a.lineTo(4.5f*u,10.5f*u); a.lineTo(9*u,15*u);
                a.moveTo(5*u,10.5f*u); a.lineTo(14*u,10.5f*u);
                a.cubicTo(18*u,10.5f*u,20*u,13*u,20*u,16*u);
                a.cubicTo(20*u,19*u,18*u,20.5f*u,15*u,20.5f*u); break;
            case "trash":
                a.moveTo(4.5f*u,6.5f*u); a.lineTo(19.5f*u,6.5f*u);
                a.moveTo(9.5f*u,6.5f*u); a.lineTo(9.5f*u,4*u); a.lineTo(14.5f*u,4*u); a.lineTo(14.5f*u,6.5f*u);
                a.moveTo(6.5f*u,6.5f*u); a.lineTo(7.5f*u,20*u); a.lineTo(16.5f*u,20*u); a.lineTo(17.5f*u,6.5f*u);
                a.moveTo(10*u,10*u); a.lineTo(10.4f*u,16.5f*u);
                a.moveTo(14*u,10*u); a.lineTo(13.6f*u,16.5f*u); break;
            case "moon":
                a.moveTo(20*u,14.5f*u); a.cubicTo(17*u,18*u,13*u,20*u,9.5f*u,18.5f*u);
                a.cubicTo(5.5f*u,16.8f*u,3.8f*u,12.5f*u,5.2f*u,8.5f*u);
                a.cubicTo(6.2f*u,5.6f*u,8.5f*u,3.8f*u,11.5f*u,3.5f*u);
                a.cubicTo(9.8f*u,6*u,9.8f*u,9.5f*u,11.8f*u,12*u);
                a.cubicTo(13.8f*u,14.5f*u,17*u,15.2f*u,20*u,14.5f*u); a.close(); break;
            case "sun":
                cv.drawCircle(12*u,12*u,4*u,s);
                for (int i = 0; i < 8; i++) {
                    double t = i * Math.PI / 4;
                    a.moveTo((float)(12+6.2*Math.cos(t))*u,(float)(12+6.2*Math.sin(t))*u);
                    a.lineTo((float)(12+8.6*Math.cos(t))*u,(float)(12+8.6*Math.sin(t))*u);
                } break;
            case "fit":
                a.addRoundRect(new RectF(3.5f*u,5*u,20.5f*u,19*u),2*u,2*u,Path.Direction.CW);
                a.moveTo(7*u,12*u); a.lineTo(17*u,12*u);
                a.moveTo(9.5f*u,9.5f*u); a.lineTo(7*u,12*u); a.lineTo(9.5f*u,14.5f*u);
                a.moveTo(14.5f*u,9.5f*u); a.lineTo(17*u,12*u); a.lineTo(14.5f*u,14.5f*u); break;
            case "reset":
                a.moveTo(19.5f*u,12*u); a.cubicTo(19.5f*u,16.5f*u,16.2f*u,20*u,12*u,20*u);
                a.cubicTo(7.8f*u,20*u,4.5f*u,16.5f*u,4.5f*u,12*u);
                a.cubicTo(4.5f*u,7.5f*u,7.8f*u,4*u,12*u,4*u);
                a.cubicTo(15*u,4*u,17.6f*u,5.6f*u,19*u,8*u);
                a.moveTo(19.2f*u,3.8f*u); a.lineTo(19.2f*u,8.4f*u); a.lineTo(14.8f*u,8.2f*u); break;
            case "page":
                a.addRoundRect(new RectF(6*u,3.5f*u,18*u,20.5f*u),1.8f*u,1.8f*u,Path.Direction.CW);
                a.moveTo(9.5f*u,8.5f*u); a.lineTo(14.5f*u,8.5f*u);
                a.moveTo(9.5f*u,12*u); a.lineTo(14.5f*u,12*u); break;
            case "continuous":
                a.moveTo(7*u,4*u); a.lineTo(17*u,4*u); a.lineTo(17*u,9*u); a.lineTo(7*u,9*u); a.close();
                a.moveTo(7*u,12*u); a.lineTo(17*u,12*u); a.lineTo(17*u,17*u); a.lineTo(7*u,17*u); a.close();
                a.moveTo(12*u,17.5f*u); a.lineTo(12*u,21*u);
                a.moveTo(9.8f*u,19.2f*u); a.lineTo(12*u,21.2f*u); a.lineTo(14.2f*u,19.2f*u); break;
            case "goto":
                a.addRoundRect(new RectF(4*u,4.5f*u,20*u,19.5f*u),2*u,2*u,Path.Direction.CW);
                a.moveTo(4*u,9*u); a.lineTo(20*u,9*u);
                a.moveTo(8*u,3*u); a.lineTo(8*u,6.5f*u);
                a.moveTo(16*u,3*u); a.lineTo(16*u,6.5f*u);
                Paint g = new Paint(p); g.setStyle(Paint.Style.FILL);
                cv.drawCircle(8.5f*u,13*u,1.2f*u,g); cv.drawCircle(12*u,13*u,1.2f*u,g);
                cv.drawCircle(15.5f*u,13*u,1.2f*u,g); cv.drawCircle(8.5f*u,16.5f*u,1.2f*u,g);
                cv.drawCircle(12*u,16.5f*u,1.2f*u,g); break;
            case "share":
                a.moveTo(13*u,5*u); a.cubicTo(9*u,5.5f*u,5.5f*u,9*u,4.5f*u,14*u);
                a.cubicTo(8*u,11.5f*u,12*u,11*u,16*u,12.5f*u);
                a.moveTo(13*u,3.5f*u); a.lineTo(19.5f*u,8*u); a.lineTo(13*u,12.5f*u); a.close(); break;
            case "globe":
                cv.drawCircle(12*u,12*u,8.5f*u,s);
                a.moveTo(3.5f*u,12*u); a.lineTo(20.5f*u,12*u);
                a.moveTo(12*u,3.5f*u); a.cubicTo(8.5f*u,7*u,8.5f*u,17*u,12*u,20.5f*u);
                a.cubicTo(15.5f*u,17*u,15.5f*u,7*u,12*u,3.5f*u); break;
            case "swap":
                a.moveTo(4*u,8*u); a.lineTo(17*u,8*u);
                a.moveTo(14*u,5*u); a.lineTo(17.5f*u,8*u); a.lineTo(14*u,11*u);
                a.moveTo(20*u,16*u); a.lineTo(7*u,16*u);
                a.moveTo(10*u,13*u); a.lineTo(6.5f*u,16*u); a.lineTo(10*u,19*u); break;
            case "download":
                a.moveTo(12*u,4*u); a.lineTo(12*u,15*u);
                a.moveTo(7*u,10.5f*u); a.lineTo(12*u,15.5f*u); a.lineTo(17*u,10.5f*u);
                a.moveTo(4.5f*u,18.5f*u); a.lineTo(4.5f*u,20*u); a.lineTo(19.5f*u,20*u); a.lineTo(19.5f*u,18.5f*u); break;
            case "gear":
                cv.drawCircle(12*u,12*u,3.2f*u,s);
                for (int i = 0; i < 8; i++) {
                    double t = i * Math.PI / 4;
                    a.moveTo((float)(12+6.4*Math.cos(t))*u,(float)(12+6.4*Math.sin(t))*u);
                    a.lineTo((float)(12+9*Math.cos(t))*u,(float)(12+9*Math.sin(t))*u);
                }
                cv.drawCircle(12*u,12*u,6.4f*u,s); break;
            case "info":
                cv.drawCircle(12*u,12*u,8.5f*u,s);
                a.moveTo(12*u,11*u); a.lineTo(12*u,16.5f*u);
                Paint ip = new Paint(p); ip.setStyle(Paint.Style.FILL);
                cv.drawCircle(12*u,7.8f*u,1.4f*u,ip); break;
            case "calendar":
                a.addRoundRect(new RectF(4*u,5*u,20*u,20*u),2*u,2*u,Path.Direction.CW);
                a.moveTo(4*u,10*u); a.lineTo(20*u,10*u);
                a.moveTo(8*u,3*u); a.lineTo(8*u,7*u);
                a.moveTo(16*u,3*u); a.lineTo(16*u,7*u); break;
            case "book":
                a.moveTo(12*u,6*u); a.cubicTo(9*u,4.4f*u,6*u,4.2f*u,3.5f*u,5*u);
                a.lineTo(3.5f*u,19*u); a.cubicTo(6*u,18.2f*u,9*u,18.4f*u,12*u,20*u);
                a.cubicTo(15*u,18.4f*u,18*u,18.2f*u,20.5f*u,19*u);
                a.lineTo(20.5f*u,5*u); a.cubicTo(18*u,4.2f*u,15*u,4.4f*u,12*u,6*u);
                a.moveTo(12*u,6*u); a.lineTo(12*u,20*u); break;
            default: // text "Aa" handled by caller as text; fallback lines
                a.moveTo(5*u,19*u); a.lineTo(10*u,5*u); a.lineTo(15*u,19*u);
                a.moveTo(7*u,14*u); a.lineTo(13*u,14*u);
                a.moveTo(15.5f*u,19*u); a.cubicTo(15.5f*u,15.5f*u,17*u,14*u,19.5f*u,14.5f*u);
                a.lineTo(19.5f*u,19*u); break;
        }
        cv.drawPath(a, filled && kind.equals("bookmark") ? p : s);
        cv.restore();
    }
}
