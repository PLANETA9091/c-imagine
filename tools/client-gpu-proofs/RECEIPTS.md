# Verified source-only tool receipt

December 30, 2026.

- All four opt-in observation sidecars rebuilt successfully using actual local original
  NeoForge 1.21.1 API and JDK21 --release 21.
- Portable archive/atlas/base-model/shape and face compiler entrypoints use explicit CLI
  paths instead of machine-specific directories.
- Portable native atlas verifier, native base model verifier, base face program compiler,
  and native shape verifier reproduced the existing actual source proof JSON byte-for-byte
  when rerun against the original native artifacts.
- Native source scope is documented in README.md; artifacts are private local QA and
  are intentionally **not committed**. No game audio, textures, models, world data,
  source mod implementation or user identifiers are included.
- This is a standalone diagnostic/source-data compilation change only. It does not modify
  any active renderer, runtime, mod source, resource pack, or live test server.
  It is not a claim of full source-world or stock-client gameplay parity.
