package com.sbvision.models;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sbvision.config.AppConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Discovers ONNX models in the models directory, loads the active one, and swaps detectors at
 * runtime without stopping recognition (the old detector is closed after the swap).
 */
public final class ModelManager implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(ModelManager.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final AppConfig.Model cfg;
    private volatile ObjectDetector detector = ObjectDetector.NONE;
    private volatile SceneClassifier classifier = SceneClassifier.NONE;
    private volatile ModelStatus status = ModelStatus.notConfigured("No model loaded");
    private volatile Consumer<ModelStatus> listener = s -> {};

    public ModelManager(AppConfig.Model cfg) { this.cfg = cfg; }

    public void setListener(Consumer<ModelStatus> l) { listener = l == null ? s -> {} : l; }

    /** Lists *.onnx files in the models directory with their metadata and checksum. */
    public List<ModelDescriptor> scan() {
        Path dir = Path.of(cfg.modelsDir);
        if (!Files.isDirectory(dir)) return List.of();
        List<ModelDescriptor> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : s.filter(f -> f.toString().toLowerCase(Locale.ROOT).endsWith(".onnx")).sorted().toList()) {
                try {
                    out.add(new ModelDescriptor(p, readMetadata(p).orElse(null), sha256(p), Files.size(p)));
                } catch (IOException e) {
                    LOG.warn("Skipping model {}: {}", p, e.getMessage());
                }
            }
        } catch (IOException e) {
            LOG.warn("Cannot scan models dir {}: {}", dir, e.getMessage());
        }
        return out;
    }

    public Optional<ModelMetadata> readMetadata(Path model) throws IOException {
        Path sidecar = model.resolveSibling(model.getFileName().toString().replaceFirst("\\.onnx$", "") + ".json");
        if (!Files.exists(sidecar)) return Optional.empty();
        return Optional.of(mapper.readValue(sidecar.toFile(), ModelMetadata.class));
    }

    /**
     * Loads the newest (or configured) object detector AND the newest scene classifier.
     * No model at all =&gt; NOT_CONFIGURED (not an error: heuristics still run).
     */
    public ModelStatus loadDefault() {
        List<ModelDescriptor> models = scan();
        if (models.isEmpty()) {
            setStatus(ModelStatus.notConfigured("No .onnx model in '" + cfg.modelsDir
                    + "'. Recognition uses colour/motion heuristics only. See README 'Training a model'."));
            return status;
        }
        List<ModelDescriptor> classifiers = models.stream().filter(this::isClassifier).toList();
        List<ModelDescriptor> detectors = models.stream().filter(m -> !classifiers.contains(m)).toList();
        Comparator<ModelDescriptor> newest = Comparator.comparing(this::lastModified);
        java.util.function.Function<List<ModelDescriptor>, Optional<ModelDescriptor>> pick = list -> list.stream()
                .filter(m -> cfg.activeModel != null && m.fileName().equals(cfg.activeModel)).findFirst()
                .or(() -> list.stream().max(newest));
        pick.apply(classifiers).ifPresent(this::load);
        pick.apply(detectors).ifPresent(this::load);
        setStatus(combinedStatus());
        return status;
    }

    public boolean isClassifier(ModelDescriptor d) { return OnnxSceneClassifier.isClassifier(d.path(), d.metadata()); }

    public ModelStatus load(ModelDescriptor d) {
        setStatus(new ModelStatus(ModelStatus.State.LOADING, "Loading " + d.fileName(), d.fileName()));
        try {
            if (isClassifier(d)) {
                SceneClassifier next = new OnnxSceneClassifier(d.path(), d.metadata(), cfg.intraOpThreads);
                SceneClassifier old = classifier;
                classifier = next;
                old.close();
            } else {
                ObjectDetector next = new OnnxYoloDetector(d.path(), d.metadata(), (float) cfg.confidenceThreshold,
                        cfg.nmsIouThreshold, cfg.intraOpThreads);
                ObjectDetector old = detector;
                detector = next;
                old.close();
            }
            setStatus(combinedStatus());
        } catch (ModelLoadException e) {
            LOG.error("Model load failed: {}", e.getMessage());
            setStatus(new ModelStatus(ModelStatus.State.FAILED, e.getMessage(), d.fileName()));
        }
        return status;
    }

    private ModelStatus combinedStatus() {
        boolean any = detector.isReady() || classifier.isReady();
        String msg = (classifier.isReady() ? classifier.description() : "no scene classifier") + "; "
                + (detector.isReady() ? detector.description() : "no object detector");
        return any ? new ModelStatus(ModelStatus.State.READY, msg, msg) : status.state() == ModelStatus.State.FAILED ? status
                : ModelStatus.notConfigured(msg);
    }

    public void unload() {
        ObjectDetector old = detector;
        detector = ObjectDetector.NONE;
        old.close();
        SceneClassifier oldC = classifier;
        classifier = SceneClassifier.NONE;
        oldC.close();
        setStatus(ModelStatus.notConfigured("Model unloaded"));
    }

    private long lastModified(ModelDescriptor d) {
        try { return Files.getLastModifiedTime(d.path()).toMillis(); } catch (IOException e) { return 0; }
    }

    private void setStatus(ModelStatus s) {
        status = s;
        listener.accept(s);
    }

    public ObjectDetector detector() { return detector; }
    public SceneClassifier classifier() { return classifier; }
    public ModelStatus status() { return status; }

    public static String sha256(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override public void close() { detector.close(); classifier.close(); }
}
