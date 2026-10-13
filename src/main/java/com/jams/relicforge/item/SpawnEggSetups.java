package com.jams.relicforge.item;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.works.Tender;
import com.jams.relicforge.entity.BlightConstruct;
import com.jams.relicforge.entity.BlightHegemon;
import com.jams.relicforge.entity.BlightSentry;
import com.jams.relicforge.entity.BlightSovereign;
import com.jams.relicforge.entity.BlightTender;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * What each {@link SetupSpawnEggItem} makes (polish package 18), built as the mod's own spawns and the
 * {@code /relicforge} debug commands build them: Blight creatures at a middling strain in the place's aspect and
 * belonging to no Hive, a Hegemon from a random genome at the lowest strain, a Doppelganger of whoever used the egg.
 */
public final class SpawnEggSetups {
    private SpawnEggSetups() {}

    /** The strain egg-made Blight creatures come at: deep enough to show their mutations, short of hollowed. */
    static final int STRAIN = 20;
    /** How long an egg's Doppelganger stands before it fades, in ticks. */
    static final int DOUBLE_TICKS = 60 * 20;

    private static Aspect aspect(ServerLevel level, Vec3 at) {
        return Aspect.of(level.dimension().location().toString(), at.y, level.isWaterAt(BlockPos.containing(at)));
    }

    private static float yaw(ServerLevel level) {
        return level.getRandom().nextFloat() * 360;
    }

    @Nullable
    private static <T extends Mob> T add(ServerLevel level, T mob) {
        return level.addFreshEntity(mob) ? mob : null;
    }

    @Nullable
    public static Entity tender(ServerLevel level, Vec3 at, @Nullable Player user) {
        BlightTender t = ModEntities.BLIGHT_TENDER.get().create(level);
        if (t == null) return null;
        Aspect a = aspect(level, at);
        t.moveTo(at.x, at.y, at.z, yaw(level), 0);
        t.setup(Tender.Kind.LANCET, 6, a.colour, 0, Direction.UP);
        com.jams.relicforge.blight.Blight.sovereign(t, STRAIN, a, 0);
        return add(level, t);
    }

    @Nullable
    public static Entity construct(ServerLevel level, Vec3 at, @Nullable Player user) {
        BlightConstruct c = ModEntities.BLIGHT_CONSTRUCT.get().create(level);
        if (c == null) return null;
        Aspect a = aspect(level, at);
        c.moveTo(at.x, at.y, at.z, yaw(level), 0);
        c.setup(Tender.ASSEMBLY, 4, a.colour, 0, STRAIN);
        com.jams.relicforge.blight.Blight.sovereign(c, STRAIN, a, 0);
        return add(level, c);
    }

    @Nullable
    public static Entity sentry(ServerLevel level, Vec3 at, @Nullable Player user) {
        BlightSentry s = ModEntities.BLIGHT_SENTRY.get().create(level);
        if (s == null) return null;
        s.moveTo(at.x, at.y + 0.7, at.z, yaw(level), 0);
        s.setup(0, BlockPos.containing(at), aspect(level, at).colour, STRAIN);
        return add(level, s);
    }

    @Nullable
    public static Entity annexConstruct(ServerLevel level, Vec3 at, @Nullable Player user) {
        return com.jams.relicforge.entity.AnnexConstruct.make(level, BlockPos.containing(at), level.getRandom().nextInt(1 << 30), 2 * Hegemon.MIN_STRAIN);
    }

    @Nullable
    public static Entity hegemon(ServerLevel level, Vec3 at, @Nullable Player user) {
        BlightHegemon h = ModEntities.BLIGHT_HEGEMON.get().create(level);
        if (h == null) return null;
        var genome = HegemonGen.generate(level.getRandom().nextLong(), Hegemon.MIN_STRAIN, aspect(level, at), null);
        h.moveTo(at.x, at.y, at.z, yaw(level), 0);
        h.setup(genome, 0, BlockPos.containing(at), 48);
        return add(level, h);
    }

    @Nullable
    public static Entity sovereign(ServerLevel level, Vec3 at, @Nullable Player user) {
        BlightSovereign s = ModEntities.BLIGHT_SOVEREIGN.get().create(level);
        if (s == null) return null;
        s.moveTo(at.x, at.y, at.z, yaw(level), 0);
        s.setup("minecraft:zombie", STRAIN, aspect(level, at), 0, BlockPos.containing(at), 28, List.of(), List.of());
        if (add(level, s) == null) return null;
        s.awaken();
        return s;
    }

    @Nullable
    public static Entity bargainer(ServerLevel level, Vec3 at, @Nullable Player user) {
        return com.jams.relicforge.blight.Bargainers.place(level, BlockPos.containing(at));
    }

    /** A double of the user, in their gear, for a minute; none from a dispenser (it has no one to copy). */
    @Nullable
    public static Entity doppelganger(ServerLevel level, Vec3 at, @Nullable Player user) {
        if (user == null) return null;
        Doppelganger d = ModEntities.DOPPELGANGER.get().create(level);
        if (d == null) return null;
        d.moveTo(at.x, at.y, at.z, user.getYRot() + 180, 0);
        d.setYHeadRot(user.getYRot() + 180);
        d.bind(user, DOUBLE_TICKS, 0.5);
        for (EquipmentSlot slot : EquipmentSlot.values()) d.setItemSlot(slot, user.getItemBySlot(slot).copy());
        double health = Math.max(6, user.getMaxHealth() * 0.5);
        var hp = d.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(health);
        d.setHealth((float) health);
        d.setCustomName(user.getDisplayName());
        return add(level, d);
    }
}
