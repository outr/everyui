package everyui.secure

/** Where `SecureKeys` keeps its keys on this platform: in secure hardware (Android's StrongBox or its trusted
  * environment), in the system's own key store (the Android keystore without hardware behind it, the desktop's Secret
  * Service, the macOS Keychain, Windows' DPAPI), in the browser (a non-extractable CryptoKey in IndexedDB), in the app's
  * own files with nothing but their permissions round them (only where the app set `SecureKeys.allowPlain`), or nowhere,
  * every call refused. */
enum SecureKeyKind {
  case Hardware, Os, Browser, Plain, Unavailable
}
