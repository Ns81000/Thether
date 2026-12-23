# Components and artwork

The editable device mark and outlined wordmark were drawn for Tether. System UI fonts are selected at runtime. No font files, stock graphics or external product mockups are part of the brand. The screenshots show Tether's own views with synthetic data.

- [Notices](NOTICES.txt) list the Android runtime graph and upstream notices, including AndroidX, Kotlin, CameraX, OkHttp, Okio, ZXing and the Signal fork of Noise-Java. The latter includes Southern Storm Software's MIT notice and additional upstream terms. Gradle's wrapper is distributed under Apache 2.0.
- Rust dependency terms and notices are collected from the Windows target graph, including snow, tungstenite, ureq, ring, Windows bindings and QR generation. See [Cargo.lock](pc/Cargo.lock) for exact versions. The Rust standard library is available under Apache 2.0 or MIT. The installer uses NSIS and its LZMA engine under the upstream [NSIS license terms](https://nsis.sourceforge.io/License). Windows runtime distribution is subject to Microsoft's [Visual C++ redistribution terms](https://learn.microsoft.com/en-us/cpp/windows/redistributing-visual-cpp-files). Use a licensed toolchain.
- The [relay toolchain](relay/package-lock.json) uses development dependencies for checking, bundling and local tests. Production Worker code has no npm runtime imports. Dependency caches and SDKs are excluded.
- Verify third-party terms again when updating dependencies. Tether is distributed under the [MIT License](LICENSE). Third-party notices apply to the corresponding components only.
