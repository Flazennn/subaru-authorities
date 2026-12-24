# Subaru's Authorities

A Fabric mod for Minecraft 1.21.1 that recreates Natsuki Subaru's Authorities from Re:Zero.

## Current power: Invisible Providence (Authority of Sloth)

- `/subaru grant <targets> sloth` gives the power (permission level 2).
- `/subaru revoke <targets> sloth` removes it. `/subaru revoke <targets> all` removes every power.
- `/subaru list [targets]` shows the powers a player owns.

### Controls (rebindable in Controls)

| Key | Action |
| --- | --- |
| `V` | Pull out the hand, or put it back. |
| `G` | Latch the hand onto the mob you look at, or let go. Range is 10 blocks. The hand reaches through blocks. |
| `C` | Smash the latched mob into the ground. |
| `B` | Throw the latched mob far along your view. |

### Rules

- Only you see the hand: its 3D model, particles and sounds. Other players see what the hand does to mobs.
- Pulling the hand out plays an 8 second cutscene for you only. First the camera tilts down at your chest. Then the camera pulls out of your eyes into third person, in front of you, and a black glowing aura appears inside your chest. The hand punches out of that aura fast, with impact flashes, camera kicks, particles and sounds. Then the hand moves to your right side, the camera eases back to your normal view, and the hand floats at your lower right and follows your look.
- The cutscene changes only your view. Your mouse look is locked during the cutscene, and your held item and first-person hand are hidden. You cannot put the hand back until the cutscene ends.
- A latched mob floats in front of you and follows your look. It lets go if it dies, gets more than 24 blocks away, or you press `G`, `V` or die.
- The hand and a held mob pass through solid blocks.
- Smash: lifts the mob, then slams it into the ground below. Deals 10 magic damage on impact and costs you 2 hearts.
- Throw: hurls the mob far along your view. Deals 5 magic damage and costs you 2 hearts.
- Smash and throw work on mobs in the air.
- Creative users pay no health. Creative players cannot be grabbed.
- Powers are saved per player and kept after death.

## Build

```
./gradlew build
```

The mod jar is in `build/libs/`.
