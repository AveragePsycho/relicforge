package com.jams.relicforge.season;

import com.jams.relicforge.core.season.WipeSection;
import com.jams.relicforge.core.season.WipeSpec;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * /relicforge season (season soft wipe; admins at permission level 3):
 * <pre>
 *   season                                  the season, its fade rule and who is queued
 *   season wipe &lt;players|everyone&gt; [words]  preview a wipe (words: where ..., only ..., keep ..., items ..., claims; core.season.WipeSpec)
 *   season turn [name] [keep &lt;sections&gt;] [erase]  preview a new season for everyone (erase: old pieces vanish, no keepsakes)
 *   season sweep start|stop                 clear every crafting station on the server as chunks load (no wipe), or end it
 *   season blight                           preview the Blight starting over on its own (no season turn, nobody wiped)
 *   season confirm &lt;code&gt;                   carry out the previewed wipe or turn (60 s, same admin)
 *   season undo &lt;player&gt;                    put back the player's last wipe this season (they must be online)
 *   season hall                             last seasons' Hall of Records
 * </pre>
 * Nothing happens without the confirm; blocks, vanilla items and vanilla XP are never touched.
 */
public final class SeasonCommands {
    private SeasonCommands() {}

    /** How long a preview's code stands (ms). */
    private static final long CODE_LIFE = 60_000;

    private record Pending(String admin, long at, Runnable run) {}

    private static final Map<String, Pending> PENDING = new HashMap<>();
    private static final Random CODES = new Random();

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("season").requires(s -> s.hasPermission(3))
                .executes(SeasonCommands::status)
                .then(Commands.literal("wipe")
                        .then(Commands.literal("everyone")
                                .executes(c -> guarded(c, "wipe", x -> wipe(x, null, "")))
                                .then(Commands.argument("words", StringArgumentType.greedyString()).suggests((c, b) -> words(b, false))
                                        .executes(c -> guarded(c, "wipe", x -> wipe(x, null, StringArgumentType.getString(x, "words"))))))
                        .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                .executes(c -> guarded(c, "wipe", x -> wipe(x, GameProfileArgument.getGameProfiles(x, "players"), "")))
                                .then(Commands.argument("words", StringArgumentType.greedyString()).suggests((c, b) -> words(b, false))
                                        .executes(c -> guarded(c, "wipe", x -> wipe(x, GameProfileArgument.getGameProfiles(x, "players"), StringArgumentType.getString(x, "words")))))))
                .then(Commands.literal("turn")
                        .executes(c -> guarded(c, "turn", x -> turn(x, "")))
                        .then(Commands.argument("words", StringArgumentType.greedyString()).suggests((c, b) -> words(b, true))
                                .executes(c -> guarded(c, "turn", x -> turn(x, StringArgumentType.getString(x, "words"))))))
                .then(Commands.literal("blight").executes(SeasonCommands::blight))
                .then(Commands.literal("sweep").then(Commands.literal("start").executes(c -> {
                    say(c, "Station sweep preview: every Relicforge crafting station on the server comes out with what's in it, nothing dropped:");
                    say(c, "  loaded chunks now, the rest as they first load; stations built after the sweep reaches a chunk stay. Nobody is wiped.");
                    say(c, "  take a world backup first: this can't be undone");
                    String admin = c.getSource().getTextName();
                    MinecraftServer server = c.getSource().getServer();
                    prompt(c, code(admin, () -> {
                        StationSweep.start(server, admin);
                        done(c, "The station sweep has started.");
                    }), "every crafting station");
                    return 1;
                })).then(Commands.literal("stop").executes(c -> {
                    if (StationSweep.stop(c.getSource().getServer())) {
                        say(c, "The station sweep has stopped.");
                        return 1;
                    }
                    return fail(c, "No station sweep is going.");
                })))
                .then(Commands.literal("confirm")
                        .then(Commands.argument("code", StringArgumentType.word()).executes(c -> guarded(c, "confirm", SeasonCommands::confirm))))
                .then(Commands.literal("undo")
                        .then(Commands.argument("player", GameProfileArgument.gameProfile()).executes(c -> guarded(c, "undo", SeasonCommands::undo))))
                .then(Commands.literal("hall").executes(SeasonCommands::hall));
    }

    /**
     * A line to whoever ran it. Sent as a system message, not as command feedback: with the sendCommandFeedback game
     * rule off (common on servers) feedback is hidden and the previews and confirm codes never showed (Jams 2026-11-02).
     */
    private static void say(CommandContext<CommandSourceStack> c, String line) {
        c.getSource().sendSystemMessage(Component.literal(line));
    }

    /** A gold line to whoever ran it (what was carried out; seasons/log.txt keeps the record). */
    private static void done(CommandContext<CommandSourceStack> c, String line) {
        c.getSource().sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.GOLD));
    }

    /** Runs a subcommand; anything it throws is said in chat and logged rather than lost. */
    private static int guarded(CommandContext<CommandSourceStack> c, String what, com.mojang.brigadier.Command<CommandSourceStack> run) {
        try {
            return run.run(c);
        } catch (CommandSyntaxException e) {
            return fail(c, e.getMessage());
        } catch (RuntimeException | LinkageError e) {
            com.jams.relicforge.RelicForge.LOGGER.error("[Relicforge] season {} failed", what, e);
            return fail(c, "season " + what + " failed: " + e + " (full error in the server log)");
        }
    }

    // --- suggestions for the words after wipe / turn ---------------------------------------------------------------

    private static final List<String> WHERE = List.of("level>=40", "power>=70", "prestige>=1", "pages>=1", "peak>=60", "owns>=fabled", "played>=10h", "seen<30d");
    private static final List<String> ITEMS = List.of("rank>=fabled", "rank<=rare", "kind=relic", "kind=artifact", "kind=emblem", "kind=shard", "kind=material");
    private static final List<String> WIPE_WORDS = List.of("where", "only", "keep", "items", "claims", "erase", "stations");

    /** Suggests the next word: a keyword, or after where / only / keep / items what goes there. */
    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> words(
            com.mojang.brigadier.suggestion.SuggestionsBuilder b, boolean turn) {
        String all = b.getRemaining();
        int cut = all.lastIndexOf(' ') + 1;
        String done = all.substring(0, cut), last = all.substring(cut).toLowerCase(Locale.ROOT);
        String[] prev = done.trim().isEmpty() ? new String[0] : done.trim().toLowerCase(Locale.ROOT).split("\\s+");
        String mode = null;
        for (String w : prev) {
            if (WIPE_WORDS.contains(w) || w.equals("and")) mode = w.equals("and") ? mode : w;
        }
        List<String> options = new ArrayList<>();
        if (turn) {
            options.addAll(List.of("keep", "erase"));
            if ("keep".equals(mode)) for (WipeSection ws : WipeSection.values()) options.add(ws.id());
        } else {
            options.addAll(WIPE_WORDS);
            if ("where".equals(mode)) options.addAll(WHERE);
            if ("only".equals(mode) || "keep".equals(mode)) for (WipeSection ws : WipeSection.values()) options.add(ws.id());
            if ("items".equals(mode)) options.addAll(ITEMS);
            if (prev.length > 0 && prev[prev.length - 1].equals("stations")) options.add("everywhere");
        }
        com.mojang.brigadier.suggestion.SuggestionsBuilder at = b.createOffset(b.getStart() + cut);
        for (String o : options) if (o.startsWith(last) && !java.util.Arrays.asList(prev).contains(o)) at.suggest(o);
        return at.buildFuture();
    }

    private static int fail(CommandContext<CommandSourceStack> c, String why) {
        c.getSource().sendFailure(Component.literal(why));
        return 0;
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        SeasonData d = SeasonData.of(c.getSource().getServer());
        say(c, d.season() == 0 ? "No season has turned yet (season 0)." : "Season " + d.season() + ": " + d.name()
                + (d.fadeBelow() > 0 ? "; relics and artifacts made before season " + d.fadeBelow() + " fade on sight" : ""));
        say(c, d.known().size() + " players known; " + d.queued().size() + " wipes queued for offline players");
        d.queued().forEach((id, q) -> say(c, "  " + name(c.getSource().getServer(), id) + ": " + (q.spec().isEmpty() ? "everything" : q.spec()) + " (by " + q.by() + ")"));
        if (d.sweepBy != null) say(c, "  station sweep going (by " + d.sweepBy + "), " + StationSweep.count(d) + " chunks through");
        d.purges().forEach((id, pu) -> say(c, "  claim purge for " + pu.name() + ": " + pu.left() + " chunk(s) not loaded yet"));
        return d.season();
    }

    private static String name(MinecraftServer server, UUID id) {
        SeasonData.Known k = SeasonData.of(server).known().get(id);
        if (k != null) return k.name();
        return server.getProfileCache() == null ? id.toString()
                : server.getProfileCache().get(id).map(GameProfile::getName).orElse(id.toString());
    }

    // --- wipe -----------------------------------------------------------------------------------------------------------

    private static int wipe(CommandContext<CommandSourceStack> c, Collection<GameProfile> named, String words) {
        WipeSpec spec;
        try {
            spec = WipeSpec.parse(words);
        } catch (IllegalArgumentException e) {
            return fail(c, e.getMessage());
        }
        MinecraftServer server = c.getSource().getServer();
        List<GameProfile> who = new ArrayList<>();
        if (named != null) who.addAll(named);
        else for (UUID id : SeasonProfiles.everyone(server)) who.add(new GameProfile(id, name(server, id)));
        List<ServerPlayer> online = new ArrayList<>();
        List<GameProfile> offline = new ArrayList<>();
        say(c, "Season wipe preview: " + spec.describe());
        SeasonLog.write(server, "wipe preview by " + c.getSource().getTextName() + ": " + (named == null ? "everyone" : named.stream().map(GameProfile::getName).toList()) + " " + words);
        for (GameProfile g : who) {
            ServerPlayer p = server.getPlayerList().getPlayer(g.getId());
            if (p != null) {
                if (!spec.where().test(SeasonProfiles.of(p))) continue;
                SeasonWipe.Tally t = SeasonWipe.plan(p, spec);
                String claims = claimLine(server, g, spec);
                if (t.empty() && claims.isEmpty()) continue;
                online.add(p);
                say(c, "  " + t.line() + claims);
            } else {
                if (!spec.where().test(SeasonProfiles.of(server, g))) continue;
                offline.add(g);
                say(c, "  " + g.getName() + ": offline, queued for their next login" + claimLine(server, g, spec));
            }
        }
        if (spec.stations() == WipeSpec.ALL_STATIONS)
            say(c, "  every Relicforge crafting station on the server comes out with what's in it, nothing dropped: loaded chunks now, the rest as they first load (season sweep stop ends it); this can't be undone");
        if (online.isEmpty() && offline.isEmpty() && spec.stations() != WipeSpec.ALL_STATIONS) return fail(c, "Nobody matches; nothing to wipe.");
        if (spec.purgesClaims() && !com.jams.relicforge.compat.ClaimsCompat.loaded())
            return fail(c, "'claims' needs Open Parties and Claims, which isn't installed.");
        String admin = c.getSource().getTextName();
        String code = code(admin, () -> {
            for (ServerPlayer p : online) if (!p.hasDisconnected()) SeasonWipe.apply(p, spec, admin);
            if (spec.stations() == WipeSpec.ALL_STATIONS) StationSweep.start(server, admin);
            if (spec.purgesClaims()) {
                for (ServerPlayer p : online) ClaimPurge.start(server, p.getUUID(), p.getGameProfile().getName(), spec, admin);
                for (GameProfile g : offline) ClaimPurge.start(server, g.getId(), g.getName(), spec, admin);
            }
            for (GameProfile g : offline) {
                SeasonService.queue(server, g.getId(), spec, admin);
                SeasonLog.write(server, "queued " + (spec.encode().isEmpty() ? "everything" : spec.encode()) + " for " + g.getName() + " by " + admin);
            }
            done(c, "Wiped " + online.size() + " online, queued " + offline.size()
                    + " offline. /relicforge season undo <player> puts one back.");
        });
        prompt(c, code, online.size() + offline.size() + " player(s)");
        return online.size() + offline.size();
    }

    /** The preview's word on a player's claims: how many chunks the purge will go through. */
    private static String claimLine(MinecraftServer server, GameProfile g, WipeSpec spec) {
        if (!spec.purgesClaims()) return "";
        Map<String, Set<Long>> claims = ClaimPurge.claims(server, g.getId());
        if (claims == null) return "; claims can't be read";
        int n = 0;
        for (Set<Long> s : claims.values()) n += s.size();
        return n == 0 ? "; no claims" : "; claims: " + n + " chunk" + (n == 1 ? "" : "s") + " in " + claims.size()
                + " dimension" + (claims.size() == 1 ? "" : "s") + " (loaded ones now, the rest as they load)";
    }

    // --- turn -----------------------------------------------------------------------------------------------------------

    private static int turn(CommandContext<CommandSourceStack> c, String words) {
        boolean erase = (" " + words.toLowerCase(Locale.ROOT) + " ").contains(" erase ");
        if (erase) words = (" " + words + " ").replaceAll("(?i)\\serase\\s", " ").trim();
        String name = words;
        Set<WipeSection> kept = EnumSet.noneOf(WipeSection.class);
        int k = (" " + words.toLowerCase(Locale.ROOT) + " ").indexOf(" keep ");
        if (k >= 0) {
            name = words.substring(0, Math.max(0, k)).trim();
            for (String s : words.substring(Math.min(words.length(), k + 5)).trim().split("[,\\s]+")) {
                if (s.isEmpty()) continue;
                WipeSection ws = WipeSection.byId(s);
                if (ws == null) return fail(c, "No section '" + s + "'");
                kept.add(ws);
            }
        }
        MinecraftServer server = c.getSource().getServer();
        SeasonData d = SeasonData.of(server);
        WipeSpec spec = SeasonService.turnSpec(kept, erase);
        String title = name.isBlank() ? "Season " + com.jams.relicforge.core.leaf.Leaves.roman(d.season() + 1) : name.trim();
        say(c, "Season turn preview: " + title + " (season " + (d.season() + 1) + ")");
        say(c, "  everyone loses " + spec.describe() + "; offline players as they next log in");
        say(c, "  the Blight starts over (every Hive comes down, it waits for a Mutant), the Archivist sleeps, calamities and Transcendent places are free");
        if (spec.has(WipeSection.RELICS) || spec.has(WipeSection.ARTIFACTS))
            say(c, erase ? "  relics and artifacts made before it vanish wherever they're next seen (erase: no keepsakes, and season undo can't bring those back); blocks and builds stay"
                    : "  relics and artifacts made before it fade into keepsakes wherever they're next seen; blocks and builds stay");
        say(c, "  take a world backup first: a turn can't be undone as a whole (each player's part can, with season undo)");
        for (ServerPlayer p : server.getPlayerList().getPlayers()) say(c, "  " + SeasonWipe.plan(p, spec).line());
        String admin = c.getSource().getTextName();
        String code = code(admin, () -> {
            List<SeasonWipe.Tally> done = SeasonService.turn(server, title, spec, admin);
            done(c, title + " has begun. " + done.size() + " online wiped; the rest on login.");
        });
        prompt(c, code, "the whole server");
        return 1;
    }

    // --- blight ---------------------------------------------------------------------------------------------------------

    /** The turn's Blight fresh start alone: every Hive down quietly, the Blight waiting for a Mutant again. */
    private static int blight(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        say(c, "Blight reset preview: every Hive in every dimension comes down quietly (Holds and roots with it, nothing dropped),");
        say(c, "  Convergences end, and the Blight waits for a Mutant to fall again. Players, items and the season stay as they are.");
        say(c, "  take a world backup first: this can't be undone");
        String admin = c.getSource().getTextName();
        String code = code(admin, () -> {
            int downed = com.jams.relicforge.blight.Hives.seasonFreshStart(server);
            SeasonLog.write(server, "Blight reset by " + admin + " (" + downed + " Hives brought down)");
            done(c, "The Blight starts over: " + downed + " Hives brought down.");
        });
        prompt(c, code, "the Blight");
        return 1;
    }

    // --- confirm, undo, hall ---------------------------------------------------------------------------------------------

    private static String code(String admin, Runnable run) {
        long now = System.currentTimeMillis();
        PENDING.values().removeIf(p -> now - p.at() > CODE_LIFE);
        String code;
        do {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 4; i++) b.append((char) ('a' + CODES.nextInt(26)));
            code = b.toString();
        } while (PENDING.containsKey(code));
        PENDING.put(code, new Pending(admin, now, run));
        return code;
    }

    private static void prompt(CommandContext<CommandSourceStack> c, String code, String what) {
        c.getSource().sendSystemMessage(Component.literal("Nothing has happened yet. To wipe " + what + ", within 60 s: /relicforge season confirm " + code)
                .withStyle(ChatFormatting.YELLOW));
    }

    private static int confirm(CommandContext<CommandSourceStack> c) {
        String code = StringArgumentType.getString(c, "code").toLowerCase(Locale.ROOT);
        Pending p = PENDING.get(code);
        if (p == null || System.currentTimeMillis() - p.at() > CODE_LIFE) {
            PENDING.remove(code);
            return fail(c, "No such preview, or it's over 60 s old: run it again.");
        }
        if (!p.admin().equals(c.getSource().getTextName())) return fail(c, "That preview was " + p.admin() + "'s.");
        PENDING.remove(code);
        p.run().run();
        return 1;
    }

    private static int undo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        int n = 0;
        for (GameProfile g : GameProfileArgument.getGameProfiles(c, "player")) {
            ServerPlayer p = c.getSource().getServer().getPlayerList().getPlayer(g.getId());
            if (p == null) {
                fail(c, g.getName() + " has to be online to be put back.");
                continue;
            }
            if (SeasonWipe.undo(p, c.getSource().getTextName())) {
                n++;
                say(c, g.getName() + ": the last wipe is put back (items taken from their pack come back through Owed).");
            } else fail(c, g.getName() + " has no wipe this season to put back.");
        }
        return n;
    }

    private static int hall(CommandContext<CommandSourceStack> c) {
        List<SeasonData.Hall> halls = SeasonData.of(c.getSource().getServer()).halls();
        if (halls.isEmpty()) return fail(c, "No season has closed yet.");
        for (SeasonData.Hall h : halls) {
            say(c, h.name() + " (season " + h.season() + "):");
            for (String l : h.lines()) say(c, "  " + l.replace('|', ' '));
        }
        return halls.size();
    }
}
