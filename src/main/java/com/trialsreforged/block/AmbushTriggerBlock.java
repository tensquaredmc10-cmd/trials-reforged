package com.trialsreforged.block;

import com.mojang.serialization.MapCodec;
import com.trialsreforged.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** A floor tile that looks like chiseled tuff. Walk over it and the corridor fills with the wing's mobs. Re-arms after 10 minutes. */
public class AmbushTriggerBlock extends BaseEntityBlock {
    public static final MapCodec<AmbushTriggerBlock> CODEC = simpleCodec(AmbushTriggerBlock::new);

    public AmbushTriggerBlock(Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AmbushTriggerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.AMBUSH_TRIGGER, AmbushTriggerBlockEntity::serverTick);
    }
}
