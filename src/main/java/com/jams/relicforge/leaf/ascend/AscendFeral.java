package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.leaf.LeafPaths;
import com.jams.relicforge.shape.ShapeService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.common.TierSortingRegistry;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The Feral Ascendancy (New Leaf depth pass, step 5c). Roots: Thick Pelt, Night Eyes, Claws Out. Pack runs with tamed
 * wolves and cats, Burrower digs bare-handed, Apex fights in its Metamorph shapes. Trials: two hundred blocks climbed,
 * a hundred kills bare-handed, a thousand blocks dug bare-handed, and a boss's last blow struck bare-handed. Tells:
 * green motes, the pack's growth.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendFeral {
    private AscendFeral() {}

    static final int MOSS = 0x6E8A3A;
    /** Howl: the pack takes less within this range. Pack Hunt: your blows on the pack's quarry. Feeding: a pack kill heals. */
    static final double PACK_RANGE = 24, HOWL = 0.8, PACK_HUNT = 1.15, FEEDING = 0.03;
    /** Stone Claws and Tunneller: how fast bare hands dig. */
    static final double STONE_CLAWS = 1.5, TUNNELLER = 2;
    /** Shape Memory: blows taken in a shape. True Shape: blows dealt in a shape. Bloodied Maw: a bare-handed kill heals. */
    static final double SHAPE_MEMORY = 0.9, TRUE_SHAPE = 1.3, MAW = 0.04;
    /** Trials. */
    static final double CLIMB = 200;

    private static final UUID ALPHA_HEALTH = uuid("ascend/alpha_health"), ALPHA_DAMAGE = uuid("ascend/alpha_damage");

    private static final class Live {
        double lastY = Double.NaN, climbed;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(Player p, String id) {
        return AscendKit.has(p, Path.FERAL, id);
    }

    private static UUID uuid(String name) {
        return UUID.nameUUIDFromBytes(("relicforge:" + name).getBytes(StandardCharsets.UTF_8));
    }

    /** A tamed wolf or cat of {@code p}'s. */
    static boolean pack(LivingEntity e, ServerPlayer p) {
        return (e instanceof Wolf || e instanceof Cat) && ((TamableAnimal) e).isOwnedBy(p);
    }

    /** The Feral walker a tamed wolf or cat belongs to, if they're near. */
    private static ServerPlayer owner(LivingEntity e) {
        if (!(e instanceof Wolf || e instanceof Cat) || !(((TamableAnimal) e).getOwner() instanceof ServerPlayer p)) return null;
        return AscendKit.walks(p, Path.FERAL) && p.distanceTo(e) <= PACK_RANGE * 2 ? p : null;
    }

    private static boolean bareMelee(ServerPlayer p, net.minecraft.world.damagesource.DamageSource src) {
        return src.getDirectEntity() == p && LeafPaths.bareHanded(p);
    }

    // ---- digging -------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void digSpeed(PlayerEvent.BreakSpeed event) {
        Player p = event.getEntity();
        if (!LeafPaths.bareHanded(p) || !LeafPaths.feral(p) || !(p instanceof ServerPlayer)) return;
        if (has(p, "tunneller") && TierSortingRegistry.isCorrectTierForDrops(Tiers.DIAMOND, event.getState()))
            event.setNewSpeed(Math.max(event.getNewSpeed(), (float) (PathRules.FERAL_DIG_SPEED * TUNNELLER)));
        else if (has(p, "stone_claws")) event.setNewSpeed(event.getNewSpeed() * (float) STONE_CLAWS);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void harvest(PlayerEvent.HarvestCheck event) {
        Player p = event.getEntity();
        if (event.canHarvest() || !LeafPaths.bareHanded(p) || !has(p, "tunneller")) return;
        if (TierSortingRegistry.isCorrectTierForDrops(Tiers.DIAMOND, event.getTargetBlock())) event.setCanHarvest(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void dug(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.FERAL) || !LeafPaths.bareHanded(p)) return;
        AscendService.advance(p, "feral_dig", 1);
        if (has(p, "deep_dig")) EffectPrimitives.restore(p, ResourceKind.STAMINA, 1);
    }

    // ---- fighting ------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        // Howl: the pack takes less.
        ServerPlayer keeper = owner(victim);
        if (keeper != null && has(keeper, "howl") && keeper.distanceTo(victim) <= PACK_RANGE) event.setAmount(event.getAmount() * (float) HOWL);
        if (victim instanceof ServerPlayer p && ShapeService.active(p) && has(p, "shape_memory")) event.setAmount(event.getAmount() * (float) SHAPE_MEMORY);
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || p == victim || !AscendKit.reaches(p, Path.FERAL)) return;
        float f = 1;
        if (ShapeService.active(p) && has(p, "true_shape")) f *= (float) TRUE_SHAPE;
        if (has(p, "pack_hunt")) {
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(PACK_RANGE)))
                if (pack(m, p) && m.getTarget() == victim) {
                    f *= (float) PACK_HUNT;
                    break;
                }
        }
        event.setAmount(event.getAmount() * f);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        // Feeding: a kill by the pack feeds you.
        if (event.getSource().getEntity() instanceof LivingEntity killer) {
            ServerPlayer keeper = owner(killer);
            if (keeper != null && has(keeper, "feeding")) {
                keeper.heal((float) (keeper.getMaxHealth() * FEEDING));
                AscendKit.motes(keeper, MOSS, 4, 0.8f);
            }
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.FERAL) || !bareMelee(p, event.getSource())) return;
        AscendService.advance(p, "feral_bare", 1);
        if (AscendKit.boss(dead)) AscendService.advance(p, "feral_boss", 1);
        if (has(p, "bloodied_maw")) p.heal((float) (p.getMaxHealth() * MAW));
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !AscendKit.walks(p, Path.FERAL)) return;
        // Climbing (the climb trial): height gained on a ladder, vine or wall.
        Live l = LIVE.of(p);
        double y = p.getY();
        if (!Double.isNaN(l.lastY) && p.onClimbable() && y > l.lastY && y - l.lastY < 2) {
            l.climbed += y - l.lastY;
            if (l.climbed >= 5) {
                AscendService.advance(p, "feral_climb", (int) l.climbed);
                l.climbed -= (int) l.climbed;
            }
        }
        l.lastY = y;
        if (p.tickCount % 20 != 0) return;
        boolean alpha = has(p, "alpha"), den = has(p, "den_mother");
        double scale = alpha ? com.jams.relicforge.spatial.SpatialCore.get(p).map(c -> PathRules.allyScale(c.stats().level()) - 1).orElse(0.0) : 0;
        for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(PACK_RANGE * 2))) {
            if (!pack(m, p)) continue;
            boolean near = m.distanceTo(p) <= PACK_RANGE * 2;
            // Alpha: the pack grows with you, as a Warden's beasts do.
            double k = alpha && near ? scale : 0;
            float was = m.getMaxHealth();
            set(m.getAttribute(Attributes.MAX_HEALTH), ALPHA_HEALTH, k);
            set(m.getAttribute(Attributes.ATTACK_DAMAGE), ALPHA_DAMAGE, k);
            if (m.getMaxHealth() > was) m.heal(m.getMaxHealth() - was);
            else if (m.getHealth() > m.getMaxHealth()) m.setHealth(m.getMaxHealth());
            if (den && near && m.getHealth() < m.getMaxHealth()) m.heal(1);
        }
    }

    private static void set(AttributeInstance inst, UUID id, double amount) {
        if (inst == null) return;
        AttributeModifier cur = inst.getModifier(id);
        if (cur != null && Math.abs(cur.getAmount() - amount) < 1e-9) return;
        if (cur != null) inst.removeModifier(id);
        if (Math.abs(amount) > 1e-9) inst.addTransientModifier(new AttributeModifier(id, "ascend_alpha", amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }
}
