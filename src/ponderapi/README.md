Stand-ins for the few Ponder API types `compat/PonderCompat` and `compat/PonderScenes` use (Ponder, the Create team's
scene library, MIT: https://github.com/Creators-of-Create/Ponder, branch `mc1.20.1/dev`), for offline compile checks
only (`tools/compile_check.sh`, where Ponder's maven can't be reached). Gradle never compiles them (rf777c): it
compiles against the real Ponder jar, so a Gradle build (CI) fails if these drift from Ponder's API. Only the members Relicforge calls are declared; their names,
parameter types and return types must match Ponder's exactly (they were copied from the mc1.20.1/dev sources), so
keep them in step if Ponder changes.

The real Ponder, and the Flywheel 1.0 it needs on the client, ship inside Relicforge's jar (Jar-in-Jar, `jarJar` in
build.gradle, the versions Create 6 for 1.20.1 ships: Ponder 1.0.91, Flywheel 1.0.6-beta-266), so players install
nothing extra; Forge keeps the newest copy when Create brings its own. The `isLoaded` guard stays as a safety net.

rf788: the guide's in-page player (`compat/PonderGuide`) also uses a few foundation and catnip classes (PonderScene and
its SceneTransform, LerpedFloat, DefaultSuperRenderTypeBuffer); their stand-ins follow the same rule.
