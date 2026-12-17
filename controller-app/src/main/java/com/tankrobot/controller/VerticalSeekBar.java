package com.tankrobot.controller;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.SeekBar;

/** Vertical SeekBar compatible with Android 5. The midpoint is zero; top is forward. */
public final class VerticalSeekBar extends SeekBar {
    public VerticalSeekBar(Context c) { super(c); init(); }
    public VerticalSeekBar(Context c, AttributeSet a) { super(c, a); init(); }
    public VerticalSeekBar(Context c, AttributeSet a, int s) { super(c, a, s); init(); }
    public interface TouchStateListener { void onTouchState(boolean active); }
    private TouchStateListener touchStateListener;
    public void setTouchStateListener(TouchStateListener listener) { touchStateListener = listener; }
    private void init() { setMax(200); setProgress(100); }
    @Override protected synchronized void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(heightMeasureSpec, widthMeasureSpec);
        setMeasuredDimension(getMeasuredHeight(), getMeasuredWidth());
    }
    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.rotate(-90);
        canvas.translate(-getHeight(), 0);
        super.onDraw(canvas);
        canvas.restore();
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        int action = event.getAction();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            float y = event.getY();
            float ratio = 1f - Math.max(0f, Math.min(1f, y / Math.max(1f, getHeight())));
            setProgress(Math.round(ratio * getMax()));
            if (action == MotionEvent.ACTION_DOWN) { setPressed(true); if (touchStateListener != null) touchStateListener.onTouchState(true); }
            if (action == MotionEvent.ACTION_UP) { setPressed(false); if (touchStateListener != null) touchStateListener.onTouchState(false); performClick(); }
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) { setPressed(false); if (touchStateListener != null) touchStateListener.onTouchState(false); return true; }
        return true;
    }
    @Override public boolean performClick() { super.performClick(); return true; }
}
