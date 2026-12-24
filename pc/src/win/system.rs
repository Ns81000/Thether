use super::*;
use std::sync::atomic::AtomicU64;
use windows_sys::Win32::System::EventLog::*;
pub static AWAKE: AtomicBool = AtomicBool::new(false);
static WATCH: AtomicU64 = AtomicU64::new(0);
use windows_sys::Win32::Security::Cryptography::*;
static EVENTS: std::sync::Mutex<Vec<u64>> = std::sync::Mutex::new(Vec::new());
fn protect(mut input: Vec<u8>, encode: bool) -> Result<Vec<u8>> {
    let data = CRYPT_INTEGER_BLOB {
        cbData: input.len() as u32,
        pbData: input.as_mut_ptr(),
    };
    let mut out = CRYPT_INTEGER_BLOB::default();
    unsafe {
        let flags = CRYPTPROTECT_UI_FORBIDDEN;
        check(if encode {
            CryptProtectData(&data, null(), null(), null(), null(), flags, &mut out)
        } else {
            CryptUnprotectData(&data, null_mut(), null(), null(), null(), flags, &mut out)
        })?;
        if out.pbData.is_null() {
            return Err("empty".into());
        }
        let bytes = std::slice::from_raw_parts(out.pbData, out.cbData as usize).to_vec();
        LocalFree(out.pbData.cast());
        Ok(bytes)
    }
}
fn saved(id: u64) -> Result<Vec<u64>> {
    let data = protect(fs::read(path("failed-login"))?, false)?;
    let (owner, events): (u64, Vec<u64>) = serde_json::from_slice(&data)?;
    if owner != id || events.len() > 8 {
        return Err("stale".into());
    }
    Ok(events)
}
fn record(id: u64) -> Result<()> {
    let mut entries = EVENTS.lock().map_err(|_| "state")?;
    if WATCH.load(SeqCst) != id {
        return Ok(());
    }
    entries.insert(0, now());
    entries.truncate(8);
    fs::write(
        path("failed-login"),
        protect(serde_json::to_vec(&(id, &*entries))?, true)?,
    )?;
    Ok(())
}

static FAILED: AtomicBool = AtomicBool::new(false);
unsafe extern "system" fn event(action: i32, context: *const core::ffi::c_void, _: isize) -> u32 {
    let id = context as u64;
    if id != 0 && WATCH.load(SeqCst) == id {
        if action == EvtSubscribeActionDeliver {
            if record(id).is_err() {
                FAILED.store(true, SeqCst)
            }
        } else {
            FAILED.store(true, SeqCst)
        }
    }
    0
}
pub fn report(v: &mut Value) {
    v["awake"] = json!(AWAKE.load(SeqCst));
    v["guardianError"] = json!(FAILED.load(SeqCst));
    if v["guardian"] == true
        && let Ok(entries) = EVENTS.lock()
    {
        v["failures"] = json!(*entries)
    }
}
// Run on the long-lived service thread, independent of network reconnects.
#[derive(Default)]
pub struct Settings {
    subscription: isize,
    watch: u64,
}
impl Settings {
    pub fn update(&mut self, c: Option<&Config>) {
        let enabled = c.filter(|c| c.until == 0 && !c.auth.is_empty());
        let awake = enabled.is_some_and(|c| c.features.awake);
        if awake != AWAKE.load(SeqCst)
            && unsafe {
                SetThreadExecutionState(ES_CONTINUOUS | if awake { ES_SYSTEM_REQUIRED } else { 0 })
            } != 0
        {
            AWAKE.store(awake, SeqCst);
        }
        let id = enabled
            .filter(|c| c.features.guardian && !c.paused)
            .map(|c| u64::from_str_radix(&hash(&c.auth)[..16], 16).unwrap_or(0))
            .unwrap_or(0);
        if id == self.watch {
            return;
        }
        WATCH.store(0, SeqCst);
        if self.subscription != 0 {
            unsafe {
                EvtClose(self.subscription);
            }
            self.subscription = 0
        }
        self.watch = id;
        if let Ok(mut entries) = EVENTS.lock() {
            entries.clear()
        }
        FAILED.store(false, SeqCst);
        if id == 0 {
            // Keep offline evidence across service restarts. An explicit revocation clears it.
            if c.is_some() {
                let _ = fs::remove_file(path("failed-login"));
            }
            return;
        }
        if let Ok(mut entries) = EVENTS.lock() {
            *entries = saved(id).unwrap_or_default()
        }
        let expr = w(
            "*[System[EventID=4625] and EventData[(Data[@Name='LogonType']='2' or Data[@Name='LogonType']='7' or Data[@Name='LogonType']='11')]]",
        );
        WATCH.store(id, SeqCst);
        self.subscription = unsafe {
            EvtSubscribe(
                0,
                null_mut(),
                w("Security").as_ptr(),
                expr.as_ptr(),
                0,
                id as _,
                Some(event),
                EvtSubscribeToFutureEvents,
            )
        };
        FAILED.store(self.subscription == 0, SeqCst);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn journal_round_trip() {
        let fixture = b"synthetic event".to_vec();
        let sealed = protect(fixture.clone(), true).unwrap();
        assert_ne!(sealed, fixture);
        assert_eq!(protect(sealed, false).unwrap(), fixture);
    }
}
