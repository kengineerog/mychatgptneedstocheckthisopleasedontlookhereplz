package com.tankrobot.controller;

import org.junit.Test;
import static org.junit.Assert.*;

public class DriveMathTest {
    @Test public void neutralJoystickIsZero() { assertArrayEquals(new int[]{0,0}, DriveMath.mixJoystick(0,0)); }
    @Test public void straightForwardDrivesBothUiTracksForward() { assertArrayEquals(new int[]{100,100}, DriveMath.mixJoystick(0,100)); }
    @Test public void straightReverseDrivesBothUiTracksReverse() { assertArrayEquals(new int[]{-100,-100}, DriveMath.mixJoystick(0,-100)); }
    @Test public void joystickRightTurnsTowardPhysicalRight() {
        // Output 0 is physical RIGHT / D1, output 1 is physical LEFT / D2.
        // A right turn must drive the left track faster than the right track.
        assertArrayEquals(new int[]{-100,100}, DriveMath.mixJoystick(100,0));
    }
    @Test public void joystickLeftTurnsTowardPhysicalLeft() {
        assertArrayEquals(new int[]{100,-100}, DriveMath.mixJoystick(-100,0));
    }
    @Test public void rightSteeringWithForwardThrottleSlowsPhysicalRightTrack() {
        assertArrayEquals(new int[]{50,100}, DriveMath.mixJoystick(50,100));
    }
    @Test public void outputsAreClamped() { assertArrayEquals(new int[]{0,100}, DriveMath.mixJoystick(100,100)); }
    @Test public void profileScalingIsBounded() { assertArrayEquals(new int[]{50,-25}, DriveMath.scale(100,-50,50)); }
}
