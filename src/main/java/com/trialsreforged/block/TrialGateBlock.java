package com.trialsreforged.block;

import com.mojang.serialization.MapCodec;
import com.trialsreforged.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Copper-barred gate. DOOR gates are normally open and slam shut while a wing's waves run.
 * LOCK gates are normally shut and open when a puzzle (or the boss, or a secret switch) says so. Unbreakable.
 */
public class TrialGateBlock extends Block {
    public static final MapCodec<TrialGateBlock> CODEC = simpleCodec(TrialGateBlock::new);
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);

    public enum Kind implements StringRepresentable {
        DOOR("door"), LOCK("lock");
        private final String name;
        Kind(String n) { name = n; }
        @Override public String getSerializedName() { return name; }
    }

    public TrialGateBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false).setValue(KIND, Kind.LOCK));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(OPEN, KIND);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return state.getValue(OPEN) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    /** Opens or closes every gate of one kind within a cube around a point. Returns how many changed. */
    public static int setGates(ServerLevel level, BlockPos center, int radius, Kind kind, boolean open) {
        int changed = 0;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof TrialGateBlock && s.getValue(KIND) == kind && s.getValue(OPEN) != open) {
                level.setBlock(p, s.setValue(OPEN, open), Block.UPDATE_ALL);
                changed++;
            }
        }
        if (changed > 0) level.playSound(null, center, ModSounds.GATE_MOVE, SoundSource.BLOCKS, 1.2f, open ? 1.1f : 0.8f);
        return changed;
    }
}
