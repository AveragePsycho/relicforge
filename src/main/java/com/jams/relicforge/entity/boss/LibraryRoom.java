package com.jams.relicforge.entity.boss;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.backrooms.BackroomsVariantBlock;
import com.jams.relicforge.backrooms.LibraryNoise;
import com.jams.relicforge.bearer.BearerService;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.BossSheet.LibraryMoves;
import com.jams.relicforge.core.backrooms.boss.Hearing;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Archivist's room moves in the Library's reading hall (rf291, design 3.8). It is nearly blind and hunts by sound
 * (core.backrooms.boss.Hearing, backrooms.LibraryNoise): it only takes as its quarry a player it hears (or bumps into),
 * goes for the loudest, lets go of one who goes quiet and walks to where it last heard them. Its moves: Shush (its
 * signature: a long hiss, then a cone that Silences; its next blow on someone it shushed lands harder), Card Fan,
 * Avalanche (a bookcase pulled down in a line across the floor, lent), Overdue (a fine that grows each second until you
 * hit it) and Rewrite (it reads you and casts the last relic you cast back at you, weaker). Its stages take the
 * bookcases, the reading lamps, then the reading tables' drawers (the card catalogue).
 *
 * <p>Saved in its roomData: the fines running and whom it has shushed (so a reload neither drops nor repeats them).
 * Everything else is transient: the cards in flight end, and what it lends the room goes back by itself.
 */
public final class LibraryRoom implements RoomMoves {
    private static final DustParticleOptions PAPER = new DustParticleOptions(new Vector3f(0.95f, 0.93f, 0.86f), 0.9f);
    private static final DustParticleOptions HUSH = new DustParticleOptions(new Vector3f(0.75f, 0.85f, 0.95f), 1.2f);
    private static final DustParticleOptions INK = new DustParticleOptions(new Vector3f(0.55f, 0.08f, 0.1f), 1.1f);
    private static final DustParticleOptions LAMP = new DustParticleOptions(new Vector3f(0.35f, 0.85f, 0.45f), 1.0f);
    private static final DustParticleOptions WARNING = new DustParticleOptions(new Vector3f(0.55f, 0.38f, 0.2f), 1.2f);

    /** How far it listens for players beyond its arena's walls. */
    static final double LISTEN = 40;
    /** Shush: a long hiss, then a cone this long and this wide (half-angle, degrees); Silenced this long; the blow after, this much harder. */
    static final int SHUSH_TELL = 40, SILENCE_TICKS = 40;
    static final double SHUSH_RANGE = 10, SHUSH_ANGLE = 35, SHUSHED_BLOW = 1.5;
    /** Card Fan: seven cards, this many degrees apart, this fast (blocks a tick) and long-lived; each a share of its blow. */
    static final int CARDS = 7, CARD_LIFE = 24, CARD_PIERCE = 1;
    static final double CARD_SPREAD = 10, CARD_SPEED = 1.4, CARD_SCALE = 0.35;
    /** Avalanche: the tell, the line's length, its half-width, the blow, how long the fallen shelves lie. */
    static final int AVALANCHE_TELL = 32, AVALANCHE_LIE = 160;
    static final double AVALANCHE_LENGTH = 12, AVALANCHE_HALF = 0.9, AVALANCHE_SCALE = 1.0, SHELF_REACH = 12;
    /** Overdue: the fine grows by this each second, to at most this, and runs out after this many seconds unpaid. */
    static final double FINE_STEP = 0.4, FINE_MOST = 3;
    static final int FINE_SECONDS = 10;
    /** rf291: how long a fine's (or a paid fine's) line holds the action bar before the noise bar comes back (ticks). */
    static final int SAID = 60;
    /** rf291: while some of its hall is unloaded, how long it waits before looking for its bookcases again (ticks). */
    static final int SHELVES_RETRY = 100;
    /** Rewrite: how much of its own casting power your relic comes back at. */
    static final double REWRITE_POWER = 0.6;
    /** Deliveries it won't read back: they'd move it, guard it or build for it rather than come at you. */
    static final Set<String> UNREADABLE = Set.of("self_only", "mobility", "blink", "dash", "conjured", "summon", "rite_cast", "realm",
            "construct", "turret", "toggle", "channel");

    /** An index card in flight. */
    private static final class Card {
        Vec3 pos, vel;
        int age, pierced;
        final Set<Integer> hit = new HashSet<>();

        Card(Vec3 pos, Vec3 vel) {
            this.pos = pos;
            this.vel = vel;
        }
    }

    /** What each Archivist has going (not saved: see the class note). */
    private static final class State {
        int tell;
        @Nullable
        Vec3 heard, aim;
        @Nullable
        BlockPos shelf;
        @Nullable
        Vec3 lineFrom, lineTo;
        @Nullable
        RelicGenome rewrite;
        @Nullable
        UUID quarry;
        final List<Card> cards = new ArrayList<>();
        @Nullable
        List<BlockPos> shelves;
        /** rf291: the bookcases found while some of the hall was unloaded, and when (looked for again after SHELVES_RETRY). */
        @Nullable
        List<BlockPos> partShelves;
        long partAt;
        /** rf291: when each player last had a fine's line on their action bar (the noise bar waits SAID after). */
        final Map<UUID, Long> said = new HashMap<>();
    }

    /** rf291: Avalanche's falling case is struck with its mobAttack too, and isn't its blow (see {@link #ownBlow}). */
    private static boolean bringingDown;

    private final Map<DepartmentHead, State> states = new WeakHashMap<>();

    private State state(DepartmentHead h) {
        return states.computeIfAbsent(h, k -> new State());
    }

    // --- the room ---------------------------------------------------------------------------------

    @Override
    public boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        return switch (BossSheet.id(part)) {
            case "bookcase_torso", "fallen_shelves" -> b == ModBlocks.LIBRARY_BOOKSHELF.get();
            case "reading_lamps" -> b == ModBlocks.READING_LAMP.get() || b == ModBlocks.PENDANT_LAMP.get();
            // The card catalogue: the reading tables, their drawers and their chairs.
            case "card_catalogue", "date_stamp" -> b == ModBlocks.OFFICE_DESK.get() || b == ModBlocks.OFFICE_CHAIR.get();
            default -> false;
        };
    }

    /**
     * What's left where a stage took something: a wall's bookcase leaves its bare oak panelling (never a hole into the
     * next room), a free-standing stack is gone (the aisle opens up), a pendant leaves the coffer it hung from, a lamp
     * or a table nothing.
     */
    @Override
    public BlockState stripped(ServerLevel sl, BlockPos pos, BlockState was) {
        Block b = was.getBlock();
        if (b == ModBlocks.PENDANT_LAMP.get()) return ModBlocks.LIBRARY_WALL.get().defaultBlockState().setValue(BackroomsVariantBlock.VARIANT, 2);
        if (b != ModBlocks.LIBRARY_BOOKSHELF.get()) return Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos p = pos.mutable();
        for (int i = 0; i < 6; i++) {
            p.move(0, 1, 0);
            BlockState s = sl.getBlockState(p);
            if (s.getBlock() == ModBlocks.LIBRARY_BOOKSHELF.get()) continue;
            return s.isAir() ? Blocks.AIR.defaultBlockState() : ModBlocks.LIBRARY_WALL.get().defaultBlockState();
        }
        return ModBlocks.LIBRARY_WALL.get().defaultBlockState();
    }

    @Override
    public void onStage(DepartmentHead h, ServerLevel sl, int stage) {
        State st = states.get(h);
        if (st != null) st.shelves = st.partShelves = null;   // a stage took bookcases
    }

    @Override
    public void gone(DepartmentHead h, ServerLevel sl) {
        State st = states.remove(h);
        if (st != null) st.cards.clear();
    }

    // --- hearing ----------------------------------------------------------------------------------

    /** Players only when it hears them (or bumps into them); anything else that comes at it, only close by. */
    @Override
    public boolean senses(DepartmentHead h, LivingEntity e) {
        double d = h.distanceTo(e);
        if (!(e instanceof Player p)) return d <= 8;
        if (p.isCreative() || p.isSpectator()) return false;
        return Hearing.hears(LibraryNoise.meter(p), d, e == h.getTarget());
    }

    @Override
    public void tick(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        tickCards(h, sl, st);
        if (h.tickCount % 20 == 0) tickFines(h, sl, st);
        if (!h.isAlive()) return;
        listen(h, sl, st);
        // Books fall out of it as it moves.
        if (h.tickCount % 6 == 0 && h.getDeltaMovement().horizontalDistanceSqr() > 0.002) {
            ItemParticleOption book = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.BOOK));
            sl.sendParticles(book, h.getX(), h.getY(0.45), h.getZ(), 1, h.getBbWidth() * 0.3, 0.2, h.getBbWidth() * 0.3, 0.05);
            if (h.getRandom().nextInt(4) == 0) sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 0.6f, 0.7f);
        }
    }

    /**
     * Twice a second it listens: the loudest player it hears becomes its quarry (it switches only to one much louder); the
     * one it was hunting, gone quiet, is let go, and it walks to where it last heard them. Everyone in the hall sees their
     * own noise as a row of bars.
     */
    private void listen(DepartmentHead h, ServerLevel sl, State st) {
        LivingEntity target = h.getTarget();
        if (target instanceof Player tp && !senses(h, tp)) {
            st.heard = tp.position();
            h.setTarget(null);
            target = null;
            sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.0f, 0.6f);
        }
        if (h.tickCount % 10 != 0) return;
        int[] a = h.arena();
        AABB box = a != null ? new AABB(a[0], a[1], a[2], a[3] + 1, a[4] + 1, a[5] + 1).inflate(4) : h.getBoundingBox().inflate(LISTEN);
        Player loudest = null;
        double best = 0;
        for (Player p : sl.getEntitiesOfClass(Player.class, box.minmax(h.getBoundingBox().inflate(LISTEN)))) {
            if (p.isCreative() || p.isSpectator() || h.spares(p)) continue;
            double d = h.distanceTo(p), m = LibraryNoise.meter(p);
            boolean heard = Hearing.hears(m, d, p == target);
            if (p instanceof ServerPlayer sp && box.contains(p.position()) && !h.emerging() && !saying(sl, st, sp)) noiseBar(sp, m, heard);
            if (!heard) continue;
            double loud = Hearing.loudness(m, d) + (d <= Hearing.TOUCH ? 10 : 0);
            if (loud > best) {
                best = loud;
                loudest = p;
            }
        }
        if (loudest != null && loudest != target) {
            double now = target instanceof Player tp ? Hearing.loudness(LibraryNoise.meter(tp), h.distanceTo(tp)) : 0;
            if (target == null || best > now * 1.5) {
                h.setTarget(loudest);
                st.heard = null;
                // Its lamp flares and it turns its head to the sound.
                sl.sendParticles(LAMP, h.getX(), h.getY() + h.getBbHeight(), h.getZ(), 10, 0.3, 0.2, 0.3, 0);
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 1.4f, 0.5f);
            }
        }
        if (h.getTarget() == null && st.heard != null) {
            if (st.heard.distanceToSqr(h.position()) < 4) st.heard = null;
            else h.getNavigation().moveTo(st.heard.x, st.heard.y, st.heard.z, 0.8);
        }
    }

    /** rf291: a fine's line went up on {@code p}'s action bar just now: the noise bar leaves it there a while. */
    private static void said(ServerLevel sl, State st, Player p) {
        if (st.said.size() > 64) st.said.values().removeIf(t -> sl.getGameTime() - t > SAID);
        st.said.put(p.getUUID(), sl.getGameTime());
    }

    private static boolean saying(ServerLevel sl, State st, Player p) {
        Long at = st.said.get(p.getUUID());
        return at != null && sl.getGameTime() - at < SAID;
    }

    /** A player's own noise, on their screen while they're in its hall: grey while it can't hear them, red once it can. */
    private static void noiseBar(ServerPlayer p, double meter, boolean heard) {
        int n = Hearing.bars(meter, 10);
        if (n == 0 && !heard) return;
        Component bars = Component.literal("|".repeat(n)).withStyle(heard ? ChatFormatting.RED : ChatFormatting.GRAY)
                .append(Component.literal("|".repeat(10 - n)).withStyle(ChatFormatting.DARK_GRAY));
        p.displayClientMessage(Component.translatable("message.relicforge.library.noise", bars), true);
    }

    // --- moves ------------------------------------------------------------------------------------

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        double d = h.distanceTo(target);
        if (!(h.level() instanceof ServerLevel sl)) return false;
        return switch (move) {
            case LibraryMoves.SHUSH -> d <= SHUSH_RANGE - 1;
            case LibraryMoves.CARD_FAN -> d <= 20 && h.hasLineOfSight(target);
            case LibraryMoves.AVALANCHE -> d <= 20 && shelfNear(h, sl, target) != null;
            case LibraryMoves.OVERDUE -> d <= 16 && target instanceof Player p && !fines(h).contains(p.getStringUUID());
            case LibraryMoves.REWRITE -> d <= 24 && target instanceof Player p && rewritable(LibraryNoise.lastCast(p)) && canCast(h);
            default -> d <= 24;
        };
    }

    @Override
    public int tellTicks(String move) {
        return switch (move) {
            case LibraryMoves.SHUSH -> SHUSH_TELL;
            case LibraryMoves.AVALANCHE -> AVALANCHE_TELL;
            case LibraryMoves.REWRITE -> 30;
            case LibraryMoves.OVERDUE -> 24;
            default -> 20;
        };
    }

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        st.tell = 0;
        LivingEntity target = h.getTarget();
        st.quarry = target == null ? null : target.getUUID();
        switch (move) {
            case LibraryMoves.SHUSH -> {
                // The cone is set now, toward where its quarry was: step out of it while it hisses.
                st.aim = target == null ? h.getLookAngle() : flat(target.position().subtract(h.position()));
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.CAT_HISS, SoundSource.HOSTILE, 2.0f, 0.5f);
            }
            case LibraryMoves.CARD_FAN -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.HOSTILE, 2.0f, 0.6f);
            case LibraryMoves.AVALANCHE -> {
                st.shelf = target == null ? null : shelfNear(h, sl, target);
                st.lineFrom = st.lineTo = null;
                if (st.shelf != null && target != null) {
                    Vec3 from = Vec3.atBottomCenterOf(st.shelf);
                    Vec3 dir = flat(target.position().subtract(from));
                    st.lineFrom = from.add(dir.scale(0.8));
                    st.lineTo = from.add(dir.scale(AVALANCHE_LENGTH));
                }
            }
            case LibraryMoves.OVERDUE -> {}
            case LibraryMoves.REWRITE -> {
                st.rewrite = target instanceof Player p ? LibraryNoise.lastCast(p) : null;
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2.0f, 0.8f);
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
        Vec3 mouth = h.position().add(0, h.getBbHeight() * 0.85, 0);
        switch (move) {
            case LibraryMoves.SHUSH -> {
                // A long hiss; breath curling out along the cone, its edges drawn on the floor.
                if (st.tell % 10 == 0) sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.CAT_HISS, SoundSource.HOSTILE, 1.6f, 0.45f);
                if (st.aim != null && h.tickCount % 3 == 0) cone(sl, h.position(), st.aim, SHUSH_RANGE, SHUSH_ANGLE, HUSH);
                if (st.aim != null) sl.sendParticles(ParticleTypes.CLOUD, mouth.x + st.aim.x, mouth.y, mouth.z + st.aim.z, 0,
                        st.aim.x, -0.05, st.aim.z, 0.25);
            }
            case LibraryMoves.CARD_FAN -> {
                // Drawers sliding open: pale cards riffling at its chest.
                if (st.tell % 5 == 0) sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.HOSTILE, 1.4f, 1.4f);
                if (h.tickCount % 2 == 0) sl.sendParticles(PAPER, h.getX(), h.getY(0.55), h.getZ(), 4, h.getBbWidth() * 0.35, 0.3, h.getBbWidth() * 0.35, 0);
            }
            case LibraryMoves.AVALANCHE -> {
                // The shelf creaks and sheds dust; the strip it'll fall across is marked on the floor.
                if (st.shelf != null && st.tell % 8 == 1) {
                    sl.playSound(null, st.shelf, SoundEvents.WOOD_BREAK, SoundSource.HOSTILE, 1.4f, 0.5f);
                    BlockParticleOption dust = new BlockParticleOption(ParticleTypes.FALLING_DUST, ModBlocks.LIBRARY_BOOKSHELF.get().defaultBlockState());
                    sl.sendParticles(dust, st.shelf.getX() + 0.5, st.shelf.getY() + 3, st.shelf.getZ() + 0.5, 8, 0.4, 0.8, 0.4, 0);
                }
                if (st.lineFrom != null && st.lineTo != null && h.tickCount % 3 == 0) strip(sl, st.lineFrom, st.lineTo, WARNING);
            }
            case LibraryMoves.OVERDUE -> {
                // A stamp thuds, twice; ink on whoever it's stamping.
                if (st.tell % 10 == 4) sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.5f, 1.8f);
                if (target != null && h.tickCount % 3 == 0) sl.sendParticles(INK, target.getX(), target.getY() + target.getBbHeight() + 0.3, target.getZ(), 3, 0.2, 0.1, 0.2, 0);
            }
            case LibraryMoves.REWRITE -> {
                // It opens its book and reads you: glyphs stream off you into its pages.
                if (st.tell % 8 == 0) sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.6f, 0.9f);
                if (target != null) {
                    Vec3 from = target.position().add(0, target.getBbHeight() * 0.6, 0);
                    Vec3 v = mouth.subtract(from);
                    sl.sendParticles(ParticleTypes.ENCHANT, from.x, from.y, from.z, 0, v.x, v.y, v.z, 1.0);
                    sl.sendParticles(ParticleTypes.ENCHANT, from.x, from.y, from.z, 3, 0.3, 0.4, 0.3, 0.5);
                }
            }
            default -> {}
        }
    }

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        State st = state(h);
        switch (move) {
            case LibraryMoves.SHUSH -> shush(h, sl, st);
            case LibraryMoves.CARD_FAN -> cardFan(h, sl, st, target);
            case LibraryMoves.AVALANCHE -> avalanche(h, sl, st);
            case LibraryMoves.OVERDUE -> overdue(h, sl, st, target);
            case LibraryMoves.REWRITE -> rewrite(h, sl, st, target);
            default -> {}
        }
    }

    /** Everyone in the cone is Silenced 2 s (no relic answers), and marked for a harder blow from it. */
    private static void shush(DepartmentHead h, ServerLevel sl, State st) {
        Vec3 aim = st.aim;
        st.aim = null;
        if (aim == null) return;
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.CAT_HISS, SoundSource.HOSTILE, 2.5f, 0.35f);
        cone(sl, h.position(), aim, SHUSH_RANGE, SHUSH_ANGLE, HUSH);
        ListTag shushed = h.roomData().getList("Shushed", Tag.TAG_STRING);
        for (Player p : sl.getEntitiesOfClass(Player.class, h.getBoundingBox().inflate(SHUSH_RANGE))) {
            if (p.isCreative() || p.isSpectator() || h.spares(p)) continue;
            Vec3 to = p.position().subtract(h.position());
            double d = Math.sqrt(to.x * to.x + to.z * to.z);
            if (d > SHUSH_RANGE + h.getBbWidth() * 0.5 || Math.abs(to.y) > 4) continue;
            if (d > 1 && Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, flat(to).dot(aim))))) > SHUSH_ANGLE) continue;
            p.addEffect(new MobEffectInstance(ModEffects.SILENCED.get(), SILENCE_TICKS, 0), h);
            sl.sendParticles(HUSH, p.getX(), p.getY() + p.getBbHeight() + 0.4, p.getZ(), 10, 0.25, 0.1, 0.25, 0);
            StringTag id = StringTag.valueOf(p.getStringUUID());
            if (!shushed.contains(id)) shushed.add(id);
        }
        h.roomData().put("Shushed", shushed);
    }

    /**
     * rf291: whether this hurt is its own blow, the swing of its arms (a mob's melee, struck by itself): not a fine, a
     * card, a falling case or a relic it read back at you. Only that spends and lands Shush's mark.
     */
    public static boolean ownBlow(DepartmentHead h, DamageSource source) {
        return !bringingDown && source.getDirectEntity() == h && source.is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK);
    }

    /**
     * Its blow on someone it has shushed, while they're still Silenced, lands harder (once: the mark is spent). Called by
     * LibraryNoise on each of its own blows ({@link #ownBlow}).
     */
    public static float blow(DepartmentHead h, ServerLevel sl, LivingEntity victim, float amount) {
        ListTag shushed = h.roomData().getList("Shushed", Tag.TAG_STRING);
        StringTag id = StringTag.valueOf(victim.getStringUUID());
        if (!shushed.contains(id)) return amount;
        shushed.remove(id);
        h.roomData().put("Shushed", shushed);
        if (!victim.hasEffect(ModEffects.SILENCED.get())) return amount;
        sl.sendParticles(HUSH, victim.getX(), victim.getY(0.6), victim.getZ(), 16, 0.3, 0.4, 0.3, 0.05);
        sl.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 1.6f, 0.4f);
        return (float) (amount * SHUSHED_BLOW);
    }

    /** Seven cards flicked out in a fan at its quarry, each through one creature and into the next. */
    private static void cardFan(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        Vec3 from = h.position().add(0, h.getBbHeight() * 0.5, 0);
        Vec3 to = target.position().add(0, target.getBbHeight() * 0.55, 0).subtract(from);
        if (to.lengthSqr() < 1e-6) return;
        double yaw = Math.atan2(to.z, to.x), pitch = Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z));
        for (int i = 0; i < CARDS; i++) {
            double y = yaw + Math.toRadians((i - (CARDS - 1) / 2.0) * CARD_SPREAD);
            Vec3 v = new Vec3(Math.cos(y) * Math.cos(pitch), Math.sin(pitch), Math.sin(y) * Math.cos(pitch)).scale(CARD_SPEED);
            st.cards.add(new Card(from.add(v.normalize().scale(h.getBbWidth() * 0.5)), v));
        }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2.0f, 1.8f);
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.4f, 1.6f);
    }

    private static void tickCards(DepartmentHead h, ServerLevel sl, State st) {
        if (st.cards.isEmpty()) return;
        float damage = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * CARD_SCALE);
        for (var it = st.cards.iterator(); it.hasNext(); ) {
            Card c = it.next();
            boolean done = ++c.age > CARD_LIFE || !h.isAlive();
            for (int sub = 0; sub < 3 && !done; sub++) {
                c.pos = c.pos.add(c.vel.scale(1 / 3.0));
                BlockPos at = BlockPos.containing(c.pos);
                if (!sl.isLoaded(at) || !sl.getBlockState(at).getCollisionShape(sl, at).isEmpty()) {
                    sl.sendParticles(PAPER, c.pos.x, c.pos.y, c.pos.z, 4, 0.1, 0.1, 0.1, 0.02);
                    done = true;
                    break;
                }
                for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(c.pos, c.pos).inflate(0.3))) {
                    if (h.spares(e) || c.hit.contains(e.getId()) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
                    c.hit.add(e.getId());
                    e.hurt(sl.damageSources().mobProjectile(h, h), damage);
                    sl.sendParticles(PAPER, c.pos.x, c.pos.y, c.pos.z, 6, 0.15, 0.15, 0.15, 0.05);
                    if (++c.pierced > CARD_PIERCE) {
                        done = true;
                        break;
                    }
                }
            }
            if (done) it.remove();
            else sl.sendParticles(PAPER, c.pos.x, c.pos.y, c.pos.z, 2, 0.02, 0.02, 0.02, 0);
        }
    }

    /**
     * The shelf it chose comes down in a line across the floor: what's in the strip is struck and slowed, and the fallen
     * case lies there a while, one block high, lent (never where anyone stands, so it buries nobody), while its place in
     * the wall stands bare.
     */
    private static void avalanche(DepartmentHead h, ServerLevel sl, State st) {
        BlockPos shelf = st.shelf;
        Vec3 from = st.lineFrom, to = st.lineTo;
        st.shelf = null;
        st.lineFrom = st.lineTo = null;
        if (shelf == null || from == null || to == null) return;
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + AVALANCHE_LIE;
        // Its place stands bare: the shelf's books (the whole stack) out of the wall.
        BlockPos.MutableBlockPos p = shelf.mutable();
        BlockState bare = ModBlocks.LIBRARY_WALL.get().defaultBlockState();
        for (int i = 0; i < 5 && sl.getBlockState(p).getBlock() == ModBlocks.LIBRARY_BOOKSHELF.get(); i++, p.move(0, 1, 0)) {
            if (!lent.lent(p)) lent.lendQuietly(sl, p.immutable(), bare, due);
        }
        sl.playSound(null, shelf, SoundEvents.WOOD_BREAK, SoundSource.HOSTILE, 2.0f, 0.4f);
        sl.playSound(null, shelf, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.4f, 0.6f);
        float damage = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * AVALANCHE_SCALE);
        double y = from.y;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(AVALANCHE_HALF + 1, 3, AVALANCHE_HALF + 1))) {
            if (h.spares(e) || e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) continue;
            if (e.getY() > y + 2.5 || e.getY() + e.getBbHeight() < y - 0.5) continue;
            if (toSegment(e.position(), from, to) > AVALANCHE_HALF + e.getBbWidth() * 0.5) continue;
            boolean hit;
            bringingDown = true;
            try {
                hit = e.hurt(sl.damageSources().mobAttack(h), damage);
            } finally {
                bringingDown = false;
            }
            if (hit) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1), h);
        }
        // The case lies along the strip where the floor is open, until the wall's own stops it.
        BlockState fallen = ModBlocks.LIBRARY_BOOKSHELF.get().defaultBlockState().setValue(BackroomsVariantBlock.VARIANT, 2);
        BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, fallen);
        Vec3 dir = to.subtract(from).normalize();
        BlockPos last = null;
        for (double t = 0; t <= from.distanceTo(to); t += 0.5) {
            Vec3 q = from.add(dir.scale(t));
            BlockPos at = BlockPos.containing(q);
            if (at.equals(last)) continue;
            last = at;
            BlockState s = sl.getBlockState(at);
            if (!s.isAir()) {
                if (!s.getCollisionShape(sl, at).isEmpty()) break;
                continue;
            }
            if (!sl.getBlockState(at.below()).isFaceSturdy(sl, at.below(), net.minecraft.core.Direction.UP) || lent.lent(at)) continue;
            if (!sl.getEntitiesOfClass(LivingEntity.class, new AABB(at)).isEmpty()) continue;
            lent.lendQuietly(sl, at, fallen, due);
            sl.sendParticles(bits, q.x, q.y + 0.5, q.z, 6, 0.3, 0.3, 0.3, 0.05);
        }
        for (double t = 0; t <= from.distanceTo(to); t += 1.5) {
            Vec3 q = from.add(dir.scale(t));
            sl.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.BOOK)), q.x, q.y + 1, q.z, 3, 0.4, 0.4, 0.4, 0.1);
        }
    }

    /** The bookcase nearest its quarry (within reach of them, on their floor): a bookcase with open floor in front of it. */
    @Nullable
    private BlockPos shelfNear(DepartmentHead h, ServerLevel sl, LivingEntity target) {
        BlockPos best = null;
        double bestD = SHELF_REACH * SHELF_REACH;
        int feet = (int) Math.floor(target.getY() + 0.01);
        for (BlockPos p : shelves(h, sl)) {
            if (Math.abs(p.getY() - feet) > 0 || sl.getBlockState(p).getBlock() != ModBlocks.LIBRARY_BOOKSHELF.get()) continue;
            double dx = p.getX() + 0.5 - target.getX(), dz = p.getZ() + 0.5 - target.getZ(), d = dx * dx + dz * dz;
            if (d < 4 || d >= bestD) continue;
            Vec3 dir = flat(target.position().subtract(Vec3.atBottomCenterOf(p)));
            BlockPos front = BlockPos.containing(Vec3.atBottomCenterOf(p).add(dir.scale(1.0)));
            if (!sl.getBlockState(front).isAir()) continue;
            bestD = d;
            best = p;
        }
        return best;
    }

    /**
     * Every bookcase block standing on a floor in its arena, found once while the room is loaded and again after a stage.
     * rf291: while some of the hall is unloaded, what it found is kept and looked for again only every SHELVES_RETRY
     * ticks (not every call: the hall is big).
     */
    private List<BlockPos> shelves(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        if (st.shelves != null) return st.shelves;
        if (st.partShelves != null && sl.getGameTime() - st.partAt < SHELVES_RETRY) return st.partShelves;
        int[] a = h.arena();
        List<BlockPos> out = new ArrayList<>();
        if (a == null) return out;
        boolean whole = true;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = a[1] + 1; y <= a[4]; y++)
            for (int x = a[0]; x <= a[3]; x++)
                for (int z = a[2]; z <= a[5]; z++) {
                    p.set(x, y, z);
                    if (!sl.isLoaded(p)) {
                        whole = false;
                        continue;
                    }
                    if (sl.getBlockState(p).getBlock() == ModBlocks.LIBRARY_BOOKSHELF.get()
                            && sl.getBlockState(p.below()).getBlock() != ModBlocks.LIBRARY_BOOKSHELF.get()) out.add(p.immutable());
                }
        if (whole) {
            st.shelves = out;
            st.partShelves = null;
        } else {
            st.partShelves = out;
            st.partAt = sl.getGameTime();
        }
        return out;
    }

    // --- Overdue ----------------------------------------------------------------------------------

    /** Stamped: a fine starts on its quarry, Marked so everyone sees, and it grows each second until they hit it. */
    private static void overdue(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        if (!(target instanceof ServerPlayer p) || h.distanceTo(p) > 20 || p.isCreative() || p.isSpectator()) return;
        CompoundTag fines = h.roomData().getCompound("Fines");
        fines.putLong(p.getStringUUID(), sl.getGameTime());
        h.roomData().put("Fines", fines);
        p.addEffect(new MobEffectInstance(ModEffects.MARKED.get(), FINE_SECONDS * 20, 0), h);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.8f, 1.6f);
        sl.sendParticles(INK, p.getX(), p.getY() + p.getBbHeight() + 0.4, p.getZ(), 14, 0.3, 0.1, 0.3, 0);
        p.displayClientMessage(Component.translatable("message.relicforge.library.overdue").withStyle(ChatFormatting.DARK_RED), true);
        said(sl, st, p);
    }

    private static Set<String> fines(DepartmentHead h) {
        return h.roomData().getCompound("Fines").getAllKeys();
    }

    /** Once a second each fine is charged, a little more than the last; it runs out unpaid after a while. */
    private static void tickFines(DepartmentHead h, ServerLevel sl, State st) {
        CompoundTag fines = h.roomData().getCompound("Fines");
        if (fines.isEmpty()) return;
        long now = sl.getGameTime();
        for (String id : new ArrayList<>(fines.getAllKeys())) {
            long secs = (now - fines.getLong(id)) / 20;
            Player p = null;
            try {
                p = sl.getPlayerByUUID(UUID.fromString(id));
            } catch (IllegalArgumentException ignored) {
                // not a player's
            }
            if (p == null || !p.isAlive() || !h.isAlive() || secs > FINE_SECONDS || secs < 0) {
                fines.remove(id);
                continue;
            }
            if (secs < 1) continue;
            float fine = (float) (Math.min(FINE_MOST, FINE_STEP * secs) * (1 + 0.15 * h.stage()));
            p.hurt(sl.damageSources().indirectMagic(h, h), fine);
            sl.sendParticles(INK, p.getX(), p.getY() + p.getBbHeight() + 0.3, p.getZ(), 4, 0.2, 0.1, 0.2, 0);
            if (p instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("message.relicforge.library.fine",
                        String.format(java.util.Locale.ROOT, "%.1f", fine)).withStyle(ChatFormatting.DARK_RED), true);
                said(sl, st, sp);
            }
        }
        h.roomData().put("Fines", fines);
    }

    /**
     * Hitting it pays your fine. rf291: and gives you away, however quietly and from however far you struck (directly,
     * by a projectile you loosed or by a relic you cast: whoever the hit is owed to): your meter jumps to past the line
     * at your distance (Hearing.givenAway), it turns to where the blow came from, and, with nobody else in hand, it
     * takes you as its quarry at once. Without this its hearing (senses) would keep it from ever answering a quiet
     * ranged attacker.
     */
    @Override
    public float hurt(DepartmentHead h, DamageSource source, float amount) {
        if (source.getEntity() instanceof ServerPlayer p && amount > 0 && h.level() instanceof ServerLevel sl
                && !p.isCreative() && !p.isSpectator() && !h.spares(p)) {
            State st = state(h);
            LibraryNoise.givenAway(p, Hearing.givenAway(h.distanceTo(p)));
            Vec3 from = source.getSourcePosition() != null ? source.getSourcePosition() : p.position();
            h.getLookControl().setLookAt(from.x, from.y, from.z, 30, 30);
            LivingEntity target = h.getTarget();
            if (target == null || !target.isAlive()) {
                st.heard = null;
                h.setTarget(p);
            } else if (target != p) {
                st.heard = p.position();
            }
        }
        if (source.getEntity() instanceof ServerPlayer p && amount > 0) {
            CompoundTag fines = h.roomData().getCompound("Fines");
            if (fines.contains(p.getStringUUID())) {
                fines.remove(p.getStringUUID());
                h.roomData().put("Fines", fines);
                p.removeEffect(ModEffects.MARKED.get());
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 0.6f);
                p.displayClientMessage(Component.translatable("message.relicforge.library.paid"), true);
                if (h.level() instanceof ServerLevel sl) said(sl, state(h), p);
            }
        }
        return amount;
    }

    // --- Rewrite ----------------------------------------------------------------------------------

    /** Whether it can read a relic back at you: one that's cast once and comes at something (not a move, a guard or a build). */
    static boolean rewritable(@Nullable RelicGenome g) {
        if (g == null || g.hasForm()) return false;
        // rf291: nor one no creature can work (a player's powers, resources it keeps none of: BearerRules.forPlayers;
        // its own level's provenance and any other it reads off you don't count against it).
        if (com.jams.relicforge.core.bearer.BearerRules.forPlayers(g, RelicContent.pool(), true)) return false;
        AxisEntry d = RelicContent.pool().get(AxisType.DELIVERY, g.delivery()).orElse(null);
        if (d == null || d.provides().stream().anyMatch(UNREADABLE::contains)) return false;
        return CastProfile.of(g, RelicContent.pool()).mode() == CastMode.INSTANT;
    }

    /** It casts the last relic its quarry cast back at them, its echo: at a share of its own casting power. */
    private static void rewrite(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        RelicGenome g = st.rewrite;
        st.rewrite = null;
        if (!rewritable(g) || h.distanceTo(target) > 28 || !canCast(h)) return;
        CastProfile profile = CastProfile.of(g, RelicContent.pool());
        CastContext ctx = CastContext.of(h, g, profile, h.castPower() * REWRITE_POWER, false, 0)
                .aimed(BearerService.aim(h, target, g, profile));
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.HOSTILE, 1.6f, 0.8f);
        sl.sendParticles(ParticleTypes.ENCHANT, h.getX(), h.getY(0.7), h.getZ(), 30, 0.5, 0.6, 0.5, 0.8);
        EffectRunner.fire(ctx);
    }

    /** rf291: as a bearer, it casts nothing in a null zone or while Silenced (BearerService.options). */
    private static boolean canCast(DepartmentHead h) {
        return !com.jams.relicforge.effect.NullZones.nullified(h) && !com.jams.relicforge.effect.NullZones.silenced(h);
    }

    // --- helpers ----------------------------------------------------------------------------------

    /** A cone's two edges and its far arc drawn just above the floor. */
    private static void cone(ServerLevel sl, Vec3 at, Vec3 aim, double range, double angle, DustParticleOptions dust) {
        double yaw = Math.atan2(aim.z, aim.x);
        for (int side = -1; side <= 1; side += 2) {
            double a = yaw + Math.toRadians(angle) * side;
            for (double r = 1; r <= range; r += 1) sl.sendParticles(dust, at.x + Math.cos(a) * r, at.y + 0.15, at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
        int n = (int) (range * angle / 15);
        for (int i = 0; i <= n; i++) {
            double a = yaw + Math.toRadians(-angle + 2 * angle * i / n);
            sl.sendParticles(dust, at.x + Math.cos(a) * range, at.y + 0.15, at.z + Math.sin(a) * range, 1, 0, 0, 0, 0);
        }
    }

    /** A strip's two long edges drawn on the floor. */
    private static void strip(ServerLevel sl, Vec3 from, Vec3 to, DustParticleOptions dust) {
        Vec3 dir = to.subtract(from).normalize(), side = new Vec3(-dir.z, 0, dir.x).scale(AVALANCHE_HALF);
        for (double t = 0; t <= from.distanceTo(to); t += 0.8) {
            Vec3 q = from.add(dir.scale(t));
            sl.sendParticles(dust, q.x + side.x, q.y + 0.1, q.z + side.z, 1, 0, 0, 0, 0);
            sl.sendParticles(dust, q.x - side.x, q.y + 0.1, q.z - side.z, 1, 0, 0, 0, 0);
        }
    }

    /** Flat distance from a point to a segment. */
    private static double toSegment(Vec3 p, Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dz = b.z - a.z, len = dx * dx + dz * dz;
        double t = len < 1e-6 ? 0 : Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.z - a.z) * dz) / len));
        double x = a.x + dx * t - p.x, z = a.z + dz * t - p.z;
        return Math.sqrt(x * x + z * z);
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : f.normalize();
    }
}
