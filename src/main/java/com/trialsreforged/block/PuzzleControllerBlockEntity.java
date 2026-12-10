package com.trialsreforged.block;

import com.trialsreforged.TRConfig;
import com.trialsreforged.registry.ModBlockEntities;
import com.trialsreforged.registry.ModSounds;
import com.trialsreforged.rules.ChamberRules;
import com.trialsreforged.util.TRUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TargetBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One controller per puzzle. It scans a cube (Radius) around itself once, then runs one of:
 * <ul>
 *   <li>LIGHTS_OUT - right-click a copper bulb to flip it and its neighbours; light them all.</li>
 *   <li>BULB_CODE - make each plain bulb match the waxed "display" bulb two blocks above it.</li>
 *   <li>LEVER_ORDER - pull the levers in rust order: the copper under each lever, freshest to fully oxidized. A wrong pull resets them.</li>
 *   <li>TARGETS - hit every target block (wind charge, arrow, anything) within five seconds.</li>
 *   <li>PISTON_MAZE - not a puzzle: cycles the room's pistons and copper doors so the walls move.</li>
 *   <li>RUST_FLOOR - timer trap: step on the copper and it rusts through, then crumbles for a few seconds.</li>
 *   <li>SECRET_TARGET / SECRET_LEVER / SECRET_ROOM - secret-room switches (and the cracked-wall reward room).</li>
 * </ul>
 * Solving opens every LOCK gate in range.
 */
public class PuzzleControllerBlockEntity extends BlockEntity {
    public enum Type { LIGHTS_OUT, BULB_CODE, LEVER_ORDER, TARGETS, PISTON_MAZE, RUST_FLOOR, SECRET_TARGET, SECRET_LEVER, SECRET_ROOM }

    /** Loaded controllers, so a bulb click can find its puzzle quickly. */
    private static final Set<PuzzleControllerBlockEntity> LOADED = ConcurrentHashMap.newKeySet();

    private Type type = Type.LIGHTS_OUT;
    private int radius = 9;
    private boolean solved = false;
    private boolean initialized = false;
    /** Marks a BULB_CODE puzzle that hides a secret room rather than a vault. */
    private boolean secretCode = false;

    // runtime caches
    private boolean scanned = false;
    private final List<BlockPos> bulbs = new ArrayList<>();
    private final List<BlockPos> levers = new ArrayList<>();
    private final List<BlockPos> targets = new ArrayList<>();
    private final List<BlockPos> pistons = new ArrayList<>();
    private final List<BlockPos> doors = new ArrayList<>();
    private final List<BlockPos> rustTiles = new ArrayList<>();
    private final Map<BlockPos, Boolean> leverWasOn = new HashMap<>();
    private final Map<BlockPos, Long> targetHit = new HashMap<>();
    private List<BlockPos> leverOrder = List.of();
    private int leverNext = 0;
    private int pistonPhase = 0;
    private int rustStage = -1;
    private int rustTimer = 0;

    public PuzzleControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PUZZLE_CONTROLLER, pos, state);
    }

    private boolean isSecret() {
        return type == Type.SECRET_TARGET || type == Type.SECRET_LEVER || type == Type.SECRET_ROOM;
    }

    // ------------------------------------------------------------------ ticking

    public static void serverTick(Level level, BlockPos pos, BlockState state, PuzzleControllerBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        LOADED.add(be);
        if (!be.scanned) be.scan(sl);
        if (!be.initialized) be.init(sl);
        switch (be.type) {
            case PISTON_MAZE -> be.tickPistons(sl);
            case RUST_FLOOR -> be.tickRust(sl);
            case SECRET_ROOM -> be.tickSecretRoom(sl);
            default -> {
                if (!be.solved) be.tickPuzzle(sl);
            }
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        LOADED.remove(this);
    }

    private void scan(ServerLevel level) {
        scanned = true;
        bulbs.clear(); levers.clear(); targets.clear(); pistons.clear(); doors.clear(); rustTiles.clear();
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-radius, -radius, -radius), worldPosition.offset(radius, radius, radius))) {
            BlockState s = level.getBlockState(p);
            Block b = s.getBlock();
            int dy = p.getY() - worldPosition.getY();
            if (b instanceof CopperBulbBlock) { if (dy >= 0 && dy <= 7) bulbs.add(p.immutable()); } // ceiling lights are not part of the puzzle
            else if (b instanceof LeverBlock) levers.add(p.immutable());
            else if (b instanceof TargetBlock) targets.add(p.immutable());
            else if (b instanceof PistonBaseBlock) pistons.add(p.immutable());
            else if (b instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && path(b).contains("copper")) doors.add(p.immutable());
            else if (b == Blocks.CUT_COPPER || b == Blocks.EXPOSED_CUT_COPPER || b == Blocks.WEATHERED_CUT_COPPER || b == Blocks.OXIDIZED_CUT_COPPER) rustTiles.add(p.immutable());
        }
        for (BlockPos l : levers) leverWasOn.put(l, level.getBlockState(l).getValue(LeverBlock.POWERED));
        // Lever order = rust order of the (waxed) copper each lever hangs on.
        List<BlockPos> sorted = new ArrayList<>(levers);
        sorted.sort(Comparator.comparingInt(l -> rustAge(level, support(level, l))));
        leverOrder = sorted;
    }

    private void init(ServerLevel level) {
        initialized = true;
        setChanged();
        if (!isSecret() && !secretCode && type != Type.PISTON_MAZE && type != Type.RUST_FLOOR && !TRConfig.get().rules.vaultsBehindPuzzles) {
            solve(level, false);
            return;
        }
        if (type == Type.LIGHTS_OUT && !bulbs.isEmpty()) {
            for (BlockPos b : bulbs) setLit(level, b, true);
            int presses = 0;
            for (int i = 0; i < 40 && presses < Math.max(5, bulbs.size() / 2); i++) {
                BlockPos b = bulbs.get(level.random.nextInt(bulbs.size()));
                lightsOutPress(level, b);
                presses++;
            }
            if (allLit(level)) lightsOutPress(level, bulbs.get(0));
        } else if (type == Type.BULB_CODE) {
            List<BlockPos> inputs = codeInputs(level);
            boolean anyLit = false;
            for (BlockPos in : inputs) {
                boolean lit = level.random.nextBoolean();
                anyLit |= lit;
                setLit(level, in.above(2), lit);
                setLit(level, in, false);
            }
            if (!anyLit && !inputs.isEmpty()) setLit(level, inputs.get(0).above(2), true);
        }
    }

    private void tickPuzzle(ServerLevel level) {
        switch (type) {
            case LIGHTS_OUT -> {
                if (!bulbs.isEmpty() && allLit(level)) solve(level, true);
            }
            case BULB_CODE -> {
                List<BlockPos> inputs = codeInputs(level);
                if (inputs.isEmpty()) return;
                for (BlockPos in : inputs) if (isLit(level, in) != isLit(level, in.above(2))) return;
                solve(level, true);
            }
            case LEVER_ORDER -> tickLevers(level);
            case TARGETS, SECRET_TARGET -> {
                long now = level.getGameTime();
                for (BlockPos t : targets) {
                    BlockState s = level.getBlockState(t);
                    if (s.getBlock() instanceof TargetBlock && s.getValue(BlockStateProperties.POWER) > 0) {
                        Long last = targetHit.put(t, now);
                        if (last == null || now - last > 10) {
                            level.playSound(null, t, ModSounds.PUZZLE_CLICK, SoundSource.BLOCKS, 1f, 1.4f);
                            long hit = targets.stream().filter(x -> targetHit.getOrDefault(x, -999L) > now - 100).count();
                            if (type == Type.TARGETS)
                                TRUtil.tell(level, Vec3.atCenterOf(worldPosition), radius + 6, Component.literal("Targets: " + hit + "/" + targets.size()).withStyle(ChatFormatting.AQUA), true);
                        }
                    }
                }
                if (!targets.isEmpty() && targets.stream().allMatch(t -> targetHit.getOrDefault(t, -999L) > now - 100)) solve(level, true);
            }
            case SECRET_LEVER -> {
                for (BlockPos l : levers) {
                    BlockState s = level.getBlockState(l);
                    if (s.getBlock() instanceof LeverBlock && s.getValue(LeverBlock.POWERED)) {
                        solve(level, true);
                        return;
                    }
                }
            }
            default -> {}
        }
    }

    private void tickLevers(ServerLevel level) {
        for (BlockPos l : levers) {
            BlockState s = level.getBlockState(l);
            if (!(s.getBlock() instanceof LeverBlock)) continue;
            boolean on = s.getValue(LeverBlock.POWERED);
            boolean was = leverWasOn.getOrDefault(l, false);
            leverWasOn.put(l, on);
            if (on && !was) {
                if (leverNext < leverOrder.size() && leverOrder.get(leverNext).equals(l)) {
                    leverNext++;
                    level.playSound(null, l, ModSounds.PUZZLE_CLICK, SoundSource.BLOCKS, 1f, 0.8f + leverNext * 0.15f);
                    if (leverNext >= leverOrder.size()) {
                        solve(level, true);
                        return;
                    }
                } else {
                    // wrong lever: everything snaps back
                    leverNext = 0;
                    for (BlockPos r : levers) {
                        BlockState rs = level.getBlockState(r);
                        if (rs.getBlock() instanceof LeverBlock && rs.getValue(LeverBlock.POWERED)) {
                            level.setBlock(r, rs.setValue(LeverBlock.POWERED, false), Block.UPDATE_ALL);
                            leverWasOn.put(r, false);
                        }
                    }
                    level.playSound(null, worldPosition, ModSounds.PUZZLE_WRONG, SoundSource.BLOCKS, 1.2f, 1f);
                    TRUtil.tell(level, Vec3.atCenterOf(worldPosition), radius + 6,
                            Component.literal("The mechanism grinds and resets. Mind the rust.").withStyle(ChatFormatting.RED), true);
                    return;
                }
            } else if (!on && was && leverNext > 0) {
                // turning a correct lever back off resets the sequence too
                leverNext = 0;
            }
        }
    }

    private void tickPistons(ServerLevel level) {
        if (level.getGameTime() % 50 != 0) return;
        pistonPhase ^= 1;
        for (BlockPos p : pistons) {
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof PistonBaseBlock)) continue;
            Direction facing = s.getValue(BlockStateProperties.FACING);
            BlockPos driver = p.relative(facing.getOpposite());
            boolean power = ((p.getX() + p.getZ()) & 1) == pistonPhase;
            BlockState d = level.getBlockState(driver);
            if (power && d.isAir()) level.setBlock(driver, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            else if (!power && d.is(Blocks.REDSTONE_BLOCK)) level.setBlock(driver, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        for (BlockPos dp : doors) {
            BlockState s = level.getBlockState(dp);
            if (s.getBlock() instanceof DoorBlock door) door.setOpen(null, level, s, dp, pistonPhase == 0);
        }
    }

    private void tickRust(ServerLevel level) {
        if (rustTiles.isEmpty()) return;
        if (rustStage < 0) {
            if (level.getGameTime() % 5 != 0) return;
            for (ServerPlayer p : TRUtil.playersNear(level, Vec3.atCenterOf(worldPosition), radius + 2)) {
                if (!p.isCreative() && rustTiles.contains(p.getOnPos())) {
                    rustStage = 0;
                    rustTimer = 0;
                    level.playSound(null, worldPosition, ModSounds.RUST_TICK, SoundSource.BLOCKS, 1.4f, 0.7f);
                    TRUtil.tell(level, Vec3.atCenterOf(worldPosition), radius + 6, Component.literal("The copper floor begins to rust through...").withStyle(ChatFormatting.DARK_GREEN), true);
                    break;
                }
            }
            return;
        }
        rustTimer++;
        if (rustStage < 3 && rustTimer >= 28) {
            rustTimer = 0;
            rustStage++;
            Block next = switch (rustStage) {
                case 1 -> Blocks.EXPOSED_CUT_COPPER;
                case 2 -> Blocks.WEATHERED_CUT_COPPER;
                default -> Blocks.OXIDIZED_CUT_COPPER;
            };
            for (BlockPos t : rustTiles) level.setBlock(t, next.defaultBlockState(), Block.UPDATE_ALL);
            level.playSound(null, worldPosition, ModSounds.RUST_TICK, SoundSource.BLOCKS, 1.4f, 0.8f + rustStage * 0.2f);
        } else if (rustStage == 3 && rustTimer >= 28) {
            rustTimer = 0;
            rustStage = 4;
            for (ServerPlayer p : TRUtil.playersNear(level, Vec3.atCenterOf(worldPosition), radius + 2))
                if (rustTiles.contains(p.getOnPos())) ChamberRules.markTrapFall(p);
            for (BlockPos t : rustTiles) {
                level.setBlock(t, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                if (level.random.nextInt(4) == 0)
                    level.sendParticles(ParticleTypes.WAX_OFF, t.getX() + 0.5, t.getY() + 0.5, t.getZ() + 0.5, 2, 0.3, 0.1, 0.3, 0.01);
            }
            level.playSound(null, worldPosition, ModSounds.CRUMBLE, SoundSource.BLOCKS, 2f, 0.6f);
        } else if (rustStage == 4 && rustTimer >= 140) {
            for (BlockPos t : rustTiles) if (level.getBlockState(t).isAir()) level.setBlock(t, Blocks.CUT_COPPER.defaultBlockState(), Block.UPDATE_ALL);
            rustStage = -1;
            rustTimer = 0;
        }
    }

    private void tickSecretRoom(ServerLevel level) {
        if (level.getGameTime() % 10 != 0) return;
        List<ServerPlayer> inside = TRUtil.playersNear(level, Vec3.atCenterOf(worldPosition.above()), 3.5);
        for (ServerPlayer p : inside) {
            TRUtil.grant(p, "secret_found", "found");
            TRUtil.grant(p, "secrets_all", "cracked");
        }
        if (!solved && !inside.isEmpty()) {
            solved = true;
            setChanged();
            level.playSound(null, worldPosition, ModSounds.SECRET_FOUND, SoundSource.BLOCKS, 1.2f, 1f);
        }
    }

    private void solve(ServerLevel level, boolean announce) {
        solved = true;
        setChanged();
        TrialGateBlock.setGates(level, worldPosition, radius, TrialGateBlock.Kind.LOCK, true);
        Vec3 c = Vec3.atCenterOf(worldPosition).add(0, 1, 0);
        if (!announce) return;
        level.playSound(null, worldPosition, isSecret() ? ModSounds.SECRET_FOUND : ModSounds.PUZZLE_SOLVED, SoundSource.BLOCKS, 1.6f, 1f);
        level.sendParticles(ParticleTypes.WAX_ON, c.x, c.y, c.z, 40, radius / 3.0, 1.5, radius / 3.0, 0.1);
        if (isSecret() || (type == Type.BULB_CODE && secretCode)) {
            String kind = switch (type) {
                case SECRET_TARGET -> "wind";
                case SECRET_LEVER -> "lever";
                default -> "bulb";
            };
            TRUtil.grantNearby(level, c, radius + 6, "secret_found", "found");
            TRUtil.grantNearby(level, c, radius + 6, "secrets_all", kind);
            TRUtil.tell(level, c, radius + 6, Component.literal("Something shifts in the wall...").withStyle(ChatFormatting.LIGHT_PURPLE), true);
        } else {
            TRUtil.tell(level, c, radius + 6, Component.literal("Puzzle solved! The vault gate lifts.").withStyle(ChatFormatting.GREEN), true);
            TRUtil.grantNearby(level, c, radius + 6, "puzzle_solved", "solved");
        }
    }

    // ------------------------------------------------------------------ bulbs (clicked through ChamberRules)

    /** Called when a player right-clicks a copper bulb. Returns true if a puzzle handled it. */
    public static boolean onBulbClicked(ServerLevel level, BlockPos bulb, ServerPlayer player) {
        for (PuzzleControllerBlockEntity be : LOADED) {
            if (be.isRemoved() || be.level != level || be.solved) continue;
            if (be.type != Type.LIGHTS_OUT && be.type != Type.BULB_CODE) continue;
            if (!be.bulbs.contains(bulb)) continue;
            if (be.type == Type.LIGHTS_OUT) {
                be.lightsOutPress(level, bulb);
            } else {
                if (be.isWaxed(level, bulb)) return true; // the display can't be changed
                be.setLit(level, bulb, !be.isLit(level, bulb));
            }
            level.playSound(null, bulb, ModSounds.PUZZLE_CLICK, SoundSource.BLOCKS, 0.8f, 1.2f);
            return true;
        }
        return false;
    }

    private void lightsOutPress(ServerLevel level, BlockPos b) {
        setLit(level, b, !isLit(level, b));
        for (Direction d : Direction.values()) {
            BlockPos n = b.relative(d);
            if (bulbs.contains(n)) setLit(level, n, !isLit(level, n));
        }
    }

    private boolean allLit(ServerLevel level) {
        for (BlockPos b : bulbs) if (!isLit(level, b)) return false;
        return true;
    }

    private List<BlockPos> codeInputs(ServerLevel level) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos b : bulbs) if (!isWaxed(level, b) && bulbs.contains(b.above(2))) out.add(b);
        Collections.sort(out);
        return out;
    }

    private boolean isLit(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT);
    }

    private void setLit(ServerLevel level, BlockPos p, boolean lit) {
        BlockState s = level.getBlockState(p);
        if (s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT) != lit)
            level.setBlock(p, s.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_CLIENTS);
    }

    private boolean isWaxed(ServerLevel level, BlockPos p) {
        return path(level.getBlockState(p).getBlock()).startsWith("waxed_");
    }

    private static String path(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).getPath();
    }

    private static BlockPos support(ServerLevel level, BlockPos lever) {
        BlockState s = level.getBlockState(lever);
        if (!(s.getBlock() instanceof FaceAttachedHorizontalDirectionalBlock)) return lever.below();
        return switch (s.getValue(BlockStateProperties.ATTACH_FACE)) {
            case FLOOR -> lever.below();
            case CEILING -> lever.above();
            default -> lever.relative(s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
        };
    }

    /** 0 = fresh copper ... 3 = fully oxidized; anything else sorts last. */
    private static int rustAge(ServerLevel level, BlockPos p) {
        String path = path(level.getBlockState(p).getBlock()).replace("waxed_", "");
        if (path.startsWith("exposed")) return 1;
        if (path.startsWith("weathered")) return 2;
        if (path.startsWith("oxidized")) return 3;
        if (path.contains("copper")) return 0;
        return 9;
    }

    // ------------------------------------------------------------------ save

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putString("Puzzle", type.name());
        out.putInt("Radius", radius);
        out.putBoolean("Solved", solved);
        out.putBoolean("Initialized", initialized);
        out.putBoolean("Secret", secretCode);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        try {
            type = Type.valueOf(in.getStringOr("Puzzle", "LIGHTS_OUT"));
        } catch (IllegalArgumentException e) {
            type = Type.LIGHTS_OUT;
        }
        radius = Math.max(1, Math.min(16, in.getIntOr("Radius", 9)));
        solved = in.getBooleanOr("Solved", false);
        initialized = in.getBooleanOr("Initialized", false);
        secretCode = in.getBooleanOr("Secret", false);
        scanned = false;
    }
}
