"""DINOv2 and CLIP under their transformers names, run from quantized ONNX weights."""
import html
import json
import re
from functools import lru_cache
from types import SimpleNamespace

import numpy as np

import geo_host
from torch import from_numpy


class _Model:
    @classmethod
    def from_pretrained(cls, _):
        m = cls()
        for f in cls.files:
            geo_host.model_file(f)   # fail while loading, where the scripts report it
        return m

    def to(self, _):
        return self

    def eval(self):
        return self


class AutoModel(_Model):
    files = ("dino",)

    def __call__(self, pixel_values):
        return SimpleNamespace(last_hidden_state=from_numpy(geo_host.infer("dino", np.asarray(pixel_values, np.float32))))


class CLIPModel(_Model):
    files = ("clip-vision", "clip-text")

    def get_image_features(self, pixel_values):
        return from_numpy(geo_host.infer("clip-vision", np.asarray(pixel_values, np.float32)))

    def get_text_features(self, input_ids):
        return from_numpy(geo_host.infer("clip-text", np.asarray(input_ids, np.int64)))


class _Batch(dict):
    def to(self, _):
        return self


class CLIPTokenizer:
    """CLIP's byte-level BPE."""
    MAX = 77

    @classmethod
    def from_pretrained(cls, _):
        return cls()

    def __init__(self):
        with open(geo_host.model_file("clip-vocab"), encoding="utf-8") as f:
            self.vocab = json.load(f)
        with open(geo_host.model_file("clip-merges"), encoding="utf-8") as f:
            merges = f.read().split("\n")[1:]
        self.ranks = {tuple(m.split()): i for i, m in enumerate(merges) if m}
        keep = [*range(33, 127), *range(161, 173), *range(174, 256)]
        rest = [b for b in range(256) if b not in keep]
        self.byte = {b: chr(b) for b in keep} | {b: chr(256 + i) for i, b in enumerate(rest)}
        self._bpe = lru_cache(None)(self._bpe)

    def _bpe(self, word):
        parts = [*word[:-1], word[-1] + "</w>"]
        while len(parts) > 1:
            pair = min(zip(parts, parts[1:]), key=lambda p: self.ranks.get(p, 1 << 30))
            if pair not in self.ranks:
                break
            out, i = [], 0
            while i < len(parts):
                if tuple(parts[i:i + 2]) == pair:
                    out.append(parts[i] + parts[i + 1])
                    i += 2
                else:
                    out.append(parts[i])
                    i += 1
            parts = out
        return [self.vocab[p] for p in parts]

    def encode(self, text):
        text = re.sub(r"\s+", " ", html.unescape(text)).strip().lower()
        ids = []
        for w in re.findall(r"'s|'t|'re|'ve|'m|'ll|'d|[^\W\d_]+|\d|(?:[^\s\w]|_)+", text):
            ids += self._bpe("".join(self.byte[b] for b in w.encode("utf-8")))
        return [self.vocab["<|startoftext|>"], *ids[:self.MAX - 2], self.vocab["<|endoftext|>"]]

    def __call__(self, texts, return_tensors=None, padding=True):
        rows = [self.encode(t) for t in texts]
        n = max(map(len, rows))
        end = self.vocab["<|endoftext|>"]
        return _Batch(input_ids=from_numpy(np.array([r + [end] * (n - len(r)) for r in rows], np.int64)))
