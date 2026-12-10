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
# Bone: name, parent, pivot, rest rotation. Cube: bone, origin (min corner), size, material, rotation. Front of the model is -z.
# Design: a steam-driven war engine. Blackened iron plate held together with brass bands and rivets, twin smokestacks
# rising behind the shoulders, a furnace grille for a heart, spinning gears, hydraulic pistons on every joint,
# goggle-lensed skull helm with a rebreather, a claw-and-blade left arm and a piston-hammer right fist.
# It rides a black storm and leans forward like it's about to charge.
BONES = []
CUBES = []


def bone(name, parent, pivot, rotation=None):
    BONES.append(dict(name=name, parent=parent, pivot=pivot, rotation=rotation))


def cube(b, origin, size, mat, rotation=None, pivot=None, inflate=0):
    CUBES.append(dict(bone=b, origin=[float(v) for v in origin], size=[int(v) for v in size], mat=mat,
                      rotation=rotation, pivot=pivot, inflate=inflate))


def centred(b, cx, y, cz, w, h, d, mat, **kw):
    cube(b, [cx - w / 2, y, cz - d / 2], [w, h, d], mat, **kw)


def gear(b, cx, cy, cz, axis, radius, thick, mat="brass"):
    """A toothed gear from boxes: hub + two crossed tooth bars, copied at 45 degrees. axis = 'x' or 'z'."""
    for rot in (0, 45):
        for long_ in (True, False):
            a, c = (radius * 2, 3) if long_ else (3, radius * 2)
            if axis == "x":
                size, r = [thick, c, a], [rot, 0, 0]
            else:
                size, r = [a, c, thick], [0, 0, rot]
            centred(b, cx, cy - size[1] / 2, cz, size[0], size[1], size[2], mat, rotation=r if rot else None, pivot=[cx, cy, cz])
    hub = [thick + 1, radius + 2, radius + 2] if axis == "x" else [radius + 2, radius + 2, thick + 1]
    centred(b, cx, cy - hub[1] / 2, cz, hub[0], hub[1], hub[2], "iron")
    centred(b, cx, cy - 1, cz, *([thick + 2, 2, 2] if axis == "x" else [2, 2, thick + 2]), "steel")


bone("root", None, [0, 0, 0])

# --- the black storm it rides
bone("vortex_core", "root", [0, 0, 0])
for y, w, h in ((0, 4, 7), (7, 6, 8), (15, 8, 9), (24, 10, 8)):
    centred("vortex_core", 0, y, 0, w, h, w, "stormcore")
for i, (y, r) in enumerate([(2, 5), (9, 8), (17, 11), (25, 15)]):
    name = f"vortex_{i}"
    bone(name, "root", [0, y, 0])
    L = 2 * r - 4
    cube(name, [-r + 2, y, -r], [L, 2, 2], "storm")
    cube(name, [-r + 2, y + 1, r - 2], [L, 2, 2], "storm")
    cube(name, [-r, y + 2, -r + 2], [2, 2, L], "storm")
    cube(name, [r - 2, y + 3, -r + 2], [2, 2, L], "storm")
    for sx, sz in ((1, 1), (-1, -1)):
        cube(name, [sx * (r - 1) - 1, y + 4, sz * (r - 1) - 1], [2, 1, 2], "ember")

# --- body: hunched forward, a boiler on a waist of pistons
bone("body", "root", [0, 32, 0], rotation=[12, 0, 0])
centred("body", 0, 27, -7, 16, 9, 2, "iron", rotation=[-12, 0, 0], pivot=[0, 36, -7])      # skirt plates
centred("body", 0, 27, 7, 14, 9, 2, "iron", rotation=[12, 0, 0], pivot=[0, 36, 7])
for sx in (-1, 1):
    centred("body", sx * 9, 26, 0, 4, 10, 11, "iron", rotation=[0, 0, sx * 10], pivot=[sx * 8, 36, 0])
    centred("body", sx * 8, 33, -4, 3, 7, 3, "brass")              # waist pistons: housing...
    centred("body", sx * 8, 38, -4, 2, 8, 2, "steel")              # ...and rod
centred("body", 0, 34, 0, 13, 6, 10, "dark")                        # waist frame
for i, y in enumerate((38, 41, 44)):
    centred("body", 0, y, 0, 17 + i, 3, 12 + i, "iron" if i != 1 else "brass")
centred("body", 0, 47, 0, 24, 8, 16, "iron")
centred("body", 0, 55, 0, 32, 10, 19, "iron")                       # boiler chest
centred("body", 0, 51, -9, 14, 12, 1, "brass")                      # furnace door frame
centred("body", 0, 52, -10, 10, 10, 1, "grille")                    # furnace grille, glowing behind the bars
centred("body", -10, 58, -10, 5, 5, 1, "gauge")                     # pressure gauge, needle in the red
centred("body", 9, 59, -10, 4, 2, 1, "copper")                      # valve
centred("body", 9, 57, -10.5, 2, 5, 2, "copper")
centred("body", 0, 64, 0, 20, 5, 17, "brass")                       # collar ring
for sx in (-1, 1):                                                   # twin smokestacks
    centred("body", sx * 8, 56, 12, 5, 30, 5, "stack")
    centred("body", sx * 8, 85, 12, 7, 2, 7, "brass")
    centred("body", sx * 8, 70, 12, 6, 1, 6, "brass")
    centred("body", sx * 13, 60, 8, 8, 2, 2, "copper")              # pipes to the shoulders
bone("gear_back", "body", [0, 50, 11])
gear("gear_back", 0, 50, 11, "z", 5, 2)

bone("head", "body", [0, 67, -2], rotation=[-10, 0, 0])             # head held low
centred("head", 0, 66, -1, 8, 3, 8, "dark")
centred("head", 0, 68, -1, 13, 12, 13, "iron")
centred("head", 0, 71, -8, 11, 7, 1, "skull")
centred("head", 0, 67, -8.5, 7, 4, 2, "brass")                      # rebreather
centred("head", 0, 68, -9.6, 5, 2, 1, "grille")
for sx in (-1, 1):
    centred("head", sx * 3, 75, -8.6, 4, 4, 1, "brass")             # goggle rims
    centred("head", sx * 3, 76, -9.1, 2, 2, 1, "lens")              # red lenses
    centred("head", sx * 3, 79, -8.8, 5, 1, 1, "iron", rotation=[0, 0, sx * 18], pivot=[sx * 3, 79.5, -8.8])  # brow
    centred("head", sx * 7, 68, -1, 2, 9, 11, "iron")
    centred("head", sx * 5, 66, -6, 2, 2, 7, "copper")              # breathing hoses
    centred("head", sx * 5, 79, 3, 2, 6, 2, "stack")                # exhaust horns
for k, (z, h) in enumerate(((-5, 4), (-1, 7), (3, 5))):             # saw-tooth crest
    centred("head", 0, 80, z, 2, h, 3, "spike")

for side, sx in (("left", 1), ("right", -1)):
    sh = f"{side}_shoulder"
    bone(sh, "body", [sx * 16, 63, 0])
    centred(sh, sx * 22, 63, 0, 17, 6, 19, "iron")
    centred(sh, sx * 24, 59, 0, 15, 5, 17, "iron")
    centred(sh, sx * 25, 55, 0, 13, 4, 15, "brass")
    for k, (dz, h, lean) in enumerate(((-5, 7, 15), (1, 10, 24))):
        centred(sh, sx * 21, 69, dz, 2, h, 2, "spike", rotation=[0, 0, -sx * lean], pivot=[sx * 21, 69, dz])
    g = f"gear_{side}"
    bone(g, sh, [sx * 31, 61, 0])
    gear(g, sx * 31, 61, 0, "x", 6, 2)

    arm = f"{side}_arm"
    bone(arm, sh, [sx * 22, 60, 0])
    centred(arm, sx * 22, 46, 0, 8, 14, 8, "dark")                  # exposed mechanical upper arm
    centred(arm, sx * 22, 48, -5, 3, 9, 3, "brass")                 # hydraulic piston housing
    centred(arm, sx * 22, 40, -5, 2, 8, 2, "steel")                 # piston rod down to the forearm
    centred(arm, sx * 22, 44, 0, 12, 5, 12, "iron")                 # elbow
    centred(arm, sx * 27, 45, 0, 2, 5, 2, "spike", rotation=[0, 0, -sx * 70], pivot=[sx * 27, 47, 0])

    fore = f"{side}_forearm"
    bone(fore, arm, [sx * 22, 46, 0])
    centred(fore, sx * 22, 32, 0, 12, 13, 12, "iron")
    centred(fore, sx * 22, 36, 0, 13, 2, 13, "brass")
    if side == "left":
        centred(fore, sx * 22, 23, 0, 13, 9, 13, "iron")
        centred(fore, sx * 22, 27, -7, 13, 3, 1, "brass")
        centred(fore, sx * 29, 14, 0, 1, 24, 4, "blade")
        for k in range(4):
            centred(fore, sx * 22 + (k - 1.5) * 3, 15, -5, 2, 8, 2, "claw", rotation=[-18, 0, 0], pivot=[sx * 22 + (k - 1.5) * 3, 23, -5])
    else:
        centred(fore, sx * 22, 18, 0, 16, 14, 16, "iron")           # piston hammer fist
        centred(fore, sx * 22, 22, 0, 17, 2, 17, "brass")
        centred(fore, sx * 22, 28, 0, 17, 2, 17, "brass")
        centred(fore, sx * 22, 16, -8.5, 10, 10, 1, "grille")       # glowing striking face
        centred(fore, sx * 22, 28, 7, 4, 10, 4, "brass")            # back piston
        centred(fore, sx * 22, 36, 7, 2, 6, 2, "steel")

ANIM_BONES = ["root", "vortex_0", "vortex_1", "vortex_2", "vortex_3", "body", "head", "gear_back", "gear_left", "gear_right",
              "left_shoulder", "right_shoulder", "left_arm", "right_arm", "left_forearm", "right_forearm"]

# ----------------------------------------------------------------------------------------------- texture (hand-styled pixel art)

IRON = (40, 42, 46)
IRON_HI = (72, 76, 82)
IRON_LO = (20, 21, 24)
RUST = (92, 52, 34)
BRASS = (196, 152, 66)
BRASS_HI = (240, 206, 118)
BRASS_LO = (124, 88, 34)
COPPER = (190, 100, 62)
COPPER_HI = (232, 150, 100)
COPPER_LO = (118, 58, 36)
STEEL = (168, 174, 180)
STEEL_HI = (222, 228, 232)
DARK = (30, 31, 34)
DARK_HI = (52, 54, 58)
DARK_LO = (16, 16, 18)
EMBER = (255, 86, 34)
EMBER_HI = (255, 196, 120)
BONE_C = (196, 186, 160)


def box_layout(size):
    w, h, d = size
    return 2 * d + 2 * w, d + h


def face_rects(c):
    """Box-UV face rectangles (x, y, w, h) in texture space."""
    w, h, d = c["size"]
    u, v = c["uv"]
    return {"up": (u + d, v, w, d), "down": (u + d + w, v, w, d),
            "east": (u, v + d, d, h), "north": (u + d, v + d, w, h),
            "west": (u + d + w, v + d, d, h), "south": (u + 2 * d + w, v + d, w, h)}


def pack():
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


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def paint_face(px, gx, rect, mat, face, seed):
    fx, fy, fw, fh = rect
    big = fw >= 6 and fh >= 6
    r = random.Random(seed)
    vent_row = r.randrange(2, max(3, fh - 2)) if mat == "iron" and big and face in ("north", "south", "east", "west") and r.random() < 0.35 else -1
    for y in range(fh):
        for x in range(fw):
            edge_tl = x == 0 or y == 0
            edge_br = x == fw - 1 or y == fh - 1
            n = rnd.random()
            a = 255
            glow = None
            if mat == "iron":
                col = IRON
                if n < 0.2: col = IRON_HI
                elif n < 0.32: col = IRON_LO
                elif n < 0.38: col = RUST                             # rust spots
                if edge_tl: col = IRON_HI
                elif edge_br: col = IRON_LO
                if big and face not in ("up", "down") and (x in (1, fw - 2) and y % 4 == 2 or y in (1, fh - 2) and x % 4 == 2):
                    col = BRASS_HI if (x + y) % 8 < 4 else BRASS                                     # rivet lines along every plate edge
                if y == vent_row and 1 < x < fw - 2:
                    col, glow = (EMBER if x % 2 else IRON_LO), (EMBER if x % 2 else None)   # heat vent slit
                if big and face not in ("up", "down") and y > 0 and y % 8 == 0 and 0 < x < fw - 1 and y != vent_row:
                    col = IRON_LO
            elif mat == "brass":
                col = BRASS
                if n < 0.25: col = BRASS_HI
                elif n < 0.45: col = BRASS_LO
                if edge_tl: col = BRASS_HI
                if edge_br: col = BRASS_LO
                if fh >= 4 and y == fh // 2 and 0 < x < fw - 1: col = BRASS_LO
            elif mat == "copper":
                col = COPPER_HI if y == 0 or x == 0 else (COPPER if n > 0.3 else COPPER_LO)
            elif mat == "steel":
                col = STEEL_HI if x % 2 == 0 else STEEL
            elif mat == "stack":
                col = IRON if n > 0.25 else IRON_HI
                if y % 6 == 0: col = BRASS                             # brass bands
                if face == "up": col = DARK_LO if 0 < x < fw - 1 and 0 < y < fh - 1 else IRON_LO
                if y >= fh - 2 and face != "up": col = mix(col, (10, 10, 10), 0.5)  # soot at the bottom
            elif mat == "grille":
                col = (EMBER if (x + y) % 3 else EMBER_HI)
                if y % 2 == 1 or x in (0, fw - 1): col = IRON_LO       # bars
                else: glow = col
            elif mat == "gauge":
                cx, cy = (fw - 1) / 2, (fh - 1) / 2
                d = math.hypot(x - cx, y - cy)
                col = BRASS if d > 1.8 else (230, 224, 200)
                if d <= 1.8 and abs((x - cx) + (y - cy)) < 0.6 and x >= cx: col = (200, 20, 20)  # needle in the red
            elif mat == "lens":
                col = EMBER_HI if (x, y) == (0, 0) else EMBER
                glow = col
            elif mat == "skull":
                col = mix(BONE_C, IRON, 0.55)
                if n < 0.3: col = mix(col, IRON_LO, 0.4)
                if y == 0: col = IRON_LO
            elif mat == "spike":
                col = mix(IRON_HI, DARK_LO, y / max(1, fh - 1))
                if face == "up": col = STEEL
            elif mat == "blade":
                col = mix((150, 156, 160), (90, 96, 100), y / max(1, fh - 1))
                if x == 0 or face == "north": col = (205, 210, 214)
                if y > fh * 0.6 and n < 0.25: col = (110, 24, 18)
            elif mat == "claw":
                col = mix(DARK_HI, DARK_LO, y / max(1, fh - 1))
                if y >= fh - 2: col = EMBER; glow = col
            elif mat == "dark":
                col = DARK if n > 0.25 else DARK_HI
                if x % 3 == 0: col = mix(col, BRASS_LO, 0.4)          # cables and struts
                if edge_br: col = DARK_LO
            elif mat == "ember":
                col = EMBER if n < 0.6 else EMBER_HI
                glow = col
            elif mat == "stormcore":
                s = math.sin(x * 0.9 + y * 0.6) * 0.5 + 0.5
                col = mix((22, 24, 30), (70, 74, 86), s)
                a = 225
                if n < 0.05: col, glow = EMBER, EMBER
            elif mat == "storm":
                s = math.sin(x * 1.3 - y * 0.8) * 0.5 + 0.5
                col = mix((40, 42, 52), (96, 100, 116), s)
                a = 200 if n < 0.75 else 130
            else:
                col = (255, 0, 255)
            px[fx + x, fy + y] = (*col, a)
            if glow is not None:
                gx[fx + x, fy + y] = (*glow, 255 if mat in ("grille", "lens") else 220)


def paint(img, glow):
    px, gx = img.load(), glow.load()
    for i, c in enumerate(CUBES):
        for j, (face, rect) in enumerate(face_rects(c).items()):
            paint_face(px, gx, rect, c["mat"], face, i * 7 + j)


# ----------------------------------------------------------------------------------------------- preview (software render, to check without the game)

def rot_matrix(rx, ry, rz):
    rx, ry, rz = (math.radians(v) for v in (rx, ry, rz))
    cx, sx, cy, sy, cz, sz = math.cos(rx), math.sin(rx), math.cos(ry), math.sin(ry), math.cos(rz), math.sin(rz)
    X = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    Y = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]
    Z = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]
    mm = lambda A, B: [[sum(A[i][k] * B[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
    return mm(mm(X, Y), Z)


def apply(M, p):
    return [sum(M[i][k] * p[k] for k in range(3)) for i in range(3)]


def bone_chain(name):
    by = {b["name"]: b for b in BONES}
    chain = []
    while name:
        chain.append(by[name])
        name = by[name]["parent"]
    return chain  # innermost first


def preview(img, path, views=((0, 8), (35, 10), (145, 10), (90, 6)), scale=4):
    """Renders the model from a few angles (textured, flat-shaded) so changes can be checked without starting the game.
    Bone rest rotations are applied the way GeckoLib does (x/y negated for Bedrock geometry)."""
    from PIL import ImageDraw
    tex = img.load()
    W, H = 400, 440
    out = Image.new("RGB", (W * len(views), H), (24, 22, 26))
    dr = ImageDraw.Draw(out)
    for vi, (yaw, pitch) in enumerate(views):
        cam = rot_matrix(pitch, yaw, 0)
        polys = []
        for c in CUBES:
            ox, oy, oz = c["origin"]
            w, h, d = c["size"]
            R = rot_matrix(*c["rotation"]) if c["rotation"] else None
            piv = c["pivot"] or [0, 0, 0]
            chain = [(rot_matrix(-b["rotation"][0], b["rotation"][1], b["rotation"][2]), b["pivot"]) for b in bone_chain(c["bone"]) if b["rotation"]]
            rects = face_rects(c)
            faces = {
                "north": ((ox + w, oy + h, oz), (-1, 0, 0), (0, -1, 0), w, h, (0, 0, -1)),
                "south": ((ox, oy + h, oz + d), (1, 0, 0), (0, -1, 0), w, h, (0, 0, 1)),
                "east": ((ox, oy + h, oz), (0, 0, 1), (0, -1, 0), d, h, (-1, 0, 0)),
                "west": ((ox + w, oy + h, oz + d), (0, 0, -1), (0, -1, 0), d, h, (1, 0, 0)),
                "up": ((ox + w, oy + h, oz + d), (-1, 0, 0), (0, 0, -1), w, d, (0, 1, 0)),
                "down": ((ox + w, oy, oz), (-1, 0, 0), (0, 0, 1), w, d, (0, -1, 0)),
            }

            def tf(p, vec=False):
                for M, pv in ([(R, piv)] if R else []) + chain:
                    if vec:
                        p = apply(M, p)
                    else:
                        q = apply(M, [p[i] - pv[i] for i in range(3)])
                        p = [q[i] + pv[i] for i in range(3)]
                return apply(cam, p)

            for fname, (o, ua, va, fw, fh, nrm) in faces.items():
                rx, ry, _, _ = rects[fname]
                n = tf(list(nrm), vec=True)
                if n[2] > 0.05:
                    continue
                shade = 0.6 + 0.4 * max(0.0, min(1.0, -n[2] * 0.5 + n[1] * 0.6 + 0.3))
                for ty in range(fh):
                    for tx in range(fw):
                        col = tex[rx + tx, ry + ty]
                        if col[3] == 0:
                            continue
                        corners = [tf([o[i] + ua[i] * (tx + du) + va[i] * (ty + dv) for i in range(3)])
                                   for du, dv in ((0, 0), (1, 0), (1, 1), (0, 1))]
                        z = sum(cc[2] for cc in corners) / 4
                        polys.append((z, [(W * vi + W / 2 + cc[0] * scale, H - 30 - cc[1] * scale) for cc in corners],
                                      tuple(int(v * shade) for v in col[:3])))
        polys.sort(key=lambda t: -t[0])
        for _, pts, col in polys:
            dr.polygon(pts, fill=col)
    out.save(path)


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
    for i, mul in enumerate((1.2, -0.9, 0.7, -0.5)):
        bones.setdefault(f"vortex_{i}", {})[ROT] = spin_frames(length, vortex_speed * mul, i * 30)
    gear_speed = 90 + vortex_speed * 0.25
    for g, axis, mul in (("gear_back", 2, 1.0), ("gear_left", 0, -1.0), ("gear_right", 0, 1.0)):
        steps = max(2, int(length * 4) + 1)
        bones.setdefault(g, {})[ROT] = {f"{length * k / (steps - 1):.4f}": [gear_speed * mul * length * k / (steps - 1) if axis == ax else 0 for ax in range(3)]
                                        for k in range(steps)}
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
        if b["rotation"]:
            bj["rotation"] = b["rotation"]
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
                "rotation": [-(b["rotation"] or [0, 0, 0])[0], -(b["rotation"] or [0, 0, 0])[1], (b["rotation"] or [0, 0, 0])[2]],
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
    if os.environ.get("PREVIEW"):
        preview(img, os.environ["PREVIEW"])
    print(f"{len(BONES)} bones, {len(CUBES)} cubes, {len(A)} animations")


if __name__ == "__main__":
    main()
