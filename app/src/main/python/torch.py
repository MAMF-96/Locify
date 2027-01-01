"""The few torch names match.py and sat_scan.py use, backed by NumPy. Inference runs in ONNX Runtime (geo_host.infer)."""
from contextlib import nullcontext as no_grad  # noqa: F401
from types import SimpleNamespace

import numpy as np

__version__ = "onnxruntime-android"
cuda = SimpleNamespace(is_available=lambda: False)
backends = SimpleNamespace(mps=SimpleNamespace(is_available=lambda: False))


class Tensor(np.ndarray):
    def to(self, *_):
        return self

    cpu = to

    def float(self):
        return self.astype(np.float32)

    def numpy(self):
        return np.asarray(self)

    def norm(self, dim, keepdim=False):
        return np.linalg.norm(self, axis=dim, keepdims=keepdim).view(Tensor)

    def sum(self, *a, dim=None, **k):
        return super().sum(*a, **({"axis": dim} if dim is not None else {}), **k)

    def softmax(self, dim):
        e = np.exp(self - self.max(axis=dim, keepdims=True))
        return e / np.asarray(e).sum(axis=dim, keepdims=True)


def from_numpy(a):
    return np.asarray(a).view(Tensor)


def cat(ts, dim=0):
    return np.concatenate(ts, axis=dim).view(Tensor)
