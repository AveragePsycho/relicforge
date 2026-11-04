package com.jams.relicforge.secret;

import com.jams.relicforge.core.secret.Board;
import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.network.BoardActionPacket;
import com.jams.relicforge.network.BoardPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.party.Crews;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The server side of the Incident Board's cork screen (secrets step 3): opening it, applying what's done at it (S8 A:
 * anyone pins, moves and strings; only the board's Crew, or an op, unpins, cuts and takes from the drawer), and sending
 * the board on to everyone looking at it. Its tells are sounds and looks, never text.
 */
public final class IncidentBoards {
    private IncidentBoards() {}

    /** Who has which board's screen open. */
    private static final Map<UUID, BlockPos> VIEWING = new HashMap<>();
    /** Farthest a viewer may stand from the board. */
    static final double REACH = 8;

    /**
     * Boards joining (rf655): the anchor of the group the board at {@code pos} is part of, with anything pinned on the
     * group's other boards (pinned before they joined) moved onto it, where it was on the wall.
     */
    public static IncidentBoardBlockEntity join(net.minecraft.world.level.Level level, BlockPos pos) {
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
        if (!(st.getBlock() instanceof IncidentBoardBlock)) return null;
        net.minecraft.core.Direction facing = st.getValue(IncidentBoardBlock.FACING);
        int[] g = IncidentBoardBlock.group(level, pos, st);
        BlockPos anchorPos = IncidentBoardBlock.cell(pos, facing, g[0], g[1]);
        if (!(level.getBlockEntity(anchorPos) instanceof IncidentBoardBlockEntity anchor)) return null;
        boolean changed = false;
        for (int i = 0; i < g[2]; i++)
            for (int j = 0; j < g[3]; j++) {
                if (i == 0 && j == 0) continue;
                if (!(level.getBlockEntity(IncidentBoardBlock.cell(anchorPos, facing, i, j)) instanceof IncidentBoardBlockEntity m)) continue;
                if (m.board.pins.isEmpty() && m.board.drawer.isEmpty()) continue;
                anchor.board.absorb(m.board, i, g[3] - 1 - j, g[2], g[3], System.currentTimeMillis());
                if (anchor.owner == null) {
                    anchor.owner = m.owner;
                    anchor.ownerName = m.ownerName;
                }
                m.changed();
                changed = true;
            }
        if (changed) anchor.changed();
        return anchor;
    }

    public static void open(ServerPlayer p, IncidentBoardBlockEntity clicked) {
        IncidentBoardBlockEntity be = join(clicked.getLevel(), clicked.getBlockPos());
        if (be == null) be = clicked;
        int roll = WorldSecrets.of(p.server).roll();
        boolean changed = be.board.season(roll) | be.board.expire(System.currentTimeMillis());
        if (changed) be.changed();
        VIEWING.put(p.getUUID(), be.getBlockPos());
        send(p, be);
        p.level().playSound(null, be.getBlockPos(), SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.5f, 0.8f);
    }

    static boolean crew(ServerPlayer p, IncidentBoardBlockEntity be) {
        return be.owner == null || be.owner.equals(p.getUUID()) || Crews.of(p.server).same(be.owner, p.getUUID()) || p.hasPermissions(2);
    }

    static void send(ServerPlayer p, IncidentBoardBlockEntity be) {
        SecretWeb web = WorldSecrets.web(p.server);
        int roll = WorldSecrets.of(p.server).roll();
        Board b = be.board;
        boolean[] taut = new boolean[b.threads.size()];
        for (int i = 0; i < taut.length; i++) taut[i] = b.taut(b.threads.get(i), web, roll);
        Set<Integer> brass = b.brass(web, roll);
        long inked = 0, pencilled = 0, torn = 0;
        Set<Integer> open = WorldSecrets.openSeals(p.server);
        for (SecretWeb.Seal s : web.seals) {
            if (!open.contains(s.id()) || s.id() >= 64) continue;
            inked |= 1L << s.id();
            // Step 7: a broken cell's room is inked as a tear (design: later players see it was opened, and roughly where).
            if (SecretWeb.cell(s.kind()) && Containment.outCell(p.server) >= 0) torn |= 1L << s.id();
        }
        // Final review Q1 A: cards pinned before stamps were drawn take their seal's stamp (this secret's only).
        for (int i = 0; i < b.pins.size(); i++) {
            Board.Pin pin = b.pins.get(i);
            if (pin.card == null || pin.card.stamp() >= 0 || pin.card.clue() < 0 || pin.card.roll() != roll) continue;
            Board.Pin q = new Board.Pin(pin.id, pin.card.stamped(com.jams.relicforge.core.secret.SealStamps.ofClue(web, pin.card.clue())),
                    pin.note, pin.by, pin.x, pin.y);
            q.size = pin.size;
            b.pins.set(i, q);
            be.setChanged();
        }
        // Rooms near a pinned clue get a faint pencil outline.
        for (Board.Pin pin : b.pins) {
            if (pin.card == null || pin.card.clue() < 0 || pin.card.roll() != roll || pin.card.clue() >= web.clues.size()) continue;
            int seal = web.facts.get(web.clues.get(pin.card.clue()).fact()).seal();
            if (seal < 64) pencilled |= 1L << seal;
        }
        // The Floor Plan (Jams 2026-11-03): a lamp per Fact, lit when it's strung whole here (all of them once open);
        // corridors only between rooms the board shows.
        int[] lit = new int[web.seals.size()];
        Set<Integer> strung = new java.util.HashSet<>();
        for (int id : brass) {
            Board.Pin pin = b.find(id);
            if (pin != null && pin.card != null && pin.card.clue() >= 0 && pin.card.clue() < web.clues.size()) strung.add(web.clues.get(pin.card.clue()).fact());
        }
        for (SecretWeb.Seal s : web.seals) {
            if (open.contains(s.id())) lit[s.id()] = s.facts().length;
            else for (int f : s.facts()) if (strung.contains(f)) lit[s.id()]++;
        }
        long shown = inked | pencilled;
        List<int[]> links = new java.util.ArrayList<>();
        for (int[] l : com.jams.relicforge.core.secret.FloorPlan.links(web))
            if (l[1] < 64 && (shown >> l[0] & 1) != 0 && (shown >> l[1] & 1) != 0) links.add(l);
        int[] g = IncidentBoardBlock.group(be.getLevel(), be.getBlockPos(), be.getBlockState());
        boolean anchored = g[0] == 0 && g[1] == 0;
        Set<Integer> holes = b.holes(web, roll, BoardVisits.of(p.server)::been);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new BoardPacket(be.getBlockPos(), roll, crew(p, be), be.ownerName,
                b, taut, brass, com.jams.relicforge.core.secret.FloorPlan.rooms(web, lit), links, inked, pencilled, torn, Casebook.cards(p),
                anchored ? g[2] : 1, anchored ? g[3] : 1, holes));
    }

    /** Everyone with this board open gets it again. */
    static void resend(IncidentBoardBlockEntity be) {
        if (be.getLevel() == null || be.getLevel().getServer() == null) return;
        for (Map.Entry<UUID, BlockPos> e : List.copyOf(VIEWING.entrySet())) {
            if (!e.getValue().equals(be.getBlockPos())) continue;
            ServerPlayer v = be.getLevel().getServer().getPlayerList().getPlayer(e.getKey());
            if (v == null || v.level() != be.getLevel() || v.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(be.getBlockPos())) > REACH * REACH * 4) {
                VIEWING.remove(e.getKey());
                continue;
            }
            send(v, be);
        }
    }

    public static void handle(ServerPlayer p, BoardActionPacket m) {
        if (m.op() == BoardActionPacket.CLOSE) {
            VIEWING.remove(p.getUUID());
            return;
        }
        BlockPos pos = m.pos();
        if (p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)) > REACH * REACH
                || !(p.level().getBlockEntity(pos) instanceof IncidentBoardBlockEntity be)) return;
        Board b = be.board;
        boolean crew = crew(p, be);
        String name = p.getGameProfile().getName();
        boolean changed = false;
        SoundEvent sound = null;
        float pitch = 1;
        switch (m.op()) {
            case BoardActionPacket.PIN -> {
                List<Evidence> cards = Casebook.cards(p);
                if (m.a() < 0 || m.a() >= cards.size()) return;
                Evidence card = cards.get(m.a());
                // the finder's name stays on the corner of a secondhand card
                changed = b.pin(card, null, card.finder().isEmpty() ? name : card.finder(), m.x(), m.y()) != null;
                if (changed) Casebook.file(p, m.a());   // Jams 2026-11-03: off the book, onto the board
                sound = SoundEvents.WOOD_HIT;
                pitch = 1.6f;
            }
            case BoardActionPacket.NOTE -> {
                changed = b.pin(null, m.text(), name, m.x(), m.y()) != null;
                sound = SoundEvents.BOOK_PAGE_TURN;
            }
            case BoardActionPacket.MOVE -> changed = b.move(m.a(), m.x(), m.y());
            case BoardActionPacket.RESIZE -> changed = b.resize(m.a(), m.b());
            case BoardActionPacket.THREAD -> {
                changed = b.thread(m.a(), m.b());
                sound = SoundEvents.TRIPWIRE_ATTACH;
                pitch = 1.4f;
            }
            case BoardActionPacket.UNPIN -> {
                if (!crew) return;
                changed = b.unpin(m.a(), System.currentTimeMillis());
                sound = SoundEvents.WOOD_HIT;
                pitch = 0.8f;
            }
            case BoardActionPacket.CUT -> {
                if (!crew) return;
                changed = b.cut(m.a(), m.b());
                sound = SoundEvents.SHEEP_SHEAR;
                pitch = 1.5f;
            }
            case BoardActionPacket.RESTORE -> {
                if (!crew) return;
                changed = b.restore(m.a());
            }
            case BoardActionPacket.TAKE -> {
                if (!crew) return;
                Board.Pin t = b.take(m.a());
                changed = t != null;
                if (t != null && t.card != null) Casebook.takeBack(p, t.card);
                sound = SoundEvents.BOOK_PAGE_TURN;
            }
            case BoardActionPacket.DISCARD -> {
                if (!crew) return;
                changed = b.take(m.a()) != null;
                sound = SoundEvents.VILLAGER_WORK_CARTOGRAPHER;
                pitch = 0.7f;
            }
            case BoardActionPacket.GUESS -> {
                int inked = b.guess(m.a(), m.b(), WorldSecrets.web(p.server).script);
                changed = true;
                if (inked > 0) {
                    Casebook.inked(p, inked);   // final review 3
                    sound = com.jams.relicforge.secret.BuildingSounds.CHIME;
                    pitch = 0.7f;
                }
            }
            case BoardActionPacket.COPY -> {
                Board.Pin pin = b.find(m.a());
                if (pin == null || pin.card == null) return;
                if (Casebook.copy(p, pin.card)) send(p, be);
                return;
            }
            default -> {
                return;
            }
        }
        if (!changed) return;
        be.changed();
        // Step 8: the building notices what's pinned (stall clock, housekeeping).
        if (m.op() == BoardActionPacket.PIN) Haunting.pinned(p.server, b);
        if (sound != null) p.level().playSound(null, pos, sound, SoundSource.BLOCKS, 0.6f, pitch);
        resend(be);
    }
}
