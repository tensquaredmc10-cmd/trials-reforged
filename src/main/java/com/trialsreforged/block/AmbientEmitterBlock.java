package com.trialsreforged.block;

import com.mojang.serialization.MapCodec;
import com.trialsreforged.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * Ceiling vent built into every room. Purely cosmetic, client-side only: drifting particles that match the wing
 * and a low chamber hum now and then. No block entity, no server cost.
 */
public class AmbientEmitterBlock extends Block {
    public static final MapCodec<AmbientEmitterBlock> CODEC = simpleCodec(AmbientEmitterBlock::new);
    public static final EnumProperty<Theme> THEME = EnumProperty.create("theme", Theme.class);

    public enum Theme implements StringRepresentable {
        ATRIUM, WIND, FORGE, FLOODED, MAZE, ARENA;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public AmbientEmitterBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(THEME, Theme.ATRIUM));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(THEME);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        Theme t = state.getValue(THEME);
        ParticleOptions particle = switch (t) {
            case WIND -> ParticleTypes.SMALL_GUST;
            case FORGE -> ParticleTypes.SMALL_FLAME;
            case FLOODED -> ParticleTypes.DRIPPING_WATER;
            case MAZE -> ParticleTypes.WHITE_ASH;
            case ARENA -> ParticleTypes.ELECTRIC_SPARK;
            default -> ParticleTypes.WHITE_ASH;
        };
        int count = t == Theme.WIND ? 1 : 2;
        for (int i = 0; i < count; i++) {
            double x = pos.getX() + random.nextDouble() * 3 - 1;
            double z = pos.getZ() + random.nextDouble() * 3 - 1;
            double vy = t == Theme.FORGE ? 0.02 : -0.02;
            if (random.nextInt(t == Theme.WIND ? 6 : 2) == 0)
                level.addParticle(particle, x, pos.getY() - 0.1, z, 0, vy, 0);
        }
        if (random.nextInt(160) == 0)
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, ModSounds.CHAMBER_AMBIENT,
                    SoundSource.AMBIENT, 0.5f, 0.85f + random.nextFloat() * 0.3f, false);
    }
}
