package com.trialsreforged.registry;

import com.trialsreforged.TrialsReforged;
import com.trialsreforged.entity.ClockworkDrone;
import com.trialsreforged.entity.TrialSovereign;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    private ModEntities() {}

    private static final ResourceKey<EntityType<?>> SOVEREIGN_KEY = ResourceKey.create(Registries.ENTITY_TYPE, TrialsReforged.id("trial_sovereign"));

    private static final ResourceKey<EntityType<?>> DRONE_KEY = ResourceKey.create(Registries.ENTITY_TYPE, TrialsReforged.id("clockwork_drone"));

    /** A war mech a little over five blocks tall (smokestacks included). */
    public static final EntityType<TrialSovereign> TRIAL_SOVEREIGN = Registry.register(BuiltInRegistries.ENTITY_TYPE, SOVEREIGN_KEY,
            EntityType.Builder.of(TrialSovereign::new, MobCategory.MONSTER)
                    .sized(2.6f, 4.9f)
                    .eyeHeight(4.25f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .build(SOVEREIGN_KEY));

    public static final EntityType<ClockworkDrone> CLOCKWORK_DRONE = Registry.register(BuiltInRegistries.ENTITY_TYPE, DRONE_KEY,
            EntityType.Builder.of(ClockworkDrone::new, MobCategory.MONSTER)
                    .sized(0.6f, 0.7f)
                    .eyeHeight(0.45f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .build(DRONE_KEY));

    public static void init() {
        FabricDefaultAttributeRegistry.register(TRIAL_SOVEREIGN, TrialSovereign.createAttributes());
        FabricDefaultAttributeRegistry.register(CLOCKWORK_DRONE, ClockworkDrone.createAttributes());
    }
}
