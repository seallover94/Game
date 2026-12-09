package com.sbvision;

import com.sbvision.activities.farming.FarmingRecognizer;
import com.sbvision.activities.fishing.FishingRecognizer;
import com.sbvision.activities.mining.MiningRecognizer;
import com.sbvision.config.AppConfig;
import com.sbvision.models.ObjectDetector;
import com.sbvision.recognition.ActivityRecognizer;
import com.sbvision.recognition.RecognitionEngine;
import com.sbvision.vision.ColorProfiles;
import com.sbvision.vision.OpenCvLoader;
import com.sbvision.vision.TemplateMatcher;

import java.util.List;
import java.util.function.Supplier;

public final class TestSupport {
    static { OpenCvLoader.ensureLoaded(); }

    private TestSupport() {}

    public static void init() { OpenCvLoader.ensureLoaded(); }

    public static AppConfig config() {
        AppConfig c = new AppConfig();
        c.processing.previewEnabled = false;
        c.processing.workerThreads = 3;
        c.validate();
        return c;
    }

    public static List<ActivityRecognizer> recognizers() {
        ColorProfiles p = new ColorProfiles();
        return List.of(new MiningRecognizer(p), new FishingRecognizer(p), new FarmingRecognizer(p));
    }

    public static RecognitionEngine engine(AppConfig cfg) { return engine(cfg, () -> ObjectDetector.NONE); }

    public static RecognitionEngine engine(AppConfig cfg, Supplier<ObjectDetector> det) {
        return new RecognitionEngine(cfg, det, new TemplateMatcher(0.8), recognizers());
    }
}
