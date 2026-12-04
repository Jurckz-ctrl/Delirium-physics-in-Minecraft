//! Locally export the PC data needed by Active Ragdoll. Uses the same Homer build
//! and idle pose as delirium-room's getup.rs, without loading the playroom.
use delirium::nmrs::{self, HOMER};
use delirium::prelude::*;
use delirium::ragdoll::{self, Build, Rig};
use delirium_data::{anim, archive_key::ArchiveKey, img, kv, model, resource, rpf, skeleton};
use std::fs::{self, File};
use std::io::{Read, Seek, SeekFrom};
use std::path::Path;
use std::sync::atomic::Ordering;

/// Called before simulation in a separate SDK instance because export loads the game's global data.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn nm_export_gta_files(game: *const std::ffi::c_char, out: *const std::ffi::c_char) -> i32 {
    let (Some(game), Some(out)) = (unsafe { super::text(game) }, unsafe { super::text(out) }) else {
        return super::fail(super::NM_E_ARG, "Expected UTF-8 GTA IV and export directory paths");
    };
    match std::panic::catch_unwind(|| export(Path::new(game), Path::new(out))) {
        Ok(Ok(())) => 0,
        Ok(Err(error)) => super::fail(super::NM_E_IO, error),
        Err(_) => super::fail(super::NM_E_PARSE, "Could not parse this GTA IV installation"),
    }
}

fn export(game: &Path, out: &Path) -> Result<(), String> {
    let exe = game.join("GTAIV.exe");
    if !kv::unlock(&delirium_data::xex::program(&exe)?) {
        return Err("Unsupported GTAIV.exe. Use Steam 1.2.0.59 or GTA IV 1.0.8.0.".into());
    }
    delirium_data::LE.store(true, Ordering::Relaxed);
    let pc = game.join("pc");
    let peds = fs::read(pc.join("models/cdimages/playerped.rpf"))
        .map_err(|e| format!("playerped.rpf: {e}"))?;
    let header = peds.get(..0x810).ok_or("playerped.rpf is truncated")?;
    let bytes = fs::read(exe).map_err(|e| format!("GTAIV.exe: {e}"))?;
    let (_, key) = ArchiveKey::find_by_trial(&bytes, header)
        .ok_or("Could not read the archives from this GTA IV installation")?;
    let key = ArchiveKey::from_bytes(&key);
    let character = read_game_file(game, "pc/data/naturalmotion/fred.art", &key)?;
    let tasks = read_game_file(game, "common/data/taskparams.txt", &key)?;
    nmrs::load(HOMER, &character);

    let frag = read_img(&pc.join("models/cdimages/componentpeds.img"), "m_y_pmanhat_01.wft", &key)?;
    let bones = skeleton::read(&frag, model::fragment_root(&frag)?)?;
    let parts = delirium_data::ragdoll::read(&frag)?;
    let parents: Vec<_> = bones.iter().map(|b| b.parent).collect();
    let bind = bone_bind(&bones);
    let create_build = |links| {
        Rig::linked(&parts, &parents, &bind, &bones, HOMER, links)
            .map(|rig| rig.build)
            .ok_or("Could not build the GTA IV character")
    };
    let mut build = create_build(Vec::new())?;

    let inner = rpf::read_toc(&peds, &key)?;
    let player = inner.iter().find(|e| e.path.eq_ignore_ascii_case("player.wft"))
        .ok_or("player.wft not found in playerped.rpf")?;
    let player = resource::parse(&rpf::read(&peds, player)?)?;
    let bones = skeleton::read(&player, model::fragment_root(&player)?)?;
    let idle = read_img(&pc.join("anim/anim.img"), "move_player.wad", &key)?;
    let idle = anim::read_dictionary(&idle)?.into_iter()
        .find(|a| a.name.eq_ignore_ascii_case("idle")).ok_or("Idle animation not found")?;
    let map: Vec<_> = idle.tracks.iter()
        .map(|t| bones.iter().position(|b| b.id == t.bone).filter(|&b| b != 0)).collect();
    let mut bind = bone_bind(&bones);
    bind[0] = (Vec3::ZERO, Quat::IDENTITY);
    let mut pose = ragdoll::sample(&bind, &idle, &map, 0.0);
    pose[0] = ragdoll::root(&idle, 0.0);
    let parents: Vec<_> = bones.iter().map(|b| b.parent).collect();
    let body = Transform::from_rotation(Quat::from_rotation_z(-std::f32::consts::FRAC_PI_2));
    let world = ragdoll::pose_frames(&parents, &pose, body);
    let frames = |build: &Build| -> Result<Vec<Transform>, String> {
        build.parts.iter().map(|part| {
            let i = bones.iter().position(|b| b.name == part.name)
                .ok_or_else(|| format!("Missing bone {}", part.name))?;
            let (at, rot) = world[i];
            Ok(Transform::from_translation(at + rot * part.offset.translation)
                .with_rotation(rot * part.offset.rotation))
        }).collect()
    };
    let mut standing = frames(&build)?;
    if build.links.is_empty() {
        let rotations: Vec<_> = standing.iter().map(|f| f.rotation).collect();
        if let Some(links) = nmrs::derive_links(&build, &rotations) {
            build = create_build(links)?;
            standing = frames(&build)?;
        }
    }
    for (part, frame) in build.parts.iter_mut().zip(&standing) {
        part.bind = frame.rotation;
    }
    nmrs::asset_layout(&mut build, &mut standing);

    let numbers = kv::save().ok_or("Could not save the GTA IV numbers")?;
    fs::create_dir_all(out).map_err(|e| e.to_string())?;
    for (name, bytes) in [
        ("character.xrt", character),
        ("taskparams.txt", tasks),
        ("build.txt", build.dump(&standing).into_bytes()),
        ("numbers.kv", numbers),
    ] {
        fs::write(out.join(name), bytes).map_err(|e| format!("{name}: {e}"))?;
    }
    Ok(())
}

fn bone_bind(bones: &[skeleton::Bone]) -> Vec<(Vec3, Quat)> {
    bones.iter().map(|b| (Vec3::from(b.translation), Quat::from_array(b.rotation).normalize())).collect()
}

fn read_game_file(game: &Path, name: &str, key: &ArchiveKey) -> Result<Vec<u8>, String> {
    if let Ok(bytes) = fs::read(game.join(name)) {
        return Ok(bytes);
    }
    // Same PC fallback as delirium-room for files stored inside game.rpf.
    let file = name.rsplit('/').next().unwrap_or(name);
    let archive = fs::read(game.join("pc/data/game.rpf")).map_err(|e| format!("{name}: {e}"))?;
    let toc = rpf::read_toc(&archive, key)?;
    let entry = toc.iter().find(|e| e.path.rsplit('/').next().is_some_and(|n| n.eq_ignore_ascii_case(file)))
        .ok_or_else(|| format!("{name} not found"))?;
    let mut bytes = rpf::read(&archive, entry)?;
    let blocks = bytes.len() / 16 * 16;
    key.decrypt(&mut bytes[..blocks]);
    while bytes.last() == Some(&0) {
        bytes.pop();
    }
    Ok(bytes)
}

fn read_img(path: &Path, name: &str, key: &ArchiveKey) -> Result<resource::Resource, String> {
    let mut file = File::open(path).map_err(|e| format!("{}: {e}", path.display()))?;
    let mut header = Vec::new();
    (&mut file).take(kv!(1 int) << kv!(128 int)).read_to_end(&mut header).map_err(|e| e.to_string())?;
    let entries = img::read_table(&header, Some(key))?;
    let entry = entries.iter().find(|e| e.name.eq_ignore_ascii_case(name))
        .ok_or_else(|| format!("{name} not found in {}", path.display()))?;
    file.seek(SeekFrom::Start(entry.offset)).map_err(|e| e.to_string())?;
    let mut bytes = Vec::new();
    file.take(entry.used_blocks as u64 * kv!(728 int)).read_to_end(&mut bytes).map_err(|e| e.to_string())?;
    resource::parse(&bytes)
}
