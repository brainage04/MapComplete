# Using MapComplete

## What counts as the map

- A chunk is a **map chunk** when it holds at least one block that is not air (barriers count).
- The map is every map chunk you can reach from the **start chunk** in steps of at most *gap + 1* chunks along each axis, so islands separated by up to *gap* empty chunks (void between islands) belong to the same map, and an island further away does not. The default gap is 3.
- The start chunk is the chunk you stand in when you enter a world (another server, a new game, a dimension change). You can move it, see [Waiting lobbies](#waiting-lobbies-and-the-start-chunk).
- The **frontier** is every chunk within *gap + 1* of a map chunk that your client has not received yet. Any of them could still hold part of the map. The panel points you at the nearest one.
- Chunks you have received stay known when the server unloads them behind you, so you can fly on.

No map size is hardcoded, so the mod does not know how big any map is.

## The two milestones

The mod keeps two separate states:

1. **Explored**: the frontier is empty. Every chunk that could belong to the map has been received. Chat: `Map explored, all N map chunks received. …`
2. **Captured by WDL**: the map is explored **and** WDL's own records list every map chunk as captured by the running download. Chat: `All N map chunks captured by WDL, safe to save.` with the challenge-complete sound.

"Captured" is only ever read from WDL itself, never assumed after a timer. If WDL is not installed, or its records cannot be read (another WDL version), the mod stops at explored and says so:

> Map explored, all N map chunks received. WDL capture not confirmed, save and check.

If WDL is installed but no download is running, nothing counts as captured and the message is

> Map explored, all N map chunks received. WDL capture not confirmed, no WDL download is running.

Both play a low bass note instead of the challenge sound. Without WDL's records, save the download and open it to check. With a download running, the explored message instead says how many map chunks WDL has still to capture, with a high note.

### Chunks that never arrive

Some servers may never send a chunk at all. If the server has not sent a frontier chunk although you stood right next to it (within 2 chunks) for `never_arrived_seconds` (default 8), the panel lists it as **never arrived**. That is only a hint, because a chunk the server is slow to send looks the same. A never-arrived chunk is still unknown, so the map is **not** explored while any are left, and the message is

> Map explored except N edge chunks that never arrived. Walk toward them. Not complete yet.

and the panel points at the nearest one. When such a chunk does arrive later it is treated like any other: if it holds blocks, the map grows and its new edge reopens the frontier.

## Using it with WDL

1. Install MapComplete next to WDL 1.3.0+26.3 in a Fabric (with Fabric API) or NeoForge 26.3 instance.
2. Join the server and get onto the game map.
3. Start the download in WDL. WDL forgets what it captured when a download starts, and it only captures chunks your client has loaded, so start it before you fly around.
4. If you entered the world in a waiting lobby that is not part of the map, set the start chunk once you are on the map (press `]`, see below).
5. Fly toward the arrow on the `Nearest Unknown` line until the panel says **explored**.
6. Wait for **safe to save**, then save or stop the download in WDL. If WDL has not captured some map chunks (for example because you explored before starting the download), the panel shows `Nearest Uncaptured` with an arrow: fly back there so WDL can capture them.

The panel's WDL line shows what WDL is doing: `not installed`, that its records are unreadable, that it is not downloading (WDL is installed but no download is running, so nothing counts as captured), `X/N chunks captured` while downloading, or `saving`. MapComplete does not use WDL's `recaptureSeconds`. WDL captures a chunk the moment it takes the chunk's snapshot, which is what MapComplete reads.

## Waiting lobbies and the start chunk

If the waiting lobby is within *gap* empty chunks of the map, it is simply part of the map and gets captured with it. If it is further away, the map you start in is just the lobby. Once the game has started and you are on the map, do one of:

- press **Reset Map Tracking Here** (`]`), which forgets every chunk and starts a new map at your chunk
- press **Start Map At Looked-At Chunk** (`[`), which keeps every chunk received so far and moves the start to the chunk of the block under your crosshair (up to 512 blocks away), or to your own chunk if you are not looking at a block
- run `/mapcomplete start <chunkX> <chunkZ>`.

## Panel, keys and commands

By default, the panel is in the top-left corner, or below the Keystrokes HUD of [BrainageHUD](https://github.com/brainage04/BrainageHUD) when that is installed. It hides with the rest of the HUD on F1. `/hudelementeditor` moves it, and `/mapcompleteconfig` changes how it looks. A panel that is already in `config/mapcomplete_panel.json` keeps its place until you drag it to the bottom edge of the Keystrokes HUD in `/hudelementeditor`:

```
MapComplete: exploring
Map Chunks: 412   Gap: 3
Unknown Frontier: 9
Nearest Unknown: ↗ 48 blocks NE
(chunk 7, -3)
WDL: 380/412 chunks captured
```

The arrow is relative to where you are looking (`↑` straight ahead), and the compass point and chunk are absolute.

| Key (default) | Action |
|---|---|
| `]` | Reset Map Tracking Here |
| `[` | Start Map At Looked-At Chunk |
| `\` | Toggle the panel |

Keys are rebindable under Options › Controls › Key Binds › MapComplete.

| Command | Action |
|---|---|
| `/mapcomplete` | Print the panel to chat |
| `/mapcomplete reset` | Same as the reset key |
| `/mapcomplete start` | Start the map at your chunk, keeping received chunks |
| `/mapcomplete start look` | Same as the start key |
| `/mapcomplete start <chunkX> <chunkZ>` | Start the map at that chunk |
| `/mapcomplete config` | Show every setting |
| `/mapcomplete config gap <0-16>` | Set the gap |
| `/mapcomplete config hud toggle` | Show or hide the panel |
| `/mapcomplete config sounds toggle` | Turn the milestone sounds on or off |
| `/mapcomplete config never_arrived_seconds <0-600>` | Set when a missing chunk counts as never arrived |
| `/mapcomplete config reload` | Read `config/mapcomplete.json` again |
| `/mapcompleteconfig` | Open the settings of the panel |
| `/hudelementeditor` | Move the panel |
