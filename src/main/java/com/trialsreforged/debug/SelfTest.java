package com.trialsreforged.debug;

import com.trialsreforged.TrialsReforged;
import com.trialsreforged.entity.TrialSovereign;
import com.trialsreforged.registry.ModBlocks;
import com.trialsreforged.registry.ModEntities;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * CI-only self test (run with -Dtrialsreforged.selftest=true, never active otherwise):
 * places a Reforged Trial Chamber with /place, counts what generated, renders horizontal slice maps to PNG,
 * wakes the Trial Sovereign and lets it tick, then stops the server. Results go to selftest_result.txt.
 */
public final class SelfTest {
    private SelfTest() {}

    private static int tick = 0;
    private static BlockPos altar = null;
    private static final StringBuilder out = new StringBuilder();
    private static boolean failed = false;

    public static void init() {
        if (!Boolean.getBoolean("trialsreforged.selftest")) return;
        TrialsReforged.LOG.warn("Trials Reforged SELF TEST mode");
        ServerLifecycleEvents.SERVER_STARTED.register(server -> run(server));
        ServerTickEvents.END_SERVER_TICK.register(SelfTest::tickTest);
    }

    private static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        int ox = 0, oz = 0;
        // Find a naturally generated chamber the way /locate does, then let normal worldgen build it as chunks load.
        try {
            var holder = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
                    .getOrThrow(com.trialsreforged.chamber.Chambers.STRUCTURE);
            var found = level.getChunkSource().getGenerator().findNearestMapStructure(level,
                    net.minecraft.core.HolderSet.direct(holder), BlockPos.ZERO, 100, false);
            if (found != null) {
                ox = found.getFirst().getX();
                oz = found.getFirst().getZ();
                chamberId = new net.minecraft.world.level.ChunkPos(found.getFirst()).toLong();
                // keep the atrium and arena area loaded so the steam vent ruin gets built and the boss keeps ticking
                for (int cx = (ox >> 4) - 8; cx <= (ox >> 4) + 8; cx++)
                    for (int cz = (oz >> 4) - 8; cz <= (oz >> 4) + 8; cz++)
                        level.setChunkForced(cx, cz, true);
                out.append("located chamber at ").append(ox).append(", ").append(oz).append('\n');
                var chunk = level.getChunk(ox >> 4, oz >> 4);
                var start = chunk.getStartForStructure(holder.value());
                if (start != null) {
                    out.append("pieces: ").append(start.getPieces().size()).append('\n');
                    for (var piece : start.getPieces()) {
                        String name = piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pe ? pe.getElement().toString() : piece.getClass().getSimpleName();
                        out.append("  ").append(name).append(" ").append(piece.getBoundingBox()).append('\n');
                    }
                }
            } else {
                out.append("locate found nothing within 100 chunks\n");
                failed = true;
            }
        } catch (Exception e) {
            out.append("locate error: ").append(e).append('\n');
            failed = true;
        }
        Map<String, Integer> counts = new TreeMap<>();
        Map<Block, Integer> colors = colorMap();
        int[] ys = {-58, -56, -52, -45, -38, -33, -29, -26, -23, -20, -17, -12, -6, 0};
        int R = 136;
        BufferedImage[] maps = new BufferedImage[ys.length];
        for (int i = 0; i < ys.length; i++) maps[i] = new BufferedImage(R * 2, R * 2, BufferedImage.TYPE_INT_RGB);
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE, minY = 999, maxY = -999;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        java.util.Set<Block> sampled = new java.util.HashSet<>();
        for (int x = -R; x < R; x++) for (int z = -R; z < R; z++) {
            level.getChunk((ox + x) >> 4, (oz + z) >> 4);
            for (int y = -63; y <= 30; y++) {
                p.set(ox + x, y, oz + z);
                BlockState s = level.getBlockState(p);
                Block b = s.getBlock();
                String key = BuiltInRegistries.BLOCK.getKey(b).toString();
                boolean ours = key.startsWith(TrialsReforged.MOD_ID) || b == Blocks.TRIAL_SPAWNER || b == Blocks.VAULT || b == Blocks.JIGSAW
                        || key.contains("tuff_bricks") || key.contains("polished_tuff") || (key.contains("copper") && !key.contains("ore") && !key.contains("raw_"));
                if (ours) {
                    counts.merge(key, 1, Integer::sum);
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
                    minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                }
                if (b == ModBlocks.SOVEREIGN_ALTAR) altar = p.immutable();
                if ((b == Blocks.TRIAL_SPAWNER || b == Blocks.VAULT) && sampled.add(b)) {
                    var be = level.getBlockEntity(p);
                    if (be != null) out.append("sample ").append(key).append(": ").append(be.saveWithoutMetadata(level.registryAccess()).toString(), 0,
                            Math.min(600, be.saveWithoutMetadata(level.registryAccess()).toString().length())).append('\n');
                }
                for (int i = 0; i < ys.length; i++) if (ys[i] == y) maps[i].setRGB(x + R, z + R, color(s, colors));
            }
        }
        out.append("structure blocks by type:\n");
        counts.forEach((k, v) -> { if (!k.contains("tuff") || k.startsWith(TrialsReforged.MOD_ID)) out.append("  ").append(k).append(" = ").append(v).append('\n'); });
        out.append("extent x ").append(minX).append("..").append(maxX).append("  z ").append(minZ).append("..").append(maxZ)
                .append("  y ").append(minY).append("..").append(maxY).append('\n');
        out.append("width ").append(maxX - minX + 1).append(" x ").append(maxZ - minZ + 1).append(" x ").append(maxY - minY + 1).append('\n');
        int cores = counts.getOrDefault("trialsreforged:wing_core", 0);
        int jigsaws = counts.getOrDefault("minecraft:jigsaw", 0);
        out.append("wing_cores=").append(cores).append(" altar=").append(altar).append(" leftover_jigsaws=").append(jigsaws).append('\n');
        if (altar == null || cores < 1) failed = true;
        try {
            for (int i = 0; i < ys.length; i++) ImageIO.write(maps[i], "png", new File("slice_y" + ys[i] + ".png"));
        } catch (Exception e) {
            out.append("map error ").append(e).append('\n');
        }
        if (altar != null) {
            TrialSovereign boss = ModEntities.TRIAL_SOVEREIGN.create(level, EntitySpawnReason.TRIGGERED);
            if (boss != null) {
                boss.snapTo(altar.getX() + 0.5, altar.getY() + 1.2, altar.getZ() + 0.5, 0, 0);
                boss.setHome(altar.above(), Long.MIN_VALUE);
                level.addFreshEntity(boss);
                out.append("boss spawned\n");
            }
        }
    }

    private static long chamberId = Long.MIN_VALUE;

    private static void tickTest(MinecraftServer server) {
        if (tick == 240 && chamberId != Long.MIN_VALUE) {
            ServerLevel level = server.overworld();
            boolean vent = com.trialsreforged.chamber.ChamberData.get(level).ventBuilt(chamberId);
            out.append("steam vent ruin built: ").append(vent).append('\n');
            if (altar != null) {
                int vents = 0;
                for (BlockPos q : BlockPos.betweenClosed(altar.offset(-130, 0, -130).atY(-10), altar.offset(130, 0, 130).atY(140)))
                    if (level.isLoaded(q) && level.getBlockState(q).is(ModBlocks.STEAM_VENT)) vents++;
                out.append("steam vent blocks found: ").append(vents).append('\n');
                var holder = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getOrThrow(com.trialsreforged.chamber.Chambers.STRUCTURE);
                var st = level.getChunk(net.minecraft.world.level.ChunkPos.getX(chamberId), net.minecraft.world.level.ChunkPos.getZ(chamberId)).getStartForStructure(holder.value());
                if (st != null) {
                    var bb = st.getPieces().get(0).getBoundingBox();
                    int vx = bb.minX() + 10, vz = bb.minZ() + 2;
                    out.append("vent spot ").append(vx).append(',').append(vz)
                            .append(" surface=").append(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, vx, vz))
                            .append(" floor=").append(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, vx, vz))
                            .append(" atriumTop=").append(bb.maxY())
                            .append(" blockAtSurface=").append(level.getBlockState(new BlockPos(vx, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, vx, vz) - 1, vz))).append('\n');
                }
            }
            var bosses = level.getEntitiesOfClass(TrialSovereign.class, new net.minecraft.world.phys.AABB(altar == null ? BlockPos.ZERO : altar).inflate(64));
            for (TrialSovereign b : bosses)
                out.append("boss state=").append(b.animState()).append(" phase=").append(b.phase()).append(" hp=").append(b.getHealth()).append('/').append(b.getMaxHealth()).append('\n');
            var compass = com.trialsreforged.finding.ChamberFinder.nearestUnexplored(level, BlockPos.ZERO);
            out.append("compass from 0,0 -> ").append(compass.map(BlockPos::toString).orElse("nothing")).append('\n');
        }
        if (++tick == 260) {
            out.append("ticked 260 server ticks with the boss loaded\n");
            out.append(failed ? "RESULT=FAIL\n" : "RESULT=OK\n");
            try {
                Files.writeString(new File("selftest_result.txt").toPath(), out.toString());
            } catch (Exception ignored) {}
            TrialsReforged.LOG.info("SELFTEST DONE:\n{}", out);
            server.halt(false);
        }
    }

    private static Map<Block, Integer> colorMap() {
        Map<Block, Integer> m = new HashMap<>();
        m.put(ModBlocks.WING_CORE, 0xFFD040);
        m.put(ModBlocks.SOVEREIGN_ALTAR, 0xFF00FF);
        m.put(ModBlocks.SOVEREIGN_SEAL, 0xC000C0);
        m.put(ModBlocks.TRIAL_GATE, 0xFF8000);
        m.put(ModBlocks.PUZZLE_CONTROLLER, 0x00FF00);
        m.put(ModBlocks.WIND_VENT, 0xA0F0FF);
        m.put(ModBlocks.BRITTLE_TUFF, 0x806040);
        m.put(ModBlocks.AMBUSH_TRIGGER, 0xFF0000);
        m.put(ModBlocks.CRACKED_TUFF_BRICKS, 0x9080FF);
        m.put(ModBlocks.WARDED_TUFF_BRICKS, 0x404060);
        m.put(Blocks.VAULT, 0xFFFFFF);
        m.put(Blocks.TRIAL_SPAWNER, 0xFF4040);
        m.put(Blocks.WATER, 0x2040FF);
        m.put(Blocks.JIGSAW, 0x00FFFF);
        m.put(Blocks.CHEST, 0xB07020);
        return m;
    }

    private static int color(BlockState s, Map<Block, Integer> colors) {
        Integer c = colors.get(s.getBlock());
        if (c != null) return c;
        if (s.isAir()) return 0x101010;
        String k = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        if (k.contains("copper")) return 0xC07048;
        if (k.contains("tuff")) return 0x707470;
        return 0x3a3020;
    }
}
