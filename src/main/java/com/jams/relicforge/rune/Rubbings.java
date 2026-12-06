package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.rune.ArrayCompiler;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Rubbing;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rubbings in the world (Runeworks step 5, rf354; the copying and turning is {@link Rubbing}'s). A rubbing takes what
 * its holder can read (not someone else's hidden array, nor a focus), and lays down only on faces they may carve, with
 * the awl in their off hand: its runes, its caps on modules and live arrays, its wear, and 2 Mana a stroke. A whole
 * module's rubbing takes its writ too (design automation/inscriptions/writs-design.md), laid again round the keystone
 * as it was, at a Mana a line: a wall's writ keeps its place on the wall however the module is turned; one on top
 * keeps its lines as they lay (a hex lattice won't turn a quarter), its middle moved with the module.
 */
public final class Rubbings {
    private Rubbings() {}

    static final String TAG = "RelicforgeRubbing";

    /** A rubbing used on a face. Returns whether it did something (or said why not). */
    public static boolean use(ServerPlayer player, InteractionHand hand, BlockPos pos, Direction face) {
        ItemStack stack = player.getItemInHand(hand);
        ServerLevel level = player.serverLevel();
        // "A working lab" step 5: a House machine's writ on the Research Floor, rubbed anywhere along it.
        BlockPos anchor = face == Direction.UP ? com.jams.relicforge.secret.HouseRunes.writAnchor(level, pos) : null;
        if (anchor != null) {
            Inscription a = InscriptionData.get(level).get(anchor, Direction.UP);
            if (a != null && a.writ != null && a.writ.lang && !a.writ.empty()) {
                ItemStack out = stack.getCount() > 1 ? stack.split(1) : stack;
                write(out, new Rubbing.Copy(true, WorksTerrain.side(Direction.UP), WorksTerrain.side(player.getDirection()),
                        List.of(entry(BlockPos.ZERO, Direction.UP, a))));
                out.getOrCreateTag().getCompound(TAG).put("Writ", langTag(a.writ));
                if (out != stack && !player.getInventory().add(out)) player.drop(out, false);
                level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.8f);
                com.jams.relicforge.secret.HouseRunes.rubbed(player, anchor);
                return true;
            }
        }
        Inscription there = InscriptionData.get(level).get(pos, face);
        boolean carved = there != null && !there.strokes.isEmpty();
        // rf401: a rubbing of a Gatehouse's keystone laid on another Gatehouse's pairs the two.
        if (carved && Gatehouses.pairs(stack) && Gatehouses.isGate(there)) return Gatehouses.pair(player, stack, level, pos, face, there);
        Awl awl = hand == InteractionHand.MAIN_HAND ? InscriptionService.awlOf(player.getOffhandItem()) : null;
        if (full(stack) && awl != null && there == null) {
            lay(player, stack, pos, face, awl);
            return true;
        }
        if (!carved) {
            // A face holding only a focus isn't bare: laying over it would lose the focus.
            InscriptionService.bar(player, Component.translatable(there != null && full(stack) && awl != null ? "message.relicforge.rubbing.taken"
                    : full(stack) ? "message.relicforge.rubbing.needs_awl" : "message.relicforge.rubbing.nothing"));
            return true;
        }
        take(player, hand, stack, pos, face, there);
        return true;
    }

    // --- taking ----------------------------------------------------------------------------------------

    private static void take(ServerPlayer player, InteractionHand hand, ItemStack stack, BlockPos pos, Direction face, Inscription ins) {
        ServerLevel level = player.serverLevel();
        if (!readable(player, ins)) {
            InscriptionService.bar(player, Component.translatable("message.relicforge.rubbing.hidden"));
            return;
        }
        boolean whole = player.isShiftKeyDown();
        List<Rubbing.Entry> entries = new ArrayList<>();
        if (whole) {
            ModuleKind kind = ins.worksRole() == Works.Role.MODULE ? Works.module(ins.compiled().program()) : null;
            // Writs: a module still waiting on its writ has formed all the same.
            Shapes.Shape shape = kind == null ? null : ins.module != null && ins.module.formed != null ? ins.module.formed
                    : ins.module != null && ins.module.shape != null ? ins.module.shape
                    : Shapes.find(kind, new WorksTerrain(level), WorksTerrain.cell(pos), WorksTerrain.side(face));
            if (shape == null || !shape.ok()) {
                InscriptionService.bar(player, Component.translatable(kind == null ? "message.relicforge.rubbing.not_keystone" : "message.relicforge.rubbing.unformed"));
                return;
            }
            entries.add(entry(BlockPos.ZERO, face, ins));
            Set<Cell> blocks = new LinkedHashSet<>(shape.blocks());
            blocks.add(WorksTerrain.cell(pos));
            InscriptionData data = InscriptionData.get(level);
            for (Cell c : blocks) {
                BlockPos at = WorksTerrain.pos(c);
                for (Direction d : Direction.values()) {
                    if (at.equals(pos) && d == face) continue;
                    Inscription other = data.get(at, d);
                    if (other == null || other.strokes.isEmpty() || !readable(player, other)) continue;
                    if (entries.size() >= Rubbing.MAX_FACES) break;
                    entries.add(entry(at.subtract(pos), d, other));
                }
            }
        } else {
            entries.add(entry(BlockPos.ZERO, face, ins));
        }
        Rubbing.Copy copy = new Rubbing.Copy(whole, WorksTerrain.side(face), WorksTerrain.side(player.getDirection()), entries);
        // A blank off a stack becomes the rubbing; a full one is rubbed over.
        ItemStack out = stack.getCount() > 1 ? stack.split(1) : stack;
        write(out, copy);
        ModuleKind taken = whole && ins.worksRole() == Works.Role.MODULE ? Works.module(ins.compiled().program()) : null;
        if (whole && ins.writ != null && ins.writ.lang && !ins.writ.empty() && (taken == null || !taken.grand())) {
            // The writ language: each cell's glyph, kept by its place on the keystone's wall.
            out.getOrCreateTag().getCompound(TAG).put("Writ", langTag(ins.writ));
        } else if (whole && ins.writ != null && ins.writ.lang && taken != null && taken.grand()) {
            // A grand writ in the writ language is written by hand: the rubbing keeps its glyphs to trace, but never its
            // countersign or a lost word.
            Set<String> secret = secretWords(level, ins, taken);
            out.getOrCreateTag().getCompound(TAG).put("Writ", langTag(ins.writ, secret, taken));
            net.minecraft.nbt.ListTag fl = new net.minecraft.nbt.ListTag();
            for (Writ f : ins.folios) {
                if (!f.lang) continue;
                CompoundTag ft = langTag(f, secret, taken);
                BlockPos off = f.anchor.subtract(pos);
                ft.putIntArray("At", new int[] {off.getX(), off.getY(), off.getZ()});
                ft.putString("Face", WorksTerrain.side(f.side).id());
                fl.add(ft);
            }
            if (!fl.isEmpty()) out.getOrCreateTag().getCompound(TAG).put("Folios", fl);
        } else if (whole && ins.writ != null && !ins.writ.lang && !ins.writ.strokes.isEmpty()) {
            // A grand crown's countersign is the core's own: a rubbing never takes it.
            List<Stroke> lines = taken != null && taken.grand() ? withoutCountersign(ins, taken) : ins.writ.strokes;
            out.getOrCreateTag().getCompound(TAG).put("Writ", writTag(ins.writ, pos, lines));
        }
        if (whole && taken != null && taken.grand() && !ins.folios.isEmpty() && (ins.writ == null || !ins.writ.lang)) {
            net.minecraft.nbt.ListTag fl = new net.minecraft.nbt.ListTag();
            for (Writ f : ins.folios) fl.add(writTag(f, pos, f.strokes));
            out.getOrCreateTag().getCompound(TAG).put("Folios", fl);
        }
        if (!whole) Gatehouses.rubbed(out, level, pos, face, ins);
        if (out != stack && !player.getInventory().add(out)) player.drop(out, false);
        level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.8f);
        InscriptionService.bar(player, Component.translatable(whole ? "message.relicforge.rubbing.took_module" : "message.relicforge.rubbing.took_face",
                entries.size()));
    }

    private static CompoundTag langTag(Writ writ) {
        return langTag(writ, Set.of(), null);
    }

    /** The words a grand rubbing never takes: the work's countersign, and every lost word. */
    private static Set<String> secretWords(ServerLevel level, Inscription ins, ModuleKind kind) {
        Set<String> out = new java.util.HashSet<>();
        List<String> cs = WritService.countersign(ins, kind);
        if (cs != null) out.addAll(cs);
        for (var l : WritService.lost(kind, new WorksTerrain(level))) out.add(l.word());
        return out;
    }

    /** A writ-language writ's cells, but those whose glyph speaks a word in {@code secret} (read as {@code kind}'s). */
    private static CompoundTag langTag(Writ writ, Set<String> secret, ModuleKind kind) {
        CompoundTag w = new CompoundTag();
        w.putBoolean("Lang", true);
        net.minecraft.nbt.ListTag cs = new net.minecraft.nbt.ListTag();
        Map<Long, com.jams.relicforge.core.rune.works.Glyph> glyphs = kind == null || secret.isEmpty() ? Map.of() : WritService.glyphs(writ, kind);
        writ.cells.forEach((k, st) -> {
            var g = glyphs.get(k);
            if (g != null && g.op() == com.jams.relicforge.core.rune.works.Glyph.Op.WORD && secret.contains(g.word())) return;
            CompoundTag c = new CompoundTag();
            c.putLong("K", k);
            c.putString("S", st.encode());
            cs.add(c);
        });
        w.put("Cells", cs);
        if (!writ.great.isEmpty()) w.putLongArray("Great", writ.great.stream().mapToLong(Long::longValue).toArray());
        return w;
    }

    private static CompoundTag writTag(Writ writ, BlockPos pos, List<Stroke> lines) {
        CompoundTag w = new CompoundTag();
        BlockPos off = writ.anchor.subtract(pos);
        w.putIntArray("At", new int[] {off.getX(), off.getY(), off.getZ()});
        w.putString("Face", WorksTerrain.side(writ.side).id());
        w.putString("Strokes", String.join("|", lines.stream().map(Stroke::encode).toList()));
        return w;
    }

    /** A grand crown's lines but its countersign's beads (lines reading as a countersign word, in no chamber). */
    private static List<Stroke> withoutCountersign(Inscription ins, ModuleKind kind) {
        List<String> cs = WritService.countersign(ins, kind);
        var r = WritService.reading(ins, 0);
        List<Stroke> out = new ArrayList<>();
        for (int i = 0; i < ins.writ.strokes.size(); i++) {
            Stroke st = ins.writ.strokes.get(i);
            boolean chamber = i < r.chambers().length && r.chambers()[i] >= 0;
            String word = RelicContent.writs().word(st, RelicContent.runes());
            if (!chamber && word != null && (cs != null && cs.contains(word) || RelicContent.writs().marks().containsKey(word)
                    && !"matter".equals(RelicContent.writs().marks().get(word).mark()))) continue;
            out.add(st);
        }
        return out;
    }

    private static Rubbing.Entry entry(BlockPos off, Direction d, Inscription ins) {
        return new Rubbing.Entry(off.getX(), off.getY(), off.getZ(), WorksTerrain.side(d), ins.strokes.stream().map(Stroke::encode).toList());
    }

    /** What the player can read on a face (what a slate shows them): not someone else's hidden array. */
    static boolean readable(ServerPlayer player, Inscription ins) {
        boolean mine = ins.owner.equals(player.getUUID());
        return mine || ins.wild() || ins.compiled().program() == null || !ins.compiled().program().mods().hidden();
    }

    // --- laying ----------------------------------------------------------------------------------------

    private record Plan(BlockPos pos, Direction face, List<Stroke> strokes, Works.Role role) {}

    private static void lay(ServerPlayer player, ItemStack stack, BlockPos pos, Direction face, Awl awl) {
        ServerLevel level = player.serverLevel();
        Rubbing.Copy copy = read(stack);
        if (copy == null) return;
        List<Rubbing.Entry> placed = Rubbing.place(copy, WorksTerrain.side(face), WorksTerrain.side(player.getDirection()));
        if (placed == null) {
            InscriptionService.bar(player, Component.translatable(copy.key().vertical() ? "message.relicforge.rubbing.on_top" : "message.relicforge.rubbing.on_side"));
            return;
        }
        InscriptionData data = InscriptionData.get(level);
        List<Plan> plans = new ArrayList<>();
        int skipped = 0, strokes = 0, modules = 0, live = 0, anchors = 0, grands = 0;
        for (Rubbing.Entry e : placed) {
            BlockPos at = pos.offset(e.dx(), e.dy(), e.dz());
            Direction d = WorksTerrain.dir(e.face());
            List<Stroke> st = new ArrayList<>();
            for (String s : e.strokes()) {
                Stroke one = Stroke.decode(s);
                if (one != null) st.add(one);
            }
            Inscription other = data.get(at, d);
            boolean cuts = !st.isEmpty() && st.stream().allMatch(s -> {
                var r = RelicContent.runes().read(s);
                return r == null || awl.cuts(r);
            });
            if (other != null || !cuts || !InscriptionService.mayCarve(player, level, at)) {
                skipped++;
                continue;
            }
            var program = ArrayCompiler.compile(st, RelicContent.runes(), awl, null).program();
            Works.Role role = Works.role(program);
            if (InscriptionService.grand(program)) {
                // rf401: a grand work's keystone needs the awl's rank, and counts toward the server's grand cap, not the module cap.
                if (awl.rank() < Works.module(program).grandRank) {
                    skipped++;
                    continue;
                }
                grands++;
            } else if (role == Works.Role.MODULE) modules++;
            if (InscriptionService.anchor(program)) anchors++;
            if (role == null) live++;
            strokes += st.size();
            plans.add(new Plan(at, d, st, role));
        }
        if (plans.isEmpty()) {
            InscriptionService.bar(player, Component.translatable("message.relicforge.rubbing.no_room"));
            return;
        }
        int maxModules = Works.MODULES[awl.rank()];
        if (modules > 0 && InscriptionService.moduleCount(player) + modules > maxModules) {
            InscriptionService.bar(player, Component.translatable("message.relicforge.rune.too_many_modules", maxModules));
            return;
        }
        int maxGrand = com.jams.relicforge.config.ServerConfig.maxGrandWorksPerPlayer();
        if (grands > 0 && maxGrand > 0 && InscriptionService.grandCount(player) + grands > maxGrand) {
            InscriptionService.bar(player, Component.translatable("message.relicforge.rune.too_many_grand", maxGrand));
            return;
        }
        int maxAnchors = InscriptionService.maxAnchors(awl.rank());
        if (anchors > 0 && InscriptionService.anchorCount(player) + anchors > maxAnchors) {
            InscriptionService.bar(player, Component.translatable("message.relicforge.rune.too_many_anchors", maxAnchors));
            return;
        }
        if (live > 0 && InscriptionService.liveCount(player) + live > awl.maxLive()) {
            InscriptionService.bar(player, Component.translatable("message.relicforge.rune.too_many_live", awl.maxLive()));
            return;
        }
        // Writs: the module's writ, turned as the module is, laid round the keystone if the keystone is laid.
        Writ writ = null;
        Plan keystone = null;
        for (Plan p : plans) if (copy.whole() && p.pos().equals(pos) && p.face() == WorksTerrain.dir(placed.get(0).face())) keystone = p;
        boolean grandKey = keystone != null && keystone.role() == Works.Role.MODULE
                && InscriptionService.grand(ArrayCompiler.compile(keystone.strokes(), RelicContent.runes(), awl, null).program());
        CompoundTag tag = stack.getTag() == null ? new CompoundTag() : stack.getTag().getCompound(TAG);
        if (keystone != null && keystone.role() == Works.Role.MODULE) {
            CompoundTag wt = tag.getCompound("Writ");
            writ = writ(wt, copy, keystone.pos(), wt.getBoolean("Lang") ? keystone.face() : face, player);
        }
        // A grand rubbing lays no writ: a stencil of it, to trace over on each wall's Writ page.
        List<Writ> stencil = null;
        if (grandKey) {
            stencil = new ArrayList<>();
            if (writ != null) stencil.add(writ);
            for (net.minecraft.nbt.Tag f : tag.getList("Folios", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                Writ fw = writ((CompoundTag) f, copy, keystone.pos(), face, player);
                if (fw != null) stencil.add(fw);
            }
            writ = null;
        }
        if (writ != null) strokes += writ.lang ? writ.cells.size() : writ.strokes.size();
        double mana = strokes * Rubbing.MANA_PER_STROKE;
        SpatialCore core = SpatialCore.get(player).orElse(null);
        if (!player.getAbilities().instabuild) {
            if (core == null || !core.pool(ResourceKind.MANA).trySpend(mana)) {
                InscriptionService.bar(player, Component.translatable("message.relicforge.rubbing.no_mana", (int) mana));
                return;
            }
            core.markStateDirty();
        }
        for (Plan p : plans) {
            Inscription ins = new Inscription(player.getUUID(), awl);
            ins.strokes.addAll(p.strokes());
            if (p.role() == Works.Role.MODULE) {
                ins.needsWrit = true;
                if (p == keystone) {
                    ins.writ = writ;
                    if (stencil != null && !stencil.isEmpty()) ins.stencil = stencil;
                }
            }
            ins.changed();
            data.put(p.pos(), p.face(), ins);
            InscriptionService.sync(level, p.pos(), p.face());
        }
        player.getOffhandItem().hurtAndBreak(strokes, player, pl -> pl.broadcastBreakEvent(InteractionHand.OFF_HAND));
        level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1f, 0.9f);
        level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.2f);
        InscriptionService.bar(player, Component.translatable(skipped > 0 ? "message.relicforge.rubbing.laid_some" : "message.relicforge.rubbing.laid",
                plans.size(), (int) mana, skipped));
    }

    /** A writ a whole rubbing took ({@code w}), turned and laid round a keystone at {@code keyPos}, or null. */
    private static Writ writ(CompoundTag w, Rubbing.Copy copy, BlockPos keyPos, Direction face, ServerPlayer player) {
        if (w == null || w.isEmpty()) return null;
        if (w.getBoolean("Lang")) {
            // A writ-language writ goes on the keystone's face as it was, each glyph in its cell; a grand folio on its own
            // wall, turned as the work is.
            Writ writ = Writ.lang(keyPos, face);
            if (w.contains("At")) {
                int[] at = w.getIntArray("At");
                Side s = side(w.getString("Face"));
                if (at.length != 3 || s == null) return null;
                var turned = Rubbing.place(new Rubbing.Copy(true, copy.key(), copy.facing(), List.of(new Rubbing.Entry(at[0], at[1], at[2], s, List.of()))),
                        WorksTerrain.side(face), WorksTerrain.side(player.getDirection()));
                if (turned == null || turned.isEmpty()) return null;
                Rubbing.Entry e = turned.get(0);
                writ = Writ.lang(keyPos.offset(e.dx(), e.dy(), e.dz()), WorksTerrain.dir(e.face()));
            }
            for (net.minecraft.nbt.Tag c : w.getList("Cells", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CompoundTag ct = (CompoundTag) c;
                Stroke st = Stroke.decode(ct.getString("S"), com.jams.relicforge.core.rune.works.WritPanel.LINE_CHARS);
                if (st != null) writ.cells.put(ct.getLong("K"), st);
            }
            for (long k : w.getLongArray("Great")) if (writ.cells.containsKey(k)) writ.great.add(k);
            return writ.empty() ? null : writ;
        }
        int[] at = w.getIntArray("At");
        Side s = side(w.getString("Face"));
        if (at.length != 3 || s == null) return null;
        var turned = Rubbing.place(new Rubbing.Copy(true, copy.key(), copy.facing(), List.of(new Rubbing.Entry(at[0], at[1], at[2], s, List.of()))),
                WorksTerrain.side(face), WorksTerrain.side(player.getDirection()));
        if (turned == null || turned.isEmpty()) return null;
        Rubbing.Entry e = turned.get(0);
        Writ writ = new Writ(keyPos.offset(e.dx(), e.dy(), e.dz()), WorksTerrain.dir(e.face()));
        for (String line : w.getString("Strokes").split("\\|")) {
            Stroke st = Stroke.decode(line, com.jams.relicforge.core.rune.works.WritPanel.LINE_CHARS);
            if (st != null) writ.strokes.add(st);
        }
        return writ.strokes.isEmpty() ? null : writ;
    }

    // --- the item's tag --------------------------------------------------------------------------------

    public static boolean full(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && t.contains(TAG);
    }

    /** {whole (1) or one face (0), faces, strokes}, or null for a blank. */
    public static int[] counts(ItemStack stack) {
        Rubbing.Copy c = read(stack);
        return c == null ? null : new int[] {c.whole() ? 1 : 0, c.entries().size(), c.strokes()};
    }

    static void write(ItemStack stack, Rubbing.Copy c) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("Whole", c.whole());
        t.putString("Key", c.key().id());
        t.putString("Facing", c.facing().id());
        ListTag faces = new ListTag();
        for (Rubbing.Entry e : c.entries()) {
            CompoundTag f = new CompoundTag();
            f.putIntArray("At", new int[] {e.dx(), e.dy(), e.dz()});
            f.putString("Face", e.face().id());
            f.putString("Strokes", String.join("|", e.strokes()));
            faces.add(f);
        }
        t.put("Faces", faces);
        stack.getOrCreateTag().put(TAG, t);
    }

    static Rubbing.Copy read(ItemStack stack) {
        if (!full(stack)) return null;
        CompoundTag t = stack.getTag().getCompound(TAG);
        Side key = side(t.getString("Key")), facing = side(t.getString("Facing"));
        if (key == null || facing == null) return null;
        List<Rubbing.Entry> entries = new ArrayList<>();
        for (Tag x : t.getList("Faces", Tag.TAG_COMPOUND)) {
            CompoundTag f = (CompoundTag) x;
            int[] at = f.getIntArray("At");
            Side s = side(f.getString("Face"));
            if (at.length != 3 || s == null) continue;
            String enc = f.getString("Strokes");
            entries.add(new Rubbing.Entry(at[0], at[1], at[2], s, enc.isEmpty() ? List.of() : Arrays.asList(enc.split("\\|"))));
        }
        return entries.isEmpty() ? null : new Rubbing.Copy(t.getBoolean("Whole"), key, facing, entries);
    }

    private static Side side(String id) {
        for (Side s : Side.values()) if (s.id().equals(id)) return s;
        return null;
    }
}
