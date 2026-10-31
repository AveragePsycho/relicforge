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

    public static void open(ServerPlayer p, IncidentBoardBlockEntity be) {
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
        // Rooms near a pinned clue get a faint pencil outline.
        for (Board.Pin pin : b.pins) {
            if (pin.card == null || pin.card.clue() < 0 || pin.card.roll() != roll || pin.card.clue() >= web.clues.size()) continue;
            int seal = web.facts.get(web.clues.get(pin.card.clue()).fact()).seal();
            if (seal < 64) pencilled |= 1L << seal;
        }
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new BoardPacket(be.getBlockPos(), roll, crew(p, be), be.ownerName,
                b, taut, brass, web.seals.size(), inked, pencilled, torn, Casebook.cards(p)));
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
                sound = SoundEvents.WOOD_HIT;
                pitch = 1.6f;
            }
            case BoardActionPacket.NOTE -> {
                changed = b.pin(null, m.text(), name, m.x(), m.y()) != null;
                sound = SoundEvents.BOOK_PAGE_TURN;
            }
            case BoardActionPacket.MOVE -> changed = b.move(m.a(), m.x(), m.y());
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
            case BoardActionPacket.GUESS -> {
                int inked = b.guess(m.a(), m.b(), WorldSecrets.web(p.server).script);
                changed = true;
                if (inked > 0) {
                    sound = SoundEvents.AMETHYST_BLOCK_CHIME;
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
