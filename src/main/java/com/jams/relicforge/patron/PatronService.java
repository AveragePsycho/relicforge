package com.jams.relicforge.patron;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.patron.Pact;
import com.jams.relicforge.core.patron.PatronKind;
import com.jams.relicforge.core.patron.PatronKind.Categories;
import com.jams.relicforge.core.patron.PatronKind.Places;
import com.jams.relicforge.core.patron.PatronKind.Rules;
import com.jams.relicforge.core.patron.PatronPanel;
import com.jams.relicforge.core.patron.PatronRequest;
import com.jams.relicforge.core.patron.PatronSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.PatronRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.summon.Remains;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Patron in play (cornerstone idea 16, core.rite.PatronRite). The pact (core.patron.Pact) is kept on the relic's
 * stack. Favour comes from kills of the kinds the patron likes (whatever made them, while the relic is equipped, as a
 * necromancer's ossuary fills), from kills the {@code offering} payload marked, from offerings handed over on the
 * relic's panel page, and from deeds done. It is spent on boons (cast, a kill by chance, or a killing blow turned
 * aside) and at Mythic on calling the patron itself onto the field as a great thrall for a moment. Gifts it has
 * granted are kept up on the bearer while it is content. Deeds are followed here: kills, places, offerings and the
 * rules they ask kept (broken by being hurt, eating, or wearing armour).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PatronService {
    private PatronService() {}

    /** The stack tag holding the pact. */
    public static final String TAG = "RelicPact";
    /** A creature's persistent tag naming who offered it (the offering payload) and until when. */
    public static final String OFFERED = "RelicforgeOffered";
    /** Set on a creature whose death has fed its patrons. */
    static final String FED = "RelicforgePatronFed";
    /** Favour a kill is worth before the patron's liking: its max health over this, within {@link #KILL_MIN}-{@link #KILL_MAX}. */
    static final double KILL_SCALE = 10, KILL_MIN = 0.5, KILL_MAX = 6;
    /** A liked kill's weight, and an offered one's (offering payload). Bosses add {@link #BOSS} on top. */
    static final double LIKED = 2.5, OFFERED_KILL = 3, BOSS = 20;
    /** Gifts are kept up this often (ticks), each lasting long enough never to flicker (night vision blinks under 10 s). */
    static final int GIFT_EVERY = 100, GIFT_TICKS = 400, GIFT_LOW = 240;

    public static final String BOON = PatronRite.BOON, CALL = PatronRite.CALL, PETITION = PatronRite.PETITION;

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            if (CALL.equals(action)) call(p, ctx.genome(), rite);
            else if (PETITION.equals(action)) petition(p, ctx.genome(), rite);
            else boon(p, ctx.genome(), rite, false);
            return Targeting.Hit.none();
        }

        /** A boon or a call the patron won't grant (wrathful, not enough favour, already beside you): refused before it's paid for. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @javax.annotation.Nullable String action) {
            if (PETITION.equals(action)) return null;
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            PatronSpec spec = PatronSpec.of(rite);
            boolean call = CALL.equals(action);
            if (stack.isEmpty() || call && (!spec.callable() || !RelicContent.bodies().complete())) return null;
            if (call && called(player, genome.seed())) return Component.translatable("message.relicforge.patron.already", spec.fullName());
            long now = player.level().getGameTime();
            // The pact as settling would leave it (without saying so: nothing is written here).
            Pact pact = pact(stack).check(now, spec).pact();
            if (pact.mood(now, spec) == Pact.Mood.WRATHFUL) return Component.translatable("message.relicforge.patron.wrathful", spec.fullName());
            double cost = call ? spec.callCost() : spec.boonCost();
            if (pact.spend(cost, now, spec) == null) {
                return Component.translatable("message.relicforge.patron.unmoved", spec.fullName(), (int) Math.ceil(cost - pact.favourAt(now, spec)));
            }
            return null;
        }

        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            // A kill relic's patron answers some kills with its boon, when it can afford one.
            if (ctx.caster() instanceof ServerPlayer p && trigger.equals(Rite.KILL)
                    && ctx.level().getRandom().nextDouble() < PatronSpec.of(rite).chance()) {
                boon(p, ctx.genome(), rite, true);
            }
        }

        @Override
        public boolean fatal(CastContext ctx, Rite rite) {
            return ctx.caster() instanceof ServerPlayer p && save(p, ctx.genome(), rite);
        }

        @Override
        public List<Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            PatronSpec spec = PatronSpec.of(rite);
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            Pact pact = pact(stack);
            long now = player.level().getGameTime();
            boolean canCall = spec.callable() && !called(player, genome.seed()) && pact.favourAt(now, spec) >= spec.callCost();
            return PatronRite.actions(canCall, spec.requests());
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            PatronSpec spec = PatronSpec.of(rite);
            Pact pact = settle(player, stack, genome, spec);
            return PatronPanel.page(spec, pact, player.level().getGameTime(), carried(player, spec.patron()), called(player, genome.seed()));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            PatronSpec spec = PatronSpec.of(rite);
            long now = player.level().getGameTime();
            String w = action.widget();
            switch (w) {
                case PatronPanel.BOON -> boon(player, genome, rite, false);
                case PatronPanel.CALL -> call(player, genome, rite);
                case PatronPanel.PETITION -> petition(player, genome, rite);
                case PatronPanel.ACCEPT -> report(player, stack, genome, spec, pact(stack).accept(now));
                case PatronPanel.REFUSE -> report(player, stack, genome, spec, pact(stack).refuse(now, spec));
                case PatronPanel.ABANDON -> report(player, stack, genome, spec, pact(stack).abandon(now, spec));
                default -> {
                    if (w.startsWith(PatronPanel.OFFER)) {
                        List<PatronPanel.Carried> carried = carried(player, spec.patron());
                        int i;
                        try {
                            i = Integer.parseInt(w.substring(PatronPanel.OFFER.length()));
                        } catch (NumberFormatException e) {
                            return;
                        }
                        if (i >= 0 && i < carried.size()) offer(player, stack, genome, spec, carried.get(i));
                    }
                }
            }
        }
    };

    // --- the pact on the stack ---------------------------------------------------------------------------

    public static Pact pact(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? Pact.NEW : Pact.fromJson(tag.getString(TAG));
    }

    static void setPact(Player p, ItemStack stack, Pact pact) {
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putString(TAG, pact.toJson());
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
    }

    /** The pact, with any deed settled that has finished or run out since. */
    static Pact settle(ServerPlayer p, ItemStack stack, RelicGenome genome, PatronSpec spec) {
        Pact pact = pact(stack);
        Pact.Outcome o = pact.check(p.level().getGameTime(), spec);
        if (o.event() != Pact.Event.NONE) report(p, stack, genome, spec, o);
        return o.pact();
    }

    /** Saves a change and says what happened. */
    static void report(ServerPlayer p, ItemStack stack, RelicGenome genome, PatronSpec spec, Pact.Outcome o) {
        if (o.pact().equals(pact(stack)) && o.event() == Pact.Event.NONE) return;
        setPact(p, stack, o.pact());
        String who = spec.fullName();
        switch (o.event()) {
            case OFFERED -> tell(p, Component.translatable("message.relicforge.patron.asks", who,
                    Component.translatable("message.relicforge.patron.see_panel", Component.keybind("key.relicforge.panel"))), ChatFormatting.GOLD);
            case ACCEPTED -> {
                tell(p, Component.translatable("message.relicforge.patron.accepted", who), ChatFormatting.GOLD);
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/patron");
            }
            case REFUSED -> tell(p, Component.translatable("message.relicforge.patron.refused", who), ChatFormatting.GRAY);
            case DONE -> {
                tell(p, Component.translatable("message.relicforge.patron.done", who), ChatFormatting.GOLD);
                cue(p, genome, PowerCue.RESOURCE_FULL, spec);
            }
            case GIFT -> {
                tell(p, Component.translatable("message.relicforge.patron.gift", who), ChatFormatting.GOLD);
                cue(p, genome, PowerCue.BOON, spec);
                RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 0.7f);
            }
            case FAILED -> {
                tell(p, Component.translatable("message.relicforge.patron.failed", who), ChatFormatting.RED);
                RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 0.4f, 0.6f);
            }
            default -> {}
        }
    }

    // --- spending favour ----------------------------------------------------------------------------------

    /**
     * A boon: the patron's effects for its seconds (longer as it's pleased), for favour.
     *
     * @param quiet a kill drew it: say nothing when it can't be paid
     */
    static void boon(ServerPlayer p, RelicGenome genome, Rite rite, boolean quiet) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return;
        PatronSpec spec = PatronSpec.of(rite);
        long now = p.level().getGameTime();
        Pact pact = settle(p, stack, genome, spec);
        Pact.Mood mood = pact.mood(now, spec);
        if (mood == Pact.Mood.WRATHFUL) {
            if (!quiet) refuse(p, Component.translatable("message.relicforge.patron.wrathful", spec.fullName()));
            return;
        }
        Pact paid = pact.spend(spec.boonCost(), now, spec);
        if (paid == null) {
            if (!quiet) refuse(p, Component.translatable("message.relicforge.patron.unmoved", spec.fullName(),
                    (int) Math.ceil(spec.boonCost() - pact.favourAt(now, spec))));
            return;
        }
        setPact(p, stack, paid);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/patron");
        int ticks = (int) Math.round(spec.boonSeconds() * mood.boon * 20);
        for (PatronKind.Effect e : spec.patron().boon()) give(p, e, spec.boonBoost(), ticks, false);
        cue(p, genome, PowerCue.BOON, spec);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.9f, 0.8f);
        tell(p, Component.translatable("message.relicforge.patron.boon", spec.fullName()), ChatFormatting.GOLD);
    }

    /** A killing blow turned aside for favour (a pure passive's patron). */
    static boolean save(ServerPlayer p, RelicGenome genome, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return false;
        PatronSpec spec = PatronSpec.of(rite);
        long now = p.level().getGameTime();
        Pact pact = settle(p, stack, genome, spec);
        if (pact.mood(now, spec) == Pact.Mood.WRATHFUL) return false;
        Pact paid = pact.spend(spec.saveCost(), now, spec);
        if (paid == null) return false;
        setPact(p, stack, paid);
        p.setHealth(Math.max(p.getHealth(), p.getMaxHealth() * 0.4f));
        p.clearFire();
        for (MobEffectInstance i : new ArrayList<>(p.getActiveEffects())) {
            if (i.getEffect().getCategory() == MobEffectCategory.HARMFUL) p.removeEffect(i.getEffect());
        }
        cue(p, genome, PowerCue.UNDYING_SAVE, spec);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.6f, 0.7f);
        tell(p, Component.translatable("message.relicforge.patron.saved", spec.fullName()), ChatFormatting.GOLD);
        return true;
    }

    /** Mythic: the patron itself steps onto the field for a moment, a great thrall in its own colour. */
    static void call(ServerPlayer p, RelicGenome genome, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        PatronSpec spec = PatronSpec.of(rite);
        if (stack.isEmpty() || !spec.callable() || !RelicContent.bodies().complete()) return;
        if (called(p, genome.seed())) {
            refuse(p, Component.translatable("message.relicforge.patron.already", spec.fullName()));
            return;
        }
        long now = p.level().getGameTime();
        Pact pact = settle(p, stack, genome, spec);
        if (pact.mood(now, spec) == Pact.Mood.WRATHFUL) {
            refuse(p, Component.translatable("message.relicforge.patron.wrathful", spec.fullName()));
            return;
        }
        Pact paid = pact.spend(spec.callCost(), now, spec);
        if (paid == null) {
            refuse(p, Component.translatable("message.relicforge.patron.unmoved", spec.fullName(),
                    (int) Math.ceil(spec.callCost() - pact.favourAt(now, spec))));
            return;
        }
        long seed = genome.seed() ^ 0x5A7C0DEL;
        BodyGenome b = BodyGenerator.generate(RelicContent.bodies(), seed);
        BodyGenome body = new BodyGenome(b.seed(), b.plan(), b.torso(), b.segments(), b.head(), b.armL(), b.armR(), b.legL(), b.legR(),
                b.growths(), b.skin(), b.gait(), b.quirks(), b.scale() * 1.6, spec.patron().tint(), b.fixtures());
        Remains self = new Remains("relicforge:patron", spec.fullName(), 220, 18, 1.4, 3.2, Remains.LAND, "", seed);
        Rite as = Rite.of(PatronRite.ID, Rite.CAST, "thralls", 1, "power", 0.85, "seconds", spec.callSeconds(), "perk", "kin", "perk_power", 1.0);
        Vec3 at = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(2.5));
        Facsimile f = ThrallService.raise(p, genome, as, self, body, p.serverLevel(), at);
        if (f == null) return;
        setPact(p, stack, paid);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/patron_mythic");
        CALLED.put(p.getUUID() + "|" + genome.seed(), now + spec.callSeconds() * 20L);
        f.setCustomName(Component.literal(spec.fullName()));
        Visuals.cue(p.serverLevel(), genome, PowerCue.SUMMON_BOUND, at, p.getBoundingBox().getCenter(), f.getBbHeight(), 0);
        RelicSounds.play(p.level(), at.x, at.y, at.z, SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 0.5f, 1.4f);
        tell(p, Component.translatable("message.relicforge.patron.called", spec.fullName()), ChatFormatting.GOLD);
    }

    /** Asks the patron for a deed, or takes on the one it's asking for, or says how the one taken on stands. */
    static void petition(ServerPlayer p, RelicGenome genome, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        PatronSpec spec = PatronSpec.of(rite);
        if (stack.isEmpty() || !spec.requests()) return;
        long now = p.level().getGameTime();
        Pact pact = settle(p, stack, genome, spec);
        PatronRequest r = pact.request();
        if (r == null) {
            report(p, stack, genome, spec, pact.petition(spec, genome.seed()));
            PatronRequest asked = pact(stack).request();
            if (asked != null) tell(p, Txt2.component(PatronPanel.ask(asked)), ChatFormatting.GOLD);
        } else if (!r.accepted()) {
            report(p, stack, genome, spec, pact.accept(now));
        } else {
            tell(p, Component.translatable("message.relicforge.patron.progress", Txt2.component(PatronPanel.ask(r)),
                    (int) Math.round(r.fraction(now) * 100)), ChatFormatting.GOLD);
        }
    }

    /** Hands over the carried offering: as many as fill its favour, or finish an offering deed for it. */
    static void offer(ServerPlayer p, ItemStack stack, RelicGenome genome, PatronSpec spec, PatronPanel.Carried c) {
        long now = p.level().getGameTime();
        Pact pact = settle(p, stack, genome, spec);
        double room = PatronSpec.MAX - pact.favourAt(now, spec);
        int take = (int) Math.ceil(room / Math.max(0.01, c.each() * spec.gain()));
        PatronRequest r = pact.request();
        boolean deed = r != null && r.accepted() && r.type().equals(PatronRequest.OFFER) && r.target().equals(c.item());
        if (deed) take = Math.max(take, r.needed() - r.progress());
        if (take <= 0) {
            refuse(p, Component.translatable("message.relicforge.patron.sated", spec.fullName()));
            return;
        }
        take = Math.max(1, Math.min(take, c.count()));
        int taken = remove(p, c.item(), take);
        if (taken <= 0) return;
        Pact fed = pact.gain(c.each() * taken, now, spec);
        Pact.Outcome o = fed.offered(c.item(), taken, now, spec);
        report(p, stack, genome, spec, new Pact.Outcome(o.pact(), o.event() == Pact.Event.ADVANCED ? Pact.Event.NONE : o.event()));
        cue(p, genome, PowerCue.RESOURCE_GAIN, spec);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 0.6f);
        tell(p, Component.translatable("message.relicforge.patron.offered", spec.fullName(), taken,
                Component.translatable(ForgeRegistries.ITEMS.getValue(new ResourceLocation(c.item())).getDescriptionId())), ChatFormatting.GOLD);
    }

    // --- the offering and invocation entries -------------------------------------------------------------

    /** Whether a death can feed a patron: not a player, nor anything conjured by a relic (thralls, summons, doubles). */
    static boolean offerable(LivingEntity e) {
        if (e instanceof Player || e instanceof com.jams.relicforge.entity.Doppelganger) return false;
        if (e instanceof Facsimile f && (f.isThrall() || f.isMinion())) return false;
        return com.jams.relicforge.effect.Summons.ownerOf(e) == null && !e.getPersistentData().contains(com.jams.relicforge.effect.Summons.TAG);
    }

    /** The offering payload: if {@code target} dies within {@code ticks}, its death is offered to {@code by}'s patrons. */
    public static void markOffering(LivingEntity target, LivingEntity by, RelicGenome relic, int ticks) {
        if (!(by instanceof Player) || !offerable(target) || target == by) return;
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Owner", by.getUUID());
        tag.putLong("Until", target.level().getGameTime() + ticks);
        target.getPersistentData().put(OFFERED, tag);
        if (target.level() instanceof ServerLevel sl) {
            Visuals.cue(sl, relic, PowerCue.AIM_MARK, target.getEyePosition(), target.getEyePosition(), target.getBbWidth(), 0);
        }
    }

    /** The invocation motif: the relic's patron, if it's content, strikes what the relic hit for a little favour. */
    public static void invoke(CastContext ctx, LivingEntity target, double share) {
        if (!(ctx.caster() instanceof ServerPlayer p) || target == null || target == p || !target.isAlive()) return;
        Rite rite = ctx.genome().signature().rite();
        if (!rite.kind().equals(PatronRite.ID)) return;
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        PatronSpec spec = PatronSpec.of(rite);
        long now = p.level().getGameTime();
        Pact pact = pact(stack);
        if (!pact.mood(now, spec).atLeast(Pact.Mood.CONTENT)) return;
        Pact paid = pact.spend(PatronSpec.SMITE_COST, now, spec);
        if (paid == null) return;
        setPact(p, stack, paid);
        Vec3 above = target.getBoundingBox().getCenter().add(0, target.getBbHeight() + 1.5, 0);
        Visuals.cue(ctx, PowerCue.PROC, above, target.getBoundingBox().getCenter(), target.getBbWidth(), 0);
        AfflictionService.damage(ctx, target, ctx.profile().damage() * share);
    }

    // --- events -----------------------------------------------------------------------------------------

    /** Kills feed the patrons of whoever made them (and of whoever offered the dead). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (event.isCanceled() || !(dead.level() instanceof ServerLevel level) || dead instanceof Player) return;
        if (!offerable(dead) || dead.getPersistentData().getBoolean(FED)) return;
        // One death feeds once, even if something later cancels it and the creature dies again.
        dead.getPersistentData().putBoolean(FED, true);
        UUID offeredBy = null;
        CompoundTag mark = dead.getPersistentData().getCompound(OFFERED);
        if (mark.hasUUID("Owner") && level.getGameTime() <= mark.getLong("Until")) offeredBy = mark.getUUID("Owner");
        dead.getPersistentData().remove(OFFERED);
        List<String> kinds = categories(dead);
        Map<UUID, ServerPlayer> feeds = new LinkedHashMap<>();
        if (event.getSource().getEntity() instanceof ServerPlayer killer) feeds.put(killer.getUUID(), killer);
        if (offeredBy != null && level.getPlayerByUUID(offeredBy) instanceof ServerPlayer o) feeds.put(o.getUUID(), o);
        for (ServerPlayer p : feeds.values()) fed(p, dead, kinds, p.getUUID().equals(offeredBy));
    }

    private static void fed(ServerPlayer p, LivingEntity dead, List<String> kinds, boolean offered) {
        long now = p.level().getGameTime();
        boolean boss = com.jams.relicforge.cast.EffectPrimitives.boss(dead);
        for (RelicGenome genome : SignatureService.equipped(p)) {
            Rite rite = genome.signature().rite();
            if (!rite.kind().equals(PatronRite.ID)) continue;
            ItemStack stack = ThrallService.relicStack(p, genome.seed());
            if (stack.isEmpty()) continue;
            PatronSpec spec = PatronSpec.of(rite);
            boolean liked = kinds.stream().anyMatch(spec.patron()::likes);
            double base = Math.max(KILL_MIN, Math.min(KILL_MAX, dead.getMaxHealth() / KILL_SCALE));
            double worth = (liked ? base * LIKED : 0) + (offered ? base * OFFERED_KILL : 0) + (boss && (liked || offered) ? BOSS : 0);
            Pact pact = settle(p, stack, genome, spec);
            if (worth > 0) pact = pact.gain(worth, now, spec);
            Pact.Outcome o = new Pact.Outcome(pact, Pact.Event.NONE);
            for (String k : kinds) {
                Pact.Outcome next = o.pact().killed(k, now, spec);
                if (next.event() != Pact.Event.NONE && next.event() != Pact.Event.ADVANCED) o = next;
                else o = new Pact.Outcome(next.pact(), o.event());
            }
            if (!o.pact().equals(pact(stack)) || o.event() != Pact.Event.NONE) report(p, stack, genome, spec, o);
            if (offered && worth > 0) cue(p, genome, PowerCue.RESOURCE_GAIN, spec);
        }
    }

    /** Once a second: places reached, rules kept or broken, deeds finished or run out; and gifts kept up. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        long now = p.level().getGameTime();
        boolean gifts = p.tickCount % GIFT_EVERY == 0;
        for (RelicGenome genome : SignatureService.equipped(p)) {
            Rite rite = genome.signature().rite();
            if (!rite.kind().equals(PatronRite.ID)) continue;
            ItemStack stack = ThrallService.relicStack(p, genome.seed());
            if (stack.isEmpty()) continue;
            PatronSpec spec = PatronSpec.of(rite);
            Pact pact = pact(stack);
            PatronRequest r = pact.request();
            if (r != null && r.accepted()) {
                Pact.Outcome o = new Pact.Outcome(pact, Pact.Event.NONE);
                if (r.type().equals(PatronRequest.VISIT) && at(p, r.target())) o = pact.visited(r.target(), now, spec);
                else if (r.type().equals(PatronRequest.KEEP) && r.target().equals(Rules.UNARMOURED) && armoured(p)) o = pact.broke(Rules.UNARMOURED, now);
                else if (r.type().equals(PatronRequest.KEEP)) o = pact.kept(r.target(), now, spec);
                Pact.Outcome checked = o.pact().check(now, spec);
                if (checked.event() != Pact.Event.NONE) o = checked;
                if (!o.pact().equals(pact) || o.event() != Pact.Event.NONE) report(p, stack, genome, spec, o);
                pact = o.pact();
            }
            if (gifts) {
                int active = pact.giftsActive(now, spec);
                for (int i = 0; i < active; i++) give(p, spec.patron().gifts().get(i), 0, GIFT_TICKS, true);
            }
        }
    }

    /** Being hurt breaks an unscathed vow. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0 || !(event.getEntity() instanceof ServerPlayer p)) return;
        broke(p, Rules.UNSCATHED);
    }

    /** Eating breaks a fast. */
    @SubscribeEvent
    public static void onEat(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getItem().isEdible()) broke(p, Rules.FASTING);
    }

    private static void broke(ServerPlayer p, String rule) {
        long now = p.level().getGameTime();
        for (RelicGenome g : SignatureService.equipped(p)) {
            if (!g.signature().rite().kind().equals(PatronRite.ID)) continue;
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            Pact pact = pact(stack);
            PatronRequest r = pact.request();
            if (r == null || !r.accepted() || !r.type().equals(PatronRequest.KEEP) || !r.target().equals(rule)) continue;
            setPact(p, stack, pact.broke(rule, now).pact());
            tell(p, Component.translatable("message.relicforge.patron.broke", PatronSpec.of(g.signature().rite()).fullName()), ChatFormatting.RED);
        }
    }

    // --- what things are ----------------------------------------------------------------------------------

    /** The kinds a creature counts as, for likes and slay deeds. */
    static List<String> categories(LivingEntity e) {
        List<String> out = new ArrayList<>();
        MobType type = e.getMobType();
        if (type == MobType.UNDEAD) out.add(Categories.UNDEAD);
        if (type == MobType.ARTHROPOD) out.add(Categories.ARTHROPOD);
        if (type == MobType.ILLAGER) out.add(Categories.ILLAGER);
        if (type == MobType.WATER || e instanceof WaterAnimal) out.add(Categories.WATER);
        if (e.level().dimension() == Level.NETHER) out.add(Categories.NETHER);
        if (e instanceof EnderMan || e instanceof Endermite || e instanceof Shulker || e.level().dimension() == Level.END) {
            out.add(Categories.ENDER);
        }
        if (e instanceof Enemy) out.add(Categories.MONSTER);
        if (e instanceof Animal) out.add(Categories.BEAST);
        return out;
    }

    static boolean at(ServerPlayer p, String place) {
        Level level = p.level();
        boolean overworld = level.dimension() == Level.OVERWORLD;
        return switch (place) {
            case Places.NETHER -> level.dimension() == Level.NETHER;
            case Places.END -> level.dimension() == Level.END;
            case Places.BACKROOMS -> Backrooms.inside(level);
            case Places.DEEP -> overworld && p.getY() < 0;
            case Places.HEIGHTS -> overworld && p.getY() > 150;
            case Places.OCEAN -> overworld && (p.isInWater() || p.isPassenger()) && level.getBiome(p.blockPosition()).is(BiomeTags.IS_OCEAN);
            default -> false;
        };
    }

    static boolean armoured(ServerPlayer p) {
        for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            if (!p.getItemBySlot(s).isEmpty()) return true;
        }
        return false;
    }

    /** Owner|relic to the game time its called patron leaves (in whatever dimension it stands). */
    private static final Map<String, Long> CALLED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Whether this relic's patron is out on the field. */
    static boolean called(ServerPlayer p, long seed) {
        Long until = CALLED.get(p.getUUID() + "|" + seed);
        if (until != null && p.level().getGameTime() < until) return true;
        for (Facsimile f : ThrallService.thralls(p)) if (f.thrallRelic() == seed) return true;
        return false;
    }

    /** What the bearer carries that the patron likes, best first. */
    static List<PatronPanel.Carried> carried(ServerPlayer p, PatronKind k) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ItemStack s : p.getInventory().items) count(counts, s, k);
        for (ItemStack s : p.getInventory().offhand) count(counts, s, k);
        List<PatronPanel.Carried> out = new ArrayList<>();
        counts.forEach((id, n) -> out.add(new PatronPanel.Carried(id, n, k.offerings().get(id))));
        return PatronPanel.sorted(out);
    }

    private static void count(Map<String, Integer> counts, ItemStack s, PatronKind k) {
        if (s.isEmpty() || s.hasTag()) return;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
        if (id != null && k.offerings().containsKey(id.toString())) counts.merge(id.toString(), s.getCount(), Integer::sum);
    }

    /** Takes up to {@code n} of {@code item} from the inventory; how many it took. */
    private static int remove(ServerPlayer p, String item, int n) {
        int left = n;
        List<ItemStack> all = new ArrayList<>(p.getInventory().items);
        all.addAll(p.getInventory().offhand);
        for (ItemStack s : all) {
            if (left <= 0) break;
            if (s.isEmpty()) continue;
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
            // Never a named, enchanted or written copy: only plain ones go.
            if (id == null || !id.toString().equals(item) || s.hasTag()) continue;
            int take = Math.min(left, s.getCount());
            s.shrink(take);
            left -= take;
        }
        if (left < n) p.getInventory().setChanged();
        return n - left;
    }

    private static void give(ServerPlayer p, PatronKind.Effect e, int boost, int ticks, boolean ambient) {
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(e.id()));
        if (effect == null) return;
        // A gift is topped up only when it's missing or running low: re-adding resets an effect (and its modifiers).
        MobEffectInstance has = p.getEffect(effect);
        if (ambient && has != null && has.getAmplifier() >= e.amplifier() + boost && (has.isInfiniteDuration() || has.getDuration() > GIFT_LOW)) return;
        p.addEffect(new MobEffectInstance(effect, effect.isInstantenous() ? 1 : ticks, e.amplifier() + boost, ambient, !ambient, true));
    }

    private static void cue(ServerPlayer p, RelicGenome genome, PowerCue cue, PatronSpec spec) {
        Vec3 c = p.getBoundingBox().getCenter();
        Visuals.cue(p.serverLevel(), genome, cue, c, c, p.getBbHeight(), 0);
    }

    private static void tell(ServerPlayer p, Component text, ChatFormatting colour) {
        p.displayClientMessage(text.copy().withStyle(colour), true);
    }

    private static void refuse(ServerPlayer p, Component text) {
        com.jams.relicforge.juice.Juice.refused(p, text.copy().withStyle(ChatFormatting.GRAY));
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    /** Turns a panel text (core.ui.panel.Txt) into a chat component. */
    static final class Txt2 {
        private Txt2() {}

        @SuppressWarnings("unchecked")
        static Component component(Map<String, Object> txt) {
            if (txt.get("s") instanceof String s) return Component.literal(s);
            List<Object> args = new ArrayList<>();
            if (txt.get("a") instanceof List<?> l) {
                for (Object a : l) {
                    if (a instanceof Map<?, ?> m) args.add(component((Map<String, Object>) m));
                    else if (a instanceof Number n) args.add(com.jams.relicforge.core.ui.panel.Txt.number(n.doubleValue()));
                    else args.add(a);
                }
            }
            return Component.translatable(String.valueOf(txt.get("k")), args.toArray());
        }
    }
}
