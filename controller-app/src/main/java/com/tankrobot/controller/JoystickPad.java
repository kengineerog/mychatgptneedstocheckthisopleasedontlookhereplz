package com.tankrobot.controller;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Color;
import android.view.MotionEvent;
import android.view.View;

/** Simple API-21-compatible virtual joystick. Values are normalized to -100..100. */
public final class JoystickPad extends View {
    public interface Listener { void onMove(int x, int y, boolean active); }
    private final Paint paint = new Paint(3);
    private final Listener listener;
    private float centerX, centerY, radius, puckX, puckY;
    private boolean active;

    public JoystickPad(Context context, Listener listener) {
        super(context); this.listener = listener;
        setMinimumHeight(260); setFocusable(true);
        puckX = 0; puckY = 0;
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        centerX = w / 2f; centerY = h / 2f;
        radius = Math.max(40f, Math.min(w, h) * 0.39f);
        puckX = centerX; puckY = centerY;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setColor(Color.rgb(28, 38, 50)); paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(centerX, centerY, radius, paint);
        paint.setColor(Color.rgb(92, 111, 130)); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3f);
        canvas.drawCircle(centerX, centerY, radius, paint);
        canvas.drawLine(centerX - radius, centerY, centerX + radius, centerY, paint);
        canvas.drawLine(centerX, centerY - radius, centerX, centerY + radius, paint);
        paint.setColor(active ? Color.rgb(34, 184, 165) : Color.rgb(58, 76, 96)); paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(puckX, puckY, Math.max(28f, radius * 0.22f), paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        float dx = event.getX() - centerX, dy = event.getY() - centerY;
        float len = (float)Math.sqrt(dx * dx + dy * dy);
        if (len > radius && len > 0) { dx = dx * radius / len; dy = dy * radius / len; }
        if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
            active = true; puckX = centerX + dx; puckY = centerY + dy;
            int x = Math.round(dx / radius * 100f);
            int y = Math.round(-dy / radius * 100f);
            listener.onMove(x, y, true); invalidate(); return true;
        }
        if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
            active = false; puckX = centerX; puckY = centerY;
            listener.onMove(0, 0, false); invalidate(); return true;
        }
        return true;
    }
}
