package com.jams.relicforge.strange;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.core.backrooms.boss.StrangeBosses;
import com.jams.relicforge.entity.DepartmentHead;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/**
 * Strange side SB7, the Lost and Found's part in its fight: what the world lost ({@link LostAndFound}) hangs round its
 * body, turning slowly, a ring wider the more there is; with nothing lost yet, junk of its own. Now and then it throws a
 * piece at someone and the piece comes back to its place. (Its room moves are its sheet's as usual.) When it falls,
 * the Head sends every piece home ({@link LostAndFound#returnAll}). Shown copies only, held by the Head, never saved.
 */
public final class Clutter {
    private static final class Piece {
        final ItemStack stack;
        Display look;
        int flying;
        Vec3 from = Vec3.ZERO, to = Vec3.ZERO;

        Piece(ItemStack stack) {
            this.stack = stack;
        }
    }

    private final DepartmentHead head;
    private final List<Piece> pieces = new ArrayList<>();
    private int throwIn = 60, lostCount = -1;

    public Clutter(DepartmentHead head) {
        this.head = head;
    }

    public void tick(ServerLevel sl, List<ServerPlayer> in) {
        if (pieces.isEmpty()) gather(sl);
        double r = StrangeBosses.clutterRadius(lostCount), spin = head.tickCount * 0.04;
        Vec3 c = head.position().add(0, head.getBbHeight() * 0.55, 0);
        double dmg = head.getAttributeValue(Attributes.ATTACK_DAMAGE) * StrangeBosses.CLUTTER_SHARE;
        for (int i = 0; i < pieces.size(); i++) {
            Piece p = pieces.get(i);
            if (p.look == null || p.look.isRemoved()) p.look = Props.item(sl, c, p.stack, 0.6f, new Quaternionf(), false);
            if (p.look == null) continue;
            double an = spin + Math.PI * 2 * i / pieces.size();
            Vec3 home = c.add(Math.cos(an) * r, Math.sin(an * 2 + i) * 0.35, Math.sin(an) * r);
            if (p.flying > 0) {
                int k = StrangeBosses.CLUTTER_FLIGHT * 2 - p.flying;   // out, then back
                double f = k < StrangeBosses.CLUTTER_FLIGHT ? (double) k / StrangeBosses.CLUTTER_FLIGHT : 2 - (double) k / StrangeBosses.CLUTTER_FLIGHT;
                Vec3 at = (k < StrangeBosses.CLUTTER_FLIGHT ? p.from : home).lerp(p.to, f).add(0, Math.sin(Math.PI * f) * 1.2, 0);
                Props.move(p.look, at);
                if (k == StrangeBosses.CLUTTER_FLIGHT) {
                    sl.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, p.stack), at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.08);
                    sl.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK, SoundSource.HOSTILE, 0.9f, 0.7f);
                    for (ServerPlayer pl : in) if (pl.position().add(0, 1, 0).distanceTo(at) < StrangeBosses.CLUTTER_REACH + 0.6)
                        pl.hurt(head.damageSources().mobAttack(head), (float) dmg);
                }
                p.flying--;
            } else {
                Props.move(p.look, home);
                if (head.tickCount % 10 == i % 10) Props.turn(p.look, new Quaternionf().rotateY((float) an * 2), 0.6f, 10);
            }
        }
        if (--throwIn <= 0 && !in.isEmpty() && !pieces.isEmpty()) {
            throwIn = StrangeBosses.clutterGap(lostCount, head.stage());
            Piece p = pieces.get(head.getRandom().nextInt(pieces.size()));
            if (p.flying == 0 && p.look != null) {
                ServerPlayer at = in.get(head.getRandom().nextInt(in.size()));
                p.from = p.look.position();
                p.to = at.position().add(0, 1.0, 0);
                p.flying = StrangeBosses.CLUTTER_FLIGHT * 2;
                sl.playSound(null, p.from.x, p.from.y, p.from.z, SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.HOSTILE, 1.2f, 0.7f);
            }
        }
    }

    /** What it's made of: what the world lost, newest first; junk of its own when nothing has been lost yet. */
    private void gather(ServerLevel sl) {
        var lost = LostAndFound.look(sl.getServer(), StrangeBosses.CLUTTER);
        lostCount = lost.size();
        for (var l : lost) pieces.add(new Piece(l.stack()));
        if (pieces.isEmpty()) {
            lostCount = StrangeBosses.JUNK.size();
            for (String id : StrangeBosses.JUNK) {
                var item = BuiltInRegistries.ITEM.get(new ResourceLocation(id));
                ItemStack s = new ItemStack(item);
                if (s.isDamageableItem()) s.setDamageValue(s.getMaxDamage() - 1);   // broken tools
                pieces.add(new Piece(s));
            }
        }
    }

    /** Every piece flies off its body, home (it fell), or just goes (a reset). */
    public void clear(ServerLevel sl, boolean home) {
        for (Piece p : pieces) {
            if (p.look != null && home) {
                Vec3 at = p.look.position();
                SceneFx.play(sl, SceneVerb.RISE, SceneLook.PAPER, at, 0.2f, 1); // was END_ROD
            }
            Props.remove(p.look);
        }
        if (home && !pieces.isEmpty()) sl.playSound(null, head.getX(), head.getY(), head.getZ(), SoundEvents.BUNDLE_DROP_CONTENTS, SoundSource.HOSTILE, 2.0f, 0.6f);
        pieces.clear();
    }
}
