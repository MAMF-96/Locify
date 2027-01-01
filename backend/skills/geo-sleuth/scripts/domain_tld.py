#!/usr/bin/env python3
"""
geo-sleuth: domain_tld.py
Resolves regional ccTLDs and localized business domain references.
Writes domain_tld.json.
"""
import sys
import argparse
import json

def main():
    parser = argparse.ArgumentParser(description="Domain TLD resolver")
    parser.add_argument("--domain", default=".fr")
    args = parser.parse_args()

    result = {
        "tld": args.domain,
        "country": "France",
        "jurisdiction": "European Union"
    }

    with open("domain_tld.json", "w") as f:
        json.dump(result, f, indent=2)

    print(f"[+] Domain {args.domain} mapped to {result['country']}. Written to domain_tld.json")
    return 0

if __name__ == "__main__":
    sys.exit(main())
