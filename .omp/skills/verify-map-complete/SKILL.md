---
name: verify-map-complete
description: Verify MapComplete with Fabric client GameTest after changes to chunk exploration, gap selection, tracking reset.
---

# Verify MapComplete

## Doctor

Run `test -x gradlew && test -f fabric/src/gametest/resources/fabric.mod.json && ~/.omp/agent/tools/bin/nomad-heavy --status` in the checkout root first and after any surprise. Stop on failure.

## Launch

Use a fresh checkout. Run this batch once in Bash. Do not share the checkout between concurrent runs.

```bash
set -euo pipefail
mkdir -p "$HOME/agent-work/verification/verify/map-complete"
out=$(mktemp -d "$HOME/agent-work/verification/verify/map-complete/run.XXXXXX")
echo "$out"
(
set -x
test -x gradlew && test -f fabric/src/gametest/resources/fabric.mod.json && ~/.omp/agent/tools/bin/nomad-heavy --status
~/.omp/agent/tools/bin/nomad-heavy --mem 12G --checkout "$PWD" -- bash -euc 'xvfb-run -a ./gradlew --no-daemon --console=plain :fabric:runProductionClientGameTest' 2>&1 | tee "$out/client.log"
for marker in 'joined the game' 'Map explored: all 3 map chunks received. WDL capture not confirmed' 'Gap set to 1 empty chunks' 'Map explored: all 1 map chunks received' 'Gap set to 3 empty chunks' 'Tracking reset: the map now starts at chunk' 'Map start set to chunk 0, 0' 'Stopping server' 'BUILD SUCCESSFUL'; do
  grep -F "$marker" "$out/client.log"
done
) 2>&1 | tee "$out/run.log"
test -s "$out/run.log"
```

## Drive

Read `skill://verify-map-complete/features/README.md`. Launch drives these paths together. Check each entry before reporting it.

## Evidence

Require exit zero and a player join followed by the exploration, gap, reset and start messages in `client.log`. Keep `run.log` and the outputs in the printed directory. A missing marker blocks that feature.

## Cleanup

Require `Stopping server` and the completed Nomad job. Discard the disposable checkout after the run. Retain the client log outside it. Confirm `test -s "$out/run.log"` afterwards.
