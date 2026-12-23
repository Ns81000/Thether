use super::*;
use windows::{
    Devices::Enumeration::{DeviceClass, DeviceInformation},
    Foundation::{PropertyType, PropertyValue},
    Graphics::Imaging::*,
    Media::{Capture::*, MediaProperties::ImageEncodingProperties},
    Storage::Streams::*,
    Win32::System::WinRT::{RO_INIT_SINGLETHREADED, RoInitialize, RoUninitialize},
    core::HSTRING,
};
use windows_sys::Win32::Graphics::Gdi::UpdateWindow;

use std::sync::mpsc::{self, RecvTimeoutError};
use windows_future::AsyncStatus;

struct Apartment;
impl Drop for Apartment {
    fn drop(&mut self) {
        unsafe { RoUninitialize() }
    }
}
struct Camera(MediaCapture);
impl Drop for Camera {
    fn drop(&mut self) {
        let _ = self.0.Close();
    }
}

// Camera operations run on the session helper's main UI thread. Pump the STA
// while awaiting WinRT, including the initial consent UI. Never block in join().
fn pump() {
    unsafe {
        let mut msg = MSG::default();
        for _ in 0..32 {
            if PeekMessageW(&mut msg, null_mut(), 0, 0, PM_REMOVE) == 0 {
                break;
            }
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }
    }
}
macro_rules! wait {
    ($operation:expr, $allowed:expr) => {{
        let op = $operation;
        while op.Status()? == AsyncStatus::Started {
            pump();
            if !$allowed() {
                let _ = op.Cancel();
                return Err("interrupted".into());
            }
            thread::sleep(Duration::from_millis(15));
        }
        op.GetResults()?
    }};
}

// The watchdog also covers a driver stuck inside a synchronous call. Restart
// only the original user's idle IPC listener. Never pass a request to it.
fn watch(done: mpsc::Receiver<()>, allowed: impl Fn() -> bool, recover: impl FnOnce()) {
    while let Err(RecvTimeoutError::Timeout) = done.recv_timeout(Duration::from_millis(50)) {
        if !allowed() {
            recover();
            return;
        }
    }
}

fn recover_session() -> ! {
    if let Ok(exe) = std::env::current_exe() {
        if exe
            .file_name()
            .is_some_and(|n| n.eq_ignore_ascii_case("Tether.exe"))
        {
            let _ = std::process::Command::new(exe).arg("session").spawn();
        }
    }
    std::process::exit(1)
}

pub fn execute(
    op: &str,
    id: &str,
    connected: impl Fn() -> bool + Sync,
) -> Result<(Value, Vec<u8>)> {
    let capture = op == "capture";
    let mut window = null_mut();
    if capture {
        unsafe {
            window = CreateWindowExW(
                WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE,
                w("STATIC").as_ptr(),
                w("Tether   •   Remote photo in progress").as_ptr(),
                WS_VISIBLE | WS_POPUP | WS_BORDER | 1 | 0x200,
                24,
                24,
                390,
                64,
                null_mut(),
                null_mut(),
                null_mut(),
                null(),
            );
            if window.is_null() || UpdateWindow(window) == 0 || IsWindowVisible(window) == 0 {
                if !window.is_null() {
                    DestroyWindow(window);
                }
                return Err("indicator".into());
            }
        }
    }
    let start = Instant::now();
    let limit = Duration::from_secs(if capture { 16 } else { 7 });
    let hwnd = window as usize;
    let allowed = || {
        start.elapsed() < limit
            && connected()
            && ipc::active_session()
            && ipc::unlocked()
            && (!capture || unsafe { IsWindowVisible(hwnd as HWND) } != 0)
    };
    let result = thread::scope(|scope| {
        let (tx, rx) = mpsc::channel();
        let monitor = scope.spawn(|| watch(rx, &allowed, || recover_session()));
        let result = take(capture, id, &allowed);
        drop(tx);
        let _ = monitor.join();
        result
    });
    if capture {
        unsafe {
            DestroyWindow(window);
        }
    }
    result
}

fn take(capture: bool, id: &str, allowed: &impl Fn() -> bool) -> Result<(Value, Vec<u8>)> {
    if !allowed() {
        return Err("inactive".into());
    }
    unsafe { RoInitialize(RO_INIT_SINGLETHREADED)? }
    let _apartment = Apartment;
    let devices = wait!(
        DeviceInformation::FindAllAsyncDeviceClass(DeviceClass::VideoCapture)?,
        allowed
    );
    let mut list = vec![];
    let mut selected = None;
    for i in 0..devices.Size()?.min(16) {
        let d = devices.GetAt(i)?;
        let ident = hash(&d.Id()?.to_string());
        list.push(
            json!({"id":ident,"name":d.Name()?.to_string().chars().take(80).collect::<String>()}),
        );
        if ident == id {
            selected = Some(d.Id()?)
        }
    }
    if !capture {
        return Ok((json!({"devices":list}), vec![]));
    }
    let Some(device) = selected else {
        return Ok((json!({"error":"Selected camera missing"}), vec![]));
    };
    let settings = MediaCaptureInitializationSettings::new()?;
    settings.SetVideoDeviceId(&device)?;
    settings.SetStreamingCaptureMode(StreamingCaptureMode::Video)?;
    if !allowed() {
        return Err("inactive".into());
    }
    let camera = Camera(MediaCapture::new()?);
    wait!(camera.0.InitializeWithSettingsAsync(&settings)?, allowed);
    let warm = Instant::now();
    while warm.elapsed() < Duration::from_millis(550) {
        pump();
        if !allowed() {
            return Err("inactive".into());
        }
        thread::sleep(Duration::from_millis(15));
    }
    let source = InMemoryRandomAccessStream::new()?;
    if !allowed() {
        return Err("inactive".into());
    }
    wait!(
        camera
            .0
            .CapturePhotoToStreamAsync(&ImageEncodingProperties::CreateJpeg()?, &source)?,
        allowed
    );
    drop(camera);
    if !allowed() {
        return Err("inactive".into());
    }
    if source.Size()? > 32_000_000 {
        return Err("oversize".into());
    }
    source.Seek(0)?;
    let decoder = wait!(BitmapDecoder::CreateAsync(&source)?, allowed);
    let (width, height) = (
        decoder.OrientedPixelWidth()?,
        decoder.OrientedPixelHeight()?,
    );
    if width == 0 || height == 0 || u64::from(width) * u64::from(height) > 48000000 {
        return Err("dimensions".into());
    }
    let scale = (1280.0 / width as f64).min(720.0 / height as f64).min(1.);
    let tx = BitmapTransform::new()?;
    let swapped = width != decoder.PixelWidth()?;
    tx.SetScaledWidth(((if swapped { height } else { width }) as f64 * scale).round() as u32)?;
    tx.SetScaledHeight(((if swapped { width } else { height }) as f64 * scale).round() as u32)?;
    let bitmap = wait!(
        decoder.GetSoftwareBitmapTransformedAsync(
            BitmapPixelFormat::Bgra8,
            BitmapAlphaMode::Ignore,
            &tx,
            ExifOrientationMode::RespectExifOrientation,
            ColorManagementMode::ColorManageToSRgb,
        )?,
        allowed
    );
    let output = InMemoryRandomAccessStream::new()?;
    let options = BitmapPropertySet::new()?;
    options.Insert(
        &HSTRING::from("ImageQuality"),
        &BitmapTypedValue::Create(&PropertyValue::CreateSingle(0.8)?, PropertyType::Single)?,
    )?;
    let encoder = wait!(
        BitmapEncoder::CreateWithEncodingOptionsAsync(
            BitmapEncoder::JpegEncoderId()?,
            &output,
            &options,
        )?,
        allowed
    );
    encoder.SetSoftwareBitmap(&bitmap)?;
    wait!(encoder.FlushAsync()?, allowed);
    let len = output.Size()?;
    if !(1..=1_000_000).contains(&len) {
        return Err("image limit".into());
    }
    let reader = DataReader::CreateDataReader(&output.GetInputStreamAt(0)?)?;
    wait!(reader.LoadAsync(len as u32)?, allowed);
    let mut data = vec![0; len as usize];
    reader.ReadBytes(&mut data)?;
    if !allowed() {
        return Err("inactive".into());
    }
    Ok((json!({"bytes":len}), data))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn watchdog_replaces_stalled_listener_once_and_disarms_after_success() {
        let mut recoveries = 0;
        let (tx, rx) = mpsc::channel();
        watch(rx, || false, || recoveries += 1);
        drop(tx);
        let (tx, rx) = mpsc::channel();
        drop(tx);
        watch(rx, || false, || recoveries += 1);
        assert_eq!(recoveries, 1);
    }

    #[test]
    fn cancelled_before_opening_never_enumerates_or_captures() {
        for capture in [true, false] {
            assert_eq!(
                take(capture, "", &|| false).unwrap_err().to_string(),
                "inactive"
            );
        }
    }
}
