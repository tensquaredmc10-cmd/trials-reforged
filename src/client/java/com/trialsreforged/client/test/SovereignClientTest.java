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
                    "warded_tuff_bricks", "sovereign_seal", "ambient_emitter", "ambush_trigger"};
            for (int i = 0; i < blocks.length; i++)
                s.runCommand("execute as @p at @s run setblock ~" + (i - 5) + " ~ ~4 trialsreforged:" + blocks[i]);
            ctx.runOnClient(mc -> mc.options.hideGui = true);
            s.runCommand("execute as @p at @s run tp @s ~-0.5 ~2.2 ~-1 0 30");
            ctx.waitTicks(40);
            ctx.takeScreenshot("blocks");
            s.runCommand("execute as @p at @s run tp @s ~0.5 ~-2.2 ~1 0 25");
            for (int i = 0; i < blocks.length; i++)
                s.runCommand("execute as @p at @s run setblock ~" + (i - 5) + " ~ ~5 minecraft:air");
            s.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 -12");
            s.runCommand("execute as @p at @s run summon trialsreforged:trial_sovereign ~ ~ ~10 {Rotation:[180f,0f]}");
            ctx.waitTicks(30);
            ctx.takeScreenshot("sovereign_awaken");
            ctx.waitTicks(80);
            ctx.takeScreenshot("sovereign_idle");
            s.runCommand("execute as @p at @s run tp @s ~-6 ~ ~2 -35 -10");
            ctx.waitTicks(20);
            ctx.takeScreenshot("sovereign_side");
            s.runCommand("execute as @p at @s run tp @s ~3 ~ ~5 0 -15");
            ctx.waitTicks(20);
            ctx.takeScreenshot("sovereign_close");
        }
    }
}
