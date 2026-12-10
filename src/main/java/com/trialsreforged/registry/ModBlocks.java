package com.trialsreforged.registry;

import com.trialsreforged.TrialsReforged;
import com.trialsreforged.block.AmbientEmitterBlock;
import com.trialsreforged.block.AmbushTriggerBlock;
import com.trialsreforged.block.BrittleTuffBlock;
import com.trialsreforged.block.PuzzleControllerBlock;
import com.trialsreforged.block.SovereignAltarBlock;
import com.trialsreforged.block.TrialGateBlock;
import com.trialsreforged.block.WindVentBlock;
import com.trialsreforged.block.WingCoreBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class ModBlocks {
    private ModBlocks() {}

    /** Every block, in creative-tab order. */
    public static final List<Block> ALL = new ArrayList<>();

    private static BlockBehaviour.Properties unbreakable(SoundType sound, MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).sound(sound).strength(-1.0f, 3600000.0f).noLootTable();
    }

    public static final Block TRIAL_GATE = reg("trial_gate", TrialGateBlock::new,
            unbreakable(SoundType.COPPER_GRATE, MapColor.COLOR_ORANGE).noOcclusion().isViewBlocking((s, l, p) -> false));
    public static final Block SOVEREIGN_SEAL = reg("sovereign_seal", Block::new,
            unbreakable(SoundType.COPPER, MapColor.COLOR_CYAN).lightLevel(s -> 6));
    public static final Block WARDED_TUFF_BRICKS = reg("warded_tuff_bricks", Block::new,
            unbreakable(SoundType.TUFF_BRICKS, MapColor.TERRACOTTA_GRAY));
    public static final Block CRACKED_TUFF_BRICKS = reg("cracked_tuff_bricks", Block::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_GRAY).sound(SoundType.TUFF_BRICKS).strength(0.8f, 1.0f));
    public static final Block BRITTLE_TUFF = reg("brittle_tuff", BrittleTuffBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_GRAY).sound(SoundType.TUFF).strength(0.5f, 1.0f).noOcclusion());
    public static final Block AMBIENT_EMITTER = reg("ambient_emitter", AmbientEmitterBlock::new,
            unbreakable(SoundType.COPPER_GRATE, MapColor.WARPED_STEM).noOcclusion().lightLevel(s -> 4));
    public static final Block WIND_VENT = reg("wind_vent", WindVentBlock::new,
            unbreakable(SoundType.COPPER, MapColor.COLOR_LIGHT_GRAY).lightLevel(s -> 3));
    public static final Block AMBUSH_TRIGGER = reg("ambush_trigger", AmbushTriggerBlock::new,
            unbreakable(SoundType.TUFF_BRICKS, MapColor.TERRACOTTA_GRAY));
    public static final Block WING_CORE = reg("wing_core", WingCoreBlock::new,
            unbreakable(SoundType.HEAVY_CORE, MapColor.COLOR_ORANGE).lightLevel(s -> 12).noOcclusion());
    public static final Block PUZZLE_CONTROLLER = reg("puzzle_controller", PuzzleControllerBlock::new,
            unbreakable(SoundType.TUFF_BRICKS, MapColor.TERRACOTTA_GRAY));
    public static final Block SOVEREIGN_ALTAR = reg("sovereign_altar", SovereignAltarBlock::new,
            unbreakable(SoundType.HEAVY_CORE, MapColor.COLOR_CYAN).lightLevel(s -> 15).noOcclusion());

    public static final Block MOLTEN_GRATE = reg("molten_grate", com.trialsreforged.block.MoltenGrateBlock::new,
            unbreakable(SoundType.COPPER_GRATE, MapColor.COLOR_ORANGE).lightLevel(s -> 12).emissiveRendering((s, l, p) -> true));
    public static final Block STEAM_VENT = reg("steam_vent", com.trialsreforged.block.SteamVentBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).sound(SoundType.COPPER).strength(3.0f, 6.0f).lightLevel(s -> 5).noLootTable());

    private static Block reg(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
        Identifier id = TrialsReforged.id(name);
        Block block = factory.apply(props.setId(ResourceKey.create(Registries.BLOCK, id)));
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        ALL.add(block);
        return block;
    }

    public static void init() {}
}
