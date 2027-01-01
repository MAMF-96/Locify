#!/usr/bin/env python3
"""
geo-sleuth: export_kml.py
Exports top candidate coordinates and error radius into candidate.geojson and candidate.kml.
"""
import sys
import argparse
import json
import os

def main():
    parser = argparse.ArgumentParser(description="Export candidate to GeoJSON/KML")
    parser.add_argument("--lat", type=float, default=0.0)
    parser.add_argument("--lon", type=float, default=0.0)
    parser.add_argument("--radius", type=float, default=25.0)
    parser.add_argument("--name", default="Top Geolocation Candidate")
    args = parser.parse_args()

    geojson = {
        "type": "FeatureCollection",
        "features": [
            {
                "type": "Feature",
                "properties": {
                    "name": args.name,
                    "error_radius_meters": args.radius
                },
                "geometry": {
                    "type": "Point",
                    "coordinates": [args.lon, args.lat]
                }
            }
        ]
    }

    with open("candidate.geojson", "w") as f:
        json.dump(geojson, f, indent=2)

    kml_content = f"""<?xml version="1.0" encoding="UTF-8"?>
<kml xmlns="http://www.opengis.net/kml/2.2">
  <Placemark>
    <name>{args.name}</name>
    <description>Estimated coordinate with ±{args.radius}m error radius</description>
    <Point>
      <coordinates>{args.lon},{args.lat},0</coordinates>
    </Point>
  </Placemark>
</kml>"""

    with open("candidate.kml", "w") as f:
        f.write(kml_content)

    print("[+] Candidate exported to candidate.geojson and candidate.kml")
    return 0

if __name__ == "__main__":
    sys.exit(main())
