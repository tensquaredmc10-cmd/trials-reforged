#!/usr/bin/env python3
"""
Builds the Trial Sovereign for GeckoLib, in Blockbench's own formats:

  blockbench/trial_sovereign.bbmodel                                   (open in Blockbench: GeckoLib "Animated Model" project)
  src/main/resources/assets/trialsreforged/geckolib/models/entity/trial_sovereign.geo.json
  src/main/resources/assets/trialsreforged/geckolib/animations/entity/trial_sovereign.animation.json
  src/main/resources/assets/trialsreforged/textures/entity/trial_sovereign.png (+ _glowmask.png)

Edit the .bbmodel in Blockbench (with the GeckoLib plugin), then File > Export > Export GeckoLib Model / Animations
over the two JSON files above, and Save Texture over the PNG.

Design: a heavy armored copper knight-construct (oxidized plate armor, huge pauldrons, gauntlets, a slit helm with a
crest) with no legs: from the waist down it rides a spinning three-ring wind vortex. A glowing wind core sits in its chest.
About 86 px tall = 5.4 blocks, 3x a player.
"""
import base64
import io
import json
import math
import os
import random
import uuid as uuidlib

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "trialsreforged")
TEX = 256
rnd = random.Random(7)

# ----------------------------------------------------------------------------------------------- model (geo space, px)
# Bone: name, parent, pivot. Cube: bone, origin (min corner), size, material, rotation (optional)
BONES = []
CUBES = []


def bone(name, parent, pivot, rotation=None):
    BONES.append(dict(name=name, parent=parent, pivot=pivot, rotation=rotation))


def cube(b, origin, size, mat, rotation=None, pivot=None, inflate=0):
    CUBES.append(dict(bone=b, origin=origin, size=size, mat=mat, rotation=rotation, pivot=pivot, inflate=inflate))


bone("root", None, [0, 0, 0])
# --- wind vortex (three counter-spinning rings + a funnel core)
for i, (y, r, th) in enumerate([(2, 9, 6), (11, 13, 7), (21, 16, 8)]):
    name = f"vortex_{i}"
    bone(name, "root", [0, y, 0])
    seg = 3
    for k in range(4):
        # four slanted blades per ring
        cube(name, [r - seg, y, -seg], [seg * 2 - 1, th, seg * 2], "wind", rotation=[0, k * 90 + 20, 18], pivot=[0, y, 0])
    cube(name, [-(r // 2), y + 1, -(r // 2)], [r, th - 2, r], "windcore")
bone("vortex_core", "root", [0, 0, 0])
cube("vortex_core", [-3, 0, -3], [6, 30, 6], "windcore")

# --- body
bone("body", "root", [0, 30, 0])
cube("body", [-9, 30, -6], [18, 6, 12], "dark")                 # waist ring
cube("body", [-11, 33, -7], [22, 4, 14], "trim")                # belt plate
cube("body", [-14, 36, -9], [28, 24, 18], "plate")              # chest
cube("body", [-12, 40, -10], [24, 18, 1], "plate2")             # breastplate layer
cube("body", [-4, 45, -11], [8, 8, 2], "core")                  # the wind core
cube("body", [-10, 54, -10], [20, 3, 2], "trim")                # collar
cube("body", [-12, 40, 9], [8, 14, 3], "dark")                  # back vents
cube("body", [4, 40, 9], [8, 14, 3], "dark")
cube("body", [-11, 44, 11], [3, 6, 2], "windcore")
cube("body", [8, 44, 11], [3, 6, 2], "windcore")

bone("head", "body", [0, 60, 0])
cube("head", [-7, 60, -7], [14, 14, 14], "plate")
cube("head", [-6, 66, -8], [12, 2, 1], "visor")                 # glowing visor slit
cube("head", [-1, 74, -6], [2, 8, 12], "trim")                  # crest
cube("head", [-8, 59, -8], [16, 3, 16], "trim")                 # gorget

for side, sx in (("left", 1), ("right", -1)):
    shoulder = f"{side}_shoulder"
    bone(shoulder, "body", [sx * 17, 57, 0])
    ox = 13 if sx > 0 else -27
    cube(shoulder, [ox, 52, -8], [14, 10, 16], "plate")         # pauldron
    cube(shoulder, [ox + (2 if sx > 0 else 1), 61, -6], [11, 3, 12], "trim")
    arm = f"{side}_arm"
    bone(arm, shoulder, [sx * 19, 54, 0])
    ax = 15 if sx > 0 else -24
    cube(arm, [ax, 38, -4], [9, 16, 8], "dark")                 # upper arm
    fore = f"{side}_forearm"
    bone(fore, arm, [sx * 19, 39, 0])
    cube(fore, [ax - 1, 22, -5], [11, 17, 10], "plate")         # gauntlet sleeve
    cube(fore, [ax - 2, 12, -6], [13, 11, 12], "plate2" if sx > 0 else "plate")  # fist
    cube(fore, [ax - 1, 26, -6], [11, 2, 1], "trim")

ANIM_BONES = ["root", "vortex_0", "vortex_1", "vortex_2", "body", "head", "left_shoulder", "right_shoulder",
              "left_arm", "right_arm", "left_forearm", "right_forearm"]

# ----------------------------------------------------------------------------------------------- texture

PALETTE = {
    "plate": [(64, 141, 120), (78, 160, 137), (52, 118, 101), (90, 172, 148)],     # oxidized copper
    "plate2": [(108, 148, 107), (126, 166, 118), (93, 131, 95), (140, 178, 130)],   # weathered copper
    "trim": [(196, 108, 72), (216, 126, 84), (171, 92, 60), (226, 146, 103)],       # fresh copper trim
    "dark": [(64, 67, 66), (77, 80, 78), (54, 57, 56), (88, 92, 89)],               # tuff-grey under-armor
    "core": [(160, 240, 255), (200, 250, 255), (120, 220, 250), (230, 255, 255)],
    "visor": [(170, 245, 255), (210, 255, 255), (140, 230, 255), (240, 255, 255)],
    "wind": [(205, 232, 240), (225, 244, 250), (180, 215, 228), (240, 250, 255)],
    "windcore": [(150, 210, 235), (180, 230, 245), (120, 190, 220), (210, 240, 250)],
}
GLOW = {"core", "visor", "wind", "windcore"}


def box_layout(size):
    w, h, d = size
    return 2 * d + 2 * w, d + h


def pack():
    """Shelf-pack every cube's box-UV layout into a 256x256 texture."""
    order = sorted(range(len(CUBES)), key=lambda i: -box_layout(CUBES[i]["size"])[1])
    x = y = shelf = 0
    for i in order:
        bw, bh = box_layout(CUBES[i]["size"])
        if x + bw > TEX:
            x, y, shelf = 0, y + shelf, 0
        CUBES[i]["uv"] = [x, y]
        x += bw
        shelf = max(shelf, bh)
    assert y + shelf <= TEX, "texture too small"


def paint(img, glow):
    px, gx = img.load(), glow.load()
    for c in CUBES:
        w, h, d = c["size"]
        u, v = c["uv"]
        bw, bh = box_layout(c["size"])
        pal = PALETTE[c["mat"]]
        mat = c["mat"]
        for yy in range(bh):
            for xx in range(bw):
                # skip the two unused corners of the box-UV cross
                if yy < d and (xx < d or xx >= d + 2 * w):
                    continue
                col = pal[0]
                n = rnd.random()
                if n < 0.25: col = pal[1]
                elif n < 0.45: col = pal[2]
                if mat in ("plate", "plate2"):
                    # plate seams, rivets and copper showing through at the edges
                    fy = yy - d
                    if yy >= d and (fy % 8 == 0):
                        col = pal[2]
                    if yy >= d and (xx % 6 == 3 and fy % 8 == 4):
                        col = (210, 130, 90)
                    if yy >= d and (fy == 0 or fy == h - 1):
                        col = (190, 112, 76) if rnd.random() < 0.6 else pal[3]
                    if rnd.random() < 0.04:
                        col = pal[3]
                elif mat == "trim":
                    if (xx + yy) % 5 == 0:
                        col = pal[3]
                elif mat in ("wind", "windcore"):
                    s = math.sin((xx * 0.9 + yy * 0.5)) * 0.5 + 0.5
                    col = tuple(int(a * (0.85 + 0.15 * s)) for a in pal[0])
                elif mat in ("core", "visor"):
                    cx, cy = bw / 2, bh / 2
                    r = math.hypot(xx - cx, yy - cy) / max(cx, cy)
                    col = tuple(min(255, int(a * (1.1 - 0.3 * r))) for a in pal[0])
                a = 255
                if mat == "wind":
                    a = 190 if rnd.random() < 0.7 else 120
                px[u + xx, v + yy] = (*col, a)
                if mat in GLOW:
                    gx[u + xx, v + yy] = (*col, 255 if mat in ("core", "visor") else 150)


# ----------------------------------------------------------------------------------------------- animations

ROT, POS = "rotation", "position"


def spin_frames(length, speed_deg_per_s, phase=0.0):
    """Linear continuous spin keyframes over the animation length (vortex rings)."""
    steps = max(2, int(length * 4) + 1)
    return {f"{length * i / (steps - 1):.4f}": [0, phase + speed_deg_per_s * length * i / (steps - 1), 0] for i in range(steps)}


def anim(length, loop, frames, vortex_speed=360, hold=False):
    bones = {}
    for b, chans in frames.items():
        bones[b] = {}
        for ch, kf in chans.items():
            bones[b][ch] = {f"{t:.4f}": v for t, v in kf}
    for i, mul in enumerate((1.0, -0.8, 0.6)):
        bones.setdefault(f"vortex_{i}", {})[ROT] = spin_frames(length, vortex_speed * mul, i * 30)
    a = {"animation_length": length, "bones": bones}
    if loop:
        a["loop"] = True
    elif hold:
        a["loop"] = "hold_on_last_frame"
    return a


def arms(l, r, lf=None, rf=None):
    out = {"left_arm": {ROT: l}, "right_arm": {ROT: r}}
    if lf: out["left_forearm"] = {ROT: lf}
    if rf: out["right_forearm"] = {ROT: rf}
    return out


A = {}
A["idle"] = anim(2.0, True, {
    "body": {ROT: [(0, [0, 0, 0]), (1, [2, 0, 0]), (2, [0, 0, 0])], POS: [(0, [0, 0, 0]), (1, [0, 1, 0]), (2, [0, 0, 0])]},
    "head": {ROT: [(0, [0, 0, 0]), (1, [-3, 4, 0]), (2, [0, 0, 0])]},
    **arms([(0, [0, 0, -6]), (1, [5, 0, -9]), (2, [0, 0, -6])], [(0, [0, 0, 6]), (1, [5, 0, 9]), (2, [0, 0, 6])],
           [(0, [-10, 0, 0]), (2, [-10, 0, 0])], [(0, [-10, 0, 0]), (2, [-10, 0, 0])]),
})
A["awaken"] = anim(3.0, False, {
    "body": {ROT: [(0, [45, 0, 0]), (1.6, [35, 0, 0]), (2.4, [-12, 0, 0]), (3, [0, 0, 0])], POS: [(0, [0, -14, 0]), (2.4, [0, 2, 0]), (3, [0, 0, 0])]},
    "head": {ROT: [(0, [40, 0, 0]), (2.2, [30, 0, 0]), (2.6, [-25, 0, 0]), (3, [0, 0, 0])]},
    **arms([(0, [20, 0, -5]), (2.3, [20, 0, -5]), (2.7, [-30, 0, -55]), (3, [0, 0, -6])],
           [(0, [20, 0, 5]), (2.3, [20, 0, 5]), (2.7, [-30, 0, 55]), (3, [0, 0, 6])]),
}, vortex_speed=180, hold=True)
A["slam_tell"] = anim(1.1, False, {
    "body": {ROT: [(0, [0, 0, 0]), (1.1, [-14, 0, 0])]},
    "head": {ROT: [(0, [0, 0, 0]), (1.1, [-10, 0, 0])]},
    **arms([(0, [0, 0, -6]), (1.1, [-165, 0, -12])], [(0, [0, 0, 6]), (1.1, [-165, 0, 12])],
           [(0, [-10, 0, 0]), (1.1, [-30, 0, 0])], [(0, [-10, 0, 0]), (1.1, [-30, 0, 0])]),
}, hold=True)
A["slam"] = anim(0.7, False, {
    "body": {ROT: [(0, [-14, 0, 0]), (0.15, [28, 0, 0]), (0.7, [10, 0, 0])], POS: [(0, [0, 0, 0]), (0.15, [0, -4, 0]), (0.7, [0, -1, 0])]},
    **arms([(0, [-165, 0, -12]), (0.15, [-40, 0, -8]), (0.7, [-30, 0, -6])], [(0, [-165, 0, 12]), (0.15, [-40, 0, 8]), (0.7, [-30, 0, 6])]),
}, hold=True)
A["volley_tell"] = anim(1.0, False, {
    "body": {ROT: [(0, [0, 0, 0]), (1, [0, -25, 0])]},
    **arms([(0, [0, 0, -6]), (1, [-20, 0, -40])], [(0, [0, 0, 6]), (1, [-95, -20, 10])], None, [(0, [-10, 0, 0]), (1, [0, 0, 0])]),
}, vortex_speed=540, hold=True)
A["volley"] = anim(0.3, True, {
    "body": {ROT: [(0, [0, -25, 0]), (0.1, [-4, -20, 0]), (0.3, [0, -25, 0])]},
    **arms([(0, [-20, 0, -40]), (0.3, [-20, 0, -40])], [(0, [-95, -20, 10]), (0.1, [-80, -20, 10]), (0.3, [-95, -20, 10])]),
}, vortex_speed=720)
A["summon"] = anim(2.0, False, {
    "body": {ROT: [(0, [0, 0, 0]), (1, [-10, 0, 0]), (2, [0, 0, 0])]},
    "head": {ROT: [(0, [0, 0, 0]), (1, [-30, 0, 0]), (2, [0, 0, 0])]},
    **arms([(0, [0, 0, -6]), (1, [-20, 0, -75]), (2, [0, 0, -6])], [(0, [0, 0, 6]), (1, [-20, 0, 75]), (2, [0, 0, 6])]),
}, vortex_speed=900, hold=True)
A["vortex_tell"] = anim(1.7, False, {
    "body": {ROT: [(0, [0, 0, 0]), (1.7, [12, 0, 0])]},
    "head": {ROT: [(0, [0, 0, 0]), (1.7, [20, 0, 0])]},
    **arms([(0, [0, 0, -6]), (1.7, [-70, 40, -20])], [(0, [0, 0, 6]), (1.7, [-70, -40, 20])]),
}, vortex_speed=1080, hold=True)
A["vortex"] = anim(1.0, True, {
    "root": {ROT: [(0, [0, 0, 0]), (0.5, [0, 180, 0]), (1, [0, 360, 0])]},
    **arms([(0, [0, 0, -85]), (1, [0, 0, -85])], [(0, [0, 0, 85]), (1, [0, 0, 85])]),
}, vortex_speed=1440)
A["rods"] = anim(3.0, False, {
    "head": {ROT: [(0, [0, 0, 0]), (0.5, [-25, 0, 0]), (3, [-10, 0, 0])]},
    **arms([(0, [0, 0, -6]), (0.5, [-175, 0, -10]), (3, [-175, 0, -10])], [(0, [0, 0, 6]), (0.5, [-80, 0, 30]), (3, [-80, 0, 30])]),
}, hold=True)
A["stunned"] = anim(1.2, True, {
    "body": {ROT: [(0, [24, 0, 4]), (0.6, [27, 0, -4]), (1.2, [24, 0, 4])], POS: [(0, [0, -6, 0]), (1.2, [0, -6, 0])]},
    "head": {ROT: [(0, [38, 0, 8]), (0.6, [40, 0, -8]), (1.2, [38, 0, 8])]},
    **arms([(0, [25, 0, -2]), (1.2, [25, 0, -2])], [(0, [25, 0, 2]), (1.2, [25, 0, 2])]),
}, vortex_speed=90)
A["phase_shift"] = anim(2.5, False, {
    "body": {ROT: [(0, [0, 0, 0]), (0.3, [-8, 0, 3]), (0.6, [-8, 0, -3]), (0.9, [-8, 0, 3]), (1.6, [0, 0, 0]), (2.5, [0, 0, 0])]},
    **arms([(0, [0, 0, -6]), (0.8, [-60, 30, -30]), (1.6, [-60, 30, -30]), (2.5, [0, 0, -6])],
           [(0, [0, 0, 6]), (0.8, [-60, -30, 30]), (1.6, [-60, -30, 30]), (2.5, [0, 0, 6])]),
}, vortex_speed=720, hold=True)
A["enrage"] = anim(2.0, False, {
    "body": {ROT: [(0, [0, 0, 0]), (0.4, [-20, 0, 0]), (1.6, [-20, 0, 0]), (2, [0, 0, 0])]},
    "head": {ROT: [(0, [0, 0, 0]), (0.4, [-35, 0, 0]), (0.6, [-30, 5, 0]), (0.8, [-35, -5, 0]), (1.6, [-35, 0, 0]), (2, [0, 0, 0])]},
    **arms([(0, [0, 0, -6]), (0.4, [30, 0, -60]), (1.6, [30, 0, -60]), (2, [0, 0, -6])], [(0, [0, 0, 6]), (0.4, [30, 0, 60]), (1.6, [30, 0, 60]), (2, [0, 0, 6])]),
}, vortex_speed=1440, hold=True)
A["smash_tell"] = anim(0.9, False, {
    "body": {ROT: [(0, [0, 0, 0]), (0.9, [30, 0, 0])], POS: [(0, [0, 0, 0]), (0.9, [0, -8, 0])]},
    **arms([(0, [0, 0, -6]), (0.9, [45, 0, -20])], [(0, [0, 0, 6]), (0.9, [45, 0, 20])]),
}, vortex_speed=900, hold=True)
A["smash_air"] = anim(0.8, True, {
    "body": {ROT: [(0, [-10, 0, 0]), (0.8, [-10, 0, 0])]},
    **arms([(0, [-170, 0, -5]), (0.8, [-170, 0, -5])], [(0, [-170, 0, 5]), (0.8, [-170, 0, 5])],
           [(0, [-20, 0, 0]), (0.8, [-20, 0, 0])], [(0, [-20, 0, 0]), (0.8, [-20, 0, 0])]),
}, vortex_speed=1440)
A["smash"] = anim(1.0, False, {
    "body": {ROT: [(0, [-10, 0, 0]), (0.12, [40, 0, 0]), (1, [10, 0, 0])], POS: [(0, [0, 0, 0]), (0.12, [0, -10, 0]), (1, [0, -2, 0])]},
    **arms([(0, [-170, 0, -5]), (0.12, [-20, 0, -5]), (1, [-10, 0, -6])], [(0, [-170, 0, 5]), (0.12, [-20, 0, 5]), (1, [-10, 0, 6])]),
}, hold=True)
A["death"] = anim(3.0, False, {
    "body": {ROT: [(0, [0, 0, 0]), (0.5, [-15, 0, 0]), (2.2, [55, 0, 10]), (3, [70, 0, 12])], POS: [(0, [0, 0, 0]), (3, [0, -22, 0])]},
    "head": {ROT: [(0, [0, 0, 0]), (0.5, [-30, 0, 0]), (3, [45, 0, 0])]},
    **arms([(0, [0, 0, -6]), (0.5, [-40, 0, -60]), (3, [40, 0, -10])], [(0, [0, 0, 6]), (0.5, [-40, 0, 60]), (3, [40, 0, 10])]),
}, vortex_speed=120, hold=True)


# ----------------------------------------------------------------------------------------------- writers

def geo_json():
    bones = []
    for b in BONES:
        bj = {"name": b["name"], "pivot": b["pivot"]}
        if b["parent"]:
            bj["parent"] = b["parent"]
        cubes = []
        for c in CUBES:
            if c["bone"] != b["name"]:
                continue
            cj = {"origin": c["origin"], "size": c["size"], "uv": c["uv"]}
            if c["rotation"]:
                cj["pivot"] = c["pivot"]
                cj["rotation"] = c["rotation"]
            cubes.append(cj)
        if cubes:
            bj["cubes"] = cubes
        bones.append(bj)
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry.trial_sovereign", "texture_width": TEX, "texture_height": TEX,
                        "visible_bounds_width": 7, "visible_bounds_height": 7, "visible_bounds_offset": [0, 3, 0]},
        "bones": bones}]}


def anim_json():
    out = {}
    for name, a in A.items():
        out[name] = a
    return {"format_version": "1.8.0", "animations": out, "geckolib_format_version": 2}


def bbmodel(png_bytes):
    """A Blockbench project (GeckoLib 'animated_entity_model' format) with the same bones, cubes, texture and animations."""
    uid = lambda: str(uuidlib.UUID(int=rnd.getrandbits(128)))
    elements, el_by_bone = [], {}
    for c in CUBES:
        ox, oy, oz = c["origin"]
        sx, sy, sz = c["size"]
        e = {"name": c["mat"], "box_uv": True, "rescale": False, "locked": False, "render_order": "default",
             "from": [-(ox + sx), oy, oz], "to": [-ox, oy + sy, oz + sz], "autouv": 0, "color": 0,
             "origin": [-(c["pivot"][0]) if c["pivot"] else 0, c["pivot"][1] if c["pivot"] else 0, c["pivot"][2] if c["pivot"] else 0],
             "uv_offset": c["uv"], "type": "cube", "uuid": uid()}
        if c["rotation"]:
            e["rotation"] = [c["rotation"][0], -c["rotation"][1], -c["rotation"][2]]
        e["faces"] = {f: {"uv": [0, 0, 0, 0], "texture": 0} for f in ("north", "east", "south", "west", "up", "down")}
        elements.append(e)
        el_by_bone.setdefault(c["bone"], []).append(e["uuid"])
    group_uuid = {b["name"]: uid() for b in BONES}

    def group(b):
        children = list(el_by_bone.get(b["name"], []))
        for ch in BONES:
            if ch["parent"] == b["name"]:
                children.append(group(ch))
        return {"name": b["name"], "origin": [-b["pivot"][0], b["pivot"][1], b["pivot"][2]], "color": 0,
                "uuid": group_uuid[b["name"]], "export": True, "isOpen": False, "locked": False, "visibility": True,
                "autouv": 0, "children": children}

    outliner = [group(b) for b in BONES if b["parent"] is None]
    animations = []
    for name, a in A.items():
        animators = {}
        for bname, chans in a["bones"].items():
            kfs = []
            for ch, frames in chans.items():
                for t, v in frames.items():
                    kfs.append({"channel": ch, "data_points": [{"x": v[0], "y": v[1], "z": v[2]}], "uuid": uid(),
                                "time": float(t), "color": -1, "interpolation": "linear"})
            animators[group_uuid[bname]] = {"name": bname, "type": "bone", "keyframes": kfs}
        loop = a.get("loop", False)
        animations.append({"uuid": uid(), "name": name, "loop": "loop" if loop is True else ("hold" if loop else "once"),
                           "override": False, "length": a["animation_length"], "snapping": 20, "selected": False,
                           "anim_time_update": "", "blend_weight": "", "start_delay": "", "loop_delay": "", "animators": animators})
    return {
        "meta": {"format_version": "4.10", "model_format": "animated_entity_model", "box_uv": True},
        "name": "trial_sovereign", "model_identifier": "", "modded_entity_version": "Fabric 1.17+",
        "geometry_name": "trial_sovereign", "visible_box": [7, 7, 3], "variable_placeholders": "",
        "variable_placeholder_buttons": [], "timeline_setups": [], "unhandled_root_fields": {},
        "resolution": {"width": TEX, "height": TEX},
        "elements": elements, "outliner": outliner,
        "textures": [{"path": "", "name": "trial_sovereign.png", "folder": "entity", "namespace": "trialsreforged",
                      "id": "0", "width": TEX, "height": TEX, "uv_width": TEX, "uv_height": TEX, "particle": False,
                      "render_mode": "default", "render_sides": "auto", "frame_time": 1, "frame_order_type": "loop",
                      "frame_order": "", "frame_interpolate": False, "visible": True, "internal": True, "saved": True,
                      "uuid": uid(), "relative_path": "../src/main/resources/assets/trialsreforged/textures/entity/trial_sovereign.png",
                      "source": "data:image/png;base64," + base64.b64encode(png_bytes).decode()}],
        "animations": animations,
    }


def main():
    pack()
    img = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 0))
    glow = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 0))
    paint(img, glow)
    tex_dir = os.path.join(ASSETS, "textures", "entity")
    os.makedirs(tex_dir, exist_ok=True)
    img.save(os.path.join(tex_dir, "trial_sovereign.png"))
    glow.save(os.path.join(tex_dir, "trial_sovereign_glowmask.png"))

    for sub, obj, fname in (("models", geo_json(), "trial_sovereign.geo.json"), ("animations", anim_json(), "trial_sovereign.animation.json")):
        d = os.path.join(ASSETS, "geckolib", sub, "entity")
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, fname), "w") as f:
            json.dump(obj, f, indent=1)

    buf = io.BytesIO()
    img.save(buf, "PNG")
    bb_dir = os.path.join(ROOT, "blockbench")
    os.makedirs(bb_dir, exist_ok=True)
    with open(os.path.join(bb_dir, "trial_sovereign.bbmodel"), "w") as f:
        json.dump(bbmodel(buf.getvalue()), f)
    print(f"{len(BONES)} bones, {len(CUBES)} cubes, {len(A)} animations")


if __name__ == "__main__":
    main()
