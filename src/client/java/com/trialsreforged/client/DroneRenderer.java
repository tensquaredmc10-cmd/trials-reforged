package com.trialsreforged.client;

import com.trialsreforged.TrialsReforged;
import com.trialsreforged.entity.ClockworkDrone;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import software.bernie.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;

/** Clockwork Drone: geckolib/models/entity/clockwork_drone.geo.json, textures/entity/clockwork_drone.png (+ glowmask for the eye). */
public class DroneRenderer<R extends LivingEntityRenderState & GeoRenderState> extends GeoEntityRenderer<ClockworkDrone, R> {
    public DroneRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(TrialsReforged.id("clockwork_drone")));
        withRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 0.3f;
    }
}
