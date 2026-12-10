package com.trialsreforged.registry;

import com.trialsreforged.TrialsReforged;
import com.trialsreforged.block.AmbushTriggerBlockEntity;
import com.trialsreforged.block.PuzzleControllerBlockEntity;
import com.trialsreforged.block.SovereignAltarBlockEntity;
import com.trialsreforged.block.WindVentBlockEntity;
import com.trialsreforged.block.WingCoreBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    private ModBlockEntities() {}

    public static final BlockEntityType<WindVentBlockEntity> WIND_VENT = reg("wind_vent", WindVentBlockEntity::new, ModBlocks.WIND_VENT);
    public static final BlockEntityType<AmbushTriggerBlockEntity> AMBUSH_TRIGGER = reg("ambush_trigger", AmbushTriggerBlockEntity::new, ModBlocks.AMBUSH_TRIGGER);
    public static final BlockEntityType<WingCoreBlockEntity> WING_CORE = reg("wing_core", WingCoreBlockEntity::new, ModBlocks.WING_CORE);
    public static final BlockEntityType<PuzzleControllerBlockEntity> PUZZLE_CONTROLLER = reg("puzzle_controller", PuzzleControllerBlockEntity::new, ModBlocks.PUZZLE_CONTROLLER);
    public static final BlockEntityType<SovereignAltarBlockEntity> SOVEREIGN_ALTAR = reg("sovereign_altar", SovereignAltarBlockEntity::new, ModBlocks.SOVEREIGN_ALTAR);

    private static <T extends BlockEntity> BlockEntityType<T> reg(String name, FabricBlockEntityTypeBuilder.Factory<T> factory, Block block) {
        return Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, TrialsReforged.id(name), FabricBlockEntityTypeBuilder.create(factory, block).build());
    }

    public static void init() {}
}
