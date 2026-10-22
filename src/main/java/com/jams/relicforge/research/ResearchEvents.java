package com.jams.relicforge.research;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.bearer.MobLevels;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.annex.Breaches;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.blight.ledger.Modifier;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Dossier;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Verb;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.loot.ChunkRelicBudget;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumSet;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Research (rf398): turns what happens in the world into deeds. Each fight against a creature is logged (who hit it, how
 * hard, and how they were kitted for every hit), so a kill can say whether it was done unarmoured, bare-handed, with an
 * odd tool or without relics the whole way through, and whether the player really did the work. At the kill (or a huge hit
 * survived, a long fall, a first step into a new place) the player's circumstances are read off ({@link #snapshot}).
 * Staged deeds don't count: low health needs a hostile hit in the last ten seconds, spawner mobs and kills mostly done by
 * others score nothing, and a drained chunk (rf374) pays its share.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ResearchEvents {
    private ResearchEvents() {}

    /** Ticks a hostile hit counts as "recent" for the health qualifiers. */
    static final int RECENT = 200;
    /** Kills in a row without taking a hit that are deeds of their own. */
    static final int[] STREAKS = {25, 50, 100};
    /** Blocks from the world's spawn that are a deed the first time they're reached (the overworld). */
    static final int[] WANDERS = {3000, 6000, 12000};

    /** One creature's fight: who hurt it and how, while it lives. */
    static final class Fight {
        final Map<UUID, Double> byPlayer = new HashMap<>();
        double total;
        long last;
        final Set<UUID> armoured = new HashSet<>(), handed = new HashSet<>(), relicked = new HashSet<>(), melee = new HashSet<>();
        final Map<UUID, Long> lastHit = new HashMap<>();
        final Map<UUID, Integer> hits = new HashMap<>();
    }

    private static final Map<UUID, Fight> FIGHTS = new HashMap<>();
    private static final Map<UUID, Long> HOSTILE_HIT = new HashMap<>();
    private static final Map<UUID, Integer> STREAK = new HashMap<>();
    private static final Map<UUID, Float> FALLING = new HashMap<>();

    static void forget(UUID player) {
        HOSTILE_HIT.remove(player);
        STREAK.remove(player);
        FALLING.remove(player);
    }

    // --- logging the fight -------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide || event.getAmount() <= 0) return;
        long now = target.level().getGameTime();
        if (target instanceof ServerPlayer p) {
            Entity by = event.getSource().getEntity();
            if (by instanceof LivingEntity && !(by instanceof Player)) HOSTILE_HIT.put(p.getUUID(), now);
            STREAK.remove(p.getUUID());
            return;
        }
        Fight f = FIGHTS.computeIfAbsent(target.getUUID(), k -> new Fight());
        f.total += event.getAmount();
        f.last = now;
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        UUID id = p.getUUID();
        f.byPlayer.merge(id, (double) event.getAmount(), Double::sum);
        f.lastHit.put(id, now);
        f.hits.merge(id, 1, Integer::sum);
        if (armourPieces(p) > 0) f.armoured.add(id);
        if (relicsSlotted(p) > 0) f.relicked.add(id);
        if (event.getSource().getDirectEntity() == p) {
            f.melee.add(id);
            if (!p.getMainHandItem().isEmpty()) f.handed.add(id);
        }
        if (FIGHTS.size() > 2048) FIGHTS.entrySet().removeIf(e -> now - e.getValue().last > 20 * 60);
    }

    // --- the kill ------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide || target instanceof Player) return; // a player killed is pvp.PvpKills' (only in the Backrooms)
        Fight f = FIGHTS.remove(target.getUUID());
        DamageSource src = event.getSource();
        ServerPlayer p = src.getEntity() instanceof ServerPlayer sp ? sp : target.getKillCredit() instanceof ServerPlayer kc ? kc : null;
        if (p == null || f == null) return;
        long now = target.level().getGameTime();
        // Crews (G9A): the Crew-mates near the kill share it, split evenly, and their work counts as the killer's.
        List<ServerPlayer> crew = com.jams.relicforge.party.Crews.near(p, target.position(), com.jams.relicforge.core.party.CrewRules.SHARE_RANGE);
        double mine = 0;
        for (ServerPlayer c : crew) mine += f.byPlayer.getOrDefault(c.getUUID(), 0.0);
        Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
        // How it ended.
        boolean worldDidIt = src.getEntity() == null;
        if (src.is(DamageTypeTags.IS_FALL)) qs.add(Qualifier.BY_FALL);
        else if (worldDidIt && (src.is(DamageTypeTags.IS_FIRE) || src.is(DamageTypes.LAVA) || src.is(DamageTypes.CACTUS) || src.is(DamageTypes.SWEET_BERRY_BUSH)
                || src.is(DamageTypes.DROWN) || src.is(DamageTypes.FELL_OUT_OF_WORLD) || src.is(DamageTypes.FREEZE) || src.is(DamageTypes.HOT_FLOOR)
                || src.is(DamageTypes.STALAGMITE) || src.is(DamageTypes.FALLING_STALACTITE) || src.is(DamageTypes.IN_WALL))) qs.add(Qualifier.BY_HAZARD);
        if (src.is(DamageTypes.THORNS)) qs.add(Qualifier.REFLECTED);
        if (src.getDirectEntity() instanceof Projectile && p.distanceTo(target) >= 40) qs.add(Qualifier.LONG_SHOT);
        // rf402: felled with one blow, something worth the name (20 health or more).
        if (f.hits.getOrDefault(p.getUUID(), 0) == 1 && f.byPlayer.size() == 1 && target.getMaxHealth() >= 20
                && f.byPlayer.getOrDefault(p.getUUID(), 0.0) >= target.getMaxHealth() * 0.9) qs.add(Qualifier.ONE_BLOW);
        // Did they do the work? Half the damage, or the world finished what they started.
        boolean pushed = (qs.contains(Qualifier.BY_FALL) || qs.contains(Qualifier.BY_HAZARD)) && now - f.lastHit.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) < 100;
        double legit = f.total <= 0 ? 1 : (mine / f.total >= 0.5 || pushed ? 1 : 0);
        if (target instanceof Mob m && m.getSpawnType() == MobSpawnType.SPAWNER) legit = 0;
        boolean boss = EffectPrimitives.boss(target);
        if (!boss) legit *= ChunkRelicBudget.share(target);
        int party = party(p, target);
        int lvl = MobLevels.level(target);
        // The killer, and each Crew-mate near who took part (the rest of the Crew near still splits the score).
        Set<Qualifier> ended = EnumSet.noneOf(Qualifier.class);
        ended.addAll(qs);
        for (ServerPlayer s : crew) {
            if (s != p && !f.byPlayer.containsKey(s.getUUID())) continue;
            Set<Qualifier> mineQs = EnumSet.noneOf(Qualifier.class);
            mineQs.addAll(ended);
            if (s != p) mineQs.remove(Qualifier.ONE_BLOW);
            // Their kit for the whole fight.
            UUID id = s.getUUID();
            if (!f.armoured.contains(id) && armourPieces(s) == 0) mineQs.add(Qualifier.UNARMOURED);
            if (f.melee.contains(id) && !f.handed.contains(id) && src.getDirectEntity() == s) mineQs.add(Qualifier.BARE_HANDED);
            if (src.getDirectEntity() == s && oddTool(s.getMainHandItem())) mineQs.add(Qualifier.ODD_TOOL);
            if (!f.relicked.contains(id) && relicsSlotted(s) == 0) mineQs.add(Qualifier.BARE_CORE);
            Set<String> tags = new LinkedHashSet<>(subjectTags(target));
            if (boss && party == 1) mineQs.add(Qualifier.SOLO);
            if (party > 1) tags.add("crew");
            snapshot(s, mineQs, tags, false);
            Deed d = new Deed(Verb.SLAY, key(target), name(target), base(target), lvl > 0 ? lvl : -1, Research.level(s), mineQs, tags, party, legit);
            Research.observe(s, d);
        }
        streak(p, target, legit);
    }

    /** Kills in a row without a hit taken: at 25, 50 and 100, a deed. */
    private static void streak(ServerPlayer p, LivingEntity target, double legit) {
        if (!(target instanceof Enemy) || legit < 0.5 || base(target) < 3) return;
        int n = STREAK.merge(p.getUUID(), 1, Integer::sum);
        for (int i = 0; i < STREAKS.length; i++) {
            if (n != STREAKS[i]) continue;
            Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
            Set<String> tags = new LinkedHashSet<>(Set.of("untouched"));
            snapshot(p, qs, tags, false);
            Research.observe(p, new Deed(Verb.STREAK, "streak:" + n, String.valueOf(n), 20 * (i + 1) * (i + 1), -1, Research.level(p), qs, tags, 1, 1));
        }
    }

    // --- a hit survived, a fall survived ------------------------------------------------------------------------

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getDistance() >= 30) FALLING.put(p.getUUID(), event.getDistance());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getAmount() <= 0) return;
        float amount = event.getAmount(), health = p.getHealth();
        if (amount >= health) return; // not survived
        double after = (health - amount) / p.getMaxHealth();
        DamageSource src = event.getSource();
        if (src.is(DamageTypeTags.IS_FALL)) {
            Float dist = FALLING.remove(p.getUUID());
            if (dist == null || amount < 6) return;
            Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
            qs.addAll(Qualifier.health(after));
            Set<String> tags = new LinkedHashSet<>(Set.of("heights"));
            snapshot(p, qs, tags, true);
            qs.remove(Qualifier.MID_AIR);
            Research.observe(p, new Deed(Verb.FALL, "fall", String.valueOf(Math.round(dist)), dist / 5.0, -1, Research.level(p), qs, tags, 1, 1));
            return;
        }
        if (!(src.getEntity() instanceof LivingEntity by) || by instanceof Player || amount < p.getMaxHealth() * 0.5) return;
        Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
        qs.addAll(Qualifier.health(after));
        Set<String> tags = new LinkedHashSet<>(subjectTags(by));
        snapshot(p, qs, tags, true);
        int lvl = MobLevels.level(by);
        Research.observe(p, new Deed(Verb.SURVIVE, key(by), name(by), amount * 1.5 + base(by) * 0.25, lvl > 0 ? lvl : -1, Research.level(p), qs, tags,
                1, by instanceof Mob m && m.getSpawnType() == MobSpawnType.SPAWNER ? 0 : 1));
    }

    // --- new places ----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        ResourceKey<Level> to = event.getTo(), from = event.getFrom();
        // Walking out of the Backrooms (not through death: respawning doesn't change dimension this way).
        boolean wasIn = BackroomsLevels.of(from) != null, nowIn = BackroomsLevels.of(to) != null;
        if (wasIn && !nowIn && once(p, "escape:" + from.location())) {
            Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
            Set<String> tags = new LinkedHashSet<>(Set.of("backrooms"));
            snapshot(p, qs, tags, false);
            Research.observe(p, new Deed(Verb.ESCAPE, from.location().toString(), placeName(from), 25, -1, Research.level(p), qs, tags, 1, 1));
        }
        double base = descend(to);
        if (base > 0 && once(p, "descend:" + to.location())) {
            Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
            Set<String> tags = new LinkedHashSet<>();
            snapshot(p, qs, tags, false);
            Research.observe(p, new Deed(Verb.DESCEND, to.location().toString(), placeName(to), base, -1, Research.level(p), qs, tags, 1, 1));
        }
    }

    /** What reaching a place is worth the first time (0: nothing). */
    static double descend(ResourceKey<Level> to) {
        if (to == Level.NETHER) return 10;
        if (to == Level.END) return 25;
        if (to == Breaches.ANNEX) return 45;
        if (to == ModDimensions.POCKET) return 15;
        BackroomsLevels.Def d = BackroomsLevels.of(to);
        if (d == null) return 0;
        if (d == BackroomsLevels.ABYSS) return 45;
        return d == BackroomsLevels.LOBBY ? 15 : 22;
    }

    static String placeName(ResourceKey<Level> k) {
        String path = k.location().getPath().replace('_', ' ');
        return "the " + Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 100 != 51) return;
        if (p.level().dimension() != Level.OVERWORLD) return;
        BlockPos spawn = p.serverLevel().getSharedSpawnPos();
        double far = Math.hypot(p.getX() - spawn.getX(), p.getZ() - spawn.getZ());
        for (int i = 0; i < WANDERS.length; i++) {
            if (far < WANDERS[i] || !once(p, "wander:" + WANDERS[i])) continue;
            Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
            Set<String> tags = new LinkedHashSet<>(Set.of("wanderer"));
            snapshot(p, qs, tags, false);
            Research.observe(p, new Deed(Verb.WANDER, "wander:" + WANDERS[i], String.valueOf(WANDERS[i]), 12 * (i + 1), -1, Research.level(p), qs, tags, 1, 1));
        }
    }

    // --- rf402: death cheated, creatures tamed, advancements -----------------------------------------------------

    /** A Totem of Undying spent: whatever was about to kill them, beaten. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTotem(net.minecraftforge.event.entity.living.LivingUseTotemEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        Entity by = event.getSource().getEntity();
        Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
        Set<String> tags = new LinkedHashSet<>(Set.of("cheat_death", "brink"));
        double base = 30;
        String subject = "death", name = "death";
        int lvl = -1;
        if (by instanceof LivingEntity l && !(by instanceof Player)) {
            tags.addAll(subjectTags(l));
            base += base(l) * 0.5;
            subject = key(l);
            name = name(l);
            lvl = MobLevels.level(l);
        }
        snapshot(p, qs, tags, true);
        Research.observe(p, new Deed(Verb.CHEAT_DEATH, "totem:" + subject, name, base, lvl > 0 ? lvl : -1, Research.level(p), qs, tags, 1,
                by instanceof Player ? 0 : 1));
    }

    /** The first of each kind tamed. */
    @SubscribeEvent
    public static void onTame(net.minecraftforge.event.entity.living.AnimalTameEvent event) {
        if (event.isCanceled() || !(event.getTamer() instanceof ServerPlayer p)) return;
        LivingEntity a = event.getAnimal();
        String type = net.minecraft.world.entity.EntityType.getKey(a.getType()).toString();
        if (!once(p, "tame:" + type)) return;
        Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
        Set<String> tags = new LinkedHashSet<>(Set.of("tamer", "animal"));
        snapshot(p, qs, tags, false);
        double base = 6 + a.getMaxHealth() / 4;
        Research.observe(p, new Deed(Verb.TAME, "tame:" + type, name(a), base, -1, Research.level(p), qs, tags, 1, 1));
    }

    /** An advancement the Ledger takes note of ({@link com.jams.relicforge.core.research.DeedRule}), once each. */
    @SubscribeEvent
    public static void onAdvancement(net.minecraftforge.event.entity.player.AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        com.jams.relicforge.core.research.DeedRule rule = com.jams.relicforge.RelicContent.deeds().get(event.getAdvancement().getId().toString());
        if (rule == null || !once(p, "adv:" + rule.id())) return;
        Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
        Set<String> tags = new LinkedHashSet<>(rule.tags());
        snapshot(p, qs, tags, false);
        Research.observe(p, new Deed(rule.verb(), "adv:" + rule.id(), rule.words(), rule.base(), -1, Research.level(p), qs, tags, 1, 1));
    }

    /** True the first time a player does a once-ever deed (and remembers it). */
    static boolean once(ServerPlayer p, String key) {
        if (!Research.counts(p)) return false;
        ResearchData data = ResearchData.of(p.server);
        Dossier dz = data.dossier(p.getUUID());
        String k = "once:" + key;
        if (dz.history.containsKey(k)) return false;
        dz.history.put(k, 1);
        data.setDirty();
        return true;
    }

    // --- the snapshot ---------------------------------------------------------------------------------------------

    /**
     * Reads the player's circumstances into {@code qs} and the place into {@code tags}. {@code ownHarm}: the deed is the
     * damage itself (a fall, a hit survived), so low health counts without a hostile hit before it, and the health
     * qualifiers were added by the caller from the health after.
     */
    public static void snapshot(ServerPlayer p, Set<Qualifier> qs, Set<String> tags, boolean ownHarm) {
        long now = p.level().getGameTime();
        boolean threatened = ownHarm || now - HOSTILE_HIT.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) <= RECENT;
        if (!ownHarm && threatened) qs.addAll(Qualifier.health(p.getHealth() / p.getMaxHealth()));
        if (threatened) {
            if (p.isOnFire()) qs.add(Qualifier.ON_FIRE);
            if (p.hasEffect(MobEffects.POISON)) qs.add(Qualifier.POISONED);
            if (p.hasEffect(MobEffects.WITHER)) qs.add(Qualifier.WITHERED);
            if (p.isFullyFrozen() || p.getTicksFrozen() > 60) qs.add(Qualifier.FREEZING);
            if (p.hasEffect(MobEffects.BLINDNESS) || p.hasEffect(MobEffects.DARKNESS)) qs.add(Qualifier.BLINDED);
            if (p.isUnderWater() && p.getAirSupply() <= 0) qs.add(Qualifier.DROWNING);
            if (p.getFoodData().getFoodLevel() <= 2) qs.add(Qualifier.STARVING);
        }
        ServerLevel level = p.serverLevel();
        BlockPos at = p.blockPosition();
        if (level.getRawBrightness(at, level.getSkyDarken()) == 0) qs.add(Qualifier.DARKNESS);
        if (p.isUnderWater()) qs.add(Qualifier.UNDERWATER);
        if (p.isInLava()) qs.add(Qualifier.IN_LAVA);
        boolean flying = p.getAbilities().flying || p.isFallFlying() || SpatialCore.get(p).map(SpatialCore::flying).orElse(false);
        if (!p.onGround() && !flying && !p.isInWater() && p.fallDistance > 2) qs.add(Qualifier.MID_AIR);
        if (p.getY() > 250) qs.add(Qualifier.HIGH_UP);
        if (level.isThundering() && level.canSeeSky(at)) qs.add(Qualifier.IN_STORM);
        if (p.getVehicle() instanceof LivingEntity) qs.add(Qualifier.MOUNTED);
        if (p.isInvisible()) qs.add(Qualifier.UNSEEN);
        if (p.getY() < -40) qs.add(Qualifier.DEEP_DOWN);
        if (level.dimension() == Level.OVERWORLD) {
            BlockPos spawn = level.getSharedSpawnPos();
            if (Math.hypot(p.getX() - spawn.getX(), p.getZ() - spawn.getZ()) > 8000) qs.add(Qualifier.FAR_AFIELD);
        }
        int hunting = level.getEntitiesOfClass(Mob.class, new AABB(at).inflate(16), m -> m.getTarget() == p && m instanceof Enemy).size();
        if (hunting >= 5) qs.add(Qualifier.OUTNUMBERED);
        for (Modifier m : com.jams.relicforge.blight.Ledger.risksHere(p)) {
            switch (m) {
                case NO_HEALING -> qs.add(Qualifier.NO_HEALING);
                case ONE_LIFE -> qs.add(Qualifier.ONE_LIFE);
                case HUNTED -> qs.add(Qualifier.HUNTED);
                case RUSHED -> qs.add(Qualifier.RUSHED);
                default -> { }
            }
        }
        tags.addAll(placeTags(level));
    }

    /** Where: "nether", "end", "backrooms", "abyss", "blight" (the Annex and the pocket below Holds). */
    static Set<String> placeTags(Level level) {
        Set<String> t = new LinkedHashSet<>();
        ResourceKey<Level> k = level.dimension();
        if (k == Level.NETHER) t.add("nether");
        if (k == Level.END) t.add("end");
        if (Backrooms.inside(level) || BackroomsLevels.is(level)) t.add("backrooms");
        if (BackroomsLevels.of(level) == BackroomsLevels.ABYSS) t.add("abyss");
        if (k == Breaches.ANNEX || k == ModDimensions.POCKET) t.add("blight");
        return t;
    }

    /** What it was: "undead", "arthropod", "animal", "monster", "boss", "blight", its relics' elements. */
    static Set<String> subjectTags(LivingEntity e) {
        Set<String> t = new LinkedHashSet<>();
        if (e.getMobType() == MobType.UNDEAD) t.add("undead");
        if (e.getMobType() == MobType.ARTHROPOD) t.add("arthropod");
        if (e.getMobType() == MobType.ILLAGER) t.add("illager");
        if (e.getMobType() == MobType.WATER) t.add("aquatic");
        if (e instanceof com.jams.relicforge.entity.Facsimile) t.add("facsimile");
        if (e instanceof Player) t.add("player"); // Backrooms PvP: the PvP titles' marks are "vs:player"
        if (e instanceof com.jams.relicforge.entity.DepartmentHead) t.add(com.jams.relicforge.core.archivist.PostDoc.HEAD);
        if (e instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin || e instanceof net.minecraft.world.entity.monster.ZombifiedPiglin
                || e instanceof net.minecraft.world.entity.monster.hoglin.HoglinBase) t.add("piglin");
        if (e instanceof net.minecraft.world.entity.monster.EnderMan || e instanceof net.minecraft.world.entity.monster.Endermite
                || e instanceof net.minecraft.world.entity.monster.Shulker || e instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) t.add("ender");
        if (e instanceof Animal) t.add("animal");
        if (e instanceof Enemy) t.add("monster");
        if (EffectPrimitives.boss(e)) t.add("boss");
        if (e instanceof Mob m && Blight.get(m) != null) t.add("blight");
        if (e instanceof com.jams.relicforge.entity.BlightHegemon || e instanceof com.jams.relicforge.entity.BlightSovereign) t.add("blight");
        if (e.getType().toString().contains("blaze") || e.fireImmune()) t.add("fire");
        RelicBearer.get(e).ifPresent(b -> {
            for (int i = 0; i < b.count(); i++) {
                RelicGenome g = b.genome(i);
                if (g != null) for (String el : g.elements()) t.add("element:" + el);
            }
        });
        t.addAll(placeTags(e.level()));
        return t;
    }

    /** How big a thing it is at all: health and armour, more for bosses, relic bearers and Facsimiles. */
    static double base(LivingEntity e) {
        double b = e.getMaxHealth() / 4 + e.getArmorValue() / 2.0;
        if (EffectPrimitives.boss(e)) b *= 2;
        if (e instanceof com.jams.relicforge.entity.Facsimile) b += 8;
        RelicBearer bearer = RelicBearer.get(e).orElse(null);
        if (bearer != null && bearer.bears()) {
            for (int i = 0; i < bearer.count(); i++) {
                RelicGenome g = bearer.genome(i);
                if (g != null) b += 3 * Math.pow(2, g.rarity().ordinal());
            }
            if (bearer.elite()) b *= 1.5;
        }
        return b;
    }

    static String key(LivingEntity e) {
        var id = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id == null ? "unknown" : id.toString();
    }

    /** "a Zombie", "an Enderman", or a named one's own name. */
    static String name(LivingEntity e) {
        if (e.hasCustomName() || EffectPrimitives.boss(e)) return e.getName().getString();
        String n = e.getType().getDescription().getString();
        return ("aeiouAEIOU".indexOf(n.isEmpty() ? 'x' : n.charAt(0)) >= 0 ? "an " : "a ") + n;
    }

    /**
     * Who shares the kill (G9A): {@code p} and their Crew-mates within the Ledger's party range of the target, split
     * evenly with no bonus. Strangers near no longer dilute it; without a Crew, a kill is one's own.
     */
    static int party(ServerPlayer p, LivingEntity target) {
        return com.jams.relicforge.party.Crews.near(p, target.position(), com.jams.relicforge.core.party.CrewRules.SHARE_RANGE).size();
    }

    static int armourPieces(Player p) {
        int n = 0;
        for (ItemStack s : p.getArmorSlots()) if (!s.isEmpty()) n++;
        return n;
    }

    static int relicsSlotted(Player p) {
        return SpatialCore.get(p).map(c -> {
            int n = 0;
            for (int i = 0; i < SpatialCore.SLOTS; i++) if (!c.getSlot(i).isEmpty()) n++;
            return n;
        }).orElse(0);
    }

    /** Not a weapon: a hoe, a shovel, a pickaxe, a fishing rod, food, a block, anything but a sword, axe, trident or bow. */
    static boolean oddTool(ItemStack s) {
        if (s.isEmpty()) return false;
        if (s.getItem() instanceof SwordItem || s.getItem() instanceof AxeItem || s.getItem() instanceof TridentItem
                || s.getItem() instanceof ProjectileWeaponItem) return false;
        if (s.getItem() instanceof com.jams.relicforge.artifact.ArtifactItem a)
            return a.kind().category != com.jams.relicforge.core.artifact.ArtifactCategory.WEAPON;
        return !(s.getItem() instanceof com.jams.relicforge.item.RelicItem) && !(s.getItem() instanceof com.jams.relicforge.item.ConjuredItem);
    }
}
