# MapComplete icon

The icon is Minecraft's filled map (`item/filled_map.png`) with the beacon screen's tick (`gui/sprites/container/beacon/confirm.png`) in front of it, on a 16x16 grid. Mojang owns both textures, and this repo holds only the finished icon.

## Files

| File | Size | Bytes | sha256 |
|---|---|---|---|
| `icon.png` | 1024x1024 | 20067 | `575133bda52d7cd9972d900faf56141e1846089fcce74a5b655431f5c1b243bc` |
| `icon-128.png` (in-jar) | 128x128 | 750 | `94ead17f6ee721dc9dedebdd9ee2c52c595be9bc1a2e024110c3b34faf819778` |

`common/src/main/resources/assets/mapcomplete/icon.png` is byte identical to `icon-128.png` and goes into both the Fabric and the NeoForge jar.

## How to regenerate

The script reads both textures from a Minecraft 26.3 client JAR and writes all three files:

```sh
python3 docs/icon/provenance/render.py <path to the 26.3 client JAR>
```

## Where it is declared

- `fabric/src/main/resources/fabric.mod.json`: `"icon": "assets/mapcomplete/icon.png"`
- `neoforge/src/main/resources/META-INF/neoforge.mods.toml`: `iconFile` (the mod-list row icon)
  and `logoFile` (the banner above the mod's details), both `assets/mapcomplete/icon.png`.
  NeoForge 26.2's `DefaultModDisplayInfo` reads `iconFile` for `icon()` and `bannerFile`, then
  `logoFile`, for `banner()`.

The GameTest mod (`fabric/src/gametest/resources/fabric.mod.json`, id `mapcomplete-gametest`)
is a separate test-only mod and gets no icon.
