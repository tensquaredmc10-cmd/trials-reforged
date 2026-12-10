package com.trialsreforged;

import com.trialsreforged.command.TRCommands;
import com.trialsreforged.registry.ModBlockEntities;
import com.trialsreforged.registry.ModBlocks;
import com.trialsreforged.registry.ModEntities;
import com.trialsreforged.registry.ModItems;
import com.trialsreforged.registry.ModSounds;
import com.trialsreforged.rules.ChamberRules;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Trials Reforged: a bigger trial chamber, a new way to earn its vanilla loot, and the Trial Sovereign.
 * Standalone; runs fine next to Untraceable SMP (mod id "fracture") without touching any of its classes or data.
 */
public final class TrialsReforged implements ModInitializer {
    public static final String MOD_ID = "trialsreforged";
    public static final Logger LOG = LoggerFactory.getLogger("Trials Reforged");

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    /** True when Untraceable SMP is installed. Used for log output and the optional announcement hooks; nothing of it is touched. */
    public static boolean untraceablePresent() {
        return FabricLoader.getInstance().isModLoaded("fracture");
    }

    @Override
    public void onInitialize() {
        TRConfig.load();
        ModSounds.init();
        ModBlocks.init();
        ModBlockEntities.init();
        ModEntities.init();
        ModItems.init();
        ChamberRules.init();
        TRCommands.init();
        com.trialsreforged.finding.ChamberFinder.init();
        registerConfigPacks();
        com.trialsreforged.debug.SelfTest.init();
        LOG.info("Trials Reforged loaded (structure size: {}, rarity: {}){}", TRConfig.get().structureSize, TRConfig.get().spawnRarity,
                untraceablePresent() ? ", running alongside Untraceable SMP" : "");
    }

    /**
     * Structure size and rarity live in worldgen JSON, so the config picks one of the built-in data packs
     * shipped inside the jar (src/main/resources/resourcepacks/...). The default ("huge" / "rare") is the mod's own data.
     */
    private static void registerConfigPacks() {
        TRConfig c = TRConfig.get();
        FabricLoader.getInstance().getModContainer(MOD_ID).ifPresent(mod -> {
            if (!"huge".equals(c.structureSize))
                ResourceLoader.registerBuiltinPack(id("size_" + c.structureSize), mod,
                        Component.literal("Trials Reforged: " + c.structureSize + " chambers"), PackActivationType.ALWAYS_ENABLED);
            if (!"rare".equals(c.spawnRarity))
                ResourceLoader.registerBuiltinPack(id("rarity_" + c.spawnRarity), mod,
                        Component.literal("Trials Reforged: " + c.spawnRarity + " chambers"), PackActivationType.ALWAYS_ENABLED);
            if (!c.rules.keysOnlyFromWings)
                ResourceLoader.registerBuiltinPack(id("spawner_keys"), mod,
                        Component.literal("Trials Reforged: spawners drop keys"), PackActivationType.ALWAYS_ENABLED);
        });
    }
}
