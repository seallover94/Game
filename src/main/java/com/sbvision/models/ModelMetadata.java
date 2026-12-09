package com.sbvision.models;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Sidecar metadata for an ONNX model (models/&lt;file&gt;.json). If absent, the class names and input
 * size are read from Ultralytics' embedded ONNX metadata ("names", "imgsz") when present.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ModelMetadata {
    public String name;
    public String version = "unversioned";
    /** "yolov8" (output [1,4+nc,N]) or "yolov5" (output [1,N,5+nc] with objectness). */
    public String format = "yolov8";
    public int inputWidth = 640;
    public int inputHeight = 640;
    public List<String> labels = new ArrayList<>();
    public String description;
    public String trainedOn;
}
