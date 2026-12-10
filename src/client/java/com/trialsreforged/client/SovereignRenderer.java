package com.trialsreforged.client;

import com.trialsreforged.TrialsReforged;
import com.trialsreforged.entity.TrialSovereign;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import software.bernie.geckolib.constant.DefaultAnimations;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.base.BoneSnapshots;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;

/**
 * GeckoLib renderer for the Trial Sovereign. Model, animations and textures:
 *   assets/trialsreforged/geckolib/models/entity/trial_sovereign.geo.json
 *   assets/trialsreforged/geckolib/animations/entity/trial_sovereign.animation.json
 *   assets/trialsreforged/textures/entity/trial_sovereign.png (+ _glowmask.png: furnace core, eye, vents, cannon, hammer rim)
 *   assets/trialsreforged/textures/entity/trial_sovereign_overdrive.png (+ _glowmask.png): phase 3, the core burns red
 * The editable Blockbench project is blockbench/trial_sovereign.bbmodel.
 *
 * <p>The head bone turns toward whatever it's looking at, so the eye tracks you. Once phase 2 starts, the armor plates that
 * blew off in the phase-shift animation stay gone.</p>
 */
public class SovereignRenderer<R extends LivingEntityRenderState & GeoRenderState> extends GeoEntityRenderer<TrialSovereign, R> {
    static final DataTicket<Integer> PHASE = DataTicket.create("trialsreforged_sovereign_phase", Integer.class);
    static final DataTicket<Integer> STATE = DataTicket.create("trialsreforged_sovereign_state", Integer.class);
    private static final String[] PLATES = {"pauldron_left", "pauldron_right", "thigh_plate_left", "thigh_plate_right", "back_plate"};

    public SovereignRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        withRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 1.8f;
    }

    @Override
    public void addRenderData(TrialSovereign animatable, Void relatedObject, R renderState, float partialTick) {
        renderState.addGeckolibData(PHASE, animatable.phase());
        renderState.addGeckolibData(STATE, animatable.isDeadOrDying() ? TrialSovereign.DEATH : animatable.animState());
    }

    @Override
    public void adjustModelBonesForRender(RenderPassInfo<R> renderPassInfo, BoneSnapshots snapshots) {
        Integer state = renderPassInfo.getGeckolibData(STATE);
        if (state == null || state != TrialSovereign.DEATH)
            DefaultAnimations.hardcodedHeadRotation(renderPassInfo, snapshots, "head");   // the eye tracks you
        Integer phase = renderPassInfo.getGeckolibData(PHASE);
        if (phase == null || phase < 2 || state == null || state == TrialSovereign.PHASE_SHIFT || state == TrialSovereign.DEATH) return;
        for (String plate : PLATES)
            snapshots.ifPresent(plate, s -> s.skipRender(true).skipChildrenRender(true));
    }

    /** Swaps to the red-hot overdrive texture (and its glowmask) in phase 3. */
    static final class Model extends DefaultedEntityGeoModel<TrialSovereign> {
        private static final Identifier OVERDRIVE = TrialsReforged.id("textures/entity/trial_sovereign_overdrive.png");

        Model() {
            super(TrialsReforged.id("trial_sovereign"));
        }

        @Override
        public Identifier getTextureResource(GeoRenderState renderState) {
            Integer phase = renderState.getGeckolibData(PHASE);
            return phase != null && phase >= 3 ? OVERDRIVE : super.getTextureResource(renderState);
        }
    }
}
