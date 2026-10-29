package com.jams.relicforge.research;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Ledger;
import com.jams.relicforge.core.blight.ledger.Renown;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Dossier;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.Inquiry;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.core.research.Writeup;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ResearchPacket;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.StatService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Research (rf398, research-titles/research-titles-design.md): the Ledger's notes on what players do. Deeds come in
 * through {@link #observe} (from {@link ResearchEvents} and the mod's own milestones); each is scored against the player's
 * own level and history ({@link Dossier#record}), paid from their research fund as a Research Satchel, and may earn a
 * title. Titles are worn as artifact pieces ({@link TitleLoadout}) and shown after the name ({@link TitleNames}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Research {
    private Research() {}

    /** Ticks after a cheat-ish command (gamemode, give, effect...) during which deeds don't count. */
    static final int CHEAT_GRACE = 60 * 20;
    /** How often owed research is paid out, and conducts are checked, per player (ticks). */
    static final int PAY_EVERY = 100;

    private static final Map<UUID, Long> CHEATED = new HashMap<>();

    /**
     * The level research reads: the highest a player has ever reached (New Leaf), so a page turned back to level 1
     * keeps its fund and is never paid as an under-levelled newcomer (nor stood in PvP as one).
     */
    public static int level(ServerPlayer p) {
        return com.jams.relicforge.spatial.SpatialCore.get(p).map(c -> c.stats().peak()).orElseGet(() -> Assimilation.levelFor(StatService.xp(p)));
    }

    /** The player's own seed: their lines of inquiry and their titles' rolls come from it. */
    public static long seed(ServerPlayer p) {
        return Seeds.combine(RelicContent.worldSalt(p.server), Seeds.combine(p.getUUID().getMostSignificantBits(), p.getUUID().getLeastSignificantBits()));
    }

    public static int renownRank(ServerPlayer p) {
        return Renown.rank(Ledger.renown(p));
    }

    public static long day(MinecraftServer server) {
        return server.overworld().getDayTime() / 24000 + 1;
    }

    /**
     * Whether deeds count for this player now (not in creative, not just after a cheat). Never for a stand-in (a Rune
     * Array's caster, another mod's machine): only a player's own doing earns research and titles.
     */
    public static boolean counts(ServerPlayer p) {
        if (p instanceof net.minecraftforge.common.util.FakePlayer || p.isCreative() || p.isSpectator()) return false;
        Long at = CHEATED.get(p.getUUID());
        return at == null || p.server.overworld().getGameTime() - at > CHEAT_GRACE;
    }

    /** A deed: score it, pay it, maybe a title; tell the player. */
    public static Dossier.Outcome observe(ServerPlayer p, Deed d) {
        return observe(p, d, false);
    }

    /** {@code test}: from /relicforge research deed, counted even in creative or with research off. */
    static Dossier.Outcome observe(ServerPlayer p, Deed d, boolean test) {
        if (p instanceof net.minecraftforge.common.util.FakePlayer) return null;
        if (!test && (!counts(p) || !com.jams.relicforge.config.ServerConfig.research())) return null;
        MinecraftServer server = p.server;
        d = com.jams.relicforge.archivist.Cured.deed(p, d);
        // New Leaf, Lost: deeds in the Backrooms pay double.
        if (com.jams.relicforge.leaf.NewLeaf.walks(p, com.jams.relicforge.core.leaf.Path.LOST) && com.jams.relicforge.backrooms.Backrooms.inside(p.level()))
            d = new Deed(d.verb(), d.subject(), d.subjectName(), d.base() * 2, d.targetLevel(), d.playerLevel(), d.qualifiers(), d.tags(), d.party(),
                    d.legitimacy(), d.gap());
        ResearchData data = ResearchData.of(server);
        Dossier dz = data.dossier(p.getUUID());
        dz.fundScale = com.jams.relicforge.leaf.LeafEchoes.inkwell(p); // New Leaf, Deep Inkwell
        long now = server.overworld().getGameTime(), day = day(server);
        String place = p.level().dimension().location().toString();
        Writeup w = Writeup.of(d);
        Dossier.Outcome o = dz.record(d, now, seed(p), renownRank(p), RelicContent.titles(), sig -> !data.firstSignatures.contains(sig),
                w.encode(), day, place);
        data.setDirty();
        if (o == null || !o.notable()) return o;
        com.jams.relicforge.leaf.ascend.AscendHooks.found(p, o.grade().atLeast(Grade.FINDING), o.earned() != null, o.grown() != null); // the Ascendancies' trials
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/finding");
        com.jams.relicforge.leaf.NewLeaf.lean(p, com.jams.relicforge.core.leaf.Echo.Family.LORE, com.jams.relicforge.core.leaf.Leaves.LEAN_FINDING); // New Leaf: what this run leans on
        if (o.grade() == Grade.LEGEND) com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/legend");
        // Audit 2026-10-25 (P1, Q4 A): after the finale, a late joiner's first boss deed of note pays a little Ink and Vellum.
        if (o.grade().atLeast(Grade.DISCOVERY) && d.allTags().contains("boss")) com.jams.relicforge.archivist.setpieces.SetPieces.lateDeed(p);
        if (o.earned() != null && o.earned().first()) {
            data.firstSignatures.add(o.earned().signature());
            data.firsts.add(0, new ResearchData.First(o.earned().signature(), o.earned().name(), p.getGameProfile().getName(), day));
            while (data.firsts.size() > ResearchData.FIRSTS_SHOWN) data.firsts.remove(data.firsts.size() - 1);
        }
        if (o.bag() != null) give(p, ResearchSatchelItem.create(o.bag(), d.tags(), w.encode(), Seeds.combine(seed(p), now), p));
        // The slip of paper sliding in. P4: it carries the title and the debt itself, so no chat repeats them.
        CompoundTag toast = new CompoundTag();
        toast.putString("Kind", "toast");
        toast.putString("Grade", o.grade().id());
        toast.putString("Deed", w.encode());
        toast.putBoolean("Owed", o.owed() > 0);
        if (o.earned() != null) toast.putString("Title", o.earned().name());
        else if (o.grown() != null) {
            toast.putString("Title", o.grown().name());
            toast.putBoolean("Grown", true);
        }
        send(p, toast);
        p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9f, 1.2f);
        if (o.grade().atLeast(Grade.DISCOVERY)) p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.6f, 1.3f);
        if (o.earned() != null) {
            // P4 (Q25 A): only a Mythic-rank first goes to the whole server; the Ledger's Firsts list keeps the rest.
            if (o.earned().first() && o.earned().rank() == com.jams.relicforge.core.relic.Rarity.MYTHIC)
                server.getPlayerList().broadcastSystemMessage(Component.translatable("research.relicforge.first_broadcast",
                        p.getDisplayName(), Component.literal(o.earned().name()).withStyle(ChatFormatting.GOLD)), false);
            if (o.earned().rank() == com.jams.relicforge.core.relic.Rarity.MYTHIC) com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/title_mythic");
            titlesChanged(p);
        } else if (o.grown() != null) {
            titlesChanged(p);
            if (o.grown().rank() == com.jams.relicforge.core.relic.Rarity.MYTHIC) com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/title_mythic");
        }
        if (o.closed() != null) {
            p.displayClientMessage(Component.translatable("research.relicforge.inquiry_closed",
                    Component.translatable(Inquiry.byId(o.closed()).langKey())).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
        }
        return o;
    }

    static void give(ServerPlayer p, net.minecraft.world.item.ItemStack stack) {
        ItemHandlerHelper.giveItemToPlayer(p, stack);
    }

    static void send(ServerPlayer p, CompoundTag t) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new ResearchPacket(t));
    }

    /** A title was earned, grown or swapped: the loadout, the name and the client's copy follow. */
    public static void titlesChanged(ServerPlayer p) {
        TitleOddities.forget(p.getUUID());
        TitleMarks.forget(p.getUUID());
        SpatialCore.get(p).ifPresent(SpatialCore::markArtifactsDirty);
        sendSelf(p);
        TitleNames.refresh(p);
        if (!wearing(p).isEmpty()) com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/title");
    }

    /** The player's own worn titles, for the client's loadout (its tooltips and numbers). */
    public static void sendSelf(ServerPlayer p) {
        Dossier dz = ResearchData.of(p.server).peek(p.getUUID());
        CompoundTag t = new CompoundTag();
        t.putString("Kind", "self");
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        if (dz != null) for (Title x : dz.wearing(renownRank(p), extraSlots(p))) l.add(ResearchData.title(x));
        t.put("Worn", l);
        send(p, t);
    }

    /** The titles worn by the player now, within their Renown's slots (empty if none). */
    public static List<Title> wearing(ServerPlayer p) {
        Dossier dz = ResearchData.of(p.server).peek(p.getUUID());
        return dz == null ? List.of() : dz.wearing(renownRank(p), extraSlots(p));
    }

    /** New Leaf, Many Names: the slots past the Renown ones (1 with the Echo). */
    public static int extraSlots(ServerPlayer p) {
        return com.jams.relicforge.leaf.NewLeaf.has(p, com.jams.relicforge.core.leaf.Echo.MANY_NAMES) ? 1 : 0;
    }

    /** New Leaf, Many Names: the key of the title in the Echo's slot (the last open one), whose boon runs at half; "" if none. */
    public static String faintKey(ServerPlayer p) {
        if (extraSlots(p) == 0) return "";
        Dossier dz = ResearchData.of(p.server).peek(p.getUUID());
        int i = Dossier.slots(renownRank(p));
        return dz == null || i >= dz.worn.size() ? "" : dz.worn.get(i);
    }

    /** Every title the player holds, worn or not (New Leaf, Hollow: all their quirks show). */
    public static List<Title> held(ServerPlayer p) {
        Dossier dz = ResearchData.of(p.server).peek(p.getUUID());
        return dz == null ? List.of() : List.copyOf(dz.titles);
    }

    /** What the Ledger's Research and Titles pages show {@code p} (the client puts the words in). */
    public static com.jams.relicforge.core.research.ResearchPage page(ServerPlayer p) {
        ResearchData data = ResearchData.of(p.server);
        Dossier dz = data.dossier(p.getUUID());
        dz.fundScale = com.jams.relicforge.leaf.LeafEchoes.inkwell(p); // New Leaf, Deep Inkwell
        long now = p.server.overworld().getGameTime();
        int lvl = level(p), rank = renownRank(p);
        dz.start(seed(p), lvl, now);
        dz.refill(now, lvl);
        int slots = Dossier.slots(rank, extraSlots(p));
        List<Long> ready = new java.util.ArrayList<>();
        for (int i = 0; i < slots; i++)
            ready.add(dz.canSwap(i, now) ? 0L : Dossier.SWAP_COOLDOWN - (now - dz.swappedAt.get(i)));
        java.util.Map<String, Boolean> awake = new java.util.HashMap<>();
        com.jams.relicforge.core.research.Conduct.State state = TitleLoadout.state(p);
        for (Title t : dz.titles) awake.put(t.key(), TitleLoadout.awake(RelicContent.titles().get(t.theme()), state));
        List<com.jams.relicforge.core.research.ResearchPage.FirstNote> firsts = new java.util.ArrayList<>();
        for (ResearchData.First f : data.firsts())
            firsts.add(new com.jams.relicforge.core.research.ResearchPage.FirstNote(f.title(), f.player(), f.day()));
        // Backrooms PvP: Notice and Grievances are margin notes among the lines of inquiry.
        List<String> margin = new java.util.ArrayList<>(dz.inquiries);
        margin.addAll(com.jams.relicforge.pvp.PvpKills.notes(p));
        return new com.jams.relicforge.core.research.ResearchPage(dz.fund, com.jams.relicforge.core.research.Fund.capacity(lvl, dz.fundScale), dz.owed,
                margin, dz.findings, dz.titles, dz.worn, slots, ready, awake, firsts, java.util.Map.of(), java.util.Map.of());
    }

    /** From the Ledger's Titles page: put a title in a slot (or "" to empty it). */
    public static void wear(ServerPlayer p, int slot, String key) {
        ResearchData data = ResearchData.of(p.server);
        Dossier dz = data.dossier(p.getUUID());
        long now = p.server.overworld().getGameTime();
        if (dz.wear(slot, key, renownRank(p), extraSlots(p), now)) {
            data.setDirty();
            titlesChanged(p);
            p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.9f);
        } else {
            p.displayClientMessage(Component.translatable("research.relicforge.swap_wait"), true);
        }
    }

    // --- owed research, conducts ------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (p.tickCount % PAY_EVERY != 37) return;
        ResearchData data = ResearchData.of(p.server);
        Dossier dz = data.peek(p.getUUID());
        if (dz == null) return;
        dz.fundScale = com.jams.relicforge.leaf.LeafEchoes.inkwell(p);
        long now = p.server.overworld().getGameTime();
        if (dz.owed > 0) {
            Grade g = dz.payOwed(now, level(p));
            data.setDirty();
            if (g != null) {
                give(p, ResearchSatchelItem.create(g, dz.owedTags, "", Seeds.combine(seed(p), now), p));
                p.displayClientMessage(Component.translatable("research.relicforge.owed_paid",
                        Component.translatable(g.langKey()).withStyle(s -> s.withColor(g.colour & 0xFFFFFF))).withStyle(ChatFormatting.GRAY), true);
                p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9f, 1.2f);
            }
        }
    }

    /** Before rf568 a Rune Array's stand-in could be paid research: its dossier and Firsts are struck off. */
    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        ResearchData.of(event.getServer()).forgetStandIns(event.getServer());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        ResearchData data = ResearchData.of(p.server);
        data.dossier(p.getUUID()).fundScale = com.jams.relicforge.leaf.LeafEchoes.inkwell(p);
        data.dossier(p.getUUID()).start(seed(p), level(p), p.server.overworld().getGameTime());
        data.setDirty();
        sendSelf(p);
        TitleNames.refresh(p);
        TitleNames.sendAll(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CHEATED.remove(event.getEntity().getUUID());
        ResearchEvents.forget(event.getEntity().getUUID());
    }

    /** A cheat-ish command run by a player: their deeds don't count for a minute. */
    @SubscribeEvent
    public static void onCommand(CommandEvent event) {
        if (!(event.getParseResults().getContext().getSource().getEntity() instanceof ServerPlayer p)) return;
        String in = event.getParseResults().getReader().getString().trim();
        if (in.startsWith("/")) in = in.substring(1);
        for (String c : List.of("gamemode", "give", "effect", "tp", "teleport", "kill", "summon", "attribute", "item", "xp", "experience",
                "relicforge")) {
            if (in.startsWith(c + " ") || in.equals(c)) {
                // The research test commands are exempt: they exist to test this.
                if (c.equals("relicforge") && in.startsWith("relicforge research")) return;
                CHEATED.put(p.getUUID(), p.server.overworld().getGameTime());
                return;
            }
        }
    }
}
