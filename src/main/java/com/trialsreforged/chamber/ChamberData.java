package com.trialsreforged.chamber;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.trialsreforged.TrialsReforged;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Per-dimension progress for every Reforged Trial Chamber, keyed by the chamber's structure start chunk.
 * Holds which wings are cleared, whether the Sovereign has fallen (which unlocks ominous mode for that chamber only),
 * where its altar is, and Trial Omen effects that were paused while a player was inside a still-locked chamber.
 */
public final class ChamberData extends SavedData {

    public static final class Chamber {
        public boolean bossDefeated;
        public int wingsCleared;
        public Optional<BlockPos> altar = Optional.empty();
        /** Someone has stood in its atrium: the Resonance Compass and Trial Maps skip it from now on. */
        public boolean explored;
        /** Its surface steam vent ruin has been built. */
        public boolean ventBuilt;

        static final Codec<Chamber> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.optionalFieldOf("boss_defeated", false).forGetter(c -> c.bossDefeated),
                Codec.INT.optionalFieldOf("wings_cleared", 0).forGetter(c -> c.wingsCleared),
                BlockPos.CODEC.optionalFieldOf("altar").forGetter(c -> c.altar),
                Codec.BOOL.optionalFieldOf("explored", false).forGetter(c -> c.explored),
                Codec.BOOL.optionalFieldOf("vent_built", false).forGetter(c -> c.ventBuilt)
        ).apply(i, (b, w, a, e, v) -> {
            Chamber c = new Chamber();
            c.bossDefeated = b;
            c.wingsCleared = w;
            c.altar = a;
            c.explored = e;
            c.ventBuilt = v;
            return c;
        }));

        public boolean wingCleared(WingType w) {
            return w.bit >= 0 && (wingsCleared & (1 << w.bit)) != 0;
        }

        public boolean allWingsCleared() {
            return (wingsCleared & WingType.ALL_WINGS) == WingType.ALL_WINGS;
        }
    }

    /** A Trial Omen that was paused (duration, amplifier) while its owner stood in a locked chamber. */
    public record PausedOmen(int duration, int amplifier) {
        static final Codec<PausedOmen> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("duration").forGetter(PausedOmen::duration),
                Codec.INT.fieldOf("amplifier").forGetter(PausedOmen::amplifier)
        ).apply(i, PausedOmen::new));
    }

    private final Map<String, Chamber> chambers;
    private final Map<String, PausedOmen> pausedOmens;

    private static final Codec<ChamberData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Chamber.CODEC).optionalFieldOf("chambers", Map.of()).forGetter(d -> d.chambers),
            Codec.unboundedMap(Codec.STRING, PausedOmen.CODEC).optionalFieldOf("paused_omens", Map.of()).forGetter(d -> d.pausedOmens)
    ).apply(i, ChamberData::new));

    public static final SavedDataType<ChamberData> TYPE =
            new SavedDataType<>(TrialsReforged.MOD_ID + "_chambers", ChamberData::new, CODEC, null);

    private ChamberData() {
        this(Map.of(), Map.of());
    }

    private ChamberData(Map<String, Chamber> chambers, Map<String, PausedOmen> omens) {
        this.chambers = new HashMap<>(chambers);
        this.pausedOmens = new HashMap<>(omens);
    }

    public static ChamberData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public Chamber chamber(long id) {
        return chambers.computeIfAbsent(Long.toString(id), k -> new Chamber());
    }

    public void clearWing(long id, WingType w) {
        if (w.bit < 0) return;
        chamber(id).wingsCleared |= 1 << w.bit;
        setDirty();
    }

    public void defeatBoss(long id) {
        chamber(id).bossDefeated = true;
        setDirty();
    }

    /** Read-only lookup that doesn't create an entry. */
    public boolean isExplored(long id) {
        Chamber c = chambers.get(Long.toString(id));
        return c != null && c.explored;
    }

    public void markExplored(long id) {
        Chamber c = chamber(id);
        if (!c.explored) {
            c.explored = true;
            setDirty();
        }
    }

    public boolean ventBuilt(long id) {
        Chamber c = chambers.get(Long.toString(id));
        return c != null && c.ventBuilt;
    }

    public void markVentBuilt(long id) {
        chamber(id).ventBuilt = true;
        setDirty();
    }

    public void setAltar(long id, BlockPos pos) {
        Chamber c = chamber(id);
        if (c.altar.isEmpty() || !c.altar.get().equals(pos)) {
            c.altar = Optional.of(pos.immutable());
            setDirty();
        }
    }

    public void reset(long id) {
        chambers.remove(Long.toString(id));
        setDirty();
    }

    public Optional<PausedOmen> pausedOmen(String uuid) {
        return Optional.ofNullable(pausedOmens.get(uuid));
    }

    public void pauseOmen(String uuid, PausedOmen omen) {
        pausedOmens.put(uuid, omen);
        setDirty();
    }

    public void clearPausedOmen(String uuid) {
        if (pausedOmens.remove(uuid) != null) setDirty();
    }
}
