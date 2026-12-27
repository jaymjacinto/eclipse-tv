using Workerd = import "/workerd/workerd.capnp";

# Pin a runtime predating fetch_redirect_error. Keep all subrequests local.
const config :Workerd.Config = (
  services = [
    (name = "sync-test", worker = (
      modules = [
        (name = "sync-runtime.mjs", esModule = embed "sync-runtime.mjs"),
        (name = "Eclipse-Worker.js", esModule = embed "../Eclipse-Worker.js")
      ],
      compatibilityDate = "2025-09-12",
      globalOutbound = "identity"
    )),
    (name = "identity", worker = (
      modules = [(name = "identity.mjs", esModule = embed "identity.mjs")],
      compatibilityDate = "2025-09-12"
    ))
  ]
);
