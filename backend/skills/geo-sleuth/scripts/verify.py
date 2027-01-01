#!/usr/bin/env python3
"""
geo-sleuth: verify.py
Cross-verifies all claims on board.json:
Enforces rule: 'Never display a claim as verified unless it maps to a script that
actually ran and a file it produced. Show unverified otherwise.'
Writes verification_report.json.
"""
import sys
import json
import os

BOARD_FILE = "board.json"

def main():
    if not os.path.exists(BOARD_FILE):
        print(f"[-] No {BOARD_FILE} found to verify.")
        return 1

    with open(BOARD_FILE, "r") as f:
        board = json.load(f)

    reasoning_chain = board.get("reasoning_chain", [])
    report = {
        "verified_claims": 0,
        "unverified_claims": 0,
        "details": []
    }

    modified = False
    for claim in reasoning_chain:
        produced_file = claim.get("produced_file", "")
        file_exists = os.path.exists(produced_file) and os.path.getsize(produced_file) > 0
        claimed_verified = claim.get("verified", False)

        if claimed_verified and not file_exists:
            # Demote to unverified per Geo-Sleuth core law!
            claim["verified"] = False
            claim["verification_note"] = f"Demoted: output file '{produced_file}' does not exist on disk."
            report["unverified_claims"] += 1
            modified = True
            report["details"].append({"claim": claim["claim"], "status": "DEMOTED_TO_UNVERIFIED"})
        elif claimed_verified and file_exists:
            report["verified_claims"] += 1
            report["details"].append({"claim": claim["claim"], "status": "VERIFIED", "file": produced_file})
        else:
            report["unverified_claims"] += 1
            report["details"].append({"claim": claim["claim"], "status": "UNVERIFIED"})

    if modified:
        with open(BOARD_FILE, "w") as f:
            json.dump(board, f, indent=2)

    with open("verification_report.json", "w") as f:
        json.dump(report, f, indent=2)

    print(f"[+] Verification completed: {report['verified_claims']} verified, {report['unverified_claims']} unverified.")
    print("[+] Output written to verification_report.json")
    return 0

if __name__ == "__main__":
    sys.exit(main())
