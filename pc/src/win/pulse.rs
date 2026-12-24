// Demand-only snapshots. No sampler thread, no logs.
use super::*;
use windows_sys::Win32::System::{
    Diagnostics::ToolHelp::*, Performance::*, ProcessStatus::*, SystemInformation::*,
};
fn ticks(x: FILETIME) -> u64 {
    (x.dwHighDateTime as u64) << 32 | x.dwLowDateTime as u64
}
fn counters() -> Option<(u64, u64)> {
    unsafe {
        let mut idle = FILETIME::default();
        let mut kernel = idle;
        let mut user = idle;
        if GetSystemTimes(&mut idle, &mut kernel, &mut user) == 0 {
            return None;
        }
        Some((ticks(idle), ticks(kernel) + ticks(user)))
    }
}
fn net() -> Option<(u64, u64)> {
    unsafe {
        let mut t = null_mut();
        if GetIfTable2(&mut t) != 0 {
            return None;
        }
        let mut rx = 0;
        let mut tx = 0;
        for r in std::slice::from_raw_parts((*t).Table.as_ptr(), (*t).NumEntries as usize) {
            if r.OperStatus == 1 && matches!(r.Type, 6 | 71 | 243 | 244) {
                rx += r.InOctets;
                tx += r.OutOctets
            }
        }
        FreeMibTable(t.cast());
        Some((rx, tx))
    }
}
fn top() -> Vec<Value> {
    let mut out = vec![];
    unsafe {
        let h = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
        if h == INVALID_HANDLE_VALUE {
            return out;
        }
        let mut e = PROCESSENTRY32W::default();
        e.dwSize = size_of_val(&e) as u32;
        let mut ok = Process32FirstW(h, &mut e);
        let mut procs = Vec::new();
        while ok != 0 {
            let p = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, e.th32ProcessID);
            if !p.is_null() {
                let mut mem = PROCESS_MEMORY_COUNTERS::default();
                if K32GetProcessMemoryInfo(p, &mut mem, size_of_val(&mem) as u32) != 0 {
                    let n = e.szExeFile.iter().position(|x| *x == 0).unwrap_or(0);
                    procs.push((
                        mem.WorkingSetSize,
                        String::from_utf16_lossy(&e.szExeFile[..n]),
                    ));
                }
                CloseHandle(p);
            }
            ok = Process32NextW(h, &mut e)
        }
        CloseHandle(h);
        procs.sort_unstable_by(|a, b| b.0.cmp(&a.0));
        for (bytes, name) in procs.into_iter().take(5) {
            out.push(json!({"name":name,"bytes":bytes}))
        }
    }
    out
}
struct Gpu(PDH_HQUERY, PDH_HCOUNTER);
impl Drop for Gpu {
    fn drop(&mut self) {
        unsafe {
            PdhCloseQuery(self.0);
        }
    }
}
impl Gpu {
    fn new() -> Option<Self> {
        unsafe {
            let mut q = null_mut();
            if PdhOpenQueryW(null(), 0, &mut q) != 0 {
                return None;
            }
            let mut g = Self(q, null_mut());
            if PdhAddEnglishCounterW(
                q,
                w(r"\GPU Engine(*)\Utilization Percentage").as_ptr(),
                0,
                &mut g.1,
            ) != 0
            {
                return None;
            }
            Some(g)
        }
    }
    fn read(&self) -> Option<u64> {
        unsafe {
            if PdhCollectQueryData(self.0) != 0 {
                return None;
            }
            let (mut len, mut count) = (0, 0);
            PdhGetFormattedCounterArrayW(self.1, PDH_FMT_DOUBLE, &mut len, &mut count, null_mut());
            if len == 0 || len > 1024 * 1024 {
                return None;
            }
            let mut buf = vec![0u64; (len as usize).div_ceil(8)];
            let ptr = buf.as_mut_ptr().cast::<PDH_FMT_COUNTERVALUE_ITEM_W>();
            if PdhGetFormattedCounterArrayW(self.1, PDH_FMT_DOUBLE, &mut len, &mut count, ptr) != 0
            {
                return None;
            }
            let mut max = None;
            for x in std::slice::from_raw_parts(ptr, count as usize) {
                if x.FmtValue.CStatus <= 1 {
                    let val = x.FmtValue.Anonymous.doubleValue;
                    if val.is_finite() {
                        max = Some(max.unwrap_or(0u64).max(val.round().clamp(0., 100.) as u64))
                    }
                }
            }
            max
        }
    }
}
#[derive(Default)]
pub struct Meter {
    prev: Option<Sample>,
    gpu: Option<Gpu>,
}
struct Sample {
    at: Instant,
    cpu: Option<(u64, u64)>,
    net: Option<(u64, u64)>,
}
impl Meter {
    pub fn expire(&mut self) {
        if self
            .prev
            .as_ref()
            .is_some_and(|p| p.at.elapsed().as_secs() > 6)
        {
            *self = Self::default()
        }
    }
    pub fn snapshot(&mut self) -> Result<Value> {
        if self
            .prev
            .as_ref()
            .is_some_and(|p| p.at.elapsed() < Duration::from_millis(900))
        {
            return Err("rate".into());
        }
        let fresh = self
            .prev
            .as_ref()
            .is_none_or(|p| p.at.elapsed().as_secs() > 8);
        if fresh {
            self.gpu = Gpu::new()
        }
        let mut v = json!({});
        if let Some(g) = &self.gpu {
            if let Some(peak) = g.read() {
                if !fresh {
                    v["gpu"] = json!(peak)
                }
            }
        }
        let t = Sample {
            at: Instant::now(),
            cpu: counters(),
            net: net(),
        };
        if let Some(p) = &self.prev
            && !fresh
        {
            if let (Some((i, k)), Some((j, l))) = (t.cpu, p.cpu)
                && k > l
                && i >= j
            {
                v["cpu"] = json!(
                    (100. - 100. * (i - j) as f64 / (k - l) as f64)
                        .clamp(0., 100.)
                        .round() as u64
                )
            }
            if let (Some((r, w)), Some((a, b))) = (t.net, p.net)
                && r >= a
                && w >= b
            {
                let s = p.at.elapsed().as_secs_f64();
                v["rx"] = json!(((r - a) as f64 / s) as u64);
                v["tx"] = json!(((w - b) as f64 / s) as u64)
            }
        }
        self.prev = Some(t);
        let mut drives = vec![];
        unsafe {
            let mut mem = MEMORYSTATUSEX::default();
            mem.dwLength = size_of_val(&mem) as u32;
            if GlobalMemoryStatusEx(&mut mem) != 0 {
                v["memory"] = json!(mem.ullTotalPhys - mem.ullAvailPhys);
                v["total"] = json!(mem.ullTotalPhys)
            }
            let mask = GetLogicalDrives();
            for i in 0..26 {
                if mask & (1 << i) == 0 {
                    continue;
                }
                let name = format!("{}:", (b'A' + i) as char);
                let p = w(&format!("{name}\\"));
                let (mut free, mut total) = (0, 0);
                if GetDriveTypeW(p.as_ptr()) == 3
                    && GetDiskFreeSpaceExW(p.as_ptr(), null_mut(), &mut total, &mut free) != 0
                {
                    drives.push(json!({"name":name,"free":free,"total":total}))
                }
            }
        }
        v["drives"] = json!(drives);
        v["top"] = json!(top());
        Ok(v)
    }
}
