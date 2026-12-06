package com.jams.relicforge.blight.annex;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.Crucibles;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightSealBlock;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.annex.Attention;
import com.jams.relicforge.entity.BlightSovereign;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Annex's sites (part 5, project file blight/blight-annex-design.md section 4; step 4b): one per district, raised
 * by {@link AnnexPlan#sites}. Each has a job (knots to break, or the Crown's lenses) and most a boss; cleared, an exit
 * seal opens there and Attention takes a step (the Crown instead blinds the Mast Forest and slows Attention).
 * <ul>
 * <li><b>Printer Hall</b>: its printers (knots in the frame) print against you until they're broken; then the
 * <b>Print</b> rises, a Sovereign in the shape of something the world has printed.</li>
 * <li><b>Tank Breach</b>: break one valve and the tank is open; break the rest before it seals again. It drains, a
 * layer at a time, and what guarded it comes up out of it.</li>
 * <li><b>Crown</b>: climb the great Mast under its turrets and break its lenses.</li>
 * <li><b>Vault</b>: break its reliquaries unheard and it's yours; make noise and the cloister wakes a Warden.</li>
 * <li><b>Siphon Head</b>: down the bore to its knot, past what guards it.</li>
 * <li><b>Crucible</b>: down the Spire's seal to unmake a Hegemon.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AnnexSites {
    private AnnexSites() {}

    /** In a site's boss's or guard's persistent data: its region's cell and its site's place in the list. */
    static final String CELL = "relicforge_annex_site_cell", INDEX = "relicforge_annex_site";

    /** A Tank Breach's window to break its other valves after the first; how long each layer of ichor takes to drain. */
    static final int TANK_WINDOW = 90 * 20, DRAIN_LAYER = 10 * 20;
    /** How much noise near a Vault wakes it; how near noise must be to count. */
    static final double VAULT_HEARING = 1.2, VAULT_EARS = 8;
    /** A Printer Hall prints every this often while its printers stand, up to this many around it. */
    static final int PRINT_EVERY = 6 * 20, PRINT_CAP = 8;

    /** What a site is doing (saved with its region). */
    public static final class State {
        static final int DORMANT = 0, ACTIVE = 1, DRAINING = 2, BOSS = 3, CLEARED = 4;
        int stage = DORMANT;
        UUID boss;
        final Set<UUID> pack = new LinkedHashSet<>();
        long until;
        int drained;
        double heard;
        boolean woken, guarded;
        int crucible = -1;
        long printAt;
        /** Cleared, its exit seal still to be set (its chunk wasn't loaded then). */
        boolean seal;
        /** Cleared, its prize (and, a main site, its keys) still to drop at its exit (step 7: its chunk wasn't loaded). */
        boolean prize;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Stage", stage);
            if (boss != null) t.putUUID("Boss", boss);
            ListTag p = new ListTag();
            for (UUID u : pack) p.add(StringTag.valueOf(u.toString()));
            t.put("Pack", p);
            t.putLong("Until", until);
            t.putInt("Drained", drained);
            t.putDouble("Heard", heard);
            t.putBoolean("Woken", woken);
            t.putBoolean("Guarded", guarded);
            t.putInt("Crucible", crucible);
            t.putBoolean("Seal", seal);
            t.putBoolean("Prize", prize);
            return t;
        }

        static State load(CompoundTag t) {
            State s = new State();
            s.stage = t.getInt("Stage");
            if (t.hasUUID("Boss")) s.boss = t.getUUID("Boss");
            for (Tag u : t.getList("Pack", Tag.TAG_STRING)) {
                try {
                    s.pack.add(UUID.fromString(u.getAsString()));
                } catch (IllegalArgumentException ignored) {
                }
            }
            s.until = t.getLong("Until");
            s.drained = t.getInt("Drained");
            s.heard = t.getDouble("Heard");
            s.woken = t.getBoolean("Woken");
            s.guarded = t.getBoolean("Guarded");
            s.crucible = t.contains("Crucible") ? t.getInt("Crucible") : -1;
            s.seal = t.getBoolean("Seal");
            s.prize = t.getBoolean("Prize");
            return s;
        }

        public boolean cleared() {
            return stage == CLEARED;
        }
    }

    static State state(Breaches.Region r, int i) {
        return r.sites.computeIfAbsent(i, k -> new State());
    }

    /** A Siphon Head's way down into the Underbelly (step 6): a seal in its comb floor, beside where its knot stood. */
    public static BlockPos mouth(int[] c, AnnexPlan.Site s) {
        return at(c, s.exit()).offset(0, 0, -2);
    }

    private static BlockPos at(int[] c, int[] p) {
        return new BlockPos(c[0] + p[0], p[1], c[1] + p[2]);
    }

    /** How many of a site's objectives still stand; -1 if any of them isn't loaded (nothing is decided then). */
    static int left(ServerLevel annex, AnnexPlan.Site s, int[] c) {
        int n = 0;
        for (int[] o : s.objectives()) {
            BlockPos p = at(c, o);
            if (!annex.isLoaded(p)) return -1;
            BlockState b = annex.getBlockState(p);
            if (s.kind() == AnnexPlan.SiteKind.CROWN ? b.is(ModBlocks.BLIGHT_LENS.get()) : b.is(ModBlocks.BLIGHT_KNOT.get())) n++;
        }
        return n;
    }

    // --- once a second ------------------------------------------------------------------------------------------

    /** Once a second, for a region with players: every site anyone is near does its part. */
    static boolean second(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here, long now) {
        if (r.collapsed) return false;
        AnnexPlan plan = r.plan();
        int[] c = AnnexRegions.centre(r.cell);
        boolean dirty = false;
        List<AnnexPlan.Site> sites = plan.sites();
        for (int i = 0; i < sites.size(); i++) {
            AnnexPlan.Site s = sites.get(i);
            State st = state(r, i);
            if (st.stage == State.CLEARED) {
                if (st.seal && open(annex, at(c, s.exit()))) {
                    st.seal = false;
                    dirty = true;
                }
                if (st.prize && annex.isLoaded(at(c, s.exit()))) {
                    st.prize = false; // first, so a payout that fails partway isn't paid again every second
                    pay(annex, r, i, s, c);
                    dirty = true;
                }
                // A Siphon Head's way down into the Underbelly (step 6), once its ground is loaded.
                if (s.kind() == AnnexPlan.SiteKind.SIPHON_HEAD) com.jams.relicforge.blight.Underbelly.openMouth(annex, mouth(c, s));
                continue;
            }
            if (s.kind() == AnnexPlan.SiteKind.CRUCIBLE) continue;
            AnnexPlan.Yard y = s.yard();
            BlockPos mid = new BlockPos(c[0] + y.x(), y.floor(), c[1] + y.z());
            List<ServerPlayer> near = new ArrayList<>();
            for (ServerPlayer p : here) if (Math.hypot(p.getX() - mid.getX(), p.getZ() - mid.getZ()) <= s.radius() + 24) near.add(p);
            if (near.isEmpty() && st.stage == State.DORMANT) continue;
            int left = left(annex, s, c);
            if (left < 0) continue;
            if (st.stage == State.DORMANT) {
                st.stage = State.ACTIVE;
                dirty = true;
                for (ServerPlayer p : near) p.displayClientMessage(Component.translatable("annex.relicforge.site_near",
                        Component.translatable(s.kind().key())).withStyle(ChatFormatting.AQUA), true);
            }
            dirty |= switch (s.kind()) {
                case PRINTER_HALL -> printerHall(annex, r, i, s, st, c, near, left, now);
                case TANK_BREACH -> tankBreach(annex, r, i, s, st, c, here, left, now);
                case CROWN -> {
                    if (left > 0) yield false;
                    clear(annex, r, i, s, c);
                    yield true;
                }
                case VAULT -> vault(annex, r, i, s, st, c, left);
                case SIPHON_HEAD -> siphonHead(annex, r, i, s, st, c, here, left);
                case CRUCIBLE -> false;
            };
        }
        return dirty;
    }

    private static boolean printerHall(ServerLevel annex, Breaches.Region r, int i, AnnexPlan.Site s, State st, int[] c,
                                       List<ServerPlayer> near, int left, long now) {
        if (st.stage == State.BOSS) {
            if (st.boss != null) return false;
            clear(annex, r, i, s, c);
            return true;
        }
        if (left > 0) {
            // The yard never runs out until its printers die.
            if (near.isEmpty() || now < st.printAt) return false;
            st.printAt = now + PRINT_EVERY;
            BlockPos bed = at(c, s.boss());
            int around = annex.getEntitiesOfClass(Mob.class, new AABB(bed).inflate(s.radius() + 8, 12, s.radius() + 8),
                    m -> m.isAlive() && Blight.get(m) != null).size();
            if (around < PRINT_CAP) AnnexLife.print(annex, r, bed, s.kind().strain);
            return false;
        }
        // The printers are broken: what it was printing rises.
        String host = walker(annex, r.kinds, r.seed ^ i);
        BlightSovereign sov = sovereign(annex, r, i, s, c, host);
        if (sov == null) return false;
        st.boss = sov.getUUID();
        st.stage = State.BOSS;
        tell(annex, r, Component.translatable("annex.relicforge.print_rises", sov.getDisplayName()));
        return true;
    }

    private static boolean tankBreach(ServerLevel annex, Breaches.Region r, int i, AnnexPlan.Site s, State st, int[] c,
                                      List<ServerPlayer> here, int left, long now) {
        int total = s.objectives().size();
        if (st.stage == State.BOSS) {
            // Gone for good only when it's loaded and destroyed (an unloaded guard is still out there; deaths come
            // through onDeath).
            st.pack.removeIf(u -> annex.getEntity(u) instanceof Mob m && m.isRemoved() && m.getRemovalReason() != null
                    && m.getRemovalReason().shouldDestroy());
            if (!st.pack.isEmpty()) return false;
            clear(annex, r, i, s, c);
            return true;
        }
        if (st.stage == State.DRAINING) {
            int layer = (int) ((now - st.until) / DRAIN_LAYER);
            boolean changed = false;
            while (st.drained <= layer && st.drained < 3) {
                drain(annex, s, c, AnnexPlan.ICHOR_TOP - st.drained);
                st.drained++;
                changed = true;
            }
            if (st.drained >= 3 && layer >= 3) {
                // Drained: what guarded the tank comes up out of it, a Construct pack (step 4c) with prints at heel.
                BlockPos spot = at(c, s.boss());
                for (int k = 0; k < 4; k++) {
                    Mob m = k < 2 ? AnnexLife.construct(annex, r, spot, s.kind().strain) : null;
                    if (m == null) m = AnnexLife.print(annex, r, spot, s.kind().strain + 10);
                    if (m != null) guard(m, r, i, st);
                }
                st.stage = State.BOSS;
                tell(annex, r, Component.translatable("annex.relicforge.tank_drained"));
                changed = true;
            }
            return changed;
        }
        if (left == 0) {
            st.stage = State.DRAINING;
            st.until = now;
            st.drained = 0;
            annex.playSound(null, at(c, s.boss()), SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.BLOCKS, 4f, 0.5f);
            tell(annex, r, Component.translatable("annex.relicforge.tank_open"));
            return true;
        }
        if (left < total && st.until == 0) {
            st.until = now + TANK_WINDOW;
            tell(annex, r, Component.translatable("annex.relicforge.tank_valve", TANK_WINDOW / 20));
            return true;
        }
        if (st.until > 0 && now > st.until) {
            // Too slow: the valves grow back, and the Annex heard it all.
            BlockState knot = ModBlocks.BLIGHT_KNOT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, Aspect.ANNEX.ordinal());
            for (int[] o : s.objectives()) {
                BlockPos p = at(c, o);
                if (annex.getBlockState(p).canBeReplaced()) annex.setBlock(p, knot, 3);
            }
            st.until = 0;
            r.attention.noise(Attention.Noise.EXPLOSION);
            tell(annex, r, Component.translatable("annex.relicforge.tank_sealed"));
            return true;
        }
        return false;
    }

    /** One layer of a tank's ichor drains away. */
    private static void drain(ServerLevel annex, AnnexPlan.Site s, int[] c, int y) {
        AnnexPlan.Yard t = s.yard();
        int reach = s.radius();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                p.set(c[0] + t.x() + dx, y, c[1] + t.z() + dz);
                if (!annex.isLoaded(p) || !annex.getBlockState(p).is(ModBlocks.BLIGHT_RESIN.get())) continue;
                annex.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                if (((dx * 7 + dz * 13) & 15) == 0) SceneFx.play(annex, SceneVerb.DRIP, SceneLook.MILL_SPARK, new Vec3(p.getX() + 0.5, y + 0.6, p.getZ() + 0.5), 0.45f, 1); // was FALLING_LAVA
            }
        }
        annex.playSound(null, new BlockPos(c[0] + t.x(), y, c[1] + t.z()), SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 3f, 0.5f);
    }

    private static boolean vault(ServerLevel annex, Breaches.Region r, int i, AnnexPlan.Site s, State st, int[] c, int left) {
        if (!st.woken && st.heard >= VAULT_HEARING) {
            // Loud: the cloister wakes, and its Warden comes for you.
            BlightSovereign w = sovereign(annex, r, i, s, c, "minecraft:warden");
            st.woken = true;
            if (w != null) {
                st.boss = w.getUUID();
                tell(annex, r, Component.translatable("annex.relicforge.vault_woken"));
            }
            return true;
        }
        if (left > 0 || st.boss != null) return false;
        if (!st.woken) tell(annex, r, Component.translatable("annex.relicforge.vault_quiet"));
        clear(annex, r, i, s, c);
        return true;
    }

    private static boolean siphonHead(ServerLevel annex, Breaches.Region r, int i, AnnexPlan.Site s, State st, int[] c,
                                      List<ServerPlayer> here, int left) {
        BlockPos knot = at(c, s.objectives().get(0));
        if (!st.guarded) {
            for (ServerPlayer p : here) {
                if (p.blockPosition().distSqr(knot) > 12 * 12) continue;
                // At the bottom of the bore: what keeps the knot comes out of the walls, a Construct and prints.
                BlockPos spot = at(c, s.boss());
                for (int k = 0; k < 3; k++) {
                    Mob m = k == 0 ? AnnexLife.construct(annex, r, spot, s.kind().strain) : null;
                    if (m == null) m = AnnexLife.print(annex, r, spot, s.kind().strain + 10);
                    if (m != null) guard(m, r, i, st);
                }
                st.guarded = true;
                return true;
            }
        }
        if (left > 0) return false;
        clear(annex, r, i, s, c);
        return true;
    }

    // --- bosses and guards ----------------------------------------------------------------------------------------

    private static void guard(Mob m, Breaches.Region r, int i, State st) {
        m.setPersistenceRequired();
        m.getPersistentData().putInt(CELL, r.cell);
        m.getPersistentData().putInt(INDEX, i);
        st.pack.add(m.getUUID());
    }

    /** A Sovereign for a site: {@code host} it wears, at the region's strain and the site's. */
    private static BlightSovereign sovereign(ServerLevel annex, Breaches.Region r, int i, AnnexPlan.Site s, int[] c, String host) {
        BlightSovereign sov = ModEntities.BLIGHT_SOVEREIGN.get().create(annex);
        if (sov == null) return null;
        BlockPos home = at(c, s.boss());
        List<BlockPos> slots = new ArrayList<>();
        for (int[] q : s.slots()) slots.add(at(c, q));
        sov.moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, annex.getRandom().nextFloat() * 360, 0);
        int strain = r.strain() + r.attention.strain() + s.kind().strain + Sovereign.BONUS;
        sov.setup(host, strain, Aspect.ANNEX, Breaches.hive(r.cell), home, s.radius(), slots, r.kinds);
        sov.setPersistenceRequired();
        sov.getPersistentData().putInt(CELL, r.cell);
        sov.getPersistentData().putInt(INDEX, i);
        if (!annex.addFreshEntity(sov)) return null;
        sov.awaken();
        return sov;
    }

    /** A Print's host: one of the region's kinds that walks (not a flier, a swimmer or a giant), the same for the same seed. */
    private static String walker(ServerLevel annex, List<String> kinds, long seed) {
        List<String> walkers = new ArrayList<>();
        for (String k : new LinkedHashSet<>(kinds)) {
            Entity e = EntityType.byString(k).map(t -> t.create(annex)).orElse(null);
            if (e == null) continue;
            boolean ok = e instanceof Mob m && Blight.canTake(m) && !(m instanceof net.minecraft.world.entity.FlyingMob)
                    && !(m instanceof net.minecraft.world.entity.animal.FlyingAnimal) && !(m instanceof net.minecraft.world.entity.animal.WaterAnimal)
                    && m.getBbHeight() <= 4 && m.getBbHeight() >= 0.4;
            e.discard();
            if (ok) walkers.add(k);
        }
        if (walkers.isEmpty()) return "minecraft:zombie";
        return walkers.get((int) Math.floorMod(seed, walkers.size()));
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        if (!(event.getEntity().level() instanceof ServerLevel level) || !level.dimension().equals(Breaches.ANNEX)) return;
        CompoundTag d = event.getEntity().getPersistentData();
        if (!d.contains(INDEX)) return;
        Breaches b = Breaches.of(level.getServer());
        Breaches.Region r = b.region(d.getInt(CELL));
        if (r == null) return;
        State st = r.sites.get(d.getInt(INDEX));
        if (st == null) return;
        UUID u = event.getEntity().getUUID();
        if (u.equals(st.boss)) st.boss = null;
        st.pack.remove(u);
        b.setDirty();
    }

    // --- clearing ---------------------------------------------------------------------------------------------------

    /** A site is cleared: its exit seal opens, and the Annex takes note (or, a Crown, goes blind). */
    static void clear(ServerLevel annex, Breaches.Region r, int i, AnnexPlan.Site s, int[] c) {
        State st = state(r, i);
        if (st.stage == State.CLEARED) return;
        st.stage = State.CLEARED;
        dismiss(annex, st);
        if (s.kind() == AnnexPlan.SiteKind.CROWN) {
            r.blind = true;
            tell(annex, r, Component.translatable("annex.relicforge.crown_blind"));
        } else {
            r.attention.add(Attention.SITE_STEP);
            tell(annex, r, Component.translatable("annex.relicforge.site_cleared", Component.translatable(s.kind().key())));
        }
        // Its exit seal: now if it's loaded, else the next second someone is there (a Crucible won below). Sealed (a
        // key risk, step 5): it stays shut.
        if (r.has(com.jams.relicforge.core.blight.annex.KeyRisk.SEALED)) {
            st.seal = false;
            tell(annex, r, Component.translatable("annex.relicforge.sealed_stays"));
        } else st.seal = !open(annex, at(c, s.exit()));
        // A Siphon Head (step 6): its way down into the Underbelly opens.
        if (s.kind() == AnnexPlan.SiteKind.SIPHON_HEAD && annex.isLoaded(mouth(c, s))) {
            com.jams.relicforge.blight.Underbelly.openMouth(annex, mouth(c, s));
            tell(annex, r, Component.translatable("annex.relicforge.underbelly_opens"));
        }
        // Its prize (step 7) and, the main site, its keys (step 5), at its exit: now if it's loaded, else once it is.
        st.prize = !pay(annex, r, i, s, c);
        Breaches.of(annex.getServer()).setDirty();
    }

    /** Drops a cleared site's prize (and a main site's keys) at its exit; false if its chunk isn't loaded. */
    private static boolean pay(ServerLevel annex, Breaches.Region r, int i, AnnexPlan.Site s, int[] c) {
        BlockPos exit = at(c, s.exit());
        if (!annex.isLoaded(exit)) return false;
        AnnexPay.site(annex, r, i, s, exit);
        if (s.main()) Breaches.of(annex.getServer()).mainCleared(annex, r, exit);
        return true;
    }

    /** Sets a cleared site's exit seal; false if its chunk isn't loaded. */
    private static boolean open(ServerLevel annex, BlockPos exit) {
        if (!annex.isLoaded(exit)) return false;
        annex.setBlock(exit, ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, Aspect.ANNEX.ordinal())
                .setValue(BlightSealBlock.KIND, BlightSealBlock.Kind.EXIT).setValue(BlightSealBlock.OPEN, true), 3);
        for (int k = 1; k <= 2; k++) if (!annex.getBlockState(exit.above(k)).isAir()) annex.setBlock(exit.above(k), Blocks.AIR.defaultBlockState(), 3);
        SceneFx.play(annex, SceneVerb.RISE, SceneLook.MILL_SPARK, new Vec3(exit.getX() + 0.5, exit.getY() + 1.5, exit.getZ() + 0.5), 0.6f, 13); // was END_ROD
        annex.playSound(null, exit, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 3f, 0.7f);
        return true;
    }

    /** A cleared site's guards that are still about (loaded) go back into the Works. */
    private static void dismiss(ServerLevel annex, State st) {
        for (UUID u : st.pack) if (annex.getEntity(u) instanceof Mob m && m.isAlive()) m.discard();
        st.pack.clear();
    }

    private static void tell(ServerLevel annex, Breaches.Region r, Component msg) {
        for (ServerPlayer p : Pressure.in(annex, r)) p.displayClientMessage(msg, true);
    }

    /** Noise near a Vault is heard there (step 4b). */
    static void heard(Breaches.Region r, BlockPos at, double amount) {
        AnnexPlan plan = r.plan();
        int[] c = AnnexRegions.centre(r.cell);
        List<AnnexPlan.Site> sites = plan.sites();
        for (int i = 0; i < sites.size(); i++) {
            AnnexPlan.Site s = sites.get(i);
            if (s.kind() != AnnexPlan.SiteKind.VAULT) continue;
            State st = state(r, i);
            if (st.stage == State.CLEARED || st.woken) continue;
            double d = Math.hypot(at.getX() - c[0] - s.yard().x(), at.getZ() - c[1] - s.yard().z());
            if (d <= s.radius() + VAULT_EARS) st.heard += amount;
        }
    }

    // --- the Crucible under the Spire ---------------------------------------------------------------------------------

    /** A player crouched on an open seal down: if it's a Spire's in the Annex, down to its Crucible. */
    public static boolean descend(ServerPlayer p, BlockPos seal) {
        if (!p.level().dimension().equals(Breaches.ANNEX)) return false;
        MinecraftServer server = p.server;
        Breaches b = Breaches.of(server);
        Breaches.Region r = b.at(seal);
        if (r == null) return false;
        AnnexPlan plan = r.plan();
        int[] c = AnnexRegions.centre(r.cell), s = plan.spireSeal();
        if (s == null || !seal.equals(at(c, s))) return false;
        List<AnnexPlan.Site> sites = plan.sites();
        for (int i = 0; i < sites.size(); i++) {
            if (sites.get(i).kind() != AnnexPlan.SiteKind.CRUCIBLE) continue;
            State st = state(r, i);
            Crucibles.Crucible cr = st.crucible >= 0 ? Crucibles.of(server).byId(st.crucible) : null;
            if (cr == null) {
                int strain = r.strain() + r.attention.strain() + AnnexPlan.SiteKind.CRUCIBLE.strain;
                BlockPos back = at(c, plan.spireLanding());
                cr = Crucibles.spawn(server, Crucibles.Source.ANNEX, r.seed ^ 0xC2C1B1EL, strain, Aspect.ANNEX, Breaches.hive(r.cell),
                        null, Breaches.ANNEX, seal, Breaches.ANNEX, back);
                if (cr == null) return false;
                st.crucible = cr.id;
                st.stage = State.ACTIVE;
                b.setDirty();
            }
            if (!Crucibles.of(server).built(cr.id)) {
                p.displayClientMessage(Component.translatable("blight.relicforge.seal_growing"), true);
                return true;
            }
            Crucibles.enter(p, cr);
            return true;
        }
        return false;
    }

    /** The region whose Spire's Crucible {@code e} stands in, or null. */
    @javax.annotation.Nullable
    static Breaches.Region crucibleRegion(MinecraftServer server, net.minecraft.world.entity.Entity e) {
        for (Breaches.Region r : Breaches.of(server).regions())
            for (State st : r.sites.values()) if (st.crucible >= 0 && Crucibles.holds(server, st.crucible, e)) return r;
        return null;
    }

    /** A Crucible's Hegemon is dead: if it was under an Annex Spire, that site is cleared. */
    public static void crucibleWon(MinecraftServer server, int id) {
        ServerLevel annex = server.getLevel(Breaches.ANNEX);
        if (annex == null) return;
        for (Breaches.Region r : Breaches.of(server).regions()) {
            List<AnnexPlan.Site> sites = r.plan().sites();
            for (int i = 0; i < sites.size(); i++) {
                State st = r.sites.get(i);
                if (st == null || st.crucible != id) continue;
                clear(annex, r, i, sites.get(i), AnnexRegions.centre(r.cell));
                return;
            }
        }
    }

    /** A region closes: a Crucible still under its Spire leads home instead (nothing is left above it). */
    static void closing(MinecraftServer server, Breaches.Region r) {
        ServerLevel annex = server.getLevel(Breaches.ANNEX);
        for (State st : r.sites.values()) {
            if (annex != null) dismiss(annex, st);
            if (st.crucible < 0) continue;
            BlockPos home = server.overworld().getSharedSpawnPos();
            Crucibles.abandon(server, st.crucible, Level.OVERWORLD, home);
        }
    }

    /** For the debug command: each site, its state, and how many of its objectives stand. */
    public static String describe(ServerLevel annex, Breaches.Region r) {
        StringBuilder sb = new StringBuilder();
        AnnexPlan plan = r.plan();
        int[] c = AnnexRegions.centre(r.cell);
        List<AnnexPlan.Site> sites = plan.sites();
        for (int i = 0; i < sites.size(); i++) {
            AnnexPlan.Site s = sites.get(i);
            State st = state(r, i);
            AnnexPlan.Yard y = s.yard();
            sb.append(i == 0 ? "" : "; ").append(s.kind().name().toLowerCase(java.util.Locale.ROOT)).append(s.main() ? " (main)" : "")
                    .append(" at ").append(c[0] + y.x()).append(' ').append(y.floor()).append(' ').append(c[1] + y.z())
                    .append(": stage ").append(st.stage).append(", ").append(left(annex, s, c)).append('/').append(s.objectives().size()).append(" standing");
        }
        return sb.toString();
    }

    /** Debug: clears a site at once. */
    public static boolean clearNow(ServerLevel annex, Breaches.Region r, int i) {
        List<AnnexPlan.Site> sites = r.plan().sites();
        if (i < 0 || i >= sites.size()) return false;
        clear(annex, r, i, sites.get(i), AnnexRegions.centre(r.cell));
        return true;
    }
}
