package com.jams.relicforge.release;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.release.ReleaseRules;
import com.jams.relicforge.core.release.SpiritBond;
import com.jams.relicforge.core.release.SpiritPanel;
import com.jams.relicforge.core.rite.ReleaseRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Release in play (2026-10-19, core.rite.ReleaseRite): drawing the sealed blade, releasing it stage by stage, its
 * techniques, the seal and the rest after, and the entries that work beside it (Spirit Cut, Kindred Edge). The duels that
 * teach the stages are {@link SpiritTrials}. A release is one per player at a time and lives only in memory: its
 * attribute changes are transient, so a restart or a logout simply ends it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ReleaseService {
    private ReleaseService() {}

    /** On the relic stack: the spirit bond (core.release.SpiritBond) as JSON. */
    public static final String BOND = "RelicSpirit";
    /** On a creature: who cut the spirit into it, and until when. */
    static final String CUT = "RelicSpiritCut";

    private static final UUID DAMAGE_ID = UUID.fromString("0f7d2c64-41b8-4f0e-9a52-8a1e3b7c5d01");
    private static final UUID SPEED_ID = UUID.fromString("0f7d2c64-41b8-4f0e-9a52-8a1e3b7c5d02");
    private static final UUID ARMOR_ID = UUID.fromString("0f7d2c64-41b8-4f0e-9a52-8a1e3b7c5d03");
    private static final UUID TOUGHNESS_ID = UUID.fromString("0f7d2c64-41b8-4f0e-9a52-8a1e3b7c5d04");

    /** A blade released now. */
    private static final class Active {
        final long seed;
        final RelicGenome genome;
        final Rite rite;
        int stage, peak;
        long end, start;
        /** Ticks the release has been drawn out by (cuts, Union's blows), and the most it may be. */
        int extended;
        @Nullable UUID ally;

        Active(RelicGenome genome, Rite rite) {
            this.seed = genome.seed();
            this.genome = genome;
            this.rite = rite;
        }

        int baseTicks() {
            return ReleaseRite.ticks(rite, stage);
        }
    }

    private static final Map<UUID, Active> ACTIVE = new ConcurrentHashMap<>();
    /** When each (player, relic) may release again: game time. Not saved, like every rite's rest. */
    private static final Map<UUID, Map<Long, Long>> RESTED_AT = new ConcurrentHashMap<>();
    /** When each (player, technique) may be used again. */
    private static final Map<UUID, Map<String, Long>> TECH_READY = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            // Only a player draws the blade (a bearer's Release relic stays sheathed: RiteRuntime.PLAYER_ONLY).
            if (ctx.echo() || ctx.depth() > 0 || !(ctx.caster() instanceof ServerPlayer p)) return Targeting.Hit.none();
            press(p, ctx, rite, PressBindings.taken(p, ctx.genome()));
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return ReleaseRite.actions(where(player, genome, rite));
        }

        /** A release while the blade still rests, a technique still resting: refused before it's paid for. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (action == null) return null; // a draw
            Active a = ACTIVE.get(player.getUUID());
            if (a != null && a.seed != genome.seed()) return null;
            boolean release = action.equals(ReleaseRite.RELEASE) || action.equals(ReleaseRite.FULL) || action.equals(ReleaseRite.UNION);
            if (release && a == null && !rested(player, genome.seed())) return Component.translatable("message.relicforge.release.resting");
            SpiritBond b = bond(player, genome.seed());
            String art = switch (action) {
                case ReleaseRite.TECH -> b.primaryArt();
                case ReleaseRite.TECH_SECOND -> b.secondaryArt().isEmpty() ? b.primaryArt() : b.secondaryArt();
                case ReleaseRite.TECH_FULL -> b.fullArt();
                case ReleaseRite.TECH_UNION -> b.unionArt();
                default -> null;
            };
            if (art == null || a == null || MartialArt.byId(art) == null) return null;
            long now = player.level().getGameTime();
            Long ready = TECH_READY.getOrDefault(player.getUUID(), Map.of()).get(art);
            return ready != null && now < ready ? Component.translatable("message.relicforge.release.technique_resting",
                    Component.translatable("relicforge.delivery." + art), (ready - now + 19) / 20) : null;
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite,
                Map<String, String> view) {
            return SpiritPanel.page(bond(stack), rite, info(player, genome));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite,
                com.jams.relicforge.core.ui.panel.PanelAction action, Map<String, String> view) {
            SpiritBond before = bond(stack);
            SpiritPanel.Result r = SpiritPanel.apply(before, rite, action, info(player, genome));
            if (!r.bond().equals(before)) setBond(stack, r.bond());
            String c = r.command();
            if (c.startsWith(SpiritPanel.DO_CHALLENGE)) {
                player.closeContainer();
                SpiritTrials.challenge(player, genome, rite, parse(c.substring(SpiritPanel.DO_CHALLENGE.length())), false);
            } else if (c.startsWith(SpiritPanel.DO_SPAR)) {
                player.closeContainer();
                SpiritTrials.challenge(player, genome, rite, parse(c.substring(SpiritPanel.DO_SPAR.length())), true);
            } else if (c.equals(SpiritPanel.DO_SEAL)) {
                Active a = ACTIVE.get(player.getUUID());
                if (a != null && a.seed == genome.seed()) seal(player, a, true);
            }
        }
    };

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // --- the bond on the stack ----------------------------------------------------------------------

    public static SpiritBond bond(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(BOND) ? SpiritBond.NEW : SpiritBond.fromJson(tag.getString(BOND));
    }

    public static void setBond(ItemStack stack, SpiritBond bond) {
        if (bond.equals(SpiritBond.NEW)) stack.removeTagKey(BOND);
        else stack.getOrCreateTag().putString(BOND, bond.toJson());
    }

    /** The bond of {@code player}'s relic with this seed (in the core or in hand), or a new one. */
    static SpiritBond bond(Player player, long seed) {
        ItemStack s = ThrallService.relicStack(player, seed);
        return s.isEmpty() ? SpiritBond.NEW : bond(s);
    }

    static SpiritPanel.Info info(ServerPlayer player, RelicGenome genome) {
        Active a = ACTIVE.get(player.getUUID());
        boolean here = !com.jams.relicforge.dimension.DimensionTravel.ours(player.level().dimension())
                && !com.jams.relicforge.effect.DuelService.duelling(player);
        return new SpiritPanel.Info(genome.level(), player.level().getGameTime(), a != null && a.seed == genome.seed() ? a.stage : 0, here);
    }

    /** What a press finds: the stage released, the blade in hand, what's learned. */
    static ReleaseRite.Press where(ServerPlayer player, RelicGenome genome, Rite rite) {
        Active a = ACTIVE.get(player.getUUID());
        int active = a != null && a.seed == genome.seed() ? a.stage : 0;
        SpiritBond b = bond(player, genome.seed());
        int learned = Math.min(b.learned(), ReleaseRite.stages(rite));
        return new ReleaseRite.Press(active, blade(player, genome.seed()) != null, learned, rested(player, genome.seed()),
                rite.flag("quick"), !b.secondaryArt().isEmpty());
    }

    private static boolean rested(Player p, long seed) {
        Long at = RESTED_AT.getOrDefault(p.getUUID(), Map.of()).get(seed);
        return at == null || p.level().getGameTime() >= at;
    }

    // --- presses ------------------------------------------------------------------------------------

    private static void press(ServerPlayer p, CastContext ctx, Rite rite, @Nullable String action) {
        if (action == null) action = ReleaseRite.DRAW;
        RelicGenome g = ctx.genome();
        SpiritBond b = bond(p, g.seed());
        Active a = ACTIVE.get(p.getUUID());
        if (a != null && a.seed != g.seed() && !action.equals(ReleaseRite.DRAW)) return; // another blade is out
        switch (action) {
            case ReleaseRite.RELEASE -> release(p, g, rite, ReleaseRules.RELEASE);
            case ReleaseRite.FULL -> release(p, g, rite, ReleaseRules.FULL);
            case ReleaseRite.UNION -> release(p, g, rite, ReleaseRules.UNION);
            case ReleaseRite.TECH -> technique(p, ctx, b.primaryArt());
            case ReleaseRite.TECH_SECOND -> technique(p, ctx, b.secondaryArt().isEmpty() ? b.primaryArt() : b.secondaryArt());
            case ReleaseRite.TECH_FULL -> technique(p, ctx, b.fullArt());
            case ReleaseRite.TECH_UNION -> technique(p, ctx, b.unionArt());
            case ReleaseRite.SEAL -> {
                if (a != null) seal(p, a, true);
            }
            default -> draw(p, g, rite);
        }
    }

    /** The sealed blade in hand (a fresh one replaces an old). */
    static void draw(ServerPlayer p, RelicGenome g, Rite rite) {
        Active a = ACTIVE.get(p.getUUID());
        if (a != null && a.seed == g.seed()) return; // released: it's already out
        RelicGenome blade = bladeGenome(g, ReleaseRite.form(rite, ReleaseRules.SEALED));
        ConjuredSpec spec = ConjuredSpec.of(blade, RelicContent.pool());
        if (spec == null || !arm(p, blade, spec.lifetimeTicks())) return;
        Vec3 hand = Targeting.handPos(p);
        Visuals.conjure(p.serverLevel(), g, hand, p.getLookAngle());
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, 0.9f, 0.8f);
        SpiritBond b = bond(p, g.seed());
        p.displayClientMessage(Component.translatable(b.learned() > 0 ? "message.relicforge.release.drawn" : "message.relicforge.release.sealed",
                rite.str("call", ""), b.named() ? rite.str("name", "") : "?", Component.keybind("key.relicforge.panel")).withStyle(ChatFormatting.AQUA), true);
    }

    /** Releases the blade to {@code stage} (from the sheath, or up from a lower stage). */
    static void release(ServerPlayer p, RelicGenome g, Rite rite, int stage) {
        SpiritBond b = bond(p, g.seed());
        if (stage > Math.min(b.learned(), ReleaseRite.stages(rite))) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a != null && a.seed != g.seed()) return;
        if (a == null && !rested(p, g.seed())) {
            com.jams.relicforge.juice.Juice.refused(p, Component.translatable("message.relicforge.release.resting").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (a != null && stage <= a.stage) return;
        RelicGenome blade = bladeGenome(g, ReleaseRite.form(rite, stage));
        int ticks = ReleaseRite.ticks(rite, stage);
        if (!arm(p, blade, ticks + 40)) return;
        long now = p.level().getGameTime();
        if (a == null) {
            a = new Active(g, rite);
            ACTIVE.put(p.getUUID(), a);
        }
        a.stage = stage;
        a.peak = Math.max(a.peak, stage);
        a.start = now;
        a.end = now + ticks;
        a.extended = 0;
        modifiers(p, rite, stage);
        if (stage == ReleaseRules.UNION) standBeside(p, a, ticks);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/release");
        if (stage == ReleaseRules.UNION) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/release_mythic");

        // The moment: the blade wakes in a column of its element, its name called across the screen.
        ServerLevel level = p.serverLevel();
        Visuals.cue(level, g, PowerCue.RELEASE, p.position(), Targeting.handPos(p), p.getBbHeight(), stage);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), stage >= ReleaseRules.FULL ? SoundEvents.WARDEN_SONIC_BOOM : SoundEvents.TRIDENT_RIPTIDE_3,
                SoundSource.PLAYERS, stage >= ReleaseRules.FULL ? 0.8f : 1.0f, stage >= ReleaseRules.FULL ? 0.7f : 0.9f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2f, 0.6f + 0.15f * stage);
        String name = rite.str("name", ""), call = rite.str("call", "");
        Component title = switch (stage) {
            case ReleaseRules.FULL -> Component.translatable("message.relicforge.release.banner.full", name);
            case ReleaseRules.UNION -> Component.translatable("message.relicforge.release.banner.union", name);
            default -> Component.translatable("message.relicforge.release.banner.release", call, name);
        };
        com.jams.relicforge.juice.Juice.banner(p, title, Component.translatable("release.relicforge.stage." + ReleaseRules.STAGES.get(stage)),
                color(g), "banner");
    }

    /** Ends the release: back to the sealed blade, the rest begins, and after a Full Release, exhaustion. */
    static void seal(ServerPlayer p, Active a, boolean early) {
        ACTIVE.remove(p.getUUID(), a);
        clearModifiers(p);
        if (a.ally != null && p.serverLevel().getEntity(a.ally) instanceof Doppelganger d) com.jams.relicforge.rank.Doppelgangers.fade(d);
        long now = p.level().getGameTime();
        RESTED_AT.computeIfAbsent(p.getUUID(), k -> new ConcurrentHashMap<>())
                .put(a.seed, now + ReleaseRules.restTicks(a.peak, a.rite.flag("quick")));
        if (a.peak >= ReleaseRules.FULL) {
            int t = ReleaseRite.exhaustion(a.rite);
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, t, 0));
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, t, 0));
        }
        // The blade settles back into its sealed shape for a little while.
        arm(p, bladeGenome(a.genome, ReleaseRite.form(a.rite, ReleaseRules.SEALED)), 200);
        Visuals.cue(p.serverLevel(), a.genome, PowerCue.SEAL, p.position(), Targeting.handPos(p), p.getBbHeight(), a.peak);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.PLAYERS, 1.0f, 0.6f);
        p.displayClientMessage(Component.translatable(early ? "message.relicforge.release.sealed_early" : "message.relicforge.release.ends",
                ReleaseRules.restTicks(a.peak, a.rite.flag("quick")) / 20).withStyle(ChatFormatting.GRAY), true);
    }

    /** A learned technique, swung with the blade in hand at the stage's strength. */
    private static void technique(ServerPlayer p, CastContext ctx, String id) {
        MartialArt art = MartialArt.byId(id);
        Active a = ACTIVE.get(p.getUUID());
        if (art == null || a == null) return;
        long now = p.level().getGameTime();
        Map<String, Long> ready = TECH_READY.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        if (now < ready.getOrDefault(id, 0L)) {
            com.jams.relicforge.juice.Juice.refused(p, Component.translatable("message.relicforge.release.technique_resting",
                    Component.translatable("relicforge.delivery." + id), (ready.get(id) - now + 19) / 20).withStyle(ChatFormatting.GRAY));
            return;
        }
        if (!toHand(p, a.seed)) return;
        ready.put(id, now + Math.max(ReleaseRules.TECHNIQUE_MIN_TICKS, art.cooldown));
        com.jams.relicforge.cast.martial.Martial.fire(ctx.withIntensity(ctx.intensity() * ReleaseRules.TECHNIQUE_POWER[a.stage]), art);
    }

    // --- the blade ----------------------------------------------------------------------------------

    /** The blade as a conjured weapon of {@code form}: the relic's own payloads, element and signature. */
    static RelicGenome bladeGenome(RelicGenome g, String form) {
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), "conjured_armament", form, g.payloads(), g.motifs(),
                g.modifiers(), g.elements(), g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon(), g.signature(), g.rank());
    }

    /** Puts the blade in {@code p}'s main hand for {@code ticks}, replacing this relic's earlier blade. */
    private static boolean arm(ServerPlayer p, RelicGenome blade, int ticks) {
        Item item = ModItems.conjured(blade.form());
        if (item == null) return false;
        Inventory inv = p.getInventory();
        int was = -1;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (ours(p, s, blade.seed())) {
                inv.setItem(i, ItemStack.EMPTY);
                if (was < 0) was = i;
            }
        }
        ItemStack stack = ConjuredItem.create(item, blade, p.getUUID(), p.level().getGameTime(), ticks, 1.0, 1);
        if (was >= 0) {
            // The blade changes shape where it is.
            inv.setItem(was, stack);
            return true;
        }
        ItemStack held = p.getMainHandItem();
        if (held.isEmpty()) {
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        } else {
            int free = inv.getFreeSlot();
            if (free >= 0) {
                inv.setItem(free, held);
                p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            } else if (!inv.add(stack)) {
                p.drop(stack, false);
            }
        }
        return true;
    }

    private static boolean ours(Player p, ItemStack s, long seed) {
        return ConjuredItem.isConjured(s) && ConjuredItem.sourceSeed(s) == seed && p.getUUID().equals(ConjuredItem.owner(s));
    }

    /** The slot of this relic's blade in {@code p}'s inventory, or null. */
    @Nullable
    static Integer blade(Player p, long seed) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (ours(p, inv.getItem(i), seed)) return i;
        return null;
    }

    /** Brings the blade into the main hand for a technique (swapping with what's there); false if it's gone. */
    private static boolean toHand(ServerPlayer p, long seed) {
        if (ours(p, p.getMainHandItem(), seed)) return true;
        Integer slot = blade(p, seed);
        if (slot == null) return false;
        Inventory inv = p.getInventory();
        ItemStack blade = inv.getItem(slot), held = p.getMainHandItem();
        inv.setItem(slot, held);
        p.setItemInHand(InteractionHand.MAIN_HAND, blade);
        return true;
    }

    // --- the release's changes ----------------------------------------------------------------------

    private static void modifiers(ServerPlayer p, Rite rite, int stage) {
        clearModifiers(p);
        add(p, Attributes.ATTACK_DAMAGE, DAMAGE_ID, ReleaseRite.damage(rite, stage), AttributeModifier.Operation.MULTIPLY_TOTAL);
        add(p, Attributes.MOVEMENT_SPEED, SPEED_ID, ReleaseRules.SPEED[stage], AttributeModifier.Operation.MULTIPLY_TOTAL);
        add(p, Attributes.ARMOR, ARMOR_ID, ReleaseRules.ARMOR[stage], AttributeModifier.Operation.ADDITION);
        add(p, Attributes.ARMOR_TOUGHNESS, TOUGHNESS_ID, ReleaseRules.TOUGHNESS[stage], AttributeModifier.Operation.ADDITION);
    }

    private static void add(ServerPlayer p, Attribute attribute, UUID id, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null || amount == 0) return;
        inst.removeModifier(id);
        inst.addTransientModifier(new AttributeModifier(id, "Release", amount, op));
    }

    private static void clearModifiers(Player p) {
        for (var e : List.of(Map.entry(Attributes.ATTACK_DAMAGE, DAMAGE_ID), Map.entry(Attributes.MOVEMENT_SPEED, SPEED_ID),
                Map.entry(Attributes.ARMOR, ARMOR_ID), Map.entry(Attributes.ARMOR_TOUGHNESS, TOUGHNESS_ID))) {
            AttributeInstance inst = p.getAttribute(e.getKey());
            if (inst != null) inst.removeModifier(e.getValue());
        }
    }

    /** Union (Mythic): the spirit stands up out of the blade beside you, in your shape and its own light, and fights with you. */
    private static void standBeside(ServerPlayer p, Active a, int ticks) {
        ServerLevel level = p.serverLevel();
        Doppelganger d = ModEntities.DOPPELGANGER.get().create(level);
        if (d == null) return;
        Vec3 side = p.getLookAngle().multiply(1, 0, 1).normalize().yRot((float) -Math.PI / 2);
        Vec3 at = p.position().add(side.scale(1.4));
        d.moveTo(at.x, at.y, at.z, p.getYRot(), 0);
        d.bind(p, ticks, 1.0);
        d.makeSpirit(color(a.genome), false);
        SpiritTrials.dress(d, p, bladeGenome(a.genome, ReleaseRite.form(a.rite, ReleaseRules.UNION)), ticks,
                p.getMaxHealth() * 0.6, ReleaseRules.SPIRIT_ATTACK[ReleaseRules.UNION]);
        d.setCustomName(Component.literal(a.rite.str("name", "")));
        level.addFreshEntity(d);
        a.ally = d.getUUID();
        Visuals.cue(level, a.genome, PowerCue.RELEASE, at, at.add(0, 1, 0), d.getBbHeight(), ReleaseRules.SEALED);
    }

    static int color(RelicGenome g) {
        return ElementStyle.primary(g.elements()).color();
    }

    // --- spirit cut and kindred edge ----------------------------------------------------------------

    /** Spirit Cut: {@code caster}'s blade spirit is cut into {@code target} for {@code ticks}. */
    public static void cut(LivingEntity caster, LivingEntity target, int ticks) {
        if (!(caster instanceof Player)) return;
        CompoundTag t = new CompoundTag();
        t.putUUID("Owner", caster.getUUID());
        t.putLong("Until", target.level().getGameTime() + ticks);
        target.getPersistentData().put(CUT, t);
        if (target.level() instanceof ServerLevel sl) {
            Visuals.tinted(sl, 0xEAF2FF, PowerCue.SPIRIT_CUT, target.position().add(0, target.getBbHeight() * 0.6, 0), caster.position(),
                    target.getBbWidth(), 0);
        }
    }

    private static boolean cutBy(LivingEntity target, UUID owner) {
        CompoundTag t = target.getPersistentData().getCompound(CUT);
        return t.hasUUID("Owner") && t.getUUID("Owner").equals(owner) && target.level().getGameTime() < t.getLong("Until");
    }

    /** Kindred Edge: while the caster's blade is released, this hit also lands {@code share} more as the blade's spirit, in its element. */
    public static void resonate(CastContext ctx, LivingEntity target, double share) {
        Active a = ACTIVE.get(ctx.caster().getUUID());
        if (a == null || a.seed == ctx.genome().seed() || ctx.depth() > 0) return;
        CastContext blade = CastContext.of(ctx.caster(), a.genome, ctx.intensity()).deeper(1.0);
        target.invulnerableTime = 0;
        AfflictionService.damage(blade, target, ctx.profile().damage() * share * ctx.intensity(), "");
    }

    /** Whether {@code player} has a blade released now (and at which stage, 0 if not). */
    public static int released(Player player) {
        Active a = ACTIVE.get(player.getUUID());
        return a == null ? 0 : a.stage;
    }

    // --- events -------------------------------------------------------------------------------------

    /** The released blade's blows: cut creatures take more and give time back; Union's every blow holds it open. */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        Entity src = event.getSource().getEntity();
        if (!(src instanceof ServerPlayer p) || event.getSource().getDirectEntity() != p) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null || !ours(p, p.getMainHandItem(), a.seed)) return;
        LivingEntity target = event.getEntity();
        if (target == p) return;
        if (cutBy(target, p.getUUID())) {
            event.setAmount(event.getAmount() * (float) (1 + ReleaseRules.CUT_BONUS));
            extend(a, ReleaseRules.CUT_REFUND_TICKS);
        }
        if (a.stage == ReleaseRules.UNION) extend(a, ReleaseRules.UNION_EXTEND_TICKS);
    }

    /** Draws the release out by {@code ticks}, never past its cap (half again its length; Union, twice). */
    private static void extend(Active a, int ticks) {
        double cap = a.stage == ReleaseRules.UNION ? ReleaseRules.UNION_CAP - 1 : 0.5;
        int room = (int) Math.round(a.baseTicks() * cap) - a.extended;
        int add = Math.max(0, Math.min(ticks, room));
        a.extended += add;
        a.end += add;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (Iterator<Map.Entry<UUID, Active>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Active> e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Active a = e.getValue();
            if (p == null) {
                it.remove();
                continue;
            }
            long now = p.level().getGameTime();
            // Out of time, or the blade is gone (dissolved, taken off, the player died): it seals.
            if (now >= a.end || blade(p, a.seed) == null || !p.isAlive()) {
                seal(p, a, false);
                continue;
            }
            if (a.stage >= ReleaseRules.FULL && now % 10 == 0) {
                Visuals.cue(p.serverLevel(), a.genome, PowerCue.RELEASE_AURA, p.position(), Targeting.handPos(p), p.getBbHeight(), a.stage);
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        Active a = ACTIVE.remove(id);
        if (a != null) clearModifiers(event.getEntity());
        TECH_READY.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.clear();
        RESTED_AT.clear();
        TECH_READY.clear();
    }
}
