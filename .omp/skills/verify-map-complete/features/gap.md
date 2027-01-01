# Gap selection

The gap controls which islands count toward the map.

## Sub-features

- `gap`: Gap selection.

## How to get to it (user POV)

Enter `/mapcomplete config gap 1`, then `/mapcomplete config gap 3`.

## Driving it with Fabric client GameTest

Preconditions: Complete Launch in `skill://verify-map-complete`.

- **Check the result.** After the first gap message expect one map chunk. After the second expect three again.

## Gotchas

A previous three-chunk announcement before the first command does not prove the second command worked.
