package everyui.sbt

/** One of the Qt Project's archives of its official Linux binaries: `module` (qtbase, qtwebengine, icu, ...) of the
  * installer's package `pkg` at `pkgVersion`, at `url`, unpacked into the Qt prefix's `into` ("" or "lib"). */
final case class QtSdkArchive(module: String, pkg: String, pkgVersion: String, file: String, url: String, into: String)
