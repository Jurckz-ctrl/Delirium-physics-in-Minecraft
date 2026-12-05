//! Host-owned item bodies, using the Rapier solver used by delirium-room's props.
use rapier3d::{math::{Pose, Rotation, Vector}, prelude::*};
use std::collections::HashMap;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::slice;

const STEP: f32 = 1.0 / 80.0;
const WAKE_MARGIN: f32 = 0.08;
const MAX_MOVER_SPEED: f32 = 24.0;
const GROUP_TERRAIN: Group = Group::GROUP_1;
const GROUP_ITEMS: Group = Group::GROUP_2;
const GROUP_MOVERS: Group = Group::GROUP_3;

#[derive(Copy, Clone)]
struct Bounds {
    mins: Vector,
    maxs: Vector,
}

impl Bounds {
    fn from_aabb(aabb: Aabb, pad: f32) -> Self {
        let margin = Vector::new(pad, pad, pad);
        Self { mins: aabb.mins - margin, maxs: aabb.maxs + margin }
    }

    fn intersects(self, other: Self) -> bool {
        self.mins.x <= other.maxs.x && self.maxs.x >= other.mins.x
            && self.mins.y <= other.maxs.y && self.maxs.y >= other.mins.y
            && self.mins.z <= other.maxs.z && self.maxs.z >= other.mins.z
    }
}

pub struct ItemWorld {
    engine: PhysicsWorld,
    items: HashMap<i32, (RigidBodyHandle, ColliderHandle)>,
    terrain: HashMap<i64, Vec<ColliderHandle>>,
    movers: Vec<(RigidBodyHandle, ColliderHandle, Vector)>,
}

fn vector(values: &[f32]) -> Vector {
    Vector::new(values[0], values[1], values[2])
}

#[unsafe(no_mangle)]
pub extern "C" fn nm_item_world_version() -> i32 { 3 }

#[unsafe(no_mangle)]
pub extern "C" fn nm_item_world_create() -> *mut ItemWorld {
    catch_unwind(AssertUnwindSafe(|| {
        let mut engine = PhysicsWorld::new();
        engine.gravity = Vector::new(0.0, -9.81, 0.0);
        engine.integration_parameters.dt = STEP;
        engine.integration_parameters.max_ccd_substeps = 4;
        engine.integration_parameters.length_unit = 0.2;
        engine.integration_parameters.num_solver_iterations = 8;
        Box::into_raw(Box::new(ItemWorld {
            engine,
            items: HashMap::new(),
            terrain: HashMap::new(),
            movers: Vec::new(),
        }))
    })).unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_destroy(world: *mut ItemWorld) {
    if !world.is_null() {
        let _ = catch_unwind(AssertUnwindSafe(|| drop(unsafe { Box::from_raw(world) })));
    }
}

impl ItemWorld {
    fn remove_item(&mut self, id: i32) {
        if let Some((handle, _)) = self.items.remove(&id) {
            self.engine.remove_body_with_colliders(handle, true);
        }
    }

    fn wake_overlapping(&mut self, regions: &[Bounds]) {
        if regions.is_empty() { return; }
        let mut wake = Vec::new();
        for &(body_handle, collider_handle) in self.items.values() {
            let (Some(body), Some(collider)) = (self.engine.bodies.get(body_handle), self.engine.colliders.get(collider_handle)) else {
                continue;
            };
            if !body.is_sleeping() { continue; }
            let item_bounds = Bounds::from_aabb(collider.shape().compute_aabb(body.position()), 0.0);
            if regions.iter().any(|region| region.intersects(item_bounds)) {
                wake.push(body_handle);
            }
        }
        for handle in wake {
            self.engine.wake_up(handle, true);
        }
    }
}

// State: position, quaternion, linear velocity, angular velocity. Parts:
// center, outer half extents, corner radius (negative means a Y capsule).
#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_add(
    world: *mut ItemWorld, id: i32, state: *const f32, parts: *const f32, count: i32,
    mass: f32, restitution: f32,
) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(world) = (unsafe { world.as_mut() }) else { return -1; };
        if state.is_null() || parts.is_null() || !(1..=16).contains(&count) { return -1; }
        let state = unsafe { slice::from_raw_parts(state, 13) };
        let parts = unsafe { slice::from_raw_parts(parts, count as usize * 7) };
        if !state.iter().chain(parts).all(|v| v.is_finite()) || !mass.is_finite() || !restitution.is_finite() { return -1; }
        let orientation = Rotation::from_xyzw(state[3], state[4], state[5], state[6]);
        if orientation.length_squared() < 0.5 { return -1; }
        let mut shapes = Vec::with_capacity(count as usize);
        for part in parts.chunks_exact(7) {
            let half = vector(&part[3..6]);
            if half.min_element() <= 0.0 { return -1; }
            let shape = if part[6] < 0.0 {
                let radius = half.x.min(half.z).min(half.y);
                SharedShape::capsule_y(half.y - radius, radius)
            } else {
                let radius = part[6].min(half.min_element() * 0.8);
                SharedShape::round_cuboid(half.x - radius, half.y - radius, half.z - radius, radius)
            };
            shapes.push((Pose::from_translation(vector(part)), shape));
        }
        world.remove_item(id);
        let mut body = RigidBodyBuilder::dynamic()
            .pose(Pose::from_parts(vector(state), orientation.normalize()))
            .linvel(vector(&state[7..10])).angvel(vector(&state[10..13]))
            .linear_damping(0.10).angular_damping(0.24).ccd_enabled(true)
            .build();
        let activation = body.activation_mut();
        activation.normalized_linear_threshold = 0.25;
        activation.angular_threshold = 0.30;
        activation.time_until_sleep = 0.40;
        let shape = ColliderBuilder::compound(shapes).mass(mass.clamp(0.03, 80.0))
            .collision_groups(InteractionGroups::new(GROUP_ITEMS, Group::ALL, InteractionTestMode::And))
            .friction(0.62).friction_combine_rule(CoefficientCombineRule::Min)
            .restitution(restitution.clamp(0.0, 0.45))
            .restitution_combine_rule(CoefficientCombineRule::Max);
        world.items.insert(id, world.engine.insert(body, shape));
        0
    })).unwrap_or(-1)
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_set_mover_collision(
    world: *mut ItemWorld, id: i32, enabled: i32,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        let Some(world) = (unsafe { world.as_mut() }) else { return; };
        let Some(&(_, collider_handle)) = world.items.get(&id) else { return; };
        let Some(collider) = world.engine.colliders.get_mut(collider_handle) else { return; };
        let filter = if enabled != 0 { Group::ALL } else { GROUP_TERRAIN | GROUP_ITEMS };
        let groups = InteractionGroups::new(GROUP_ITEMS, filter, InteractionTestMode::And);
        if collider.collision_groups() != groups {
            collider.set_collision_groups(groups);
        }
    }));
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_remove(world: *mut ItemWorld, id: i32) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if let Some(world) = unsafe { world.as_mut() } {
            world.remove_item(id);
        }
    }));
}

// Terrain is updated by block. Unchanged blocks keep their contact cache.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_block(
    world: *mut ItemWorld, key: i64, boxes: *const f32, count: i32, friction: f32, restitution: f32,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        let Some(world) = (unsafe { world.as_mut() }) else { return; };
        let mut dirty = Vec::new();
        if let Some(colliders) = world.terrain.remove(&key) {
            for collider_handle in colliders {
                if let Some(collider) = world.engine.colliders.get(collider_handle) {
                    dirty.push(Bounds::from_aabb(collider.shape().compute_aabb(collider.position()), WAKE_MARGIN));
                }
                world.engine.remove_collider(collider_handle);
            }
        }
        if count > 0 && !boxes.is_null() && friction.is_finite() && restitution.is_finite() {
            let boxes = unsafe { slice::from_raw_parts(boxes, count as usize * 6) };
            if boxes.iter().all(|v| v.is_finite()) {
                let friction = friction.clamp(0.0, 2.0);
                let restitution = restitution.clamp(0.0, 1.0);
                let colliders: Vec<_> = boxes.chunks_exact(6).filter_map(|b| {
                    let half = vector(&b[3..6]);
                    if half.min_element() <= 0.0 { return None; }
                    let pos = vector(b);
                    let collider = ColliderBuilder::cuboid(half.x, half.y, half.z)
                        .collision_groups(InteractionGroups::new(GROUP_TERRAIN, Group::ALL, InteractionTestMode::And))
                        .translation(pos).friction(friction).restitution(restitution);
                    let handle = world.engine.insert_collider(collider, None);
                    dirty.push(Bounds::from_aabb(Aabb::from_half_extents(pos, half), WAKE_MARGIN));
                    Some(handle)
                }).collect();
                if !colliders.is_empty() {
                    world.terrain.insert(key, colliders);
                }
            }
        }
        world.wake_overlapping(&dirty);
    }));
}

// Moving boxes (e.g. players): 13 floats each [cx, cy, cz, qx, qy, qz, qw, hx, hy, hz, vx, vy, vz].
#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_set_movers(
    world: *mut ItemWorld, boxes: *const f32, count: i32,
) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(world) = (unsafe { world.as_mut() }) else { return -1; };
        if count < 0 || count > 64 { return -1; }
        let count = count as usize;
        let data = if count == 0 {
            &[][..]
        } else {
            if boxes.is_null() { return -1; }
            let slice = unsafe { slice::from_raw_parts(boxes, count * 13) };
            if !slice.iter().all(|v| v.is_finite()) { return -1; }
            slice
        };
        let mut active = 0usize;
        for b in data.chunks_exact(13) {
            let half = vector(&b[7..10]);
            if half.min_element() <= 0.0 { continue; }
            let rot = Rotation::from_xyzw(b[3], b[4], b[5], b[6]);
            if rot.length_squared() < 0.5 { continue; }
            let pose = Pose::from_parts(vector(&b[0..3]), rot.normalize());
            let mut vel = vector(&b[10..13]);
            let speed = vel.length();
            if speed > MAX_MOVER_SPEED {
                vel *= MAX_MOVER_SPEED / speed;
            }
            if active < world.movers.len() {
                let (body_h, col_h, old_half) = world.movers[active];
                let resized = (old_half - half).abs().max_element() > 1e-3;
                if resized {
                    world.engine.remove_body_with_colliders(body_h, true);
                    let body = RigidBodyBuilder::kinematic_velocity_based().pose(pose).linvel(vel);
                    let col = ColliderBuilder::cuboid(half.x, half.y, half.z)
                        .collision_groups(InteractionGroups::new(GROUP_MOVERS, GROUP_ITEMS, InteractionTestMode::And))
                        .friction(0.4).restitution(0.05);
                    let (nb, nc) = world.engine.insert(body, col);
                    world.movers[active] = (nb, nc, half);
                } else {
                    if let Some(body) = world.engine.bodies.get_mut(body_h) {
                        body.set_position(pose, true);
                        body.set_linvel(vel, true);
                    }
                    let _ = col_h;
                }
            } else {
                let body = RigidBodyBuilder::kinematic_velocity_based().pose(pose).linvel(vel);
                let col = ColliderBuilder::cuboid(half.x, half.y, half.z)
                    .collision_groups(InteractionGroups::new(GROUP_MOVERS, GROUP_ITEMS, InteractionTestMode::And))
                    .friction(0.4).restitution(0.05);
                let (nb, nc) = world.engine.insert(body, col);
                world.movers.push((nb, nc, half));
            }
            active += 1;
        }
        while world.movers.len() > active {
            if let Some((body_h, _, _)) = world.movers.pop() {
                world.engine.remove_body_with_colliders(body_h, true);
            }
        }
        0
    })).unwrap_or(-1)
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_input(
    world: *mut ItemWorld, id: i32, vx: f32, vy: f32, vz: f32, buoyancy: f32, drag: f32,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        let Some(world) = (unsafe { world.as_mut() }) else { return; };
        if !vx.is_finite() || !vy.is_finite() || !vz.is_finite() || !buoyancy.is_finite() || !drag.is_finite() { return; }
        let Some(&(handle, _)) = world.items.get(&id) else { return; };
        let Some(body) = world.engine.bodies.get_mut(handle) else { return; };
        let delta = Vector::new(vx, vy, vz);
        let wake_vel = delta.length_squared() > 1e-6;
        if wake_vel {
            body.set_linvel(body.linvel() + delta, true);
        }
        let gravity = (1.0 - buoyancy).clamp(-2.0, 2.0);
        if (body.gravity_scale() - gravity).abs() > 1e-4 {
            body.set_gravity_scale(gravity, true);
        }
        let drag = drag.clamp(0.0, 20.0);
        body.set_linear_damping(0.10 + drag);
        body.set_angular_damping(0.24 + drag);
    }));
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_step(world: *mut ItemWorld) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if let Some(world) = unsafe { world.as_mut() } {
            for _ in 0..4 { world.engine.step(); }
        }
    }));
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_read(world: *const ItemWorld, id: i32, out: *mut f32) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(world) = (unsafe { world.as_ref() }) else { return -1; };
        if out.is_null() { return -1; }
        let Some(&(handle, collider)) = world.items.get(&id) else { return -1; };
        let (Some(body), Some(collider)) = (world.engine.bodies.get(handle), world.engine.colliders.get(collider)) else {
            return -1;
        };
        let bounds = collider.shape().compute_aabb(body.position());
        let out = unsafe { slice::from_raw_parts_mut(out, 20) };
        out[..3].copy_from_slice(&body.translation().to_array());
        out[3..7].copy_from_slice(&body.rotation().to_array());
        out[7..10].copy_from_slice(&body.linvel().to_array());
        out[10..13].copy_from_slice(&body.angvel().to_array());
        out[13] = if body.is_sleeping() { 1.0 } else { 0.0 };
        out[14..17].copy_from_slice(&bounds.mins.to_array());
        out[17..20].copy_from_slice(&bounds.maxs.to_array());
        0
    })).unwrap_or(-1)
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_item_world_ray(world: *const ItemWorld, id: i32, ray: *const f32) -> f32 {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(world) = (unsafe { world.as_ref() }) else { return f32::INFINITY; };
        if ray.is_null() { return f32::INFINITY; }
        let Some(&(handle, collider)) = world.items.get(&id) else { return f32::INFINITY; };
        let (Some(body), Some(collider)) = (world.engine.bodies.get(handle), world.engine.colliders.get(collider)) else {
            return f32::INFINITY;
        };
        let ray = unsafe { slice::from_raw_parts(ray, 6) };
        if !ray.iter().all(|v| v.is_finite()) { return f32::INFINITY; }
        let dir = vector(&ray[3..]);
        if dir.length_squared() < 1e-12 { return f32::INFINITY; }
        let ray = Ray::new(vector(ray), dir);
        collider.shape().cast_ray(body.position(), &ray, 1.0, true).unwrap_or(f32::INFINITY)
    })).unwrap_or(f32::INFINITY)
}
