# Detached-part impulse routing

Apply detached-contact-routing.patch to SpringBridgee/delirium-physics commit 23aea85bc761c11b6d3798725ef42364e31ffeb4. Rebuild delirium-sdk in release mode. The Java change alone cannot fix the existing native write/impulse routing: reads already use cuts, writes still target the attached articulation.

The patch routes set_part_state and apply_impulse to the cut articulation's local index and returns before attached-body look/partial-hit reactions. No proprietary data or binaries are included.

Verification: the integrated focused suite (13 dismemberment, snapshot and animation tests) passes with the patched release library. The new adult/baby off-center head test compares pelvis linear/angular velocity against an unhit control after a physics step. The installed older library fails the detached momentum assertion.

Do not replace the shipping library solely on this result: SDK 0.9.3 at this commit fails four ranged/fast movement cases both with and without this patch. The baseline SDK compatibility regression must be resolved separately before shipping. Draft retained.
