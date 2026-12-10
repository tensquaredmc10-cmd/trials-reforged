package com.trialsreforged.chamber;

import com.trialsreforged.TRConfig;
import com.trialsreforged.TrialsReforged;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.OptionalLong;

/** Finds which Reforged Trial Chamber (if any) a position belongs to. */
public final class Chambers {
    private Chambers() {}

    public static final ResourceKey<Structure> STRUCTURE =
            ResourceKey.create(Registries.STRUCTURE, TrialsReforged.id("reforged_trial_chambers"));

    /** Structure tag holding just the Reforged chambers (data/trialsreforged/tags/worldgen/structure/reforged_trial_chambers.json). */
    public static final TagKey<Structure> TAG = TagKey.create(Registries.STRUCTURE, TrialsReforged.id("reforged_trial_chambers"));

    /** The chamber id (its start chunk packed into a long), or empty when the position is outside every chamber piece. */
    public static OptionalLong at(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return OptionalLong.empty();
        StructureStart start = level.structureManager().getStructureWithPieceAt(pos, TAG);
        if (start == null || !start.isValid()) return OptionalLong.empty();
        return OptionalLong.of(start.getChunkPos().toLong());
    }

    /** Is ominous mode unlocked at this position? True outside chambers (vanilla rules apply there). */
    public static boolean ominousUnlocked(ServerLevel level, BlockPos pos) {
        if (!TRConfig.get().rules.ominousNeedsBoss) return true;
        OptionalLong id = at(level, pos);
        return id.isEmpty() || ChamberData.get(level).chamber(id.getAsLong()).bossDefeated;
    }
}
