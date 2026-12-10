#!/usr/bin/env python3
"""Block textures (pixel art), block/item models, blockstates, lang, sounds.json, advancements and the mod icon."""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources")
A = os.path.join(ROOT, "assets", "trialsreforged")
D = os.path.join(ROOT, "data", "trialsreforged")
NS = "trialsreforged"
r = random.Random(5)


def wj(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)


def tex(name, fn, size=16):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = img.load()
    for y in range(size):
        for x in range(size):
            c = fn(x, y)
            if c is not None:
                px[x, y] = c if len(c) == 4 else (*c, 255)
    p = os.path.join(A, "textures", "block", name + ".png")
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p)


def jitter(c, a=10):
    k = r.randint(-a, a)
    return tuple(max(0, min(255, v + k)) for v in c)


COPPER = (196, 108, 72)
OX = (72, 150, 126)
TUFF = (98, 101, 95)

# ---------------------------------------------------------------------------------------------- textures
tex("trial_gate", lambda x, y: (jitter(COPPER, 12) if x % 4 in (1, 2) or y in (0, 15) or y == 8 else None))
tex("trial_gate_open", lambda x, y: None)
tex("sovereign_seal", lambda x, y: (200, 250, 255) if (abs(x - 7.5) + abs(y - 7.5)) in (5, 6) or (x in (7, 8) and 3 < y < 12) or (y in (7, 8) and 3 < x < 12)
    else jitter(OX, 8) if (x + y) % 2 else jitter((58, 128, 108), 8))
tex("warded_overlay", lambda x, y: (226, 146, 103) if (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13), (7, 7), (8, 8)) else None)
tex("cracked_overlay", lambda x, y: (40, 42, 40, 200) if (y == int(7 + 3 * math.sin(x * 0.7)) and 2 < x < 14) or (x == 9 and 2 < y < 8) or (x == 4 and 9 < y < 14) else None)
tex("brittle_overlay", lambda x, y: (55, 57, 54, 150) if (x * 7 + y * 3) % 11 == 0 or (x == y and x % 3 == 0) else None)
tex("brittle_cracking", lambda x, y: (30, 30, 30, 220) if (x * 7 + y * 3) % 5 == 0 or abs(x - y) < 1 or abs(x + y - 15) < 1 else None)
tex("wind_vent_top", lambda x, y: (220, 245, 255) if (math.hypot(x - 7.5, y - 7.5) < 3) else (60, 70, 72) if (math.hypot(x - 7.5, y - 7.5) < 6 and (x + y) % 2) else jitter(OX, 6))
tex("wind_vent_side", lambda x, y: jitter(COPPER, 10) if y in (0, 15) else jitter(OX, 8) if y > 3 else (60, 64, 62))
tex("wing_core", lambda x, y: (255, 220, 160) if math.hypot(x - 7.5, y - 7.5) < 3 else jitter(COPPER, 14) if math.hypot(x - 7.5, y - 7.5) < 6.5 else jitter((70, 72, 70), 6))
tex("wing_core_top", lambda x, y: (255, 230, 180) if math.hypot(x - 7.5, y - 7.5) < 4 else jitter(COPPER, 10))
tex("sovereign_altar_top", lambda x, y: (190, 250, 255) if (abs(x - 7.5) + abs(y - 7.5)) < 4 else (200, 120, 80) if (abs(x - 7.5) + abs(y - 7.5)) < 6 else jitter(OX, 8))
tex("sovereign_altar_side", lambda x, y: jitter(OX, 8) if y > 4 else jitter(COPPER, 10))
def molten(x, y):
    """Red-hot copper bars over a furnace glow."""
    bar = x % 4 in (0, 1) or y in (0, 15)
    if bar:
        return jitter((150, 52, 24), 10) if (x + y) % 5 else (196, 86, 40)
    d = abs(y - 7.5) / 7.5
    return jitter((255, int(200 - 90 * d), int(70 - 40 * d)), 12)


tex("molten_grate", molten)
tex("steam_vent_top", lambda x, y: (232, 236, 236) if math.hypot(x - 7.5, y - 7.5) < 2.2 else (32, 30, 30) if math.hypot(x - 7.5, y - 7.5) < 4.6
    else (216, 150, 92) if math.hypot(x - 7.5, y - 7.5) < 5.8 else jitter(COPPER, 10) if (x + y) % 3 else jitter((150, 80, 52), 8))
tex("steam_vent_side", lambda x, y: (226, 170, 104) if y in (1, 14) else (110, 62, 40) if y in (2, 13) else jitter(OX, 8) if (x * 3 + y) % 7 == 0 else jitter(COPPER, 10))
tex("emitter_glow", lambda x, y: (200, 240, 255, 120) if (x % 4 == 1 and y % 4 == 1) else None)


def cube_all(name, texture):
    wj(os.path.join(A, "models", "block", name + ".json"), {"parent": "minecraft:block/cube_all", "textures": {"all": texture}})


def overlay(name, base, over):
    full = {"from": [0, 0, 0], "to": [16, 16, 16]}
    faces = lambda t: {f: {"texture": t, "cullface": f} for f in ("north", "south", "east", "west", "up", "down")}
    wj(os.path.join(A, "models", "block", name + ".json"), {
        "parent": "minecraft:block/block", "textures": {"particle": base, "base": base, "over": over},
        "elements": [dict(full, faces=faces("#base")), dict(full, faces=faces("#over"))]})


def cube_tb(name, top, side, bottom=None):
    wj(os.path.join(A, "models", "block", name + ".json"), {"parent": "minecraft:block/cube_bottom_top",
                                                          "textures": {"top": top, "side": side, "bottom": bottom or side}})


cube_all("trial_gate", f"{NS}:block/trial_gate")
cube_all("sovereign_seal", f"{NS}:block/sovereign_seal")
overlay("warded_tuff_bricks", "minecraft:block/tuff_bricks", f"{NS}:block/warded_overlay")
overlay("cracked_tuff_bricks", "minecraft:block/tuff_bricks", f"{NS}:block/cracked_overlay")
overlay("brittle_tuff", "minecraft:block/tuff", f"{NS}:block/brittle_overlay")
overlay("brittle_tuff_cracking", "minecraft:block/tuff", f"{NS}:block/brittle_cracking")
overlay("ambient_emitter", "minecraft:block/oxidized_copper_grate", f"{NS}:block/emitter_glow")
cube_tb("wind_vent", f"{NS}:block/wind_vent_top", f"{NS}:block/wind_vent_side", "minecraft:block/oxidized_copper")
cube_all("ambush_trigger", "minecraft:block/chiseled_tuff")
cube_tb("wing_core", f"{NS}:block/wing_core_top", f"{NS}:block/wing_core", "minecraft:block/copper_block")
cube_all("puzzle_controller", "minecraft:block/tuff_bricks")
cube_all("molten_grate", f"{NS}:block/molten_grate")
cube_tb("steam_vent", f"{NS}:block/steam_vent_top", f"{NS}:block/steam_vent_side", "minecraft:block/cut_copper")
cube_tb("sovereign_altar", f"{NS}:block/sovereign_altar_top", f"{NS}:block/sovereign_altar_side", "minecraft:block/oxidized_copper")

bs = lambda name, variants: wj(os.path.join(A, "blockstates", name + ".json"), {"variants": variants})
m = lambda n, **kw: dict({"model": f"{NS}:block/{n}"}, **kw)
bs("trial_gate", {f"kind={k},open={o}": m("trial_gate") for k in ("door", "lock") for o in ("true", "false")})
bs("sovereign_seal", {"": m("sovereign_seal")})
bs("warded_tuff_bricks", {"": m("warded_tuff_bricks")})
bs("cracked_tuff_bricks", {"": m("cracked_tuff_bricks")})
bs("brittle_tuff", {"stage=0": m("brittle_tuff"), "stage=1": m("brittle_tuff_cracking"), "stage=2": m("brittle_tuff")})
bs("ambient_emitter", {f"theme={t}": m("ambient_emitter") for t in ("atrium", "wind", "forge", "flooded", "maze", "arena")})
bs("wind_vent", {"facing=up": m("wind_vent"), "facing=down": m("wind_vent", x=180), "facing=north": m("wind_vent", x=90),
                 "facing=south": m("wind_vent", x=90, y=180), "facing=west": m("wind_vent", x=90, y=270), "facing=east": m("wind_vent", x=90, y=90)})
for n in ("ambush_trigger", "wing_core", "puzzle_controller", "sovereign_altar", "molten_grate", "steam_vent"):
    bs(n, {"": m(n)})

BLOCKS = {
    "trial_gate": "Trial Gate", "sovereign_seal": "Sovereign Seal", "warded_tuff_bricks": "Warded Tuff Bricks",
    "cracked_tuff_bricks": "Cracked Tuff Bricks", "brittle_tuff": "Brittle Tuff", "ambient_emitter": "Chamber Vent",
    "wind_vent": "Wind Vent", "ambush_trigger": "Ambush Tile", "wing_core": "Wing Core", "puzzle_controller": "Puzzle Mechanism",
    "sovereign_altar": "Sovereign Altar", "molten_grate": "Molten Grate", "steam_vent": "Steam Vent",
}
for n in BLOCKS:
    wj(os.path.join(A, "items", n + ".json"), {"model": {"type": "minecraft:model", "model": f"{NS}:block/{n}"}})

# ---------------------------------------------------------------------------------------------- lang
lang = {"itemGroup.trialsreforged": "Trials Reforged", "item.trialsreforged.trial_compass": "Resonance Compass",
        "item.trialsreforged.trial_map": "Trial Map", "entity.trialsreforged.trial_sovereign": "The Trial Sovereign",
        "entity.trialsreforged.clockwork_drone": "Clockwork Drone"}
for n, v in BLOCKS.items():
    lang[f"block.{NS}.{n}"] = v
ADV = {
    "root": ("Trials Reforged", "Enter a Reforged Trial Chamber"),
    "wing_wind": ("Eye of the Storm", "Clear the Wind Wing's waves"),
    "wing_forge": ("Forged in Copper", "Clear the Copper Forge Wing's waves"),
    "wing_flooded": ("Deep Water Key", "Clear the Flooded Vault Wing's waves"),
    "wing_maze": ("Way Out", "Clear the Collapsed Maze Wing's waves"),
    "all_wings": ("Four Keys", "Clear all four wings of a Reforged Trial Chamber"),
    "puzzle_solved": ("Mechanist", "Solve a vault puzzle"),
    "secret_found": ("Not a Dead End", "Find a secret room"),
    "secrets_all": ("Chamber Cartographer", "Find all four kinds of secret: a cracked wall, a wind switch, a hidden lever and a bulb code"),
    "sovereign_slain": ("Dethroned", "Defeat the Trial Sovereign"),
}
for k, (t, d) in ADV.items():
    lang[f"advancements.{NS}.{k}.title"] = t
    lang[f"advancements.{NS}.{k}.description"] = d
SUB = {
    "entity.trial_sovereign.awaken": "Trial Sovereign awakens", "entity.trial_sovereign.ambient": "Trial Sovereign hums",
    "entity.trial_sovereign.hurt": "Trial Sovereign's weak point hit", "entity.trial_sovereign.clank": "Sovereign armor deflects",
    "entity.trial_sovereign.death": "Trial Sovereign falls", "entity.trial_sovereign.slam_tell": "Piston hammer rises",
    "entity.trial_sovereign.slam": "Piston hammer slams", "entity.trial_sovereign.volley_tell": "Wind cannon spins up",
    "entity.trial_sovereign.gust": "Wind cannon fires", "entity.trial_sovereign.summon": "Sovereign launches drones",
    "entity.trial_sovereign.vortex_tell": "Steam vortex building", "entity.trial_sovereign.vortex_burst": "Steam bursts",
    "entity.trial_sovereign.rods_tell": "Lightning rods charge", "entity.trial_sovereign.zap": "Lightning strikes",
    "entity.trial_sovereign.stun": "Sovereign overheats", "entity.trial_sovereign.phase": "Armor plates blow off",
    "entity.trial_sovereign.enrage": "Sovereign goes into overdrive", "entity.trial_sovereign.smash_tell": "Sovereign leaps",
    "entity.trial_sovereign.smash": "Ground smash", "entity.trial_sovereign.collapse": "Floor turns molten", "entity.trial_sovereign.steam": "Steam hisses",
    "entity.trial_sovereign.step": "Heavy metal footsteps", "entity.trial_sovereign.roar": "Gears grind in a roar",
    "entity.trial_sovereign.vent": "Vents blow open", "entity.trial_sovereign.rush_tell": "Sovereign lowers its shoulder",
    "entity.trial_sovereign.rush": "Sovereign charges",
    "entity.clockwork_drone.buzz": "Drone whirs", "entity.clockwork_drone.charge": "Drone winds up", "entity.clockwork_drone.death": "Drone breaks apart",
    "block.steam_vent.hiss": "Steam vent hisses", "item.resonance_compass.tick": "Compass ticks",
    "block.chamber.ambient": "Chamber hums", "block.wing_core.wave_start": "Wave begins", "block.wing_core.wave_clear": "Wave cleared",
    "block.wing_core.wing_clear": "Wing cleared", "block.puzzle.solved": "Puzzle solved", "block.puzzle.wrong": "Mechanism resets",
    "block.puzzle.click": "Mechanism clicks", "block.trial_gate.move": "Gate grinds", "block.brittle_tuff.crumble": "Floor crumbles",
    "block.rust.tick": "Copper rusts", "block.wind_vent.blow": "Wind vent blows", "block.ambush.trigger": "Ambush!",
    "block.secret.found": "Secret found",
}
sounds = {}
for key, sub in SUB.items():
    lang[f"subtitles.{NS}.{key}"] = sub
    sounds[key] = {"subtitle": f"subtitles.{NS}.{key}", "sounds": [f"{NS}:{key.replace('.', '/')}"]}
sounds["music.trial_sovereign"] = {"sounds": [{"name": f"{NS}:music/trial_sovereign", "stream": True}]}
wj(os.path.join(A, "lang", "en_us.json"), lang)
wj(os.path.join(A, "sounds.json"), sounds)

# ---------------------------------------------------------------------------------------------- advancements
icon = lambda item: {"id": item}


def adv(name, parent, item, criteria, frame="task", hidden=False, requirements=None, show=True):
    obj = {"display": {"icon": icon(item), "title": {"translate": f"advancements.{NS}.{name}.title"},
                       "description": {"translate": f"advancements.{NS}.{name}.description"},
                       "frame": frame, "show_toast": show, "announce_to_chat": show, "hidden": hidden},
           "criteria": criteria}
    if parent:
        obj["parent"] = f"{NS}:{parent}"
    else:
        obj["display"]["background"] = "minecraft:block/tuff_bricks"
    if requirements:
        obj["requirements"] = requirements
    wj(os.path.join(D, "advancement", name + ".json"), obj)


imp = {"trigger": "minecraft:impossible"}
adv("root", None, "minecraft:trial_key", {"entered": {"trigger": "minecraft:location", "conditions": {"player": [
    {"condition": "minecraft:entity_properties", "entity": "this", "predicate": {"location": {"structures": f"{NS}:reforged_trial_chambers"}}}]}}})
for w, item in (("wind", "minecraft:breeze_rod"), ("forge", "minecraft:copper_block"), ("flooded", "minecraft:heart_of_the_sea"), ("maze", "minecraft:tuff_bricks")):
    adv(f"wing_{w}", "root", item, {"cleared": imp})
adv("all_wings", "wing_maze", "minecraft:trial_key", {w: imp for w in ("wind", "forge", "flooded", "maze")}, frame="goal")
wj(os.path.join(D, "advancement", "recipes", "trial_compass.json"), {
    "parent": "minecraft:recipes/root",
    "criteria": {"has_compass": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": "minecraft:compass"}]}},
                 "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{NS}:trial_compass"}}},
    "requirements": [["has_compass", "has_the_recipe"]],
    "rewards": {"recipes": [f"{NS}:trial_compass"]}})
adv("puzzle_solved", "root", "minecraft:lever", {"solved": imp})
adv("secret_found", "root", "minecraft:target", {"found": imp}, hidden=True)
adv("secrets_all", "secret_found", "minecraft:copper_bulb", {k: imp for k in ("cracked", "wind", "lever", "bulb")}, frame="challenge", hidden=True)
adv("sovereign_slain", "all_wings", "minecraft:heavy_core", {"slain": imp}, frame="challenge")

# ---------------------------------------------------------------------------------------------- icon
ico = Image.new("RGBA", (128, 128), (24, 26, 30, 255))
px = ico.load()
for y in range(128):
    for x in range(128):
        d = math.hypot(x - 64, y - 64)
        if d < 54:
            px[x, y] = jitter((60, 63, 60), 6)
        if abs(x - 64) < 18 and 26 < y < 86:
            px[x, y] = jitter(OX, 8)
        if math.hypot(x - 64, y - 52) < 8:
            px[x, y] = (200, 250, 255, 255)
        if abs(x - 64) < 34 and 22 < y < 34:
            px[x, y] = jitter(COPPER, 10)
        if 86 <= y < 110 and abs(x - 64) < (110 - y) * 0.9 and (x + y) % 3:
            px[x, y] = (210, 238, 248, 255)
ico.save(os.path.join(A, "icon.png"))
import make_textures  # noqa: E402  (better pixel art + 3D block models; overwrites the simple ones above)
make_textures.main()
print("assets written")
