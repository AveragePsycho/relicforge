package com.jams.relicforge.party;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.party.Combo;
import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Verb;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.support.Allies;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Cross-casting (Crews, G12A): when one Crew-mate's element lands on a creature and another Crew-mate's different
 * element lands on it within {@link CrewRules#COMBO_WINDOW}, a combo goes off (core.party.Combo). Which pairs make
 * what is data, {@code data/<ns>/crew_combo/*.json}:
 * <pre>
 *   {"first": "cold", "second": "shock", "ordered": false, "effect": "shatter", "power": 0.8, "radius": 0, "colour": "#BFEFFF"}
 * </pre>
 * Kinds are the mod's damage kinds (an element's own damage: cold for ice, shock for lightning, scalding for fire...).
 * Nothing is said in words: a flash and a sound (the CREW_COMBO cue) and the Research write-up are how players learn them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CrewCombos extends SimpleJsonResourceReloadListener {
    /** Combo effects in the order the CREW_COMBO cue's theme numbers them (client.vfx.CrewVfx). */
    public static final List<String> EFFECT_ORDER = List.of("shatter", "chain", "blaze", "burst", "wither", "stagger", "implode", "rend");

    private static volatile List<Combo> combos = List.of();

    /** The last mark on each creature: whose element, which kind, when. */
    private record Mark(UUID by, String kind, long at) {}

    private static final Map<UUID, Mark> MARKS = new HashMap<>();
    private static final Map<UUID, Long> SPENT = new HashMap<>();
    /** Set while a combo's own damage lands, so it doesn't mark or set off another. */
    private static boolean firing;

    public CrewCombos() {
        super(new com.google.gson.Gson(), "crew_combo");
    }

    public static List<Combo> all() {
        return combos;
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new CrewCombos());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        List<Combo> out = new ArrayList<>();
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            try {
                JsonObject o = GsonHelper.convertToJsonObject(e.getValue(), "crew combo");
                if (!GsonHelper.getAsBoolean(o, "enabled", true)) return;
                String colour = GsonHelper.getAsString(o, "colour", "#FFFFFF");
                out.add(new Combo(e.getKey().toString(), GsonHelper.getAsString(o, "first"), GsonHelper.getAsString(o, "second"),
                        GsonHelper.getAsBoolean(o, "ordered", false), GsonHelper.getAsString(o, "effect"), GsonHelper.getAsDouble(o, "power", 0.8),
                        GsonHelper.getAsDouble(o, "radius", 0), Integer.parseInt(colour.replace("#", ""), 16)));
            } catch (RuntimeException bad) {
                RelicForge.LOGGER.error("Crew combo {} skipped: {}", e.getKey(), bad.getMessage());
            }
        });
        combos = List.copyOf(out);
        RelicForge.LOGGER.info("Loaded {} crew combos", out.size());
    }

    // --- marking and setting off -----------------------------------------------------------------------------------

    /** After armour and the rest: what actually landed, by a Crew member's element, on someone else. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (firing || event.getAmount() <= 0) return;
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || !(event.getSource().getEntity() instanceof ServerPlayer by)) return;
        String kind = kind(event.getSource());
        if (kind == null || target == by || Crews.of(by) == null || Crews.same(by, target)) return;
        long now = level.getGameTime();
        Mark last = MARKS.get(target.getUUID());
        MARKS.put(target.getUUID(), new Mark(by.getUUID(), kind, now));
        if (MARKS.size() > 4096) MARKS.values().removeIf(m -> now - m.at > CrewRules.COMBO_WINDOW);
        if (last == null || last.by.equals(by.getUUID()) || now - last.at > CrewRules.COMBO_WINDOW) return;
        if (!Crews.of(level.getServer()).same(last.by, by.getUUID())) return;
        Long spent = SPENT.get(target.getUUID());
        if (spent != null && now - spent < CrewRules.COMBO_COOLDOWN) return;
        Combo c = Combo.find(combos, last.kind, kind);
        if (c == null) return;
        SPENT.put(target.getUUID(), now);
        if (SPENT.size() > 2048) SPENT.values().removeIf(t -> now - t > CrewRules.COMBO_COOLDOWN);
        MARKS.remove(target.getUUID());
        ServerPlayer first = level.getServer().getPlayerList().getPlayer(last.by);
        fire(level, c, target, by, first, event.getAmount(), event.getSource());
    }

    /** The damage kind of a relic element's blow ("cold", "shock"...), or null for anything else. */
    private static String kind(DamageSource src) {
        var key = src.typeHolder().unwrapKey().orElse(null);
        if (key == null || !key.location().getNamespace().equals(RelicForge.MODID)) return null;
        String path = key.location().getPath();
        return KINDS.contains(path) ? path : null;
    }

    private static final Set<String> KINDS = Set.of("slashing", "scalding", "cold", "piercing", "corrosive", "psychic", "shock",
            "hemorrhage", "void", "spatial", "necrotic", "verdant", "gale", "sonic", "rending", "radiant", "umbral", "steam", "kinetic");

    private static void fire(ServerLevel level, Combo c, LivingEntity target, ServerPlayer by, ServerPlayer first, float trigger, DamageSource src) {
        double dmg = CrewRules.comboDamage(trigger, c.power());
        Vec3 middle = target.getBoundingBox().getCenter();
        firing = true;
        try {
            DamageSource hit = new DamageSource(src.typeHolder(), by, by);
            switch (c.effect()) {
                case "shatter" -> {
                    // Brittle things break harder: a slowed or frozen creature takes half again.
                    double extra = target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) || target.isFullyFrozen() ? 1.5 : 1.0;
                    hurt(target, hit, dmg * extra);
                }
                case "chain" -> {
                    hurt(target, hit, dmg);
                    int n = 0;
                    for (LivingEntity e : foesNear(level, by, target, Math.max(4, c.radius()))) {
                        if (n++ >= 3) break;
                        hurt(e, hit, dmg * 0.6);
                    }
                }
                case "blaze" -> {
                    hurt(target, hit, dmg);
                    target.setSecondsOnFire(4);
                    for (LivingEntity e : foesNear(level, by, target, Math.max(2.5, c.radius()))) {
                        hurt(e, hit, dmg * 0.5);
                        e.setSecondsOnFire(3);
                    }
                }
                case "burst" -> {
                    hurt(target, hit, dmg);
                    for (LivingEntity e : foesNear(level, by, target, Math.max(3, c.radius()))) {
                        hurt(e, hit, dmg * 0.5);
                        Vec3 away = e.position().subtract(target.position()).multiply(1, 0, 1);
                        if (away.lengthSqr() > 1e-4) e.knockback(0.8, -away.x, -away.z);
                    }
                }
                case "wither" -> {
                    hurt(target, hit, dmg * 0.6);
                    target.addEffect(new MobEffectInstance(MobEffects.WITHER, 100, 1), by);
                }
                case "stagger" -> {
                    hurt(target, hit, dmg * 0.6);
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2), by);
                    target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0), by);
                }
                case "implode" -> {
                    hurt(target, hit, dmg);
                    for (LivingEntity e : foesNear(level, by, target, Math.max(4, c.radius()))) {
                        Vec3 pull = target.position().subtract(e.position());
                        if (pull.lengthSqr() > 1e-4) e.setDeltaMovement(e.getDeltaMovement().add(pull.normalize().scale(0.6)));
                        e.hurtMarked = true;
                        hurt(e, hit, dmg * 0.4);
                    }
                }
                default -> // rend: deep wounds, a share of its health (bosses take the plain combo)
                        hurt(target, hit, com.jams.relicforge.cast.EffectPrimitives.boss(target) ? dmg : Math.max(dmg, Math.min(
                                CrewRules.COMBO_DAMAGE_CAP, target.getMaxHealth() * 0.08)));
            }
        } finally {
            firing = false;
        }
        int effect = Math.max(0, EFFECT_ORDER.indexOf(c.effect()));
        Visuals.tinted(level, c.colour(), PowerCue.CREW_COMBO, middle, by.getEyePosition(), (float) Math.max(1, c.radius()), effect);
        deed(by, first, c, target);
    }

    private static void hurt(LivingEntity e, DamageSource src, double amount) {
        if (amount <= 0 || !e.isAlive()) return;
        e.invulnerableTime = 0;
        e.hurt(src, (float) amount);
    }

    /** Foes of {@code by} round {@code target} (not it): monsters and anything PvP lets them hurt, never a Crew-mate's. */
    private static List<LivingEntity> foesNear(ServerLevel level, ServerPlayer by, LivingEntity target, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(radius),
                e -> e != target && e != by && e.isAlive() && !e.isSpectator())) {
            if (!(e instanceof Enemy || e instanceof Player || (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() != null
                    && Crews.of(by) != null && Crews.of(by).has(m.getTarget().getUUID())))) continue;
            if (!Allies.foe(by, e)) continue;
            out.add(e);
        }
        out.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(target)));
        return out;
    }

    /** A combo is a Research deed for both who made it (split between them as a party). */
    private static void deed(ServerPlayer by, ServerPlayer first, Combo c, LivingEntity target) {
        if (!com.jams.relicforge.research.Research.counts(by)) return;
        String id = c.id().substring(c.id().indexOf(':') + 1);
        // Named on the server, which has no lang file: the id, title-cased (the lang name is the same words).
        StringBuilder sb = new StringBuilder();
        for (String w : id.split("_")) if (!w.isEmpty()) sb.append(sb.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        String name = sb.toString();
        for (ServerPlayer p : first == null ? List.of(by) : List.of(by, first)) {
            if (!com.jams.relicforge.research.Research.counts(p)) continue;
            Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
            Deed d = new Deed(Verb.ACHIEVE, "crew_combo:" + id, name, 6, -1, com.jams.relicforge.research.Research.level(p), qs,
                    Set.of("crew", "combo", "combo:" + id), first == null ? 1 : 2, target instanceof Enemy ? 1 : 0.5);
            com.jams.relicforge.research.Research.observe(p, d);
        }
    }
}
