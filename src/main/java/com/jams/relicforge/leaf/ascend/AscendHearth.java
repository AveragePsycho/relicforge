package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.party.Crews;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Hearthbound (New Leaf, a new Path with its Illumination; depth pass step 5e). The rule: within reach of home (where
 * you'd wake: your bed or anchor, in this world) everything you deal lands two fifths harder; away from it, a fifth
 * softer. With no home in this world, you are always away. Branches: Homestead (Hearth Mend, Barricade, Watchful Home;
 * Keep: near your home nothing breaks blocks, no creeper, no Enderman), Long Tether (Wide Hearth, Homesick; Hearth
 * Lantern: a lantern in your off hand makes wherever you stand home), Hospitality (Welcome Mat, Shared Table; Open
 * Door: crewmates near your home hit harder too). Trials: a hundred kills near home, a boss beaten far from it, five
 * hundred blocks placed near it, three crewmates at your home at once.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendHearth {
    private AscendHearth() {}

    static final int EMBER = 0xC8743A;
    /** Wide Hearth: home's reach. Homesick: away from home, what you deal. */
    static final double WIDE_HEARTH = 128, HOMESICK = 0.9;
    /** Barricade: near home, what you take. Shared Table: what crewmates near your home take. Open Door: what they deal. */
    static final double BARRICADE = 0.85, SHARED_TABLE = 0.9, OPEN_DOOR = 1.2;
    /** Watchful Home: monsters this near you, near home, glow. */
    static final double WATCH_RANGE = 24;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.HEARTHBOUND, id);
    }

    /** Where {@code p}'s home is in their world now (a carried lantern with Hearth Lantern: where they stand), or null. */
    static Vec3 home(ServerPlayer p) {
        if (has(p, "hearth_lantern") && (p.getOffhandItem().is(Items.LANTERN) || p.getOffhandItem().is(Items.SOUL_LANTERN))) return p.position();
        BlockPos bed = p.getRespawnPosition();
        if (bed == null || !p.getRespawnDimension().equals(p.level().dimension())) return null;
        return Vec3.atCenterOf(bed);
    }

    static double reach(ServerPlayer p) {
        return has(p, "wide_hearth") ? WIDE_HEARTH : PathRules.HEARTH_RANGE;
    }

    /** Whether {@code at} lies within reach of {@code p}'s home. */
    static boolean near(ServerPlayer p, Vec3 at) {
        Vec3 h = home(p);
        double r = reach(p);
        return h != null && h.distanceToSqr(at) <= r * r;
    }

    /** Hearthbound walkers in {@code level} whose home holds {@code at} (with {@code id} taken, if not null). */
    private static java.util.List<ServerPlayer> homesAt(ServerLevel level, Vec3 at, String id) {
        java.util.List<ServerPlayer> out = new java.util.ArrayList<>();
        for (ServerPlayer p : level.players())
            if (AscendKit.walks(p, Path.HEARTHBOUND) && (id == null || has(p, id)) && near(p, at)) out.add(p);
        return out;
    }

    /** A Hearthbound crewmate of {@code p} (not {@code p}) whose home holds where {@code p} stands, with {@code id}. */
    private static boolean hosted(ServerPlayer p, String id) {
        for (ServerPlayer o : Crews.mates(p)) if (o != p && o.level() == p.level() && has(o, id) && near(o, p.position())) return true;
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        float f = 1;
        if (victim instanceof ServerPlayer p) {
            if (has(p, "barricade") && near(p, p.position())) f *= (float) BARRICADE;
            if (hosted(p, "shared_table")) f *= (float) SHARED_TABLE;
        }
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim) {
            if (AscendKit.walks(p, Path.HEARTHBOUND))
                f *= (float) (near(p, p.position()) ? PathRules.HEARTH_NEAR : has(p, "homesick") ? HOMESICK : PathRules.HEARTH_FAR);
            else if (hosted(p, "open_door")) f *= (float) OPEN_DOOR;
        }
        if (f != 1) event.setAmount(event.getAmount() * f);
    }

    /** Keep: near a walker's home, explosions take no blocks. */
    @SubscribeEvent
    public static void detonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        event.getAffectedBlocks().removeIf(pos -> !homesAt(level, Vec3.atCenterOf(pos), "keep").isEmpty());
    }

    /** Keep: near a walker's home, no creature takes or breaks blocks. */
    @SubscribeEvent
    public static void griefing(EntityMobGriefingEvent event) {
        if (event.getEntity() == null || !(event.getEntity().level() instanceof ServerLevel level) || event.getEntity() instanceof ServerPlayer) return;
        if (!homesAt(level, event.getEntity().position(), "keep").isEmpty()) event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
    }

    @SubscribeEvent
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && AscendKit.walks(p, Path.HEARTHBOUND) && near(p, Vec3.atCenterOf(event.getPos())))
            AscendService.advance(p, "hearth_build", 1);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (AscendKit.boss(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.HEARTHBOUND)) if (!near(p, p.position())) AscendService.advance(p, "hearth_far", 1);
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k != null && AscendKit.walks(k, Path.HEARTHBOUND) && near(k, k.position())) AscendService.advance(k, "hearth_kills", 1);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 40 != 17) return;
        if (!AscendKit.walks(p, Path.HEARTHBOUND) || !p.isAlive()) return;
        boolean home = near(p, p.position());
        // The hearth's warmth: a few embers off you while you're home.
        if (home && p.level() instanceof ServerLevel level && p.tickCount % 120 == 17)
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, p.getX(), p.getY() + 0.3, p.getZ(), 3, 0.3, 0.1, 0.3, 0.005);
        if (home && has(p, "hearth_mend")) p.heal(1);
        if (home && has(p, "watchful_home"))
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(WATCH_RANGE)))
                if (m instanceof Enemy) m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, false, false));
        int guests = 0;
        for (ServerPlayer o : Crews.mates(p)) {
            if (o == p || o.level() != p.level() || !near(p, o.position())) continue;
            guests++;
            if (has(p, "welcome_mat")) {
                MobEffectInstance r = o.getEffect(MobEffects.REGENERATION);
                if (r == null || r.getDuration() < 30) o.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, 0, false, false));
            }
        }
        if (guests >= 3) AscendService.advance(p, "hearth_crew", 1);
    }
}
