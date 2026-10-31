package com.jams.relicforge.secret;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistStageEvent;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.blight.annex.Breaches;
import com.jams.relicforge.blight.block.BlightSpecimenBlockEntity;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.secret.DeepRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.dome.Pillar;
import com.jams.relicforge.item.TornPageItem;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;

/**
 * The deep layer in game (secrets step 10, {@link DeepRules}): the Sky Hatch, the Breach word, the Archivist's name, a
 * canon recipe and the author. Each is answered on the same House Script panel as the lifts, at a place that already
 * exists; each gives something the world keeps. Nothing says any of it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DeepSeals {
    private DeepSeals() {}

    /** Persistent data: a readied canon forging (seal id and the roll it was struck in); the hatch's way back down. */
    static final String CANON = "relicforge_canon", CANON_ROLL = "relicforge_canon_roll", HATCH_BACK = "relicforge_hatch_back";
    /** How far from the way back down the roof still leads there. */
    static final int BACK_NEAR = 64;

    /** Panels opened on something held (a journal page), by player: where it was opened. */
    private static final Map<UUID, BlockPos> HELD = new HashMap<>();

    // --- where ---------------------------------------------------------------------------------------

    /** The deep site a block is, or null. */
    @Nullable
    static SealRules.Site site(Level level, BlockPos pos, BlockState s) {
        if (s.is(ModBlocks.FORGE_ANVIL.get())) return SealRules.Site.ANVIL;
        if (s.is(ModBlocks.BREACH_GATE.get()) && !level.dimension().equals(Breaches.ANNEX)) return SealRules.Site.BREACH_GATE;
        if (s.is(ModBlocks.BLIGHT_SPECIMEN.get()) && level.dimension().equals(Breaches.ANNEX)) return SealRules.Site.INDEX;
        if (s.is(ModBlocks.PREMISES_WALL.get()) && level.dimension() == Level.OVERWORLD && Dome.wall()
                && DeepRules.hatch(Dome.column(pos.getX(), pos.getZ()), Dome.radius(), Pillar.OUT, Dome.THICK, pos.getY(), level.getMaxBuildHeight()))
            return SealRules.Site.HATCH;
        return null;
    }

    /** The held site {@code p} opened a panel for at {@code lower}, or null. */
    @Nullable
    static SealRules.Site held(ServerPlayer p, BlockPos lower) {
        return lower.equals(HELD.get(p.getUUID())) ? SealRules.Site.JOURNAL : null;
    }

    /** Whether the world rolled a seal of {@code kind} and it's open. */
    static boolean rolledOpen(MinecraftServer server, SealKind kind) {
        Set<Integer> open = WorldSecrets.openSeals(server);
        for (SecretWeb.Seal s : WorldSecrets.web(server).seals) if (s.kind() == kind && open.contains(s.id())) return true;
        return false;
    }

    /**
     * Seals that count open without being answered: the Sky Hatch on a world with no wall, the Breach word on a world
     * that has already been to the Annex, the Archivist's name once Act 1 has come and gone.
     */
    static void passed(MinecraftServer server, SecretWeb w, Set<Integer> out) {
        for (SecretWeb.Seal s : w.seals) {
            boolean by = switch (s.kind()) {
                case SKY_HATCH -> !Dome.wall();
                case BREACH_WORD -> Breaches.of(server).everOpened();
                case ARCHIVIST_NAME -> !DeepRules.beforeActOne(ArchivistState.of(server).stage());
                default -> false;
            };
            if (by) out.add(s.id());
        }
    }

    // --- pressing ------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND || !p.getMainHandItem().isEmpty()) return;
        ServerLevel level = p.serverLevel();
        BlockPos pos = event.getPos();
        SealRules.Site site = site(level, pos, level.getBlockState(pos));
        if (site == null || site == SealRules.Site.BREACH_GATE) return;   // the gate asks from its own use
        boolean shut = Seals.shut(p.server, site);
        if (site == SealRules.Site.ANVIL && !p.isShiftKeyDown()) return;   // the anvil's own work comes first
        if (shut) Seals.panel(p, pos, site);
        else if (site == SealRules.Site.HATCH && rolledOpen(p.server, SealKind.SKY_HATCH) && Dome.wall()) hatch(p, pos);
        else return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** A bare hand on a shut Breach Gate with nothing to go back for: its frame's panel, while the word is uncut. */
    public static boolean gatePanel(ServerPlayer p, BlockPos pos) {
        if (!Seals.shut(p.server, SealRules.Site.BREACH_GATE)) return false;
        Seals.panel(p, pos, SealRules.Site.BREACH_GATE);
        return true;
    }

    /** Whether no key opens a gate: the world's word isn't cut. */
    public static boolean gateHeld(MinecraftServer server) {
        return !WorldSecrets.off(server) && Seals.shut(server, SealRules.Site.BREACH_GATE);
    }

    /** {@code p} crouched over a page of the Archivist's journal: its name's panel, before Act 1. */
    public static boolean journal(ServerPlayer p) {
        if (!DeepRules.beforeActOne(ArchivistState.of(p.server).stage()) || !Seals.shut(p.server, SealRules.Site.JOURNAL)) return false;
        BlockPos at = p.blockPosition();
        HELD.put(p.getUUID(), at);
        Seals.panel(p, at, SealRules.Site.JOURNAL);
        return true;
    }

    // --- the hatch -----------------------------------------------------------------------------------

    /** Up through the hatch onto the wall's top, or from the top back down where you came up. */
    static void hatch(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ());
        CompoundTag d = p.getPersistentData();
        if (p.getY() < top - 1) {
            d.putLong(HATCH_BACK, p.blockPosition().asLong());
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0f, 0.6f);
            p.teleportTo(p.getBlockX() + 0.5, top, p.getBlockZ() + 0.5);
            level.playSound(null, p.blockPosition(), SoundEvents.PHANTOM_FLAP, SoundSource.AMBIENT, 0.6f, 0.5f);
            return;
        }
        if (pos.getY() >= p.getY()) return;   // on the roof, only the roof underfoot leads down
        BlockPos back = d.contains(HATCH_BACK) ? BlockPos.of(d.getLong(HATCH_BACK)) : null;
        level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.6f);
        if (back != null && back.distManhattan(p.blockPosition()) <= BACK_NEAR + (top - back.getY())) {
            p.teleportTo(back.getX() + 0.5, back.getY(), back.getZ() + 0.5);
            d.remove(HATCH_BACK);
        } else {
            // Came up some other way: the long way down, gently.
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 40, 0, false, false, true));
        }
    }

    // --- opening ---------------------------------------------------------------------------------------

    /** A deep seal just gave way at {@code at}. */
    static void opened(MinecraftServer server, SecretWeb.Seal seal, ServerLevel level, BlockPos at, List<ServerPlayer> there) {
        Vec3 c = Vec3.atCenterOf(at);
        switch (seal.kind()) {
            case SKY_HATCH -> {
                level.playSound(null, at, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.2f, 0.4f);
                level.sendParticles(ParticleTypes.CLOUD, c.x, c.y, c.z, 20, 0.6, 0.2, 0.6, 0.02);
            }
            case BREACH_WORD -> {
                level.playSound(null, at, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 1.0f, 0.5f);
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y + 0.5, c.z, 40, 0.5, 0.1, 0.5, 0.02);
            }
            case ARCHIVIST_NAME -> level.playSound(null, at, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0f, 0.4f);
            case CANON_RECIPE -> {
                level.playSound(null, at, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.0f, 0.5f);
                level.sendParticles(ParticleTypes.ENCHANT, c.x, c.y + 0.6, c.z, 30, 0.4, 0.3, 0.4, 0.4);
            }
            case THE_AUTHOR -> author(level, at, there);
            default -> {
            }
        }
    }

    /** The author's case: whoever stood nearest wears it, and everyone there gets the last page, signed by them. */
    static void author(ServerLevel level, BlockPos at, List<ServerPlayer> there) {
        ServerPlayer nearest = null;
        double best = Double.MAX_VALUE;
        for (ServerPlayer o : there) {
            double d = o.distanceToSqr(Vec3.atCenterOf(at));
            if (d < best) {
                best = d;
                nearest = o;
            }
        }
        if (nearest == null) return;
        if (level.getBlockEntity(at) instanceof BlightSpecimenBlockEntity be) {
            List<ItemStack> armour = new ArrayList<>();
            for (ItemStack a : nearest.getInventory().armor) armour.add(a.copy());
            be.holdPlayer(nearest.getGameProfile().getName(), nearest.getUUID(), armour, Aspect.ANNEX.colour);
        }
        level.playSound(null, at, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.6f, 0.4f);
        level.playSound(null, at, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1.0f, 0.6f);
        String by = nearest.getGameProfile().getName();
        for (ServerPlayer o : there) {
            ItemStack page = TornPageItem.last(by);
            if (!o.getInventory().add(page)) o.drop(page, false);
        }
    }

    @SubscribeEvent
    public static void onStage(ArchivistStageEvent event) {
        if (event.to() != Stage.OPENING || event.from().ordinal() >= Stage.OPENING.ordinal()) return;
        MinecraftServer server = event.server();
        WorldSecrets d = WorldSecrets.of(server);
        for (SecretWeb.Seal s : WorldSecrets.web(server).seals) {
            // Only a name really cut counts: one anchor beyond the wall has already let go.
            if (s.kind() != SealKind.ARCHIVIST_NAME || !d.opened().containsKey(s.id())) continue;
            ArchivistState.cutAnchor(server, DeepRules.anchor(d.roll(), s.id(), ArchivistState.ANCHORS));
        }
    }

    // --- canon ---------------------------------------------------------------------------------------

    /** Whether striking an anvil can ready a canon forging: a canon seal is open. */
    static boolean canonOpen(MinecraftServer server) {
        return !WorldSecrets.off(server) && rolledOpen(server, SealKind.CANON_RECIPE);
    }

    /** {@code p} struck {@code blows} on an anvil: the rhythm of an open canon seal readies their next relic. */
    static void struck(ServerPlayer p, BlockPos at, int[] blows) {
        MinecraftServer server = p.server;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        for (SecretWeb.Seal s : w.seals) {
            if (s.kind() != SealKind.CANON_RECIPE || !open.contains(s.id())) continue;
            for (int f : s.facts()) {
                SecretWeb.Fact fact = w.facts.get(f);
                if (fact.kind() != FactKind.FORGE_SEQUENCE || !Arrays.equals(SealRules.knocks(fact), blows)) continue;
                p.getPersistentData().putInt(CANON, s.id());
                p.getPersistentData().putInt(CANON_ROLL, WorldSecrets.of(server).roll());
                ServerLevel level = p.serverLevel();
                Vec3 c = Vec3.atCenterOf(at);
                level.playSound(null, at, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 0.5f, 1.4f);
                level.sendParticles(ParticleTypes.ENCHANT, c.x, c.y + 0.6, c.z, 18, 0.3, 0.2, 0.3, 0.3);
                return;
            }
        }
    }

    /** The world's canon power for canon seal {@code seal}: one any relic can roll. */
    @Nullable
    static String canonPayload(MinecraftServer server, int seal) {
        List<String> ids = new ArrayList<>();
        for (AxisEntry e : RelicContent.pool().entries(AxisType.PAYLOAD))
            if (e.weight() > 0 && e.minRarity() == Rarity.COMMON && e.requiresAny().isEmpty()) ids.add(e.id());
        return DeepRules.canon(ids, WorldSecrets.of(server).roll(), seal);
    }

    /**
     * A relic {@code p} just forged: if they struck a canon rhythm first, the one of its near variants that carries the
     * world's canon power (the readiness is spent either way).
     */
    public static RelicGenome canon(ServerPlayer p, RelicGenome made, IntFunction<RelicGenome> variant) {
        CompoundTag d = p.getPersistentData();
        if (!d.contains(CANON)) return made;
        int seal = d.getInt(CANON), roll = d.getInt(CANON_ROLL);
        d.remove(CANON);
        d.remove(CANON_ROLL);
        if (roll != WorldSecrets.of(p.server).roll()) return made;
        String want = canonPayload(p.server, seal);
        if (want == null || made.payloads().contains(want)) return made;
        for (int i = 0; i < DeepRules.CANON_TRIES; i++) {
            RelicGenome g = variant.apply(DeepRules.CANON_FIRST + i);
            if (g != null && g.payloads().contains(want)) return g;
        }
        return made;
    }
}
