#!/usr/bin/env python3
"""
geo-sleuth: exif.py
Extracts detailed EXIF metadata, lens specifications, and GPS tags.
Writes exif_data.json.
"""
import sys
import argparse
import json
import os
from PIL import Image
from PIL.ExifTags import TAGS

def main():
    parser = argparse.ArgumentParser(description="Detailed EXIF metadata extractor")
    parser.add_argument("--image", default="input.jpg")
    args = parser.parse_args()

    exif_out = {}
    if os.path.exists(args.image):
        try:
            with Image.open(args.image) as img:
                info = img._getexif()
                if info:
                    for k, v in info.items():
                        tag = TAGS.get(k, k)
                        try:
                            json.dumps(v)
                            exif_out[str(tag)] = v
                        except Exception:
                            exif_out[str(tag)] = str(v)
        except Exception as e:
            exif_out["error"] = str(e)

    with open("exif_data.json", "w") as f:
        json.dump(exif_out, f, indent=2)

    print(f"[+] EXIF extracted ({len(exif_out)} fields). Written to exif_data.json")
    return 0

if __name__ == "__main__":
    sys.exit(main())
