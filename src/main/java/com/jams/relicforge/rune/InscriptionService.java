package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactAwlItem;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.RelicTags;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.Focus;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.InscriptionSyncPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.panel.Panels;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Carving runes into the world (rf90): the slate panel of a block face ("face:&lt;dimension&gt;|&lt;pos&gt;|&lt;face&gt;"),
 * cutting and scraping runes, setting the focus relic, pouring Mana in, and keeping clients in step so
 * they can draw the grooves. Breaking the block loses the carving and drops the focus.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class InscriptionService {
    private InscriptionService() {}

    public static final String PREFIX = "face:";
    /** How far from a face its slate stays usable. */
    static final double REACH = 8;
    private static final Awl BARE = new Awl(0, 0, Set.of());

    static {
        Panels.resolver(PREFIX, InscriptionService::subject);
    }

    public static String id(ServerLevel level, BlockPos pos, Direction face) {
        return PREFIX + level.dimension().location() + "|" + pos.asLong() + "|" + face.getName();
    }

    /** Opens the slate of this face (an awl was used on it). */
    public static void openSlate(ServerPlayer player, BlockPos pos, Direction face) {
        Panels.Subject s = subject(player, id(player.serverLevel(), pos, face));
        if (s != null) Panels.open(player, s);
    }

    /** The awl in the main hand, as the rune core sees it, or null. */
    public static Awl heldAwl(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof ArtifactAwlItem)) return null;
        ArtifactGenome g = ArtifactNbt.fromStack(stack).orElse(null);
        ArtifactProfile p = ArtifactNbt.profile(stack);
        if (g == null || p == null) return BARE;
        int tier = p.number("tier") > 0 ? (int) p.number("tier") : p.material().tier();
        return Awl.of(tier, g.rarity().ordinal(), g.affixes().stream().map(ArtifactGenome.Affix::id).toList());
    }

    public static Focus focus(ItemStack stack) {
        // A flask (rf114): only dose runes can use it.
        var brew = com.jams.relicforge.alchemy.BrewNbt.fromStack(stack);
        if (com.jams.relicforge.alchemy.Doses.isFlask(stack)) return new Focus(Set.of(Focus.BREW, "brew_" + brew.get().form().id()), 0);
        RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
        if (g == null) return null;
        return new Focus(RelicTags.of(g, RelicContent.pool()), CastProfile.of(g, RelicContent.pool()).cost());
    }

    static int focusColor(ItemStack stack) {
        if (com.jams.relicforge.alchemy.Doses.isFlask(stack)) {
            return com.jams.relicforge.alchemy.BrewNbt.fromStack(stack).map(com.jams.relicforge.alchemy.BrewColours::of).orElse(0);
        }
        RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
        return g == null ? 0 : VisualProfile.of(g.seed(), g.elements(), g.delivery(), g.rarity().ordinal()).primary();
    }

    // --- the panel ---------------------------------------------------------------------------

    private static Panels.Subject subject(ServerPlayer player, String id) {
        String[] p = id.substring(PREFIX.length()).split("\\|");
        if (p.length != 3) return null;
        ResourceLocation dim = ResourceLocation.tryParse(p[0]);
        Direction face = Direction.byName(p[2]);
        if (dim == null || face == null) return null;
        BlockPos pos;
        try {
            pos = BlockPos.of(Long.parseLong(p[1]));
        } catch (NumberFormatException e) {
            return null;
        }
        ServerLevel level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (level == null || level != player.level() || level.getBlockState(pos).isAir()) return null;
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH * REACH) return null;
        return new Panels.Subject() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public Panels.Built build(Map<Integer, Map<String, String>> views) {
                BlockState state = level.getBlockState(pos);
                Page page = SlatePanel.page(state(player, level, pos, face), RelicContent.runes(), views.getOrDefault(0, Map.of()));
                return new Panels.Built(new Panel(id, Txt.of(state.getBlock().getDescriptionId()), 0xB08A5A, List.of(page)),
                        Map.of(SlatePanel.PAGE, 0));
            }

            @Override
            public void apply(int source, PanelAction action, Map<String, String> view) {
                SlatePanel.Change c = SlatePanel.apply(state(player, level, pos, face), RelicContent.runes(), action, view);
                if (c != null) change(player, level, pos, face, c, view);
            }
        };
    }

    private static SlatePanel.State state(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face) {
        Inscription ins = InscriptionData.get(level).get(pos, face);
        Awl held = heldAwl(player);
        Awl awl = held != null ? held : ins != null ? ins.awl : BARE;
        boolean mine = ins == null || ins.owner.equals(player.getUUID());
        Focus focus = ins == null || ins.focus.isEmpty() ? null : focus(ins.focus);
        List<SlatePanel.Candidate> candidates = new ArrayList<>();
        var inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack s = inv.items.get(i);
            if ((s.getItem() instanceof RelicItem && RelicNbt.fromStack(s).isPresent()) || com.jams.relicforge.alchemy.Doses.isFlask(s)) {
                candidates.add(new SlatePanel.Candidate(i, Txt.lit(s.getHoverName().getString())));
            }
        }
        double mana = SpatialCore.get(player).map(c -> c.pool(ResourceKind.MANA).current()).orElse(0.0);
        String block = String.valueOf(ForgeRegistries.BLOCKS.getKey(level.getBlockState(pos).getBlock()));
        // A hidden array shows its carver only; to anyone else the face looks bare.
        // A wild array (rf148) has no carver to hide it from: whoever finds the face with an awl reads it.
        boolean hidden = ins != null && !mine && !ins.wild() && ins.compiled().program() != null && ins.compiled().program().mods().hidden();
        return new SlatePanel.State(block, ins == null || hidden ? List.of() : ins.strokes, awl, held != null, mine, focus,
                focus == null ? null : Txt.lit(ins.focus.getHoverName().getString()), ins == null ? 0 : ins.charge, mana, candidates);
    }

    private static void change(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, SlatePanel.Change c, Map<String, String> view) {
        InscriptionData data = InscriptionData.get(level);
        Inscription ins = data.get(pos, face);
        Awl held = heldAwl(player);
        switch (c.what()) {
            case "crumble" -> {
                bar(player, Component.translatable("message.relicforge.rune.crumble." + c.value()));
                level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.4f, 1.6f);
            }
            case SlatePanel.CARVE -> {
                if (held == null || !mayCarve(player, level, pos)) {
                    bar(player, Component.translatable("message.relicforge.rune.not_here"));
                    return;
                }
                if ((ins == null || ins.strokes.isEmpty()) && liveCount(player) >= held.maxLive()) {
                    bar(player, Component.translatable("message.relicforge.rune.too_many_live", held.maxLive()));
                    return;
                }
                List<Stroke> draft = SlatePanel.draft(view);
                if (ins == null) ins = new Inscription(player.getUUID(), held);
                ins.awl = held;
                ins.strokes.addAll(draft);
                ins.changed();
                data.put(pos, face, ins);
                SlatePanel.clearDraft(view);
                player.getMainHandItem().hurtAndBreak(draft.size(), player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1f, 0.8f);
                sync(level, pos, face);
            }
            case SlatePanel.SCRAPE -> {
                if (ins == null || ins.strokes.isEmpty() || !mayCarve(player, level, pos)) return;
                ins.strokes.remove(ins.strokes.size() - 1);
                ins.changed();
                if (ins.empty()) data.remove(pos, face);
                else data.setDirty();
                level.playSound(null, pos, SoundEvents.GRAVEL_HIT, SoundSource.BLOCKS, 1f, 0.7f);
                sync(level, pos, face);
            }
            case SlatePanel.FOCUS -> {
                int slot;
                try {
                    slot = Integer.parseInt(c.value());
                } catch (NumberFormatException e) {
                    return;
                }
                var inv = player.getInventory();
                if (slot < 0 || slot >= inv.items.size() || (ins != null && !ins.focus.isEmpty())) return;
                ItemStack stack = inv.items.get(slot);
                boolean flask = com.jams.relicforge.alchemy.Doses.isFlask(stack);
                if (!flask && (!(stack.getItem() instanceof RelicItem) || RelicNbt.fromStack(stack).isEmpty())) return;
                if (ins == null) ins = new Inscription(player.getUUID(), held != null ? held : BARE);
                ins.focus = stack.split(1);
                if (flask) com.jams.relicforge.alchemy.Doses.fill(ins.focus);
                ins.changed();
                data.put(pos, face, ins);
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.BLOCKS, 1f, 0.9f);
                sync(level, pos, face);
            }
            case SlatePanel.UNFOCUS -> {
                if (ins == null || ins.focus.isEmpty()) return;
                if (ins.wild() && held == null) {
                    bar(player, Component.translatable("message.relicforge.rune.wild_needs_awl"));
                    return;
                }
                ItemStack back = ins.focus;
                if (ins.wild()) com.jams.relicforge.blight.LedgerErrands.disarmed(player, level, pos); // rf234
                ins.focus = ItemStack.EMPTY;
                ins.changed();
                if (!player.getInventory().add(back)) player.drop(back, false);
                if (ins.empty()) data.remove(pos, face);
                else data.setDirty();
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 1f, 1.1f);
                sync(level, pos, face);
            }
            case SlatePanel.POUR -> {
                if (ins == null || ins.strokes.isEmpty()) return;
                double room = SlatePanel.MAX_CHARGE[ins.awl.rank()] - ins.charge;
                SpatialCore core = SpatialCore.get(player).orElse(null);
                if (core == null || room <= 0) return;
                double amount = Math.min(SlatePanel.POUR_AMOUNT, Math.min(room, core.pool(ResourceKind.MANA).current()));
                if (amount <= 0 || !core.pool(ResourceKind.MANA).trySpend(amount)) return;
                core.markStateDirty();
                ins.charge += amount;
                data.setDirty();
                level.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.5f, 1.4f);
                sync(level, pos, face);
            }
            default -> {
            }
        }
        ArrayRuntime.front(level, pos, face);
        Panels.refresh(player.server, id(level, pos, face));
    }

    private static boolean mayCarve(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return false;
        // Asking claim mods with a break event mustn't count as breaking it (onBreak would lose the carving).
        probing = true;
        try {
            return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player));
        } finally {
            probing = false;
        }
    }

    private static boolean probing;

    /** Faces the player has runes cut into, in every level. */
    static int liveCount(ServerPlayer player) {
        int n = 0;
        for (ServerLevel l : player.server.getAllLevels()) n += InscriptionData.get(l).countOwned(player.getUUID());
        return n;
    }

    private static void bar(ServerPlayer player, Component msg) {
        player.displayClientMessage(msg.copy().withStyle(ChatFormatting.GRAY), true);
    }

    // --- keeping clients in step ----------------------------------------------------------------

    static InscriptionSyncPacket.Entry entry(ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        if (ins == null) return new InscriptionSyncPacket.Entry(pos.asLong(), (byte) face.get3DDataValue(), "", 0f, 0, false, 0, false);
        float fill = (float) Math.min(1, ins.charge / SlatePanel.MAX_CHARGE[ins.awl.rank()]);
        var r = ins.compiled();
        boolean hidden = r.program() != null && r.program().mods().hidden();
        return new InscriptionSyncPacket.Entry(pos.asLong(), (byte) face.get3DDataValue(), ins.encoded(), fill, focusColor(ins.focus),
                hidden, ins.owner.hashCode(), Turrets.is(level, pos, face, ins));
    }

    /** Tells everyone who can see it how this face now looks. */
    public static void sync(ServerLevel level, BlockPos pos, Direction face) {
        Inscription ins = InscriptionData.get(level).get(pos, face);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(pos)),
                new InscriptionSyncPacket(ChunkPos.asLong(pos), false, List.of(entry(level, pos, face, ins))));
    }

    @SubscribeEvent
    public static void onWatch(ChunkWatchEvent.Watch event) {
        List<InscriptionData.Face> faces = InscriptionData.get(event.getLevel()).inChunk(event.getPos().toLong());
        if (faces.isEmpty()) return;
        List<InscriptionSyncPacket.Entry> entries = new ArrayList<>();
        for (InscriptionData.Face f : faces) entries.add(entry(event.getLevel(), f.pos(), f.face(), f.inscription()));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(event::getPlayer), new InscriptionSyncPacket(event.getPos().toLong(), true, entries));
    }

    /** Breaking the block loses its carving; the focus drops. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (probing || event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)) return;
        lose(level, event.getPos());
    }

    /** Blown up: the carvings on every block the blast takes are lost too. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExplode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (BlockPos pos : event.getAffectedBlocks()) lose(level, pos);
    }

    /** A block set where a carved one was (it went some way no event saw): the old carving is gone. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level) lose(level, event.getPos());
    }

    /** Takes every carving off this block (it's gone, or changed into something else). */
    public static void lose(ServerLevel level, BlockPos pos) {
        List<InscriptionData.Face> lost = InscriptionData.get(level).removeAll(pos);
        for (InscriptionData.Face f : lost) {
            // A wild trap's relic comes out only by awl (rf158): break or blast its stone and the relic is lost with it.
            if (!f.inscription().focus.isEmpty() && !f.inscription().wild()) Block.popResource(level, pos, f.inscription().focus);
            sync(level, pos, f.face());
            ArrayRuntime.front(level, pos, f.face());
        }
    }
}
