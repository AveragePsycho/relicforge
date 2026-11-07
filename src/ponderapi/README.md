Compile-only stand-ins for the few Ponder API types `compat/PonderCompat` and `compat/PonderScenes` use (Ponder, the
Create team's scene library, MIT: https://github.com/Creators-of-Create/Ponder, branch `mc1.20.1/dev`). They compile
with the mod's own sources but are left out of the jar (`jar { exclude 'net/createmod/**' }` in build.gradle): at
runtime Ponder's real classes are used, and Relicforge only touches them when Ponder is installed
(`ModList.isLoaded("ponder")`, see `compat/PonderCompat`). Only the members Relicforge calls are declared; their names,
parameter types and return types must match Ponder's exactly (they were copied from the mc1.20.1/dev sources), so
keep them in step if Ponder changes.

Ponder needs Flywheel 1.0 on the client. Players without Ponder lose nothing but the scenes.
