package org.evnavwrapper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Resolution-independent vector icon view drawn with Canvas primitives (zero bitmap memory).
 */
final class IconView extends View {
    static final int ICON_SEARCH = 0;
    static final int ICON_RECENTS = 1;
    static final int ICON_SAVED = 2;
    static final int ICON_RECEIVED = 3;
    static final int ICON_HYPERCHARGER = 4;
    static final int ICON_FREE_ROAM = 5;
    static final int ICON_CLOSE = 6;
    static final int ICON_SUN = 7;
    static final int ICON_MOON = 8;
    static final int ICON_AUTO = 9;

    private final int iconType;
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    IconView(Context context, int iconType, int color) {
        super(context);
        this.iconType = iconType;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setColor(color);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(color);
    }

    void setColor(int color) {
        strokePaint.setColor(color);
        fillPaint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float s = Math.min(w, h);
        if (s <= 0f) {
            return;
        }
        float ox = (w - s) * 0.5f;
        float oy = (h - s) * 0.5f;
        strokePaint.setStrokeWidth(Math.max(2f, s * 0.085f));
        path.reset();

        switch (iconType) {
            case ICON_SEARCH: {
                float cx = ox + s * 0.44f;
                float cy = oy + s * 0.44f;
                float r = s * 0.25f;
                canvas.drawCircle(cx, cy, r, strokePaint);
                canvas.drawLine(cx + r * 0.72f, cy + r * 0.72f, ox + s * 0.82f, oy + s * 0.82f, strokePaint);
                break;
            }
            case ICON_RECENTS: {
                float cx = ox + s * 0.5f;
                float cy = oy + s * 0.5f;
                float r = s * 0.34f;
                canvas.drawCircle(cx, cy, r, strokePaint);
                canvas.drawLine(cx, cy, cx, cy - r * 0.52f, strokePaint);
                canvas.drawLine(cx, cy, cx + r * 0.42f, cy + r * 0.22f, strokePaint);
                break;
            }
            case ICON_SAVED: {
                float cx = ox + s * 0.5f;
                float cy = oy + s * 0.52f;
                float outer = s * 0.37f;
                float inner = s * 0.16f;
                for (int i = 0; i < 10; i++) {
                    double angle = Math.toRadians(-90 + i * 36);
                    float r = (i % 2 == 0) ? outer : inner;
                    float x = (float) (cx + Math.cos(angle) * r);
                    float y = (float) (cy + Math.sin(angle) * r);
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_RECEIVED: {
                path.moveTo(ox + s * 0.5f, oy + s * 0.16f);
                path.lineTo(ox + s * 0.5f, oy + s * 0.60f);
                path.moveTo(ox + s * 0.31f, oy + s * 0.42f);
                path.lineTo(ox + s * 0.5f, oy + s * 0.61f);
                path.lineTo(ox + s * 0.69f, oy + s * 0.42f);
                path.moveTo(ox + s * 0.18f, oy + s * 0.62f);
                path.lineTo(ox + s * 0.18f, oy + s * 0.82f);
                path.lineTo(ox + s * 0.82f, oy + s * 0.82f);
                path.lineTo(ox + s * 0.82f, oy + s * 0.62f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_HYPERCHARGER: {
                path.moveTo(ox + s * 0.56f, oy + s * 0.12f);
                path.lineTo(ox + s * 0.24f, oy + s * 0.54f);
                path.lineTo(ox + s * 0.50f, oy + s * 0.54f);
                path.lineTo(ox + s * 0.42f, oy + s * 0.88f);
                path.lineTo(ox + s * 0.76f, oy + s * 0.44f);
                path.lineTo(ox + s * 0.50f, oy + s * 0.44f);
                path.close();
                canvas.drawPath(path, fillPaint);
                break;
            }
            case ICON_FREE_ROAM: {
                path.moveTo(ox + s * 0.50f, oy + s * 0.14f);
                path.lineTo(ox + s * 0.80f, oy + s * 0.82f);
                path.lineTo(ox + s * 0.50f, oy + s * 0.66f);
                path.lineTo(ox + s * 0.20f, oy + s * 0.82f);
                path.close();
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_CLOSE: {
                canvas.drawLine(ox + s * 0.26f, oy + s * 0.26f, ox + s * 0.74f, oy + s * 0.74f, strokePaint);
                canvas.drawLine(ox + s * 0.74f, oy + s * 0.26f, ox + s * 0.26f, oy + s * 0.74f, strokePaint);
                break;
            }
            case ICON_SUN: {
                float cx = ox + s * 0.5f;
                float cy = oy + s * 0.5f;
                float r = s * 0.19f;
                canvas.drawCircle(cx, cy, r, strokePaint);
                for (int i = 0; i < 8; i++) {
                    double angle = Math.toRadians(i * 45);
                    float x1 = (float) (cx + Math.cos(angle) * s * 0.30f);
                    float y1 = (float) (cy + Math.sin(angle) * s * 0.30f);
                    float x2 = (float) (cx + Math.cos(angle) * s * 0.41f);
                    float y2 = (float) (cy + Math.sin(angle) * s * 0.41f);
                    canvas.drawLine(x1, y1, x2, y2, strokePaint);
                }
                break;
            }
            case ICON_MOON: {
                float cx = ox + s * 0.5f;
                float cy = oy + s * 0.5f;
                float r = s * 0.32f;
                rect.set(cx - r, cy - r, cx + r, cy + r);
                path.addArc(rect, 35f, 290f);
                float ix = cx + s * 0.14f;
                float iy = cy - s * 0.08f;
                float ir = s * 0.25f;
                rect.set(ix - ir, iy - ir, ix + ir, iy + ir);
                path.arcTo(rect, -75f, -210f);
                path.close();
                canvas.drawPath(path, fillPaint);
                break;
            }
            case ICON_AUTO: {
                float cx = ox + s * 0.5f;
                float cy = oy + s * 0.5f;
                float r = s * 0.33f;
                canvas.drawCircle(cx, cy, r, strokePaint);
                rect.set(cx - r, cy - r, cx + r, cy + r);
                path.addArc(rect, -90f, 180f);
                path.close();
                canvas.drawPath(path, fillPaint);
                break;
            }
            default:
                break;
        }
    }
}
