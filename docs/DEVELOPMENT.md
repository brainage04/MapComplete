# Development

This page covers only what differs from [Building and GameTests](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/GRADLE_RUN_TASKS.md).

## Reading WDL's capture state

WDL's public `Wdl.overlaySavedChunks` returns nothing while its coverage overlay is off, so MapComplete reads the index behind it. It compiles against WDL without bundling it, calls `Wdl.state()` directly and reads the private static `Wdl.controller` through the accessor mixin `IWdlAccessor`, which Mixin skips when WDL is not installed. `controller.savedChunks().snapshot(dimensionId)` lists the chunks the running download has captured. WDL adds a chunk there as soon as it has taken the chunk's snapshot, clears the index when a download starts and once its save has finished, and keys it by the client's dimension id, the same id MapComplete uses. If a different WDL version lacks any of these, the panel says `WDL's records are unreadable` and the map can never reach captured.

## Client GameTest

Passing `-PwdlJar=/path/to/archive-wdl-fabric-1.3.0+26.3.jar` to `:fabric:runProductionClientGameTest` loads that WDL jar too.

The client GameTest starts a local dedicated server with a void world and stone islands and explores it by flying toward the panel's arrow. Without WDL it checks that the map (three islands three chunks apart) reaches explored while a fourth island five chunks away stays out, that no capture is confirmed, and that the gap command and the reset key work. With `-PwdlJar`, that WDL jar is loaded too: the map is first explored with no download running (capture not confirmed), then a real download is started at the spawn, the panel points at the map chunks WDL has not captured, the map counts as captured only once WDL's own index holds every map chunk, and after `/wdl stop` the saved region files must contain every map chunk. It never connects to a public server.

There is no automated NeoForge test. By hand, the panel, the keys and the commands have been tested in a NeoForge world, and reading World Downloader's records only at the title screen.

## Recordings

A recorded client GameTest films `MapCompleteShowcase` (in `fabric/src/recording`) and skips the checks. A plain run does the opposite.

- The film needs `-PwdlJar`, because it also shows MapComplete with World Downloader.
- It uses GUI scale 2, one below the recording standard, so both mods' panels fit beside the caption.
- The recorder's numbers move to the top-right corner, because MapComplete's panel is in the top-left one.
