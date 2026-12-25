use crate::channel::*;
use serde_json::{Value, json};
use std::{
    fs,
    path::PathBuf,
    ptr::{null, null_mut},
    sync::atomic::{AtomicBool, Ordering::SeqCst},
    thread,
    time::{Duration, Instant},
};
use windows_service::{
    define_windows_service,
    service::*,
    service_control_handler::{self, ServiceControlHandlerResult as Reply},
    service_dispatcher,
};
use windows_sys::Win32::{
    Foundation::*,
    Security::*,
    Storage::FileSystem::*,
    System::{
        Power::*, RemoteDesktop::*, Shutdown::*, SystemInformation::GetTickCount64, Threading::*,
    },
    UI::WindowsAndMessaging::*,
};
mod camera;
mod cloud;
mod dropbox;
mod ipc;
mod pulse;
mod ui;
const NAME: &str = "TetherPC";
fn w(s: &str) -> Vec<u16> {
    s.encode_utf16().chain([0]).collect()
}
fn path(name: &str) -> PathBuf {
    std::env::current_exe()
        .unwrap()
        .parent()
        .unwrap()
        .join("private")
        .join(name)
}
fn read() -> Result<Config> {
    Ok(serde_json::from_slice(&fs::read(path("owner.json"))?)?)
}
fn guard() -> Result<fs::File> {
    let f = fs::OpenOptions::new()
        .create(true)
        .truncate(false)
        .write(true)
        .open(path("mutex"))?;
    f.lock()?;
    Ok(f)
}
fn write(c: &Config) -> Result<()> {
    let tmp = path(&key());
    let bytes = serde_json::to_vec(c)?;
    if let Err(e) = fs::write(&tmp, bytes).and_then(|_| fs::rename(&tmp, path("owner.json"))) {
        let _ = fs::remove_file(&tmp);
        return Err(e.into());
    }
    Ok(())
}
fn check(ok: i32) -> Result<()> {
    if ok == 0 {
        Err(std::io::Error::last_os_error().into())
    } else {
        Ok(())
    }
}
static STOP: AtomicBool = AtomicBool::new(false);
static NETWORK: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
use windows_sys::Win32::NetworkManagement::IpHelper::*;
unsafe extern "system" fn changed(
    _: *const std::ffi::c_void,
    _: *const MIB_IPINTERFACE_ROW,
    _: MIB_NOTIFICATION_TYPE,
) {
    NETWORK.fetch_add(1, SeqCst);
}
fn device_name() -> String {
    std::env::var("COMPUTERNAME")
        .ok()
        .filter(|n| !n.trim().is_empty() && n.len() <= 63 && !n.contains(char::is_control))
        .unwrap_or_else(|| "My PC".to_owned())
}
struct Pc {
    network: u64,
    auth: std::cell::RefCell<String>,
    owner: String,
    camera: bool,
    features: Features,
    upgraded: bool,
    meter: std::cell::RefCell<pulse::Meter>,
}
impl Host for Pc {
    fn alive(&self) -> bool {
        !STOP.load(SeqCst)
            && self.network == NETWORK.load(SeqCst)
            && read().is_ok_and(|c| {
                !c.paused
                    && c.auth == *self.auth.borrow()
                    && c.camera == self.camera
                    && c.upgraded == self.upgraded
                    && (c.features == self.features || {
                        let mut f = c.features;
                        f.awake = self.features.awake;
                        f == self.features
                    })
            })
    }
    fn phone(&self, connected: bool) {
        // Indicator only. No credentials or traffic are persisted.
        if connected {
            let _ = fs::write(path("phone"), b"");
        } else {
            self.meter.replace(Default::default());
            let _ = fs::remove_file(path("phone"));
        }
    }
    fn model(&self, label: &str) {
        let _ = fs::write(path("phone"), label.as_bytes());
    }
    fn online(&self) {
        let _ = fs::write(path("contact"), now().to_string());
    }
    fn approve(&self, code: &str, until: u64) -> bool {
        let _ = fs::remove_file(path("confirm"));
        if fs::write(path("verify"), code).is_err() {
            return false;
        }
        let start = Instant::now();
        while self.alive() && now() < until && start.elapsed().as_secs() < 120 {
            if fs::read_to_string(path("confirm")).is_ok_and(|s| s == code) {
                return true;
            }
            thread::sleep(Duration::from_millis(250));
        }
        false
    }
    fn paired(&self, c: &Config) -> Result<()> {
        let _lock = guard()?;
        if !self.alive() {
            return Err("revoked".into());
        }
        write(c)?;
        self.auth.replace(c.auth.clone());
        Ok(())
    }
    fn status(&self) -> Value {
        unsafe {
            let mut info = SYSTEM_POWER_STATUS::default();
            let locked = ipc::locked();
            let mut v = json!({"protocol":4,"pulse":self.features.pulse,"files":self.upgraded && !self.features.folder.is_empty(),"computer":device_name(),"locked":locked,"uptime":GetTickCount64()/1000,"camera":self.camera,"interactive":locked!=Some(true) && ipc::available(&self.owner)});
            if self.features.pulse {
                self.meter.borrow_mut().expire()
            }
            v["awake"] = json!(AWAKE.load(SeqCst));
            if GetSystemPowerStatus(&mut info) != 0
                && info.BatteryFlag != 255
                && info.BatteryFlag & 128 == 0
            {
                if info.BatteryLifePercent <= 100 {
                    v["battery"] = json!(info.BatteryLifePercent)
                }
                if info.ACLineStatus <= 1 {
                    v["plugged"] = json!(info.ACLineStatus == 1)
                }
                v["charging"] = json!(info.BatteryFlag & 8 != 0)
            }
            v
        }
    }
    fn action(&self, op: &str, id: &str) -> Result<(Value, Vec<u8>)> {
        if self.features.allows(op, self.upgraded) {
            if !self.alive() {
                return Err("revoked".into());
            }
            if op == "pulse" {
                let v = self.meter.borrow_mut().snapshot()?;
                return Ok((v, vec![]));
            }
            if op.starts_with("awake-") {
                let _lock = guard()?;
                if !self.alive() {
                    return Err("revoked".into());
                }
                let mut c = read()?;
                c.features.awake = op == "awake-on";
                write(&c)?;
                return Ok((json!({"accepted":true}), vec![]));
            }
            let mut req: Value = serde_json::from_str(id)?;
            if op == "files" {
                req["root"] = json!(self.features.folder);
                req["volumes"] = json!(self.features.volumes)
            }
            let answer = ipc::request(&self.owner, op, &req.to_string(), || self.alive())?;
            if !self.alive() {
                return Err("revoked".into());
            }
            return Ok(answer);
        }
        if matches!(op, "lock" | "capture" | "scan" | "select") {
            let mut c = read()?;
            if !self.alive() {
                return Err("changed".into());
            }
            // Selection validates an enumerated ID without opening the camera.
            let local = if op == "select" { "scan" } else { op };
            let (mut v, b) = ipc::request(&self.owner, local, id, || self.alive())?;
            if !self.alive() {
                return Err("changed".into());
            }
            if op == "lock" && v["accepted"] == true {
                for _ in 0..12 {
                    if ipc::locked() == Some(true) {
                        v["locked"] = json!(true);
                        break;
                    }
                    if !self.alive() {
                        return Err("revoked".into());
                    }
                    thread::sleep(Duration::from_millis(75));
                }
            }
            if op == "scan" {
                v["selected"] = json!(c.selected)
            }
            if op == "select" || (op == "capture" && !b.is_empty() && c.selected.is_empty()) {
                let _lock = guard()?;
                if !self.alive() {
                    return Err("changed".into());
                }
                c = read()?;
                if op == "select" {
                    if !c.select(&v, id) {
                        return Ok((
                            json!({"error":"Camera unavailable. Reopen the picker."}),
                            vec![],
                        ));
                    }
                    v = json!({"selected":id});
                } else {
                    c.selected = id.into();
                }
                write(&c)?
            }
            return Ok((v, b));
        }
        let _lock = guard()?;
        if !self.alive() {
            return Err("revoked".into());
        }
        let mut flags = match op {
            "restart" | "force-restart" => SHUTDOWN_RESTART,
            "shutdown" | "force-shutdown" => SHUTDOWN_POWEROFF,
            _ => return Err("operation".into()),
        };
        if op.starts_with("force-") {
            flags |= SHUTDOWN_FORCE_OTHERS | SHUTDOWN_FORCE_SELF
        }
        unsafe {
            let mut token = null_mut();
            check(OpenProcessToken(
                GetCurrentProcess(),
                TOKEN_ADJUST_PRIVILEGES | TOKEN_QUERY,
                &mut token,
            ))?;
            let mut p = TOKEN_PRIVILEGES::default();
            p.PrivilegeCount = 1;
            p.Privileges[0].Attributes = SE_PRIVILEGE_ENABLED;
            let mut previous = TOKEN_PRIVILEGES::default();
            let mut len = 0;
            let ok = LookupPrivilegeValueW(null(), SE_SHUTDOWN_NAME, &mut p.Privileges[0].Luid)
                != 0
                && AdjustTokenPrivileges(
                    token,
                    0,
                    &p,
                    std::mem::size_of_val(&previous) as u32,
                    &mut previous,
                    &mut len,
                ) != 0
                && GetLastError() == 0;
            if !ok {
                CloseHandle(token);
                return Err("privilege".into());
            }
            let rc = InitiateShutdownW(
                null(),
                null(),
                0,
                flags,
                SHTDN_REASON_MAJOR_APPLICATION | SHTDN_REASON_FLAG_PLANNED,
            );
            AdjustTokenPrivileges(token, 0, &previous, 0, null_mut(), null_mut());
            CloseHandle(token);
            Ok((
                match rc {
                    0 => json!({"accepted":true}),
                    1191 => json!({"error":"Windows reports signed-in users","blocked":true}),
                    _ => json!({"error":format!("Windows refused ({rc})")}),
                },
                vec![],
            ))
        }
    }
}
define_windows_service!(entry, service);
// Execution state belongs to this service thread and survives a relay reconnect.
static AWAKE: AtomicBool = AtomicBool::new(false);
fn keep_awake(on: bool) {
    if on != AWAKE.load(SeqCst)
        && unsafe {
            SetThreadExecutionState(ES_CONTINUOUS | if on { ES_SYSTEM_REQUIRED } else { 0 })
        } != 0
    {
        AWAKE.store(on, SeqCst);
    }
}
fn service(_: Vec<std::ffi::OsString>) {
    let Ok(handle) = service_control_handler::register(NAME, |event| match event {
        ServiceControl::Stop => {
            STOP.store(true, SeqCst);
            Reply::NoError
        }
        ServiceControl::PowerEvent(
            PowerEventParam::ResumeAutomatic | PowerEventParam::ResumeSuspend,
        ) => {
            NETWORK.fetch_add(1, SeqCst);
            Reply::NoError
        }
        ServiceControl::Interrogate => Reply::NoError,
        _ => Reply::NotImplemented,
    }) else {
        return;
    };
    let mut status = ServiceStatus {
        service_type: ServiceType::OWN_PROCESS,
        current_state: ServiceState::Running,
        controls_accepted: ServiceControlAccept::STOP | ServiceControlAccept::POWER_EVENT,
        exit_code: ServiceExitCode::Win32(0),
        checkpoint: 0,
        wait_hint: Duration::ZERO,
        process_id: None,
    };
    if handle.set_service_status(status.clone()).is_err() {
        return;
    }
    let mut notification = null_mut();
    unsafe {
        NotifyIpInterfaceChange(0, Some(changed), null(), false, &mut notification);
    }
    let worker = thread::spawn(worker);
    while !STOP.load(SeqCst) {
        if let Ok(c) = read() {
            keep_awake(c.until == 0 && !c.auth.is_empty() && c.features.awake);
        }
        if worker.is_finished() {
            std::process::exit(1)
        }
        thread::sleep(Duration::from_secs(1))
    }
    keep_awake(false);
    status.current_state = ServiceState::Stopped;
    status.controls_accepted = ServiceControlAccept::empty();
    let _ = handle.set_service_status(status);
}
fn worker() {
    let _ = fs::remove_file(path("phone"));
    let mut power = Power::default();
    let mut delay = 1;
    loop {
        let Ok(mut c) = read() else {
            thread::sleep(Duration::from_secs(2));
            continue;
        };
        if c.paused || c.auth.is_empty() || (c.until != 0 && now() >= c.until) {
            thread::sleep(Duration::from_secs(1));
            continue;
        }
        let pc = Pc {
            network: NETWORK.load(SeqCst),
            owner: c.owner.clone(),
            auth: c.auth.clone().into(),
            camera: c.camera,
            features: c.features.clone(),
            upgraded: c.upgraded,
            meter: Default::default(),
        };
        let start = Instant::now();
        let _ = run(&mut c, &pc, &mut power);
        pc.phone(false);
        let _ = fs::remove_file(path("contact"));
        if start.elapsed().as_secs() > 20 {
            delay = 1
        }
        for _ in 0..delay * 2 + u32::from_str_radix(&key()[..2], 16).unwrap() % 3 {
            if !pc.alive() {
                delay = 1;
                break;
            }
            thread::sleep(Duration::from_millis(500))
        }
        delay = (delay * 2).min(30)
    }
}
pub fn main() {
    match std::env::args().nth(1).as_deref() {
        Some("service") => {
            let _ = service_dispatcher::start(NAME, entry);
        }
        Some("session") => {
            let _ = ipc::serve();
        }
        Some("setup") => ui::open(100),
        Some("manage") => {
            if read().is_ok() {
                ui::open(101)
            } else if let Ok(exe) = std::env::current_exe() {
                unsafe {
                    windows_sys::Win32::UI::Shell::ShellExecuteW(
                        null_mut(),
                        w("runas").as_ptr(),
                        w(&exe.to_string_lossy()).as_ptr(),
                        w("admin").as_ptr(),
                        null(),
                        SW_SHOWNORMAL,
                    );
                }
            }
        }
        Some("admin") => {
            if read().is_ok() {
                ui::open(101)
            }
        }
        _ => {}
    }
}
