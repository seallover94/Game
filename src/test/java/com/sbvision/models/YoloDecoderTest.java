package com.sbvision.models;

import com.sbvision.vision.BoundingBox;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class YoloDecoderTest {
    private static final YoloDecoder.Letterbox IDENTITY = new YoloDecoder.Letterbox(1, 0, 0);

    @Test
    void decodesV8ChannelFirstAndTransposed() {
        float[][] cf = {{50, 10}, {50, 10}, {20, 4}, {10, 4}, {0.8f, 0.1f}, {0.1f, 0.2f}};
        List<Detection> d = YoloDecoder.decodeV8(cf, false, List.of("a", "b"), 0.25f, IDENTITY, 100, 100);
        assertEquals(1, d.size());
        assertEquals("a", d.get(0).label());
        assertEquals(new BoundingBox(40, 45, 20, 10), d.get(0).box());

        float[][] tr = {{50, 50, 20, 10, 0.8f, 0.1f}, {10, 10, 4, 4, 0.1f, 0.2f}};
        assertEquals(d, YoloDecoder.decodeV8(tr, true, List.of("a", "b"), 0.25f, IDENTITY, 100, 100));
    }

    @Test
    void decodesV5WithObjectness() {
        float[][] out = {{50, 50, 20, 10, 0.9f, 0.2f, 0.9f}, {50, 50, 20, 10, 0.2f, 0.9f, 0.1f}};
        List<Detection> d = YoloDecoder.decodeV5(out, List.of("a", "b"), 0.3f, IDENTITY, 100, 100);
        assertEquals(1, d.size());
        assertEquals("b", d.get(0).label());
        assertEquals(0.81f, d.get(0).confidence(), 1e-5);
    }

    @Test
    void nmsIsClassAware() {
        BoundingBox b = new BoundingBox(0, 0, 10, 10), b2 = new BoundingBox(1, 1, 10, 10);
        List<Detection> in = List.of(new Detection(0, "a", 0.9f, b), new Detection(0, "a", 0.8f, b2),
                new Detection(1, "b", 0.7f, b2));
        List<Detection> out = YoloDecoder.nms(in, 0.5, 10);
        assertEquals(2, out.size());
        assertEquals(0.9f, out.get(0).confidence());
        assertEquals("b", out.get(1).label());
    }

    @Test
    void letterboxMapsBackAndClamps() {
        var lb = new YoloDecoder.Letterbox(0.5, 0, 80);
        BoundingBox b = lb.toOriginal(50, 90, 20, 40, 200, 100);
        assertEquals(new BoundingBox(80, 0, 40, 60), b);
    }

    @Test
    void rejectsOutputWithoutClasses() {
        assertThrows(IllegalArgumentException.class,
                () -> YoloDecoder.decodeV8(new float[4][3], false, List.of(), 0.1f, IDENTITY, 10, 10));
    }
}
