package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.RevealPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/**
 * What a reveal (rf225, effect.Illusions) lets the local player see through walls, and until when. Creatures and
 * blocks are kept apart, so a relic can show both at once; client.SenseRenderer draws them beside ore and life
 * sense, in the same look. Marks (what "marked" names: entity ids) are single creatures a power has fixed on, a
 * survey's quarry or the mobs hunting you, sensed by this player alone rather than glowing for everyone.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientReveal {
    private ClientReveal() {}

    /** Creatures seen: "creatures", "monsters" or "players", tinted towards the relic's {@code color}. */
    public record Sight(String what, double radius, long until, int color) {
        public boolean sees(LivingEntity e) {
            return switch (what) {
                case "monsters" -> e instanceof Enemy;
                case "players" -> e instanceof Player;
                default -> true;
            };
        }
    }

    /** Blocks seen: ores (in their own colours) or the blocks listed (in the relic's). */
    public record Scan(boolean ores, Set<Block> blocks, double radius, long until, int color) {
        public boolean matches(BlockState s) {
            return ores ? s.is(Tags.Blocks.ORES) : blocks.contains(s.getBlock());
        }
    }

    /** Single creatures marked (entity id), until when, and the tint they're sensed in (0: none). */
    public record Mark(long until, int color) {}

    private static final java.util.Map<Integer, Mark> MARKS = new java.util.HashMap<>();

    @Nullable private static Sight sight;
    @Nullable private static Scan scan;
    private static boolean rescan;

    public static void apply(RevealPacket msg) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long until = level.getGameTime() + msg.ticks();
        if (msg.what().equals("marked")) {
            for (String id : msg.blocks()) {
                try {
                    MARKS.merge(Integer.parseInt(id), new Mark(until, msg.color()), (a, b) -> b.until() >= a.until() ? b : a);
                } catch (NumberFormatException ignored) {
                }
            }
        } else if (msg.what().equals("ores") || msg.what().equals("blocks")) {
            scan = new Scan(msg.what().equals("ores"), resolve(msg), msg.radius(), until, msg.color());
            rescan = true;
        } else {
            sight = new Sight(msg.what(), msg.radius(), until, msg.color());
        }
    }

    private static Set<Block> resolve(RevealPacket msg) {
        Set<Block> out = new HashSet<>();
        var tags = ForgeRegistries.BLOCKS.tags();
        for (String w : msg.blocks()) {
            ResourceLocation id = ResourceLocation.tryParse(w.startsWith("#") ? w.substring(1) : w);
            if (id == null) continue;
            if (w.startsWith("#")) {
                if (tags != null) tags.getTag(BlockTags.create(id)).forEach(out::add);
            } else {
                Block b = ForgeRegistries.BLOCKS.getValue(id);
                if (b != null && b != Blocks.AIR) out.add(b);
            }
        }
        return out;
    }

    private static long now() {
        var level = Minecraft.getInstance().level;
        return level == null ? Long.MAX_VALUE : level.getGameTime();
    }

    /** The creatures being revealed now, or null. */
    @Nullable
    public static Sight sight() {
        if (sight != null && sight.until() <= now()) sight = null;
        return sight;
    }

    /** The blocks being revealed now, or null. */
    @Nullable
    public static Scan scan() {
        if (scan != null && scan.until() <= now()) scan = null;
        return scan;
    }

    /** The creatures marked just now, by entity id (live: don't keep it). */
    public static java.util.Map<Integer, Mark> marks() {
        if (!MARKS.isEmpty()) {
            long now = now();
            MARKS.values().removeIf(m -> m.until() <= now);
        }
        return MARKS;
    }

    /** Whether a new scan began since last asked: it's looked for at once rather than at the next half second. */
    public static boolean takeRescan() {
        boolean r = rescan;
        rescan = false;
        return r;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        sight = null;
        scan = null;
        MARKS.clear();
    }
}
