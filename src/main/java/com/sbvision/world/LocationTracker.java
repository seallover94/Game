package com.sbvision.world;

import java.time.Duration;
import java.time.Instant;

/**
 * Smooths per-frame {@link LocationReading}s: the area only changes after the same new area was
 * read {@code confirm} times in a row (one misread frame does not teleport you), and coordinates
 * expire when the F3 screen has not been readable for a few seconds.
 */
public final class LocationTracker {
    private static final Duration AREA_TTL = Duration.ofSeconds(30);
    private static final Duration COORD_TTL = Duration.ofSeconds(3);

    private final WorldCatalog catalog;
    private final int confirm;
    private String area;
    private double areaConf;
    private Instant areaSeen = Instant.EPOCH;
    private String candidate;
    private int candidateCount;
    private double[] coords;
    private Instant coordsSeen = Instant.EPOCH;
    private PlayerLocation current = PlayerLocation.UNKNOWN;

    public LocationTracker(WorldCatalog catalog, int confirm) {
        this.catalog = catalog;
        this.confirm = Math.max(1, confirm);
    }

    public synchronized PlayerLocation update(LocationReading r, Instant now) {
        if (r.area() != null) {
            String name = r.area().area().name;
            if (name.equals(area)) {
                areaSeen = now;
                areaConf = 0.7 * areaConf + 0.3 * r.area().similarity();
                candidate = null;
                candidateCount = 0;
            } else if (name.equals(candidate)) {
                if (++candidateCount >= confirm) {
                    area = name;
                    areaConf = r.area().similarity();
                    areaSeen = now;
                    candidate = null;
                    candidateCount = 0;
                }
            } else {
                candidate = name;
                candidateCount = 1;
                if (confirm == 1) { area = name; areaConf = r.area().similarity(); areaSeen = now; }
            }
        }
        if (r.coordinates() != null) {
            coords = r.coordinates();
            coordsSeen = now;
        }
        String a = area != null && Duration.between(areaSeen, now).compareTo(AREA_TTL) <= 0 ? area : null;
        double[] c = coords != null && Duration.between(coordsSeen, now).compareTo(COORD_TTL) <= 0 ? coords : null;
        current = new PlayerLocation(a, a == null ? null : catalog.islandOf(a), a == null ? 0 : areaConf,
                c == null ? null : c[0], c == null || Double.isNaN(c[1]) ? null : c[1], c == null ? null : c[2]);
        return current;
    }

    public synchronized PlayerLocation current() { return current; }

    public synchronized void reset() {
        area = null; candidate = null; candidateCount = 0; coords = null; current = PlayerLocation.UNKNOWN;
    }
}
