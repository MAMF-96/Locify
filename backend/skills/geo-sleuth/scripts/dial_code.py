#!/usr/bin/env python3
"""
geo-sleuth: dial_code.py
Parses telephone dial codes, country calling codes, and city prefixes worldwide.
Writes dial_code.json.
"""
import sys
import argparse
import json

DIAL_CODES = {
    "+1": ("United States / Canada", "North America"),
    "+44": ("United Kingdom", "Europe"),
    "+81": ("Japan", "Asia"),
    "+49": ("Germany", "Europe"),
    "+39": ("Italy", "Europe"),
    "+34": ("Spain", "Europe"),
    "+33": ("France", "Europe"),
    "+61": ("Australia", "Oceania"),
    "+82": ("South Korea", "Asia"),
    "+86": ("China", "Asia"),
    "+91": ("India", "Asia"),
    "+55": ("Brazil", "South America"),
    "+52": ("Mexico", "North America"),
    "+41": ("Switzerland", "Europe"),
    "+31": ("Netherlands", "Europe"),
    "+46": ("Sweden", "Europe"),
    "+47": ("Norway", "Europe")
}

def main():
    parser = argparse.ArgumentParser(description="Phone dial code parser")
    parser.add_argument("--query", default="")
    args = parser.parse_args()

    matched_country = "Undetermined"
    zone = "Unknown"
    confidence = 0.2

    q = args.query.strip()
    for prefix, (c_name, c_zone) in DIAL_CODES.items():
        if q.startswith(prefix) or prefix in q:
            matched_country = c_name
            zone = c_zone
            confidence = 0.95
            break

    result = {
        "raw_input": args.query,
        "country": matched_country,
        "geographic_zone": zone,
        "confidence": confidence
    }

    with open("dial_code.json", "w") as f:
        json.dump(result, f, indent=2)

    print(f"[+] Telephone code parsed: {matched_country}. Written to dial_code.json")
    return 0

if __name__ == "__main__":
    sys.exit(main())
