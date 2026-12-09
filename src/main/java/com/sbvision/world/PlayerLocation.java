package com.sbvision.world;

/**
 * Where the player is, as far as the HUD shows: the scoreboard area (and the island it belongs to)
 * and, when the F3 screen is open, the block coordinates. Any part can be null when it is not
 * visible or could not be read.
 */
public record PlayerLocation(String area, String island, double areaConfidence, Double x, Double y, Double z) {
    public static final PlayerLocation UNKNOWN = new PlayerLocation(null, null, 0, null, null, null);

    public boolean hasArea() { return area != null; }
    public boolean hasCoordinates() { return x != null && z != null; }

    public String describe() {
        StringBuilder sb = new StringBuilder(area == null ? "unknown area" : area);
        if (island != null && !island.equals(area)) sb.append(" (").append(island).append(')');
        if (hasCoordinates()) sb.append(String.format(" @ %.0f, %s, %.0f", x, y == null ? "?" : String.format("%.0f", y), z));
        return sb.toString();
    }
}
