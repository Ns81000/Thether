// Runs in the non-elevated, authenticated console helper, never as LocalSystem.
use super::*;
use base64::prelude::*;
use sha2::{Digest, Sha256};
use std::{
    io::{Read, Seek, SeekFrom, Write},
    os::windows::{
        fs::{MetadataExt, OpenOptionsExt},
        io::AsRawHandle,
    },
    path::Path,
};
const BLOCK: usize = 42000;
fn valid(name: &str) -> bool {
    let stem = name
        .split('.')
        .next()
        .unwrap_or("")
        .trim_end()
        .to_uppercase();
    !name.is_empty()
        && name.len() <= 240
        && !name.starts_with('.')
        && !name.ends_with([' ', '.'])
        && !name.contains(['/', '\\', ':', '?', '*', '|', '"', '<', '>'])
        && !name
            .chars()
            .any(|c| c.is_control() || matches!(c,'\u{202a}'..='\u{202e}'|'\u{2066}'..='\u{2069}'))
        && !matches!(
            stem.as_str(),
            "CON" | "NUL" | "PRN" | "AUX" | "CONIN$" | "CONOUT$"
        )
        && !(stem.chars().count() == 4 && (stem.starts_with("COM") || stem.starts_with("LPT")))
}
fn exposed(name: &str) -> bool {
    valid(name)
        && !matches!(
            name.to_lowercase().as_str(),
            "appdata"
                | "programdata"
                | "windows"
                | "program files"
                | "program files (x86)"
                | "system volume information"
                | "$recycle.bin"
                | "recovery"
                | "startup"
                | "tether.exe"
                | "desktop.ini"
                | "ntuser.dat"
                | "id_rsa"
                | "id_ed25519"
        )
        && !matches!(
            name.rsplit('.')
                .next()
                .unwrap_or("")
                .to_lowercase()
                .as_str(),
            "pem" | "pfx" | "key" | "p12" | "kdbx" | "jks" | "keystore" | "lnk" | "url" | "rdp"
        )
}
fn allowed(p: &Path) -> bool {
    p.symlink_metadata().is_ok_and(|m| {
        m.file_attributes()
            & (FILE_ATTRIBUTE_REPARSE_POINT
                | FILE_ATTRIBUTE_SYSTEM
                | FILE_ATTRIBUTE_HIDDEN
                | FILE_ATTRIBUTE_OFFLINE)
            == 0
    })
}
pub fn root_ok(p: &Path) -> bool {
    let Some(s) = p.to_str() else { return false };
    let b = s.as_bytes();
    b.len() > 3
        && b[0].is_ascii_alphabetic()
        && &b[1..3] == b":\\"
        && unsafe { GetDriveTypeW(w(&s[..3]).as_ptr()) } == 3
        && p.is_dir()
        && p.ancestors().all(|dir| {
            dir.parent().is_none()
                || (allowed(dir)
                    && dir
                        .file_name()
                        .and_then(|n| n.to_str())
                        .is_some_and(exposed))
        })
}
pub fn volumes() -> Vec<(String, u32)> {
    let mut out = vec![];
    unsafe {
        let mask = GetLogicalDrives();
        for i in 0..26 {
            if mask & (1 << i) == 0 {
                continue;
            }
            let name = format!("{}:", (b'A' + i) as char);
            let p = w(&format!("{name}\\"));
            let mut serial = 0;
            if GetDriveTypeW(p.as_ptr()) == 3
                && GetVolumeInformationW(
                    p.as_ptr(),
                    null_mut(),
                    0,
                    &mut serial,
                    null_mut(),
                    null_mut(),
                    null_mut(),
                    0,
                ) != 0
            {
                out.push((name, serial))
            }
        }
    }
    out
}
fn shared(id: &Value) -> Result<Vec<(String, u32)>> {
    let approved: Vec<(String, u32)> = serde_json::from_value(id["volumes"].clone())?;
    if approved.is_empty() {
        return Ok(vec![]);
    }
    Ok(volumes()
        .into_iter()
        .filter(|p| approved.contains(p))
        .collect())
}
fn target(root: &Path, id: &Value) -> Result<PathBuf> {
    let mut p = root.to_owned();
    let names = id["path"].as_array().ok_or("path")?;
    if names.len() > 60 {
        return Err("depth".into());
    }
    let mut start = 0;
    if id["volumes"].as_array().is_some_and(|v| !v.is_empty()) {
        let first = names.first().and_then(Value::as_str).ok_or("drive")?;
        if first != "Inbox" {
            if !shared(id)?.iter().any(|v| v.0 == first) {
                return Err("removed drive".into());
            }
            p = PathBuf::from(format!("{first}\\"));
        }
        start = 1;
    }
    for v in &names[start..] {
        let name = v.as_str().filter(|s| exposed(s)).ok_or("name")?;
        p.push(name);
        if !allowed(&p) {
            return Err("restricted".into());
        }
    }
    Ok(p)
}
fn verify(f: &fs::File, expected: &Path) -> Result<()> {
    let mut i = BY_HANDLE_FILE_INFORMATION::default();
    let mut buf = vec![0u16; 32768];
    unsafe {
        check(GetFileInformationByHandle(f.as_raw_handle(), &mut i))?;
        let n = GetFinalPathNameByHandleW(f.as_raw_handle(), buf.as_mut_ptr(), buf.len() as u32, 0)
            as usize;
        if n == 0
            || n >= buf.len()
            || i.nNumberOfLinks != 1
            || i.dwFileAttributes & (FILE_ATTRIBUTE_DIRECTORY | FILE_ATTRIBUTE_REPARSE_POINT) != 0
            || !String::from_utf16(&buf[..n])?
                .eq_ignore_ascii_case(&format!(r"\\?\{}", expected.display()))
        {
            return Err("file changed".into());
        }
    }
    Ok(())
}
struct Incoming {
    token: String,
    destination: PathBuf,
    temp: PathBuf,
    file: Option<fs::File>,
    written: u64,
    digest: Sha256,
    last: Instant,
}
impl Drop for Incoming {
    fn drop(&mut self) {
        self.file.take();
        let _ = fs::remove_file(&self.temp);
    }
}
static UPLOAD: std::sync::Mutex<Option<Incoming>> = std::sync::Mutex::new(None);
fn start_upload(root: &Path, id: &Value) -> Result<Value> {
    let name = id["name"].as_str().filter(|s| exposed(s)).ok_or("name")?;
    let dst = root.join(name);
    if dst.try_exists()? {
        return Ok(json!({"error":"Name already exists. Rename the source first."}));
    }
    let token = key();
    let temp = root.join(format!(".{}.tether-part", key()));
    let file = fs::OpenOptions::new()
        .create_new(true)
        .write(true)
        .share_mode(0)
        .open(&temp)?;
    if let Err(e) = verify(&file, &temp) {
        drop(file);
        let _ = fs::remove_file(&temp);
        return Err(e);
    }
    let mut state = UPLOAD.lock().map_err(|_| "state")?;
    let launch = state.is_none();
    *state = Some(Incoming {
        token: token.clone(),
        destination: dst,
        temp,
        file: Some(file),
        written: 0,
        digest: Sha256::new(),
        last: Instant::now(),
    });
    if launch {
        thread::spawn(|| {
            loop {
                thread::sleep(Duration::from_secs(15));
                let Ok(mut slot) = UPLOAD.lock() else { break };
                if slot
                    .as_ref()
                    .is_none_or(|s| s.last.elapsed().as_secs() >= 180)
                {
                    slot.take();
                    break;
                }
            }
        });
    }
    Ok(json!({"token":token}))
}
fn upload(root: &Path, id: &Value) -> Result<Value> {
    let mut state = UPLOAD.lock().map_err(|_| "state")?;
    let s = state.as_mut().ok_or("expired")?;
    if id["token"] != s.token || s.destination.parent() != Some(root) {
        return Err("expired".into());
    }
    s.last = Instant::now();
    if id["kind"] == "abort" {
        state.take();
        return Ok(json!({"cancelled":true}));
    }
    let offset = id["offset"].as_u64().ok_or("offset")?;
    if id["kind"] == "finish" {
        if offset != s.written || id["digest"] != hex::encode(s.digest.clone().finalize()) {
            state.take();
            return Err("integrity".into());
        }
        let mut s = state.take().unwrap();
        let f = s.file.take().ok_or("closed")?;
        f.sync_all()?;
        verify(&f, &s.temp)?;
        drop(f);
        // Apply Windows Internet zone metadata before publishing the completed file.
        fs::write(
            format!("{}:Zone.Identifier", s.temp.display()),
            b"[ZoneTransfer]\r\nZoneId=3\r\n",
        )?;
        // std::fs::rename can overwrite. MoveFileW fails if destination exists.
        check(unsafe {
            MoveFileW(
                w(&s.temp.to_string_lossy()).as_ptr(),
                w(&s.destination.to_string_lossy()).as_ptr(),
            )
        })?;
        return Ok(json!({"saved":true}));
    }
    let bytes = BASE64_URL_SAFE.decode(id["data"].as_str().ok_or("data")?)?;
    if bytes.is_empty() || bytes.len() > BLOCK || offset > s.written {
        return Err("chunk".into());
    }
    if offset == s.written {
        let file = s.file.as_mut().ok_or("file")?;
        if let Err(e) = file.write_all(&bytes) {
            state.take();
            return Err(e.into());
        }
        s.digest.update(&bytes);
        s.written += bytes.len() as u64;
    }
    Ok(json!({"next":s.written}))
}
pub fn execute(id: &str) -> Result<Value> {
    if unsafe { windows_sys::Win32::UI::Shell::IsUserAnAdmin() } != 0 {
        return Err("elevated".into());
    }
    let id: Value = serde_json::from_str(id)?;
    let root = Path::new(id["root"].as_str().ok_or("root")?);
    if !root_ok(root) {
        return Err("root".into());
    }
    match id["kind"].as_str().ok_or("kind")? {
        "begin" => start_upload(root, &id),
        "write" | "finish" | "abort" => upload(root, &id),
        "list" => {
            if id["volumes"].as_array().is_some_and(|v| !v.is_empty())
                && id["path"].as_array().is_some_and(Vec::is_empty)
            {
                let mut entries = vec![json!({"name":"Inbox","dir":true,"size":0})];
                for (drive, _) in shared(&id)? {
                    entries.push(json!({"name":drive,"dir":true,"size":0}))
                }
                return Ok(json!({"entries":entries,"more":false}));
            }
            let p = target(root, &id)?;
            let mut names = Vec::new();
            let mut size = 0;
            let skip = id["skip"].as_u64().unwrap_or(0).min(1_000_000) as usize;
            let mut more = false;
            let mut next = skip;
            for entry in fs::read_dir(p)?.skip(skip) {
                if names.len() >= 80 || size > 49000 {
                    more = true;
                    break;
                }
                next += 1;
                let Ok(e) = entry else { continue };
                let Ok(name) = e.file_name().into_string() else {
                    continue;
                };
                if !exposed(&name) || !allowed(&e.path()) {
                    continue;
                }
                let Ok(m) = e.metadata() else { continue };
                let item = json!({"name":name,"dir":m.is_dir(),"size":m.len()});
                size += item.to_string().len() + 1;
                names.push(item)
            }
            Ok(json!({"entries":names,"more":more,"next":next}))
        }
        "read" => {
            let p = target(root, &id)?;
            let mut f = fs::OpenOptions::new()
                .read(true)
                .share_mode(FILE_SHARE_READ)
                .custom_flags(FILE_FLAG_OPEN_REPARSE_POINT)
                .open(&p)?;
            verify(&f, &p)?;
            let meta = f.metadata()?;
            let revision = format!("{}-{}", meta.len(), meta.last_write_time());
            if let Some(v) = id["revision"].as_str() {
                if revision != v {
                    return Err("file changed".into());
                }
            }
            let off = id["offset"]
                .as_u64()
                .filter(|v| *v <= meta.len())
                .ok_or("offset")?;
            f.seek(SeekFrom::Start(off))?;
            let mut b = vec![0; (meta.len() - off).min(BLOCK as u64) as usize];
            f.read_exact(&mut b)?;
            Ok(
                json!({"revision":revision,"total":meta.len(),"offset":off,"data":BASE64_STANDARD.encode(&b),"sha":hex::encode(Sha256::digest(&b))}),
            )
        }
        _ => Err("operation".into()),
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn upload_is_sequential_resumable_and_non_overwriting() {
        let dir = std::env::temp_dir().join(key());
        fs::create_dir(&dir).unwrap();
        let dir = PathBuf::from(
            fs::canonicalize(&dir)
                .unwrap()
                .to_str()
                .unwrap()
                .trim_start_matches(r"\\?\"),
        );
        let begin = || start_upload(&dir, &json!({"name":"sample.bin"})).unwrap();
        let token = begin()["token"].clone();
        let chunk = |pos| json!({"kind":"write","token":token,"offset":pos,"data":BASE64_URL_SAFE.encode([255u8;42000])});
        assert!(upload(&dir, &chunk(1)).is_err());
        for _ in 0..2 {
            assert_eq!(upload(&dir, &chunk(0)).unwrap()["next"], 42000)
        }
        assert!(
            upload(
                &dir,
                &json!({"kind":"finish","token":token,"offset":42000,"digest":"bad"})
            )
            .is_err()
        );
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
        let tok = begin()["token"].clone();
        let mut c = chunk(0);
        c["token"] = tok.clone();
        upload(&dir, &c).unwrap();
        let digest = hex::encode(Sha256::digest([255u8; 42000]));
        let close = json!({"kind":"finish","token":tok,"offset":42000,"digest":digest});
        upload(&dir, &close).unwrap();
        assert_eq!(
            fs::read(dir.join("sample.bin")).unwrap(),
            vec![255u8; 42000]
        );
        assert!(begin()["error"].is_string());
        assert!(upload(&dir, &close).is_err());
        fs::remove_dir_all(dir).unwrap();
    }
    #[test]
    fn rejects_escape() {
        for s in [
            "..",
            "..\\secret",
            "C:",
            "foo:bar",
            "aux.txt",
            "CON",
            "windows",
            "COM1",
            "foo.",
            "appdata",
            "x.lnk",
            "prn.png",
            "a/b",
            "x\u{202e}doc",
        ] {
            assert!(!exposed(s), "{s}")
        }
        assert!(exposed("Summer 2026.jpg"))
    }
}
