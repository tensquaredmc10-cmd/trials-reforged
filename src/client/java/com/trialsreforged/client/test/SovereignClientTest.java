package com.trialsreforged.client.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;

/**
 * CI-only client test (runs only with -Dfabric.client.gametest): opens a creative world, shows every block,
 * summons the Trial Sovereign and takes screenshots, so the GeckoLib model, animations and textures are checked in a real client.
 */
public class SovereignClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        // software rendering in CI is slow: keep the world small so it loads in time
        ctx.runOnClient(mc -> {
            mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
            mc.options.renderDistance().set(4);
            mc.options.simulationDistance().set(5);
        });
        try (TestSingleplayerContext sp = ctx.worldBuilder()
                .adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            sp.getClientWorld().waitForChunksRender();
            TestServerContext s = sp.getServer();
            s.runCommand("gamerule sendCommandFeedback false");
            s.runCommand("gamerule doDaylightCycle false");
            s.runCommand("time set noon");
            s.runCommand("weather clear");
            s.runCommand("execute as @p at @s run fill ~-8 ~-1 ~2 ~8 ~-1 ~16 minecraft:polished_tuff");
            s.runCommand("execute as @p at @s run fill ~-8 ~ ~2 ~8 ~10 ~16 minecraft:air");
            s.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 25");
            String[] blocks = {"wing_core", "sovereign_altar", "trial_gate", "wind_vent", "brittle_tuff", "cracked_tuff_bricks",
                    "warded_tuff_bricks", "sovereign_seal", "ambient_emitter", "ambush_trigger", "steam_vent", "molten_grate"};
            for (int i = 0; i < blocks.length; i++)
                s.runCommand("execute as @p at @s run setblock ~" + (i - 6) + " ~ ~4 trialsreforged:" + blocks[i]);
            ctx.runOnClient(mc -> mc.options.hideGui = true);
            s.runCommand("execute as @p at @s run tp @s ~-0.5 ~2.2 ~-1 0 30");
            ctx.waitTicks(40);
            ctx.takeScreenshot("blocks");
            s.runCommand("execute as @p at @s run tp @s ~0.5 ~ ~1 0 25");  // (the player has dropped back to the floor by now)
            for (int i = 0; i < blocks.length; i++)
                s.runCommand("execute as @p at @s run setblock ~" + (i - 6) + " ~ ~4 minecraft:air");
            s.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 -12");
            s.runCommand("execute as @p at @s run summon trialsreforged:trial_sovereign ~ ~ ~10 {Rotation:[180f,0f],NoAI:1b}");
            ctx.waitTicks(30);
            ctx.takeScreenshot("sovereign_awaken");
            ctx.waitTicks(80);
            ctx.takeScreenshot("sovereign_idle");
            s.runCommand("execute as @p at @s run tp @s ~3 ~ ~5 0 -15");
            ctx.waitTicks(20);
            ctx.takeScreenshot("sovereign_close");
            s.runCommand("execute as @p at @s run tp @s ~-9 ~ ~2 -55 -12");
            ctx.waitTicks(20);
            ctx.takeScreenshot("sovereign_side");
            s.runCommand("execute as @p at @s run tp @s ~6 ~ ~13 180 -12");
            ctx.waitTicks(20);
            ctx.takeScreenshot("sovereign_back");
            s.runCommand("execute as @p at @s run tp @s ~0 ~ ~-13 0 -12");
            s.runCommand("trialsreforged sovereign stun");
            ctx.waitTicks(30);
            ctx.takeScreenshot("sovereign_stunned");
            s.runCommand("trialsreforged sovereign phase2");
            ctx.waitTicks(30);
            ctx.takeScreenshot("sovereign_plates_blow");
            s.runCommand("trialsreforged sovereign vent");
            ctx.waitTicks(30);
            ctx.takeScreenshot("sovereign_phase2");
            s.runCommand("trialsreforged sovereign phase3");
            ctx.runOnClient(mc -> mc.options.hideGui = false);
            ctx.waitTicks(60);
            ctx.takeScreenshot("sovereign_phase3_hud");
            ctx.runOnClient(mc -> mc.options.hideGui = true);
            s.runCommand("execute as @p at @s run summon trialsreforged:clockwork_drone ~1 ~2 ~4 {Rotation:[180f,0f],NoAI:1b}");
            s.runCommand("execute as @p at @s run summon trialsreforged:clockwork_drone ~-1.5 ~2.5 ~5 {Rotation:[160f,0f],NoAI:1b}");
            ctx.waitTicks(20);
            ctx.takeScreenshot("drones");
            s.runCommand("kill @e[type=trialsreforged:trial_sovereign]");
            ctx.waitTicks(50);
            ctx.takeScreenshot("sovereign_death");
        }
        // A normal world: hold a Trial Compass, then photograph a real Reforged chamber.
        try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false)
                .adjustSettings(c -> {
                    c.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
                    c.setSeed("20261210");
                }).create()) {
            sp.getClientWorld().waitForChunksRender();
            TestServerContext s = sp.getServer();
            s.runCommand("gamerule doDaylightCycle false");
            s.runCommand("time set noon");
            s.runCommand("execute as @p at @s run tp @s ~ 200 ~ 0 -15");
            // compass aimed at a point 30 blocks east of the player (east = to the left when facing south)
            s.runCommand("clear @p");
            s.runCommand("give @p trialsreforged:trial_compass");
            s.runCommand("effect give @p minecraft:night_vision infinite 0 true");
            s.runOnServer(server -> {
                var p = server.getPlayerList().getPlayers().get(0);
                p.getInventory().setSelectedSlot(0);
                var stack = p.getInventory().getItem(0);
                stack.set(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER, new net.minecraft.world.item.component.LodestoneTracker(
                        java.util.Optional.of(net.minecraft.core.GlobalPos.of(p.level().dimension(), p.blockPosition().east(30))), false));
            });
            ctx.runOnClient(mc -> mc.options.hideGui = false);
            ctx.waitTicks(30);
            ctx.takeScreenshot("compass_in_hand");
            ctx.runOnClient(mc -> mc.options.hideGui = true);

            int[] spots = s.computeOnServer(server -> {
                var level = server.overworld();
                var holder = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
                        .getOrThrow(com.trialsreforged.chamber.Chambers.STRUCTURE);
                var found = level.getChunkSource().getGenerator().findNearestMapStructure(level,
                        net.minecraft.core.HolderSet.direct(holder), net.minecraft.core.BlockPos.ZERO, 100, false);
                if (found == null) return new int[0];
                var bp = found.getFirst();
                var start = level.getChunk(bp.getX() >> 4, bp.getZ() >> 4).getStartForStructure(holder.value());
                if (start == null) return new int[0];
                int[] out = new int[13];
                java.util.Arrays.fill(out, Integer.MIN_VALUE);
                for (var piece : start.getPieces()) {
                    String n = piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pe ? pe.getElement().toString() : "";
                    var b = piece.getBoundingBox();
                    int slot = n.contains("atrium") ? 0 : n.contains("arena") ? 3 : (n.contains("room_") && out[6] == Integer.MIN_VALUE) ? 6 : -1;
                    if (slot >= 0 && out[slot] == Integer.MIN_VALUE) {
                        out[slot] = b.getCenter().getX(); out[slot + 1] = b.minY(); out[slot + 2] = b.getCenter().getZ();
                        if (slot == 0) {   // where the steam vent ruin goes: above the atrium's north balcony
                            int vx = b.minX() + 10, vz = b.minZ() + 2;
                            level.getChunk(vx >> 4, vz >> 4);
                            out[9] = vx; out[10] = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, vx, vz);
                            out[11] = vz; out[12] = b.minY();
                        }
                    }
                }
                return out;
            });
            int[] rooms = s.computeOnServer(server -> {
                var level = server.overworld();
                var holder = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
                        .getOrThrow(com.trialsreforged.chamber.Chambers.STRUCTURE);
                var found = level.getChunkSource().getGenerator().findNearestMapStructure(level,
                        net.minecraft.core.HolderSet.direct(holder), net.minecraft.core.BlockPos.ZERO, 100, false);
                String[] want = {"wind/room_", "forge/room_", "flooded/room_", "maze/room_", "wind/core", "forge/core", "side_secret", "forge/hall_plain", "maze/hall_", "flooded/hall_sink"};
                int[] out = new int[want.length * 4];
                java.util.Arrays.fill(out, Integer.MIN_VALUE);
                if (found == null) return out;
                var bp = found.getFirst();
                var start = level.getChunk(bp.getX() >> 4, bp.getZ() >> 4).getStartForStructure(holder.value());
                if (start == null) return out;
                for (var piece : start.getPieces()) {
                    String n = piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pe ? pe.getElement().toString() : "";
                    var b = piece.getBoundingBox();
                    for (int i = 0; i < want.length; i++)
                        if (n.contains(want[i]) && out[i * 4] == Integer.MIN_VALUE) {
                            out[i * 4] = b.getCenter().getX(); out[i * 4 + 1] = b.minY(); out[i * 4 + 2] = b.minZ(); out[i * 4 + 3] = b.maxZ();
                        }
                }
                return out;
            });
            String[] roomNames = {"wind_wing_room", "forge_wing_room", "flooded_wing_room", "maze_wing_room", "wind_wing_core", "forge_wing_core", "secret_room", "forge_hallway", "maze_hallway", "flooded_hallway_stairs"};
            for (int i = 0; i < roomNames.length; i++) {
                if (rooms[i * 4] == Integer.MIN_VALUE) continue;
                int x = rooms[i * 4], y = rooms[i * 4 + 1], z0 = rooms[i * 4 + 2], z1 = rooms[i * 4 + 3];
                s.runCommand("tp @p " + x + ".5 " + (y + 2) + " " + (z0 + 2) + ".5 0 12");
                ctx.waitTicks(60);
                sp.getClientWorld().waitForChunksRender();
                ctx.takeScreenshot(roomNames[i]);
                s.runCommand("tp @p " + x + ".5 " + (y + 2) + " " + (z1 - 2) + ".5 180 12");
                ctx.waitTicks(20);
                ctx.takeScreenshot(roomNames[i] + "_back");
            }
            if (spots.length == 13) {
                if (spots[9] != Integer.MIN_VALUE) {
                    int vx = spots[9], vz = spots[11];
                    ctx.runOnClient(mc -> { if (mc.player != null) mc.player.getAbilities().flying = true; });
                    s.runCommand("tp @p " + (vx + 11) + " 100 " + (vz + 11) + " 135 22");
                    ctx.waitTicks(140);   // the chunks load, and the ruin gets built
                    int vy = s.computeOnServer(server -> server.overworld().getHeight(
                            net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, vx + 3, vz + 3));
                    s.runCommand("tp @p " + (vx + 11) + " " + (vy + 4) + " " + (vz + 11) + " 135 18");
                    ctx.waitTicks(40);
                    sp.getClientWorld().waitForChunksRender();
                    ctx.takeScreenshot("steam_vent_ruin");
                    s.runCommand("tp @p " + vx + ".5 " + (vy - 3) + " " + (vz + 3) + ".5 180 72");
                    ctx.waitTicks(30);
                    ctx.takeScreenshot("vent_shaft");
                    s.runCommand("tp @p " + vx + ".5 " + (spots[12] + 10) + " " + (vz + 7) + ".5 180 -35");
                    ctx.waitTicks(60);
                    sp.getClientWorld().waitForChunksRender();
                    ctx.takeScreenshot("atrium_ladder");
                }
                if (spots[0] != Integer.MIN_VALUE) {
                    s.runCommand("tp @p " + (spots[0] - 13) + " " + (spots[1] + 3) + " " + (spots[2] - 13) + " -45 8");
                    ctx.waitTicks(100);
                    sp.getClientWorld().waitForChunksRender();
                    ctx.takeScreenshot("chamber_atrium");
                }
                if (spots[6] != Integer.MIN_VALUE) {
                    s.runCommand("tp @p " + spots[6] + " " + (spots[7] + 2) + " " + (spots[8] - 8) + " 0 8");
                    ctx.waitTicks(80);
                    sp.getClientWorld().waitForChunksRender();
                    ctx.takeScreenshot("chamber_room");
                }
                if (spots[3] != Integer.MIN_VALUE) {
                    s.runCommand("tp @p " + spots[3] + " " + (spots[4] + 11) + " " + (spots[5] - 15) + " 0 25");
                    s.runCommand("summon trialsreforged:trial_sovereign " + spots[3] + " " + (spots[4] + 5) + " " + spots[5] + " {Rotation:[180f,0f]}");
                    ctx.waitTicks(100);
                    sp.getClientWorld().waitForChunksRender();
                    ctx.takeScreenshot("chamber_arena");
                    s.runCommand("tp @p " + spots[3] + " " + (spots[4] + 7) + " " + (spots[5] - 9) + " 0 5");
                    ctx.waitTicks(40);
                    ctx.takeScreenshot("chamber_arena_close");
                }
            }
        }
    }
}
