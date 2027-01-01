"""RapidOCR's call shape on top of the on-device text recognizers."""
import io

import geo_host
from PIL import Image


class RapidOCR:
    def __call__(self, bgr):
        im = Image.fromarray(bgr[:, :, ::-1])
        full = im.width
        im.thumbnail((geo_host.OCR_SIDE, geo_host.OCR_SIDE), reducing_gap=2)
        s = full / im.width
        buf = io.BytesIO()
        im.save(buf, "PNG", compress_level=1)
        rows = []
        for r in geo_host.ocr(buf.getvalue()):
            x0, y0, x1, y1 = (v * s for v in r["box"])
            rows.append([[[x0, y0], [x1, y0], [x1, y1], [x0, y1]], r["text"], r["conf"]])
        return rows, None
