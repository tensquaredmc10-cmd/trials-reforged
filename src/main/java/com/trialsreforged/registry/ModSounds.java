package com.trialsreforged.registry;

import com.trialsreforged.TrialsReforged;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** Every sound is an original .ogg made for this mod (tools/make_audio.py). */
public final class ModSounds {
    private ModSounds() {}

    // Trial Sovereign: one distinct tell per big attack
    public static final SoundEvent SOVEREIGN_AWAKEN = reg("entity.trial_sovereign.awaken");
    public static final SoundEvent SOVEREIGN_AMBIENT = reg("entity.trial_sovereign.ambient");
    public static final SoundEvent SOVEREIGN_HURT = reg("entity.trial_sovereign.hurt");
    public static final SoundEvent SOVEREIGN_CLANK = reg("entity.trial_sovereign.clank");
    public static final SoundEvent SOVEREIGN_DEATH = reg("entity.trial_sovereign.death");
    public static final SoundEvent SOVEREIGN_SLAM_TELL = reg("entity.trial_sovereign.slam_tell");
    public static final SoundEvent SOVEREIGN_SLAM = reg("entity.trial_sovereign.slam");
    public static final SoundEvent SOVEREIGN_VOLLEY_TELL = reg("entity.trial_sovereign.volley_tell");
    public static final SoundEvent SOVEREIGN_GUST = reg("entity.trial_sovereign.gust");
    public static final SoundEvent SOVEREIGN_SUMMON = reg("entity.trial_sovereign.summon");
    public static final SoundEvent SOVEREIGN_VORTEX_TELL = reg("entity.trial_sovereign.vortex_tell");
    public static final SoundEvent SOVEREIGN_VORTEX_BURST = reg("entity.trial_sovereign.vortex_burst");
    public static final SoundEvent SOVEREIGN_RODS_TELL = reg("entity.trial_sovereign.rods_tell");
    public static final SoundEvent SOVEREIGN_ZAP = reg("entity.trial_sovereign.zap");
    public static final SoundEvent SOVEREIGN_STUN = reg("entity.trial_sovereign.stun");
    public static final SoundEvent SOVEREIGN_PHASE = reg("entity.trial_sovereign.phase");
    public static final SoundEvent SOVEREIGN_ENRAGE = reg("entity.trial_sovereign.enrage");
    public static final SoundEvent SOVEREIGN_SMASH_TELL = reg("entity.trial_sovereign.smash_tell");
    public static final SoundEvent SOVEREIGN_SMASH = reg("entity.trial_sovereign.smash");
    public static final SoundEvent SOVEREIGN_STEAM = reg("entity.trial_sovereign.steam");
    public static final SoundEvent SOVEREIGN_COLLAPSE = reg("entity.trial_sovereign.collapse");
    public static final SoundEvent SOVEREIGN_STEP = reg("entity.trial_sovereign.step");
    public static final SoundEvent SOVEREIGN_ROAR = reg("entity.trial_sovereign.roar");
    public static final SoundEvent SOVEREIGN_VENT = reg("entity.trial_sovereign.vent");
    public static final SoundEvent SOVEREIGN_RUSH_TELL = reg("entity.trial_sovereign.rush_tell");
    public static final SoundEvent SOVEREIGN_RUSH = reg("entity.trial_sovereign.rush");
    public static final SoundEvent MUSIC_SOVEREIGN = reg("music.trial_sovereign");

    // Clockwork Drone
    public static final SoundEvent DRONE_BUZZ = reg("entity.clockwork_drone.buzz");
    public static final SoundEvent DRONE_CHARGE = reg("entity.clockwork_drone.charge");
    public static final SoundEvent DRONE_DEATH = reg("entity.clockwork_drone.death");

    // Finding chambers
    public static final SoundEvent STEAM_VENT_HISS = reg("block.steam_vent.hiss");
    public static final SoundEvent COMPASS_TICK = reg("item.resonance_compass.tick");

    // Chamber
    public static final SoundEvent CHAMBER_AMBIENT = reg("block.chamber.ambient");
    public static final SoundEvent WAVE_START = reg("block.wing_core.wave_start");
    public static final SoundEvent WAVE_CLEAR = reg("block.wing_core.wave_clear");
    public static final SoundEvent WING_CLEAR = reg("block.wing_core.wing_clear");
    public static final SoundEvent PUZZLE_SOLVED = reg("block.puzzle.solved");
    public static final SoundEvent PUZZLE_WRONG = reg("block.puzzle.wrong");
    public static final SoundEvent PUZZLE_CLICK = reg("block.puzzle.click");
    public static final SoundEvent GATE_MOVE = reg("block.trial_gate.move");
    public static final SoundEvent CRUMBLE = reg("block.brittle_tuff.crumble");
    public static final SoundEvent RUST_TICK = reg("block.rust.tick");
    public static final SoundEvent WIND_VENT = reg("block.wind_vent.blow");
    public static final SoundEvent AMBUSH = reg("block.ambush.trigger");
    public static final SoundEvent SECRET_FOUND = reg("block.secret.found");

    private static SoundEvent reg(String path) {
        Identifier id = TrialsReforged.id(path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void init() {}
}
