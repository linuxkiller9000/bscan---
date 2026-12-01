#!/usr/bin/env python3
"""Derive models/uvdoc/uvdoc_grid.onnx from the unmodified Apache-2.0 UVDoc export.

The original graph ends in a GridSample op that warps the *low-resolution* network
input (488x712), which makes the result blurry. This script cuts the graph just
before GridSample and exposes the sampling grid (1xHxWx2, x then y, range -1..1) as the
output instead, so the app can apply the warp to a full-resolution photo.
Weights are not changed. Usage: python3 tools/make_uvdoc_grid.py
"""
import hashlib, os, sys
import onnx
from onnx import helper, TensorProto

root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "models", "uvdoc")
src = os.path.join(root, "uvdoc.onnx")
dst = os.path.join(root, "uvdoc_grid.onnx")
EXPECTED = "54cab30dc2cf347b4f3d6971c833b1c3d84f5ef17280f1f6d15796bff20e63d6"
if hashlib.sha256(open(src, "rb").read()).hexdigest() != EXPECTED:
    sys.exit("uvdoc.onnx checksum mismatch")
m = onnx.load(src)
g = m.graph
gs = next(n for n in g.node if n.op_type == "GridSample")
grid = gs.input[1]
prod = {o: n for n in g.node for o in n.output}
need, stack = set(), [grid]
while stack:
    t = stack.pop()
    n = prod.get(t)
    if n is None or id(n) in need:
        continue
    need.add(id(n))
    stack.extend(n.input)
keep = [n for n in g.node if id(n) in need]
del g.node[:]
g.node.extend(keep)
del g.output[:]
g.output.append(helper.make_tensor_value_info(grid, TensorProto.FLOAT, ["N", "h", "w", 2]))
onnx.checker.check_model(m)
onnx.save(m, dst)
print("wrote", dst, hashlib.sha256(open(dst, "rb").read()).hexdigest(), os.path.getsize(dst))
