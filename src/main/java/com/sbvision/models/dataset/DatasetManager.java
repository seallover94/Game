package com.sbvision.models.dataset;

import com.sbvision.database.DatasetRepository;
import com.sbvision.database.DatasetRepository.AnnotationRow;
import com.sbvision.database.DatasetRepository.ImageRow;
import com.sbvision.models.ModelManager;
import com.sbvision.recognition.Activity;
import com.sbvision.vision.BoundingBox;
import org.opencv.core.Mat;
import org.opencv.imgcodecs.Imgcodecs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Manages the labelled screenshot dataset: collection, activity labels, box annotations,
 * stratified train/val splits, de-duplication and YOLO export for training.
 * Images live under &lt;datasetDir&gt;/images; metadata lives in SQLite.
 */
public final class DatasetManager {
    private static final Logger LOG = LoggerFactory.getLogger(DatasetManager.class);
    public static final String TRAIN = "train", VAL = "val";
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final DatasetRepository repo;
    private final Path root;
    private double valFraction = 0.2;

    public DatasetManager(DatasetRepository repo, Path root) {
        this.repo = repo;
        this.root = root;
    }

    public void setValFraction(double f) {
        if (f < 0 || f >= 1) throw new IllegalArgumentException("valFraction must be in [0,1)");
        valFraction = f;
    }

    public Path imagesDir() { return root.resolve("images"); }

    /** Saves a captured frame (BGR) into the dataset. Returns the new image id. */
    public long addFrame(Mat bgr, Activity label, String source) throws IOException {
        Files.createDirectories(imagesDir());
        Path file = imagesDir().resolve(TS.format(LocalDateTime.now()) + "-" + UUID.randomUUID().toString().substring(0, 8) + ".png");
        if (!Imgcodecs.imwrite(file.toString(), bgr)) throw new IOException("Failed to write " + file);
        String sha = ModelManager.sha256(file);
        Optional<ImageRow> dup = repo.findBySha(sha);
        if (dup.isPresent()) {
            Files.deleteIfExists(file);
            LOG.info("Duplicate frame ignored (matches image {})", dup.get().id());
            return dup.get().id();
        }
        return repo.insertImage(relative(file), sha, bgr.cols(), bgr.rows(), label == null ? null : label.name(),
                splitFor(sha), source, null);
    }

    /** Copies an existing image file into the dataset. */
    public long importImage(Path src, Activity label, String source) throws IOException {
        String sha = ModelManager.sha256(src);
        Optional<ImageRow> dup = repo.findBySha(sha);
        if (dup.isPresent()) return dup.get().id();
        Mat m = Imgcodecs.imread(src.toString());
        try {
            if (m.empty()) throw new IOException("Not a readable image: " + src);
            Files.createDirectories(imagesDir());
            String ext = src.getFileName().toString().replaceAll("^.*\\.", ".");
            Path dst = imagesDir().resolve(sha.substring(0, 16) + ext.toLowerCase(Locale.ROOT));
            Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            return repo.insertImage(relative(dst), sha, m.cols(), m.rows(), label == null ? null : label.name(),
                    splitFor(sha), source, src.getFileName().toString());
        } finally {
            m.release();
        }
    }

    /**
     * Imports a folder whose sub-folders are named after activities (mining/, fishing/, farming/, idle/);
     * images directly under root are imported unlabelled. If a YOLO .txt with the same base name
     * exists next to an image, its boxes are imported using {@code classNames}.
     */
    public int importFolder(Path folder, List<String> classNames) throws IOException {
        int n = 0;
        try (Stream<Path> s = Files.walk(folder, 2)) {
            for (Path p : s.filter(Files::isRegularFile).filter(DatasetManager::isImage).sorted().toList()) {
                Activity label = null;
                if (!p.getParent().equals(folder)) {
                    String dir = p.getParent().getFileName().toString().toUpperCase(Locale.ROOT);
                    try { label = Activity.valueOf(dir); } catch (IllegalArgumentException ignored) { /* unlabelled */ }
                }
                long id = importImage(p, label, "import:" + folder.getFileName());
                Path txt = p.resolveSibling(p.getFileName().toString().replaceFirst("\\.[^.]+$", ".txt"));
                if (Files.exists(txt) && classNames != null && repo.annotations(id).isEmpty()) importYoloLabels(id, txt, classNames);
                n++;
            }
        }
        LOG.info("Imported {} images from {}", n, folder);
        return n;
    }

    /** Reads a YOLO label file ("cls cx cy w h" normalised per line). */
    public int importYoloLabels(long imageId, Path txt, List<String> classNames) throws IOException {
        int n = 0;
        for (String line : Files.readAllLines(txt)) {
            String[] p = line.trim().split("\\s+");
            if (p.length < 5) continue;
            int cls = Integer.parseInt(p[0]);
            double cx = Double.parseDouble(p[1]), cy = Double.parseDouble(p[2]), w = Double.parseDouble(p[3]), h = Double.parseDouble(p[4]);
            String label = cls < classNames.size() ? classNames.get(cls) : "class_" + cls;
            repo.addAnnotation(imageId, label, clampNorm(new BoundingBox(cx - w / 2, cy - h / 2, w, h)));
            n++;
        }
        return n;
    }

    public long annotate(long imageId, String label, BoundingBox normalized) {
        if (label == null || label.isBlank()) throw new IllegalArgumentException("label required");
        return repo.addAnnotation(imageId, label.trim(), clampNorm(normalized));
    }

    /** Annotates using pixel coordinates of the stored image. */
    public long annotatePixels(long imageId, String label, BoundingBox px) {
        ImageRow img = repo.findById(imageId).orElseThrow(() -> new IllegalArgumentException("No image " + imageId));
        return annotate(imageId, label, new BoundingBox(px.x() / img.width(), px.y() / img.height(),
                px.width() / img.width(), px.height() / img.height()));
    }

    public void setActivityLabel(long imageId, Activity a) { repo.updateActivityLabel(imageId, a == null ? null : a.name()); }

    /** Deterministic split from content hash, so an image always lands in the same split. */
    String splitFor(String sha) {
        int bucket = Integer.parseInt(sha.substring(0, 4), 16) % 1000;
        return bucket < valFraction * 1000 ? VAL : TRAIN;
    }

    /**
     * Re-splits all images, stratified by activity label, so each class gets ~valFraction of
     * its images in validation (important with small, unbalanced datasets).
     */
    public Map<String, Integer> resplitStratified(long seed) {
        Map<String, List<ImageRow>> byLabel = new HashMap<>();
        for (ImageRow r : repo.images(null)) byLabel.computeIfAbsent(String.valueOf(r.activityLabel()), k -> new ArrayList<>()).add(r);
        Random rnd = new Random(seed);
        Map<String, Integer> valCounts = new HashMap<>();
        for (var e : byLabel.entrySet()) {
            List<ImageRow> list = e.getValue();
            Collections.shuffle(list, rnd);
            int nVal = list.size() < 2 ? 0 : Math.max(1, (int) Math.round(list.size() * valFraction));
            for (int i = 0; i < list.size(); i++) repo.updateSplit(list.get(i).id(), i < nVal ? VAL : TRAIN);
            valCounts.put(e.getKey(), nVal);
        }
        return valCounts;
    }

    /**
     * Exports annotated data in Ultralytics YOLO layout:
     * out/images/{train,val}, out/labels/{train,val}, out/data.yaml. Returns the class list.
     */
    public List<String> exportYolo(Path out) throws IOException {
        List<String> classes = repo.distinctAnnotationLabels();
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < classes.size(); i++) idx.put(classes.get(i), i);
        for (String split : List.of(TRAIN, VAL)) {
            Path imgDir = out.resolve("images").resolve(split), lblDir = out.resolve("labels").resolve(split);
            Files.createDirectories(imgDir);
            Files.createDirectories(lblDir);
            for (ImageRow r : repo.images(split)) {
                Path src = resolve(r);
                if (!Files.exists(src)) { LOG.warn("Missing image file {}", src); continue; }
                Files.copy(src, imgDir.resolve(src.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                StringBuilder sb = new StringBuilder();
                for (AnnotationRow a : repo.annotations(r.id())) {
                    BoundingBox b = a.normBox();
                    sb.append(String.format(Locale.ROOT, "%d %.6f %.6f %.6f %.6f%n", idx.get(a.label()),
                            b.centerX(), b.centerY(), b.width(), b.height()));
                }
                Files.writeString(lblDir.resolve(src.getFileName().toString().replaceFirst("\\.[^.]+$", ".txt")), sb.toString());
            }
        }
        StringBuilder yaml = new StringBuilder();
        yaml.append("# Generated by SkyBlock Vision AI\n");
        yaml.append("path: ").append(out.toAbsolutePath()).append('\n');
        yaml.append("train: images/train\nval: images/val\nnames:\n");
        for (int i = 0; i < classes.size(); i++) yaml.append("  ").append(i).append(": ").append(classes.get(i)).append('\n');
        Files.writeString(out.resolve("data.yaml"), yaml.toString());
        LOG.info("Exported YOLO dataset with {} classes to {}", classes.size(), out);
        return classes;
    }

    public Path resolve(ImageRow r) {
        Path p = Path.of(r.path());
        return p.isAbsolute() ? p : root.resolve(p);
    }

    private String relative(Path file) {
        return root.toAbsolutePath().relativize(file.toAbsolutePath()).toString().replace('\\', '/');
    }

    private static BoundingBox clampNorm(BoundingBox b) {
        double x = Math.max(0, Math.min(1, b.x())), y = Math.max(0, Math.min(1, b.y()));
        double w = Math.max(0, Math.min(1 - x, b.width())), h = Math.max(0, Math.min(1 - y, b.height()));
        return new BoundingBox(x, y, w, h);
    }

    static boolean isImage(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".bmp");
    }

    public DatasetRepository repository() { return repo; }
}
