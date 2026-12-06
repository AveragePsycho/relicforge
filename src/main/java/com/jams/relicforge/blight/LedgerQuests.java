package com.jams.relicforge.blight;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.alchemy.Seals;
import com.jams.relicforge.blight.block.BlightCocoonBlockEntity;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.blight.ledger.Board;
import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.core.blight.ledger.QuestKind;
import com.jams.relicforge.core.blight.ledger.Quarry;
import com.jams.relicforge.core.blight.ledger.Renown;
import com.jams.relicforge.core.blight.works.Takeover;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Ledger's contracts that happen out in the world rather than at a Hold's Knot or a Crucible (rf231, part 2
 * section 5): Rescue (someone's villager, horse or pet cocooned by a Hive, got out alive; a pet's owner gets the
 * contract posted to them), Recover (what a player dropped dying in a Hold, which no longer despawns), Hunt (a named
 * quarry a Hive fields while a hunter is in its territory, gone again when they leave), Hold the line (a village a Hive
 * has found, defended through three waves at nightfall, after which the Hive leaves it be) and Seal (a sealed flask
 * pressed to a Heart: no spreading, veins or takeovers for three days, and its strain drops).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LedgerQuests {
    private LedgerQuests() {}

    /** How long a cocooned captive lasts before it hatches blighted; how long a fallen player's things are posted. */
    static final int CAPTIVE_TICKS = 3 * 24000, GRAVE_TICKS = 5 * 24000;
    /** How close a Recover must come; how long a seal holds and the strain it takes off. */
    static final int REACH = 4, SEAL_TICKS = 3 * 24000, SEAL_STRAIN = 10;
    /** In persistent data: a Hunt's quarry (its Hive's id), a creature of an Incursion (its village's id). */
    static final String QUARRY = "relicforge_ledger_quarry", INCURSION = "relicforge_ledger_incursion";

    // --- what the Ledger keeps ---------------------------------------------------------------------------------

    /** Someone's creature in a cocoon. */
    static final class Captive {
        long id, hive, hatch;
        ResourceKey<Level> dim;
        BlockPos pos;
        String name;
        UUID owner;
        int strain;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("Id", id);
            t.putLong("Hive", hive);
            t.putLong("Hatch", hatch);
            t.putString("Dim", dim.location().toString());
            t.putLong("Pos", pos.asLong());
            t.putString("Name", name);
            if (owner != null) t.putUUID("Owner", owner);
            t.putInt("Strain", strain);
            return t;
        }

        static Captive load(CompoundTag t) {
            Captive c = new Captive();
            c.id = t.getLong("Id");
            c.hive = t.getLong("Hive");
            c.hatch = t.getLong("Hatch");
            c.dim = ResourceKey.create(Registries.DIMENSION, new ResourceLocation(t.getString("Dim")));
            c.pos = BlockPos.of(t.getLong("Pos"));
            c.name = t.getString("Name");
            if (t.hasUUID("Owner")) c.owner = t.getUUID("Owner");
            c.strain = t.getInt("Strain");
            return c;
        }
    }

    /** Where a player fell in a Hold, and their things with them. */
    static final class Grave {
        long id, until;
        ResourceKey<Level> dim;
        BlockPos pos;
        UUID owner;
        String ownerName;
        int strain;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("Id", id);
            t.putLong("Until", until);
            t.putString("Dim", dim.location().toString());
            t.putLong("Pos", pos.asLong());
            t.putUUID("Owner", owner);
            t.putString("OwnerName", ownerName);
            t.putInt("Strain", strain);
            return t;
        }

        static Grave load(CompoundTag t) {
            Grave g = new Grave();
            g.id = t.getLong("Id");
            g.until = t.getLong("Until");
            g.dim = ResourceKey.create(Registries.DIMENSION, new ResourceLocation(t.getString("Dim")));
            g.pos = BlockPos.of(t.getLong("Pos"));
            g.owner = t.hasUUID("Owner") ? t.getUUID("Owner") : new UUID(0, 0);
            g.ownerName = t.getString("OwnerName");
            g.strain = t.getInt("Strain");
            return g;
        }
    }

    private static String dim(ResourceKey<Level> k) {
        return k.location().toString();
    }

    /** The board's facts for these contracts, and their names. */
    static void facts(MinecraftServer server, Ledger l, List<Board.CaptiveFact> captives, List<Board.GraveFact> graves,
                      List<Board.VillageFact> villages, Map<String, String> names) {
        long now = server.overworld().getGameTime();
        l.captives.values().removeIf(c -> now > c.hatch + 24000); // a cocoon that never hatched where anyone saw
        l.graves.values().removeIf(g -> now > g.until);
        for (Captive c : l.captives.values()) {
            captives.add(new Board.CaptiveFact(c.id, dim(c.dim), c.pos.getX(), c.pos.getY(), c.pos.getZ(), c.strain));
            names.put(Board.key(QuestKind.RESCUE, Board.TargetType.CAPTIVE, c.id), c.name);
        }
        for (Grave g : l.graves.values()) {
            graves.add(new Board.GraveFact(g.id, dim(g.dim), g.pos.getX(), g.pos.getY(), g.pos.getZ(), g.strain));
            names.put(Board.key(QuestKind.RECOVER, Board.TargetType.GRAVE, g.id), g.ownerName + "'s things");
        }
        for (ServerLevel level : server.getAllLevels()) {
            for (Hives.Hive h : Hives.of(level).all()) {
                for (Takeovers.Place p : h.places) {
                    if (!threatened(p)) continue;
                    var c = Takeovers.centre(p);
                    villages.add(new Board.VillageFact(p.id, dim(level.dimension()), (int) c.x, (int) c.y, (int) c.z, h.strain(now)));
                    names.put(Board.key(QuestKind.HOLD_LINE, Board.TargetType.VILLAGE, p.id), "A village the Hive has found");
                }
            }
        }
    }

    private static boolean threatened(Takeovers.Place p) {
        return p.kind == Takeover.Kind.VILLAGE && p.phase == Takeover.Phase.FOUND && !p.spared && !p.boxes.isEmpty();
    }

    // --- Rescue ------------------------------------------------------------------------------------------------

    /** Whether someone would want this creature back: a villager, a tamed horse or pet, anything named that isn't a monster. */
    static boolean rescuable(Mob m) {
        if (m instanceof AbstractVillager && !(m instanceof WanderingTrader)) return true;
        if (m instanceof OwnableEntity o && o.getOwnerUUID() != null) return true;
        if (m instanceof AbstractHorse h && h.isTamed()) return true;
        return m.hasCustomName() && !(m instanceof Enemy);
    }

    /** A Hive cocooned {@code mob} at {@code at}: if it was someone's, it's held for a Rescue (and its owner told). */
    static void taken(ServerLevel level, BlockPos at, BlightCocoonBlockEntity be, Mob mob, Hives.Hive h) {
        if (!rescuable(mob)) return;
        MinecraftServer server = level.getServer();
        Ledger l = Ledger.of(server);
        long now = level.getGameTime();
        Captive c = new Captive();
        c.id = ++l.nextId;
        c.hive = h.id;
        c.hatch = now + CAPTIVE_TICKS;
        c.dim = level.dimension();
        c.pos = at.immutable();
        c.owner = mob instanceof OwnableEntity o ? o.getOwnerUUID() : null;
        c.strain = h.strain(now);
        String what = mob.getType().getDescription().getString();
        ServerPlayer owner = c.owner == null ? null : server.getPlayerList().getPlayer(c.owner);
        c.name = mob.hasCustomName() ? mob.getCustomName().getString() + " (" + what + ")"
                : owner != null ? owner.getGameProfile().getName() + "'s " + what.toLowerCase(java.util.Locale.ROOT) : "A " + what.toLowerCase(java.util.Locale.ROOT);
        be.hold(mob.saveWithoutId(new CompoundTag()), c.id, c.hatch);
        l.captives.put(c.id, c);
        l.setDirty();
        if (owner == null) return;
        // A pet lost to the Blight posts its own contract: its owner finds it in their book.
        l.stale();
        Ledger.Book b = l.book(owner.getUUID());
        Board.Offer o = new Board.Offer(Board.key(QuestKind.RESCUE, Board.TargetType.CAPTIVE, c.id), QuestKind.RESCUE, Board.TargetType.CAPTIVE,
                c.id, dim(c.dim), at.getX(), at.getY(), at.getZ(), c.strain, 1, 1, 1);
        boolean posted = b.contracts.size() < Renown.slots(Renown.rank(b.renown)) && b.find(o.key()) == null;
        if (posted) {
            b.contracts.add(new Contract(o, 0, 0, now));
            b.tracked = o.key();
            Ledger.hud(owner, l);
        }
        owner.sendSystemMessage(Component.translatable(posted ? "ledger.relicforge.pet_taken" : "ledger.relicforge.pet_taken_full", c.name,
                at.getX(), at.getY(), at.getZ()));
    }

    /** A cocoon holding someone's creature broke before it hatched: out it walks, and whoever is near has rescued it. */
    public static void freed(ServerLevel level, BlockPos pos, BlightCocoonBlockEntity be) {
        CompoundTag body = be.body().copy();
        long id = be.captive();
        be.release();
        Entity e = EntityType.byString(be.victim()).map(t -> t.create(level)).orElse(null);
        if (e != null) {
            for (String k : new String[]{"UUID", "Pos", "Motion", "DeathTime", "HurtTime", "HurtByTimestamp", "Fire", "active_effects",
                    "ActiveEffects", "Brain", "FallDistance"}) body.remove(k);
            e.load(body);
            e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
            if (e instanceof Mob m) {
                m.setHealth(m.getMaxHealth() * 0.5f);
                m.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 0));
                m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 400, 0));
            }
            if (level.addFreshEntity(e)) {
                SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5), 0.6f, 5); // was HAPPY_VILLAGER
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1, 1.2f);
            }
        }
        Ledger l = Ledger.of(level.getServer());
        Captive c = l.captives.remove(id);
        l.setDirty();
        l.stale();
        Ledger.credit(level, QuestKind.RESCUE, id, pos, Ledger.PARTY, 1);
        if (c != null && c.owner != null) {
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(c.owner);
            if (owner != null) owner.sendSystemMessage(Component.translatable("ledger.relicforge.pet_freed", c.name));
        }
    }

    /** It hatched first: it comes back out blighted, and its owner hears. */
    public static void lost(ServerLevel level, BlightCocoonBlockEntity be) {
        be.release();
        Ledger l = Ledger.of(level.getServer());
        Captive c = l.captives.remove(be.captive());
        if (c == null) return;
        l.setDirty();
        l.stale();
        if (c.owner != null) {
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(c.owner);
            if (owner != null) owner.sendSystemMessage(Component.translatable("ledger.relicforge.pet_lost", c.name));
        }
    }

    // --- Recover -----------------------------------------------------------------------------------------------

    /** A player died on a Hold's floor: their things stay where they fell, and the Ledger posts them. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDrops(LivingDropsEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || event.getDrops().isEmpty()) return;
        ServerLevel level = p.serverLevel();
        int strain = Holds.floorStrainAt(level, p.blockPosition());
        if (strain < 0) return;
        for (ItemEntity item : event.getDrops()) item.setUnlimitedLifetime();
        BlockPos at = post(p, level, p.blockPosition(), strain, GRAVE_TICKS);
        p.sendSystemMessage(Component.translatable("ledger.relicforge.grave_posted", at.getX(), at.getY(), at.getZ()));
    }

    /**
     * Posts a Recover for a fallen player's things lying at {@code pos} (a Hold floor's drops, or the Annex's death
     * cache), for {@code ticks}, paying as {@code strain}.
     */
    public static BlockPos post(ServerPlayer p, ServerLevel level, BlockPos pos, int strain, int ticks) {
        Ledger l = Ledger.of(p.server);
        Grave g = new Grave();
        g.id = ++l.nextId;
        g.until = p.server.overworld().getGameTime() + ticks;
        g.dim = level.dimension();
        g.pos = pos.immutable();
        g.owner = p.getUUID();
        g.ownerName = p.getGameProfile().getName();
        g.strain = strain;
        l.graves.put(g.id, g);
        l.setDirty();
        l.stale();
        return g.pos;
    }

    private static void graves(MinecraftServer server, Ledger l) {
        for (Grave g : List.copyOf(l.graves.values())) {
            ServerLevel level = server.getLevel(g.dim);
            if (level == null) continue;
            List<ServerPlayer> at = new ArrayList<>();
            boolean owner = false;
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || !p.isAlive() || !p.blockPosition().closerThan(g.pos, REACH)) continue;
                at.add(p);
                owner |= p.getUUID().equals(g.owner);
            }
            if (at.isEmpty()) continue;
            boolean reached = false;
            for (ServerPlayer p : at) {
                Ledger.Book b = l.books.get(p.getUUID());
                Contract c = b == null ? null : b.find(Board.key(QuestKind.RECOVER, Board.TargetType.GRAVE, g.id));
                if (c != null && !c.done()) {
                    Ledger.credit(List.of(p), QuestKind.RECOVER, g.id, 1);
                    reached |= !p.getUUID().equals(g.owner);
                }
            }
            if (!reached && !owner) continue;
            l.graves.remove(g.id);
            l.setDirty();
            l.stale();
            ServerPlayer o = server.getPlayerList().getPlayer(g.owner);
            if (reached && !owner && o != null) o.sendSystemMessage(Component.translatable("ledger.relicforge.grave_reached", at.get(0).getGameProfile().getName()));
        }
    }

    // --- Hunt --------------------------------------------------------------------------------------------------

    private static final Map<Long, UUID> QUARRIES = new HashMap<>();
    private static final UUID QUARRY_HEALTH = UUID.fromString("7f4c0a1e-2b8d-4c39-9e51-0000aa000001");
    private static final Map<Long, Long> QUARRY_TRIED = new HashMap<>();

    private static void hunts(MinecraftServer server, Ledger l, long now) {
        // Who is hunting which Hive, and where.
        Map<Long, List<ServerPlayer>> hunters = new HashMap<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Ledger.Book b = l.books.get(p.getUUID());
            if (b == null || p.isSpectator()) continue;
            for (Contract c : b.contracts) if (c.offer().kind() == QuestKind.HUNT && !c.done()) hunters.computeIfAbsent(c.offer().target(), k -> new ArrayList<>()).add(p);
        }
        // A quarry nobody is hunting near moves on.
        for (Map.Entry<Long, UUID> q : List.copyOf(QUARRIES.entrySet())) {
            Entity e = find(server, q.getValue());
            if (e == null || !e.isAlive()) {
                QUARRIES.remove(q.getKey());
                continue;
            }
            boolean near = false;
            for (ServerPlayer p : hunters.getOrDefault(q.getKey(), List.of())) near |= p.level() == e.level() && p.distanceTo(e) < 128;
            if (!near) {
                e.discard();
                QUARRIES.remove(q.getKey());
            }
        }
        for (Map.Entry<Long, List<ServerPlayer>> en : hunters.entrySet()) {
            long id = en.getKey();
            if (QUARRIES.containsKey(id) || now - QUARRY_TRIED.getOrDefault(id, Long.MIN_VALUE / 2) < 200) continue;
            for (ServerPlayer p : en.getValue()) {
                ServerLevel level = p.serverLevel();
                Hives.Hive h = Hives.of(level).byId(id);
                if (h == null || p.blockPosition().distSqr(h.heart) > (double) (h.radius() + 24) * (h.radius() + 24)) continue;
                QUARRY_TRIED.put(id, now);
                Mob m = quarry(level, h, en.getValue());
                if (m != null) {
                    QUARRIES.put(id, m.getUUID());
                    for (ServerPlayer q : en.getValue())
                        if (q.level() == level) q.displayClientMessage(Component.translatable("ledger.relicforge.quarry_near", m.getCustomName()), true);
                }
                break;
            }
        }
    }

    private static Entity find(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity e = level.getEntity(id);
            if (e != null) return e;
        }
        return null;
    }

    /** What a Hive sends: the newest kind it has eaten that it can field, else a zombie. */
    private static Mob creature(ServerLevel level, Hives.Hive h, int skip) {
        List<String> kinds = new ArrayList<>(h.eaten());
        for (int i = 0; i < kinds.size(); i++) {
            Entity e = EntityType.byString(kinds.get((i + skip) % kinds.size())).map(t -> t.create(level)).orElse(null);
            if (e instanceof Mob m && Blight.canTake(m) && !(m instanceof AbstractVillager)) return m;
            if (e != null) e.discard();
        }
        return EntityType.ZOMBIE.create(level);
    }

    /** The quarry turns up somewhere in the territory, away from its hunters. */
    private static Mob quarry(ServerLevel level, Hives.Hive h, List<ServerPlayer> hunters) {
        var rng = level.getRandom();
        int r = Math.max(8, (int) (h.radius() * 0.75));
        for (int tries = 0; tries < 24; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, d = 6 + rng.nextDouble() * (r - 6);
            BlockPos base = h.heart.offset((int) (Math.cos(a) * d), 0, (int) (Math.sin(a) * d));
            BlockPos at = stand(level, base, 10);
            if (at == null) continue;
            boolean seen = false;
            for (ServerPlayer p : hunters) seen |= p.level() == level && p.blockPosition().closerThan(at, 14);
            if (seen) continue;
            Mob m = creature(level, h, 0);
            if (m == null) return null;
            m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rng.nextFloat() * 360, 0);
            if (!level.addFreshEntity(m)) return null;
            Blight.blight(m, h.strain(level.getGameTime()) + Quarry.STRAIN_BONUS, h.aspect, h.id);
            var hp = m.getAttribute(Attributes.MAX_HEALTH);
            if (hp != null) {
                hp.addPermanentModifier(new AttributeModifier(QUARRY_HEALTH,
                        "Quarry", Quarry.HEALTH - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
                m.setHealth(m.getMaxHealth());
            }
            m.setCustomName(Component.literal(Quarry.name(h.id)));
            m.setCustomNameVisible(true);
            m.setPersistenceRequired();
            m.getPersistentData().putLong(QUARRY, h.id);
            level.playSound(null, at, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 1.2f, 1.3f);
            return m;
        }
        return null;
    }

    /** Somewhere to stand near {@code base} (within {@code dy} up or down): two blocks of air on a solid floor. */
    private static BlockPos stand(ServerLevel level, BlockPos base, int dy) {
        if (!level.isLoaded(base)) return null;
        for (int i = 0; i <= dy * 2; i++) {
            BlockPos p = base.above(i % 2 == 0 ? i / 2 : -(i + 1) / 2);
            if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
                    && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) return p;
        }
        return null;
    }

    @SubscribeEvent
    public static void onKill(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        var data = mob.getPersistentData();
        if (data.contains(QUARRY)) {
            long id = data.getLong(QUARRY);
            QUARRIES.remove(id);
            Ledger.credit(level, QuestKind.HUNT, id, mob.blockPosition(), Ledger.PARTY, 1);
        }
    }

    // --- Hold the line -----------------------------------------------------------------------------------------

    /** A village's night: the wave it's on, the creatures of it still standing, when the next comes. */
    private static final class Defence {
        final ServerLevel level;
        final Hives.Hive hive;
        final Takeovers.Place place;
        int wave;
        boolean out;
        final List<UUID> mobs = new ArrayList<>();
        long nextAt, quietSince = -1;

        Defence(ServerLevel level, Hives.Hive hive, Takeovers.Place place, int wave) {
            this.level = level;
            this.hive = hive;
            this.place = place;
            this.wave = wave;
        }
    }

    private static final Map<Long, Defence> DEFENCES = new HashMap<>();

    private static boolean night(ServerLevel level) {
        long t = level.getDayTime() % 24000;
        return t >= 13000 && t < 23000;
    }

    private static void defences(MinecraftServer server, Ledger l, long now) {
        // Defenders in a threatened village at nightfall start its Incursion.
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Ledger.Book b = l.books.get(p.getUUID());
            if (b == null || p.isSpectator()) continue;
            for (Contract c : b.contracts) {
                if (c.offer().kind() != QuestKind.HOLD_LINE || c.done() || DEFENCES.containsKey(c.offer().target())) continue;
                ServerLevel level = p.serverLevel();
                if (!night(level)) continue;
                for (Hives.Hive h : Hives.of(level).all()) {
                    for (Takeovers.Place pl : h.places) {
                        if (pl.id != c.offer().target() || !threatened(pl) || p.position().distanceTo(Takeovers.centre(pl)) > 64) continue;
                        Defence d = new Defence(level, h, pl, c.progress());
                        d.nextAt = now + 60;
                        DEFENCES.put(pl.id, d);
                        say(d, Component.translatable("ledger.relicforge.incursion_coming"));
                    }
                }
            }
        }
        for (Map.Entry<Long, Defence> en : List.copyOf(DEFENCES.entrySet())) {
            Defence d = en.getValue();
            var centre = Takeovers.centre(d.place);
            // Nobody holding it any more: the night is lost, the Hive takes it when its day is up.
            boolean held = false;
            for (ServerPlayer p : d.level.players()) held |= !p.isSpectator() && p.position().distanceTo(centre) < 128 && defends(l, p, d.place.id);
            if (!held) {
                if (d.quietSince < 0) d.quietSince = now;
                if (now - d.quietSince > 1200) DEFENCES.remove(en.getKey());
                continue;
            }
            d.quietSince = -1;
            if (d.out) {
                d.mobs.removeIf(id -> {
                    Entity e = d.level.getEntity(id);
                    return e == null || !e.isAlive();
                });
                if (!d.mobs.isEmpty()) continue;
                // A wave beaten back.
                d.out = false;
                d.wave++;
                Ledger.credit(d.level, QuestKind.HOLD_LINE, d.place.id, BlockPos.containing(centre), 96, 1);
                if (d.wave >= Board.WAVES) {
                    d.place.spared = true;
                    Hives.of(d.level).setDirty();
                    l.stale();
                    DEFENCES.remove(en.getKey());
                    say(d, Component.translatable("ledger.relicforge.village_held"));
                    d.level.playSound(null, BlockPos.containing(centre), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2, 0.8f);
                    continue;
                }
                say(d, Component.translatable("ledger.relicforge.wave_beaten", d.wave, Board.WAVES));
                d.nextAt = now + 200;
            } else if (now >= d.nextAt) {
                wave(d, now);
            }
        }
    }

    /** The next wave comes out of the dark at the village's edge, at its defenders. */
    private static void wave(Defence d, long now) {
        var centre = Takeovers.centre(d.place);
        var rng = d.level.getRandom();
        int strain = d.hive.strain(now);
        int n = Math.min(12, 3 + 2 * d.wave + strain / 40);
        for (int i = 0; i < n; i++) {
            double a = rng.nextDouble() * Math.PI * 2, r = 26 + rng.nextDouble() * 8;
            int x = (int) Math.floor(centre.x + Math.cos(a) * r), z = (int) Math.floor(centre.z + Math.sin(a) * r);
            if (!d.level.isLoaded(new BlockPos(x, 0, z))) continue;
            int y = d.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            Mob m = creature(d.level, d.hive, i);
            if (m == null) continue;
            m.moveTo(x + 0.5, y, z + 0.5, rng.nextFloat() * 360, 0);
            if (!d.level.addFreshEntity(m)) continue;
            Blight.blight(m, strain, d.hive.aspect, d.hive.id);
            m.setPersistenceRequired();
            m.getPersistentData().putLong(INCURSION, d.place.id);
            ServerPlayer target = null;
            double best = Double.MAX_VALUE;
            for (ServerPlayer p : d.level.players()) {
                double dist = p.distanceToSqr(m);
                if (!p.isSpectator() && !p.isCreative() && dist < best) {
                    best = dist;
                    target = p;
                }
            }
            if (target != null) m.setTarget(target);
            else m.getNavigation().moveTo(centre.x, centre.y, centre.z, 1.0);
            SceneFx.play(d.level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(m.getX(), m.getY() + 1, m.getZ()), 0.45f, 3); // was SCULK_SOUL
            d.mobs.add(m.getUUID());
        }
        d.out = true;
        say(d, Component.translatable("ledger.relicforge.wave_comes", d.wave + 1, Board.WAVES));
        d.level.playSound(null, BlockPos.containing(centre), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 4, 0.7f);
    }

    private static boolean defends(Ledger l, ServerPlayer p, long place) {
        Ledger.Book b = l.books.get(p.getUUID());
        return b != null && b.find(Board.key(QuestKind.HOLD_LINE, Board.TargetType.VILLAGE, place)) != null;
    }

    private static void say(Defence d, Component msg) {
        var centre = Takeovers.centre(d.place);
        for (ServerPlayer p : d.level.players()) if (p.position().distanceTo(centre) < 128) p.displayClientMessage(msg, true);
    }

    // --- Seal --------------------------------------------------------------------------------------------------

    /** A sealed flask pressed to a Heart: the seal holds it closed for days, and the Hive weakens. */
    @SubscribeEvent
    public static void onUseOnHeart(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().getBlockState(event.getPos()).is(ModBlocks.BLIGHT_HEART.get())) return;
        ItemStack stack = event.getItemStack();
        if (Seals.stamp(stack) == null) return;
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ServerPlayer p)) return;
        Hives.Hive h = null;
        for (Hives.Hive x : Hives.of(level).all()) if (x.heart.equals(event.getPos())) h = x;
        if (h == null) return;
        long now = level.getGameTime();
        if (h.sealed(now)) {
            p.displayClientMessage(Component.translatable("ledger.relicforge.already_sealed"), true);
            return;
        }
        seal(level, h, now);
        if (!p.getAbilities().instabuild) stack.shrink(1);
        Ledger.credit(level, QuestKind.SEAL, h.id, h.heart, Ledger.PARTY, 1);
        p.displayClientMessage(Component.translatable("ledger.relicforge.sealed"), true);
    }

    static void seal(ServerLevel level, Hives.Hive h, long now) {
        h.sealedUntil = now + SEAL_TICKS;
        h.start = Math.max(0, h.start - SEAL_STRAIN);
        Hives.of(level).setDirty();
        Ledger.of(level.getServer()).stale();
        var c = net.minecraft.world.phys.Vec3.atCenterOf(h.heart);
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(c.x, c.y + 0.5, c.z), 1.2f, 15); // was ENCHANT
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, c, 0.75f, 8); // was END_ROD
        level.playSound(null, h.heart, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, 1.5f, 0.7f);
        level.playSound(null, h.heart, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 1.2f, 0.5f);
    }

    // --- every second --------------------------------------------------------------------------------------

    static void tick(MinecraftServer server, Ledger l, long now) {
        graves(server, l);
        hunts(server, l, now);
        defences(server, l, now);
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        stop();
    }

    static void stop() {
        QUARRIES.clear();
        QUARRY_TRIED.clear();
        DEFENCES.clear();
    }

    /** For the debug command. */
    public static String describe(MinecraftServer server) {
        Ledger l = Ledger.of(server);
        return l.captives.size() + " captives, " + l.graves.size() + " graves, " + QUARRIES.size() + " quarries out, " + DEFENCES.size() + " villages holding";
    }
}
