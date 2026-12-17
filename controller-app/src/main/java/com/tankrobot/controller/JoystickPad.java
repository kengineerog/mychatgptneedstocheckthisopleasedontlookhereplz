package com.tankrobot.controller;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

/**
 * API-21-compatible virtual joystick.
 *
 * It explicitly locks the parent ScrollView out for the duration of a drag.
 * Without this, an upward joystick movement can be intercepted as page scrolling.
 * Values are normalized to -100..100 and release/cancel always returns neutral.
 */
public final class JoystickPad extends View {
    public interface Listener {
        void onMove(int x, int y, boolean active);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Listener listener;
    private float centerX;
    private float centerY;
    private float radius;
    private float puckX;
    private float puckY;
    private boolean active;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;

    public JoystickPad(Context context, Listener listener) {
        super(context);
        if (listener == null) {
            throw new IllegalArgumentException("Joystick listener must not be null");
        }
        this.listener = listener;
        setMinimumHeight(260);
        setFocusable(true);
        setClickable(true);
        setLongClickable(false);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        centerX = width / 2f;
        centerY = height / 2f;
        radius = Math.max(1f, Math.min(width, height) * 0.39f);
        puckX = centerX;
        puckY = centerY;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(20, 32, 45));
        canvas.drawCircle(centerX, centerY, radius, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setColor(Color.rgb(92, 111, 130));
        canvas.drawCircle(centerX, centerY, radius, paint);
        canvas.drawLine(centerX - radius, centerY, centerX + radius, centerY, paint);
        canvas.drawLine(centerX, centerY - radius, centerX, centerY + radius, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(active ? Color.rgb(34, 184, 165) : Color.rgb(58, 76, 96));
        canvas.drawCircle(puckX, puckY, Math.max(28f, radius * 0.22f), paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final int action = event.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            activePointerId = event.getPointerId(0);
            // Critical: stop ScrollView from treating vertical joystick travel as a scroll.
            requestParentDisallowIntercept(true);
            updateFromTouch(event, 0);
            return true;
        }

        if (action == MotionEvent.ACTION_MOVE) {
            if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                return false;
            }
            int pointerIndex = event.findPointerIndex(activePointerId);
            if (pointerIndex < 0) {
                finishGesture(false);
                return true;
            }
            updateFromTouch(event, pointerIndex);
            return true;
        }

        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            // Keep the original finger as the control pointer; ignore extra fingers.
            requestParentDisallowIntercept(true);
            return true;
        }

        if (action == MotionEvent.ACTION_POINTER_UP) {
            int liftedIndex = event.getActionIndex();
            if (event.getPointerId(liftedIndex) == activePointerId) {
                // Do not transfer drive authority to an unexpected second finger.
                finishGesture(false);
            }
            return true;
        }

        if (action == MotionEvent.ACTION_UP) {
            if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                finishGesture(true);
            } else {
                requestParentDisallowIntercept(false);
            }
            return true;
        }

        if (action == MotionEvent.ACTION_CANCEL) {
            finishGesture(false);
            return true;
        }

        return true;
    }

    private void updateFromTouch(MotionEvent event, int pointerIndex) {
        float dx = event.getX(pointerIndex) - centerX;
        float dy = event.getY(pointerIndex) - centerY;
        float length = (float) Math.sqrt(dx * dx + dy * dy);

        if (length > radius && length > 0f) {
            float scale = radius / length;
            dx *= scale;
            dy *= scale;
        }

        active = true;
        puckX = centerX + dx;
        puckY = centerY + dy;

        int x = Math.round(dx / radius * 100f);
        int y = Math.round(-dy / radius * 100f);
        listener.onMove(x, y, true);
        invalidate();
    }

    private void finishGesture(boolean clicked) {
        boolean wasActive = active || activePointerId != MotionEvent.INVALID_POINTER_ID;
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        active = false;
        puckX = centerX;
        puckY = centerY;

        // Always release the parent lock, including cancellation and pointer loss.
        requestParentDisallowIntercept(false);

        if (wasActive) {
            listener.onMove(0, 0, false);
        }
        invalidate();

        if (clicked) {
            performClick();
        }
    }

    private void requestParentDisallowIntercept(boolean disallow) {
        ViewParent parent = getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(disallow);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        // If the Activity removes the view mid-gesture, never leave a non-zero command.
        finishGesture(false);
        super.onDetachedFromWindow();
    }
}
