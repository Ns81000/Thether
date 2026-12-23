#![cfg_attr(all(windows, not(test)), windows_subsystem = "windows")]
mod channel;
#[cfg(windows)]
mod win;
#[cfg(windows)]
fn main() {
    win::main()
}
#[cfg(not(windows))]
fn main() {
    panic!("Windows 11 required")
}
