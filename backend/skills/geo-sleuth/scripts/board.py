#!/usr/bin/env python3
"""
geo-sleuth: board.py
Manages candidate board (board.json) with hypothesis tracking, probability shares,
tiered confidence levels, and reasoning claims.
"""
import sys
import argparse
import json
import os

BOARD_FILE = "board.json"

def load_board():
    if os.path.exists(BOARD_FILE):
        try:
            with open(BOARD_FILE, "r") as f:
                return json.load(f)
        except Exception:
            pass
    return {
        "top_candidate": None,
        "candidates": [],
        "reasoning_chain": []
    }

def save_board(data):
    with open(BOARD_FILE, "w") as f:
        json.dump(data, f, indent=2)

def main():
    parser = argparse.ArgumentParser(description="Candidate board manager")
    subparsers = parser.add_subparsers(dest="action")

    # init
    subparsers.add_parser("init")

    # add-candidate
    add_parser = subparsers.add_parser("add-candidate")
    add_parser.add_argument("--id", required=True)
    add_parser.add_argument("--name", required=True)
    add_parser.add_argument("--lat", type=float, required=True)
    add_parser.add_argument("--lon", type=float, required=True)
    add_parser.add_argument("--share", type=float, default=0.5)
    add_parser.add_argument("--evidence", nargs="*", default=[])

    # reject-candidate
    reject_parser = subparsers.add_parser("reject-candidate")
    reject_parser.add_argument("--id", required=True)
    reject_parser.add_argument("--reason", required=True)

    # set-top
    top_parser = subparsers.add_parser("set-top")
    top_parser.add_argument("--id", required=True)
    top_parser.add_argument("--radius", type=float, default=50.0)
    top_parser.add_argument("--heading", type=float, default=0.0)
    top_parser.add_argument("--city-conf", default="verified")
    top_parser.add_argument("--area-conf", default="verified")
    top_parser.add_argument("--road-conf", default="unverified")
    top_parser.add_argument("--building-conf", default="unverified")

    # add-claim
    claim_parser = subparsers.add_parser("add-claim")
    claim_parser.add_argument("--claim", required=True)
    claim_parser.add_argument("--cmd", required=True)
    claim_parser.add_argument("--file", required=True)
    claim_parser.add_argument("--verified", type=lambda x: (str(x).lower() == 'true'), default=True)

    # show
    subparsers.add_parser("show")

    args = parser.parse_args()
    board = load_board()

    if args.action == "init":
        board = {
            "top_candidate": None,
            "candidates": [],
            "reasoning_chain": []
        }
        save_board(board)
        print("[+] Initialized fresh candidate board (board.json).")

    elif args.action == "add-candidate":
        # Remove existing if same ID
        board["candidates"] = [c for c in board.get("candidates", []) if c.get("id") != args.id]
        board["candidates"].append({
            "id": args.id,
            "name": args.name,
            "coordinates": {"lat": args.lat, "lon": args.lon},
            "share": args.share,
            "supporting_evidence": args.evidence
        })
        save_board(board)
        print(f"[+] Added candidate '{args.name}' with share {args.share}.")

    elif args.action == "reject-candidate":
        found = False
        for c in board.get("candidates", []):
            if c.get("id") == args.id:
                c["share"] = 0.0
                c["rejection_reason"] = args.reason
                found = True
        save_board(board)
        print(f"[{'+' if found else '-'}] Candidate {args.id} rejected: {args.reason}")

    elif args.action == "set-top":
        candidate = next((c for c in board.get("candidates", []) if c.get("id") == args.id), None)
        if candidate:
            board["top_candidate"] = {
                "id": candidate["id"],
                "name": candidate["name"],
                "coordinates": candidate["coordinates"],
                "error_radius_m": args.radius,
                "camera_heading_deg": args.heading,
                "confidence_share": candidate.get("share", 0.9),
                "confidence_tier": {
                    "city": args.city_conf,
                    "area": args.area_conf,
                    "road": args.road_conf,
                    "building": args.building_conf
                }
            }
            save_board(board)
            print(f"[+] Set top candidate to '{candidate['name']}' (radius: ±{args.radius}m, heading: {args.heading}°).")
        else:
            print(f"[-] Candidate with id '{args.id}' not found.")

    elif args.action == "add-claim":
        board.setdefault("reasoning_chain", []).append({
            "claim": args.claim,
            "tool_command": args.cmd,
            "produced_file": args.file,
            "verified": args.verified
        })
        save_board(board)
        status = "Verified" if args.verified else "Unverified"
        print(f"[+] Added {status} reasoning claim backed by {args.file}.")

    elif args.action == "show" or not args.action:
        print(json.dumps(board, indent=2))

    return 0

if __name__ == "__main__":
    sys.exit(main())
