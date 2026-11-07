Compile-only stand-ins for the few Ponder API types `compat/PonderCompat` and `compat/PonderScenes` use (Ponder, the
Create team's scene library, MIT: https://github.com/Creators-of-Create/Ponder, branch `mc1.20.1/dev`). They compile
with the mod's own sources but are left out of the jar (`jar { exclude 'net/createmod/**' }` in build.gradle): at
runtime Ponder's real classes are used, and Relicforge only touches them when Ponder is installed
(`ModList.isLoaded("ponder")`, see `compat/PonderCompat`). Only the members Relicforge calls are declared; their names,
parameter types and return types must match Ponder's exactly (they were copied from the mc1.20.1/dev sources), so
keep them in step if Ponder changes.

The real Ponder, and the Flywheel 1.0 it needs on the client, ship inside Relicforge's jar (Jar-in-Jar, `jarJar` in
build.gradle, the versions Create 6 for 1.20.1 ships: Ponder 1.0.91, Flywheel 1.0.6-beta-266), so players install
nothing extra; Forge keeps the newest copy when Create brings its own. The `isLoaded` guard stays as a safety net.
