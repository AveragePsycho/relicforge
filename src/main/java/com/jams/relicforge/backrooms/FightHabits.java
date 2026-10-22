package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.backrooms.Habits;
import com.jams.relicforge.core.fight.ControlShrug;
import com.jams.relicforge.effect.ControlResistance;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MutantFacsimile;
import com.jams.relicforge.entity.boss.HeadFight;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * rf485: the Backrooms read how each player fights (core.backrooms.Habits), as the Department Heads read their fights
 * (entity.boss.HeadFight). A player who kills what comes for them faster than its pace warms up: their Overtime runs
 * quicker ({@link OvertimeClock}), and the Facsimiles made for them come hardened against the element they lean on and,
 * hotter still, shake off control chains. A player slower than the pace never warms, and nothing changes for them.
 * Nothing is said: a hardened Facsimile wears a slow ring of that element's colour and thuds like a shield when it
 * cuts a blow.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FightHabits {
    private FightHabits() {}

    /** On a player: {"Heat": 0-1, "Seen": game time the shares were last faded, "Shares": {element: recent harm}}. */
    static final String TAG = "relicforge_habits";
    /** On a Facsimile: {"Hit": game time of the first player blow}. */
    static final String HIT = "relicforge_first_hit";
    /** On a Facsimile made for a warm player: {"E": element, "Cut": share, "Shrug": bool, "P"/"L"/"U": its ControlShrug}. */
    public static final String ADAPT = "relicforge_adapt";

    // --- the player ----------------------------------------------------------------------------------------------

    public static double heat(Player p) {
        return p.getPersistentData().getCompound(TAG).getDouble("Heat");
    }

    /** Their recent harm by element, faded to now. */
    static Map<String, Double> shares(ServerPlayer p) {
        CompoundTag t = p.getPersistentData().getCompound(TAG);
        double fade = Habits.fade(p.serverLevel().getGameTime() - t.getLong("Seen"));
        Map<String, Double> m = new LinkedHashMap<>();
        CompoundTag s = t.getCompound("Shares");
        for (String k : s.getAllKeys()) m.put(k, s.getDouble(k) * fade);
        return m;
    }

    private static void note(ServerPlayer p, String element, double amount) {
        CompoundTag t = p.getPersistentData().getCompound(TAG);
        Map<String, Double> m = shares(p);
        m.merge(element, amount, Double::sum);
        CompoundTag s = new CompoundTag();
        for (Map.Entry<String, Double> e : m.entrySet()) if (e.getValue() > 0.5) s.putDouble(e.getKey(), e.getValue());
        t.put("Shares", s);
        t.putLong("Seen", p.serverLevel().getGameTime());
        p.getPersistentData().put(TAG, t);
    }

    private static void warm(ServerPlayer p, double took, double pace) {
        CompoundTag t = p.getPersistentData().getCompound(TAG);
        t.putDouble("Heat", Habits.heat(t.getDouble("Heat"), took, pace));
        p.getPersistentData().put(TAG, t);
    }

    /** Dying wipes it, with their Overtime. */
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) event.getEntity().getPersistentData().remove(TAG);
    }

    // --- the Facsimiles made for them ---------------------------------------------------------------------------

    /** From OvertimeClock.prepare: a Facsimile made for a warm player comes hardened against their habit. */
    static void dress(Facsimile f, ServerPlayer player) {
        double heat = heat(player);
        String habit = Habits.habit(shares(player));
        double cut = Habits.cut(heat);
        if (habit.isEmpty() && !Habits.shrugs(heat) || cut <= 0) return;
        CompoundTag t = new CompoundTag();
        if (!habit.isEmpty()) {
            t.putString("E", habit);
            t.putDouble("Cut", cut);
        }
        t.putBoolean("Shrug", Habits.shrugs(heat));
        f.getPersistentData().put(ADAPT, t);
    }

    // --- blows ---------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Facsimile f) || !(f.level() instanceof ServerLevel sl) || !Backrooms.inside(sl)) return;
        if (event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        String element = HeadFight.element(event.getSource());
        CompoundTag adapt = f.getPersistentData().getCompound(ADAPT);
        if (element.equals(adapt.getString("E")) && adapt.getDouble("Cut") > 0) {
            event.setAmount((float) (event.getAmount() * (1 - adapt.getDouble("Cut"))));
            sl.sendParticles(HeadFight.dust(element, 1.2f), f.getX(), f.getY() + f.getBbHeight() * 0.6, f.getZ(), 5,
                    f.getBbWidth() * 0.4, f.getBbHeight() * 0.25, f.getBbWidth() * 0.4, 0);
            sl.playSound(null, f.getX(), f.getY(), f.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 0.6f, 0.8f);
        }
        if (event.getSource().getEntity() instanceof ServerPlayer p && !p.isCreative()) {
            note(p, element, event.getAmount());
            if (!(f instanceof MutantFacsimile) && !f.getPersistentData().contains(HIT)) f.getPersistentData().putLong(HIT, sl.getGameTime());
        }
    }

    /** A kill: how quick it was against its pace warms (or cools) the killer. Bosses read their own fights. */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Facsimile f) || f instanceof MutantFacsimile || !(f.level() instanceof ServerLevel sl)
                || !Backrooms.inside(sl) || !(event.getSource().getEntity() instanceof ServerPlayer p) || p.isCreative()) return;
        if (!f.getPersistentData().contains(HIT)) return;
        double took = sl.getGameTime() - f.getPersistentData().getLong(HIT);
        boolean elite = RelicBearer.get(f).map(RelicBearer::elite).orElse(false);
        warm(p, took, Habits.killTicks(f.getMaxHealth(), elite));
    }

    // --- control -------------------------------------------------------------------------------------------------

    /** Heads and hardened Facsimiles shake off control chains while they're being outpaced. Before ControlResistance rolls. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onApplicable(MobEffectEvent.Applicable event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel sl) || event.getResult() == Event.Result.DENY) return;
        MobEffectInstance inst = event.getEffectInstance();
        if (ControlResistance.controlOf(inst.getEffect()) == null || e.hasEffect(inst.getEffect())) return;
        if (e instanceof DepartmentHead h) {
            if (!h.fight().letHold(sl, inst.getEffect())) event.setResult(Event.Result.DENY);
            return;
        }
        if (!(e instanceof Facsimile f)) return;
        CompoundTag t = f.getPersistentData().getCompound(ADAPT);
        if (!t.getBoolean("Shrug")) return;
        long none = Long.MIN_VALUE / 2;
        ControlShrug c = new ControlShrug(t.contains("P") ? t.getLong("P") : none, t.contains("L") ? t.getLong("L") : none,
                t.contains("U") ? t.getLong("U") : none);
        ControlShrug.Answer a = c.hold(sl.getGameTime(), true);
        t.putLong("P", c.prev());
        t.putLong("L", c.last());
        t.putLong("U", c.until());
        f.getPersistentData().put(ADAPT, t);
        if (a == ControlShrug.Answer.LAND) return;
        event.setResult(Event.Result.DENY);
        if (a == ControlShrug.Answer.SHRUG) {
            List<net.minecraft.world.effect.MobEffect> off = new ArrayList<>();
            for (MobEffectInstance i : f.getActiveEffects()) if (i.getEffect().getCategory() == MobEffectCategory.HARMFUL) off.add(i.getEffect());
            for (net.minecraft.world.effect.MobEffect m : off) f.removeEffect(m);
            sl.sendParticles(ParticleTypes.POOF, f.getX(), f.getY() + f.getBbHeight() * 0.5, f.getZ(), 12, f.getBbWidth() * 0.4,
                    f.getBbHeight() * 0.3, f.getBbWidth() * 0.4, 0.04);
            sl.playSound(null, f.getX(), f.getY(), f.getZ(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 1.0f, 0.8f);
        }
    }

    // --- looks ---------------------------------------------------------------------------------------------------

    /** A hardened Facsimile wears its element as a slow ring about its middle. */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Facsimile f) || f.tickCount % 10 != 0 || !(f.level() instanceof ServerLevel sl)) return;
        CompoundTag t = f.getPersistentData().getCompound(ADAPT);
        String e = t.getString("E");
        if (e.isEmpty()) return;
        DustParticleOptions dust = HeadFight.dust(e, 0.9f);
        double r = Math.max(0.5, f.getBbWidth() * 0.6);
        for (int i = 0; i < 3; i++) {
            double a = f.tickCount * 0.05 + i * Math.PI * 2 / 3;
            sl.sendParticles(dust, f.getX() + Math.cos(a) * r, f.getY() + f.getBbHeight() * 0.5, f.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }
}
