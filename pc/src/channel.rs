use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
use std::{
    io::ErrorKind,
    net::{TcpStream, ToSocketAddrs},
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};
use subtle::ConstantTimeEq;
use tungstenite::{Message, WebSocket, client::IntoClientRequest, stream::MaybeTlsStream};

pub type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;
pub fn now() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}
pub fn key() -> String {
    let mut b = [0; 32];
    getrandom::fill(&mut b).expect("OS random");
    hex::encode(b)
}
pub fn hash(s: &str) -> String {
    hex::encode(Sha256::digest(s.as_bytes()))
}
const PATTERN: &str = "Noise_NK_25519_ChaChaPoly_SHA256";
#[derive(Serialize, Deserialize, Clone)]
pub struct Config {
    #[serde(default)]
    pub features: Features,
    #[serde(default)]
    pub upgraded: bool,
    pub host: String,
    pub pc: String,
    pub relay: String,
    pub private: String,
    pub public: String,
    pub auth: String,
    pub until: u64,
    pub paused: bool,
    pub camera: bool,
    pub owner: String,
    pub account: String,
    pub selected: String,
}
#[derive(Serialize, Deserialize, Default, Clone, PartialEq, Eq)]
#[serde(default)]
pub struct Features {
    pub pulse: bool,
    pub awake: bool,
    pub folder: String,
    pub volumes: Vec<(String, u32)>,
}
impl Features {
    pub fn allows(&self, op: &str, upgraded: bool) -> bool {
        match op {
            "awake-on" | "awake-off" | "display-off" => true,
            "pulse" => self.pulse,
            "files" => upgraded && !self.folder.is_empty(),
            _ => false,
        }
    }
}
impl Config {
    pub fn new() -> Self {
        let pair = snow::Builder::new(PATTERN.parse().unwrap())
            .generate_keypair()
            .unwrap();
        Self {
            host: String::new(),
            features: Features::default(),
            upgraded: false,
            pc: key(),
            relay: key(),
            private: hex::encode(pair.private),
            public: hex::encode(pair.public),
            auth: String::new(),
            until: 0,
            paused: false,
            camera: false,
            owner: String::new(),
            account: String::new(),
            selected: String::new(),
        }
    }
    pub fn select(&mut self, devices: &Value, id: &str) -> bool {
        if !self.camera
            || !devices["devices"]
                .as_array()
                .is_some_and(|list| list.iter().any(|d| d["id"] == id))
        {
            return false;
        }
        self.selected = id.to_owned();
        true
    }
    fn valid_auth(&self, secret: &[u8], at: u64) -> bool {
        self.auth.len() == 64
            && (self.until == 0 || at < self.until)
            && !self.paused
            && bool::from(self.auth.as_bytes().ct_eq(secret))
    }
    pub fn revoke(&mut self) {
        self.features = Features::default();
        self.relay = key();
        self.auth.clear();
        self.until = 0;
        self.camera = false;
    }
    pub fn invite(&mut self) -> String {
        self.revoke();
        self.auth = key();
        self.until = now() + 120;
        format!(
            "T1|{}|{}|{}|{}",
            self.host, self.public, self.relay, self.auth
        )
    }
}
pub trait Host {
    fn alive(&self) -> bool;
    fn approve(&self, code: &str, until: u64) -> bool;
    fn paired(&self, c: &Config) -> Result<()>;
    fn status(&self) -> Value;
    fn action(&self, op: &str, id: &str) -> Result<(Value, Vec<u8>)>;
    fn online(&self) {}
    fn phone(&self, _connected: bool) {}
    fn model(&self, _label: &str) {}
}
struct Approval {
    action: String,
    session: String,
    owner: String,
    ticket: String,
    issued: Instant,
}
#[derive(Default)]
pub struct Power {
    approval: Option<Approval>,
    accepted: Option<Instant>,
}
impl Power {
    fn cooling_down(&self) -> bool {
        self.accepted
            .is_some_and(|t| t.elapsed() < Duration::from_secs(15))
    }
    fn prepare(&mut self, action: &str, session: &str, owner: &str) -> Value {
        if self.cooling_down() {
            return json!({"error":"Power request already accepted"});
        }
        let ticket = key();
        self.approval = Some(Approval {
            action: action.into(),
            session: session.into(),
            owner: hash(owner),
            ticket: ticket.clone(),
            issued: Instant::now(),
        });
        json!({"confirm":ticket})
    }
    // A force confirmation is single use, bound to the paired phone and action.
    // Require a separate authenticated Noise session, even for the same phone.
    fn permit(&mut self, op: &str, session: &str, owner: &str, ticket: &str) -> bool {
        let approval = self.approval.take();
        if self.cooling_down() {
            return false;
        }
        let Some(action) = op.strip_prefix("force-") else {
            return true;
        };
        approval.is_some_and(|a| {
            a.action == action
                && a.session != session
                && a.owner == hash(owner)
                && a.issued.elapsed() < Duration::from_secs(60)
                && bool::from(a.ticket.as_bytes().ct_eq(ticket.as_bytes()))
        })
    }
}
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Request {
    op: String,
    #[serde(default)]
    id: String,
    time: u64,
}
fn request(data: &[u8]) -> Result<Request> {
    let cmd: Request = serde_json::from_slice(data)?;
    // Only authenticated status reads may carry a display label, never a path
    // or an identifier used for authorization. Older clients send an empty id.
    let valid_id = if matches!(
        cmd.op.as_str(),
        "files" | "pulse" | "display-off" | "awake-on" | "awake-off"
    ) {
        cmd.id.len() <= 60000
            && (cmd.op == "files" || cmd.id.len() <= 4096)
            && serde_json::from_str::<Value>(&cmd.id).is_ok_and(|v| v["seq"].as_u64().is_some())
    } else if cmd.op == "status" {
        cmd.id.len() <= 64
            && cmd
                .id
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b" ._-+()".contains(&b))
    } else if matches!(
        cmd.op.as_str(),
        "capture" | "select" | "force-restart" | "force-shutdown"
    ) {
        cmd.id.len() == 64 && cmd.id.bytes().all(|b| b.is_ascii_hexdigit())
    } else {
        cmd.id.is_empty()
    };
    if cmd.time.abs_diff(now()) > 15 || !valid_id {
        return Err("expired".into());
    }
    Ok(cmd)
}
type Socket = WebSocket<MaybeTlsStream<TcpStream>>;
fn send(ws: &mut Socket, s: &mut snow::TransportState, b: &[u8]) -> Result<()> {
    let mut buf = vec![0; b.len() + 16];
    s.write_message(b, &mut buf)?;
    ws.send(Message::Binary(buf.into()))?;
    Ok(())
}
pub fn run(c: &mut Config, h: &impl Host, power: &mut Power) -> Result<()> {
    let mut req = format!("{}/pc", c.host).into_client_request()?;
    req.headers_mut()
        .insert("Authorization", format!("Bearer {}", c.pc).parse()?);
    req.headers_mut().insert("X-Tether", "4".parse()?);
    req.headers_mut().insert("X-Phone", hash(&c.relay).parse()?);
    let mut cfg = tungstenite::protocol::WebSocketConfig::default();
    cfg.max_message_size = Some(65535);
    cfg.max_frame_size = Some(65535);
    let uri = req.uri();
    let host = uri.host().ok_or("missing host")?;
    if uri.scheme_str() != Some("wss") && !(cfg!(test) && host == "127.0.0.1") {
        return Err("secure relay required".into());
    }
    let addr = (host, uri.port_u16().unwrap_or(443));
    let tcp = addr
        .to_socket_addrs()?
        .take(4)
        .find_map(|a| TcpStream::connect_timeout(&a, Duration::from_secs(4)).ok())
        .ok_or("unreachable")?;
    tcp.set_read_timeout(Some(Duration::from_secs(8)))?;
    tcp.set_write_timeout(Some(Duration::from_secs(5)))?;
    let (mut ws, _) = tungstenite::client_tls_with_config(req, tcp, Some(cfg), None)?;
    let tcp = match ws.get_ref() {
        MaybeTlsStream::Plain(t) => t,
        MaybeTlsStream::NativeTls(t) => t.get_ref(),
        _ => return Err("transport".into()),
    };
    tcp.set_read_timeout(Some(Duration::from_millis(500)))?;
    tcp.set_write_timeout(Some(Duration::from_secs(5)))?;
    h.online();
    let mut ping = Instant::now();
    let mut seen = ping;
    let mut contact = ping;
    let mut opening = false;
    let mut transport = None;
    let mut authorized = false;
    let mut named = false;
    let mut session = String::new();
    let mut buf = vec![0; 65535];
    while h.alive() && seen.elapsed().as_secs() < 65 {
        if c.until != 0 && c.until <= now() {
            return Ok(());
        }
        if ping.elapsed().as_secs() >= 25 {
            ws.send(Message::Ping(Default::default()))?;
            ping = Instant::now();
            h.online()
        }
        if (opening || transport.is_some()) && contact.elapsed().as_secs() > 45 {
            return Ok(());
        }
        let data = match ws.read() {
            Ok(Message::Binary(b)) => b,
            Ok(Message::Pong(_)) => {
                seen = Instant::now();
                continue;
            }
            Ok(Message::Ping(_)) => continue,
            Err(tungstenite::Error::Io(e))
                if matches!(e.kind(), ErrorKind::WouldBlock | ErrorKind::TimedOut) =>
            {
                continue;
            }
            _ => break,
        };
        seen = Instant::now();
        contact = seen;
        if data.len() == 1 {
            opening = data[0] == 1;
            transport = None;
            if authorized {
                h.phone(false);
            }
            authorized = false;
            continue;
        }
        if opening {
            let secret = hex::decode(&c.private)?;
            let mut hs = snow::Builder::new(PATTERN.parse()?)
                .local_private_key(&secret)?
                .build_responder()?;
            if hs.read_message(&data, &mut buf)? != 0 {
                return Err("unexpected payload".into());
            }
            let n = hs.write_message(&[], &mut buf)?;
            ws.send(Message::Binary(buf[..n].to_vec().into()))?;
            session = hex::encode(hs.get_handshake_hash());
            transport = Some(hs.into_transport_mode()?);
            opening = false;
            continue;
        }
        let Some(s) = transport.as_mut() else {
            continue;
        };
        let n = s.read_message(&data, &mut buf)?;
        if !authorized {
            if !c.valid_auth(&buf[..n], now()) {
                return Err("denied".into());
            }
            if c.until != 0 {
                let code = &session[..8];
                send(&mut ws, s, br#"{"verify":true}"#)?;
                if !h.approve(code, c.until) || now() >= c.until || !h.alive() {
                    return Err("cancelled".into());
                }
                c.auth = key();
                c.until = 0;
                h.paired(c)?;
                send(&mut ws, s, json!({"paired":c.auth}).to_string().as_bytes())?;
                seen = Instant::now();
                contact = seen;
                ping = seen;
            }
            named = false;
            authorized = true;
            h.phone(true);
            send(&mut ws, s, h.status().to_string().as_bytes())?;
            continue;
        }
        let cmd = request(&buf[..n])?;
        let op = cmd.op.as_str();
        if !h.alive() {
            break;
        }
        let mut photo = vec![];
        let response = match op {
            "status" => {
                if !named && !cmd.id.trim().is_empty() {
                    h.model(cmd.id.trim());
                    named = true;
                }
                h.status()
            }
            "files" | "pulse" | "display-off" | "awake-on" | "awake-off" => {
                let id: Value = serde_json::from_str(&cmd.id)?;
                let mut answer = if c.features.allows(op, c.upgraded) {
                    h.action(op,&cmd.id).map(|r|r.0).unwrap_or_else(|_|json!({"error":"Action unavailable. Check the Windows session and permissions."}))
                } else {
                    json!({"error":"Disabled on PC"})
                };
                answer["seq"] = id["seq"].clone();
                answer["feature"] = json!(op);
                if answer.to_string().len() > 65000 {
                    json!({"feature":op,"seq":id["seq"],"error":"Reply too large"})
                } else {
                    answer
                }
            }
            "prepare-restart" | "prepare-shutdown" => power.prepare(&op[8..], &session, &c.auth),
            "lock" | "scan" | "capture" | "select" | "restart" | "shutdown" | "force-restart"
            | "force-shutdown" => {
                let is_power = op.contains("restart") || op.contains("shutdown");
                if is_power && !power.permit(op, &session, &c.auth, &cmd.id) {
                    json!({"error":"Confirmation expired or power request already in progress"})
                } else if matches!(op, "scan" | "capture" | "select") && !c.camera {
                    json!({"error":"Enable camera access on the PC"})
                } else {
                    match h.action(op, &cmd.id) {
                        Ok((v, b)) => {
                            if is_power && v["accepted"] == true {
                                power.accepted = Some(Instant::now())
                            }
                            photo = b;
                            v
                        }
                        Err(_) if matches!(op, "capture" | "select" | "scan") => {
                            json!({"error":"Camera interrupted. Check the PC and reopen the picker."})
                        }
                        Err(_) => json!({"error":"PC refused or no active owner session"}),
                    }
                }
            }
            _ => return Err("unsupported operation".into()),
        };
        if photo.len() > 1_000_000 {
            return Err("image limit".into());
        }
        send(&mut ws, s, response.to_string().as_bytes())?;
        for chunk in photo.chunks(60000) {
            send(&mut ws, s, chunk)?
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn pairing_pin_and_duplicate_protection() -> Result<()> {
        let owner = Config::new();
        let private = hex::decode(owner.private)?;
        let public = hex::decode(owner.public)?;
        let wrong = hex::decode(Config::new().public)?;
        let mut buf = [0; 512];
        let mut plain = [0; 512];
        for pin in [&wrong, &public] {
            let mut phone = snow::Builder::new(PATTERN.parse()?)
                .remote_public_key(pin)?
                .build_initiator()?;
            let mut pc = snow::Builder::new(PATTERN.parse()?)
                .local_private_key(&private)?
                .build_responder()?;
            let n = phone.write_message(&[], &mut buf)?;
            let result = pc.read_message(&buf[..n], &mut plain);
            if pin == &wrong {
                assert!(result.is_err());
                continue;
            }
            result?;
            let n = pc.write_message(&[], &mut buf)?;
            phone.read_message(&buf[..n], &mut plain)?;
            let mut pc = pc.into_transport_mode()?;
            let mut phone = phone.into_transport_mode()?;
            let n = phone.write_message(b"capture", &mut buf)?;
            assert!(phone.read_message(&buf[..n], &mut plain).is_err());
            assert_eq!(pc.read_message(&buf[..n], &mut plain)?, 7);
            assert!(pc.read_message(&buf[..n], &mut plain).is_err());
        }
        Ok(())
    }
    #[test]
    fn invitation_expires_and_replacement_revokes_both_credentials() {
        let mut c = Config::new();
        c.invite();
        let old = c.auth.clone();
        let route = c.relay.clone();
        assert!(c.valid_auth(old.as_bytes(), c.until - 1));
        assert!(!c.valid_auth(old.as_bytes(), c.until));
        assert!(!c.valid_auth(key().as_bytes(), now()));
        c.camera = true;
        c.invite();
        assert!(!c.camera && c.relay != route && !c.valid_auth(old.as_bytes(), now()));
        c.paused = true;
        assert!(!c.valid_auth(c.auth.as_bytes(), now()));
        c.revoke();
        assert!(!c.valid_auth(b"", now()));
    }
    #[test]
    fn selection_requires_consent_and_an_exact_device() {
        let mut c = Config::new();
        let (a, b) = (key(), key());
        let devices = json!({"devices":[{"name":"Desk","id":a},{"name":"Desk","id":b}]});
        assert!(!c.select(&devices, &b));
        c.camera = true;
        assert!(c.select(&devices, &b));
        assert!(!c.select(&json!({"devices":[]}), &a));
        assert!(!c.select(&json!({"error":"blocked"}), &a));
        let saved: Config = serde_json::from_slice(&serde_json::to_vec(&c).unwrap()).unwrap();
        assert_eq!(saved.selected, b);
    }

    #[test]
    fn policy() {
        use serde_json::json;
        let mut c = Config::new();
        let qr = c.invite();
        assert!(qr.contains(&c.auth));
        assert!((119..=120).contains(&c.until.saturating_sub(now())));
        let old = c.relay.clone();
        c.revoke();
        assert!(c.auth.is_empty() && c.relay != old);
        assert!(request(br#"{"op":"lock","time":1}"#).is_err());
        assert!(
            request(format!(r#"{{"op":"lock","path":"x","time":{}}}"#, now()).as_bytes()).is_err()
        );
        for (label, ok) in [
            ("", true),
            ("Pixel 8", true),
            ("SM-S921B", true),
            ("a\nb", false),
            ("../other", false),
            (&"x".repeat(65), false),
        ] {
            let data = serde_json::to_vec(&json!({"op":"status","id":label,"time":now()})).unwrap();
            assert_eq!(request(&data).is_ok(), ok);
        }
        for id in ["", "../other", "camera\nlock", &"g".repeat(64)] {
            assert!(
                request(
                    &serde_json::to_vec(&json!({"op":"capture","id":id,"time":now()})).unwrap()
                )
                .is_err()
            );
        }
    }
    #[test]
    fn force_is_explicit_fresh_bound_and_single_use() {
        let mut p = Power::default();
        assert!(!p.permit("force-restart", "b", "owner", ""));
        for (op, session, owner) in [
            ("force-shutdown", "b", "owner"),
            ("force-restart", "a", "owner"),
            ("force-restart", "b", "other"),
        ] {
            let v = p.prepare("restart", "a", "owner");
            assert!(!p.permit(op, session, owner, v["confirm"].as_str().unwrap()));
        }
        let v = p.prepare("restart", "a", "owner");
        p.approval.as_mut().unwrap().issued -= Duration::from_secs(61);
        assert!(!p.permit(
            "force-restart",
            "b",
            "owner",
            v["confirm"].as_str().unwrap()
        ));
        let v = p.prepare("restart", "a", "owner");
        let ticket = v["confirm"].as_str().unwrap();
        assert!(p.permit("force-restart", "b", "owner", ticket));
        assert!(!p.permit("force-restart", "c", "owner", ticket));
        p.accepted = Some(Instant::now());
        assert!(!p.permit("restart", "d", "owner", ""));
        assert!(p.prepare("shutdown", "d", "owner")["error"].is_string());
    }
    #[test]
    fn permissions_default_off_and_revoke() {
        let mut config = serde_json::to_value(Config::new()).unwrap();
        config.as_object_mut().unwrap().remove("features");
        config.as_object_mut().unwrap().remove("upgraded");
        let mut c: Config = serde_json::from_value(config).unwrap();
        assert!(!c.upgraded);
        for op in ["files", "touch", "peek", "pulse", "unknown"] {
            assert!(!c.features.allows(op, true))
        }
        c.features.folder = "sample".into();
        c.features.awake = true;
        assert!(!c.features.allows("files", false));
        assert!(c.features.allows("files", true));
        c.invite();
        assert!(c.features == Features::default());
    }
    #[test]
    fn upgrade_preserves_pairing_and_discards_retired_permissions() {
        let mut old = Config::new();
        old.auth = key();
        old.upgraded = true;
        let mut encoded = serde_json::to_value(&old).unwrap();
        encoded["features"] = json!({"touch":true,"guardian":true,"pulse":true,"awake":true,"folder":"Inbox","volumes":[["D:",42]]});
        let upgraded: Config = serde_json::from_value(encoded).unwrap();
        assert_eq!(old.auth, upgraded.auth);
        assert_eq!(old.pc, upgraded.pc);
        assert!(upgraded.upgraded && upgraded.features.awake && upgraded.features.pulse);
        assert_eq!(upgraded.features.volumes, vec![("D:".to_owned(), 42)]);
        assert!(upgraded.features.allows("files", true));
        let current = serde_json::to_value(&upgraded.features).unwrap();
        for op in ["touch", "peek", "guardian"] {
            assert!(current.get(op).is_none());
            assert!(!upgraded.features.allows(op, true));
            let command =
                json!({"op":op,"time":now(),"id":json!({"seq":1,"kind":"begin"}).to_string()});
            assert!(request(&serde_json::to_vec(&command).unwrap()).is_err());
        }
    }
    #[test]
    #[ignore = "requires local relay"]
    fn simulate() {
        struct Sim {
            config: std::cell::RefCell<Config>,
            captures: std::cell::Cell<u32>,
            authenticated: std::cell::Cell<bool>,
        }
        impl Host for Sim {
            fn phone(&self, connected: bool) {
                self.authenticated.set(connected);
            }
            fn alive(&self) -> bool {
                true
            }
            fn approve(&self, code: &str, _: u64) -> bool {
                std::fs::write(std::env::var("CODE_FILE").unwrap(), code).unwrap();
                true
            }
            fn paired(&self, _: &Config) -> Result<()> {
                Ok(())
            }
            fn model(&self, label: &str) {
                assert!(self.authenticated.get());
                assert_eq!(label, "Pixel 8");
            }
            fn status(&self) -> Value {
                assert!(self.authenticated.get());
                json!({"uptime":4567,"camera":true,"captures":self.captures.get()})
            }
            fn action(&self, op: &str, id: &str) -> Result<(Value, Vec<u8>)> {
                let devices = json!({"devices":[{"id":"a".repeat(64),"name":"Desk"}]});
                Ok(match op {
                    "pulse" => (json!({"cpu":15}), vec![]),
                    "files" => {
                        let obj: Value = serde_json::from_str(id)?;
                        (json!({"size":obj["data"].as_str().unwrap().len()}), vec![])
                    }
                    "select" if self.config.borrow_mut().select(&devices, id) => {
                        (json!({"selected":id}), vec![])
                    }
                    "scan" => (
                        json!({"devices":devices["devices"],"selected":self.config.borrow().selected}),
                        vec![],
                    ),
                    "capture" if id == "b".repeat(64) => (json!({"error":"busy"}), vec![]),
                    "capture" => {
                        self.captures.set(self.captures.get() + 1);
                        (json!({"bytes":65000}), vec![5; 65000])
                    }
                    "lock" => (json!({"accepted":true,"locked":true}), vec![]),
                    "force-restart" => (json!({"accepted":true}), vec![]),
                    _ => (json!({"error":"refused"}), vec![]),
                })
            }
        }
        let mut c = Config::new();
        c.host = "ws://127.0.0.1:8787".into();
        c.pc = "a".repeat(64);
        let qr = c.invite();
        c.camera = true;
        c.features.pulse = true;
        c.features.folder = "fixture".into();
        c.upgraded = true;
        std::fs::write(std::env::var("QR_FILE").unwrap(), qr).unwrap();
        let sim = Sim {
            config: std::cell::RefCell::new(c.clone()),
            captures: std::cell::Cell::new(0),
            authenticated: std::cell::Cell::new(false),
        };
        let denied = run(&mut c, &sim, &mut Power::default()).unwrap_err();
        assert_eq!(denied.to_string(), "denied");
        assert!(!sim.authenticated.get());
        std::fs::write(std::env::var("REJECT_FILE").unwrap(), "denied").unwrap();
    }
}
