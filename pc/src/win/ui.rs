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
        if text(h, id) == s {
            return;
        }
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
            "{state}   •   v2.0.0\r\n{}",
            c.host.trim_start_matches("wss://")
        ),
    );
    label(h, 20, if c.paused { "Resume" } else { "Pause" });
    let paired = c.until == 0 && !c.auth.is_empty();
    label(
        h,
        23,
        if c.camera {
            "Turn off photos"
        } else {
            "Allow photos"
        },
    );
    enabled(h, 23, paired);
    label(
        h,
        30,
        if !paired {
            "Pair your phone\r\n\r\nChoose Pair new phone, then scan the QR code in Tether on Android. Check the matching codes on both screens."
        } else if c.paused {
            "Remote access paused\r\n\r\nResume to reconnect. Your pairing and camera preference are saved."
        } else if c.camera {
            "Photos allowed\r\n\r\nOnly an unlocked owner session can take a photo. A banner appears on this PC during each capture."
        } else {
            "Photos off\r\n\r\nStatus and power work before sign-in. Lock requires your Windows session. Allow photos to enable the camera while you are unlocked."
        },
    );
    enabled(h, 21, !c.host.is_empty());
    let pairing = PAIR.with_borrow(|p| p.as_ref() == Some(&c.auth)) && c.until > now();
    unsafe {
        for id in [30, 23] {
            ShowWindow(GetDlgItem(h, id), if pairing { SW_HIDE } else { SW_SHOW });
        }
        for id in [24, 25, 26, 27] {
            ShowWindow(GetDlgItem(h, id), if pairing { SW_SHOW } else { SW_HIDE });
        }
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
                "Scan in Tether • {} s left\r\n\r\nCheck all eight characters on both screens:\r\n\r\n{}",
                c.until.saturating_sub(now()),
                code.to_uppercase()
            ),
        );
    } else if PAIR.take().is_some() {
        bitmap(h, None);
        if paired && !c.camera {
            // Only the management window that showed this invitation offers photos.
            unsafe {
                PostMessageW(h, WM_APP, 0, 0);
            }
        }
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
        23 | 31 => {
            if c.until != 0 || c.auth.is_empty() || (id == 31 && c.camera) {
                return Ok(());
            }
            if !c.camera {
                drop(_lock);
                if !ask(
                    h,
                    "Allow still photos from the paired phone while this Windows session is unlocked? A banner will appear during use.",
                ) {
                    return Ok(());
                }
                let _guard = guard()?;
                let mut latest = read()?;
                if latest.auth == c.auth && latest.until == 0 {
                    latest.camera = true;
                    write(&latest)?;
                    tick(h, &latest);
                }
                return Ok(());
            }
            c.camera = false;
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
const INK: u32 = 0x482410;
const BLUE: u32 = 0xdb4f17;
fn header(h: HWND, setup: bool) {
    unsafe {
        let mut ps = PAINTSTRUCT::default();
        let dc = BeginPaint(h, &mut ps);
        let mut area = RECT {
            left: 0,
            top: 0,
            right: 330,
            bottom: if setup { 98 } else { 87 },
        };
        MapDialogRect(h, &mut area);
        let width = area.right;
        let ht = area.bottom;
        let instance = GetModuleHandleW(null());
        let bmp = LoadBitmapW(instance, 200usize as _);
        let src = CreateCompatibleDC(dc);
        let old = SelectObject(src, bmp);
        let mut info = BITMAP::default();
        GetObjectW(
            bmp,
            std::mem::size_of::<BITMAP>() as _,
            (&mut info as *mut BITMAP).cast(),
        );
        SetStretchBltMode(dc, HALFTONE);
        StretchBlt(
            dc,
            0,
            0,
            width,
            ht,
            src,
            0,
            0,
            info.bmWidth,
            info.bmHeight,
            SRCCOPY,
        );
        SelectObject(src, old);
        DeleteDC(src);
        DeleteObject(bmp);
        let x = width / 20;
        let icon = LoadIconW(instance, 1usize as _);
        DrawIconEx(
            dc,
            x,
            ht * 27 / 100,
            icon,
            ht / 4,
            ht / 4,
            0,
            null_mut(),
            DI_NORMAL,
        );
        SetBkMode(dc, TRANSPARENT as _);
        SetTextColor(dc, INK);
        let sub = if !setup {
            "My PC"
        } else if DELETE.get() {
            "Remove cloud relay"
        } else {
            "Connect to Cloudflare"
        };
        for (s, left, top, size, bold) in [
            ("Tether", x + ht / 3, ht / 4, ht / 4, 700),
            (sub, x, ht * 59 / 100, ht / 8, 500),
        ] {
            let font = CreateFontW(
                -size,
                0,
                0,
                0,
                bold,
                0,
                0,
                0,
                DEFAULT_CHARSET as _,
                0,
                0,
                CLEARTYPE_QUALITY as _,
                0,
                w("Segoe UI").as_ptr(),
            );
            let old = SelectObject(dc, font);
            let t = w(s);
            TextOutW(dc, left, top, t.as_ptr(), (t.len() - 1) as _);
            SelectObject(dc, old);
            DeleteObject(font);
        }
        EndPaint(h, &ps);
    }
}
fn button(item: &windows_sys::Win32::UI::Controls::DRAWITEMSTRUCT) {
    use windows_sys::Win32::UI::Controls::{
        ODS_DISABLED, ODS_FOCUS, ODS_NOFOCUSRECT, ODS_SELECTED,
    };
    unsafe {
        let dc = item.hDC;
        let mut r = item.rcItem;
        let primary = matches!(item.CtlID, 1 | 21 | 26);
        let (bg, fg) = if item.itemState & ODS_DISABLED != 0 {
            (0xf8f6f3, 0x907e70)
        } else if item.itemState & ODS_SELECTED != 0 {
            (0xb04013, 0xffffff)
        } else if primary {
            (BLUE, 0xffffff)
        } else {
            (0xfff3e9, INK)
        };
        FillRect(dc, &r, GetSysColorBrush(COLOR_WINDOW));
        let brush = CreateSolidBrush(bg);
        let saved = SaveDC(dc);
        let font = CreateFontW(
            -(r.bottom - r.top) * 35 / 100,
            0,
            0,
            0,
            if primary { 600 } else { 500 },
            0,
            0,
            0,
            DEFAULT_CHARSET as _,
            0,
            0,
            CLEARTYPE_QUALITY as _,
            0,
            w("Segoe UI").as_ptr(),
        );
        SelectObject(dc, font);
        SelectObject(dc, brush);
        SelectObject(dc, GetStockObject(NULL_PEN));
        let radius = (r.bottom - r.top) / 2;
        RoundRect(dc, r.left, r.top, r.right, r.bottom, radius, radius);
        SetTextColor(dc, fg);
        SetBkMode(dc, TRANSPARENT as _);
        let mut value = [0; 96];
        let count = GetWindowTextW(item.hwndItem, value.as_mut_ptr(), 96);
        DrawTextW(
            dc,
            value.as_mut_ptr(),
            count,
            &mut r,
            DT_SINGLELINE | DT_VCENTER | DT_CENTER,
        );
        if item.itemState & (ODS_FOCUS | ODS_NOFOCUSRECT) == ODS_FOCUS {
            InflateRect(&mut r, -5, -5);
            DrawFocusRect(dc, &r);
        }
        RestoreDC(dc, saved);
        DeleteObject(font);
        DeleteObject(brush);
    }
}

unsafe extern "system" fn dialog(h: HWND, msg: u32, wp: usize, lp: isize) -> isize {
    unsafe {
        let setup = !GetDlgItem(h, 10).is_null();
        match msg {
            WM_PAINT => {
                header(h, setup);
                1
            }
            WM_DRAWITEM if lp != 0 => {
                button(&*(lp as *const windows_sys::Win32::UI::Controls::DRAWITEMSTRUCT));
                1
            }
            WM_CTLCOLORDLG | WM_CTLCOLORSTATIC => {
                SetTextColor(wp as _, INK);
                SetBkColor(wp as _, 0xffffff);
                GetSysColorBrush(COLOR_WINDOW) as _
            }
            WM_APP if !setup => {
                let _ = manage(h, 31);
                1
            }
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
