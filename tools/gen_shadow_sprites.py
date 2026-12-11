"""Turns the player's soldier pictures (white background) into game sprites.

Each picture becomes two same-sized images:
  shadow_<rank>_body.webp  the soldier, with its glow turned down (coloured in by the app)
  shadow_<rank>_glow.webp  only the flames, runes, eyes and halo, as white + alpha (tinted by the app)
plus shadow_soldier_*: the General without horns and cape, for the lowest ranks.

    python tools/gen_shadow_sprites.py "<folder of pictures>" app/src/main/res/drawable-nodpi [preview.png]
"""
import os
import sys

import cv2
import numpy as np

CANVAS = (512, 768)  # width, height


def read(path):
    return cv2.imdecode(np.fromfile(path, np.uint8), cv2.IMREAD_COLOR)


def write(path, img):
    ok, buf = cv2.imencode(".webp", img, [cv2.IMWRITE_WEBP_QUALITY, 92])
    assert ok
    buf.tofile(path)


def background(bgr, gap_min):
    """Near-white pixels joined to the border, plus enclosed white gaps of at least gap_min pixels."""
    white = (bgr.min(axis=2) >= 236).astype(np.uint8)
    n, lab, stats, _ = cv2.connectedComponentsWithStats(white, connectivity=4)
    border = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]])))
    keep = np.zeros(n, bool)
    for i in range(1, n):
        keep[i] = i in border or stats[i, cv2.CC_STAT_AREA] >= gap_min
    return keep[lab] & (white > 0)


def matte(bgr, bg):
    """Alpha and de-whitened colour: edge pixels are un-mixed from the white behind them."""
    fg = (~bg).astype(np.uint8)
    # Edges of the figure are dark outlines, so their true colour is the nearest solid pixel's.
    solid = cv2.erode(fg, np.ones((3, 3), np.uint8), iterations=2)
    _, labels = cv2.distanceTransformWithLabels(1 - solid, cv2.DIST_L2, 5, labelType=cv2.DIST_LABEL_PIXEL)
    ys, xs = np.nonzero(solid)
    lut = np.zeros((labels.max() + 1, 3), np.float32)
    lut[labels[ys, xs]] = bgr[ys, xs]
    near = lut[labels]
    px = bgr.astype(np.float32)
    white = np.full_like(px, 255)
    d = near - white
    a = np.clip(((px - white) * d).sum(2) / np.maximum((d * d).sum(2), 1), 0, 1)
    edge = (cv2.dilate(bg.astype(np.uint8), np.ones((3, 3), np.uint8), iterations=2) > 0) & (solid == 0)
    alpha = np.where(bg, 0, 1).astype(np.float32)
    alpha = np.where(edge, np.where(bg, 0, a), alpha)
    colour = np.where(edge[..., None], np.where(a[..., None] > .85, px, near), px)
    return alpha, np.clip(colour, 0, 255)


def glow_mask(bgr, alpha):
    """Bright, saturated violet / blue / cyan pixels: flames, runes, eyes, halo."""
    hsv = cv2.cvtColor(bgr, cv2.COLOR_BGR2HSV)
    h, s, v = hsv[..., 0].astype(int), hsv[..., 1].astype(int), hsv[..., 2].astype(int)
    hue = (h >= 85) & (h <= 160)
    m = hue & (v > 165) & (s > 70)
    m |= (h >= 85) & (h <= 115) & (v > 190) & (s > 45)   # pale cyan flame cores
    m &= alpha > .05
    m = cv2.morphologyEx(m.astype(np.uint8), cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8))
    n, lab, stats, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    keep = np.zeros(n, bool)
    for i in range(1, n):
        keep[i] = stats[i, cv2.CC_STAT_AREA] >= 6
    return keep[lab].astype(np.uint8)


def poly(shape, pts):
    m = np.zeros(shape, np.uint8)
    cv2.fillPoly(m, [np.array(pts, np.int32)], 1)
    return m > 0


def drop_small(alpha, colour, min_area=40):
    a = (alpha > .1).astype(np.uint8)
    n, lab, stats, _ = cv2.connectedComponentsWithStats(a, connectivity=8)
    for i in range(1, n):
        if stats[i, cv2.CC_STAT_AREA] < min_area:
            alpha[lab == i] = 0
    return alpha


# Per picture: where glow hangs in the air (erased from the body), where glow must not be read
# (cape cloth), and where white is paint rather than a gap (blades).
RULES = {
    "knight": dict(file="General knight.jpeg", gap=8,
                   air=[[(100, 60), (218, 60), (218, 104), (238, 130), (238, 160), (215, 160), (190, 205), (100, 205)], [(298, 60), (320, 25), (470, 20), (470, 190), (330, 200), (292, 150)],
                        [(20, 300), (138, 300), (138, 432), (96, 440), (20, 440)]],
                   noglow=[[(360, 400), (512, 400), (512, 768), (360, 768)], [(60, 445), (205, 445), (205, 700), (60, 700)]], paint=[]),
    "commander": dict(file="Marshal knight.jpeg", gap=5, floor=True,
                      air=[[(312, 30), (440, 30), (440, 226), (372, 226), (352, 178), (318, 150)]], halo=[[(176, 0), (350, 0), (350, 66), (312, 70), (296, 48), (262, 38), (238, 48), (226, 74), (222, 104), (176, 110)], [(300, 46), (345, 46), (345, 112), (305, 112)]],

                      noglow=[[(0, 560), (91, 560), (91, 768), (0, 768)], [(124, 330), (512, 330), (512, 768), (124, 768)]],
                      paint=[[(90, 80), (122, 80), (122, 640), (112, 739), (103, 739), (91, 680)]]),
    "marshal": dict(file="Grand marshal knight.jpeg", gap=12, air=[[(160, 0), (340, 0), (340, 50), (160, 50)]], noglow=[[(0, 60), (150, 60), (150, 768), (0, 768)]],
                    paint=[[(160, 320), (512, 560), (512, 768), (400, 768)]]),
}


def regions(shape, polys):
    m = np.zeros(shape, bool)
    for pts in polys:
        m |= poly(shape, pts)
    return m


def load(src, rule):
    bgr = read(os.path.join(src, rule["file"]))
    shape = bgr.shape[:2]
    assert shape == CANVAS[::-1], shape
    paint = regions(shape, rule["paint"])
    bg = background(bgr, rule["gap"])
    border = background(bgr, 10 ** 9)          # only what is joined to the border
    bg = (bg & ~paint) | border
    if rule.get("floor"):
        # The flat shadow painted on the floor.
        hsv = cv2.cvtColor(bgr, cv2.COLOR_BGR2HSV)
        yy = np.arange(shape[0])[:, None]
        lum = bgr.mean(axis=2)
        floor = (yy > 668) & (hsv[..., 0] > 105) & (hsv[..., 0] < 150) & (lum > 62) & (lum < 236) & (hsv[..., 1] > 25) & (hsv[..., 1] < 130) & ~paint
        bg |= cv2.morphologyEx(floor.astype(np.uint8), cv2.MORPH_OPEN, np.ones((3, 3), np.uint8)) > 0
    alpha, colour = matte(bgr, bg)
    if rule.get("floor"):
        alpha[regions(shape, [[(124, 716), (168, 734), (168, 768), (84, 768), (84, 742)]])] = 0
    alpha = drop_small(alpha, colour)
    glow = (glow_mask(bgr, alpha) > 0) & ~regions(shape, rule["noglow"])
    air = regions(shape, rule["air"])
    hsv = cv2.cvtColor(bgr, cv2.COLOR_BGR2HSV)
    # In the air, everything violet or pale belongs to the flame or halo, not the armour.
    violet = (hsv[..., 0] > 84) & (hsv[..., 0] < 165) & (hsv[..., 1] > 88) & (hsv[..., 2] > 120)
    halo = regions(shape, rule.get("halo", []))
    pale = halo & (bgr.min(axis=2) > 130)
    glow |= ((air & violet) | pale) & (alpha > .05)
    return bgr, alpha, colour, glow, (air | halo) & glow


def layers(alpha, colour, glow, air, erase_thin, cape_dark=None):
    soft = cv2.GaussianBlur(glow.astype(np.float32), (0, 0), .8)
    # The glow keeps its shading: white-hot cores, softer edges. The app multiplies it by a colour.
    shade = np.clip(.50 + .62 * (colour.min(axis=2) / 190.), .5, 1) * 255
    glow_a = np.clip(soft * np.maximum(alpha, glow * .9), 0, 1)
    g = np.dstack([shade, shade, shade, glow_a * 255]).astype(np.uint8)
    grey = colour.mean(axis=2, keepdims=True)
    dark = np.concatenate([grey * .40 + 12, grey * .28 + 5, grey * .30 + 6], axis=2)
    body = colour * (1 - soft[..., None]) + dark * soft[..., None]
    if cape_dark is not None:
        c = cv2.GaussianBlur(cape_dark.astype(np.float32), (0, 0), 1.2)[..., None]
        body = body * (1 - c) + (body.mean(axis=2, keepdims=True) * np.array([.62, .42, .44])) * c
    # Erase the air glow and the thin outlines the artist drew around it.
    body_a = alpha.copy()
    body_a[cv2.dilate(air.astype(np.uint8), np.ones((3, 3), np.uint8)) > 0] = 0
    # What is left of a flame is a thin outline, cut off from the armour or only a hair wide.
    n, lab, stats, _ = cv2.connectedComponentsWithStats((body_a > .1).astype(np.uint8), connectivity=4)
    thick = cv2.distanceTransform((body_a > .1).astype(np.uint8), cv2.DIST_L2, 5)
    for i in range(1, n):
        if stats[i, cv2.CC_STAT_AREA] < 500 or thick[lab == i].max() < 3.2:
            body_a[lab == i] = 0
    near = cv2.dilate(air.astype(np.uint8), np.ones((3, 3), np.uint8), iterations=5) > 0
    core = cv2.morphologyEx((body_a > .3).astype(np.uint8), cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (5, 5)))
    core = cv2.dilate(core, np.ones((3, 3), np.uint8), iterations=2) > 0
    body_a[near & ~core & erase_thin] = 0
    b = np.dstack([np.clip(body, 0, 255), np.clip(body_a, 0, 1) * 255]).astype(np.uint8)
    return b, g


def cloth(bgr):
    """The General's cape: flat blue cloth, bluer and lighter than the armour."""
    b, g, r = [bgr[..., i].astype(int) for i in range(3)]
    m = ((b - r > 30) & (b - g > 20) & (b > 80)).astype(np.uint8)
    m = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    n, lab, stats, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    keep = np.array([i > 0 and stats[i, cv2.CC_STAT_AREA] > 300 for i in range(n)])
    return keep[lab]


def main():
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    res = {}
    for rank, rule in RULES.items():
        bgr, alpha, colour, glow, air = load(src, rule)
        thin = regions(alpha.shape, rule["air"])
        res[rank] = layers(alpha, colour, glow, air, thin)
        if rank == "knight":
            # The plain soldier: no horns, no flames, a black cape.
            a = alpha.copy()
            a[poly(a.shape, [(205, 0), (243, 0), (243, 72), (238, 90), (222, 98), (214, 98)])] = 0
            a[poly(a.shape, [(272, 0), (320, 0), (320, 90), (294, 98), (278, 92), (273, 74)])] = 0
            res["soldier"] = layers(a, colour, glow, air, thin, cape_dark=cloth(bgr))
    for rank, (b, g) in res.items():
        write(os.path.join(out, f"shadow_{rank}_body.webp"), b)
        if rank != "soldier":
            write(os.path.join(out, f"shadow_{rank}_glow.webp"), g)
    if len(sys.argv) > 3:
        cols = []
        for rank in ["soldier", "knight", "commander", "marshal"]:
            b, g = res[rank]
            row = []
            for tint in (None, (255, 100, 150)):
                canvas = np.full((CANVAS[1], CANVAS[0], 3), (40, 24, 20), np.float32)
                al = b[..., 3:4] / 255.
                canvas = canvas * (1 - al) + b[..., :3] * al
                if tint is not None and rank != "soldier":
                    ga = g[..., 3:4] / 255.
                    canvas = canvas * (1 - ga) + np.array(tint, np.float32) * (g[..., :3] / 255.) * ga
                row.append(canvas)
            cols.append(np.vstack(row))
        cv2.imencode(".png", np.hstack(cols).astype(np.uint8))[1].tofile(sys.argv[3])
    for f in sorted(os.listdir(out)):
        if f.startswith("shadow_"):
            print(f, os.path.getsize(os.path.join(out, f)) // 1024, "KB")


if __name__ == "__main__":
    main()