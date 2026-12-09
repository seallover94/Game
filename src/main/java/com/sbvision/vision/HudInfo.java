package com.sbvision.vision;

import java.util.List;

/**
 * Measurements of the Minecraft HUD. Text measurements are "text-like pixel" densities
 * (bright glyph pixels with an adjacent dark drop shadow), not OCR.
 */
public record HudInfo(
        double scoreboardText,
        double actionBarText,
        double chatText,
        double titleText,
        boolean hotbarVisible,
        List<String> events) {

    public static final HudInfo EMPTY = new HudInfo(0, 0, 0, 0, false, List.of());

    public boolean scoreboardVisible() { return scoreboardText > 0.004; }

    public boolean hasEvent(String e) { return events.contains(e); }
}
