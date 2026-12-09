package com.sbvision.intelligence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.*;
import java.util.*;

/**
 * Tracks SkyBlock recurring events and calculates when they'll next occur.
 * Events follow real-time schedules or SkyBlock calendar time
 * (1 SB year = 124 hours real time, 1 SB month = ~31 min).
 */
public class EventTracker {
    private static final Logger LOG = LoggerFactory.getLogger(EventTracker.class);

    private static final double SB_YEAR_HOURS = 124.0;
    private static final double SB_MONTH_MINUTES = SB_YEAR_HOURS * 60.0 / 12.0;
    private static final Instant SB_EPOCH = Instant.parse("2019-06-11T17:55:00Z");

    private final Map<String, Instant> activeEvents = new LinkedHashMap<>();

    public record SkyBlockEvent(
            String id,
            String name,
            String description,
            EventType type,
            int sbMonth,
            int sbDay,
            int durationMinutes,
            double profitMultiplier,
            List<String> activities
    ) {}

    public enum EventType {
        RECURRING_CALENDAR,
        RECURRING_INTERVAL,
        SPECIAL
    }

    public record EventStatus(
            String eventId,
            String eventName,
            boolean active,
            Duration timeUntilStart,
            Duration timeUntilEnd,
            double profitMultiplier,
            List<String> activities
    ) implements Comparable<EventStatus> {
        @Override
        public int compareTo(EventStatus o) {
            if (this.active && !o.active) return -1;
            if (!this.active && o.active) return 1;
            return this.timeUntilStart.compareTo(o.timeUntilStart);
        }
    }

    public void markActive(String eventId) {
        activeEvents.put(eventId, Instant.now());
        LOG.info("Event started: {}", eventId);
    }

    public void markEnded(String eventId) {
        activeEvents.remove(eventId);
        LOG.info("Event ended: {}", eventId);
    }

    public List<EventStatus> allEventStatuses() {
        Instant now = Instant.now();
        List<EventStatus> statuses = new ArrayList<>();

        for (SkyBlockEvent event : EVENTS) {
            boolean active = activeEvents.containsKey(event.id());
            Duration untilStart;
            Duration untilEnd;

            if (active) {
                untilStart = Duration.ZERO;
                Instant started = activeEvents.get(event.id());
                untilEnd = Duration.between(now, started.plusSeconds(event.durationMinutes() * 60L));
                if (untilEnd.isNegative()) untilEnd = Duration.ZERO;
            } else {
                untilStart = estimateTimeUntil(event, now);
                untilEnd = untilStart.plusMinutes(event.durationMinutes());
            }

            statuses.add(new EventStatus(
                    event.id(), event.name(), active,
                    untilStart, untilEnd,
                    event.profitMultiplier(), event.activities()
            ));
        }

        Collections.sort(statuses);
        return statuses;
    }

    public List<EventStatus> upcomingEvents(int limit) {
        List<EventStatus> all = allEventStatuses();
        return all.subList(0, Math.min(limit, all.size()));
    }

    public List<EventStatus> activeEvents() {
        return allEventStatuses().stream().filter(EventStatus::active).toList();
    }

    public Optional<Double> currentProfitMultiplier(String activity) {
        return activeEvents().stream()
                .filter(e -> e.activities().contains(activity))
                .mapToDouble(EventStatus::profitMultiplier)
                .max()
                .stream().boxed().findFirst();
    }

    public SkyBlockDate currentSbDate() {
        Instant now = Instant.now();
        long minutesSinceEpoch = Duration.between(SB_EPOCH, now).toMinutes();
        double sbMonths = minutesSinceEpoch / SB_MONTH_MINUTES;
        int totalMonths = (int) sbMonths;
        int year = totalMonths / 12;
        int month = (totalMonths % 12) + 1;
        int day = (int) ((sbMonths - totalMonths) * 31) + 1;
        return new SkyBlockDate(year, month, day);
    }

    public record SkyBlockDate(int year, int month, int day) {
        public String monthName() {
            return switch (month) {
                case 1 -> "Early Spring";
                case 2 -> "Spring";
                case 3 -> "Late Spring";
                case 4 -> "Early Summer";
                case 5 -> "Summer";
                case 6 -> "Late Summer";
                case 7 -> "Early Autumn";
                case 8 -> "Autumn";
                case 9 -> "Late Autumn";
                case 10 -> "Early Winter";
                case 11 -> "Winter";
                case 12 -> "Late Winter";
                default -> "Unknown";
            };
        }

        @Override
        public String toString() {
            return String.format("Year %d, %s %d", year, monthName(), day);
        }
    }

    private Duration estimateTimeUntil(SkyBlockEvent event, Instant now) {
        if (event.type() == EventType.RECURRING_INTERVAL) {
            return Duration.ofHours(2);
        }

        SkyBlockDate current = currentSbDate();
        int currentMonth = current.month();
        int eventMonth = event.sbMonth();

        int monthsAway = eventMonth - currentMonth;
        if (monthsAway <= 0) monthsAway += 12;

        long minutesAway = (long) (monthsAway * SB_MONTH_MINUTES);
        return Duration.ofMinutes(minutesAway);
    }

    private static final List<SkyBlockEvent> EVENTS = List.of(
            new SkyBlockEvent("spooky_festival", "Spooky Festival", "Collect candy, fight mobs for event rewards",
                    EventType.RECURRING_CALENDAR, 8, 29, 60, 1.5, List.of("combat")),
            new SkyBlockEvent("mining_fiesta", "Mining Fiesta", "Increased mining drops and special ores",
                    EventType.RECURRING_INTERVAL, 0, 0, 60, 2.0, List.of("mining")),
            new SkyBlockEvent("fishing_festival", "Fishing Festival", "Rare sea creatures and bonus catch rates",
                    EventType.RECURRING_CALENDAR, 5, 1, 60, 1.8, List.of("fishing")),
            new SkyBlockEvent("jerry_workshop", "Jerry's Workshop", "Winter event with gifts and special mobs",
                    EventType.RECURRING_CALENDAR, 12, 1, (int) SB_MONTH_MINUTES, 1.3, List.of("mining", "combat")),
            new SkyBlockEvent("new_year", "New Year Celebration", "Fireworks cake and gifts",
                    EventType.RECURRING_CALENDAR, 12, 31, 30, 1.0, List.of()),
            new SkyBlockEvent("dark_auction", "Dark Auction", "Bid on rare items every 3 SB days",
                    EventType.RECURRING_INTERVAL, 0, 0, 5, 1.0, List.of()),
            new SkyBlockEvent("jacob_contest", "Jacob's Farming Contest", "Compete for farming medals every 3 SB days",
                    EventType.RECURRING_INTERVAL, 0, 0, 20, 2.0, List.of("farming")),
            new SkyBlockEvent("fallen_star", "Fallen Star", "Mine fallen star fragments on private island",
                    EventType.RECURRING_INTERVAL, 0, 0, 10, 1.5, List.of("mining")),
            new SkyBlockEvent("traveling_zoo", "Traveling Zoo", "Buy rare pets from the traveling zoo",
                    EventType.RECURRING_CALENDAR, 4, 1, (int) SB_MONTH_MINUTES, 1.0, List.of()),
            new SkyBlockEvent("election", "Mayor Election", "Vote for mayor with unique perks",
                    EventType.RECURRING_CALENDAR, 3, 27, (int) (SB_MONTH_MINUTES * 0.5), 1.0, List.of())
    );

    public List<SkyBlockEvent> allEvents() { return EVENTS; }
}
