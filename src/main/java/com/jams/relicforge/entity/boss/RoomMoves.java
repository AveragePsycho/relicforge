package com.jams.relicforge.entity.boss;

import com.jams.relicforge.entity.DepartmentHead;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/**
 * What a Department Head does with its level's room (rf282, Backrooms bosses): its room moves (each named in its
 * {@code BossSheet}: a tell, then the move landing), what its parts are made of when a stage pulls them off the room,
 * and anything the level does while it fights (the Pool Rooms' water rising). One per level, in {@link #of}.
 */
public interface RoomMoves {
    /** Ticks a move's tell runs before it lands. */
    default int tellTicks(String move) {
        return 20;
    }

    /** The tell starting (a sound, mostly). */
    void startTell(DepartmentHead h, ServerLevel sl, String move);

    /** The tell, every tick until it lands. */
    void tell(DepartmentHead h, ServerLevel sl, String move);

    void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target);

    /** Whether a block in the room is the stuff a part is made of (a stage pulls those off the room). */
    boolean madeOf(String part, BlockState s);

    /** As {@link #madeOf(String, BlockState)}, where the place matters too (rf282: a wall's tiles, not its floor's). */
    default boolean madeOf(String part, ServerLevel sl, BlockPos pos, BlockState s) {
        return madeOf(part, s);
    }

    /** What's left where a stage pulled a block off the room: air, or the level's bare underlay. */
    default BlockState stripped(ServerLevel sl, BlockPos pos, BlockState was) {
        return Blocks.AIR.defaultBlockState();
    }

    /** Every server tick, fighting or not (a level's running effects: a move that lasts, rising water). */
    default void tick(DepartmentHead h, ServerLevel sl) {
    }

    /** A stage's change is done (after the pull). */
    default void onStage(DepartmentHead h, ServerLevel sl, int stage) {
    }

    /** It's gone, dead or taken away (rf282): give back anything the room still has on loan for it (the Pool Rooms' water). */
    default void gone(DepartmentHead h, ServerLevel sl) {
    }

    /** rf466: blows it shrugs off entirely (the Foreman's own hall: its saws, presses, vats and vents). None by default. */
    default boolean immuneTo(DepartmentHead h, net.minecraft.world.damagesource.DamageSource source) {
        return false;
    }

    /** rf289: what it takes of a blow, after armour (the Floorwalker's puppets shield its knot); all of it by default. */
    default float hurt(DepartmentHead h, net.minecraft.world.damagesource.DamageSource source, float amount) {
        return amount;
    }

    /**
     * rf290: whether it walks on water as on a floor (the Lifeguard, Jams: it doesn't swim), now. The server asks;
     * {@link DepartmentHead} stands it on the surface, floats it up if it's under, and paths it over the water.
     */
    default boolean walksOnWater(DepartmentHead h) {
        return false;
    }

    /**
     * rf291: whether it can find this creature to fight it at all (the Archivist is nearly blind and hunts by sound); a
     * creature it can't is no target for it, and one it loses track of is let go. Always, by default.
     */
    default boolean senses(DepartmentHead h, LivingEntity e) {
        return true;
    }

    /** Whether a move can start now against this target (in reach, in the water, ...). */
    default boolean ready(DepartmentHead h, String move, LivingEntity target) {
        return h.distanceTo(target) <= 24;
    }

    Map<String, RoomMoves> BY_LEVEL = Map.of(
            "lobby", new LobbyRoom(),
            "pool_rooms", new PoolRoom(),
            "parkade", new ParkadeRoom(),
            "boiler_rooms", new BoilerRoom(),
            "hotel", new HotelRoom(),   // rf289
            "mall", new MallRoom(),   // rf289
            "library", new LibraryRoom(),   // rf291
            "school", new SchoolRoom(),   // rf291
            "research_floor", new ResearchRoom());   // plan 3: the Head of Security

    static RoomMoves of(String level) {
        return BY_LEVEL.getOrDefault(level, BY_LEVEL.get("lobby"));
    }
}
