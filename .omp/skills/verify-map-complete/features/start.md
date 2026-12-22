# Tracking reset

A reset starts tracking at the current chunk. A command can instead choose another chunk.

## Sub-features

- `start`: Tracking reset.

## How to get to it (user POV)

Fly to the last island, press `]`, then enter `/mapcomplete start 0 0`.

## Driving it with Fabric client GameTest

Preconditions: Complete Launch in `skill://verify-map-complete`.

- **Check the result.** Find `Tracking reset: the map now starts at chunk` and then `Map start set to chunk 0, 0`.

## Gotchas

Use the default key binding in a fresh run. The test controls both the client and its dedicated server.
