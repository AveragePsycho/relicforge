package com.jams.relicforge.secret;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Verb;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SealPanelPacket;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Answering seals in game (secrets step 6, core.secret.SealRules). A shut lift is a seal's site: pressing it shows its
 * House Script panel (a key for every glyph, a row of lamps, one per Fact still wanted, lit as they're answered);
 * hitting it knocks. A right line or pattern lights a lamp with a heavy clunk, a wrong one gets a dry creak; nothing is
 * ever said. The last Fact opens the seal for everyone: a far-off lock giving way, heard world-wide, and a Finding for
 * whoever stood at the site.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Seals {
    private Seals() {}

    /** Players within this of the site share the Finding when it opens. */
    static final double THERE = 24;

    /** The site a block is, or null. A release valve is one only for the Hive culture's cell. */
    @Nullable
    static SealRules.Site site(net.minecraft.world.level.Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.is(ModBlocks.STAFF_LIFT.get())) return SealRules.Site.STAFF_LIFT;
        if (s.is(ModBlocks.SERVICE_LIFT.get())) return SealRules.Site.SERVICE_LIFT;
        if (s.is(ModBlocks.LOUNGE_DOOR.get()) && !Lounge.inside(level, pos)) return SealRules.Site.LOUNGE_DOOR;
        if (s.is(ModBlocks.HEAD_PORTRAIT.get())) return SealRules.Site.HEAD;
        if (s.is(ModBlocks.THIN_WALL.get())) return SealRules.Site.THIN;
        if (s.is(ModBlocks.CONTAINMENT_VALVE.get()) && level.getBlockEntity(pos) instanceof ContainmentValveBlockEntity v
                && v.cell >= 0 && v.cell < com.jams.relicforge.core.secret.ResearchPlan.PLAN.cells.size()
                && com.jams.relicforge.core.secret.ResearchPlan.PLAN.cells.get(v.cell).specimen() == com.jams.relicforge.core.secret.ResearchPlan.Specimen.HIVE)
            return SealRules.Site.VALVE;
        if (s.is(ModBlocks.VAULT_DOOR.get())) return com.jams.relicforge.withheld.Vaults.site(level, lower(s, pos));   // the Withheld Index
        return DeepSeals.site(level, pos, s);   // step 10: the deep layer's sites
    }

    /** The block a site's state is kept on: a lift's lower half, a valve itself. */
    static BlockPos lower(BlockState s, BlockPos pos) {
        return s.hasProperty(StaffLiftBlock.HALF) && s.getValue(StaffLiftBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    /** Whether a site still has a shut seal answered at it. */
    public static boolean shut(MinecraftServer server, SealRules.Site site) {
        return !SealRules.at(WorldSecrets.web(server), site, WorldSecrets.openSeals(server)).isEmpty();
    }

    /** {@code p} pressed a shut site at {@code lower}: its panel. */
    public static void panel(ServerPlayer p, BlockPos lower, SealRules.Site site) {
        if (Sampler.is(p.level())) {   // the Sampler's stations (rf675)
            Sampler.panel(p, lower);
            return;
        }
        int[] lamps = lamps(p.server, site);
        boolean keys = SealRules.keys(WorldSecrets.web(p.server), site, WorldSecrets.answered(p.server), WorldSecrets.openSeals(p.server));
        // Final review Q1 A: the stamps of the seals answered here, pressed into the plate.
        SecretWeb w = WorldSecrets.web(p.server);
        int[] stamps = SealRules.at(w, site, WorldSecrets.openSeals(p.server)).stream()
                .mapToInt(s -> com.jams.relicforge.core.secret.SealStamps.stamp(w.seed, s.id())).toArray();
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new SealPanelPacket(lower, lamps[0], lamps[1], keys, new int[0], stamps));
        p.serverLevel().playSound(null, lower, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4f, 0.6f);
    }

    /** {Facts wanted at the site, how many of them are answered}. */
    static int[] lamps(MinecraftServer server, SealRules.Site site) {
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> answered = WorldSecrets.answered(server);
        int all = 0, lit = 0;
        for (SecretWeb.Seal s : SealRules.at(w, site, WorldSecrets.openSeals(server))) {
            for (int f : s.facts()) {
                all++;
                if (answered.contains(f)) lit++;
            }
        }
        return new int[] {all, lit};
    }

    /** A line entered on the panel at {@code lower}. */
    public static void entered(ServerPlayer p, BlockPos lower, int[] glyphs) {
        ServerLevel level = p.serverLevel();
        if (p.distanceToSqr(Vec3.atCenterOf(lower)) > 6 * 6 || glyphs.length == 0 || glyphs.length > 12) return;
        if (level.getBlockState(lower).is(ModBlocks.LOUNGE_VENDOR.get())) {   // the Staff Lounge's vendor takes words
            Lounge.buy(p, lower, glyphs);
            Lounge.vendor(p, lower);
            return;
        }
        if (level.getBlockEntity(lower) instanceof HouseSignBlockEntity hs && hs.kind == com.jams.relicforge.core.secret.Signage.Kind.CALL) {
            Acts.called(p, lower, glyphs);   // a lift's call plate (audit Q6 A)
            return;
        }
        if (Sampler.is(level)) {
            Sampler.tryAnswer(p, lower, glyphs, false);
            Sampler.panel(p, lower);
            return;
        }
        SealRules.Site site = site(level, lower);
        if (site == null) site = DeepSeals.held(p, lower);   // a panel opened on a journal page
        if (site == null) return;
        tryAnswer(p, lower, site, glyphs, false);
        panel(p, lower, site);
    }

    /** Checks an answer at a site; lights a lamp (and maybe opens the seal) or creaks. */
    static void tryAnswer(ServerPlayer p, BlockPos lower, SealRules.Site site, int[] entered, boolean knocked) {
        MinecraftServer server = p.server;
        SecretWeb w = WorldSecrets.web(server);
        ServerLevel level = p.serverLevel();
        int f = SealRules.match(w, site, entered, knocked, WorldSecrets.answered(server), WorldSecrets.openSeals(server));
        // A thin wall is only thin at its hour.
        if (site == SealRules.Site.THIN && !SealSites.thinNow(server, level, lower)) f = -1;
        if (f < 0) {
            level.playSound(null, lower, com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.BLOCKS, 0.6f, 0.5f);
            return;
        }
        WorldSecrets.answer(server, f);
        com.jams.relicforge.journey.Journeys.touch(p, "seal_answer");
        Casebook.answered(p, w, w.facts.get(f));   // final review 3
        // Step 9: noted for its Echo.
        Echoes.act(p, w.facts.get(f).seal(), knocked ? com.jams.relicforge.core.secret.Echo.Kind.KNOCK : com.jams.relicforge.core.secret.Echo.Kind.PANEL, entered);
        level.playSound(null, lower, com.jams.relicforge.secret.BuildingSounds.LATCH, SoundSource.BLOCKS, 1.0f, 0.5f);
        SecretWeb.Seal seal = w.seals.get(w.facts.get(f).seal());
        if (SealRules.complete(seal, WorldSecrets.answered(server))) open(server, seal, level, lower);
    }

    /**
     * "A working lab" step 5 (M8 A): a Seared Lens pressed to the shut site at {@code pos} burns through one of its seal's
     * lamps (a Fact answered as if entered), and the seal gives if that was its last. Never the Hive cell's valve. Returns
     * whether it burnt anything.
     */
    public static boolean burn(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        BlockPos lower = lower(level.getBlockState(pos), pos);
        SealRules.Site site = site(level, lower);
        if (site == null || site == SealRules.Site.VALVE) return false;
        MinecraftServer server = p.server;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> answered = WorldSecrets.answered(server);
        for (SecretWeb.Seal seal : SealRules.at(w, site, WorldSecrets.openSeals(server))) {
            for (int f : seal.facts()) {
                if (answered.contains(f) || !WorldSecrets.answer(server, f)) continue;
                SceneFx.play(level, SceneVerb.SEEP, SceneLook.HOUSE_INK, new Vec3(lower.getX() + 0.5, lower.getY() + 1, lower.getZ() + 0.5), 0.6f, 10); // was FLAME
                level.playSound(null, lower, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1f, 0.7f);
                level.playSound(null, lower, com.jams.relicforge.secret.BuildingSounds.LATCH, SoundSource.BLOCKS, 1.0f, 0.5f);
                if (SealRules.complete(seal, WorldSecrets.answered(server))) open(server, seal, level, lower);
                else panel(p, lower, site);
                return true;
            }
        }
        return false;
    }

    /** The seal gives way: open for everyone, heard by everyone, a Finding for those who stood there. */
    static void open(MinecraftServer server, SecretWeb.Seal seal, ServerLevel level, BlockPos at) {
        List<ServerPlayer> there = new ArrayList<>();
        for (ServerPlayer o : level.players()) if (!o.isSpectator() && o.distanceToSqr(Vec3.atCenterOf(at)) <= THERE * THERE) there.add(o);
        Set<String> names = new LinkedHashSet<>();
        for (ServerPlayer o : there) names.add(o.getGameProfile().getName());
        if (!WorldSecrets.openSeal(server, seal.id(), String.join(", ", names))) return;
        Echoes.record(server, seal.kind().name(), seal.id(), level, at, there, List.of());
        DeepSeals.opened(server, seal, level, at, there);   // step 10
        Echoes.sendIncidents(server, null);   // the carriers pass: Binder bars behind this seal can show now
        SkyGlyphs.send(server, null);         // and sky lines
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            o.playNotifySound(com.jams.relicforge.secret.BuildingSounds.BOLT, SoundSource.AMBIENT, 0.6f, 0.3f);
            o.playNotifySound(com.jams.relicforge.secret.BuildingSounds.TOLL, SoundSource.AMBIENT, 0.4f, 0.5f);
        }
        level.playSound(null, at, com.jams.relicforge.secret.BuildingSounds.HUM_BACK, SoundSource.BLOCKS, 1.0f, 0.6f);
        String kind = seal.kind().name().toLowerCase(java.util.Locale.ROOT);
        for (ServerPlayer o : there) {
            Set<Qualifier> qs = EnumSet.noneOf(Qualifier.class);
            Set<String> tags = new LinkedHashSet<>(Set.of("secret"));
            com.jams.relicforge.research.ResearchEvents.snapshot(o, qs, tags, false);
            com.jams.relicforge.advancement.CodeAdvancements.award(o, "incidents/" + kind);
            com.jams.relicforge.journey.Journeys.touch(o, "seal_opened");   // step 9: the Incidents divider
            Casebook.pin(o, seal.kind(), WorldSecrets.of(server).roll());   // final review Q3 A: a service pin
            com.jams.relicforge.research.Research.observe(o, new Deed(Verb.ACHIEVE, "seal:" + kind, "a seal of the building",
                    40 + 30 * seal.kind().layer, -1, com.jams.relicforge.research.Research.level(o), qs, tags, there.size(), 1));
        }
    }

    // --- knocking ------------------------------------------------------------------------------------

    /** Knocks being knocked: by player, the site and the knocks' times. */
    private static final Map<UUID, Knocking> KNOCKS = new HashMap<>();

    private record Knocking(BlockPos lower, SealRules.Site site, List<Long> times) {}

    @SubscribeEvent
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) return;
        BlockState s = p.level().getBlockState(event.getPos());
        BlockPos lower = lower(s, event.getPos());
        if (s.is(ModBlocks.THIN_WALL.get()) && p.level().getBlockState(lower.below()).is(ModBlocks.THIN_WALL.get())) lower = lower.below();
        SealRules.Site site = site(p.level(), lower);
        // Step 10: an anvil is struck even once its canon seal is open (the rhythm readies a canon forging).
        if (Sampler.is(p.level()) ? site == null || !Sampler.knockable(p.serverLevel(), lower)
                : site == null || !shut(p.server, site) && !(site == SealRules.Site.ANVIL && DeepSeals.canonOpen(p.server))) return;
        long now = p.level().getGameTime();
        Knocking k = KNOCKS.get(p.getUUID());
        if (k == null || !k.lower().equals(lower)) {
            k = new Knocking(lower, site, new ArrayList<>());
            KNOCKS.put(p.getUUID(), k);
        }
        if (!k.times().isEmpty() && now - k.times().get(k.times().size() - 1) < 3) return;   // one knock per swing
        k.times().add(now);
        boolean lift = site == SealRules.Site.STAFF_LIFT || site == SealRules.Site.SERVICE_LIFT || site == SealRules.Site.LOUNGE_DOOR;
        if (site == SealRules.Site.ANVIL) p.level().playSound(null, lower, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.25f, 1.6f);
        else p.level().playSound(null, lift ? lower.above() : lower, com.jams.relicforge.secret.BuildingSounds.BOLT, SoundSource.BLOCKS, 0.5f, 1.3f);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || KNOCKS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        var it = KNOCKS.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Knocking k = e.getValue();
            if (p == null) {
                it.remove();
                continue;
            }
            long last = k.times().get(k.times().size() - 1);
            if (p.level().getGameTime() - last < SealRules.PATTERN_END) continue;
            it.remove();
            if (k.times().size() < 2) continue;
            int[] groups = SealRules.group(k.times());
            if (Sampler.is(p.level())) Sampler.tryAnswer(p, k.lower(), groups, true);
            else if (shut(server, k.site())) tryAnswer(p, k.lower(), k.site(), groups, true);
            else if (k.site() == SealRules.Site.ANVIL) DeepSeals.struck(p, k.lower(), groups);
        }
    }

    /** What the Hall of Records calls each seal (history only: shown after its season is over). */
    static String hallName(com.jams.relicforge.core.secret.SealKind k) {
        return switch (k) {
            case RESEARCH_DOOR -> "the Staff Lift";
            case OFF_PLAN_DOOR -> "the service lift";
            case STAFF_LOUNGE -> "the Staff Lounge";
            case SKY_HATCH -> "the Sky Hatch";
            case BREACH_WORD -> "the Breach word";
            case ARCHIVIST_NAME -> "the Archivist's name";
            case HEAD_WEAKNESS -> "a Head's weakness";
            case THIN_PLACE -> "a thin place";
            case CANON_RECIPE -> "a canon recipe";
            case UNWRITTEN_GLYPHS -> "the unwritten glyphs";
            case NAMED_ALLOY -> "a named alloy";
            case HIDDEN_BREW -> "a hidden brew";
            case THE_AUTHOR -> "the author";
            case HIVE_CELL -> "the Hive culture's cell";
            case VAULT_DOME -> "the Dome Footing";
            case VAULT_RENOVATION -> "the Renovation";
            case VAULT_BLIND_MAIN -> "the Blind Main";
            case VAULT_KNOT -> "the Unwoven Knot";
            case VAULT_BATHYSPHERE -> "the Bathysphere";
            case VAULT_LINE -> "the Decommissioned Line";
            case VAULT_CELL_ZERO -> "Cell Zero";
            case VAULT_DRAWER -> "the Unfiled Drawer";
        };
    }

    /** The closing season's seals for its Hall of Records: "seal|by|seal|hour" in the order opened, then "outbreak|...". */
    public static List<String> hallLines(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        WorldSecrets d = WorldSecrets.of(server);
        SecretWeb w = WorldSecrets.web(server);
        List<Map.Entry<Integer, WorldSecrets.Opened>> opened = new ArrayList<>(d.opened().entrySet());
        opened.sort(java.util.Comparator.comparingLong(e -> e.getValue().ticks()));
        for (Map.Entry<Integer, WorldSecrets.Opened> e : opened) {
            if (e.getKey() < 0 || e.getKey() >= w.seals.size()) continue;
            String by = e.getValue().by().isEmpty() ? "?" : e.getValue().by().replace("|", "");
            out.add("seal|" + by + "|" + hallName(w.seals.get(e.getKey()).kind()) + "|" + e.getValue().ticks() / 72000);
        }
        String[] r = Containment.released(server);
        if (r != null) out.add("outbreak|" + (r[0].isEmpty() ? "no one" : r[0].replace("|", "")) + "|the Hive culture|" + r[1]);
        return out;
    }

    /** For the admin command: a Fact answered as if at its site. */
    public static boolean answerForTest(ServerPlayer p, int fact) {
        SecretWeb w = WorldSecrets.web(p.server);
        if (fact < 0 || fact >= w.facts.size()) return false;
        WorldSecrets.answer(p.server, fact);
        SecretWeb.Seal seal = w.seals.get(w.facts.get(fact).seal());
        if (SealRules.complete(seal, WorldSecrets.answered(p.server))) open(p.server, seal, p.serverLevel(), p.blockPosition());
        return true;
    }
}
