package com.jams.relicforge.withheld.cradle;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.CradleRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.withheld.CradleRules;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.interstice.IntersticeRegistry;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.support.Allies;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cat's Cradle in play (core.rite.CradleRite, Withheld Index S4). A cast ties one end of a strand to what the bearer
 * aims at (a creature, or the face of a block); the next ties the other. The bearer and their side walk on strands
 * (sneak to drop through); a creature on a strand can't get farther than its length from the other end, and shares
 * half of every hit with it. A cast at a strand plucks it, a sneak-cast cuts it. From Fabled, a loop of three strands
 * or more is a figure: a foe inside it can't step out. At Mythic strands stay until the bearer goes 64 blocks off.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CradleService {
    private CradleService() {}

    /** One end of a strand: a creature, or a fixed point. */
    record End(@Nullable Entity entity, Vec3 point) {
        Vec3 at() {
            return entity == null ? point : entity.getBoundingBox().getCenter();
        }

        boolean gone() {
            return entity != null && (entity.isRemoved() || entity instanceof LivingEntity l && !l.isAlive());
        }

        Object key() {
            return entity != null ? entity.getUUID() : net.minecraft.core.BlockPos.containing(point).asLong();
        }
    }

    record Strand(ServerLevel level, End a, End b, double length, long until, boolean figures) {}

    record Pending(ServerLevel level, End end, long until) {}

    private static final Map<UUID, List<Strand>> STRANDS = new ConcurrentHashMap<>();
    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();
    /** Foes inside one of a bearer's figures, and where they last stood inside. */
    private static final Map<UUID, Vec3> NETTED = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> SHARING = ThreadLocal.withInitial(() -> false);

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
            int at = aimedStrand(p);
            List<Strand> mine = STRANDS.getOrDefault(p.getUUID(), List.of());
            if (CradleRite.CUT.equals(action) && at >= 0) {
                cut(ctx, p, mine.get(at), rite);
                return Targeting.Hit.none();
            }
            if (CradleRite.PLUCK.equals(action) && at >= 0) {
                pluck(ctx, p, mine.get(at));
                return Targeting.Hit.none();
            }
            End end = aimedEnd(p);
            if (end != null) tie(ctx, p, end, rite);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return CradleRite.actions(aimedStrand(player) >= 0, aimedEnd(player) != null);
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome,
                Rite rite, Map<String, String> view) {
            long now = player.level().getGameTime();
            List<com.jams.relicforge.core.withheld.WithheldPages.Strung> out = new ArrayList<>();
            for (Strand s : STRANDS.getOrDefault(player.getUUID(), List.of())) {
                Vec3 a = s.a().at(), b = s.b().at();
                out.add(new com.jams.relicforge.core.withheld.WithheldPages.Strung(endName(s.a()), endName(s.b()), a.x, a.z, b.x, b.z, s.length(),
                        s.until() < 0 ? -1 : (int) Math.max(0, (s.until() - now + 19) / 20)));
            }
            return com.jams.relicforge.core.withheld.WithheldPages.figures(out, rite.integer("strands", 2), rite.flag("figures"), found(player));
        }

        @Override
        public void apply(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome, Rite rite,
                com.jams.relicforge.core.ui.panel.PanelAction action, Map<String, String> view) {
            String w = action.widget();
            if (!w.startsWith(com.jams.relicforge.core.withheld.WithheldPages.LOOSE)) return;
            List<Strand> mine = STRANDS.get(player.getUUID());
            try {
                int i = Integer.parseInt(w.substring(com.jams.relicforge.core.withheld.WithheldPages.LOOSE.length()));
                if (mine == null || i < 0 || i >= mine.size()) return;
                Strand s = mine.remove(i);
                Vec3 m = s.a().at().add(s.b().at()).scale(0.5);
                RelicSounds.play(s.level(), m.x, m.y, m.z, SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 0.6f, 1.4f);
            } catch (NumberFormatException ignored) {
                // A stale press: that strand is gone.
            }
        }
    };

    /** An end's name for the Figures page: the creature tied there, or a block. */
    static Map<String, Object> endName(End e) {
        if (e.entity() != null) return com.jams.relicforge.withheld.rigging.RiggingService.named(e.entity());
        return com.jams.relicforge.core.ui.panel.Txt.of("panel.relicforge.figures.block");
    }

    /** The figures this player has made (kept on the player, so they carry from relic to relic). */
    static final String FOUND = "relicforge_figures";

    static java.util.Set<String> found(ServerPlayer p) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (net.minecraft.nbt.Tag t : p.getPersistentData().getList(FOUND, net.minecraft.nbt.Tag.TAG_STRING)) out.add(t.getAsString());
        return out;
    }

    static void find(ServerPlayer p, String figure) {
        net.minecraft.nbt.ListTag list = p.getPersistentData().getList(FOUND, net.minecraft.nbt.Tag.TAG_STRING);
        for (net.minecraft.nbt.Tag t : list) if (t.getAsString().equals(figure)) return;
        list.add(net.minecraft.nbt.StringTag.valueOf(figure));
        p.getPersistentData().put(FOUND, list);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), IntersticeRegistry.THRUM.get(), SoundSource.PLAYERS, 0.9f, 1.8f);
    }

    // --- aiming -----------------------------------------------------------------------------------------------

    /** What {@code p} aims at to tie: a creature, else the face of a block, in reach; null for neither. */
    @Nullable
    static End aimedEnd(ServerPlayer p) {
        LivingEntity e = com.jams.relicforge.withheld.rigging.RiggingService.aimedAt(p);
        if (e != null && e.distanceTo(p) <= CradleRules.REACH) return new End(e, e.getBoundingBox().getCenter());
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(CradleRules.REACH)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        return new End(null, hit.getLocation());
    }

    /** The index of {@code p}'s strand their look passes near, in reach, or -1. */
    static int aimedStrand(ServerPlayer p) {
        List<Strand> mine = STRANDS.get(p.getUUID());
        if (mine == null || mine.isEmpty()) return -1;
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        int best = -1;
        double bd = CradleRules.NEAR;
        for (int i = 0; i < mine.size(); i++) {
            Strand s = mine.get(i);
            if (s.level() != p.level()) continue;
            Vec3 a = s.a().at(), b = s.b().at();
            // Sample the strand and take the nearest pass of the look.
            for (int k = 0; k <= 16; k++) {
                Vec3 q = a.add(b.subtract(a).scale(k / 16.0));
                Vec3 to = q.subtract(eye);
                double along = to.dot(look);
                if (along < 0 || along > CradleRules.REACH) continue;
                double off = to.subtract(look.scale(along)).length();
                if (off < bd) {
                    bd = off;
                    best = i;
                }
            }
        }
        return best;
    }

    // --- tying, plucking, cutting ----------------------------------------------------------------------------

    static void tie(CastContext ctx, ServerPlayer p, End end, Rite rite) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        Vec3 at = end.at();
        if (end.entity() instanceof LivingEntity l && CradleFx.foe(p, l)) EffectRunner.resolve(ctx, List.of(l), l.position(), false);
        Pending first = PENDING.remove(p.getUUID());
        if (first == null || first.until() < now || first.level() != level || first.end().gone()
                || first.end().at().distanceTo(at) > CradleRules.LONGEST || first.end().key().equals(end.key())) {
            PENDING.put(p.getUUID(), new Pending(level, end, now + 400));
            SceneFx.play(level, SceneVerb.TRAIL, SceneLook.THREAD, at, 0.225f, 3); // was CradleFx.STRAND
            RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 0.9f, 1.3f);
            return;
        }
        List<Strand> mine = STRANDS.computeIfAbsent(p.getUUID(), k -> new ArrayList<>());
        while (mine.size() >= rite.integer("strands", 2)) mine.remove(0);
        int life = rite.integer("life", 600);
        double len = Math.max(1, first.end().at().distanceTo(at));
        mine.add(new Strand(level, first.end(), end, len, life < 0 ? -1 : now + life, rite.flag("figures")));
        CradleFx.strand(level, first.end().at(), at, CradleRules.sag(len));
        RelicSounds.play(level, at.x, at.y, at.z, IntersticeRegistry.THRUM.get(), SoundSource.PLAYERS, 0.7f, 1.6f);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/cradle");
    }

    /** A pluck: a thrum stuns every foe on the strand or at its ends, and the relic lands on them. */
    static void pluck(CastContext ctx, ServerPlayer p, Strand s) {
        ServerLevel level = s.level();
        List<LivingEntity> on = on(p, s);
        for (LivingEntity e : on)
            if (!EffectPrimitives.boss(e)) e.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), CradleRules.PLUCK_TICKS, 0, false, true), p);
        if (!on.isEmpty()) EffectRunner.resolve(ctx, on, on.get(0).position(), false);
        Vec3 m = s.a().at().add(s.b().at()).scale(0.5);
        for (int i = 0; i < 3; i++) CradleFx.strand(level, s.a().at(), s.b().at(), (i - 1) * 0.4);
        RelicSounds.play(level, m.x, m.y, m.z, IntersticeRegistry.THRUM.get(), SoundSource.PLAYERS, 1.4f, 0.9f);
    }

    /** A cut: whiplash on both ends, which are yanked together, and the strand is gone. */
    static void cut(CastContext ctx, ServerPlayer p, Strand s, Rite rite) {
        STRANDS.getOrDefault(p.getUUID(), new ArrayList<>()).remove(s);
        Vec3 a = s.a().at(), b = s.b().at();
        EffectSpec lash = EffectSpec.of("damage", "share", rite.num("share", 0.3));
        for (End e : List.of(s.a(), s.b())) {
            if (!(e.entity() instanceof LivingEntity l) || !l.isAlive()) continue;
            Vec3 other = e == s.a() ? b : a;
            if (CradleFx.foe(p, l)) EffectPrimitives.apply(ctx, lash, l, l.position());
            if (!EffectPrimitives.boss(l)) {
                l.setDeltaMovement(other.subtract(l.position()).scale(0.25).add(0, 0.2, 0));
                l.hurtMarked = true;
            }
        }
        Vec3 m = a.add(b).scale(0.5);
        SceneFx.play(s.level(), SceneVerb.BURST, SceneLook.THREAD, m, 0.45f, 1); // was net.minecraft.core.particles.SWEEP_ATTACK
        RelicSounds.play(s.level(), m.x, m.y, m.z, SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 1.4f, 0.7f);
    }

    /** Foes on a strand: at its ends, or touching it. */
    static List<LivingEntity> on(ServerPlayer p, Strand s) {
        List<LivingEntity> out = new ArrayList<>();
        Vec3 a = s.a().at(), b = s.b().at();
        for (LivingEntity e : s.level().getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(a, b).inflate(1.5), e -> CradleFx.foe(p, e))) {
            Vec3 c = e.getBoundingBox().getCenter();
            double t = CradleRules.along(new double[]{a.x, a.y, a.z}, new double[]{b.x, b.y, b.z}, new double[]{c.x, c.y, c.z});
            if (e.getBoundingBox().inflate(0.6).contains(a.add(b.subtract(a).scale(t)))) out.add(e);
        }
        return out;
    }

    // --- strung things share their hits ---------------------------------------------------------------------

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (SHARING.get() || STRANDS.isEmpty() || !(event.getEntity().level() instanceof ServerLevel level)) return;
        LivingEntity hurt = event.getEntity();
        SHARING.set(true);
        try {
            for (Map.Entry<UUID, List<Strand>> en : STRANDS.entrySet()) {
                if (!(level.getPlayerByUUID(en.getKey()) instanceof ServerPlayer owner)) continue;
                for (Strand s : List.copyOf(en.getValue())) {
                    End other = s.a().entity() == hurt ? s.b() : s.b().entity() == hurt ? s.a() : null;
                    if (other == null || !(other.entity() instanceof LivingEntity o) || !o.isAlive() || !CradleFx.foe(owner, o)) continue;
                    o.hurt(level.damageSources().indirectMagic(hurt, owner), event.getAmount() * (float) CradleRules.SHARE);
                    CradleFx.strand(level, hurt.getBoundingBox().getCenter(), o.getBoundingBox().getCenter(), 0);
                }
            }
        } finally {
            SHARING.set(false);
        }
    }

    // --- the strands each tick -----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || STRANDS.isEmpty() || event.getServer().getTickCount() % 2 != 0) return;
        boolean draw = event.getServer().getTickCount() % 6 == 0;
        for (Map.Entry<UUID, List<Strand>> en : STRANDS.entrySet()) {
            List<Strand> list = en.getValue();
            ServerPlayer owner = event.getServer().getPlayerList().getPlayer(en.getKey());
            list.removeIf(s -> s.a().gone() || s.b().gone() || s.until() >= 0 && s.level().getGameTime() > s.until()
                    || owner == null || owner.level() != s.level() || s.until() < 0 && owner.position().distanceTo(s.a().at()) > CradleRules.LEAVE);
            if (owner == null) continue;
            for (Strand s : list) {
                Vec3 a = s.a().at(), b = s.b().at();
                if (draw) CradleFx.strand(s.level(), a, b, CradleRules.sag(s.length()));
                leash(s.a(), b, s.length());
                leash(s.b(), a, s.length());
                walk(owner, s, a, b);
            }
            if (!list.isEmpty() && list.get(list.size() - 1).figures()) nets(owner, list);
        }
        STRANDS.values().removeIf(List::isEmpty);
    }

    /** A creature end can't get farther than the strand's length from the other end. */
    static void leash(End e, Vec3 other, double len) {
        if (!(e.entity() instanceof LivingEntity l) || EffectPrimitives.boss(l)) return;
        Vec3 off = l.getBoundingBox().getCenter().subtract(other);
        double d = off.length();
        if (d <= len + 1) return;
        Vec3 pull = off.normalize().scale(-Math.min(0.6, (d - len) * 0.2));
        l.setDeltaMovement(l.getDeltaMovement().scale(0.5).add(pull));
        l.hurtMarked = true;
    }

    /** The bearer and their side stand on strands they walk onto (sneaking drops through). */
    static void walk(ServerPlayer owner, Strand s, Vec3 a, Vec3 b) {
        double horiz = Math.hypot(b.x - a.x, b.z - a.z);
        if (horiz < 1 || Math.abs(b.y - a.y) > horiz * 1.2) return;
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(a, b).inflate(1, 2, 1);
        for (Player pl : s.level().getEntitiesOfClass(Player.class, box, pl -> pl == owner || Allies.takesAlong(owner, pl))) {
            if (pl.isShiftKeyDown() || pl.isSpectator() || pl.getAbilities().flying) continue;
            Vec3 feet = pl.position();
            double t = CradleRules.along(new double[]{a.x, a.y, a.z}, new double[]{b.x, b.y, b.z}, new double[]{feet.x, feet.y, feet.z});
            Vec3 q = a.add(b.subtract(a).scale(t)).add(0, -CradleRules.sag(s.length()) * 4 * t * (1 - t), 0);
            if (Math.hypot(feet.x - q.x, feet.z - q.z) > 0.55 || feet.y < q.y - 0.6 || feet.y > q.y + 0.5) continue;
            if (pl.getDeltaMovement().y > 0.05) continue;
            pl.setDeltaMovement(pl.getDeltaMovement().x, 0, pl.getDeltaMovement().z);
            pl.fallDistance = 0;
            pl.setOnGround(true);
            if (pl instanceof ServerPlayer sp) sp.connection.teleport(feet.x, q.y + 0.05, feet.z, sp.getYRot(), sp.getXRot());
        }
    }

    /** Figures: a foe inside a loop of strands (seen from above) can't step out of it. */
    static void nets(ServerPlayer owner, List<Strand> list) {
        Map<Object, Integer> ids = new HashMap<>();
        Map<Integer, Vec3> where = new HashMap<>();
        List<int[]> edges = new ArrayList<>();
        for (Strand s : list) {
            int ia = ids.computeIfAbsent(s.a().key(), k -> ids.size()), ib = ids.computeIfAbsent(s.b().key(), k -> ids.size());
            where.put(ia, s.a().at());
            where.put(ib, s.b().at());
            edges.add(new int[]{ia, ib});
        }
        for (List<Integer> loop : CradleRules.figures(edges)) {
            find(owner, com.jams.relicforge.core.withheld.WithheldPages.figure(loop.size()));
            double[] xs = new double[loop.size()], zs = new double[loop.size()];
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE, minX = 1e9, maxX = -1e9, minZ = 1e9, maxZ = -1e9;
            for (int i = 0; i < loop.size(); i++) {
                Vec3 v = where.get(loop.get(i));
                xs[i] = v.x;
                zs[i] = v.z;
                lo = Math.min(lo, v.y);
                hi = Math.max(hi, v.y);
                minX = Math.min(minX, v.x);
                maxX = Math.max(maxX, v.x);
                minZ = Math.min(minZ, v.z);
                maxZ = Math.max(maxZ, v.z);
            }
            net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(minX - 3, lo - 4, minZ - 3, maxX + 3, hi + 4, maxZ + 3);
            for (LivingEntity e : owner.serverLevel().getEntitiesOfClass(LivingEntity.class, box, e -> CradleFx.foe(owner, e))) {
                boolean in = CradleRules.inside(e.getX(), e.getZ(), xs, zs) && e.getY() >= lo - 3 && e.getY() <= hi + 3;
                Vec3 last = NETTED.get(e.getUUID());
                if (in) {
                    if (last == null) {
                        com.jams.relicforge.advancement.CodeAdvancements.award(owner, "cornerstones/cradle_mythic");
                        RelicSounds.play(owner.level(), e.getX(), e.getY(), e.getZ(), IntersticeRegistry.THRUM.get(), SoundSource.PLAYERS, 0.8f, 0.6f);
                    }
                    NETTED.put(e.getUUID(), e.position());
                } else if (last != null && !EffectPrimitives.boss(e)) {
                    e.teleportTo(last.x, last.y, last.z);
                    e.setDeltaMovement(0, 0, 0);
                    e.hurtMarked = true;
                    SceneFx.play(owner.serverLevel(), SceneVerb.TRAIL, SceneLook.THREAD, new Vec3(e.getX(), e.getY() + 1, e.getZ()), 0.45f, 4); // was CradleFx.STRAND
                }
            }
        }
        if (NETTED.size() > 256) NETTED.clear();
    }

    @SubscribeEvent
    public static void onClone(net.minecraftforge.event.entity.player.PlayerEvent.Clone event) {
        net.minecraft.nbt.CompoundTag old = event.getOriginal().getPersistentData();
        if (old.contains(FOUND)) event.getEntity().getPersistentData().put(FOUND, old.getList(FOUND, net.minecraft.nbt.Tag.TAG_STRING).copy());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STRANDS.remove(event.getEntity().getUUID());
        PENDING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        STRANDS.clear();
        PENDING.clear();
        NETTED.clear();
    }
}
