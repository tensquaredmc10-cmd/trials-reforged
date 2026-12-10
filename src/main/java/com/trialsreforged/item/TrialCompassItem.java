package com.trialsreforged.item;

import com.trialsreforged.chamber.Chambers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.Level;

import java.util.Optional;

/**
 * Trial Compass: crafted from a compass, copper and tuff. Use it and the needle locks onto the nearest
 * Reforged Trial Chamber (like a lodestone compass). Use it again any time to re-aim at whichever chamber is closest.
 * Made for worlds without villagers, where the Trial Explorer Map can't be bought.
 */
public class TrialCompassItem extends Item {
    private static final int SEARCH_RADIUS_CHUNKS = 100;

    public TrialCompassItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        player.getCooldowns().addCooldown(stack, 60);

        var structures = sl.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(Chambers.STRUCTURE);
        if (structures.isEmpty()) return InteractionResult.FAIL;
        var found = sl.getChunkSource().getGenerator().findNearestMapStructure(sl, HolderSet.direct(structures.get()),
                player.blockPosition(), SEARCH_RADIUS_CHUNKS, false);
        if (found == null) {
            player.displayClientMessage(Component.literal("The needle spins. No Trial Chamber within reach of this land.").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.FAIL;
        }
        BlockPos target = new BlockPos(found.getFirst().getX(), -30, found.getFirst().getZ());
        stack.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(sl.dimension(), target)), false));
        int dist = (int) Math.sqrt(player.blockPosition().distSqr(new BlockPos(target.getX(), player.getBlockY(), target.getZ())));
        player.displayClientMessage(Component.literal("The needle swings toward a Trial Chamber, about " + dist + " blocks away, deep underground.")
                .withStyle(ChatFormatting.GOLD), true);
        sl.playSound(null, player.blockPosition(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1f, 0.8f);
        return InteractionResult.SUCCESS;
    }
}
