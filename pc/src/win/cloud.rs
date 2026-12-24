use super::*;
use ureq::{
    Agent,
    tls::{RootCerts, TlsConfig, TlsProvider},
};
const SCRIPT: &str = include_str!("../../../relay/dist/worker.js");
struct Api {
    agent: Agent,
    bearer: String,
    base: String,
}
fn valid_id(s: &str) -> bool {
    s.len() == 32 && s.bytes().all(|b| b.is_ascii_hexdigit())
}
impl Api {
    fn new(id: &str, token: &str) -> Result<Self> {
        if !valid_id(id) || token.len() < 20 || !token.bytes().all(|b| b.is_ascii_graphic()) {
            return Err("Check account ID and token.".into());
        }
        Ok(Self {
            agent: Agent::config_builder()
                .tls_config(
                    TlsConfig::builder()
                        .provider(TlsProvider::NativeTls)
                        .root_certs(RootCerts::PlatformVerifier)
                        .build(),
                )
                .max_redirects(0)
                .timeout_global(Some(Duration::from_secs(15)))
                .build()
                .new_agent(),
            bearer: format!("Bearer {token}"),
            base: format!("https://api.cloudflare.com/client/v4/accounts/{id}/workers"),
        })
    }
    fn get(&self, path: &str) -> Result<Value> {
        let response = self
            .agent
            .get(format!("{}{path}", self.base))
            .header("Authorization", &self.bearer)
            .call()?;
        Ok(response.into_body().read_json::<Value>()?["result"].take())
    }
    fn absent(&self, path: &str) -> bool {
        matches!(
            self.get(path)
                .err()
                .as_ref()
                .and_then(|e| e.downcast_ref::<ureq::Error>()),
            Some(ureq::Error::StatusCode(404))
        )
    }
    fn remove(&self, path: &str, marker: &str) -> Result<()> {
        #[cfg(test)]
        println!("Stage check marker");
        let settings = self.get(&format!("{path}/settings"))?;
        if !settings["bindings"].as_array().is_some_and(|bs| {
            bs.iter()
                .any(|b| b["name"] == "PC_HASH" && b["text"] == marker)
        }) {
            return Err("Relay identity mismatch. Nothing deleted.".into());
        }
        #[cfg(test)]
        println!("Stage remove");
        self.agent
            .delete(format!("{}{path}", self.base))
            .header("Authorization", &self.bearer)
            .call()?;
        // Only repeat the read. A slow control plane must never trigger a second delete.
        for delay in [0, 1, 2, 4] {
            std::thread::sleep(std::time::Duration::from_secs(delay));
            if self.absent(&format!("{path}/settings")) {
                #[cfg(test)]
                println!("Stage deletion verified");
                return Ok(());
            }
        }
        Err("Removal unconfirmed.".into())
    }
    fn deploy(&self, name: &str, c: &mut Config, test: bool) -> Result<()> {
        #[cfg(test)]
        println!("Stage account");
        let sub = self
            .get("/subdomain")
            .map_err(|_| "Check token scope and enable workers.dev in Workers & Pages.")?;
        let suffix = sub["subdomain"]
            .as_str()
            .ok_or("Set up workers.dev first.")?;
        if suffix.is_empty()
            || !suffix
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b == b'-')
        {
            return Err("Invalid subdomain".into());
        }
        #[cfg(test)]
        println!("Stage collision");
        let path = format!("/scripts/{name}");
        let update = !c.host.is_empty();
        let marker = hash(&c.pc);
        if update {
            if test
                || c.host != format!("wss://{name}.{suffix}.workers.dev")
                || name.len() != 31
                || !name.starts_with("tether-")
                || !name[7..].bytes().all(|b| b.is_ascii_hexdigit())
            {
                return Err("Unknown relay.".into());
            }
            let settings = self.get(&format!("{path}/settings"))?;
            if !settings["bindings"].as_array().is_some_and(|bs| {
                bs.iter()
                    .any(|b| b["name"] == "PC_HASH" && b["text"] == marker)
            }) {
                return Err("Relay identity mismatch. Nothing changed.".into());
            }
        } else if !self.absent(&format!("{path}/settings")) {
            return Err("Cannot verify a free Worker name.".into());
        }
        let mut meta = json!({"main_module":"worker.js","compatibility_date":"2025-12-01","observability":{"enabled":false},
 "bindings":[{"name":"PC_HASH","type":"plain_text","text":marker},{"name":"LINK","type":"durable_object_namespace","class_name":"Link"}],
 "migrations":{"new_tag":"v1","steps":[{"new_sqlite_classes":["Link"]}]}});
        if update {
            meta.as_object_mut().unwrap().remove("migrations");
        }
        let form = format!(
            "--tether1\r\nContent-Disposition: form-data; name=\"metadata\"\r\nContent-Type: application/json\r\n\r\n{meta}\r\n--tether1\r\nContent-Disposition: form-data; name=\"worker.js\"; filename=\"worker.js\"\r\nContent-Type: application/javascript+module\r\n\r\n{SCRIPT}\r\n--tether1--\r\n"
        );
        #[cfg(test)]
        println!("Stage upload");
        let upload = self
            .agent
            .put(format!("{}{path}", self.base))
            .header("Authorization", &self.bearer)
            .header("Content-Type", "multipart/form-data; boundary=tether1")
            .send(form.as_bytes());
        if update {
            upload?;
            c.upgraded = true;
            return write(c);
        }
        if let Err(e) = upload {
            // A timed-out write can have reached Cloudflare. Never delete without the unique marker.
            if !self.absent(&format!("{path}/settings")) {
                self.remove(&path, &marker)?
            }
            return Err(e.into());
        }
        let result = (|| -> Result<()> {
            #[cfg(test)]
            println!("Stage activate");
            self.agent
                .post(format!("{}{path}/subdomain", self.base))
                .header("Authorization", &self.bearer)
                .send_json(json!({"enabled":true,"previews_enabled":false}))?;
            #[cfg(test)]
            println!("Stage health");
            c.host = format!("wss://{name}.{suffix}.workers.dev");
            for _ in 0..10 {
                if let Ok(mut response) = self
                    .agent
                    .get(format!("https://{name}.{suffix}.workers.dev/health"))
                    .call()
                {
                    if response.body_mut().read_to_string()? == "Tether/1" {
                        #[cfg(test)]
                        if test {
                            probe(c)?;
                        }
                        if !test {
                            c.upgraded = true;
                            write(c)?
                        }
                        return Ok(());
                    }
                }
                thread::sleep(Duration::from_secs(2))
            }
            Err("Relay readiness timed out.".into())
        })();
        if test || result.is_err() {
            #[cfg(test)]
            println!("Stage probe completed {}", result.is_ok());
            self.remove(&path, &marker)?
        }
        result
    }
}
pub fn upgrade(account: &str, token: &str) -> Result<()> {
    let _lock = guard()?;
    let mut c = read()?;
    if c.upgraded || c.account != account || c.host.is_empty() {
        return Err("Check account and relay version.".into());
    }
    let name = c
        .host
        .trim_start_matches("wss://")
        .split('.')
        .next()
        .unwrap_or_default()
        .to_owned();
    Api::new(account, token)?.deploy(&name, &mut c, false)
}
pub fn install(account: &str, token: &str, remove: bool) -> Result<()> {
    let api = Api::new(account, token)?;
    if remove {
        let _lock = guard()?;
        let mut c = read()?;
        if c.account != account {
            return Err("Wrong account.".into());
        }
        let name = c
            .host
            .trim_start_matches("wss://")
            .split('.')
            .next()
            .unwrap();
        if name.len() != 31
            || !name.starts_with("tether-")
            || !name[7..].bytes().all(|b| b.is_ascii_hexdigit())
        {
            return Err("Unknown relay".into());
        }
        api.remove(&format!("/scripts/{name}"), &hash(&c.pc))?;
        c.revoke();
        c.host.clear();
        write(&c)
    } else {
        if path("owner.json").exists() {
            return Err("Already set up.".into());
        }
        let mut c = Config::new();
        c.account = account.into();
        c.owner = ipc::install_owner()?;
        api.deploy(&format!("tether-{}", &key()[..24]), &mut c, false)
    }
}
#[cfg(test)]
#[test]
#[ignore = "trusted live job only"]
fn live() {
    let api = Api::new(
        &std::env::var("CLOUDFLARE_ACCOUNT_ID").unwrap(),
        &std::env::var("CLOUDFLARE_API_TOKEN").unwrap(),
    )
    .unwrap();
    let name = format!("tether-test-{}", &key()[..24]);
    println!("Temporary Worker: {name}");
    assert!(
        api.deploy(&name, &mut Config::new(), true)
            .map_err(|e| {
                if let Some(ureq::Error::StatusCode(status)) = e.downcast_ref::<ureq::Error>() {
                    println!("Stage HTTP {status}")
                }
                if let Some(tungstenite::Error::Http(res)) = e.downcast_ref::<tungstenite::Error>()
                {
                    println!("Stage websocket HTTP {}", res.status().as_u16())
                }
            })
            .is_ok(),
        "Live test failed; verify the temporary Worker in Cloudflare"
    );
    println!("Binary roundtrip and deletion verified for {name}");
}

#[cfg(test)]
fn probe(c: &Config) -> Result<()> {
    use tungstenite::{Message, client::IntoClientRequest, stream::MaybeTlsStream};
    let connect = |role: &str, secret: &str| -> Result<_> {
        let mut request = format!("{}/{role}", c.host).into_client_request()?;
        request
            .headers_mut()
            .insert("Authorization", format!("Bearer {secret}").parse()?);
        if role == "pc" {
            request
                .headers_mut()
                .insert("X-Phone", hash(&c.relay).parse()?);
        }
        let (ws, _) = tungstenite::client::connect_with_config(request, None, 0)?;
        if let MaybeTlsStream::NativeTls(tls) = ws.get_ref() {
            tls.get_ref()
                .set_read_timeout(Some(Duration::from_secs(8)))?;
        } else {
            return Err("TLS required".into());
        }
        Ok(ws)
    };
    // A new workers.dev route may answer /health before both WebSocket
    // upgrades are ready. Only retry transport setup, never a payload or PUT.
    let open = || -> Result<_> {
        println!("Stage open PC");
        let pc = connect("pc", &c.pc)?;
        println!("Stage open phone");
        let phone = connect("phone", &c.relay)?;
        Ok((pc, phone))
    };
    let mut attempt = 0;
    let (mut pc, mut phone) = loop {
        match open() {
            Ok(pair) => break pair,
            Err(e) => {
                let transient = match e.downcast_ref::<tungstenite::Error>() {
                    Some(tungstenite::Error::Http(response)) => {
                        let status = response.status().as_u16();
                        println!("Stage upgrade HTTP {status}");
                        matches!(status, 404 | 408 | 409 | 500..=599)
                    }
                    Some(tungstenite::Error::Io(_)) => true,
                    _ => false,
                };
                if !transient || attempt >= 2 {
                    return Err(e);
                }
                attempt += 1;
                println!("Stage waiting for fresh WebSocket route");
                thread::sleep(Duration::from_secs(attempt * 2));
            }
        }
    };
    println!("Stage route ready");
    if pc.read()?.into_data().as_ref() != [1] {
        return Err("no phone".into());
    }
    let payload = Message::Binary(key().into_bytes().into());
    phone.send(payload.clone())?;
    if pc.read()? != payload {
        return Err("phone path".into());
    }
    pc.send(payload.clone())?;
    if phone.read()? != payload {
        return Err("PC path".into());
    }
    Ok(())
}
