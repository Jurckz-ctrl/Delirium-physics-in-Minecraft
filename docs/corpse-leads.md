# Corpse leads (Forge)

Hold a lead and right-click a corpse's visible head, torso, arm or leg. One lead
is consumed in survival; the rope attaches to the actual clicked surface point
and pulls that part as you move. Each body segment supports one rope (ten at
most). After tying one arm to a fence, click the other arm with another lead and
tie it to a different fence. Existing attachments keep their original anchors.

Right-click a fence to transfer nearby corpses you are leading to that fence.
The selected body part is preserved. Place the fence high enough to suspend the
body; a low fence will keep the corpse on the ground. A newly tied rope starts
at its current distance and takes up slack at 0.8 blocks/s towards at most 1.5
blocks. Shift-right-click a body segment (empty hand or lead) to release just
that segment's rope; shift-right-click a fence to release its attachments. Each
consumed lead is returned once. Creative attachments do not duplicate leads.
Breaking one fence releases only its ropes; other anchors remain attached.
Exceeding 12 blocks releases the affected rope.

Fence attachments use Minecraft's own leash knot entity, model, texture and
placement/break sounds. Right-clicking an existing knot transfers held corpses;
with none to transfer, it releases tied corpses and allows vanilla knot/animal
interaction. Animals and corpses can share a knot. Removing the last corpse
cleans up an empty knot but preserves one still holding animals. Saved fence
attachments recreate knots after loading; destroying a knot releases its corpses.

Fence and part attachments are saved with the corpse. Tied corpses do not age
towards the normal cleanup timer. Player leads release when the player is no
longer available; ropes never force-load chunks. Existing corpse hit geometry
selects the attachment, and the server controls physics and ownership.

The native solver applies tension at the selected part using three short physics
steps per game tick, with bounded positional stabilization for hanging joint
chains. Moving player leads transfer some momentum through the attached body to
overcome floor friction. Stationary suspension uses local point mass/inertia and
passive rotational damping, with no prescribed head or limb orientation. Residual
rope stretch is corrected by moving the connected pose together, rather than
stretching the neck or shoulder by moving one segment alone. Multiple constraints
are solved in each of the same three substeps, not by stepping the world once
per rope. Old single-rope saves remain valid. Only tied bodies incur extra steps.

Validation:

- Forge JUnit suite, including attachment transforms and malformed save data.
- With `ACTIVERAGDOLL_TEST_CONFIG` pointing to a private runtime folder, the
  native test suspends adult and baby corpses by head, forearm, shin and torso
  for 240 ticks each and checks finite motion and bounded rope stretch.
- Walking-speed dragging (2.8 blocks/s, configured 2.5-block lead length) covers all
  ten body segments at surface corners and checks torso travel and release.
- Head suspension checks native neck separation and settled angular speed. Two
  forearm constraints support adult/baby corpses and release independently.
- `runGameTestServer -PgameTestNamespaces=activeragdoll_leads` exercises the
  interaction, item consumption, fence transfer, save/load and broken fence.
  It also verifies two players' independent ownership, shared corpse/animal
  knots, independently clicked/tied forearms, and an actual distant chunk save,
  unload and reload from disk with two fence attachments.
- The knot reference belongs to each corpse and is cleared on removal, including
  chunk unload. There is no static entity/world cache.
  Stopping entity tracking snapshots native pose/severing data before freeing
  the native body, because entity serialization can follow the tracking callback.
- A twelve-corpse native stress test checks stability and prints solver timing;
  this excludes Forge entity ticking, collision-pair work, networking and rendering.
  Wall-clock timings vary with concurrent system load and are not a controlled
  server benchmark. Large numbers of ropes still require in-game profiling
  against the 50 ms server tick budget.

Client rendering and multiplayer appearance still need in-game visual testing.

Before marking a contribution ready for merge, check in a client: first/third
person rope ends, vertical hanging, two clients viewing the same moving corpse,
disconnect/reconnect, a full world exit/reopen, and frame/tick performance while
dragging several corpses. The automated chunk reload test is not a complete
application restart or a two-client networking test.
