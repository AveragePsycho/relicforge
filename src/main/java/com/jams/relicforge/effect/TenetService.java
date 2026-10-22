package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.Tenet;
import com.jams.relicforge.core.signature.TenetBook;
import com.jams.relicforge.core.signature.Tenets;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Signatures that build no stacks, in play (rf119, core {@link Tenet}): brands laid on what a relic
 * hits, vows the bearer keeps, bonds with the rest of the loadout and legacies that grow with what the
 * relic has seen. Imprints are in {@link ImprintService}, auras in {@link AuraService}. Server side. The damage and healing hooks are in {@link SignatureEvents}; numbers and
 * rules in {@link Tenets} and {@link TenetBook}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TenetService {
    private TenetService() {}

    private static final UUID FRAIL_ID = UUID.fromString("5b1c6f0e-49a1-4b7e-9d0c-2f6e1a7c4d11");
    private static final UUID VIGOUR_ID = UUID.fromString("5b1c6f0e-49a1-4b7e-9d0c-2f6e1a7c4d12");
    /** Where a legacy keeps its tally on the relic's item. */
    public static final String TALLY = "LegacyTally";
    /** Stand-in timer for a held vow's cell, counting down with the game clock so the display never shades it. */
    private static final int VOW_TIMER = 1_000_000;
    /** A legacy counts strikes no closer together than this (a beam's pulses count once). */
    private static final int STRIKE_GAP = 8;

    // --- brands -----------------------------------------------------------------------------------

    /** A relic hit landed (from SignatureService.onRelicHit): a brand that relic hits lay, and strikes a legacy counts. */
    static void onRelicHit(CastContext ctx, LivingEntity target) {
        if (ctx.depth() > 0 || !target.isAlive()) return;
        Signature sig = SignatureService.live(ctx.genome());
        if (sig.is(Tenet.BRAND) && sig.tenet().str("lay").equals("hit")) brand(ctx, sig, target, true, true);
        if (sig.is(Tenet.IMPRINT) && sig.tenet().str("source").equals("impact") && ready(ctx.caster(), ctx.genome(), "impact")) {
            ImprintService.place(ctx.caster(), ctx.genome(), target.position()); // rf120: where the hit landed
        }
        struck(ctx.caster());
    }

    /** A melee blow landed: brands laid by blows, and strikes a legacy counts. */
    static void onBlow(LivingEntity attacker, LivingEntity victim) {
        for (RelicGenome g : SignatureService.equipped(attacker)) {
            Signature sig = SignatureService.live(g);
            if (sig.is(Tenet.BRAND) && sig.tenet().str("lay").equals("blow")) brand(CastContext.of(attacker, g, 1.0), sig, victim, false, true);
        }
        struck(attacker);
    }

    private static void brand(CastContext ctx, Signature sig, LivingEntity target, boolean relicHit, boolean mayCatch) {
        Tenet t = sig.tenet();
        Afflictions.get(target).ifPresent(a -> {
            long key = ctx.genome().seed();
            Afflictions.Brand b = a.brands.get(key);
            Vec3 at = target.getBoundingBox().getCenter();
            // Reckoning: a hit on a creature that has worn the brand long enough sets it off and ends it.
            if (b != null && relicHit && t.str("payoff").equals("reckoning") && b.age >= Tenets.RECKON_SECONDS * 20) {
                a.brands.remove(key);
                AfflictionService.damage(ctx, target, t.num("power") * b.refDamage);
                Visuals.rupture(ctx, at, 1.4);
                sound(target, SoundEvents.TRIDENT_THUNDER, 1.6f);
                tell(ctx.caster(), "reckoning", sig);
                SignatureService.updateAttributes(target, a);
                return;
            }
            boolean fresh = b == null;
            if (fresh) {
                b = new Afflictions.Brand();
                a.brands.put(key, b);
            }
            b.sig = sig;
            b.genome = ctx.genome();
            b.owner = ctx.caster().getUUID();
            b.refDamage = ctx.profile().damage();
            b.style = ctx.primary();
            b.ticksLeft = (int) Math.round(t.num("seconds") * 20);
            if (!fresh) return;
            Visuals.send(ctx.level(), VfxPacket.Kind.BURST, ctx.genome(), at, at, target.getBbWidth() * 0.5f, 10);
            sound(target, SoundEvents.FIRECHARGE_USE, 1.5f);
            SignatureService.updateAttributes(target, a);
            // Wildfire (Mythic): a new brand catches the nearest other creature too, once.
            if (mayCatch && t.twist().equals(Tenets.WILDFIRE)) {
                LivingEntity next = nearestUnbranded(ctx, target, key);
                if (next != null) {
                    brand(ctx, sig, next, false, false);
                    Visuals.send(ctx.level(), VfxPacket.Kind.TETHER, ctx.genome(), at, next.getBoundingBox().getCenter(), 0.2f, 1);
                }
            }
        });
    }

    /** From AfflictionService.tick: brands age and end. */
    static void tick(LivingEntity entity, Afflictions a) {
        if (a.brands.isEmpty()) return;
        boolean ended = false;
        Iterator<Map.Entry<Long, Afflictions.Brand>> it = a.brands.entrySet().iterator();
        while (it.hasNext()) {
            Afflictions.Brand b = it.next().getValue();
            b.age++;
            if (--b.ticksLeft <= 0 || b.sig == null) {
                it.remove();
                ended = true;
                continue;
            }
            if (entity.tickCount % 20 == 7 && entity.level() instanceof ServerLevel level) Visuals.marks(level, b.genome, entity, 1);
        }
        if (ended) SignatureService.updateAttributes(entity, a);
    }

    /** Sum of one brand effect's values on a creature. */
    public static double brandTotal(Afflictions a, String effect) {
        double t = 0;
        for (Afflictions.Brand b : a.brands.values()) t += value(b.sig, effect);
        return t;
    }

    /** Exposed: what the brands {@code attacker} laid on it add to the damage it takes from them. */
    static double exposedTo(Afflictions victim, @Nullable LivingEntity attacker) {
        if (attacker == null || victim.brands.isEmpty()) return 0;
        double t = 0;
        for (Afflictions.Brand b : victim.brands.values()) if (attacker.getUUID().equals(b.owner)) t += value(b.sig, "exposed");
        return t;
    }

    private static double value(@Nullable Signature sig, String effect) {
        if (sig == null) return 0;
        Tenet t = sig.tenet();
        double v = 0;
        if (t.str("effect").equals(effect)) v += t.num("value");
        if (t.str("effect2").equals(effect)) v += t.num("value2");
        return v;
    }

    /** A creature died: what its brands pay. */
    static void onDeath(LivingEntity dead, Afflictions a) {
        if (a.brands.isEmpty() || !(dead.level() instanceof ServerLevel level)) return;
        for (Afflictions.Brand b : List.copyOf(a.brands.values())) {
            LivingEntity owner = SignatureService.entity(level, b.owner);
            if (owner == null || b.sig == null) continue;
            Tenet t = b.sig.tenet();
            CastContext ctx = CastContext.of(owner, b.genome, 1.0);
            Vec3 at = dead.getBoundingBox().getCenter();
            switch (t.str("payoff")) {
                case "pyre" -> {
                    Visuals.rupture(ctx, at, Tenets.PYRE_RADIUS);
                    sound(dead, SoundEvents.GENERIC_EXPLODE, 1.4f);
                    AfflictionService.burst(ctx, at, Tenets.PYRE_RADIUS, t.num("power") * b.refDamage, dead);
                }
                case "passing" -> {
                    int n = 0;
                    List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(Tenets.PASS_RADIUS),
                            e -> e != dead && SignatureService.enemy(ctx, e));
                    near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(dead)));
                    for (LivingEntity e : near) {
                        if (n++ >= (int) t.num("power")) break;
                        brand(ctx, b.sig, e, false, false);
                        Visuals.send(level, VfxPacket.Kind.TETHER, b.genome, at, e.getBoundingBox().getCenter(), 0.25f, 1);
                    }
                    if (n == 0) continue;
                }
                case "harvest" -> {
                    if (!owner.isAlive()) continue;
                    VariantHealth.heal(owner, t.num("power") * VariantHealth.max(owner) * com.jams.relicforge.stats.StatEffects.healing(owner));
                    Visuals.send(level, VfxPacket.Kind.TETHER, b.genome, at, owner.getBoundingBox().getCenter(), 0.3f, 1);
                    Visuals.heal(ctx, owner);
                }
                default -> {
                    continue;
                }
            }
            tell(owner, t.str("payoff"), b.sig);
        }
    }

    @Nullable
    private static LivingEntity nearestUnbranded(CastContext ctx, LivingEntity from, long key) {
        return ctx.level().getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(Tenets.PASS_RADIUS),
                        e -> e != from && SignatureService.enemy(ctx, e)
                                && Afflictions.get(e).map(a -> !a.brands.containsKey(key)).orElse(false))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(from))).orElse(null);
    }

    // --- casting (bonds' echoes, a caster's legacy) -----------------------------------------------

    /** A player cast the relic in {@code slot} (from CastingService). */
    public static void onCast(Player player, SpatialCore core, int slot) {
        RelicGenome cast = core.genome(slot);
        if (cast == null) return;
        Tenet own = TenetBook.awake(cast);
        if (own.is(Tenet.LEGACY) && own.str("deed").equals("caster")) tally(player, core, slot, 1);
        List<RelicGenome> equipped = SignatureService.equipped(player);
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = core.genome(i);
            if (g == null || i == slot || core.isMuted(i)) continue;
            Tenet t = TenetBook.awake(g);
            // Relay: casting another relic takes time off this one's cooldown.
            if (t.is(Tenet.BOND) && t.str("echo").equals("relay")) shave(core, i, t.num("echoValue"));
            // Chorus: casting the bond's own relic takes time off what it counts.
            if (own.is(Tenet.BOND) && own.str("echo").equals("chorus") && counts(own, cast, g, equipped)) shave(core, i, own.num("echoValue"));
        }
    }

    /** Whether a bond on {@code self} counts {@code other} (solitude counts nothing, so its chorus reaches every relic). */
    private static boolean counts(Tenet t, RelicGenome self, RelicGenome other, List<RelicGenome> equipped) {
        return switch (t.str("count")) {
            case "kindred" -> other.elements().stream().anyMatch(self.elements()::contains);
            case "contrast" -> other.elements().stream().anyMatch(e -> !self.elements().contains(e));
            default -> true;
        };
    }

    private static void shave(SpatialCore core, int slot, double seconds) {
        if (core.cooldown(slot) <= 0) return;
        core.setCooldown(slot, core.cooldown(slot) - (int) Math.round(seconds * 20));
        core.markStateDirty();
    }

    // --- legacy tallies ---------------------------------------------------------------------------

    /** A legacy's tally on a relic item. */
    public static double tally(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getDouble(TALLY);
    }

    /** Adds deeds to the legacy of the relic in a player's core seat, and says when it grows a step. */
    private static void tally(Player player, SpatialCore core, int slot, double amount) {
        ItemStack stack = core.seatStack(slot);
        RelicGenome g = core.genome(slot);
        // Emblems: a bound relic is time-locked, so its legacy stops counting.
        if (stack.isEmpty() || g == null || amount <= 0 || core.timeLocked(slot)) return;
        Tenet t = TenetBook.awake(g);
        double before = tally(stack), after = before + amount;
        stack.getOrCreateTag().putDouble(TALLY, after);
        int was = Tenets.steps(t, before, ""), now = Tenets.steps(t, after, "");
        if (now > was && player instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.relicforge.signature.legacy_grows", g.signature().name(), now,
                    Tenets.maxSteps(t, "")).withStyle(ChatFormatting.GOLD), true);
            RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5f, 1.6f);
        }
    }

    /** Deeds of one kind, for every equipped legacy that tallies them. */
    private static void tallyAll(Player player, String deed, double amount) {
        SpatialCore.get(player).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome g = core.genome(i);
                if (g == null || core.isMuted(i)) continue;
                Tenet t = TenetBook.awake(g);
                if (t.is(Tenet.LEGACY) && t.str("deed").equals(deed)) tally(player, core, i, amount);
            }
        });
    }

    /** A blow or relic hit landed: strikers count it (beam pulses closer than {@link #STRIKE_GAP} count once). */
    private static void struck(LivingEntity attacker) {
        if (!(attacker instanceof Player p)) return;
        Afflictions.get(p).ifPresent(a -> {
            long now = p.level().getGameTime();
            if (now - a.lastStrikeTally < STRIKE_GAP) return;
            a.lastStrikeTally = now;
            tallyAll(p, "striker", 1);
        });
    }

    /** From the death event: a slayer's legacy counts the kill; a kill imprint is left where it fell. */
    static void onKill(LivingEntity killer, LivingEntity dead) {
        if (killer instanceof Player p) tallyAll(p, "slayer", 1);
        for (RelicGenome g : ImprintService.sourced(killer, "kill")) ImprintService.place(killer, g, dead.position());
        AuraService.onKill(killer); // rf121: an outpouring aura reaches further
    }

    /**
     * Whether {@code g}'s imprint may be left now from {@code source} (its gap since the last one has
     * passed), noting it if so.
     */
    private static boolean ready(LivingEntity e, RelicGenome g, String source) {
        Afflictions a = Afflictions.get(e).orElse(null);
        if (a == null) return false;
        long now = e.level().getGameTime();
        Long last = a.lastImprint.get(g.seed());
        if (last != null && now - last < Tenets.SOURCE_GAP.getOrDefault(source, 0)) return false;
        a.lastImprint.put(g.seed(), now);
        return true;
    }

    /** From the hurt event, after the hit is settled: an endurer counts what was taken; vows note the hit. */
    static void onHurt(LivingEntity victim, @Nullable LivingEntity attacker, float amount) {
        long now = victim.level().getGameTime();
        Afflictions.get(victim).ifPresent(a -> a.lastHurt = now);
        if (attacker != null) Afflictions.get(attacker).ifPresent(a -> a.lastBlow = now);
        if (victim instanceof Player p && amount > 0) tallyAll(p, "endurer", amount);
        if (attacker != null) {
            for (RelicGenome g : ImprintService.sourced(victim, "struck")) {
                if (ready(victim, g, "struck")) ImprintService.place(victim, g, victim.position()); // rf120: at your feet
            }
        }
    }

    @SubscribeEvent
    public static void ate(LivingEntityUseItemEvent.Finish event) {
        LivingEntity e = event.getEntity();
        if (!e.level().isClientSide() && event.getItem().isEdible()) Afflictions.get(e).ifPresent(a -> a.lastAte = e.level().getGameTime());
    }

    // --- each second: vows, bearer shares, wanderers, the profile book -----------------------------

    @SubscribeEvent
    public static void living(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || e.tickCount % 20 != 3 || !e.isAlive()) return;
        Afflictions a = Afflictions.get(e).orElse(null);
        if (a == null) return;
        List<RelicGenome> equipped = SignatureService.equipped(e);
        // Auras a Reliquary Choir lends (rf413): fields round the listener, never added to vows, bonds or legacies.
        List<RelicGenome> lent = com.jams.relicforge.rune.Choirs.auras(e, equipped);
        if (equipped.isEmpty() && lent.isEmpty() && a.vows.isEmpty() && a.tenetWard == 0 && a.tenetMight == 0 && a.tenetSwift == 0 && a.tenetLeaden == 0
                && a.tenetBrittle == 0 && a.tenetScarred == 0) {
            if (e instanceof Player p) SpatialCore.get(p).ifPresent(core -> core.setTenetBook(com.jams.relicforge.core.compose.RuleBook.EMPTY));
            return;
        }
        long now = e.level().getGameTime();
        if (a.lastAte == 0) a.lastAte = now; // fasting counts from when it was first seen
        updateVows(e, a, equipped, now);
        if (lent.isEmpty()) AuraService.refresh(e, equipped, now); // rf121
        else {
            List<RelicGenome> all = new java.util.ArrayList<>(equipped);
            all.addAll(lent);
            AuraService.refresh(e, all, now);
        }

        // Shares the hurt, heal and attribute hooks read.
        double might = 0, ward = 0, brittle = 0, scarred = 0, swift = 0, leaden = 0, frail = 0, vigourHeal = 0, grownHealth = 0;
        double ravenous = 0;
        Map<Long, Double> tallies = tallies(e);
        for (RelicGenome g : equipped) {
            Tenet t = TenetBook.awake(g);
            switch (t.kind()) {
                case Tenet.VOW -> {
                    switch (t.str("toll")) {
                        case "scarred" -> scarred += t.num("tollValue");
                        case "frail" -> frail += t.num("tollValue");
                        case "brittle" -> brittle += t.num("tollValue");
                        case "leaden" -> leaden += t.num("tollValue");
                        case "ravenous" -> ravenous += t.num("tollValue");
                        default -> {}
                    }
                    Afflictions.Vow v = a.vows.get(g.seed());
                    if (v == null || !v.held) break;
                    double boost = t.twist().equals(Tenets.ARDENT) && now - v.heldSince >= Tenets.ARDENT_SECONDS * 20L ? 1 + Tenets.ARDENT_BONUS : 1;
                    for (String sfx : List.of("", "2")) {
                        double val = t.num("value" + sfx) * boost;
                        switch (t.str("reward" + sfx)) {
                            case "might" -> might += val;
                            case "aegis" -> ward += val;
                            case "swiftness" -> swift += val;
                            case "vigour" -> vigourHeal += val;
                            default -> {}
                        }
                    }
                }
                case Tenet.BOND -> {
                    if (t.str("echo").equals("shelter") && TenetBook.count(t, g, equipped, slots(e), crewNear(e)) >= (int) t.num("most")) ward += t.num("echoValue");
                }
                case Tenet.LEGACY -> {
                    double tally = tallies.getOrDefault(g.seed(), 0.0);
                    for (String sfx : List.of("", "2")) {
                        switch (t.str("growth" + sfx)) {
                            case "hide" -> ward += Tenets.grown(t, tally, sfx);
                            case "vigour" -> grownHealth += Tenets.grown(t, tally, sfx);
                            default -> {}
                        }
                    }
                }
                default -> {}
            }
        }
        // rf120: standing in your own sanctum wards you; by a resonant imprint you hit harder.
        ward += ImprintService.sanctum(e);
        might += ImprintService.resonance(e);
        trail(e, a);
        a.tenetMight = might;
        a.tenetWard = ward;
        a.tenetBrittle = brittle;
        a.tenetScarred = Math.min(0.9, scarred);
        a.tenetSwift = swift;
        a.tenetLeaden = leaden;
        modifier(e, FRAIL_ID, "relicforge vow frail", -Math.min(0.6, frail));
        modifier(e, VIGOUR_ID, "relicforge legacy vigour", grownHealth);
        if (vigourHeal > 0 && e.getHealth() < e.getMaxHealth()) e.heal((float) (vigourHeal * e.getMaxHealth()));
        if (ravenous > 0 && e instanceof Player p) p.causeFoodExhaustion((float) (0.05 * ravenous));
        SignatureService.updateAttributes(e, a);

        if (e instanceof Player p) {
            wander(p, a);
            SpatialCore.get(p).ifPresent(core -> core.setTenetBook(book(core, a, now, crewNear(p))));
        }
    }

    private static void updateVows(LivingEntity e, Afflictions a, List<RelicGenome> equipped, long now) {
        Set<Long> keep = new HashSet<>();
        for (RelicGenome g : equipped) {
            Tenet t = TenetBook.awake(g);
            if (!t.is(Tenet.VOW)) continue;
            keep.add(g.seed());
            Afflictions.Vow v = a.vows.computeIfAbsent(g.seed(), k -> new Afflictions.Vow());
            v.sig = g.signature();
            v.genome = g;
            v.keptTicks = kept(e, a, t, now) ? v.keptTicks + 20 : 0;
            boolean held = v.keptTicks >= Tenets.SETTLE_SECONDS * 20;
            if (held && !v.held) {
                v.heldSince = now;
                sound(e, SoundEvents.BEACON_POWER_SELECT, 1.7f);
                say(e, "vow_kept", v.sig);
            } else if (!held && v.held) {
                sound(e, SoundEvents.BEACON_DEACTIVATE, 1.4f);
                say(e, "vow_broken", v.sig);
            }
            v.held = held;
        }
        a.vows.keySet().removeIf(k -> !keep.contains(k));
    }

    /** Whether the bearer keeps the vow's oath right now. */
    private static boolean kept(LivingEntity e, Afflictions a, Tenet t, long now) {
        String oath = t.str("oath");
        boolean player = e instanceof Player;
        if (!player && Tenets.PLAYER_ONLY_OATHS.contains(oath)) return false;
        long window = (long) (t.num("window") * 20);
        return switch (oath) {
            case "unscathed" -> a.lastHurt == 0 || now - a.lastHurt >= window;
            case "fasting" -> now - a.lastAte >= window;
            case "relentless" -> a.lastBlow != 0 && now - a.lastBlow <= window;
            case "solitary" -> e.level().getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(Tenets.SOLITARY_RADIUS),
                    o -> o != e && o.isAlive() && ((o instanceof Player && e.isAlliedTo(o)) || (o instanceof TamableAnimal ta && ta.isOwnedBy(e)))).isEmpty();
            case "unarmoured" -> {
                for (EquipmentSlot s : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
                    if (!e.getItemBySlot(s).isEmpty()) yield false;
                }
                yield true;
            }
            case "nocturnal" -> e.level().getMaxLocalRawBrightness(e.blockPosition()) <= Tenets.NOCTURNAL_LIGHT;
            case "sunlit" -> e.level().isDay() && e.level().canSeeSky(e.blockPosition());
            case "empty_handed" -> e.getMainHandItem().isEmpty();
            default -> false;
        };
    }

    /** The profile changes the player's tenets make now. */
    private static com.jams.relicforge.core.compose.RuleBook book(SpatialCore core, Afflictions a, long now, int crew) {
        List<TenetBook.Held> held = new ArrayList<>();
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = core.genome(i);
            if (g == null || core.isMuted(i)) continue;
            Afflictions.Vow v = a.vows.get(g.seed());
            boolean vowHeld = v != null && v.held;
            boolean ardent = vowHeld && now - v.heldSince >= Tenets.ARDENT_SECONDS * 20L;
            held.add(new TenetBook.Held(g, tally(core.seatStack(i)), vowHeld, ardent));
        }
        // Solitude counts the ten slots less every other relic held, emblem members each (Emblems): binding can't dodge it.
        return TenetBook.of(held, SpatialCore.SLOTS, crew);
    }

    /** A trail imprint (rf120): left behind every few blocks the bearer moves, players while sprinting. */
    private static void trail(LivingEntity e, Afflictions a) {
        List<RelicGenome> trails = ImprintService.sourced(e, "trail");
        if (trails.isEmpty()) return;
        Vec3 pos = e.position();
        if (a.trailPos == null || (e instanceof Player p && !p.isSprinting())) {
            a.trailPos = pos;
            return;
        }
        if (pos.distanceTo(a.trailPos) < Tenets.TRAIL_SPACING || !e.onGround()) return;
        a.trailPos = pos;
        for (RelicGenome g : trails) if (ready(e, g, "trail")) ImprintService.place(e, g, pos);
    }

    /** A wanderer's legacy counts the ground covered in the last second. */
    private static void wander(Player p, Afflictions a) {
        Vec3 pos = p.position();
        Vec3 last = a.tenetPos;
        a.tenetPos = pos;
        if (last == null || p.isPassenger() || p.getAbilities().flying) return;
        double d = Math.hypot(pos.x - last.x, pos.z - last.z);
        if (d > 0.5 && d < 30) tallyAll(p, "wanderer", d);
    }

    /** Every equipped relic's legacy tally (players' core relics; creatures keep none). */
    private static Map<Long, Double> tallies(LivingEntity e) {
        Map<Long, Double> out = new java.util.HashMap<>();
        if (e instanceof Player p) {
            SpatialCore.get(p).ifPresent(core -> {
                for (int i = 0; i < SpatialCore.SEATS; i++) {
                    RelicGenome g = core.genome(i);
                    if (g != null) out.put(g.seed(), tally(core.seatStack(i)));
                }
            });
        }
        return out;
    }

    /** Crew-mates near a player (what a bond counting crew counts); none for anything else. */
    private static int crewNear(LivingEntity e) {
        if (!(e instanceof ServerPlayer p)) return 0;
        return Math.max(0, com.jams.relicforge.party.Crews.near(p, p.position(), com.jams.relicforge.core.party.CrewRules.BOND_RANGE).size() - 1);
    }

    private static int slots(LivingEntity e) {
        return e instanceof Player ? SpatialCore.SLOTS : SignatureService.equipped(e).size();
    }

    // --- the stack display --------------------------------------------------------------------------

    /** Brand and held-vow rows for StackSync. */
    static void entries(LivingEntity entity, Afflictions a, List<com.jams.relicforge.core.ui.StackEntry> out) {
        for (Map.Entry<Long, Afflictions.Brand> e : a.brands.entrySet()) {
            Afflictions.Brand b = e.getValue();
            if (b.sig == null) continue;
            out.add(new com.jams.relicforge.core.ui.StackEntry(com.jams.relicforge.core.ui.StackEntry.Kind.BRAND, e.getKey(),
                    b.sig.tenet().str("effect"), b.sig.name(), colour(b.genome, b.style), 0, 0, 0, b.ticksLeft, false));
        }
        long now = entity.level().getGameTime();
        for (Map.Entry<Long, Afflictions.Vow> e : a.vows.entrySet()) {
            Afflictions.Vow v = e.getValue();
            if (!v.held || v.sig == null) continue;
            int left = (int) Math.max(1, VOW_TIMER - (now - v.heldSince));
            out.add(new com.jams.relicforge.core.ui.StackEntry(com.jams.relicforge.core.ui.StackEntry.Kind.VOW, e.getKey(),
                    v.sig.tenet().str("reward"), v.sig.name(), colour(v.genome, null), 0, 0, 0, left, false));
        }
    }

    private static int colour(@Nullable RelicGenome genome, @Nullable ElementStyle style) {
        if (genome != null && !genome.elements().isEmpty()) return ElementStyle.of(genome.elements().get(0)).color();
        return style != null ? style.color() : 0xFFFFFF;
    }

    // --- helpers ------------------------------------------------------------------------------------

    private static void modifier(LivingEntity e, UUID id, String name, double amount) {
        AttributeInstance inst = e.getAttribute(Attributes.MAX_HEALTH);
        if (inst == null) return;
        AttributeModifier current = inst.getModifier(id);
        if (current != null && Math.abs(current.getAmount() - amount) < 1e-4) return;
        if (current != null) inst.removeModifier(id);
        if (Math.abs(amount) > 1e-4) inst.addTransientModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
        if (e.getHealth() > e.getMaxHealth()) e.setHealth(e.getMaxHealth());
    }

    private static void sound(LivingEntity at, SoundEvent sound, float pitch) {
        RelicSounds.play(at.level(), at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, 0.8f, pitch);
    }

    private static void tell(LivingEntity who, String what, Signature sig) {
        if (who instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.relicforge.signature." + what, sig.name())
                    .withStyle(ChatFormatting.AQUA), true);
        }
    }

    private static void say(LivingEntity who, String what, Signature sig) {
        if (who instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.relicforge.signature." + what, sig.name())
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
    }
}
