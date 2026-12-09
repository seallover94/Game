package com.sbvision.vision;

import com.sbvision.config.AppConfig;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Named HSV colour ranges used by the heuristic recognisers. Defaults were chosen from the
 * vanilla Minecraft texture palette used by SkyBlock; each can be overridden from config.json
 * ("colorOverrides") without recompiling, which matters because resource packs and shaders shift colours.
 */
public final class ColorProfiles {
    private final Map<String, ColorRange> ranges = new LinkedHashMap<>();

    public ColorProfiles() {
        // --- generic environment ---
        put("water", 98, 120, 60, 122, 230, 235);
        put("stone", 0, 0, 70, 180, 40, 175);
        put("dirt", 8, 70, 50, 20, 190, 150);
        put("foliage", 35, 80, 60, 85, 255, 230);
        // --- fishing ---
        put("lava", 8, 200, 180, 22, 255, 255);
        put("bobber_red", 172, 150, 120, 8, 255, 255);
        put("bobber_white", 0, 0, 215, 180, 35, 255);
        put("alert_red", 172, 120, 200, 6, 210, 255);
        // --- mining: gemstones (stained glass is strongly saturated) ---
        put("gem_ruby", 172, 170, 110, 5, 255, 255);
        put("gem_amber", 10, 170, 140, 19, 255, 255);
        put("gem_topaz", 22, 170, 150, 32, 255, 255);
        put("gem_jade", 45, 170, 110, 70, 255, 255);
        put("gem_sapphire", 100, 200, 120, 122, 255, 255);
        put("gem_amethyst", 128, 140, 100, 150, 255, 255);
        put("gem_jasper", 151, 140, 110, 168, 255, 255);
        // --- mining: Dwarven Mines ores ---
        put("mithril_cyan", 80, 60, 90, 98, 200, 230);
        put("titanium_white", 0, 0, 190, 180, 25, 240);
        put("coal_ore_dark", 0, 0, 10, 180, 50, 55);
        // --- farming: crops ---
        put("crop_wheat", 18, 110, 150, 30, 230, 255);
        put("crop_green", 36, 110, 70, 75, 255, 220);
        put("crop_pumpkin", 9, 190, 160, 17, 255, 255);
        put("crop_melon", 30, 120, 90, 45, 255, 200);
        put("crop_netherwart", 170, 120, 60, 4, 230, 170);
        put("crop_cocoa", 8, 175, 120, 16, 255, 190);
        put("crop_sugarcane", 32, 60, 150, 48, 160, 240);
        put("farmland", 5, 80, 30, 18, 200, 120);
    }

    public ColorProfiles(AppConfig config) {
        this();
        if (config != null && config.colorOverrides != null) {
            config.colorOverrides.forEach((name, c) ->
                    put(name, c.hLow, c.sLow, c.vLow, c.hHigh, c.sHigh, c.vHigh));
        }
    }

    private void put(String name, int hl, int sl, int vl, int hh, int sh, int vh) {
        ranges.put(name, new ColorRange(name, hl, sl, vl, hh, sh, vh));
    }

    public ColorRange get(String name) {
        ColorRange r = ranges.get(name);
        if (r == null) throw new IllegalArgumentException("Unknown colour range: " + name);
        return r;
    }

    public Map<String, ColorRange> all() { return Map.copyOf(ranges); }
}
