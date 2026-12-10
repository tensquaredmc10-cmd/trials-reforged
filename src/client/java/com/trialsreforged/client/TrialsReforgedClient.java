package com.trialsreforged.client;

import com.trialsreforged.registry.ModBlocks;
import com.trialsreforged.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;

public final class TrialsReforgedClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ModEntities.TRIAL_SOVEREIGN, SovereignRenderer::new);
        EntityRendererRegistry.register(ModEntities.CLOCKWORK_DRONE, DroneRenderer::new);
        BlockRenderLayerMap.putBlocks(ChunkSectionLayer.CUTOUT, ModBlocks.TRIAL_GATE, ModBlocks.AMBIENT_EMITTER, ModBlocks.WING_CORE,
                ModBlocks.SOVEREIGN_ALTAR, ModBlocks.BRITTLE_TUFF, ModBlocks.CRACKED_TUFF_BRICKS, ModBlocks.WARDED_TUFF_BRICKS, ModBlocks.WIND_VENT,
                ModBlocks.STEAM_VENT);
        BossMusic.init();
        ScreenShake.init();
        SovereignHud.init();
    }
}
