package com.jams.relicforge.blight.annex;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.annex.Attention;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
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
        r.attention.second(now, sneaking, sheltered, r.blind ? CROWN_BLIND : 1);
        // Every stage crossed this second (one at a time in play; a debug jump crosses several).
        for (Attention.Stage s : Attention.Stage.values())
            if (s.ordinal() > before.ordinal() && s.ordinal() <= r.attention.stage().ordinal()) reach(annex, r, here, s, now);
        Attention.Stage stage = r.attention.stage();
        if (stage.ordinal() >= Attention.Stage.NOTICED.ordinal()) patrol(annex, r, here);
        if (stage.ordinal() >= Attention.Stage.HUNTED.ordinal()) {
            hunt(annex, r, here);
            if (now % 60 < 20) masts(annex, r, here);
        }
        if (r.purgeStart >= 0) purge(annex, r, here, now);
        if (r.collapseStart >= 0) collapse(annex, b, r, here, now);
        districts(r, here);
        for (ServerPlayer p : here) com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p),
                new com.jams.relicforge.network.AnnexPacket((float) r.attention.value()));
    }

    /** A stage is crossed: everyone in the region is told, and what it brings begins. */
    private static void reach(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here, Attention.Stage s, long now) {
        String key = "annex.relicforge.stage." + s.name().toLowerCase(java.util.Locale.ROOT);
        for (ServerPlayer p : here) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 50, 20));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.translatable(key)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.translatable(key + ".sub")));
            annex.playSound(null, p.blockPosition(), s == Attention.Stage.COLLAPSE ? SoundEvents.WARDEN_EMERGE : SoundEvents.SCULK_SHRIEKER_SHRIEK,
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
            m.getNavigation().moveTo(p.getX() + annex.getRandom().nextInt(17) - 8, p.getY(), p.getZ() + annex.getRandom().nextInt(17) - 8, 0.9);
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
            int n = (int) Math.min(40, step.length() / 3);
            for (int i = 0; i <= n; i++) {
                Vec3 q = from.add(step.scale(i / (double) n));
                p.serverLevel().sendParticles(p, dust, true, q.x, q.y, q.z, 1, 0, 0, 0, 0);
            }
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
        DustParticleOptions dust = dust(2.2f);
        for (ServerPlayer p : here) {
            double x = p.getX() - c[0], z = p.getZ() - c[1];
            double along = x * ax + z * az;
            // Draw the wall where it passes near the player: lit lines across and up it.
            if (Math.abs(along - at) < 72) {
                double side = -x * az + z * ax;
                for (int i = -20; i <= 20; i += 4) {
                    for (int h = 0; h <= 24; h += 6) {
                        double s = side + i;
                        double wx = c[0] + ax * at - az * s, wz = c[1] + az * at + ax * s;
                        p.serverLevel().sendParticles(p, dust, true, wx, p.getY() - 4 + h, wz, 1, 0, 0, 0, 0);
                    }
                }
            }
            if (!Attention.inWall(x, z, angle, at) || p.isCreative() || p.isSpectator()) continue;
            if (r.inBubble(p.position(), now) || covered(annex, p)) continue;
            float hurt = 6 + r.plan().strain() * 0.04f;
            p.hurt(annex.damageSources().magic(), hurt);
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 3));
            annex.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 1, p.getZ(), 30, 0.5, 1, 0.5, 0.2);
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
        DustParticleOptions dust = dust(2.4f);
        for (ServerPlayer p : here) {
            double x = p.getX() - c[0], z = p.getZ() - c[1], d = Math.sqrt(x * x + z * z);
            if (p.isCreative() || p.isSpectator()) continue;
            // The edge where it's near you, and the ground falling away past it.
            if (Math.abs(d - edge) < 64) {
                double a0 = Math.atan2(z, x);
                for (int i = -24; i <= 24; i += 2) {
                    double a = a0 + i * 1.5 / Math.max(edge, 1);
                    for (int h = 0; h <= 12; h += 6)
                        p.serverLevel().sendParticles(p, dust, true, c[0] + Math.cos(a) * edge, p.getY() + h, c[1] + Math.sin(a) * edge, 1, 0, 0, 0, 0);
                }
                for (int i = 0; i < 2; i++) {
                    double a = a0 + (annex.getRandom().nextDouble() - 0.5) * 48 / Math.max(edge, 8);
                    double rr = edge + 1 + annex.getRandom().nextDouble() * 6;
                    drop(annex, BlockPos.containing(c[0] + Math.cos(a) * rr, 0, c[1] + Math.sin(a) * rr));
                }
            }
            if (d > edge) {
                p.hurt(annex.damageSources().magic(), 6);
                p.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 2));
                p.displayClientMessage(Component.translatable("annex.relicforge.collapse_caught"), true);
            }
        }
        if (edge <= 0) {
            // It's gone: anyone still here goes with it.
            for (ServerPlayer p : List.copyOf(here)) if (!p.isCreative() && !p.isSpectator()) p.hurt(annex.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
            r.collapseStart = -1;
            r.collapsed = true;
            b.setDirty();
        }
    }

    /**
     * The ground at a column past the Collapse's edge falls in: its top few blocks come away (falling, landing deeper
     * and dropping nothing), leaving a hole. Blocks that hold anything (bodies, rotors, caches), seals and Lanterns stay.
     */
    private static void drop(ServerLevel annex, BlockPos col) {
        if (!annex.isLoaded(col)) return;
        BlockPos top = annex.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, col).below();
        for (int k = 0; k < 4; k++) {
            BlockPos q = top.below(k);
            BlockState s = annex.getBlockState(q);
            if (s.isAir() || s.hasBlockEntity() || s.is(ModBlocks.BLIGHT_SEAL.get()) || s.getBlock() instanceof WardLanternBlock
                    || s.getDestroySpeed(annex, q) < 0 || q.getY() <= annex.getMinBuildHeight() + 2) return;
            annex.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            if (k == 0) {
                FallingBlockEntity f = FallingBlockEntity.fall(annex, q, s);
                f.disableDrop();
                f.dropItem = false;
            }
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
