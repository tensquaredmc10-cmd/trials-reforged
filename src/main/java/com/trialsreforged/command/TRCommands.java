package com.trialsreforged.command;

import com.trialsreforged.chamber.ChamberData;
import com.trialsreforged.chamber.Chambers;
import com.trialsreforged.chamber.WingType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.OptionalLong;

/** /trialsreforged status - progress of the chamber you're standing in. /trialsreforged reset - (ops) reset that chamber's progress. */
public final class TRCommands {
    private TRCommands() {}

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, env) -> dispatcher.register(
                Commands.literal("trialsreforged")
                        .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                        .then(Commands.literal("reset").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> reset(ctx.getSource())))));
    }

    private static int status(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        BlockPos pos = BlockPos.containing(src.getPosition());
        OptionalLong id = Chambers.at(level, pos);
        if (id.isEmpty()) {
            src.sendSuccess(() -> Component.literal("You're not inside a Reforged Trial Chamber. Try /locate structure trialsreforged:reforged_trial_chambers").withStyle(ChatFormatting.GRAY), false);
            return 0;
        }
        ChamberData.Chamber c = ChamberData.get(level).chamber(id.getAsLong());
        StringBuilder sb = new StringBuilder("Reforged Trial Chamber\n");
        for (WingType w : WingType.values()) {
            if (w == WingType.NONE) continue;
            sb.append("  ").append(w.displayName).append(": ").append(c.wingCleared(w) ? "cleared" : "not cleared").append('\n');
        }
        sb.append("  Arena seal: ").append(c.allWingsCleared() || c.bossDefeated ? "open" : "sealed").append('\n');
        sb.append("  Trial Sovereign: ").append(c.bossDefeated ? "defeated (ominous mode unlocked)" : "undefeated");
        src.sendSuccess(() -> Component.literal(sb.toString()).withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static int reset(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        OptionalLong id = Chambers.at(level, BlockPos.containing(src.getPosition()));
        if (id.isEmpty()) {
            src.sendFailure(Component.literal("Stand inside a Reforged Trial Chamber first."));
            return 0;
        }
        ChamberData.get(level).reset(id.getAsLong());
        src.sendSuccess(() -> Component.literal("Chamber progress reset (wings, seal state and boss). Blocks already changed stay as they are."), true);
        return 1;
    }
}
