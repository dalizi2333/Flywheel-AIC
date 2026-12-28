# GPU pose computation

`dev.engine_room.flywheel.backend.pose.GpuPose` is an experimental render-thread GL backend for bone hierarchies, optional visual springs and a std140 draw palette. It owns no model formats, entity tracking, animation graph, networking or collision system. The caller owns those decisions. Call `supported()` with a current GL context and retain a fallback for missing features or shader compilation failure. The implementation accepts OpenGL 4.3 and the corresponding 3.3 ARB capability set. It does not change the host context.

## Storage palettes

The desktop renderer and the 26.1.2 YSM adapter default to SSBO when vertex storage is supported. Select UBO with `-Daic.palette=ubo` on desktop or `-Dysm.gpu.palette=ubo` in game. Both accept `ssbo` and `auto`. The desktop explicit storage mode requires vertex storage support. The game falls back to UBO on unsupported drivers or SSBO program initialization failure. The UBO path rejects more than 128 bones. Use the same mode for an actor and its attachments. Desktop hosts rebind SSBO slot 5 after draws.

`GpuPose.storage(skeleton, scaled)` allocates 128 bytes per bone. Vertex shaders read the same buffer as a read-only unsized std140 array. Batched storage uses `GpuPose.storage(skeleton, instances, scaled)`. Index the complete buffer by `slot * boneCount + bone`. The old constructors and `scaled(skeleton, instances)` retain fixed 16 KiB slices for uniform draws. Never bind a compact buffer to a fixed-size uniform block.

Each actor uses one workgroup of 128 lanes. Up to 128 bones use shared memory. For larger skeletons the upload step builds depth ranges and a stable list of bone indices. Each lane visits multiple bones in a level and reads parent transforms from the SSBO after a workgroup barrier. No per-level CPU dispatch or GPU readback is required. The vertex format uses 16 bits for the bone index. 65,536 slots is an encoding limit. Check the device storage block limit, total memory, depth and frame cost before choosing batch sizes.

The desktop benchmark uses both paths in one GL context.

```powershell
.\gradlew.bat -p standalone :preview:paletteBench "-Pmodel=../../../YSMSkins/marigold"
```

The benchmark compares RGBA pixels at four times, then alternates path order over 32 pairs of 64-frame blocks. Results are median and 95th percentile of block means in microseconds per frame. The animated loop includes local sampling, submission, GPU pose computation and rendering. GL elapsed time can include idle gaps between submissions. The draw-only loop reuses the last pose. Both include the framebuffer clear. The 16-actor case uses individual submissions sharing one mesh.

## Batched actor draws

Use `ActorMesh.drawPalette(buffer, slot, scaled, viewProjection)` to draw a slot from a live solver with the same skeleton, palette type and visibility mode. The caller owns the solver and ensures the slot exists. A single solve uses slot zero. Uniform draws bind a 16 KiB range. Storage draws bind the entire buffer and select a slot in the vertex shader. Each call still draws one actor.

Run `.\gradlew.bat -p standalone :preview:batchBench "-Pmodel=../../../YSMSkins/marigold"` for the [paired crowd benchmark](pose-batch-ab.md). Both sides share the mesh and submit one draw per actor. Only the pose path changes from independent dispatches to one dispatch with multiple workgroups. Compare timings within the same palette mode.

## Ownership and layout

Create one solver for a parent-first skeleton. Supply direct native-order buffers at their desired positions with exactly the required bytes remaining. The default local record describes a rigid transform. Use finite inputs and model-space blocks, radians and seconds.

| Buffer | Bytes per record | Fields by byte offset |
| --- | ---: | --- |
| Skeleton | 48 | 0 pivot XYZ, 12 parent i32 (root −1), 16 rest tip offset XYZ, 28 cone half-angle (0–1.4), 32 stiffness, 36 drag, 40 downward acceleration, 44 depth i32 (root 0) |
| Local pose | 48 | 0 rotation XYZ (ZYX order), 16 translation XYZ, 32 four application-defined 32-bit words |
| Scaled local pose | 64 | Same first 48 bytes, then 48 scale XYZ, 60 hide-descendants flag (float 0 or 1) |
| Batch step | 32 | 0 displacement XYZ in model axes, 12 elapsed seconds, 16 reset i32 (0/1), 20–31 padding |
| Draw palette | 128 | 0 model matrix, 64 three padded normal columns, 112 four application words |

Use `GpuPose.storage(skeleton, instances, true)` or the uniform-compatible `GpuPose.scaled(skeleton, instances)` for the 64-byte local records. On desktop, `ActorMesh.instantiate(true)` enables scaled locals and geometry visibility for the actor and attachments. The third application word at offset 40 represents visibility (0 hidden, 1 visible). Hiding the geometry alone keeps its descendants active. Hiding the descendants alone keeps the current bone active. Hiding both, a zero scale or an invalid basis suppresses a subtree, clears its spring history and outputs identity transforms with visibility 0. Nonuniform and negative scales use inverse-transpose normals. Link lengths follow the transformed tip offset. The 48-byte path preserves all four application words.

A zero tip offset or cone disables a spring. The shader keeps tip position, velocity and previous anchor on the GPU. It advances a damped spring with a semi-implicit solve for velocity and projects the tip onto its length and cone constraints. It uses at most eight substeps and caps elapsed time at 1/15 s. A zero step freezes history. A reset initializes from the new rest pose.

For a single instance call `solve(locals, seconds, dx, dy, dz, reset)`. The overload with `yawRadians` before `reset` rotates the previous anchor, tip and velocity about +Y into the new actor space before subtracting displacement. A positive quarter-turn maps +X to −Z. Use the change of coordinate frame, in radians. A paused step ignores rotation and translation. Batch steps currently carry translation only.

For 2–128 instances of the same skeleton use `GpuPose.storage(skeleton, instances, scaled)` or `new GpuPose(skeleton, instances)` and `solveBatch(locals, steps)`. Concatenate the local records in actor order and supply one step per actor. Keep slot assignments stable and reset a slot when reassigning it or teleporting. One work group processes each actor. Every lane reaches the barrier between parent levels.

The returned GL buffer is borrowed until the next solve or close. For the uniform path, consume only the first bone-count records of each 16 KiB slice. Bind with `glBindBufferRange(GL_UNIFORM_BUFFER, binding, palette, (long) slot * GpuPose.PALETTE_BYTES, GpuPose.PALETTE_BYTES)` and a matching std140 block. Restore the caller's UBO state afterwards. The solver restores the previous program and SSBO bindings and issues the memory barriers needed by subsequent uniform reads and simulation steps. Solve once, reuse across draw passes, then close the solver on the same render context when retiring the model.

## Reproduction

Run `.\gradlew.bat -p standalone :preview:widePoseCheck` for the synthetic 21/128/129/573/1157-bone suite. The separate [local legacy check](../standalone/legacy-probe/README.md) uses a user-supplied model.

On Windows x64 with JDK 25 and the cached NeoForge development artifacts, run the following commands from the repository root.

```powershell
./neoforge/src/verification/pose/run.ps1 -Context 33
./neoforge/src/verification/pose/run.ps1 -Context 43
./neoforge/src/verification/pose/run.ps1 -Context 33 -Benchmark
```

The script selects two GPU preferences. Check the printed renderer names on hybrid systems. The correctness probe uses a second shader to consume the actual std140 UBO, compares rigid and scaled transforms to JOML, checks packed attributes and hidden subtrees and exercises spring constraints, yaw, independent resets, pause, disposal and binding restoration. Readback is confined to the probe.

The benchmark starts with prepacked rotations and translations. It measures wall time for JOML composition and one upload versus a compute dispatch including local uploads, then binds each result. Both sides use one upload of the pose array per group, with a separate small step upload for GPU batches. The CPU group uses compact aligned slices. No vertex draws, physics springs, animation sampling or frame capture are timed. After four warmup pairs the benchmark reports the median of nine alternating pairs with queue drains at batch boundaries. Interpret the timings as throughput per pose under these conditions.
