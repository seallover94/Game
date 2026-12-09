package com.sbvision.models.eval;

import com.sbvision.models.Detection;
import com.sbvision.vision.BoundingBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Object detection metrics at a fixed IoU threshold (default 0.5): per-class TP/FP/FN, precision,
 * recall, F1 and AP50 (all-point interpolated, VOC2010+ style). Records every false positive and
 * false negative so they can be reviewed and fed back into the dataset.
 */
public final class DetectionEvaluator {
    public record GroundTruth(String label, BoundingBox box) {}
    public record Sample(long imageId, List<GroundTruth> truths, List<Detection> predictions) {}
    public record ErrorCase(long imageId, String kind, String label, double confidence, BoundingBox box) {}
    public record ClassMetrics(String label, int tp, int fp, int fn, double precision, double recall, double f1, double ap50) {}
    public record Report(Map<String, ClassMetrics> perClass, int tp, int fp, int fn, double precision, double recall,
                         double f1, double map50, List<ErrorCase> errors) {}

    private final double iouThreshold;

    public DetectionEvaluator(double iouThreshold) { this.iouThreshold = iouThreshold; }

    public Report evaluate(List<Sample> samples) {
        TreeSet<String> labels = new TreeSet<>();
        samples.forEach(s -> {
            s.truths().forEach(t -> labels.add(t.label()));
            s.predictions().forEach(p -> labels.add(p.label()));
        });
        Map<String, ClassMetrics> perClass = new TreeMap<>();
        List<ErrorCase> errors = new ArrayList<>();
        int tpAll = 0, fpAll = 0, fnAll = 0;
        double apSum = 0;
        int apCount = 0;
        for (String label : labels) {
            // (confidence, isTP) across the whole set for the PR curve.
            List<double[]> scored = new ArrayList<>();
            int nGt = 0, tp = 0, fp = 0, fn = 0;
            for (Sample s : samples) {
                List<GroundTruth> gts = s.truths().stream().filter(t -> t.label().equals(label)).toList();
                List<Detection> preds = s.predictions().stream().filter(p -> p.label().equals(label))
                        .sorted(Comparator.comparingDouble(Detection::confidence).reversed()).toList();
                nGt += gts.size();
                boolean[] matched = new boolean[gts.size()];
                for (Detection p : preds) {
                    int best = -1;
                    double bestIou = iouThreshold;
                    for (int g = 0; g < gts.size(); g++) {
                        if (matched[g]) continue;
                        double iou = p.box().iou(gts.get(g).box());
                        if (iou >= bestIou) { bestIou = iou; best = g; }
                    }
                    if (best >= 0) {
                        matched[best] = true;
                        tp++;
                        scored.add(new double[]{p.confidence(), 1});
                    } else {
                        fp++;
                        scored.add(new double[]{p.confidence(), 0});
                        errors.add(new ErrorCase(s.imageId(), "FP", label, p.confidence(), p.box()));
                    }
                }
                for (int g = 0; g < gts.size(); g++) {
                    if (!matched[g]) {
                        fn++;
                        errors.add(new ErrorCase(s.imageId(), "FN", label, 0, gts.get(g).box()));
                    }
                }
            }
            double precision = tp + fp == 0 ? 0 : (double) tp / (tp + fp);
            double recall = nGt == 0 ? 0 : (double) tp / nGt;
            double f1 = precision + recall == 0 ? 0 : 2 * precision * recall / (precision + recall);
            double ap = nGt == 0 ? 0 : averagePrecision(scored, nGt);
            if (nGt > 0) { apSum += ap; apCount++; }
            perClass.put(label, new ClassMetrics(label, tp, fp, fn, precision, recall, f1, ap));
            tpAll += tp; fpAll += fp; fnAll += fn;
        }
        double p = tpAll + fpAll == 0 ? 0 : (double) tpAll / (tpAll + fpAll);
        double r = tpAll + fnAll == 0 ? 0 : (double) tpAll / (tpAll + fnAll);
        double f1 = p + r == 0 ? 0 : 2 * p * r / (p + r);
        return new Report(perClass, tpAll, fpAll, fnAll, p, r, f1, apCount == 0 ? 0 : apSum / apCount, errors);
    }

    /** All-point interpolated AP from (confidence, isTP) pairs. */
    static double averagePrecision(List<double[]> scored, int nGt) {
        scored.sort((a, b) -> Double.compare(b[0], a[0]));
        int n = scored.size();
        double[] prec = new double[n], rec = new double[n];
        int tp = 0, fp = 0;
        for (int i = 0; i < n; i++) {
            if (scored.get(i)[1] > 0) tp++; else fp++;
            prec[i] = (double) tp / (tp + fp);
            rec[i] = (double) tp / nGt;
        }
        for (int i = n - 2; i >= 0; i--) prec[i] = Math.max(prec[i], prec[i + 1]);
        double ap = 0, prevRecall = 0;
        for (int i = 0; i < n; i++) {
            ap += (rec[i] - prevRecall) * prec[i];
            prevRecall = rec[i];
        }
        return ap;
    }
}
