fn main() {
    if std::env::var("CARGO_CFG_TARGET_OS").unwrap() == "windows" {
        println!("cargo:rerun-if-changed=ui.rc");
        println!("cargo:rerun-if-changed=Mark.ico");
        println!("cargo:rerun-if-changed=MarkDark.ico");
        println!("cargo:rerun-if-changed=Tether.ico");
        embed_resource::compile("ui.rc", embed_resource::NONE)
            .manifest_required()
            .unwrap();
    }
}
