use super::*;
use std::{
    fs::File,
    io::{Read, Write},
    os::windows::io::{AsRawHandle, FromRawHandle},
};
use windows_sys::Win32::{
    Security::Authorization::*,
    System::{Pipes::*, Services::*, StationsAndDesktops::*},
};
fn pipe(s: u32) -> Vec<u16> {
    w(&format!(r"\\.\pipe\Tether.v1.{s}"))
}
pub fn install_owner() -> Result<String> {
    let owner = sid(std::process::id())?;
    let mut shell = 0;
    unsafe {
        GetWindowThreadProcessId(GetShellWindow(), &mut shell);
    }
    if shell == 0 || process_sid(shell, false)? != owner {
        return Err(
            "Install as the signed-in Windows administrator using the same account at UAC.".into(),
        );
    }
    Ok(owner)
}
fn sid(pid: u32) -> Result<String> {
    process_sid(pid, true)
}
fn process_sid(pid: u32, require_tether: bool) -> Result<String> {
    unsafe {
        let proc = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
        if proc.is_null() {
            return Err("process".into());
        }
        let mut name = [0u16; 1024];
        let mut n = name.len() as u32;
        let ok = QueryFullProcessImageNameW(proc, 0, name.as_mut_ptr(), &mut n);
        if ok == 0
            || require_tether
                && !String::from_utf16_lossy(&name[..n as usize])
                    .eq_ignore_ascii_case(&std::env::current_exe()?.to_string_lossy())
        {
            CloseHandle(proc);
            return Err("unexpected executable".into());
        }
        let mut token = null_mut();
        let ok = OpenProcessToken(proc, TOKEN_QUERY, &mut token);
        CloseHandle(proc);
        check(ok)?;
        let mut data = [0u64; 128];
        let mut len = 0;
        let ok = GetTokenInformation(token, TokenUser, data.as_mut_ptr().cast(), 1024, &mut len);
        CloseHandle(token);
        check(ok)?;
        let mut s = null_mut();
        check(ConvertSidToStringSidW(
            (*(data.as_ptr() as *const TOKEN_USER)).User.Sid,
            &mut s,
        ))?;
        let mut n = 0;
        while *s.add(n) != 0 {
            n += 1
        }
        let result = String::from_utf16_lossy(std::slice::from_raw_parts(s, n));
        LocalFree(s.cast());
        Ok(result)
    }
}
fn connection(owner: &str) -> Result<File> {
    unsafe {
        let session = WTSGetActiveConsoleSessionId();
        if session == u32::MAX {
            return Err("no console".into());
        }
        let handle = CreateFileW(
            pipe(session).as_ptr(),
            GENERIC_READ | GENERIC_WRITE,
            0,
            null(),
            OPEN_EXISTING,
            SECURITY_SQOS_PRESENT | SECURITY_IDENTIFICATION,
            null_mut(),
        );
        if handle == INVALID_HANDLE_VALUE {
            return Err("no owner".into());
        }
        let f = File::from_raw_handle(handle);
        let (mut pid, mut actual) = (0, 0);
        check(GetNamedPipeServerProcessId(handle, &mut pid))?;
        check(ProcessIdToSessionId(pid, &mut actual))?;
        if session != actual || sid(pid)? != owner {
            return Err("wrong owner".into());
        }
        Ok(f)
    }
}
// LockWorkStation is asynchronous. Only WTS can confirm the transition.
pub fn locked() -> Option<bool> {
    unsafe {
        let session = WTSGetActiveConsoleSessionId();
        let mut data = null_mut();
        let mut n = 0;
        if session == u32::MAX
            || WTSQuerySessionInformationW(null_mut(), session, WTSSessionInfoEx, &mut data, &mut n)
                == 0
            || data.is_null()
        {
            return None;
        }
        let result = if n as usize >= size_of::<WTSINFOEXW>() {
            let info = &*data.cast::<WTSINFOEXW>();
            if info.Level == 1 {
                match info.Data.WTSInfoExLevel1.SessionFlags as u32 {
                    WTS_SESSIONSTATE_LOCK => Some(true),
                    WTS_SESSIONSTATE_UNLOCK => Some(false),
                    _ => None,
                }
            } else {
                None
            }
        } else {
            None
        };
        WTSFreeMemory(data.cast());
        result
    }
}
pub fn available(owner: &str) -> bool {
    request(owner, "ready", "", || true).is_ok_and(|(v, _)| v["unlocked"] == true)
}
pub fn request(
    owner: &str,
    op: &str,
    id: &str,
    authorized: impl Fn() -> bool,
) -> Result<(Value, Vec<u8>)> {
    let mut pipe = connection(owner)?;
    if !authorized() {
        return Err("revoked".into());
    }
    let cmd = format!("{op}:{id}\n");
    if cmd.len() > 65000 {
        return Err("size".into());
    }
    pipe.write_all(cmd.as_bytes())?;
    let mut bytes = Vec::new();
    let start = Instant::now();
    let mut checked = start;
    loop {
        if checked.elapsed() >= Duration::from_millis(90) {
            if !authorized() {
                return Err("revoked".into());
            }
            checked = Instant::now();
        }
        let mut count = 0;
        if unsafe {
            PeekNamedPipe(
                pipe.as_raw_handle(),
                null_mut(),
                0,
                null_mut(),
                &mut count,
                null_mut(),
            )
        } == 0
        {
            break;
        }
        if start.elapsed()
            >= if op == "ready" {
                Duration::from_millis(800)
            } else {
                Duration::from_secs(18)
            }
            || bytes.len() > 1_060_000
        {
            return Err("timeout".into());
        }
        if count == 0 {
            thread::sleep(Duration::from_millis(
                if matches!(op, "files" | "touch" | "peek") {
                    2
                } else {
                    30
                },
            ));
            continue;
        }
        let mut buf = [0; 16384];
        let n = pipe.read(&mut buf)?;
        if n == 0 {
            break;
        }
        bytes.extend_from_slice(&buf[..n])
    }
    let pos = bytes.iter().position(|b| *b == 10).ok_or("response")?;
    let v: Value = serde_json::from_slice(&bytes[..pos])?;
    let b = bytes.split_off(pos + 1);
    if v["bytes"].as_u64().unwrap_or(0) != b.len() as u64 {
        return Err("short".into());
    }
    Ok((v, b))
}
unsafe fn service_pid() -> u32 {
    unsafe {
        let scm = OpenSCManagerW(null(), null(), SC_MANAGER_CONNECT);
        if scm.is_null() {
            return 0;
        }
        let svc = OpenServiceW(scm, w(NAME).as_ptr(), SERVICE_QUERY_STATUS);
        CloseServiceHandle(scm);
        if svc.is_null() {
            return 0;
        }
        let mut state = SERVICE_STATUS_PROCESS::default();
        let mut len = 0;
        let ok = QueryServiceStatusEx(
            svc,
            SC_STATUS_PROCESS_INFO,
            (&raw mut state).cast(),
            size_of_val(&state) as u32,
            &mut len,
        );
        CloseServiceHandle(svc);
        if ok == 0 || state.dwCurrentState != SERVICE_RUNNING {
            0
        } else {
            state.dwProcessId
        }
    }
}
pub fn active_session() -> bool {
    let mut session = 0;
    unsafe {
        ProcessIdToSessionId(std::process::id(), &mut session) != 0
            && session == WTSGetActiveConsoleSessionId()
    }
}
pub fn unlocked() -> bool {
    unsafe {
        let desk = OpenInputDesktop(0, 0, DESKTOP_READOBJECTS);
        if desk.is_null() {
            return false;
        }
        let mut name = [0u16; 64];
        let mut n = 0;
        let ok = GetUserObjectInformationW(desk, UOI_NAME, name.as_mut_ptr().cast(), 128, &mut n);
        CloseDesktop(desk);
        ok != 0 && name.starts_with(&w("Default"))
    }
}
fn open_listener(session: u32) -> Result<File> {
    unsafe {
        let user = sid(std::process::id())?;
        let mut sd = null_mut();
        let acl = w(&format!("D:P(A;;GA;;;SY)(A;;GA;;;{user})"));
        check(ConvertStringSecurityDescriptorToSecurityDescriptorW(
            acl.as_ptr(),
            SDDL_REVISION_1,
            &mut sd,
            null_mut(),
        ))?;
        let sa = SECURITY_ATTRIBUTES {
            nLength: size_of::<SECURITY_ATTRIBUTES>() as u32,
            lpSecurityDescriptor: sd,
            bInheritHandle: 0,
        };
        // A watchdog replacement can reach startup just before the old process exits.
        let mut handle = INVALID_HANDLE_VALUE;
        for attempt in 0..21 {
            if attempt != 0 {
                thread::sleep(Duration::from_millis(100));
            }
            handle = CreateNamedPipeW(
                pipe(session).as_ptr(),
                PIPE_ACCESS_DUPLEX | FILE_FLAG_FIRST_PIPE_INSTANCE,
                PIPE_REJECT_REMOTE_CLIENTS,
                1,
                65536,
                65536,
                1000,
                &sa,
            );
            if handle != INVALID_HANDLE_VALUE {
                break;
            }
        }
        LocalFree(sd);
        if handle == INVALID_HANDLE_VALUE {
            return Err("pipe".into());
        }
        Ok(File::from_raw_handle(handle))
    }
}
pub fn serve() -> Result<()> {
    unsafe {
        let mut session = 0;
        check(ProcessIdToSessionId(std::process::id(), &mut session))?;
        let mut file = open_listener(session)?;
        let handle = file.as_raw_handle();
        loop {
            if ConnectNamedPipe(handle, null_mut()) != 0 || GetLastError() == ERROR_PIPE_CONNECTED {
                let mut pid = 0;
                if GetNamedPipeClientProcessId(handle, &mut pid) != 0
                    && pid != 0
                    && pid == service_pid()
                    && session == WTSGetActiveConsoleSessionId()
                {
                    let _ = respond(&mut file);
                }
            }
            DisconnectNamedPipe(handle);
        }
    }
}
fn respond(file: &mut File) -> Result<()> {
    let mut cmd = Vec::with_capacity(256);
    let mut buf = [0; 4096];
    while !cmd.ends_with(b"\n") {
        let n = file.read(&mut buf)?;
        if n == 0 || cmd.len() + n > 65000 {
            return Err("size".into());
        }
        cmd.extend_from_slice(&buf[..n])
    }
    let (op, id) = std::str::from_utf8(&cmd)?
        .trim_end()
        .split_once(':')
        .ok_or("closed")?;
    let (v, b) = if op == "files" {
        (
            dropbox::execute(id)
                .unwrap_or_else(|_| json!({"error":"File unavailable, restricted or changed."})),
            vec![],
        )
    } else if !unlocked() {
        (json!({"error":"Unlock Windows first"}), vec![])
    } else if matches!(op, "touch" | "peek") {
        (
            touch::execute(op, id).unwrap_or_else(
                |_| json!({"error":"Control stopped. Check approval and unlock Windows."}),
            ),
            vec![],
        )
    } else if op == "display-off" {
        if touch::active() {
            (json!({"error":"Stop Touch first"}), vec![])
        } else {
            let mut r = 0;
            check(unsafe {
                SendMessageTimeoutW(
                    HWND_BROADCAST,
                    WM_SYSCOMMAND,
                    SC_MONITORPOWER as usize,
                    2,
                    SMTO_ABORTIFHUNG,
                    500,
                    &mut r,
                ) as i32
            })?;
            (json!({"accepted":true}), vec![])
        }
    } else if op == "ready" {
        (json!({"unlocked":true}), vec![])
    } else if op == "lock" {
        check(unsafe { LockWorkStation() })?;
        (json!({"accepted":true}), vec![])
    } else if matches!(op, "scan" | "capture") {
        camera::execute(op, id, || unsafe {
            PeekNamedPipe(
                file.as_raw_handle(),
                null_mut(),
                0,
                null_mut(),
                null_mut(),
                null_mut(),
            ) != 0
        })
        .unwrap_or_else(|_| {
            (
                json!({"error":"Camera busy, blocked or unavailable"}),
                vec![],
            )
        })
    } else {
        return Err("invalid".into());
    };
    writeln!(file, "{v}")?;
    file.write_all(&b)?;
    unsafe {
        FlushFileBuffers(file.as_raw_handle());
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn replacement_listener_waits_for_previous_pipe() -> Result<()> {
        // Test-only high session number, no desktop operation or real service client.
        let session = 0x8000_0000 | std::process::id();
        let previous = open_listener(session)?;
        let release = thread::spawn(move || {
            thread::sleep(Duration::from_millis(250));
            drop(previous);
        });
        let replacement = open_listener(session)?;
        release.join().unwrap();
        drop(replacement);
        Ok(())
    }
}
