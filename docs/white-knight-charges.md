# White Knight weapon charges

The WZ charge levels supply the buff's damage percentage and duration, but do
not specify a status probability or fire/lightning status parameters. Ice's
`y` is not identified as a freeze duration in the supplied descriptions. The
following are **custom server rules**, not claims about v83 skill data. Change
them in `config.yaml`; a zero chance disables that status.

| Setting | Default | Meaning |
| --- | ---: | --- |
| `WK_FIRE_STATUS_CHANCE` | 30 | Percent per damaged target |
| `WK_FIRE_STATUS_DURATION_MS` | 4000 | Burn duration in milliseconds |
| `WK_FIRE_TICK_PERCENT` | 5 | Percent of the triggering target's damage per one-second tick |
| `WK_ICE_STATUS_CHANCE` | 30 | Percent per damaged target |
| `WK_ICE_STATUS_DURATION_MS` | 2000 | Freeze duration in milliseconds |
| `WK_THUNDER_STATUS_CHANCE` | 30 | Percent per damaged target |
| `WK_THUNDER_STATUS_DURATION_MS` | 2000 | Stun duration in milliseconds |

Chances are clamped to 0–100. Nonpositive duration disables the respective
status; a nonpositive tick percentage disables burn. Burn uses the existing
POISON wire status and nonlethal damage scheduler, with ticks capped at 32767.
Ice uses FREEZE and thunder uses STUN. The existing monster-status service
broadcasts and expires these statuses. Bosses, weapon-immune targets, and
targets immune or resistant to the charge element cannot receive them.
Charged Blow separately rolls its authored stun. Client-reported damage remains
subject to Cosmic's existing validation model; it is not fully recalculated by
the server.

The packet layout is unchanged. OpenStoryRS recognizes these status masks and
renders poison ticks and immobilization; because burn uses POISON, its generic
poison tint is green rather than a distinct fire effect. OpenStoryRS also sends
a redundant cancellation request after an empty Charged Blow without Advanced
Charge, which remains compatible with server-side consumption. Verify visuals
and timing in a live client/server session when deploying custom values.
OpenStoryRS currently uses Charged Blow's own damage multiplier even when
Advanced Charge is learned. Cosmic accepts the Advanced Charge maximum during
validation, but cannot supply that higher client-calculated damage without a
corresponding client change.
