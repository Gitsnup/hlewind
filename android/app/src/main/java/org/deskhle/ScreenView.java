package org.deskhle;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Shows the emulator's 640x480 frame, scaled to fit and letterboxed. */
class ScreenView extends View {

    interface TouchListener {
        void onTouch(int x, int y, int buttons);
    }

    private static final int W = 640;
    private static final int H = 480;
    /* A bit larger than "fit" so the desktop reads well on a phone screen. */
    private static final float ZOOM = 1.15f;

    private Bitmap bitmap;
    private int[] frame = new int[W * H];
    /* Extra zoom over "fit". 0 keeps the auto choice below. */
    private float zoom = 0f;
    private final Paint paint = new Paint();
    private final Rect src = new Rect(0, 0, W, H);
    private final Rect dst = new Rect();
    private float scale = 1f;
    private float offX, offY;
    /* Pan of a cropped screen, in screen pixels. Only the "large" setting
     * crops, and there a drag pans instead of moving the guest's mouse. */
    private float panX, panY;
    private boolean panEnabled;
    private boolean dragging;
    private float downX, downY;
    private final int touchSlop;
    private TouchListener listener;

    ScreenView(Context ctx) {
        super(ctx);
        bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        paint.setFilterBitmap(false);
        paint.setDither(false);
        touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
    }

    void setTouchListener(TouchListener l) {
        this.listener = l;
    }

    /** 0 = fit in portrait and zoom in landscape; 1 = fit; more = larger. */
    void setZoom(float zoom) {
        this.zoom = zoom;
        panEnabled = zoom > 1f;
        panX = 0f;
        panY = 0f;
        invalidate();
    }

    /** Called on the UI thread with a frame copied from the core. */
    void setFrame(int[] pixels, int w, int h) {
        if (w != W || h != H) {
            if (w <= 0 || h <= 0) return;
            if (bitmap.getWidth() != w || bitmap.getHeight() != h) {
                bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                frame = new int[w * h];
                src.set(0, 0, w, h);
                requestLayout();
            }
        }
        System.arraycopy(pixels, 0, frame, 0, Math.min(pixels.length, frame.length));
        bitmap.setPixels(frame, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
        invalidate();
    }

    private void computeLayout() {
        int vw = getWidth(), vh = getHeight();
        int bw = bitmap.getWidth(), bh = bitmap.getHeight();
        if (vw == 0 || vh == 0) return;
        /* Zoom only when the screen is wider than tall. In portrait the whole
         * 640x480 desktop must stay visible, so fit it without cropping. */
        float fit = Math.min((float) vw / bw, (float) vh / bh);
        scale = zoom > 0f ? fit * zoom : (vw > vh ? fit * ZOOM : fit);
        int dw = Math.round(bw * scale);
        int dh = Math.round(bh * scale);
        /* Keep the pan inside the picture, so no gap shows at an edge. */
        float mx = Math.max(0f, (dw - vw) / 2f);
        panX = Math.max(-mx, Math.min(mx, panX));
        float my = Math.max(0f, dh - vh);
        panY = Math.max(-my, Math.min(0f, panY));
        offX = (vw - dw) / 2f + panX;
        /* Keep the top of the desktop in view when the zoom crops. */
        offY = dh > vh ? panY : (vh - dh) / 2f;
        dst.set(Math.round(offX), Math.round(offY), Math.round(offX) + dw, Math.round(offY) + dh);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(0xFF000000);
        computeLayout();
        canvas.drawBitmap(bitmap, src, dst, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (listener == null) return false;
        computeLayout();
        if (scale <= 0f) return false;
        float x = (e.getX() - offX) / scale;
        float y = (e.getY() - offY) / scale;
        int px = (int) Math.floor(x);
        int py = (int) Math.floor(y);
        if (px < 0) px = 0;
        if (py < 0) py = 0;
        if (px >= bitmap.getWidth()) px = bitmap.getWidth() - 1;
        if (py >= bitmap.getHeight()) py = bitmap.getHeight() - 1;

        boolean cropped = dst.width() > getWidth() || dst.height() > getHeight();
        boolean pan = panEnabled && cropped;

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (pan) {
                    /* Wait for a move before panning. A tap still clicks. */
                    dragging = false;
                    downX = e.getX();
                    downY = e.getY();
                    return true;
                }
                listener.onTouch(px, py, 1);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pan) {
                    if (!dragging) {
                        if (Math.abs(e.getX() - downX) <= touchSlop &&
                                Math.abs(e.getY() - downY) <= touchSlop) return true;
                        dragging = true;
                        downX = e.getX();
                        downY = e.getY();
                        return true;
                    }
                    panX += e.getX() - downX;
                    panY += e.getY() - downY;
                    downX = e.getX();
                    downY = e.getY();
                    invalidate();
                    return true;
                }
                listener.onTouch(px, py, 1);
                return true;
            case MotionEvent.ACTION_UP:
                if (pan) {
                    if (!dragging) {
                        listener.onTouch(px, py, 1);
                        listener.onTouch(px, py, 0);
                    }
                    dragging = false;
                    return true;
                }
                listener.onTouch(px, py, 0);
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (pan) {
                    dragging = false;
                    return true;
                }
                listener.onTouch(px, py, 0);
                return true;
            default:
                return true;
        }
    }
}
