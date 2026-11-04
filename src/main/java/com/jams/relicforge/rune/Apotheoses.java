package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.fusion.Ascension;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.WorksPanel;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.juice.JuiceItems;
import com.jams.relicforge.network.ApotheosisBeamPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Apotheosis Engine (design fabled-mythic/apotheosis-engine; Jams 2026-10-24: 1B with Fabled artifacts free and Mythic
 * artifacts eating a Lattice Ingot, 2A, 3C, 4A..9A): the slow, sure road beside the Hearth's gamble. A Resonant crucible
 * ({@link Shapes} crucible) with a Department Head's badge framed on its keystone and the piece to raise framed on the
 * wall block above it. Relics poured in through its Intakes are rendered into Essence by the Kilns standing round its
 * foot ({@link GrandRules#essence}, three times as much per rank), and what they carried is remembered as a lean. Once the
 * crucible holds the Essence a rising takes, the rising begins and draws a colossal amount of Mana, steadily, over a long
 * while; short of Mana it only waits. At the end the framed relic or artifact is one rank up ({@link Ascension}).
 * A Mythic rising also needs a Halo: eight pylons in a ring round it, on its conduits. For its last fifth the Halo throws
 * a beam everyone in the dimension sees, and the Blight comes for it: a hostile crowding a pylon's foot darkens it, and
 * the rising stops until it's cleared. Only the carver and their allies may frame or take the pieces on its keystone.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Apotheoses {
    private Apotheoses() {}

    /** Works settings: Essence in the crucible, the fed relics' lean, and the rising under way (what, to what, Mana paid in). */
    static final String ESSENCE = "apo_essence", LEAN = "apo_lean", RUN = "apo_run", TO = "apo_to", PAID = "apo_paid",
            COMMITTED = "apo_committed", NEXT_FOE = "apo_next_foe";
    /** The mark on a foe the beam drew (the keystone's id), so it's steered at the pylons. */
    private static final String FOE = "RelicforgeApotheosis";
    private static final int FOE_STRAIN = 40, FOE_REACH = 96;

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        m.gaps.clear();
        if (!cored(c.level, n.pos, n.dir)) {
            m.status = "works.relicforge.status.apo_core";
            return;
        }
        int kilns = kilns(c, n);
        if (kilns < GrandRules.KILNS) {
            m.status = "works.relicforge.status.apo_kilns";
            kilnGaps(c, n, GrandRules.KILNS - kilns);
            return;
        }
        int cap = Transcendences.essenceCap(c, n);
        render(c, n, GrandRules.renders(kilns), cap);
        glow(c, n, cap);

        ItemFrame frame = seedFrame(c.level, n.pos, n.dir);
        // Audit 2026-10-25 (Q34 A): a Fabled awl may carve the Engine, for Fabled risings; a Mythic rising, the Halo and
        // Transcendence still want a keystone carved with a Mythic awl.
        boolean mythicAwl = n.ins.awl.rank() >= Rarity.MYTHIC.ordinal();
        if (Transcendences.handles(n, frame)) {
            if (!mythicAwl) {
                m.status = "works.relicforge.status.apo_awl";
                return;
            }
            // A plain Mythic framed, or a Transcendence under way: the Engine's third mode.
            Transcendences.run(c, n, frame);
            return;
        }
        Seed seed = frame == null ? null : seed(frame.getItem());
        String run = n.ins.settings.getOrDefault(RUN, "");
        if (!run.isEmpty() && (seed == null || !seed.id.equals(run))) {
            // The piece it was raising was taken down: its Essence goes back into the crucible, the Mana paid is spent.
            cancel(c, n);
            run = "";
        }
        if (seed == null) {
            m.status = frame == null || frame.getItem().isEmpty() ? "works.relicforge.status.apo_seed" : "works.relicforge.status.apo_seed_rank";
            return;
        }
        Rarity to = seed.to;
        if (to == Rarity.MYTHIC && !mythicAwl) {
            m.status = "works.relicforge.status.apo_awl";
            return;
        }
        List<BlockPos> pylons = to == Rarity.MYTHIC ? pylons(c, n) : List.of();
        if (to == Rarity.MYTHIC && pylons.size() < GrandRules.HALO_PYLONS) {
            m.status = "works.relicforge.status.apo_halo";
            haloGaps(n, pylons);
            return;
        }
        boolean ingot = seed.artifact && to == Rarity.MYTHIC;
        if (run.isEmpty()) {
            if (ingot && ModuleState.countSame(m.in, new ItemStack(ModItems.LATTICE_INGOT.get())) == 0) {
                m.status = "works.relicforge.status.apo_ingot";
                return;
            }
            int have = essence(n.ins), need = GrandRules.essenceNeed(to);
            if (have < need) {
                m.status = "works.relicforge.status.apo_essence";
                return;
            }
            put(c, n, ESSENCE, Integer.toString(have - need));
            put(c, n, COMMITTED, Integer.toString(need));
            put(c, n, RUN, seed.id);
            put(c, n, TO, to.id());
            put(c, n, PAID, "0");
            c.level.playSound(null, n.pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 2f, 0.5f);
        }
        if (to == Rarity.MYTHIC) {
            for (BlockPos p : pylons) {
                if (dark(c.level, p)) {
                    m.status = "works.relicforge.status.apo_dark";
                    halo(c.level, pylons, false);
                    beacon(c, n, pylons);
                    return;
                }
            }
            halo(c.level, pylons, true);
        }
        double paid = paid(n.ins), need = GrandRules.manaNeed(to);
        if (paid < need) {
            double want = Math.min(need - paid, GrandRules.drawRate(to, m.shape.size()) * WorksRules.CYCLE_TICKS / 20.0);
            double take = Math.min(want, n.ins.charge);
            if (take <= 1e-6) {
                m.status = "works.relicforge.status.apo_starved";
                if (to == Rarity.MYTHIC) beacon(c, n, pylons);
                return;
            }
            double before = n.ins.charge;
            n.ins.charge -= take;
            WorksRuntime.syncCharge(c, n, before);
            paid += take;
            put(c, n, PAID, Double.toString(paid));
            m.status = "works.relicforge.status.apo_rising";
            hum(c, n, paid / need);
            if (to == Rarity.MYTHIC) beacon(c, n, pylons);
            if (paid < need) return;
        }
        if (ingot && ModuleState.takeSame(m.in, new ItemStack(ModItems.LATTICE_INGOT.get()), 1) == 0) {
            m.status = "works.relicforge.status.apo_ingot";
            return;
        }
        rise(c, n, frame, seed);
    }

    /** The piece framed above the keystone, read: what it is, what it rises to, and whether it's an artifact. */
    private record Seed(String id, Rarity to, boolean artifact) {}

    private static Seed seed(ItemStack s) {
        if (s.isEmpty()) return null;
        if (s.getItem() instanceof RelicItem) {
            RelicGenome g = RelicNbt.fromStack(s).orElse(null);
            Rarity to = g == null ? null : GrandRules.ascendsTo(g.rarity());
            return to == null ? null : new Seed("r" + g.seed(), to, false);
        }
        ArtifactGenome a = WorksGear.artifact(s).orElse(null);
        if (a == null || a.kind().utility()) return null;
        Rarity to = GrandRules.ascendsTo(a.rarity());
        return to == null ? null : new Seed("a" + a.seed(), to, true);
    }

    /** The rising is done: the framed piece comes back one rank up, in a burst everyone round it sees. */
    private static void rise(WorksRuntime.Cycle c, WorksRuntime.Node n, ItemFrame frame, Seed seed) {
        ItemStack before = frame.getItem(), after = before.copy();
        long salt = c.level.random.nextLong();
        Rarity to = seed.to;
        if (seed.artifact) {
            ArtifactGenome g = WorksGear.artifact(before).orElse(null);
            ArtifactGenome up = g == null ? null : RelicContent.artifactGenerator().ascended(g, salt);
            if (up == null) return;
            after.getOrCreateTag().put(ArtifactNbt.ROOT, ArtifactNbt.write(up));
        } else {
            RelicGenome g = RelicNbt.fromStack(before).orElse(null);
            RelicGenome up = g == null ? null
                    : Ascension.ascend(g, GrandRules.readLean(n.ins.settings.get(LEAN)), salt, RelicContent.pool());
            if (up == null) return;
            after.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(up));
        }
        frame.setItem(after);
        for (String k : List.of(RUN, TO, PAID, COMMITTED, NEXT_FOE)) n.ins.settings.remove(k);
        // What the spent relics leaned it to fades by half; what's still in the crucible keeps its say.
        Map<String, Integer> lean = GrandRules.readLean(n.ins.settings.get(LEAN));
        lean.replaceAll((k, v) -> v / 2);
        lean.values().removeIf(v -> v <= 0);
        n.ins.settings.put(LEAN, GrandRules.writeLean(lean));
        c.data.setDirty();

        BlockPos at = frame.blockPosition();
        c.level.playSound(null, at, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 2f, 0.8f);
        c.level.playSound(null, at, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 2f, 0.6f);
        int[] size = Shapes.crucibleSize(n.ins.module.shape);
        BlockPos mid = middle(n.ins.module);
        com.jams.relicforge.workshop.StationFx.play(c.level, com.jams.relicforge.core.visual.StationMove.RISEN, com.jams.relicforge.workshop.StationFx.colour(to), Vec3.atBottomCenterOf(mid), Vec3.atCenterOf(at), size[1]);
        for (ServerPlayer p : c.level.players()) {
            if (p.blockPosition().distSqr(at) > 48 * 48) continue;
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "workshop/apotheosis");
            Juice.banner(p, after.getHoverName().copy(), Component.translatable("works.relicforge.apotheosis.risen." + to.id()),
                    JuiceItems.color(to), to == Rarity.MYTHIC ? "drop_mythic" : "drop_fabled");
        }
    }

    /** Taking the piece down mid-rising: the Essence it took goes back, the Mana paid in is gone. */
    private static void cancel(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        int back = (int) WorksPanel.number(n.ins.settings.get(COMMITTED), 0);
        put(c, n, ESSENCE, Integer.toString(essence(n.ins) + back));
        for (String k : List.of(RUN, TO, PAID, COMMITTED, NEXT_FOE)) n.ins.settings.remove(k);
        c.level.playSound(null, n.pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.5f, 0.6f);
    }

    // --- Essence -----------------------------------------------------------------------------------------

    /** Up to {@code most} relics out of its buffer and into Essence, remembering what they carried. */
    private static void render(WorksRuntime.Cycle c, WorksRuntime.Node n, int most, int cap) {
        ModuleState m = n.ins.module;
        int essence = essence(n.ins), done = 0;
        Map<String, Integer> lean = null;
        for (int i = 0; i < m.in.size() && done < most; ) {
            ItemStack s = m.in.get(i);
            // Nether/End step 8 (design 4b.3): a Nether Star renders into a Fabled relic's worth of Essence.
            if (s.is(net.minecraft.world.item.Items.NETHER_STAR)) {
                int e = GrandRules.STAR_ESSENCE;
                if (essence + e > cap) break;
                essence += e;
                s.shrink(1);
                if (s.isEmpty()) m.in.remove(i);
                done++;
                continue;
            }
            RelicGenome g = s.getItem() instanceof RelicItem ? RelicNbt.fromStack(s).orElse(null) : null;
            if (g == null) {
                i++;
                continue;
            }
            if (!com.jams.relicforge.core.rank.Transcendence.allows(g, com.jams.relicforge.core.rank.Transcendence.Use.ESSENCE)) {
                // A Transcendent relic is never Essence: it goes back out untouched.
                ModuleState.add(m.out, m.in.remove(i));
                continue;
            }
            int e = GrandRules.essence(g.rarity());
            if (essence + e > cap) break;
            if (lean == null) lean = GrandRules.readLean(n.ins.settings.get(LEAN));
            for (String k : Ascension.leanKeys(g, RelicContent.pool())) lean.merge(k, 1, Integer::sum);
            essence += e;
            m.in.remove(i);
            done++;
        }
        if (done == 0) return;
        n.ins.settings.put(ESSENCE, Integer.toString(essence));
        if (lean != null) n.ins.settings.put(LEAN, GrandRules.writeLean(lean));
        c.data.setDirty();
        BlockPos mid = middle(m);
        c.level.playSound(null, mid, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1f, 0.5f);
        c.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, mid.getX() + 0.5, mid.getY() + 0.3, mid.getZ() + 0.5, 12 * done, 1.2, 0.2, 1.2, 0.02);
    }

    static int essence(Inscription ins) {
        return (int) WorksPanel.number(ins.settings.get(ESSENCE), 0);
    }

    private static double paid(Inscription ins) {
        return WorksPanel.number(ins.settings.get(PAID), 0);
    }

    static void put(WorksRuntime.Cycle c, WorksRuntime.Node n, String key, String value) {
        n.ins.settings.put(key, value);
        c.data.setDirty();
    }

    /** Whether it takes {@code s} through its Intakes: relics to render, and a Lattice Ingot or two for a Mythic artifact. */
    static boolean takes(ModuleState m, ItemStack s) {
        if (s.getItem() instanceof RelicItem || s.is(net.minecraft.world.item.Items.NETHER_STAR)) return true;
        return s.is(ModItems.LATTICE_INGOT.get()) && m != null && ModuleState.countSame(m.in, s) < 2;
    }

    // --- its organs --------------------------------------------------------------------------------------

    /** Whether a Department Head's name badge is framed on its keystone. */
    static boolean cored(ServerLevel level, BlockPos key, Direction face) {
        ItemFrame f = frameOn(level, key, face);
        return f != null && f.getItem().is(ModItems.NAME_BADGE.get());
    }

    /** The frame hung on {@code block}'s {@code face}, or null. */
    private static ItemFrame frameOn(ServerLevel level, BlockPos block, Direction face) {
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(block).inflate(1))) {
            if (f.getDirection() == face && f.getPos().relative(face.getOpposite()).equals(block)) return f;
        }
        return null;
    }

    /** The frame the piece to raise hangs in: on the wall block above the keystone, the same way out. */
    static ItemFrame seedFrame(ServerLevel level, BlockPos key, Direction face) {
        return frameOn(level, key.above(), face);
    }

    /** Formed Kilns standing round its foot: within {@link GrandRules#KILN_REACH} of its walls, at its floor or a few blocks up. */
    private static int kilns(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        int[] box = box(n.ins.module);
        int x0 = box[0] - 1 - GrandRules.KILN_REACH, x1 = box[1] + 1 + GrandRules.KILN_REACH;
        int z0 = box[2] - 1 - GrandRules.KILN_REACH, z1 = box[3] + 1 + GrandRules.KILN_REACH, y = box[4];
        int k = 0;
        for (WorksRuntime.Node o : c.modules) {
            if (o.kind() != ModuleKind.KILN || o.cracked || o.ins.module == null || o.ins.module.shape == null || !o.ins.module.shape.ok()) continue;
            for (Cell b : o.ins.module.shape.blocks()) {
                if (b.x() >= x0 && b.x() <= x1 && b.z() >= z0 && b.z() <= z1 && b.y() >= y - 2 && b.y() <= y + 6) {
                    k++;
                    break;
                }
            }
        }
        return k;
    }

    /**
     * Where the awl's ghosts suggest the missing Kilns (audit finding 18): the middle of each side of its foot no formed
     * Kiln stands by yet, {@link GrandRules#KILN_REACH} out from the wall, up to {@code missing} of them.
     */
    private static void kilnGaps(WorksRuntime.Cycle c, WorksRuntime.Node n, int missing) {
        int[] box = box(n.ins.module);
        boolean[] taken = new boolean[4]; // east, west, south, north
        for (WorksRuntime.Node o : c.modules) {
            if (o.kind() != ModuleKind.KILN || o.cracked || o.ins.module == null || o.ins.module.shape == null || !o.ins.module.shape.ok()) continue;
            for (Cell b : o.ins.module.shape.blocks()) {
                if (b.x() > box[1] + 1) taken[0] = true;
                else if (b.x() < box[0] - 1) taken[1] = true;
                else if (b.z() > box[3] + 1) taken[2] = true;
                else if (b.z() < box[2] - 1) taken[3] = true;
                else continue;
                break;
            }
        }
        int mx = Math.floorDiv(box[0] + box[1], 2), mz = Math.floorDiv(box[2] + box[3], 2), y = box[4], out = 1 + GrandRules.KILN_REACH;
        int[][] at = {{box[1] + out, mz}, {box[0] - out, mz}, {mx, box[3] + out}, {mx, box[2] - out}};
        for (int i = 0; i < 4 && missing > 0; i++) {
            if (taken[i]) continue;
            n.ins.module.gaps.add(new long[] {new BlockPos(at[i][0], y, at[i][1]).asLong(), com.jams.relicforge.network.WorksOverlayPacket.GAP_KILN});
            missing--;
        }
    }

    /** Each eighth of the Halo with no pylon yet, as a ghost halfway out along the middle of that eighth (finding 18). */
    private static void haloGaps(WorksRuntime.Node n, List<BlockPos> pylons) {
        BlockPos mid = middle(n.ins.module);
        boolean[] has = new boolean[GrandRules.HALO_PYLONS];
        for (BlockPos p : pylons) has[GrandRules.octant(p.getX() - mid.getX(), p.getZ() - mid.getZ())] = true;
        double r = (GrandRules.HALO_MIN_R + GrandRules.HALO_MAX_R) / 2.0;
        for (int o = 0; o < has.length; o++) {
            if (has[o]) continue;
            double a = (o + 0.5) * Math.PI / 4;
            BlockPos at = mid.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
            n.ins.module.gaps.add(new long[] {at.asLong(), com.jams.relicforge.network.WorksOverlayPacket.GAP_PYLON});
        }
    }

    /**
     * Its Halo: one pylon in each eighth of the circle round its middle, {@link GrandRules#HALO_MIN_R} to
     * {@link GrandRules#HALO_MAX_R} out: a frame block its conduit networks reach, with frame above or below it (three or
     * more tall). The top of each, or fewer than eight when an eighth has none.
     */
    static List<BlockPos> pylons(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        BlockPos mid = middle(n.ins.module);
        BlockPos[] best = new BlockPos[GrandRules.HALO_PYLONS];
        for (Set<Cell.Face> net : c.nets.getOrDefault(n.ins, List.of())) {
            for (Cell.Face f : net) {
                Cell b = f.cell();
                double dx = b.x() - mid.getX(), dz = b.z() - mid.getZ(), d = Math.hypot(dx, dz);
                if (d < GrandRules.HALO_MIN_R || d > GrandRules.HALO_MAX_R || !c.terrain.frame(b)) continue;
                int tall = 1;
                for (int y = 1; y < GrandRules.HALO_TALL; y++) {
                    if (c.terrain.frame(new Cell(b.x(), b.y() + y, b.z()))) tall++;
                    if (c.terrain.frame(new Cell(b.x(), b.y() - y, b.z()))) tall++;
                }
                if (tall < GrandRules.HALO_TALL) continue;
                int o = GrandRules.octant(dx, dz);
                BlockPos p = WorksTerrain.pos(b);
                if (best[o] == null || p.getY() > best[o].getY()) best[o] = p;
            }
        }
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : best) if (p != null) out.add(p);
        return out;
    }

    /** A pylon is dark while something hostile crowds its foot. */
    static boolean dark(ServerLevel level, BlockPos pylon) {
        AABB round = new AABB(pylon).inflate(GrandRules.DARK_ACROSS, GrandRules.DARK_UP, GrandRules.DARK_ACROSS);
        return !level.getEntitiesOfClass(Mob.class, round, e -> e instanceof Enemy && e.isAlive()).isEmpty();
    }

    /** The middle of its inside's floor. */
    static BlockPos middle(ModuleState m) {
        int[] b = box(m);
        return new BlockPos(Math.floorDiv(b[0] + b[1], 2), b[4], Math.floorDiv(b[2] + b[3], 2));
    }

    /** Its inside: x0, x1, z0, z1, floor y, top y. */
    static int[] box(ModuleState m) {
        return Shapes.crucibleBox(m.shape);
    }

    // --- how it looks and sounds -------------------------------------------------------------------------

    /** Essence glowing at the bottom of the crucible, brighter the fuller it is. */
    private static void glow(WorksRuntime.Cycle c, WorksRuntime.Node n, int cap) {
        int e = essence(n.ins);
        if (e <= 0 || n.ins.module.cycle % 2 != 0) return;
        BlockPos mid = middle(n.ins.module);
        int count = 2 + (int) (10.0 * Math.min(e, cap) / cap);
        c.level.sendParticles(ParticleTypes.ENCHANT, mid.getX() + 0.5, mid.getY() + 0.4, mid.getZ() + 0.5, count * 4, 2, 0.1, 2, 0.4);
        c.level.sendParticles(ParticleTypes.GLOW, mid.getX() + 0.5, mid.getY() + 0.2, mid.getZ() + 0.5, count, 2, 0.05, 2, 0.01);
    }

    /** A rising's hum and the light climbing the crucible as it goes. */
    private static void hum(WorksRuntime.Cycle c, WorksRuntime.Node n, double done) {
        ModuleState m = n.ins.module;
        BlockPos mid = middle(m);
        int h = Shapes.crucibleSize(m.shape)[1];
        double up = Math.max(1, done * h);
        Rarity to = Rarity.byId(n.ins.settings.getOrDefault(TO, "fabled"));
        if (m.cycle % 2 == 0) com.jams.relicforge.workshop.StationFx.play(c.level, com.jams.relicforge.core.visual.StationMove.RISING, com.jams.relicforge.workshop.StationFx.colour(to), Vec3.atBottomCenterOf(mid), Vec3.atBottomCenterOf(mid).add(0, h, 0), (float) done);
        if (m.cycle % 4 == 0) c.level.playSound(null, mid, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 2f, 0.5f + 0.5f * (float) done);
    }

    /** Each pylon's crown: lit, or guttering while something crowds it. */
    static void halo(ServerLevel level, List<BlockPos> pylons, boolean lit) {
        for (BlockPos p : pylons) {
            if (lit) level.sendParticles(ParticleTypes.END_ROD, p.getX() + 0.5, p.getY() + 1.2, p.getZ() + 0.5, 2, 0.15, 0.2, 0.15, 0.01);
            else if (dark(level, p)) level.sendParticles(ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 1.2, p.getZ() + 0.5, 4, 0.2, 0.2, 0.2, 0.01);
        }
    }

    // --- the Mythic beacon ---------------------------------------------------------------------------------

    /** Past {@link GrandRules#BEACON_FROM} of a Mythic rising: the beam goes up for the whole dimension, and foes come for the Halo. */
    private static void beacon(WorksRuntime.Cycle c, WorksRuntime.Node n, List<BlockPos> pylons) {
        double share = paid(n.ins) / GrandRules.manaNeed(Rarity.MYTHIC);
        if (share < GrandRules.BEACON_FROM || pylons.isEmpty()) return;
        ModuleState m = n.ins.module;
        BlockPos mid = middle(m);
        int top = mid.getY() + Shapes.crucibleSize(m.shape)[1];
        ModNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(c.level::dimension),
                new ApotheosisBeamPacket(mid, top, JuiceItems.color(Rarity.MYTHIC), WorksRules.CYCLE_TICKS * 3));
        steer(c.level, n.id, mid, pylons);
        long next = (long) WorksPanel.number(n.ins.settings.get(NEXT_FOE), 0);
        if (next > c.now) return;
        put(c, n, NEXT_FOE, Long.toString(c.now + GrandRules.BEACON_GAP));
        if (next == 0) return; // the first beat of the beam only sets the clock
        draw(c.level, n.id, mid, pylons);
    }

    /** One to three hostiles come up near a pylon, blighted, while someone's near enough to stand guard. */
    static void draw(ServerLevel level, long id, BlockPos mid, List<BlockPos> pylons) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;
        if (level.getNearestPlayer(mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5, GrandRules.BEACON_PLAYER, false) == null) return;
        List<Mob> loose = foes(level, id, mid);
        if (loose.size() >= GrandRules.BEACON_CAP) return;
        BlockPos pylon = pylons.get(level.random.nextInt(pylons.size()));
        int count = Math.min(1 + level.random.nextInt(3), GrandRules.BEACON_CAP - loose.size());
        List<EntityType<? extends Mob>> kinds = List.of(EntityType.ZOMBIE, EntityType.HUSK, EntityType.SKELETON, EntityType.SPIDER,
                EntityType.STRAY, EntityType.CAVE_SPIDER);
        var aspect = com.jams.relicforge.core.blight.Aspect.of(level.dimension().location().toString(), mid.getY(), false);
        for (int attempt = 0, made = 0; attempt < count * 6 && made < count; attempt++) {
            double a = level.random.nextDouble() * Math.PI * 2;
            int r = 6 + level.random.nextInt(5);
            BlockPos at = ground(level, new BlockPos(pylon.getX() + (int) Math.round(Math.cos(a) * r), pylon.getY() + 4,
                    pylon.getZ() + (int) Math.round(Math.sin(a) * r)));
            if (at == null || !level.isPositionEntityTicking(at)) continue;
            Mob mob = kinds.get(level.random.nextInt(kinds.size())).create(level);
            if (mob == null) continue;
            mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360, 0);
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
            if (!level.noCollision(mob)) {
                mob.discard();
                continue;
            }
            mob.getPersistentData().putLong(FOE, id);
            level.addFreshEntityWithPassengers(mob);
            com.jams.relicforge.blight.Blight.blight(mob, FOE_STRAIN, aspect);
            level.sendParticles(ParticleTypes.SQUID_INK, mob.getX(), mob.getY() + 1, mob.getZ(), 16, 0.4, 0.6, 0.4, 0.05);
            made++;
        }
        level.playSound(null, pylon, SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 1.2f, 0.6f);
    }

    /** Foes the beam drew that have nobody to fight near them go for the nearest pylon. */
    static void steer(ServerLevel level, long id, BlockPos mid, List<BlockPos> pylons) {
        for (Mob mob : foes(level, id, mid)) {
            if (mob.getTarget() != null && mob.getTarget().isAlive() && mob.distanceToSqr(mob.getTarget()) < 10 * 10) continue;
            BlockPos near = null;
            double best = Double.MAX_VALUE;
            for (BlockPos p : pylons) {
                double d = mob.blockPosition().distSqr(p);
                if (d < best) {
                    best = d;
                    near = p;
                }
            }
            if (near != null && best > 2 * 2) mob.getNavigation().moveTo(near.getX() + 0.5, near.getY(), near.getZ() + 0.5, 1.1);
        }
    }

    static List<Mob> foes(ServerLevel level, long id, BlockPos mid) {
        return level.getEntitiesOfClass(Mob.class, new AABB(mid).inflate(FOE_REACH),
                e -> e.isAlive() && e.getPersistentData().contains(FOE) && e.getPersistentData().getLong(FOE) == id);
    }

    /** Standing room at or below {@code from} (a solid floor, two open blocks above it), or null within 12 blocks. */
    private static BlockPos ground(ServerLevel level, BlockPos from) {
        BlockPos.MutableBlockPos at = from.mutable();
        for (int i = 0; i < 15; i++, at.move(0, -1, 0)) {
            BlockPos below = at.below();
            if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)
                    && level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty()
                    && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
                return at.immutable();
            }
        }
        return null;
    }

    // Whose hands may touch its frames (Jams 8A): WorksFrames guards every grand work's frames now.

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, BlockPos pos, Direction face, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.apo_core"));
        int[] size = Shapes.crucibleSize(m.shape);
        notes.add(Txt.of("works.relicforge.note.apo_size", (double) size[0], (double) size[1], GrandRules.crucibleSpeed(m.shape.size())));
        ItemFrame frame = seedFrame(level, pos, face);
        if (frame != null && (Transcendences.seed(frame) != null || !ins.settings.getOrDefault(Transcendences.STATE, "").isEmpty())) {
            Transcendences.notes(level, pos, ins, m, notes);
            return;
        }
        notes.add(Txt.of("works.relicforge.note.apo_essence", (double) essence(ins), (double) GrandRules.ESSENCE_CAP));
        Seed seed = frame == null ? null : seed(frame.getItem());
        if (seed == null) return;
        Rarity to = seed.to;
        String run = ins.settings.getOrDefault(RUN, "");
        if (!run.equals(seed.id)) {
            notes.add(Txt.of("works.relicforge.note.apo_needs." + to.id(), (double) GrandRules.essenceNeed(to),
                    (double) Math.round(GrandRules.manaNeed(to))));
            if (seed.artifact && to == Rarity.MYTHIC) notes.add(Txt.of("works.relicforge.note.apo_ingot"));
            return;
        }
        double paid = paid(ins), need = GrandRules.manaNeed(to), rate = GrandRules.drawRate(to, m.shape.size());
        notes.add(Txt.of("works.relicforge.note.apo_paid", (double) Math.round(paid), (double) Math.round(need),
                (double) Math.round(100 * paid / need)));
        notes.add(Txt.of("works.relicforge.note.apo_rate", rate, (double) Math.round((need - paid) / rate / 60)));
    }
}
