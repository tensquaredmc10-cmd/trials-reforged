# Trials Reforged

A Fabric mod for **Minecraft 1.21.11** (mod id `trialsreforged`). It swaps the vanilla Trial Chamber for a much bigger one with four themed wings, puzzles, traps, secret rooms and a boss: **the Trial Sovereign**.

Every vanilla loot table is left untouched. What changes is how you earn the loot.

It's a standalone add-on that runs alongside **Untraceable SMP** (`fracture`), which is listed as an optional `suggests` dependency. This mod adds no mixins at all (not on Untraceable SMP, and not on vanilla either). It doesn't touch Untraceable SMP's structures, worldgen, story, quests, bots or PvP tiers. It also adds no End Crystals, no Respawn Anchors, and nothing that works like them. Wave mobs spawn with the `TRIAL_SPAWNER` reason, so Untraceable SMP's natural-mob limiter leaves them alone.

* Java 21 bytecode, Fabric Loader + Fabric API, Mojang official mappings, GeckoLib 5 (boss only).
* GitHub Actions builds every push, runs an in-game self test on a real server, and publishes the jar as a release.

---

## Project file tree

```
trials-reforged/
├── .github/workflows/build.yml          CI: build, real-server self test, release; logs + slice maps -> ci-log branch
├── build.gradle  settings.gradle  gradle.properties  gradlew  gradle/wrapper/
├── blockbench/trial_sovereign.bbmodel   editable Blockbench project (GeckoLib animated model)
├── tools/
│   ├── gen_structures.py                every structure .nbt, jigsaw pool, worldgen JSON, spawner config, size/rarity packs
│   ├── make_sovereign.py                boss model/animations/texture (+ the .bbmodel)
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
    │   │   └── AmbientEmitterBlock          particles + chamber hum (client only)
    │   ├── chamber/                     ChamberData (saved progress), Chambers (locate), WingType
    │   ├── rules/ChamberRules.java      vault/ominous gating, Heavy Core rule, omen pause, no-one-shot, traps-never-kill
    │   ├── entity/TrialSovereign.java   the boss (GeckoLib)
    │   ├── command/TRCommands.java      /trialsreforged status | reset
    │   └── debug/SelfTest.java          CI-only (needs -Dtrialsreforged.selftest=true)
    ├── client/java/com/trialsreforged/client/
    │   ├── TrialsReforgedClient.java    renderers + render layers
    │   ├── SovereignRenderer.java       GeckoLib renderer + glow layer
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

Each wing runs corridor → room → corridor → room → corridor → room → corridor → **Wing Core room**. Every room has two optional side doors. These lead to supply rooms, ambush dead ends, or **secret rooms** (cracked wall, wind-charge switch, hidden lever, copper-bulb code), and any that can't fit get sealed with a tuff plug. A ladder shaft under the atrium drops to the **sealed boss arena** near bedrock (floor at Y −57).

**Loot.** Every table stays vanilla. Only the way you get to it changes:

* **Trial Keys** come only from clearing a wing's full wave sequence (3 waves, scaled for each player). Trial spawners only eject consumables.
* **Vaults** sit behind puzzle gates, and the Wing Core room's vault opens when its waves are cleared. Vanilla's once-per-player rule still applies.
* **Ominous vaults, ominous waves and ominous spawners** stay locked until *that chamber's* Sovereign falls. Inside a locked chamber your Trial Omen is paused, not lost, and you get it back when you leave.
* **Heavy Core** comes only from the arena vault. Any other ominous vault re-rolls a Heavy Core from the same untouched vanilla table.
* **Secret rooms** hold bonus vaults that use the same vanilla tables.

**The Trial Sovereign** is a heavy copper knight riding a wind vortex, about 3x player height. Tuned for one player in good gear (about 5–10 minutes), with +60% health for each extra player.

* **Phase 1 (100–60%)**: overhead slam, wind-gust volleys you can dodge, summoned breezes.
* **Phase 2 (60–25%)**: part of the floor collapses into a shallow pit (with ladders), plus vortex pulls and copper lightning rods. Its armor is sealed, so it only takes damage while stunned. To stun it:
  * hit it with a wind charge while it winds up a vortex,
  * lure it next to a rod when the rod strikes,
  * or let it overheat after three big attacks.
* **Phase 3 (<25%)**: enraged, faster attacks, a mace-style leaping ground smash (full damage only dead centre), and a wind wall that shrinks the arena.
* **Fairness rules**:
  * every big attack has its own wind-up pose, sound and particles;
  * one hit can't take more than 6% of its health;
  * a hit can't take a player in full diamond or netherite from 90%+ health to dead;
  * leave the arena and it resets to full health.
* **On defeat**:
  * the arena vault unseals and drops one Ominous Trial Key;
  * ominous mode unlocks for that chamber;
  * you get the "Dethroned" advancement;
  * it can't be fought again in that chamber.

**Config** (`config/trialsreforged.json`) covers:

* `structureSize` (huge / large / normal)
* `spawnRarity` (common / rare / very_rare)
* `bossHealthMultiplier`, `bossDamageMultiplier`, `bossHealthPerExtraPlayer`, `bossMaxDamagePerHit`
* `wavesPerWing`, `wingCooldownMinutes`, `extraMobsPerPlayer`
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
| `<wing>/corridor_<n>_s<step>` | 7·7·5 | N entry, S exit → `room_<step>` (or `core` after step 3) |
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
* Structure: jigsaw, `size` 20 (the maximum depth), `max_distance_from_center` 116 (the most the game allows with `encapsulate`, which adds a 12-block margin up to the 128 cap), start Y −30, `terrain_adaptation: encapsulate`, vanilla trial chamber biomes. Vanilla's own chamber uses the same caps, so the extra size comes from bigger rooms, the climbing and sinking wings, side branches on every room, and the arena far below.
* Placement: overrides `minecraft:trial_chambers` (same salt), spacing 48 / separation 20 by default (vanilla is 34 / 12). Trial explorer maps point at the new chambers, and the vanilla "Minecraft: Trial(s) Edition" advancement triggers inside them.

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
