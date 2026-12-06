package com.jams.relicforge.blight.annex;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.annex.Attention;
import com.jams.relicforge.core.blight.annex.KeyRisk;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Attention at work (part 5, section 5.1; step 3). The noise players make goes onto their region's meter; once a
 * second the meter rises and each stage it crosses changes what the Annex does:
 * <ul>
 *   <li>25, Noticed: more prints, and printed creatures that have nobody to fight drift toward the party.</li>
 *   <li>50, Hunted: a Hunter team is printed to track the party down; the Masts point at you.</li>
 *   <li>75, Purge: a wall of lit Blueprint lines crosses the region, then another a quarter turn round, and so on. Under
 *       cover (a roof over your head) or in a Lantern's bubble it passes you by; in the open it cuts you.</li>
 *   <li>100, Collapse: the region falls in from the Ward toward the Beachhead over three minutes. Past the edge is death;
 *       anyone still there at the end dies, and their haul with them.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Pressure {
    private Pressure() {}

    /** In a Hunter's persistent data: its region's cell. */
    static final String HUNTER = "relicforge_annex_hunter";

    /** Once a second, for a region with players in it. */
    static void second(ServerLevel annex, Breaches b, Breaches.Region r, List<ServerPlayer> here, long now) {
        boolean sneaking = !here.isEmpty() && here.stream().allMatch(Player::isShiftKeyDown);
        boolean sheltered = !here.isEmpty() && here.stream().allMatch(p -> r.inBubble(p.position(), now));
        if (r.collapsed) {
            // It's gone: nobody stands in a fallen region (a late arrival, or someone logging back in).
            for (ServerPlayer p : List.copyOf(here)) if (!p.isCreative()) p.hurt(annex.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
            return;
        }
        Attention.Stage before = r.attention.stage();
        // Marks (step 7c): two or more on anyone here and the Annex hears them sooner.
        double marked = 1;
        for (ServerPlayer p : here) marked = Math.max(marked, com.jams.relicforge.core.rank.Grafts.attentionRate(com.jams.relicforge.blight.Marks.of(p)));
        r.attention.second(now, sneaking, sheltered, (r.blind ? CROWN_BLIND : 1) * (r.has(KeyRisk.SWIFT) ? 2 : 1) * marked);
        // Every stage crossed this second (one at a time in play; a debug jump crosses several).
        for (Attention.Stage s : Attention.Stage.values())
            if (s.ordinal() > before.ordinal() && s.ordinal() <= r.attention.stage().ordinal()) reach(annex, r, here, s, now);
        Attention.Stage stage = r.attention.stage();
        if (stage.ordinal() >= Attention.Stage.NOTICED.ordinal()) patrol(annex, r, here);
        if (stage.ordinal() >= Attention.Stage.HUNTED.ordinal()) {
            hunt(annex, r, here);
            if (now % 60 < 20) masts(annex, r, here);
        }
        if (r.has(KeyRisk.CHOIR)) choir(annex, r, here);
        if (r.has(KeyRisk.SECOND_MIND)) secondMind(annex, b, r, here, now);
        if (r.purgeStart >= 0) purge(annex, r, here, now);
        if (r.collapseStart >= 0) collapse(annex, b, r, here, now);
        districts(r, here);
        com.jams.relicforge.network.AnnexPacket state = packet(r);
        for (ServerPlayer p : here) com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p), state);
    }

    /** What a player in the region is sent each second: its Attention, and where its Purge and Collapse are. */
    static com.jams.relicforge.network.AnnexPacket packet(Breaches.Region r) {
        int[] c = AnnexRegions.centre(r.cell);
        com.jams.relicforge.core.blight.annex.AnnexPlan.Site main = r.plan().main();
        return new com.jams.relicforge.network.AnnexPacket((float) r.attention.value(), c[0], c[1],
                (float) Attention.purgeAngle(r.plan().heart(), r.purgeN), r.purgeStart, r.collapseStart, (float) Cataclysm.angle(r), r.risks,
                main == null ? -1 : main.kind().ordinal(), main == null ? 0 : c[0] + main.yard().x(), main == null ? 0 : c[1] + main.yard().z());
    }

    /** A stage is crossed: everyone in the region is told, and what it brings begins. */
    private static void reach(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here, Attention.Stage s, long now) {
        String key = "annex.relicforge.stage." + s.name().toLowerCase(java.util.Locale.ROOT);
        for (ServerPlayer p : here) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 50, 20));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.translatable(key)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.translatable(key + ".sub")));
            // P4: the title and its subtitle are the whole of it (the paragraph that repeated them in chat is gone).
            // Heard by each of the party once, not once per player by everyone near.
            p.playNotifySound(s == Attention.Stage.COLLAPSE ? SoundEvents.WARDEN_EMERGE : SoundEvents.SCULK_SHRIEKER_SHRIEK,
                    SoundSource.HOSTILE, 2f, 0.5f);
        }
        switch (s) {
            case HUNTED -> printHunters(annex, r, here);
            case PURGE -> {
                if (r.purgeStart < 0) {
                    r.purgeStart = now;
                    r.purgeN = 0;
                }
                printHunters(annex, r, here); // the second team, with the first Purge
            }
            case COLLAPSE -> {
                if (r.collapseStart < 0) r.collapseStart = now;
            }
            default -> {
            }
        }
    }

    // --- Noticed: patrols ----------------------------------------------------------------------------------------

    /** Printed creatures with nobody to fight drift toward the nearest of the party. */
    private static void patrol(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here) {
        long hive = Breaches.hive(r.cell), now = annex.getGameTime();
        List<ServerPlayer> open = here.stream().filter(p -> !r.inBubble(p.position(), now)).toList();
        if (open.isEmpty()) return;
        net.minecraft.world.phys.AABB box = open.get(0).getBoundingBox();
        for (ServerPlayer p : open) box = box.minmax(p.getBoundingBox());
        for (Mob m : annex.getEntitiesOfClass(Mob.class, box.inflate(64, 24, 64), m -> {
            Blight.State s = Blight.get(m);
            return s != null && s.hive() == hive && m.getTarget() == null && m.getNavigation().isDone();
        })) {
            ServerPlayer p = nearest(open, m);
            if (p.distanceToSqr(m) > 64 * 64) continue;
            // Hunted (step 5): it always knows where you are; anything near comes straight for you.
            if (r.has(KeyRisk.HUNTED) && p.distanceToSqr(m) < HUNTED_NEAR * HUNTED_NEAR) {
                m.setTarget(p);
                continue;
            }
            m.getNavigation().moveTo(p.getX() + annex.getRandom().nextInt(17) - 8, p.getY(), p.getZ() + annex.getRandom().nextInt(17) - 8, 0.9);
        }
    }

    // --- key risks (step 5) ------------------------------------------------------------------------------------------

    /** Hunted: how near a creature with nothing to fight knows where you are. */
    static final double HUNTED_NEAR = 32;
    /** Choir: how far one creature's screech carries. */
    static final double CHOIR_REACH = 40;
    /** Second Mind: how much stronger than the region it is, and how long after the party lands it wakes. */
    static final int MIND_STRAIN = 60, MIND_WAKES = 60 * 20;

    /** In a creature's persistent data: it has screeched (Choir), or was woken by one that did; it won't again. */
    static final String SCREECHED = "relicforge_annex_screeched";

    /**
     * Choir: a creature that finds one of the party screeches once, and everything within {@link #CHOIR_REACH} of it with
     * nothing to fight comes for that player (and stays quiet itself, so one alert spreads once, not on and on).
     */
    private static void choir(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here) {
        long now = annex.getGameTime();
        List<ServerPlayer> open = here.stream().filter(p -> !r.inBubble(p.position(), now)).toList();
        if (open.isEmpty()) return;
        net.minecraft.world.phys.AABB box = open.get(0).getBoundingBox();
        for (ServerPlayer p : open) box = box.minmax(p.getBoundingBox());
        int screeches = 0;
        for (Mob m : annex.getEntitiesOfClass(Mob.class, box.inflate(64, 32, 64), m -> AnnexLife.annexBorn(m) && m.isAlive()
                && !m.getPersistentData().getBoolean(SCREECHED) && m.getTarget() instanceof ServerPlayer p && open.contains(p) && at(r, m))) {
            ServerPlayer p = (ServerPlayer) m.getTarget();
            m.getPersistentData().putBoolean(SCREECHED, true);
            for (Mob o : annex.getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(CHOIR_REACH, 16, CHOIR_REACH),
                    o -> o != m && o.getTarget() == null && AnnexLife.annexBorn(o) && o.distanceToSqr(m) <= CHOIR_REACH * CHOIR_REACH)) {
                o.setTarget(p);
                o.getPersistentData().putBoolean(SCREECHED, true);
            }
            if (screeches++ < 2) annex.playSound(null, m.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 2.5f, 1.3f);
        }
    }

    private static boolean at(Breaches.Region r, net.minecraft.world.entity.Entity e) {
        return AnnexRegions.cell(e.getBlockX(), e.getBlockZ()) == r.cell;
    }

    /**
     * Second Mind: a minute after the party lands, a Construct far stronger than the region's wakes out of sight of them,
     * and hunts the nearest of the party from then on, wherever they are. Made once: killed, it stays dead.
     */
    private static void secondMind(ServerLevel annex, Breaches b, Breaches.Region r, List<ServerPlayer> here, long now) {
        List<ServerPlayer> open = here.stream().filter(p -> !p.isCreative() && !p.isSpectator() && !r.inBubble(p.position(), now)).toList();
        if (!r.mindMade) {
            if (open.isEmpty() || r.landed < 0 || now - r.landed < MIND_WAKES) return;
            ServerPlayer p = open.get(annex.getRandom().nextInt(open.size()));
            BlockPos bed = AnnexLife.bed(annex, r, p, 40, 96);
            if (bed == null) return;
            Mob m = AnnexLife.construct(annex, r, bed, MIND_STRAIN, true);
            if (m == null) return;
            m.getPersistentData().putInt(HUNTER, r.cell);
            m.setPersistenceRequired();
            var follow = m.getAttribute(Attributes.FOLLOW_RANGE);
            if (follow != null) follow.setBaseValue(Math.max(follow.getBaseValue(), 256));
            m.setCustomName(Component.translatable("annex.relicforge.second_mind"));
            m.setTarget(p);
            r.mind = m.getUUID();
            r.mindMade = true;
            b.setDirty();
            for (ServerPlayer q : here) {
                // P4: a banner and the roar, not chat.
                com.jams.relicforge.juice.Juice.banner(q, Component.translatable("annex.relicforge.second_mind"), null, 0xFF4A3A, null);
                q.playNotifySound(SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1f, 0.6f);
            }
            return;
        }
        if (r.mind == null || open.isEmpty() || !(annex.getEntity(r.mind) instanceof Mob m) || !m.isAlive()) return; // unloaded, or dying
        if (m.getTarget() != null && m.getTarget().isAlive()) return;
        ServerPlayer near = nearest(open, m);
        m.setTarget(near);
        m.getNavigation().moveTo(near, 1.1);
    }

    /** The Second Mind is killed: its region forgets it (it isn't made again). */
    @SubscribeEvent
    public static void onMindDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof com.jams.relicforge.entity.AnnexConstruct c) || c.level().isClientSide) return;
        Breaches b = Breaches.of(c.getServer());
        // Its pay (step 7), if a player (or their pet) killed it: a Kernel Shard now and then, a Second Mind's prize.
        net.minecraft.world.entity.Entity killer = event.getSource().getEntity();
        boolean byPlayer = killer instanceof net.minecraft.world.entity.player.Player
                || killer instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwner() instanceof net.minecraft.world.entity.player.Player;
        if (byPlayer && c.errandOf() < 0 && c.level() instanceof ServerLevel sl) { // a Courier (mid-game spine) pays its own way
            Breaches.Region at = null;
            for (Breaches.Region r : b.regions()) if (c.getUUID().equals(r.mind)) at = r; // the Mind hunts wherever they are
            boolean mind = at != null;
            if (at == null) at = b.at(c.blockPosition());
            if (at != null) AnnexPay.construct(sl, at, c.position(), mind, c.getRandom().nextLong(), c.genome());
        }
        for (Breaches.Region r : b.regions())
            if (c.getUUID().equals(r.mind)) {
                r.mind = null;
                b.setDirty();
            }
    }

    // --- Hunted: Hunters and Masts -------------------------------------------------------------------------------

    /** A Hunter team: 3 to 6 prints, 30 strain over the region's, out of sight of the party, tracking it from then on. */
    static void printHunters(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here) {
        if (here.isEmpty()) return;
        int team = 3 + Math.min(3, r.tier / 3);
        // Never more than two teams' worth out at once (a party that keeps coming back to 75 doesn't stack them).
        r.hunters.removeIf(id -> !(annex.getEntity(id) instanceof Mob m) || !m.isAlive());
        team = Math.min(team, 2 * (3 + Math.min(3, r.tier / 3)) - r.hunters.size());
        int made = 0;
        for (int tries = 0; made < team && tries < team * 4; tries++) {
            ServerPlayer p = here.get(annex.getRandom().nextInt(here.size()));
            BlockPos bed = AnnexLife.bed(annex, r, p, 24, 72);
            if (bed == null) continue;
            // One of each team a Construct (step 4c), where the region has room for it.
            Mob m = made == 0 ? AnnexLife.construct(annex, r, bed, 30) : null;
            if (m == null) m = AnnexLife.print(annex, r, bed, 30);
            if (m == null) continue;
            m.getPersistentData().putInt(HUNTER, r.cell);
            m.setPersistenceRequired();
            var follow = m.getAttribute(Attributes.FOLLOW_RANGE);
            if (follow != null) follow.setBaseValue(Math.max(follow.getBaseValue(), 128));
            m.setTarget(p);
            r.hunters.add(m.getUUID());
            made++;
        }
    }

    /** Hunters without a quarry take the nearest of the party, wherever they are in the region. */
    private static void hunt(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here) {
        long now = annex.getGameTime();
        List<ServerPlayer> open = here.stream().filter(p -> !r.inBubble(p.position(), now)).toList();
        if (open.isEmpty()) return;
        for (java.util.UUID id : List.copyOf(r.hunters)) {
            if (!(annex.getEntity(id) instanceof Mob m) || !m.isAlive()) {
                if (annex.getEntity(id) == null) continue; // unloaded: kept
                r.hunters.remove(id);
                continue;
            }
            if (m.getTarget() != null && m.getTarget().isAlive()) continue;
            ServerPlayer near = nearest(open, m);
            m.setTarget(near);
            m.getNavigation().moveTo(near, 1.1);
        }
    }

    /** Takes a region's Hunters away (it closed, or the party came back for a cache and it calmed). */
    static void dismiss(ServerLevel annex, Breaches.Region r) {
        for (java.util.UUID id : r.hunters) if (annex.getEntity(id) instanceof Mob m) m.discard();
        if (r.mind != null && annex.getEntity(r.mind) instanceof Mob m) m.discard();
        r.hunters.clear();
    }

    private static ServerPlayer nearest(List<ServerPlayer> ps, Mob m) {
        ServerPlayer near = ps.get(0);
        for (ServerPlayer q : ps) if (q.distanceToSqr(m) < near.distanceToSqr(m)) near = q;
        return near;
    }

    /** The Masts point at you: a line of light from the nearest Mast's crown to each of the party. */
    private static void masts(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here) {
        int[] c = AnnexRegions.centre(r.cell);
        DustParticleOptions dust = dust(1.6f);
        for (ServerPlayer p : here) {
            if (r.inBubble(p.position(), annex.getGameTime())) continue;
            Vec3 from = null;
            double best = 160 * 160;
            for (AnnexPlan.Yard y : r.plan().yards()) {
                if (y.kind() != AnnexPlan.Kind.MAST) continue;
                Vec3 top = new Vec3(c[0] + y.x() + 0.5, y.floor() + 24, c[1] + y.z() + 0.5);
                double d = top.distanceToSqr(p.position());
                if (d < best) {
                    best = d;
                    from = top;
                }
            }
            if (from == null) continue;
            Vec3 to = p.position().add(0, 1, 0), step = to.subtract(from);
            SceneFx.tintTo(p, 0x2E9BFF, SceneVerb.TRAIL, SceneLook.MILL_SPARK, from, to, 0.45f, (int) Math.max(1, Math.min(8, step.length() / 12))); // was a line of dust
        }
    }

    // --- Purge ---------------------------------------------------------------------------------------------------

    private static void purge(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here, long now) {
        int radius = AnnexRegions.RADIUS;
        long t = now - r.purgeStart;
        int crossing = Attention.purgeTicks(radius);
        if (t > crossing) {
            // This one is past; the next sets off after a pause, a quarter turn round.
            if (t > crossing + Attention.PURGE_GAP) {
                r.purgeStart = now;
                r.purgeN++;
            }
            return;
        }
        double angle = Attention.purgeAngle(r.plan().heart(), r.purgeN), at = Attention.purgeAt(radius, t);
        int[] c = AnnexRegions.centre(r.cell);
        double ax = Math.cos(angle), az = Math.sin(angle);
        // The wall itself is drawn by the client (client.blight.AnnexFx, rf276) from what it's sent each second.
        for (ServerPlayer p : here) {
            double x = p.getX() - c[0], z = p.getZ() - c[1];
            if (!Attention.inWall(x, z, angle, at) || p.isCreative() || p.isSpectator()) continue;
            if (r.inBubble(p.position(), now) || covered(annex, p)) continue;
            float hurt = 6 + r.strain() * 0.04f;
            p.hurt(annex.damageSources().magic(), hurt);
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 3));
            SceneFx.play(annex, SceneVerb.FLICKER, SceneLook.MILL_SPARK, new Vec3(p.getX(), p.getY() + 1, p.getZ()), 0.75f, 10); // was ELECTRIC_SPARK
            p.displayClientMessage(Component.translatable("annex.relicforge.purge_caught"), true);
        }
    }

    /** Under cover: a solid block over your head within eight. */
    private static boolean covered(ServerLevel annex, ServerPlayer p) {
        BlockPos head = BlockPos.containing(p.getX(), p.getEyeY(), p.getZ());
        for (int up = 1; up <= 8; up++) {
            BlockState s = annex.getBlockState(head.above(up));
            if (s.isSolidRender(annex, head.above(up)) || s.blocksMotion()) return true;
        }
        return false;
    }

    // --- Collapse ------------------------------------------------------------------------------------------------

    private static void collapse(ServerLevel annex, Breaches b, Breaches.Region r, List<ServerPlayer> here, long now) {
        long t = now - r.collapseStart;
        double edge = Attention.edge(AnnexRegions.RADIUS, t);
        int[] c = AnnexRegions.centre(r.cell);
        // The fog is drawn by the client (client.blight.AnnexFx, rf276). Past its edge nothing living lasts: you
        // are smothered, and what was printed there comes apart (Constructs, not living, wait in it).
        for (ServerPlayer p : here) {
            double x = p.getX() - c[0], z = p.getZ() - c[1], d = Math.sqrt(x * x + z * z);
            if (p.isCreative() || p.isSpectator()) continue;
            if (d > edge) {
                p.hurt(annex.damageSources().magic(), 6);
                p.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 2));
                p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0));
                p.displayClientMessage(Component.translatable("annex.relicforge.collapse_caught"), true);
            }
            if (Math.abs(d - edge) < 96) {
                for (net.minecraft.world.entity.LivingEntity e : annex.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                        p.getBoundingBox().inflate(96, 48, 96), e -> !(e instanceof Player) && !(e instanceof com.jams.relicforge.entity.AnnexConstruct)
                                && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand)
                                && e.isAlive() && Math.hypot(e.getX() - c[0], e.getZ() - c[1]) > edge + 1)) {
                    SceneFx.play(annex, SceneVerb.PUFF, SceneLook.MILL_SPARK, new Vec3(e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ()), 0.45f, 4); // was LARGE_SMOKE
                    // A pet or a mount is smothered as its owner is (it can still be led out); the rest die in it.
                    boolean kept = (e instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null)
                            || e.hasExactlyOnePlayerPassenger() || e.isVehicle();
                    if (kept) {
                        e.hurt(annex.damageSources().magic(), 6);
                        e.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 2));
                    } else e.kill();
                }
            }
        }
        Cataclysm.second(annex, r, here, edge, now);
        if (edge <= 0) {
            Cataclysm.forget(r);
            // It's gone: anyone still here goes with it.
            for (ServerPlayer p : List.copyOf(here)) if (!p.isCreative() && !p.isSpectator()) p.hurt(annex.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
            r.collapseStart = -1;
            r.collapsed = true;
            b.setDirty();
        }
    }

    // --- noise ---------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (event.isCanceled() || !(event.getEntity().level() instanceof ServerLevel level) || !level.dimension().equals(Breaches.ANNEX)) return;
        boolean blightHurt = AnnexLife.annexBorn(event.getEntity()) && event.getSource().getEntity() instanceof Player;
        boolean playerHurt = event.getEntity() instanceof Player && event.getSource().getEntity() instanceof net.minecraft.world.entity.LivingEntity l && AnnexLife.annexBorn(l);
        if (blightHurt || playerHurt) noise(level, event.getEntity().blockPosition(), Attention.Noise.HIT);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity().level() instanceof ServerLevel level) || !level.dimension().equals(Breaches.ANNEX)) return;
        if (AnnexLife.annexBorn(event.getEntity())) noise(level, event.getEntity().blockPosition(), Attention.Noise.KILL);
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(Breaches.ANNEX)) return;
        Vec3 at = event.getExplosion().getPosition();
        noise(level, BlockPos.containing(at), Attention.Noise.EXPLOSION);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(Breaches.ANNEX)) return;
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(event.getState().getBlock()).getPath();
        if (!id.startsWith("blight_") || event.getState().is(ModBlocks.BLIGHT_KNOT.get())) return; // a site's knots are its own business
        Breaches.Region r = Breaches.of(level.getServer()).at(event.getPos());
        if (r == null || r.placed.containsKey(event.getPos().asLong())) return;
        if (event.getState().is(ModBlocks.BLIGHT_PIPE.get()) && r.attention.cut(level.getGameTime())) {
            // A cut conduit: the Annex hears less for a while (once a minute; another cut so soon is only noise).
            event.getPlayer().displayClientMessage(Component.translatable("annex.relicforge.conduit_cut"), true);
        } else {
            noise(level, event.getPos(), Attention.Noise.BREAK);
        }
    }

    private static void noise(ServerLevel level, BlockPos at, Attention.Noise n) {
        Breaches.Region r = Breaches.of(level.getServer()).at(at);
        if (r == null || r.inBubble(at, level.getGameTime())) return;
        int[] c = AnnexRegions.centre(r.cell);
        // The Index Cloisters are the quiet district: loud there, and everything hears.
        boolean cloister = r.plan().district(at.getX() - c[0], at.getZ() - c[1]) == AnnexPlan.District.INDEX_CLOISTERS;
        r.attention.noise(n, cloister ? INDEX_NOISE : 1);
        AnnexSites.heard(r, at, n.amount * (cloister ? INDEX_NOISE : 1));
    }

    /** How fast Attention rises once the region's Crown is blinded (design section 5.1: "blinding Crowns slow it"). */
    static final double CROWN_BLIND = 0.75;

    /** How much louder noise is in the Index Cloisters. */
    static final double INDEX_NOISE = 1.5;

    /** The district each player was last in (step 4), so crossing into another names it once. */
    private static final java.util.Map<java.util.UUID, AnnexPlan.District> WHERE = new java.util.HashMap<>();

    /** Someone arrived in a region: the first district they walk into is named again. */
    static void arrived(ServerPlayer p) {
        WHERE.remove(p.getUUID());
    }

    /** The server stopped: who was where is forgotten. */
    static void clearAll() {
        WHERE.clear();
        Cataclysm.clearAll();
    }

    /** Names the district a player has just crossed into, over the hotbar; the Beachhead and the ring are no district's. */
    private static void districts(Breaches.Region r, List<ServerPlayer> here) {
        int[] c = AnnexRegions.centre(r.cell);
        AnnexPlan plan = r.plan();
        for (ServerPlayer p : here) {
            int x = p.getBlockX() - c[0], z = p.getBlockZ() - c[1];
            if (Math.hypot(x, z) < AnnexPlan.RING + AnnexPlan.CAUSEWAY || plan.causeway(x, z)) continue;
            AnnexPlan.District d = plan.district(x, z);
            if (WHERE.put(p.getUUID(), d) == d) continue;
            p.displayClientMessage(Component.translatable(d.key()).withStyle(net.minecraft.ChatFormatting.AQUA)
                    .append(Component.literal("  "))
                    .append(Component.translatable(d.key() + ".hint").withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC)), true);
        }
    }

    private static DustParticleOptions dust(float size) {
        int c = Aspect.ANNEX.colour;
        return new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), size);
    }

    /** The players in a region (alive, not spectating). */
    static List<ServerPlayer> in(ServerLevel annex, Breaches.Region r) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : annex.players())
            if (!p.isSpectator() && p.isAlive() && AnnexRegions.cell(p.getBlockX(), p.getBlockZ()) == r.cell) out.add(p);
        return out;
    }
}
