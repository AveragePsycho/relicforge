package com.jams.relicforge.juice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactBowItem;
import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.artifact.ArtifactLoadout;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.network.JuicePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.event.entity.player.PlayerDestroyItemEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The juice pass, server side (rf442): tells a player, and only them, how their relics and artifacts landed. Their blows
 * in a tick are tallied into one hit confirm (the heaviest, any kill, any crit); a refused press says why; an overcharge
 * says when it starts and stops; a cast says how hard it left the hand; a ranked pickup, a set bonus coming on or off,
 * a piece wearing thin or breaking each get their moment. client.juice.JuiceClient draws and plays it all.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Juice {
    private Juice() {}

    public static void send(ServerPlayer player, JuicePacket packet) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    /** A press on {@code seat} did nothing, for {@code why}. */
    public static void refused(ServerPlayer player, int seat, JuiceRules.Refusal why) {
        send(player, new JuicePacket(JuicePacket.Kind.REFUSED, seat, why.ordinal(), 0, 0));
    }

    /**
     * A press a rite handler took did nothing (no target, nothing readied, too bright...): {@code why} on the action bar
     * and the refused thunk and shake, as CastingService's own refusals do. For the cornerstone rites' handlers, which
     * don't know the seat.
     */
    public static void refused(ServerPlayer player, Component why) {
        player.displayClientMessage(why, true);
        refused(player, -1, JuiceRules.Refusal.OTHER);
    }

    /** An overcharge on {@code seat} started (filling over {@code fullTicks}) or ended. */
    public static void charge(ServerPlayer player, int seat, boolean on, int fullTicks) {
        send(player, new JuicePacket(JuicePacket.Kind.CHARGE, seat, on ? 1 : 0, fullTicks, 0));
    }

    /** A cast of {@code rarity} left the player's hand at {@code intensity}. */
    public static void cast(ServerPlayer player, Rarity rarity, double intensity) {
        send(player, new JuicePacket(JuicePacket.Kind.CAST, rarity.ordinal(), 0, (float) intensity, 0));
    }

    /** A banner across their screen, in {@code rgb}, with a juice sound (null for none). */
    public static void banner(ServerPlayer player, Component title, @Nullable Component line, int rgb, @Nullable String sound) {
        send(player, new JuicePacket(JuicePacket.Kind.BANNER, rgb & 0xFFFFFF, sound == null ? -1 : ModSounds.JUICE_NAMES.indexOf(sound),
                0, 0, title, line));
    }

    /**
     * A cornerstone's Mythic moment (polish P10): earns the rite's Mythic advancement and puts its name across the screen
     * as a banner, every time it happens (the advancement only the first time).
     */
    public static void mythic(ServerPlayer player, String kind, int rgb) {
        String adv = com.jams.relicforge.core.rite.Rites.advancement(kind) + "_mythic";
        com.jams.relicforge.advancement.CodeAdvancements.award(player, adv);
        banner(player, Component.translatable("advancements.relicforge." + adv.replace('/', '.') + ".title"), null, rgb, "ready");
    }

    /**
     * P4: a small walnut plaque under their crosshair for a few seconds (title over a wrapped line, {@code rgb} its accent),
     * for something they asked to read, such as a station used empty-handed. Replaces the old chat dumps.
     */
    public static void plaque(ServerPlayer player, Component title, @Nullable Component line, int rgb) {
        send(player, new JuicePacket(JuicePacket.Kind.PLAQUE, rgb & 0xFFFFFF, 0, 0, 0, title, line));
    }

    /** A juice sound at their ear only (a refusal's thunk for a sigil, a spent utility). */
    public static void sound(ServerPlayer player, String name, float pitch, float volume) {
        send(player, new JuicePacket(JuicePacket.Kind.SOUND, ModSounds.JUICE_NAMES.indexOf(name), 0, pitch, volume));
    }

    /**
     * rf481: a Research Satchel of grade {@code grade} was opened and gave {@code items}: deal them out on their screen as
     * cards (client.juice.SatchelReveal), alike stacks as one card with their counts summed.
     */
    public static void reveal(ServerPlayer player, int grade, java.util.List<ItemStack> items) {
        java.util.List<ItemStack> cards = new java.util.ArrayList<>();
        outer:
        for (ItemStack x : items) {
            if (x.isEmpty()) continue;
            for (ItemStack c : cards) {
                if (ItemStack.isSameItemSameTags(c, x)) {
                    c.grow(x.getCount());
                    continue outer;
                }
            }
            cards.add(x.copy());
        }
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new com.jams.relicforge.network.SatchelRevealPacket(grade, cards));
    }

    // --- blows ------------------------------------------------------------------------------------------------------

    /** Damage dealt inside {@link #quietly} is over time (a burn ticking, stacks bleeding): it never confirms. */
    private static int quiet;

    /** Whether the damage being dealt now is over time (inside {@link #quietly}). */
    public static boolean quiet() {
        return quiet > 0;
    }

    public static void quietly(Runnable damage) {
        quiet++;
        try {
            damage.run();
        } finally {
            quiet--;
        }
    }

    private static final class Tally {
        int target = -1, flags, count;
        double weight = -1;
        Rarity pickup;
    }

    private static final Map<UUID, Tally> TALLY = new HashMap<>();
    private static final Map<UUID, ServerPlayer> WHO = new HashMap<>();
    /** Creatures struck by a crit this tick (stat crits, vanilla jump crits). */
    private static final Set<Integer> CRIT = new HashSet<>();
    /** How charged each player's swing was as it started (vanilla resets it before the blow lands). */
    private static final Map<UUID, Float> SWING = new HashMap<>();

    private static Tally tally(ServerPlayer p) {
        WHO.put(p.getUUID(), p);
        return TALLY.computeIfAbsent(p.getUUID(), k -> new Tally());
    }

    /** A crit landed on {@code target} (StatEffects.critFlourish); this tick's blow on it confirms as one. */
    public static void crit(LivingEntity target) {
        CRIT.add(target.getId());
    }

    @SubscribeEvent
    public static void swing(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SWING.put(p.getUUID(), p.getAttackStrengthScale(0.5f));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void jumpCrit(CriticalHitEvent event) {
        if (event.getEntity() instanceof ServerPlayer && event.getTarget() != null
                && (event.getResult() == Event.Result.ALLOW || event.getResult() == Event.Result.DEFAULT && event.isVanillaCritical())) {
            CRIT.add(event.getTarget().getId());
        }
    }

    /** How a blow came from {@code p}'s relics or artifacts, or null when it didn't (a plain sword, thorns, a fall). */
    @Nullable
    static JuiceRules.Blow blow(DamageSource source, ServerPlayer p) {
        if (quiet > 0) return JuiceRules.Blow.OVER_TIME;
        boolean relic = source.typeHolder().unwrapKey().map(k -> k.location().getNamespace().equals(RelicForge.MODID)).orElse(false);
        if (relic) return JuiceRules.Blow.RELIC;
        if (source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == p) {
            var held = p.getMainHandItem().getItem();
            return held instanceof ArtifactItem || held instanceof ConjuredItem ? JuiceRules.Blow.MELEE : null;
        }
        if (source.getDirectEntity() instanceof Projectile pr && pr.getOwner() == p
                && (pr instanceof AbstractArrow && (p.getMainHandItem().getItem() instanceof ArtifactBowItem
                || p.getOffhandItem().getItem() instanceof ArtifactBowItem))) {
            return JuiceRules.Blow.RANGED;
        }
        return null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void landed(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (event.getAmount() <= 0 || victim.level().isClientSide() || !(event.getSource().getEntity() instanceof ServerPlayer p)
                || p == victim) return;
        JuiceRules.Blow blow = blow(event.getSource(), p);
        if (blow == null || blow == JuiceRules.Blow.OVER_TIME) return;
        ArtifactKind weapon = blow == JuiceRules.Blow.MELEE || blow == JuiceRules.Blow.RANGED
                ? ArtifactNbt.fromStack(p.getMainHandItem()).map(ArtifactGenome::kind).orElse(null) : null;
        boolean crit = CRIT.contains(victim.getId());
        float swing = SWING.getOrDefault(p.getUUID(), 1f);
        double w = JuiceRules.weight(blow, event.getAmount(), victim.getMaxHealth(), weapon, swing, crit, 1);
        Tally t = tally(p);
        t.count++;
        if (w > t.weight) {
            t.weight = w;
            t.target = victim.getId();
            t.flags = (t.flags & JuicePacket.HIT_KILL) | (weapon == null ? 0 : (weapon.ordinal() + 1) << 8);
        }
        t.flags |= (crit ? JuicePacket.HIT_CRIT : 0) | switch (blow) {
            case RELIC -> JuicePacket.HIT_RELIC;
            case MELEE -> JuicePacket.HIT_MELEE;
            default -> JuicePacket.HIT_RANGED;
        };
    }

    @SubscribeEvent
    public static void killed(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || !(event.getSource().getEntity() instanceof ServerPlayer p) || p == victim) return;
        JuiceRules.Blow blow = blow(event.getSource(), p);
        if (blow == null) return;
        Tally t = tally(p);
        t.flags |= JuicePacket.HIT_KILL;
        if (t.target < 0) {
            t.target = victim.getId();
            t.weight = 0.4;
            t.count = Math.max(1, t.count);
        }
    }

    // --- pickups ----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void picked(PlayerEvent.ItemPickupEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Rarity r = JuiceItems.rarity(event.getStack());
        if (r == null || JuiceRules.pickupSound(r) == null) return;
        Tally t = tally(p);
        if (t.pickup == null || r.ordinal() > t.pickup.ordinal()) t.pickup = r;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!TALLY.isEmpty()) {
            for (Map.Entry<UUID, Tally> e : TALLY.entrySet()) {
                ServerPlayer p = WHO.get(e.getKey());
                Tally t = e.getValue();
                if (p == null || p.isRemoved()) continue;
                if (t.target >= 0) send(p, new JuicePacket(JuicePacket.Kind.HITS, t.target, t.flags, (float) Math.max(0, t.weight), t.count));
                if (t.pickup != null) send(p, new JuicePacket(JuicePacket.Kind.PICKUP, t.pickup.ordinal(), 0, 0, 0));
            }
            TALLY.clear();
            WHO.clear();
        }
        CRIT.clear();
        if (event.getServer().getTickCount() % 200 == 0) SWING.keySet().retainAll(onlinePlayers(event));
    }

    private static Set<UUID> onlinePlayers(TickEvent.ServerTickEvent event) {
        Set<UUID> ids = new HashSet<>();
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) ids.add(p.getUUID());
        WEAR.keySet().retainAll(ids);
        return ids;
    }

    // --- artifacts --------------------------------------------------------------------------------------------------

    /** How worn each player's pieces last warned, by slot (with the piece's seed, so a swapped piece starts fresh). */
    private static final Map<UUID, Map<EquipmentSlot, long[]>> WEAR = new HashMap<>();

    /** Every half second (ArtifactService.tick): warns once as a held or worn artifact gets worn, and again near breaking. */
    public static void wear(ServerPlayer player) {
        if (player.getAbilities().instabuild) return;
        boolean first = !WEAR.containsKey(player.getUUID());
        Map<EquipmentSlot, long[]> seen = WEAR.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!(stack.getItem() instanceof ArtifactItem) || !stack.isDamageableItem()
                    || stack.getItem() instanceof com.jams.relicforge.artifact.ArtifactUtilityItem) { // a utility's bar is its charges
                seen.remove(slot);
                continue;
            }
            ArtifactGenome g = ArtifactNbt.fromStack(stack).orElse(null);
            if (g == null) continue;
            int level = JuiceRules.wear(stack.getDamageValue(), stack.getMaxDamage());
            long[] was = seen.get(slot);
            if (was == null || was[0] != g.seed()) {
                // A piece put on already worn warns at once; what is on as the player logs in says nothing.
                seen.put(slot, new long[]{g.seed(), level});
                if (level > 0 && !first) warnWorn(player, stack, level);
                continue;
            }
            if (level > was[1]) warnWorn(player, stack, level);
            was[1] = level;
        }
    }

    private static void warnWorn(ServerPlayer player, ItemStack stack, int level) {
        int left = stack.getMaxDamage() - stack.getDamageValue();
        player.displayClientMessage(Component.translatable(level >= 2 ? "message.relicforge.juice.worn_out" : "message.relicforge.juice.worn",
                stack.getHoverName(), left).withStyle(level >= 2 ? ChatFormatting.RED : ChatFormatting.GOLD), true);
        sound(player, "warn", level >= 2 ? 0.85f : 1f, level >= 2 ? 0.9f : 0.6f);
    }

    /** An artifact broke in use: its moment, so a one-off rolled piece doesn't go out with vanilla's pop. */
    @SubscribeEvent
    public static void broke(PlayerDestroyItemEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getOriginal().getItem() instanceof ArtifactItem)) return;
        ArtifactGenome g = ArtifactNbt.fromStack(event.getOriginal()).orElse(null);
        if (g == null) return;
        banner(p, Component.translatable("message.relicforge.juice.broke", event.getOriginal().getHoverName()),
                g.sigils().isEmpty() ? null : Component.translatable("message.relicforge.juice.broke_line"), JuiceItems.color(g.rarity()), "shatter");
        p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, p.getX(), p.getY() + 1.1, p.getZ(),
                18, 0.3, 0.3, 0.3, 0.35);
    }

    /**
     * The worn set counts changed (ArtifactService.tick): a set bonus that just came on gets a banner and a chime, one
     * that lapsed a quiet step down. {@code before} is null for a player's first count (logging in says nothing).
     */
    public static void sets(ServerPlayer player, @Nullable ArtifactLoadout before, ArtifactLoadout now) {
        if (before == null || before.setCounts().equals(now.setCounts())) return;
        Set<String> keys = new HashSet<>(before.setCounts().keySet());
        keys.addAll(now.setCounts().keySet());
        for (String key : keys) {
            int was = active(key, before.setCount(key)), is = active(key, now.setCount(key));
            if (is == was) continue;
            String name = ArtifactProfile.setName(com.jams.relicforge.RelicContent.artifacts(), key);
            if (is > was) {
                banner(player, Component.translatable("message.relicforge.juice.set_on", name),
                        Component.translatable("message.relicforge.juice.set_on_line", now.setCount(key)), 0x55FFAA, "set_on");
            } else {
                player.displayClientMessage(Component.translatable("message.relicforge.juice.set_off", name)
                        .withStyle(ChatFormatting.DARK_GRAY), true);
                sound(player, "set_off", 1f, 0.6f);
            }
        }
    }

    /** How many of a set's bonuses are on at {@code pieces}. */
    private static int active(String key, int pieces) {
        int n = 0;
        for (ArtifactProfile.SetBonus b : ArtifactProfile.setBonuses(com.jams.relicforge.RelicContent.artifacts(), key, pieces)) {
            if (b.active()) n++;
        }
        return n;
    }

    public static void forget(UUID player) {
        WEAR.remove(player);
        SWING.remove(player);
    }
}
