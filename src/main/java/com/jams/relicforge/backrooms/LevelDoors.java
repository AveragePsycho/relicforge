package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

/**
 * Polish P6: each Backrooms level's doors sound like that level's doors ({@code door.<level>.open/close}, from
 * tools/gen_level_doors.py): a hollow office door in the Lobby, a push-bar fire door in the Parkade, a wheel-locked
 * bulkhead in the Boiler Rooms. Anywhere else (or a level without its own) falls back to vanilla's iron door.
 */
public final class LevelDoors {
    private LevelDoors() {}

    /** The levels with their own door sounds. */
    public static final java.util.List<String> LEVELS = com.jams.relicforge.core.backrooms.LevelMusic.DOOR_LEVELS;

    public static SoundEvent sound(Level level, boolean open) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        if (d == null || !LEVELS.contains(d.id())) return open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE;
        return SoundEvent.createVariableRangeEvent(RelicForge.id("door." + d.id() + (open ? ".open" : ".close")));
    }

    /** Plays the level's door opening (or closing) at {@code pos}, at its natural pitch. */
    public static void play(Level level, BlockPos pos, boolean open, SoundSource source, float volume) {
        level.playSound(null, pos, sound(level, open), source, volume, BackroomsLevels.is(level) ? 1.0f : 0.7f);
    }
}
