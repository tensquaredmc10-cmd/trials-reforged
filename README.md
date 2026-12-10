# Trials Reforged

A Fabric mod for **Minecraft 1.21.11** (mod id `trialsreforged`). It swaps the vanilla Trial Chamber for a much bigger one with four themed wings, puzzles, traps, secret rooms and a boss: **the Trial Sovereign**, a five-block steampunk war mech.

Design notes on the mods that inspired it (inspiration only, nothing copied) are in [`docs/REFERENCES.md`](docs/REFERENCES.md).

Every vanilla loot table is left untouched. What changes is how you earn the loot.

It's a standalone add-on that runs alongside **Untraceable SMP** (`fracture`), which is listed as an optional `suggests` dependency. This mod adds no mixins at all (not on Untraceable SMP, and not on vanilla either). It doesn't touch Untraceable SMP's structures, worldgen, story, quests, bots or PvP tiers, and nothing in it needs villagers, trading or cartographers. It also adds no End Crystals, no Respawn Anchors, and nothing that works like them. When both mods are installed, the only extra is a pair of server-wide announcements (a chamber found, the Sovereign dethroned); `untraceableHooks: false` turns them off. Wave mobs spawn with the `TRIAL_SPAWNER` reason, so Untraceable SMP's natural-mob limiter leaves them alone.

* Java 21 bytecode, Fabric Loader + Fabric API, Mojang official mappings, GeckoLib 5 (the boss and its drones).
* GitHub Actions builds every push, runs an in-game self test on a real server, and publishes the jar as a release.

---

## Project file tree

```
trials-reforged/
├── .github/workflows/build.yml          CI: build, real-server self test, release; logs + slice maps -> ci-log branch
├── build.gradle  settings.gradle  gradle.properties  gradlew  gradle/wrapper/
├── docs/REFERENCES.md                   design notes on the reference mods (inspiration only)
├── blockbench/                          trial_sovereign.bbmodel, clockwork_drone.bbmodel (GeckoLib animated models, per-face UV)
├── tools/
│   ├── gen_structures.py                every structure .nbt, jigsaw pool, worldgen JSON, spawner config, size/rarity packs
│   ├── make_sovereign.py                boss + drone models, animations, 128x128 atlas, glowmasks, overdrive texture (+ the .bbmodels)
│   ├── make_assets.py                   block textures, models, blockstates, lang, sounds.json, advancements, icon
│   └── make_audio.py                    every sound effect + the industrial-metal boss theme (.ogg)
└── src/
    ├── main/java/com/trialsreforged/
    │   ├── TrialsReforged.java          entrypoint, config-selected built-in data packs
    │   ├── TRConfig.java                config/trialsreforged.json
    │   ├── registry/                    ModBlocks, ModBlockEntities, ModEntities, ModItems, ModSounds
    │   ├── block/
    │   │   ├── WingCoreBlock(+Entity)        3-wave sequence per wing -> one shared Trial Key
    │   │   ├── PuzzleControllerBlock(+Entity) LIGHTS_OUT, BULB_CODE, LEVER_ORDER, TARGETS, PISTON_MAZE, RUST_FLOOR, secrets
    │   │   ├── SovereignAltarBlock(+Entity)  wakes the boss, opens the arena seal
    │   │   ├── TrialGateBlock               DOOR / LOCK gates
    │   │   ├── BrittleTuffBlock             collapsing floor that grows back
    │   │   ├── WindVentBlock(+Entity)       wind-tunnel parkour
    │   │   ├── AmbushTriggerBlock(+Entity)  ambush corridors
    │   │   ├── AmbientEmitterBlock          particles + chamber hum (client only)
    │   │   ├── MoltenGrateBlock             the arena's phase-2 floor: burns, never destroys items
    │   │   └── SteamVentBlock               always-visible steam plume + hiss, light scald
    │   ├── chamber/                     ChamberData (saved progress), Chambers (locate), WingType
    │   ├── rules/ChamberRules.java      vault/ominous gating, Heavy Core rule, omen pause, no-one-shot, traps-never-kill
    │   ├── entity/                      TrialSovereign (the mech), ClockworkDrone, ShakeHub (camera-shake hand-off)
    │   ├── finding/                     ChamberFinder (vents, compass, maps, exploration), SteamVentRuin
    │   ├── compat/UntraceableHooks.java optional announcements when Untraceable SMP is installed
    │   ├── command/TRCommands.java      /trialsreforged status | reset
    │   └── debug/SelfTest.java          CI-only (needs -Dtrialsreforged.selftest=true)
    ├── client/java/com/trialsreforged/client/
    │   ├── TrialsReforgedClient.java    renderers + render layers
    │   ├── SovereignRenderer.java       GeckoLib renderer + glow layer, eye tracking, shed armor, overdrive texture
    │   ├── DroneRenderer.java           Clockwork Drone renderer
    │   ├── SovereignHud.java            the brass boss bar (phase notches, VENTS OPEN / CORE EXPOSED)
    │   ├── ScreenShake.java             camera shake from stomps and slams (config: screenShake)
    │   └── BossMusic.java               boss theme while it's alive, vanilla music paused
    └── main/resources/
        ├── fabric.mod.json
        ├── assets/trialsreforged/       blockstates, models, items, textures, geckolib/{models,animations}, sounds, lang
        ├── data/trialsreforged/
        │   ├── structure/               124 .nbt templates (atrium, shaft, arena, 4 wings x corridors/rooms/core/sides, plug)
        │   ├── worldgen/structure/reforged_trial_chambers.json
        │   ├── worldgen/template_pool/  atrium, shaft, arena, plug, <wing>/{corridor_1..4, room_1..3, core, side}
        │   ├── trial_spawner/<wing>/    spawner configs (normal + ominous)
        │   ├── advancement/             root, 4 wings, all wings, puzzle, secrets, Sovereign
        │   └── tags/worldgen/structure/
        ├── data/minecraft/worldgen/structure_set/trial_chambers.json     (points vanilla placement at the new structure)
        ├── data/minecraft/tags/worldgen/structure/on_trial_chambers_maps.json  (explorer maps find the new chambers)
        └── resourcepacks/               size_large, size_normal, rarity_common, rarity_very_rare, spawner_keys
```

---

## How it plays

**Structure.** You arrive in a two-storey **atrium** (Y −30) with corner updraft lifts up to the balcony. Four corridors lead out of it:

| Direction | Wing | Rooms (3 are picked per wing) | Vertical |
|---|---|---|---|
| N | **Wind Wing** | wind-tunnel parkour, target gallery (TARGETS), breeze spire | climbs about 6 blocks per room |
| E | **Copper Forge Wing** | moving piston walls + lever lock (LEVER_ORDER), rusting hall (RUST_FLOOR), bulb foundry (LIGHTS_OUT) | level |
| S | **Flooded Vault Wing** | half-flooded cistern (BULB_CODE), sluice (LEVER_ORDER), sunken collapsing walkway | sinks about 3 blocks per room |
| W | **Collapsed Maze Wing** | random maze with brittle floor + ambush crawlspace, lights hall (LIGHTS_OUT), ambush hall | level, two floors |

Each wing is a long hallway, built the way vanilla trial chambers are: seven 9-block hallway slices with pots, barrels, spawner nooks and ambush tiles, then the **Wing Core room** at the end. The Wind Wing's hallway climbs two staircases and the Flooded Vault's sinks two. The wing's three rooms open off the hallway's sides through copper-framed doors (slices 3, 4 and 6). Other side doors lead to supply rooms, ambush dead ends or **secret rooms** (cracked wall, wind-charge switch, hidden lever, copper-bulb code), and plenty are sealed, like vanilla's doors to nowhere.

**Loot.** Every table stays vanilla. Only the way you get to it changes:

* **Trial Keys** come only from clearing a wing's full wave sequence (3 waves, scaled like a vanilla spawner for each extra player). Each clear drops one key for the team, and the wing can be run again after a 30-minute cooldown. Trial spawners only eject consumables.
* **Vaults** sit behind puzzle gates, and the Wing Core room's vault opens when its waves are cleared. Vanilla's once-per-player rule still applies.
* **Ominous vaults, ominous waves and ominous spawners** stay locked until *that chamber's* Sovereign falls. Inside a locked chamber your Trial Omen is paused, not lost, and you get it back when you leave.
* **Heavy Core** comes only from the arena vault. Any other ominous vault re-rolls a Heavy Core from the same untouched vanilla table.
* **Secret rooms** hold bonus vaults that use the same vanilla tables.

**Finding a chamber (no villagers).**

* **Steam Vents.** Above every chamber stands a ruined platform of copper pipes with steam vents on it. The tall chimney's plume is drawn like signal-fire smoke, so you can spot it from far away, and the vents hiss. A lined, lit ladder shaft drops straight down from the platform through the atrium ceiling onto its balcony. Standing on a vent scalds a little. (No vent is built when the spot is under water.)
* **Cave exposure.** Chambers aren't wrapped in a stone shell any more, so caves run right up against their walls and miners stumble into them.
* **Resonance Compass.** Craft it from a compass, 4 copper blocks, 2 redstone blocks and 2 iron blocks. Hold it in either hand: it points at the nearest chamber that nobody has explored yet, and ticks faster and higher-pitched as you close in. Use it to re-aim straight away.
* **Trial Maps.** Mineshaft, dungeon, ruined portal, shipwreck and buried treasure chests have a 10% chance of a Trial Map. It's added as a new pool; nothing that was already in those tables changes.
* **Secret barrels.** Each secret room has a barrel with a Trial Map that leads on to the next chamber.
* A chamber counts as **explored** once anyone stands in its atrium. Compasses and maps skip it from then on.
* Chambers are rare: about 2,000 blocks apart by default (`spawnRarity`).

**The Trial Sovereign** is a towering steampunk war mech, a little over five blocks tall: brass and copper armor plates, exposed gears that never stop turning, pistons on every joint, three smokestacks, a caged furnace core glowing in its chest, a single red eye that follows you, a huge piston hammer for a right arm and a wind-charge cannon for a left. It's built for players in full netherite: 600 health (+50% for each extra player) and heavy armor, about 5–10 minutes solo.

* **Armor and weak points.** Hits to its armor do almost nothing. After every heavy attack its **back vents** blow open for a moment: hit it from behind. Every third heavy attack it **overheats**, the cage doors swing open, and its **furnace core** takes bonus damage from the front. A wind charge down the cannon (or into the vortex intake) while it winds up jams it the same way, and in phase 2 a lightning rod striking next to it shorts it out. The boss bar says `VENTS OPEN` or `CORE EXPOSED` while a window lasts.
* **Phase 1 (100–65%)**: piston-hammer slams that send a shockwave rolling across the floor (jump it), wind-cannon volleys you can dodge, and Clockwork Drones (plus a breeze) launched from its back.
* **Phase 2 (65–30%)**: its armor plates blow off and it walks faster. Three sectors of the arena floor turn into **molten grates** (they burn; they never destroy items), a **steam-vortex** pull, and **copper lightning rods** that call down strikes (no fire).
* **Phase 3 (below 30%)**: **overdrive**. The core burns red. A charging **rush** (it staggers if it hits a wall), a leaping **ground-smash combo** into a hammer slam, **steam walls** that close in and shrink the arena, and shorter stun windows.
* **Fairness rules**:
  * every attack has its own wind-up pose, sound and particles;
  * one hit can't take more than 6% of its health;
  * a hit can't take a player in full diamond or netherite from 90%+ health to dead;
  * leave the arena and it resets to full health.
* **Feel**: heavy metal footsteps, a grinding-gear roar, hissing steam, sparks and smoke, and camera shake on stomps and slams (`screenShake`).
* **Death**: plates blow off, the core overloads in a blast (no block damage) and the machine collapses.
* **On defeat**:
  * the arena vault unseals and drops one Ominous Trial Key;
  * ominous mode unlocks for that chamber;
  * you get the "Dethroned" advancement;
  * it can't be fought again in that chamber.

**Config** (`config/trialsreforged.json`) covers:

* `structureSize` (huge / large / normal)
* `spawnRarity` (common ≈ 550 blocks apart / rare ≈ 2,000 / very_rare ≈ 3,000)
* `steamVents`, `steamVentScald`, `resonanceCompass`, `trialMaps`, `trialMapChance`
* `bossHealthMultiplier`, `bossDamageMultiplier`, `bossHealthPerExtraPlayer` (0.5), `bossMaxDamagePerHit`, `bossLeashTicks`
* `wavesPerWing` (3), `wingCooldownMinutes` (30, like a vanilla spawner), `extraMobsPerPlayer` (1, vanilla scaling)
* `screenShake`, `untraceableHooks`
* a `rules` block that turns each rule change on or off

Size and rarity only affect newly generated chunks.

---

## Structure / NBT plan

All templates come from `tools/gen_structures.py`. Edit the script and re-run it; don't hand-edit the .nbt files. They're written in the 1.21.1 NBT format (DataVersion 3955), and the game's DataFixer upgrades them on load.

| Piece | Size (x·y·z) | Jigsaw connectors |
|---|---|---|
| `atrium` (start pool) | 35·22·35 | 4 side exits → `<wing>/corridor_1` (priority 8), floor centre ↓ `shaft` (priority 10, aligned) |
| `shaft` | 5·8·5 | ↑ entry, ↓ `arena`; bottom layer is the **Sovereign Seal** |
| `arena` | 41·23·41 | ↑ entry at the north edge (ladder up the wall) |
| `<wing>/hall_<variant>_s<step>` | 9·8·9 (stairs 9·12·9) | N entry, S exit → `hall_<step+1>` (or `core` after step 7, placed first), side doors → `room_<n>` or `side` |
| `<wing>/room_<type>_s<step>` | 19·11–19·19 | N entry (at entry height), exit → `corridor_<step+1>`, sides → `<wing>/side` |
| `<wing>/core` | 19·14·19 | N entry only; DOOR gates in the doorway |
| `<wing>/side_<kind>` | 9·8·16 | N entry (terminal) |
| `plug` | 3·3·1 | fallback for every pool, so an unused doorway gets sealed |

* Every piece has one inbound connector named `trialsreforged:entry`. All outbound connectors are named `trialsreforged:exit` and target `entry`, so a piece can only ever attach by its entrance. Which pool a connector draws from decides what attaches there.
* Step-numbered copies of each room (`_s1`, `_s2`, `_s3`) keep every wing a single guaranteed chain, so each wing always ends in its core.
* Mechanism data lives in block-entity NBT inside the templates:
  * puzzle controller: `Puzzle`, `Radius`, `Secret`
  * Wing Core: `Wing`
  * wind vent: `Range`, `Power`, `OnTicks`, `OffTicks`
  * ambush tile: `Wing`, `Count`
  * trial spawners: `normal_config` / `ominous_config` pointing at `data/trialsreforged/trial_spawner/...`
  * vaults: the vanilla `config`, with the vanilla reward tables and keys
* Structure: jigsaw, `size` 20 (the maximum depth), `max_distance_from_center` 116, start Y −30, `terrain_adaptation: beard_thin` (no stone shell, so caves expose it; the pieces' own walls keep water and lava out), vanilla trial chamber biomes.
* Secret side rooms each hold a barrel with `trialsreforged:chests/secret_barrel` (a Trial Map via vanilla's `exploration_map` function, plus a few supplies). `trialsreforged:inject/trial_map` is the map pool that's added to vanilla chests.
* The steam vent ruin isn't a template: `finding/SteamVentRuin.java` builds it once, when the chamber's start chunk loads, above the atrium's north balcony (local x 9–11, z 1–3), which is clear of the lifts, chests and doors for every rotation. Vanilla's own chamber uses the same caps, so the extra size comes from bigger rooms, the climbing and sinking wings, side branches on every room, and the arena far below.
* Placement: overrides `minecraft:trial_chambers` (same salt), spacing 120 / separation 48 by default (vanilla is 34 / 12; `very_rare` is 180 / 72). Trial explorer maps point at the new chambers, and the vanilla "Minecraft: Trial(s) Edition" advancement triggers inside them.

---

## Building

**On GitHub:** push to `main`. The workflow resolves the newest Fabric Loader, Fabric API and GeckoLib 5 for 1.21.11, then:

1. builds the jar;
2. starts a real dedicated server that places a chamber, counts its pieces, renders slice maps and ticks the boss;
3. publishes `trials-reforged-<version>.jar` as a release (`build-N`).

Build logs, the self-test result and slice maps also go to the `ci-log` branch.

**Locally:** install **JDK 25** (Loom 1.19 needs it to *run* Gradle; the mod itself still compiles to Java 21), then run:

```
./gradlew build                     # jar in build/libs/
./gradlew runClient                 # test in game
```

**To play:** put the jar into `mods/` together with **Fabric API** and **GeckoLib 5** (Fabric, 1.21.11), plus Untraceable SMP if you use it. Then make a new world, or explore new chunks.

**To regenerate content:**

```
pip install nbtlib numpy scipy pillow     # and ffmpeg with libvorbis for audio
python3 tools/gen_structures.py           # structures, pools, worldgen, spawner configs, packs
python3 tools/make_sovereign.py           # boss model, animations, texture, .bbmodel (PREVIEW=out.png also renders a preview)
python3 tools/make_assets.py              # block assets, lang, sounds.json, advancements, icon
python3 tools/make_audio.py               # sounds + music
```

**Boss model and texture plan** (all generated by `tools/make_sovereign.py`, editable in Blockbench):

* **Bones** (37): `root → hips → thigh/shin/foot ×2` (shin pistons pump while walking), `torso` with `waist_gear`, the `core` (pulses), `door_left/right` (the furnace cage, swing open when stunned), `vent_flap_left/right` (back vents), three smokestacks with `cap_*` bones that puff, `neck → head` (turns to track you), `pauldron_*`, `thigh_plate_*` and `back_plate` (blown off in phase 2), `shoulder_* → arm_* → forearm_*`, the `hammer_ram` and the `cannon_drum`.
* **Two controllers**: `main` (idle, walk, awaken, hammer_tell/hammer, cannon_tell/cannon, summon, vortex_tell/vortex, rods, stun_start/stunned, vent, phase_shift, overdrive, rush_tell/rush, smash_tell/smash_air/smash, death) and `machinery`, which keeps the gears spinning, stacks puffing and core pulsing all the time (`machinery`, `machinery_overdrive`, `machinery_death`).
* **Texture**: a 128x128 pixel-art atlas. Each material is painted once as a tile (riveted brass, worn brass, copper with verdigris creeping from the seams, blackened-iron armor with brass trim, smokestack with soot, pipes, piston rods, cut-out gears, the furnace cage, the molten core, the eye, louvred vents, the hammer face, the cannon muzzle) and every face samples its material's tile through per-face UVs. `_glowmask.png` keeps the core, eye, vents, muzzle and hammer rim bright in the dark; `trial_sovereign_overdrive.png` re-paints the core red for phase 3.
* `PREVIEW=out.png python3 tools/make_sovereign.py` renders preview sheets (rest pose and several attack poses) without starting the game.

**Editing the boss in Blockbench:**

1. Open `blockbench/trial_sovereign.bbmodel` in Blockbench with the GeckoLib plugin.
2. Export the model and animations over `assets/trialsreforged/geckolib/{models,animations}/entity/`.
3. Save the texture over `textures/entity/trial_sovereign.png`.
4. Paint glowing parts into `trial_sovereign_glowmask.png`.
5. Keep the bone names (the animations target them) and the animation names (the entity plays them by name).

**Commands:**

* `/locate structure trialsreforged:reforged_trial_chambers`
* `/trialsreforged status`
* `/trialsreforged reset` (ops)
* `/trialsreforged sovereign phase2 | phase3 | stun | vent` (ops, for testing the fight)
