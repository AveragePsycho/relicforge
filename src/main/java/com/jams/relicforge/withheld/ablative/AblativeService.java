package com.jams.relicforge.withheld.ablative;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.AblativeRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.withheld.AblativeRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ablative in play (core.rite.AblativeRite, Withheld Index S6). A bearer's plates and stock (in memory; a first cast
 * finds the stock full). A cast bolts a plate on (armour while it's there). A hit from a creature breaks a plate, which
 * takes most of the hit and flies back at the striker with the relic's payloads. A sneak-cast sheds every plate at the
 * foes in front. Stock comes back from armoured kills (Constructs give two) and a slow trickle. A Mythic cast with every
 * plate on is Full Plating: resistance and footing for ten seconds, plates holding, then all of them go at once.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AblativeService {
    private AblativeService() {}

    static final class Kit {
        int plates, stock, max;
        long fullUntil;
        CastContext ctx;
    }

    private static final Map<UUID, Kit> KITS = new ConcurrentHashMap<>();
    private static final UUID ARMOUR = UUID.fromString("9a4e6c13-2f7b-4d58-b0e1-7c3a5d2f8e64");

    public static int plates(LivingEntity e) {
        Kit k = KITS.get(e.getUUID());
        return k == null ? 0 : k.plates;
    }

    public static void addStock(LivingEntity e, int n) {
        Kit k = KITS.get(e.getUUID());
        if (k != null) k.stock = Math.min(AblativeRules.stockCap(k.max), k.stock + n);
    }

    static Kit kit(ServerPlayer p, Rite rite) {
        int max = rite.integer("plates", 2);
        Kit k = KITS.computeIfAbsent(p.getUUID(), id -> {
            Kit n = new Kit();
            n.stock = AblativeRules.stockCap(max);
            return n;
        });
        k.max = max;
        return k;
    }

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
            Kit k = kit(p, rite);
            k.ctx = ctx.withIntensity(ctx.intensity() * rite.num("share", 0.3) / 0.3);
            ServerLevel level = p.serverLevel();
            if (AblativeRite.SHED.equals(action) && k.plates > 0) {
                shed(p, k);
                return Targeting.Hit.none();
            }
            if (AblativeRite.FULL.equals(action) && rite.flag("full") && k.plates >= k.max) {
                k.fullUntil = level.getGameTime() + AblativeRules.FULL_TICKS;
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, AblativeRules.FULL_TICKS, 1, false, true, true));
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, AblativeRules.FULL_TICKS, 0, false, false, true));
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, 1.4f, 0.5f);
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/ablative_mythic");
                RelicScheduler.later(AblativeRules.FULL_TICKS, () -> {
                    if (p.isAlive() && KITS.get(p.getUUID()) == k && k.plates > 0) shed(p, k);
                });
                return Targeting.Hit.none();
            }
            if (k.plates < k.max && k.stock > 0) {
                k.plates++;
                k.stock--;
                wear(p, k.plates);
                level.sendParticles(AblativeFx.SHRAPNEL, p.getX(), p.getY() + 1, p.getZ(), 10, 0.3, 0.4, 0.3, 0);
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 1f, 0.7f + 0.05f * k.plates);
                if (k.plates >= 2) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/ablative");
            } else {
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.6f, 0.5f);
            }
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            Kit k = KITS.get(player.getUUID());
            int max = rite.integer("plates", 2), plates = k == null ? 0 : k.plates, stock = k == null ? AblativeRules.stockCap(max) : k.stock;
            return AblativeRite.actions(plates < max && stock > 0, plates > 0, rite.flag("full") && plates >= max);
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome,
                Rite rite, Map<String, String> view) {
            Kit k = KITS.get(player.getUUID());
            int max = rite.integer("plates", 2), cap = AblativeRules.stockCap(max);
            int plates = k == null ? 0 : k.plates, stock = k == null ? cap : k.stock;
            long left = k == null ? 0 : k.fullUntil - player.level().getGameTime();
            return com.jams.relicforge.core.withheld.WithheldPages.platingSheet(plates, max, stock, cap, rite.flag("full"),
                    (int) Math.max(0, (left + 19) / 20));
        }
    };

    /** Armour for the plates on. */
    static void wear(ServerPlayer p, int plates) {
        AttributeInstance a = p.getAttribute(Attributes.ARMOR);
        if (a == null) return;
        a.removeModifier(ARMOUR);
        if (plates > 0) a.addTransientModifier(new AttributeModifier(ARMOUR, "Ablative", AblativeRules.ARMOUR * plates, AttributeModifier.Operation.ADDITION));
    }

    /** Every plate goes at once, each at a foe in front (nearest first, round again if there are more plates). */
    static void shed(ServerPlayer p, Kit k) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        List<LivingEntity> foes = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(AblativeRules.VOLLEY),
                e -> e != p && e.isAlive() && !Allies.takesAlong(p, e) && (!(e instanceof Player) || Allies.pvp(p, e))
                        && e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > 0.3));
        foes.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
        int n = k.plates;
        k.plates = 0;
        k.fullUntil = 0;
        wear(p, 0);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_BREAK, SoundSource.PLAYERS, 1.2f, 0.8f);
        if (foes.isEmpty()) {
            for (int i = 0; i < n; i++) AblativeFx.shrapnel(level, eye, eye.add(look.scale(8)).add((i - n / 2.0) * 0.6, 0, 0));
            return;
        }
        for (int i = 0; i < n; i++) {
            LivingEntity t = foes.get(i % foes.size());
            AblativeFx.shrapnel(level, eye, t.getBoundingBox().getCenter());
            if (k.ctx != null) EffectRunner.resolve(k.ctx, List.of(t), t.position(), false);
            else t.hurt(level.damageSources().playerAttack(p), 4);
        }
    }

    /** A hit from a creature breaks a plate: it takes most of the hit and flies back at the striker. */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (KITS.isEmpty() || !(event.getEntity() instanceof ServerPlayer p)) return;
        Kit k = KITS.get(p.getUUID());
        if (k == null || k.plates <= 0 || !(event.getSource().getEntity() instanceof LivingEntity striker) || striker == p) return;
        ServerLevel level = p.serverLevel();
        event.setAmount((float) AblativeRules.through(event.getAmount()));
        if (k.fullUntil < level.getGameTime()) {
            k.plates--;
            wear(p, k.plates);
        }
        AblativeFx.shrapnel(level, p.getBoundingBox().getCenter(), striker.getBoundingBox().getCenter());
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5f, 1.4f);
        if (k.ctx != null && striker.isAlive()) {
            CastContext c = k.ctx;
            RelicScheduler.later(1, () -> {
                if (striker.isAlive()) EffectRunner.resolve(c, List.of(striker), striker.position(), false);
            });
        }
    }

    /** Armoured kills give stock back (Constructs two). */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (KITS.isEmpty() || !(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        Kit k = KITS.get(p.getUUID());
        if (k == null) return;
        LivingEntity dead = event.getEntity();
        boolean construct = dead instanceof com.jams.relicforge.entity.AnnexConstruct;
        int gain = AblativeRules.stripped(dead.getArmorValue(), construct);
        if (gain <= 0) return;
        addStock(p, gain);
        if (p.level() instanceof ServerLevel level) AblativeFx.shrapnel(level, dead.getBoundingBox().getCenter(), p.getBoundingBox().getCenter());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || KITS.isEmpty() || !(event.player instanceof ServerPlayer p)) return;
        if (p.tickCount % AblativeRules.TRICKLE != 0) return;
        addStock(p, 1);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && KITS.remove(p.getUUID()) != null) wear(p, 0);
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        KITS.clear();
    }
}
