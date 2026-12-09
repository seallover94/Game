"""Train a SkyBlock detector from a dataset exported by SkyBlock Vision AI and export it to ONNX.

    pip install ultralytics
    java -jar skyblock-vision-1.0.0-all.jar --resplit --export-yolo export/
    python scripts/train_yolo.py export/data.yaml --epochs 100
    # -> copies best.onnx to models/skyblock-<timestamp>.onnx

Accuracy depends entirely on how many real, correctly labelled screenshots you provide
(aim for hundreds per class, across biomes, times of day, resource packs and GUI scales).
"""
import argparse
import shutil
import time
from pathlib import Path

from ultralytics import YOLO

p = argparse.ArgumentParser()
p.add_argument("data")
p.add_argument("--model", default="yolov8n.pt")
p.add_argument("--epochs", type=int, default=100)
p.add_argument("--imgsz", type=int, default=640)
a = p.parse_args()

model = YOLO(a.model)
model.train(data=a.data, epochs=a.epochs, imgsz=a.imgsz)
metrics = model.val()
print("val mAP50:", metrics.box.map50)
onnx_path = Path(model.export(format="onnx", imgsz=a.imgsz, opset=13))
dst = Path("models") / f"skyblock-{time.strftime('%Y%m%d-%H%M%S')}.onnx"
dst.parent.mkdir(exist_ok=True)
shutil.copy(onnx_path, dst)
print("installed", dst, "- restart the app or press 'Rescan & reload models'")
