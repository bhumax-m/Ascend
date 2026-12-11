"""Hunter profile pictures and the devil, cut out from their white backgrounds.

  hunter_<name>.webp  a square head-and-shoulders crop, background see-through
  devil_body.webp     the whole devil merchant, background see-through

    python tools/gen_portraits.py "<arise shadows images folder>" app/src/main/res/drawable-nodpi [preview.png]
"""
import os
import sys

import cv2
import numpy as np

from gen_shadow_sprites import background, drop_small, matte, read, write

# file, crop (x, y, size) in the 512 x 768 picture
HUNTERS = {
    "casual_man": ("casual man.jpeg", (0, 50, 512)),
    "casual_woman": ("casual woman.jpeg", (0, 70, 512)),
    "student_man": ("student man.jpeg", (0, 40, 512)),
    "student_woman": ("student woman.jpeg", (0, 20, 512)),
    "hunter_man": ("hunter man.jpeg", (96, 6, 320)),
    "hunter_woman": ("hunter woman.jpeg", (91, 8, 330)),
}
SIZE = 384


def cut(bgr, gap):
    bg = background(bgr, gap)
    alpha, colour = matte(bgr, bg)
    alpha = drop_small(alpha, colour, 60)
    return np.dstack([colour, alpha * 255]).astype(np.uint8)


def main():
    src, out = sys.argv[1], sys.argv[2]
    shots = []
    for name, (f, (x, y, s)) in HUNTERS.items():
        img = cut(read(os.path.join(src, "Hunter pfps", f)), 150)
        sq = np.zeros((s, s, 4), np.uint8)
        part = img[y:y + s, x:x + s]
        sq[:part.shape[0], :part.shape[1]] = part
        sq = cv2.resize(sq, (SIZE, SIZE), interpolation=cv2.INTER_AREA)
        write(os.path.join(out, f"hunter_{name}.webp"), sq)
        shots.append(sq)
        print(name, os.path.getsize(os.path.join(out, f"hunter_{name}.webp")) // 1024, "KB")
    devil = cut(read(os.path.join(src, "enemy images", "loan devil.jpeg")), 300)
    write(os.path.join(out, "devil_body.webp"), devil)
    print("devil", os.path.getsize(os.path.join(out, "devil_body.webp")) // 1024, "KB")
    if len(sys.argv) > 3:
        row = []
        for sq in shots:
            c = np.full((SIZE, SIZE, 3), (40, 24, 20), np.float32)
            a = sq[..., 3:4] / 255.
            row.append(c * (1 - a) + sq[..., :3] * a)
        d = cv2.resize(devil, (256, SIZE), interpolation=cv2.INTER_AREA)
        c = np.full((SIZE, 256, 3), (40, 24, 20), np.float32)
        a = d[..., 3:4] / 255.
        row.append(c * (1 - a) + d[..., :3] * a)
        cv2.imencode(".png", np.hstack(row).astype(np.uint8))[1].tofile(sys.argv[3])


if __name__ == "__main__":
    main()

