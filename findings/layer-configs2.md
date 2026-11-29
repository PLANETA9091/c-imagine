# layer-configs2: why no "[cimlive] configs probe" lines on Easton

Read-only findings from ~/cim-stand/ours/logs/server.log (Easton) and the candidate18 source.

- The 07:48 layer boot logged `[c-imagine] layer server: started` (printed after ensureServerConfigs in LayerServerHost.java) and zero `configs probe` / `configs ... FAILED` lines. The source makes the probe unconditional inside ensureServerConfigs, so a missing line means the running LayerServerHost did not execute that call.
- The deployed ours/modules/imagine/cim-bootstrap.jar (mtime 07:47:51) contains LayerConfigs.class and an ensureServerConfigs call. The m2 copy (m2/repo/java/cim-bootstrap/build/cim-bootstrap.jar) does not contain it, but the log line "layer server: started" is present in both.
- Unverified: which copy the layer actually loads at runtime. The layer dir (ours/layer1211) has no bootstrap jar, so the classpath source was not identified.
- The only other path that would silence the probe is an exception before the call; that would print `start FAILED`, which is absent.

Fix in this branch: every boot now logs `configs: boot check begin` before the first tick, and every skip logs `configs: skipped: <reason>`. The FAILED line states that the layer continues without its own load. Ordering is unchanged: the load runs after initServer and before handleServerStarted and before STARTED is set, so no tick can precede it.

Not verified: whether NeoForge's native handleServerAboutToStart already loads SERVER configs (the code comment says so; not checked with javap).
