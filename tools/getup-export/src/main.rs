//! getup-export <GTA IV folder> <out file>
//! Writes GTA IV's get-up clips (get_up.wad / get_up_back.wad, "get_up_fast") as world bone frames
//! per frame, read from the player's own PC game the way delirium-room's getup.rs reads them.
use bevy_math::{Quat, Vec3};
use delirium_data::{anim, archive_key::ArchiveKey, img, model, resource, rpf, skeleton};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::Path;

fn main() {
    if let Err(e) = run() {
        eprintln!("getup-export: {e}");
        std::process::exit(1);
    }
}

fn run() -> Result<(), String> {
    let args: Vec<String> = std::env::args().collect();
    if args.len() < 3 {
        return Err("usage: getup-export <GTA IV folder> <out file>".into());
    }
    let dir = Path::new(&args[1]);
    let exe = dir.join("GTAIV.exe");
    // the numbers (block sizes, ...) come from the player's own GTAIV.exe
    let program = delirium_data::xex::program(&exe)?;
    if !delirium_data::kv::unlock(&program) {
        return Err("this GTAIV.exe isn't a version delirium reads (Steam 1.2.0.59 or 1.0.8.0)".into());
    }
    delirium_data::LE.store(true, std::sync::atomic::Ordering::Relaxed);
    let key = {
        let exe_bytes = std::fs::read(&exe).map_err(|e| format!("GTAIV.exe: {e}"))?;
        let mut head = vec![0; 0x810];
        std::fs::File::open(dir.join("pc/models/cdimages/playerped.rpf")).and_then(|mut f| f.read_exact(&mut head))
            .map_err(|e| format!("playerped.rpf: {e}"))?;
        let (_, k) = ArchiveKey::find_by_trial(&exe_bytes, &head).ok_or("no archive key in GTAIV.exe")?;
        ArchiveKey::from_bytes(&k)
    };
    // the player's skeleton
    let peds = std::fs::read(dir.join("pc/models/cdimages/playerped.rpf")).map_err(|e| format!("playerped.rpf: {e}"))?;
    let inner = rpf::read_toc(&peds, &key)?;
    let e = inner.iter().find(|e| e.path.eq_ignore_ascii_case("player.wft")).ok_or("player.wft not in playerped.rpf")?;
    let frag = resource::parse(&rpf::read(&peds, e)?)?;
    let bones = skeleton::read(&frag, model::fragment_root(&frag)?)?;
    // the animations
    let (table, mut f) = img_open(&dir.join("pc/anim/anim.img"), &key)?;
    let mut out = String::new();
    out.push_str(&format!("bones {}\n", bones.len()));
    for b in &bones {
        out.push_str(&format!("{} {}\n", b.name, b.parent.map_or(-1, |p| p as i64)));
    }
    for (dict, name, tag) in [("get_up.wad", "get_up_fast", "front"), ("get_up_back.wad", "get_up_fast", "back")] {
        let dictionary = anim::read_dictionary(&img_read(&table, &mut f, dict)?)?;
        let a = dictionary.into_iter().find(|a| a.name.eq_ignore_ascii_case(name)).ok_or(format!("no {name} in {dict}"))?;
        let map: Vec<Option<usize>> = a.tracks.iter().map(|t| bones.iter().position(|b| b.id == t.bone).filter(|&b| b != 0)).collect();
        let mut bind: Vec<(Vec3, Quat)> = bones.iter().map(|b| (Vec3::from(b.translation), Quat::from_array(b.rotation).normalize())).collect();
        bind[0] = (Vec3::ZERO, Quat::IDENTITY);
        let n = a.frames.max(2);
        out.push_str(&format!("clip {} {} {}\n", tag, a.duration, n));
        for k in 0..n {
            let phase = k as f32 / (n - 1) as f32;
            let mut pose = delirium::ragdoll::sample(&bind, &a, &map, phase);
            pose[0] = delirium::ragdoll::root(&a, phase);
            // world frames (root at the origin)
            let mut world: Vec<(Vec3, Quat)> = Vec::with_capacity(pose.len());
            for (i, &(t, r)) in pose.iter().enumerate() {
                let (pt, pr) = bones[i].parent.map_or((Vec3::ZERO, Quat::IDENTITY), |p| world[p]);
                world.push((pt + pr * t, pr * r));
            }
            let line: Vec<String> = world.iter().map(|(t, r)| format!("{:.5} {:.5} {:.5} {:.6} {:.6} {:.6} {:.6}", t.x, t.y, t.z, r.x, r.y, r.z, r.w)).collect();
            out.push_str(&line.join(" "));
            out.push('\n');
        }
    }
    std::fs::File::create(&args[2]).and_then(|mut f| f.write_all(out.as_bytes())).map_err(|e| format!("{}: {e}", args[2]))?;
    println!("wrote {} ({} bones)", args[2], bones.len());
    Ok(())
}

fn img_open(path: &Path, key: &ArchiveKey) -> Result<(Vec<img::Entry>, std::fs::File), String> {
    let mut f = std::fs::File::open(path).map_err(|e| format!("{}: {e}", path.display()))?;
    let mut head = vec![];
    (&mut f).take(delirium_data::kv!(1 int) << delirium_data::kv!(128 int)).read_to_end(&mut head).map_err(|e| e.to_string())?;
    Ok((img::read_table(&head, Some(key))?, f))
}

fn img_read(table: &[img::Entry], f: &mut std::fs::File, name: &str) -> Result<resource::Resource, String> {
    let e = table.iter().find(|e| e.name.eq_ignore_ascii_case(name)).ok_or(format!("{name} not found"))?;
    let mut raw = vec![];
    f.seek(SeekFrom::Start(e.offset)).map_err(|e| e.to_string())?;
    f.take(e.used_blocks as u64 * delirium_data::kv!(728 int)).read_to_end(&mut raw).map_err(|e| e.to_string())?;
    resource::parse(&raw)
}
