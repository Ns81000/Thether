// Only the ordinary interactive owner helper can accept an input session.
use super::*;
use base64::prelude::*;
use std::sync::Mutex;
use windows_sys::Win32::{Graphics::Gdi::*, UI::Input::KeyboardAndMouse::*};
struct Grant {
    token: String,
    seen: Instant,
    drag: bool,
}
static ACTIVE: Mutex<Option<Grant>> = Mutex::new(None);
fn mouse(dx: i32, dy: i32, flags: u32, data: i32) -> INPUT {
    INPUT {
        r#type: INPUT_MOUSE,
        Anonymous: INPUT_0 {
            mi: MOUSEINPUT {
                dx,
                dy,
                dwFlags: flags,
                mouseData: data as u32,
                ..Default::default()
            },
        },
    }
}
fn send(events: &[INPUT]) -> Result<()> {
    if unsafe {
        SendInput(
            events.len() as u32,
            events.as_ptr(),
            size_of::<INPUT>() as i32,
        )
    } as usize
        != events.len()
    {
        return Err("input blocked".into());
    }
    Ok(())
}
fn release(g: &mut Grant) {
    if g.drag {
        let _ = send(&[mouse(0, 0, MOUSEEVENTF_LEFTUP, 0)]);
        g.drag = false
    }
}
fn start(token: String) -> Result<Value> {
    if ACTIVE.lock().map_err(|_| "lock")?.is_some() {
        return Err("active".into());
    }
    let (tx, rx) = std::sync::mpsc::sync_channel(0);
    thread::spawn(move || unsafe {
        // WTSSendMessage times out without approval, even if the phone has gone away.
        let title = w("Tether • Remote control");
        let msg = w(
            "Allow mouse, text entry and visible cursor previews from your paired phone? Press Esc here to stop. Expires after inactivity or lock.",
        );
        let mut answer = 0;
        if WTSSendMessageW(
            null_mut(),
            WTS_CURRENT_SESSION,
            title.as_ptr(),
            (title.len() * 2 - 2) as u32,
            msg.as_ptr(),
            (msg.len() * 2 - 2) as u32,
            MB_YESNO | MB_ICONQUESTION | MB_DEFBUTTON2,
            12,
            &mut answer,
            1,
        ) == 0
            || answer != IDYES
            || !ipc::unlocked()
        {
            return;
        }
        let h = CreateWindowExW(
            WS_EX_TOPMOST | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW,
            w("STATIC").as_ptr(),
            w("Tether   •   Remote control & preview    |    Esc to stop").as_ptr(),
            WS_POPUP | WS_BORDER | 1 | 0x200,
            16,
            16,
            435,
            48,
            null_mut(),
            null_mut(),
            null_mut(),
            null(),
        );
        if h.is_null() {
            return;
        }
        ShowWindow(h, SW_SHOWNOACTIVATE);
        UpdateWindow(h);
        if let Ok(mut g) = ACTIVE.lock() {
            *g = Some(Grant {
                token: token.clone(),
                seen: Instant::now(),
                drag: false,
            })
        }
        if tx.send(()).is_ok() {
            loop {
                let mut msg = MSG::default();
                while PeekMessageW(&mut msg, null_mut(), 0, 0, PM_REMOVE) != 0 {
                    TranslateMessage(&msg);
                    DispatchMessageW(&msg);
                }
                let stop = GetAsyncKeyState(VK_ESCAPE as i32) < 0
                    || IsWindowVisible(h) == 0
                    || !ipc::active_session()
                    || !ipc::unlocked();
                {
                    let Ok(mut slot) = ACTIVE.lock() else { break };
                    let Some(g) = slot.as_mut() else { break };
                    if g.token != token || stop || g.seen.elapsed().as_secs() >= 5 {
                        break;
                    }
                }
                thread::sleep(Duration::from_millis(80))
            }
        }
        if let Ok(mut slot) = ACTIVE.lock()
            && slot.as_ref().is_some_and(|g| g.token == token)
            && let Some(mut g) = slot.take()
        {
            release(&mut g)
        }
        DestroyWindow(h);
    });
    rx.recv_timeout(Duration::from_secs(14))?;
    Ok(json!({"ready":true}))
}
pub fn execute(op: &str, data: &str) -> Result<Value> {
    let req: Value = serde_json::from_str(data)?;
    let token = req["session"].as_str().ok_or("session")?;
    let kind = req["kind"].as_str().unwrap_or("");
    if op == "touch" && kind == "begin" {
        return start(token.to_owned());
    }
    let mut slot = ACTIVE.lock().map_err(|_| "lock")?;
    let g = slot
        .as_mut()
        .filter(|g| g.token == token && g.seen.elapsed().as_secs() < 5)
        .ok_or("consent")?;
    if kind == "stop" {
        release(g);
        *slot = None;
        return Ok(json!({}));
    }
    if !ipc::unlocked() || !ipc::active_session() {
        return Err("locked".into());
    }
    g.seen = Instant::now();
    if op == "peek" {
        return preview();
    }
    let unit = |k: &str| req[k].as_i64().unwrap_or_default().clamp(-1500, 1500) as i32;
    match kind {
        "move" => send(&[mouse(unit("x"), unit("y"), MOUSEEVENTF_MOVE, 0)])?,
        "wheel" => send(&[mouse(0, 0, MOUSEEVENTF_WHEEL, unit("y"))])?,
        "left" | "right" => {
            let (a, b) = if kind == "left" {
                (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP)
            } else {
                (MOUSEEVENTF_RIGHTDOWN, MOUSEEVENTF_RIGHTUP)
            };
            send(&[mouse(0, 0, a, 0), mouse(0, 0, b, 0)])?
        }
        "drag" => {
            send(&[mouse(0, 0, MOUSEEVENTF_LEFTDOWN, 0)])?;
            g.drag = true
        }
        "up" => release(g),
        "text" => {
            let txt = req["text"].as_str().ok_or("text")?;
            if txt.is_empty() || txt.len() > 512 || txt.chars().any(char::is_control) {
                return Err("invalid text".into());
            }
            let mut keys = Vec::new();
            for code in txt.encode_utf16() {
                for extra in [0, KEYEVENTF_KEYUP] {
                    keys.push(INPUT {
                        r#type: INPUT_KEYBOARD,
                        Anonymous: INPUT_0 {
                            ki: KEYBDINPUT {
                                wScan: code,
                                dwFlags: KEYEVENTF_UNICODE | extra,
                                ..Default::default()
                            },
                        },
                    })
                }
            }
            send(&keys)?;
        }
        "keep" => {}
        _ => return Err("gesture".into()),
    }
    Ok(json!({"ready":true}))
}
// Small, requested crop only. Never persist frames or include layered windows.
fn preview() -> Result<Value> {
    unsafe {
        const X: i32 = 160;
        const Y: i32 = 100;
        let mut p = POINT::default();
        check(GetCursorPos(&mut p))?;
        let desktop = GetDC(null_mut());
        if desktop.is_null() {
            return Err("desktop".into());
        }
        let dc = CreateCompatibleDC(desktop);
        let mut info = BITMAPINFO::default();
        info.bmiHeader = BITMAPINFOHEADER {
            biSize: size_of::<BITMAPINFOHEADER>() as _,
            biPlanes: 1,
            biWidth: X,
            biHeight: -Y,
            biBitCount: 32,
            ..Default::default()
        };
        let mut ptr = null_mut();
        let bmp = CreateDIBSection(desktop, &info, DIB_RGB_COLORS, &mut ptr, null_mut(), 0);
        let mut frame = Vec::new();
        if !bmp.is_null() && !ptr.is_null() && !dc.is_null() {
            let old = SelectObject(dc, bmp);
            if !old.is_null()
                && BitBlt(dc, 0, 0, X, Y, desktop, p.x - X / 2, p.y - Y / 2, SRCCOPY) != 0
                && GdiFlush() != 0
            {
                for c in std::slice::from_raw_parts(ptr.cast::<u32>(), (X * Y) as usize) {
                    let pixel = ((c >> 8) & 0xf800) | ((c >> 5) & 0x7e0) | ((c >> 3) & 31);
                    frame.extend_from_slice(&(pixel as u16).to_le_bytes())
                }
            }
            SelectObject(dc, old);
        }
        DeleteObject(bmp);
        DeleteDC(dc);
        ReleaseDC(null_mut(), desktop);
        if frame.is_empty() || !ipc::unlocked() {
            return Err("unavailable".into());
        }
        Ok(json!({"crop":BASE64_STANDARD.encode(frame)}))
    }
}
pub fn active() -> bool {
    ACTIVE.lock().map_or(true, |g| g.is_some())
}
