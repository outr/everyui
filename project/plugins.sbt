// Scala.js for the published web backend and the network module's browser build (`web`, `networkJs`)
addSbtPlugin("org.scala-js" % "sbt-scalajs" % "1.22.0")

// Scala Native for the Qt backend (`qt`): the app as a native binary, its C++ layer compiled and linked with it
addSbtPlugin("org.scala-native" % "sbt-scala-native" % "0.5.13")

// The sbt-everyui plugin, from its sources: this build packages its own apps with the helpers it publishes
// (AndroidApk, AndroidRuntime, Aars, RokuChannel, AppleApp), rather than with a copy of them
Compile / unmanagedSourceDirectories ++= Seq("main", "plugin")
  .map(d => baseDirectory.value.getParentFile / "sbt-support" / "src" / d / "scala")

// how a display is started so that nothing of it outlives its starter (QtXvfb), shared with the web checks and the Qt specs
Compile / unmanagedSources += baseDirectory.value.getParentFile / "webcheck" / "src" / "main" / "scala" / "everyui" / "webcheck" /
  "WatchedStart.scala"

// ASM for AndroidRuntime, which rewrites Scala 3's VarHandle lazy vals for Android before API 33
libraryDependencies += "org.ow2.asm" % "asm-tree" % "9.10.1"

// brotli4j for the web bundle's precompression and WOFF2 (WebBundle, Woff2), as the published plugin has it
libraryDependencies += "com.aayushatharva.brotli4j" % "brotli4j" % "1.23.0"

// sbt-pgp, which signs a release for Maven Central (`publishSigned`; publish.sh)
addSbtPlugin("com.github.sbt" % "sbt-pgp" % "2.3.2")

// fabric's JSON for the web app manifest (WebAppManifest), as the published plugin has it
libraryDependencies += "org.typelevel" %% "fabric-core" % "1.30.5"
