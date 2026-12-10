package com.trialsreforged.finding;

import com.mojang.datafixers.util.Pair;
import com.trialsreforged.TRConfig;
import com.trialsreforged.TrialsReforged;
import com.trialsreforged.chamber.ChamberData;
import com.trialsreforged.chamber.Chambers;
import com.trialsreforged.compat.UntraceableHooks;
import com.trialsreforged.registry.ModItems;
import com.trialsreforged.registry.ModSounds;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Every villager-free way to find a chamber, in one place:
 * <ul>
 *   <li><b>Steam Vents</b>: when a chamber's start chunk loads, a copper-pipe ruin with a steam plume is built on the
 *       surface above its atrium, with a ladder shaft straight down into the atrium (see {@link SteamVentRuin}).</li>
 *   <li><b>Resonance Compass</b>: points at the nearest chamber nobody has explored yet and ticks faster as you close in.</li>
 *   <li><b>Trial Maps</b>: a chance of one in mineshaft, dungeon, ruined portal, shipwreck and buried treasure chests.
 *       A new pool is added next to the existing ones; nothing already in those tables changes.</li>
 *   <li><b>Exploration</b>: the first time anyone stands in a chamber's atrium it counts as explored, so compasses and maps
 *       (including the ones in secret barrels) move on to the next chamber.</li>
 * </ul>
 * Cave exposure is worldgen (terrain adaptation in the structure JSON).
 */
public final class ChamberFinder {
    private ChamberFinder() {}

    private record PendingVent(ServerLevel level, long id, BoundingBox atrium) {}

    private static final Map<Long, PendingVent> PENDING = new HashMap<>();
    private static final Map<UUID, Integer> TICKS = new HashMap<>();
    private static final Map<UUID, Long> LAST_SEARCH = new HashMap<>();

    /** Vanilla chests that may hold a Trial Map. */
    private static final List<String> MAP_CHESTS = List.of("chests/abandoned_mineshaft", "chests/simple_dungeon", "chests/ruined_portal",
            "chests/shipwreck_map", "chests/shipwreck_supply", "chests/shipwreck_treasure", "chests/buried_treasure");
    private static final ResourceKey<LootTable> TRIAL_MAP_TABLE = ResourceKey.create(Registries.LOOT_TABLE, TrialsReforged.id("inject/trial_map"));

    public static void init() {
        ServerChunkEvents.CHUNK_LOAD.register(ChamberFinder::onChunkLoad);
        ServerTickEvents.END_SERVER_TICK.register(ChamberFinder::tick);
        Set<ResourceKey<LootTable>> mapChests = new java.util.HashSet<>();
        for (String s : MAP_CHESTS) mapChests.add(ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace(s)));
        LootTableEvents.MODIFY.register((key, builder, source, registries) -> {
            TRConfig cfg = TRConfig.get();
            if (!cfg.trialMaps || !source.isBuiltin() || !mapChests.contains(key)) return;
            builder.withPool(LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1))
                    .when(LootItemRandomChanceCondition.randomChance((float) cfg.trialMapChance))
                    .add(NestedLootTable.lootTableReference(TRIAL_MAP_TABLE)));
        });
    }

    // ------------------------------------------------------------------------------------------- steam vents

    private static Holder<Structure> structure(ServerLevel level) {
        return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Chambers.STRUCTURE);
    }

    private static void onChunkLoad(ServerLevel level, LevelChunk chunk) {
        if (!TRConfig.get().steamVents) return;
        StructureStart start = chunk.getStartForStructure(structure(level).value());
        if (start == null || !start.isValid() || start.getPieces().isEmpty()) return;
        long id = start.getChunkPos().toLong();
        if (ChamberData.get(level).ventBuilt(id) || PENDING.containsKey(id)) return;
        PENDING.put(id, new PendingVent(level, id, start.getPieces().get(0).getBoundingBox()));
    }

    private static void tick(MinecraftServer server) {
        int t = server.getTickCount();
        if (t % 20 == 0 && !PENDING.isEmpty()) {
            List<Long> done = new ArrayList<>();
            for (PendingVent v : PENDING.values()) {
                if (SteamVentRuin.ready(v.level(), v.atrium())) {
                    try {
                        SteamVentRuin.build(v.level(), v.atrium());
                    } catch (Exception e) {
                        TrialsReforged.LOG.warn("Could not build a steam vent ruin", e);
                    }
                    ChamberData.get(v.level()).markVentBuilt(v.id());
                    done.add(v.id());
                }
            }
            done.forEach(PENDING::remove);
        }
        for (ServerLevel level : server.getAllLevels()) {
            for (ServerPlayer p : level.players()) {
                if (t % 20 == 0) checkExplored(level, p);
                compassTick(level, p, t);
            }
        }
    }

    // ------------------------------------------------------------------------------------------- exploration

    private static void checkExplored(ServerLevel level, ServerPlayer p) {
        if (p.isSpectator()) return;
        BlockPos pos = p.blockPosition();
        StructureStart start = Chambers.startAt(level, pos);
        if (start == null || !Chambers.inAtrium(start, pos)) return;
        long id = start.getChunkPos().toLong();
        ChamberData data = ChamberData.get(level);
        if (data.isExplored(id)) return;
        data.markExplored(id);
        // Exploration maps (vanilla's exploration_map function) skip structures that already have a reference:
        // marking the chamber here makes Trial Maps from its own secret barrels lead to the next one.
        if (start.canBeReferenced()) level.structureManager().addReference(start);
        UntraceableHooks.onChamberDiscovered(level, p);
    }

    // ------------------------------------------------------------------------------------------- resonance compass

    private static int spacingBlocks() {
        return switch (TRConfig.get().spawnRarity) { case "common" -> 34 * 16; case "very_rare" -> 180 * 16; default -> 120 * 16; };
    }

    /** The nearest chamber nobody has explored yet, as the chamber's start-chunk position (y = atrium floor). */
    public static Optional<BlockPos> nearestUnexplored(ServerLevel level, BlockPos from) {
        Holder<Structure> holder = structure(level);
        ChamberData data = ChamberData.get(level);
        int radius = 8; // in placement cells (one cell = one chamber spacing)
        int d = spacingBlocks();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        int[][] offsets = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        for (int[] o : offsets) {
            BlockPos origin = from.offset(o[0] * d, 0, o[1] * d);
            Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator()
                    .findNearestMapStructure(level, HolderSet.direct(holder), origin, radius, false);
            if (found == null) continue;
            BlockPos bp = found.getFirst();
            long id = new ChunkPos(bp).toLong();
            if (data.isExplored(id)) continue;
            double dist = Math.hypot(bp.getX() - from.getX(), bp.getZ() - from.getZ());
            if (dist < bestDist) { bestDist = dist; best = bp; }
            if (o[0] == 0 && o[1] == 0) break; // the closest one is still unexplored: done
        }
        return best == null ? Optional.empty() : Optional.of(new BlockPos(best.getX() + 8, -30, best.getZ() + 8));
    }

    /** Aims a compass stack. Returns the distance in blocks, or -1 when nothing was found. */
    public static int aim(ServerLevel level, ServerPlayer player, ItemStack stack) {
        LAST_SEARCH.put(player.getUUID(), (long) level.getServer().getTickCount());
        Optional<BlockPos> target = nearestUnexplored(level, player.blockPosition());
        if (target.isEmpty()) {
            stack.remove(DataComponents.LODESTONE_TRACKER);
            return -1;
        }
        BlockPos tp = target.get();
        stack.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(net.minecraft.core.GlobalPos.of(level.dimension(), tp)), false));
        return (int) Math.hypot(tp.getX() - player.getX(), tp.getZ() - player.getZ());
    }

    private static void compassTick(ServerLevel level, ServerPlayer p, int t) {
        if (!TRConfig.get().resonanceCompass) return;
        ItemStack stack = p.getMainHandItem().is(ModItems.TRIAL_COMPASS) ? p.getMainHandItem()
                : p.getOffhandItem().is(ModItems.TRIAL_COMPASS) ? p.getOffhandItem() : ItemStack.EMPTY;
        if (stack.isEmpty()) {
            TICKS.remove(p.getUUID());
            return;
        }
        LodestoneTracker tracker = stack.get(DataComponents.LODESTONE_TRACKER);
        long last = LAST_SEARCH.getOrDefault(p.getUUID(), -10_000L);
        boolean stale = tracker == null || tracker.target().isEmpty()
                || ChamberData.get(level).isExplored(new ChunkPos(tracker.target().get().pos()).toLong());
        if (stale && t - last > 200) { // re-aim on its own every 10 s while it has nothing (or only explored chambers) to point at
            aim(level, p, stack);
            tracker = stack.get(DataComponents.LODESTONE_TRACKER);
        }
        if (tracker == null || tracker.target().isEmpty() || !tracker.target().get().dimension().equals(level.dimension())) return;
        BlockPos tp = tracker.target().get().pos();
        double dist = Math.hypot(tp.getX() - p.getX(), tp.getZ() - p.getZ());
        int interval = (int) Math.max(3, Math.min(40, dist / 24));
        int n = TICKS.merge(p.getUUID(), 1, Integer::sum);
        if (n >= interval) {
            TICKS.put(p.getUUID(), 0);
            float pitch = (float) Math.max(0.7, Math.min(2.0, 2.0 - dist / 600.0));
            level.playSound(null, p.blockPosition(), ModSounds.COMPASS_TICK, SoundSource.PLAYERS, 0.35f, pitch);
        }
    }
}
