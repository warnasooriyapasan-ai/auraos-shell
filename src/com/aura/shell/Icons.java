package com.aura.shell;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

public final class Icons {
    public static final int WIFI = 1;
    public static final int BLUETOOTH = 2;
    public static final int TORCH = 3;
    public static final int SOUND = 4;
    public static final int ROTATE = 5;
    public static final int SETTINGS = 6;
    public static final int PLAY = 7;
    public static final int PAUSE = 8;
    public static final int PREV = 9;
    public static final int NEXT = 10;
    public static final int PHONE = 11;
    public static final int MUSIC = 12;
    public static final int TIMER = 13;
    public static final int CLOSE = 14;

    public static Drawable of(Context ctx, int type, int color, int sizeDp) {
        return new VectorIcon(type, color, UiKit.dp(ctx, sizeDp));
    }

    private static class VectorIcon extends Drawable {
        private final int type;
        private final int size;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        VectorIcon(int type, int color, int size) {
            this.type = type;
            this.size = size;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(color);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(color);
        }

        @Override
        public int getIntrinsicWidth() { return size; }

        @Override
        public int getIntrinsicHeight() { return size; }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height());
            if (s <= 0) s = size;
            float ox = b.left + (b.width() - s) / 2f;
            float oy = b.top + (b.height() - s) / 2f;
            float u = s / 24f;
            stroke.setStrokeWidth(2.0f * u);

            c.save();
            c.translate(ox, oy);
            switch (type) {
                case WIFI: {
                    c.drawArc(new RectF(2*u, 6*u, 22*u, 26*u), 225, 90, false, stroke);
                    c.drawArc(new RectF(5.5f*u, 10*u, 18.5f*u, 23*u), 225, 90, false, stroke);
                    c.drawArc(new RectF(9*u, 14*u, 15*u, 20*u), 225, 90, false, stroke);
                    c.drawCircle(12*u, 19.5f*u, 1.5f*u, fill);
                    break;
                }
                case BLUETOOTH: {
                    Path p = new Path();
                    p.moveTo(7*u, 7*u);
                    p.lineTo(17*u, 16.5f*u);
                    p.lineTo(12*u, 21*u);
                    p.lineTo(12*u, 3*u);
                    p.lineTo(17*u, 7.5f*u);
                    p.lineTo(7*u, 17*u);
                    c.drawPath(p, stroke);
                    break;
                }
                case TORCH: {
                    c.drawCircle(12*u, 12*u, 4.2f*u, stroke);
                    for (int a = 0; a < 360; a += 45) {
                        double rad = Math.toRadians(a);
                        float x1 = (float)(12 + 7.2 * Math.cos(rad)) * u;
                        float y1 = (float)(12 + 7.2 * Math.sin(rad)) * u;
                        float x2 = (float)(12 + 9.6 * Math.cos(rad)) * u;
                        float y2 = (float)(12 + 9.6 * Math.sin(rad)) * u;
                        c.drawLine(x1, y1, x2, y2, stroke);
                    }
                    break;
                }
                case SOUND: {
                    Path sp = new Path();
                    sp.moveTo(4*u, 9.5f*u);
                    sp.lineTo(8.5f*u, 9.5f*u);
                    sp.lineTo(13.5f*u, 5.5f*u);
                    sp.lineTo(13.5f*u, 18.5f*u);
                    sp.lineTo(8.5f*u, 14.5f*u);
                    sp.lineTo(4*u, 14.5f*u);
                    sp.close();
                    c.drawPath(sp, fill);
                    c.drawArc(new RectF(13.5f*u, 8*u, 18*u, 16*u), -45, 90, false, stroke);
                    c.drawArc(new RectF(14.5f*u, 5.5f*u, 21*u, 18.5f*u), -48, 96, false, stroke);
                    break;
                }
                case ROTATE: {
                    c.drawArc(new RectF(4.5f*u, 4.5f*u, 19.5f*u, 19.5f*u), 35, 290, false, stroke);
                    Path arr = new Path();
                    arr.moveTo(18.5f*u, 5.5f*u);
                    arr.lineTo(19.5f*u, 10.5f*u);
                    arr.lineTo(14.5f*u, 9.5f*u);
                    c.drawPath(arr, stroke);
                    break;
                }
                case SETTINGS: {
                    c.drawCircle(12*u, 12*u, 3.2f*u, stroke);
                    c.drawCircle(12*u, 12*u, 7.0f*u, stroke);
                    stroke.setStrokeWidth(2.6f * u);
                    for (int a = 0; a < 360; a += 60) {
                        double rad = Math.toRadians(a);
                        float x1 = (float)(12 + 7.2 * Math.cos(rad)) * u;
                        float y1 = (float)(12 + 7.2 * Math.sin(rad)) * u;
                        float x2 = (float)(12 + 9.4 * Math.cos(rad)) * u;
                        float y2 = (float)(12 + 9.4 * Math.sin(rad)) * u;
                        c.drawLine(x1, y1, x2, y2, stroke);
                    }
                    break;
                }
                case PLAY: {
                    Path p = new Path();
                    p.moveTo(7.5f*u, 5*u);
                    p.lineTo(19.5f*u, 12*u);
                    p.lineTo(7.5f*u, 19*u);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                }
                case PAUSE: {
                    c.drawRoundRect(new RectF(6.5f*u, 5*u, 10.2f*u, 19*u), 1.5f*u, 1.5f*u, fill);
                    c.drawRoundRect(new RectF(13.8f*u, 5*u, 17.5f*u, 19*u), 1.5f*u, 1.5f*u, fill);
                    break;
                }
                case PREV: {
                    c.drawRoundRect(new RectF(5.5f*u, 6*u, 7.8f*u, 18*u), 1*u, 1*u, fill);
                    Path p = new Path();
                    p.moveTo(18*u, 6*u);
                    p.lineTo(9*u, 12*u);
                    p.lineTo(18*u, 18*u);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                }
                case NEXT: {
                    Path p = new Path();
                    p.moveTo(6*u, 6*u);
                    p.lineTo(15*u, 12*u);
                    p.lineTo(6*u, 18*u);
                    p.close();
                    c.drawPath(p, fill);
                    c.drawRoundRect(new RectF(16.2f*u, 6*u, 18.5f*u, 18*u), 1*u, 1*u, fill);
                    break;
                }
                case PHONE: {
                    Path p = new Path();
                    p.moveTo(6.5f*u, 4.5f*u);
                    p.lineTo(9.8f*u, 4.5f*u);
                    p.lineTo(11*u, 9*u);
                    p.lineTo(8.5f*u, 10.8f*u);
                    p.quadTo(10.5f*u, 14*u, 13.2f*u, 15.5f*u);
                    p.lineTo(15*u, 13*u);
                    p.lineTo(19.5f*u, 14.2f*u);
                    p.lineTo(19.5f*u, 17.5f*u);
                    p.quadTo(19.5f*u, 19.5f*u, 17*u, 19.5f*u);
                    p.quadTo(8*u, 18.5f*u, 4.5f*u, 7*u);
                    p.quadTo(4.5f*u, 4.5f*u, 6.5f*u, 4.5f*u);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                }
                case MUSIC: {
                    c.drawCircle(8*u, 17*u, 2.8f*u, fill);
                    c.drawCircle(16.5f*u, 15.5f*u, 2.8f*u, fill);
                    c.drawLine(10.4f*u, 17*u, 10.4f*u, 6.5f*u, stroke);
                    c.drawLine(18.9f*u, 15.5f*u, 18.9f*u, 5*u, stroke);
                    c.drawLine(10.4f*u, 6.5f*u, 18.9f*u, 5*u, stroke);
                    break;
                }
                case TIMER: {
                    c.drawLine(9.5f*u, 3.5f*u, 14.5f*u, 3.5f*u, stroke);
                    c.drawCircle(12*u, 13.5f*u, 7.2f*u, stroke);
                    c.drawLine(12*u, 13.5f*u, 12*u, 9.5f*u, stroke);
                    c.drawLine(12*u, 13.5f*u, 15.2f*u, 15.2f*u, stroke);
                    break;
                }
                case CLOSE: {
                    c.drawLine(6.5f*u, 6.5f*u, 17.5f*u, 17.5f*u, stroke);
                    c.drawLine(17.5f*u, 6.5f*u, 6.5f*u, 17.5f*u, stroke);
                    break;
                }
            }
            c.restore();
        }

        @Override public void setAlpha(int alpha) { stroke.setAlpha(alpha); fill.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { stroke.setColorFilter(cf); fill.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
