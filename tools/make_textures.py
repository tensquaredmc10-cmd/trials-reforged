#!/usr/bin/env python3
"""
Hand-tuned 16x16 pixel art for every Trials Reforged block, plus multi-part 3D block models for the Wing Core,
the Sovereign Altar, the Wind Vent and the Trial Gate. Palettes follow vanilla tuff and copper so the blocks sit
naturally inside a trial chamber, with the brass, iron and ember accents of the Sovereign's steam-engine look.

    python3 tools/make_textures.py            (also run at the end of make_assets.py)
    PREVIEW=sheet.png python3 tools/make_textures.py   -> enlarged contact sheet of every texture
"""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "trialsreforged")
NS = "trialsreforged"
rng = random.Random(42)

# ---------------------------------------------------------------- palettes (close to vanilla)
TUFF = [(62, 64, 61), (77, 80, 76), (92, 95, 90), (108, 111, 104), (124, 127, 119)]
COP = [(107, 54, 40), (150, 76, 55), (193, 107, 79), (216, 132, 98), (236, 166, 128)]
OXI = [(42, 92, 76), (60, 125, 103), (82, 162, 132), (110, 191, 160), (140, 212, 184)]
BRASS = [(96, 66, 26), (140, 100, 40), (196, 152, 66), (226, 190, 102), (248, 226, 150)]
IRON = [(18, 19, 22), (32, 34, 38), (48, 51, 56), (70, 74, 80), (98, 103, 110)]
EMBER = [(120, 24, 8), (196, 56, 16), (255, 104, 34), (255, 160, 70), (255, 226, 160)]
WIND = [(120, 170, 190), (160, 205, 222), (200, 232, 244), (230, 248, 255), (255, 255, 255)]


class Px:
    def __init__(self, fill=None):
        self.img = Image.new("RGBA", (16, 16), (0, 0, 0, 0) if fill is None else (*fill, 255))
        self.p = self.img.load()

    def set(self, x, y, c, a=255):
        if 0 <= x < 16 and 0 <= y < 16:
            self.p[x, y] = (*c, a) if len(c) == 3 else c

    def get(self, x, y):
        return self.p[x, y]

    def rect(self, x0, y0, x1, y1, c):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, c)

    def bevel(self, x0, y0, x1, y1, pal, base=2, noise=0.25):
        """Filled plate with a light top-left edge, dark bottom-right edge and a little grain."""
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                k = base
                rv = rng.random()
                if rv < noise / 2: k = base - 1
                elif rv < noise: k = base + 1
                if x == x0 or y == y0: k = base + 1 if not (x == x1 or y == y1) else base
                if x == x1 or y == y1: k = base - 1
                if (x, y) == (x0, y0): k = base + 2
                if (x, y) == (x1, y1): k = base - 2
                self.set(x, y, pal[max(0, min(len(pal) - 1, k))])

    def rivet(self, x, y, pal=BRASS):
        self.set(x, y, pal[4])
        self.set(x + 1, y + 1, pal[1])

    def save(self, name):
        path = os.path.join(ROOT, "textures", "block", name + ".png")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        self.img.save(path)
        SHEET.append((name, self.img.copy()))


SHEET = []


def tuff_bricks_like():
    """A tuff-brick base drawn here (used where the texture must stand alone, e.g. the seal and altar sides)."""
    t = Px()
    for y in range(16):
        for x in range(16):
            t.set(x, y, TUFF[2 if rng.random() > 0.3 else rng.choice((1, 3))])
    for y in (0, 8):
        for x in range(16):
            t.set(x, y + 7, TUFF[0])
            t.set(x, y, TUFF[3] if rng.random() < 0.6 else TUFF[2])
    for (y0, xs) in ((0, (0, 8)), (8, (4, 12))):
        for x in xs:
            for y in range(y0, y0 + 8):
                t.set(x, y, TUFF[0] if x != 0 else TUFF[1])
    return t


# ================================================================ textures

def trial_gate():
    """Copper portcullis: framed, four heavy bars, two riveted cross-bands, tarnish creeping in at the bottom."""
    t = Px()
    for x in (1, 5, 9, 13):
        for y in range(16):
            ox = y > 10 and rng.random() < 0.35
            pal = OXI if ox else COP
            t.set(x, y, pal[3])
            t.set(x + 1, y, pal[1])
    for y0 in (3, 11):
        for x in range(16):
            t.set(x, y0, COP[3]); t.set(x, y0 + 1, COP[1])
        for x in (2, 6, 10, 14):
            t.rivet(x, y0)
    for x in range(16):
        t.set(x, 0, COP[3]); t.set(x, 15, COP[0])
    for y in range(16):
        t.set(0, y, COP[3]); t.set(15, y, COP[0])
    t.save("trial_gate")


def sovereign_seal():
    """A riveted iron hatch locked by a brass gear, with ember-red rune lines burning across it."""
    t = Px()
    t.bevel(0, 0, 15, 15, IRON, base=2, noise=0.3)
    for (x, y) in ((1, 1), (13, 1), (1, 13), (13, 13)):
        t.rivet(x, y)
    for i in range(16):  # diagonal rune lines
        for (x, y) in ((i, i), (15 - i, i)):
            if 2 < i < 13 and not (5 <= x <= 10 and 5 <= y <= 10):
                t.set(x, y, EMBER[2] if i % 3 else EMBER[3])
    # gear lock in the middle
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            ang = math.atan2(y - 7.5, x - 7.5)
            tooth = (math.cos(ang * 8) > 0.3)
            if d < 2.2:
                t.set(x, y, EMBER[4] if d < 1.2 else EMBER[2])
            elif d < 3.6:
                t.set(x, y, BRASS[3] if (x + y) % 2 else BRASS[2])
            elif d < 4.6 and tooth:
                t.set(x, y, BRASS[1] if y > 8 else BRASS[3])
    t.save("sovereign_seal")


def warded_overlay():
    """Over vanilla tuff bricks: a brass band across the middle and riveted corner brackets. Reads as 'reinforced'."""
    t = Px()
    for x in range(16):
        t.set(x, 7, BRASS[3]); t.set(x, 8, BRASS[1])
    for x in (1, 5, 10, 14):
        t.set(x, 7, BRASS[4])
    for (x, y, dx, dy) in ((0, 0, 1, 1), (15, 0, -1, 1), (0, 15, 1, -1), (15, 15, -1, -1)):
        for k in range(4):
            t.set(x + dx * k, y, BRASS[2]); t.set(x, y + dy * k, BRASS[2])
        t.set(x + dx, y + dy, BRASS[4])
    t.save("warded_overlay")


def crack_path(t, x, y, steps, col_dark, col_light, seed, branch=0.15):
    r = random.Random(seed)
    for _ in range(steps):
        if not (0 <= x < 16 and 0 <= y < 16):
            break
        t.set(x, y, col_dark)
        if 0 <= x + 1 < 16 and t.get(x + 1, y)[3] == 0: t.set(x + 1, y, col_light, 140)
        x += r.choice((-1, 0, 1))
        y += r.choice((0, 1, 1))
        if r.random() < branch:
            crack_path(t, x, y, steps // 2, col_dark, col_light, seed + 7, 0)
        if not (0 <= x < 16 and 0 <= y < 16):
            break


def cracked_overlay():
    """Cracked tuff bricks: one bold fork-shaped fracture with chipped edges. The secret-room tell."""
    t = Px()
    crack_path(t, 6, 0, 18, (28, 29, 28), (150, 153, 146), 3, 0.25)
    crack_path(t, 11, 5, 9, (28, 29, 28), (150, 153, 146), 9, 0)
    for (x, y) in ((3, 12), (4, 13), (12, 2)):
        t.set(x, y, (36, 37, 35))
    t.save("cracked_overlay")


def brittle_overlay():
    """Brittle tuff: a faint web of hairline cracks and pale dust. Looks almost like normal tuff, on purpose."""
    t = Px()
    for s in range(5):
        crack_path(t, rng.randrange(16), rng.randrange(6), 6, (66, 68, 64), (130, 132, 124), 20 + s, 0)
    for _ in range(6):
        t.set(rng.randrange(16), rng.randrange(16), (140, 142, 134), 180)
    t.save("brittle_overlay")


def brittle_cracking():
    """Brittle tuff about to go: deep dark fractures spreading from the centre."""
    t = Px()
    for s, (x, y) in enumerate(((7, 0), (2, 3), (12, 2), (7, 6), (4, 9), (11, 8))):
        crack_path(t, x, y, 12, (18, 18, 18), (90, 92, 88), 40 + s, 0.3)
    t.save("brittle_cracking")


def wind_vent_top():
    """Fan grille: brass rim, iron blades swept in a spiral, a pale wind glow in the throat."""
    t = Px()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            a = math.atan2(y - 7.5, x - 7.5)
            if d > 7.2:
                t.set(x, y, COP[2] if (x + y) % 5 else COP[3])
            elif d > 6.2:
                t.set(x, y, BRASS[3] if y < 8 else BRASS[1])
            elif d < 1.6:
                t.set(x, y, BRASS[4] if d < 0.8 else BRASS[2])
            else:
                blade = math.sin(a * 6 + d * 0.9) > 0.15
                t.set(x, y, IRON[3] if blade and y < 8 else IRON[2] if blade else WIND[2 if d < 4 else 1])
    for (x, y) in ((0, 0), (14, 0), (0, 14), (14, 14)):
        t.rivet(x, y)
    t.save("wind_vent_top")


def wind_vent_side():
    """Oxidized copper housing with three intake slits and copper bands top and bottom."""
    t = Px()
    t.bevel(0, 0, 15, 15, OXI, base=2, noise=0.3)
    for x in range(16):
        t.set(x, 0, COP[3]); t.set(x, 1, COP[2]); t.set(x, 14, COP[1]); t.set(x, 15, COP[0])
    for y in (5, 8, 11):
        for x in range(3, 13):
            t.set(x, y, IRON[1]); t.set(x, y + 1, OXI[3] if x % 2 else OXI[2])
    t.rivet(1, 3); t.rivet(13, 3)
    t.save("wind_vent_side")


def wing_core_parts():
    # base plate: cut-copper style with a ring of rivets
    t = Px()
    for y in range(16):
        for x in range(16):
            t.set(x, y, COP[2 if (x // 4 + y // 4) % 2 else 3] if rng.random() > 0.15 else COP[1])
    for i in range(16):
        t.set(i, 0, COP[4]); t.set(0, i, COP[4]); t.set(i, 15, COP[0]); t.set(15, i, COP[0])
    for (x, y) in ((2, 2), (12, 2), (2, 12), (12, 12)):
        t.rivet(x, y)
    t.save("wing_core_base")
    # posts: iron with brass bands
    t = Px()
    for y in range(16):
        for x in range(16):
            t.set(x, y, IRON[3] if x % 4 == 0 else IRON[2])
        if y % 5 == 1:
            for x in range(16): t.set(x, y, BRASS[3]); t.set(x, (y + 1) % 16, BRASS[1])
    t.save("wing_core_post")
    # the heart: a swirling golden ember
    t = Px()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            a = math.atan2(y - 7.5, x - 7.5)
            s = math.sin(a * 3 + d * 1.2)
            k = 4 if d < 2 else 3 if s > 0.3 else 2
            t.set(x, y, EMBER[k] if d < 7 else EMBER[1])
    t.save("wing_core_heart")


def altar_parts():
    t = Px()
    # top: an iron ring set into tuff, brass gear teeth, a burning sigil in the middle
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            a = math.atan2(y - 7.5, x - 7.5)
            if d > 7.3:
                t.set(x, y, TUFF[2] if rng.random() > 0.3 else TUFF[1])
            elif d > 6:
                t.set(x, y, BRASS[3] if math.cos(a * 10) > 0 else BRASS[1])
            elif d > 4.8:
                t.set(x, y, IRON[2] if y > 7 else IRON[3])
            else:
                rune = abs(x - 7.5) < 0.8 or abs(y - 7.5) < 0.8 or abs(abs(x - 7.5) - abs(y - 7.5)) < 0.7
                t.set(x, y, EMBER[3] if rune and d < 4.3 else EMBER[0] if d < 4.3 else IRON[1])
    t.save("sovereign_altar_top")
    t = tuff_bricks_like()
    for x in range(16):
        t.set(x, 0, BRASS[3]); t.set(x, 1, BRASS[1])
    for x in (3, 12):
        for y in range(3, 15):
            t.set(x, y, EMBER[2] if y % 3 else EMBER[3])
    t.save("sovereign_altar_side")
    t = Px()
    t.bevel(0, 0, 15, 15, BRASS, base=2, noise=0.3)
    t.save("sovereign_altar_prong")


def emitter_glow():
    t = Px()
    for y in range(16):
        for x in range(16):
            if x % 4 in (1, 2) and y % 4 in (1, 2):
                t.set(x, y, EMBER[3] if (x // 4 + y // 4) % 2 else EMBER[2], 150)
    t.save("emitter_glow")


# ================================================================ multi-part models

def model(name, obj):
    path = os.path.join(ROOT, "models", "block", name + ".json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)


def el(frm, to, tex, faces=("north", "south", "east", "west", "up", "down"), uv=None, cull=False, tint=None):
    e = {"from": frm, "to": to, "faces": {}}
    for f in faces:
        fd = {"texture": tex}
        if uv:
            fd["uv"] = uv
        e["faces"][f] = fd
    return e


def models():
    # Wing Core: riveted copper plinth, four iron posts with brass bands, a cage top, and a glowing heart inside.
    model("wing_core", {
        "parent": "minecraft:block/block",
        "textures": {"particle": f"{NS}:block/wing_core_base", "base": f"{NS}:block/wing_core_base",
                     "post": f"{NS}:block/wing_core_post", "heart": f"{NS}:block/wing_core_heart"},
        "elements": [
            el([0, 0, 0], [16, 4, 16], "#base"),
            el([0, 13, 0], [16, 16, 16], "#base"),
            el([0, 4, 0], [3, 13, 3], "#post"), el([13, 4, 0], [16, 13, 3], "#post"),
            el([0, 4, 13], [3, 13, 16], "#post"), el([13, 4, 13], [16, 13, 16], "#post"),
            dict(el([5, 5, 5], [11, 11, 11], "#heart"), light_emission=15),
        ]})
    # Sovereign Altar: sits in the arena floor; a gear-and-sigil top and four brass prongs rising above it.
    prongs = [el([x, 16, z], [x + 2, 20, z + 2], "#prong") for x, z in ((1, 1), (13, 1), (1, 13), (13, 13))]
    model("sovereign_altar", {
        "parent": "minecraft:block/block",
        "textures": {"particle": f"{NS}:block/sovereign_altar_side", "top": f"{NS}:block/sovereign_altar_top",
                     "side": f"{NS}:block/sovereign_altar_side", "prong": f"{NS}:block/sovereign_altar_prong"},
        "elements": [
            {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {
                "up": {"texture": "#top"}, "down": {"texture": "#side"}, "north": {"texture": "#side"},
                "south": {"texture": "#side"}, "east": {"texture": "#side"}, "west": {"texture": "#side"}}},
            *prongs,
        ]})
    # Wind Vent: a housing with a slightly recessed fan grille on its working face.
    model("wind_vent", {
        "parent": "minecraft:block/block",
        "textures": {"particle": f"{NS}:block/wind_vent_side", "top": f"{NS}:block/wind_vent_top",
                     "side": f"{NS}:block/wind_vent_side", "bottom": "minecraft:block/oxidized_copper"},
        "elements": [
            {"from": [0, 0, 0], "to": [16, 15, 16], "faces": {
                "down": {"texture": "#bottom", "cullface": "down"},
                "north": {"texture": "#side", "uv": [0, 1, 16, 16], "cullface": "north"},
                "south": {"texture": "#side", "uv": [0, 1, 16, 16], "cullface": "south"},
                "east": {"texture": "#side", "uv": [0, 1, 16, 16], "cullface": "east"},
                "west": {"texture": "#side", "uv": [0, 1, 16, 16], "cullface": "west"},
                "up": {"texture": "#top"}}},
            {"from": [0, 15, 0], "to": [16, 16, 2], "faces": {f: {"texture": "#side", "uv": [0, 0, 16, 1]} for f in ("north", "south", "east", "west", "up")}},
            {"from": [0, 15, 14], "to": [16, 16, 16], "faces": {f: {"texture": "#side", "uv": [0, 0, 16, 1]} for f in ("north", "south", "east", "west", "up")}},
        ]})
    # Trial Gate: a 3-pixel-thick portcullis in the middle of the block (bars are see-through).
    model("trial_gate", {
        "parent": "minecraft:block/block",
        "textures": {"particle": f"{NS}:block/trial_gate", "gate": f"{NS}:block/trial_gate"},
        "elements": [
            {"from": [0, 0, 6.5], "to": [16, 16, 9.5], "faces": {
                "north": {"texture": "#gate"}, "south": {"texture": "#gate"},
                "east": {"texture": "#gate", "uv": [6.5, 0, 9.5, 16]}, "west": {"texture": "#gate", "uv": [6.5, 0, 9.5, 16]},
                "up": {"texture": "#gate", "uv": [0, 6.5, 16, 9.5]}, "down": {"texture": "#gate", "uv": [0, 6.5, 16, 9.5]}}},
            {"from": [6.5, 0, 0], "to": [9.5, 16, 16], "faces": {
                "east": {"texture": "#gate"}, "west": {"texture": "#gate"},
                "north": {"texture": "#gate", "uv": [6.5, 0, 9.5, 16]}, "south": {"texture": "#gate", "uv": [6.5, 0, 9.5, 16]},
                "up": {"texture": "#gate", "uv": [6.5, 0, 9.5, 16]}, "down": {"texture": "#gate", "uv": [6.5, 0, 9.5, 16]}}},
        ]})


def trial_compass():
    """32 frames of the Trial Compass: a copper case, a dark tuff dial with tick marks, a brass pivot and an
    ember-red needle. Frame 16 points straight up (vanilla convention); each frame turns 1/32 clockwise."""
    item_tex = os.path.join(ROOT, "textures", "item")
    item_models = os.path.join(ROOT, "models", "item")
    os.makedirs(item_tex, exist_ok=True)
    os.makedirs(item_models, exist_ok=True)
    r = random.Random(3)
    base = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    bp = base.load()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if d < 6.0:
                bp[x, y] = (*TUFF[1 if r.random() > 0.3 else 0], 255)
            elif d < 7.0:
                bp[x, y] = (*(COP[3] if (x + y) < 15 else COP[1]), 255)
            elif d < 7.7:
                bp[x, y] = (*COP[0], 255)
    for k in range(8):  # tick marks
        a = math.radians(k * 45)
        x, y = 7.5 + math.sin(a) * 5.2, 7.5 - math.cos(a) * 5.2
        bp[int(round(x - 0.5)), int(round(y - 0.5))] = (*BRASS[3], 255)
    bp[7, 1] = (*EMBER[3], 255); bp[8, 1] = (*EMBER[3], 255)  # north mark on the rim
    entries_lode, entries_none = [], []
    for f in range(32):
        img = base.copy()
        p = img.load()
        ang = math.radians((f - 16) * 360 / 32)
        dx, dy = math.sin(ang), -math.cos(ang)
        for i in range(1, 16):
            t = i / 3.0
            if t > 5.2: break
            x, y = 7.5 + dx * t, 7.5 + dy * t
            p[int(x), int(y)] = (*(EMBER[2] if t < 3.5 else EMBER[4]), 255)
        for i in range(1, 9):
            t = i / 3.0
            if t > 2.6: break
            x, y = 7.5 - dx * t, 7.5 - dy * t
            p[int(x), int(y)] = (*IRON[2], 255)
        for (x, y) in ((7, 7), (8, 7), (7, 8), (8, 8)):
            p[x, y] = (*BRASS[4 if (x, y) == (7, 7) else 2], 255)
        name = f"trial_compass_{f:02d}"
        img.save(os.path.join(item_tex, name + ".png"))
        with open(os.path.join(item_models, name + ".json"), "w") as fh:
            json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{name}"}}, fh)
        if f == 16:
            SHEET.append(("trial_compass", img.copy()))
    def entries():
        out = [{"threshold": 0.0, "model": {"type": "minecraft:model", "model": f"{NS}:item/trial_compass_16"}}]
        for k in range(1, 32):
            out.append({"threshold": k - 0.5, "model": {"type": "minecraft:model", "model": f"{NS}:item/trial_compass_{(16 + k) % 32:02d}"}})
        out.append({"threshold": 31.5, "model": {"type": "minecraft:model", "model": f"{NS}:item/trial_compass_16"}})
        return out
    definition = {"model": {
        "type": "minecraft:condition", "property": "minecraft:has_component", "component": "minecraft:lodestone_tracker",
        "on_true": {"type": "minecraft:range_dispatch", "property": "minecraft:compass", "target": "lodestone", "scale": 32.0, "entries": entries()},
        "on_false": {"type": "minecraft:range_dispatch", "property": "minecraft:compass", "target": "none", "scale": 32.0, "entries": entries()},
    }}
    with open(os.path.join(ROOT, "items", "trial_compass.json"), "w") as fh:
        json.dump(definition, fh, indent=1)


def main():
    trial_gate(); sovereign_seal(); warded_overlay(); cracked_overlay(); brittle_overlay(); brittle_cracking()
    wind_vent_top(); wind_vent_side(); wing_core_parts(); altar_parts(); emitter_glow()
    models()
    trial_compass()
    for old in ("wing_core.png", "wing_core_top.png", "trial_gate_open.png"):
        p = os.path.join(ROOT, "textures", "block", old)
        if os.path.exists(p):
            os.remove(p)
    if os.environ.get("PREVIEW"):
        cols = 6
        rows = (len(SHEET) + cols - 1) // cols
        sheet = Image.new("RGBA", (cols * 140, rows * 140), (40, 40, 48, 255))
        for i, (name, img) in enumerate(SHEET):
            bg = Image.new("RGBA", (16, 16), (90, 90, 96, 255))
            bg.alpha_composite(img)
            sheet.paste(bg.resize((128, 128), Image.NEAREST), ((i % cols) * 140 + 6, (i // cols) * 140 + 6))
        sheet.save(os.environ["PREVIEW"])
    print(f"{len(SHEET)} textures")


if __name__ == "__main__":
    main()
