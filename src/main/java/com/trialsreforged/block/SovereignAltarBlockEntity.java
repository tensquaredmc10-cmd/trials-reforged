package com.trialsreforged.block;

import com.trialsreforged.TRConfig;
import com.trialsreforged.chamber.ChamberData;
import com.trialsreforged.chamber.Chambers;
import com.trialsreforged.entity.TrialSovereign;
import com.trialsreforged.registry.ModBlockEntities;
import com.trialsreforged.registry.ModBlocks;
import com.trialsreforged.registry.ModEntities;
import com.trialsreforged.registry.ModSounds;
import com.trialsreforged.util.TRUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

public class SovereignAltarBlockEntity extends BlockEntity {
    private static final int SEAL_RADIUS = 28;
    private boolean sealOpened = false;
    private List<BlockPos> sealCache = null;

    public SovereignAltarBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SOVEREIGN_ALTAR, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SovereignAltarBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || level.getGameTime() % 40 != (pos.asLong() & 31)) return;
        OptionalLong id = Chambers.at(sl, pos);
        ChamberData.Chamber c = null;
        if (id.isPresent()) {
            ChamberData data = ChamberData.get(sl);
            data.setAltar(id.getAsLong(), pos);
            c = data.chamber(id.getAsLong());
        }
        boolean open = !TRConfig.get().rules.arenaSealedUntilWingsCleared || c == null || c.allWingsCleared() || c.bossDefeated;
        if (open && !be.sealOpened) be.openSeal(sl);

        Vec3 top = Vec3.atCenterOf(pos).add(0, 0.8, 0);
        if (c != null && c.bossDefeated)
            sl.sendParticles(ParticleTypes.TRIAL_SPAWNER_DETECTED_PLAYER_OMINOUS, top.x, top.y, top.z, 2, 0.3, 0.3, 0.3, 0.01);
        else
            sl.sendParticles(ParticleTypes.SMALL_GUST, top.x, top.y, top.z, 1, 0.2, 0.2, 0.2, 0.01);
    }

    private void openSeal(ServerLevel level) {
        if (sealCache == null) {
            sealCache = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-SEAL_RADIUS, -4, -SEAL_RADIUS), worldPosition.offset(SEAL_RADIUS, SEAL_RADIUS, SEAL_RADIUS)))
                if (level.getBlockState(p).is(ModBlocks.SOVEREIGN_SEAL)) sealCache.add(p.immutable());
        }
        for (BlockPos p : sealCache) {
            if (level.getBlockState(p).is(ModBlocks.SOVEREIGN_SEAL)) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                level.sendParticles(ParticleTypes.WAX_OFF, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.02);
            }
        }
        if (!sealCache.isEmpty()) level.playSound(null, sealCache.get(0), ModSounds.GATE_MOVE, SoundSource.BLOCKS, 2f, 0.6f);
        sealOpened = true;
    }

    void tryAwaken(ServerLevel level, ServerPlayer player) {
        OptionalLong id = Chambers.at(level, worldPosition);
        if (id.isPresent() && ChamberData.get(level).chamber(id.getAsLong()).bossDefeated) {
            player.displayClientMessage(Component.literal("The Sovereign has fallen here. Its throne stays empty.").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!level.getEntitiesOfClass(TrialSovereign.class, new AABB(worldPosition).inflate(48)).isEmpty()) {
            player.displayClientMessage(Component.literal("The Sovereign is already awake.").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (player.isCreative() && !player.isShiftKeyDown()) {
            player.displayClientMessage(Component.literal("Sneak-use the altar to wake the Sovereign in creative mode.").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        TrialSovereign boss = ModEntities.TRIAL_SOVEREIGN.create(level, EntitySpawnReason.TRIGGERED);
        if (boss == null) return;
        BlockPos home = worldPosition.above(); // the altar is set into the arena floor
        boss.snapTo(home.getX() + 0.5, home.getY() + 0.2, home.getZ() + 0.5, player.getYRot() + 180f, 0f);
        boss.setHome(home, id.isPresent() ? id.getAsLong() : Long.MIN_VALUE);
        level.addFreshEntity(boss);
        level.playSound(null, worldPosition, ModSounds.SOVEREIGN_AWAKEN, SoundSource.HOSTILE, 3f, 1f);
        TRUtil.tell(level, Vec3.atCenterOf(worldPosition), 48, Component.literal("The Trial Sovereign awakens.").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
    }
}
