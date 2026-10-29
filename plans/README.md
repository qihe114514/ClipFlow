# Animation improvement plans

| Plan | Title | Severity | Status |
| --- | --- | --- | --- |
| 001 | Reveal the player through a mask and stabilize liquid-button stretching | HIGH | IN PROGRESS |

Recommended execution order: implement plan 001 as one coordinated change because the player reveal, shared cover, and gesture coordinate fixes affect the same interaction. Validate slow drags and interruptions on a device before release; geometry tests alone cannot establish visual continuity.
