# Layer configs: findings (fix/layer-configs)

## Verified by javap (neoforge-21.1.265-merged.jar)
- `DedicatedServer.initServer()` calls `ServerLifecycleHooks.handleServerAboutToStart` (offset 503) and `handleServerStarting` (794).
- `handleServerAboutToStart` calls `ConfigTracker.INSTANCE.loadConfigs(ModConfig.Type.SERVER, FMLPaths.CONFIGDIR, <world>/serverconfig)` and then posts `ServerAboutToStartEvent`.
- `handleServerStopped`-side: `ConfigTracker.unloadConfigs(SERVER)` on stop.
- So the layer, which calls the native `initServer()` (LayerServerHost.start), already runs the SERVER config load on the native path. The layer does NOT load SERVER configs itself.

## Layer code today
- `FmlHost` (java/cim-bootstrap) loads COMMON configs via the SHADOWED class `cim.shadow.neoforge.net.neoforged.fml.config.ConfigTracker`.
- The native `handleServerAboutToStart` uses the UNSHADOWED `net.neoforged.fml.config.ConfigTracker`.
- Hypothesis (UNVERIFIED): under shadowing these are two `INSTANCE`s. COMMON configs go to one tracker and SERVER configs to the other, so mods see their specs as not loaded. This would explain "Cannot get config value before config is loaded". Needs a runtime check (which tracker holds the registered ModConfig per mod).
- `LiveMenus` (live-mod) calls `net.neoforged.fml.config.ConfigTracker.INSTANCE.loadDefaultServerConfigs()` at self-test time, unshadowed.

## Diagnostics fix (implemented)
- `LiveProtocol.tickAt` now logs the first tick failure per block-entity CLASS (set of class names), with the first 8 stack frames (`firstFrames`). Cand17 had a once-per-process flag; this replaces it.

## Not done / unsure
- No config-loading helper added: native initServer already loads SERVER configs; a second manual load risks double load. The shadow-vs-unshadowed tracker split is the lead to verify first.
- Not compiled: no gradle build (disk 6 GB free on /), no tests run. The LiveProtocol edit is unverified by compiler.
- Truth server dir (~/hud-work/truth/server) is absent on this machine; the jar was taken from ~/c-imagine-green-20261107/scene-mod/build/moddev/artifacts.

## Resolution (fix/layer-configs follow-up, 2026-11-29)
- SHADOW VS NATIVE SPLIT: REJECTED. There is one tracker in the layer. The NeoForge runtime is defined by `ShadowClassLoader` with relocation (`NativeReloc.relocate`), and mod jars are refs-only relocated (`NativeReloc.relocateMod`, `cim-reloc::relocate_class_refs_only`). Every `net/neoforged/**` reference in a mod class, including `LiveMenus`, is rewritten to `cim/shadow/neoforge/net/neoforged/**`. So Create links to the same shadow `ConfigTracker.INSTANCE` as the native `initServer` path. The unshadowed name in `LiveMenus` is compile-time only.
- Native SERVER load: `ServerLifecycleHooks` (merged jar, javap) calls `ConfigTracker.INSTANCE.loadConfigs(SERVER, configDir, getServerConfigPath(server))` on that same instance inside `initServer()`. Stop calls `unloadConfigs(SERVER)`. Mod registration goes through `ModContainer.registerConfig` into `ConfigTracker.INSTANCE`.
- `FmlHost` COMMON load also goes to the same instance (`cim.shadow...`).
- New `LayerConfigs` (cim-bootstrap): after `initServer()` it logs a per-type census (`[cimlive] configs probe type=... tracked= loaded= tracker=shadow`). It loads SERVER only if tracked>0 and loaded==0, once, and unloads only its own load on stop. On the current path the native load already happened, so no second load is made.
- Still unexplained: the "Cannot get config value before config is loaded" report. The next Easton boot's probe lines decide it.
