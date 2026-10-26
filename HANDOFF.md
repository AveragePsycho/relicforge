# Relic Forge: handoff

How things stand, what's next, and what you need to know to pick it up. The full design
reference is `DESIGN.md`, in the repo root and in the project as `claude/relicforge-design.md`.

## The project

- A Minecraft 1.20.1 Forge mod (Forge 47.4.23, Mojang mappings, Lodestone 1.20.1-1.6.4.1.257 for
  particles). Mod id `relicforge`, package `com.jams.relicforge`, author Jams.
- It recreates the relic power system from the book *Discount Dan's Backroom Bargains*.
  - Relics drop from slain creatures and grant powers.
  - They can be forged together into new relics, and they level up by sacrificing other relics.
- Everything is as procedural as possible. Canon powers from the book should emerge from the
  rules as easter eggs; they are not hard-coded.
- The user cares about two things above all:
  - polish, with every power feeling visually distinct;
  - 3D models over 2D sprites.
- State (2026-10-25, P14a): master is past **rf554** (rf numbers are per thread and move fast: `git log --oneline` is the
  truth). About 2,200 main sources and 310 test classes; the core suite is ~1,985 tests. Nothing since the IK work has
  been playtested in game unless a note says so.
- Latest whole-mod audit: `/mnt/project-files/polish/audit-2026-10-25/` (area reports + `thread-briefs.md`, fix packages
  P1-P14). Older ones: `polish/state-of-the-mod-2026-10-16.md`, `polish/polish-plan.md`.

## Where the code lives

- GitHub `AveragePsycho/relicforge`, branch `master`, is the source of truth. Jams pulls it in IntelliJ and plays
  from a CurseForge instance; threads work in a fresh cloud clone and push to master when done.
- Shared project folder `/mnt/project-files/`: designs, previews, audits, and the real Forge jars in `build-jars/`.

**Layout:**
- `core/` is pure Java with no Minecraft imports. It holds everything that decides what something
  *is*: relic genomes, axes, fusion, bearer rules, and the Facsimile's body, pose and AI decisions.
  This is the part the unit tests cover.
- Everything else is the Minecraft layer: registration, entities, NBT, networking and rendering.
- Randomness always comes from `SeededRandom` and `Seeds`, never `java.util.Random` or
  `hashCode`, so client and server agree.
  - Exception: `Hold` takes a `java.util.Random` seeded per entity. It runs on the server only.
- Data-driven pools live in `src/main/resources/data/relicforge/relicforge/`: `delivery`,
  `element`, `form`, `modifier`, `motif`, `payload`, `synergies`, and `facsimile/<slot>/`.
- rf58 packages: `rite/` (rite dispatch; rf63 adds the hourglass, waygate, tempest and dominion services), `realm/` (fold realms), `summon/` (thralls), `dimension/`
  (our dimensions and portal-less travel, shared with the Backrooms work), `panel/` + `client/panel/` (relic panels, rf83; the ossuary is a panel page now).
- Generator scripts live in `tools/`.
  - `gen_facsimile.py` writes every Facsimile part JSON, the atlas
    `textures/entity/facsimile.png` and `FacsimileAtlas.java`. Edit parts there, never in the JSON.
    It is deterministic: rerunning it leaves the atlas byte-identical unless materials change.
  - Also: `gen_conjured_models.py`, `gen_particles.py`, `gen_effect_icons.py`.

## How verification works (no Minecraft classpath in the sandbox)

1. **Core tests:** compile the mod and `src/test` against `/mnt/project-files/build-jars/jars/*.jar` plus
   `junit-platform-console-standalone-1.10.2.jar` (`--release 17`), then `java -jar junit-platform-console-standalone-1.10.2.jar
   execute -cp <classes>:src/main/resources:<jars> --scan-classpath` from the repo root (recipe in `build-jars/README.md`).
   One Vintage `VersionFeatureTest` init error comes from a Forge jar on that classpath, not from the mod.
2. **Minecraft-facing code:**
   - **Preferred:** `tools/compile_check.sh` compiles the whole mod against the real Forge jars in
     `/mnt/project-files/build-jars/jars/` with `--release 17`. Always pass `--release 17` to any
     javac you run: the sandbox javac is 21 and accepts Java 21 syntax that Gradle's Java 17 build
     rejects (rf145: an `instanceof ItemStack stack` on an `ItemStack` broke Jams's build).
   - Older fallback without the jars:
   - Run a full javac into `/tmp/jfull.txt`:
     `javac -nowarn -Xmaxerrs 100000 -d /tmp/jfo $(find src/main/java -name '*.java') > /tmp/jfull.txt 2>&1`
   - Then run `python3 $S/scan.py`. It reports only errors that involve the mod's own symbols;
     Minecraft symbols are expected to be missing.
   - The full run sometimes drops files. For a new file, compile it alone with
     `-sourcepath src/main/java` and grep for unresolved mod symbols.
   - Minecraft API names and signatures can't be compiled here. Check them by knowledge, and have a
     review subagent double-check them.
   - The sandbox javac does not attribute method bodies once Minecraft types are missing, so it
     can't catch body-level errors. In particular, when you add an enum constant (for example
     `PowerExplainer.Section.ROLE` in rf29, which broke the build), grep every `switch` over that
     enum on the device. A switch expression must cover every constant.
3. **Review subagent:** run one after each big step. It has caught real bugs every time: compile
   errors, goal-tick gating, and exploits.
4. **Visual checks:** offline renders.
   - `$S/body/Walk2.java` simulates a body walking through a voxel world (tunnel, cave, stairs, flat)
     with hands, reach and attack moves. Options: `-Dworld`, `-Dmove=BLADE|GRAB|LUNGE|SPIT|BROOD`,
     `-Daim`, `-DaimDist`, `-Dticks`, `-Devery`.
   - `still.py` and `gif2.py` in `$S/body` turn the output into PNGs and GIFs.
   - `$S/flex/Stress.java` measures the "hung foot" rate over 400 random bodies.
5. **The user's own build:** the user compiles and plays. Nothing since the IK work has been tested
   in-game yet.

## Commit workflow (rf223)

GitHub `AveragePsycho/relicforge` (branch `master`) is the source of truth.
1. Fetch master first and merge it in (Jams and other threads push to master all the time).
2. Make the change, run the compile check and the core tests, append to this file and DESIGN.md.
3. Commit as `rfNNN: summary` and push straight to `master` when done (Jams's standing rule); Jams pulls in IntelliJ.

Keep `DESIGN.md` updated with every feature: it's the user's reference.

## For server admins (rf295)

Three dials, from coarse to fine. Nothing here needs a client change.

**Server config**, per world in `serverconfig/relicforge-server.toml` (ship defaults for a modpack in
`defaultconfigs/relicforge-server.toml`). Code: `config/ServerConfig.java`.
- `backrooms.entry` (true): accidental falls into the Backrooms. Off stops all of them; `/relicforge backrooms` still works.
- `backrooms.noclipChance` (0.06 per suffocation hurt), `voidChance` (0.10 per void hurt),
  `dragOnKillChance` (0.25 per Facsimile kill), `dragOnGrabChance` (0.06 per grab squeeze).
- `annex.enabled` (true): Breaches open into the Annex.
- `spawning.facsimileSpawnRate` (1.0, 0 to 1): share of natural Facsimile spawns kept (`config/SpawnRates`).
  Placed Facsimiles (Backrooms, bosses, eggs, commands) are untouched.
- `spawning.bearerSpawnMultiplier` (1.0, 0 to 10): multiplies the relic-bearer roll in `bearer/BearerEvents`.
- `dome.wall` (true) and `dome.wallRadius` (15000): the overworld's real wall (rf333, `dome/`). Off keeps the older sky that travels with you and builds no wall; walls already built stay. Change the radius before anyone travels that far. Stair pillars (rf334, `dome/Pillar`, going down to a Boiler Rooms door in about a third, rf335) and Backrooms leaks (rf335, `dome/Leak`, doorways into their own level) drop players into the Backrooms when Backrooms accidents are on. The band above the build limit is painted concrete (rf335, `dome/BandPaint`), not screens.
- `loot.chestLoot` (true) and `loot.chestLootMultiplier` (1.0, 0 to 10): relics, artifacts, shards and utility artifacts in
  every mod's chests (rf364). Lower the multiplier with Lootr-style per-player chests. Which chests and how good they are:
  the datapack's `relicforge_chest_loot` files (below).
- `loot.chunkBudget` (true), `loot.chunkBudgetSize` (8 points) and `loot.chunkBudgetMinutesPerPoint` (10): the per-chunk
  relic budget against mob farms (rf374). `/relicforge loot budget [refill]` shows or refills the chunk you stand in.
- `pvp.backrooms` (true): players can hurt each other in every Backrooms level and the Abyss, even with `pvp=false` in
  server.properties (rf492: the mod turns the server's switch on at start and refuses blows elsewhere itself).
  `pvp.elsewhere` (false): off, no PvP anywhere else even with `pvp=true`; on, server.properties decides there.
  `pvp.lairs` (false): PvP inside a Department Head's room (or the Leviathan's) while its fight is on.
  `pvp.arrivalGrace` (15 s) and `pvp.research` (true): player kills as research deeds. `/relicforge pvp standing|test`.
- `chunkHolds.maxHeldChunksPerPlayer` (45, 0: no cap): one per-player budget for everything that keeps chunks loaded
  with nobody near (rf559): Anchors, an open Gatehouse's twin, a Lodestar tear's bearing and landing, a Mythic Warband's
  banner, 9 chunks each. Anchors keep `runeworksLimits.maxAnchorsPerPlayer` on top. `chunkHolds.ownerIdleDays` (14,
  0: never): Anchors and Warband holds of a player not online that long let go, and hold again when they're back.
  `chunkHolds.warbandHolds` (true). `runeworksLimits.maxGrandWorksPerPlayer` now defaults to 12 (an existing
  `relicforge-server.toml` keeps the 0 it was written with: set it by hand).
- `/relicforge works list [player]`, `works anchors` (every chunk hold by owner, chunks used, last online) and
  `works sleep|wake <player>` (none of their works run and their holds let go). Code: `command/WorksCommand`, `rune/WorksAdmin`.
The Backrooms switch and chances are read by `Backrooms`/`BackroomsEvents` (rf318; the switch also shuts seepage
doors, and never stops Slip Stream or `/relicforge backrooms`). The Annex switch is read by
`blight/annex/Breaches` (rf303): off, Breach Gates won't open, reopen or let anyone in; anyone inside can still leave.

**Game rules** (`/gamerule`, saved with the world):
- `relicforgeBlightSpread` (true): wounds from blighted creatures spread the Blight.
- `relicforgeBlightHives` (true): Hives grow and spread on their own. `relicforgeBlightMaxHives`: most Hives within 512 blocks.
- `relicforgeBlightTakeovers` (true): Hives take over villages, mineshafts and lone trees in their territory (rf304).
- `relicforgeBlightHegemons` (true): Hegemons appear on their own.
- `relicforgeSkyPowers` (true): relic powers that change weather and time.
- `relicforgeSingularMythics` (false): each Mythic relic exists once per world.

**Datapacks** (override the same paths under `data/relicforge/`):
- `forge/biome_modifier/*_facsimile*_spawns.json`: where and how often each Facsimile kind spawns.
- `relicforge_bearers/default.json`: which mobs carry relics, base and max chance, per-dimension and per-mob odds.
- `loot_modifiers/{relic,artifact}_drops.json`: relic and artifact drop rates.
- `relicforge/rune_trap_site/*.json`: where worldgen rune traps appear (`/relicforge trap` to test).
- `tags/dimension/blight_hives.json` (vanilla three + Backrooms levels) and `blight_free.json` (empty): which
  dimensions Hives may take root in (rf304). Other mods' dimensions get none unless added.
- `tags/entity_types/blight_immune.json` and `keeps_relics.json`; `relicforge/*` holds every relic part as data.

Optional mods: Curios (worn artifacts in its slots) and Better Combat (conjured weapon movesets);
both are declared optional in `mods.toml`. Forge 47.4 or newer is required.

## What's built (by area)

1. **Relic core:** genome made of axes (delivery, payload, motif, modifier, element, form, all
   tag-gated), rarities, generation, forging/fusion with a per-world salt, and failure smells.
2. **Spatial Core:** ten relic slots, Mana and Stamina, a radial menu, casting (toggles and
   channels), and the equip screen with its sacrifice altar.
3. **Effect runtime:** afflictions and payoffs, projectiles, terrain, motifs, composed payloads
   and motifs, and datapack axis pools.
4. **Visuals:** Lodestone particles derived from the genome, element sprites, solid geometry,
   sounds, screen shake and flashes.
5. **Forge station:** the block, with a player-controlled mana dial.
6. **Progression:** sacrifice levelling, shard drops (a global loot modifier), shard combination,
   and variant health (a separate pool that maps back to vanilla HP).
7. **Deeper systems:**
   - touch powers as charged strikes;
   - six more deliveries;
   - conjuration (the form axis: weapons, throwables, traps, structures);
   - relic bearers: any mob can carry and cast relics, with control effects in player-safe
     versions.
8. **The Facsimile:** a body-horror mob rolled from datapack "chunks". Details below.
- **Debug commands:** see the end of `DESIGN.md` (`/relicforge generate|relic|fuse|bearer|inspect|…`).

## The Facsimile in detail (recent work: rf20 to rf24)

**Body** (`BodyGenome`, `BodyGenerator`, `BodyAssembly`, `BodyStats`):
- Parts come in slots: plan, torso, head, arm, leg, growth, skin, gait, quirk. They're tag-gated
  like relic axes, and left and right limbs can mismatch.
- Parts carry stats, relic affinities and attacks.
- Stats are mini-boss level (base 44 health, 6 attack, 2 armour). Health scales with size squared.

**Rendering** (`FacsimileModel`):
- Each bone's cubes are drawn from `Mat4` frames in body space.
- Body space: pixels, Y up, the body faces -Z, its left is -X. Rotations are applied in the order
  Rz·Ry·Rx, in degrees. 3×3 rotations are row-major `double[9]`.
- `BodyFrame` converts between world and body space using `R_y(180-yaw)`.

**Inverse kinematics** (client only; everything on the client goes through
`BodyPose.Rigging.build(body)`):
- `LimbRig`: feet planted in the world.
  - Group stepping, with a tail-to-head wave for centipedes.
  - Per-gait character: glide skates, limp scrapes its bad leg, offbeat varies every step.
  - A foot in the air never passes through the ground.
  - Limbs can be held up off the ground.
- `BodyFit`: the body's height, pitch and roll come from its feet, with a reach band so no
  planted foot hangs. Mismatched legs make it sink and lean.
- Segment flex: a centipede bends at each joint, up to 50°.
- `LimbIK`: exact two-bone and three-bone (zigzag) solves; FABRIK for longer chains.
- `HandRig`: a biped's free hands brace on walls and ceilings in tight spaces, and never go
  through the floor.
- `Reach`:
  - hands go for prey that's just out of reach;
  - rushing throws the arms out straight; winding up a relic spreads them wide;
  - each blow uses the other hand, and the body leans in behind it;
  - crawlers and centipedes rear up and claw.
- **Attack tells:** blade raise and sweep, grab spread and close, lamprey neck coil and stretched
  lunge, spit head-rear with the gland swelling, brood sac heaving.

**AI** (server):
- `Hold` (in core) is the freeze state machine for quirks:
  - unseen: holds while watched, with no cap;
  - stare: 3 to 6 s;
  - mirror: windowed movement via `Trail`, caps at 5 s, then lurches;
  - stalker: caps at 4 s, then slinks off, and eventually commits with a scream.
  - Being hurt breaks every hold except unseen's. Every hold is capped at 10 s.
  - Each freeze has a sound tell.
- `FacsimileKit` (in core) chooses moves; `FacsimileCombat` (in the entity package) runs them as a
  goal with wind-up, active and recover phases. Moves: blade, grab, lunge, spit, brood.
  - Grab uses a shared registry so only one Facsimile holds you, with grace afterwards.
  - Brood: at most 3 spawn alive and 8 in total per parent. Spawn are frail, drop nothing, and die
    with the parent.
- New entity `facsimile_spit`, an acid glob (drawn by `client/facsimile/SpitRendering` since rf298).
- Synced state: `BODY` (genome JSON), `STATE` (hold, wind-up and rush flags), `TARGET` (the id of
  what it's after) and `MOVE`/`MOVE_AT` (current move and phase). The client times a move's phase
  from when it received it.

**Quirks:** unseen, stare, owl, mimic, stalker, mirror.

**Spawning:** in the dark Overworld and deep underground.

**Gotchas:**
- `registerGoals` runs from the Mob constructor before field initializers. Fields the goals need
  have to be created lazily; see `combat()`.
- Goals' `canUse` isn't called every tick (only every other tick, based on entity id). Use
  countdowns, not `tickCount % N`.

## rf25 (after the first combat playtest)

The user fought the Facsimiles and the IK is verified. Three fixes:
- **Melee reach** (`core.facsimile.MeleeReach`, `Facsimile.HandsMeleeGoal`, test `MeleeReachTest`):
  the plain blow lands only where its hands reach, measured from the shoulders; never further
  than vanilla's rule. Tune `MeleeReach.SLACK`, `TOUCH`, `HAND` and the 0.97 arm factor.
- **Sounds** (`entity.FacsimileSounds`): the user chose layered vanilla (no new assets). Every cue
  is an enum entry of layers; tune them there. Other options offered and not chosen (yet): custom
  synthesized .ogg files from a `tools/gen_sounds.py`, voices derived from body parts, and a
  silence-and-dread soundscape.
- **Unseen at 3/4 health** (`Hold.breakUnseen`, `UNSEEN_HEALTH`, NBT `UnseenBroken`): only unseen,
  permanent once broken; below 3/4 it fights normally (no freeze, no unseen rush). Two new tests in
  `HoldTest`.
- Not yet tested in game: all three. Check the reach on crawlers and long-armed hunched bodies
  (up to about 2.5 blocks past the hitbox), and how the cues sit in the mix.

**Sandbox note:** this session's device shell would not start, and files more than 7 folders
below a connected folder can't be staged. The user connected `src` itself so `core/facsimile` was
reachable. A JUnit stub runner lives in the scratchpad (`rt.sh`), as before.

## rf26: the upside-down head

Reported in game: the upside-down head floated off its neck and turned the wrong way. Its head
bone was rotated 180 degrees about Z, so the look yaw and pitch ran backwards, and its pivot sat 11 px
up the neck (scaled by the neck's stretch, so a stretched neck left a gap of up to 5 px). Fixed in
`tools/gen_facsimile.py`: an upright `head` bone at the neck top plus a turned `face` child (role
`face`, not animated). `backwards` had the same flaw for pitch and got the same fix. The atlas is
unchanged. Test: `HeadMountTest` (fails on the old parts, passes on the new). Core tests: 53 passing.

## rf27: the Mutant Facsimile (boss)

Design agreed with the user: rare deep spawn plus an effigy ritual; about 2x size; mutates between
stages, has boss-only moves, sheds lesser Facsimiles, a boss bar and presence; drops shards and an
artifact loot-table hook, never its relics. Full description in DESIGN.md.
- Core: `Mutant` (numbers, body, mutations, loot), `FacsimileKit.BOSS` moves (SLAM, LEAP, THROW, ROAR;
  the MOVE byte still fits), `Reach` and `BodyPose` tells for them (arms, lean, a leap's crouch, roar
  head-back). Tests: `MutantTest`; `KitTest` now excludes the boss moves from what parts give.
- Entity: `MutantFacsimile extends Facsimile`. Facsimile gained hooks for it: `computeStats`,
  `rollBody`, `applyStats`, `arm` (protected), `rangeScale`, `castPower`, `castCooldownScale`,
  `isMutant`, `stilled`/`mutating`/`emerging` (STATE bits 3 and 4), `sunk`, `onMoveSeen` (client),
  cue hooks, `loudness`, `becomeShed`. `BearerService.power`/`cooldown` read the cast scales.
- Data: entity tag `keeps_relics`, block tag `roar_breakable`, loot tables `entities/mutant_facsimile`
  and `gameplay/mutant_artifacts` (empty), recipe `mutant_effigy` (uses `forge:partial_nbt` for the
  Rare shard), Facsimile loot now drops remains.
- Not tested in game. Watch for: the leap's arc (`MutantMoves.leap`), shockwave ranges, how often it
  slams, pathing for a 3-wide body, the roar's block breaking, and whether 300 to 420 health is right
  for the gear players have at that depth.

## rf28: three new heads

split, rent and borrowed (see DESIGN.md). In `tools/gen_facsimile.py` (atlas gained `face_half_l`/`_r`;
`FacsimileAtlas.special` names the two player-skin materials). New animator roles `split_l`,
`split_r`, `hinge`; `tongue` and `teeth` bones don't animate. Borrowed faces: `Facsimile.FACE`,
`borrowFace()`, `FacsimileFaceLayer`, `FacsimileModel.renderBorrowed`. Tests: `HeadMountTest` covers the
new heads (seated, turning right, halves parting, lid lifting). Still to check in game: the player-skin
UVs on the side, top and bottom faces (front is the one that matters) and how the split halves read.

## rf29: role axis, phase 1 (core)

- Axes `ROLE`, `BOON`, `TRIGGER` (appended to `AxisType`, so shipped data orders didn't move); entries
  in `DefaultAxisPool` (3 roles weighted 70/15/15, 22 boons, 7 triggers) and shipped as
  `data/relicforge/relicforge/{role,boon,trigger}/`.
- `core.role`: `Roles` (rules: second-role chance 0/0/20/40/60%, compatible pairs, reactive delivery
  exclusions, passive modifiers), `Boons` (each boon's usage, price, magnitude curve and cap), `Triggers`
  (aim, minimum cooldown, low-health and landing thresholds), `RoleProfile` (a relic's reserve share,
  per-use or per-second cost, boon magnitude, trigger cost and cooldown).
- `RelicGenome` gained `roles`, `trigger`, `boon` (old constructors default to active; NBT keys
  `Roles`, `Trigger`, `Boon`, absent on old relics). A pure passive has delivery "" and no payloads or
  motifs; `hasDelivery()`, `isActive()`, `isReactive()`, `isPassive()`, `isHybrid()`.
- Generation rolls roles first (`RelicComposer.rollRoles`, its own seed fork, so active relics roll
  exactly as before), then delivery (filtered for reactives), trigger, boon. Pure passives only take
  modifiers relevant to their boon, and their level shifts are potency or efficiency.
- Fusion: the inputs' most common role leads; from Rare up a compatible second role among the inputs
  joins (hybrids by forging); triggers and boons inherit like other axes.
- Explainer: boon, price and element-rider lines; the reactive line; no cast line for a relic that
  isn't cast. Tooltips show use, boon and trigger. 31 new demo relics (every boon, every trigger, two
  hybrids) with notes describing the phase 2 behaviour.
- Until phase 2: reactive and passive relics roll, drop, forge and explain, but do nothing in play;
  casting one says it isn't cast (`message.relicforge.not_cast`), and bearer mobs never get them.
- Tests: `RoleTest` (7). Core suite: 153 passing (all core test classes now run in the sandbox).

## rf30: role axis, phase 2 (runtime)

User's answers (design questions at the start of phase 2): every movement boon on jump; ore and life
sense as outlines through walls; the lantern as vanilla invisible light blocks.

- **Core (tested, `BoonRuntimeTest`, 7):**
  - `core.role.BoonMotion`: movement numbers (air jump 0.5, dash over 5 ticks, glide fall
    0.08 + 0.5 x (1 - share) blocks a tick, cling slide 0.04, kick-off, 3 clings per airtime).
  - `DashInput`: the double-tap detector and yaw-to-direction.
  - `RoleLoadout`: what a core's ten slots add up to. Working boons (the strongest copy of a
    duplicate works and reserves; the others idle and cost nothing), the combined reserve per pool
    (multiplicative, capped at 75%), the riders, and the reactive slots.
- **Spatial Core:** keeps a `RoleLoadout` (rebuilt in `setSlot`, and on `/reload` through
  `AxisDataLoader.onSync`), per-slot reactive cooldowns (separate from cast cooldowns),
  glide and cling flags, and sprint, landing and movement trackers. `ClientCoreState` keeps its own
  loadout (rebuilt from contents and on axis sync).
- **Server, package `role`:**
  - `BoonService` (ticked from `SpatialCoreEvents`): transient attribute modifiers for the reserves
    (`MULTIPLY_TOTAL` on max Mana and max Stamina) and the stat boons (swiftness, stride, long reach,
    bulwark, and the earth and lightning riders).
  - It also gives quiet effects topped up every second and removed when unequipped (night sight;
    gills and the water rider; fireproof and the fire rider), magnetism (sneak to pause), the ice rider
    (Frost Walker I), the psychic rider (hunters glow), and Stamina for glide and cling, paid each tick
    before the fall is forgiven.
  - `Lantern`: a light block at your head; only ever placed in air, and only its own block is removed.
    Its position is kept in the player's persistent data, so a crash still gets it cleaned up at the
    next login.
  - `BoonEvents`: slow fall and the force rider (`LivingFallEvent`), quarry (`BreakSpeed`, both sides),
    evasion (`LivingAttackEvent`, while moving), thorns, the corrosive rider (real blows only),
    bloodthirst (`PLAYER_ATTACK` only), the blood rider (kills), the void rider (visibility 0.7),
    water walking (both sides, sneak to sink), and clean-up on logout, death and dimension change.
  - `ReactiveService`: the triggers.
    - Struck and element hit come from `LivingDamageEvent` at lowest priority. Element hit means the
      relic's own damage type, or the matching vanilla tag.
    - Block from `ShieldBlockEvent`, and kill from `LivingDeathEvent`.
    - Low health, sprint start and landing are checked in the tick. Landing measures the drop from
      the highest point, so a glide still counts.
    - A firing pays the trigger's cost and starts that slot's cooldown, then fires a tick later
      through `EffectRunner`. The trigger's `Aim` sets the direction: aimed at the source, down at
      your feet, flat ahead, or from the victim. An action-bar line says what answered.
  - `loot/SmeltingTouchModifier`: a global loot modifier that smelts block drops in the item tag
    `relicforge:smelting_touch` (raw metals, ores, sand, cobble...) and gives the furnace's XP.
- **Client:**
  - `BoonInput` (local player tick):
    - Double jump is a fresh press of jump in the air.
    - Glide: hold jump while falling, drifting where you look.
    - Cling: hold jump while coming down against a wall; it slides slowly for a set run. Let go to
      kick off, steered by your look. A cling that ran out needs jump released before the next one.
    - Dash: double-tap back, left or right (forward only in the air, because on the ground that's
      sprint), or the new `key.relicforge.dash` (unbound).
    - The client checks its synced Stamina, spends it locally, and sends `BoonPacket`. The server
      charges the cost and forgives the fall only when it was paid.
  - `SenseRenderer`: see-through outlines (`RelicRenderTypes.SEE_THROUGH_LINES`, no depth test).
    Ores are scanned every half second (closest 320) and tinted by name; creatures are drawn each
    frame (red hostile, green passive, white players).
- **rf31 fix:** the sense outlines were hidden by walls.
  - `NO_DEPTH_TEST` in a render type only skips turning the depth test on, and the level renderer
    leaves it on. `SenseRenderer` now switches it off itself around its own buffer.
  - It also draws at `AFTER_LEVEL`, after Fabulous graphics' layer merge.
  - At `AFTER_LEVEL` the event's pose stack has lost the camera rotation, which left the outlines out
    of place. `SenseRenderer` now builds the view itself from the camera (X rotation, then Y + 180),
    draws camera-relative boxes, and pins the model-view to identity while it draws.
- **Network protocol** is now 5 (`BoonPacket` added).
- **Reviewed** by a subagent (two passes). Fixed:
  - glide that never ran dry;
  - a free fall-damage cancel;
  - the corrosive ping-pong;
  - lanterns left in unloaded chunks;
  - stale loadouts after `/reload`;
  - effects lingering after unequip;
  - smelting touch charring logs.
- **Not yet:** visuals and sounds per boon and trigger (only small vanilla sounds so far), bearers
  carrying reactives and passives, and radial-menu muting. Those are phase 3.

## rf32: role axis, phase 3 (visuals, bearers, menu)

User's answers:
- **Visuals:** a burst on use plus a faint idle shimmer, seen by everyone.
- **Muting:** both reactive and passive relics can be switched off from the radial menu.
- **Bearers:** reactive relics, plus the passives that suit mobs; Facsimiles lean by body.
- **Triggers:** a flash and a sound, with no text.

- **Visuals:**
  - `core.role.BoonCue` lists every moment: DOUBLE_JUMP, DASH, GLIDE, CLING, KICK, EVADE, THORNS,
    BLOODTHIRST, MAGNET, EMBERS, FROST, LANTERN and TRIGGER.
  - It travels as `VfxPacket.Kind.BOON`: strength is the cue; radius is the magnitude, or for TRIGGER
    the trigger's index.
  - The server sends it with `Visuals.boon(level, genome, cue, a, b, r, except)`. Idle cues reach 32
    blocks; the rest reach 72.
  - The client draws it with `client.vfx.BoonVfx`, in the colours of the relic it comes from.
  - Movement cues show at once on the mover's own client (`BoonVfx.local` from `BoonInput`). The
    server sends them to everyone else, excluding the mover; `BoonPacket` now carries a direction for
    this.
  - Glide and cling are sent to others every 4 ticks. Idle cues go out every 10 ticks
    (`BoonService.idle`), and magnet ones only while something is being pulled.
  - Invisible creatures send none.
- **Muting:**
  - `SpatialCore` keeps a muted mask, saved as `Muted` and cleared per slot when that slot's relic
    changes. `RoleLoadout.of(slots, pool, mutedMask)` leaves muted slots out entirely.
  - The mask is synced in `CoreStatePacket`, and `ClientCoreState` rebuilds its loadout when it
    changes. `MutePacket` carries the toggle. The network protocol is now 6.
  - Radial menu: right-click mutes a reactive or passive relic (a cast relic is unequipped instead);
    Shift + right-click always unequips. Muted slots are greyed with a slash. The info line shows
    the boon or trigger and On, Off or Idle.
- **Bearers:**
  - `BearerRules.MOB_BOONS`, and `rolesSuitMob`, which also rules out reactives on sprint or block
    for mobs. `BearerService.usable` allows reactive and passive relics; `option()` won't cast a
    relic that isn't active.
  - `RelicBearer.loadout()` is rebuilt after a datapack reload, and reactive slots have their own
    cooldowns.
  - `bearer.MobRoles` is ticked from `BearerService.tick`. It applies swiftness and bulwark as
    modifiers, fireproof as an effect, glide for non-flyers, and the low-health and landing
    triggers. `fire()` pays the cost × `COST_SCALE`, fires at the bearer's power with the cooldown ×
    `COOLDOWN_SCALE`, and aims the way players' reactives do.
  - Struck, element hit and kill for mobs are dispatched in `ReactiveService`.
  - `BoonEvents` now works for any creature with a loadout: slow fall, evasion (mobs use their own
    motion), thorns, and bloodthirst (`PLAYER_ATTACK` or `MOB_ATTACK`).
  - `MobRoles.clear` takes the modifiers off when a mob is disarmed or re-armed.
  - `Facsimile.arm` adds `BearerRules.facsimileBoonLean(...)` to its affinity.
- **Tests:** `BoonRuntimeTest` has 9 (muting, mob boons, the body lean). Core suite: 162 passing.
- **Reviewed** by a subagent. Fixed: modifiers left on disarmed mobs, mob reactives that could never
  fire, visuals from invisible creatures, NaN directions from clients, flying mobs "landing", and the
  hint wording.

## rf33: depth pass, step 1: one effect language

- **New in `core.compose`:**
  - `Scope`: which relics a rule or modifier applies to, by tag; JSON `"for"`.
  - `RelicTags.of(genome, pool)`: entry ids and their provides, plus `element:`, `role:`,
    `trigger:` and `rarity:` tags, and `relic`.
  - `ProfileModifier`: add or multiply a stat, for cost, cooldown, damage, range, radius, targets,
    stack_duration, stacks_per_hit, threshold, trigger_cooldown, trigger_cost, boon_magnitude and
    reserve.
  - `RuleBook`: rules plus modifiers, `EMPTY` for now.
- **`MotifRule`:** gained a scope (the 3-argument constructor still works), `reachedBy(before,
  after)` and `threshold()`. `Situation` gained `stacks`. `Primitives.WHEN` covers every trigger;
  `LIVE_WHEN` lists the ones the relic runtime fires today.
- **Profile overloads:** `CastProfile.of`, `RoleProfile.of` and `EffectProfile.of` take a
  `(genome, pool, book)` overload. The 2-argument versions use `EMPTY`.
- **Payoffs as data:**
  - `AxisType.PAYOFF` was appended. `DefaultAxisPool` has four payoff entries (one
    stacks_reached rule each), exported to `data/relicforge/relicforge/payoff/`.
  - `core.effect.Payoff` is deleted. The file is still on the device, unused: delete it there.
  - `EffectProfile.payoff()` is now a String id (`hasPayoff()`), with `payoffRules`,
    `cascadeBase`, `cascadeMultiplier(stacks)` and `stacksPerHit` added. `rollPayoff` picks over
    the PAYOFF entries with the same weights and order as before (`payoffsAsRecipesRollExactlyAsBefore`).
  - `AxisJson.problem` requires a payoff to be exactly one stacks_reached rule.
- **Runtime:**
  - `AfflictionService.addStacks` runs the payoff rules on crossing, then the stack rules (three
    deep at most), and keeps the cascade note at the cap.
  - The payoff actions are `consumeStacks`, `cascade`, `freeze`, `rupture` and `amplify`.
    `Afflictions` gained `prisonThaw` and `sunderMultiplier`.
  - `EffectPrimitives` has the new action cases plus `castSelected` (the cast_relic relay).
  - `MotifRuntime.hitMultiplier` runs crit rules. They run before the hit's damage; move them into
    `afterHit` if the order ever matters.
- **Explainer:** reads payoffs from their rules, keeping the old sentences for the classic four, and
  has new when/effect phrases.
- **Tests:** `RuleLanguageTest` (8) and `EffectProfileTest.payoffsAsRecipesRollExactlyAsBefore`.
  Core suite: 171 passing.
- **Reviewed:** the four payoffs behave as before. Fixed:
  - the cascade note at the cap;
  - the stack recursion cap swallowing a payoff;
  - the relay firing conjured, dash, blink and touch relics;
  - the relay map never being cleared;
  - rolling the dice only when a stack rule exists;
  - stacks_per_hit was listed but never applied.

## rf34: depth pass, step 2: stats and level

- **`core.stats`, pure and tested (`StatsTest`, 5):**
  - `Attribute`: the six core attributes.
  - `Stats`: every derived stat, by id. Each has a kind (share, flat, or multiplier on an existing
    attribute), a soft cap and a base; there's a power and a resistance per element.
  - `StatRules`: what each point feeds.
  - `Assimilation`: the XP curve, points and rewards.
  - `StatBook`: stat values become a `RuleBook` of profile modifiers, so relics scale with stats in
    the rf33 language.
  - `StatSheet`: the sheet's lines and where each comes from.
- **Registration:** `ModAttributes.CORE` and `DERIVED` register an attribute per core attribute and
  per own stat. `statAttribute(id)` resolves stats that live on existing attributes.
- **Package `stats`:**
  - `PlayerStats`: XP, spent points and discoveries. It lives in the Spatial Core capability, saved
    as `Stats`, and survives death.
  - `StatValues`: reads stats off attributes on either side.
  - `StatService`, ticked before boons:
    - points become transient modifiers on the core attributes, which feed modifiers on the derived
      stats;
    - the derived stats become `SpatialCore.setStatBook`, which recomputes cast profiles and the
      loadout;
    - health regeneration (out of combat);
    - discoveries;
    - `award()` with level-up flourishes;
    - `sync()`.
  - `StatEffects`: relic crits and armour penetration, healing power, status resistance and
    element resistance.
  - `StatEvents`: kill XP, melee crits (not for conjured weapons, whose blow is a relic hit),
    resistance, tracking when you were last hurt, and sync on login and respawn.
- **Client:**
  - `ClientStats` holds the synced XP and spent points.
  - `ClientCoreState.setStatBook` makes the radial menu show scaled numbers; `ClientInput` rebuilds
    it once a second.
  - `CharacterScreen` (key J): attributes with +, a scrolling stat list, and tooltips.
  - The Spatial Core screen has a Character button.
  - Packets: `StatsPacket` and `SpendPointPacket`. The network protocol is now 7.
- **Hooks elsewhere:**
  - `PayloadApplier`: stat crit and penetration on hits; healing power on the heal payload; status
    resistance on its statuses; touch checks use toughness.
  - `EffectRunner.heal` and `EffectPrimitives` heal and ward: healing power.
  - `EffectPrimitives.status`: status resistance.
  - `MotifRuntime.onCrit` is shared by motif crits and stat crits.
  - `Sacrifice.perform` awards XP for altar levels.
- **Assimilation Tonic:** the respec item. Its 3D model comes from `tools/gen_tonic.py` (render type
  translucent). It has a recipe, and refuses to be drunk with nothing spent.
- **Reviewed.** Fixed:
  - element-less relic damage counting as force for resistance;
  - double crits with conjured weapons;
  - the tonic being wasted when nothing was spent;
  - balance: health regen was too strong and now works only out of combat; toughness, armour,
    knockback and movement speed were lowered.
  - Facsimile kills pay their flat bonus plus their relics; that's intended.
- **Not yet:** forging XP (comes with the workshop), and gear that rolls stats (comes with
  artifacts).

## rf35: depth pass, step 3: artifacts

- Full description in DESIGN.md ("4. Artifacts", "Built (rf35)").
- **New:** `core/artifact/*` (pure), `artifact/*` (items, NBT, tooltip, loadout, service, rules),
  `loot/ArtifactDropModifier`, `loot/RollArtifactFunction`, `spatial/TrinketHandler`,
  `core/stats/StatFormat`, `tools/gen_artifacts.py` (icons, bow frames, part items, empty trinket
  slot icons, armour layers, item models; rerun after editing sprites).
- **Changed:** SpatialCore (trinkets, artifact book, `book()`), CoreMenu (trinket slots appended after
  the inventory: `TRINKET_FIRST`), CoreScreen, CoreContentsPacket (slots then trinkets), ModNetwork
  protocol "8", ClientCoreState and ClientInput (client loadout every 10 ticks), CastContext
  (`book(caster)`), CastingService, StatEvents (melee blows feed `ArtifactRules.blow`), StatValues
  (artifact modifiers on vanilla-mapped stats show on the sheet), ReactiveService, BoonEvents,
  BoonPacket (trigger hooks), AxisDataLoader, RelicContent, ModItems, ModCreativeTabs,
  ModLootModifiers (+ `LOOT_FUNCTIONS`, registered in RelicForge), RelicCommand, RelicItemColors,
  ClientRegistration, PowerExplainer (`ruleLines`), AxisJson (`writeRules`, `readRules`).
- **Modifier names:** stat modifiers from artifacts are named "Artifact" (StatValues sums them for
  vanilla-mapped stats); base numbers are "Artifact base". UUIDs are name-based per slot and stat;
  base numbers use a "base/" prefix so they never collide with a stat line on the same attribute.
- **Not reviewed by a subagent** (the user skipped it this round). Watch in game for: the bow's
  `customArrow` damage, armour layer tint and overlay, the GLM codec, the loot function, trinket
  shift-clicks, and gear rules ping-ponging between two players (bounded by cooldowns).
- **Not yet:** Curios support, proper 3D models (step 5), forging artifacts (step 4).
- **Status (in progress):** code, data, art, lang and docs are done; core suite 188 passing; the
  full-javac scan shows no mod-symbol errors (only the expected Minecraft `Attribute` noise). The
  review subagent was skipped at the user's request. Committing to the device: 269 files, copied to
  `/mnt/user-data/outputs/rf35/<repo path>` and split into six batches of at most 50
  (`/tmp/batch0.json` .. `/tmp/batch5.json`, stagedPath/devicePath pairs). If a session ends
  mid-commit, check which device files are older than rf35 and commit the rest. After the commit the
  user builds and tests rf32 to rf35 in game. (The commit finished: all rf35 files were on the device
  by Oct 3.)

## rf36: step 5 first pass (3D artifact models, Curios, balance)

Asked for by the user ahead of step 4 (the workshop), from a cloud session with no device link: the
changes were delivered as a zip in the project files, not committed to the device. Full description in
DESIGN.md ("Built (rf36)").
- **New:** `tools/gen_artifact_models.py` (16 kinds plus bow draw frames; textures in
  `textures/item/artifact/model/`), `compat/CuriosCompat.java`, `data/curios/tags/items/{ring,necklace,charm}.json`,
  `data/relicforge/curios/entities/relicforge.json`.
- **Changed:** the 19 `models/item/artifact_*.json` (now 3D), `tools/gen_artifacts.py`
  (`WRITE_FLAT_MODELS = False`), `ArtifactLoadout.of` (adds Curios-worn trinkets), `core/facsimile/Mutant`
  (party constants and `partyHealthScale`), `entity/MutantFacsimile` (`countParty`, NBT `Party`, a saved
  MULTIPLY_TOTAL modifier on max health), `build.gradle` (a commented Curios runtime line for testing),
  tests `MutantTest.aPartyFacesMoreHealthButNoMoreThanItCounts` and two `ArtifactTest` balance guards.
- **Verified here:** core suite 191 passing (real JUnit 5.10.2 from Maven Central; the Forge build
  can't run in the cloud sandbox, its mavens are blocked). Model previews rendered offline. The
  changed Minecraft-facing files show no unresolved mod symbols.
- **Not verified:** the Forge build itself, and anything in game. Check in game: the 3D artifacts in
  the GUI, in hand (first and third person) and on the ground; the bow's draw frames; that tints land
  (metal by material, trim and gems by rank); Curios (needs the commented build.gradle line for the dev
  client): equip a ring in a Curios slot and see its stats apply, and that a third ring adds nothing;
  the Mutant's health bar with two players.

## rf37: depth pass, step 4 (the forge workshop), 3D worn armour, 3D for the remaining items

Asked for by the user ("do the armour texture fix, all 3d, fully complete step 4"), from a cloud
session; delivered as one full project zip in the project files. Full description in DESIGN.md
("Built (rf37)").
- **New core:** `core/workshop/` (WorkshopTier, Stage, JobKind, Medium, Volatility, HeatGame, AnvilGame,
  ResonanceGame, Rune, QuenchGame, WorkState, Grading); `ArtifactGenerator` gained `Request.element/rarity`,
  `choices`, `forge`, `inscribe` and skips flaw affixes; `Fusion.Options` (rarity, delivery lean);
  `RelicGenerator.fromShards(shards, rarity, variant)`; `RelicGenome.withPotency`; five `flaw_*` affixes
  in `DefaultArtifactPool` (shipped data re-exported). Tests: `WorkshopTest` (13).
- **New game layer:** `block/{StationTier,Station,WorkshopStationBlock}`, `workshop/{Workshop,HearthPlan,
  WorkpieceNbt,WorkshopService}`, `item/{WorkpieceItem,TongsItem}`, `network/{StageOpenPacket,
  StageResultPacket,ForgeFxPacket}` (protocol 9), `client/workshop/` (five minigame screens),
  `client/armor/{ArtifactArmorModels,ArtifactArmorMesh}`.
- **Rewritten:** `RelicForgeBlock` (facing, tier, shape, upgrades), `RelicForgeBlockEntity` (ten inputs,
  the plan and the scan; the mana dial and `ForgeEvaluator` outcomes are retired from play, though the
  classes and their tests stay; old saves' relics move into the new slots), `RelicForgeMenu`,
  `RelicForgeScreen`. Changed: `ArtifactArmorItem` (3D model and textures), `ClientRegistration`,
  `RelicItemColors`, `ClientConfig` (`forgeWindow`, `forgeSkip`), `ModBlocks`, `ModItems`,
  `ModCreativeTabs`, `ModNetwork`, `ArtifactService` (logout cleanup).
- **Assets:** `tools/gen_armor_model.py`, `tools/gen_item_models.py`, `tools/preview_models.py`;
  `gen_artifacts.py` no longer writes the Facsimile and Mutant part models (now 3D). Six blockstates,
  block and item models, recipes (stations and tongs), loot tables keeping the tier, mineable tags.
- **Verified here:** the core suite (204 tests, all passing); offline previews of every new model and
  the worn armour (`tools/preview/`); a javac pass shows no unresolved mod symbols; a review pass over
  the Minecraft-facing code (findings fixed, see below).
- **Not verified:** the Forge build and anything in game. Check in game: build a workshop round a
  Hearth and run a fusion, a shard relic and an artifact through all five stations; the minigames'
  feel and difficulty (tune in `core/workshop/*`); upgrades and the tier tints; tongs and burning;
  reheating; a meltdown and an altar collapse; the worn armour on a player (all four pieces, every
  rank's trim, with a dye); the 3D items in hand and on the ground.

## rf38: workshop polish after the first playtest, the Smith's Guide, repairs

Asked for by the user after building and playing rf37: the bellows prompt ran off screen and Hearth
text was cut off; a time limit for hot work; a better explanation of combining and higher-rank
artifacts; a much harder bellows; eye-catching animated anvil art (like the CurseForge logo); tongs
held wrong; a guide book given at the start and by command; no cut-off text anywhere; ways to raise
quality at Crude; and repairs for armour and tools. Delivered as one full project zip.
- **Screens fit:** every workshop minigame scales to fit the window (`WorkshopScreen.uiScale`; the
  subclasses handle `clicked/dragged/released/scrolled`, already mapped into the scaled space). The
  how-to hint is a strip under the panel, up to three lines, with the window boosts on it.
- **Messages:** anything long goes to chat (`WorkshopService.say`), not the action bar. Using a
  station empty-handed prints its name, tier, what it does and how to upgrade it.
- **Hearth screen:** relaid out (inventory at `INVENTORY_Y` 154, so the screen is 236 tall), full-width text, a tip line
  saying how to reach the next rank ("Add 3 Rare shards to make it Rare", and the workshop it needs),
  and a "?" tooltip listing every recipe. Animated anvil mark by the title.
- **Heat timer:** `client/workshop/HeatHud` shows the work's heat and "Workable for 1:12" above the
  hotbar while it's held (flashing in the last ten seconds); the item bar shows the heat; the tooltip
  gives the time. `WorkpieceNbt.workableTicks`.
- **Harder bellows** (`core/workshop/HeatGame`): the band is narrower (half-width 0.06 x window) and
  drifts (two seeded swells, +/-0.17); pumps are coarser, flares stronger, meltdown after 30 ticks over,
  full purity at 80% in band. Simulated: a perfect bot ~0.77 purity at Crude, a 3-tick-lag player ~0.58.
- **Raising quality at Crude:** Forge Flux (new item, 4 from bone meal, sand, clay ball, redstone; one
  spent per stage opened, window x1.3), blaze powder as furnace fuel (x1.25, used first if carried),
  and mastery (+1% per finished forging, max 25%, kept in persisted player NBT by
  `workshop/WorkshopEvents`). The window travels in `StageOpenPacket` with an `aids` list (protocol 10)
  and is remembered in `Pending` for the quench check.
- **Repairs:** using the Forge Anvil holding a damaged tool, weapon or armour piece repairs it with one
  unit of its anvil repair material from the inventory: 25/34/50% by tier, no levels, and it leaves the
  vanilla "prior work" cost alone (lowering it would let enchantments stack forever); skips items
  that opt out of repair (`isRepairable`) (`WorkshopService.tryRepair`).
- **The Smith's Guide** (`item/GuideItem`, `client/guide/GuideScreen`): ten chapters from lang
  (`guide.relicforge.text.<id>`), auto-paged; given once on first login, `/relicguide` for anyone (only when they don't already carry one),
  `/relicforge guide` for ops, and craftable (book + iron ingot).
- **Anvil art** (`client/workshop/AnvilArt`): an orange pixel anvil with sliding heat streaks, a
  breathing glow, a falling hammer and sparks on each strike; on the anvil minigame, the Hearth and the
  guide.
- **Tongs:** the model is raised so the hand grips the handles, not the rivet; GUI view recentred.
  New 3D models for the guide and the flux (`tools/gen_item_models.py`).
- **Verified here:** core suite 204/204; javac shows no unresolved mod symbols; real renders of the
  anvil art (stub GuiGraphics) and offline renders of the new models.
- **Not verified:** the Forge build and in game. Check: every workshop screen at GUI scale 3 and 4 and
  in a small window; the Hearth layout; the heat HUD; flux and blaze use; repairs on vanilla and
  artifact gear; the guide on a new world; how tongs look in first and third person.


## rf45: nothing hard-won is lost on the ground

Reported: dying deleted the relics that dropped. The code never deletes a relic, so the loss came
from vanilla: dropped items despawn after 5 minutes and burn in lava and fire, blow up, catch on
cactus and vanish in the void. Now:
- **Keepsakes** (`#relicforge:keepsakes`: relic, every artifact, the workpiece, the Mutant effigy,
  heart and carapace): loose in the world they never despawn and nothing but `/kill` destroys
  them. One that falls into the void is caught 8 blocks under the floor and put back on the
  last solid spot it lay on, or at the level's spawn (the End's obsidian platform) if it never
  touched ground, e.g. dropped by a player dying in the void (`item/Keepsakes`, rules in
  `core/drop/GroundRules`).
- **Sturdy** (`#relicforge:sturdy`: shards): the same protection, but they still despawn.
- The relic forge and the five stations always drop when broken, even by an explosion (their
  loot tables had `survives_explosion`), and keep their tier.
- Unchanged by design: conjured items never drop on death; relics bound in the Spatial Core,
  its trinkets, stats and Mana stay with you; with keepInventory everything stays.
  The hot workpiece drops like any item (fireproof and now a keepsake).
- **Verified here:** compile check clean, core suite incl. `KeepsakeTest`, resources 0 issues.
- **Not verified in game:** die in lava, the End void and to a creeper while carrying relics.

## rf46: the Spatial Core really survives death now

The real cause of "relics vanish when I die" (still there after rf45, on a fall-damage death):
`SpatialCoreProvider.invalidate` invalidated its LazyOptional, and Forge runs that listener when
the dead player is removed, before `PlayerEvent.Clone`. `reviveCaps()` only flips a flag, and an
invalidated LazyOptional stays empty forever, so the clone never found the old core and every
death wiped the bound relics, trinkets, stats and Mana. The provider now hands out a fresh
LazyOptional after invalidating; the clone logs an error if either core is ever missing.
- **Verified here:** compile check clean; a real Forge `LazyOptional` shows invalidated = empty,
  fresh = present. **Not verified in game:** die with relics bound and check the radial menu.

## Next tasks

1. **In-game testing of rf21 to rf25 (first).** IK is verified; the rest below still applies.
   - The user plans to fight the new Facsimiles. Expect tuning and bugs in:
     - the attack moves: damage, ranges and cooldowns are all in `FacsimileKit.Move`;
     - the grab's feel, since it pulls the player's velocity on the server;
     - the 3-tick blade sweep tell over network lag;
     - the brood spawn's position.
   - Also expect IK oddities when the body tilts or a neck stretches, and freezes that still seem
     wrong.
   - After that, the IK work is considered wrapped up.
2. **The role axis is built (rf29 core, rf30 runtime, rf31 sense fixes, rf32 visuals, bearers and
   menu).** Next: the user tests rf32 in game. Expect tuning of the visual density, the trigger
   sounds, and mob reactive balance.
   User's answers: passives reserve max Mana or Stamina while equipped, movement boons spend Stamina
   per use; reactives fire automatically with a cooldown (mutable); the first batch of boons covers all
   four groups (movement, senses and survival, work, combat stances); Rare and up can be hybrids with
   two roles. Build in three phases: core, runtime, then visuals, bearers and UI.
3. **Depth pass (approved; step 1, the effect language, built in rf33; step 2, stats and level, in
   rf34; step 3, artifacts, in rf35; step 4, the forge workshop, in rf37; next is step 5's polish and playtesting):** stats, player level, artifacts and the forge workshop. The full design is in DESIGN.md
   ("Depth pass").
   - User's answers:
     - six attributes feed derived stats;
     - artifact armour, weapons and tools are real gear, and trinkets get their own slots (Curios
       when installed);
     - Assimilation XP is its own track;
     - all four minigames (heat and hammer, inscription, resonance, quench);
     - build hooks: relic-modifying affixes, set bonuses and stat scaling;
     - the payload and payoff rework uses composable effect primitives;
     - a multi-block forge workshop;
     - poor play costs quality, and only rarely the item.
   - Proposed build order:
     1. effect rules;
     2. stats and level;
     3. artifacts;
     4. the workshop, which retires the mana dial and replaces `ForgeEvaluator`'s outcomes;
     5. models and polish.
   - The earlier TODO to rework forging together with artifacts is covered by this.
4. **Set pieces.**
   - Corvo's Blanket Fort: built in rf58 as the pocket_realm signature rite (see rf58 below); needs in-game testing.
   - Neural Slip Stream: noclip phasing, which needs mixins.
   - A Backrooms-like structure as the Facsimile's home: built in rf60 (see below); needs in-game testing.
5. **Later:** canon fingerprinting (recognising when a rolled relic matches a book power).

## The user's established preferences

- **Working style:**
  - Discuss the design first and ask a few multiple-choice questions, then build.
  - Report progress concisely.
  - Show GIFs or stills of anything visual.
- **Facsimile direction:**
  - Uncanny and body horror, but readable and fair: every dangerous move has a tell.
  - A challenge on the level of a mini-boss.
- **Compatibility:** stay compatible with other mods. No huge vanilla heart counts; the variant
  health pool handles that.
- **Interface:** all UI should match the polish of the sacrifice animation.

## rf39: upgraded workshop tiers look the part

Asked for by the user: the Tempered and Resonant stations looked lackluster (only a tint). Each upgraded
tier now has its own model, made by `tools/gen_station_tiers.py` (run by `tools/gen_item_models.py`):
real metal textures with bevels and edge shadows in place of the tint (polished steel / netherite), a
full-bright shell of inlay lines on the metal and cracks on the stone glowing in the tier colour, and
three gems hovering over the station (diamonds / netherite ingots) with a glow halo and a dithered
shadow under each. Blockstates point `tier=tempered|resonant` at `<name>_<tier>`; the station items
pick their tier model through a `relicforge:tier` item property (`ClientRegistration`), read from
`BlockStateTag`. Previews: `tools/preview/workshop_blocks.png`, `workshop_tiers_closeup.png`.
Not verified in game: the gems are static (no bobbing), and the glow shells rely on cutout rendering.

## rf187: workbench tiers toned down to match the armour

Asked for by the user: the upgraded stations' solid neon looked gaudy next to the armour's rank pass.
`tools/gen_station_tiers.py` now shows the tier in metal, small accents and added equipment:
Tempered = polished steel with blued-steel straps, Resonant = blackened netherite with gilded straps;
nothing metal glows any more (the neon_/band_/emblem_ textures are gone). Accents: a plinth with a
muted inlaid ring and strap corner brackets, the tier emblem engraved on a plaque, a few small
full-bright chips, and (Resonant only) glowing amethyst clusters. Each station gains kit per tier
(`KITS`): tongs, buckets, books, candles, flasks, scrolls, a drying rack on the Resonant Quench Trough,
a condenser coil on the Resonant Alembic; Resonant keeps Tempered's kit. Crude is unchanged. Previews:
/mnt/project-files/workbenches/. Not checked in game.

## rf39 (continued): quench rework, z-fighting, Leggings

Asked for in the same round: textures on top of the Quench Trough and other items overlapped;
quenching needed a rework; "Legguards" read as a typo.
- **Quench, two parts** (`core/workshop/QuenchGame`, `client/workshop/QuenchScreen`): the plunge is
  as before (timing against the medium's mark), then a five-second hold: the medium boils against
  the work (a seeded wandering push plus bursts; water 1.0, oil 0.65, essence 1.35, x(0.6+0.8*plunge
  temp)), and the player leans with A/D, the arrows, or the mouse held either side of the trough to
  keep a needle in the level band (half-width 0.3 x window). Score = 60% timing + 40% steadiness;
  a crooked hold costs up to 10% hardness and adds up to 0.2 brittleness (oil still never cracks).
  The client sends steadiness as its one `strengths` entry; the server recomputes timing and rejects
  a quench reported in under a quarter of the hold. New screen art: tongs, a trough with sheen,
  bubbles, steam, a level gauge and a hold meter. Simulated: idle ~0.35 steady, a reacting bot ~0.95.
- **Z-fighting** (`tools/zfight.py`): coplanar same-facing overlapping faces (the trough's water under
  its bands, flush decals on the Hearth and furnace, the tier shells, 40-odd item models) are nudged
  apart by 0.1 px, smaller face out. Every model generator (`gen_station_tiers` too) calls
  `resolve()` on write; running it alone fixes what's on disk. 0 fights left.
- **Lang:** "Legguards" is now "Leggings"; the quench hint, guide and medium tooltips describe the hold.
- **Verified here:** core suite 205/205; javac shows no unresolved mod symbols.
- **Not verified:** in game. Check the hold's feel (tune `QuenchGame.LEAN`, `violence`, `band`) and
  that no texture still flickers.

## rf41: buttons and tooltips that fit

Aidan's screenshots of the Inscription Table: the choice labels ran past their buttons (or vanished)
and the tooltip covered the rune canvas. Cause: vanilla buttons scroll long labels inside a scissor
box in real pixels, and vanilla tooltips position against the real screen; both break inside our
scaled screens. Fix: `client/ui/FitButton` wraps its label over as many lines as its height holds
and ends a cut label with "..."; every workshop screen, the Skip button and the guide use it
(`WorkshopScreen.button`). Tooltips are drawn by `FitButton.tooltip` under the hovered button (above
if no room), clamped to the screen, and a cut label shows in full there. Inscription choices are two
lines tall. The Resonance pairs list goes into two columns and stops above the strain meter. Not
verified in game.

## rf42: a base under upgraded stations, bobbing gems

Follow-up to rf39. Tempered and Resonant stations now stand on a low metal plinth ringed by a band glowing
in the tier colour (`tools/gen_station_tiers.py`). The hovering gems left the block models: they are
`models/block/workshop_gem_<tier>.json`, drawn by `client/workshop/StationGemRenderer` (bobbing, slowly
turning, full-bright) at the spots in `client/workshop/StationGemSpots.java`, which the generator writes.
The five stations got an empty block entity for this (`block/StationBlockEntity`, type
`relicforge:workshop_station`); the Hearth's renderer hangs off `RelicForgeBlockEntity`. Not verified:
the Forge build and in game. Stations placed before rf42 have no block entity until they are upgraded
or replaced, so old upgraded stations show no gems until broken and put back.

## rf43: the quench, reworked as an interrupted quench

Asked for: "the quenching needs a rework". rf39's plunge-then-hold kept the one-click timing as 60%
of the score, and its hold was a second keep-the-needle-in-the-band game like the furnace. Replaced
both with one mechanic that is the hardness-against-brittleness trade itself. rf39's trough art
(trough, tongs, bubbles, steam, flash) is kept.
- **Core** (`core/workshop/QuenchGame`, `Medium`): skin and core temperatures. Dipped, the skin
  cools at `DIP x medium.rate`; in the air it soaks back from the core (`CONDUCT`, `SKIN`). The gap
  past the line (`tolerance x (0.4 + core)`) adds strain each tick (`STRAIN`). Hardness =
  `(0.4 + 0.65 x speed) x medium.hardness`, speed = the core's fall rate through 0.5..0.2 against a
  plunge held throughout. Brittleness = medium base + strain (oil: strain - 0.1, no base). Score =
  1 - (shortfall from `par` + 1.2 x strain) / window, window = min(0.6, 0.3 x station window); `par`
  is a smith who lifts at the line and dips again at `EASE` (0.7) of it. Ends when the core leaves
  the band; after `MAX_TICKS` (30 s) it drops in for good. Plain arithmetic, no `Math.exp`, so
  `replay` is exact. `Medium.ideal` is gone; media have `rate` and `tolerance` instead.
- **Simulated** (heat 0.9, water): held throughout 1.00 hardness, 0.39 brittleness, score 0;
  pulsed at par 0.96 hardness, 0.05 brittleness, score 0.99, about 11 s and 23 dips and lifts; never
  dipped, score 0. Essence at par: about 13 s, dips of 3 to 5 ticks.
- **Server** (`WorkshopService`): `StageResultPacket` gained `dips` (tick of each dip and lift, up
  to 256). `Pending` remembers the heat the trough opened with; the server replays the dips from it
  and takes hardness and brittleness from the replay, the client's score only up to the 2x
  accessibility window, and rejects a quench reported in under a quarter of its replayed length.
- **Screen** (`QuenchScreen`): hold the mouse or Space to dip, release to lift. A gauge of the
  skin-to-core gap (green under the ease mark, amber to the white line, red past it), a bar of the
  core and skin falling through the blue hardening band, and live hardness and brittleness meters.
  The work lowers into and rises out of the trough; strain jolts the panel with a crack.
- **Lang:** new hint, guide text and medium tooltips; rf39's level and hold keys removed.
- **Verified here:** core suite 204/204 (rf39's hold test replaced by the new quench test).
- **Not verified:** in game. Check the rhythm (tune `DIP`, `CONDUCT`, the media's `rate` and
  `tolerance`) and that the gauges read clearly.

## rf44: anvil art glow fits the anvil

The anvil art's breathing glow was one translucent box behind the anvil, which read as an opaque
orange square on the anvil game, the Hearth and the guide. `AnvilArt.draw` now draws the glow as two
soft rings that follow each row of the anvil's silhouette (one and two art pixels out), capped at
alpha 160. Real compile check clean.

## rf45: no shard rank that can't drop

Aidan: Fabled and Mythic shards don't exist in play (creatures drop Common/Uncommon/Rare only, by
design: `DropTable`, "Fabled and Mythic are only forged"), yet the Resonant upgrade asked for one and
the artifact rules/hints asked for 3 Fabled/Mythic shards. Kept the design, changed the asks:
- Resonant upgrade: netherite ingot + 3 Rare-or-better shards (now `WorkshopService.RESONANT_SHARDS`).
- Artifact rank (`core/workshop/ShardRanks`, used by `HearthPlan`): 3+ of a rank = that rank;
  6+ Rare-or-better = Fabled; 9+ = Mythic. The Hearth hint asks for "6 Rare shards"/"9 Rare shards"
  (`ShardRanks.need`). Test `ShardRanksTest` checks every hint is satisfiable with droppable shards.
- **Removed in rf325**: shards no longer set an artifact's rank (`ShardRanks` and its test are gone).
- Lang (upgrade message, station info, guide welcome/artifacts/upgrades, Hearth help) updated.

## Station tiers, round 3: neon trim, emblems, gems only where they fit

From the user's feedback ("floating ingots don't make sense on some tables", "white speckles are weird,
just make it glow neon"). `tools/gen_station_tiers.py`: the speckled inlay and stone-vein shells and the
gem halos are gone; thin metal (bands, straps, rings, caps) is now full-bright neon in the tier colour,
bulky metal stays tier metal (no rivets or white highlights). Gems hover only over the Hearth and the
Resonance Altar (`GEM_STATIONS`); the Bellows Furnace (chimney), Forge Anvil (stump), Inscription Table
(under the apron) and Quench Trough (front wall) wear a neon tier emblem on a metal plaque instead
(`EMBLEMS`: a diamond for Tempered, an ingot for Resonant). Compile check: no mod errors, 210 core tests.

## Station tiers, round 4: one floating 2D item, no shadows

Per the user: the gem clusters and their shadows are gone. An upgraded Hearth or Resonance Altar now has a
single vanilla diamond (Tempered) or netherite ingot (Resonant) sprite floating 1.4 blocks up, bobbing,
full-bright; within 7 blocks it turns to face the player, further off it slowly spins
(`client/workshop/StationGemRenderer`, `ItemRenderer.renderStatic` FIXED at half size). The gem models,
textures and `StationGemSpots` were removed. The other four stations keep their emblems.
The Smith's Guide "Upgrades" chapter (`guide.relicforge.text.upgrades`) describes the tier looks.

## Guide catch-up (after station tiers round 3)

Aidan's standing rule from now on: every change updates the Smith's Guide in the same push. Catch-up:
the Relics chapter
explains keepsakes (no despawn, no burning, void rescue; shards still despawn; core relics stay on
death); the Heat chapter says a dropped workpiece is safe. Quench (rf43), Rare-shard asks (rf45),
flux, blaze, mastery and the heat timer were already current.

## Guide: chapter marker in sync, a real page bar

Aidan: "the scroll bar desyncs slowly" in the Smith's Guide. The ember marker beside the chapter
list was placed at `chapter * 18`, but since the death chapter the buttons close up to
`(H - 46) / chapters` (16 px), so the marker slid further off with each chapter down. It now uses the
same `step`. Also: a page bar on the right of the text (thumb = one page's share, at the current
page), text narrowed 6 px to make room, and pages no longer open on a blank paragraph line.

## rf49: aerial, aquatic and more Facsimile parts

Aidan: "make some new parts for facsimiles, including but not limited to aerial and aquatic versions".
Six new growths (in `tools/gen_facsimile.py`; previews were checked with a throwaway core harness):
- **wings** (back): arms with three overlong fingers and skin between, folded down its back at rest
  (roles `wing_l/_r`, `wingf_l/_r`; `BodyAnimator.WING_FOLD`/`FINGER_FOLD` must match the generator, 116/130,
  chosen so folded wings add almost nothing to the hitbox width). Open in the air, beating. Gives **swoop**.
- **gills** (sides, chest, belly): slits under lifting flaps (role `gill`). Breathes water, swims.
- **fin** (back, crown): a crest of knuckled fingers, webbed (role `fin`). Fast swimmer. Gives **drown**.
- **rib_maw** (chest, belly, cavity): the chest split, ribs interlocking as teeth (roles `rib_l/_r`). Gives **devour**.
- **pustules** (anywhere): blisters; a hit (2+ damage, 40%, 1.5 s apart) bursts one into a poison and
  nausea cloud, and death bursts them all.
- **umbilical** (belly, chest, cavity, back): a cord ending in a hooked hand (roles `cord`, `cord_end`). Gives **tether**.
- Skin **waterlogged**, only on bodies that provide `aquatic`.

Moves (`FacsimileKit`, run in `FacsimileCombat`; MOVE byte now holds 13 of 15): swoop (4 to 14 blocks: climbs,
then dives, 1.3x and slows), drown (in water only, `Fight.submerged`: a grab that swims down and drains air
4/tick), devour (point blank, 1.5x, heals half, Hunger), tether (4 to 12 blocks: hooks, then reels you in for
up to 1.2 s; breaks on lost sight or enough damage). Tells: wings spread and beat, ribs gape, the cord coils and
then stretches to you (`BodyPose.tells`, `stretchTo` with a max stretch).

Traits (`core.facsimile.BodyTraits`, from provided tags): winged (no fall damage; rf52: flies for good, see below), aquatic (breathes water, not pushed,
amphibious navigation and a 3D `SwimControl`, Forge swim speed 1.7, finned 2.6), blistered.

Variants: entity types `sunken_facsimile` (always gills, 60% a fin; IN_WATER placement, oceans weight 4, rivers 6,
dark and 4+ below sea level) and `winged_facsimile` (always wings; mountains 5, badlands 4, y 80+ under open sky).
Same class (`Facsimile#variant` from the type, `BodyGenerator.generate(pool, seed, required)`), same loot table
and renderer, own spawn eggs.

Drops: each growth rolls `loot_tables/facsimile_parts/<part>.json` on death (`Facsimile#dropFromLootTable`;
not under `entities/` so the artifact drop isn't rolled twice): membrane, gill, fin, rib, bile sac, cord.
All six are artifact materials (`DefaultArtifactPool`, set "facsimile") with 3D models (`gen_item_models.py`).
The Smith's Guide has a new **Facsimiles** chapter; the hearth chapter lists the new materials.
Tests: `FacsimilePartsTest` (6), `KitTest` updated; `ExplainAndDemoTest`'s lang regex is now possessive
(the long guide entry overflowed its stack). Compile check clean, 216/216.
**Not verified in game:** flight feel (wingbeat lift, glide), swimming pathing, the cord stretch, spawn rates.

## rf50: relic signatures

Every relic now carries a one-of-a-kind named effect, its signature: an affliction that builds on what it hits
(Creeping Frost) or a blessing that builds on the bearer (Void's Blessing), composed from a trigger, stack effects,
scaling, a consume rule, decay and a Mythic twist, flavoured by element and deepened by rarity. Design and numbers
are in DESIGN.md, "Relic signatures".

- Core: `core/signature/` (`Signature`, `SignatureParts`, `SignatureGenerator`, `SignatureNames`, `SignatureState`,
  `SignatureText`). `RelicGenome` gained a 17th component, `signature`; the 16-argument constructor composes it.
- Runtime: `effect/SignatureService`, `effect/SignatureEvents`; hooks in `PayloadApplier`, `AfflictionService.tick`
  and `CastingService`. Saved in `RelicNbt` ("Signature").
- Tooltip line and Shift explanation in `RelicItem`; Smith's Guide chapter "Signatures"; the Relics chapter points to it.
- Tests: `SignatureTest` (12). Core 228/228 with rf49; compile check clean. Not played in game yet.
- Tuning knobs: `SignatureParts` (references, caps, budgets, stack ranges), global caps in `SignatureService`.
- Ideas not built: forging inheriting parts from the inputs' signatures; datapack-defined parts; a HUD for blessing stacks.

## rf51: mana and stamina HUD with numbers

`client/CoreHudOverlay` redrawn: a gold-framed 22px relic box level with the hotbar, then two framed bars
(Mana, blue crystal; Stamina, gold bolt) with gradient fill, a highlight, quarter ticks and "current / max"
centred on each bar ("cur/max", then shrunk text, if the bar is too narrow). The fill eases toward the value and a
pale trail shows what was just spent. The frame flashes red below 20%.

- Placement: right edge 4px left of the offhand slot (`HOTBAR_CLEAR`), bars 76px, shrinking to 44px on narrow
  screens; below that the panel moves to the top-left corner (dropped to mid-screen while F3 is open). Clear of
  the hotbar, hearts, hunger, armour, air, the variant health number and the heat timer.
- Smith's Guide: the Relics chapter describes the panel. Preview: `/mnt/project-files/relicforge-hud/hud_preview.png`.
- Not seen in game yet: check text contrast on the light trail and the corner fallback at GUI scale 4 on 1080p.

## rf52: Winged Facsimiles fly for good and face what they fight

Winged bodies (not aquatic ones) get a `FlyingPathNavigation` and a hovering `FlyingMoveControl` in
`Facsimile#tickMobility`, a `WaterAvoidingRandomFlyingGoal` instead of the stroll, and `FLYING_SPEED`
(walking speed x `Facsimile.FLIGHT` 2.6; `getFlyingSpeed` pushes 0.085 x that per tick). Once it moves it
stays airborne (no gravity) until it dies. The old glide and 6-wingbeat stamina are gone (and their
`BodyTraits` helpers). `Facsimile#faceWhileFighting` turns its body and head square to its target every
tick while a move is under way or the target is within 14 blocks. Guide's wings paragraph updated.
**Not verified in game:** flight speed and feel, how the swoop's climb reads without gravity.

rf53: the flying wingbeat is a real flap now (`BodyAnimator.wing`, `flap`): 0.62 rad/tick, 46 degrees either
side of a centre 18 degrees above level, a downstroke a third of the beat and a slower upstroke, the wings
half folding on the upstroke and the fingers trailing the arm by 0.9 rad.

## rf54: Sunken Facsimiles are fish

`BodyGenerator.sea(pool, seed, room)` builds the Sunken kind from sea-only parts (`tools/gen_facsimile.py`:
`part(..., sea=True)`; every non-shared part in a sea slot excludes `sea`). Plans `fish` (one segment) and
`eel` (4 to 6); fish torsos with neck, fluke, back, belly, pec and side sockets; 8 heads; 18 growths; 7
skins with tint sets; gaits swim and sway. The atlas is 512 now (`FacsimileAtlas.SIZE`), sea regions from
y 256. `BodyGenerator.Size` (small, common, great, megalodon) needs `room` (from `Facsimile#waterRoom` at
spawn, halved per collision reroll); eels never roll megalodon. `getTypeName` names great and megalodon
ones. `BodyTraits.fish` gives `swimSpeed` 3.2, `fishThrust`, `flop`, and drying (300 tick grace, 1 damage
every 30). `BodyStats` fish branch: width x0.75, health cap 420, attack scales with size, knockback
resistance. `Facsimile#tickFish`: in water it faces its velocity and pitches with it; on land it dries and
flops toward `nearestWater(12)`. New moves `RAM` (needs water) and `THRASH` (a hold that shakes and bites);
the move enum is now exactly 15, the most the synced byte holds. `BodyAnimator.fish` does the swim wave
down the body (rate and amplitude follow pace), ram coil, thrash shake, jaw, scull, gasping gills and the
land roll. Drops: `facsimile_parts/<part>` for each sea head, plan and growth, `size_great`,
`size_megalodon`; new items and materials fang, scale, fluke, lure, barbel, megalodon jaw. `FishTest`.
**Not verified in game:** swim feel and speed, megalodon hitbox and pathing, flop distance, drying rate.

## rf55: mangled fish, bigger fish, fliers that keep to the sky, slower animation

**Animation speed.** `BodyAnimator.tempo(scale)` (1 at scale 1 and under, 1/sqrt(scale) above, never
under 0.4) scales every clock, so big bodies move slower. The fish swim wave's phase is now
`age * 0.16 + limbSwing * tempo * SWIM_STRIDE`: it used to be `age * rate` with a rate that followed
pace, so any change of speed spun the whole wave (the "sometimes too fast"). Pec sculling rides the
wave; land flops, ram coils, thrash shakes, jaw and the swoop windup all slowed. `FLAP_RATE` 0.62 to 0.36.
**Wings** also sweep (socket Z, forward on the downstroke) and twist (socket X), and now and then
soar with the wings held out (`wing`).
**Fliers** (`Facsimile#flier`): `SkyGoal` replaces the random flying goal, melee and stalking for
them: roams 12 to 22 over the ground; hunting, circles 8+scale up and 6+scale/2 out (lower and
tighter under a roof), facing where it flies (it only turns to face you within 6 blocks or during
a move). `tickWings` keeps it off the ground (no gravity, takes off again). SWOOP: weight 8,
windup 14, cooldown 90; from above (3+ blocks) it skips the big climb and dives at once.
`tickLean` (client) gives `leanPitch`/`bank`; `FacsimileRenderer#setupRotations` tilts the whole
body about its middle.
**Mangled fish:** remnant growths (provide `remnant`; `BodyGenerator.sea` always grows 1 to 3):
flank_face, rib_breach, belly_mouth (devour), reaching_arms, trailing_legs, eye_crust,
spine_breach, sunken_head, flayed_flaps; pec options arm_fin and stump; pecs match 45%, differ 40%,
one is a stump 15%. Torsos mauled, fused, lopsided (new side2_l/r sockets on every fish torso);
heads face_in_maw, skull_snout; skins torn_hide, patchwork (atlas y 320). Fish growth roles
`grasp`, `limp`, `twitch`. Waterlogged skin no longer rolls on fish. Loot tables for each.
**Sizes:** small 0.9-1.25, common 1.4-1.9 (room 3), great 2.1-2.8 (6), megalodon 3.2-4.2 (12); fish
health scales with size^1.6 (cap 420), attack x(0.5+0.4 size), hitbox caps 8 x 5.
**Determinism fix:** `freeSockets` sorts socket names: parts' sockets are immutable maps whose
order changes per JVM run, so a seed grew different bodies from one launch to the next.
**Not verified in game:** flight feel (orbit, dive, lean signs), swim tempo, big fish pathing.

## rf56: nothing floats, gliding fliers, ground-only gaze freezing

**Floating parts fixed at the root.** `BodyAssembly.Builder#add`: a growth's root bones are now placed
in their socket's frame (pivot carried round by the socket's turn, own turn composed with it via
`Mat4#euler`), not added to it. Before, anything off the socket's centre on a turned socket (fish
flanks, back, belly) floated off or sank in. Only growths changed (limbs, heads and torsos keep the
old adding). Also: slack_jaw's head gets a back piece on the neck (it floated 1.5px over it), fish
`side2` sockets moved to 0.3 of the body so what's on them stays on the mid bone, rib bases sunk in.
**`ConnectedTest`** checks 1,200 land, sea and winged bodies, at rest, swimming and flying: every bone
with cubes within 0.6px of what it hangs from (past empty bones, anything else hung there).
**Fliers:** `GlideControl` replaces `FlyingMoveControl`: always moving forward, turns 7/sqrt(scale)
degrees a tick, climbs and dives along the way. `tickLean` lays an upright body flat in flight
(85 minus the plan's pitch, eased by speed) plus the flight path's angle; bank 5x the turn.
`BodyAnimator`: no limb swing in the air. Faces its target only during a move.
**Wing sizes:** wings (1.0, rolls by chance), wings_broad (1.3), wings_vast (1.65); every generated
body with wings gets the one closest to 0.75 of its length / 30px (`BodyGenerator#sizeWings`).
**Gaze freezing** (unseen, stalker) excludes "sea" and "winged" in the generator, and
`Facsimile#has` ignores them on old saved winged or fish bodies.
**Not verified in game:** lean signs, glide turn radius against the orbit, wing sizes on screen.
rf56b: `BearerRules.NOT_FOR_SWIMMERS` (water_walk) and `wrongForSwimmer`; `BearerService.usable` refuses
those relics for aquatic Facsimiles and water animals. (water_walk was already outside `MOB_BOONS`, so no
mob could carry it as a passive; this makes the rule explicit and keeps it if the mob boons ever widen.)

## rf57: the Smith's Guide as a picture book

Jams: "polishing the smith's guide, more visual elements, more demonstrations, less text." The old
auto-paged lang text (`guide.relicforge.text.*`) is gone. Each page is now one live picture (248x124)
over a caption of at most four lines; 13 chapters, 40 pages.

**Where it lives.** `core/guide/` (no Minecraft imports): `Canvas` (what a page draws on), `Icon` (an
item by id, count, detail, tooltip note), `Visual`/`Anim` (a page's picture, ticked 20/s),
`GuidePage`, `GuideChapter`, `GuideBook` (the registry), `GuideContent` (the default book),
`GuideView` (the whole spread: tabs, picture, caption, page dots, arrows), `Draw` (shared pixel
helpers and colours), `AnvilArt` (moved out of the client so the guide can draw it). Pictures are in
`core/guide/visual/`. The stage demos drive the real core games with a bot, so they stay true when the
rules change. Client: `client/guide/GuiCanvas` (Canvas on GuiGraphics, translation, tooltips,
scissor), `GuideIcons` (Icon to a real ItemStack: a generated relic, shard, artifact, tiered
workshop block, workpiece at a heat, worn tool), `GuideCreatures` (off-world Facsimiles, via the new
`Facsimile#rollForShow`, drawn like the inventory player), `GuideScreen` (shrink-to-fit, clicks,
arrows, Page Up/Down, wheel). `client/workshop/AnvilArt` is now a thin wrapper.

**Adding to the guide (other features, keep the standing rule).** From anywhere at startup:
`GuideBook.get().chapter("signatures").page(MyVisual::new, "guide.relicforge.page.signatures.x")`,
`addChapter(id, icon, afterId)`, `insert(...)` for a position. Captions are lang keys
(`guide.relicforge.page.<chapter>.<page>`); labels inside pictures are `guide.relicforge.ui.*`,
`element.*`, `sig.*`, `threat.*`, `drop.*`; ranks, tiers, qualities and media reuse the game's own
keys. Signature parts: add a row with `SignatureParts.part(nameKey, examples...)`. Facsimile
threats: add an id to the `ThreatList` in `GuideContent` plus `guide.relicforge.threat.<id>`.

**Tests and previews.** `GuideTest`: every picture stays in its box for 900 ticks, every caption
wraps to four lines or fewer at 240px, the spread stays inside the panel, page turning crosses
chapters both ways, features can add pages and chapters, no missing lang keys. The scratchpad has a
Java2D previewer (approximate font, placeholder icons) that renders every spread and GIFs; the
previews are in the project files under `smiths-guide/`.

**After the Armoury merge:** two pages in the Artifacts chapter, `ArmourClasses` (the six classes'
chest pieces, light/plated/burden, a set's armour) and `WeaponRack` (every WEAPON kind from
`ArtifactKind`, so new kinds appear by themselves; names whether it sweeps). `Icon.artifact(kind,
material, rank, base)` picks a base.

**Not verified in game:** item icons (scale, decorations, the artifact's colour from its first
base), live Facsimiles on the Facsimiles intro page (falls back to a drawn stand-in if rendering
off-world fails), scissor clipping at GUI scales 1 to 4 and in small windows, tooltips over icons and
cut-short tabs, the workpiece heat tint, captions and labels with the real font (the previewer's
glyph widths are approximate), and whether items drawn under later overlays sit on top of them.

## Armoury: Better Combat archetypes and armour classes (branch claude/project-thread-gyxszm)

Asked for: "parity with Better Combat, armour types like chain mail, heavy plate, cloth, leather, etc.
with appropriate stats". Full description in DESIGN.md ("Armoury (Better Combat parity)").
- **New:** `core/artifact/ArmorClass`, 16 armour bases (cloth, leather, chain, heavy for each slot;
  scale and plate now tagged), nine weapon kinds (DAGGER, GREATSWORD, KATANA, RAPIER, SCYTHE, MACE,
  POLEARM, STAFF, CLAWS, inserted after BOW) with 18 bases, their weapon_attributes, keepsake tags,
  lang, 3D models; class icons and `armor_class` item property; `ArmouryTest` (7).
- **Changed:** `ArtifactProfile` (base toughness and knockback for armour, burdens), `ArtifactGenerator`
  (`Request.base`), `ArtifactItem` (burden modifiers, keyed `<slot>/burden/<stat>`), `ArtifactTooltip`
  (class in the rank line, knockback resistance, burden in red), `ArtifactArmorItem` and
  `ArtifactArmorModels` (a worn model per class, see below),
  `ArtifactColors` (leather brown), `ArtifactMeleeItem` (`kind.sweeps()`), `ModItems`, `ModCreativeTabs`,
  `ClientRegistration`, `AnvilScreen` (four columns past 15 patterns).
- Test runner here: a JUnit stub in the scratchpad; 242 pass. `WorkshopTest.runesScoreCleanTracesHigh`
  fails only under the stub (it resolves `assertEquals(0, 0.0, msg)` to the Object overload).
- **Not verified in game:** the Forge build itself; the Better Combat preset names (`claymore`, `glaive`,
  `battlestaff`, `claw` and the rest are from memory, so check each new weapon swings with a moveset and
  the log has no weapon_attributes errors); the class icons switching in the inventory; light classes
  the burden on
  the character sheet; the anvil's four-column pattern grid; first-person and third-person holds of
  the new weapons (they reuse the long-weapon display transforms; katars are held upright like a blade).
- **Worn models per class** (asked for: "the added armor's on-player 3d models are rather bad, improve
  them and make them more visually distinctive from one another"): every class now has its own 3D
  set (DESIGN.md, "3D worn armour"), built by `tools/gen_armor_model.py` on `tools/armor_kit.py`;
  `tools/gen_armor_classes.py` and the plate-only `artifact_<slot>.png` textures are gone (plate is
  `artifact_<slot>_plate.png`). Preview: `tools/preview/armor_worn.png` (rows cloth, leather, chain,
  scale, plate, heavy; columns iron front, gold three-quarter, diamond back, netherite walking).
  Not verified in game: the 128x128 chest textures (vanilla's shell UVs scale with the layer size, so
  they should land as on 64x64), mirrored left pieces, the face openings of the hood, coif and
  lamellar helm, and how the robe skirt and tassets look with the legs swinging through them.

## rf58: signature rites (Corvo's Blanket Fort, necromancy)

The ask: signatures that cover complex effects (the fort's pocket dimension, summons raised from the dead as
Facsimiles), modular and expandable. Design and numbers: DESIGN.md "Signature rites".
**Core** (`core/rite`, `core/realm`, `core/summon`; `RiteTest`, `RealmAndThrallTest`, 24 tests): the Rite part of a
signature, kind registry and datapack kinds, bindings from `rite:` tags, affinity, budget and naming; realm shapes,
rotation, grid, membrane, entry point and capture rules; remains, ossuary, recipes, grafting, thrall bodies,
numbers and rosters. New axis entries, elements and primitives are in `DefaultAxisPool` and `Primitives`; shipped
data re-exported. SignatureGenerator VERSION 2 (the rite rolls on its own fork, so old seeds are unchanged).
**Runtime** (not verifiable here; javac can't see Minecraft types, so this is reviewed by hand):
- `dimension/ModDimensions` + `DimensionTravel` (send with a saved return point in persisted data, returnHome
  with respawn fallback, per-dimension Keeper for login and falling out). `data/relicforge/dimension{_type}/pocket.json`
  (vanilla flat, no layers, the_void biome, end sky). The Backrooms can register its own key and Keeper.
- `realm/RealmService` + `RealmSavedData`; blocks `fold_threshold` and `fold_membrane` (textures from
  `tools/gen_fold_textures.py`, animated).
- `summon/ThrallService`; thrall mode in `Facsimile` (owner, follow and defend goals, allies, no drops or XP, no
  despawn, crumbles on time); `client/necro/OssuaryScreen` + `OssuaryRecipePacket` (protocol 11).
- `rite/RiteRuntime` dispatches by kind (`RiteHandler`; datapack kinds run `ComposedRiteHandler`); hooks in
  `Targeting` (Shape.RITE, also any delivery tagged rite_cast), `PayloadApplier` (kills), `SignatureService`
  (marked deaths, consume), `MotifRuntime` (sacrifice_thrall), `EffectPrimitives` (new primitives),
  `cast/Banishment` (limbo cells in the pocket dimension). `AxisDataLoader` installs data rites and bindings.
- `RelicNbt` saves and reads the rite. Own thralls are never targets of their owner's relics (`Targeting`).
**Check in game first:** the pocket dimension loads (JSON format); folding a tent with a chest and a bed in it
and unfolding it again (rotation of stairs and doors, contents kept, nothing dropped); entering, leaving,
logging out inside; sneak-cast reaching the fold when the relic also has a secondary; raise_dead from corpses and
from the ossuary; the ossuary screen's preview; thralls following, defending and crumbling; banish on a mob and a
player. **Known gaps:** entities inside a folded space stay in the world; a fold spends the cast's cost even when
refused (no pre-check yet); sea thralls raised on land dry out; Smith's Guide pages for rites wait for the guide
rebuild (PR #2), which uses `GuideBook.get().chapter(id).page(...)`. This work was numbered rf57 in its first
commit; it is rf58 because the guide rebuild took rf57.

## rf59: the Mimic Facsimile

Jams asked for a Facsimile that mimics its surroundings, then chose: its own entity, subtle tells,
ore, door, pillar and wall first, disguises before camouflage. Plan and later ideas:
`/mnt/project-files/mimic/mimic-plan.md` in the project.

- **Core** (`core/facsimile/Disguise`, `Surroundings`, test `DisguiseTest`, 10): reads the blocks 6 out
  and 3 up and down, scores where each form belongs and copies the materials it sees (deepslate ore in
  deepslate, a door of the wall's wood or one it saw, a pillar of the other pillars' block, the wall's
  own blocks across a gap). One flaw each: breathes, turns (doors face you when you look away),
  mismatch (one block of the wrong thing, ore in the wrong rock), flipped (a door hung on the wrong
  side). Chair, barrel and tree forms are written and tested but the entity doesn't use them yet.
- **Entity** (`entity/MimicFacsimile`, `relicforge:mimic_facsimile`, extends Facsimile): an ordinary
  ground body without the freezing quirks. Spawns already settled (natural spawns only out of the sky's
  sight, weight 3 Overworld). Disguised it's pinned to its block, solid (`canBeCollidedWith`), silent,
  no shadow or name. It comes out when its target is within 2.5 blocks, within 5 with its back turned,
  right-clicks it, or hits it: each block's break event (sound and dust), the unmask shriek, 16 ticks
  of unfolding, then a 1.5x ambush blow. After 10 s with no target and nobody watching, it walks to a
  new spot and settles. Saved disguised (`Disguise`, `Home`).
- **Client** (`client/facsimile/MimicDisguiseRender`, hook in `FacsimileRenderer.render`): real block
  models via `renderSingleBlock`, lit per block; the body grows from 20% as the blocks tumble away.
- Also: spawn egg, lang, biome modifier `mimic_facsimile_spawns`.
- **Not verified in game (all of it):** door models and facing, block lighting and the lack of
  ambient occlusion next to real blocks, the collision feel (standing on it, bumping it), the step-out
  when its body doesn't fit the nook, settling paths, the reveal timing and the ambush damage.

## rf60: the Backrooms (Level 0, with impossible set pieces)

The ask: a procedurally generated Backrooms as the Facsimiles' home. User's answers: players fall in by a rare
noclip (suffocating in a wall, falling into the void) or when a Facsimile kills or grabs them and drags them in;
Level 0 first, but "a larger assortment of strangeness, more MC Escher, less repeating". Design: DESIGN.md "The
Backrooms". Plan and renders: project files `backrooms/` (`v2/` is this version).
**Core** (`core/backrooms`, pure; `BackroomsTest`, 6 tests): `BackroomsLayout` is a pure function of world seed and
block. Eight stacked floors (storey 6, dimension height 64), irregular cells cut per 72-block region, a spanning tree
per region and floor plus mood braiding, guaranteed border doors, holes to the floor below. Moods: halls, maze, open,
dark, cramped. Set pieces (`Piece`, `Pieces.ALL`) reserve a cell rectangle: `PenroseStair` (a stairwell that climbs
forever), `Atrium` (three flights, one upside-down), `Closet` (bigger inside), `EndlessHall` (the same zigzag
repeats), `UpsideDownRoom`. **Folds** are seamless relative teleports (trigger box + translation); the test casts
exact voxel rays from every fold entry to prove nothing visible changes, and walks the whole graph to prove every
floor connects and nothing traps you.
**Runtime** (not verifiable here): package `backrooms/`:
- `BackroomsChunkGenerator` (codec registered as `relicforge:backrooms` on `ModDimensions.CHUNK_GENERATORS`) writes
  chunks through `BackroomsPalette`; data `dimension{_type}/backrooms.json`, `worldgen/biome/backrooms.json`.
- Blocks (no items, unbreakable): carpet, ceiling tile, ledge, wallpaper (3 patterns, base and crown trim), stairs,
  `FluorescentPanelBlock` (lit, flickers on scheduled ticks with a fizz and buzz), `OfficeDoorBlock` (locked, or a
  rare EXIT that sends you home). Textures and models from `tools/gen_backrooms.py`.
- `Backrooms`: drop (with a saved return point via `DimensionTravel`), drag, Keeper rescue. `BackroomsEvents`: noclip
  on IN_WALL (6%) or void damage (10%), 25% of Facsimile kills drag you in at 30% health instead, folds each player
  tick, no portals, keeps 2 Facsimiles (3 in dark regions) near each player, spawned out of sight.
- `FacsimileCombat` GRAB: 6% per squeeze to drag the player in. `client/backrooms/BackroomsClient`: no sky, fog 2-44.
- `/relicforge backrooms`, `backrooms leave`, `backrooms piece <id>` (nearest set piece's showcase spot).
**Check in game first:** the dimension loads (JSON format, generator codec); walking across chunk and region borders;
the folds (Penrose stairwell, closet, endless hall) feel seamless with no flicker; lights and flicker; exit doors;
Facsimile spawns; noclip and void entry; the drag on grab and on death. **Known gaps:** folds move players only, not
mobs or items; the hum is the beacon loop standing in for a custom sound; no levels past Level 0.
rf60b (first playtest): folds threw you to the shift itself as absolute coordinates (the server side of
`ServerGamePacketListenerImpl.teleport` takes absolute x/y/z even with relative flags), hence the wrong spot and the
lag; now `BackroomsEvents` passes position + shift and the current rotation. The endless hall's trigger ran to the far
wall, so a fast step could land in it again; it is one period deep now, and `foldsLandOutsideFolds` proves no fold
lands in another (the test walk allows one jump per step). Office doors are one-sided (FACING, PATTERN for the
wallpaper on the back, FLIPPED for the upside-down room) and wall panels carry PATTERN for their back face.

## Scrolling tooltips (mouse wheel)

The ask (Jams): "Add the ability to scroll to relic descriptions." A relic with Shift held, or a heavily rolled
artifact, ran off the bottom of the screen.
- `core/ui/TooltipWindow` (pure; `TooltipWindowTest`, 2 tests): which lines of a too-tall tooltip are shown. The
  name stays on top, "▲ N more" / "▼ N more" mark what's cut, and the height never changes while scrolling.
- `client/TooltipScroll`: trims the lines in `RenderTooltipEvent.GatherComponents` (lowest priority) for the mod's own
  items only, and only when they overflow; `ScreenEvent.MouseScrolled.Pre` moves 3 lines a notch and is cancelled
  only while such a tooltip is showing, so the wheel works as usual everywhere else. The offset resets when you hover
  a different stack and is kept (clamped) when Shift expands the text. Lang: `tooltip.relicforge.scroll_up/down`.
- Compiled against the real Forge 47.4.23 jars from the user's Gradle cache (Lodestone stubbed).
**Check in game:** hover a relic with Shift held in a small window or at GUI scale 3-4 and wheel up and down; the
name stays, the markers count right, the last line is reachable; the creative tab list still scrolls when the
tooltip fits; workshop and Smith's Guide screens. **Known gap:** if Forge also wraps a very wide line (tooltip
squeezed against the screen edge), the window can be a line or two taller than the screen.

## rf61: climbing walls, clinging to ceilings, fliers that fly with effort

Branch `claude/project-thread-axm3qz` (draft PR), not master.
**Bodies off the floor.** `BodyFrame` gained an optional whole turn `rot` (3x3, body to world, yaw
included) and an origin offset `off`; null keeps the exact old maths. `core.facsimile.SurfaceFrame`
(client, one per entity) eases the body onto GROUND, WALL or CEILING by quaternion slerp (EASE 0.22),
and snaps back to null within 0.4 degrees on the floor. On a wall a lying body (plan pitch >= 45:
crawler, dragger, centipede) runs spine-up with its belly in, hugs in by 0.45 of its leg length
(`hug`) and keeps its head under any ceiling (`headroom`); a standing one stands chest-in, leans back
8 degrees, backs off by its hull and raises its feet's homes 0.4 of a leg (`homeRaise`) so the knees
bend. Ceiling: turned 180 about its spine, origin `reach` up. `FacsimileRenderer#setupRotations`
applies it (yaw undone, then the tilt as a quaternion), and the head's yaw and pitch mirror upside down.
**Feet on any surface.** `LimbRig.tick(frame, v, surfaceUp, ...)`: everything that was "Y" is now
"along up" (`Ground.onto` casts along it). The 7-arg tick is unchanged on the floor (all old tests pass).
**Hands climb.** `HandRig.tick(..., wall)`: hand over hand (`climb`, `wallGrip`): grips 0.72 of reach
above the shoulder, 0.15 reach out to its side; regrips when left below the shoulder, only while no
other hand moves; first grips staggered; over a lip it grips the top.
**Server.** `entity.FacsimileClimbing`: `tickWall` sets STATE bit 5 CLIMBING (canClimb: has ARM bones or
family many, not winged, fish or mutant; against a wall; horizontal collision or still climbing in
the air); `Facsimile#onClimbable` reads it; `travel` multiplies the climb by `haul()` (centipede 1.15,
others 0.3 to 1.75 in heaves). `tickCeiling`: a centipede climbing into a ceiling (or within its
`wallLength` of one) clings (bit 6 CLINGING, noGravity), crawls at half speed along the ceiling only
where it continues, drops onto prey under it, after 50 stuck ticks, after 300 to 700 lurking ticks,
on 35% of hits, or when the ceiling ends. A saved noGravity on a non-flier is cleared.
**Flight.** `BodyAnimator.Flight(phase, power, lean, bank, turn, speed, climb)` via `Input#withFlight`.
`Facsimile#tickWingbeat` keeps a wing phase that accumulates at `flapRate(power)`, power eased to
`effort(speed, climb, cruise, drift)` (hover/climb 1, cruise 0.5, glide/dive 0, soar drift lowers it;
swoop windup forces 1). Wings: arc by power, outside wing harder in a bank, inside tucks. Body heaves
with the downstroke (`heave`, translated in `FacsimileModel`). Head counter-rotates lean and bank
and leads into turns; legs trail back by speed and lie, dangle slow, talons forward late in a swoop;
torso rocks and ripples; cords and sway growths flutter.
**Tests:** `ClimbAndFlightTest` (turn on and off wall and ceiling, centipede feet on the wall face,
hands grip above the shoulders, effort). 240/240. **Real compile:** the whole of `src/main/java`
compiled cleanly with javac against the user's mapped Forge 47.4.23 jar, Lodestone and the Forge and
Mojang libraries from their Gradle cache (staged from the device), so the MC API names are right.
Offline sim renders (`$S/sim/ClimbSim.java`, `render.py`) in `/mnt/project-files/facsimile-movement/`.
**Not verified in game:** climb speed and heave feel; wall detection (`findWall` rays) and the
wall/ground hand-off at the top of a ledge; ceiling cling, crawl and drop on real ceilings; renderer
turn signs on a wall facing each direction; the head mirrored upside down; head stabilisation and
bank signs in flight; wing asymmetry in turns; whether `WallClimberNavigation` makes ground pathing
odd for climbers; old saves with noGravity.
Review fixes: the flight pose only runs with a real `Flight` (falling or jumping bodies keep their own
pose; climbing or clinging ones don't count as airborne); a clinging centipede only uses its long
ceiling reach for its first 30 ticks (`rising`), then 0.35; it drops at its prey after 240 ticks
hunting or once as close as it gets; noGravity is cleared only for one saved while clinging (NBT
`Clinging`); hands' lift goes along the body's up; the head flips with the eased turn; `wallLength`
cached. Known, not fixed: the death tip-over and the Dinnerbone flip are drawn in the wrong frame
while the body is still turned on a wall (`FacsimileRenderer#setupRotations`).
rf61b (Jams: "they attempt to jump up small ledges instead of climbing or walking"): every walking
Facsimile now steps straight up a block (`setMaxUpStep(stepHeight())`: 1.05, or half its height up to
1.6 for big ones), so vanilla's `MoveControl` (which jumps only above `getStepHeight()`) no longer hops
it up one-block ledges. Higher than that, a climber doesn't jump at all: `WalkControl` turns the
JUMPING operation back into MOVE_TO and `StepJumpControl` drops the jump (not in water or lava, so
`FloatGoal` still swims it up), so it walks into the wall and climbs. Non-climbers still hop what
they can't step. Client: `tickStep` lets the drawn body trail a step it just took (`stepLag`, eased
0.72 a tick, also in `bodyFrame` so the feet match), so a step reads as a stride, not a pop.
**Not verified in game:** step-ups look like strides; climbers no longer stall at 1.5-block ledges;
big bodies stepping 1.6 doesn't let them walk over fences or path oddly.


## rf62: squeezing through gaps (and the mimic that suffocated in its nook)

Jams: an ore mimic came out of its one-block nook standing up into the rock and suffocated; "rework
the facsimile hitboxes to allow them to crawl through small gaps up to the size of their torso".
- **Core** `core/facsimile/Squeeze` (test `SqueezeTest`, 3): the smallest it gets is its torso. An
  upright body (taller than it is long) lies down to crawl, so the gap must take its torso's breadth
  and chest-to-back depth; a crawler or centipede presses itself flat (breadth and torso height). The
  widest segment counts; at least 0.35 blocks, never bigger than its hitbox. 368 of 400 rolled bodies
  fit a one-block hole; Mutants mostly don't. Fish never squeeze.
- **Entity** (`Facsimile`): squeezed is `Pose.SWIMMING` (synced, refreshes the hitbox) at the squeeze
  size, at half speed (`SQUEEZE_ID` modifier). `tickSqueeze` (server, after `tickMobility`) squeezes when
  it doesn't fit where it is, or toward its next path node, but its torso does; it stands again after
  5 ticks of room. Not while climbing, clinging, in water, riding or stilled. Paths are found at the
  squeezed size (`entity/SqueezeNavigation`, its `Nodes` shrink the walk evaluator's
  `entityWidth/Height/Depth`; `Climbing` does the same for climbers), so it goes for those gaps.
  Suffocation (`IN_WALL`) with room to squeeze makes it squeeze instead of taking the damage.
- **Client:** squeezed, feet and hands let go and the swim animation drives the limbs; the renderer lays
  an upright body on its front along its heading (pivot at half the squeeze height) or flattens a long
  one (Y down to the squeeze height, no less than half), eased in and out (`squish`).
- **Mimic:** comes out where it sat standing or squeezed, else a step out the way it faced (also
  squeezed if need be), facing out; it only hides in a nook if its torso fits one.
- **Not verified in game:** the whole thing (sandbox compile only against mod symbols). Check a crawl
  through a 1x1 hole and under a 1-high slab, the prone pose's height (head and legs will clip the
  blocks), stepping up while squeezed, a climber squeezing at the top of a wall, and the ore mimic.

## rf63: lone rites and five new complex effects

The ask (Jams): complex relics shouldn't always carry an affliction or blessing, and a set of new complex effects.
Design and numbers: DESIGN.md "Lone rites and more rites".
**Core** (`RiteTest`, 6 new tests): a rolled rite stands alone with its kind's `aloneChance` (default 0.45,
`Rites.ALONE_CHANCE`): the signature is then the rite only (`Signature.riteOnly()`, no trigger, facets or consume;
tooltip "Signature rite"), the kind composes knowing it (`RiteContext.standsAlone()`, never marked or consume
triggers) and comes out stronger. New triggers `hit` (chance per relic hit) and `fatal` (instead of the bearer's
death); any non-cast trigger honours a `cooldown` param. New kinds: `HourglassRite` (rewind), `WaygateRite` (linked
gates), `TempestRite` (a storm that follows you), `DominionRite` (take a creature's will), and the data rite
`frozen_moment` (per-trigger `lines` and `alone` multipliers, both new in the rite JSON). New deliveries `recall`,
`waygate`, `call_storm` and payload `dominate`, at the end of `DefaultAxisPool`; shipped data re-exported.
SignatureGenerator VERSION 3. SignatureTest skips lone rites where it checks stack parts.
**Runtime** (reviewed by hand, not compiled here): `rite/RiteRuntime` (onHit, onFatal, cooldowns, `PLAYER_ONLY`
kinds bearers can't cast), `rite/RiteEvents` (fatal hook at HIGH priority on LivingDeathEvent),
`rite/HourglassService` (trail of the last 11 s for anyone with an hourglass relic equipped),
`rite/WaygateService`, `rite/TempestService`, `rite/DominionService` (LivingChangeTargetEvent and LivingAttackEvent
keep servants off their master). Hooks: `PayloadApplier` (hit rites), `Targeting` (servants aren't targets),
`SignatureService` (lone rites gain no stacks), `RelicItem` (tooltip and hints), `BearerService`.
**Check in game:** recall after running and taking damage (snap back, health restored, trail wisps); a psychic
boon relic with a fatal hourglass (die, wake a few seconds back, then the cooldown); waygate pairs (first gate
waits 30 s, too-far message, walking through both ways, allies and mobs per passage); call_storm on a crowd
(lightning is visual only, damage comes from the relic); dominate on zombies and skeletons (they fight other
monsters and follow, never hit you, come back to their senses); a lone fold or raise_dead relic's tooltip.
**Known gaps:** gates, storms, trails and taken wills live in memory, so a restart ends them; a waygate can't
cross dimensions; a taken passive animal just follows you.

## rf64: storm cloud, ossuary fix, dominate vs puppet, quilted and regrowing folds

The ask (Jams): call storm less obnoxious and more like a storm cloud; raising from the ossuary seemed broken;
dominate too close to puppet; a Mythic fold motif that joins folded spaces into one (the Blanket Fort's signature);
a fold option that regrows the area it takes, on by default. Design: DESIGN.md "Rite polish".
**Core** (308 tests): `DominionRite.hitChance`; `RealmSpec` gains `joined` and `regrow` (a 10-arg constructor keeps
the old meaning), `regrows()`, `returns()`; `RealmGrid.anchor(cell, slot, spec)`, `stride`, `maxSlots`, `slotAt`,
`inside(cell, slot, ...)`; `RealmLayout.seam`; `PocketRealmRite` writes `joined` (from motif `quilted`) and `regrow`;
motif `quilted` (Mythic, requires `realm`) at the end of `DefaultAxisPool`; payload `dominate` now applies weakness
instead of puppet. Shipped data re-exported. Demo `fold_mythic` carries quilted.
**Runtime** (reviewed by hand, not compiled here): `RealmService` (regrowth queue on the server tick, joined rooms,
`openSeams`, `reseal`, unfold clears only its own room, non-returning unfolds drop container contents),
`RealmSavedData` (Realm `slot`, saved Joined/Regrow/Slot, a cell is freed only when its last room goes),
`ThrallService` (`fileKill`, ossuary tops up raises), `TempestService` + `RelicVfx` (STORM_CLOUD, STORM_STRIKE),
`DominionService` (health-scaled chance, servant rises mended), `RiteHandler.hitChance`, `ModNetwork` PROTOCOL 12.
**Check in game:** call_storm look and volume; kill mobs with a sword while a raise_dead relic is equipped, then
cast with no corpses around (thralls rise from the ossuary); dominate a zombie (more likely as it weakens);
fold on grass and watch it grow back, then sneak-cast to close (a chest's contents drop at the threshold); a
quilted Mythic fold relic folded in two places (one pocket, no wall between, unfold one and the wall comes back).
**Known gaps:** regrowth is in memory (a restart mid-growth leaves the rest of the hole); old pre-rf64 realms
don't regrow.

## rf65: stoop before crawling, the body kept out of terrain, hitboxes that match the body

Jams: crawling should only be for tight squeezes and must keep the IK (tall Facsimiles were crawling
everywhere with bad animations); add an IK point so bodies never clip into terrain; the box hitbox
made them nearly impossible to fight.
- **Three heights** (`Squeeze` now also has `core` and `stoop`; `Facsimile.tickSqueeze`): it stands in a
  box round its trunk (`core`: widest segment footprint, 0.5 blocks up to its width); where that's too
  tall it stoops (`Pose.CROUCHING`, `stoop`: 60% of its height or what it needs, speed x0.8); only where
  that doesn't fit either does it crawl (`Pose.SWIMMING`, the torso-sized squeeze, x0.5). It picks the
  tallest that fits here and half a block toward its next node, and goes up a level after 5 roomy ticks.
  Suffocating, it drops to the first level that fits. Feet and hands stay on IK the whole time; the
  renderer's prone tilt is gone: a crawling upright body tips forward through its fit (`crawlPitch`,
  -70 degrees eased by `squish`), so its legs still reach for footholds.
- **Body clearance** (`core/facsimile/BodyClearance`, `BodyClearanceTest`, 3): probe points on every
  trunk, neck, head, jaw and growth cube (corners, a little in, and middles). Once a client tick it
  looks at the pose as last drawn; probes inside a block's collision shape (`Ground.inside`) are pushed
  back out through the face the ray from the hitbox core meets, and the whole body shifts by the least
  that clears them (both sides pressing: the middle; at most 0.6 x scale). With room it relaxes by 0.8
  a tick, only as far as stays clear. The shift goes into `BodyPose.pose(..., shift, crawlPitch)` before
  the limbs are solved, so feet stay planted and the legs fold to take it up (a low ceiling makes it
  hunch down). Off while dying, stilled or riding.
- **Hitboxes** (`core/facsimile/HitParts`, `HitPartsTest`, 2; `entity/FacsimilePart`, a Forge
  `PartEntity`): a box per trunk segment, head (with neck and jaw), arm and leg from the body at rest
  (growths go with what they're on; over 12 pieces the smallest fold into what they hang from). The
  Facsimile sets aside 12 slots in its constructor (ids follow its own, as the dragon's do) and places
  them every tick on both sides through its body frame (on walls and ceilings too, client side; lower
  while stooping). A hit on a piece is a hit on the Facsimile. Crawling, dying, riding, stilled (a
  disguised mimic), or on a wall server side, only its trunk box is there.
- **Verified:** core suite 309/309; the changed MC classes compile against the real Forge 47.4.23 jar.
  **Not verified in game:** check a tall Facsimile walking through 2-high tunnels (should stoop, not
  crawl), crawling through a 1x1 hole, a low ceiling pushing the head down, hitting the head, arms and
  legs with a sword and arrows, a climber's pieces on a wall, and that `Ground.inside` isn't slow with
  many Facsimiles about.

## rf66: heads duck under low roofs, stooping looks like stooping, windows on the chase

Jams (first playtest of rf65): heads clip into the surroundings; chasing, Facsimiles should crawl
through one-block windows.
- **Ducking** (`BodyClearance` duck, `BodyPose.duck`): a head (neck, head, jaw probes) in a block ducks
  10 degrees a tick: its trunk bows from the lowest segment under the head that carries no leg (60%), the
  neck or head takes the rest. Past 40 degrees (`DUCK_SHOVE`) its probes move the whole body as well (the
  knees bend). With 0.15 blocks of room above it comes back up 4 a tick. `BodyClearanceTest` now draws
  each tick as the renderer does (`live`); new test that a little roof only ducks the head.
- **Stooping drawn:** a stooping body is drawn lower by its full height less its stoop height
  (`Facsimile.stoopDrop`, eased), legs folding on IK, and hunched 15 degrees (`crawlPitch`).
- **Windows:** `tickSqueeze` checks the next path node at its own height (and half a block toward it),
  so a raised 1x1 window is seen before it's reached: it drops to a crawl at the foot of the wall and
  steps up into it (step height is at least 1.05). Paths already go through such gaps (rf62 nodes).
- **Verified:** core 314/314, real Forge compile of the changed classes. **Not in game yet:** a tall one
  in a 2-high tunnel (should stoop, head ducked, not clip), a 1x1 window at chest height with a player
  behind it, a climber at a window (it may climb instead).

## rf67: regrowth skips player-built blocks, waygates look like portals

The ask (Jams): the regrown area shouldn't copy player-placed blocks; portals should look like actual portals,
not a particle fountain.
**Core** (315 tests): `core/realm/PlacedIndex` (player-placed positions by chunk, BlockPos packing, save/load).
**Runtime** (reviewed by hand, not compiled here): `realm/PlacedBlocks` (SavedData per dimension; marks on a
player's EntityPlaceEvent incl. multi-place, clears on BreakEvent and explosions). `RealmService.fold`: with regrow,
a player-placed block moves into the pocket and its spot stays empty (its mark is cleared). `WorldFx.portal` /
`closePortal`: an upright oval facing a direction, two counter-turning spiral layers of the noise texture from the
element's deep colour to its rim colour, a rippling two-band rim, a glow and an open/close flare; repeated sends for
the same spot keep one portal open and ease it to the new size. VfxPacket PORTAL, PORTAL_CLOSE; PROTOCOL 13.
`WaygateService`: gates are portals facing the caster's look, a slit while waiting for the twin and wide once
linked, a quiet hum; the RISE fountain and ground ring are gone. Mockup: /mnt/project-files/relics/portal/.
**Check in game:** build a few blocks on grass, fold with regrow (your blocks go into the pocket, the grass grows
back, the spots you built stay empty); waygate both gates from both sides, the slit-to-open ease, closing.
**Known gaps:** blocks placed before rf67, by buckets, or moved by pistons aren't marked, so those still regrow.


## rf68: through windows, not up the wall or into the corner

Jams (playtest of rf66): climbers climb the wall instead of going through the window; Facsimiles go
through windows too slowly and get stuck in corners instead of going through the gap.
- **The corners were a pathing bug:** Minecraft's `WalkNodeEvaluator` only lets a mob step up into a
  spot if its whole standing hitbox has room over the spot it steps from, so a window a step up was never
  a way through for anything tall; the path ended at the nearest corner. `SqueezeNavigation.Nodes`
  overrides `findAcceptedNode`: where the vanilla step up is refused at a solid block, the spot above is
  taken if the squeezed torso has room to rise there.
- **Climbers** (`FacsimileClimbing.tickWall`): don't take hold of a wall while on the ground with a gap in
  the next two path nodes (`Facsimile.gapAhead`: standing doesn't fit there, stooping or crawling does).
- **Getting down in time:** `tickSqueeze` also looks at the node after next when it's a step up, so it is
  already crawling at the foot of the wall. Speeds: stoop 0.9, crawl 0.8 (were 0.8, 0.5).
- **Verified:** core 315/315, real Forge compile. **Not in game yet:** a window at chest height with the
  player behind it (walker and climber), a crawlspace, normal stairs (should be unchanged).

## rf69: necks bend for low spaces, bodies don't fold

Jams: long-necked Facsimiles fold themselves in half to "crouch"; they should bend their necks to fit
small spaces, short necks too.
- **`BodyPose.duck`** now ducks the way a neck would: the neck swings down and forward from its root, a
  long neck easing back up along its links (`NECK_CURVE` 0.35 of it), and the head tips back up
  (`HEAD_UP` 0.7) to keep looking ahead. Only a neckless body bows its trunk (60%); a one-link neck
  bows it a little (24%); two or more links, not at all. `BodyPose.neckLength(body)`; necks are NECK
  bones or HEAD bones in the "neck" role. New `NeckDuckTest`.
- **Stooping** (`Facsimile.stoopDrop`) only drops the body far enough to bring its trunk (HitParts TORSO
  pieces) 0.1 under the stoop height; the neck and head above that duck under the actual roof. The
  15-degree stoop hunch is 40% with one neck link and none with a longer neck.
- **Verified:** core 316/316, real Forge compile. **Not in game yet:** a long-necked one and a short-necked
  one in a 2-high tunnel and under a 1-high overhang.

## rf70: terrain spikes are rebar that skewers

The ask (Jams): spikes more like rebar erupting to skewer targets than dripstone; spikes should target enemies.
**Look**: `tools/gen_rebar_model.py` writes `relic_spike{,_base}.json` and `relic_rebar{,_rubble}.png` (preview
`tools/preview/rebar_spikes.png`): a rubble slab with ribbed 2 px rods through it (tintindex 0, the element's
colour), splaying, bent and snapped in the tip block. Old dripstone textures removed; block sound CHAIN, never
suffocates; name "Conjured Rebar".
**Behaviour** (`TerrainSpikes.erupt`, reviewed by hand, not compiled here): enemies within the spike radius plus
`DeliveryRules.SKEWER_REACH` (monsters, mobs targeting the caster; players for a monster's relic) get a spike
through them first, nearest first: `SKEWER_SHARE` of a hit, rooted for `SKEWER_TICKS` (bosses take the hit only),
trident-hit sound. Skewering spikes are `RelicSpikeBlock.SKEWER` (no collision) and melt with the hold. The rest
scatter as before but never into a column a creature stands in. Explain line and lang updated. 316 core tests.
**Check in game:** the rebar model's bends (rotation signs) and tint; spikes on a zombie crowd (each skewered,
held 2 s, then free); a cow beside them isn't targeted; a flying target isn't.


## rf70b: open portals hold steady

Jams: the portal pulsed as if reopening while open. Cause: each repeat only extended the portal 14 ticks and it
began its close animation in its last 7, so between repeats (every 8 ticks, plus packet jitter) it shrank and
regrew. `WorldFx.Portal` now tracks `heldUntil` and `closeStart` and only pinches shut past them; repeats hold it
20 ticks; the 600-shape cap never evicts a portal (that would replay the opening flare).

## rf71: more boons and afflictions, and a stack display

Jams: expand the varieties of boons and afflictions; a UI showing stacks on the player and on enemies. Read
"boons" as signature blessings (role-axis boons have no stacks). Design and numbers: DESIGN.md "More signature
parts and the stack display".
- **Core:** `SignatureParts` gains facets bleed, falter, sting, anchor, doom (afflictions) and thirst, keen,
  shell, poise, radiance (blessings); consume rules cull, implode, rally, overdrive; triggers blow and sprint;
  element favours. `Signature.consumesAtOnce()` (nova, rally, overdrive). Names in `SignatureNames`, numbers in
  `SignatureText`. Generator VERSION 4. `core/ui`: `StackEntry`, `StackGlyphs`, `StackCellArt`.
- **Runtime:** `SignatureService` (blow trigger via `onBlow`, sting, cull, implode, doom's `toll` on fade or
  consume, bleed from distance moved each second, shell, radiance, poise and anchor attributes, anchor on
  fliers, rally and overdrive); `SignatureEvents` (falter in `LivingAttackEvent`, keen, thirst, doom storing,
  the sprint trigger on the player tick). `Afflictions` gains `doomStored`, `lastPos`, `anchor` and sync state.
- **Display:** `effect/StackSync` + `network/StackSyncPacket` (protocol 14), `client/ClientStacks`,
  `client/StackHud` (overlay above the hotbar; creatures are placed by projecting their heads with the camera
  matrices from `RenderLevelStageEvent` AFTER_PARTICLES; line of sight checked every 4 ticks). Guide page
  `StackHudDemo`. Preview: `tools/preview_stack_hud.py` (renders `/mnt/project-files/stack-hud/`).
- **Verified:** core 322/322 (new `StackDisplayTest`), real Forge compile of the whole mod.
- **Check in game:** your row over the relic panel with a struck/ward blessing; a creature's row and the
  list when you look at it (does it sit well above name tags, and stay put while you turn?); a Cascade
  relic's threshold notch; anchor on a jumping player and a Winged Facsimile; falter's misses; implode's
  pull; doom's toll when stacks fade; overdrive and rally going off at full; a sprint blessing.

## rf72: cast bindings (one place decides what a press does)

Jams: a quilted fold relic couldn't fold another space, because the cast was bound twice. A Mythic fold relic
enters "from anywhere", and that took every plain cast, so folding a new space was never reached (true of every
Mythic fold relic, not just quilted). The same kind of clash existed between a rite's sneak-cast and a relic's
sneak-cast secondary (detonate/convert), which CastingService checked first.
**The system:** `core/cast/CastBindings`: everything a press could do right now is an `Action` (id, priority,
wanted inputs CAST / SNEAK_CAST); `assign` hands inputs out once, highest priority first, and reports what is left
unbound. `cast/PressBindings` builds the list for a press (the rite's `RiteHandler.actions(...)` plus the secondary at
priority 1, only when it would do something), `CastingService.press` resolves it, and a rite handler reads its
action with `PressBindings.taken(player, genome)`.
**Rule for new rites:** a rite with more than one cast action lists them in `RiteHandler.actions` (pure part in core,
like `PocketRealmRite.actions(Where)`) and switches on `PressBindings.taken`; it never reads `isShiftKeyDown` itself.
Add a reachability test like `RiteTest.everyFoldActionIsReachableFromWhereItMatters`.
**Fold now:** inside, cast leaves; by a threshold, cast enters and sneak-cast unfolds; elsewhere, cast folds, or with
"anywhere" entry, cast enters and sneak-cast folds a new space (tooltip line `pocket_realm.sneak_fold`). A fold
relic's secondary keeps sneak-cast wherever the rite doesn't need it. 324 core tests.
**Check in game:** a quilted Mythic fold relic: fold, step out, walk away, sneak-cast to fold the second room.


## Physical relic VFX: feasibility study (no game code)

Jams asked whether relic VFX can look more physical. Verdict: feasible, mostly low risk, all client-side on the existing
VfxPacket kinds. Ranked: (1) debris that lands (lit hit-block chunks with own swept collision, since vanilla
`Particle.move` stops dead on walls) plus turf heave (ghost copies of real blocks lifted in a wave, hole drawn over);
(2) solid element meshes (crystals, spires) shaded per face on the CPU, so shader-pack safe; (3) liquid bodies
(stretched, wobbling icospheres, crown splash, puddles; per-block clipping on uneven ground is the hard part);
(4) air distortion via Lodestone `PostProcessor`/`MultiInstancePostProcessor` (depth copied), risky with Oculus, keep behind
a toggle. Plus contact shadows, lasting decals, lit dust, verlet chains. Not worth it: cast shadows, projectile lighting,
real block breaking. Mockups: `tools/mock_physical_vfx.py` (offline rasteriser with Minecraft's face and entity lighting),
GIFs in /mnt/project-files/relic-vfx/physical/. Proposed build order: physics core, ground, meshes, distortion.

## rf73: rubble that lands, ground that heaves

Jams picked "rubble and heave" from the physical VFX study above. All client side, no packets or protocol change.
- **Core** (`core/visual/GroundMotion`, `GroundMotionTest`, 327 tests): the heave ring (1.4 ticks per block, 6 ticks
  up and down, 0.75 block lift at the heart, tilt 0.55 rad per block of lift), bounce numbers, and each element's share
  (earth full chunks and heave, force 0.7 chunks and 0.8 heave, necrotic 0.6 with bone chips, others 0.3 chunks).
- **Rubble** (`client/vfx/Rubble`): up to 300 lit cubes wearing a patch of the hit block's particle texture (tinted
  like vanilla terrain particles), tumbling, colliding via `Entity.collideBoundingBox`, bouncing, resting 3 to 6 s and
  sinking; a contact shadow (vanilla shadow texture) while airborne. Not thrown past 64 blocks from the camera.
- **Heave** (`client/vfx/Heave`): surface blocks in the ring are redrawn lifted and tipped away from the hit
  (`renderBatched` with the real level for tint and light, entity render types); the real blocks never change.
- **Where:** `RelicVfx.groundBreak` from impact (near ground), eruption and shockwave (these heave for any
  element), rupture, rise. Client config `physicalVfx` (on) turns it off.
- **Verified:** whole mod compiles against real Forge 47.4.23 + Lodestone. **Check in game:** an earth projectile
  on grass (chunks of dirt with a soft shadow, a small heave), an earth eruption (big heave ring, grass tint matches
  the biome), chunks hitting a wall bounce back, a force shockwave on stone, a necrotic hit throwing bone chips,
  config off. Watch for: chunks drawn behind water, heave copies flickering at the start (lift under 0.03 is skipped).

## rf74: centipedes stay limber crawling through gaps

Jams: centipede-style Facsimiles "t-pose" (go fully rigid) crawling through gaps.
- **The cause** (`BodyPose.duck`): a head in a low roof ducks, and a short neck bows the trunk from the
  lowest segment "with no leg hanging from it". Only LEG bones counted as legs, but a centipede walks on
  ARM bones, so the whole body from its root segment was turned 30 to 45 degrees after its feet had been
  placed: one stiff piece, feet off their footholds. Ducking happens all the time in a crawlspace. Now
  any limb it walks on (`BodyLimbs.walking`) counts, so a centipede's neck and head take the duck.
- **Pressed flat** (`Squeeze.drop`, used by `Facsimile.stoopDrop`): crawling, a body that lies along the
  ground lowers its trunk to its crawling height (legs folding out on IK), instead of riding on its legs
  into the roof and leaning on clearance and ducking. Upright bodies still tip forward instead.
- **Verified:** core 329/329 (`NeckDuckTest` centipede case fails on the old code; `SqueezeTest` drop);
  a sandbox walk of 12 rolled centipedes through a one-high tunnel: feet missed their footholds by
  15 to 37 px before, 0 after (one very tall body, seed 90, still misses by ~8 px: its legs can't fold
  flat enough); whole mod compiles against the real Forge 47.4.23 jars. **Not in game yet:** a centipede
  through a 1x1 tunnel and under a slab, and a crawler (same path) in the same spots.

## rf75: braced hands lead the torso

Jams: braced hands lag behind the torso and clip badly; keep them in front.
- **The cause** (`HandRig`): a hand braced on a wall or ceiling stayed put until it was a quarter of
  its reach *behind* the shoulder, so the arm ran back through the body most of the time (in the
  two-wide tunnel test, behind the shoulder for ~80% of braced ticks). Its wrist was also set a hand's
  length back from where the feeler touched.
- **Now:** a new grip must be in front of the shoulder (on the move at least `GRIP_AHEAD` 0.3 of its
  reach, plus half the distance the body covers in the 4-tick `GRAB_TICKS` move), and the hand lets
  go once the body is within `LET_GO` 0.05 reach of it (standing still: once it's behind at all). The
  heel of the hand goes where the feeler touched. Feelers are a fan (20 to 90 degrees off ahead, three
  heights, two overhead) so there are grips ahead to take; the ahead-most wins when moving.
- **Verified:** core 329/329; `ReachTest` tunnel walk: braced hands behind the shoulder 0 (was 117 to
  133 of 151), still braced 157/160, plus one-wall walks at 0.05, 0.13 and 0.16 blocks a tick; whole
  mod compiles against real Forge 47.4.23. **Not in game yet:** a tall biped in a 2-wide tunnel and a
  low cave, walking and chasing.

## rf76: ice grows real crystals

Jams (rf73 playtest): rubble and heave work well, "onto the next element". Ice is next, then water.
- **Core** (`core/visual/CrystalShape`, `CrystalShapeTest`, 333 tests): cluster layout (one main spike and 3 to 7
  smaller ones leaning out), the encasing ring for a frozen creature (spikes leaning in), the overshoot growth over 4
  ticks, and per-facet glass shading (Minecraft's entity lights, a specular glint, an edge-on rim).
- **Client:** `client/vfx/Crystals` draws clusters as six-sided prisms with tips in `RelicRenderTypes.GLASSY`
  (translucent, lightmapped, sorted, depth written; plain white texture `textures/vfx/white.png`), with a frost patch
  under each. Clusters shatter after their hold (amethyst-break sound) into shards: `Rubble.throwShard`, glassy
  tetrahedra that bounce like chunks and melt instead of sinking.
- **Where** (`RelicVfx.iceGrowth`, ice relics only): impacts near the ground (one cluster plus a few), eruptions
  (clusters across the area, growing outward with the heave timing), shockwaves and ruptures (a ring). `shatter`
  throws shards for every relic. `prison`: a ring of ice around the prisoner, renewed by the server's 10-tick repeats
  and shattering (glass sound) about 16 ticks after the prison ends; the old dome is kept only with `physicalVfx` off.
- **Preview** of the real layouts: /mnt/project-files/relic-vfx/physical/ice_crystals_ingame_layout.png.
- **Check in game:** an ice projectile on grass, an ice eruption, a freeze (ring stands, shatters when it thaws),
  shards in a dark cave (they should darken), crystals seen through water or leaves (sorting).

## rf77: water, blood and corrosive are real liquid

Jams (rf76): "Good, onto the next". Liquids next; blood and corrosive share the system with water.
- **Core** (`core/visual/LiquidShape`, `LiquidShapeTest`, 337 tests): the three liquids (colour, opacity, stain and
  how long it lasts, thickness: blood is thick, fewer slower drops and a smaller crown; corrosive fizzes), the blob
  wobble and stretch (round nose, tail behind), puddle spread and soak, crown rise and fall, drop counts, icosphere.
- **Client** (`client/vfx/Liquids`, drawn in `RelicRenderTypes.GLASSY` with `Crystals.facet` shading):
  - liquid projectiles fly as a wobbling body of their liquid (`RelicProjectileRenderer`) and drip drops (`trail`);
  - ground impacts: a crown, a ring of drops, a puddle that keeps to its own level (it stops where the surface steps
    up or down, 16 directions) and a stain that outlasts it (blood about 20 s);
  - hits in the air and on creatures (`burst`): drops that fall and splat with a ripple and a small puddle;
    drops entering water or lava vanish, drops hitting a wall lose their sideways speed and run down;
  - puddle zones (`ZONE_PUDDLE`, repeated every 20 ticks): a standing pool held by the repeats, soaking into a
    stain when the zone ends; corrosive pools bubble with the odd pop.
- **Check in game:** a water bolt in flight (wobble, tail, drips), landing on grass and on a slab edge or stairs
  (puddle stays on its level), a blood relic (dark, thick, long stain), a corrosive zone (pool fizzes, stain after),
  a hit on a mob in the air (drops fall and splat), all under a dark sky (they should darken).

## rf78: ice and liquids take the world's light and hide behind trees

Jams (playtest of rf76/rf77): ice crystals didn't darken with light and showed through trees; the same for every puddle
and stain. Cause: `RelicRenderTypes.GLASSY` was our own type on the plain `position_color_tex_lightmap` shader, drawn
after particles, which shader packs don't light or depth test like world geometry (rubble, on an entity type, was fine).
Now `GLASSY` is vanilla `RenderType.entityTranslucent(white)`: every crystal, shard, frost patch, liquid bolt, drop,
puddle, pool and stain writes the entity vertex format (overlay, light, a normal facing the eye, `Crystals.vertex`) and
gets the game's own diffuse shading and light level. `CrystalShape.shade` no longer does diffuse itself (only glint
and rim). **Check in game:** crystals and puddles at night and in a cave (dark), behind a tree (hidden), and the same
with the shader pack on if you play with one.

## rf79: force blasts bend the air

Jams: "onto the shockwaves". A screen pass (Lodestone `MultiInstancePostProcessor`, `client/vfx/AirDistortion`, shader
`shaders/program/air_distortion.fsh`, chain `shaders/post/air_distortion.json`) bends what is seen through the shell of a
blast: a lens profile at the sphere's rim (pulled in just inside, pushed out just beyond, so edges kink), a matching
sweep along the ground for blasts that hit it, a faint brightening and colour fringe. It uses Lodestone's depth copy, so
a wave behind a wall stays hidden, and runs before the hand is drawn. Timing is core `visual/AirWave` (radius eases out
over 5 + 0.9 ticks per block, strength snaps in then fades; `AirWaveTest`). Up to 16 waves at once, within 96 blocks.
Who bends: force on every shockwave, impact, rupture, eruption, charged strike and dash end at full strength; other
elements only on shockwave (0.3), eruption (0.35) and rupture (0.45). Scaled by `screenEffects`; new client config
`screenDistortion` turns it off; it stands down on its own while an Oculus shader pack is in use (`IrisApi`
via reflection). The GLSL compiles and was rendered against a synthetic scene on Mesa:
`/mnt/project-files/relic-vfx/physical/rf79_bent_air.gif`. **Check in game:** a force eruption/rupture in front of
trees or pillars (edges kink as the ring passes), a wave behind a wall (hidden), F1 and third person, a window resize,
and with a shader pack on (no distortion, nothing broken).

## rf80: repeated effects stop looping their sounds

Coordinator task from Jams's big list: "a fix to prevent obnoxious sound looping on repeated effects from relics /
afflictions / boons". Zones, prisons, channels, portals, auras, fears and held boons re-send their effect every few
ticks, and every repeat replayed its sound at full volume (the glide even stacked several seconds-long elytra winds).
- **Core** `core/sound/SoundGate` (`SoundGateTest`, 344 core tests): the same sound in the same 4-block cell within 4
  ticks is dropped (a burst of hits is one sound); while it keeps repeating (gaps under 40 ticks) each repeat is 20%
  quieter down to 40% and wanders ±4% in pitch; a 2 s pause makes it fresh; at most 8 repeats start per tick (rf81:
  fresh sounds always play).
  Long samples pass their own gap (`admit(key, now, minGap)`).
- **Server** `effect/RelicSounds.play(level, x, y, z, sound, source, volume, pitch[, minGap])`: one gate per dimension.
  Every `playSound(null, ...)` in `effect/`, `cast/`, `bearer/`, `rite/`, `summon/` and `StatEffects` goes through it.
  **New effect code must use `RelicSounds.play`, not `level.playSound(null, ...)`.**
- **Client** `client/vfx/ClientSounds`: `Fx.sound` (every VFX recipe), crystals, liquid pops; `ClientSounds.follow` keys a
  sound by its owner instead of place (glide wind once per 80 ticks, cling grit per 7, the fear heartbeat).
- Tempest's rain hum has a 60-tick gap. Workshop minigame and Facsimile body sounds are untouched.
- **Check in game:** stand in a lingering zone for 10 s (sound settles, never vanishes), glide (one soft wind, not a
  roar), get feared for a while, fire a fast channel/beam, spam one relic (first casts full, then softer, a 2 s pause
  restores it).

## rf81: stats resist crowd control (and a Stunned effect)

Coordinator task from Jams's list: high Resolve resists fear, Might root, Intellect confusion, Vitality stun, for players
and Facsimiles. Design asked on a card in the thread; built on the recommended "chance + shorter" (see DESIGN.md
"Resisting crowd control"). Core `core/stats/ControlResist` (`ControlResistTest`, 348 core tests).

**The hook other systems use** (`effect/ControlResistance`; Chained, Quicksand and later control effects must use it):
1. `ControlResistance.register(MyEffects.CHAINED::get, Control.ROOT)` once; every fresh `addEffect` of it, from any
   source, then rolls the shrug-off (`MobEffectEvent.Applicable`) and honours the grace window.
2. Pass its length through `StatEffects.statusTicks(target, effect, ticks)` before `addEffect` (status resistance plus
   the control cut). `EffectPrimitives.status` and `PayloadApplier` already do.
3. Control that isn't a mob effect (blocks holding a creature, a scripted pull, sinking): call
   `ControlResistance.tryResist(target, Control.X, ticks)` first and skip the control on `true` (the cue plays for you),
   and size it with `ControlResistance.ticks(target, Control.X, ticks)`.
4. `ControlResistance.points(entity, attribute)` reads players' points (level + gear) and a Facsimile's body numbers.

Registered now: feared (FEAR), rooted (ROOT), confused, puppeted and vanilla nausea (CONFUSION), stunned (STUN).
**Stunned** (`ModEffects.STUNNED`, icon in `tools/gen_effect_icons.py`): the new `stun` primitive (1.5 s, players capped at
30 ticks, not on bosses). No movement, jumping, melee swings (`LivingAttackEvent` on melee damage types only, `AttackEntityEvent`) or casts (`CastingService`
action bar); mobs drop their target and a bearer's wind-up is interrupted; sparks circle the head. Not in any shipped
relic pool yet: datapacks and composed payloads can use `{"type": "stun", "seconds": 1.5}`.
The ice prison affliction is left as it was (not counted as a root).
**Check in game:** put 40+ points in Might and get rooted repeatedly (some shrug, clods burst, others shorter); same for
Resolve vs a fear relic; `/effect give @s relicforge:stunned 3` (can't move/swing/cast; with Vitality it may be shrugged).

## rf82: conjured blocks in each element's material, rising, cracking and crumbling

Jams asked for better conjured blocks (thread "Conjuration and kinesis", piece 1 of 5: then the remaining weapon
forms, orbiting weapons and blocks, plant control, and element kinesis after a design talk). Jams picked "element
materials" over keeping the tint. Full description in DESIGN.md ("Conjured blocks").
- **New:** `tools/gen_conjured_blocks.py` (26 textures in `textures/block/conjured/`, 8 glow layers, models
  `relic_{wall,rampart}_<element>.json`, blockstates by element with four Y turns; preview
  `tools/preview/conjured_blocks.png`), `core/visual/ConjureMotion` (+ test, 342 core tests), `client/vfx/ConjuredRise`,
  `VfxPacket` kinds `CONJURE_RISE` and `CRUMBLE`, `TerrainSpikes.conjureRising` and crack overlay,
  `RelicWallBlock.getSoundType`/`light`, mockup `tools/mock_conjured_rise.py` (GIF in /mnt/project-files/conjured/).
- **Changed:** walls, ramparts and structures are no longer tinted (block colours now only on spikes); the wall and
  rise visuals drop their glowing columns when `physicalVfx` is on; resonance follows the rising anchor block.
- **Verified:** whole mod compiles against real Forge 47.4.23 + Lodestone; `forge_data` face light checked in the
  Forge sources. **Check in game:** a wall and a rampart of a few elements (fire seams glow in the dark), a pillar
  and barricade rising, a bridge laying out, a dome growing, cracks in the last 3 s, crumbling chunks and ice
  shards, breaking one by hand, standing in a wall's path (shoved, the block skipped), `physicalVfx` off.

## rf83: relic panels (procedural relic UI), step 1 of Runic Awling

Jams asked (2026-10-07) for the Runic Awling system plus a procedural UI that replaces prebuilt rite screens. Design,
mockups and Jams's answers (1C clauses now + stack language later as a Mythic awl unlock, 2A slate screen, 3A socketed
focus + Mana, 4A Awl artifact, 5C full automation, 6A panels first): `/mnt/project-files/runic-awling/` and DESIGN.md
"Relic panels" and "Runic Awling". This step builds the panels.
- **Core** `core/ui/panel`: `Widget` (kind, id, props, children), `Widgets` (every kind and what it takes), `Txt`
  (texts travel as translation keys + args, the client translates), `Page`, `Panel` (JSON), `PanelAction.check` (an action
  must name an enabled widget the panel offers right now, with a value it allows), `PanelLayout` (columns, weighted rows,
  per-kind heights; text wraps through a `Sizer`). Pages: `core/summon/OssuaryPanel`, `core/realm/RoomsPanel`. `PanelTest`
  (7 tests: JSON round trip, action checks, layout never spills or overlaps, every offered ossuary action keeps the rules,
  forged actions change nothing, rooms page, every key translated).
- **Server** `panel/RelicPanels`: builds a relic's panel from its page sources (the rite first, via new
  `RiteHandler.panel` / `apply`; others `register`), keeps each player's view (which room is open) per source, checks every
  action against a freshly built panel, applies it, answers with the panel as it now stands. Packets `OpenPanelPacket`,
  `PanelPacket`, `PanelActionPacket` (protocol 15); `OssuaryRecipePacket` and `client/necro/OssuaryScreen` are gone.
- **Client** `client/panel/PanelScreen`: one renderer for every page (walnut and brass, the relic's colour as accent,
  open and tab animations, hover glow, animated gauges, confirm-twice buttons, typing in inputs, sliders, scrolling, a
  turning 3D Facsimile preview). **G** (new key "Relic panel") opens the selected core relic's panel; sneak-use of any relic
  with a panel opens it too.
- **Ossuary page**: same choices as the old screen (body, six part slots, growths, reset), applied as you click.
- **Rooms page** (new, fold relics): every room the relic holds (quilted rooms side by side), name it, see where its
  threshold is, size, who's inside, set who may enter (only me / me and allies / anyone; rooms from before stay "anyone"),
  unfold it from its threshold or from inside (confirm twice; rests like a cast). `Realm` gained `name` and `access`.
- Previews of the layout: `/mnt/project-files/runic-awling/panel_ossuary.png`, `panel_rooms.png` (drawn from the real
  layout, mock font and figure). **Check in game:** G with a necromancer and a fold relic selected; the ossuary with grafts
  (preview updates on each click); rename a room, set it to only me and try entering as a second player; unfold from the
  panel at the threshold and from inside a quilted room; G on a relic with nothing to set (action-bar message).
- **Next (Runic Awling):** step 2 rune core (`core/rune`: hex lattice, stroke reader, rune JSON, clause compiler with
  limits), then the Awl artifact, slate (a panel widget), carving, traps, turrets, machines.

## rf84: the nine remaining conjured weapon forms

Piece 2 of the "Conjuration and kinesis" thread: every artifact weapon kind can now be conjured. New forms
(`DefaultAxisPool`, appended last; shipped data re-exported): dagger, greatsword, katana, rapier, scythe, mace,
halberd, staff, claws, each with one trick (DESIGN.md, "Behaviour per form"; numbers in `ConjuredSpec`).
- **New:** nine 3D models from `tools/gen_conjured_models.py` (preview `tools/preview/conjured_forms.png`), Better
  Combat weapon_attributes for each, lang, explainer lines and demo relics. `ConjuredWeaponItem.use` handles the
  staff bolt and the claws pounce; the greatsword rift reuses the ground shockwave (heave + rubble).
- **Note:** running `gen_conjured_models.py` re-encodes the older textures and strips trailing newlines from older
  models; only the nine new models were committed.
- **Verified:** core tests pass; whole mod compiles against real Forge 47.4.23 + Lodestone. **Check in game:** each
  form in hand (first and third person), the greatsword rift, katana sheathe-draw, scythe pull, mace stun, claws
  pounce, and with Better Combat installed.

## rf85: the rune core (Runic Awling step 2)

Pure Java in `core/rune`, no game side yet (`RuneTest`, 10 tests). Design: DESIGN.md "Runic Awling".
- **Strokes** (`Hex`, `Stroke`): dots on an axial hex lattice joined neighbour to neighbour, never along one edge twice.
  A stroke's shape is its turn letters (Hex Casting's: w straight, q left, a sharp left, d sharp right, e right);
  `canonical` takes the lesser of it and its reverse, so a rune reads the same turned any way or drawn from either end.
- **Runes** (`RuneDef`, `RuneBook`, `RuneData`, `RuneTypes`): 49 shipped in `data/relicforge/relicforge/rune/`, written by
  `tools/gen_runes.py` (edit the table there; it checks every shape is drawable, fits a slate and reads unlike every
  other). Each names a clause and a type (`RuneTypes` lists every type and its parameters) and may change numbers, need
  an awl tier, an awl family (lapidary, wright, verdant, grave) or focus tags. Datapacks add, replace or disable runes;
  two runes with one shape are refused. Loaded with the axis files (`AxisDataLoader` -> `RelicContent.runes()`).
- **Compiler** (`ArrayCompiler`, `Program`): clauses in order WHEN, WHO, WHAT, HOW; "and" between triggers, "not" before
  one; one pick; the awl's tier, families and rune count (`Awl`: 6/9/12/16/24 by rank); runes that borrow the focus need
  one with the right tags (`Focus`). HOW folds into numbers (widen radius/length/range, extend durations, quicken pulse and
  rest, amplify, repeat, fork, delay, every, lead, hidden). Cost: each action's own plus 0.6 of the focus's cast per
  share, times amplify, fork and repeat. Plain-language lines for the slate (`rune.relicforge.*` keys).
- **Scheduler**: at most 64 array runs per tick per level, round robin; signals reach the 4 nearest listening arrays
  within 8 blocks and are heard next tick, so loops can't run away.
- **Next:** step 3, the Awl artifact, the slate as a panel page, carving into block faces (chunk data by block and face).

## rf86: support powers (aimed help, barrier shells, mending chips, buff tablets)

Jams (2026-10-07): pure support abilities: barriers on caster or teammate, direct healing, buffing teammates, held to
the physical VFX standard. Design in DESIGN.md "Support powers".
- **Aimed:** look at an ally as you cast and heal, haste, barrier and the support payloads go to them
  (`support/Allies`, `SupportService.focus`). Default picked: with no scoreboard teams every player counts as an ally,
  since team buffs never reached anyone in a world without teams before.
- **Barrier shells** replace Absorption for the barrier payload and the ward primitive: plates of the element's
  material that are knocked off by each blow (`core/support/SupportRules`, `core/visual/ShellShape`,
  `client/vfx/Shells`). Barrier row in the stack display (`StackEntry.Kind.BARRIER`).
- **Healing** is chips of the material knitting into the body (`client/vfx/Mending`), thrown from your hand to a friend.
- **Buffs** are carved tablets circling the bearer, crumbling when the buff ends.
- **New payloads** bolster and invigorate (added last in `DefaultAxisPool`; the shipped data was re-exported, which
  renumbers later entries' order). Protocol 16 (`SupportPacket`).
- **Verified:** core 368/368 (new `SupportTest`), whole mod compiles against real Forge 47.4.23 + Lodestone.
  A review pass fixed: standing inside a friend picking them wherever you looked, shells showing on invisible
  bearers, shells lost after a dimension change, ward ignoring the cap, a toggle keeping a strong shell up forever,
  sprites stale after F3+T, shells vanishing on death.
- **Open:** on a PvP server without teams, area support also reaches other players near you (aimed help is your
  choice). Say if teamless PvP matters and it can be limited to scoreboard teams there.
- **Check in game:** a barrier relic cast on yourself and while looking at a friend (plates fly from your hand), hits
  from the side and from a fall (plates knocked off that side / from below), the shell breaking and fading, a stone vs
  a glass shell at night (dark), first person (only the lower plates); a heal on a friend (chips arc to them) and on
  yourself; rally or bolster near a friend (tablets circling both, crumbling after 8 s); a toggled barrier aura
  (shell regrows each pulse); the Barrier row in the stack HUD.

## rf87: intangible forms (shade, gas, lightning, thought)

Jams's thread "Caster forms and mobility", piece 1 of 5 (then Shrink/Grow, True Flight, light/invisibility/truesight,
navigation; plan in /mnt/project-files/caster-forms/plan.md). Jams chose: a form still takes its **bane** element and
nothing else; Shrink/Grow works on yourself and on targets; True Flight is a passive boon. Full description in
DESIGN.md ("Intangible forms").
- **New:** delivery `veil` (Rare, toggle, self_only; appended last in `DefaultAxisPool`), core `core/form`
  (`VeilForm` rules and numbers, `BodyFrame` joints, `FormBody` with `ShadeCloth`, `GasCloud`, `ArcBody`,
  `RuneTablets`, all pure Java and tested in `VeilFormTest`), server `form/FormService` (state follows the toggled
  veil slot or a phase, banes in `LivingAttackEvent`, breaking on melee/shots/other casts, mobs losing the trail,
  speed and gravity modifiers, lightning zips) and `form/FormShapes` (the gaseous form's 0.6 box via
  `EntityEvent.Size`, both sides), packets `FormPacket` and `FormFxPacket` (protocol 17), client
  `client/form/ClientForms` (cancels `RenderPlayerEvent.Pre`, draws the body lit by the world, first-person view,
  no hands, thought hover) and `FormDraw`.
- **Changed:** the `phase` payload is now a brief form for players (2.5-5 s by rarity; mobs keep invisibility +
  Resistance); `CastingService.press` breaks a form before any other cast; `CastingService.switchOff`;
  `Targeting` hits what a veil passes through every pulse. Six demo relics (`veil_*`, `phase`).
- **Previews:** `/mnt/project-files/caster-forms/*.gif` rendered from the real core classes (harness in the session
  scratchpad: a Java dump fed to `tools/mock_physical_vfx.py`).
- **Check in game:** each demo relic: the player model is replaced, the form follows walking/turning/crouching and
  looks lit by the world (dark in caves); zombies' blows and arrows pass through (the form flinches, a soft sound);
  fire hurts a shade, a creeper hurts gas, water hurts lightning; the gas form fits under a 1-block gap and drifts
  down; lightning zips when sprinting and leaves scorches; thought hovers over ground and sinks over drops; hitting
  a mob or casting another relic breaks it; mobs drop you after 3 s; first person shows no hands. Watch for the
  thought hover feeling floaty (`ClientForms.hover`) and the gas eye height (0.45).

## rf88: Shrink and Grow

Piece 2 of the "Caster forms and mobility" thread. Jams chose: on yourself and on targets. Full description in
DESIGN.md ("Shrink and Grow").
- **New:** delivery `resize` (Uncommon toggle; grows for earth/force/blood/fire/lightning/necrotic, shrinks
  otherwise), payloads `shrink` (Shrunk II 8 s on what it hits) and `grow` (Grown I 10 s on you and allies), effects
  `ModEffects.SHRUNK`/`GROWN` (icons in `tools/gen_effect_icons.py`), core `core/form/BodyScale` (+ `BodyScaleTest`),
  server `form/BodyScales` (eases to the wanted size, refuses to grow into blocks, box and eye height via
  `EntityEvent.Size` after `FormShapes`, attribute modifiers, trample, fall damage), `ScalePacket`, client
  `client/form/ClientScales` (eased size, model scaled from the feet in `RenderLivingEvent`, heave + chunks on
  growing, air pop on shrinking, giant footfalls). Forms scale with the body.
- **rf87 fixes from review:** mobs really can't take a formed player as a new target (and brain mobs forget them);
  arrows loading from disk and relic projectiles don't break a form; a form breaks only when another power actually
  goes off (not on a press on cooldown); thought hover can't climb (a hop at most) and gives way to flying,
  swimming, ladders, gliding and riding; FormService/BodyScales clear on server stop.
- **Not compiled against real Forge:** the device link failed twice this session, so only the sandbox javac
  (own symbols) and core tests (362) ran. If IntelliJ flags anything in `form/`, `client/form/` or the edits in
  `CastingService`, `Targeting`, `PayloadApplier`, it's from rf87-rf88.
- **Check in game:** the resize demos (grow 2.5x: ground heaves, steps shake, small mobs trampled; can't grow under
  a low roof; shrink 0.35x: pop, fits under slabs, soft landings), shrink bolt on a zombie, grow near a friend.

## rf89: orbiting constructs are real weapons and blocks

Piece 3 of the "Conjuration and kinesis" thread. Jams picked "rolled forms": orbits roll blades, spears, boulders or
crystal shards. Full description in DESIGN.md ("Orbiting constructs").
- **New:** `core/conjure/OrbitSpec` (+ `OrbitSpecTest`), `cast/Orbits` (contact hits per tick, boulders swat
  projectiles, the hurl, ring state), `client/vfx/OrbitRender` (3D constructs, assembly, scraping, shedding, flights
  and lodged weapons), `VfxPacket` kinds `ORBIT_HIT`, `ORBIT_LOOSE`, `ORBIT_END` (`ORBIT` now carries the ring's
  state), four orbit forms appended to the pool (shipped data re-exported), demos and explainer lines,
  mockup `tools/mock_orbit.py` (GIF in /mnt/project-files/conjured/).
- **Changed:** orbits no longer hit everything within reach each pulse; the old crescent visual is gone.
  `PressBindings.of` takes whether an orbit is up. Mobs with orbits get the same ring (they don't hurl).
- **Verified:** core tests pass; whole mod compiles against real Forge 47.4.23 + Lodestone. **Check in game:** each
  form's look and spin direction (blade edges out, spear points leading), hits only on contact, boulders stopping
  skeleton arrows, scraping chips off walls, sneak-cast hurl (lodging, crumbling, shattering) and regrowth, toggling
  off, a mob with an orbit, `physicalVfx` off.

## rf90: the Awl, the slate and carving runes into block faces (Runic Awling step 3)

Design: DESIGN.md "Runic Awling". Arrays are carved and charged now; they don't fire yet (step 4, the runtime).
- **Panels for anything** (`panel/Panels`): a panel is about a subject string with a resolver per prefix
  ("relic:<seed>" in `RelicPanels`, "face:<dimension>|<pos>|<face>" in `rune/InscriptionService`). Sessions, view
  state, the action check and refreshes moved there from `RelicPanels`; `Panel.subject` is a string now.
- **The Awl** (`ArtifactKind.AWL`, tool, `artifact/ArtifactAwlItem`): bases `scribing_awl` and `graver`, a 3D model
  from `tools/gen_artifact_models.py`. Material tier = the rune tier it cuts, rarity = rank (runes per array, arrays
  kept live), affixes `awl_wright`, `awl_verdant`, `awl_lapidary` open those families (`Awl.of`; a grave family
  affix waits for grave runes). Mines stone at a third of a pickaxe's speed. Use it on a block face to open the slate.
- **The slate** (`core/rune/Slate` lattice on a face, `core/rune/SlatePanel` page, `slate` widget): drag dot to dot
  to pencil a rune in (kept in the panel's view; a shape no rune has, or one the awl can't cut, crumbles with a
  message), the array read back in plain words with its problems, Undo, Clear, Carve (cuts the pencilled runes,
  1 durability each, checks `mayBuild`, spawn protection and a probing `BreakEvent`), Scrape last, the focus socket
  (pick a relic from your pack; it leaves the pack until taken back) and Pour (20 Mana into the charge; 200-800 by rank).
- **Storage** (`rune/Inscription`, `rune/InscriptionData`): per level SavedData by block and face. Breaking the
  block (or an explosion, or placing a block there) loses the carving and drops the focus.
- **In the world** (`network/InscriptionSyncPacket`, protocol 19; `client/rune/ClientInscriptions`): sent per chunk
  as it comes into view and on every change. Grooves are the block's own texture sunk dark with a shadowed upper wall
  and a lit lower bevel (entity render type, world light); the charge lies in them in the focus's colour, filling
  in carving order. Cutting throws real chips of the block (`Rubble.throwChunk`) and block dust; scraping fewer.
- **Tests:** `SlateTest` (8). Mockups: /mnt/project-files/runic-awling/panel_slate.png, groove_face.png.
- **Check in game:** an awl drops or forges; use it on stone: the slate shows the stone; draw ward, enemies, bolt and
  Carve: grooves appear with chips flying; set a relic, Pour: the grooves fill with its colour; break the block: the
  relic drops. Another player sees the grooves but can't change them.
- **Next:** step 4, the runtime: triggers, picks and actions through the focus, traps first (the block heaves).

## rf91: domain establishment (a JJK-style domain expansion)

Jams (2026-10-07): "Static Domain Establishment (styled like Jujutsu Kaisen)", answers 1A 2A 3A 4A. Full description
in DESIGN.md ("Domain establishment").
- **New:** delivery `domain_expansion` (Mythic, added last in `DefaultAxisPool`; shipped data re-exported), rite
  `core/rite/DomainRite` + `DomainRules` (+ `DomainTest`), server `rite/DomainService` (registered in `RiteRuntime`,
  player-only), client `client/vfx/DomainFx`, `VfxPacket` kinds `DOMAIN_OPEN/CLOSE/STRIKE` (protocol 20),
  `TerrainSpikes.vanish` (removal without the per-block crumble), `ConjuredRise` ghost cap raised to 900.
- **Verified:** core 394/394, whole mod compiles against real Forge 47.4.23 + Lodestone.
- **Review fixes:** a clash's winner builds over the loser's falling shell (no ring of holes); the shell's layer is
  protected wherever it's natural ground (no digging or blasting through it, digging from outside wears it); anything
  that still gets out (a door left in the wall, a power) is put back; logging out still burns your relics out; an
  old backstop melt can't open a newer shell; crack packets only when cracks deepen, none to clear uncracked blocks.
- **Defaults picked:** the dome is a full sphere's skin (seals caves under you too); players without scoreboard teams
  are hit by the sure-hit (it's a fight power); casting again while it stands releases it (and burns out); one
  domain per player.
- **Check in game:** the `domain_expansion` demo relic among zombies: walls grind up and the crown closes, the
  title shows, the floor tiles over, a shard flies into each zombie every couple of seconds. Inside, try to dig
  out, pearl out, and break the wall (all refused). From outside, punch/dig/shoot/TNT the wall: cracks spread and
  it caves in at 0. A friend with a barrier shell inside (the shard only chips the shell). Two players casting
  domains next to each other (clash). After it falls, every relic slot is on cooldown. Watch the frame rate while
  the shell rises (several hundred ghost blocks at once) and while the floor is down (~200 tiles).

## rf92: carved arrays fire (Runic Awling step 4: the runtime and traps)

- **Runtime** (`rune/ArrayRuntime`): each level tick, the live arrays (carved with no problem, a focus when their runes
  borrow one, in a ticking chunk) run round robin within `Scheduler.BUDGET` (64). Timing is pure in
  `core/rune/ArrayClock` (`ArrayClockTest`): triggers with and/or/not, rest after each trigger, cost paid up front,
  "every" skips, delays and repeats queued `REPEAT_GAP` (4) ticks apart; picks nearest, weakest, strongest or all
  (times fork). Compiled programs are cached on the `Inscription` until it or the runes change.
- **Triggers now:** ward, tripwire (along the face's normal), pressure (the block space in front of the face),
  sight (in front, line of sight), pulse, struck (a player's blow or a projectile on the block), powered (redstone),
  stocked (a container block with items). Signals and ripeness wait for step 6.
- **Who:** enemies (monsters, and players when PvP is on), monsters, players (PvP only), animals, undead. Never the
  carver, their thralls or pets, creative or spectating players.
- **Actions now:** emit (the focus's payload on the target), bolt (the focus's real projectile, leading if asked),
  spike (an eruption under the target, lifting it, with the payload), snare (rooted), slow, pull, push. The focus is
  cast by a stand-in (`FakePlayer` "[Rune Array]" per carver per level) at the face, so the carver's stats and
  artifacts don't follow; mobs hit can't target the stand-in.
- **Firing VFX** (`network/ArrayFxPacket`, protocol 21): the carved block jolts out of its wall and settles (a copy
  drawn pushed out along the face, grooves riding with it), grit and chips fly from the grooves, a floor trap
  heaves the ground round it; ward and pressure traps also erupt with the focus's own trap burst. The grooves drain
  as the charge is spent. Hidden arrays (the hidden rune) show their grooves and slate to their carver only.
- **Check in game:** carve ward, enemies, emit on a floor with a fire relic set and charge poured: a zombie walking
  over takes the payload, the block jolts, the floor heaves; sight + bolt on a wall shoots the relic's projectile;
  pressure + snare + spike; pulse on its own; struck by punching the block; with amplify, repeat, delay, every.
- **Next:** step 5, turrets (a lifted head on a pillar that tracks and recoils).

## rf93: held blessings stop pulsing

Jams (after rf80): "the sound looping is still in, particularly on boons affecting the player where the VFX plays on a
pulse loop along with a sound effect". Cause: while a signature blessing (and a dominion on a mob) lasts, the server
sent a `SWIRL` packet every second, and the client replayed the full transformation swirl each time: a column of light,
a ring, a spiral of particles and the relic's cast sound. rf80's sound gate only faded it to 40%; it still beat.
- `SWIRL` with strength below 1 now plays `RelicVfx.held`: no sound, no column or ring. A few flecks of the element
  shed off the body's surface and drift the way the element moves (embers rise, drops and grit fall), living 26 to 42
  ticks so each second's flecks overlap the last into a steady trickle; one in five pulses a single fleck catches the
  light. Sized to the creature: senders pass `position + (0, height, 0)` as `b` and half the width as the radius.
- The one-off swirl when a blessing fills (`onFull`, strength 1) is unchanged.
- **Check in game:** hold a mend/shell/radiance blessing for 10 s (no repeating sound, no flashing column, faint
  flecks), on a Facsimile too; a dominated mob looks the same.

## rf94: turrets (Runic Awling step 5)

- **What makes one** (`rune/Turrets`): an array with a bolt rune, carved on the top face of a pillar two or more full
  blocks tall, with room above, live (its focus set). It shoots the focus's real projectile from its barrel's mouth.
- **The head** (`client/rune/ClientTurrets`): built of the top block's own texture (collar, squat head with a brow,
  barrel, darker muzzle). It grinds up out of the block with chips when the turret wakes (its focus is set), turns
  after what the server says it watches (`network/TurretPacket`, protocol 22, sent when the nearest pickable target
  changes) with a short lag, sweeps slowly when idle, and on firing the barrel slides in, the head nods up and grit
  puffs from the mouth (`ArrayFxPacket` on a turret recoils instead of jolting the block). Mockup:
  /mnt/project-files/runic-awling/turret_head.png.
- **Check in game:** two stone blocks stacked; on the top face carve sight, enemies, bolt; set a projectile relic and
  pour charge: the head rises; walk a zombie past: the head follows it with a lag and fires, recoiling; the
  projectile leaves the barrel. Break the lower block: it stays a turret until the face next syncs (known gap).
- **Next:** step 6, machines (signals and links, ripe, pulse_out, latch, shove, ferry, harvest, sow, craft, kindle).

## rf95: forms are parries; walk cadence follows size

Jams's two follow-ups in the "Caster forms and mobility" thread (2026-10-07).
- **Forms are parries, never a state.** `veil` lost its toggle tag: a cast is a parry of `VeilForm.parryTicks`
  (10/12/14/17/20 ticks by rarity), as is the `phase` payload (sustained casts no longer hold it). After a parry
  ends, `FormService.phase` refuses another for `PARRY_COOLDOWN` (40 ticks), whatever relic asks. The old touch
  damage on sustained pulses is gone; instead a veil's parry ripostes: the first living attacker whose blow is
  cancelled takes the relic's payloads (`FormService.riposte`, via `EffectRunner.resolve`). Mobs' phase stand-in
  (invisibility + resistance) also lasts only the parry. The toggle path in `FormService` (veilSlot, switchOff on
  break) is gone. Explainer and lang lines say "Cast to parry: for Xs ...".
- **Walk cadence.** `BodyScale.cadence(s) = speed(s) / s`; `client.form.ClientScales.pace` keeps that share of
  each tick's walk-cycle advance (giants' legs swing slowly, tiny bodies patter). `WalkAnimationState` has no
  position setter, so it adds the difference with one `update(extra, 1)` and restores the speed with `setSpeed`.
- **Verified:** the whole mod (rf87, rf88 and this) compiles against real Forge 47.4.23 + Lodestone with the shared jars in `/mnt/project-files/build-jars/jars/`, 0 errors. **Check in game:** cast the veil as a zombie swings
  (the blow passes, the zombie takes the payload), cast again at once (nothing for 2 s); walk at 3x and 0.25x.

## rf96: the verdant element (plant control)

Piece 4 of the "Conjuration and kinesis" thread. Jams picked "verdant element". Full description in DESIGN.md
("The verdant element").
- **New:** element `verdant` appended last to the pool and to `ElementStyle.INDEXED` (index 13; `RelicSpikeBlock.ELEMENT`
  now 0..13), damage type `relicforge:verdant`, `core/effect/VerdantRules`, `core/visual/VineShape` (+ `VerdantTest`),
  `cast/Verdant` (rooting in `PayloadApplier.applyTo`, growth in `EffectRunner.resolve`), `client/vfx/Vines`,
  `VfxPacket` kinds `VINES` and `SPROUT`, the `leaf` particle (`tools/gen_particles.py`), verdant conjured blocks
  (`tools/gen_conjured_blocks.py`), demos, explainer line, mockup `tools/mock_verdant.py` (GIF in /mnt/project-files/conjured/).
- **Changed:** every per-element table (names, signatures, stats, volatility, ground motion, shells, reactive
  element triggers, body scale grows, wall sounds).
- **Verified:** core tests pass; whole mod compiles against real Forge 47.4.23 + Lodestone. **Check in game:** a verdant
  bolt rooting a zombie (vines climbing, holding, withering), a ground strike on wheat and saplings, claims and spawn
  protection blocking growth, verdant walls and ramparts, status resistance shortening the root, `physicalVfx` off.

## rf97: binding and control (Chained, grapple, telekinesis, quicksand, nullification, duels)

Jams's list (2026-10-07), to the physical VFX standard. Full description in DESIGN.md ("Binding and control").
All new pool entries are at the end of `DefaultAxisPool` (shipped data re-exported); protocol 22.
- **rf97 Chained** (payload `chained`, primitive `chain` [count, seconds]): `core/control/ChainRules`,
  `core/visual/ChainShape` (verlet rope, `ChainTest`), `effect/ChainService` (bindings for every style),
  `network/ChainPacket` + `ChainWrenchPacket`, `client/vfx/Chains`. Chains lance out of the blocks round the target
  (real vanilla chain links, lit), sag, rattle and snap one at a time as it struggles (bigger creatures and Might
  struggle harder; a chained player breaks a chain by swinging). Snapped chains fall and pile, then sink. The fresh
  root is the one rf81 roll against Might; the hold is sized by `StatEffects.statusTicks(target, ROOTED, t)`.
- **rf97b Grapple** (delivery `grapple`): a hook on a chain. Bites terrain: reels you in (sneak pays out, jump lets
  go with a leap). Catches a creature: yanks it to your feet. Let-go is jump, so it needs no extra cast binding.
- **rf97c Telekinesis** (delivery `telekinesis`, channel): `core/control/TelekinesisRules`, `effect/Telekinesis`,
  `network/TelekinesisPacket`, `client/vfx/Grip`. Hold to grip a creature (not bosses) or tear a block loose
  (players only, mobGriefing, hardness under 3, no block entity); it floats where you look inside a lens of bent
  air shedding grit; let go to throw it (it slams into what it hits). Release is the channel ending.
- **rf97d Quicksand** (payload `quicksand`, motif `deep`): `core/control/QuicksandRules`, `block/QuicksandBlock(Entity)`,
  `effect/Quicksand`, `client/vfx/Sand`. The ground's surface turns to sand drawn as the block it was, slumped and
  heaving under a wet sheen; creatures wade, sink and smother; the caster walks on it; jump to climb (Might). It
  sets back on its own and pushes everyone up (Deep: four deep, and a mob still under stays entombed). Needs
  mobGriefing. Mobs roll rf81 root resistance once at first contact (`Quicksand.resists`); players rely on Might.
- **rf97e Nullification** (payload `nullify`): `core/control/NullRules` (`NullZoneTest`), `effect/NullZones`,
  `client/vfx/NullStones`, `VfxPacket.NULL_ZONE`. A ring of basalt standing stones heaves up; inside, no relic
  works for anyone: `EffectRunner.fire` returns, presses fizzle with "Nothing answers here", channels and toggles
  go out, bearers can't cast, relic projectiles die at the edge, a telekinetic grip drops, boons don't answer.
- **rf97f Duel** (payload `duel`, single-target deliveries, player casters): `core/control/DuelRules` (`DuelTest`),
  `effect/DuelService`, `client/vfx/DuelFx`, `VfxPacket.DUEL_TAKE/ARENA/RETURN`. Jams's picks: to the death, 60 s
  limit, arena rolled per relic. Arenas are built in the pocket dimension at x -4096 (minus 64 per slot), z 8192,
  off the realm grid, so the pocket's keeper sends anyone stranded there home. Eleven themes by element (scorched
  ring, ice rink, blood pit, ossuary, foundry...), round or 6/8/12-sided, 9 to 13 blocks, pillars for cover, floor
  patterns. The ground closes over both; the walls rise round them course by course; the winner is given back 3 s
  after a kill (the ground bursts). The fallen's drops and XP land where they were taken from. Leaving the arena
  any other way forfeits. Torn down after.
- **Verified:** core tests and a whole-mod compile against real Forge 47.4.23 + Lodestone (0 errors). Nothing run in game yet.
- **Check in game:** each has a demo relic (`chained`, `grapple`, `telekinesis`, `quicksand`, `quicksand_deep`,
  `nullify`, `duel_fire`, `duel_ice`). Chain a zombie and a big mob (struggle speeds), get chained as a player and
  swing. Grapple up a cliff and onto a mob. Grip a mob and a dirt block, throw both into a wall. Quicksand under
  zombies, walk on it yourself, Deep entombing. Stand in a null zone and try to cast, dash, double jump, fire a
  bolt in from outside. Duel a zombie: arena look, walls rising, kill it (drops at home), lose to it, wait out
  60 s, log out mid-duel and back in. Watch frame rate with several chained creatures.

## rf98: True Flight (a passive boon: wings, hover or soar)

Jams's thread "Caster forms and mobility", piece 3 of 5. Jams chose a **passive boon**: always ready, double-tap
jump to take off, Stamina drains while airborne.
- **Boon** `flight` (Rare+, weight 3, physical, SUSTAINED 5 Stamina/s; magnitude = top airspeed, 10 blocks/s at
  Common +2 per tier, cap 20). Not for mobs (BearerRules.MOB_BOONS leaves it out). Style by first element
  (`core.flight.FlightStyle`): **wings** blood/necrotic/fire/earth/verdant (cruise 0.8x), **hover**
  force/spatial/psychic/lightning (0.5x), **soar** water/ice/void/corrosive (1x, up to 1.5x in a dive).
- **Controls** (`client.BoonInput.fly`, physics in `core.flight.FlightMotion`): double-tap jump in the air takes
  off (checked before double jump, so the second tap is flight's). Wings: jump = a wingbeat (2 Stamina, every 6
  ticks at most), sneak folds them for a dive. Hover: hold jump to climb, sneak to sink, move keys drift. Soar:
  vanilla's elytra sums on the look; jump = a wingbeat. Touching ground (after 6 ticks), water, lava, riding,
  an elytra or running dry lands. `FlightMotion.undoAir` takes vanilla's own air drag and gravity back out, so the
  flight decides each tick's motion exactly.
- **Kick guard:** a dedicated server kicks a survival player who hasn't dropped 1/32 of a block in one tick for
  80 ticks with nothing under them. `FlightMotion.KickGuard` dips 0.05 for one tick every 60 without a drop and
  gives it back the next: no `mayfly` (which would be saved to the player's file).
- **Server** `flight.FlightService`: start (refuses and sends STOP if no boon/Stamina), per-tick drain and landing
  (from `BoonService.tick`), beat charge, `FlightPacket` (START/BEAT/STOP) to trackers, StartTracking, stop on
  dimension change and respawn. `BoonPacket` gained FLIGHT_START, FLIGHT_STOP, BEAT. `SpatialCore.flying()`.
- **Looks** (`client.form.ClientFlight`, `core.flight.WingRig`): three-bone wings on the back. Feathered (fire:
  charred with burning tips, shedding embers and feathers; earth: slate plates, shedding pebbles that bounce;
  ice: glassy blades, shedding shards; verdant: leaves) or membranes on finger bones (blood, necrotic torn,
  water translucent, void, corrosive torn; dripping or shedding tatters). They grow out of the back on take-off,
  beat with the tips lagging, fold for a dive, sweep back as a soarer speeds up (vapour trails from the tips),
  and fold away on landing. Shed bits see-saw down and lie where they land. The body leans into flight (a soarer
  nearly flat), turned about the hips in `RenderLivingEvent.Pre`. Hover has no wings: a downwash blows the
  ground's own dust (block particles), loose chunks (`Rubble`) and bent air (`AirDistortion`) outwards.
- **Verified:** core tests (FlightTest: styles, undoAir, hover/wings/soar physics, kick guard, every material's
  wings grow, shed, stay above the floor and fold away); whole mod compiles against real Forge (shared jars).
  **Check in game:** each demo (`boon_flight_wings`, `_hover`, `_soar`); a dedicated server for 10 s of hovering
  (no kick); landing folds the wings; others see your wings; the explainer lines.

## rf99: element kinesis (held mass)

Piece 5 of the "Conjuration and kinesis" thread. Jams picked "held mass" and "borrow". Full description in DESIGN.md
("Element kinesis").
- **New:** delivery `kinesis` (pool last), `core/kinesis/KinesisRules`, `core/visual/KinesisShape` (+ `KinesisTest`),
  `cast/Kinesis` (pulse from `Targeting` shape `KINESIS`; release from `CastingService.release` through
  `PressBindings.releaseAction`; drop from `endSustained`; mobs hurl in `BearerService.endSustained`),
  `effect/BorrowedBlocks` (saved data, returns blocks), `client/vfx/KinesisFx`, `VfxPacket` kinds `KINESIS_*`
  (protocol 24), `LiquidShape.LAVA`, `Conjuring.wall(ctx, point, look, half)`, `Fx.elements`, explainer lines,
  tooltip hint, five demos (`kinesis_earth/water/ice/blood/lava`), mockup `tools/mock_kinesis.py`
  (GIF in /mnt/project-files/conjured/).
- **Verified:** core tests pass; whole mod compiles against real Forge 47.4.23 + Lodestone. **Check in game:** each
  demo; the mass following your aim; hurl, sneak-release wall and whip; holes filling back in 5 s; a block placed in a
  hole stays (the borrowed one is lost); quitting mid-hold (blocks back after reload); spawn protection and claims;
  mob griefing off for monsters; `physicalVfx` off.


## rf100: light and stealth (flare, Vanish, Truesight)

Jams's thread "Caster forms and mobility", piece 4 of 5 (first part; a dusk zone and a prism beam may follow).
- **Flare** (composed payload `flare`, utility/light, on area, ground, projectile and zone deliveries): where the
  power lands a flare pops up 4 blocks, opens a little canopy and drifts down burning for its seconds (20 by
  default), dripping sparks and smoke, then the spent casing drops (`core.light.Flare`, deterministic from a seed so
  clients fly the same path). It lights the area for real: an invisible `flare_light` block (light 15, no shape,
  replaceable) rides along at the flame, only in air, and removes itself on its own scheduled tick once
  `effect.Flares` stops holding it (so a crash or unload never leaves stray lights). `FlarePacket`,
  `client.form.ClientLights`.
- **Vanish** (delivery `vanish`, Uncommon, self-only toggle; Jams chose "until you strike"): switched on you are
  wholly invisible, armour and held items too, while Mana drains as a toggle. Striking, shooting or casting any
  other relic reveals you and switches it off (`stealth.Vanish.reveal`, also called next to every
  `FormService.breakForm` in CastingService). Creatures can't pick you out beyond 2.5 blocks (`Vanish.NOTICE`) and
  drop you if they're already further. Watchers see only a shimmer of bent air as you move and your footprints in
  soft ground, which fade (`client.form.ClientVanish`). `VanishPacket` to trackers and self.
- **Truesight** (boon `truesight`, senses, Uncommon; reach 12 blocks at Common +4 per tier, cap 32): within reach
  you see vanished players, bodies inside intangible forms, disguised mimics (reveal forced) and hidden rune arrays
  (`client.form.ClientTruesight`, hooks in ClientForms, ClientInscriptions and FacsimileRenderer).
- PROTOCOL 27.
- **Verified:** core tests pass; whole mod compiles against real Forge (shared jars). **Check in game:** demos
  `flare`, `vanish`, `boon_truesight`; a flare in a cave (light moves with it, gone after); vanish then hit a mob
  (revealed, toggle off); a zombie losing you at range; footprints on sand; truesight against a vanished second
  player and a mimic.

## rf101: Navigation (a survey relic: sand map, thread to your waymark, dust)

Jams's thread "Caster forms and mobility", piece 5 of 5. Jams chose a **cast relic**.
- **Delivery** `survey` (Uncommon, self-only, utility/navigation). Radius 32 blocks at Common, +16 a tier
  (`core.nav.SurveyRules`). Server `nav.Survey`.
- **Cast:** a sand model of the land (`core.nav.SandTable`, 24x24 columns sampled from the heightmap, or the floor
  near you under a roof, coloured by map colour, relief-shaded) heaves up out of the ground 2 blocks in front of
  you, column by column from the middle, stands 13 s, then slumps back from the rim, sand trickling off. Pins:
  brass with a turning ring for you, blue for players, red for monsters, pale for the rest (vanished players get
  none); the client keeps each pin on its creature while it can see it. A red flag marks your waymark, or leans
  out from the rim the way to go when it's off the map. A ring of dust rolls out over the ground to the radius,
  kicking up the ground's own grit, and sand dust keeps falling off everything it found for 10 s.
- **Thread** (`core.nav.Trail` + `core.nav.Clew`): A* over standable blocks (step up 1, drop up to 3, no corner
  cutting) within 64 blocks; a far or walled-off waymark gets the route to the reached spot closest to it. A ball
  of red thread (the relic's colour worked in) rolls along it, unspooling a thread pegged down every 6 blocks;
  after 30 s it's reeled back in.
- **Waymark:** sneak-cast drives the stake where you look (96 blocks, else at your feet) through cast bindings
  (`SurveyRules.WAYMARK_ACTION`, priority 5, above the secondary); free and allowed on cooldown. Or
  `/waymark x y z` (anyone), `/waymark clear`. Kept in the player's persistent data per dimension, copied on death.
  Your own client draws the stake (a wooden post with a rippling red pennant) within 192 blocks.
- `SurveyPacket`, `WaymarkPacket`, `client.form.ClientSurvey`. PROTOCOL 28.
- **Verified:** NavTest (route straight, round a wall, up stairs not cliffs, far waymark leads the right way,
  flyers start from the ground, map stays on its square above the ground and goes, thread lies on the ground and
  is reeled in, sneak-cast binds to the waymark above the secondary); whole mod compiles against real Forge.
  **Check in game:** demo `survey`; pins following mobs; the map in a cave and the Nether; `/waymark` then cast
  from 100 blocks away (the thread leads off the right way); waymark after death and in another dimension.

## rf102: machine arrays (Runic Awling step 6)

- **Machine runes run once per firing** (`rune/Machines`), not once per target; `ArrayRuntime.fire` hands every WHAT
  rune whose type doesn't act on targets (`RuneTypes.Type.targets`) to it.
- **Signals.** `signal` (WHAT) reaches the carver's own nearest 4 listening arrays within 8 blocks
  (`Scheduler.links`); they hear it from the next tick for `HEARING_TICKS` (10), and the `signal` trigger holds while
  they do (cleared when it fires). A chip of the carved block is flicked from face to face and clacks off as rubble.
- **Redstone and light** go through `block/RuneFieldBlock`, an invisible, replaceable, collisionless block in the air in
  front of the face (only ever placed in air; gone when neither is wanted, when the carving is scraped or lost, or
  when the carved block changes). `pulse_out` powers it for `ticks`, `latch` flips it, `kindle` lights it (15) for
  `seconds` while embers and smoke creep out of the cuts. It strongly powers the carved block (like a lever on a
  wall) and weakly its neighbours. The `powered` trigger ignores its own field, so a latch can't set itself off.
  Timers live on `Inscription` (pulseUntil, litUntil, latched; saved) and run out in `ArrayRuntime.onLevelTick`.
- **shove** slides the block in front one block per hop with a real moving piston (`distance` hops, `SLIDE_GAP` 3
  ticks apart); never block entities, unbreakables, obsidian, or a carved block.
- **ferry** moves up to `count` items from the carved container (any item handler) to the first container it faces
  within 8 blocks. **harvest** reaps ripe crops, nether wart, cocoa and berries within `radius` of the block in front
  (16 per firing), replants and sends drops into the carved container (else drops them). **sow** plants bare farmland
  from the carved container. **craft** makes the item in a frame on the carved block from the carved container's
  items (any crafting recipe for it), puts it back in, and turns the frame's item a notch. **ripe** (WHEN) looks over
  its crops twice a second.
- **Seen moving:** every moved item flies in a tumbling arc and lands with a puff (`network/MachineFxPacket`,
  `client/rune/ClientFlights`, protocol 29).
- **Check in game:** a chest with a face carved `pulse, ferry` facing another chest 3 blocks off: items arc across.
  A face carved `powered, latch` beside a button and lamp: the lamp toggles. Two arrays: `struck, signal` and
  `signal, kindle`: hit the first, a chip flies and the second smoulders and lights up. Farmland with a chest carved
  `ripe, harvest, sow`. A chest carved `stocked, craft` with planks inside and a stick in a frame on it.
- **Known gaps:** machine runes don't check claims around them (the carving itself was checked); the `items` WHO rune
  still does nothing.
- **Next:** step 7, Smith's Guide pages for the awl, slate and runes.

## rf103: flight fixes (Jams's playtest)

- **Flight now costs Stamina:** Stamina regen (8/s) was outpacing flight's drain (5/s at most), so it felt free.
  Stamina no longer regenerates while flying (`CastingService.tick`); a full bar is about 20 s of flight, less
  with wingbeats.
- **Bigger wings with longer feathers** (`WingRig`): bones 0.46/0.66/0.60 (were 0.36/0.50/0.46), primaries up to
  1.0 long (were 0.58), more feathers per bone (4/9/9) and a denser covert row.
- **Your own wings aren't drawn in first person** (a soarer's lay flat across the view); what they shed still shows.

## rf104: Smith's Guide chapter for Runic Awling (step 7)

- New chapter `runes` ("Runic Awling", after Signatures) in `core/guide/GuideContent`, four pages:
  `visual/SlateDemo` (a ghost hand chalks ward, enemies, emit on a stone slate with the real dot grid and shapes
  from `core/rune`, carves each with chips, and the clauses fill in beside it), `visual/ArrayDemo` (a relic set into
  the face, Mana poured until the grooves fill, a zombie walks into the ward, the block jolts and the hit lands),
  `visual/MachineDemo` (ferry wheat chest to chest, latch flips a lamp) and `visual/RuneTable` (every rune by clause;
  hovering one shows it carved into stone with a dot at its start, via the new `Canvas.hovering`; `RuneTest` keeps
  its shapes in step with the shipped runes).
- **Check in game:** open the Smith's Guide, Runic Awling chapter: the four pictures play and the captions fit.
- **Next:** the Mythic stack language for awls (Jams: later).


## rf105: quicksand drawn like heaving turf; the grapple is a real rope

Jams (after rf97): quicksand blocks rendered see-through (twice: the block entity renderer showed nothing, both
through `renderBatched` and quad by quad), and the grapple "isn't particularly nice to use ... letting the chain
back out, swinging while on the end of a chain".
- **Quicksand:** drawn in `client/vfx/Sand.render` (RenderLevelStageEvent AFTER_PARTICLES), the exact path `Heave`
  uses for its block copies; loose blocks are tracked from `QuicksandBlockEntity.onLoad`. The BER does nothing.
- **Grapple:** a pendulum rope (`ChainRules.swing`, tested). Hanging from terrain: hold jump to climb, hold sneak to
  let the chain back out (up to 32 blocks), movement keys pump the swing; air drag on the swing is mostly given
  back so it carries. Casting the relic again lets go (cast binding `grapple_release`, works on cooldown) and the
  swing's speed carries you. The client owns its own chain length and tells the server (`ChainWrenchPacket` now
  carries it; protocol 30). Lasts up to 30 s. Jump no longer lets go.
- **Check in game:** quicksand on sand, stone and grass looks solid and slumped; hang from a ceiling, climb, let
  out, pump a swing, cast to let go at the bottom of the arc and fly.

## rf106: survey slices (underground floor plans)

Jams: a survey should stay useful in a cave or the Backrooms. Under a roof (`has_ceiling`, so the Backrooms and
the Nether), or underground (no sky above you and the surface more than 6 blocks up), the map is a **slice**: a
floor plan of your level (`nav.Survey.sliceCell`). Each column is 1 block (so the map covers 24x24 blocks); it's
a wall when two of the three blocks from your feet up are solid, drawn tall in the stone's colour with a paler cut
top, else the floor (up to 6 down) in the floor's colour, darkened; deeper drops are dark. Look steeply down or up
(pitch over 50 degrees) as you cast for the slice 6 blocks below or above. Pins only count creatures within 8
blocks up or down. Numbers in `core.nav.SurveyRules` (SLICE_*). Explainer line `delivery.survey.slice`.

## rf107: the waymark is its own relic (split from the survey)

Jams: separate the waymark stake and the map into two relic effects.
- `survey` now only raises the map (with your waymark's flag on it if you have one) and sends the dust pulse.
- New delivery **`waymark`** (Uncommon, self-only, utility/navigation): cast rolls the thread along the route to
  your stake (`nav.Survey.thread`, `ClewPacket`); with no stake in this dimension, the cast drives one. Sneak-cast
  drives the stake where you look (the cast binding moved from survey to waymark). `/waymark x y z` unchanged.
  Messages when no way is found or the route only gets partway. Demo `waymark`. PROTOCOL 31.

## rf108: alchemy, step 1 (the core)

Jams asked for alchemy (design and answers in DESIGN.md "Alchemy"). Step 1 is the pure core, `core/alchemy`:
reagents from `relicforge/reagent/*.json` (68 shipped, written by `tools/gen_reagents.py`; loaded with the axis data
into `RelicContent.reagents()`), the brew plan, composition into effects, toxicity, grading and the signatures that
let a brew's facets ride the relic stack code. Tests: `AlchemyTest` (13). Nothing in game uses it yet; next is the
flask, drinking and the effects.

## rf109: navigation senses (payloads for survey and waymark)

Jams: "hostile seeking, expanded range and anything else" for survey and waymark. Seven payloads only those two
deliveries take (requires the `navigation` tag; composed `sense` primitive is a no-op, `nav.Survey` reads the
genome's payloads via `core.nav.Sense`). On a survey each changes what the map shows; on a waymark the first
destination sense in the relic's order decides where the thread leads (none: your stake).
- **quarry** (hostile seeking): map pins only monsters, which glow 10 s; thread to the nearest monster within 48.
- **kin**: the same for players; thread to the nearest player within 256.
- **farsight** (expanded range): map covers twice the land (slices too); thread searches twice as far (Trail reach
  128, node cap scaled).
- **prospect**: crystal pins on ore veins (scan up to 32 out, 12 up/down, one pin per vein, in each ore's colour);
  thread to the best ore within 24 (`Sense.ORE_RANK`).
- **cache**: box pins on chests/barrels (block entities that are Containers, loaded chunks only); thread to the
  nearest unopened loot chest, else the nearest container.
- **grave**: cross pin where you last died; thread back there (vanilla's last death location, same dimension).
- **hearth**: red box pin on your bed; thread home (respawn point, else world spawn in the overworld).
New pin kinds ORE/CACHE/GRAVE/HOME and a per-pin colour (`SandTable.Pin.rgb`). `nav.Seek` finds things.
Demos `survey_quarry`, `survey_prospect`, `waymark_grave`, `waymark_hearth`. PROTOCOL 32.

## rf110: the grapple chain settles, and swings have to be pumped

Jams's playtest: the chain was too springy and the keys steered the swing too hard. `ChainRules.swing`'s
pull no longer stacks on speed already heading for the hook (a caught fall stops at the chain's length
instead of bouncing back into slack), and it is softer (GRAPPLE_PULL 0.2, max 0.25). SWING_PUSH is 0.008
(was 0.03): one pass of the keys barely lifts the swing, so crossing a chasm means pumping back and
forth. Tests: `aFallCaughtByTheChainDoesNotBounce`, `oneSwingOfPumpingIsNotEnough`.

## rf111: alchemy, step 2 (flasks and what brews do)

- **The flask** (`item/FlaskItem`, `relicforge:flask`): its brew in NBT (`alchemy/BrewNbt`, with the game time it
  was brewed for freshness). A draught is drunk (32 ticks); a splash flask is thrown (`entity/ThrownFlask`, bursts
  over 3 blocks with vanilla's coloured splash); an oil is used with a melee weapon in the other hand and coats it
  (`RelicforgeOil` on the weapon, with its blows left; tooltip line on the weapon). 3D models by form
  (`tools/gen_flask.py`: round draught, squat splash with a cord grip, slim wax-sealed oil vial; the liquid is
  tinted with the brew's colour, `alchemy/BrewColours`). Fourteen sample brews in the creative tab
  (`core.alchemy.SampleBrews`).
- **In play** (`alchemy/AlchemyService`): facets go on `Afflictions.blessings` / `marks` keyed by the brew, as a
  stand-in relic genome and the signature from `Brewing.signature`, so they show on the stack display and the relic
  signature code works them (draught/splash full at once; an oil lays a stack a blow, its blessings on the wielder).
  Reserves restore at once plus a Replenish tail; elixirs are effects that raise one attribute (or mana regen x10%,
  stamina regen x10%, status resist +3% a point); cleanse strips harmful effects, afflictions and damage over time;
  oddities are vanilla water breathing, night vision, fire resistance, or Shrunk/Grown.
- **Toxicity:** the Toxicity effect's time is the number (60 ticks a point); milk doesn't clear it; Vitality takes
  extra off every 5 s (`alchemy/AlchemyEvents`). Past 100: nausea and poison, restoratives stop. A thin strip over
  the Mana/Stamina bars shows it (`CoreHudOverlay.toxicity`).
- **Effects** (`registry/AlchemyEffects`): toxicity, replenish_mana/stamina/health, elixir_* (nine); icons in
  `tools/gen_effect_icons.py`. Drinking a new effect names it once ("New brew effect learned"), kept in the
  player's persistent data for the guide later.
- **Check in game:** each sample flask (drink, throw, coat a sword and hit things); the stack display shows a
  draught's blessings; toxicity strip and poisoning past 100; flask models in hand, on the ground and thrown.

## rf112: World Shaper (a very, very rare Mythic survey that terraforms)

Jams asked for it and chose "push and pull". Delivery `world_shaper` (Mythic only, weight 1; self-only,
utility/navigation, so senses apply). Casting raises the survey model (48 blocks around, so each column is a 4x4
patch) that stands 60 s. While it stands, look at a spot on it: **cast raises the real land there, sneak-cast
lowers it** (`SurveyRules.SHAPE_RAISE/LOWER`, through cast bindings only while you're aiming at the model,
`nav.Shaper.aimed`). Each press heaves a soft mound 2 blocks high at the middle, tapering over 1.25 columns
(`SurveyRules.shapeAmount`), at 0.4 Mana a block, even on cooldown; each press keeps the model up 60 s more.
- Raising: the surface block rides up on a column of what was under it; entities standing there ride up too.
  Lowering: the surface block sinks onto what's left; dug-out blocks drop as merged stacks at your feet.
- Never touches unbreakable blocks, block entities, fluids, logs, leaves or non-full blocks; asks
  `mayInteract`, spawn protection and a Forge `BreakEvent` (claim mods) per column. Under a roof or underground
  the model is a slice and can't shape ("open sky" message).
- Server keeps each shaper's model (`nav.Shaper.Model`, a core `SandTable` traced with `SandTable.aim`); after a
  press it re-samples the land and sends `SurveyPacket` with `reshape` set, and the client's standing model
  heaves column by column to match (`SandTable.reshape`, sand spilling). SurveyPacket gained `life` and
  `reshape`. PROTOCOL 33.
- `ExportShippedData` now also leaves `data/relicforge/relicforge/reagent` alone (alchemy's data).

## rf113: alchemy, step 3 and 4 (the lab and its minigames)

- **Blocks:** Athanor (`block/AthanorBlock`, `AthanorBlockEntity`, `menu/AthanorMenu`, `client/alchemy/AthanorScreen`)
  and the four `LabStationBlock`s (`LabStation`: Mortar, Crucible, Alembic, Sealing Bench). They face their placer,
  carry `tier`, upgrade through `WorkshopService.tryUpgrade`, and are in `ModBlocks.workshop()` (tier tint, tier
  item models, guide icons). Models: `tools/gen_item_models.py` (copper, glass with cutout, wax, brew, marble,
  powder materials) and `tools/gen_station_tiers.py` (the tier plinth, neon and emblems). Recipes, loot (copy_state
  tier), mineable tags.
- **Flow** (`alchemy/LabService`, `alchemy/Lab` scan and reagent lookup): Begin takes what the `BrewPlan` uses (one
  of the base, its bucket or bottle back; up to 4 of each stack; a bottle per flask) and hands out the brew vessel
  (`item/BrewVesselItem`, the `BrewState` under `RelicforgeBrewState`, tinted with the brew so far). Each station
  opens its game with `LabOpenPacket`; `LabResultPacket` comes back. The Resonance Altar: `WorkshopService.useStation`
  and `result` hand a brew vessel to `LabService.useAltar` / `altarResult` (a `StageOpenPacket` with
  `BREW_JOB`); a collapse spills the brew. The Sealing Bench's result (with the form) turns the vessel into flasks.
  Skip (accessibility) bottles a Plain draught at once. `PROTOCOL` 33.
- **Screens** (`client/alchemy`): `LabScreen` over the shared `client/workshop/MinigameScreen` (taken out of
  `WorkshopScreen`); Grind, Steep, Distil, Seal. Mouse circling in the bowl or A/D; Space for the main action.
- Brew discoveries and brewing mastery now live in the player's death-surviving data.
- **Check in game:** build a lab (all four stations plus an altar), load water + sugar + lapis + bottles, brew start
  to finish; a two-element brew at the altar; upgrade a station; the vessel's tooltip and colour; skip.
- **Next:** step 5, rune seals (a When clause carved into the seal: the flask drinks itself) and array doses; then
  step 6, the Smith's Guide chapter.

## rf114: alchemy, step 5 (rune seals and array doses)

- **Runes:** `tools/gen_runes.py` adds Wounded (`dqdq`), Casting (`wqqw`, tier 1), Burning (`eqwqe`) as seal-only
  When runes (`RuneTypes.SEAL_ONLY`; `ArrayCompiler` says `seal_only`) and Dose (`qeqe`, What, needs a `brew` focus).
  `Focus.BREW` marks a flask focus; `ArrayCompiler` turns down emit/bolt/spike on one (`focus_brew`). The guide's
  `RuneTable` lists them (rows a touch tighter to fit).
- **Seals:** `core/alchemy/SealRunes` compiles (one When from `RuneTypes.SEAL_WHEN`, twists from `SEAL_HOW`, room
  `SealRunes.MAX` by rank); `core/alchemy/SealPanel` is the bench's slate page (pencil, Press, Break).
  `alchemy/Seals` resolves the `seal:<pos>` panel (opened from `LabService.useStation` when an awl is held), stamps
  `RelicforgeSeal` on the flasks, and runs the triggers: a per-player watch for wounded/burning/sight/pulse each
  tick, `LivingHurtEvent` for struck, `Seals.cast` from both cast paths in `CastingService`. Tooltip lines from
  `Seals.lines`. `AlchemyService.drink` takes a strength and a toxicity multiplier.
- **Doses:** `alchemy/Doses` (`RelicforgeDoses` on the socketed flask, `Brewing.DOSES`); `InscriptionService` offers
  flasks as focus candidates and fills them on setting; `ArrayRuntime.fire` doses targets
  (`AlchemyService.dose`) and spends one per firing.
- **Look:** sealed flasks wear a wax cap and a stamped wax medallion (`tools/gen_flask.py`, `stamp.png`, the
  `relicforge:sealed` item property).
- Tests: `SealRunesTest` (8).
- **Check in game:** seal a stack of healing draughts with Wounded, take damage below 40%; a Struck splash; an oil
  with Casting; Amplify's tooltip; a flask in an array with Ward + Dose spending its doses down to an empty socket.
- **Next:** step 6, the Smith's Guide chapter on alchemy, with stills and GIFs.

## rf115: alchemy, step 6 (the Smith's Guide chapter)

- **Chapter "alchemy"** in `GuideContent`, after Runic Awling: `LabMap`, a `CraftGrid` of the five lab blocks,
  `AthanorDemo` (a real `SampleBrews` brew filling the preview), `GrindDemo`, `SteepDemo`, `DistilDemo`,
  `SealBenchDemo` (each drives the real core game with a ghost player), `FormsDemo`, `ToxicityDemo`,
  `SealRunesDemo` (the Wounded rune drawn on the real lattice, then a seal breaking), `DoseDemo`. Shared drawing in
  `visual/AlchemyArt`. `Icon.brew(sample, sealed)` names a sample-brew flask; `client/guide/GuideIcons` makes it.
- **Offline page renderer:** `tools/guide_preview/render.sh <chapter> <page> <frames> <ticks> <name>` draws any guide
  page into `build/guide_preview/<name>.gif` (a Java `Canvas` onto an image; icons from `tools/guide_preview/icons`,
  rendered with `tools/preview_models.py`). The chapter's GIFs are in project files `alchemy/guide/`.
- **Check in game:** open the guide's Alchemy chapter; icons (the flasks especially) and text sizes in the real font.
- Alchemy's six steps are done. Open: playtesting and balance.

## rf116: guide polish (lab page and recipe tabs)

- **Lab page** (`LabMap`) now mirrors the forge's `WorkshopMap`: the Athanor in a 6-block ring, numbered stations
  (mortar, crucible, altar, alembic, sealing bench), a player carrying the brew vessel round them, and a step list
  on the right. Hovering a station icon shows what that step does (`guide.relicforge.ui.alchemy.does.*`).
- **Recipe pages** (`CraftGrid` with more than one recipe) show a tab row of result icons. Hovering a tab shows that
  recipe at once and pauses the cycle; otherwise it cycles faster than before. A single recipe keeps the old layout.
- **Renderer:** `PREVIEW_OPTS='-Dmouse=x,y;x,y -DmouseEvery=22'` walks a pointer through picture coordinates
  (one point every N frames; `-1,-1` means no hover) so hover behaviour can be shown in a GIF.
- GIFs: project files `alchemy/guide/lab_v2.gif`, `alchemy_recipes_hover.gif`, `workshop_recipes_hover.gif`.

## rf117: longer parry forms

Jams: about 3 s on average, cooldowns balanced to match. `VeilForm.parryTicks` is now 2.5 s at Common up to 3.5 s
at Mythic (50/55/60/65/70 ticks, average 3 s); the lockout after a parry (`PARRY_COOLDOWN`) is 7 s (was 2 s), so a
form is up at most a third of the time. A veil relic's own cooldown is now the parry plus the lockout
(`CastProfile`), so it never shows ready while a cast would be refused. Applies to all four forms.

## rf118: waygates on the relic panel: checkpoints and permanent portals

Jams asked for the waygate to use the G panel: two-way gates at Rare, one checkpoint at Fabled, permanent checkpoints
with portals between them at Mythic, plus motifs and anything else that makes it hit harder.
- **Tiers** (`core/gate/GateSpec`, read from the rite with the rarity filling in for relics forged before rf118):
  Rare is the cast pair, both ways. Fabled keeps 1 checkpoint; sneak-cast opens a gate home to it from any distance
  (`WaygateRite.actions`: cast = `gate_open`, sneak-cast = `gate_home` only when a checkpoint is reachable, so the
  secondary keeps sneak otherwise). Mythic keeps 4 (6 alone) and each can hold a permanent portal to another.
- **Panel page** `gates` (`core/gate/GatesPanel`, `RiteHandler.panel/apply` in `WaygateService`): open gates and
  Close; checkpoints strip, name, where, Portal leads to (Mythic; a new portal is two-way unless the far end already
  leads somewhere; other dimensions greyed without Far Shore), Open a gate here, Sneak-cast to here, Move it here,
  Remove, Set a checkpoint here (not in folds or the Backrooms).
- **Saved:** `rite/WaygateSavedData` (`relicforge_waygates` on the overworld): checkpoints, plus per relic a `Keeper`
  (passage, motifs, colours, home) refreshed whenever the relic is cast or its panel opens, so portals work with the
  relic stowed or its owner offline (allies-only portals then pass only the owner's pets and thralls).
- **Passing** (all gates): walkers come out turned by the angle between the two facings (`core/gate/GateTurn`) and
  keep their motion; projectiles (same dimension) and item entities pass; one global held set means nobody bounces
  between a gate home and a portal on the same checkpoint. Cross-dimension creatures and items use `changeDimension`.
- **Motifs** (`slingshot` Rare+, `far_shore` Fabled+, `waystation` Fabled+, all `requires_any rite:waygate`, at the
  end of `DefaultAxisPool`; shipped data re-exported, so other entries' `order` numbers moved by 3).
- Tests: `WaygateTest` (6). Whole mod compiles against Forge.
- **Check in game:** a Fabled waygate: G, set a checkpoint, walk far, sneak-cast, walk through and back. A Mythic one:
  three checkpoints, portals A->B and B->C, walk the chain; arrows through a pair; a slingshot fling and landing; a Far
  Shore checkpoint in the Nether; drop an item into a portal.

## rf119: signatures without stacks (brands, vows, bonds, legacies)

Jams's ask: declutter the excess of signature afflictions and blessings with alternate signatures. Design and
answers: project files `signatures/signature-declutter-design.md`; details in DESIGN.md "Signatures without stacks".
- **Core:** `core/signature/Tenet` (the part), `Tenets` (kinds, numbers, composing, names, explanations),
  `TenetBook` (bonds, legacies and kept vows as profile modifiers). `Signature` gains `tenet`, `kindId()` returns
  its kind, `asleep(rarity, level)` for Commons below level 5. Generator VERSION 5. `RelicTags` adds `relic:<seed>`.
- **Runtime:** `effect/TenetService` (brands, vows, bond echoes, legacy tallies, the per-second shares and book);
  hooks in `SignatureService` (`live`, relic hits, blows, attributes), `SignatureEvents` (hurt, heal, death),
  `AfflictionService.tick`, `StackSync`, `CastingService` (`onCast`), `SpatialCore.setTenetBook`. Saved in
  `RelicNbt` ("Tenet"); a legacy's tally on the relic item ("LegacyTally").
- **Shown:** tooltip lines, `StackEntry.Kind.BRAND` and `VOW` (protocol 35), two new glyphs (`thrift_coin`,
  `celerity_clock`; the rest borrow stack glyphs), Smith's Guide page `SignatureKinds` (GIF in project files
  `signatures/sig_kinds.gif`), lang keys `signature.relicforge.{brand,vow,bond,legacy}.*`.
- **Tests:** `TenetTest` (kind shares, determinism, caps, text, one stack system, sleeping Commons, bond counts and
  gifts, legacy steps, vow book); `SignatureTest` and `RiteTest` skip tenets where they check stacks.
- **Check in game:** a brand cell over a creature, a vow cell lighting and going dark, a bond's cooldown or damage
  change with matching relics equipped, a legacy tally growing on the tooltip, a Common relic's signature waking at
  level 5. Tuning knobs are all in `Tenets`.
- **rf118b:** the checkpoint end of an open gate home pulsed: the network loop drew its resting slit while the gate
  drew it wide, and the client eased between the two. The network now leaves a checkpoint to the gate home on it.


## rf120: imprint signatures

Jams: "on with imprint". The fifth signature kind without stacks: a relic leaves something on the ground (cinders,
snare, mine, wellspring, sanctum, mire) where a kill, a relic hit, a blow you take or your sprinting puts it.
Details in DESIGN.md "Signatures without stacks" (Imprint).
- **Core:** `Tenet.IMPRINT`; parts, numbers, names and lines in `Tenets` (SOURCES, MARKS, RIDERS, RESONANT).
  Stacks now weigh 60 against 15 per kind (measured: stacks 38% at Common to 30% at Mythic, each kind 8-13%).
- **Runtime:** `effect/ImprintService` (placing, the level tick, snares and mines, cinders, mire, wellspring, lure,
  burst, swell); `TenetService` places them (impact in `onRelicHit`, struck in `onHurt`, kill in `onKill`, trail each
  second) and adds sanctum and resonant to the bearer's shares. `Afflictions.lastImprint`, `trailPos`.
- **Shown:** tooltip "Signature imprint" (green), lang `signature.relicforge.imprint.*`, Smith's Guide sixth
  Signatures page `ImprintDemo` (GIF in project files `signatures/imprint.gif`).
- **Check in game:** the puddle and trap visuals read as imprints; a mine or snare going off under a mob; cinders and
  mire on a crowd; a wellspring healing; trail spacing while sprinting.

## rf121: aura signatures

Jams: "On with Aura's, ensure that the current aura delivery is dealt with appropriately, is it sufficiently unique
compared to the theoretical signature?" The sixth and last planned signature kind without stacks: a small free field
always around the bearer. The design's first idea (enemies slowed, allies healed nearby) was what the aura delivery
with a slow or heal payload already does, so the effects were changed to ones no payload has. Details in DESIGN.md
"Signatures without stacks" (Aura, and Against the aura delivery).
- **Core:** `Tenet.AURA`; parts, numbers, names and lines in `Tenets` (AURA_EFFECTS falter/hush/stillness/repulse/
  warden, SHAPES still/wounded/crowded, OUTPOUR, `auraValue`, `shapeBoost`). `pickKind` now takes the delivery id:
  a relic with the `aura` delivery never rolls one. Stacks weigh 70 against 15 per kind.
- **Runtime:** `effect/AuraService` (falter on `LivingAttackEvent`, hush on heal, stillness on
  `ProjectileImpactEvent`, warden on hurt at LOWEST, repulse and the ring in the level tick); TenetService refreshes
  the fields each second and calls `onKill` for outpour. The ring is `VfxPacket.Kind.RING` with strength below 0,
  which `RelicVfx` draws as the ground edge alone (no protocol change).
- **Shown:** tooltip "Signature aura" (yellow), lang `signature.relicforge.aura.*`, Smith's Guide seventh Signatures
  page `AuraDemo`: the delivery and the signature side by side (GIF in project files `signatures/aura.gif`).
- **Check in game:** falter misses on zombies; stillness against skeleton arrows (the arrow should bounce off, not
  hang in the air); repulse strength (0.8-1.4 a shove) not flinging mobs too far; warden with a tamed wolf; hush
  against a witch drinking; the edge ring is visible but quiet.

## rf122: Metamorph (Prototype-style self transformations)

Jams's ask: a rare relic of Prototype-inspired self transformations, more forms at higher rarity, built from the
Facsimile parts. Design and answers (1A to 7A): project files `metamorph/metamorph-design.md`; summary in DESIGN.md
"Metamorph". Stills: `metamorph/shapes_on_player.png`, `metamorph/apex_bodies.png`, `metamorph/guide_page.gif`.
- **Core:** `core/shape/` (`Shape`, `ShapeRoll`, `Worn`, `ShapeRules` (every number), `Graft`, `GraftPlace`,
  `ApexBody`). Delivery `metamorph` added last in `DefaultAxisPool` (shipped data re-exported).
- **New Facsimile parts** (`tools/gen_facsimile.py`): arms claws, hammerfist, whipfist, bone_shield; growths
  tendrils, carapace, hump; skin biomass. They roll on Facsimiles too: hammerfist gives SLAM (KitTest allows it),
  whip links sway (`BodyAnimator`), a bone shield halves blows from in front (`BodyTraits.shielded`, `Facsimile.hurt`).
- **Server:** `shape/ShapeService` (state from the core each tick, attributes, on-hit effects, moves, bone shield and
  parry, spurs, bleed, seize and throw, consume, Biomass in persistent data, the full body, Devastator, burnout,
  sync). Hooks: `Targeting` (SELF), `PressBindings` (`shape_move` on sneak-cast), `CastingService` (move, upkeep),
  `BodyScales.wanted` (full-body size), `RelicScheduler.clear`.
- **Client:** `client/shape/` (`ClientShapes` state, knitting, first-person arm, full-body puppet; `GraftDraw` and
  `GraftLayer` for the grafts; `ShapeFx`; `ShapeWheelScreen`). `ClientInput` holds cast 6 ticks for the wheel on a
  metamorph relic. `SenseRenderer` life sense for many eyes; `CoreHudOverlay` Biomass strip. `FacsimileModel`'s
  cube drawing is now public static for the grafts. Packets `ShapePacket`, `ShapeFxPacket`, `ShapeSelectPacket`
  (protocol 36).
- **Text:** tooltip shapes line, `PowerExplainer` lines, demo relics `metamorph` and `metamorph_apex`, guide page
  `relics.metamorph` (`MetamorphDemo`), lang `shape.relicforge.*`, `message.relicforge.shape.*`.
- **Tests:** `ShapeTest`. Offline stills: `tools/preview_shapes.py`.
- **Check in game:** grafts follow arm swings in third person and sit right in first person; arms vanish when you
  hold something and knit back; the full-body puppet walks and turns with you (it's a client-only Facsimile, never
  ticked: its feet don't plant); Devastator and burnout; a slam from height; lash pulling you to a wall; seize and
  throw; devouring a beaten zombie. Tuning is all in `ShapeRules`.


## rf123: martial arts (17 Stamina special attacks)

Jams's ask was attack deliveries to match the casters. The design and answers (1A-6A&B, so all 16 arts plus both
Mythics) are in project files `martial-arts/martial-arts-design.md`. The summary is in DESIGN.md under "Martial arts".

- **Core** (`core/martial/`):
  - `MartialArt`, `WeaponClass`, `MartialRules` (every number), `ArtMotion` (keyframes, weapon tip), `LeapPlan`.
  - The deliveries are added last in `DefaultAxisPool`. `sweeping_arc` was retagged as martial. `echo_recast`
    excludes martial. Riposte's tag is `parry`, not `guard`, so the shield-only riposte motif can't roll on it.
  - `StatBook` physical scope includes `martial`. `CastProfile` sets the channel mode and the cooldown floor.
- **Server** (`cast/martial/`):
  - `Martial` dispatches the arts and holds `Swing`, the weapon and relic hit.
  - `Strikes`: sweep, heavy, flurry, whirlwind, launcher, rend, execute, riposte.
  - `Reach`: wave, throw, impale, severance.
  - `Footwork`: slams, shove, leap, grab, warcry, blade dance, thousand cuts.
  - `ArtTicker` runs per-tick jobs.
  - Hooks:
    - `Targeting` gets Shape `MARTIAL`;
    - `CastingService` handles charged draw, the follow, rend and recall actions, and the channel end;
    - `PressBindings` adds follow and rend (sneak-cast) and recall (either press);
    - `BearerService` decides when mobs can use arts.
- **Client:**
  - `client/vfx/ArtPoses` handles poses, lean and spin, the first-person hand, the hidden thrown weapon and trails.
  - `client/vfx/MartialFx` handles the `ART_*` VFX kinds.
  - `WorldFx.addShape` lets package shapes register.
  - Packet `ArtPacket`; protocol 37.
- **Text:**
  - `PowerExplainer.martialLines` adds the art line, the swing line and the favoured line;
  - lang keys `relicforge.delivery.*`, `explain.relicforge.delivery.*` and `delivery_hint.*`;
  - guide chapter `martial` (`MartialDemo` plays every art's keyframes; `MartialList`).
- **Tests:** `MartialArtTest`.
- **Check in game:**
  - poses and trails line up with the held item in third person;
  - the first-person hand sweep feels right;
  - the thrown weapon renders and the hand hides it while out;
  - leap landing distance;
  - grab carry on slopes;
  - riposte against skeleton arrows;
  - severance through walls;
  - the thousand cuts hold on players.
  - All tuning is in `MartialRules` and `ArtMotion`.

## rf124: Fabled and Mythic starter sets (rank rules, Bargains, awakening, calamities, set pieces)

Jams asked for more advanced Fabled and Mythic relics. The brainstorm and his answers (1A 2A 3A 4A 5A, and 6: the
starter sets first, then all of F1-F12, M1-M11 and twin relics eventually) are in project files
`fabled-mythic/fabled-mythic-ideas.md`. The summary is in DESIGN.md under "Fabled and Mythic ranks".

- **Core** (`core/rank/`):
  - `RankTraits` (a calamity and a bargain) is the 18th `RelicGenome` component; null means a relic from before
    rf124, which reads as `RankTraits.legacy` (a Mythic composes its calamity from its seed, and no old relic takes
    on a price). `RelicNbt` writes it under `Rank`.
  - `RankRules` holds every number: the Fabled lean (35%), bargain chances (30% Fabled, 40% Mythic, +25% damage),
    awakening at level 15 (signature x1.3, burnout x2/3), the calamity cost (40% of the pool) and rest (150 s),
    Conduit and Usurp numbers. `fabledEntry` picks the lean; `inherit` carries a calamity kind and a price
    through forging.
  - `Calamities`, `CalamityKind` and the three kinds `WorldStopCalamity`, `StarfallCalamity`, `ArmouryCalamity`.
    `Bargains` lists the six prices.
  - `RelicGenerator` and `Fusion` place the lean before payloads and motifs fill, so what fills around it fits it.
  - The rites `StasisRite` and `InversionRite` (registered in `Rites`). The new entries (`stasis_field`,
    `inversion`, motif `conduit`, payload `usurp`) are last in `DefaultAxisPool`; shipped data re-exported.
  - `CastProfile.SET_PIECE_COOLDOWN` (400 ticks) floors the cooldown of anything tagged `set_piece`.
- **Server** (`rank/`):
  - `CalamityService` (the Unleash key, cost, rest, burnout) dispatches to `WorldStop`, `Starfall`, `Armoury`.
  - `StillTime` is shared stopped time (the World Stops and the Stasis field). `Inversion` turns gravity in a
    bubble. `SetPieces` holds both set-piece rite handlers (registered in `RiteRuntime`).
  - `BargainService` runs the prices. `SingularMythics` is the game rule `relicforgeSingularMythics` (off by default).
  - `Conduit` and `Usurp` hook into `CastingService.press` (instant casts) and `PayloadApplier`.
  - `UnleashPacket`; protocol 38.
- **Client:**
  - `StillTimeShader` + `StillTimeFx` (grey, inverted flash, ripple, hanging dust, frozen bodies),
    `StarfallFx` (mark, tumbling block meteor, crater rubble), `ArmouryFx` (real conjured weapon models in flight
    and lodged), `InversionFx` (lens, gravity streaks, peeling floor; it pulls the local player and turns
    `Rubble` gravity inside a bubble), `UsurpFx` (the stolen relic's ribbon, the kept shard).
  - Key `key.relicforge.unleash` (default B).
- **Text:** tooltip lines for calamity, bargain and awakening, the calamity and bargain explainers, rite lines,
  payload and motif explainers, demos `stasis_field`, `inversion`, `conduit`, `usurp`.
- **Tests:** `RankTest` (7).
- **Check in game:**
  - the still-time shader on AMD and with shader packs off;
  - mobs pinned on the ceiling in an inversion, and players pulled on another client;
  - Starfall's crater regrow on slopes and next to chests (block entities are skipped);
  - the Armoury's weapon models line up with their flight;
  - `/gamerule relicforgeSingularMythics true` with two of the same calamity;
  - Usurp on a Fabled bearer and on a second player.
- **Next:** the rest of the brainstorm (F1-F12 and M1-M11 outside the starter sets), then twin relics (T5).

## rf125: the rest of the Fabled and Mythic ideas, batch 1 (Fault line, Tidal wall, Foresight, Singularity, Unbound, Pantheon)

Jams: "Those are great, continue working on the rest". Built in batches; this is the first. Summary in DESIGN.md
under "Fabled and Mythic ranks". Mock GIFs: `tools/mock_rank2.py` -> project files `fabled-mythic/singularity.gif`,
`fault_line.gif`, `tidal_wall.gif`.

- **Core:**
  - Calamities `SingularityCalamity`, `UnboundCalamity`, `PantheonCalamity` (registered in `Calamities`).
    `Calamities.FIRST` keeps relics without a stored Rank (legacy) on the first three kinds, so adding kinds never
    changes an old relic's calamity.
  - Rites `FaultLineRite`, `TidalWallRite`; boon `foresight` (`Boons`, group stance, magnitude = extra ticks of the
    parry window over 5). Entries are last in `DefaultAxisPool`; shipped data re-exported.
- **Server (`rank/`):**
  - `Singularity`, `Unbound`, `Pantheon` (handlers in `CalamityService`); `FaultLine`, `TidalWall` (in `RiteRuntime`);
    `Foresight` (a `LivingAttackEvent` hook).
  - `Earthworks` is the shared take/regrow/restore of real blocks (pulled out of `Starfall`; Fault line and
    Singularity use it). `DominionService.bind` sways a mob for Pantheon.
- **Client:** `SingularityFx` (solid black sphere, accretion ring, lens; `pull` bends `Rubble` into orbit and
  `Rubble.blast` throws it out), `FaultFx`, `TideFx`, `UnboundFx`, `PantheonFx`, `ForesightFx` (ghosts, glints and
  shot paths for the local player only; the perfect parry). Eight new `VfxPacket` kinds; protocol 39.
- **Tests:** `RankTest` (now 9; Fabled ids include the two rites, six calamity kinds, legacy keeps the first three).
- **Check in game:** Singularity's torn chunks orbiting and flying out on collapse; the Fault line on slopes and
  that nothing is lost when it shuts; Tidal wall on uneven ground; the Foresight parry window with a real shield
  (and that blocking without it is unchanged); Pantheon with tamed wolves and Necromancy thralls; Unbound with
  channelled relics.
- **Next batches:** 2: Blight, Second Sky, Forge Heart, Doppelganger, Familiar. 3: Possession, Siege engine,
  Slip Stream, Undoing, Behemoth. Then twin relics (T5).

## rf126: Fabled and Mythic batch 2 (Blight, Second Sky, Doppelganger, Familiar, Forge Heart)

Summary in DESIGN.md under "Fabled and Mythic ranks". Mock GIFs: `tools/mock_rank2.py blight sky` -> project files
`fabled-mythic/blight.gif`, `second_sky.gif`.

- **Core:** calamities `BlightCalamity` (with `spread(element)` and `steer`) and `SecondSkyCalamity`; rites
  `DoppelgangerRite`, `FamiliarRite`; `ForgeHeart` (motif `forge_heart`, Mythic; `feed` takes one coherent entry).
  The coherence check moved from the tests into `core/relic/Coherence` (CoreTestSupport delegates). Entries last in
  `DefaultAxisPool`; shipped data re-exported.
- **Server:** `rank/Blight` (columns change through `Earthworks.takeable`, so claims hold; it recedes newest first;
  put back on server stopping), `rank/SecondSky` (`boost` is read in `CastContext.of`), `rank/Doppelgangers`
  (entity `entity/Doppelganger`, registered in `ModEntities`, casts lent relics through the bearer goal;
  `BearerService.power` uses its own power), `rank/Familiar` (a `ThrallService.raise` with the kin perk; a recast
  recalls it). The Forge Heart feeds in `item/Sacrifice.perform`; the eaten count is the stack tag `RelicHeartFed`
  (tooltip line).
- **Client:** `BlightFx`, `SecondSkyFx` (a `SKY_WASH` render type drawn at AFTER_SKY, fog colour and distance),
  `SummonFx`, `DoppelgangerRenderer` (owner's skin via `FacsimileFaceLayer.skinOf`, slim arms, armour). Protocol 40.
- **Tests:** `RankTest` 11 (Blight ground for every element and steering, Forge Heart coherence and cap, 8 kinds).
- **Check in game:** the sky wash with shader packs and at the edge of the circle; Blight across water (ice) and
  claimed land; that a Doppelganger never drops gear or relics and fades on logout; Familiar recall after a restart
  (thrall rosters rejoin); the altar feeding a Forge Heart and its tooltip count.
- **Next:** batch 3: Possession, Siege engine, Slip Stream, Undoing, Behemoth. Then twin relics (T5).


## rf127: Fabled and Mythic batch 3 (Undoing, Behemoth, Possession, Siege engine, Slip Stream)

Summary in DESIGN.md under "Fabled and Mythic ranks". Mock GIFs: `tools/mock_rank3.py` -> project files
`fabled-mythic/undoing.gif`, `behemoth.gif`, `siege.gif`, `slip_stream.gif`.

- **Core:** calamities `UndoingCalamity`, `BehemothCalamity`; rites `PossessionRite`, `SiegeEngineRite`
  (`TREBUCHET` elements, `CREW_REACH`), `SlipStreamRite` (`surfacing`, pure). Entries last in `DefaultAxisPool`;
  shipped data re-exported.
- **Server:** `rank/Undoing` (a recorder only around watchers: block changes from break/place/explosion events and
  creature snapshots every 4 ticks; playback newest first through `mayInteract`), `rank/Behemoth` (spawns
  `MutantFacsimile.behemoth`: a mount mode with no relics, boss bar, loot or will, `tickMount` steers from the
  rider's `xxa`/`zza`, `mountSlam`/`mountLeap`; the mount flag is saved and a riderless mount discards itself),
  `rank/Possession` (a `Doppelganger.makeHusk` body lying in your skin; the mob's goal flags MOVE/LOOK/JUMP/TARGET
  are disabled and it is steered with `MoveControl.setWantedPosition`), `rank/SiegeEngine` (RELIC_WALL/RAMPART
  blocks via `TerrainSpikes.conjureRising`, so they melt; ballista bolts are `RelicProjectile.launchArms(..., "")`),
  `rank/SlipStream` (wall: first two-high room within depth; floor: `Backrooms.drop` plus a `RelicforgeSlip`
  persisted tag; surfacing clears the return point).
- **Hooks:** the top of `CastingService.press` gives a press to Possession, Behemoth or a nearby siege engine
  first. `RideJumpPacket` (client `ClientControlFx`): the jump key while riding a Mob you don't control, since
  vanilla's `jumping` field isn't readable. Protocol 41.
- **Client:** `UndoingFx`, `RideFx` (possession, behemoth), `SiegeFx` (the boulder is a Rubble chunk thrown with
  the velocity solved from Rubble's gravity and drag to land on the target after the server's flight ticks, plus a
  trail tracker), `SlipFx`.
- **Tests:** `RankTest` 13 (10 kinds, surfacing, trebuchet elements).
- **Check in game:** possession on a flying mob (a bee, a phantom) and a water mob;
  the rider camera on a Behemoth and its leap; that a Behemoth never shows a boss bar and never drops shards;
  Undoing with TNT (blocks come back, chests don't); siege engine sneak-use by another player; Slip Stream in the
  Nether (comes up under the roof) and through a one-block wall.
- **Next:** twin relics (T5), done in rf128 below.

## rf128: twin relics (T5)

Summary in DESIGN.md under "Fabled and Mythic ranks". Mock GIF: `tools/mock_rank3.py twin` -> project file
`fabled-mythic/twin_relics.gif`.

- **Core:** `core/rank/Twins` (`bonded`, `twinOf` tries up to 8 rolls from the seed for one sharing the lead element,
  `split`). The bond is not in the genome: `rank/TwinBond` puts stack tags `RelicTwin` (pair id) and `RelicTwinOf`
  (the other's name) on both.
- **Server:** `WorkshopService.finish` gives the twin with a chat line; `CastingService` calls `TwinBond.resonate`
  after `Conduit.fired` (instants only, the twin must pass `Conduit.ready`); `CalamityService.unleash` hands a
  calamity-less twin to `TwinBond.unleash` (swap, or sneak for eyes); links are rebuilt every second from all
  players' cores; the barrier is a `LivingDamageEvent` split (magic damage to the partner, guarded against recursion).
  `/relicforge twin`.
- **Client:** `TwinFx` (thread of `WorldFx.beam` segments with a sag, pulse, swap motes; eyes sets the camera entity
  and puts it back after `Twins.EYES_TICKS` or if the entity goes). Tooltip lines on both stacks. VFX kind `TWIN`, protocol 42.
- **Tests:** `RankTest` 15 (twin chance and lead, split never kills).
- **Check in game:** eyes when the partner is near the edge of view distance; the thread across chunk borders;
  a swap while one of them rides something; the shared barrier with absorption hearts.

- **Test tab (rf128b):** `DemoRelics.RANKED` adds a Mythic per calamity, a Fabled per bargain, an awakened relic and the twins (the creative tab ties the pair).

## rf129: worn armour quality pass (textures, faces, scale mirror)

Part of the quality pass Jams asked for (2026-10-07). Everything is in `tools/armor_kit.py` / `tools/gen_armor_model.py`;
the armour PNGs and `ArtifactArmorMesh` are regenerated. Renders: project files `armour/quality-pass/`.
- **Materials:** mail is interlocked rings (a lit diamond round a dark eye, rows offset) instead of a 1-px checkerboard;
  scale is rounded 4x4 scales with dark corners and a shadowed rim instead of a brick/cobble look; cloth has a faint
  twill and smoother folds instead of a stony checker. Every set using them (cloth, chain, scale, the mail parts) changes.
- **Faces:** plate's visor slit and heavy's cross slit glow only from Fabled (they read as eyebrows at low ranks); plate's
  snout breaths are vent columns and heavy's are two grilles beside the breath ridge (both read as cartoon faces before).
- **Cloth hood:** the inside falls into shadow round the face (no rank box framing it); a seam runs down the back.
- **Plate back:** shoulder straps, a spine and a waist strap with a buckle replace the crossed straps (which read as a face).
  The top two faulds keep their rank trim for Fabled and Mythic, so mid ranks are less striped.
- **Leather:** solid dyed stitching instead of dotted rank trim (arms, legs, cuffs, bracers, brim); the cap band is plain
  with a brass buckle on the side; strap rows alternate less.
- **Scale coat:** a brass breast mirror (round disc, a rank stone in it from Rare), the set's missing focal point.
- **Check in game:** the mail and scale patterns tinted by each material (iron, gold, diamond, netherite), especially
  netherite where the dark notches may go black; the breast mirror's cut corners from the side.

## rf131: ability models quality pass (conjured weapons)

Before/after renders: project files `ability-models/heads_before_after.png`, `conjured_all_before.png`,
`conjured_all_after.png` (made with `tools/preview_models.py`'s renderer).

- **Shading:** wielded conjured weapons (`SHADED` in `tools/gen_conjured_models.py`) now let their glow material take
  face shading (still full-bright via forge_data), so blades and heads show their form instead of reading as flat
  orange; the bright core strips stay unshaded. Shields, bow, flask, chakram and the devices stay evenly lit. The
  glow texture is a little brighter to make up for the shaded sides.
- **Reshaped:** javelin (long bodkin head), harpoon (barbed head with
  flukes on a crossbar, line ring and wound line instead of the rope blob), mace (flanges stepping out to the
  middle, collars), scythe (iron back, deeper heel), staff (big point-up crystal turned on its corner between four
  prongs), claws (slim bracer, knuckle bar, three blades curving forward), blade/greatsword/dagger (bevelled edges).
  The spear keeps its original pointed head (rf131b, Jams preferred it); it only gets the shading.
- **Generator:** reruns no longer churn files: textures are only rewritten when their pixels change and model JSON
  keeps its trailing newline.
- **Flight:** a thrown conjured javelin or harpoon flies as its own model pointed along its heading; a chakram
  spins flat; a flask or grenade tumbles (`RelicProjectileRenderer`). Fixed `ArmouryFx.along`: the conjured models
  are upright (+y), not diagonal, so Armoury of Ages weapons in flight and lodged in the ground were turned 45
  degrees off their heading.
- **Check in game:** the shaded glow still reads as glowing in a dark cave; claws on the fist in third person; a
  lodged Armoury spear's depth in the ground (the model's centre is its grip area, so long weapons sink deeper).

## rf132: UI quality pass (radial menu, character sheet)

- **Radial menu rebuilt:** `core/ui/RadialArt` (pure, fills only) draws a ring of ten walnut wedges around a
  brass-ringed hub. Rims say the state (gold selected, green toggled or channelling, the relic's rank colour while
  pointed at); the pointed-at wedge eases outwards; cooldowns are a shade sinking out of the wedge; switched-off relics
  are dimmed red with the slash over the icon. The hub shows the pointed-at (or selected) relic at twice size, with a
  notch aiming at its wedge; slot numbers sit outside the ring. The ring opens with a quick grow. Wedges are rasterised
  once per size into runs and drawn inside `drawManaged`. `RadialMenuScreen` keeps all its input behaviour (hold and
  release, click, 1-0, right-click mute or unequip, shift unequip, movement while open).
- **Readout plaque** under the ring (`core/ui/ForgeFrame.plaque`, the rank colour along its top): name, what it
  does, role state, then the key hints, which now fit the relic pointed at (reactive or passive: "switch off / on";
  a cast relic: "unequip"; an empty slot: just how to pick). The old single-line hint ran off narrow screens.
  The ring shrinks (`RadialArt.layout`, outer radius 54 to 90) so the ring, plaque and hotbar never overlap.
- **Character sheet (J)** redrawn in the relic-panel look via `core/ui/ForgeFrame` (window, rules, bars): title between
  rules, an XP bar, attribute plates with the total right-aligned and a brass + plate (lit only with points to spend,
  click sound), stats with right-aligned values, trimmed names, striped rows, a hover highlight and a scrollbar; the
  Spatial Core button is a brass plate. Vanilla grey buttons are gone from it.
- **Lang:** `screen.relicforge.radial_hint` split into `radial_hint.pick/switch/unequip`; character `stats_title`,
  `attributes`; `character.level` and `character.stats` reworded.
- **Previews:** `tools/ui_preview/RadialPreview.java` and `CharacterPreview.java` (compile with
  `tools/guide_preview/GuidePreview.java` against core; they reuse its image canvas). Stills in project files `ui-pass/`.
- **Tests:** `RadialArtTest` 4 (pointing picks the wedge, clockwise from the top, fits windows 320x240 up, no overlap).
- **Not changed:** the Smith's Guide `RadialDemo` still shows the old look (guide thread's area); it could draw with
  `RadialArt` now.
- **Check in game:** the ring at GUI scale 4 on 1080p; items rendering at twice size in the hub; that `drawManaged`
  batching keeps the ring under the items.

## rf133: ability effects quality pass (the physical layer for fire, lightning, necrotic and psychic)

Continues the physical VFX study (rf73-rf79), whose list ended with "scorch for fire and lightning, necrotic bone
spurs, psychic rune tablets". Earth, ice, the liquids, force and verdant had a physical layer; these four elements
were still only sprites. All behind the `physicalVfx` client config, client only, no protocol change.
Mock GIFs: `tools/mock_element_marks.sh` (layouts come from the real core classes via `tools/mock_marks/MarksDump.java`)
-> project files `relic-vfx/elements/`.

- **Fire scorch:** `client/vfx/Scorch` + `core/visual/ScorchShape`. Any fire ground mark of size 0.6+ (`Fx.decal`, so
  impacts, eruptions, ruptures, zones; rain drops don't) leaves a ragged soot blotch for 20 s, drawn in 0.25-block
  cells each on its own block top (never floats over a step, skips water), alpha smooth across corners; embers
  flicker in it for up to 9 s with smoke curling off them. Marks of the same kind landing on each other renew rather
  than stack (max 48).
- **Lightning burns:** a branching Lichtenberg figure that flashes white hot, cools through the relic's highlight
  in 1.5 s, then stays as soot. From lightning ground marks, hitscan lightning rays that ground (`RelicVfx.strikeMark`)
  and tempest strikes.
- **Necrotic bone spurs:** `client/vfx/BoneSpurs` + `core/visual/BoneShape`. Curved horns in the bone block's texture,
  rotting toward the relic's colour at the root, punch up (turf clods thrown), stand over a rot stain, then sink
  shedding bone chunks. Ring deliveries grow a ribcage curling in over the area.
- **Psychic rune tablets:** `client/vfx/RuneTablets` + `core/visual/TabletShape`. Deepslate-tile slabs with a hex-walk
  glyph glowing in the relic's highlight wrench out of the ground, circle the spot and bob, then drop and break
  (chunks, glyph flare). Ring deliveries raise a standing circle facing in.
- **Hook:** `RelicVfx.growths` replaces the four `iceGrowth` call sites (impact, eruption, rupture, the ring one) and
  adds spurs/tablets beside the ice crystals.
- **Tests:** `ElementMarksTest` 5.
- **Check in game:** scorch on slabs, stairs and snow layers; a fire zone over a minute (marks should renew, not
  pile up); lightning burns under shader packs; spur and tablet lighting at night; FPS with a Mythic fire rain.

## rf134: Smith's Guide quality pass (coverage, chapters, radial page)

The guide had not kept up since rf57's standing rule: nothing on what a relic is made of, roles, elements, Fabled and
Mythic, the character sheet, the Backrooms or the Mutant. Fifteen new pages, two chapters folded, one redrawn.
- **Relics chapter:** `RelicAnatomy` (a relic tooltip line by line; the lit or hovered line says what that part
  decides), `RoleDemo` (cast, reactive, passive side by side), `ElementWheel` (all thirteen elements in a ring from the
  real `DefaultAxisPool.synergies()`: green threads to the ones it sings with, red to clashes, its damage type; hover a
  dot). `RadialDemo` now draws with the menu's own `core/ui/RadialArt` and `ForgeFrame.plaque` (rf132's look).
- **New chapter `ranks` ("Fabled and Mythic"), after Signatures:** set pieces (`EntryGrid`: every Fabled delivery plus
  Conduit, Usurp, Foresight, a hint each), `UnleashDemo` (B, the 40% cost, the calamity, burnout and rest from
  `RankRules`), the ten calamities (`EntryGrid`), `BargainCards` (six prices, +25%), `TwinDemo` (awakening at 15 and
  twin relics: echo in one core, shared blows across two).
- **New chapter `character`, after Alchemy:** `AssimilationDemo` (what earns Variant Assimilation, from
  `Assimilation`'s numbers; 3 points a level, J), `AttributeSheet` (six attributes, what each feeds, the four that
  resist control from `ControlResist.Control`), the Assimilation Tonic recipe.
- **New chapter `backrooms`, after Facsimiles:** `BackroomsEntry` (smothered, the void, dragged) and `BackroomsMap`: a
  real stretch of Level 0 from `BackroomsLayout` (seed 12345 near -882,423, a closet and a Penrose stairwell), a
  walker taking the shortest path to an EXIT door; hover a room for what's strange about it.
- **Facsimiles:** a Mutant Effigy recipe page.
- **Chapters folded** so the tab list keeps 12 px rows at 17 chapters: Heat & Tongs is now the last two pages of The
  Stages; Repairs is the last page of "Upgrades & Repairs". Page caption keys are unchanged.
- `EntryGrid` is the generic "named things in columns, hint strip below" card; `GuideContent.grid(...)` builds one.
- **Preview tool:** `GuidePreview` reads colour codes (§) for colour and width as the game does (wrapping used to be
  wrong on captions with codes), and `PREVIEW_OPTS=-Dspread=true` draws the whole open book (tabs, page, dots).
- **Previews:** project files `smiths-guide/quality-pass/` (GIF per new page, `book_*.png` whole spreads).
- **Tests:** `GuideTest` (every new picture stays in its box for 900 ticks, captions fit); 559 core tests pass.
- **Check in game:** the radial page's icons at 0.75 scale in the wedges; the element wheel's hover dots; the
  Backrooms map's build time when the page opens (11k layout samples, once); key letters on pages are the default
  binds (V, B, J, R), not the player's own.

## rf135: Behemoth riding and its winged and sea bodies

Jams: fliers better controlled, riding improved, a variant that always rises winged and one that only rises as a water
Facsimile with water breathing for the ride.

- **Core:** `BehemothCalamity` rolls a `body` param (`any`/`sky`/`sea`, on its own `body` fork; sky leans lightning,
  sea water and ice) and names sky and sea ones itself (`Calamities.compose` now keeps a name a kind gave).
  `withBody` sets one (demos). A relic composed before rf133 has no body and rides `any`. Explain: `rise_sky/sea`,
  `slam_sky/sea`, and a `wings` line for `any`. `Mutant.mountBody(pool, seed, kind)`: sky is a mutant body that
  grew `wings` (retries until it did), sea is `BodyGenerator.sea` grown to `SEA_MOUNT_MIN..MAX` (2.2-2.6).
- **Riding (`MutantFacsimile`):** steering moved from `setWantedPosition` to a `travel` override, so it answers the
  keys at once (forward 1.1x speed, back 0.6x, strafe 0.7). Walking out of its depth it wades up to the surface. A
  winged one: jump held (`mountClimb`) takes off and climbs; airborne it flies the way the rider looks (`MOUNT_FLY`
  0.7 b/t, eased by `MOUNT_FLY_EASE` so it has weight) and hovers with a bob when the keys are let go; it lands when it
  touches ground with the rider looking down (or not pressing forward). A swimmer (aquatic in water) goes the way the
  rider looks at `MOUNT_SWIM` x its swim speed; a beached fish crawls at `MOUNT_BEACHED` and doesn't flop off.
  `Facsimile.tickWings` no longer launches a flier that carries a rider.
- **Server (`rank/Behemoth`):** cast while flying = `mountDive` along the look (at least steeply down, `MOUNT_DIVE`
  1.3 b/t, SWOOP pose) and a full slam where it hits, then it beats back up; swimming, the slam goes ahead along the
  look. Jump: leap on the ground, climb/rise for winged or swimming ones. Sea body: water breathing every second while
  mounted, 10 s after. Getting off (or time up) away from the ground gives slow falling. Action bar readout every 5
  ticks (`message.relicforge.behemoth.*`): name, seconds left, what cast and jump do and their cooldowns.
- **Network:** `RideJumpPacket(boolean down)`: the client sends both edges now. Protocol 43.
- **Testing tab:** `Test: Calamity Behemoth Sky` (lightning) and `Test: Calamity Behemoth Sea` (water), via
  `DemoRelics.behemoth(body, element)` (calamity id `behemoth:sky`).
- **Tests:** `MutantTest` sky bodies always winged, sea bodies fish-sized right; `RankTest` body leans and old rites.
- **Check in game:** taking off, climbing, hovering and landing a winged one; the dive (does it ever stick in
  leaves?); rider camera while flying fast; a sea one in deep water (does the rider sit sensibly on a fish?) and on
  land; wading a land one through a lake; that the action bar line doesn't fight cast messages.

## rf136: dimensions quality pass (Backrooms wear, four new set pieces, the hum, folds carry chasers; Duel stands)

The ask (Jams, quality pass): improve dimension content. The Backrooms had the weakest spots: every plain hall the same
clean wallpaper, carpet and ceiling; one set piece (the upside-down room) about a third of all of them; the hum a
vanilla beacon loop; folds dropped anything chasing you. Duel arenas were a rim over the void. Renders: project files
`backrooms/v3/`.
- **Wear** (`BackroomsLayout.wear`, plain halls only, never in pieces): leaks from a two-octave value noise
  (`smooth`), shifted by mood (dark and cramped worst, open plan best): stained ceiling tiles that drip
  (`CeilingTileBlock.animateTick`), streaks down the walls (two blocks of drips), carpet damp round a leak and soaked
  at its heart; fallen-out ceiling tiles (a 3D recess with ductwork), ceiling vents, wall vents, outlets above the
  baseboard, peeling paper. Encoded as tile variants (`Tile.DAMP/MOLD`, `STAINED/MISSING/VENT`, wallpaper decor and
  axis via `Tile.wall`). Blocks: `BackroomsCarpetBlock` (damp 0-2), `CeilingTileBlock` (tile), `WallpaperBlock` gains
  DECOR and AXIS (decor on the two faces across the wall line). Old worlds load with the defaults (plain).
- **Set pieces** (single floor, no folds; single-floor piece chance 0.22 to 0.26): `Cubicles` (row pairs of 3 by 3
  cubicles, 1.5-block partitions, desk, chair, CRT, 12% still on), `FloodedRoom` (a block of still water over soaked
  carpet, a step inside each doorway holds it, drowned lights), `DoorGallery` (two corridors lined with doors every
  other block, one passage between; a third of galleries hide an EXIT), `StairsToNowhere` (a flight into the ceiling,
  another to a locked door halfway up the wall). New tiles WATER (counts as open: you wade), PARTITION (join mask),
  DESK, CHAIR, MONITOR; blocks `cubicle_partition` (`CrossCollisionBlock`, 24 px), `office_desk`, `office_chair`,
  `office_monitor` (`OfficeFurnitureBlock`, monitor light 4 when lit). Guide map hover names for the new pieces.
- **Folds carry entities:** `BackroomsEvents.carry` moves any non-player entity within 48 of a player through a fold
  (mobs drop their path).
- **Sound:** `tools/gen_backrooms_sounds.py` (numpy + ffmpeg) synthesises `sounds/backrooms/hum.ogg` (seamless 8 s:
  120 Hz ballast and harmonics, buzz, swell, room tone) and three distant noises; `sounds.json` events
  `backrooms.hum` and `backrooms.distant`, used inline by the biome (`ambient_sound`, `additions_sound` 0.0006).
- **Duel stands** (`DuelRules.Arena.stand`): three tiers stepping up and back behind the wall (seat in the pillar
  block over a riser of the wall block), twelve lamps along the back row (in the risers for under-lit themes).
  `Arena.reach()` and `DuelRules.TOP` bound building, teardown and forced chunks.
- **Offline renderer:** `tools/backrooms_preview/render.sh` (list, shot, piece) draws the real layout with the
  mod's blockstates, models and textures, block light, smooth lighting and fog. `tools/gen_backrooms.py` makes every
  new texture and model.
- Tests: `BackroomsTest.waterHoldsAndPartitionsJoin` (water can't run out, partitions join exactly, no wear in
  pieces); every existing check (connectivity, no traps, seamless folds) passes with the new pieces.
**Check in game first:** the hum's level against the panels' buzz; drips under stained tiles; the missing-tile
recess (neighbour faces); partitions (joins, the 1.5-block collision); water staying put at load; furniture facing;
monitor glow; a Facsimile following through the Penrose stair; the Duel stands rising with the last course and
clearing at the end. **Not done:** levels past Level 0; the pocket realm (captured terrain) is unchanged.


## rf137: Metamorph quality pass (knitting, full body's feet, eyes, carapace, hammerfist, shape wheel)

Quality pass on the rf122 Metamorph shapes (coordinator's quality-pass thread). Stills and GIFs in project files
`metamorph/quality-pass/`.
- **Knitting:** grafts grow out of their mount bone by bone (`core/shape/Graft.knit`, root first, each bone after its
  parent, overlapping 1.5 bones; `Graft.frames(..., grow)` scales a part-grown bone about its pivot). A grafted arm
  starts at 45% width and thickens as it sets; bones still knitting writhe (`GraftDraw.curl`, 55 degrees at the start,
  none once set). `ShapeRules.KNIT_TICKS` 8 to 12 so it reads.
- **Full body:** the client-only puppet now runs the Facsimile's client presentation ticks each tick
  (`Facsimile.tickPresentation`: surface, step, footing, clearance, lean), so its feet plant and stride and its hands
  brace instead of skating; `ClientShapes.tickPuppet` also copies swing and hurt state. A throw there marks the puppet
  broken and draws the player plainly, as a draw failure already did.
- **Many eyes:** new growth `eye_spread` (bulging eyes in a ragged patch of skin and sinew, weight 9 so Facsimiles roll
  it too) over both temples and the nape (`GraftPlace` `temple_l/r`, `nape`); the eye stalk leans up over the shoulder
  (`upper_back`). Replaces the boxy crown cluster and the floating shoulder cluster.
- **Carapace:** shoulder `bone_spurs` replaced by new growth `pauldron` (bone shingles capping the arm and dropping down
  its outer side, two raked spurs; weight 0, the carapace's alone) at `shoulder_cap_l/r`. Right-side places carry
  `Place.mirror`, and their growths are drawn mirrored.
- **Hammerfist** (shared with Facsimiles): less bare bone. The club is gristle bound in two sinew bands; bone only at
  the knuckle studs, a three-ridge cap, side plates and a back plate.
- **Shape wheel** redrawn with the radial menu's `RadialArt` ring and `ForgeFrame` plaque: wedges tinted by slot and
  rimmed gold while worn, slot names under shape names, the Biomass bar (with the full body's cost marked) in the plaque.
  Fix: the full body in the hub is only chosen by a click or its number key, never by letting go of cast over the
  middle (where the cursor starts, so a quick tap of cast used to spend 50 Biomass and burn out every relic).
  Offline: `tools/ui_preview/ShapeWheelPreview.java` (compile with `GuidePreview.java`, as `RadialPreview`).
- **Previews:** `tools/preview_shapes.py` now z-buffers (painter's sorting hid flush plates behind the shirt) and mirrors
  the knit; `--knit` writes `shape_knit*.gif` and strips.
- **Tests:** `ShapeTest` +2 (knit order and ends, unchanged when whole; right places mirror; pauldron never on a
  Facsimile; eyes across the head); `eye_spread` added to the parts Facsimiles must roll.
- **Check in game:** the full body's feet planting while you sprint and jump (it's moved by your position, not its own
  physics); eye patches flush on the temples with hats and helmets; pauldrons over armour; knitting in first person.

## rf138: Facsimiles quality pass (mimic forms and camouflage, legs, dying on a wall)

Survey (offline renders of rolled bodies and every part, `/mnt/project-files/facsimile-quality/`): legs were the
plainest parts (five, mostly two boxes and a slab), the mimic used four of its seven disguises and had no
camouflage, and a known renderer bug remained.
- **Mimic disguises:** `MimicFacsimile.FORMS` is every form: seats, barrels and young trees join ore, doors,
  pillars and walls. `Disguise#facing` now turns every block's facing by the same amount (a seat's stairs face its
  back, so the old replace never turned them); `Disguise#towards` lets a seat turn any way and a door only along
  its doorway. A barrel's flaws are breathes or flipped (on its lid, `facing=down`), no longer turns.
  Natural spawns may be under the sky when a trunk is within four blocks (`amongTrees`).
- **Mimic camouflage:** synced `CAMO` block id (server, every 20 ticks out of disguise), client `camo` easing
  (`CAMO_STILL` 0.95 after 10 still ticks, `CAMO_MOVING` 0.4), `MimicCamoLayer` + `FacsimileModel#renderCamo`
  (entityTranslucent on the block atlas, the block's particle sprite tiled 16 px, faces inflated 0.02, leaves
  tinted by biome). Details in DESIGN.md, "The Mimic Facsimile".
- **Legs** (`tools/gen_facsimile.py`): human, backward_knee, stilts, hand_feet and stumps keep their pivots and
  lengths but gain knees, calves, hocks, toes and nails; new turned_feet (heels first), tiptoe (on its toes),
  flayed (muscle and shinbone, a hanging flap) and spindle (an insect's three-joint leg). Stumps never pair with
  backward_knee or tiptoe (`excludes leg:...`): the short foot hung on stairs (2 of 498 bodies before, 0 now).
- **Dying on a wall:** `FacsimileRenderer#setupRotations` does the vanilla yaw itself on a wall or ceiling, then
  the surface turn, then the death tip-over or Dinnerbone flip in the body's own frame.
- Tests: `DisguiseTest` +1 (seat turning, barrel flaws). 567/567. Whole mod compiles against the real Forge jars.
- **Not verified in game:** the camouflage's look (sprite tiling on small cubes, translucency sorting against
  water and particles), seats, barrels and trees disguised (stairs and leaves models, tree hitbox 4 to 5 high),
  the new legs walking, a climber dying on a wall.
- Preview tools are scratch only: a core `Dump` of posed bodies plus Python renderers on `tools/preview_shapes.py`.
  Vanilla block textures for offline previews: `/mnt/project-files/build-jars/client-extra.jar` (assets).

## rf134b: guide fixes from Jams (weapon rack hover, the Backrooms kept a surprise)

- **Weapon rack** (`WeaponRack`): hovering a weapon now picks it (it lifts, glows and holds while the mouse stays)
  and the name under the rack is the one you point at. The item tooltip on top of the weapons is gone: new
  `Canvas.iconQuiet` draws an item without its own hover tooltip (`GuiCanvas` implements it).
- **The Backrooms chapter is gone.** Jams: it didn't fit the dimension's surprise. `BackroomsEntry` and `BackroomsMap`
  are deleted with their lang; the only trace is `TornPage`, the last page of Facsimiles: a damp page torn from
  someone else's guide with a few pencilled lines (the hum, wet carpet, locked doors, a crossed-out "the stairs go
  somewhere", stand still) and no name or directions. The old map also lit the EXIT door green, which broke the rule
  that exits look like every other locked door. The Slip Stream hint in Fabled and Mythic no longer names it either.
  16 chapters now.


## rf139: Backrooms furniture in water, 3D doors and fixtures, plain wallpaper blank

The ask (Jams, after rf136): chairs and other furniture must be waterloggable (the flooded room), the Backrooms models
fleshed out, better doors, and the third wallpaper's repeating square blotches gone so it's blank. Renders: project
files `backrooms/v4/`.
- **Waterlogged:** `OfficeFurnitureBlock` is a `SimpleWaterloggedBlock` (WATERLOGGED, water fluid state, water tick on
  update); the partition already was. `Tile.WET` (bit 3 on furniture) and `Tile.PARTITION_WET` (bit 4) carry it;
  `FloodedRoom` sets it on its chairs and desks, `BackroomsPalette` passes it on.
- **Long desks:** `OfficeDeskBlock` (new, extends the furniture block) adds SECTION single/leg/middle/pedestal
  (`Tile.deskSection`, variant bits 4-5). A cubicle's three desks are one desk: a panel leg at one end, a three-drawer
  pedestal at the other, top and modesty panel between. Flooded-room desks are single (both ends).
- **Doors** (`office_door_*`): a brown hollow-metal casing half a pixel proud of the wall, the veneer leaf a pixel back
  in it, a wired-glass vision panel a pixel deeper on the upper half, lever handle on a rose, lock cylinder, kick
  plate and threshold. Back and edges are still the wall's wallpaper; exits still look the same as locked doors.
- **Fixtures:** fluorescent troffers have the lens a pixel up inside a frame standing proud of the ceiling (lit lenses
  show two tubes); ceiling vents are a flange and slanted louvres in a dark throat; outlets and wall vents are plates
  standing off both faces of the wall; chairs have casters, armrests and a lumbar pad; monitors sit on a foot with a
  tapering tube and a keyboard in front.
- **Wallpaper 2** is plain paper with a faint fleck: the 3 by 5 blotches that tiled every block are gone.
- Old `fluorescent_panel_on/off` and `office_door_lower/upper` textures removed (nothing else used them).
- Renderer: traces geometry standing out of a neighbouring block, recessed faces light from the block they face,
  waterlogged furniture shows the water surface.
- Tests: `BackroomsTest.waterHoldsAndPartitionsJoin` also checks furniture by water is waterlogged and long desks run
  unbroken from leg to pedestal.
**Check in game first:** water around waterlogged chairs and desks (no gaps, no flowing); the door's recessed leaf and
glass lighting (full-collision blocks light faces from the block they face); troffer frames and outlet plates
z-fighting at a distance; the vent louvres' 45 degree turn.

## rf140: a hiding mimic shows no relic at work

Jams: "Mimic's hiding shouldn't give off relic particle effects". While a mimic's disguise is drawn (`MimicFacsimile.hiding(e)`, sitting or unfolding), BearerFx draws no relic motes, BearerService.tick only ticks resources (no motifs, infusions, arms, roles or windup visuals) and AuraService drops its aura fields. Everything resumes once it is fully out. Compiles against the real jars; not playtested.

## rf141: Behemoth riders sit on it

Jams (after rf135): the rider should visibly ride the Behemoth, on its shoulder or its back. Before, the rider took
vanilla's seat (three quarters of the hitbox up, in its middle), which put them inside the body.

- **Core:** `core/facsimile/RiderSeat`: boxes round each trunk bone and head/neck/jaw bone at rest, own cubes only (no
  wings or growths, so nobody sits on a wing). A trunk taller than it is long is `upright`: the seat is on top of the
  highest trunk bone, 20% in from its left edge and clear of a head rising there. Otherwise (crawlers, fish, eels) it
  is on top of the trunk bone a little forward of the middle of its length. `of(parts, lean)` slides an upright one's
  seat onto the middle of its back (`flightBack`, the trunk bone highest once laid out at `FLIGHT_LEAN` 80 degrees)
  as a flier leans.
- **Entity:** `MutantFacsimile.positionRider` (mounts only): seat, then the renderer's lean tilt
  (`BodyClearance.tilt`, client side; the server has no lean), then `bodyFrame(1f).toWorld`, plus the passenger's
  own riding offset.
- **Tests:** `RiderSeatTest` 2 (seat on a trunk's top face for any/sky/sea bodies, fish on the back; laid flat the
  seat is near the top).
- **Check in game:** does the shoulder seat clash with an arm or a head part on some bodies; the seat while it walks
  (the trunk bobs, the seat doesn't); first-person view from the shoulder.

## rf142: fold relic polish (no threshold rune, doorways, step in, move threshold, send guests out)

Jams: with the relic panel the fold's entrance marker is unnecessary and gets in the way; give fold relics more to do
from the panel, and at Fabled and Mythic "doorway anchors" that take players into or out of the fold from wherever
the anchored door is.
- **No threshold rune.** A fold no longer places `fold_threshold`; the spot it was taken from is still the threshold
  (cast there to step in, sneak-cast to unfold) and the rooms page shows where it is. The block stays registered so
  old worlds load: it random-ticks itself away, and using it first still steps you in. Regrowth no longer skips the
  threshold spot (nothing stands there now); nothing else in regrowth changed.
- **Guests' way in** (the rune was it): admitted players crouching within 3 blocks of the owner come along when the
  owner folds or steps in (`RealmService.withCompany`), up to the guest count, and are told whose fold it is.
- **Rooms page** (`RoomsPanel`, same page): *Step in* (enter the room picked: from its threshold, from anywhere at
  Mythic, or from another of the relic's rooms; crouching company comes too), *Move threshold here* (pitches the
  room's threshold where you stand, any non-mod dimension; where you come out, where you cast to step in and unfold,
  where stored items drop on unfolding), *Send guests out* (when anyone else is inside).
- **Doorways** (Fabled 2, Mythic 4, one more standing alone; rite param `doorways`, rarity fills in for older
  relics via `core.realm.Doorstep.limit`): look at a door, open the panel, *Anchor this door here*. Walking through the
  open door steps you into the room (access and guest limit apply), and leaving by cast or membrane puts you back on
  that door's step. Inside the room, look at a door and *Make this door the way out to <doorway>*: walking through it
  brings you out at that doorway, so several doorways make the fold a hub between far-apart doors. Arrival is on the
  doorstep (the side you anchored from), facing away from the door. Doors can be named and removed; a broken door
  shows as gone and works again once a door is back. Backrooms doors can't be anchored.
- Saved in `realm/RoomLinks` (`relicforge_room_links`: pitched thresholds and doorways by room key); unfolding a room
  forgets its links.
- Tests: `PanelTest.roomsPageStepsInPitchesAndAnchorsDoors`, `doorstepsAndDoorwayLimits`; lang check covers the new
  keys. Compiles against the real jars; not playtested.
**Check in game first:** walking through an anchored door both ways (the doorstep side, no bounce back); company
coming along; the rooms page layout with the doorway section on a small window.

## rf143: Facsimile claws spread wide; head overhaul mockups

Jams: "Spread the claws of the facsimile claw hand out so it's more menacing." `arm/claws` (also the Metamorph CLAWS shape, which reads the same part) now fans its three talons 32 degrees apart from a wider palm, each with a skin knuckle and a longer two-step hook, and the thumb splays out sideways. Edited in `tools/gen_facsimile.py`. Core tests 570/570.

Head overhaul mockups (not built, waiting on Jams's pick): /mnt/project-files/facsimile-quality/head_mockups.png. They show sculpted (brow, sockets, cheekbones, hinged jaw), peeled (face hinged off a raw head), eye bloom, mandibles, horned skull and long face.

## rf144: the Backrooms shuffle (levels as plans, region epochs, cold rebuilds, small and big shifts)

Jams (2026-10-08): the Backrooms should feel alive and always changing, feed into other levels (parkade, boiler
rooms, pool rooms first), copy places players spend time, and regrow fold-taken ground with new things. Design:
project files `backrooms/overhaul-design.md`; Jams's answers: builds pin their region, mimics mostly your own,
Backrooms seepage yes (rare, mostly Fabled/Mythic folds), Parkade, Boiler Rooms and Pool Rooms first. This step is
the base the rest builds on.

- **Core:** `core/backrooms/LevelPlan` (a level: id, height, region `span`, `fill`, `tile`, `foldAt`, `arrival`,
  `shiftable`, `describe`) and `Epochs` (region to epoch). `BackroomsLayout` (the Lobby) implements it. A region's
  insides (mood, wallpaper, edges, pieces, doors, lights, holes, wear) are drawn from `eseed(epoch)`; epoch 0 is the
  old seed, so existing worlds look exactly as before (checked: identical tiles over 3 seeds). Wall-line cuts and
  border runs (and the doorway positions in them) never use the epoch, so a shuffled region always meets its
  neighbours. The only thing outside a region its epoch touches is the wall line just east and south of it (corner
  posts look at both sides), which rebuilds include.
- **Levels:** `backrooms/BackroomsLevels` lists the levels (`Def`: id, dimension, plan factory, fog distance) and
  registers each with `DimensionTravel`. `BackroomsChunkGenerator` takes `"level"` in its JSON (default `lobby`).
  `Backrooms.inside` now means any level; `Backrooms.lobby` is Level 0. Spawning and folds go through the plan.
- **Shuffle** (`backrooms/BackroomsShuffle`, state saved per level): epoch = global + per-region offset. A region is
  warm while a player is within 96 blocks; cold for 5-10 minutes, it moves on unless a player-placed block stands
  in it (`PlacedBlocks.anyIn`). Chunks remember the epochs they were drawn at (generator stamps them; saved in the
  chunk's NBT under `RelicforgeEpochs`, with the level id because the load event doesn't say which level); a loaded
  chunk that's behind is redrawn, two per tick, only its stale columns, skipping placed blocks and block entities;
  anything left inside a new wall is set down nearby. **Big shift** every 20-40 minutes: darkness pulse, a heartbeat
  and a far boom for everyone in the level, global epoch +1 with warm regions held back. `/relicforge backrooms
  shuffle` forces one.
- **Small shifts** (`backrooms/BackroomsShifts`): about every 12 s per player, somewhere 14-40 blocks off and out of
  every line of sight: a thin wall opens into a two-wide doorway, a doorway is walled up (only if a walk round it
  exists within 40 blocks), or a ceiling light dies or comes back. A door slams far off (or a ballast pops). Works
  on blocks in the `relicforge:backrooms_walls` tag; never within 2 blocks of a set piece, never in a pinned region.
- Tests: `BackroomsTest.connectedAfterShuffles` (nine regions at mixed epochs stay connected, no traps) and
  `shuffleStaysInItsRegion` (a new epoch changes over 5% of its region and nothing outside it but the east and south
  wall lines).
- **Check in game:** rebuild hitches when a far region redraws (16x64 columns of setBlock with light); whether the
  small-shift rate feels right; the big shift's sound.

## rf145: build fix (GuiCanvas instanceof) and a Java 17 compile check

- `GuiCanvas.icon` used `draw(...) instanceof ItemStack stack` where `draw` already returns `ItemStack`. Java 21
  allows that unconditional pattern; Java 17 (Gradle's `--release 17`) does not, so Jams's build failed. Now a
  plain local plus a null check.
- Threads compiled with the sandbox's javac 21 and no `--release`, so they never saw it. `tools/compile_check.sh`
  compiles the whole mod with `--release 17`; it passes on this commit and was the only such occurrence.

## rf146: four new Facsimile heads (eye bloom, peeled, mandibles, long face)

Jams picked these from the head mockups ("keep the blockier head aesthetic"; sculpted and horned skull discarded). All in `tools/gen_facsimile.py` (rf146 heads section, `row_teeth` helper):
- `eye_bloom`: skull burst into eyes on stalks (role twitch), small lipless mouth.
- `peeled`: a face_human plate hinged open off a raw muscle head (role hinge, so it flaps with the jaw), sinew strand.
- `mandibles`: two hooked jaws with inner fangs; new roles `mandible_l`/`mandible_r` in BodyAnimator scissor them apart (yaw) with the jaw cycle.
- `long_face`: too-tall skull, sagging eye slits, long nose, jaw (role jaw) hanging to the chest with skin strung across the gape.
Previews: /mnt/project-files/facsimile-quality/new_heads.png, new_heads_on_bodies.png. Not playtested.
Follow-up (Jams): the mandibles head now meets its neck with a neck-width stem instead of a wide block (mandibles_neck.png).
Follow-up (Jams): flicker and stray red bars on peeled. Facsimile models draw with no culling, so a face lying in the same plane as another cube's same-facing face z-fights; `settle()` in gen_facsimile.py (part(..., settle=True), on the four new heads) pushes the later face out 0.05. Peeled's two teeth rows no longer overlap, and its diagonal sinew strands (the red bars) are gone, replaced by torn muscle along the flap's hinge.

## rf147: Metamorph feel overhaul (own limb rig, strikes, landings, body lean) and metamorphic legs

Jams: "Overhaul the feeling of using the metamorph relic to be more fluid and less floaty as currently it feels like
it's just models pasted onto the player. Additionally implement metamorphic legs." Renders and GIFs in project files
`metamorph/feel-overhaul/`.
- **Own limb rig:** grafts no longer copy the vanilla arm pose. `core/shape/GraftMotion` (pure) works out each limb's
  target pose (pitch, abd, twist, bend) from how the player moves, and a damped spring per angle chases it
  (`GraftMotion.Spring`, 6 substeps a tick, read between ticks). Each shape has its own weight: claws snap
  (omega 1.05), a hammerfist swings late and overshoots (0.46, zeta 0.42). `client/shape/ShapeRig` ticks one per
  player in `ClientShapes`; `GraftDraw.poseLimb` turns the graft at the vanilla pivot by the rig's pose (vanilla pose
  kept while using an item, swimming, gliding, asleep; legs also while riding). First person keeps the vanilla hand
  pose with the rig's elbow.
- **Strikes:** a swing starts that arms shape's own keyed blow (`GraftMotion.strike`: claws rake, blade sweeps flat,
  hammerfist comes down overhead, whip cracks overhand, tendrils draw back and lunge, swollen arms jab), 8 to 14 ticks,
  the striking arm's spring driven 1.35x harder. A landed blow sends `ShapeFxPacket.IMPACT` (spray along the blow, bone
  chips for heavy arms, the arm recoils, your view jolts) and a per-shape hit sound.
- **Locomotion:** arms hang by weight and swing against the stride, sweep back in a sprint, lift rising and brace
  falling, raise a guard sneaking; whip links trail the arm's swing. The body leans into a sprint and a heavy blow,
  banks into turns and squashes on landing (`ClientShapes.onRenderPlayerLean`, pose pushed at LOWEST, popped in Post).
  Landings (`ShapeRules.LAND_MIN_SPEED` 0.28) kick the springs (arms fling, legs squat) and kick up dust
  (`ShapeFx.landed`). With shapes out a fall pulls 0.025 harder a tick (`FALL_PULL`, local player only), so jumps
  come down instead of drifting.
- **Sinew roots:** new growth `sinew_roots` (weight 0): a muscle knot with veins over the skin where grafts meet the
  torso, at `GraftPlace` `collar_l/r`, `blade_l/r` (every arms shape and musclemass) and `hip_l/r` (legs).
- **Legs:** fourth slot `Shape.Slot.LEGS` (`Worn` has `legs`; the wheel tints it green). Grafted legs replace the
  vanilla legs once 45% grown, fitted so the foot sits `Shape.LEG_DROP` (12 px) below the hip; the knee folds back and
  the foot tips against it. Defaults picked (Jams to confirm):
  - **Hindlegs** (`backward_knee`): +18% speed, +0.5 step height, a sprinting jump bounds forward, 4 more blocks of
    safe fall.
  - **Pillars** (`stumps`): knockback immune, -8% speed, no fall damage, and a fall of 3+ blocks lands as a
    shockwave (`ShapeRules.pillarSlam`, the hammerfist slam scaled 0.6 to 2.2).
  - **Clingers** (`hand_feet`): walk into a wall to climb it (client side; a regrip slip every 18 ticks so the server
    never sees a long float), sneak to hang on sliding slowly, half fall damage, +5% speed.
  The full body uses the relic's legs when it has some.
- **Previews:** compile `tools/shape_motion/MotionDump.java` against the mod classes, then
  `tools/preview_shapes.py --motion <classes> <dir with MotionDump.class>` renders `shape_legs.png` and
  `shape_motion_*.gif` from a small Java dump driving `GraftMotion` (idle, walk, strike, jump, landing).
- **Tests:** `ShapeTest` +4 (legs slot round-trip, springs settle and the hammerfist overshoots, strikes start and end
  at rest, legs stride and tuck, pillar slam curve).
- **Check in game:** strike timing against the vanilla attack cooldown; lean and bank with armour and capes; clinger
  climbing on servers with strict movement checks; held items still follow the vanilla arm pose (grafted arms only grow
  with an empty main hand, but a musclemass swells them whatever you hold).

## rf148: wild rune traps carved into the world

Jams (2026-10-08): "Implement a system for randomly generating runic awl carved traps that spawn in the world."
Default chosen (no design round): traps are carved into existing places when their chunks are first generated,
not a new structure.

- **Data:** `relicforge/rune_trap/*.json` (`core/rune/TrapBlueprint`: spot floor/wall/ceiling, weight, danger
  range, rune slots in clause order with `a|b` alternatives and `x?0.3` chances (+0.1 per danger), focus affinity,
  links) and `relicforge/rune_trap_site/*.json` (`core/rune/TrapSite`: structure ids or `#tags`, `spawners`,
  `backrooms`, `per_chunk`, `max_per_chunk`, `danger` 0-4, optional trap list). Loaded by `core/rune/TrapData` in
  `AxisDataLoader`, kept in `RelicContent.traps()`. Shipped: 8 traps (plate_burst, snare_plate, tripwire_bolt,
  ceiling_ward, sentry_eye, alarm_plate with 1-2 wall arrays that hear it, undertow, volley) and 10 sites
  (mineshafts 0, monster rooms 1, pyramids 1, trail ruins 1, Backrooms 1, stronghold 2, mansion 2, fortress 2,
  bastion 3, ancient city 3).
- **Planning (core, tested):** `core/rune/TrapPlanner` chooses each slot's rune that the focus can serve, builds an
  awl that cuts them (tier 4, families as needed, rank = max(danger, what the rune count needs)), lays strokes out
  with `core/rune/SlateLayout` (random spot and turn per rune, kept a dot apart, then touching, never sharing a
  groove), compiles with `ArrayCompiler` exactly like a player's carving, and charges it for 5 + 2*danger + 0-4
  firings (capped at the awl's max).
- **World (`rune/RuneTraps`):** `ChunkEvent.Load` with `isNewChunk()` queues the chunk; two chunks a tick are
  carved on the server thread (never during generation; block reads never load neighbour chunks). Regions are the
  structure pieces in the chunk (`startsForStructure`), 9x5x9 around spawners, or the whole chunk in the Backrooms.
  Spots come from sampled standing cells: the floor under, walls beside (chest or head height, open space in
  front), the ceiling 2-4 above. Traps keep 4 blocks apart and favour spots within 5 blocks of a chest or barrel.
  The focus is a fresh relic (common at danger 0 up to rare at 4, nudged by the blueprint's affinity), rerolled up
  to 6 times until the plan fits; links must find their minimum count of facing spots 2-6 blocks off or the whole
  trap is dropped.
- **Wild arrays:** `Inscription.WILD` owner. `ArrayRuntime` counts players as their enemies whatever PvP says
  (monsters and animals only when a WHO rune names them). A wild array whose block was replaced without an event
  (Backrooms shifts) is forgotten silently; `BackroomsShuffle.rebuild` queues the chunk so redrawn rooms get fresh
  traps (capped by what's already there). Disarm: open the face with an awl and lift out the relic (that's the
  loot), scrape the runes, or break the block (drops the relic).
- **Commands:** `/relicforge trap <id> [danger]` carves one on the face you look at (links on nearby walls);
  `/relicforge trap chunk` rolls the current chunk's traps afresh.
- Smith's Guide runes "arrays" page caption mentions wild arrays. Tests: `RuneTrapTest` (6).
- **Check in game:** whether damage from the focus reaches players on a server with PvP off (the stand-in caster
  is a FakePlayer, so player damage may be refused there; snares, slows and pulls still work); trap density in
  pyramids and strongholds; hidden plates feel fair.

## rf149: armour and flesh awling (two new kinds of Runic Awling)

Jams asked for armour awling and flesh awling. Arrays now go into three grounds (`core/rune/Ground`: FACE, ARMOUR,
FLESH); the grammar is the same, `core/rune/BodyRunes` holds what differs and `ArrayCompiler.compile(..., ground)`
enforces it.
- **Which runes:** bodies take the bearer triggers (wounded, casting, burning, struck, sight, ward, pulse, and the new
  **Blow** `dwe`, type `hit`: the bearer lands a blow), never a block's (tripwire, pressure, hearing, powered,
  stocked, ripe: `body_when`), no Items pick (`body_who`) and no machine runes (`body_what`). New What runes for
  bodies only: **Mend** `wqwq` (heal 4), **Harden** `deed` (Resistance I 4 s), **Surge** `wewe` (Speed II 3 s).
  On a face these give `seal_only` / `body_only`. Runes per array: armour 4/5/6/8/10, flesh 3/4/5/6/8 by awl rank.
- **Armour** (`rune/BodySlates` "worn:", `rune/BodyArrays`): awl in main hand, armour piece in off hand, use in the
  air: the slate opens (background = a block of the piece's material). Any awl. The array lives on the item
  (tag `RelicforgeRunes`: strokes, focus, charge, awl, owner, colour); pour Mana as on a face. Only fires on players,
  from each worn piece; the focus is cast as the wearer itself (`CastContext.of(bearer, ...)`).
- **Flesh** ("flesh:<entity id>"): needs the new rare **Sanguine** awl affix (`awl_sanguine`). Sneak + use in the
  air for your own body; use on your pet, your thrall or an unowned animal for theirs. Lives in entity persistent
  data; each rune held is a -1 max health modifier (`BodyArrays.tax`), cutting costs 1 health per rune, each firing
  costs `cost x 0.08` health instead of charge, never below 2 health. Flesh hits x1.3 and rests x0.7. Lost on death
  (kept through the End portal via `PlayerEvent.Clone`).
- **Events:** struck/blow come from `LivingHurtEvent` (the attacker / the victim are the picks), cast from
  `CastingService` (`BodyArrays.cast`), wounded crosses like a seal's. One event sets an array off once.
- **Look** (`client/rune/BodyRuneLayer`, on every living renderer + player skins): armour runes engraved (dark cut,
  bright lip, focus colour as deep as the charge) on helm brow, breastplate, thigh and boot; flesh runes as scars
  (pink welts, raw line, a blood ember) on a humanoid's chest or any creature's flank. They flare on firing
  (`BodyRunePacket`, protocol 44), with sparks or a blood spray. Carved armour lists its array in the tooltip.
- Guide: runes chapter page 4 "bodies" (`BodyDemo`); RuneTable rows close up to fit.
- **Not playtested.** Things to check in game: decal placement on vanilla vs artifact armour meshes (offsets are
  guesses in `BodyRuneLayer` HELM/BREAST/THIGH/BOOT; the 3D artifact armour may cover them), the flank decal on
  odd-shaped mobs, and blood costs feeling fair.

## rf150: the Parkade, the Boiler Rooms and the Pool Rooms (and the doors between levels)

Step 3 of the Backrooms overhaul (design: project files `backrooms/overhaul-design.md`; rf144 was the shuffle). Three
new levels, each its own dimension drawn by the same generator (`"level"` in the dimension JSON), all shuffling
like the Lobby. Previews: project files `backrooms/v5/` (`tools/backrooms_preview/render.sh` now takes `LEVEL=`).

- **Core** (`core/backrooms`): `GridLevel`, the shared skeleton of a level built on a grid of cells: wall lines cut
  per region (epoch-free, so shuffled regions still meet), a Kruskal maze per storey with merged rooms, forced
  edges and border runs, and `Flight`s (ramps or stairs) between every pair of storeys in every region, the storey
  above cut open over them with a rim kerb or railing.
  - `ParkadeLevel`: 6 decks of 8x8 cells (8 blocks), pillars at the posts (hazard-striped foot, painted bay
    letter), painted stalls with parked cars (2 wide, 4 long, nose to the stall side), oil and cracks, slab ramps 4
    wide, sodium lamps; moods open, walled, dark, full. Stairwell doors.
  - `BoilerLevel`: 5 storeys of brick rooms on an uneven 12-cell grid; boiler halls 3x3 cells and two storeys
    high with a grating catwalk round them and a 3x3 boiler (firebox, rivet band, flue to the ceiling); pipes
    along the walls, caged bulbs, valves, steam vents, steel stairs; moods pipework, tight, hot, dark.
  - `PoolLevel`: 3 tall storeys of white tile; arches between rooms, shallow pools inset in the floor, chutes
    (a tiled tube of water) dropping a pool into the one below, a dark-blue stripe at the foot of every wall, tile
    stairs, ceiling lights on a 4-block grid; moods bright, open, corridors, dim. Changing-room doors.
  - `Tile` kinds 20-39 for all of it; door tiles carry a style (office, stairwell, boiler, pool) and a passage bit.
    The Lobby's fake doors now become passages about a fifth of the time.
  - Tests: `BackroomsLevelsTest` (a half-block walker that climbs slabs and stairs and swims): every storey of every
    level joined, no traps, still joined after shuffles, shuffles stay in their region, water never spills,
    `fill` and `tile` agree, arrivals land on open floor, every feature shows up.
- **Game side:** the blocks (`ModBlocks`, rf150 section; unbreakable, no items): `BackroomsVariantBlock` (concrete,
  deck, pillar, brick, boiler floor, pool tile; `variant` 0-9), `ParkedCarBlock`, `BoilerBlock` (firebox glows and
  crackles), `SteamVentBlock` (random-tick bursts: hiss, 2 s of steam that hurts and shoves up), `CatwalkGrateBlock`,
  `BackroomsFixtureBlock` (pipes, valve wheel, railing), `CagedLampBlock`, sodium and pool lamps (a
  `FluorescentPanelBlock` with its own light level), concrete slab, steel and tile stairs, and three more door
  blocks on `OfficeDoorBlock`. `BackroomsPalette` maps the new tiles. The wall tag gains concrete, brick and tile.
  Assets: `tools/gen_backrooms_levels.py` (textures, models, blockstates; the car is built whole and cut per
  block); sounds: `tools/gen_backrooms_sounds.py levels` (a hum and two far-off noises per level). Biomes set each
  level's fog colour and sounds; fog distance is in `BackroomsLevels` (parkade 36, boiler 26, pools 64).
- **Doors between levels** (`backrooms/BackroomsPassages`): a door with `passage=true` leads to a neighbouring level
  (fixed by where it is: Lobby to Parkade, Boiler Rooms or Pool Rooms; Parkade to Lobby or Boiler Rooms; Boiler
  Rooms to Lobby, Parkade or Pool Rooms; Pool Rooms to Lobby or Boiler Rooms). The first time through, it pairs
  with an unpaired passage door over there (searched region by region, checked in the world) and the pair is
  saved both ways (overworld saved data `relicforge_backrooms_passages`), so the way back is the door you came out
  of. A pair whose other door a shuffle took away re-pairs the next time. Exit doors in the new levels go home as
  in the Lobby. Noclipping (suffocating in a wall) inside the Backrooms slips you into a neighbouring level.
- Boiler-room heat: hunger drains about twice as fast down there (`BackroomsEvents.HEAT`).
- **Check in game:** car models (orientation in every facing), the catwalk grate's see-through, steam-vent damage
  and frequency, the boiler rooms' brightness, sound levels, the first trip through a passage door (it searches
  and may draw chunks over there).

## rf151: mimics (copies of players' haunts in the Lobby)

- **HauntTracker** (overworld SavedData `relicforge_haunts`): per player, heat per 16-block section (sampled every
  10 s; sleeping +30, opening a container +3, crafting +1, placing a block +0.5; half-life 48000 ticks). A section
  turns into a haunt at heat 90 and gets a block-state-only snapshot (flood fill of the air round you, 32×16×32 cap,
  doors close it off) translated into Lobby tiles: floors carpet, ceilings ceiling tile, walls wall/baseboard,
  stairs stay stairs, doors become locked office doors, beds/block entities/crafting tables desks, furnaces
  monitors, fences/walls partitions, light blocks and torches ceiling panels. Recopied at most every 48000 ticks;
  24 cells and 6 copies per player kept. No items ever.
- **Core** (`core/backrooms/Mimic`, `Mimics`, `pieces/MimicRoom`): `Mimic.wrong(seed)` applies 2-3 faults
  (mirrored, turned, taller, longer, extra door); `opened()` cuts a doorway if nothing inside is reachable;
  `sealed()` raises or fills pits you couldn't climb out of. `BackroomsLayout.place()` puts a MimicRoom first in a
  region that holds a copy. MimicTest checks recognisable/joined/no traps.
- **BackroomsMimics** (Lobby SavedData `relicforge_backrooms_mimics`): placement stays a pure function of (region,
  epoch) because copies are only ever promised to a region's *next* epoch (then `layout.forget`). Every 30 s, per
  player in the Lobby, 35% to promise a copy 2-4 regions away (at most 2 near each player), 85% their own (hotter
  likelier), else someone else's. Entering one says "You know this room" / "Someone lived here"; 40% a Facsimile
  or mimic Facsimile lurks inside.
- Commands (op): `/relicforge backrooms haunt` copies where you stand now; `/relicforge backrooms mimic` puts your
  hottest copy two regions off and shifts that region now.
- Only the Lobby holds copies; the new levels have no piece system yet.
- Previews: /mnt/project-files/backrooms/v6/.
- **Check in game:** haunt heat pace (how long until a base is copied), the translation of modded blocks, the
  lure spawn, the save size of copies.

## rf152: /relicforge refill resets Behemoth cooldowns

Jams: "Make the refill command reset behemoth cooldowns." `/relicforge refill` now also clears every calamity rest
(`CalamityService.clearRests`, so a Mythic can Unleash again at once) and, while riding, a Behemoth's slam and leap
cooldowns (`Behemoth.refill`). Relic cooldowns, including a calamity's burnout, were already reset by it.

## rf153: fresh ground where folds take the world, and Backrooms seepage

- **Fresh ground** (`realm/DonorGround`, pure half `core/realm/FreshGround`): a regrowing fold no longer puts
  back a copy. Six donor spots 1024-6144 blocks off (chunk-aligned) are scored by how their surface
  (`getBaseHeight` WORLD_SURFACE_WG) meets the hole's rim (natural ground, skipping player builds); the best one
  is generated in scratch `ProtoChunk`s on a background thread (biomes, noise, surface, carvers, then
  `applyBiomeDecoration` for ores/trees/flowers; generated ring of 2 chunks, empty chunks out to 8 for reads), and
  the taken volume is copied out shifted by the median rim difference (max ±12). Block-entity blocks become air.
  The regrowth waits up to 200 ticks for it, else grows back the old copy; any exception does the same.
- What counts as the volume: naturally placed taken blocks, plus the open air in the volume when no player build
  is in it or within 2 columns (then new ground can rise into it). The caster's feet and head spot stay open.
  The Backrooms and the pocket keep the old regrowth (folds can't take the Backrooms' unbreakable blocks, so
  epoch regrowth there would change nothing).
- New ground never grows into a living entity's spot.
- **Seepage** (`realm/Seeps`, overworld SavedData `relicforge_seeps`): chance per fold 0.3% Common, 0.6%
  Uncommon, 1% Rare, 5% Fabled, 8% Mythic, only away from builds. `FreshGround.seep` draws carpet floor, ceiling
  with panels, wallpaper where it meets the world, a doorway on one side and a passage office door across from it;
  outside the Backrooms that door does `Backrooms.drop(Cause.SEEPAGE)`. After 72000 ticks (once loaded and no
  player inside) it fades: fresh ground grows over it, clearing only its own blocks.
- Op command: `/relicforge backrooms seepage` makes your next fold seep.
- Known: `WorldGenRegion.setBlock` tells the real level about POI changes at donor coordinates (a bee nest from a
  donor tree); harmless, vanilla-checked on load. Not run in game: **check** the donor generation actually
  completes (log warns "Fresh ground for a fold couldn't be grown" if not), the time it takes, rim fit on hills,
  and the seep door.

## rf154: the Behemoth's rider sits inside its chest (a mech's pilot)

Jams: the shoulder/back seat (rf141) didn't come out nicely; put the player inside the chest like a mech.

- `core/facsimile/RiderSeat` now finds the chest (the highest trunk bone of an upright body, the front trunk bone of a
  long one or a fish; own cubes only) and `cockpit` = its middle, 60% of the way up: where the rider's eyes go. The
  shoulder/back code is gone.
- `MutantFacsimile.positionRider` puts the rider's eyes there (with the flier's lean tilt on the client); `piloting(e)`
  says whether someone is in one, and `ClientControlFx.onRenderPlayer` doesn't draw them (they'd poke through).
  First person looks out through the chest from inside (its faces are culled from within).
- **Tests:** `RiderSeatTest` (eyes inside the chest for any/sky/sea bodies; top or front trunk bone).
- **Check in game:** the first-person view (does the head or an arm block it?); third person (the beast with no one on
  it); the hand still drawn in first person.


## rf155: wild traps can be found (hidden ones no longer invisible to everyone)

Jams playtested `/relicforge trap`: the runes showed nowhere (world, truesight, slate). Cause: the trap rolled the
Hidden rune, and a hidden array shows only to its carver, which for a wild array is nobody. Now: the slate shows a
wild array's runes to whoever opens the face with an awl (so it can be read and scraped); any hidden array's grooves
show for 5 s after it fires (client `ClientInscriptions.REVEALED`); Hidden chances in the shipped traps lowered
(plates 0.5, others 0.35-0.4, the alarm plate 0.6 instead of always); `/relicforge trap` lists the runes it cut.

## rf156: the Mall, the Hotel, the School and the Library

- Four new Backrooms levels on `GridLevel` (`core/backrooms/MallLevel`, `HotelLevel`, `SchoolLevel`, `LibraryLevel`),
  each its own dimension (`data/relicforge/dimension/<id>.json`, biome with its fog, hum and far-off sounds).
- `GridLevel` gained **spans** (`span()`, `Span`, `inSpan`, `spanPost`, `gallery`): one room open through several
  cells and storeys (the mall atrium, the hotel ballroom, the school gym, the library hall), its upper storeys a
  gallery round the void. Also `wallDoor` (a door in a wall line, with an exit and passage share), `againstWall`,
  `ways`, `rimSide`, `lampState`.
- **Door codes in wall columns are `-1 - code`** (Boiler too): code 0 is a locked north door, which read as open
  before and left 1-wide gaps. Furniture (lockers, desks, library tables) never goes in a cell a flight touches.
- Tiles 40-66 (Mall 40-47, Hotel 48-53, School 54-59, Library 60-66); door styles now 3 bits: 4 hotel, 5 lift,
  6 classroom, 7 library. `Tile.open` includes dead plants, sconces and reading lamps.
- Blocks (`ModBlocks` rf156): mall_tile, mall_wall (variants 4-7 dead signs), storefront, shop_shutter, mall_light,
  mall_planter (in `minecraft:dead_bush_may_place_on`; the shrub is vanilla's dead bush), glass_railing,
  hotel_carpet, hotel_wall, hotel_ceiling, hotel_sconce (`CagedLampBlock`), chandelier and pendant_lamp (ceiling
  blocks with a hanging model), hotel_stairs, hotel_door, elevator_door, linoleum, school_wall, locker and
  chalkboard (`BackroomsFacingBlock`: facing + variant), gym_floor, school_stairs, school_door, library_bookshelf,
  library_floor, library_wall, reading_lamp (`TableLampBlock`), wood_railing, library_stairs, library_door.
  Assets: `python3 tools/gen_backrooms_levels.py rf156`; sounds: `python3 tools/gen_backrooms_sounds.py rf156`.
- Passages (`BackroomsPassages.EXITS`): Lobby to all seven; Parkade to Lobby, Boiler, Mall, Hotel; Boiler to
  Lobby, Parkade, Pool, School; Pool to Lobby, Boiler, Hotel; Mall to Lobby, Parkade, Hotel; Hotel to Lobby, Mall,
  Pool, Parkade; School to Lobby, Boiler, Library; Library to Lobby, School, Hotel.
- `BackroomsLevelsTest` covers the four (connected through shuffles, doors stand in walls, everything shows up).
  Previews: `LEVEL=mall tools/backrooms_preview/render.sh ...` (also hotel, school, library); renders in
  /mnt/project-files/backrooms/v7/.
- Guide: no chapter (rf134b rule: the Backrooms stay a surprise). Three more torn pages at the end of Facsimiles
  (`TornPage.deeper/shops/copies`), in other hands, atmosphere only: no ways in or out, no level names.
- Not run in game: **check** the glass balustrade and chandelier render types, the dead bush staying put on its
  planter, the lift doors' look, and fog distances.


## rf157: seepage copies the taken ground; anchored doors glow

Jams: seepage shouldn't be a preset room; it should "backroomify" the area, an off-kilter duplicate, with a random
1x2 air spot facing out as the entrance door. And doors that lead to folds should have an effect.
- **Seepage** (`FreshGround.seep(was, in, ...)`, `RealmService.seep`): the taken blocks (the regrowth sprouts, read
  as open / solid / water) plus a ring of the world round them are copied back with two `FreshGround.faults`
  (mirrored x or z, heaved up or sunk a block, slipped a block in x or z), then each solid block becomes carpet (open
  above), ceiling with a panel on a 4-grid (open below), wallpaper or baseboard (facing open air), or plain wall
  (buried). Water stays water. The door: a random spot of open air two tall on the copy's ground, facing two open
  blocks with ground under them, preferring one with wall at its back; passage office door as before. No spot (flat
  fully-solid ground): no seep, fresh ground instead. Fading, Seeps bookkeeping and the door's drop are unchanged.
- **Doorway glow** (`realm/DoorwayGlow`): every 4 ticks, anchored doors (and their inner doors in the pocket)
  within 24 blocks of a player leak `REVERSE_PORTAL` motes from the jambs and the crack under the door, drifting
  onto the doorstep; open, the opening fills with them; a thin portal hum now and then.
- Tests: `FreshGroundTest` seep tests replaced (hillside copy is Backrooms tiles only with one reachable door,
  every copy differs, flat solid ground gives none). Not run in game.

## rf158: rune grooves stop flickering; wild trap relics only come out by awl

- Jams: each groove segment's outer edges flickered. A segment's floor and two walls were drawn on one plane and
  overlap the next segment's at every joint (segments run past their ends to meet), so different shades tied in
  depth. `ClientInscriptions.grooves` now draws them as three layers a distance-scaled step apart (lit wall, shadowed
  wall, floor on top); the charge fill sits above all three, its highlight one more step up.
- Jams: a trap's relic should drop only when an awl retrieves it. Breaking or blasting a wild array's block no longer
  drops its focus (`InscriptionService.lose`), and lifting it out of a wild array's slate needs an awl in hand.

## rf159: the Behemoth's cockpit works on the client; its rider rises with it

Jams (screenshot): the rider was still drawn, sat on top of it. Cause: `MutantFacsimile.mountOf` is server-only, so on
the client `isMount()` was false and both `positionRider` (rf141, rf154) and the render hiding fell back to vanilla.
- `MutantFacsimile.MOUNT`: a synced boolean set with `mountOf` (and on load); `isMount()` reads it.
- The rider is put on at once (`Behemoth` HANDLER `startRiding`, no more lift) and rises out of the ground inside it:
  `positionRider` lowers their eyes by the drawn sink, never below the beast's feet + 0.3 (no in-wall view).
  Presses and jump wait until it is up.
- `sunk()` uses `MOUNT_RISE` for a Behemoth (it used the wild 70-tick rise, so the model snapped up at the end).

## rf160: armour item models are the worn sets; rank trim glows with the rank

Asked by Jams (2026-10-08): bring the armour item models in line with the worn designs, and turn the neon
trim into glowing areas whose intensity grows with the piece's rank.
- **Glow (worn):** the rank trim on the overlay is now a muted inlay of the rank colour at every rank. The light
  comes from `..._glow_<rank>.png`, drawn by the new `client.armor.ArtifactArmorGlowLayer` (the piece's model again,
  `RenderType.eyes`: additive, full-bright). Amounts in `armor_kit.GLOW` (Common 0, then 0.2 / 0.36 / 0.56 / 0.78),
  gems and visor slits hotter (`GLOW_KIND`, a white-hot core past 0.9), a halo onto the plate round the trim from
  Fabled (`HALO`), and Mythic breathes (0.84-1.0). Rank-dyed cloth (tabards, sashes, plumes) is a deep dye, never lit.
  The layer goes on every living renderer with a humanoid model plus both player skins.
- **Item models:** `armor_kit.item_model` turns the worn shell and pieces into block-model elements on the same
  textures: base (tintindex 0), overlay, and a lit-trim layer (`..._lit_<rank>.png`) whose element light grows by rank
  (`ITEM_LIGHT` 7/10/13/15, unshaded from Fabled). A dark inner box shows through the hood's face and cut sleeves.
  120 models `artifact_<item>_<class>_<rank>.json`, chosen by the `armor_class` property and the new `rank` property
  (Rarity ordinal); unmade pieces show plate/Common. `assets/minecraft/atlases/blocks.json` stitches the armour
  textures into the block atlas. The hand-built armour icons in `gen_artifact_models.py` are gone.
- Dyed artifact armour now shows its dye on the item too (`ArtifactColors.tint`).
- **Check in game:** the glow over the armour (`eyes` on coplanar faces) from far away and through water; the item
  icons' framing in GUI, hand and item frames; that the block atlas picks the textures up (missing ones show purple).

## rf161: the deeper levels deepened (parkade roof, hotel rooms, machine shops, mall fittings)

Jams: deepen the levels besides the Lobby. The Parkade wants a top storey with endless huge columns into the sky
and cars sized to the player; the Hotel ornate furnished rooms; the Boiler Rooms machine shops with dangerous
machinery; the Mall more unique places and oddities. And fix the hotel and boiler stair railings (malformed, the
boiler ones with broken textures).
- **Railings**: `GridLevel.rimSide` and `BoilerLevel.railSide` return -1 at a stairwell's corners (they used to
  fall back to north and stick out sideways). Models whose elements poke out of 0..16 (the boiler railing's posts,
  lamps hung below their block) drew neighbouring texture pixels: `gen_backrooms_levels.model` now gives every such
  face a uv pulled back onto the texture (`fit`).
- **Parkade** (`ParkadeLevel`): 7 decks, the top one (`ROOF`) has no walls, ceiling or filler; giant columns 5x5 at
  every second post each way (`COLOSSUS`) run to the dimension's top with caged lamps on their faces every 9
  blocks; the other posts are lamp posts. Its own dimension type `parkade` (128 tall); `BackroomsLevels.Def.fogAt`
  pushes the fog out to 64 on the roof. Bays are 10 blocks; cars are 3 wide, 5 long, 2 high (`Tile.car(facing, w,
  l, layer, colour)`, `ParkedCarBlock.PART` 0-29, the cabin a block over rows 1-3 with a lower collision box);
  roof stalls face away from the bay's giant column.
- **Furnishings**: `BackroomsFurnitureBlock` (facing + variant, a shape per piece turned with the facing, light per
  piece) and its kinds `HotelFurnitureBlock` (bed in four blocks, nightstand, armchair, wardrobe x2, desk, fireplace
  with fire), `hotel_painting` (4 paintings in two halves and a mirror, no collision), `hotel_lamp`
  (`TableLampBlock`), `MachineBlock`, `MallFixtureBlock`. Tile kinds 67-72 (`Tile.piece(kind, facing, part)` with
  the `FURN_`, `MACH_`, `FIX_` parts; `CHAIN` is vanilla's chain). Carpet 4-6 (rug, rug border, room carpet),
  hotel ceiling 2 (coffered), boiler floor 3-4 (steel plate, keep-clear paint).
- **Hotel rooms** (`HotelLevel.room/furnish`): 80% of dead ends (not ballroom or stair cells). The room's way in
  becomes a wall with a one-wide doorway at its end (wall code 4); no locked doors open into rooms. Layout from the
  doorway (`GridLevel.roomLocal`): bed against the back wall with a painting over it and nightstands, wardrobe in the
  first corner, fireplace halfway down that side with an armchair facing it, desk across (rooms 5+ wide).
- **Machine shops** (`BoilerLevel.Shop`): 70% of regions, 3x2 or 2x3 cells on one storey clear of the hall and the
  stairs. Stations every 3 blocks in rows every 4 (`station`), keep-clear paint in front, sodium lamps and hoist
  chains over the gangways. Saw 6, flywheel 5 (and flings you), lathe 4, grinder 3 damage on touch (new damage type
  `relicforge:machinery`); the press ram (b+3, crosshead b+4, die plate b+1) cycles once a random tick starts it,
  stepping on the die brings it down 8 ticks later, 14 damage in the stroke.
- **Mall** (`MallLevel.fitOut`): shops are CLOTHES (rails, mannequins along the back), ARCADE (cabinets, screens
  light 7, chirps), EATERY (counter, tables and chairs), MANNEQUINS (a crowd facing the door) or EMPTY; crossings 9+
  blocks with 3+ ways are food courts (35%); payphones on concourse walls (ring now and then, client sound); 40% of
  atriums have a carousel (painted drum, horses on brass poles) instead of the fountain. Mannequins turn to face the
  nearest player within 24 who isn't looking at them (scheduled ticks once a random tick starts them).
- `BackroomsLevelsTest.shuffleStaysInItsRegion` counts only built blocks (the parkade's open sky doesn't change).
- Previews: /mnt/project-files/backrooms/v8/. Not run in game.

## rf162: third person in a Behemoth

Jams: put the player in third person by default when they summon the Behemoth. `ClientControlFx.onClientTick`: when the
local player starts piloting one (`MutantFacsimile.piloting`), the camera goes to third person (behind) and the view
they had is put back when they get out. F5 still changes it during the ride.

## rf163: the overworld stands inside a superstructure (indoor sky)

Jams: an "indoor" skybox for the overworld that makes it feel like it is inside a superstructure. Of the concept
renders (/mnt/project-files/indoor-sky/), Jams picked the ribbed dome at night.
- `client/sky/IndoorSky`: registers its own effects for `minecraft:overworld` (Forge's registration is a map put,
  so it replaces vanilla's `OverworldEffects`; no mixin). `renderSky` draws, instead of sun/moon/stars/sunrise, a
  paraboloid vault (crown 1500 up, meeting a round wall of radius 3600 at the rim 260 up) with 48 ribs, ring beams
  every 500, lamp rows along the rings, a glowing oculus at the crown, and the wall with floor slabs, buttresses and
  lit windows. Built in world units round the camera (centred on it, so the wall stays on the horizon) and scaled
  by `K` 0.02 into the far plane; painter's order, no depth test, position-colour quads, per-vertex distance haze.
- Day and night are its lighting (`Light`, from `getTimeOfDay`, rain and moon phase): the oculus is the sun and,
  faintly, the moon; lamp rings wake from the crown outward as day rises and go out from the edge inward at dusk,
  ~6% stay on at night; more windows are lit at night. Rain dims it all. `ComputeFogColor` pulls the fog 85%
  toward the vault's haze (not under fluids, blindness or darkness); `getSunriseColor` is off while it is on.
- Client config `indoorSky` (default true) brings back the vanilla sky. Other dimensions borrowing the overworld's
  effects keep the vanilla sky. Purely visual: skylight, the day cycle, crops, spawning, beds are untouched. Clouds
  and rain are vanilla's. Shader packs draw their own sky over it.
- Not playtested; compile-checked only. Roughly 8k quads rebuilt per frame: if it shows in profiling, cache the
  static parts (wall, beams) in a `VertexBuffer` and only redraw lamps and glow.

## rf164: the Boiler Rooms' machine shops become processing plants

Jams: the machine shops should be industrial processing plants making unknowable goods, not stations: a meat
packing plant meets twisted Backrooms production lines.
- **Layout** (`BoilerLevel.plant`, same `Shop` rectangles, 70% of regions): lines run the plant's long way in rows
  every 4 (`plantLocal`: lane 0 the belt, 2 the overhead rail, 1 and 3 walkways), directions alternating, a walkway
  all round. Each line: feed chute in the ceiling over its first belt, open flywheel motor beside it, band saw 30%
  down (`bladeAt`), press (MachineBlock ram b+3, crosshead b+4) 70% down (`pressAt`, never under the curtain), and a
  two-high curtained hatch at the end. Over the rail lane, wrapped forms hang every second block (75%), a quarter of
  them dipped into scalding vats; finished goods (papered parcels, trays of labelled tins) stacked by the hatches. A
  strip curtain crosses the whole plant at its middle (over the belts at b+3/b+4 so goods pass under). Floors: wet
  quarry tile (boiler floor 5), a drip gutter under the rail (6), keep-clear paint beside the saw and the press.
- **Blocks**: `ProcessingBlock` (`process_line`, Tile kind 73 `PROCESS`, `LINE_` parts): belts pull whatever stands on
  them along their facing (both sides, 0.025/tick); the saw belt cuts (5 machinery damage); vats scald (hot floor,
  3); the chute drops goods (`BoilerLevel.chuteGoods`: lumps, or orbs one chute in four) every 70-140 ticks once a
  random tick starts it; forms and curtains have no collision (`Tile.open`). `ProductBlock` (`line_goods`, kind 74
  `PRODUCT`, `GOODS_`): on a belt it moves a block every 20 ticks, waits if blocked, is cut on the saw belt
  (`BoilerLevel.cut`), stamped by a press stroke (`BoilerLevel.press`: lump/halved to brick, orb to tin) and swallowed
  by the hatch. `MachineBlock`'s press comes down on a belt (and the goods on it) when there is no die under it; its
  ram models' posts now reach down a block.
- Belt texture is animated (`line_belt.png` + mcmeta); the preview tool draws an animation's first frame, and treats
  PROCESS/PRODUCT as protruding. Assets: `gen_backrooms_levels.py rf164_assets`. The old free-standing stations are
  gone from the Boiler Rooms (the machine parts stay for the press and flywheel).
- Previews: /mnt/project-files/backrooms/v9/. Not run in game.

## rf165: hotel nightstands and guest room doors

Jams (with a screenshot): the lamp on the bedside table floats above it; more model work on the nightstands and doors
for the guest rooms.
- **Nightstand** (`hotel_nightstand`): turned feet, plinth, two-drawer carcase with brass knobs, moulded top at 12 px.
  The fringed lamp's models stand 4 px down into their block so the base sits on that top; `TableLampBlock` takes a
  sink (the hotel lamp's outline moves down with it; the library's reading lamp is unchanged).
- **Guest room doors**: the doorway at the end of a room's entrance wall (`HotelLevel.solid` code 4, now with the
  room's side in bits 3 up) holds a `GuestDoorBlock` (`hotel_room_door`, a vanilla `DoorBlock`, oak sounds, opens by
  hand; Tile kind 75 `ROOM_DOOR`, `Tile.roomDoor`, open for the walk tests). Walnut, raised panels, a lever handle both
  sides, a brass plate showing one of four room numbers (217, 408, 113, 000: `NUMBER`), a spyhole. Facing out of the
  room, hinged against the room's side wall; 30% stand open, a quarter of the shut ones have a do-not-disturb card
  (`TAG`). The blockstate's turns are worked out in `gen_backrooms_levels.rf165_assets` from DoorBlock's own shapes.
- The preview tool draws the room door and lets the lamp protrude (but not into a solid block below, so the lamp's
  base doesn't show there). Previews: /mnt/project-files/backrooms/v10/. Not run in game.

## rf166: the indoor sky's wall stands far off, rising from a sea of fog

Jams on rf163: the outer wall didn't feel far enough away, so the scale felt off; have it rise from a fog that
covers the bottom two thirds of the horizon. Preview approved first (/mnt/project-files/indoor-sky/v2/).
- `IndoorSky`: wall radius 3600 -> 15000, crown 1500 -> 5200, rim 260 -> 2400. The vault's pattern (oculus, ring
  step, rib and beam widths, lamps, glow, bloom) scales with `S` = WALL/3600; the wall's storeys, buttresses and
  windows with `WS` = S/2, so it has more, larger floors. `K` 0.02 -> 0.004 to stay inside the far plane. Haze length
  follows the wall (WALL/1.6 at night to WALL/1.25 by day).
- `bank`: a cylinder of fog just inside the wall, drawn unhazed in the haze's colour (`Light.bank`, a little brighter,
  faintly lit at night): solid to half of `BANK` (two thirds of the rim), smoothstepped to nothing at `BANK`, whose top
  billows +-15% along the horizon (`billow`, seamless `loopNoise`).
- The wall is darker (in its own shadow), lit windows are sparser and only built above the fog, and a lit cornice
  under the rim marks the wall's crown.
- Not playtested; compile-checked only.

## rf167: the Spatial Core screen in walnut and brass

Jams: bring the K Spatial Core screen up to the quality and design language of the J character sheet.
- `CoreScreen` now draws with `core/ui/ForgeFrame` like `CharacterScreen`: framed walnut window, title between two
  rules, brass headings with rules ("Altar", "Offerings"), a brass column divider, a rule over the inventory.
- Slots are sunk into the wood (coloured rim, dark well, lit lip): brass for core slots (selected gold with a halo,
  toggled cyan), ember for offerings, teal with brass corner brackets for trinkets, dark for the inventory. The altar
  sits in a studded brass setting and glows in its relic's colour.
- The core is drawn like an astrolabe: a brass track under the slots, dotted spokes, inner ring, warm orb.
- Trinkets moved from a row under the ring into the ring's four corners (amulet top left, charm top right, rings
  below; `CoreMenu.trinketPos`); an empty trinket slot's tooltip names what it takes.
- The vanilla Sacrifice and Character buttons are now brass plates (same as the sheet's Spatial Core button) on one
  line under the two columns; the Character button no longer floats above the window. Unused-offerings tooltip kept.
- The level bar is a `ForgeFrame.bar` in the relic's colour; the line under it turns gold while offerings are queued.
- `CoreMenu`: 240 x 238 (was 230 x 226), slot positions moved to match. New lang: `core.offerings`,
  `core.trinket_slot`; `core.place` shortened to fit two lines.
- Offline preview: `tools/ui_preview/CorePreview.java` (before and after); stills in /mnt/project-files/spatial-core-ui/.
  Not playtested; compile-checked only.

## rf168: the Blight, step 1 (blighted creatures and the lattice)

Design (Jams, 2026-10-09; all 16 questions answered): project files `blight/blight-design.md` (hives, mangling, strain),
`blight/blight-dungeons-design.md` (Holds, Sovereigns, the Ledger), `blight/blight-visual-identity.md` (the look: comb,
chitin, one hive light per Hive; never eyes, mouths, teeth, hands, faces or flesh, which are the Facsimile's).
- **Calamity rename:** the Mythic calamity M7 shows as **Encroachment** now (lang only); its id stays `blight`, so
  rolled relics and `rank/Blight`, `BlightCalamity`, `BlightFx` are unchanged.
- **Core** `core/blight` (`BlightTest`, 5): `Strain` (stage, health x(1+S/20), damage x(1+S/40), armour, mutation
  count; no ceiling, gentler past 100), `Mutation` (8, rolled from the creature's seed, more strain only adds),
  `Aspect` (15, from dimension, height, water; the hive colour), `Rot` (jittered-grid Voronoi over the creature's own
  skin: cells harden to chitin, light runs along the edges of hardened plates; `beat` = a Hive's shared pulse).
- **Server** `blight/Blight`: state in the creature's persistent data (`relicforge_blight`), numbers as permanent
  attribute modifiers (max health, attack damage, armour). `infect` convulses for 100 ticks then turns. Tag
  `relicforge:blight_immune` (dragon, wither, warden, elder guardian, Mutant Facsimile); only `Mob`s that can change
  dimension. `BlightPacket` on change and start tracking (protocol 45).
- **Client** `client/blight`: `BlightLayer` on every `LivingEntityRenderer` redraws the creature's own model with its
  rotted skin, then emissive (`RenderType.eyes`) seams in the hive colour on the Hive's beat (infected ones gutter out
  of step). `BlightTextures` makes one rot per skin and stage from the resource; skins that aren't resources get none.
- **Debug:** `/relicforge blight [strain] [aspect]`, `blight infect [strain]`, `blight area <radius> [strain]` (see a
  herd pulse in unison), `blight clear`.
- **Not yet:** distortion, Blight growths (`tools/gen_blight.py`), hostility, Hives, mutations' behaviour. Preview
  of this step's real `Rot` output: project files `blight/step1_lattice.png`.
- **Check in game:** the rot layer over villagers (it covers profession clothing), baby animals, horses with markings,
  modded mobs; seam glow with shader packs; z-fighting on any model that draws its own skin twice.

## rf169: the Blight, step 2 (mangling and growths)

Any model's own parts are moved and grown on, from its part tree; nothing is replaced. Blighted (strain 2+) adults only;
infected creatures and babies keep their shape.
- **Core** `core/blight` (`BlightMangleTest`, 6): `Anatomy` reads a part tree (pivots, rotations, boxes) and finds the
  body (by name, else the biggest box with most parts joined to it), head (name, else shape), limbs (leg/arm names,
  else long thin parts off the body; tails, wings, ears, horns, jaws, hats excluded) and twins (hat over head, sleeve
  over arm, which move with them). `Mangle.plan(anatomy, seed, stage, mutations)` is deterministic: comb on the back
  (always), resin nodules (RESIN), crown (CROWN), core (CORE), buds (BUDDING: small copies of its own head off the
  shoulder), detached limbs (REACH 1, deep +2: shortened to 68-76% and floated off the joint, bobbing), lifted head
  (deep, 65%: hovers over a lit core at the neck, tilted), tethers up toward the Hive (1, or 3 with TETHER).
- **Client** `client/blight`: `ModelAnatomy` reads any `EntityModel` (hierarchical root, else its ModelPart fields;
  ModelPart children/cubes by reflection, by type, so it works unmapped), cached per model. `BlightMangler` hides
  every part (`skipDraw`) in `RenderLivingEvent.Pre` (LOWEST) when the plan moves parts and restores every part in
  `Post`; a model hidden by a lost Post is fixed on its next Pre. `BlightLayer` is now inserted **first** in each
  renderer's layer list (reflection; falls back to last) so it moves the parts, draws the skin, and every later layer
  (held items, armour, eyes) follows the moved parts. `BlightDraw`: growths as chitin cubes and lit `eyes` cubes,
  threads across gaps, buds drawn with skin + rot + seams.
- **Preview** (offline, the real plan on vanilla-shaped cow and zombie fixtures): project files `blight/step2_mangle.png`.
- **Check in game:** models whose `setupAnim` changes `skipDraw` or `visible` (the restore keeps the values from Pre);
  renderers drawing with translucent types (the skin redraw is cutout); held items and armour following detached arms;
  modded models with odd part trees (the anatomy needs a body, else no mangling); multipart/GeckoLib mobs (no
  `ModelPart` tree, so lattice only if a skin exists, no mangling); performance with `blight area` on a big herd.
- **Next (step 3):** mutations' behaviour, hostility for passive mobs, hive-mind alerts.

## rf170: the dome pretends to be the sky (sky screens)

Jams: the overworld felt very Silent Hill under the dome; have the dome pretend to be sky but get it wrong enough
that you can tell it's fake. From the previews (/mnt/project-files/indoor-sky/v3/): the top-right's obviousness, the
sunset's stepped sun, plus the refresh line, screen repair and test-pattern/bare-structure glitch.
- `client/sky/SkyScreens`: the dome is tiled with screens (a ring every 250*S, 96 round). Their picture is a
  1024x160 `DynamicTexture` over (angle, radius), nearest-filtered so the sun and moon step at the edges, repainted
  every 20-60 ticks as the hour moves (`paint`): gradient by elevation (`Palette`, day/dusk/night zenith and horizon,
  banded to 9 levels at dusk, a pink belt, rain greys it), vanilla's sun with glow, a flat moon, stars on a lattice at
  three brightnesses. Each screen gets its own calibration tint; faint seams; clouds are a second tiling 256 texture in
  planar coords (tile 1400*S, drifting), slipped on ~2.5% of screens; ~0.25% screens dead, ~0.35% stuck on the other
  hour. Above the fog the wall is screens in the horizon's colour with a ledge under the rim.
- `Events`: a refresh line sweeping crown to rim (~every 3 min), a screen in front of you dying and repairing itself
  (black, static, colour bars, wiped back; ~every 2 min), and the glitch (~once per 1.5 days, beacon-off sound):
  flicker, test pattern on every screen, the bare rf163/rf166 vault for 1.5 s, flicker, back. `/skyscreen
  glitch|repair|refresh` (client command) triggers them.
- `IndoorSky.draw` draws the screens unless the glitch is showing the bare vault. The land's fog now takes the
  screens' horizon (60%) instead of the grey haze, so vanilla's colourful light reads again.
- Not playtested; compile-checked only. The texture repaint is CPU (~164k texels) at most every 20 ticks.

## rf171: sky screens drift in and out of sync; CRT roll; the picture actually shows

Jams on rf170 (screenshots): no permanently dead or wrong screens, they should slip in and out of sync over time; the
refresh line should look like a CRT; the night was too bright with no stars or moon, the day had no sun; clouds didn't
move as they should.
- The picture never painted: `paint`'s "painted recently" test overflowed on its `Long.MIN_VALUE` start, so the
  texture stayed blank and the fog colour showed through the screens. Now a `drawn` flag; sun, moon, stars and the
  gradient come back with it. Night colours darker (zenith 0x02040C, horizon 0x0B1124).
- `SkyScreens.drift`: every screen runs its own 80-200 s cycle; in each spell ~0.4% go dark, ~0.8% show another
  hour (`Palette.at`, 0.15-0.5 days off either way, their clouds shifted to match), ~1% slip their clouds; they
  flicker for 24 ticks going out and coming back. Replaces the fixed `broken` screens.
- Refresh line is a CRT roll (`drawRefresh`/`stripe`): a dark scanlined roll bar crossing the dome straight, in a random
  direction, led by a bright edge with cyan and red fringes and a faint phosphor glow, 90 ticks.
- Clouds drift at `CLOUD_SPEED` 6 units a tick (was 0.5, invisible kilometres up).
- Not playtested; compile-checked only.

## rf172: hotel lobbies, atriums, lounges, dumbwaiters, better worn carpet

Jams (with a screenshot of the worn carpet): carry on with the hotel; dumbwaiters, lobby spaces and atriums; make the
worn spot on the carpet look better.
- **Atriums**: about a third of hotel regions (`ATRIUMS`) turn the ballroom span into an atrium, a 3x3-cell span through
  every storey: galleries with rails round a void, a laylight at the top (`HOTEL_CEILING` variant 3, light 14), a cross
  of five chandeliers hung on chains through the void (`CHANDELIER` with `Tile.HUNG`, block `hung_chandelier`, no
  ceiling cube, bigger, no collision).
- **Lobby** on the atrium's ground floor: marble floor (`HOTEL_CARPET` 8) with rugs, a reception desk across the north
  side with a bell (`HotelFixtureBlock`: rings, and now and then a bell answers from somewhere else a few seconds
  later), pigeonholes of keys behind it, a queue of brass stanchions, palms, settees, armchairs, a luggage cart.
- **Lounges**: 40% of storeys (`LOUNGES`) get a single-storey 2x2-cell lounge clear of the hall and stairs: fireplace
  with armchairs, a settee, corner palms, a writing desk.
- Nothing furnishes a lobby or lounge cell beside a doorway, archway or door (`byDoor`), so rooms opening onto them stay
  reachable (the walk test caught one blocked guest room).
- **Dumbwaiters**: 6% of full walls facing a corridor (`DUMBWAITERS`) have a brass-framed hatch at chest height; use it
  to slide it open or shut (a tray inside), and now and then one slides by itself.
- **Worn carpet** (`HOTEL_CARPET` 1 and new 7): a soft patch fading out before the block edge (so it no longer shows a
  square), crushed matte pile, jute backing only at the very centre, loose gold threads.
- Tile kind 76 `HOTEL_FIXTURE` (`LOBBY_` parts); assets in `gen_backrooms_levels.rf172_assets` (run the whole generator
  after touching the rf156 section). Previews: /mnt/project-files/backrooms/v11/. Not run in game.

## rf173: sky-screen clouds slowed

Jams: slow the clouds to 4x their rf170 speed. `SkyScreens.CLOUD_SPEED` 6 -> 2 world units a tick.

## rf174: sky screens stop costing frames

Jams: the screens pull a lot of framerate, with regular dips.
- The regular dips were the picture repaint: all 164k texels (an acos, two exps and the star lattice each) in one
  frame every 1-3 s. Now a `PaintJob` paints `ROWS_PER_FRAME` (12) rows a frame and uploads when done (~14 frames per
  repaint); sun and moon glow maths are skipped where they are negligible. Only the very first paint runs whole.
- The parts that never change shape (the picture's 1440 screens, the seams, the wall screens, the fog bank) are
  baked once into static `VertexBuffer`s round the dome's floor and drawn with a pose translated by the camera's
  height; the wall and fog are baked white and tinted with `setShaderColor` (the horizon). Only the clouds and the
  out-of-sync screens/events are built per frame, without per-vertex allocations.
- Not playtested; compile-checked only.

## rf175: the Blight walks to its Hive; blighted Facsimiles; Hollowed and stilts

Survey and Jams's answers (2026-10-09, all five recommended): project files `blight/blight-ik-facsimile-survey.md`.
Preview (offline, real plans and the real rig): `blight/step3_ik_hollowed.png`.
- **Shared ground:** `entity/LevelGround` is the Facsimile's old `terrain` (ground under a spot, casts, inside), used by
  Facsimiles and the Blight's rigs.
- **Lockstep:** `LimbRig` has a `hive` gait: steps only on the Hive's counts (`Rot.count`, ten to a beat, groups taking
  turns, set with `rig.beat(group)` before each tick), 2-tick snapped steps lifted high. A blighted Facsimile's own rig
  switches to it (`Blight.clientHive`, filled in by `ClientBlight`).
- **Legs on strings:** `core/blight/Puppet` makes `BodyLimbs.Limb`s for detached legs that reach the ground (and for
  stilts); `client/blight/BlightRig` ticks a `LimbRig` per creature as it's drawn and turns world points into model
  space (`ToModel`: Pre's pose inverse times the layer's). `BlightMangler.hang` puts a detached leg's far end on its
  foothold, pointing back at its joint, the gap (at least 1.5 px) opening as the body walks on.
- **Facsimiles:** `core/blight/FacsimileBlight` (`BlightFacsimileTest`, 2): an Anatomy from the bones (root = half a turn
  about Z so the generic planner reads them), comb/crown/core/tethers from `Mangle`, chitin plates with a lit slit
  over every face showing a feature (half when blighted, all when deep), growth bones hidden and replaced by spines
  (deep), neck links and a biped's free arms split off with their subtrees (deep). Hooked at the end of
  `FacsimileModel.setupAnim` (`client/blight/BlightFacsimile`); `FacsimileModel.bodySpace` is the body-space transform
  the layer draws growths in.
- **Hollowed:** `Strain.HOLLOWED` (stage 4) from strain 60; rot stage 4. `Mangle.hollowed`: drawn 1.25x (top-level
  part scales), limbs and head float out flat round the body (`Explode`), body a husk at 50-60% in a chitin cage with a
  core (`Hollow`: drawn with `ModelPart.Cube.compile`), 3-6 head copies turning in a ring over it (`Ring`), buds on both
  cheeks, 3-5 tethers. Facsimiles at Hollowed keep their own body (deep look plus the hollowed comb).
- **Stilts:** `Mangle.Stilt` 3/4/6/8 chitin legs of 2-4 segments, radial or mirrored, body raised by half its old legs
  (max 10 px); `Puppet` feet planted by the rig, bent by `LimbIK.solve` each frame from a rest chain bowed toward the
  knees (no flicker), drawn as tapering chitin bars with lit joints.
- **Tests:** `BlightPuppetTest` (7): cow feet, arms aren't feet, counts shared and alternating, hive gait steps only on
  counts and keeps up, Hollowed from 60, hollowed cow plan and stilts reach, stilts bend to footholds.
- **Check in game:** marionette legs on cows/pigs/sheep while walking; stilts on big or scaled mobs (the rig's scale is
  measured from the frame); hitbox vs. raised body; Hollowed creatures' armour/held items (part scale isn't copied to
  armour models); blighted Facsimiles' plates on borrowed faces; frame rate with `/relicforge blight area 8 70`.

## rf176: the Pool Rooms get halls, diving boards and bigger rooms

Jams: give the Pool Rooms the treatment the other levels got: larger rooms, strange structures, diving boards.
- **Halls** (`PoolLevel.HALLS`, half the regions): a span of 3-4 by 3-4 cells through all three storeys. Storey 0 is the
  undercroft, a tiled room walked round a tank: the hall pool's deep end (9 deep) sinks through it, with portholes
  (`POOL_PORTHOLE`, translucent) to look into the water and lamps (`POOL_LAMP`) lighting it from the tank walls; the
  shallow end hangs over the undercroft as its ceiling. Storey 1 is the pool: lane ropes, lane stripes on the bottom,
  ladders at the end of the deep end, a tiled diving tower with stairs and a board over the deep end, springboards off
  both side decks, empty lifeguard chairs, loungers along the south deck, enamel lamps hung on chains over the water.
  Storey 2 is a glass-railed gallery round the walls with a high board out over the deep end, skylit ceiling.
  Geometry in `basin()`, `deepTo()`, `highBoard()`, `pendant()`, `ladder()`.
- **Bigger rooms**: 2-3 cells each way, more of them in open moods. Many become **lidos** (one pool for the whole
  room, pillars standing in it); a lido may have an island with an empty lifeguard chair, a tiled archway standing in
  the water, a stair climbing out of the water into the ceiling, or a springboard; loungers along the south side.
  Cell pools now and then get a short springboard too. Nothing is put in front of a door or arch (`byDoor`).
- **Springboard tips** (`PoolFixtureBlock`) throw you back up with the whole fall plus a little (capped), so repeated
  jumps go higher, and take the fall damage away. Lifeguard chairs now and then whistle.
- **Fix**: the bottom storey sat on y 0, so its pools were open to the void below; `PoolLevel` overrides `base()` and
  `floorOf()` to stand everything a block up (y 0 is filler).
- Tile kind 77 `POOL_FIXTURE` (`POOL_` parts); assets in `gen_backrooms_levels.rf176_assets`. Previews:
  /mnt/project-files/backrooms/v12/. Not run in game.

## rf177: blighted Facsimiles warped geometrically (fractal shards, fans, crowns)

Jams: the rf175 Facsimile warp "just looks like a sloppy retexture". Now the Blight rebuilds the body's geometry.
- `core/blight/FacsimileBlight`: `plan(body, seed, stage)` marks shattered bones (ARM/LEG from Blighted, NECK/TORSO
  from Deep) as hidden; `warp(body, frames, time)` returns `Extra(frame, cube, stretch, salt)` boxes drawn in their
  place. Long cubes become 2 to 5 slabs twisted alternately about the long axis and spread by a gap (0.8/1.8/3.0 px,
  twist 12/30/45 degrees by stage); bulky cubes become octant cells pushed out and turned, recursing (depth 1 at Deep,
  2 at Hollowed). Feature materials and faces turn `dark` (no faces on the Blight).
- Copies (Deep+): chain-0 limbs off the torso fan out in shrinking copies (0.72 per step; free biped arms 2, else 1,
  one more at Hollowed); the head gets a crown of 4 copies (6 at Hollowed, each with 3 smaller copies) turning at
  1.2 degrees a tick. Necks and biped arms still split as in rf175, shattered or not.
- `client/blight/BlightFacsimile.extras(e)`; `FacsimileModel.draw` draws the extras after the bones (not when borrowed
  or under camo), so the rot and seam passes cover them too.
- Test: `BlightFacsimileTest.theBlightTakesTheBodyApartAndNeverShowsAFace`. Preview: project files
  `blight/step3b_facsimile_warp.png`. Not playtested; watch frame cost on big centipedes at Hollowed (cells recurse).


## rf178: the Pool Rooms' ambience, calm and sad

Jams: the Pool Rooms' ambience should be more melancholic and calm; the washing sound wasn't great.
- `pool_hum` (`gen_backrooms_sounds.pool_hum`, `python3 tools/gen_backrooms_sounds.py pool`) is now a 32 s loop: a soft
  organ-like pad drifting between D minor nine and B flat major seven, a slow swell of still water under it, and now
  and then a high note like a drop falling into a pool, all through a long, soft tiled reverb. The old 900 Hz lapping
  noise (the "wash") is gone. The far-off drip and splash stay. A copy: /mnt/project-files/backrooms/v12/pool_ambience.ogg.
  Not heard in game.

## rf179: the Blight, step 3: hunting, mutations, the Hive's alert, spread by wounds

Step 3 of project files `blight/blight-design.md`. Numbers in `core/blight/Behaviour` (`BlightBehaviourTest`, 4).
- **Hostility shim** (`blight/BlightGoals`): every blighted mob (not Facsimiles, which keep their own combat) gets
  `Hunt` (nearest player, else nearest creature not of its Hive; other Hives are prey, so Hives fight). Mobs that
  aren't `Enemy` and have no `MeleeAttackGoal` also get `Strike` (chase and hit; `baseMelee` = 2 x the Blight's damage
  scaling when they have no attack-damage attribute). Brain mobs get `ATTACK_TARGET` set (`BlightBehaviour.shimBrain`).
  Blighted mobs can't target their own Hive, infected kin included.
- **Mutations** (`blight/BlightBehaviour`): CROWN finds lost prey again within 12 to 32 blocks, through walls; COMB +4
  armour and regrows health from lit cells (3 to 8; each hit of 2+ breaks one for good, in persistent data);
  RESIN spit at 3 to 16 blocks (slow, burn); REACH strikes at up to 4.5 to 7 blocks; CORE takes x1.25 damage and fires
  a light pulse within 10; TETHER yanks prey in within 10 and carries alerts 16 blocks farther, instantly; BLOOM cuts
  frontal damage to 40% except just after it strikes; BUDDING drops a bud at half health (once) and 2 to 4 on death
  (babies where the type has them, half strain, never bud, drop nothing). Effects are dust-particle lines in the hive
  colour; no new entities.
- **The Hive's alert** (`blight/HiveMind`): a blighted mob targeting a player, or hit by one, alerts every mob of its
  Hive within 24 blocks. Each flares after a ripple delay (1.5 ticks a block), stands frozen for one beat (40 ticks;
  target cleared, navigation stopped), then is sent at the player. Once per Hive and player every 200 ticks.
  `BlightAlertPacket` (protocol 46) makes the client flash then glare (`ClientBlight.alerted`, `BlightLayer.glow`).
- **Spread**: a melee wound from a blighted mob infects 20% of the time at 3/4 strain (same aspect), game rule
  `relicforgeBlightSpread` (on). With no Hives yet, nothing stops a spread but killing; turn the rule off to test calmly.
- Not playtested. Next: step 4 (Hives: Heart, territory, cocooned victims, collapse), which also gives "a Hive" its
  real meaning (now it's every blighted mob of one aspect in one dimension).

## rf180: pool loungers two blocks long, reclined

Jams (with a photo of a strap lounger): rework the pool lounger to be two blocks long and reclined like the photo.
- New block `pool_lounger` (a `BackroomsFurnitureBlock`, Tile kind 78 `LOUNGER`, parts `LOUNGER_FOOT`/`LOUNGER_HEAD`,
  facing the way the feet point): a white tubular frame, vinyl straps across (a few blue), arms, the back reclined in
  eight climbing straps with a prop behind. Models `lounger_foot`/`lounger_head` in `gen_backrooms_levels.rf180_assets`.
- Halls put them along the south deck (foot then head, the head toward the wall); lidos along their south side (head
  against the wall, skipped where the head would block a door). The old one-block lounger part of `pool_fixture` now
  shows the foot model and isn't placed. Previews: /mnt/project-files/backrooms/v12/lounger_side.png, loungers2.png.

## rf181: boiler plant belts run from the start; workshop noise stays on its floor

Jams: goods on the Boiler Rooms' conveyor belts don't move, and the workshops' noise carries too far; it should only be
heard on the same floor, with just steam hissing in the pipes from above or below.
- Goods, chutes and press rams only started on a random tick (about a minute on average, and goods queue behind
  unstarted ones), because worldgen writes blocks straight into sections where `onPlace` never runs.
  `BackroomsChunkGenerator.fillFromNoise` now schedules a tick in the proto chunk for each of them (`runs`), so a plant
  is moving as soon as its chunk loads. Chutes and press rams also start from `onPlace` (shifts redraw with `setBlock`).
- New `PlantSound`: every sound `MachineBlock`, `ProcessingBlock` and `ProductBlock` make goes through it. Server sounds
  are sent only to players on the same floor (`floorDiv(y, BoilerLevel.STOREY)`); a player one floor up or down gets,
  one time in four, a quiet low `FIRE_EXTINGUISH` hiss instead. Client running noise (animateTick) checks the local
  player's floor the same way (`ClientHooks.localPlayer` via DistExecutor), with a rarer hiss through the slab.
- Not playtested.

## rf182: the Blight, step 4: Hives

Step 4 of project files `blight/blight-design.md`. Numbers in `core/blight/HiveGrowth` (`BlightHiveTest`, 5).
- **The Blight never fights itself** (Jams: Hive members were killing each other instead of growing the Hive). Anything
  carrying the Blight, infected or blighted, of any Hive, can't target anything else that carries it
  (`HiveMind.kin`, `BlightBehaviour.onChangeTarget`); blows between them are cancelled (`onAttack`, so no grudge
  starts); a brain's `ATTACK_TARGET`/`ANGRY_AT` or a neutral mob's anger at kin is dropped (`forgive`). The likely
  cause in rf179: the loose hive id was per aspect, and aspect changes with height and water, so one herd could split
  into two Hives that hunted each other. The loose Blight is now one Hive per dimension. Hive wars are gone for now.
- **Blocks** (`blight/block`, textures and models from `tools/gen_blight_blocks.py`): `blight_heart` (hardness 30,
  light 12), `blight_chitin`, `blight_comb`, `blight_vein` (a `MultifaceBlock`, grows into air, drops nothing),
  `blight_cocoon` (block entity: victim type, Hive, hatch time). Each has an `aspect` property (0 to 14); its lit
  overlay (tint 0) takes the Hive's colour (`ClientRegistration.registerBlockColors`). Flakes drift up off them.
- **`blight/Hives`** (SavedData per level, `relicforge_blight_hives`): Hive = id, Heart, aspect, start strain, born,
  food, veins (oldest first), cocoons. Every 40 ticks for a loaded Heart: veins creep out (front widens with their
  count, up to the territory radius 24 + food, max 96, 32 up and down); creatures that linger 600 ticks inside catch
  the Blight into this Hive; its blighted grow with its strain (`Blight.restrain`), walk back when outside with no
  target, weaken and take 1 damage per 2 s past radius + 16, and get Strength I and Resistance I near the Heart.
- **Victims**: a creature killed by one of the Hive's blighted inside its territory drops nothing; a cocoon grows where
  it fell, feeds the Hive (1, or 3 if over 20 max health) and hatches it blighted after 1200 ticks if the Hive lives.
- **Spread**: food 20+ and a day old, a Hive seeds another 128 to 224 blocks off (costs 15). **Seeding**: once the
  world is unlocked (a Mutant Facsimile killed, or a player at level 20; kept on the overworld's list), every 1200
  ticks each player has a 1 in 40 chance of a Hive 48 to 96 blocks away, at least 12 under the surface. Never within
  512 of overworld spawn, 80 of another Hive, past `relicforgeBlightMaxHives` (3) within 512, near any block entity
  (a crude "someone built here"), in unloaded ground or on Peaceful. Game rule `relicforgeBlightHives` stops both.
- **Strain** starts from nearby players (`HiveGrowth.level` adds Paragon levels past 60 at 40,000 XP each; the highest
  nudged toward the average; 1.5 strain per level past 20), plus 2 a day and 1 per 4 food.
- **The Heart**: hitting it alerts the Hive; breaking it (or anything removing it) collapses the Hive: infected kin
  are cleansed, blighted below strain 30 die, deeper ones burn out back to normal (on fire, Weakness II), cocoons go,
  veins recede newest first (6 a tick), nearby Hives lose 5 start strain, the breaker gets 300 + 20 x strain
  Assimilation XP and vanilla XP. Relic loot and ichor are step 5.
- `Blight.hiveOf` now gives the Hive whose territory a creature stands in; `infect`/`blight` take a hive id (wounds and
  buds keep the parent's). Commands: `/relicforge blight hive [strain]` (grows one 5 blocks ahead, no rules),
  `/relicforge blight hives`, `/relicforge blight feed <n>`. Preview: project files `blight/step4_hive.png`.
- Not playtested. Not done from the design: carriers walking out to seed (it seeds directly), victims dragged to the
  Heart (cocooned where they fall), player death bait, sickly light/fog/sound in territory, Heart defences. Next:
  step 5 (rewards: ichor, relic drops by strain, XP; then Amalgams and the Hive Lord).

## rf183: the Mall, polished into a whole place

Jams: put some love into the Mall; review its texturing and overall design so it feels like a fully fledged, polished
dimension. Before/after renders: /mnt/project-files/backrooms/mall-polish/ (`compare_*.png`). Not run in game.
- **Textures** (`gen_backrooms_levels.py`, mall section; `python3 tools/gen_backrooms_levels.py mall` writes the Mall's
  whole set): cream terrazzo floors with brass divider strips and a slate terrazzo for bands and checkers; a carpet
  with a 90s confetti for shops; narrow oak strips; plaster over a granite skirting (`MALL_WALL` 8) on every plain
  wall and post; a ceiling of its own (`MALL_WALL` 9, `Tile.MALL_CEILING`); recessed troffers with prismatic lenses;
  bronze mullions; planters clad in terrazzo; fascias in satin colours with chrome trim (no more fake letter blocks).
- **Shop windows you see into** (`ShopWindowBlock`, translucent, panes skip the faces between them): clear glass with
  dust settling to the bottom, a faded poster, whitewashed (45% of fronts in closed moods or on CLOSED shops), cracked.
- **Signs** (`Tile.MALL_SIGN` 80, blocks `mall_sign` / `mall_sign_lit` light 9): every open front has a two-block sign
  in neon tube letters, readable from both sides, saying what is behind it: STYLE (clothes), GAMES (arcade), DINER,
  COPIES (the mannequin crowds), CLOSED (empty). Lit by mood (half in LIT, a quarter DIM, 5% CLOSED; arcades +40%).
  `Tile.mallSign(facing, word, end, lit)`; end 0 is the wall's low x/z. Test: `mallSignsComeInPairs`.
- **Grilles** have a bottom rail with a lock and a housing at the top (`SHUTTER` variants 1, 2).
- **Furniture** (`Tile.MALL_DECOR` 79, `MallDecorBlock`): concourse islands (60% of cells with two ways or more: bin,
  bench, planter or plastic palm, bench, bin, two clear of the end walls); directories at big crossings that aren't
  food courts (half), benches facing away round them, the map's three "you are here" dots; wet-floor signs (8%);
  plastic palms. Palm fronds, banners and wet-floor signs have no collision (`Tile.open`).
- **Skylights** (`DECOR_SKYLIGHT`, light 15): an atrium's whole roof over the drop; a two-wide strip down the top storey's
  concourses (not CLOSED). Banners hang down the middle of an atrium's top storey. Gallery undersides got lamps.
- **Atrium**: fountain six by six, water round an island with a palm, benches facing it from four sides, palms at two
  corners; galleries cream with a slate band along the drop (the slab edges no longer show checker).
- **Escalators** (`STEEL_STAIR | Tile.ESCALATOR`, `EscalatorBlock` with `far`): grooved treads with yellow edges on a steel
  truss, a glass balustrade and black handrail on each lane's outside (stepped, block by block).
- Preview: glass now tints instead of hiding (translucent models' part-clear pixels), escalator rails drawn.
- **Check in game**: shop window glass sorting against counters and rails; the sign faces reading the right way from
  both sides (end 0 the low x/z); whether lit signs want more light; the palm crowns' look; the escalator rails.

## rf184: blighted Facsimiles drawn cheaper (Jams: lag looking at them)

Measured offline over 60 bodies: a Hollowed Facsimile added up to 1,228 boxes (532 on average), each drawn three
times a frame (skin, rot, seams), with two JOML matrices made per box per pass.
- `FacsimileBlight.warp(body, frames, time, detail)`: copies carry a rank (crown heads 0, a limb's first copy 1, later
  fan copies 2, copies of copies 3) and are sorted by it; `DETAIL_NEAR` (camera within 12 blocks) draws all,
  `DETAIL_MID` (to 28) drops rank 3 and cells within cells, `DETAIL_FAR` keeps only the crown, slabs at most 3 and
  no cells. Copies stop at `budget(stage)` boxes (140/280/420); the body's own shards are never cut (that would be a
  hole). Copied cubes under a pixel across are skipped; darkened cubes are cached per plan.
- `FacsimileModel.draw` reuses scratch matrices and converts a frame once for all cubes that share it.
- Result: Hollowed max 420 up close (277 average), about 150 average far off; the close-up look is unchanged.

## rf185: the Blight, step 5 (rewards)

Numbers in `core/blight/BlightLoot` (`BlightLootTest`, 2; `ArtifactTest.theBlightDropsIchor`).
- **Relics carried** (`blight/BlightRewards.turned`, from `Blight.blight`, once per creature, never buds): chance
  15% + strain/60 (always from 51); 1 relic plus one per 40 strain (max 3), level 1 + strain/20 (max 8); each rank
  rolled by `BlightLoot.rarity`: Common fades out by 60, Rare grows, Fabled from 30, Mythic from 75. Drops through the
  usual bearer drop rules.
- **Kills by a player**: Assimilation XP 15 + 3 x strain; Hive Ichor 1 + strain/25 (+ looting); an artifact
  4% + strain/400 (max 50%), new `ArtifactGenerator.Source.BLIGHT`, whose only material is `blight_ichor`.
- **Hearts**: XP now 300 + 40 x strain (`BlightLoot.heartXp`), and drop a relic and an artifact ranked as strain + 30,
  plus ichor.
- **Hive Ichor** (`blight_ichor`, texture from `tools/gen_blight_blocks.py`): alchemy reagent (spite, potency, resolve;
  psychic; toxicity 5) and artifact material (all categories, tier 4, might and health regen, set **Hivebound**: 2
  might 4 and health regen 0.2; 4 when struck 30% a 4-block lash for half the hit). Both in `DefaultArtifactPool`
  (shipped JSON exported from it).
- Not done from the design: corrupt infusions and a Blight resistance draught (alchemy outcomes), regional strain
  pushback beyond Heart kills. Next: Amalgams and the Hive Lord.


## rf186: the Blight's mutation attacks (real effects instead of particle lines)

Timings in `core/blight/Behaviour` (`BlightBehaviourTest.attacksGiveYouTimeToSeeThemComing`); server in
`blight/BlightBehaviour` (`onTick` starts an attack, `attacks` carries it through), visuals in
`client/blight/BlightStrikes` via `network/BlightStrikePacket` (PROTOCOL 47).
- **RESIN**: a real projectile, `entity/BlightResin` (drawn by `client/blight/BlightResinRenderer`: a tumbling black
  bead split by plates of hive light in a hex cage, a dust trail). Thrown with lead and an arc, so it can be dodged; bursts
  for 1.6 blocks (slow, fire) and never hits the Blight.
- **REACH**: a jointed chitin limb with a lit seam whips out (4 ticks), lands its blow when it arrives (if you're still in
  reach + 1.5), and is drawn back (9 ticks).
- **CORE**: a tell first: the core swells and hex rings close in (22 ticks, it stops and stares). 7 ticks before the shot
  the aim locks and a flickering sight line shows where; then a beam (WorldFx beams plus hex rings running down it),
  clipped by blocks, that hits whatever stands in it. Step aside after the lock and it misses.
- **TETHER**: three threads fly out (3 ticks), hook in, and reel you in for 14 ticks (beads of light run up them); they
  snap early out of sight or past 15 blocks.

## rf188: the Blight, step 5 (Amalgams and the Hive Lord)

Numbers in `core/blight/Amalgam` and `core/blight/HiveLord` (`BlightFormsTest`, 3). Server in `blight/BlightForms`
(form data in persistent tag `relicforge_blight_form`, synced by `network/BlightFormPacket`, PROTOCOL 48) and
`blight/Hives` (Lord upkeep); drawn by `client/blight/BlightAmalgam` and `BlightStrikes` (pulse, blast, tear).
- **Eaten**: each Hive remembers the last 8 kinds it cocooned (`Hive.eaten`, saved). The loose Blight, or a Hive that
  hasn't eaten, uses the kinds of creature nearby (so `/relicforge blight 60` on a mob makes an Amalgam to look at).
- **Amalgams**: a creature turning (or restrained) at strain 30+ wears 1 body, one more per 30 strain (max 3), picked
  from what its Hive ate; +35% max health each. Drawn as dummies of the victim's own type by its own renderer (modded
  victims work), half sunk into its back and flanks, leaning out, writhing, looking about, flinching when hit, darkened,
  with a lent light Blight look (`ClientBlight.lend`) and a chitin collar with lit threads. As health drops past each
  `Amalgam.shedAt` mark the last body tears loose and fights as its own blighted creature (half strain, a bud: pays
  nothing). Kinds that fail to build on the client are skipped (`BROKEN`).
- **Hive Lord**: once a Hive's strain reaches 10 its strongest member near the Heart (not a Facsimile or bud) is crowned,
  or failing that its newest eaten kind grows at the Heart. Strain = Hive + 25 (kept in step as the Hive grows), x3 max
  health, Grown level 1 (1.6x, hidden infinite effect), persistent, an Amalgam with one extra body (max 4), all of
  CORE/REACH/TETHER/RESIN/CROWN, a purple boss bar within 48 blocks, a crown of turning hex rings and spines.
  - Ground pulse: when you're within ~5 blocks the ground lights up in a hex (30 ticks, flickers faster near the end, spines
    rise at the rim), then it slams: 4x strain damage within 6 blocks + its half width, knockback; airborne takes 40%.
    Cooldown 160 ticks, 30 shorter each phase.
  - Phases at 2/3 and 1/3 health: a roar, the Hive is alerted on you, and every cocoon of the Hive hatches now.
  - Leash 18 blocks from the Heart (it turns back unless its prey is near the Heart).
  - **Ward**: while it lives within 45 blocks of its Heart, the Heart (`BlightHeartBlock.WARDED`) can't be mined or blown
    up; hitting it says so. Motes are drawn into a warded Heart.
  - Death: XP 200 + 25 x strain, a relic and an artifact ranked strain + 20, ichor; the Hive grows another after 10
    minutes (a Lord missing 2 minutes while unloaded counts as lost, regrown after 2.5).
  - Debug: `/relicforge blight lord` crowns the mob you look at for the nearest Hive.
- Not done: corrupt infusions and a Blight resistance draught (alchemy), regional strain pushback; the visual-identity
  elites (Chorus, Lattice, Budded, Bloom, Unspooled) belong to Holds (dungeons).

## rf189: the Blight in alchemy (corrupt infusions, Blightward)

Numbers in `core/alchemy/BlightBrews` (`BlightBrewsTest`, 2); in play in `blight/BlightBrewEffects`.
- **Corrupt infusion**: new special aspect `corrupt` (Hive Ichor now corrupt 1.5, spite 1.2, potency 0.6, resolve 0.6).
  At weight 0.75+ the brew is corrupt: one more effect slot (a 5th share, 0.36, added to `Brewing.SHARES`), potency up to
  +36% with the cap raised from 1.25 to 1.6, toxicity x1.5, named "Corrupt Draught of ...", liquid darkened. Its cost is
  a `taint` oddity lasting as long as its longest effect: Hive Taint (effect `hive_taint`): the Blight notices you 1.5x
  as far and hits 1.2x as hard.
- **Blightward** (oddity `blightward`; effect `blightward`, amplifier = brew rank): from Hive Comb (blightward 1.6,
  cleanse 0.6, resolve 0.5) or Blight Chitin (0.8, shell 0.8), or a fermented eye turning ichor (corrupt and blightward
  are opposites, so they also clash in the crucible). Takes 25% (Common) to 55% (Mythic) off the Blight's damage, its
  resin no longer slows or burns you, tethers pull half as hard, and the Blight only notices you at 0.4x range (or once
  you hit it). Splashed: a creature still turning is cured; a blighted one is seared for 6 to 40 by rank (half on a Lord).
- Icons in `tools/gen_effect_icons.py` (only the two new PNGs committed; rerunning it rewrites the others slightly).
  Reagents in `tools/gen_reagents.py` (ichor, comb and chitin now in its table, so a rerun keeps them).

## rf190: the Blight's Holds, part 2 step 1 (floors, rooms, Knots, resin seals, the pocket; Hollow aspect)

Plans in `core/blight/HoldPlan` (`BlightHoldTest`, 2); in play in `blight/Holds` (SavedData on the overworld,
`relicforge_blight_holds`). Preview of four planned floors: project files `blight/holds_floors.png`.
- **Digging in**: with the `relicforgeBlightHives` rule on, a Hive with 40+ food that is a day old digs its Hold (checked
  every 10 s in `Hives.tick`). Floors: 1, +1 per 30 strain, up to 5; rooms per floor 6 + floor + strain/40 (max 12).
- **A floor**: chambers grown from recent rooms along hex directions, with loops. The farthest room is the **Knot**
  chamber; the dead end nearest it is the **Ossuary** (budded off if the floor has no dead end); the rest are Nests
  (42%), Larders (20%), Guts (18%), Choirs (20%), at least one Nest. Walls are chitin with comb; a Gut's floor is
  Blight Resin (slow, burns non-kin who aren't warded) and its inbound tunnel is shut by a resin wall to dig through.
- **Floor 1** is carved into the world 18 below the Heart (kept 6 above the world's bottom), with a spiral comb stair
  down a shaft beside the Heart. Only natural blocks (stone, dirt, ores, our chitin...) are touched, block entities
  never, and no wall goes into open air under the sky. **Deeper floors** grow in the pocket at z = -65536, y = 100, x =
  (cell*8 + floor)*512 + 256 (clear of realms, duels and limbo). Floors build 2500 blocks a tick; a floor cut off by a
  restart starts again when a player is in that dimension.
- **Waking**: a room wakes once when a player comes within its radius + 14: Nests fill (3 + strain/30, max 7), Choirs
  2 (their alert reaches 3x as far, `Holds.CHOIR`), the Knot 2 guards at +15 strain, Larder cocoons hatch one by one.
  Kinds: Hollow's underground set (zombie, skeleton, spiders, creeper, witch, husk) plus what the Hive has eaten.
  Strain: the Hold's + 8 per floor. Hold creatures (`Holds.HELD`) are left alone by the Hive's territory leash.
- **Knot** (`blight_knot`, strength 18, pickaxe): hitting it alerts the floor; breaking it opens the Ossuary doors
  (seals of kind DOOR) and the seal down (kind DOWN), and starts growing the next floor. The last Knot breaks the Hold.
  Ossuary chest: a relic and an artifact ranked floor strain + 10 per floor, and ichor (`BlightRewards.cache`).
- **Seals** (`blight_seal`, unbreakable): crouch in an open DOWN or UP pit to travel (40-tick cooldown; if the floor
  isn't grown yet it says so and starts it). Pocket floors' UP seal is at the entry and always open. Logging in on a
  pocket floor keeps you there (`Holds.rescue`, called first in `RealmService.rescue`).
- The Hold collapses with its Hive: seals open and anyone on a pocket floor is sent up to the Heart.
- Debug: `/relicforge blight hold` (digs the nearest Hive's Hold, or describes it), `hold visit <floor>` (grows it if
  needed, then takes you there), `hold cut` (cuts the first uncut Knot).
- Not done: other aspects' room sets and hazards, Sovereigns (step 2), the visual-identity elites in rooms, Ledger quests.

## rf191: crafting minigames polished; the Inscription Table rebuilt (Jams: 1A-5A)

Proposals and Jams's answers in `/mnt/project-files/minigames/minigames-proposals.md`. Logic in core, tested in
`MinigamePolishTest`; PROTOCOL 49. Not playtested.
- **Inscription Table** (`core/workshop/RuneScript`, `client/workshop/InscriptionScreen`; `Rune` is gone): each slot is a
  word of runes (1 Common/Uncommon, 2 Rare/Fabled, 3 Mythic) drawn dot to dot on the Awling hex lattice. Guided runes'
  guides fade once you start; **memory** runes are only glimpsed. How many come from memory scales with
  `complexity` = rarity + extra elements + fusion. Runes you've drawn 3+ times (`relicforge_runes_drawn` in persisted
  NBT, `WorkshopEvents.knownRunes`) glimpse shorter. Speed vs par sets strength; strength sets 1-3 choices. The server
  re-reads every stroke against the script (`WorkshopService.inscribe`).
- **Stakes**: a broken rune flaws Fabled/Mythic work (`WorkState.broken`, `Grading`, still capped at 2 flaws); a rune
  drawn blind (hold B, or any memory rune) that is quick enough **over-inscribes**: the slot re-rolls and keeps the
  best (`ArtifactGenerator.forge` with overs), or +3% potency per over on relic jobs.
- **Weave ring** (`core/workshop/Weave`): each affix has an aspect (Might/Ward/Flow/Rite from its stat); neighbours on
  the ring sing (+8% roll) or clash (-8%). Choice buttons preview the link.
- **Furnace**: white-hot core band (counts extra), flares warned 20 ticks ahead by embers. **Anvil**: heavy (red) marks
  from the third strike want right click / H; three perfect in a row ring (+2% each). **Altar**: rings are coupled
  (`COUPLING` 0.2), each hums a pitch. **Quench**: hiss rising near the line, temper colours. **Seal bench**: press and
  hold the stamp, lift when the ring chimes (`SealGame.SET`).
- **Results cards** (`MinigameScreen.drawCard`, `StageReport`): S-D grade, per-game lines, personal best kept per
  computer in `config/relicforge-bests.properties` (`client/workshop/Bests`).
- **Practice**: sneak-use any workshop or lab station with an empty main hand; a made-up work, nothing spent or sent.


## rf192: the Blight's Sovereigns, part 2 step 2 (Wardens, the Throne, the Colossus, the collapse)

Numbers in `core/blight/Sovereign`, the hall in `core/blight/ThronePlan` (`BlightSovereignTest`, 2). Preview of a
strain-40 Throne (floor, ceiling, section): project files `blight/throne_hall.png`.
- **Style**: Jams (2026-10-09) wants the Blight's structures modelled on the protomolecule (The Expanse); the rf190
  Hold rooms are "a touch too biological" and are to be revisited. The Throne is the first built that way: a hexagonal
  hall, nested hex rings of lit comb in the floor, ribs up the walls lit at intervals, a ceiling stepped up in hex
  terraces with six ribbed arms spiralling in to the centre, six hex pillars wound with lit comb.
- **The Throne** is a Hold's last floor (old Holds get one on load), grown in the pocket at cell slot 7 (x = (cell*8 +
  7)*512 + 256) once the last Knot is cut ("the way down to the Throne is open"). Radius 22 + strain/8 (max 36). You
  arrive at its west edge by an always-open UP seal; the Sovereign is crowned when someone (not in creative) comes in.
- **Sovereign** (`entity/BlightSovereign`, `SovereignPart`, drawn by `client/blight/SovereignRenderer`): its own entity
  wearing a host (a walker from the Hold's kinds; no fliers or swimmers), drawn by the host type's renderer at scale
  (height 8 + strain/8, max 20) with the Blight look lent at strain <= 80, a radial crown of spines and self-similar
  hex rings, a lit heart on its front. Host sounds by name (`entity.<id>.hurt` etc.), the host's loot table, our brain.
  Marked as the Blight's (`Blight.sovereign`) but skipped by `BlightBehaviour` (no goals, attacks or forms).
  - Health 500 x (1 + strain/40) x (1 + 0.5 per extra player in the arena), recounted each phase. Armour 8 + strain/15.
  - Parts: four legs (full damage; 10% of its health on them and it kneels for 4 s, heart dropped to reach), trunk
    (half), heart (double, triple while listening; hitting it while it listens ends the Listening and drops it).
  - Heart nodes: at waking and each phase (2/3, 1/3 health) it roars, grows 2/3/4 Knot blocks in the wall slots, calls
    2 + phase + strain/40 creatures, and while any node stands only 25% of damage gets through (threads of light run
    from the nodes to its heart).
  - Attacks: Stomp (ground marked, lands after 24 ticks, r 3.5), Sweep (120-degree fan of its reach, jump it), from
    phase 2 Earthshaker (rears, three rings out across the hall, jump each), in phase 3 the Listening (12 s of darkness;
    move without crouching and a strike comes up under you after 14 ticks). It breaks its own pillars and ribs when it
    walks into them (never the walls, floor, nodes or seals).
  - Death: XP 1000 + 60 x strain, two relics and two artifacts ranked strain + 40, ichor.
- **Collapse** (15A, `Holds.dethroned`): every seal opens, "Climb out!", and for 90 s the ceilings drop chitin on anyone
  on the Hold's floors; then whoever is still below takes half their health and is sent up to the Heart, and the Heart
  breaks (the Hive and Hold die).
- **Wardens** (`BlightForms.crownWarden`): one of each Knot room's guards, grown 2x (2.5x from strain 60, 3x from 120),
  +15 strain, 4x health, a boss bar, the Lord's ground pulse, keeps within 14 of its Knot, and a Hush every 26 s once
  it has seen you (a 6 s Listening). XP 300 + 30 x strain, a prize ranked strain + 10. `BlightFormPacket` carries it;
  it wears a one-ring crown.
- Set pieces in `blight/BlightSetPieces` (strike, wave, listen); visuals are new `BlightStrikePacket` kinds MARK,
  SPIKE, WAVE, SWEEP (the packet gained a `size`). Protocol 50.
- **Further floors**: every minute a Hold whose Throne isn't grown yet adds floors if its Hive's strain now calls for
  more. A pocket floor whose Knot is cut and that nobody has been on for two days regrows: its old blocks cleared, new
  rooms planned (`Floor.generation` changes the plan's seed), its Knot and seals reset.
- Debug: `/relicforge blight hold throne` (grows and visits the Throne), `hold visit <1-8>`, `/relicforge blight
  sovereign [host] [strain]` (one where you look, no hall or nodes), `/relicforge blight warden` (the mob you look at).
- Not done: other archetypes and aspects, the Hold rooms' protomolecule restyle, multi-Sovereign Holds, the Ledger.

## rf193: bigger Throne, the missing Sovereign, protomolecule Holds and Hives, Hive rune traps, retexture, Hegemon plan

Jams (2026-10-09): scale the Throne up, find why a Throne stood empty, restyle the Hives (structure after The Expanse's
protomolecule), more rune traps, more geometric bizarreness, retexture the Hive blocks, plan Hegemons.

- **Missing Sovereign** (Holds): it only woke for a survival player, so a creative tester never saw one. Now any
  non-spectator within 16 of the Throne's way in crowns it; if the Floor says it has a Sovereign but none is found
  three checks running (killed by command, Peaceful), it re-crowns. BlightSovereign no longer despawns in Peaceful.
  `/relicforge blight hold` describe says "waiting (step in)" while it hasn't woken.
- **Throne** (ThronePlan): radius 40 + strain/4 up to 64; height max(28, Sovereign height x1.8 + 10); pillars 3 wide
  (4 from radius 52) at 0.6r; terraces at height - h/6 and - h/3. Pocket jobs build 7500 blocks a tick.
- **Geometry** (core/blight/Geometry.java, pure): spire (twisted hex prism, lit edges), shard (hanging spire), frame
  (hex ring with budding rings), helix, lattice (sponge, lit core), arch; roll(shape, strain, rng), pick(rng),
  structures(radius) (2 at first, up to 8). Preview: project files blight/blight_shapes.png.
- **Hold rooms** (HoldPlan.cell/roof/inside): hex prisms with a faceted roof (ry over the middle, ~0.6 ry at the
  walls), lit comb up the six corners, wall ribs lit every third block, spokes under the roof, hex rings of comb in
  the floor; tunnels get a lit band every ~6 blocks; shell speckle 1 in 12 (was 1 in 4). Room ry now 4-6, Knot 6.
  Centrepieces (Holds.centrepiece): Nest spire, Choir hanging fractal ring, Larder sponge pillars, Gut hanging
  shards, Knot helix; only into air and never across an aisle from a way in to the middle; the seal down is cleared.
  Mobs wake somewhere open (8 tries). Preview: blight/hold_rooms_geometry.png.
- **Hive chamber** (Hives.chamber): now HoldPlan.cell of a 4x5 hex hall, not a sphere.
- **Territory shapes** (Hives.raise): every 400 ticks a Hive under its structures(radius) count raises a rolled
  shape 6..r out on open ground (or a shard from a cave roof 6+ up); needs four fifths of its blocks in the clear and
  nothing built within 12. Saved as Raised/RaisedBlocks; they recede with the veins when the Hive dies (12 a tick).
- **Rune traps**: blueprints may say `"hive": true` (only Holds cut them; world sites skip them unless they name
  them). Six new: hive_choir_plate, comb_lattice, knot_ward, tunnel_volley, spike_field, undertow_pull.
  RuneTraps.carveIn cuts HoldPlan.traps(index, strain) (2 + index + strain/40, max 10) per floor at
  trapDanger (1 + index + strain/50, max 4), Hive traps 3x as likely. Not in the Throne.
- **Retexture** (tools/gen_blight_blocks.py): all 16 Blight block textures redrawn (plated chitin, deep hex comb,
  spiral heart, crystal Knot, crackled resin, iris seals, angular veins, caged cocoon). Sheet:
  blight/blight_textures_v2.png. The vein's tiling still repeats visibly.
- **Hegemons**: plan only, project files blight/blight-hegemons-design.md, questions 17-25 for Jams.
- Tests: BlightGeometryTest. Not playtested.

## rf194: slime-mould veins that link like redstone on any face; Hegemon answers

Jams (2026-10-09): "Make vein into something more continuous that crawls like slime mold and links together across
blocks like redstone but on any face." Hegemon answers 17D 18B 19C 20B 21A 22A 23A 24A 25A (recorded at the top of
project files blight/blight-hegemons-design.md).

- **Links** (BlightVeinBlock.links/bit): per face held, an arm to each edge where the strand runs on: round an inner
  corner (the block holds that face too), flat onto the next block's same face, or over an outer edge onto the face
  round the corner of its support (the side block must not be solid). 36 bits, face x 6 + edge.
- **Model** (client/blight/VeinModel, wired in ClientRegistration.wrapVeinModels on ModelEvent.ModifyBakingResult):
  wraps every vein state's model; getModelData computes links, getQuads lays a node and the linked arms on each face
  (chitin layer plus a tint-0 lit layer, layers a hair apart so nothing z-fights), cached per (links, faces). The old
  multipart JSON stays for the particle texture only.
- **Textures** (tools/gen_blight_blocks.py): blight_vein_node / blight_vein_arm (+ _glow, 8-frame animations,
  frametime 3: a pulse crawls out from each node on the Heart's beat). Arms leave every edge on pixels 7-8, so
  neighbours meet whichever way their face is turned. blight_vein(_glow) is now the node with four arms (particles).
- **Growth** (Hives.veins/crawl/sprout): new veins grow on from a strand's tip (the newest 12, or any one a quarter of
  the time, so they branch), only to places that stay joined, leaning outward; 1 in 12, or when stuck, a new strand
  sprouts within the front.
- Not playtested: check the arms line up on walls and ceilings and over outer edges, and that the pulse animates.

## rf195: Hegemons, part 3 step 1 (body grammar, genome, pose, offline contact sheet)

Jams said go on Hegemons (answers 17D 18B 19C 20B 21A-25A). Step 1 of the plan's build order
(project files blight/blight-hegemons-design.md section 13): pure core only, nothing in game yet. Jams reviews the
contact sheet (blight/hegemon_sheet.png, blight/hegemon_classes.png) before step 2 (entity + renderer).

- core/blight/hegemon: V3; HegemonPart (Kind CORE SPAR NODE PLATE FILAMENT CROWN BUD CAGE LOOM; at/dir/size, copy,
  depth, flags LEG FOOT CHAIN BUDDED ORBIT RIM; radius(), hitboxes(): spar per 6 blocks, filament per 5, a leg half 1);
  Hegemon (section 10 numbers); HegemonGenome (version 1, locomotion, symmetry, name, parts; packParts/unpackParts
  12 floats a part, all values float-quantised so a round trip is exact); HegemonGen (locomotion rolled first, then
  one arm grown by the grammar and copied round k; budgets enforced by regrowing shallower; problems(): parts,
  hitboxes, cores, width, floor, aspect ratio 1:3-3:1, a core in reach when exposed, no face, legs reach 1.2x,
  closed Roller rim; 8 tries, half of them with a copy fewer, then a plain template with fewer copies);
  HegemonPose.at(genome, act REST/EXPOSE, amount, time) (crowns/cages turn, plates step on the 40-tick beat,
  filaments sway, buds and Orrery shells orbit, Coil spine slithers, Roller rolls and unfolds its rim over the hub,
  Strider legs by two-bone IK with feet planted; equal-length bones 1.22x the hip-foot reach).
- Classes: Strider (core on 3-6 IK legs, limbs between), Drifter (hovering core, limbs, tendrils), Coil (head on the
  floor, spine wound up a helix, fins and crowns), Roller (hub on an axle, 2k rim plates hovering), Orrery (caged
  core, 2-3 tilted shells of plates/buds/cores), Anchor (base core, loom tower, base plates, floor filaments).
- tools/hegemon_preview/render.sh sheet [n] | classes [strain] | one <seed> <strain> [time] [expose]: half-block voxel
  isometric from the same pose (no game). Over 6,000 test bodies: no fallbacks.
- Tests: BlightHegemonTest. Next (step 2): entity/BlightHegemon + HegemonPart hitboxes + client renderer from
  HegemonPose, Drifter first; debug command `/relicforge blight hegemon [seed] [strain] [class]`.

## rf196: Hegemons, part 3 step 2 (entity, hitboxes, renderer, debug command)

Jams liked the contact sheet ("keep going", nothing to drop). Step 2 of the design's build order. Not playtested.

- entity/BlightHegemon (scaffolded from BlightSovereign): synced GENOME (tag: header + parts as float bits, ~6 KB at
  most), ALIVE (bits per part; a severed part takes its subtree), ACT/ACT_TICK (REST/EXPOSE, eased by game time),
  PHASE. Its pose is HegemonPose.at(genome, act, amount, gameTime + partial) on both sides, turned by -yaw
  (BlightHegemon.world on the server = Axis.YP(-yaw) in the renderer), so hitboxes and drawing agree.
- entity/HegemonPartEntity: 32 PartEntities laid each tick from core/blight/hegemon/HegemonBoxes (long parts cut
  per HegemonPart.hitboxes along them, plates as their disc's box, cores/buds/cages as balls; unused boxes sit at
  its middle, unpickable). Blows: a core takes the full blow, any other part half (fighting through parts is step 3).
- Health past the vanilla 1024 cap: it is given min(real, cap) and blows are scaled by given/real ("pool"). The same
  fix went into BlightSovereign, whose health was being clamped at 1024 from strain ~45 up.
- Brain (step 2 only): targets the nearest non-spectator in its arena (creative too, so you can look at it, but they
  never count for health), turns to face; a Drifter drifts to a standoff of 0.45 span and keeps its height over the
  ground; EXPOSE (dip) every 30 s on a clock. Other classes stand where they're spawned (step 4 moves them).
- client/blight/HegemonRenderer: chitin pass then light pass (RenderType.eyes). Spars/looms ribbed bars with lit
  bands, plates hex prisms (BlightDraw.prism: three bars at 60 degrees) with lit rims and half-size rings, cores a
  beating lit cube in a turning hex frame, filaments light threads beaded with chitin, legs chitin with lit joints,
  crowns of 8 spines with lit tips, cages hex ribs with lit rings, buds lit cubes in a chitin ring. LOD: near (24
  past its reach) all, mid (64) buds' copies plain, far cores/spars/plates only; box budgets 2000/800/200 cut
  depth > 1 first. New BlightDraw.prism/ring/orient.
- `/relicforge blight hegemon [seed] [strain] [class]` spawns one ahead of you (aspect from where you stand);
  HegemonGen.generate(seed, strain, aspect, class) forces a class.
- tools/hegemon_preview/ingame.sh one <seed> <strain> <class|any> | sheet <class|any> [strain] [count]: runs the
  renderer's own passes into a vertex catcher offline and rasterises them (project files
  blight/hegemon_ingame_drifters.png, hegemon_ingame_classes.png). Network protocol 51.
- Next (step 3): health through cores, severing, plate shields, moves from parts, tempo, Rewrite, Blueprint.
- Boss bar fix (Jams: after dying in the arena the Sovereign bar and fog never went away): a bar was only updated
  while its owner ticked, and the Throne stops ticking once you respawn far away. New blight/BlightBossBars tracks
  every Blight bar (Sovereign, Hegemon, Warden, Hive Lord): each half second it drops players who are dead, gone, in
  another dimension or out of range, and clears a bar whose owner is gone or hasn't ticked for 2 s; death, respawn,
  dimension change and logout drop you from every bar at once. Arenas no longer count or re-add dead players.

## rf197: Hegemons, part 3 step 3 (fighting through parts, moves, the Rewrite)

Jams: "continue with the hegemon implementation". Step 3 of the design's build order. Not playtested.

- core/blight/hegemon/HegemonHealth: cores share the bar (by size squared); other parts have their own health as a
  share of the strain's full health (spar 0.4%/block, filament 0.3%/block, plate 1.5%, cage 2%, bud 1.5%, loom 4%,
  a leg half 3.5%). Cores take x2 (x3 exposed, x0.25 while their cage is over half). Filaments take x0.75. A blow
  to a part passes 40% to its core (10% through a plate). Breaking a part cuts its subtree and costs its core 8%
  (a bud: 3% of the bar). A core with a live core below it holds at 1, so the root dies last. Phases at 2/3, 1/3.
  scale(k) when the arena's player count changes.
- HegemonMoves: BEAM/PULSE (core), LANCE (spar), SLAM (plate), LASH/TETHER (filament, tether needs 2), VOLLEY
  (crown), DIVE (bud); options from standing parts only, reach per move, damage = Sovereign's x1.5, +10% per extra
  copy (max +50%). Picked weighted on the 20-tick beat, within Hegemon.threats(phase, players).
- entity/BlightHegemon: hurtPart goes through HegemonHealth (armour applied with CombatRules); vanilla health only
  mirrors the bar (so no 1024 cap issue). Synced FOCUS/FOCUS_TICK: the part telling a move; the renderer lights the
  vein from its core to it and gathers light at its end; BlightStrikes draws Hegemon beams/spears from that part
  (BlightHegemon.focusPoint). Targets: a random player in the arena per move, Beams at whoever hurt it most.
  Severed parts burst into rising dust in the aspect colour + END_ROD + TEAR. A Drifter dips (EXPOSE) after Slam
  and at least every 20 s. Acts: REST, EXPOSE, UNSPOOL (80), BLUEPRINT (60), ASSEMBLE (24); invulnerable and
  boxless in a Rewrite; at its end players inside the new body are struck and thrown out.
- Rewrite: HegemonGen.regrow(seed', strain, aspect, class, Limits(standing x1.3, cores standing, deeper 1)) takes
  the fullest of six bodies within the limits; phase 3 at strain 200+ may change class (50%). Limits also shorten
  Coil spines and stop the grammar adding a small core when there's no room for one in every copy.
- tools/hegemon_preview/ingame.sh rewrite <seed> [strain] [class]: cut limbs, unspool, blueprint, assembly
  (project files blight/hegemon_rewrite.png). Tests: BlightHegemonFightTest.
- Not yet: plates turning to face the biggest threat, Wall, Toll, set pieces (section 8), conduits (Crucible step 5),
  multiplayer part spreading beyond the per-move random target. Next: step 4 (Strider, Coil, Orrery, Roller, Anchor).

## rf198: Hegemons, part 3 step 4 (each class's way of moving)

Jams: "Onto step 4". Not playtested.

- core/blight/hegemon/HegemonGait: a Strider's feet are planted in the world (Foot: shin part, from/to world, start
  tick) and step in two alternating groups (copy % 2) on 10-tick counts once 1.2 blocks behind where they'd stand
  (leading by 1.5 steps of velocity), lifted in an arc; toBody/toWorld frames (= BlightHegemon.world); list(): a
  lean of up to 0.25 rad toward cut legs; kneels(): half its legs or more cut; speed() per class (Strider scales
  with legs left, 0 kneeling).
- HegemonPose.Stance (feet in body frame, tilt, roll, moving): legs IK to the planted feet; a Roller's roll angle
  from distance rolled (synced ROLL) instead of its clock; a Coil's spine wave grows with its pace (synced SPEED).
- entity/BlightHegemon: synced FEET (long array, updated only when a foot steps), ROLL, SPEED. Strider walks to a
  0.35-span standoff and kneels (EXPOSE held) once half its legs are cut; Coil slithers to 0.3 span; Roller turns
  its axle across its way, rolls at a point near its target for up to 5 s, stops and unfolds (EXPOSE: core in
  reach, and only then attacks), repeats; Orrery drifts at 0.02 and every 26 s relocates (UNSPOOL, moves, shows its
  BLUEPRINT at the new spot, ASSEMBLE: standing in it hurts); Anchor stays rooted. Drifters hold their moves while
  dipped; Rollers attack only while open.
- tools/hegemon_preview/ingame.sh walk <seed> [strain] [cut] (blight/hegemon_strider_walk.png, _kneel.png).
  Tests: BlightHegemonGaitTest (frames round trip, planted feet don't slide and stay in reach, list and kneel).
- Not yet: breaking the Crucible's own pieces as it moves (step 5), wall-climbing Coils, pathing round obstacles.
  Next: step 5, the Crucible.

## rf199: Hegemons, part 3 step 5 (the Crucible, lattice, conduits, set pieces)

Jams: "On to step 5". Not playtested.

- core/blight/CruciblePlan: the Hegemon's hall, built like ThronePlan but larger (radius 40 + strain/10, max 64;
  height 32 + (strain-100)/20, 32 to 48), darker and unfinished: floor rings every 12 lit only in broken stretches,
  wall ribs stopping at their own heights, ceiling arms reaching part way in, 8 to 12 half-built lattice scaffolds
  (hex frames, ragged posts) round the edge, no pillars. 3 to 6 conduits (3 + (strain-100)/100) run edge to edge
  from glowing wall sockets in to 0.28 of the radius, never from the entry's side. The entry (origin, west corner)
  keeps 8 blocks clear. grid(): floor cells 8 apart for columns.
- core/blight/hegemon/HegemonLattice: pieces in plan coords {x,y,z,half}, built bottom up and taken down top first:
  COLUMN (hex prism, clusters of 2-3 on the grid), RAMP (half a block a step, full steps only when out of room, a
  landing 3 out from the core, posts every 6), HELIX (rib up the wall), BRIDGE (flat span), CAGE, WALL (Blueprint).
  next(): a high core (middle 6.6+ up) with no way up gets a ramp, or a rib and a bridge where there's no room;
  else columns for cover or a rib. routes(): BFS from the entry over floor cells, so nothing seals off every way
  to its cores. MAX_STANDING 10.
- core/blight/hegemon/HegemonSetPiece: the eight set pieces' selection (2, or 3 from strain 150, of those its parts
  allow, falling back to Accretion and Blueprint; phase 3 adds Tessellate for Drifters/Orreries, Orrery for 6+
  orbiting parts, else Blueprint) and their timing/shapes (accretion rings, helix radius/gap, tessellate hex cells
  and paths, lantern slits, orrery gaps that line up every 4 beats, volley spokes). HegemonHealth.regrow(core),
  healCores(share), coreParts().
- Blocks: blight_lattice (half property, unbreakable, cutout truss texture) and blight_conduit (lit property, 6 px
  high, strength 12 like the design says; breaking any block darkens the whole run). Textures from
  tools/gen_blight_blocks.py.
- blight/Crucibles (SavedData): grows a hall a slice a tick (6000 blocks), its seal back out (open) and conduits.
  The Hegemon rises when someone walks 6 blocks in; the entry seals 60 s into the fight; if nobody is left standing
  in it for 5 s (or its Hegemon goes missing) it resets: lattice gone, conduits relit, same genome next time. Its
  death takes the lattice down and opens the seal. Lattice: the Hegemon plans every 12 s (8 s in phase 3), pieces
  extrude 10 blocks a tick (set pieces 60), 400 a tick across all Hegemons, each block logged (saved), never into
  a player's 1-block margin (it waits, then gives up on that block), never over the hall's own blocks; threads of
  light from its nearest Loom (or core) to each block. It breaks logged lattice its hitboxes pass through (never
  walls, floor or seals: they aren't logged). Lit conduits each regrow one plate or cage bar on the core they feed
  every 6 s. A Hegemon whose Crucible reset without it discards itself.
- blight/HegemonSetPieces: plays them, one at a time, first 15 s in, then 30 s after each ends; ordinary moves
  wait and it holds its ground. Accretion (marked rings from the edge, columns punch up 30 ticks later and stay for
  the phase), Helix (double strand round the wall, tightens on the beat; caught outside its gap: struck), Tessellate
  (4 waves; cells near players light and drop a beat later, costing 30% health but never killing; a path per player
  to it stays lit), Lantern (warded: no damage gets in; sight fan 7 ticks, then a beam sweeps each slit; cutting a
  conduit ends it), Recursion (a blighted Vex per bud, up to 6; those alive after 20 s come home and heal 5% each),
  Orrery (three rings round it, gaps align every 4 beats; it dips its core into reach), Volley (its crown's star,
  then turned half a spoke), Blueprint (a cage, wall or ring of columns round each player as a wireframe for 3 s,
  then filled; whoever's in the lines is struck; down after 15 s).
- BlightStrikePacket BLUEPRINT (wireframe box) and HELIX (ring with a travelling gap; helix or orrery mode), drawn
  in client/blight/BlightStrikes. Network PROTOCOL "52".
- Debug: /relicforge blight crucible [seed] [strain] [class] grows one in its own pocket row (z = pocket row + 2
  cells) and takes you in; crucible list; crucible visit <id> (a beaten one wakes again). Its seal leads back to
  where you ran the command. Holds.travel/rescue know Crucibles.
- tools/hegemon_preview/crucible.sh <strain> <seed> [rounds]: offline picture (project files blight/hegemon_crucible.png).
  Tests: BlightCrucibleTest (size, closed hall and open entry, conduits joined edge to edge, unfinished with
  scaffolds, pieces keep the rules and order, ramps climb half a block a step to their core, routes, conduit
  regrowth, set piece selection and tells, helix, orrery chord, tessellate paths, bud healing).
- Simplified: Tessellate's cells don't really fall away (the floor stays; you take the fall's cost); Lantern's
  plates don't visibly close (a particle shell); Recursion's buds are Vexes, not copies of its moves. Not yet:
  a Hold's own Crucible one cell below its Throne (step 6 spawning), Coils climbing walls, pathing round lattice.

## rf200: Hegemons, smoother Coils and Rollers

Jams: Coils and Rollers moved disjointedly and snapped between animation states. Causes and fixes:
- **Coil spine snap.** The wave's phase was `time * (0.06 + 0.12*moving)`; with a world clock in the millions any change of
  pace jumped the phase to a random place. `HegemonPose.Stance` now carries `wave` (the running sum of the wave's speed;
  NaN keeps the clock formula for previews/tests) and the spine uses `sin(wave - i*0.5)`.
- **Roller roll out of step.** ROLL was synced every tick unsmoothed while position came every 3 ticks with lerp. The synced
  ROLL/SPEED are gone: each side reckons pace (eased 0.15/tick), wave and roll in `BlightHegemon.reckon()` from where the body
  actually went (client: its smoothed position), and `stance()` lerps them by the partial tick. The entity now tracks every
  tick (`updateInterval(1)` in ModEntities).
- **Dead starts and stops.** Walking (Coil, Strider, Orrery) and rolling ease velocity (`ease`, about 5-6% of speed per tick).
  A Roller slows while it turns, eases off as it nears its point, then brakes (`braking`) and opens only once still.
- **Roller opening.** It rocks back to the nearest whole turn as its rim fans (`roll + (upright - roll) * ex`), so the rim
  always opens upward and closing returns to its true roll with no jump.
- Offline check: `tools/hegemon_preview/ingame.sh motion <seed> <coil|roller> [strain]` (strips in
  /mnt/project-files/blight/hegemon_{coil,roller}_motion.png). Tests: BlightHegemonGaitTest continuity cases.
Not playtested.

## rf201: shots as data (configurable projectiles)

Jams asked for the gaps that stop relics recreating more powers (report: project files
relic-powers/power-gaps.md), then "work on 1", the configurable projectile. Not playtested.
Design note from Jams: reactive triggers (struck, block, dodge, landing) stay off active relics' motifs, or purely
reactive relics lose their point; new systems must match the rest of the mod's quality.

- core/cast/ProjectileSpec: everything a shot does in the air as numbers (look, speed, gravity, drag, life, size,
  count, spread, scatter, share, pierce + falloff, bounces + bounciness, returns, fuse, splash, fragments +
  fragment_share, homing), clamped to safe limits. Tweak: a delivery or form sets values, a motif or modifier
  adds / multiplies / adds per tier (`"projectile": {...}` in any axis JSON; AxisEntry.projectile). Applied
  delivery, form, motifs, modifiers. Typos and unknown looks are load errors.
- The four old kinds are presets now (bolt, flask, spear, grenade on their deliveries and forms); homing is a
  data tweak (+0.2). Shots that fly as real missiles provide the tag "missile".
- New deliveries: piercing_lance (pierce 2 +1/tier), rebound_orb (3 bounces +1/tier, caroms mob to mob),
  cluster_shot (5 fragments +1/tier), boomerang (out to range and home, through everything), sticky_charge (clings,
  1.5 s fuse, splash 3 +0.25/tier), scattershot (6 pellets +1/tier at 30% each, short range). New modifiers
  (missiles only): piercing (+1), rebounding (+2 bounces), splintering (+3 fragments).
- entity/RelicProjectile rewritten: sweeps creatures along each tick's path itself (pierce, glance, cling), clips
  blocks (bounce, cling, turn home, burst), returning shots fly home through blocks and are caught at the hand,
  fragments are deeper() casts (no ground effects, no further fragments). RelicProjectile.volley fires a relic's
  whole cast (count + extra targets, split doubles at half share); Targeting and mob bearers use it, bearers lead
  and loft by the shot's speed and gravity. Synced SPEC/STATE/FUSE; saves its spec (old saves fly their relic's).
- Visuals: VfxPacket SHOT (bounce, glance, stick, turn, catch, split, fizzle) in RelicVfx.shot; trail per look;
  renderer looks: lance needle, churning orb, small pellet, spinning disc, charge with a rune ring that beats
  faster and whiter as its fuse runs.
- Explanations: delivery.missile(.share) and shot.* lines come from the spec, so pack shots explain themselves.
  Demo relics for each (creative tab). Tests: ProjectileSpecTest. Mock: tools/mock_shots.py
  (relic-powers/shots.gif).
- ExportShippedData no longer deletes the rune_trap and rune_trap_site folders.
- In game to check: boomerang catch distance, scattershot range (~18 blocks), sticky charge riding a mob, orb
  bounce feel on stairs, fragment counts on Mythic cluster shots.
- Next gaps (relic-powers/power-gaps.md): target and world conditions on rules, world primitives (spawn, blocks
  with revert, attributes, recall), elements as data.

## rf202: Hegemons, part 3 step 6 (spawning: Ascension, Convergence and the Spire, the Underbelly hook)

Section 9 of `blight/blight-hegemons-design.md`, built in Jams's order (17D). Not playtested.
- **Rules** (core `HegemonSpawn`, tested in BlightHegemonSpawnTest): never on Peaceful, with game rule
  `relicforgeBlightHegemons` off (registered in `Crucibles.NATURAL`), before the world has seen a Sovereign dethroned
  (`Crucibles.dethrones`, counted in `Holds.dethroned`; dethrones before rf202 don't count), within 1,024 of world spawn
  (overworld) or of another unbeaten Hegemon's anchor (`Crucibles.allowed`). Crucibles now keep `source`
  (DEBUG/ASCENSION/CONVERGENCE/UNDERBELLY), an `anchor` in the world and `fed`; `Crucibles.spawn(...)` is the one way in.
- **Ascension** (`Holds.grow`, every 1200 ticks): a Hold nobody has set foot on for 7 days since it dug in (`dugAt`, new;
  older Holds start counting when next seen) or whose Hive reaches strain 150, with nobody down there, ascends
  (`Holds.ascend`): a Crucible at strain hive+20 grows at x = the Throne's slot, z = POCKET_Z + CELL (one cell slot below
  the Throne); the Throne grows if it hasn't; a loaded Sovereign is unmade (flakes up, discarded), an unloaded one unmakes
  itself when it next ticks (BlightSovereign checks `Holds.ascended`); no Sovereign is crowned after. Once the Throne is
  built a seal down sits where the Sovereign stood (`sealDown`, it becomes the Throne's `down`) and `travel` takes you
  into the Crucible; its seal back leads beside it. Killing the Hegemon (`Holds.unmade`) brings the Hold down like a
  dethrone and points the Crucible's seal up to the surface. If the Hive dies first, an unwoken empty Crucible goes with
  it (`Crucibles.abandon`). The Ledger rumour waits for step 7 (a chat line for now).
- **Convergence** (new `blight/Convergences`, SavedData on the overworld): every 2400 ticks per dimension with players,
  3 to 5 Hives within 512 of one another fed 120+ between them converge (not ones already in one). A day of filaments
  (dust + a running END_ROD pulse, sent long-range to players within 640) arcs Heart to Heart round the ring; if fewer
  than 3 of its Hives live it fades. Then a **Spire** (core `SpirePlan`: plinth, closed base hall with an east arch and a
  seal down in its middle, a tapering twisting open lattice with 6 corner ribs, 2 lit spiral conduits, a chitin core and a
  3-spike crown, 40-80 tall; 3-5 lit veins out over the ground for step 7's Sever) rises a layer a tick once its chunk is
  loaded, and its Crucible (strain = strongest Hive + 30) grows in the debug row at the same time. While it stands its
  Hives don't spread (`Hives.tick` checks `Convergences.feeding`), their filaments run into its crown, and every 2400
  ticks they feed it (2 strain each, up to +30, added when its Hegemon rises). Killing it collapses every Hive and the
  Spire goes dark (conduits unlit) and stays as a landmark. Preview: `tools/hegemon_preview/spire.sh <strain> <seed>`
  (picture /mnt/project-files/blight/hegemon_spire.png).
- **Underbelly hook**: `Crucibles.underbelly(server, seed, strain, aspectsAbove, origin, backDim, back)` for when the
  Underbelly is built; `HegemonSpawn.underbellyCrucible(floor)` is every 10th, the aspect the commonest of the 10 above.
- **Commands**: `/relicforge blight hold ascend` (the nearest Hive's Hold ascends now, no rules), `/relicforge blight
  converge [now]` (the Hives within 512 of the nearest converge now, however fed; `now` skips the day), `converge visit
  <id>`; `crucible list` also shows sources and Convergences.
- Next: step 7, the Ledger (Survey rumours, Sever on the Spire's veins, Witness, Unmake), rewards, the Model trophy.

## rf203: rules that ask about the target and the world

Gap 2 of relic-powers/power-gaps.md (Jams: "Onto the next step"). Not playtested. Per Jams's design note, reactive
triggers stay off active relics' motifs; this only widens what a rule's `"if"` can ask.
- core/compose/Conditions: `target` (kinds, states, `behind`, `unaware`, entity ids and `#tags`), `self` (states),
  `world` (day/dusk/night/dawn, clear/rain/snow/thunder, full/new moon, open_sky, underground), `biome`, `dimension`,
  `target_health_below/_above`, `target_effect`, `self_effect`, `target_stacks`, `distance_below/_above`,
  `light_below/_above`, `y_below/_above`, `health_above`. Word lists: any plain word, none of the `!words`.
  Unknown keys and words are load errors (AxisJson.problem, also for artifact rules). Full list in DESIGN.md.
- MotifRule.Situation carries the facts (Subject self/target, World); cast/RuleFacts reads them live from the game.
  A rule asking about the target needs one: hit/crit/kill/stack rules get the creature; cast and pulse rules the
  creature aimed at (looked up only when a rule asks; a mob caster's own target); artifact rules the victim or attacker.
- Explanations: every condition is spoken ("Every hit, if the target is undead: ..."), exclusions as "isn't",
  lists as "a, b or c"; vanilla entity, biome and effect names come from their own lang keys.
- 14 new motifs (weight 3, demos in the creative tab): smiting (undead x1.75), ambush (behind or unaware x1.75),
  giantsbane (boss or large x1.5), kindling (burning x1.4), first_blood (full health x1.6), predation (slowed, rooted,
  stunned or terrified x1.5), long_shot (16+ blocks x1.5), point_blank (within 3.5 x1.5, shots only), skyfall (you in
  the air or gliding x1.5), nocturne (night or dusk +35%), high_noon (day, light above 11 +30%), squall (rain, snow or
  storm +35%), riptide (in water +30%), gloom (light below 6 +35%).
- TenetTest's per-kind floor is 7% (vow sat at 8.01% on rf202 and any new axis entry shifts the seeds).
- In game to check: ambush "behind" angle, "large" cut-off (height 2.5 / width 1.5: golems, ravagers, endermen),
  skyfall on a jump hit, high_noon indoors under glass.
- Next gaps: world primitives (spawn, blocks with revert, attributes, recall), elements as data.

## rf204: world primitives (summon, set_block, attribute, teleport, recall)

Gap 3 of relic-powers/power-gaps.md (Jams: "Onto the next gap."). Not playtested. Vocabulary in core.compose.Primitives
and DESIGN.md; datapack typos are load errors (AxisJson.worldProblem).
- `summon` (effect/Summons): any entity type at the landing point or around the caster. Creatures are bound for
  `seconds` (target goals replaced by OwnersFoe + KeepClose; never hurt owner or allies, LivingAttackEvent guard; no
  drops or XP; capped at 8 per caster, oldest fades; fade on owner death/logout). Remembered in memory plus a
  persistent-data marker, so after a restart a summon is cancelled on load. Lightning gets the player as its cause.
  Players and #forge:bosses refused. Allies/Casters/Targeting treat summons like thralls.
- `set_block` (effect/BlockWorks + effect/LentBlocks SavedData): shapes from core.compose.BlockShapes, blocks rise in
  like conjured walls, crack, then crumble back. "element"/"crystal" use DomainService's rampart/crown blocks. Lent
  blocks: break = no drops + original back; explosions skip them; pistons refuse; popped items cancelled. Refuses
  block entities, falling blocks, creatures in the way; leaves forced persistent. Real ground needs mayBuild +
  BreakEvent (mobs: mobGriefing); conjured blocks into air are always allowed.
- `attribute` (effect/AttributeBuffs): transient modifiers (never saved), UUID per relic+attribute+operation so a
  recast refreshes; expiry on server tick; health clamped to a lowered max.
- `teleport` / `recall` (effect/Anchors): once per firing, only to a spot the body fits; recall anchors shimmer.
- Payloads (weight 3, demos): call_the_pack (2 wolves), thunderhead (lightning), stone_cage (conjured ring round the
  target), rimewalk (water to packed ice), ironhide (+6 armour, +2 toughness), enfeeble (-30% attack damage),
  far_grasp (+2 entity and block reach), lightfoot (half gravity, +20% speed), shadow_step (behind the target),
  homeward (recall). Explanations use vanilla names (entity./block./attribute.name. keys).
- In game to check: wolves' following and fade, summons reloading after a chunk unload, rimewalk on a river,
  stone_cage holding a zombie, lent block mined in survival (nothing drops), lightfoot gravity attribute present.
- Next gap: elements as data.

## rf261: boons, triggers, modifiers and scaling at the bar (player-side plan package 10)

Package 10 of relic-powers/player-side-plan.md (audit: relic-powers/player-side/boons-triggers-modifiers-scaling.md).
Not playtested.
- Named flash looks: any rule action may carry `"cue"` naming a core.visual.ProcTheme (fire, frost, holy, wilds...),
  which wins over the look ProcTheme reads from the rule's conditions and actions; a trigger's settings may carry
  `"cue"` too (Visuals.triggerTheme). An unknown word is a load error. Artifact rules and data boons' interval rules
  (players' and creatures') now flash in their rule's look too, else the old burst; quiet "held" renewals show nothing.
- Growing numbers: rule conditions may grow ("chance": {"base", "per_tier"}), resolved with the rules in EffectProfile;
  tweaks take "per_tier" (ProfileModifier.at: the add, else the multiply, grows a tier; a multiply driven to 0 or below
  by Mythic is refused). smouldering/thrifty/staggering now grow.
- New condition "foes_within" (Allies.nearestFoe: a monster or anything hunting the caster, never an ally or a player
  PvP spares). New trigger aim "nearest" (nearest foe within 16; nothing fires without one) and happening "dodge" (dash
  boon or evasion; players only, like sprint_start and block).
- Creatures: data boons on bearers (DataBoons.mobUsable: nothing player-only, no summons; DataBoonService.tickMob runs
  interval rules only while the mob has a target), caster level from difficulty, distance from spawn and elite rank
  (BearerRules.casterLevel, max 30) so per_level numbers grow on mobs too.
- New modifiers: tweaks barrage (+1 shot, softer; eases per tier), far_reaching, lingering_hex, hair_trigger, frugal_boon
  (rolls only on a boon held up, RelicComposer.relevantToBoon); rules chain_reacting, frostbitten, vampiric_echo,
  stacking_hex, overflow, soul_harvest, rattling, bloodletting, rallying_howl, second_wind. Boons (held effects and
  interval rules only): giants_blood, warded, battle_hymn, tireless, aura_of_thorns, fleetfoot, fireborn, mender,
  beastfriend, third_eye, lifebloom. Triggers: executioners, desperate, overwatch, tidebound, infernal, dawnbound,
  reapers, duellist, substitution (dodge), last_breath (Rare, 120 s). Every one has a name, flavour line and demo; most name their look.
  ("barrage"/"tidebound" because motifs volley/riptide already exist.)
- Artifacts: affixes of_smiting, of_ambush, of_provocation, of_farsight, of_the_phoenix, of_fury, of_midas; set
  4-piece bonuses: Pale hits harder at night, Ironclad shrugs off blasts, Adamant undying once a minute.
- Affinities (bearers and relic drops): blaze emberskin/fireborn/infernal, witch brittle/warded, phantom nocturne,
  drowned tidebound, stray frostbitten, wither skeleton executioners, vindicator duellist/bloodletting, ravager
  giants_blood, spider stacking_hex, pillager barrage, evoker battle_hymn; drops only: illusioner mirror_image,
  enderman clairvoyance, zombie/husk horde_mask, zombie soul_harvest.
- RelicComposer: a boon_magnitude tweak only counts toward a passive roll when it grows the boon.
- RoleProfile: modifiers never hurry a trigger below its own least wait or the relic's cast cooldown.
- Left: resource max as a set/affix stat (needs client sync). Tests: PlayerSidePassTest.
- In game to check: named looks on the new modifiers and triggers, overwatch picking the nearest monster, substitution on a dash,
  aura_of_thorns only with a foe in 3 blocks, a bearer zombie with giants_blood, Adamant's minute save.

## rf259: rolls that do nothing, and balance (player-side package 1)

Package 1 of relic-powers/player-side-plan.md. Not playtested. Content packages: use these filters, don't hand-roll new ones.
- Bearers: `BearerRules.forPlayers(g, pool)` (checked in BearerService.usable, so arming re-rolls) keeps off mobs any relic
  with a player-only effect (`PLAYER_ONLY_EFFECTS`: weather, time, steal, transmute, enchant, repair, give, shape, tame,
  reveal, scry, decoy, images, revive, aim; also inside motif/modifier rules), a pressed payload (`PressRules.pressed`:
  holds, sneak moves, kit steps, aim) or any data resource (`ResourceRules.uses`). New player-only primitives go in that set.
  `BearerRules.supportive` replaces BearerService's SUPPORT ids: the old ids, or payloads providing heal/support/buff/
  defense and none of damage/control/debuff/drain (renewal, deathless, bodyguard, emberskin...).
- Reactive: AxisEntry adds `role:reactive` to a payload's excludes when it is pressed (PressRules.excludes) or spends or
  gains a resource (ResourceRules.excludes), datapacks included. Undo when ReactiveService pays data resources.
- self_only excludes: challenge, lull, beast_bond, phantom_double, pickpocket, snatch, cadence, heavy_hand, feint
  (DeadRollsTest fails for any payload whose effects only touch the hit and lacks it; "sense" is exempt).
- homing requires `missile`, `turret` (sentinel) or `steerable` (siege_engine, the chakram form). Twin tags (`twin:cheaper`, `twin:amplified`,
  `twin:wider`) keep featherweight/reduced_cost, overcharged/costly_amplify, broadened/widened apart.
- Pure passives: modifiers roll on them by tag (`Roles.BOON_MODIFIER`, `:radial`, `:timed`) or by tweaking a stat in
  `Roles.BOON_STATS` (boon_magnitude, reserve); `Roles.PASSIVE_MODIFIERS` is gone. Tagged ones need an
  explain...modifier.passive.<id> line. RoleProfile applies them by tag too (boon_modifier 30% cheaper, :radial +50% reach,
  :timed a quarter cheaper in use). Allegiance.target no longer throws for goal-run mobs (getMemory on an unregistered memory).
- Sky: all five Rare, and sky() makes each a sneak move (so never reactive, never on mobs). SkyWorks tells a player why the
  sky won't answer at most once every 3 s.
- Items: a give tops up to its count ("top_up": false gives the whole count) and answers once per 20 s per player and item
  (ItemRules.GIVE_GAP_SECONDS); a transmute "into" table turns at most 12 items a minute per player (ItemRules.Budget;
  smelting is free). The explainer says both.
- Pulsing (interval) triggers fire only with a monster it may harm, or anything targeting the player, within 16 blocks
  (ReactiveService.foeNear, checked once a second).
- Balance: smiting x1.3 (+0.05/tier, max 1.5), ambush x1.35 (+0.05/tier, max 1.55), thunderhead Rare weight 2 and never
  from a channel, bearer throws no longer apply the bow/throw share twice (it's already in hitIntensity).
- Tests: DeadRollsTest (10). Shipped data re-exported.


## rf258: lasting status on the stack display, and press states on the core HUD (player-side package 2)

Package 2 of relic-powers/player-side-plan.md. Not playtested.
- Lasting status is a cell of the stack display (rf71), not a MobEffect, so it shows on creatures too (over their
  heads, in the list for the one you look at) with its timer shade. Kinds: core.ui.LastingStatus (an enum: glyph,
  gold STATUS or crimson HEX frame, `status.relicforge.<id>` line). Runtime: effect.Statuses, kept in Afflictions.
  - `Statuses.show(ctx, on, kind, ticks, holds, args...)` for a relic's effect (keyed by kind and relic seed);
    `show(on, key, kind, colour, ticks, name, holds)` for anything else; `hold(...)` for a held one with no timer
    (data boons, lapses 50 ticks after its last renewal); `change` and `end`. The `holds` check is asked each sync,
    so a status ends with what it shows however that ends.
  - Names travel as `lang.key|arg|arg` (LastingStatus.text); an arg `#key` is translated (attribute, entity, entry).
  - Wired: resist (resisting/immune/weak to the named damage), guard (guarding, guarded), link (soul-linked or
    echo-linked on the linked, sharing wounds on a splitting caster), attribute (X raised / lowered), mend, undying
    armed (re-shown on login), shape (and cover blown), taunted/lured/pacified on mobs, reveal, recall anchor, data
    boons (on the wearer, and on allies their held effects reach, as the boon; stoneskin, sanctuary and regrowth
    have their own glyphs).
- Guards and links draw a faint thread every 5 ticks while they last (TETHER with strength 0: no sound or flash).
- Core HUD (client.ClientPresses, network.PressStatePacket from cast.Presses): a timed press fills the relic box's
  frame (lit once it counts as a hold, gold to going off by itself), a kit shows its steps as pips with its window
  draining, an aim mark shows a corner badge and a reticle with seconds left where the mark lies.
- Content packages: a new lasting power adds a LastingStatus kind (glyph in StackGlyphs, lang line;
  LastingStatusTest checks both) and calls Statuses.show where it applies.
- Preview: `python3 tools/preview_status_hud.py <dir>`; sheets in project files relic-powers/player-side/status-hud/.
- In game to check: the reticle's place on slopes, the faint thread's look, a boon row on allies under sanctuary.

## rf257: shots and deliveries put to use (player-side package 7)

Package 7 of relic-powers/player-side-plan.md (Jams: use every closed gap, at the mod's bar). Not playtested.
- **Shots** (core.cast.ProjectileSpec): new fields `drop` (falls from that high over the aim point, RelicProjectile.rain),
  `trip` (a clinging shot bursts when a creature comes near, after ARMING_TICKS; one that strikes a creature goes off
  at once) and `carom` (force gained per glance); new looks DART, ARROW, GLOBE, MINE drawn in RelicProjectileRenderer
  and RelicVfx.trail (mineIdle), with SHOT_LOOSE/ARM/TRIP cues. ProjectileSpec.of(g, pool, book) adds BOOK_STATS
  (pierce, bounces, fragments) from the caster's book and the relic's own tweaks; RelicProjectile.specFor(ctx) uses it.
- **Delivery looks** (DeliverySpec.LOOKS + LOOK_SHAPES, refused on the wrong shape): breath (cone), nova and thorns
  (around/area), rail (ray), searing (beam), rift (blink), meteor (area: StarfallFx's stone, lands after
  DeliveryRules.METEOR_TICKS, then the hit; Targeting.meteor). Sent as VfxPacket.Kind.LOOK, drawn by
  client.vfx.DeliveryLooks. Narrow arcs (under 100°) get a thrust in RelicVfx.sweep.
- **CastProfile.angle / hop**: a cone's or arc's width and a chain's jump are profile numbers now, so ProfileModifier
  stats `angle` and `hop` (and `pierce`, `bounces`, `fragments`) work in tweaks, affixes and sets. The built-in cone's
  7 blocks is its profile range (was a cap in Targeting), so extended range and reach tweaks reach it; bearers cast
  cones at their real reach.
- **Shipped:** deliveries magic_missile, arrow_storm, death_orb, limpet_mine (shots) and dragons_breath, nova, railshot,
  searing_lance, long_blink, tight_arc, thornring, meteor (settings; meteor Rare with a 20 s cooldown); motifs velocity,
  hail, carom; modifiers narrowed, flared (tag `angled`) and leaping (tag `jumps`); artifact affixes of_ricochets,
  of_splinters, of_skewering ("of Piercing" would read twice beside the Piercing prefix). homing now needs `missile`
  (or `turret`: sentinels fire real shots). Meteor costs ×1.5 (×2 put Mythic meteors past the 200 cost bound).
  Bearer affinities: pillager scattershot/arrow storm, skeletons piercing lance, drowned boomerang, ghast cluster shot,
  shulker magic missile, evoker thornring (bearers and drops). Each has a lang name, explainer lines and a demo.
- Fix: RoleProfile counted a relic's own tweaks twice for a reactive trigger's cooldown (overdrive's ×0.35 squared
  let a struck trigger fire faster than the cast could).
- Tests: ShotsAndDeliveriesTest.
- In game, check: the arrow storm patch under low roofs, mines on walls (they lie flat), the death orb's size against
  its hitbox, and whether the meteor's 0.8 s wait reads.


## rf256: cues and VFX at the bar (player-side package 3)

Package 3 of relic-powers/player-side-plan.md. Not playtested; cues not previewed offline.
- One cue system for the powers the gaps added: `core.visual.PowerCue` (35 cues), sent with
  `Visuals.cue(level|ctx|look, cue, theme, a, b, radius)` as `VfxPacket.Kind.CUE` (strength packs cue + 256*theme)
  and drawn by `client.vfx.PowerCueVfx` in the relic's colours. Idle cues (bound summons, venting, held aim,
  boons, resource gain) go out to 32 blocks, the rest to 72. Content packages: use these, not vanilla particles.
- Replaced vanilla fallbacks: taunt (war cry area roars), pacify (+ break when struck), tame, reveal, scry,
  mirror images (relic-coloured shimmer over every figure, real one too; break uses DOPPELGANGER), decoys,
  guises (take/shed), mend pulses (HEAL) and interruption, undying arm/save (totem event + beacon), revive,
  bound summons (tether pulse with time left, fade), transmute/repair/steal (victim gets a message). Sky calls
  and enchant use package 8's WORKS cues (rf254, client.vfx.WorksFx) instead; their PowerCue twins were dropped.
- Resources: `Visuals.resource` in the resource's colour for gain (throttled), spend, full, overheat, venting.
- Presses: HOLD_READY on a gathered hold, KIT_STEP/KIT_FINISH, AIM_MARK and AIM_HELD.
- Rule procs: `ProcTheme` reads a rule's look from its conditions then actions (undead HOLY, behind SHADOW,
  night MOON, rain STORM, nether INFERNO, y_below DEEP, ignite FIRE, refund MANA...), so datapack rules get
  one with no Java. `MotifRuntime` uses it for hit multipliers, crit/after-hit actions, empower and refunds;
  data boons pulse a BOON cue every 3 s (on allies too); data triggers flash in their theme (cratering CRATER).
- `RelicLook` (seed, rarity, delivery, elements; saves to NBT) keeps a lasting effect in its relic's look.
- Deliveries: chains draw ARC_HOP between targets; new looks "swing" (cleave) and "cataclysm".
- Left: immune-blow chime (package 2), fallen-soul marker in Revival. Tests: ProcThemeTest (6).

## rf253: names and the Smith's Guide (player-side package 4)

Package 4 of relic-powers/player-side-plan.md. Not playtested.
- Lang names for all 162 shipped entries that had none (old and new: deliveries, payloads, motifs, modifiers,
  elements, boons, payoffs, resources), so no tooltip shows a prettified id. ExplainAndDemoTest
  .everyShippedEntryHasALangName fails on any new entry without `relicforge.<axis>.<id>`.
- Resource names: `relicforge.resource.<id>` (ResourceSpec.langKey) wins over the JSON name in messages, the
  explanation (PowerExplainer.Named, rendered with translatableWithFallback) and the HUD strip's initial.
- EXPLAINED_MODIFIERS gives the shot, tweak and rule modifiers (piercing, rebounding, splintering, overcharged,
  featherweight, broadened, smouldering, thrifty, staggering) a "Name: flavour" line; numbers stay in the shot,
  tweak and rule lines.
- Rank growth line: Scaling.byTier + "scale.ranks" ("Better at a higher rank: its radius +4 a rank"), beside the
  level line.
- Guide pages: relics "ways" (CastWays: tap/hold, sneak, kit, aim), "resources" (ResourceStrips: the four HUD
  strips), "sky" (SkyDemo: time and weather, the 20:00/5:00 waits, the game rule); death "revive" (ReviveDemo:
  undying and revive). RoleDemo's reactive panel takes turns with struck, hit (opportune) and pulse. The anatomy
  modifier line and the reactive tip name the new kinds.
- Previews: project files smiths-guide/rf253/.

## rf252: data forms get their own look, plus eight new forms (player-side package 5)

Plan: /mnt/project-files/relic-powers/player-side-plan.md package 5. Not playtested; whole mod compiles (--release 17).
- **FormSpec look fields**: `"model"` (an item model under `item/conjured_form/`, default `relicforge:item/conjured_form/<id>`
  when that model exists), `"sound"` (a sound event played at the form's own moment: its trick going off, a throw leaving
  the hand, a trap springing; ConjuredForms.ownSound), `"spin"` (thrown: none/tumble/flat). Validated in FormSpec.problem.
- **Models**: client.form.FormModels bakes every `models/item/conjured_form/*.json` in any namespace as an extra model and
  wraps each conjured item's model so a stack whose relic has such a form draws it (hand, inventory, thrown via
  RelicProjectileRenderer by its spin). Placed data forms are drawn on the ground where set (network.FormDevicePacket,
  client.form.FormDevices; re-sent each second, `_sprung` variant shown a moment when it goes off). PROTOCOL 60.
  Generated by tools/gen_conjured_models.py (FORM_MODELS).
- **Sounds**: registry.ModSounds (`relicforge:form.<id>`, two takes each), synthesised by tools/gen_form_sounds.py.
- **Tricks**: weapons `hook` (kusarigama: full swing hauls the target to 1.6 blocks, Slowness III 1.5 s, once per 2 s, not
  bosses) and `pin` (sai: every 3rd hit on one creature x1.6 and held 1.25 s). Traps may now carry a trick
  (FormSpec.TRAP_TRICKS): `hobble` (Slowness II 5 s, stops sprinting) and `jaws` (only the nearest creature, held 4 s).
- **Forms**: nodachi, war_fan, hatchet (now tumbles and ricochets once, tagged missile), caltrops (now hobble) got models,
  use lines and sounds; new earthsplitter (hammer + rift), kusarigama (scythe + hook, +1.5 reach), sai (dagger + pin),
  cestus (gauntlet + crush), throwing_knives (javelin, 3 knives a throw), shuriken (Uncommon; 5 +0.75/tier charges, disc, 2 bounces, flat spin),
  bear_trap (snare + jaws, 2 charges, 120%), minefield (Uncommon; mine, 5 +0.75/tier charges, 50%), each with lang name,
  use line, explainer, demo and subtitle. Tests: FormSpecTest. Model sheet: /mnt/project-files/relic-powers/player-side/forms-rf252.png.


## rf251: inputs and kits (implementation review package 3)

Fixes from relic-powers/implementation-review.md section 3. Not playtested.
- Sneak: shift+cast is a sneak press only when the relic has a sneak move (PressBindings bound SNEAK_ACTION); on any
  other relic it's a plain press, so tap/hold relics (heavy_hand) work while crouching. Aim's let-go still takes an
  unbound sneak-cast.
- Kits: after step 1 only spends written for that step are paid (PressRules.paysOn); later steps skip the cost checks
  too. Charged relics step through kits (releaseCharge uses Presses.nextStep; a later step pays only the overcharge
  beyond a plain cast). Seals, echoes, blessings, Conduit and TwinBond fire on step 1 only (form break and Vanish
  reveal still every step). Logging out mid-kit applies the full remaining cooldown.
- Blood pact cost and the press's EffectProfile use the holder's level; aim range/window go through Scaling;
  releaseCharge stops on a failed resource pay; an overheated resource keeps venting while its relic is out of the core.
- Clashes: AxisEntry derives tags for payloads from their effects (PressRules.provides/excludes): sneak moves and aim
  provide sneak_move and exclude sneak_bound (waymark, world_shaper); gated/aimed payloads exclude toggle/channel,
  data packs included. secondary_activation excludes sneak_move. PowerExplainer drops lines that can't fire
  (sustained relics' gated/aim/kit lines; sneak moves under a converting secondary or waymark), says "when its other
  sneak-cast has nothing to do" under detonate/world_shaper (PressRules.sneakClash), and aim_kept drops the let-go.
- Left: the HUD counting hidden keys (unclear what it meant). Tests: PressRulesTest (4 new).

## rf250: data triggers, forms and shots at runtime (implementation review package 5)

Fixes package 5 of relic-powers/implementation-review.md. Not playtested.
- aftershock rides on a weapon whose form carries the "heavy" tag (`ConjuredForms.heavy`), not a list of looks, so
  the nodachi (like a katana, tagged heavy) gets it.
- No vanilla sword sweep on a conjured weapon whose trick is cleave (`ConjuredWeaponItem.canPerformAction`): the nodachi
  cut two arcs.
- Mobs never roll a reactive relic whose trigger answers sprint_start or block, read by the happening a data trigger
  answers (`BearerRules.rolesSuitMob(g, pool)`), not its id.
- Interval pulses are timed from the last pulse (`ReactiveService.pulseDue`, players and bearers): a pulse is due
  `every` after the last one and once the slot is ready, so the period is max(every, cooldown) as the text reads, not
  every rounded up to a multiple. The first pulse comes `every` after it's worn.
- `ReactiveService.relicBlow(...)`: damage dealt inside it (martial-art strikes, metamorph arms' extra cuts and bleed)
  is dealt as a player/mob attack but doesn't set off "hit" triggers. Use it for any new power that hurts with
  playerAttack/mobAttack.
- Bearers lead shots by the real launch speed (`shot.speed * range/24`, `BearerService.aim(..., profile)`).
- Conjured shots (bow, throwables, staff, and mob bearers' throws via `ConjuredForms.throwShots`) fire the shot's
  count and land its share (`ConjuredForms.loose`), so a form or modifier that sets count/share is honoured there too;
  extra targets and split work as before. (rf201's note that bearers use `volley()` meant missile deliveries, which go
  through Targeting; conjured weapons have their own fan.)
- Pack elements roll where an element is picked at random: `ElementBook.all()` (built-in + pack elements with weight
  above 0; wind ships at 0) for artifact "*" materials and elemental affixes and forge essences. A pack element has no
  attributes of its own, so `StatLine.resolve` fills "{element}_power/_resistance" with its like's (which feed it as
  kin). `Stats.ELEMENTS` stays the 13 built-ins (attributes are registered at start-up). The guide's element wheel
  still shows the 13 (its text is lang keys only).

## rf249: mob control, illusions, mend and revive fixes

Package 6 of relic-powers/implementation-review.md. Not playtested.
- Shapes and images: StartTracking always sends the state (an empty shape, 0 images), so a watcher who walked away
  while one ended stops seeing the wolf or the images. A fresh cast of a shape is a fresh cover; only a sustained
  (channel/toggle) renewal of the same shape keeps it blown.
- Images: a blow that would do nothing anyway (creative, isInvulnerableTo, the frames after a hit) costs no image.
- Mend: a recast from the same relic keeps the pulse it had going (`next` is never pushed later), so channel and
  toggle mends heal.
- Revive: the respawn spends a respawn anchor charge; it is given back. The safe-spot check also refuses a head
  under water and fire, lava, magma or a lit campfire under or around the body.
- Guard and split links reduce the blow only by what the carrier really lost (`DamageLinks.taken`: health and
  absorption before and after `hurt`), so an invulnerable or just-struck carrier no longer eats it.
- A data boon's held "allies" effect spreads from the wearer, not the support focus (`EffectPrimitives.recipients`).
- Brain mobs: `Allegiance.target(mob)` reads the ATTACK_TARGET memory first (hoglins don't report it through
  getTarget); `Allegiance.aim` sets the memory too and angers a warden; `forget` clears a warden's anger. Used by
  taunt, lure, pacify, decoys and shapes.
- Your own Doppelgangers (decoys and rite doubles) are never your powers' targets (`Targeting.isValidTarget`), and
  the Doppelganger rite no longer removes decoys.
- Loose: a Doppelganger whose owner isn't on the server waits up to 10 s for them (decoys and doubles survive a
  restart); an owner online elsewhere still ends it at once. SkyWorks sends the time every tick while it sweeps or
  holds (no stutter), and on ServerStoppingEvent gives back the weather and the sun before the world saves.
  Damage links are still in memory only (short-lived, nothing left stuck).

## rf246: load-time validation (packs that load but do nothing)

Package 4 of relic-powers/implementation-review.md. Entries that used to load and then quietly do nothing (or make a
relic free) are refused at load with a line in the log. Not playtested.
- PoolLoader runs a second pass once every file is read (core.data.PoolChecks): every resource an entry names (spend,
  gain, resource_above/below in rules and in a trigger's "if") must be a resource entry, and a spend must fit in the
  resource's max at every rarity and level. Items, blocks, creatures and enchantments named by give, transmute,
  enchant, shape (and ignored_by) and reveal are checked against the game's registries (core.data.KnownIds; the MC
  side passes ForgeRegistries from AxisDataLoader, tests pass KnownIds.ANY). Tags (#...) aren't checked.
- ProjectileSpec.Tweak keeps wrong-kind values ("pierce": "2", "returns": "yes", a {base, per_tier} number, a
  non-number in add/times/per_tier) in `malformed`, and AxisJson refuses them.
- DeliverySpec: cooldown at least 0.25 s; settings on a martial art are refused; "shape": "beam" needs the channel tag.
- FormSpec: a built-in form can't take "like" (it keeps its own item and look).
- DataBoons: "scales" accepts a growing number (every part is multiplied by the magnitude); a scaled resist share
  times the boon's cap must stay below 1; a "boon" block with no effects or rules on a new id is refused.
- ResourceRules.uses now counts a trigger's "if"; Resources.spec's missing-resource warning starts over each reload.
- DefaultAxisPool.tag keeps resource, settings, trigger and form blocks. Explainer resolves growing boon numbers.
- Tests: LoadValidationTest. In game: check the log after /reload with the shipped data (should be no relic data errors).

## rf245: PvP and griefing safety (implementation review package 1)

Fixes package 1 of relic-powers/implementation-review.md. Not playtested.
- **support.Allies.pvp(caster, target)**: player against player only when `canHarmPlayer` allows it (server PvP and
  team friendly fire); everything else passes. **Allies.foe** adds "not an ally". Use these for any power that works on
  a player without dealing attributed damage (vanilla only refuses damage with a player attacker).
- steal (ItemWorks) needs Allies.foe: never from teamless players, allies' pets or anyone PvP protects.
- Pain links (EffectPrimitives "link", DamageLinks split/echo) skip players unless Allies.pvp; echo with the caster
  offline never lands on a player.
- set_block (BlockWorks): every placement by a player posts EntityPlaceEvent first (claims, spawn protection), besides
  the BreakEvent for real ground. Blocks that leave the world changed are refused at load (BlockWorks.spreads):
  liquids, fire, ice, grass/mycelium, vines, sponge, TNT, anything with a fluid.
- Sky (SkyWorks): a dedicated server turns relicforgeSkyPowers off once per world on first start (SavedData
  relicforge_sky_rule, so an operator turning it back on sticks). Server-wide cooldowns after an accepted call:
  weather 300 s, time 1200 s (one day, so dawnbreak can't skip night after night); operators aren't held.
  Message sky.cooldown.
- teleport target/behind (Anchors) refuses when a collider lies between the target and the landing spot (walls, glass).
- taunt (Allegiance) refuses Allies.of(caster, target): your own pets, thralls and summons.
- revive (Revival) never records duel deaths.

## rf243: modifiers carry rules (the last shell)

The rest of gap #13 (Jams: "On to the last missing gap"): a datapack modifier could only change numbers (rf213 tweaks);
its "rules" loaded and were ignored. Not playtested.
- EffectProfile.rulesOf adds active modifiers' rules beside motifs', so MotifRuntime, AfflictionService and the rest
  run them; PowerExplainer.ruleLines lists them under the modifier section (entryRuleLines shared with motifs).
- AxisJson refuses a modifier rule on anything but Primitives.LIVE_WHEN (cast, hit, crit, kill, stacks), per Jams's
  rule that being struck and the like belong to reactive relics. Motifs are left as they were (artifact rule books
  reuse struck there).
- Shipped: smouldering (hit, 25%: ignite 3 s), thrifty (kill: refund 30%), staggering (crit: stun 1 s), with demos.
  Tests: ModifierRulesTest.
- Gap #16 (reactive triggers on active motifs) stays dropped by Jams's call; everything else in power-gaps.md is built.

## rf242: forms as data (a conjured form made like a built-in one)

Gap #13, the form half (the last gap in relic-powers/power-gaps.md). Not playtested. Format in DESIGN.md.
- **core.conjure.FormSpec**: an optional `"settings"` block on form entries (AxisEntry.conjure): like (a built-in form
  in FormSpec.BUILT_IN; its item, model, handling and the delivery tag it needs), trick (a melee weapon's: flurry,
  cleave, shockwave, combo, backstab, rift, draw_cut, thrust, reap, crush, brace or none), damage, speed, reach
  (weapons), share, lifetime (s), charges (throwables, traps, structures). per_tier growth, not per_level. Orbits take
  like alone (the client rebuilds orbit rings from the look). A form id the mod doesn't know without settings is
  refused at load.
- ConjuredSpec.of: `form` is now the look (FormSpec.look), new `trick` component; set numbers replace the look's
  before honed/stockpiled/duration; a re-speeded weapon re-derives its share like the built-ins.
- Runtime goes through the look: ModItems.conjured falls back to the look's item (so BearerArms, Conjured, ArmouryFx,
  OrbitRender all work), Orbits, RelicProjectileRenderer, harpoon pull, grenade checks, ProjectileSpec (a data form
  with no projectile block flies like its look). ConjuredForms.meleeHit dispatches tricks by FormSpec.TRICKS; the
  Better Combat skips only apply when the look itself is the scythe or greataxe.
- PowerExplainer: "X: made like a Y.", weapon numbers and a trick line (form.trick.*) for melee looks; other looks keep
  their own line. Item tooltip use line follows the trick (form_use.plain for none).
- Shipped: nodachi (katana + cleave, 7 dmg, 1.1/s, +0.75 reach), war_fan (dagger + flurry, 2.4/s), hatchet (javelin,
  4 +1/tier charges, 45%), caltrops (glyph, 4 charges, 50%, 60 s), each with a demo. Tests: FormSpecTest.
- All gaps in power-gaps.md are now built.

## rf241: triggers as data (what sets a reactive relic off)

Gap #13, the trigger half, of relic-powers/power-gaps.md (Jams: "Onto the last gap"). Not playtested. Format in DESIGN.md.
- **core.role.TriggerSpec**: an optional `"settings"` block on trigger entries (AxisEntry.trigger): on (struck,
  low_health, kill, block, landing, sprint_start, element_hit, and new: hit, interval), aim (source/self/ahead/victim),
  cooldown (least seconds), health (low_health), fall (landing), every (interval seconds), and an `"if"` of rule
  conditions (chance, target, world, self, biome...; nothing that counts casts or stacks). A trigger id the mod doesn't
  know without settings is now refused at load instead of loading and never firing.
- **core.role.Triggers.of(id, pool)** resolves a trigger to a Spec (event, aim, min cooldown, health, fall, every,
  conditions); RoleProfile, ReactiveService, MobRoles and the explainer all use it. ReactiveService.holds checks the
  "if" with RuleFacts.situation (the target is who struck, what was hit or killed).
- New happenings: **hit** (your own melee blow lands: PLAYER_ATTACK / MOB_ATTACK only, so a relic can't set itself
  off) and **interval** (a pulse every N seconds; mobs only pulse with a target). No built-in trigger rolls them.
- PowerExplainer.triggerPhrase: the usual line, or "happening, aim" when a data trigger aims elsewhere, then chance
  and conditions. BoonVfx chimes for hit and interval.
- Shipped: pulsing (interval 8 s), opportune (hit, 35%), nocturnal (struck at night), cratering (landing from 10,
  2 s), each with a demo. Tests: TriggerSpecTest; RoleTest now expects every trigger entry to roll.

## rf240: delivery settings (a delivery's shape and numbers as data)

Gap #12 of relic-powers/power-gaps.md (Jams: "Onto delivery settings"). Not playtested. Format in DESIGN.md.
- **core.cast.DeliverySpec**: an optional `"settings"` block on delivery entries (AxisEntry.settings): shape (ray,
  beam, chain, cone, area, around, arc, touch, dash, blink, self, trap, wall, sentinel), range, radius, cooldown (s),
  cost (times the usual), targets (more), angle (cone/arc degrees), hop (chain), look (ring/rain/eruption). Numbers
  may grow per_tier (Scaling), never per_level. AxisJson reads/writes/validates it at every tier.
- CastProfile.base applies them before modifiers (extended_range, widened, quick_cast and the floors still apply).
- cast.Targeting: shapeOf honours the settings shape before id/tag checks; chain hop, cone reach and angle, arc angle
  and area/around looks come from the settings. Visuals.cone/sweep and RelicVfx take the angle (sent as strength).
- PowerExplainer.shapeLine: one line per shape, used by settings deliveries and the built-in cone, chain and arc.
- Shipped: fan (120° cone, 5.5 blocks, 2.5 s), forking_chain (hop 10, +2 +1/tier targets, x1.4 cost), cataclysm
  (eruption area, range 24, radius 4 +0.75/tier, 8 s, x1.5 cost), cleave (220° arc, 4.5 blocks), each with a demo.
  Tests: DeliverySpecTest.
- Kept as tags: the cast mode (toggle/channel), physical, and shots (the missile tag plus a projectile block, rf201),
  because payload and modifier exclusions read those tags.
- Remaining gaps: triggers and forms as data (#13 rest).

## rf239: per-entry scaling (numbers that grow with rarity and level)

Gap #17 of relic-powers/power-gaps.md (Jams: "On to per-entry scaling"). Not playtested. Format in DESIGN.md.
- **core.compose.Scaling**: `{"base", "per_tier", "per_level", "min", "max"}` on any effect number (the words rites
  and data boons use); Scale(tier, level); resolve effect / list / rule / rules (deep, returns the same object when
  nothing grows); byLevel for explanations; problem for malformed blocks. EffectSpec.num reads an unresolved one as
  its base.
- Resolved in EffectPrimitives.apply (CastContext.scale(): rarity ordinal, the caster's PlayerStats level, 1 for
  mobs), EffectProfile.of(g, pool, book, level) for the relic's rules (CastContext passes the caster's level; other
  callers get level 1), EffectProfile.hitShare(payloads, pool, scale) for the hit, Resources.pay for spends.
- AxisJson validates every effect and rule action at Scaling.EXTREMES and says the tier/level where a limit breaks.
- PowerExplainer.explain(g, pool, level): numbers at the relic's tier and the level given (RelicItem tooltips pass
  ClientHooks.level()), plus "Grows as you level: its X +N every 10 levels" lines.
- Shipped data now grows: hunters_sight radius (28 +4/tier, max 48), mirror_image count (2 +0.5/tier), renewal share
  (0.5 +0.1/tier), deathless seconds (6 +2/tier), soulfire burst share (1.0 +0.1/tier); by level: respite share
  (1.2 +0.01/level, max 1.8), wrathful multiplier (1.3 +0.004/level, max 1.55). At each one's lowest rarity they
  match the old numbers; wrathful starts at 1.3 (was 1.4) and passes it at level 26. Tests: ScalingTest.
- Not covered: rule conditions and tweak numbers stay flat (projectile tweaks and data boons had per_tier already).
- Remaining gaps: delivery parameters (#12), triggers and forms as data (#13 rest).

## rf238: more resources (rage, heat, souls, charges; spend and gain)

Gap #20 of relic-powers/power-gaps.md (Jams: "Onto more resources"). Not playtested. Format in DESIGN.md. Mana and
Stamina stay as they were (ResourceKind, attributes, every relic's cost); data resources sit beside them.
- **AxisType.RESOURCE** (last in the enum, never rolled) and an AxisEntry `resource` component
  (core.resource.ResourceSpec), read and written like `element`; AxisJson validates the block and spend/gain.
- **core.resource.ResourceRules**: keys (id, or id#seedhex per relic), uses(genome) (effects, rules and conditions of
  every entry), cost / power for spend, HUD visibility, validation. **ResourceStore**: amounts, idle ticks, overheat
  lock and even vent, snapshot/restore, death filter, trim of loose per-relic pools (32).
- **SpatialCore**: a ResourceStore saved under `Resources`; resourceKeys worked out with the loadout; copyFrom now
  takes `death` (SpatialCoreEvents passes isWasDeath) and keeps only `keep` resources through a death.
- **cast.Resources**: spec lookup (unknown ids logged once, then free), `pay` (dry check before the relic's cost,
  then taken; locked resources refuse the cast), gain effect, events hit/struck (LivingHurtEvent LOWEST), kill
  (LivingDeathEvent LOWEST) and cast (castSideEffects), tick, sync (network.ResourcesPacket, protocol 59).
  CastingService pays in fireInstant, releaseCharge (now via castSideEffects), sustained starts, and dry-checks
  before an aim mark, a charge or a timed hold. Spend all scales the cast's intensity.
- **Conditions**: `resource_above` / `resource_below` via Subject.resource (RuleFacts answers for the caster only).
- **HUD**: CoreHudOverlay strips (9 px, initial on the cap, amount or pips, flash while venting) over the bars, under
  them in the corner layout. ClientCoreState.resources().
- `/relicforge resource <id> <amount>` sets what you hold.
- Shipped: rage, heat, souls, charges; payloads fury_unleashed (spend all rage, at least 40), soulfire (3 souls),
  quickdraw (1 charge, cooldown x0.15), overdrive (gain 25 heat, cooldown x0.35, cost x0.25); motif wrathful (hits
  x1.4 above 50 rage). Demos for each. Tests: ResourceRulesTest.
- CastProfile: a set piece's 20 s floor now applies after book tweaks (quickdraw could have undercut it).
- In game to check: strip placement with toxicity and Biomass up, overdrive's overheat feel, rage fill rate in a
  real fight, charges pips on a narrow window.
- Remaining gaps: per-entry scaling (#17), delivery parameters (#12), triggers and forms as data (#13 rest).

## rf237: unfolding a regrown room puts it back (bug fix)

Jams: the fold relic deleted rooms on unfold instead of putting them back. Cause: since rf64 regrowth is on by default,
and `RealmSpec.returns()` (moved and not regrown) gated the return in `RealmService.unfold`, so every regrown room was
just closed: its blocks cleared from the pocket, only container contents dropped at the threshold. Not playtested.
- `RealmSpec.goesBack()` (any moved space) now gates the return; `returns()` still only means "left an open hole"
  (the threshold sits in the floor layer).
- Unfold over regrown ground: cancels any regrowth still running in the volume and forgets a seep there
  (`Seeps.forget`), clears regrown blocks where the room has air (top down), then places the room over regrown
  blocks. `regrown(...)`: not in `PlacedBlocks`, a block a fold could take, and the caster may break it. Player builds
  since still win (the room's block drops there); contents of any overwritten container drop.
- A copy (`capture: copy`) still just closes its pocket.
- Lang: the regrow rite line and the fold demo say sneak-cast folds the room back.

## rf236: more inputs (tap/hold, sneak moves, kits, aim then confirm)

Gap #19 of relic-powers/power-gaps.md (Jams: "Great onto more inputs"). Not playtested. Format in DESIGN.md.
- **core.cast.PressRules**: gates (`input`, `step`) on a payload's own effects, `fires(effect, press)`, steps / holds /
  sneaks / aim lookups, nextStep, timed, validation (AxisJson checks top-level payload effects; nested and rule
  effects refuse gates).
- **CastContext** gained a `press` component (Press(input, step); PLAIN = tap, step 1), carried by echoes, pulses
  and projectiles (cachedContext); EffectPrimitives.applyToSelf/Target/AtPoint skip effects that don't fire on it.
- **cast.Presses**: per player+slot holds, kit steps, aim marks (memory; logout/stop clear, marks drop on dimension
  change); `lapse` gives a lapsed kit its cooldown and telegraphs marks.
- **CastingService**: instant casts now go through `fireInstant` (payment skipped on steps after the first; short
  COMBO_GAP cooldown mid-kit), `releaseHold` / `tickHolds` for timed presses, aim branch before overcharge,
  releaseCharge passes tap/hold by time held. PressBindings adds `sneak_move` (priority 0, below the secondary).
- **EffectRunner.fireAt**: an aimed confirm lands the power at the mark (inArea of the relic radius, min 2).
- Explanations: "Tap: / Hold the cast key: / Sneak-cast: / Move N:" prefixes, a kit line, the aim line.
- Payloads (never on toggle/channel): cadence (3-move kit), heavy_hand (tap weakens, hold bursts), feint (tap
  blinds, sneak teleports behind), heavens_mark (aim + lightning). Demos for each. Tests: PressRulesTest.
- In game to check: hold timing feel (0.4 s), kit cooldown display between steps, mark ring visibility, aim with a
  bolt relic in a crowd.
- Remaining gaps: more resources (#20), per-entry scaling (#17), delivery parameters (#12), triggers and forms
  as data (#13 rest).

## rf226: healing over time and revive (mend, undying, revive)

Gap #11 of relic-powers/power-gaps.md (Jams: "Great, onto the healing over time and revive"). Not playtested. Format
in DESIGN.md (primitive list) and core.compose.Primitives.
- **core.compose.MendRules**: caps, perSecond / pulses, leftOn (health share, at least 1), withinWindow, validation.
- **effect.Mending**: mends in memory (entity UUID -> relic seed -> Mend), pulsed from ServerTickEvent once a second
  each, interrupt via LivingHurtEvent (LOWEST); undying in persistent data `RelicforgeUndying` (until, health),
  spent in LivingDeathEvent (HIGH, cancels; skipped in duels and for BYPASSES_INVULNERABILITY), 20 ticks grace.
- **effect.Revival**: LivingDeathEvent (LOWEST) records where and when players fell (not hardcore); souls every
  second; revive = PlayerList.respawn(p, false) then teleport to the spot (reviver's side if unsafe), health set,
  network.RevivePacket (protocol 57) closes the DeathScreen via ClientHooks.revived. Records drop on respawn,
  logout, server stop or after 300 s.
- Payloads (never on toggle/channel): renewal (allies, 0.6 over 10 s), respite (self, 1.2 over 12 s, interrupt),
  deathless (self, 10 s, 30%), guardian_angel (allies, 8 s, 25%), resurrection (point, 4 blocks, 60 s, 50%).
  Demos for each.
- Tests: MendRulesTest.
- In game to check: revive closing the death screen and the risen player's relics/inventory (keepInventory on and
  off), undying against a creeper blast and against arrows in a volley, renewal pulses with a friend.
- Next gap: more inputs (#19).

## rf225: senses and illusions (reveal, scry, decoy, images)

Gap #10 of relic-powers/power-gaps.md (Jams: "Onto the illusions and senses"). Not playtested. Format in DESIGN.md
(primitive list) and core.compose.Primitives. The nav `sense` primitive stays as it was: survey and waymark read it.
- **core.compose.IllusionRules**: caps, deflectChance (n / (n + 1)), imageOffset (shared by server and client so the
  image that breaks is the one drawn nearest the blow), validation.
- **reveal**: network.RevealPacket to the caster; **client.form.ClientReveal** keeps a creature sight and a block
  scan apart (tags resolved to a block set once); client.SenseRenderer scans and draws them with ore/life sense.
- **scry**: network.ScryPacket; **client.form.ClientScry** sets the camera entity, zeroes movement input, cancels
  attack/use and the hand, ends on sneak (pressed after it starts), hurt, time, death, range or someone else moving
  the camera. The server holds nothing.
- **decoy**: entity.Doppelganger gains a synced DECOY flag and `makeDecoy(hits)` (goals cleared: float, look at
  mobs, look around; only creature or projectile damage counts; saved as DecoyHits). effect.Illusions spawns it on
  the ground, copies gear, name and health, and lures mobs with the new effect.Allegiance.lure (a taunt hold).
  Max 3 per player. DoppelgangerRenderer skips decoys for Truesight.
- **images**: effect.Illusions keeps counts in memory, LivingAttackEvent (HIGH) cancels a blow at n / (n + 1);
  network.ImagesPacket (TRACKING_ENTITY_AND_SELF, StartTracking resend); **client.form.ClientImages** draws the
  player again per image in RenderLevelStageEvent AFTER_ENTITIES through the entity dispatcher (so shapes and
  forms show on images too). Protocol 56.
- Payloads (never on toggle/channel): hunters_sight (monsters 32, 15 s), deep_sight (ores 12, 20 s), hoard_sense
  (chests, barrels, shulker boxes 16, 20 s), clairvoyance (scry 8 s), sleight (decoy at your feet + 6 s
  invisibility), phantom_double (decoy where it lands, 2 hits), mirror_image (3 images, 20 s). Demos for each.
- Tests: IllusionRulesTest.
- In game to check: images in first person (AFTER_ENTITIES pose and lighting), scrying a spider/enderman, a skeleton
  shooting a decoy, decoys saved and reloaded, hoard_sense with a modded chest.
- Next gap: healing over time and revive (#11).

## rf223: mob control and shapes (taunt, pacify, tame, shape)

Gap #9 of relic-powers/power-gaps.md (Jams: "Great onto the next step"). Not playtested. Format in DESIGN.md
(primitive list) and core.compose.Primitives. Fear, confusion and puppets (charm) already existed.
- **core.compose.MobRules**: caps, NO_SHAPE (ender dragon, player, giant), `ignoredBy` / `ignores`, validation.
- **effect.Allegiance**: taunt and pacify as persistent-data holds (`RelicforgeTaunt` / `RelicforgePacify`: by, until);
  LivingTickEvent every 5 ticks re-aims taunted mobs, LivingChangeTargetEvent (LOW) refuses other targets / spared
  ones (support.Allies.of); striking a pacified mob ends it. tame: TamableAnimal.tame or AbstractHorse.tameWithName,
  hearts or smoke.
- **effect.Guises** (server, in memory) + **network.GuisePacket** (protocol 55) + **client.form.ClientGuises**: a
  stand-in LivingEntity per disguised player (never added to the level), fed position, rotations, crouch, swing,
  hurt and walk animation each frame, drawn in RenderPlayerEvent.Pre (LOW, skipped if a form or vanish already
  cancelled it). StartTracking resends. Cover blown per guise when you strike a creature that ignored you.
- Payloads (never on toggle/channel): challenge (taunt 6 s), war_cry (area 6, taunt 5 s), lull (pacify 30 s),
  beast_bond (tame 50%), wolfskin (wolf shape + 20% speed, 60 s), horde_mask (zombie shape, zombies/husks/drowned/
  zombie villagers ignore you, 90 s). Demos for each.
- Tests: MobRulesTest.
- In game to check: stand-in animation for small and large shapes (bat, spider, horse), a shape seen by a second
  player joining late, war_cry on a skeleton crowd, horde_mask at night.
- Next gap: illusions and senses (#10).

## rf220: items and inventory (steal, transmute, enchant, repair, give)

Gap #7 of relic-powers/power-gaps.md (Jams: "go"). Not playtested. Format in DESIGN.md (primitive list) and
core.compose.Primitives.
- **core.compose.ItemRules**: modes, slots, caps (give 16, enchant level 5 / 300 s, transmute radius 8), `into`
  tables (ids and #tags), `repaired`, validation including where each may aim (steal target; enchant and give self;
  repair self or allies).
- **effect.ItemWorks**: players only. steal (held: main hand then offhand, mob drop chance zeroed; pickpocket: the
  entity loot table with the player as killer, flag `relicforge_picked` in persistent data). transmute (scheduled a
  tick later; smelting recipes or the table; ItemEntity.setItem). enchant (NBT `RelicforgeLent` list: id, level, was,
  until; restored only if the level is still ours; stripped on toss, death drops, container close, logout; anvil
  and grindstone refuse lent items; inventory checked every second; tooltip line). repair, give.
- PowerExplainer: new `ItemName` argument (RelicItem.argument shows the item's own name); enchantment names from
  vanilla lang (ExplainAndDemoTest allows `enchantment.minecraft.`).
- Payloads (never on toggle/channel): pickpocket, snatch (35%), flame_imbue (Fire Aspect II 20 s), warding_weave
  (armour Protection II 30 s), mending_light (allies, 10%), quiver (8 arrows). Motifs on kill: crucible (smelts the
  drops), midas (30%: flesh, bones and iron to gold). Demos for each.
- Tests: ItemRulesTest.
- In game to check: pickpocket on villagers and wither skeletons, a lent Fire Aspect sword put in a chest / ender
  chest / dropped, crucible on a cow, snatch on a player with PvP off.
- Next gap: mob control and shapes (#9).

## rf218: weather and time of day (sky primitives)

Gap 7 of relic-powers/power-gaps.md (#6 in its table; Jams: "Onto the next"). Not playtested. Format in DESIGN.md
(primitive list) and core.compose.Primitives.
- **core.compose.SkyRules**: weather words, times of day (dawn 23000, noon 6000, dusk 12500, midnight 18000),
  `nearest` / `next` moments, the eased `sweep`, `target`, validation (via AxisJson).
- **effect.SkyWorks**: game rule `relicforgeSkyPowers` (registered from RelicForge via `init()`); players only;
  weather in the Overworld only (setWeatherParameters with a timer a second past ours, then the old flags and what
  was left of the old timers); time in any dimension without fixed time, set on every level like /time (3 s eased
  sweep, hold by re-setting each tick, then back to `natural + elapsed` so the day count and moon come out right).
  Lets go when the weather flags or day time drift from what it set (commands, sleeping). One call per game tick.
  Actionbar messages when it can't (rule off, no weather, no sun). Cue: a spark column, ring and sound on a change.
- Payloads (tag sky, never on toggle/channel, `target: self` so they fire on cast): rain_call, clear_skies
  (Uncommon), stormcall, eclipse (midnight held 30 s), dawnbreak (lasting shift to dawn) (Rare). Demos pair
  stormcall with Squall and eclipse with Nocturne.
- Tests: SkyRulesTest.
- In game to check: eclipse sweep smoothness and the return, sleeping during a hold (should let go), weather
  restore after rain_call when it was already raining, multiplayer with the rule off.
- Next gap: items (#7).

## rf213: modifiers and boons as rules (tweaks, data boons)

Gap 6 of relic-powers/power-gaps.md (Jams: "Continue with the next step"). Not playtested. Format in DESIGN.md
("Tweaks", "Boons as data").
- **AxisEntry** gained `tweaks` (List<ProfileModifier>) and `boon` (Boons.Spec, data boons' numbers); AxisJson
  reads, writes and validates both (unknown stats, negative multiplies, DataBoons.problem for boon entries).
- **core.compose.RelicTweaks**: a relic's entries' tweaks as a rule book, merged first in CastProfile.of,
  EffectProfile.of and RoleProfile.of; PowerExplainer.tweakLines lists them under modifiers.
- **core.role.Boons**: `get` falls back to data boons (installed with the pool in RelicContent.install, defaulting
  to the mod's own); `isData`, `dataIds`; `ids()` stays the built-in boons.
- **core.role.DataBoons**: held kinds (attribute, resist, mob_effect on self/allies), interval-only rules (Jams:
  reactive triggers stay with reactive relics), `scales`, `held()` (2 s renewals, 13 s for status effects, the
  `held` flag that EffectPrimitives reads to stay quiet and skip the support buff).
- **role.DataBoonService** (from BoonService.tick, every second): keeps each data boon's effects up and runs its
  interval rules through ArtifactRules.runRule (own cooldown per rule key).
- Content (weight 3-4, demos): modifiers overcharged (+30% damage, +50% cooldown), featherweight (-40% cost, -20%
  damage), broadened (+40% radius, -20% damage; areas); boons stoneskin (armour and toughness, Stamina),
  sanctuary (you and allies take 10-20% less damage), regrowth (heals every 4 s).
- Tests: RulesAsDataTest.
- In game to check: stoneskin's armour bar coming and going with the relic, sanctuary on a friend, no particle
  spam from held effects.
- Next gap: weather and time (#6), then items (#7).

## rf209: damage rules and links (resist, guard, link)

Gap 5 of relic-powers/power-gaps.md (Jams: "Disable wind by default and move to the next gap."). Not playtested.
Vocabulary in core.compose.Primitives and DESIGN.md; typos are load errors (DamageRules.problem via AxisJson).
- **core.compose.DamageRules**: damage words (families, the mod's damage types, ids, #tags), `multiplier` (immunity
  wins, resistances multiply, weaknesses add, cap 2x), `carry` (a share moved to a carrier, never killing it when
  it mustn't die), `splitShares` (90% cap), ranges.
- **effect.DamageLinks** (in memory, cleared on death/logout/stop): resist (LivingAttackEvent cancels immune blows
  with a soft chime; LivingHurtEvent scales the rest), guard and link on LivingDamageEvent LOW (guard first, then
  the caster's split links, then echo), a `moving` flag so moved blows aren't moved again, TETHER visual along each
  moved blow. Bypasses-invulnerability damage is never touched. Enemies take moved damage as indirect magic from
  the caster (kill credit); allies as plain magic.
- EffectPrimitives: resistances only on you/allies, weaknesses only on valid targets, guard only on allies.
- Payloads (weight 3, demos): emberskin (immune to fire, self), stormproof (60% less lightning and explosions,
  allies), brittle (35% more melee and projectile damage on the target), bodyguard (take half your allies' blows),
  pain_split (40% of your blows land on what you hit), soul_chain (area: echo-link, 50%).
- Tests: DamageRulesTest.
- In game to check: emberskin in lava (no flinch), bodyguard with a friend at low health (never dies),
  soul_chain kill credit and drops, pain_split on a skeleton while taking arrows.
- Next gap: modifiers and boons as rules (#13, #18).

## rf206: elements as data (a datapack can add an element)

Gap 4 of relic-powers/power-gaps.md (Jams: "Continue with the next gap"). Not playtested. Format in DESIGN.md
("Elements as data").
- **core.element.ElementSpec**: the optional `element` block of an element's JSON (like, name, color, damage_type,
  particle, look roles, cast/impact sounds, stack prefix/noun), a new AxisEntry component (`withElement`), read and
  written by AxisJson; validation in `ElementBook.problem` (like must be built in, known damage kind and particle
  names, #RRGGBB, unknown fields refused, a built-in can't be like another).
- **core.element.ElementBook**: the live table, installed with the pool in `RelicContent.install` (server and client,
  defaults to the mod's own pool until then). `base(id)` = the built-in element whose behaviour applies; `color`,
  `damageType`, `name`, `stackPrefix`, `stackNoun` = what shows. The colour/damage/marks tables moved here from
  VisualProfile, PowerExplainer and EffectProfile (which now delegate).
- **Switch sites routed through base()**: ElementStyle (of/index; walls and spikes use the like's stone), ElementLook
  (like's recipe with the block's particles and sounds swapped in), VisualProfile motion/sparkle, RiteContext
  (hasElement/leadElement, so every rite), Calamities.lean + Starfall nouns + Blight spread, SignatureGenerator +
  SignatureParts (tenets, names), payoff `suits:`, FlightStyle, WingRig, BodyScale, VeilForm, GasCloud, ShellShape,
  LiquidShape, GroundMotion, KinesisRules, DuelRules, MartialRules, Volatility, alchemy Elements, boon riders
  (RoleLoadout, BoonService, explainer rider lines), ReactiveService, Blight pools, StarfallFx/TideFx, Verdant,
  Starfall/SecondSky element checks. StatBook: an element power stat feeds every element like it (`ElementBook.kin`).
  Names: RelicComposer and RelicItem.entry fall back to the element's name, ArtifactNames too.
- **Wind** ships as the example: element JSON with words and a block (like force, pale mint, wisp/puff/twinkle,
  phantom flap and sweep sounds, "Gusting Windburn"), lang `relicforge.element.wind`. Not in Stats.ELEMENTS, the
  guide's element wheel, artifact `*` materials or the workshop essence pool (those list the built-in thirteen).
  rf207: off by default (Jams): weight 0, so it never rolls; a pack enables it by overriding element/wind.json with a
  weight (10 matches the others).
- Tests: ElementDataTest (pack element via PoolLoader, leanings, naming, wind, typos, round trip). RankTest's siege
  engine check now compares the like.
- In game to check: a wind relic's particles and sounds, a datapack element loading on a dedicated server and its
  client (colours arrive with the synced files), force_power raising wind damage.
- Next gap: damage rules and links (#5: resist or immune by damage type, redirect, shared health).

## rf205: the Blight's Works, step 1 (block set v3, Throne/Crucible/Spire restyled)

Build order step 1 of project file blight/blight-works-design.md (Jams answered 26A-48A). Not playtested. Pictures
from the real models and textures: project files blight/works/rf205/ (blocks, blocks_in_use, work, throne,
throne_wall, crucible, spire, textures).
- **14 new blocks** (tools/gen_blight_works_blocks.py draws textures, models, blockstates, items): plating (connected),
  ribbed pillar (axis), chitin stairs/slab/wall (the old 16 px chitin, now `blight_chitin_small`), truss (open,
  inner faces so the far braces show), strut (thin post, axis), gantry (grate, top/bottom like a trapdoor), conduit
  pipe (6-way, joins pipes, floor conduits and the solid face of any `blight_` block, with a flange; pulse animated),
  membrane (translucent pane, all tinted), glyph plate, grille (vent, light breathing, animated), lens (crystal in a
  cradle, light 12), rotor (axle + a ring a block entity draws turning; neighbours across its axis counter-rotate).
  Lit parts carry `BlightBlocks.ASPECT` and are in the colour handler via `ModBlocks.blightAspected()`.
- **Nacre**: pale bone-gold straight in the base textures (glyphs, rivets, inscriptions), never tinted, so the
  arcane reads apart from the Hive's light.
- **Chitin v3**: big quiet 32 px plates; **comb v3**: one cell in four full of light, one sealed with nacre wax.
- **client/blight/TiledModel** (wraps baked models in ModifyBakingResult): LARGE (32 px chitin over 2x2 blocks by
  position), GLYPH (one of 16 glyphs per block, hashed from its position, so a wall reads as writing), CONNECTED
  (plating: a 4x4 sheet of place-across x place-down cells; like neighbours on a face join in panels of up to 3x3 on a
  fixed grid, core/blight/Panels, so every panel has its frame and a lit boss/seams/node pattern).
- **Finish** (core/blight/Finish): ThronePlan/CruciblePlan/SpirePlan `.finish(x,y,z)` says what a SHELL block is made
  of; Holds (Throne marks, FINISH byte codes), Crucibles.grow and Convergences.rise place `BlightBlocks.finish(f,
  aspect)`. Throne/Crucible: plated floor, plated wall faces with a glyph band at y 2, ribs as ribbed pillars, ceiling
  arms plating over truss, chitin unseen and on ceilings. Spire: plated ground ring and base hall, glyph band, corner
  pillars, pillar core (its tower stays Hegemon lattice). `BlightBlocks.fabric` (what falls in a Hold's collapse)
  includes the new blocks. Lattice also got inner faces.
- **Offline renders**: tools/blight_works_preview/scene.py is a small z-buffer renderer of real block models
  (vanilla's from client-extra.jar), knowing tints, culling, TiledModel cells and the rotor ring;
  works_render.py (contact sheets + a stand-in Work) and plans.sh (Throne, Crucible, Spire from the core plans).
- In game to check: plating panels on curved walls, membrane translucency sorting, rotor ring lighting, pipe flange
  on non-full faces, how busy plated floors read at distance.
- Next: step 2, the Hive plan with the Apex, Siphon and Foundry.

## rf208: the Blight's Works, step 2 (the Hive plan: Apex, Siphon, Foundry)

Build order step 2 of project file blight/blight-works-design.md. Not playtested. Pictures of whole Hives on made-up
rolling land, from the real models and textures: project files blight/works/rf208/ (s10_, s60_, s200_ = strain;
hive, apex, siphon, foundry, plinth = the Apex's plinth cut open round the Heart).

- **The plan (core/blight/works, pure, tested in HivePlanTest).** `HivePlan.plan(seed)` (seed = the Hive's id): a
  symmetry order (3, 5, 6 or 7), a proportion and a turn. Every polygon is drawn with `Shape.fit` so a triangle and a
  heptagon cover about the same ground, and `Shape.rim` so walls are closed. Works are `Shape`s of `Part`s (CUT and
  AIR clear ground, FILL fills under a terrace, the rest are blocks), relative to their terrace floor.
  - **Apex** over the Heart: an apron, a sealed polygonal plinth (pillars on the corners, glyph band, grilles low,
    comb ring in the floor; the Heart's own cell is left alone), then a spine narrowing and turning as it climbs,
    banded plating / truss / membrane with grilles every 7 and a pipe up its core. Height `24 + strain` (steps of 4,
    up to 96); a gallery tier every 20 strain (up to 4); the Crown at 50 (rotors, lens, leaning prongs), a halo at 96.
  - **Siphon** on spoke 0: a terrace with a lined bore 10 deep to a comb pool, leaning pylons to a collar, rotors, lens.
  - **Foundry** on the spoke opposite: a ring frame of pillars with lenses, walls with membrane windows open toward
    the Apex, a glyph print bed, a gantry ring, a rotor print head over the bed.
  - **Conduits** (`HivePlan.conduit`): pipe cells from the apron's edge to the terrace's edge, every cell touching the
    last, climbing in vertical steps. `HiveLayout` sets the plan on land: terrace height = median ground under it.
- **The builder (blight/HiveWorks).** Every 10 ticks per loaded Hive: starts the next Work when `HivePlan.mayStart`
  allows (Apex at once; Siphon once the Apex has stood; Foundry once the Siphon has and food >= 8), then sweeps each
  Work's cells bottom up (12 blocks set, 400 cells looked at, per step). A missing block goes up as truss first, then
  becomes what it is; CUT/AIR clear only natural ground (AIR also the Works' own leftovers), FILL only empty space.
  Never touched: the Heart, seals, knots, cocoons, block entities, the unbreakable, and the Hold's shaft under the
  Heart (`Holds.inShaft`). A sweep that sets nothing means the Work has stood; health = share of its blocks right at
  the last sweep. It keeps sweeping, so broken blocks grow back. Conduits: struts down to the ground under them, a
  trench over them. When the strain changes the Apex's shape (`HivePlan.apexStage`), what the old shape had and the
  new hasn't recedes. Nothing is logged per block: cells are recomputed from the plan (cached per Hive).
- **Jobs (every 40 ticks)** while a Work has stood and health >= 0.85 (`HivePlan.READY_HEALTH`): the Siphon gives the
  Hive 1 food every 4800 ticks (ground particles rising up the bore); the Foundry, every 2400 ticks, if fewer than
  `printCap(strain)` (6 + strain/8, up to 20) of the Hive's creatures are within 48, prints one over 200 ticks (light
  building up the bed) of a kind it has eaten (else zombie/spider/skeleton) and blights it.
- **Hives.java.** Hive saves its Works under "Works". New Overworld Hives grow on the surface (dry, firm, not too
  steep, nothing built near; `surface()`), the Heart on the ground with no cave hall; other dimensions keep cave
  pockets, and existing cave Hives get their Apex rising out of the rock. `raise()` is gone (old Hives' raised blocks
  still come down with them). On collapse the Works recede top first with the veins; the receding loop now removes
  any Works block (`HiveWorks.works`).
- **Debug.** `/relicforge blight works` builds the nearest Hive's Works now as far as it may have them;
  `/relicforge blight hives` lists each Hive's Works and their health.
- **Offline.** `HIVE_ONLY=1 tools/blight_works_preview/plans.sh <out dir> 20 <seed>` dumps whole Hives
  (PlanDump "hive" mode lays them on rolling land as the builder would) and draws them (hive_render.py).
- **Not done yet / to watch in game:** tuning (Apex height per strain, Works distance; the design says Works sit at
  fractions of the territory radius, this uses a fixed gap), the Apex on steep ground (the apron cuts in), trees cut
  at the terrace leaving canopies, and sweep cost on a full-height Apex. Next: step 3, Tenders.

## rf210: the alchemy minigames polished (Mortar, Crucible, Alembic up to the Sealing Bench)

Jams (2026-10-10): the alchemy minigames lacked polish; bring them up to the sealing station. Not playtested.
GIFs played by a ghost on the real drawing code: project files alchemy/polish/ (grind, steep, distil).
- **Scenes** (core/alchemy/scene): `MortarScene`, `CrucibleScene`, `AlembicScene` on a shared `LabScene` own their
  game and its animation and draw on a guide `Canvas`, so the screens (client/alchemy Grind/Steep/DistilScreen, now
  thin: input, sounds from the scene's `cues()`, `LabScreen.drawScene` through `GuiCanvas.fills`) and the offline
  preview draw the same thing. `tools/ui_preview/lab_preview.sh <grind|steep|distil> <frames> <step>` renders one to
  a GIF (ICONS=<folder of vanilla item pngs from client-extra.jar>). The Sealing Bench is unchanged.
- **Mortar**: the reagent's own item sits in the bowl and breaks up; powder tinted per reagent, darkening as it
  scorches, smoke past the band; a pace gauge up the bowl's side (slow/steady/brisk/wild); the dial has a gold heart
  (`GrindGame.PERFECT` 0.35 of the band: a tip there is perfect, score 1), chimes entering the band and the heart, a
  word under it (Still coarse / Ready / Perfect! / Too fine / Scorching!); tips pour into a dish on the bench, a layer
  per reagent, named as they land. Report: perfect tips, steady pace (`steadiness()`).
- **Crucible**: the next reagent waits at its bloom on the wheel; window brackets with a gold heart, the pointer
  trails and lights inside it, chimes entering; drops fly in and splash in the bloom's colour. A perfect drop
  (`SteepGame.PERFECT`) flashes gold and knocks the foam down by `PERFECT_CALM` 0.2 (other drops still add 0.06).
  Riveted pot reddens and rattles past `FOAM_WARN` 0.75; a boil-over spills over the rim with steam. Next reagent
  shown at the top right. Report: perfect drops.
- **Alembic**: brick furnace, copper-collared glass belly, a water cooler the arm coils through with beads running
  along it, a sight glass at the spout, a strip of the last 37 drips with a tick at each swap, three steps ticked off
  (heads to waste, heart to flask, cut the tails), thermometer and lever marked with the steady flame
  (`DistilGame.STEADY` 0.55 up to BUMP), the flask glints while catching clean heart; once the run passes the heads
  and tails, the Run meter marks where they were. Report: each cut on time / early / late by how much
  (`cutIn()`, `cutOut()`). Panel 230 tall.
- Tests: `LabScenesTest` (perfects, pace, cuts, and each scene played through inside its panel with every key in lang).

## rf211: the Blight's Works, step 3 (Tenders)

Design: project file blight/blight-works-design.md section 8 (answers 44A-48A). Not playtested.

- **Core (core/blight/works/Tender).** Five kinds (Mender, Lancet, Porter, Seer, Sealer) with health/speed/damage;
  rules: `awakeCap(strain)` 24 rising to 48, `seers(strain)` 2 to 6, Lancet `strike(strain)`, swarm reach 16,
  assembly 6, unfold 20 ticks, beat 40 ticks; `sleeper(seed,x,y,z)` lays about 1 in 13 plating cells as sleepers;
  `swarmKind(i)` is 7/10 Lancets. Bodies as oriented boxes: `body(kind, pose)` (core, wedge carapace, n petal legs with
  lit seams that lie as a flat star of radius 0.44 when folded, one tool per kind) and `construct(arms, walk, beat,
  attack)` (the Warden-sized construct). TenderTest covers caps, the sleeper rate, swarm mix, the folded body lying
  flat, the construct's height.
- **Sleeper block (blight_sleeper, BlightSleeperBlock).** A plating panel with an ARMS 3..7 property, its seams lit as
  a star (tools/gen_blight_tenders.py draws textures, models, blockstate). Drops nothing; breaking one kills the
  Tender in it. HiveWorks lays sleepers where `Tender.sleeper` picks a PLATE cell; `HiveWorks.same` counts a sleeper
  as plating/glyph/chitin. Hives log sleeper positions (`Hive.sleepers`, saved) and how many their Works were laid
  with (`sleeperTarget`).
- **Entity (BlightTender).** Half a block, climbs walls (WallClimberNavigation), synced kind/arms/colour/fold/face/
  carried item/act/cling. Unfolds out of its wall face (fold 1) and folds into the nearest plating/glyph/chitin wall
  with an open face (fold -1), which becomes a sleeper. Seers cling under ceilings. Tasks are not saved: after a
  reload a Tender goes idle, then home.
- **Behaviour (blight/Tenders, from Hives.tick every 40 ticks; `think` every tick).** Once a Work has stood the builder
  no longer places its missing blocks: it reports them (`Tenders.repair`) and a Mender walks over, sets truss, then
  the block. A hole with a player within 24 gets a Sealer (resin) first; six or more holes together with someone near
  get a plug of six folded Tenders. Noticed players (a Seer sees them for a second, they break a Works block, hit a
  Tender or the Heart) get every sleeper within 16 opened at once, Lancets first, then 4+strain/20 Lancets (up to 12)
  kept on them; Lancets dart, strike, dart away, and mark the player (Glowing plus persistent data
  `relicforge_blight_marked` until a time, for step 4's turrets). Six Lancets on one player at strain 20+ fold into a
  construct (BlightConstruct, 8 health per part; broken, half its parts come back as Lancets). Porters fetch items
  left lying in the territory (a dead player's too) and, every 1200 ticks, one stack from a chest no player is within
  16 of; salvage crews: a Mender takes apart a creature that died in the territory (not the Hive's kill), a Porter
  carries the remains to the Apex (food for the Hive). The Foundry prints a sleeper or a missing Seer every
  FOUNDRY_EVERY/2 and a Porter carries it out. Tenders stuck on a gap ask for a bridge of gantry over the air, which
  comes apart into Menders after 1200 ticks. On collapse Tenders fall apart, sleepers recede, the hoard drops.
- **Simplified for now:** the Index does not exist yet (step 5), so delivered items go to the Apex's hoard
  (`Hive.hoard`, saved, dropped at the Heart when it dies). Bridges are straight gantry runs. Holds and the Crucible
  get no Tenders yet.
- **Client.** TenderRenderer/ConstructRenderer draw the core boxes (cutout chitin, eyes for the light, translucent
  membrane), the fold swinging from the wall face to standing, a Porter's load in its cradle.
- **Debug.** `/relicforge blight tenders` reports the nearest Hive's Tenders; `... tenders swarm` has it notice you;
  `... tenders <kind>` wakes one beside you. `/relicforge blight hives` includes the report.
- **Offline.** `tools/tender_preview/render.sh <dir>` writes tenders.png (unfold, kinds, poses), construct.png,
  sleepers.png from the same core boxes. Pictures in project files blight/works/rf211/.

## rf212: Blight fixes from Jams's first look (blocks, water, sun, wool, lag)

Not playtested. Jams's screenshots didn't reach the thread, so the strut and membrane fixes are from his descriptions.

- **Glyph plates:** the outer corners of each glyph were cut on the diagonal (transparent in a cutout model); now square.
- **One beat (client/blight/BlightClock):** animated block textures count client ticks from the last resource load, so
  the clock counts the same way. Creatures' light, steps (BlightRig), Tenders, constructs and Hegemons beat on it, with
  no per-Hive offset any more. Pipe, grille and vein glows are now 20 frames x 2 ticks = 40 ticks, shaped like
  `Rot.beat`'s swell (tools/gen_blight_blocks.py `swell`).
- **Struts join up (BlightStrutBlock LO/HI = join/cap/foot):** the shaft runs on into the next strut, a collar where it
  ends in air, a collar and flange where it meets a block. The old model's collars had no end faces. Models:
  blight_strut_shaft/cap_lo/cap_hi/foot_lo/foot_hi; lo/hi = down/up, west/east, south/north (blockstate turns).
- **Lens `hanging`** (turned over, x 180). Used for the Foundry print head's lens and under the Apex galleries' tips
  (gallery tip: a lens at the walkway's end, strut x2 under it, then a hanging lens). Before, the lens floated a block
  over a bottom-half gantry and the struts hung in the air. Part.LENS_DOWN.
- **Membranes are whole blocks** (translucent, faces between membranes skipped). As panes they came apart wherever the
  Works' polygon walls step diagonally. The old pane models are gone; the texture lost its edge bars so it tiles.
- **Water:**
  - The thin Works blocks (truss, strut, gantry, pipe, lens, rotor) are `forceSolidOn`, so water no longer washes
    them away. That was the pipe break-and-rebuild loop.
  - `HiveWorks.ground` counts the water's surface as ground, so a Work in a river gets a chitin dam under its terrace.
  - CUT/AIR cells below the terrace pump water out.
- **Blighted undead don't burn:** `Blight.onTick` clears the sun's 8 s of fire before it does damage. Fire from blocks,
  lava or a recent attacker is kept.
- **Blighted sheep lose their wool** (sheared, and it won't regrow). The fleece layer can't follow mangling.
- **Lag** (project file blight/blight-performance.md has the research on Sculk Horde, Spore and SRP, plus next steps):
  - **BlightLoad tiers** by the server's average tick time: x1, 0.5, 0.25, 0.1 of builder, vein and print work, and
    fewer Tenders and creatures. `/relicforge blight load [0-3|auto]`.
  - **Hive work staggered** by Hive id.
  - **Hives idle** with no player within 160 blocks.
  - **Stood Works sweep** at 1/8.
  - **HELD_CAP:** 60 blighted creatures per Hive.
  - **`Blight.get` cached** per entity until its tag is replaced.
  - **BlightLayer level of detail:** at 24/56 blocks, with 16 full-detail creatures per frame.
- **Pictures:** project files blight/works/rf212/ (blocks.png, foundry.png).

## rf214: Blight Works step 4, the defences

Not playtested. Design section 7, Jams's answers 40A-43A (all eight defences; fire only once the Hive has noticed you;
sentries are constructs; the Ward must fall before the Heart, and a seeing Crown makes the defences sharper).

- **Where they stand (core HivePlan, pure; Part WARD/TURRET/MORTAR/PORT/THORN/TETHER):**
  - **Ward pylons** on the corners of the Hive's polygon, 1.5 blocks out from the plinth (`wardPylons`): pillars, the
    lit core at y3 (`WARD_CORE`), a pillar, a lens turret on top at y5.
  - **Shield wall** between neighbouring pylons (`wardWall`, every cell touching the last), y0-4. Raised at runtime,
    not part of the Work.
  - **Thorn field:** a checker of thorn cells (`thornCell`) round the Ward, in the apron and in a new 3-block levelled
    ring beyond it (`THORN_FIELD`; the Works' sites don't move). Also a band inside every Siphon and Foundry terrace rim.
  - **Galleries' tips:** a mortar or a sentry port in turn round the spine (was a lens).
  - **Crown prongs:** turrets (was lenses). The Crown's own lens (`crownLens`) is what sees.
  - **Tether posts** on every 9th conduit cell on a level run (`tether`), in its trench.
  - `HiveWorks.SHAPES = 2`: Works laid out before this are raised again by the builder, so old Hives get them.
- **Numbers (core Defence):** tells are fixed floors; strain adds damage and health only.
  - Turret: 40 range, 24-tick charge, aim held for the last 8.
  - Mortar: every 110 ticks, 44 reach, 44-tick flight, 2.6 ring.
  - Thorn: flares 14 ticks, spiked 16, rests 30.
  - Tether: 12 reach, 30-tick spin-up, holds 3-5 s.
  - Sentry: reprinted every 400 ticks.
  - Pulse: every 8th beat, counting up on the 3 before, hits only grounded players not behind cover.
  - Static: Crown reach 48, holds 50 ticks.
  - Bodies (sentry, turret head, shard) are boxes like the Tenders'.
- **blight/Defences (runtime, every tick for a Hive near a player):**
  - **Ward:** pylons up count; shields grow 10 blocks a second between standing pairs, and fall where a core is down.
    Ward cores' block entities link beams to the next core (WardRenderer). `Hives.refreshWard`: the Heart is WARDED
    while its Lord is by it (`lordWards`) or any pylon stands; the struck message says how many.
  - **Turrets** (BlightTurretBlockEntity, synced): lock on with line of sight, track (break line of sight and they let
    go), hold aim, then hitscan beam. They lead the shot (aim where you'll be) when the Crown sees you or you carry
    Tenders.MARKED.
  - **Thorns:** `stepOn` while noticed → flare → spiked (stalagmite damage, a hop) → rest, via scheduled ticks.
  - **Tethers:** spin (blockstate `spin`, a hum), then a BlightFilament roots you (ROOTED). Hit its knot to cut it;
    it snaps when the post breaks or you get away.
  - **Mortars:** BlightShard on a fixed arc (`Defence.arc`); its renderer draws the landing ring and a closing ring;
    bursts in a ring.
  - **Ports print BlightSentry** (FlyingMob): it circles its port, chases the noticed it can see, marks them, zaps them,
    notices players itself, and docks after a minute idle. Its Hive dying kills it.
  - **Pulse:** heartbeat and spine light on the counts, then a particle ring running out over the field and land.
  - **Static:** ModEffects.BLIGHT_STATIC from a Crown that sees you. CastingService ticks cooldowns every other tick
    while it holds; the client draws grain (StaticOverlay).
  - `Tenders.noticed(h)` is the target list. Players count if within max(territory, 48) of the Heart, up to 128 above.
  - None of the defence blocks drop anything. The shield is unbreakable, and the Hive's own creatures pass through it.
- **Debug:** `/relicforge blight defences` reports; `... defences notice` (survival) has the Hive notice you;
  `... defences pulse` brings the Pulse on the next beat.
- **Offline:**
  - `python3 tools/gen_blight_defence_blocks.py` generates the textures and models.
  - `tools/blight_works_preview/defences_render.py <dir>` renders defences.png and ward.png.
  - plans.sh's hive pictures now show pylons, shields, thorns and tethers.
  - tender_preview writes defences_bodies.png.
  - Pictures are in project files blight/works/rf214/.
- **Not in step 4:** the Apex's climbing helix (answer 39A) is still to come; Masts' turrets come with step 5.

## rf215: struts join conduits; conduits plug into their Works

- A strut under a conduit pipe now runs straight up into it (`BlightStrutBlock.end` treats a pipe as JOIN) and the pipe
  puts an arm down to meet it (`BlightPipeBlock.joins` accepts a strut end-on). No more flange cap under the pipe.
- `HiveLayout.conduit` runs each end of a conduit on (`onward`, up to 24 blocks) across the apron and the terrace until
  it touches a built block of the Apex or its Work, so pipes no longer stop a block or two short. Tested in
  `HivePlanTest.conduitsPlugIntoTheApexAndTheirWork`. Existing Hives fill the new cells in as repairs.
- Preview (`tools/blight_works_preview/hive_render.py`) links pipes and struts the same way. Pictures: blight/works/rf215/.
- Not playtested.

## rf216: Blight Works step 5 (Refinery, Index, Mast, conduit pulses)

Design: /mnt/project-files/blight/blight-works-design.md section 3 (answers 26A-48A). Not playtested.

- **Plan** (`HivePlan`): `Kind` gains REFINERY, INDEX, MAST, built in that order after the Foundry
  (`mayStart(kind, stood, food)`: food 12, 16, 20). New sites go on the spokes left, then between spokes, as far out
  as needed to stand clear (`siteRadius` per kind). Siphon and Foundry keep their old places.
- **Shapes**: `refinery` (membrane tank, rotor agitator, vent stacks), `index` (glyph cloister, comb shelves, arcade,
  court with membrane cases; gate beside the conduit's face), `mast` (open truss column with a conduit core, legs,
  lens crown, turrets on prongs).
- **Jobs** (`HiveWorks`): the Refinery doubles the builder's pace while it stands, a quarter once broken
  (`buildPace`); the Mast adds `MAST_REACH` (24) to the territory (`Hive.radius`), starts Convergence filaments from
  its lens, and a broken Mast keeps its Hive out of Convergences; the Index is where Porters take what they carry
  (`indexCourt`), breaking a shelf spills 3 stacks of the hoard (`Tenders.onBreak`), and while it is broken the Hive
  forgets what it ate (`Hive.remembered`, used for Amalgam parts).
- **Conduits**: a cut pipe (seen by the sweep once a Work has stood) sets `Work.cut`: no job, its defences dark
  (`parts` skips it), shown as "(conduit cut)" in `/relicforge blight hives`. Menders mend it as usual.
- **Pulses**: `blight/Flows` sends `BlightFlow` entities along each standing Work's conduit (core `Flow`: path maths
  and the collar body) in the way it flows (in from Siphon and Refinery, out to the rest); some carry a block. They
  fizzle at a cut. Only near players, not saved. `client/blight/FlowRenderer`.
- `/relicforge blight works all` feeds the Hive enough for every Work, then builds them.
- Pictures: blight/works/rf216/. Previews: PlanDump writes `# site` lines; `tools/blight_works_preview/works5_render.py`
  renders the three new Works close up; the pulse bodies are on the tender_preview defences sheet.
- Left for step 6: specimens in the Index's cases, Works reacting to players, taking player blocks.

## rf217: Blight Works step 6, part 1 (Salvaged parts, specimens, the hush)

Design: /mnt/project-files/blight/blight-works-design.md section 6. Not playtested.

- **Salvaged stage** (`Strain.SALVAGED`, `SALVAGED_PLATE`, `SALVAGED_SPECIMEN`; `Rot.salvage`): past Hollowed, the
  skin drains to grey, every cell is cut free of the next, most cells harden to bevelled plate in the block set's
  tones, seams light where plate meets skin, nacre rims at cut edges and glyph part numbers on the largest plates.
  Amalgam parts use it (`ClientBlight.skin(id, stage)` overrides the skin stage for one entity).
  Preview: `tools/blight_salvage_preview/render.sh`. Picture: blight/works/rf217/salvaged-parts.png.
- **Specimens**: `blight_specimen` block (membrane case with a block entity, `SpecimenRenderer` draws a slowly turning
  Salvaged copy of a creature inside). The Index's court cases are now GLYPH / SPECIMEN / MEMBRANE / PLATE
  (`Part.SPECIMEN`). Every 200 ticks `HiveWorks.specimens` fills empty cases: effigies of players who died in the
  territory first (name, skin, armour; `Hive.effigies`, last 3, saved), then creatures it ate.
- **The hush** (core `Notice`): when Tenders newly notice a player (at most every 2 minutes per Hive),
  `HiveMind.hush` stills the whole Hive for 4 seconds: mobs and Tenders freeze, rotors stop (`ClientHush`, packet
  `BlightHushPacket`, protocol 53), pulses and defences pause, then a bass chord and heartbeat, everything targets the
  player and the machinery runs 1.6x fast for 30 seconds. The Foundry also prints something the player's size
  (`studyPrint`).
- Left for step 6: Porters taking player blocks, rendering creatures apart, bodies in the machinery, borrowed sounds,
  glyph writing, printed copies of players.

## rf219: Blight Works step 6, part 2 (taking, echoes, rendering, bodies, copies)

Design: /mnt/project-files/blight/blight-works-design.md sections 2 and 6. Not playtested.

- **It hates what you build** (`blight/Echoes`): every block a player places in a territory with Works is logged
  (`Hive.placed`, saved). Every 8 seconds up to 2 Porters go for logged blocks no player is within 12 of
  (Tenders' TAKE task): they work it loose, lift it out and carry it to the Index's court (into the hoard). Chests
  with things in them are left to the stealing task.
- **It reads and listens**: signs it takes and books it hoards give it lines (`Hive.read`); footsteps, chest lids,
  doors, gates and villagers give it sounds (`Hive.heard`). Core `Echo`.
- **Borrowed sounds**: now and then a Work block by a player replays one, slowed and doubled a fifth up.
- **Writing**: now and then, for one beat, a glyph wall by a player resolves into text cut up from what it read, or
  a player's name (`BlightWritingPacket`, protocol 54; `client/blight/ClientWriting` draws it in nacre, letters
  turning from the enchanting alphabet into real ones and back).
- **Rendering**: remains go to the Siphon (or the Refinery) instead of the Heart; there a `BlightRendering` entity
  takes the creature apart over the bore: lifted on threads, opened into an exploded diagram, pieces filed away
  (limbs, head, body), a chime per piece fading out (core `Rendering`, `client/blight/RenderingRenderer`, any model
  via `ModelAnatomy`). Players who die in a territory are rendered there too.
- **Bodies in the machinery**: `blight_body` (plating with a body BE, reusing the specimen BE) lines the Siphon's bore
  and the Foundry's frame (`Part.BODY`; `HiveWorks.SHAPES` 3 rebuilds old Works). Each holds one of what the Hive
  ate, sunk half into the wall face, Salvaged structural, breathing on the beat.
- **Printed copies**: the Hive learns where players walk, mine and stand (core `Pattern`); a player who dies there
  takes their pattern into their effigy, and later the Foundry prints a `BlightCopy` of them: their armour, a
  Salvaged default-skin body, walking their route, swinging at where they mined, standing where they stood. Never
  attacks. It comes apart when its Hive dies.
- Fix: player effigies in specimen cases now get the Salvaged look (player renderers carry the Blight layer).
- `/relicforge blight echo render|write|sound|copy|take` shows each on demand.
- Pictures: blight/works/rf219/ (rendering-apart.png, bodies-in-walls.png), from `tools/blight_salvage_preview/render.sh`.
- Step 6 left from the design: echoes of villages and replicas of player builds (both lean on step 7's takeovers).

## rf221: printed copies fight; Blight Works step 7 (taking over places)

Design: /mnt/project-files/blight/blight-works-design.md section 3 "Taking over places" (answer 30A) and section 6
"Echoes". Not playtested.

- **Printed copies fight** (Jams): `BlightCopy` attacks players near it or who strike it (not creative), with what the
  player held when they fell (effigy "Hand"/"OffHand") and their armour; otherwise it walks their route.
- **Takeovers** (`blight/Takeovers`, core `Takeover`, saved as `Hive.places`): every minute a Hive with Works looks
  through its territory for village and mineshaft structure starts (their pieces inside the territory) and lone trees
  (a trunk on dirt, no other trunk within 7). One place at a time, on the builder's step:
  1. **Transmutation**, bottom up: planks to plating, logs to pillars, cobble and bricks to chitin, stairs, slabs and
     walls to chitin ones (same shape and facing), fences to struts, glass and wool to membrane, workstations and hay
     to comb, bells and lights to lenses, leaves to truss, beds, carpets, rails and cobwebs gone; doors, crops,
     chests with things in them and the ground stay. A village's villagers are taken (one rendered at the Siphon).
     It remembers beds, workstations, doors, bells and chimneys.
  2. After 2 minutes, **reorganisation**: each house (by its transmuted walls) rebuilt as a Foundry bay (plated walls
     with corner pillars and a glyph band, flat plated roof with a rotor and lens, a glyph print bed, a hung lens), the
     biggest as an Index annex (comb shelves); streets get a conduit flush down the middle; mineshaft corridors become
     Siphon tunnels (grille ribs every 4 with hung lenses, glyph seams, a floor conduit); a lone tree keeps its crown
     only on the Hive's spokes, with a rotor round its trunk and a lens on top.
  Finished takeovers help: each mineshaft adds 1 food per Siphon job, each village 2 to the Foundry's print cap.
- **Echoes** of a taken village (while someone is within 80): `BlightEcho` silhouettes (Salvaged villagers, can't be
  hurt, not saved) walk from where the beds were to the workstations at dawn, gather at the bell at noon and go home
  at dusk; the bell (now a lens) rings at noon, doors open and close on the hour, chimneys smoke in the Hive's light.
- `/relicforge blight takeover` looks now and skips the settling wait. Picture: blight/works/rf221/house-takeover.png
  (`tools/blight_takeover_preview/render.py <out dir>`).
- Not done: replicas of player builds (section 6), modded structures (answer 30B was not chosen).

## rf222: Blight fixes (conduit joins, sleeper sockets, vents, turrets and tethers, Hive Lord teleport)

From Jams's playtest notes (2026-10-10). Not playtested since.

- **Conduits**: a pipe joins any Blight block whose face covers its cross-section (`BlightPipeBlock.joins`), not only
  full faces, so pipes no longer stop short with no flange at rotors, lenses, tether posts and thorns. Stood Works
  re-join their old pipes as the builder passes (`HiveWorks`, the `same` branch). The planned conduits were already
  whole on every seed (PlanDump + loose-end probe).
- **Sleeper sockets**: a woken Tender leaves its panel behind as an empty socket (`BlightSleeperBlock.EMPTY`, its own
  textures `blight_sleeper_N_empty`, from tools/gen_blight_tenders.py) and remembers it (`BlightTender.home`, saved).
  Done, it walks back and folds into that socket; if the socket is gone, filled or out of reach it takes the nearest
  empty socket, then the nearest wall, as before. A Tender that dies seals its socket over to plating. Empty sockets
  are not in `Hive.sleepers` (they can't be woken).
- **Vents** (`Part.VENT`, `BlightVentBlock`, `HiveLayout.vented`): low strip-curtained vents through plated walls
  one or two thick, at floor height with open space on both sides, about one every 7 blocks of such wall (picked by
  place). No collision for Tenders (`EntityCollisionContext`), wall to everything else; Tenders path through them
  (`TenderNavigation`, a `WalkNodeEvaluator` that counts vents walkable). Existing Hives get them as Menders' repairs.
  `VentTest` checks every vent stands on a floor and goes through.
- **Turrets and tethers did nothing**: defences only act on noticed players and nothing noticed someone just walking
  near. `Defences.watch` (every second) now notices survival players within 24 blocks of a stood Work's site, or in
  clear sight of a turret or tether post within its range.
- **Hive Lords**: the mob picked as Hive Lord is teleported into the heart chamber (`Hives.toChamber`, the nearest
  spot round the Heart with a floor that fits it) before it's crowned.
- Replicas of player builds: skipped at Jams's request. Next: step 8, Holds rebuilt as underground Works.

## rf224: Blight Works step 8, Holds rebuilt as underground Works

Design: /mnt/project-files/blight/blight-works-design.md section 4 ("Holds use the same vocabulary underground"),
section 6 (a Hold's floor plan is the territory's plan mirrored) and section 8 ("Hauling the Hold"). Not playtested.

- **Plan** (`HoldPlan.floor(seed, index, strain, Spokes)`): the Knot is the floor's regulator in the middle (under where
  the Apex stands above, at the ring's lowest floor); a ring of rooms stands on the Hive's spokes, mirrored, each
  surface Work's room where its mirror image falls (Foundry → Nest, Siphon → Larder, Refinery → Gut, Mast → Choir),
  turned a little each floor down. You come in at one ring room (still under the Heart's shaft) and walk the ring the
  long way round to the last room, whose walkway runs in to the Knot. More rooms bud off the ring as dead ends; the
  Ossuary is a dead end off the Knot's own chamber (sealed until the Knot is cut). Every other ring room's conduit
  runs straight in to the Knot through a **duct**, a crawlway only Tenders fit, with a vent at each end. `Holds.spokes`
  reads the Hive's plan. The old generator is kept as `HoldPlan.legacyFloor` (to clear old floors).
- **Rooms as Works** (`core/blight/works/HoldWorks`): plated hex rooms (pillars at the corners, a glyph band, a faceted
  plated roof ribbed with truss, a grille ring and glyph rings in the floor) set in chitin. A Nest is a Foundry bay
  (glyph print bed, truss gantry, hung lens, comb print cells round the walls); a Larder a rendering pit (two deep,
  grille bottom, a step out, a rotor and lens over it); a Gut a Refinery hall (membrane tank with a rotor in it, grille
  vent stacks; its floor still burning resin); a Choir a resonator (truss column ringed with rotors, standing lenses);
  the Ossuary an Index (comb shelves); the Knot the regulator (every conduit runs in under its floor to the middle,
  a rotor and lens over it, lens posts round it). Walkways are plated corridors with grille ribs and hung lenses, a
  conduit flush down the floor.
- **Runtime** (`blight/Holds`): floors are laid from the layout (`worksMarks`, Works blocks as `PART + ordinal`),
  pipes joined once laid. On the first floor some wall plating is sleepers (registered to the Hive): swarms come out
  of the Hold's walls and Tenders fold back into their sockets. While someone is within 72 blocks of the first floor,
  a Porter comes out of a room's wall every 10 s and hauls a block of comb along the walkways to another room.
  Cutting a Knot **darkens the floor** (`BlightPipeBlock.DARK`: its conduits' light goes out) and sends its Tenders
  back into the walls. Old Holds (`Floor.works` false) are rebuilt as Works while nobody is down there: the old rooms
  go back to stone in the world (cleared in the pocket); a floor whose Knot was cut stays cut.
- **Fixed**: the Throne's walls never went up (its finish blocks were never collected by the builder since rf205).
- Tests: `HoldWorksTest` (every room walkable from the entry, ducts vented, pipes joined, the mirror, room contents),
  `BlightHoldTest` still passes on the new plan. Pictures: blight/works/rf224/ (floor.png, rooms.png, larder.png),
  from `tools/blight_hold_preview` (`java HoldDump seed index strain order out.txt`, then `render.py`).
- Next: step 9, the Hegemon Ledger.

## rf227: Hold floor seals stand in gates (Blight Works, after step 8)

Jams: going down floors wasn't obvious. Now:
- `core/blight/works/SealFrame`: a gate round each seal: a ring and star of lit glyphs in the floor, four corner pillars
  (open on all four sides), a crown of plating with glyph corners and a hanging lens over the pit. `SealFrame.down` picks
  the seal down beside the Knot: off conduits, with headroom, preferring a spot where the pillars stand whole.
- `Holds.frame/frames`: placed in `furnish`, `furnishThrone` and `sealDown`; floor cells never replace a conduit, seal or
  Knot, pillars only where the column is air. Floors grown before rf227 get their gates when a player comes near
  (`Floor.framed`, saved).
- `Holds.glow` (every 2 ticks, seals within 40 of a player): an open way down draws a six-armed hive-coloured spiral into
  its pit with end-rod motes sinking; a way up spirals out and rises; a sealed seal smoulders. `open()` flares when a Knot
  is cut (beacon sound). Travel: a flash of dust, reverse-portal and end-rod at both ends, beacon sound, 1 s blindness.
- Action-bar hints: standing on an open seal says "Crouch to descend/climb out"; standing on a shut one says to cut the Knot.
- Tests: `SealFrameTest`. Picture: blight/works/rf227/gate.png (`render.py` now also writes gate.png).
- Next: step 9, the Hegemon Ledger.

## rf228: the Ledger (Blight Works step 9, with the base Ledger it needed)

No Ledger existed yet, so this builds part 2 section 5's base and part 3 section 9's Hegemon chain together.
- Core `core/blight/ledger`: `QuestKind` (Survey, Purge, Cut, Dethrone, Sever, Witness, Unmake; base pay), `Modifier`
  (risks 14A: no healing, one life, hunted), `Pay` (Renown, XP, relics and their strain, ichor), `Renown` (7 ranks:
  max target strain and contract slots), `Board` (offers read off world facts, following each target's arc),
  `Contract`, `LedgerView` (the book, all fills like the guide: Board / Yours / Unmade tabs, risks, pay, accept,
  track, abandon). Tests: `LedgerTest`. Offline pictures: `tools/ledger_preview/render.sh` (board/contracts/unmade.png),
  blight/ledger/rf228/.
- Runtime `blight/Ledger` (SavedData on the overworld): books per player, surveyed Holds/Spires, witnessed Crucibles,
  the Unmade. Reads the board off Hives (not dug in), Holds, Convergences and Crucibles every 100-200 ticks; contracts
  whose target is gone lapse. Credit is shared with players within 48 (party). Hooks: kills of blighted creatures
  (Purge, by hive id), `Holds.knotCut` (Cut), `Holds.dethroned` (Dethrone, everyone on its floors), rooms walked on a
  Hold's first floor or coming within 64 of a Spire (Survey), `Convergences.veinCut` (new: breaking a standing Spire's
  surface vein cuts it, darkens it and lowers its Crucible's Hegemon by 5 strain; Sever), crouching 5 s at a Crucible's
  threshold before it rises (Witness: its name and class shown; `Crucibles.fight`), `Crucibles.won` (Unmake + the
  Unmade record). Pay: XP via StatService, relics via BlightLoot rarity/level, ichor; rank-up message.
- Risks: no healing (LivingHealEvent cancelled within 160 of the target or in the pocket), one life (death tears it
  up), hunted (every 5 s the nearest blighted creature is alerted to you).
- Ledger Board block (`ledger_board`, recipe planks/paper/Facsimile Remains/sticks, was ichor until 2026-10-21 so the board comes before a Mutant kill; tools/gen_ledger_board.py textures), opens the
  book sorted from the board. Village Warden: profession `ledger_warden` (POI = the board); right-clicking one opens
  the book instead of trading. HUD: tracked contract top right (`client/blight/LedgerHud`); Track also sets the waymark.
- Packets: LedgerOpenPacket, LedgerActionPacket, LedgerHudPacket (protocol bumped).
- Debug: `/relicforge blight ledger` (info + opens the book), `ledger renown <n>`, `ledger finish`.
- Not built yet: the Bargainer (13C's wandering NPC), Rescue/Recover/Hunt/Hold the line/Seal quests, the Model trophy,
  Hegemon Kernel and section 11's kill rewards, a guide chapter.

## rf229: Ledger polish (Jams: match the character sheet; the board looked cut off)

- `LedgerView` redrawn in `core/ui/ForgeFrame` walnut and brass (window, title between rules, plate tabs and rows,
  brass headings, framed bars, plate buttons), like the character sheet and the Spatial Core screen. The HUD tracker is a
  ForgeFrame plaque with the contract's colour along its top. Stills: blight/ledger/rf229/.
- The Ledger board is two blocks tall like a door (`HALF`; models ledger_board_lower/upper; feet, a top beam and a
  crest; the cork face spans both halves). Drops from the lower half only; only the lower half is the Warden's POI.
  It now has a flat item sprite.

## rf230: Hegemon rewards (section 11): the Model, the Kernel, the kill

- Killing a Hegemon (`Crucibles.won` -> `blight/HegemonRewards.paid`): every player inside gets 4000 + 150 x strain
  Assimilation XP; the floor gets 3 relics and 3 artifacts ranked strain + 60, 10 ichor, a Hegemon Kernel and the
  Model (items never despawn). Hives within 512 blocks of the Crucible's anchor are pushed back 20 strain (their
  start moved), with a message ("the region pushes back").
- The Model (`blight_model`, `HegemonModelBlock` + `HegemonModelBlockEntity`): a walnut and brass plinth carrying a
  small turning copy of that exact Hegemon (its genome in BlockEntityTag.Genome; `ModelRenderer` calls the new
  `HegemonRenderer.model`). Keeps its Hegemon when broken (loot copy_nbt). Tooltip: name, strain, class.
- The Hegemon Kernel (`hegemon_kernel`): a Fabled artifact material (tier 5, power 1.4, best durability in the pool;
  material json exported) and an alchemy reagent (corrupt 2.0).
- Not built yet: Rescue/Recover/Hunt/Hold the line/Seal quests, the Bargainer, a guide chapter.

## rf231: the rest of the Ledger's quests: Rescue, Recover, Hunt, Hold the line, Seal

- Core: `QuestKind` RESCUE, RECOVER, HUNT, HOLD_LINE, SEAL; `Board` targets CAPTIVE, GRAVE, VILLAGE and their facts; an
  open Hive's arc is now Purge, Hunt (strain 25+), Seal (15+, not while sealed); `Quarry.name(hive)`. Tests in LedgerTest.
- Runtime `blight/LedgerQuests` (state kept in the Ledger's SavedData: captives, graves):
  - Rescue: a Hive cocooning a villager, a tamed horse or pet, or anything named that isn't a monster keeps its body
    in the cocoon (`BlightCocoonBlockEntity.hold`) for 3 days instead of the usual minute. Breaking the cocoon (or the
    Hive dying) lets it out alive at half health (`BlightCocoonBlock.onRemove`), crediting everyone near; if it hatches
    first it comes back blighted. A pet's owner gets the contract posted straight into their book.
  - Recover: dying on a Hold floor (`Holds.floorStrainAt`) makes the drops never despawn and posts them for 5 days;
    reaching within 4 blocks completes it (the owner reaching them closes it).
  - Hunt: while a hunter is in a Hive's territory, a named quarry (strain +20, triple health, persistent) turns up away
    from them; it's discarded when no hunter is within 128 (it "moves on"). Killing it credits the party.
  - Hold the line: villages a Hive finds now wait a day (`Takeovers.WARNING`) before being taken. Defenders there at
    night start three waves at the village edge; beating all three marks the place spared (`Place.spared`, saved) and
    the Hive never takes it.
  - Seal: right-clicking a Hive's Heart with a sealed flask (`Seals.stamp`) seals it for 3 days (`Hive.sealedUntil`):
    no veins, catching, spreading, digging in or takeovers; strain -10.
- Not built yet: the Bargainer, a guide chapter.

## rf232: the Bargainer (answer 13C)

- `entity/Bargainer` (a WanderingTrader; entity `bargainer`): trades for Blight Ichor, each customer their own stock
  built from their Renown rank (`core/blight/ledger/BargainerStock`: golden apples and pearls for anyone, then a
  Sealing Bench, relics rolled at strain 40/120/200, artifacts ranked 60/140, an enchanted apple, a totem, and a Hegemon
  Kernel at Legend). What a customer buys stays bought while he stays (saved per player). Sneak-use opens his book:
  only the big contracts (`Board.BIG`: Cut, Dethrone, Witness, Unmake, Hunt, Hold the line), each taken with the
  `Modifier.BARGAIN` (+50% pay; not a pickable risk, `Modifier.RISKS` are). The server checks a Bargainer is within 12.
- `blight/Bargainers`: every 5 minutes, a 20% chance for each overworld player of rank Noted or better with no
  Bargainer within 256 that he turns up 20-36 blocks off on the surface (message), staying 1.5 days.
- Look: the plain villager under a coat and hood (`textures/entity/bargainer.png`, `tools/gen_bargainer.py`, drawn as
  an overlay layer in `client/blight/BargainerRenderer`). Stills: blight/ledger/rf232/.
- Debug: `/relicforge blight ledger bargainer` (one in front of you).
- Smith's Guide: a Ledger chapter since rf320.

## rf233: Hold stair rebuilt, Works rooms get traps

Jams: "The staircase going down into a hold needs a bit of work as it doesn't build quite right. The underground dungeon work rooms could use a little bit more spice and polish, perhaps some more integration with traps."

- **Stair** (`core/blight/works/HoldStair`, `Holds.stair`): the old stair turned 45 degrees a block with one r=1 and one r=2 cell, so its diagonal steps were one block wide and only touched corner to corner. Now each step is a radial wedge (ring cell plus the outer shaft cells nearest its angle), a block lower than the last and edge-on to it; chitin stairs face up the spiral round a pillar of the Hive's PILLAR blocks with a GLYPH every 3. Old Holds: `Floor.stair` (saved "Stair") is false, so `glow()` rebuilds floor 0's stair (clearing comb/chitin in the shaft first) once a player is within 48 of the Heart. Test: `HoldStairTest`.
- **Rooms** (`HoldWorks`, deeper floors = more armed): Nest thorn ring round the bed; Larder hooks over the pit with lenses; Gut vent stacks capped with mortars (Gut floor pipes removed); Choir pillar turrets, lenses, comb and membrane baffles; Ossuary thorn ring and (deeper) a roof mortar; Knot odd pylons get turret heads from floor 1; Entry glyph ring; long open walkways get a thorn band; `loosePipes()` turns orphan pipes into plate.
- **Traps act in Holds**: Hold floors had no Hive driver. `Holds.machinery` (every tick) finds TURRET/MORTAR cells of each built Works floor with survival players within 96 and calls `Defences.hold` (turrets every tick, mortars every 5). Thorns use `Holds.trapsAt` (floor strain, aspect colour; everyone is a foe there).
- Existing floors only get the new room fittings when they regrow. Pictures: /mnt/project-files/blight/works/rf233/. Not playtested.

## rf234: Ledger errands (non-Blight contracts) and Blight dimension backstops

Jams: "dimensional outposts ... let's do a pass to consider dimensional integration for the blight, maybe space conforming holds or some other solution? Second, let's expand the ledger to have quests related to relics, artifacts, dimensional exploration and broadly more non blight questing." Plan and questions 49-53: /mnt/project-files/blight/blight-dimensions-and-errands.md (outposts recommended, waiting on Jams).

- **Errands** (core `Errands`, runtime `blight/LedgerErrands`): 13 new `QuestKind`s with `errand=true`: Commission, Temper, Forge, Armourer, Requisition, Chart, Descend, Way Out, Cull, Disarm, Delve, Bounty, Brew. `Board.Offer` gained `spec` ("rarity=rare;element=fire"; saved as "Spec") and `anywhere()` (empty dim, sorts after local contracts). New TargetTypes ERRAND, TRAP, STRUCTURE.
  - The day's errands: `Errands.daily(day, seed)`, the same server-wide. Strain is a difficulty (rarity/level/depth/structure), so ranks gate them. A taken errand stands `Errands.LIFE` (3 days) regardless of the board (`Ledger.standing`).
  - Disarm: wild rune traps with a focus within 384 of a player (6 per dimension), credited from `InscriptionService` UNFOCUS. Delve: on opening the book, `findNearestMapStructure` per structure within 24 chunks, cached per 512-block cell for a day, nearest 3; credited when standing inside the structure.
  - Hooks: `Sacrifice.perform` (Temper), `WorkshopService.finish` (Forge/Armourer), `LabService.finish` (Brew), `OfficeDoorBlock` EXIT (Way Out), `PlayerChangedDimensionEvent` (Descend), kills (Cull: Facsimiles in the Backrooms or a Mutant; Bounty: elite bearers), tick (Chart: 32-block cells per storey; Delve). Turn-ins (Commission/Requisition): use the item on a Ledger board or a Warden; it is consumed. Errands are personal (no party credit).
  - Book: board filter row All / Blight / Errands; errands show "Difficulty N · where · 3 days" and no arc studs. Previews: tools/ledger_preview (errand_*.png), copies in /mnt/project-files/blight/ledger/rf234/.
- **Dimension backstops**: no Hive sites in the pocket (`Hives.site`); `Hives.nearVoid` stops Works CUT and Hold carving within 4 blocks of the world's bottom; Hold REFILL puts stone back only in the overworld/Nether (`Hives.stoneGround`).
- Not playtested. Next: outposts (question 49) if Jams agrees.

## rf235: Blight outposts in the Backrooms levels (question 49B, defaults taken for 50B and 51A)

Plan: /mnt/project-files/blight/blight-dimensions-and-errands.md part 1. Jams's card answer was still open when this was built; recommended options used.

- **Founding** (`Outposts.site`, via `Hives.site`): in a Backrooms level a Hive needs a room with 7x7 open floor and 4 headroom (`core/blight/works/OutpostRoom.room`); half as often (`FOUND_CHANCE`), +15 start strain.
- **Growth**: `Hives.create` calls `Outposts.found` (Heart on the floor, lit pillar to the ceiling) instead of `chamber`; the Works step calls `Outposts.grow` instead of HiveWorks/Takeovers; HiveWorks.jobs and Tenders are skipped. `OutpostRoom.lining` floods the room's air from the Heart (stops where the open run is 3 or less: doorways, corridors), and lines only air cells against the level's own blocks: ceiling plating with glyph seams, comb in corners, wall skirting/plating to head height with ribs every third block; nothing on the open floor or within 2 blocks of a doorway. Grows nearest-first, `most(strain)` blocks in all, replanned every 6000 ticks.
- **Shuffles**: `BackroomsShuffle.pinned` also holds still any region with a living outpost Heart within 16 (`Outposts.pins`). After the Hive dies the pin lifts and shuffling clears the room.
- **Holds**: `Hold.outpost()` (dim is a Backrooms level). Floor 0 goes to the pocket at cell slot 0 (no shaft, no stair, no REFILL); its way up is a pocket UP seal; the way in is `Hold.gate` (saved "Gate"): an always-open DOWN seal set into the room's floor next to the Heart with its SealFrame pillars/crown, placed at dig time (`Holds.gate`). `travel` handles gate→floor 0 and floor 0→gate; `Hold.surface()` is where people are brought up (collapse, Crucible abandon). On collapse the gate turns to chitin. Outpost Holds have Facsimiles among their creatures and crown a Facsimile Sovereign.
- Tests: `OutpostRoomTest`. Renders: /mnt/project-files/blight/works/rf235/ (scratch tools build/outpost/). Not playtested. Outposts started before rf235 keep their old dug floor 0.

## rf254: world, damage, sky and item content (player-side package 8)

- 22 new payloads in `DefaultAxisPool` (rf254 block): vex_swarm, iron_sentinel, earthen_pillar (pillar shape), bulwark_wall (wall),
  dome_of_stone (dome), blink_bolt (teleport point), titans_grip, swift_hands, leaden, waystone (recall as a sneak move),
  featherfall, lightning_rod, witchward, hex_of_ruin, martyr, blood_oath, moonrise (time on sneak), day_of_reckoning (aim + storm),
  fortunes_favour, keen_edge, frost_stride, philosophers_stone. Helpers `landed` and `skyMove`.
- 11 condition motifs: underdark (y), inferno/outer_dark (dimension), dunes/tundra (biome), hunters_moon, unravelling
  (target_stacks), adrenal (self_effect), vigour (health_above), bounty (emerald on kill), tempest (lightning in storms).
- `full_moon`/`new_moon` now only hold at night (RuleFacts).
- Cues: one new `VfxPacket.Kind.WORKS` (codes `Visuals.WORKS_*`, client `WorksFx`): sky calls, lent enchantments,
  attribute boons/curses, resist shells/weaknesses.
- PvP: data effects never land on a player the caster may not harm (`EffectPrimitives.applyToTarget`); relic lightning
  (`Summons.BOLT`) spares players the caster may not harm and their allies; summons don't pick such players.
- Every entry has a name, a demo note and a demo relic; `WorldWorksContentTest` checks names, sky gating and roll validity.
- Not playtested.

## rf260: mobs, senses, healing, inputs and resources put to use (player-side package 9)

- 23 payloads in `DefaultAxisPool` (rf260 block): batform, creeper_cloak, endermask (shapes), peacebringer (area pacify),
  soul_sight / debris_sense / spawner_sense (reveal players, ancient debris, spawners), hall_of_mirrors (decoy ring),
  soothing_aura (toggled mend, requires `toggle`), final_stand, grim_bargain, blade_flurry (3-step kit), assassinate
  (sneak behind, hold burst), meteor_strike and sanctum (aim), mending_hand (tap heal, hold mend), stomp (hold: burst,
  launch, ring of stone), eviscerate, arcane_nova, berserk, reapers_toll, flashpoint, unload (resource spenders;
  eviscerate, arcane_nova, reapers_toll and flashpoint spend on a hold, their tap building the resource, so a lone relic never deadlocks).
  renewal now rolls on toggles (not channels: quarter-power pulses would make it a trickle).
- Resources combo ("Combo Points", 5, +1 a hit) and arcane ("Arcane Charge", 4, +1 a cast). Every resource now has 2+ users.
- Motifs: overclocked (gains heat each cast, +40% past 70), patient (first `resource_below`: hits +30% while rage < 15),
  soul_eater, spellweaving, unrelenting, and the finisher motifs finale / thunderclap.
- Finishers: `PressRules.finisher` / `FINISHER_TAG`; `MotifRuntime.onCast` runs `"finisher"` rules on a kit's last step or a
  hold let go on a relic with hold moves (not an overcharged release), with `finisherCue` (ring, burst, anvil crack). `"finisher"` is in `Primitives.WHEN` and `LIVE_WHEN`.
- Decoy `count` (1-4, `IllusionRules.decoyOffset`, MAX_DECOYS 5 for rings, single doubles keep 3 via `decoyCap`): `Illusions.decoy` raises a ring; each mob is lured to the
  nearest double. Endermask: `Guises.stared` cancels `EnderManAngerEvent` for a shape endermen ignore.
- Bearers press (lifts package 1's pressed-move ban in `BearerRules.forPlayers`; `aim` is no longer player-only) (`BearerService.pressInstant`, `tickKit`, `mark`/`tickMark`; `BearerRules.input`, KIT_GAP_TICKS,
  AIM_FALL_TICKS): kits step on, holds/sneak moves are picked, aim is a telegraphed strike falling where the target stood.
  `RelicBearer.busy()`/`pressing()` count a kit or mark in progress; `CastRelicGoal` waits on it; a stun or hard hit (`interrupt`) or a Mimic hiding breaks it off.
- Explainer: decoy ring lines, `effect.area.self`, `effect.spend.all.power_each` (per point when power_per >= 0.05).
- Every entry has a name, a demo relic and a demo note; `PutToUseContentTest` checks names, demos, rolls, finisher
  gating, resource use counts, decoy ring geometry and bearer input picks. Not playtested.

## rf255: elements, wind for real and four more (player-side package 6)

Package 6 of relic-powers/player-side-plan.md. Not playtested. Details are in DESIGN.md under "Elements as data".
- ElementSpec gains `hit` (effects, every, cue) and `rider` (held effects). Runtime: cast.ElementHits, called from
  PayloadApplier beside Verdant.entangle, and role.ElementRiders, ticked by BoonService. RoleLoadout rides a data
  element as itself when it has a rider (ElementBook.ridesAs), else as its like. BoonService.riderBoon finds such an
  element by id.
- Cues: VfxPacket.Kind.ELEMENT_HIT (appended) drawn by client.vfx.ElementHitFx, in the hitting element's own look.
- Damage types gale/sonic/rending/radiant/umbral: data/relicforge/damage_type, the variant tag, ModDamageTypes,
  ElementStyle.damage, StatEffects.elementOf (resisted as the like via ElementBook.resistedAs), lang.
- Wind weight 6 with launch hit and Jump Boost rider; sound, metal, radiance and shadow added at the end of
  DefaultAxisPool (weight 5) with synergy pairs. Demos wind_bolt, sound_cone, metal_scattershot, radiance_beam,
  shadow_dash and boon_<wind|sound|metal|radiance>_rider.
- ElementBook.all() now loads the default pool first. ElementWheel takes its elements from ElementBook.all() and the
  live synergy table (ElementBook.install(pool, synergies)); its foes list moves down under a long friends list.
  New guide page relics/element_hits (guide.visual.ElementHits).
- Data: phantom → wind and knockback, warden → sound, piglin brute → metal (bearers and loot). Facsimile wings
  lean wind (tools/gen_facsimile.py), and the shove rune also takes wind (tools/gen_runes.py).
- Stats stay as 13 attributes: data elements feed and resist through their like's (kin), as in rf206.
- In game to check: wind launch height and fall damage on bearers' victims; the sound stun on beams; the five cues;
  rider icons (Jump Boost, Night Vision) lingering up to 13 s after unequip, like data boons.


## rf262: Hegemon models in the Works look; Crucible fixes; arena rework proposed (questions 64-71)

- `client/blight/HegemonRenderer` redrawn in the Works palette (three chitin tones + nacre, as Tenders): spars and
  legs as X-braced girders with collars and conduit pulses running to the core on the beat, grilles on trunk spars,
  stepped plates with nacre rivets and per-plate glyphs in the genome's symmetry, crystal cores with beat-ratcheting
  rotors, ringed looms with a lit spiral, hub nodes, symmetry crowns, three-strand filaments, Strider foot pads,
  upward flakes. Renderer only (no genome change). Budgets near 3200 / mid 1100 / far 220. `Draw.sym` must be set
  from the genome (HegemonShot does).
- Fixes: lattice hold-off counter resets per block (`Crucibles`); a set piece that can't start retries twice
  (`HegemonSetPieces`); Tessellate runs until every lit cell has dropped.
- Pictures: project files blight/hegemon-detail/. Arena rework proposal: blight/hegemon-arena-rework.md (Q64-71),
  nothing of it built yet. Not playtested.

## rf263: Crucible rework (Jams's answers 64B 65D 66C 67A 68B 69A 70B 71A)

Design: project files blight/hegemon-arena-rework.md. Picture: blight/hegemon-detail/crucible_rework.png
(`tools/hegemon_preview/crucible.sh 150 7 12`: entry view, roof cut away, a section through the undercroft, the
antechamber). Not playtested.
- Hall (`core/blight/CruciblePlan`, version 2): an undercroft 8 down (posts every 12) with three ramps up through
  the floor, an antechamber (respawn `RESPAWN`) and gallery (membrane window over the door) west of the entry with a
  HoldStair between them (placed in `Crucibles.furnish`), up to three wall lenses between conduits, each conduit's
  valve (`Conduit.valve()`) a Knot. Old halls (`Crucible.version` 1) are grown again when idle and empty.
- Conduits as supply lines (`blight/CrucibleWorks`): only the valve can be cut (other conduit blocks refuse to
  break); a cut brings a Mender (a crucible Tender, `BlightTender.crucible/conduit`, brain in `CrucibleWorks.think`
  hooked from `Tenders.think`) after 20 s that relights it after 3 s at the valve; killing two Menders, or a Kernel
  shard used on the dark conduit, keeps the cut. Every conduit of a core cut: it's starved and opens. A fed core's
  parts hit x1.25 (`CrucibleWorks.charge`).
- Lattice with jobs (`core/blight/hegemon/CrucibleJobs`, replaces `HegemonLattice.next` in `Crucibles.build`): access
  ramps first, answering cover (a wall in front of a player who kept away 5 s, a ring of posts round one who stayed at
  its body), a Foundry from phase 2 (prints a Lancet after 20 s), a Mast (its nearest core takes half), Pylons if it
  has a Beam (`CrucibleWorks.relay` banks a blocked Beam). Hearts (lens/grille/rotor at the top, `Standing.heart`)
  bring the piece down when broken. Every piece has a life (`CrucibleJobs.life`).
- Set pieces: Tessellate drops real floor (`CrucibleWorks.drop`, back after 6 s, slow falling) and draws the safe path;
  Accretion spirals in a ring at a time; Helix reaches 10 up and closes to 0.08 of its radius; Recursion sends the
  buds themselves out (`entity/HegemonBud`, a Vex drawn by `HegemonRenderer.bud` from the bud's subtree, carrying the
  move its copies make; `BlightHegemon.away` hides them on the body); Blueprint shapes go up on every Rewrite
  (`HegemonSetPieces.rewriting`); a conduit cut opens Lantern for good instead of ending it. Its moves carry on at
  half tempo during a set piece (`BlightHegemon.moves`).
- Turning the hall: broken cores (always) and plates (35%) drop a Kernel shard (`hegemon_kernel_shard`); used on a
  wall lens it charges 1 s and fires into the nearest standing core for 4% of its full health through armour and
  closed plates, and exposes it (`BlightHegemon.lensStruck`), 10 s per lens.
- Rooms: the fallen respawn in the antechamber while it fights; a wipe carries the hall's dropped items there; gallery
  players count as Witness watchers. Not built: the Ledger preview and a lattice chest in the antechamber.
- Core tests: BlightCrucibleTest (rooms closed, ramps climb, lenses and valves reachable, jobs keep the rules,
  answering, feeding and starving, accretion spiral). In game to check: Mender pathing to valves, the undercroft
  ramps, lens damage feel, bud movement and Lancet prints.

## rf264: the Annex, step 1 (dimension, Foundry Yards region, Breach Gate and key, Beachhead, exits)

Blight part 5, the endgame raid dimension. Design: project files blight/blight-annex-design.md (answers 54A-60A,
61C, 62A, 63A). This is build step 1 of section 11; steps 2-7 are not built.
- `core/blight/annex/AnnexRegions`: every Breach claims a fresh region on its own never-reused 2048-block grid cell
  (32 per row along +x, rows along +z), radius 384, Ward past it. `files(n)` names the r.X.Z.mca files a cell can
  write (none shared with another cell); `heart(n)` is the azimuth of the caged light, read off the cell so the client
  sky and the server's Masts agree.
- `core/blight/annex/AnnexPlan`: pure, seeded plan of one region (seed, tier, cell): a Beachhead round the landing
  (clear, with the EXIT seal), ~60+ Foundry yards on stepped plinths (print bed = comb heart at the floor), a few
  Refinery and Mast yards, trunk conduits on portal frames at `CONDUIT_Y`, relays, comb patches, horizon Masts toward
  the heart, the Ward wall (barrier) at the edge, bedrock floor. `strain(tier)` = 125 at tier 1 up to 350 at tier 10.
  Rasterized per chunk with a lazy chunk-indexed cache; `HiveWorks.block(Part, aspect)` (now public) picks blocks.
- `blight/annex/AnnexChunkGenerator` (pattern of the Backrooms generator) draws open regions' plans; anything not in
  an open region is void. Datapack: dimension/annex, dimension_type/annex (no beds: vanilla bed explosion for now,
  design wants a crumble in step 2), worldgen/biome/annex. `client/blight/AnnexSky`: dark sky, the caged light at
  `heart(cell)`. Aspect `ANNEX` (0x2E9BFF).
- `blight/annex/Breaches` (SavedData on the overworld): regions, open gates, closed cells. A key used on a Breach
  Gate opens a fresh region and holds the gate open 60 s (`GATE_OPEN`), growing the seal's gate frame only into air
  (positions saved as "Grown", only those come down). Crouch on an open gate to land on the Beachhead; everyone through
  one gate lands in the same region. A region closes once empty for 30 s (`CLOSE_AFTER`, 2 min if nobody ever went
  in) and no unexpired gate points at it; gate expiry waits until the gate's chunk is loaded. Closed cells' region
  files are deleted at the next server start. Logging in inside a closed region sends you home. The EXIT seal
  (`BlightSealBlock.Kind.EXIT`) sends you home to where you came in from.
- `blight/annex/AnnexLife`: near players only, Foundry yards 12-56 blocks away print creatures from the Index (kinds
  this world's Hives have eaten, answer 63A, else common prey) at the region's strain, cap 4 + tier (max 12, lower
  under `BlightLoad`); prints 112+ blocks from every player fall apart.
- Items/blocks: Breach Gate (crafted: crying obsidian, Blight ichor, ender eye; strength 30/1200), Breach Key
  (crafted: Hegemon Kernel + 4 ichor; tier and seed in its tag). The design puts the key at the Relic Forge workshop;
  it's a plain recipe for now.
- Commands: `/relicforge annex open [tier]` (open a region and go in), `annex key [tier]`, `annex leave`,
  `annex regions`, `annex close`.
- Known gaps (later steps): Annex blocks are minable and don't rebuild (Works rebuilding is step 3+), turrets are
  static until Attention (step 3), no haul/death caches/Lantern (step 2), one district only (step 4), no tiers beyond
  strain, no risks/records (step 5), no Underbelly (6), no rewards or Blight-touched relics (7).
- Tests: `AnnexPlanTest` (cells and files, strain, determinism, clear Beachhead, yards apart and climbable, Ward,
  conduits). Renders: `tools/annex_preview/render.sh <outdir> [seed tier cell]`, pictures in project files
  blight/annex/step1/. Not playtested.
- Review fixes (same rf): over the Ward (or above y 250, an elytra) puts a survival player back on their Beachhead
  (or home if their region is gone); home after a gate is on top of the gate, not in its pit, and gates/ways out have a
  3 s cooldown; a party member who logs out inside holds the region open 10 min (`AWAY_GRACE`, "Away" in the save;
  dying still closes it once empty, until step 2's death caches); no Hives or Convergences start in the Annex; a cell
  with files on disk is never drawn (crash before save); a closed cell deletes its whole 4x4 file block and retries a
  failed delete at the next start; plans load on the overworld's `LevelEvent.Load` (before force-loaded chunks);
  the cull takes only prints (region Hive ids, not name-tagged); a shut gate takes down only the frame blocks it grew,
  and ones in unloaded chunks later ("Shutting"); key tier capped at 10000. Each visited region's plan holds about
  50 MB until it closes (fine for a few parties, watch it on big servers).

## rf265: the Annex, step 2 (haul, death caches, extraction, no-settlement rules, the Ward Lantern)

Design sections 4 (haul), 5.2 (exits), 5.3 (dying), 7 (why you can't live there). `core/blight/annex/AnnexRules` holds
the numbers (cache 3 days, Lantern 12 blocks / 2 min, take after 2 min, 6 takes/s, cap 4096, flare 10 s / 160 blocks).
- **Haul** (`blight/annex/Haul`): an item picked up in the Annex is marked (`RelicforgeHaul`, the region's cell) unless a
  player threw it (own gear stays own); crafting from haul marks the result; a box or bundle holding haul becomes haul
  (checked each second). Getting out by a way out (`Breaches.leave`: the exit seal or a flare) strips the marks, nested
  ones too. Haul outside the Annex crumbles (each second, inventory and ender chest); haul put in an ender chest in the
  Annex comes back out. HUD plaque top left in the Annex and a tooltip line (`client/blight/HaulHud`).
- **Dying** (`Breaches.onDrops`, LOWEST): the haul is lost; own drops go into an unbreakable **Death Cache**
  (`AnnexCacheBlock` + block entity, plating crate) where you fell (else beside the landing). The region waits for it
  three days (`Region.caches`, closing skips it; its plan's chunk cache is dropped once empty 30 s), and
  `LedgerQuests.post` (split out of the Hold Recover) posts a Recover. A party member uses a shut Breach Gate
  empty-handed to reopen it onto that region (`reopenFor`), no key. Anyone who reaches a cache can open it.
- **Recall Flare** (`RecallFlareItem`; firework rocket, ender pearl, echo shard, two ichor): in the Annex, hold 10 s;
  every blighted creature within 160 comes for you; then out with your haul. Spent only when it fires.
- **No settling** (`Settling`): beds and respawn anchors crumble on use, spawn can't be set there; blocks a player
  places are noted per region and taken (with their contents) once they've stood 2 min (stand-in until Attention, step
  3, takes over: the design takes past Attention 25), oldest first; `/forceload` in the Annex is refused and forced
  chunks there are let go each second.
- **Ward Lantern** (`WardLanternBlock`, soul lantern look; soul lantern, amethyst, two ichor): set down in the Annex it
  lights a 12-block bubble for 2 min (`Region.lantern`), one per region (a second goes back to your hand): blighted
  creatures inside are thrust out and drop targets inside, nothing prints for a player in it, placed blocks in it aren't
  taken. It burns out and crumbles. Anywhere else it's a lamp.
- Not done: Attention (step 3) and the cleared-site exit seals (step 4); items inside other mods' backpacks that keep
  contents outside item NBT can still carry haul out (known gap). Not playtested.
- Review fixes (rf267): shift-crafting from haul marks the result in the inventory (every unmarked stack of that item,
  so it can catch an own stack it merged into; no mixins in this mod), anvils working haul and smelting in the Annex make
  haul; own blocks placed and mined again stay own (`Region.placedOwn`, drops thrown by the breaker), haul-placed ones
  stay haul; takings never touch a cache or Lantern on an old spot, and past the cap the oldest are taken at once;
  caches never overwrite a block (no spot: drops stay on the ground, unlimited lifetime), open hands over only what
  fits and keep the rest, and spill their owner's things if broken in creative; only a cache's owner can reopen a gate
  onto it; a Lantern broken in the Annex is gone (no drop), its bubble ends with it, and another can't be lit for 3 min
  after one burns out (`LANTERN_REST`); outside the Annex it drops as a lamp. Known gaps: smithing/brewing outputs,
  Curios slots, Forge chunk-loader tickets, and a gravestone mod that cancels drops before ours.

## rf266: Hegemon light flicker fix (Jams: rings on the rods of light flickered and moved too fast)

- `HegemonRenderer`: the collar seams on girders (and far seams) now stand well proud of their chitin collars
  (they z-fought at 0.03); the conduit pulse runs a girder over 3 beats (`PULSE_BEATS`, `Draw.slow`) and fades in
  and out at its ends instead of racing once a beat and popping back; filament strands sit inside their collars and
  turn a slow notch a beat instead of spinning through them; the Loom's spiral sits clear of its rings' corners and
  turns half as far a beat; the renderer's own clock wraps at 72000 ticks so a float of the game time no longer
  drops the partial tick (tells still count from the game tick). Not playtested.

## rf268: the Annex, step 3 (Attention: Noticed, Hunted, Purge, Collapse)

Design section 5.1 (answer 59A). `core/blight/annex/Attention`: per region, 0-100, never falls. Time 2.5/min (about
40 min alone), halved while everyone there sneaks; noise per instance (a blow with a blighted creature 0.12, a kill 0.3,
a Works block broken 0.35, an explosion 1.5), at most 1.5 a second; cutting a conduit (breaking a `blight_pipe`)
halves time and cuts noise by a quarter for 30 s; nothing rises while everyone there is in a lit Lantern's bubble
(noise heard there is dropped too). Adds up to +20 strain to prints (`strain()`). Only ticks while players are in
the region (`Pressure.second`, from `Breaches.onServerTick`); saved on the region ("Attention", "CutUntil",
"PurgeStart", "PurgeN", "CollapseStart", "Collapsed").
- **25 Noticed**: title, prints cap +2 per player, idle prints drift toward the party; placed blocks are now taken
  30 s after placing once noticed (`AnnexRules.taken(placedAt, now, noticed)`, replacing step 2's 2-min stand-in).
- **50 Hunted**: a Hunter team (3 + tier/3, max 6 prints at +30 strain, tagged `relicforge_annex_hunter`, follow
  range 128, persistent, never culled) printed 24-72 blocks from the party and kept on the nearest of it; a second
  team comes with the first Purge. Masts point at you: a particle line from the nearest Mast's crown every 3 s.
  Constructs join the teams in step 4.
- **75 Purge**: a wall (6 thick, 4 blocks/s, from the caged light's side) crosses the region, then another a quarter
  turn round 90 s after, and so on. Drawn near each player; in it, in the open (no block within 8 over your head) and
  outside a Lantern: 6 + strain x 0.04 magic damage a second and slowness.
- **100 Collapse**: over 3 min the region's edge closes from the Ward to the middle (particle ring near players,
  falling blocks at the edge); past it, 6 out-of-world damage a second and wither; at the end anyone left dies (haul
  lost, gear to caches). Reopening a gate for a cache sets Attention to at most 70 and clears Purge and Collapse.
- HUD: `AnnexPacket` (protocol bump) sends the value each second; a 40-cell ring beside the haul plaque, blue to red.
- Debug: `/relicforge annex attention <0-100>` (the stage is crossed, with its effects, on the next second).
- Not yet: sites cleared adding a step and Crowns blinded slowing it (step 4), key risks' rate (step 5).
  Tests: `AttentionTest`. Not playtested.
- Review fixes (rf269): a collapsed region stays deadly (anyone found there dies; it only stands again when a gate is
  reopened for a cache); the Collapse's ground really falls (top 4 blocks of a column cleared, the top one falling with
  no drop; never block entities, seals or Lanterns); edge damage is magic (totems work), the final kill out-of-world;
  particle counts cut about a third; patrols and hunters searched once per region; Hunters tracked on the region
  ("Hunters"), capped at two teams, discarded when it closes or calms for a cache; every stage crossed in a second
  gets its effects (the debug jump); a conduit cut can't be repeated within a minute of the last ending (another is
  plain noise); the HUD ring is sent on arrival.

## rf270: sigil stones (Jams: single-use embeddables for artifacts, plus Blighted ones for the Annex)

Design and questions 72-78 (answered on defaults A): project files sigils/sigil-stones-design.md, preview
sigils/sigil_stones.png.
- Core (pure): `core/artifact/SigilDef` (data: stats, modifiers, gear/relic rules, `power`, `costs`, `twists`),
  `SigilGenome` (a rolled stone; also stored on `ArtifactGenome.sigils`), `SigilProfile` (resolved at the stone's own
  rank; costs unscaled; `relic()` is the pseudo-relic its gear rules fire as), `Sigils` (sockets 1, 2 at Fabled+;
  twists 0/0/1/1/2; `generate`, `roll`, `refusal`, `embed` breaking the oldest), `DefaultSigils` (21 plain + 8
  Blighted, exported to `data/relicforge/relicforge/artifact/sigil/`). `ArtifactProfile` merges sigil stats, modifiers
  and relic rules; sigil gear rules run through `ArtifactRules` keyed `<where>/sigil<n>/<id>/<i>` as their own relic.
- Runtime (`sigil/`): `SigilStoneItem` (`relicforge:sigil_stone`, NBT "Sigil"), `SigilService` (anvil setting,
  Invoke Sigil via `InvokeSigilPacket`, `marks(player)`), `SigilPowers` ("grow": `RelicforgeGrown` stack tag,
  attribute modifiers, sweep), `SigilDrops` (Hegemon and Annex rolls), `SigilTooltip`. Key Z (`ModKeys.INVOKE`).
- New trigger `"when": "invoke"` (Primitives.WHEN); `ArtifactRules.fireOnly`.
- Loot: `relicforge:roll_sigil` function, `loot_tables/gameplay/sigils_annex.json`, 20% pool on the Mutant's table,
  one stone per unmade Hegemon (`HegemonRewards.paid`).
- Models: `tools/gen_artifact_models.py` makes sigil_stone, sigil_stone_blighted and `artifact_<kind>_grown` for 13
  melee kinds (predicate `relicforge:grown`).
- Annex hooks, not wired (the Annex thread owns that code): Annex step 7 rewards can use `gameplay/sigils_annex` or
  `SigilDrops.annex(seed, tier)`; Attention's rate (step 5 "key risks") can multiply by 1.25 per
  `SigilService.marks(player)` (Q76A).
- Safety: invoke aims only at foes (`Allies.foe`), a creature's point stands just short of it, a miss drops to the
  ground; sigil bolts carry `"spare_caster": true` (`Summons.SPARE`); a grown weapon's sweep neither crits nor fires
  blow rules again (`SigilPowers.sweeping()`); grow toggles at most every 10 ticks; one sigil on two pieces shares its
  cooldowns (`GearRule.cooldownKey()`); a held reveal with the "held" flag refreshes without its pulse.
- Known: in the Annex, setting a haul stone makes the piece haul (Haul.onAnvil), which keeps haul honest but can
  surprise; a held weapon with Colossus and an invoke sigil fires both on one press.
- Debug: `/relicforge sigil [any|blighted|<id>] [rarity]`; creative Artifacts tab lists each sigil.
- Tests: `SigilTest`. Not playtested.

## rf271: the Annex, step 4a: districts (Jams: "On to step 4")

Design: project files blight/blight-annex-design.md section 2.3. Step 4 is split: 4a districts (this), 4b their raid
sites with exit seals, 4c Constructs.
- `AnnexPlan.District` (FOUNDRY_YARDS, REFINERY_FLATS, MAST_FOREST, INDEX_CLOISTERS, SIPHON_FIELDS, CONVERGENCE):
  3 to 5 per region from the seed, Foundry Yards always, Convergence only at tier 3+ (40% there, +15% a tier), laid
  as wedges round the Beachhead (`bounds`, wavy `border(i, r)`). `district(x, z)`, `toBorder`, `causeway`. Each has
  its yard mix (`District.kind(roll)`) and the "fleck" lit in its ground.
- `Kind` gains INDEX (HivePlan.index), SIPHON (HivePlan.siphon at `rise = -PIT`), TANK (`tankShape()` over the
  ground's pool) and SPIRE (SpirePlan at strain + 30, `spireAt()`, `spire()`). `Yard` carries its district.
  `ground(yard)` is how far its ground reaches; `yardsByChunk` (built in the constructor) is how `ground()` finds the
  pits and tanks under a column. A pit column under another yard's plinth stays ground.
- The Grid: causeways raised a block, `CAUSEWAY` 3 either side of every border from the ring (`RING`, round the
  Beachhead) to the edge; pylons every 16 (`pylons()`). Yards keep `ground + CAUSEWAY + 2` off a border.
- Refinery Flats: tanks (`TANK` mean 15): ichor (`Fill.ICHOR` = blight_resin) three deep to `ICHOR_TOP` (ground - 2),
  a ledge a block up inside a membrane lip open on the spokes and at catwalks, two catwalks (gantry tops) crossing at
  an island with a vent stack; vent stacks outside on the spokes. Trunk conduits only run through the Foundry Yards and
  Refinery Flats (`District.trunks`).
- Siphon Fields: pits (`PIT` 8 deep) stepping up 2 every `PIT_STEP` 3, a ramp up each spoke (`pitTop`), lit inner
  edges and thorns on the steps (`pitFace`). Pits next to each other merge.
- Mast Forest: extra Masts between the yards where their footings fit, pickets (truss, cap, lens turret) at the relay
  spots and on the lines between rows (`forest()`). `turrets()` lists every TURRET cell.
- Index Cloisters: walls 2 thick, 6 high along the lines between rows (`cloisters()`), comb shelves, pillars every 8
  (lens on every other), a SPECIMEN case between, a gate every 32. The generator fills SPECIMEN cases with
  `hold(kind)` from the region's kinds.
- Convergence: the Spire half way out along the district's middle (no yard within radius + 36), lattice/vein fills
  (`Fill.LATTICE`, `Fill.VEIN`), veins lit in the ground; its seal place is a glyph until 4b.
- `spot(yard)`: where each kind prints (Foundry bed, tank island, Index court, terrace rims); `AnnexLife.bed` prints at
  any yard's spot now.
- Runtime: `AnnexDefences` (turrets near players each second, `Defences.annex` every tick with sight 40, halved for
  sneaking; a lock is `Attention.Noise.SIGHT` 0.25 and an action bar line; state keyed `-0xA22E_0000 - cell`, forgotten
  on close). `Pressure.districts` names the district on crossing (action bar, `annex.relicforge.district.*` and
  `.hint`), reset on arrival. Noise in the Index Cloisters counts ×1.5 (`Pressure.INDEX_NOISE`,
  `Attention.noise(n, scale)`).
- Preview: `tools/annex_preview/render.sh <out> [seed] [tier] [cell]` draws the map (districts tinted) and one yard of
  each kind (`KINDS="SPIRE MAST"` to pick). `AnnexDump near ... <KIND> [DISTRICT]`, `AnnexDump districts`.
- Not yet: the Mast Forest's Static on relics, Convergence filaments to the Masts, the Ledger map page.
- Tests: `AnnexDistrictsTest`. Not playtested.
- Review fixes (same commit): no yard's ground reaches the ring causeway (pits dug through it before) and ring pylons
  skip yards; `AnnexDefences.idle` lets go of locks and stops ticking a region nobody is in; turret and district
  state cleared on server stop (`clearAll`); per-tick strain from `AnnexPlan.strain(tier)`.

## rf267: Hegemon filaments and rivets (Jams: rings racing along the lower limbs; untextured boxes on the rings)

- `HegemonRenderer`: a filament's light is a steady tapering rod through its collars, not three thin wound strands
  (at any distance they aliased into bands racing along the limb, the flicker rf266 didn't catch). Rotor ticks are
  short radial bars in the light tone instead of big nacre cubes; cage joints are light-tone knots; every remaining
  nacre rivet is drawn at 60% size so it reads as inlay. Picture: blight/hegemon-detail/strider_rf267.png. Not
  playtested.

## rf272: the Annex, step 4b: sites with exit seals (Jams: "On to step 4")

Design: project files blight/blight-annex-design.md section 4. One raid site in each district, on the yard of its kind
nearest the wedge's middle at 0.58 R (`AnnexPlan.sites()`); one is the key's main site (`Site.main`, `main()`, for
step 5's key drop). `Site(kind, yard, objectives, exit, boss, slots, radius, main)`; `SiteKind` carries its district,
yard kind and strain (+10 to +30 on its boss and guards); `siteOn(yard)`.
- Plan: `Fill.KNOT` (a site's objectives; blight knots in game) and `Fill.DOWN` (the Spire's open seal). `siteWorks`
  sets the knots and a lit landmark column (`LANDMARK` 21 high; the Siphon Head's over its crest).
  - Printer Hall (Foundry Yards): knots in up to four frame pillars, head high; `slots` for its Print's heart nodes.
  - Tank Breach (Refinery Flats): valves (knots) in the tank's lip on the spokes.
  - Crown (Mast Forest): its Mast swaps for `Kind.CROWN`, `CROWN_SCALE` 1.35 larger (what stood too near gives way);
    objectives are its upper lenses; a gantry stair (`crownStair`, radii 3.2 and 3.8, three blocks of headroom cut)
    winds up and through a hatch in the top ring, coming out on an odd spoke between the turret prongs.
  - Vault (Index Cloisters): reliquaries (knots) in the court's cases.
  - Siphon Head (Siphon Fields): a wider bore (`HEAD_BORE` 3.5) to `FLOOR + 2`, open over the top (the Siphon's own
    rim cut away) so its winding stair comes out on the floor, the knot on the comb at the bottom (the way down for step 6).
  - Crucible (Convergence): the Spire's seal is `Fill.DOWN`.
- Runtime `AnnexSites` (state per site in `Breaches.Region.sites`, saved as "Sites"; `blind` saved as "Blind"):
  stages DORMANT, ACTIVE, DRAINING, BOSS, CLEARED, run once a second by `second()`.
  - Printer Hall prints every 6 s near it (cap 8) while its knots stand; then a BlightSovereign Print rises.
  - Tank Breach: breaking a valve opens a 90 s window for the rest (missed: they regrow); then the ichor drains a
    layer every 10 s and a pack of 4 prints climbs out (Constructs replace it in 4c).
  - Crown: clears when its lenses are all broken; then the region is blind: Mast Forest turrets stop and Attention
    rises at 0.75 (`Pressure.CROWN_BLIND`).
  - Vault: noise of 1.2 within 8 blocks wakes a Warden-hosted Sovereign; break the reliquaries unheard and it clears
    quietly.
  - Siphon Head: 3 guards when someone comes within 12 of the knot; clears when the knot breaks.
  - Crucible: crouching on the Spire's seal (`Holds.travel` -> `descend`) makes and enters a Crucible
    (`Crucibles.Source.ANNEX`, skipped by the Ledger); winning it clears the site (`crucibleWon`); a region closing
    abandons it (`closing`) so it leads home.
  - Clearing (`clear`) sets an open exit seal at `Site.exit`, adds `Attention.SITE_STEP` 10 (`Attention.add`, taken
    even under a Lantern) and tells the party. Bosses and guards carry `relicforge_annex_site_cell`/`_site` tags
    (`onDeath`). Knot breaks make no noise.
  - Arriving names the main site's way and distance in chat.
- Debug: `/relicforge annex sites`, `annex sites clear <n>`. Preview: `SITES=1 render.sh ...` draws each site;
  `AnnexDump sites`.
- Tests: `AnnexSitesTest` (a site per district, one main, knots where they say, exits on their ground, the Siphon
  Head's bore and the Crown's stair climbable by a walker search, every lens in reach). Not playtested.
- Review fixes (same commit): the Crown is picked first and never clears a Spire, so it can't take another site's
  yard; a Tank Breach's pack only loses a guard to a death or a real removal (not to unloading); valves regrow over
  anything replaceable; a cleared site's leftover guards are dismissed (and on close); a seal whose chunk isn't loaded
  is set the next second (`State.seal`); Attention's waiting step is saved ("Step"); `onDeath` skips cancelled deaths.

## rf273: the Annex, step 4c: Constructs (Jams: "On to step 4")

Design: project files blight/blight-annex-design.md section 4 ("Creatures"). The Annex's elites: small bodies of the
Hegemon grammar. Not the Works' `BlightConstruct` (rf211, Lancets folded together); this is `AnnexConstruct`
(entity `relicforge:annex_construct`, shown as "Construct").
- `core/blight/annex/ConstructPlan`: `of(seed, strain)` (cached) grows a body with `HegemonGen.generate` at strain 100
  within `Limits(26 parts, 1 core)`, of any class but the Anchor, then `shrink`s it so its widest or tallest measure is
  `span(strain)` (3 blocks at strain 125 up to 8 at 350), and picks 2 to 4 of `HegemonMoves.options` by weight (tries
  8 seeds for one with 2+). `health` 40 x `Strain.health`, `armour` `Strain.armour`, `damage` half a Hegemon's,
  `reach` 0.6 of a Hegemon's + 2 (never past 24), `TELL` 18 ticks.
- `entity/AnnexConstruct`: only the seed (synced LONG) and strain are kept and sent; both sides grow the same body.
  Hitbox from its size (at most 2.6 wide, 4.5 tall). Goal `KeepInReach` closes to 0.75 of its shortest move's reach.
  On the server every 10 ticks it picks a ready move in reach (`HegemonMoves.pick`), tells for 18 ticks (synced focus
  part and tick: the renderer lights the vein to that part; a slam's ground is ringed), then lands it: BEAM (line of
  sight), PULSE (ring on the ground, jump it), LANCE (a line to where you stood), SLAM (the marked ground), LASH,
  TETHER (pulls you in), VOLLEY (along its spokes), DIVE (it lunges, hitting what it runs into once). Its moves skip
  the Annex's own (`foe`). Cooldowns are half a Hegemon's + 1 s.
- `client/blight/AnnexConstructRenderer`: `HegemonRenderer`'s chitin and light passes on its pose (rolling, coiling
  and pacing as it moves), plus the tell.
- Where: `AnnexLife.construct` (cap `6 + tier / 2` a region; region strain + Attention's + extra). A Tank Breach's
  pack is 2 Constructs and 2 prints; a Siphon Head's guard 1 and 2; each Hunter team leads with one (+30).
  `AnnexLife.annexBorn` (prints and Constructs) now drives the Ward Lantern's push and Attention's hit/kill noise.
- Debug: `/relicforge annex construct [strain] [seed]` (anywhere). Preview:
  `tools/hegemon_preview/ingame.sh constructs <strain> [count]` (a 1.8-tall person beside each, one scale).
- Not yet: Kernel Shards from them (step 7), their own key risk (Second Mind, step 5).
- Tests: `ConstructPlanTest`. Not playtested.
- Review fixes (same commit): `HiveMind.kin` and `Defences.kin` count Constructs (prints, set pieces, thorns and
  turrets leave them be, and a print's blow on one is cancelled); a Construct drops a target of the Annex's own and
  never strikes one; `KeepInReach` ticks every tick (it never repathed for half of them); VOLLEY's spokes start at its
  quarry; fewer particle packets; its pose reckoned once a tick on the server. Known: the cap counts loaded Constructs
  over the region's box.


## rf274: Hegemon flicker, the real cause (Jams: a Six-Spar Spire's lower limbs still flickered after rf266/rf267)

- `HegemonRenderer.render`: big Hegemons run past the near box budget, and the budget cut its deepest parts. The
  light pass spent the budget again with a count that changes every frame (pulses, flakes), so the last parts (a
  Spire's lower filaments) were cut in and out frame to frame. Now the budget is spent once on the chitin pass, the
  light pass draws exactly the parts drawn, and the cut is kept per Hegemon (`CUTS`) until its tier or standing parts
  change. The detail tier has 4 blocks of hysteresis (`tier`). Not playtested.

## rf275: Hive footings (Jams: a Hive's base should put chitin all the way down to the ground)

- `HiveLayout.footing` (pure): every column of a Work whose lowest cell is solid and on or under its floor is filled
  with chitin down to the ground (up to `FOOT_DEEP` 32); round them a skirt flares out `SKIRT` 6 blocks, two down for
  each one out from under the plating, filling only where the land falls away, so on a slope or a cliff edge the Work
  stands on a talus instead of hanging off its 3-block terrace slab. Bores, cuts and hanging parts get none.
- `HiveWorks.cells` adds the footing as FILL cells (placed only into air, plants or water; `footGround` looks through
  leaves and the chitin already set). `SHAPES` is 4, so standing Works are raised again once to grow their footings.
- Preview: `PlanDump hive <strain> <seed> <out> steep[,flat-foot]` lays a Hive on a hillside (before/after).
  Pictures: /mnt/project-files/blight/footing/. Not playtested.

## rf276: Annex playtest fixes: titles, Purge wall, recon beams, strut joins, the Collapse fog and the Cataclysm

Jams's first look at the Annex: the Hunted and Purge titles ran off the screen, the Purge wall and recon tower beams
looked thin, tank struts stopped short of the gantry catwalks over them, and the Collapse needed to look like
something. Jams picked "Fog and Hegemon" for the Collapse.
- Titles: each stage's subtitle is a few words ("Hunters are coming", "Get under a roof", ...); the long line is
  `annex.relicforge.stage.<stage>.info`, sent to chat once by `Pressure.reach`.
- `network/AnnexPacket` now carries the Purge's angle and start, the Collapse's start and the giant's angle
  (`Pressure.packet(r)`); `client/blight/AnnexFx` draws from it. Protocol 64.
- The Purge wall (`AnnexFx`, additive): a sheet of light in fading strips with bright edges and a ground line,
  rising blueprint bars, filaments, a hex comb flickering near the camera, sparks and a hum. Its damage is unchanged
  (the server no longer spams dust).
- The Collapse: a rolling wall of fog closing in (an opaque back sheet and four translucent rolling layers,
  `RelicRenderTypes.FOG_WALL`), the view's fog pulled in near and past it, smoke, ink and lightning along it. Past the
  edge a player takes magic damage, Wither and Blindness; any other living thing (not Constructs) past it near a
  player is unmade in smoke. The ground no longer drops away.
- The Cataclysm (`blight/annex/Cataclysm` on the server, `AnnexFx` on the client): a giant Strider grown from the
  region's cell (strain 400, 1.8 scale) strides round the fog's edge (16 blocks a second toward the player furthest
  out), half seen through it, and every 7 to 10 seconds reaches out of the fog at a player within 56 blocks of the edge:
  a limb with a claw, a closing hex on the ground, 2 seconds to move, then 10 + strain x 0.06 magic damage within 4.5
  blocks and a fling toward the fog (`AnnexReachPacket`, an action-bar warning, a roar). Client only for the body:
  nothing to hit. Forgotten when the region resets.
- Recon towers (`TurretRenderer`): dashes of light run down the sight line, a hex mark closes on the target as it
  charges (white and doubled when held), and the shot is a `WorldFx` beam with a white-hot core, flashes at both ends,
  a ring and sparks where it lands.
- Struts: `BlightStrutBlock.End.REACH`: an upright strut under a top-hung gantry (or over a floor gantry) runs on
  through that block's open part to the grate with a flange (models `blight_strut_reach_hi/lo`), so tank and other
  catwalks stand on their posts. `HiveWorks` re-joins old struts as its builders pass.
- Not playtested; no offline preview of the fog, wall or giant yet.
- Review fixes (same commit): the turret's shot shows even when its update arrives late (lag); the Collapse kills
  (not discards) what it catches and only smothers pets, mounts and ridden things, never armour stands; a giant's blow
  whose moment passed while no one was there is dropped, not landed unwarned; a closed region forgets its giant.

## rf277: the Annex, step 5: key risks, key drops, the Annex records page, key imprints (Jams: "Then onto step 5")

Design: project files blight/blight-annex-design.md section 6.
- `core/blight/annex/KeyRisk`: the Ledger's three (No Healing, One Life, Hunted) and the Annex's five (Lightless, Swift,
  Sealed, Choir, Second Mind), each with its pay (x1.3 to x1.6) and strain (`(pay - 1) x 50`, 15 to 30). `roll(seed,
  tier)`: three chances at 10% + 6% a tier (at most 80%); `add` (at most `MAX` = 4) and `reroll` for imprints.
- Keys carry them (`BreachKeyItem` "Risks" bits; the tooltip lists them and the pay). A region keeps its key's
  (`Region.risks`, saved) and `Region.strain()` (tier's + risks') is what every print, Construct, guard, boss, turret
  and blow now uses (Attention's share still on top).
- What each does: No Healing cancels heals in the region; One Life bars someone who died there from going back in
  (gate, cache reopening); Hunted starts the region just short of Noticed, and creatures within 32 blocks with
  nothing to fight come for you; Lightless pulls the client's fog in to 22 blocks, near black (`AnnexPacket` carries
  the bits, protocol 65); Swift doubles Attention's rise; Sealed keeps cleared sites' exit seals shut; Choir: a
  creature hunting one of you wakes everything within 40 blocks with nothing to fight (a screech); Second Mind: a
  minute after the gate opens, a named Construct at +60 strain wakes 40 to 96 blocks from one of you (whatever the
  region's Construct cap) and hunts the nearest of you from then on. Made once.
- Key drops: clearing the main site (`Breaches.mainCleared`, from `AnnexSites.clear`) drops a key for tier + 1 at its
  exit, and a second at this tier if no one in the party has died there (`Region.fallen`). Both rolled with risks,
  glowing, never despawning, and haul (lost if you die before you're out). Once a region.
- Records: `Breaches.records()` (saved; `core/blight/annex/AnnexRecords` keeps the 12 hardest: tier, then pay, then
  earliest) with the party's names; the Ledger's new Annex tab shows them to legends (others see it sealed). Tabs are
  narrower to fit four. Deepest Underbelly floor comes with step 6.
- Key imprints (`KeyImprintItem`, `relicforge:key_imprint`, "Mode" add or reroll): use with one Breach Key in the
  other hand. The Bargainer sells both at legend rank (36 and 28 ichor, two each).
- Debug: `/relicforge annex key <tier> [risks...]` and `/relicforge annex open <tier> [risks...]` (names like
  `swift second_mind`). Ledger sheets: tools/ledger_preview (annex.png, annex_sealed.png); copies in project files
  blight/annex-step5/.
- Not yet: the pay multiplier only shows; step 7's rewards will read it. Tests: `KeyRiskTest`. Not playtested.
- Review fixes (same commit): deaths in a Spire's Crucible count for the region (One Life, the clean second key;
  `AnnexSites.crucibleRegion`, `Crucibles.holds`); deaths count only for the region you're standing in; Second Mind
  wakes a minute after the party first lands (`Region.landed`), goes with the region's Hunters when it's dismissed,
  and is forgotten when killed; Choir: each creature screeches once and what it wakes stays quiet (no cascade, no n²);
  the key message goes to the whole party (a Crucible clear); Ledger tabs a little wider, long labels shrink, the rank
  name drawn smaller so the Renown count never runs into it.

## rf278: the Collapse fog fills your view (Jams: it wasn't wide enough to cover the view)

`AnnexFx.fog` drew a fixed arc of the ring (about 240 blocks either side of you), so looking along the wall, or with a
wide FOV or a long view distance, you saw where it stopped. Now it draws every part of the ring within your view
distance (`visibleHalf`: the ring's points within `gameRenderer.getRenderDistance()` + 24 of the camera, the whole
ring when it all is), in segments of about 5 blocks, and its opaque back wall rises to y 720 so no sky shows over it
when you look up. The Purge wall reaches as far as you can see too. Not playtested.

## rf280: the Annex, step 6: the Underbelly under the Siphon Heads (Jams: "Then on to step 6")

Design section 2.4. Clearing a region's **Siphon Head** opens a mouth (an open DOWN seal, Annex-coloured, two blocks in
front of the site's exit; `AnnexSites.mouth`) and tells the party. Crouch in it and you go down.

- **Stretches.** The Underbelly goes down in stretches of 5 floors (core `UnderbellyPlan`), each a `Holds.Hold` in the
  pocket made by `Holds.addStretch` (`Hold.annex` = the region's cell, `Hold.stretch` from 1; saved as Annex/Stretch;
  `pocketOnly()` treats them like outposts: no Heart, no collapse up into the world). Floors 1-4 of a stretch are
  Works floors, the fifth a Sovereign's Throne hall; when the fifth is a 10th floor its Throne stands empty over a
  Crucible (`Crucibles.underbelly`, the rf202 hook, now with a hive id; origin one pocket row past the Holds, slot
  `cell*8+7`). Floor N's strain is the region's strain + N (`Holds.strainOf` replaces `HoldPlan.floorStrain`
  everywhere and asks the Underbelly first). Floors grow as you reach them (`growStrain`).
- **Aspects.** Each stretch takes the aspect of a place the Blight has eaten (`Underbelly.eaten`: the aspects of the
  world's Hives, never ANNEX; five defaults if none). The design said per floor; per stretch keeps a Hold one
  aspect.
- **Seals.** Floor 1's up seal goes back to the Annex mouth (or the previous stretch's hall). Killing a hall's Sovereign
  (`Holds.dethroned` -> `Underbelly.dethroned`, Ledger credit, no collapse) cuts its Knot: a DOWN seal at the throne
  goes on to the next stretch and an **EXIT** seal beside it extracts you home with your haul (`Breaches.leave` allows
  it below). Winning a Crucible (`Crucibles.won` -> `Underbelly.crucibleWon`) does the same from the arena.
- **Rules below.** Haul is marked and kept below as in the Annex (`Haul.onPickup`/`sweep` use `Breaches.where`);
  deaths below drop their cache in the region (`onDrops`) and count for One Life; logout and region upkeep count
  players below; a region closing sends anyone below home and removes its stretches (`Underbelly.close`).
- **Records.** `Breaches.reached`: each region's deepest floor, and the world's deepest (saved "Deepest"), told to the
  party every 5th floor it beats. The Ledger's Annex page shows it in a "Deepest below" footer.
- Debug: `/relicforge annex underbelly` describes the stretches under the region you're in; `annex underbelly <floor>`
  takes you there (growing it first). `UnderbellyPlanTest`. Not playtested.
- Review fixes: the Ledger skips Underbelly halls and their Crucibles (no contracts on them); crafting, anvils and
  smelting below make haul too, and Ossuary loot below is haul; a Crucible stretch's Hegemon takes the aspect of the
  stretch above as it was built; deaths below cache at the Beachhead; a region closing also sends home anyone in its
  Underbelly Crucibles; with Sealed, no Exit opens below either (the way down still does).

## rf279: Backrooms bosses, step 1: Department Heads and the Custodian (Jams: questions 79-88, all recommended, 80C/84C)

Design: project files backrooms/bosses/backrooms-bosses-design.md (answers in section 9). Not playtested.
- **Lair.** `core/backrooms/pieces/UnfinishedRoom` (two storeys, half-built partition runs, lone desks, soaked middle,
  dead lamps, missing tiles; weight 0). `BackroomsLayout.lair(rx, rz, epoch)`: one region in each 4x4 group of
  regions is the group's, open at 60% of its epochs; `place()` puts the room there in place of the tall piece.
  `/relicforge backrooms piece unfinished_room` finds one.
- **`backrooms/BossLairs`** (SavedData, Lobby only): stepping over the threshold rises the boss across the room from
  you (the Mutant's arrival), "Management will see you now."; it checks in every second; while it lives
  `BackroomsShuffle.pinned` holds its region; on death the lair is closed until the region shuffles (a later epoch can
  grow a fresh lair). A boss gone missing (not seen for 10 s) is called up again on the next entry.
- **`core/backrooms/boss/BossSheet`**: a level's boss as data in Java (step 1 has `LOBBY`): health/attack ladder
  (240, Mutant x0.8), relic rank (Uncommon), origin, crowns, parts (`slot:id`: fixture, head, legs) with the room move
  each gives, the signature (Rearrange), stage pulls. `startParts(seed)`: a crown plus parts to 3 parts and 3+ moves.
  `BossBodies.roll`: a Mutant's body wearing them (head and legs first, then fixtures; rerolled until all fit).
  `BodyGenome.withHead/withLegs/withArms` keep fixtures.
- **`entity/DepartmentHead extends MutantFacsimile`** (hooks added to the Mutant: startRelics, awakens, rollRelic,
  usableRelic, mutateBody, afterMutate, shedBody, stage(), bossEvent()). Yellow bar, title "the Custodian of Floor N"
  (lair seed). Room moves (own state machine, 1 s tell, 7 to 11 s apart, quicker each stage): Rearrange (wallpaper
  walls slide up along 2+stage lines for 8 s, one between it and its target, never through anyone), Lights Out
  (every panel in the room lent unlit 6 s), Damp (carpet DAMP 2 round it 10 s), Hum (Nausea + Weakness), Noclip
  (behind its target). `LentBlocks.lendQuietly`: no cracks or crumble. Stages don't grow flesh: the next part from the
  sheet goes on and up to 28 matching blocks (panels and tiles, partitions, desks and monitors) are pulled off the
  room (not lent: the room comes back when the region shuffles; placed blocks and block entities are left).
- **Relics** (questions 83, 85): two Uncommon with Lobby provenance (`RelicGenerator.generate(..., origin)`;
  `BearerService.usable` lets only a Department Head carry origin entries). On death the top damager gets one of
  them, everyone else with 15%+ of the damage a fresh roll of the same rank and origin, straight into the inventory,
  level 1, with "Requisitioned from the Custodian of Floor N". Plus the Mutant's shards, a **name badge** (title,
  level, day) and a **ceiling tile scrap**.
- **Requisition (Level 0)** (`RequisitionItem`, question 80C): remains + ceiling tile scrap + Rare shard; in the Lobby,
  calls a fresh Custodian 6 to 9 blocks off (behind you if it can). `/relicforge backrooms boss` does the same anywhere.
- **Provenance** (core/axis/Provenance, `AxisEntry.origin`): see the Lobby's five entries (noclip blink through 4
  walls, lights_out, damp, housekeeping, rearranged) and the rules in the design's section 4; forging re-rolls origin
  entries only if an input carries that origin (84C). Motif `struck` rules now fire (`ReactiveService.damaged`).
- **Fixtures** (`BodyPart.Slot.FIXTURE`, cube `tex`/`tex_faces`/`fit`/`glow`, genome `fixtures`, `client/facsimile/FixtureLayer`
  draws block-atlas faces): the Custodian's troffer_carapace, cubicle_pauldron, carpet_mantle, ceiling_cables,
  head crt_head and leg swivel (`level:lobby`, never rolled on ordinary bodies). Torsos gained a fixture-only "nape"
  socket. Previews: tools/fixture_preview.py; project files backrooms/bosses/step1/.
- Tests: DepartmentHeadTest (lair frequency, rolls, bodies fit the room), ProvenanceTest, FixtureTest.
- Next: step 2 (Parkade, Boiler Rooms, Pool Rooms bosses) when Jams says; a playtest of the Custodian first would help.

## rf281: Backrooms floor relics: 112 floor-themed entries for each floor's Facsimiles (Jams: 89C, 90A to 95A)

Design: project files backrooms/floor-relics/floor-relics-design.md (answers in section 5, as built in section 6). Not
playtested.
- **Entries** (`core/axis/FloorEntries`, added last in `DefaultAxisPool`, exported): 14 per level, each with origin
  `relicforge:floor/<level>` (`Provenance.floorOf/levelOf/isFloor`). Of those 14, 12 are stock: two conjured forms, a
  delivery, three payloads, three motifs, a boon, a trigger and a modifier. The other 2 are player-only finds.
  Like the Lobby's five, they never roll on ordinary relics.
- **16 forms** have their own models (tools/gen_conjured_models.py `FLOOR_MODELS`; the hardback blocks like a shield)
  and sounds (tools/gen_form_sounds.py `FLOOR_SOUNDS`, `form.<id>`). Preview: project files
  backrooms/floor-relics/forms.png.
- **`core/backrooms/FloorStock`**: per floor the origin, colour, lean and finds, plus chance 0.35 (elite 0.6) and the
  home bonus (x1.15 power, 15% refund).
- **`RelicGenerator.generateWith`** builds a relic around exactly one given entry on any axis. Deliveries it fits on
  are favoured, and it reseeds until the entry is placed. `generate(..., origin)` also allows the level's floor stock
  (94A).
- **Arming**: `Facsimile.arm` passes its level's floor to `BearerEvents.arm(..., floor)`. Each relic has a 35% chance
  (60% for elites) to be built around a weighted stock entry. `BearerService.carriesOrigins` lets a Facsimile carry
  relics whose origins are all its own floor's stock.
- **Home floor** (92B): `MotifRuntime.atHome` gives a player's relic with that level's provenance (stock or boss) the
  bonus on that level.
- **Shows** (93A): `RelicItem.floorLines` adds "Found on the X." or "Handed in at the X." in the floor's colour, plus
  the home line, which is lit on that floor. `client/FloorTooltipTrim` colours the tooltip border.
- **Lost Property** (91A): `backrooms/LostPropertyBlock` (floor 0-7, facing, empty; textures from
  tools/gen_lost_property.py, preview at project files backrooms/floor-relics/lost-property.png) and
  `backrooms/LostProperty` (SavedData). Rarely, a container appears against a wall out of sight, never within 128
  blocks of another. Opening it gives one relic around a find, tagged `HandedIn`.
  `/relicforge backrooms lost_property <floor>` places one.
- `Twins.twinOf` prefers a boss origin over floor stock.
- Tests: FloorStockTest (counts, valid entries, never ordinary, generateWith places one, Facsimiles can carry stock
  but not finds, boss relics may roll stock). ProvenanceTest now allows the floor stock origin.
- Next: playtest. Watch for floor relics showing up too often or too rarely on Facsimiles, and for Lost Property
  spawning too often or too rarely.

## rf282: Backrooms bosses, step 2: the Attendant (Parkade), the Foreman (Boiler Rooms), the Lifeguard (Pool Rooms) (Jams: "Start on step 2")

Design: project files backrooms/bosses/backrooms-bosses-design.md (sections 3.2 to 3.4). Previews in backrooms/bosses/step2/.
Not playtested.
- **Generic machinery.** `LevelPlan.lairArena(rx, rz, epoch)` (the box a level's boss fights in, or null) and
  `LevelPlan.lairRegion` (one region per 4x4 group, open 60% of epochs); `BossLairs` is now every level's (arenas cached,
  wake message `message.relicforge.backrooms.boss.wake.<level>`, pins its region while the boss lives, closed until
  the region shuffles once it dies). `BossSheet.ALL` holds every level's sheet (material and title per sheet).
  `entity/boss/RoomMoves` is a level's moves (tell, land, madeOf, tick, onStage, ready, gone), one per level in
  `BY_LEVEL`; the Lobby's moved to `LobbyRoom`. `RequisitionItem(level)` per level; `/relicforge backrooms boss [level]`.
  A Department Head's relics may also roll its level's floor stock (rf281, 94A).
- **The Attendant of Bay N (Parkade).** Lair: a roof region with fuller bays, every lamp lit, a ticket booth.
  Crowns: the car shell on hand-legs (most often), the ticket booth, the ramp coil; parts headlight eyes, barrier arm,
  sodium lure, payment machine, car doors. Moves (`ParkadeRoom`): High Beams (signature; lamps out, two tracking
  beams, blinding cone, a charge down them), Barrier (an arm sweeps round at shin height: jump it), Pay and Display
  (Marked, the fine lands 5 s on, 1.5x if you ran), Car Alarm (parked cars become lesser Facsimiles), Exhaust (reverses
  off in a cloud). Stages pull whole cars, a lamp, the booth. Material: headlight lens. Relics (origin
  `relicforge:parkade`): Ram Raid (dash, "ram" look), High Beams, Pay and Display (new `later` effect), Car Alarm
  (struck), Exhaust (new `cloud` effect). `DepartmentHead.lesser`; an `area` with target self centres on the caster.
- **The Foreman of Line N (Boiler Rooms).** Lair: a two-storey processing hall with hanging forms, a catwalk and valves
  on every free wall spot. Crowns: belt spine, boiler belly, press head; parts hooked forms, gauge eyes, steam pipes,
  band saw, press ram, scald vat. Moves (`BoilerRoom`): Line Speed (signature; every belt runs fast, `ProcessingBlock.RUNNING`),
  Stamp (hazard square, then the press), Scald (steam cone), Batch (hanging forms drop as lesser Facsimiles), Pressure
  (passive gauge on the boss bar; turn a wall valve, `BackroomsFixtureBlock.use`, to bleed it, or it blows).
  Stages pull belts, the press, a vat. Material: pressure gauge. New `relicforge:steam` damage type; payload `damage`
  can name its `type`; `set_block` `line` shape and `ground` replace word; delivery `belt` setting. Relics (origin
  `relicforge:boiler_rooms`): Conveyor, Stamped, Scald, Overpressure, Quota.
- **The Lifeguard of Lane N (Pool Rooms).** Lair: the lido hall, always drawn. Crowns: lifeguard chair (legs),
  springboard jaw, drain face; parts tile hide, high board, lounger cage, rescue float, lane ropes, gills, pool-light
  eyes. Moves (`PoolRoom`): Undertow (signature; pull to the deep end, air drained), Whistle, Lane Rope, Belly Flop (off
  the high board), Quiet (under the water, unseen). The water rises a block per stage (lent, kerbed at the hall's ring,
  given back when it dies: `LentBlocks.giveBackNow`). Material: lane rope float. Relics (origin `relicforge:pool_rooms`):
  Lane Rope (chain, "rope" look), Undertow (`gravity_well` `drown`), Chlorine, Wet Floor (lent `wet_tile`), Deep End.
- Review fixes: see the commit "rf282: step 2 review fixes".
- Tests: ParkadeBossTest, BoilerBossTest, PoolBossTest; renders via tools/lifeguard_preview.py and scratchpad scripts.
- Next: step 3 (Mall, Hotel) when Jams says; a playtest of the three first would help.

## rf283: the Boiler Rooms' processing hall rails hang from the ceiling (Jams: "The bars on top of the boiler room lair's girders don't look connected to the ceiling.")

The rail model's hanger post reaches one block up, which meets the ceiling in an ordinary plant (rail right under it)
but stopped three blocks short in a lair's two-storey processing hall. `BoilerLevel.hanger`: two blocks of chain over
every rail column there, from the post's top to the ceiling. Not playtested (the offline preview draws no chains;
checked with a tile dump).

## rf284: the Annex, step 7a and 7b: site prizes, Kernel Shards, Reclaimed relics, Lattice Ingots, trophies (Jams: "Start on 7")

Design section 8. Step 7 is split: 7a and 7b here, 7c (Blight-touched relics: Grafts and Marks, section 8.1) next.

- **Site prizes** (core `AnnexRewards`, server `AnnexPay`). Every cleared site drops a prize at its exit, glowing and
  marked haul: relics (level 8), artifacts, ichor, Kernel Shards, Lattice Ingots, Reclaimed relics and sigil stones,
  by kind (Printer Hall 1 relic + 1 artifact; Tank Breach adds shards and an ingot; Crown 2 artifacts; Vault Reclaimed
  relics; Siphon Head 2 relics; Crucible shards and ingots on top of its Hegemon's own prize), growing with the tier.
  The main site adds a relic, ingots and a sigil (`SigilDrops.annex`, the rf270 hook). Everything is multiplied by
  the key's risk pay (`KeyRisk.pay`; fractions are a chance at one more): step 5's "pay waits for step 7" is done.
  The party (anywhere in the region or below it) gets Assimilation XP (2000 + 100 × strain) and Renown (2 + tier, +3
  for the main site), times the pay. Ranks: never Common or Uncommon; Rare falls and Mythic climbs with tier (8% at
  tier 1, over half by tier 10). If the exit's chunk isn't loaded (a Crucible won below), the prize and any main-site
  keys wait in `State.prize` until it is (this also fixes the step 5 keys dropping into an unloaded chunk).
- **Kernel Shards**: Tank Breaches and Crucibles pay them, ordinary Constructs drop one 30% of the time, a Second
  Mind two. Five shards make a Hegemon Kernel (shapeless recipe `hegemon_kernel.json`), so the Annex feeds its own keys.
- **Reclaimed relics** (Vaults): Fabled or Mythic (Mythic 20% at tier 1 up to 70%), level 8, saying whose they were
  (`RelicItem.setReclaimed`: "Reclaimed from the Annex's Index. It was X's."; X is a player whose effigy stands in a
  Hive's Index, `Hives.fallen`, or the world's name). 7c makes some arrive Blight-touched.
- **Lattice Ingot** (item `lattice_ingot`, Annex-only): the artifact material `annex_lattice`, tier 6, Fabled up,
  forged at the Workshop Hearth like the Kernel, with its own set **Latticed** (2: might, spirit, element power; 4:
  a quarter of hits burst in a 3-block area for 40%). Its power stays the Kernel's 1.4 (more breaks the armour-cap
  test); it is tougher, longer-lasting and leans harder. Data re-exported.
- **Trophies**: a Second Mind always drops its Model (`HegemonModelBlock.of` its Construct genome), other Constructs
  5% of the time; clearing a tier higher than any in the world's records drops an **Annex Banner** per party member
  (black, Hive-blue, "Annex Banner: tier N", lore naming the party and day).
- `AnnexRewardsTest`. Not playtested.
- rf284 review fixes: a party fighting in the Spire's Crucible now keeps its region open (it closed after 30 s with
  everyone below, losing the site prize, keys and haul); a pending prize clears before it pays (no repeats if a
  payout fails); Construct shards capped at 6 a region (`Region.shards`, saved) so Hunters can't be farmed; the
  Second Mind's prize is found by its region (wherever it dies) and pets' kills count; Annex Renown goes through
  `Ledger.earn` (rank-ups told, HUD kept up); prizes stop growing past tier 31 (`AnnexRewards.GROWTH_CAP`; pay still
  multiplies); tooltip lines for material tiers 5 and 6.

## rf285: a Facsimile looked at mid-stride stops dead (Jams: "a facsimile that was in motion doesn't fully freeze when looked at and they continue to slide towards their destination, IK breaking during the slide")

- `Facsimile.tickHold` (was the middle of `aiStep`) now runs *before* `super.aiStep`, so a look freezes it the same tick
  instead of after that tick's walk.
- `Facsimile.travel`: while `holding()`/`stilled()` (and nobody rides it) it drops its walk input, speed, jump and
  horizontal velocity, so nothing (MoveControl's last step, a lunge's carry, momentum) slides it on; it only falls.
- `HoldStillGoal` ticks every tick (it ran every other tick).
- Client: LimbRig/HandRig only freeze the feet once the drawn body has actually stopped (moved < 0.01 a tick); while
  the client catches up to where the server stopped it, the feet keep stepping instead of being left behind.
- Not playtested.

## rf286: the Annex, step 7c: Blight-touched relics (Grafts and Marks)

Design section 8.1 (61C), with its defaults. Sheets in project files blight/annex-step7/.

- **Grafts** (core `Grafts`): Accretion, Recursion, Conduit, Blueprint, Hive Sight, Rewrite, written as motif rules
  (the Blighted sigils' language) and grown 6% a relic level. Saved in `RankTraits.graft` (NBT `Rank.Graft`) like a
  Bargain, kept by `fitted` at any rank; forging (`RankRules.inherit`) always carries the first input's touch.
  Accretion, Recursion, Conduit and Blueprint ride the relic's own casts (`EffectProfile.rulesOf`); Hive Sight and
  Rewrite answer the wearer from anywhere in the core (`ArtifactRules.grafts`, cooldown shared per Graft).
  `MotifRuntime.attuned` now keeps the relic's rank (it dropped Bargains and would have dropped Grafts on
  element-rotating casts).
- **Touching**: put a Lattice Ingot on the Spatial Core's pyre with an untouched relic on the altar and press
  Sacrifice (`Sacrifice.touchSlot/touch`; relics on the pyre still feed it as before). Once per relic. Reclaimed relics
  from Vaults arrive touched a quarter of the time at tier 1, up to half (`Grafts.reclaimedChance`).
- **Marks** (`blight/Marks`, counted once a second): each touched relic in the core and each Blighted sigil worn
  (`SigilService.marks`, unused till now). Marked: a Hive's standing Works notice you from 64 blocks instead of 24
  (`Defences.seen`, within its territory), blighted creatures sense you 1.5× farther (`BlightBrewEffects.sense`), their hits
  on you count 20 strain higher (`Marks.onHurt`); two or more Marks on anyone in a region raise Annex Attention's rate
  ×1.25 each (`Pressure.second`).
- **Look**: `relic_touched` model (lattice ribs, a lit band and flakes over the crown; `relicforge:touched` property,
  tools/gen_item_models.py), Hive-blue flakes off your hands on each cast (`CastingService.castSideEffects`), a
  tooltip line and an explained block (power, growth, the Mark).
- Debug: `/relicforge annex touch [graft|none]` on the held relic. `GraftsTest`. Not playtested.
- rf286 review fixes: Recursion now buds its copy (kill rules run `afterimage` in `MotifRuntime.afterHit`, never
  from a copy; delay in ticks); hit and kill rules with a "cooldown" honour it per caster on the cast path
  (`MotifRuntime.ready`; also fixes data motifs that already said one); a marked player's notice is the Works' own
  check with a longer reach, not a 64-block ring outside the territory (which re-hushed the Hive every two minutes);
  Hive Sight's reveal is quiet (`held`); Rewrite heals 40% of max health (new `heal` param `max_share`, up to 60% with
  level); a touching ingot isn't counted as an unused offering.

## rf287: the Pool Rooms' lane rope outline runs along the rope (Jams: "Fix the hitbox of the pool lines as pictured, currently the hitbox is rotated 90 degrees off.")
- `PoolFixtureBlock`: the lane rope's north shape was east-west (x 0-16) while its model runs north-south (x 6-10,
  z 0-16), so the outline crossed the rope. Now `box(6, 0, 0, 10, 2, 16)`, turned with the facing like every piece.
  Collision stays empty (you swim through the ropes). Not playtested.

## rf288: pool lounger back props meet the backrest

Jams (with a screenshot): the poolside lounger's back supports don't touch the reclined back. The two props in
`gen_backrooms_levels.rf180_assets` stood at z 14-15 and stopped at y 12, a few pixels under and in front of the back's
top straps. They now sit under the top strap (z 14.35) and rise into its side tubes (y ~16.75), with a low crossbar
between them like the other leg pairs. Only `lounger_head.json` changed. Preview:
/mnt/project-files/backrooms/lounger-props/before_after.png. Not playtested.


## rf289: Backrooms bosses, step 3: the Floorwalker (Mall) and the Night Manager (Hotel) (Jams: "continue with the next step")

Design: project files backrooms/bosses/backrooms-bosses-design.md (sections 3.5, 3.6). Previews in backrooms/bosses/step3/.
Not playtested.
- **The Floorwalker of Unit N (Mall).** Lair: a three-storey atrium (always drawn in a lair region), mannequins along
  the shopfronts and round the fountain or carousel. The boss is a knot of arms with a shutter chest and a mannequin
  head, hung from a track (ceiling trolley, escalator handrail or hung sign; `DepartmentHead.hang`), following its
  target along the atrium's open middle and dropping to grab. It strings 4 to 6 of the room's mannequins as puppets
  (`core/backrooms/boss/Puppets`, lesser Facsimiles with mannequin bodies, `BossBodies.puppet`): 30% of a puppet's
  damage goes up its strings, the knot takes half while 3+ stand, cut strings regrow from unshuttered mannequins
  (`RoomMoves.hurt`; puppet ids in `roomData`). Moves (`MallRoom`): Display (signature), Closing Time (a ring of lent
  shutters, always with a way out), Clearance (unwatched mannequins step closer), Escalator, Mark Down (stacking
  Vulnerable). Stages pull mannequins, shutters, a sign. Material: mannequin hand. Relics (origin `relicforge:mall`):
  Window Display (sentinel, a lent mannequin, "mannequin" look), Five-Finger Discount, Closing Time, Clearance,
  Mannequin Challenge (sneak-cast freeze; the design's stand-still form was left to the existing "focus" entry).
- **The Night Manager of Room N (Hotel).** Lair: the hotel atrium (always drawn) with a lair-only ring of numbered
  guest doors (`HotelLevel.lairDoors`). Crowns: door chest, brass sconces, luggage cart; parts dumbwaiter head, key
  fobs, DND card, service bell, guest doors. Moves (`HotelRoom`): Room Service (signature; a bell at the arrival door,
  out one door and in another), Do Not Disturb (Silenced 3 s), Check-out (thrown out through the farthest door),
  Wake-up Call (lesser Facsimiles out of a guest room), Lights Down (lamps out, a chandelier drops). Stages pull doors,
  chandeliers, the reception desk. Material: brass room key. New **Silenced** effect (`ModEffects.SILENCED`,
  `NullZones.silenced`, checked on every cast path); "door" blink look. Relics (origin `relicforge:hotel`): Room
  Service, Do Not Disturb (silence + disarm), Check-out (banish), Late Check-out (undying), Turndown. The design's
  "copy of your own room" (haunt tech) was skipped: Wake-up Call uses a guest room.
- Tests: MallBossTest, HotelBossTest.

## rf290: the Lifeguard walks on water; step 3 review fixes

- Jams: "The poolrooms boss should be able to walk on water as its animations currently break when it's in the pool
  swimming." The Lifeguard's gills fixture no longer makes it aquatic; `RoomMoves.walksOnWater` (PoolRoom: all but
  while Quiet) lets `DepartmentHead.canStandOnFluid` stand it on water like a strider, float it up when under, and path
  over water (`entity/boss/WaterWalkNavigation`). Quiet keeps it under until it ends.
- Review fixes: lent mannequins never turn (`MallFixtureBlock.tick`) and give back even if turned (`LentBlocks`);
  `EffectPrimitives.boss()` counts Department Heads, Hegemons and Sovereigns (banish uses it); pickpocket marks a mob
  only if it took something; the Night Manager's chandelier falls; `CastingService.releaseCharge` honours Silenced;
  Closing Time checks a way out; no extra puppets after a reload; fewer string particles.
- Next: step 4 (School, Library) when Jams says; a playtest of steps 2 and 3 first would help.

## rf291: Backrooms bosses, step 4: the Principal (School) and the Archivist (Library) (Jams: "continue")

Design: project files backrooms/bosses/backrooms-bosses-design.md (sections 3.7, 3.8). Previews in backrooms/bosses/step4/.
Not playtested.
- **The Principal of Homeroom N (School).** Lair: the gym (always drawn in a lair region) with two-high lockers,
  bleachers and a chalkboard scoreboard (`SchoolLevel.lairDoors`). Crowns: locker bank, PA horn, chalkboard; parts
  desk legs, hand bell, chair stack. Moves (`SchoolRoom`): The Bell (signature; lent wall lines with 2-wide gaps, it
  leaves by one door and comes back by another), Detention (held in front of it until hurt enough, 5 s at most; state
  in `roomData`), Dodgeball (balls that speed up off walls; new `Look.BALL`), Roll Call (Marks everyone, hunts the top
  damager, `DepartmentHead.damageBy`), Pop Quiz (chalk shapes; the named one is safe). Material: locker key. Relics
  (origin `relicforge:school`): Dodgeball, Detention, Hall Pass, The Bell, Pop Quiz.
- **The Archivist of Stack N (Library).** Lair: the reading hall with a coffered dome and low stacks. Crowns: bookcase
  torso with ladder legs, ladder legs, card catalogue; every one wears the lamp head, page ruff and open book. It
  hunts by sound: `core/backrooms/boss/Hearing` + `backrooms/LibraryNoise` keep a per-player noise meter (sprint, jump,
  cast, break blocks, get hit; shown on the action bar in the Library); `RoomMoves.senses` gates its targeting; a hit
  on it gives the attacker away. Moves (`LibraryRoom`): Shush (signature; Silenced 2 s, its next own blow x1.5), Card
  Fan (new `Look.CARD`), Avalanche (a lent fallen shelf line), Overdue (a growing fine paid by hitting it), Rewrite
  (your last instant attack relic cast back at 0.6). Material: library card. Relics (origin `relicforge:library`):
  Card Fan, Shush, Overdue, Marginalia (afterimage), Quiet Study (new motif action `quiet`: the cast makes no noise,
  and creatures it strikes that hadn't noticed you don't turn on you for 2 s; never a Department Head).
- Review fixes (same number): see the commit "rf291: step 4 review fixes". Generic: an `area` effect never hurts
  players PvP spares, and a self-centred area spares a player caster's allies and pets (Car Alarm, The Bell, ...).
- Skipped: the Archivist's page wings and ladder slide.
- Next: step 5 (loot) per the design's build order.

## rf292: Backrooms bosses, step 5: Requisitions, name badges, the Fixtures, guide and Torn Page lines

Design: project files backrooms/bosses/backrooms-bosses-design.md (sections 6 and 8). Renders in backrooms/bosses/step5/.
Not playtested.
- **Fixtures** (core `DefaultArtifactPool.fixtures`, `FIXTURES`; data re-exported: eight material files and
  `set/fixtures.json`): each boss material is an artifact material named after its item (ceiling_tile_scrap,
  headlight_lens, pressure_gauge, lane_rope_float, mannequin_hand, hotel_room_key, locker_key, library_card). Tier 3 at
  most, power 1.1 (Lobby) / 1.15 (Parkade, Boiler, Pool) / 1.2 (Mall, Hotel) / 1.25 (School, Library), at least the
  boss's relic rank, weight 1, source `department_head` (no drop rolls it; forge three at the Hearth). Leanings by room:
  Lobby status resist + lightning (armour, trinkets), Parkade crits + force (weapons, trinkets), Boiler might + fire
  (armour, weapons, tools), Pool water + stamina regen (armour, trinkets), Mall finesse + attack speed (weapons,
  trinkets), Hotel void + health regen, School resolve + move speed, Library intellect + cooldown recovery (trinkets).
  One set, Fixtures, with no bonuses yet (a set rule per level is a later thread); the tooltip says "No set bonus yet."
- **Materials as items**: `item/BossMaterialItem` (where it came from, what it's for). A Department Head now drops
  **two** (`DepartmentHead.MATERIAL_DROP`): one pays for the next Requisition, so a rematch nets one towards a piece.
- **Name badge**: pins on in the Spatial Core's **charm slot** (`SpatialCore.fitsTrinket`; shift-click; also tagged
  `curios:charm`), cosmetic only (`ArtifactLoadout` counts artifacts only). The model's stripe is tinted with the level's
  floor colour (`BossKeepsakeItem.tint`, `FloorStock` colour); the tooltip's level line is in it too, then the day and a
  "for show" line. The empty charm slot's hover mentions the badge.
- **Ledger**: the Unmade page has a row of the world's last 12 name badges along its foot (`LedgerView.Badge`,
  `Data.badges`, `Ledger.badge` called from `DepartmentHead.dropCustomDeathLoot`, saved and sent as `Badges`); hover one
  for its title and day. Preview: tools/ledger_preview (unmade.png).
- **Requisitions** audited: same recipe, item settings, `.desc`/`.wrong_level` keys and summon path for all eight. Fixed:
  the Lobby's and Boiler Rooms' names said "Level 0"/"Level 2" (now "Requisition (the Lobby)" like the rest), the
  creative tab is in level order with the badge first, the name badge's level lines all read "place, lair room".
- **Guide** (facsimiles chapter, after the Torn Pages): two typed **staff notices** (`TornPage.staff/staffMore`, the
  building's voice, one line per Department Head), a Department Heads grid (each one's level, what it does, what it
  leaves), what they leave (badge, shards, the eight Fixtures), and the Requisition recipe.
- Tests: `BossLootTest` (every sheet's material is one Fixture; modest numbers; never dropped by any source; forges into
  each kind it fits; Fixtures cover every category; every Requisition's recipe, lang, models, registration and tab
  order match the Lobby's; the badge row stays on the page).
- Not built: a Fixtures set rule per level (later thread), a badge model per level (one model, tinted).

## rf293: Backrooms test commands (Jams: "Let's get commands for more easily testing the new dimension content")

All under `/relicforge backrooms` (op 2); `/relicforge backrooms bosshelp` prints one line per command. Level ids and
move names tab-complete. Not playtested (commands aren't unit-testable).
- `go <level>`: into that level where its arrivals land (`LevelPlan.arrival` + `DimensionTravel.send`, as noclipping
  in does); `leave` still goes home (the return point is saved from outside, kept from inside).
- `lair [level]` (going there first if named): the nearest lair open at its region's current epoch within 12 regions
  (`BossLairs.nearest`: `lairArena` only, nothing drawn), stands you two blocks over its threshold on the near side
  (`BossLairs.threshold`) and says the region, epoch, arena box and size, and if it's closed. Lairs still wake only for
  survival/adventure players: `lair wake` wakes the one you stand in whatever your mode (`BossLairs.wake`, the
  threshold's own `enter`); a boss won't fight a creative player, so `/gamemode survival` to fight it. `lair reopen`
  drops every closed lair in the level (`BossLairs.reopen`).
- `boss info`: the nearest Department Head within 64: title, level, health, stage, parts, moves, current or next room
  move (`DepartmentHead.roomState`), lair or free, target. `boss move <move>` (any move on its sheet but Pressure):
  `DepartmentHead.startRoomMove`, its tell then the move, on you, skipping `ready` (it says if `ready` would have said no).
  `boss stage`: `MutantFacsimile.forceStage` starts the change as crossing the health line does (pull, `onStage`).
  `boss kill`: `DepartmentHead.killFor` credits you its remaining health and kills it (the real loot path).
  `boss clear`: discards every Department Head within 128 (`remove` runs `BossLairs.gone` and `RoomMoves.gone`) and
  their lessers and puppets.
- `kit <level> [count]`: the level's material x4, its Requisition x2, a name badge (today, a fresh title number) and
  `count` (default 1) relics of the boss's rank and origin with the matching "Requisitioned from" provenance.
- `noise [0-100]`: in the Library, sets or shows your noise meter (`LibraryNoise.set`) and how far off the Archivist
  hears it; it drains a point a tick, and creative/spectator players have none.

## rf294: Ledger risks only where they bite (Jams: "what point is there in having a 'no healing' or 'it knows where you are' modifier on a forge task?")

Before, every contract offered all three risks, and on errands with no place (Forge, Brew...) No healing and Hunted
fell through to "anywhere in the pocket dimension": free pay for nothing. Now `Modifier.fits(Offer)` decides:
- Blight contracts: No healing, One life, Hunted on all; Rushed on all but Hold the Line and Witness (not your pace).
- Backrooms errands (Chart, Descend, Way Out, Cull of the Backrooms, `Errands.backrooms`): all four; No healing and
  Hunted bite anywhere in the Backrooms, and Hunted there sends the nearest idle Facsimile within 40 at you.
- Disarm, Delve: No healing (near the trap/structure), One life, Rushed. Bounty, Mutant Cull: One life, Rushed.
- Bench errands (Commission, Temper, Forge, Armourer, Requisition, Brew): Rushed only.
- New risk **Rushed** (+30%): done within a day (`Modifier.RUSH`) of taking it or it's torn up ("out of time"). Added
  after BARGAIN so saved contract bits keep their meaning.
- The book lists only fitting risks (`Modifier.risks(o)`), the server masks accepts by them, and `Contract.modifiers()`
  drops unfitting bits, so contracts saved before this lose (and stop paying for) risks that never bit.
- Tests: `LedgerTest.risksAreOfferedOnlyWhereTheyBite`, `theBookOffersAForgeErrandOnlyTheRush`. Not playtested.

## rf296: relic powers hit every part of a Facsimile (polish package 9)

Melee and arrows already hit a Facsimile's arms, head and legs (its `FacsimilePart` part entities), but relic aim
filtered on `instanceof LivingEntity`, so beams, kinesis, orbit loosing, lash/seize, sigil aim, Armoury aim,
possession and relic shots passed straight through limbs. Now:
- `Targeting.body(e)` maps a part to its Facsimile; `Targeting.living(e)` is that as a creature or null. Every look
  ray in Kinesis, Orbits, ShapeService (lash, seize, the sneak-attack devour), SigilService, Armoury and Possession
  goes through it, and the hit is the body.
- `Targeting.alongRay` (hitscan, beam, chain) queries part entities too, one hit per body at its nearest crossing;
  empty part slots are skipped.
- `RelicProjectile.canHitEntity`/`creaturesAlong` accept parts and strike the body once (the `struck` and rehit
  guards use the body's id).
- Homing shots (`RelicProjectile.steer`) and `Allies.nearestFoe` (NEAREST triggers, the `foe_near` rule) skip a mimic
  sitting still as its disguise (`Targeting.disguised`); once it unfolds it's fair game.
- Metamorph biomass and worn shapes are wiped on death (plain persistent data, `ShapeService` BIOMASS_TAG/WORN_TAG):
  intended (Jams, 2026-10-13), don't move them under the persisted tag. Not playtested.

## rf297: HUD layout, screen scaling and accessibility (polish package 21)

- **HUD corners** (`client/HudCorners`): the Ledger tracker steps below the vanilla effect icons, is capped short of
  the boss bars (ellipsis past that, its target name too). The Annex haul plaque moves top right under the tracker
  when a narrow window puts the relic panel top left. New client `cornerHudOffset` (0-256) pushes both down for a
  minimap.
- **Health number** (`VariantHealthOverlay`) sits on a small walnut plaque; your stack row stops short of it (3-6
  cells a line, `VariantHealthOverlay.left`) and hides while chat is open. The looked-at creature's stack list is on
  a `ForgeFrame.plaque` (crimson top line if anything harmful).
- **Screens scale down** like GuideScreen: CharacterScreen (360x216) and PanelScreen (372 wide) draw at
  `uiScale = min(1, fit)` with mouse input mapped; PanelScreen's scissor is scaled by hand (1.20.1 scissor ignores
  the pose). PanelScreen uses ForgeFrame's palette, window and rules instead of its own copy (only DANGER is its own).
- **Wheel sounds** (`client/UiSounds`): RadialMenuScreen and ShapeWheelScreen click on a pick (and on mute/unequip),
  and tick softly, rising round the wheel, as the pointer crosses onto a wedge.
- **Accessibility**: Static grain off with new client `staticGrain` or `screenEffects` 0, faded by `screenEffects`,
  drawn as one batch. AnnexFx sparks and fog smoke scale by `vfxDensity` and the Particles setting
  (`ClientConfig.particles`, leftover fraction spent by chance).
- **Indoor sky**: the bare vault (shown during glitches, ~10k quads) is baked into a VertexBuffer round the floor
  and rebuilt only when day/rain/moon move a step; the camera height is a translation. The normal screens path was
  already baked (SkyScreens).
- Compile check passes; no core changes. Not playtested: check the Ledger tracker with effects up, a narrow window
  in the Annex, and the panel/sheet at GUI scale 4 on a small window.

## rf298: Facsimile combat fairness (polish package 6)

- **Blocker fixed: thralls hurt their owner.** One rule, `FacsimileCombat.spares(f, e)`, now decides who a Facsimile's
  area moves leave alone: the blade arc, slam and landing shockwaves, roar, and spit (`FacsimileSpit.canHitEntity`).
  A wild one spares wild ones (thralls are now fair game to them). A thrall spares its owner, the owner's thralls,
  pets (`OwnableEntity`), summons and anything `Allies.of` the owner, its rider, and every player except the one it is
  set on, and that one only where its owner could hurt them (`canHarmPlayer`, so PvP-off and teams hold).
- Roar no longer shoves or weakens creative/spectator players (the check came after the push).
- **Stunned or Feared** Facsimiles drop the move they're in (grab, tether, drown, swoop and the rest) and start none.
- **Ping-fair tells:** against a player, every wind-up waits `latency/50` extra ticks (at most 3). A grab's Slowness IV
  is refreshed every 5 ticks instead of every tick.
- **Assimilation XP farm closed:** no XP for brood spawn, boss sheds (`isMinion`), thralls, or anything a power
  summoned (`Summons.summoned`, which also reads the tag after a restart).
- **Acid spit** is a wobbling translucent green glob with a lit core and a drip trail, stretched along its flight
  (`client/facsimile/SpitRendering`, registered at lowest priority so it overrides the old `ThrownItemRenderer` line in
  `ClientRegistration`, which can go). It drips acid dust as it flies and bursts in a green spatter with hissing smoke.
- Compile check passes; no core changes. Not playtested: have a thrall slam/roar next to its owner, a pet and a second
  player with PvP off; stun a grabbing Facsimile; look at a spit in flight.

## rf299: older power visuals onto PowerCues (polish package 23)

Package 23 of polish/polish-plan.md. Not playtested.
- 18 new `PowerCue`s (appended, so older ordinals hold) drawn by `client.vfx.PowerCueVfx`, replacing the last
  vanilla particles in powers: SOUL_WAIT (Revival's fallen marker, rf256 leftover), SHRUG (DamageLinks immune blow,
  rf256 leftover), FIZZLE (NullZones), BREAK_FREE (ControlResistance, per control), STUNNED and DAZED (stun stars,
  now every 10 ticks), FALTER (AuraService and SignatureEvents), CRIT (StatEffects.critFlourish and keen),
  SIGIL_GROW and SIGIL_SWEEP (SigilPowers), RESIST (PayloadApplier), DEFLECT (stillness aura), LATER and CLOUD
  (EffectPrimitives), THRALL_RISE, GRAVE_MARK, THRALL_CRUMBLE (theme 1 sacrificed) (ThrallService), GRAFT (rf286 flakes).
- "Colour" cues have no relic: `Visuals.tinted(level, rgb, cue, a, b, radius, theme)` sends the colour as the seed,
  like the resource cues; their recipes draw from rgb, not f's palette. All recipes scale with `vfxDensity`.
  Server sounds were left where they were. SOUL_WAIT, DAZED and CLOUD are idle cues (32 blocks).
- `EffectPrimitives.boss()` now also covers `MutantFacsimile` and Hive Lords (`BlightForms.lord`), so banish, swap,
  telekinesis, tame, chain-yank, dominion etc. pass them by, and the "boss" rule condition counts them.
- Core state (`ModNetwork.sendState`) goes out on the 4-tick beat only when its contents changed (CastingService
  `stateSignature`), plus every 40 ticks regardless and at once when marked dirty.

## rf300: relic power protection checks (polish package 7)

One helper for every power that changes blocks: `Casters.mayEdit(ctx, pos, into)` (or `(level, actor, pos, into)` for
code without a cast). A player asks what a hand would: `mayBuild`, `level.mayInteract` (spawn protection), a
`BreakEvent` if something solid is there and an `EntityPlaceEvent` if `into` isn't air, so claim mods can refuse.
A mob asks `ForgeEventFactory.getMobGriefingEvent`; a null actor asks the mobGriefing rule. New terrain powers use it.
- Starfall's scorched rim asks before each fire block.
- Telekinesis tears blocks out only where `mayEdit` allows (no longer the mobGriefing rule, so a server with it off
  keeps the power); a thrown block hitting a spot it may not settle in drops as an item. It no longer grips players
  that `Allies.pvp` spares.
- Quicksand asks per block (no longer mobGriefing for players). `QuicksandBlockEntity` saves `SparesPlayers` (cast by a
  player with server PvP off) and `spares` also lets through players the caster's `canHarmPlayer` refuses (teams),
  asked on both sides since the client moves the player. Breaking quicksand (creative) sets it back to what it was.
- Conjured walls, ramparts, pillars, bridges, domes and Siege Engine blocks: `wallAt` and `raise` ask up front (a
  refused wall costs nothing), and `TerrainSpikes.conjureRising`/`place` ask again when the block goes in. Domain
  shells (`TerrainSpikes.conjure` direct) are unchanged.
- Rune Machines (shove, harvest, sow) ask as the carver (`Machines.allowed`): the online player, else a
  `FakePlayer` with the carver's UUID, so a claim that trusts them works. Wild arrays are exempt.
- Duel refuses `EffectPrimitives.boss` targets and players PvP spares. New `data/forge/tags/entity_types/bosses.json`
  lists department_head, blight_sovereign, blight_hegemon, mutant_facsimile (other mods read it too).
- Leaks: Conjuring trap/device/sentinel queues prune empty per-caster entries past 32 casters; Hourglass trails drop
  on death, logout and server stop; `MotifRuntime.rolledFor` is a weak reference. Banishment and Duel let go of
  forced chunks in their pocket strips on `ServerStartedEvent` (a crash used to leave them loaded forever).
- Not playtested. Worth a check with a claim mod (FTB Chunks / Open Parties and Claims) on the server.

## rf301: worldgen and spawn compatibility for modpacks (polish package 15)

- **Rune trap sites name structure tags**, not vanilla ids: `rune_trap_site/<site>.json` points at
  `#relicforge:rune_trap/<site>` (`data/relicforge/tags/worldgen/structure/rune_trap/*.json`). Each tag lists the vanilla
  ids plus optional YUNG's ids (`betterstrongholds:stronghold`, `betterfortresses:fortress`, `bettermineshafts:mineshaft`,
  `betterdeserttemples:desert_temple`, `betterjungletemples:jungle_temple`), so those mods no longer erase the traps. A
  pack adds its own structures to the tag. Guarded by `WorldgenTagsTest`.
- **Facsimile and Mimic spawns** use `forge:and` of `#relicforge:facsimile_spawns` (default `#minecraft:is_overworld`) and
  `forge:not #relicforge:no_facsimile_spawns` (mushroom_fields, deep_dark, optional `#forge:is_mushroom`). Deep dark left
  out on Jams's call (2026-10-13). The sunken/winged modifiers are unchanged.
- **`dimension/DimensionSpawns`**: in every `relicforge:` dimension (Backrooms levels, Annex, pocket) other mods' mobs
  don't spawn naturally: `LevelEvent.PotentialSpawns` drops their entries, and `FinalizeSpawn` cancels NATURAL and
  CHUNK_GENERATION spawns as a backstop. Spawners, eggs, summons and our own mobs are untouched. A pack lets a mob back in
  with `#relicforge:dimension_spawn_allowed` (ships empty).
- Not playtested. Worth a check with YUNG's and a mob mod (e.g. Alex's Mobs) in the pack.

## rf302: dimension music and ambience (polish package 14)

Every one of our dimensions used to play the overworld's C418 tracks, the Annex borrowed vanilla loops, and the pocket
(folds, Holds, Crucibles, the Underbelly, banishment) sat on `minecraft:the_void` with no ambience at all.
- **Music:** each biome now has a `music` entry with `replace_current_music`, so the overworld track stops on the
  way in and one of ours plays after a long gap. `music.backrooms` (Level 0, Parkade, Boiler Rooms, Hotel, Mall,
  School, Library; 5-15 min gaps): "hold music" on a worn tape that runs down on its third time round, and a sparse
  B minor pad with a tired music box. `music.pool_rooms` (4-12 min): glass notes on D F A C E only, so they sit on
  either chord of the Pool Rooms' hum. `music.annex` (3-10 min): a C drone with clusters, heartbeat and bending metal,
  and a C/D flat ostinato under irregular pings. `music.pocket` (5-15 min): a quiet Lydian pad, uneasy not hostile.
  All synthesised by `tools/gen_dimension_music.py` (streamed stereo, levelled to one loudness).
- **Annex ambience** (`tools/gen_annex_sounds.py`): `annex.hum` (12 s seamless loop: wind, the Hives breathing at
  38 Hz, the Lattice singing faintly, chitin clicks), `annex.distant` (Hive pulse, girder shearing, Hunter screech,
  Works hammering; subtitled), `annex.mood` (skittering, then a breath).
- **The pocket** gets its own biome `relicforge:pocket` (the void's colours, `pocket.hum` very quietly, cave mood,
  pocket music). `dimension/pocket.json` points at it.
- **Coming home:** `DimensionTravel.returnHome` plays `relicforge:travel.home` (an airy swell, a pressure whump, a
  soft G major bloom) where the player lands, for every way out (EXIT doors, extraction, folds, Underbelly, commands).
- Biome sounds are inline `sound_id`s (no registration); only `travel.home` is a registered event (`ModSounds.TRAVEL_HOME`).
- Not playtested. Worth a listen for loudness against the Backrooms hums and vanilla music.

## rf303: Annex exits, memory and arrival (polish package 3)

- **No back doors:** `blight/annex/AnnexBorders` cancels `PortalSpawnEvent` in the Annex and any
  `EntityTravelToDimensionEvent` out of it (or, for players, out of a region's Underbelly/Crucible in the pocket) unless
  the trip is the Annex's own. It decides by the call stack: a `com.jams.relicforge.blight.` frame (Breaches, Underbelly,
  Holds, Crucibles, Recall Flare), a command (`net.minecraft.server.commands.`, `command.RelicCommand`), or
  `DimensionTravel`'s own keeping with no other mod frame behind it. So a pocket fold, Banishment, Duel, SlipStream,
  Movement or another mod's teleport is turned back with "The Annex holds you". Creative and spectator pass.
- **Memory:** `AnnexPlan` stores the Works' cells per chunk as packed arrays (`AnnexPlan.Chunk`: sorted int keys of
  y/local x/local z, a byte each for part and fill) instead of boxed `Map<Long, Map<Long, Cell>>`. A region's plan went
  from ~40 MB to ~4 MB of heap; every block drawn is identical (fingerprinted fill/at/turrets on three plans before and
  after; `AnnexPlanTest.packedCellsReadBackAsDrawn`). Plans are built once per start (`plans` only fills missing ones).
- **Closed regions' files** are deleted a minute after closing (`Breaches.DELETE_AFTER`), once no chunk of the cell is
  loaded and the chunk writer is flushed; one that can't be (a file held open, e.g. on Windows) waits for the next
  start as before.
- **Generator:** `AnnexChunkGenerator` no-ops `createStructures`, `createReferences` and `applyBiomeDecoration`.
- **Sound:** the Attention stage shriek / Warden emerge plays to each party member alone (`playNotifySound`), not once
  per player to everyone. Arrival stings, heard by the arriving player only: `Breaches.sting` on landing in a region
  and on coming back up from the Underbelly (heartbeat, sculk bloom, low beacon hum; deeper with strain);
  `Underbelly.sting` on each stretch's first floor (cave ambience, heartbeat, anchor deplete; deeper each stretch).
- **Server switch:** `ServerConfig.annex()` off: `openGate`/`reopenFor`/gate entry refuse with "The Breaches are
  sealed on this server". `/relicforge annex open` (op) still works.
- Not playtested. Worth checking: a nether portal frame lit in the Annex, a fold relic used there, and a region's
  `r.*.mca` files disappearing about a minute after it closes.

## rf304: Overworld Blight grief and lag (polish package 5)

- **Takeovers spare what players care about** (`blight/Takeovers`): a village/mineshaft box with any player-placed
  block in its columns (`PlacedBlocks.anyIn`) is skipped in both passes, and any single placed block is never
  transmuted or relaid. Villagers that have traded (XP), are named, or are on a lead are not taken (`Takeovers.kept`).
  Every block change first posts a `BreakEvent` as a `[Blight]` fake player, so claim mods (and Domain shells) refuse
  it; lent blocks are never asked. Game rule `relicforgeBlightTakeovers` (`Hives.TAKEOVERS`) switches takeovers off;
  places already under way stop where they are.
- **Dimensions** (`Hives.mayRoot`, checked in `Hives.site`): Hives take root only in dimensions in the
  `relicforge:blight_hives` dimension tag (vanilla three + the eight Backrooms levels) and not in `relicforge:blight_free`.
  If the allow tag fails to load it falls back to `minecraft:` and `relicforge:` dimensions. Commands still place Hives anywhere.
- **Build budgets**: Hold floors (`Holds` job, 2500/7500 blocks) and Crucible halls (`Crucibles.grow`, 6000 blocks,
  12 slices) now scale by `BlightLoad.scaled` and stop at 3 ms of a tick (`TICK_NANOS`), carrying on next tick.
- **Leaks**: `Hives.BREAKERS` is keyed by dimension + position, holds the player's UUID and a start tick (stale after
  1200 ticks), is cleared on logout and server stop. `Echoes.PATTERNS` is dropped per Hive via `Echoes.forget`
  (called from `HiveWorks.forget`) and cleared on server stop.
- Not playtested. Test: `/gamerule relicforgeBlightTakeovers false`, `/relicforge blight takeover` near a village with a
  placed block or a named villager.

## rf310: Workshop and alchemy polish (polish plan package 19)

- **Hearth stacks (Tier 1):** beginning an artifact took every input stack (64 diamonds in, one artifact out). Now
  `HearthPlan.taken(slots)` says what a job uses: relics and shards whole, only `MATERIAL_COUNT` (3) of the material.
  `RelicForgeBlockEntity.handleButton` passes those copies to `WorkshopService.start` (so the workpiece's saved
  inputs are what was used) and leaves the rest in the slots.
- **Client-trusted scores:** every forge stage now has an honest least time (`HEAT` 300, anvil `ANVIL_LEAST` 64,
  altar `ALTAR_LEAST` 60, table `RUNE_LEAST` 16 per rune, quench its replay). Back in under a quarter of it is
  rejected as before; back sooner than the whole of it caps the client's score with `WorkshopService.plausible`
  (half, plus half the share of the least it took). The lab's stages use their existing `leastTicks` the same way,
  and the brew's altar stage (`LabService.altarResult`) gets the altar's floor and cap; it had none.
- **`/relicguide`:** five minutes between copies per player (creative exempt), `message.relicforge.guide.wait`.
- **Reskin:** the Hearth, the Athanor, all nine minigames, their results card, hint strip and `FitButton` (buttons
  and tooltips) drop the purple slate for the Spatial Core's walnut and brass. New `client/ui/WorkshopSkin` (window,
  sunk slots, "?" plate, brass heading) over `core/ui/ForgeFrame`. `MinigameScreen` gained `FRAME`/`TRACK`/`WELL`
  and its subclasses lost their hard-coded purples (the quench's temper colours and essence violet stay: they are
  the steel's and the essence's). `LabScene` text/muted/deep match. `HeatHud`'s bar is brass-framed.
- **Athanor height:** `AthanorMenu.INVENTORY_Y` 170 -> 160, screen 252 -> 240, so the hotbar isn't cut off at small
  GUI heights.
- Not playtested; no lab or forge GIFs were re-rendered (the window frame isn't in the offline previews).

## rf305: Facsimile body and server cost (polish package 8, Jams: "time for a final polishing pass")

- **Hitboxes cost less.** Forge's `Level.getEntities` tests every part entity in the level on every query, so each
  Facsimile now sets aside 8 hitbox slots, not 12 (`HitParts.SLOTS`; when a body has more pieces the smallest fold
  into what they hang from, but it keeps a head and two legs of their own first, `HitParts.KEEP`). Pieces are only
  placed while a player is within 40 blocks, it has a target or it was just hurt (`Facsimile.partsWanted`, looked at
  every 10 ticks); otherwise only its own box is there. Corners are worked out once a body (`pieceCorners`), and an
  empty slot isn't re-placed while the body hasn't moved (`FacsimilePart.place`).
- **Squeeze checks throttled** (`tickSqueeze`): crouched/crawling every 2 ticks, walking a path every 3, idle every
  10 (`roomy` counts ticks, so standing back up still takes 5).
- **No boats or minecarts** for wild Facsimiles (`canRide`; thralls still can). **Thralls stay in peaceful**
  (`shouldDespawnInPeaceful`). **Thrall catch-up teleport** checks for a safe spot like a tamed wolf (`safeLanding`:
  walkable ground or open air for a flier, no collision, no liquid; behind the owner, else 12 random spots round them,
  else it walks).
- **Knockback through the freeze** (rf285): holding still zeroes only its own walking (`stopOwnWalking`); a knockback
  or a blast sets `shoved` for 8 ticks (ended early once it's on the ground and stopped), and that push carries it.
- **Fliers path while hunting** (`SkyGoal`): every 5 ticks a ray from it to its orbit spot; with rock in the way it
  takes its flying path there (or to the prey, if the spot is inside rock) instead of gliding into the terrain.
- **Mimics:** mine out what a disguised mimic sits on and it unfolds and drops (`floorHeld`, checked every 10 ticks;
  one that settled with nothing under it is left be). Blows while it unfolds do 35% (`UNFOLDING_SHARE`).
  New `entity/FacsimileTargets`: mobs don't target a mimic sitting in its disguise (iron golems and wolves gave it
  away) unless it hurt them, and golems leave players' thralls alone unless the thrall hit them.
- Not done: a Jade/WTHIT plugin to hide a disguised mimic's name and health (no Jade API jar to build against
  offline; needs a `compileOnly` dependency added on Jams's machine). Not playtested; no spark profile taken.

## rf306: creative tabs, tooltips, spawn eggs, advancements (polish package 18)

- **Tabs** (`registry/ModCreativeTabs`): "Relic Forge" is now player items in groups (guide and workshop, the alchemy
  lab with sample brews, shards, Facsimile remains and parts, Backrooms badges/Requisitions/materials, spawn eggs). New
  tab **"Relic Forge: The Blight"**: Ledger and Annex gear, Kernel and Kernel Shard, the Hegemon model, ichor, every
  Blight building block and all 14 Works machine/defence blocks (29 of these were in no tab). The sample
  relics and the whole **Test Powers** tab now need `parameters.hasPermissions()` (cheats/op and the Operator Items Tab
  option, Options > Controls); an empty tab isn't shown, so a server's creative players and JEI/EMI don't list them.
  Order: Relic Forge, The Blight, Artifacts, Test Powers.
- **Spawn eggs** for Blight Tender, Construct, Sentry, Sovereign, Hegemon, Annex Construct, Bargainer, Doppelganger
  (`item/SetupSpawnEggItem`, `item/SpawnEggSetups`): each builds its mob as the mod's own spawns do (strain 20 in the
  place's aspect and no Hive; a random Hegemon at `Hegemon.MIN_STRAIN`; an Annex Construct at strain 200; the
  Bargainer via `Bargainers.place`; a Doppelganger of the user in their gear for a minute). Only onto a block; water
  clicks, "baby from egg" and dispensers can't make a half-set-up mob (dispensers use the same setup; the Doppelganger
  needs a user). All 14 eggs also go in vanilla's Spawn Eggs tab (`registry/ModTabContents`).
- **Tooltips**: the 20 older materials (`facsimile_remains`, 15 Facsimile parts, megalodon jaw, Mutant carapace and
  heart, Hive ichor) are `item/MaterialItem`s: `.desc` (where it came from) and `.use` (artifact slots and stats from
  `DefaultArtifactPool`, plus recipes; all grind into reagents). `BossMaterialItem` now extends it.
- **Advancements** (`tools/gen_advancements.py` writes them and their lang keys; vanilla triggers only): a tab rooted
  at the Smith's Guide with four branches: shard, Hearth, relic, artifact, Tempered, Resonant (a station used with the
  diamond/netherite while at that tier), Athanor; Facsimile kill, Mutant kill, megalodon jaw; Backrooms (any level),
  Department Head, Requisition; ichor, Ledger Board, Sovereign, Hegemon, the Annex, Lattice ingot. Plus a recipe-book
  unlock for each of the 30 crafting recipes (on holding any ingredient).
- **Stale textures deleted** (98): the flat artifact icons and accents, flat `conjured_*` icons and glows, flat
  Facsimile/Mutant part and shard icons, `block/relic_forge_{top,side,bottom}`, and the unused
  `models/armor/artifact_layer_*` (armour uses `ArtifactArmorItem.getArmorTexture`). `tools/gen_artifacts.py` now
  writes only `empty_{ring,amulet,charm}` (used as Spatial Core slot backgrounds by `menu/CoreMenu`, so kept), so
  rerunning it can't put flat models back over the 3D ones. Kept despite the audit: the two fully transparent
  `artifact_legs_leather_{glow,lit}_uncommon` (the glow layer loads them by name; tools/armor_kit.py writes them) and
  `block/parkade_deck_side` (written by tools/gen_backrooms_levels.py, package 16's).

## rf313: key names follow the player's bindings; last English strings in code (polish package 22)

- **Key hints in text** no longer hard-code letters. Client-only text (guide pages, tooltips, demo lines) writes a key
  as `{key.relicforge.unleash}` (any key mapping id, vanilla too) and is drawn through `client/KeyText`
  (`translatable`/`fill`); `GuiCanvas.component` runs every guide string through it. Text the server sends passes
  `Component.keybind(...)` as a `%s` arg (the Assimilation level-up message). Converted: the level-up message,
  the calamity Unleash line and every `demo.relicforge.calamity_*`, the waygate tooltip and demo, guide pages
  `character.level/.attributes`, `ranks.unleash` and the radial "Let go of" caption. `GuideTest` and
  `tools/guide_preview` render tokens as "B". The Inscription screen's "Hold B" is a fixed in-screen key, left as is.
- **Default keys unchanged** (Jams chose to settle clashes in the modpack): a ready block for the pack's
  options.txt is in project files `polish/relicforge-keys-options.txt` (cast X, character O, panel I, unleash U).
- **English in code:** the Behemoth's fallback name uses `calamity.relicforge.behemoth`; the cascade note uses
  `message.relicforge.cascade`; client `/skyscreen` now needs op level 2 and its message is translatable.
  Rolled calamity names and payoff names are data/generated text, like relic names, and stay as they are.
- Not playtested.


## rf311: Mutants and Department Heads: arenas, resets, bars, voice (polish package 10)

- **Natural Mutants sink away** (`MutantFacsimile.lonely`, `Mutant.LONELY_*`, `Mutant.sinksAway`): one that rose in
  place of a deep spawn (`natural`, saved) with no target sinks away (dust, its sheds gone) once no non-spectator
  player has been within 128 blocks for 10 minutes of game time (`LastNear`, saved, so time unloaded counts). Effigy
  ones, Behemoths, Department Heads and named ones stay.
- **`warnFarAndWide`** sends each player their own sound packet (it is placed at a false bearing per player), using
  new events `relicforge:mutant.far` (subtitled) and `mutant.far_layer` (warden roar and heartbeat as `type: event`).
- **Department Head resets** (`DepartmentHead.watchEmpty`/`reset`): with no living non-spectator player in its room
  (`inRoom`, 2 blocks margin) for 8 s (`RESET_AFTER`) after it was hurt, it goes back to the top of its current
  stage (`stageTop`: full, 2/3 or 1/3), forgets its damage map, discards its sheds and every Facsimile whose parent it
  is in the arena (cars, mannequins), runs `RoomMoves.gone` (pool drains, puppets cut, Detention released, cards
  cleared), clears effects and walks home. Parts it took stay taken. Creative players count as "in the room".
- **Kiting**: a target more than 6 blocks (`OUTSIDE`) out of its room for 3 s (`KITE_TICKS`) is dropped and it walks
  home; `canAttack` won't pick a new target that far out; player blows from that far out don't land (action bar:
  "... can't be reached from out here."). With no target it now also walks home whenever it is outside its room.
- **Boss bar**: `MutantFacsimile.barByTracking()` (false for a Head); a Head's bar is synced every 10 ticks to living,
  non-spectator players in its room (within 96 blocks) plus its target, and cleared on death/removal.
- **Voice**: `ModSounds.HEAD` registers `department_head.<role>.<ambient|hurt|death>` (subtitled) and `..._layer`
  (not) for all eight roles; each is vanilla events re-pitched in `sounds.json` (`type: event`): the Custodian's
  bucket and villager mutter, the Attendant's pillager and pistons, the Foreman's blaze and steam, the Lifeguard's
  drowned and splashes, the Floorwalker's illusioner and armour stands, the Night Manager's vindicator and bell, the
  Principal's evoker and chime, the Archivist's enderman whisper and pages. They play over the Mutant's own cue, the
  layer 3-5 ticks later, pitched per boss from its seed.
- **Defeat sting** (`BossLairs.defeated`): every player in or near the room hears `department_head.defeat` (challenge
  chime) and `_layer` (beacon powering down, bell) at their own ear and reads "<title> is closed for refurbishment."
- Tests: `MutantTest.aNaturalOneNobodyComesNearSinksAwayButNeverMidFight`, `DepartmentHeadVoiceTest`. Not playtested.

## rf312: Mob voices and subtitles (polish package 13, polish/polish-plan.md)

Before, a Facsimile cue put every vanilla layer's subtitle on screen ("Zombie Villager groans", "Warden roars", up to
eight lines for one cue), Blight bodies spoke in one flat vanilla sound each, and copies, flasks and shards were
generic or silent. Now:
- **`entity/MobVoice`**: the layered-cue player, out of `FacsimileSounds` and open to any mob. `MobVoice.cue("what",
  l(sound, volume, pitch, delayTicks)...)`; an entity's `new MobVoice(e, source, pitch)` with `play`/`tick`, or
  `MobVoice.playAt(level, x, y, z, cue, ...)` at a place. Each layer plays through a subtitle-less wrapper
  `relicforge:layer.<vanilla path>` (sounds.json `"type": "event"`), and the cue's one subtitle through a silent
  carrier `relicforge:say.<what>` (`sounds/voice/hush.ogg`). Both are registered from sounds.json itself (it ships in
  the jar on both sides), so a new one is one sounds.json entry. A missing wrapper falls back to the raw sound.
- **`tools/voice_events.py`**: lists the wrappers and subtitles the cue tables need; `--write` appends the missing
  sounds.json entries (subtitle text goes in en_us.json by hand, `subtitles.relicforge.say.<what>`).
- **Facsimiles**: all 55 cues have their own subtitle (tells too, so a deaf player gets the warning). Department Heads'
  own voices are rf311's; a cue defined elsewhere plays in a body's voice with `sounds().play(cue, loudness)`. The
  mimic quirk keeps the player's own sounds and subtitles on purpose.
- **`entity/BlightVoices`**: Constructs (chain, hum, clicking; their own steps), Sentries, Hegemon buds (the Vex
  shriek replaced), printed copies (a player's voice a little wrong), Annex Constructs and Hegemons, both by body
  (legs, hover, coil, wheel, orrery, tower), the Hegemon an octave under its Construct. Annex Construct moves (tell,
  beam, pulse, lance, slam, lash, tether, volley, dive) are layered cues too.
- **Doppelgangers** sound like players (hurt, death, falls). **Thrown flasks** burst audibly. **Mortar shards**
  whistle at their landing spot 16 ticks before they hit (the burst stays `Defences.shardBurst`'s).
- **Forms**: `ModSounds.FORMS` now holds every `form.*` sounds.json declares (28, was 12).
- **Orphaned Constructs**: a Construct whose Hive is gone (looked for in its own level, then the overworld's) comes
  apart within 5 seconds; before, one whose Hive died while it was unloaded stood forever.
- Not playtested. Check in game: subtitles on, stand near a Facsimile, a Hive and an Annex Construct.


## rf314: Blight boss fights (polish package 12, polish/polish-plan.md)

Before, a Sovereign, Hive Lord or Warden kept its damage after a wipe, scaled its health for one player after a reload
(and Lords and Wardens never scaled at all), took full damage from bows and powers fired from outside its hall, and
the Hive's Pulse, mortar bursts and Crucible threads were drawn as particle trails sent every tick. Now:
- **Resets** (the Crucible's rule): a Sovereign whose hall has been empty for 5 s after a fight (`Sovereign.RESET_AFTER`)
  goes back to just under the top of the phase it reached (`Sovereign.phaseTop`), legs whole, Listening dropped, this
  phase's heart nodes regrown, the creatures it called (now tracked and saved, "Called") sent away, and walks home.
  A hurt Hive Lord or Warden with no player near for 8 s (`HiveLord.RESET_AFTER`) does the same (a Warden to full)
  and walks back to its Heart or Knot.
- **Party scaling**: a Sovereign rescales every 100 ticks like the Hegemon and saves its pool ("Pool"), so a reload
  keeps a party's health. Lords and Wardens get a `PARTY` health modifier, half again per extra player near
  (`Sovereign.party`, the same 16A rule), reckoned every 100 ticks keeping their share.
- **Outside the hall**: a Sovereign ignores blows whose attacker (or shooter) stands outside its arena, with a dull
  chitin clink.
- **Warnings as client shapes**: `BlightStrikePacket` carries a second point and two new free-standing kinds,
  `RING` (start radius, speed, flat reach then riding the ground, width) and `LINE`. The Pulse is one RING packet that
  runs out at `PULSE_SPEED` (was ~4.5 × radius particles a tick, each with a heightmap lookup), its countdown beat a
  still ring, the mortar burst a still ring, Crucible threads (Pylon beams, Mast membranes, Foundry prints, Menders,
  lens shots) LINEs. The turret beam's particle trail is gone (`TurretRenderer` already draws it). Packets go to
  players near the spot (`PacketDistributor.NEAR`). PROTOCOL 66.
- **Feel**: `BlightStrikes` shakes the screen (through `ScreenFx`, so the slider holds) when a stomp or strike lands
  near you (SPIKE), a Lord's pulse lands (BLAST), and when an Earthshaker ring or the Pulse runs under you. Its
  particle bursts scale by the VFX density and vanilla Particles settings; the shapes themselves never drop out.
- **Hush end**: the chord plays to each player alone (`playNotifySound`), not three sounds per player to everyone.
- Not playtested. Check in game: wipe on a Sovereign and walk out (it should reset in ~5 s), fight a Lord with two
  players (bar drops to the right share), stand under a Hive's Pulse on Particles: Minimal.

## rf315: Department Head tells and sounds (polish package 11)

Before, the eight Heads warned with streams of particle packets (the Hotel's ring was 48 packets every 3 ticks), so tells
vanished on Particles: Minimal and flooded the network, and moves sounded as one stock vanilla sound at volume 2-4 whose
subtitle named the vanilla sound ("Raid Horn blows"). Now:
- `network/BossTellPacket` (PROTOCOL 67): one packet per tell, 15 kinds (RING, CONE, LANE, BOX, WALL, DOOR, MARK, SHAPE,
  TETHER, ARM, BALL, CARD, IMPACT, AURA, DROP). Keyed by boss and slot: the same slot replaces, ticks 0 removes, a dead
  boss's shapes go. `client/backrooms/BossTells` draws them as full-bright additive geometry after particles, animated
  from age (fills in, pulses faster in the last quarter); IMPACT is WorldFx rings/flash plus `ScreenFx.impact` shake.
  A RING with `arg` 1 follows its target in x/z but stays at the packet's floor height (the Mall's knot).
- `entity/boss/Tells`: the server helpers every room calls (ring, ringOn, cone, coneAt, lane, box, wall, door, mark,
  unmark, shape, tether, arm, ball, card, impact, aura, drop, clear) and `cue(...)`. Slots: MAIN 1, SECOND 2, each room
  its own from 10; marks/tethers are per creature automatically.
- `core/backrooms/boss/BossCues`: the cue table (~105 cues, 2-3 vanilla layers each, some delayed). A subtitled cue's
  first layer plays through `relicforge:boss.<cue>` (its subtitle), the others through quiet wrappers
  `relicforge:boss.layer.<vanilla sound>`; `beat(...)` cues (repeating ticks inside a tell) are all wrappers.
  `ModSounds.BOSS` registers them from the table. Pitches below 0.5 are written as 0.5 (vanilla clamps them).
  New cue: add it to BossCues, then its sounds.json entry and subtitle (BossCuesTest fails until both exist).
- Every room (Lobby, Parkade, Boiler, Pool, Mall, Hotel, School, Library) moved its tells onto these, kept at most a
  cheap flavour particle call every 4-6 ticks, and gave its landings an impact. Notable: the Custodian's rearrange
  shows the coming walls as ghosts (lines planned at tell start, used at landing); High Beams follow then lock with the
  charge lane drawn; Closing Time works out its shutter ring at tell start and shows each spot as a hazard box; the Pop
  Quiz draws its shapes to the same geometry as `SchoolRoom.inside` and flashes the right one; dodgeballs and index cards
  are drawn on the client from one packet (cards fly themselves). Gameplay (damage, timing, targeting) is unchanged.
- Tests: `BossCuesTest` (every event in sounds.json, every subtitle in en_us.json, sane layers). Not playtested.

## rf316: item models to the bar (polish package 17)

- **The Annex rewards are 3D** (they were the last flat sprites): `breach_key`, `key_imprint`, `recall_flare`,
  `lattice_ingot`, `hegemon_kernel`, `hegemon_kernel_shard`, `ward_lantern`, from new `tools/gen_annex_items.py` over a
  small palette in `textures/item/annex/` (black chitin, Annex blue light, Annex steel, the Bargainer's brass and teal).
  Lit parts are unshaded and full-bright (`forge_data` light 15). The key, flare and shard are built upright and turned
  45 degrees in the model, so vanilla's handheld transforms hold them like tools (the key by its bow). The flat pngs are
  deleted.
- **The placed Ward Lantern** (`models/block/ward_lantern{,_hanging}.json`) is the same chitin-and-blue lantern as the
  item, in a vanilla lantern's footprint, instead of vanilla's soul lantern.
- **Blight block items show their block:** `blight_pipe` (joint, two arms, flanges), `blight_body` (plating with a
  Salvaged husk pressed out of its face, lit cracks), `blight_specimen` (the membrane case on a plinth with a husk inside,
  inward-facing far walls so it reads as glass) in `tools/gen_blight_works_blocks.py`; new `textures/item/blight_salvaged`.
  `ledger_board` is the two-tall board at half size, built from the block's two models by `tools/gen_ledger_board.py`.
  `blight_ichor` is a 3D drop with a lit seam (`tools/gen_blight_blocks.py` `ichor_model`).
- **Item tints:** `RelicItemColors` paints every `ModBlocks.blightAspected()` item's tint 0 in its block's default Hive
  colour (they showed bare white overlays before).
- **The Model trophy item** (`blight_model`) draws its plinth and its Hegemon turning on it, like the placed block:
  `client/BlightModelItemRenderer` (BEWLR; the item model is `builtin/entity`), hooked by `initializeClient` on the
  `HEGEMON_MODEL` block item in ModItems (agreed with the coordinator since package 22 owns that line). A blank Model
  shows the plinth alone.
- **Backrooms boss loot is off vanilla textures:** new `tools/gen_backrooms_boss_items.py` writes the palette
  `textures/item/boss/*` (paper, print, ink, stamps, clip steel, brass, gold, clipboards, cord, card, tag, paints) and
  the nine items the scratchpad scripts made (name badge, ceiling tile scrap, headlight lens, pressure gauge, mannequin
  hand, the Lobby/Parkade/Boiler/Mall Requisitions). `tools/gen_{pool,hotel,library,school}_boss_assets.py` import its
  `PALETTE`; patterned block faces on small parts (locker front, library wall, desk top, reading glass) are swapped too.
  Requisitions turn a little in the slot (`REQUISITION_GUI`) so the clipboard's edge shows.
- **Note:** `tools/gen_blight_works_blocks.py` would drop the struts' `reach` parts from `blockstates/blight_strut.json`
  (rf276 added them by hand); revert that file after running it.
- Stills: project files `item-models/polish17/` (before, after). Not checked in game.

## rf317: placed-block tracking per chunk, regrowth across restarts, no bed blasts in a fold (polish package 4)

- `realm/PlacedBlocks` no longer keeps every placed block of a dimension in one SavedData rewritten each autosave.
  Marks go in each chunk's data (`relicforge_placed`: `Level` + `Marks` long array, `ChunkDataEvent.Save/Load` as
  `BackroomsShuffle` does), are held only while the chunk is loaded (dropped a tick after `ChunkEvent.Unload` unless
  it came back), and the dimension's file (`relicforge_placed`, `Version` 2) keeps just `Built`, the chunks with marks.
  `core/realm/PlacedIndex` holds them in open-addressed primitive long sets; a built chunk that isn't loaded is
  "away" and answers built everywhere (`placed`, `anyIn`), which is the safe answer for every caller (they take or
  overwrite blocks). Same API for readers (fold, shuffles, Kinesis, boss rooms).
- Old worlds: the old `Chunks` list loads as `legacy`, still answers queries, and each chunk takes its marks the first
  time it loads (`onChunkLoad`), so the old file drains away.
- Stale marks: a piston carries the marks it moves (`PistonEvent.Pre`, LOWEST, after `resolve()`), and breaks clear
  them; a mark over air is dropped when its chunk saves. FakePlayers still mark (unlike the plan's suggestion): per
  chunk storage costs only what's built, and skipping them would let a fold copy a deployer's build.
- `realm/RealmService`: the regrowth list is saved with the overworld (`relicforge_regrowth`, `Pending`; sprouts as a
  state palette + positions + block entity tags), restored on `ServerStartedEvent` and cleared on stop. New ground
  that was still being grown far off is asked for again (`Regrowth.growFresh` keeps its volume and seed).
- `realm/PocketBeds`: using a bed or respawn anchor in the pocket is cancelled on both sides with
  `message.relicforge.fold.no_sleep` instead of exploding (the pocket's `bed_works`/`respawn_anchor_works` are false).
- Test: `RealmAndThrallTest.placedMarksGoWithTheirChunkAndAnAwayChunkCountsAsBuilt`. Not playtested.

## rf318: Backrooms safety and performance (polish package 2, Jams: "final polishing pass" before the server)

- **Roof softlock (blocker):** levels shorter than their dimension (School, Library 20; Mall 24; Hotel 26; Pool, Boiler 32)
  are now sealed with ceiling filler from the plan's top to the build limit (`BackroomsChunkGenerator.fillFromNoise`,
  also `getBaseColumn`). Anyone not in creative standing at or above a level's top (`BackroomsLevels.stranded`, every
  level but the Parkade, whose roof is open to the sky) is put back at an arrival spot within half a second
  (`BackroomsEvents.onPlayerTick`), and so on login. This covers chunks drawn before the seal.
- **Relog after a shuffle:** logging out in a level holds the regions round you warm until you log back in
  (`BackroomsShuffle.State.away`, saved as "Away"), so they don't shuffle or big-shift under you. Logging in buried
  in a wall sets you on open floor nearby (`BackroomsLevels.rescue`), and a redraw that puts a wall on a player now
  moves them too (`openNear`, else an arrival spot) instead of skipping players.
- **Passage pairing:** `BackroomsPassages.find` draws the target plan one chunk at a time through each region tried
  (at most 48 chunks) and checks at most 3 door-holding chunks in the world, instead of rasterising up to 12 whole
  regions and loading every candidate's chunk. About 1 ms per chunk drawn (measured with the core plans).
- **No falling in from the Annex or the pocket:** `Backrooms.drop` refuses from any of the mod's own dimensions except
  for the op command, so suffocating or a Facsimile kill there can't skip the haul or the death cache.
- **Server config:** `ServerConfig.backroomsEntry` gates noclip, void, both Facsimile drags and seepage doors; the four
  chances come from the config (`Backrooms.noclip()` etc. replace the old constants).
- **Sounds:** falling in plays its own sting, `relicforge:backrooms.arrival` (`tools/gen_backrooms_arrival.py`, 3.2 s:
  air sucked through a wall, a thump, ringing ears, the hum swelling up with a tube stutter), sent only to that
  player. The big shift's thud is sent per player (it was a world sound played once per player, so everyone heard
  it several times). Fluorescent flicker fizz plays client-side from `FluorescentPanelBlock.onBlockStateChange`
  instead of a server sound per flicker.
- **Generator hygiene:** `createStructures` and `applyBiomeDecoration` are no-ops, so modpack biome modifiers and
  `forge:any`-style structure tags stay out. `GridLevel.cuts` no longer clears its ConcurrentHashMap from inside
  `computeIfAbsent`. Shuffle stamps of chunks that aren't loaded are dropped once saved (they never got unload
  events), with a backstop past 4096 spare; `warm()` only marks the state dirty when someone is there.
- **Verified:** whole mod compiles (`tools/compile_check.sh`); core tests pass. **Check in game:** chorus fruit onto
  a School roof (new chunks are sealed; old ones send you back down), log out in a level for over 10 minutes and log
  back in, a passage door pairing with no hitch, the arrival sting, and flickering panels still fizz.

## rf319: School, Library and Parkade dressing (polish package 16, Jams: "final polishing pass" before the server)

- Peel fix: `decor_peel()` in `tools/gen_backrooms.py` gated off both strips, so the nine `*_peel` wallpapers matched
  the plain ones; strip 0 now always draws, strip 1 on a per-pattern hash, tears kept to rows 3-12.
- New tile kinds 81 `SCHOOL_FIXTURE`, 82 `LIBRARY_FIXTURE`, 83 `PARKADE_FIXTURE` (`Tile.piece(kind, facing, part)`,
  ten parts each, named `SCH_*`/`LIB_*`/`PK_*`; `Tile.openFixture` says which parts are walk-through for the
  connectivity tests). Blocks `SchoolFixtureBlock`, `LibraryFixtureBlock`, `ParkadeFixtureBlock` (BackroomsFurnitureBlock,
  VARIANT = part). Bells ring on use and now and then on their own, the fountain splashes, the clock ticks, the ladder
  climbs (`isLadder`), pay stations beep, the exit sign and pay station give light, fans drone.
- SchoolLevel: `Storey.canteen` (ground storey, 55%, 3x2 cells, LINOLEUM 4 check, MALL_FIXTURE counter); classroom
  desks/teacher/clock/notices; corridor trophy cases, fountains, notices, bells; gym caged lamps + hoops (not on lair
  walls). Chalkboard variant is now 3 bits (0 blank, 1 written, 2-7 a section of a 3x2 board with writing).
- LibraryLevel: room uses STACKS/READING/BARE/CATALOGUE/STUDY; `reading()` long tables; non-lair hall ground floor
  gets the circulation desk (lamps on its ends), catalogues, lectern, globes, tables. Lair halls are untouched (the
  Archivist's LibraryRoom looks for office desks there).
- ParkadeLevel: `fittings()` from `column()` on non-roof decks, skipped near ramps.
- Assets: `python3 tools/gen_backrooms_levels.py polish16` (also run by the default and `rf156` runs, which now make the
  canteen linoleum and the 8 chalkboards). Sounds: `python3 tools/gen_backrooms_sounds.py polish16` (new school/library
  hums, `{school,library,parkade}_distant_3/4` appended in sounds.json; subtitles broadened).
- Preview tool knows the new kinds. Test `BackroomsLevelsTest.ownFurnitureShowsUp` (every part of each level appears).
- Before/after stills: project files backrooms/polish16/. Not playtested.

## rf320: the Smith's Guide restyled, and endgame chapters (polish package 20)

Jams: "it's time for a final polishing pass" (polish/polish-plan.md, package 20).
- **Restyle:** the book is ForgeFrame walnut and brass now, like the J sheet and the radial menu (`GuideView.window`,
  brass plates for tabs and arrows). `Draw`'s chrome colours (`TEXT`, `MUTED`, `FRAME`, `CARD`, `DEEP`, new `EDGE`,
  `PAPER`, `STAGE`, `INSET`, `TRACK`, `BRASS*`) are warm, and every picture's hard-coded purple chrome now uses them.
  New pictures must use the `Draw` constants, not hex. The panel is 250 tall (was 238) so 18 tabs keep 12 px rows.
- **Chapters:** Quality folded into The Stages (same captions). New chapters at the end: **The Blight** (corruption and
  tells, a Hive in cut-away with the Lord's ward, Works and defences, a Hold cross-section, where to hit a Sovereign,
  Ascension vs Convergence, starving a Crucible's cores, spoils, the Kernel recipe), **The Ledger** (board recipe,
  Blight contracts, errands, the rf294 risk cards with where each is offered, the Renown table read from `Renown`), and
  **The Annex** (gate and key recipes, opening a Breach, key risks, haul, death and Death Caches, Attention stages,
  Recall Flare and Ward Lantern, districts and sites, the Underbelly, prizes). Errands that point into the Backrooms
  (Chart, Descend, Way Out, Cull) are left off the errand page on purpose.
- **Other new pages:** the indoor sky (Welcome, says it's only looks and names the `indoorSky` option), sigil stones and
  the Invoke Sigil key (Artifact Ranks, cost and sockets from `Sigils`), Waymark and Waygate relics (Relics).
- **Fixed:** `guide.relicforge.page.death.split` no longer says everything drops as usual in the Annex.
- Pictures: `core/guide/visual/{BlightArt, BlightTurn, HiveMap, HoldSection, SovereignParts, HegemonOrigins,
  CrucibleDemo, RiskCards, RenownLadder, BreachDemo, HaulDemo, AnnexDeath, AttentionRing, UnderbellyShaft, SigilDemo,
  WayDemo, IndoorSkyArt}`. `GuideContent.entries(...)` is a grid whose hints are `guide.relicforge.ui.hint.<header>.<id>`.
- When a Blight, Ledger or Annex rule changes, update its page here in the same push.
- Previews: smiths-guide/rf320/ in project files. GuideTest passes; not playtested.

## rf321: Fixtures per-level perks and the Ledger Warden's shop (polish package 24a, Jams: "fixtures do need a set bonus", "the ledger warden ... doesn't wear shoes ... should sell uninfluenced relic shards and other mod related materials")

- **Sets that count materials** (`core/artifact/ArtifactSet`: `byMaterial`, `materials`; JSON `"count": "materials"` and
  `"materials": {id: bonus}`): count different materials, not pieces, and may give each material its own perk while any
  piece of it is worn. `ArtifactLoadout` keeps `setMaterials` (`wears`, `clientWears`); `ArtifactProfile.materialBonus`,
  `countsMaterials`. Tooltip: "Set: Fixtures (N levels worn)", this piece's own perk first as "(this level)".
- **The Fixtures** (Jams picked per-level perks): Lobby tile +8% status resist, sometimes shrugs off effects when struck;
  Parkade lens +3% crit, hits in the dark (light < 8) cut deeper; Boiler gauge blows off pressure near death (knockback
  and fire, 45 s); Pool float a ward near death (60 s); Mall hand leaves a decoy when you dodge (20 s); Hotel key
  health regen and a heal per kill; School key move speed and stamina regen; Library card 6% faster relic cooldowns.
  4 levels: +4 vitality and resolve. All 8 (3 armour, 1 hand, 4 trinkets: reachable without Curios): +0.15 toughness,
  hits in the Backrooms cut deeper, and a killing blow every 90 s leaves you standing. BossLootTest guards it.
- **The Ledger Warden's look** (`tools/gen_ledger_warden.py`, was `warden()` in gen_ledger_board.py): leather boots
  with buckles, a woven tabard, a belt, a hem that actually shows (rf228 drew it on a row the robe never uses), a cap
  with a hex pin; `ledger_warden.png.mcmeta` hides the biome hat under it.
- **The Warden's shop** (`village/WardenTrades`): sneak-use opens trades (plain use still opens the Ledger). By level:
  common uninfluenced shards (no affinity), buys Facsimile remains, a Ledger board; uncommon shards, forge flux, buys
  Ichor; rare shards, Facsimile plate; Mutant carapace, rare shards for emeralds and Ichor; a Mutant heart. Trading
  locks its job like any villager.
- **Check in game:** the Fixtures tooltip and perks (wear 4 and 8 levels), a Warden in plains and desert villages
  (boots, cap), sneak-use trades and level-ups. Not playtested.

## rf322: Utility artifacts: Staff Key, Sodium Lantern, Dowsing Compass (polish package 24b, Jams: "backrooms entry via a rare item/door ... an expansion of the artifact system however that adds utility artifacts")

Design and Jams's answers (U1-U6, all A): `/mnt/project-files/artifacts/utility-artifacts-design.md`.

- **A fifth artifact category, UTILITY** (`ArtifactCategory.UTILITY`, weight 0): kinds `KEY`, `LANTERN`, `COMPASS`, held in
  the main hand. Zero weight means a utility piece never rolls unless a request names the category or kind
  (`ArtifactGenerator`), so bearers, Facsimiles, the Mutant and the Blight never drop one by chance. Materials and affixes
  with no categories still mean the four gear categories (`ArtifactCategory.gear()`, `DefaultArtifactPool.ALL`).
- **Numbers, not stats**: utility bases carry `charges`, `recharge` (seconds a charge takes to come back), `range` and
  `duration`; `ArtifactProfile` scales them by the piece's power (rank, quality, material) and folds the four utility affix
  shares (`utility_charges/recharge/range/duration`, affixes `utility_plentiful`, `utility_ready`, `utility_far_seeing`,
  `utility_long_burning`) into them. Durability = charges. Materials: copper, iron, gold, diamond, netherite, Blight Ichor
  and the four Fixtures that fit (headlight lens, pressure gauge, hotel room key, locker key).
- **The item** (`artifact/ArtifactUtilityItem`): right-click spends a charge (the durability bar); charges come back one at
  a time while carried; never breaks, just waits; anvil repairs with its material; not enchantable; creative is free.
- **Staff Key** (`artifact/utility/StaffKey`, uncommon+): turned in a wooden door, the door becomes a Lobby office door for
  `duration` seconds; whoever opens it noclips into the Lobby, and anyone after the holder lands beside them. Inside the
  Backrooms, turned in a locked office door, that door becomes a way home for the same time. Doors are always put back
  (expiry or server stop), can't be broken or blown up while open, and opening one counts as breaking it (claims and spawn
  protection refuse).
- **Sodium Lantern** (`SodiumLantern`): monsters glow through walls for the holder (the reveal packet), disguised mimics
  glow too, and wild rune traps in range spark for `duration` seconds.
- **Dowsing Compass** (`DowsingCompass`): finds the nearest Blight Hive, Hold (a Hive with one dug under it) or Backrooms
  seep within `range`; the needle points there (`relicforge:angle`, 16 frames), the action bar says how far and which way.
  Sneak-use changes what it looks for; a search that finds nothing costs no charge. `Seeps.nearest` added.
- **Where they come from** (`loot/UtilityLootModifier`, `data/relicforge/loot_modifiers/utility_*.json`): keys in dungeon,
  stronghold, mansion and ancient city chests (6%), lanterns and compasses in mineshaft, temple, shipwreck and similar
  chests (7%), a Department Head now and then (35%) leaves a rare key made of its own fixture when that fixture makes keys;
  the Warden sells one rare key at master level (40 emeralds + 12 Ichor, restocks with a fresh roll); and the Hearth anvil
  offers key/lantern/compass patterns for any material that fits.
- Models: `tools/gen_artifact_models.py` (key, lantern with glowing sodium, compass with 16 needle frames).
- Tests: `UtilityArtifactTest`. Not playtested.
- For the guide (package 20): utility artifacts have no guide page yet. Advancements: added in the rf306 follow-up below.

## rf323: advancements for the utility artifacts (polish package 18 follow-up to rf322)

- `tools/gen_advancements.py`: **Tools of the Trade** (under Smithing: hold a Sodium Lantern, Dowsing Compass or Staff Key)
  and **Staff Only** (under No Clip: hold a Staff Key). Smithing's "any artifact" now counts the three utility kinds too.
- Creative: the Artifacts tab already lists each utility kind at every rank it rolls at (the Staff Key from Uncommon), as
  it walks `ArtifactKind.values()`. No recipe-book unlocks: they're made at the Hearth anvil, not by a crafting recipe.

- For the guide (package 20) and advancements (package 18): utility artifacts have no guide page or advancement yet.

## rf324: guide pages for utility artifacts, the Fixtures perks and the Warden's shop (polish package 20 follow-up)

- Artifact Ranks: a utility artifacts page (`UtilityDemo`: Staff Key, Sodium Lantern, Dowsing Compass, charges). The Staff
  Key's page only says the door "opens somewhere else"; the Backrooms are still never named in the guide.
- Facsimiles: the Fixtures page (each fixture's perk, 4 and 8 kinds), after the Department Heads' loot.
- The Ledger: the Warden's shop by level (sneak-use).
- GuideTest passes; not playtested.

## rf325: no shard rank-ups for artifacts (Jams: "there shouldn't be a deterministic way to get fabled and above artifacts aside lattice ingots, remove the relic shard artifact rank up mechanic")

- `HearthPlan`: an artifact's rank is its material's `minRarity`. Shards beside a material are refused with the new
  problem `SHARD_ARTIFACT` ("Shards don't go in artifacts; the material sets the rank"), so none get eaten for nothing.
  The Hearth still takes shards for a ten-shard relic; the netherite Resonant upgrade still takes 3 Rare shards.
- `ShardRanks` and `ShardRanksTest` deleted; the Resonant shard count moved to `WorkshopService.RESONANT_SHARDS`.
- `Grading.intoFabled`: a Perfect forging no longer lifts an artifact from Rare into Fabled (it still adds a rank below
  that, and a Fabled piece can still go to Mythic). Without this, netherite or a Rare Fixtures part plus a Perfect
  forging was a second sure way to Fabled.
- So the only sure Fabled materials are `annex_lattice` (Lattice Ingot) and `hegemon_kernel` (the Hegemon's Kernel,
  also Fabled since rf230; Jams: "Keep it as fabled"). Otherwise Fabled and Mythic artifacts come from loot.
- Hearth screen tips and the `?` help, and the Smith's Guide Artifact Ranks pages (rank by material: iron, diamond,
  netherite, Lattice Ingot; Perfect adds a rank up to Rare in `RankFloors`) say the same.
- Not playtested.

## rf326: the Bargainer wears boots (Jams: "it's currently as though he's not wearing shoes")
- `tools/gen_bargainer.py` redraws `textures/entity/bargainer.png`: the plain villager under the coat has bare-skin legs, so the
  overlay now covers them with dark trousers and leather travel boots (turned cuff, laces, sole). The coat gets a twill weave that
  darkens towards a frayed brass hem, a belt with a buckle and pouches, chest buttons and leather sleeve cuffs.
- Before/after render: `/mnt/project-files/blight/bargainer/bargainer_before_after.png`. Not playtested.

## rf330: the Hold stair's steps face the way up, and its mouth opens (Jams: "some of the stairs are backwards ... the entrance to the staircase isn't actually accessible")
- `core/blight/works/HoldStair`: each step block faces its own way up round the shaft (the tangent, along its stronger
  axis; a diagonal picks the neighbour in the step above). rf233 gave a whole wedge one facing, so the outer cells of
  the diagonal wedges rose sideways into their own step. `HoldStairTest.noStepFacesTheWrongWay` fails on rf233's code.
- The way in was shut: an Apex stands before its Hold is dug, and the dig never touches built blocks, so the Apex's
  floor plating stayed over the shaft's mouth (only its comb was carved, leaving gaps the stair showed through).
  `Holds.stair` now sets the whole shaft as the stair wants it (natural blocks, Works blocks, old stairs and resin give
  way; block entities and player blocks stay), clears headroom over the mouth, and places with known shape (flag 16)
  so neighbours never turn a step into a corner. The Crucible's stair (same cells) places the same way.
- Old Holds: `Floor.stair` is now a version (NBT `StairV`, 2); any first floor below it gets its stair redone in place
  when someone comes within 48 of the Heart.
- Previews: `tools/blight_hold_preview/stair.sh <out>` (StairDump + stair_render.py, before/after under an Apex);
  sheet in project files blight/hold-stair/rf330/. Not playtested.

## rf331: Holds clear the ground they grow in, water above all (Jams: "Blight hold's need to better clear the area they're built in, particularly when it comes to water")
- `Holds.natural` (what a Hold may dig or wall over in the world) is now anything nobody placed: air, water and lava,
  and any block that isn't a player's (`PlacedBlocks`), a block entity, unbreakable, or the Hive's own Works. Before it
  was a list of stones, so sandstone, clay, ice, most ores, roots, waterlogged plants and mineshaft wood stayed
  standing in rooms and left holes in the walls for water to come through.
- Last pass of every world floor's build: each hollow again (`DRAIN`). Water still in it goes (a natural waterlogged
  block is dried), and any water touching it from beyond the hollows becomes chitin, so nothing runs in afterwards.
  The one gap left on purpose is over the shaft's mouth (the way in from the Heart's chamber).
- Old Holds: `Floor.drained` (NBT `Drained`); a first floor built before rf331 gets the drain pass alone (nothing else
  redone) when a player comes within 96 of it. Not playtested.

## rf332: the Hold stair's outer corners are slabs (Jams, on the rf330 render: "the outer stair I've marked should be a slab")
- `HoldStair.Kind.LANDING`: a step cell whose way up has no step above it (the outer corner of each diagonal step) is
  a bottom chitin slab, level with the step's tread, instead of a stair rising into the shaft wall. Holds and the
  Crucible place it; `Holds.STAIR` is 3, so every Hold's stair is redone in place when someone comes near its Heart.
- `HoldStairTest` checks one landing per diagonal step and that every stair block rises to the step above.
  Render: project files blight/hold-stair/rf332/. Not playtested.

## rf339: Metamorph arms in first person (Jams: "the claw arm blocks the player's view too much ... the arms face straight up, pose them so they're in a more attack oriented pose")
- `GraftDraw.drawArm` (RenderArmEvent) no longer draws the grafted arm in the vanilla arm's pose at full size: it is
  `GraftMotion.VIEW_SCALE` (0.62) of its size, its shoulder `VIEW_DROP` down and back, posed by `GraftMotion.viewPose`
  per shape (blade level under the crosshair, whipfist folded), the hand cocked and claws' talons curled by
  `viewHand`. The vanilla swing still carries it; talons open up to 80% through a swing (`getAttackAnim`).
- Third person: `GraftMotion.hand` (wrist, talon curl) applies to every grafted arm; only claws use it (-25, 30), and
  claws' rest pose is now (5, 14, 0, 70): elbows in, forearms out, talons hooked forward, not splayed across the chest.
- Preview: `python3 tools/preview_shape_hand.py <shape> <out.png>` (first person, perspective, the vanilla
  renderPlayerArm chain); `preview_shapes.py` HAND_SET mirrors `GraftMotion.hand`. Renders: project files
  metamorph/claw-view/. Not playtested.

## rf350: Runeworks steps 1-2, the module core and the ore line (Jams: "componentized ... more player driven engineering"; answers 1A-12A, "B11 - On by default, complicated large array required, high mana per tick cost")
- Design: project files automation/runeworks-design.md (v2). Built: build steps 1 and 2. Next (12A): check in with Jams
  before step 3 (Cauldron, Still, Millstone, Press, Mould, Chiller, focus elements, neighbours, troughs).
- Core (`core/rune/works`, `WorksTest`): `Shapes` finds what a keystone completes (wheel disc 3/5/7 across the face;
  basin water floored and walled, keystone on the wall; sifter trapdoors beside the keystone over air; kiln flue 3-6
  walled, keystone at its foot; cistern any closed hollow; anchor a Resonant box at least 3 each way inside). Frame
  blocks are the `relicforge:works/{crude,tempered,resonant}` block tags; a module works at its weakest block's tier.
  `Grooves` joins carved faces edge to edge (inside corner, flat, outside corner), routes and waypoints; `ManaFlow`
  moves Mana makers to spenders to stores; `WorksRules` holds every number; `ProcessBook` loads
  `relicforge/process/{crush,wash,sift}`, `byproduct` ("source": "*" is the fallback) and `burn` data.
- Runes (tools/gen_runes.py): What crush, wash, sift, kiln, cistern, anchor (needs an awl of material tier 2), intake, outflow,
  channel, conduit; Who filter (item frames hung on the port's block); When measure [level]; How split, overflow. A works
  rune stands alone on its face (`ArrayCompiler.works`): no trigger needed, any gate trigger (powered, stocked, measure,
  signal, pulse, and/not) turns it off, no charge. "Bind" from the design was dropped: the module rune alone makes the
  keystone. Guide: Runic Awling chapter, a Runeworks rune page (`RuneTable.WORKS`).
- Runtime (`rune/WorksRuntime`, once a second per level): modules reshape every 5 cycles, work their 64-item buffers at
  `WorksRules.rate` (pass-through for what they can't work), spend Mana from the keystone's charge; Intakes pull 16 a
  cycle from a container in front; Outflows push into a container or Intake in front, else along channels to the
  nearest Intake that can take it (Split: in turn; Overflow: last, or only when full), 4 ticks a face, persisted in
  `WorksData`. Ports work on containers too (an Outflow on a chest sends its contents down a channel). Ports per module:
  2/4/6 by tier. Conduit networks feed modules and any ordinary array carved on a tapped block; 1% loss per face past 16.
  Kiln: shards 20/60/180..., relics 80% of ten shards, ichor 40, remains 15 into Mana; smelts on fuel heat or 1.5 Mana.
  Anchor: 16 conduit faces on its outer walls, `anchorManaPerSecond` (3) for its 9 chunks via ForgeChunkManager;
  server config `runeworks.anchors` (on).
- Works faces don't count as live arrays; modules are capped 4/8/12/16/24 by awl rank. Breaking or scraping a keystone
  drops its buffers. Sneak with an awl on a bare face beside one of your grooves to carry the groove on. The slate of a
  works face opens on a Works page (formed or the shape problem, status, buffers, pace, Mana, heat).
- Ore line: `GritItem` (grit, washed_grit, slurry; NBT Source = the smelted item), crush 1.5 per raw ore or ore block
  whose furnace result is an ingot (or netherite scrap), wash x4/3 plus a 25% slurry, Sifter slurry to byproducts;
  `relicforge:grit_smelting` makes any furnace smelt grit to its metal. 3D models by tools/gen_works_items.py, tinted
  by `WorksColours` (the metal item's average colour).
- Client: grooves draw a line to each edge where they join (`ClientInscriptions.segments`), conduits and keystones run
  Mana blue, stacks slide along channels (`TransitPacket`), the Crushing Wheel's disc turns while it works and every
  module throws its particles and sound (`WorksFxPacket`). Protocol 68. Not playtested.

## rf351: Runeworks step 3, fluids, six more modules, foci and neighbours (Jams 2026-10-14: "Start on step 3")
- Core (`core/rune/works`): `ModuleKind` gains MILL, PRESS, MOULD, CHILL, STILL, CAULDRON and a `handlesFluids` flag
  (Cistern stores one fluid as well as Mana); `Works.Role.TROUGH` (appended, so role codes already sent stay put).
  `Shapes`: Millstone a flat disc 3/5 across on a frame spindle, nothing else under it, keystone on top at the hub;
  Press a ram of up to 9 frame blocks over a one-block gap and a frame bed; Mould one frame block carved on top, open
  above; Chiller a flat ring of 8 frame blocks round water / ice / packed / blue ice (size 1-4 = how cold); Still a
  frame column 3-6 high from the keystone (side face at its foot), needing a carved Conduit per block of height on the
  column's sides (`coilFaces`) and heat under its foot; Cauldron a bowl of up to 9 air or water cells floored and walled
  with frame blocks, keystone on the outer wall, heat two below the bowl. `Terrain.heat/chill` (fire, lit campfire,
  lava, magma; water 1 to blue ice 4). `FocusTable` loads `relicforge/works_focus/<element>.json` (bends: speed, mana,
  yield, byproduct, fuel, heat, presmelt, doubled), one file per element shipped. `Neighbours`: touching modules with
  synergising foci x1.15, clashing x1.25 speed and x2 Mana (steam), a Kiln with banked heat warms what it touches.
  `ProcessBook` operations mill, press (input "count"), chill. `WorksRules`: tanks 4000 mB, ports 250/500/1000 mB a
  cycle by tier, ingot 144 / nugget 16 / block 1296 / flask 250, mill x1/1.0625/1.125 by tier, purify x1.25 (8 grit
  per purifier), crack after 3000 steam cycles.
- Fluids: `registry/ModFluids` registers relicforge:molten_metal (NBT Source, like grit) and relicforge:brew (NBT Brew),
  with no block or bucket, tinted from NBT (`WorksColours.of(FluidStack)`); `rune/WorksFluids` builds and reads them.
  Ports move fluid as well as items (`pullFluid`/`pushFluid`): from a tank in front (any mod's IFluidHandler), a water
  source (endless) or a lava source (a bucket's worth, the source used up, claim-checked), into a tank or Intake in
  front or along Troughs to the nearest Intake (Split and Overflow as for items), at once, shown by `WorksFluidPacket`.
  Protocol 69.
- Work (`WorksRuntime.items/fluids/steep`, `WorksOps`): Millstone washed grit to dust; Press data recipes, else what
  the crafting table both compacts and takes apart again (nuggets, ingots, storage blocks, hay), never planks to a
  table (`WorksCrafting` caches lookups); Mould casts molten metal into the framed ingot / nugget / storage block, a
  brew into flasks (glass bottles from its Intake), water into water bottles, any fluid with a bucket into a bucket;
  Chiller lava to obsidian, water to ice, molten metal to ingots, plus chill data; Still brew 500 mB to 250 of its
  heart (toxicity x0.6), other fluids run through; Cauldron: a purifier (`relicforge:works/purifiers` tag, blight ichor,
  or an earth relic shard) gives 8 charges, washed grit or dust then purifies to Purified Dust x1.25 (grit wastes a
  charge), metal (grit states, ingots, nuggets, raw ore) melts to molten metal when warm, reagents go into its pot and
  steep into a Plain brew (`BrewPlan`/`BrewState.skipped`) once warm, with a base (water in the bowl or tank, honey,
  spirit) and four of each or nothing more coming; buckets and bottles reagents came in are handed back; a pot that
  can't brew is tipped out. New items Dust and Purified Dust (GritItem; grit smelting covers them). Keystones crack
  from steam: they lose their last rune and drop their buffers.
- Slate: Works page shows tanks, focus, warmth, purifier charges, pot, coil needs and steam wear. Runes mill, press,
  mould, chill (tier 1), still (tier 1), cauldron (tier 1), trough; guide page `RuneTable.WORKS_MORE`. Client: Millstone
  disc turns like the wheel, fluid trickles along troughs, each new module has particles and sound. Not playtested.
- Next (design step 4): the Etcher (Appraise, escalation, catalysts) and the Reliquary.

## rf352: grit in the blast furnace, 3D module shape pages (Jams 2026-10-14)
- `recipe/GritBlastingRecipe` (registered `relicforge:grit_blasting`, data `recipes/grit_blasting.json`, 100 ticks):
  the blast furnace twin of `GritSmeltingRecipe`, so grit, washed grit, dust and purified dust smelt there too, at
  double speed, to the metal in their `Source` NBT.
- `core/guide/visual/ShapeModels`: four new Smith's Guide pages in the runes chapter (after the Works and Works More
  tables), each with three module shapes as turning 3D voxel models (scanline-filled faces, painter's sort, shaded,
  keystone face glowing; Cistern/Anchor lids lift to show the hollow, the Press ram drops, the Still's coil is drawn as
  bands). Hover a model for its rule (`guide.relicforge.ui.works.shape.*`); a size line sits under each
  (`ui.works.size.*`). Layouts are ASCII layers in `ShapeModels.layout`; `GuideTest.everyShapeModelForms` runs each
  through `Shapes.find` (and `heated` for Still/Cauldron), so a shape change that breaks a picture fails the build.

## rf353: Runeworks step 4, the Etcher, Appraise/Cull and the Reliquary (Jams 2026-10-14: "Then on to step 4")
- Core (`core/rune/works`): `ModuleKind` ETCHER and RELIQUARY (runes `etcher` dqwqd, `reliquary` awqwa, tier 1); Who runes
  `appraise` (dwqqwd) and `cull` (ewaawe), ports only (`Works.PORT_WHO`, `appraised`, `culled`; both on one port is a
  problem). `Shapes`: Etcher = an Inscription Table (`Terrain.table`) behind the keystone with frame blocks on 3 or 4 of its
  sides (size); Reliquary = four frame pillars 2-4 tall two out from a solid centre on each side, keystone a pillar foot
  carved facing the centre (size = shortest pillar). `Etching`: TEMPER (artifact: weakest base/material/affix roll,
  rerolled best-of-steer; relic: potency fresh in 0.85-1.15), RECAST (artifact: weakest non-flaw affix swapped for one it
  doesn't carry, elemental ones weighted by the steer and given its element, piece renamed; relic: one payload/motif/
  modifier/element, entries of the steer's element weighted, must pass `Coherence`, never delivery/rarity/level/shifts),
  SCOUR (one flaw, once per piece). Seeded by item seed + op + count + candidate (the catalyst only weighs rolls, so
  swapping flasks can't shop for candidates). `Etching.cost`: Mana
  40/80/160/320/640 and 2 shards of the piece's rank, x1.5 per earlier etching; Fabled/Mythic take 8 Rare shards and a
  Lattice Ingot. `Appraisal`: bar 30-100% (default 80); framed artifact = all its affixes at the bar, framed relic = its
  entries, framed shard affinity / flask element = element filter, nothing framed = mean affix roll or potency share.
- Game: `rune/WorksGear` (stack tag `RelicforgeEtch` {Count, Scoured}; catalysts = flasks of an element brew, 2x, 3x
  stilled once, 4x twice: Stills now mark brew fluid and cast flasks with `RelicforgeStilled`). `WorksRuntime.etcher`/
  `reliquary` loops (own loops, `WorksOps` returns null for them); Reliquary feeds the relic in an item frame on the
  centre block via `Sacrifice.preview` + `RelicNbt.setProgress` (no Forge Heart feast, no Lattice touch) and condenses
  10 same-rank shards with `RelicGenerator.fromShards`. `Inscription.settings` (saved "Settings") holds `op` and `bar`,
  set from the Works page (`WorksPanel.setting`, routed in `InscriptionService.works`, carver only). Hand etching: an
  Etcher's Works page lists 2 (3 at Resonant) candidates for the gear in the main hand; picking one pays the module's Mana
  and the pack's shards/ingot and the off-hand catalyst. No memory-rune minigame for it.
- Review fixes: an etching whose price can't fit the 64-item buffer passes the piece out; a full buffer that can't pay
  lets unusable supplies out; pass-through moves only what fits; hand etching pays the bent Mana (`ModuleState.manaScale`);
  Appraise ports hold back fluids, Cull lets them by; a framed Forge Heart isn't fed (it feasts only at the Spatial Core).
- Guide: fifth shape page (Etcher, Reliquary), Works More table gains the four runes. Tests: `WorksGearTest`.

## rf354: Runeworks step 5, Bore, Reaper, Gather, Rubbings, the G key and the awl overlay (Jams 2026-10-14: "Good, onto step 5")
- Core: `Works.Role.GATHER` (rune `gather` wwee, a port: `port()`, `sorts()`, filters and Appraise/Cull work on it;
  `capPorts` counts it). `ModuleKind` BORE (`bore` dwdwwd, tier 1) and REAPER (`reaper` eqwqeq, tier 0). `Shapes.bore`:
  carved on top of a frame block in a flat ring round an all-air hole 3 then 1 wide (size = width, space = hole cells);
  `bore_ring` when most of a ring stands round an open hole, else `bore_hole`. `Shapes.reaper`: carved on the outer side
  of a ring block, the field flooded flat from just behind it over non-frame cells (`MAX_FIELD` 81, more = `reaper_ring`
  leak). Rates: Bore = width blocks a second, Reaper 0.05 a cell; Mana 2 a block, 0.5 a plot. `Rubbing` (pure): entries
  as offsets from the keystone, turned clockwise round Y to fit (side keystones turn with the side laid on, top/bottom
  ones with the player's facing); one face goes on any face. Tests: `WorksFieldTest`.
- Game: `rune/WorksField` (Bore and Reaper loops, run from `WorksRuntime.run`). Bore: `ModuleState.depth` (saved
  "Depth") = layers cleared under the hole; digs one block a work unit with a stone/iron/diamond pick by frame tier
  (`Block.getDrops`), skips air/fluids (looks past up to 16 empty layers a cycle), stops on unbreakable blocks (bedrock,
  Hold walls) or any block entity (`bore_stuck`), blocks its pick can't harvest (`bore_tough`), `Machines.allowed`
  (`bore_protected`), unloaded chunks, and the world bottom (`bore_done`). Fed items pass straight through. Reaper: plots
  are the cells above the field, worked round-robin (`ModuleState.reapAt`, not saved); ripe crops/nether wart/berries
  (via `Machines.ripe`, one seed kept back), stalks above their base, melons/pumpkins, trees (logs felled 26-way, up
  to 128, within 6 of the trunk, its own sapling replanted from the drops or the buffer); bare plots get the first
  plantable (`IPlantable` block item) in its buffer that survives there. Non-plantables pass through.
  Gather (`WorksRuntime.gather`, after intakes): item entities within 4 of the face's front; into the module (its intake
  buffer) or container it's carved on, else pushed along channels like an Outflow (`Dropped` handler).
- Rubbings: `item/RubbingItem` (paper + charcoal, 2), `rune/Rubbings` (tag `RelicforgeRubbing` {Whole, Key, Facing,
  Faces[{At, Face, Strokes}]}). Use on a carved face = copy it; sneaking at a formed module's keystone = every readable
  carved face on its frame (up to 64); a blank off a stack becomes the rubbing. A full rubbing on a bare face with an awl in
  the off hand carves it: skips taken/guarded faces and runes the awl can't cut, holds module and live caps, 2 Mana a
  stroke from the Spatial Core (free in creative), wears the off-hand awl by the strokes. Not consumed.
- G key: `OpenPanelPacket` (selected) first tries `InscriptionService.openLookedAt` (block reach raytrace, works face the
  player can read) before the relic panel. Awl overlay: `WorksOverlayPacket` (protocol 70) each cycle to players holding
  an awl in either hand, modules within 24 (max 48); `client/rune/ClientWorksOverlay` draws name, status (green working,
  red stalled/unformed, grey idle), pace and Mana% over each keystone face, fading 2.5 s after the last packet.
- Guide: sixth shape page (Bore, Reaper), Works More table gains gather/bore/reaper. Bore depth shows on its Works page.
- Review fixes: felling takes only logs of the base's own kind joined to natural (non-persistent) leaves, so log posts
  and cabins stay; Gather skips items with a pickup delay and anything it can't see from its face (no reaching through
  walls); a rubbing never lays over a face holding a focus; `Machines.allowed` asks claim mods inside
  `InscriptionService.probe` so its Break event never loses a carving (the Bore checks Mana first, too); the Bore's depth
  belongs to its hole (`ModuleState.boreAt`) and resets when the ring is rebuilt; a layer of solid bedrock is done, stray
  bedrock is mined round; the Reaper passes items on only into room and won't plant two-block plants.

## rf355: Runeworks visual polish, glowing frame inscriptions and machines that visibly work (Jams 2026-10-14: "give the machines a visual upgrade to sell the fantasy of being a runic inscriber ... machines to more obviously do their tasks")
- Core: `core/rune/works/FrameGlyphs` (pure): `face(seed, Edges, tier)` gives one frame face's lines, a trim along the
  machine's open edges (second trim at Resonant, corner notches from Tempered) plus a mirrored hex-lattice sigil
  (retried until it has 4+ lines, centred and scaled under 0.56); `colour(ModuleKind)`. Tests: `FrameGlyphsTest`.
- Client: `client/rune/ClientWorksFrames` caches each formed module within 40 (kept to 48) by keystone, runs
  `Shapes.find` on `WorksTerrain(clientLevel)` (3 rebuilds a frame, reshaped every 80 ticks or on size change), and cuts
  every open face of its blocks (not faces into its own hollow, nor carved faces). Drawn at AFTER_CUTOUT_BLOCKS: groove,
  full-bright fill, additive halo. Glow: 0.1 without Mana, breathing at idle, a pulse out from the keystone while working
  (`ClientWorks.sinceWorked`), flaring as forming races out. `ClientInscriptions.receive` calls `formed`/`broke` on size
  changes (forming entries forgotten after 40 ticks). Working keystones draw enchant particles in.
- `client/rune/ClientWorksShow`: each `WorksFxPacket` plays a 22-tick show per kind (item shrinking on a hub, bobbing,
  falling through, swallowed with a beam, a ram head slamming down under the ram flooded from the keystone, cast rising
  in a ring, frost ring, still beam, cauldron swirl, Etcher rings and beams, Reliquary pillar beams, Bore rings and break
  particles at the block it broke, Reaper item riding a beam in). `WorksFxPacket` gained `target` (`NO_TARGET`) and
  `count`; PROTOCOL 71. `WorksRuntime.Cycle.lastTarget` is filled by `WorksField`. Gather into a module or container
  sends an arc `TransitPacket` from where the item lay (channels show their own transit).
- Fixed: grooves on vertical faces drew a cross-bar at every block; a groove now draws only its link stubs (its strokes
  only when it has no links).
- Guide: `ShapeModels` frame faces wear the same FrameGlyphs in the module colour.
- Not playtested.

## rf356: Runeworks step 6, example works in the Smith's Guide (Jams 2026-10-14: "Then on with the guide chapter")
- `core/guide/visual/WorksPlans` (Plan ORE, POWER, BREW, REROLL, FIELD): modules from above as stones carrying their
  `FrameGlyphs` sigil in their colour (pulsing a beat apart down the line), chests, and grooves between them: channels
  with each stage's item sliding along, troughs with fluid running, conduits with Mana sparks; a Cistern's level bar,
  Kiln smoke, fire under Cauldrons, a Bore's shaft dug deeper, a Reaper's cane cut and regrowing; Appraise/Cull tags on
  ports; a legend of the groove kinds. Hover tips per node (`guide.relicforge.ui.works.plan.<plan>.<node>`). A link
  with `to` -1 ends at its last bend (the Cull loop joins the intake channel). Pages 13-17 of the runes chapter
  (captions `runes.plan_*`); no new chapter (tab budget full).
- `client/guide/GuideIcons`: grit, dust and slurry icons take their source from the Icon detail ("minecraft:iron_ingot").
- Previews: /mnt/project-files/automation/guide/example-works-pages.png and example-works-ore.gif.
- Not playtested.

## rf357: rune arrays tick cheaper (Jams 2026-10-14 Spark profile)
- Report: /mnt/project-files/performance/spark-2026-10-14.md. Server held 20 TPS; Relicforge was ~8% of tick time,
  `ArrayRuntime.onLevelTick` the largest share (wild worldgen traps).
- `ArrayRuntime.onLevelTick` skips whole chunks out of entity-ticking range before listing their faces
  (`InscriptionData.chunks()`), instead of building every face in the world each tick.
- Wild arrays: a sleeping one checks `RuneTraps.stillCarved` once a second (staggered by face id); one that could fire
  still checks every tick. Wild arrays that pick only players (no filters, or enemies/players) scan `level.players()`
  instead of a `getEntitiesOfClass` box search.
- Not playtested.

## rf358: the painted dome wall stops eating frames (Jams 2026-10-14 client Spark profile)
- Client profile (Oculus + Distant Horizons): Relicforge was ~42% of the render thread, ~37% of it the dome sky's
  `afterPack` draw, mostly `WallPaint.band` and `WallPaint.draw` building ~100k vertices (1440 strips, haze rows with
  exp/sqrt each) on the CPU every frame.
- New `client/sky/CachedMesh`: a part kept in a VertexBuffer, built in the identity pose and drawn in the frame's pose
  (as SkyScreens' fixed parts already were), rebuilt only when its int[] key changes. WallPaint's face, wear, fin
  shadows, glow, foundations+haze+pillars+leaks, band, band haze and floodlights each have one. Keys: light/fog in
  1/256ths, the cull state, and where you stand in 8-block steps (haze uses the snapped position).
- `ShaderPacks.inShadowPass()` (IrisApi.isRenderingShadowPass, by reflection); `ClientWorksFrames` skips the shadow pass.
- Still per frame, smaller: SkyScreens.paint rows (asin/acos), IndoorSky.bankNear, screen panels.
- Not playtested; needs a look that the wall, band and floodlights still draw in place, with and without a pack.

## rf359: rune decals stay put under shader packs (Jams 2026-10-14: machine inscriptions now and then drawn out in the air)
- Oculus's shadow pass calls LevelRenderer.renderChunkLayer, so Forge fires the AFTER_*_BLOCKS stages again with the
  shadow's pose (seen in Jams's client profile: ShadowRenderer -> dispatchRenderStage -> ClientWorksFrames). The rune
  renderers drew into the shared buffer source there too, so the cuts could show up displaced. Every block-stage
  handler (ClientInscriptions, ClientWorks, ClientWorksFrames, ClientWorksShow, ClientTurrets, ClientFlights; the only
  ones in the mod) now returns in the shadow pass (`ShaderPacks.inShadowPass()`). New block-stage renderers must too.
- Not playtested. If it still happens with no shader pack, the cause is elsewhere.

## rf360: painted wall LOD and early depth rejection (Jams 2026-10-14: run on most machines; LODs? culling?)
- Haze-holding parts (foundations+haze+pillars+leaks, band haze) use `WallPaint.HAZE_AROUND` (360) strips instead of
  1440; the textured face/wear/glow/band keep 1440 (block grain). These are the parts rebuilt as you move.
- Rebuild step adapts: 8 blocks within 1500 of the wall, 32 beyond (`camStep`); the base key ignores height.
- Under a shader pack the sky shaders pin depth in the vertex shader (`gl_Position.z = w` when SkyOverlay) instead of
  writing gl_FragDepth, so the GPU's early depth test drops sky pixels behind terrain before shading them.
- Behind-you strips: the GPU clips them before any pixel work; the buffers are static, so CPU culling would only add
  rebuilds. Not playtested; check the dome under a pack still lands only where nothing else drew.

## rf361: the painted wall gives up its detail with distance (Jams 2026-10-14: every crack showed from 15000 out)
- `WallPaint.detail`/`faceDetail`: weathering fades out between 600 and 2500 blocks from you (WEAR_NEAR/FAR); the
  face pattern (fins, bays, lamps, pipes) fades to the face texture's average tone (`faceTone`, laid over as
  FLAT_MESH) between 1500 and 6000 (FACE_NEAR/FAR), keeping 15% (FACE_FLOOR). Fin shadows fade with the face; the
  lamp glow keeps 35% far off. From the middle of the dome the wall is a flat painted face with a faint pattern.
  Faded parts follow the haze's position steps (8 blocks near the wall, 32 far).
- `IndoorSky.drawBankNear`: the thinning fog bank round you is a CachedMesh now (was 3.6% of frame time).
- Jams's third client profile (after rf358/359): Relicforge 42% -> 12% of the render thread, the wall paint under 1%.
- Not playtested; the distances are first guesses to tune.

## rf362: client config `wallLod` (Jams 2026-10-14: an option to turn the LODs on or off)
- `ClientConfig.wallLod()` (relicforge-client.toml `wallLod`, default true). Off: `WallPaint.detail` returns 1 (no
  wear/pattern fade, no flat overlay, full lamp glow) and the haze uses the full 1440 strips. Read at the top of
  `WallPaint.draw`/`band`; part of every wall mesh key, so flipping it rebuilds at once.

## rf363: the Abyss, step 1: the shell (Jams 2026-10-14: answers 96-110 all A; design backrooms/abyss/abyss-design.md)
- `core.backrooms.AbyssLevel` (a LevelPlan, level `abyss` on the shared `relicforge:backrooms` generator; dimension
  type `abyss`, 384 tall, ambient 0.1, effects `relicforge:backrooms`; biome `abyss`, no spawns). Fill: water
  everywhere, then each region's Things (3x3 cells across, 6 layers of 48 up the loop; one thing per cell, inset a
  block, so a shuffle stays in its region). PERIOD 288, OVERLAP 96, fold lines LOW 48 / HIGH 336; every Thing is
  drawn at `floorMod(y, PERIOD)` and again +PERIOD when that's under 384, so the bands match block for block.
- The loop: `foldAt` returns a whole-world Fold of +-PERIOD, so players go round through BackroomsEvents' fold code
  and nearby things through `carry`; `AbyssEvents.onLevelTick` wraps every other loaded entity (vehicles carry riders;
  BackroomsEvents skips the dismount in the Abyss). Twins: `AbyssLevel.twin(y)`; `AbyssEvents` copies placed/broken/
  blasted blocks in either band to the twin next tick and cancels placing block entities there; bladders mirror
  themselves. Client: `client.backrooms.AbyssClient` draws entities near the far fold line again shifted by PERIOD
  (AFTER_ENTITIES); `DistantHorizonsClient` steps aside in the Abyss. Fog 36 via the level Def.
- Things (`AbyssLevel.Kind`): BELL (BOILER shell/band, BOILER_FLOOR deck round a 3x3 moon pool, POOL_FIXTURE portholes
  and crown lamps, CAGED_LAMP, VALVE, MALL_DECOR bench, a STYLE_BOILER door in the west wall: HATCH_LOCKED/PASSAGE
  (pairs with a Pool Rooms passage door; BackroomsPassages EXITS abyss -> pool_rooms)/EXIT), LIFEBOAT (upturned,
  2-high air pocket, POOL_LAMP each side), BLADDERS, LAMP, BUOY. Rates scale by `air(rx, rz)` (1 in the middle down
  to 0.3 at 1500 blocks out, answer 108A). `shiftable` is false (live shifts would flood bells).
- New tiles 84 AIR_BLADDER, 85 DRAIN, 86 ABYSS_PROP (PROP_ chain/hull/gunwale/buoy red/white/lamp); blocks
  `air_bladder` (AirBladderBlock: hit or use to burst, +100 air to everything within 3, random-tick refill 8%, light 7),
  `deep_end_drain`, `abyss_prop` (AbyssPropBlock, waterlogged, lamp light 15). All unbreakable Backrooms props.
  Assets: `tools/gen_abyss.py`; sounds `backrooms.abyss_hum`/`abyss_distant` (`gen_backrooms_sounds.py abyss`). Music
  borrows the Pool Rooms' track for now.
- Way in: PoolLevel hall deep ends get a 3x3 DRAIN in the middle of the tank floor (not in the lair). `AbyssEvents`
  pulls swimmers within 3 blocks down and sends one touching it to `AbyssLevel.arrival` (3 under a bell's moon pool
  within 3 regions of the middle).
- Test: `/relicforge backrooms go abyss`, `/relicforge backrooms drain` (over a deep-end drain). Preview:
  `LEVEL=abyss tools/backrooms_preview/render.sh shot ...`; renders in project files backrooms/abyss/step1/.
- `AbyssLevelTest`: bands match, fold lines, air sealed but from below, arrivals under air, shuffle stays in region,
  hatches have room in front, air thins.
- Not playtested. Check in game: the fold crossing looks seamless; creatures near the line draw twice correctly; a
  ridden Sea Behemoth crossing the line; the drain's pull; bells hold their air (no leaks on block updates).
- Next: step 2 (Riser, sunken floors, pump halls, cable forest, chandelier fields, anchor chains).


## rf364: relics and artifacts in other mods' chests (Jams 2026-10-14: "loot integrations so our relics and artifacts can spawn in mod added chests"; answers all A)
Design: `/mnt/project-files/loot/mod-chest-loot-design.md`. Before this, relics and combat artifacts came only from mobs.
- `loot/ChestLootModifier` (GLM `relicforge:chest_loot`) acts on chest-like rolls: a position, no block/tool/damage, no
  non-player entity, path not under entities/blocks/gameplay/archaeology. One roll per chest: at most one relic or
  artifact, else maybe a shard (1-2), plus each utility kind the chest lists rolled on its own. Lootr rolls per player.
- Rules and tiers: `core/drop/ChestLoot` reads `data/<ns>/relicforge_chest_loot/*.json` (`loot/ChestLootData`,
  Relicforge's file first so packs win ties; `"replace": true` takes over). Tiers exclude/common/default/dungeon/treasure;
  unnamed `chests/` tables take `default`. Match by table pattern (`*` wildcards), structure id or `#structure tag`
  (looked up at the chest: `#minecraft:village` excluded; ancient city/end city/bastion treasure). Specificity: exact id
  10000, structure 5000, tag 4000, else fixed letters + `priority`. Keyword rules for any mod (treasure/vault/boss beats
  dungeon/temple/crypt beats supply/camp; village/town/bonus excluded) plus namespace rules for YUNG's, When Dungeons
  Arise, Dungeon Crawl, Cataclysm, BoMD. Nether +1 tier, End +2. Name keywords (table path + structure ids) give relic and
  shard affinity (ocean -> water, nether -> fire, ...); artifacts take none.
- Odds (2A): dungeon about 1 in 12 for a relic or artifact, treasure about 1 in 6. Fabled only in the treasure tier (8%
  of its rarity weight, 3A); Mythic is stripped in code from any file (also from `roll_relic`).
- Utility artifacts (6A): the three rf322 chest modifiers are gone; the same vanilla chests name the same kinds in the
  rules, and modded chests get the tier's kinds (dungeon key+lantern, common/default lantern+compass, treasure key).
  `UtilityLootModifier.chestPiece` keeps the old rarity odds; the Department Head key modifier is unchanged.
- `relicforge:roll_relic` loot function (rarities, affinity) for packs' own tables.
- Test: `/relicforge loot test <table> [rolls]` prints the tier, why, affinity and roll counts at your position.
- Tests: `ChestLootTest`. Not playtested; the namespace ids for other mods are from memory, check them with the test
  command when those mods are installed.

## rf365: the Abyss, step 2: structures (Jams 2026-10-14: "continue with step 2")
- `AbyssLevel.Kind` gains PUMP_HALL, SUNKEN, CABLES, CHANDELIERS (cell things) and RISER, ANCHOR (a region's middle
  column of cells, y 0 to PERIOD, so they cross the seam). Per region (own random, `regionKinds`): RISER 6%, ANCHOR 6%,
  theme CABLES 12% / CHANDELIERS 10% (80% of the region's cells take the theme). Plain cells keep step 1's rolls and add
  pump hall 3.5%*air, sunken 4.5%, a few cables 5%, a lone chandelier 3%. `extent()` bounds each thing; `tile()` skips
  things whose box misses the block.
- Pump hall 17x11x9 (facing bits 0-1 hatch, bit 2 along z; facings turned with `3 - d`), air sealed but for a 2x3 moon
  pool. Sunken floor: `slab()` cuts a 13x13 storey (floor to ceiling, found by scoring rows with `Tile.open`) from the
  source level's own plan at a random spot (cached), air and doors dropped, everything else `Tile.sunk`; drawn sheared
  (tilt up to 0.4 a block each way), ragged round edge, ceiling 35% gone, two rows of concrete under it.
  Riser 18x13: 11x11 shaft of air, landing every LAYER (48) with a GRATE car well (railings, PROP_LIFT controls, caged
  bulb, PROP_CHAIN|PROP_DRY cable), ladder (POOL_LADDER) at (8, 11), rest grates every 12, a 4x3 side room east with a
  2x3 hole in its floor, landing dressing from the seed. Anchor 19x19: 24 links of PROP_IRON (pitch 12, alternating
  planes, interlocking), lamps on every third, the anchor in place of 3 links (`facing` = first link).
- `AbyssEvents.callLift` / `onRide`: using PROP_LIFT queues a 50-tick ride; stay within 3.5 blocks and you're moved
  +-LAYER (wrapped) with a relative teleport. Tile `PROP_DRY` bit for props hung in air.
- `Tile.SUNK` (variant bit 20) marks a block under water: `BackroomsPalette` waterlogs it if the block can be, puts
  water instead if it has no collision, else leaves it. `BackroomsFurnitureBlock`, `BackroomsFixtureBlock` and
  `FluorescentPanelBlock` (so caged lamps, sconces, chandeliers, table lamps) gained WATERLOGGED (default false;
  blockstate variant keys are partial, so no asset changes). Whole-block props (hull, buoys, iron, lift) are no longer
  waterlogged (step 1's hull could have leaked into a lifeboat's air).
- New prop variants 6-10 (cable, bulb, dead bulb, iron, lift) in `tools/gen_abyss.py`. Preview handles SUNK and the new
  props; renders in project files backrooms/abyss/step2/.
- Tests (`AbyssLevelTest`): every kind turns up, Riser and pump hall air sealed, the lift car waits a landing up and
  down, sunken floors are all under water, fill and tile agree in every new kind's region.
- Not playtested. Check in game: the lift ride (stand in the car, use the controls), the Riser's ladder and landings,
  sunken floors' blocks waterlogged (no dry pockets), light from chandelier fields.
- Next: step 3 (Sunken Facsimiles move in).

## rf366: the Abyss's water stays dark

Jams: the Abyss was too bright (open water showed bright teal). Cause: vanilla scales the underwater fog colour up as the
player's "water vision" builds (full after ~30 s under) until its brightest channel is 1, so the biome's near-black
water fog (0x061418) became teal. `client/backrooms/AbyssClient.fogColour` (ComputeFogColor, HIGH priority so relic skies
still tint after it) now pins the fog to that dark colour in the Abyss; Night Vision or Conduit Power lift it a little
(0.05, 0.15, 0.18). Not playtested.

## rf367: the Abyss, step 3: Sunken Facsimiles move in

Design: `/mnt/project-files/backrooms/abyss/abyss-design.md` section 3 (Q98A, Q100A). Renders in
`backrooms/abyss/step3/` (bells, crawlers, fry_anglers), drawn offline from the real body code by the new
`tools/sea_preview/render.sh out.png [yaw] [pitch] form:seed[:age] ...`. Not playtested.

- **Forms** (`core/facsimile/SeaForm`: FISH, BELL, FRY, CRAWLER, ANGLER). `BodyGenerator.sea(pool, seed, room, form, abyss)`;
  the old 3-arg `sea` is FISH/not-abyss and rolls exactly as before (test-guarded). `abyss` swaps the size weights for
  `ABYSS_SIZE_WEIGHTS` {6,30,38,26}. New sea parts, gated by tags only the generator adds (`bell_form`, `crab_form`):
  plan `bell` (family "bell", pitch 0) + torso `bell_dome` (4 `rim` flap bones, sockets rim_a..d) + head `bell_face`
  (upside-down face on a stalk) + growth `stinging_tendrils`; plan `sea_crawler` (family crawler) + torso `crab_shell`,
  arm `pincer`, leg `crab_leg`, growth `crab_legs`, head `crab_face`, gait `sea_scuttle`. Fry: fish plan, a "face" head,
  only fins and tail, scale 0.5-0.75. Angler: the angler head plus `lure` on its crown. Bells and crabs never reach
  megalodon. `BodyAnimator.bell` (rim beat `bellBeat`, trailing growths); `BodyStats` grows bells like fish.
- **Behaviour** (`entity/SunkenForms`; Facsimile fields `seaForm`/`abyssBorn`/`school`/`perched`, NBT SeaForm,
  AbyssBorn, School): bells move on their beat (`bellTravel`), sting what touches them (60% attack + poison 4 s, once a
  second per victim; a thrall only its target) and light up once they have a target (client `bellLight`, renderer
  block light, GLOW particles); fry `SchoolGoal` keep station on the leader, take its target, +60% attack in block
  light < 5; crawlers climb in water (`FacsimileClimbing.tickWall` allows water for them; vanilla water travel does the
  climbing) and `PerchGoal` hangs them on walls/chains when idle; anglers `LurkGoal` wait 6-12 blocks off and lunge
  at 6 (or once hurt). `seaForm()` reads bell/crab from the body so the client knows them. Glow material is now drawn
  full-bright on every body (lures, photophores, stinging cells); anglers' lures give off GLOW particles.
- **Spawning** (`backrooms/AbyssSpawns`, called from `BackroomsEvents.onLevelTick` instead of the old early return):
  every 200 ticks per player, keep 2 (3 in the dark) Sunken within 48 (a fry counts 1/4), 18-36 blocks off in any
  direction (up to 20 above/below, wrapped into the loop), out of sight or past the fog; crabs only beside something
  solid; fry as a school of 4-8. Up to 3 glow squid near each player. With no water mimic within 48, 1 in 3 ticks hides
  one. The biome still spawns nothing itself.
- **Water mimics** (`Disguise.Form` BUOY, LIFEBOAT, LAMP, HANGING_CHAIR, AIR_POCKET; `Disguise.LAND`/`WATER`;
  `Surroundings.water`): sites need open water round them; blocks are abyss_prop states (buoy bands, hull, gunwale,
  cable, bulb) and an office chair. AIR_POCKET: a 3x3 hull over a gunwale ring with `Disguise.POCKET` in the middle
  (not a hitbox: `body()` keeps only the column at y >= 0), drawn as a water surface (`MimicDisguiseRender.pocket`);
  it's water, so no air; its bubbles sink (`MimicFacsimile.tickPocketClient`). `MimicFacsimile.growAtSea()` (NBT Sea):
  variant "aquatic", a fish body (room 7), water forms only, no floor check, settles while in water, no camo.
- **Overworld**: `Backrooms.homeOf(by)`: a Sunken Facsimile's grab or killing blow drags you to the Abyss. Drowning
  (health would drop to 4 or less) below sea level - 12 in `#is_deep_ocean`: chance `noclip() * 0.25` to drop into the
  Abyss with full air (`accidents()` gated). Sunken spawns: river modifier deleted, ocean weight 4 -> 2, only below
  sea level - 10 (`Facsimile.SUNKEN_DEPTH`).
- **Rebreather** (built in a worktree, merged): `ArtifactKind.REBREATHER`, base `gill_rebreather` (charges 3, recharge
  90 s, air 140, capped at 300), only from `facsimile_gill` (`ArtifactMaterial.GILLS`; gills make no other utility
  piece). Use under water: gives back its air (a charge); full air or on land: a message, no charge. Held under water:
  +1 air every other tick (drowning halved). Affix `utility_deep_lungs` (+20-40% air). Loot via
  `relicforge_chest_loot/default.json`: underwater ruins (small 6%, big 7%), buried and shipwreck treasure (7%). Code in
  `artifact/utility/Rebreather`, maths in `core/artifact/RebreatherRules`; model/textures from
  `tools/gen_artifact_models.py`; guide column in `UtilityDemo`. Note: `ExportShippedData` deletes the hand-made
  `burn/`, `byproduct/`, `process/` and `works_focus/` data folders (its keep list is stale): restore them with git
  after running it.
- **Water specks** (Jams: pink): vanilla's `minecraft:underwater` particles are violet (0.4, 0.4, 0.7); the provider is
  re-registered in `ClientRegistration.registerParticles` to wrap vanilla's and recolour them `AbyssClient.SPECKS` in the Abyss.
- **Test**: `/relicforge backrooms go abyss`, `/relicforge backrooms sunken <fish|bell|fry|crawler|angler>`,
  `/relicforge backrooms watermimic`. Tests: `AbyssFormsTest`, `UtilityArtifactTest`, `ChestLootTest`.

## rf368: Crawlers swim like crabs

Jams: crawlers swung their arms in ugly ways. Off a wall, a chain or the floor, a crab used the biped swim stroke (both
arms sweeping round 60 ± 50 degrees) on its pincers and the walking stride on everything else. Now
`BodyAnimator.crabSwim` (a crab is `BodyAnimator.crab(body)`: a crawler with `claw` arm bones) holds the claws folded
in before its face with a slow pinch now and then, stops the stride, and paddles the legs and flank legs in a wave from
front to back (`CRAB_PADDLE`, `CRAB_LAG`; flank-leg bones come in leg/shin pairs down their chain). `FacsimileModel`
passes "swimming" only when a crab isn't on the ground, climbing or clinging, so on a wall under water it walks.
GIF: `backrooms/abyss/step4/crab_swim.gif`. Test: `AbyssFormsTest.aSwimmingCrabKeepsItsClawsFoldedAndPaddlesItsLegs`.
Not playtested.

## rf369: the Abyss, step 4: structures, batch 2 (and lifeboats reshaped)

Design: `/mnt/project-files/backrooms/abyss/abyss-design.md` section 4 (items 8, 9, 11, 12, 14, 15) and section 8
step 4. Drowned mimics skipped (Jams: "Skip the drowned copy of player bases"). Renders in `backrooms/abyss/step4/`.
Not playtested.

- **New kinds** in `AbyssLevel.Kind`: SCREEN, AQUARIUM, ESCALATOR (region-level), WHALE_FALL, POOL, VENT (cells).
  `roll()` now keeps a `taken` cell table: a screen takes the middle row of cells for its 3 layers and suppresses the
  region's Riser/anchor column; AQUARIUM and ESCALATOR each take a whole row of 3 cells in one layer (rolled from the
  region random after the column, so older column positions are unchanged). New cell kinds are rolled after
  CHANDELIERS, so older cell rolls are unchanged too (cells that were empty may now hold one).
- **Filter screens** (`screen(rx, rz)`): epoch-independent, decided per line and run of `SCREEN_RUN` 4 regions, so they
  run on through neighbours and never shuffle. `box(Thing)` gives a thing's turned box (used by `tile()`).
- **New tiles**: `Tile.BONE` (bone block, axis), `SILT` (mud), `LOST` (a Lost Property container, facing + floor);
  prop variants `PROP_SCREEN`, `PROP_GLASS` (solid, dry, translucent, seamless), `PROP_HEAP`/`PROP_HEAP_PICKED` (use to
  sift: `AbyssPropBlock.heap`), `PROP_VENT`. Textures/models from `tools/gen_abyss.py`.
- **Game side** (`AbyssEvents.onAbyssTick`): a vent's column lifts you (`VENT_LIFT`, `VENT_TOP_SPEED`) and gives air
  within `AbyssLevel.VENT_AIR` of its middle; `ventBubbles` sends bubble particles up each vent near a player; a drowned
  (waterlogged) `EscalatorBlock` pushes you down its flight and sheds mud particles (`animateTick`); a DEEP_END_DRAIN
  in the Abyss sends you to the Pool Rooms (`backUp`). `AbyssSpawns.feed`: a whale fall gets a fry school and crabs
  when a player comes within 44 blocks (once per 6000 ticks each).
- **Lifeboats** (Jams: looked like running water, too roomy): `lifeboat()` is a pointed 7x5 hull over a one-block
  pocket (`boatHull`, `boatPocket`); the hull texture is safety orange with a white stripe, the gunwale a grey fender.
  The water sheen: `ABYSS_PROP` was `noOcclusion`, so water drew its flowing side face against the hull; now it can
  occlude and `getOcclusionShape` is a full block only for solid opaque props (not glass), empty for the rest.
- **Preview**: `tools/backrooms_preview/stand_ins.py` draws stand-ins for vanilla bone/mud (the renderer falls back
  to `tools/backrooms_preview/stand_ins/` for assets it can't find).
- **Test**: `/relicforge backrooms go abyss`, then `/relicforge backrooms abyss <screen|aquarium|escalator|whale_fall|pool|vent|...>`
  jumps beside the nearest one. Tests: `AbyssLevelTest` (screens run on and don't shuffle, clogged, lost property;
  wet things all under water and in their box; some pools drain; vent current; aquarium air sealed; lifeboat pocket).

## rf370: the Abyss's hung chains and cables never end

Jams: chains for the chain/cable forests, chandeliers and the like should reach all the way to the top or the bottom.
- `AbyssLevel.Emit.hang(dx, dy, dz, tile, dir)`: a drawer hangs a line from a point, up (1) or down (-1). `fill()` draws
  everything else first, then runs each line round the loop through open water for up to `HANG_REACH` (half the loop,
  144 blocks, far past the fog) and stops at the first thing drawn in its way. Half the loop, not all of it, so a line
  hung up from a thing doesn't come round and up into its own underside (a bell's moon pool).
- `tile()` = `hardTile()` (the old logic) plus the lines of the region's things. `turned()`/`sunk()` forward `hang`.
- Hung up: bell, bladders and lamp tethers, chandeliers, the escalator's landing lamp, whale-fall cables, short
  cables/chains in a forest. Hung down: buoy moorings. Whole forest lines go both ways (so the whole loop).
- Renders: /mnt/project-files/backrooms/abyss/step5/chandeliers*.png.

## rf371: wallpaper tears run as one strip, on one face (Jams 2026-10-14: "a more continual tear", "directional")

The Backrooms' peeling paper was a scrap per wall block, rolled per block, on both faces of the wall, so it read as
patches. Now a tear is one strip down two or three blocks of a plain-hall wall (`BackroomsLayout.Wear.wall`: chance
`peel * 0.5` per column, clear of the outlet, vent and streak rows): `Tile.PEEL` starts it in a ragged point,
`PEEL_MID` carries it on, `PEEL_END` stops it where the torn strip still hangs on (a cutout flap tilted 22.5 degrees
off the wall, its pale back to the room). Its span meets itself at every block edge (`tear_span` in
`tools/gen_backrooms.py`), so the pieces join at any length. Tile wall bits 6-7 (`Tile.tear`) and the block's new `tear`
property (0-3): bit 0 the other face, bit 1 leaning the other way; only the torn face shows it, the back is plain paper.
Gap: drywall with browned paste and scrapes, the paper's edge shadowing its top, a pale torn edge and a browned halo.
The offline preview now draws element rotations (`Box.rot`) and peel ends as protruding. Previews
/mnt/project-files/backrooms/wallpaper-tear/. Not playtested.

## rf372: the Abyss, step 5: the Leviathan and its Sump

Design: /mnt/project-files/backrooms/abyss/abyss-design.md section 5 (answers 101-103 A). Not playtested.
- **Body** (`core/backrooms/boss/LeviathanBody`): one eel genome, 16-24 `leviathan_link` torsos (weight 0, only for it),
  thinning to 45% at the tail; a sea head (gulper, lamprey disc, angler, face in maw) drawn `HEAD_GROW` 1.8x; mismatched
  pecs, a fluke, remnants down the flanks, fins and worse on the back. Fixtures (`tools/gen_facsimile.py`, Leviathan
  section): `exit_lure` (always; crown or back), `throat_lift`, `fin_chandelier`, `screen_gill`, `spine_pipes`.
  The generator deletes the hand-written step-3 sea parts: `git checkout -- src/main/resources/data/relicforge/relicforge/facsimile/` after a run.
- **Chain** (`LeviathanChain`): link middles at fixed gaps, each drawn after the one before (follow the leader). The
  server's places the `LeviathanPart` hitboxes (back links take half from above, inside hits double); the client's,
  fed the synced head, is what's drawn. Spawn data carries the chain; a head jump over 6 blocks shifts it whole (loop wrap, dive).
- **Draw** (`client/backrooms/LeviathanRenderer`): `LeviathanBody.linkFrames` moves each link's bones from the straight
  rest pose onto its point and facing, plus a swim wave; `jawFrames` drops the jaw (lunge tell, suction). Per-link light.
- **Sump** (`AbyssLevel.Kind.SUMP`, one region in each 3x3 group, 85% of epochs, in a layer no screen crosses): a
  concrete funnel down to a grate over an iron impeller, banded walls, rim walk, lamp rings, 4 valves. The lair box
  (`lairArena`) is the whole region column, so the wake comes from entering the region.
- **Fight** (`entity/Leviathan`, `BossSheet.ABYSS`, `LeviathanMoves`): circles past the fog, lunge (with a tell),
  coil, dive (comes back from the far side), call (bursts bladders, floods air pockets for a while). At 2/3 it goes home:
  suction toward the grate (each valve turned eases it), lights out, tears the funnel open (lent water). At 1/3 a bite
  swallows: held in its head (`startRiding`, hidden, red overlay), hurt and losing air each second; spat out after
  enough damage from inside or outside, else digested. Death: badge, Ledger badge, shards, `relicforge:abyss` relics.
  `BossLairs` takes any `Mob & LairBoss`; `DepartmentHead` is the other one.
- **Not yet** (step 6): its material (`leviathan_baleen`), Requisition, voice sounds, trophy, guide page. `BossLootTest`
  and `DepartmentHeadVoiceTest` skip ABYSS until then.
- **Test**: `/relicforge backrooms go abyss`, `/relicforge backrooms abyss sump`, `/relicforge backrooms leviathan`
  (calls one up circling you), then `leviathan info|move <lunge|coil|dive|call|suction|lights_out|tear|swallow>|stage|kill|clear`.
  Tests: `LeviathanTest`. Renders: `tools/leviathan_preview/render.sh out.png [yaw] [pitch] seed[:mouth[:bend]]`;
  /mnt/project-files/backrooms/abyss/step5/leviathan_*.png, sump_*.png.

## rf373: the Abyss, step 6: loot and story

Design: /mnt/project-files/backrooms/abyss/abyss-design.md sections 5-6 (answers 104, 109 A). Not playtested.
- **Relic entries** (`DefaultAxisPool.abyss`, origin `relicforge:abyss`, Rare, only on the Leviathan's relics): `swallow`
  (a dash with the new `maw` look: a ghost of jaws, and what it hits is carried along), `the_lure` (pull, glowing, mark),
  `the_coil` (3 chains, vulnerable), `crushing_depth` (shred, slowness, mining fatigue), `sounding` (a drowning gravity
  well), `recirculated` motif (knockback on hit, Dolphin's Grace to you). Boon `leviathan` (passives; water breathing and
  night vision while under).
- **Sea Behemoth** (Q104): a relic carrying the `leviathan` boon or any Abyss entry rises as a small Leviathan
  (`LeviathanBody.small`, 8 links, `Mutant.mountBody(.., "leviathan")`) and its press is a coil (pull in, hold, slow)
  instead of the slam.
- **Loot**: `leviathan_baleen` joins the Fixtures (9 now; underwater perk: water breathing + night vision);
  `requisition_abyss` (summons the Leviathan wherever you stand in the Abyss); `leviathan_jaw` trophy (GEAR, tier 4,
  to the top damager); badge colour `FloorStock.ABYSS_COLOUR`; voice `department_head.leviathan.*` (reused sounds).
  Assets from `tools/gen_abyss_boss_assets.py`.
- **Story**: Torn Pages `TornPage.abyss` (the Lobby-leak line and the drain author) and `TornPage.reservoir` (the
  typed notice "RESERVOIR (RECIRCULATING). STAFF ONLY."), the Leviathan on the heads/loot/fixtures guide pages.
  Advancements `abyss` (Deep End), `recirculated` (minecraft:impossible, granted in `BackroomsEvents` when the loop
  takes a player round, via `award`), `leviathan` (Intake).
- `ExportShippedData` now keeps the Runeworks folders (process, burn, byproduct, works_focus); it used to delete them.
- **Test**: `/relicforge backrooms boss abyss`; Tests: `AbyssLootTest`; guide renders in
  /mnt/project-files/backrooms/abyss/step6/guide_pages.png.

## rf374: chunk relic budget against mob farms (Jams 2026-10-15: "chunks should have a budget for giving relics to mobs that slowly is depleted as players kill mobs with relics in a given chunk")
- `core/drop/ChunkBudget` (pure rules, `ChunkBudgetTest`): costs (bearer kill 1, relic 1, artifact 1, shard 0.25),
  linear regrowth over game time, share = budget / size.
- `loot/ChunkRelicBudget`: per-dimension SavedData `relicforge_chunk_budget`, only chunks that spent something are stored
  and they drop out once refilled. `share(...)` scales: the bearer spawn roll (`BearerEvents.onFinalizeSpawn`, by the
  spawn chunk), bearers' relic drops (`onDrops`), `RelicDropModifier` relic/shard chances and `ArtifactDropModifier`
  (bearers and Facsimiles). A bearer's spawn chunk is saved in its persistent data (`RelicforgeBudgetHome`) so a farm's
  kill room and its spawning floor both pay. Bearer kills only count with a player hit (relics only drop then); the loot
  modifiers spend on any drop.
- Not limited: chest loot, bosses (`keeps_relics`), Mutant table, Blight/Ledger/Annex rewards. Arming outside the
  natural spawn roll (commands, Backrooms floor stock, Blight, Facsimiles) isn't gated, but those bearers' drops are. Config and test command in "For server admins" above.
- Not playtested.

## rf375-rf376: Abyss playtest fixes (Jams)

- First commit (dec3af04, labelled rf374 by mistake; rf374 is the relic budget): Boiler Rooms goods (`ProductBlock`) are waterloggable (filter screens left dry pockets); the lifeboat keel is
  hull (a gunwale is a top-half slab, so it floated); `POOL_FIXTURE` no longer `noOcclusion`, the wall-set porthole and
  lamp occlude (`PoolFixtureBlock.getOcclusionShape`) so water stops drawing its flowing face over them.
- Then: `BOILER` no longer `noOcclusion` (diving bell shells drew the same water face). The Riser: ride sounds are short
  rider-only cues (the minecart loop stacked), a blindness fade either side of the jump (`AbyssEvents.FADE`), a little
  sway; the controls are a console model (`tools/gen_abyss.py` riser_lift, `AbyssPropBlock.CONSOLE`, panel faces east,
  no occlusion). Preview: /mnt/project-files/backrooms/abyss/step6/riser_console.png.
- rf376: `CatwalkGrateBlock` is waterloggable (blockstate from `tools/gen_backrooms_levels.py`); the Sump's grate is emitted sunk.

## rf380: Staff Key slipstream (Jams 2026-10-15: key exits shouldn't return you to the door you entered; travel like a slipstream with a temporary exit door, nether-portal style)

- `backrooms/Slipstream`: every block walked in any Backrooms level (per-tick steps up to 4 blocks; folds, passages,
  shuffles and pearls don't count) adds to a drift saved in the player's persisted data (`RelicforgeSlip`), reset when
  they come in from outside (`PlayerChangedDimensionEvent`). `land(...)` maps it out: return point + drift x `SCALE` (8),
  in the return point's dimension, clamped inside the dome wall (radius minus apron, blend and 64) and the world border,
  then searches 24 blocks round for dry, firm, lava-free ground with room for a door (claims via `Casters.mayEdit`).
- `StaffKey`: a door the key opens from inside (`Kind.OUT`) now goes out along the slipstream and stands up a paired
  office door (`Kind.BACK`, wallpaper copied) where you land, facing you. For `PAIR_SECONDS` (60) after the first trip
  either door leads to the other (party follows, step back in; going back in saves a new way home and restarts the drift),
  last 5 s smoke, then both close and the stood door puts back what was there. No safe ground near: the old way home.
  No room/claim for a door: you land without one. Natural EXIT doors are unchanged (back where you came from).
- Lang: `staff_key.home` says "leads out", new `staff_key.slipstream`; advancement text no longer says "home".
- Not playtested.

## rf381: Backrooms hum volume (Jams 2026-10-15: some players are sensitive to the fluorescent lights' sound)

- New client setting `backroomsHum` (relicforge-client.toml, 0 to 1, default 1): scales every Backrooms level's hum loop
  (`relicforge:backrooms.hum` and `backrooms.<level>_hum`, the lights' buzz and room tone). Distant noises and music
  are unaffected.
- `client/backrooms/HumVolume`: on `PlaySoundEvent` the biome's loop is wrapped (`Scaled`/`ScaledTicking`) so only its
  volume changes; the biome handler's fade in/out still drives it, the volume is read each tick so a change applies to a
  hum already playing, and it starts even at 0 so turning it back up brings the hum back without leaving the level.
- Not playtested.

## rf382: mobs scale to nearby players (Jams 2026-10-15: "scale their health and resistances to nearby players along with relics up to uncommon", artifact armour on zombies/skeletons "capping out at uncommon", keep the power fantasy)

Before this, only the Blight read player level (HiveGrowth); bearers scaled by distance/difficulty, everything else was fixed.
- **Rules** `core/bearer/MobScaling` (+ `MobScalingTest`). A spawning hostile is measured against survival players within 128
  blocks like a new Hive (`HiveGrowth.meets`, Paragon included), then *trails* them: mob level = floor((met - 1) x 0.75),
  capped at 44 (what a level 60 player draws; Paragon only widens the gap). Health x(1 + 0.025/level) (x2.1 at top), armour
  +0.15/level (max 8), toughness +0.05, knockback res +0.004, damage cut 0.3%/level (13%). Mob damage, speed and cast power
  are untouched, so a level 60 player's mobs take ~2.4x the damage while the player's own damage has grown several times.
- **Relics:** bearer odds x(1 + level/132); a non-elite's Common may come Uncommon (up to 50%), applied after the elite step
  so scaling alone never makes a Rare (existing Rare rolls by health/distance are unchanged); +1 relic level per 15 mob
  levels; caster level + level/4 under the same cap 30 (`BearerRules.loadout/casterLevel` overloads, `CastContext.level`).
- **Artifact armour:** mobs in tag `relicforge:wears_artifacts` (zombies, husks, drowned, skeletons, strays, wither
  skeletons, piglins) spawn in 1-4 artifact pieces (Common/Uncommon only) 2% of the time for new players up to 20% at the
  top, replacing vanilla armour in those slots; 8.5% drop chance per piece; the chunk relic budget (rf374) scales the chance
  and a dropped piece spends it.
- **Server side** `bearer/MobLevels`: FinalizeSpawn (NORMAL, before bearers at LOW) stores `relicforge_mob_level` {Level,
  Pending}; EntityJoinLevel applies modifiers + armour once; LivingHurt applies the cut. Spawn types NATURAL, SPAWNER, PATROL,
  REINFORCEMENT, JOCKEY only (no eggs/commands/summons/worldgen). Tag `relicforge:no_level_scaling` excludes bosses. A creature
  the Blight turns sheds the scaling (`Blight.attributes` -> `MobLevels.clear`), since strain already tracks players.
  Backrooms/Abyss spawns call finalizeSpawn directly and so don't scale (their floors have their own ladders).
- **Config** (server, spawning): `mobLevelScaling` 0..1 (strength), `mobArtifactArmourMultiplier` 0..5.
- **Not verified in game:** artifact armour models on zombies/skeletons/piglins, Jade health readouts.

## rf383: Mana and Stamina grow with levels (Jams 2026-10-15: base pools and regen were much too high)

- Base pools 100 -> 20; regen Mana 3 -> 0.6 /s, Stamina 8 -> 1.6 /s (`core.stats.StatRules.BASE_*`, used by `ModAttributes`).
- Per point: Intellect +4 max Mana (was 3), Might +4 max Stamina (was 2), Spirit +15% Mana regen and Vitality +15%
  Stamina regen (were 2%). About 20 points in each (a level-30 build) gives 100 pools and 2.4 / 6.4 a second.
- Old saves keep attribute bases, so `StatEvents.rebase` resets the four bases to their defaults on login.
- Rubbings cost 1 Mana a stroke (was 2). Mobs' pools (`BearerRules`) unchanged.
- Left as is and flagged to Jams: relic costs (Rare 15, Fabled 25, Mythic 40 before complexity, so higher rarities
  need a grown pool), boon Stamina costs (dash 12, double jump 8, flight 5/s), drain payloads (damage x 0.3 empties a
  20 pool in PvP), flat max-pool gear (of_the_well +10-25, recursion sigil -15), slate pours (20, now the whole pool).

## rf384: workstations attainable before netherite (Jams 2026-10-15)

- The Hearth (`relic_forge` recipe) had a lodestone in the middle, which costs a netherite ingot: now a gold block
  (amethyst, diamond, obsidian, gold block). Guide craft grid matches. Every other station recipe was already iron/copper/stone tier.
- Resonant upgrade (`WorkshopService.tryUpgrade`): a blaze rod + 3 Rare shards, was a netherite ingot. Lang
  key `upgrade.netherite_tier` renamed `upgrade.blaze_tier`; guide step, tooltips, Athanor help, advancement (regenerated by
  tools/gen_advancements.py) and the floating item over Hearth/Altar (`StationGemRenderer`) follow. Tempered stays diamond + 2 shards.
- The Resonant models still read as blackened metal (gen_station_tiers.py), left as a look, not a material.

## rf385: Resonant upgrade back to netherite (Jams 2026-10-15)

- Jams: the top tier should still take netherite; only the initial workshop blocks must come before it. rf384's blaze-rod
  Resonant upgrade is reverted (netherite ingot + 3 Rare shards again, with its lang/guide/advancement/floating item).
  The Hearth recipe keeps the gold block in place of the lodestone, so every station can be built before netherite.

## rf386: the Minimap relic and its map motifs (Jams 2026-10-15: "Expand the navigation class of relic to add a passive minimap relic along with the suite of motifs that give it granular utility")

- **Boon** `minimap` (Common, weight 6, senses, 6% Mana reserve; `Boons` magnitude = radius shown, 32 +12/rank, cap 80,
  radial so range modifiers grow it). Not in `BearerRules.MOB_BOONS`, so mobs re-roll it. DESIGN.md "Navigation" has the player-facing rules.
- **Boon motifs**, a new kind: motifs that provide `Roles.BOON_MOTIF` and need a tag their boon provides. A pure
  passive now rolls those (and only those) in `Roles.boonMotifSlots` (payload + motif slots + 1 = 2/2/3/5/6):
  `RelicComposer.fillBoonMotifs` in the generator and Fusion (inputs' first), and a pure passive's level-up shift may add one
  (`rollMutations`; other passives roll exactly as before). `Coherence` allows a pure passive only boon motifs, within the slots.
- **The sixteen map motifs** (`core.nav.MapMotif`, `minimap(pool)` last in DefaultAxisPool): watch, herd, kin, lodes,
  hoards, cages, fallen, hearth, bearings, helm, charts, footsteps, shadows, warning, contours, horizons (ids `map_*`).
  Numbers and geometry in `core.nav.MinimapRules` (MinimapTest). `Sense.oreColour` moved to core (Seek uses it).
- **Client** `client.nav.ClientMinimap`: overlay `minimap` above the hotbar; a 160x160 land texture sampled from loaded
  client chunks 16 rows a tick (surface with vanilla relief and water depth; a floor-plan slice under a roof or in a
  ceiling dimension), swapped in per pass, drawn turned/slid under you in a ForgeFrame window. Marks drawn each frame;
  ore scanned 160 columns a tick, block entities once a second. Hidden/vanished/disguised entities only show to truesight.
  Client config `minimapSize` (48-160, 80) and `minimapRight`. `HudCorners.leftTop/rightTop` step below the map.
- **Home sync**: `WaymarkPacket` carries home (bed, else world spawn in the overworld), sent with the waymark and on
  `PlayerSetSpawnEvent`. PROTOCOL 72. `ClientSurvey.stake()/home()`.
- Explain lines for every motif, demos `boon_minimap`, `boon_minimap_prospector`, `boon_minimap_nightwatch`,
  `boon_minimap_wayfarer` (all sixteen motifs between them), guide page Relics > Minimap (`MinimapDemo`).
- **Check in game:** each demo in the creative tab; the map while walking, turning (Helm) and underground; a waymark
  far away on the rim; bed/death pins after sleeping and dying; ore pins in a cave; night hatching; arrows streaking;
  the Ledger tracker stepping under the map with `minimapRight`; frame rate with a 160 px map.

## rf387: passive night vision no longer pulses (Jams 2026-10-16: "the vision pulses as the effect is reapplied")
- Cause 1: `BoonService.effect` took away any quiet (ambient, hidden) effect of 13 s or less when its own boon was off,
  so a data rider's or data boon's held night vision (radiance passives, `ElementRiders`/`DataBoonService`) was removed
  every second and re-added 5 ticks later. It now removes only the copy it gave (player persistent-data tag
  `relicforge.boon_effect.<effect>`); water breathing and fire resistance had the same fault.
- Cause 2: interval rules gave 12 s of night vision every 4-5 s, so it ran under the 10 s mark where vanilla starts to
  flicker. Goggles, Reading Glasses, Leviathan and the Fixtures baleen now give 15-16 s. `NightVisionRenewalTest`
  guards every interval rule in the data (interval + 10 s at least).
- rf388: the code defaults the data mirrors (FloorEntries goggles/reading_glasses, DefaultAxisPool leviathan,
  DefaultArtifactPool leviathan_baleen) give the same 15-16 s, so the data-matches-code tests pass and a re-export keeps it.
- **Check in game:** a radiance passive, Goggles underwater, Reading Glasses while sneaking: steady sight; taking
  Night Sight off still ends its night vision at once.

## rf389: world edges and config (polish thread F, state-of-the-mod items 28, 29, 32)
- **Slipstream** (`backrooms/Slipstream.java`): split into `aim` (where the walk comes out; asks the chunks there to
  load with a PORTAL ticket) and `land(aim, mayUse)` (finds ground once `Aim.ready()`). Never stands you on a claimed or
  spawn-protected spot (`Casters.mayEdit` on the standing spot as well as the door). The Staff Key waits (`LEAVING`,
  up to 10 s) for the chunks instead of generating them on the main thread, then falls back home.
- **Staff Key doors** (`StaffKey.Record`, SavedData `relicforge_staff_key_doors`): every open door is written down; its
  chunk is held loaded (`staff_key_door` ticket) so the world never saves the door without the record. On
  `ServerStartedEvent` any recorded door is put back (log: "put back N door(s)"), so a crash leaves no passage door.
- **Dome wall** (`dome/DomeWall.java`): walling in an old chunk logs a warning naming the chunk when it clears
  containers or other block entities (debug line for every chunk); the `dome.wall` config comment says builds past the
  wall are cleared. A player brought back from past the wall (or out of it) brings their mount, set down beside them.
  Creative players are no longer bounced or turned back (spectators never were).
- **Config**: every server and client option has a `relicforge.configgui.*` translation key (names under
  Configured/Catalogue). New options: add `.translation(...)` and the lang line.
- **mods.toml**: optional `distanthorizons` dependency (ordering AFTER).
- **Panels** (`panel/Panels.java`, `core/ui/panel/ActionBudget`): 20-action burst, 10 a second per player; a flood is
  dropped. `ActionBudgetTest`.
- **Check in game:** Staff Key out along the slipstream into unexplored land (brief wait, no lag spike) and next to a
  claim; kill the server with a door open, restart, the wooden door is back; ride a horse past the wall with a pearl.

## rf390: the Leviathan brought to the Department Head bar (polish thread B)

- **Logout escape** (`entity/LeviathanEvents`): whoever it holds is let go on logout and server stop, so the boss is
  no longer saved into their player file as a vehicle.
- **Part ids**: its constructor reserves ids for its longest body (`MAX_PARTS`, as Facsimile does); links are clamped to it.
- **The call's scan**: bladders come from the plan's `BLADDERS` things (`AbyssLevel.near`), pockets from a 13-block
  ball, instead of reading a 49-block cube per player.
- **Sounds and tells**: every raw vanilla sound is an `abyss.*` cue in `BossCues` (subtitled, played via
  `Tells.cue`, now public). Two new `BossTellPacket` kinds drawn by `client/backrooms/BossTells`: `BEAM` (the lunge's
  line, target-following) and `CLOSE` (a closing ring: the coil, the impeller). AURA for call/lights out/tear,
  IMPACT on bites, crushes, tears and the call. Its lunge now closes to 26 blocks (inside the 36-block fog) before
  the tell starts.
- **Own call and music** (`tools/gen_leviathan_sounds.py`): `leviathan.call` (two variants) and `music.abyss`
  (`abyss_reservoir`, `abyss_sounding`); the Abyss biome no longer borrows the Pool Rooms' music.
- **Reset after a wipe**: effects and fire cleared, every lamp/wall/pocket it lent given back now (tracked in
  `lentHere`, saved), lights/tear/valve flags cleared; the same give-back runs on its death.
- **Reward**: the top share's relic is Fabled from a lair kill (`TOP_RELIC`); a Requisition rematch stays Rare.
- **Config**: `abyss.enabled` (server). Off: drains don't pull, drowning doesn't noclip into it, Sunken drags go to
  Level 0; `/relicforge backrooms go abyss` still works.
- Tests: `LeviathanCuesTest`. **Check in game:** subtitles on, fight it: tells show on Particles Minimal, the lunge
  line is visible before it comes; log out while swallowed and back in (no second boss); wipe, wait 10 s, lamps back.

## rf391: Runeworks hardening (polish thread D: audit items 3, 6, 10, 20, 21, 22, 31)

From `polish/state-of-the-mod-2026-10-16.md`. Not playtested.
- **Anchors capped (3):** per carver across every level, by the awl the keystone was cut with (`Works.ANCHORS`: none
  below Rare, 1 Rare/Epic, 2 Mythic) under the new server config `runeworksLimits.maxAnchorsPerPlayer` (default 2).
  Checked when carving, scraping and laying a Rubbing (`message.relicforge.rune.too_many_anchors`) and every cycle
  (`WorksRuntime.anchors`: oldest carved run first, the rest idle as `status.anchor_cap` and let their chunks go).
  `anchorManaPerSecond` default 3 to 6. `ANCHORED` now holds each Anchor's owner (`Held`).
- **Cheaper cycle (6):** `WorksRuntime.cycle` skips chunks out of ticking range before listing their faces, as rf357 did.
- **Bore and Reaper (10):** `InscriptionService.lose` after every block they take (focus and buffers drop).
- **Ports over the cap (20):** `Inscription.order` (carving order, kept by `InscriptionData`, saved as `Order`/`LastOrder`);
  the newest ports idle first. Ports now show what they did on their Works page (`Inscription.portStatus`: moving, idle,
  gated, spare, loose) and a module's page says how many ports wait (`note.spare_ports`). The ore plan's text now says the
  Wash Basin and Cauldron there are Tempered.
- **Etcher loop (21):** `WorksGear.tooDear`: a piece whose next price no longer fits the buffer counts as a hit for
  Appraise and Cull, so it leaves the loop; the Etcher shows `status.too_dear`.
- **Loss (22):** a transit its Intake won't take goes back to its Outflow's module or container, else waits at the Intake
  while it's carved; only then drops. A broken module's fluid pours into its hollow as source blocks (water, lava, any
  fluid with a block), molten metal drops as ingots and nuggets; brews are still lost. Kilns let named, levelled, fed or
  etched relics by (`WorksGear.kept`) unless a Filter Intake on the Kiln has a relic framed. Gathers skip player death
  drops (tagged `relicforge_death_drop` on `LivingDropsEvent`).
- **Rough edges (31):** awl ghost outline round unformed keystones (`client/rune/ClientWorksGhosts`, from
  `ShapeModels.ghost`, turned to the carved side; `ShapeModels.ghostProblems` keeps every turn formable). Split ratios
  (`WorksPanel.RATIO`, 1:1 to 1:4 on a Split Outflow's page; `WorksRules.ratioShares/ratioAmounts`). Yield cuts (Millstone,
  Crushing Wheel, ancient debris, sifted nuggets) were made then rolled back the same day: Jams wants rich yields as the
  incentive to use Runeworks, and Mana is what limits a factory (so cobble-to-ore lines are fine). Etcher
  Transplant was left out: Jams chose R4 A (no Transplant). Tests: `WorksHardeningTest`.

## rf392: stability and Abyss upkeep (polish thread A, state-of-the-mod items 7, 19, 23, 30, Abyss vent packets of 32)
- **Abyss loop** (`backrooms/AbyssEvents.wrapAll`): every 4 ticks (`WRAP_EVERY`), only the two bands past the fold lines
  (y < `AbyssLevel.LOW`, y >= `HIGH`) around each player out to the simulation distance are searched, instead of
  `getAllEntities()` every tick. The move is straight up/down the same column; unloaded targets are skipped anyway.
- **Vent bubbles** (`ventBubbles`): every 4 ticks, 2 particle packets a vent (a gaussian spread up the column, a boil at
  the mouth), was 6 packets every 2 ticks.
- **Full air on any Abyss arrival** (`BackroomsEvents.onChangedDimension`): a Facsimile's drag-on-kill no longer lands
  you at 30% HP with no air.
- **Cleanup**: Riser rides forgotten on logout; rides, band-mirror queue and `MobVoice.LATER` cleared on `ServerStoppedEvent`.
- **Biome names**: `biome.relicforge.*` for all 11 biomes (Minimap bearings line, F3, Jade/Xaero). `backrooms` is "The Lobby",
  `pocket` is "Folded Space".
- Core tests 1274/1274. **Check in game:** items/mobs sinking past the Abyss's bottom still come out at the top;
  vent columns still read as columns; get dragged into the Abyss and you have a full air bar.

## rf394: Emblems, steps 1-2: purposes and seats (Jams 2026-10-16: "emblems are a combination of synergistic relics that share a similar purpose into a single unit that takes up only one spatial core slot"; answers 1-5A, 6B changed, 7A changed, 8-9A; design /mnt/project-files/emblems/emblems-design.md)
- **Purposes** (`core.emblem.PurposeTable`, data `relicforge/purpose/<id>.json`: order, colour, tags, resonance): assault,
  dominion, bulwark, passage, insight, host. A relic scores each by its parts' tags and ids (payload/boon 2, delivery/form 1)
  and serves its best one, and its second if that scores half as well (`purposesOf`). Relic tooltips show "Purpose: ...".
  Loaded with the axis data on both sides (`RelicContent.purposes()`); ExportShippedData leaves the folder alone.
- **Rules** (`core.emblem.EmblemRules`): 2-6 members all serving the purpose (`refusal`), grade D-S sets resonance per member
  (1/2/3/3.5/4%), resonance = per member x (members - 1), applied as RuleBook multipliers scoped to the members' `relic:<seed>`
  tags (`book`). Reactive members share one reactive cooldown (`reactiveSiblings`, used by ReactiveService).
- **Seats** (`core.emblem.Seats`): 10 slots x 6 = 60 fixed seats; a plain relic in slot s is seat s*6, an emblem's members
  s*6..s*6+5. `SpatialCore` keeps genomes, profiles, cooldowns, toggles, the channel, the selection, reactive/secondary
  cooldowns and a `long` mute mask per seat; `getSlot/setSlot/firstEmpty` stay per slot. New: `seatStack`, `seatOf(slot)`
  (an emblem's last-picked member, saved as `LastMember`), `isEmblem`, `emblem`, `timeLocked`, `seats()`, `neighbour(seat, dir,
  wrap)` (Conduit, Bargain seals; same neighbours as before in a core without emblems), `reactiveSiblings`, `fitsSlot`.
  Saves carry `SeatFormat` 1; older saves move cooldowns, selection and mutes onto each slot's first seat.
  The emblem book joins stat + artifact + tenet books. Every `SpatialCore.SLOTS` loop over relics now runs over `SEATS`.
- **Time-locked:** legacy tallies skip emblem members; nothing else writes a core relic's level. What a member's rite keeps on
  the item (ossuary remains, panel state) is written back into the emblem by `markAllDirty`/`save` (`keepMemberState`).
  Bond solitude still counts the ten slots less every other relic held, so binding can't game it.
- **Item** `relicforge:emblem` (`EmblemItem`, `EmblemNbt`: Purpose, Grade, PerMember, Members as saved stacks); flat
  placeholder texture until step 3's model. Right-click binds it to a free slot; the K screen takes it in core slots,
  shift-click sends it there (never to the altar/pyre).
- **Network:** PROTOCOL 73. CoreStatePacket per seat (60 cooldowns, long masks); SelectSlotPacket(seat, whole) where whole
  picks the slot's last-used member. Client `ClientCoreState` mirrors seats (`slotStack`, `seatOf`, `select`, `slotActive`)
  and adds the emblem book to shown numbers.
- **Interim radial menu:** an emblem wedge shows the emblem and picks its last-used member; the fan (step 4) isn't built.
- **Test command:** `/relicforge emblem <purpose> [grade]` binds up to six plain core relics serving it into an emblem
  (stand-in for the Concord, step 3); `/relicforge emblem purposes` lists each core relic's purposes.
- Tests: `EmblemTest` (shipped purposes load; boons map; <10% of 3000 rolled relics unaligned, every purpose >1%;
  refusals; resonance math and seed scoping; seat math).
- **Check in game:** old world loads with selection/cooldowns/mutes intact; bind an emblem with the command, cast its
  first member, mute a passive member from the radial menu; a reactive emblem fires once per hit; relog keeps the emblem;
  a necromancy relic in an emblem still fills its ossuary.

## rf395: rune visuals drawn in their own frame under shader packs (Jams 2026-10-16: carved runes drift off their block now and then with shaders)
- Read from Oculus 1.8.0 (Jams's jar): while the level renders under a pack, `renderBuffers().bufferSource()` is Oculus's
  FullyBufferedMultiBufferSource. Its `endBatch(type)` does nothing; it flushes once, as the translucent pass starts, and
  `endLevelRendering` does not flush. So geometry put there after that point (AFTER_TRANSLUCENT_BLOCKS, AFTER_PARTICLES)
  sat until the next frame's flush and was drawn with that frame's camera, lagging a frame as you turn: ClientWorksShow's
  beams and rings, ClientWorksGhosts, Rubble's carving chips. Earlier-stage rune draws waited on whichever flush came
  next (ClientWorks' full `endBatch()` or Oculus's).
- `ShaderPacks.levelBuffers()`: under a pack, a buffer source of our own whose `endBatch(type)` draws there and then;
  without a pack, the shared one as before. Every rune renderer (ClientInscriptions, ClientTurrets, ClientWorks,
  ClientWorksFrames, ClientWorksGhosts, ClientWorksOverlay, ClientWorksShow, ClientFlights) and Rubble use it. Each
  must end every render type it used before returning, or that batch waits a frame.
- The rest of the mod's level-stage VFX (vfx/, form/, blight/, backrooms/ draw into the shared source) have the same
  frame lag under a pack when they draw after the translucent pass; not changed here. Not playtested.

## rf396: progression leaks (polish thread C, state-of-the-mod 2026-10-16 items 4, 5, 9, 12-15)

- Warden shards (4): shard offers keep a per-player stock across every Warden (`village/WardenTrades`, under the
  player's persisted data, key = what the offer sells and costs). Each offer's max uses is what one player may buy of it
  in `SHARD_DAYS` (3 game days); vanilla restocks no longer refill it. Uses are set to the player's stock as the shop
  opens (`stockShards`, every way in runs through `onInteract`) and `TradeWithVillagerEvent` counts each purchase.
  New Wardens: Common x2 8 uses, Uncommon 6, Rare 1 now costs 20 emeralds + 4 Ichor (4 uses), Expert Rare x2 3 uses.
  Old Wardens keep their saved offers (incl. the emerald-only Rare) but the per-player stock still caps them.
  Note: the shop never ran `updateSpecialPrices` (we open the screen directly), so cure/Hero discounts never applied.
- Skipped forgings and brews (5) pay no XP (`WorkshopService.finish`, `LabService.finish`); the skip button reads "Skip (no XP)".
- Worldgen spawns (9): `ChunkRelicBudget.share` gives 1 and `spend` does nothing off the server thread.
- Mob levels (12): `MobScaling.meets(levels, distances)` averages nearby players' levels by 1/d^2 (d at least 8), so the
  nearest player sets the level; replaces the Hive blend in `MobLevels.measure`.
- Drop rarity (13): `RelicDropModifier` and bearer loadouts read `MobLevels.baseMaxHealth` (max health without the
  scaling modifier).
- Chunk budget (14): `ChunkRelicBudget.killShare` (the share as the kill's first roll read it, cached on the dying
  entity) and `spendKill` (the kill costs its dearest drop, later charges pay only the difference). Relic/shard/artifact
  modifiers, worn armour drops and bearer kills all use them; the bearer's home-chunk charge stays separate.
- Fabled leaks (15): chest loot `climb_max_rank` (2 = dungeon in default.json): a dimension's climb stops there, a rule's
  own treasure tier stays. Shards stop at Rare everywhere (`DropTable.shardRank`: chests, shattered works, Usurp).
  Guide `welcome.ranks` text is thread E's.
- Small ones: Tempering and the Essence quench take the lowest-ranked shards first (`takeLowestShards`); a cast that
  costs more than the whole pool says "Needs 24 Mana, your max is 20" (`CastingService.tooDear`, `message.relicforge.not_enough.max`).
- Tests: MobScalingTest.theNearestPlayerSetsTheLevel, DropAndSacrificeTest.shardsStopAtRare, ChestLootTest climb/shard checks.

## rf397: Sub-space Pocket (Jams 2026-10-16: "a relic forge item specific backpack that holds relics, relic shards, artifacts, relic forge materials", shards not stacking across affinities; design and answers P1-P13 in /mnt/project-files/subspace-storage/subspace-pocket-design.md)
- Core (pure Java, PocketTest): `core/pocket/PocketPiles` (piles with uncapped counts, room counted in items 1,000 /
  2,500 / 5,000, Kept flags, `autoPick` lowest rank then biggest unkept, `takeAll` all-or-nothing), `PocketFacets` +
  `PocketQuery` (the search: chips plus typed `@` affinity/element, `#` payload/motif/modifier/role/delivery/form,
  `+` affix/set/material, `rare+`, `fabled`, `lv5+`, `kept`/`!kept`, plain words match the name or any part).
- Game side `pocket/`: `Pocket` capability on every player (copied on Clone, so it survives death), `PocketKey` (exact
  item + tags), `Drawer` (six tabs; `of(stack)` sorts), `Pocketable` (relicforge items that aren't blocks, eggs,
  conjured or workpieces; tags `relicforge:pocketable` adds, `relicforge:pocket_refused` refuses; Annex haul refused),
  `PocketEvents` (auto-stow at pickup, LOWEST priority, shards + materials on by default, toast),
  `PocketSeamItem` (pocket_seam / resonant_pocket_seam, crafted, raise the tier one step).
- Spending (`PocketSpend`, P7 B / P10 B): nothing leaves the Pocket unless the player chose it. Anvil upgrades short on
  shards open the pile picker (`PickerOpenPacket` -> `client/pocket/PickerScreen`) and stop; "Remember for this station"
  lets that station auto-pick next time (says what it took). Flux and the Essence quench only reach in when remembered
  (`coverQuietly`). The Hearth's tab opens the picker into its inputs; the shard ledger's Fuse picks exactly 10 of a rank
  and calls `RelicShardItem.fuse`. Pending requests are checked on confirm.
- Screen `client/pocket/PocketScreen` (`PocketMenu`, only the 36 inventory slots are real; contents synced by
  `PocketContentsPacket`): rift (carousel + card, Take/Equip/padlock) for relics, emblems, artifacts; cabinet grid toggle
  whose hovered cell glides the rift; parchment ledger for the rest (sort columns, take 1/10/64). Key I (`ModKeys.POCKET`),
  tab on the inventory and Core screens (`PocketTab`). Right-click a drawer tab toggles its auto-stow; "..." holds options.
- `/relicforge pocket list|clear|fill|tier <0-2>`; guide chapter "pocket" (`PocketDemo`); seam models from
  tools/gen_pocket_seam.py. Network PROTOCOL 74. Not playtested.

## rf398: Research and Titles (Jams 2026-10-16: research achievements "randomized and reactive", a level budget paying loot bags by difficulty; titles as odd lasting passives; all tied to the Ledger. Design and answers R1-R10, all A, in /mnt/project-files/research-titles/research-titles-design.md)
- Core (pure Java, ResearchTest): `core/research/` — `Deed` (verb, subject, base, levels, `Qualifier`s, tags, party,
  legitimacy) scored by `Notability` (threat 2^(gap/10), heaviest qualifier full + the rest by square root, `Novelty`
  halving per repeat, x1.5 on a line of `Inquiry`) into `Grade` NOTE..LEGEND; `Fund` 20 + 4 x level, a third back per
  day, owes the rest (`Dossier.payOwed`); `ResearchBag` (R5A: Fabled relics only at Breakthrough 15% / Legend, artifacts
  capped Rare, Mythic never); `TitleTheme` data (`data/relicforge/relicforge/title/*.json`, written by
  `tools/gen_titles.py`, 26 themes), `TitleRoller`, `TitleProfile` (a title as an artifact CHARM piece), `Conduct`,
  `Oddity`; `Dossier` per player; `ResearchPage` for the Ledger.
- Game side `research/`: `ResearchEvents` (SLAY with fight log, STREAK, FALL, SURVIVE, ESCAPE/DESCEND, WANDER),
  `Milestones` (contracts, Breaches), `Research` (observe, owed pay-outs, cheat grace 60 s, creative never counts),
  `ResearchSatchelItem` + `ResearchSlipItem` (slip filed at board/Warden for Renown), `TitleLoadout` (worn titles join
  `ArtifactLoadout` as "title0".."title2"), `TitleNames` (name, chat, tab list), `TitleOddities` (attitudes,
  trade prices, traces, habits, Hunted reach), `ResearchCommands`.
- Ledger: Research and Titles tabs (`LedgerView` now 440 wide; WEAR action; preview: tools/ledger_preview/render.sh writes
  research.png, titles.png, firsts.png). Client: `client/research/ClientResearch` (translates the pages), `ResearchToast`,
  client setting `showTitles`. Server config `research.research`. Models: tools/gen_research_items.py. Lang:
  tools/research_lang.py (run after gen_titles.py, which rewrites the quirk lines).
- Test: `/relicforge research` (dossier), `research deed <grade>` (your real circumstances as qualifiers; counts in
  creative), `research fund fill|empty`, `research title <theme> [rank]`, `research reset`.
- Not playtested. Numbers to watch: Grade thresholds, the fund refill, qualifier weights.

## rf400: Emblems, step 3: the Concord, the blank and Attunement (Jams 2026-10-16: answers 10-15 all A; design /mnt/project-files/emblems/emblems-design.md)
- **Concord** (`ModuleKind.CONCORD`, rune `concord` "aqwwqa", awl tier 1): a plinth frame block carved on top, ringed by 3 to 6 frame pillars two blocks out on its sides or corners, standing from the plinth's level (`Shapes.concord`, `Shapes.concordPillars`, up to 5 tall counts). Tier caps pillars: Crude 3, Tempered 4, Resonant 6 (`concord_tier` problem otherwise). Pure rules in `core/emblem/Concord` (purpose = the one most framed relics serve; seats EMPTY/READY/SHORT/OFF_PURPOSE/NOT_RELIC/DUPLICATE; problems blank/few/purpose/pillar/many/mana). A pillar must be at least as tall as its relic's rank (Common 1 .. Mythic 5). Mana 200 per rank step per relic (`WorksRules.CONCORD_MANA_PER_STEP`; keystone cap 6000), fed by conduit like any spender.
- **In the world** (`rune/Concords`): the blank in an item frame on the plinth, a relic in an item frame on each pillar's top block (any face). Each works cycle sets the slate status (`works.relicforge.status.concord_*`) and sends red dust over pillars that stop the bind (end rods over ready ones). Right-click the plinth with an empty main hand to start; sneak for practice (nothing spent, made-up rings when nothing is framed).
- **Blank** (`EmblemBlankItem`, `emblem_blank`, NBT `Metal`): cast in a Mould from 576 mB (4 ingots) of molten metal with a relic, blank or emblem framed as the pattern (`WorksRules.BLANK_MB`). The metal only sets the look (`EmblemNbt.metal/metalColour`, also saved on the emblem as `Emblem.Metal`). Creative tab has gold/iron/copper/netherite blanks.
- **Attunement** (`core/emblem/AttunementGame`, `client/workshop/AttunementScreen`): rings round the blank, one per relic, speed by rank; click or Space as a notch passes the top; 3 strikes bind a ring; bound rings slip unless struck again as they pass; a miss jars bound rings; each ring takes one strike a pass. Bound all at once = made. Windows widen 15% per Concord tier and with the client's forgeWindow aid (1-2x, sent and clamped), and 12% per singing element pair (less per clashing). Server replays the strike ticks (`AttunementResultPacket`), grade = StageReport bands S..D = `EmblemRules.Grade` (resonance per member). Skip (accessibility) = grade C. Results card + personal best key `attunement`.
- **Outcomes** (Q14/Q15): made = members leave their frames as they are (time-locked) and the emblem appears in the plinth's frame; failed or closed early = blank and Mana spent, relics stay; the works changing mid-bind calls it off with nothing spent. Emblems never break apart.
- **Models**: `tools/gen_emblem_models.py` writes 3D `emblem` / `emblem_blank` models (artifact metal/trim/gem textures); tints in `RelicItemColors` (0 metal, 1 purpose, 2-7 member rank colours). Old flat emblem.png removed.
- **K screen**: hovering an emblem in the ring opens a view-only tray of its members beside the window (left side), tooltips on hover; clicks there do nothing.
- Guide: Concord on the fifth shapes page (ShapeModels.FIFTH, Tempered 4-pillar layout). PROTOCOL 76 (AttunementOpenPacket, AttunementResultPacket). Tests: `ConcordTest`.
- Next: step 4 radial fan + "Next in emblem" key + Stack HUD sibling row; step 5 polish (guide chapter, advancements, previews). `/relicforge emblem <purpose>` test bind still there.

## rf401: Grand Runeworks step 1, the grand core and the Gatehouse (Jams 2026-10-16: build all twelve in the design's order; guide pages only once a player has built half of the ordinary Runeworks; Fabled awl, Mythic for Lodestar/Kernel Reactor/Breach Engine; no per-player cap unless the server sets one. Design in /mnt/project-files/automation/grand-runeworks-design.md)
- Core: `ModuleKind.grand()`/`grandRank` (GATEHOUSE rank 3 = Fabled awl), `ModuleKind.ordinary()`; `GrandRules` (keystone
  cap, wake charge, min frame tier, core relic rarity, Gatehouse costs: open 400, hold 2 + 1 per 1000 blocks x3 across
  dimensions, 10 per creature, 1 per stack/bucket, links 1/1/3 by tier); `Shapes.gatehouse` (upright frame keyed on the
  lintel, 3x4 to 9x9 rectangular opening; `gateRing` = lintel tops + post outsides for conduits); `GateMouth` (walk-through
  mapping, turned and squeezed into the twin).
- Game side: `GrandWorks` (enabled/tier/core/wake checks each cycle), `Gatehouses` (pair by rubbing one keystone and using
  the rubbing on another; opens onto its twin with a forced chunk ticket, carries owner/allies, projectiles, items and fluid
  both ways, relays Mana when only one side pays; FRAME_PORTAL vfx), `WorksBuilt` (per-player formed kinds; awards the
  code advancement `grand_works` at half of the ordinary kinds, which unlocks the guide's Grand Works section).
- Config: `runeworksLimits.maxGrandWorksPerPlayer` (0 = no cap), `grandWorks.gatehouses`.
- Next: step 2, Lodestar Gate + Bearings (may open into the Backrooms, never Holds or the Annex), then the Scrying Orrery.
- Not playtested.

## rf399: no stall the first time the Ledger opens (Jams 2026-10-16: "opening the ledger for the first time on a world restart causes a massive lag spike")
- Cause: opening the book ran `LedgerErrands.looked`, a `findNearestMapStructure` (a /locate, loading and even generating chunks) for each of the 10 Delve structures, all at once on the server thread. What it found was kept only in a static map, so every restart (and every new day per 512-block cell) paid it again on the first open.
- Now `blight/DelveSites` (saved data `relicforge_delve_sites`) holds the found sites with the world, and an open only queues a search; `LedgerErrands.onServerTick` looks for one structure per tick and marks the board stale when a cell is done, so Delves show on the next open. Structures the dimension never places are skipped for free. The static map also leaked between singleplayer worlds; it's gone.
- Not playtested.

## rf402: Titles get marks, more themes and deeds (Jams 2026-10-16: "an even larger suite of potential deeds and titles", three quirks per theme with one picked at random, "multiplicative % scalars on specific damage types, armor, health, attributes", titles felt underwhelming at high ranks)
- Marks (`core/research/TitleMark`, game side `research/TitleMarks`): title-only multipliers in a theme's `"marks"`.
  `dealt` (a damage kind or damage type id, or "vs:<creature tag>"), `taken` ("from:<tag>"; floored at 25% of the
  hit), `attribute` (transient MULTIPLY_TOTAL; only attributes with real values, see MARKABLE in gen_titles.py: no luck).
  Rolls scale by rank x1 / x1.6 / x2.5 / x3.6 (Uncommon..Mythic); count 1/1/2/3, a First +1; a fixed shuffle per title
  key so growing keeps the old marks. They sleep with the boon. Shown on the Titles page under the boon.
- 45 themes (19 new: storm, rider, shadow, wither, frost, blind, executioner, tamer, cheat_death, raid, piglin,
  alchemist, smith, builder, hunter, mimic, sea, explorer, eccentric), each 3 quirks and 3-4 marks.
- New quirk kinds (`Oddity`): EFFECT (kept topped up, with a when: day/falling/rain/water/dark/sneak/...), FIND (an item
  now and then), XP (orb share). New deeds: TAME, CHEAT_DEATH (totem), ACHIEVE: `DeedRule` data in
  `relicforge/deed/*.json` (47 vanilla + Relicforge advancements, written by gen_titles.py with their lang words).
  New qualifiers WITHERED, FREEZING, BLINDED, IN_STORM, ONE_BLOW, MOUNTED, UNSEEN; new creature tags illager, aquatic,
  facsimile, piglin, ender.
- Not playtested. Numbers to watch: Mythic marks (up to ~50% one kind of damage, near immunity to one narrow kind).

## rf403: Grand Runeworks step 2, the Lodestar Gate and Bearings (Jams G2A: any fixed place; G3: tears may open into the Backrooms, never Holds or the Annex)
- Core: `ModuleKind.LODESTAR` (Mythic awl, Resonant frame); `Shapes.lodestar` = a Gatehouse frame (opening 5x6+) plus the
  Lodestar: a core frame block `LODE_RISE` (6) above the keystone and three rings of frame blocks round it
  (`Shapes.lodestarRings`, radii 3 in the frame's plane, 4 square to it, 5 flat; `Shapes.ring`); tier is the frame's.
  `GrandRules` LODE_* (wake 20,000; open 2,000 + 1 per 8 blocks, x4 across; hold 20/s, x2 across; 40 a crossing; two
  Cisterns; 4 Lattice Ingots + Mythic shard; ice a minute, 250 mB stilled brew a minute in 25 mB sips; 8 bearings).
- Game side: `Lodestars` (run/idle, core check = item frames on the core block: Lattice Ingot on each side, Mythic shard
  underneath; feeds via Intakes, only ice taken, `WorksRuntime.takes`; landing via `Slipstream.land` checked with
  `Casters.mayEdit` as the carver, who must be online to open; tear = a 1x2 `GateMouth` at the landing's door spot),
  reusing `Gatehouses.Open` (`tear`, `crossing`; arrivals at a tear always come out of its front). `Bearings` (closed in
  the Annex, the pocket and on Hold floors via `Holds.within`), `BearingItem` (`bearing`, recipe paper + compass +
  amethyst shard -> 4; use = here, sneak = waymark stake; use on a Lodestar keystone = the gate keeps it).
  `WorksRuntime.Cycle.cisterns` counts formed Cisterns on each grand keystone's network.
- Config `grandWorks.lodestarGates`. Guide: Lodestar on its own Grand Works shapes page (`ShapeModels.GRAND_SECOND`).
- Not built from the design: Return Bearings, the rings turning, scrying fixes (come with the Orrery, step 3).
- Not playtested.

## rf404: Grand Runeworks step 3, the Scrying Orrery (design 2.3; Jams G1A)
- Core: `ModuleKind.ORRERY` (Fabled awl, Tempered frame); `Shapes.orrery` = keystone carved on top of a frame plinth
  with a whole floor ring (`Shapes.ring`, radius 4 to 7, 9 to 15 across; size = radius) round it; `Shapes.orreryDome`
  is the half shell of glass the game checks (`SCRY_DOME` 90%). `GrandRules` SCRY_* (wake 5,000; 10 Mana/s + 1 per 500
  blocks out; fix 500, sense 50; reach 2,000 at r4 up to 5,000 at r7; lenses at least 2, one breaks per 10 min).
- Game side `Orreries`: lenses = item frames on ring blocks holding glass panes or ice; core = Lattice Ingot framed on
  the plinth. The Works page's Scry button (owner standing on the plinth): a Doppelganger husk lies there, the player
  goes SPECTATOR within reach (clamped each tick; same dimension), Mana a second from the keystone. G (OpenPanelPacket)
  reopens the page anywhere: Fix (writes a carried blank Bearing at the sight) and Sense (`Survey.scry`, a sand table with
  veins, caches, creatures and Hive hearts as new `PinKind.BLIGHT`). Ends on a husk hit (damage passes on), logout,
  stop, dimension change, Mana out, the work failing; a persistent tag `relicforge.scrying` restores mode and place on login.
- The sight only looks: no casting (spectators can't press), no use/strike/containers, no riding others' cameras, no
  passing into walls (snapped back to its last open spot) or jumping (spectator teleports), the plinth chunk force-loaded.
- Config `grandWorks.orreries`. Guide: own Grand Works shapes page (`ShapeModels.GRAND_THIRD`, glass char `o`).
- Not built: map marking, ley-line sensing (comes with step 4), one ore kind per lens.
- Not playtested.

## rf405: Grand Runeworks step 4a, ley lines and the Ley Wellspring (design 2.4; Jams G5A)
- Ley lines (`core.rune.works.Ley`, pure, no blocks): two families of lines where smooth value noise crosses zero
  (WAVE 420, the second family turned 120 degrees), salted by world seed and dimension id. `Ley.at` gives the distance
  to the nearest line, its family, strength 0.3 to 1.0 (slow noise), convergence 1 to 2 (the other family within 32)
  and the way to it. `Ley.flow` = strength x convergence x sqrt(area)/10 x tuning x rhythm, capped at 20 Mana/s (G5A);
  `Ley.rhythm` 1.5x at dawn/dusk, 0.5x noon/midnight, times 1.5x full moon to 0.5x new; `Ley.enclosed` floods a loop's
  columns from outside (0 unless it closes round the tap, max 128 across); `Ley.tuning`/`steams` +10% per synergising
  neighbour pair, +25% per clashing one (4 to 8 pillars).
- `ModuleKind.WELLSPRING` (Fabled awl, Resonant frame, wake 10,000, cap 15,000): `Shapes.wellspring` = keystone carved
  on the inside of a shaft wall at the top; shaft open (air or water) 3 to 5 each way, frame walls from the key row
  down, whole frame floor 16 to 64 below (size = depth); `Shapes.wellTap` its middle column.
- Game side `Wellsprings`: core = Lattice Ingot framed inside the shaft. The tap must be within 4 of a line. Its loop
  is the best-closing of the conduit networks touching the shaft (`Cycle.nets`, recorded in `mana()`; unloaded parts
  break it, so big loops want an Anchor), re-surveyed every 10 cycles. Pillars = item frames holding relics on blocks
  in the loop's columns, ordered by angle round the tap, first element each. Flow goes into the keystone; awake it's a
  MAKER with no reserve (asleep a SPENDER so it can wake), so a separate short network to Cisterns banks it without the
  loop's conduit loss. Same-family Wellsprings within 512 split the flow. Steaming 3 days cracks one relic of each
  clashing pair off its frame (`ley_steam` setting).
- Dowsing: sneaking with an awl shows the nearest line's distance, compass way and strength each second (action bar).
  Orrery Sense adds `PinKind.LEY` pins along lines. Config `grandWorks.wellsprings`. Guide `GRAND_FOURTH` page.
- Not built: a Ley focus for dowsing (any awl does), Stormspire strikes along lines (comes with the Stormspire).
- Not playtested.

## rf406: Grand Runeworks step 4b, the Kernel Reactor (design 2.5; Jams G6A, G11A Mythic awl)
- `ModuleKind.REACTOR` (Mythic awl, Resonant frame, wake 15,000, cap 20,000, takes items: ice only via `takes()`).
  `Shapes.reactor` = cube shell round an empty inside 3 or 5 each way with one frame pedestal mid-floor, keystone
  carved outside the middle of a side or the top; `reactorFaces` (four sides + top), `reactorPedestal`, `reactorMiddle`.
- Game side `Reactors`: runs while a Hegemon Kernel is framed (facing up) on the pedestal and a conduit is carved on
  each of the other side/top middles (never underneath). 25 Mana/s (40 from pressure 70); pressure +1 a second, stored x10 in the
  `pressure` setting. One ice item a second comes off while pressure >= 5 (`GrandRules.reactorPick`: plain 5, packed
  45, blue 405; the biggest that fits). Seams spark with pressure, heartbeat alarm past 70. At 100 it breaches: 4
  random shell blocks break (dropping), a Hive roots 16-32 blocks off (`Hives.rootNear`, respects NATURAL and
  `site()`), unblighted mobs within 32 are infected (only where `Hives.mayRoot` and NATURAL is on), nearby players told. Kernel never lost;
  taking it off stops the rise (ice still cools). Awake it's a MAKER like the Wellspring.
- Departures from the design: there is no Blight "hush" item or fluid, no Salvaged blocks and no chilled water in the
  mod, so no hush feed, no corner blocks, and ice is the only coolant (Chillers make it). Four carved conduits stand in
  for "a keystone on each face".
- Config `grandWorks.reactors`. Guide `GRAND_FIFTH` page. Not playtested.

## rf407: Grand Runeworks step 4c, the Stormspire (design 2.6)
- `ModuleKind.SPIRE` (Fabled awl, Tempered frame, wake 5,000, cap 8,000, core a Fabled relic, lightning or wind
  element via `GrandRules.stormElement`). `Shapes.spire` = keystone on a side of the bottom block of a frame column
  24 to 96 tall (size = height).
- Game side `Spires`: needs a lightning rod on top of the column and a carved conduit per 2 blocks on the column.
  Stakes: its conduit networks (`Cycle.nets`, now recorded for SPIRE too) must reach 16+ blocks out in all four
  quarters (`GrandRules.stakeQuarter`). In an Overworld thunderstorm with sky over the rod, a visual-only bolt hits the
  rod every 400-800 ticks (`next_strike` setting, cleared when the storm ends) and banks 300 Mana; unstaked, the rod and
  4 blocks under it break instead (their carvings lost via `InscriptionService.lose`). No strike while any chunk 17
  blocks round it isn't ticking (stakes there can't be seen). Awake it's a MAKER that keeps 4,000 (`SPIRE_DAY`) so its
  buttons can be paid for; the rest goes to Cisterns.
- Page buttons (`WorksPanel.STORM/CLEAR/DAWN/DUSK`, "spire_" widgets -> `Spires.action`): storm 3,000 Mana (5 min
  thunder), clear 1,000 (10 min), dawn/dusk 4,000 (sweeps on to the next one). They go through new
  `SkyWorks.grandWeather/grandTime`: same `relicforgeSkyPowers` rule, Overworld only, and the relic sky cooldowns
  (shared both ways; operators skip them). These calls last (nothing given back) and replace a relic call in progress.
- Not built: supercharging a module beside it after a strike, strikes forking along ley lines, copper in the build.
- Config `grandWorks.stormspires`. Guide `GRAND_SIXTH` page. Not playtested.

## rf408: Grand Runeworks step 5a, the Aegis Ward (design 2.7)
- `ModuleKind.WARD` (rune and id `aegis`, since `ward` is the old trigger rune; Fabled awl, Tempered frame, wake
  5,000, cap 8,000). `Shapes.column` now serves the Stormspire (24+) and the Ward's spire (9+).
- Game side `Wards`: core = a Department Head's badge (`BossKeepsakeItem`) or a Fixtures material (`BossMaterialItem`)
  framed on the keystone block. Page: radius slider 16-64 (step 8, `ward_radius`) and five toggles `ward_hush/seal/
  bulwark/unmask/calm` (whitelisted in `WorksPanel.setting`). Pylons = frame blocks its conduit networks reach at the
  radius (+-2), 3 tall, counted 8 apart; needs radius/8. Upkeep 1 Mana/s per effect per 8 radius from the keystone; when
  it can't pay, or a strain empties it, it falls for 1,200 ticks (`ward_fallen`). Up domes live in a static map
  refreshed each cycle (expire after 2 cycles), with a shimmer of END_ROD particles near players at the dome's edge.
- Effects: Hush cancels NATURAL/PATROL Enemy spawns (FinalizeSpawn). Seal: a Hive's territory exposure skips mobs under
  it (no cost), Blight wounds don't infect there (50 Mana strain each; `BlightBehaviour.onDamage`), and `Hives.site`
  won't root there. The Blight's own spawns, hatchings, crowns and Hold rooms are untouched (deliberate). Bulwark strips blocks inside from a blast
  (HIGH priority, before carvings are lost; 200 strain). Unmask calls new `MimicFacsimile.unmask()` (reveal + camo off).
  Calm cancels lightning bolts with no cause.
- Not built: effects carved on pylon faces (they're page toggles), Calm stopping snow/rain, strain from bosses or
  takeovers reaching the edge, Blight block-taking checks.
- Config `grandWorks.wards`. Guide `GRAND_SEVENTH` page. Not playtested.

## rf409: Grand Runeworks step 5b, the Quickening Engine (design 2.9; Jams G8A)
- `ModuleKind.QUICKENING` (Fabled awl, Tempered frame, wake 5,000, cap 8,000, core a Fabled relic whose signature rite
  is `hourglass`). `Shapes.clock` = an open 1x1 shaft 12 to 48 tall, frame walls on all four sides the whole way, a
  frame floor and cap; keystone carved on the inside of a wall at the bottom (size = height).
- Game side `Quickening`: page sliders `quick_radius` (8-24, step 4) and `quick_rate` (x2-x8); the rate is capped by
  gears = conduit faces carved on its blocks / 4. Upkeep rate^2 x radius / 8 Mana/s from the keystone. Area = a box
  radius wide, radius/2 high, round the keystone, in a static map refreshed each cycle. Each cycle: extra random
  ticks ((rate-1) seconds' worth at randomTickSpeed, capped 4,096), vanilla furnaces, blast furnaces, smokers and brewing
  stands (by exact type, at most 64 a cycle, in ticking chunks) get (rate-1) x 20 extra `serverTick`s, and `WorksRuntime.run` multiplies an ordinary module's progress rate by
  `Quickening.factor`. One running Engine per carver across all dimensions; where areas overlap the faster (then older id) one owns a block.
- Not built: the swinging pendulum, a time brew raising the cap to x10.
- Config `grandWorks.quickening`. Guide `GRAND_EIGHTH` page. Not playtested.

## rf410: Grand Runeworks step 5c, the Lode Garden (design 2.10)
- `ModuleKind.GARDEN` (Fabled awl, Resonant frame, wake 5,000, cap 10,000, takes fluids: only an earth-element brew).
  `Shapes.garden` = a cube vault of frame blocks round an inside 3 to 9 each way (flooded from behind the keystone,
  any solid/air/water inside); keystone carved on the outside of a wall (size = inside width).
- Game side `Gardens`: the core is a Leviathan baleen or jaw framed on the keystone block (no Sump drop exists, so these
  are the Abyss material); a second frame there holds the seed: vanilla raw ore, gem, netherite scrap/ancient debris or
  any vanilla ore block, or a modded item tagged `forge:raw_materials/x` / `forge:gems/x` with blocks in `forge:ores/x`.
  Growth = stone blocks left inside x 1/2,000 a second (half unfed), banked in setting `growth`; each ore turns a random
  inside block into the seed's ore by host (stone-ore-replaceables, deepslate-ore-replaceables, netherrack; quartz and
  debris grow in all three, gold in netherrack as nether gold ore), costs `GrandRules.gardenCost` Mana (coal 10 ...
  debris 2,000, modded 100 flat, not by tier) and sips 50 mB of the brew. Full or starved keeps at most one ore banked.
- Not built: modded cost by tier, growing into air (players refill with stone).
- Config `grandWorks.lodeGardens`. Guide `GRAND_NINTH` page. Not playtested.

## rf411: Emblems, step 4: the radial fan, the Next-in-emblem key and the HUD row (design /mnt/project-files/emblems/emblems-design.md, Jams 7A as changed)
- **Fan** (`core/ui/EmblemFan`, pure): resting 80 ms on an emblem's wedge in the radial menu opens its members as a ring of their own; the main wheel shrinks to 72% and slides away from the emblem's side, the fan moves a quarter of the way the other way (both shrink to 60% on short screens until they fit). The fan is turned so the last-used member faces the way the pointer came in, so release on the spot picks it (hub = last used until the pointer moves 4 px). Number keys 1-n pick members; pointing back at another wedge on the shrunken wheel closes the fan. Right-click a reactive/passive member switches it; Shift + right-click the hub (or an emblem wedge on the wheel) unequips the whole emblem. `SelectSlotPacket(seat, false)` picks one member. Emblem wedges carry member pips. `RadialArt` gained a ring turn (6° steps, in the cache key).
- **Readout**: with a fan open the plaque goes under/over/beside the fan or in a screen corner, clear of both rings (`EmblemFan.spot`); failing that, wrapped narrow (`sideRoom`), then narrow without the key hints. New line "Assault Emblem · relic 2 of 4 · +9% resonance".
- **Key**: `NEXT_IN_EMBLEM` ("Next in emblem", default **H** since V is Cast) cycles the picked emblem's member (`ClientInput.nextInEmblem`).
- **HUD**: `CoreHudOverlay.siblings` draws a column of member pips (rank colours, picked one lit) left of the relic slot, and flashes the member's name and "n/k" for 1.6 s when one is picked (`flashPicked`).
- Previews: `tools/ui_preview/FanPreview.java` renders the fan offline (`W H slot members last hovered out.png`; build like the guide preview). Tests: `EmblemFanTest`. No new packets (PROTOCOL stays 76). Not playtested.
- Next: step 5 polish (guide chapter, advancements, previews).

## rf412: Grand Runeworks step 6a, the Demesne (design 2.8; Jams G4A, G10A)
- `ModuleKind.DEMESNE` = the Deed Hall (Fabled awl, Resonant frame, wake 10,000 = the first chunk, cap 20,000). Its
  shape is the Gatehouse doorway (`Shapes.gatehouse` with kind DEMESNE). Core: a Lattice Ingot framed on the keystone
  block. Not built: the Reliquary ring of 4 pillars (the land comes from the keystone's focus relic instead).
- Own dimension `relicforge:demesne` (flat, no layers, biome `demesne_mist`; type with skylight, overworld sky, beds
  work). `core/rune/works/Estates`: one square of 32 chunks per player (rows of 64), the estate grows from its middle
  chunk in a square spiral up to 81 (9x9); `Land` = meadow/forest(verdant)/tundra(ice)/basalt(fire)/shallows(water)/
  hills(earth), each its own biome `demesne_<id>` with no spawns; heights from seeded value noise.
- `rune/DemesneData` (Overworld saved data `relicforge_demesnes`): per owner index, seed, land, chunks paid, chunks
  built, clearing, fund, pending regrow, time, weather.
- `rune/Demesnes`: while the estate has chunks to pay for (page slider `demesne_size`, 1-81) or a regrow waiting, all
  the Hall's charge goes into the estate's fund; chunk k costs 1,000 x k. Land is written on the server tick, 32
  columns a tick, one chunk at a time across all estates (a regrowing one first) (setBlock flags 2|16), then trees/plants via vanilla
  configured features, then the chunk's biome (`fillBiomesFromNoise` + `ClientboundChunksBiomesPacket`).
  Regrow (page button, press twice within 10 s) costs 20,000, remakes the land as the focus now calls for, clears every
  grown chunk to the sky and sets visitors on the new landing.
- The doorway carries players (owner and allies via `WaygateService.friend`) to the landing (middle of the estate) and
  sets their return point in front of the Hall; a rift 5 blocks north of the landing takes them back
  (`DimensionTravel.returnHome`). Past the built chunks a mist pushes them back (teleports if 2+ chunks out). Time and
  weather are faked per player each tick (server time/weather stay the world's). Bearings don't hold in the demesne.
- Who may be in an estate (`Demesnes.admits`): its owner, their pets and allies (owner offline: the owner's scoreboard
  team), operators; anyone else is sent home, and Gatehouses refuse to carry them into one. Halls don't work inside our
  own dimensions. A Hall sets the estate's sky only when its own page changes it.
- Not built: pets and items through the doorway (players only), mobs spawning (biomes have no spawners).
- Config `grandWorks.demesnes`. Guide `GRAND_TENTH` page. Not playtested.

## rf413: Grand Runeworks step 6b, the Reliquary Choir (design 2.12)
- `ModuleKind.CHOIR` (Fabled awl, Tempered frame, wake 5,000, cap 8,000, core a Fabled relic of any kind in the
  keystone). `Shapes.choir` = a full-rectangle nave floor of frame blocks 5-9 wide by 11-25 long, keystone carved UP at
  a short end; stalls = frame pillars 3+ tall standing on the long edges, 2 to 8 (space = the pillar tops, size =
  stalls). Not built: the Cistern and floor-conduit organs and the 6-tall headroom (any Mana network feeds it).
- Game side `Choirs`: each cycle reads one relic per stall (an item frame on any pillar block), pays upkeep
  0.5/1/2/4/8 Mana/s by rarity, and records a song (centre, radius 32 + 4 per sung stall, owner, relics). Per player,
  once a second, `Choirs.heard` gathers every song in range whose owner they're an ally of (`Demesnes.ally`) into a
  `RoleLoadout` (no reserves, no reactives used).
- `BoonService` merges it: swiftness/stride/reach/bulwark take the stronger of worn and lent; night sight, gills,
  fireproof, magnetism, lantern and the element riders count if either has them. `TenetService` adds lent auras
  to `AuraService.refresh`, one per aura effect (none whose effect a worn aura has; strongest lent first), and each
  song's auras are borne by one listener only (the carver when in range, else the lowest-UUID listener) so fields
  don't multiply with the crowd. Songs whose keystone vanished expire out of the map. Not lent: data boons (`DataBoonService`), client-side
  movement boons (glide, cling, flight), vows/bonds/legacies.
- Config `grandWorks.choirs`. Guide `GRAND_ELEVENTH` page. Also added the missing `note.grand_core.spire` and
  `.quickening` lang keys. Not playtested.

## rf415: Grand Runeworks step 6c, the Breach Engine (design 2.11; Jams G9A)
- `ModuleKind.BREACH` (Mythic awl, rune `breach`, pattern wqewqe), `rune/BreachEngines.java`, `Shapes.breach`, `GrandRules.breach*`, config `grandWorks.breachEngines`, 3D guide page GRAND_TWELFTH.
- Shape: a square ring of Resonant frame (corners too) round an air mouth 3-7 across; keystone on the ring's top, side or corner. The game side checks the shaft's middle and four corners run open (air or liquid) to within 8 of the bottom of the world: when it starts and at each draw.
- Key on the keystone: a Department Head's name badge (its level, or the Abyss for the Leviathan's) or any Hegemon model (the Annex). 15 Mana/s; short of Mana it waits but keeps its timer. A draw every 5 min into its Outflows (`GrandRules.breachDraw`: Facsimile salvage + the level's Fixtures material, Abyss sea parts, Annex ichor/Kernel shards/rare Lattice Ingot).
- Incursions: 30% a draw, 15% with 8 seal conduits on the ring's top. Only with a player within 48 of the shaft, at most 6 Facsimiles/constructs loose round it; mobs stand on real ground near the mouth (no heightmap). Annex: constructs; Abyss: water mimics where they fit, else Facsimiles; Backrooms: Facsimiles. None on Peaceful.
- Deviations: no Bore/Cistern/Outflow organs required; any Hegemon model opens the Annex. Two keystones on one ring are two engines (not blocked).
- Not playtested.

## rf414: Emblems, step 5: polish, the guide chapter and a demo command (design /mnt/project-files/emblems/emblems-design.md; Jams asked for a demo emblem command)
- **Demo emblems** (`core/emblem/DemoEmblems`): rolls relics from a seed until it has enough serving a purpose, all different, mostly cast plus one reactive/passive when there's room. `/relicforge emblem demo [purpose|random] [members 2-6] [grade] [rarity]` (defaults random, 4, A, rare) puts a gold emblem in the core's first free slot, else the inventory. The operator test tab (DEMO) now ends with one A-grade, four-Rare emblem per purpose. Tests: `DemoEmblemsTest`.
- **Resonance visuals**: `EmblemRules.ringLight/ringColour` (dull at two members, the purpose's colour at six). The medallion model gained twelve emissive ring studs (tint 8, `tools/gen_emblem_models.py`); the radial fan draws a resonance ring round its hub (`RadialArt.resonance`), breathing when full.
- **Advancements**: `emblem` (Of One Mind, a bind made) and `full_emblem` (Six of a Kind, challenge), code-granted from `rune/Concords` (`tools/gen_advancements.py`; regenerating also refreshed three stale recipe unlocks).
- **Guide**: new `emblems` chapter after Runes: EmblemPurposes (what fits, hover hints), ConcordDemo (plan view, tier caps, pillar heights), AttunementDemo (the real AttunementGame played by a bot), EmblemFanDemo (EmblemFan placing, then the H key and HUD pips), ResonanceTable (EmblemRules values). GIFs in /mnt/project-files/emblems/step5/.
- Not playtested. Emblems is complete (steps 1-5); Concert press (design's optional idea) not built.

## rf416: Grand Runeworks step 7, the guide section's example site (design section 4 step 6)
- The Runeworks chapter's "Grand works" section (rune table + 12 GRAND_* 3D pages, all behind the `grand_works` advancement) ends with an example site: `WorksPlans.Plan.GRAND`, an ice-cooled Kernel Reactor feeding a Cistern that powers a Breach Engine (salvage out), a Lode Garden and a Quickening Engine. Hover tips under `guide.relicforge.ui.works.plan.grand.*`.
- Preview: `tools/guide_preview/render.sh runes 28 30 4 grand_plan 3`.
- With this the Grand Runeworks design is fully built. Not playtested.

## rf417: /relicforge guide unlock (Jams)
- `/relicforge guide unlock [players]` (op) writes every hidden Smith's Guide page in: it grants each advancement a page waits on (`GuideBook.unlocks()`), so the pages stay like ones found in play. Reopen the book to see them. GuideTest checks every unlock id is a real advancement file.


## rf418: the Archivist finale, step 1: shared state and the prelude (design /mnt/project-files/blight/archivist-finale-design.md; Jams F1-F15 A, F16 B)
- **Shared state** (other finale threads build on it): `core/archivist/Stage` (DORMANT, GATED, PRELUDE, OPENING, RETURN, AFTERMATH, CURED), `Gate`, `Journal` (clock), `ArchivistClient` (client mirror: stage, corruption 0-12, arms). `archivist/ArchivistState` (overworld saved data; only it changes the stage, posting `ArchivistStageEvent` and syncing `ArchivistPacket`). Arms: 6, 2 blighted at OPENING, 4 at RETURN, `freeArm`.
- **Gate** (server-wide): every Department Head let go once (DepartmentHead death hook), the Dragon (End's dragon fight), a Hegemon unmade in the Annex (Crucibles.won in the Annex). Met: GATED, and the Ledger board shows a vellum "Wanted upstairs" row; sending a Hegemon Kernel from it starts the PRELUDE.
- **Journal**: 12 entries (`tools/gen_archivist_journal.py` writes them into the lang file and their line counts into `Journal`), one every 1.5 days, on the board above the contracts in vellum. An entry on show 2 s and then put down (another row, another tab, the book shut) is read: it burns away and leaves a scrap (first and last line) in the new Journal tab. Later entries are eaten by scrambled text and the Blight's own hand (`core/archivist/JournalText`). Reading the 12th (or 3 days after it surfaces) moves to OPENING.
- **Glitches**: misprinted contract pay, the empty-board line flickering, Research marginalia answering back (corruption 6+); Under-Archivists drop torn journal pages in the prelude (`archivist_page`, use = read in chat, counts as read); a far page turning now and then (`client/archivist/prelude/PreludeAmbience`). Sky glitches and the knocking belong to the sky thread.
- **F16**: the Library's Department Head is now "the Under-Archivist of Stack N" (lang, BossSheet title, quiet_study text).
- Test: `/relicforge archivist` (status), `stage <stage>`, `gate`, `journal <n>`, `reset [all]`. Tests: `ArchivistTest`.
- Not playtested.

## rf419: Archivist finale, Act 1 (the Peel) and the Godbox (design sections 4 and 7; Jams F5A, F6A, F9A, F10A)
- Built on rf418's `ArchivistState`: Act 1 runs while the stage is `opening`; the Godbox sets `cured`. Owned folders:
  `archivist/fight/`, `archivist/godbox/`, `core/archivist/fight/`, `client/archivist/fight/` (own DeferredRegisters
  in `FightRegistry`, one line in `RelicForge`). DESIGN.md "The Archivist finale: Act 1 and the Godbox" has the rules.
- Hooks for the other finale threads: `CrackTravel.handler` (beyond the wall sets it), `WallCracks.open/returnPoint`,
  `TakenGround.load(server, id)` (debris islands), `client.archivist.fight.FightClient.reaches()/tear()/strikes()/taken()`
  (the sky draws the arms and the tear), `Debris.impact` for any sky shard that should crater.
- Small edits outside: `Hives` (no spreading or Holds digging, no natural seeding once cured), `Convergences.look`
  (none once cured), `ModNetwork` (FightPacket, protocol 78), `RelicCommand` (FightCommands node), pickaxe tag,
  `DomeWall.onPlayerTick` (no turn-back inside a split crack, `WallCracks.inside`). The tear's centre and the blow count
  come from rf418b's `ArchivistState.tearX/tearZ/strike`.
- Containers: vanilla inventories go into the journal; another mod's inventory, or a block written down already, spills
  its items instead (no copies). Known limits: bleeds spare online players' respawn points and block-entity-heavy
  chunks only (not offline players' beds); bleed fill under a later build is put back to air by the Godbox.
- Assets from `tools/gen_archivist_fight.py` (rift, station heart/node, the Godbox's 3D item model, open when used).
  Shape preview: /mnt/project-files/blight/archivist-act1-shapes.png. Tests: `ArchivistFightTest`.
- Not playtested. Unknowns to check in game: the lifted-core mesh under shader packs, the tick cost of a 28-radius
  taking (5000 blocks a tick), bleeds' look on steep ground.

## rf420: the Archivist finale, the writing rewards (design section 8; Jams F12 A)
- **Original Ink** writes a relic, **Vellum** an artifact (`archivist/writing/WritingRegistry`, stack 16, fire-proof). Use one to open the writing screen (`client/archivist/writing/WritingScreen`, drawn by `core/archivist/writing/WritingView` on a Canvas): pick each line in turn (rank, roles, delivery, form, trigger, boon, payloads, motifs, modifiers, elements, the level 5/10 shifts, potency, calamity, bargain, signature from 1000 candidates, name; artifacts: rank, kind, base, material, element, quality, affixes, then each stat's roll 0-100%). Options are only what the generator could roll there (`RelicWriting`/`ArtifactWriting` mirror RelicGenerator/ArtifactGenerator and the rf259 roll filters); changing a line drops later lines that no longer fit. The preview is the real tooltip and explanation.
- Server (`WritingService`): one seed per player per kind, kept in PlayerPersisted (dying deals no new one). A draft is written only if it is on that seed, the player carries the material, and the rules leave it exactly as sent; then one is spent, the piece is tagged `ArchivistHand` ("In the Archivist's hand" tooltip), a written Mythic claims its calamity (SingularMythics), and a new seed is dealt. Drafts are kept on the client per kind until written.
- **Trophies**: the Shard of the Sun (lights 15, throws a patch of day sky and a shaft onto the ceiling above it) and the Sealed Eye (wall-mounted, its iris follows the nearest player in front). Always drop when broken.
- `WritingService.reward(ServerPlayer)` = 3 Ink, 2 Vellum, both trophies; the finale's end (Act 3) calls it once per participant (the finale thread gates it per world). The Godbox and its trophy are the Godbox thread's.
- Test: `/relicforge archivist rewards [players]`, `ink [n]`, `vellum [n]`. Tests: `ArchivistWritingTest` (3000 rolled relics and forged artifacts written back exactly; tampering refused). Offline screen previews: `tools/writing_preview/render.sh`. Textures/models: `tools/gen_archivist_writing.py`.
- Not playtested.


## rf421: the Ledger's "outside." row (Archivist finale, design 4, Act 1's door)

- While the Archivist is fought (OPENING/RETURN) and the wall has cracked, the Ledger board's top row is "outside.", on
  vellum with the journal's seal. Its panel gives the order in the journal's hand and every crack open, nearest
  first, as distance and compass from the reader (overworld only). It has nothing to accept: you just go.
- `JournalPage.cracks` (`Crack(x, z)`, the apron spot in front of each `WallCracks.Site`), filled by `Prelude.page`,
  synced through `LedgerData.journal` ("Cracks" int pairs). Words in `tools/gen_archivist_journal.py`.
- Test: `ArchivistTest.theCracksGoOnTheBoardAsOneRowAboveTheEntries`. In game: `/relicforge archivist opening`, wait
  for a crack, open a Ledger.

## rf422: Archivist finale, Act 2: the dark between (design Act 2; Jams F7A, F14A W1 + W3)
- Owned folders: `archivist/beyond/`, `core/archivist/beyond/`, `client/archivist/beyond/`, dimension data
  `dark_between` (dimension, type, biome). Registers through `BeyondContent` (one line in `RelicForge`) into the shared
  `ModBlocks`/`ModEntities`/`ModDimensions` registers. DESIGN.md "Act 2, the dark between" has the rules.
- Hooks for the other finale threads: `Beyond.anchorCut/armLoose/anchorsCut` (Act 3 frees arms), `Beyond.share/
  spendShare/shareCap` (Ascension), `Beyond.drift(server, blocks)` (anything else that should float out here),
  `Beyond.enter(player, crackPos)`. Cuts and shares live in `ArchivistState` (`cutAnchor`, `addShare`; this adds a
  test-only `mendAnchor`); knots and drift slots in `BeyondState`. Act 1's `CrackTravel.handler` is set here.
- Small edits outside: `ModNetwork` (BeyondPacket, protocol 80), `ArchivistCommands` (beyond node), pickaxe tag, lang.
- Out here the sky is the overworld sky's own frame (`ArchivistSky.frame`: `DomeTear` rips and flaps, the `WitnessMesh`
  body far off until the dome opens, hands on the flaps) shrunk by `BeyondView` (dome units x0.1, rim on the wall's
  top); the roof is the screens' vault in to the tear's ragged edge. Each anchor's thread ties on at its arm's elbow.
- Assets from `tools/gen_beyond_blocks.py`. Stills: /mnt/project-files/blight/beyond/ (`tools/beyond_preview/render.sh`).
  Tests: `BeyondTest`.
- Not playtested. Unknowns to check in game: the sky's depth against the real wall at the render distance edge (the
  terrain fog is thinned out here so the blocks meet the sky's own wall), tender pathing on two-wide threads, and the
  drift queue (in memory: a core half set down when the server stops stays half).

## rf423: the cured Archivist, the prelude thread's parts (design 7.3, F10 A)

- **Post-doctoral research**: in a CURED world every deed carries `postdoc` (`archivist/Cured.deed`, applied in
  `Research.observe`), plus `dormant` (Blight in the overworld), `finished_dish` (anything in the Annex) and `marked` (a
  Department Head; heads now carry the `department_head` subject tag always). `Inquiry.POSTDOC` adds four lines in the
  Archivist's own hand (finished_dish, dormant, marked, tending), rolled only from a cured deed and weighted 60 vs 10.
  Four title themes answer the tags: fellow (any cured deed, weight 3), dormant, finished_dish, marked
  (`tools/gen_titles.py`; inquiry words in `tools/research_lang.py`).
- **The Ledger's new voice**: `JournalPage.cured`. The empty board is written in the margins by the Archivist, its
  own lines carry its seal on the Research page, and a note in its hand sits under the inquiries (6, by Findings
  count). The prelude's glitches already stop (corruption is 0 once CURED). Words in `tools/gen_archivist_journal.py`.
- **The Heads' mark**: once CURED a Department Head's bar turns blue and a ring of the Archivist's seal-blue turns over
  its head (`DepartmentHead.archivistMark`).
- Tests in `ArchivistTest`. In game: `/relicforge archivist stage cured`, then open a Ledger or call up a Head. Not
  playtested.

## rf424: Archivist finale, Act 3: the set pieces and Ascension (design Act 3 and section 5; Jams F8A, F14A, F15A)
- Owned folders: `archivist/setpieces/`, `core/archivist/setpieces/`, `client/archivist/setpieces/`. Registers through
  `SetPieceContent` (one line in `RelicForge`) into the shared `ModEntities` register: `archivist_part` (a LivingEntity
  for every near part, kind + index) and `archivist_falling_core`. DESIGN.md "Act 3, the set pieces and Ascension"
  has the rules.
- Stage moves owned here: OPENING to RETURN (`SetPieces.ready`), RETURN to AFTERMATH (`SetPieces.finish`). Saved state in
  `ReturnData`; the rewarded set is in `ArchivistState` (`rewarded`, `markRewarded`, cleared only by `reset all`).
- Hook for the sky thread: `core.archivist.setpieces.ReturnClient` (piece, progress, ascended ids, points; see its doc).
- Small edits outside: `ArchivistState` (rewarded set), `archivist.fight.Ground` made public, `ResearchData.players()`,
  `ModNetwork` (ReturnPacket, AscendPacket, protocol 81), `ArchivistCommands` (return node), lang, `blight_immune`,
  `no_level_scaling` and `forge:bosses` tags.
- Tests: `SetPiecesTest`.
- Not playtested. Known simplifications: the Rim's dome lift and the far arms are left to the sky thread's body. Thrown
  ground that misses doesn't return to where it was taken from. Act 1's takings, bleeds and stations pause during the
  Return because `ArchivistFight` only runs at `opening`. Fight deeds don't yet score double as Findings. Things to check
  in game: the 29-block eye height (flying near cliffs puts the camera in the rock; suffocation is cancelled), the
  figure's look, and the arm's sway under players' feet.

## rf426: Archivist Act 3 lined up with the finalized sky (Jams's approved previews, rf425)
- `ReturnPacket` (protocol 82) carries the freed arms by bit (`ReturnClient.freed`), the Reach's arm index (4th point)
  and each Falling Sky limb {arm, x, y, z} (`FallingSky.points`). `ArchivistSky.setPieces` draws the fought arm from its
  own hub to the wrist, the Rim's heaving hands on freed arms, and each pinned limb's arm down to it; `WitnessMesh.Look
  .freedMask` keeps a freed arm gold whatever the take order says.
- The Wheels' three rings are documented as the Witness's three inner (blighted) rings. Not playtested.

## rf425: Archivist finale, the sky (design step 2 and the prelude glitches; previews approved by Jams)
- Owned: `client/archivist/` (not `writing/`), `tools/archivist_preview/`, edits to `client/sky/`. DESIGN.md "the sky".
- New: `client/archivist/ArchivistSky` (reads `ArchivistClient` + `ReturnClient`, builds the frame, prelude tells, the
  `/archivistsky` client test command), `client/sky/TornSky` (draws behind and in front of the screens, per-tick cached
  meshes). `DomeTear` (tear state, rips, strips, `grip`), `WitnessMesh` (body, hub ring, arms; public `build(Look,
  SkySink)`, `reachPoint`, `elbowPoint`, `hubPoint`, `ringPoint` for the beyond-the-wall thread).
- Edits: `SkyScreens` (cut/sag/holed panels, glimpse alpha, `Events.tick` paused while torn), `IndoorSky` (far
  projection when anchored or from the prelude on), one lang line.
- Previews: `tools/archivist_preview/render.sh smash|prelude|body|sketch` (GIFs/PNGs in
  /mnt/project-files/blight/archivist-sky/). The sketch is the cured body for the prelude thread's Under-Archivist drop.
- Not playtested. Things to check in game: frame time while the tear is active (the body is cached per tick), the hands
  on the flaps under shader packs (SkyShaders overlay), and a client that joins mid-smash (past blows count as old).

## rf428: Archivist sky, playtest fixes (lag, hands, glide, knock, blue panel, blink)
- Lag: the screens no longer ask the tear about every panel corner every frame. `SkyScreens.Cuts` works the cut out
  once a tick (panels far from the tear skipped via `DomeTear.reach`), and the cut picture and seams are cached per
  tick (`CachedMesh`). `DomeTear.State` memoizes the time-only parts of `hole`/`bow`. The body and torn pieces are built,
  split and sorted on a worker thread (`TornSky.parts`, double-buffered `Parts`); the render thread only copies the
  newest finished build into buffers. The screens are cut on that build's tick (`SkyScreens.cutAt`).
- Glide: `ArchivistSky.coreY` is a 600-tick smootherstep (no beat lurches) with a slow breath. The body mesh is built
  round its own centre and drawn where the core is each frame (`TornSky.glide`). Arms are built at `Frame.built`
  (half a tick on), the tick's core.
- Hands: held flaps are hauled up into walls at the rim. `DomeTear.grip` now gives the flap's top edge, its run and its
  face toward the hole (9 floats). `WitnessMesh.placeHands(state, look, core)` fills reachTo, `Look.hold` and grip for
  every caller (sky, preview, `BeyondView`). `holdHand` closes over the edge with fingers clear of the sheet.
- Knock flicker: `/archivistsky` looks stay where they started (`Test.x/z`), so camera shake no longer reseeds the web.
  The tear's time is whole ticks everywhere; dead-pixel flicker is slower.
- Blue un-repair: square cells in panel units (no stretch along the radius). Blink: the lids sit on the painted sun
  (`SkyScreens.onScreens`, the last finished repaint) and close from above and below.
- Not playtested.

## rf430: the Archivist's hands make the rips (dome break vs smash desync)
- The rips tore with no hand there: hands only reached at since/30, hovered off to the side, and jumped onto a flap a
  tick after its rip; the seventh rip had no hand at all, and in game the rips made no sound.
- Now six rips for six hands (`DomeTear.RIPS`). `WitnessMesh.strike`: each hand hangs over its rip, draws up, and
  slams down so its claws meet the screens on the rip's own tick (`DomeTear.landing`, the flap's hinge), then follows
  the flap up and takes its top `GRAB` (8) ticks later. Arms arrive by 16 ticks after the burst.
- `ArchivistSky.cues`: in the real smash too, each rip lands with glass, a crack and a small shake.
- Not playtested.

## rf432: the screens are cut on the tear's clock, not the game's
- rf428's `SkyScreens.cutAt` was set to the build's game tick, which the cut read as the tear's time: the screens were
  cut to the finished hole from the first blow, while the torn rim and the hands played out inside it. `Parts.tearT`
  now carries the tear's own time. A build more than 2 ticks old is never drawn (a new look waits for its own).

## rf435: the blink is the sun flickering out over the Archivist's eye
- Jams wanted the prelude blink reworked: the sun now flickers off (8 ticks), stays out with the Archivist's eye
  behind it (orange-streaked iris, Annex-blue rim, a pupil that looks round and then down at the world) and flickers
  back (10 ticks), 46 ticks in all. `Frame.blink` is now ticks into it (-1 for none); `TornSky.sunOut` replaces
  `lid` and is laid on the painted sun exactly as rf428's lid was. `/archivistsky blink` shows it. Not playtested.

## rf436: hands hold their flaps still
- Jams: once the dome is open the hands gyrated back and forth on the flaps. Causes: every later rip widened the
  hole in an overshooting snap and each held flap's hinge rode that edge (per-tick jumps up to ~3300 dome units); held
  flaps also swung past and back as they tore and shuddered on a 7-tick sine; taken arms tugged and their hubs jumped
  on the beat. Now a held flap's hinge follows the edge eased over 10 ticks (`DomeTear.heldEdge`), is hauled up with no
  swing or shudder, and a holding arm's hub, arm and fingers stay still on the beat. Not playtested.

## rf437: panels keep falling between the server's blows
- In the real OPENING the server's blows come `Pace.STRIKE_GAP` (400 ticks) apart, but the tear's clock waits at
  each next blow (the tear's own blows are 120 apart), so panels knocked out by a blow froze in midair until the
  next. `DomeTear.State.landed` now carries real ticks since each blow; flashes, sparks and falling panels run on it
  (`State.since(i)`), and knocked-out holes stay black however long the wait. Not playtested.

## rf438: reaches come in through the hole, point, tap, and carry the ground on a fingertip
- Jams: Act 1 arms clipped through the dome and the world (into players), the hands came down to the ground, and the
  lifted ground rose far slower than the arm. Now `ReachPath` (client/archivist) is the one path both use: the wrist
  goes over the hole, down through it and under the screens (`Look.via`, the arm is a spline through those points),
  then out over the target with the hand pointing straight down (`Look.point`, `WitnessMesh.pointHand`) so only the
  forefinger's tip comes down; it taps the ground and goes back up the same way. `LiftedGround` finds the TAKE reach
  that tapped a core (`reachFor`) and hangs it from that fingertip (`ReachPath.carried`) until it is out of the dome.
  Act 3's Reach and Falling Sky arms also come in through the hole (`ReachPath.into`). Every free hand's fingers now
  ripple; a pointing hand's curled fingers flex and the forefinger flicks on the tap. Not playtested.

## rf439: black boxes gone; wall cracks show on the painted wall and say where they are
- rf437 kept the black squares knocked-out panels leave for the whole wait, and once the dome burst they hung in
  front of the Archivist. They now go once the tear's own hole covers them (`DomeTear.fallout`).
- Wall cracks (Jams: couldn't find the split or see it): the split is carved in real blocks only once its chunks
  load, 15,000 out, and nothing showed it from the dish. Now `FightPacket.CRACKS` sends every crack
  (`WallCracks.sync`: on begin, split, login and stage change) to `FightClient.cracks()`, and `WallPaint.cracks` paints
  each split one on the far wall: the jagged black split (grown up to 6x with distance so it reads), an Annex-blue
  rim of light, and a blue streak up the wall and the band to the rim. The split message names the direction, and a
  chat line gives the foot's x, z (`archivist.relicforge.crack_at`, `dir.0-7`). Not playtested.
- rf439 (cont., Jams: the wall wasn't cracked on the beyond side): `WallCracks.tick` also splits the dark between's
  wall where each crack comes out (`beyondChunks`/`carveBeyond`, `Crack.doneBeyond` saved), foot on the gallery, rift
  at its inner end; stepping into that rift takes you back in (`Beyond.throughCrack` -> `backToWall`). `BeyondSky`
  paints each split crack on the wall's outside (black split in the still mesh, blue rim and streak in the glow pass).

## rf441: the Return reworked: the Fingers, the Archivist fighting back, the giant's moves, Font motes
- Jams's playtest of rf424-rf426: the whole hand on the ground was far too big, the Archivist itself never fought, and
  Ascension was only a pin and a meteor catcher. Brainstorm /mnt/project-files/blight/archivist-return-rework.md,
  answered R1-R10 all A; this is R10A's first build (the Fingers phase with the stare, swat/parry and the carry), to be
  played before the rest. DESIGN.md "Act 3" has the numbers.
- `SetPiece.REACH` is now `FINGERS` (old saves read "reach" as it); the order is Fingers, Wheels, Heart (`next()`); the
  Rim and the Falling Sky still run from `/relicforge archivist return piece`. `Reach` and `ArmPath` are gone.
- `archivist/setpieces/Fingers`: the finger's life (LANDING, LIVE, YANK, LEAN), blocks from `core FingerShape` rebuilt
  by difference (static work queues, not saved; `ReturnData.placed` and `built` are the truth, so a restart re-plans),
  buck/lurch/flick on the beat + 7 ticks, the wrestle (`press`), seams, `sever`. `FingerShape.blocks` is ~60x faster
  (scans only the window of each column the tube crosses; ~10 ms) and now 45 degrees at scale 0.265 so its ridge
  climbs a hop at a time (SetPiecesTest walks it) and its knuckle sits over the build limit on ground at 61+.
- `Attacks`: stare, swat/parry (`PARRIED`), lean-in (SOCKET parts, kind 6, at `eyeAt`; the column lifts giants by
  teleport over 20 ticks to `topY` ~ y5090; `strandCheck` lets anyone left over y520 down with slow falling).
- `Carry` + `ShoulderSeat` (shoulder riding, throw, safe landing), `Motes` + `FontMote` (carry Font to a giant).
  `AscendPacket.USE` is the giant's right click (`Ascension.use`). Protocol 83.
- Client: `client/archivist/FingerSky` (sky hand from `ReturnClient.F_*`: wrist 420 x SC up the finger's line, aim,
  handSc, worldTop = build limit, severAt and the yank; core lean and flinch; eye looks at the stare or the cutter),
  hooked from `ArchivistSky` in three lines. `FingerFx`: stare line and beam, lean column, beat ring HUD, giant stances
  (`GiantFigure` GUARD/GRIP). `MoteRenderer`, seat uses `NoopRenderer`.
- Test: `/relicforge archivist return start`, then `cut` and `ascend`; stand near the tear (`return` prints it).
  `win` severs the finger on (again during the lean: skips to the next finger), `stare`, `swat`, `lean`, `motes`.
- Not in yet: Blight rain (R4), the Stare phase (R7A), rings that tilt (R8A), the Heart's fingers and pushed Recall
  (R9A). Not playtested.

## rf442: juice pass (relics and artifacts answer back)
- New `core/juice/JuiceRules` (pure numbers, `JuiceRulesTest`): blow weight (share of health, crit, weapon heft, a weak
  swing), hit-stop ms (melee and relic blows from weight 0.3, never ranged or ticks, at most 110 ms), cast kick and FOV
  punch by rank and intensity, ready-ping threshold (30 ticks), drop beam heights and stings, wear thresholds (10%, 3%).
- Server `juice/Juice` sends `network/JuicePacket` (protocol 84) to one player: their relic/artifact blows tallied per
  tick (heaviest, kill, crit; plain swords and thorns don't count; damage over time runs inside `Juice.quietly` so it
  never confirms), refused presses with the reason (every `CastingService` refusal, `tooDear` takes the slot now),
  overcharge start/stop, casts leaving the hand (`EffectRunner.fire`/`fireAt`), ranked pickups, set bonuses coming on
  or lapsing (`ArtifactService.tick`), worn pieces (every 10 ticks) and broken artifacts, level-up and mutation banners
  (`Sacrifice`), Assimilation level banners. Invoke Sigil refusals and spent utilities thunk; a utility charge back chimes.
- Client `client/juice`: `JuiceClient` (hit tick/crunch/crit/kill sounds, hit-stop holds the struck creature in place via
  RenderLivingEvent push/pop, camera kick + arm recoil on casts, refusal shake, ready pings for every seat, overcharge
  beats and full ping, artifact bow full-draw tink, rank sparks off Uncommon+ artifact weapon hits), `JuiceOverlays`
  (crosshair hit mark, banner), `DropBeams` (rank sparks from Uncommon, beams from Rare, landing stings).
  `CoreHudOverlay.juice` draws the ready rim, the refused wash and the overcharge meter; the bar a press couldn't pay for
  flashes red. Own casts fade less on repeat (`ClientSounds.cast`, floor 0.7).
- Gear procs with no look now get one (`ProcTheme.ofGear`: poisons GLOOM, extra damage HUNT, cast_relic MANA...).
- Sounds: 21 under `sounds/juice/`, made by `tools/gen_juice_sounds.py`. Client settings: hitFeedback, hitStop,
  feedbackVolume, dropBeams (screenEffects still scales shake, flash and kick). Not playtested.

## Inside the Archivist: boarding and ring one (blight/archivist-inside-design.md, Jams I1-I14 A; build notes at its end)
- The Return starts with `SetPiece.INSIDE` (then the Heart; Fingers/Rim/Falling Sky/Wheels only by test command). During it
  `archivist.inside.Boarding` keeps Act 1's arms taking ground (`ArchivistFight.returnTick/takeNear/gripped`), reaching for
  the top Font carrier; riders sit on a `BoardingSeat` that follows the lifted mesh (`LiftedGround.carry`), then land on
  their ground grafted onto ring one (`InsideWork.graft`).
- Ring one = dimension `relicforge:witness`: `core/archivist/inside` RingPlan (layout), InsidePlan (blocks, periodic),
  RingProgress + InsideRules (pouring, slipping back, wells, spoke), InsideClient (synced by InsidePacket). Server:
  Inside (travel, seam wrap, wells, pads, death motes, protection), InsideWork (restamps as state changes, grafts),
  Pouring, InsideState (saved), cells in `archivist/inside/cells` (CellSpawning, CellMix). Client: `client/archivist/inside`
  InsideSky/InsideView (worlds = 1 sky with bend), InsideHud, BoardingClient; ArchivistSky shows ring worlds during INSIDE.
- Test: `/relicforge archivist inside` (go [1-6] / go eye n / board / share / open n / eye n / spoke / mark / out / reset).
- Next: Jams plays it; then rings two and three, the Heart inside with Ascension, Ledger/guide pages.

## rf443: Mimicry, a cornerstone rite (copy library)
- Design: DESIGN.md "Cornerstone: Mimicry"; pitch in `relic-powers/cornerstone-rites-ideas.md` idea 2.
- Core `core/mimicry/`: `Technique` (one copy), `Library` (copies, readied order, next; JSON on the stack),
  `MimicrySpec` (rite params), `MimicryRules` (sightings, mastery power, elements, fusion), `MoveBook` (every copyable
  move as delivery + payloads + elements), `LibraryPanel` (panel page). `core/rite/MimicryRite` (registered in `Rites`;
  `actions` for the cast/sneak-cast bindings). Tests: `MimicryTest` (12).
- MC `rite/MimicryService`: the handler (cast fires the copy as a synthesized genome via `EffectRunner.fire`, hit trigger
  answers with it, panel), watching (Forge events for vanilla shots/blasts/strikes/blinks; calls from
  `FacsimileCombat.start`, `BlightHegemon` move pick, `Leviathan.start`, `DepartmentHead` startTell x2,
  `EffectRunner.fire/fireAt` for relic casts), `read` payload (`PayloadApplier`), Mythic kill copy. Sightings, read
  marks and last moves are in memory; a 10-tick watcher scan gates everything, so it costs nothing with no mimic equipped.
- Pool: delivery `mimic`, payload `read`, motif `counterfeit`, modifier `perfect_copy` (`DefaultAxisPool.mimicry`, last).
  Shipped JSON re-exported (order numbers moved). Mimicry is player-only for bearers (`RiteRuntime.PLAYER_ONLY`).
- Try it: `/relicforge relic mimic psychic fabled`, equip it, watch a skeleton shoot 3 times (the action bar counts), cast; G opens the library. Not playtested.

## rf444: Puppetry, a cornerstone rite (cornerstone idea 7)
- Rite `core/rite/PuppetryRite` (from Rare; psychic leans 3, force and spatial 1). Bound by the new `pull_strings`
  delivery (cast; Rare) and the `string` payload (any delivery: trigger HIT, the relic's hits unfurl the troupe and send
  it at what was hit). Fingers 2/5/10 (Rare/Fabled/Mythic, +1 alone, +1 `nimble_fingers`, cap 10), power 0.45/0.55/0.65
  (+0.1 alone, cap 0.85), string range 12/16/20 (x1.25 nimble), bench 4/6/10 frames (+2 cast), parts 1/2/3 (+1 alone).
  Mythic: bosses leave frames and one puppet may be a boss.
- The troupe (`core/puppet/Troupe`, JSON on the relic stack under `RelicTroupe`): frames (`Frame` = necromancy `Remains`
  + boss flag) filed by every kill of the player, their puppets or anything on their strings, deduped, oldest out; puppets
  (`Puppet`: id, name, frame, body JSON, rig, condition). Building spends the base frame and every graft donor (unlike the
  ossuary, which never spends). Scrapping returns the frame. Broken puppets (condition 0) are mended with string (1 per
  10% missing) from the panel.
- Panel page `core/puppet/TroupePanel` (G / sneak-use): tabs Puppets (name input, rig, condition gauge, mend, scrap,
  3D look) and Bench (ossuary-style grafting, rig, Build). Mend/scrap/refit come back as `Outcome` for the server.
- Rigs (`core/puppet/Rigs`): blades x1.3 attack, launcher (arrows every 1.5 s to 18 blocks, credited to the owner, x0.6
  melee), Fabled poison tank (poison cloud every 5 s on hit) and shield (x1.5 health, guarding within 4 blocks takes 40%
  of the owner's hurt), Mythic grapnel (hauls the struck target in once per order).
- Runtime `puppet/PuppetService`: puppets are Facsimile thralls with `RelicforgePuppet` in persistent data and a
  never-ending lifetime; `Facsimile.isPuppet()` turns off their HurtByTarget, DefendOwner and FollowOwner goals and
  hands their tick to `PuppetService.tick` (string drag past range, reeled in past 2x, guard slot fan behind the owner,
  hold spot, steering from the owner's last attacker / last victim). CastBindings: none out -> CAST unfurl; out -> CAST
  strike (aimed creature, or hold the aimed block), SNEAK_CAST recall (again at your side: fold away). A puppet at 0 health
  breaks (death cancelled, condition 0, back into the relic). Logout, death, dimension change, server stop all fold the
  troupe back; a puppet left in the world after a crash discards itself. Hidden blade motif: a second hit for 50% 4 ticks
  later. `string_up` primitive (the `string` payload, 8 s): PUPPETED plus following the owner's troupe orders.
- Strings: `network/PuppetStringsPacket` (protocol 86) every 5 ticks to trackers; `client/vfx/PuppetStrings` draws three
  sagging glowing threads per puppet (head, both shoulders) from the owner's fingers (right hand 0-4, left 5-9), tight
  while striking. Demos `pull_strings`, `pull_strings_mythic`, `string`. Tests `PuppetryTest` (10). Not playtested.
- Review fixes: strike and recall are free and work on cooldown (`CastingService`, like Manifest steering; a strike
  aimed at nothing thunks); unfurling with nothing whole to drop is refused before it costs anything (`PuppetService.refusal`,
  says whether to kill something first, build, or mend); a hit relic unfurls quietly. Puppets, launcher bolts, poison
  clouds and strung creatures never go for the owner's pets, thralls, strung creatures or a player PvP spares
  (`PuppetService.fair`, via `Allies`). Build is held back while a graft won't take (it would spend the frame). Spawn
  out of walls, no fall damage while dragged, grapnel once per target, shields ignore void and /kill, renames reach a
  puppet that's out, aquatic puppets don't swim off, the running condition sync no longer resends the whole core.

## rf445: Nullspace, a cornerstone rite (field, Hush, points, erasure)
- Pitch: Jams approved idea 9 of `/mnt/project-files/relic-powers/cornerstone-rites-ideas.md` (2026-10-19). Built
  on the fold/necromancy pattern: a rite kind, something collected on the relic, a panel page, companion entries, and
  Mythic changing the rules. Full description in DESIGN.md "Nullspace".
- Core: `core/rite/NullspaceRite` (tiers, alone bonus, affinity spatial 3 / void 2 / force 2 / psychic 1),
  `core/nullspace/NullRules` (keep share by depth, damp only the approach, poise and upkeep, blunting, point pull/push,
  refraction bend, fusing), `NullSpec`, `Hush` (the relic's memory and tune, JSON on the stack under
  `RelicforgeHush`), `NullspacePanel` (the G page). Test: `NullspaceTest`.
- Server: `nullspace/NullspaceService` is the rite handler, the field (player tick: shots slowed and hung, creatures
  slowed by a transient MOVEMENT_SPEED modifier plus damped motion, foe players by Slowness, banked own shots, known
  shots sent back), points (server tick), blows blunted and poise broken (`LivingHurtEvent`), and the Hush flush every
  2 s. `CastingService`: sneak-cast `null_point` sets a point (field up or not), and the field's upkeep goes through
  `NullspaceService.upkeep` (poise). `RiteRuntime.PLAYER_ONLY` gains nullspace (no bearer casts the field).
- Entries (appended last in `DefaultAxisPool.nullspace`): delivery `null_field` (Rare, toggle, rite_cast), payload
  `gravity_point` (binds the rite on any relic: hits open points), motif `refraction` (rite:nullspace only), modifier
  `vast` (field relics and gravity_point). Shipped data re-exported (orders shift).
- Client: `client/vfx/NullspaceFx` (VfxPacket `NULL_FIELD`, `NULL_STOP`, `NULL_POINT`; an erasure borrows
  `SingularityFx`'s black heart). Demos: `null_field`, `null_field_fabled`, `null_field_mythic`, `gravity_point`.
- `BoilerBossTest`'s steam check now skips relics that explain no damage (a conjured bridge); the new entries shifted
  its rolls onto one.
- Not playtested. Watch: whether Rare's slowing is too strong against skeletons (`SLOW`), creature wading with the
  speed modifier, fireballs released from the field (they sink and burst), and the poise discount.

## rf446: Manifest, a cornerstone rite (a Stand that fights beside you)
- Design: cornerstone idea 2 in `/mnt/project-files/relic-powers/cornerstone-rites-ideas.md` (Jams approved all ten).
- Core: `core/rite/ManifestRite` (Rare up, only the `manifest` delivery performs it; params points, ability (Fabled+),
  deed (Mythic), automatic), `core/manifest/StandRules` (grades E..A, S once evolved; what each grade means; points
  from rank + level/8 + training at 10/25/50/100/200 spirit kills; element abilities with absolute forms; the five
  deeds; press actions), `StandState` (on the relic stack as `RelicManifest`, one string), `StandPanel` (the "Spirit"
  panel page: +/- per stat, reset, what the grades come to, training, ability, deed gauge). `ManifestTest`.
- Play: `manifest/ManifestService` (rite handler, actions via PressBindings: cast = summon / rush aimed creature /
  send to spot / call back; sneak-cast = guard / withdraw; automatic: cast only withdraws). Blows run the relic's
  payloads through `PayloadApplier.applyTo` at Power's share (`STRIKING` marks them), the rush's last blow lands the
  ability, kills train it, the deed evolves it (stats to S, +2 points, absolute ability, counters what hits you).
  Hurts on the spirit go to its owner (Durability's share); guarding takes a share of hurts on you (LivingHurtEvent).
  One spirit per player; never saved; withdrawn on logout, dimension change, death or the relic leaving them.
- Entity `entity/ManifestSpirit` (no physics/gravity, moved by the service each tick, pickable only when sent, sent
  spirits draw nearby monsters). Renderer `client/ManifestSpiritRenderer`: player model in the element colour,
  emissive and see-through, a faint shell (pale when evolved), barrage arms. Texture from `tools/gen_manifest_spirit.py`.
- Entries beside it: payload `in_sync` (new primitive: extra hit on what the spirit struck in the last 1.5 s, or you,
  for its blow), motif `remote` (`EffectRunner.fire` casts from the spirit when it's away), modifier `automatic`
  (only rolls on a Manifest relic). Your own spirit is never a target of your powers (`Targeting.isValidTarget`).
- Review fixes: steering commands (send, call back, guard, withdraw) are free and work on cooldown (`StandRules.FREE`,
  `CastingService`); `/kill` and the void withdraw the spirit instead of reaching its owner; it takes no potion effects;
  `Allies.pvp` treats a spirit as its owner; guard only covers blows with an attacker; automatic/sent spirits need line
  of sight; `remote` only within reach and sight; a player-tick check brings a stranded spirit home.
- Not playtested. Things to watch: rush numbers (`StandRules.blowPower/blows`), whether blows laying stacks every hit
  is too strong, the spirit's look.

## rf447: the Covenant (tame spirits through trials; the dead stay dead)
Cornerstone rite (idea 10) from the 2026-10-19 set-piece brainstorm (`/mnt/project-files/relic-powers/cornerstone-rites-ideas.md`),
built on the necromancy/fold pattern. Design: DESIGN.md "The Covenant".
- **Core** (`core/covenant`, `core/rite/CovenantRite`; `CovenantTest`, 12): `Trials` (Strength for monsters, Patience for
  the rest, Worth for bosses at Mythic; ring, timers, trial-mark easing), `SpiritTraits` (8 traits read off the creature,
  mantle effects), `Spirit` (name, bond levels 0-10, vigour, fused count), `Covenant` (roster on the stack as JSON: join,
  fall + inheritance + remembered names, fuse, release, mend at rest), `CovenantSpec` (numbers), `SpiritBodies` (pale
  spirit-blue tint, fused bodies grafted with `Grafting`), `CovenantPanel` (the G panel page). Tiers: Rare 3 spirits /
  1 out, Fabled 5 / 2 + fusion, Mythic 7 / 2 + fusion + mantle + bosses; lone +1 spirit and +5% power.
- **Entries** (end of `DefaultAxisPool`, shipped data re-exported): delivery `covenant` (Rare, `rite:covenant`),
  modifier `kindred` (+1 out, covenant only), motif `inheritance` (Fabled, covenant only: whole bond passes, heir takes a
  trait), payload `trial_mark` (Rare, any other relic: primitive `trial_mark`, eases trials for 15 s). Demo relic `covenant`.
- **Runtime** `covenant/CovenantService`: presses (cast calls / recalls, sneak-cast at a creature challenges, Mythic
  sneak-cast with one out wears it), trials (glow + soul-fire ring, can't die mid-trial via LivingDamageEvent, patience
  broken by any attack, spurn 60 s), spirits are thralls underneath (perk `spirit`, tagged `RelicforgeSpirit`) with bond
  and traits in their numbers; hooks in `ThrallService` (death = gone for good, hit = bond + burning/venomous, crumble =
  drift back); deaths while the owner is away wait in `Pending` saved data; warding spirits heal; mantle 30 s / rest 60 s,
  dies in your place. `sacrifice_thrall` skips spirits. Which spirits are out (and as which entity) is kept on the stack
  (`RelicCovenantOut`), so a spirit in another dimension or an unloaded chunk still counts; recall calls those home and
  their stale bodies fade when they load (`onRejoin`); deaths and drifts while nobody carrying the relic is online wait in
  `Pending` (by relic) and only count for the current copy. The Ender Dragon and multipart bosses can't be tried.
  `Facsimile.die` now only reports a thrall's death when the death wasn't cancelled.
- **Check in game:** challenge a zombie (beat below 30%), a cow (wait 12 s), fail by walking off; call and recall
  (wounds carry, mend in the relic); a spirit dying (gone, name on the panel, bond to the rest); fusion preview on the
  panel (Fabled); mantle and dying in it (Mythic); with two allowed out, cast calls the second and sneak-cast calls both
  back. **Known gaps:** spirits use the Facsimile renderer with a tint, not translucency; no Smith's Guide page yet.
  Not playtested.

## rf448: the Patron, cornerstone 16 (relic-powers/cornerstone-rites-ideas-2.md; Jams approved 2026-10-19)
- Design: DESIGN.md "The Patron, a cornerstone rite". Core: `core/patron/` (PatronKind, Pact, PatronRequest,
  PatronSpec, PatronPanel), `core/rite/PatronRite`, `core/axis/PatronEntries` (beseech, offering, invocation,
  faithful, appended last in DefaultAxisPool). Game: `patron/PatronService` (handler, events, tick).
- Defaults picked where the spec forked: six patrons (the three named plus Ash Tyrant, Green Crone, Hungering Dark);
  added a `beseech` delivery so the boon has a cast; pure passives get a fatal trigger; gifts are vanilla effects;
  the Mythic call is a big thrall (reuses ThrallService); the pact lives on the relic stack like the ossuary.
  Not wired yet: Bargains, Vows, Research/Titles deeds and Ledger errands (the spec's "reuses").
- **Verified:** `PatronTest` (14) and the whole suite pass (one test needs a Maven jar the sandbox lacks, as before); whole mod compiles (`tools/compile_check.sh`). **Check in game:**
  a beseech relic's G page, kill liked mobs and offer items, beseech, petition and finish a deed (gift shows on the
  page and as an effect), break a fast, let a deed run out, the Mythic call, an offering bolt, a faithful relic.

## rf449: the Exosuit, a cornerstone rite (cornerstone idea 8)
- Rite `core/rite/ExosuitRite` (from Rare, only on the `exosuit` delivery): rank, rack 4/6/8 (+1 alone), power
  1 + 0.1/step (+0.1 alone, ±0.05), vent 3 + step (+1 alone), Mythic mode siege or phantom, light from `light_frame`.
  Spec `core/exo/ExoSpec`; numbers in `core/exo/ExoRules` (Loadout, Weapon, share/heat by mode).
- Frame `core/exo/ExoFrame` (rack of `ModuleStack` + slot fitting, JSON on the relic stack under `RelicExoFrame`),
  slots `ExoSlot`, modules `ExoModule` (colour, weapon, minimum suit rank, slots). Panel page `core/exo/ExoPanel`
  (rack choice, Load, Eject, a cycle per slot, suit summary and volley-heat gauge).
- Runtime `exo/Exosuits` (handler registered in RiteRuntime; `press` hooked into CastingService after SiegeEngine):
  deploy/stow, CastBindings FIRE (CAST, when armed) and STOW (SNEAK_CAST, CAST), Heat through `Resources.gain` and
  the core's resource spend, attributes (armour, toughness, speed, knockback in siege; UUIDs 6b1f9a7e-...301-304),
  mayfly thrusters with heat debt, servos jump/fall, drone heals, blade on outgoing hits, frontal shield on incoming,
  beam (`Targeting.alongRay`) and missiles (`RelicProjectile.launchArms`), siege/phantom by crouching still 20 ticks.
  `ResourceRules.uses` shows Heat on the HUD for an exosuit relic. `self: suited` condition (Conditions, RuleFacts).
- Items `exo/ExoRegistry` (own DeferredRegister): `exo_module` (NBT `ExoModule`, model by `relicforge:module`
  property), `exo_schematic` (shapeless recipe). Hearth: one schematic + 3 metal = JobKind.MODULE (HearthPlan,
  WorkshopService, anvil pattern = module; `JobKind.patternKey`).
- Client: `ExoPacket` (protocol 87) to trackers; `client/exo/ClientExo`, `ExoDraw`, `ExoLayer` (player skins),
  first person on RenderArmEvent. Item models `tools/gen_exo_items.py`; previews `tools/exo_preview.py` with
  `ExoPreviewDump` (test sources); stills in /mnt/project-files/relic-powers/exosuit/.
- Demos `exosuit`, `exosuit_light`, `afterburner`. Tests `ExoTest` (7). Not playtested.

## rf450: the Grove cornerstone (a garden that fights)
- Jams approved idea 14 of /mnt/project-files/relic-powers/cornerstone-rites-ideas-2.md. DESIGN.md "The Grove" has the
  numbers. Defaults picked where the spec forked: plants are entities drawn from vanilla block models (not real blocks,
  so no griefing or claim trouble beyond a place check); crossing costs one XP level; the World Tree is raised from the
  panel; wild seeds come from cutting plant blocks or slaying creatures; the root road is sneak-cast near your plants.
- Core: `core/grove` (Species, Seed, Crossing, SeedLibrary, WildSeeds, GroveSpec, GrovePanel), `core/rite/GroveRite`
  (registered in `Rites`). `GroveTest` covers seeds, crossing, the library, wild seeds, growth, tiers, bindings, the page
  and its lang.
- Game: `grove/GroveContent` (entity `relicforge:grove_plant`, own register, called from `RelicForge`), `GrovePlant`,
  `GroveService` (RiteHandler in `RiteRuntime`, events for wild seeds and seedling marks), `GroveSavedData`
  (`relicforge_groves`). Client: `client/grove/GrovePlantRenderer` (+ its own renderer registration).
- Entries in `DefaultAxisPool.grove`: delivery `sow`, payload `seedling` (`plant_seed`), motif `overgrowth`
  (`tend_grove`), modifier `fast_bloom`; both primitives are player-only for bearers. Demo relic `sow`.
- **Check in game:** plant with a sow relic and watch it grow (G picks the seed; `/time add` doesn't speed growth, game
  ticks do); a thornwall blocks mobs; pods turn and spit; a ward oak stops skeleton arrows; cross at Fabled; raise the
  World Tree at Mythic and take the root road; break grass in a desert with a Grove relic on until a cactus seed turns
  up. Not playtested.

## rf451: Contagion, a plague you design (cornerstone idea 20)
- Spec: `/mnt/project-files/relic-powers/cornerstone-rites-ideas-2.md` section 20 (Jams approved it 2026-10-19).
- Core: `core/rite/ContagionRite` (kind `contagion`, Rare up; cast, hit, kill, marked triggers; affinity corrosive 4,
  verdant 2, necrotic 2; alone: hosts x1.5, +10 s, one more symptom, a better way to spread, points x1.5),
  `core/plague/PlagueRules` (every number, who can catch it), `Strain` (tiers, points, count, pandemic; encode/decode),
  `StrainPanel` (the panel's Strain page and its changes). Tests: `ContagionTest`.
- Runtime: `plague/ContagionService` (handler, hosts in memory, one pulse a second staggered by entity id, LivingHurt for
  touch and blood, LivingDeath for blood and outbreak bursts, Blightward cures on the next pulse), `plague/StrainBook`
  (SavedData `relicforge_strains`, per owner and relic seed). Game rule `relicforgeContagionPeople` (off): players (where
  PvP allows) and villagers only catch it when on. Owner, allies, pets, thralls and servants never.
- Entries: delivery `sow_plague` (Rare, cast sows, sneak-cast flares, CastBindings `contagion.sow`/`contagion.flare`),
  payload `patient_zero` (Rare, primitive `infect`), motif `outbreak`, modifier `dormant` (both need `rite:contagion`).
  Demo relic `contagion`. Player-only (`RiteRuntime.PLAYER_ONLY`; a bearer's contagion does nothing).
- Defaults picked where the spec forked: symptom damage has no attacker (sick mobs don't hunt you; `setLastHurtByPlayer`
  keeps the kill), infections are in memory only (a restart or unloaded chunk ends them), an outbreak ends when its owner
  logs out, Rare strains are fixed. Not playtested.

## rf452: Umbral, a cornerstone rite (cornerstone idea 12, living in shadows)
- Pitch: Jams approved idea 12 of `/mnt/project-files/relic-powers/cornerstone-rites-ideas-2.md` (2026-10-19). Full
  description in DESIGN.md "Umbral".
- Core: `core/rite/UmbralRite` (tiers, alone bonus, affinity shadow 4 / void 2 / psychic 1, the presses),
  `core/umbral/UmbralSpec` (numbers, connected darkness, swallowing, bonds), `ShadowHold` (stacks and creatures, JSON on
  the stack under `RelicShadowHold`), `ShadowHoldPanel` (the G page). Test: `UmbralTest`.
- Server: `umbral/UmbralService` is the rite handler, sinking (player tick, the vanish packet hides the player whole),
  coming up behind, the ambush (`LivingHurtEvent`), swallowing (the creature saved whole, then discarded), servants
  (`DominionService.bind`, own pets unbound; death cancelled and sent back wounded; kills deepen the bond), nightfall and
  eclipse patches, and the shadow_bind mark. `RiteRuntime.PLAYER_ONLY` gains umbral.
- Entries (appended last in `DefaultAxisPool.umbral`): delivery `umbral` (Rare, rite_cast; the id `shadow_step` was
  already a payload), payload `shadow_bind`, motif `nightfall`, modifier `deep_shadow`. Shipped data re-exported.
  Demos: `umbral`, `umbral_eclipse`, `shadow_bind`, `nightfall`.
- Defaults picked where the spec forked: coming up needs the creature in sight (the darkness between is sampled along
  the straight line, not pathed round corners); the servant look is ink particles at the feet (no recoloured model);
  the eclipse is Darkness on foes plus lost targets (no real lighting change).
- `FloorStockTest.generateWithPlacesExactlyThatOneEntry` (report_card) fails on master too before this merge; not this
  change's.
- Not playtested. Watch: the light threshold outdoors at night (sky light dims to 4 under a clear night), whether 1.5
  blocks of notice is too safe, servants that were sitting pets, and creatures with large saved data.

## rf453: Fortune, a luck cornerstone (cornerstone 18, Jams approved 2026-10-19)
- Spec: project file `relic-powers/cornerstone-rites-ideas-2.md` section 18. Design and numbers: DESIGN.md "Fortune".
- Core: `core/rite/FortuneRite` (kind `fortune`, from Rare, any relic fits; radiance 2, psychic/void/metal 1 affinity;
  cast through `roll_the_bones`, else kill-fed), `core/fortune/Charm` (six charms, tin/silver/gold by copies),
  `FortuneSpec` (rite params), `Fortune` (state on the stack: luck, debt, case, slots, borrow, rerolls; bend, gain,
  misfortune, charm finds), `FortunePanel` (G page). Test `FortuneTest`.
- Server: `rite/FortuneService` (handler, events, jinxes, streaks, wishbone, Mythic shift reroll). Stack tag `RelicFortune`.
  Hooks (one line each): `StatEffects.crit(p, target)` (and `StatEvents`), `RiteRuntime.onHit` and `MotifRuntime.hitPasses`
  (procs), `PayloadApplier` (double-or-nothing toss), `RelicDropModifier` (cat's eye reroll at 3x odds),
  `EffectPrimitives`/`Primitives`/`PowerExplainer` (`jinx` primitive). `RelicGenome.withDormant`,
  `MotifRule.Situation.withRoll` added.
- Entries (`DefaultAxisPool.fortune`, last): delivery `roll_the_bones`, payload `jinx`, motif `double_or_nothing`,
  modifier `loaded_dice`. Shipped JSON regenerated (`ExportShippedData`).
- Defaults picked where the spec forked: Rare bends crits, misses and drops with the three starter charms (2 slots);
  "Fabled charms" read as finding the other three (coin, cat's eye, wishbone) and 3 slots; Mythic 4 slots and one
  shift reroll (needs a full meter, spends it). Debt is paid by luck gained, experience levels (panel, 10 debt a level)
  or passing the curse (sneak-cast). Emblem members are copies, so a Fortune relic inside an emblem doesn't keep its
  luck between core rebuilds (same as the ossuary). Not playtested.

## rf454: Hemomancy, a cornerstone rite (blood instead of Mana)
- Design and numbers: DESIGN.md "Hemomancy". Core `core/hemo/` (`BloodType`, `BloodForm`, `HemoSpec`, `Reservoir`,
  `HemoPanel`) and `core/rite/HemomancyRite` (registered in `Rites`), `HemomancyTest`. Runtime `hemo/Hemomancy` (handler
  registered in `RiteRuntime`: forms, grip, paying, drinking, clotting, wards, the Blood Moon, sovereign Mana) and
  `hemo/BloodPools` (pools in memory, re-sent every second as VfxPacket `BLOOD_POOL`, drawn by `RelicVfx.bloodPool` with
  `Liquids.pool`, which now takes a refreshed pool's new size and colour).
- Hooks: `CastingService` (a hemomancy relic's instant and charged casts call `Hemomancy.pay` instead of spending Mana;
  `Hemomancy.coverMana` tops up any other relic's Mana from blood under a Mythic hemomancy relic), `EffectPrimitives`
  (`exsanguinate`, `blood_burst`, also listed in `Primitives.EFFECTS`), `DefaultAxisPool.hemomancy` (delivery
  `bloodshaping`, payload `exsanguinate`, motif `crimson_tide`, modifier `clotting`; shipped data regenerated),
  `PowerExplainer`, `DemoRelics` (bloodshaping, bloodshaping_mythic, exsanguinate), `RelicItem` hint.
- The id is `bloodshaping` because a `bloodletting` modifier already exists.
- Test in game: the demo relics Bloodshaping (Rare) and the Mythic one in the creative test tab. Not playtested.

## rf455: Release, a cornerstone rite (sealed blade, spirit duels)
- Design: DESIGN.md "Cornerstone: Release"; pitch in `relic-powers/cornerstone-rites-ideas.md` idea 5.
- Core `core/release/`: `ReleaseRules` (all numbers, technique pools, forms by element), `SpiritNames`, `SpiritBond`
  (stages, wins, techniques, picks, rest; JSON on the stack), `SpiritPanel` (page). `core/rite/ReleaseRite`
  (registered in `Rites`; `actions(Press)` for the bindings). Tests: `ReleaseTest` (8).
- MC `release/ReleaseService` (handler: draw, release, techniques, seal, attribute modifiers, Union ally, Spirit Cut and
  Kindred Edge hooks, expiry) and `release/SpiritTrials` (spirit duels on `DuelService`, a HIGHEST death cancel spares
  the challenger, `DuelService.yieldFight` ends the arena). `Doppelganger.makeSpirit(rgb, foe)` (synced light, own
  fight); `DoppelgangerRenderer` draws spirits translucent and tinted. `Martial.fire(ctx, art)` overload. PowerCues
  RELEASE, SEAL, RELEASE_AURA, SPIRIT_CUT.
- Pool: delivery `release`, modifiers `quick_release`/`sustained_release`, motif `kindred_edge` (the spec's
  "resonance" id was taken), payload `spirit_cut` (effects `spirit_cut`, `resonate`); `DefaultAxisPool.release`, after
  mimicry. Shipped JSON re-exported. Player-only for bearers.
- Try it: `/relicforge relic release water mythic`, cast to draw, G for the spirit page, challenge, win, cast with the blade
  in hand to release, sneak-cast to climb. Not playtested.

## rf456: Arcana, a cornerstone rite (a deck of cards)
- Design: DESIGN.md "Cornerstone: Arcana"; pitch in `relic-powers/cornerstone-rites-ideas.md` idea 4.
- Core `core/arcana/`: `Card`, `Suit`, `Deck` (cards, pile, hand; JSON on the stack), `Combo` (hand evaluation,
  jokers), `MajorArcana` (22 majors as composed effects + 3 rule majors), `ArcanaRules` (card effects, element riders,
  flush bonuses, play plan, shard/part cards, starter deck, presses), `ArcanaPanel` (panel page). `core/rite/ArcanaRite`
  (registered in `Rites`). Tests: `ArcanaTest` (14).
- MC `arcana/ArcanaService`: the handler (draw/play/cut through `PressBindings`, hit and kill triggers, panel with the
  pack's shards and parts), `drawFor` behind the new `draw_card` primitive, jokers from equipped `wild_card` relics.
  `client/ArcanaHud` draws the hand. `SpatialCore.markContentsDirty` resyncs the core after a draw so the HUD sees it.
  Panel strips now draw a tile's text colour (`PanelScreen.strip`).
- Pool: delivery `deal`, payload `draw` (projectile/missile only), motif `stacked_deck`, modifier `wild_card`
  (`DefaultAxisPool.arcana`, last). Shipped JSON re-exported. Arcana is player-only for bearer casts.
- Generator: `generateWith` for a motif now favours payloads that give what the motif needs (report_card's stacks),
  so FloorStock's placement test no longer rides on seed luck; BoilerBossTest no longer expects a placed bridge to
  name steam (it deals no damage).
- Try it: `/relicforge relic deal psychic rare`, equip it, cast three times, cast again to play; G builds the deck
  from shards and Facsimile parts in your pack. Not playtested.
- Quality pass: `markContentsDirty` writes emblem members back first (a deck in an emblem showed a stale hand), and the
  client keeps an emblem's picked member when only a member's state changed; a joker pairing a trump no longer plays as
  a trump; a cut on a dry pile shuffles first, and a press with nothing to do (cut with one card, play with no hand) is
  refused before the cast (`ArcanaService.refusal`, nothing spent, reason on the action bar); the HUD stays on screen
  at narrow widths, clears a left-handed offhand slot, says "Sneak-cast: cut" when that's the press, and lets a played
  hand linger a moment with what it made. Demos `deal_fabled`, `deal_mythic`.

## rf457: the Swarm cornerstone (idea 13 of /mnt/project-files/relic-powers/cornerstone-rites-ideas-2.md; Jams approved)
- Rite kind `swarm` (`core/rite/SwarmRite`, Rare up; verdant leans to it most, corrosive, shadow and lightning a little).
  The new `swarm` delivery (Rare, `rite:swarm`) casts it; any other relic that rolls it (affinity, or the `infest`
  payload's binding) sends its swarm after what it hits (trigger hit, chance 18-24%, sortie 8-10 s, rests 8 s).
- Pure rules in `core/swarm`: `Colony` (on the relic stack as JSON under `RelicSwarm`: motes, food eaten since the last
  queen, royal jelly, queens, reigning, panel shape and squads), `Queen` (traits venom, armour, speed, light, fury,
  fecund, 1-3; `cross` mixes, a shared trait goes up a level, past the limit the weakest go), `Food` (kills, flowers,
  ore, glowing things, each with its queen traits), `SwarmSpecies` (wasps, sparks, embers, crows, moths, motes by lead
  element; the favourite food is worth double), `SwarmSpec`, `SwarmRules` (presses, sting/loss/flight/shape numbers),
  `SwarmPanel` (the G page), `SwarmLook` (packet codes shared with the client). `SwarmTest` covers them.
- Ranks: Rare one cloud, no queens (cap 24 motes); Fabled shapes (shield, spear, wings), 2 squads, 2 queens of 2 traits
  (cap 40); Mythic scatter, 3 squads, 3 queens of 3 traits (cap 64). Alone: x1.5 motes, x1.2 sting, +1 squad, +1 queen
  slot (Fabled up). `brood` modifier: x1.5 cap, food and jelly. `hive_mind` motif: every sting is the relic's own hit
  (payloads and stacks); otherwise only the first sting on each creature per sortie is.
- Presses (`SwarmRules.actions`, through CastBindings): home, cast sends the next squad where you aim (a cast), sneak-cast
  takes the panel's shape (a cast); out, cast redirects them (free once all are out), sneak-cast calls them back (free);
  shaped, cast uses the shape and sneak-cast lets it go (free). `CastingService` runs the free ones before the cooldown.
- Runtime `swarm/SwarmService`: squads fly server side (home circling you and guarding within 3.5 blocks at half sting;
  out stinging their target and what fights you nearby; an idle squad grazes small and tall flowers, coal, copper,
  redstone, quartz and nether gold ore (down to stone), glow lichen, glow berries and amethyst buds, through
  `Casters.mayEdit`). Kills by the owner feed every swarm they keep (bosses 5 bites). Shield: 25-60% of each blow, a mote
  per 3 damage taken, swats projectiles. Spear: hurled through a line (`Targeting.alongRay`), the cloud stays out where it
  lands. Wings: slow fall, cast beats you upward. Scatter (Mythic): flight, invisibility, blows cost motes instead of
  health (`LivingAttackEvent` cancelled), back together under 15% of the cap; flight is put back as it was.
- `infest` payload (primitive `infest`): a nest in what it hits hatches a brood when it dies (x1.5) or after its seconds;
  the brood stings round it 8 s, then joins its layer's colony. Game rule `relicforgeSwarmSpreads` (off): no nests in
  players or villagers, and no squad or brood picks one out by itself (sent straight at a player, PvP rules apply).
- Client `client/vfx/SwarmFx`: every mote simulated (springs to its place in the cloud) and drawn as a tiny model: wasps
  striped with blurred wings, crows flapping, moths with soft wings and a halo, sparks/embers/motes as glowing specks
  with trails. Home and shaped clouds are placed from the owner every frame (shell, lance at the hand, beating wings,
  scattered whirl). VfxPacket kinds `SWARM` (state every 4 ticks) and `SWARM_FX` (moments).
- Demos: `swarm`, `swarm_fabled`, `swarm_mythic`, `infest`. Lang under `rite.relicforge.swarm.*`, `panel.relicforge.swarm.*`,
  `swarm.relicforge.*`, `message.relicforge.swarm.*`. Defaults I picked where the spec forked: grazing ore takes only the
  cheap ores (never iron, gold, diamond...); shapes are the swarm delivery's only. Not playtested.

## rf458: Looking-Glass, the mirror world (cornerstone rite)
- Spec: /mnt/project-files/relic-powers/cornerstone-rites-ideas-2.md, idea 11 (Jams approved 2026-10-19). Full write-up
  in DESIGN.md "Looking-Glass, the mirror world".
- Core: `core/rite/LookingGlassRite` (kind, numbers, explain, names, presses), `core/glass/` (`MirrorSurfaces`,
  `GlassSpec`, `GlassCollection` anchors + trophies, `GlassPanel` the G page). `LookingGlassTest` (9 tests).
- Runtime: `glass/GlassService` (handler, the in-glass side, pulls, traps, trophies, decoys, reflect payload, every
  event that keeps the sides apart), `glass/GlassPacket` (protocol 88), `glass/TrappedReflectionItem` (+
  `ModItems.TRAPPED_REFLECTION`, art from `tools/gen_looking_glass.py`). `PayloadApplier.applyTo` skips targets across
  the glass. Client: `client/glass/ClientGlass` (hides what's in the glass from outside, silver flakes off half-in
  creatures), `client/glass/GlassShader` (post chain `looking_glass`), client setting `lookingGlassFlip`.
- Entries: delivery `looking_glass` (Rare), payload `reflect` (primitive `reflect`), motif `through_the_glass`,
  modifier `silvered` (all in `DefaultAxisPool.lookingGlass`, last). Demos `looking_glass`, `looking_glass_mythic`,
  `reflect`.
- Defaults picked where the spec forked: the mirror world is a side of the real world (not a copied dimension);
  anchors are shards left from the panel beside a mirror (no shard item); trapping kills the foe at your hand (loot
  drops) and keeps its reflection; a decoy is the creature itself, frozen and silent.
- **Check in game:** step in beside glass/ice/still water/polished stone; mobs lose you, can't hit you; other players
  see only your shadow; the flipped silver screen (and lookingGlassFlip off); step out beside another surface; time up;
  anchors on the panel and sneak-cast out at home; Fabled pull, fight, trophy, decoy lures mobs; Mythic trap under half
  health, boss item; reflect payload slows and sheds silver; through_the_glass relic hits land from inside. Not
  playtested.

## rf459: Transmutation, a cornerstone rite (clap the ground into what you drew)
Idea 3 of the 2026-10-19 cornerstone pitch (/mnt/project-files/relic-powers/cornerstone-rites-ideas.md), built to the
necromancy/fold pattern: a collection shaped over time, a panel page, supporting entries, Mythic changing the rules.
- Core `core/transmute`: `Ground` (what a block is: stone, earth, sand, metal, ice, wood, nether, crystal; flesh only
  from the exchange motif; `classify` by id and tags, `madeAs`: sand rises as glass, other falling blocks firm),
  `Shape` (spear, wall, pillar from Rare; lance, cannon, dome from Fabled; petrify, rebuild forbidden at Mythic; sizes
  1-3, `cost` in blocks of ground), `Plan` (cells in the circle's frame, rise delays, `truncate` for thin ground,
  harvest order), `CircleBook` (on the relic stack as NBT `relicforge_circles`: known shapes, drawn circles with one
  ready, insight, codex of grounds worked, tolls taken), `Toll` (arm: -15% attack speed, leg: -10% speed, heart: -2
  hearts, while the relic sits in the core), `TransmuteSpec`, `TransmutePanel` (page "circles": draw each circle's
  shape, size and near/far, make one ready, learn shapes for insight, codex).
- Rite `core.rite.TransmutationRite` (from Rare): cast trigger on the new delivery `transmute`; by affinity (earth,
  force, ice) a hit trigger on other relics (chance, 8 s rest, 0.7 power). Slots 2/3/4 (+1 alone), size cap 2/3/3,
  starting insight 0/3/8. Insight: +2 a new ground, +3 at 12 uses (mastered: shapes hit 1.25x), +1 a kill by a shape.
- Server `transmute/TransmuteService`: clap (8 ticks, no clap with circleless; needs the ground under you), the circle
  opens round you or crawls out to your aim, takes ground (Earthworks: claims hold, top layer ring by ring then the
  layer under it, never under the shape, you or its target), the shape rises from exactly those blocks (CONJURE_RISE)
  and stands the rite's seconds, then crumbles and the ground regrows. Shape blocks never drop: breaking or blowing one
  up just removes it, and a server stopping puts every shape back into its ground. At most 4 shapes per player. The
  ground bites (`bite`): sand shreds, ice slows, nether burns, wood roots, earth heaves, crystal glows, metal hits 1.4x.
  Sneak-cast readies the next circle for free (`CastingService` -> `TransmuteService.next`); `refusal` stops a cast
  with no circle, off the ground or with nobody to petrify before it's paid for. Creature bearers raise spikes instead.
- Supporting entries (end of `DefaultAxisPool`, shipped data re-exported, so later `order` numbers moved): delivery
  `transmute`, motif `exchange` (Fabled; short ground is bled from the nearest enemy as blood blocks, conjured ramparts
  that melt by themselves), modifier `circleless` (Rare; no clap, works airborne, +4 reach), payload `deconstruct`
  (effect `deconstruct`: a mob's armour piece falls off as a little of its material, a player's pieces lose 10%
  durability; teaches a transmuting relic's book). Both rite-only entries require `rite:transmutation`.
- VFX kind `TRANSMUTE` (protocol 85): `client/vfx/TransmuteFx` chalks two rings and a hexagram in the ground's colour,
  then flares and jets dust when the ground answers. Demos `transmute`, `transmute_mythic`. Tests: `TransmuteTest` (11).
- Not playtested. Known gaps: pistons can still push a shape's blocks; Petrify's shell is sized for creatures up to a
  block wide.

## rf460: Sonance, a cornerstone rite (sound and frequency, cornerstone idea 17)
- Pitch: Jams approved idea 17 of `/mnt/project-files/relic-powers/cornerstone-rites-ideas-2.md` (2026-10-19). Built on
  the fold/necromancy pattern: a rite kind, a collection shaped on the relic (the tuning library), a panel page (G),
  companion entries, and Rare/Fabled/Mythic tiers. Full description in DESIGN.md "Sonance".
- Core: `core/rite/SonanceRite` (tiers, alone bonus, perfect pitch, echo, press actions; affinity sound 8 (looked up by
  name: sound is a data element like psychic), metal 1, earth 1), `core/sonance/Notes` (every kind's note from its id,
  names, pitch, harmony and chord power), `Tuning`, `TuningLibrary` (learned, hearing, chord, resonance; JSON on the
  stack under `RelicTunings`), `TuningPanel` (the G page), `SonanceEntries` (the axis entries). Test: `SonanceTest`.
- Server: `sonance/SonanceService` is the rite handler (ping, strike, world's note, ring), hearing (`LivingHurtEvent`:
  any creature an equipped Sonance relic's bearer hurts), waves drawn as server particle rings and echoes (server tick).
  `RiteRuntime.PLAYER_ONLY` gains sonance. Uses `PressBindings.taken` for ping / strike / world.
- Entries (appended last via `SonanceEntries.add`): delivery `sonar` (Rare, rite_cast), payload `resonate` (binds the
  rite on any relic as a hit ring), motif `echo` and modifier `perfect_pitch` (both need the `sonance` tag). Shipped data
  re-exported (orders shift). Demos: `sonar`, `sonar_chord`, `sonar_mythic`, `resonate`.
- Defaults picked where the spec forked: creatures are learned by hurting them (any means) or pinging while looking at
  them, blocks only by pinging while looking at them; 3 hearings per note (1 with perfect pitch); strikes are centred on
  you (not aimed); strike damage is the `sonic` type (armour still counts); block shattering stops at ore hardness (Rare),
  iron-block hardness (Fabled), obsidian (Mythic), never a block entity, and asks `Casters.mayEdit` per block.
- Not playtested. Watch: ping spam (it uses the delivery's normal cooldown), how fast libraries fill, strike damage
  against crowds of one kind, and the world's note's 64-block shatter cap.

## rf461: panel text fits its widgets
- `PanelScreen.fit` draws every widget's text (headings, buttons, cycles, list options and labels, toggles, sliders,
  inputs, gauges, strip tiles) within its plate: as is when it fits, else shrunk down to 0.7x on the same middle line,
  else shrunk and cut with an ellipsis; cut text shows whole as a tooltip on hover. Cycles keep clear of their arrows.
  New widget text should go through `fit`, never a bare `drawString`.
- `PanelLayout.GAUGE` 14 -> 16 so a gauge's label sits inside its bar. Exosuit labels shortened ("Load", "needs %s").
- From Jams's Exosuit panel screenshot (2026-10-19). Not playtested.

## rf462: cornerstone quality and consistency pass (Grove, Arcana, Puppetry in depth; all 18 compared)
- Matrix of all eighteen cornerstones and what is left for Jams: `polish/cornerstone-consistency.md`.
- Shared: `CastingService.stilled` (silence / null zone refusal, also asked by a Nullspace point, a Swarm shape used and
  an Exosuit volley, which ran before it); `Juice.refused(player, why)` for handler refusals (Mimicry, Nullspace,
  Covenant, Patron, Contagion, Umbral, Fortune, Release, Swarm, Looking-Glass now thunk); `ThrallService.keptStack`
  (empty for an emblem's time-locked copy: Umbral won't swallow and Covenant won't bind into one; Fortune uses it).
- Fixes: Covenant's handler no longer reads `isShiftKeyDown`; `Juice.quietly` on Contagion symptoms, Nullspace's
  erasure ticks and the swarm's follow-up stings; banners for Manifest evolving, Mimicry trophies, a new queen, a ground
  mastered; server stop clears Mimicry, Fortune and Sonance state; `RiteRuntime.PLAYER_ONLY` gains Covenant, Exosuit,
  Fortune; PvP: Hemomancy's grip and Transmutation's bites/petrify ask `Allies.pvp`; Looking-Glass never pulls your own
  (`Allies.of`); `Targeting.isValidTarget` lets you hit a Release spirit you challenged (`Doppelganger.foe`).
- Test `CornerstoneBindingsTest` (reachability for every pure cornerstone binding; pins Sonance's and Covenant's shadows).
  Not playtested.
- Emblems: a member's stack is a copy, but `SpatialCore.markAllDirty`/`markContentsDirty` (and save) write it back into
  the emblem, so collections that call them (shadow hold, covenant, ossuary, troupe, deck) last there. Don't refuse a
  cornerstone in an emblem for that reason; `ThrallService.keptStack` only keeps Fortune's luck still.
- `CastingService.stilled` also refuses while Stunned (the Exosuit volley ran before press's stun check).
- Grove refusals go through `Juice.refused(player, why)` like the rest. Verified: whole mod compiles; 1621/1622 core
  tests pass (VersionFeatureTest needs a Maven jar the sandbox lacks, as before). Not playtested.

## rf463: Jams's answers to the cornerstone pass
- A cornerstone press that would do nothing is refused before anything is paid: `RiteHandler.refusal(player, genome,
  rite, action)` (side-effect free), asked once from `CastingService.press` via `RiteRuntime.refusal`. Mimicry, Covenant,
  Patron, Grove, Contagion, Umbral, Fortune, Release, Swarm, Looking-Glass gained refusals; Transmutation/Arcana/Puppetry
  moved theirs in. In-cast checks stay as a safety net. New cornerstones: put press-time refusals in `refusal`.
- Grove plants: your own swings pass through (client `isPickable` is false for the keeper unless sneaking, so sneak to
  look one over), and your and your allies' shots fly through (`GroveKeeping.onImpact`, SKIP_ENTITY).
- Grove plants wither with their relic: `GroveKeeping` counts play time the keeper spends without the relic on them
  (core, inventory, ender chest, emblems); past an hour (`AWAY_LIMIT`) every plant and the tree go, with a banner.
  Away time is saved in `GroveSavedData` ("Away"). Offline time doesn't count.
- Arcana: the panel's "Shuffle everything" is gone (no free redraw); the deck reshuffles only when the pile runs dry.
- Verified: compile ok, 1578/1579 core tests (VersionFeatureTest needs a Maven jar the sandbox lacks). Not playtested.

## rf468: no more texture flicker (z-fighting) on block, item and Facsimile models
Jams saw textures flicker through each other on many blocks, items and mobs (a line vat's contents under its rim). Cause:
two faces in one plane, facing the same way and overlapping, so the depth buffer can't pick one. rf40's checker only
compared elements with the identical rotation and was called by a handful of generators, so 220 models (1540 face
pairs) and Facsimile parts (372 pairs) still fought (49 Facsimile parts).
- `tools/zfight.py` rewritten: faces are compared in block space (element rotation about any origin, rescale,
  blockstate x/y turns), so a tilted spoke flush with an upright one is caught; multipart blockstates are checked part
  against part where their `when`s can hold together; Facsimile parts are checked cube against cube on each bone (they
  draw all six faces). A fighting cluster is fixed in one pass: the biggest face (the body) stays and the rest stack
  out 0.1 px each, smallest on top. Before an element grows its default uvs are written out (fitted onto the texture,
  like rf464's `fit_uvs`), so nothing shifts or bleeds.
- Every generator that writes models runs it on the way out: `zfight.tidy(model)` (gen_backrooms.model and
  gen_blight_blocks.save, so everything built on them, plus the item/boss/archivist/beyond/inside/conjured/armour
  generators) and `zfight.tidy_part(part)` in gen_facsimile. Checked by regenerating every generator in a scratch copy:
  0 fights.
- Test `ModelZFightTest` (models, multipart blockstates, Facsimile bones) fails the build with the list and the fix
  command: `python3 tools/zfight.py` (or `--check` to only report).
- Side fix: the Boiler Rooms saw blade's fourth spoke was turned 67.5 degrees, which Minecraft refuses (only -45..45 in
  22.5 steps), so the model never loaded; it is now the first spoke stood upright and turned back 22.5.
- Not covered: shapes drawn box by box in Java renderers (Exo, Giant figure, VFX helpers) have no data to check.
- Renders: /mnt/project-files/models/zfight/ (magenta = faces that fought). Not playtested.

## rf470: no floating item over upgraded stations

- Jams: the upgraded station's model already shows the tier, so the diamond / netherite ingot that hovered over a
  Tempered or Resonant Hearth and Resonance Altar is gone. `client/workshop/StationGemRenderer` and its two renderer
  registrations are deleted, along with the one-block-tall render boxes on `RelicForgeBlockEntity` and
  `StationBlockEntity`. The `workshop_station` block entity type stays registered (it now draws nothing) so stations
  in existing worlds load without missing-type warnings. Not playtested.

## rf471: the advancements expansion and the ring binder

Jams asked 2026-10-20 for more advancements and a tab with personality ("coffee stained ring binder"); design and
mocks in project files `advancements/` (answers: all A). Not playtested.

- **187 advancements in seven dividers** (was 38 in one tab). `tools/gen_advancements.py` writes them: Workshop
  (`main/root`), Relics and Casting (`main/relic`), Cornerstones (`cornerstones/root`), Field Notes (`main/facsimile`),
  Personnel File (`main/backrooms`), the Ledger (`main/ichor`) and Beyond the Wall (`main/the_wall`, hidden, so the
  divider only shows once someone reaches the wall). The old 38 keep their `main/` ids (GuideContent unlocks and
  Research deeds key on them); only parents moved. New ids are `<divider>/<name>`, lang keys
  `advancements.relicforge.<divider>.<name>`. The generator now rewrites its own changed lang values in place.
- **Code grants:** `CodeAdvancements.award(player, "<divider>/<name>")` (bare name = `main/`), plus
  `award(player, id, criterion)` for Arsenal's conjured forms and To Go's splash/oil. About 110 call sites, one line each,
  in the systems' own services (grep `CodeAdvancements.award`). `CodeAdvancements.onEarn` grants the counted ones:
  Card Catalogue (6 rites), Polymath (all 20 rites) and Stain Remover (every other Relic Forge advancement).
  Resonant-all keeps per-player station ids in persistent data (`relicforge_resonant_stations`, from now on only).
- **Corrected while hooking** (the design's guesses vs what the code does): several cornerstone Mythic moves (fold sews a
  second room, puppet from a boss, nullspace erasure, Manifest Requiem, Covenant mantle, Exosuit siege/cloak, World Tree,
  Pandemic, shift reroll, Blood Moon, Union, a major card, Scatter, the world's note); levels are Assimilation levels;
  "regrow" is coming back to moved rooms. Dropped as undetectable: awl panel rune, "hold a signature" (every relic has
  one), "die to your own relic", "close a Breach from inside" (now Extraction: leave the Annex with a haul).
- **The binder** (`client/advancement/`): `BinderEvents` opens vanilla's advancements screen as `BinderScreen` (only the
  exact vanilla class, so a replacement screen mod wins) and swaps our advancement toasts for `BinderToast`.
  `BinderScreen` shadows vanilla's listener callbacks to keep its own model and draws the whole window itself while one
  of our dividers is selected: per-divider paper, coffee rings / doodles / pencil margin notes that appear as the
  divider fills, ink and pencil lines, index-card / stamp / gold-seal frames with red ticks, ghosted icons, a sticky-note
  hover with tally progress, the board with rings and a typed label, divider tabs (rotated on the side rows). Other tabs
  stay vanilla; with more than 26 tabs (vanilla pages them) it steps aside. Redacted pages (Beyond the Wall, jokes) are
  black bars until earned (`assets/relicforge/binder.json`). Textures: `tools/gen_binder_textures.py`. Client setting
  `advancementBinder` turns it off. No mixins (the build has no refmap set up), no private vanilla state except the
  toast's advancement field, found by type.

## rf473: Backrooms Overtime and leaner Backrooms loot

Jams asked 2026-10-21: the Backrooms were too rewarding; Facsimiles should get more dangerous the longer players stay, and
the loot should come down across the board. Design and numbers in project files
`backrooms/rebalance/backrooms-rebalance-design.md` (answers O1-O12, all A). Not playtested.

- **Before:** Backrooms Facsimiles never went through rf382 level scaling (spawned with a direct `finalizeSpawn`, which
  skips Forge's FinalizeSpawn event); a kill paid ~165 Assimilation XP (level 10 in ~16 kills) and dropped its relic 85%
  of the time; a Department Head rematch netted +1 material and a Rare relic.
- **Overtime** (`core/backrooms/Overtime` rules, `backrooms/OvertimeClock` runtime): a per-player clock in persistent
  data (`relicforge_overtime`: Ticks, Seen = overworld game time), counted every 20 ticks inside any Backrooms level
  (Abyss too; not creative). Out of the Backrooms it drains at 2x, worked out lazily on the next count. Death wipes it
  (PlayerEvent.Clone). Shifts at 10/20/35/50 minutes: Clocked in, Late, After hours, Night shift, Lights out.
- **Per shift** (each Facsimile is made for the player it spawns near and tagged `relicforge_overtime_shift`):
  level via `MobLevels.preset` before it's armed (`Overtime.mobLevel`: rf382 trail, trail+4, own level, +4, +8; never
  easier than the shift before; capped at `MobScaling.CEILING` = 52, the only way past `MAX_LEVEL` 44); kept near 2/3 up
  to 4/6 (lit/dark); spawn beat 10 s down to 4 s (BackroomsEvents now looks every 20 ticks); 14-28 blocks from After
  hours; elites up to 50% (`Settings.withEliteChance`); cast cooldowns x0.85 from After hours (`castCooldownScale`);
  damage +15%/+30% at Night shift/Lights out (`OvertimeClock.onHurt`, the first mob damage raise anywhere); pairs (50%)
  and the player's own face (35%/60%, `Facsimile.wearFace` swaps in the borrowed head) from Night shift; a 3% Mutant
  (`turnMutant`, the deep-spawn swap) at Lights out. Department Heads and lairs are untouched.
- **Tells, no text:** the server puts lit panels round the player out every 2 s (1/2/4/8 of them, a flicker up to half a
  minute: `FluorescentPanelBlock.blackout`; a steady panel's scheduled tick relights it). `OvertimePacket` tells the
  client its shift; `client/backrooms/OvertimeClient` eases the hum louder then flat (HumVolume, still under
  `backroomsHum`), pulls the fog in and colder, plays steps crossing empty rooms, doors and the distant sound from After
  hours, and the Lights out sting once (`backrooms.lights_out`, `tools/gen_backrooms_overtime.py`). A torn timesheet page
  in the loose pages (`TornPage.overtime`).
- **Loot inside (flat whatever the shift, O8A):** Assimilation XP for any kill x0.4 (StatEvents); bearer relic drops
  35% first / 15% extra (BearerEvents.onDrops); Facsimile parts each kept 60% (`OvertimeClock.onDrops`, any
  `facsimile_*` item); no distance bonus on Facsimile relic rarity inside; Lost Property 4% per half minute, Rare 10%.
  Department Heads and the Leviathan: each player's first kill of each pays as before (kept data
  `relicforge_heads_let_go`, survives death; earlier kills don't count, so everyone's next kill is a "first"); a rematch
  leaves 1 material and one relic to the top damager, a rank under the Head's own (25% its own).
- **Test:** `/relicforge backrooms overtime [set <minutes>]`. OvertimeTest; MobScalingTest's cap check now uses CEILING.
- Not done from the design: ceiling ambushes more often at Night shift (no simple knob in FacsimileClimbing).

## rf476: beams held on, as wide as they hit

Jams (2026-10-21): beams and beam-derived attacks pulsed and looked "dinky"; make them continuous, wider by damage, and
shake the view while channelling a particularly strong one. Not playtested. Preview: `tools/beam_preview.py OUT_DIR`
(project files `relic-vfx/beams/beams_before_after.gif`).
- **Numbers:** `core/visual/BeamLook` (BeamLookTest). Power = damage per second for a channel
  (`channelPower(damage, intensity, pulseTicks)`), damage per hit for a one-off. Width grows with the root of power
  (Common base 15/s ~0.53, Mythic 110/s ~1.05, capped 2.0); square "pressure frames" run down beams from 40/s (up to 6);
  the caster's view rumbles from 60/s up (`channelShake`, cap 0.35), heavy one-off rays kick from 80 (`rayKick`).
- **Held beams:** channel pulses (Targeting's BEAM shape while sustained, players and bearer mobs alike) now send
  `VfxPacket.Kind.HELD_BEAM` (`Visuals.heldBeam`: radius = `BeamLook.pack(power, index, style)`, strength = caster id).
  `client/vfx/HeldBeams` keeps one beam per caster + relic + target index as a `WorldFx.Shape`: it follows the caster's
  aim every frame (index 0 runs down the look for the server's last length; extra targets bend to theirs; an
  afterimage's beam is DETACHED and stays put), flares wide when lit and settles, wobbles slightly, swells out of the
  hand, and thins out 7 ticks after the last pulse (`HOLD_TICKS`, `FADE_TICKS`). Per tick it streams element motes,
  spits debris at the contact (scorch decals on blocks), hums (beacon ambient, lower for heavier) and shakes the
  caster's view (and anyone within 10 blocks of where it lands) through `ScreenFx.shake`, so the screenEffects setting
  scales it. In first person the hand glare is cut to 30% and the swell is longer so a big beam doesn't white out the
  screen. The searing lance / sodium lamp look is the SEARING style (white core, haze, molten drips) instead of
  per-pulse `DeliveryLooks.searing` (still there for any other caller).
- **One-off rays:** hitscan rays from Targeting (`Visuals.ray`), the Exosuit beam module and the blood lance now send
  their damage as the packet radius; `RelicVfx.line` sizes them by `BeamLook.rayWidth`, adds a white-hot core and a
  muzzle kick for heavy ones. Radius 0 (every other `Visuals.line` caller: joins, tethers, chains) draws as before.
- Not changed: railshot (`DeliveryLooks.rail`, its own look), chain hops (ARC_HOP cue), Blight/boss beams.

## rf479: character sheet rework

Jams (2026-10-22): mild rework of the J sheet, more specific numbers, and points to spend that don't run into the XP
numbers (they overlapped at 3104 points); bring it up to the Sub-space Pocket's standard. Not playtested.
- **Drawing moved to core:** `core/ui/CharacterSheetArt` draws the whole sheet on a guide `Canvas` (window 360x224);
  `CharacterScreen` only builds its `Sheet` (attrs, `StatSheet` lines, real pool values from the player's attributes),
  handles clicks via `plusAt`/`coreButton`, and draws tooltips. Preview: `tools/ui_preview/CharacterPreview.java`
  draws the same class (args `out.png scale unspent [mx my] [scroll] [shift]`; stills in project files
  `character-sheet/`). `CharacterSheetTest` checks number formatting and that every drawn key is in en_us.
- **Left:** XP percent and `into / need` under the bar; points to spend on their own plaque (gem, label, count with
  thousands separators, shrinks before it could overflow, pulses while lit); attribute plates show the total, with
  "N spent +M gear" under the name when gear adds anything; hovering a lit + previews "+1" (or +5 with shift).
- **Right:** stats in Offence / Recovery / Defence / Elements groups; Max Mana/Stamina show the real pool (bonus beside
  it), regen shows per second (2.4/s, bonus % beside it), health regen as /s, knockback resistance as %; soft-capped
  stats draw their value in gold. Hovering an attribute (or its +) marks every stat it feeds and shows what a point
  adds. Numbers keep two places under 10, one under 100 (`CharacterSheetArt.num`). The "hover a stat" hint is gone.

## rf482: a dead Hive's chitin comes down with it

Jams (2026-10-22): when a Hive is destroyed, all the chitin it grew goes with the rest of its structures. Not playtested.
- **Footings and fills:** `HiveWorks.collapse` now queues each Work's `Part.FILL` cells too (rf275 footings/skirts and
  terrace fills over dips), behind the built cells so they come down last, top first. An Apex that regrows into a new
  shape also drops the old shape's fills it no longer stands on (`regrow`).
- **Chamber:** cave Hives (`Hive.chambered`, saved; older saves count as chambered unless in an outpost level) put their
  chamber's chitin and comb back as rock (`Hives.refilling`, `rock()`: stone/deepslate, netherrack, else air) once the
  receding queue is empty, so the hall stays a cave and its Hold's shaft still opens into it.
- **Ownership:** cells any living Hive within 256 blocks still uses (`HiveWorks.othersCells`, plus nearby chambers) are
  left alone, and neither queue ever takes a block in `PlacedBlocks` (player-set chitin stays). Both queues share the
  old 12 blocks a tick, so a big Hive's footings take some seconds to go.
- Not touched: Hold floors (they stay as dungeons) and taken places' transmuted blocks (Takeovers).

## rf484: the slipstream loops instead of running into the wall

Jams (2026-10-22): a Staff Key slipstream out of the Backrooms threw them far out to the wall and past it; their idea
was Backrooms at 1/8 the overworld that loop. Done on the map, not the world: `core/backrooms/SlipMap.loop` wraps the
landing (way in + 8x drift) inside the dome's safe radius (`Dome.radius() - WALL_MARGIN`), so a walk past the edge
comes in from the opposite edge on the same line, heading the same way; a whole lap (2x the radius) comes back to the
start. A way in already past the safe radius (the apron) is pulled straight in. The Backrooms themselves are untouched
(still infinite, still shuffle). `SlipMapTest`. Not playtested; the exact way Jams landed beyond the wall is not pinned
down (rf380's clamp already kept landings ~196 blocks inside), see the thread for the questions asked.

## rf485: Department Heads (and the Backrooms) read the fight, not the build

Jams (2026-10-22): competent builds trivialise even boss fights; Department Heads were the ones played and all were
trivialised. Design and answers D1-D8 (all A): `/mnt/project-files/difficulty/build-aware-difficulty.md`. Nothing reads
what a player carries; everything below only fires while a fight is being won faster than its pace, so a slow or new
player meets the Heads and the Backrooms as before. Not playtested.
- **Rules:** `core/fight/FightRead` (pace, pressure, plating, adaptation, tactic habits, writ, report, save/load) and
  `ControlShrug` (two holds land, the third inside 8 s is shrugged and it stays free 6 s). `FightReadTest`.
- **Level trail (D2A):** `DepartmentHead.summon` presets rf382's level from the players near it (`MobLevels.measure`),
  so lairs and Requisitions trail the party like any mob (health x2.1, 13% cut at the top); it stays in the
  `no_level_scaling` tag so nothing else measures it.
- **Pace:** `FightRead.paceSeconds(sheet health)`, 45 s (Lobby 240) to 90 s (Library 500). Pressure 0-1 = how far the
  lost bar share is ahead of elapsed/pace, full at 25% ahead.
- **Stage lines (D3A):** `HeadFight.gate` after every blow: health can't pass the next `Mutant.THRESHOLDS` line until it
  has changed (while changing, the next line holds). Overflow is lost (logged as "stage lines").
- **Plating (D4A):** grows 8% of max a second under full pressure, at most 20%; takes 60% of each blow; anything but
  the element it's hardened against breaks it twice as fast; fades 3%/s off pace. Grey grit and anvil clanks; a burst
  and a breaking-door crack when it goes.
- **Adaptation (D5A, D6A):** the element ("physical" for plain harm, `StatEffects.elementOf`) doing over half the
  recent harm (fades 7%/s) is cut up to 35%, reached in 12 s at full pressure, lost over 24 s off pace; a new dominant
  element halves it. A ring of the element's colour about it; a shield thud on cut blows.
- **Answers (D5A):** once a second it samples fliers (`FlightService`, elytra, creative-style flying, 3+ blocks up),
  anyone over 10 blocks off, and player-owned summons/tames in reach. A habit (share over 0.5) is answered under
  pressure, each at most every 15 s, with a 24-tick tell (rings under fliers / a rope to the far one / a ring of floor):
  AIR pulls fliers down and ends their flight, RANGE reels the farthest in, SUMMONS sweeps 35% of their max health.
  Control chains: `FightHabits.onApplicable` (HIGH, before ControlResistance) asks `HeadFight.letHold`.
- **Formal Complaint (D7A):** `item/ComplaintItem` (`formal_complaint`, model in `tools/gen_backrooms_boss_items.py`),
  shapeless: 2 paper, ink sac, red dye, any `relicforge:head_materials`. Used on a Head before it's been hurt
  (`DepartmentHead.mobInteract`; refused with a villager "no" after): pace x1/0.65, plating cap x1.5, adaptation and
  answers 1/0.65 quicker; pays +1 material and one more relic of its rank to the top damager. Kept through resets.
- **Fight report (D8):** every Head kill or reset logs `[fight] <title> (<level>, <hp>): let go/reset after Ns (pace),
  peak pressure, harm by element, held back by stage lines / plating / adaptation, answers, shrugs; by player [...]` to
  the server log (`latest.log`). Grep `[fight]` after a playtest to see which Heads still run away.
- **Backrooms (Jams: "apply this same approach to the backrooms difficulty scaling"):** `core/backrooms/Habits` +
  `backrooms/FightHabits`. Each player's heat (player tag `relicforge_habits`, wiped on death) is a running average of
  how far ahead of pace they kill non-Mutant Facsimiles inside (pace: 0.1 s per point of max health, at least 3 s,
  elites x1.5; timed from the player's first blow). Heat speeds their Overtime clock (x1 to x2, `OvertimeClock.tick`);
  Facsimiles made for them (`OvertimeClock.prepare` -> `FightHabits.dress`, tag `relicforge_adapt`) from heat 0.15 cut
  their habitual element (over half their recent harm, half-life 1 min, at least 40 harm) by up to 30%, and from heat
  0.4 shrug control chains. Same tells as the Heads' (colour ring, shield thud, poof).
- Not done: the Leviathan and the overworld bosses don't read fights yet; plating is particles and sounds, not a model
  change on the body.

## rf486: leaving a forging stage counts; the Phoenix Cinder buys a second try

Jams (2026-10-22): pressing Escape during a forging minigame let a player play the stage again and again; make that a
feature, paid for with a rare resource. Not playtested.
- **Leaving counts:** `WorkshopService.open` marks the stage open on the work (`WorkState.open`, NBT `Open`). Closing the
  game without a result (Escape, walking off, the work out of hand, dying) sends `StageLeavePacket`
  (`MinigameScreen.removed` -> `WorkshopScreen.sendLeave`); the server settles it in `abandon`. A work still marked open
  (no leave packet: a logout, a modded client) is settled the same way at the next station it's used on, before
  anything else. A result rejected as too fast (rf310) counts as leaving too, so it's no free try either.
- **Botched:** with no cinder, the stage scores 0 (heat, form, stability), a quench is replayed as left to cool in the
  air, and every rune at the table is broken; the usual actionbar line shows the 0%. Smoke and a dull anvil thunk.
- **Phoenix Cinder** (`phoenix_cinder`, `item/PhoenixCinderItem`, Rare, stacks to 16, model in
  `tools/gen_item_models.py`: a stepped charcoal lump with its core glowing through and a two-block flame): carried in
  the inventory, one burns when the smith leaves a stage, and the stage stays unplayed to try again (fuel again at
  the furnace). Once per stage per work (`WorkState.retried`, NBT `Retried`). No chat: a flame burst and a resonant
  chime at the station. Tooltip only hints ("Some work deserves a second heat").
- **No sure Fabled+:** `Grading.intoFabled` also stops a Perfect forging lifting a work with any retried stage into
  Fabled or Mythic (below Fabled it still promotes). `WorkshopTest.aRetriedWorkNeverRisesIntoFabled`.
- **Source:** chests only, through the chest tiers' new `cinder_chance` (`ChestLoot.rollCinder`, capped at 15% however
  the server scales chest odds): dungeon 2%, treasure 5%, none in common/default chests.

## rf487: leaving an alchemy lab stage counts too

Jams (2026-10-22): close the lab's Escape retry the same way as rf486. Not playtested.
- `BrewState.open`/`retried` (vessel NBT `Open`, `Retried`) as at the forge. `LabService.useStation`/`useAltar` mark the
  stage open and settle a still-open one first; `LabScreen.sendLeave` sends `LabLeavePacket`, and a brew's altar game
  sends the forge's `StageLeavePacket`, which `WorkshopService.leave` hands to `LabService.altarLeave`. A result
  rejected as too fast counts as leaving.
- `LabService.abandon`: a Phoenix Cinder burns (`WorkshopService.burnCinder`, once per stage per brew) and the stage is
  left to replay, else it scores 0 (`WorkshopService.botched` fx; a botched seal bottles a draught).
- `Brewing.grade`: a brew with a retried stage never promotes into Fabled or Mythic (AlchemyTest).

## rf488: Blueprints choose an artifact's base at the anvil

Jams: "a resource called blueprints for deciding base types of items like armor in the forging stage, used from the
player's inventory during the anvil stage." The anvil already picked the kind (chestpiece, greatsword); the base
within it (cloth robe .. heavy warplate, claymore or zweihander) was rolled. Not playtested.
- **Item:** `item/BlueprintItem` (`relicforge:blueprint`, NBT `Base`, stacks to 16 per base), named "<Base> Blueprint",
  tooltip the kind and armour class only. Model `tools/gen_blueprint.py` (blue gridded sheet between two rolls, a cord,
  a plan in white lines). Preview: /mnt/project-files/blueprints/blueprint_model.png.
- **Anvil:** `WorkshopService.patterns(player, ...)` adds `"<kind>/<base>"` options (`core/workshop/Blueprints`) for
  each carried blueprint that fits a kind on offer and the work's rank. `AnvilScreen`: kinds with a blueprint are in
  blueprint blue; picking one asks a second question (its blueprints, or "Leave to chance"). The SHAPE result spends
  one (creative free) and stores `WorkState.base` (`Base` in the workpiece NBT); a work that already took that base
  (anvil replayed after a Phoenix Cinder) doesn't pay twice. `planned()` and `finish()` roll through
  `WorkshopService.artifact`: kind+base, then kind, then anything. Same seed forks, so the table's affix slots still
  line up; rank is untouched (no new route to Fabled, see rf325).
- **Sources:** chest tiers' `blueprint_chance` (common 3%, default 4%, dungeon 6%, treasure 8%); a rule can set its own
  `blueprint_chance` and hold them to one category (`blueprints`): village armourer/weaponsmith/toolsmith chests 30%
  of their trade (they stay excluded for relics). `village/BlueprintTrades`: Journeyman armourer, weaponsmith and
  toolsmith sell one base of their trade, 14 emeralds + paper, 2 uses. Only gear kinds with more than one base are
  drawn (tools: just the awls). Guide: one sentence on the anvil caption.
- Tests: `BlueprintsTest`.

## rf489: every boss reads the fight; its tells are Lodestone

Jams (2026-10-22): "Continue with the implementation across the mod, ensure the particles and VFX are via lodestone and
match the visual quality expected of the mods contents." rf485's Department Head reader is now shared. Not playtested.
- **Shared reader:** `fight/BossFights` (Forge events: LivingHurtEvent LOW = hardening + plating, LivingDamageEvent
  LOWEST = stage lines, MobEffectEvent.Applicable HIGH = control shrugs, LivingTickEvent = once-a-second reading and
  answers, LivingDeathEvent = `[fight]` report) and `fight/BossFight` (one boss; state in its persistent data
  `relicforge_fight`, so it survives reloads). `entity/boss/HeadFight` is gone; rf485 saves move over on load.
- **Who, and how** (`BossFights.profile`; pace seconds, stage lines, answers, fighter range):
  Department Head (sheet pace 45-90, Mutant stages, all, its room), Mutant (pace from health, its stages, all),
  Leviathan (150, shared lines, no reel), Hegemon (150, lines, all), Sovereign (90, lines, all), Hive Lord (45, no lines,
  all), Annex Construct (40, no lines, no reel), Archivist guardians (75, lines, all), the Heart (120, no lines, sweeps
  only), Archivist near parts (30, plating and hardening only).
- **Stage lines for bosses without stages:** `FightRead.lineFloor/lineHeld`: a burst stops on 2/3 and 1/3 of max and is
  held 40 ticks before the next line can be reached. Mutants (and so Heads) keep their own via `FightHost.fightFloor`.
- **`FightHost`:** a boss's own say (stage floor, who's fighting it, when it's free to answer, its pace).
  MutantFacsimile and DepartmentHead implement it.
- **VFX:** ten new colour PowerCues (`FIGHT_PLATE`, `_PLATE_HIT`, `_PLATE_BREAK`, `_ADAPT`, `_RESIST`, `_LINE`, `_GROUND`,
  `_REEL`, `_SWEEP`, `_SHRUG`) sent with `Visuals.tinted`, drawn by `client/vfx/FightVfx` from Lodestone sprites
  (SHARD, GLYPH, wisps, sparks, PUFF smoke), `WorldFx` shapes (dome shell, crescents, rings, ground glows, beams) and
  `Rubble` bodies (steel shards, iron plates on a break), sounds client-side. No vanilla particles or server sounds left
  in the fight code. Backrooms Facsimiles hardened by `FightHabits` use the same cues (lighter aura).
- The Formal Complaint still works only on Department Heads (it pays through their loot); filing it now flashes the
  stage-line ring in red.

## rf490: Alloying, artifacts from a clutch of materials

Jams (2026-10-22, design doc "Artifact alloying design", answers 1A-12A with 9A and 11B). Not playtested.
- **Clutch:** two or three different materials in the Hearth, 8 units at most (`core/artifact/Alloying`). The most units
  is the **base metal**: at least 3 and strictly the most (`HearthPlan` problems `alloy_materials`, `alloy_units`,
  `alloy_tie`). The base decides numbers, rank (minors never raise it, so the rf325 Lattice ruling holds), kinds on
  offer (no utility kinds for an alloy), set and repair item. A schematic still takes one material.
- **Leanings:** every material lends its leanings, weighted 0.4 + 0.6 x share/base share (inclusions half), on a
  budget of 1 + 0.1 per minor (`Alloying.weights`, used by `ArtifactProfile`). Minors roll from fork "alloy"/material.
- **Properties (9A):** every material has one (`ArtifactProperty`: stats, modifiers, gear rules; 31 in
  `DefaultAlloys.properties`; Fixtures have none, their set perk is theirs). A pure piece carries its material's, a
  named alloy its own, a plain mix none. Tooltip block in yellow after the implicits.
- **Named alloys (1A, 12A):** 47 recipes in `DefaultAlloys.alloys`, data at `artifact/alloy/<id>.json` (parts with
  material ids or `#set`, share min/max, name, words, tint, property). The most exact match wins. An alloy's word
  replaces the base metal's in the name.
- **The melt (5A):** at the Bellows Furnace each material melts in its own stepped band, lowest melting point first
  (`HeatGame.alloy`, `Alloying.meltOrder`, material number `melt`). The screen colours the band by the melting
  material and stacks their icons by the gauge. A minor melted under 0.4 goes in as inclusions: half weight, and no
  named alloy. Per-phase melts ride in StageResultPacket's strengths.
- **Looks:** the dark parts of the 42 artifact item models are tint layer 2 (`ArtifactColors.alloy`): a named alloy's
  tint, a mix's biggest minor, else the body colour. `tools/gen_artifact_models.py` has `'dark': 2`.
- **Guide (8A):** Artifacts chapter has "Pieces" and "Alloys" sections: an always-there alloying page (`AlloyDemo`)
  and one page per named alloy (`AlloyPage`) waiting on unlock `alloy:<id>`, written in once the player has made it
  (`artifact/AlloyBook`, kept under PERSISTED_NBT_TAG, synced by `AlloyBookPacket` to `client/guide/FoundAlloys`).
  `/relicforge guide unlock` writes them too. Long chapters now draw narrower page dots (`GuideView.dotWidth`).
- **Vellum (11B):** optional `alloy:0`/`alloy:1` and `units:*` lines write an exact alloy (`ArtifactWriting`).
- **Only forged (10A):** loot and drops never make alloys. Tests: `AlloyTest`.

## rf491: the Formal Complaint files itself

Jams (2026-10-22): the complaint should be used automatically when the fight starts if it's in the player's inventory,
not used on the Head beforehand. `DepartmentHead.mobInteract` is gone; on a Head's first blow `BossFight.take` calls
`DepartmentHead.fileComplaint`, which takes one form from whoever struck first, else from anyone else fighting in its
room (creative players never pay), files the writ and plays the red stage-line ring. One per fight; the rest stay in
the inventory for the next. Tooltip updated. Not playtested.

## rf492: Backrooms PvP

Jams (2026-10-22): a small PvP element, in the Backrooms only by server config, kills paid as research by power
disparity. Design `/mnt/project-files/pvp/backrooms-pvp-design.md`, answers P1-P12 all A. Not playtested.
- **Where (P1A, P2A):** `pvp/PvpZones`. Vanilla checks its one switch inside `ServerPlayer.hurt` before any event, so
  with `pvp.backrooms` on the switch is turned on at server start (what server.properties said is kept) and
  `LivingAttackEvent` (HIGHEST) refuses every blow `core/pvp/PvpRules.allowed` doesn't allow. Pets, summons, thralls and
  Manifest spirits count as their owner (`playerBehind`). `Allies.pvp` asks `PvpZones.allowed` and the victim's grace
  too; everything that read `server.isPvpAllowed()` (rune arrays, body arrays, quicksand) asks `PvpZones.pvpIn(level)`;
  quicksand and Facsimile thralls ask `Allies.pvp` instead of `canHarmPlayer`. No mixin (a vanilla target needs a refmap).
- **Lairs:** a `LairBoss` (Heads, the Leviathan) with a player target or hurt in the last 10 s, whose `inRoom` holds
  either player: no PvP there unless `pvp.lairs`. Cached per player per tick.
- **Arrival grace (P10A):** 15 s on arriving on a level (dimension change, respawn, login inside). Blows on it thunk
  (juice `refuse`); hurting a player ends it. `PvpLookPacket` tells the level who is graced and who is Noticed;
  `client/pvp/PvpLooks` makes a graced player drop out of render a few ticks in twenty (an uncaught tube) and sheds red
  dust "ink" off a Noticed one for others within 24 blocks.
- **Standing (P3A):** `core/pvp/Standing`: level + 0.5 x relic points (best per core slot, C 0.5/U 1/R 2/F 4/M 7) +
  worn artifact pieces (C 0 .. M 3, from `ArtifactLoadout`, titles excluded) + worn titles (U 0.5 .. M 3), gear part
  capped +40. Read at the fight's first player blow and at the kill; the higher counts, for victim and killer both.
  The only place a build is read (bosses still read the fight, D1A).
- **The kill (P4A, P5A):** `pvp/PvpKills` logs each player's harm while they live. A kill is `Verb.SLAY_PLAYER`, base
  20, threat `PvpRules.disparity(gap)` in place of the levels' (`Deed.gap`, NaN for other deeds; `Deed.threat()`),
  signature verb + victim only (per-victim novelty). Equal = Note, +10 Finding, +20 Discovery, x6 cap, 0 from -5 down.
  Paid from the killer's own fund through `Research.observe`. The killer's side (anyone with 15%+ of the last 10 s of
  harm) splits it and is compared from its strongest member. Health qualifiers count player blows here; 2+ players
  hitting you is Outnumbered.
- **Pays nothing:** side under half the harm, victim arrived < 2 min ago, idle 30 s (no own movement, no blows),
  under level 5, a recent Crew-mate (`PvpKills.recentCrew`, answered by Crews in rf493), or a third kill
  between the same two inside a day (first and revenge pay). Server log lines `[pvp] ... counts|refused: <why>`.
- **Notice (P7A), Grievance (P8A):** `pvp/PvpData` (overworld SavedData `relicforge_pvp`). A kill 15+ below you is a
  Notice point (fade 1/day); 3 = Noticed: +15 Standing to your killer, idle Facsimiles within 24 drift to you, ink.
  Death clears it. Being killed files a Grievance on your killer for 3 days; your next kill of them carries
  `Qualifier.GRIEVANCE` (x1.5). Both show only as margin notes (`pvp_noticed`, `pvp_grievance`) among the Research
  page's lines of inquiry.
- **Titles (P9A):** 4 themes in `tools/gen_titles.py`: giant_killer, hostile_workplace (3+ on one trip), grievance,
  holdout (outnumbered by players or under a fifth of health). Marks `vs:player` (`ResearchEvents.subjectTags` adds
  "player").
- **Loud (P12A):** each player blow warms both fighters' Backrooms heat (`FightHabits.pvpBlow`, +0.02, never past 0.6
  from PvP) and once a second stirs idle Facsimiles within 24 toward the victim.
- **Told nowhere (P11A):** one torn noticeboard page in the loose pages (`TornPage.colleagues`, after the Backrooms
  advancement). Tests: `PvpRulesTest`.

## rf493: Crews (the party system)

Jams (2026-10-22): a proper group system alongside Backrooms PvP, fully featured (see each other's build and stats,
relic interactions). Design `/mnt/project-files/party/party-system-design.md`, answers G1-G14 all A. Not playtested.
- **The Crew (G1A, G2A):** `party/Crews` (overworld SavedData `relicforge_crews`): id, name, colour index, leader,
  members (joining order). Cap `crews.size` (4, 2-16). Formed by sneak-using another player with an empty hand
  (`CrewEvents`): an offer lasts 30 s, a reverse offer accepts; or from the Crew page's Nearby list (same dimension).
  Leaving locks you out of joining for `crews.rejoinLockMinutes` (5); the leader hands over after 10 min away
  (`CrewRules.nextLeader`); a Crew under two dissolves. No leaving mid-fight (10 s after a player blow). Refusals are
  `Juice.refused` lines, never chat. `CrewActionPacket` carries page actions; `CrewSyncPacket` the Crew and offers.
- **Friend or foe (G3A, G4A):** `Crews.same(Entity, Entity)` reads through pets, summons, thralls, Manifest spirits
  and Dominion servants. `Allies.of` is true and `Allies.pvp` false for Crew-mates; `Targeting.isValidTarget` skips
  them; `LivingAttackEvent` (HIGHEST) cancels Crew damage and `LivingChangeTargetEvent` stops a Crew's creatures
  targeting the Crew. Strangers stay allies for support outside PvP zones (unchanged). `Allies.lookedAt` prefers Crew.
- **Seeing each other (G5A, G6A, G7A):** the J sheet has a Crew button (`CharacterSheetArt.crewButton`) to
  `client/crew/CrewScreen` (members with level/away, Kick/Lead/Inspect, offers, Nearby list, rename for the leader,
  Leave and the lock timer). Inspect (Crew-mates only, `InspectPacket`) opens `InspectScreen`: their J sheet read-only
  (`CharacterSheetArt.Other`), their core, their worn gear, curios and titles. `CrewStatus` sends every 5 ticks
  (`CrewStatusPacket`): health, Mana, Stamina, level, place, downed/revive, 4 lasting status cells. `CrewHud` draws a
  frame per mate down the left edge, an edge pip toward each mate in the dimension (none in the Backrooms, G7A), and
  names tinted in the Crew colour. Client setting `showCrew`.
- **Downed, not dead (G8A):** `party/CrewDowned`. With a standing Crew-mate within 32, a killing blow leaves you
  crawling at 1 health for 20 s (no swinging, using or casting); any creature's or player's blow finishes you; a
  Crew-mate holding use on you for 3 s picks you up at 30% (`CREW_REVIVE` cue). Never in a duel, from the void or
  /kill; logging out or changing dimension while down bleeds out. Server config `crews.downed`. PvP kill credit is
  reckoned from when the victim went down (`CrewDowned.reckonFrom`).
- **Hand-off:** sneak-use a Crew-mate holding a relic or artifact to hold it out; they sneak-use you back empty-handed
  within 15 s to take it (`CrewHandoff`).
- **Shared progress (G9A, G10A):** research on a kill: every Crew-mate who struck it, near and on the same level,
  gets their own deed with the party size (`ResearchEvents`); Crew damage counts as one side for legitimacy. Loot is
  personal: each mate who struck rolls their own relic drop at the normal rate, dropped for them alone
  (`CrewLoot`, `RelicDropModifier`). Ledger credit, purges and Hive kills reach Crew-mates on the level
  (`Ledger.withCrews`); an Annex Breach lets in only its opener's Crew (`Breaches.crewOf`); a Staff Key's follow pull
  takes only the holder's Crew; the Backrooms Overtime clock is the longest any Crew-mate on the floor has been in
  (G14A, `CrewRules.sharedOvertime`).
- **PvP (G11A):** same cap on PvP floors. `PvpZones.allowed` refuses Crew blows; `PvpKills.recentCrew` asks
  `Crews.recentMates` (current, or parted inside 30 min); the killer's side is filtered to the killer's Crew.
- **Cross-cast combos (G12A):** `party/CrewCombos` (data `crew_combo/*.json`: first/second damage kind, ordered,
  effect, power, radius, colour; 18 shipped). Two Crew-mates landing different relic damage kinds on one target
  within 1.5 s fires the combo (8 effects in `core/party/Combo.EFFECTS`; damage capped at 40), a `CREW_COMBO` cue and a
  Research deed `crew_combo:<id>` for both. 3 s cooldown per target. No chat.
- **Crew bond (5b.2):** bond signatures can count `crew` (Crew-mates within 16, most 3; rolled apart at 15% so the
  other counts keep their odds; `TenetBook.count(..., crew)`, `TenetService.crewNear`). New relics only.
- Tests: `CrewRulesTest`. Not done: a guide page listing combos you've triggered (G12A's "guide lists" part).

## rf494: a piece's property can be set silent or off

Jams (2026-10-22): the repeating property effects from alloying (rf490) need a per-piece choice to mute only the sound,
or switch off the effect with its sound. Not playtested.
- `artifact/PropertyMode` (ON, SILENT, OFF) lives in the stack's tag (`PropertyMode`, beside the genome, so the
  profile cache is untouched). The Mute key (`key.relicforge.quiet`, default M, GUI context; `client/QuietKey` -> `QuietPacket`)
  pressed over a piece with property rules in any inventory steps it round (not the creative screen; right-click stays
  vanilla's, Jams). The tooltip's property line says "(muted)" / "(off)", greys the rules when off, and names the key.
- `ArtifactLoadout`: the property's rules are the profile's last gear rules (`ArtifactProfile.propertyRule`). OFF drops
  them; SILENT marks the `GearRule` silent. Stat lines and modifiers always stay.
- Silent: `ArtifactRules.run` runs the effect inside `artifact/Muffle`. Server sounds played meanwhile are cancelled
  (`PlayLevelSoundEvent`, except HOSTILE/NEUTRAL sources so creatures still cry out), and VfxPackets sent are marked
  `muted`, which `client/vfx/ClientMuffle` plays with sounds dropped. Something an effect schedules for later ticks
  is not muffled.
- **Relics too (Jams, same day):** right-clicking a reactive or passive relic in the radial menu now steps it on ->
  silent -> off -> on (`SpatialCore.cycleQuiet`, `silentMask` saved as `SilentSeats`, synced in `CoreStatePacket`,
  label "On - Muted" in the radial). Off is the old mute. The relic's stack keeps the setting (`PropertyMode` tag, read
  by `SpatialCore.setSlot`, written back by `cycleQuiet`), so the Mute key also works on relics in an inventory and on a
  seated relic in the Core screen; the relic tooltip shows the state and the key. A silent seat's reactive firing (`ReactiveService.fire`), its data
  boon's held effects and rules run inside `Muffle`, and every VfxPacket sent with that relic's seed goes out muted
  (`Muffle.silentSeed`, over every watched core), so impacts and cues ticks later stay quiet too. Its local boon
  visuals (dash, double jump) are muffled on the client. Cast relics can't be set silent.

## rf497: Backrooms lobby frame lag (client Spark profile)

Jams (2026-10-22) sent a client Spark profile with frame lag in the Backrooms lobby. Report:
`/mnt/project-files/performance/spark-2026-10-22-client.md`. Not playtested.
- Cause: a woken flickering panel flickered forever, in every loaded chunk, and every cut-out played its fizz on the
  client (render thread waits on the sound thread for a channel), plus a relight and chunk rebuild. Up to 18% of the
  frame on the fizz alone, growing each minute in the lobby.
- `FluorescentPanelBlock`: a panel only cuts out with a player within `FLICKER_RANGE` (32); with nobody near it
  settles lit and sleeps until a random tick finds someone near.
- `client/backrooms/PanelFizz`: the fizz plays only within 16 blocks of the camera, at most 2 a tick.
- `StackHud` cells and `CoreHudOverlay` bars draw inside `GuiGraphics.drawManaged` (an unmanaged `fill` is its own
  draw call; the glyphs are a fill per pixel). New HUD pixel art should do the same.
- `client/TintCache`: relic and artifact item colours remembered per stack tag (weak identity keys). Only for tints
  that depend on the tag alone (not the workpiece's heat).

## rf498: Crew frames go where you put them

Jams (2026-10-22): players choose where on screen the Crew frames sit. The Crew page has a Move frames button that
opens `client/crew/CrewHudMover`: drag the frames anywhere (sample frames stand in when you're alone), R puts them back
on the left edge, Esc returns to the Crew page. Stored as shares of the free room in client config `crewX` (0) and
`crewY` (0.4), so they keep their place across window sizes (`CrewHud.block`). Frames on the right half draw their
status cells on their left. Not playtested.

## rf499: the Slip Stream relic no longer surfaces hundreds of km out in the void

Jams (2026-10-23, screenshot at X 133624 Z -174688, falling at Y -368): leaving the Backrooms by slipstream after getting
in some other way put them past the wall. Cause: the Slip Stream relic (`rank/SlipStream`, rf127) kept its record under
the same persisted key as the Staff Key's walk counter (`backrooms/Slipstream.DRIFT`, "RelicforgeSlip"). The counter
wrote {X, Z} there for every entry, so for anyone who hadn't dived in with the relic the record read as "went in at
0,0, arrived at 0,0" and they surfaced at their Backrooms position x8, with no dome clamp and no ground check.
- The relic keeps no record of its own now: it surfaces at `Slipstream.out(level, wayIn, drift)` (way in + 8x the walked
  drift, looped inside the dome by `SlipMap`, kept inside the border), the same spot a Staff Key would use, however
  they got in. No ground there (void) or no way in on record: home, as an exit door would.
- `Slipstream.drift` ignores an old relic record (one with BX) still sitting under the key in a save.
Not playtested.

## rf500: Lobby Escher folds move you once, not every tick

Jams (2026-10-23, screenshot in the dark at X -23502 Y -116 Z 9760, under the Lobby): the Escher pieces (Endless Hall,
Penrose Stair, Closet twin) threw the player off in one direction for good. Cause: `BackroomsEvents` ran folds from
`PlayerTickEvent`, which fires inside `ServerGamePacketListenerImpl.tick()`; right after `doTick()` vanilla calls
`absMoveTo(firstGoodX/Y/Z)`, putting the server's player back where the tick began. So the server stayed in the
trigger and folded again every tick until the client confirmed, and each fold is a relative packet, so the client was
shifted once per tick: dozens of periods down the hall, or a storey a tick through the Penrose floor into the void.
- Folds and the rf318 stranded check now run from `onLevelTick` (`movePlayers`), which runs before the connections tick,
  so the move sticks. Overtime and boiler heat stay on the player tick. Applies to the Abyss loop too.
- Rule: never move a player with a relative `connection.teleport` from `PlayerTickEvent` (absolute teleports only
  survive by repeating). Not playtested.

## rf501: dead Hives take their veins and resin, and give taken trees back

Jams (2026-10-23), after rf482: veins, trees the Blight took and Tenders' resin were still left when a Hive died. Not playtested.
- **Veins:** the leftover queues (`Hives.undo`) no longer drop a block whose chunk isn't loaded; it waits at the back
  of its queue for its chunk. Before, anything popped while unloaded (far veins, mostly, since they came down last)
  stayed for good. Budget is now `BlightLoad.scaled(48)` blocks a tick (was 12), looking at up to 512 queued blocks.
- **Resin:** Sealers and plugs put resin into Works holes; the queue now takes resin and veins (`Hives.leftover`) as
  well as Works blocks, so older resin goes too.
- **Trees:** `Takeovers.Place.was` saves each tree block before the Hive first changes it (transmute and reorganise);
  `Takeovers.collapse` queues them to grow back (`Hives.restoring`, saved), first in line. Trees taken before rf501
  have no record: their Works blocks just come down. Villages still stay as they were taken.
- Leftovers of Hives that died before this build are not tracked any more and stay.

## rf502: bosses fight the Grove

Jams (2026-10-23): Grove far too strong in boss fights; picked "A + one mendtree vs bosses" from
/mnt/project-files/grove/grove-boss-nerf.md. Plants are plain entities, so bosses never saw or hit them. Not playtested.
- **Summons:** a boss's read (`fight.BossFight`) counts working Grove plants within 8 as fighting through summons, and
  its sweep takes 35% of each plant's health (the World Tree too).
- **Trample and splash:** each second a boss tramples plants touching it (25% of their health); a boss's blow on
  anything also lands on plants within 2.5 of it (`BossFights.onHurt` -> `BossFight.splash`).
- **Weeding:** while behind pace (pressure > 0), every 8 s it tears out the nearest plant within 16 (never the World
  Tree), with a small FIGHT_SWEEP cue on the plant (`GrovePlant.weeded`).
- **Control:** strangler root only stills a boss whose slowness actually landed (so the control-chain shrug works on
  it); thornwalls and tidekelp no longer shove or drag bosses; chorus blink skips every boss `BossFights` reads.
- **Wards:** a boss's projectiles go through ward oak crowns.
- **Mendtrees:** anyone in a started boss fight (`BossFights.fighting`) is mended by one mendtree per 3 s
  (`GrovePlant.mendNow`); outside boss fights they still stack.

## rf503: damage payloads (16 new ways for a hit to land, and most striking relics now hit)

Jams (2026-10-23): "burst is effectively the only damaging payload". Design and answers (all A):
`relic-powers/damage-payloads/damage-payloads-design.md` in the project files. Before this, Common to Rare relics had one
payload slot and only ~17% of striking relics dealt any hit (~6% a full one). Not playtested.
- **Payloads** (`DefaultAxisPool.damagePayloads`, last so earlier orders hold). Common: rupture (crystal grows, pops),
  impact (shove; slammed into a wall or creature hurts both), barbs (shards the caster's next blow of any kind tears out),
  lacerate (bleed 3x faster on the move), shrapnel (shards out of the far side), hone (same-target streak), haymaker
  (grows with rest since the relic last fired). Uncommon: coup_de_grace, ambush, giantsbane, isolate, catalyst (uses up
  a status). Rare: spillover (overkill leaps), breach (x2 through absorption/barriers/shields/plating, cracks them),
  grievous (no healing; 3 s on players, 5A), aftershock (ground ring a second later).
- **Scaled hits as data:** a `damage` primitive with `scale_by` (`core.compose.DamageScales`: missing_health, unaware,
  target_size, isolation, statuses, since_last_cast, same_target_streak) plus per/max/boss_max (bosses cap at 1.3, 4A).
- **Runtime:** `effect.Wounds` (marks in `Afflictions.wounds`, ticked from `AfflictionService.tick`; hits via
  `Wounds.before/after/killed` in `PayloadApplier`; `Wounds.fired` from `EffectRunner.fire`). Numbers in
  `core.compose.WoundRules`. New primitives: rupture, impact, barbs, lacerate, shrapnel, spillover, breach, grievous,
  aftershock, consume_status. Barbs ignore damage over time (`Juice.quiet()`) and the wounds' own damage.
- **Tells:** `PowerCue.WOUND_*` drawn by `client.vfx.WoundVfx` (shards via Rubble, real blood drops via Liquids, cracks,
  dust, block chunks). Haymaker glints in the hand as it charges; only its bearer hears the hum (7A). Status cells
  RUPTURING, BARBED, LACERATED, GRIEVOUS with glyphs. No chat anywhere.
- **Rolls (1A):** `RelicGenerator.DAMAGE_LEAN`: an active relic whose delivery isn't self_only rolls its first payload
  from the damage payloads 2 times in 3. Measured over 3000 seeds: ~73% (Common), 71% (Uncommon), 66% (Rare) of striking
  relics now hit (`DamagePayloadsTest`). Existing relics keep their saved payloads.
- **Finishers (3A):** eviscerate (0.6) and unload (0.7) have a hit of their own; keen_edge, titans_grip and berserk are
  `buff` only, so damage motifs no longer roll dead on them.
- **Mimicry (9A):** ravager/iron golem -> impact, spider -> lacerate, guardian -> hone, evoker -> aftershock, warden ->
  breach, wither -> grievous, creeper -> spillover.
- Demos `wound_*` in DemoRelics, explainer lines for each.

## rf504: the mid-game spine, step 1 (strain crowns, the thread in the sky, Crew firsts)

Jams (2026-10-23) answered G1-G13 all A in /mnt/project-files/midgame/midgame-gap-brainstorm.md (fill the gap between
the Mutant and the Annex on busy multiplayer servers: personal in what it counts, shared in what it shows). Step 1 of
its section 5. Not playtested.
- **Firsts (P1b):** `blight/spine/Spine` (overworld SavedData `relicforge_spine`) keeps each player's mid-game steps
  (`core/blight/spine/Step`: AWOKEN, HIVE, HIVE_CLEARED, HOLD, SOVEREIGN, COURIER, HEGEMON, KERNEL, BREACH) and free-form
  firsts. `Spine.present(actor, at)` = actor + Crew-mates within the Crew share range (Crews.near);
  `Spine.reach(present, step)` marks the step for each and returns who it was new for; `Spine.firsts(present, key)` /
  `first(p, key)` for other features' firsts. Use these for any per-player first that should count for Crew-mates.
- **Mentor pay (F4):** in `reach`, Crew-mates present who already had the step and are clearly ahead
  (`SpineRules.mentors`: a strain band or 10 levels) earn Renown (`mentorRenown`) and a research deed (new
  `Verb.MENTOR`, "Saw %s through").
- **The thread (A1', G1-G2, P1a):** `blight/spine/SpineThreads`. A Mutant kill (killer + Crew near) or reaching level
  20 is AWOKEN; a thread goes up from there to the nearest standing Hive within 1200 that fits the Crew
  (`SpineRules.crewStrain/fits`: strain within +12/-30 of what a Hive seeded near them would start at), or to a site
  600-900 out pushed clear of spawn (`SpineRules.site`), where a Hive roots (`Hives.create`, via the now-public
  `Hives.site`) once a Crew-mate is within 160 with the ground loaded. Reaching any Heart within 40 marks HIVE for the
  Crew there and takes the thread down. A thread whose Hive dies goes out; anyone still owed one gets a new one from
  where they stand. Awoken outside the overworld: the thread goes up when they're next in it. Players who already had
  Ledger Renown when this landed are marked AWOKEN+HIVE silently (no thread for veterans).
- **Who sees it:** `SpineSync` sends `SpinePacket` (PROTOCOL 99) every 2 s when it changes: the thread whole to its
  Crew (anyone in a Crew with one of its members, so joiners see it at once), as an echo to bystanders within 64 of a
  member and to mates already past HIVE. Client `client/blight/SpineSky`: the lance across the sky (3 s), pulses
  running toward the Heart, flakes drifting up off its foot; far parts pulled in to 70% of render distance so it reads
  across the sky; fades out when it goes.
- **Strain crowns (E5):** every Hive within 320 shows a crown over its Apex spine (or just over the Heart in caves):
  a hex ring with band+1 spines (`SpineRules.band`: from 0/20/45/75/120 strain), turning, brightening on the beat.
  Place beat, same for everyone. `HiveWorks.ready` is public now.
- Tests: `SpineRulesTest`.

## rf505: the mid-game spine, step 2 (the Hive Mind answers)

Step 2 of /mnt/project-files/midgame/midgame-gap-brainstorm.md (B1', G3-G4). Not playtested.
- **Reprisal:** `blight/spine/Reprisal`. A Sovereign dethroned (from `Holds.dethroned`, everyone below + Crew-mates
  near) gives SOVEREIGN + HIVE_CLEARED and 6 Reprisal each; a Hive's Heart broken by a player (`Hives.collapse` with
  `by`) gives HIVE_CLEARED and 3 to them and Crew-mates near. Kept per player in `Spine`.
- **The answer:** every 20 s in the overworld, a player at 9+ (a Sovereign and a Hive, or three Hives) whose Crew
  isn't already being answered gets one: `Convergences.answer` gathers a Convergence 160-280 from them (pushed clear
  of the 1024 Hegemon spawn ring; `Crucibles.allowed` still decides), never within 256 of where a player of a lower
  band (not in the Crew) stands or sleeps. Hegemon strain = the Crew's (online mates in the level) + 10. Reprisal
  resets for the Crew when it starts.
- **Its filaments:** from the nearest up-to-five Hives within 512 not already feeding one; with fewer than three, the
  rest reach in from the sky (`Convergences.SKY` hive ids, anchors 340 out and 160 up round it). A Reprisal one
  never fades for want of Hives and says nothing in chat (natural ones unchanged). It's named "The Answer" on the
  Ledger. Everything after (the day of arcs, the Spire, the Crucible) is the existing Convergence.
- Neglect routes (Hold ascension, Convergence of fed Hives) are unchanged.
- **Debug:** `/relicforge spine` (steps, Reprisal, thread), `spine step <step>`, `spine reset`, `spine thread`,
  `spine reprisal <n>`.
- Tests: `SpineRulesTest` (reprisal site, sky anchors, the thresholds).

## rf506: the mid-game spine, step 3 (Couriers on the Convergence day)

Step 3 of /mnt/project-files/midgame/midgame-gap-brainstorm.md (C1', G5-G6). Not playtested.
- **Setting out:** `blight/Couriers`. While any Convergence (natural or Reprisal) is arcing, each filament sends an
  Annex Construct every 2 min (staggered round the ring) onto the ground under it nearest a player within 96 (never
  within 24 of them, only on loaded ground), at the strain the players there meet (never above the Convergence's).
  At most 2 + players-near out at once (6 cap). `AnnexConstruct.courier(site, id)`: a new Errand goal walks it to
  the Spire's site when it has nobody to fight; saved (`Errand`, `ErrandOf`).
- **Its doing:** walking in at the site adds 3 to the coming Hegemon's strain; each one broken takes 2
  (`Convergence.shift`, -20..+30, saved, added at `open`). A Courier whose Convergence is past arcing fades.
- **Public event, own strain (G5):** blows on a Courier scale by its health scale over the striker's
  (`SpineRules.hitScale`), its blows on a player by the player's damage scale over its own (`harmScale`), both 0.25-4,
  so each player meets it at their own strain.
- **Pay (G6):** everyone who struck it gets their own Kernel shard (`CrewLoot.dropFor`), at most 5 per player per
  Convergence (not saved across restarts); COURIER step for strikers and Crew-mates near. Five shards make a Kernel as
  before, so a day of Couriers can open a first Breach without the Hegemon. Annex pay (`Pressure.onMindDeath`) skips
  Couriers.
- Tests: `SpineRulesTest.couriersMeetEachPlayerAtTheirOwnStrain`.

## rf507: the mid-game spine, step 4 (Breach attunement, the remaining steps)

Step 4 of /mnt/project-files/midgame/midgame-gap-brainstorm.md (H1/G7, P1b). Not playtested.
- **Attunement:** `BreachKeyItem.useOn` refuses a key (Juice refused thunk, anchor-deplete sound, smoke; no text)
  unless `Spine.attuned`: COURIER, HEGEMON or BREACH taken, or the `hegemon`/`annex` advancement from before the spine.
  Creative is exempt. Riding into an open Breach with its opener's Crew is unchanged.
- **Steps now taken where they happen:** HOLD on a Hold floor (beside the `hold` advancement, + Crew near); HEGEMON
  for everyone in the Crucible when it's unmade (`Ledger.unmade`, + Crew near); KERNEL on picking up or crafting a
  Hegemon Kernel (`SpineSteps`); BREACH on arriving in the Annex (+ Crew near). Each pays mentors (rf504).

## rf508: Hold windows (E2) and sky screens that feel the Blight (E3)

Items E2 and E3 of /mnt/project-files/midgame/midgame-gap-brainstorm.md, built as place beats (P1a). Not playtested.
- **The window:** `blight/block/BlightWindowBlock` (`blight_window`, "Lattice Pane": FACING + ASPECT, unbreakable,
  block entity only so it can be drawn; its code commits say rf507, which another thread's step 4 also took). `Holds.window` (end of `furnish`) looks along each side of the Knot chamber
  (seeded order, sideways shifts 0, +-2, +-4) for a 5x3 stretch of whole wall one block over the floor: the plane
  stands at the middle row's deepest first wall (at most `WINDOW_CUT` 3 behind the nearest), pane cells and the 4
  in front must be plain wall/rock (`paneMay`: no fluid, nothing `HiveWorks.guarded`, no pipe/conduit, no working
  Works block, no player block); the wall in front is cut to cave air. Saved on the floor (`Windowed`, `Window`
  cells). Older floors get one when a player is within 64 of the origin (`glow`); `regrow`/`rework` take it down
  first (`unwindow`, chitin back). Thrones get none.
- **The view:** `core/blight/WindowView` (pure): a scene in pane units (s across, u up, d back) built once per pane
  from its position (shell hex seams, caged light, hex paving and conduits; rf510 (commit says rf509) swapped the first pass's towers
  for the Annex's districts: a Convergence Spire, Index Cloisters with membrane cases, Refinery tanks of ichor, Foundry
  pads with print frames, Siphon bores, Grid pylons; 7-10 Masts with lenses off to the sides), each frame projected from the eye onto the pane plane and clipped (Sutherland-Hodgman), painter's
  order, flat colours; signals arc between crowns (`SIGNALS` 4, 40 ticks each) and seams pulse on `BlightClock`.
  `pane()` draws the diamond mullions and frame in the Hold's colour. `client/blight/HoldWindowRenderer`: the corner
  cell (lowest, leftmost as you face it) measures the pane (up to 8x8) and draws it into `RelicRenderTypes.HOLD_WINDOW`
  (POSITION_COLOR, blended, depth tested, no depth write, unsorted). Preview: `tools/hold_window_preview/preview.sh
  out.png [seed]` (six eyes). Tests: `WindowViewTest`.
- **Sky strain:** `blight/PlaceStrain` every 100 ticks per overworld player: strain at the 64-block square's middle =
  the strongest Hive's strain, full inside its territory, thinning to 0 at 768 past it; Lattice flag if an active
  Convergence's middle is within 512 (its aspect colour). `SkyStrainPacket` only when it changes (reset on dimension
  change, respawn, logout). `client/sky/SkyStrain`: big glitch rate x(1 + strain/25), at most x10; refresh lines and
  repairs by the square root; the Lattice glitch (`Glitch.lattice`: flicker, `Rot.BEAT` ticks of Lattice over the whole
  dome, flicker) at 1/1800 a tick under a Convergence. All rolls are `SkyStrain.roll(tick, place, salt)` over the
  level clock and a 256-block square, so players together get the same slips. `/skyscreen lattice` shows it.

## rf509: mid-game loot: Sovereign Regalia, the Encroachment pages, first-kill Kernel shards

Jams (2026-10-23) approved the mid-game plan G1-G13 "all as recommended" (project files
midgame/midgame-gap-brainstorm.md); this is D1, E1 and F1 (section 5 step 7). Not playtested.
- **D1 Sovereign Regalia** (`core.blight.Regalia`, `item.RegaliaItem`, `ModItems.REGALIA`): one material per Aspect
  (`regalia_<aspect>`, 16), tier 5 under the Kernel (power 1.35, Kernel mining), min rarity Rare so it is never a sure
  Fabled route, set `hive`, source `sovereign` (nothing rolls it). Each leans the way its Hold fights
  (`DefaultArtifactPool.regalia`); all share the property Crowned (kills knock back and slow those near). One alloy,
  Usurper's Gold (any Regalia + ichor). `BlightSovereign` keeps who struck it (`Crews.side`, so summons count for their
  owner; saved as "Strikers", cleared when it resets); on death each striker online in the level gets one piece dropped
  for them alone (`CrewLoot.dropFor`). Models and textures: `tools/gen_regalia.py` (a broken crown arc in Annex chitin,
  lit in the Aspect's colour).
- **E1 Encroachment pages** (`core.blight.TornPageSet`, `blight.TornPages`, `item.TornPageItem`): five pages in the
  first loose page's hand. Found on a Hold floor's Knot cut (50%, fixed per floor), when a Throne's Sovereign falls
  (everyone below), and when a Hegemon is unmade in a Convergence or Ascension Crucible. Everyone there plus their
  Crew-mates near (`Spine.present`) finds their own next page (kept per player, "relicforge_encroachment_found"),
  dropped for them alone. Underbelly Holds and Annex Crucibles give none. Reading one (use) awards criterion `page_<n>`
  of `main/encroachment` and opens the guide on it (`GuideScreen.openOn`); a page already read stays a keepsake. Guide
  unlocks may now be `advancement#criterion` (`GuideUnlocks`, `/relicforge guide unlock`, GuideTest).
- **F1 first-kill shards:** removed in rf530 (Jams 2026-10-24): Department Heads and the Leviathan no longer give a
  Kernel Shard on a first kill. Kernel Shards come only from the Blight/Annex side again.
- Tests: `MidgameLootTest` (Regalia per Aspect, pages in order, each page writes its own loose page).

## rf510: the mid-game spine, step 5 (lingering Hives after the cure)

Step 5 of /mnt/project-files/midgame/midgame-gap-brainstorm.md (I1, G9). Not playtested.
- Once the Archivist is cured, `Hives.seed` still seeds near players who haven't taken KERNEL, at half the rate
  (`SpineRules.LINGER_RATE`) and 10 strain weaker (`LINGER_START`); those Hives are `lingering` (saved). They never
  spread (unchanged cured rule) but do dig Holds, so late joiners still get Holds, Sovereigns and Reprisal. A thread's
  pending Hive rooted in a cured world is lingering too.
- `Convergences.answer` (Reprisal) no longer stops in a cured world; natural Convergences still do.
- Lingering Hives' crowns are drawn pale (`SpineRules.pale`). Veterans with a Kernel see a clean world.
- The core suite is 1829/1829 green with steps 1-5.

## rf511: longer boss fights (stronger pace knobs, boss health, phase wards)

Jams (2026-10-23): bosses still go down a little too fast; picked "both" (retune the numbers and add phase shields at
each stage), and Mutant Facsimiles get the same pass. Not playtested.
- **Pace:** `FightRead.paceSeconds` is now 75 s at the Lobby's 240 to 150 s at the Library's 500 (clamped 45-180).
  Profiles: Leviathan and Hegemon 240, Sovereign 150, Guardian 120, Heart 180, Hive Lord 75, Construct 60, Part 45.
  `AHEAD_FULL` 0.15 (full pressure sooner).
- **Plating** 12%/s, cap 30%, takes 70% of a blow. **Adaptation** up to 50%, full in 9 s. **Stage lines** hold 80 ticks.
- **Boss health:** `MobScaling.bossHealth(level)` = 1.2 + 0.045 x level (x3.2 at 44) for Mutants and Heads in place of
  `health()`. Mutants now take a level as they rise (`MobLevels.presetBoss` in `MutantFacsimile.replace` and the effigy);
  Behemoth mounts are left out.
- **Phase wards** (every boss with lines: Heads, Mutants, Leviathan, Hegemon, Sovereign, Guardians): a blow stopped on
  a stage line wards it (`FightRead.ward`, once a line, saved). Warded, every blow is turned in `LivingAttackEvent`
  (no flinch, `FIGHT_WARD_HIT`). It calls `FightRead.knots` ward knots (2, +1 per extra fighter, max 4, +1 with a writ),
  each max(20, 4% of its max) health, circling it (`fight/WardKnot`, `client/fight/WardKnotRenderer`: two cubes of its
  stuff knotted through each other). Each live knot mends it 0.5% of max a second (`FIGHT_KNOT` thread); the last
  knot's death breaks the ward (`FIGHT_WARD_BREAK`). Knots go when the fight ends, resets or the boss dies; a knot
  whose boss is gone 5 s or no longer warded discards itself. Knots drop nothing. Not pace-gated: it's the stage beat.
- New cues `FIGHT_WARD`, `FIGHT_WARD_HIT`, `FIGHT_WARD_BREAK`, `FIGHT_KNOT` drawn in `client/vfx/FightVfx` (Lodestone
  glyph bands, dome, beams, shard bursts, beacon/amethyst sounds). `[fight]` log lines now count wards.
- Core suite 1840/1840 green.

## rf512: Grove relics hit softer; the slow-growing motif buys it back

Jams (2026-10-23), after rf502: players prebuild a grove arena before a boss fight. Not playtested.
- **Damage cut:** a Grove relic's base damage is x0.6 (`GroveSpec.DAMAGE_CUT`, in `CastProfile.base`). Plants take
  their damage from the relic's hit, so they hit softer too.
- **Slow Growing** (motif `slow_growing`, Rare, weight 3, binds the Grove rite like Patron's invocation): no damage cut,
  but the relic's cooldown x2.5 (`SLOW_COOLDOWN`) and its plants' grow time x2.5 (`SLOW_GROW`, in `GroveRite.compose`).
  Explained as `explain.relicforge.motif.slow_growing`. Added last in `DefaultAxisPool`; shipped JSON re-exported.
- **Bug fix:** plants applied the rite's power and the seed's vigour twice (once into their damage at planting, again as
  they worked); now once. Saved plants from before are rescaled on load (no `PlainDamage` flag: damage / (power x
  vigour) x 0.6).

## rf513: the Leviathan's bar comes down, and its Sump never calls up a second one

Jams (2026-10-23): the Leviathan's boss bar stayed on screen for good, and coming back near its Sump without killing it
called up another Leviathan. Not playtested.
- **Bar:** it was only ever updated in `aiStep`, so a Leviathan that stopped swimming (chunk out of simulation range, put
  away with its chunk, or the player gone from the Abyss/respawned) left its bar up. Now `stopSeenByPlayer` drops the
  player, `onRemovedFromWorld` (unloads too) drops everyone, and `LeviathanEvents` drops the bar of any loaded
  Leviathan that hasn't updated it in 40 ticks (`Leviathan.LIVE`, `dropIdleBars`).
- **Second Leviathan:** `BossLairs.enter` calls a boss up again after it's been missing 10 s where it was last seen.
  "Last seen" was its once-a-second check-in, and it swims up to ~23 blocks a second, so it was often put away a chunk
  or two over: that spot loaded empty and a second came up. Now its unload records the exact spot (`BossLairs.left`),
  and the missing check needs the chunks within two of that spot loaded (`loadedRound`).
- **Spares go:** `BossLairs.seen` now returns false for a boss whose lair is closed or held by another live boss; a
  Leviathan that gets false gives its lent blocks back and discards itself, which clears duplicates already in a world.
  Department Heads ignore the result for now.

## rf514: the Leviathan can be hit where it's drawn

Jams (2026-10-23): look into the Leviathan's hitbox and whether a melee build can fight it. Not playtested.
- **Stale hitboxes (the real bug):** the client files a multipart entity's parts when it starts tracking it, before the
  body's synced data arrives, so it filed a 16-link default; when the body came in (16-24 links) `chain()` made new
  parts the client never knew about. Crosshair picks and Better Combat swings (both go through `Level.getPartEntities`)
  only ever saw the old, unplaced boxes, so nothing landed up close unless the body happened to be 16 links. Ranged and
  server-side powers were fine (the server's parts were made before it was added). Now `Leviathan.parts` is made once
  in the constructor, `MAX_LINKS` link slots plus the head last (as Facsimile's slots are); a shorter body parks its
  spare slots at its head (`LeviathanPart.park`, not pickable, not hurt, no rams).
- **Hitboxes follow the swim wave:** the renderer swings links up to `SWAY` 1.4 blocks aside (most at the tail, whose
  box is only ~1 block each way), the boxes didn't. `LeviathanBody.swayAt` gives the same offset `linkFrames` draws,
  `Leviathan.swimPhase` is the phase both use. Test: `LeviathanTest.itsHitboxesSwingWithTheLinksYouSee`.
- Melee feasibility findings (speeds, windows, knots) went to Jams as options; nothing about the fight's design changed.

## rf515: the Leviathan gives melee its openings

Jams (2026-10-23, after rf514's findings) chose: a stall after each lunge, and ward knots that stay put. Not playtested.
- **Lunge stall:** once a lunge's head is past its target and within `STALL_NEAR` 12 blocks, it pulls up (`STALL`
  act, `abyss.coil_miss` flop) and thrashes where it is for `STALL_TICKS` 40: `STALL_SPEED` 0.06, no ramming, its body
  lying by you. The tell is the thrash itself: its swim wave swings `THRASH_SWAY` x1.7 and quicker (eased `thrash`,
  run on both sides; the phase is now its own running `wave`, so hitboxes still match what's drawn via `sway()`).
- **Knots stay put:** `BossFight.knotsStay` (the Leviathan only) leaves its knots circling the spot its ward went up
  (`WardKnot.anchor`, saved) instead of riding along as it bolts for the Sump. Knots are now found anywhere loaded by
  their boss's id (not within 16 of it), and a ward whose knots' spot is unloaded holds without mending.

## rf516: harder Fabled and Mythic relics, with twists

Jams (2026-10-24): Fabled/Mythic relics were a touch easy (the minigames are masterable); make them harder without
upsetting existing players. Doc: https://claude.ai/artifact/PDqVhcFdt2M3W9Fgppcbcg. Jams picked ideas 1, 2, 3 and 5,
answers 2A-9A, no smith's strain ("takes away from the gambling feeling"), and twists that are "mario party, not pure
punishment". Not playtested.
- **Grandfathered:** relics already made are never touched. A workpiece carries `WorkState.rules` (NBT `Rules`); works
  begun before rf516 read 0 and finish under the old rules (no bar, no twists, the tier's windows). New works start at
  `WorkState.RULES` 1. `WorkState.harder()` = rules 1, a relic job (fusion or shards), Fabled or Mythic.
- **The rank must hold (1):** a fusion's promotion (two inputs at the top rank) only holds for a Fine overall score into
  Fabled, Masterwork into Mythic (`Grading.bar`, `Grading.holds`); short of it the work settles at its top input's rank
  (`WorkState.floor`, NBT `Floor`, set in `WorkshopService.start` from `Fusion.topRarity`). Inputs are spent either way
  (3A). A settled work isn't dropped again by the altar's partial formation. A Phoenix Cinder retry can still meet the
  bar (7A). Skipping never promotes into Fabled/Mythic (9A: Plain is under the bar).
- **No Perfect into Mythic (5):** `Grading.intoFabled` refuses a Perfect promotion of a relic into Mythic (Perfect into
  Fabled still works). Artifacts are untouched (rf325's Lattice Ingot route, Perfect Fabled to Mythic, both stand).
- **Windows (2):** `WorkshopTier.window(Rarity)`: Fabled relic work plays at Crude's window at any tier, Mythic at
  `MYTHIC_WINDOW` 0.85 (4A); flux, blaze and mastery still widen it. Practice runs keep the tier's window.
- **Twists (3):** `core/workshop/Twist` (the kinds, the seeded roll) and `TwistRun` (one run's state: WAITING, LIVE, WON,
  LOST). A Fabled work meets one, a Mythic two (5A), at different stations among furnace, anvil, altar (two elements
  or more) and trough, never the Inscription Table. Seeded by the work, so the same inputs meet the same twists.
  Chance: +6% won, -3% lost; hazard: +3% won, -8% lost; Lucky Break (one wheel in six): +4%, nothing to do. The change
  goes on the stage's score (`TwistRun.apply`) and the results card gets a line (`report.relicforge.twist.won/lost`).
  - Furnace: Golden Ember (a gold sliver in the band, 60 ticks, hold the needle on it for 25) / Backdraft (a roar
    `HeatGame.TELL` ahead, then the band is thrown `LURCH` 0.08 away for 80 ticks; in the band for 40 wins; the band's
    preview shows it coming).
  - Anvil: Golden Strike (one strike from the 3rd to 6th; land within a sixth of the window with the right hammer) /
    Double Time (three strikes at x1.5 marker speed; land two).
  - Altar: Tuning Fork (a ring rings gold for 100 ticks; 80% true for 60 of them) / Tremor (rings shiver for 20 ticks,
    then every ring is knocked 25-40 degrees; back to 75% within 80 ticks). The altar won't seal while one is open.
  - Trough: Golden Draw (gap between 0.6 and 1.0 of the line for 30 of 60 ticks) / Cold Snap (the bath bites x1.8 for
    60 ticks; no more than 0.015 strain). Replayed on the server with the dips (`QuenchGame.replay(..., twist, seed)`).
- **Client:** `StageOpenPacket.twist` (PROTOCOL 101). `WorkshopScreen` spins the station's wheel first (`SPIN` 34 ticks +
  `LANDED` 10, game held via `MinigameScreen.holdGame`), clicking slower to a stop, then a level-up chime (chance),
  bass (hazard) or chime + orb (lucky). Won/lost play a bell jingle or a didgeridoo "wah-wah", and the change floats
  up over the panel. The twist's name sits in the strip under the panel; the clock meters and anvil pips mark where
  it comes (like a board space). No chat.
- Tests: `HarderForgingTest`. Tuning (bars, deltas, ember/backdraft sizes) may want Jams's feel.

## rf519: the Apotheosis Engine, a grand work that raises a relic or artifact one rank for sure
Design: Claude Doc https://claude.ai/artifact/WV1JxmwrGc1rpRNV4JbFnZ. Jams (2026-10-24): 1B (relics and artifacts; Fabled
artifacts need nothing extra, Mythic artifacts eat a Lattice Ingot: an exception to the rf325 rule, for this work only),
2A, 3C (double the draft's price), 4A..9A. The Hearth stays the gamble (rf516); this is the slow, sure road. Not playtested.
- `ModuleKind.APOTHEOSIS` (rune `apotheosis`, `qewwqe`, Mythic awl, Resonant frame, wake 40,000, cap 50,000). Shape
  `Shapes.crucible`: a square frame floor under an open inside 7-13 across, walled all round (corners too) 20-40 rows up
  (rows past 40 don't count); keystone carved on the outside of the lowest wall row. Space = the whole inside, size =
  its volume. `Shapes.crucibleBox/crucibleSize`.
- Game side `rune/Apotheoses`: key = a Department Head's name badge framed on the keystone; the piece to raise framed on
  the wall block above it (same facing). Needs 4+ formed Kilns within 2 of its walls near its floor; they render 1 relic a
  second per 2 Kilns from its Intake buffer into Essence (`GrandRules.essence`: C1 U3 R9 F27 M81; cap 1,200). It takes
  only relics and up to 2 Lattice Ingots through Intakes. Each rendered relic adds its entries/origins to a lean
  (settings `apo_lean`, `GrandRules.readLean/writeLean`, top 64 kept, halved after each rising).
- A rising starts once Essence >= 240 (Fabled) / 800 (Mythic): the Essence is committed, then it draws up to
  80 / 160 Mana a second (x1 to x2 by crucible volume, `GrandRules.drawRate`) until 240,000 / 1,200,000 is paid. Short
  of Mana it waits. Taking the piece down (or swapping it) cancels: Essence back, Mana spent.
- Mythic needs the Halo: in each eighth of the circle, 16-32 out from the crucible's middle, a frame block on one of its
  conduit networks with frame above/below (3+ tall). From 80% the Halo sends `ApotheosisBeamPacket` to the dimension
  (client `client/rune/ApotheosisBeams`, a wide beam drawn at any distance) and every 30 s draws 1-3 blighted (strain 40)
  zombies/husks/skeletons/strays/spiders near a pylon while a player is within 64 (cap 8, none on Peaceful); they head
  for the nearest pylon when nobody's near them. A hostile within 3 across / 4 up of a pylon darkens it and pauses the
  rising until cleared.
- Result (`core/fusion/Ascension.ascend`): the relic keeps seed, name, level, potency, delivery, form, roles, trigger,
  boon, every entry, dormant shifts and signature; new slots are filled fresh, each pick's weight x(1 + 2 per fed relic
  that carried it, max 6), entries giving a tag a dormant shift excludes are left out, elements only from what was fed;
  rank traits via `RankRules.inherit`. Artifacts: `ArtifactGenerator.ascended` (keeps quality 7B, affixes, sigils, alloy;
  adds the new rank's affix slot). A banner (`Juice.banner`, the piece's name, "Risen to Fabled/Mythic").
- 8A: only the carver and allies (`Demesnes.ally`) can use the frames on a running Engine's keystone and seed block
  (`Apotheoses.touched/struck`; refusal thunk). Anyone can feed it through Intakes.
- Config `grandWorks.apotheosisEngines`. Guide page `GRAND_THIRTEENTH` (rune table + 3D crucible). ModNetwork protocol 102.
- Tests: `ApotheosisTest`.

## rf520: Transcendent, the rank above Mythic (step 1 of 6: the rank itself)
Design: Claude Doc https://claude.ai/artifact/MiNXZts7WtJPjiaoCwsXrW, Jams answered 1A..13A (2026-10-24), plus two doc
comments: the Trial opens a rift torn in the open air showing a starry void (no sky smash), and lore that teaches each
step. Build order in the doc: 1 rank layer, 2 Witness Spires + Tithes + Throne Sliver, 3 Ladder + Engine mode, 4 the rite,
5 the Reflection + rift, 6 payoff, Ledger, stars, lore, guide. Not playtested.
- Stored as a mark on a Mythic, not a sixth `Rarity` (1A): `RankTraits.transcendent` (NBT `Rank.Transcendent`), kept by
  `fitted` only on a Mythic. `core/rank/Transcendence`: `is`, `tier` (5), `slots` (4/3/3/4), the rite's numbers (3,600
  Essence, 1.5M Mana per Spire, 2M drawn, 768 blocks, 40-minute Climb, a quarter lost on a lost Trial), `Use` + `allows`.
- Rising: `Ascension.transcend` (the Engine's own rising, at Mythic, into Transcendent's slot counts; rank traits kept and
  marked). `Transcendence.ascend` wraps it.
- One tier stronger: `CastProfile` base cost/damage got a sixth column (60 / 160), read at `Transcendence.tier` (5).
  Every `Scale` passes `Transcendence.tier` too (CastContext, CastingService, Resources, EffectProfile, PowerExplainer),
  but `Scaling.value` reads per_tier no higher than `Scaling.MAX_TIER` (4, Mythic): data numbers are only checked that
  far, and raising it to 5 failed shipped forms' bounds (charges up to 8 at tier 5). Other `rarity().ordinal()` uses (VFX packets, brew tables) still read Mythic's 4 on purpose.
- Never: Hearth input (`HearthPlan.Problem.TRANSCENDENT`), altar or Reliquary fodder (`Sacrifice.fodder`), Engine Essence
  (passed back out), Etcher gear (`WorksGear.gear`), any module's work or Kiln fuel (`WorksGear.transcendent`, spared).
- Looks: white gold `RelicItem.TRANSCENDENT_RGB` on name, rank line (`RelicItem.style/rankKey`, lang
  `rarity.relicforge.transcendent`) and level bar; drop beam 1.6x tall, always sparking (`DropBeams`, `JuiceItems.transcendent`).
- Tests: `TranscendenceTest`.

## rf521: Witness Spires (Transcendent step 2 of 6)

- `ModuleKind.WITNESS` (rune `witness`, shape `eqqweq`, Mythic awl, Resonant frame, cap 30k, wake 20k, config
  `witnessSpires`): a solid 3x3 frame column 40+ rows tall (128 counted), keystone mid-side of its lowest row
  (`Shapes.witness`). Guide page `grand_witness` (ShapeModels.GRAND_FOURTEENTH).
- `rune/Witnesses`: the trophy framed on the keystone picks its house (`Witnesses.house`: a non-Abyss badge = Stacks,
  the Abyss badge or Leviathan jaw = Deep, a Kernel or Kernel Shard = Hive, a Throne Sliver = Annex). It banks up to
  `EmpyreanArray.BANK_RATE` (600) Mana a second from its keystone charge into `TranscendenceData` (overworld saved data)
  up to 1.5M, so an Engine counts it with its chunk unloaded. Its Intakes take one Tithe of its house (Kernel, or five
  Shards), consumed into the record's `tithed`; the house and tithe are mirrored in its settings (`wit_house`,
  `wit_tithed`) for `WorksRuntime.takes`. Changing the trophy's house drops the Tithe; the bank stays.
- Dark while a hostile crowds its foot (`Witnesses.dark`, `Spire.darkUntil`, not saved). `Witnesses.gone` tells an Engine
  a recorded Spire was uncarved (chunk loaded, no Witness keystone there); a broken but carved one keeps its bank.
- Deviation from the design: Spires bind to an Engine by place alone (768-4096 blocks out, one per compass quarter, four
  different houses: `EmpyreanArray.standing`), not by a Gatehouse line; Gatehouses are just the practical way to get
  Mana that far out. Tithe freshness (4A) is checked at Kindling against the bearer's and Crew's `Deeds` (step 4).
- Tests: `EmpyreanArrayTest`. Not playtested.

## rf522: the Transcendence rite and its Trial (Transcendent steps 3 to 5 of 6)

- `rune/Transcendences`: the Apotheosis Engine's third mode, taken whenever a plain Mythic relic is framed above the
  keystone or a rite is under way (`Apotheoses.run` hands over after rendering Essence; the crucible then holds up to
  3,600). Gates, each a works status: Archivist CURED (`trans_lid`), the largest crucible 13x13x40 inside
  (`trans_small`), the Halo, 3,600 Essence, the Ladder, four standing Witnesses full and tithed.
- The Ladder: a square ring of frame blocks, half-width 2 to 6, round the crucible's middle on every course from just
  over its mouth to build limit - 9 (`Transcendences.ladderTop`); checked every 30 cycles (10 during the Climb), kept in
  `tr_ladder`. No Ladder rune: deviation from the design (frame only).
- Kindle: a Works page button (`WorksPanel.TRANSCEND_KINDLE`, shown when `tr_ready`), allowed for the carver and allies
  (`InscriptionService.works` lets it past the owner-only check). Refused with a thunk unless: they bear fewer than
  `transcendentPerPlayer` (config, 1) Transcendent relics on record, and for each Witness's house they or a Crew-mate
  present has a fresh `Deeds` entry. Commits the Essence, records the four Spires in `tr_witnesses`.
- The Climb: draws `climbRate` Mana a second from the keystone; progress `EmpyreanArray.climbed(paid, secs)`; pauses
  (no seconds counted) while a pylon or Witness is dark, a Witness is gone, the Ladder is broken or Mana is short. Every
  Witness and the Ladder throw dimension-wide beams (`ApotheosisBeamPacket`); hostiles are drawn to the loaded Witnesses
  and the Engine's foot (`Apotheoses.draw/steer`), pace config `transcendAssaultPace`.
- The Trial (`rune/Reflections`): platform of calcite/quartz bricks (radius 7) laid in air at the Ladder's top, a rift
  (`RiftPacket`, client `client/rune/TranscendRifts`, shape `core/visual/RiftShape`, offline preview
  `tools/rift_preview.py` -> `tools/rift_preview/`) tears open over 3.5 s and the Reflection steps out: a foe
  `Doppelganger` spirit of the bearer in white gold, their armour and main hand copied, the seed relic lent to its
  `RelicBearer`; health 12x the bearer's (+50% per extra fighter on the platform), blinks behind its target with a
  shimmer tell. `BossFights.REFLECTION` profile (build-aware difficulty). Lost if the bearer is off the platform 30 s,
  off the server 60 s, or 12 minutes pass; a restart mid-Trial loses it kindly.
- Endings come back through `Transcendences.ended` (`tr_state` won/lost) and pay out on the next cycle. Won:
  `Transcendence.ascend`, item tag `RelicforgeBoundTo` (bearer; `CastingService.press` thunks anyone else), Spires
  emptied and untithed, the bearer's and present Crew's deeds spent, a `TranscendenceData.Transcended` record (chorus =
  players near). Lost: each Spire keeps 75% of its bank, Essence back, Tithes kept.
- Not playtested.

## rf523: Transcendent's payoff and lore (step 6 of 6)

- Reflection call (8A): sneak + Unleash on a Transcendent relic (`transcend/ReflectionCall`, hooked first in
  `UnleashPacket.handle`) calls an ally `Doppelganger` spirit of the bearer in white gold for 45 s, lent the relic (its
  bound tag stripped), 2.5x the bearer's health, through a brief rift; 20-minute rest per relic in the player's
  persisted data (`relicforge_reflection_rest`). Deviation: sneak + Unleash, not a held Unleash, so the calamity's tap
  keeps firing on press.
- Ledger: a TRANSCENDED tab (`LedgerView.Tab.TRANSCENDED`, `LedgerView.Transcended`, synced in `LedgerData`, filled by
  `TranscendenceData.ledgerRows`), shown only once a relic has transcended: relic, bearer, day, everyone there.
- Sky: one fixed white-gold star per Transcendent relic in the overworld's night sky (`TranscendStarsPacket`,
  `transcend/TranscendSky` on login and on each new one, client `client/rune/TranscendStars`, AFTER_SKY, SKY_WASH).
- Lore: Archivist journal entries 13-17 (`Journal.CLIMB_FIRST..LAST`, lang `archivist.relicforge.journal.13..17`), the
  cured voice remembering the one that climbed, each hiding a rule; they read clear (`JournalText.eaten` 0), are
  keepsake pages only (`markRead` refuses them), found in Fallen Ladder chests.
- Fallen Ladders (`core/rank/FallenLadders` layout on a 4096 grid from the world seed, 35% of cells, inside the dome;
  `transcend/FallenLadderFeature` per chunk via biome modifier `fallen_ladder`, registered on `DomeWallFeature.FEATURES`):
  a burnt-out crucible, a gapped Ladder stump 18-31 tall with two calcite figures locked together on top, a chest of
  Climb pages; and four old Witness stumps, one per quarter 788-988 out, each with a 3x3 block mural of its house's trophy.
  No runes carved on them (deviation). Test: `FallenLaddersTest`.
- Witnesses within 768 of an Apotheosis Engine never wake (`witness_close`): no banking, a low hum, and crown light
  drifting the way it should move (`Witnesses.nearestEngine/lean`, looked up every 30 cycles).
- Guide: the Engine page's margin note ("it stopped at the lid. we did not."); the Witness page is the Array's guide page.
- Not playtested. Not built from the design: the Engine page's greyed fifth-rank silhouette (a note line only), the awl's
  ghost lines towards each quarter, keystone trophy-shaped inlays, stale-Tithe ash at the Spire (ash shows at the Engine
  on a refused Kindle instead).

## rf526: Fallen Ladders in worlds made before them

Not playtested. Jams asked how Transcendent fits an existing world: the Array, Spires, Climb and Trial are player-built
and work at once; the Fallen Ladder ruins are worldgen, so only new chunks had them (and journal pages 13 to 17 were
only in their chests).
- `transcend/FallenLadderRetrofit`: every 5 s, for each overworld player, the pieces within 256 blocks
  (`FallenLadders.near`) whose chunk is loaded and whole are settled once (`TranscendenceData` "Ruins", chunk middles):
  found standing (a Ladder's cap two in from its middle, a Witness's stone-brick column top), built with
  `FallenLadderFeature.build` (same blocks and seed as worldgen, floor at MOTION_BLOCKING_NO_LEAVES), or left out when
  anything made is in its 13 by 13 by 38 footprint (a block entity, a relicforge block, planks, glass, doors, stairs,
  slabs, fences, wool, beds, rails, storage blocks...). A left-out piece is never tried again.
- `Prelude.tornPage`: once CURED, an Under-Archivist let go drops a Climb page (13 to 17), so the lore never hangs on a ruin.
- Previews: `tools/transcend_preview/render.sh <out dir>` (ruin, old Witnesses, a built Array, a site map).

## rf524: cornerstones 24 to 30 (Atlas, Dreamwalker, Seals, Magnetism, Prism, Bound Beast, Flash Marks)

Jams (2026-10-24) approved 24-30 from `relic-powers/cornerstone-rites-ideas-3.md` (not 21-23). DESIGN "The third
cornerstones, 24 to 30" has the rules and numbers. Each is wired the usual way: `Rites` + `RiteRuntime` (PLAYER_ONLY),
entries after `AtlasEntries` in `DefaultAxisPool`, effects in `Primitives`/`EffectPrimitives`/`PowerExplainer`, demos,
`CastingService` rite ids, `RelicItem` deliveries, a test each plus `CornerstoneBindingsTest`; advancements
`cornerstones/<id>` and `<id>_mythic` (tools/gen_advancements.py).
- New shared helpers: `Props` (block/item/text display props, `turn`, `pose`, dropped when loaded back from disk) and
  `TestLang`-checked panel texts (`PanelTexts.walk` in tests).
- Pocket arenas: Dreamwalker dreams at X 8192+96n, Z -24576; Bound Beast dens at X 8192+64n, Z -26624. Both release
  their forced chunks on server start.
- New item: `seal_talisman` (a sealed thing as an item).
- Things worth a look in play: tails riding the player (display entities as passengers, re-posed every other tick),
  Flash Marks blades riding marked creatures, a rampage steering the player by velocity, Prism props on shoulders.
- Motif `afterimage` already existed, so Flash Marks' motif is `flash_image`.
- Fix found on the way (new entries moved a roll): `Ascension.rise` let a new payload provide a tag an existing motif
  or modifier excludes (seed 397: `secondary_activation` shut out by `sneak_move`); their excludes are shut out now.
- Not playtested.

## rf525: cornerstones 32, 33, 34, 36, 37, 38, 40 (Ritualist, Warband, Ravenous Edge, Phoenix, Starchart, Mindlink, Barrier Arts)

Seven more cornerstone rites from `relic-powers/cornerstone-rites-ideas-4.md` (31, 35 and 39 not built). Each has a rite
kind, state on the stack, a panel page, supporting entries, Rare/Fabled/Mythic tiers and a lone bonus; none sends chat.
Tests: `CornerstonesFourTest`. Not playtested.

- **Phoenix** (`core/phoenix`, `phoenix/PhoenixService`): a fatal blow is refused and you rise in fire. The cost: you
  come back **Ashen** (no healing from anyone else, no crew revive), and the flame sleeps 3 in-game days of *online* play
  (Fabled 2.5, Mythic 2; `slow_ash` trades a shorter Ashen for +1 day). Nothing shortens the sleep. Payload `cinder`,
  motif `last_flame`. Heal paths check `PhoenixService.mayHeal`; `CrewDowned`/`Revival` check `ashen`.
- **Barrier Arts** (`core/barrier`, `barrier/*`, `client/barrier/ClientBarriers`, `BarrierPacket`): boxes closed round a
  target (box/cage/nested/crush); a tighter fit holds longer. Delivery `box_in`, payload `encase`, motif `crush`,
  modifier `true_edge`.
- **Mindlink** (`core/mind`, `mind/MindlinkService`): link allies and pets (sight, shared pain, a strength share that
  grows with time held); Mythic "one mind". Delivery `mind_reach`, payload `intrude`, motif `shared_pain`, modifier
  `wide_web`. It does not lean on sound relics (sound reads as psychic but belongs to Sonance).
- **Warband** (`core/warband`, `warband/*`): recruit villagers/mobs as named soldiers who rank up, orders and
  formations, a banner (Fabled), holding while away (Mythic, 3x3 chunks kept loaded). Fallen are remembered. Delivery
  `muster`, payload `call_to_arms`, motif `battle_standard`, modifier `drillmaster`. `Allies.of` counts your soldiers.
- **Ravenous Edge** (`core/ravenous`, `ravenous/RavenousService`): kills feed diets that grow branches; Fabled fuses
  two grown (level 2) branches, Mythic a final form. Payload `devour`, motif `glut`, modifier `picky_eater`.
- **Ritualist** (`core/ritual`, `ritual/RitualService`): draw a circle, set candles and offerings, perform at the right
  time; Rare small rituals, Fabled area ones, Mythic the great rite (biome for a day, restored from biome-source
  noise). Delivery `inscribe`, payload `anoint`, motif `vigil`, modifier `quick_rite`.
- **Starchart** (`core/star`, `star/StarchartService`, `client/star/ClientStars`): chart stars seen only by you, draw
  constellations on the panel, call them; Fabled names, Mythic starfall. Delivery `star_call`, payload `starmark`,
  motif `alignment`, modifier `cloudless`.

Also: `Ascension` no longer adds a payload or motif that a kept later entry excludes (a latent rank-up incoherence the
new entries' RNG shift surfaced). Network protocol bumped.

## rf527: live relic panels

Jams asked for relic panels whose values change (fold cooldown, Prism charge, ...) to update while open.
- `panel/Panels`: sessions know whether their panel is on screen (`watching`, set by `PanelWatchPacket` from
  `PanelScreen.init`/`removed`) and the JSON last sent. A server tick every `LIVE_EVERY` (5) ticks rebuilds each watched
  panel and sends it only if the JSON differs; panels over 32 KB at most every `BIG_EVERY` (20) ticks. A subject that
  resolves to null (relic gone, walked off the face) stops being watched.
- Generic: every `PageSource`/`RiteHandler.panel` page is live with no per-page code. Pages must stay cheap and free of
  side effects when built, since they're now built a few times a second while open.
- The client already swaps a refreshed panel in place (tab, scroll, typing, slider drag kept). Protocol bumped to 106.
Not playtested.

## rf528: cornerstones 24 to 30 polish, Bound Beast removed

Jams asked for a quality pass over the rf524 cornerstones and for Bound Beast to go (its rampaging, trust-fed beast
didn't fit the mod). Bound Beast is gone entirely: rite, `beast/` and `core/beast/`, its entries (`beast_claw`,
`rampage`, `tamed`), advancements, lang and `Props.pose`. Shipped data re-exported (entry orders shift down by the
removed entries). Relics that rolled it before simply lose the rite kind.

Polish (see DESIGN "The third cornerstones" rf528 note):
- `Allies.takesAlong(caster, e)`: crew, team-allied players, your tamed pets, your Dominion/summoned servants. Used by
  Atlas folds, Flash Marks carry, shared dreams (and Prism shoulder prisms, Magnetism charges on players outside PvP),
  so nobody gets moved by a stranger. Co-walkers in a won dream get XP too.
- Seals: block/fluid release goes through `Casters.mayEdit` (claims, the dome wall); villagers and named creatures
  can't be sealed.
- Prism: `PrismOptics.trace(..., clear)` so a beam only reaches a prism with no wall between (PrismTest covers it).

Not playtested.

## rf529: cornerstones 42, 43, 45, 49 (Hexcraft, Fateweaver, Clay Art, Cultivation)

Jams approved these four from the fifth brainstorm (`relic-powers/cornerstone-rites-ideas-5.md`); DESIGN.md "The fifth
ten" has the rules and numbers.
- Hexcraft: `core/hex` (Hex, Effigy, HexAct, HexCurse, HexSpec, HexPanel, HexEntries), `core/rite/HexcraftRite`,
  `hex/HexService`. Delivery `hex_doll`, payload `lock_of_hair` (primitive `take_lock`), motif `sympathy`, modifier
  `strong_link`. Fits any relic (HIT lock chance off the doll).
- Fateweaver: `core/fate` (Loom, Knot, FateSpec, LoomPanel, FateEntries), `core/rite/FateweaverRite`, `fate/FateService`,
  `fate/FatePacket` (registered last in ModNetwork), client `client/vfx/FateThreads`. Delivery `weave`, payload `knot`
  (`fate_knot`), motif `shared_fate`, modifier `long_thread`.
- Clay Art: `core/clay` (ClayDesign, ClayBook, ClaySpec, ClayPanel, ClayEntries), `core/rite/ClayArtRite`,
  `clay/ClayService`, `clay/ClayContent` (entity `relicforge:clay_figure`, own init line in RelicForge),
  `entity/ClayFigure`, client `client/ClayFigureRenderer`. Delivery `sculpt`, payload `clay_seed`, motif `chain_blast`,
  modifier `fine_clay`.
- Cultivation: `core/cultivate` (Cultivation, CultivateSpec, CultivatePath, Technique, CultivationPanel,
  CultivateEntries), `core/rite/CultivationRite`, `cultivate/CultivationService`. Delivery `cultivate`, payload
  `qi_strike`, motif `foundation`, modifier `steady_heart`.
- Fateweaver, Clay Art and Cultivation fit only their own delivery; their payloads work on any relic without binding the
  rite. Shared aim helper `rite/Aim`.
- Wiring: Rites, RiteRuntime (+PLAYER_ONLY), DefaultAxisPool (appended last), Primitives, EffectPrimitives,
  PowerExplainer, DemoRelics (12 demos), CastingService cornerstone set, `tools/gen_advancements.py` (8 advancements),
  lang, shipped data. Tests: HexcraftTest, FateweaverTest, ClayArtTest, CultivationTest, CornerstoneBindingsTest rows.
- Not playtested. Worth a look in game: owl flight feel (client-driven like a horse), figure pathing on walls, clay
  crater sizes, tribulation strike damage at high realms, the attribute gains' size.

## rf531: the element ring guide page returns, after a failed altar seal

Jams (2026-10-24) wanted the old "clashing elements" page back, gated on failing the Resonance Altar. The element ring
(ElementWheel, caption guide.relicforge.page.relics.elements; cut in rf391) now sits after the altar page in the
workshop's stages section and waits on `relicforge:workshop/out_of_tune`, a hidden advancement with no toast and no
chat line (gen_advancements.py QUIET set). WorkshopService.result grants it on an altar collapse or a played seal
scored under Plain; walking away (abandon) doesn't count. Not playtested.

## rf532: clay spider and centipede legs reach down and walk

Jams saw the clay spider's legs pointing at the sky and not moving. `ClayFigureRenderer.Body.leg` sloped them up (wrong
sign on the hip tilt) and the walk read `getDeltaMovement`, which the client never gets for this mob; it now slopes legs
down to the ground, fans them front to back, and steps alternate sets by distance moved since last tick (`xo`/`zo`).
Not playtested.

## rf533: escaping the Leviathan's mouth no longer leaves your camera riding it

Jams saw a player's camera stay stuck to the Leviathan after getting out of its mouth. The dismount guard in
`AbyssEvents.onDismount` ran on the client too, and the tracker sends the passengers packet before the synced `HELD`
id, so the client still thought it was holding you, refused the dismount and kept you riding it client-side. The guard
is now server only (the client follows the server's passengers packet). Also: `Leviathan.tickHeld` lets off any
passenger that isn't the one it holds, and `LeviathanEvents.onTravel` lets you go before a dimension change (portal,
/tp, relic), where the guard used to refuse the dismount. Not playtested.

## rf534: Clay Art shaping reworked

Jams found the sculpting step too simple (click every hinted cell). Now (`core/clay/ClaySculpt`, DESIGN "Clay Art"): the
lump comes out of the pouch, clay is moved cell by cell and must stay joined (loose bits crumble), lines are scored as a
finish, every touch dries it (fires itself at dry), with both-hands mirroring, squash and dampen. Silhouettes gained `o`
line cells; snake and centipede silhouettes were redrawn so they hold together. ClayBook's `sculpting`/`grid` fields
became one `ClaySculpt sculpt` (old boards in saves are dropped; the book is kept). Panel preview type "clay" turns
the figure (`PanelScreen.clay`, `ClayFigure.previewAs`); touch sounds in `ClayService` apply. Not playtested: the touch
budgets (`ClaySpec.wet`) are the thing to feel out.

## rf535: Starchart's real stars shine through the dome's screens

Jams picked this from previews (`/mnt/project-files/indoor-sky/starchart/`). Under the overworld dome a Starchart
bearer's stars are the real ones behind the sky screens: each burns a small square hole through its panel (dark,
with a faint warm rim), with a blocky warm point inside, a soft square glow and a faint cross glint, gold once charted.
They're fixed to the real sky (StarField), so the screens' painted lattice drifts past them; above about seven
degrees only (lower ones would sit on the fog bank). When the screens glitch to the bare vault there are no holes and
the stars shine half again as bright. The dome draws them itself straight after its sky
(`IndoorSky.Effects.drawSky` -> `ClientStars.overDome`) with the skies' shaders (`SkyShaders.color`/`depthOff`),
so under a shader pack they go on over the pack's picture with the dome. Off the dome (indoor sky off, the Annex)
they're drawn at AFTER_SKY as before. Gameplay checks (night, open sky, rain) are unchanged. Not playtested.

## rf538: Distant Horizons doesn't generate far terrain in the Backrooms

Jams asked for DH's distant generation to be off by default on the Backrooms levels. DH asks each of its levels every
tick whether to run distant generation (`shouldDoWorldGen`), and its API has no per-dimension switch, so a second DH
mixin (`mixin/compat/DhLevelWorldGenMixin`, `@Pseudo`, targets DH core's `AbstractDhServerLevel` and `DhClientLevel`,
which have no `_forge` copies in DH 3.3.3) answers no in every `BackroomsLevels` dimension, the Abyss included
(`DistantHorizonsCompat.generationOff`). The server level covers single player and DH generating on a server; the
client level stops a client asking a DH server for far terrain. Server config `backrooms.distantHorizonsGeneration`
(default false) turns it back on. LODs from chunks you've actually loaded still build and draw (the Abyss already
hides DH rendering in its fog). The log says "distant generation off in the Backrooms" the first time it applies.
`tools/compile_stubs` gained `CallbackInfoReturnable`. Not playtested.

## rf540: Writs, large inscriptions that wake ordinary Works

Jams found one keystone rune too cheap for an arcane machine; design and previews in
`/mnt/project-files/automation/inscriptions/` (answered W1-W12 all A; this is steps 1-3, grand writs wait on a check-in).
Core (pure, `WritTest`): `WritLattice` (wall-wide lattice, 4 dots a block, wall = coplanar open frame joined to the
anchor and touching the module, reach 6), `WritBook` (data `writ/` + `writ_mark/`), `Writs` (the reader: seal, nested
loops by area, spokes, chambers by centroid angle, beads, blots, marks DARK/LIT/DIM/CRACKED/BLOT), `WritExample` (the
guide's regular writs: radii Crude 3/6 with its side corners notched so it fits a 3-wide wheel, Tempered 3/9 on a
5-wide wall, Resonant 3/9/13 on a 7-wide one; every module x tier x focus is read back whole by the test), `WritPanel`
(the Writ page, widget `writ`). Runtime: `Inscription.writ` + `needsWrit` (set when a non-grand module is freshly carved,
so old keystones keep running), `ModuleState.formed`/`reading`, `WritService.gate` wraps every `Shapes.find` of a
module in `WorksRuntime` (a stale bent drops the focus element, blots multiply `Node.cost` and Anchor Mana);
`InscriptionService` adds the Writ page to any face of a writ's wall, `lose` drops lines over a broken block; the
keystone's sync entry carries the writ (`InscriptionSyncPacket.Entry.writ`), drawn by `client/rune/ClientWrits` block by
block (a keystone under its own writ's seal hides its little rune). `PanelAction.MAX_VALUE` rose to 2400 for writ lines
only. Rubbings carry a whole module's writ. Guide: `WritDemo` (cutting, all modules, marks); `GuidePreview` loads the
writ data. Not playtested: how fiddly a 9-step ring is to drag on the panel is the thing to feel out.

## rf541: writ guide pages say how things are; the module page keeps its tier names

Jams: the modules page clipped its Crude/Tempered/Resonant names, and the writ pages read like patch notes ("a module
carved now sleeps"). `WritDemo.modules` leaves 12 px under the walls whatever the page height; the captions say how
writs work rather than what changed.

## rf542: Grand writs and the waking rite

Steps 4-5 of the writs design (`/mnt/project-files/automation/inscriptions/writs-design.md`), DESIGN.md "Grand writs".
Core: `Writs.Spec` gained `eye` (no seal: the anchor block's middle is the writ's), `beadWords` (a countersign, any
order; a wrong mark of the right kind cracks) and `bond` (a straight line from the outermost loop to a wall edge dot,
`Writs.edge`); `Reading` gained `bond` and `chambers` (which chamber each stroke fills, `chamber(k)`); mark `GUTTER`.
`WritBook.Grand` (crown 5, folios of 6, countersign 3) from `writ/<grand>.json`; `GrandWrits` builds crown/folio specs,
the world's lost words (`lost(kind, seed)`, 2 Fabled / 3 Mythic, never the matter chamber, from `chamberWords()`) and
countersigns (`whenOf(trigger)`). `WritExample.of(spec, .., bond)` draws eyes, countersign beads and bonds;
`GrandWritTest` reads every folio of every grand work back whole (with and without eyes) and checks bonds, wrong
countersigns and guide words in lost chambers. Runtime: `Inscription.folios` (+ `stencil`), `needsWrit` now set on
grand keystones too (carving and rubbing); `WritService.gate` reads a grand writ (`grand()`: crown + each folio matched
greedily to its best data folio, walls must not overlap); `Found.which` (0 crown, then folios) drives the Writ page,
carve, scrape and `lose`; sync sends every writ of a keystone ("~" between), `ClientWrits` keeps a list per keystone and
flickers GUTTER lines. `GrandRite` (state on `ModuleState.rite`, not saved) runs from `GrandWorks.ready` once the wake
charge is in: gutters a chamber per tended folio for 160 ticks, `WritPanel` `retrace` mode turns the next drawn line
into a `RETRACE` change judged by word, a miss removes the word's line and leaks a quarter of the wake, all held flares
and wakes. Status `grand_rite`. Grand rubbings carry folios (tag "Folios") and lay `ins.stencil`; the writ widget draws
`ghost` lines. `WritLeafItem` + `WritLeaves` (blank in loot, written on first inventory tick from the overworld seed;
chests rank >= 3 at 4%, `DepartmentHead`/`Leviathan` death loot at 35%); `client/rune/WritLeafScreen` draws
`WritDemo.leaf`. `GrandLostPacket` (protocol 108) sends lost chamber places on login for the guide's `WritDemo.GRAND`
page (scratched chambers); `GuidePreview` fakes seed 0. Not playtested. Things to feel out: narrow grand frames need
frame tablets to hold a 7-wide folio; whether 8 s per gutter is fair; Leaves not yet in Hold vaults, Annex caches or the
Archivist finale.

## rf543: grand writs, the rest: narrow walls, bonds that meet, more Leaves, the writ lighting up

Jams asked for the four grand-writ pieces rf542 left out. Narrow walls: `Writs.Spec.narrow` (loops reach two steps
less), `WritExample.radii(spec)` (narrow folio 3/6 notched with six spokes, narrow crown 3/6 notched/9);
`WritService.narrow(wall, wide)` picks it (crown under `CROWN_WIDE` 7, folio under `FOLIO_WIDE` 5); `WritExample.place`
now keeps a word's middle inside its chamber's angle and (given a wall) on the wall. Bonds: the reader collects every
bond (`Reading.bondEnds`), the crown needs one too, `WritService.ends` turns bond ends into world points and
`GrandWrits.bound` walks them from the crown (`MEET` 1.25 blocks); only bound whole folios count, and
`ModuleState.bound` keeps the order. `WritExample.on(spec, .., wall)` runs a bond to the wall's edge (tests and the
guide use it). Lighting: `GrandRite.State.lit` lights one bound writ a cycle before gutters start; `GrandRite.unlit`
darkens the rest in sync. Leaves: `BlightRewards.cache` (Hold vaults, 25%), `AnnexPay.site` (30%),
`WritingService.reward` (one each). `GrandWritTest` covers narrow writs on 3- and 5-wide walls and the bond graph.
Not playtested; 1-wide columns (Stormspire, Aegis) still need a frame tablet beside them for any writ.


## rf547: Backrooms decor audit: clocks, noticeboards, payphones, lamps and keys hang on real wall

Jams asked (2026-10-25) for an audit of where the Backrooms put clocks, posters and the like. `core/backrooms/DecorAudit`
fills a level chunk by chunk and checks every tile: wall-hung things (`wallFacing`) have a full wall block behind them
and nothing solid right in front, chalkboards can be seen, ceiling-hung things have a ceiling (or a chain) over them,
furniture stands on something. `DecorPlacementTest` keeps every walkable level clean (seeds 3-4, 3x3 regions, 2
epochs); `tools/backrooms_audit/run.sh [seed] [regions] [epochs] [level...]` prints it for a bigger sample with spots
to shoot, and `run.sh dump level seed x y z [epoch]` prints the tiles round one. Fixed: School lockers, noticeboards and
fountains in front of classroom doors and clocks on doorways (`plainWall`/`wallBehind`; the canteen clock only on its
north wall), caged lamps floating in gym doorways; Mall payphones on shutters, shop windows and facing escalator
cladding (`openInFront`); Boiler valves on doors and decor buried in stair flights (`stairsAt`); Hotel sconces facing
stair undersides and reception pigeonholes over open air or a dumbwaiter (`plainWallNorth`); Parkade roof lamps facing
roof walls; chalkboard backs now match the dado band (models 0-8, `Tile.BOARD_LOW` for a blank board's lower block,
chalkboard VARIANT 0-9). Every `wallBehind` refuses a wall line in the next region (drawn at that region's epoch;
`shuffleStaysInItsRegion` caught it). Not playtested.

## rf548: Lobby generation steps 1-4: shaped rooms, wall decor, furniture, odd and great rooms, mezzanines

Jams approved the generation proposal (https://claude.ai/artifact/2S4JXtCenifo3ZVct7KSuZ, all A) on 2026-10-25; this
is G1 + G7 + G2 for the Lobby. `BackroomsLayout.Sampler.shape` gives a cell a shape inside its walls (`SHAPE_STUB`,
`SHAPE_CORNER`, `SHAPE_NICHES`, `SHAPE_PILLARS`, `SHAPE_BOX` with a fake door), only against `plainWall` sides (a wall
line with no doorway or office door, in the cell's own region, not against a set piece), never in a wall's end blocks,
so every way in stays clear and the cell stays in one piece. `Sampler.furnishing` gives a plain (unshaped) cell a wall
run (`RUN_` kinds, a block out from one plain wall, never in its end blocks) or an island (`ISLAND_` kinds, a block
clear all round); `Sampler.decor` hangs one of the `Tile.OFF_` fittings on plain wall of the column's own region with
an open column in front, light switches beside doorways. Holes skip shaped and furnished cells; arrivals skip
furniture. New blocks: `office_fixture` (`OfficeFixtureBlock`, `Tile.OFFICE_FIXTURE`, wall-hung, no collision) and
`lobby_furniture` (`LobbyFurnitureBlock`, `Tile.LOBBY_FURNITURE`, the vending machine glows); models and textures from
`python3 tools/gen_backrooms_levels.py lobby`. All new rolls use new salts (101-128, 111-114), so the old edges, moods
and pieces are drawn exactly as before; already generated chunks keep their old rooms until their region shuffles
(GQ4 A). `DecorPlacementTest.lobbyWallsHaveThings` and the decor audit cover it; the Lobby connectivity tests caught
a niche cut off by a hole. G3: `BackroomsLayout.rooms` (seed "rooms2") opens crooked runs of 2-5 cells into odd
rooms, now and then a corridor along a region's narrowest row of cells, and a great hall (`Region.hall`, 3-5 by 5-8
cells; its lights mostly dead or flickering); it only ever opens edges, never next to a set piece. G4:
`Sampler.mezzanine` (about 3.5% of roomy plain cells, 6% open plan) takes a cell's floor away but a one-block ledge
round its walls, over a plain full-height cell a floor down (never two storeys of drop); small holes skip cells over a
mezzanine. G7 roll-out: `GridLevel.wallFitting` hangs the same
`office_fixture` parts on the School's corridor walls (not by lockers), the Hotel's corridor walls (not by a door's
sconce, the lobby or a lounge; `HotelLevel.wallBehind` keeps to the column's region), the Boiler Rooms' plain brick
and the Mall's concourse plaster (`fitOut`, between the corners, `openInFront`), each with its own short list and
weights (salts 151-152). The other levels' room shapes (G1/G3) are next, then G5 wrongness, G6 zones, G8 set
pieces. Not playtested.

## rf549: crooked odd rooms on the grid levels (generation step 3 roll-out)

`GridLevel.crooked` opens a few crooked walks of 2-5 cells into odd rooms after the maze is drawn (Library 3, School 3,
Pool 3, Boiler 3, Hotel 2, Mall 2 per storey; seed "crooked"). It only turns interior WALL edges between two cells into
OPEN, never border edges or doors, and stays clear of each level's big rooms (gym, canteen, ballroom, lounge, atrium,
pool halls, boiler hall, plant) and its stair cells, so the maze's own rolls and every way through are unchanged; cell
roles that count ways (dead-end shops, guest rooms) just see the extra opening. Parkade untouched. Decor audit clean on
seeds 23 and 5, full suite green. Not playtested.

## rf554: the Blight toned down, its escalation behind player choices (T1-T14 all A)

Design: project files `blight/blight-tone-down-design.md` (Jams 2026-10-25: "too aggressive... put it behind more player
agency"; answered all A). One pure rule set, `core/blight/BlightPace` (+ `BlightPaceTest`), and game rule
`relicforgeBlightPace` (0 calm, the default; 1 standard = the old seeding and escalation). Protections hold at either pace.
- **Seeding (T1, T2, T12):** only round players with their own `Step.AWOKEN`; calm 1/120 a minute per player, overworld
  only, ring as far as the server's view distance allows (`seedRing`: view*16-28, 96-320; the 160-320 in the doc would
  never load at view distance 10). Threads (G1) still root a Hive for each Crew as before.
- **No escalation on its own (T4, T5):** `Convergences.look` (neglect) and Hold ascension are off at the calm pace.
- **Summons (T6):** a full Reprisal no longer calls the Hive Mind. `blight/spine/Summons` grows `blight_summons` at the
  last overworld Heart the Crew broke (`Spine.Book.lastHeart`), or 16-32 blocks from them away from homes; striking it
  (owner or Crew-mate with a full Reprisal) runs `Reprisal.answer`; others' blows thunk; broken, it regrows.
- **Heart Seed (T3):** every broken Heart drops `heart_seed`; planted (`Hives.maySow`: rootable dimension, 160 from
  homes, 512 from spawn, 80 from Hives) a `blight_heart_seed` block roots a Hive after 12000 ticks at the Crew's band
  strain - 5 (`Hives.sow/sprout`, saved as "Sown"). Dug up, the item drops back.
- **Stirred (T7, T10):** `Hive.stirred` (Heart struck, Lord killed) / `budded`: calm, a Hive only spreads once per wound,
  and only a stirred Hive finds or starts villages (already-found villages wait; ones mid-take finish).
- **Homes (T8):** `Hives.homeNear`: no Hive roots within 160 of a settled chunk or an online player's respawn point; a
  chunk settles at 4 placed blocks (was 8) and at once when a bed is placed.
- **No theft (T9):** `Tenders.TAKES_FROM_PLAYERS = false` (no chest stealing, no taking player blocks).
- **Fewer mobs (T11):** creatures only catch it in the inner third of the territory after 60 s (calm), wound spread only to
  `Enemy` mobs, caps 30 per Hive / 24 shared.
- **Strain (T13):** `Hive.watched`: age counts only on beats (a player within 160); older saves keep their whole age.
- **Live world (T14):** existing Hives load unstirred (calm); arcing Convergences finish; `/relicforge blight cleanup
  stale [confirm]` brings down unloaded Hives with no player or respawn point within 1024.
Models/blockstates/loot/lang: `tools/gen_tone_down_blocks.py` (reuses the Heart, knot and lattice textures). Guide captions
for corruption/hives/convergence reworded. Not playtested.

## rf560: audit P12 (pushed as "rf558: audit P12"; rf558 also went to P5), the Blight and the finale polished (06 B/C/F/H, Jams all A)

Audit: project files `polish/audit-2026-10-25/06-blight-archivist.md` (findings 4-7, 9, 10, 14-18, 20-22; Q13/Q14/Q36/Q37 A).
- **Heart (finding 9):** `HeartFight.rescale` every 100 ticks sizes the Heart (`HeartProgress.fallenHealth`) and live
  tendrils (`bloom`) for who's in the chamber now, keeping each one's health share.
- **Dying inside (10):** `Inside.onDeath` notes who fell while the chamber fight runs; `Inside.onRespawn` + `bringBack`
  (next server tick) sets them down by ring three's nearest great eye (`socketNear`), where the lift into the chamber rises.
- **Holds at the calm pace (4, Q13 A):** `BlightPace.digs`: fed 40 and a day old as before, or stirred 2 minutes ago with
  12 food, half a day old (`STIRRED_DIG_*`). `Holds.ready` uses it at either pace.
- **Throne ascension by choice (6):** `Holds.feedThrone`: a Heart Seed used within 8 of a built Throne's middle (Sovereign
  standing, no Crucible, not collapsing, `Crucibles.allowed`) runs `Holds.ascend`; `HeartSeedItem.useOn` tries it first.
- **Stale cleanup (7, 18):** `Hive.seen` (saved "Seen", set on every beat); `Hives.stale` needs 7 days since, no player or
  respawn point within 1024 (`HomePoints`, a SavedData of every player's spawn kept while offline: set-spawn, login,
  logout) and no Hold. `Hives.collapse(..., silent)`: the cleanup drops and says nothing. `homeNear` uses `HomePoints` too.
- **Summons (14, Q36 A):** `Spine.Book.summonsAt` (saved "SummonsAt"); `Summons.tend` withers one left `SUMMONS_WAITS`
  (Reprisal eased to 6); its own owner sneak-striking it dismisses it (Reprisal 0, 4 ichor). Still visible to all.
- **Stirring (16):** `Takeovers.stirred` restarts a found village's warning the first time its Hive is wounded;
  `Hives.stirredTell` makes a wounded Hive's Heart beat fast (sculk pops, sparks round it, a quick heartbeat).
- **Text (17):** guide Hegemon origins caption/tips and the Ledger dethrone line rewritten for the calm pace (Heart Seed
  into a Throne, Summons struck); Heart Seed and Summons tips on that page.
- **Lord and Warden (21):** `LordCrown` (client, `RenderLivingEvent.Post`): 7 chitin plates with lit tips over a Lord, 5
  over a Warden, turning and flaring on the beat. Lord moves in `BlightForms`: Vein Lash from phase 1 (`HiveLord.LASH_*`:
  a fan of 3/5 lit veins toward you, burst after 24 ticks) and Lattice Snare from phase 2 (a ring closes on your feet,
  30 ticks; inside, slowed hard for 2.5 s plus the aspect's own: `HiveLord.snare(Aspect)` burn/dark/weaken/choke).
  Wardens use the snare from the start (their floor's aspect).
- **Sovereign (22, Q37 A):** phase 1 opens with the floor splitting (`Sovereign.SPLIT_*`: 4 cracks across the hall, 50
  tick tell, then a burst), phase 2 with the walls closing (`CLOSE_*`: a ring runs in to 45% over 140 ticks, anyone left
  outside struck every 10 ticks and shoved in). Its own voice: `BlightVoices.SOVEREIGN_*` (say.sovereign.*), with its
  host's ambient/hurt/death as a quiet late layer (`BlightSovereign.withHost`).
- **The giant (5, Q14 A):** `Ascension.lastStand`: the Ascend key works in the chamber during the Heart's last stand.
  `TheHeart.giantBlow` knocks a gathering burst out of the rooted Heart; `Ascension.shelters` spares friends within 7 of
  a giant standing between them and the Heart. The old overworld pieces stay behind the test command.
- **Scaling (20):** `SetPieces.online` counts players within 400 of the tear (or Ascended), not everyone online.
Not playtested.

## P14a: data fixes from the 2026-10-25 audit

- Four advancements never loaded (`workshop/splash_oil`, `workshop/sealed` and its child `workshop/dose`,
  `relics/blighted_sigil`): their icons named item-model overrides, not items. `tools/gen_advancements.py` now takes an
  icon as `(item, nbt)` for a model variant (the flask with a splash brew or a seal, a Blighted Tessellation stone).
  `AdvancementIconTest`: every icon of ours has an item model and an item/block name, and every parent exists.
- Ring-three inkwells name no glow texture below charge 2 (`tools/gen_inside_blocks_v2.py`).
- Uncommon leather leggings were the only uncommon piece with an empty lit/glow layer: a laced fly lit from Uncommon
  (`tools/gen_armor_model.py`).
- Lang: `clay_figure`, the Archivist seats/mote/slab, biomes `dark_between` (The Dark Between) and `witness` (The Witness).
- Orphans removed, and their generators no longer write them: `models/item/annex_cache`, `mall_arcade_top_off` (and its
  `mall_arcade_screen_off`), `item/relic`, `item/artifact/model/{cloth,hide,mail}`, `block/archivist_vane`,
  `block/parkade_deck_side`. `item/empty_{ring,charm,amulet}` stay: `menu/CoreMenu` builds their names.
Not playtested.

## P7a (audit 2026-10-25): floor stock numbers and bugs

Report `/mnt/project-files/polish/audit-2026-10-25/01-relics.md` package A (Jams Q1 A: floor stock equal but flavoured).
- **Complimentary:** a `still_for` rule that refunds now spends the stillness (`MotifRuntime`, refund case), so only the
  next cast after standing still is free.
- **Self harm once per cast:** Minibar and Blood Oath `self_damage` carry `"target": "self"`.
- **Deliveries:** Endless Hall `targets 1` (the rail it draws now pierces once); Paper Planes `targets 2`, no `multi`,
  cooldown 3 (P7b turns it into a missile); Wave Machine radius 4, cooldown 4; PA System radius 5.5, cooldown 4.5;
  Steam Line provides `angled`.
- **Saturation:** 1 tick on every-cast payloads (Almond Water, Free Sample), 4 ticks on Food Court (each tick is 1 food).
- **Triggers:** Flicker every 6 s, Dust Settles every 8 s.
- **Modifiers:** Compact needs area/zone/centered, Markdown needs a ranged shape, Long Hallway angled/area, Assembly Line
  damage; twin tags `twin:cheaper` (Compact, Markdown), `twin:reach` (Long Hallway, Olympic Size + extended_range),
  `twin:wider` (Suite, Large Print), `twin:quick` (Assembly Line + quick_cast).
- **Charges:** Room Key 3 + 0.25/tier at share 0.3 (2.4 relic-hits at Mythic, a javelin's worth); Light Tube and Wheel Clamp
  grow +1 at Rare like their built-ins.
- **Weapons** within ~10% of the built-in: Mannequin Arm 7.5/0.95, Pool Skimmer 7/0.95, Meat Hook 6.5/1.05, Tyre Iron
  6.5/1.15, Bookend 7.5/0.9, Wet Mop 4/1.35, Metre Stick 3.75/1.85.
- **Finds:** Exit Sign, Goggles, Window Shopping are Uncommon (`boon(..., Rarity, ...)`).
- `ExportShippedData` now keeps `writ/` and `writ_mark/` (it deleted them). Core tests 1983/1983. Not playtested.

## rf561 P7b (audit 2026-10-25): floor stock looks and mechanics

Report `/mnt/project-files/polish/audit-2026-10-25/01-relics.md` findings 2, 3, 7, 8, 14, 15, 17, 18, 20, 21, 24, 28
(Jams Q2 A: they play differently). Not playtested.
- **Delivery looks** (`DeliverySpec.LOOKS` appended: hall, sodium, steam, wave, tannoy, peephole, pages, seam; drawn in
  `client/vfx/DeliveryLooks`, sounds `look.*` in sounds.json via `ModSounds.look`). Endless Hall: tube-light line, hits harder
  the further the first creature stands (`DeliveryRules.hallScale`, 0.7x-1.5x). Sodium Lamp: orange glare from a lamp over
  your head, struck ones glow (`BeamLook.SODIUM`). Steam Line: steam jet + scalding cloud. Wave Machine: ring-by-ring swell
  pushing outward. PA System: chime now, announcement 12 ticks later. Peephole: thin fish-eye beam that sees through up to
  3 doors/trapdoors/glass (`Targeting.throughGlass`). Torn Pages: two page flurries. Noclip: `seam` look, no ender sound.
- **Paper Planes** is a missile (`ProjectileSpec.Look.PLANE`): count 1 + `multi` = 3 gliding, slightly homing darts at share 0.33.
- **Floor forms in the world:** data chakrams fly as their model (`FormDevicePacket` FLY/MOVE), conjured forms play their own
  sound, Service Bell totem drawn as its device, `FormSpec.block` (`raising`) for pillars/barricades: Roller Shutter raises
  `shop_shutter` (lent via `LentBlocks`, melts back).
- **Payload props:** every floor payload has an `fx("prop", ...)` (`core/visual/FloorProps`, `client/vfx/FloorPropVfx`, cue
  `PowerCue.PROP`); Oil Slick lays a real `relicforge:oil_slick` floor 4 s; Falling Tile lands 0.4 s later; Free Sample mends.
- **Mob senses** (`effect/MobSenses`, `core/compose/MobSenseRules`): Blindness/Darkness shrink a mob's follow range and drop
  targets beyond 4/8 blocks; Mining Fatigue cuts its blows 20%/level (max 60%). Bosses skip.
- **Backrooms is night** for time words (`RuleFacts`, dimension_type tag `relicforge:always_night`).
- **Leviathan** boon is `boon:senses` and adds Dolphin's Grace. **Car Keys** uses new `borrow`: ride what it hits (horse,
  camel, donkey; saddled pig/strider) 60 s; untamed horses lent tame + a saddle that never drops (player-only effect).
- **Demos:** `floor_lobby` .. `floor_library` and `noclip` in `DemoRelics`. Core tests 2006/2006.

## P8 (polish audit 2026-10-25): together in the Backrooms

Audit report 05 P1 + report 10 package 3; Jams answered Q10-Q12 A. Not playtested.
- **Arrivals (Q10 A, F1):** `core/backrooms/Arrivals.pick(salt, span, occupants)`: 10% anywhere (`null`, the old scatter);
  else 2-6 regions from a random player already on the level, else within 6 regions of the middle (where passage doors
  pair). `LevelPlan.arrival(salt, epochs, Area)` (2-arg = anywhere; no open spot in the area falls back to anywhere).
  `BackroomsLevels.near(server, def, plan, arriving, salt)` gathers occupants; used by `Backrooms.drop`,
  `BackroomsPassages.hop`, `BackroomsLevels.arrival` (log-in rescue, stranded, Abyss drains). The Abyss honours the area
  in regions. `/relicforge` test commands still scatter.
- **Shuffle (F2):** an item caught in a new wall with nowhere open in 8 blocks goes to an arrival within a region of it
  (loaded chunks only; otherwise it stays and pushes itself out). `BackroomsShuffle` never `discard()`s an ItemEntity.
- **Death (Q11 A):** `backrooms/LostBelongings` (overworld SavedData "relicforge_lost_belongings"): a player's drops on a
  death in any Backrooms level (LivingDropsEvent LOWEST, skipped if another mod cancelled it) are kept by UUID. Any Lost
  Property they open hands them back (action-bar line `lost_property.relicforge.yours`), and on any floor with Lost
  Property `LostProperty.putOutOwn` (every 100 ticks) puts one of their own 12-24 blocks out of sight, a barrel shutting
  heard only by them; nobody else can open it while they have things waiting. One per floor; a new one if they're 96+ away.
- **Crews (F27):** the first player to open a Lost Property owes each online Crew-mate on that floor a find of their own
  for 30 s (`LostProperty.share/takeShare`, in memory); it shows full until then, others get "Nothing left to claim".
- **PvP (Q12 A, F28/M2/M4):** `pvp.elsewhere` is now an enum FOLLOW (default: server.properties decides) / ON / OFF;
  an old `false` in a config resets to FOLLOW. `pvp.areaSpares` (true): in the Backrooms a player's hit on another that
  isn't direct (`PvpZones.direct`: melee, a projectile, a pet/thrall, or a power whose caster looks right at them within
  64 blocks) is cancelled unless the two traded a direct blow in the last 30 s (`PvpRules.spared`, `FIGHT_TICKS`).
  `pvp.accidentGrace` (60 s): falling in by noclip/void/drag/seepage gets the longer arrival grace (`PvpZones.byAccident`).
- **Bosses (F29, F30):** `core/fight/PartyHealth`: a lair boss (Department Head, Leviathan) gets max health
  x(1 + 0.35 per extra player in its room, counting 4 at most) when its fight starts (`BossFight.party`, modifier
  `PARTY`), back to 1 when a fight ends without a kill; pace in seconds unchanged. The Leviathan files a carried Formal
  Complaint on the first blow (`Leviathan.fileComplaint`) and pays +1 baleen and an extra relic to the top share for it.
  DepartmentHead.java untouched (P1 owns its payout).
- Tests: `ArrivalsTest`, `BackroomsLevelsTest.arrivalNearLandsInTheArea`, `PvpRulesTest` (elsewhere, spared, grace).
  1992/1992 core tests, compile check clean.

## Audit P1 (rf556): shared rewards and late joiners (audit 2026-10-25, Q3/Q4/Q5/Q7/Q31/Q34/Q35 all A)

Brief: project files `polish/audit-2026-10-25/thread-briefs.md` P1 (reports 03 P1/P7, 06 D/E, 10 pkg 2).
- **Kill XP (Q3 A):** `party/CrewLoot` now notes every player's blows (a pet's, thrall's, summon's or dominated
  creature's for its owner, via `Crews.side`), not only Crew members'; `strikers(target, window, range)` peeks without
  forgetting (loot asks next), and `onDrops` forgets the creature. `stats/KillPay` pays: an ordinary kill split evenly
  among its strikers (`core/stats/KillXp.share`), a boss in full to everyone who fought it (10-minute window, 96 blocks,
  plus their Crew-mates there), each with a catch-up (`KillXp.catchUp`: +5% per level past 5 behind the average of their
  Crew-mates online, capped x2.5). `StatEvents.death` resolves the killer with `PvpZones.playerBehind` / kill credit;
  Mutant/Department Head, the Leviathan (`Assimilation.LEVIATHAN` = a Head) and a Transcendence Reflection
  (`REFLECTION` = two Heads) are bosses. Ordinary kill XP scales with the chunk's rf374 share (`KillXp.farmed`, floor 25%).
  New `KillXpTest`.
- **Crew loot:** each mate's extra relic/shard is charged in full (`ChunkRelicBudget.spend`, not `spendKill`).
- **Blight bosses:** `BlightRewards` pays Sovereign/Warden/Lord XP to everyone who fought, and each gets their own prize
  roll dropped for them alone; ordinary Blight kills split. A Heart pays its breaker and their Crew there in full.
  Sovereign Regalia for a striker who's gone (respawned elsewhere, logged out) go through new `party/Owed` (into their
  inventory now, or on next login).
- **Department Heads (Q5 A):** each first-timer gets `MATERIAL_DROP` into their inventory; a rematch's material and a
  Formal Complaint's extra go to the top share.
- **Late Ink (Q4 A):** after the Return (stage AFTERMATH+), a player who didn't take part gets 1 Original Ink + 1 Vellum
  once, on their first boss deed graded Discovery or better (`Research.observe` -> `SetPieces.lateDeed` ->
  `WritingService.lateReward`; uses the same `ArchivistState.markRewarded` set).
- **Finale (Q7 A):** takings and field stations only land beside players with `Step.HEGEMON`, `KERNEL` or `BREACH`
  (`ArchivistFight.ready`). ServerConfig `[archivist] enabled` (false: no Kernel, a running fight holds) and `autoStart`
  (false: the prelude waits for `/relicforge archivist stage opening`).
- **Crucibles (Q35 A):** the fallen already came back to the antechamber (v2 halls), and the outside entries never checked
  the seal; version-1 halls now take the fallen back in at their entry too.
- **Apotheosis (Q34 A):** `ModuleKind.APOTHEOSIS.grandRank` 3 (Fabled awl carves it); `Apotheoses.run` refuses a Mythic
  rising or Transcendence on a keystone carved below Mythic (status `apo_awl`).
- **Downed (Q31 A):** `CrewDowned` steps aside when a save would fire (`Mending.wouldSave`, `RiteRuntime.fatalReady`,
  `CovenantService.mantled`, `DreamService.dreaming`).
- **Chest loot:** a table only counts by structure or default tier when its path is a chest's (`chests/` or `/chests/`);
  a rule naming the table still wins. Test in `ChestLootTest`.
Compile ok (`--release 17`), full suite 1987 green. Not playtested.

## rf557 (audit P2): shared-server features made grief-safe

Audit package P2 (`polish/audit-2026-10-25/thread-briefs.md`; reports 02 C2/C8, 04 A; Jams answered all A). Not playtested.
- **One ally answer for works:** `rune/WorksAllies.ally(server, owner, e)` = the carver, their pets/thralls/summons/
  dominated creatures, Crew-mates (by UUID, carver offline or not) and their creatures, and the carver's scoreboard team
  (through the profile cache when offline). `admits` adds operators; `mayEdit` (settings) is the carver alone.
  `Demesnes.ally/admits` now delegate to it, so Choirs, the Apotheosis Engine, Kindle and estates count Crews; Gatehouse
  and Lodestar passage (`Gatehouses.mayPass`) and Demesne doors use it, so a Crew passes with its leader offline.
- **Writ page (Q8 A):** allies may cut and scrape a writ (`WritService` CARVE/SCRAPE) and retrace in the rite; settings on
  the Works page stay the carver's. `WritPanel.State.mine` now means "on the carver's side".
- **Waking rite:** `GrandRite.cycle` only lets allies set off gutters; `retrace` refuses anyone else with the refuse sound.
  (Rite start/ready glow/kept folios is P14b's.)
- **Frame guard:** `rune/WorksFrames` replaces the Engine-only guard. Every formed grand work (`WorksRuntime.shape`)
  holds the box round its blocks (+2) for its carver for 3 cycles; inside it only allies (or creative) may use, punch or
  break the block under a framed item; shots stop at the frame without damage, blasts skip the frames and their walls.
- **Traps:** player-carved arrays (`ArrayRuntime.Sense.counts`) spare the carver's whole side (Crew, team).
- **Warband (Q21 A):** `recruitable` takes only villagers who clearly like you (`likes`: trade/cure gossip, no bad gossip,
  no other known player's trade gossip), golems you built (`RelicforgeBuilder` tag set on the nearest player within 8
  when a player-made golem first joins the world; village golems and pre-P2 golems have none), and no mob on someone
  else's lead. Admin: `/relicforge warband release <player>` (`command/WarbandCommand`, `WarbandService.releaseAll`)
  sends loaded soldiers home now and later-loading ones (recruited before the release, soldier tag `since`) as they
  load; the roster strikes them off through FallenData `home:` entries without a fallen name. Seals refuse the same
  golems.
- **Barrier:** boxes keep out only `Allies.foe`; spot boxes never hold out players; the Mythic erase never kills a player
  outright (damage only).
- **Ritualist:** Rain Call is a local cloud (`RitualService.Cloud`, STORM_CLOUD VFX, falling water, rain sound, visual-only
  lightning when thundering; soaks farmland, fills cauldrons via `handlePrecipitation`, puts out burning creatures) and no
  longer touches the dimension's weather. Great Rite skips (and on expiry leaves) chunks whose middle ground the performer
  may not `Casters.mayEdit` (saved as `kept`).
- **Seals:** block tag `relicforge:unsealable` (budding amethyst, reinforced deepslate, spawner, portals/frames, infested).
- **Reactor breach:** no chat; a shake within 40 (HeartCues.shake) and a far boom to 96. `Hives.rootNear` sites need no
  player block within 10 and the Blight hand's break allowed by claims (`Takeovers.allowed`, now package-private).
- Tests: `GrandWritTest.aStrangerAtTheFolioCannotRetrace`; full suite green.
## rf557: Facsimiles and mobs polished (audit 2026-10-25 P11, Jams all A)

Report: project files `polish/audit-2026-10-25/07-facsimile-mobs.md` (packages A-E, G, H; F is P3's).
- **A, no invisible attackers (Q7 A):** a relic never gives a mob vanilla Invisibility: `cast/MobVeil` gives the veil
  instead (Resistance I and a smoky shimmer while it lasts), from `mob_effect` primitives (assassinate, of_the_wind) and the
  `invisibility`/`phase` payloads. Players keep real invisibility. The face and camo layers obey `isInvisible` too.
- **B, every Facsimile has a move:** `BodyStats.landKit`: sea moves (drown, ram) go from bodies that can't swim (no
  "aquatic" part), and a body left with none gets `BodyStats.fallback` from its arms (gaunt/mantis/bone/extra-joint rake =
  blade, many fingers = grab, swollen/shield = slam, armless = slam). `KitTest.everyLandBodyHasAMoveItCanMake` (0 of 4000).
- **C, thralls you can tell apart (Q23 A):** synced `Facsimile.THRALL` (`thrallOf()`), drawn grave-grey and cold
  (`FacsimileModel` ASH tint), named "Jams's risen Zombie" (`entity.relicforge.thrall_of`). P10 builds per-companion looks
  on top (puppets, spirits).
- **D, tells and voices:** `Cue.RELEASE` when unseen lets go, rushing steps at 0.42 with a bone layer (`STEP_RUSH`);
  scuttle/drag gaits step layers; voice sets by body (`FacsimileSounds.Voice`: chitter for crawlers/centipedes, heavy for
  stacked/wide, airy for winged); base layers pitched 0.6+ so each body's voice survives the 0.5 clamp. Bearer wind-ups get
  `min(3, ping/50)` ticks against a player and an element-layered, subtitled cue (`bearer/BearerCues`). Mimic quirk weight
  20 -> 10, plays on HOSTILE through subtitle-less wrappers under "Something copies you" (id stays `mimic` for saves).
- **E:** Metamorph's ~30 raw sounds are `shape/ShapeCues` (layered, `say.shape.*`); Behemoth rise/coil/slam/sink cues;
  Apex switches to third person like the Behemoth (`ClientControlFx`); a Behemoth loaded back with no running mount
  (`Behemoth.active`) crumbles instead of re-seating its owner. Apex eye height/hitbox not changed.
- **G (Q6 A, Q30 A):** `core/facsimile/HitCap` + `entity/FacsimileHitCap`: above 90% health a single Facsimile/Mutant/
  Department Head blow takes at most 70% of a player's max (`HitCapTest`). Wind-up interrupts measure base health
  (`MobLevels.baseMaxHealth`). Sea bodies outside the Abyss stop at great (room capped below the megalodon's 12).
  `MobLevels.onTarget`: a level 10+ mob first turning on a player who would meet it at under half is measured again once
  (lowering only, health share kept). Q29 A: Facsimile Rare drops unchanged.
- **H:** disguised mimic leaves take the biome tint (`MimicDisguiseRender.tinted`); Clay Figures sound of mud, spirits chime
  and go silently; Jade shows one grey word for a hardened mob ("Seasoned" 10+, "Hardened" 25+, "Dread" 45+,
  `compat/JadeMobLevel`, server data). The Jade stubs in `src/jadeapi` grew the provider interfaces (Jade 11 API from
  memory, not checked against the jar: registration is wrapped, so a mismatch logs and skips the line).
Compile (--release 17) and core suite green. Not playtested.
## P8 (polish audit 2026-10-25): together in the Backrooms

Audit report 05 P1 + report 10 package 3; Jams answered Q10-Q12 A. Not playtested.
- **Arrivals (Q10 A, F1):** `core/backrooms/Arrivals.pick(salt, span, occupants)`: 10% anywhere (`null`, the old scatter);
  else 2-6 regions from a random player already on the level, else within 6 regions of the middle (where passage doors
  pair). `LevelPlan.arrival(salt, epochs, Area)` (2-arg = anywhere; no open spot in the area falls back to anywhere).
  `BackroomsLevels.near(server, def, plan, arriving, salt)` gathers occupants; used by `Backrooms.drop`,
  `BackroomsPassages.hop`, `BackroomsLevels.arrival` (log-in rescue, stranded, Abyss drains). The Abyss honours the area
  in regions. `/relicforge` test commands still scatter.
- **Shuffle (F2):** an item caught in a new wall with nowhere open in 8 blocks goes to an arrival within a region of it
  (loaded chunks only; otherwise it stays and pushes itself out). `BackroomsShuffle` never `discard()`s an ItemEntity.
- **Death (Q11 A):** `backrooms/LostBelongings` (overworld SavedData "relicforge_lost_belongings"): a player's drops on a
  death in any Backrooms level (LivingDropsEvent LOWEST, skipped if another mod cancelled it) are kept by UUID. Any Lost
  Property they open hands them back (action-bar line `lost_property.relicforge.yours`), and on any floor with Lost
  Property `LostProperty.putOutOwn` (every 100 ticks) puts one of their own 12-24 blocks out of sight, a barrel shutting
  heard only by them; nobody else can open it while they have things waiting. One per floor; a new one if they're 96+ away.
- **Crews (F27):** the first player to open a Lost Property owes each online Crew-mate on that floor a find of their own
  for 30 s (`LostProperty.share/takeShare`, in memory); it shows full until then, others get "Nothing left to claim".
- **PvP (Q12 A, F28/M2/M4):** `pvp.elsewhere` is now an enum FOLLOW (default: server.properties decides) / ON / OFF;
  an old `false` in a config resets to FOLLOW. `pvp.areaSpares` (true): in the Backrooms a player's hit on another that
  isn't direct (`PvpZones.direct`: melee, a projectile, a pet/thrall, or a power whose caster looks right at them within
  64 blocks) is cancelled unless the two traded a direct blow in the last 30 s (`PvpRules.spared`, `FIGHT_TICKS`).
  `pvp.accidentGrace` (60 s): falling in by noclip/void/drag/seepage gets the longer arrival grace (`PvpZones.byAccident`).
- **Bosses (F29, F30):** `core/fight/PartyHealth`: a lair boss (Department Head, Leviathan) gets max health
  x(1 + 0.35 per extra player in its room, counting 4 at most) when its fight starts (`BossFight.party`, modifier
  `PARTY`), back to 1 when a fight ends without a kill; pace in seconds unchanged. The Leviathan files a carried Formal
  Complaint on the first blow (`Leviathan.fileComplaint`) and pays +1 baleen and an extra relic to the top share for it.
  DepartmentHead.java untouched (P1 owns its payout).
- Tests: `ArrivalsTest`, `BackroomsLevelsTest.arrivalNearLandsInTheArea`, `PvpRulesTest` (elsewhere, spared, grace).
  1992/1992 core tests, compile check clean.
## rf558: keys named as bound everywhere, new key defaults, guide gaps, Cornerstones chapter (audit P5)

Polish audit 2026-10-25 package P5 (reports 08 B/C, 02 C6; Jams answered all A). Not playtested.
- **Key defaults (Q15 A):** the mod's own defaults no longer clash, so the pack options file isn't needed: radial R, cast
  X, core K, sheet O, panel Y, pocket I, unleash U, ascend N, next in emblem H, invoke Z, quiet M (GUI), dash unbound.
  Clear of G/J/B/V (Curios, JourneyMap, backpacks, voice chat). `KeyDefaultsTest` reads the `new KeyMapping(...)` lines
  in `ModKeys`/`SetPieceClientSetup` and fails on two defaults sharing a key in overlapping contexts. Players who already
  saved old bindings keep them. Pack file regenerated: project files `polish/relicforge-keys-options.txt`.
- **No key letters in text:** every "(G)", "press G", "H steps", "(K)", "(I)" is a `{key.relicforge.*}` token (client
  text) or a `Component.keybind` argument (server lines: swarm jelly, grove found line, patron see_panel, orrery away,
  release sealed `%3$s`, transmute no_circle). Tokens now also fill in relic tooltip rite/explainer lines
  (`RelicItem.wrap`), panels (`PanelScreen.text`) and the Archivist writing screen. Advancement descriptions write
  `{key.*}` in `gen_advancements.py` and get `{"keybind": ...}` `with` arguments. `KeyDefaultsTest.langNamesKeysByBinding`
  fails on `(X)`, `press X`, `X steps/opens/out there`. Guide pictures draw key caps from `guide.relicforge.ui.key.*`
  (bound keys) instead of "=V"/"=I"/"=H"/"=B"/"=J"; the guide preview shows the defaults.
- **One "panel":** the relic's own screen is its panel (Release/Patron "page" lines swept, Works page -> Works panel); the
  HUD beside the hotbar is "your selected relic" (`signatures.stacks`, `ui.stacks.panel`).
- **Guide:** `relics.cast` names radial/cast/core keys; `relics.hud` cast cost "a Common cast about 5, rarer more";
  `relics.roles` the quiet key; `relics.ways` the panel key; `pocket.piles`, `emblems.fan` tokens; `death.split` says a
  Metamorph's Biomass is lost (Q32 A). New pages: `death.downed` (`DownedDemo`, numbers from `CrewRules`) and
  `ledger.satchels` (`SatchelDemo`, the orphan caption).
- **Cornerstones chapter** (`GuideContent.CORNERSTONES`, `visual/CornerstonePage`): one page per rite, each waiting on
  its `cornerstones/<adv>` advancement, so the tab only appears once a reader has used one (GuideTest counts a wholly
  hidden chapter's pages as unwritten). 30 rows now. The rf525 seven (ritualist, warband, ravenous, phoenix, starchart,
  mindlink, barrier) are written in lang and commented in the table: P10 adds their advancements, then uncomments the rows.
- **Transcendent colour (Q33 A):** `client/RankColours` (pale gold with a slow shimmer to white) in the Core screen's
  emblem tray, the radial wedges/pips/plaque, the HUD's emblem pips and name flash, the Pocket, and emblem item pips.


## Server cost, part 3 (rf559, audit 2026-10-25 P3)

- **Chunk holds:** `rune/ChunkHolds` sums `WorksRuntime.anchoredChunks`, `Gatehouses.heldChunks` and
  `warband/WarbandHolds.heldChunks` against `chunkHolds.maxHeldChunksPerPlayer`. Anchors refuse with status
  `chunk_budget` or `owner_idle`; Gatehouses and Lodestar tears close with `chunk_budget` before their far ticket.
  `rune/WorksOwners` (SavedData `relicforge_works_owners`) keeps each owner's last time online and the admin's sleeping
  owners; an asleep owner's works faces are skipped in `WorksRuntime.note` and their gates shut.
- **Warband holds:** Forge tickets by hold id (UUID from owner + relic seed), recorded in SavedData
  `relicforge_warband_holds`, brought up to date from worn relics in `WarbandService.refresh -> holds`; a hold whose
  relic isn't worn lets go after 30 s, idle/asleep owners every 10 s. The mod's one ticket callback
  (`WorksRuntime.init`) hands entity tickets to `WarbandHolds.validate`. The vanilla forced flag older builds set is
  cleared when a hold takes the ground over (or on a release in `forceAround`); one whose owner never comes back stays
  until an admin's `/forceload remove`.
- **Wild traps** are saved apart (`InscriptionData.Wild`, `relicforge_wild_traps`), dirtied by `InscriptionData.changed(ins)`;
  a wild trap run dry is worn away (`ArrayRuntime.tickFace`). Faces are indexed by owner (`InscriptionData.owned`), so
  carving caps no longer walk every face in the world.
- **Pistons** won't move or break carved blocks (`InscriptionService.onPiston`); a works face found on air in a cycle is lost
  with its focus and buffers spilled.
- **Orrery** sight keeps to chunks a player has spent time in (`LevelChunk.getInhabitedTime() > 0`) and off ground the
  scryer couldn't break as themselves (`Orreries.mayCross`, cached per chunk per scry).
- **Quickening** spreads each cycle's random ticks over its 20 ticks and ticks found furnaces and stands rate - 1 extra
  times each tick (`Quickening.Task`).
- **Writ page** reuses its grand reading until the writ, folios or frame change, or 2 s pass (`WritService.grandForPage`).
- **Live panels** rebuild every 10 ticks, staggered per player; over 8 KB every 20, over 32 KB every 40 (`Panels`).
- **Backrooms folds:** `LevelPlan.hasFolds()` (Lobby and Abyss) gates `BackroomsEvents.carry`.
- **Facsimiles:** client footing/hands/clearance every tick within 32 blocks of a player, every 2nd to 64, every 4th past
  (`Facsimile.footingEvery`; the rigs get the movement since their last tick). StalkGoal repaths at most every 10 ticks
  unless its plan changes, its path ends or its prey moves 2 blocks; Doppelganger follow every 10 ticks; the watched
  raycasts every 2nd tick.
- **Covenant** looks spirits up in an index kept on join/leave (`CovenantService.SPIRITS`). `DistExecutor` wraps the client
  calls in `TitleNames`, `TitleLoadout`, `InkPacket`, `SatchelRevealPacket`. Contagion's IMMUNE prune was already in.
Not playtested.

## rf560 (audit 2026-10-25 package P4): chat to tells

Audit `polish/audit-2026-10-25/08-ui-guide.md` chat table (every FLAG and DUP line), 06 G, 03 P4, 02 C5; Jams answered all A.
Backrooms Department Head / Leviathan action-bar instructions stay (Jams's call); the other action-bar lines are untouched.
- **New `Juice.plaque(player, title, line, rgb)`** (`JuicePacket.Kind.PLAQUE`, drawn by `JuiceOverlays`): a walnut plaque
  under the crosshair for ~6 s, line wrapped. For things a player asked to read. Station info (Workshop and Lab stations
  used empty-handed) uses it now via `WorkshopService.stationTitle/stationLine`.
- **Workshop/Lab:** blockers and upgrade shortfalls go through `Juice.refused` (action bar + thunk); `say()` is gone.
  Finish lines and meltdown/spill lines are gone (the results card and the blast say it); a banner only for a rank
  change (rose / formed only as), a Perfect, and a twin. P13: these are P4's lines; P13 owns the rest of the two files.
- **Relics/stats/research:** level-up, awakening and Assimilation chat gone (banners stay; the Assimilation banner names
  the J key with `Component.keybind`); Blight touch is a banner; discoveries, inquiry closed, owed paid, brew effect
  learned go to the action bar. Title earned/grown chat gone (the toast shows it); "first on record" broadcast only for
  Mythic-rank titles (Q25 A).
- **Blight/Annex:** Attention stages are the title + subtitle only; Second Mind, main site cleared, Underbelly hall,
  Hold collapsing, Hegemon unmade are title-only banners; Convergence/Spire/Hold-ascends/push-back/Bargainer text
  dropped (thunder, toll and trader chime as tells). **Annex risks and the main site** are on the Haul plaque:
  `AnnexPacket` carries the main site's kind and yard; `HaulHud.keyLines` draws the site with a turning arrow and distance,
  then the risks (with descriptions for the first 20 s of a visit).
- **Cornerstones:** Manifest evolve and Mimicry trophy chat gone (banners stay); Covenant trial brief, fallen, Release
  techniques/duel rest on the action bar; trial lines shortened.
- **Demesne regrow confirm** on the panel: first press sets `WorksPanel.DEMESNE_ARMED_TO`, the button turns red and
  asks; the keeper tick clears it after 10 s.
- **Torn journal pages** open a parchment page screen (`client/archivist/prelude/TornPages.PageScreen`), not chat.
- **Advancements:** `tools/gen_advancements.py` `SECRET` turns chat announcements off for `beyond/*` and `personnel/*`
  (Q24 A); the 20 files regenerated.
- Left in chat on purpose (records with stakes): death cache coordinates, Ledger contract/pet/grave lines,
  Forge Heart meals, writing. Not playtested.
## rf559: the older cornerstones brought up to standard (polish audit P10)

Audit 02 C1/C3/C7/C9 (`polish/audit-2026-10-25/02-cornerstones.md` in project files; Jams answered all A). Not playtested.
- **One cornerstone list:** `Rites.cornerstone(kind)` registers a kind as a cornerstone, and `Rites.cornerstones()` /
  `Rites.advancement(kind)` read it. `CastingService`'s root award uses it, not its own copy. `CornerstoneSetTest`
  checks every cornerstone has its two advancement files and their lang, and that `tools/gen_advancements.py` RITES
  lists the same set. `CornerstoneBindingsTest.everyCornerstoneIsHere` fails on a cornerstone with no press rows.
- **rf525 seven:** 14 advancements (RITES + regenerated data/lang) with `award` calls at first use and Mythic moments;
  press rows for all six with presses; the shared `CornerstonesFourTest` is split into one test per rite
  (`PhoenixTest`, `RavenousEdgeTest`, `WarbandTest`, `MindlinkTest`, `BarrierArtsTest`, `RitualistTest`, `StarchartTest`,
  helper `CornerstoneFixtures`); DESIGN sections per rite.
- **Ravenous Edge (Q20 A):** per-level numbers doubled (`RavenousSpec`); a belly on `Hunger` (up to 30, older stacks read 0)
  and the gorge press (`RavenousRite.GORGE`, sneak-cast, priority 2 over the secondary only while the belly holds 10:
  `PressBindings`, `CastingService`, `RavenousService.gorge`); model stages `relic_ravenous_1..5` (`tools/gen_item_models.py`
  `ravenous_maw`, client predicate `relicforge:ravenous` = open branches / 5 in `ClientRegistration`).
- **Banners:** `Juice.mythic(player, kind, rgb)` = Mythic award + banner, now at the Mythic moments of Hemomancy, Umbral,
  Patron, Looking-Glass, Sonance, Puppetry, Nullspace, Seals, Magnetism, Flash Marks, Clay Art, Starchart, Barrier.
- **Starchart:** falling stars and the Mythic starfall send `STAR_FALL`/`STAR_IMPACT` (damage lands with the meteor,
  8/14 ticks later); chart needs a look at least 25 degrees up (`StarchartRite.CHART_LOOK_UP`) and no creature on the
  crosshair (`StarchartService.creatureInSight`).
- **Mindlink:** at Mythic, link/cut needs the ally held under the crosshair `LINK_DWELL_TICKS` (6), tracked every other
  tick in `MindlinkService.aims`, so one mind isn't lost to an ally crossing the aim.
- **Phoenix:** `ModEffects.ASHEN` (icon `tools/gen_effect_icons.py` `ashen`) refreshed each second from the Ashen state;
  `CrewDowned.onDeath` gives nearby crew-mates of a dying Ashen player a refused thunk and `crew.relicforge.downed.ashen`.
- **Companion looks:** `support.CompanionMarks` sends each player the soldiers, puppets and Covenant spirits within 48
  once a second (`CompanionPacket`, protocol 109); `client.companion.ClientCompanions` dresses soldiers (tabard, rank
  stripes, handed helmet or a cap from veteran) in `RenderLivingEvent.Post`; `client.facsimile.CompanionLayer` draws a
  puppet's wood shell and a spirit's breathing glow. P11 adds the thrall kind to the same packet.
- **Magnetism armature:** `core.magnet.Armature` (3/5/7 pieces of iron/copper/gold/netherite scrap/lodestone, attuned
  from the inventory on the panel; stack tag `RelicMagnetArmature`) arms the spec in `MagnetService` (cast and the
  bearer tick).
- **Hexcraft:** `HexSpec.PLAYER_RANGE` 48 caps a player's effigy; `HexService.pinTell` shows the victim a mote trail
  toward the hexer and a prick.
- Left for other packages: Warband recruit rules and chunk tickets (P2/P3), Barrier/Ritualist safety (P2), cornerstone
  sounds (P6), the Cornerstones guide chapter (P5), thrall tints (P11).

- **Guide pages on:** the rf525 seven's rows are live in `GuideContent.CORNERSTONES` (P5's Cornerstones chapter), each opened by its new `cornerstones/<rite>` advancement; the Ravenous Edge page now names the gorge.

## rf563: Backrooms audit packages B and E (Jams answered BR1-BR11 all A, 2026-10-26)

Audit doc: https://claude.ai/artifact/PSqKFwNRnvprzDYpjfn57A . Package A (meeting up, deaths handed in) was already built
by the other audit's P8 (see "P8 (polish audit 2026-10-25): together in the Backrooms"); BR3 (boss instructions) stays as
Jams said. Not playtested.
- **Narration cut (BR4 A):** no action-bar line on arrival (`Backrooms.drop`), through a passage (`BackroomsPassages`,
  `AbyssEvents`, tagged Staff Keys), out of an exit (`OfficeDoorBlock`, `StaffKey.home`), at a locked door (the trapdoor
  thunk says it; Staff Key refusals play it too) or in a mimic room. The lang keys are gone. Head wake lines and "closed
  for refurbishment" stay.
- **Lost Property per player (BR6/B):** `LostProperty.opened` (saved as "Opened") notes who has taken their find; each
  player takes one from every container, which never shows empty to the rest (own-things containers still do). The P8
  Crew share is gone (it's covered). Its find line is on the action bar now, not chat.
- **Night-shift ceiling ambushes:** `Overtime.ceilingChance` (Night shift 0.3, Lights out 0.45): a spawn that can climb
  (`Facsimile.canClimb`) is put under the ceiling (`BackroomsEvents.underCeiling`, 2-8 blocks up) and hangs there
  (`Facsimile.hangFromCeiling` -> `FacsimileClimbing.ambush`, lurks 45-75 s) till its prey walks under, then drops (LURCH).
- **Leviathan reads the fight:** already true since rf489 (`BossFights.LEVIATHAN`); nothing to do.
- **Door tells (E, BR8 A):** `OfficeDoorBlock.animateTick`: under an EXIT door a thin warm-white dust line and now and
  then a far bird; under a PASSAGE door dust in the colour of the level it opens onto (`FloorStock.colour` of
  `BackroomsPassages.destination`) and a faint sound of it (boiler crackle, water, mall chime, lift chime, school bell,
  page turn, car park, hum). Locked doors show nothing. Client only, unexplained anywhere.

## rf564: Backrooms audit C, floor denizens (BR5 A)

Not playtested.
- **Floor fixtures:** `Facsimile.wearFloorFixture(level, seed)`: 70% of the Facsimiles Overtime spawns on a floor
  (`BackroomsEvents.one`, `FLOOR_FIXTURE`) wear one of its `level:<id>` fixtures in the slot the Heads use
  (`BossBodies.wear`, up to 4 tries for one that fits the body).
- **A hunting rule per floor** (`backrooms/FloorHunts`, every 10 ticks over Facsimiles within 64 of a player; never
  thralls, minions, Mutants/Heads or mimics), nothing explained anywhere:
  Lobby: 30% of spawns are `MimicFacsimile`s, sat as a door, wall, pillar or chair (`LOBBY_MIMIC`).
  Library: one with no target takes the loudest player within 64 at `LibraryNoise.meter` >= 0.5.
  Hotel / Boiler Rooms: half are tagged `FloorHunts.WAIT` and pinned till a player comes within 6 (or it's hurt); in the
  Hotel the nearest shut guest door within 4 swings open as it comes.
  Pool Rooms: a spawn spot in water is allowed there, tagged `LURK`: it lies still on the bottom till a player is within
  5, then lunges (splash).
  Mall: every spawn gets the `unseen` quirk (`Facsimile.addQuirk`): moves only unwatched.
  Parkade: pinned while block light at its eyes is 9+; it stalks the dark.
  School: a bell (heard from 12 blocks off) every 45 s; between bells everything is pinned, for the 8 s it rings it moves.
- `Facsimile.pin(ticks)` holds it (flag 0) on top of its own Hold; released cleanly when there's no Hold.

## rf565: Backrooms audit D, scavenging (BR6 A, BR7 A)

Not playtested.
- **Searching** (`backrooms/Scavenge`, RightClickBlock HIGH, empty main hand, not sneaking): Lobby office desks, filing
  cabinets and vending machines; Parkade cars (glovebox); Boiler Rooms line goods; Pool Rooms lifeguard stands; Mall
  counters (tills); Hotel wardrobes, nightstands and writing desks; School lockers and lunch trays; Library catalogues
  and the issue desk. Each once per region epoch (`Scavenge` SavedData "relicforge_scavenged", pos -> epoch, so a
  shuffle refills it); searched already, the block does what it always did. A search sound, then
  `Scavenging.roll`: 55% the floor's provision, 8% the floor's next unread staff memo (else a provision), 3% a floor
  Staff Key (`UtilityLootModifier.floorKey`), else nothing. Flat whatever the shift (O8A).
- **Provisions** (`core/backrooms/Scavenging.provisions`, `item/ProvisionItem`, `ModItems.PROVISIONS`): almond water
  (Lobby, -3 min), glovebox mints (-1.5), unlabelled tin (-1, the most food), lifeguard's ice lolly (-2), food court
  fries (-1), minibar miniature (-2.5), packed lunch (-1), throat lozenge (-2, also cuts the Library noise meter to a
  quarter). Eaten inside, `OvertimeClock.set(ticks - windBack)`. Tooltips are flavour only. Icons and models:
  `python3 tools/gen_backrooms_provisions.py`.
- **Staff memos** (`item/StaffMemoItem`, NBT "Memo" = `<floor>_<n>`, two per floor): read (use) awards criterion
  `memo_<id>` of the secret `personnel/staff_memos` advancement ("Internal Correspondence", tools/gen_advancements.py
  `BACKROOM_FLOORS`), which files its page in the new guide chapter "Staff Memos" (`TornPage.memo`, pencil lines
  `guide.relicforge.ui.torn.memo_<id>_1..5`, caption says where it was found). Lore in each floor's voice, never
  instructions. `ScavengingTest` checks lang, art, the advancement and the odds.

## rf566: Backrooms audit F, Lobby set pieces (BR10 A)

Not playtested. Four new pieces in `Pieces.ALL` (core/backrooms/pieces), rolled like the rest by mood:
- **Copy Room** (`copy_room`, one floor): rows of photocopiers back to back with paper boxes at the row ends, flickering
  lamps. `backrooms/LobbyPieces`: the first time a player walks into one (per piece epoch), 45% of the time (not
  peaceful, not creative) a copier out of their way starts up 3-10 s later (hum, carriage, page, ash) and a Facsimile
  wearing their face climbs out in front of it, made for their shift. No line.
- **Shaft** (`shaft`, six floors): a square well through all six with a carpet landing round it and a door on each
  floor. Over the well players get hidden Slow Falling (renewed every 10 ticks, so no fall damage and they can steer),
  a 2x2 corner ledge on each middle floor, and a fold under the bottom floor puts them back at the top, still falling.
- **Breakroom** (`breakroom`, one floor): vending pairs, cooler and bin on the north wall (searchable, audit D), tables
  with chairs, a fern, linoleum.
- **Lift Lobby** (`lift_lobby`, two floors): two narrow dogleg lift cars in the east wall on each floor. Round the
  corner of the north car downstairs folds you up a floor, round the south car upstairs down; nothing that differs
  between the floors is in view from there (foldsAreSeamless).

## rf567: New Leaf prestige (Jams answered all A, 2026-10-26; Lunar swapped for Afterimage)

Not playtested. Design: the Claude Doc linked in memory `prestige-reforging`. Pure rules in `core/leaf` (`Leaves`,
`LeafBook`, `Path`, `Echo`, `PathRules`, `EchoRules`, `LeafPage`), game side in `leaf/`. `NewLeafTest` covers the rules.
- **Turning a page** (`NewLeaf.turn`, Ledger tab "Pages", `LedgerView.drawPages/pressTurn`, two-press confirm): level 60,
  book opened from a Ledger board within 12 blocks (server checks the block). XP to 0, every point back; gear, relics,
  titles, Renown, research kept. +30% XP per page, linear, cap 5 (`StatService.award` divides earned XP by 1+0.3n).
  `PlayerStats` saves "Peak" (highest level, read by `Research.level`: fund, under-levelled deeds, PvP Standing) and
  "Leaf" (pages, Path, Echoes, tally). Paragon = levels past 60 (banked XP); every 3 adds an Echo offer (3..6).
  Blight awakening never un-wakes (persistent Spine step). `/relicforge leaf [ready [paragon] | turn <path> [echo] |
  lean <family> <n> | reset]` for testing.
- **Paths** (one per page, run-long; walked ones marked): Unbound; Bloodcaster (Mana pool mirrors health in
  `LeafPaths.blood`, heals x2); Bare Soul (armour slips, absorption ward from Resolve+Vitality); Few Relics (three seats,
  `SpatialCore.leafMask`, +15 caster levels); Iron Hands (Mana folds into Stamina, reach >4.5 costs x2, art blows carry
  2x relic share up to full, `Martial.Swing.hit`); Feral (weapons/tools slip, fists +0.15 dmg/level to 9, bare hands dig
  like iron pickaxe, client climbing in `client/leaf/ClientLeaf`, Metamorph upkeep free); Warden of Beasts (own damage
  x0.5, owned/conjured allies within 48 grow +2.5%/level, their blows lay one stack of your relics' afflictions in turn);
  Smith-Born (played forging stages lift 25% toward perfect, Blueprint kept 50%, relic drops become 4 shards); Alchemist
  (regen x0.5, doses refill 35% and empower casts 10 s); Hunted (`LeafHunter`: a foe Doppelganger in your armour, lent
  your relics, comes 20 min in, then after a fight starts; beaten it drops a research satchel and learns your most-cast
  relic, up to 5 lessons, +health/+power each); Lost (die into the Lobby, Backrooms deeds x2 research, Lost keys never
  spend); Blightborn (awake day one, Blight ignores you until struck, villagers refuse); Afterimage (every cast leaves
  the existing afterimage motif 40 ticks later at 75%, costs x1.4, `MotifRuntime.onCast`); Tidebound; Duelist; Hollow
  (every title held runs, quirks only; boons and marks off; `TitleLoadout.hollow`).
- **Echoes** (one per page, kept): Steady Hand, Alembic Blood, Smith's Eye (`LeafEchoes.glimpse` writes a related named
  alloy into the guide), Deep Inkwell (`Dossier.fundScale` x1.3, not saved), Second Sight, Many Names (one more title
  slot after the Renown ones at half stats, `TitleProfile.halved`, `Dossier.slots(rank, extra)`), Hungry Core, Light Step,
  Wayworn (Staff Key pair x1.5), Pressure-Born (Abyss breath), Mentor, Warden's Oath, Hearthkeeper. Offers weighted by the
  run's family tally (`Leaves.LEAN_*`: casts, kills, Crew kills, doses, Findings, travel, forging).
- **Tells, no chat**: tab-list page numeral and ink motes off the hand in the Path's ink (`LeafMarks`), page line on the
  character sheet, Smith's Guide page "ledger/new_leaf" (Paths hoverable, Echoes left to find). PROTOCOL 110.
- Open: Hunted's spawn spot only checks a sturdy floor and two clear blocks; Warden scans mobs within 72 blocks a second.

## rf568: Backrooms generation G1 on the grid levels, pillars

Not playtested. `GridLevel.pillar(ep, f, ax, az, odds)`: a plain cell at least 7 by 7 now and then has a pillar in its
middle (1x1, or 2x2 in a cell 9 by 9 or more), drawn as the level's wall by returning wall from the level's `solid`
/`wallLine`/`wall` for that INSIDE column, with two clear columns all round so it never shuts a way. School 18% of big
corridor cells (not gym, canteen, classrooms, stair cells), Hotel 25% (not guest rooms, ballroom, lounge, stair cells),
Pool Rooms 30% (standing in the pool where there is one; not the hall, lidos, chute cells, stair cells). The Mall's big
cells already have islands and directories in the middle and the Library's stacks fill theirs; Boiler cells are too
small. Region-local (the cell's own epoch).

## rf569: Backrooms generation G5, quiet wrongness in the Lobby

Not playtested. Two rare Lobby pieces, never explained:
- **inside_out** (one floor, weight 0.25): carpet lining one block in from the walls (clear in front of doorways),
  wallpaper underfoot, and a door in the middle of the north lining that opens onto it.
- **oversized** (two floors tall, weight 0.2-0.4): an office desk (8x4, top 5 up, walk under it) and its chair (seat 3
  up, back to 7) built for something four times your size out of concrete, laminate and carpet blocks.
The other G5 ideas: the same room met twice already exists as the Lobby's mimic copies (BackroomsMimics); furniture
hung sideways needs wall-facing blockstates on the furniture blocks; a window into the room you're in needs a render
trick. Not built.

## rf570: Backrooms generation G6 zones, and the new generation only on new epochs

Not playtested.
- **Zones (G6)**: `BackroomsLayout.zone(rx, rz, salt)`, a static smooth field over region coordinates (`ZONE` = 5
  regions blob to blob, the same at every epoch and floor, so region-local). A region's mood leans with its zone
  (`lean`: a tenth as likely at 0, six times at 1): dark districts lean DARK, open-plan ones OPEN, the rest MAZE and
  CRAMPED; a damp field moves the leak threshold in `wear` by up to 0.08 either way. Lobby only.
- **Old rooms stay old (GQ4 A, also fixes rf566-rf569 on live worlds)**: `Epochs.MODERN` (bit 24) flags an epoch
  drawn with the new generation. `BackroomsShuffle.State` keeps `LegacyGlobal`/`LegacyLocal`, each region's raw epoch
  when the world first ran rf570 (a level first made with it: 0), and flags only epochs past that. Unflagged epochs
  roll pieces from `Pieces.LEGACY` (the pre-rf566 list, same order, checked: identical picks and moods over 3 seeds x
  3 epochs x 100 regions), no zones, no grid pillars, so the plan (pieces, folds, arrivals, Copy Room / Shaft
  behaviour) always matches what is built. Borders still come from the epoch-0 mood: unchanged. New content therefore
  shows up as regions shuffle. Admin commands print flagged epochs as big numbers (16777216 + n).
- Tests and tools draw the new generation (`Epochs.FRESH`, `placements(rx, rz, Epochs.MODERN)`); the shuffle tests mix
  old (epoch 0) and new regions; the decor audit draws epoch 0 old and the rest new.

## rf571: the Interstice, step 4 of the Nether/End expansion (Strands, Seams, Stitches)

Not playtested. Design: project files `nether-end/nether-end-expansion-design.md` 4.0-4.2 (Jams: all A). Previews:
`nether-end/step4/` (web map, one wide and one close render per room; `tools/interstice_preview/render.sh <dir>`).
- **Layout (`core.interstice`, pure, tested in `IntersticeTest`)**: `StrandWeb` lays a jittered node per 1536-block cell
  and Strands between neighbours (east, south, two diagonals, some dropped); the Knot at 0,0 always ties 8 (the Annex
  and the overworld among them, the Annex's lane runs on unbroken for up to 6 cells). Nothing within 250 of 0,0.
  Bundles are 3-5 square, sag, twist in steps (`twist` 0-3) and carry bindings one block proud; knots are chamfered
  banded cubes. `SeamPlan` hangs one end-stone island off each Strand's side (top flush with the bundle) with
  `SeamLooks`' patch of the Strand's room and the Stitch; the Annex's Seam is a caged Breach Gate instead.
  `IntersticeLayout.drawChunk` is the one chunk-local drawing order, used by worldgen and the retrofit.
- **Blocks (`interstice.IntersticeRegistry`, own registers)**: `strand_bundle[axis,room,twist]`, `strand_binding[axis,room]`,
  `stitch[facing,half,room,picked,open]` (unbreakable, tinted per room), item `strand_fibre` (bundles drop 1-2, bindings
  1). Models, textures and blockstates come from `tools/gen_interstice_blocks.py`; sounds from
  `tools/gen_interstice_sounds.py`.
- **Generation**: feature `relicforge:interstice` on `#minecraft:is_end` (surface_structures). Strands only replace
  air, end stone and the End's plants, so End cities stand. `IntersticeRetrofit` draws old End chunks near players a
  few per 2 s, skipping chunks with player blocks (PlacedBlocks) and chunks already drawn.
- **Stitches (`StitchService`)**: hold use; a staple pops every 10 ticks (6 of them, pop sound and particles), let go
  for 8 ticks and they draw back one by one. The sixth takes the toll (4 strand fibre, else one Rare shard) and opens
  the tear for 4 s; anyone walking through crosses, once per player per Seam per game day (`IntersticeData`). Refusals
  are silent thunks. Arrivals (`IntersticeArrivals`): Backrooms levels through `Backrooms.drop(..., Cause.STITCH, salt)`
  (the level's own scatter, everyone through one tear lands together, normal exit rules); the Abyss the same (its
  arrival is a diving bell's moon pool, never the Sump); the overworld at the Seam's place x2 pulled inside the dome wall, spiralled
  off claims (`Casters.mayEdit`) and water; the Plenum through `IntersticeArrivals.MAIN_FINDER` (step 1 sets it to land
  on a Main) else a safe Nether spot. The Annex Seam is a Breach Gate and needs a Breach Key (bonus is step 6).
- **Spine**: `Step.SEAM` on the first crossing (Crew present counts); `crewStep` skips it. Advancement `main/stitch`
  ("Unpicked", under the Backrooms divider until step 7 adds the Interstice divider) writes the guide's Interstice
  chapter (`StitchDemo`).
- **Client (`client.interstice.IntersticeClient`)**: near Strands are plain still blocks (they keep no state). Motion
  is: the far web (Strands past render distance drawn behind the world as swaying bands, pulled inside the far plane),
  a slow camera roll standing mid-span (up to 1.5 degrees, scaled by distance from a knot or Seam; client option
  `intersticeSway`), ripples running along bundles within 64 blocks (client dial `intersticeRipples`, default 0.3,
  Jams to settle from play), and a thrum loop on the nearest bundle.
- **Config**: `interstice.strands`, `interstice.retrofit`, `interstice.stitches` (server).
- Not in this step: fibre regrowth, Splicers, traffic pulses (step 5); Annex plating and the Breach bonus (step 6).

## rf572: the Plenum's Mains, step 1 of the Nether/End expansion (Mains, pressure, Plenum Tap)

Not playtested. Design: project files `nether-end/nether-end-expansion-design.md` 3.1-3.2, 6b, 7 (Jams: all A).
Previews: `nether-end/step1/` (textured isometric renders of a Main, its cutaway and a Tap).
- **Layout (`core.plenum`, pure, tested in `PlenumMainsTest`)**: `Mains` is a jittered 320-block grid over the Nether;
  62% of the stretches between grid points carry a Main (rows along x, columns along z), height 44-64, a chamfered
  octagon 9-15 across, hollow. Grid points get a boxed junction with mouths cut through for each Main that meets it,
  ladders up under the mouths. Brass bands every 8, roof hatches every 32, side gauges every 24, flanges and pylons
  every 48 (pylons run down through air and lava to the bed), handrails on some roof runs. `slice` is chunk-local.
  `Pressure`: 0-100 per Main, 40-80 untouched, regrows empty to full in 3 days; a Tap draws 5 Mana/s at full pressure
  times pressure/100, so one Tap holds a Main near 60 and several share about the same total.
- **Blocks (`plenum.PlenumRegistry`, own registers)**: `mainsteel_plate`, `mainsteel_band`, `heat_seam` (light 11),
  `main_hatch` (a trapdoor a hand opens; steams when open), `main_gauge[facing,level 0-4]` (needle; hisses steam at 3-4;
  comparator reads it). Flanges/pylons/rails are vanilla polished blackstone/basalt/blackstone wall, ladders vanilla.
  Assets from `tools/gen_plenum_blocks.py`. Drop themselves, no explosion loss.
- **Generation**: feature `relicforge:mains` on `#minecraft:is_nether`, step `top_layer_modification`. Skips whole
  chunks a fortress or bastion (any structure id containing those words) reaches into, and never cuts bedrock or block
  entities. `MainsTicker` (every 100 ticks in the Nether): turns gauges within 96 of players to their Main's band, and
  retrofits loaded chunks within 6 of players (2 a pass), settled once each (`MainsData`), skipping chunks where the
  Main already stands, chunks with player blocks (the Fallen Ladder MADE list, block entities, our blocks) and claims
  the near player can't build in (`Casters.mayEdit`).
- **Plenum Tap (`ModuleKind.TAP`, rune "tap", shape qdwdq)**: 8 frame blocks flat round a `main_hatch`, keystone
  carved on top (`Shapes.tap`, `Terrain.hatch`). `rune.PlenumTaps.run` draws off the Main's shared pressure
  (`MainsData.draw`) into the keystone; it's a MAKER on its conduit network. Statuses tap_drawing / tap_slack /
  tap_full / tap_no_main.
- **Mana road**: in the Nether a conduit network's losses count its faces /8 (`PlenumTaps.conduits`). A Ley
  Wellspring within 20 of a Main is on a line at twice the ley's strength (`PlenumTaps.nether` in `Wellsprings.spot`).
- **Interstice hook**: `MainsBuild.arrival` is `IntersticeArrivals.MAIN_FINDER`: Plenum Stitches land on the nearest
  Main's roof within 400, or in its hollow when the roof is buried.
- **Guide/advancement**: `main/mains` ("Under Pressure", standing on a Main, granted in `MainsTicker`) writes the
  guide's "The Plenum" section (Tap rune + shape).
- **Config**: `plenum.mains`, `plenum.retrofit` (server). Jams's server will regenerate the Nether instead (doc 6b).
- Deviations from the doc: seams are statically lit (no flicker); junction gauges are fixed at worldgen (only a
  Main's own gauges follow its pressure). Spine step `PLENUM` waits for step 3 as the build order says.
- Not in this step: Stokers, Valve Halls, Blowdowns, Boiler Rooms doors (step 2); roots, plating, Siphons (step 3).

## rf573: the plant comes to life, step 2 of the Nether/End expansion (Valve Halls, Stokers, Blowdowns, staff doors)

Not playtested. Design: project files `nether-end/nether-end-expansion-design.md` 3.2-3.5, 5.6, 7 (Jams: all A).
Previews: `nether-end/step2/` (Stoker bodies and parts, Valve Hall cutaways).
- **Valve Halls (`core.plenum.ValveHalls`, `ValvePuzzle`, pure, `PlenumHallsTest`)**: 30% of Main stretches tall enough
  hang a hall under the middle third (s = 36 mod 48, clear of flanges): 13 across, 3-5 rooms of 5 (lowest floor at 34+),
  a ladder down through the Main's floor. Top down: boiler rooms (3x3 Backrooms boiler, steam vents in the floor) and
  catwalk rooms (grate walkways over a drop), the valve room (3 or 4 `valve_wheel`s, a `hall_gauge` over each, pipes),
  then the control room (unbreakable `hall_casing` shell, `pressure_seal` in its ceiling over the ladder,
  `dead_console`, master wheel on the far wall with the Main's gauge over it, `plant_cache`). Caged lamps on the end
  walls, pylons under the corners. Drawn by `MainsBuild` after the Mains (new chunks and the retrofit alike).
- **The puzzle**: wheel i opened adds -1/0/+1 to each gauge (0-4); all at 3 opens the seal. Per seed: solvable without
  venting, needs 2+ turns, never solved by none or one. A turn that pushes a pipe past 0-4 vents out of that gauge
  (4 damage, shove) and snaps back. `plenum.Halls` (hooked from `BackroomsFixtureBlock.use`): turns 10 ticks apart per
  hall, provokes Stokers. Open, the wall's wheels spin loose. The seal opens from underneath by hand (staff-door
  arrivals). An opened hall reseals with its wheels shut after 3 days when nobody is inside (`Halls.reseal`).
- **Master wheel**: holds the Main's pressure at 60+ for 3 days (`MainsData.hold`; `pressure` and `draw` see it), once
  per hold. **Plant Cache**: each player once (`MainsData.Hall.opened`), rolls `relicforge:chests/plant_cache` with the
  player as THIS_ENTITY so `ChestLootModifier` adds relic extras (rule: treasure tier, blueprint 0.2).
- **Stokers (`plenum.Stokers`)**: ordinary Facsimiles with a saved `Stoker` flag, dressed by `core.plenum.StokerBodies`
  in the `level:plenum` parts from `tools/gen_plenum_staff.py` (heads welder_visor / gauge_face / firebox_mouth, arms
  tongs_arm / shovel_arm, fixtures insulation_mantle / pressure_tank / coal_scuttle, skin soot on the ashen material).
  Fire immune. Calm (no player targeting) until provoked for 2 minutes within 24 blocks: breaking plant, turning wheels,
  striking a Stoker. A calm one walks to plant near it and clanks at it (`Stokers.WorkGoal`). Spawned by `MainsTicker`
  (20% a look, 5 s) near a player within 32 of a Main or 24 of a hall: cap 3 (5 in a hall) Stokers + plant mimics within
  64, never within 32 of a placed block (`PlacedBlocks.anyIn`); on a Main roof 16-40 out or on a hall floor 8+ out.
- **Pipework mimics**: `Disguise.Form` VALVE, GAUGE, PIPE, DRUM (against exactly one mainsteel / hall_casing / boiler
  wall) and MAGMA (a heat seam in a plant nook; MISMATCH shows magma). `Disguise.PLANT`; `MimicFacsimile.growInPlant`
  (saved `Plant`, fire immune). 25% of plant spawns. Never in `LAND`.
- **Blowdowns (`plenum.Blowdowns`)**: Mains within 96 of a player are now kept (`MainsData.track`), so their pressure
  regrows. One at 90+ for 6000 ticks (a Tap's draw restarts the count) with a player within 96 of a Junction blows
  there (at most 2 at once, in memory only; a restart ends it with no shares). Relief wheels appear at the Junction's
  inside corners; 6 jets in a ring fire on an 80-tick cycle, two groups half a cycle apart: 24 ticks of tell (whistle,
  needles slam to 4) then 26 of jet (3 damage every 5 ticks, lift). Shutting the wheels on one side kills that side's
  group. Up to 4 Stokers pour out. 3 turns shut a wheel; all shut: each turner within 64 gets 1-2 Pressure Cores and 3-5
  plate. Shut or timed out (5 min): pressure 30, quiet 3 days. Loose plate and 2 cores at the start.
- **Staff doors (`plenum.PlantDoors`)**: 1 in 4 Boiler Rooms exit doors (by position, client and server agree) shows an
  orange line and a firebox crackle; through it (after Leave/Stay) you land in the Nether under your return point: the
  nearest Valve Hall's control room within 160, else on a Main, else safe ground. Return point cleared.
- **Nether ceiling noclip**: suffocating with your head in bedrock at y 118-127 in the Nether rolls the noclip chance into
  the Boiler Rooms (`BackroomsEvents.inNetherCeiling`). Config `backrooms.netherCeilingNoclip`.
- **Sounds (`tools/gen_plenum_sounds.py`)**: `plenum.drone` (client loop on the nearest mainsteel within 24, scanned
  every 2 s: `client.plenum.PlantDrone`, client setting `plantDrone`), `plenum.burst` (heard 160 out), `plenum.whistle`,
  `plenum.jet`.
- **Config**: `plenum.stokers`, `plenum.blowdowns`, `backrooms.netherCeilingNoclip` (server); `plantDrone` (client).
- **Test commands**: `/relicforge plenum hall` (to the nearest hall, says its turns), `blowdown`, `stoker`, `mimic`.
- Left for later: Plenum Torn Pages (step 7 lore), Stokers' heat-leaning relic rolls (step 7 pools), the fortress
  corridor door destination, Nether music giving way to the drone (the drone plays over it), seams flaring red in range
  of a burst, Blowdown/hall advancements (step 7 binder dividers).
