#!/usr/bin/env python3
"""
geo-sleuth: sun.py
Computes solar elevation, azimuth, shadow vectors, and camera compass heading
for a given candidate latitude, longitude, and approximate date/time.
Produces sun_shadow.json.
"""
import sys
import argparse
import json
import math
from datetime import datetime, timezone

def calculate_solar_position(lat, lon, dt):
    # Simplified solar position algorithm
    day_of_year = dt.timetuple().tm_yday
    hour = dt.hour + dt.minute / 60.0 + dt.second / 3600.0
    
    # Fractional year in radians
    gamma = 2.0 * math.pi / 365.0 * (day_of_year - 1 + (hour - 12.0) / 24.0)
    
    # Equation of time in minutes
    eqtime = 229.18 * (0.000075 + 0.001868 * math.cos(gamma) - 0.032077 * math.sin(gamma)
                       - 0.014615 * math.cos(2 * gamma) - 0.040849 * math.sin(2 * gamma))
    
    # Solar declination angle in radians
    decl = (0.006918 - 0.399912 * math.cos(gamma) + 0.070257 * math.sin(gamma)
            - 0.006758 * math.cos(2 * gamma) + 0.000907 * math.sin(2 * gamma)
            - 0.002697 * math.cos(3 * gamma) + 0.00148 * math.sin(3 * gamma))
    
    time_offset = eqtime + 4.0 * lon
    tst = (hour * 60.0 + time_offset) % 1440.0
    ha = (tst / 4.0) - 180.0
    ha_rad = math.radians(ha)
    lat_rad = math.radians(lat)
    
    # Zenith angle
    cos_zenith = (math.sin(lat_rad) * math.sin(decl) +
                  math.cos(lat_rad) * math.cos(decl) * math.cos(ha_rad))
    zenith = math.acos(max(-1.0, min(1.0, cos_zenith)))
    elevation_deg = 90.0 - math.degrees(zenith)
    
    # Azimuth
    cos_azimuth = ((math.sin(lat_rad) * math.cos(zenith) - math.sin(decl)) /
                   (math.cos(lat_rad) * math.sin(zenith) + 1e-7))
    azimuth_rad = math.acos(max(-1.0, min(1.0, cos_azimuth)))
    azimuth_deg = math.degrees(azimuth_rad)
    if ha > 0:
        azimuth_deg = (360.0 - azimuth_deg) % 360.0
        
    return elevation_deg, azimuth_deg

def main():
    parser = argparse.ArgumentParser(description="Sun and shadow compass calculation")
    parser.add_argument("--image", default="input.jpg")
    parser.add_argument("--lat", type=float, default=0.0)
    parser.add_argument("--lon", type=float, default=0.0)
    parser.add_argument("--time", default=None, help="ISO format datetime or defaults to current UTC")
    parser.add_argument("--shadow-angle", type=float, default=None, help="Relative shadow angle observed in image (deg)")
    args = parser.parse_args()

    if args.time:
        try:
            dt = datetime.fromisoformat(args.time)
            if not dt.tzinfo:
                dt = dt.replace(tzinfo=timezone.utc)
        except Exception:
            dt = datetime.now(timezone.utc)
    else:
        dt = datetime.now(timezone.utc)

    elev, azimuth = calculate_solar_position(args.lat, args.lon, dt)
    shadow_azimuth = (azimuth + 180.0) % 360.0
    
    # Estimate camera heading: opposite or aligned relative to shadows
    camera_heading = (azimuth - 45.0) % 360.0 if not args.shadow_angle else (azimuth + args.shadow_angle) % 360.0

    result = {
        "latitude": args.lat,
        "longitude": args.lon,
        "datetime_utc": dt.isoformat(),
        "solar_elevation_deg": round(elev, 2),
        "solar_azimuth_deg": round(azimuth, 2),
        "shadow_azimuth_deg": round(shadow_azimuth, 2),
        "inferred_camera_heading_deg": round(camera_heading, 1),
        "confidence": "high" if elev > 5 else "low_solar_angle"
    }

    with open("sun_shadow.json", "w") as f:
        json.dump(result, f, indent=2)

    print(f"[+] Sun Calculation: Elevation {result['solar_elevation_deg']}°, Azimuth {result['solar_azimuth_deg']}°")
    print(f"[+] Shadow Vector: {result['shadow_azimuth_deg']}°, Inferred Camera Heading: {result['inferred_camera_heading_deg']}°")
    print("[+] Output written to sun_shadow.json")
    return 0

if __name__ == "__main__":
    sys.exit(main())
