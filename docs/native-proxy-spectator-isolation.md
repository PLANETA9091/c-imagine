# Spectator visibility of mounted collision shells

The stock client shows invisible living entities to spectators. At non-full-block collision proxies this produced visible shulker shell artifacts over the rendered model. Keep the physical mounted shell for normal clients, but hide the explicitly registered shell for spectator viewers only. No global entity texture change, no generic removal of real shulkers. Remove registrations when the proxy goes away or its chunk unloads, and restore the usual visibility when leaving spectator mode.

This is the independently portable subset of the V48 test-server change. Normal-mode and spectator checks were performed on that server; they showed the intended distinction. This patch is not a new verification run against main, not a Copycat placement/material fix, and not a universal rendering claim.

## Reproduce the compiled-class check

The two files were compiled against current main's own gallery source tree (no older gallery binary on the classpath), using JDK 25.0.5.0.3 and Paper API 26.3 build 277. All three directly affected class files matched the historical tested V48 target.

Run from repository root with JDK 25 and the gallery Maven dependencies.

```sh
out=$(mktemp -d)
mvn -q -f gallery-plugin/pom.xml -Dpaper.version=26.3.build.277-stable \
  org.apache.maven.plugins:maven-dependency-plugin:3.7.0:build-classpath \
  -Dmdep.outputFile="$out/deps"
javac -proc:none -cp "$(cat "$out/deps")" \
  -sourcepath gallery-plugin/src/main/java -d "$out" \
  gallery-plugin/src/main/java/dev/cim/f2v/DoorCollision.java \
  gallery-plugin/src/main/java/dev/cim/f2v/ProxySpectatorVisibility.java
(cd "$out" && sha256sum -c <<'HASHES'
85e03da6b896530959bcb69d4c6f28b615ce6d496f6e486ff06f821cde133913  dev/cim/f2v/DoorCollision.class
42ebe25b6e1b82eee9eac9039c9f4b86daa7149b4760070fcb966eab1626d649  dev/cim/f2v/DoorCollision$Proxy.class
a71283d449fa626eba7ad233135180fe7fda956898d397b4a5841b977d4e7189  dev/cim/f2v/ProxySpectatorVisibility.class
HASHES
)
```

The ordinary Maven Java 21 release target is unchanged. The JDK 25 byte comparison is a separate historical verification recipe.
