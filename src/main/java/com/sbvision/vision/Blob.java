package com.sbvision.vision;

/** Connected region found in a colour mask. */
public record Blob(BoundingBox box, double area, double centroidX, double centroidY) {
    public double fillRatio() { return box.area() <= 0 ? 0 : area / box.area(); }
    public double aspect() { return box.height() <= 0 ? 0 : box.width() / box.height(); }
}
