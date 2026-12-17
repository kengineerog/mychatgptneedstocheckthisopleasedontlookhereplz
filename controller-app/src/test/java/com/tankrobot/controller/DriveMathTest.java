package com.tankrobot.controller;

import org.junit.Test;
import static org.junit.Assert.*;

public class DriveMathTest {
    @Test public void neutralJoystickIsZero() { assertArrayEquals(new int[]{0,0}, DriveMath.mixJoystick(0,0)); }
    @Test public void straightForwardDrivesBothUiTracksForward() { assertArrayEquals(new int[]{100,100}, DriveMath.mixJoystick(0,100)); }
    @Test public void straightReverseDrivesBothUiTracksReverse() { assertArrayEquals(new int[]{-100,-100}, DriveMath.mixJoystick(0,-100)); }
    @Test public void rightTurnUsesDifferentialMixing() { assertArrayEquals(new int[]{100,-100}, DriveMath.mixJoystick(100,0)); }
    @Test public void outputsAreClamped() { assertArrayEquals(new int[]{100,0}, DriveMath.mixJoystick(100,100)); }
    @Test public void profileScalingIsBounded() { assertArrayEquals(new int[]{50,-25}, DriveMath.scale(100,-50,50)); }
}
