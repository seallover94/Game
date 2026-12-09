package com.sbvision.models;

import java.nio.file.Path;

/** A model file found in the models directory. */
public record ModelDescriptor(Path path, ModelMetadata metadata, String sha256, long sizeBytes) {
    public String fileName() { return path.getFileName().toString(); }
    public String version() { return metadata == null ? "unversioned" : metadata.version; }
}
