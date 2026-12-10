package com.trialsreforged.compat;

import com.trialsreforged.TRConfig;
import com.trialsreforged.TrialsReforged;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Small, optional hooks for when Untraceable SMP (mod id "fracture") is installed too. Nothing of Untraceable SMP is
 * touched: no mixins, no calls into its code, no changes to its structures, story, quests, bots or PvP tiers.
 * The hooks only add server-wide announcements that suit a shared SMP world. Turn them off with "untraceableHooks": false.
 */
public final class UntraceableHooks {
    private UntraceableHooks() {}

    public static boolean active() {
        return TRConfig.get().untraceableHooks && TrialsReforged.untraceablePresent();
    }

    /** First time anyone sets foot in a chamber's atrium. */
    public static void onChamberDiscovered(ServerLevel level, ServerPlayer player) {
        if (!active()) return;
        broadcast(level, Component.literal("⚙ " + player.getName().getString() + " found a Trial Chamber.").withStyle(ChatFormatting.GOLD));
    }

    public static void onSovereignDefeated(ServerLevel level, ServerPlayer player) {
        if (!active()) return;
        broadcast(level, Component.literal("⚔ " + player.getName().getString() + " dethroned the Trial Sovereign.").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
    }

    private static void broadcast(ServerLevel level, Component msg) {
        level.getServer().getPlayerList().broadcastSystemMessage(msg, false);
    }
}
