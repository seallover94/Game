package com.sbvision.intelligence;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.List;

class EventTrackerTest {

    private EventTracker tracker;

    @BeforeEach
    void setUp() {
        tracker = new EventTracker();
    }

    @Test
    void allEventsLoaded() {
        assertTrue(tracker.allEvents().size() >= 8);
    }

    @Test
    void noActiveEventsInitially() {
        assertTrue(tracker.activeEvents().isEmpty());
    }

    @Test
    void markActiveAndEnded() {
        tracker.markActive("mining_fiesta");
        assertEquals(1, tracker.activeEvents().size());
        assertEquals("mining_fiesta", tracker.activeEvents().getFirst().eventId());

        tracker.markEnded("mining_fiesta");
        assertTrue(tracker.activeEvents().isEmpty());
    }

    @Test
    void upcomingEventsRespectLimit() {
        List<EventTracker.EventStatus> upcoming = tracker.upcomingEvents(3);
        assertTrue(upcoming.size() <= 3);
    }

    @Test
    void activeEventsSortedFirst() {
        tracker.markActive("spooky_festival");
        List<EventTracker.EventStatus> all = tracker.allEventStatuses();
        assertTrue(all.getFirst().active());
    }

    @Test
    void profitMultiplierForActiveEvent() {
        tracker.markActive("mining_fiesta");
        var mult = tracker.currentProfitMultiplier("mining");
        assertTrue(mult.isPresent());
        assertEquals(2.0, mult.get(), 0.01);
    }

    @Test
    void noMultiplierWhenNoActiveEvent() {
        var mult = tracker.currentProfitMultiplier("mining");
        assertTrue(mult.isEmpty());
    }

    @Test
    void skyblockDateCalculation() {
        var date = tracker.currentSbDate();
        assertTrue(date.year() > 0);
        assertTrue(date.month() >= 1 && date.month() <= 12);
        assertTrue(date.day() >= 1 && date.day() <= 31);
        assertFalse(date.monthName().equals("Unknown"));
        assertFalse(date.toString().isBlank());
    }

    @Test
    void eventStatusHasTimeEstimates() {
        List<EventTracker.EventStatus> all = tracker.allEventStatuses();
        for (var status : all) {
            assertNotNull(status.timeUntilStart());
            assertNotNull(status.timeUntilEnd());
            assertFalse(status.eventName().isBlank());
        }
    }
}
