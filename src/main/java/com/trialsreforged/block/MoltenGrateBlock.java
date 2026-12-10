package com.trialsreforged.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Molten grate: what the Sovereign's arena floor turns into in phase 2. Red-hot copper bars over a furnace glow.
 * Standing on it burns (like a magma block, but harder). It is not lava: nothing you carry is ever destroyed.
 * The arena puts the original floor back when the fight ends or resets.
 */
public class MoltenGrateBlock extends Block {
    public static final MapCodec<MoltenGrateBlock> CODEC = simpleCodec(MoltenGrateBlock::new);

    public MoltenGrateBlock(Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (level instanceof ServerLevel sl && entity instanceof LivingEntity living && !living.fireImmune())
            living.hurtServer(sl, sl.damageSources().hotFloor(), 3.0f);
        super.stepOn(level, pos, state, entity);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(3) == 0)
            level.addParticle(ParticleTypes.SMOKE, pos.getX() + random.nextDouble(), pos.getY() + 1.05, pos.getZ() + random.nextDouble(), 0, 0.04, 0);
        if (random.nextInt(14) == 0)
            level.addParticle(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 0, 0, 0);
        if (random.nextInt(120) == 0)
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.4f, 0.8f + random.nextFloat() * 0.3f, false);
    }
}
