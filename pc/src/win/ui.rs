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
 static DARK:Cell<bool>=const{Cell::new(false)};
 static MODEL_FONT:Cell<HFONT>=const{Cell::new(null_mut())};
 static STATUS_FONT:Cell<HFONT>=const{Cell::new(null_mut())};
 static PULSE:Cell<Option<Instant>>=const{Cell::new(None)};
 static HOVER:Cell<HWND>=const{Cell::new(null_mut())};
 static STATE:Cell<i32>=const{Cell::new(-1)};
 static CONTACT:Cell<u64>=const{Cell::new(0)};
 static SHOW_PAIR:Cell<bool>=const{Cell::new(false)};
 static INIT:Cell<bool>=const{Cell::new(false)};
 static PAIR:RefCell<Option<String>>=const{RefCell::new(None)};
 static VERIFY:RefCell<String>=const{RefCell::new(String::new())};
 static UPDATE:Cell<bool>=const{Cell::new(false)};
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
    let model = if paired {
        fs::read_to_string(path("phone")).unwrap_or_default()
    } else {
        String::new()
    };
    label(
        h,
        30,
        if !paired {
            "None"
        } else if model.is_empty() {
            "Android phone"
        } else {
            &model
        },
    );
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
            for id in [12, 20, 21, 22, 23, 30, 32] {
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
        40..=45 => {
            if id == 45 {
                drop(_lock);
                UPDATE.set(true);
                open(100);
                UPDATE.set(false);
                return Ok(());
            }
            if c.auth.is_empty() || c.until != 0 || c.paused {
                return Ok(());
            }
            let f = &mut c.features;
            match id {
                40 if !f.folder.is_empty() => {
                    f.folder.clear();
                    f.volumes.clear();
                }
                40 if c.upgraded => {
                    drop(_lock);
                    if !ask(
                        h,
                        "Allow the paired phone to browse and download from the folder you choose, even while locked? Uploads go there without overwriting. Choose a dedicated folder without private keys or credentials.",
                    ) {
                        return Ok(());
                    }
                    let Some(folder) = pick(h) else { return Ok(()) };
                    let drives = super::dropbox::volumes();
                    let share = !drives.is_empty()
                        && ask(
                            h,
                            &format!(
                                "Also allow read-only browsing on these fixed drives while locked? {}\n\nThis includes personal documents accessible to your Windows account. Protected locations are excluded. Choose No for just the selected folder.",
                                drives
                                    .iter()
                                    .map(|v| v.0.as_str())
                                    .collect::<Vec<_>>()
                                    .join(", ")
                            ),
                        );
                    let _guard = guard()?;
                    let mut latest = read()?;
                    if latest.auth == c.auth && !latest.paused && latest.features.folder.is_empty()
                    {
                        latest.features.folder = folder;
                        if share {
                            latest.features.volumes = drives;
                        }
                        write(&latest)?;
                    }
                    return Ok(());
                }
                41 => f.pulse = !f.pulse,
                42 if c.upgraded => {
                    if f.touch
                        || ask(
                            h,
                            "Enable remote keyboard, mouse and cursor previews? Each session must also be approved on this unlocked PC. Press Esc on the PC to stop it.",
                        )
                    {
                        f.touch = !f.touch
                    }
                }
                43 => {
                    if f.guardian
                        || ask(
                            h,
                            "Report failed local sign-ins and unlocks to your paired phone? Requires Windows failure auditing. No passwords or images are recorded.",
                        )
                    {
                        f.guardian = !f.guardian
                    }
                }
                44 => f.awake = !f.awake,
                _ => return Ok(()),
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
// Use RGB for the ribbon bitmap and convert to Windows COLORREF for GDI.
fn bgr(rgb: u32) -> u32 {
    rgb.swap_bytes() >> 8
}
fn tone(day: u32, night: u32) -> u32 {
    if DARK.get() { night } else { day }
}
fn paper() -> u32 {
    tone(0xffffff, 0x121417)
}
fn ink() -> u32 {
    tone(0x101318, 0xf7f8ff)
}
fn blue() -> u32 {
    tone(0x103ff2, 0x98b6ff)
}
fn theme(h: HWND) {
    use windows_sys::Win32::{Graphics::Dwm::*, System::Registry::*};
    unsafe {
        let mut light = 1u32;
        let mut bytes = 4;
        RegGetValueW(
            HKEY_CURRENT_USER,
            w(r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize").as_ptr(),
            w("AppsUseLightTheme").as_ptr(),
            RRF_RT_REG_DWORD,
            null_mut(),
            (&mut light as *mut u32).cast(),
            &mut bytes,
        );
        DARK.set(light == 0);
        let dark = i32::from(DARK.get());
        DwmSetWindowAttribute(
            h,
            DWMWA_USE_IMMERSIVE_DARK_MODE as _,
            (&dark as *const i32).cast(),
            4,
        );
        RedrawWindow(h, null(), null_mut(), RDW_INVALIDATE | RDW_ALLCHILDREN);
    }
}
fn brush(dc: HDC, color: u32) -> HBRUSH {
    unsafe {
        SetDCBrushColor(dc, bgr(color));
        GetStockObject(DC_BRUSH)
    }
}
fn face(height: i32, weight: i32) -> HFONT {
    unsafe {
        CreateFontW(
            -height,
            0,
            0,
            0,
            weight,
            0,
            0,
            0,
            DEFAULT_CHARSET as _,
            0,
            0,
            CLEARTYPE_QUALITY as _,
            0,
            w("Segoe UI").as_ptr(),
        )
    }
}
fn title(dc: HDC, mut area: RECT, text: &str, size: i32, weight: i32, color: u32, align: u32) {
    unsafe {
        let saved = SaveDC(dc);
        let f = face(size, weight);
        SelectObject(dc, f);
        SetTextColor(dc, bgr(color));
        SetBkMode(dc, TRANSPARENT as _);
        DrawTextW(
            dc,
            w(text).as_ptr(),
            -1,
            &mut area,
            align | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS | DT_NOPREFIX,
        );
        RestoreDC(dc, saved);
        DeleteObject(f);
    }
}
fn rect(left: i32, top: i32, right: i32, bottom: i32) -> RECT {
    RECT {
        left,
        top,
        right,
        bottom,
    }
}
fn rounded(dc: HDC, r: RECT, diameter: i32, color: u32) {
    unsafe {
        let saved = SaveDC(dc);
        SelectObject(dc, GetStockObject(NULL_PEN));
        SelectObject(dc, brush(dc, color));
        RoundRect(dc, r.left, r.top, r.right, r.bottom, diameter, diameter);
        RestoreDC(dc, saved);
    }
}
// Antialias the fine lines at the monitor's actual pixel density.
fn ribbon(dc: HDC, r: RECT) {
    use std::f32::consts::PI;
    let width = r.right - r.left;
    let height = r.bottom - r.top;
    if width < 2 || height < 2 {
        return;
    }
    let mut pixels = vec![paper(); (width * height) as usize];
    let pulse = PULSE.get().map_or(0., |t| {
        (PI * (t.elapsed().as_secs_f32() / 0.72).min(1.)).sin()
    });
    let radius = 0.5 + width as f32 / 1150.;
    for x in 0..width {
        let t = x as f32 / (width - 1) as f32;
        let center = 0.78 - 0.50 * t + 0.10 * (2.6 * PI * t + 0.7).sin() - 0.10 * t.powi(3);
        let spread = 0.45 * (1.55 * PI * t + 0.24 * pulse).sin();
        let opacity = (t * 1.5).min(1.) * (0.48 + 0.27 * pulse) * (1. - (t - 0.77).max(0.) * 2.6);
        for i in 0..24 {
            let y = (center + (i as f32 / 23. - 0.5) * spread) * height as f32;
            let reach = radius.ceil() as i32;
            for row in (y as i32 - reach).max(0)..=(y as i32 + reach).min(height - 1) {
                let p = &mut pixels[(row * width + x) as usize];
                let alpha =
                    (opacity * (radius - (row as f32 - y).abs()).clamp(0., 1.) * 255.) as u32;
                let mix = |shift: u32| {
                    (((*p >> shift & 255) * (255 - alpha) + (blue() >> shift & 255) * alpha) / 255)
                        << shift
                };
                *p = mix(16) | mix(8) | mix(0);
            }
        }
    }
    let mut info = BITMAPINFO::default();
    info.bmiHeader = BITMAPINFOHEADER {
        biSize: size_of::<BITMAPINFOHEADER>() as u32,
        biWidth: width,
        biHeight: -height,
        biPlanes: 1,
        biBitCount: 32,
        ..Default::default()
    };
    unsafe {
        SetDIBitsToDevice(
            dc,
            r.left,
            r.top,
            width as _,
            height as _,
            0,
            0,
            0,
            height as _,
            pixels.as_ptr().cast(),
            &info,
            DIB_RGB_COLORS,
        );
    }
}
fn header(h: HWND, setup: bool) {
    unsafe {
        let mut ps = PAINTSTRUCT::default();
        let screen = BeginPaint(h, &mut ps);
        let mut client = RECT::default();
        GetClientRect(h, &mut client);
        let dc = CreateCompatibleDC(screen);
        let image = CreateCompatibleBitmap(screen, client.right, client.bottom);
        let old = SelectObject(dc, image);
        let x = |n: i32| n * client.right / if setup { 338 } else { 390 };
        let y = |n: i32| n * client.bottom / if setup { 304 } else { 305 };
        let area = |l, t, r, b| rect(x(l), y(t), x(r), y(b));
        let stroke = y(1).max(1);
        let muted = tone(0x424c59, 0xbdc6d4);
        let line = |start, end, top| {
            FillRect(
                dc,
                &rect(start, y(top), end, y(top) + stroke),
                brush(dc, tone(0xdadee5, 0x383d46)),
            );
        };
        FillRect(dc, &client, brush(dc, paper()));
        let side = [24, 32, 40, 48, 56, 64, 72, 80, 96, 112]
            .into_iter()
            .min_by_key(|v| (v - y(20)).abs())
            .unwrap();
        let icon = LoadImageW(
            GetModuleHandleW(null()),
            if DARK.get() { 3usize } else { 2usize } as _,
            IMAGE_ICON,
            side,
            side,
            0,
        );
        DrawIconEx(
            dc,
            x(17),
            y(18) - side / 2,
            icon,
            side,
            side,
            0,
            null_mut(),
            DI_NORMAL,
        );
        DestroyIcon(icon);
        title(
            dc,
            rect(x(22) + side, 0, x(154), y(36)),
            "Tether",
            y(15),
            700,
            ink(),
            DT_LEFT,
        );
        line(0, client.right, 36);
        if setup {
            ribbon(dc, area(185, 37, 338, 84));
            title(
                dc,
                area(18, 41, 221, 82),
                if UPDATE.get() {
                    "Upgrade relay"
                } else if DELETE.get() {
                    "Delete relay"
                } else {
                    "Set up your relay"
                },
                y(20),
                700,
                ink(),
                DT_LEFT,
            );
        } else {
            let pairing = SHOW_PAIR.get();
            ribbon(dc, area(180, 37, 390, if pairing { 103 } else { 134 }));
            let name = if pairing {
                "Pair phone".to_owned()
            } else {
                device_name()
            };
            let size = if name.chars().count() > 15 {
                17
            } else if name.chars().count() > 10 {
                21
            } else {
                27
            };
            title(
                dc,
                area(17, 49, 260, 90),
                &name,
                y(size),
                700,
                ink(),
                DT_LEFT,
            );
            if !pairing {
                rounded(
                    dc,
                    area(18, 97, 25, 104),
                    y(8),
                    match STATE.get() {
                        2 => tone(0x09ba68, 0x4ade96),
                        1 => 0xe69720,
                        _ => 0x929ba6,
                    },
                );
                line(x(17), x(373), 136);
                title(
                    dc,
                    area(17, 141, 202, 160),
                    "Paired phone",
                    y(10),
                    400,
                    muted,
                    DT_LEFT,
                );
                let mut phone = area(20, 166, 32, 184);
                rounded(dc, phone, y(4), ink());
                InflateRect(&mut phone, -stroke, -stroke);
                rounded(dc, phone, y(3), paper());
                rounded(dc, area(24, 181, 28, 182), stroke, ink());
                line(x(17), x(373), 198);
                title(
                    dc,
                    area(18, 205, 260, 225),
                    "Camera access",
                    y(14),
                    650,
                    ink(),
                    DT_LEFT,
                );
                title(
                    dc,
                    area(18, 224, 320, 241),
                    "Allow photos while this PC is unlocked",
                    y(10),
                    400,
                    muted,
                    DT_LEFT,
                );
                line(x(17), x(373), 248);
            }
        }
        BitBlt(screen, 0, 0, client.right, client.bottom, dc, 0, 0, SRCCOPY);
        SelectObject(dc, old);
        DeleteObject(image);
        DeleteDC(dc);
        EndPaint(h, &ps);
    }
}
fn gear(dc: HDC, x: i32, y: i32, r: i32, color: u32) {
    unsafe {
        let saved = SaveDC(dc);
        let pen = CreatePen(PS_SOLID, (r / 5).max(1), bgr(color));
        SelectObject(dc, pen);
        SelectObject(dc, GetStockObject(NULL_BRUSH));
        for d in [r * 3 / 4, r / 3] {
            Ellipse(dc, x - d, y - d, x + d + 1, y + d + 1);
        }
        for i in 0..8 {
            let a = i as f32 * std::f32::consts::FRAC_PI_4;
            let dx = (a.cos() * r as f32).round() as i32;
            let dy = (a.sin() * r as f32).round() as i32;
            MoveToEx(dc, x + dx * 3 / 4, y + dy * 3 / 4, null_mut());
            LineTo(dc, x + dx, y + dy);
        }
        RestoreDC(dc, saved);
        DeleteObject(pen);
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
        let id = item.CtlID;
        let disabled = item.itemState & ODS_DISABLED != 0;
        let pressed = !disabled && item.itemState & ODS_SELECTED != 0;
        let hot = !disabled && HOVER.get() == item.hwndItem;
        let mut value = [0; 96];
        let count = GetWindowTextW(item.hwndItem, value.as_mut_ptr(), 96);
        let label = String::from_utf16_lossy(&value[..count as usize]);
        let primary = matches!(id, 1 | 21 | 26);
        let stroke = (r.bottom / 27).max(1);
        let muted = tone(0x858d9a, 0x858e9b);
        let active = if pressed {
            tone(0x06259c, 0x679aff)
        } else if hot {
            tone(0x0933ca, 0xb0ccff)
        } else {
            blue()
        };
        let surface = if pressed {
            tone(0xd9e4ff, 0x344360)
        } else if hot {
            tone(0xf0f5ff, 0x262f40)
        } else {
            paper()
        };
        FillRect(dc, &r, brush(dc, paper()));
        if id == 23 {
            let on = label.starts_with("Turn");
            let d = r.bottom * 46 / 100;
            let y = (r.bottom - d) / 2;
            let right = r.right - stroke * 2;
            let color = if disabled {
                muted
            } else if on {
                active
            } else if hot {
                tone(0x515e70, 0x71829b)
            } else {
                tone(0x949dab, 0x576272)
            };
            rounded(dc, rect(right - 2 * d, y, right, y + d), d, color);
            let x = if on { right - d } else { right - 2 * d };
            let mut knob = rect(x, y, x + d, y + d);
            let inset = (d / 7).max(2);
            InflateRect(&mut knob, -inset, -inset);
            rounded(
                dc,
                knob,
                d,
                if DARK.get() && on { paper() } else { 0xffffff },
            );
        } else {
            let flat = matches!(id, 22 | 32);
            let radius = r.bottom / 3;
            let color = if disabled {
                muted
            } else if primary {
                paper()
            } else if id == 22 {
                tone(0xc42123, 0xff9b94)
            } else {
                ink()
            };
            if primary {
                rounded(
                    dc,
                    r,
                    radius,
                    if disabled {
                        tone(0xe5e9ef, 0x313745)
                    } else {
                        active
                    },
                );
            } else {
                if !flat {
                    rounded(
                        dc,
                        r,
                        radius,
                        if hot {
                            blue()
                        } else {
                            tone(0xadb5c2, 0x626c7a)
                        },
                    );
                    InflateRect(&mut r, -stroke, -stroke);
                }
                rounded(dc, r, radius, surface);
            }
            if pressed {
                OffsetRect(&mut r, 0, stroke);
            }
            if id == 32 {
                gear(dc, r.bottom * 2 / 5, r.bottom / 2, r.bottom / 5, color);
                r.left += r.bottom * 2 / 3;
            }
            title(
                dc,
                r,
                &label,
                if id == 20 {
                    r.bottom * 34 / 100
                } else {
                    r.bottom / 3
                },
                500,
                color,
                DT_CENTER,
            );
        }
        if item.itemState & ODS_FOCUS != 0 && item.itemState & ODS_NOFOCUSRECT == 0 {
            let mut focus = item.rcItem;
            InflateRect(&mut focus, -stroke * 3, -stroke * 3);
            DrawFocusRect(dc, &focus);
        }
        RestoreDC(dc, saved);
    }
}
fn pick(h: HWND) -> Option<String> {
    use windows_sys::Win32::{System::Com::*, UI::Shell::*};
    unsafe {
        let ok = CoInitializeEx(null(), COINIT_APARTMENTTHREADED as u32);
        if ok < 0 {
            return None;
        }
        let title = w("Tether Drop • Choose your shared folder");
        let mut info = BROWSEINFOW::default();
        info.hwndOwner = h;
        info.lpszTitle = title.as_ptr();
        info.ulFlags = BIF_RETURNONLYFSDIRS | BIF_NEWDIALOGSTYLE;
        let ptr = SHBrowseForFolderW(&info);
        let mut buf = [0u16; 260];
        let done = !ptr.is_null() && SHGetPathFromIDListW(ptr, buf.as_mut_ptr()) != 0;
        CoTaskMemFree(ptr.cast());
        CoUninitialize();
        if done {
            let dir = String::from_utf16(&buf[..buf.iter().position(|x| *x == 0)?]).ok()?;
            if super::dropbox::root_ok(std::path::Path::new(&dir)) {
                return Some(dir);
            }
            MessageBoxW(
                h,
                w("Choose a local folder on a fixed drive, outside system and program folders.")
                    .as_ptr(),
                w("Tether Drop").as_ptr(),
                MB_ICONWARNING,
            );
        }
        None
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
        if !c.upgraded && !c.host.is_empty() {
            AppendMenuW(
                menu,
                MF_STRING,
                45,
                w("Upgrade relay for Drop and Touch…").as_ptr(),
            );
        }
        for (id, label, on) in [
            (40, "Tether Drop…", !c.features.folder.is_empty()),
            (41, "Pulse", c.features.pulse),
            (42, "Touch and Peek", c.features.touch),
            (43, "Guardian alerts", c.features.guardian),
            (44, "Never sleep", c.features.awake),
        ] {
            let disabled = c.paused
                || c.auth.is_empty()
                || c.until != 0
                || (!c.upgraded && matches!(id, 40 | 42));
            AppendMenuW(
                menu,
                MF_STRING | if on { MF_CHECKED } else { 0 } | if disabled { MF_GRAYED } else { 0 },
                id,
                w(label).as_ptr(),
            );
        }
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
            TPM_RETURNCMD | TPM_LEFTALIGN,
            r.left,
            r.bottom,
            0,
            h,
            null(),
        );
        DestroyMenu(menu);
        if matches!(id, 28 | 29 | 40..=45) {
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
            WM_CTLCOLORDLG | WM_CTLCOLORSTATIC | WM_CTLCOLOREDIT => {
                SetTextColor(wp as _, bgr(ink()));
                SetBkColor(wp as _, bgr(paper()));
                brush(wp as _, paper()) as _
            }
            WM_DESTROY if !setup => {
                for f in [
                    STATUS_FONT.replace(null_mut()),
                    MODEL_FONT.replace(null_mut()),
                ] {
                    if !f.is_null() {
                        DeleteObject(f);
                    }
                }
                0
            }
            WM_APP if !setup => {
                let _ = manage(h, 31);
                1
            }
            WM_SETTINGCHANGE => {
                theme(h);
                0
            }
            WM_INITDIALOG => {
                theme(h);
                let icon = LoadIconW(GetModuleHandleW(null()), 1usize as _);
                SendMessageW(h, WM_SETICON, ICON_BIG as _, icon as _);
                if setup {
                    if DELETE.get() || UPDATE.get() {
                        label(
                            h,
                            1,
                            if UPDATE.get() {
                                "Upgrade relay"
                            } else {
                                "Delete relay"
                            },
                        );
                        if let Ok(c) = read() {
                            label(h, 10, &c.account)
                        }
                    }
                } else {
                    let mut area = rect(0, 0, 0, 11);
                    MapDialogRect(h, &mut area);
                    STATUS_FONT.set(face(area.bottom, 400));
                    MODEL_FONT.set(face(area.bottom * 14 / 11, 650));
                    SendDlgItemMessageW(h, 12, WM_SETFONT, STATUS_FONT.get() as _, 0);
                    SendDlgItemMessageW(h, 30, WM_SETFONT, MODEL_FONT.get() as _, 0);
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
                let mut r = rect(132, 36, 390, 135);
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
                    match if UPDATE.get() {
                        cloud::upgrade(&text(h, 10), &token)
                    } else {
                        cloud::install(&text(h, 10), &token, DELETE.get())
                    } {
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
    if id == 100 && !DELETE.get() && !UPDATE.get() {
        std::process::exit(if rc == 0 { 0 } else { 1 })
    }
}
