package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.signature.Tenet;
import com.jams.relicforge.core.signature.TenetBook;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Reliquary Choir (grand works step 6, rf413; design automation/grand-runeworks-design.md 2.12): a nave floor of
 * frame blocks with stalls (frame pillars) along its long sides, a Fabled relic set in the keystone at the altar end and
 * a relic framed on each stall. While it's fed, every stalled relic's passive boon and aura reach the carver and their
 * allies within {@link GrandRules#choirRadius} as if they wore it. Nothing stacks: a boon a player already wears keeps
 * the stronger of the two, and an aura they already wear isn't doubled. Actives and reactives don't carry, and a choir
 * reserves none of a listener's Mana. Upkeep {@link GrandRules#choirUpkeep} a second for each stalled relic, by rarity.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Choirs {
    private Choirs() {}

    /** A choir singing this cycle: where, how far it carries, whose it is, its relics, and until when (its level's time). */
    private record Song(ResourceKey<Level> dim, BlockPos centre, double radius, UUID owner, List<RelicGenome> relics, long until) {}

    private static final Map<String, Song> SONGS = new HashMap<>();

    /** What one player hears, worked out once a second: the boons, the relics behind them, and their auras. */
    private record Heard(RoleLoadout loadout, RelicGenome[] relics, List<RelicGenome> auras, long until) {}

    private static final Map<UUID, Heard> HEARD = new HashMap<>();
    private static final Heard SILENCE = new Heard(RoleLoadout.EMPTY, new RelicGenome[0], List.of(), 0);

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        List<RelicGenome> relics = stalls(c.level, m.shape);
        if (relics.isEmpty()) {
            m.status = "works.relicforge.status.choir_empty";
            idle(c, n);
            return;
        }
        double cost = GrandWorks.upkeep(n.ins, upkeep(relics)) * WorksRules.CYCLE_TICKS / 20.0;
        if (n.ins.charge < cost) {
            m.status = "works.relicforge.status.choir_starved";
            idle(c, n);
            return;
        }
        double before = n.ins.charge;
        n.ins.charge -= cost;
        WorksRuntime.syncCharge(c, n, before);
        SONGS.put(key(c.level, n), new Song(c.level.dimension(), n.pos, GrandRules.choirRadius(relics.size()), n.ins.owner, relics,
                c.now + 2L * WorksRules.CYCLE_TICKS));
        m.status = "works.relicforge.status.choir_singing";
        for (Cell top : m.shape.space()) {
            if (c.level.random.nextInt(3) != 0) continue;
            BlockPos p = WorksTerrain.pos(top);
            c.level.sendParticles(ParticleTypes.NOTE, p.getX() + 0.5, p.getY() + 1.3, p.getZ() + 0.5, 1, 0.2, 0.1, 0.2, c.level.random.nextDouble());
        }
    }

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        SONGS.remove(key(c.level, n));
    }

    private static String key(ServerLevel level, WorksRuntime.Node n) {
        return level.dimension().location() + "|" + n.pos.asLong() + "|" + n.dir.get3DDataValue();
    }

    static double upkeep(List<RelicGenome> relics) {
        double u = 0;
        for (RelicGenome g : relics) u += GrandRules.choirUpkeep(g.rarity().ordinal());
        return u;
    }

    /** The relics framed on its stalls (anywhere on a pillar), at most one per stall. */
    static List<RelicGenome> stalls(ServerLevel level, Shapes.Shape s) {
        List<RelicGenome> out = new ArrayList<>();
        Set<Long> seeds = new HashSet<>();
        for (Cell top : s.space()) {
            Set<BlockPos> pillar = new HashSet<>();
            Cell at = top;
            int floor = Integer.MAX_VALUE;
            for (Cell b : s.blocks()) floor = Math.min(floor, b.y());
            while (s.blocks().contains(at) && at.y() > floor && pillar.size() < 40) {
                pillar.add(WorksTerrain.pos(at));
                at = at.step(com.jams.relicforge.core.rune.works.Side.DOWN);
            }
            BlockPos t = WorksTerrain.pos(top);
            AABB box = new AABB(t).expandTowards(0, -pillar.size(), 0).inflate(1);
            for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, box)) {
                if (!pillar.contains(f.getPos().relative(f.getDirection().getOpposite()))) continue;
                RelicGenome g = RelicNbt.fromStack(f.getItem()).orElse(null);
                if (g != null && seeds.add(g.seed())) {
                    out.add(g);
                    break;
                }
            }
        }
        return out;
    }

    // --- what players hear ----------------------------------------------------------------------------------

    /** Every choir reaching {@code p}, worked out once a second (none: silence, nothing kept). */
    private static Heard heard(ServerPlayer p) {
        // Sundries: a ration's boon is lent the same way, for as long as it lasts (sundry.Rations).
        boolean fed = p.getPersistentData().contains(com.jams.relicforge.sundry.Rations.KEY_NAME);
        if (SONGS.isEmpty() && !fed) {
            HEARD.remove(p.getUUID());
            return SILENCE;
        }
        long now = p.level().getGameTime();
        Heard h = HEARD.get(p.getUUID());
        if (h != null && h.until > now && h.until - now <= 20) return h;
        // A choir whose keystone is gone never idles: its song just runs out.
        SONGS.values().removeIf(s -> s.until < now - 200);
        List<RelicGenome> relics = new ArrayList<>();
        List<RelicGenome> auras = new ArrayList<>();
        Set<Long> seeds = new HashSet<>();
        for (RelicGenome g : com.jams.relicforge.sundry.Rations.lent(p, now)) if (seeds.add(g.seed())) relics.add(g);
        for (Song s : SONGS.values()) {
            if (!hears(p, s, now)) continue;
            // An aura is a field round whoever bears it: each choir's are borne by one listener only (its carver when
            // there, else the first of the others), so five listeners don't make five fields of one relic.
            boolean bearer = bearer(p, s, now);
            for (RelicGenome g : s.relics) {
                if (relics.size() >= 60 || !seeds.add(g.seed())) continue;
                relics.add(g);
                if (bearer && TenetBook.awake(g).is(Tenet.AURA)) auras.add(g);
            }
        }
        h = relics.isEmpty() ? new Heard(RoleLoadout.EMPTY, new RelicGenome[0], List.of(), now + 20)
                : new Heard(RoleLoadout.of(relics.toArray(new RelicGenome[0]), RelicContent.pool()), relics.toArray(new RelicGenome[0]), auras, now + 20);
        HEARD.put(p.getUUID(), h);
        return h;
    }

    private static boolean hears(ServerPlayer p, Song s, long now) {
        if (!s.dim.equals(p.level().dimension()) || s.until < now || p.isSpectator()) return false;
        if (p.distanceToSqr(s.centre.getX() + 0.5, s.centre.getY() + 0.5, s.centre.getZ() + 0.5) > s.radius * s.radius) return false;
        return Demesnes.ally(p.server, s.owner, p);
    }

    /** Whether {@code p} bears a song's auras: its carver if they hear it, else the listener with the lowest id. */
    private static boolean bearer(ServerPlayer p, Song s, long now) {
        if (p.getUUID().equals(s.owner)) return true;
        ServerPlayer owner = p.server.getPlayerList().getPlayer(s.owner);
        if (owner != null && hears(owner, s, now)) return false;
        for (ServerPlayer o : p.serverLevel().players()) {
            if (o != p && o.getUUID().compareTo(p.getUUID()) < 0 && hears(o, s, now)) return false;
        }
        return true;
    }

    /** Forget what {@code p} heard, so a boon just lent (a ration eaten) is worked out at once. */
    public static void refresh(ServerPlayer p) {
        HEARD.remove(p.getUUID());
    }

    /** The boons choirs lend {@code p} (their reserves and reactives are never used). */
    public static RoleLoadout loadout(ServerPlayer p) {
        return heard(p).loadout;
    }

    /** The relic behind a choir boon's slot, or null. */
    public static RelicGenome genome(ServerPlayer p, int slot) {
        RelicGenome[] r = heard(p).relics;
        return slot >= 0 && slot < r.length ? r[slot] : null;
    }

    /**
     * The auras choirs lend {@code e} on top of what it wears: only players, and only auras of a tenet it doesn't already
     * wear one of.
     */
    public static List<RelicGenome> auras(LivingEntity e, List<RelicGenome> worn) {
        if (!(e instanceof ServerPlayer p)) return List.of();
        List<RelicGenome> lent = heard(p).auras;
        if (lent.isEmpty()) return List.of();
        // One aura per effect: none whose effect a worn aura already has, and of the lent the strongest first.
        Set<String> held = new HashSet<>();
        for (RelicGenome w : worn) {
            Tenet t = TenetBook.awake(w);
            if (t.is(Tenet.AURA)) held.addAll(effects(t));
        }
        List<RelicGenome> sorted = new ArrayList<>(lent);
        sorted.sort((a, b) -> Double.compare(TenetBook.awake(b).num("value"), TenetBook.awake(a).num("value")));
        List<RelicGenome> out = new ArrayList<>();
        for (RelicGenome g : sorted) {
            List<String> fx = effects(TenetBook.awake(g));
            boolean doubled = false;
            for (String f : fx) if (held.contains(f)) doubled = true;
            for (RelicGenome w : worn) if (w.seed() == g.seed()) doubled = true;
            if (doubled) continue;
            held.addAll(fx);
            out.add(g);
        }
        return out;
    }

    private static List<String> effects(Tenet t) {
        List<String> fx = new ArrayList<>();
        if (!t.str("effect").isEmpty()) fx.add(t.str("effect"));
        if (!t.str("effect2").isEmpty()) fx.add(t.str("effect2"));
        return fx;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        HEARD.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SONGS.clear();
        HEARD.clear();
    }

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, BlockPos pos, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        if (m.shape == null || !m.shape.ok()) return;
        List<RelicGenome> relics = stalls(level, m.shape);
        notes.add(Txt.of("works.relicforge.note.choir_stalls", (double) relics.size(), (double) m.shape.size()));
        notes.add(Txt.of("works.relicforge.note.choir_reach", (double) Math.round(GrandRules.choirRadius(relics.size()))));
        notes.add(Txt.of("works.relicforge.note.choir_upkeep", upkeep(relics)));
    }
}
