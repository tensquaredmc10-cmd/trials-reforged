package com.trialsreforged.block;

import com.trialsreforged.TRConfig;
import com.trialsreforged.chamber.Chambers;
import com.trialsreforged.chamber.WingType;
import com.trialsreforged.registry.ModBlockEntities;
import com.trialsreforged.registry.ModSounds;
import com.trialsreforged.util.TRUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class AmbushTriggerBlockEntity extends BlockEntity {
    private WingType wing = WingType.NONE;
    private int count = 3;
    private long rearmAt = 0;

    public AmbushTriggerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.AMBUSH_TRIGGER, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, AmbushTriggerBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || level.getGameTime() % 5 != 0 || level.getGameTime() < be.rearmAt) return;
        Vec3 c = Vec3.atCenterOf(pos.above());
        List<ServerPlayer> near = TRUtil.playersNear(sl, c, 2.2);
        near.removeIf(p -> p.isCreative());
        if (near.isEmpty()) return;

        int players = TRUtil.playersNear(sl, c, 24).size();
        int n = be.count + Math.max(0, players - 1) * TRConfig.get().extraMobsPerPlayer;
        boolean ominous = sl.getPlayers(p -> p.position().distanceToSqr(c) < 24 * 24 && p.hasEffect(MobEffects.TRIAL_OMEN)).size() > 0
                && Chambers.ominousUnlocked(sl, pos);
        List<EntityType<?>> pool = be.wing.mobs;
        for (int i = 0; i < n; i++) {
            BlockPos spot = TRUtil.findSpot(sl, pos, 5, sl.random);
            Mob m = TRUtil.spawnMob(sl, pool.get(sl.random.nextInt(pool.size())), spot, "trialsreforged_ambush");
            if (m == null) continue;
            if (ominous) m.addEffect(new MobEffectInstance(MobEffects.SPEED, 20 * 60 * 5, 0));
            sl.sendParticles(ParticleTypes.TRIAL_SPAWNER_DETECTED_PLAYER, spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5, 12, 0.3, 0.5, 0.3, 0.02);
        }
        sl.playSound(null, pos, ModSounds.AMBUSH, SoundSource.HOSTILE, 1.4f, 1.0f);
        be.rearmAt = level.getGameTime() + 20L * 60 * 10;
        be.setChanged();
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putString("Wing", wing.getSerializedName());
        out.putInt("Count", count);
        out.putLong("RearmAt", rearmAt);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        wing = WingType.byName(in.getStringOr("Wing", "none"));
        count = Math.max(1, Math.min(12, in.getIntOr("Count", 3)));
        rearmAt = in.getLongOr("RearmAt", 0L);
    }
}
