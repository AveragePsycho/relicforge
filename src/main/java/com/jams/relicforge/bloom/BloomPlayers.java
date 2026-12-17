package com.jams.relicforge.bloom;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.city.BloomCare;
import com.jams.relicforge.city.CityOutbreak;
import com.jams.relicforge.city.CitySpawns;
import com.jams.relicforge.core.infected.BloomInfection;
import com.jams.relicforge.core.infected.BloomInfection.Level;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Verb;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.network.BloomStatePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModAttributes;
import com.jams.relicforge.registry.ModSounds;
import com.jams.relicforge.research.Research;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Bloom in players (outbreak core rules, "Infection"; Jams 2026-12-15 Q2 B, H2 A, H3 A). Each player's hidden
 * value ({@link BloomInfection}) is kept by UUID in the overworld, so it lasts through logout (death clears it, Jams 2026-12-16) and a season
 * turn clears every one at once. Bites from the Bloomed, risen copies and turned creatures fill it, and so do spore
 * clouds ({@link BloomSpores}). Every second it falls if you are outside a city, the costs of its level are applied,
 * and a due cough plays, puffs and makes a noise the horde hears. Nothing is ever said in chat or shown on a bar: the
 * level reaches clients ({@link BloomStatePacket}) only so tells can be drawn on the player.
 *
 * <p>City medicine reaches it through {@link BloomCare}, installed here. A player who dies at Taking or Rooting inside a
 * Bloom city leaves a risen copy (thread A's {@link RisenCopies}); killing your own copy clears your Bloom and pays
 * research.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BloomPlayers extends SavedData {
    static final String NAME = RelicForge.MODID + "_bloom_players";

    private final Map<UUID, BloomInfection> infections = new HashMap<>();

    public static BloomPlayers of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(BloomPlayers::load, BloomPlayers::new, NAME);
    }

    /** The player's Bloom (created clear on first touch). */
    public static BloomInfection of(ServerPlayer p) {
        BloomPlayers d = of(p.server);
        d.setDirty();
        return d.infections.computeIfAbsent(p.getUUID(), k -> new BloomInfection());
    }

    /** The player's level, server side (CLEAR on the client or with no server). */
    public static Level level(Player p) {
        if (!(p instanceof ServerPlayer sp)) return Level.CLEAR;
        BloomInfection b = of(sp.server).infections.get(sp.getUUID());
        return b == null ? Level.CLEAR : b.level();
    }

    // ------------------------------------------------------------------------------------------ adding to it

    /** Whether the Bloom can take hold in this player at all (not in creative or spectator). */
    static boolean open(ServerPlayer p) {
        return p.isAlive() && !p.isCreative() && !p.isSpectator();
    }

    /** A bite (stage 1-3 for the Bloomed, 0 for a turned creature). */
    public static void bite(ServerPlayer p, int stage) {
        gain(p, BloomInfection.bite(stage));
    }

    /** A second inside a spore cloud of {@code strength} (1 = a full cloud). */
    public static void spores(ServerPlayer p, float strength) {
        gain(p, BloomInfection.SPORE_SECOND * strength);
    }

    /** Admin and tests: set the value outright. */
    public static void set(ServerPlayer p, float value) {
        BloomInfection b = of(p);
        b.value = Math.max(0, Math.min(BloomInfection.MAX, value));
        changed(p, b);
    }

    static void gain(ServerPlayer p, float amount) {
        if (!open(p) || amount <= 0) return;
        BloomInfection b = of(p);
        b.gain(amount, p.level().getGameTime());
        changed(p, b);
    }

    // ------------------------------------------------------------------------------------------ every second

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if ((now + p.getId()) % 20 != 0) return;
        BloomInfection b = of(p.server).infections.get(p.getUUID());
        if (b == null) {
            costs(p, Level.CLEAR);
            return;
        }
        if (p.isAlive()) b.pass(now, 20, CitySpawns.inCity(level, p.blockPosition()));
        if (p.isAlive() && !p.isSpectator() && b.coughDue(now, p.getRandom().nextDouble())) cough(level, p, b.level());
        if (b.level() == Level.ROOTING) com.jams.relicforge.bloom.relic.BloomTaken.rooting(p);
        of(p.server).setDirty();
        changed(p, b);
    }

    /** The costs of a level (core rules table), kept as attribute modifiers that come off when it clears. */
    static void costs(ServerPlayer p, Level lvl) {
        modifier(p, ModAttributes.MANA_REGEN.get(), MANA, "Bloom mana", lvl.regen() - 1);
        modifier(p, ModAttributes.STAMINA_REGEN.get(), STAMINA, "Bloom stamina", lvl.regen() - 1);
        modifier(p, Attributes.MAX_HEALTH, HEALTH, "Bloom health", lvl.maxHealth() - 1);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    private static final UUID MANA = UUID.fromString("b1009e57-6c1d-4c3e-9f0a-0b10011e0001");
    private static final UUID STAMINA = UUID.fromString("b1009e57-6c1d-4c3e-9f0a-0b10011e0002");
    private static final UUID HEALTH = UUID.fromString("b1009e57-6c1d-4c3e-9f0a-0b10011e0003");

    private static void modifier(ServerPlayer p, Attribute attr, UUID id, String name, double share) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        AttributeModifier had = inst.getModifier(id);
        if (share == 0) {
            if (had != null) inst.removeModifier(id);
            return;
        }
        if (had != null && had.getAmount() == share) return;
        if (had != null) inst.removeModifier(id);
        inst.addTransientModifier(new AttributeModifier(id, name, share, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** A cough: heard by those near, seen as a pale puff, and (Taking, Rooting) a noise the Bloomed answer. */
    static void cough(ServerLevel level, ServerPlayer p, Level lvl) {
        Vec3 mouth = p.getEyePosition().add(p.getLookAngle().scale(0.4)).add(0, -0.15, 0);
        float loud = lvl == Level.EXPOSED ? 0.45f : lvl == Level.TAKING ? 0.8f : 1f;
        level.playSound(null, mouth.x, mouth.y, mouth.z, ModSounds.BLOOM_COUGH.get(), SoundSource.PLAYERS, loud, 0.9f + p.getRandom().nextFloat() * 0.2f);
        int puff = lvl == Level.ROOTING ? 10 : 5;
        level.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, mouth.x, mouth.y, mouth.z, puff, 0.12, 0.08, 0.12, 0.01);
        if (lvl != Level.EXPOSED) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUSHROOM_STEM.defaultBlockState()),
                    mouth.x, mouth.y, mouth.z, 3, 0.05, 0.05, 0.05, 0.05);
        }
        int r = lvl.coughRadius();
        if (r > 0) HordeService.noise(level, p.getX(), p.getY(), p.getZ(), r, lvl == Level.ROOTING ? 0.35f : 0.2f);
    }

    // ------------------------------------------------------------------------------------------ the costs that aren't attributes

    /** Taking and Rooting: healing received is weaker. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        float share = level(p).healing();
        if (share < 1) event.setAmount(event.getAmount() * share);
    }

    // ------------------------------------------------------------------------------------------ bites

    /** A melee hit from one of the Bloom's own (not a shot, not a blast) is a bite. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (event.getAmount() <= 0 || event.getEntity().level().isClientSide()) return;
        Entity by = event.getSource().getEntity();
        if (by == null || by != event.getSource().getDirectEntity()) return;
        int stage = BloomKin.biteStage(by);
        if (stage < 0) return;
        if (event.getEntity() instanceof ServerPlayer p) bite(p, stage);
        else if (event.getEntity() instanceof net.minecraft.world.entity.Mob m) BloomTurning.bitten(m);
    }

    // ------------------------------------------------------------------------------------------ death and the risen copy

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) return;
        // Jams 2026-12-16: the Bloom doesn't outlast death. Dying infected in a city still leaves the risen copy first.
        boolean rises = level(p).risesOnDeath() && CityOutbreak.present(p.server) && CitySpawns.inCity(level, p.blockPosition());
        if (rises) RisenCopies.rise(p, p.blockPosition());
        if (level(p) != Level.CLEAR) cure(p);
    }

    /** Killing your own risen copy: your Bloom is gone, and that's a deed. */
    static void ownCopyKilled(ServerPlayer p) {
        cure(p);
        Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
        qs.add(Qualifier.SOLO);
        Research.observe(p, new Deed(Verb.SLAY, "bloom:risen_self", "your risen copy", 120, -1, Research.level(p), qs,
                Set.of("bloom", "city"), 1, 1));
    }

    static void cure(ServerPlayer p) {
        BloomInfection b = of(p);
        b.cure();
        changed(p, b);
    }

    // ------------------------------------------------------------------------------------------ medicine

    /** City medicine (thread D's goods) on the real value. */
    static final class Care implements BloomCare.Handler {
        @Override
        public void expose(ServerPlayer p) {
            if (!open(p)) return;
            BloomInfection b = of(p);
            b.expose();
            changed(p, b);
        }

        @Override
        public boolean clean(ServerPlayer p) {
            BloomInfection b = of(p);
            boolean did = b.clean();
            changed(p, b);
            return did;
        }

        @Override
        public void hold(ServerPlayer p, int ticks) {
            of(p).antifungal(p.level().getGameTime(), ticks);
        }

        @Override
        public void cure(ServerPlayer p) {
            boolean rooting = of(p).level() == Level.ROOTING;
            BloomPlayers.cure(p);
            if (rooting) com.jams.relicforge.bloom.relic.BloomTaken.serum(p);
        }

        @Override
        public void quietCough(ServerPlayer p, int ticks) {
            of(p).quiet(p.level().getGameTime(), ticks);
        }
    }

    static {
        BloomCare.install(new Care());
        RisenCopies.KILLED_BY_OWNER = (p, copy) -> ownCopyKilled(p);
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        BloomCare.install(new Care());
        RisenCopies.KILLED_BY_OWNER = (p, copy) -> ownCopyKilled(p);
        SENT.clear();
    }

    // ------------------------------------------------------------------------------------------ season turn

    /** A new season: every player's Bloom is cleared (risen copies are thread A's, cleared with theirs). */
    public static void seasonReset(MinecraftServer server) {
        BloomPlayers d = of(server);
        d.infections.clear();
        d.setDirty();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            costs(p, Level.CLEAR);
            send(p, Level.CLEAR);
        }
    }

    // ------------------------------------------------------------------------------------------ telling clients the level

    /** The level each online player's clients were last told. */
    private static final Map<UUID, Level> SENT = new HashMap<>();

    static void changed(ServerPlayer p, BloomInfection b) {
        Level lvl = b.level();
        costs(p, lvl);
        if (SENT.get(p.getUUID()) != lvl) send(p, lvl);
    }

    static void send(ServerPlayer p, Level lvl) {
        SENT.put(p.getUUID(), lvl);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new BloomStatePacket(p.getId(), (byte) lvl.ordinal()));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            Level lvl = level(p);
            costs(p, lvl);
            send(p, lvl);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            Level lvl = level(p);
            costs(p, lvl);
            send(p, lvl);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) send(p, level(p));
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    /** Someone comes into view: their tells (a player's level, a creature's turn). */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)) return;
        Entity t = event.getTarget();
        byte state = 0;
        if (t instanceof ServerPlayer other) state = (byte) level(other).ordinal();
        else if (t instanceof net.minecraft.world.entity.Mob m) state = BloomTurning.state(m);
        if (state != 0) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), new BloomStatePacket(t.getId(), state));
    }

    // ------------------------------------------------------------------------------------------ saving

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag all = new CompoundTag();
        infections.forEach((id, b) -> {
            if (b.value > 0 || b.antifungalUntil > 0) all.put(id.toString(), new LongArrayTag(b.save()));
        });
        tag.put("Players", all);
        return tag;
    }

    static BloomPlayers load(CompoundTag tag) {
        BloomPlayers d = new BloomPlayers();
        CompoundTag all = tag.getCompound("Players");
        for (String k : all.getAllKeys()) {
            if (all.getTagType(k) != Tag.TAG_LONG_ARRAY) continue;
            try {
                d.infections.put(UUID.fromString(k), BloomInfection.load(all.getLongArray(k)));
            } catch (IllegalArgumentException ignored) {
                // not a UUID: skip it
            }
        }
        return d;
    }
}
