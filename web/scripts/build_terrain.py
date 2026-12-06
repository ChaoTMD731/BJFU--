"""Generate the offline Songshan map from the Copernicus GLO-30 N40 E115 GeoTIFF.
Usage: python web/scripts/build_terrain.py path/to/Copernicus_DSM_COG_10_N40_00_E115_00_DEM.tif
Offline authoring dependencies: tifffile, imagecodecs, Pillow and numpy. No dependencies in the web runtime.
"""
import json
import math
import sys
from pathlib import Path

import numpy as np
import tifffile
from PIL import Image

out = Path(__file__).resolve().parents[1] / "src" / "assets"
with tifffile.TiffFile(sys.argv[1]) as dataset:
    tile = dataset.pages[0]
    dx, dy, _ = tile.tags[33550].value
    _, _, _, lon, lat, _ = tile.tags[33922].value
    if (lon, lat) != (115, 41) or tile.shape != (3600, 3600):
        raise ValueError("Expected the original N40 E115 GLO-30 geographic point grid")
    west, north = lon - dx / 2, lat + dy / 2
    left = round((115.65 - west) / dx)
    right = round((115.95 - west) / dx)
    top = round((north - 40.61) / dy)
    bottom = round((north - 40.455) / dy)
    height = tile.asarray(maxworkers=2)[top:bottom, left:right].astype(float)
    if not np.isfinite(height).all() or height.min() < 0:
        raise ValueError("Invalid height samples in the selected Songshan extent")

mid_lat = north - (top + bottom) * dy / 2
east_factor = math.cos(math.radians(mid_lat))
slope_s, slope_e = np.gradient(height, dy * 111195, dx * 111195 * east_factor)
# Northwest illumination, 45-degree altitude, with north at the top of the image.
light = (.7071 + .5 * slope_e + .5 * slope_s) / np.sqrt(1 + slope_e**2 + slope_s**2)
stops = [300, 650, 1000, 1450, 1900, 2400]
colors = np.array([[204,223,194],[186,209,171],[177,195,153],
                   [198,198,162],[213,203,178],[231,225,204]])
rgb = np.stack([np.interp(height, stops, channel) for channel in colors.T], axis=-1)
rgb *= np.clip(.58 + .55 * light, .54, 1.18)[..., None]
bands = np.floor(height / 100)
contour = np.zeros_like(height, dtype=bool)
contour[1:] |= bands[1:] != bands[:-1]
contour[:, 1:] |= bands[:, 1:] != bands[:, :-1]
rgb[contour] *= .91
width = round(height.shape[1] * dx / dy * east_factor)
img = Image.fromarray(np.clip(rgb, 0, 255).astype("uint8"))
img.resize((width, height.shape[0]), Image.Resampling.LANCZOS).save(out / "songshan-relief.webp", quality=90)
meta = dict(west=west+left*dx, east=west+right*dx, north=north-top*dy, south=north-bottom*dy,
            width=width, height=height.shape[0], minElevation=round(height.min()), maxElevation=round(height.max()))
(out / "songshan-relief.json").write_text(json.dumps(meta, indent=2)+"\n", encoding="utf-8")
