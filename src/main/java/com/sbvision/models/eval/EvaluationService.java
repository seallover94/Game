package com.sbvision.models.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sbvision.capture.Frame;
import com.sbvision.config.AppConfig;
import com.sbvision.database.DatasetRepository.AnnotationRow;
import com.sbvision.database.DatasetRepository.ImageRow;
import com.sbvision.database.ModelRepository;
import com.sbvision.models.Detection;
import com.sbvision.models.ObjectDetector;
import com.sbvision.models.dataset.DatasetManager;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionEngine;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.vision.BoundingBox;
import org.opencv.core.Mat;
import org.opencv.imgcodecs.Imgcodecs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Runs evaluations over the dataset's validation split and stores results + error cases. */
public final class EvaluationService {
    private static final Logger LOG = LoggerFactory.getLogger(EvaluationService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final DatasetManager dataset;
    private final ModelRepository models;
    private final AppConfig config;

    public EvaluationService(DatasetManager dataset, ModelRepository models, AppConfig config) {
        this.dataset = dataset;
        this.models = models;
        this.config = config;
    }

    /** Evaluates the detector against box annotations on the given split. */
    public DetectionEvaluator.Report evaluateDetector(ObjectDetector detector, String split, Long modelVersionId) {
        if (!detector.isReady()) throw new IllegalStateException("No model loaded - nothing to evaluate");
        List<DetectionEvaluator.Sample> samples = new ArrayList<>();
        for (ImageRow img : dataset.repository().images(split)) {
            List<AnnotationRow> anns = dataset.repository().annotations(img.id());
            Mat m = Imgcodecs.imread(dataset.resolve(img).toString());
            if (m.empty()) { LOG.warn("Skipping unreadable {}", img.path()); continue; }
            try {
                List<Detection> preds = detector.detect(m);
                List<DetectionEvaluator.GroundTruth> gts = anns.stream().map(a -> new DetectionEvaluator.GroundTruth(a.label(),
                        new BoundingBox(a.normBox().x() * m.cols(), a.normBox().y() * m.rows(),
                                a.normBox().width() * m.cols(), a.normBox().height() * m.rows()))).toList();
                samples.add(new DetectionEvaluator.Sample(img.id(), gts, preds));
            } finally {
                m.release();
            }
        }
        DetectionEvaluator.Report r = new DetectionEvaluator(0.5).evaluate(samples);
        List<ModelRepository.ErrorCaseRow> cases = r.errors().stream().map(e -> new ModelRepository.ErrorCaseRow(0, e.imageId(),
                e.kind(), e.label(), e.kind().equals("FP") ? e.label() : null, e.confidence(), boxJson(e.box()))).toList();
        models.saveEvaluation(new ModelRepository.EvaluationRow(0, modelVersionId, "detection", split, r.precision(), r.recall(),
                r.f1(), r.map50(), 0, r.tp(), r.fp(), r.fn(), json(r.perClass()), Instant.now()), cases);
        LOG.info("Detection eval on {} images: P={} R={} mAP50={}", samples.size(), r.precision(), r.recall(), r.map50());
        return r;
    }

    /** Evaluates activity recognition against image activity labels on the given split. */
    public ActivityEvaluator.Report evaluateActivities(RecognitionEngine engine, String split, Long modelVersionId) {
        ActivityEvaluator ev = new ActivityEvaluator(config.classifier);
        long seq = 0;
        for (ImageRow img : dataset.repository().images(split)) {
            if (img.activityLabel() == null) continue;
            Activity expected = Activity.valueOf(img.activityLabel());
            Mat m = Imgcodecs.imread(dataset.resolve(img).toString());
            if (m.empty()) { m.release(); continue; }
            engine.reset(); // images are independent
            try (Frame f = new Frame(seq++, Instant.now(), m, img.path())) {
                RecognitionResult r = engine.process(f);
                if (r != null) ev.add(img.id(), expected, r);
            }
        }
        ActivityEvaluator.Report r = ev.report();
        List<ModelRepository.ErrorCaseRow> cases = r.errors().stream().map(e -> new ModelRepository.ErrorCaseRow(0, e.imageId(),
                "MISCLASSIFIED", e.expected().name(), e.predicted().name(), e.confidence(), null)).toList();
        int fp = 0, fn = 0;
        for (var e : r.errors()) { fn++; if (e.predicted().isRecognisedActivity()) fp++; }
        models.saveEvaluation(new ModelRepository.EvaluationRow(0, modelVersionId, "activity", split, 0, 0, 0, 0,
                r.accuracy(), r.total() - r.errors().size(), fp, fn, json(r.perClass()), Instant.now()), cases);
        return r;
    }

    private static String boxJson(BoundingBox b) {
        return b == null ? null : json(Map.of("x", b.x(), "y", b.y(), "w", b.width(), "h", b.height()));
    }

    private static String json(Object o) {
        try { return JSON.writeValueAsString(o); } catch (Exception e) { return "{}"; }
    }
}
