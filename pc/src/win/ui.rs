use super::*;
use std::cell::RefCell;
use windows_sys::Win32::{
    Graphics::Gdi::*, System::LibraryLoader::GetModuleHandleW,
    UI::Input::KeyboardAndMouse::EnableWindow,
};
thread_local! {
 static PAIR:RefCell<Option<String>>=const{RefCell::new(None)};
 static VERIFY:RefCell<String>=const{RefCell::new(String::new())};
 static DELETE:std::cell::Cell<bool>=const{std::cell::Cell::new(false)};
}
fn label(h: HWND, id: i32, s: &str) {
    unsafe {
        SetDlgItemTextW(h, id, w(s).as_ptr());
    }
}
fn enabled(h: HWND, id: i32, b: bool) {
    unsafe {
        EnableWindow(GetDlgItem(h, id), b as i32);
    }
}
fn text(h: HWND, id: i32) -> String {
    unsafe {
        let mut b = [0; 512];
        let n = GetDlgItemTextW(h, id, b.as_mut_ptr(), 512);
        String::from_utf16_lossy(&b[..n as usize]).trim().into()
    }
}
fn ask(h: HWND, s: &str) -> bool {
    unsafe {
        MessageBoxW(
            h,
            w(s).as_ptr(),
            w("Tether").as_ptr(),
            MB_YESNO | MB_DEFBUTTON2 | MB_ICONWARNING,
        ) == IDYES
    }
}
fn bitmap(h: HWND, qr: Option<&str>) {
    unsafe {
        let ctrl = GetDlgItem(h, 24);
        let mut rect = RECT::default();
        GetClientRect(ctrl, &mut rect);
        let bmp = if let Some(s) = qr {
            let Ok(q) = qrcode::QrCode::new(s) else {
                return;
            };
            let size = q.width() + 8;
            let scale = rect.right.min(rect.bottom) as usize / size;
            let n = size * scale;
            let mut pixels = vec![0xffffffffu32; n * n];
            for y in 0..n {
                for x in 0..n {
                    if (4..size - 4).contains(&(x / scale))
                        && (4..size - 4).contains(&(y / scale))
                        && q[(x / scale - 4, y / scale - 4)] == qrcode::Color::Dark
                    {
                        pixels[y * n + x] = 0xff000000
                    }
                }
            }
            CreateBitmap(n as i32, n as i32, 1, 32, pixels.as_ptr().cast())
        } else {
            null_mut()
        };
        let old = SendMessageW(ctrl, STM_SETIMAGE, IMAGE_BITMAP as usize, bmp as isize);
        if old != 0 {
            DeleteObject(old as HGDIOBJ);
        }
    }
}
fn tick(h: HWND, c: &Config) {
    let live = fs::read_to_string(path("contact"))
        .ok()
        .and_then(|v| v.parse::<u64>().ok())
        .is_some_and(|v| now().abs_diff(v) < 60);
    let state = if c.paused {
        "Paused"
    } else if c.until > now() {
        "Pairing"
    } else if c.auth.is_empty() || c.until != 0 {
        "No phone paired"
    } else if live {
        "Connected to relay"
    } else {
        "Waiting for relay"
    };
    label(
        h,
        12,
        &format!(
            "{state}   •   v1.0.0\r\n{}",
            c.host.trim_start_matches("wss://")
        ),
    );
    label(h, 20, if c.paused { "Resume" } else { "Pause" });
    unsafe {
        SendDlgItemMessageW(h, 23, BM_SETCHECK, c.camera as usize, 0);
    }
    enabled(h, 23, c.until == 0 && !c.auth.is_empty());
    enabled(h, 21, !c.host.is_empty());
    let pairing = PAIR.with_borrow(|p| p.as_ref() == Some(&c.auth)) && c.until > now();
    unsafe {
        ShowWindow(GetDlgItem(h, 30), if pairing { SW_HIDE } else { SW_SHOW });
        ShowWindow(GetDlgItem(h, 24), if pairing { SW_SHOW } else { SW_HIDE });
    }
    enabled(h, 22, !c.auth.is_empty());
    enabled(h, 29, !c.host.is_empty());
    let code = if pairing {
        fs::read_to_string(path("verify")).unwrap_or_default()
    } else {
        String::new()
    };
    if pairing {
        label(
            h,
            25,
            &format!(
                "Scan in Tether • {} s left\r\n\r\nOnly confirm if your phone displays this same code:\r\n\r\n{}",
                c.until.saturating_sub(now()),
                code.to_uppercase()
            ),
        );
    } else if PAIR.take().is_some() {
        bitmap(h, None);
        label(
            h,
            25,
            if c.until == 0 && !c.auth.is_empty() {
                "Phone paired. Enable remote photos above if wanted."
            } else {
                "Pairing ended. Start again to get a fresh code."
            },
        )
    }
    enabled(h, 26, code.len() == 8);
    enabled(h, 27, pairing);
    VERIFY.set(code);
}
fn manage(h: HWND, id: i32) -> Result<()> {
    let _lock = guard()?;
    let mut c = read()?;
    match id {
        20 => {
            c.paused = !c.paused;
            if c.until != 0 {
                c.revoke()
            }
        }
        21 => {
            if !c.auth.is_empty() && !ask(h, "Revoke the previous phone and reset camera consent?")
            {
                return Ok(());
            }
            c.paused = false;
            let qr = c.invite();
            let _ = fs::remove_file(path("verify"));
            PAIR.set(Some(c.auth.clone()));
            bitmap(h, Some(&qr));
        }
        22 | 27 => {
            if id == 22 && !ask(h, "Immediately revoke the paired phone?") {
                return Ok(());
            }
            c.revoke()
        }
        23 => {
            c.camera = !c.camera;
            if c.camera
                && !ask(
                    h,
                    "Allow still photos from the paired phone while this Windows session is unlocked? A banner will appear during use.",
                )
            {
                return Ok(());
            }
        }
        26 => {
            let code = VERIFY.take();
            if code.len() == 8
                && c.until > now()
                && PAIR.with_borrow(|p| p.as_ref() == Some(&c.auth))
            {
                fs::write(path("confirm"), code)?
            }
            return Ok(());
        }
        28 => {
            std::process::Command::new(path("../Uninstall.exe")).spawn()?;
            unsafe {
                EndDialog(h, 0);
            }
            return Ok(());
        }
        29 => {
            drop(_lock);
            if ask(
                h,
                "Delete only this Tether relay and revoke the phone? Uninstall afterward. A fresh token is required.",
            ) {
                DELETE.set(true);
                open(100);
                DELETE.set(false)
            }
            return Ok(());
        }
        _ => return Ok(()),
    }
    write(&c)?;
    tick(h, &c);
    Ok(())
}
unsafe extern "system" fn dialog(h: HWND, msg: u32, wp: usize, _: isize) -> isize {
    unsafe {
        let setup = !GetDlgItem(h, 10).is_null();
        match msg {
            WM_INITDIALOG => {
                let icon = LoadIconW(GetModuleHandleW(null()), 1usize as _);
                SendMessageW(h, WM_SETICON, ICON_BIG as _, icon as _);
                if setup {
                    if DELETE.get() {
                        label(h, 1, "Delete relay");
                        if let Ok(c) = read() {
                            label(h, 10, &c.account)
                        }
                    }
                } else {
                    SetTimer(h, 1, 500, None);
                    if let Ok(c) = read() {
                        tick(h, &c)
                    }
                }
                1
            }
            WM_TIMER => {
                if let Ok(c) = read() {
                    tick(h, &c)
                }
                1
            }
            WM_CLOSE | WM_COMMAND => {
                let id = if msg == WM_CLOSE {
                    2
                } else {
                    (wp & 65535) as i32
                };
                if id == 2 {
                    if !setup
                        && PAIR.with_borrow(|p| p.is_some())
                        && read().is_ok_and(|c| c.until != 0)
                    {
                        let _ = manage(h, 27);
                    }
                    EndDialog(h, 1);
                    return 1;
                }
                if setup && id == 1 {
                    let token = text(h, 11);
                    label(h, 11, "");
                    label(h, 12, "Checking Cloudflare...");
                    UpdateWindow(h);
                    match cloud::install(&text(h, 10), &token, DELETE.get()) {
                        Ok(()) => {
                            EndDialog(h, 0);
                        }
                        Err(e) => {
                            let msg = if let Some(http) = e.downcast_ref::<ureq::Error>() {
                                match http {
                                    ureq::Error::StatusCode(429) => {
                                        "Cloudflare limit reached. Try later."
                                    }
                                    _ => {
                                        "Cloudflare request failed. Check account, token and internet."
                                    }
                                }
                            } else {
                                &e.to_string()
                            };
                            label(h, 12, msg);
                        }
                    }
                } else if !setup && manage(h, id).is_err() {
                    MessageBoxW(
                        h,
                        w("Could not update Tether. Check installation.").as_ptr(),
                        w("Tether").as_ptr(),
                        MB_ICONERROR,
                    );
                }
                1
            }
            _ => 0,
        }
    }
}
pub fn open(id: usize) {
    let rc = unsafe {
        DialogBoxParamW(
            GetModuleHandleW(null()),
            id as _,
            null_mut(),
            Some(dialog),
            0,
        )
    };
    if id == 100 && !DELETE.get() {
        std::process::exit(if rc == 0 { 0 } else { 1 })
    }
}
