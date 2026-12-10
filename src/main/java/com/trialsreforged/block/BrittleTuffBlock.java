package com.trialsreforged.block;

import com.mojang.serialization.MapCodec;
import com.trialsreforged.registry.ModSounds;
import com.trialsreforged.rules.ChamberRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Collapsing floor tile. Looks like tuff with faint cracks. Stepping on it starts a short crack (sound + dust),
 * then it gives way and may pull its neighbours with it. It grows back after 30 seconds.
 */
public class BrittleTuffBlock extends Block {
    public static final MapCodec<BrittleTuffBlock> CODEC = simpleCodec(BrittleTuffBlock::new);
    /** 0 = solid, 1 = cracking, 2 = gone. */
    public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 2);

    public BrittleTuffBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(STAGE, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(STAGE);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (level instanceof ServerLevel sl && entity instanceof Player p && !p.isSpectator() && !p.isCreative() && state.getValue(STAGE) == 0) {
            crack(sl, pos, state, 14);
        }
        super.stepOn(level, pos, state, entity);
    }

    private void crack(ServerLevel level, BlockPos pos, BlockState state, int delay) {
        level.setBlock(pos, state.setValue(STAGE, 1), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, this, delay);
        level.playSound(null, pos, ModSounds.CRUMBLE, SoundSource.BLOCKS, 0.6f, 1.5f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.TUFF.defaultBlockState()),
                pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 8, 0.3, 0.05, 0.3, 0.05);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int stage = state.getValue(STAGE);
        if (stage == 1) {
            level.setBlock(pos, state.setValue(STAGE, 2), Block.UPDATE_ALL);
            level.playSound(null, pos, ModSounds.CRUMBLE, SoundSource.BLOCKS, 1.0f, 0.8f + random.nextFloat() * 0.3f);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.TUFF.defaultBlockState()),
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 20, 0.3, 0.3, 0.3, 0.1);
            for (Player p : level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(0.5, 2, 0.5)))
                ChamberRules.markTrapFall(p);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = pos.relative(d);
                BlockState ns = level.getBlockState(n);
                if (ns.getBlock() == this && ns.getValue(STAGE) == 0 && random.nextFloat() < 0.55f) crack(level, n, ns, 6 + random.nextInt(8));
            }
            level.scheduleTick(pos, this, 600);
        } else if (stage == 2) {
            if (!level.getEntitiesOfClass(Entity.class, new AABB(pos)).isEmpty()) {
                level.scheduleTick(pos, this, 40); // someone is standing in the gap: try again shortly
                return;
            }
            level.setBlock(pos, state.setValue(STAGE, 0), Block.UPDATE_ALL);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(STAGE) == 2 ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(STAGE) == 2 ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return state.getValue(STAGE) == 2 ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }
}
