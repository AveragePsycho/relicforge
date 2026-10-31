package com.jams.relicforge.entity.boss;

import com.jams.relicforge.core.backrooms.boss.ActingHead;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.entity.DepartmentHead;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Secrets step 5: an Acting Head's room ({@link ActingHead}). Each move goes to the room of the level it came from, so
 * it keeps its own tell and lands the way it does there; each part's fittings are its own level's. Running effects,
 * stage changes and goodbyes go to every level it covers; what it shrugs off or senses is its own level's call.
 */
public final class ActingRoom implements RoomMoves {
    private final ActingHead.Roll roll;
    private final RoomMoves own;
    private final List<RoomMoves> all = new ArrayList<>();

    public ActingRoom(ActingHead.Roll roll) {
        this.roll = roll;
        this.own = RoomMoves.of(roll.primary());
        for (String l : roll.levels()) {
            RoomMoves r = RoomMoves.of(l);
            if (!all.contains(r)) all.add(r);
        }
    }

    /** The room a move (or a part) belongs to: its level's, else its own level's. */
    private RoomMoves forMove(String move) {
        String l = ActingHead.ownerOfMove(roll, move);
        return l == null ? own : RoomMoves.of(l);
    }

    private RoomMoves forPart(String part) {
        String l = ActingHead.ownerOfPart(roll, part);
        return l == null ? own : RoomMoves.of(l);
    }

    @Override
    public int tellTicks(String move) {
        return forMove(move).tellTicks(move);
    }

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        forMove(move).startTell(h, sl, move);
    }

    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        forMove(move).tell(h, sl, move);
    }

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        forMove(move).land(h, sl, move, target);
    }

    @Override
    public boolean madeOf(String part, BlockState s) {
        return forPart(part).madeOf(part, s);
    }

    @Override
    public boolean madeOf(String part, ServerLevel sl, BlockPos pos, BlockState s) {
        return forPart(part).madeOf(part, sl, pos, s);
    }

    @Override
    public BlockState stripped(ServerLevel sl, BlockPos pos, BlockState was) {
        return own.stripped(sl, pos, was);
    }

    @Override
    public void tick(DepartmentHead h, ServerLevel sl) {
        for (RoomMoves r : all) r.tick(h, sl);
    }

    @Override
    public void onStage(DepartmentHead h, ServerLevel sl, int stage) {
        for (RoomMoves r : all) r.onStage(h, sl, stage);
    }

    @Override
    public void gone(DepartmentHead h, ServerLevel sl) {
        for (RoomMoves r : all) r.gone(h, sl);
    }

    @Override
    public boolean immuneTo(DepartmentHead h, DamageSource source) {
        return own.immuneTo(h, source);
    }

    @Override
    public float hurt(DepartmentHead h, DamageSource source, float amount) {
        return own.hurt(h, source, amount);
    }

    @Override
    public boolean walksOnWater(DepartmentHead h) {
        for (RoomMoves r : all) if (r.walksOnWater(h)) return true;
        return false;
    }

    @Override
    public boolean senses(DepartmentHead h, LivingEntity e) {
        return own.senses(h, e);
    }

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        return forMove(move).ready(h, move, target);
    }

    /** Its own level's sheet (for anything that wants one). */
    public BossSheet sheet() {
        return BossSheet.of(roll.primary());
    }
}
