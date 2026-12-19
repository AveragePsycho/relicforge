package com.jams.relicforge.horde;

import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.Combat;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.struggle.StruggleRules;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.network.HordeEventPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.struggle.Struggles;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The server side of the crowd's fighting (horde rework W5) for one {@link HordeService.Instance}: blows from crowd
 * bodies land on players (the {@code relicforge:bloomed} damage type, a bite of the Bloom, a grab's struggle), players'
 * blows land on bodies where they meet them, and a body that dies pays out as a Bloomed does (XP, its loot table and
 * the global loot modifiers, a Bloom relic) when a player killed it. Events go to the viewers who see the body
 * ({@link HordeEventPacket}).
 */
final class HordeFights {
    /** The struggle kind a Bloom grab uses (the same as the entity's grab, so the prompt and its ring are the same). */
    static final String GRAB = "bloom_grab";
    /** XP a Bloomed is worth (Facsimile's xpReward; the Bloomed keep it). */
    static final int XP = 12;
    /** Item entities a tick from crowd deaths, and loot rolls a tick (a roll makes a throwaway body for the tables). */
    static final int ITEMS_PER_TICK = 8, ROLLS_PER_TICK = 4;

    private final HordeService.Instance in;
    final Horde.KillSink deaths = this::dead;
    private int deathSounds, voices;
    // XP owed per player index this tick (paid as one orb each at their last kill).
    private int[] xp = new int[8];
    private float[] xpAt = new float[8 * 3];
    // Deaths waiting on a loot roll: x, y, z, seed, killer entity id, and the items rolled waiting to be spawned.
    private final ArrayDeque<long[]> rolls = new ArrayDeque<>();
    private final ArrayDeque<Object[]> items = new ArrayDeque<>();
    // Fire aspect: bodies burning (id, hits left, next tick, player index).
    private int[] burnId = new int[32], burnLeft = new int[32], burnNext = new int[32], burnBy = new int[32];
    private int burnN;
    long hitsTaken;
    /** Who each holding body holds (by agent id), so a hold ends on the right player even after the list shifted. */
    private final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<ServerPlayer> holds = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();

    HordeFights(HordeService.Instance in) {
        this.in = in;
    }

    void beginTick() {
        deathSounds = 0;
        voices = 0;
        Arrays.fill(xp, 0);
    }

    // ---------------------------------------------------------------- blows on players

    private DamageSource source(float x, float y, float z) {
        var holder = in.level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ModDamageTypes.BLOOMED);
        return new DamageSource(holder, new Vec3(x, y + 1.2, z));   // from where it stands: a shield turns it
    }

    boolean agentHit(ServerPlayer p, int agentId, float damage, long seed, boolean grab) {
        if (p.isCreative() || p.isSpectator() || !p.isAlive()) return false;
        Horde h = in.director.horde;
        int i = h.index(agentId);
        if (i < 0) return false;
        float ax = h.x(i), ay = h.y(i), az = h.z(i);
        if (grab) {
            // One hold at a time: not while something else (a Bloomed, a Lockjaw) already has them.
            if (Struggles.active(p, GRAB) || Struggles.active(p, "bloom_lockjaw")) return false;
            Struggles.start(p, GRAB, StruggleRules.GRASP, () -> {
                int idx = in.indexOf(p);
                if (idx >= 0) in.director.horde.combat().free(idx);
            });
            holds.put(agentId, p);
            in.level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 0.8f, 0.5f);
            voice(ax, ay, az, seed, "attack");
            return true;
        }
        float before = p.getHealth() + p.getAbsorptionAmount();
        // A body with a hit proxy strikes as that entity (W4): thorns, death messages, a pet's defence and the bite
        // (BloomPlayers.onDamage) follow the entity path; one without keeps the crowd's own damage type.
        com.jams.relicforge.entity.BloomedProxy proxy = in.proxyOf(agentId);
        boolean asEntity = proxy != null && proxy.isAlive();
        p.hurt(asEntity ? in.level.damageSources().mobAttack(proxy) : source(ax, ay, az), damage);
        boolean hurt = p.getHealth() + p.getAbsorptionAmount() < before;
        if (!hurt) return false;
        hitsTaken++;
        // A blow from the Bloom's own is a bite (the entity's goes through BloomPlayers.onDamage).
        if (!asEntity) com.jams.relicforge.bloom.BloomPlayers.bite(p, Math.max(1, BloomKind.of(seed).stage()));
        p.knockback(0.35, ax - p.getX(), az - p.getZ());
        p.hurtMarked = true;
        voice(ax, ay, az, seed, "attack");
        return true;
    }

    /** A hold kept up: the player is pulled in front of the body; false once they're dead, far, freed or walled off. */
    boolean holding(ServerPlayer p, float x, float y, float z, float face) {
        if (!p.isAlive() || !Struggles.active(p, GRAB)) return false;
        double fx = Math.cos(face), fz = Math.sin(face);
        double hx = x + fx * 1.2, hz = z + fz * 1.2;
        if ((p.getX() - x) * (p.getX() - x) + (p.getZ() - z) * (p.getZ() - z) > 16) return false;
        Vec3 pull = new Vec3((hx - p.getX()) * 0.35, Math.min(0, p.getDeltaMovement().y), (hz - p.getZ()) * 0.35);
        p.setDeltaMovement(pull);
        p.hurtMarked = true;
        return true;
    }

    void released(int player, int agentId) {
        ServerPlayer p = holds.remove(agentId);
        if (p != null) Struggles.end(p, GRAB);
    }

    /** The horde stops: every hold lets go. */
    void releaseAll() {
        for (ServerPlayer p : holds.values()) Struggles.end(p, GRAB);
        holds.clear();
    }

    private void voice(double x, double y, double z, long seed, String what) {
        if (what.equals("attack") ? voices++ >= 2 : deathSounds >= 3) return;
        com.jams.relicforge.bloom.dress.BloomVoices.say(in.level, x, y, z, seed, what);
    }

    // ---------------------------------------------------------------- blows on bodies

    void strike(ServerPlayer p, int agentId) {
        Horde h = in.director.horde;
        int i = h.index(agentId);
        if (i < 0) return;
        double dx = h.x(i) - p.getX(), dy = h.y(i) + 1 - p.getEyeY(), dz = h.z(i) - p.getZ();
        if (dx * dx + dy * dy + dz * dz > 6.5 * 6.5) return;
        float charge = p.getAttackStrengthScale(0.5f);
        p.resetAttackStrengthTicker();
        ItemStack weapon = p.getMainHandItem();
        float dmg = (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE) * (0.2f + charge * charge * 0.8f);
        dmg += EnchantmentHelper.getDamageBonus(weapon, MobType.UNDEFINED) * charge;   // the Bloomed aren't undead
        boolean strong = charge > 0.9f;
        boolean sprintHit = strong && p.isSprinting();
        boolean crit = strong && p.fallDistance > 0 && !p.onGround() && !p.onClimbable() && !p.isInWater() && !p.isPassenger() && !p.isSprinting();
        if (crit) dmg *= 1.5f;
        // Where the crosshair meets the body (recomputed here); the body's chest if the ray finds another first.
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1);
        double[] at = in.hitAt;
        if (h.raycast(eye.x, eye.y, eye.z, look.x, look.y, look.z, 6.5, at) != agentId) {
            at[0] = h.x(i); at[1] = h.y(i) + 1.2; at[2] = h.z(i);
        }
        int who = in.indexOf(p);
        double lx = look.x, lz = look.z, ll = Math.sqrt(lx * lx + lz * lz);
        if (ll > 1e-6) { lx /= ll; lz /= ll; }
        in.level.playSound(null, at[0], at[1], at[2], crit ? SoundEvents.PLAYER_ATTACK_CRIT : strong ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_WEAK,
                SoundSource.PLAYERS, 1f, 1f);
        float hx = (float) at[0], hy = (float) at[1], hz = (float) at[2];
        // What struck it (R5): the weapon's wound style, as on a creature.
        h.blow(com.jams.relicforge.gore.GoreStyles.of(p.damageSources().playerAttack(p), p.getRandom(), new int[1]).ordinal(),
                com.jams.relicforge.gore.GoreFamilies.of(p.damageSources().playerAttack(p)).ordinal());
        boolean killed = h.hurtAt(agentId, dmg, hx, hy, hz, lx, lz, who, Combat.MELEE);
        if (!killed) {
            int kb = EnchantmentHelper.getKnockbackBonus(p) + (sprintHit ? 1 : 0);
            h.knock(agentId, lx, lz, 0.4 + kb * 0.6);
            int fire = EnchantmentHelper.getFireAspect(p);
            if (fire > 0) burn(agentId, fire * 4, who);
        }
        // Sweep: a full swing of a sword on the ground, not sprinting, not a crit.
        if (strong && !sprintHit && !crit && p.onGround() && weapon.getItem() instanceof SwordItem) {
            float sweep = 1 + EnchantmentHelper.getSweepingDamageRatio(p) * dmg;
            int n = h.forNear(hx, hy - 1, hz, 1.0, in.areaIds);
            for (int k = 0; k < n; k++) {
                int other = in.areaIds[k];
                if (other == agentId) continue;
                int j = h.index(other);
                if (j < 0) continue;
                if (!h.hurtAt(other, sweep, h.x(j), h.y(j) + 1.2, h.z(j), lx, lz, who, Combat.MELEE)) h.knock(other, lx, lz, 0.4);
            }
            in.level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1f, 1f);
            in.level.sendParticles(net.minecraft.core.particles.ParticleTypes.SWEEP_ATTACK, p.getX() + lx, p.getY(0.5), p.getZ() + lz, 0, lx, 0, lz, 0);
        }
        if (crit) in.level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, hx, hy, hz, 8, 0.2, 0.2, 0.2, 0.2);
        // The weapon wears as on any mob: a sword a point, a tool two.
        if (!weapon.isEmpty() && weapon.isDamageableItem()) {
            int wear = weapon.getItem() instanceof SwordItem ? 1 : weapon.getItem() instanceof DiggerItem ? 2 : 0;
            if (wear > 0) weapon.hurtAndBreak(wear, p, pl -> pl.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        }
        p.causeFoodExhaustion(0.1f);
    }

    /** Fire aspect on a body: {@code hits} more blows of 1, one a second. */
    private void burn(int agentId, int hits, int by) {
        for (int k = 0; k < burnN; k++)
            if (burnId[k] == agentId) { burnLeft[k] = Math.max(burnLeft[k], hits); burnBy[k] = by; return; }
        if (burnN == burnId.length) return;   // a lot burning already: this one doesn't
        burnId[burnN] = agentId;
        burnLeft[burnN] = hits;
        burnNext[burnN] = in.tick + 20;
        burnBy[burnN++] = by;
    }

    void burns() {
        Horde h = in.director.horde;
        for (int k = 0; k < burnN; k++) {
            if (in.tick < burnNext[k]) continue;
            int i = h.index(burnId[k]);
            if (i >= 0) {
                in.level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, h.x(i), h.y(i) + 1, h.z(i), 3, 0.2, 0.4, 0.2, 0.01);
                h.hurtAt(burnId[k], 1, h.x(i), h.y(i) + 1.2, h.z(i), 0, 0, burnBy[k], Combat.OTHER);
            }
            if (i < 0 || --burnLeft[k] <= 0) {
                burnN--;
                burnId[k] = burnId[burnN]; burnLeft[k] = burnLeft[burnN]; burnNext[k] = burnNext[burnN]; burnBy[k] = burnBy[burnN];
                k--;
                continue;
            }
            burnNext[k] = in.tick + 20;
        }
    }

    // ---------------------------------------------------------------- deaths

    private void dead(int agentId, float x, float y, float z, long seed, int killer, byte cause, byte lost) {
        in.kills++;
        if (deathSounds < 3) {
            in.level.playSound(null, x, y, z, SoundEvents.ZOMBIE_DEATH, SoundSource.HOSTILE, 0.6f, 0.9f + deathSounds * 0.05f);
            com.jams.relicforge.bloom.dress.BloomVoices.say(in.level, x, y, z, seed, "death");
            deathSounds++;
        }
        // Only a player's kill pays (XP, loot, a relic), as for a Bloomed.
        if (killer < 0 || killer >= in.players.size()) return;
        ServerPlayer p = in.players.get(killer);
        if (xp.length <= killer) { xp = Arrays.copyOf(xp, killer * 2 + 2); xpAt = Arrays.copyOf(xpAt, (killer * 2 + 2) * 3); }
        xp[killer] += XP;
        xpAt[killer * 3] = x; xpAt[killer * 3 + 1] = y; xpAt[killer * 3 + 2] = z;
        if (rolls.size() < 256) rolls.add(new long[]{Float.floatToIntBits(x), Float.floatToIntBits(y), Float.floatToIntBits(z), seed, p.getId()});
    }

    void endTick() {
        ServerLevel level = in.level;
        for (int k = 0; k < Math.min(xp.length, in.players.size()); k++) {
            if (xp[k] <= 0) continue;
            level.addFreshEntity(new ExperienceOrb(level, xpAt[k * 3], xpAt[k * 3 + 1] + 0.5, xpAt[k * 3 + 2], xp[k]));
        }
        for (int r = 0; r < ROLLS_PER_TICK && !rolls.isEmpty(); r++) roll(rolls.poll());
        for (int n = 0; n < ITEMS_PER_TICK && !items.isEmpty(); n++) {
            Object[] it = items.poll();
            double[] at = (double[]) it[1];
            ItemEntity e = new ItemEntity(level, at[0], at[1] + 0.5, at[2], (ItemStack) it[0]);
            e.setDefaultPickUpDelay();
            level.addFreshEntity(e);
        }
    }

    /**
     * One death's loot: a throwaway Bloomed of that seed at that spot (never added to the world) stands in for the body,
     * so the Bloomed's loot table, the global loot modifiers (relic, shard and artifact drops, the chunk relic budget)
     * and the Bloom relic roll read the same kind and place a Bloomed's death would. The kill is credited to the player
     * (stats, "kill a Bloomed" advancements).
     */
    private void roll(long[] d) {
        ServerLevel level = in.level;
        net.minecraft.world.entity.Entity e = level.getEntity((int) d[4]);
        if (!(e instanceof ServerPlayer p)) return;
        BloomedFacsimile body = com.jams.relicforge.registry.ModEntities.BLOOMED.get().create(level);
        if (body == null) return;
        double x = Float.intBitsToFloat((int) d[0]), y = Float.intBitsToFloat((int) d[1]), z = Float.intBitsToFloat((int) d[2]);
        body.moveTo(x, y, z, 0, 0);
        body.bloom(d[3]);
        DamageSource src = level.damageSources().playerAttack(p);
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, body)
                .withParameter(LootContextParams.ORIGIN, new Vec3(x, y, z))
                .withParameter(LootContextParams.DAMAGE_SOURCE, src)
                .withOptionalParameter(LootContextParams.KILLER_ENTITY, p)
                .withOptionalParameter(LootContextParams.DIRECT_KILLER_ENTITY, p)
                .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, p)
                .withLuck(p.getLuck())
                .create(LootContextParamSets.ENTITY);
        double[] at = {x, y, z};
        level.getServer().getLootData().getLootTable(body.getLootTable())
                .getRandomItems(params, d[3] ^ level.getGameTime(), st -> { if (!st.isEmpty() && items.size() < 512) items.add(new Object[]{st, at}); });
        com.jams.relicforge.bloom.relic.BloomDrops.died(body, src);
        p.awardKillScore(body, 1, src);
        body.discard();
    }

    // ---------------------------------------------------------------- events to viewers

    private long[] pick = new long[256];

    /**
     * This tick's events to each viewer: those of bodies the viewer has been sent, within 64 blocks, at most 64 a
     * packet (the farthest dropped first), ids ascending so they go as gaps (one body's events keep their order).
     */
    void sendEvents(List<ServerPlayer> players, Map<UUID, HordeService.Instance.Viewer> viewers) {
        Combat.Log log = in.director.horde.combat().log;
        if (log.n == 0) return;
        if (pick.length < log.n) pick = new long[log.n * 2];
        for (ServerPlayer p : players) {
            HordeService.Instance.Viewer v = viewers.get(p.getUUID());
            if (v == null) continue;
            int c = 0;
            for (int k = 0; k < log.n; k++) {
                if (!v.onClient.contains(log.id[k])) continue;
                double dx = log.x[k] - p.getX(), dz = log.z[k] - p.getZ(), d2 = dx * dx + dz * dz;
                if (d2 > 64 * 64) continue;
                pick[c++] = (long) Math.sqrt(d2 * 256) << 20 | k;
            }
            if (c == 0) continue;
            if (c > HordeEventPacket.MAX) {
                Arrays.sort(pick, 0, c);
                c = HordeEventPacket.MAX;
            }
            for (int k = 0; k < c; k++) {
                int e = (int) (pick[k] & 0xFFFFF);
                pick[k] = (long) log.id[e] << 20 | e;
            }
            Arrays.sort(pick, 0, c);
            int[] ids = new int[c], args = new int[c];
            byte[] types = new byte[c];
            for (int k = 0; k < c; k++) {
                int e = (int) (pick[k] & 0xFFFFF);
                ids[k] = log.id[e]; types[k] = log.type[e]; args[k] = log.arg[e];
            }
            HordeEventPacket pkt = new HordeEventPacket(in.tick, ids, types, args);
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pkt);
            long size = pkt.size();
            v.bytes += size;
            v.perTick[in.tick % v.perTick.length] += size;
        }
        log.clear();
    }

    // ---------------------------------------------------------------- readout

    String statsLine(int ticks) {
        Combat c = in.director.horde.combat();
        double secs = Math.max(1, ticks / 20.0);
        return String.format("Combat: %.2f hits landed/s (%d hurt players), %d lunges, %d grabs, %d limbs lost; deaths melee %d, shot %d, blast %d, other %d",
                c.hits / secs, hitsTaken, c.lunges, c.grabs, c.limbs, c.deaths[Combat.MELEE], c.deaths[Combat.SHOT], c.deaths[Combat.BLAST], c.deaths[Combat.OTHER]);
    }
}
