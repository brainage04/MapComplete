# Chunk exploration

The HUD distinguishes an explored map from a saved download.

## Sub-features

- `explored`: Chunk exploration.

## How to get to it (user POV)

Join the generated dedicated server. Fly toward the frontier until the three islands register.

## Driving it with Fabric client GameTest

Preconditions: Complete Launch in `skill://verify-map-complete`.

- **Check the result.** Check `Map explored: all 3 map chunks received. WDL capture not confirmed` after the join. The test checks the HUD too.

## Gotchas

This drive runs without WDL. A real capture requires the matching WDL jar and a separate run described in `docs/DEVELOPMENT.md`.
