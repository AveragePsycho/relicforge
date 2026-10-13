package com.jams.relicforge.entity.boss;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.backrooms.BackroomsFurnitureBlock;
import com.jams.relicforge.backrooms.MallFixtureBlock;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossBodies;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.BossSheet.MallMoves;
import com.jams.relicforge.core.backrooms.boss.Puppets;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.realm.PlacedBlocks;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Floorwalker's room moves in the Mall's atrium (rf289, design 3.5, Jams's revised look). It is a pale knot of arms
 * hung head down from a track under the skylight, and it fights with the Mall's own mannequins, worked on strings:
 *
 * <ul>
 *   <li>Its puppets ({@link Puppets}) are lesser Facsimiles in mannequin bodies ({@link BossBodies#puppet}), each made
 *   from a real mannequin it takes off its stand. A share of what they take runs up the strings to the knot; while three
 *   or more stand the knot takes half of every blow; a cut string grows back to a fresh mannequin, but only one standing
 *   clear of a shutter.</li>
 *   <li>The knot keeps to the open middle of the atrium, up at the skylight. It comes down to grab, and stays down once
 *   two puppets or fewer are left.</li>
 *   <li>Display (its signature): the music stops and the puppets go back among the mannequins on display. Whichever
 *   one anybody is looking at can't move or strike; the rest come on fast.</li>
 *   <li>Closing Time: the PA calls closing, and shutters come down round where you stood (one gap, towards the knot),
 *   in the dark.</li>
 *   <li>Clearance: every mannequin turns to you; the ones you aren't looking at step closer, and the puppets lunge.</li>
 *   <li>Escalator: the floor runs like an escalator's treads, carrying everyone on it under the knot, which comes down.</li>
 *   <li>Mark Down: the price gun clicks; you're worth less (Vulnerable, stacking to four).</li>
 * </ul>
 *
 * Its stages take the mannequins off the floor (more puppets), the shutters off the shops, then a shop sign.
 */
public final class MallRoom implements RoomMoves {
    private static final DustParticleOptions STRING = new DustParticleOptions(new Vector3f(0.92f, 0.9f, 0.84f), 0.6f);
    private static final DustParticleOptions CUT = new DustParticleOptions(new Vector3f(0.75f, 0.2f, 0.2f), 1.0f);
    private static final DustParticleOptions TAG = new DustParticleOptions(new Vector3f(0.95f, 0.85f, 0.25f), 1.0f);
    /** Its tells' colours (polish 11): the strings' pale, the grab's red, the shutters' amber, the price tag's yellow, the treads' grey. */
    private static final int PALE = 0xEBE6D6, GRAB_C = 0xD9382E, AMBER = 0xF29926, PRICE = 0xF2D940, TREAD_C = 0x8C949E;
    /** Slots: the grab's ring under the knot, the shutters' spots (one each), the treads (one per player), the puppets on display. */
    private static final int KNOT = 10, SHUTTERS = 20, TREADS = 40, ON_DISPLAY = 60;
    /** How long a string's cord is sent for, and how often it's sent again. */
    private static final int STRING_TICKS = 60, STRING_RENEW = 40;

    /** The knot: how fast it goes along its track and up and down; how near over you it has to be to come down for you. */
    static final double TRACK_SPEED = 0.2, LOW_SPEED = 0.14, DROP_SPEED = 0.35, RISE_SPEED = 0.18, GRAB_OVER = 3.0;
    /** Its grab: the descent's warning, how long it stays down after, the hit; the wait before the next (a quarter less each stage). */
    static final int DROP_TELL = 16, DROP_MOST = 70, DOWN_TICKS = 50, STRIKE_GAP = 140;
    static final double GRAB_HIT = 1.2, GRAB_REACH = 1.6;
    /** Down for good: a grab this often while you're in reach. */
    static final int LOW_GRAB_GAP = 30;
    /** Display: how long the puppets stand among the mannequins; looked at they freeze, unseen they come on. */
    static final int DISPLAY_TICKS = 200;
    /** Closing Time: the shutters' ring (its half width), their height, how long they're down, how long the lights are. */
    static final int RING = 2, RING_HEIGHT = 3, CLOSED_TICKS = 100, DARK_TICKS = 110;
    /** Clearance: how near you the mannequins have to be to step in; how hard one that steps up to you shoves. */
    static final double CLEARANCE_REACH = 14, SHOVE = 0.6;
    static final int STEP_TICKS = 240;
    /** Escalator: how long the floor runs, and how fast. */
    static final int ESCALATOR_TICKS = 60;
    static final double TREAD_SPEED = 0.11;
    /** Mark Down: how long the price lasts, and how low it goes (Vulnerable's levels). */
    static final int MARK_TICKS = 200, MARK_MOST = 4;
    static final double MARK_RADIUS = 3;

    /** What each Floorwalker has going: its puppets, its grab, its moves running, the mannequins round its atrium. */
    private static final class State {
        boolean loaded;
        final List<UUID> puppets = new ArrayList<>();
        final Map<UUID, Float> health = new HashMap<>();
        int regrow;
        int strung;
        boolean passing;
        /** The grab: counting the descent's warning, then down, then back up; the wait for the next one. */
        int drop, down, gap = 80;
        boolean grabbed;
        double ceiling;
        int display;
        int escalator;
        BlockPos closeAt;
        /** Closing Time's ring of shutters, worked out as the PA calls it (so what's shown is what closes). */
        List<BlockPos> closeRing;
        final List<BlockPos> lent = new ArrayList<>();
        /** The mannequins on the atrium's ground floor (their feet), found once; checked again as they're used. */
        List<BlockPos> mannequins;
    }

    private final Map<DepartmentHead, State> states = new WeakHashMap<>();

    private State state(DepartmentHead h) {
        State st = states.computeIfAbsent(h, k -> new State());
        if (!st.loaded) {
            // Fresh after a reload: its puppets (by id), its regrowth clock, how many it has strung up for.
            st.loaded = true;
            for (Tag t : h.roomData().getList("Puppets", Tag.TAG_STRING)) {
                try {
                    st.puppets.add(UUID.fromString(t.getAsString()));
                } catch (IllegalArgumentException ignored) {
                    // not an id
                }
            }
            st.regrow = h.roomData().getInt("Regrow");
            st.strung = h.roomData().contains("Strung") ? h.roomData().getInt("Strung") : -1;
        }
        return st;
    }

    private static void save(DepartmentHead h, State st) {
        ListTag ids = new ListTag();
        for (UUID id : st.puppets) ids.add(StringTag.valueOf(id.toString()));
        h.roomData().put("Puppets", ids);
        h.roomData().putInt("Regrow", st.regrow);
        h.roomData().putInt("Strung", st.strung);
    }

    // --- the room ---------------------------------------------------------------------------------

    @Override
    public boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        return switch (BossSheet.id(part)) {
            case "mannequin_limbs" -> b instanceof MallFixtureBlock && isMannequin(s);
            case "shutter_cape" -> b == ModBlocks.SHUTTER.get();
            case "hung_sign" -> b == ModBlocks.MALL_SIGN.get() || b == ModBlocks.MALL_SIGN_LIT.get();
            case "price_gun" -> b instanceof MallFixtureBlock && BackroomsFurnitureBlock.piece(s) == Tile.FIX_COUNTER;
            default -> false;
        };
    }

    /** A sign comes off its wall leaving the wall; anything else leaves the floor clear. */
    @Override
    public BlockState stripped(ServerLevel sl, BlockPos pos, BlockState was) {
        Block b = was.getBlock();
        if (b == ModBlocks.MALL_SIGN.get() || b == ModBlocks.MALL_SIGN_LIT.get()) return ModBlocks.MALL_WALL.get().defaultBlockState();
        return Blocks.AIR.defaultBlockState();
    }

    /** A stage: no half mannequins left behind, and more strings (one more puppet each stage). */
    @Override
    public void onStage(DepartmentHead h, ServerLevel sl, int stage) {
        State st = state(h);
        if (st.mannequins != null) {
            for (BlockPos p : st.mannequins) {
                boolean feet = isMannequin(sl.getBlockState(p)), body = isMannequin(sl.getBlockState(p.above()));
                if (feet != body && free(sl, p) && free(sl, p.above())) {
                    sl.setBlock(feet ? p : p.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
        string(h, sl, st, Puppets.count(h.seed(), stage) - standing(sl, st));
        st.strung = stage;
        save(h, st);
    }

    @Override
    public void gone(DepartmentHead h, ServerLevel sl) {
        State st = states.remove(h);
        if (st == null) st = new State();
        LentBlocks lent = LentBlocks.get(sl);
        for (BlockPos p : st.lent) lent.giveBackNow(sl, p);
        // Its strings go slack: the puppets drop where they stand.
        for (UUID id : st.puppets) if (sl.getEntity(id) instanceof Facsimile f && f.isAlive()) {
            cutParticles(sl, f);
            Tells.clear(h, -1 - f.getId());
            f.kill();
        }
        if (h.isDeadOrDying()) h.hang(false);
    }

    @Override
    public float hurt(DepartmentHead h, DamageSource source, float amount) {
        State st = states.get(h);
        if (st == null || st.passing || !(h.level() instanceof ServerLevel sl)) return amount;
        int n = standing(sl, st);
        if (n >= Puppets.SHIELD_AT && amount > 0 && h.tickCount % 4 == 0) {
            // The strings take it: a shiver along them.
            for (UUID id : st.puppets) if (sl.getEntity(id) instanceof Facsimile f && f.isAlive()) shiver(sl, h, f);
        }
        return Puppets.knotHurt(amount, n);
    }

    // --- every tick -------------------------------------------------------------------------------

    @Override
    public void tick(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        if (!h.isAlive()) return;
        h.hang(true);
        if (st.mannequins == null && h.tickCount % 20 == 0) findMannequins(h, sl, st);
        LivingEntity target = h.getTarget();
        boolean fighting = target != null && target.isAlive();
        if (st.strung < 0 && (fighting || h.tickCount > 60) && st.mannequins != null) {
            st.strung = h.stage();
            string(h, sl, st, Puppets.count(h.seed(), h.stage()));
            st.regrow = Puppets.regrowTicks(h.stage());
            save(h, st);
        }
        puppets(h, sl, st);
        int n = standing(sl, st);
        if (fighting && st.strung >= 0 && n < Puppets.count(h.seed(), h.stage())) {
            if (--st.regrow <= 0) {
                st.regrow = Puppets.regrowTicks(h.stage());
                string(h, sl, st, 1);
            }
            if (h.tickCount % 20 == 0) save(h, st);
        }
        if (st.display > 0) display(h, sl, st);
        if (st.escalator > 0) escalator(h, sl, st);
        knot(h, sl, st, fighting ? target : null, Puppets.low(n));
    }

    /** Its puppets: the dead ones' strings cut, what the living take run up to the knot, the strings drawn. */
    private void puppets(DepartmentHead h, ServerLevel sl, State st) {
        boolean changed = false;
        for (int i = st.puppets.size() - 1; i >= 0; i--) {
            UUID id = st.puppets.get(i);
            Facsimile f = sl.getEntity(id) instanceof Facsimile e ? e : null;
            if (f == null || !f.isAlive()) {
                // Not loaded yet after a reload: keep it for a while; gone or broken: its strings are cut.
                if (f == null && h.tickCount < 100) continue;
                if (f != null) {
                    cutParticles(sl, f);
                    Tells.clear(h, -1 - f.getId());
                    Tells.cue(sl, f.position(), "mall.string_cut");
                }
                st.puppets.remove(i);
                st.health.remove(id);
                changed = true;
                continue;
            }
            float now = f.getHealth(), was = st.health.getOrDefault(id, now);
            st.health.put(id, now);
            if (was > now) pass(h, sl, st, f, (float) ((was - now) * Puppets.STRINGS));
            // Its string is the client's cord (Tells.tether), sent again before it runs out.
            if ((h.tickCount + i) % STRING_RENEW == 0) Tells.tether(h, f, Tells.STRING, PALE, STRING_TICKS);
            if (h.getTarget() != null && f.getTarget() == null) f.setTarget(h.getTarget());
        }
        if (changed) save(h, st);
    }

    /** A share of a puppet's hurt runs up its strings to the knot (whoever hurt the puppet hurt it). */
    private static void pass(DepartmentHead h, ServerLevel sl, State st, Facsimile f, float amount) {
        if (amount <= 0) return;
        LivingEntity by = f.getLastHurtByMob();
        DamageSource src = by != null ? sl.damageSources().indirectMagic(f, by) : sl.damageSources().magic();
        int was = h.invulnerableTime;
        h.invulnerableTime = 0;
        st.passing = true;
        try {
            h.hurt(src, amount);
        } finally {
            st.passing = false;
            h.invulnerableTime = was;
        }
    }

    /** rf290: how many of its puppets' ids name nothing loaded (yet): saved before a reload, still to come back. */
    private static int unresolved(ServerLevel sl, State st) {
        int n = 0;
        for (UUID id : st.puppets) if (sl.getEntity(id) == null) n++;
        return n;
    }

    /** How many puppets stand. */
    private static int standing(ServerLevel sl, State st) {
        int n = 0;
        for (UUID id : st.puppets) if (sl.getEntity(id) instanceof Facsimile f && f.isAlive()) n++;
        return n;
    }

    // --- the knot ---------------------------------------------------------------------------------

    /**
     * The knot on its track: up under the skylight over the open middle of the atrium, following you along; down to grab
     * (a warning, then it drops), and down for good once it's short of puppets.
     */
    private void knot(DepartmentHead h, ServerLevel sl, State st, LivingEntity target, boolean low) {
        h.getNavigation().stop();
        double[] box = track(h);
        if (h.tickCount % 5 == 0 || st.ceiling == 0) st.ceiling = ceiling(h, sl, box);
        double up = Math.max(box[5], st.ceiling - h.getBbHeight() - 0.05);
        Vec3 want;
        if (target != null) want = new Vec3(clamp(target.getX(), box[0], box[2]), 0, clamp(target.getZ(), box[1], box[3]));
        else want = new Vec3((box[0] + box[2]) / 2, 0, (box[1] + box[3]) / 2);
        double floor = box[5];
        double reachDown = target == null ? up : Math.max(floor, Math.min(up, target.getY() + 0.4));
        boolean over = target != null && flat(target.position().subtract(h.position())) <= GRAB_OVER;
        int gapNow = (int) Math.round(STRIKE_GAP * (1 - 0.25 * h.stage()));

        double wantY = up;
        if (target != null) {
            if (st.drop > 0) {
                // The warning: its arms reach down and the track rattles; then it drops.
                st.drop--;
                wantY = up;
                if (st.drop % 4 == 0) {
                    Tells.cue(sl, new Vec3(h.getX(), h.getY() + h.getBbHeight(), h.getZ()), "mall.track_rattle");
                    sl.sendParticles(STRING, h.getX(), h.getY() - 0.2, h.getZ(), 12, 0.6, 0.3, 0.6, 0);
                }
                if (st.drop == 0) down(st);
            } else if (st.down > 0) {
                // Down it comes; it grabs once it's there, and hangs there a while (the time to hit it).
                st.down--;
                wantY = reachDown;
                if (!st.grabbed && Math.abs(h.getY() - reachDown) < 0.6) {
                    grab(h, sl);
                    st.grabbed = true;
                    st.down = Math.min(st.down, DOWN_TICKS);
                }
                if (st.down == 0) st.gap = gapNow;
            } else if (low) {
                wantY = reachDown;
                if (--st.gap <= 0 && over && Math.abs(h.getY() - reachDown) < 0.8) {
                    grab(h, sl);
                    st.gap = LOW_GRAB_GAP;
                }
            } else if (--st.gap <= 0 && over && st.display <= 0) {
                st.drop = DROP_TELL;
                // Where it'll come down: a ring on the floor under it, following it till it grabs.
                Tells.ringOn(h, KNOT, h, floor, GRAB_REACH + h.getBbWidth() / 2, GRAB_C, DROP_TELL + DROP_MOST);
                Tells.cue(h, "mall.knot_drop");
            }
        }
        // Along the track, then up or down.
        double speed = h.getY() < up - 1 ? LOW_SPEED : TRACK_SPEED;
        Vec3 d = new Vec3(want.x - h.getX(), 0, want.z - h.getZ());
        double len = d.length();
        Vec3 step = len > speed ? d.scale(speed / len) : d;
        double dy = wantY - h.getY();
        double vy = dy < 0 ? Math.max(dy, -DROP_SPEED) : Math.min(dy, RISE_SPEED);
        h.setDeltaMovement(Vec3.ZERO);
        h.fallDistance = 0;
        h.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(step.x, vy, step.z));
        h.setDeltaMovement(Vec3.ZERO);
        if (target != null) {
            h.getLookControl().setLookAt(target, 30, 30);
            double fx = target.getX() - h.getX(), fz = target.getZ() - h.getZ();
            if (fx * fx + fz * fz > 0.01) {
                h.setYRot((float) Math.toDegrees(Math.atan2(-fx, fz)));
                h.yBodyRot = h.getYRot();
            }
        }
    }

    /** Down it comes: as long as the drop takes (at most), then {@link #DOWN_TICKS} down once it's grabbed. */
    private static void down(State st) {
        st.down = DOWN_TICKS + DROP_MOST;
        st.grabbed = false;
    }

    /**
     * The underside of the ceiling over the knot: the first solid block up from its top (the skylight, in its lair), no
     * higher than its arena's top.
     */
    private static double ceiling(DepartmentHead h, ServerLevel sl, double[] box) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int x = net.minecraft.util.Mth.floor(h.getX()), z = net.minecraft.util.Mth.floor(h.getZ());
        for (int y = net.minecraft.util.Mth.floor(h.getY() + h.getBbHeight()); y < (int) box[4]; y++) {
            p.set(x, y, z);
            if (!sl.getBlockState(p).getCollisionShape(sl, p).isEmpty()) return y;
        }
        return box[4];
    }

    /** The open middle of its atrium the knot keeps to: x0, z0, x1, z1 for its middle, the ceiling's underside, the floor. */
    private static double[] track(DepartmentHead h) {
        int[] a = h.arena();
        if (a == null) return new double[] {h.getX(), h.getZ(), h.getX(), h.getZ(), h.getY() + h.getBbHeight(), h.getY()};
        double half = h.getBbWidth() / 2, in = MallLevel.GALLERY + 1 + half;
        double x0 = a[0] + in, x1 = a[3] + 1 - in, z0 = a[2] + in, z1 = a[5] + 1 - in;
        if (x0 > x1) x0 = x1 = (a[0] + a[3] + 1) / 2.0;
        if (z0 > z1) z0 = z1 = (a[2] + a[5] + 1) / 2.0;
        return new double[] {x0, z0, x1, z1, a[4], a[1] + 1};
    }

    /** Its arms close on everything under it. */
    private static void grab(DepartmentHead h, ServerLevel sl) {
        float hit = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * GRAB_HIT);
        AABB under = h.getBoundingBox().inflate(GRAB_REACH, 0, GRAB_REACH).expandTowards(0, -2.0, 0);
        boolean any = false;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, under)) {
            if (h.spares(e) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (e.hurt(sl.damageSources().mobAttack(h), hit)) {
                any = true;
                Vec3 to = h.position().subtract(e.position());
                e.setDeltaMovement(to.x * 0.08, 0.45, to.z * 0.08);
                e.hurtMarked = true;
            }
        }
        h.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        Tells.clear(h, KNOT);
        if (any) Tells.impact(h, h.position(), GRAB_REACH + h.getBbWidth() / 2, GRAB_C, 0.4);
        Tells.cue(h, any ? "mall.grab" : "mall.grab_miss");
    }

    // --- tells ------------------------------------------------------------------------------------

    @Override
    public int tellTicks(String move) {
        return switch (move) {
            case MallMoves.DISPLAY -> 30;
            case MallMoves.CLOSING_TIME -> 40;
            case MallMoves.ESCALATOR -> 25;
            default -> 20;
        };
    }

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        if (!(h.level() instanceof ServerLevel sl)) return false;
        State st = state(h);
        int[] a = h.arena();
        boolean inRoom = a == null || target.getX() >= a[0] && target.getX() <= a[3] + 1 && target.getZ() >= a[2] && target.getZ() <= a[5] + 1;
        return switch (move) {
            case MallMoves.DISPLAY -> standing(sl, st) > 0 && st.mannequins != null && !st.mannequins.isEmpty();
            case MallMoves.CLEARANCE -> inRoom && (standing(sl, st) > 0 || st.mannequins != null && !st.mannequins.isEmpty());
            case MallMoves.ESCALATOR -> inRoom && a != null && target.getY() < a[1] + 1 + MallLevel.STOREY - 1 && st.drop <= 0 && st.down <= 0;
            case MallMoves.CLOSING_TIME -> inRoom;
            default -> h.distanceTo(target) <= 32;
        };
    }

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        LivingEntity target = h.getTarget();
        switch (move) {
            case MallMoves.DISPLAY -> {
                // The music stops: light drawn in round the knot.
                Tells.aura(h, Tells.MAIN, h.getBbWidth() * 1.5, PALE, tellTicks(move));
                Tells.cue(h, "mall.display");
            }
            case MallMoves.CLOSING_TIME -> {
                st.closeAt = target == null ? null : target.blockPosition();
                // Where the shutters will come down, worked out now and kept for the landing: a square per spot.
                st.closeRing = st.closeAt == null ? null : ring(sl, st.closeAt, h);
                if (st.closeRing != null) {
                    int slot = SHUTTERS;
                    for (BlockPos p : st.closeRing) Tells.box(h, slot++, p.getX(), p.getY(), p.getZ(), p.getX(), p.getZ(), AMBER, tellTicks(move));
                }
                announce(h, sl, Component.translatable("message.relicforge.backrooms.boss.floorwalker.closing").withStyle(ChatFormatting.GOLD), "mall.closing_time");
            }
            case MallMoves.CLEARANCE -> {
                if (target != null) {
                    turnAll(h, sl, st, target);
                    Tells.ringOn(h, Tells.MAIN, target, Double.NaN, CLEARANCE_REACH, GRAB_C, tellTicks(move));
                }
                announce(h, sl, Component.translatable("message.relicforge.backrooms.boss.floorwalker.clearance").withStyle(ChatFormatting.RED), "mall.pa");
            }
            case MallMoves.ESCALATOR -> {
                // Where the floor carries you: under the knot, where it comes down when the floor stops.
                Tells.ringOn(h, Tells.MAIN, h, track(h)[5], GRAB_REACH + h.getBbWidth() / 2, TREAD_C, tellTicks(move) + ESCALATOR_TICKS + 20);
                Tells.cue(h, "mall.escalator");
            }
            case MallMoves.MARK_DOWN -> {
                if (target != null) {
                    Tells.mark(h, target, Tells.TAG, PRICE, tellTicks(move));
                    Tells.ringOn(h, Tells.MAIN, target, Double.NaN, MARK_RADIUS, PRICE, tellTicks(move));
                }
                Tells.cue(h, "mall.mark_down");
            }
            default -> {}
        }
    }

    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        LivingEntity target = h.getTarget();
        switch (move) {
            case MallMoves.DISPLAY -> {
                // The strings go slack: the puppets sag where they stand.
                if (h.tickCount % 3 == 0) for (UUID id : st.puppets) if (sl.getEntity(id) instanceof Facsimile f && f.isAlive()) {
                    f.getNavigation().stop();
                    if (h.tickCount % 6 == 0) sl.sendParticles(STRING, f.getX(), f.getY() + f.getBbHeight() + 0.3, f.getZ(), 4, 0.2, 0.6, 0.2, 0);
                }
            }
            case MallMoves.CLOSING_TIME -> {
                // Chimes, going down (the shutters' squares on the floor are the client's, sent as it started).
                if (h.tickCount % 10 == 0) Tells.cue(sl, h.position(), "mall.chime", 1f, 1.2f - (h.tickCount % 40) / 80f);
            }
            case MallMoves.ESCALATOR -> {
                int[] a = h.arena();
                if (a != null && h.tickCount % 10 == 0) treads(h, sl, a);
            }
            case MallMoves.MARK_DOWN -> {
                if (target != null && h.tickCount % 4 == 0) {
                    sl.sendParticles(TAG, target.getX(), target.getY() + target.getBbHeight() + 0.5, target.getZ(), 3, 0.2, 0.1, 0.2, 0);
                    Tells.cue(sl, target.position(), "mall.price_click");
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
            case MallMoves.DISPLAY -> {
                onDisplay(h, sl, st);
                st.display = DISPLAY_TICKS;
                st.drop = 0;
                Tells.clear(h, KNOT);
                Tells.cue(h, "mall.display_land");
            }
            case MallMoves.CLOSING_TIME -> closingTime(h, sl, st, target);
            case MallMoves.CLEARANCE -> clearance(h, sl, st, target);
            case MallMoves.ESCALATOR -> {
                st.escalator = ESCALATOR_TICKS;
                Tells.cue(h, "mall.escalator_land");
            }
            case MallMoves.MARK_DOWN -> markDown(h, sl, target);
            default -> {}
        }
    }

    /** Display: each puppet goes and stands beside a mannequin on display, posed like it. */
    private void onDisplay(DepartmentHead h, ServerLevel sl, State st) {
        if (st.mannequins == null) return;
        Set<BlockPos> used = new HashSet<>();
        for (UUID id : st.puppets) {
            if (!(sl.getEntity(id) instanceof Facsimile f) || !f.isAlive()) continue;
            BlockPos best = null;
            double bd = Double.MAX_VALUE;
            for (BlockPos m : st.mannequins) {
                if (used.contains(m) || !isMannequin(sl.getBlockState(m))) continue;
                BlockPos spot = beside(sl, m);
                if (spot == null) continue;
                double d = spot.distToCenterSqr(f.position());
                if (d < bd) {
                    bd = d;
                    best = m;
                }
            }
            if (best == null) continue;
            used.add(best);
            BlockPos spot = beside(sl, best);
            if (spot == null) continue;
            sl.sendParticles(ParticleTypes.POOF, f.getX(), f.getY(0.5), f.getZ(), 6, 0.2, 0.4, 0.2, 0.01);
            f.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
            Direction face = sl.getBlockState(best).getValue(BackroomsFurnitureBlock.FACING);
            f.setYRot(face.toYRot());
            f.yBodyRot = f.yHeadRot = face.toYRot();
            f.getNavigation().stop();
            // On display: a pale ring under it while Display holds.
            Tells.ringOn(h, ON_DISPLAY + used.size() % 20, f, Double.NaN, 0.8, PALE, DISPLAY_TICKS);
        }
    }

    /** While Display holds: a puppet anybody is looking at can't move or strike; one nobody is comes on fast. */
    private void display(DepartmentHead h, ServerLevel sl, State st) {
        st.display--;
        if (h.tickCount % 5 != 0) return;
        for (UUID id : st.puppets) {
            if (!(sl.getEntity(id) instanceof Facsimile f) || !f.isAlive()) continue;
            boolean seen = false;
            for (Player p : sl.players()) {
                if (p.isSpectator() || p.distanceToSqr(f) > 48 * 48) continue;
                if (f.watchedBy(p)) {
                    seen = true;
                    break;
                }
            }
            if (seen) {
                f.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), 10, 0, false, false));
                f.addEffect(new MobEffectInstance(ModEffects.DISARMED.get(), 10, 0, false, false));
                f.getNavigation().stop();
            } else {
                f.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 10, 2, false, false));
            }
        }
    }

    /** Closing Time: shutters come down round where you stood when the PA called it (a gap towards the knot), in the dark. */
    private void closingTime(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        BlockPos at = st.closeAt != null ? st.closeAt : target.blockPosition();
        List<BlockPos> spots = st.closeAt != null && st.closeRing != null ? st.closeRing : ring(sl, at, h);
        st.closeAt = null;
        st.closeRing = null;
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + CLOSED_TICKS + 20L * h.stage();
        BlockState shutter = ModBlocks.SHUTTER.get().defaultBlockState();
        st.lent.removeIf(p -> !lent.lent(p));
        for (BlockPos foot : spots) {
            for (int dy = 0; dy < RING_HEIGHT; dy++) {
                BlockPos p = foot.above(dy);
                if (!sl.isLoaded(p) || !sl.getBlockState(p).isAir() || lent.lent(p)) continue;
                if (!sl.getEntitiesOfClass(LivingEntity.class, new AABB(p)).isEmpty()) continue;
                lent.lendQuietly(sl, p, shutter, due);
                st.lent.add(p);
            }
        }
        if (!spots.isEmpty()) Tells.impact(h, Vec3.atBottomCenterOf(at), RING + 0.5, AMBER, 0.3);
        Tells.cue(sl, Vec3.atCenterOf(at), "mall.shutters");
        for (Player p : inRoom(h, sl)) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, DARK_TICKS, 0), h);
        for (UUID id : st.puppets) if (sl.getEntity(id) instanceof Facsimile f && f.isAlive()) f.setTarget(target);
    }

    /**
     * The square of shutters round a spot, a block in from its corners, with one gap: the side towards the knot. rf290:
     * the gap is one you can get out by (a wall, a rail or a mannequin may stand in the knot's way): the ring's spots
     * are tried nearest the knot's side first, and the first that leaves a way out (two blocks high, walked from the
     * spot to beyond the ring) is the gap. If none would, the spot is boxed in already and no shutters come down at all.
     */
    private static List<BlockPos> ring(ServerLevel sl, BlockPos at, DepartmentHead h) {
        List<int[]> spots = new ArrayList<>();
        for (int x = -RING; x <= RING; x++)
            for (int z = -RING; z <= RING; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != RING || Math.abs(x) == RING && Math.abs(z) == RING) continue;
                spots.add(new int[] {x, z});
            }
        double dx = h.getX() - (at.getX() + 0.5), dz = h.getZ() - (at.getZ() + 0.5);
        double len = Math.max(1e-6, Math.sqrt(dx * dx + dz * dz));
        // Nearest the knot's way first (the old gap, the middle of the side facing it, leads when it's open).
        List<int[]> gaps = new ArrayList<>(spots);
        gaps.sort((u, v) -> Double.compare((v[0] * dx + v[1] * dz) / (len * Math.hypot(v[0], v[1])),
                (u[0] * dx + u[1] * dz) / (len * Math.hypot(u[0], u[1]))));
        for (int[] gap : gaps) {
            if (!escapes(sl, at, spots, gap)) continue;
            List<BlockPos> out = new ArrayList<>();
            for (int[] s : spots) if (s != gap) out.add(at.offset(s[0], 0, s[1]));
            return out;
        }
        return List.of();
    }

    /** rf290: whether, with the ring's other spots shuttered, there's a two-high walk from {@code at} out past the ring. */
    private static boolean escapes(ServerLevel sl, BlockPos at, List<int[]> spots, int[] gap) {
        int w = RING + 1, size = 2 * w + 1;
        boolean[] shut = new boolean[size * size], seen = new boolean[size * size];
        for (int[] s : spots) if (s != gap) shut[(s[0] + w) * size + s[1] + w] = true;
        java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
        todo.add(new int[] {0, 0});
        seen[w * size + w] = true;
        while (!todo.isEmpty()) {
            int[] c = todo.poll();
            if (Math.max(Math.abs(c[0]), Math.abs(c[1])) == w) return true;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int x = c[0] + d.getStepX(), z = c[1] + d.getStepZ(), i = (x + w) * size + z + w;
                if (seen[i] || shut[i]) continue;
                seen[i] = true;
                BlockPos p = at.offset(x, 0, z);
                if (!sl.isLoaded(p) || !sl.getBlockState(p).getCollisionShape(sl, p).isEmpty()
                        || !sl.getBlockState(p.above()).getCollisionShape(sl, p.above()).isEmpty()) continue;
                todo.add(new int[] {x, z});
            }
        }
        return false;
    }

    /** Clearance: the mannequins you aren't looking at step towards you (and shove if they reach you); the puppets lunge. */
    private void clearance(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + STEP_TICKS;
        float shove = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * SHOVE);
        Set<UUID> shoved = new HashSet<>();
        if (st.mannequins != null) {
            for (BlockPos m : st.mannequins) {
                if (m.distToCenterSqr(target.position()) > CLEARANCE_REACH * CLEARANCE_REACH) continue;
                BlockState feet = sl.getBlockState(m), body = sl.getBlockState(m.above());
                if (!isMannequin(feet) || !isMannequin(body) || !free(sl, m) || !free(sl, m.above()) || seenBlock(sl, m)) continue;
                Vec3 to = target.position().subtract(Vec3.atBottomCenterOf(m));
                Direction d = Direction.getNearest(to.x, 0, to.z);
                if (!d.getAxis().isHorizontal()) continue;
                BlockPos n = m.relative(d);
                if (!sl.getBlockState(n).isAir() || !sl.getBlockState(n.above()).isAir() || !sl.getBlockState(n.below()).isFaceSturdy(sl, n.below(), Direction.UP)) continue;
                AABB space = new AABB(n).expandTowards(0, 1, 0);
                List<Player> in = sl.getEntitiesOfClass(Player.class, space.inflate(0.3));
                if (!in.isEmpty()) {
                    // Someone's in its way: it shoves rather than steps.
                    for (Player p : in) if (!p.isCreative() && !p.isSpectator() && shoved.add(p.getUUID()) && p.hurt(sl.damageSources().mobAttack(h), shove)) {
                        p.setDeltaMovement(d.getStepX() * 0.5, 0.2, d.getStepZ() * 0.5);
                        p.hurtMarked = true;
                    }
                    continue;
                }
                lent.lendQuietly(sl, n, feet.setValue(BackroomsFurnitureBlock.FACING, d), due);
                lent.lendQuietly(sl, n.above(), body.setValue(BackroomsFurnitureBlock.FACING, d), due);
                lent.lendQuietly(sl, m.above(), Blocks.AIR.defaultBlockState(), due);
                lent.lendQuietly(sl, m, Blocks.AIR.defaultBlockState(), due);
                st.lent.add(n);
                st.lent.add(n.above());
                st.lent.add(m);
                st.lent.add(m.above());
            }
        }
        for (UUID id : st.puppets) {
            if (!(sl.getEntity(id) instanceof Facsimile f) || !f.isAlive() || f.distanceTo(target) > CLEARANCE_REACH) continue;
            boolean seen = false;
            for (Player p : sl.players()) if (!p.isSpectator() && p.distanceToSqr(f) < 48 * 48 && f.watchedBy(p)) seen = true;
            if (seen) continue;
            Vec3 to = target.position().subtract(f.position());
            Vec3 dir = new Vec3(to.x, 0, to.z).normalize();
            f.setDeltaMovement(dir.x * 0.9, 0.3, dir.z * 0.9);
            f.hurtMarked = true;
            f.setTarget(target);
            f.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60, 2, false, false));
        }
        Tells.impact(h, target.position(), 2, GRAB_C, 0.2);
        Tells.cue(sl, target.position(), "mall.clearance_land");
    }

    /** Escalator: the floor runs, carrying everyone on it to the spot under the knot; it comes down there. */
    private void escalator(DepartmentHead h, ServerLevel sl, State st) {
        st.escalator--;
        int[] a = h.arena();
        if (a == null) {
            st.escalator = 0;
            return;
        }
        if (h.tickCount % 10 == 0) treads(h, sl, a);
        for (Player p : inRoom(h, sl)) {
            if (p.getY() > a[1] + 2.5 || !p.onGround()) continue;
            Vec3 to = new Vec3(h.getX() - p.getX(), 0, h.getZ() - p.getZ());
            if (to.lengthSqr() < 1) continue;
            Vec3 push = to.normalize().scale(TREAD_SPEED);
            p.setDeltaMovement(p.getDeltaMovement().add(push.x, 0, push.z));
            p.hurtMarked = true;
        }
        if (st.escalator == 0 && st.down <= 0) {
            st.drop = 0;
            down(st);
        }
    }

    /** The treads: a grey strip on the floor from each player on it in to the knot (sent every 10 ticks, as it moves). */
    private static void treads(DepartmentHead h, ServerLevel sl, int[] a) {
        double y = a[1] + 1;
        int slot = TREADS;
        for (Player p : inRoom(h, sl)) {
            if (p.getY() > a[1] + 2.5 || slot >= TREADS + 20) continue;
            Tells.lane(h, slot++, new Vec3(p.getX(), y, p.getZ()), new Vec3(h.getX(), y, h.getZ()), 0.6, TREAD_C, 12);
        }
    }

    /** Mark Down: the price gun's tag on you and anyone by you: Vulnerable, a level lower each time, to four. */
    private static void markDown(DepartmentHead h, ServerLevel sl, LivingEntity target) {
        int ticks = MARK_TICKS + 40 * h.stage();
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(MARK_RADIUS))) {
            if (h.spares(e) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            MobEffectInstance had = e.getEffect(ModEffects.VULNERABLE.get());
            int level = had == null ? 0 : Math.min(MARK_MOST - 1, had.getAmplifier() + 1);
            e.removeEffect(ModEffects.VULNERABLE.get());
            e.addEffect(new MobEffectInstance(ModEffects.VULNERABLE.get(), ticks, level), h);
            sl.sendParticles(TAG, e.getX(), e.getY() + e.getBbHeight() + 0.5, e.getZ(), 10, 0.25, 0.15, 0.25, 0);
            // The price tag hangs over them as long as the mark lasts.
            Tells.mark(h, e, Tells.TAG, PRICE, ticks);
            if (e instanceof ServerPlayer p) p.displayClientMessage(Component.translatable("message.relicforge.backrooms.boss.floorwalker.marked", (level + 1) * 25).withStyle(ChatFormatting.YELLOW), true);
        }
        Tells.cue(sl, target.position(), "mall.marked");
    }

    // --- puppets: strung from the mannequins ------------------------------------------------------

    /**
     * Strings up to {@code n} more puppets, each from a real mannequin (the one nearest its target, among those clear of a
     * shutter), taken off its stand; with no mannequins about (called up outside its lair) they stand up round it.
     */
    private void string(DepartmentHead h, ServerLevel sl, State st, int n) {
        if (n <= 0) return;
        BodyPool pool = RelicContent.bodies();
        if (!pool.complete()) return;
        // rf290: after a reload its saved puppets may not have loaded yet, and they still count toward the most it may
        // have: none is strung till every one has come back (or been given up on, puppets()), so a reload never makes more.
        if (unresolved(sl, st) > 0) return;
        int room = Puppets.MOST - standing(sl, st);
        n = Math.min(n, room);
        LivingEntity target = h.getTarget();
        Vec3 near = target != null ? target.position() : h.position();
        double health = Puppets.health(h.getMaxHealth());
        for (int i = 0; i < n; i++) {
            BlockPos from = null;
            if (st.mannequins != null) {
                double bd = Double.MAX_VALUE;
                for (BlockPos m : st.mannequins) {
                    if (!isMannequin(sl.getBlockState(m)) || !free(sl, m) || shuttered(sl, m)) continue;
                    double d = m.distToCenterSqr(near);
                    if (d < bd) {
                        bd = d;
                        from = m;
                    }
                }
            }
            Vec3 at;
            Direction face = null;
            if (from != null) {
                BlockState s = sl.getBlockState(from);
                face = s.getValue(BackroomsFurnitureBlock.FACING);
                sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), from.getX() + 0.5, from.getY() + 1, from.getZ() + 0.5, 12, 0.25, 0.5, 0.25, 0);
                sl.setBlock(from.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                sl.setBlock(from, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                at = Vec3.atBottomCenterOf(from);
            } else {
                // In its lair, no mannequin left clear of a shutter: nothing to string up till a stage opens the shops.
                if (st.mannequins != null && !st.mannequins.isEmpty()) break;
                double ang = h.getRandom().nextDouble() * Math.PI * 2;
                int[] a = h.arena();
                double y = a != null ? a[1] + 1 : h.getY();
                at = new Vec3(h.getX() + Math.cos(ang) * 3, y, h.getZ() + Math.sin(ang) * 3);
                if (!sl.noCollision(new AABB(at.x - 0.3, at.y, at.z - 0.3, at.x + 0.3, at.y + 1.9, at.z + 0.3))) continue;
            }
            Facsimile f = h.lesser(sl, at, BossBodies.puppet(pool, Seeds.combine(h.seed(), h.getRandom().nextLong())));
            if (f == null) continue;
            AttributeInstance max = f.getAttribute(Attributes.MAX_HEALTH);
            if (max != null) max.setBaseValue(health);
            f.setHealth(f.getMaxHealth());
            if (face != null) {
                f.setYRot(face.toYRot());
                f.yBodyRot = f.yHeadRot = face.toYRot();
            }
            st.puppets.add(f.getUUID());
            st.health.put(f.getUUID(), f.getHealth());
            Tells.tether(h, f, Tells.STRING, PALE, STRING_TICKS);
            Tells.cue(sl, at, "mall.string_attach");
        }
        save(h, st);
    }

    /** The mannequins on its atrium's ground floor (their feet): looked for once, when the whole floor is loaded. */
    private static void findMannequins(DepartmentHead h, ServerLevel sl, State st) {
        int[] a = h.arena();
        if (a == null) return;
        List<BlockPos> out = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int y = a[1] + 1;
        for (int x = a[0]; x <= a[3]; x++)
            for (int z = a[2]; z <= a[5]; z++) {
                p.set(x, y, z);
                if (!sl.isLoaded(p)) return;
                BlockState s = sl.getBlockState(p);
                if (s.getBlock() instanceof MallFixtureBlock && BackroomsFurnitureBlock.piece(s) == Tile.FIX_MANNEQUIN) out.add(p.immutable());
            }
        st.mannequins = out;
    }

    /** Whether a mannequin stands against a shutter (a shop shut up): no strings grow from it. */
    private static boolean shuttered(ServerLevel sl, BlockPos m) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (sl.getBlockState(m.relative(d)).is(ModBlocks.SHUTTER.get()) || sl.getBlockState(m.above().relative(d)).is(ModBlocks.SHUTTER.get())) return true;
        }
        return false;
    }

    /** A free spot to stand beside a mannequin (in front of it first). */
    private static BlockPos beside(ServerLevel sl, BlockPos m) {
        Direction face = sl.getBlockState(m).getValue(BackroomsFurnitureBlock.FACING);
        Direction[] order = {face.getClockWise(), face.getCounterClockWise(), face};
        for (Direction d : order) {
            BlockPos q = m.relative(d);
            if (sl.getBlockState(q).isAir() && sl.getBlockState(q.above()).isAir()
                    && sl.getBlockState(q.below()).isFaceSturdy(sl, q.below(), Direction.UP)) return q;
        }
        return null;
    }

    /** Every mannequin near the target turns to face it. */
    private static void turnAll(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        if (st.mannequins == null) return;
        for (BlockPos m : st.mannequins) {
            if (m.distToCenterSqr(target.position()) > 24 * 24) continue;
            BlockState feet = sl.getBlockState(m), body = sl.getBlockState(m.above());
            if (!isMannequin(feet) || !isMannequin(body)) continue;
            Vec3 to = target.position().subtract(Vec3.atBottomCenterOf(m));
            Direction d = Direction.getNearest(to.x, 0, to.z);
            if (!d.getAxis().isHorizontal() || feet.getValue(BackroomsFurnitureBlock.FACING) == d) continue;
            sl.setBlock(m, feet.setValue(BackroomsFurnitureBlock.FACING, d), Block.UPDATE_CLIENTS);
            sl.setBlock(m.above(), body.setValue(BackroomsFurnitureBlock.FACING, d), Block.UPDATE_CLIENTS);
        }
        Tells.cue(sl, target.position(), "mall.clearance");
    }

    /** Whether any player is looking a mannequin's way (as a mannequin itself judges it). */
    private static boolean seenBlock(ServerLevel sl, BlockPos m) {
        Vec3 c = Vec3.atCenterOf(m).add(0, 0.5, 0);
        for (Player p : sl.players()) {
            if (p.isSpectator() || p.distanceToSqr(c) > 48 * 48) continue;
            Vec3 to = c.subtract(p.getEyePosition()).normalize();
            if (p.getViewVector(1).dot(to) > 0.35) return true;
        }
        return false;
    }

    // --- helpers ----------------------------------------------------------------------------------

    private static boolean isMannequin(BlockState s) {
        if (!(s.getBlock() instanceof MallFixtureBlock)) return false;
        int piece = BackroomsFurnitureBlock.piece(s);
        return piece == Tile.FIX_MANNEQUIN || piece == Tile.FIX_MANNEQUIN_TOP;
    }

    /** The room's own block (nobody put it there, nothing lent). */
    private static boolean free(ServerLevel sl, BlockPos p) {
        return !PlacedBlocks.get(sl).placed(p) && !LentBlocks.get(sl).lent(p);
    }

    /** A shiver along a puppet's string as it takes a blow for the knot (the cord itself is the client's): a puff about its middle. */
    private static void shiver(ServerLevel sl, DepartmentHead h, Facsimile f) {
        Vec3 from = new Vec3(h.getX(), h.getY() + 0.3, h.getZ());
        Vec3 to = new Vec3(f.getX(), f.getY() + f.getBbHeight(), f.getZ());
        Vec3 mid = from.lerp(to, 0.5), d = to.subtract(from);
        sl.sendParticles(STRING, mid.x, mid.y, mid.z, 8, Math.abs(d.x) * 0.25, Math.abs(d.y) * 0.25, Math.abs(d.z) * 0.25, 0);
    }

    private static void cutParticles(ServerLevel sl, Facsimile f) {
        sl.sendParticles(CUT, f.getX(), f.getY() + f.getBbHeight(), f.getZ(), 10, 0.2, 0.4, 0.2, 0);
    }

    /** The players in its atrium. */
    private static List<Player> inRoom(DepartmentHead h, ServerLevel sl) {
        int[] a = h.arena();
        AABB box = a == null ? h.getBoundingBox().inflate(16) : new AABB(a[0], a[1], a[2], a[3] + 1, a[4] + 1, a[5] + 1);
        List<Player> out = new ArrayList<>();
        for (Player p : sl.getEntitiesOfClass(Player.class, box)) if (!p.isCreative() && !p.isSpectator()) out.add(p);
        return out;
    }

    /** Says something over the PA to everyone in the atrium, with its cue. */
    private static void announce(DepartmentHead h, ServerLevel sl, Component line, String cue) {
        for (Player p : inRoom(h, sl)) p.displayClientMessage(line, true);
        Tells.cue(h, cue);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double flat(Vec3 v) {
        return Math.sqrt(v.x * v.x + v.z * v.z);
    }
}
