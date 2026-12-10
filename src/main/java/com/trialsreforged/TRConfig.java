package com.trialsreforged;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** config/trialsreforged.json. Missing keys fall back to the defaults below; the file is rewritten with every key on load. */
public final class TRConfig {
    // ---- Structure (applied through built-in data packs; takes effect for newly generated chunks) ----
    /** "huge" (default, jigsaw depth 20 / 128 blocks), "large" or "normal" (close to vanilla). */
    public String structureSize = "huge";
    /** "common" (vanilla spacing, ~550 blocks apart), "rare" (default, ~2000 blocks apart) or "very_rare" (~3000). */
    public String spawnRarity = "rare";

    // ---- Finding chambers (no villagers needed) ----
    /** Copper-pipe ruins with a steam plume on the surface above each chamber, with a ladder shaft down to its atrium. */
    public boolean steamVents = true;
    /** Standing on a steam vent scalds a little. */
    public boolean steamVentScald = true;
    /** The Resonance Compass can be crafted and points to the nearest unexplored chamber. */
    public boolean resonanceCompass = true;
    /** Trial Maps can turn up in mineshaft, dungeon, ruined portal, shipwreck and buried treasure chests. */
    public boolean trialMaps = true;
    /** Chance of a Trial Map in each of those chests (0.10 = 10%). */
    public double trialMapChance = 0.10;

    // ---- Client ----
    /** The Sovereign's stomps and slams shake your camera. */
    public boolean screenShake = true;

    // ---- Untraceable SMP ----
    /** When Untraceable SMP is installed: server-wide announcements for chamber discoveries and Sovereign kills. */
    public boolean untraceableHooks = true;

    // ---- Trial Sovereign ----
    /** Multiplies the boss's base health (600, tuned for one player in full netherite: about 5-10 minutes). */
    public double bossHealthMultiplier = 1.0;
    public double bossDamageMultiplier = 1.0;
    /** Extra boss health per additional player in the arena, as a fraction of base (0.5 = +50% each). */
    public double bossHealthPerExtraPlayer = 0.5;
    /** The most one hit can take off the boss, as a fraction of its max health. Stops one-shot cheese (e.g. huge mace drops). */
    public double bossMaxDamagePerHit = 0.06;
    /** Ticks with nobody near the arena before the boss leaves and resets to full health. */
    public int bossLeashTicks = 200;

    // ---- Wings ----
    public int wavesPerWing = 3;
    /** Minutes before a cleared wing can run its waves again (for another key). 30 matches a vanilla trial spawner. */
    public int wingCooldownMinutes = 30;
    /** Extra mobs per wave for every player beyond the first. 1 matches vanilla trial spawner scaling. */
    public int extraMobsPerPlayer = 1;

    // ---- Individual rule changes ----
    public Rules rules = new Rules();

    public static final class Rules {
        /** Trial Keys come only from clearing a wing's waves. Off = spawners also eject keys like vanilla. */
        public boolean keysOnlyFromWings = true;
        /** Vaults sit behind puzzle gates. Off = every puzzle gate starts open. */
        public boolean vaultsBehindPuzzles = true;
        /** Ominous vaults, ominous waves and ominous spawners stay locked until that chamber's Sovereign falls. */
        public boolean ominousNeedsBoss = true;
        /** Heavy Cores only come out of the arena vault; other ominous vaults re-roll a Heavy Core from the same vanilla table. */
        public boolean heavyCoreOnlyFromArena = true;
        /** The arena seal opens only after all four wings are cleared. Off = the seal is open from the start. */
        public boolean arenaSealedUntilWingsCleared = true;
        /** A Sovereign hit can't take a player in full diamond or netherite from 90%+ health to dead. */
        public boolean noOneShots = true;
        /** Apply the no-one-shot rule to every player, whatever their armor. */
        public boolean noOneShotsForAnyArmor = false;
        /** Traps (collapsing floors, rusting floors) never take a player below half a heart. */
        public boolean trapsNeverKill = true;
    }

    private static TRConfig INSTANCE = new TRConfig();

    public static TRConfig get() {
        return INSTANCE;
    }

    static void load() {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        Path file = FabricLoader.getInstance().getConfigDir().resolve("trialsreforged.json");
        try {
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file)) {
                    TRConfig c = gson.fromJson(r, TRConfig.class);
                    if (c != null) INSTANCE = c;
                }
            }
            if (INSTANCE.rules == null) INSTANCE.rules = new Rules();
            INSTANCE.sanitize();
            Files.createDirectories(file.getParent());
            try (Writer w = Files.newBufferedWriter(file)) {
                gson.toJson(INSTANCE, w);
            }
        } catch (Exception e) {
            TrialsReforged.LOG.error("Could not read config/trialsreforged.json, using defaults", e);
            INSTANCE = new TRConfig();
        }
    }

    private void sanitize() {
        if (!structureSize.equals("huge") && !structureSize.equals("large") && !structureSize.equals("normal")) structureSize = "huge";
        if (!spawnRarity.equals("common") && !spawnRarity.equals("rare") && !spawnRarity.equals("very_rare")) spawnRarity = "rare";
        bossHealthMultiplier = Math.max(0.1, bossHealthMultiplier);
        bossDamageMultiplier = Math.max(0.1, bossDamageMultiplier);
        bossHealthPerExtraPlayer = Math.max(0, bossHealthPerExtraPlayer);
        bossMaxDamagePerHit = Math.min(1, Math.max(0.01, bossMaxDamagePerHit));
        bossLeashTicks = Math.max(40, bossLeashTicks);
        wavesPerWing = Math.max(1, Math.min(10, wavesPerWing));
        wingCooldownMinutes = Math.max(0, wingCooldownMinutes);
        extraMobsPerPlayer = Math.max(0, extraMobsPerPlayer);
        trialMapChance = Math.max(0, Math.min(1, trialMapChance));
    }
}
