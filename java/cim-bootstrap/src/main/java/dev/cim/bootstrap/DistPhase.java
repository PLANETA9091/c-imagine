package dev.cim.bootstrap;

/**
 * Dedicated-server dist strip, ordered the way the real pipeline orders it.
 *
 * <p>Real NeoForge runs {@code RuntimeDistCleaner} in {@code Phase.AFTER}
 * (ModLauncher): the mixin transformer sees the target class WITH its
 * {@code @OnlyIn(Dist.CLIENT)} members, and the members are removed only
 * after mixins applied. Stripping before mixin (what the relocator did) turns
 * a client-only {@code @Shadow} target into "not located" — Sable's
 * {@code StickerBlockEntityMixin} shadows Create's {@code playSound(Z)V},
 * which is {@code @OnlyIn(CLIENT)}.
 *
 * <p>The bootstrap (host side, no ASM) drives the two steps around relocation
 * and mixin; the implementation lives where ASM is available (the layer side).
 * When no implementation is installed the relocator strips early, as before.
 */
public interface DistPhase {

    /** Bytes to relocate plus the opaque state {@link #finish} needs. */
    final class Pending {
        public final byte[] relocatable;
        public final Object token;

        public Pending(byte[] relocatable, Object token) {
            this.relocatable = relocatable;
            this.token = token;
        }
    }

    /**
     * Before relocation. {@code token} is null when the class has no
     * client-only members (then {@code relocatable} is {@code original}).
     */
    Pending defer(String name, byte[] original);

    /** After mixin: remove the deferred members (no-op for a null token). */
    byte[] finish(String name, Object token, byte[] postMixin);
}
