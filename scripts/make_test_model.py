"""Generates src/test/resources/models/tiny_yolov8_test.onnx.

A TEST FIXTURE ONLY: a graph with the exact I/O contract of an Ultralytics YOLOv8 export
(input "images" [1,3,64,64], output "output0" [1, 4+nc, N]) that returns fixed predictions,
so the Java ONNX loading / preprocessing / decoding / NMS path can be tested end to end.
It detects nothing real.

    python -m pip install onnx numpy && python scripts/make_test_model.py
"""
import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper

# columns = anchors; rows = cx, cy, w, h, score(bobber), score(ruby)
preds = np.array([
    # a0    a1    a2    a3
    [16.0, 17.0, 48.0, 30.0],   # cx
    [16.0, 16.0, 40.0, 30.0],   # cy
    [8.0,  8.0,  10.0, 4.0],    # w
    [8.0,  8.0,  6.0,  4.0],    # h
    [0.90, 0.80, 0.05, 0.10],   # bobber
    [0.10, 0.05, 0.70, 0.05],   # ruby
], dtype=np.float32)[None]  # [1, 6, 4]

nodes = [
    helper.make_node("ReduceMean", ["images"], ["mean"], axes=[1, 2, 3], keepdims=1),
    helper.make_node("Reshape", ["mean", "shape"], ["mean3"]),
    helper.make_node("Mul", ["mean3", "zero"], ["zeroed"]),
    helper.make_node("Add", ["preds", "zeroed"], ["output0"]),
]
graph = helper.make_graph(
    nodes, "tiny_yolov8_test",
    [helper.make_tensor_value_info("images", TensorProto.FLOAT, [1, 3, 64, 64])],
    [helper.make_tensor_value_info("output0", TensorProto.FLOAT, [1, 6, 4])],
    initializer=[
        numpy_helper.from_array(preds, "preds"),
        numpy_helper.from_array(np.array([1, 1, 1], dtype=np.int64), "shape"),
        numpy_helper.from_array(np.array(0.0, dtype=np.float32), "zero"),
    ],
)
model = helper.make_model(graph, opset_imports=[helper.make_opsetid("", 13)], producer_name="sbvision-test")
model.ir_version = 8
for k, v in {"names": "{0: 'bobber', 1: 'ruby'}", "imgsz": "[64, 64]", "task": "detect"}.items():
    e = model.metadata_props.add()
    e.key, e.value = k, v
onnx.checker.check_model(model)
onnx.save(model, "src/test/resources/models/tiny_yolov8_test.onnx")
print("wrote tiny_yolov8_test.onnx")

# --- tiny scene classifier fixture: input [1,3,32,32] -> fixed probabilities [1,4] ---
probs = np.array([[0.1, 0.7, 0.15, 0.05]], dtype=np.float32)  # farming, fishing, idle, mining
cnodes = [
    helper.make_node("ReduceMean", ["images"], ["mean"], axes=[1, 2, 3], keepdims=0),
    helper.make_node("Reshape", ["mean", "shape2"], ["mean2"]),
    helper.make_node("Mul", ["mean2", "zero"], ["zeroed"]),
    helper.make_node("Add", ["probs", "zeroed"], ["output0"]),
]
cgraph = helper.make_graph(
    cnodes, "tiny_cls_test",
    [helper.make_tensor_value_info("images", TensorProto.FLOAT, [1, 3, 32, 32])],
    [helper.make_tensor_value_info("output0", TensorProto.FLOAT, [1, 4])],
    initializer=[numpy_helper.from_array(probs, "probs"),
                 numpy_helper.from_array(np.array([1, 1], dtype=np.int64), "shape2"),
                 numpy_helper.from_array(np.array(0.0, dtype=np.float32), "zero")],
)
cmodel = helper.make_model(cgraph, opset_imports=[helper.make_opsetid("", 13)], producer_name="sbvision-test")
cmodel.ir_version = 8
for k, v in {"names": "{0: 'farming', 1: 'fishing', 2: 'idle', 3: 'mining'}", "imgsz": "[32, 32]", "task": "classify"}.items():
    e = cmodel.metadata_props.add()
    e.key, e.value = k, v
onnx.checker.check_model(cmodel)
onnx.save(cmodel, "src/test/resources/models/tiny_cls_test.onnx")
print("wrote tiny_cls_test.onnx")
