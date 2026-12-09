package com.sbvision.recognition;

import com.sbvision.vision.BoundingBox;

/** An object recognised in a frame; box is in analysis-image coordinates. */
public record RecognizedObject(String label, Activity activity, double confidence, BoundingBox box, ObjectSource source) {}
