package com.okereke.rpgloot;

import org.junit.Test;

import static org.junit.Assert.*;

public class CustomDropServiceTest {

    @Test
    public void probabilityBoundariesAreExact() {
        assertFalse(CustomDropService.roll(0, 0));
        assertFalse(CustomDropService.roll(0, 99.99));
        assertTrue(CustomDropService.roll(100, 0));
        assertTrue(CustomDropService.roll(100, 99.99));
        assertFalse(CustomDropService.roll(25, 25));
        assertTrue(CustomDropService.roll(25, 24.99));
    }

    @Test
    public void invalidProbabilityNeverSucceeds() {
        assertFalse(CustomDropService.roll(Double.NaN, 0));
        assertFalse(CustomDropService.roll(Double.POSITIVE_INFINITY, 0));
        assertFalse(CustomDropService.roll(-1, 0));
    }
}
