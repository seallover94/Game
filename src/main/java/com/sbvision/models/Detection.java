package com.sbvision.models;

import com.sbvision.vision.BoundingBox;

/** A single detector output, box in the coordinates of the image passed to the detector. */
public record Detection(int classId, String label, float confidence, BoundingBox box) {}
