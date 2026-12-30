# Original source-only block SFX proof

These tools compare original local Minecraft 1.21.1/block-mod sound event
definitions and original local OGG assets against a local stock target
installation. They do not download sounds, include game audio in this repo,
or globally override normal vanilla sound events. They only consume the
default block sound profiles produced by the native source shape census.
Do not pass music, records, or unrelated sample catalogs.

- Run audit-source-sounds.py with explicit source/target asset roots/indexes,
  native sound-profiles.json, local installed mod jars if needed, and output
  directory. Generated source graph paths are private local inputs: never commit.
- Run stage-source-sound-overlay.py with the resulting graph and exact baseline
  CIM pack. It stages disjoint cim-audio:source_1211/... aliases and exact local
  original SFX bytes, preserving prior entries and ordinary stock sound events.
  It does not change the live pack or deploy anything.
- NativeDefaultSoundProof.java tests actual stock 26.3 native SoundEvent registry
  coverage of the original default profiles.
- NativeSfxDecoderProof.java is an exact-fixture stock-native sound registration
  + JOrbis decode + OpenAL Soft loopback proof. Compile against authorized
  local stock 26.3 client libraries. Run using a private audio-only pack
  containing only the 516 exact source aliases and 958 original OggS files.
  It opens an explicit software loopback device, not physical speakers, and
  checks exact fixture counts. Do not substitute physical playback.

Actual measured fixture: 519 default source sound IDs, 518 recognized stock
vanilla events, one mod event; 516 source alias candidates, 514 otherwise
identical definitions with different underlying source/target asset hashes.
958 authorized local original source SFX files, 18,889,535 exact raw bytes.
Actual stock native SoundEventRegistrationSerializer + JOrbis decoder passed
6,233 checks, 516 native aliases, 2,822 native event references, all 958 original
files decoded (66,484,232 PCM bytes). Two isolated actual OpenAL loopback
samples matched original audio at normalized correlation >0.99999997.
Physical output was never opened.
Actual gameplay-source event delivery, event seed/volume/pitch, contextual
sound overrides and live pack compatibility still need their own checks.
No music generation or copyrighted external music fetching.
