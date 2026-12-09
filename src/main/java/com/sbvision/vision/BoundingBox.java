package com.sbvision.vision;

/** Axis-aligned box in pixel coordinates of the image it was measured on. */
public record BoundingBox(double x, double y, double width, double height) {
    public BoundingBox {
        if (width < 0 || height < 0) throw new IllegalArgumentException("negative box size");
    }

    public double area() { return width * height; }
    public double centerX() { return x + width / 2; }
    public double centerY() { return y + height / 2; }

    public double iou(BoundingBox o) {
        double ix = Math.max(0, Math.min(x + width, o.x + o.width) - Math.max(x, o.x));
        double iy = Math.max(0, Math.min(y + height, o.y + o.height) - Math.max(y, o.y));
        double inter = ix * iy;
        double union = area() + o.area() - inter;
        return union <= 0 ? 0 : inter / union;
    }

    public BoundingBox scale(double sx, double sy) {
        return new BoundingBox(x * sx, y * sy, width * sx, height * sy);
    }

    public static BoundingBox of(org.opencv.core.Rect r) {
        return new BoundingBox(r.x, r.y, r.width, r.height);
    }
}
