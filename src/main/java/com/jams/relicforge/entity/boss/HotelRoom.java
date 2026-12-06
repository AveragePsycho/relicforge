package com.jams.relicforge.entity.boss;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.FluorescentPanelBlock;
import com.jams.relicforge.backrooms.GuestDoorBlock;
import com.jams.relicforge.backrooms.HotelFixtureBlock;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.BossSheet.HotelMoves;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The Night Manager's room moves in the Hotel's atrium (rf289, design 3.6): Room Service (its signature: out by one of
 * the numbered doors round the lobby, in by another), Do Not Disturb, Check-out, Wake-up Call and Lights Down. Its
 * stages take the doors off their frames, the chandeliers, then the reception desk.
 *
 * <p>The doors are the lair's ring of shut guest doors round the lobby (core.backrooms.HotelLevel#lairDoors), found
 * once per boss from the level's plan (so a door a stage pulled off still counts: its doorway stays). Called up
 * anywhere else, it makes do with four spots round its room's edge. Nothing here needs saving: what it lends the room
 * goes back by itself, and a fresh state finds its doors again.
 */
public final class HotelRoom implements RoomMoves {
    /** Its tells' colours (polish 11): lamplight, the card's white, brass gone amber for a warning. */
    private static final int LAMP = 0xFFCC73, PAPER = 0xF2EDE0, AMBER = 0xF2BF33;

    /** Room Service: the tell (the bell rings at the door it's coming out of three times); the hit where it arrives. */
    static final int SERVICE_TELL = 40;
    static final double SERVICE_RADIUS = 2.5, SERVICE_SCALE = 1.0;
    /** Do Not Disturb: Silenced this long (design: 3 s) on everyone this near it that it can see. */
    static final int SILENCE_TICKS = 60;
    static final double DND_RANGE = 8;
    /** Check-out: it takes what's this near (and its own width) and shows it out by another door, with a blow. */
    static final double CHECKOUT_REACH = 3.5, CHECKOUT_SCALE = 0.7;
    /** Wake-up Call: guests at most up at once (one more from the second stage); how long the door stands open. */
    static final int GUEST_CAP = 2, DOOR_OPEN = 80;
    /** Lights Down: the dark, the chandelier's drop (radius, blow) and how long its place stays empty. */
    static final int DARK_TICKS = 120, DROP_TELL = 32, DROP_GONE = 600;
    static final double DROP_RADIUS = 2.5, DROP_SCALE = 1.2;

    /** One of the doors round the room: the lobby floor's column in front of it (feet height), and the way in. */
    record Door(int x, int y, int z, int dx, int dz) {
        BlockPos doorPos() {
            return new BlockPos(x - dx, y, z - dz);
        }
    }

    /** What each Night Manager has going: its doors, the door a move uses, the chandelier it's dropping, the lamps. */
    private static final class State {
        int tell;
        List<Door> doors;
        Door door;
        BlockPos chandelier;
        Vec3 drop;
        List<BlockPos> lamps;
    }

    private final Map<DepartmentHead, State> states = new WeakHashMap<>();

    private State state(DepartmentHead h) {
        return states.computeIfAbsent(h, k -> new State());
    }

    // --- the room ---------------------------------------------------------------------------------

    @Override
    public boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        return switch (BossSheet.id(part)) {
            case "guest_doors", "door_chest" -> b instanceof GuestDoorBlock || b == ModBlocks.HOTEL_DOOR.get();
            case "brass_sconces" -> b == ModBlocks.HUNG_CHANDELIER.get() || b == ModBlocks.CHANDELIER.get() || b == Blocks.CHAIN;
            // The reception desk: its counter and bell, the key pigeonholes, the rope stanchions (never the dumbwaiter, a
            // block of the wall).
            case "service_bell", "key_fobs" -> b instanceof HotelFixtureBlock && desk(HotelFixtureBlock.piece(s));
            default -> false;
        };
    }

    private static boolean desk(int piece) {
        return piece == Tile.LOBBY_DESK || piece == Tile.LOBBY_DESK_BELL || piece == Tile.LOBBY_KEYS || piece == Tile.LOBBY_STANCHION
                || piece == Tile.LOBBY_LUGGAGE;
    }

    @Override
    public void onStage(DepartmentHead h, ServerLevel sl, int stage) {
        State st = states.get(h);
        if (st == null) return;
        st.lamps = null;        // a stage may have taken the chandeliers
        st.chandelier = null;
    }

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        double d = h.distanceTo(target);
        if (!(h.level() instanceof ServerLevel sl)) return false;
        return switch (move) {
            case HotelMoves.ROOM_SERVICE -> d <= 32 && doors(h, sl).size() >= 2;
            case HotelMoves.DO_NOT_DISTURB -> d <= DND_RANGE;
            case HotelMoves.CHECK_OUT -> d <= CHECKOUT_REACH + h.getBbWidth() * 0.5 && doors(h, sl).size() >= 2;
            case HotelMoves.WAKE_UP_CALL -> d <= 32 && !doors(h, sl).isEmpty() && h.broodAlive(sl) < cap(h);
            case HotelMoves.LIGHTS_DOWN -> d <= 24;
            default -> d <= 24;
        };
    }

    @Override
    public int tellTicks(String move) {
        return switch (move) {
            case HotelMoves.ROOM_SERVICE -> SERVICE_TELL;
            case HotelMoves.LIGHTS_DOWN -> DROP_TELL;
            case HotelMoves.WAKE_UP_CALL -> 30;
            case HotelMoves.DO_NOT_DISTURB, HotelMoves.CHECK_OUT -> 22;
            default -> 20;
        };
    }

    // --- tells ------------------------------------------------------------------------------------

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        st.tell = 0;
        LivingEntity target = h.getTarget();
        switch (move) {
            case HotelMoves.ROOM_SERVICE -> {
                // The door it'll come out of: the one nearest its quarry, not the one it stands by.
                st.door = target == null ? null : nearest(doors(h, sl), target.position(), nearest(doors(h, sl), h.position(), null));
                // The door it's coming out of glows, and the floor in front of it is where the blow lands.
                Door d = st.door;
                if (d != null) {
                    Tells.door(h, Tells.MAIN, front(d), d.dx(), d.dz(), LAMP, SERVICE_TELL);
                    Tells.ring(h, Tells.SECOND, front(d), SERVICE_RADIUS + h.getBbWidth() * 0.5, AMBER, SERVICE_TELL);
                }
                Tells.cue(h, "hotel.room_service");
            }
            case HotelMoves.DO_NOT_DISTURB -> {
                // How far the hush carries, round it.
                Tells.ringOn(h, Tells.MAIN, h, Double.NaN, DND_RANGE, PAPER, tellTicks(move));
                Tells.cue(h, "hotel.do_not_disturb");
            }
            case HotelMoves.CHECK_OUT -> {
                // The door in its chest opening toward its quarry, turning to follow it.
                if (target != null) Tells.coneAt(h, Tells.MAIN, target, CHECKOUT_REACH + h.getBbWidth() * 0.5, 30, LAMP, tellTicks(move));
                Tells.cue(h, "hotel.check_out");
            }
            case HotelMoves.WAKE_UP_CALL -> {
                st.door = target == null ? null : nearest(doors(h, sl), target.position(), null);
                Door d = st.door;
                if (d != null) Tells.door(h, Tells.MAIN, front(d), d.dx(), d.dz(), LAMP, tellTicks(move));
            }
            case HotelMoves.LIGHTS_DOWN -> {
                pickChandelier(h, sl, st, target);
                // The chandelier it'll drop, and the floor it'll hit.
                if (st.chandelier != null && st.drop != null) {
                    Tells.drop(h, Tells.MAIN, Vec3.atCenterOf(st.chandelier), st.drop, DROP_RADIUS, AMBER, DROP_TELL);
                }
                Tells.cue(h, "hotel.lights_down");
            }
            default -> {}
        }
    }

    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        st.tell++;
        LivingEntity target = h.getTarget();
        if (target != null) h.getLookControl().setLookAt(target, 30, 30);
        switch (move) {
            case HotelMoves.ROOM_SERVICE -> {
                // The desk bell rings three times at the door it's coming out of (the glow is the client's); it fades where it stands.
                Door d = st.door;
                if (d != null && st.tell % 13 == 1) Tells.cue(sl, front(d), "hotel.service_bell");
                if (h.tickCount % 5 == 0) SceneFx.play(sl, SceneVerb.PUFF, SceneLook.VELVET, new Vec3(h.getX(), h.getY(0.5), h.getZ()), (float) Math.max(0.2, h.getBbWidth() * 0.4 * 1.5), 1); // was SMOKE
            }
            case HotelMoves.DO_NOT_DISTURB -> {
                // The card held up: white flecks over its head (the ring is the client's).
                if (h.tickCount % 5 == 0) SceneFx.tint(sl, 0xF2EEE0, SceneVerb.RISE, SceneLook.VELVET, new Vec3(h.getX(), h.getY() + h.getBbHeight() + 0.4, h.getZ()), 0.45f, 2); // was CARD
            }
            case HotelMoves.CHECK_OUT -> {
                // The door in its chest opening: lamplight spilling out toward its quarry.
                if (target != null && h.tickCount % 4 == 0) {
                    Vec3 dir = flat(target.position().subtract(h.position()));
                    Vec3 at = h.position().add(dir.scale(h.getBbWidth() * 0.6)).add(0, h.getBbHeight() * 0.55, 0);
                    SceneFx.tint(sl, 0xFFCC73, SceneVerb.RISE, SceneLook.VELVET, at, 0.375f, 1); // was LAMPLIGHT
                }
            }
            case HotelMoves.WAKE_UP_CALL -> {
                // A room's phone ringing behind the door (the door's glow is the client's).
                Door d = st.door;
                if (d != null && st.tell % 4 == 0 && (st.tell / 12) % 2 == 0) Tells.cue(sl, front(d).add(0, 1, 0), "hotel.phone");
            }
            case HotelMoves.LIGHTS_DOWN -> {
                // The lights flare and gutter; the chandelier it'll drop creaks on its chain (its fall is the client's).
                if (st.tell % 8 == 0) flicker(h, sl, st);
                if (st.chandelier != null && st.tell % 10 == 0) {
                    Tells.cue(sl, Vec3.atCenterOf(st.chandelier), "hotel.chain_creak");
                    SceneFx.play(sl, SceneVerb.DRIP, SceneLook.VELVET, new Vec3(st.chandelier.getX() + 0.5, st.chandelier.getY() + 0.2, st.chandelier.getZ() + 0.5), 0.45f, 2); // was ASH
                }
            }
            default -> {}
        }
    }

    // --- landing ----------------------------------------------------------------------------------

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        State st = state(h);
        switch (move) {
            case HotelMoves.ROOM_SERVICE -> roomService(h, sl, st);
            case HotelMoves.DO_NOT_DISTURB -> doNotDisturb(h, sl);
            case HotelMoves.CHECK_OUT -> checkOut(h, sl, st, target);
            case HotelMoves.WAKE_UP_CALL -> wakeUpCall(h, sl, st);
            case HotelMoves.LIGHTS_DOWN -> lightsDown(h, sl, st);
            default -> {}
        }
    }

    /** Out by the nearest door and in by the one the bell rang at; what stands where it comes in is knocked flying. */
    private void roomService(DepartmentHead h, ServerLevel sl, State st) {
        Door d = st.door;
        st.door = null;
        if (d == null) return;
        Vec3 at = spot(sl, d, h);
        if (at == null) return;
        Door out = nearest(doors(h, sl), h.position(), null);
        if (out != null) {
            open(sl, out, 30);
            doorway(sl, out, 12);
        }
        h.getNavigation().stop();
        h.teleportTo(at.x, at.y, at.z);
        open(sl, d, 40);
        doorway(sl, d, 16);
        double r = SERVICE_RADIUS + h.getBbWidth() * 0.5;
        Tells.impact(h, at, r, LAMP, 0.5);
        Tells.cue(sl, at, "hotel.room_service_land");
        float damage = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * SERVICE_SCALE);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, 3, r))) {
            if (h.spares(e) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (flat2(e.position().subtract(at)) > r) continue;
            if (e.hurt(sl.damageSources().mobAttack(h), damage)) {
                Vec3 push = flat(e.position().subtract(at));
                e.setDeltaMovement(push.x * 0.8, 0.35, push.z * 0.8);
                e.hurtMarked = true;
            }
        }
    }

    /** The card goes up: everyone near it that it can see is Silenced (no relic answers) for 3 s. */
    private static void doNotDisturb(DepartmentHead h, ServerLevel sl) {
        for (Player p : sl.getEntitiesOfClass(Player.class, h.getBoundingBox().inflate(DND_RANGE))) {
            if (p.isCreative() || p.isSpectator() || h.spares(p) || h.distanceTo(p) > DND_RANGE || !h.hasLineOfSight(p)) continue;
            p.addEffect(new MobEffectInstance(ModEffects.SILENCED.get(), SILENCE_TICKS, 0), h);
            Tells.mark(h, p, Tells.HUSH, PAPER, SILENCE_TICKS);
        }
        Tells.cue(h, "hotel.hush");
    }

    /**
     * It takes hold of what's in reach and shows it out by the door furthest from it, a blow on the way: always onto the
     * lobby floor in front of a door, where it fits (never into a wall, never out of the room). Nowhere fits: a shove.
     */
    private void checkOut(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        if (h.spares(target) || h.distanceTo(target) > CHECKOUT_REACH + h.getBbWidth() * 0.5 + 1) return;
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return;
        target.hurt(sl.damageSources().mobAttack(h), (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * CHECKOUT_SCALE));
        if (!target.isAlive()) return;
        List<Door> doors = new ArrayList<>(doors(h, sl));
        doors.sort((u, v) -> Double.compare(v.doorPos().distToCenterSqr(h.position()), u.doorPos().distToCenterSqr(h.position())));
        Vec3 from = target.position();
        for (Door d : doors) {
            Vec3 at = spot(sl, d, target);
            if (at == null) continue;
            open(sl, d, 30);
            doorway(sl, d, 12);
            target.stopRiding();
            target.teleportTo(at.x, at.y, at.z);
            target.setDeltaMovement(d.dx() * 0.4, 0.2, d.dz() * 0.4);
            target.hurtMarked = true;
            SceneFx.tint(sl, 0xFFCC73, SceneVerb.BURST, SceneLook.VELVET, new Vec3(from.x, from.y + 1, from.z), 0.45f, 5); // was LAMPLIGHT
            Tells.cue(sl, from, "hotel.checked_out", 0.6f, 1f);
            Tells.cue(sl, at, "hotel.checked_out");
            return;
        }
        Vec3 push = flat(target.position().subtract(h.position()));
        target.setDeltaMovement(push.x * 1.2, 0.4, push.z * 1.2);
        target.hurtMarked = true;
    }

    /** The phone rang behind a door: it opens, and a guest or two steps out to fight for it. */
    private void wakeUpCall(DepartmentHead h, ServerLevel sl, State st) {
        Door d = st.door;
        st.door = null;
        if (d == null) return;
        open(sl, d, DOOR_OPEN);
        doorway(sl, d, 12);
        Tells.cue(sl, front(d), "hotel.guests");
        int want = Math.min(1 + (h.stage() >= 1 ? 1 : 0), cap(h) - h.broodAlive(sl));
        for (int i = 0; i < want; i++) {
            Vec3 at = new Vec3(d.x() + 0.5 + d.dx() * i, d.y(), d.z() + 0.5 + d.dz() * i);
            if (!sl.getBlockState(BlockPos.containing(at)).isAir() || !sl.getBlockState(BlockPos.containing(at).above()).isAir()) continue;
            h.brood(sl, at);
        }
    }

    /** The lights go down, and the chandelier it chose comes down on whoever stands under it. */
    private void lightsDown(DepartmentHead h, ServerLevel sl, State st) {
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + DARK_TICKS;
        BlockPos chosen = st.chandelier;
        for (BlockPos p : lamps(h, sl, st)) {
            // rf290: not the chandelier it's about to drop (lent unlit here, it would read as taken and never fall).
            if (!sl.isLoaded(p) || p.equals(chosen)) continue;
            BlockState s = sl.getBlockState(p);
            if (!(s.getBlock() instanceof FluorescentPanelBlock) || !s.getValue(FluorescentPanelBlock.LIT) || lent.lent(p)) continue;
            lent.lendQuietly(sl, p, s.setValue(FluorescentPanelBlock.LIT, false).setValue(FluorescentPanelBlock.FLICKERS, false), due);
        }
        Tells.cue(h, "hotel.lights_down_land");
        Vec3 c = st.drop;
        BlockPos lamp = st.chandelier;
        st.drop = null;
        st.chandelier = null;
        if (c == null) return;
        // rf290: it comes down even if already lent (put out by the tell's flicker, or still dark from the last Lights
        // Down): only this room ever lends a hung chandelier, and lending air over it keeps the lit one to come back.
        if (lamp != null && sl.isLoaded(lamp) && sl.getBlockState(lamp).getBlock() == ModBlocks.HUNG_CHANDELIER.get()) {
            BlockState was = sl.getBlockState(lamp);
            lent.lendQuietly(sl, lamp, Blocks.AIR.defaultBlockState(), sl.getGameTime() + DROP_GONE);
            // Its pieces down the drop, in one go.
            double mid = (lamp.getY() + c.y) * 0.5, half = Math.max(0.2, (lamp.getY() - c.y) * 0.5);
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, was), lamp.getX() + 0.5, mid, lamp.getZ() + 0.5,
                    (int) Math.ceil(half * 6), 0.3, half * 0.5, 0.3, 0);
        }
        SceneFx.tint(sl, 0xFFCC73, SceneVerb.RING, SceneLook.VELVET, new Vec3(c.x, c.y + 0.3, c.z), (float) Math.max(0.2, DROP_RADIUS * 0.5 * 1.5), 8); // was LAMPLIGHT
        Tells.impact(h, c, DROP_RADIUS, AMBER, 0.7);
        Tells.cue(sl, c, "hotel.chandelier");
        float damage = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * DROP_SCALE);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(DROP_RADIUS, 3, DROP_RADIUS))) {
            if (h.spares(e) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (flat2(e.position().subtract(c)) > DROP_RADIUS || e.getY() > c.y + 2.5) continue;
            if (e.hurt(sl.damageSources().mobAttack(h), damage)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1), h);
        }
    }

    // --- helpers ----------------------------------------------------------------------------------

    /** Its room's doors, found once from the level's plan (or four spots round the room's edge if it has no lair's). */
    List<Door> doors(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        if (st.doors != null) return st.doors;
        int[] a = h.arena();
        List<Door> out = new ArrayList<>();
        if (a == null) return out;
        LevelPlan plan = BackroomsLevels.plan(sl);
        if (plan instanceof HotelLevel hotel) {
            int rx = plan.regionOf((a[0] + a[3]) / 2), rz = plan.regionOf((a[2] + a[5]) / 2);
            int epoch = BackroomsLevels.epochs(plan.id()).epoch(rx, rz);
            for (int[] d : hotel.lairDoors(rx, rz, epoch)) {
                int dx = d[3] == Tile.E ? 1 : d[3] == Tile.W ? -1 : 0, dz = d[3] == Tile.S ? 1 : d[3] == Tile.N ? -1 : 0;
                // Only the lair's own: its doors stand on this arena's floor.
                if (d[1] == a[1] + 1 && d[0] >= a[0] && d[0] <= a[3] && d[2] >= a[2] && d[2] <= a[5]) out.add(new Door(d[0], d[1], d[2], dx, dz));
            }
        }
        if (out.isEmpty()) {
            int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2, y = a[1] + 1;
            out.add(new Door(a[0] + 1, y, cz, 1, 0));
            out.add(new Door(a[3] - 1, y, cz, -1, 0));
            out.add(new Door(cx, y, a[2] + 1, 0, 1));
            out.add(new Door(cx, y, a[5] - 1, 0, -1));
        }
        st.doors = out;
        return out;
    }

    /**
     * Where {@code e} can stand coming in by a door: the floor in front of it, or as far in as it takes for the body to
     * fit (out from under the balconies, for the tall). Null if nowhere within reach of it fits.
     */
    static Vec3 spot(ServerLevel sl, Door d, Entity e) {
        for (int k = 0; k <= 8; k++) {
            double x = d.x() + 0.5 + d.dx() * k, z = d.z() + 0.5 + d.dz() * k;
            for (int dy : new int[] {0, 1, -1}) {
                Vec3 feet = new Vec3(x, d.y() + dy, z);
                BlockPos below = BlockPos.containing(feet).below();
                if (!sl.isLoaded(below) || !sl.getBlockState(below).isFaceSturdy(sl, below, net.minecraft.core.Direction.UP)) continue;
                if (sl.noCollision(e, e.getBoundingBox().move(feet.subtract(e.position())))) return feet;
            }
        }
        return null;
    }

    /** A door stood open a while (the lower half lent open; its upper half follows it). */
    private static void open(ServerLevel sl, Door d, int ticks) {
        BlockPos p = d.doorPos();
        if (!sl.isLoaded(p)) return;
        BlockState s = sl.getBlockState(p);
        LentBlocks lent = LentBlocks.get(sl);
        if (!(s.getBlock() instanceof GuestDoorBlock) || s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER || s.getValue(DoorBlock.OPEN)
                || lent.lent(p)) return;
        lent.lendQuietly(sl, p, s.setValue(DoorBlock.OPEN, true), sl.getGameTime() + ticks);
    }

    /** The lobby floor in front of a door (feet height, the column's middle). */
    private static Vec3 front(Door d) {
        return new Vec3(d.x() + 0.5, d.y(), d.z() + 0.5);
    }

    /** Lamplight in a doorway (once, as a door opens). */
    private static void doorway(ServerLevel sl, Door d, int n) {
        SceneFx.tint(sl, 0xFFCC73, SceneVerb.RISE, SceneLook.VELVET, new Vec3(d.x() + 0.5 - d.dx() * 0.4, d.y() + 1, d.z() + 0.5 - d.dz() * 0.4), (float) Math.max(0.2, Math.max(d.dx() != 0 ? 0.1 : 0.4, d.dz() != 0 ? 0.1 : 0.4) * 1.5), Math.max(1, Math.min(15, (n) / 3))); // was LAMPLIGHT
    }

    /** The nearest door to {@code at}, other than {@code not} if there's another. */
    private static Door nearest(List<Door> doors, Vec3 at, Door not) {
        Door best = null;
        double bestD = Double.MAX_VALUE;
        for (Door d : doors) {
            if (d.equals(not) && doors.size() > 1) continue;
            double dist = d.doorPos().distToCenterSqr(at);
            if (dist < bestD) {
                bestD = dist;
                best = d;
            }
        }
        return best;
    }

    /** The hung chandelier nearest its quarry (and the floor under it), or just the floor under its quarry. */
    private void pickChandelier(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        st.chandelier = null;
        st.drop = null;
        if (target == null) return;
        BlockPos best = null;
        double bestD = 6 * 6;
        for (BlockPos p : lamps(h, sl, st)) {
            if (!sl.isLoaded(p) || sl.getBlockState(p).getBlock() != ModBlocks.HUNG_CHANDELIER.get()) continue;
            double dx = p.getX() + 0.5 - target.getX(), dz = p.getZ() + 0.5 - target.getZ(), d = dx * dx + dz * dz;
            if (p.getY() > target.getY() && d < bestD) {
                bestD = d;
                best = p;
            }
        }
        st.chandelier = best;
        st.drop = best == null ? null : new Vec3(best.getX() + 0.5, floorUnder(h, sl, best), best.getZ() + 0.5);
    }

    /** The feet height of the floor under a chandelier (the first solid block down). */
    private static double floorUnder(DepartmentHead h, ServerLevel sl, BlockPos p) {
        int[] a = h.arena();
        int bottom = a != null ? a[1] : p.getY() - 16;
        for (int y = p.getY() - 1; y >= bottom; y--) {
            BlockPos q = new BlockPos(p.getX(), y, p.getZ());
            if (!sl.getBlockState(q).getCollisionShape(sl, q).isEmpty()) return y + 1;
        }
        return bottom + 1;
    }

    /** Every lamp in the room (sconces, chandeliers), found once while the room is loaded and again after a stage. */
    private static List<BlockPos> lamps(DepartmentHead h, ServerLevel sl, State st) {
        if (st.lamps != null) return st.lamps;
        int[] a = h.arena();
        List<BlockPos> lamps = new ArrayList<>();
        if (a == null) return lamps;
        boolean whole = true;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = a[1]; y <= a[4]; y++)
            for (int x = a[0]; x <= a[3]; x++)
                for (int z = a[2]; z <= a[5]; z++) {
                    p.set(x, y, z);
                    if (!sl.isLoaded(p)) whole = false;
                    else if (sl.getBlockState(p).getBlock() instanceof FluorescentPanelBlock) lamps.add(p.immutable());
                }
        if (whole) st.lamps = lamps;
        return lamps;
    }

    /** The lamps gutter: a few flicker off for a moment as the tell. */
    private static void flicker(DepartmentHead h, ServerLevel sl, State st) {
        LentBlocks lent = LentBlocks.get(sl);
        List<BlockPos> lamps = lamps(h, sl, st);
        for (int i = 0; i < Math.min(4, lamps.size()); i++) {
            BlockPos p = lamps.get(h.getRandom().nextInt(lamps.size()));
            BlockState s = sl.getBlockState(p);
            if (!(s.getBlock() instanceof FluorescentPanelBlock) || !s.getValue(FluorescentPanelBlock.LIT) || lent.lent(p)) continue;
            lent.lendQuietly(sl, p, s.setValue(FluorescentPanelBlock.LIT, false), sl.getGameTime() + 4);
        }
        Tells.cue(h, "hotel.flicker");
    }

    private int cap(DepartmentHead h) {
        return GUEST_CAP + (h.stage() >= 2 ? 1 : 0);
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : f.normalize();
    }

    private static double flat2(Vec3 v) {
        return Math.sqrt(v.x * v.x + v.z * v.z);
    }
}
