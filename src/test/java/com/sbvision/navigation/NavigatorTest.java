package com.sbvision.navigation;

import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.world.PlayerLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NavigatorTest {
    private Navigator navigator;

    @BeforeEach
    void setUp() {
        navigator = new Navigator(new KnowledgeBase());
    }

    @Test
    void initialState() {
        assertEquals(NavigationState.IDLE, navigator.state());
        assertEquals(PlayerLocation.UNKNOWN, navigator.currentLocation());
        assertTrue(navigator.currentTarget().isEmpty());
    }

    @Test
    void navigateToKnownLocation() {
        navigator.navigateTo("garden");
        assertEquals(NavigationState.NAVIGATING, navigator.state());
        assertTrue(navigator.currentTarget().isPresent());
        assertEquals("Garden", navigator.currentTarget().get().locationName());
    }

    @Test
    void arrivalDetected() {
        navigator.navigateTo("garden");
        navigator.updateLocation(new PlayerLocation("Garden", "", 1.0, null, null, null));
        assertEquals(NavigationState.ARRIVED, navigator.state());
    }

    @Test
    void cancelNavigation() {
        navigator.navigateTo("hub");
        navigator.cancelNavigation();
        assertEquals(NavigationState.IDLE, navigator.state());
        assertTrue(navigator.currentTarget().isEmpty());
    }

    @Test
    void historyTracked() {
        navigator.navigateTo("hub");
        navigator.updateLocation(new PlayerLocation("Hub", "", 1.0, null, null, null));
        assertFalse(navigator.history().isEmpty());
    }

    @Test
    void travelTimeToSameLocationIsZero() {
        assertEquals(0, navigator.estimatedTravelTime("hub", "hub"));
    }

    @Test
    void travelTimeToDifferentLocationPositive() {
        assertTrue(navigator.estimatedTravelTime("hub", "garden") > 0);
    }

    @Test
    void recoveryEmptyWhenNotStuck() {
        assertTrue(navigator.suggestRecovery().isEmpty());
    }
}
