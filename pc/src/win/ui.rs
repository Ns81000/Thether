use super::*;
use std::cell::Cell;
use std::cell::RefCell;
use windows_sys::Win32::{
    Graphics::Gdi::*,
    System::LibraryLoader::GetModuleHandleW,
    UI::{
        HiDpi::{DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2, SetThreadDpiAwarenessContext},
        Input::KeyboardAndMouse::EnableWindow,
    },
};
thread_local! {
 static STATUS_FONT:Cell<HFONT>=const{Cell::new(null_mut())};
 static PULSE:Cell<Option<Instant>>=const{Cell::new(None)};
 static HOVER:Cell<HWND>=const{Cell::new(null_mut())};
 static STATE:Cell<i32>=const{Cell::new(-1)};
 static CONTACT:Cell<u64>=const{Cell::new(0)};
 static SHOW_PAIR:Cell<bool>=const{Cell::new(false)};
 static INIT:Cell<bool>=const{Cell::new(false)};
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
    let contact = fs::read_to_string(path("contact"))
        .ok()
        .and_then(|v| v.parse::<u64>().ok())
        .unwrap_or_default();
    let live = now().abs_diff(contact) < 60;
    let paired = c.until == 0 && !c.auth.is_empty();
    let pairing = PAIR.with_borrow(|p| p.as_ref() == Some(&c.auth)) && c.until > now();
    let (state, color) = if c.paused {
        ("Paused", 0)
    } else if c.until > now() {
        ("Pairing", 1)
    } else if !paired {
        ("No phone paired", 0)
    } else if !live {
        ("Waiting for relay", 0)
    } else if path("phone").exists() {
        ("Phone connected", 2)
    } else {
        ("Relay online · Phone away", 1)
    };
    label(h, 12, state);
    let pause = if c.paused {
        "Resume connection"
    } else {
        "Pause connection"
    };
    label(h, 20, pause);
    label(h, 30, pause);
    label(
        h,
        21,
        if paired {
            "Replace phone"
        } else {
            "Pair phone"
        },
    );
    label(
        h,
        23,
        if c.camera {
            "Turn off photos"
        } else {
            "Allow photos"
        },
    );
    enabled(h, 21, !c.host.is_empty());
    enabled(h, 20, paired || c.paused);
    enabled(h, 23, paired);
    enabled(h, 22, paired);
    let changed = STATE.replace(color) != color;
    let visible = SHOW_PAIR.replace(pairing) != pairing;
    let heartbeat = CONTACT.replace(contact) != contact;
    unsafe {
        if visible || !INIT.replace(true) {
            for id in [20, 21, 22, 23, 30, 32] {
                ShowWindow(GetDlgItem(h, id), if pairing { SW_HIDE } else { SW_SHOW });
            }
            for id in [24, 25, 26, 27] {
                ShowWindow(GetDlgItem(h, id), if pairing { SW_SHOW } else { SW_HIDE });
            }
        }
        if changed || visible || heartbeat {
            let mut animate = 0i32;
            if IsIconic(h) == 0
                && color == 2
                && SystemParametersInfoW(
                    SPI_GETCLIENTAREAANIMATION,
                    0,
                    (&mut animate as *mut i32).cast(),
                    0,
                ) != 0
                && animate != 0
            {
                PULSE.set(Some(Instant::now()));
                SetTimer(h, 2, 32, None);
            } else {
                PULSE.set(None);
                KillTimer(h, 2);
            }
            InvalidateRect(h, null(), 0);
        }
    }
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
// Windows COLORREF values are BGR. Match the backing material of the atlas.
const PAPER: u32 = 0xedf0f4;
const INK: u32 = 0x3d1e11;
const GREEN: u32 = 0x92cd0a;
const GRAY: u32 = 0x938f8d;

fn brush(dc: HDC) -> HBRUSH {
    unsafe {
        SetDCBrushColor(dc, PAPER);
        GetStockObject(DC_BRUSH)
    }
}
fn font(dc: HDC, height: i32, bold: bool, color: u32) -> HFONT {
    unsafe {
        let f = CreateFontW(
            -height,
            0,
            0,
            0,
            if bold { 650 } else { 500 },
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
        SelectObject(dc, f);
        SetTextColor(dc, color);
        SetBkMode(dc, TRANSPARENT as _);
        f
    }
}
fn sprite(dc: HDC, id: usize, dest: RECT, src: (i32, i32, i32, i32)) {
    unsafe {
        let bmp = LoadBitmapW(GetModuleHandleW(null()), id as _);
        if bmp.is_null() {
            return;
        }
        let tmp = CreateCompatibleDC(dc);
        let old = SelectObject(tmp, bmp);
        let (x, y, width, height) = src;
        SetStretchBltMode(dc, HALFTONE);
        SetBrushOrgEx(dc, 0, 0, null_mut());
        StretchBlt(
            dc,
            dest.left,
            dest.top,
            dest.right - dest.left,
            dest.bottom - dest.top,
            tmp,
            x,
            y,
            width,
            height,
            SRCCOPY,
        );
        SelectObject(tmp, old);
        DeleteDC(tmp);
        DeleteObject(bmp);
    }
}
fn lamp(dc: HDC, x: i32, y: i32, r: i32, color: u32) {
    unsafe {
        let saved = SaveDC(dc);
        SelectObject(dc, GetStockObject(NULL_PEN));
        SelectObject(dc, GetStockObject(DC_BRUSH));
        for (a, c) in [(r + 1, 0xa39990), (r, color), (r / 3, 0xffffff)] {
            SetDCBrushColor(dc, c);
            Ellipse(dc, x - a, y - a, x + a + 1, y + a + 1);
        }
        RestoreDC(dc, saved);
    }
}
fn header(h: HWND, setup: bool) {
    unsafe {
        let mut ps = PAINTSTRUCT::default();
        let target = BeginPaint(h, &mut ps);
        let mut area = RECT::default();
        GetClientRect(h, &mut area);
        let (width, height) = (area.right, area.bottom);
        let dc = CreateCompatibleDC(target);
        let buffer = CreateCompatibleBitmap(target, width, height);
        let old = SelectObject(dc, buffer);
        FillRect(dc, &area, brush(dc));
        let x = |n: i32| width * n / if setup { 338 } else { 390 };
        let y = |n: i32| height * n / if setup { 304 } else { 305 };
        let bounds = |l, t, r, b| RECT {
            left: x(l),
            top: y(t),
            right: x(r),
            bottom: y(b),
        };
        let desired = y(23);
        let side = [24, 32, 40, 48, 56, 64, 72, 80, 96, 112, 128, 160]
            .into_iter()
            .min_by_key(|px| (desired - px).abs())
            .unwrap();
        let icon = LoadImageW(
            GetModuleHandleW(null()),
            1usize as _,
            IMAGE_ICON,
            side,
            side,
            0,
        );
        if !icon.is_null() {
            DrawIconEx(
                dc,
                x(17),
                y(23) - side / 2,
                icon,
                side,
                side,
                0,
                null_mut(),
                DI_NORMAL,
            );
            DestroyIcon(icon);
        }
        let rule = CreateSolidBrush(0xd3ceca);
        FillRect(dc, &bounds(0, 45, 390, 46), rule);
        DeleteObject(rule);
        let title = if setup {
            if DELETE.get() {
                "Remove cloud relay"
            } else {
                "Connect to Cloudflare"
            }
        } else if SHOW_PAIR.get() {
            "Pair"
        } else {
            "My PC"
        };
        for (s, left, top, size) in [("Tether", 45, 12, 18), (title, 17, 51, 22)] {
            let saved = SaveDC(dc);
            let f = font(dc, y(size), true, INK);
            let t = w(s);
            TextOutW(dc, x(left), y(top), t.as_ptr(), (t.len() - 1) as _);
            RestoreDC(dc, saved);
            DeleteObject(f);
        }
        if !setup && !SHOW_PAIR.get() {
            sprite(dc, 200, bounds(0, 81, 390, 247), (0, 0, 1170, 480));
            let light = match STATE.get() {
                2 => GREEN,
                1 => 0x18abf9,
                _ => GRAY,
            };
            lamp(dc, x(96), y(66), y(4), light);
            lamp(dc, x(122), y(175), y(3), light);
            if let Some(start) = PULSE.get() {
                let t = start.elapsed().as_secs_f32() / 0.72;
                if t < 1. {
                    // Follow the left-hand bend into the switch on each live contact.
                    let a = 1. - t;
                    let u = 160. + 124. * (3. * a * t * t + t * t * t);
                    let v = 231. * a * a * a
                        + 330. * 3. * a * a * t
                        + 280. * 3. * a * t * t
                        + 226. * t * t * t;
                    lamp(
                        dc,
                        x((u / 2.) as _),
                        y(81 + (v * 166. / 320.) as i32),
                        y(3),
                        0xffffcf,
                    );
                }
            }
        }
        BitBlt(target, 0, 0, width, height, dc, 0, 0, SRCCOPY);
        SelectObject(dc, old);
        DeleteObject(buffer);
        DeleteDC(dc);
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
        let saved = SaveDC(dc);
        FillRect(dc, &r, brush(dc));
        let id = item.CtlID;
        let disabled = item.itemState & ODS_DISABLED != 0;
        let mut value = [0; 96];
        let count = GetWindowTextW(item.hwndItem, value.as_mut_ptr(), 96);
        let label = String::from_utf16_lossy(&value[..count as usize]);
        let primary = matches!(id, 1 | 21 | 26);
        let pressed = item.itemState & ODS_SELECTED != 0;
        if pressed && id == 20 {
            OffsetRect(&mut r, 0, 2);
        } else if pressed {
            InflateRect(&mut r, -2, -3);
            OffsetRect(&mut r, 0, 3);
        } else if item.hwndItem == HOVER.get() && !disabled && id != 20 {
            OffsetRect(&mut r, 0, -2);
        }
        // All coordinates are in the 1.5x source sheet. Windows provides each
        // control's current DPI-adjusted destination rectangle and keyboard state.
        let source = match id {
            32 => (114, 570, 153, 141),
            20 => (
                24,
                if label.starts_with("Resume") || disabled {
                    288
                } else {
                    423
                },
                333,
                135,
            ),
            23 => (
                0,
                if label.starts_with("Turn") { 855 } else { 711 },
                381,
                144,
            ),
            2 | 27 => (0, 1002, 381, 129),
            1 | 26 => (0, 1131, 381, 129),
            21 => (0, 144, 381, 144),
            _ => (0, 0, 381, 144),
        };
        sprite(dc, 201, r, source);
        if id != 32 && id != 20 {
            let height = r.bottom - r.top;
            let px = (height / 5).min((r.right - r.left) / 10);
            let f = font(
                dc,
                px,
                true,
                if disabled {
                    0x837a72
                } else if primary {
                    0xffffff
                } else {
                    INK
                },
            );
            let mut content = if id == 23 { w("Photos") } else { w(&label) };
            if id == 23 {
                r.right -= (r.right - r.left) * 41 / 100;
            }
            OffsetRect(&mut r, 0, -height / 10);
            DrawTextW(
                dc,
                content.as_mut_ptr(),
                -1,
                &mut r,
                DT_SINGLELINE | DT_VCENTER | DT_CENTER,
            );
            RestoreDC(dc, saved);
            DeleteObject(f);
        } else {
            RestoreDC(dc, saved);
        }
        if item.itemState & (ODS_FOCUS | ODS_NOFOCUSRECT) == ODS_FOCUS {
            let mut focus = item.rcItem;
            InflateRect(&mut focus, -4, -4);
            DrawFocusRect(dc, &focus);
        }
    }
}
fn settings(h: HWND) {
    unsafe {
        let Ok(c) = read() else { return };
        let menu = CreatePopupMenu();
        if menu.is_null() {
            return;
        }
        AppendMenuW(
            menu,
            MF_STRING | MF_GRAYED,
            0,
            w(concat!("Tether ", env!("CARGO_PKG_VERSION"))).as_ptr(),
        );
        AppendMenuW(
            menu,
            MF_STRING | MF_GRAYED,
            0,
            w(c.host.trim_start_matches("wss://")).as_ptr(),
        );
        AppendMenuW(menu, MF_SEPARATOR, 0, null());
        AppendMenuW(
            menu,
            MF_STRING | if c.host.is_empty() { MF_GRAYED } else { 0 },
            29,
            w("Delete relay…").as_ptr(),
        );
        AppendMenuW(menu, MF_STRING, 28, w("Uninstall Tether…").as_ptr());
        let mut r = RECT::default();
        GetWindowRect(GetDlgItem(h, 32), &mut r);
        let id = TrackPopupMenu(
            menu,
            TPM_RETURNCMD | TPM_RIGHTALIGN,
            r.right,
            r.bottom,
            0,
            h,
            null(),
        );
        DestroyMenu(menu);
        if matches!(id, 28 | 29) {
            PostMessageW(h, WM_COMMAND, id as _, 0);
        }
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
                SetBkColor(wp as _, PAPER);
                brush(wp as _) as _
            }
            WM_DESTROY if !setup => {
                let f = STATUS_FONT.replace(null_mut());
                if !f.is_null() {
                    DeleteObject(f);
                }
                0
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
                    let mut area = RECT {
                        left: 0,
                        top: 0,
                        right: 0,
                        bottom: 11,
                    };
                    MapDialogRect(h, &mut area);
                    let f = CreateFontW(
                        -area.bottom,
                        0,
                        0,
                        0,
                        500,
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
                    STATUS_FONT.set(f);
                    for id in [12, 30] {
                        SendDlgItemMessageW(h, id, WM_SETFONT, f as _, 0);
                    }
                    SetTimer(h, 1, 500, None);
                    if let Ok(c) = read() {
                        tick(h, &c)
                    }
                }
                1
            }
            WM_ERASEBKGND => 1,
            WM_SETCURSOR => {
                let ctrl = wp as HWND;
                let prev = HOVER.replace(ctrl);
                if prev != ctrl {
                    if !prev.is_null() && GetParent(prev) == h {
                        InvalidateRect(prev, null(), 0);
                    }
                    if GetParent(ctrl) == h {
                        InvalidateRect(ctrl, null(), 0);
                    }
                }
                0
            }
            WM_TIMER if wp == 2 => {
                if PULSE.get().is_none_or(|t| t.elapsed().as_millis() >= 720) {
                    PULSE.set(None);
                    KillTimer(h, 2);
                }
                let mut r = RECT {
                    left: 75,
                    top: 183,
                    right: 169,
                    bottom: 246,
                };
                MapDialogRect(h, &mut r);
                InvalidateRect(h, &r, 0);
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
                if id == 32 && !setup {
                    settings(h);
                    return 1;
                }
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
        // Let Windows scale the dialog controls on each monitor instead of
        // stretching a bitmap of the entire window. Only change the UI thread.
        let previous = SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let result = DialogBoxParamW(
            GetModuleHandleW(null()),
            id as _,
            null_mut(),
            Some(dialog),
            0,
        );
        if !previous.is_null() {
            SetThreadDpiAwarenessContext(previous);
        }
        result
    };
    if id == 100 && !DELETE.get() {
        std::process::exit(if rc == 0 { 0 } else { 1 })
    }
}
