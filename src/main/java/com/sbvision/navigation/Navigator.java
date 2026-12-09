package com.sbvision.navigation;

import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.knowledge.SkyBlockLocation;
import com.sbvision.world.PlayerLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Environment-awareness and navigation intelligence.
 * Tracks position, plans routes, detects when stuck, and recovers.
 */
public final class Navigator {
    private static final Logger LOG = LoggerFactory.getLogger(Navigator.class);

    private final KnowledgeBase knowledge;
    private final AtomicReference<PlayerLocation> currentLocation = new AtomicReference<>(PlayerLocation.UNKNOWN);
    private final AtomicReference<NavigationState> state = new AtomicReference<>(NavigationState.IDLE);
    private final AtomicReference<NavigationTarget> target = new AtomicReference<>();
    private final Deque<NavigationEvent> history = new ArrayDeque<>();
    private static final int MAX_HISTORY = 100;
    private volatile Instant navigationStarted;
    private volatile int stuckCount = 0;
    private static final Duration STUCK_THRESHOLD = Duration.ofSeconds(30);

    public Navigator(KnowledgeBase knowledge) {
        this.knowledge = Objects.requireNonNull(knowledge);
    }

    public void updateLocation(PlayerLocation location) {
        PlayerLocation prev = currentLocation.getAndSet(location);
        String prevArea = prev.area() != null ? prev.area() : "";
        String newArea = location.area() != null ? location.area() : "";
        if (!prevArea.equals(newArea)) {
            LOG.info("Location changed: {} -> {}", prevArea, newArea);
            addEvent(new NavigationEvent(Instant.now(), "location_change",
                    prevArea + " -> " + newArea));
            NavigationTarget t = target.get();
            if (t != null && newArea.equalsIgnoreCase(t.locationName())) {
                state.set(NavigationState.ARRIVED);
                LOG.info("Arrived at target: {}", t.locationName());
            }
            stuckCount = 0;
        }
        checkStuck(location);
    }

    public void navigateTo(String locationId) {
        Optional<SkyBlockLocation> loc = Optional.ofNullable(knowledge.locations().get(locationId));
        if (loc.isPresent()) {
            NavigationTarget t = NavigationTarget.to(locationId, loc.get().name(), "Strategy requires this location");
            target.set(t);
            state.set(NavigationState.NAVIGATING);
            navigationStarted = Instant.now();
            stuckCount = 0;
            LOG.info("Navigating to: {}", loc.get().name());
            addEvent(new NavigationEvent(Instant.now(), "navigate", "Target: " + loc.get().name()));
        } else {
            LOG.warn("Unknown location: {}", locationId);
        }
    }

    public void cancelNavigation() {
        target.set(null);
        state.set(NavigationState.IDLE);
    }

    private void checkStuck(PlayerLocation location) {
        if (state.get() != NavigationState.NAVIGATING) return;
        if (navigationStarted != null && Duration.between(navigationStarted, Instant.now()).compareTo(STUCK_THRESHOLD) > 0) {
            NavigationTarget t = target.get();
            String area = location.area() != null ? location.area() : "";
            if (t != null && !area.equalsIgnoreCase(t.locationName())) {
                stuckCount++;
                if (stuckCount >= 3) {
                    state.set(NavigationState.STUCK);
                    LOG.warn("Navigation appears stuck trying to reach {}", t.locationName());
                    addEvent(new NavigationEvent(Instant.now(), "stuck", "Cannot reach " + t.locationName()));
                }
            }
        }
    }

    public Optional<String> suggestRecovery() {
        if (state.get() == NavigationState.STUCK) {
            return Optional.of("Try using /warp or walking to hub first, then navigate to target");
        }
        if (state.get() == NavigationState.LOST) {
            return Optional.of("Open SkyBlock menu to determine location, or warp to hub");
        }
        return Optional.empty();
    }

    public double estimatedTravelTime(String fromLocation, String toLocation) {
        if (fromLocation.equals(toLocation)) return 0;
        return 15.0;
    }

    public PlayerLocation currentLocation() { return currentLocation.get(); }
    public NavigationState state() { return state.get(); }
    public Optional<NavigationTarget> currentTarget() { return Optional.ofNullable(target.get()); }
    public int stuckCount() { return stuckCount; }

    public List<NavigationEvent> history() {
        synchronized (history) {
            return new ArrayList<>(history);
        }
    }

    private void addEvent(NavigationEvent event) {
        synchronized (history) {
            history.addFirst(event);
            while (history.size() > MAX_HISTORY) history.removeLast();
        }
    }

    public record NavigationEvent(Instant timestamp, String type, String detail) {}
}
