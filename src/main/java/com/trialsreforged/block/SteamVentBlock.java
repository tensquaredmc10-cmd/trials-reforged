package com.trialsreforged.block;

import com.mojang.serialization.MapCodec;
import com.trialsreforged.TRConfig;
import com.trialsreforged.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Steam vent: the copper mouth of a pipe that runs down to a Trial Chamber's furnaces. It sends up a tall column of
 * steam you can see from far away (the same always-visible plume a signal campfire makes) and hisses now and then.
 * Standing on it scalds a little (config: steamVentScald).
 */
public class SteamVentBlock extends Block {
    public static final MapCodec<SteamVentBlock> CODEC = simpleCodec(SteamVentBlock::new);

    public SteamVentBlock(Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (TRConfig.get().steamVentScald && level instanceof ServerLevel sl && entity instanceof LivingEntity living
                && !living.fireImmune() && !entity.isSteppingCarefully() && level.getGameTime() % 20 == 0)
            living.hurtServer(sl, sl.damageSources().hotFloor(), 1.0f);
        super.stepOn(level, pos, state, entity);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        double x = pos.getX() + 0.5, y = pos.getY() + 1.0, z = pos.getZ() + 0.5;
        // the tall plume: always rendered, like signal-fire smoke, so it shows up from a distance
        level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, x + random.nextGaussian() * 0.15, y, z + random.nextGaussian() * 0.15,
                0, 0.07 + random.nextDouble() * 0.03, 0);
        for (int i = 0; i < 2; i++)
            level.addParticle(ParticleTypes.CLOUD, x + random.nextGaussian() * 0.2, y, z + random.nextGaussian() * 0.2,
                    random.nextGaussian() * 0.02, 0.18 + random.nextDouble() * 0.1, random.nextGaussian() * 0.02);
        if (random.nextInt(30) == 0)
            level.playLocalSound(x, y, z, ModSounds.STEAM_VENT_HISS, SoundSource.BLOCKS, 1.4f, 0.8f + random.nextFloat() * 0.35f, false);
    }
}
