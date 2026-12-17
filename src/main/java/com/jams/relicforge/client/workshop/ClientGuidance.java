package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.client.living.ClientLiving;
import com.jams.relicforge.core.visual.StationMove;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.registry.ModSounds;
import com.jams.relicforge.workshop.Stations;
import com.jams.relicforge.workshop.WorkpieceNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * Workshop guidance T2 and T7 (Jams 2026-12-17), all client side, heard and seen by this player alone.
 * <ul>
 *   <li><b>The next station answers.</b> While the player holds a workpiece, the nearest station (within 12 blocks) that
 *   its next stage wants gives its own small tell every few seconds: the anvil a faint ring and a glance of its head, the
 *   trough a hiss and ripple, the mill a turn of its wheel, the font's flames lean, the bench a puff of chalk. A cold cast
 *   due at the anvil or the trough is answered by the anvil, which heats it. Using the piece on the wrong station makes the
 *   right one answer at once (the server gives the thunk).</li>
 *   <li><b>A station shows when it's ready.</b> A station core near the player that isn't built to level 1 sits dead: now
 *   and then a dull knock and a breath of ash, its moving part loose. When its build reaches level 1 it settles with a
 *   ringing set and a ring of sparks; each later level answers with a smaller chime.</li>
 * </ul>
 * Nothing is sent or saved; every client works it out from the blocks it can see.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientGuidance {
    private ClientGuidance() {}

    static final int REACH = 12, EVERY = 60, LOOK_EVERY = 40;

    /** Station cores near the player, by position, as last scanned. */
    private static final Map<Long, Station> NEAR = new HashMap<>();
    /** Each near core's level when last read, for the settle moments. */
    private static final Map<Long, Integer> LEVELS = new HashMap<>();
    private static ClientLevel owner;
    private static int tick;
    private static Stage lastNext;

    /** The station a block is, by its id (the Casting Forge is relic_forge), or null. */
    static Station station(BlockState s) {
        var id = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        if (id == null || !id.getNamespace().equals(RelicForge.MODID)) return null;
        for (Station st : Station.values()) if (st.id().equals(id.getPath())) return st;
        return null;
    }

    /** The station that wants the piece now: the anvil for a cold cast due at the hammer or the trough. */
    static Station wanted(ItemStack stack, long now) {
        WorkState w = WorkpieceNbt.read(stack);
        Stage next = w.next();
        if (next == null) return null;
        boolean cold = WorkpieceNbt.heat(stack, now) < WorkpieceNbt.WORKABLE;
        if (cold && w.cast() && (next == Stage.SHAPE || next == Stage.QUENCH)) return Station.FORGE_ANVIL;
        if (cold && !w.cast() && !w.relicCast() && !w.sundryCast() && next.needsHeat()) return Station.BELLOWS_FURNACE;
        return Station.next(w, next);
    }

    static ItemStack held(Player p) {
        if (WorkpieceNbt.is(p.getMainHandItem())) return p.getMainHandItem();
        if (WorkpieceNbt.is(p.getOffhandItem())) return p.getOffhandItem();
        return ItemStack.EMPTY;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Player p = mc.player;
        if (level == null || p == null || mc.isPaused()) return;
        if (owner != level) {
            NEAR.clear();
            LEVELS.clear();
            owner = level;
            lastNext = null;
        }
        tick++;
        if (tick % LOOK_EVERY == 0) scan(level, p.blockPosition());
        ItemStack stack = held(p);
        if (stack.isEmpty()) {
            lastNext = null;
        } else {
            Stage next = WorkpieceNbt.read(stack).next();
            // A stage just done: the next station answers soon after, then every few seconds.
            boolean moved = next != lastNext;
            lastNext = next;
            if (moved && next != null) tick = EVERY - 25;
            else if (tick % EVERY == 0 && mc.screen == null) answer(level, p, wanted(stack, level.getGameTime()));
        }
        if (tick % LOOK_EVERY == LOOK_EVERY / 2) settle(level, p);
    }

    /** Using a workpiece on a station that isn't the one it wants: the wanted one answers now. */
    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide() || !(event.getLevel() instanceof ClientLevel level)) return;
        ItemStack stack = event.getItemStack();
        if (!WorkpieceNbt.is(stack)) return;
        Station clicked = station(level.getBlockState(event.getPos()));
        if (clicked == null) return;
        Station want = wanted(stack, level.getGameTime());
        if (want == null || want == clicked) return;
        if (want == Station.FORGE_ANVIL && clicked == Station.BELLOWS_FURNACE) return; // the furnace reheats too
        answer(level, event.getEntity(), want);
    }

    private static void scan(ClientLevel level, BlockPos c) {
        NEAR.clear();
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int dx = -REACH; dx <= REACH; dx++) for (int dy = -6; dy <= 6; dy++) for (int dz = -REACH; dz <= REACH; dz++) {
            q.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
            Station st = station(level.getBlockState(q));
            if (st != null) NEAR.put(q.asLong(), st);
        }
        LEVELS.keySet().retainAll(NEAR.keySet());
    }

    /** The nearest {@code want} gives its tell. */
    private static void answer(ClientLevel level, Player p, Station want) {
        if (want == null) return;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (var e : NEAR.entrySet()) {
            if (e.getValue() != want) continue;
            BlockPos at = BlockPos.of(e.getKey());
            double d = at.distSqr(p.blockPosition());
            if (d < bestD) {
                bestD = d;
                best = at;
            }
        }
        if (best == null) return; // nothing answers: the Traveller shows it as a ghost
        tell(level, best, want, p.getEyePosition());
    }

    /** One station's tell at {@code pos}, leaning toward {@code toward}. */
    static void tell(ClientLevel level, BlockPos pos, Station st, Vec3 toward) {
        Vec3 c = Vec3.atCenterOf(pos);
        Vec3 top = c.add(0, 0.55, 0);
        String sound;
        float vol = 0.35f, pitch = 1.4f;
        StationMove move = null;
        ParticleOptions puff = null;
        int count = 4;
        switch (st) {
            case FORGE_ANVIL -> {
                sound = "ring";
                move = StationMove.STRIKE_MISS;
                puff = ParticleTypes.SMALL_FLAME;
                pitch = 1.8f;
            }
            case QUENCH_TROUGH -> {
                sound = "hiss";
                puff = ParticleTypes.SPLASH;
                count = 10;
                vol = 0.3f;
            }
            case GRINDSTONE_MILL -> {
                sound = "grind";
                move = StationMove.GRIND;
                vol = 0.25f;
            }
            case BALANCE_BEAM -> {
                sound = "file";
                move = StationMove.FILE;
            }
            case ARMOURERS_STAND -> {
                sound = "strike_light";
                puff = ParticleTypes.CRIT;
            }
            case SOUL_FONT -> {
                sound = "soul";
                puff = ParticleTypes.SOUL_FIRE_FLAME;
                vol = 0.3f;
                pitch = 1.2f;
            }
            case INLAY_BENCH -> {
                sound = "thread";
                puff = ParticleTypes.WHITE_ASH;
                count = 8;
            }
            case RESONANCE_ALTAR -> {
                sound = "chime";
                move = StationMove.RING;
            }
            case JEWELLERS_BENCH -> {
                sound = "facet";
                move = StationMove.FACET;
            }
            case BELLOWS_FURNACE, HEARTH -> {
                sound = "flare";
                puff = ParticleTypes.FLAME;
                move = StationMove.PUMP;
            }
            default -> {
                sound = "set";
                puff = ParticleTypes.CRIT;
            }
        }
        SoundEvent ev = ModSounds.forge(sound);
        level.playLocalSound(c.x, c.y, c.z, ev, SoundSource.BLOCKS, vol, pitch, false);
        if (move != null) ClientLiving.cue(move, c);
        if (puff != null) {
            // The puff leans a little toward whoever carries the piece (the font's flames most of all).
            Vec3 lean = toward.subtract(top).normalize().scale(st == Station.SOUL_FONT ? 0.03 : 0.01);
            for (int i = 0; i < count; i++) {
                double ox = (level.random.nextDouble() - 0.5) * 0.6, oz = (level.random.nextDouble() - 0.5) * 0.6;
                level.addParticle(puff, top.x + ox, top.y, top.z + oz, lean.x, 0.02 + lean.y * 0.3, lean.z);
            }
        }
    }

    /** T7: dead stations knock now and then; a build reaching a level settles. */
    private static void settle(ClientLevel level, Player p) {
        for (var e : NEAR.entrySet()) {
            Station st = e.getValue();
            if (st.stage == null && st != Station.HEARTH) continue; // fitter's and wire benches have no level of their own
            BlockPos pos = BlockPos.of(e.getKey());
            if (pos.distSqr(p.blockPosition()) > 16 * 16) continue;
            int lvl;
            try {
                lvl = Stations.level(level, pos);
            } catch (RuntimeException ex) {
                continue;
            }
            Integer was = LEVELS.put(e.getKey(), lvl);
            Vec3 c = Vec3.atCenterOf(pos);
            if (was != null && lvl > was) {
                boolean first = was == 0;
                level.playLocalSound(c.x, c.y, c.z, ModSounds.forge(first ? "ring_true" : "chime"), SoundSource.BLOCKS,
                        first ? 0.6f : 0.35f, first ? 1.0f : 1.3f + 0.1f * lvl, false);
                if (first) level.playLocalSound(c.x, c.y, c.z, ModSounds.forge("set"), SoundSource.BLOCKS, 0.5f, 0.9f, false);
                int n = first ? 16 : 6;
                for (int i = 0; i < n; i++) {
                    double a = Math.PI * 2 * i / n;
                    level.addParticle(ParticleTypes.ELECTRIC_SPARK, c.x + Math.cos(a) * 0.7, c.y + 0.5, c.z + Math.sin(a) * 0.7, 0, 0.03, 0);
                }
            } else if (lvl == 0 && level.random.nextInt(3) == 0) {
                // Dead: loose and cold, a dull knock and a breath of ash.
                level.playLocalSound(c.x, c.y, c.z, ModSounds.forge("strike_light"), SoundSource.BLOCKS, 0.12f, 0.5f, false);
                ClientLiving.cue(StationMove.STRIKE_MISS, c);
                for (int i = 0; i < 3; i++) {
                    level.addParticle(ParticleTypes.ASH, c.x + (level.random.nextDouble() - 0.5) * 0.8, c.y + 0.4,
                            c.z + (level.random.nextDouble() - 0.5) * 0.8, 0, 0.01, 0);
                }
            }
        }
    }
}
