Compile-only stand-ins for the few Jade API types `compat/JadeCompat` uses (Jade 11.x for Forge 1.20.1, checked against
Jade-1.20.1-Forge-11.13.3, the version in the Relic Forge pack). They compile with the mod's own sources but are left
out of the jar (`jar { exclude 'snownee/**' }` in build.gradle): at runtime Jade's real classes are used, and Jade only
loads the plugin when it is installed. Only the methods JadeCompat calls are declared; their signatures must match
Jade's exactly (`javap -cp Jade-*.jar snownee.jade.api.IWailaClientRegistration`), so keep them in step if Jade changes.
