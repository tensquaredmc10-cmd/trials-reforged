package com.trialsreforged.finding;

import com.trialsreforged.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Builds the surface marker above a chamber: a ruined platform of copper pipes and tuff with steam vents (tall plumes you
 * can see from far away), and a lined, lit ladder shaft that drops straight down through the atrium ceiling to the balcony.
 *
 * <p>The shaft sits over the atrium's north balcony (local x 9-11, z 1-3), clear of the corner lifts, the chests and the
 * doorways. The atrium is square and the same on every side, so this spot works for every rotation.</p>
 */
final class SteamVentRuin {
    private SteamVentRuin() {}

    private static final int FLAGS = Block.UPDATE_CLIENTS;

    static boolean ready(ServerLevel level, BoundingBox atrium) {
        int x = atrium.minX() + 10, z = atrium.minZ() + 2;
        for (int dx = -6; dx <= 6; dx += 12)
            for (int dz = -6; dz <= 6; dz += 12)
                if (!level.isLoaded(new BlockPos(x + dx, 64, z + dz))) return false;
        return level.isLoaded(new BlockPos(x, 64, z));
    }

    /** Blocks that belong to a Reforged Trial Chamber (its own pieces can sit above the atrium). */
    private static boolean chamberBlock(BlockState s) {
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        return id.startsWith("trialsreforged:") || id.contains("tuff") || id.contains("copper") || s.is(Blocks.TRIAL_SPAWNER) || s.is(Blocks.VAULT);
    }

    private static final String[] BUILT = {"planks", "brick", "glass", "wool", "concrete", "slab", "stairs", "door", "fence", "carpet",
            "_bed", "scaffolding", "lantern", "torch", "rail", "iron_bars", "chain", "lamp", "quartz", "polished", "cut_", "chiseled",
            "sea_lantern", "crafting", "furnace", "barrel", "chest", "sign", "banner", "ladder", "button", "pressure_plate",
            "bookshelf", "tnt", "hay_block", "stained", "smithing", "anvil", "beacon", "lectern", "bell", "cobweb", "spawner"};

    /** True when the platform area or the shaft's path holds anything built (outside the chamber itself). */
    private static boolean somethingBuilt(ServerLevel level, int cx, int cz, int fromY, int fy) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = fy - 3; y <= fy + 12; y++)
            for (int dx = -6; dx <= 6; dx++)
                for (int dz = -6; dz <= 6; dz++)
                    if (built(level, p.set(cx + dx, y, cz + dz))) return true;
        for (int y = fromY; y < fy - 3; y++)
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++)
                    if (built(level, p.set(cx + dx, y, cz + dz))) return true;
        return false;
    }

    private static boolean built(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.isAir() || chamberBlock(s)) return false;
        String path = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        boolean hit = level.getBlockEntity(p) != null;
        for (String k : BUILT) if (path.contains(k)) hit = true;
        if (hit) com.trialsreforged.TrialsReforged.LOG.info("Steam vent site blocked by {} at {}", path, p);
        return hit;
    }

    static void build(ServerLevel level, BoundingBox atrium) {
        int cx = atrium.minX() + 10, cz = atrium.minZ() + 2;  // shaft centre
        int wallZ = atrium.minZ();                             // the atrium's north wall plane: the ladder's backing
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
        int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, cx, cz);
        // Under water the shaft becomes a tower: its walls hold the sea back and the ruin sits on top, just above the waves.
        boolean water = top > floor + 1;
        int fy = water ? top : top - 1;                        // the platform's own level
        if (fy <= atrium.maxY() + 4) return;                   // no room above the chamber
        // Never build over anything someone made: a story set piece, a village, a mineshaft, a player's base.
        if (somethingBuilt(level, cx, cz, atrium.maxY() + 1, fy)) {
            com.trialsreforged.TrialsReforged.LOG.info("No steam vent above the chamber at {} {}: something is already built there", cx, cz);
            return;
        }
        RandomSource r = RandomSource.create(BlockPos.asLong(cx, 0, cz));

        // ---- the shaft: lined with tuff bricks, a lit copper bulb every 8 blocks, ladder on the north side
        BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH);
        for (int y = atrium.maxY() + 1; y <= fy; y++) {
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos p = new BlockPos(cx + dx, y, cz + dz);
                    boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                    if (wall && chamberBlock(level.getBlockState(p))) continue;   // where it crosses a chamber corridor, keep that corridor's walls
                    BlockState s;
                    if (!wall) s = Blocks.AIR.defaultBlockState();
                    else if (y % 8 == 0 && dz == 2 && dx == 0) s = Blocks.WAXED_COPPER_BULB.defaultBlockState().setValue(CopperBulbBlock.LIT, true);
                    else s = (y + dx + dz) % 7 == 0 ? Blocks.POLISHED_TUFF.defaultBlockState() : Blocks.TUFF_BRICKS.defaultBlockState();
                    level.setBlock(p, s, FLAGS);
                }
            level.setBlock(new BlockPos(cx, y, cz - 1), ladder, FLAGS);
        }
        // ---- through the atrium ceiling, and the ladder down its north wall to the balcony
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                level.setBlock(new BlockPos(cx + dx, atrium.maxY(), cz + dz), Blocks.AIR.defaultBlockState(), FLAGS);
        int balcony = atrium.minY() + 10;
        for (int y = atrium.maxY(); y >= balcony; y--) {
            if (!level.getBlockState(new BlockPos(cx, y, wallZ)).isAir())
                level.setBlock(new BlockPos(cx, y, cz - 1), ladder, FLAGS);
        }

        // ---- the ruin on the surface
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = -4; dz <= 4; dz++) {
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) continue;       // the shaft mouth
                if (Math.abs(dx) == 2 && Math.abs(dz) <= 2 || Math.abs(dz) == 2 && Math.abs(dx) <= 2) {
                    level.setBlock(new BlockPos(cx + dx, fy, cz + dz), Blocks.WAXED_EXPOSED_CUT_COPPER.defaultBlockState(), FLAGS); // the rim
                    continue;
                }
                int edge = Math.max(Math.abs(dx), Math.abs(dz));
                if (edge == 4 && r.nextFloat() < 0.4f) continue;              // ruined, broken edge
                BlockState s = switch (r.nextInt(6)) {
                    case 0 -> Blocks.WEATHERED_CUT_COPPER.defaultBlockState();
                    case 1 -> Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
                    case 2 -> Blocks.POLISHED_TUFF.defaultBlockState();
                    default -> Blocks.TUFF_BRICKS.defaultBlockState();
                };
                BlockPos p = new BlockPos(cx + dx, fy, cz + dz);
                level.setBlock(p, s, FLAGS);
                for (int k = 1; k <= 6; k++) {                                 // prop it up on uneven ground
                    BlockPos below = p.below(k);
                    if (!level.getBlockState(below).isAir() && level.getFluidState(below).isEmpty()) break;
                    level.setBlock(below, Blocks.TUFF.defaultBlockState(), FLAGS);
                }
                for (int k = 1; k <= 9; k++) {                                 // clear plants and trees off the platform
                    BlockPos above = p.above(k);
                    if (!level.getBlockState(above).isAir()) level.setBlock(above, Blocks.AIR.defaultBlockState(), FLAGS);
                }
            }

        // four broken pipe columns, one tall chimney with the main vent on top, a pipe bridge
        int[][] cols = {{-3, -3, 3}, {3, -3, 5}, {-3, 3, 2}, {3, 3, 7}};
        BlockState[] pipe = {Blocks.WAXED_CUT_COPPER.defaultBlockState(), Blocks.WAXED_EXPOSED_CUT_COPPER.defaultBlockState(),
                Blocks.WAXED_WEATHERED_CUT_COPPER.defaultBlockState(), Blocks.WAXED_OXIDIZED_CUT_COPPER.defaultBlockState()};
        for (int[] c : cols) {
            int h = c[2];
            for (int k = 1; k <= h; k++) {
                BlockState s = k % 3 == 0 ? Blocks.WAXED_EXPOSED_COPPER_GRATE.defaultBlockState() : pipe[r.nextInt(pipe.length)];
                level.setBlock(new BlockPos(cx + c[0], fy + k, cz + c[1]), s, FLAGS);
            }
            BlockPos cap = new BlockPos(cx + c[0], fy + h + 1, cz + c[1]);
            level.setBlock(cap, h >= 7 ? ModBlocks.STEAM_VENT.defaultBlockState() : Blocks.LIGHTNING_ROD.defaultBlockState(), FLAGS);
        }
        for (int dx = -3; dx <= 3; dx++)                                      // pipe bridge across the back
            level.setBlock(new BlockPos(cx + dx, fy + 5, cz - 3), dx == 0 ? Blocks.WAXED_COPPER_BULB.defaultBlockState().setValue(CopperBulbBlock.LIT, true)
                    : Blocks.WAXED_WEATHERED_CUT_COPPER.defaultBlockState(), FLAGS);
        // low vents on the platform itself, either side of the shaft
        for (int[] v : new int[][]{{-3, 0}, {3, 0}, {0, 3}}) {
            BlockPos p = new BlockPos(cx + v[0], fy, cz + v[1]);
            level.setBlock(p, ModBlocks.STEAM_VENT.defaultBlockState(), FLAGS);
            level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), FLAGS);
        }
    }
}
