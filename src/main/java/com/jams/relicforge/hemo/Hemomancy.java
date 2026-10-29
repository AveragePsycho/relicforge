package com.jams.relicforge.hemo;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.hemo.BloodForm;
import com.jams.relicforge.core.hemo.BloodType;
import com.jams.relicforge.core.hemo.HemoPanel;
import com.jams.relicforge.core.hemo.HemoSpec;
import com.jams.relicforge.core.hemo.Reservoir;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.HemomancyRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Hemomancy, the Minecraft half of {@link HemomancyRite} (rf454): paying in blood, the reservoir on the relic stack,
 * the bloodshaping forms and grip, drinking, clotting, the Mythic Blood Moon and sovereign Mana. Pools are
 * {@link BloodPools}. Everything here is players only, but a bearer creature's bloodshaping relic still throws a lance.
 *
 * <ul>
 *   <li><b>Paying</b> ({@link #pay}): pools within reach, then the reservoir (attuned blood first), then your own health,
 *       which can never take you under one heart; what your health paid spills at your feet, and clotting heals some of
 *       it back.</li>
 *   <li><b>Drinking</b>: every kill a player makes while a hemomancy relic is equipped pours a share of the dead's max
 *       health into the first such relic with room (like the ossuary, rf64, whatever made the kill); standing in a pool
 *       drinks it; the {@code exsanguinate} payload pours in on every hit.</li>
 *   <li><b>Spilling</b>: anything that bleeds and is hurt within {@link #SPILL_RANGE} of a hemomancer spills a pool.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Hemomancy {
    private Hemomancy() {}

    /** On the relic stack: the reservoir (core.hemo.Reservoir#encode). */
    public static final String RESERVOIR = "RelicBlood";
    public static final String DELIVERY = "bloodshaping";
    /** Pools and blood forms are drawn as blood whatever the relic's element. */
    public static final List<String> BLOOD = List.of("blood");
    /** Creatures hurt this close to a hemomancer bleed onto the ground. */
    static final double SPILL_RANGE = 32;

    // --- the rite handler ------------------------------------------------------------------------------

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            HemoSpec spec = HemoSpec.of(rite);
            if (!spec.forms()) return Targeting.Hit.none();
            if (ctx.caster() instanceof ServerPlayer p) castBy(ctx, p, rite, spec);
            else form(ctx, spec, BloodForm.LANCE, BloodType.RED, 1, 0); // a bearer's: a plain lance, paid for by nobody
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            HemoSpec spec = HemoSpec.of(rite);
            if (!spec.forms()) return List.of();
            List<CastBindings.Action> out = new ArrayList<>();
            out.add(CastBindings.Action.of(HemomancyRite.FORM, 2, CastBindings.Input.CAST, CastBindings.Input.SNEAK_CAST));
            if (spec.grip() > 0 && gripTarget(CastContext.of(player, genome, 1.0)) != null) {
                out.add(CastBindings.Action.of(HemomancyRite.GRIP, HemomancyRite.GRIP_PRIORITY, CastBindings.Input.SNEAK_CAST));
            }
            return out;
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            HemoSpec spec = HemoSpec.of(rite);
            return HemoPanel.page(reservoir(stack).within(spec.capacity()), spec, genome.rarity().ordinal(), moonState(player));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            HemoSpec spec = HemoSpec.of(rite);
            Reservoir r = reservoir(stack).within(spec.capacity());
            if (action.widget().equals(HemoPanel.MOON)) {
                if (HemoPanel.moonReady(r, spec, moonState(player))) raiseMoon(player, stack, genome, r, spec);
                return;
            }
            Reservoir next = HemoPanel.apply(r, spec, genome.rarity().ordinal(), action);
            if (!next.equals(r)) setReservoir(player, stack, next);
        }
    };

    // --- the reservoir ---------------------------------------------------------------------------------

    public static Reservoir reservoir(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(RESERVOIR) ? Reservoir.EMPTY : Reservoir.decode(tag.getString(RESERVOIR));
    }

    static void setReservoir(Player p, ItemStack stack, Reservoir r) {
        if (stack.isEmpty()) return;
        if (r.isDefault()) stack.removeTagKey(RESERVOIR);
        else stack.getOrCreateTag().putString(RESERVOIR, r.encode());
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /** Whether {@code g} pays its casts in blood: its signature's rite is hemomancy. */
    public static boolean paysInBlood(@Nullable RelicGenome g) {
        return g != null && g.signature().rite().kind().equals(HemomancyRite.ID);
    }

    /** {@code p}'s equipped hemomancy relics. */
    static List<RelicGenome> relics(Player p) {
        List<RelicGenome> out = new ArrayList<>();
        for (RelicGenome g : SignatureService.equipped(p)) if (paysInBlood(g)) out.add(g);
        return out;
    }

    /** Pours {@code amount} of {@code type} into the first of {@code p}'s hemomancy relics with room: what went in. */
    static double pour(Player p, BloodType type, double amount) {
        if (amount <= 0) return 0;
        for (RelicGenome g : relics(p)) {
            HemoSpec spec = HemoSpec.of(g.signature().rite());
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            Reservoir r = reservoir(stack).within(spec.capacity());
            Reservoir next = r.fill(type, amount, spec.capacity());
            double in = next.total() - r.total();
            if (in <= 1e-6) continue;
            setReservoir(p, stack, next);
            return in;
        }
        return 0;
    }

    // --- paying ----------------------------------------------------------------------------------------

    /** What the last cast paid with, for the form it becomes (the same tick). */
    private record Paid(long time, BloodType type, double amount) {}

    private static final Map<UUID, Paid> PAID = new HashMap<>();

    /**
     * Pays a hemomancy relic's cast of {@code manaCost} Mana in blood: pools near, the reservoir, then health. Says
     * why and takes nothing when it can't.
     */
    public static boolean pay(ServerPlayer p, RelicGenome genome, double manaCost) {
        HemoSpec spec = HemoSpec.of(genome.signature().rite());
        double need = spec.cost(manaCost);
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        Reservoir r = reservoir(stack).within(spec.capacity());
        if (moonActive(p) || p.isCreative()) {
            PAID.put(p.getUUID(), new Paid(p.level().getGameTime(), r.attune(), need));
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/hemomancy");
            return true;
        }
        BloodType type = takeBlood(p, stack, r, spec, need);
        if (type == null) {
            p.displayClientMessage(Component.translatable("message.relicforge.hemo.dry", String.format(java.util.Locale.ROOT, "%.1f", need / 2))
                    .withStyle(ChatFormatting.DARK_RED), true);
            return false;
        }
        PAID.put(p.getUUID(), new Paid(p.level().getGameTime(), type, need));
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/hemomancy");
        return true;
    }

    /**
     * Takes {@code need} blood for {@code p}: pools, then the reservoir on {@code stack}, then health. Returns the blood
     * most of it was, or null (nothing taken) when there isn't enough without going under a heart.
     */
    @Nullable
    private static BloodType takeBlood(ServerPlayer p, ItemStack stack, Reservoir r, HemoSpec spec, double need) {
        ServerLevel level = p.serverLevel();
        double pools = BloodPools.available(level, p.position(), HemoSpec.POOL_REACH);
        double spare = Math.max(0, p.getHealth() - 2);
        if (pools + r.total() + spare + 1e-6 < need) return null;
        BloodType main = null;
        double most = 0, left = need;
        BloodPools.Taken fromPools = BloodPools.draw(level, p.position(), HemoSpec.POOL_REACH, left);
        if (fromPools.amount() > 0) {
            left -= fromPools.amount();
            main = fromPools.main();
            most = fromPools.amount();
        }
        if (left > 1e-6 && r.total() > 0) {
            Reservoir.Draw d = r.draw(left);
            left -= d.taken();
            setReservoir(p, stack, d.after());
            if (d.taken() > most) {
                main = d.main();
                most = d.taken();
            }
        }
        if (left > 1e-6) {
            float health = p.getHealth();
            p.setHealth((float) Math.max(1, health - left));
            // Pain: no velocity resync (it stalled you mid-move) and a heartbeat in place of the hurt tilt.
            com.jams.relicforge.juice.Pain.spent(p, (health - p.getHealth()) / Math.max(1f, p.getMaxHealth()));
            if (left > most) main = BloodType.RED;
            // Your own blood splashes (a look only: a pool there would pay for the next cast), and clotting knits some back.
            Visuals.send(level, VfxPacket.Kind.IMPACT, 0, 0, DELIVERY, BLOOD, p.position().add(0, 0.9, 0), new Vec3(0, -0.3, 0), 0.3f, 1);
            if (spec.clot() > 0) clot(p, left * spec.clot());
            RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, SoundSource.PLAYERS, 0.6f, 0.6f);
        }
        return main == null ? r.attune() : main;
    }

    /**
     * rf454, Mythic hemomancy (sovereign): {@code genome} (any other relic) is short of the Mana it costs, so the rest is
     * paid in blood at the hemomancy relic's rate and put into {@code pool} for the cast to spend.
     */
    public static void coverMana(ServerPlayer p, RelicGenome genome, CastProfile profile, ResourcePool pool) {
        if (paysInBlood(genome) || profile.resource() != com.jams.relicforge.core.cast.ResourceKind.MANA) return;
        double short_ = profile.cost() - pool.current();
        if (short_ <= 1e-6) return;
        for (RelicGenome g : relics(p)) {
            HemoSpec spec = HemoSpec.of(g.signature().rite());
            if (!spec.sovereign()) continue;
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            boolean free = moonActive(p) || p.isCreative();
            if (!free && takeBlood(p, stack, reservoir(stack).within(spec.capacity()), spec, spec.cost(short_)) == null) return;
            pool.set(profile.cost(), profile.cost());
            Visuals.send(p.serverLevel(), VfxPacket.Kind.HEAL, g.seed(), g.rarity().ordinal(), DELIVERY, BLOOD, p.position(),
                    p.position(), p.getBbWidth(), p.getBbHeight());
            return;
        }
    }

    /**
     * Whether {@code pool} can pay {@code genome}'s cost, counting the blood a Mythic hemomancy relic could put in
     * (nothing is taken: {@link #coverMana} does that where the Mana is spent).
     */
    public static boolean affords(ServerPlayer p, RelicGenome genome, CastProfile profile, ResourcePool pool) {
        if (pool.canAfford(profile.cost())) return true;
        if (paysInBlood(genome) || profile.resource() != com.jams.relicforge.core.cast.ResourceKind.MANA) return false;
        double short_ = profile.cost() - pool.current();
        for (RelicGenome g : relics(p)) {
            HemoSpec spec = HemoSpec.of(g.signature().rite());
            if (!spec.sovereign()) continue;
            if (moonActive(p) || p.isCreative()) return true;
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            double have = BloodPools.available(p.serverLevel(), p.position(), HemoSpec.POOL_REACH)
                    + reservoir(stack).within(spec.capacity()).total() + Math.max(0, p.getHealth() - 2);
            return have + 1e-6 >= spec.cost(short_);
        }
        return false;
    }

    // --- clotting --------------------------------------------------------------------------------------

    private static final Map<UUID, double[]> CLOTS = new HashMap<>(); // {per tick, ticks left}

    private static void clot(ServerPlayer p, double amount) {
        double[] c = CLOTS.get(p.getUUID());
        int ticks = HemoSpec.CLOT_SECONDS * 20;
        double owed = amount + (c == null ? 0 : c[0] * c[1]);
        CLOTS.put(p.getUUID(), new double[] {owed / ticks, ticks});
    }

    // --- forms -----------------------------------------------------------------------------------------

    private static void castBy(CastContext ctx, ServerPlayer p, Rite rite, HemoSpec spec) {
        String action = PressBindings.taken(p, ctx.genome());
        Paid paid = PAID.remove(p.getUUID());
        Reservoir r = reservoir(ThrallService.relicStack(p, ctx.genome().seed()));
        boolean fresh = paid != null && paid.time() == p.level().getGameTime();
        BloodType type = fresh ? paid.type() : r.attune();
        double amount = fresh ? paid.amount() : spec.cost(ctx.profile().cost());
        int tier = ctx.genome().rarity().ordinal();
        if (HemomancyRite.GRIP.equals(action)) {
            LivingEntity target = gripTarget(ctx);
            if (target != null) {
                grip(ctx, spec, target);
                return;
            }
        }
        BloodForm form = HemoPanel.formIn(r.form(), tier);
        double power = spec.power() * (moonActive(p) ? HemoSpec.MOON_POWER : 1);
        if (type == BloodType.FACSIMILE) {
            // Facsimile blood won't keep a shape: it takes another of your forms, and hits harder for it.
            List<BloodForm> others = new ArrayList<>(BloodForm.unlocked(tier));
            if (others.size() > 1) others.remove(form);
            form = others.get(p.getRandom().nextInt(others.size()));
            power *= BloodForm.MUTATE_POWER;
        }
        form(ctx, spec, form, type, power, amount);
    }

    private static void form(CastContext ctx, HemoSpec spec, BloodForm form, BloodType type, double power, double paid) {
        ServerLevel level = ctx.level();
        LivingEntity caster = ctx.caster();
        Vec3 eye = ctx.eye(), look = ctx.look(), hand = ctx.hand();
        long seed = ctx.genome().seed();
        int rarity = ctx.genome().rarity().ordinal();
        switch (form) {
            case LASH -> {
                Vec3 end = Targeting.blockEnd(ctx, eye, look, form.reach);
                Visuals.send(level, VfxPacket.Kind.KINESIS_WHIP, seed, rarity, DELIVERY, BLOOD, hand, look, (float) eye.distanceTo(end), -1);
                int n = 0;
                for (LivingEntity e : Targeting.alongRay(ctx, eye, end)) {
                    if (n++ >= 6) break;
                    strike(ctx, e, form.share * power, type);
                    Vec3 haul = caster.position().subtract(e.position()).normalize().scale(BloodForm.LASH_HAUL);
                    e.setDeltaMovement(e.getDeltaMovement().add(haul.x, 0.2, haul.z));
                    e.hurtMarked = true;
                }
                RelicSounds.play(level, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.8f, 1.4f);
            }
            case LANCE -> {
                Vec3 end = Targeting.blockEnd(ctx, eye, look, form.reach);
                // rf476: the lance drawn as heavy as it strikes (core.visual.BeamLook); rf518: and hits as wide.
                double drawn = ctx.profile().damage() * ctx.intensity() * form.share * power;
                List<LivingEntity> hit = Targeting.alongRay(ctx, eye, end, com.jams.relicforge.core.visual.BeamLook.rayReach(drawn, true));
                Vec3 stop = end;
                for (int i = 0; i < Math.min(form.hits, hit.size()); i++) {
                    strike(ctx, hit.get(i), form.share * power * (i == 0 ? 1 : 0.7), type);
                    if (i == form.hits - 1) stop = hit.get(i).getBoundingBox().getCenter();
                }
                Visuals.send(level, VfxPacket.Kind.BEAM, seed, rarity, DELIVERY, BLOOD, hand, stop, (float) drawn, 1);
                Visuals.send(level, VfxPacket.Kind.IMPACT, seed, rarity, DELIVERY, BLOOD, stop, look.scale(0.6), 0.8f, 1);
                RelicSounds.play(level, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.9f, 0.7f);
            }
            case SHARDS -> {
                double yaw = Math.atan2(look.z, look.x);
                double flat = Math.sqrt(look.x * look.x + look.z * look.z);
                for (int i = 0; i < form.hits; i++) {
                    double off = Math.toRadians(-BloodForm.SHARD_FAN + 2 * BloodForm.SHARD_FAN * i / (form.hits - 1.0));
                    Vec3 dir = new Vec3(Math.cos(yaw + off) * flat, look.y, Math.sin(yaw + off) * flat).normalize();
                    Vec3 end = Targeting.blockEnd(ctx, eye, dir, form.reach);
                    List<LivingEntity> hit = Targeting.alongRay(ctx, eye, end);
                    Vec3 stop = hit.isEmpty() ? end : hit.get(0).getBoundingBox().getCenter();
                    if (!hit.isEmpty()) strike(ctx, hit.get(0), form.share * power, type);
                    Visuals.send(level, VfxPacket.Kind.LINE, seed, rarity, DELIVERY, BLOOD, hand, stop, 0.1f, 1);
                }
                RelicSounds.play(level, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.8f, 0.6f);
            }
            case WARD -> {
                double shell = Math.max(2, paid * BloodForm.WARD_PER_BLOOD * power);
                float before = caster.getAbsorptionAmount();
                caster.setAbsorptionAmount((float) Math.max(before, Math.min(20, shell)));
                Ward old = WARDS.get(caster.getUUID());
                double added = caster.getAbsorptionAmount() - before + (old == null ? 0 : old.shell());
                WARDS.put(caster.getUUID(), new Ward(ctx.genome(), level.getGameTime() + BloodForm.WARD_TICKS, power, added));
                Visuals.send(level, VfxPacket.Kind.SWIRL, seed, rarity, DELIVERY, BLOOD, caster.position(), caster.position(), 1, 1);
                RelicSounds.play(level, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.HONEY_BLOCK_PLACE, SoundSource.PLAYERS, 1.0f, 0.5f);
            }
        }
    }

    /** One blow of a blood form on {@code target}, at {@code share} of a relic hit, with {@code type}'s rider. */
    private static void strike(CastContext ctx, LivingEntity target, double share, BloodType type) {
        double dealt = PayloadApplier.applyTo(ctx.withIntensity(ctx.intensity() * share), target);
        Vec3 at = target.getBoundingBox().getCenter();
        Visuals.send(ctx.level(), VfxPacket.Kind.IMPACT, ctx.genome().seed(), ctx.genome().rarity().ordinal(), DELIVERY, BLOOD, at,
                at.subtract(ctx.eye()).normalize().scale(0.4), 0.5f, 1);
        LivingEntity caster = ctx.caster();
        switch (type) {
            case RED -> {
                if (dealt > 0) caster.heal((float) (dealt * HemoSpec.RED_DRINK));
            }
            case BLIGHT -> {
                LivingEntity next = nearestOther(ctx, target, 4);
                if (next != null) {
                    PayloadApplier.applyTo(ctx.withIntensity(ctx.intensity() * share * 0.5), next);
                    Visuals.send(ctx.level(), VfxPacket.Kind.TETHER, ctx.genome().seed(), 0, DELIVERY, List.of("blood", "corrosive"), at,
                            next.getBoundingBox().getCenter(), 0, 1);
                }
            }
            case ENDER -> {
                if (!EffectPrimitives.boss(target)) {
                    Vec3 d = caster.position().subtract(target.position()).normalize().scale(1.1);
                    target.setDeltaMovement(d.x, 0.35, d.z);
                    target.hurtMarked = true;
                }
            }
            case NETHER -> target.setSecondsOnFire(4);
            case BRINE -> target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1), caster);
            case FACSIMILE -> { } // its rider is the change of form
        }
        // The wound bleeds onto the ground through onHurt (the caster is a hemomancer): no second spill here.
    }

    @Nullable
    private static LivingEntity nearestOther(CastContext ctx, LivingEntity from, double radius) {
        LivingEntity best = null;
        double bestD = radius * radius;
        for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(radius),
                e -> e != from && e != ctx.caster() && e.isAlive())) {
            if (!Targeting.isValidTarget(ctx, e)) continue;
            double d = e.distanceToSqr(from);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    // --- the grip (Fabled) -----------------------------------------------------------------------------

    /** The bleeding creature {@code ctx}'s caster looks at within reach, or null. */
    @Nullable
    static LivingEntity gripTarget(CastContext ctx) {
        Vec3 eye = ctx.eye();
        Vec3 end = Targeting.blockEnd(ctx, eye, ctx.look(), HemoSpec.GRIP_REACH);
        // Allies.pvp: the grip roots and stuns without a blow, so a player PvP spares can't be gripped.
        for (LivingEntity e : Targeting.alongRay(ctx, eye, end)) {
            if (bloodOf(e) != null && com.jams.relicforge.support.Allies.pvp(ctx.caster(), e)) return e;
        }
        return null;
    }

    private static void grip(CastContext ctx, HemoSpec spec, LivingEntity target) {
        double seconds = EffectPrimitives.boss(target) ? Math.min(spec.grip(), HemoSpec.GRIP_BOSS) : spec.grip();
        Vec3 at = target.getBoundingBox().getCenter();
        EffectPrimitives.apply(ctx, EffectSpec.of("root", "seconds", seconds), target, at);
        EffectPrimitives.apply(ctx, EffectSpec.of("stun", "seconds", seconds), target, at);
        target.setDeltaMovement(Vec3.ZERO);
        target.hurtMarked = true;
        BloodType own = bloodOf(target);
        if (own != null) BloodPools.spill(ctx.level(), target.position(), 1.5, own);
        long seed = ctx.genome().seed();
        int rarity = ctx.genome().rarity().ordinal();
        Visuals.send(ctx.level(), VfxPacket.Kind.TETHER, seed, rarity, DELIVERY, BLOOD, ctx.hand(), at, 0, 1);
        Visuals.send(ctx.level(), VfxPacket.Kind.BURST, seed, rarity, DELIVERY, BLOOD, at, at, target.getBbWidth(), 14);
        RelicSounds.play(ctx.level(), target.getX(), target.getY(), target.getZ(), SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 1.2f, 0.5f);
        RelicSounds.play(ctx.level(), target.getX(), target.getY(), target.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0f, 1.1f);
    }

    // --- wards -----------------------------------------------------------------------------------------

    /** {@code shell}: the absorption it added, taken back if it's still there when the ward runs out. */
    private record Ward(RelicGenome genome, long until, double power, double shell) {}

    private static void endWard(LivingEntity who, Ward w) {
        who.setAbsorptionAmount((float) Math.max(0, who.getAbsorptionAmount() - w.shell()));
    }

    private static final Map<UUID, Ward> WARDS = new HashMap<>();

    // --- blood types -----------------------------------------------------------------------------------

    /** The blood {@code e} bleeds, or null for what doesn't bleed (the undead, golems, blazes, slimes, vexes, stands). */
    @Nullable
    public static BloodType bloodOf(LivingEntity e) {
        if (e instanceof ArmorStand || e instanceof AbstractGolem || e instanceof Blaze || e instanceof Slime || e instanceof Vex) return null;
        if (e.getMobType() == MobType.UNDEAD) return null;
        if (e instanceof Facsimile) return BloodType.FACSIMILE;
        if (com.jams.relicforge.blight.HiveMind.kin(e)) return BloodType.BLIGHT;
        if (e instanceof EnderMan || e instanceof Endermite || e instanceof Shulker || e instanceof EnderDragon
                || e.level().dimension() == Level.END) return BloodType.ENDER;
        if (e.level().dimension() == Level.NETHER || e.fireImmune()) return BloodType.NETHER;
        if (e instanceof WaterAnimal || e instanceof Guardian) return BloodType.BRINE;
        return BloodType.RED;
    }

    // --- the Blood Moon (Mythic) -----------------------------------------------------------------------

    private static final class Moon {
        final ServerPlayer caster;
        final RelicGenome genome;
        final ServerLevel level;
        final Vec3 centre;
        final int casterId;
        /** Ends early (but still rests) when the caster leaves, dies or logs out. */
        long end;
        final long restUntil;

        Moon(ServerPlayer caster, RelicGenome genome, long end, long restUntil) {
            this.caster = caster;
            this.genome = genome;
            this.level = caster.serverLevel();
            this.centre = caster.position();
            this.casterId = caster.getId();
            this.end = end;
            this.restUntil = restUntil;
        }
    }

    private static final Map<UUID, Moon> MOONS = new HashMap<>();

    static boolean moonActive(Player p) {
        Moon m = MOONS.get(p.getUUID());
        return m != null && p.level() == m.level && p.level().getGameTime() < m.end
                && m.centre.distanceToSqr(p.position()) < HemoSpec.MOON_RADIUS * HemoSpec.MOON_RADIUS;
    }

    static HemoPanel.Moon moonState(Player p) {
        Moon m = MOONS.get(p.getUUID());
        if (m == null) return HemoPanel.Moon.RESTED;
        long now = p.level().getGameTime();
        if (now < m.end) return new HemoPanel.Moon(true, 0);
        return new HemoPanel.Moon(false, (int) Math.max(0, (m.restUntil - now + 19) / 20));
    }

    /** Whether {@code at} lies under somebody's Blood Moon. */
    private static boolean underMoon(Level level, Vec3 at) {
        if (MOONS.isEmpty()) return false;
        long now = level.getGameTime();
        for (Moon m : MOONS.values()) {
            if (m.level == level && now < m.end && m.centre.distanceToSqr(at) < HemoSpec.MOON_RADIUS * HemoSpec.MOON_RADIUS) return true;
        }
        return false;
    }

    private static void raiseMoon(ServerPlayer p, ItemStack stack, RelicGenome genome, Reservoir r, HemoSpec spec) {
        setReservoir(p, stack, r.emptied());
        long now = p.level().getGameTime();
        int ticks = (int) Math.round(spec.moon() * 20);
        Moon m = new Moon(p, genome, now + ticks, now + ticks + HemoSpec.MOON_REST * 20L);
        MOONS.put(p.getUUID(), m);
        com.jams.relicforge.juice.Juice.mythic(p, "hemomancy", 0xB0202A);
        sky(m, ticks);
        p.closeContainer();
        p.displayClientMessage(Component.translatable("message.relicforge.hemo.moon", Math.round(spec.moon())).withStyle(ChatFormatting.DARK_RED), true);
        RelicSounds.play(m.level, p.getX(), p.getY(), p.getZ(), SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 1.0f, 0.5f);
        RelicSounds.play(m.level, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.0f, 0.6f);
    }

    /** The sky turns blood red over the moon's circle (Second Sky's painting, in blood). */
    private static void sky(Moon m, int ticksLeft) {
        Visuals.send(m.level, VfxPacket.Kind.SECOND_SKY, m.genome.seed(), m.genome.rarity().ordinal(), DELIVERY, BLOOD, m.centre,
                new Vec3(-m.casterId - 1, 0, 0), (float) HemoSpec.MOON_RADIUS, ticksLeft); // apart from the caster's own Second Sky
    }

    // --- primitives (exsanguinate, blood_burst) --------------------------------------------------------

    /**
     * The {@code exsanguinate} payload: the hit draws blood. It pours into the caster's hemomancy reservoir if they have
     * one with room, and otherwise half of it heals them; the wound spills a pool under the creature either way.
     */
    public static void exsanguinate(CastContext ctx, @Nullable LivingEntity target, double amount) {
        if (target == null || target == ctx.caster() || amount <= 0) return;
        BloodType own = bloodOf(target);
        if (own == null) return;
        LivingEntity caster = ctx.caster();
        double in = caster instanceof Player p ? pour(p, own, amount) : 0;
        if (in < amount) caster.heal((float) ((amount - in) * 0.5));
        // Near a hemomancer the wound already spilled (onHurt); anywhere else it spills here.
        if (!(caster instanceof ServerPlayer sp && HEMOMANCERS.contains(sp))) BloodPools.spill(ctx.level(), target.position(), amount * 0.5, own);
        Visuals.send(ctx.level(), VfxPacket.Kind.TETHER, ctx.genome().seed(), ctx.genome().rarity().ordinal(), DELIVERY, BLOOD,
                target.getBoundingBox().getCenter(), caster.position().add(0, caster.getBbHeight() * 0.6, 0), 0, 1);
    }

    /**
     * The {@code crimson_tide} motif's kill: the dead burst in blood, striking what's within {@code radius} for
     * {@code share} of a relic hit. Pools there are swallowed into it, each point of blood a little stronger (up to
     * double), and what it strikes bleeds in turn.
     */
    public static void crimsonTide(CastContext from, @Nullable LivingEntity dead, double radius, double share) {
        // A burst's kill bursts again, but only as deep as any chain goes, each weaker.
        if (dead == null || from.depth() >= CastContext.MAX_CHAIN_DEPTH) return;
        CastContext ctx = from.deeper(1.0);
        ServerLevel level = ctx.level();
        Vec3 at = dead.position();
        BloodType own = bloodOf(dead);
        double swallowed = BloodPools.swallow(level, at, radius);
        double power = share * (1 + Math.min(1, swallowed / 8.0));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
                e -> e != dead && e != ctx.caster() && e.isAlive())) {
            if (e.distanceToSqr(at) > radius * radius || !Targeting.isValidTarget(ctx, e)) continue;
            PayloadApplier.applyTo(ctx.withIntensity(ctx.intensity() * power), e); // the wound spills through onHurt
        }
        if (own != null) BloodPools.spill(level, at, 2 + swallowed * 0.25, own);
        long seed = ctx.genome().seed();
        int rarity = ctx.genome().rarity().ordinal();
        Visuals.send(level, VfxPacket.Kind.SHOCKWAVE, seed, rarity, DELIVERY, BLOOD, at, at, (float) radius, 1);
        Visuals.send(level, VfxPacket.Kind.IMPACT, seed, rarity, DELIVERY, BLOOD, at.add(0, 0.6, 0), new Vec3(0, 0.3, 0), (float) (1 + swallowed * 0.1), 1);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1.2f, 0.5f);
    }

    // --- events ----------------------------------------------------------------------------------------

    /** Players with a hemomancy relic equipped, refreshed every second (spilling asks about every blow). */
    private static final Set<ServerPlayer> HEMOMANCERS = new HashSet<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity hurt = event.getEntity();
        if (event.isCanceled() || event.getAmount() <= 0 || !(hurt.level() instanceof ServerLevel level)) return;
        // A blood ward bursts on the first creature that strikes through it.
        Ward w = WARDS.get(hurt.getUUID());
        if (w != null) {
            if (level.getGameTime() > w.until() || hurt.getAbsorptionAmount() <= 0) {
                WARDS.remove(hurt.getUUID());
                endWard(hurt, w);
            } else if (event.getSource().getEntity() instanceof LivingEntity attacker && attacker != hurt) {
                WARDS.remove(hurt.getUUID());
                CastContext ctx = CastContext.of(hurt, w.genome(), 1.0);
                if (Targeting.isValidTarget(ctx, attacker)) strike(ctx, attacker, 0.6 * w.power(), BloodType.RED);
            }
        }
        if (HEMOMANCERS.isEmpty() && MOONS.isEmpty()) return;
        BloodType own = bloodOf(hurt);
        if (own == null) return;
        boolean moon = underMoon(level, hurt.position());
        if (!moon && !nearHemomancer(level, hurt.position())) return;
        double amount = Math.min(10, event.getAmount()) * 0.5 * (moon ? HemoSpec.MOON_SPILL : 1);
        BloodPools.spill(level, hurt.position(), amount, own);
    }

    private static boolean nearHemomancer(Level level, Vec3 at) {
        for (ServerPlayer p : HEMOMANCERS) {
            if (p.level() == level && p.position().distanceToSqr(at) < SPILL_RANGE * SPILL_RANGE) return true;
        }
        return false;
    }

    /** rf64-style: whatever a player kills, by any means, pours into one of their hemomancy relics. */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (!(dead.level() instanceof ServerLevel level) || !(event.getSource().getEntity() instanceof ServerPlayer killer) || killer == dead) return;
        if (!HEMOMANCERS.contains(killer)) return;
        BloodType own = bloodOf(dead);
        if (own == null) return;
        List<RelicGenome> mine = relics(killer);
        if (mine.isEmpty()) return;
        HemoSpec spec = HemoSpec.of(mine.get(0).signature().rite());
        double in = pour(killer, own, spec.drinkOf(dead.getMaxHealth())); // the killing blow already spilled (onHurt)
        if (in > 0) {
            RelicGenome g = mine.get(0);
            Visuals.send(level, VfxPacket.Kind.TETHER, g.seed(), g.rarity().ordinal(), DELIVERY, BLOOD, dead.getBoundingBox().getCenter(),
                    killer.position().add(0, killer.getBbHeight() * 0.6, 0), 0, 1);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        long tick = server.getTickCount();
        // Clotting heals a little every tick.
        if (!CLOTS.isEmpty()) {
            CLOTS.entrySet().removeIf(e -> {
                ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                double[] c = e.getValue();
                if (p == null || !p.isAlive()) return true;
                p.heal((float) c[0]);
                return --c[1] <= 0;
            });
        }
        if (tick % 20 != 0) return;
        HEMOMANCERS.clear();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (!relics(p).isEmpty()) HEMOMANCERS.add(p);
        WARDS.entrySet().removeIf(e -> {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) return true;
            if (p.level().getGameTime() <= e.getValue().until()) return false;
            endWard(p, e.getValue());
            return true;
        });
        // Standing in a pool: drink it (and under your own Blood Moon, it mends you too).
        for (ServerPlayer p : HEMOMANCERS) {
            BloodPools.Pool pool = BloodPools.under(p.serverLevel(), p.position());
            if (pool == null) continue;
            boolean moon = moonActive(p);
            double in = pour(p, pool.type, Math.min(pool.amount, HemoSpec.DRINK_PER_SECOND));
            double healed = 0;
            if (moon && p.getHealth() < p.getMaxHealth()) {
                healed = Math.min(1, pool.amount - in);
                p.heal((float) healed);
            }
            if (in + healed > 0) {
                BloodPools.sip(p.serverLevel(), pool, in + healed);
                Visuals.send(p.serverLevel(), VfxPacket.Kind.HEAL, 0, 0, DELIVERY, BLOOD, p.position(), pool.at, p.getBbWidth(), p.getBbHeight());
            }
        }
        // Blood Moons: keep the sky painted, and let it go at the end.
        MOONS.values().removeIf(m -> {
            long now = m.level.getGameTime();
            if (now < m.end) {
                if (m.caster.isRemoved() || m.caster.level() != m.level || !m.caster.isAlive()) {
                    m.end = now; // over, but it still rests: leaving can't skip the wait
                    sky(m, 0);
                    return false;
                }
                sky(m, (int) (m.end - now));
                return false;
            }
            if (now - m.end < 20) sky(m, 0);
            return now >= m.restUntil;
        });
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PAID.clear();
        CLOTS.clear();
        WARDS.clear();
        MOONS.clear();
        HEMOMANCERS.clear();
    }
}
