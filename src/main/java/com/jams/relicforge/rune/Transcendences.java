package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.rank.EmpyreanArray;
import com.jams.relicforge.core.rank.Transcendence;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.WorksPanel;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.ApotheosisBeamPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.transcend.Deeds;
import com.jams.relicforge.transcend.TranscendenceData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Apotheosis Engine's third mode (Transcendent, design 2A-7A, 12A): with a plain Mythic relic framed above the keystone,
 * after the Archivist is cured, at the largest crucible with its Halo, the Ladder carved up from its mouth to near the
 * lid, and four Witness Spires standing full and tithed ({@link EmpyreanArray}), the bearer kindles the rite from the
 * Works page. The Climb then draws {@link Transcendence#RITE_MANA} from the Engine's own net over at least
 * {@link Transcendence#CLIMB_SECONDS}, pausing while a Spire or pylon is dark, the Ladder is broken or Mana runs short,
 * while hostiles come for the Spires and the Ladder. At the top the Trial opens (rune.Reflections); its outcome comes
 * back as {@link #WON} or {@link #LOST} and is paid out here.
 */
final class Transcendences {
    private Transcendences() {}

    /** Works settings: the rite's state ("", climb, trial, won, lost), its seed, bearer, Mana and seconds in, its Witnesses. */
    static final String STATE = "tr_state", SEED = "tr_seed", BEARER = "tr_bearer", PAID = "tr_paid", SECS = "tr_secs",
            COMMITTED = "tr_committed", WITNESSES = "tr_witnesses", READY = "tr_ready", LADDER = "tr_ladder",
            LADDER_AT = "tr_ladder_at", NEXT_FOE = "tr_next_foe";
    static final String CLIMB = "climb", TRIAL = "trial", WON = "won", LOST = "lost";
    /** The Works page's kindle button. */
    static final String KINDLE = WorksPanel.TRANSCEND_KINDLE;
    /** White gold, as the rank shows. */
    static final int RGB = com.jams.relicforge.item.RelicItem.TRANSCENDENT_RGB;
    /** Cycles between Ladder checks (it's a tall thing to look over), and while the Climb runs. */
    private static final int LADDER_EVERY = 30, LADDER_EVERY_CLIMB = 10;
    /** Ticks between foes drawn during the Climb, at pace 1. */
    private static final int ASSAULT_GAP = 400;

    /** Whether this cycle's Engine is in Transcendence mode: a plain Mythic relic is framed, or a rite is under way. */
    static boolean handles(WorksRuntime.Node n, ItemFrame frame) {
        if (!n.ins.settings.getOrDefault(STATE, "").isEmpty()) return true;
        return seed(frame) != null;
    }

    /** The Essence its crucible may hold: more in this mode, since one rite takes {@link Transcendence#ESSENCE}. */
    static int essenceCap(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ItemFrame f = Apotheoses.seedFrame(c.level, n.pos, n.dir);
        return f != null && handles(n, f) ? Transcendence.ESSENCE : GrandRules.ESSENCE_CAP;
    }

    /** The plain Mythic relic framed above the keystone, or null. */
    static RelicGenome seed(ItemFrame frame) {
        if (frame == null || !(frame.getItem().getItem() instanceof RelicItem)) return null;
        RelicGenome g = RelicNbt.fromStack(frame.getItem()).orElse(null);
        return g != null && g.rarity() == Rarity.MYTHIC && !Transcendence.is(g) ? g : null;
    }

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n, ItemFrame frame) {
        ModuleState m = n.ins.module;
        RelicGenome g = seed(frame);
        String state = n.ins.settings.getOrDefault(STATE, "");
        if (!state.isEmpty() && (g == null || !("r" + g.seed()).equals(n.ins.settings.get(SEED)))) {
            // The seed was taken down mid-rite: its Essence goes back, the Mana drawn is spent, the Trial (if open) closes.
            if (state.equals(TRIAL)) Reflections.close(c.level, n.id);
            end(c, n, true);
            state = "";
        }
        if (g == null) {
            m.status = "works.relicforge.status.apo_seed";
            return;
        }
        if (state.equals(WON)) {
            won(c, n, frame, g);
            return;
        }
        if (state.equals(LOST)) {
            lost(c, n);
            return;
        }
        if (ArchivistState.of(c.level.getServer()).stage() != Stage.CURED) {
            m.status = "works.relicforge.status.trans_lid";
            return;
        }
        int[] size = Shapes.crucibleSize(m.shape);
        if (size[0] < Shapes.MAX_CRUCIBLE || size[1] < Shapes.MAX_CRUCIBLE_H) {
            m.status = "works.relicforge.status.trans_small";
            return;
        }
        List<BlockPos> pylons = Apotheoses.pylons(c, n);
        if (pylons.size() < GrandRules.HALO_PYLONS) {
            m.status = "works.relicforge.status.apo_halo";
            return;
        }
        int ladder = ladder(c, n, state.equals(CLIMB) ? LADDER_EVERY_CLIMB : LADDER_EVERY);
        Map<Integer, EmpyreanArray.Witness> standing = standing(c.level, n.pos);

        if (state.isEmpty()) {
            String why = Apotheoses.essence(n.ins) < Transcendence.ESSENCE ? "essence"
                    : ladder < 0 ? "ladder" : EmpyreanArray.kindles(standing);
            setReady(c, n, why == null);
            m.status = why == null ? "works.relicforge.status.trans_ready" : "works.relicforge.status.trans_" + why;
            if (why == null && m.cycle % 4 == 0) {
                c.level.sendParticles(ParticleTypes.END_ROD, frame.getX(), frame.getY(), frame.getZ(), 3, 0.2, 0.2, 0.2, 0.01);
            }
            return;
        }
        setReady(c, n, false);
        if (state.equals(TRIAL)) {
            m.status = "works.relicforge.status.trans_trial";
            beams(c, n, standing, ladderTop(c.level));
            if (!Reflections.open(c.level, n.id)) {
                // The Trial vanished without an end (a restart): it's lost, kindly.
                put(c, n, STATE, LOST);
            }
            return;
        }

        // The Climb.
        String pause = null;
        for (BlockPos p : pylons) if (Apotheoses.dark(c.level, p)) pause = "apo_dark";
        if (pause == null && ladder < 0) pause = "trans_ladder_broken";
        if (pause == null && !EmpyreanArray.allLit(standing)) {
            pause = standing.size() < Transcendence.SPIRES ? "trans_witness_lost" : "trans_witness_dark";
        }
        int top = ladderTop(c.level);
        beams(c, n, standing, top);
        assault(c, n, standing, top);
        Apotheoses.halo(c.level, pylons, pause == null);
        if (pause != null) {
            m.status = "works.relicforge.status." + pause;
            return;
        }
        double paid = WorksPanel.number(n.ins.settings.get(PAID), 0), secs = WorksPanel.number(n.ins.settings.get(SECS), 0);
        double want = Math.min(Transcendence.RITE_MANA - paid, EmpyreanArray.climbRate() * WorksRules.CYCLE_TICKS / 20.0);
        if (want > 1e-6) {
            double take = Math.min(want, n.ins.charge);
            if (take < want * 0.999) {
                m.status = "works.relicforge.status.trans_starved";
                return;
            }
            double before = n.ins.charge;
            n.ins.charge -= take;
            WorksRuntime.syncCharge(c, n, before);
            paid += take;
        }
        secs += WorksRules.CYCLE_TICKS / 20.0;
        put(c, n, PAID, Double.toString(paid));
        put(c, n, SECS, Double.toString(secs));
        double done = EmpyreanArray.climbed(paid, secs);
        m.status = "works.relicforge.status.trans_climbing";
        climbLight(c, n, done, top);
        if (done < 1) return;
        put(c, n, STATE, TRIAL);
        UUID bearer = bearer(n.ins);
        BlockPos mid = Apotheoses.middle(m);
        Reflections.begin(c.level, n.id, n.pos, n.dir, new BlockPos(mid.getX(), top, mid.getZ()), frame.getItem().copy(), bearer);
    }

    // --- the Ladder --------------------------------------------------------------------------------------

    /** The highest course the Ladder must reach: within {@link EmpyreanArray#LADDER_SLACK} of the build limit. */
    static int ladderTop(ServerLevel level) {
        return level.getMaxBuildHeight() - 1 - EmpyreanArray.LADDER_SLACK;
    }

    /**
     * The Ladder's half-width (2 to 6), or -1 when it isn't whole: a square ring of frame blocks centred on the crucible,
     * every course from just over its mouth up to {@link #ladderTop}. Looked over every {@code every} cycles; kept between.
     */
    private static int ladder(WorksRuntime.Cycle c, WorksRuntime.Node n, int every) {
        long at = (long) WorksPanel.number(n.ins.settings.get(LADDER_AT), -1);
        if (at >= 0 && n.ins.module.cycle - at < every && n.ins.module.cycle >= at) {
            return (int) WorksPanel.number(n.ins.settings.get(LADDER), -1);
        }
        int[] box = Apotheoses.box(n.ins.module);
        int cx = Math.floorDiv(box[0] + box[1], 2), cz = Math.floorDiv(box[2] + box[3], 2), y0 = box[5] + 1, y1 = ladderTop(c.level);
        int found = -1;
        for (int r = EmpyreanArray.LADDER_MIN_R; r <= EmpyreanArray.LADDER_MAX_R && found < 0; r++) {
            List<int[]> ring = EmpyreanArray.course(cx, cz, r);
            boolean whole = y1 > y0;
            for (int y = y0; y <= y1 && whole; y++) {
                for (int[] xz : ring) {
                    if (!c.terrain.frame(new Cell(xz[0], y, xz[1]))) {
                        whole = false;
                        break;
                    }
                }
            }
            if (whole) found = r;
        }
        n.ins.settings.put(LADDER, Integer.toString(found));
        n.ins.settings.put(LADDER_AT, Long.toString(n.ins.module.cycle));
        c.data.setDirty();
        return found;
    }

    // --- the Witnesses -----------------------------------------------------------------------------------

    /** The Witness Spires standing for the Engine at {@code engine}: recorded ones still carved, one per quarter. */
    static Map<Integer, EmpyreanArray.Witness> standing(ServerLevel level, BlockPos engine) {
        return EmpyreanArray.standing(witnesses(level, engine, null));
    }

    /** Every recorded Spire near the Engine (forgetting any found uncarved), as seen; with their records in {@code out}. */
    private static List<EmpyreanArray.Witness> witnesses(ServerLevel level, BlockPos engine, List<TranscendenceData.Spire> out) {
        TranscendenceData data = TranscendenceData.of(level.getServer());
        long now = level.getServer().overworld().getGameTime();
        List<EmpyreanArray.Witness> all = new ArrayList<>();
        for (TranscendenceData.Spire s : data.near(level.dimension(), engine)) {
            if (Witnesses.gone(level, s)) {
                data.forget(s.dim, s.pos);
                continue;
            }
            all.add(s.asSeen(engine, now));
            if (out != null) out.add(s);
        }
        return all;
    }

    /** The records of the Spires standing for the Engine, in the same order as {@link #standing}'s values. */
    private static List<TranscendenceData.Spire> standingRecords(ServerLevel level, BlockPos engine) {
        List<TranscendenceData.Spire> recs = new ArrayList<>();
        List<EmpyreanArray.Witness> seen = witnesses(level, engine, recs);
        List<TranscendenceData.Spire> out = new ArrayList<>();
        for (EmpyreanArray.Witness w : EmpyreanArray.standing(seen).values()) out.add(recs.get(seen.indexOf(w)));
        return out;
    }

    // --- kindling (from the Works page) ------------------------------------------------------------------

    /**
     * The bearer presses Kindle: they must be the carver or an ally; may hold no Transcendent relic already (10A); and,
     * for every Witness's house, they or a Crew-mate here with them must have struck that house's boss since their last
     * rite (4A). Refused with a thunk, never a line of text.
     */
    static void kindle(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        if (!"1".equals(ins.settings.get(READY)) || !ins.settings.getOrDefault(STATE, "").isEmpty()) {
            refuse(player);
            return;
        }
        if (!ins.owner.equals(player.getUUID()) && !Demesnes.ally(level.getServer(), ins.owner, player)) {
            refuse(player);
            return;
        }
        TranscendenceData data = TranscendenceData.of(level.getServer());
        int held = 0;
        for (TranscendenceData.Transcended t : data.transcended()) if (t.bearer().equals(player.getUUID())) held++;
        if (held >= com.jams.relicforge.config.ServerConfig.transcendentPerPlayer()) {
            refuse(player);
            return;
        }
        List<ServerPlayer> crew = com.jams.relicforge.blight.spine.Spine.presentAround(List.of(player));
        List<TranscendenceData.Spire> spires = standingRecords(level, pos);
        if (spires.size() < Transcendence.SPIRES) {
            refuse(player);
            return;
        }
        for (TranscendenceData.Spire s : spires) {
            boolean fresh = false;
            for (ServerPlayer p : crew) fresh |= Deeds.fresh(p, s.house);
            if (!fresh) {
                // A stale Tithe: its Spire's crown gutters, and the keystone thunks.
                refuse(player);
                level.sendParticles(ParticleTypes.ASH, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 30, 0.6, 0.6, 0.6, 0.02);
                return;
            }
        }
        int have = Apotheoses.essence(ins);
        if (have < Transcendence.ESSENCE) {
            refuse(player);
            return;
        }
        ins.settings.put(Apotheoses.ESSENCE, Integer.toString(have - Transcendence.ESSENCE));
        ins.settings.put(COMMITTED, Integer.toString(Transcendence.ESSENCE));
        ItemFrame frame = Apotheoses.seedFrame(level, pos, face);
        RelicGenome g = seed(frame);
        if (g == null) {
            refuse(player);
            return;
        }
        ins.settings.put(STATE, CLIMB);
        ins.settings.put(SEED, "r" + g.seed());
        ins.settings.put(BEARER, player.getUUID().toString());
        ins.settings.put(PAID, "0");
        ins.settings.put(SECS, "0");
        StringBuilder w = new StringBuilder();
        for (TranscendenceData.Spire s : spires) {
            if (w.length() > 0) w.append(',');
            w.append(s.pos.asLong());
        }
        ins.settings.put(WITNESSES, w.toString());
        ins.settings.remove(READY);
        InscriptionData.get(level).setDirty();
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 3f, 0.4f);
        level.playSound(null, pos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 1.5f, 0.6f);
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().distSqr(pos) > 96 * 96) continue;
            Juice.banner(p, Component.translatable("works.relicforge.transcend.kindled"), null, RGB, "drop_mythic");
        }
    }

    private static void refuse(ServerPlayer player) {
        Juice.sound(player, "refuse", 1f, 0.8f);
    }

    // --- endings -----------------------------------------------------------------------------------------

    /** Beaten: the seed comes down Transcendent, the Spires are spent, the deeds used, the Ledger and sky written. */
    private static void won(WorksRuntime.Cycle c, WorksRuntime.Node n, ItemFrame frame, RelicGenome g) {
        long salt = c.level.random.nextLong();
        RelicGenome up = Transcendence.ascend(g, GrandRules.readLean(n.ins.settings.get(Apotheoses.LEAN)), salt, RelicContent.pool());
        if (up == null) {
            end(c, n, true);
            return;
        }
        UUID bearer = bearer(n.ins);
        ItemStack after = frame.getItem().copy();
        after.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(up));
        if (bearer != null) after.getOrCreateTag().putUUID(Transcendence.BOUND_TAG, bearer);
        frame.setItem(after);

        TranscendenceData data = TranscendenceData.of(c.level.getServer());
        for (TranscendenceData.Spire s : witnessesUsed(c.level, n.ins)) {
            s.banked = 0;
            s.tithed = false;
        }
        ServerPlayer holder = bearer == null ? null : c.level.getServer().getPlayerList().getPlayer(bearer);
        if (holder != null) com.jams.relicforge.advancement.CodeAdvancements.award(holder, "relics/transcendent");
        List<String> chorus = new ArrayList<>();
        BlockPos mid = Apotheoses.middle(n.ins.module);
        for (ServerPlayer p : c.level.players()) {
            if (p.blockPosition().distSqr(mid) <= 128 * 128 || p.getY() > mid.getY() + 40 && Math.hypot(p.getX() - mid.getX(), p.getZ() - mid.getZ()) < 48) {
                chorus.add(p.getGameProfile().getName());
            }
        }
        if (holder != null) for (ServerPlayer p : com.jams.relicforge.blight.spine.Spine.presentAround(List.of(holder))) Deeds.spend(p);
        String bearerName = holder != null ? holder.getGameProfile().getName() : "";
        data.add(new TranscendenceData.Transcended(up.seed(), up.name(), bearer == null ? n.ins.owner : bearer, bearerName, chorus,
                c.level.getServer().overworld().getDayTime() / 24000L,
                c.level.random.nextFloat() * 360f, 20f + c.level.random.nextFloat() * 60f));

        Map<String, Integer> lean = GrandRules.readLean(n.ins.settings.get(Apotheoses.LEAN));
        lean.replaceAll((k, v) -> v / 2);
        lean.values().removeIf(v -> v <= 0);
        n.ins.settings.put(Apotheoses.LEAN, GrandRules.writeLean(lean));
        end(c, n, false);

        BlockPos at = frame.blockPosition();
        c.level.playSound(null, at, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 3f, 0.6f);
        c.level.playSound(null, at, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 3f, 0.5f);
        for (int y = 0; y < ladderTop(c.level) - mid.getY(); y += 3) {
            c.level.sendParticles(ParticleTypes.END_ROD, mid.getX() + 0.5, mid.getY() + y, mid.getZ() + 0.5, 4, 0.8, 0.6, 0.8, 0.02);
        }
        c.level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 120, 0.5, 0.5, 0.5, 0.5);
        for (ServerPlayer p : c.level.players()) {
            if (p.blockPosition().distSqr(mid) > 160 * 160) continue;
            Juice.banner(p, after.getHoverName().copy(), Component.translatable("works.relicforge.transcend.risen"), RGB, "drop_mythic");
        }
        com.jams.relicforge.transcend.TranscendSky.sync(c.level.getServer());
    }

    /** Lost (7A): the relic stays unharmed, the Essence and Tithes are kept, each Spire loses a quarter of its bank. */
    private static void lost(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        for (TranscendenceData.Spire s : witnessesUsed(c.level, n.ins)) s.banked *= 1 - Transcendence.LOSS_SHARE;
        TranscendenceData.of(c.level.getServer()).setDirty();
        end(c, n, true);
        c.level.playSound(null, n.pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 3f, 0.4f);
    }

    /** The rite is over: its settings cleared, its Essence given back if {@code refund}. */
    private static void end(WorksRuntime.Cycle c, WorksRuntime.Node n, boolean refund) {
        if (refund) {
            int back = (int) WorksPanel.number(n.ins.settings.get(COMMITTED), 0);
            n.ins.settings.put(Apotheoses.ESSENCE, Integer.toString(Math.min(Transcendence.ESSENCE, Apotheoses.essence(n.ins) + back)));
        }
        for (String k : List.of(STATE, SEED, BEARER, PAID, SECS, COMMITTED, WITNESSES, READY, NEXT_FOE)) n.ins.settings.remove(k);
        c.data.setDirty();
        TranscendenceData.of(c.level.getServer()).setDirty();
    }

    private static List<TranscendenceData.Spire> witnessesUsed(ServerLevel level, Inscription ins) {
        TranscendenceData data = TranscendenceData.of(level.getServer());
        List<TranscendenceData.Spire> out = new ArrayList<>();
        for (String part : ins.settings.getOrDefault(WITNESSES, "").split(",")) {
            if (part.isEmpty()) continue;
            try {
                TranscendenceData.Spire s = data.spireAt(level.dimension(), BlockPos.of(Long.parseLong(part)));
                if (s != null) out.add(s);
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static UUID bearer(Inscription ins) {
        try {
            return UUID.fromString(ins.settings.getOrDefault(BEARER, ""));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Reflections sets how the Trial ended on the Engine's keystone; its next cycle pays it out. */
    static void ended(ServerLevel level, BlockPos pos, Direction face, boolean won) {
        Inscription ins = InscriptionData.get(level).get(pos, face);
        if (ins == null || !TRIAL.equals(ins.settings.get(STATE))) return;
        ins.settings.put(STATE, won ? WON : LOST);
        InscriptionData.get(level).setDirty();
    }

    private static void setReady(WorksRuntime.Cycle c, WorksRuntime.Node n, boolean ready) {
        boolean was = "1".equals(n.ins.settings.get(READY));
        if (was == ready) return;
        if (ready) n.ins.settings.put(READY, "1");
        else n.ins.settings.remove(READY);
        c.data.setDirty();
    }

    private static void put(WorksRuntime.Cycle c, WorksRuntime.Node n, String key, String value) {
        Apotheoses.put(c, n, key, value);
    }

    // --- how it looks, and the assaults ------------------------------------------------------------------

    /** Each Witness throws its beam for the whole dimension; the Ladder throws one up from the crucible. */
    private static void beams(WorksRuntime.Cycle c, WorksRuntime.Node n, Map<Integer, EmpyreanArray.Witness> standing, int top) {
        var all = PacketDistributor.DIMENSION.with(c.level::dimension);
        BlockPos mid = Apotheoses.middle(n.ins.module);
        ModNetwork.CHANNEL.send(all, new ApotheosisBeamPacket(mid, top, RGB, WorksRules.CYCLE_TICKS * 3));
        for (TranscendenceData.Spire s : witnessesUsed(c.level, n.ins)) {
            if (s.darkUntil > c.now) continue;
            BlockPos foot = s.pos.relative(s.face.getOpposite());
            ModNetwork.CHANNEL.send(all, new ApotheosisBeamPacket(foot, foot.getY() + EmpyreanArray.WITNESS_MIN, RGB, WorksRules.CYCLE_TICKS * 3));
        }
    }

    /** The seed's light, risen as far up the Ladder as the Climb has gone. */
    private static void climbLight(WorksRuntime.Cycle c, WorksRuntime.Node n, double done, int top) {
        BlockPos mid = Apotheoses.middle(n.ins.module);
        double y = mid.getY() + done * (top - mid.getY());
        c.level.sendParticles(ParticleTypes.END_ROD, mid.getX() + 0.5, y, mid.getZ() + 0.5, 12, 0.6, 0.6, 0.6, 0.02);
        c.level.sendParticles(ParticleTypes.GLOW, mid.getX() + 0.5, y, mid.getZ() + 0.5, 4, 0.4, 0.4, 0.4, 0.0);
        if (n.ins.module.cycle % 4 == 0) {
            c.level.playSound(null, BlockPos.containing(mid.getX(), y, mid.getZ()), SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 4f,
                    0.5f + (float) done);
        }
    }

    /** Hostiles come for the Witnesses and the Engine's foot (12A), blighted, wherever someone stands guard. */
    private static void assault(WorksRuntime.Cycle c, WorksRuntime.Node n, Map<Integer, EmpyreanArray.Witness> standing, int top) {
        List<BlockPos> targets = new ArrayList<>();
        for (TranscendenceData.Spire s : witnessesUsed(c.level, n.ins)) if (c.level.isLoaded(s.pos)) targets.add(s.pos);
        // The Ladder's foot: the ground out in front of the Engine's keystone.
        targets.add(n.pos.relative(n.dir, 4));
        for (BlockPos t : targets) Apotheoses.steer(c.level, n.id, t, List.of(t));
        long next = (long) WorksPanel.number(n.ins.settings.get(NEXT_FOE), 0);
        if (next > c.now) return;
        double pace = Math.max(0.1, com.jams.relicforge.config.ServerConfig.transcendAssaultPace());
        put(c, n, NEXT_FOE, Long.toString(c.now + (long) (ASSAULT_GAP / pace)));
        if (next == 0) return;
        for (BlockPos t : targets) Apotheoses.draw(c.level, n.id, t, List.of(t));
    }

    // --- its page ----------------------------------------------------------------------------------------

    /** The Engine's page with a plain Mythic framed: a fifth rank above, greyed, and the Array's state as it stands. */
    static void notes(ServerLevel level, BlockPos pos, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.trans_rank"));
        if (ArchivistState.of(level.getServer()).stage() != Stage.CURED) return;
        notes.add(Txt.of("works.relicforge.note.apo_essence", (double) Apotheoses.essence(ins), (double) Transcendence.ESSENCE));
        int ladder = (int) WorksPanel.number(ins.settings.get(LADDER), -1);
        notes.add(Txt.of(ladder >= 0 ? "works.relicforge.note.trans_ladder" : "works.relicforge.note.trans_no_ladder"));
        Map<Integer, EmpyreanArray.Witness> standing = standing(level, pos);
        int lit = 0;
        for (EmpyreanArray.Witness w : standing.values()) if (w.full() && w.tithed()) lit++;
        notes.add(Txt.of("works.relicforge.note.trans_witnesses", (double) standing.size(), (double) lit));
        String state = ins.settings.getOrDefault(STATE, "");
        if (state.equals(CLIMB)) {
            double done = EmpyreanArray.climbed(WorksPanel.number(ins.settings.get(PAID), 0), WorksPanel.number(ins.settings.get(SECS), 0));
            notes.add(Txt.of("works.relicforge.note.trans_climb", (double) Math.round(100 * done)));
        }
    }
}
