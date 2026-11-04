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

    /** P14b: the face a panel subject id names, if it's one of this level's ({@code [pos, face]}), else null. */
    static Object[] face(ServerLevel level, String id) {
        if (id == null || !id.startsWith(PREFIX)) return null;
        String[] p = id.substring(PREFIX.length()).split("\\|");
        if (p.length != 3 || !p[0].equals(level.dimension().location().toString())) return null;
        try {
            Direction d = Direction.byName(p[2]);
            return d == null ? null : new Object[] {BlockPos.of(Long.parseLong(p[1])), d};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Opens the slate of this face (an awl was used on it). */
    public static void openSlate(ServerPlayer player, BlockPos pos, Direction face) {
        Panels.Subject s = subject(player, id(player.serverLevel(), pos, face));
        if (s != null) Panels.open(player, s);
    }

    /**
     * Runeworks step 5: the G key, looking at a works face (a module's keystone, a port, a groove) the player can read,
     * opens its panel without an awl in hand. Returns whether it did.
     */
    public static boolean openLookedAt(ServerPlayer player) {
        if (!(player.pick(player.getBlockReach(), 1f, false) instanceof net.minecraft.world.phys.BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return false;
        Inscription ins = InscriptionData.get(player.serverLevel()).get(hit.getBlockPos(), hit.getDirection());
        if (ins == null || ins.strokes.isEmpty() || ins.worksRole() == null || !Rubbings.readable(player, ins)) return false;
        openSlate(player, hit.getBlockPos(), hit.getDirection());
        return true;
    }

    /** The awl in the main hand, as the rune core sees it, or null. */
    public static Awl heldAwl(ServerPlayer player) {
        return awlOf(player.getMainHandItem());
    }

    /** An awl item as the rune core sees it, or null if {@code stack} isn't one (step 5: a rubbing reads the off hand's). */
    public static Awl awlOf(ItemStack stack) {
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
        if (level == null || level.getBlockState(pos).isAir()) return null;
        // rf404: a scrying sight reaches its own Orrery's page from wherever it is.
        boolean scrying = Orreries.scryingFrom(player, level, pos, face);
        if (!scrying && level != player.level()) return null;
        if (!scrying && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH * REACH) return null;
        return new Panels.Subject() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public Panels.Built build(Map<Integer, Map<String, String>> views) {
                BlockState state = level.getBlockState(pos);
                Page page = SlatePanel.page(state(player, level, pos, face), RelicContent.runes(), views.getOrDefault(0, Map.of()));
                // A works face (Runeworks) has a second page: its module's state.
                Inscription ins = InscriptionData.get(level).get(pos, face);
                var works = ins == null ? null : WorksRuntime.status(level, pos, face, ins);
                // Writs: any face of a module's wall has a page for its writ, first where nothing else is carved.
                WritService.Found writ = WritService.find(level, pos, face);
                if (writ != null) {
                    Page writPage = WritService.page(player, level, writ, views.getOrDefault(2, Map.of()));
                    List<Page> pages = new ArrayList<>();
                    Map<String, Integer> sources = new java.util.HashMap<>();
                    if (works != null) {
                        WorksGear.Hand hand = works.kind() == com.jams.relicforge.core.rune.works.ModuleKind.ETCHER ? WorksGear.hand(player, ins) : null;
                        pages.add(com.jams.relicforge.core.rune.works.WorksPanel.page(works, hand == null ? null : hand.cost(),
                                hand == null ? List.of() : hand.choices()));
                        sources.put(com.jams.relicforge.core.rune.works.WorksPanel.PAGE, 1);
                    }
                    if (ins == null || ins.strokes.isEmpty()) pages.add(0, writPage);
                    else pages.add(writPage);
                    pages.add(page);
                    sources.put(SlatePanel.PAGE, 0);
                    sources.put(com.jams.relicforge.core.rune.works.WritPanel.PAGE, 2);
                    return new Panels.Built(new Panel(id, Txt.of(state.getBlock().getDescriptionId()), 0xB08A5A, pages), sources);
                }
                if (works != null) {
                    // An Etcher (rf353) offers a hand etching of the gear in the player's main hand.
                    WorksGear.Hand hand = works.kind() == com.jams.relicforge.core.rune.works.ModuleKind.ETCHER ? WorksGear.hand(player, ins) : null;
                    return new Panels.Built(new Panel(id, Txt.of(state.getBlock().getDescriptionId()), 0xB08A5A,
                            List.of(com.jams.relicforge.core.rune.works.WorksPanel.page(works, hand == null ? null : hand.cost(),
                                    hand == null ? List.of() : hand.choices()), page)),
                            Map.of(SlatePanel.PAGE, 0, com.jams.relicforge.core.rune.works.WorksPanel.PAGE, 1));
                }
                return new Panels.Built(new Panel(id, Txt.of(state.getBlock().getDescriptionId()), 0xB08A5A, List.of(page)),
                        Map.of(SlatePanel.PAGE, 0));
            }

            @Override
            public void apply(int source, PanelAction action, Map<String, String> view) {
                if (com.jams.relicforge.core.rune.works.WorksPanel.PAGE.equals(action.page())) {
                    works(player, level, pos, face, action);
                    return;
                }
                if (com.jams.relicforge.core.rune.works.WritPanel.PAGE.equals(action.page())) {
                    WritService.Found writ = WritService.find(level, pos, face);
                    if (writ != null) WritService.apply(player, level, pos, face, writ, action, view);
                    Panels.refresh(player.server, InscriptionService.id(level, pos, face));
                    return;
                }
                SlatePanel.Change c = SlatePanel.apply(state(player, level, pos, face), RelicContent.runes(), action, view);
                if (c != null) change(player, level, pos, face, c, view);
            }
        };
    }

    /** A Works page action (rf353): an Etcher's operation or a port's bar picked, or a hand etching made. */
    private static void works(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, PanelAction action) {
        InscriptionData data = InscriptionData.get(level);
        Inscription ins = data.get(pos, face);
        if (ins != null && com.jams.relicforge.core.rune.works.WorksPanel.TRANSCEND_KINDLE.equals(action.widget())) {
            // The bearer kindles the rite: the carver or an ally (Transcendences checks).
            Transcendences.kindle(player, level, pos, face, ins);
            Panels.refresh(player.server, id(level, pos, face));
            return;
        }
        // Only the carver sets a works face or etches on its Mana.
        if (ins == null || !ins.owner.equals(player.getUUID())) return;
        String w = action.widget();
        if (w.startsWith(com.jams.relicforge.core.rune.works.WorksPanel.HAND)) {
            int i;
            try {
                i = Integer.parseInt(w.substring(com.jams.relicforge.core.rune.works.WorksPanel.HAND.length()));
            } catch (NumberFormatException e) {
                return;
            }
            if (WorksGear.handEtch(player, ins, i)) {
                data.setDirty();
                level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.8f, 1.3f);
                sync(level, pos, face);
            }
        } else if (com.jams.relicforge.core.rune.works.WorksPanel.UNLINK.equals(w)) {
            if (Gatehouses.isGate(ins)) Gatehouses.unlink(level, pos, face, ins);
            else if (Lodestars.isLodestar(ins)) Lodestars.forget(level, pos, ins);
        } else if (w.startsWith("orrery_")) {
            if (Orreries.isOrrery(ins)) Orreries.action(player, level, pos, face, ins, w);
        } else if (w.startsWith("spire_")) {
            Spires.action(player, level, pos, face, ins, w);
        } else if (com.jams.relicforge.core.rune.works.WorksPanel.DEMESNE_REGROW.equals(w)) {
            Demesnes.action(player, level, pos, face, ins, w);
        } else {
            String value = com.jams.relicforge.core.rune.works.WorksPanel.setting(w, action.value());
            if (value == null) return;
            ins.settings.put(w, value);
            data.setDirty();
            // A port's numeral is carved on its face.
            if (com.jams.relicforge.core.rune.works.WorksPanel.NUMERAL.equals(w)) sync(level, pos, face);
        }
        Panels.refresh(player.server, id(level, pos, face));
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
        SlatePanel.State st = new SlatePanel.State(block, ins == null || hidden ? List.of() : ins.strokes, awl, held != null, mine, focus,
                focus == null ? null : Txt.lit(ins.focus.getHoverName().getString()), ins == null ? 0 : ins.charge, mana, candidates);
        // A wild trap is nobody's: anyone with an awl may take it apart (it used to read as someone else's and lock).
        return ins != null && ins.wild() ? st.asWild() : st;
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
                List<Stroke> draft = SlatePanel.draft(view);
                // Works faces (Runeworks) don't count as live arrays: keystones have their own cap, ports and grooves none.
                List<Stroke> whole = new ArrayList<>(ins == null ? List.of() : ins.strokes);
                whole.addAll(draft);
                var compiled = com.jams.relicforge.core.rune.ArrayCompiler.compile(whole, RelicContent.runes(), held,
                        ins == null || ins.focus.isEmpty() ? null : focus(ins.focus));
                var role = com.jams.relicforge.core.rune.works.Works.role(compiled.program());
                boolean wasModule = ins != null && ins.worksRole() == com.jams.relicforge.core.rune.works.Works.Role.MODULE;
                Component grandWhy = grandRefusal(player, compiled.program(), held, wasModule);
                if (grandWhy != null) {
                    bar(player, grandWhy);
                    return;
                }
                if (role == com.jams.relicforge.core.rune.works.Works.Role.MODULE && !wasModule && !grand(compiled.program())
                        && moduleCount(player) >= com.jams.relicforge.core.rune.works.Works.MODULES[held.rank()]) {
                    bar(player, Component.translatable("message.relicforge.rune.too_many_modules",
                            com.jams.relicforge.core.rune.works.Works.MODULES[held.rank()]));
                    return;
                }
                // rf391: Anchors have a cap of their own (they hold chunks loaded).
                boolean wasAnchor = ins != null && ins.live() && anchor(ins.compiled().program());
                if (anchor(compiled.program()) && !wasAnchor && anchorCount(player) >= maxAnchors(held.rank())) {
                    bar(player, Component.translatable("message.relicforge.rune.too_many_anchors", maxAnchors(held.rank())));
                    return;
                }
                if (role == null && (ins == null || ins.strokes.isEmpty() || ins.worksRole() != null) && liveCount(player) >= held.maxLive()) {
                    bar(player, Component.translatable("message.relicforge.rune.too_many_live", held.maxLive()));
                    return;
                }
                if (ins == null) ins = new Inscription(player.getUUID(), held);
                ins.awl = held;
                // Writs: a module or grand work carved from now on sleeps until its writ is cut (those carved before keep running).
                if (role == com.jams.relicforge.core.rune.works.Works.Role.MODULE && !wasModule) ins.needsWrit = true;
                ins.strokes.addAll(draft);
                ins.changed();
                data.put(pos, face, ins);
                SlatePanel.clearDraft(view);
                player.getMainHandItem().hurtAndBreak(draft.size(), player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1f, 0.8f);
                sync(level, pos, face);
                if (role == com.jams.relicforge.core.rune.works.Works.Role.MODULE) com.jams.relicforge.advancement.CodeAdvancements.award(player, "runeworks");
            }
            case SlatePanel.SCRAPE -> {
                if (ins == null || ins.strokes.isEmpty()) return;
                // A wild trap is the world's, not a claim's or a build: scraping one disarms it wherever it was cut.
                if (ins.wild() ? held == null || player.isSpectator() : !mayCarve(player, level, pos)) return;
                // Scraping can finish a keystone too (its stray last rune gone): the module cap holds here as well.
                if (ins.worksRole() != com.jams.relicforge.core.rune.works.Works.Role.MODULE && ins.strokes.size() > 1) {
                    var rest = com.jams.relicforge.core.rune.ArrayCompiler.compile(ins.strokes.subList(0, ins.strokes.size() - 1),
                            RelicContent.runes(), ins.awl, ins.focus.isEmpty() ? null : focus(ins.focus));
                    int max = com.jams.relicforge.core.rune.works.Works.MODULES[ins.awl.rank()];
                    Component grandWhy = grandRefusal(player, rest.program(), ins.awl, false);
                    if (grandWhy != null) {
                        bar(player, grandWhy);
                        return;
                    }
                    if (com.jams.relicforge.core.rune.works.Works.role(rest.program()) == com.jams.relicforge.core.rune.works.Works.Role.MODULE
                            && !grand(rest.program()) && moduleCount(player) >= max) {
                        bar(player, Component.translatable("message.relicforge.rune.too_many_modules", max));
                        return;
                    }
                    if (anchor(rest.program()) && anchorCount(player) >= maxAnchors(ins.awl.rank())) {
                        bar(player, Component.translatable("message.relicforge.rune.too_many_anchors", maxAnchors(ins.awl.rank())));
                        return;
                    }
                }
                ins.strokes.remove(ins.strokes.size() - 1);
                ins.changed();
                // Its last rune scraped off, a wild trap is as disarmed as one whose relic came out.
                if (ins.wild() && ins.strokes.isEmpty()) com.jams.relicforge.blight.LedgerErrands.disarmed(player, level, pos);
                if (ins.module != null && ins.worksRole() != com.jams.relicforge.core.rune.works.Works.Role.MODULE) {
                    WorksRuntime.spill(level, pos, ins);
                    ins.module = null;
                }
                if (ins.empty()) data.remove(pos, face);
                else data.changed(ins);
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
                else data.changed(ins);
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 1f, 1.1f);
                sync(level, pos, face);
            }
            case SlatePanel.POUR -> {
                if (ins == null || ins.strokes.isEmpty()) return;
                double room = WorksRuntime.cap(ins) - ins.charge;
                SpatialCore core = SpatialCore.get(player).orElse(null);
                if (core == null || room <= 0) return;
                double amount = Math.min(SlatePanel.POUR_AMOUNT, Math.min(room, core.pool(ResourceKind.MANA).current()));
                if (amount <= 0 || !core.pool(ResourceKind.MANA).trySpend(amount)) return;
                core.markStateDirty();
                ins.charge += amount;
                data.changed(ins);
                level.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.5f, 1.4f);
                sync(level, pos, face);
            }
            default -> {
            }
        }
        ArrayRuntime.front(level, pos, face);
        Panels.refresh(player.server, id(level, pos, face));
    }

    static boolean mayCarve(ServerPlayer player, ServerLevel level, BlockPos pos) {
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

    /** Asks {@code check} (which may post a Break event to ask claim mods) without it counting as breaking a carved block (rf354). */
    static boolean probe(java.util.function.BooleanSupplier check) {
        boolean was = probing;
        probing = true;
        try {
            return check.getAsBoolean();
        } finally {
            probing = was;
        }
    }

    /** Faces the player has runes cut into, in every level. */
    static int liveCount(ServerPlayer player) {
        int n = 0;
        for (ServerLevel l : player.server.getAllLevels()) n += InscriptionData.get(l).countOwned(player.getUUID());
        return n;
    }

    /** Module keystones the player has carved, in every level (Runeworks). */
    static int moduleCount(ServerPlayer player) {
        int n = 0;
        for (ServerLevel l : player.server.getAllLevels()) n += InscriptionData.get(l).countModules(player.getUUID());
        return n;
    }

    /** Grand work keystones the player has carved, in every level (rf401). */
    static int grandCount(ServerPlayer player) {
        int n = 0;
        for (ServerLevel l : player.server.getAllLevels()) n += InscriptionData.get(l).countGrand(player.getUUID());
        return n;
    }

    /** Whether a program is a grand work's keystone (rf401). */
    static boolean grand(com.jams.relicforge.core.rune.Program p) {
        var kind = com.jams.relicforge.core.rune.works.Works.role(p) == com.jams.relicforge.core.rune.works.Works.Role.MODULE
                ? com.jams.relicforge.core.rune.works.Works.module(p) : null;
        return kind != null && kind.grand();
    }

    /**
     * Why a carving that makes {@code p} a grand work's keystone may not be made, or null: the awl's rank is too low for
     * it, or its carver has as many grand works as the server allows (rf401).
     */
    static Component grandRefusal(ServerPlayer player, com.jams.relicforge.core.rune.Program p, Awl awl, boolean wasModule) {
        if (!grand(p)) return null;
        int rank = com.jams.relicforge.core.rune.works.Works.module(p).grandRank;
        if (awl.rank() < rank) {
            return Component.translatable("message.relicforge.rune.grand_rank", Component.translatable("rarity.relicforge."
                    + com.jams.relicforge.core.relic.Rarity.values()[rank].name().toLowerCase(java.util.Locale.ROOT)));
        }
        int max = com.jams.relicforge.config.ServerConfig.maxGrandWorksPerPlayer();
        if (!wasModule && max > 0 && grandCount(player) >= max) return Component.translatable("message.relicforge.rune.too_many_grand", max);
        return null;
    }

    /** Anchor keystones the player has carved, in every level (rf391). */
    static int anchorCount(ServerPlayer player) {
        int n = 0;
        for (ServerLevel l : player.server.getAllLevels()) n += InscriptionData.get(l).countAnchors(player.getUUID());
        return n;
    }

    /** Anchors an awl of {@code rank} lets its carver have (rf391): by rank, under the server's cap. */
    static int maxAnchors(int rank) {
        return com.jams.relicforge.core.rune.works.Works.anchors(rank, com.jams.relicforge.config.ServerConfig.maxAnchorsPerPlayer());
    }

    /** Whether a program is an Anchor's keystone. */
    static boolean anchor(com.jams.relicforge.core.rune.Program p) {
        return com.jams.relicforge.core.rune.works.Works.role(p) == com.jams.relicforge.core.rune.works.Works.Role.MODULE
                && com.jams.relicforge.core.rune.works.Works.module(p) == com.jams.relicforge.core.rune.works.ModuleKind.ANCHOR;
    }

    /**
     * Sneaking with an awl on a bare face beside one of your grooves carries the groove on to it (Runeworks): the same
     * Channel or Conduit cut again, so a long run is quick to lay. Returns whether it did.
     */
    public static boolean extendGroove(ServerPlayer player, BlockPos pos, Direction face) {
        ServerLevel level = player.serverLevel();
        InscriptionData data = InscriptionData.get(level);
        Awl held = heldAwl(player);
        if (held == null || data.get(pos, face) != null) return false;
        WorksTerrain terrain = new WorksTerrain(level);
        var groove = (java.util.function.Predicate<com.jams.relicforge.core.rune.works.Cell.Face>) f -> {
            Inscription other = data.get(WorksTerrain.pos(f.cell()), WorksTerrain.dir(f.side()));
            return other != null && other.owner.equals(player.getUUID()) && other.worksRole() != null && other.worksRole().groove();
        };
        var links = com.jams.relicforge.core.rune.works.Grooves.links(WorksTerrain.face(pos, face), groove, terrain);
        if (links.isEmpty()) return false;
        if (!mayCarve(player, level, pos)) {
            bar(player, Component.translatable("message.relicforge.rune.not_here"));
            return true;
        }
        var from = links.get(0);
        Inscription source = data.get(WorksTerrain.pos(from.cell()), WorksTerrain.dir(from.side()));
        if (!source.strokes.stream().allMatch(st -> { var r = RelicContent.runes().read(st); return r != null && held.cuts(r); })) return false;
        Inscription ins = new Inscription(player.getUUID(), held);
        ins.strokes.addAll(source.strokes);
        ins.changed();
        data.put(pos, face, ins);
        player.getMainHandItem().hurtAndBreak(1, player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.8f, 1.1f);
        sync(level, pos, face);
        return true;
    }

    static void bar(ServerPlayer player, Component msg) {
        player.displayClientMessage(msg.copy().withStyle(ChatFormatting.GRAY), true);
    }

    // --- keeping clients in step ----------------------------------------------------------------

    /** The colour Mana shows in a works face's grooves (Runeworks). */
    static final int MANA_COLOUR = 0x5FB4FF;
    /** The colour a trough's groove shows (Runeworks step 3). */
    static final int TROUGH_COLOUR = 0x2FA88E;

    static InscriptionSyncPacket.Entry entry(ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        if (ins == null) return new InscriptionSyncPacket.Entry(pos.asLong(), (byte) face.get3DDataValue(), "", 0f, 0, false, 0, false, (byte) 0, 0, "");
        var role = ins.worksRole();
        float fill = (float) Math.min(1, ins.charge / (role == null ? SlatePanel.MAX_CHARGE[ins.awl.rank()] : WorksRuntime.cap(ins)));
        int colour = focusColor(ins.focus);
        int size = 0;
        if (role != null) {
            // A module's Mana shows blue in its keystone; a conduit always runs blue; channels and ports stay bare.
            // A trough runs sea green, for fluid.
            if (role == com.jams.relicforge.core.rune.works.Works.Role.CONDUIT || role == com.jams.relicforge.core.rune.works.Works.Role.TROUGH) fill = 1;
            colour = role == com.jams.relicforge.core.rune.works.Works.Role.MODULE || role == com.jams.relicforge.core.rune.works.Works.Role.CONDUIT
                    ? MANA_COLOUR : role == com.jams.relicforge.core.rune.works.Works.Role.TROUGH ? TROUGH_COLOUR : 0;
            if (ins.module != null && ins.module.shape != null && ins.module.shape.ok()) size = ins.module.shape.size();
            // A port's size is its numeral (writ language), carved beside its rune.
            if (role.port()) size = WorksRuntime.numeral(ins);
        }
        // The House's carvings (the Research Floor) are lit in the building's mood, not by charge.
        if (ins.house()) {
            int[] look = com.jams.relicforge.secret.HouseRunes.look(level, pos, face);
            colour = look[0];
            fill = look[1] / 100f;
        }
        var r = ins.compiled();
        boolean hidden = r.program() != null && r.program().mods().hidden();
        // A Muffle rune on a module's keystone: clients hear nothing from the box its module fills (its keystone alone till it forms).
        boolean muffled = role == com.jams.relicforge.core.rune.works.Works.Role.MODULE && r.program() != null && r.program().mods().muffled();
        BlockPos lo = pos, hi = pos;
        if (muffled && ins.module != null && ins.module.shape != null && ins.module.shape.ok()) {
            for (var set : List.of(ins.module.shape.blocks(), ins.module.shape.space())) {
                for (var c : set) {
                    lo = new BlockPos(Math.min(lo.getX(), c.x()), Math.min(lo.getY(), c.y()), Math.min(lo.getZ(), c.z()));
                    hi = new BlockPos(Math.max(hi.getX(), c.x()), Math.max(hi.getY(), c.y()), Math.max(hi.getZ(), c.z()));
                }
            }
        }
        return new InscriptionSyncPacket.Entry(pos.asLong(), (byte) face.get3DDataValue(), ins.encoded(), fill, colour,
                hidden, ins.owner.hashCode(), Turrets.is(level, pos, face, ins), role == null ? 0 : role.code(), size,
                ins.house() ? com.jams.relicforge.secret.HouseRunes.encodedWrit(level, ins) : WritService.encoded(ins),
                muffled, lo.asLong(), hi.asLong());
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
        WorksRuntime.broke(level, event.getPos());
        lose(level, event.getPos());
    }

    /** Blown up: the carvings on every block the blast takes are lost too. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExplode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (BlockPos pos : event.getAffectedBlocks()) {
            WorksRuntime.broke(level, pos);
            lose(level, pos);
        }
    }

    /**
     * Audit 2026-10-25 (P3, Runeworks finding 16): a piston won't push or break a carved block, as the shove rune
     * won't; its carving, focus and buffers would be left on air.
     */
    @SubscribeEvent
    public static void onPiston(net.minecraftforge.event.level.PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        InscriptionData data = InscriptionData.get(level);
        if (data.isEmpty()) return;
        var helper = event.getStructureHelper();
        if (helper == null || !helper.resolve()) return;
        for (List<BlockPos> list : List.of(helper.getToPush(), helper.getToDestroy())) {
            for (BlockPos p : list) if (carved(data, p)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private static boolean carved(InscriptionData data, BlockPos pos) {
        for (Direction d : Direction.values()) if (data.get(pos, d) != null) return true;
        return false;
    }

    /** A block set where a carved one was (it went some way no event saw): the old carving is gone. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level) lose(level, event.getPos());
    }

    /** Takes every carving off this block (it's gone, or changed into something else). */
    public static void lose(ServerLevel level, BlockPos pos) {
        List<InscriptionData.Face> lost = InscriptionData.get(level).removeAll(pos);
        boolean trap = false;
        for (InscriptionData.Face f : lost) {
            trap |= f.inscription().wild() && !f.inscription().focus.isEmpty() && !f.inscription().strokes.isEmpty();
            WorksRuntime.spill(level, pos, f.inscription());
            // A wild trap's relic comes out only by awl (rf158): break or blast its stone and the relic is lost with it.
            if (!f.inscription().focus.isEmpty() && !f.inscription().wild()) Block.popResource(level, pos, f.inscription().focus);
            sync(level, pos, f.face());
            ArrayRuntime.front(level, pos, f.face());
        }
        // A wild trap broken or blasted instead of disarmed: whoever was sent to disarm it has failed.
        if (trap) com.jams.relicforge.blight.LedgerErrands.trapLost(level, pos);
        WritService.lose(level, pos);
    }
}
