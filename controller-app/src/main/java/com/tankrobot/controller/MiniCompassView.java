package com.tankrobot.controller;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import java.util.Locale;

/** Small, non-interactive chassis-heading compass. Heading is relative to the saved IMU mount reference. */
public final class MiniCompassView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path needle = new Path();
    private float headingDegrees;
    private boolean imuAvailable;
    private boolean mountCalibrated;
    private final float density;

    public MiniCompassView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setMinimumHeight(dp(62));
        setContentDescription("Chassis heading compass; relative to the saved phone mount reference.");
    }

    public void setHeading(double degrees, boolean available, boolean calibrated) {
        float next = (float) degrees;
        while (next > 180f) next -= 360f;
        while (next < -180f) next += 360f;
        headingDegrees = next;
        imuAvailable = available;
        mountCalibrated = calibrated;
        if (!available) {
            setContentDescription("Heading unavailable; waiting for Redmi Brain IMU telemetry.");
        } else if (!calibrated) {
            setContentDescription("Heading " + Math.round(next) + " degrees; mount calibration is required for chassis-relative heading.");
        } else {
            setContentDescription("Chassis heading " + Math.round(next) + " degrees relative to the saved forward reference.");
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float pad = dp(5);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF0D1722);
        canvas.drawRoundRect(new RectF(pad, pad, w - pad, h - pad), dp(9), dp(9), paint);

        float cx = dp(34);
        float cy = h / 2f;
        float radius = Math.min(dp(23), h * 0.36f);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.4f));
        paint.setColor(0xFF36516A);
        canvas.drawCircle(cx, cy, radius, paint);

        for (int i = 0; i < 16; i++) {
            double a = Math.toRadians(i * 22.5 - 90.0);
            float outer = radius - dp(2);
            float inner = outer - (i % 4 == 0 ? dp(6) : dp(3));
            paint.setStrokeWidth(i % 4 == 0 ? dp(1.6f) : dp(1f));
            paint.setColor(i == 12 ? 0xFF20C5C2 : 0xFF587086);
            canvas.drawLine(
                    cx + (float) Math.cos(a) * inner,
                    cy + (float) Math.sin(a) * inner,
                    cx + (float) Math.cos(a) * outer,
                    cy + (float) Math.sin(a) * outer,
                    paint
            );
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF20C5C2);
        canvas.drawCircle(cx, cy, dp(2.4f), paint);

        if (imuAvailable) {
            canvas.save();
            canvas.rotate(headingDegrees, cx, cy);
            paint.setColor(mountCalibrated ? 0xFF20C5C2 : 0xFFC18435);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2.6f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(cx, cy + dp(7), cx, cy - radius + dp(6), paint);
            paint.setStyle(Paint.Style.FILL);
            needle.reset();
            needle.moveTo(cx, cy - radius + dp(2));
            needle.lineTo(cx - dp(4), cy - radius + dp(10));
            needle.lineTo(cx + dp(4), cy - radius + dp(10));
            needle.close();
            canvas.drawPath(needle, paint);
            canvas.restore();
        } else {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.5f));
            paint.setColor(0xFF718397);
            canvas.drawLine(cx - dp(8), cy, cx + dp(8), cy, paint);
            canvas.drawLine(cx, cy - dp(8), cx, cy + dp(8), paint);
        }

        float tx = dp(68);
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        paint.setTextSize(dp(9));
        paint.setColor(0xFF9CB0C2);
        canvas.drawText("CHASSIS HEADING", tx, cy - dp(9), paint);

        paint.setTextSize(dp(17));
        paint.setColor(imuAvailable ? (mountCalibrated ? 0xFFEAF2F8 : 0xFFFFC266) : 0xFF718397);
        String heading = imuAvailable ? String.format(Locale.US, "%+.0f°", headingDegrees) : "--°";
        canvas.drawText(heading, tx, cy + dp(11), paint);

        paint.setTextSize(dp(8));
        paint.setColor(mountCalibrated ? 0xFF66D6A5 : 0xFFC18435);
        String hint = !imuAvailable ? "WAITING FOR BRAIN IMU" :
                (mountCalibrated ? "0° = SAVED FORWARD REFERENCE" : "CALIBRATE MOUNT FOR CHASSIS ZERO");
        canvas.drawText(hint, tx + dp(54), cy + dp(10), paint);
    }

    private int dp(float value) { return (int) (value * density + 0.5f); }
}
