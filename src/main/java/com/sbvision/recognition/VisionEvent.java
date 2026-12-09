package com.sbvision.recognition;

import java.time.Instant;

/** A discrete visual event, e.g. BOBBER_DIP or CROP_HARVESTED. */
public record VisionEvent(String type, Activity activity, double confidence, String detail, Instant timestamp) {}
