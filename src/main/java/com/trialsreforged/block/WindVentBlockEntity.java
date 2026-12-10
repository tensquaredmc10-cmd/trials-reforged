package com.trialsreforged.block;

import com.trialsreforged.registry.ModBlockEntities;
import com.trialsreforged.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Runs on both sides: the client pushes its own player (player movement is client-side), the server pushes everything else.
 * The stream stops at the first solid block, so walls and closed gates block it.
 */
public class WindVentBlockEntity extends BlockEntity {
    private int range = 7;
    private double power = 1.0;
    /** Ticks on / off. 0 off-ticks = always on. Pulsing vents make timing-based parkour. */
    private int onTicks = 60, offTicks = 0;

    public WindVentBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIND_VENT, pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, WindVentBlockEntity be) {
        long t = level.getGameTime() + (pos.asLong() & 63);
        if (be.offTicks > 0 && (t % (be.onTicks + be.offTicks)) >= be.onTicks) return;

        Direction dir = state.getValue(WindVentBlock.FACING);
        int reach = 0;
        for (int i = 1; i <= be.range; i++) {
            BlockPos p = pos.relative(dir, i);
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) break;
            reach = i;
        }
        if (reach == 0) return;

        Vec3 start = Vec3.atCenterOf(pos.relative(dir));
        Vec3 end = Vec3.atCenterOf(pos.relative(dir, reach));
        AABB area = new AABB(start, end).inflate(0.6);
        Vec3 push = new Vec3(dir.getStepX(), dir.getStepY(), dir.getStepZ()).scale(0.11 * be.power);

        if (level.isClientSide()) {
            if (level.random.nextInt(3) == 0) {
                double f = level.random.nextDouble();
                Vec3 p = start.add(end.subtract(start).scale(f));
                level.addParticle(ParticleTypes.SMALL_GUST, p.x + level.random.nextGaussian() * 0.3, p.y, p.z + level.random.nextGaussian() * 0.3,
                        push.x * 3, push.y * 3, push.z * 3);
            }
            for (Player p : level.getEntitiesOfClass(Player.class, area, pl -> pl.isLocalPlayer() && !pl.isSpectator() && !pl.getAbilities().flying))
                applyPush(p, dir, push);
        } else {
            for (Entity e : level.getEntitiesOfClass(Entity.class, area, en -> !(en instanceof Player) && (en.isPushable() || en instanceof net.minecraft.world.entity.item.ItemEntity)))
                applyPush(e, dir, push);
            if (level.getGameTime() % 80 == (pos.asLong() & 63) % 80)
                level.playSound(null, pos, ModSounds.WIND_VENT, SoundSource.BLOCKS, 0.4f, 0.9f + level.random.nextFloat() * 0.2f);
        }
    }

    private static void applyPush(Entity e, Direction dir, Vec3 push) {
        Vec3 v = e.getDeltaMovement().add(push);
        if (dir == Direction.UP) {
            v = new Vec3(v.x, Math.min(v.y + 0.04, 0.55), v.z); // beats gravity, but caps the lift speed
            e.resetFallDistance();
        } else {
            double max = 0.7;
            v = new Vec3(Math.max(-max, Math.min(max, v.x)), v.y, Math.max(-max, Math.min(max, v.z)));
        }
        e.setDeltaMovement(v);
        e.hurtMarked = true;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("Range", range);
        out.putDouble("Power", power);
        out.putInt("OnTicks", onTicks);
        out.putInt("OffTicks", offTicks);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        range = Math.max(1, Math.min(16, in.getIntOr("Range", 7)));
        power = in.getDoubleOr("Power", 1.0);
        onTicks = Math.max(1, in.getIntOr("OnTicks", 60));
        offTicks = Math.max(0, in.getIntOr("OffTicks", 0));
    }
}
