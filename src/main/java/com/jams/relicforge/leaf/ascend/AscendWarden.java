package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.effect.Summons;
import com.jams.relicforge.item.ConjuredWeaponItem;
import com.jams.relicforge.leaf.LeafPaths;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.AnimalTameEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.UUID;

/**
 * The Warden of Beasts Ascendancy (New Leaf depth pass, step 5c). Roots: Kinship, Keeper's Calm, Fed by the Pack.
 * Beastmaster makes tamed creatures fiercer and carries every relic on their bites, Conjurer keeps conjured weapons
 * and sentinels standing, Flock makes summons many and as one. Trials: an elite or boss downed by your allies while
 * you struck nothing for a minute, a hundred kills by allies, five creatures tamed, and a boss down with three allies
 * at your side. Tells: green motes off the allies.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendWarden {
    private AscendWarden() {}

    static final int LEAF = 0x4E9A6A;
    static final double RANGE = 48, NEAR = 16;
    /** Kinship: allies take less. Fed by the Pack: an ally's kill heals you. */
    static final double KINSHIP = 0.9, FED = 0.02;
    /** Quick Fang: tamed blows. Venom Fang: stacks a blow lays. */
    static final double QUICK_FANG = 1.15;
    static final int VENOM_FANG = 2;
    /** Steady Arms: conjured weapons last longer; Standing Arms: as good as for ever. Honed Arms and Arms Ward. */
    static final double STEADY_ARMS = 1.5, HONED_ARMS = 1.15, ARMS_WARD = 0.9;
    static final int STANDING = 20 * 60 * 60 * 24;
    /** Swarm Call: summons live longer. Wingbeat: summon blows. Shelter: summons take less. */
    static final double SWARM_CALL = 1.3, WINGBEAT = 1.1, SHELTER = 0.8;
    /** Murmuration: each other summon of yours this close adds this much to a summon's blow, up to the cap. */
    static final double MURMUR_RANGE = 8, MURMUR = 0.05, MURMUR_MAX = 0.4;
    /** Trials: how long you must have struck nothing; allies at your side for the boss. */
    static final int HANDS_OFF = 1200, BOSS_ALLIES = 3;

    private static final class Live {
        long lastStruck = Long.MIN_VALUE / 2;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.WARDEN_OF_BEASTS, id);
    }

    private static ServerPlayer warden(LivingEntity e) {
        return e instanceof ServerPlayer p && AscendKit.reaches(p, Path.WARDEN_OF_BEASTS) ? p : null;
    }

    // ---- what the game's code asks ----------------------------------------------------------------------------------

    public static int stacks(ServerPlayer p) {
        return has(p, "venom_fang") ? VENOM_FANG : 1;
    }

    public static boolean packLaw(ServerPlayer p) {
        return has(p, "pack_law");
    }

    public static int moreSentinels(LivingEntity caster) {
        ServerPlayer p = warden(caster);
        return p != null && has(p, "sentinel_watch") ? 1 : 0;
    }

    public static int moreSummons(LivingEntity owner) {
        ServerPlayer p = warden(owner);
        return p != null && has(p, "one_more") ? 1 : 0;
    }

    public static int summonLife(LivingEntity owner, int life) {
        ServerPlayer p = warden(owner);
        return p != null && has(p, "swarm_call") ? (int) (life * SWARM_CALL) : life;
    }

    /** A conjured weapon's lifetime for its owner: Steady Arms longer, Standing Arms as good as for ever. */
    public static int armsLife(UUID owner, int life) {
        var server = ServerLifecycleHooks.getCurrentServer();
        ServerPlayer p = owner == null || server == null ? null : warden(server.getPlayerList().getPlayer(owner));
        if (p == null) return life;
        if (has(p, "standing_arms")) return STANDING;
        return has(p, "steady_arms") ? (int) (life * STEADY_ARMS) : life;
    }

    /** The Warden walker {@code e} serves, if they're near. */
    private static ServerPlayer keeper(LivingEntity e) {
        for (ServerPlayer p : e.level().getEntitiesOfClass(ServerPlayer.class, e.getBoundingBox().inflate(RANGE)))
            if (AscendKit.reaches(p, Path.WARDEN_OF_BEASTS) && LeafPaths.serves(e, p)) return p;
        return null;
    }

    // ---- events ------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        float f = 1;
        if (!(victim instanceof ServerPlayer)) {
            ServerPlayer k = keeper(victim);
            if (k != null) {
                if (has(k, "kinship")) f *= (float) KINSHIP;
                if (Summons.serves(victim, k) && has(k, "shelter")) f *= (float) SHELTER;
            }
        } else if (victim instanceof ServerPlayer p && p.getMainHandItem().getItem() instanceof ConjuredWeaponItem && has(p, "arms_ward"))
            f *= (float) ARMS_WARD;
        var src = event.getSource().getEntity();
        if (src instanceof ServerPlayer p && p != victim && AscendKit.walks(p, Path.WARDEN_OF_BEASTS)) {
            LIVE.of(p).lastStruck = p.level().getGameTime();
            if (event.getSource().getDirectEntity() == p && p.getMainHandItem().getItem() instanceof ConjuredWeaponItem && has(p, "honed_arms"))
                f *= (float) HONED_ARMS;
        } else if (src instanceof LivingEntity ally && !(src instanceof ServerPlayer)) {
            ServerPlayer k = keeper(ally);
            if (k != null) {
                if (ally instanceof TamableAnimal && has(k, "quick_fang")) f *= (float) QUICK_FANG;
                if (Summons.serves(ally, k)) {
                    if (has(k, "wingbeat")) f *= (float) WINGBEAT;
                    if (has(k, "murmuration")) {
                        int others = 0;
                        for (Mob m : ally.level().getEntitiesOfClass(Mob.class, ally.getBoundingBox().inflate(MURMUR_RANGE)))
                            if (m != ally && Summons.serves(m, k)) others++;
                        f *= (float) (1 + Math.min(MURMUR_MAX, MURMUR * others));
                    }
                }
            }
        }
        if (f != 1) event.setAmount(event.getAmount() * f);
    }

    @SubscribeEvent
    public static void tamed(AnimalTameEvent event) {
        if (event.getTamer() instanceof ServerPlayer p && AscendKit.walks(p, Path.WARDEN_OF_BEASTS)) AscendService.advance(p, "warden_tame", 1);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        long now = dead.level().getGameTime();
        if (event.getSource().getEntity() instanceof LivingEntity ally && !(ally instanceof ServerPlayer)) {
            ServerPlayer k = keeper(ally);
            if (k != null) {
                AscendService.advance(k, "warden_allies", 1);
                if (has(k, "fed_by_the_pack")) k.heal((float) (k.getMaxHealth() * FED));
                if ((AscendKit.elite(dead) || AscendKit.boss(dead)) && now - LIVE.of(k).lastStruck >= HANDS_OFF)
                    AscendService.advance(k, "warden_hands_off", 1);
            }
        }
        if (AscendKit.boss(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.WARDEN_OF_BEASTS)) {
                int allies = 0;
                for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(24))) if (m.isAlive() && LeafPaths.serves(m, p)) allies++;
                if (allies >= BOSS_ALLIES) AscendService.advance(p, "warden_boss", 1);
            }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (!AscendKit.walks(p, Path.WARDEN_OF_BEASTS)) return;
        boolean bond = has(p, "strong_bond"), leash = has(p, "leash_snap");
        if (!bond && !leash) return;
        for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(NEAR))) {
            if (!(m instanceof TamableAnimal t) || !t.isOwnedBy(p)) continue;
            if (bond && m.getHealth() < m.getMaxHealth()) m.heal(1);
            if (leash) m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 0, false, false));
        }
    }
}
