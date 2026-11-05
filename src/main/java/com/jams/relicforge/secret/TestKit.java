package com.jams.relicforge.secret;

import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.secret.Carrier;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.item.TornPageItem;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

/**
 * The secrets test kit (rf660, admins only): {@code /relicforge secrets goto clue|seal <n>} takes you to a clue or a seal's
 * site and sets every level's clock to the hour it keeps, so a solo op can walk the whole roll without hunting. A clue or
 * site that isn't up yet is set up beside you once you're in its level (the first call takes you there). Carriers that
 * aren't a place (pages, badges, the Ledger, the binder) are handed over or named instead.
 */
public final class TestKit {
    private TestKit() {}

    /** Day time at the middle of each time of day (dawn, day, dusk, midnight), as {@link SealRules#timeOfDay} counts. */
    static long dayTime(int hour) {
        return hour * 6000L + 2000L;
    }

    /** Sets every level to {@code hour} (keeping the day count); returns its name, or "" for none. */
    static String setHour(MinecraftServer server, int hour) {
        if (hour < 0) return "";
        for (ServerLevel l : server.getAllLevels()) {
            long now = l.getDayTime();
            l.setDayTime(now - Math.floorMod(now, 24000L) + dayTime(hour));
        }
        // House hours run on the building's clock (audit 2026-11-04 Q3 A): set it too.
        long house = WorldSecrets.houseTime(server);
        WorldSecrets.setHouseTime(server, house - Math.floorMod(house, 24000L) + dayTime(hour));
        return "; time set to " + Word.values()[Word.DAWN.ordinal() + hour].name().toLowerCase(Locale.ROOT);
    }

    /** The first time word in any of a seal's Facts, or -1. */
    static int sealHour(SecretWeb w, SecretWeb.Seal s) {
        for (int f : s.facts()) {
            for (int t : w.facts.get(f).line()) {
                if (FactKind.raw(t)) continue;
                int o = t - Word.DAWN.ordinal();
                if (o >= 0 && o < 4) return o;
            }
        }
        return -1;
    }

    // --- clues ---------------------------------------------------------------------------------------

    /** Takes {@code p} to clue {@code id}; returns what happened (null: no such clue). */
    public static String clue(ServerPlayer p, int id) {
        MinecraftServer server = p.server;
        SecretWeb w = WorldSecrets.web(server);
        if (id < 0 || id >= w.clues.size()) return null;
        SecretWeb.Clue c = w.clues.get(id);
        Carrier carrier = SealRules.inGame(c.carrier());
        String name = "Clue " + id + " (" + carrier.name().toLowerCase(Locale.ROOT) + ", fact " + c.fact() + " of seal " + w.facts.get(c.fact()).seal() + ")";
        boolean hours = carrier == Carrier.LIGHT || carrier == Carrier.SKY;
        String time = hours ? setHour(server, SealRules.clueHour(w, c)) : "";

        if (SealRules.placed(c)) {
            Clues d = Clues.of(server);
            Clues.Spot spot = d.spots.get(id);
            if (spot != null && goTo(p, spot)) return name + " at " + where(spot) + time;
            String home = SealRules.home(w, c);
            if (p.level() instanceof ServerLevel level && Clues.fits(level, home)) {
                if (Clues.set(server, d, w, level, c, p, level.getRandom(), null) && (spot = d.spots.get(id)) != null) {
                    goTo(p, spot);
                    return name + " set up beside you at " + where(spot) + time;
                }
                return name + ": no wall or floor near you to set it on; move and run it again";
            }
            if (!toLevel(p, home)) return name + ": its level (" + home + ") isn't loaded";
            return name + " belongs in " + (home == null ? "any Backrooms level" : home) + ": taken there, run it again to set it up";
        }

        switch (carrier) {
            case TORN_PAGE -> {
                ItemStack page = TornPageItem.clue(id, WorldSecrets.of(server).roll());
                if (!p.getInventory().add(page)) p.drop(page, false);
                return name + ": a Torn Page in your hands";
            }
            case SKY -> {
                if (p.level().dimension() != Level.OVERWORLD) return name + ": on the overworld sky; go up there and run it again" + time;
                int roll = WorldSecrets.of(server).roll();
                float yaw = Math.floorMod(roll * 61 + id * 137, 360);
                float elevation = 30 + Math.floorMod(roll * 7 + id * 29, 35);
                p.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), yaw, -elevation);
                // rf666: a sky line shows for a short spell once a day; set the clocks into today's.
                int hour = SealRules.clueHour(w, c), seed = com.jams.relicforge.core.secret.SkyRules.seed(yaw, elevation);
                for (ServerLevel l : server.getAllLevels()) {
                    l.setDayTime(com.jams.relicforge.core.secret.SkyRules.next(seed, hour, l.getDayTime()) + com.jams.relicforge.core.secret.SkyRules.SHOW / 4);
                }
                WorldSecrets.setHouseTime(server, com.jams.relicforge.core.secret.SkyRules.next(seed, hour, WorldSecrets.houseTime(server))
                        + com.jams.relicforge.core.secret.SkyRules.SHOW / 4);
                time = "; time set to its spell (" + com.jams.relicforge.core.secret.SkyRules.SHOW / 20 + " s)";
                return name + ": you're facing it on the sky (needs open sky overhead)" + time;
            }
            case FACSIMILE -> {
                return name + ": carried by a Facsimile (any that came for someone after the roll), dropped as a Torn Page when killed";
            }
            case LEDGER -> {
                return name + ": written in the Ledger's margin (open a Ledger)";
            }
            case BINDER -> {
                return name + ": a redacted bar in the advancements binder";
            }
            case INDEX -> {
                return name + ": a label beside a specimen case in the Annex";
            }
            default -> {
                return name;
            }
        }
    }

    // --- seals ---------------------------------------------------------------------------------------

    /** Takes {@code p} to seal {@code id}'s site; returns what happened (null: no such seal). */
    public static String seal(ServerPlayer p, int id) {
        MinecraftServer server = p.server;
        SecretWeb w = WorldSecrets.web(server);
        if (id < 0 || id >= w.seals.size()) return null;
        SecretWeb.Seal s = w.seals.get(id);
        SealRules.Site site = SealRules.site(s.kind());
        String name = "Seal " + id + " (" + s.kind().name().toLowerCase(Locale.ROOT) + ")"
                + (WorldSecrets.openSeals(server).contains(id) ? " [open]" : "");
        String time = setHour(server, sealHour(w, s));
        if (site == null) return name + ": no site" + time;
        switch (site) {
            case HEAD, THIN -> {
                SealSites d = SealSites.of(server);
                String level = SealSites.level(w, s);
                Clues.Spot spot = d.spots.get(id);
                if (spot == null && BackroomsLevels.of(p.level()) != null && level.equals(BackroomsLevels.of(p.level()).id())) {
                    SealSites.pass(server);
                    spot = d.spots.get(id);
                    if (spot == null) return name + ": no wall near you to hang it on; move and run it again" + time;
                }
                if (spot != null && goTo(p, spot)) return name + " at " + where(spot) + time;
                if (!toLevel(p, level)) return name + ": its level (" + level + ") isn't loaded";
                return name + " is in " + level + ": taken there, run it again to set it up" + time;
            }
            case FURNACE, ATHANOR, TABLE, ANVIL -> {
                var block = switch (site) {
                    case FURNACE -> ModBlocks.BELLOWS_FURNACE.get();
                    case ATHANOR -> ModBlocks.ATHANOR.get();
                    case TABLE -> ModBlocks.INSCRIPTION_TABLE.get();
                    default -> ModBlocks.FORGE_ANVIL.get();
                };
                ItemStack st = new ItemStack(block);
                if (!p.getInventory().add(st)) p.drop(st, false);
                return name + ": any " + st.getHoverName().getString() + " is its site; one is in your hands" + time;
            }
            case VALVE -> {
                var at = ResearchFloor.arrival(server);
                if (at == null) return name + ": the Research Floor isn't loaded";
                DimensionTravel.send(p, ResearchFloor.LEVEL, at.getValue(), 180);
                return name + ": the valve on the Containment gallery, Research Floor (you're at its arrival)" + time;
            }
            case STAFF_LIFT, SERVICE_LIFT, LOUNGE_DOOR -> {
                toLevel(p, BackroomsLevels.LOBBY.id());
                String what = site == SealRules.Site.LOUNGE_DOOR ? "the door with no handle beside a Lobby doorway"
                        : site == SealRules.Site.STAFF_LIFT ? "a Staff Lift in the Lobby's walls" : "a service lift in the Lobby's walls";
                return name + ": " + what + " (you're in the Lobby)" + time;
            }
            case HATCH -> {
                return name + ": the dome wall's stonework up under the build limit"
                        + (com.jams.relicforge.dome.Dome.wall() ? " (radius " + com.jams.relicforge.dome.Dome.radius() + ")" : " (no dome wall in this world)") + time;
            }
            case BREACH_GATE -> {
                return name + ": a shut Breach Gate's frame, outside the Annex" + time;
            }
            case JOURNAL -> {
                return name + ": crouch-use a page of the Archivist's journal before Act 1" + time;
            }
            case INDEX -> {
                return name + ": a specimen case in the Annex's Index" + time;
            }
            default -> {
                return name + time;
            }
        }
    }

    // --- how to open a seal (rf670) ------------------------------------------------------------------

    /** Seal {@code id}'s way in, in plain English, a line per Fact (null: no such seal). Spoilers, for testing. */
    public static List<String> how(MinecraftServer server, int id) {
        SecretWeb w = WorldSecrets.web(server);
        if (id < 0 || id >= w.seals.size()) return null;
        SecretWeb.Seal s = w.seals.get(id);
        java.util.Set<Integer> answered = WorldSecrets.answered(server);
        List<String> out = new java.util.ArrayList<>();
        boolean open = WorldSecrets.openSeals(server).contains(id);
        out.add("Seal " + id + " (" + s.kind().name().toLowerCase(Locale.ROOT) + ")" + (open ? " is OPEN" : "")
                + ". Site: " + siteText(w, s) + ". Answer every Fact below:");
        for (int f : s.facts()) {
            SecretWeb.Fact fact = w.facts.get(f);
            StringBuilder clues = new StringBuilder();
            for (int c : fact.clues()) clues.append(clues.length() == 0 ? "" : ", ").append(c);
            out.add((answered.contains(f) ? "[done] " : "[ ] ") + "Fact " + f + " (" + fact.kind().name().toLowerCase(Locale.ROOT)
                    + ", clues " + clues + "): " + factText(server, w, fact));
        }
        if (s.kind() == com.jams.relicforge.core.secret.SealKind.CANON_RECIPE) {
            // The canon book (Jams 2026-11-01): each page's rhythm at a Forge Anvil once the seal's open, and its power.
            var book = DeepSeals.book(server, id);
            for (int i = 0; i < book.size(); i++)
                out.add("Canon page " + (i + 1) + ": strike " + java.util.Arrays.toString(book.get(i).blows()) + " -> " + book.get(i).payload()
                        + (i == 0 ? " (the seal's own rhythm)" : " (a canon page, a rare boss drop)"));
        }
        return out;
    }

    /** Where a seal's site is. */
    static String siteText(SecretWeb w, SecretWeb.Seal s) {
        SealRules.Site site = SealRules.site(s.kind());
        if (site == null) return "none";
        return switch (site) {
            case STAFF_LIFT -> "a Staff Lift set in a Lobby wall beside a doorway";
            case SERVICE_LIFT -> "a service lift set in a Lobby wall beside a doorway";
            case LOUNGE_DOOR -> "the door with no handle beside a Lobby doorway";
            case VALVE -> "the Hive culture's release valve on the Research Floor's Containment gallery";
            case HATCH -> "the dome wall's stonework up under the build limit (climb a stair pillar)";
            case BREACH_GATE -> "a shut Breach Gate's frame, outside the Annex";
            case JOURNAL -> "a page of the Archivist's journal, crouch-used before Act 1";
            case ANVIL -> "any Forge Anvil";
            case INDEX -> "a specimen case in the Annex's Index";
            case HEAD -> "the Head portrait hung in the " + SealSites.level(w, s);
            case THIN -> "the thin wall in the " + SealSites.level(w, s);
            case FURNACE -> "any Bellows Furnace (crouch-use it)";
            case ATHANOR -> "any Athanor (crouch-use it)";
            case TABLE -> "any Inscription Table (crouch-use it)";
            case VAULT_DOME, VAULT_RENOVATION, VAULT_BLIND_MAIN, VAULT_KNOT, VAULT_BATHYSPHERE, VAULT_LINE, VAULT_CELL_ZERO, VAULT_DRAWER ->
                    "the Vault's door (the way Fact says where the Vault stands)";
        };
    }

    static String word(int token) {
        return com.jams.relicforge.core.secret.FactKind.english(token).replace('_', ' ');
    }

    static int digit(int token) {
        return Word.values()[token].ordinal();
    }

    static String time(int token) {
        return word(token) + " (" + switch (token - Word.DAWN.ordinal()) {
            case 0 -> "day time 23000-5000";
            case 1 -> "5000-11000";
            case 2 -> "11000-17000";
            default -> "17000-23000";
        } + ")";
    }

    /** What to do for one Fact. */
    static String factText(MinecraftServer server, SecretWeb w, SecretWeb.Fact f) {
        int[] l = f.line();
        int[] span = SealRules.answerSpan(f.kind(), l.length);
        String keyed = "at the site, press it for its panel and key " + SecretWeb.english(java.util.Arrays.copyOfRange(l, span[0], span[1]))
                + " (glyphs " + java.util.Arrays.toString(SealRules.keyed(w, f)) + "; the whole line " + SecretWeb.english(l) + " works too)";
        try {
            return switch (f.kind()) {
                case BELL_SEQUENCE -> {
                    StringBuilder g = new StringBuilder();
                    for (int i = 3; i < l.length; i++) g.append(i == 3 ? "" : ", ").append(digit(l[i]));
                    yield "in the " + word(l[0]) + ", ring a bell in groups of " + g + " strikes, pausing between groups";
                }
                case THIN_WALL -> "in the " + word(l[0]) + ", at " + time(l[3]) + ", face " + word(l[1]) + " and knock (hit) a wall at least twice";
                case PLACE -> {
                    int[] o = com.jams.relicforge.core.secret.ActRules.place(l);
                    BlockPos spawn = server.overworld().getSharedSpawnPos();
                    yield "crouch still " + com.jams.relicforge.core.secret.ActRules.STILL + " s within " + com.jams.relicforge.core.secret.ActRules.PLACE_NEAR
                            + " blocks of x " + (spawn.getX() + o[0]) + ", z " + (spawn.getZ() + o[1]) + " in the overworld (" + word(l[0]) + " of spawn)";
                }
                case WAY -> {
                    int[] o = com.jams.relicforge.core.secret.ActRules.way(l);
                    com.jams.relicforge.core.withheld.Suite v = com.jams.relicforge.withheld.Vaults.suite(w, f);
                    net.minecraft.server.level.ServerLevel home = v == null ? null : com.jams.relicforge.withheld.Vaults.home(server, v);
                    BlockPos a = home == null ? BlockPos.ZERO : com.jams.relicforge.withheld.Vaults.anchor(home);
                    yield "crouch still " + com.jams.relicforge.core.secret.ActRules.STILL + " s within " + com.jams.relicforge.core.secret.ActRules.PLACE_NEAR
                            + " blocks of x " + (a.getX() + o[0]) + ", z " + (a.getZ() + o[1]) + " in " + (home == null ? "?" : home.dimension().location())
                            + " (the Vault stands there)";
                }
                case RITE -> {
                    Word verb = com.jams.relicforge.core.secret.ActRules.riteVerb(l);
                    String how = switch (verb) {
                        case OPEN -> "open (doors, trapdoors, gates, chests, barrels)";
                        case RING -> "ring a bell";
                        case KNOCK -> "knock on a wall";
                        case BURN -> "throw something into fire or lava";
                        case SLEEP -> "lie down in a bed";
                        default -> "crouch still 10 s (each ten seconds counts one)";
                    };
                    yield "in the " + word(l[2]) + ", " + how + ", " + Math.max(1, digit(l[3])) + " times within a minute";
                }
                case HOUR -> "in the " + word(l[0]) + ", at " + time(l[1]) + ", crouch still " + com.jams.relicforge.core.secret.ActRules.STILL + " s beside a door";
                case SLEEP_SPOT -> "in the " + word(l[1]) + ", at " + time(l[3]) + ", lie down in a bed whose head points " + word(l[2]);
                case WAIT_TIME -> "in the " + word(l[3]) + ", crouch still " + (digit(l[1]) * 10 + digit(l[2])) + " s (up to "
                        + com.jams.relicforge.core.secret.ActRules.WAIT_SLACK + " s more), then stand";
                case HEAD_TELL -> "be in the " + word(l[0]) + " Department Head's room when it lands move #" + digit(l[1])
                        + " of its room moves in name order (counted from 0, round its own moves; which moves it has depends on its parts)"
                        + (l[2] == Word.NOT.ordinal() ? "; once open, every OTHER move leaves it open, for half as long" : "");
                case LIFT_CALL -> {
                    StringBuilder g = new StringBuilder(word(l[1]));
                    for (int i = 2; i < l.length; i++) g.append(", ").append(digit(l[i]));
                    yield "in the " + word(l[0]) + ", press a lift's call plate (by a lift door) and key " + g + " then pull its lever";
                }
                case ALLOY_WORD -> {
                    List<String> ids = new java.util.ArrayList<>();
                    for (var m : com.jams.relicforge.RelicContent.artifacts().materials()) ids.add(m.id());
                    yield "forge an artifact with " + String.join(" and ", com.jams.relicforge.core.secret.DeepRules.picks(new int[] {l[0], l[1]}, ids))
                            + " both in the clutch";
                }
                case BREW_ORDER -> {
                    List<String> ids = new java.util.ArrayList<>();
                    for (var r : com.jams.relicforge.RelicContent.reagents().all()) ids.add(r.id());
                    yield "brew and seal " + String.join(", then ", com.jams.relicforge.core.secret.DeepRules.picks(new int[] {l[0], l[1], l[2]}, ids))
                            + ", in that order";
                }
                case KNOCK_PATTERN -> "at the site, hit it in groups of " + java.util.Arrays.toString(SealRules.knocks(f))
                        + " knocks (a pause of " + SealRules.GROUP_GAP / 20.0 + " s or more between groups, " + SealRules.PATTERN_END / 20.0 + " s quiet to finish)";
                case FORGE_SEQUENCE -> "at a Forge Anvil, strike " + java.util.Arrays.toString(SealRules.knocks(f)) + " in order (1 light, 2 medium, 3 heavy)";
                default -> keyed;
            };
        } catch (RuntimeException e) {
            return keyed;
        }
    }

    // --- getting there -------------------------------------------------------------------------------

    static String where(Clues.Spot s) {
        return s.pos().getX() + " " + s.pos().getY() + " " + s.pos().getZ() + " in " + s.dim().getPath();
    }

    /** Stands {@code p} two blocks out from the thing at {@code s}, facing it. False if its level is gone. */
    static boolean goTo(ServerPlayer p, Clues.Spot s) {
        ServerLevel level = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, s.dim()));
        if (level == null) return false;
        BlockState st = level.getBlockState(s.pos());
        Direction out = st.hasProperty(HorizontalDirectionalBlock.FACING) ? st.getValue(HorizontalDirectionalBlock.FACING) : Direction.NORTH;
        BlockPos stand = s.pos().relative(out, 2);
        // Down to a floor with room to stand (a wall notice hangs above it).
        for (int i = 0; i < 4 && level.getBlockState(stand.below()).isAir(); i++) stand = stand.below();
        Vec3 eye = Vec3.atBottomCenterOf(stand).add(0, p.getEyeHeight(), 0);
        Vec3 d = Vec3.atCenterOf(s.pos()).subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        if (level != p.level()) DimensionTravel.send(p, level.dimension(), Vec3.atBottomCenterOf(stand), yaw);
        p.teleportTo(level, stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, yaw, pitch);
        return true;
    }

    /** Into a clue or site's home level: a Backrooms level, the Research Floor or an Off-Plan floor (null: the Lobby). */
    static boolean toLevel(ServerPlayer p, String home) {
        if (SealRules.RESEARCH_FLOOR.equals(home)) {
            var at = ResearchFloor.arrival(p.server);
            return at != null && DimensionTravel.send(p, ResearchFloor.LEVEL, at.getValue(), 180);
        }
        if (SealRules.OFF_PLAN.equals(home)) {
            CompoundTag from = new CompoundTag();
            from.putString("Dim", p.level().dimension().location().toString());
            from.putLong("Pos", p.blockPosition().south().asLong());
            return OffPlan.ride(p.server, 1, List.of(p), p.level().dimension() == OffPlan.level() ? null : from) >= 0;
        }
        BackroomsLevels.Def def = BackroomsLevels.byId(home == null ? BackroomsLevels.LOBBY.id() : home);
        if (def == null) return false;
        if (p.level().dimension().equals(def.key())) return true;
        var plan = BackroomsLevels.plan(def.id());
        if (plan == null || p.server.getLevel(def.key()) == null) return false;
        long salt = com.jams.relicforge.core.random.Seeds.combine(p.getUUID().getMostSignificantBits(), p.level().getGameTime());
        int[] a = plan.arrival(salt, BackroomsLevels.epochs(def.id()));
        return DimensionTravel.send(p, def.key(), new Vec3(a[0] + 0.5, a[1], a[2] + 0.5), 0);
    }
}
