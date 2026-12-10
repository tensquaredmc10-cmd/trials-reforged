#!/usr/bin/env python3
"""
Builds the Trial Sovereign (a steampunk war mech) and its Clockwork Drones for GeckoLib, in Blockbench's own formats:

  blockbench/trial_sovereign.bbmodel, blockbench/clockwork_drone.bbmodel      (open in Blockbench: GeckoLib "Animated Model")
  assets/trialsreforged/geckolib/models/entity/<name>.geo.json
  assets/trialsreforged/geckolib/animations/entity/<name>.animation.json
  assets/trialsreforged/textures/entity/<name>.png  (+ _glowmask.png, and trial_sovereign_overdrive(.png/_glowmask.png) for phase 3)

Everything here is original. The texture is a hand-styled 128x128 pixel-art atlas: each material (brass plate, copper plate,
verdigris, blackened iron, smokestack, pipes, gears, furnace core, the eye...) is painted once as a tile, and every cube face
samples a piece of its material's tile with per-face UVs. Gears and the furnace cage use cut-out transparency.

    python3 tools/make_sovereign.py                 # write everything
    PREVIEW=out.png python3 tools/make_sovereign.py # also render previews (rest pose + a few animation poses)
"""
import base64
import io
import json
import math
import os
import random
import uuid as uuidlib
import zlib

import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(__file__), "..")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "trialsreforged")

# ============================================================================================ palettes (dark -> light)
BRASS = [(58, 38, 16), (96, 66, 26), (140, 102, 40), (178, 136, 56), (208, 166, 76), (234, 200, 112), (252, 234, 168)]
COPPER = [(64, 30, 20), (106, 50, 32), (148, 76, 46), (184, 98, 60), (212, 128, 82), (236, 164, 116), (252, 206, 166)]
VERDI = [(24, 52, 46), (38, 84, 72), (58, 120, 100), (80, 154, 126), (110, 186, 152), (156, 216, 184)]
IRON = [(12, 12, 15), (24, 24, 29), (36, 36, 43), (52, 53, 62), (72, 74, 85), (102, 105, 117), (146, 150, 160)]
STEEL = [(70, 74, 82), (112, 118, 128), (156, 162, 172), (198, 204, 212), (236, 240, 244)]
SOOT = (14, 12, 12)
CORE = [(120, 24, 4), (196, 58, 8), (244, 112, 20), (255, 168, 48), (255, 214, 120), (255, 246, 214)]
CORE_RED = [(70, 0, 0), (140, 6, 6), (210, 22, 18), (255, 60, 40), (255, 140, 120), (255, 236, 230)]
EYE = [(70, 0, 0), (150, 8, 8), (225, 30, 20), (255, 84, 54), (255, 170, 140), (255, 240, 225)]
WIND = [(16, 52, 72), (36, 106, 138), (80, 170, 204), (150, 220, 240), (226, 250, 255)]


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


# ============================================================================================ tile painting
class Canvas:
    def __init__(self, w, h, seed):
        self.w, self.h = w, h
        self.px = np.zeros((h, w, 4), np.uint8)
        self.glow = np.zeros((h, w, 4), np.uint8)
        self.r = random.Random(seed)

    def set(self, x, y, col, a=255, glow=None):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.px[y, x] = (*col, a)
            if glow is not None:
                self.glow[y, x] = (*glow, 255)

    def get(self, x, y):
        return tuple(int(v) for v in self.px[y, x, :3])

    def shade(self, x, y, pal, d):
        """Move a pixel up/down its palette by d steps (keeps everything on-palette)."""
        if not (0 <= x < self.w and 0 <= y < self.h):
            return
        c = self.get(x, y)
        i = min(range(len(pal)), key=lambda k: sum((c[j] - pal[k][j]) ** 2 for j in range(3)))
        self.set(x, y, pal[max(0, min(len(pal) - 1, i + d))])

    def fill_dither(self, pal, base, spread=1, p=0.28):
        for y in range(self.h):
            for x in range(self.w):
                k = base
                n = self.r.random()
                if n < p / 2:
                    k -= spread
                elif n < p:
                    k += spread
                self.set(x, y, pal[max(0, min(len(pal) - 1, k))])

    def rivet(self, x, y, pal):
        hi = len(pal) - 1
        self.set(x, y, pal[hi])
        self.set(x + 1, y, pal[hi - 2])
        self.set(x, y + 1, pal[hi - 2])
        self.set(x + 1, y + 1, pal[1])

    def seam_h(self, y, pal, x0=0, x1=None):
        for x in range(x0, self.w if x1 is None else x1):
            self.set(x, y, pal[0])
            self.shade(x, y + 1, pal, 2)

    def seam_v(self, x, pal, y0=0, y1=None):
        for y in range(y0, self.h if y1 is None else y1):
            self.set(x, y, pal[0])
            self.shade(x + 1, y, pal, 2)

    def bevel(self, pal, x0=0, y0=0, x1=None, y1=None):
        x1 = self.w - 1 if x1 is None else x1
        y1 = self.h - 1 if y1 is None else y1
        for x in range(x0, x1 + 1):
            self.shade(x, y0, pal, 2)
            self.shade(x, y1, pal, -2)
        for y in range(y0, y1 + 1):
            self.shade(x0, y, pal, 1)
            self.shade(x1, y, pal, -2)

    def scratches(self, pal, n, length=(3, 7)):
        for _ in range(n):
            x, y = self.r.randrange(self.w), self.r.randrange(self.h)
            dx = self.r.choice((1, -1))
            for k in range(self.r.randint(*length)):
                self.shade(x + k * dx, y + k // 2, pal, 2)

    def wear_edges(self, pal, p=0.35):
        """Bright worn metal where edges get knocked about."""
        for x in range(self.w):
            for y in (0, 1, self.h - 1):
                if self.r.random() < p:
                    self.shade(x, y, pal, 2 if y < 2 else 1)
        for y in range(self.h):
            for x in (0, self.w - 1):
                if self.r.random() < p:
                    self.shade(x, y, pal, 1)

    def soot(self, from_side, depth, strength=0.75):
        for y in range(self.h):
            for x in range(self.w):
                d = {"top": y, "bottom": self.h - 1 - y, "left": x, "right": self.w - 1 - x}[from_side]
                if d < depth:
                    t = (1 - d / depth) * strength * (0.75 + 0.25 * self.r.random())
                    c = self.get(x, y)
                    self.set(x, y, lerp(c, SOOT, t), int(self.px[y, x, 3]))

    def blotch(self, pal, n, rmax=3, base=2):
        for _ in range(n):
            cx, cy = self.r.randrange(self.w), self.r.randrange(self.h)
            rr = self.r.uniform(1.2, rmax)
            for y in range(int(cy - rr) - 1, int(cy + rr) + 2):
                for x in range(int(cx - rr) - 1, int(cx + rr) + 2):
                    d = math.hypot(x - cx, y - cy)
                    if d <= rr and self.r.random() < 1.1 - d / rr and 0 <= x < self.w and 0 <= y < self.h:
                        self.set(x, y, pal[min(len(pal) - 1, base + (1 if self.r.random() < 0.3 else 0))])


def fill_grad(c, pal, base, p=0.12):
    """Light from above: one palette step brighter in the top third, one darker in the bottom fifth, sparse dither."""
    for y in range(c.h):
        k0 = base + (1 if y < c.h / 3 else 0) - (1 if y > c.h * 0.8 else 0)
        for x in range(c.w):
            k = k0
            n = c.r.random()
            if n < p / 2:
                k -= 1
            elif n < p:
                k += 1
            c.set(x, y, pal[max(0, min(len(pal) - 1, k))])


def paint_plate(c, pal, base=3, rivet_inset=1, seams=(), vseams=(), rivet_step=4, scratch=6):
    fill_grad(c, pal, base)
    for y in seams:
        c.seam_h(y, pal)
    for x in vseams:
        c.seam_v(x, pal)
    c.bevel(pal)
    # rivet rows along the panel edges and along each seam
    rows = [rivet_inset + 1, c.h - rivet_inset - 3] + [y + 2 for y in seams]
    for y in rows:
        for x in range(rivet_inset + 2, c.w - 3, rivet_step):
            c.rivet(x, y, pal)
    c.scratches(pal, scratch)
    c.wear_edges(pal)


def tile_brass(c):
    paint_plate(c, BRASS, base=3, seams=(15,), rivet_step=5)
    c.soot("bottom", 5, 0.45)


def tile_brass_worn(c):
    paint_plate(c, BRASS, base=3, seams=(), vseams=(15,), rivet_step=6, scratch=10)
    c.blotch(VERDI, 3, 2.5, base=2)
    c.soot("left", 4, 0.4)


def tile_copper(c):
    paint_plate(c, COPPER, base=3, seams=(10, 21), rivet_step=5)
    c.blotch(VERDI, 6, 3.2, base=2)   # verdigris creeping out of the seams
    c.soot("top", 4, 0.35)


def tile_verdi(c):
    paint_plate(c, VERDI, base=2, seams=(7,), rivet_step=4, scratch=4)
    c.blotch(COPPER, 4, 2.0, base=3)  # bright copper showing through where the patina flaked off


def tile_iron(c):
    c.fill_dither(IRON, 2)
    for y in (7, 23):
        c.seam_h(y, IRON)
    c.seam_v(15, IRON)
    c.bevel(IRON)
    for (x, y) in ((3, 3), (27, 3), (3, 27), (27, 27), (13, 12), (18, 18)):   # hex bolts
        for dx in range(2):
            for dy in range(2):
                c.set(x + dx, y + dy, IRON[5] if dx + dy == 0 else IRON[4] if dx + dy == 1 else IRON[1])
    for x in range(2, 30, 3):                       # a brass cable tray along the middle
        c.set(x, 15, BRASS[2])
        c.set(x + 1, 16, BRASS[1])
    c.scratches(IRON, 8)
    c.soot("bottom", 8, 0.5)


def tile_armor(c):
    fill_grad(c, IRON, 3, p=0.1)
    for y in range(c.h):
        for x in range(c.w):
            if x < 2 or y < 2 or x >= c.w - 2 or y >= c.h - 2:
                k = 4 if (x < 1 or y < 1) else 3 if (x < 2 or y < 2) else 2 if (x >= c.w - 1 or y >= c.h - 1) else 3
                c.set(x, y, BRASS[k])
    for x in range(4, c.w - 4, 5):
        c.rivet(x, 3, BRASS)
        c.rivet(x, c.h - 5, BRASS)
    for y in range(8, c.h - 6, 6):
        c.rivet(3, y, BRASS)
        c.rivet(c.w - 5, y, BRASS)
    c.seam_h(c.h // 2, IRON, 2, c.w - 2)
    c.scratches(IRON, 7)
    c.soot("bottom", 7, 0.55)


def tile_armor_small(c):
    fill_grad(c, IRON, 3, p=0.1)
    c.bevel(IRON)
    for x in range(0, c.w):
        c.set(x, 0, BRASS[4])
        c.set(x, 1, BRASS[2])
    for x in range(3, c.w - 2, 5):
        c.rivet(x, 3, BRASS)
    c.scratches(IRON, 4)
    c.soot("bottom", 5, 0.5)


def tile_joint(c):
    c.fill_dither(IRON, 1, p=0.35)
    for x in (2, 7, 12):                            # hydraulic hoses
        for y in range(c.h):
            col = COPPER[2] if (y + x) % 5 else COPPER[1]
            c.set(x, y, col)
            c.set(x + 1, y, COPPER[3] if y % 3 else COPPER[2])
    for y in (1, 13):
        for x in range(c.w):
            c.set(x, y, BRASS[2] if x % 2 else BRASS[3])
            c.set(x, y + 1, BRASS[1])
    c.soot("top", 3, 0.4)


def tile_stack(c):
    """Smokestack side: round-looking shading, riveted brass bands, soot thickening toward the mouth."""
    shade = [1, 2, 3, 4, 4, 3, 3, 2, 2, 2, 1, 1, 1, 0, 0, 0]
    for y in range(c.h):
        for x in range(c.w):
            k = shade[x * 16 // c.w]
            if c.r.random() < 0.18:
                k += c.r.choice((-1, 1))
            c.set(x, y, IRON[max(0, min(6, k + 1))])
    for y0 in (6, 19, 29):
        for x in range(c.w):
            k = shade[x * 16 // c.w]
            c.set(x, y0, BRASS[min(6, k + 2)])
            c.set(x, y0 + 1, BRASS[max(0, k)])
        for x in range(1, c.w, 4):
            c.set(x, y0, BRASS[6])
    c.soot("top", 14, 0.9)


def tile_stack_top(c):
    cx, cy = (c.w - 1) / 2, (c.h - 1) / 2
    for y in range(c.h):
        for x in range(c.w):
            d = max(abs(x - cx), abs(y - cy))
            col = BRASS[4] if d > cx - 0.6 else BRASS[2] if d > cx - 1.6 else SOOT if d > 1.0 else (30, 8, 4)
            c.set(x, y, col)
    c.set(int(cx), int(cy), CORE[1], glow=None)


def tile_pipe(c):
    shade = [1, 3, 4, 5, 4, 3, 2, 1]
    for y in range(c.h):
        for x in range(c.w):
            c.set(x, y, COPPER[shade[x * 8 // c.w]])
    for y0 in (3, 11):
        for x in range(c.w):
            c.set(x, y0, BRASS[min(6, shade[x * 8 // c.w] + 1)])
    c.blotch(VERDI, 2, 1.6, base=2)


def tile_rod(c):
    shade = [1, 3, 4, 2]
    for y in range(c.h):
        for x in range(c.w):
            c.set(x, y, STEEL[shade[x % 4]] if c.r.random() > 0.08 else STEEL[2])
    for y in range(0, c.h, 5):
        c.set(1, y, STEEL[4])


def tile_dark(c):
    c.fill_dither(IRON, 1, p=0.3)


def gear_tile(c, teeth, pal, spokes=4):
    cx, cy = (c.w - 1) / 2, (c.h - 1) / 2
    R = c.w / 2 - 0.2
    rt, rr = R - 2.2, R - 3.4
    for y in range(c.h):
        for x in range(c.w):
            dx, dy = x - cx, y - cy
            d = math.hypot(dx, dy)
            a = math.atan2(dy, dx)
            tooth = (math.cos(a * teeth) > 0.1)
            inside = d <= rt or (d <= R and tooth)
            if not inside:
                continue
            # spoke holes: cut out between spokes, inside the rim, outside the hub
            hub = R * 0.32
            if hub + 1 < d < rr - 0.8:
                ang = (a % (2 * math.pi / spokes)) / (2 * math.pi / spokes)
                if 0.22 < ang < 0.78:
                    continue
            light = -dx * 0.5 - dy * 0.7
            k = 3 + (1 if light > R * 0.25 else 0) + (1 if light > R * 0.55 else 0) - (1 if light < -R * 0.3 else 0)
            if d > rt - 0.6 and d <= rt + 0.4:
                k -= 1                                     # shadow line at the tooth root
            if d <= hub:
                k = 5 if d < 1.3 else (2 if d > hub - 0.8 else 4)
            c.set(x, y, pal[max(0, min(len(pal) - 1, k))])
    c.set(int(cx), int(cy), IRON[1])


def tile_gear_big(c):
    gear_tile(c, 12, BRASS, spokes=5)


def tile_gear_small(c):
    gear_tile(c, 8, COPPER, spokes=3)


def tile_grate(c):
    """Furnace cage: blackened bars, everything between them is see-through to the core behind."""
    for y in range(c.h):
        for x in range(c.w):
            bar = x % 4 == 0 or y in (0, c.h - 1) or x == c.w - 1
            cross = y in (5, 10)
            if bar or cross:
                k = 3 if (x + y) % 3 == 0 else 2
                c.set(x, y, IRON[k] if not cross else BRASS[2 + (x % 2)])
    for x in range(0, c.w, 4):
        c.set(x, 5, BRASS[5])
        c.set(x, 10, BRASS[5])


def core_tile(c, pal):
    cx, cy = (c.w - 1) / 2, (c.h - 1) / 2
    for y in range(c.h):
        for x in range(c.w):
            dx, dy = x - cx, y - cy
            d = math.hypot(dx, dy) / (c.w / 2)
            swirl = math.sin(math.atan2(dy, dx) * 3 + d * 9) * 0.12
            v = 1 - d + swirl + c.r.uniform(-0.08, 0.08)
            k = max(0, min(len(pal) - 1, int(v * (len(pal) + 0.4))))
            col = pal[k]
            c.set(x, y, col, glow=col)
    # dark cracks of cooling slag across the face
    for _ in range(4):
        x, y = c.r.randrange(c.w), c.r.randrange(c.h)
        for k in range(c.r.randint(3, 6)):
            x += c.r.choice((-1, 0, 1))
            y += c.r.choice((-1, 1))
            if 0 <= x < c.w and 0 <= y < c.h and math.hypot(x - cx, y - cy) > 2.5:
                c.set(x, y, pal[0], glow=pal[1])


def tile_core(c):
    core_tile(c, CORE)


def eye_tile(c, pal):
    cx, cy = (c.w - 1) / 2, (c.h - 1) / 2
    for y in range(c.h):
        for x in range(c.w):
            d = math.hypot(x - cx, y - cy) / (c.w / 2)
            if d > 1.05:
                c.set(x, y, IRON[1])
                continue
            k = max(0, min(len(pal) - 1, int((1 - d) * len(pal) + 0.6)))
            col = pal[k]
            c.set(x, y, col, glow=col)
    # a slit pupil: the lens reads as a single furious eye
    for y in range(1, c.h - 1):
        c.set(int(cx), y, pal[-1], glow=pal[-1])
    c.set(int(cx) - 1, int(cy) - 1, (255, 255, 255), glow=(255, 255, 255))


def tile_eye(c):
    eye_tile(c, EYE)


def tile_eye_ring(c):
    cx, cy = (c.w - 1) / 2, (c.h - 1) / 2
    for y in range(c.h):
        for x in range(c.w):
            d = math.hypot(x - cx, y - cy)
            light = -(x - cx) * 0.6 - (y - cy) * 0.6
            k = 3 + (1 if light > 1 else 0) + (1 if light > 2.5 else 0) - (1 if light < -1.5 else 0)
            c.set(x, y, BRASS[max(0, min(6, k))] if d > c.w / 2 - 2.2 else IRON[0])
    for a in range(0, 360, 60):
        x = int(round(cx + math.cos(math.radians(a)) * (c.w / 2 - 1.1)))
        y = int(round(cy + math.sin(math.radians(a)) * (c.w / 2 - 1.1)))
        c.set(x, y, BRASS[6])


def tile_vent(c):
    """Back vents: angled louvres with furnace light glowing between them."""
    for y in range(c.h):
        for x in range(c.w):
            band = y % 4
            if band == 0:
                col = IRON[1]; c.set(x, y, col)
            elif band == 1:
                col = CORE[3] if 1 <= x < c.w - 1 else IRON[1]
                c.set(x, y, col, glow=col if 1 <= x < c.w - 1 else None)
            elif band == 2:
                c.set(x, y, IRON[4] if x % 5 else IRON[5])
            else:
                c.set(x, y, IRON[3])
    c.bevel(IRON)


def tile_door(c):
    """Furnace door plate: thick riveted brass with three heat slits that leak core light."""
    paint_plate(c, BRASS, base=4, seams=(), rivet_step=4, scratch=5)
    for y0 in (4, 8, 12):
        for x in range(2, c.w - 2):
            col = CORE[2] if (x + y0) % 3 else CORE[3]
            c.set(x, y0, col, glow=col)
            c.set(x, y0 + 1, BRASS[1])
    c.soot("top", 4, 0.5)


def tile_hammer(c):
    c.fill_dither(IRON, 2, p=0.35)
    c.bevel(IRON)
    for _ in range(14):                              # dents
        x, y = c.r.randrange(1, c.w - 1), c.r.randrange(1, c.h - 1)
        c.set(x, y, IRON[1])
        c.set(x + 1, y + 1, IRON[4])
    c.scratches(IRON, 10)


def tile_hammer_face(c):
    cx, cy = (c.w - 1) / 2, (c.h - 1) / 2
    for y in range(c.h):
        for x in range(c.w):
            d = max(abs(x - cx), abs(y - cy)) / (c.w / 2)
            if d > 0.82:
                col = BRASS[3] if (x + y) % 2 else BRASS[4]
                c.set(x, y, col)
            elif d > 0.68:
                col = CORE[2]
                c.set(x, y, col, glow=CORE[1])       # heat ring from a thousand strikes
            else:
                k = 3 if c.r.random() > 0.3 else 2
                c.set(x, y, IRON[k] if d < 0.6 else IRON[1])
    for _ in range(10):
        x, y = c.r.randrange(4, 12), c.r.randrange(4, 12)
        c.set(x, y, IRON[5])


def tile_muzzle(c):
    cx, cy = (c.w - 1) / 2, (c.h - 1) / 2
    for y in range(c.h):
        for x in range(c.w):
            d = math.hypot(x - cx, y - cy) / (c.w / 2)
            a = math.atan2(y - cy, x - cx)
            if d > 0.9:
                c.set(x, y, BRASS[3 if (x + y) % 2 else 2])
            elif d > 0.72:
                c.set(x, y, BRASS[5] if a < -1 else BRASS[3])
            else:
                s = 0.5 + 0.5 * math.sin(a * 2 + d * 10)
                k = max(0, min(4, int((1 - d) * 4 + s * 1.4)))
                c.set(x, y, WIND[k], glow=WIND[k])


def tile_barrel(c):
    shade = [1, 2, 3, 4, 3, 2, 1, 1]
    for y in range(c.h):
        for x in range(c.w):
            k = shade[y * 8 // c.h]
            c.set(x, y, IRON[min(6, k + (1 if c.r.random() < 0.12 else 0))])
    for x0 in (3, 10):
        for y in range(c.h):
            c.set(x0, y, BRASS[min(6, shade[y * 8 // c.h] + 2)])
    c.soot("left", 5, 0.6)


def tile_gauge(c):
    cx, cy = (c.w - 1) / 2, (c.h - 1) / 2
    for y in range(c.h):
        for x in range(c.w):
            d = math.hypot(x - cx, y - cy)
            c.set(x, y, BRASS[4] if d > c.w / 2 - 1.3 else (232, 226, 204))
    for k in range(3):
        c.set(int(cx) + k, int(cy) - k, (200, 20, 20))   # needle buried in the red
    c.set(int(cx), int(cy), IRON[0])


def tile_claw(c):
    for y in range(c.h):
        for x in range(c.w):
            c.set(x, y, lerp(IRON[4], IRON[1], y / max(1, c.h - 1)) if x % 3 else IRON[5])


def tile_helm(c):
    c.fill_dither(IRON, 2, p=0.3)
    for y in (4, 10):
        c.seam_h(y, IRON)
    c.bevel(IRON)
    for x in range(2, c.w - 2, 4):
        c.rivet(x, 1, BRASS)
    c.scratches(IRON, 6)


SOV_TILES = [
    ("armor", 32, 32, tile_armor), ("armor_small", 32, 16, tile_armor_small), ("brass", 32, 32, tile_brass), ("copper", 32, 32, tile_copper), ("iron", 32, 32, tile_iron),
    ("gear_big", 32, 32, tile_gear_big), ("brass_worn", 32, 16, tile_brass_worn), ("verdi", 32, 16, tile_verdi),
    ("stack", 16, 32, tile_stack), ("helm", 16, 16, tile_helm), ("joint", 16, 16, tile_joint),
    ("gear_small", 16, 16, tile_gear_small), ("grate", 16, 16, tile_grate), ("core", 16, 16, tile_core),
    ("vent", 16, 16, tile_vent), ("door", 16, 16, tile_door), ("hammer", 16, 16, tile_hammer),
    ("hammer_face", 16, 16, tile_hammer_face), ("muzzle", 16, 16, tile_muzzle), ("barrel", 16, 16, tile_barrel),
    ("dark", 16, 16, tile_dark), ("pipe", 8, 16, tile_pipe), ("rod", 4, 16, tile_rod), ("eye", 8, 8, tile_eye),
    ("eye_ring", 8, 8, tile_eye_ring), ("stack_top", 8, 8, tile_stack_top), ("gauge", 8, 8, tile_gauge),
    ("claw", 8, 8, tile_claw),
]
# the overdrive variant only recolours what glows
SOV_OVERDRIVE = {"core": lambda c: core_tile(c, CORE_RED), "eye": lambda c: eye_tile(c, EYE)}


def tile_drone_body(c):
    paint_plate(c, BRASS, base=3, seams=(7,), rivet_step=4, scratch=3)


DRONE_TILES = [
    ("body", 16, 16, tile_drone_body), ("gear_small", 16, 16, tile_gear_small), ("copper", 16, 8, lambda c: paint_plate(c, COPPER, 3, seams=(), rivet_step=5, scratch=2)),
    ("eye", 8, 8, tile_eye), ("dark", 8, 8, tile_dark), ("rod", 4, 8, tile_rod), ("vent", 8, 8, tile_vent), ("claw", 8, 8, tile_claw),
]


# ============================================================================================ model builder
class Model:
    def __init__(self, name, tex, tiles, seed):
        self.name, self.tex, self.tiles_def = name, tex, tiles
        self.bones, self.cubes = [], []
        self.tiles = {}
        self.rnd = random.Random(seed)
        self.anims = {}

    def bone(self, name, parent, pivot, rotation=None):
        self.bones.append(dict(name=name, parent=parent, pivot=[float(v) for v in pivot], rotation=rotation))

    def box(self, bone, x0, y0, z0, x1, y1, z1, mat, rot=None, pivot=None, **faces):
        """A cube from (x0,y0,z0) to (x1,y1,z1). mat = material for every face; override with north=/south=/east=/west=/up=/down=,
        or sides= (east+west), use None to leave a face out (invisible)."""
        f = {d: mat for d in ("north", "south", "east", "west", "up", "down")}
        if "sides" in faces:
            f["east"] = f["west"] = faces.pop("sides")
        f.update(faces)
        self.cubes.append(dict(bone=bone, origin=[x0, y0, z0], size=[x1 - x0, y1 - y0, z1 - z0], faces=f,
                               rotation=rot, pivot=pivot or [(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2]))

    def cbox(self, bone, cx, y0, cz, w, h, d, mat, **kw):
        self.box(bone, cx - w / 2, y0, cz - d / 2, cx + w / 2, y0 + h, cz + d / 2, mat, **kw)

    def disc(self, bone, cx, cy, cz, axis, dia, mat, thick=1):
        """A flat gear/disc: only its two big faces are drawn (the cut-out texture gives it its shape)."""
        h = dia / 2
        if axis == "x":
            self.box(bone, cx - thick / 2, cy - h, cz - h, cx + thick / 2, cy + h, cz + h, None, east=mat, west=mat)
        elif axis == "y":
            self.box(bone, cx - h, cy - thick / 2, cz - h, cx + h, cy + thick / 2, cz + h, None, up=mat, down=mat)
        else:
            self.box(bone, cx - h, cy - h, cz - thick / 2, cx + h, cy + h, cz + thick / 2, None, north=mat, south=mat)

    # ---------------------------------------------------------------------------------- texture
    def build_texture(self, overrides=None):
        img = np.zeros((self.tex, self.tex, 4), np.uint8)
        glow = np.zeros((self.tex, self.tex, 4), np.uint8)
        x = y = shelf = 0
        defs = sorted(self.tiles_def, key=lambda t: (-t[2], -t[1]))
        for i, (name, w, h, painter) in enumerate(defs):
            if x + w > self.tex:
                x, y, shelf = 0, y + shelf, 0
            assert y + h <= self.tex, f"{self.name}: atlas full at {name}"
            c = Canvas(w, h, zlib.crc32(name.encode()) & 0xffff)
            (overrides or {}).get(name, painter)(c)
            img[y:y + h, x:x + w] = c.px
            glow[y:y + h, x:x + w] = c.glow
            self.tiles[name] = (x, y, w, h)
            x += w
            shelf = max(shelf, h)
        return Image.fromarray(img, "RGBA"), Image.fromarray(glow, "RGBA")

    FIT = {"gear_big", "gear_small", "core", "eye", "eye_ring", "grate", "muzzle", "hammer_face", "gauge", "stack_top", "vent", "door"}

    def assign_uvs(self):
        for ci, c in enumerate(self.cubes):
            w, h, d = c["size"]
            dims = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}
            c["uv"] = {}
            r = random.Random(ci * 31 + 7)
            for face, mat in c["faces"].items():
                if mat is None:
                    continue
                tx, ty, tw, th = self.tiles[mat]
                fw, fh = (max(1, round(v)) for v in dims[face])
                if mat in self.FIT:
                    c["uv"][face] = ([tx, ty], [tw, th])
                elif fw <= tw and fh <= th:
                    c["uv"][face] = ([tx + r.randint(0, tw - fw), ty + r.randint(0, th - fh)], [fw, fh])
                else:
                    c["uv"][face] = ([tx, ty], [min(fw, tw), min(fh, th)])

    # ---------------------------------------------------------------------------------- writers
    def geo_json(self, bounds):
        bones = []
        for b in self.bones:
            bj = {"name": b["name"], "pivot": b["pivot"]}
            if b["rotation"]:
                bj["rotation"] = b["rotation"]
            if b["parent"]:
                bj["parent"] = b["parent"]
            cubes = []
            for c in self.cubes:
                if c["bone"] != b["name"]:
                    continue
                cj = {"origin": [round(v, 3) for v in c["origin"]], "size": [round(v, 3) for v in c["size"]],
                      "uv": {f: {"uv": uv, "uv_size": sz} for f, (uv, sz) in c["uv"].items()}}
                if c["rotation"]:
                    cj["pivot"] = c["pivot"]
                    cj["rotation"] = c["rotation"]
                cubes.append(cj)
            if cubes:
                bj["cubes"] = cubes
            bones.append(bj)
        return {"format_version": "1.12.0", "minecraft:geometry": [{
            "description": {"identifier": f"geometry.{self.name}", "texture_width": self.tex, "texture_height": self.tex,
                            "visible_bounds_width": bounds[0], "visible_bounds_height": bounds[1], "visible_bounds_offset": [0, bounds[1] / 2, 0]},
            "bones": bones}]}

    def anim_json(self):
        return {"format_version": "1.8.0", "animations": self.anims, "geckolib_format_version": 2}

    def bbmodel(self, png_bytes):
        """A Blockbench project (GeckoLib 'animated_entity_model', per-face UV) with the same bones, cubes, texture and animations."""
        uid = lambda: str(uuidlib.UUID(int=self.rnd.getrandbits(128)))
        swap = {"east": "west", "west": "east"}
        elements, el_by_bone = [], {}
        for c in self.cubes:
            ox, oy, oz = c["origin"]
            sx, sy, sz = c["size"]
            faces = {}
            for f in ("north", "east", "south", "west", "up", "down"):
                src = swap.get(f, f)
                if src in c["uv"]:
                    (u, v), (w, h) = c["uv"][src]
                    faces[f] = {"uv": [u, v, u + w, v + h], "texture": 0}
                else:
                    faces[f] = {"uv": [0, 0, 0, 0], "texture": None}
            e = {"name": next((m for m in c["faces"].values() if m), "cube"), "box_uv": False, "rescale": False, "locked": False,
                 "render_order": "default", "from": [-(ox + sx), oy, oz], "to": [-ox, oy + sy, oz + sz], "autouv": 0, "color": 0,
                 "origin": [-c["pivot"][0], c["pivot"][1], c["pivot"][2]], "faces": faces, "type": "cube", "uuid": uid()}
            if c["rotation"]:
                e["rotation"] = [-c["rotation"][0], -c["rotation"][1], c["rotation"][2]]
            elements.append(e)
            el_by_bone.setdefault(c["bone"], []).append(e["uuid"])
        group_uuid = {b["name"]: uid() for b in self.bones}

        def group(b):
            children = list(el_by_bone.get(b["name"], []))
            for ch in self.bones:
                if ch["parent"] == b["name"]:
                    children.append(group(ch))
            r = b["rotation"] or [0, 0, 0]
            return {"name": b["name"], "origin": [-b["pivot"][0], b["pivot"][1], b["pivot"][2]], "color": 0,
                    "rotation": [-r[0], -r[1], r[2]], "uuid": group_uuid[b["name"]], "export": True, "isOpen": False,
                    "locked": False, "visibility": True, "autouv": 0, "children": children}

        animations = []
        for name, a in self.anims.items():
            animators = {}
            for bname, chans in a["bones"].items():
                kfs = []
                for ch, frames in chans.items():
                    for t, v in frames.items():
                        vec = v["vector"] if isinstance(v, dict) else v
                        kfs.append({"channel": ch, "data_points": [{"x": vec[0], "y": vec[1], "z": vec[2]}], "uuid": uid(),
                                    "time": float(t), "color": -1, "interpolation": "linear"})
                animators[group_uuid[bname]] = {"name": bname, "type": "bone", "keyframes": kfs}
            loop = a.get("loop", False)
            animations.append({"uuid": uid(), "name": name, "loop": "loop" if loop is True else ("hold" if loop else "once"),
                               "override": False, "length": a["animation_length"], "snapping": 20, "selected": False,
                               "anim_time_update": "", "blend_weight": "", "start_delay": "", "loop_delay": "", "animators": animators})
        return {
            "meta": {"format_version": "4.10", "model_format": "animated_entity_model", "box_uv": False},
            "name": self.name, "model_identifier": "", "modded_entity_version": "Fabric 1.17+",
            "geometry_name": self.name, "visible_box": [7, 7, 3], "variable_placeholders": "",
            "variable_placeholder_buttons": [], "timeline_setups": [], "unhandled_root_fields": {},
            "resolution": {"width": self.tex, "height": self.tex},
            "elements": elements, "outliner": [group(b) for b in self.bones if b["parent"] is None],
            "textures": [{"path": "", "name": f"{self.name}.png", "folder": "entity", "namespace": "trialsreforged",
                          "id": "0", "width": self.tex, "height": self.tex, "uv_width": self.tex, "uv_height": self.tex,
                          "particle": False, "render_mode": "default", "render_sides": "auto", "frame_time": 1,
                          "frame_order_type": "loop", "frame_order": "", "frame_interpolate": False, "visible": True,
                          "internal": True, "saved": True, "uuid": uid(),
                          "relative_path": f"../src/main/resources/assets/trialsreforged/textures/entity/{self.name}.png",
                          "source": "data:image/png;base64," + base64.b64encode(png_bytes).decode()}],
            "animations": animations,
        }


# ============================================================================================ animation helpers
def kf(frames, ease=None):
    """[(t, [x,y,z]), ...] -> GeckoLib keyframe dict. ease: an easing name applied to every frame after the first."""
    out = {}
    for i, fr in enumerate(frames):
        t, v = fr[0], fr[1]
        e = fr[2] if len(fr) > 2 else ease
        out[f"{t:.4f}"] = {"vector": v, "easing": e} if (e and i > 0) else v
    return out


def anim(length, loop=False, hold=False, **bones):
    """bones: name=dict(rotation=[...], position=[...], scale=[...]) with keyframe lists."""
    a = {"animation_length": length, "bones": {}}
    for b, chans in bones.items():
        a["bones"][b] = {}
        for ch, frames in chans.items():
            ease = None
            if isinstance(frames, tuple):
                frames, ease = frames
            a["bones"][b][ch] = kf(frames, ease)
    if loop:
        a["loop"] = True
    elif hold:
        a["loop"] = "hold_on_last_frame"
    return a


def spin(length, deg_per_s, axis, steps=None):
    steps = steps or max(2, int(length * 4) + 1)
    out = []
    for k in range(steps):
        t = length * k / (steps - 1)
        v = [0, 0, 0]
        v[axis] = deg_per_s * t
        out.append((t, v))
    return out


R, P, S = "rotation", "position", "scale"
SINE = "easeinoutsine"


# ============================================================================================ the Trial Sovereign
def build_sovereign():
    m = Model("trial_sovereign", 128, SOV_TILES, 7)
    b, box, cbox, disc = m.bone, m.box, m.cbox, m.disc

    b("root", None, [0, 0, 0])
    b("hips", "root", [0, 37, 0])
    box("hips", -9, 32, -6, 9, 40, 6, "armor")
    box("hips", -8, 32, -7.5, 8, 39, -6, "armor_small")                      # hip guard
    box("hips", -3, 29, -7, 3, 33, -5, "brass")                              # cod plate
    for sx in (1, -1):
        disc("hips", sx * 9.6, 36, 0, "x", 10, "gear_small")                 # hip gears

    # ---------------------------------------------------------------- legs: heavy, armored, a piston on every shin
    for side, sx in (("left", 1), ("right", -1)):
        cx = sx * 9
        th, sh, ft, pl, ps = f"thigh_{side}", f"shin_{side}", f"foot_{side}", f"thigh_plate_{side}", f"piston_{side}"
        b(th, "hips", [cx, 37, 0])
        cbox(th, cx, 24, 0, 7, 13, 8, "joint")
        cbox(th, cx, 26, 4.5, 3, 8, 3, "pipe", up="rod")                    # back piston housing
        b(pl, th, [cx, 37, 0])                                               # armor that comes off in phase 2
        box(pl, cx - 4.5, 25, -6, cx + 4.5, 36, -4, "armor", down="dark")
        box(pl, cx + sx * 3.5 - (1.5 if sx < 0 else 0), 26, -4, cx + sx * 3.5 + (1.5 if sx > 0 else 0), 36, 4, "copper")

        b(sh, th, [cx, 25, -1])
        cbox(sh, cx, 20, -1.5, 9, 7, 9, "armor_small", up="brass")          # knee cap
        cbox(sh, cx, 20.5, -6.5, 4, 4, 2, "claw")                           # knee spike
        cbox(sh, cx, 6, 0, 8, 15, 8, "copper")
        box(sh, cx - 4.5, 8, -5.5, cx + 4.5, 20, -4, "verdi", down="dark")  # shin guard
        cbox(sh, cx, 8, 5.5, 3, 8, 3, "pipe")                              # piston housing
        b(ps, sh, [cx, 16, 5.5])
        cbox(ps, cx, 15, 5.5, 2, 10, 2, "rod")                             # piston rod (pumps while walking)

        b(ft, sh, [cx, 6, -1])
        cbox(ft, cx, 3, -1, 6, 5, 6, "joint")                              # ankle
        box(ft, cx - 6, 0, -11, cx + 6, 4, 6, "iron", up="brass_worn")
        box(ft, cx - 5, 4, -10, cx + 5, 5, -1, "brass")
        for k in (-4, 0, 4):
            box(ft, cx + k - 1.5, 0, -15, cx + k + 1.5, 3, -11, "claw")    # toes
        box(ft, cx - 2, 0, 6, cx + 2, 3, 9, "claw")                        # heel spur

    # ---------------------------------------------------------------- torso: a boiler with a caged furnace heart
    b("torso", "hips", [0, 41, 0])
    box("torso", -8, 40, -6, 8, 46, 6, "joint")                             # waist frame
    b("waist_gear", "torso", [0, 43.5, 0])
    disc("waist_gear", 0, 43.5, 0, "y", 22, "gear_big")
    box("torso", -13, 46, -9, 13, 66, 9, "armor", north="dark", up="iron", down="iron")
    box("torso", -13.5, 62, -10.5, 13.5, 66.5, -9, "armor_small")          # chest frame: top band
    box("torso", -13.5, 45.5, -10.5, 13.5, 49, -9, "brass")                # bottom band
    for sx in (1, -1):
        box("torso", sx * 8 if sx > 0 else -13.5, 49, -10.5, 13.5 if sx > 0 else -8, 62, -9, "brass_worn")  # side columns
    box("torso", 9, 56, -11, 12, 59, -10.5, None, north="gauge")             # pressure gauge, needle in the red
    for sx in (1, -1):
        box("torso", sx * 13 - (1.5 if sx < 0 else 0), 49, 1, sx * 13 + (1.5 if sx > 0 else 0), 64, 4, "pipe")  # feed pipes
    box("torso", -15, 64, -7, 15, 68, 8, "iron", up="brass")                # shoulder yoke
    b("core", "torso", [0, 55.5, -7.5])
    box("core", -6, 49.5, -9.8, 6, 61.5, -6, "core")                       # the furnace core (weak point)
    for side, sx in (("left", 1), ("right", -1)):                           # its cage: two barred doors, hinged at the outer edge
        d = f"door_{side}"
        b(d, "torso", [sx * 8, 55.5, -11])
        box(d, 0 if sx > 0 else -8, 49, -11.6, 8 if sx > 0 else 0, 62, -10.4, "brass", north="grate", south="grate", up="brass", down="brass")
        box(d, (7 if sx > 0 else -8), 49, -12.2, (8 if sx > 0 else -7), 62, -10.2, "brass_worn")   # hinge post

    # back: three smokestacks, the vent bank (weak point) and its flaps
    box("torso", -9, 46, 9, 9, 58, 11, "iron")
    box("torso", -7, 47, 11, 7, 57, 11.5, None, south="vent")
    for side, sx in (("left", 1), ("right", -1)):
        f = f"vent_flap_{side}"
        b(f, "torso", [sx * 7, 52, 12])
        box(f, 0 if sx > 0 else -7, 47, 11.5, 7 if sx > 0 else 0, 57, 12.6, "copper", north="dark")
    b("back_plate", "torso", [0, 62, 10])
    box("back_plate", -12, 58.5, 9, 12, 66, 11.5, "brass")
    for name, x, top, tilt in (("stack_left", 8, 80, -7), ("stack_center", 0, 86, 0), ("stack_right", -8, 80, 7)):
        rot = [0, 0, tilt] if tilt else None
        piv = [x, 56, 11]
        box("torso", x - 2.5, 56, 8.5, x + 2.5, top, 13.5, "stack", rot=rot, pivot=piv, up="stack_top", down="dark")
        for yb in (top - 9, top - 18):
            box("torso", x - 3, yb, 8, x + 3, yb + 1.5, 14, "brass", rot=rot, pivot=piv)
        cap = f"cap_{name}"
        b(cap, "torso", [x, top, 11], rotation=rot)
        box(cap, x - 3.5, top, 7.5, x + 3.5, top + 2, 14.5, "brass", up="stack_top")

    # head: low between the shoulders, one furious eye
    b("neck", "torso", [0, 65, -4])
    box("neck", -4, 63, -7, 4, 67, 1, "joint")
    b("head", "neck", [0, 68, -6])
    box("head", -7, 63, -14, 7, 74, -2, "helm")
    box("head", -4.5, 63.5, -14.6, 4.5, 72.5, -14, None, north="eye_ring")  # brass socket
    box("head", -3.5, 64.5, -15.2, 3.5, 71.5, -14.6, "eye")                # the eye (red, always glowing)
    for sx in (1, -1):                                                      # V-shaped brow plates: it always looks angry
        box("head", min(0, sx * 8), 71, -15.5, max(0, sx * 8), 74, -5, "armor_small", rot=[0, 0, sx * 16], pivot=[0, 72, -10])
        box("head", sx * 7 - (2 if sx < 0 else 0), 62, -13, sx * 7 + (2 if sx > 0 else 0), 71, -3, "copper")   # cheek plates
        box("head", sx * 4.5 - 0.75, 73, -6, sx * 4.5 + 0.75, 80, -4.5, "pipe", rot=[-18, 0, sx * 14], pivot=[sx * 4.5, 73, -5])
    box("head", -5, 61.5, -14.4, 5, 64, -12, None, north="grate", up="dark")  # rebreather grille
    box("head", -1, 74, -12, 1, 77.5, -2, "verdi")                          # crest

    # ---------------------------------------------------------------- arms: piston hammer (right), wind-charge cannon (left)
    for side, sx in (("left", 1), ("right", -1)):
        cx = sx * 18.5
        pa, shd, arm, fore = f"pauldron_{side}", f"shoulder_{side}", f"arm_{side}", f"forearm_{side}"
        b(pa, "torso", [sx * 15, 66, 0])
        rot, piv = [0, 0, -sx * 16], [sx * 15, 66, 0]
        box(pa, min(sx * 12, sx * 27), 63, -8, max(sx * 12, sx * 27), 69, 8, "armor", rot=rot, pivot=piv)
        box(pa, min(sx * 14, sx * 28.5), 58.5, -7, max(sx * 14, sx * 28.5), 63.5, 7, "copper", rot=rot, pivot=piv)
        box(pa, min(sx * 17, sx * 28), 54.5, -6, max(sx * 17, sx * 28), 59, 6, "armor_small", rot=rot, pivot=piv)
        for k, (zz, hh) in enumerate(((-4, 5), (2, 7))):                    # spikes
            box(pa, min(sx * 18, sx * 20), 68.5, zz - 1, max(sx * 18, sx * 20), 68.5 + hh, zz + 1, "claw", rot=[0, 0, -sx * 34], pivot=[sx * 19, 68.5, zz])

        b(shd, "torso", [cx, 60, 0])
        cbox(shd, cx, 54, 0, 9, 9, 10, "joint")
        b(f"shoulder_gear_{side}", shd, [cx + sx * 5, 58, 0])
        disc(f"shoulder_gear_{side}", cx + sx * 5, 58, 0, "x", 13, "gear_big")

        b(arm, shd, [cx, 57, 0])
        cbox(arm, cx, 44, 0, 7, 13, 8, "joint")
        box(arm, cx + sx * 3.5 - (1.5 if sx < 0 else 0), 45, -3, cx + sx * 3.5 + (1.5 if sx > 0 else 0), 56, 3, "copper")
        cbox(arm, cx, 46, -5, 3, 9, 3, "pipe", up="rod")

        b(fore, arm, [cx, 45, -1])
        cbox(fore, cx, 40.5, -1, 8, 6, 8, "brass")                          # elbow
        if side == "right":
            cbox(fore, cx, 32, -0.5, 9, 9, 9, "copper")                      # forearm
            cbox(fore, cx, 22, -0.5, 11, 11, 11, "brass", sides="brass_worn")   # hammer cylinder
            for yb in (24, 30):
                cbox(fore, cx, yb, -0.5, 12, 1.5, 12, "iron")
            b("hammer_ram", fore, [cx, 22, -0.5])
            cbox("hammer_ram", cx, 15, -0.5, 4, 8, 4, "rod")
            cbox("hammer_ram", cx, 5, -0.5, 16, 11, 16, "hammer", down="hammer_face")
            for yb in (7, 13):
                cbox("hammer_ram", cx, yb, -0.5, 16.8, 1.2, 16.8, "brass")
            for k in (-1, 1):
                cbox("hammer_ram", cx + k * 5, 15.8, -0.5, 2, 1.5, 12, "claw")
        else:
            cbox(fore, cx, 33, 0, 10, 9, 10, "copper")                       # cannon breech
            box(fore, cx - 3.5, 34, -21, cx + 3.5, 41, -5, "barrel", north="muzzle", south="dark")
            for zb in (-19, -12):
                box(fore, cx - 4.2, 33.3, zb, cx + 4.2, 41.7, zb + 2, "brass", north="brass", south="brass")
            for k in (-2, 0, 2):
                box(fore, cx + k - 0.5, 41, -17, cx + k + 0.5, 42.6, -7, "iron")   # cooling fins
            b("cannon_drum", fore, [cx + sx * 5.5, 37, 0])
            disc("cannon_drum", cx + sx * 5.5, 37, 0, "x", 11, "gear_small")

    sovereign_anims(m)
    return m


def machinery(m, length, gear_speed, puff, core_pulse, eye=None):
    """Always-running moving parts on their own controller: gears, smokestack caps, the furnace core."""
    bones = {}
    for g, axis, mul in (("waist_gear", 1, 1.0), ("shoulder_gear_left", 0, -1.3), ("shoulder_gear_right", 0, 1.3),
                         ("cannon_drum", 0, 2.0)):
        bones[g] = {R: spin(length, gear_speed * mul, axis)}
    for i, cap in enumerate(("cap_stack_left", "cap_stack_center", "cap_stack_right")):
        off = i * length / 3
        one = [1.0, 1.0, 1.0]
        bones[cap] = {S: [(0, one), (off, one), (off + length / 6, [1.0 + puff * 0.3, 1.0 + puff, 1.0 + puff * 0.3]), (off + length / 3, one), (length, one)]}
    bones["core"] = {S: ([(0, [1, 1, 1]), (length / 2, [1 + core_pulse, 1 + core_pulse, 1 + core_pulse]), (length, [1, 1, 1])], SINE)}
    return anim(length, loop=True, **bones)


def sovereign_anims(m):
    A = m.anims
    A["machinery"] = machinery(m, 2.0, 120, 0.25, 0.04)
    A["machinery_overdrive"] = machinery(m, 1.0, 420, 0.5, 0.12)
    A["machinery_death"] = anim(4.0, hold=True,
                                core={S: [(0, [1, 1, 1]), (1.5, [1.25, 1.25, 1.25]), (2.6, [1.6, 1.6, 1.6]), (2.9, [0.2, 0.2, 0.2]), (4, [0.2, 0.2, 0.2])]},
                                waist_gear={R: [(0, [0, 0, 0]), (2.5, [0, 240, 0], "easeoutcubic"), (4, [0, 250, 0])]})

    def legs(lt, ls, lf, rt, rs, rf, pis=None):
        out = {"thigh_left": {R: lt}, "shin_left": {R: ls}, "foot_left": {R: lf},
               "thigh_right": {R: rt}, "shin_right": {R: rs}, "foot_right": {R: rf}}
        if pis:
            out["piston_left"] = {P: pis[0]}
            out["piston_right"] = {P: pis[1]}
        return out

    def arms(la, lf, ra, rf, ram=None):
        out = {"arm_left": {R: la}, "forearm_left": {R: lf}, "arm_right": {R: ra}, "forearm_right": {R: rf}}
        if ram:
            out["hammer_ram"] = {P: ram}
        return out

    still = lambda v=(0, 0, 0): [(0, list(v))]
    rest_arms = arms(still((0, 0, -4)), still((-25, 0, 0)), still((0, 0, 4)), still((-8, 0, 0)))

    A["idle"] = anim(3.0, loop=True,
                     hips={P: ([(0, [0, 0, 0]), (1.5, [0, -0.8, 0]), (3, [0, 0, 0])], SINE)},
                     torso={R: ([(0, [4, 0, 0]), (1.5, [7, 0, 0]), (3, [4, 0, 0])], SINE)},
                     neck={R: ([(0, [0, 0, 0]), (1.5, [-4, 0, 0]), (3, [0, 0, 0])], SINE)},
                     door_left={R: still()}, door_right={R: still()}, vent_flap_left={R: still()}, vent_flap_right={R: still()},
                     **legs(still((-4, 0, 0)), still((8, 0, 0)), still((-4, 0, 0)), still((-4, 0, 0)), still((8, 0, 0)), still((-4, 0, 0))),
                     **arms([(0, [0, 0, -4]), (1.5, [4, 0, -6]), (3, [0, 0, -4])], still((-25, 0, 0)),
                            [(0, [0, 0, 4]), (1.5, [4, 0, 6]), (3, [0, 0, 4])], still((-8, 0, 0)),
                            ram=[(0, [0, 0, 0]), (1.5, [0, 1, 0]), (3, [0, 0, 0])]))

    L = 1.6   # one heavy stride cycle (two stomps)
    A["walk"] = anim(L, loop=True,
                     hips={P: [(0, [0, -1.5, 0]), (L * .25, [0, 0.5, 0]), (L * .5, [0, -1.5, 0]), (L * .75, [0, 0.5, 0]), (L, [0, -1.5, 0])],
                           R: [(0, [0, 0, 3]), (L * .5, [0, 0, -3]), (L, [0, 0, 3])]},
                     torso={R: ([(0, [8, -6, 0]), (L * .5, [8, 6, 0]), (L, [8, -6, 0])], SINE)},
                     neck={R: still((-6, 0, 0))},
                     door_left={R: still()}, door_right={R: still()}, vent_flap_left={R: still()}, vent_flap_right={R: still()},
                     **legs([(0, [-28, 0, 0]), (L * .5, [22, 0, 0]), (L, [-28, 0, 0])],
                            [(0, [20, 0, 0]), (L * .25, [8, 0, 0]), (L * .5, [12, 0, 0]), (L * .75, [42, 0, 0]), (L, [20, 0, 0])],
                            [(0, [8, 0, 0]), (L * .5, [-12, 0, 0]), (L, [8, 0, 0])],
                            [(0, [22, 0, 0]), (L * .5, [-28, 0, 0]), (L, [22, 0, 0])],
                            [(0, [12, 0, 0]), (L * .25, [42, 0, 0]), (L * .5, [20, 0, 0]), (L * .75, [8, 0, 0]), (L, [12, 0, 0])],
                            [(0, [-12, 0, 0]), (L * .5, [8, 0, 0]), (L, [-12, 0, 0])],
                            pis=([(0, [0, -3, 0]), (L * .5, [0, 1, 0]), (L, [0, -3, 0])], [(0, [0, 1, 0]), (L * .5, [0, -3, 0]), (L, [0, 1, 0])])),
                     **arms([(0, [16, 0, -4]), (L * .5, [-12, 0, -4]), (L, [16, 0, -4])], still((-25, 0, 0)),
                            [(0, [-10, 0, 4]), (L * .5, [12, 0, 4]), (L, [-10, 0, 4])], still((-8, 0, 0))))

    A["awaken"] = anim(3.0, hold=True,
                       hips={P: [(0, [0, -12, 0]), (1.8, [0, -10, 0]), (2.4, [0, 1, 0], "easeoutback"), (3, [0, 0, 0])]},
                       torso={R: [(0, [45, 0, 0]), (1.6, [38, 0, 0]), (2.4, [-14, 0, 0], "easeoutcubic"), (3, [4, 0, 0])]},
                       neck={R: [(0, [35, 0, 0]), (2.2, [30, 0, 0]), (2.6, [-28, 0, 0]), (3, [0, 0, 0])]},
                       **legs(still((-50, 0, 0)), still((95, 0, 0)), still((-45, 0, 0)), still((-50, 0, 0)), still((95, 0, 0)), still((-45, 0, 0))),
                       **arms([(0, [30, 0, -4]), (2.3, [30, 0, -4]), (2.7, [-40, 0, -50]), (3, [0, 0, -4])], still((-25, 0, 0)),
                              [(0, [30, 0, 4]), (2.3, [30, 0, 4]), (2.7, [-40, 0, 50]), (3, [0, 0, 4])], still((-8, 0, 0))))

    # hammer: raise the piston hammer high (pistons hiss), then drive it into the floor
    A["hammer_tell"] = anim(1.1, hold=True,
                            torso={R: [(0, [4, 0, 0]), (1.1, [-12, 28, 0], "easeoutcubic")]},
                            **arms(still((0, 0, -4)), still((-25, 0, 0)),
                                   [(0, [0, 0, 4]), (1.1, [-170, 20, 18], "easeoutcubic")], [(0, [-8, 0, 0]), (1.1, [-40, 0, 0])],
                                   ram=[(0, [0, 0, 0]), (0.8, [0, 5, 0]), (1.1, [0, 5, 0])]))
    A["hammer"] = anim(0.9, hold=True,
                       torso={R: [(0, [-12, 28, 0]), (0.12, [26, 6, 0], "easeincubic"), (0.9, [14, 4, 0])]},
                       hips={P: [(0, [0, 0, 0]), (0.12, [0, -3, 0]), (0.9, [0, -1.5, 0])]},
                       **arms(still((0, 0, -4)), still((-25, 0, 0)),
                              [(0, [-170, 20, 18]), (0.12, [-62, 5, 6], "easeincubic"), (0.9, [-55, 0, 4])], [(0, [-40, 0, 0]), (0.12, [-10, 0, 0]), (0.9, [-12, 0, 0])],
                              ram=[(0, [0, 5, 0]), (0.12, [0, -6, 0], "easeincubic"), (0.4, [0, 0, 0])]))

    # cannon: brace, level the barrel, the drum spins up; then the recoil of each shot
    A["cannon_tell"] = anim(1.0, hold=True,
                            torso={R: [(0, [4, 0, 0]), (1, [2, -22, 0], "easeoutcubic")]},
                            **legs(still((-4, 0, 0)), still((8, 0, 0)), still((-4, 0, 0)), [(0, [-4, 0, 0]), (1, [-20, 0, 0])], [(0, [8, 0, 0]), (1, [26, 0, 0])], still((-6, 0, 0))),
                            **arms([(0, [0, 0, -4]), (1, [-28, -12, -6], "easeoutcubic")], [(0, [-25, 0, 0]), (1, [-2, 0, 0])],
                                   still((0, 0, 4)), still((-8, 0, 0))))
    A["cannon"] = anim(0.3, loop=True,
                       torso={R: [(0, [2, -22, 0]), (0.06, [-3, -20, 0]), (0.3, [2, -22, 0])]},
                       **arms([(0, [-28, -12, -6]), (0.06, [-14, -12, -6]), (0.3, [-28, -12, -6])], [(0, [-2, 0, 0]), (0.06, [-12, 0, 0]), (0.3, [-2, 0, 0])],
                              still((0, 0, 4)), still((-8, 0, 0))))

    A["summon"] = anim(2.0, hold=True,
                       torso={R: [(0, [4, 0, 0]), (0.8, [-14, 0, 0]), (2, [4, 0, 0])]},
                       neck={R: [(0, [0, 0, 0]), (0.8, [-30, 0, 0]), (2, [0, 0, 0])]},
                       vent_flap_left={R: [(0, [0, 0, 0]), (0.6, [0, -95, 0]), (1.6, [0, -95, 0]), (2, [0, 0, 0])]},
                       vent_flap_right={R: [(0, [0, 0, 0]), (0.6, [0, 95, 0]), (1.6, [0, 95, 0]), (2, [0, 0, 0])]},
                       **arms([(0, [0, 0, -4]), (0.8, [-30, 0, -60]), (2, [0, 0, -4])], still((-25, 0, 0)),
                              [(0, [0, 0, 4]), (0.8, [-30, 0, 60]), (2, [0, 0, 4])], still((-8, 0, 0))))

    # steam vortex: plant the feet, open every vent and inhale
    A["vortex_tell"] = anim(1.7, hold=True,
                            torso={R: [(0, [4, 0, 0]), (1.7, [16, 0, 0])]},
                            neck={R: [(0, [0, 0, 0]), (1.7, [-18, 0, 0])]},
                            vent_flap_left={R: [(0, [0, 0, 0]), (0.5, [0, -100, 0])]}, vent_flap_right={R: [(0, [0, 0, 0]), (0.5, [0, 100, 0])]},
                            **legs(still((-4, 0, 0)), still((8, 0, 0)), still((-4, 0, 0)), still((-4, 0, 0)), still((8, 0, 0)), still((-4, 0, 0))),
                            **arms([(0, [0, 0, -4]), (1.7, [-60, 30, -40])], still((-25, 0, 0)), [(0, [0, 0, 4]), (1.7, [-60, -30, 40])], still((-8, 0, 0))))
    A["vortex"] = anim(1.0, loop=True,
                       torso={R: [(0, [16, -8, 0]), (0.5, [16, 8, 0]), (1, [16, -8, 0])]},
                       vent_flap_left={R: still((0, -100, 0))}, vent_flap_right={R: still((0, 100, 0))},
                       **arms(still((-60, 30, -40)), still((-25, 0, 0)), still((-60, -30, 40)), still((-8, 0, 0))))

    A["rods"] = anim(3.0, hold=True,
                     torso={R: [(0, [4, 0, 0]), (0.5, [-10, 0, 0]), (3, [-6, 0, 0])]},
                     neck={R: [(0, [0, 0, 0]), (0.5, [-25, 0, 0]), (3, [-15, 0, 0])]},
                     **arms([(0, [0, 0, -4]), (0.5, [-160, 0, -12]), (3, [-160, 0, -12])], still((-10, 0, 0)),
                            [(0, [0, 0, 4]), (0.5, [-60, 0, 30]), (3, [-60, 0, 30])], still((-8, 0, 0))))

    # stunned / overheated: slumps, furnace doors swing open, vents gape. The weak points are exposed.
    A["stunned"] = anim(1.4, loop=True,
                        hips={P: still((0, -4, 0))},
                        torso={R: ([(0, [22, 0, 3]), (0.7, [25, 0, -3]), (1.4, [22, 0, 3])], SINE)},
                        neck={R: ([(0, [30, 0, 6]), (0.7, [33, 0, -6]), (1.4, [30, 0, 6])], SINE)},
                        door_left={R: still((0, -110, 0))}, door_right={R: still((0, 110, 0))},
                        vent_flap_left={R: still((0, -100, 0))}, vent_flap_right={R: still((0, 100, 0))},
                        **legs(still((-30, 0, 0)), still((55, 0, 0)), still((-25, 0, 0)), still((-30, 0, 0)), still((55, 0, 0)), still((-25, 0, 0))),
                        **arms(still((20, 0, -10)), still((-10, 0, 0)), still((20, 0, 10)), still((-5, 0, 0))))
    A["stun_start"] = anim(0.6, hold=True,
                           hips={P: [(0, [0, 0, 0]), (0.6, [0, -4, 0], "easeoutbounce")]},
                           torso={R: [(0, [4, 0, 0]), (0.6, [22, 0, 3], "easeoutbounce")]},
                           door_left={R: [(0, [0, 0, 0]), (0.4, [0, -110, 0], "easeoutback")]}, door_right={R: [(0, [0, 0, 0]), (0.4, [0, 110, 0], "easeoutback")]},
                           vent_flap_left={R: [(0, [0, 0, 0]), (0.3, [0, -100, 0])]}, vent_flap_right={R: [(0, [0, 0, 0]), (0.3, [0, 100, 0])]},
                           **legs([(0, [-4, 0, 0]), (0.6, [-30, 0, 0])], [(0, [8, 0, 0]), (0.6, [55, 0, 0])], [(0, [-4, 0, 0]), (0.6, [-25, 0, 0])],
                                  [(0, [-4, 0, 0]), (0.6, [-30, 0, 0])], [(0, [8, 0, 0]), (0.6, [55, 0, 0])], [(0, [-4, 0, 0]), (0.6, [-25, 0, 0])]),
                           **arms([(0, [0, 0, -4]), (0.6, [20, 0, -10])], still((-10, 0, 0)), [(0, [0, 0, 4]), (0.6, [20, 0, 10])], still((-5, 0, 0))))

    # venting: after every big attack the back vents blow open for a moment (hit it from behind)
    A["vent"] = anim(1.0, loop=True,
                     torso={R: ([(0, [10, 0, 0]), (0.5, [12, 0, 0]), (1, [10, 0, 0])], SINE)},
                     vent_flap_left={R: still((0, -105, 0))}, vent_flap_right={R: still((0, 105, 0))},
                     **arms(still((10, 0, -8)), still((-20, 0, 0)), still((10, 0, 8)), still((-8, 0, 0))))

    # phase 2: the armor plates blow off (the renderer hides them for good once this ends)
    blow = lambda sx, up: [(0, [0, 0, 0]), (0.5, [0, 0, 0]), (1.2, [sx * 26, up, 6], "easeoutquad"), (2.5, [sx * 40, -30, 10], "easeinquad")]
    tumble = lambda sx: [(0, [0, 0, 0]), (0.5, [0, 0, 0]), (2.5, [sx * 160, 40, sx * 220])]
    A["phase_shift"] = anim(2.5, hold=True,
                            torso={R: [(0, [4, 0, 0]), (0.25, [-10, 0, 4]), (0.4, [-10, 0, -4]), (0.55, [-12, 0, 4]), (1.6, [0, 0, 0]), (2.5, [4, 0, 0])]},
                            pauldron_left={P: blow(1, 14), R: tumble(1)}, pauldron_right={P: blow(-1, 14), R: tumble(-1)},
                            thigh_plate_left={P: blow(1, 4), R: tumble(1)}, thigh_plate_right={P: blow(-1, 4), R: tumble(-1)},
                            back_plate={P: [(0, [0, 0, 0]), (0.5, [0, 0, 0]), (1.2, [0, 14, 22], "easeoutquad"), (2.5, [0, -30, 40], "easeinquad")],
                                        R: [(0, [0, 0, 0]), (0.5, [0, 0, 0]), (2.5, [140, 0, 30])]},
                            **arms([(0, [0, 0, -4]), (0.6, [-60, 30, -50]), (1.6, [-60, 30, -50]), (2.5, [0, 0, -4])], still((-25, 0, 0)),
                                   [(0, [0, 0, 4]), (0.6, [-60, -30, 50]), (1.6, [-60, -30, 50]), (2.5, [0, 0, 4])], still((-8, 0, 0))))

    # phase 3: overdrive. Roars, the core goes red, every vent screams.
    A["overdrive"] = anim(2.0, hold=True,
                          torso={R: [(0, [4, 0, 0]), (0.4, [-22, 0, 0], "easeoutback"), (1.6, [-22, 0, 0]), (2, [6, 0, 0])]},
                          neck={R: [(0, [0, 0, 0]), (0.4, [-30, 0, 0]), (0.6, [-26, 6, 0]), (0.8, [-30, -6, 0]), (1.6, [-30, 0, 0]), (2, [0, 0, 0])]},
                          door_left={R: [(0, [0, 0, 0]), (0.4, [0, -40, 0]), (1.6, [0, -40, 0]), (2, [0, 0, 0])]},
                          door_right={R: [(0, [0, 0, 0]), (0.4, [0, 40, 0]), (1.6, [0, 40, 0]), (2, [0, 0, 0])]},
                          **arms([(0, [0, 0, -4]), (0.4, [30, 0, -70]), (1.6, [30, 0, -70]), (2, [0, 0, -4])], still((-25, 0, 0)),
                                 [(0, [0, 0, 4]), (0.4, [30, 0, 70]), (1.6, [30, 0, 70]), (2, [0, 0, 4])], still((-8, 0, 0))))

    # charging rush: lower the shoulder, steam jets out the back, then barrel forward
    A["rush_tell"] = anim(0.9, hold=True,
                          hips={P: [(0, [0, 0, 0]), (0.9, [0, -3, 0])]},
                          torso={R: [(0, [4, 0, 0]), (0.9, [34, 0, 0], "easeoutcubic")]},
                          **legs([(0, [-4, 0, 0]), (0.9, [-40, 0, 0])], [(0, [8, 0, 0]), (0.9, [50, 0, 0])], still((-8, 0, 0)),
                                 [(0, [-4, 0, 0]), (0.9, [18, 0, 0])], [(0, [8, 0, 0]), (0.9, [30, 0, 0])], still((-10, 0, 0))),
                          **arms([(0, [0, 0, -4]), (0.9, [-40, 0, -10])], still((-30, 0, 0)), [(0, [0, 0, 4]), (0.9, [-40, 0, 10])], still((-20, 0, 0))))
    R2 = 0.5
    A["rush"] = anim(R2, loop=True,
                     hips={P: [(0, [0, -2, 0]), (R2 * .5, [0, 0, 0]), (R2, [0, -2, 0])]},
                     torso={R: still((34, 0, 0))},
                     **legs([(0, [-45, 0, 0]), (R2 * .5, [30, 0, 0]), (R2, [-45, 0, 0])], [(0, [25, 0, 0]), (R2 * .5, [50, 0, 0]), (R2, [25, 0, 0])], still((0, 0, 0)),
                            [(0, [30, 0, 0]), (R2 * .5, [-45, 0, 0]), (R2, [30, 0, 0])], [(0, [50, 0, 0]), (R2 * .5, [25, 0, 0]), (R2, [50, 0, 0])], still((0, 0, 0))),
                     **arms(still((-40, 0, -10)), still((-30, 0, 0)), still((-40, 0, 10)), still((-20, 0, 0))))

    # ground smash: crouch, leap, both arms overhead, come down like a pile driver
    A["smash_tell"] = anim(0.9, hold=True,
                           hips={P: [(0, [0, 0, 0]), (0.9, [0, -7, 0], "easeoutcubic")]},
                           torso={R: [(0, [4, 0, 0]), (0.9, [28, 0, 0])]},
                           **legs([(0, [-4, 0, 0]), (0.9, [-55, 0, 0])], [(0, [8, 0, 0]), (0.9, [100, 0, 0])], [(0, [-4, 0, 0]), (0.9, [-45, 0, 0])],
                                  [(0, [-4, 0, 0]), (0.9, [-55, 0, 0])], [(0, [8, 0, 0]), (0.9, [100, 0, 0])], [(0, [-4, 0, 0]), (0.9, [-45, 0, 0])]),
                           **arms([(0, [0, 0, -4]), (0.9, [40, 0, -20])], still((-25, 0, 0)), [(0, [0, 0, 4]), (0.9, [40, 0, 20])], still((-8, 0, 0))))
    A["smash_air"] = anim(0.8, loop=True,
                          torso={R: still((-12, 0, 0))},
                          **legs(still((-30, 0, 0)), still((40, 0, 0)), still((10, 0, 0)), still((-30, 0, 0)), still((40, 0, 0)), still((10, 0, 0))),
                          **arms(still((-170, 0, -6)), still((-20, 0, 0)), still((-170, 0, 6)), still((-20, 0, 0))))
    A["smash"] = anim(1.0, hold=True,
                      hips={P: [(0, [0, 0, 0]), (0.1, [0, -8, 0], "easeincubic"), (1, [0, -2, 0])]},
                      torso={R: [(0, [-12, 0, 0]), (0.1, [40, 0, 0], "easeincubic"), (1, [12, 0, 0])]},
                      **legs([(0, [-30, 0, 0]), (0.1, [-60, 0, 0]), (1, [-10, 0, 0])], [(0, [40, 0, 0]), (0.1, [110, 0, 0]), (1, [25, 0, 0])], [(0, [10, 0, 0]), (0.1, [-50, 0, 0]), (1, [-10, 0, 0])],
                             [(0, [-30, 0, 0]), (0.1, [-60, 0, 0]), (1, [-10, 0, 0])], [(0, [40, 0, 0]), (0.1, [110, 0, 0]), (1, [25, 0, 0])], [(0, [10, 0, 0]), (0.1, [-50, 0, 0]), (1, [-10, 0, 0])]),
                      **arms([(0, [-170, 0, -6]), (0.1, [-30, 0, -6], "easeincubic"), (1, [-15, 0, -4])], still((-20, 0, 0)),
                             [(0, [-170, 0, 6]), (0.1, [-30, 0, 6], "easeincubic"), (1, [-15, 0, 4])], still((-20, 0, 0)),
                             ram=[(0, [0, 0, 0]), (0.1, [0, -6, 0]), (0.5, [0, 0, 0])]))

    # death: the plates blow off, the core overloads, and the whole machine goes down
    A["death"] = anim(4.0, hold=True,
                      hips={P: [(0, [0, 0, 0]), (2.6, [0, -2, 0]), (3.4, [0, -14, 0], "easeinquad"), (4, [0, -16, 0])]},
                      torso={R: [(0, [4, 0, 0]), (0.3, [-18, 0, 4]), (0.5, [-14, 0, -4]), (0.7, [-18, 0, 4]), (2.6, [-10, 0, 0]),
                                 (3.4, [62, 0, 10], "easeinquad"), (3.6, [55, 0, 8]), (4, [60, 0, 10])]},
                      neck={R: [(0, [0, 0, 0]), (0.5, [-35, 0, 0]), (2.6, [-25, 10, 0]), (3.6, [40, 0, 0])]},
                      door_left={R: [(0, [0, 0, 0]), (0.4, [0, -140, 0], "easeoutback")]}, door_right={R: [(0, [0, 0, 0]), (0.4, [0, 140, 0], "easeoutback")]},
                      vent_flap_left={R: [(0, [0, 0, 0]), (0.3, [0, -120, 0])]}, vent_flap_right={R: [(0, [0, 0, 0]), (0.3, [0, 120, 0])]},
                      pauldron_left={P: blow(1, 16), R: tumble(1)}, pauldron_right={P: blow(-1, 16), R: tumble(-1)},
                      thigh_plate_left={P: blow(1, 4), R: tumble(1)}, thigh_plate_right={P: blow(-1, 4), R: tumble(-1)},
                      back_plate={P: [(0, [0, 0, 0]), (0.5, [0, 0, 0]), (1.2, [0, 14, 22]), (2.5, [0, -30, 40])], R: [(0, [0, 0, 0]), (2.5, [140, 0, 30])]},
                      **legs(still((-4, 0, 0)), still((8, 0, 0)), still((-4, 0, 0)),
                             [(0, [-4, 0, 0]), (2.6, [-4, 0, 0]), (3.4, [-70, 0, 0])], [(0, [8, 0, 0]), (2.6, [8, 0, 0]), (3.4, [100, 0, 0])], still((-10, 0, 0))),
                      **arms([(0, [0, 0, -4]), (0.5, [-50, 0, -60]), (2.6, [-40, 0, -50]), (3.4, [30, 0, -20])], still((-25, 0, 0)),
                             [(0, [0, 0, 4]), (0.5, [-50, 0, 60]), (2.6, [-40, 0, 50]), (3.4, [30, 0, 20])], still((-8, 0, 0))))


# ============================================================================================ clockwork drone
def build_drone():
    m = Model("clockwork_drone", 64, DRONE_TILES, 11)
    b, box, cbox, disc = m.bone, m.box, m.cbox, m.disc
    b("root", None, [0, 0, 0])
    b("body", "root", [0, 6, 0])
    cbox("body", 0, 3, 0, 8, 7, 8, "body")
    cbox("body", 0, 2, 0, 6, 1, 6, "dark")
    box("body", -2, 4.5, -4.6, 2, 8.5, -4, "eye")
    box("body", -4.5, 4, -2, 4.5, 6, 2, "copper")                         # belt
    cbox("body", 0, -1, 0, 1, 3, 1, "rod")                                  # stinger
    box("body", -1.5, -2, -1.5, 1.5, -1, 1.5, "claw")
    box("body", -3, 4, 4, 3, 9, 4.6, None, south="vent")
    b("rotor", "body", [0, 11, 0])
    cbox("rotor", 0, 10, 0, 1, 2, 1, "rod")
    disc("rotor", 0, 12, 0, "y", 14, "gear_small")
    for side, sx in (("left", 1), ("right", -1)):
        f = f"fin_{side}"
        b(f, "body", [sx * 4, 7, 0])
        box(f, min(sx * 4, sx * 9), 6, -2, max(sx * 4, sx * 9), 7, 3, "copper", rot=[0, 0, -sx * 10], pivot=[sx * 4, 7, 0])
    A = m.anims
    A["fly"] = anim(1.0, loop=True,
                    rotor={R: spin(1.0, 1440, 1)},
                    body={P: ([(0, [0, 0, 0]), (0.5, [0, 1, 0]), (1, [0, 0, 0])], SINE), R: ([(0, [0, 0, -4]), (0.5, [0, 0, 4]), (1, [0, 0, -4])], SINE)},
                    fin_left={R: [(0, [0, 0, 0]), (0.25, [0, 0, -20]), (0.5, [0, 0, 0]), (0.75, [0, 0, -20]), (1, [0, 0, 0])]},
                    fin_right={R: [(0, [0, 0, 0]), (0.25, [0, 0, 20]), (0.5, [0, 0, 0]), (0.75, [0, 0, 20]), (1, [0, 0, 0])]})
    A["charge"] = anim(0.6, hold=True,
                       rotor={R: spin(0.6, 2880, 1)},
                       body={R: [(0, [0, 0, 0]), (0.6, [-35, 0, 0], "easeoutcubic")], P: [(0, [0, 0, 0]), (0.6, [0, 2, 3])]})
    A["dive"] = anim(0.5, loop=True, rotor={R: spin(0.5, 2880, 1)}, body={R: still_((45, 0, 0))})
    return m


def still_(v):
    return [(0, list(v))]


# ============================================================================================ preview (software render)
def rmat(ax, a):
    a = math.radians(a)
    c, s = math.cos(a), math.sin(a)
    if ax == 0:
        return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
    if ax == 1:
        return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


def bed_rot(r):
    """Bedrock-space rotation matrix equivalent to how GeckoLib renders [rx, ry, rz]."""
    return rmat(2, -r[2]) @ rmat(1, r[1]) @ rmat(0, -r[0])


def sample(a, name, ch, t):
    fr = a["bones"].get(name, {}).get(ch)
    if not fr:
        return None
    pts = sorted((float(k), (v["vector"] if isinstance(v, dict) else v)) for k, v in fr.items())
    if t <= pts[0][0]:
        return pts[0][1]
    for (t0, v0), (t1, v1) in zip(pts, pts[1:]):
        if t0 <= t <= t1:
            u = (t - t0) / (t1 - t0) if t1 > t0 else 1
            return [v0[i] + (v1[i] - v0[i]) * u for i in range(3)]
    return pts[-1][1]


def render(m, img, poses, path, scale=4, hidden=()):
    tex = np.array(img)
    by = {bb["name"]: bb for bb in m.bones}
    W, H = 420, 460
    out = Image.new("RGB", (W * len(poses), H), (26, 24, 30))
    dr = ImageDraw.Draw(out)
    for vi, (yaw, pitch, anims, t) in enumerate(poses):
        cam = rmat(0, pitch) @ rmat(1, yaw)

        def bone_tf(name):
            """Returns function mapping a point in this bone's (bind) space to model space."""
            chain = []
            n = name
            while n:
                chain.append(by[n])
                n = by[n]["parent"]
            mats = []
            for bb in chain:  # innermost first
                rot = list(bb["rotation"] or [0, 0, 0])
                pos, scl = [0, 0, 0], [1, 1, 1]
                for a in anims:
                    v = sample(m.anims[a], bb["name"], R, t)
                    if v: rot = [rot[i] + v[i] for i in range(3)]
                    v = sample(m.anims[a], bb["name"], P, t)
                    if v: pos = v
                    v = sample(m.anims[a], bb["name"], S, t)
                    if v: scl = v
                mats.append((bed_rot(rot), np.array(bb["pivot"]), np.array(pos), np.array(scl)))
            return mats

        tfs = {bb["name"]: bone_tf(bb["name"]) for bb in m.bones}
        polys = []
        for c in m.cubes:
            if c["bone"] in hidden:
                continue
            ox, oy, oz = c["origin"]
            w, h, d = c["size"]
            CR = bed_rot(c["rotation"]) if c["rotation"] else None
            cp = np.array(c["pivot"])

            def tf(p):
                p = np.array(p, float)
                if CR is not None:
                    p = CR @ (p - cp) + cp
                for M, pv, pos, scl in tfs[c["bone"]]:
                    p = M @ ((p - pv) * scl) + pv + pos
                return cam @ p

            faces = {
                "north": ((ox + w, oy + h, oz), (-1, 0, 0), (0, -1, 0), w, h),
                "south": ((ox, oy + h, oz + d), (1, 0, 0), (0, -1, 0), w, h),
                "east": ((ox + w, oy + h, oz + d), (0, 0, -1), (0, -1, 0), d, h),
                "west": ((ox, oy + h, oz), (0, 0, 1), (0, -1, 0), d, h),
                "up": ((ox + w, oy + h, oz + d), (-1, 0, 0), (0, 0, -1), w, d),
                "down": ((ox + w, oy, oz), (-1, 0, 0), (0, 0, 1), w, d),
            }
            for fname, (o, ua, va, fw, fh) in faces.items():
                if fname not in c["uv"]:
                    continue
                (u0, v0), (us, vs) = c["uv"][fname]
                o = np.array(o, float); ua = np.array(ua, float); va = np.array(va, float)
                p00, p10, p01 = tf(o), tf(o + ua * fw), tf(o + va * fh)
                n = np.cross(p10 - p00, p01 - p00)
                nl = np.linalg.norm(n)
                if nl < 1e-9:
                    continue
                n /= nl
                shade = 0.55 + 0.45 * max(0.0, min(1.0, 0.5 + n[1] * 0.5 - n[2] * 0.3))
                nu, nv = max(1, int(round(us))), max(1, int(round(vs)))
                for ty in range(nv):
                    for tx in range(nu):
                        col = tex[int(v0) + ty, int(u0) + tx]
                        if col[3] < 128:
                            continue
                        a0, a1 = tx / nu, (tx + 1) / nu
                        b0, b1 = ty / nv, (ty + 1) / nv
                        q = [o + ua * fw * a + va * fh * bb_ for a, bb_ in ((a0, b0), (a1, b0), (a1, b1), (a0, b1))]
                        qq = [tf(p) for p in q]
                        z = sum(p[2] for p in qq) / 4
                        polys.append((z, [(W * vi + W / 2 + p[0] * scale, H - 30 - p[1] * scale) for p in qq],
                                      tuple(int(v * shade) for v in col[:3])))
        polys.sort(key=lambda p: -p[0])
        for _, pts, col in polys:
            dr.polygon(pts, fill=col)
    out.save(path)


# ============================================================================================ main
def write_model(m, bounds, overdrive=None):
    img, glow = m.build_texture()
    m.assign_uvs()
    tex_dir = os.path.join(ASSETS, "textures", "entity")
    os.makedirs(tex_dir, exist_ok=True)
    img.save(os.path.join(tex_dir, f"{m.name}.png"))
    glow.save(os.path.join(tex_dir, f"{m.name}_glowmask.png"))
    if overdrive:
        oimg, oglow = m.build_texture(overdrive)
        oimg.save(os.path.join(tex_dir, f"{m.name}_overdrive.png"))
        oglow.save(os.path.join(tex_dir, f"{m.name}_overdrive_glowmask.png"))
    for sub, obj, fname in (("models", m.geo_json(bounds), f"{m.name}.geo.json"), ("animations", m.anim_json(), f"{m.name}.animation.json")):
        d = os.path.join(ASSETS, "geckolib", sub, "entity")
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, fname), "w") as f:
            json.dump(obj, f, indent=1)
    buf = io.BytesIO()
    img.save(buf, "PNG")
    os.makedirs(os.path.join(ROOT, "blockbench"), exist_ok=True)
    with open(os.path.join(ROOT, "blockbench", f"{m.name}.bbmodel"), "w") as f:
        json.dump(m.bbmodel(buf.getvalue()), f)
    print(f"{m.name}: {len(m.bones)} bones, {len(m.cubes)} cubes, {len(m.anims)} animations")
    return img


def main():
    sov = build_sovereign()
    simg = write_model(sov, (8, 7), SOV_OVERDRIVE)
    drone = build_drone()
    dimg = write_model(drone, (2, 2))
    out = os.environ.get("PREVIEW")
    if out:
        base = ["machinery"]
        render(sov, simg, [(15, 8, base + ["idle"], 0), (-40, 8, base + ["idle"], 0), (165, 10, base + ["idle"], 0), (90, 5, base + ["idle"], 0)], out)
        render(sov, simg, [(60, 8, base + ["walk"], 0.4), (15, 8, base + ["hammer_tell"], 1.1), (15, 8, base + ["hammer"], 0.3),
                           (20, 8, base + ["vent"], 0.3)], out.replace(".png", "_poses.png"))
        render(sov, simg, [(15, 8, base + ["cannon_tell"], 1.0), (15, 8, base + ["smash_air"], 0), (60, 8, base + ["rush_tell"], 0.9),
                           (60, 8, base + ["death"], 3.9)], out.replace(".png", "_poses2.png"))
        render(sov, simg, [(15, 8, base + ["phase_shift"], 1.2), (15, 8, base + ["overdrive"], 0.8)], out.replace(".png", "_phase.png"),
               hidden=())
        render(drone, dimg, [(15, 10, ["fly"], 0), (-60, 20, ["fly"], 0.3)], out.replace(".png", "_drone.png"), scale=16)


if __name__ == "__main__":
    main()
