package com.jams.relicforge.research;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.research.Conduct;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.core.research.TitleMark;
import com.jams.relicforge.core.research.TitleTheme;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Research (rf402): titles' marks ({@link TitleMark}) at work: damage dealt and taken multiplied by kind or by foe, and
 * attributes multiplied (transient modifiers, put back every second, so a broken conduct or a swapped title shows
 * within one).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TitleMarks {
    private TitleMarks() {}

    private record Cached(long at, List<TitleMark.Worn> marks) {}

    private static final Map<UUID, Cached> CACHE = new HashMap<>();
    private static final Map<UUID, Set<ResourceLocation>> APPLIED = new HashMap<>();

    /** The marks {@code p} wears now: their awake titles' (worked out again every second). */
    public static List<TitleMark.Worn> of(ServerPlayer p) {
        long now = p.server.overworld().getGameTime();
        Cached c = CACHE.get(p.getUUID());
        if (c != null && now - c.at() < 20) return c.marks();
        List<TitleMark.Worn> out = new ArrayList<>();
        Conduct.State state = null;
        // New Leaf, Hollow: marks go with the boons, so none.
        for (Title t : TitleLoadout.hollow(p) ? List.<Title>of() : Research.wearing(p)) {
            TitleTheme theme = RelicContent.titles().get(t.theme());
            if (theme == null || theme.marks().isEmpty()) continue;
            if (state == null) state = TitleLoadout.state(p);
            if (!TitleLoadout.awake(theme, state)) continue;
            out.addAll(TitleMark.of(t, theme));
        }
        CACHE.put(p.getUUID(), new Cached(now, List.copyOf(out)));
        return out;
    }

    static void forget(UUID id) {
        CACHE.remove(id);
    }

    // --- damage --------------------------------------------------------------------------------------------------

    /** Whether a damage kind ({@link TitleMark#KINDS}, or a damage type id) names this damage. */
    static boolean kind(DamageSource s, String of) {
        return switch (of) {
            case "any" -> true;
            case "melee" -> !s.is(DamageTypeTags.IS_PROJECTILE) && s.getDirectEntity() != null && s.getDirectEntity() == s.getEntity()
                    && (s.is(DamageTypes.PLAYER_ATTACK) || s.is(DamageTypes.MOB_ATTACK) || s.is(DamageTypes.MOB_ATTACK_NO_AGGRO));
            case "projectile" -> s.is(DamageTypeTags.IS_PROJECTILE);
            case "fire" -> s.is(DamageTypeTags.IS_FIRE);
            case "magic" -> s.is(DamageTypes.MAGIC) || s.is(DamageTypes.INDIRECT_MAGIC);
            case "explosion" -> s.is(DamageTypeTags.IS_EXPLOSION);
            case "fall" -> s.is(DamageTypeTags.IS_FALL);
            case "drown" -> s.is(DamageTypeTags.IS_DROWNING);
            case "freeze" -> s.is(DamageTypeTags.IS_FREEZING);
            case "wither" -> s.is(DamageTypes.WITHER) || s.is(DamageTypes.WITHER_SKULL);
            case "lightning" -> s.is(DamageTypeTags.IS_LIGHTNING);
            case "sonic" -> s.is(DamageTypes.SONIC_BOOM) || s.typeHolder().unwrapKey().map(k -> k.location().toString().equals("relicforge:sonic")).orElse(false);
            case "relic" -> s.typeHolder().unwrapKey().map(k -> k.location().getNamespace().equals(RelicForge.MODID)).orElse(false);
            default -> s.typeHolder().unwrapKey().map(k -> k.location().toString().equals(of)).orElse(false);
        };
    }

    /** What one damage comes to under the marks: dealt by a wearer, then taken by one. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        DamageSource s = event.getSource();
        LivingEntity target = event.getEntity();
        float amount = event.getAmount();
        if (amount <= 0) return;
        double f = 1;
        if (s.getEntity() instanceof ServerPlayer p && p != target) {
            List<TitleMark.Worn> marks = of(p);
            if (!marks.isEmpty()) {
                Set<String> tags = null;
                for (TitleMark.Worn m : marks) {
                    if (m.kind() != TitleMark.Kind.DEALT) continue;
                    if (m.of().startsWith("vs:")) {
                        if (tags == null) tags = ResearchEvents.subjectTags(target);
                        if (tags.contains(m.of().substring(3))) f += m.share();
                    } else if (kind(s, m.of())) f += m.share();
                }
            }
        }
        if (target instanceof ServerPlayer p) {
            List<TitleMark.Worn> marks = of(p);
            if (!marks.isEmpty()) {
                double taken = 1;
                Set<String> tags = null;
                for (TitleMark.Worn m : marks) {
                    if (m.kind() != TitleMark.Kind.TAKEN) continue;
                    if (m.of().startsWith("from:")) {
                        if (!(s.getEntity() instanceof LivingEntity by)) continue;
                        if (tags == null) tags = ResearchEvents.subjectTags(by);
                        if (tags.contains(m.of().substring(5))) taken = TitleMark.stackTaken(taken, m.share());
                    } else if (kind(s, m.of())) taken = TitleMark.stackTaken(taken, m.share());
                }
                f *= Math.max(TitleMark.TAKEN_FLOOR, taken);
            }
        }
        if (f != 1) event.setAmount((float) Math.max(0, amount * f));
    }

    // --- attributes ----------------------------------------------------------------------------------------------

    static UUID modifierId(ResourceLocation attr) {
        return UUID.nameUUIDFromBytes(("relicforge:title_mark:" + attr).getBytes(StandardCharsets.UTF_8));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 7) return;
        apply(p);
    }

    /** Puts the attribute marks on {@code p} as they stand, and takes off any that are gone. */
    static void apply(ServerPlayer p) {
        Map<ResourceLocation, Double> want = new LinkedHashMap<>();
        for (TitleMark.Worn m : of(p)) {
            if (m.kind() != TitleMark.Kind.ATTRIBUTE) continue;
            ResourceLocation id = ResourceLocation.tryParse(m.of());
            if (id != null) want.merge(id, m.share(), Double::sum);
        }
        Set<ResourceLocation> had = APPLIED.getOrDefault(p.getUUID(), Set.of());
        if (want.isEmpty() && had.isEmpty()) return;
        Set<ResourceLocation> now = new HashSet<>();
        for (ResourceLocation id : had) if (!want.containsKey(id)) set(p, id, 0);
        want.forEach((id, share) -> {
            if (set(p, id, share)) now.add(id);
        });
        if (now.isEmpty()) APPLIED.remove(p.getUUID());
        else APPLIED.put(p.getUUID(), now);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    /** True when the modifier is on; changed only when its amount moved, so nothing is resent needlessly. */
    private static boolean set(ServerPlayer p, ResourceLocation id, double share) {
        Attribute a = ForgeRegistries.ATTRIBUTES.getValue(id);
        AttributeInstance inst = a == null ? null : p.getAttribute(a);
        if (inst == null) return false;
        UUID uuid = modifierId(id);
        AttributeModifier old = inst.getModifier(uuid);
        if (share == 0) {
            if (old != null) inst.removeModifier(uuid);
            return false;
        }
        if (old != null && Math.abs(old.getAmount() - share) < 1e-6) return true;
        if (old != null) inst.removeModifier(uuid);
        inst.addTransientModifier(new AttributeModifier(uuid, "Title mark", share, AttributeModifier.Operation.MULTIPLY_TOTAL));
        return true;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CACHE.remove(event.getEntity().getUUID());
        APPLIED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        APPLIED.remove(event.getEntity().getUUID()); // a new body: its modifiers go back on next second
    }
}
