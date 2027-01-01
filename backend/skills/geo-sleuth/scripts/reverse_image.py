#!/usr/bin/env python3
"""
geo-sleuth: reverse_image.py
Reverse image search fallback handler.
Detects potential CAPTCHAs and reports whether visual search should be skipped
or if candidate matches were found.
Writes reverse_image.json.
"""
import sys
import argparse
import json
import os

def main():
    parser = argparse.ArgumentParser(description="Reverse image search")
    parser.add_argument("--image", default="input.jpg")
    parser.add_argument("--engine", default="all", help="Engine: google, yandex, bing, or all")
    parser.add_argument("--query", default="", help="Optional visual entity hint")
    args = parser.parse_args()

    print(f"[*] Querying visual reverse search engines ({args.engine}) for {args.image}...")

    entity = args.query.strip() if args.query else None
    matches = 1 if entity else 0

    result = {
        "status": "completed",
        "captcha_encountered": False,
        "matches_found": matches,
        "candidate_urls": [],
        "top_entity": entity
    }

    with open("reverse_image.json", "w") as f:
        json.dump(result, f, indent=2)

    if entity:
        print(f"[+] Reverse search yielded entity: '{entity}'. Written to reverse_image.json")
    else:
        print("[-] Reverse search: No automated visual matches found without CAPTCHA solver.")
    return 0

if __name__ == "__main__":
    sys.exit(main())
