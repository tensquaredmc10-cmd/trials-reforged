#!/usr/bin/env python3
"""
Generates every structure template (.nbt), jigsaw pool, the structure + structure_set JSON, trial spawner configs,
and the size / rarity / spawner-key data packs for Trials Reforged.

    pip install nbtlib
    python3 tools/gen_structures.py

Layout (all vanilla blocks except the mod's mechanism blocks):

    atrium (start, Y -30) --N--> Wind Wing     corridor > room > corridor > room > corridor > room > corridor > wing core
                          --E--> Copper Forge  (each wing rises / sinks / stays level on its own)
                          --S--> Flooded Vault
                          --W--> Collapsed Maze
                          --down--> shaft --> sealed boss arena (floor at Y -57, near bedrock)
    every room has two optional side connectors -> secret rooms, supply rooms, ambush dead ends (or a tuff plug)

Coordinates inside a template: x = east, y = up, z = south. Rooms are entered from their north face.
"""
import json
import os
import random
import zlib
import nbtlib
from nbtlib import Compound, List, Int, String, Byte, Float

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources")
DATA = os.path.join(ROOT, "data")
NS = "trialsreforged"
DATA_VERSION = 3955  # 1.21.1 format; the game's DataFixer upgrades it on load (all blocks used exist since 1.21)
ENTRY = f"{NS}:entry"   # every piece's inbound connector
EXIT = f"{NS}:exit"     # outbound connectors: they target ENTRY, and nothing targets them
EMPTY = "minecraft:empty"

WINGS = ["wind", "forge", "flooded", "maze"]
THEME = {"wind": "wind", "forge": "forge", "flooded": "flooded", "maze": "maze"}

rng = random.Random(1221)


# ============================================================================ template builder

def parse_state(s):
    if "[" in s:
        name, props = s[:-1].split("[", 1)
        pd = dict(kv.split("=") for kv in props.split(","))
    else:
        name, pd = s, {}
    if ":" not in name:
        name = "minecraft:" + name
    return name, pd


class T:
    def __init__(self, w, h, d, fill="minecraft:air"):
        self.w, self.h, self.d = w, h, d
        self.blocks = {}
        self.theme = None   # set by room_shell / corridors / side rooms: save() then dresses the shell (see dress())
        if fill:
            self.fill(0, 0, 0, w - 1, h - 1, d - 1, fill)

    def inside(self, x, y, z):
        return 0 <= x < self.w and 0 <= y < self.h and 0 <= z < self.d

    def set(self, x, y, z, state, nbt=None):
        if self.inside(x, y, z):
            self.blocks[(x, y, z)] = (state, nbt)

    def get(self, x, y, z):
        return self.blocks.get((x, y, z), ("minecraft:air", None))[0]

    def fill(self, x0, y0, z0, x1, y1, z1, state, nbt=None):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.set(x, y, z, state, nbt)

    def box(self, x0, y0, z0, x1, y1, z1, wall, floor=None, ceil=None):
        """Hollow box: walls, floor, ceiling; air inside."""
        self.fill(x0, y0, z0, x1, y1, z1, wall)
        self.fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, "air")
        if floor:
            self.fill(x0 + 1, y0, z0 + 1, x1 - 1, y0, z1 - 1, floor)
        if ceil:
            self.fill(x0 + 1, y1, z0 + 1, x1 - 1, y1, z1 - 1, ceil)

    def jigsaw(self, x, y, z, orientation, pool=EMPTY, final="minecraft:air", joint="rollable", priority=0):
        self.set(x, y, z, f"jigsaw[orientation={orientation}]", {
            "id": "minecraft:jigsaw", "name": ENTRY if pool == EMPTY else EXIT, "target": ENTRY, "pool": pool,
            "final_state": final, "joint": joint,
            "placement_priority": priority, "selection_priority": priority,
        })

    def save(self, rel):
        if self.theme:
            dress(self, self.theme)
        path = os.path.join(DATA, NS, "structure", rel + ".nbt")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        palette, index, blocks = [], {}, []
        for (x, y, z), (state, nbt) in sorted(self.blocks.items()):
            if state not in index:
                name, props = parse_state(state)
                entry = Compound({"Name": String(name)})
                if props:
                    entry["Properties"] = Compound({k: String(v) for k, v in props.items()})
                index[state] = len(palette)
                palette.append(entry)
            b = Compound({"pos": List[Int]([Int(x), Int(y), Int(z)]), "state": Int(index[state])})
            if nbt is not None:
                b["nbt"] = to_nbt(nbt)
            blocks.append(b)
        root = Compound({
            "DataVersion": Int(DATA_VERSION),
            "size": List[Int]([Int(self.w), Int(self.h), Int(self.d)]),
            "palette": List[Compound](palette),
            "blocks": List[Compound](blocks),
            "entities": List[Compound]([]),
        })
        nbtlib.File(root, root_name="").save(path, gzipped=True)
        return f"{NS}:{rel}"


def to_nbt(v):
    if isinstance(v, bool):
        return Byte(1 if v else 0)
    if isinstance(v, int):
        return Int(v)
    if isinstance(v, float):
        return Float(v)
    if isinstance(v, str):
        return String(v)
    if isinstance(v, dict):
        return Compound({k: to_nbt(x) for k, x in v.items()})
    if isinstance(v, list):
        if not v:
            return List[Compound]([])
        items = [to_nbt(x) for x in v]
        return List[type(items[0])](items)
    raise TypeError(v)


# ============================================================================ palettes and pieces of furniture

PAL = {
    "wind":    dict(wall="tuff_bricks", accent="chiseled_tuff_bricks", floor="polished_tuff", trim="waxed_oxidized_cut_copper", pillar="waxed_oxidized_copper", light="waxed_oxidized_copper_bulb[lit=true,powered=false]"),
    "forge":   dict(wall="tuff_bricks", accent="waxed_chiseled_copper", floor="polished_tuff", trim="waxed_cut_copper", pillar="waxed_copper_block", light="waxed_copper_bulb[lit=true,powered=false]"),
    "flooded": dict(wall="tuff_bricks", accent="chiseled_tuff", floor="tuff_bricks", trim="waxed_weathered_cut_copper", pillar="waxed_weathered_copper", light="waxed_weathered_copper_bulb[lit=true,powered=false]"),
    "maze":    dict(wall="tuff_bricks", accent="chiseled_tuff", floor="tuff", trim="waxed_exposed_cut_copper", pillar="polished_tuff", light="waxed_exposed_copper_bulb[lit=true,powered=false]"),
    "atrium":  dict(wall="tuff_bricks", accent="chiseled_tuff_bricks", floor="polished_tuff", trim="waxed_cut_copper", pillar="waxed_copper_block", light="waxed_copper_bulb[lit=true,powered=false]"),
    "arena":   dict(wall="tuff_bricks", accent="waxed_oxidized_chiseled_copper", floor="polished_tuff", trim="waxed_oxidized_cut_copper", pillar="waxed_oxidized_copper", light="waxed_oxidized_copper_bulb[lit=true,powered=false]"),
}
WARDED = f"{NS}:warded_tuff_bricks"
CRACKED = f"{NS}:cracked_tuff_bricks"
BRITTLE = f"{NS}:brittle_tuff[stage=0]"


def gate(kind, open_=False):
    return f"{NS}:trial_gate[kind={kind},open={'true' if open_ else 'false'}]"


def emitter(theme):
    return f"{NS}:ambient_emitter[theme={theme}]"


def puzzle(t, x, y, z, ptype, radius=9, secret=False):
    t.set(x, y, z, f"{NS}:puzzle_controller", {"id": f"{NS}:puzzle_controller", "Puzzle": ptype, "Radius": radius, "Secret": secret})


def spawner(t, x, y, z, wing, mob):
    t.set(x, y, z, "trial_spawner[ominous=false,trial_spawner_state=inactive]", {
        "id": "minecraft:trial_spawner",
        "normal_config": f"{NS}:{wing}/{mob}",
        "ominous_config": f"{NS}:{wing}/{mob}_ominous",
        "required_player_range": 14,
        "target_cooldown_length": 36000,
    })


def chest(t, x, y, z, table, facing="north"):
    t.set(x, y, z, f"chest[facing={facing},type=single,waterlogged=false]",
          {"id": "minecraft:chest", "LootTable": f"minecraft:chests/trial_chambers/{table}", "LootTableSeed": rng.randrange(1 << 31)})


def barrel(t, x, y, z):
    """Secret barrel: holds a Trial Map to the next unexplored chamber (data/trialsreforged/loot_table/chests/secret_barrel.json)."""
    t.set(x, y, z, "barrel[facing=up,open=false]",
          {"id": "minecraft:barrel", "LootTable": f"{NS}:chests/secret_barrel", "LootTableSeed": rng.randrange(1 << 31)})


def vault(t, x, y, z, facing, ominous=False):
    cfg = {"loot_table": "minecraft:chests/trial_chambers/reward_ominous" if ominous else "minecraft:chests/trial_chambers/reward",
           "key_item": {"id": "minecraft:ominous_trial_key" if ominous else "minecraft:trial_key", "count": 1}}
    t.set(x, y, z, f"vault[facing={facing},ominous={'true' if ominous else 'false'},vault_state=inactive]",
          {"id": "minecraft:vault", "config": cfg})


def vent(t, x, y, z, facing, rng_=7, power=1.0, on=60, off=0):
    t.set(x, y, z, f"{NS}:wind_vent[facing={facing}]", {"id": f"{NS}:wind_vent", "Range": rng_, "Power": power, "OnTicks": on, "OffTicks": off})


def ambush(t, x, y, z, wing, count=3):
    t.set(x, y, z, f"{NS}:ambush_trigger", {"id": f"{NS}:ambush_trigger", "Wing": wing, "Count": count})


def alcove_north_wall(t, cx, y, zwall, p, ominous=True):
    """A warded vault alcove built against the room's south wall (zwall = the wall's z), opening north behind a LOCK gate.
    Holds a normal vault and (optionally) an ominous vault."""
    # shell 7 wide, 5 tall, 3 deep
    t.fill(cx - 3, y, zwall - 3, cx + 3, y + 4, zwall - 1, WARDED)
    t.fill(cx - 2, y + 1, zwall - 2, cx + 2, y + 3, zwall - 1, "air")
    t.fill(cx - 2, y, zwall - 2, cx + 2, y, zwall - 1, p["trim"])
    vault(t, cx - 1, y + 1, zwall - 1, "north")
    if ominous:
        vault(t, cx + 1, y + 1, zwall - 1, "north", ominous=True)
    t.set(cx, y + 1, zwall - 1, "lantern[hanging=false,waterlogged=false]")  # not a bulb, so it never joins a bulb puzzle
    t.fill(cx - 2, y + 1, zwall - 3, cx + 2, y + 3, zwall - 3, gate("lock"))


GRATE = {"wind": "waxed_oxidized_copper_grate", "forge": "waxed_copper_grate", "flooded": "waxed_weathered_copper_grate",
         "maze": "waxed_exposed_copper_grate", "atrium": "waxed_copper_grate", "arena": "waxed_oxidized_copper_grate"}
CHISELED_COPPER = {"wind": "waxed_oxidized_chiseled_copper", "forge": "waxed_chiseled_copper", "flooded": "waxed_weathered_chiseled_copper",
                   "maze": "waxed_exposed_chiseled_copper", "atrium": "waxed_chiseled_copper", "arena": "waxed_oxidized_chiseled_copper"}
SHELL_WALLS = ("minecraft:tuff_bricks", "tuff_bricks")


def _is(state, *names):
    base = state.split("[")[0]
    if not base.startswith("minecraft:") and ":" not in base:
        base = "minecraft:" + base
    return any(base == (n if ":" in n else "minecraft:" + n) for n in names)


def dress(t, theme):
    """Turns a plain tuff box into vanilla-style trial chamber architecture, the way Mojang's own chambers are built:
    a polished-tuff base course and top course, chiseled-tuff-brick pilasters, a copper band, copper-grate vent panels,
    a stair cornice under the ceiling, copper beams across the ceiling, and a bordered floor with chiseled studs and
    copper inlays. It only restyles plain shell blocks (walls, floor, ceiling) after the room is finished, so doors,
    jigsaws, puzzles, spawners, vaults and every mechanism stay exactly where the room put them. Pilasters only step out
    into the room where the whole column is empty, the floor under it is solid, and nothing moves nearby."""
    p = PAL[theme]
    w, h, d = t.w, t.h, t.d
    wall = p["wall"]
    trim = p["trim"]
    grate = f"{GRATE[theme]}[waterlogged=false]"
    chis_cu = CHISELED_COPPER[theme]
    has_moving = any(_is(st, "piston", "sticky_piston") or st.startswith(f"{NS}:brittle_tuff") for (st, _) in t.blocks.values())
    rnd = random.Random(w * 131 + h * 17 + d)

    def boundary_u(x, z):
        """Position along the wall, or None when not on a side wall."""
        if x == 0 or x == w - 1:
            return z
        if z == 0 or z == d - 1:
            return x
        return None

    def wall_ok(x, y, z):
        return _is(t.get(x, y, z), wall)

    # ---- walls
    for (x, y, z), (st, nbt) in list(t.blocks.items()):
        if nbt is not None or y <= 0 or y >= h - 1 or not _is(st, wall):
            continue
        u = boundary_u(x, z)
        if u is None:
            continue
        span = d if (x == 0 or x == w - 1) else w
        if u <= 0 or u >= span - 1:
            continue   # the corners stay plain tuff bricks
        pil = u % 6 == 3
        if y == 1:
            new = "chiseled_tuff" if pil else "polished_tuff"
        elif y == h - 2:
            new = "polished_tuff"
        elif pil:
            new = chis_cu if y == h // 2 else "chiseled_tuff_bricks"
        elif h >= 9 and y == 4:
            new = trim
        elif h >= 11 and 6 <= y <= h - 4 and (u // 6) % 2 == 0 and u % 6 in (2, 4):
            new = grate
        elif theme == "maze" and rnd.random() < 0.10:
            new = rnd.choice(("tuff", "cobbled_deepslate", "chiseled_tuff"))
        else:
            continue
        t.blocks[(x, y, z)] = (new, None)

    # ---- floor: tuff-brick border, chiseled tuff studs, copper inlays along the centre lines
    cx, cz = w // 2, d // 2
    for x in range(1, w - 1):
        for z in range(1, d - 1):
            st = t.get(x, 0, z)
            if not _is(st, p["floor"], p["accent"]) or (x, 0, z) in t.blocks and t.blocks[(x, 0, z)][1] is not None:
                continue
            if x in (1, w - 2) or z in (1, d - 2):
                new = "tuff_bricks" if not _is(p["floor"], "tuff_bricks") else "polished_tuff"
            elif x % 4 == 2 and z % 4 == 2:
                new = "chiseled_tuff"
            elif (x == cx or z == cz) and min(w, d) >= 9:
                new = trim
            else:
                new = p["floor"]
            t.blocks[(x, 0, z)] = (new, None)

    # ---- ceiling: copper beams on a 4-grid, polished tuff between
    for x in range(1, w - 1):
        for z in range(1, d - 1):
            if not wall_ok(x, h - 1, z):
                continue
            if x % 4 == 0 and z % 4 == 0:
                new = p["pillar"]
            elif x % 4 == 0 or z % 4 == 0:
                new = trim
            else:
                new = "polished_tuff"
            t.blocks[(x, h - 1, z)] = (new, None)

    # ---- cornice: upside-down tuff brick stairs along the top of every wall (only into empty cells)
    if h >= 7:
        y = h - 2
        for x in range(1, w - 1):
            for z in range(1, d - 1):
                face = None
                if z == 1: face = "north"
                elif z == d - 2: face = "south"
                elif x == 1: face = "west"
                elif x == w - 2: face = "east"
                if face is None:
                    continue
                st = t.get(x, y, z)
                if not (_is(st, "air") or st == trim) or (x in (1, w - 2) and z in (1, d - 2)):
                    continue
                t.blocks[(x, y, z)] = (f"tuff_brick_stairs[facing={face},half=top,shape=straight,waterlogged=false]", None)

    # ---- pilasters stepping out of the wall (depth, so the room stops reading as a box)
    if has_moving or h < 7:
        return
    for (x, z, dx, dz) in [(1, zz, 1, 0) for zz in range(2, d - 2)] + [(w - 2, zz, -1, 0) for zz in range(2, d - 2)] \
            + [(xx, 1, 0, 1) for xx in range(2, w - 2)] + [(xx, d - 2, 0, -1) for xx in range(2, w - 2)]:
        u = z if dx else x
        if u % 6 != 3:
            continue
        wx, wz = x - dx, z - dz        # the wall cell behind it
        if not all(_is(t.get(wx, yy, wz), "chiseled_tuff_bricks", "chiseled_tuff", "polished_tuff", chis_cu) for yy in range(1, h - 2)):
            continue                    # a doorway or something special in the wall here
        if not all(_is(t.get(x, yy, z), "air") for yy in range(1, h - 2)):
            continue
        if not all(_is(t.get(x + dx, yy, z + dz), "air") for yy in range(1, 4)):
            continue                    # keep the walkway in front clear
        below = t.get(x, 0, z)
        if _is(below, "air", "water") or "brittle" in below or "jigsaw" in below:
            continue
        if any(not _is(t.get(x + a, yy, z + b), "air", "chiseled_tuff_bricks", "polished_tuff", "chiseled_tuff", chis_cu, wall, trim)
               and "stairs" not in t.get(x + a, yy, z + b)
               for yy in range(1, h - 2) for (a, b) in ((dz, dx), (-dz, -dx))):
            continue                    # something useful (a ladder, a lever, a chest) sits right beside it
        t.set(x, 1, z, "polished_tuff")
        for yy in range(2, h - 2):
            t.set(x, yy, z, chis_cu if yy == h // 2 else "chiseled_tuff_bricks")
        # a decorated pot beside some pilasters (Not Enough Trials-style corridors lined with pots)
        if rnd.random() < 0.45:
            for (a, b) in ((dz, dx), (-dz, -dx)):
                px, pz = x + a, z + b
                face = {(1, 0): "east", (-1, 0): "west", (0, 1): "south", (0, -1): "north"}[(dx, dz)]
                if 1 <= px < w - 1 and 1 <= pz < d - 1 and _is(t.get(px, 1, pz), "air") and _is(t.get(px + dx, 1, pz + dz), "air") \
                        and not _is(t.get(px, 0, pz), "air", "water") and "brittle" not in t.get(px, 0, pz):
                    t.set(px, 1, pz, f"decorated_pot[facing={face},cracked=false,waterlogged=false]")
                    break
    dress_shape(t, theme, rnd)


def _shell_like(state, theme):
    """Plain dressing blocks we may restyle again (never mechanisms)."""
    p = PAL[theme]
    return _is(state, p["wall"], "polished_tuff", "chiseled_tuff", "chiseled_tuff_bricks", "tuff", "cobbled_deepslate",
               p["trim"], GRATE[theme], CHISELED_COPPER[theme])


def dress_shape(t, theme, rnd):
    """Second pass: shape, so rooms stop reading as boxes. Chamfered corners, framed doorways, a gear relief in the
    big walls, a stepped (coffered) ceiling edge, and hanging chains with lanterns in rooms with open air to spare."""
    p = PAL[theme]
    w, h, d = t.w, t.h, t.d
    trim = p["trim"]
    chis_cu = CHISELED_COPPER[theme]
    has_vents = any(st.startswith(f"{NS}:wind_vent") for (st, _) in t.blocks.values())

    # ---- chamfered corners: the floor plan becomes an octagon (only where the whole column is empty)
    if min(w, d) >= 11 and h >= 7:
        for (cx0, cz0, sx, sz) in ((1, 1, 1, 1), (w - 2, 1, -1, 1), (1, d - 2, 1, -1), (w - 2, d - 2, -1, -1)):
            for (a, b) in ((1, 0), (0, 1), (1, 1), (2, 0), (0, 2)):
                x, z = cx0 + sx * a, cz0 + sz * b
                col = [t.get(x, y, z) for y in range(1, h - 1)]
                if all(_is(c, "air") or "stairs" in c or c == trim for c in col) and not _is(t.get(x, 0, z), "air", "water"):
                    for y in range(1, h - 1):
                        if y == 1:
                            st = "polished_tuff"
                        elif y == h - 2:
                            st = "polished_tuff"
                        elif (a, b) == (1, 1):
                            st = chis_cu if y == h // 2 else "chiseled_tuff_bricks"
                        else:
                            st = p["wall"]
                        t.set(x, y, z, st)

    # ---- framed doorways: copper jambs and a chiseled copper keystone round every opening in the outer wall
    def on_wall(x, z):
        return x in (0, w - 1) or z in (0, d - 1)

    openings = [(x, y, z) for (x, y, z), (st, nbt) in list(t.blocks.items())
                if on_wall(x, z) and 1 <= y < h - 1 and (_is(st, "air") or "jigsaw" in st)]
    for (x, y, z) in openings:
        along = [(1, 0), (-1, 0)] if z in (0, d - 1) else [(0, 1), (0, -1)]
        for (a, b) in along:
            nx, nz = x + a, z + b
            if 0 <= nx < w and 0 <= nz < d and on_wall(nx, nz) and _shell_like(t.get(nx, y, nz), theme):
                t.blocks[(nx, y, nz)] = ("waxed_oxidized_cut_copper" if theme in ("wind", "arena") else trim, None)
        if _shell_like(t.get(x, y + 1, z), theme) and on_wall(x, z):
            t.blocks[(x, y + 1, z)] = (chis_cu, None)

    # ---- gear reliefs in tall walls: a copper ring with a chiseled hub and four grate teeth (original motif)
    if h >= 13:
        ring = [(0, 1), (0, 2), (0, 3), (4, 1), (4, 2), (4, 3), (1, 0), (2, 0), (3, 0), (1, 4), (2, 4), (3, 4)]
        teeth = [(2, -1), (2, 5), (-1, 2), (5, 2)]
        for side in ("n", "s", "w", "e"):
            span = w if side in ("n", "s") else d
            for bay in range(0, span, 12):
                u0 = bay + 4
                if u0 + 4 >= span - 1:
                    continue
                y0 = 6

                def cell(du, dy):
                    u = u0 + du
                    if side == "n": return (u, y0 + dy, 0)
                    if side == "s": return (u, y0 + dy, d - 1)
                    if side == "w": return (0, y0 + dy, u)
                    return (w - 1, y0 + dy, u)
                cells = [cell(du, dy) for du in range(-1, 6) for dy in range(-1, 6)]
                if not all(0 < c[1] < h - 2 and _shell_like(t.get(*c), theme) for c in cells):
                    continue
                for du in range(0, 5):
                    for dy in range(0, 5):
                        t.set(*cell(du, dy), "polished_tuff")
                for (du, dy) in ring:
                    t.set(*cell(du, dy), trim)
                for (du, dy) in teeth:
                    t.set(*cell(du, dy), f"{GRATE[theme]}[waterlogged=false]")
                t.set(*cell(2, 2), chis_cu)

    # ---- hanging chains and lanterns where there's open air (not in wind-vent parkour rooms)
    if not has_vents and min(w, d) >= 15 and h >= 10:
        for (x, z) in ((5, 5), (w - 6, 5), (5, d - 6), (w - 6, d - 6)):
            col = [t.get(x, y, z) for y in range(1, h - 1)]
            if all(_is(c, "air") for c in col):
                for y in range(h - 2, h - 4, -1):
                    t.set(x, y, z, "chain[axis=y,waterlogged=false]")
                t.set(x, h - 4, z, "lantern[hanging=true,waterlogged=false]")


def room_shell(t, theme, door_n=None, door_s=None, door_w=True, door_e=True, floor_y=0):
    """Tuff room with pillars, copper trim, copper bulb lights, an ambient vent and doorways. Returns the palette.
    dress() restyles the shell into vanilla-style trial chamber architecture when the template is saved."""
    t.theme = theme
    p = PAL[theme]
    w, h, d = t.w, t.h, t.d
    t.box(0, 0, 0, w - 1, h - 1, d - 1, p["wall"], floor=p["floor"], ceil=p["wall"])
    # floor pattern
    for x in range(1, w - 1):
        for z in range(1, d - 1):
            if (x + z) % 6 == 0:
                t.set(x, floor_y, z, p["accent"] if floor_y == 0 else t.get(x, floor_y, z))
    # pillars and trim
    for (x, z) in [(1, 1), (w - 2, 1), (1, d - 2), (w - 2, d - 2)]:
        t.fill(x, 1, z, x, h - 2, z, p["pillar"])
    for x in range(1, w - 1):
        t.set(x, h - 2, 1, p["trim"]); t.set(x, h - 2, d - 2, p["trim"])
    for z in range(1, d - 1):
        t.set(1, h - 2, z, p["trim"]); t.set(w - 2, h - 2, z, p["trim"])
    for x in range(1, w - 1, 6):
        t.fill(x, 1, 0, x, h - 2, 0, p["accent"]); t.fill(x, 1, d - 1, x, h - 2, d - 1, p["accent"])
    # copper bulb lights in the ceiling + the ambient vent
    for x in range(4, w - 3, 5):
        for z in range(4, d - 3, 5):
            t.set(x, h - 1, z, p["light"])
    t.set(w // 2, h - 1, d // 2, emitter(theme if theme in ("wind", "forge", "flooded", "maze", "atrium", "arena") else "atrium"))
    cx = w // 2
    if door_n is not None:
        t.fill(cx - 1, door_n, 0, cx + 1, door_n + 2, 0, "air")
    if door_s is not None:
        t.fill(cx - 1, door_s, d - 1, cx + 1, door_s + 2, d - 1, "air")
    cz = d // 2
    if door_w:
        t.fill(0, 1, cz - 1, 0, 3, cz + 1, "air")
    if door_e:
        t.fill(w - 1, 1, cz - 1, w - 1, 3, cz + 1, "air")
    return p


def room_links(t, wing, step, entry_y=1, exit_y=1, sides=True, exit_=True):
    entry_y = 1 if entry_y is None else entry_y
    cx, cz = t.w // 2, t.d // 2
    t.jigsaw(cx, entry_y, 0, "north_up")
    if exit_:
        t.jigsaw(cx, exit_y, t.d - 1, "south_up", pool=f"{NS}:{wing}/side", priority=5)
    if sides:
        t.jigsaw(0, 1, cz, "west_up", pool=f"{NS}:{wing}/side")
        t.jigsaw(t.w - 1, 1, cz, "east_up", pool=f"{NS}:{wing}/side")


def ledge(t, y, z0, z1, p):
    """Solid walkway strip across the room width at floor height y (entry or exit landing)."""
    t.fill(1, 0, z0, t.w - 2, y - 1, z1, p["floor"])


# ============================================================================ rooms (19 x H x 19)

W = D = 19


def room_wind_tunnel(wing, step):
    """Breeze wind-tunnel parkour: pillars over a shallow pool, side vents shove you across, an updraft lifts you to the exit."""
    t = T(W, 15, D)
    p = room_shell(t, "wind", door_n=1, door_s=7)
    t.fill(1, 0, 4, W - 2, 0, D - 5, "tuff")
    t.fill(1, 1, 4, W - 2, 1, D - 5, "water[level=0]")  # one-deep water: falling is safe
    ledge(t, 1, 1, 3, p)
    ledge(t, 7, D - 4, D - 2, p)
    t.fill(1, 1, D - 4, W - 2, 6, D - 2, p["floor"])
    pillars = [(5, 5), (12, 7), (6, 10), (13, 12)]
    for i, (x, z) in enumerate(pillars):
        t.fill(x - 1, 0, z - 1, x + 1, 2 + i, z + 1, p["pillar"])
        t.fill(x - 1, 2 + i, z - 1, x + 1, 2 + i, z + 1, p["trim"])
    # side vents in the walls push you between pillars (pulse on/off: time your jumps)
    vent(t, 0, 4, 7, "east", rng_=12, power=0.9, on=40, off=40)
    vent(t, W - 1, 5, 11, "west", rng_=12, power=0.9, on=40, off=40)
    # final updraft column up to the exit landing
    vent(t, 9, 1, 14, "up", rng_=8, power=1.2)
    t.fill(8, 0, 13, 10, 0, 15, p["trim"]); t.set(9, 0, 14, p["trim"])
    t.set(9, 1, 14, t.get(9, 1, 14))
    spawner(t, 3, 1, 2, wing, "breeze")
    room_links(t, wing, step, entry_y=1, exit_y=7)
    return t


def room_wind_targets(wing, step):
    """TARGETS puzzle: hit all four target blocks within five seconds (wind charges, arrows, anything) to open the vault."""
    t = T(W, 13, D)
    p = room_shell(t, "wind", door_n=1, door_s=1)
    targets = [(3, 6, 1), (15, 6, 1), (1, 8, 9), (W - 2, 8, 12)]
    for (x, y, z) in targets:
        t.set(x, y, z, "target[power=0]")
    t.fill(7, 1, 7, 11, 3, 11, p["pillar"])
    t.fill(7, 4, 7, 11, 4, 11, p["trim"])
    vent(t, 9, 4, 9, "up", rng_=6, power=0.6, on=20, off=60)
    spawner(t, 3, 1, 14, wing, "breeze")
    chest(t, 15, 1, 3, "supply", "west")
    alcove_north_wall(t, 14, 0, D - 1, p)
    puzzle(t, 9, 0, 9, "TARGETS", radius=9)
    room_links(t, wing, step)  # straight through: entry north, exit south, sides west/east
    return t


def room_wind_spire(wing, step):
    """A tall spire: a spiral of platforms with updrafts, two breeze/stray spawners, exit high up."""
    t = T(W, 19, D)
    p = room_shell(t, "wind", door_n=1, door_s=9)
    t.fill(8, 1, 8, 10, 17, 10, p["pillar"])
    plats = [(4, 2, 4), (13, 4, 5), (14, 6, 13), (5, 8, 14)]
    for (x, y, z) in plats:
        t.fill(x - 1, y, z - 1, x + 1, y, z + 1, p["trim"])
    for (x, y, z) in plats[:3]:
        vent(t, x, y, z, "up", rng_=3, power=0.8)
    t.fill(1, 1, D - 4, W - 2, 8, D - 2, p["floor"])
    spawner(t, 4, 3, 4, wing, "breeze")
    spawner(t, 14, 1, 3, wing, "stray")
    chest(t, 9, 9, 16, "corridor")
    room_links(t, wing, step, entry_y=1, exit_y=9)
    return t


def room_forge_pistons(wing, step):
    """Moving piston walls (they shift every 2.5 s) plus a LEVER_ORDER lock: pull the levers in rust order."""
    t = T(W, 13, D)
    p = room_shell(t, "forge", door_n=1, door_s=None, door_w=False)
    # three lanes of sticky pistons in the side walls; drivers sit in the wall behind each piston
    for z in (5, 8, 11):
        for x in (1,):
            t.set(x, 1, z, "sticky_piston[facing=east,extended=false]"); t.set(x + 1, 1, z, "waxed_copper_block")
            t.set(x, 2, z, "sticky_piston[facing=east,extended=false]"); t.set(x + 1, 2, z, "waxed_copper_block")
            t.set(0, 1, z, "air"); t.set(0, 2, z, "air")
        t.set(W - 2, 1, z + 1, "sticky_piston[facing=west,extended=false]"); t.set(W - 3, 1, z + 1, "waxed_copper_block")
        t.set(W - 2, 2, z + 1, "sticky_piston[facing=west,extended=false]"); t.set(W - 3, 2, z + 1, "waxed_copper_block")
        t.set(W - 1, 1, z + 1, "air"); t.set(W - 1, 2, z + 1, "air")
    # copper doors in a mid partition open and close with the walls
    t.fill(1, 1, 13, W - 2, 4, 13, p["wall"])
    for x in (5, 9, 13):
        t.set(x, 1, 13, "copper_door[facing=south,half=lower,hinge=left,open=false,powered=false]")
        t.set(x, 2, 13, "copper_door[facing=south,half=upper,hinge=left,open=false,powered=false]")
    puzzle(t, 9, 0, 6, "PISTON_MAZE", radius=9)
    # lever puzzle on the west side of the far zone: each lever hangs on copper at a different rust stage
    stages = ["waxed_copper_block", "waxed_exposed_copper", "waxed_weathered_copper", "waxed_oxidized_copper"]
    order = stages[:]
    rng.shuffle(order)
    for i, blk in enumerate(order):
        z = 14 + (i % 2) * 2
        x = 2 + i * 2
        t.set(x, 1, D - 4, blk)
        t.set(x, 2, D - 4, "lever[face=floor,facing=north,powered=false]")
    alcove_north_wall(t, 14, 0, D - 1, p)
    puzzle(t, 9, 0, 15, "LEVER_ORDER", radius=7)
    chest(t, 2, 1, 2, "supply", "east")
    spawner(t, 16, 1, 3, wing, "husk")
    t.fill(8, 1, D - 1, 10, 3, D - 1, "air")
    t.fill(W - 1, 1, 8, W - 1, 3, 10, "air")
    t.jigsaw(9, 1, 0, "north_up")
    t.jigsaw(9, 1, D - 1, "south_up", pool=f"{NS}:{wing}/side", priority=5)
    t.jigsaw(W - 1, 1, 9, "east_up", pool=f"{NS}:{wing}/side")
    return t


def room_forge_rust(wing, step):
    """RUST_FLOOR timer trap: the copper floor rusts through in ~4 s once you step on it. Half drops into water, half into an ambush pit."""
    t = T(W, 14, D)
    p = room_shell(t, "forge", door_n=4, door_s=4, door_w=False, door_e=False)
    t.fill(1, 0, 1, W - 2, 3, D - 2, "tuff")
    t.fill(1, 1, 4, W - 2, 2, D - 5, "air")
    t.fill(1, 1, 4, 9, 1, D - 5, "water[level=0]")        # west half: water
    t.fill(10, 0, 4, W - 2, 0, D - 5, "tuff_bricks")        # east half: ambush pit
    ambush(t, 14, 1, 9, wing, count=3)
    t.fill(10, 1, 4, 10, 2, D - 5, p["pillar"])
    t.fill(1, 3, 4, W - 2, 3, D - 5, "cut_copper")           # the floor that rusts (unwaxed on purpose)
    t.fill(1, 3, 1, W - 2, 3, 3, p["floor"]); t.fill(1, 3, D - 4, W - 2, 3, D - 2, p["floor"])
    for (x, z) in [(1, 4), (W - 2, 4), (1, D - 5), (W - 2, D - 5)]:
        t.fill(x, 1, z, x, 2, z, "ladder[facing=north,waterlogged=false]")
    t.fill(1, 1, 3, W - 2, 2, 3, "tuff_bricks")
    for x in (1, W - 2):
        t.fill(x, 1, 3, x, 2, 3, "tuff_bricks")
        t.fill(x, 1, 4, x, 2, 4, "ladder[facing=south,waterlogged=false]")
    puzzle(t, 9, 2, 9, "RUST_FLOOR", radius=9)
    t.set(9, 2, 9, f"{NS}:puzzle_controller", {"id": f"{NS}:puzzle_controller", "Puzzle": "RUST_FLOOR", "Radius": 9})
    spawner(t, 3, 4, 2, wing, "zombie")
    chest(t, 15, 4, 16, "corridor")
    room_links(t, wing, step, entry_y=4, exit_y=4, sides=False)
    return t


def room_forge_bulbs(wing, step):
    """LIGHTS_OUT: a 5 x 3 wall of copper bulbs. Right-click one to flip it and its neighbours. Light them all."""
    t = T(W, 13, D)
    p = room_shell(t, "forge", door_n=1, door_s=1)
    for x in range(7, 12):
        for y in range(2, 5):
            t.set(x, y, 3, "waxed_copper_bulb[lit=true,powered=false]")
    t.fill(6, 1, 2, 12, 5, 2, WARDED)
    t.fill(6, 1, 3, 6, 5, 3, p["trim"]); t.fill(12, 1, 3, 12, 5, 3, p["trim"])
    puzzle(t, 9, 0, 9, "LIGHTS_OUT", radius=9)  # reaches the bulb wall and the vault gate
    t.fill(4, 1, 8, 6, 2, 10, p["pillar"]); t.fill(12, 1, 8, 14, 2, 10, p["pillar"])
    spawner(t, 5, 3, 9, wing, "husk")
    spawner(t, 13, 3, 9, wing, "cave_spider")
    alcove_north_wall(t, 14, 0, D - 1, p)
    cx = t.w // 2
    t.jigsaw(cx, 1, 0, "north_up")
    t.fill(8, 1, D - 1, 10, 3, D - 1, "air")
    room_links(t, wing, step, entry_y=None)
    # the lit-wall LIGHTS_OUT puzzle must sit 4 blocks south of the room entrance: move the entry door to fit
    return t


def room_flooded_cistern(wing, step):
    """Half-flooded cistern with walkways and islands; BULB_CODE lock: match each bulb to the waxed one two blocks above it."""
    t = T(W, 14, D)
    p = room_shell(t, "flooded", door_n=4, door_s=1, door_w=False, door_e=False)
    t.fill(1, 1, 1, W - 2, 3, D - 2, "water[level=0]")
    t.fill(1, 0, 1, W - 2, 3, 3, p["floor"])            # entry landing at y 4
    t.fill(8, 0, 1, 10, 3, D - 2, p["floor"])           # central causeway
    t.fill(1, 0, D - 5, W - 2, 0, D - 2, p["floor"])    # exit floor at y 1
    t.fill(1, 1, D - 5, W - 2, 3, D - 2, "air")
    t.fill(1, 1, D - 6, W - 2, 3, D - 6, p["wall"]); t.fill(8, 1, D - 6, 10, 3, D - 6, "air")
    for i, x in enumerate((3, 5, 13, 15)):
        t.set(x, 4, 5, "waxed_weathered_copper_bulb[lit=false,powered=false]")   # input
        t.set(x, 5, 5, "tuff_bricks")
        t.set(x, 6, 5, "waxed_weathered_copper_bulb[lit=false,powered=false]")   # display (waxed: can't be clicked)
        t.fill(x, 0, 5, x, 3, 5, p["pillar"])
    # inputs must be plain (unwaxed) bulbs so players can tell them apart from the displays
    for x in (3, 5, 13, 15):
        t.set(x, 4, 5, "weathered_copper_bulb[lit=false,powered=false]")
    puzzle(t, 9, 3, 9, "BULB_CODE", radius=8)
    t.fill(4, 1, 10, 6, 3, 12, p["floor"]); spawner(t, 5, 4, 11, wing, "drowned")
    t.fill(12, 1, 10, 14, 3, 12, p["floor"]); spawner(t, 13, 4, 11, wing, "bogged")
    alcove_north_wall(t, 14, 0, D - 1, p)
    chest(t, 3, 1, D - 3, "supply", "east")
    t.fill(8, 1, D - 1, 10, 3, D - 1, "air")
    t.jigsaw(9, 4, 0, "north_up")
    t.jigsaw(9, 1, D - 1, "south_up", pool=f"{NS}:{wing}/side", priority=5)
    t.jigsaw(0, 4, 2, "west_up", pool=f"{NS}:{wing}/side"); t.fill(0, 4, 1, 0, 6, 3, "air")
    return t


def room_flooded_sluice(wing, step):
    """Sluice hall: lever order lock beside a flowing channel; drowned spawners under grates."""
    t = T(W, 13, D)
    p = room_shell(t, "flooded", door_n=1, door_s=1)
    t.fill(3, 0, 1, 5, 0, D - 2, "tuff")
    t.fill(3, 0, 1, 5, 0, D - 2, "water[level=0]")
    t.fill(13, 0, 1, 15, 0, D - 2, "water[level=0]")
    t.fill(3, 1, 1, 5, 1, D - 2, "waxed_weathered_copper_grate[waterlogged=false]")
    t.fill(13, 1, 1, 15, 1, D - 2, "waxed_weathered_copper_grate[waterlogged=false]")
    stages = ["waxed_copper_block", "waxed_exposed_copper", "waxed_weathered_copper", "waxed_oxidized_copper"]
    order = stages[:]
    rng.shuffle(order)
    for i, blk in enumerate(order):
        x = 7 + i * 2 - 1
        t.set(x, 1, 10, blk)
        t.set(x, 2, 10, "lever[face=floor,facing=north,powered=false]")
    puzzle(t, 9, 0, 10, "LEVER_ORDER", radius=8)
    spawner(t, 9, 1, 4, wing, "drowned")
    alcove_north_wall(t, 14, 0, D - 1, p)
    t.jigsaw(9, 1, 0, "north_up")
    t.fill(8, 1, D - 1, 10, 3, D - 1, "air")
    room_links(t, wing, step, entry_y=None)
    return t


def room_flooded_sunken(wing, step):
    """Sunken gallery: a brittle tuff walkway over deep water; it collapses under you. Exit is lower down."""
    t = T(W, 14, D)
    p = room_shell(t, "flooded", door_n=4, door_s=1, door_w=False, door_e=False)
    t.fill(1, 1, 1, W - 2, 2, D - 2, "water[level=0]")
    t.fill(1, 0, 1, W - 2, 3, 3, p["floor"])
    t.fill(1, 3, 4, W - 2, 3, D - 5, "air")
    for z in range(4, D - 5):
        for x in range(7, 12):
            t.set(x, 3, z, BRITTLE)
    t.fill(1, 0, D - 4, W - 2, 0, D - 2, p["floor"]); t.fill(1, 1, D - 4, W - 2, 3, D - 2, "air")
    t.fill(1, 1, D - 5, W - 2, 2, D - 5, p["floor"])
    for x in (2, W - 3):
        t.fill(x, 1, 4, x, 3, 4, "ladder[facing=south,waterlogged=true]")
    spawner(t, 2, 4, 2, wing, "bogged")
    chest(t, 16, 1, 16, "corridor")
    t.jigsaw(9, 4, 0, "north_up")
    t.jigsaw(9, 1, D - 1, "south_up", pool=f"{NS}:{wing}/side", priority=5)
    t.fill(0, 4, 1, 0, 6, 3, "air"); t.jigsaw(0, 4, 2, "west_up", pool=f"{NS}:{wing}/side")
    return t


def maze_grid(t, p, y0, h, seed):
    """Carves a random perfect maze (cells 2 apart) into a solid block of wall."""
    r = random.Random(seed)
    t.fill(1, y0, 1, t.w - 2, y0 + h - 1, t.d - 2, p["wall"])
    cells_x, cells_z = (t.w - 3) // 2, (t.d - 3) // 2
    seen = set()
    stack = [(0, 0)]
    seen.add((0, 0))
    def carve(cx, cz):
        t.fill(2 + cx * 2, y0, 2 + cz * 2, 2 + cx * 2, y0 + h - 1, 2 + cz * 2, "air")
    carve(0, 0)
    while stack:
        cx, cz = stack[-1]
        nbrs = [(cx + dx, cz + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))
                if 0 <= cx + dx < cells_x and 0 <= cz + dz < cells_z and (cx + dx, cz + dz) not in seen]
        if not nbrs:
            stack.pop()
            continue
        nx, nz = r.choice(nbrs)
        t.fill(2 + cx + nx, y0, 2 + cz + nz, 2 + cx + nx, y0 + h - 1, 2 + cz + nz, "air")
        carve(nx, nz)
        seen.add((nx, nz))
        stack.append((nx, nz))
    # a few extra openings so it isn't a single path, and some collapsed (cracked) walls
    for _ in range(8):
        x, z = r.randrange(2, t.w - 2), r.randrange(2, t.d - 2)
        if t.get(x, y0, z) != "minecraft:air":
            t.fill(x, y0, z, x, y0 + h - 1, z, CRACKED if r.random() < 0.5 else "air")


def room_maze(wing, step, seed):
    """Collapsed maze: twisting tuff corridors, brittle floor patches over an ambush crawlspace, ambush tiles."""
    t = T(W, 11, D)
    p = room_shell(t, "maze", door_n=4, door_s=4, door_w=False, door_e=False)
    t.fill(1, 1, 1, W - 2, 2, D - 2, "air")
    t.fill(1, 0, 1, W - 2, 0, D - 2, "tuff")
    t.fill(1, 3, 1, W - 2, 3, D - 2, p["floor"])
    maze_grid(t, p, 4, 3, seed)
    t.fill(8, 4, 1, 10, 6, 2, "air"); t.fill(8, 4, D - 3, 10, 6, D - 2, "air")
    r = random.Random(seed + 7)
    for _ in range(14):
        x, z = r.randrange(2, W - 2), r.randrange(2, D - 2)
        if t.get(x, 4, z) == "minecraft:air":
            t.set(x, 3, z, BRITTLE)
    for (x, z) in [(4, 4), (14, 14), (4, 14)]:
        ambush(t, x, 1, z, wing, count=2)
    for x in range(2, W - 2, 4):
        for z in range(2, D - 2, 4):
            t.fill(x, 1, z, x, 2, z, "tuff_bricks")
    t.set(9, 1, 9, "ladder[facing=north,waterlogged=false]"); t.set(9, 1, 10, "tuff_bricks"); t.set(9, 2, 9, "ladder[facing=north,waterlogged=false]"); t.set(9, 2, 10, "tuff_bricks")
    ambush(t, 9, 3, 6, wing, count=3)
    spawner(t, 2, 4, 2, wing, "spider")
    chest(t, 16, 4, 2, "intersection")
    room_links(t, wing, step, entry_y=4, exit_y=4, sides=False)
    return t


def room_maze_lights(wing, step):
    """Collapsed hall with a LIGHTS_OUT bulb pillar puzzle (4 x 3) guarding the vault."""
    t = T(W, 13, D)
    p = room_shell(t, "maze", door_n=1, door_s=1)
    for x in range(7, 11):
        for y in range(2, 5):
            t.set(x, y, 3, "waxed_exposed_copper_bulb[lit=true,powered=false]")
    t.fill(6, 1, 2, 11, 5, 2, WARDED)
    puzzle(t, 9, 0, 9, "LIGHTS_OUT", radius=9)
    r = random.Random(step * 31 + 5)
    for _ in range(18):
        x, z = r.randrange(2, W - 2), r.randrange(6, D - 5)
        t.fill(x, 1, z, x, r.randrange(1, 4), z, CRACKED if r.random() < 0.6 else "tuff")
    spawner(t, 4, 1, 12, wing, "zombie")
    spawner(t, 14, 1, 12, wing, "cave_spider")
    alcove_north_wall(t, 14, 0, D - 1, p)
    t.jigsaw(9, 1, 0, "north_up")
    t.fill(8, 1, D - 1, 10, 3, D - 1, "air")
    room_links(t, wing, step, entry_y=None)
    return t


def room_maze_ambush(wing, step):
    """Ambush hall: pillars, three ambush tiles and two spawners."""
    t = T(W, 12, D)
    p = room_shell(t, "maze", door_n=1, door_s=1)
    for x in (4, 9, 14):
        for z in (5, 13):
            t.fill(x, 1, z, x, 10, z, p["pillar"] if x != 9 else p["accent"])
    for (x, z) in [(6, 7), (12, 9), (9, 15)]:
        ambush(t, x, 0, z, wing, count=3)
    spawner(t, 2, 1, 9, wing, "spider")
    spawner(t, 16, 1, 9, wing, "silverfish")
    chest(t, 9, 1, 2, "intersection")
    room_links(t, wing, step)
    return t


ROOMS = {
    "wind": [("tunnel", room_wind_tunnel), ("targets", room_wind_targets), ("spire", room_wind_spire)],
    "forge": [("pistons", room_forge_pistons), ("rust", room_forge_rust), ("bulbs", room_forge_bulbs)],
    "flooded": [("cistern", room_flooded_cistern), ("sluice", room_flooded_sluice), ("sunken", room_flooded_sunken)],
    "maze": [("maze", lambda w, s: room_maze(w, s, 100 + s)), ("lights", room_maze_lights), ("ambush", room_maze_ambush)],
}


def core_room(wing):
    """The wing's heart: a round-ish chamber with the Wing Core on a dais, DOOR gates in the doorway, and a vault alcove opened by clearing the waves."""
    t = T(19, 14, 19)
    p = room_shell(t, wing, door_n=1, door_s=None, door_w=False, door_e=False)
    c = 9
    t.fill(c - 2, 0, c - 2, c + 2, 1, c + 2, p["trim"])
    t.fill(c - 1, 1, c - 1, c + 1, 1, c + 1, p["accent"])
    t.set(c, 2, c, f"{NS}:wing_core", {"id": f"{NS}:wing_core", "Wing": wing})
    for (x, z) in [(4, 4), (14, 4), (4, 14), (14, 14)]:
        t.fill(x, 1, z, x, 12, z, p["pillar"])
        t.set(x, 6, z + 1 if z < 9 else z - 1, p["light"])
    alcove_north_wall(t, c, 0, 18, p)
    chest(t, 2, 1, 16, "supply", "east")
    t.fill(c - 1, 1, 0, c + 1, 3, 0, gate("door", True))
    t.jigsaw(c, 1, 0, "north_up", final=gate("door", True))
    return t


def corridor(wing, step, variant):
    """7 x 7 x 5 corridor. Variants: plain, ambush, spawner, vented (wind), flooded floor."""
    p = PAL[wing]
    t = T(7, 7, 5)
    t.theme = wing
    t.box(0, 0, 0, 6, 6, 4, p["wall"], floor=p["floor"], ceil=p["wall"])
    t.fill(2, 1, 0, 4, 3, 0, "air"); t.fill(2, 1, 4, 4, 3, 4, "air")
    t.fill(1, 1, 1, 5, 5, 3, "air")
    for x in (1, 5):
        t.fill(x, 1, 2, x, 5, 2, p["pillar"])
    t.set(3, 6, 2, p["light"])
    t.set(3, 6, 1, emitter(THEME[wing]))
    if variant == "ambush":
        ambush(t, 3, 0, 2, wing, count=2)
    elif variant == "spawner":
        mob = {"wind": "stray", "forge": "husk", "flooded": "drowned", "maze": "spider"}[wing]
        spawner(t, 1, 1, 1, wing, mob)
        chest(t, 5, 1, 3, "corridor", "west")
    elif variant == "vented" and wing == "wind":
        vent(t, 3, 0, 3, "up", rng_=3, power=0.5, on=20, off=40)
    elif variant == "flooded" and wing == "flooded":
        t.fill(1, 0, 1, 5, 0, 3, "water[level=0]")
        t.fill(2, 0, 1, 4, 0, 3, p["floor"])
    t.jigsaw(3, 1, 0, "north_up")
    nxt = f"{NS}:{wing}/room_{step}" if step <= 3 else f"{NS}:{wing}/core"
    t.jigsaw(3, 1, 4, "south_up", pool=nxt, priority=5)
    return t


# ============================================================================ hallways (the spine of every wing)

HALL_STEPS = 7                      # hallway slices per wing, then the wing core
ROOM_STEPS = {3: (1, "w"), 4: (2, "e"), 6: (3, "w")}   # hallway step -> (wing room, which side it opens off)
STAIR_STEPS = (2, 5)                # where the Wind Wing climbs and the Flooded Vault sinks


def hall(wing, step, variant):
    """9 x 8 x 9 hallway slice, the way vanilla trial chambers are built: a long tuff hallway with doors off its sides.
    Variants: plain, spawner, ambush, vented (wind), flooded (water gutters), rise / sink (a 9 x 12 x 9 staircase slice
    that climbs or drops 4 blocks; wind climbs, the flooded wing sinks). A side door of steps 3, 4 and 6 opens into the
    wing's rooms (see ROOM_STEPS); every other side door leads to a supply room, an ambush, a secret, or is sealed."""
    p = PAL[wing]
    stairs_ = variant in ("rise", "sink")
    H = 12 if stairs_ else 8
    t = T(9, H, 9)
    t.theme = wing
    t.box(0, 0, 0, 8, H - 1, 8, p["wall"], floor=p["floor"], ceil=p["wall"])
    entry_y, exit_y = (1, 5) if variant == "rise" else (5, 1) if variant == "sink" else (1, 1)
    t.fill(3, entry_y, 0, 5, entry_y + 2, 0, "air")
    t.fill(3, exit_y, 8, 5, exit_y + 2, 8, "air")
    if variant == "rise":
        for i in range(4):
            z = 2 + i
            if i: t.fill(1, 1, z, 7, i, z, p["floor"])
            t.fill(1, i + 1, z, 7, i + 1, z, "tuff_brick_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]")
        t.fill(1, 1, 6, 7, 4, 7, p["floor"])
    elif variant == "sink":
        t.fill(1, 1, 1, 7, 4, 2, p["floor"])
        for i in range(4):
            z = 3 + i
            if i < 3: t.fill(1, 1, z, 7, 3 - i, z, p["floor"])
            t.fill(1, 4 - i, z, 7, 4 - i, z, "tuff_brick_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
    else:
        # side doors (west and east), and low ledges along the walls between them. A room is 19 wide, so the slices
        # either side of a room's door get no door on that side (their side rooms would take the room's space).
        room = ROOM_STEPS.get(step)
        door = {}
        for side in ("w", "e"):
            near = [ROOM_STEPS.get(k) for k in (step - 1, step + 1)]
            door[side] = (room and room[1] == side) or not any(r and r[1] == side for r in near)
        if door["w"]: t.fill(0, 1, 3, 0, 3, 5, "air")
        if door["e"]: t.fill(8, 1, 3, 8, 3, 5, "air")
        for x in (1, 7):
            for z in (1, 7):
                t.set(x, 1, z, "polished_tuff_slab[type=bottom,waterlogged=false]")
        deco = random.Random(zlib.crc32(f"{wing}{step}{variant}".encode()))
        for (x, z) in ((1, 2), (7, 2), (1, 6), (7, 6)):
            r = deco.random()
            if r < 0.35: t.set(x, 1, z, "decorated_pot[facing=north,cracked=false,waterlogged=false]")
            elif r < 0.5: t.set(x, 1, z, "barrel[facing=up,open=false]")
        if variant == "spawner":
            mob = {"wind": "stray", "forge": "husk", "flooded": "drowned", "maze": "spider"}[wing]
            spawner(t, 1, 2, 1, wing, mob)
            chest(t, 7, 1, 7, "corridor", "west")
        elif variant == "ambush":
            ambush(t, 4, 0, 4, wing, count=2)
        elif variant == "vented" and wing == "wind":
            vent(t, 4, 0, 6, "up", rng_=3, power=0.5, on=20, off=40)
        elif variant == "flooded" and wing == "flooded":
            for x in (1, 2, 6, 7):
                t.fill(x, 0, 1, x, 0, 7, "water[level=0]")
        west = f"{NS}:{wing}/room_{room[0]}" if room and room[1] == "w" else f"{NS}:{wing}/side"
        east = f"{NS}:{wing}/room_{room[0]}" if room and room[1] == "e" else f"{NS}:{wing}/side"
        if door["w"]: t.jigsaw(0, 1, 4, "west_up", pool=west, priority=6 if room and room[1] == "w" else 0)
        if door["e"]: t.jigsaw(8, 1, 4, "east_up", pool=east, priority=6 if room and room[1] == "e" else 0)
    t.set(4, H - 1, 4, p["light"])
    t.set(4, H - 1, 2, emitter(THEME[wing]))
    t.jigsaw(4, entry_y, 0, "north_up")
    nxt = f"{NS}:{wing}/hall_{step + 1}" if step < HALL_STEPS else f"{NS}:{wing}/core"
    t.jigsaw(4, exit_y, 8, "south_up", pool=nxt, priority=5 if step < HALL_STEPS else 9)   # the wing core always gets its space first
    return t


# ============================================================================ side branches (terminal pieces)

def side_piece(wing, kind):
    """9 wide x 8 tall x 16 deep: a short passage then a small room. Entry on the north face."""
    p = PAL[wing]
    t = T(9, 8, 16)
    t.theme = wing
    t.box(0, 0, 0, 8, 7, 15, p["wall"], floor=p["floor"], ceil=p["wall"])
    t.fill(1, 1, 1, 7, 6, 14, "air")
    # passage walls (3 wide)
    t.fill(1, 1, 1, 2, 6, 6, p["wall"]); t.fill(6, 1, 1, 7, 6, 6, p["wall"])
    t.fill(3, 4, 1, 5, 6, 6, p["wall"])
    t.fill(3, 1, 0, 5, 3, 0, "air")
    t.set(4, 7, 11, p["light"]); t.set(4, 7, 9, emitter(THEME[wing]))
    t.jigsaw(4, 1, 0, "north_up")
    room_wall_z = 7
    if kind == "supply":
        chest(t, 2, 1, 13, "supply", "east"); chest(t, 6, 1, 13, "intersection_barrel" if False else "corridor", "west")
        mob = {"wind": "breeze", "forge": "husk", "flooded": "bogged", "maze": "cave_spider"}[wing]
        spawner(t, 4, 1, 12, wing, mob)
    elif kind == "ambush":
        ambush(t, 4, 0, 4, wing, count=3)
        chest(t, 4, 1, 13, "corridor")
    elif kind == "secret_cracked":
        t.fill(3, 1, room_wall_z, 5, 3, room_wall_z, CRACKED)  # looks like a dead end... the bricks are cracked
        t.fill(1, 1, room_wall_z, 2, 6, room_wall_z, WARDED); t.fill(6, 1, room_wall_z, 7, 6, room_wall_z, WARDED)
        t.fill(3, 4, room_wall_z, 5, 6, room_wall_z, WARDED)
        puzzle(t, 4, 0, 11, "SECRET_ROOM", radius=4)
        vault(t, 4, 1, 14, "north")
        chest(t, 2, 1, 14, "supply")
        barrel(t, 6, 1, 14)
    elif kind == "secret_wind":
        t.fill(1, 1, room_wall_z, 7, 6, room_wall_z, WARDED)
        t.fill(3, 1, room_wall_z, 5, 3, room_wall_z, gate("lock"))
        t.set(4, 4, 1, "target[power=0]")                  # a lone target high in the passage ceiling
        puzzle(t, 4, 0, 5, "SECRET_TARGET", radius=6)
        vault(t, 3, 1, 14, "north"); vault(t, 5, 1, 14, "north", ominous=True)
        barrel(t, 7, 1, 14)
    elif kind == "secret_lever":
        t.fill(1, 1, room_wall_z, 7, 6, room_wall_z, WARDED)
        t.fill(3, 1, room_wall_z, 5, 3, room_wall_z, gate("lock"))
        t.set(5, 3, 3, "lever[face=wall,facing=west,powered=false]")  # tucked high on the passage wall
        puzzle(t, 4, 0, 4, "SECRET_LEVER", radius=6)
        vault(t, 4, 1, 14, "north")
        barrel(t, 6, 1, 14)
    elif kind == "secret_bulb":
        t.fill(1, 1, room_wall_z, 7, 6, room_wall_z, WARDED)
        t.fill(3, 1, room_wall_z, 5, 3, room_wall_z, gate("lock"))
        for i, x in enumerate((3, 5)):
            t.set(x, 1, 4, "exposed_copper_bulb[lit=false,powered=false]")
            t.set(x, 2, 4, "tuff_bricks")
            t.set(x, 3, 4, "waxed_exposed_copper_bulb[lit=false,powered=false]")
        t.fill(3, 4, 1, 5, 6, 6, p["wall"])
        puzzle(t, 4, 0, 3, "BULB_CODE", radius=4, secret=True)
        vault(t, 4, 1, 14, "north", ominous=True)
        barrel(t, 2, 1, 14)
    return t


SIDES = [("supply", 4), ("ambush", 3), ("secret_cracked", 2), ("secret_wind", 2), ("secret_lever", 2), ("secret_bulb", 2)]


def plug():
    t = T(3, 3, 1)
    t.fill(0, 0, 0, 2, 2, 0, "tuff_bricks")
    t.jigsaw(1, 0, 0, "north_up", final="minecraft:tuff_bricks")
    return t


# ============================================================================ atrium, shaft, arena

def atrium():
    """Start piece. 35 x 22 x 35: a two-storey hub with a balcony ring, corner updraft lifts, and the shaft to the arena."""
    S, H = 35, 22
    t = T(S, H, S)
    p = room_shell(t, "atrium", door_n=1, door_s=1, door_w=True, door_e=True)
    c = S // 2
    # balcony ring at y 9
    t.fill(1, 9, 1, S - 2, 9, S - 2, p["floor"])
    t.fill(7, 9, 7, S - 8, 9, S - 8, "air")
    for x in range(7, S - 7):
        t.set(x, 10, 7, "waxed_copper_grate[waterlogged=false]"); t.set(x, 10, S - 8, "waxed_copper_grate[waterlogged=false]")
    for z in range(7, S - 7):
        t.set(7, 10, z, "waxed_copper_grate[waterlogged=false]"); t.set(S - 8, 10, z, "waxed_copper_grate[waterlogged=false]")
    # corner lifts: vertical shafts with updrafts up to the balcony
    for (x, z) in [(3, 3), (S - 4, 3), (3, S - 4), (S - 4, S - 4)]:
        t.fill(x - 1, 9, z - 1, x + 1, 9, z + 1, "air")
        vent(t, x, 0, z, "up", rng_=12, power=1.1)
        t.fill(x - 1, 0, z - 1, x + 1, 0, z + 1, p["trim"]); t.set(x, 0, z, t.get(x, 0, z))
        vent(t, x, 0, z, "up", rng_=12, power=1.1)
    # central pillars with copper
    for (x, z) in [(c - 6, c - 6), (c + 6, c - 6), (c - 6, c + 6), (c + 6, c + 6)]:
        t.fill(x, 1, z, x, H - 2, z, p["pillar"])
        t.set(x, 5, z, p["light"]); t.set(x, 15, z, p["light"])
    # shaft opening (3 x 3) with a copper railing
    t.fill(c - 1, 0, c - 1, c + 1, 0, c + 1, "air")
    for x in range(c - 2, c + 3):
        for z in range(c - 2, c + 3):
            if abs(x - c) == 2 or abs(z - c) == 2:
                t.set(x, 1, z, "waxed_copper_grate[waterlogged=false]")
    t.set(c, 1, c - 2, "air")
    t.set(c, 0, c - 1, "ladder[facing=south,waterlogged=false]")  # top rung of the shaft ladder
    t.jigsaw(c, 0, c, "down_north", pool=f"{NS}:shaft", joint="aligned", priority=10)
    spawner(t, 5, 1, c, "none", "zombie")
    spawner(t, S - 6, 1, c, "none", "skeleton")
    chest(t, c - 3, 10, 3, "entrance"); chest(t, c + 3, 10, S - 4, "entrance", "north")
    t.set(c, H - 1, c, emitter("atrium"))
    # wing exits (N wind, E forge, S flooded, W maze); balcony-level ones are decorative windows
    t.jigsaw(c, 1, 0, "north_up", pool=f"{NS}:wind/hall_1", priority=8)
    t.jigsaw(S - 1, 1, c, "east_up", pool=f"{NS}:forge/hall_1", priority=8)
    t.jigsaw(c, 1, S - 1, "south_up", pool=f"{NS}:flooded/hall_1", priority=8)
    t.jigsaw(0, 1, c, "west_up", pool=f"{NS}:maze/hall_1", priority=8)
    return t


def shaft():
    """5 x 8 x 5 ladder shaft. Its bottom layer is the Sovereign Seal, which opens once all four wings are cleared."""
    t = T(5, 8, 5)
    t.box(0, 0, 0, 4, 7, 4, "tuff_bricks")
    t.fill(1, 1, 1, 3, 7, 3, "air")
    t.fill(1, 0, 1, 3, 0, 3, f"{NS}:sovereign_seal")
    t.fill(2, 1, 1, 2, 7, 1, "ladder[facing=south,waterlogged=false]")
    t.set(1, 4, 3, "waxed_oxidized_copper_bulb[lit=true,powered=false]")
    t.jigsaw(2, 7, 2, "up_north", joint="aligned")
    t.jigsaw(2, 0, 2, "down_north", pool=f"{NS}:arena", final=f"{NS}:sovereign_seal", joint="aligned", priority=10)
    return t


def arena():
    """41 x 23 x 41 round arena. Floor at y 4 over a 3-deep pit (pillars + ladders) so phase 2 can collapse it."""
    S, H = 41, 23
    t = T(S, H, S, fill="tuff")
    p = PAL["arena"]
    c = S // 2
    R = 20
    for x in range(S):
        for z in range(S):
            d = ((x - c) ** 2 + (z - c) ** 2) ** 0.5
            if d < R:
                t.fill(x, 1, z, x, H - 2, z, "air")
                t.set(x, 0, z, "tuff")
                t.set(x, 4, z, p["accent"] if (int(d) % 5 == 0) else p["floor"])
                if x % 4 == 0 and z % 4 == 0:
                    t.fill(x, 1, z, x, 3, z, "tuff_bricks")
                    for (dx, dz, f) in [(0, -1, "north"), (0, 1, "south"), (-1, 0, "west"), (1, 0, "east")]:
                        nx, nz = x + dx, z + dz
                        if ((nx - c) ** 2 + (nz - c) ** 2) ** 0.5 < R - 1:
                            t.fill(nx, 1, nz, nx, 3, nz, f"ladder[facing={f},waterlogged=false]")
            elif d < R + 1.5:
                t.fill(x, 0, z, x, H - 1, z, WARDED if (x + z) % 3 else p["pillar"])
    # ceiling
    for x in range(S):
        for z in range(S):
            if ((x - c) ** 2 + (z - c) ** 2) ** 0.5 < R:
                t.set(x, H - 1, z, "tuff_bricks")
    for x in range(c - 12, c + 13, 6):
        for z in range(c - 12, c + 13, 6):
            t.set(x, H - 1, z, p["light"])
    t.set(c, H - 1, c, emitter("arena"))
    # wall lights and copper trim band
    for a in range(0, 360, 15):
        import math
        x = int(round(c + math.cos(math.radians(a)) * (R - 1)))
        z = int(round(c + math.sin(math.radians(a)) * (R - 1)))
        t.set(x, 10, z, p["light"])
        t.set(x, 5, z, p["trim"])
    # altar set into the floor, ringed by a dais
    for x in range(c - 2, c + 3):
        for z in range(c - 2, c + 3):
            t.set(x, 4, z, p["trim"])
    t.set(c, 4, c, f"{NS}:sovereign_altar", {"id": f"{NS}:sovereign_altar"})
    # arena vault (ominous; holds the only Heavy Core) on a raised platform by the south wall
    t.fill(c - 3, 4, S - 6, c + 3, 5, S - 3, WARDED)
    t.fill(c - 2, 6, S - 5, c + 2, 6, S - 4, p["trim"])
    vault(t, c, 6, S - 5, "north", ominous=True)
    t.set(c - 2, 6, S - 4, p["light"]); t.set(c + 2, 6, S - 4, p["light"])
    # ladder up the north wall into the shaft
    t.fill(c - 1, H - 1, 1, c + 1, H - 1, 3, "air")
    for y in range(5, H):
        t.set(c, y, 0, "tuff_bricks")
        t.set(c, y, 1, "ladder[facing=south,waterlogged=false]")
    t.fill(c - 1, 4, 1, c + 1, 4, 3, p["floor"])
    t.jigsaw(c, H - 1, 2, "up_north", joint="aligned")
    return t


# ============================================================================ JSON writers

def write_json(rel, obj):
    path = os.path.join(DATA, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)


def pool(name, elements, fallback=f"{NS}:plug", base=DATA):
    obj = {"fallback": fallback, "elements": [
        {"weight": w, "element": {"element_type": "minecraft:single_pool_element", "location": loc,
                                  "projection": "rigid", "processors": "minecraft:empty"}} for loc, w in elements]}
    path = os.path.join(base, NS, "worldgen", "template_pool", name + ".json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)


SPAWNER_MOBS = {
    # wing -> mob -> spawn potentials (mixed variety per wing)
    "wind": {"breeze": [("breeze", 3), ("stray", 1)], "stray": [("stray", 2), ("skeleton", 1), ("breeze", 1)]},
    "forge": {"husk": [("husk", 3), ("zombie", 1)], "zombie": [("zombie", 2), ("husk", 2), ("cave_spider", 1)], "cave_spider": [("cave_spider", 3), ("husk", 1)]},
    "flooded": {"drowned": [("drowned", 3), ("bogged", 1)], "bogged": [("bogged", 3), ("slime", 1)]},
    "maze": {"spider": [("spider", 2), ("cave_spider", 2), ("zombie", 1)], "zombie": [("zombie", 2), ("silverfish", 1), ("spider", 1)],
             "cave_spider": [("cave_spider", 3), ("silverfish", 1)], "silverfish": [("silverfish", 2), ("cave_spider", 1)]},
    "none": {"zombie": [("zombie", 2), ("husk", 1), ("spider", 1)], "skeleton": [("skeleton", 2), ("stray", 1), ("bogged", 1)]},
}


def spawner_configs(base, with_keys):
    for wing, mobs in SPAWNER_MOBS.items():
        for mob, pots in mobs.items():
            potentials = [{"data": {"entity": {"id": f"minecraft:{m}"}}, "weight": w} for m, w in pots]
            normal_loot = [{"data": "minecraft:spawners/trial_chamber/consumables", "weight": 3}]
            ominous_loot = [{"data": "minecraft:spawners/ominous/trial_chamber/consumables", "weight": 3}]
            if with_keys:
                normal_loot.append({"data": "minecraft:spawners/trial_chamber/key", "weight": 1})
                ominous_loot.append({"data": "minecraft:spawners/ominous/trial_chamber/key", "weight": 1})
            big = mob in ("breeze",)
            normal = {
                "spawn_range": 4, "total_mobs": 4.0 if big else 6.0, "simultaneous_mobs": 2.0 if big else 3.0,
                "total_mobs_added_per_player": 3.0, "simultaneous_mobs_added_per_player": 1.0,  # stronger per-player scaling than vanilla (2 / 0.5)
                "ticks_between_spawn": 30 if big else 20,
                "spawn_potentials": potentials,
                "loot_tables_to_eject": normal_loot,
                "items_to_drop_when_ominous": "minecraft:spawners/trial_chamber/items_to_drop_when_ominous",
            }
            # Smarter ominous mode: more mobs, faster, and the whole wing's roster mixes in (not one mob type)
            all_wing = []
            for mm, pp in mobs.items():
                for m2, w2 in pp:
                    all_wing.append({"data": {"entity": {"id": f"minecraft:{m2}"}}, "weight": w2})
            ominous = dict(normal)
            ominous.update({"total_mobs": normal["total_mobs"] + 4, "simultaneous_mobs": normal["simultaneous_mobs"] + 2,
                            "total_mobs_added_per_player": 4.0, "simultaneous_mobs_added_per_player": 1.5,
                            "ticks_between_spawn": max(10, normal["ticks_between_spawn"] - 10),
                            "spawn_potentials": all_wing, "loot_tables_to_eject": ominous_loot})
            for name, cfg in ((mob, normal), (mob + "_ominous", ominous)):
                path = os.path.join(base, NS, "trial_spawner", wing, name + ".json")
                os.makedirs(os.path.dirname(path), exist_ok=True)
                with open(path, "w") as f:
                    json.dump(cfg, f, indent=2)


def structure_json(base, size_depth=20, distance=116):
    path = os.path.join(base, NS, "worldgen", "structure", "reforged_trial_chambers.json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump({
            "type": "minecraft:jigsaw",
            "biomes": "#minecraft:has_structure/trial_chambers",
            "step": "underground_structures",
            "spawn_overrides": {},
            # "beard_thin" instead of vanilla's "encapsulate": the chamber isn't wrapped in a stone shell, so caves run right
            # up against its walls and miners stumble into it. The walls themselves are solid, so caves never flood it.
            "terrain_adaptation": "beard_thin",
            "start_pool": f"{NS}:atrium",
            "size": size_depth,
            "start_height": {"absolute": -30},
            "max_distance_from_center": distance,
            "use_expansion_hack": False,
        }, f, indent=2)


def structure_set(base, spacing, separation):
    # Replaces vanilla trial chamber placement (same salt) so new chunks get Reforged chambers instead.
    path = os.path.join(base, "minecraft", "worldgen", "structure_set", "trial_chambers.json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump({"structures": [{"structure": f"{NS}:reforged_trial_chambers", "weight": 1}],
                   "placement": {"type": "minecraft:random_spread", "salt": 94251327, "spacing": spacing, "separation": separation}}, f, indent=2)


def pack_meta(dir_, desc):
    os.makedirs(dir_, exist_ok=True)
    with open(os.path.join(dir_, "pack.mcmeta"), "w") as f:
        json.dump({"pack": {"description": desc, "min_format": 94, "max_format": 999, "pack_format": 94}}, f, indent=2)


# ============================================================================ main

def main():
    out = os.path.join(DATA, NS, "structure")
    if os.path.isdir(out):
        import shutil
        shutil.rmtree(out)
    count = 0

    plug().save("plug"); count += 1
    pool("plug", [(f"{NS}:plug", 1)], fallback=EMPTY)
    pool("atrium", [(atrium().save("atrium"), 1)], fallback=EMPTY); count += 1
    pool("shaft", [(shaft().save("shaft"), 1)], fallback=EMPTY); count += 1
    pool("arena", [(arena().save("arena"), 1)], fallback=EMPTY); count += 1

    hall_variants = {"wind": ["plain", "plain", "ambush", "spawner", "vented"], "forge": ["plain", "plain", "ambush", "spawner"],
                     "flooded": ["plain", "flooded", "spawner", "flooded"], "maze": ["plain", "ambush", "ambush", "spawner"]}
    for wing in WINGS:
        for step in range(1, HALL_STEPS + 1):
            locs = []
            if step in STAIR_STEPS and wing in ("wind", "flooded"):
                v = "rise" if wing == "wind" else "sink"
                locs.append((hall(wing, step, v).save(f"{wing}/hall_{v}_s{step}"), 1)); count += 1
            else:
                for i, v in enumerate(hall_variants[wing]):
                    locs.append((hall(wing, step, v).save(f"{wing}/hall_{v}_{i}_s{step}"), 1)); count += 1
            pool(f"{wing}/hall_{step}", locs)
        for step in range(1, 4):
            locs = []
            for name, fn in ROOMS[wing]:
                locs.append((fn(wing, step).save(f"{wing}/room_{name}_s{step}"), 1)); count += 1
            pool(f"{wing}/room_{step}", locs)
        pool(f"{wing}/core", [(core_room(wing).save(f"{wing}/core"), 1)]); count += 1
        locs = []
        for kind, weight in SIDES:
            locs.append((side_piece(wing, kind).save(f"{wing}/side_{kind}"), weight)); count += 1
        locs.append((f"{NS}:plug", 10))   # plenty of doors lead nowhere, like vanilla's
        pool(f"{wing}/side", locs)

    spawner_configs(DATA, with_keys=False)
    structure_json(DATA)
    structure_set(DATA, 120, 48)  # "rare" (default): roughly 2000 blocks apart. Vanilla is 34 / 12.
    # Explorer maps from cartographers point at the Reforged chambers
    write_json("minecraft/tags/worldgen/structure/on_trial_chambers_maps.json", {"replace": True, "values": [f"{NS}:reforged_trial_chambers"]})

    # ---- config-selected built-in packs ----
    rp = os.path.join(ROOT, "resourcepacks")
    for name, (sp, sep) in {"rarity_common": (34, 12), "rarity_very_rare": (180, 72)}.items():
        d = os.path.join(rp, name)
        pack_meta(d, f"Trials Reforged: {name.replace('_', ' ')}")
        structure_set(os.path.join(d, "data"), sp, sep)
    for name, rooms in {"size_large": 2, "size_normal": 1}.items():
        d = os.path.join(rp, name)
        pack_meta(d, f"Trials Reforged: {name.replace('_', ' ')} chambers")
        base = os.path.join(d, "data")
        # shorter wings: the hallway ends at the wing core after room N
        for wing in WINGS:
            pool(f"{wing}/hall_{4 if rooms == 1 else 5}", [(f"{NS}:{wing}/core", 1)], base=base)
        structure_json(base, size_depth=20, distance=96 if rooms == 2 else 72)
    d = os.path.join(rp, "spawner_keys")
    pack_meta(d, "Trials Reforged: spawners eject keys like vanilla")
    spawner_configs(os.path.join(d, "data"), with_keys=True)

    print(f"wrote {count} templates")


if __name__ == "__main__":
    main()
