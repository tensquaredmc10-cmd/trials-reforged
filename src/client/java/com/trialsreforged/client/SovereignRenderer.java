package com.trialsreforged.client;

import com.trialsreforged.TrialsReforged;
import com.trialsreforged.entity.TrialSovereign;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import software.bernie.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;

/**
 * GeckoLib renderer. Model, animations and texture:
 *   assets/trialsreforged/geckolib/models/entity/trial_sovereign.geo.json
 *   assets/trialsreforged/geckolib/animations/entity/trial_sovereign.animation.json
 *   assets/trialsreforged/textures/entity/trial_sovereign.png (+ _glowmask.png for the glowing wind core and vortex)
 * The editable Blockbench project is blockbench/trial_sovereign.bbmodel.
 */
public class SovereignRenderer<R extends LivingEntityRenderState & GeoRenderState> extends GeoEntityRenderer<TrialSovereign, R> {
    public SovereignRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(TrialsReforged.id("trial_sovereign")));
        withRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 1.6f;
    }
}
