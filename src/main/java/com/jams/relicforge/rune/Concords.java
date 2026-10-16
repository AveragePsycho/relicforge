package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.emblem.AttunementGame;
import com.jams.relicforge.core.emblem.Concord;
import com.jams.relicforge.core.emblem.EmblemRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.item.EmblemBlankItem;
import com.jams.relicforge.item.EmblemNbt;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.AttunementOpenPacket;
import com.jams.relicforge.network.AttunementResultPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Concord in the world (Emblems step 3): a Runeworks module whose plinth holds a blank in an item frame and whose
 * pillars each hold a relic in one. Each works cycle it says on its slate whether a bind could start, and pillars that
 * stop it give off red sparks. Right-click the plinth with an empty hand to start the Attunement (sneak for a practice
 * run that spends and makes nothing).
 *
 * <p>A bind made puts the emblem in the blank's frame and empties the pillars' frames; a failed one spends the blank and
 * the Mana and leaves the relics where they were (Q14). The relics go in exactly as they are, time-locked for good.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Concords {
    private Concords() {}

    /** How near the plinth a player must stand to attune it. */
    private static final double REACH_SQR = 8 * 8;

    /** A bind under way: where, what it was opened with, and when. */
    private record Pending(BlockPos pos, long seed, double widen, List<AttunementGame.Ring> rings, List<Long> seeds, String purpose,
                           double mana, long openedAt) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    /** A Concord as it stands now. */
    record Look(List<Shapes.Pillar> pillars, List<ItemFrame> frames, ItemFrame blank, Concord.Check check) {}

    /** The item frames hanging on {@code pos}'s faces. */
    private static List<ItemFrame> framesOn(ServerLevel level, BlockPos pos) {
        List<ItemFrame> out = new ArrayList<>();
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(pos).inflate(1))) {
            if (f.getPos().relative(f.getDirection().getOpposite()).equals(pos)) out.add(f);
        }
        return out;
    }

    /** The Concord keystone carved on top of {@code pos}, formed, or null. */
    static Inscription keystone(ServerLevel level, BlockPos pos) {
        Inscription ins = InscriptionData.get(level).get(pos, Direction.UP);
        if (ins == null || !ins.live() || Works.module(ins.compiled().program()) != ModuleKind.CONCORD) return null;
        return ins;
    }

    static Look look(ServerLevel level, BlockPos plinth, Inscription ins) {
        List<Shapes.Pillar> pillars = Shapes.concordPillars(new WorksTerrain(level), WorksTerrain.cell(plinth));
        List<ItemFrame> frames = new ArrayList<>();
        List<Concord.Pillar> seen = new ArrayList<>();
        for (Shapes.Pillar p : pillars) {
            ItemFrame relic = null;
            boolean other = false;
            for (ItemFrame f : framesOn(level, WorksTerrain.pos(p.top()))) {
                if (f.getItem().isEmpty()) continue;
                if (relicOf(f.getItem()) != null) {
                    relic = f;
                    break;
                }
                other = true;
            }
            frames.add(relic);
            seen.add(new Concord.Pillar(p.height(), relic == null ? null : relicOf(relic.getItem()), relic == null && other));
        }
        ItemFrame blank = null;
        for (ItemFrame f : framesOn(level, plinth)) if (f.getItem().getItem() instanceof EmblemBlankItem) blank = f;
        Concord.Check check = Concord.check(seen, blank != null, ins.charge, RelicContent.purposes(), RelicContent.pool());
        return new Look(pillars, frames, blank, check);
    }

    /** A plain relic that may be bound (not an emblem, not a Forge Heart), or null. */
    private static RelicGenome relicOf(ItemStack s) {
        if (EmblemNbt.isEmblem(s)) return null;
        RelicGenome g = RelicNbt.fromStack(s).orElse(null);
        return g == null || com.jams.relicforge.core.rank.ForgeHeart.is(g) ? null : g;
    }

    /** Each works cycle: its slate's status, and red sparks over the pillars that stop the bind. */
    static void cycle(ServerLevel level, BlockPos pos, Inscription ins) {
        ModuleState m = ins.module;
        Look l = look(level, pos, ins);
        boolean busy = PENDING.values().stream().anyMatch(p -> p.pos().equals(pos));
        m.status = busy ? "works.relicforge.status.concord_binding"
                : "works.relicforge.status.concord_" + (l.check().ready() ? "ready" : l.check().problem());
        DustParticleOptions red = new DustParticleOptions(new Vector3f(1f, 0.25f, 0.2f), 1.1f);
        for (int i = 0; i < l.pillars().size(); i++) {
            Concord.Seat s = l.check().seats().get(i);
            Vec3 top = Vec3.atCenterOf(WorksTerrain.pos(l.pillars().get(i).top())).add(0, 0.7, 0);
            if (s.bad()) level.sendParticles(red, top.x, top.y, top.z, 6, 0.25, 0.2, 0.25, 0);
            else if (s == Concord.Seat.READY && l.check().ready()) level.sendParticles(ParticleTypes.END_ROD, top.x, top.y, top.z, 1, 0.15, 0.1, 0.15, 0.005);
        }
    }

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.getMainHandItem().isEmpty()) return;
        ServerLevel level = (ServerLevel) event.getLevel();
        Inscription ins = keystone(level, event.getPos());
        if (ins == null) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        start(player, level, event.getPos().immutable(), ins, player.isShiftKeyDown());
    }

    private static void start(ServerPlayer player, ServerLevel level, BlockPos pos, Inscription ins, boolean practice) {
        if (ins.module == null || ins.module.shape == null || !ins.module.shape.ok()) {
            tell(player, Component.translatable("message.relicforge.concord.unformed"), ChatFormatting.YELLOW);
            return;
        }
        Look l = look(level, pos, ins);
        long seed = com.jams.relicforge.core.random.Seeds.combine(level.getServer().overworld().getSeed() ^ pos.asLong(), level.getGameTime());
        double widen = 1 + 0.15 * ins.module.shape.tier();
        String metal = l.blank() != null ? EmblemNbt.metal(l.blank().getItem()) : EmblemNbt.DEFAULT_METAL;
        if (practice) {
            List<AttunementGame.Ring> rings = new ArrayList<>();
            List<ItemStack> relics = new ArrayList<>();
            for (ItemFrame f : l.frames()) {
                if (f == null || rings.size() >= com.jams.relicforge.core.emblem.Seats.MEMBERS) continue;
                RelicGenome g = relicOf(f.getItem());
                rings.add(ring(g));
                relics.add(f.getItem().copy());
            }
            // Nothing framed: a made-up three to practise on.
            while (rings.size() < 3) rings.add(new AttunementGame.Ring(rings.size(), null));
            send(player, new AttunementOpenPacket(pos, true, seed, widen, l.check().purpose() == null ? "" : l.check().purpose(), metal, rings, relics));
            return;
        }
        if (PENDING.values().stream().anyMatch(p -> p.pos().equals(pos) && !p.equals(PENDING.get(player.getUUID())))) {
            tell(player, Component.translatable("message.relicforge.concord.busy"), ChatFormatting.YELLOW);
            return;
        }
        if (!l.check().ready()) {
            tell(player, Component.translatable("works.relicforge.status.concord_" + l.check().problem()), ChatFormatting.YELLOW);
            return;
        }
        List<AttunementGame.Ring> rings = new ArrayList<>();
        List<ItemStack> relics = new ArrayList<>();
        List<Long> seeds = new ArrayList<>();
        for (int i : l.check().members()) {
            ItemStack s = l.frames().get(i).getItem();
            RelicGenome g = relicOf(s);
            rings.add(ring(g));
            relics.add(s.copy());
            seeds.add(g.seed());
        }
        PENDING.put(player.getUUID(), new Pending(pos, seed, widen, rings, seeds, l.check().purpose(), l.check().mana(), level.getGameTime()));
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.4f);
        send(player, new AttunementOpenPacket(pos, false, seed, widen, l.check().purpose(), metal, rings, relics));
    }

    private static AttunementGame.Ring ring(RelicGenome g) {
        return new AttunementGame.Ring(g.rarity().ordinal(), g.elements().isEmpty() ? null : g.elements().get(0));
    }

    private static void send(ServerPlayer player, AttunementOpenPacket p) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), p);
    }

    public static void result(ServerPlayer player, AttunementResultPacket msg) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || !p.pos().equals(msg.pos())) return;
        PENDING.remove(player.getUUID());
        ServerLevel level = player.serverLevel();
        if (player.distanceToSqr(Vec3.atCenterOf(p.pos())) > REACH_SQR * 4) return;
        Inscription ins = keystone(level, p.pos());
        if (ins == null) return;
        Look l = look(level, p.pos(), ins);
        List<Long> now = new ArrayList<>();
        for (int i : l.check().members()) now.add(relicOf(l.frames().get(i).getItem()).seed());
        // The works changed while they played (a relic or the blank taken, Mana drained): called off, nothing spent.
        if (!l.check().ready() || !now.equals(p.seeds()) || !p.purpose().equals(l.check().purpose())) {
            tell(player, Component.translatable("message.relicforge.concord.changed"), ChatFormatting.YELLOW);
            return;
        }
        EmblemRules.Grade grade;
        if (msg.skip()) {
            grade = EmblemRules.Grade.C;
        } else if (msg.quit()) {
            grade = null;
        } else {
            double aid = Math.max(1, Math.min(2, msg.aid()));
            AttunementGame g = AttunementGame.replay(p.rings(), RelicContent.synergies(), p.widen() * aid, p.seed(), msg.strikes());
            long took = level.getGameTime() - p.openedAt();
            if (g.sealed() && took < g.ticks() / 4) {
                tell(player, Component.translatable("message.relicforge.workshop.rejected"), ChatFormatting.YELLOW);
                return;
            }
            grade = g.grade();
        }
        ins.charge = Math.max(0, ins.charge - p.mana());
        InscriptionData.get(level).setDirty();
        InscriptionService.sync(level, p.pos(), Direction.UP);
        ItemFrame blank = l.blank();
        String metal = EmblemNbt.metal(blank.getItem());
        Vec3 at = Vec3.atCenterOf(p.pos()).add(0, 1, 0);
        if (grade == null) {
            blank.setItem(ItemStack.EMPTY);
            level.playSound(null, p.pos(), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.8f, 0.7f);
            level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 24, 0.3, 0.2, 0.3, 0.02);
            tell(player, Component.translatable("message.relicforge.concord.failed"), ChatFormatting.RED);
            return;
        }
        List<ItemStack> members = new ArrayList<>();
        for (int i : l.check().members()) {
            ItemFrame f = l.frames().get(i);
            members.add(f.getItem().copy());
            f.setItem(ItemStack.EMPTY);
            Vec3 top = Vec3.atCenterOf(WorksTerrain.pos(l.pillars().get(i).top())).add(0, 0.7, 0);
            level.sendParticles(ParticleTypes.END_ROD, top.x, top.y, top.z, 12, 0.2, 0.2, 0.2, 0.03);
        }
        ItemStack emblem = EmblemNbt.toStack(p.purpose(), grade, members, metal);
        blank.setItem(emblem);
        level.playSound(null, p.pos(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1f, 0.8f);
        level.playSound(null, p.pos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.2f, 0.6f);
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, at.x, at.y, at.z, 30, 0.4, 0.4, 0.4, 0.2);
        tell(player, Component.translatable("message.relicforge.concord.bound", emblem.getHoverName(), grade.name(), members.size()), ChatFormatting.GOLD);
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "emblem");
        if (members.size() >= com.jams.relicforge.core.emblem.Seats.MEMBERS) com.jams.relicforge.advancement.CodeAdvancements.award(player, "full_emblem");
    }

    /** A player who logs out mid-bind drops it (nothing spent). */
    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
    }

    private static void tell(ServerPlayer player, Component message, ChatFormatting colour) {
        player.displayClientMessage(message.copy().withStyle(colour), true);
    }
}
