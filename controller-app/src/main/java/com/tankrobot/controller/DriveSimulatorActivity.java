package com.tankrobot.controller;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;

/** Offline UI simulator. It has no RobotClient and cannot send network or motor commands. */
public final class DriveSimulatorActivity extends Activity {
    private TextView values;
    private TextView mapping;
    private int x, y, speed = 65;
    private void update() {
        int[] mixed = DriveMath.mixJoystick(x, y);
        int[] scaled = DriveMath.scale(mixed[0], mixed[1], speed);
        values.setText("SIMULATED OUTPUT\nUI LEFT: " + scaled[0] + "\nUI RIGHT: " + scaled[1] + "\nSpeed profile: " + speed + "%");
        mapping.setText("Mapping: UI LEFT → physical RIGHT / Driver 1 (" + scaled[0] + ")\nUI RIGHT → physical LEFT / Driver 2 (" + scaled[1] + ")");
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(20,18,20,20); root.setBackgroundColor(0xFF10151D);
        scroll.addView(root);
        TextView title = text("OFFLINE DRIVE SIMULATOR", 23, true); root.addView(title);
        TextView banner = text("SIMULATION ONLY • NO NETWORK • NO MOTOR OUTPUT", 13, true); banner.setTextColor(0xFFFFC857); root.addView(banner);
        TextView hint = text("Move the controls to inspect the differential track mixer and direction mapping. This screen has no connection to Tank Brain or the ESP32.", 13, false); root.addView(hint);
        values = text("SIMULATED OUTPUT\nUI LEFT: 0\nUI RIGHT: 0", 20, true); values.setGravity(Gravity.CENTER); values.setPadding(12,18,12,18); values.setBackgroundColor(0xFF1A2634); root.addView(values, new LinearLayout.LayoutParams(-1,-2));
        mapping = text("", 13, false); mapping.setPadding(0,12,0,12); root.addView(mapping);
        TextView speedLabel = text("JOYSTICK PREVIEW", 15, true); root.addView(speedLabel);
        JoystickPad joystick = new JoystickPad(this, (steerX, throttleY, active) -> {
            x = steerX; y = throttleY; update();
        });
        root.addView(joystick, new LinearLayout.LayoutParams(-1, 260));
        TextView profileLabel = text("SPEED PROFILE", 15, true); root.addView(profileLabel);
        LinearLayout profiles = new LinearLayout(this); profiles.setOrientation(LinearLayout.HORIZONTAL);
        profiles.addView(button("ECO 40%", v -> { speed=40; update(); }), new LinearLayout.LayoutParams(0,-2,1));
        profiles.addView(button("CRUISE 65%", v -> { speed=65; update(); }), new LinearLayout.LayoutParams(0,-2,1));
        profiles.addView(button("HIGH 80%", v -> { speed=80; update(); }), new LinearLayout.LayoutParams(0,-2,1)); root.addView(profiles);
        TextView steer = text("STEERING (left / right)", 14, true); root.addView(steer);
        SeekBar steering = new SeekBar(this); steering.setMax(200); steering.setProgress(100); root.addView(steering);
        TextView throttle = text("THROTTLE (reverse / forward)", 14, true); root.addView(throttle);
        SeekBar drive = new SeekBar(this); drive.setMax(200); drive.setProgress(100); root.addView(drive);
        SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) { x = steering.getProgress()-100; y = drive.getProgress()-100; update(); }
            public void onStartTrackingTouch(SeekBar bar) {} public void onStopTrackingTouch(SeekBar bar) {}
        }; steering.setOnSeekBarChangeListener(listener); drive.setOnSeekBarChangeListener(listener);
        root.addView(button("CENTER CONTROLS", v -> { steering.setProgress(100); drive.setProgress(100); x=0; y=0; update(); }));
        root.addView(button("CLOSE SIMULATOR", v -> finish()));
        setContentView(scroll); update();
    }
    private TextView text(String value, int size, boolean bold) { TextView t=new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(Color.WHITE); if(bold)t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); t.setPadding(0,6,0,6); return t; }
    private Button button(String label, View.OnClickListener action) { Button b=new Button(this); b.setText(label); b.setAllCaps(false); b.setTextColor(Color.WHITE); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF245B75)); b.setOnClickListener(action); return b; }
}
