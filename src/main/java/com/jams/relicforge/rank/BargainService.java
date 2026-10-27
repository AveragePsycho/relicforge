package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rank.Bargains;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The prices bargained relics charge while they sit in the core (rf124, core.rank.Bargains): a fifth of
 * max health held, Facsimiles drawn in, hunger, halved healing, a sealed neighbour slot, and a relic that
 * sulks without kills. What the price buys (more damage) is in CastProfile.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BargainService {
    private BargainService() {}

    private static final UUID FLESH_ID = UUID.fromString("5b1e2a8c-3f0d-4c6e-9a51-7d2e4b8f1c03");
    /** When each player's hungering relics were last fed: player to (seed to game time). Not saved: a restart feeds them. */
    private static final Map<UUID, Map<Long, Long>> FED = new ConcurrentHashMap<>();
    /** Relics already told they're sulking, so the note comes once. */
    private static final Map<UUID, Map<Long, Boolean>> SULKING = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        SpatialCore.get(p).ifPresent(core -> {
            boolean flesh = false, hunted = false, starving = false;
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome g = core.genome(i);
                if (g == null) continue;
                switch (g.rank().bargain()) {
                    case Bargains.FLESH -> flesh = true;
                    case Bargains.HUNTED -> hunted = true;
                    case Bargains.STARVING -> starving = true;
                    case Bargains.HUNGERING -> hunger(p, g);
                    default -> {}
                }
            }
            // Sundries (S11 A): a carried Fabled or Mythic sundry carries its price too (not hunger or seals: they're a seat's).
            for (RelicGenome g : sundries(p)) {
                switch (g.rank().bargain()) {
                    case Bargains.FLESH -> flesh = true;
                    case Bargains.HUNTED -> hunted = true;
                    case Bargains.STARVING -> starving = true;
                    default -> {}
                }
            }
            flesh(p, flesh);
            if (starving && !p.getAbilities().invulnerable) p.causeFoodExhaustion((float) Bargains.STARVING_EXHAUSTION);
            if (hunted && p.tickCount % 100 == 0 && !p.isCreative() && !p.isSpectator()) draw(p);
        });
    }

    private static void flesh(ServerPlayer p, boolean on) {
        AttributeInstance max = p.getAttribute(Attributes.MAX_HEALTH);
        if (max == null) return;
        boolean has = max.getModifier(FLESH_ID) != null;
        if (on && !has) {
            max.addTransientModifier(new AttributeModifier(FLESH_ID, "relicforge bargain: flesh", -Bargains.FLESH_SHARE,
                    AttributeModifier.Operation.MULTIPLY_TOTAL));
            if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        } else if (!on && has) {
            max.removeModifier(FLESH_ID);
        }
    }

    /** Every Facsimile in range that isn't already after someone turns on you. */
    private static void draw(ServerPlayer p) {
        for (Facsimile f : p.serverLevel().getEntitiesOfClass(Facsimile.class, p.getBoundingBox().inflate(Bargains.HUNTED_RANGE))) {
            if (f.getTarget() == null && f.isAlive()) f.setTarget(p);
        }
    }

    private static void hunger(ServerPlayer p, RelicGenome g) {
        long now = p.level().getGameTime();
        Map<Long, Long> fed = FED.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        long last = fed.computeIfAbsent(g.seed(), k -> now);
        boolean sulk = now - last > Bargains.HUNGER_SECONDS * 20L;
        Map<Long, Boolean> told = SULKING.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        if (sulk && !told.getOrDefault(g.seed(), false)) {
            told.put(g.seed(), true);
            p.displayClientMessage(Component.translatable("message.relicforge.bargain.sulking", g.name()).withStyle(ChatFormatting.DARK_RED), true);
            p.level().playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.8f, 0.6f);
        }
    }

    /** Whether this player's relic with this seed is sulking for want of a kill. */
    public static boolean sulking(Player p, RelicGenome g) {
        if (!g.rank().bargain().equals(Bargains.HUNGERING)) return false;
        Map<Long, Long> fed = FED.get(p.getUUID());
        Long last = fed == null ? null : fed.get(g.seed());
        return last != null && p.level().getGameTime() - last > Bargains.HUNGER_SECONDS * 20L;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || event.getEntity() == p) return;
        Map<Long, Long> fed = FED.get(p.getUUID());
        if (fed == null || fed.isEmpty()) return;
        long now = p.level().getGameTime();
        Map<Long, Boolean> told = SULKING.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        for (Map.Entry<Long, Long> e : fed.entrySet()) {
            if (told.getOrDefault(e.getKey(), false)) {
                p.displayClientMessage(Component.translatable("message.relicforge.bargain.fed").withStyle(ChatFormatting.DARK_GREEN), true);
            }
            e.setValue(now);
            told.put(e.getKey(), false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        boolean[] unmended = {false};
        SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome g = core.genome(i);
                if (g != null && g.rank().bargain().equals(Bargains.UNMENDED)) unmended[0] = true;
            }
        });
        if (!unmended[0]) for (RelicGenome g : sundries(p)) if (g.rank().bargain().equals(Bargains.UNMENDED)) unmended[0] = true;
        if (unmended[0]) event.setAmount((float) (event.getAmount() * Bargains.UNMENDED_HEALING));
    }

    /** The relics of the Fabled and Mythic sundries {@code p} carries (inventory and Kit). */
    static java.util.List<RelicGenome> sundries(Player p) {
        java.util.List<RelicGenome> out = new java.util.ArrayList<>();
        for (var s : com.jams.relicforge.sundry.SundryItem.carried(p)) {
            com.jams.relicforge.sundry.SundryNbt.fromStack(s).filter(g -> g.rarity().atLeast(com.jams.relicforge.core.relic.Rarity.FABLED))
                    .ifPresent(g -> out.add(g.relic()));
        }
        return out;
    }

    /** Whether the relic in seat {@code slot} is sealed by the relic before it (the seat before, see SpatialCore.neighbour). */
    public static boolean sealed(SpatialCore core, int slot) {
        int before = core.neighbour(slot, -1, true);
        RelicGenome g = core.genome(before);
        return g != null && g.rank().bargain().equals(Bargains.SEALED);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SULKING.remove(event.getEntity().getUUID());
    }
}
