# models/

Put trained ONNX object-detection models here. **No model ships with this project** — none
has been trained on real SkyBlock screenshots yet, and inventing one would be dishonest. Without a
model the app runs on colour/motion/HUD heuristics only (the dashboard says so).

Each model is `name.onnx`, optionally with a sidecar `name.json`:

```json
{ "name": "skyblock-detector", "version": "3", "format": "yolov8",
  "inputWidth": 640, "inputHeight": 640,
  "labels": ["bobber", "bite_alert", "ruby", "mithril", "wheat"] }
```

Ultralytics exports embed `names`/`imgsz`, so the sidecar is optional for them.
See the main README, section "Training a model".
