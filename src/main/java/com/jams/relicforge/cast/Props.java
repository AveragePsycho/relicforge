package com.jams.relicforge.cast;

import com.jams.relicforge.RelicForge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * Small 3D things a power sets down in the world (the cornerstones 24-30: a Prism's crystals, a Seal's talisman laid as
 * a trap, a Flash Mark's blade stuck in a wall): vanilla block and item display entities, which every client draws as
 * a real model with no code of ours. They are only ever the look of something the server keeps itself, so they are
 * never wanted after a restart: each carries {@link #TAG}, and one loaded back from disk is turned away.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Props {
    private Props() {}

    /** On every prop; a prop with it that comes back from a save is dropped. */
    public static final String TAG = "relicforge_prop";

    /**
     * A block drawn at {@code at} (its model's lower corner moved so the block sits centred on the point), scaled and
     * turned.
     *
     * @param glow full brightness whatever the light around it
     */
    @Nullable
    public static Display.BlockDisplay block(ServerLevel level, Vec3 at, BlockState state, float scale, Quaternionf turn, boolean glow) {
        CompoundTag t = base("minecraft:block_display", glow);
        t.put("block_state", NbtUtils.writeBlockState(state));
        // The model's corner is at the origin: centre it on the point before scaling and turning it.
        t.put(Display.TAG_TRANSFORMATION, transform(new Vector3f(-0.5f, -0.5f, -0.5f).rotate(turn).mul(scale), turn, scale));
        return spawn(level, t, at) instanceof Display.BlockDisplay d ? d : null;
    }

    /**
     * Strange side (RM1 Redact): a block stretched to a {@code sx} by {@code sy} by {@code sz} box standing on {@code at}
     * (centred across, its floor {@code lift} blocks under the point: a rider's seat is above its mount's feet).
     */
    @Nullable
    public static Display.BlockDisplay box(ServerLevel level, Vec3 at, BlockState state, float sx, float sy, float sz, float lift) {
        CompoundTag t = base("minecraft:block_display", false);
        t.put("block_state", NbtUtils.writeBlockState(state));
        CompoundTag f = new CompoundTag();
        f.put("translation", floats(-sx / 2, -lift, -sz / 2));
        f.put("left_rotation", floats(0, 0, 0, 1));
        f.put("scale", floats(sx, sy, sz));
        f.put("right_rotation", floats(0, 0, 0, 1));
        t.put(Display.TAG_TRANSFORMATION, f);
        return spawn(level, t, at) instanceof Display.BlockDisplay d ? d : null;
    }

    /**
     * Withheld Index S3 (Pipework): a block stretched into a square bar {@code thick} across from {@code from} to
     * {@code to} (a laid pipe), its axis on the line between them.
     */
    @Nullable
    public static Display.BlockDisplay beam(ServerLevel level, Vec3 from, Vec3 to, BlockState state, float thick) {
        Vec3 d = to.subtract(from);
        float len = (float) d.length();
        if (len < 1.0e-3) return null;
        Quaternionf turn = new Quaternionf().rotationTo(0, 0, 1, (float) (d.x / len), (float) (d.y / len), (float) (d.z / len));
        Vector3f shift = new Vector3f(-thick / 2, -thick / 2, 0).rotate(turn);
        CompoundTag t = base("minecraft:block_display", false);
        t.put("block_state", NbtUtils.writeBlockState(state));
        CompoundTag f = new CompoundTag();
        f.put("translation", floats(shift.x, shift.y, shift.z));
        f.put("left_rotation", floats(turn.x, turn.y, turn.z, turn.w));
        f.put("scale", floats(thick, thick, len));
        f.put("right_rotation", floats(0, 0, 0, 1));
        t.put(Display.TAG_TRANSFORMATION, f);
        return spawn(level, t, from) instanceof Display.BlockDisplay b ? b : null;
    }

    /** An item drawn at {@code at} as it is in a hand frame ("fixed"), scaled and turned. */
    @Nullable
    public static Display.ItemDisplay item(ServerLevel level, Vec3 at, ItemStack stack, float scale, Quaternionf turn, boolean glow) {
        CompoundTag t = base("minecraft:item_display", glow);
        t.put("item", stack.copyWithCount(1).save(new CompoundTag()));
        t.putString("item_display", "fixed");
        t.put(Display.TAG_TRANSFORMATION, transform(new Vector3f(), turn, scale));
        return spawn(level, t, at) instanceof Display.ItemDisplay d ? d : null;
    }

    /** A line of text drawn at {@code at}, always facing the viewer, without a backing (a sleeper's "z"). */
    @Nullable
    public static Display.TextDisplay text(ServerLevel level, Vec3 at, net.minecraft.network.chat.Component text, float scale, boolean glow) {
        CompoundTag t = base("minecraft:text_display", glow);
        t.putString("text", net.minecraft.network.chat.Component.Serializer.toJson(text));
        t.putString("billboard", "center");
        t.putInt("background", 0);
        t.put(Display.TAG_TRANSFORMATION, transform(new Vector3f(), new Quaternionf(), scale));
        return spawn(level, t, at) instanceof Display.TextDisplay d ? d : null;
    }

    /**
     * Strange side (SB1): an unseen box {@code w} wide and {@code h} tall standing on {@code at} that players can hit
     * or use (an interaction entity, swinging their arm at it), carrying the extra {@code tags}. Dropped from saves like
     * any prop.
     */
    @Nullable
    public static net.minecraft.world.entity.Interaction hitbox(ServerLevel level, Vec3 at, float w, float h, String... tags) {
        CompoundTag t = new CompoundTag();
        t.putString("id", "minecraft:interaction");
        ListTag l = new ListTag();
        l.add(StringTag.valueOf(TAG));
        for (String s : tags) l.add(StringTag.valueOf(s));
        t.put("Tags", l);
        t.putFloat("width", w);
        t.putFloat("height", h);
        t.putBoolean("response", true);
        return spawn(level, t, at) instanceof net.minecraft.world.entity.Interaction i ? i : null;
    }

    /**
     * Turns a prop to {@code turn} at {@code scale}, eased over {@code ticks} on every client (a crystal slowly spinning).
     * Block props keep themselves centred as they turn.
     */
    public static void turn(Display d, Quaternionf turn, float scale, int ticks) {
        CompoundTag t = d.saveWithoutId(new CompoundTag());
        Vector3f offset = d instanceof Display.BlockDisplay ? new Vector3f(-0.5f, -0.5f, -0.5f).rotate(turn).mul(scale) : new Vector3f();
        t.put(Display.TAG_TRANSFORMATION, transform(offset, turn, scale));
        t.putInt(Display.TAG_INTERPOLATION_DURATION, Math.max(0, ticks));
        t.putInt(Display.TAG_START_INTERPOLATION, 0);
        d.load(t);
    }

    /** Moves a prop to {@code at}. */
    public static void move(Entity prop, Vec3 at) {
        prop.moveTo(at.x, at.y, at.z, prop.getYRot(), prop.getXRot());
    }

    public static void remove(@Nullable Entity prop) {
        if (prop != null && !prop.isRemoved()) prop.discard();
    }

    private static CompoundTag base(String id, boolean glow) {
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        ListTag tags = new ListTag();
        tags.add(StringTag.valueOf(TAG));
        t.put("Tags", tags);
        if (glow) {
            CompoundTag b = new CompoundTag();
            b.putInt("sky", 15);
            b.putInt("block", 15);
            t.put(Display.TAG_BRIGHTNESS, b);
        }
        t.putFloat(Display.TAG_VIEW_RANGE, 1.5f);
        return t;
    }

    private static CompoundTag transform(Vector3f translation, Quaternionf turn, float scale) {
        CompoundTag t = new CompoundTag();
        t.put("translation", floats(translation.x, translation.y, translation.z));
        t.put("left_rotation", floats(turn.x, turn.y, turn.z, turn.w));
        t.put("scale", floats(scale, scale, scale));
        t.put("right_rotation", floats(0, 0, 0, 1));
        return t;
    }

    private static ListTag floats(float... v) {
        ListTag l = new ListTag();
        for (float f : v) l.add(FloatTag.valueOf(f));
        return l;
    }

    @Nullable
    private static Entity spawn(ServerLevel level, CompoundTag t, Vec3 at) {
        Entity e = EntityType.loadEntityRecursive(t, level, en -> {
            en.moveTo(at.x, at.y, at.z, 0, 0);
            return en;
        });
        if (e == null || !level.addFreshEntity(e)) return null;
        return e;
    }

    /** A prop is the look of something only the running server knows: one coming back from a save has nothing behind it. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && (event.getEntity() instanceof Display || event.getEntity() instanceof net.minecraft.world.entity.Interaction) && event.getEntity().getTags().contains(TAG)) event.setCanceled(true);
    }
}
