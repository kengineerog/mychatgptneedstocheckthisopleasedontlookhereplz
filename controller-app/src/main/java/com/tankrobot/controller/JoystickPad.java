package com.tankrobot.controller;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.View;

/** API-21-compatible joystick that captures drags from its parent ScrollView. */
public final class JoystickPad extends View {
    public interface Listener { void onMove(int x, int y, boolean active); }
    private static final int INVALID_POINTER = -1;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Listener listener;
    private float centerX, centerY, radius, puckX, puckY;
    private boolean active;
    private int activePointerId = INVALID_POINTER;

    public JoystickPad(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setMinimumHeight(260);
        setFocusable(true);
        setClickable(true);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        centerX = w / 2f;
        centerY = h / 2f;
        radius = Math.max(40f, Math.min(w, h) * 0.39f);
        puckX = centerX;
        puckY = centerY;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setColor(Color.rgb(28, 38, 50));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(centerX, centerY, radius, paint);
        paint.setColor(Color.rgb(92, 111, 130));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        canvas.drawCircle(centerX, centerY, radius, paint);
        canvas.drawLine(centerX - radius, centerY, centerX + radius, centerY, paint);
        canvas.drawLine(centerX, centerY - radius, centerX, centerY + radius, paint);
        paint.setColor(active ? Color.rgb(34, 184, 165) : Color.rgb(58, 76, 96));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(puckX, puckY, Math.max(28f, radius * 0.22f), paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                activePointerId = event.getPointerId(0);
                captureParentGesture();
                updateFrom(event.getX(0), event.getY(0));
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                captureParentGesture();
                return true;
            case MotionEvent.ACTION_MOVE: {
                int index = event.findPointerIndex(activePointerId);
                if (index < 0) {
                    finishGesture();
                    return true;
                }
                captureParentGesture();
                updateFrom(event.getX(index), event.getY(index));
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                int liftedIndex = event.getActionIndex();
                if (event.getPointerId(liftedIndex) == activePointerId) {
                    int replacement = liftedIndex == 0 ? 1 : 0;
                    if (replacement < event.getPointerCount()) {
                        activePointerId = event.getPointerId(replacement);
                        updateFrom(event.getX(replacement), event.getY(replacement));
                    } else {
                        finishGesture();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                finishGesture();
                return true;
            default:
                return true;
        }
    }

    /** Exposed to the parent ScrollView so it cannot steal a live joystick drag. */
    public boolean isGestureActive() { return active; }

    private void captureParentGesture() {
        requestAncestorInterception(true);
    }

    private void requestAncestorInterception(boolean disallow) {
        ViewParent parent = getParent();
        while (parent != null) {
            parent.requestDisallowInterceptTouchEvent(disallow);
            if (parent instanceof View) parent = ((View) parent).getParent();
            else break;
        }
    }

    private void updateFrom(float touchX, float touchY) {
        float dx = touchX - centerX;
        float dy = touchY - centerY;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length > radius && length > 0f) {
            dx = dx * radius / length;
            dy = dy * radius / length;
        }
        active = true;
        puckX = centerX + dx;
        puckY = centerY + dy;
        listener.onMove(Math.round(dx / radius * 100f), Math.round(-dy / radius * 100f), true);
        invalidate();
    }

    private void finishGesture() {
        boolean wasActive = active;
        active = false;
        activePointerId = INVALID_POINTER;
        puckX = centerX;
        puckY = centerY;
        requestAncestorInterception(false);
        if (wasActive) listener.onMove(0, 0, false);
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        finishGesture();
        super.onDetachedFromWindow();
    }
}
