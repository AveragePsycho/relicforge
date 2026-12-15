package com.jams.relicforge.command;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.fusion.ForgeEvaluator;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.variant.VariantHealth;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Developer commands, op level 2:
 *   /relicforge generate <rarity> [seed]   roll a relic into your inventory
 *   /relicforge guide unlock [players]     write every hidden Smith's Guide page in (grants the advancements they wait on)
 *   /relicforge relic <delivery|form> [element] [rarity]   roll until a relic with that delivery or form (and element) comes up
 *   /relicforge fuse [dialMana]            forge the relics in your hotbar (perfect dial if omitted)
 *   /relicforge forgecheck                 show the forge reading for your hotbar relics
 *   /relicforge setlevel <level>           set the held relic's level (to see shifts unlock)
 *   /relicforge hurt <amount> [type]       take book-scale damage, to test the variant health layer
 *   /relicforge refill                     refill Mana and Stamina and clear cooldowns
 *   /relicforge inspect                    list the afflictions on the creature you're looking at
 *   /relicforge bearer [rarity]            give the mob you're looking at a rolled set of relics
 *   /relicforge bearer held                give the mob you're looking at a copy of your held relic
 *   /relicforge bearer clear               take a mob's relics away
 *   /relicforge backrooms                  noclip into the Backrooms
 *   /relicforge backrooms leave            go back the way you came
 *   /relicforge backrooms piece <id>       jump to the nearest set piece of that kind (inside the Backrooms)
 *   /relicforge backrooms shuffle          a big shift now in the level you're in
 *   /relicforge backrooms bosshelp         rf293: the Department Head test commands (go, lair, boss info|move|stage|kill|clear, kit, noise)
 *   /relicforge backrooms sunken <form>     Abyss step 3: a fish|bell|fry|crawler|angler of the Abyss in front of you (fry: a school)
 *   /relicforge backrooms watermimic       Abyss step 3: a water mimic hidden in front of you (buoy, boat, lamp, chair, air pocket)
 *   /relicforge backrooms abyss <kind>     Abyss step 4: to the nearest screen|aquarium|escalator|whale_fall|pool|vent (or any kind) in the Abyss
 *   /relicforge artifact [rarity] [kind|any] [material|any] [quality]   roll an artifact into your inventory
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RelicCommand {
    private RelicCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        // Anyone can ask for another copy of the Smith's Guide.
        d.register(Commands.literal("relicguide").executes(RelicCommand::guide));
        d.register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(com.jams.relicforge.research.ResearchCommands.node())
                .then(com.jams.relicforge.leaf.LeafCommands.node()) // New Leaf: pages without a board
                .then(com.jams.relicforge.season.SeasonCommands.node()) // seasons: soft wipes and season turns (level 3)
                .then(com.jams.relicforge.pvp.PvpCommands.node()) // Backrooms PvP: Standings and pretend kills
                .then(com.jams.relicforge.blight.spine.SpineCommands.node()) // the mid-game spine
                .then(com.jams.relicforge.archivist.ArchivistCommands.node())
                .then(com.jams.relicforge.archivist.fight.FightCommands.node()) // Act 1 and the Godbox
                .then(Commands.literal("generate")
                        .then(Commands.argument("rarity", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Rarity.values()).map(Rarity::id), b))
                                .executes(c -> generate(c, c.getSource().getLevel().getRandom().nextLong()))
                                .then(Commands.argument("seed", LongArgumentType.longArg())
                                        .executes(c -> generate(c, LongArgumentType.getLong(c, "seed"))))))
                .then(Commands.literal("relic")
                        .then(Commands.argument("delivery", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(
                                        RelicContent.pool().entries(com.jams.relicforge.core.axis.AxisType.DELIVERY).stream(),
                                        RelicContent.pool().entries(com.jams.relicforge.core.axis.AxisType.FORM).stream()).map(e -> e.id()), b))
                                .executes(c -> relic(c, "", null))
                                .then(Commands.argument("element", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(RelicContent.pool()
                                                .entries(com.jams.relicforge.core.axis.AxisType.ELEMENT).stream().map(e -> e.id()), b))
                                        .executes(c -> relic(c, StringArgumentType.getString(c, "element"), null))
                                        .then(Commands.argument("rarity", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Rarity.values()).map(Rarity::id), b))
                                                .executes(c -> relic(c, StringArgumentType.getString(c, "element"),
                                                        StringArgumentType.getString(c, "rarity")))))))
                .then(Commands.literal("fuse")
                        .executes(c -> fuse(c, Double.NaN))
                        .then(Commands.argument("dialMana", DoubleArgumentType.doubleArg(0))
                                .executes(c -> fuse(c, DoubleArgumentType.getDouble(c, "dialMana")))))
                .then(Commands.literal("forgecheck").executes(RelicCommand::forgeCheck))
                .then(Commands.literal("twin").executes(RelicCommand::twin))
                .then(Commands.literal("inspect").executes(RelicCommand::inspect))
                .then(Commands.literal("pocket")
                        .then(Commands.literal("list").executes(RelicCommand::pocketList))
                        .then(Commands.literal("clear").executes(RelicCommand::pocketClear))
                        .then(Commands.literal("fill").executes(RelicCommand::pocketFill))
                        .then(Commands.literal("tier").then(Commands.argument("tier", IntegerArgumentType.integer(0, 2))
                                .executes(c -> pocketTier(c, IntegerArgumentType.getInteger(c, "tier"))))))
                .then(Commands.literal("guide").executes(RelicCommand::guide)
                        .then(Commands.literal("unlock")
                                .executes(c -> guideUnlock(c, List.of(c.getSource().getPlayerOrException())))
                                .then(Commands.argument("players", net.minecraft.commands.arguments.EntityArgument.players())
                                        .executes(c -> guideUnlock(c, net.minecraft.commands.arguments.EntityArgument.getPlayers(c, "players"))))))
                .then(Commands.literal("bearer")
                        .executes(c -> bearer(c, null))
                        .then(Commands.literal("held").executes(RelicCommand::bearerHeld))
                        .then(Commands.literal("clear").executes(RelicCommand::bearerClear))
                        .then(Commands.argument("rarity", StringArgumentType.word())
                                .executes(c -> bearer(c, StringArgumentType.getString(c, "rarity")))))
                .then(Commands.literal("annex")
                        .then(Commands.literal("open").executes(c -> annexOpen(c, 1, ""))
                                .then(Commands.argument("tier", IntegerArgumentType.integer(1, 10000))
                                        .executes(c -> annexOpen(c, IntegerArgumentType.getInteger(c, "tier"), ""))
                                        .then(Commands.argument("risks", StringArgumentType.greedyString())
                                                .executes(c -> annexOpen(c, IntegerArgumentType.getInteger(c, "tier"), StringArgumentType.getString(c, "risks"))))))
                        .then(Commands.literal("key").executes(c -> annexKey(c, 1, ""))
                                .then(Commands.argument("tier", IntegerArgumentType.integer(1, 10000))
                                        .executes(c -> annexKey(c, IntegerArgumentType.getInteger(c, "tier"), ""))
                                        .then(Commands.argument("risks", StringArgumentType.greedyString())
                                                .executes(c -> annexKey(c, IntegerArgumentType.getInteger(c, "tier"), StringArgumentType.getString(c, "risks"))))))
                        .then(Commands.literal("leave").executes(RelicCommand::annexLeave))
                        .then(Commands.literal("touch").executes(c -> annexTouch(c, ""))
                                .then(Commands.argument("graft", StringArgumentType.word()).executes(c -> annexTouch(c, StringArgumentType.getString(c, "graft")))))
                        .then(Commands.literal("underbelly").executes(c -> annexUnderbelly(c, 0))
                                .then(Commands.argument("floor", IntegerArgumentType.integer(1, 10000))
                                        .executes(c -> annexUnderbelly(c, IntegerArgumentType.getInteger(c, "floor")))))
                        .then(Commands.literal("regions").executes(RelicCommand::annexRegions))
                        .then(Commands.literal("close").executes(RelicCommand::annexClose))
                        .then(Commands.literal("attention").then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                                .executes(c -> annexAttention(c, IntegerArgumentType.getInteger(c, "value")))))
                        .then(Commands.literal("sites").executes(c -> annexSites(c, -1))
                                .then(Commands.literal("clear").then(Commands.argument("site", IntegerArgumentType.integer(0, 16))
                                        .executes(c -> annexSites(c, IntegerArgumentType.getInteger(c, "site"))))))
                        .then(Commands.literal("construct").executes(c -> annexConstruct(c, 200, -1))
                                .then(Commands.argument("strain", IntegerArgumentType.integer(100, 100000)).executes(c -> annexConstruct(c, IntegerArgumentType.getInteger(c, "strain"), -1))
                                        .then(Commands.argument("seed", IntegerArgumentType.integer()).executes(c -> annexConstruct(c,
                                                IntegerArgumentType.getInteger(c, "strain"), IntegerArgumentType.getInteger(c, "seed")))))))
                .then(Commands.literal("blight")
                        .executes(c -> blight(c, 10, null, false))
                        .then(Commands.literal("clear").executes(RelicCommand::blightClear))
                        .then(Commands.literal("hive")
                                .executes(c -> blightHive(c, -1))
                                .then(Commands.argument("strain", IntegerArgumentType.integer(0, 100000))
                                        .executes(c -> blightHive(c, IntegerArgumentType.getInteger(c, "strain")))))
                        .then(Commands.literal("hives").executes(RelicCommand::blightHives))
                        .then(Commands.literal("cleanup").executes(c -> blightCleanup(c, 64))
                                .then(Commands.literal("stale").executes(c -> blightCleanupStale(c, false))
                                        .then(Commands.literal("confirm").executes(c -> blightCleanupStale(c, true))))
                                .then(Commands.literal("hold").executes(c -> blightCleanupHold(c, 48))
                                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 128))
                                                .executes(c -> blightCleanupHold(c, IntegerArgumentType.getInteger(c, "radius")))))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 192))
                                        .executes(c -> blightCleanup(c, IntegerArgumentType.getInteger(c, "radius")))))
                        .then(Commands.literal("settled").executes(RelicCommand::blightSettled))
                        .then(Commands.literal("works").executes(c -> blightWorks(c, false))
                                .then(Commands.literal("all").executes(c -> blightWorks(c, true))))
                        .then(Commands.literal("takeover").executes(c -> {
                            ServerPlayer player = c.getSource().getPlayerOrException();
                            var h = com.jams.relicforge.blight.Hives.of(player.serverLevel()).nearest(player.blockPosition());
                            if (h == null) {
                                c.getSource().sendFailure(Component.literal("No Hive here"));
                                return 0;
                            }
                            String said = com.jams.relicforge.blight.Takeovers.debug(player.serverLevel(), h);
                            c.getSource().sendSuccess(() -> Component.literal(said), false);
                            return 1;
                        }))
                        .then(Commands.literal("echo")
                                .then(Commands.argument("what", StringArgumentType.word())
                                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of("render", "write", "sound", "copy", "take"), b))
                                        .executes(c -> blightEcho(c, StringArgumentType.getString(c, "what")))))
                        .then(Commands.literal("load")
                                .executes(c -> blightLoad(c, null))
                                .then(Commands.argument("tier", StringArgumentType.word())
                                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of("auto", "0", "1", "2", "3"), b))
                                        .executes(c -> blightLoad(c, StringArgumentType.getString(c, "tier")))))
                        .then(Commands.literal("tenders")
                                .executes(c -> blightTenders(c, null))
                                .then(Commands.argument("what", StringArgumentType.word())
                                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                                java.util.List.of("swarm", "mender", "lancet", "porter", "seer", "sealer"), b))
                                        .executes(c -> blightTenders(c, StringArgumentType.getString(c, "what")))))
                        .then(Commands.literal("defences")
                                .executes(c -> blightDefences(c, null))
                                .then(Commands.argument("what", StringArgumentType.word())
                                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of("notice", "pulse"), b))
                                        .executes(c -> blightDefences(c, StringArgumentType.getString(c, "what")))))
                        .then(Commands.literal("lord").executes(RelicCommand::blightLord))
                        .then(Commands.literal("warden").executes(RelicCommand::blightWarden))
                        .then(Commands.literal("sovereign")
                                .executes(c -> blightSovereign(c, "minecraft:zombie", 20))
                                .then(Commands.argument("host", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                                        .executes(c -> blightSovereign(c, net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "host").toString(), 20))
                                        .then(Commands.argument("strain", IntegerArgumentType.integer(0, 100000))
                                                .executes(c -> blightSovereign(c, net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "host").toString(),
                                                        IntegerArgumentType.getInteger(c, "strain"))))))
                        .then(Commands.literal("hegemon")
                                .executes(c -> blightHegemon(c, null, com.jams.relicforge.core.blight.hegemon.Hegemon.MIN_STRAIN, null))
                                .then(Commands.argument("seed", LongArgumentType.longArg())
                                        .executes(c -> blightHegemon(c, LongArgumentType.getLong(c, "seed"), com.jams.relicforge.core.blight.hegemon.Hegemon.MIN_STRAIN, null))
                                        .then(Commands.argument("strain", IntegerArgumentType.integer(0, 100000))
                                                .executes(c -> blightHegemon(c, LongArgumentType.getLong(c, "seed"), IntegerArgumentType.getInteger(c, "strain"), null))
                                                .then(Commands.argument("class", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(
                                                                com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion.values()).map(l -> l.name().toLowerCase(java.util.Locale.ROOT)), b))
                                                        .executes(c -> blightHegemon(c, LongArgumentType.getLong(c, "seed"), IntegerArgumentType.getInteger(c, "strain"),
                                                                StringArgumentType.getString(c, "class")))))))
                        .then(Commands.literal("crucible")
                                .executes(c -> blightCrucible(c, null, com.jams.relicforge.core.blight.hegemon.Hegemon.MIN_STRAIN, null))
                                .then(Commands.literal("list").executes(c -> {
                                    c.getSource().sendSuccess(() -> Component.literal(com.jams.relicforge.blight.Crucibles.describe(c.getSource().getServer())), false);
                                    return 1;
                                }))
                                .then(Commands.literal("visit")
                                        .then(Commands.argument("id", IntegerArgumentType.integer(0))
                                                .executes(c -> com.jams.relicforge.blight.Crucibles.visit(c.getSource().getPlayerOrException(),
                                                        IntegerArgumentType.getInteger(c, "id")) ? 1 : 0)))
                                .then(Commands.argument("seed", LongArgumentType.longArg())
                                        .executes(c -> blightCrucible(c, LongArgumentType.getLong(c, "seed"), com.jams.relicforge.core.blight.hegemon.Hegemon.MIN_STRAIN, null))
                                        .then(Commands.argument("strain", IntegerArgumentType.integer(0, 100000))
                                                .executes(c -> blightCrucible(c, LongArgumentType.getLong(c, "seed"), IntegerArgumentType.getInteger(c, "strain"), null))
                                                .then(Commands.argument("class", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(
                                                                com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion.values()).map(l -> l.name().toLowerCase(java.util.Locale.ROOT)), b))
                                                        .executes(c -> blightCrucible(c, LongArgumentType.getLong(c, "seed"), IntegerArgumentType.getInteger(c, "strain"),
                                                                StringArgumentType.getString(c, "class")))))))
                        .then(Commands.literal("hold")
                                .executes(c -> blightHold(c, null, 0))
                                .then(Commands.literal("cut").executes(c -> blightHold(c, "cut", 0)))
                                .then(Commands.literal("throne").executes(c -> blightHold(c, "visit", -1)))
                                .then(Commands.literal("ascend").executes(c -> blightHold(c, "ascend", 0)))
                                .then(Commands.literal("visit")
                                        .then(Commands.argument("floor", IntegerArgumentType.integer(1, 8))
                                                .executes(c -> blightHold(c, "visit", IntegerArgumentType.getInteger(c, "floor"))))))
                        .then(Commands.literal("ledger")
                                .executes(c -> {
                                    net.minecraft.server.level.ServerPlayer p = c.getSource().getPlayerOrException();
                                    c.getSource().sendSuccess(() -> Component.literal(com.jams.relicforge.blight.Ledger.describe(p)), false);
                                    com.jams.relicforge.blight.Ledger.open(p, p.blockPosition(), "ledger.relicforge.source.board");
                                    return 1;
                                })
                                .then(Commands.literal("renown")
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(-100000, 100000))
                                                .executes(c -> {
                                                    com.jams.relicforge.blight.Ledger.addRenown(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "amount"));
                                                    return 1;
                                                })))
                                .then(Commands.literal("finish")
                                        .executes(c -> com.jams.relicforge.blight.Ledger.finishAll(c.getSource().getPlayerOrException())))
                                .then(Commands.literal("bargainer")
                                        .executes(c -> {
                                            net.minecraft.server.level.ServerPlayer p = c.getSource().getPlayerOrException();
                                            return com.jams.relicforge.blight.Bargainers.place(p.serverLevel(),
                                                    p.blockPosition().relative(p.getDirection(), 3)) != null ? 1 : 0;
                                        })))
                        .then(Commands.literal("converge")
                                .executes(c -> blightConverge(c, false))
                                .then(Commands.literal("now").executes(c -> blightConverge(c, true)))
                                .then(Commands.literal("visit")
                                        .then(Commands.argument("id", IntegerArgumentType.integer(0))
                                                .executes(c -> com.jams.relicforge.blight.Convergences.visit(c.getSource().getPlayerOrException(),
                                                        IntegerArgumentType.getInteger(c, "id")) ? 1 : 0))))
                        .then(Commands.literal("feed")
                                .then(Commands.argument("food", IntegerArgumentType.integer(-1000, 1000))
                                        .executes(c -> blightFeed(c, IntegerArgumentType.getInteger(c, "food")))))
                        .then(Commands.literal("infect")
                                .executes(c -> blight(c, 10, null, true))
                                .then(Commands.argument("strain", IntegerArgumentType.integer(0, 100000))
                                        .executes(c -> blight(c, IntegerArgumentType.getInteger(c, "strain"), null, true))))
                        .then(Commands.literal("area")
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 64))
                                        .executes(c -> blightArea(c, IntegerArgumentType.getInteger(c, "radius"), 10))
                                        .then(Commands.argument("strain", IntegerArgumentType.integer(0, 100000))
                                                .executes(c -> blightArea(c, IntegerArgumentType.getInteger(c, "radius"),
                                                        IntegerArgumentType.getInteger(c, "strain"))))))
                        .then(Commands.argument("strain", IntegerArgumentType.integer(0, 100000))
                                .executes(c -> blight(c, IntegerArgumentType.getInteger(c, "strain"), null, false))
                                .then(Commands.argument("aspect", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(
                                                com.jams.relicforge.core.blight.Aspect.values()).map(a -> a.id()), b))
                                        .executes(c -> blight(c, IntegerArgumentType.getInteger(c, "strain"),
                                                StringArgumentType.getString(c, "aspect"), false)))))
                .then(Commands.literal("artifact")
                        .executes(c -> artifact(c, null, null, null, null))
                        .then(Commands.argument("rarity", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Rarity.values()).map(Rarity::id), b))
                                .executes(c -> artifact(c, StringArgumentType.getString(c, "rarity"), null, null, null))
                                .then(Commands.argument("kind", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(java.util.stream.Stream.of("any"),
                                                Arrays.stream(com.jams.relicforge.core.artifact.ArtifactKind.values()).map(k -> k.id())), b))
                                        .executes(c -> artifact(c, StringArgumentType.getString(c, "rarity"), StringArgumentType.getString(c, "kind"), null, null))
                                        .then(Commands.argument("material", StringArgumentType.string())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(java.util.stream.Stream.of("any"),
                                                        RelicContent.artifacts().materials().stream().map(m -> m.id())), b))
                                                .executes(c -> artifact(c, StringArgumentType.getString(c, "rarity"), StringArgumentType.getString(c, "kind"),
                                                        StringArgumentType.getString(c, "material"), null))
                                                .then(Commands.argument("quality", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(
                                                                com.jams.relicforge.core.artifact.Quality.values()).map(q -> q.id()), b))
                                                        .executes(c -> artifact(c, StringArgumentType.getString(c, "rarity"),
                                                                StringArgumentType.getString(c, "kind"), StringArgumentType.getString(c, "material"),
                                                                StringArgumentType.getString(c, "quality"))))))))
                // rf270: /relicforge sigil [any|blighted|<id>] [rarity]
                .then(Commands.literal("sigil")
                        .executes(c -> sigil(c, "any", null))
                        .then(Commands.argument("sigil", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(java.util.stream.Stream.of("any", "blighted"),
                                        RelicContent.artifacts().sigils().stream().map(sg -> sg.id())), b))
                                .executes(c -> sigil(c, StringArgumentType.getString(c, "sigil"), null))
                                .then(Commands.argument("rarity", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Rarity.values()).map(Rarity::id), b))
                                        .executes(c -> sigil(c, StringArgumentType.getString(c, "sigil"), StringArgumentType.getString(c, "rarity"))))))
                // Sundries (design v2.1): /relicforge sundry [rarity] [chassis | set piece | any], /relicforge mainspring [rarity]
                .then(Commands.literal("sundry")
                        .executes(c -> sundry(c, null, "any"))
                        .then(Commands.argument("rarity", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Rarity.values()).map(Rarity::id), b))
                                .executes(c -> sundry(c, StringArgumentType.getString(c, "rarity"), "any"))
                                .then(Commands.argument("what", StringArgumentType.string())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(java.util.stream.Stream.concat(
                                                java.util.stream.Stream.of("any"), Arrays.stream(com.jams.relicforge.core.sundry.Chassis.values()).map(x -> x.id())),
                                                com.jams.relicforge.sundry.Sundries.setPieces().keySet().stream()), b))
                                        .executes(c -> sundry(c, StringArgumentType.getString(c, "rarity"), StringArgumentType.getString(c, "what"))))))
                .then(Commands.literal("mainspring")
                        .executes(c -> mainspring(c, "rare"))
                        .then(Commands.argument("rarity", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.of("rare", "fabled", "mythic"), b))
                                .executes(c -> mainspring(c, StringArgumentType.getString(c, "rarity")))))
                // rf364: /relicforge loot test <table> [rolls]: what Relicforge adds to that chest table here
                .then(Commands.literal("loot")
                        // rf374: this chunk's relic budget (mob-farm limit), and filling it back up
                        .then(Commands.literal("budget").executes(RelicCommand::lootBudget)
                                .then(Commands.literal("refill").executes(RelicCommand::lootBudgetRefill)))
                        .then(Commands.literal("test")
                        .then(Commands.argument("table", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(c.getSource().getServer().getLootData()
                                        .getKeys(net.minecraft.world.level.storage.loot.LootDataType.TABLE), b))
                                .executes(c -> lootTest(c, 1000))
                                .then(Commands.argument("rolls", IntegerArgumentType.integer(1, 100000))
                                        .executes(c -> lootTest(c, IntegerArgumentType.getInteger(c, "rolls")))))))
                // Nether expansion step 2: the plant's test commands (plenum.PlenumCommands)
                .then(Commands.literal("plenum")
                        .then(Commands.literal("hall").executes(com.jams.relicforge.plenum.PlenumCommands::hall))
                        .then(Commands.literal("blowdown").executes(com.jams.relicforge.plenum.PlenumCommands::blowdown))
                        .then(Commands.literal("stoker").executes(com.jams.relicforge.plenum.PlenumCommands::stoker))
                        .then(Commands.literal("mimic").executes(com.jams.relicforge.plenum.PlenumCommands::mimic))
                        .then(Commands.literal("root").executes(com.jams.relicforge.plenum.PlenumCommands::root)))
                // End expansion step 5: the Interstice's life (interstice.IntersticeCommands)
                .then(Commands.literal("interstice")
                        .then(Commands.literal("splicer").executes(c -> com.jams.relicforge.interstice.IntersticeCommands.spawn(c, false)))
                        .then(Commands.literal("mimic").executes(c -> com.jams.relicforge.interstice.IntersticeCommands.spawn(c, true)))
                        .then(Commands.literal("lost").executes(com.jams.relicforge.interstice.IntersticeCommands::lost))
                        .then(Commands.literal("pulse").executes(com.jams.relicforge.interstice.IntersticeCommands::pulse))
                        .then(Commands.literal("plating").executes(c -> com.jams.relicforge.interstice.IntersticeCommands.plating(c, null))
                                .then(Commands.argument("front", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0, 3))
                                        .executes(c -> com.jams.relicforge.interstice.IntersticeCommands.plating(c,
                                                com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "front"))))))
                // secrets step 3: the world's secret (admins only; never shown to players)
                .then(Commands.literal("secrets").executes(RelicCommand::secrets)
                        .then(Commands.literal("roll").executes(RelicCommand::secretsRoll))
                        .then(Commands.literal("floor").executes(RelicCommand::secretsFloor))
                        .then(Commands.literal("security")
                                .then(Commands.literal("alarm").executes(c -> secretsSecurity(c, false)))
                                .then(Commands.literal("boss").executes(c -> secretsSecurity(c, true))))
                        .then(Commands.literal("offplan").executes(RelicCommand::secretsOffPlanHere)
                                .then(Commands.argument("depth", IntegerArgumentType.integer(1, 10000))
                                        .executes(c -> secretsOffPlan(c, IntegerArgumentType.getInteger(c, "depth")))))
                        .then(Commands.literal("release").executes(c -> secretsRelease(c, true)))
                        .then(Commands.literal("contain").executes(c -> secretsRelease(c, false))
                                .then(Commands.literal("purge").executes(RelicCommand::secretsPurge)))
                        .then(Commands.literal("clue").then(Commands.argument("clue", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                                .executes(c -> secretsClue(c, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "clue")))))
                        .then(Commands.literal("answer").then(Commands.argument("fact", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                                .executes(c -> secretsAnswer(c, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "fact")))))
                        .then(Commands.literal("place").executes(RelicCommand::secretsPlace))
                        .then(Commands.literal("how").then(Commands.argument("seal", IntegerArgumentType.integer(0))
                                .executes(c -> {
                                    int n = IntegerArgumentType.getInteger(c, "seal");
                                    var lines = com.jams.relicforge.secret.TestKit.how(c.getSource().getServer(), n);
                                    if (lines == null) {
                                        c.getSource().sendFailure(Component.literal("No seal " + n + " (see /relicforge secrets roll)"));
                                        return 0;
                                    }
                                    for (int i = 0; i < lines.size(); i++) {
                                        String line = lines.get(i);
                                        var style = i == 0 ? net.minecraft.ChatFormatting.GOLD : line.startsWith("[done]") ? net.minecraft.ChatFormatting.DARK_GRAY : net.minecraft.ChatFormatting.GRAY;
                                        c.getSource().sendSuccess(() -> Component.literal(line).withStyle(style), false);
                                    }
                                    return lines.size();
                                })))
                        .then(Commands.literal("goto")
                                .then(Commands.literal("clue").then(Commands.argument("n", IntegerArgumentType.integer(0))
                                        .executes(c -> secretsGoto(c, true, IntegerArgumentType.getInteger(c, "n")))))
                                .then(Commands.literal("seal").then(Commands.argument("n", IntegerArgumentType.integer(0))
                                        .executes(c -> secretsGoto(c, false, IntegerArgumentType.getInteger(c, "n")))))
                                // Withheld Index: V1-V8, to the Vault's door (or where it will stand).
                                .then(Commands.literal("vault").then(Commands.argument("n", IntegerArgumentType.integer(1, 8))
                                        .executes(c -> {
                                            ServerPlayer p = c.getSource().getPlayerOrException();
                                            String got = com.jams.relicforge.withheld.Vaults.gotoVault(p, IntegerArgumentType.getInteger(c, "n"));
                                            c.getSource().sendSuccess(() -> Component.literal(got), false);
                                            return 1;
                                        }))))
                        // The puzzle audit's Sampler (rf675): a room with a station for every way a secret is answered.
                        .then(Commands.literal("sampler")
                                .executes(c -> {
                                    boolean ok = com.jams.relicforge.secret.Sampler.go(c.getSource().getPlayerOrException());
                                    if (!ok) c.getSource().sendFailure(Component.literal("The Sampler dimension isn't loaded"));
                                    return ok ? 1 : 0;
                                })
                                .then(Commands.literal("reset").executes(c -> {
                                    com.jams.relicforge.secret.Sampler.reset(c.getSource().getServer());
                                    c.getSource().sendSuccess(() -> Component.literal("Sampler lamps out"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("list").executes(c -> {
                                    com.jams.relicforge.secret.Sampler.list(c.getSource().getPlayerOrException());
                                    return 1;
                                }))
                                .then(Commands.literal("hour").then(Commands.argument("time", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of("dawn", "noon", "dusk", "midnight"), b))
                                        .executes(c -> {
                                            String t = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "time");
                                            if (!com.jams.relicforge.secret.Sampler.hour(c.getSource().getServer(), t)) {
                                                c.getSource().sendFailure(Component.literal("dawn, noon, dusk or midnight"));
                                                return 0;
                                            }
                                            c.getSource().sendSuccess(() -> Component.literal("Time set to " + t), false);
                                            return 1;
                                        }))))
                        .then(Commands.literal("echoes").executes(c -> {
                            int n = com.jams.relicforge.secret.Echoes.replay(c.getSource().getPlayerOrException());
                            c.getSource().sendSuccess(() -> Component.literal(n + " echo(es) replayed"), false);
                            return n;
                        }))
                        .then(Commands.literal("open").then(Commands.argument("seal", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                                .executes(c -> secretsOpen(c, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "seal"))))))
                .then(Commands.literal("backrooms")
                        .executes(RelicCommand::backrooms)
                        .then(Commands.literal("leave").executes(RelicCommand::backroomsLeave))
                        .then(Commands.literal("shuffle").executes(RelicCommand::backroomsShuffle))
                        // secrets step 1: the neighbouring region you face rebuilds in sight now (backrooms.VisibleShifts)
                        .then(Commands.literal("shift").executes(c -> backroomsShift(c, com.jams.relicforge.backrooms.VisibleShifts.Deal.NONE))
                                .then(Commands.literal("mimic").executes(c -> backroomsShift(c, com.jams.relicforge.backrooms.VisibleShifts.Deal.MIMIC)))
                                .then(Commands.literal("lair").executes(c -> backroomsShift(c, com.jams.relicforge.backrooms.VisibleShifts.Deal.LAIR))))
                        .then(Commands.literal("haunt").executes(RelicCommand::backroomsHaunt))
                        .then(Commands.literal("mimic").executes(RelicCommand::backroomsMimic))
                        .then(Commands.literal("seepage").executes(RelicCommand::backroomsSeepage))
                        // rf293: test commands for the Department Heads, their lairs and loot (bosshelp lists them)
                        .then(Commands.literal("bosshelp").executes(RelicCommand::backroomsBossHelp))
                        .then(Commands.literal("drain").executes(RelicCommand::backroomsDrain))
                        // Abyss step 3: one of the Abyss's Sunken Facsimiles (a school, for fry) in front of you, or a water mimic
                        .then(Commands.literal("sunken")
                                .then(Commands.argument("form", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(
                                                com.jams.relicforge.core.facsimile.SeaForm.values()).map(f -> f.id()), b))
                                        .executes(c -> backroomsSunken(c, StringArgumentType.getString(c, "form")))))
                        .then(Commands.literal("watermimic").executes(RelicCommand::backroomsWaterMimic))
                        // Abyss step 4: jump to the nearest thing of a kind in the Abyss (a screen, the Aquarium, a vent...)
                        .then(Commands.literal("abyss")
                                .then(Commands.argument("kind", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(
                                                com.jams.relicforge.core.backrooms.AbyssLevel.Kind.values()).map(k -> k.name().toLowerCase(java.util.Locale.ROOT)), b))
                                        .executes(c -> backroomsAbyssThing(c, StringArgumentType.getString(c, "kind")))))
                        .then(Commands.literal("go")
                                .then(Commands.argument("level", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                com.jams.relicforge.backrooms.BackroomsLevels.all().stream().map(lv -> lv.id()), b))
                                        .executes(c -> backroomsGo(c, StringArgumentType.getString(c, "level")))))
                        .then(Commands.literal("lair").executes(c -> backroomsLair(c, null))
                                .then(Commands.literal("wake").executes(RelicCommand::backroomsLairWake))
                                .then(Commands.literal("reopen").executes(RelicCommand::backroomsLairReopen))
                                .then(Commands.argument("level", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                com.jams.relicforge.core.backrooms.boss.BossSheet.ALL.keySet(), b))
                                        .executes(c -> backroomsLair(c, StringArgumentType.getString(c, "level")))))
                        .then(Commands.literal("kit")
                                .then(Commands.argument("level", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                com.jams.relicforge.core.backrooms.boss.BossSheet.ALL.keySet(), b))
                                        .executes(c -> backroomsKit(c, StringArgumentType.getString(c, "level"), 1))
                                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 36))
                                                .executes(c -> backroomsKit(c, StringArgumentType.getString(c, "level"),
                                                        IntegerArgumentType.getInteger(c, "count"))))))
                        // rf473: a player's Overtime (core.backrooms.Overtime), read or set in minutes
                        .then(Commands.literal("overtime").executes(c -> backroomsOvertime(c, -1))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("minutes", IntegerArgumentType.integer(0, 600))
                                                .executes(c -> backroomsOvertime(c, IntegerArgumentType.getInteger(c, "minutes"))))))
                        .then(Commands.literal("noise").executes(c -> backroomsNoise(c, -1))
                                .then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                                        .executes(c -> backroomsNoise(c, IntegerArgumentType.getInteger(c, "value")))))
                        .then(Commands.literal("boss").executes(c -> backroomsBoss(c, null))
                                .then(Commands.literal("info").executes(RelicCommand::bossInfo))
                                .then(Commands.literal("move")
                                        .then(Commands.argument("move", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(movesNear(c.getSource()), b))
                                                .executes(c -> bossMove(c, StringArgumentType.getString(c, "move")))))
                                .then(Commands.literal("stage").executes(RelicCommand::bossStage))
                                .then(Commands.literal("kill").executes(RelicCommand::bossKill))
                                .then(Commands.literal("clear").executes(RelicCommand::bossClear))
                                .then(Commands.argument("level", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                com.jams.relicforge.core.backrooms.boss.BossSheet.ALL.keySet(), b))
                                        .executes(c -> backroomsBoss(c, StringArgumentType.getString(c, "level")))))
                        // Abyss step 5: the Leviathan (its own test set; boss abyss calls one up too)
                        .then(Commands.literal("leviathan").executes(c -> leviathanSummon(c))
                                .then(Commands.literal("info").executes(RelicCommand::leviathanInfo))
                                .then(Commands.literal("move")
                                        .then(Commands.argument("move", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                        com.jams.relicforge.core.backrooms.boss.BossSheet.LeviathanMoves.ALL, b))
                                                .executes(c -> leviathanMove(c, StringArgumentType.getString(c, "move")))))
                                .then(Commands.literal("stage").executes(RelicCommand::leviathanStage))
                                .then(Commands.literal("kill").executes(RelicCommand::leviathanKill))
                                .then(Commands.literal("clear").executes(RelicCommand::leviathanClear)))
                        .then(Commands.literal("lost_property")
                                .then(Commands.argument("floor", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                com.jams.relicforge.core.backrooms.FloorStock.all().stream().map(f -> f.level()), b))
                                        .executes(c -> backroomsLostProperty(c, StringArgumentType.getString(c, "floor")))))
                        .then(Commands.literal("piece")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                com.jams.relicforge.core.backrooms.Pieces.ALL.stream().map(pc -> pc.id()), b))
                                        .executes(c -> backroomsPiece(c, StringArgumentType.getString(c, "id"))))))
                .then(Commands.literal("trap")
                        .then(Commands.literal("chunk").executes(RelicCommand::trapChunk))
                        .then(Commands.argument("id", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        RelicContent.traps().traps().stream().map(t -> t.id()), b))
                                .executes(c -> trap(c, StringArgumentType.getString(c, "id"), 2))
                                .then(Commands.argument("danger", IntegerArgumentType.integer(0, 4))
                                        .executes(c -> trap(c, StringArgumentType.getString(c, "id"), IntegerArgumentType.getInteger(c, "danger"))))))
                // Emblems (test until the Concord exists): bind the core's relics that serve a purpose into one emblem.
                .then(Commands.literal("emblem")
                        .then(Commands.literal("purposes").executes(RelicCommand::emblemPurposes))
                        // Step 5 (Jams): a made-up emblem to try, put in the core's first free slot (or your inventory).
                        .then(Commands.literal("demo")
                                .executes(c -> emblemDemo(c, "random", 4, "A", "rare"))
                                .then(Commands.argument("purpose", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(java.util.stream.Stream.of("random"),
                                                RelicContent.purposes().all().stream().map(com.jams.relicforge.core.emblem.Purpose::id)), b))
                                        .executes(c -> emblemDemo(c, StringArgumentType.getString(c, "purpose"), 4, "A", "rare"))
                                        .then(Commands.argument("members", IntegerArgumentType.integer(2, 6))
                                                .executes(c -> emblemDemo(c, StringArgumentType.getString(c, "purpose"), IntegerArgumentType.getInteger(c, "members"), "A", "rare"))
                                                .then(Commands.argument("grade", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(
                                                                com.jams.relicforge.core.emblem.EmblemRules.Grade.values()).map(Enum::name), b))
                                                        .executes(c -> emblemDemo(c, StringArgumentType.getString(c, "purpose"), IntegerArgumentType.getInteger(c, "members"),
                                                                StringArgumentType.getString(c, "grade"), "rare"))
                                                        .then(Commands.argument("rarity", StringArgumentType.word())
                                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(Rarity.values())
                                                                        .map(r -> r.name().toLowerCase(java.util.Locale.ROOT)), b))
                                                                .executes(c -> emblemDemo(c, StringArgumentType.getString(c, "purpose"), IntegerArgumentType.getInteger(c, "members"),
                                                                        StringArgumentType.getString(c, "grade"), StringArgumentType.getString(c, "rarity"))))))))
                        .then(Commands.argument("purpose", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(RelicContent.purposes().all().stream()
                                        .map(com.jams.relicforge.core.emblem.Purpose::id), b))
                                .executes(c -> emblem(c, StringArgumentType.getString(c, "purpose"), "B"))
                                .then(Commands.argument("grade", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(
                                                com.jams.relicforge.core.emblem.EmblemRules.Grade.values()).map(Enum::name), b))
                                        .executes(c -> emblem(c, StringArgumentType.getString(c, "purpose"), StringArgumentType.getString(c, "grade"))))))
                .then(Commands.literal("refill").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    SpatialCore.get(player).ifPresent(core -> {
                        core.refill(player);
                        for (int i = 0; i < SpatialCore.SEATS; i++) core.setCooldown(i, 0);
                    });
                    // rf152: calamity rests (Unleash again at once) and a ridden Behemoth's slam and leap too.
                    com.jams.relicforge.rank.CalamityService.clearRests(player);
                    com.jams.relicforge.rank.Behemoth.refill(player);
                    c.getSource().sendSuccess(() -> Component.literal("Mana, Stamina and cooldowns reset (calamity rests and Behemoth slam and leap too)"), false);
                    return 1;
                }))
                // rf238: set what you hold of a data resource (rage, heat, souls, charges) to try the relics that use it.
                .then(Commands.literal("resource")
                        .then(Commands.argument("id", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(RelicContent.pool()
                                        .entries(com.jams.relicforge.core.axis.AxisType.RESOURCE).stream().map(e -> e.id()), b))
                                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                                        .executes(c -> {
                                            String id = StringArgumentType.getString(c, "id");
                                            double amount = DoubleArgumentType.getDouble(c, "amount");
                                            if (!com.jams.relicforge.cast.Resources.set(c.getSource().getPlayerOrException(), id, amount)) {
                                                c.getSource().sendFailure(Component.literal("No resource \"" + id + "\""));
                                                return 0;
                                            }
                                            c.getSource().sendSuccess(() -> Component.literal(id + " set to " + amount + " (capped at its most)"), false);
                                            return 1;
                                        }))))
                .then(Commands.literal("setlevel")
                        .then(Commands.argument("level", IntegerArgumentType.integer(1, 100))
                                .executes(RelicCommand::setLevel)))
                .then(Commands.literal("hurt")
                        .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                                .executes(c -> hurt(c, "corrosive"))
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                ModDamageTypes.ALL.stream().map(k -> k.location().getPath()), b))
                                        .executes(c -> hurt(c, StringArgumentType.getString(c, "type")))))));
    }

    /** Rolls an artifact (depth pass, step 3) as the forge would: any material, the given rank, kind and quality. */
    /** A sundry: rolled (until it lands on {@code what}'s chassis), or a named set piece. */
    private static int sundry(CommandContext<CommandSourceStack> c, String rarityId, String what) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Rarity rarity;
        try {
            rarity = rarityId == null ? Rarity.COMMON : Rarity.byId(rarityId);
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Unknown rarity " + rarityId));
            return 0;
        }
        var roller = com.jams.relicforge.sundry.Sundries.roller();
        var quality = com.jams.relicforge.core.artifact.Quality.PLAIN;
        com.jams.relicforge.core.sundry.SundryGenome g = null;
        var piece = com.jams.relicforge.sundry.Sundries.setPieces().get(what);
        var chassis = com.jams.relicforge.core.sundry.Chassis.byId(what);
        if (piece != null) {
            g = roller.setPiece(piece, rarity, player.getRandom().nextLong(), quality);
        } else if (what.equals("any")) {
            g = roller.roll(rarity, player.getRandom().nextLong(), Set.of(), quality);
        } else if (chassis != null) {
            for (int i = 0; i < 200 && (g == null || g.chassis() != chassis); i++) g = roller.roll(rarity, player.getRandom().nextLong(), Set.of(), quality);
            if (g != null && g.chassis() != chassis) g = null;
        }
        if (g == null) {
            c.getSource().sendFailure(Component.literal("No sundry fits that (unknown chassis or set piece, or none rolled at that rank)"));
            return 0;
        }
        ItemStack stack = com.jams.relicforge.sundry.SundryNbt.toStack(g);
        Component name = stack.getHoverName();
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        c.getSource().sendSuccess(() -> Component.literal("Rolled ").append(name), false);
        return 1;
    }

    private static int mainspring(CommandContext<CommandSourceStack> c, String rarityId) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Rarity rarity;
        try {
            rarity = Rarity.byId(rarityId);
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Unknown rarity " + rarityId));
            return 0;
        }
        ItemStack stack = com.jams.relicforge.sundry.MainspringItem.of(rarity.atLeast(Rarity.RARE) ? rarity : Rarity.RARE);
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        return 1;
    }

    private static int sigil(CommandContext<CommandSourceStack> c, String which, String rarityId) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Rarity rarity;
        try {
            rarity = rarityId == null ? Rarity.MYTHIC : Rarity.byId(rarityId);
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Unknown rarity " + rarityId));
            return 0;
        }
        long seed = player.getRandom().nextLong();
        var pool = RelicContent.artifacts();
        java.util.Optional<com.jams.relicforge.core.artifact.SigilGenome> g;
        if (which.equals("any")) g = com.jams.relicforge.core.artifact.Sigils.generate(pool, seed, com.jams.relicforge.core.artifact.Sigils.Request.of(rarity));
        else if (which.equals("blighted")) {
            g = com.jams.relicforge.core.artifact.Sigils.generate(pool, seed, com.jams.relicforge.core.artifact.Sigils.Request.blighted(rarity));
        } else g = pool.sigil(which).map(d -> com.jams.relicforge.core.artifact.Sigils.roll(d, seed, rarity));
        if (g.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No sigil fits that (unknown id, or none at that rank)"));
            return 0;
        }
        ItemStack stack = com.jams.relicforge.sigil.SigilNbt.toStack(g.get());
        Component name = stack.getHoverName();
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        c.getSource().sendSuccess(() -> Component.literal("Rolled ").append(name), false);
        return 1;
    }

    private static int artifact(CommandContext<CommandSourceStack> c, String rarityId, String kindId, String material, String qualityId)
            throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Rarity rarity;
        try {
            rarity = rarityId == null ? Rarity.values()[player.getRandom().nextInt(Rarity.values().length)] : Rarity.byId(rarityId);
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Unknown rarity " + rarityId));
            return 0;
        }
        var req = com.jams.relicforge.core.artifact.ArtifactGenerator.Request.of(rarity, com.jams.relicforge.core.artifact.ArtifactGenerator.Source.FORGE);
        if (kindId != null && !kindId.equals("any")) {
            var kind = com.jams.relicforge.core.artifact.ArtifactKind.byId(kindId);
            if (kind == null) {
                c.getSource().sendFailure(Component.literal("Unknown artifact kind " + kindId));
                return 0;
            }
            req = req.kind(kind);
        }
        if (material != null && !material.equals("any")) req = req.material(material);
        if (qualityId != null) req = req.quality(com.jams.relicforge.core.artifact.Quality.byId(qualityId));
        var genome = RelicContent.artifactGenerator().generate(player.getRandom().nextLong(), req);
        if (genome.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No artifact fits that (does the material come in that kind at that rank?)"));
            return 0;
        }
        ItemStack stack = com.jams.relicforge.artifact.ArtifactNbt.toStack(genome.get());
        Component name = stack.getHoverName();
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        c.getSource().sendSuccess(() -> Component.literal("Rolled ").append(name), false);
        return 1;
    }

    /** Rolls seeds (steered by affinity) until the delivery and element match, for testing a specific power. */
    private static int relic(CommandContext<CommandSourceStack> c, String element, String rarityId) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        String delivery = StringArgumentType.getString(c, "delivery");
        var entry = RelicContent.pool().get(com.jams.relicforge.core.axis.AxisType.DELIVERY, delivery);
        // A form id works too (/relicforge relic greataxe): roll its conjured delivery until the form comes up.
        String form = "";
        if (entry.isEmpty()) {
            var formEntry = RelicContent.pool().get(com.jams.relicforge.core.axis.AxisType.FORM, delivery);
            if (formEntry.isPresent()) {
                form = delivery;
                String kind = formEntry.get().requiresAny().iterator().next();
                delivery = switch (kind) {
                    case "wielded" -> "conjured_armament";
                    case "hurled" -> "thrown_spear";
                    case "lobbed" -> "lobbed_flask";
                    case "placed" -> "conjured_trap";
                    default -> "conjured_structure";
                };
                entry = RelicContent.pool().get(com.jams.relicforge.core.axis.AxisType.DELIVERY, delivery);
            }
        }
        if (entry.isEmpty()) {
            c.getSource().sendFailure(Component.literal("Unknown delivery or form " + delivery));
            return 0;
        }
        Rarity rarity;
        try {
            rarity = rarityId == null ? Rarity.values()[Math.max(entry.get().minRarity().ordinal(), Rarity.RARE.ordinal())] : Rarity.byId(rarityId);
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Unknown rarity " + rarityId));
            return 0;
        }
        final String wantedDelivery = delivery, wantedForm = form;
        Set<String> affinity = new java.util.HashSet<>(Set.of(delivery));
        if (!element.isEmpty()) affinity.add("element:" + element);
        if (!form.isEmpty()) affinity.add(form);
        long start = player.getRandom().nextLong();
        for (int i = 0; i < 5000; i++) {
            RelicGenome g = RelicContent.generator().generate(rarity, start + i, affinity);
            if (g.delivery().equals(wantedDelivery) && (wantedForm.isEmpty() || g.form().equals(wantedForm))
                    && (element.isEmpty() || g.elements().contains(element))) {
                ItemStack stack = RelicNbt.toStack(g);
                if (!player.getInventory().add(stack)) player.drop(stack, false);
                c.getSource().sendSuccess(() -> Component.literal("Rolled " + g.name()), false);
                return 1;
            }
        }
        c.getSource().sendFailure(Component.literal("No " + rarity.id() + " " + delivery + " relic came up; try another rarity"));
        return 0;
    }

    /** The creature under the crosshair within 32 blocks, or null. */
    private static net.minecraft.world.entity.LivingEntity looked(ServerPlayer player) {
        net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
        net.minecraft.world.phys.Vec3 end = eye.add(player.getLookAngle().scale(32));
        return player.serverLevel().getEntitiesOfClass(
                        net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(eye, end).inflate(1),
                        e -> e != player && e.getBoundingBox().inflate(0.3).clip(eye, end).isPresent())
                .stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElse(null);
    }

    private static net.minecraft.world.entity.Mob lookedMob(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        if (looked(c.getSource().getPlayerOrException()) instanceof net.minecraft.world.entity.Mob mob) return mob;
        c.getSource().sendFailure(Component.literal("Look at a mob within 32 blocks"));
        return null;
    }

    private static int bearer(CommandContext<CommandSourceStack> c, String rarityId) throws CommandSyntaxException {
        var mob = lookedMob(c);
        if (mob == null) return 0;
        Rarity rarity = null;
        if (rarityId != null) {
            try {
                rarity = Rarity.byId(rarityId);
            } catch (IllegalArgumentException e) {
                rarity = null;
            }
            if (rarity == null) {
                c.getSource().sendFailure(Component.literal("Unknown rarity " + rarityId));
                return 0;
            }
        }
        var b = com.jams.relicforge.bearer.RelicBearer.get(mob).orElse(null);
        if (b == null) return 0;
        com.jams.relicforge.bearer.BearerEvents.disarm(mob, b);
        b.markRolled();
        var cfg = com.jams.relicforge.bearer.BearerData.config();
        var match = com.jams.relicforge.bearer.BearerData.matcher(mob.getType());
        com.jams.relicforge.bearer.BearerEvents.arm(mob, b, new com.jams.relicforge.core.random.SeededRandom(mob.getRandom().nextLong()),
                cfg.settings(), 0, cfg.affinityOf(match), rarity);
        report(c, mob, b);
        return b.count();
    }

    private static int bearerHeld(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var mob = lookedMob(c);
        if (mob == null) return 0;
        var b = com.jams.relicforge.bearer.RelicBearer.get(mob).orElse(null);
        if (b == null) return 0;
        b.markRolled();
        if (!b.add(player.getMainHandItem())) {
            c.getSource().sendFailure(Component.literal("Hold a relic (a mob carries at most three)"));
            return 0;
        }
        com.jams.relicforge.bearer.BearerEvents.armed(mob, b);
        report(c, mob, b);
        return 1;
    }

    private static int bearerClear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var mob = lookedMob(c);
        if (mob == null) return 0;
        com.jams.relicforge.bearer.RelicBearer.get(mob).ifPresent(b -> com.jams.relicforge.bearer.BearerEvents.disarm(mob, b));
        c.getSource().sendSuccess(() -> Component.literal("Cleared ").append(mob.getDisplayName()), false);
        return 1;
    }

    // --- the Blight (step 1) -------------------------------------------------------------------------

    // --- the Annex (part 5) ---------------------------------------------------------------------------------------

    private static int annexAttention(CommandContext<CommandSourceStack> c, int value) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.blight.annex.Breaches.attention(p, value)) {
            c.getSource().sendFailure(Component.literal("Not in an open region of the Annex"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Attention set to " + value + " (stages cross on the next second)"), false);
        return 1;
    }

    /** The sites of the region you're in (step 4b), or clears one ({@code site} its number in that list). */
    /** Debug: a Construct (Annex step 4c) a few blocks in front of you, anywhere: its body, size and moves said. */
    private static int annexConstruct(CommandContext<CommandSourceStack> c, int strain, int seed) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        long s = seed >= 0 ? seed : player.getRandom().nextInt(1 << 30);
        net.minecraft.world.phys.Vec3 at = player.position().add(player.getLookAngle().multiply(1, 0, 1).normalize().scale(6));
        var m = com.jams.relicforge.entity.AnnexConstruct.make(player.serverLevel(), net.minecraft.core.BlockPos.containing(at), s, strain);
        if (m == null) {
            c.getSource().sendFailure(Component.literal("No room for it there"));
            return 0;
        }
        var plan = m.plan();
        String said = "Construct seed " + s + ", strain " + strain + ": " + plan.genome().locomotion().name().toLowerCase(java.util.Locale.ROOT)
                + String.format(java.util.Locale.ROOT, ", %.1f across, ", plan.span()) + (int) m.getMaxHealth() + " health, moves "
                + plan.moves().stream().map(o -> o.move().name().toLowerCase(java.util.Locale.ROOT) + (o.copies() > 1 ? " x" + o.copies() : "")).toList();
        c.getSource().sendSuccess(() -> Component.literal(said), false);
        return 1;
    }

    private static int annexSites(CommandContext<CommandSourceStack> c, int site) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        com.jams.relicforge.blight.annex.Breaches.Region r = p.level().dimension().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX)
                ? com.jams.relicforge.blight.annex.Breaches.of(p.server).at(p.blockPosition()) : null;
        if (r == null) {
            c.getSource().sendFailure(Component.literal("Not in an open region of the Annex"));
            return 0;
        }
        if (site >= 0) {
            if (!com.jams.relicforge.blight.annex.AnnexSites.clearNow(p.serverLevel(), r, site)) {
                c.getSource().sendFailure(Component.literal("No site " + site));
                return 0;
            }
            c.getSource().sendSuccess(() -> Component.literal("Site " + site + " cleared"), false);
            return 1;
        }
        String d = com.jams.relicforge.blight.annex.AnnexSites.describe(p.serverLevel(), r);
        c.getSource().sendSuccess(() -> Component.literal(d.isEmpty() ? "No sites" : d), false);
        return 1;
    }

    /** Opens a fresh region of the Annex at a tier and sends you onto its Beachhead. */
    private static int annexOpen(CommandContext<CommandSourceStack> c, int tier, String riskNames) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var risks = risks(c, riskNames);
        if (risks == null) return 0;
        com.jams.relicforge.blight.annex.Breaches b = com.jams.relicforge.blight.annex.Breaches.of(p.server);
        com.jams.relicforge.blight.annex.Breaches.Region r = b.open(p.server, p.getRandom().nextLong(), tier,
                com.jams.relicforge.core.blight.annex.KeyRisk.bits(risks));
        if (!com.jams.relicforge.blight.annex.Breaches.enter(p, r)) {
            c.getSource().sendFailure(Component.literal("The Annex dimension isn't loaded."));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Opened Annex region " + r.cell + " (tier " + r.tier + ", strain "
                + r.strain() + ", risks " + r.riskSet() + ")."), true);
        return 1;
    }

    private static int annexKey(CommandContext<CommandSourceStack> c, int tier, String riskNames) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var risks = risks(c, riskNames);
        if (risks == null) return 0;
        p.getInventory().add(com.jams.relicforge.blight.annex.BreachKeyItem.of(com.jams.relicforge.registry.ModItems.BREACH_KEY.get(), tier, risks));
        return 1;
    }

    /** Key risks named in a command (spaces or commas between, e.g. "swift second_mind"); null (and said why) if one isn't. */
    @javax.annotation.Nullable
    private static java.util.Set<com.jams.relicforge.core.blight.annex.KeyRisk> risks(CommandContext<CommandSourceStack> c, String names) {
        var out = java.util.EnumSet.noneOf(com.jams.relicforge.core.blight.annex.KeyRisk.class);
        for (String n : names.trim().split("[\\s,]+")) {
            if (n.isEmpty()) continue;
            try {
                out.add(com.jams.relicforge.core.blight.annex.KeyRisk.valueOf(n.toUpperCase(java.util.Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                c.getSource().sendFailure(Component.literal("No risk \"" + n + "\": " + java.util.Arrays.toString(com.jams.relicforge.core.blight.annex.KeyRisk.values())));
                return null;
            }
        }
        return out;
    }

    /** Debug (step 7c): the Blight touches the relic in your main hand (with {@code graft}, or a rolled one; "none" untouches). */
    private static int annexTouch(CommandContext<CommandSourceStack> c, String graft) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ItemStack held = p.getMainHandItem();
        var g = com.jams.relicforge.item.RelicNbt.fromStack(held).orElse(null);
        if (g == null) {
            c.getSource().sendFailure(Component.literal("Hold a relic."));
            return 0;
        }
        String id = graft.equals("none") ? "" : graft.isEmpty() ? com.jams.relicforge.core.rank.Grafts.roll(p.getRandom().nextLong()) : graft;
        if (!id.isEmpty() && !com.jams.relicforge.core.rank.Grafts.known(id)) {
            c.getSource().sendFailure(Component.literal("No graft \"" + id + "\": " + com.jams.relicforge.core.rank.Grafts.ALL));
            return 0;
        }
        held.getOrCreateTag().put(com.jams.relicforge.item.RelicNbt.ROOT, com.jams.relicforge.item.RelicNbt.write(g.withRank(g.rank().withGraft(id))));
        c.getSource().sendSuccess(() -> Component.literal(id.isEmpty() ? "Untouched." : "Touched: " + id), false);
        return 1;
    }

    /** Debug (step 6): describes the Underbelly under the region you're in, or takes you to floor {@code n} of it. */
    private static int annexUnderbelly(CommandContext<CommandSourceStack> c, int n) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var server = c.getSource().getServer();
        var r = com.jams.relicforge.blight.annex.Breaches.of(server).where(p);
        if (r == null) {
            c.getSource().sendFailure(Component.literal("You're not in an Annex region or under one."));
            return 0;
        }
        if (n <= 0) {
            String d = com.jams.relicforge.blight.Underbelly.describe(server, r.cell);
            c.getSource().sendSuccess(() -> Component.literal("Underbelly of region " + r.cell + ":" + d), false);
            return 1;
        }
        return com.jams.relicforge.blight.Underbelly.visit(p, r, n) ? 1 : 0;
    }

    private static int annexLeave(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        com.jams.relicforge.blight.annex.Breaches.leave(p, p.blockPosition());
        return 1;
    }

    private static int annexRegions(CommandContext<CommandSourceStack> c) {
        var regions = com.jams.relicforge.blight.annex.Breaches.of(c.getSource().getServer()).regions();
        c.getSource().sendSuccess(() -> Component.literal(regions.size() + " open Annex region(s)."), false);
        for (var r : regions) {
            var at = r.landing();
            c.getSource().sendSuccess(() -> Component.literal("  region " + r.cell + ": tier " + r.tier + ", party " + r.party.size()
                    + ", landing " + (int) at.x + " " + (int) at.y + " " + (int) at.z), false);
        }
        return regions.size();
    }

    private static int annexClose(CommandContext<CommandSourceStack> c) {
        int n = com.jams.relicforge.blight.annex.Breaches.of(c.getSource().getServer()).closeAll(c.getSource().getServer());
        c.getSource().sendSuccess(() -> Component.literal("Closed " + n + " Annex region(s)."), true);
        return n;
    }

    private static int blight(CommandContext<CommandSourceStack> c, int strain, String aspectId, boolean infect) throws CommandSyntaxException {
        var mob = lookedMob(c);
        if (mob == null) return 0;
        if (!com.jams.relicforge.blight.Blight.canTake(mob)) {
            c.getSource().sendFailure(Component.literal("The Blight can't take ").append(mob.getDisplayName()));
            return 0;
        }
        var aspect = aspectId != null ? com.jams.relicforge.core.blight.Aspect.byId(aspectId)
                : com.jams.relicforge.blight.Blight.aspectAt(mob);
        if (infect) com.jams.relicforge.blight.Blight.infect(mob, strain, aspect);
        else com.jams.relicforge.blight.Blight.blight(mob, strain, aspect);
        var s = com.jams.relicforge.blight.Blight.get(mob);
        String muts = s.mutations().stream().map(m -> m.id()).collect(java.util.stream.Collectors.joining(", "));
        c.getSource().sendSuccess(() -> Component.literal((infect ? "Infected " : "Blighted "))
                .append(mob.getDisplayName()).append(" (strain " + strain + ", " + aspect.id() + "; mutations: " + muts + ")"), false);
        return 1;
    }

    private static int blightArea(CommandContext<CommandSourceStack> c, int radius, int strain) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        int n = 0;
        for (var mob : player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, player.getBoundingBox().inflate(radius))) {
            if (!com.jams.relicforge.blight.Blight.canTake(mob)) continue;
            com.jams.relicforge.blight.Blight.blight(mob, strain, com.jams.relicforge.blight.Blight.aspectAt(mob));
            n++;
        }
        int count = n;
        c.getSource().sendSuccess(() -> Component.literal("Blighted " + count + " creatures at strain " + strain), false);
        return count;
    }

    private static int blightClear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var mob = lookedMob(c);
        if (mob == null) return 0;
        com.jams.relicforge.blight.Blight.clear(mob);
        c.getSource().sendSuccess(() -> Component.literal("Cleansed ").append(mob.getDisplayName()), false);
        return 1;
    }

    /** Grows a Hive where you stand (step 4), ignoring every rule that keeps them away; strain -1 meets you. */
    private static int blightHive(CommandContext<CommandSourceStack> c, int strain) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        int start = strain >= 0 ? strain : com.jams.relicforge.core.blight.HiveGrowth.startStrain(
                com.jams.relicforge.core.blight.HiveGrowth.level(com.jams.relicforge.stats.StatService.xp(player)));
        var pos = player.blockPosition().relative(player.getDirection(), 5);
        var h = com.jams.relicforge.blight.Hives.create(player.serverLevel(), pos, start);
        c.getSource().sendSuccess(() -> Component.literal("A Hive takes root at " + pos.toShortString() + " (" + h.aspect.id()
                + ", strain " + start + ")"), true);
        return 1;
    }

    private static String works(com.jams.relicforge.blight.Hives.Hive h) {
        StringBuilder b = new StringBuilder();
        for (var w : h.works()) {
            b.append(b.length() == 0 ? ", Works: " : ", ").append(w.kind().name().toLowerCase(java.util.Locale.ROOT));
            if (!w.stood()) b.append(" (building)");
            else b.append(" ").append(Math.round(w.health() * 100)).append("%").append(w.cut() ? " (conduit cut)" : w.ready() ? "" : " (stopped)");
        }
        return b.toString();
    }

    private static int blightHives(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var hives = com.jams.relicforge.blight.Hives.of(player.serverLevel()).all();
        long now = player.serverLevel().getGameTime();
        c.getSource().sendSuccess(() -> Component.literal(hives.size() + " Hives here (Blight "
                + (com.jams.relicforge.blight.Hives.unlocked(player.serverLevel()) ? "unlocked" : "not yet unlocked") + ")"), false);
        for (var h : hives) {
            int d = (int) Math.sqrt(h.heart.distSqr(player.blockPosition()));
            c.getSource().sendSuccess(() -> Component.literal("  " + h.heart.toShortString() + ", " + d + " blocks: " + h.aspect.id()
                    + ", strain " + h.strain(now) + ", fed " + h.food() + ", territory " + h.radius() + works(h)
                    + "; Tenders: " + com.jams.relicforge.blight.Tenders.report(player.serverLevel(), h)), false);
        }
        return hives.size();
    }

    /** Clears what dead Hives left round you (rf544): Works blocks, veins, resin, taken villages back to plain blocks. */
    private static int blightCleanup(CommandContext<CommandSourceStack> c, int radius) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        int n = com.jams.relicforge.blight.Takeovers.cleanup(player.serverLevel(), player.blockPosition(), radius);
        c.getSource().sendSuccess(() -> Component.literal("Cleaned up " + n + " Blight blocks within " + radius), true);
        return n;
    }

    /**
     * Tone-down T14: Hives in this dimension nobody has been near for seven days (no player within 1024, nor anyone's
     * respawn point, online or not), unloaded, without a Hold: counted, or with {@code confirm} brought down quietly,
     * dropping nothing (their Works come down as their ground next loads).
     */
    private static int blightCleanupStale(CommandContext<CommandSourceStack> c, boolean confirm) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var stale = com.jams.relicforge.blight.Hives.stale(player.serverLevel(), com.jams.relicforge.blight.Hives.STALE_FAR);
        if (confirm) for (var h : stale) com.jams.relicforge.blight.Hives.collapse(player.serverLevel(), h, null, true);
        int n = stale.size();
        c.getSource().sendSuccess(() -> Component.literal(confirm ? "Brought down " + n + " stale Hives"
                : n + " stale Hives here (nobody near for 7 days, none within " + com.jams.relicforge.blight.Hives.STALE_FAR
                + " of a player or a respawn point, no Hold); /relicforge blight cleanup stale confirm brings them down"), true);
        return n;
    }

    /** Takes down a dead Hold left standing round you (rf550): Holds whose Hive died before they came down with it. */
    private static int blightCleanupHold(CommandContext<CommandSourceStack> c, int radius) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        int n = com.jams.relicforge.blight.Holds.cleanupRuin(player.serverLevel(), player.blockPosition(), radius);
        c.getSource().sendSuccess(() -> Component.literal(n == 0 ? "No dead Hold's seal or Knot within " + radius
                : "Taking down a dead Hold: " + n + " blocks queued"), true);
        return n;
    }

    /** Whether the chunk you stand in is settled (rf544: no Blight there), and how many are. */
    private static int blightSettled(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(player.serverLevel());
        boolean here = placed.settled(player.blockPosition());
        c.getSource().sendSuccess(() -> Component.literal("This chunk is " + (here ? "settled" : "not settled") + "; "
                + placed.settledChunks() + " settled chunks in this dimension"), false);
        return here ? 1 : 0;
    }

    /** Builds the nearest Hive's Works now, as far as it may have them (rf208); "all" feeds it enough for every Work first (rf216). */
    private static int blightWorks(CommandContext<CommandSourceStack> c, boolean all) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var h = com.jams.relicforge.blight.Hives.of(player.serverLevel()).nearest(player.blockPosition());
        if (h == null) {
            c.getSource().sendFailure(Component.literal("No Hive here"));
            return 0;
        }
        if (all) com.jams.relicforge.blight.HiveWorks.feedForAll(player.serverLevel(), h);
        int set = com.jams.relicforge.blight.HiveWorks.finish(player.serverLevel(), h);
        StringBuilder b = new StringBuilder();
        for (var w : h.works()) b.append(" ").append(w.kind().name().toLowerCase(java.util.Locale.ROOT)).append(w.stood() ? "" : " (unfinished)");
        c.getSource().sendSuccess(() -> Component.literal("Set " + set + " blocks; Works:" + (b.length() == 0 ? " none" : b)), true);
        return set;
    }

    /**
     * Step 6's echoes on demand (rf219): "render" takes a cow (or the mob you look at's kind) apart in front of you,
     * "write" resolves the block you look at into writing for a beat, "sound" replays a heard sound by you, "take"
     * sends Porters for logged player blocks now.
     */
    private static int blightEcho(CommandContext<CommandSourceStack> c, String what) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var level = player.serverLevel();
        var h = com.jams.relicforge.blight.Hives.of(level).nearest(player.blockPosition());
        if (h == null) {
            c.getSource().sendFailure(Component.literal("No Hive here"));
            return 0;
        }
        String said = com.jams.relicforge.blight.Echoes.debug(level, h, player, what);
        c.getSource().sendSuccess(() -> Component.literal(said), false);
        return 1;
    }

    /** The nearest Hive's Tenders (rf211): what they're doing; "swarm" has the Hive notice you; a kind wakes one by you. */
    private static int blightTenders(CommandContext<CommandSourceStack> c, String what) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var level = player.serverLevel();
        var h = com.jams.relicforge.blight.Hives.of(level).nearest(player.blockPosition());
        if (h == null) {
            c.getSource().sendFailure(Component.literal("No Hive here"));
            return 0;
        }
        if ("swarm".equals(what)) {
            com.jams.relicforge.blight.Tenders.notice(level, h, player);
        } else if (what != null) {
            com.jams.relicforge.core.blight.works.Tender.Kind kind;
            try {
                kind = com.jams.relicforge.core.blight.works.Tender.Kind.valueOf(what.toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                c.getSource().sendFailure(Component.literal("Not a Tender: " + what));
                return 0;
            }
            if (com.jams.relicforge.blight.Tenders.debugSpawn(level, h, player.position().add(player.getLookAngle().multiply(2, 0, 2)), kind) == null) {
                c.getSource().sendFailure(Component.literal("Couldn't wake one there"));
                return 0;
            }
        }
        String r = com.jams.relicforge.blight.Tenders.report(level, h);
        c.getSource().sendSuccess(() -> Component.literal(r), false);
        return 1;
    }

    /** How hard the Blight may work now (rf212); a tier pins it (to test), "auto" lets it follow the server's load. */
    /** rf214: the nearest Hive's defences; "notice" has it notice you (in survival), "pulse" brings the Pulse on the next beat. */
    private static int blightDefences(CommandContext<CommandSourceStack> c, String what) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var level = player.serverLevel();
        var h = com.jams.relicforge.blight.Hives.of(level).nearest(player.blockPosition());
        if (h == null) {
            c.getSource().sendFailure(Component.literal("No Hive here"));
            return 0;
        }
        if ("notice".equals(what)) {
            if (player.isCreative() || player.isSpectator()) {
                c.getSource().sendFailure(Component.literal("The defences ignore creative and spectator players: switch to survival first"));
                return 0;
            }
            com.jams.relicforge.blight.Tenders.notice(level, h, player);
        } else if ("pulse".equals(what)) {
            com.jams.relicforge.blight.Defences.pulseNow(h);
        }
        String r = com.jams.relicforge.blight.Defences.report(level, h);
        c.getSource().sendSuccess(() -> Component.literal(r), false);
        return 1;
    }

    private static int blightLoad(CommandContext<CommandSourceStack> c, String tier) {
        if (tier != null) {
            try {
                com.jams.relicforge.blight.BlightLoad.force("auto".equals(tier) ? -1 : Integer.parseInt(tier));
            } catch (NumberFormatException e) {
                c.getSource().sendFailure(Component.literal("A tier is 0 to 3, or auto"));
                return 0;
            }
        }
        String r = com.jams.relicforge.blight.BlightLoad.describe(c.getSource().getServer());
        c.getSource().sendSuccess(() -> Component.literal(r), false);
        return 1;
    }

    private static int blightLord(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var mob = lookedMob(c);
        if (mob == null) return 0;
        var h = com.jams.relicforge.blight.Hives.of(player.serverLevel()).nearest(mob.blockPosition());
        if (h == null || !com.jams.relicforge.blight.Blight.canTake(mob)) {
            c.getSource().sendFailure(Component.literal(h == null ? "No Hive in this dimension (make one with /relicforge blight hive)" : "The Blight can't take that"));
            return 0;
        }
        com.jams.relicforge.blight.Hives.crownNow(player.serverLevel(), h, mob);
        c.getSource().sendSuccess(() -> Component.literal("Crowned ").append(mob.getDisplayName()).append(" Lord of the Hive at " + h.heart.toShortString()), false);
        return 1;
    }

    /** The nearest Hive's Hold (dug now if it hasn't), or the first Hold when down in the pocket. */
    private static int blightHold(CommandContext<CommandSourceStack> c, String what, int floor) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var holds = com.jams.relicforge.blight.Holds.of(player.server);
        var h = com.jams.relicforge.blight.Hives.of(player.serverLevel()).nearest(player.blockPosition());
        var hold = h != null ? holds.of(h.id) : holds.all().isEmpty() ? null : holds.all().get(0);
        if (hold == null && h != null && what == null) hold = com.jams.relicforge.blight.Holds.dig(player.serverLevel(), h);
        if (hold == null) {
            c.getSource().sendFailure(Component.literal(h == null ? "No Hive or Hold (make a Hive with /relicforge blight hive)" : "That Hive has no Hold yet: /relicforge blight hold"));
            return 0;
        }
        boolean ok = true;
        if ("cut".equals(what)) ok = com.jams.relicforge.blight.Holds.cutKnot(player, hold);
        else if ("visit".equals(what)) ok = com.jams.relicforge.blight.Holds.visit(player, hold, floor < 0 ? hold.depth() - 1 : floor - 1);
        else if ("ascend".equals(what)) ok = h != null && com.jams.relicforge.blight.Holds.ascend(player.server, hold, h.strain(player.level().getGameTime()));
        if (!ok) {
            c.getSource().sendFailure(Component.literal("Nothing to do (no such floor, or every grown Knot is cut)"));
            return 0;
        }
        String text = com.jams.relicforge.blight.Holds.describe(hold);
        c.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    /** The Hives round the nearest one converge now (with {@code now}, their Spire rises at once). */
    private static int blightConverge(CommandContext<CommandSourceStack> c, boolean now) throws CommandSyntaxException {
        String text = com.jams.relicforge.blight.Convergences.force(c.getSource().getPlayerOrException(), now);
        c.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    /** Crowns the mob you look at a Warden, keeping to where it stands. */
    private static int blightWarden(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var mob = lookedMob(c);
        if (mob == null) return 0;
        if (!com.jams.relicforge.blight.Blight.canTake(mob)) {
            c.getSource().sendFailure(Component.literal("The Blight can't take that"));
            return 0;
        }
        var h = com.jams.relicforge.blight.Hives.of(player.serverLevel()).nearest(mob.blockPosition());
        com.jams.relicforge.blight.Holds.crownWarden(player.serverLevel(), mob, 30, h != null ? h.id : 0, mob.blockPosition());
        c.getSource().sendSuccess(() -> Component.literal("Crowned ").append(mob.getDisplayName()).append(" a Warden"), false);
        return 1;
    }

    /** A Sovereign where you stand (no Throne round it: no heart nodes, it keeps to here). */
    private static int blightSovereign(CommandContext<CommandSourceStack> c, String host, int strain) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (net.minecraft.world.entity.EntityType.byString(host).isEmpty()) {
            c.getSource().sendFailure(Component.literal("No such creature: " + host));
            return 0;
        }
        var sov = com.jams.relicforge.registry.ModEntities.BLIGHT_SOVEREIGN.get().create(player.serverLevel());
        if (sov == null) return 0;
        var h = com.jams.relicforge.blight.Hives.of(player.serverLevel()).nearest(player.blockPosition());
        var at = player.position().add(player.getLookAngle().multiply(1, 0, 1).normalize().scale(12));
        sov.moveTo(at.x, player.getY(), at.z, player.getYRot() + 180, 0);
        sov.setup(host, strain, com.jams.relicforge.core.blight.Aspect.HOLLOW, h != null ? h.id : 0, sov.blockPosition(), 28, java.util.List.of(), java.util.List.of());
        player.serverLevel().addFreshEntity(sov);
        sov.awaken();
        c.getSource().sendSuccess(() -> Component.literal("A Sovereign rises: " + host + " at strain " + strain), false);
        return 1;
    }

    /** A Hegemon where you look (no Crucible round it: it keeps to here). {@code seed} null: a random one. */
    private static int blightHegemon(CommandContext<CommandSourceStack> c, Long seed, int strain, String kind) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var level = player.serverLevel();
        com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion loco = null;
        if (kind != null) {
            try {
                loco = com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion.valueOf(kind.toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                c.getSource().sendFailure(Component.literal("No such class: " + kind + " (strider, drifter, coil, roller, orrery, anchor)"));
                return 0;
            }
        }
        long s = seed != null ? seed : level.random.nextLong();
        var aspect = com.jams.relicforge.core.blight.Aspect.of(level.dimension().location().toString(), player.getY(), player.isInWater());
        var genome = com.jams.relicforge.core.blight.hegemon.HegemonGen.generate(s, strain, aspect, loco);
        var heg = com.jams.relicforge.registry.ModEntities.BLIGHT_HEGEMON.get().create(level);
        if (heg == null) return 0;
        var h = com.jams.relicforge.blight.Hives.of(level).nearest(player.blockPosition());
        double away = com.jams.relicforge.core.blight.hegemon.Hegemon.span(strain) * 0.6 + 6;
        var at = player.position().add(player.getLookAngle().multiply(1, 0, 1).normalize().scale(away));
        heg.moveTo(at.x, player.getY(), at.z, player.getYRot() + 180, 0);
        heg.setup(genome, h != null ? h.id : 0, heg.blockPosition(), 48);
        level.addFreshEntity(heg);
        c.getSource().sendSuccess(() -> Component.literal("A Hegemon: " + genome.name() + " (" + genome.locomotion().name().toLowerCase(java.util.Locale.ROOT)
                + ", seed " + s + ", strain " + genome.strain() + ", " + genome.parts().size() + " parts" + (genome.fallback() ? ", template" : "") + ")"), false);
        return 1;
    }

    /** A Crucible grown for a Hegemon (part 3, step 5), and the player taken into it once it has grown. */
    private static int blightCrucible(CommandContext<CommandSourceStack> c, Long seed, int strain, String kind) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion loco = null;
        if (kind != null) {
            try {
                loco = com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion.valueOf(kind.toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                c.getSource().sendFailure(Component.literal("No such class: " + kind + " (strider, drifter, coil, roller, orrery, anchor)"));
                return 0;
            }
        }
        long s = seed != null ? seed : player.serverLevel().random.nextLong();
        var cr = com.jams.relicforge.blight.Crucibles.create(player, s, strain, loco);
        if (cr == null) {
            c.getSource().sendFailure(Component.literal("No pocket dimension to grow it in"));
            return 0;
        }
        var plan = cr.plan();
        c.getSource().sendSuccess(() -> Component.literal("Growing Crucible #" + cr.id + " (radius " + plan.radius() + ", height " + plan.height() + ", "
                + plan.conduits().size() + " conduits, seed " + s + "); you'll be taken in when it's grown. Step in to wake its Hegemon."), false);
        return 1;
    }

    private static int blightFeed(CommandContext<CommandSourceStack> c, int food) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var hives = com.jams.relicforge.blight.Hives.of(player.serverLevel());
        var h = hives.nearest(player.blockPosition());
        if (h == null) {
            c.getSource().sendFailure(Component.literal("No Hive in this dimension"));
            return 0;
        }
        hives.feed(h, food);
        c.getSource().sendSuccess(() -> Component.literal("Fed the Hive at " + h.heart.toShortString() + " (now " + h.food()
                + ", territory " + h.radius() + ")"), false);
        return 1;
    }

    private static void report(CommandContext<CommandSourceStack> c, net.minecraft.world.entity.Mob mob,
                               com.jams.relicforge.bearer.RelicBearer b) {
        c.getSource().sendSuccess(() -> Component.literal("").append(mob.getDisplayName()).append(" carries:"), false);
        for (int i = 0; i < b.count(); i++) {
            var g = b.genome(i);
            c.getSource().sendSuccess(() -> Component.literal("  " + g.name() + " (" + g.rarity().id() + ", " + g.delivery()
                    + (g.hasForm() ? " " + g.form() : "") + ")"), false);
        }
    }

    /** Lists every relic affliction on the creature under the crosshair (within 32 blocks). */
    // --- the Sub-space Pocket -------------------------------------------------------------------

    private static int pocketList(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var pocket = com.jams.relicforge.pocket.Pocket.get(player).orElse(null);
        if (pocket == null) return 0;
        var piles = pocket.piles();
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Pocket (tier %d): %d piles, %,d / %,d items",
                piles.tier(), piles.size(), piles.total(), piles.capacity())), false);
        java.util.Map<com.jams.relicforge.pocket.Drawer, long[]> by = new java.util.EnumMap<>(com.jams.relicforge.pocket.Drawer.class);
        for (var p : piles.piles()) {
            long[] n = by.computeIfAbsent(com.jams.relicforge.pocket.Drawer.of(p.key.view()), d -> new long[2]);
            n[0]++;
            n[1] += p.count();
        }
        by.forEach((d, n) -> c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "  %s: %d piles, %,d items%s",
                d.id(), n[0], n[1], pocket.stows(d) ? " (auto-stow)" : "")), false));
        if (!pocket.remembered().isEmpty()) {
            c.getSource().sendSuccess(() -> Component.literal("  remembered stations: " + String.join(", ", pocket.remembered())), false);
        }
        return piles.size();
    }

    private static int pocketClear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        com.jams.relicforge.pocket.Pocket.get(player).ifPresent(com.jams.relicforge.pocket.Pocket::clear);
        c.getSource().sendSuccess(() -> Component.literal("Emptied the Pocket"), false);
        return 1;
    }

    /** Test stock: shards of every rank in mixed affinities (the friction the Pocket is for), and a few relics. */
    private static int pocketFill(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var pocket = com.jams.relicforge.pocket.Pocket.get(player).orElse(null);
        if (pocket == null) return 0;
        String[] affinities = {"element:fire", "element:ice", "element:lightning", "element:poison", "element:void", "zombie", "spider", "lobbed_flask"};
        java.util.Random r = new java.util.Random(player.getRandom().nextLong());
        int in = 0;
        for (Rarity rarity : new Rarity[] {Rarity.COMMON, Rarity.UNCOMMON, Rarity.RARE}) {
            for (int i = 0; i < 6; i++) {
                Set<String> aff = new java.util.TreeSet<>();
                aff.add(affinities[r.nextInt(affinities.length)]);
                if (r.nextBoolean()) aff.add(affinities[r.nextInt(affinities.length)]);
                in += pocket.stow(com.jams.relicforge.item.RelicShardItem.create(rarity, aff, 3 + r.nextInt(30)));
            }
        }
        for (Rarity rarity : Rarity.values()) {
            in += pocket.stow(RelicNbt.toStack(RelicContent.generator().generate(rarity, r.nextLong(), Set.of())));
        }
        int total = in;
        c.getSource().sendSuccess(() -> Component.literal("Stowed " + total + " test items in the Pocket"), false);
        return total;
    }

    private static int pocketTier(CommandContext<CommandSourceStack> c, int tier) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var pocket = com.jams.relicforge.pocket.Pocket.get(player).orElse(null);
        if (pocket == null) return 0;
        pocket.setTier(tier);
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Pocket set to tier %d (%,d items)", tier, pocket.piles().capacity())), false);
        return 1;
    }

    private static int inspect(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        net.minecraft.world.entity.LivingEntity target = looked(player);
        if (target == null) {
            c.getSource().sendFailure(Component.literal("Look at a creature within 32 blocks"));
            return 0;
        }
        var afflictions = com.jams.relicforge.effect.Afflictions.get(target).orElse(null);
        c.getSource().sendSuccess(() -> Component.literal("Afflictions on ").append(target.getDisplayName()).append(":"), false);
        if (afflictions == null || afflictions.isEmpty()) {
            c.getSource().sendSuccess(() -> Component.literal("  none"), false);
            return 1;
        }
        afflictions.stacks.forEach((seed, s) -> c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "  %s: %d stacks (%.1fs left) from %s", s.effects == null ? "?" : s.effects.stackName(), s.state.stacks(),
                s.state.ticksLeft() / 20.0, s.genome == null ? "?" : s.genome.name())), false));
        afflictions.dots.forEach((seed, d) -> c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "  burning: %.1f damage/s (%.1fs left) from %s", d.variantDps, d.ticksLeft / 20.0,
                d.genome == null ? "?" : d.genome.name())), false));
        if (afflictions.prisonTicks > 0) c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "  imprisoned (%.1fs left)", afflictions.prisonTicks / 20.0)), false);
        if (afflictions.sunderTicks > 0) c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "  sundered (%.1fs left)", afflictions.sunderTicks / 20.0)), false);
        return 1;
    }

    private static int generate(CommandContext<CommandSourceStack> c, long seed) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Rarity rarity;
        try {
            rarity = Rarity.byId(StringArgumentType.getString(c, "rarity"));
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Unknown rarity"));
            return 0;
        }
        RelicGenome g = RelicContent.generator().generate(rarity, seed, Set.of());
        give(player, RelicNbt.toStack(g));
        c.getSource().sendSuccess(() -> Component.literal("Generated " + g.name() + " (seed " + seed + ")"), false);
        return 1;
    }

    /** A bonded pair of Fabled relics (rf127), as a Fabled forge sometimes yields. */
    private static int twin(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        RelicGenome g = RelicContent.generator().generate(Rarity.FABLED, player.getRandom().nextLong(), Set.of());
        ItemStack first = RelicNbt.toStack(g);
        ItemStack second = com.jams.relicforge.rank.TwinBond.pairFor(g, first);
        give(player, first);
        give(player, second);
        c.getSource().sendSuccess(() -> Component.literal("Twins: " + g.name() + " and ").append(second.getHoverName()), false);
        return 1;
    }

    /** Relics in hotbar slots, with their slot numbers, capped at the forge's max inputs. */
    private record HotbarRelics(List<Integer> slots, List<RelicGenome> genomes) {}

    private static HotbarRelics hotbarRelics(ServerPlayer player) {
        List<Integer> slots = new ArrayList<>();
        List<RelicGenome> genomes = new ArrayList<>();
        for (int i = 0; i < 9 && genomes.size() < Fusion.MAX_INPUTS; i++) {
            final int slot = i;
            RelicNbt.fromStack(player.getInventory().getItem(i)).ifPresent(g -> {
                slots.add(slot);
                genomes.add(g);
            });
        }
        return new HotbarRelics(slots, genomes);
    }

    private static int forgeCheck(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        HotbarRelics h = hotbarRelics(c.getSource().getPlayerOrException());
        if (h.genomes().size() < 2) {
            c.getSource().sendFailure(Component.literal("Put at least two relics in your hotbar"));
            return 0;
        }
        ForgeEvaluator.Report r = RelicContent.evaluator().evaluate(h.genomes(), 0);
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "%d inputs -> %s. Sweet spot %.1f mana (+/-%.0f%%). Synergy %d, conflict %d. At a perfect dial: %s",
                h.genomes().size(), r.resultRarity().id(), r.targetMana(), r.tolerance() * 100, r.synergy(), r.conflict(),
                RelicContent.evaluator().evaluate(h.genomes(), r.targetMana()).outcome().id())), false);
        return 1;
    }

    private static int fuse(CommandContext<CommandSourceStack> c, double dial) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        HotbarRelics h = hotbarRelics(player);
        if (h.genomes().size() < 2) {
            c.getSource().sendFailure(Component.literal("Put at least two relics in your hotbar"));
            return 0;
        }
        ForgeEvaluator evaluator = RelicContent.evaluator();
        double mana = Double.isNaN(dial) ? evaluator.targetMana(h.genomes()) : dial;
        ForgeEvaluator.Report report = evaluator.evaluate(h.genomes(), mana);
        if (!report.outcome().success) {
            // Lenient for now: failures cost nothing. Failure penalties are a tuning decision for later.
            c.getSource().sendFailure(Component.literal(String.format(Locale.ROOT,
                    "The forge reeks of %s (%s). Nothing was consumed.", report.outcome().smell, report.outcome().id())));
            return 0;
        }
        RelicGenome result = RelicContent.fusion().fuse(h.genomes(), RelicContent.worldSalt(c.getSource().getServer()));
        for (int slot : h.slots()) player.getInventory().setItem(slot, ItemStack.EMPTY);
        give(player, RelicNbt.toStack(result));
        com.jams.relicforge.rank.SingularMythics.forged(player.server, result);
        c.getSource().sendSuccess(() -> Component.literal("Forged " + result.name() + " (" + result.rarity().id()
                + ", level " + result.level() + ")"), false);
        return 1;
    }

    private static int setLevel(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ItemStack held = player.getMainHandItem();
        int level = IntegerArgumentType.getInteger(c, "level");
        return RelicNbt.fromStack(held).map(g -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, RelicNbt.toStack(g.withLevel(level)));
            c.getSource().sendSuccess(() -> Component.literal(g.name() + " is now level " + level), false);
            return 1;
        }).orElseGet(() -> {
            c.getSource().sendFailure(Component.literal("Hold a relic"));
            return 0;
        });
    }

    private static int hurt(CommandContext<CommandSourceStack> c, String typeName) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ResourceKey<DamageType> type = ModDamageTypes.ALL.stream()
                .filter(k -> k.location().getPath().equals(typeName)).findFirst().orElse(null);
        if (type == null) {
            c.getSource().sendFailure(Component.literal("Unknown damage type " + typeName));
            return 0;
        }
        double amount = DoubleArgumentType.getDouble(c, "amount");
        double before = VariantHealth.current(player);
        VariantHealth.hurt(player, ModDamageTypes.source(player.level(), type, null), amount);
        double after = VariantHealth.current(player);
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "%.1f %s damage: variant %.1f -> %.1f of %.1f (density %.1f, vanilla %.2f HP lost)",
                amount, typeName, before, after, VariantHealth.max(player), VariantHealth.density(player),
                (before - after) / VariantHealth.density(player))), false);
        return 1;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    private static int backrooms(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.backrooms.Backrooms.drop(player, com.jams.relicforge.backrooms.Backrooms.Cause.COMMAND)) {
            c.getSource().sendFailure(Component.literal("Already there, or the Backrooms dimension is missing"));
            return 0;
        }
        return 1;
    }

    private static int backroomsLeave(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.backrooms.Backrooms.inside(player.level())) {
            c.getSource().sendFailure(Component.literal("You're not in the Backrooms"));
            return 0;
        }
        com.jams.relicforge.dimension.DimensionTravel.returnHome(player);
        return 1;
    }

    /** rf151: copies where you stand as one of your haunts now, whatever its heat. */
    private static int backroomsHaunt(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        com.jams.relicforge.core.backrooms.Mimic m = com.jams.relicforge.backrooms.HauntTracker.copyHere(player);
        if (m == null) {
            c.getSource().sendFailure(Component.literal("Nothing to copy here (stand in the open, outside the Backrooms)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Copied this place as a haunt (" + m.sx + "x" + m.sy + "x" + m.sz + ")"), false);
        return 1;
    }

    /** rf151: in the Lobby, puts a copy of your hottest haunt two regions off, shifts that region now, and says where. */
    private static int backroomsMimic(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.backrooms.Backrooms.lobby(player.level())) {
            c.getSource().sendFailure(Component.literal("Only in the Lobby (Level 0)"));
            return 0;
        }
        net.minecraft.core.BlockPos at = com.jams.relicforge.backrooms.BackroomsMimics.showNow(player);
        if (at == null) {
            c.getSource().sendFailure(Component.literal("No haunts copied yet: /relicforge backrooms haunt somewhere first"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("A copy stands at " + at.getX() + " " + at.getY() + " " + at.getZ()
                + " (the region redraws as its chunks come round)"), false);
        return 1;
    }

    /** rf153: the next fold you make (with a relic that regrows) grows back as a scrap of the Backrooms. */
    private static int backroomsSeepage(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        com.jams.relicforge.realm.Seeps.forceNext(player);
        c.getSource().sendSuccess(() -> Component.literal("Your next fold seeps (it needs a relic that regrows, outside the Backrooms)"), false);
        return 1;
    }

    /** A big shift in the level you're in, now: everything nobody is near rearranges. */
    private static int backroomsShuffle(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.backrooms.BackroomsShuffle.forceBigShift(player.serverLevel())) {
            c.getSource().sendFailure(Component.literal("You're not in the Backrooms"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("The Backrooms shift"), false);
        return 1;
    }

    /** The world's secret at a glance: which roll, how hard, seals open, the shared-hours clock. */
    private static int secrets(CommandContext<CommandSourceStack> c) {
        net.minecraft.server.MinecraftServer server = c.getSource().getServer();
        com.jams.relicforge.secret.WorldSecrets d = com.jams.relicforge.secret.WorldSecrets.of(server);
        com.jams.relicforge.core.secret.SecretWeb w = com.jams.relicforge.secret.WorldSecrets.web(server);
        com.jams.relicforge.core.secret.InvestigationClock k = d.clock(server);
        long day = com.jams.relicforge.secret.WorldSecrets.today();
        int roster = k.roster(day);
        String line = "Secret #" + d.roll() + " (" + d.tuning().name().toLowerCase() + (com.jams.relicforge.secret.WorldSecrets.off(server) ? ", rule off: all open" : "")
                + "): " + d.opened().size() + "/" + w.seals.size() + " seals open, " + w.facts.size() + " facts, " + w.clues.size() + " clues. Clock "
                + String.format(java.util.Locale.ROOT, "%.1f", k.hours()) + " shared h; roster " + roster + ", " + k.contributors(day)
                + " added an hour since the last main seal (breadth " + (k.breadth(day) ? "met" : "not met") + "), quorum "
                + com.jams.relicforge.core.secret.InvestigationClock.quorum(roster) + ".";
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    /** The whole roll, seal by seal (spoilers: for admins testing). */
    private static int secretsRoll(CommandContext<CommandSourceStack> c) {
        net.minecraft.server.MinecraftServer server = c.getSource().getServer();
        com.jams.relicforge.secret.WorldSecrets d = com.jams.relicforge.secret.WorldSecrets.of(server);
        for (String l : com.jams.relicforge.secret.WorldSecrets.web(server).describe()) {
            boolean seal = l.startsWith("seal ");
            String shown = seal && d.opened().containsKey(Integer.parseInt(l.split(" ")[1])) ? l + " OPEN" : l;
            c.getSource().sendSuccess(() -> Component.literal(shown).withStyle(seal ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.GRAY), false);
        }
        return 1;
    }

    /** Puts a clue of the world's secret in your Casebook as if you'd seen it (testing the board). */
    private static int secretsClue(CommandContext<CommandSourceStack> c, int clue) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.secret.Casebook.witnessClue(p, clue)) {
            c.getSource().sendFailure(Component.literal("No such clue, or you have it already"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Clue " + clue + " is in your Casebook"), false);
        return 1;
    }

    /** Takes you to the Research Floor (built if it isn't yet). */
    private static int secretsFloor(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var at = com.jams.relicforge.secret.ResearchFloor.arrival(p.server);
        if (at == null) {
            c.getSource().sendFailure(Component.literal("The Research Floor dimension isn't loaded"));
            return 0;
        }
        com.jams.relicforge.dimension.DimensionTravel.send(p, com.jams.relicforge.secret.ResearchFloor.LEVEL, at.getValue(), 180);
        return 1;
    }

    /** Plan 3: sounds the Research Floor's alarm where you stand (boss: and wakes the Head of Security, rested or not). */
    private static int secretsSecurity(CommandContext<CommandSourceStack> c, boolean boss) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.secret.Security.command(p, boss)) {
            c.getSource().sendFailure(Component.literal(boss ? "Not on the Research Floor, or the Head of Security is already up"
                    : "Not on the Research Floor"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(boss ? "Alarm on, the Head of Security woken" : "Alarm on"), true);
        return 1;
    }

    /** Rides you down to an Off-Plan floor (a trip of your own; the lift back up brings you back here). */
    private static int secretsOffPlan(CommandContext<CommandSourceStack> c, int depth) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        net.minecraft.nbt.CompoundTag from = new net.minecraft.nbt.CompoundTag();
        from.putString("Dim", p.level().dimension().location().toString());
        from.putLong("Pos", p.blockPosition().south().asLong());
        int slot = com.jams.relicforge.secret.OffPlan.ride(p.server, depth, java.util.List.of(p), p.level().dimension() == com.jams.relicforge.secret.OffPlan.level() ? null : from);
        if (slot < 0) {
            c.getSource().sendFailure(Component.literal("The Off-Plan dimension isn't loaded"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("B" + depth + " in slot " + slot), false);
        return 1;
    }

    /** Which Off-Plan floor you're on, what it's stitched from, and its mutations. */
    private static int secretsOffPlanHere(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var plan = com.jams.relicforge.backrooms.BackroomsLevels.plan(com.jams.relicforge.backrooms.BackroomsLevels.OFF_PLAN.id());
        String line = p.level().dimension() == com.jams.relicforge.secret.OffPlan.level() && plan != null
                ? plan.describe(p.getBlockX(), p.getBlockY(), p.getBlockZ(), com.jams.relicforge.core.backrooms.Epochs.NONE)
                : "Not on an Off-Plan floor. Checkpoint: B" + com.jams.relicforge.secret.OffPlan.checkpoint(p)
                        + (com.jams.relicforge.secret.OffPlan.reachable(p.server) ? "; the service lifts run" : "; the service lifts are dead (seal shut)");
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    /** Lets the Hive culture out (as the valve would, with no quorum asked), or seals every cell again (testing). */
    private static int secretsRelease(CommandContext<CommandSourceStack> c, boolean release) {
        net.minecraft.server.MinecraftServer server = c.getSource().getServer();
        if (release ? !com.jams.relicforge.secret.Containment.release(server, 0) : false) {
            c.getSource().sendFailure(Component.literal(com.jams.relicforge.city.CityOutbreak.holdsFloor(server)
                    ? "The city outbreak holds the floor this season (/relicforge city outbreak off to test)" : "Something is out already"));
            return 0;
        }
        if (!release) com.jams.relicforge.secret.Containment.seasonReset(server);
        int asleep = release ? 0 : hiveCount(server);
        c.getSource().sendSuccess(() -> Component.literal(release ? "The Hive culture is out" : "Every cell sealed again"
                + (asleep > 0 ? "; " + asleep + " Hives sleep where they stand until it's let out (contain purge brings them down)" : "")), true);
        return 1;
    }

    private static int hiveCount(net.minecraft.server.MinecraftServer server) {
        int n = 0;
        for (var level : server.getAllLevels()) n += com.jams.relicforge.blight.Hives.of(level).all().size();
        return n;
    }

    /**
     * Final review 1: seals every cell (as contain) and brings down every Hive in every dimension, silently (as the stale
     * cleanup: nothing drops), for a live server that wants its Blight gone until players let it out again.
     */
    private static int secretsPurge(CommandContext<CommandSourceStack> c) {
        net.minecraft.server.MinecraftServer server = c.getSource().getServer();
        com.jams.relicforge.secret.Containment.seasonReset(server);
        int n = 0;
        for (var level : server.getAllLevels())
            for (var h : java.util.List.copyOf(com.jams.relicforge.blight.Hives.of(level).all())) {
                com.jams.relicforge.blight.Hives.collapse(level, h, null, true);
                n++;
            }
        int brought = n;
        c.getSource().sendSuccess(() -> Component.literal("Every cell sealed again; brought down " + brought + " Hives"), true);
        return Math.max(1, n);
    }

    /** Answers a Fact as if keyed at its seal's site (testing); the seal opens if that was its last. */
    private static int secretsAnswer(CommandContext<CommandSourceStack> c, int fact) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.secret.Seals.answerForTest(p, fact)) {
            c.getSource().sendFailure(Component.literal("No fact " + fact));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Fact " + fact + " answered"), true);
        return 1;
    }

    /** Sets one waiting clue near every player who can take one (testing). */
    private static int secretsPlace(CommandContext<CommandSourceStack> c) {
        int n = com.jams.relicforge.secret.Clues.pass(c.getSource().getServer(), true);
        c.getSource().sendSuccess(() -> Component.literal(n + " clue(s) set; " + com.jams.relicforge.secret.Haunting.describe(c.getSource().getServer())), true);
        return n;
    }

    /** rf660 test kit: to a clue or a seal's site, clocks set to its hour (set up beside you if it isn't up yet). */
    private static int secretsGoto(CommandContext<CommandSourceStack> c, boolean clue, int n) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String got = clue ? com.jams.relicforge.secret.TestKit.clue(p, n) : com.jams.relicforge.secret.TestKit.seal(p, n);
        if (got == null) {
            c.getSource().sendFailure(Component.literal("No " + (clue ? "clue " : "seal ") + n + " (see /relicforge secrets roll)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(got), false);
        return 1;
    }

    /** Opens a seal by id for the whole world (testing). */
    private static int secretsOpen(CommandContext<CommandSourceStack> c, int seal) {
        String by = c.getSource().getTextName();
        if (!com.jams.relicforge.secret.WorldSecrets.openSeal(c.getSource().getServer(), seal, by)) {
            c.getSource().sendFailure(Component.literal("No such seal, or it's already open"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Opened seal " + seal), true);
        return 1;
    }

    private static int backroomsShift(CommandContext<CommandSourceStack> c, com.jams.relicforge.backrooms.VisibleShifts.Deal deal) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        String got = com.jams.relicforge.backrooms.VisibleShifts.begin(player.serverLevel(), player, true, deal);
        if (got == null) {
            c.getSource().sendFailure(Component.literal("No neighbouring region can shift now (not the Backrooms, someone in it, built in, a lair, not loaded, or nothing would change)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Shifting " + got), false);
        return 1;
    }

    /** Searches outward, region by region, for the nearest placement of a set piece and stands you at its showcase spot. */
    /** Carves a wild trap (rf148) on the face the player looks at, its links on whatever suits nearby. */
    private static int trap(CommandContext<CommandSourceStack> c, String id, int danger) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        com.jams.relicforge.core.rune.TrapBlueprint b = RelicContent.traps().trap(id);
        if (b == null) {
            c.getSource().sendFailure(Component.literal("No rune trap called " + id));
            return 0;
        }
        if (!(player.pick(8, 0, false) instanceof net.minecraft.world.phys.BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
            c.getSource().sendFailure(Component.literal("Look at a block face within 8 blocks"));
            return 0;
        }
        List<List<String>> cut = com.jams.relicforge.rune.RuneTraps.carveAt(player.serverLevel(), hit.getBlockPos(), hit.getDirection(), b, danger);
        if (cut == null) {
            c.getSource().sendFailure(Component.literal("Couldn't carve " + id + " there (no relic suited it, or its links found no walls nearby)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Carved " + id + " (danger " + danger + "): "
                + String.join("; ", cut.stream().map(r -> String.join(" ", r)).toList())), false);
        return 1;
    }

    /** Rolls this chunk's wild traps afresh, as if it were new. */
    private static int trapChunk(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        int n = com.jams.relicforge.rune.RuneTraps.carveChunk(player.serverLevel(), player.chunkPosition(), true);
        c.getSource().sendSuccess(() -> Component.literal(n == 0 ? "No traps carved (is this chunk inside a trap site?)" : "Carved " + n + " trap(s)"), false);
        return n;
    }

    /** rf279: a Department Head called up near you, as a Requisition would (rf282: any level's, by name). */
    private static int backroomsBoss(CommandContext<CommandSourceStack> c, String level) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        // The level named, else the level you're in, else the Lobby's.
        var here = com.jams.relicforge.backrooms.BackroomsLevels.of(player.level());
        var sheet = com.jams.relicforge.core.backrooms.boss.BossSheet.of(level != null ? level : here != null ? here.id() : "lobby");
        if (sheet == null) sheet = com.jams.relicforge.core.backrooms.boss.BossSheet.LOBBY;
        if (sheet == com.jams.relicforge.core.backrooms.boss.BossSheet.ABYSS) return leviathanSummon(c);
        net.minecraft.world.phys.Vec3 at = player.position().add(player.getLookAngle().multiply(1, 0, 1).normalize().scale(6));
        var h = com.jams.relicforge.entity.DepartmentHead.summon(player.serverLevel(), at,
                sheet, player.getRandom().nextLong(), null, null, player);
        if (h == null) {
            c.getSource().sendFailure(Component.literal("Couldn't call one up here"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(h.title().getString() + ": parts " + h.parts() + ", moves " + h.roomMoves()), false);
        return 1;
    }

    // --- rf293: Backrooms test commands (Department Heads, lairs, loot, the Library's noise) ------------

    private static final List<String> BOSS_HELP = List.of(
            "go <level>: into that Backrooms level where its arrivals land (/relicforge backrooms leave goes home)",
            "lair [level]: to the nearest open lair in this level (or that one), just over its threshold",
            "lair wake: wake the lair you stand in, whatever your game mode",
            "lair reopen: reopen every closed lair in this level",
            "boss [level]: call up a free Department Head in front of you",
            "boss info: the nearest Department Head's title, health, stage, parts, moves, room move, lair",
            "boss move <move>: the nearest one starts that room move on you now (its tell first)",
            "boss stage: the nearest one changes to its next stage now",
            "boss kill: kill the nearest one, credited to you (the real loot)",
            "boss clear: remove every Department Head within 128 blocks (and its lessers and puppets)",
            "kit <level> [count]: that level's material x4, Requisition x2, a name badge and its boss relic(s)",
            "noise [0-100]: in the Library, set (or show) your noise meter",
            "drain: into the Pool Rooms over a hall's deep-end drain (swim down onto it to go into the Abyss)",
            "abyss sump: beside the nearest Sump (the Leviathan's lair) in the Abyss",
            "leviathan: call up a Leviathan circling you (its Sump the nearest one)",
            "leviathan info|move <move>|stage|kill|clear: the nearest Leviathan's state, start a move, next stage, kill for you, remove");

    private static int backroomsBossHelp(CommandContext<CommandSourceStack> c) {
        for (String line : BOSS_HELP) c.getSource().sendSuccess(() -> Component.literal("/relicforge backrooms " + line), false);
        return BOSS_HELP.size();
    }

    /** Into a Backrooms level where its arrivals land, as noclipping in does; the way home (leave) is kept or saved. */
    private static boolean goTo(ServerPlayer player, com.jams.relicforge.backrooms.BackroomsLevels.Def def) {
        com.jams.relicforge.core.backrooms.LevelPlan plan = com.jams.relicforge.backrooms.BackroomsLevels.plan(def.id());
        if (plan == null || player.server.getLevel(def.key()) == null) return false;
        long salt = com.jams.relicforge.core.random.Seeds.combine(player.getUUID().getMostSignificantBits(), player.level().getGameTime());
        int[] a = plan.arrival(salt, com.jams.relicforge.backrooms.BackroomsLevels.epochs(def.id()));
        return com.jams.relicforge.dimension.DimensionTravel.send(player, def.key(),
                new net.minecraft.world.phys.Vec3(a[0] + 0.5, a[1], a[2] + 0.5), (float) Math.floorMod(salt, 360));
    }

    /** Abyss step 1: over a Pool Rooms deep-end drain, a few blocks up in the water. */
    private static int backroomsDrain(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        net.minecraft.core.BlockPos drain = com.jams.relicforge.backrooms.AbyssEvents.findDrain(player.getRandom().nextLong());
        var pool = com.jams.relicforge.backrooms.BackroomsLevels.POOL_ROOMS;
        if (drain == null || !com.jams.relicforge.dimension.DimensionTravel.send(player, pool.key(),
                new net.minecraft.world.phys.Vec3(drain.getX() + 0.5, drain.getY() + 5, drain.getZ() + 0.5), player.getYRot())) {
            c.getSource().sendFailure(Component.literal("No deep-end drain found near the middle of the Pool Rooms"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Over a deep-end drain at " + drain.toShortString()), false);
        return 1;
    }

    private static int backroomsSunken(CommandContext<CommandSourceStack> c, String id) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var form = com.jams.relicforge.core.facsimile.SeaForm.of(id);
        net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(6)));
        var sl = player.serverLevel();
        boolean ok = form == com.jams.relicforge.core.facsimile.SeaForm.FRY ? com.jams.relicforge.backrooms.AbyssSpawns.testSchool(sl, at)
                : com.jams.relicforge.backrooms.AbyssSpawns.one(sl, at, form, null) != null;
        if (!ok) {
            c.getSource().sendFailure(Component.literal("No room for a " + form.id() + " there (it needs open water)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("A " + form.id() + " at " + at.toShortString()), false);
        return 1;
    }

    private static int backroomsWaterMimic(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(6)));
        var m = com.jams.relicforge.backrooms.AbyssSpawns.waterMimic(player.serverLevel(), at);
        if (m == null) {
            c.getSource().sendFailure(Component.literal("No water disguise fits round " + at.toShortString() + " (it needs open water)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("A water mimic hides as " + m.disguise().form().name().toLowerCase(java.util.Locale.ROOT)
                + " at " + m.blockPosition().toShortString()), false);
        return 1;
    }

    private static int backroomsAbyssThing(CommandContext<CommandSourceStack> c, String id) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        com.jams.relicforge.core.backrooms.AbyssLevel.Kind kind;
        try {
            kind = com.jams.relicforge.core.backrooms.AbyssLevel.Kind.valueOf(id.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("No Abyss thing called " + id));
            return 0;
        }
        var plan = com.jams.relicforge.backrooms.AbyssEvents.abyssPlan();
        if (plan == null || !com.jams.relicforge.backrooms.AbyssEvents.abyss(player.level())) {
            c.getSource().sendFailure(Component.literal("Go in first: /relicforge backrooms go abyss"));
            return 0;
        }
        var epochs = com.jams.relicforge.backrooms.BackroomsLevels.epochs("abyss");
        int span = com.jams.relicforge.core.backrooms.AbyssLevel.SPAN;
        int rx0 = Math.floorDiv(player.getBlockX(), span), rz0 = Math.floorDiv(player.getBlockZ(), span);
        for (int r = 0; r <= 24; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            for (var t : plan.things(rx0 + dx, rz0 + dz, epochs.epoch(rx0 + dx, rz0 + dz))) {
                if (t.kind() != kind) continue;
                int[] b = com.jams.relicforge.core.backrooms.AbyssLevel.box(t);
                // Beside it, level with its middle (in the copy between the fold lines nearest you), looking at it.
                double y = player.getY() + com.jams.relicforge.core.backrooms.AbyssLevel.dy(player.getY(), t.y() + Math.min(b[1], 40) / 2.0);
                y += com.jams.relicforge.core.backrooms.AbyssLevel.wrap(y);
                double x = t.x() - 8, z = t.z() + b[2] / 2.0;
                player.stopRiding();
                player.teleportTo(player.serverLevel(), x, y, z, java.util.Set.of(), -90, 0);
                int fx = (int) x, fy = (int) y, fz = (int) z;
                c.getSource().sendSuccess(() -> Component.literal(id + " at " + t.x() + " " + fy + " " + t.z() + " (you're at " + fx + " " + fy + " " + fz + ")"), false);
                return 1;
            }
        }
        c.getSource().sendFailure(Component.literal("No " + id + " within 24 regions"));
        return 0;
    }

    private static int backroomsGo(CommandContext<CommandSourceStack> c, String id) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var def = com.jams.relicforge.backrooms.BackroomsLevels.byId(id);
        if (def == null || !goTo(player, def)) {
            c.getSource().sendFailure(Component.literal(def == null ? "No Backrooms level called " + id : "The " + id + " dimension is missing"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Into the " + id + " (/relicforge backrooms leave goes home)"), false);
        return 1;
    }

    private static int backroomsLair(CommandContext<CommandSourceStack> c, String level) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (level != null) {
            var def = com.jams.relicforge.backrooms.BackroomsLevels.byId(level);
            if (def == null || com.jams.relicforge.core.backrooms.boss.BossSheet.of(level) == null) {
                c.getSource().sendFailure(Component.literal("No Department Head's level called " + level));
                return 0;
            }
            if (!player.level().dimension().equals(def.key()) && !goTo(player, def)) {
                c.getSource().sendFailure(Component.literal("The " + level + " dimension is missing"));
                return 0;
            }
        }
        net.minecraft.server.level.ServerLevel sl = player.serverLevel();
        int rings = 12;
        var f = com.jams.relicforge.backrooms.BossLairs.nearest(sl, player.getBlockX(), player.getBlockZ(), rings);
        if (f == null) {
            c.getSource().sendFailure(Component.literal(com.jams.relicforge.backrooms.BackroomsLevels.of(sl) == null
                    ? "Not in the Backrooms: /relicforge backrooms lair <level>"
                    : "No lair open within " + rings + " regions here (/relicforge backrooms shuffle moves the epochs on)"));
            return 0;
        }
        int[] a = f.arena();
        net.minecraft.world.phys.Vec3 at = com.jams.relicforge.backrooms.BossLairs.threshold(sl, a, player.getX(), player.getZ());
        player.stopRiding();
        player.fallDistance = 0;
        player.teleportTo(at.x, at.y, at.z);
        boolean waking = !player.isCreative() && !player.isSpectator();
        c.getSource().sendSuccess(() -> Component.literal("Lair at region " + f.rx() + " " + f.rz() + " (epoch " + f.epoch() + "), arena "
                + a[0] + " " + a[1] + " " + a[2] + " to " + a[3] + " " + a[4] + " " + a[5] + ", " + (a[3] - a[0] + 1) + "x"
                + (a[5] - a[2] + 1) + " and " + (a[4] - a[1] + 1) + " high" + (f.closed() ? "; CLOSED (/relicforge backrooms lair reopen)" : "")
                + (waking ? "" : ". Lairs wake only for survival/adventure players: /relicforge backrooms lair wake")), false);
        return 1;
    }

    private static int backroomsLairWake(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        String said = com.jams.relicforge.backrooms.BossLairs.wake(player.serverLevel(), player);
        c.getSource().sendSuccess(() -> Component.literal(said), false);
        return said.startsWith("Awake") ? 1 : 0;
    }

    private static int backroomsLairReopen(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (com.jams.relicforge.core.backrooms.boss.BossSheet.of(levelIdOf(player)) == null) {
            c.getSource().sendFailure(Component.literal("Not in a Backrooms level with a Department Head"));
            return 0;
        }
        int n = com.jams.relicforge.backrooms.BossLairs.reopen(player.serverLevel());
        c.getSource().sendSuccess(() -> Component.literal("Reopened " + n + " closed lair(s) here"), false);
        return n;
    }

    private static String levelIdOf(ServerPlayer player) {
        var def = com.jams.relicforge.backrooms.BackroomsLevels.of(player.level());
        return def == null ? "" : def.id();
    }

    /** The nearest living Department Head within {@code range} of the player, or null (and a failure said). */
    private static com.jams.relicforge.entity.DepartmentHead nearestHead(CommandContext<CommandSourceStack> c, ServerPlayer player, double range) {
        com.jams.relicforge.entity.DepartmentHead best = null;
        for (var h : player.serverLevel().getEntitiesOfClass(com.jams.relicforge.entity.DepartmentHead.class,
                player.getBoundingBox().inflate(range), h -> h.isAlive() && h.distanceTo(player) <= range)) {
            if (best == null || h.distanceToSqr(player) < best.distanceToSqr(player)) best = h;
        }
        if (best == null) c.getSource().sendFailure(Component.literal("No Department Head within " + (int) range + " blocks"));
        return best;
    }

    /** Every room move a sheet has: its signature and what its parts give. */
    private static Set<String> sheetMoves(com.jams.relicforge.core.backrooms.boss.BossSheet sheet) {
        Set<String> out = new java.util.LinkedHashSet<>();
        out.add(sheet.signature());
        out.addAll(sheet.partMoves().values());
        out.remove(com.jams.relicforge.core.backrooms.boss.BossSheet.BoilerMoves.PRESSURE);   // it builds; never started
        return out;
    }

    /** Tab completion for boss move: the nearest Department Head's sheet's moves, else every sheet's. */
    private static java.util.stream.Stream<String> movesNear(CommandSourceStack src) {
        if (src.getEntity() instanceof ServerPlayer p) {
            var hs = new ArrayList<>(p.serverLevel().getEntitiesOfClass(com.jams.relicforge.entity.DepartmentHead.class, p.getBoundingBox().inflate(64)));
            hs.sort(java.util.Comparator.comparingDouble(h -> h.distanceToSqr(p)));
            if (!hs.isEmpty()) return sheetMoves(hs.get(0).sheet()).stream();
        }
        return com.jams.relicforge.core.backrooms.boss.BossSheet.ALL.values().stream().flatMap(s -> sheetMoves(s).stream()).distinct();
    }

    private static int bossInfo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var h = nearestHead(c, player, 64);
        if (h == null) return 0;
        int[] l = h.lair();
        String where = l == null ? "free (called up)" : "lair at region " + l[0] + " " + l[1] + " (epoch " + l[2] + ")";
        String target = h.getTarget() == null ? "none" : h.getTarget().getName().getString();
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "%s (%s) at %s: health %.0f/%.0f, stage %d%s; parts %s; moves %s; room move %s; %s; target %s",
                h.title().getString(), h.levelId(), h.blockPosition().toShortString(), h.getHealth(), h.getMaxHealth(), h.stage(),
                h.mutating() ? " (changing)" : "", h.parts(), h.roomMoves(), h.roomState(), where, target)), false);
        return 1;
    }

    private static int bossMove(CommandContext<CommandSourceStack> c, String move) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var h = nearestHead(c, player, 64);
        if (h == null) return 0;
        Set<String> moves = sheetMoves(h.sheet());
        if (!moves.contains(move)) {
            c.getSource().sendFailure(Component.literal(h.title().getString() + " has no move called " + move + " (its sheet: " + moves + ")"));
            return 0;
        }
        boolean ready = h.room().ready(h, move, player);
        if (!h.startRoomMove(move, player)) {
            c.getSource().sendFailure(Component.literal("It's busy (rising, changing or telling a move): try again in a moment"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(move + ": its tell has started" + (h.roomMoves().contains(move) ? "" : " (no part of it gives it: forced)")
                + (ready ? "" : " (not ready by its own rules: out of reach, or the room lacks what it needs; it may fizzle)")
                + (player.isCreative() ? " (it may drop you as a target in creative)" : "")), false);
        return 1;
    }

    private static int bossStage(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var h = nearestHead(c, player, 64);
        if (h == null) return 0;
        int was = h.stage();
        if (!h.forceStage()) {
            c.getSource().sendFailure(Component.literal(was >= 2 ? "It's at its last stage (2)" : "It's busy rising or changing: try again in a moment"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(h.title().getString() + " changes to stage " + (was + 1)
                + " (its pull and stage move land in " + com.jams.relicforge.core.facsimile.Mutant.MUTATE_TICKS + " ticks)"), false);
        return 1;
    }

    private static int bossKill(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var h = nearestHead(c, player, 64);
        if (h == null) return 0;
        String title = h.title().getString();
        h.killFor(player);
        c.getSource().sendSuccess(() -> Component.literal("Killed " + title + " for you (relic, badge and materials to you or at its feet)"), false);
        return 1;
    }

    private static int bossClear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        net.minecraft.server.level.ServerLevel sl = player.serverLevel();
        net.minecraft.world.phys.AABB box = player.getBoundingBox().inflate(128);
        List<com.jams.relicforge.entity.DepartmentHead> heads = sl.getEntitiesOfClass(com.jams.relicforge.entity.DepartmentHead.class, box);
        Set<java.util.UUID> ids = new java.util.HashSet<>();
        for (var h : heads) ids.add(h.getUUID());
        // Its lessers and puppets, found before it goes (they know it by id); then it goes (RoomMoves.gone gives the room back).
        List<com.jams.relicforge.entity.Facsimile> brood = sl.getEntitiesOfClass(com.jams.relicforge.entity.Facsimile.class, box.inflate(32),
                f -> !(f instanceof com.jams.relicforge.entity.DepartmentHead) && f.parentId() != null && ids.contains(f.parentId()));
        for (var h : heads) h.discard();
        for (var f : brood) if (!f.isRemoved()) f.discard();
        c.getSource().sendSuccess(() -> Component.literal("Removed " + heads.size() + " Department Head(s) and " + brood.size() + " of their lessers/puppets"), false);
        return heads.size();
    }

    // --- Abyss step 5: the Leviathan's test commands ----------------------------------------------------

    private static int leviathanSummon(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.backrooms.AbyssEvents.abyss(player.level())) {
            c.getSource().sendFailure(Component.literal("Only in the Abyss: /relicforge backrooms go abyss"));
            return 0;
        }
        var lv = com.jams.relicforge.entity.Leviathan.summon(player.serverLevel(), com.jams.relicforge.core.backrooms.boss.BossSheet.ABYSS,
                player.getRandom().nextLong(), null, player);
        if (lv == null) {
            c.getSource().sendFailure(Component.literal("Couldn't call one up (are the Facsimile parts loaded?)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(lv.title().getString() + ": " + lv.links() + " links, " + lv.state()), false);
        return 1;
    }

    /** The nearest living Leviathan within 160 blocks, or null (and a failure said). */
    private static com.jams.relicforge.entity.Leviathan nearestLeviathan(CommandContext<CommandSourceStack> c, ServerPlayer player) {
        com.jams.relicforge.entity.Leviathan best = null;
        for (var h : player.serverLevel().getEntitiesOfClass(com.jams.relicforge.entity.Leviathan.class,
                player.getBoundingBox().inflate(160), com.jams.relicforge.entity.Leviathan::isAlive)) {
            if (best == null || h.distanceToSqr(player) < best.distanceToSqr(player)) best = h;
        }
        if (best == null) c.getSource().sendFailure(Component.literal("No Leviathan within 160 blocks"));
        return best;
    }

    private static int leviathanInfo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var lv = nearestLeviathan(c, player);
        if (lv == null) return 0;
        int[] l = lv.lair();
        String where = l == null ? "free (called up)" : "lair at region " + l[0] + " " + l[1] + " (epoch " + l[2] + ")";
        String target = lv.getTarget() == null ? "none" : lv.getTarget().getName().getString();
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "%s at %s, %.0f blocks away: health %.0f/%.0f, %d links; %s; %s; target %s",
                lv.title().getString(), lv.blockPosition().toShortString(), lv.distanceTo(player), lv.getHealth(), lv.getMaxHealth(),
                lv.links(), lv.state(), where, target)), false);
        return 1;
    }

    private static int leviathanMove(CommandContext<CommandSourceStack> c, String move) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var lv = nearestLeviathan(c, player);
        if (lv == null) return 0;
        if (!lv.start(player.serverLevel(), move, player)) {
            c.getSource().sendFailure(Component.literal("No move called " + move + " (" + com.jams.relicforge.core.backrooms.boss.BossSheet.LeviathanMoves.ALL + ")"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(move + ": started" + (player.isCreative() ? " (it may drop you as a target in creative)" : "")), false);
        return 1;
    }

    private static int leviathanStage(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var lv = nearestLeviathan(c, player);
        if (lv == null) return 0;
        if (!lv.forceStage()) {
            c.getSource().sendFailure(Component.literal("It's at its last stage (2)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Its health drops past the next line: it changes stage on its next tick"), false);
        return 1;
    }

    private static int leviathanKill(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var lv = nearestLeviathan(c, player);
        if (lv == null) return 0;
        String title = lv.title().getString();
        lv.killFor(player);
        c.getSource().sendSuccess(() -> Component.literal("Killed " + title + " for you"), false);
        return 1;
    }

    private static int leviathanClear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var all = player.serverLevel().getEntitiesOfClass(com.jams.relicforge.entity.Leviathan.class, player.getBoundingBox().inflate(256));
        for (var lv : all) lv.discard();
        c.getSource().sendSuccess(() -> Component.literal("Removed " + all.size() + " Leviathan(s)"), false);
        return all.size();
    }

    private static int backroomsKit(CommandContext<CommandSourceStack> c, String level, int count) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var sheet = com.jams.relicforge.core.backrooms.boss.BossSheet.of(level);
        if (sheet == null) {
            c.getSource().sendFailure(Component.literal("No Department Head's level called " + level));
            return 0;
        }
        List<String> gave = new ArrayList<>();
        giveById(player, net.minecraft.resources.ResourceLocation.tryParse(sheet.material()), 4, gave);
        giveById(player, RelicForge.id("requisition_" + level), 2, gave);
        // As if its boss fell today: the badge and relics under one title.
        long seed = player.getRandom().nextLong();
        int number = sheet.titleNumber(seed);
        give(player, com.jams.relicforge.item.BossKeepsakeItem.badge(
                Component.translatable("entity.relicforge.department_head." + sheet.role(), number), sheet.level(), player.server));
        String title = String.format(Locale.ROOT, sheet.title(), number);
        int relics = 0;
        for (int i = 0; i < count; i++) {
            RelicGenome g = RelicContent.generator().generate(sheet.relic(), com.jams.relicforge.core.random.Seeds.combine(seed, i), Set.of(), sheet.origin());
            if (g == null) continue;
            ItemStack stack = RelicNbt.toStack(g.withLevel(1));
            com.jams.relicforge.item.RelicItem.setProvenance(stack, title);
            give(player, stack);
            relics++;
        }
        int r = relics;
        c.getSource().sendSuccess(() -> Component.literal("Kit for " + title + ": " + String.join(", ", gave) + ", a name badge, " + r + " "
                + sheet.relic().id() + " relic(s) of " + sheet.origin()), false);
        return 1;
    }

    /** Gives {@code n} of a registered item (noted in {@code gave}); nothing if there's no such item. */
    private static void giveById(ServerPlayer player, net.minecraft.resources.ResourceLocation id, int n, List<String> gave) {
        var it = id == null ? null : net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id);
        if (it == null || it == net.minecraft.world.item.Items.AIR) return;
        give(player, new ItemStack(it, n));
        gave.add(n + " " + id);
    }

    private static final String[] SHIFT_NAMES = {"Clocked in", "Late", "After hours", "Night shift", "Lights out"};

    /** rf473: your Overtime: how long you've been in, the shift that makes it, and when the next one starts. */
    private static int backroomsOvertime(CommandContext<CommandSourceStack> c, int minutes) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (minutes >= 0) com.jams.relicforge.backrooms.OvertimeClock.set(player, minutes * 1200L);
        long ticks = com.jams.relicforge.backrooms.OvertimeClock.ticks(player);
        int shift = com.jams.relicforge.core.backrooms.Overtime.shift(ticks);
        String next = shift + 1 < com.jams.relicforge.core.backrooms.Overtime.SHIFTS
                ? String.format(Locale.ROOT, ", %s at %d min", SHIFT_NAMES[shift + 1], com.jams.relicforge.core.backrooms.Overtime.start(shift + 1) / 1200)
                : "";
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "Overtime %.1f min: %s (shift %d)%s. Counts inside, not in creative; drains 2x outside; death wipes it.",
                ticks / 1200.0, SHIFT_NAMES[shift], shift, next)), false);
        return 1;
    }

    private static int backroomsNoise(CommandContext<CommandSourceStack> c, int value) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!com.jams.relicforge.backrooms.LibraryNoise.library(player.level())) {
            c.getSource().sendFailure(Component.literal("Only in the Library: /relicforge backrooms go library"));
            return 0;
        }
        if (value >= 0) com.jams.relicforge.backrooms.LibraryNoise.set(player, value);
        double m = com.jams.relicforge.backrooms.LibraryNoise.meter(player);
        double reach = Math.max(com.jams.relicforge.core.backrooms.boss.Hearing.TOUCH,
                (m - com.jams.relicforge.core.backrooms.boss.Hearing.NEAR) / com.jams.relicforge.core.backrooms.boss.Hearing.PER_BLOCK);
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Noise %.1f/100: the Archivist hears you from %.1f blocks%s",
                m, reach, player.isCreative() || player.isSpectator() ? " (but not in creative or spectator: the meter stays 0)"
                        : value >= 0 ? " (it drains 1 a tick)" : "")), false);
        return 1;
    }

    /** rf281: a floor's Lost Property two blocks in front of you, anywhere, to open and test. */
    private static int backroomsLostProperty(CommandContext<CommandSourceStack> c, String level) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        com.jams.relicforge.core.backrooms.FloorStock.Floor floor = com.jams.relicforge.core.backrooms.FloorStock.of(level);
        if (floor == null) {
            c.getSource().sendFailure(Component.literal("No floor called " + level));
            return 0;
        }
        net.minecraft.core.Direction facing = player.getDirection();
        net.minecraft.core.BlockPos pos = player.blockPosition().relative(facing, 2);
        player.serverLevel().setBlock(pos, com.jams.relicforge.registry.ModBlocks.LOST_PROPERTY.get().of(floor, facing.getOpposite()), 3);
        c.getSource().sendSuccess(() -> Component.literal("Lost Property for the " + level + " at " + pos.toShortString()), false);
        return 1;
    }

    private static int backroomsPiece(CommandContext<CommandSourceStack> c, String id) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        com.jams.relicforge.core.backrooms.BackroomsLayout layout = com.jams.relicforge.backrooms.Backrooms.layout();
        if (!com.jams.relicforge.backrooms.Backrooms.lobby(player.level()) || layout == null) {
            c.getSource().sendFailure(Component.literal("Go in first: /relicforge backrooms (set pieces are in the Lobby)"));
            return 0;
        }
        if (com.jams.relicforge.core.backrooms.Pieces.byId(id) == null) {
            c.getSource().sendFailure(Component.literal("No set piece called " + id));
            return 0;
        }
        int span = com.jams.relicforge.core.backrooms.BackroomsLayout.SPAN;
        int rx0 = Math.floorDiv(player.getBlockX(), span), rz0 = Math.floorDiv(player.getBlockZ(), span);
        for (int r = 0; r <= 24; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int ep = com.jams.relicforge.backrooms.BackroomsLevels.epochs("lobby").epoch(rx0 + dx, rz0 + dz);
                    for (com.jams.relicforge.core.backrooms.BackroomsLayout.Placed p : layout.placements(rx0 + dx, rz0 + dz, ep)) {
                        if (p == null || !p.piece().id().equals(id)) continue;
                        int[] at = p.piece().showcase(p.ctx());
                        player.stopRiding();
                        player.fallDistance = 0;
                        player.teleportTo(at[0] + 0.5, at[1], at[2] + 0.5);
                        c.getSource().sendSuccess(() -> Component.literal(id + " at " + at[0] + " " + at[1] + " " + at[2]), false);
                        return 1;
                    }
                }
            }
        }
        c.getSource().sendFailure(Component.literal("No " + id + " within 24 regions"));
        return 0;
    }

    /** Five minutes between /relicguide copies per player, by server tick. */
    private static final int GUIDE_COOLDOWN = 5 * 60 * 20;
    private static final java.util.Map<java.util.UUID, Integer> GUIDE_GIVEN = new java.util.concurrent.ConcurrentHashMap<>();

    private static int lootBudget(CommandContext<CommandSourceStack> c) {
        net.minecraft.server.level.ServerLevel level = c.getSource().getLevel();
        net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(c.getSource().getPosition());
        double size = com.jams.relicforge.config.ServerConfig.chunkBudgetSize();
        double budget = com.jams.relicforge.loot.ChunkRelicBudget.budget(level, pos);
        boolean on = com.jams.relicforge.config.ServerConfig.chunkBudget();
        c.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "Chunk %d, %d relic budget: %.2f / %.0f (odds x%.2f)%s", pos.getX() >> 4, pos.getZ() >> 4, budget, size,
                com.jams.relicforge.loot.ChunkRelicBudget.share(level, pos), on ? "" : " [off in server config]")), false);
        return 1;
    }

    private static int lootBudgetRefill(CommandContext<CommandSourceStack> c) {
        net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(c.getSource().getPosition());
        com.jams.relicforge.loot.ChunkRelicBudget.refill(c.getSource().getLevel(), pos);
        c.getSource().sendSuccess(() -> Component.literal("Chunk relic budget refilled."), false);
        return 1;
    }

    private static int lootTest(CommandContext<CommandSourceStack> c, int rolls) throws CommandSyntaxException {
        CommandSourceStack src = c.getSource();
        String table = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "table").toString();
        net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(src.getPosition());
        var resolved = com.jams.relicforge.loot.ChestLootModifier.resolve(src.getLevel(), pos, table);
        if (resolved.isEmpty()) {
            src.sendSuccess(() -> Component.literal(table + ": not a chest Relicforge adds to (no rule names it and it isn't under chests/)"), false);
            return 0;
        }
        var r = resolved.get();
        double mult = com.jams.relicforge.config.ServerConfig.chestLootMultiplier();
        java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
        com.jams.relicforge.core.random.SeededRandom rng = new com.jams.relicforge.core.random.SeededRandom(src.getLevel().getRandom().nextLong());
        int none = 0;
        for (int i = 0; i < rolls; i++) {
            var roll = com.jams.relicforge.core.drop.ChestLoot.roll(r.tier(), rng, mult);
            if (roll.isPresent()) counts.merge(roll.get().kind().name().toLowerCase(Locale.ROOT) + " " + roll.get().rarity().id(), 1, Integer::sum);
            else none++;
            for (String u : com.jams.relicforge.core.drop.ChestLoot.rollUtility(r, rng, mult)) counts.merge("utility " + u, 1, Integer::sum);
        }
        int empty = none;
        src.sendSuccess(() -> Component.literal(table + ": tier " + r.tier().id() + " (" + r.reason() + ")"
                + (r.affinity().isEmpty() ? "" : ", affinity " + r.affinity())
                + (com.jams.relicforge.config.ServerConfig.chestLoot() ? "" : " [chestLoot is off in the server config]")), false);
        src.sendSuccess(() -> Component.literal(rolls + " rolls (x" + mult + "): nothing from relics/artifacts/shards " + empty), false);
        counts.forEach((k, v) -> src.sendSuccess(() -> Component.literal("  " + k + ": " + v), false));
        return 1;
    }

    private static int guide(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer p = c.getSource().getPlayerOrException();
        // One copy at a time, so the command can't be used to flood the world with books.
        if (p.getInventory().contains(new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.SMITHS_GUIDE.get()))) {
            c.getSource().sendFailure(Component.translatable("message.relicforge.guide.have"));
            return 0;
        }
        // And a wait between copies, so dropping the book and asking again can't either (rf310).
        int now = p.server.getTickCount();
        Integer last = GUIDE_GIVEN.get(p.getUUID());
        if (last != null && now - last < GUIDE_COOLDOWN && now >= last && !p.isCreative()) {
            int secs = (GUIDE_COOLDOWN - (now - last) + 19) / 20;
            c.getSource().sendFailure(Component.translatable("message.relicforge.guide.wait", secs));
            return 0;
        }
        GUIDE_GIVEN.put(p.getUUID(), now);
        com.jams.relicforge.workshop.WorkshopEvents.giveGuide(p);
        c.getSource().sendSuccess(() -> Component.translatable("message.relicforge.guide.given"), false);
        return 1;
    }

    /**
     * Writes every hidden Smith's Guide page into these players' books (rf417, Jams): each advancement a page waits on is
     * granted, so the pages stay written in like ones found in play.
     */
    private static int guideUnlock(CommandContext<CommandSourceStack> c, java.util.Collection<net.minecraft.server.level.ServerPlayer> players) {
        java.util.Set<String> ids = com.jams.relicforge.core.guide.GuideBook.get().unlocks();
        int granted = 0;
        for (net.minecraft.server.level.ServerPlayer p : players) {
            for (String unlock : ids) {
                // Create integration: a page for another mod's parts is granted only where that mod is installed.
                String mod = com.jams.relicforge.core.guide.GuidePage.modOf(unlock);
                if (mod != null && !net.minecraftforge.fml.ModList.get().isLoaded(mod)) continue;
                String id = com.jams.relicforge.core.guide.GuidePage.afterMod(unlock);
                if (id == null) continue;
                // rf490: a named alloy's page waits on having made it.
                if (id.startsWith(com.jams.relicforge.core.guide.GuidePage.ALLOY_UNLOCK)) {
                    String alloy = id.substring(com.jams.relicforge.core.guide.GuidePage.ALLOY_UNLOCK.length());
                    if (com.jams.relicforge.artifact.AlloyBook.found(p).contains(alloy)) continue;
                    com.jams.relicforge.artifact.AlloyBook.made(p, alloy);
                    granted++;
                    continue;
                }
                // Mid-game E1: "advancement#criterion" waits on that one criterion (a torn page read).
                int hash = id.indexOf('#');
                String criterion = hash < 0 ? null : id.substring(hash + 1);
                net.minecraft.advancements.Advancement a = p.server.getAdvancements().getAdvancement(
                        new net.minecraft.resources.ResourceLocation(hash < 0 ? id : id.substring(0, hash)));
                if (a == null) continue;
                net.minecraft.advancements.AdvancementProgress progress = p.getAdvancements().getOrStartProgress(a);
                if (criterion != null) {
                    net.minecraft.advancements.CriterionProgress cp = progress.getCriterion(criterion);
                    if (cp == null || cp.isDone()) continue;
                    p.getAdvancements().award(a, criterion);
                    granted++;
                    continue;
                }
                if (progress.isDone()) continue;
                for (String c2 : progress.getRemainingCriteria()) p.getAdvancements().award(a, c2);
                granted++;
            }
        }
        int pages = ids.size(), done = granted, who = players.size();
        c.getSource().sendSuccess(() -> Component.translatable("message.relicforge.guide.unlocked", who, done, pages), true);
        return Math.max(1, granted);
    }

    /** Each relic in the core and the purposes it serves. */
    private static int emblemPurposes(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        SpatialCore core = SpatialCore.get(player).orElse(null);
        if (core == null) return 0;
        for (int seat : core.seats()) {
            com.jams.relicforge.core.relic.RelicGenome g = core.genome(seat);
            java.util.List<String> ps = RelicContent.purposes().purposesOf(g, RelicContent.pool());
            String where = (com.jams.relicforge.core.emblem.Seats.slot(seat) + 1) + (core.timeLocked(seat) ? "." + (com.jams.relicforge.core.emblem.Seats.member(seat) + 1) : "");
            c.getSource().sendSuccess(() -> Component.literal(where + " " + g.name() + ": " + (ps.isEmpty() ? "unaligned" : String.join(", ", ps))), false);
        }
        return 1;
    }

    /**
     * Binds up to six of the core's plain relics that serve {@code purpose} into an emblem, put in the first of their slots.
     * A test stand-in for the Concord (Emblems step 3), which will bind them for real.
     */
    private static int emblem(CommandContext<CommandSourceStack> c, String purpose, String grade) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        SpatialCore core = SpatialCore.get(player).orElse(null);
        if (core == null) return 0;
        java.util.List<Integer> slots = new java.util.ArrayList<>();
        java.util.List<ItemStack> members = new java.util.ArrayList<>();
        for (int s = 0; s < SpatialCore.SLOTS && members.size() < com.jams.relicforge.core.emblem.Seats.MEMBERS; s++) {
            if (core.isEmblem(s)) continue;
            int seat = com.jams.relicforge.core.emblem.Seats.first(s);
            com.jams.relicforge.core.relic.RelicGenome g = core.genome(seat);
            if (g == null || !RelicContent.purposes().serves(g, purpose, RelicContent.pool())) continue;
            slots.add(s);
            members.add(core.getSlot(s).copy());
        }
        String why = com.jams.relicforge.item.EmblemNbt.refusal(members, purpose);
        if (why != null) {
            c.getSource().sendFailure(Component.literal("Can't bind a " + purpose + " emblem (" + why + "): " + members.size() + " relics in the core serve it"));
            return 0;
        }
        for (int s : slots) core.setSlot(s, ItemStack.EMPTY);
        core.setSlot(slots.get(0), com.jams.relicforge.item.EmblemNbt.toStack(purpose, com.jams.relicforge.core.emblem.EmblemRules.Grade.byName(grade), members));
        c.getSource().sendSuccess(() -> Component.literal("Bound " + members.size() + " relics into a " + purpose + " emblem in slot " + (slots.get(0) + 1)), false);
        return 1;
    }

    /**
     * A made-up emblem (Emblems step 5): {@code members} fresh relics of {@code rarity} that serve {@code purpose} (or a
     * random purpose), bound at {@code grade} in gold. It goes into the core's first free slot, or the inventory.
     */
    private static int emblemDemo(CommandContext<CommandSourceStack> c, String purpose, int members, String grade, String rarity) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var purposes = RelicContent.purposes();
        if (purpose.equals("random")) {
            var all = purposes.all();
            if (all.isEmpty()) {
                c.getSource().sendFailure(Component.literal("No purposes are loaded"));
                return 0;
            }
            purpose = all.get(player.getRandom().nextInt(all.size())).id();
        }
        if (purposes.get(purpose).isEmpty()) {
            c.getSource().sendFailure(Component.literal("No purpose \"" + purpose + "\" (try /relicforge emblem demo random)"));
            return 0;
        }
        Rarity rank;
        try {
            rank = Rarity.valueOf(rarity.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("No rarity \"" + rarity + "\""));
            return 0;
        }
        java.util.List<RelicGenome> picked = com.jams.relicforge.core.emblem.DemoEmblems.pick(RelicContent.generator(), purposes, RelicContent.pool(),
                purpose, members, rank, player.getRandom().nextLong());
        if (picked.size() < com.jams.relicforge.core.emblem.EmblemRules.MIN_MEMBERS) {
            String p = purpose;
            c.getSource().sendFailure(Component.literal("Couldn't roll enough " + rarity + " relics that serve " + p));
            return 0;
        }
        java.util.List<ItemStack> stacks = new java.util.ArrayList<>();
        for (RelicGenome g : picked) stacks.add(RelicNbt.toStack(g));
        ItemStack emblem = com.jams.relicforge.item.EmblemNbt.toStack(purpose, com.jams.relicforge.core.emblem.EmblemRules.Grade.byName(grade), stacks, "minecraft:gold_ingot");
        Component name = emblem.getHoverName();
        SpatialCore core = SpatialCore.get(player).orElse(null);
        int free = -1;
        if (core != null) for (int s = 0; s < SpatialCore.SLOTS && free < 0; s++) if (core.getSlot(s).isEmpty()) free = s;
        if (free >= 0) {
            core.setSlot(free, emblem);
            int slot = free;
            c.getSource().sendSuccess(() -> Component.literal("Put ").append(name).append(" (" + picked.size() + " relics) in core slot " + (slot + 1)
                    + ": rest on it in the radial menu to open its fan"), false);
        } else {
            if (!player.getInventory().add(emblem)) player.drop(emblem, false);
            c.getSource().sendSuccess(() -> Component.literal("Gave you ").append(name).append(" (" + picked.size() + " relics): your core is full"), false);
        }
        return 1;
    }
}
