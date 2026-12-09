package com.sbvision.vision;

import java.util.List;

/**
 * Frame-to-frame change measurements.
 * @param globalChange fraction of pixels that changed noticeably across the whole frame
 * @param centerChange fraction changed in the crosshair region (where the player interacts)
 * @param cameraMotion true when change is so widespread it is most likely camera movement
 * @param changedRegions boxes of the largest changed regions (analysis coordinates)
 */
public record MotionInfo(double globalChange, double centerChange, boolean cameraMotion, List<BoundingBox> changedRegions) {
    public static final MotionInfo NONE = new MotionInfo(0, 0, false, List.of());
}
