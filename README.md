# MapComplete

MapComplete is a client-only Fabric and NeoForge mod for Minecraft 26.4.1 that tells you when you have received every chunk of the map you are standing on, and when [Archive World Downloader](https://github.com/thearchive-world/archive-world-downloader) (WDL) has captured all of them. It works on any server, needs nothing installed there and never sends anything to the server.

## Features

- **Map tracking**: a chunk with at least one block that is not air (barriers count) is a map chunk, and the map is every map chunk reachable from the start chunk in steps of at most the gap plus one chunks, so islands separated by up to the gap in empty chunks belong to one map
- **Frontier arrow**: the panel points at the nearest chunk your client has not received yet that could still hold part of the map, with its distance, compass point and chunk
- **Explored milestone**: a chat message and a sound tell you when the frontier is empty and every chunk that could belong to the map has been received
- **WDL capture milestone**: the map counts as captured only when WDL's own records list every map chunk as captured by the running download, and a challenge sound plays with the message that it is safe to save
- **Capture hints**: without WDL, or while no download runs, the explored message says that capture is not confirmed, and while a download runs the panel points at the nearest chunk WDL has not captured
- **Never-arrived hint**: a frontier chunk the server has not sent although you stood within 2 chunks of it for a few seconds is listed as never arrived, and the map is not explored while any are left
- **Start chunk control**: a key, a key at the looked-at chunk and a command move the start chunk, for worlds that begin in a waiting lobby away from the map
- **Panel**: a HUD panel in the top-left corner shows the map chunk count, the unknown frontier, the gap, the nearest unknown chunk and the WDL state, and can be moved with `/hudelementeditor`

## Requirements

- Minecraft 26.4.1
- Java 25+
- [Fabric Loader](https://fabricmc.net/use/) 0.20.0+ with [Fabric API](https://modrinth.com/mod/fabric-api) ([download the latest release](https://modrinth.com/mod/fabric-api/versions)), or [NeoForge](https://neoforged.net/) 26.4.0.0-beta+
- [HudRendererLib](https://github.com/brainage04/HudRendererLib) 1.0.0+ ([download the latest release](https://github.com/brainage04/HudRendererLib/releases/latest))
- [Cloth Config](https://modrinth.com/mod/cloth-config) 26.4.173+ ([download the latest release](https://modrinth.com/mod/cloth-config/versions))

## Commands/Keybinds

- `]` (Reset Map Tracking Here) - forgets every chunk and starts a new map at your chunk
- `[` (Start Map At Looked-At Chunk) - keeps every chunk received so far and moves the start to the chunk under your crosshair, or to your own chunk when you look at no block
- `\` (Toggle the panel) - shows or hides the panel
- `/mapcomplete` - prints the panel to chat
- `/mapcomplete reset` - does the same as the reset key
- `/mapcomplete start` - starts the map at your chunk and keeps received chunks
- `/mapcomplete start look` - does the same as the start key
- `/mapcomplete start <chunkX> <chunkZ>` - starts the map at that chunk
- `/mapcomplete config [status]` - shows every setting, and each setting below also takes `status`
- `/mapcomplete config gap <0-16>` - the empty chunks allowed between parts of one map (default: 3)
- `/mapcomplete config hud enable | disable | toggle` - shows or hides the panel (default: enabled)
- `/mapcomplete config sounds enable | disable | toggle` - plays a sound for each milestone (default: enabled)
- `/mapcomplete config never_arrived_seconds <0-600>` - the seconds next to a missing chunk before it is listed as never arrived, and 0 turns the hint off (default: 8)
- `/mapcomplete config reload` - reads the config file again
- `/mapcompleteconfig` - opens the settings of the panel: its place, colors, width and text style
- `/hudelementeditor` - moves the panel, a command of HudRendererLib

## Config

Settings are stored in `config/mapcomplete.json`, which is created on first start. Each key is the name in its command, such as `gap`. A file that cannot be read or has an unknown key stays untouched, and the current settings stay, or the defaults at startup.

After editing the file outside the game, run `/mapcomplete config reload`. Until then, commands change settings for the current session only and leave your edits on disk untouched.

The place, the look and the on/off switch of the panel are in `config/mapcomplete_panel.json`. Move the panel with `/hudelementeditor`, or change it on the screen that `/mapcompleteconfig` opens.

## Compatibility

[Archive World Downloader](https://github.com/thearchive-world/archive-world-downloader) 1.4.0+26.4 is the tested version, and a WDL version whose capture-record internals differ makes the panel say its records are unreadable

## Documentation

- [Building and GameTests](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/GRADLE_RUN_TASKS.md)
- [Releases](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/RELEASE.md)
- [Modrinth publishing](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/MODRINTH.md)
- [CurseForge publishing](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/CURSEFORGE.md)
- [Using MapComplete](docs/USAGE.md) - what counts as the map, the two milestones, the WDL workflow and waiting lobbies
- [Development](docs/DEVELOPMENT.md) - how the WDL capture state is read and the client GameTest
- [Icon](docs/icon/README.md) - artwork source and credits
