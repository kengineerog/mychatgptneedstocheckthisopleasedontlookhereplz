package com.tankrobot.controller;

/** Pure drive-mixing math shared by the live UI and offline simulator. No networking or hardware access. */
public final class DriveMath {
    private DriveMath() {}
    public static int clamp(int value) { return Math.max(-100, Math.min(100, value)); }
    /** x is steering (-100..100), y is forward/reverse (-100..100).
     * Positive x means joystick RIGHT: physical LEFT speeds up and physical RIGHT slows down.
     * Output 0 is UI-left / physical RIGHT / Driver 1; output 1 is UI-right / physical LEFT / Driver 2.
     */
    public static int[] mixJoystick(int x, int y) {
        int leftUi = clamp(y - x);
        int rightUi = clamp(y + x);
        return new int[] { leftUi, rightUi };
    }
    public static int[] scale(int leftUi, int rightUi, int percent) {
        int p = Math.max(0, Math.min(100, percent));
        return new int[] { clamp(leftUi) * p / 100, clamp(rightUi) * p / 100 };
    }
}
