# Mod sound events for carrier components

## Approach
- Server side: no registry injection. Paper's SOUND_EVENT registry stays vanilla.
  `CarrierComponents.soundHolder` emits a modded id as an inline direct holder
  `{"sound_id": "<ns>:<path>"}`; vanilla ids stay bare strings. The 26.3 Holder<SoundEvent>
  codec should accept an inline SoundEvent where it accepts a registry key (unverified here:
  no 26.3 jar was inspected, disk has ~7 GB free).
- Client side: `F2vPack.scanModSounds` copies `assets/<ns>/sounds.json` and
  `assets/<ns>/sounds/**.ogg` for every non-minecraft namespace from the mod jars (first jar wins).

## Works (verified)
- `CarrierComponents --selftest`: ALL PASS, including a new case (modded equip_sound becomes an inline holder).
- The changed Java compiles (CarrierComponents + LayerStackData standalone; F2vPack only shows
  missing-dependency errors, none in the new lines).

## Client-side only / not covered
- Server-side playback of mod sounds (ClientboundSoundPacket with a registry holder, block/item sound
  types from mods) still needs registry entries; not done here.
- Jukebox songs and instruments are not handled.

## Risks
- Inline holder codec shape (`sound_id`, optional `range`) is from memory of the 1.21.x codec; verify on a real 26.3 server before relying on it.
- Pack size grows by every modded ogg in the jars (no filtering to referenced sounds).
- Namespace collisions: first jar wins for sounds.json, so a second jar's events in the same namespace are dropped.
