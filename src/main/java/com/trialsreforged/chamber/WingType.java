package com.trialsreforged.chamber;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityType;

import java.util.List;

/** The four wings of a Reforged Trial Chamber. Vanilla mobs only. */
public enum WingType implements StringRepresentable {
    WIND("wind", "Wind Wing", 0, List.<EntityType<?>>of(EntityType.BREEZE, EntityType.STRAY, EntityType.SKELETON, EntityType.BREEZE)),
    FORGE("forge", "Copper Forge Wing", 1, List.<EntityType<?>>of(EntityType.HUSK, EntityType.ZOMBIE, EntityType.CAVE_SPIDER, EntityType.HUSK)),
    FLOODED("flooded", "Flooded Vault Wing", 2, List.<EntityType<?>>of(EntityType.DROWNED, EntityType.BOGGED, EntityType.SLIME, EntityType.DROWNED)),
    MAZE("maze", "Collapsed Maze Wing", 3, List.<EntityType<?>>of(EntityType.SPIDER, EntityType.CAVE_SPIDER, EntityType.ZOMBIE, EntityType.SILVERFISH)),
    /** Atrium, corridors and the arena: a mix of everything. */
    NONE("none", "Trial Chamber", -1, List.<EntityType<?>>of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.HUSK));

    private final String name;
    public final String displayName;
    public final int bit;
    public final List<EntityType<?>> mobs;

    WingType(String name, String displayName, int bit, List<EntityType<?>> mobs) {
        this.name = name;
        this.displayName = displayName;
        this.bit = bit;
        this.mobs = mobs;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public static WingType byName(String s) {
        for (WingType w : values()) if (w.name.equals(s)) return w;
        return NONE;
    }

    public static final int ALL_WINGS = 0b1111;
}
