package com.sbvision.world;

import com.sbvision.vision.text.PixelTextReader;

import java.util.List;

/** What one frame's HUD text said about the location, before temporal smoothing. */
public record LocationReading(List<PixelTextReader.Line> scoreboardLines, List<PixelTextReader.Line> debugLines,
                              WorldCatalog.Match area, String areaLine, double[] coordinates) {
    public static final LocationReading NONE = new LocationReading(List.of(), List.of(), null, null, null);
}
