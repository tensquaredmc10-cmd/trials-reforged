package com.trialsreforged.registry;

import com.trialsreforged.TrialsReforged;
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

    /** About 3x player height. */
    public static final EntityType<TrialSovereign> TRIAL_SOVEREIGN = Registry.register(BuiltInRegistries.ENTITY_TYPE, SOVEREIGN_KEY,
            EntityType.Builder.of(TrialSovereign::new, MobCategory.MONSTER)
                    .sized(2.4f, 5.4f)
                    .eyeHeight(4.6f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .build(SOVEREIGN_KEY));

    public static void init() {
        FabricDefaultAttributeRegistry.register(TRIAL_SOVEREIGN, TrialSovereign.createAttributes());
    }
}
