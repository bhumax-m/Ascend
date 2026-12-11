"""Turns the player's enemy pictures (white background) into game sprites.

Each picture becomes two same-sized images:
  enemy_<name>_body.webp  the enemy with its red light turned down
  enemy_<name>_glow.webp  only the red light (eyes, cores, embers), in its own colours

    python tools/gen_enemy_sprites.py "<folder of pictures>" app/src/main/res/drawable-nodpi [preview.png]
"""
import os
import sys

import cv2
import numpy as np

from gen_shadow_sprites import CANVAS, background, drop_small, matte, read, regions, write

# gap: how big an enclosed white area must be to count as background.
# floor: rows below which a flat grey-violet patch is the painted floor shadow.
RULES = {
    "golem": dict(file="golem.jpeg", gap=10, floor=732),
    "hound": dict(file="Hound.jpeg", gap=12),
    "lich": dict(file="Lich.jpeg", gap=14),
    "wraith": dict(file="sloth.jpeg", gap=10),
    "watcher": dict(file="Watcher.jpeg", gap=12, floor=714),
}


def red(bgr, alpha):
    hsv = cv2.cvtColor(bgr, cv2.COLOR_BGR2HSV)
    h, s, v = hsv[..., 0].astype(int), hsv[..., 1].astype(int), hsv[..., 2].astype(int)
    m = ((h <= 9) | (h >= 165)) & (s > 110) & (v > 105)
    m |= ((h <= 14) | (h >= 160)) & (v > 190) & (s > 60)      # pale hot cores
    m &= alpha > .05
    m = cv2.morphologyEx(m.astype(np.uint8), cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8))
    n, lab, stats, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    keep = np.array([i > 0 and stats[i, cv2.CC_STAT_AREA] >= 5 for i in range(n)])
    return keep[lab]


def floor_shadow(bgr, top):
    """The flat patch painted under the feet: one even colour, much lighter than the figure."""
    lum = bgr.astype(np.float32).mean(axis=2)
    yy = np.arange(bgr.shape[0])[:, None]
    m = ((yy > top) & (lum > 84) & (lum < 246)).astype(np.uint8)
    m = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    n, lab, stats, _ = cv2.connectedComponentsWithStats(m, connectivity=4)
    keep = np.array([k > 0 and stats[k, cv2.CC_STAT_AREA] > 250 for k in range(n)])
    return cv2.dilate(keep[lab].astype(np.uint8), np.ones((3, 3), np.uint8)) > 0


def make(src, rule):
    bgr = read(os.path.join(src, rule["file"]))
    assert bgr.shape[:2] == CANVAS[::-1], bgr.shape
    bg = background(bgr, rule["gap"])
    if "floor" in rule:
        # Never eat into the dark figure itself.
        bg |= floor_shadow(bgr, rule["floor"]) & (bgr.astype(np.float32).mean(axis=2) > 62)
    alpha, colour = matte(bgr, bg)
    # White specks left between spikes and rags.
    white = ((bgr.min(axis=2) > 170) & (alpha > .8)).astype(np.uint8)
    n, lab, stats, _ = cv2.connectedComponentsWithStats(white, connectivity=8)
    void = cv2.dilate((alpha < .05).astype(np.uint8), np.ones((3, 3), np.uint8), iterations=2) > 0
    for i in range(1, n):
        if stats[i, cv2.CC_STAT_AREA] < 160 and void[lab == i].any():
            alpha[cv2.dilate((lab == i).astype(np.uint8), np.ones((3, 3), np.uint8)) > 0] = 0
    if rule.get("feather"):
        h, w = alpha.shape
        yy, xx = np.mgrid[0:h, 0:w]
        edge = np.minimum((h - 1 - yy) / 46., np.minimum(xx, w - 1 - xx) / 26.)
        alpha *= np.where(yy > 560, np.clip(edge, 0, 1), 1)
    alpha = drop_small(alpha, colour, 60)
    g = cv2.GaussianBlur(red(bgr, alpha).astype(np.float32), (0, 0), .8)
    ga = np.clip(g, 0, 1) * np.maximum(alpha, (g > .4) * .9)
    glow = np.dstack([colour, ga[..., None] * 255]).astype(np.uint8)
    dark = colour.mean(axis=2, keepdims=True) * np.array([.16, .13, .34]) + np.array([6, 4, 10])
    body = colour * (1 - g[..., None]) + dark * g[..., None]
    # A touch of crimson in the stone and cloth, so it sits in the scene's red light.
    body = body * np.array([.96, .95, 1.08])
    b = np.dstack([np.clip(body, 0, 255), np.clip(alpha, 0, 1) * 255]).astype(np.uint8)
    return b, glow


def main():
    src, out = sys.argv[1], sys.argv[2]
    cols = []
    for name, rule in RULES.items():
        b, g = make(src, rule)
        write(os.path.join(out, f"enemy_{name}_body.webp"), b)
        write(os.path.join(out, f"enemy_{name}_glow.webp"), g)
        row = []
        for lit in (False, True):
            c = np.full((CANVAS[1], CANVAS[0], 3), (60, 40, 90), np.float32)
            a = b[..., 3:4] / 255.
            c = c * (1 - a) + b[..., :3] * a
            if lit:
                a = g[..., 3:4] / 255.
                c = c * (1 - a) + g[..., :3] * a
            row.append(c)
        cols.append(np.vstack(row))
        print(name, os.path.getsize(os.path.join(out, f"enemy_{name}_body.webp")) // 1024, "KB body")
    if len(sys.argv) > 3:
        cv2.imencode(".png", cv2.resize(np.hstack(cols).astype(np.uint8), None, fx=.6, fy=.6, interpolation=cv2.INTER_AREA))[1].tofile(sys.argv[3])


if __name__ == "__main__":
    main()
