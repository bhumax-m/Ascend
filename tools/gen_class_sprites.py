"""Turns the player's class pictures (Guardian, Assassin, Mage, Scout; white background) into sprites.

Each picture becomes two same-sized images, like the Knight's:
  shadow_<class>_<tier>_body.webp  the soldier, its coloured light turned down
  shadow_<class>_<tier>_glow.webp  only the light (eyes, flames, runes), white + alpha, tinted by the app
Tier: general (Soldier, Elite), high (Knight, Commander), marshal.

Pale smoke painted on the white is kept as see-through smoke rather than a grey cut-out.

    python tools/gen_class_sprites.py "<Shadow soliders folder>" app/src/main/res/drawable-nodpi [preview.png]
"""
import os
import sys

import cv2
import numpy as np

from gen_shadow_sprites import CANVAS, background, drop_small, matte, read, write

# OpenCV hue (0..180) of each class's light.
HUES = {"guardian": (38, 88), "assassin": (122, 165), "mage": (92, 128), "scout": (78, 102)}
FILES = {
    "guardian": ["General Guardian.jpeg", "High level Guardian.jpeg", "Marshal Guardian.jpeg"],
    "assassin": ["general Assassin.jpeg", "High level Assassasin.jpeg", "Marshal Assassasin.jpeg"],
    "mage": ["General Mage.jpeg", "High level Mage.jpeg", "Marshal Mage.jpeg"],
    "scout": ["General Scout.jpeg", "High level Scout.jpeg", None],
}
TIERS = ["general", "high", "marshal"]


def light(bgr, alpha, hues):
    hsv = cv2.cvtColor(bgr, cv2.COLOR_BGR2HSV)
    h, s, v = hsv[..., 0].astype(int), hsv[..., 1].astype(int), hsv[..., 2].astype(int)
    lo, hi = hues
    m = (h >= lo) & (h <= hi) & (s > 80) & (v > 120)
    m |= (h >= lo - 6) & (h <= hi + 6) & (v > 200) & (s > 35)     # pale hot cores
    m &= alpha > .05
    m = cv2.morphologyEx(m.astype(np.uint8), cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8))
    n, lab, stats, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    keep = np.array([i > 0 and stats[i, cv2.CC_STAT_AREA] >= 5 for i in range(n)])
    return keep[lab]


def make(path, hues):
    bgr = read(path)
    assert bgr.shape[:2] == CANVAS[::-1], bgr.shape
    bg = background(bgr, 14)
    alpha, colour = matte(bgr, bg)
    glow = light(bgr, alpha, hues)
    # Smoke: pale, grey, outside the solid figure. Un-mix it from the white: its alpha is how dark it is.
    hsv = cv2.cvtColor(bgr, cv2.COLOR_BGR2HSV)
    lum = bgr.astype(np.float32).mean(axis=2)
    solid = ((lum < 95) | glow).astype(np.uint8)
    solid = cv2.morphologyEx(solid, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (13, 13)))
    solid = cv2.erode(cv2.dilate(solid, np.ones((3, 3), np.uint8), iterations=2), np.ones((3, 3), np.uint8), iterations=2) > 0
    smoke = (~solid) & (alpha > 0) & ~glow & (hsv[..., 1] < 110)
    k = np.clip((255 - lum) / 215., 0, 1)
    alpha = np.where(smoke, np.minimum(alpha, k), alpha)
    smoke_col = np.full_like(colour, 18) + colour * .08
    colour = np.where(smoke[..., None], smoke_col, colour)
    # Floor shadows painted under the feet (light, low, flat): gone.
    yy = np.arange(bgr.shape[0])[:, None]
    floor = (yy > 690) & (lum > 120) & ~glow
    alpha[floor] = 0
    # White specks left between flames and rags.
    white = ((bgr.min(axis=2) > 175) & (alpha > .5) & ~glow).astype(np.uint8)
    alpha[cv2.dilate(white, np.ones((3, 3), np.uint8)) > 0] = 0
    floor_band = (yy > 640) & (hsv[..., 1] < 60) & (lum > 70) & ~glow
    alpha[floor_band] = np.minimum(alpha[floor_band], .25)
    alpha = drop_small(alpha, colour, 40)

    soft = cv2.GaussianBlur(glow.astype(np.float32), (0, 0), .8)
    shade = np.clip(.50 + .62 * (colour.min(axis=2) / 190.), .5, 1) * 255
    ga = np.clip(soft * np.maximum(alpha, glow * .9), 0, 1)
    g = np.dstack([shade, shade, shade, ga * 255]).astype(np.uint8)
    grey = colour.mean(axis=2, keepdims=True)
    dark = np.concatenate([grey * .40 + 12, grey * .28 + 5, grey * .30 + 6], axis=2)
    body = colour * (1 - soft[..., None]) + dark * soft[..., None]
    # Coloured light in the air (flames, orbs) belongs to the glow layer only.
    air = soft > .5
    body_a = np.where(air & smoke, 0, alpha)
    b = np.dstack([np.clip(body, 0, 255), np.clip(body_a, 0, 1) * 255]).astype(np.uint8)
    return b, g


TINTS = {"guardian": (110, 230, 80), "assassin": (255, 110, 190), "mage": (255, 160, 80), "scout": (210, 220, 70)}


def main():
    src, out = sys.argv[1], sys.argv[2]
    rows = []
    for cls, files in FILES.items():
        row = []
        for tier, f in zip(TIERS, files):
            if f is None:
                continue
            b, g = make(os.path.join(src, f), HUES[cls])
            write(os.path.join(out, f"shadow_{cls}_{tier}_body.webp"), b)
            write(os.path.join(out, f"shadow_{cls}_{tier}_glow.webp"), g)
            canvas = np.full((CANVAS[1], CANVAS[0], 3), (40, 24, 20), np.float32)
            a = b[..., 3:4] / 255.
            canvas = canvas * (1 - a) + b[..., :3] * a
            ga = g[..., 3:4] / 255.
            canvas = canvas * (1 - ga) + np.array(TINTS[cls], np.float32) * (g[..., :3] / 255.) * ga
            row.append(canvas)
        while len(row) < 3:
            row.append(np.full((CANVAS[1], CANVAS[0], 3), 60, np.float32))
        rows.append(np.hstack(row))
    if len(sys.argv) > 3:
        img = np.vstack(rows).astype(np.uint8)
        cv2.imencode(".png", cv2.resize(img, None, fx=.5, fy=.5, interpolation=cv2.INTER_AREA))[1].tofile(sys.argv[3])
    for f in sorted(os.listdir(out)):
        if f.startswith("shadow_") and any(f.startswith(f"shadow_{c}_") for c in FILES):
            print(f, os.path.getsize(os.path.join(out, f)) // 1024, "KB")


if __name__ == "__main__":
    main()
