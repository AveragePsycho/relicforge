package com.jams.relicforge.entity;

import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.bloom.BloomSites;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStats;
import com.jams.relicforge.core.infected.BloomStrain;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

import java.util.Locale;

/**
 * One of the Bloomed (outbreak thread A): a body the Bloom took in a city, built as a Facsimile from the strain, stage and
 * biome stamped in its seed (core.infected). It carries no relics (its powers are the fungus's, thread E) and its numbers
 * come from its kind, not its parts. The horde promotes its agents into these, and they go back to being agents with the
 * same seed, so a body looks the same each time it comes near.
 */
public class BloomedFacsimile extends Facsimile {
    public BloomedFacsimile(EntityType<? extends Facsimile> type, Level level) {
        super(type, level);
    }

    /** Makes it the body {@code seed} (already stamped with a kind) carries, before it's in the world. */
    public void bloom(long seed) {
        setBody(BloomBodies.genome(seed));
        BodyStats s = stats();
        if (s != null) applyStats(s);
        setHealth(getMaxHealth());
        RelicBearer.get(this).ifPresent(RelicBearer::markRolled);
    }

    @Override
    public void tick() {
        super.tick();
        pace(this, bodySeed());
    }

    // --- sprinters and shamblers (core.infected.BloomPace) --------------------------------------------------------

    private static final java.util.UUID SHAMBLE_ID = java.util.UUID.fromString("6f1c2a5e-8b3d-4e71-9a0c-5d2b7e4f1a36");

    /** By day most shamble at half their speed; at night all of them sprint. Checked once a second. */
    static void pace(net.minecraft.world.entity.LivingEntity e, long seed) {
        if (!(e.level() instanceof ServerLevel sl) || e.tickCount % 20 != 0) return;
        boolean shamble = !com.jams.relicforge.core.infected.BloomPace.sprints(seed, com.jams.relicforge.horde.HordeService.night(sl));
        net.minecraft.world.entity.ai.attributes.AttributeInstance a = e.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a == null || (a.getModifier(SHAMBLE_ID) != null) == shamble) return;
        a.removeModifier(SHAMBLE_ID);
        if (shamble) a.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(SHAMBLE_ID, "Bloom shamble",
                com.jams.relicforge.core.infected.BloomPace.SHAMBLE - 1, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** Whether it was running last tick (client): it keeps running till it has slowed well down. */
    private boolean running;

    /**
     * A shambler always shambles; a sprinter runs once it gets going (its feet let go and its legs swing through) and
     * shambles otherwise. (Jams 2026-12-16: the old stutter and offbeat gaits read as hopping.)
     */
    @Override
    protected String footGait(String genomeGait, double speed) {
        net.minecraft.world.entity.ai.attributes.AttributeInstance a = getAttribute(Attributes.MOVEMENT_SPEED);
        boolean shambler = a != null && a.getModifier(SHAMBLE_ID) != null;
        running = !shambler && speed > (running ? 0.08 : 0.11);
        return running ? "sprint" : genomeGait;
    }

    /** What it is: from its body's seed. */
    public BloomKind kind() {
        BodyGenome g = genome();
        return BloomKind.of(g == null ? 0 : g.seed());
    }

    public long bodySeed() {
        BodyGenome g = genome();
        return g == null ? 0 : g.seed();
    }

    /** In a city it grows what the spot grows; anywhere else (a spawn egg, a command) any kind at all. */
    @Override
    protected BodyGenome rollBody(BodyPool pool, long seed) {
        long stamped = level() instanceof ServerLevel sl && CityBiomes.city(sl, blockPosition())
                ? BloomSites.stamp(sl, blockPosition(), seed) : anyKind(seed).stamp(seed);
        return BloomBodies.genome(stamped);
    }

    /** Any kind at all, from a seed (outside a city: an egg, a command, the horde test yard). */
    public static BloomKind anyKind(long seed) {
        BloomStrain[] all = BloomStrain.values();
        return new BloomKind(all[(int) Math.floorMod(seed, (long) all.length)], 1 + (int) Math.floorMod(seed >>> 8, 3L),
                (int) ((seed >>> 16) & 1));
    }

    @Override
    protected void applyStats(BodyStats ignored) {
        BloomStats s = BloomStats.of(kind());
        base(Attributes.MAX_HEALTH, s.health());
        base(Attributes.MOVEMENT_SPEED, s.speed());
        base(Attributes.ATTACK_DAMAGE, s.attack());
        base(Attributes.ARMOR, s.armor());
        base(Attributes.KNOCKBACK_RESISTANCE, s.knockbackResistance());
        base(Attributes.FOLLOW_RANGE, s.follow());
    }

    /** No relics: what it can do grows on it. */
    @Override
    protected void arm(ServerLevel level, RandomSource random) {
        RelicBearer.get(this).ifPresent(b -> {
            b.clear();
            b.markRolled();
        });
    }

    // --- growths that break off (core.infected.BloomGrowths) --------------------------------------------------------

    /** Damage each growth has taken, by part id (not saved: a growth half shot through heals over by the next load). */
    private final java.util.Map<String, Float> growthWear = new java.util.HashMap<>();
    @javax.annotation.Nullable
    private java.util.List<com.jams.relicforge.core.infected.BloomGrowths.Box> growthBoxes;
    @javax.annotation.Nullable
    private BodyGenome boxesFor;

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        boolean hit = super.hurt(source, amount);
        if (hit && amount > 0 && level() instanceof ServerLevel sl) wearGrowth(sl, source, amount);
        return hit;
    }

    /** Lays a blow on the growth it lands in, and breaks the growth off once it has taken its share. */
    private void wearGrowth(ServerLevel level, net.minecraft.world.damagesource.DamageSource source, float amount) {
        BodyGenome g = genome();
        if (g == null || g.growths().isEmpty()) return;
        net.minecraft.world.phys.Vec3 from, dir;
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();
        if (direct instanceof net.minecraft.world.entity.projectile.Projectile pr) {
            dir = pr.getDeltaMovement().lengthSqr() > 1e-6 ? pr.getDeltaMovement().normalize() : position().add(0, getBbHeight() / 2, 0).subtract(pr.position()).normalize();
            from = pr.position().subtract(dir.scale(2));
        } else if (direct instanceof net.minecraft.world.entity.LivingEntity attacker) {
            from = attacker.getEyePosition();
            dir = attacker.getLookAngle();
        } else {
            return;
        }
        if (boxesFor != g) {
            var body = body();
            growthBoxes = body == null ? null : com.jams.relicforge.core.infected.BloomGrowths.boxes(g, body);
            boxesFor = g;
        }
        if (growthBoxes == null || growthBoxes.isEmpty()) return;
        com.jams.relicforge.core.facsimile.BodyFrame frame = new com.jams.relicforge.core.facsimile.BodyFrame(getX(), getY(), getZ(), yBodyRot, g.scale());
        double[] o = frame.toBody(from.x, from.y, from.z);
        double[] e = frame.toBody(from.x + dir.x, from.y + dir.y, from.z + dir.z);
        double[] d = {e[0] - o[0], e[1] - o[1], e[2] - o[2]};
        double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (len < 1e-6) return;
        for (int k = 0; k < 3; k++) d[k] /= len;
        var box = com.jams.relicforge.core.infected.BloomGrowths.struck(growthBoxes, o, d, 8 * 16 / g.scale());
        if (box == null) return;
        String part = g.growths().get(box.growth()).part();
        float worn = growthWear.merge(part, amount, Float::sum);
        if (worn < com.jams.relicforge.core.infected.BloomGrowths.health(box, getMaxHealth())) return;
        growthWear.remove(part);
        setBody(com.jams.relicforge.core.infected.BloomGrowths.without(g, box.growth()));
        double[] mid = frame.toWorld((box.min()[0] + box.max()[0]) / 2, (box.min()[1] + box.max()[1]) / 2, (box.min()[2] + box.max()[2]) / 2);
        net.minecraft.world.level.block.state.BlockState crumb = (kind().biome() == 1
                ? net.minecraft.world.level.block.Blocks.MUSHROOM_STEM : net.minecraft.world.level.block.Blocks.BROWN_MUSHROOM_BLOCK).defaultBlockState();
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, crumb),
                mid[0], mid[1], mid[2], 24, 0.2, 0.2, 0.2, 0.15);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPORE_BLOSSOM_AIR, mid[0], mid[1], mid[2], 12, 0.3, 0.3, 0.3, 0.02);
        level.playSound(null, mid[0], mid[1], mid[2], net.minecraft.sounds.SoundEvents.SHROOMLIGHT_BREAK, getSoundSource(), 1f, 0.7f + random.nextFloat() * 0.2f);
    }

    // --- its voice (outbreak thread G, bloom.dress.BloomVoices) ------------------------------------------------------

    @Override
    public void playAmbientSound() {
        com.jams.relicforge.bloom.dress.BloomVoices.say(this, "idle");
    }

    @Override
    protected void playHurtSound(net.minecraft.world.damagesource.DamageSource source) {
        com.jams.relicforge.bloom.dress.BloomVoices.say(this, "hurt");
    }

    @Override
    protected void playDeathVoice() {
        com.jams.relicforge.bloom.dress.BloomVoices.say(this, "death");
    }

    @Override
    public void setTarget(@javax.annotation.Nullable net.minecraft.world.entity.LivingEntity target) {
        net.minecraft.world.entity.LivingEntity before = getTarget();
        super.setTarget(target);
        if (target != null && before == null && getTarget() == target && level() instanceof ServerLevel)
            com.jams.relicforge.bloom.dress.BloomVoices.spotted(this);
    }

    @Override
    public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit) com.jams.relicforge.bloom.dress.BloomVoices.say(this, "attack");
        return hit;
    }

    /** "Rooted Ward", "Fruiting Blind". */
    @Override
    protected Component getTypeName() {
        BloomKind k = kind();
        return Component.translatable("entity.relicforge.bloomed.named",
                Component.translatable("entity.relicforge.bloomed.stage." + k.stage()),
                Component.translatable("entity.relicforge.bloomed." + k.strain().name().toLowerCase(Locale.ROOT)));
    }
}
