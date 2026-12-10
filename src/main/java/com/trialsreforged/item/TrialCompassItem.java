package com.trialsreforged.item;

import com.trialsreforged.TRConfig;
import com.trialsreforged.finding.ChamberFinder;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Resonance Compass (item id trialsreforged:trial_compass). Crafted from early-game materials: a compass, copper blocks,
 * redstone blocks and iron blocks. Held in either hand it points at the nearest Trial Chamber nobody has explored yet and
 * ticks, faster and higher the closer you get. Use it to re-aim right away. Made for worlds without villagers.
 */
public class TrialCompassItem extends Item {
    public TrialCompassItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!TRConfig.get().resonanceCompass) {
            player.displayClientMessage(Component.literal("The compass is silent (turned off in the server config).").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.FAIL;
        }
        player.getCooldowns().addCooldown(stack, 60);
        int dist = ChamberFinder.aim(sl, sp, stack);
        if (dist < 0) {
            player.displayClientMessage(Component.literal("The needle spins. No unexplored Trial Chamber resonates within reach.").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.FAIL;
        }
        player.displayClientMessage(Component.literal("The needle locks on: an unexplored Trial Chamber, about " + dist + " blocks away, deep underground.")
                .withStyle(ChatFormatting.GOLD), true);
        sl.playSound(null, player.blockPosition(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1f, 0.8f);
        return InteractionResult.SUCCESS;
    }
}
