# Carrier components refused on Paper 26.3 (Easton OURS log triage)

Source: `~/hud-work/horizon-play/scratch/easton-ours-logs/latest.log`
(4145 `carrier components refused` lines in total).

## Failing calls

| # | Line count | Owner class | Method / message | Real 26.3 method | Status |
|---|---|---|---|---|---|
| 1 | 4135 | `org.bukkit.craftbukkit.inventory.CraftItemStack` | `asBukkitCopy(net.minecraft.world.item.ItemStack)` absent; only `asBukkitMirror(ItemStack)` remains (mirror, refused by design) | `asBukkitCopy(net.minecraft.world.item.ItemInstance)` (`ItemStack implements ItemInstance`) | Fixed in `CarrierApply.copyBack` |
| 2 | 10 | `net.minecraft.core.component.DataComponentPatch` codec (`minecraft:equippable`) | `Failed to get element create:copper_armor_equip from registry minecraft:sound_event` | n/a (data: mod sound is not in the vanilla sound_event registry) | Fixed in `CarrierComponents.map`: non-vanilla `equip_sound` dropped, slot kept |

No other failure class appears in the log. Every other reflective call (`Codec.parse`, `getOrThrow`,
`asNMSCopy`, `applyComponents(DataComponentPatch)`, `RegistryOps.create`) was reached without error.

## Verification against the server jar

Checked with `javap -p` on `org/bukkit/craftbukkit/inventory/CraftItemStack.class` from
`~/hud-work/horizon-play/srv/versions/26.3/paper-26.3.jar` and `net/minecraft/world/item/ItemStack.class`
from `META-INF/versions/26.3/server-26.3.jar` inside `srv/cache/mojang_26.3.jar`:

- `CraftItemStack.asBukkitCopy(ItemInstance)` and `asBukkitMirror(ItemStack)` exist; no `asBukkitCopy(ItemStack)`.
- `ItemStack implements DataComponentHolder, ItemInstance`.
- `ItemStack.applyComponents(DataComponentPatch)` exists.

Build used for the jar check is 26.3 build 259 (the one the server bundles). The log comment mentions build 263; not re-checked.

## Tests

- `CarrierComponents --selftest` with compiled classes (javac 25, paper-api and gson from `~/.m2`): ALL PASS, including a new case for the mod equip_sound.
- Not done: a reflective signature table against the server jar (needs the NMS classes on the classpath; out of scope for a no-server selftest).
- Not done: an in-game re-run on Easton.
