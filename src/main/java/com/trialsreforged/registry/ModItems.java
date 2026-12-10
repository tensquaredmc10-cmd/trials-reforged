package com.trialsreforged.registry;

import com.trialsreforged.TrialsReforged;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;

/** Block items (for builders and testing) plus a creative tab. No new loot items: every reward stays vanilla. */
public final class ModItems {
    private ModItems() {}

    private static final List<Item> ALL = new ArrayList<>();

    public static Item TRIAL_COMPASS;

    public static void init() {
        Identifier compassId = TrialsReforged.id("trial_compass");
        TRIAL_COMPASS = Registry.register(BuiltInRegistries.ITEM, compassId, new com.trialsreforged.item.TrialCompassItem(
                new Item.Properties().setId(ResourceKey.create(Registries.ITEM, compassId)).stacksTo(1)));
        ALL.add(TRIAL_COMPASS);
        for (Block b : ModBlocks.ALL) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(b);
            Item item = new BlockItem(b, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix());
            ALL.add(Registry.register(BuiltInRegistries.ITEM, id, item));
        }

        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, TrialsReforged.id("main"), FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.trialsreforged"))
                .icon(() -> new ItemStack(ModBlocks.WING_CORE))
                .displayItems((params, out) -> ALL.forEach(out::accept))
                .build());
    }
}
