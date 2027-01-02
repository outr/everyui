// everyui — youi's reactive UI model, one lean UI on every screen.
//
// JVM, Scala.js and Scala Native run the shared layer and reactify natively.
// Roku has no Scala runtime, so `compiler/` — everyui's own Scala 3 TASTy →
// BrightScript compiler — translates the same code into a SceneGraph channel.

ThisBuild / scalaVersion := "3.10.0"
ThisBuild / organization := "com.outr"
ThisBuild / version := "0.2.10-SNAPSHOT"

// --- publishing: Maven Central, under the Apache License 2.0 ------------------------------------------------------
// sbt's own Central Portal support (sbt-pgp signs): `publishSigned` stages a release in localStaging, and `sonaRelease`
// uploads and releases it (publish.sh); a snapshot goes to Central's snapshots repository. The credentials are for
// central.sonatype.com, kept outside the build.
ThisBuild / publishTo := {
  val centralSnapshots = "https://central.sonatype.com/repository/maven-snapshots/"
  if (isSnapshot.value) Some("central-snapshots" at centralSnapshots) else localStaging.value
}
ThisBuild / publishMavenStyle := true
ThisBuild / pomIncludeRepository := (_ => false)
ThisBuild / description := "EveryUI: one reactive Scala 3 UI on the web, the desktop, Android, Roku and Apple TV"
ThisBuild / licenses := Seq(License.Apache2)
ThisBuild / homepage := Some(url("https://github.com/outr/everyui"))
ThisBuild / scmInfo := Some(ScmInfo(url("https://github.com/outr/everyui"), "scm:git@github.com:outr/everyui.git"))
ThisBuild / developers := List(
  Developer(id = "darkfrog", name = "Matt Hicks", email = "matt@outr.com", url = url("https://github.com/darkfrog26")))
// reactify is compiled from its source (the `reactive` project, reactifySources); the published jar Spice depends on
// must not come along too (R8 refuses a class defined twice)
ThisBuild / excludeDependencies += ExclusionRule("com.outr", "reactify_3")

// sbt's disk cache, written so that several clones can share one (lowsbt's EVERYUI_SBT_CACHE): each blob and entry
// renamed into place, and `cleanFull` leaving it (project/SharedDiskCache.scala)
Global / cacheStores := List(new SharedDiskCache((Global / localCacheDirectory).value.toPath, (Global / fileConverter).value))

// at most six compiles at once: a change of the shared layer compiles it into 26 projects, which all at once held so
// much that sbt's heap spent most of a cold compile collecting; six took a fifth less CPU in 6.8 GB (DESIGN.md, "Build cost")
Global / concurrentRestrictions += Tags.limit(Tags.Compile, 6)

/** What a JVM the build forks for specs or a check is given (desktop's, qtJvm's, the compiler's, the galleries'
  * specs, and qtJvm/scaledTest's, and the web's memory check). With nothing said, a JVM on this 32-core machine
  * takes a quarter of its memory for a heap and 23 threads to collect it, and the desktop's specs grew to 4.4 GB and
  * 840 CPU-seconds; bounded, and collected by four threads, 2.2 GB and 475 to 560 (DESIGN.md, "Build cost"). Not C1 alone,
  * which costs the specs that count allocations (escape analysis is C2's). */
lazy val forkedJvm: Seq[String] = Seq("-Xmx2g", "-XX:+UseParallelGC", "-XX:ParallelGCThreads=4")

@transient val emitRoku = taskKey[File]("Compile this project, and the libraries it emits with, into a Roku channel")

/** The example channel emitted and its demos run in brs-engine (project/RokuDemos.scala), each console in
  * roku/out-roku-demos: a demo that stops on a runtime error fails it. */
@transient val demoCheck = taskKey[Unit]("Emit the example Roku channel and run its demos in brs-engine, failing on a runtime error")

/** The compiler's runtime classpath, in `compiler/out/classpath.txt`: what an app's build outside this one reads to
  * emit its own channel with RokuChannel.emit. */
@transient val compilerClasspath = taskKey[File]("Compile the Roku compiler and write its runtime classpath to compiler/out/classpath.txt")

// --- compiler: Scala 3 TASTy → Roku BrightScript + SceneGraph ----------------
// `emitRoku` runs it as a forked `java` process over the TASTy of the project
// being emitted (kept inspectable by -Yretain-trees).
lazy val compiler = (project in file("compiler"))
  .settings(published)
  .settings(
    name := "everyui-compiler",
    description := "Scala 3 TASTy to BrightScript and Swift, the compiler sbt-everyui runs for Roku and Apple TV",
    libraryDependencies += "org.scala-lang" %% "scala3-tasty-inspector" % scalaVersion.value,
    libraryDependencies += "org.scalatest" %% "scalatest" % "3.2.20" % Test,
    // FabricCodecSpec compiles and runs a program of fabric's codecs, the golden its emitted codecs are held to
    libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion % Test,
    // SwiftEmitterSpec reads the derived Swift emitter's templates for the runtime functions they call
    Test / fork := true,
    SpecExit.forkedSpecs,
    Test / javaOptions ++= forkedJvm,
    Test / javaOptions +=
      s"-Deveryui.swiftEmitter=${(Compile / sourceManaged).value / "everyui" / "compiler" / "SwiftEmitter.scala"}",
    // SwiftEmitter.scala is derived from RokuEmitter.scala by compiler/swift-derivation.txt
    // (project/SwiftEmitterDerivation.scala), and SwiftRuntimeNames.scala lists the functions the Swift runtime
    // defines, which an emit checks its calls against
    Compile / sourceGenerators += Def.task {
      val dir = (Compile / sourceManaged).value / "everyui" / "compiler"
      val runtime = (ThisBuild / baseDirectory).value / "swift" / "runtime"
      Seq(
        SwiftEmitterDerivation.derive(
          baseDirectory.value / "src" / "main" / "scala" / "everyui" / "compiler" / "RokuEmitter.scala",
          baseDirectory.value / "swift-derivation.txt", dir / "SwiftEmitter.scala"),
        SwiftEmitterDerivation.runtimeNames((runtime * "*.swift").get().sortBy(_.getName),
          dir / "SwiftRuntimeNames.scala"))
    }.taskValue,
    compilerClasspath := {
      val conv = fileConverter.value
      val out = baseDirectory.value / "out" / "classpath.txt"
      IO.write(out, (Compile / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString).mkString(java.io.File.pathSeparator))
      out
    }
  )

// --- compiler-api: what user code shares with the compiler --------------------
// `@native` marks a facade over a platform global (roku/.../facades.scala).
// Compiled against, never emitted.
lazy val compilerApi = (project in file("compiler-api"))
  .settings(published)
  .settings(
    name := "everyui-compiler-api",
    description := "EveryUI's @native, for a facade over a Roku or Apple TV global"
  )

/** Compile the current project, then run the Roku compiler over its TASTy plus
  * each of `libraries` (classes directories compiled through with it). */
def emitRokuTask(outName: String, title: String, libraries: Def.Initialize[Task[Seq[File]]]) = Def.task {
  (Compile / compile).value
  val conv = fileConverter.value
  RokuChannel.emit(streams.value.log.info(_),
    (compiler / Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile),
    (Compile / classDirectory).value,
    (Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile),
    libraries.value, baseDirectory.value / outName, baseDirectory.value, title)
}

/** The Swift spike: the same program and libraries, emitted as `<out>/App.swift` for
  * `swift/runtime/ScalaRuntime.swift` (see tools/swift-spike.sh). */
@transient val emitSwift = taskKey[File]("Compile this project and emit it, with the libraries it emits with, as Swift")

/** The tvOS example built with Xcode and run in a headless Apple TV simulator on the Mac (project/TvosMacCheck.scala,
  * tools/tvos-mac-check.sh): skipped, and said to be not run, where the Mac does not answer. */
@transient val macCheck = taskKey[Unit]("Build the tvOS example on the Mac and run its demos, lifecycle and VoiceOver checks in a simulator")
/** The example built for the iPhone simulator on the Mac and its sandboxed WebView page run there
  * (project/IosWebCheck.scala, tools/ios-web-check.sh): skipped, and said to be not run, where the Mac does not answer. */
@transient val iosWebCheck = taskKey[Unit]("Build the example for the iPhone simulator on the Mac and check a sandboxed WebView page's origin, parent, cookies and storage there")
/** The example built for the iPhone simulator on the Mac and its own text fields typed into there through XCTest
  * (project/IosInputCheck.scala, tools/ios-input-check.sh): skipped, and said to be not run, where the Mac does not
  * answer. */
@transient val iosInputCheck = taskKey[Unit]("Build the example for the iPhone simulator on the Mac and type into its own text fields there through XCTest")

def emitSwiftTask(outName: String, libraries: Def.Initialize[Task[Seq[File]]]) = Def.task {
  (Compile / compile).value
  val conv = fileConverter.value
  AppleApp.emit(streams.value.log.info(_),
    (compiler / Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile),
    (Compile / classDirectory).value,
    (Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile),
    libraries.value, baseDirectory.value / outName, baseDirectory.value)
}

/** reactify's classes, compiled through with every channel that uses it. */
lazy val reactiveLibrary = Def.task {
  (reactive / Compile / compile).value
  Seq((reactive / Compile / classDirectory).value)
}

// --- reactive: reactify's real source, compiled for emission -----------------
// reactify's own source, unmodified (no vendoring), compiled with -Yretain-trees so the
// compiler can read its TASTy. `reactive/emitRoku` emits reactify alone — the
// input to the gap meter (`tools/emit-gaps.py`).
@transient val reactifySourceDirectory = taskKey[File](
  "reactify's source: its sources jar at reactifyVersion, unpacked, or the tree EVERYUI_REACTIFY_SOURCES names")

/** reactify's source files, for the projects that compile it (`reactive`, and the Android ones, which compile it with
  * their own options): its published sources jar at reactifyVersion, unpacked into target/reactify-sources/<version>,
  * or the tree the environment variable or system property EVERYUI_REACTIFY_SOURCES names, for working on reactify
  * with EveryUI (project/LibrarySources.scala). `reactive` is named by its id, as it names reactifySources itself and two
  * lazy vals naming each other never settle (the build's load waits on itself). */
lazy val reactifySources: Def.Initialize[Task[Seq[File]]] =
  LibrarySources.sources(LocalProject("reactive") / reactifySourceDirectory)

lazy val reactive = (project in file("reactive"))
  .settings(
    name := "everyui-reactive",
    reactifySourceDirectory := LibrarySources.directory("com.outr" %% "reactify" % reactifyVersion,
      Some("EVERYUI_REACTIFY_SOURCES"), file("target").getAbsoluteFile).value,
    // the build excludes reactify_3 everywhere, and its sources jar is fetched with this project's resolution (it has
    // no dependency of its own for the exclusion to keep out)
    excludeDependencies := Nil,
    Compile / unmanagedSourceDirectories := Nil,
    Compile / sourceGenerators += reactifySources.taskValue,
    Compile / scalacOptions ++= Seq("-Yretain-trees"),
    publish / skip := true,
    emitRoku := emitRokuTask("out-roku", "ReactifyProbe", Def.task(Seq.empty[File])).value
  )

// --- reactive-test: reactify's behaviour, on the JVM and on the Roku ---------
// The ACCEPTANCE TEST for running reactify unmodified on the Roku. The same
// program runs natively (`sbt reactiveTest/run`, the expected output) and is
// emitted with reactify compiled through (`sbt reactiveTest/emitRoku`,
// sideloaded and read off the debug console by tools/roku-acceptance.sh). The
// two outputs must be identical, line for line.
lazy val reactiveTest = (project in file("reactive-test"))
  .dependsOn(reactive)
  .settings(
    name := "everyui-reactive-test",
    publish / skip := true,
    Compile / scalacOptions ++= Seq("-Yretain-trees"),
    Compile / run / fork := true,
    emitRoku := emitRokuTask("out-roku", "ReactifyTest", reactiveLibrary).value,
    emitSwift := emitSwiftTask("out-swift", reactiveLibrary).value
  )

// ─── the render-node seam: one shared UI layer, a backend per platform ──────
//
// `shared/` is the portable UI layer (Prop, Component, Label, animation) plus
// the apps. It names `everyui.render.RenderNode` but never a DOM or
// SceneGraph type; each backend project supplies its OWN RenderNode source
// root, so the backend is chosen at COMPILE time (the Scala.js / Scala Native
// pattern) rather than by subtype dispatch.
lazy val sharedSources = (file("shared") / "src" / "main" / "scala").getAbsoluteFile
lazy val appSources = (file("app") / "src" / "main" / "scala").getAbsoluteFile
lazy val protocolSources = (file("app") / "protocol" / "src" / "main" / "scala").getAbsoluteFile   // the demo's wire types, shared with server/
lazy val networkSources = (file("network") / "src" / "main" / "scala").getAbsoluteFile
/** A log's plain model (`everyui.log.LogEvent` and its kin on the wire, LogLevel and LogClassifier): no more than Scala,
  * in the shared layer; the network module's codecs for it (LogWire) and a server's log (LogBacklog) are compiled with it
  * where the shared layer is not. */
lazy val logModelSources = (file("shared") / "src" / "main" / "scala" / "everyui" / "log" / "model").getAbsoluteFile
/** The origins an app holds to a key (`everyui.network.PinnedOrigins`): in the shared layer, whose pictures and videos
  * keep to them, and compiled with the network module where the shared layer is not. */
lazy val pinnedSources = (file("shared") / "src" / "main" / "scala" / "everyui" / "network").getAbsoluteFile
/** The example app's demos of what only the web, the desktop and Android run (lists, pickers): the Roku and tvOS
  * compile `app/native` in their place, which runs none of them (tvOS then `app/apple` for that, with a few). */
def demoSources(backend: String): File =
  (file("app") / (if (backend == "native") "native" else "full") / "src" / "main" / "scala").getAbsoluteFile
def networkBackend(name: String): File = (file("network") / name / "src" / "main" / "scala").getAbsoluteFile
/** A backend's source roots: the framework (`shared/`), the example app (`app/`), the network module and its
  * backend, and its pieces over the UI layer (`network/files`: a picked file as a form part) — with Spice's own client
  * where Spice runs (`spice = true`: the JVM and JS backends), and there the store's fabric codec (`network/fabric`),
  * which needs both the UI layer and fabric. */
def backendSources(backend: String, spice: Boolean): Seq[File] =
  Seq(sharedSources, appSources, demoSources(backend), protocolSources, networkSources, networkBackend(backend),
    networkBackend("files")) ++
    (if (spice) Seq(networkBackend("spice"), networkBackend("fabric")) else Nil)

// --- published: what an app outside this build depends on (CONSUMING.md) ----------------------------------------
// `sbt publishLocal` publishes these, and only these:
//
//   everyui-web           (Scala.js)   the shared UI layer over the DOM backend
//   everyui-desktop       (JVM)        the shared UI layer over JavaFX, with the network module
//   everyui-android       (JVM)        the shared UI layer over Android's Views, with the network module
//   everyui-qt            (Native)     the shared UI layer over Qt 6 Widgets, its C++ as resources, with the network module
//   everyui-qt-web        (Native)     web guests in embeds on the Qt backend, over Qt WebEngine
//   everyui-qt-media      (Native)     players and voice audio on the Qt backend, over Qt Multimedia
//   everyui-qt-jvm        (JVM 22+)    the same Qt backend on the JVM, its C++ a shared library called through FFM
//   everyui-qt-jvm-web, everyui-qt-jvm-media (JVM 22+)    its embeds' guests, and its players and voice audio
//   everyui-monaco-qt-jvm, everyui-terminal-qt-jvm (JVM 22+)    Monaco and the terminal on it, their files as resources
//   everyui-qt-jvm-natives-linux-x86_64     its libraries, built against Qt 6.4 in a container (QtFloor)
//   everyui-roku          (JVM, TASTy) the shared UI layer over SceneGraph, with the network module, for the compiler
//   everyui-tvos          (JVM, TASTy) the shared UI layer over UIKit, with the network module, for the compiler
//   everyui-compiler      (JVM)        Scala 3 TASTy to BrightScript and Swift, which the sbt plugin runs
//   everyui-compiler-api  (JVM)        `@native`, which the Roku and tvOS facades are written with
//   everyui-network       (JVM and JS) HTTP and DurableSocket with Spice as the core: the web's, and a server's
//   everyui-seo           (JVM and JS) what an app's server writes for search and answer engines
//   everyui-photoplace    (JVM)        a photo's or a video's place blanked in its bytes, for a server
//   everyui-monaco        (Scala.js)   Monaco as EveryUI components
//   sbt-everyui           (sbt 2)      an app's build: web targets, and packaging for the other platforms
//
// The shared layer names `everyui.render.RenderNode` and a backend supplies it at compile time, so it ships inside
// each backend's artifact rather than as a core of its own. reactify comes as its published snapshot here (4.2.1,
// what the `reactive` project compiles from source), which evicts the older release Spice depends on.
lazy val reactifyVersion = "4.3.1"
/** The commit a published artifact is built from, "-dirty" after it when the tree had uncommitted changes: written into
  * each published jar's manifest as EveryUI-Commit, so an app's build can say which EveryUI it has (sbt-everyui's
  * everyuiCommit) while the version stays 0.1.0-SNAPSHOT. */
lazy val builtFrom: String = {
  import scala.sys.process.*
  val sha = scala.util.Try(Process(Seq("git", "rev-parse", "HEAD"), file(".")).!!.trim).getOrElse("unknown")
  val dirty = scala.util.Try(Process(Seq("git", "status", "--porcelain"), file(".")).!!.trim.nonEmpty).getOrElse(false)
  if (dirty) sha + "-dirty" else sha
}
/** What every published artifact is: published, its commit in its manifest, and EveryUI's LICENSE, NOTICE and
  * THIRD-PARTY.md in its jar's META-INF (the third-party licences beside what carries them: sharedLicenses, and the
  * `licenses/` of Monaco's, xterm.js's, hls.js's and LiveKit's files). */
lazy val published = Seq(publish / skip := false,
  Compile / packageBin / packageOptions += Package.ManifestAttributes("EveryUI-Commit" -> builtFrom),
  Compile / resourceGenerators += bundled("META-INF",
    root => Seq(root / "LICENSE", root / "NOTICE", root / "THIRD-PARTY.md")).taskValue)

/** `files` (from the build's root) as resources under `path` in a published jar, for the sbt plugin to take out. */
def bundled(path: String, files: File => Seq[File]): Def.Initialize[Task[Seq[File]]] = Def.task {
  val dir = (Compile / resourceManaged).value / path
  files((ThisBuild / baseDirectory).value).map { f =>
    val copy = dir / f.getName
    IO.copyFile(f, copy)
    copy
  }
}

/** The notification service extension of an Apple app (AppleApp.noticeExtension): its own files, and the runtime file the
  * app is built with too. */
def noticeExtensionFiles(root: File): Seq[File] =
  Seq("NoticeService.swift", "NoticeOpener.swift", "Info.plist").map(n => root / "swift" / "extension" / n) :+
    (root / "swift" / "runtime" / "NoticeKitRuntime.swift")

/** The example's translations (assets/l10n), at their paths in an Apple bundle, a Roku package and an APK's assets,
  * where `Strings` reads them as `/l10n/app_<code>.arb` (demo=net). */
def exampleTranslations(root: File): Seq[(String, File)] =
  (root / "assets" / "l10n" * "*.arb").get().map(f => ("l10n/" + f.getName, f))

/** The Chinese words of the example's demo=remote (RemoteDemo.chinese, the same), which a split channel's CJK face is
  * cut to. */
lazy val remoteDemoWords = "远程资源：图片、声音和文字"

/** EveryUI's fonts (and Material Icons' codepoints), in each backend's jar under everyui/fonts/, which an app copies out
  * (sbt-everyui's everyuiFonts, and everyuiWebFonts on the web). */
lazy val fontResources = bundled("everyui/fonts", root => (root / "assets" / "fonts" * ("*.ttf" | "*.codepoints")).get())

/** The licences of what every backend's jar carries of others': the fonts' (assets/licenses: Open Sans's and Roboto
  * Mono's OFL, Material Icons' Apache 2.0, whose codepoints MaterialIcon was generated from) and gemoji's MIT
  * (assets/emoji, whose table EmojiData was generated from), under META-INF/licenses/. */
lazy val sharedLicenses = Def.task {
  val dir = (Compile / resourceManaged).value / "META-INF" / "licenses"
  val root = (ThisBuild / baseDirectory).value
  ((root / "assets" / "licenses" * "*.txt").get().map(f => f -> f.getName) :+
    (root / "assets" / "emoji" / "LICENSE" -> "gemoji.txt")).map { case (f, name) =>
    IO.copyFile(f, dir / name)
    dir / name
  }
}

/** A published backend's jar compiles the shared layer, the backend (`backend/src/main/scala`), and the network module
  * with the backend's side of it (`network`), as the example app compiles them: with Spice's own client and the store's
  * fabric codec where Spice runs (`spice = true`: the desktop and Android). The web's network module is everyui-network. */
def publishedSources(backend: String, network: String, spice: Boolean): Seq[File] =
  Seq(sharedSources, (file(backend) / "src" / "main" / "scala").getAbsoluteFile, networkSources, networkBackend(network),
    networkBackend("files")) ++
    (if (spice) Seq(networkBackend("spice"), networkBackend("fabric")) else Nil)

// --- web: the DOM backend -----------------------------------------------------
// Real Scala.js over the live DOM (see web/src/.../RenderNode.scala for why), with the shared layer compiled in. The
// example app's bundle is still built by scala-cli (web/project.scala), which compiles the same sources with the app:
//
//   mkdir -p web/out-js && cp web/index.html web/webview.html web/sandbox.html web/out-js/ && cp -r assets/images assets/fonts web/out-js/
//   scala-cli --power package web -o web/out-js/main.js -f   (add --js-mode release for Closure)
//     (with --js-es-version es5_1, the ES 5.1 the oldest TV reads: webOS 3's Chromium 38; es2015 for webOS 4's 53)
//   sbt server/run                                           (serves web/out-js)
lazy val web = (project in file("web"))
  .enablePlugins(ScalaJSPlugin)
  .settings(published)
  .settings(
    name := "everyui-web",
    description := "EveryUI's UI layer over the DOM, for Scala.js",
    sourcesInBase := false,   // web/project.scala is scala-cli's
    Compile / unmanagedSourceDirectories += sharedSources,
    libraryDependencies ++= Seq(
      "org.scala-js" %% "scalajs-dom" % "2.8.1",
      "com.outr" %% "reactify" % reactifyVersion,
      // the Task a web worker's asks answer with (everyui.worker), as the network module's answer
      "com.outr" %% "rapid-core" % rapidVersion
    ),
    Compile / resourceGenerators += fontResources.taskValue,
    Compile / resourceGenerators += sharedLicenses.taskValue,
    // hls.js, for a browser with no HLS of its own: served next to the page (project/HlsAssets.scala)
    Compile / resourceGenerators += Def.task(HlsAssets.generate(streams.value.log.info(_), (Compile / resourceManaged).value)).taskValue,
    // pdf.js, for a PdfView: served next to the page, loaded the first time a PDF is opened (project/PdfJsAssets.scala)
    Compile / resourceGenerators += Def.task(PdfJsAssets.generate(streams.value.log.info(_), (Compile / resourceManaged).value)).taskValue,
    // LiveKit's client, for a call (everyui.call): served next to the page, loaded once a call connects
    // (project/LiveKitAssets.scala)
    Compile / resourceGenerators += Def.task(LiveKitAssets.generate(streams.value.log.info(_),
      (ThisBuild / baseDirectory).value / "NOTICE", (Compile / resourceManaged).value)).taskValue,
    // the example app as an LG webOS TV app: `web/webosPackage` packages its web build in web/out-js (scala-cli's, as
    // tools/check.sh stages it) as web/target/webos/com.everyui.example_<version>_all.ipk (`?demo=` is no launch
    // parameter there: `webosLaunch demo=tv`)
    everyuiWebOS := Some(WebOSApp(id = "com.everyui.example", version = version.value.takeWhile(c => c.isDigit || c == '.'),
      vendor = "EveryUI", title = "EveryUI Example", icon = (ThisBuild / baseDirectory).value / "assets" / "images" / "everyui-mark.png")),
    webosBundle := Def.uncached(baseDirectory.value / "out-js")
  )

// --- network, published: the module and its backend, for the JVM and the browser ------------------------------
// (the `network` project below is the probe and the Roku/tvOS spike, over the same sources)
lazy val networkJvm = (project in file("network/jvm"))
  .settings(published)
  .settings(
    name := "everyui-network",
    description := "EveryUI's HTTP and DurableSocket, with Spice as the core",
    // the published reactify, not the source tree: nothing here needs excluding
    excludeDependencies := Nil,
    Compile / unmanagedSourceDirectories ++= Seq(networkSources, networkBackend("spice"), logModelSources, pinnedSources),
    libraryDependencies ++= Seq(
      "com.outr" %% "spice-core" % spiceVersion,
      "com.outr" %% "spice-client-jvm" % spiceVersion,
      "com.outr" %% "reactify" % reactifyVersion,
      // its own code reads and writes JSON (Network, FormPart): named, rather than the release spice-core brings
      "org.typelevel" %% "fabric-io" % fabricVersion,
      // Android's client (OkHttp), tried here against an HTTP/2 server whose connections go dead (DeadConnectionSpec)
      "org.scalatest" %% "scalatest" % "3.2.20" % Test,
      "com.outr" %% "spice-client-okhttp" % spiceVersion % Test,
      "com.squareup.okhttp3" % "mockwebserver3" % okhttpVersion % Test,
      "com.squareup.okhttp3" % "okhttp-tls" % okhttpVersion % Test
    )
  )

// on the web it also carries the store's fabric codec (everyui.store.FabricCodec), for which it takes everyui-web, and
// its pieces over the UI layer (network/files)
lazy val networkJs = (project in file("network/js"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(published)
  .settings(
    name := "everyui-network",
    description := "EveryUI's HTTP and DurableSocket, with Spice as the core",
    Compile / unmanagedSourceDirectories ++= Seq(networkSources, networkBackend("spice"), networkBackend("fabric"), networkBackend("files")),
    libraryDependencies ++= Seq(
      "com.outr" %% "spice-client" % spiceVersion,
      // spice-core_sjs1 as published locally lists its dependencies by their JVM names (reactify_3 is excluded
      // build-wide, and so in this module's POM): the Scala.js builds of them are named here
      "org.typelevel" %% "fabric-io" % fabricVersion,
      "com.outr" %% "rapid-core" % rapidVersion,
      "com.outr" %% "scribe" % "3.19.1",
      "com.outr" %% "profig" % "3.7.1",
      "com.outr" %% "reactify" % reactifyVersion,
      // UUID.randomUUID (the durable client id) needs SecureRandom, which Scala.js keeps in its own library
      ("org.scala-js" %% "scalajs-java-securerandom" % "1.0.0").cross(CrossVersion.for3Use2_13)
    )
  )

// --- roku: the SceneGraph backend --------------------------------------------
lazy val roku = (project in file("roku"))
  .dependsOn(reactive, compilerApi)
  .settings(
    name := "everyui-roku-example",   // the example app; everyui-roku is the published backend
    publish / skip := true,
    Compile / scalacOptions ++= Seq("-Yretain-trees"),
    Compile / unmanagedSourceDirectories ++= backendSources("native", spice = false),
    libraryDependencies += "com.outr" %% "spice-core" % spiceVersion,
    emitRoku := {
      val outDir = emitRokuTask("out-roku", "EveryUI", networkLibraries).value
      // The shared image assets are the SAME files the web bundle serves, so the two backends are compared on
      // identical pixels; the channel's own icons and splash screens are roku/images (tools/make-icons.py).
      val root = (ThisBuild / baseDirectory).value
      RokuChannel.assemble(outDir, root / "roku" / "runtime", Seq(root / "assets" / "images"), Seq(root / "assets" / "fonts"),
        (root / "assets" / "sounds" * "*.wav").get().map(f => ("sounds/" + f.getName, f)) ++ exampleTranslations(root),
        Some(baseDirectory.value / "images"))
      // -Deveryui.rokuAssets=<base>: split as an app's channel is (RokuChannel.remote), its pictures, its other faces,
      // its sounds and its French to roku/out-roku-assets for <base> to serve (http only for a test: brs-engine has no
      // https), with the Arabic and CJK faces cut to demo=remote's words; otherwise every file ships, held to the
      // budget
      val log = streams.value.log
      sys.props.get("everyui.rokuAssets") match {
        case Some(base) =>
          RokuChannel.fallbackFonts(log.info(_), outDir, remoteDemoWords)
          RokuChannel.remote(log.info(_), log.warn(_), outDir, RokuRemote(base, allowHttp = base.startsWith("http://")),
            baseDirectory.value / "out-roku-assets")
        case None => RokuChannel.budget(log.info(_), outDir)
      }
      outDir
    },
    demoCheck := {
      val failed = RokuDemos.check(emitRoku.value, baseDirectory.value / "out-roku-demos", streams.value.log.info(_))
      if (failed.nonEmpty)
        sys.error("roku/demoCheck: " + failed.size + " demo(s) stopped in brs-engine (consoles in roku/out-roku-demos):\n" +
          failed.mkString("\n"))
    }
  )

// --- server: serves the web build over Spice --------------------------------
// Replaces `python3 -m http.server`. Spice is outr's own HTTP stack (youi's
// example server used it too), so the backend is part of the system rather than
// a dev-only prop — where API endpoints, WebSocket hot-reload or OpenAPI go
// when the framework needs them. Consumed from ~/.ivy2/local.
lazy val spiceVersion = "1.10.23-SNAPSHOT"
// rapid, which spice is built on, for the network module's Scala.js build and Qt's, which name it themselves
lazy val rapidVersion = "2.10.0"
// the OkHttp spice-client-okhttp is built on, for the network's tests of it
lazy val okhttpVersion = "5.5.1"

// --- seo: what a page says to search and answer engines, written by an app's server -------------------------
// Plain Scala over the shared PageMeta and Alternate (every backend has those); the rest (the page's content as HTML
// and Markdown, JSON-LD, sitemap.xml, robots.txt, llms.txt) is the server's alone, kept out of shared so no device
// build carries it. An app's server compiles these two source directories in.
lazy val seo = (project in file("seo"))
  .settings(published)
  .settings(
    name := "everyui-seo",
    description := "What an EveryUI app's server writes for search and answer engines",
    Compile / unmanagedSourceDirectories += sharedSources / "everyui" / "seo",
    // the build's side of the well-known files (sbt-support's AppDomains), checked against the server's
    Test / unmanagedSourceDirectories += (ThisBuild / baseDirectory).value / "sbt-support" / "src" / "main" / "scala",
    libraryDependencies ++= Seq("org.scalatest" %% "scalatest" % "3.2.20" % Test,
      "com.aayushatharva.brotli4j" % "brotli4j" % brotli4jVersion % Test,
      // and the JSON its web app manifest is written in (WebAppManifest)
      "org.typelevel" %% "fabric-core" % fabricVersion % Test)
  )

// The same for the browser, for a page that writes its own structured data (JsonLd) and head: everyui-seo for
// Scala.js. The shared PageMeta and Alternate come with everyui-web, so they are not compiled in again here, and
// WellKnown (and WellKnownAnswer, over it), which read files, and PasskeyPage, which a server serves, are the server's
// alone.
lazy val seoJs = (project in file("seo/js"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(published)
  .settings(
    name := "everyui-seo",
    description := "What an EveryUI app's server writes for search and answer engines",
    Compile / unmanagedSourceDirectories += (ThisBuild / baseDirectory).value / "seo" / "src" / "main" / "scala",
    Compile / unmanagedSources / excludeFilter := HiddenFileFilter || "WellKnown.scala" || "WellKnownAnswer.scala" || "PasskeyPage.scala"
  )

// --- photoplace: a photo's place, blanked in its bytes, for a server -------------------------------------------
// PhotoPlace and what it reads files with, plain Scala and nothing else: every backend has them in its own artifact, so
// this one is for a server, which cannot take the word of whatever sent it a file.
lazy val photoPlace = (project in file("photoplace"))
  .settings(published)
  .settings(
    name := "everyui-photoplace",
    description := "Where a photo or a video was taken, blanked in the file's bytes, for a server",
    Compile / unmanagedSourceDirectories += sharedSources / "everyui" / "file" / "place",
    Compile / unmanagedSources ++= Seq("PhotoPlace.scala", "PlaceResult.scala")
      .map(n => sharedSources / "everyui" / "file" / n)
  )

/** brotli4j, which the plugin compresses with (as this build's meta-build does, project/plugins.sbt). */
lazy val brotli4jVersion = "1.23.0"

// --- sbt-everyui: an app's build side, published as an sbt plugin -----------------------------------------------
// For the web, everyuiWebTarget (JS, WebAssembly, or both with the loader choosing), everyuiWebScripts, and the plain
// helpers (WebApp, AppDomains, WebScripts); for the other platforms, the packaging helpers (AndroidApk, AndroidRuntime,
// Aars, RokuChannel, AppleApp) and the tasks that take what they need out of the published backends (everyuiCompiler,
// everyuiEmitLibraries, everyuiRokuRuntime, everyuiFonts, …). Compiled with sbt 2's own Scala; the helpers in
// src/main/scala are plain Scala (and brotli4j) an app's build can also compile from source (CONSUMING.md), the plugin in
// src/plugin/scala needs sbt, Scala.js, Scala Native and ASM. This build compiles both into its own meta-build
// (project/plugins.sbt).
lazy val sbtEveryui = (project in file("sbt-support"))
  .enablePlugins(SbtPlugin)
  .settings(published)
  .settings(
    name := "sbt-everyui",
    description := "EveryUI's sbt 2 plugin: web targets, and packaging for every other platform",
    scalaVersion := "3.8.4",
    Compile / unmanagedSourceDirectories += baseDirectory.value / "src" / "plugin" / "scala",
    addSbtPlugin("org.scala-js" % "sbt-scalajs" % "1.22.0"),
    // Scala Native for EveryUIQtPlugin, at this build's own (project/plugins.sbt): nothing of it is enabled but by a
    // project that enables EveryUIQtPlugin
    addSbtPlugin("org.scala-native" % "sbt-scala-native" % nativeVersion),
    // asm itself too: asm-tree names it, but a plugin's own dependencies are not always followed that far
    libraryDependencies ++= Seq("org.ow2.asm" % "asm" % "9.10.1", "org.ow2.asm" % "asm-tree" % "9.10.1"),
    // Brotli at its best for a web bundle (WebBundle.precompress) and its fonts (Woff2): Google's encoder, natively
    libraryDependencies += "com.aayushatharva.brotli4j" % "brotli4j" % brotli4jVersion,
    // fabric's JSON for what an app adds to its web app manifest (WebAppManifest.extra), built for Scala 3.3, which
    // sbt 2's Scala reads
    libraryDependencies += "org.typelevel" %% "fabric-core" % fabricVersion,
    // the release the plugin belongs to (everyuiVersion), which fetches the compiler at the same one
    Compile / resourceGenerators += Def.task {
      val out = (Compile / resourceManaged).value / "everyui" / "sbt" / "everyui.properties"
      IO.write(out, s"version=${version.value}\n")
      Seq(out)
    }.taskValue
  )

@transient val serverClasspath = taskKey[File]("Compile the server and write its runtime classpath to server/out/classpath.txt")

lazy val server = (project in file("server"))
  .dependsOn(reactive)   // spice's reactify is the source tree, not the published jar (excluded above)
  .settings(
    name := "everyui-server",
    publish / skip := true,
    libraryDependencies ++= Seq(
      "com.outr" %% "spice-server" % spiceVersion,
      "com.outr" %% "spice-server-undertow" % spiceVersion
    ),
    // The web root is resolved relative to the BUILD root, not server/.
    run / baseDirectory := (ThisBuild / baseDirectory).value,
    Compile / unmanagedSourceDirectories += protocolSources,
    // a log streamed to the example's demo=logs (LogBacklog): its plain model, their codecs and the server's log
    Compile / unmanagedSourceDirectories ++= Seq(logModelSources, networkSources / "everyui" / "log",
      networkBackend("spice") / "everyui" / "log"),
    Compile / run / fork := true,
    run / connectInput := true,
    serverClasspath := {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val out = baseDirectory.value / "out" / "classpath.txt"
      IO.write(out, cp.mkString(java.io.File.pathSeparator))
      out
    }
  )

// --- tvos: the UIKit backend, through the Swift compiler ----------------------
// The Roku backend's twin: the same @native facade names, implemented by
// swift/runtime/UniversalRuntime.swift over UIKit. `tvos/emitSwift` emits the
// program with reactify compiled through; tools/tvos-run.sh builds the app on
// the Mac and runs it on the Apple TV simulator.
lazy val tvos = (project in file("tvos"))
  .dependsOn(reactive, compilerApi)
  .settings(
    name := "everyui-tvos-example",   // the example app; everyui-tvos is the published backend
    publish / skip := true,
    everyuiAppleInfoPlist := (ThisBuild / baseDirectory).value / "swift" / "app" / "Info.plist",
    Compile / scalacOptions ++= Seq("-Yretain-trees"),
    // (an Apple TV runs a few of app/full's demos, which app/apple picks: a pinned origin's, what is kept sealed)
    Compile / unmanagedSourceDirectories ++= backendSources("native", spice = false).filterNot(_ == demoSources("native")),
    Compile / unmanagedSourceDirectories += (file("app") / "apple" / "src" / "main" / "scala").getAbsoluteFile,
    Compile / unmanagedSources ++= Seq("PinnedDemo.scala", "PickerDemo.scala").map(n =>
      (file("app") / "full" / "src" / "main" / "scala" / "everyui" / "app" / n).getAbsoluteFile),
    libraryDependencies += "com.outr" %% "spice-core" % spiceVersion,
    emitSwift := {
      val outDir = emitSwiftTask("out-swift", networkLibraries).value
      val root = (ThisBuild / baseDirectory).value
      val swift = root / "swift"
      // the example's app icons (tools/make-icons.py)
      AppleApp.assemble(outDir, Seq(swift / "runtime" / "ScalaRuntime.swift", swift / "runtime" / "WorkRuntime.swift",
        swift / "runtime" / "CollectionsRuntime.swift", swift / "runtime" / "MutableRuntime.swift",
        swift / "runtime" / "UniversalRuntime.swift", swift / "runtime" / "LooksRuntime.swift",
        swift / "runtime" / "MediaRuntime.swift",
        swift / "runtime" / "PlayRuntime.swift",
        swift / "runtime" / "PdfRuntime.swift",
        swift / "runtime" / "WordsRuntime.swift",
        swift / "runtime" / "WordPicturesRuntime.swift",
        swift / "runtime" / "WindowsRuntime.swift",
        swift / "runtime" / "HandsRuntime.swift",
        swift / "runtime" / "PagesRuntime.swift",
        swift / "runtime" / "PinRuntime.swift", swift / "runtime" / "RelayRuntime.swift",
        swift / "runtime" / "SealRuntime.swift", swift / "runtime" / "NoticeKitRuntime.swift",
        swift / "runtime" / "NoticeRuntime.swift", swift / "runtime" / "SignInRuntime.swift",
        swift / "runtime" / "SystemRuntime.swift", swift / "runtime" / "RichRuntime.swift",
        swift / "runtime" / "TextRuntime.swift", swift / "app" / "main.swift"),
        everyuiAppleInfoPlist.value,
        Some(swift / "app" / "Assets.xcassets"), Seq(root / "assets" / "images"), Seq(root / "assets" / "fonts"),
        exampleTranslations(root))
      // demo=webview's pages, in the bundle beside the app as they are beside the web build
      Seq("webview.html", "sandbox.html").foreach(p => IO.copyFile(root / "web" / p, outDir / p))
      // and demo=pages' embed's guest, where an app's are (AppleApp.embeds)
      IO.copyFile(root / "web" / "embed" / "host.html", outDir / "everyui-demo" / "1" / "host.html")
      // the release and the build's number as Android's example has them (Platform.appVersionName, appVersion)
      AppleApp.version(outDir, version.value, 1)
      // a video in a corner of the screen, and the media servers nearby (demo=corner)
      val plist = outDir / "Info.plist"
      val words = IO.read(plist)
      val end = words.lastIndexOf("</dict>")
      IO.write(plist, words.substring(0, end) + "  <key>UIBackgroundModes</key><array><string>audio</string></array>\n" +
        "  <key>NSLocalNetworkUsageDescription</key><string>To find the media servers on your network.</string>\n" +
        words.substring(end))
      // and why it listens (demo=richedit)
      AppleApp.purposes(outDir, "NSMicrophoneUsageDescription" -> "To write down what you say",
        "NSSpeechRecognitionUsageDescription" -> "To turn what you say into words")
      // its notifications on an iPhone or an iPad, with the extension tools/tvos-run.sh --ios builds (demo=notices)
      AppleApp.notices(outDir)
      AppleApp.noticeExtension(outDir, noticeExtensionFiles(root))
      // and several windows on an iPad (demo=windows)
      AppleApp.windows(outDir)
      outDir
    },
    macCheck := Def.taskDyn {
      val log = streams.value.log
      TvosMacCheck.reachable() match {
        case Left(why) => Def.task(TvosMacCheck.notRun(why, log))
        case Right(()) => Def.task(TvosMacCheck.check(emitSwift.value, (ThisBuild / baseDirectory).value,
          baseDirectory.value / "out-mac-check", log))
      }
    }.value,
    iosWebCheck := Def.taskDyn {
      val log = streams.value.log
      IosWebCheck.reachable() match {
        case Left(why) => Def.task(IosWebCheck.notRun(why, log))
        case Right(()) => Def.task(IosWebCheck.check(emitSwift.value, (ThisBuild / baseDirectory).value,
          baseDirectory.value / "out-ios-web-check", log))
      }
    }.value,
    iosInputCheck := Def.taskDyn {
      val log = streams.value.log
      IosWebCheck.reachable() match {
        case Left(why) => Def.task(IosInputCheck.notRun(why, log))
        case Right(()) => Def.task(IosInputCheck.check(emitSwift.value, (ThisBuild / baseDirectory).value,
          baseDirectory.value / "out-ios-input-check", log))
      }
    }.value
  )

// --- desktop: the JavaFX backend ---------------------------------------------
// JavaFX's retained scene graph (Pane, Text, ImageView) on the JVM — DESIGN.md's
// near-term desktop path, to ship later as a GraalVM native image.
//
//   sbt desktop/run                 a 1920x1080 window
//   tools/check.sh                  freezes a frame under Xvfb and compares it
lazy val javafxVersion = EveryUILibraries.javafxVersion
lazy val pdfboxVersion = "3.0.8"
lazy val javafxPlatform = EveryUILibraries.javafxPlatform
@transient val desktopClasspath = taskKey[File]("Compile the desktop backend and write its runtime classpath to desktop/out/classpath.txt")

lazy val desktop = (project in file("desktop"))
  .dependsOn(reactive)
  .settings(
    name := "everyui-desktop-example",   // the example app; everyui-desktop is the published backend
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= backendSources("jvm", spice = true),
    Compile / unmanagedSourceDirectories += (file("app") / "desktop" / "src" / "main" / "scala").getAbsoluteFile,   // the example's launcher
    libraryDependencies += "com.outr" %% "spice-client-jvm" % spiceVersion,
    // a PdfView's renderer on the JavaFX desktop: Apache PDFBox (Apache-2.0, pure Java)
    libraryDependencies += "org.apache.pdfbox" % "pdfbox" % pdfboxVersion,
    libraryDependencies ++= Seq("base", "graphics", "controls", "media").map(m => ("org.openjfx" % s"javafx-$m" % javafxVersion).classifier(javafxPlatform)),
    // the faces on the classpath as the published everyui-desktop carries them, where Host.font finds a face its
    // assets lack (FaceResourceSpec)
    Compile / resourceGenerators += fontResources.taskValue,
    // the focus layer checked against real nodes (FocusSpec), on a JavaFX thread of its own
    libraryDependencies += "org.scalatest" %% "scalatest" % "3.2.20" % Test,
    Test / fork := true,
    SpecExit.forkedSpecs,
    // a spec that finds something not let go of says what holds it (LeakPaths): the classes loaded, and the JDK's own
    // collections, read by reflection (the concurrent ones too: through a ConcurrentHashMap or a timer's queue it could
    // not see, and DisposeSpec's one failure, on a loaded machine, named no holder)
    Test / javaOptions ++= forkedJvm ++ Seq("--add-opens=java.base/java.lang=ALL-UNNAMED", "--add-opens=java.base/java.util=ALL-UNNAMED",
      "--add-opens=java.base/java.util.concurrent=ALL-UNNAMED"),
    // and native access, as an app's own library opened through FFM needs it (NativeLibrarySpec)
    Test / javaOptions += "--enable-native-access=ALL-UNNAMED",
    // the specs share one `ui` and one window, so they take turns
    Test / parallelExecution := false,
    Test / testForkedParallel := false,
    // and no bus of the desktop's: a spec that reaches one (the notices' server, the windows' primary) passes its own bus
    // explicitly, so nothing here ever reaches the session's (its notification server, its portal)
    Test / envVars ++= Map("DBUS_SESSION_BUS_ADDRESS" -> "unix:path=/nonexistent/everyui-desktop-spec-bus"),
    // the bundled faces are found from the build's root, as the app finds them
    Test / baseDirectory := (ThisBuild / baseDirectory).value,
    // the web's choice of which faces words wait for (FaceWait), plain Scala, checked here with the rest
    Test / unmanagedSources += (file("web") / "src" / "main" / "scala" / "everyui" / "render" / "FaceWait.scala").getAbsoluteFile,
    // and what an LG TV's runtime says of itself and launches the app with (WebOSFacts, LaunchParams), what it
    // asks its Application Manager (WebOSApps), where an address goes (HostUrls, AppHost), when its keyboard on the
    // screen lets a field go (SystemKeyboard) and its units (TvUnits), a key named by its code where the engine names
    // none (KeyCodes), and whether its engine is a slow one (TvEngine), plain Scala too
    Test / unmanagedSources ++= Seq("WebOSFacts.scala", "WebOSApps.scala", "LaunchParams.scala", "SystemKeyboard.scala", "TvUnits.scala",
      "KeyCodes.scala", "TvEngine.scala", "HostUrls.scala", "AppHost.scala", "VizioFacts.scala")
      .map(n => (file("web") / "src" / "main" / "scala" / "everyui" / "render" / n).getAbsoluteFile),
    // and Qt's AES-GCM, plain Scala, checked here against the known answers and the JDK's (AesGcmSpec, AesGcmJceSpec)
    Test / unmanagedSources += (networkBackend("qt") / "everyui" / "secure" / "AesGcm.scala").getAbsoluteFile,
    // and the player's: the MIME types codecs are asked as (CodecMime), what a TV says it shows (WebOSDisplay), an HLS
    // playlist's renditions (HlsRenditions) and WebVTT subtitles (HlsVtt), SubRip as WebVTT (SubRipVtt), the seeks that
    // land a place (ResumeSeek), whether a move let a video's source go (MoveReset), and the surface's pixel ratio
    // (SurfaceRatio), how a box is cut to itself (BoxClip), a colour written for an engine without `#rrggbbaa`
    // (CssColour), and the subtitles EveryUI draws: where (CueDrawing, CuePlace) and their words (CueText)
    Test / unmanagedSources ++= Seq("CodecMime.scala", "WebOSDisplay.scala", "HlsRendition.scala", "HlsRenditions.scala",
      "HlsVtt.scala", "SubRipVtt.scala", "ResumeSeek.scala", "MoveReset.scala", "SurfaceRatio.scala", "BoxClip.scala", "CssColour.scala",
      "CueDrawing.scala", "CuePlace.scala", "CueText.scala").map(n => (file("web") / "src" / "main" / "scala" / "everyui" / "render" / n).getAbsoluteFile),
    // and how Android starts another app for a link (IntentPlan), when a track choice reopens a file (TrackReopen) and
    // the player's sockets closed at once (MediaSockets), the players let go kept until released (Leftovers), the size a
    // picture is decoded at (PictureSample) and the trim levels as memory pressure (TrimPressure), plain Scala as well
    Test / unmanagedSources ++= Seq("IntentPlan.scala", "TrackReopen.scala", "MediaSockets.scala", "Leftovers.scala",
      "PictureSample.scala", "TrimPressure.scala")
      .map(n => (file("android") / "src" / "main" / "scala" / "everyui" / "render" / n).getAbsoluteFile),
    // the web service worker's reading of a Markdown push (WebPushText), plain Scala, checked against PushText here
    Test / unmanagedSources += (file("sbt-support") / "src" / "main" / "scala" / "everyui" / "sbt" / "WebPushText.scala").getAbsoluteFile,
    // and Health Connect's plain side (everyui-health-android): its records made into HealthRecords, its permissions,
    // its state, and its paging and changes over the client's seam, with the build's HealthUse they agree with
    Test / unmanagedSources ++= Seq("ConnectClient", "ConnectChanges", "ConnectDevice", "ConnectMedical",
      "ConnectMedicalPage", "ConnectPage", "ConnectRecord", "ConnectSample", "ConnectStage", "ConnectStatus",
      "HealthFailures", "HealthPermissions", "HealthReader", "HealthRecords")
      .map(n => (file("health") / "android" / "src" / "main" / "scala" / "everyui" / "health" / (n + ".scala")).getAbsoluteFile),
    Test / unmanagedSources += (file("sbt-support") / "src" / "main" / "scala" / "everyui" / "sbt" / "HealthUse.scala").getAbsoluteFile,
    // the memory cases (MemorySpec), the same the web's memory check measures
    Test / unmanagedSourceDirectories += memoryCaseSources,
    Compile / mainClass := Some("everyui.desktop.DesktopApp"),
    Compile / run / fork := true,
    run / baseDirectory := (ThisBuild / baseDirectory).value,
    desktopClasspath := {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val out = baseDirectory.value / "out" / "classpath.txt"
      IO.write(out, cp.mkString(java.io.File.pathSeparator))
      out
    }
  )

// --- qt: the Linux desktop backend, Scala Native over Qt 6 Widgets ----------------------------------------------------
// Scala Native runs the app (the shared layer, reactify, Spice over libcurl); a thin C++ layer over Qt 6 Widgets draws
// it, behind a small C ABI (qt/src/main/resources/scala-native: everyui.h, which another toolkit's layer can carry too,
// and everyui_qt.cpp). Scala Native compiles and links the C++ itself, with Qt's flags from pkg-config. Named `qt`
// rather than `native`, which in this build is the Roku's and tvOS's emitted code (app/native, network/native).
// In root's aggregate with its published library (qtPublished, qtWebPublished, qtMediaPublished); a link checks for Qt
// and libcurl first. Qt 6.4 is the oldest it builds and runs on (Ubuntu 24.04 LTS's): the C++ guards what came later.
//
//   sbt qt/nativeLink                   qt/target/.../everyui-qt, a native binary
//   sbt "qt/run --demo=widgets"         the example app, under xvfb-run or with QT_QPA_PLATFORM=offscreen here
//   sbt qt/test                         the backend's specs, on Scala Native, drawn by the quick renderer (the default)
//                                       on an X display of their own
//   sbt qt/rasterTest                   every spec drawn by raster, the fallback, offscreen, but those test runs under both
//   sbt qt/qtSmoke                      the example's demos walked headless, screenshots in qt/out-smoke
//   sbt qt/scaledTest                   the specs that read pixels on a screen of 1.25, 1.75 and 2 to the window's
//   sbt qt/quickTest                    the same and QtQuickParitySpec drawn by the quick renderer, at 1.75
//   sbt qt/macExitCheck                 QtExitSpec's cases on macOS: the layer's exit in a probe of Homebrew's Qt, on the Mac
/** The libraries' releases with Scala Native artifacts (spice-client-curl; fabric-io), the same as every other module's
  * (spice from 1.10.16 names the curl driver's thread spice-curl for the system and hands what it learns to rapid's
  * pool; rapid from 2.9.12 holds no thread for a started fiber while it waits, and runs them on threads named
  * rapid-<n>). */
lazy val qtSpiceVersion = spiceVersion
lazy val qtRapidVersion = rapidVersion
lazy val qtFabricVersion = "1.30.7"
@transient val qtSmoke = taskKey[Unit]("Link the Qt backend's example and walk its demos headless, a screenshot of each in qt/out-smoke")
@transient val scaledTest = taskKey[Unit]("The Qt specs that read the window's pixels at QT_SCALE_FACTOR 1.25, 1.75 and 2 (QtScaled)")
@transient val quickTest = taskKey[Unit]("The Qt specs that read the window's pixels, and QtQuickParitySpec, drawn by the quick renderer at QT_SCALE_FACTOR 1.75, on an X display of its own (QtScaled, QtXvfb)")
@transient val rasterTest = taskKey[Unit]("Every Qt spec drawn by the raster renderer, the fallback, offscreen, but those `test` runs under both (QtScaled)")
@transient val qtSpecApps = taskKey[Map[String, String]]("The environment of the Qt specs but their display and renderer: the programs some of them run, and no bus of the desktop's")
/** QtExitSpec's cases on macOS: the layer's exit built on the Mac into a probe of Homebrew's Qt Widgets and run there
  * (project/QtMacExitCheck.scala, tools/qt-mac-exit-check.sh): skipped, and said to be not run, where the Mac does not
  * answer. */
@transient val macExitCheck = taskKey[Unit]("Build the Qt layer's exit on the Mac into a probe of Homebrew's Qt and run QtExitSpec's cases there")

/** The Qt backend's sources, for a project over it: the example (`qt`, whose own they are), or an app of this build's
  * (the Monaco and terminal galleries), which enables sbt-everyui's EveryUIQtPlugin as an app does: that compiles and
  * links the C++ with Qt's flags and checks for Qt and libcurl before a link. `web` links Qt WebEngine for web guests in
  * embeds (qt/web), and `media` Qt Multimedia for players and voice audio (qt/media), which an app without them does
  * not. No moc: nothing of the layer's is a QObject with signals or slots of its own (D-Bus is the program's). */
def qtNative(web: Boolean, media: Boolean, own: Boolean): Seq[Setting[?]] = {
  val root = file("qt").getAbsoluteFile
  Seq(
    // the JavaFX desktop's tray on Linux, compiled here unchanged: its D-Bus client (over qt's own DBusSocket, a POSIX
    // socket), its StatusNotifierItem and DBusMenu
    Compile / unmanagedSources ++= Seq("DBusConnection", "DBusMessage", "DBusPath", "DBusReader", "DBusSignature",
      "DBusStruct", "DBusVariant", "DBusWire", "DBusWriter", "SniTray", "TrayMenu", "TrayToken", "TrayHost", "TrayScreen", "WaitingTray",
      // and its notices (`Platform.showNotice`), over the same client
      "DesktopNotices", "NoticeShown", "NoticePicture")
      .map(n => (file("desktop") / "src" / "main" / "scala" / "everyui" / "tray" / (n + ".scala")).getAbsoluteFile),
    // and its windows (everyui.window): the primary chosen over the same bus, or by a lock file and a socket (qt's own
    // LocalLock, over POSIX calls)
    Compile / unmanagedSources ++= Seq("Windows", "WindowBus", "WindowLock", "Handed", "Relaunch", "WindowFacts")
      .map(n => (file("desktop") / "src" / "main" / "scala" / "everyui" / "window" / (n + ".scala")).getAbsoluteFile),
    // and its passkeys, handed to the browser on the app's origin and answered on the loopback
    Compile / unmanagedSources ++= Seq("BrowserPasskeys", "BrowserPasskeyRequest")
      .map(n => (file("desktop") / "src" / "main" / "scala" / "everyui" / "passkey" / (n + ".scala")).getAbsoluteFile),
    // and its files in the temporary directory, named for the run (FileAccess)
    Compile / unmanagedSources += (file("desktop") / "src" / "main" / "scala" / "everyui" / "file" / "TempFiles.scala").getAbsoluteFile,
    // and its secure keys: the Secret Service over the same bus, and the JVM desktop's keys over a store (WrappedKeys) and its
    // key files (KeyFiles, PlainKeys), the sealing with EveryUI's own AES-GCM (network/qt's AesGcm)
    Compile / unmanagedSources += (file("desktop") / "src" / "main" / "scala" / "everyui" / "secure" / "SecretServiceKeys.scala").getAbsoluteFile,
    Compile / unmanagedSources ++= Seq("WrappedKeys", "KeyFiles", "PlainKeys")
      .map(n => (networkBackend("jvm") / "everyui" / "secure" / (n + ".scala")).getAbsoluteFile),
    libraryDependencies ++= Seq(
      "com.outr" %% "reactify" % reactifyVersion,
      "com.outr" %% "spice-client-curl" % qtSpiceVersion,
      "com.outr" %% "rapid-core" % qtRapidVersion,
      "org.typelevel" %% "fabric-io" % qtFabricVersion,
      "io.github.cquiroz" %% "scala-java-time" % "2.11.0",
      // built on Scala Native 0.5.10: its test interface is the plugin's own 0.5.13 here, which keeps 0.5.10's
      ("org.scalatest" %% "scalatest" % "3.2.20" % Test).exclude("org.scala-native", "test-interface_native0.5_3")
    ),
    everyuiQtWeb := web,
    everyuiQtMedia := media,
    nativeConfig ~= (_.withBaseName("everyui-qt"))
  ) ++ qtEdition("native", root) ++ (if (own) Nil else Seq(
    Compile / unmanagedSourceDirectories ++= Seq(sharedSources, networkSources, networkBackend("qt"),
      networkBackend("files"), networkBackend("spice"), networkBackend("fabric"), root / "src" / "main" / "scala"),
    Compile / unmanagedResourceDirectories += root / "src" / "main" / "resources"
  )) ++ (if (!web) Nil else Seq(
    Compile / unmanagedSourceDirectories += root / "web" / "src" / "main" / "scala"
  ) ++ qtWebNative ++ qtEdition("native", root / "web")) ++ (if (!media) Nil else Seq(
    Compile / unmanagedSourceDirectories += root / "media" / "src" / "main" / "scala",
    Compile / unmanagedResourceDirectories += root / "media" / "src" / "main" / "resources"
  ) ++ qtPdfNative ++ qtEdition("native", root / "media"))
}

/** qt/media's PDFs on Scala Native, as qt/web's guests (`qtWebNative`): its own resources (qt/media/src/native/resources:
  * everyui_qt_pdf_load.cpp, compiled into the binary, which opens the PDFs' library), and the library's C++ out of
  * scala-native/, where Scala Native would compile it into the binary and link Qt PDF with it, as
  * everyui-qt-pdf/everyui_qt_pdf.cpp, which sbt-everyui builds into the library as an app links (QtPdfLibrary). The JVM's
  * edition builds the same C++ into its libeveryui_qt_pdf.so. */
lazy val qtPdfNative: Seq[Setting[?]] = Seq(
  Compile / unmanagedResourceDirectories += (file("qt") / "media" / "src" / "native" / "resources").getAbsoluteFile,
  Compile / unmanagedResources / excludeFilter := (Compile / unmanagedResources / excludeFilter).value || "everyui_qt_pdf.cpp",
  Compile / packageBin / mappings ~= (_.filterNot(_._2 == "scala-native/everyui_qt_pdf.cpp")),
  Compile / resourceGenerators += Def.task {
    val from = (ThisBuild / baseDirectory).value / "qt" / "media" / "src" / "main" / "resources" / "scala-native" /
      "everyui_qt_pdf.cpp"
    val to = (Compile / resourceManaged).value / "everyui-qt-pdf" / "everyui_qt_pdf.cpp"
    IO.copyFile(from, to)
    Seq(to)
  }.taskValue
)

/** qt/web's resources on Scala Native: its own (qt/web/src/native/resources: everyui_qt_web_load.cpp, compiled into
  * the binary, which opens the web guests' library), and the library's C++ out of scala-native/, where Scala Native
  * would compile it into the binary, as everyui-qt-web/everyui_qt_web.cpp, which sbt-everyui builds into the library as
  * an app links (QtWebLibrary). The JVM's edition builds the same C++ into its libeveryui_qt_web.so. */
/** LiveKit's client for Qt's calls (everyui.render.QtCalls), beside the call's page in everyui-qt-web/call/ in the
  * resources (project/LiveKitAssets.scala), where the page loads it: with qt/web, on either edition. */
lazy val qtCallAssets: Setting[?] = Compile / resourceGenerators += Def.task(LiveKitAssets.generate(
  streams.value.log.info(_), (ThisBuild / baseDirectory).value / "NOTICE", (Compile / resourceManaged).value,
  LiveKitAssets.qtRoot)).taskValue

lazy val qtWebNative: Seq[Setting[?]] = Seq(
  qtCallAssets,
  Compile / unmanagedResourceDirectories ++= Seq(file("qt") / "web" / "src" / "main" / "resources",
    file("qt") / "web" / "src" / "native" / "resources").map(_.getAbsoluteFile),
  Compile / unmanagedResources / excludeFilter := (Compile / unmanagedResources / excludeFilter).value || "everyui_qt_web.cpp",
  Compile / packageBin / mappings ~= (_.filterNot(_._2 == "scala-native/everyui_qt_web.cpp")),
  Compile / resourceGenerators += Def.task {
    val from = (ThisBuild / baseDirectory).value / "qt" / "web" / "src" / "main" / "resources" / "scala-native" /
      "everyui_qt_web.cpp"
    val to = (Compile / resourceManaged).value / "everyui-qt-web" / "everyui_qt_web.cpp"
    IO.copyFile(from, to)
    Seq(to)
  }.taskValue
)

/** What of a part of the Qt backend (`part`: qt, qt/web or qt/media) is an edition's own (`edition`: "native" for
  * Scala Native, "jvm" for the JVM), beside the sources the editions share (`part`/src/main): its Scala-typed ABI and
  * its calls to the system (`part`/src/`edition`), and the ABI's bindings, generated from everyui.h as the build
  * compiles (project/QtAbi.scala): Scala Native's externs, or the JVM's FFM bindings, a Java class, with their
  * native-image metadata. */
/** Scala Native's plugin hands the compiler each source directory's absolute path, to write the NIR's positions
  * relative to it; the path then keys the compile in sbt's cache, so a clone elsewhere, sharing the cache, compiled
  * every native project again. Without it the compiler writes them relative to the build's root, the same in every
  * clone. */
lazy val portableNir: Seq[Setting[?]] = Seq(Compile, Test).map(c => c / compile / scalacOptions ~=
  (_.filterNot(_.startsWith("-P:scalanative:positionRelativizationPaths:"))))

def qtEdition(edition: String, part: File): Seq[Setting[?]] = {
  // (everyui-qt-media's players and, a library apart, its PDFs)
  val bindings = part.getName match {
    case "web" => Seq(QtAbi.webBinding)
    case "media" => Seq(QtAbi.mediaBinding, QtAbi.pdfBinding)
    case _ => Seq(QtAbi.coreBinding)
  }
  Seq(
    Compile / unmanagedSourceDirectories += part / "src" / edition / "scala",
    Compile / sourceGenerators += Def.task {
      val root = (ThisBuild / baseDirectory).value
      val out = (Compile / sourceManaged).value / "qt-abi"
      bindings.flatMap(b => if (edition == "native") QtAbi.nativeSources(root, b, out) else QtAbi.jvmSources(root, b, out))
    }.taskValue
  ) ++ (if (edition == "native") portableNir else Seq(
    Compile / unmanagedSourceDirectories += part / "src" / edition / "java",
    // native-image's metadata for the bindings, committed (part/src/jvm/resources) and checked against the header
    // before a compile: `sbt qtJvmMetadata` writes it anew
    Compile / unmanagedResourceDirectories += part / "src" / edition / "resources",
    qtJvmMetadata ++= Def.uncached(QtAbi.write(qtJvmMetadataFiles(part, bindings).value)),
    Compile / compile := Def.uncached((Compile / compile).dependsOn(Def.task {
      val stale = QtAbi.stale(qtJvmMetadataFiles(part, bindings).value)
      if (stale.nonEmpty) throw new sbt.internal.util.MessageOnlyException("native-image's metadata is not as " +
        "everyui.h makes it: " + stale.mkString(", ") + " (sbt qtJvmMetadata writes it)")
    }).value)
  ))
}

@transient val qtJvmMetadata = taskKey[Seq[File]]("Write native-image's metadata for the JVM's Qt bindings (qt/src/jvm/resources, and qt/web's and qt/media's), as everyui.h makes it")
def qtJvmMetadataFiles(part: File, bindings: Seq[QtAbi.Binding]) = Def.task {
  // (each binding's under an artifact's name of its own: the PDFs' everyui-qt-jvm-pdf, beside everyui-qt-jvm-media's)
  bindings.flatMap(binding => QtAbi.nativeImageFiles((ThisBuild / baseDirectory).value, binding,
    if (binding == QtAbi.coreBinding) "everyui-qt-jvm"
    else if (binding == QtAbi.pdfBinding) "everyui-qt-jvm-pdf"
    else "everyui-qt-jvm-" + part.getName,
    part / "src" / "jvm" / "resources"))
}

lazy val qt = (project in file("qt"))
  .enablePlugins(ScalaNativePlugin, EveryUIQtPlugin)
  .settings(
    name := "everyui-qt-example",   // the example app over the backend
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= backendSources("qt", spice = true),
    Compile / unmanagedSourceDirectories += (file("app") / "qt" / "src" / "main" / "scala").getAbsoluteFile,   // the example's launcher
    // and the desktop example's tray and windows demos (`--demo=tray`, `--demo=windows`), the same over this backend
    Compile / unmanagedSources ++= Seq("TrayDemo.scala", "WindowsDemo.scala")
      .map(n => (file("app") / "desktop" / "src" / "main" / "scala" / "everyui" / "desktop" / n).getAbsoluteFile),
    Compile / mainClass := Some("everyui.qt.QtApp"),
    // the specs one at a time, as on the JVM (qtJvm): they share the one layer, its window and its loop, and counts of
    // what it did (QtIdleSpec's wakes, QtActivitySpec's calls) took in another spec's run beside them
    Test / parallelExecution := false,
    // QtIdleSpec last in every run of them (QtScaled.idleLast): it hears what the specs before it leave running
    Test / definedTests := QtScaled.idleLast((Test / definedTests).value)(_.name),
    // ScalaTest through a framework that lets the layer go as a run ends in the process (QtSpecFramework: Scala Native's
    // shutdown hooks run after Qt's statics have gone), and the run failed where the specs' process then ended badly
    // (SpecExit: a SIGSEGV as it ended hid behind "All tests passed")
    Test / testFrameworks := Seq(new TestFramework("everyui.qt.QtSpecFramework")),
    SpecExit.nativeSpecs,
    // the specs' setup of their environment, Scala Native's own (qt/src/test/native)
    Test / unmanagedSourceDirectories += baseDirectory.value / "src" / "test" / "native" / "scala",
    // the displays and browsers the specs start, watched as the build's and the web checks' are (WatchedStart)
    Test / unmanagedSources += (file("webcheck") / "src" / "main" / "scala" / "everyui" / "webcheck" / "WatchedStart.scala").getAbsoluteFile,
    // shared specs of plain Scala, run on Scala Native as well, beside the backend's own (QtLayerSpec)
    Test / unmanagedSources ++= Seq("app/PathHistorySpec.scala", "app/PresenceSpec.scala", "app/BusySpec.scala",
      // EveryUI's User-Agent, against a server of the spec's own (both editions' network clients)
      "network/UserAgentSpec.scala", "network/HeaderServer.scala",
      "log/RedactSpec.scala", "log/AnsiParserSpec.scala", "log/LogClassifierSpec.scala",
      "trickplay/BifIndexSpec.scala", "trickplay/Bifs.scala", "event/FlingSpec.scala",
      // a run's own files in the temporary directory, and what killed runs left there
      "file/TempFilesSpec.scala",
      // the scan of the sources' regular expressions, which RegexOnNativeSpec compiles with Native's own regex
      "regex/RegexLiteral.scala", "regex/NativeRoots.scala",
      // a bus of the spec's own, and a notification server and the portal's on it (QtNoticeSpec), and a browser's stub
      // (QtPasskeySpec)
      "tray/QuietBus.scala", "tray/FakeNotify.scala", "tray/FakeNotifications.scala", "tray/FakeNotificationPortal.scala",
      "passkey/StubBrowser.scala",
      // SecureKeys on Scala Native: EveryUI's own AES-GCM against the known answers, and the keys over a store of the
      // spec's own and a Secret Service of its own on its bus
      "secure/AesGcmSpec.scala", "secure/SecureKeysSpec.scala", "secure/FakeSecretService.scala", "secure/MemoryKeys.scala")
      .map(n => (file("desktop") / "src" / "test" / "scala" / "everyui" / n).getAbsoluteFile),
    // the example's demos walked headless (Qt's offscreen platform: no display is touched, no input but the app's own
    // hooks), a screenshot of each in qt/out-smoke; a demo that ends badly, logs an error or saves no picture fails it
    qtSmoke := {
      val binary = fileConverter.value.toPath((Compile / nativeLink).value).toFile
      val log = streams.value.log
      val failed = QtSmoke.walk(Seq(binary.getAbsolutePath), (ThisBuild / baseDirectory).value,
        baseDirectory.value / "out-smoke", log.info(_))
      if (failed.nonEmpty) sys.error("the Qt smoke walk failed: " + failed.mkString(", "))
    },
    // the specs that read the window's pixels at each QT_SCALE_FACTOR, the test binary run with it (QtScaled)
    scaledTest := {
      val binary = fileConverter.value.toPath((Test / nativeLink).value).toFile
      val failed = QtScaled.native(binary, (Test / definedTests).value, streams.value.log.info(_),
        apps = qtSpecApps.value)
      if (failed.nonEmpty) sys.error("the Qt specs failed at a scale: " + failed.mkString(", "))
    },
    // the same and QtQuickParitySpec, drawn by the quick renderer at 1.75 (DESIGN.md: "The Qt layer's two renderers";
    // `test` runs every spec under it at 1)
    quickTest := {
      val binary = fileConverter.value.toPath((Test / nativeLink).value).toFile
      val failed = QtScaled.native(binary, (Test / definedTests).value, streams.value.log.info(_), renderer = "quick",
        apps = qtSpecApps.value)
      if (failed.nonEmpty) sys.error("the Qt specs failed under the quick renderer: " + failed.mkString(", "))
    },
    // every spec drawn by raster, the fallback, offscreen and asked for by name, as `test` ran them before quick was the
    // default
    rasterTest := {
      val binary = fileConverter.value.toPath((Test / nativeLink).value).toFile
      val failed = QtScaled.native(binary, (Test / definedTests).value, streams.value.log.info(_), apps = qtSpecApps.value,
        every = true)
      if (failed.nonEmpty) sys.error("the Qt specs failed under the raster renderer: " + failed.mkString(", "))
    },
    // QtExitSpec's cases on macOS, on the Mac (QtMacExitCheck)
    macExitCheck := {
      val log = streams.value.log
      QtMacExitCheck.reachable() match {
        case Left(why) => QtMacExitCheck.notRun(why, log)
        case Right(()) => QtMacExitCheck.check(QtMacExitCheck.stage((ThisBuild / baseDirectory).value,
          target.value / "mac-exit-stage", scalaVersion.value, sbtVersion.value), baseDirectory.value / "out-mac-exit-check",
          log)
      }
    },
  )
  .settings(qtNative(web = true, media = true, own = true))
  .settings(
    // the example's own guests (`--demo=airspace`, a web view under its overlays: QtAirspaceSpec; `--demo=access`, a
    // page a screen reader reads under its embed: QtAccessSpec), the pages of the classpath's it embeds
    Compile / unmanagedResourceDirectories += (file("app") / "qt" / "src" / "main" / "resources").getAbsoluteFile,
    everyuiQtEmbedded := Seq("everyui-airspace/**", "everyui-access/**"),
    // the apps the specs run as programs of their own on a display of theirs (QtOnDisplay): the example, the Monaco
    // gallery (QtMonacoInputSpec) and the terminal demo (QtTerminalRepliesSpec)
    qtSpecApps := Def.uncached(Map(
      // no bus of the desktop's: a spec that reaches one passes its own bus explicitly (Scala Native reads the environment
      // once, as it starts), so nothing here reaches the session's notification server or portal
      "DBUS_SESSION_BUS_ADDRESS" -> "unix:path=/nonexistent/everyui-qt-spec-bus",
      "EVERYUI_QT_EXAMPLE" -> fileConverter.value.toPath((Compile / nativeLink).value).toAbsolutePath.toString,
      "EVERYUI_QT_MONACO" -> fileConverter.value.toPath((monacoQt / Compile / nativeLink).value).toAbsolutePath.toString,
      "EVERYUI_QT_TERMINAL" -> fileConverter.value.toPath((terminalQt / Compile / nativeLink).value).toAbsolutePath.toString,
      // xterm.js's and Monaco's own files, the same page put in Chrome for QtGuestWheelSpec
      "EVERYUI_QT_TERMINAL_SITE" -> siteOf((terminalQt / Compile / managedResources).value, "xterm.js"),
      "EVERYUI_QT_MONACO_SITE" -> siteOf((monacoQt / Compile / managedResources).value, "require.js"))),
    // the specs drawn by the quick renderer, the default (DESIGN.md: "The Qt layer's two renderers"), on an X display of
    // their own kept for this sbt's runs of them (QtXvfb.shared); raster's run of every spec is `rasterTest`
    Test / test / envVars := Def.uncached((Test / test / envVars).value ++ qtSpecApps.value ++
      QtXvfb.shared(thisProject.value.id)),
  )

// --- android: the Android Views backend --------------------------------------
// Native Views (TextView, ImageView, a ViewGroup that positions absolutely) for
// Android phones and Android TV. No Gradle: the SDK's own tools package it —
// R8 (the program and the Scala library shrunk, optimised and dexed; it ships
// inside build-tools' d8.jar), aapt2 (manifest and assets), zipalign, apksigner
// (the debug key).
//
//   sbt android/packageApk          android/out-apk/everyui.apk
//   tools/check.sh --android        runs it on an emulator and compares a frame
lazy val androidSdk = file(sys.env.getOrElse("ANDROID_HOME", sys.props("user.home") + "/opt/android-sdk"))
lazy val androidPlatform = "android-37.0"
lazy val androidBuildTools = "37.0.0"
// The oldest Android the published backend runs on: Android 6, whose televisions are still in living rooms (an app
// builds for it or newer). The example apps are built for it too, so they meet what an older Android lacks: built for
// 11, the example never ran where an unguarded Android 11 call crashed every app at launch on Android 7 to 10.
lazy val androidMinSdk = "23"
lazy val androidLibraryMinSdk = androidMinSdk.toInt
lazy val androidJar = androidSdk / "platforms" / androidPlatform / "android.jar"
// the example's version code on Android, a higher one for an update of it (`-Dexample.versionCode=2`, as sbt starts)
lazy val exampleVersionCode: Int = sys.props.get("example.versionCode").flatMap(_.toIntOption).getOrElse(1)
@transient val packageApk = taskKey[File]("Compile the Android backend and package it as a debug-signed APK in android/out-apk/")

// androidApiCheck fails the published Android jars, and so their publish, on any reference to a newer class, method or
// field that no Build.VERSION.SDK_INT guard keeps from running there (AndroidApiCheck, in sbt-support), less the
// methods android/api-allowed.txt names with why they are safe.
@transient val androidApiCheck = taskKey[Unit]("Fail on an Android API newer than androidLibraryMinSdk used unguarded")
def androidApiChecked: Seq[Setting[?]] = Seq(
  androidApiCheck := {
    val conv = fileConverter.value
    val _ = (Compile / compile).value
    val classes = (Compile / classDirectory).value
    val others = (Compile / dependencyClasspath).value.map(e => conv.toPath(e.data).toFile)
    val levels = AndroidApiCheck.levels(androidSdk / "platforms" / androidPlatform / "data" / "api-versions.xml")
    val allowed = AndroidApiCheck.allowedIn((ThisBuild / baseDirectory).value / "android" / "api-allowed.txt")
    AndroidApiCheck.require(levels, androidLibraryMinSdk, Seq(classes), others, allowed, streams.value.log.info(_))
  },
  Compile / packageBin := (Compile / packageBin).dependsOn(androidApiCheck).value
)

// Google's back-port of the Java library, dexed into the example apps as an app built for before Android 8 dexes it
// (CONSUMING.md: AndroidApk.Desugar): spice reads java.time as its headers load, which Android 6 and 7 do not have.
// The back-port and the configuration saying what it covers at the same version, as R8 and L8 require.
lazy val desugarJdkLibsVersion = "2.1.5"
def desugarJdkLibs: Def.Initialize[Task[AndroidApk.Desugar]] = Def.task {
  val resolution = dependencyResolution.value
  val into = (ThisBuild / baseDirectory).value / "target" / "desugar"
  def fetch(name: String): File = {
    val module = ModuleID("com.android.tools", name, desugarJdkLibsVersion)
    resolution.retrieve(resolution.wrapDependencyInModule(module), into / name, sbt.util.Logger.Null) match {
      case Right(files) => files.find(f => f.getName.startsWith(name + "-") && f.getName.endsWith(".jar"))
        .getOrElse(sys.error(s"AndroidApk: $name $desugarJdkLibsVersion fetched no jar"))
      case Left(problem) => sys.error(s"AndroidApk: could not fetch $name $desugarJdkLibsVersion: $problem")
    }
  }
  val library = fetch("desugar_jdk_libs")
  val configuration = fetch("desugar_jdk_libs_configuration")
  val config = into / "desugar.json"
  val zip = new java.util.zip.ZipFile(configuration)
  try {
    val entry = Option(zip.getEntry("META-INF/desugar/d8/desugar.json"))
      .getOrElse(sys.error("AndroidApk: no desugar.json in " + configuration.getName))
    IO.write(config, zip.getInputStream(entry).readAllBytes())
  } finally zip.close()
  AndroidApk.Desugar(config, library, Some(configuration))
}

lazy val media3Version = EveryUILibraries.media3Version
lazy val media3Modules = EveryUILibraries.media3Modules

lazy val android = (project in file("android"))
  .settings(
    // reactify compiled here rather than through `reactive`, so its lazy vals are the legacy kind too
    Compile / sourceGenerators += reactifySources.taskValue,
    name := "everyui-android-example",   // the example app; everyui-android is the published backend
    // what runs on the JVM with no Android under it (MotionPacerSpec)
    libraryDependencies += "org.scalatest" %% "scalatest" % "3.2.20" % Test,
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= backendSources("android", spice = true),
    Compile / unmanagedSourceDirectories += (file("app") / "android" / "src" / "main" / "scala").getAbsoluteFile,   // the example's activity
    libraryDependencies += "com.outr" %% "spice-client-okhttp" % spiceVersion,
    resolvers += "Google" at "https://dl.google.com/dl/android/maven2/",
    // Media3 (ExoPlayer): what a television needs from a player and `MediaPlayer` has no answer to — its own
    // timeouts, a buffer that can be chosen, and a measurement of what the link is carrying. It ships as Android
    // archives, whose classes sbt-everyui opens out of them before anything compiles against them
    // (everyuiAndroidLibraries).
    libraryDependencies ++= media3Modules.map(m =>
      ("androidx.media3" % m % media3Version).intransitive() artifacts Artifact(m, "aar", "aar")),
    // Credential Manager, which passkeys ask (EveryUILibraries.credentials), and Firebase Cloud Messaging, which push
    // notifications ask (EveryUILibraries.firebase: compiled against; without its runtime and configuration, no push)
    libraryDependencies += EveryUILibraries.credentials,
    libraryDependencies ++= EveryUILibraries.firebase,
    // androidx.webkit, which runs a script at a page's start (EveryUILibraries.webkit, everyui.render.PageParent)
    libraryDependencies += EveryUILibraries.webkit,
    // profileinstaller, which hands the APK's baseline profile to ART on a first launch (EveryUILibraries.profileInstaller)
    libraryDependencies += EveryUILibraries.profileInstaller,
    // WorkManager, which scheduled work runs on (everyui.background.Work, EveryUILibraries.work), and what it runs with
    libraryDependencies ++= EveryUILibraries.work,
    libraryDependencies ++= Seq(
      "androidx.annotation" % "annotation-jvm" % "1.9.1",
      "com.google.guava" % "guava" % "33.4.0-android"),
    // what Media3's classes reach for that the published backend leaves to the app, as NaboTV adds it: the shrinker
    // fails on a class it cannot find (AsynchronousMediaCodecCallback's CircularIntArray), and Android 12 on queues a
    // decoder's buffers through it
    libraryDependencies += "androidx.collection" % "collection-jvm" % "1.5.0",
    libraryDependencies += ("androidx.core" % "core" % "1.13.1").intransitive() artifacts Artifact("core", "aar", "aar"),
    // the archives' classes are on the classpath by sbt-everyui (everyuiAndroidLibraries), as in an app's build
    Compile / unmanagedJars += Attributed.blank[xsbti.HashedVirtualFileRef](fileConverter.value.toVirtualFile(androidJar.toPath)),
    // lazy vals without a VarHandle, which Android lacks before API 33 (the libraries are rewritten: AndroidRuntime, in sbt-support)
    Compile / scalacOptions ++= Seq("-release", "17", "-Ylegacy-lazy-vals"),
    // the example's home-screen widgets ("inbox", "chat", "icon", everyui.app.InboxWidgets), as an app declares its own:
    // sbt-everyui writes their receivers, manifest entries, appwidget-providers and shrinker rules, and draws them with
    // EveryUI's widget layouts, here from the source (widget-res) rather than out of the everyui-android jar
    everyuiWidgets := Some("everyui.app.InboxWidgets"),
    everyuiWidgetKinds := Seq(AndroidWidget("inbox", "Inbox", Seq("compact", "medium", "large"),
      description = "Unread mail from the accounts you choose", preview = "@mipmap/ic_launcher"),
      AndroidWidget("chat", "Chat", Seq("cell"), description = "Start a chat with somebody you choose",
        preview = "@mipmap/ic_launcher"),
      AndroidWidget("icon", "Chat icon", Seq("cell"), description = "Somebody to chat with, on the phone's wallpaper",
        preview = "@mipmap/ic_launcher")),
    everyuiWidgetLayouts := Def.uncached(baseDirectory.value / "widget-res"),
    // the example's quick settings tile (LauncherDemo, demo=launcher), opening the app at /launcher/opened
    everyuiTiles := Seq(AndroidTile("quick_chat", "Quick chat", "@drawable/everyui_notice", "/launcher/opened")),
    // the example's one effect over a notice (OpenNotice, demo=notices&post=open), its animated vector in res/drawable
    everyuiNoticeEffects := Seq(AndroidEffect("example_confetti", milliseconds = 1300)),
    // what the example runs with the app closed (everyui.app.ExampleBackground, demo=background), as an app declares
    // its own: sbt-everyui adds its meta-data, EveryUI's receiver and job service, and their shrinker rules
    everyuiBackground := Some("everyui.app.ExampleBackground"),
    // the location with the app closed declared (asked for only as the demo's Places are turned on), and the
    // service that hears the motion sensors for its visits
    everyuiLocation := Some(LocationUse(background = true, sensors = true)),
    // the example updates itself (everyui.app.SelfUpdateDemo, demo=selfupdate), from an APK of a higher version code
    everyuiSelfUpdate := true,
    packageApk := {
      val conv = fileConverter.value
      val buildRoot = (ThisBuild / baseDirectory).value
      val assets = target.value / "apk-assets"
      IO.delete(assets)
      IO.copyDirectory(buildRoot / "assets" / "images", assets / "images")
      (buildRoot / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, assets / "fonts" / f.getName))
      exampleTranslations(buildRoot).foreach { case (path, f) => IO.copyFile(f, assets / path) }
      AndroidApk.build(streams.value.log.info(_), androidSdk, androidPlatform, androidBuildTools, androidMinSdk, "37",
        // the archives themselves are not dexable: what was opened out of them stands in their place
        AndroidRuntime.classpath((Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile).filterNot(_.getName.endsWith(".aar")),
          androidMinSdk, target.value / "android-runtime", streams.value.log.info(_)),
        everyuiAndroidManifest.value, everyuiAndroidResources.value, assets,
        // the archives' own rules (WorkManager's, Room's, Media3's) come with them (libraries), as Gradle applies them
        (baseDirectory.value / "proguard-rules.pro" +: everyuiWidgetRules.value) ++ everyuiTileRules.value ++
          everyuiBackgroundRules.value,
        target.value / "apk", baseDirectory.value / "out-apk" / "everyui.apk",
        // the demo app is never uploaded anywhere, so it keeps the throwaway key and a code that need not climb, but
        // for an update to try it with (demo=selfupdate): `-Dexample.versionCode=2`
        version.value + (if (exampleVersionCode == 1) "" else "+" + exampleVersionCode.toString), exampleVersionCode,
        AndroidApk.debug, desugar = Some(desugarJdkLibs.value),
        libraries = everyuiAndroidLibraries.value,
        // EveryUI's baseline profile rules (android/baseline-prof.txt), which everyui-android carries
        profileRules = everyuiProfileRules.value)
    },
    // EveryUI's baseline profile rules, collected from the example on an emulator of Android 14 or later
    // (`android/everyuiCollectProfile`): its start and the demos that exercise text, lists, the transcript and input,
    // kept for EveryUI and the libraries every app has (reactify, fabric, Scala's, Spice's), not the example's own
    everyuiProfileApk := packageApk.value,
    everyuiProfileLaunches := Seq(Nil) ++ Seq("chat", "chatperf", "rows", "composer", "input", "widgets", "swipe")
      .map(d => Seq("--es", "demo", d)),
    everyuiProfileKeep := Seq("everyui/", "-everyui/app/", "reactify/", "fabric/", "scala/", "spice/", "rapid/"),
    everyuiAndroidSdk := androidSdk
  )

// --- the other backends, published: each with the shared layer compiled in, as everyui-web has it ----------------
// The example apps (desktop, android, roku, tvos below) compile the same sources with the app; these compile them
// alone, for an app's build to depend on (CONSUMING.md). What the sbt plugin takes out of a jar is a resource in it:
// the fonts, and the Roku's runtime, the Swift runtime and the Android shrinker rules.

// JavaFX is `provided`: its jars are one per operating system, so the app names them for its own
// (EveryUILibraries.javafx)
lazy val desktopPublished = (project in file("published/desktop"))
  .settings(published)
  .settings(
    name := "everyui-desktop",
    description := "EveryUI's UI layer over JavaFX, with the network module",
    excludeDependencies := Nil,   // the published reactify
    // with the web view's guest (desktop/web), which runs only where the app adds javafx-web (WebGuest)
    Compile / unmanagedSourceDirectories ++= publishedSources("desktop", "jvm", spice = true) :+ desktopWebSources,
    // what a native image is told of the tray's native calls (META-INF/native-image)
    Compile / unmanagedResourceDirectories += (file("desktop") / "src" / "main" / "resources").getAbsoluteFile,
    libraryDependencies ++= Seq(
      "com.outr" %% "reactify" % reactifyVersion,
      "com.outr" %% "spice-client-jvm" % spiceVersion,
      "org.typelevel" %% "fabric-io" % fabricVersion,   // the network module and the store's codec use it
      "org.apache.pdfbox" % "pdfbox" % pdfboxVersion),   // a PdfView's renderer (Apache-2.0)
    libraryDependencies ++= EveryUILibraries.javafx("base", "graphics", "controls", "media", "web").map(_ % Provided),
    Compile / resourceGenerators += fontResources.taskValue,
    Compile / resourceGenerators += sharedLicenses.taskValue
  )

// Plain JVM bytecode against android.jar, as a jar rather than an Android archive: the backend has no manifest of its
// own for an archive to carry (its widget layouts are resources in the jar, which sbt-everyui adds to an app's with
// widgets), and an app's build dexes jars (AndroidApk). Its Android archives are
// `provided` for the same reason as JavaFX (EveryUILibraries.android).
lazy val androidPublished = (project in file("published/android"))
  .settings(published)
  .settings(
    name := "everyui-android",
    description := "EveryUI's UI layer over Android's Views, with the network module",
    androidApiChecked,
    excludeDependencies := Nil,
    Compile / unmanagedSourceDirectories ++= publishedSources("android", "android", spice = true),
    libraryDependencies ++= Seq(
      "com.outr" %% "reactify" % reactifyVersion,
      "com.outr" %% "spice-client-okhttp" % spiceVersion,
      "org.typelevel" %% "fabric-io" % fabricVersion),   // the network module and the store's codec use it
    resolvers += EveryUILibraries.google,
    libraryDependencies ++= (EveryUILibraries.android ++ EveryUILibraries.firebase).map(_ % Provided),
    Compile / unmanagedJars += Attributed.blank[xsbti.HashedVirtualFileRef](fileConverter.value.toVirtualFile(androidJar.toPath)),
    Compile / scalacOptions ++= Seq("-release", "17", "-Ylegacy-lazy-vals"),
    Compile / resourceGenerators += fontResources.taskValue,
    Compile / resourceGenerators += sharedLicenses.taskValue,
    Compile / resourceGenerators += bundled("everyui/android", root => Seq(root / "android" / "proguard-rules.pro", root / "android" / "baseline-prof.txt")).taskValue,
    // the layouts and drawables a home-screen widget is drawn with, under everyui/android/res/ as they are in
    // android/widget-res (sbt-everyui's everyuiWidgetLayouts)
    Compile / resourceGenerators += Def.task {
      val from = (ThisBuild / baseDirectory).value / "android" / "widget-res"
      val dir = (Compile / resourceManaged).value / "everyui" / "android" / "res"
      (from ** "*.xml").get().map { f =>
        val copy = dir / IO.relativize(from, f).getOrElse(f.getName)
        IO.copyFile(f, copy)
        copy
      }
    }.taskValue
  )

// The Roku and the Apple TV run no JVM: an app compiles against these, and the compiler (everyui-compiler) translates
// the app's TASTy with these jars' compiled through (sbt-everyui's everyuiEmitLibraries). -Yretain-trees as the
// example's own compile has it.
lazy val rokuPublished = (project in file("published/roku"))
  .dependsOn(compilerApi)
  .settings(published)
  .settings(
    name := "everyui-roku",
    description := "EveryUI's UI layer over SceneGraph, with the network module, for the compiler",
    excludeDependencies := Nil,
    Compile / scalacOptions ++= Seq("-Yretain-trees"),
    Compile / unmanagedSourceDirectories ++= publishedSources("roku", "native", spice = false),
    libraryDependencies ++= Seq(
      "com.outr" %% "reactify" % reactifyVersion,
      "com.outr" %% "spice-core" % spiceVersion),
    Compile / resourceGenerators += fontResources.taskValue,
    Compile / resourceGenerators += sharedLicenses.taskValue,
    Compile / resourceGenerators += bundled("everyui/roku/runtime",
      root => (root / "roku" / "runtime" * ("*.brs" | "*.xml")).get()).taskValue
  )

lazy val tvosPublished = (project in file("published/tvos"))
  .dependsOn(compilerApi)
  .settings(published)
  .settings(
    name := "everyui-tvos",
    description := "EveryUI's UI layer over UIKit, with the network module, for the compiler",
    excludeDependencies := Nil,
    Compile / scalacOptions ++= Seq("-Yretain-trees"),
    Compile / unmanagedSourceDirectories ++= publishedSources("tvos", "native", spice = false),
    libraryDependencies ++= Seq(
      "com.outr" %% "reactify" % reactifyVersion,
      "com.outr" %% "spice-core" % spiceVersion),
    Compile / resourceGenerators += fontResources.taskValue,
    Compile / resourceGenerators += sharedLicenses.taskValue,
    // the runtime, the launcher and the Info.plist template (everyuiSwiftRuntime, everyuiAppleInfoPlist)
    Compile / resourceGenerators += bundled("everyui/swift", root => Seq(root / "swift" / "runtime" / "ScalaRuntime.swift",
      root / "swift" / "runtime" / "WorkRuntime.swift",
      root / "swift" / "runtime" / "CollectionsRuntime.swift",
      root / "swift" / "runtime" / "MutableRuntime.swift",
      root / "swift" / "runtime" / "UniversalRuntime.swift",
      root / "swift" / "runtime" / "LooksRuntime.swift",
      root / "swift" / "runtime" / "MediaRuntime.swift",
      root / "swift" / "runtime" / "PlayRuntime.swift",
      root / "swift" / "runtime" / "WordsRuntime.swift",
      root / "swift" / "runtime" / "WordPicturesRuntime.swift",
      root / "swift" / "runtime" / "WindowsRuntime.swift",
      root / "swift" / "runtime" / "HandsRuntime.swift",
      root / "swift" / "runtime" / "PdfRuntime.swift",
      root / "swift" / "runtime" / "PinRuntime.swift",
      root / "swift" / "runtime" / "PagesRuntime.swift",
      root / "swift" / "runtime" / "RelayRuntime.swift", root / "swift" / "runtime" / "SealRuntime.swift",
      root / "swift" / "runtime" / "NoticeKitRuntime.swift", root / "swift" / "runtime" / "NoticeRuntime.swift",
      root / "swift" / "runtime" / "RichRuntime.swift",
      root / "swift" / "runtime" / "SignInRuntime.swift", root / "swift" / "runtime" / "SystemRuntime.swift",
      root / "swift" / "runtime" / "TextRuntime.swift",
      root / "swift" / "app" / "main.swift", root / "swift" / "app" / "Info.plist")).taskValue,
    // the notification service extension, a program of its own beside the app's (everyuiNoticeExtension)
    Compile / resourceGenerators += bundled("everyui/swift-extension", noticeExtensionFiles).taskValue
  )

// --- webcheck: the web build in a real browser ---------------------------------
// Headless Chrome throttles requestAnimationFrame, so it cannot measure the web
// backend's frame rate. RoboBrowser (outr's CDP library, from ~/.ivy2/local)
// runs a HEADFUL Chrome on its own Xvfb display at 1920x1080 — rAF at the
// display's 60 Hz — and relays the page's console. Not part of the app: a tool.
//
//   tools/check.sh --web-live       runs the web build live and checks its frame rate
@transient val webcheckClasspath = taskKey[File]("Compile the web checker and write its runtime classpath to webcheck/out/classpath.txt")

/** The example's web build (web/out-js, as tools/check.sh's web_build stages it) under the strict Content-Security-Policy
  * in a headless Chrome (webcheck's StrictPolicyCheck): made strict by WebStrict and served with the strict policy
  * enforced, each demo held to break nothing; then as it was, with strict report-only, its breaches held to reach
  * PolicyViolations. */
@transient val strictCheck = taskKey[Unit]("Load the example's demos in a headless Chrome under the strict Content-Security-Policy, enforced and then report-only, failing on any breach")
@transient val vizioCheck = taskKey[Unit]("The example app as a Vizio TV runs it, with a stand-in for its library, in a headless Chrome")
@transient val screenshotCheck = taskKey[Unit]("The example's page taking a picture of itself and picking one (ScreenshotCheck), in a headless Chrome")
@transient val noticeCheck = taskKey[Unit]("The example's notices and their buttons through its service worker (NoticeCheck), in a headless Chrome")
@transient val pushModuleCheck = taskKey[Unit]("A web app's service worker with a push module, pushed to by the DevTools protocol (PushModuleCheck), in a headless Chrome")

/** One of webcheck's checks that opens the example's web build (web/out-js), or a page of its own where `page` is off, in
  * a headless, muted Chrome with nothing but this machine's own addresses: `classpath` webcheck's. */
def runWebcheck(root: File, classpath: Seq[String], check: String, page: Boolean): Unit = {
  val built = root / "web" / "out-js"
  if (page && !(built / "main.js").isFile)
    sys.error(check + ": no example build in web/out-js: build it first (tools/check.sh's web_build)")
  val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp",
    classpath.mkString(java.io.File.pathSeparator), "everyui.webcheck." + check) ++
    (if (page) Seq(built.getAbsolutePath) else Nil)
  if (scala.sys.process.Process(command, root).! != 0) sys.error(check + " failed")
}

lazy val webcheck = (project in file("webcheck"))
  .dependsOn(reactive)
  .settings(
    name := "everyui-webcheck",
    publish / skip := true,
    libraryDependencies ++= Seq(
      "com.outr" %% "robobrowser-cdp" % "2.4.7-SNAPSHOT",
      // spice's HTTP client is pluggable; RoboBrowser talks to Chrome's debug endpoint through it
      "com.outr" %% "spice-client-netty" % spiceVersion
    ),
    // the memory check's table (MemoryCheck), shared with the memory cases
    Compile / unmanagedSources ++= Seq("MemoryTable.scala", "MemoryRow.scala").map(memoryCaseSources / "everyui" / "memory" / _),
    // the passkey page a desktop app hands its passkeys to (PasskeyPageCheck), as a server serves it
    // and a web bundle's manifest and the headers it is served with (WorkerCheck)
    Compile / unmanagedSources ++= Seq("PasskeyPage.scala", "WellKnownAnswer.scala", "BundleManifest.scala", "BundleFile.scala",
      "BundleWorker.scala", "BundleJson.scala", "BundlePolicy.scala", "BundlePolicyOptions.scala",
      "FramePolicyOptions.scala", "StrictPolicyOptions.scala")
      .map(n => (file("seo") / "src" / "main" / "scala" / "everyui" / "seo" / n).getAbsoluteFile),
    // the web app's worker, as an app's build writes it (NoticeCheck)
    Compile / unmanagedSources ++= Seq("WebApp.scala", "WebAppManifest.scala", "WebAppIcon.scala", "WebPushText.scala",
      "AppDomains.scala", "WebShareTarget.scala", "WebShareMethod.scala", "WebShareEnctype.scala", "WebShareFiles.scala",
      "WebShareParams.scala")
      .map(n => (file("sbt-support") / "src" / "main" / "scala" / "everyui" / "sbt" / n).getAbsoluteFile),
    strictCheck := Def.uncached {
      val root = (ThisBuild / baseDirectory).value
      val page = root / "web" / "out-js"
      if (!(page / "main.js").isFile)
        sys.error("strictCheck: no example build in web/out-js: build it first (tools/check.sh's web_build)")
      // EveryUI's guests beside the page, as everyuiWebGuests copies them: the frame host, pdf.js, hls.js, LiveKit's
      // client, the capture worklet
      val managed = (web / Compile / resourceManaged).value
      val unmanaged = (web / Compile / resourceDirectory).value
      val guests = (web / Compile / resources).value
        .flatMap(f => IO.relativize(managed, f).orElse(IO.relativize(unmanaged, f)).map(f -> _))
        .filter { case (_, path) => path.startsWith("everyui-") }
      val strict = target.value / "strict-page" / "strict"
      val plain = target.value / "strict-page" / "report-only"
      IO.delete(target.value / "strict-page")
      Seq(strict, plain).foreach { out =>
        IO.copyDirectory(page, out)
        guests.foreach { case (f, path) => IO.copyFile(f, out / path) }
      }
      everyui.sbt.WebStrict.writeTo(strict)
      Seq(strict, plain).foreach(out => everyui.sbt.WebBundleManifest.write(out))
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp",
        cp.mkString(java.io.File.pathSeparator), "everyui.webcheck.StrictPolicyCheck", strict.getAbsolutePath,
        plain.getAbsolutePath)
      if (scala.sys.process.Process(command, root).! != 0)
        sys.error("a demo broke the strict policy, or what it would break did not reach PolicyViolations")
    },
    vizioCheck := Def.uncached {
      val root = (ThisBuild / baseDirectory).value
      val page = root / "web" / "out-js"
      if (!(page / "main.js").isFile)
        sys.error("vizioCheck: no example build in web/out-js: build it first (tools/check.sh's web_build)")
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp",
        cp.mkString(java.io.File.pathSeparator), "everyui.webcheck.VizioCheck", page.getAbsolutePath)
      if (scala.sys.process.Process(command, root).! != 0) sys.error("the example as a Vizio TV runs it")
    },
    screenshotCheck := Def.uncached {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      runWebcheck((ThisBuild / baseDirectory).value, cp, "ScreenshotCheck", page = true)
    },
    noticeCheck := Def.uncached {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      runWebcheck((ThisBuild / baseDirectory).value, cp, "NoticeCheck", page = true)
    },
    pushModuleCheck := Def.uncached {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      runWebcheck((ThisBuild / baseDirectory).value, cp, "PushModuleCheck", page = false)
    },
    webcheckClasspath := {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val out = baseDirectory.value / "out" / "classpath.txt"
      IO.write(out, cp.mkString(java.io.File.pathSeparator))
      out
    }
  )

// --- memory: what EveryUI's components cost, held to a baseline ---------------
// The cases (memory/src: each common kind of component, a transcript's message of each kind, a tab not shown) are
// measured on the desktop by MemorySpec, in desktop/testFull, against tools/memory-baseline-desktop.md, and on the web
// by the memory page (memory/web) in a headless Chrome, measured over the DevTools protocol (webcheck's MemoryCheck):
//
//   sbt memory/memoryCheck      the web's numbers, in target/memory/web.md, each held to tools/memory-baseline-web.md
//   sbt memory/memoryBaseline   the same, written as the baseline (after a change meant to move it)
lazy val memoryCaseSources = (file("memory") / "src" / "main" / "scala").getAbsoluteFile
@transient val memoryBundle = taskKey[File]("Link the memory page and put it, its page, fonts and pictures in memory/out-web")
@transient val memoryCheck = taskKey[Unit]("Measure the web's memory per case in a headless Chrome, held to tools/memory-baseline-web.md")
@transient val memoryBaseline = taskKey[Unit]("Measure the web's memory per case in a headless Chrome, as tools/memory-baseline-web.md")

/** The web's memory check run on the linked page (MemoryCheck, from webcheck's classpath): it fails where a case goes
  * over its baseline, or, with `update`, writes the baseline. */
def memoryRun(update: Boolean) = Def.task {
  val page = memoryBundle.value
  val conv = fileConverter.value
  val cp = (webcheck / Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
  val root = (ThisBuild / baseDirectory).value
  val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp", cp.mkString(java.io.File.pathSeparator),
    "everyui.webcheck.MemoryCheck", page.getAbsolutePath, (root / "tools" / "memory-baseline-web.md").getAbsolutePath,
    (root / "target" / "memory" / "web.md").getAbsolutePath) ++ (if (update) Seq("--update") else Nil)
  if (scala.sys.process.Process(command, root).! != 0) sys.error("the web's memory is over its baseline (target/memory/web.md)")
}

lazy val memory = (project in file("memory"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(
    name := "everyui-memory",
    publish / skip := true,
    Compile / unmanagedSourceDirectories += (file("memory") / "web" / "src" / "main" / "scala").getAbsoluteFile,
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("everyui.memory.MemoryPage"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    memoryBundle := {
      val root = (ThisBuild / baseDirectory).value
      val out = baseDirectory.value / "out-web"
      val linked = (Compile / fastLinkJS).value
      val dir = (Compile / fastLinkJS / scalaJSLinkerOutputDirectory).value
      IO.delete(out)
      IO.copyFile(dir / "main.js", out / "main.js")
      IO.copyFile(baseDirectory.value / "web" / "index.html", out / "index.html")
      (root / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, out / "fonts" / f.getName))
      (root / "assets" / "images" * "*").get().foreach(f => IO.copyFile(f, out / "images" / f.getName))
      out
    },
    memoryCheck := memoryRun(update = false).value,
    memoryBaseline := memoryRun(update = true).value
  )

// --- checks: the helpers behind tools/check.sh and the device scripts -------
// One small Scala CLI (everyui.checks.Checks): frame extraction and comparison,
// the font table check, frame-rate floors, the Roku gap meter, sideloading and
// console capture, waiting on an Android device. Scripts run it from its staged
// classpath, `checks/out/classpath.txt`.
@transient val checksClasspath = taskKey[File]("Compile the checks CLI and write its runtime classpath to checks/out/classpath.txt")

lazy val checks = (project in file("checks"))
  .settings(
    name := "everyui-checks",
    publish / skip := true,
    Compile / mainClass := Some("everyui.checks.Checks"),
    checksClasspath := {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val out = baseDirectory.value / "out" / "classpath.txt"
      IO.write(out, cp.mkString(java.io.File.pathSeparator))
      out
    }
  )

// --- icons: every platform's icon from the logo (project/Icons.scala) ---------
// A bare setting in sbt 2 is ThisBuild-scoped, and aggregation would then run it in every project at once
// (racing on the same files), so the task lives on the root project only.
@transient val makeIcons = taskKey[Unit]("Render every platform's icons from work/logo/svg (needs rsvg-convert)")
@transient val qtBundleChecks = taskKey[Unit]("The Qt bundles qtBundleCheck made, checked in a container with no Qt, and the licence gate (project/QtBundleCheck.scala)")

lazy val root = (project in file("."))
  .aggregate(compiler, compilerApi, reactive, reactiveTest, roku, tvos, desktop, android, webcheck, checks, server, seo, photoPlace,
    web, networkJvm, networkJs, monaco, terminal, sbtEveryui, seoJs, memory,
    desktopPublished, androidPublished, rokuPublished, tvosPublished, monacoDesktopPublished, monacoAndroidPublished,
    terminalDesktopPublished, terminalAndroidPublished, monacoTvosPublished, terminalTvosPublished, healthAndroidPublished, qt, qtPublished, qtWebPublished, qtMediaPublished,
    qtJvm, qtJvmPublished, qtJvmWebPublished, qtJvmMediaPublished, qtJvmNativesPublished,
    monacoQtPublished, terminalQtPublished, monacoQtJvmPublished, terminalQtJvmPublished)
  .settings(
    name := "everyui",
    publish / skip := true,
    makeIcons := {
      val log = streams.value.log
      Icons.make((ThisBuild / baseDirectory).value, m => log.info(m))
    },
    makeIcons / aggregate := false,
    // the two tiers of checks, each in one sbt run (project/Landing.scala): `landing [base]` what a change reaches,
    // `releaseCheck` everything, every spec run
    commands ++= Seq(Landing.landing, Landing.releaseCheck),
    // the Qt bundle's check (project/QtBundleCheck.scala): `qtBundleCheck` bundles the example and the Monaco gallery
    // on both editions (the native ones linked against the bundled Qt), one after another, then checks them in a
    // container with no Qt, and the licence gate
    commands += Command.command("qtBundleCheck") { s =>
      "set qt/everyuiQtBundled := true" :: "set monacoQt/everyuiQtBundled := true" :: "qt/everyuiQtBundle" ::
        "monacoQt/everyuiQtBundle" :: "qtJvm/everyuiQtBundle" :: "monacoQtJvm/everyuiQtBundle" :: "qtBundleChecks" :: s
    },
    qtBundleChecks := Def.uncached {
      val log = streams.value.log
      def dir(t: File, name: String) = t / "everyui-qt-bundle" / name
      val bundles = Seq(
        ("native", dir((qt / target).value, (qt / everyuiQtBundleName).value),
          dir((monacoQt / target).value, (monacoQt / everyuiQtBundleName).value)),
        ("jvm", dir((qtJvm / target).value, (qtJvm / everyuiQtBundleName).value),
          dir((monacoQtJvm / target).value, (monacoQtJvm / everyuiQtBundleName).value)))
      val all = bundles.flatMap(b => Seq(b._2, b._3))
      all.filterNot(_.isDirectory).foreach(d => sys.error("qtBundleChecks: no bundle at " + d + ": run qtBundleCheck, " +
        "which makes them first"))
      val (cache, version) = ((qt / everyuiQtCache).value, (qt / everyuiQtVersion).value)
      // sbt's own JVM, 22 or later as the JVM edition needs, for the JVM's bundles (they carry no JVM of their own)
      val failed = QtBundleCheck.run((ThisBuild / baseDirectory).value, target.value / "qt-bundle-check", bundles,
        file(sys.props("java.home")), log.info(_)) ++
        QtBundleCheck.gate(cache, version, everyui.sbt.QtSdk.prefix(cache, version), bundles.flatMap { case (l, e, m) =>
          Seq((l + " example", QtBundleCheck.taken(e)), (l + " Monaco gallery", QtBundleCheck.taken(m)))
        }, log.info(_))
      all.foreach(d => log.info("qtBundleCheck: " + d.getName + ": " + QtBundleCheck.sizes(d)))
      if (failed.nonEmpty) sys.error("the Qt bundle's check failed:\n  " + failed.mkString("\n  "))
    },
    qtBundleChecks / aggregate := false
  )

// --- network: HTTP and DurableSocket on every backend, with Spice as the core --
// Spice (outr's HTTP stack) already has the protocol: `spice.http.WebSocket`, the
// pluggable `HttpClientImplementation`, and `DurableSocketClient` — the same code
// DataWrangler's server runs. JVM and JS backends use spice-core as published
// (a client implementation per backend); Roku and tvOS compile spice's durable
// client THROUGH the emitter, with rapid's Task, fabric's Json and scribe as
// runtime shims. Optional: nothing in shared/ depends on it.
//
// `network/run` is the JVM truth of the loopback probe; `network/emitRoku` and
// `network/emitSwift` emit the same probe with spice's durable package compiled
// through — the spike that sizes the emitter work.
lazy val spiceDurableTasty = Def.task {
  val conv = fileConverter.value
  val jar = (Compile / dependencyClasspath).value
    .map(e => conv.toPath(e.data).toFile)
    .find(_.getName.startsWith("spice-core_3"))
    .getOrElse(sys.error("spice-core_3 jar not on the network classpath"))
  RokuChannel.spiceTasty(jar, target.value / "spice-tasty")
}

lazy val networkLibraries = Def.task { reactiveLibrary.value :+ spiceDurableTasty.value }

lazy val network = (project in file("network"))
  .dependsOn(reactive, compilerApi)
  .settings(
    name := "everyui-network-probe",
    publish / skip := true,
    libraryDependencies += "com.outr" %% "spice-core" % spiceVersion,
    // the probe runs on the JVM with the desktop's backend; emitted, only what the probe reaches is kept
    Compile / unmanagedSourceDirectories ++= Seq(baseDirectory.value / "probe" / "src" / "main" / "scala", networkBackend("jvm"), networkBackend("spice"), logModelSources, pinnedSources),
    libraryDependencies += "com.outr" %% "spice-client-jvm" % spiceVersion,
    Compile / scalacOptions ++= Seq("-Yretain-trees"),
    Compile / run / fork := true,
    emitRoku := emitRokuTask("out-roku", "NetworkProbe", networkLibraries).value,
    emitSwift := emitSwiftTask("out-swift", networkLibraries).value
  )

// --- monaco: everyui-monaco, Monaco (VS Code's editor) as EveryUI components -------------------------------------------
// The shared Scala (monaco/src) over an Embed (everyui.component.Embed): in the page on the web, a web view of its own
// on Android and the desktop. Monaco's own files are fetched from npm and checked (project/MonacoAssets.scala), and
// ship as the module's resources under everyui-monaco/<version>/ with the bridge (monaco/assets).
//
//   sbt monaco/publishLocal              everyui-monaco (Scala.js)
//   sbt monacoGallery/galleryBundle      the example gallery for the web, in monaco/gallery/out-web
//   sbt monacoDesktop/run                the gallery on the desktop (JavaFX's web view)
//   sbt monacoDesktop/test               the bridge protocol and controller specs, and Monaco loaded in a web view
//   sbt monacoAndroid/packageApk         the gallery for Android, in monaco/android/out-apk/everyui-monaco.apk
lazy val fabricVersion = "1.30.5"
lazy val monacoSources = (file("monaco") / "src" / "main" / "scala").getAbsoluteFile
lazy val monacoGallerySources = (file("monaco") / "gallery" / "src" / "main" / "scala").getAbsoluteFile
/** The desktop's web guest (FxWebGuest): only where javafx-web is on the classpath. */
lazy val desktopWebSources = (file("desktop") / "web" / "src" / "main" / "scala").getAbsoluteFile
lazy val monacoResources = Def.task {
  MonacoAssets.generate(streams.value.log.info(_), (ThisBuild / baseDirectory).value / "monaco" / "assets",
    (Compile / resourceManaged).value)
}
@transient val galleryBundle = taskKey[File]("Link the Monaco gallery and put it, its page and Monaco's files in monaco/gallery/out-web")

lazy val monaco = (project in file("monaco"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(published)
  .settings(
    name := "everyui-monaco",
    description := "Monaco as EveryUI components, for Scala.js",
    libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion,
    Compile / resourceGenerators += monacoResources.taskValue
  )

lazy val monacoGallery = (project in file("monaco/gallery"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(monaco)
  .settings(
    name := "everyui-monaco-gallery",
    publish / skip := true,
    Compile / unmanagedSourceDirectories += (file("monaco") / "gallery" / "web" / "src" / "main" / "scala").getAbsoluteFile,
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("everyui.monaco.gallery.GalleryWeb"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    galleryBundle := {
      val root = (ThisBuild / baseDirectory).value
      val out = baseDirectory.value / "out-web"
      val linked = (Compile / fastLinkJS).value
      val dir = (Compile / fastLinkJS / scalaJSLinkerOutputDirectory).value
      IO.delete(out)
      IO.copyFile(dir / "main.js", out / "main.js")
      IO.copyFile(baseDirectory.value / "web" / "index.html", out / "index.html")
      (root / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, out / "fonts" / f.getName))
      val staged = (monaco / Compile / resourceManaged).value
      (monaco / Compile / resources).value.filter(_.getPath.startsWith(staged.getPath))
        .foreach(f => IO.copyFile(f, out / IO.relativize(staged, f).get))
      out
    }
  )

lazy val monacoDesktop = (project in file("monaco/desktop"))
  .dependsOn(reactive)
  .settings(
    name := "everyui-monaco-desktop-gallery",
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= backendSources("jvm", spice = true) ++ Seq((file("desktop") / "src" / "main" / "scala").getAbsoluteFile, desktopWebSources, monacoSources,
      monacoGallerySources, (file("monaco") / "gallery" / "desktop" / "src" / "main" / "scala").getAbsoluteFile),
    libraryDependencies += "com.outr" %% "spice-client-jvm" % spiceVersion,
    libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion,
    libraryDependencies += "org.apache.pdfbox" % "pdfbox" % pdfboxVersion,   // (desktop/'s PdfView)
    libraryDependencies ++= Seq("base", "graphics", "controls", "media", "web").map(m => ("org.openjfx" % s"javafx-$m" % javafxVersion).classifier(javafxPlatform)),
    libraryDependencies += "org.scalatest" %% "scalatest" % "3.2.20" % Test,
    Compile / resourceGenerators += monacoResources.taskValue,
    Compile / mainClass := Some("everyui.monaco.gallery.GalleryDesktop"),
    Compile / run / fork := true,
    run / baseDirectory := (ThisBuild / baseDirectory).value,
    Test / fork := true,
    SpecExit.forkedSpecs,
    Test / javaOptions ++= forkedJvm,
    Test / parallelExecution := false,
    Test / baseDirectory := (ThisBuild / baseDirectory).value
  )

lazy val monacoAndroid = (project in file("monaco/android"))
  .settings(
    Compile / sourceGenerators += reactifySources.taskValue,
    name := "everyui-monaco-android-gallery",
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= backendSources("android", spice = true) ++ Seq(
      (file("android") / "src" / "main" / "scala").getAbsoluteFile, monacoSources, monacoGallerySources,
      (file("monaco") / "gallery" / "android" / "src" / "main" / "scala").getAbsoluteFile),
    libraryDependencies += "com.outr" %% "spice-client-okhttp" % spiceVersion,
    libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion,
    resolvers += "Google" at "https://dl.google.com/dl/android/maven2/",
    // what the backend compiles against and leaves to the app, as an app adds it (EveryUILibraries.android: Media3,
    // Credential Manager, WorkManager, and androidx's collections and core, which Media3's classes reach for)
    libraryDependencies ++= EveryUILibraries.android ++ EveryUILibraries.firebase,
    Compile / unmanagedJars += Attributed.blank[xsbti.HashedVirtualFileRef](fileConverter.value.toVirtualFile(androidJar.toPath)),
    // lazy vals without a VarHandle, which Android lacks before API 33 (the libraries are rewritten: AndroidRuntime, in sbt-support)
    Compile / scalacOptions ++= Seq("-release", "17", "-Ylegacy-lazy-vals"),
    packageApk := {
      val conv = fileConverter.value
      val buildRoot = (ThisBuild / baseDirectory).value
      val assets = target.value / "apk-assets"
      IO.delete(assets)
      IO.copyDirectory(buildRoot / "assets" / "images", assets / "images")
      (buildRoot / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, assets / "fonts" / f.getName))
      // Monaco's files, as the web views ask for them (EmbedClient)
      val staged = target.value / "monaco-assets"
      MonacoAssets.generate(streams.value.log.info(_), buildRoot / "monaco" / "assets", staged)
      IO.copyDirectory(staged, assets)
      AndroidApk.build(streams.value.log.info(_), androidSdk, androidPlatform, androidBuildTools, androidMinSdk, "37",
        AndroidRuntime.classpath((Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile).filterNot(_.getName.endsWith(".aar")),
          androidMinSdk, target.value / "android-runtime", streams.value.log.info(_)),
        baseDirectory.value / "AndroidManifest.xml", buildRoot / "android" / "res", assets,
        Seq(buildRoot / "android" / "proguard-rules.pro", baseDirectory.value / "proguard-rules.pro"), target.value / "apk",
        baseDirectory.value / "out-apk" / "everyui-monaco.apk",
        version.value, 1, AndroidApk.debug, desugar = Some(desugarJdkLibs.value),
        libraries = everyuiAndroidLibraries.value,
        // EveryUI's baseline profile rules, which everyui-android carries (an app's build finds them in the jar)
        profileRules = Seq(buildRoot / "android" / "baseline-prof.txt"))
    }
  )

// --- terminal: everyui-terminal, xterm.js as an EveryUI component -----------------------------------------------------
// The shared Scala (terminal/src) over an Embed, as Monaco is: in the page on the web, a web view of its own on Android
// and the desktop. xterm.js and its fit and web-links addons are fetched from npm and checked
// (project/TerminalAssets.scala), and ship as the module's resources under everyui-terminal/<version>/ with the bridge
// (terminal/assets). Plain Scala over the shared layer: no dependency beyond everyui-web.
//
//   sbt terminal/publishLocal            everyui-terminal (Scala.js)
//   sbt terminalDemo/demoBundle          the demo for the web, in terminal/demo/out-web
//   sbt terminalDemo/groundCheck         a program's painted ground read from the page's pixels in a headless Chrome
//   sbt terminalDesktop/run              the demo on the desktop (JavaFX's web view)
//   sbt terminalDesktop/test             the wire, the UTF-8 stream, and xterm.js driven in a web view
//   sbt terminalAndroid/packageApk       the demo for Android, in terminal/android/out-apk/everyui-terminal.apk
lazy val terminalSources = (file("terminal") / "src" / "main" / "scala").getAbsoluteFile
lazy val terminalDemoSources = (file("terminal") / "demo" / "src" / "main" / "scala").getAbsoluteFile
lazy val terminalResources = Def.task {
  TerminalAssets.generate(streams.value.log.info(_), (ThisBuild / baseDirectory).value / "terminal" / "assets",
    (Compile / resourceManaged).value)
}
@transient val demoBundle = taskKey[File]("Link the terminal demo and put it, its page and xterm.js's files in terminal/demo/out-web")
@transient val groundCheck = taskKey[Unit]("Read a full-screen program's painted ground (Terminal.paintedGround) from the terminal demo's page in a headless Chrome")

lazy val terminal = (project in file("terminal"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(published)
  .settings(
    name := "everyui-terminal",
    description := "A terminal (xterm.js) as an EveryUI component, for Scala.js",
    Compile / resourceGenerators += terminalResources.taskValue
  )

lazy val terminalDemo = (project in file("terminal/demo"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(terminal)
  .settings(
    name := "everyui-terminal-demo",
    publish / skip := true,
    Compile / unmanagedSourceDirectories += (file("terminal") / "demo" / "web" / "src" / "main" / "scala").getAbsoluteFile,
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("everyui.terminal.demo.TerminalDemoWeb"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    demoBundle := {
      val root = (ThisBuild / baseDirectory).value
      val out = baseDirectory.value / "out-web"
      val linked = (Compile / fastLinkJS).value
      val dir = (Compile / fastLinkJS / scalaJSLinkerOutputDirectory).value
      IO.delete(out)
      IO.copyFile(dir / "main.js", out / "main.js")
      IO.copyFile(baseDirectory.value / "web" / "index.html", out / "index.html")
      (root / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, out / "fonts" / f.getName))
      val staged = (terminal / Compile / resourceManaged).value
      (terminal / Compile / resources).value.filter(_.getPath.startsWith(staged.getPath))
        .foreach(f => IO.copyFile(f, out / IO.relativize(staged, f).get))
      out
    },
    // a full-screen program's painted background at the ground's alpha, read from the page's pixels in a headless, muted
    // Chrome (webcheck's TerminalGroundCheck over the page with `?check=ground`)
    groundCheck := {
      val page = demoBundle.value
      val conv = fileConverter.value
      val cp = (webcheck / Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val root = (ThisBuild / baseDirectory).value
      val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp",
        cp.mkString(java.io.File.pathSeparator), "everyui.webcheck.TerminalGroundCheck", page.getAbsolutePath)
      if (scala.sys.process.Process(command, root).! != 0)
        sys.error("a program's painted ground was not drawn at the ground's alpha on the web")
    }
  )

lazy val terminalDesktop = (project in file("terminal/desktop"))
  .dependsOn(reactive)
  .settings(
    name := "everyui-terminal-desktop-demo",
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= backendSources("jvm", spice = true) ++ Seq((file("desktop") / "src" / "main" / "scala").getAbsoluteFile,
      desktopWebSources, terminalSources, terminalDemoSources, (file("terminal") / "demo" / "desktop" / "src" / "main" / "scala").getAbsoluteFile),
    libraryDependencies += "com.outr" %% "spice-client-jvm" % spiceVersion,
    libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion,
    libraryDependencies += "org.apache.pdfbox" % "pdfbox" % pdfboxVersion,   // (desktop/'s PdfView)
    libraryDependencies ++= Seq("base", "graphics", "controls", "media", "web").map(m => ("org.openjfx" % s"javafx-$m" % javafxVersion).classifier(javafxPlatform)),
    libraryDependencies += "org.scalatest" %% "scalatest" % "3.2.20" % Test,
    Compile / resourceGenerators += terminalResources.taskValue,
    Compile / mainClass := Some("everyui.terminal.demo.TerminalDemoDesktop"),
    Compile / run / fork := true,
    run / baseDirectory := (ThisBuild / baseDirectory).value,
    Test / fork := true,
    SpecExit.forkedSpecs,
    Test / javaOptions ++= forkedJvm,
    Test / parallelExecution := false,
    Test / baseDirectory := (ThisBuild / baseDirectory).value
  )

lazy val terminalAndroid = (project in file("terminal/android"))
  .settings(
    Compile / sourceGenerators += reactifySources.taskValue,
    name := "everyui-terminal-android-demo",
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= backendSources("android", spice = true) ++ Seq(
      (file("android") / "src" / "main" / "scala").getAbsoluteFile, terminalSources, terminalDemoSources,
      (file("terminal") / "demo" / "android" / "src" / "main" / "scala").getAbsoluteFile),
    libraryDependencies += "com.outr" %% "spice-client-okhttp" % spiceVersion,
    libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion,
    resolvers += "Google" at "https://dl.google.com/dl/android/maven2/",
    // what the backend compiles against and leaves to the app, as an app adds it (EveryUILibraries.android: Media3,
    // Credential Manager, WorkManager, and androidx's collections and core, which Media3's classes reach for)
    libraryDependencies ++= EveryUILibraries.android ++ EveryUILibraries.firebase,
    Compile / unmanagedJars += Attributed.blank[xsbti.HashedVirtualFileRef](fileConverter.value.toVirtualFile(androidJar.toPath)),
    // lazy vals without a VarHandle, which Android lacks before API 33 (the libraries are rewritten: project/AndroidRuntime.scala)
    Compile / scalacOptions ++= Seq("-release", "17", "-Ylegacy-lazy-vals"),
    packageApk := {
      val conv = fileConverter.value
      val buildRoot = (ThisBuild / baseDirectory).value
      val assets = target.value / "apk-assets"
      IO.delete(assets)
      IO.copyDirectory(buildRoot / "assets" / "images", assets / "images")
      (buildRoot / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, assets / "fonts" / f.getName))
      // xterm.js's files, as the web views ask for them (EmbedClient)
      val staged = target.value / "terminal-assets"
      TerminalAssets.generate(streams.value.log.info(_), buildRoot / "terminal" / "assets", staged)
      IO.copyDirectory(staged, assets)
      AndroidApk.build(streams.value.log.info(_), androidSdk, androidPlatform, androidBuildTools, androidMinSdk, "37",
        AndroidRuntime.classpath((Compile / fullClasspath).value.map(e => conv.toPath(e.data).toFile).filterNot(_.getName.endsWith(".aar")),
          androidMinSdk, target.value / "android-runtime", streams.value.log.info(_)),
        baseDirectory.value / "AndroidManifest.xml", buildRoot / "android" / "res", assets,
        Seq(buildRoot / "android" / "proguard-rules.pro", baseDirectory.value / "proguard-rules.pro"), target.value / "apk",
        baseDirectory.value / "out-apk" / "everyui-terminal.apk",
        version.value, 1, AndroidApk.debug, desugar = Some(desugarJdkLibs.value),
        libraries = everyuiAndroidLibraries.value,
        // EveryUI's baseline profile rules, which everyui-android carries (an app's build finds them in the jar)
        profileRules = Seq(buildRoot / "android" / "baseline-prof.txt"))
    }
  )

// --- monaco and terminal, published for the desktop, Android and Apple devices --------------------------------------
// Each compiled against its backend's jar (provided: the app depends on the backend itself), with Monaco's or xterm's
// files as resources under everyui-monaco/<version>/ and everyui-terminal/<version>/: read from the classpath on the
// desktop, and taken out by sbt-everyui's everyuiEmbedAssets into an APK's assets on Android and, on an iPhone and an
// iPad, into the app's bundle (AppleApp.embeds).
//
//   sbt monacoDesktopPublished/publishLocal   everyui-monaco-desktop
//   sbt monacoAndroidPublished/publishLocal   everyui-monaco-android
//   sbt terminalDesktopPublished/publishLocal everyui-terminal-desktop
//   sbt terminalAndroidPublished/publishLocal everyui-terminal-android
//   sbt monacoTvosPublished/publishLocal      everyui-monaco-tvos (an iPhone and an iPad)
//   sbt terminalTvosPublished/publishLocal    everyui-terminal-tvos
def embedDesktop(sources: File, resources: Def.Initialize[Task[Seq[File]]]): Seq[Setting[?]] = Seq(
  excludeDependencies := Nil,   // the published reactify, as the backends have it
  libraryDependencies += "com.outr" %% "reactify" % reactifyVersion % Provided,
  Compile / unmanagedSourceDirectories += sources,
  libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion,
  libraryDependencies ++= EveryUILibraries.javafx().map(_ % Provided),
  Compile / resourceGenerators += resources.taskValue
)

def embedAndroid(sources: File, resources: Def.Initialize[Task[Seq[File]]]): Seq[Setting[?]] = Seq(
  excludeDependencies := Nil,   // the published reactify, as the backends have it
  libraryDependencies += "com.outr" %% "reactify" % reactifyVersion % Provided,
  Compile / unmanagedSourceDirectories += sources,
  libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion,
  resolvers += EveryUILibraries.google,
  libraryDependencies ++= (EveryUILibraries.android ++ EveryUILibraries.firebase).map(_ % Provided),
  Compile / unmanagedJars += Attributed.blank[xsbti.HashedVirtualFileRef](fileConverter.value.toVirtualFile(androidJar.toPath)),
  Compile / scalacOptions ++= Seq("-release", "17", "-Ylegacy-lazy-vals", "-encoding", "UTF-8"),
  Compile / resourceGenerators += resources.taskValue
) ++ androidApiChecked

/** The same for an Apple app, which compiles against it and has it compiled through to Swift (sbt-everyui's
  * everyuiEmitLibraries), its files put in the bundle by AppleApp.embeds. */
def embedTvos(sources: File, resources: Def.Initialize[Task[Seq[File]]]): Seq[Setting[?]] = Seq(
  excludeDependencies := Nil,   // the published reactify, as the backends have it
  libraryDependencies += "com.outr" %% "reactify" % reactifyVersion % Provided,
  Compile / scalacOptions ++= Seq("-Yretain-trees"),
  Compile / unmanagedSourceDirectories += sources,
  libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion,
  Compile / resourceGenerators += resources.taskValue
)

lazy val monacoDesktopPublished = (project in file("published/monaco-desktop"))
  .dependsOn(desktopPublished % Provided)
  .settings(published)
  .settings(name := "everyui-monaco-desktop",
    description := "Monaco as EveryUI components, over everyui-desktop's web view")
  .settings(embedDesktop(monacoSources, monacoResources))

lazy val monacoAndroidPublished = (project in file("published/monaco-android"))
  .dependsOn(androidPublished % Provided)
  .settings(published)
  .settings(name := "everyui-monaco-android",
    description := "Monaco as EveryUI components, over everyui-android's web view")
  .settings(embedAndroid(monacoSources, monacoResources))

lazy val monacoTvosPublished = (project in file("published/monaco-tvos"))
  .dependsOn(tvosPublished % Provided)
  .settings(published)
  .settings(name := "everyui-monaco-tvos",
    description := "Monaco as EveryUI components on an iPhone and an iPad, over everyui-tvos's WebKit view, for the compiler")
  .settings(embedTvos(monacoSources, monacoResources))

lazy val terminalDesktopPublished = (project in file("published/terminal-desktop"))
  .dependsOn(desktopPublished % Provided)
  .settings(published)
  .settings(name := "everyui-terminal-desktop",
    description := "A terminal (xterm.js) as an EveryUI component, over everyui-desktop's web view")
  .settings(embedDesktop(terminalSources, terminalResources))

lazy val terminalAndroidPublished = (project in file("published/terminal-android"))
  .dependsOn(androidPublished % Provided)
  .settings(published)
  .settings(name := "everyui-terminal-android",
    description := "A terminal (xterm.js) as an EveryUI component, over everyui-android's web view")
  .settings(embedAndroid(terminalSources, terminalResources))

lazy val terminalTvosPublished = (project in file("published/terminal-tvos"))
  .dependsOn(tvosPublished % Provided)
  .settings(published)
  .settings(name := "everyui-terminal-tvos",
    description := "A terminal (xterm.js) as an EveryUI component on an iPhone and an iPad, over everyui-tvos's WebKit view, for the compiler")
  .settings(embedTvos(terminalSources, terminalResources))

// --- the Monaco gallery and the terminal demo on an iPhone and an iPad: their guests in WebKit views ------------------
//   sbt monacoTvos/emitSwift terminalTvos/emitSwift
//   PROJECT=monacoTvos tools/tvos-run.sh --ios --show          (or terminalTvos) built on the Mac, run in a simulator
/** An example app over the embeds for an iPhone and an iPad, emitted as Swift (`emitSwift`, tools/tvos-run.sh --ios with
  * PROJECT naming it): `sources` beside the tvOS backend, with the files `resources` stages (`staged`, by their directory) in
  * its bundle. */
def embedTvosApp(sources: Seq[File], staged: Def.Initialize[Task[Seq[File]]]): Seq[Setting[?]] = Seq(
  publish / skip := true,
  everyuiAppleInfoPlist := (ThisBuild / baseDirectory).value / "swift" / "app" / "Info.plist",
  Compile / scalacOptions ++= Seq("-Yretain-trees"),
  Compile / unmanagedSourceDirectories ++= publishedSources("tvos", "native", spice = false) ++ sources,
  libraryDependencies += "com.outr" %% "spice-core" % spiceVersion,
  libraryDependencies += "org.typelevel" %% "fabric-io" % fabricVersion,
  emitSwift := {
    val outDir = emitSwiftTask("out-swift", networkLibraries).value
    val root = (ThisBuild / baseDirectory).value
    val runtime = (root / "swift" / "runtime" * "*.swift").get().sortBy(_.getName)
    AppleApp.assemble(outDir, runtime :+ root / "swift" / "app" / "main.swift", everyuiAppleInfoPlist.value,
      Some(root / "swift" / "app" / "Assets.xcassets"), Seq(root / "assets" / "images"), Seq(root / "assets" / "fonts"))
    staged.value
    AppleApp.embeds(outDir, target.value / "embeds")
    AppleApp.version(outDir, version.value, 1)
    outDir
  }
)

lazy val monacoTvos = (project in file("monaco/tvos"))
  .dependsOn(reactive, compilerApi)
  .settings(name := "everyui-monaco-tvos-gallery")
  .settings(embedTvosApp(Seq(monacoSources, monacoGallerySources,
    (file("monaco") / "gallery" / "tvos" / "src" / "main" / "scala").getAbsoluteFile), Def.task {
    MonacoAssets.generate(streams.value.log.info(_), (ThisBuild / baseDirectory).value / "monaco" / "assets",
      target.value / "embeds")
  }))

lazy val terminalTvos = (project in file("terminal/tvos"))
  .dependsOn(reactive, compilerApi)
  .settings(name := "everyui-terminal-tvos-demo")
  .settings(embedTvosApp(Seq(terminalSources, terminalDemoSources,
    (file("terminal") / "demo" / "tvos" / "src" / "main" / "scala").getAbsoluteFile), Def.task {
    TerminalAssets.generate(streams.value.log.info(_), (ThisBuild / baseDirectory).value / "terminal" / "assets",
      target.value / "embeds")
  }))

// --- health: everyui-health-android, Health Connect behind everyui.health.Health -----------------------------------
// The API (everyui.health) is shared, and every backend answers it (unsupported but here); this is Android's store,
// over Health Connect's client library, kept out of everyui-android so an app that reads no health data carries none
// of it: the backend finds the store by its name (HealthAccess), and an app opts in with the module, the library
// (EveryUILibraries.health) and `everyuiHealth`. Its plain parts are checked on the JVM with the desktop's specs
// (HealthReaderSpec, HealthRecordsSpec, HealthPermissionsSpec); health/README.md has the emulator's check.
//
//   sbt healthAndroidPublished/publishLocal   everyui-health-android
lazy val healthAndroidSources = (file("health") / "android" / "src" / "main" / "scala").getAbsoluteFile

lazy val healthAndroidPublished = (project in file("published/health-android"))
  .dependsOn(androidPublished % Provided)
  .settings(published)
  .settings(
    name := "everyui-health-android",
    description := "Health Connect behind EveryUI's health API (everyui.health), for everyui-android",
    excludeDependencies := Nil,
    Compile / unmanagedSourceDirectories += healthAndroidSources,
    resolvers += EveryUILibraries.google,
    // what its own code imports, left to the app as the backend's archives are: Health Connect's client and
    // androidx.activity's contract (health), and Kotlin's standard library, which its suspend functions are called
    // with (android, through work)
    libraryDependencies ++= (EveryUILibraries.android ++ EveryUILibraries.health).map(_ % Provided),
    Compile / unmanagedJars += Attributed.blank[xsbti.HashedVirtualFileRef](fileConverter.value.toVirtualFile(androidJar.toPath)),
    Compile / scalacOptions ++= Seq("-release", "17", "-Ylegacy-lazy-vals", "-encoding", "UTF-8")
  )
  .settings(androidApiChecked)

// --- the Monaco gallery and the terminal demo on the Qt backend: their guests in Qt WebEngine (qt/web) -----------------
//   sbt monacoQt/nativeLink terminalQt/nativeLink     (run under xvfb-run; `--shot=out.png` saves a frame)
lazy val monacoQt = (project in file("monaco/qt"))
  .enablePlugins(ScalaNativePlugin, EveryUIQtPlugin)
  .settings(
    name := "everyui-monaco-qt-gallery",
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= Seq(monacoSources, monacoGallerySources,
      (file("monaco") / "gallery" / "qt" / "src" / "main" / "scala").getAbsoluteFile),
    Compile / resourceGenerators += monacoResources.taskValue,
    Compile / mainClass := Some("everyui.monaco.gallery.GalleryQt")
  )
  .settings(qtNative(web = true, media = false, own = false))

lazy val terminalQt = (project in file("terminal/qt"))
  .enablePlugins(ScalaNativePlugin, EveryUIQtPlugin)
  .settings(
    name := "everyui-terminal-qt-demo",
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= Seq(terminalSources, terminalDemoSources,
      (file("terminal") / "demo" / "qt" / "src" / "main" / "scala").getAbsoluteFile),
    Compile / resourceGenerators += terminalResources.taskValue,
    Compile / mainClass := Some("everyui.terminal.demo.TerminalDemoQt")
  )
  .settings(qtNative(web = true, media = false, own = false))

// --- qt, published: everyui-qt (the backend, with its C++ as resources, which an app's Scala Native link compiles),
// everyui-qt-web (web guests in embeds, over Qt WebEngine) and everyui-qt-media (players and voice audio, over Qt
// Multimedia). Publishing packages their NIR and C++; nothing is linked.
lazy val qtPublished = (project in file("published/qt"))
  .enablePlugins(ScalaNativePlugin, EveryUIQtPlugin)
  .settings(published)
  .settings(qtNative(web = false, media = false, own = false))
  .settings(
    name := "everyui-qt",
    // its code is tested through the example (`qt/test`, `qt/qtSmoke`): no spec binary of its own to link
    Test / test := Def.uncached(sbt.protocol.testing.TestResult.Passed),
    Test / testFull := Def.uncached(sbt.protocol.testing.TestResult.Passed),
    description := "EveryUI's UI layer over Qt 6 Widgets, on Scala Native, with the network module",
    excludeDependencies := Nil,
    Compile / resourceGenerators += fontResources.taskValue,
    Compile / resourceGenerators += sharedLicenses.taskValue
  )

lazy val qtWebPublished = (project in file("published/qt-web"))
  .enablePlugins(ScalaNativePlugin)
  .dependsOn(qtPublished)
  .settings(published)
  .settings(
    name := "everyui-qt-web",
    // tested through the Monaco gallery and the terminal demo (monacoQt, terminalQt): no spec binary of its own
    Test / test := Def.uncached(sbt.protocol.testing.TestResult.Passed),
    Test / testFull := Def.uncached(sbt.protocol.testing.TestResult.Passed),
    description := "Web guests in EveryUI's embeds on the Qt backend, over Qt WebEngine",
    excludeDependencies := Nil,
    Compile / unmanagedSourceDirectories += (file("qt") / "web" / "src" / "main" / "scala").getAbsoluteFile,
    Compile / resourceGenerators += qtHeaders.taskValue,
    // what its own code uses (the calls' JSON, their Vars)
    libraryDependencies ++= Seq("com.outr" %% "reactify" % reactifyVersion, "org.typelevel" %% "fabric-io" % qtFabricVersion)
  )
  .settings(qtWebNative)
  .settings(qtEdition("native", (file("qt") / "web").getAbsoluteFile))

lazy val qtMediaPublished = (project in file("published/qt-media"))
  .enablePlugins(ScalaNativePlugin)
  .dependsOn(qtPublished)
  .settings(published)
  .settings(
    name := "everyui-qt-media",
    // tested through the example (`qt/test`, `qt/qtSmoke`), which has it: no spec binary of its own
    Test / test := Def.uncached(sbt.protocol.testing.TestResult.Passed),
    Test / testFull := Def.uncached(sbt.protocol.testing.TestResult.Passed),
    description := "Players and voice audio in EveryUI on the Qt backend, over Qt Multimedia",
    excludeDependencies := Nil,
    Compile / unmanagedSourceDirectories += (file("qt") / "media" / "src" / "main" / "scala").getAbsoluteFile,
    Compile / unmanagedResourceDirectories += (file("qt") / "media" / "src" / "main" / "resources").getAbsoluteFile,
    Compile / resourceGenerators += qtHeaders.taskValue
  )
  .settings(qtPdfNative)
  .settings(qtEdition("native", (file("qt") / "media").getAbsoluteFile))

// --- monaco and terminal, published for the Qt backend: their Scala as NIR over everyui-qt-web (a dependency, so an
// app depends on either alone), with Monaco's or xterm's files as resources under everyui-monaco/<version>/ and
// everyui-terminal/<version>/, which the app's link embeds in its binary (EveryUIQtPlugin's everyuiQtEmbedded) and
// qt/web serves as everyui-embed://<site>/<path>. Tested through the gallery and the demo (monacoQt, terminalQt).
// The JVM edition's are everyui-monaco-qt-jvm and everyui-terminal-qt-jvm (monacoQtJvmPublished, below). A sources
// jar of either carries only the Scala: the files are in the main jar.
//
//   sbt monacoQtPublished/publishLocal     everyui-monaco-qt
//   sbt terminalQtPublished/publishLocal   everyui-terminal-qt
def embedQt(sources: File, resources: Def.Initialize[Task[Seq[File]]]): Seq[Setting[?]] = Seq(
  Test / test := Def.uncached(sbt.protocol.testing.TestResult.Passed),
  Test / testFull := Def.uncached(sbt.protocol.testing.TestResult.Passed),
  excludeDependencies := Nil,   // the published reactify, as everyui-qt has it
  Compile / unmanagedSourceDirectories += sources,
  Compile / resourceGenerators += resources.taskValue
) ++ portableNir

lazy val monacoQtPublished = (project in file("published/monaco-qt"))
  .enablePlugins(ScalaNativePlugin)
  .dependsOn(qtWebPublished)
  .settings(published)
  .settings(name := "everyui-monaco-qt",
    description := "Monaco as EveryUI components on the Qt backend, over everyui-qt-web's Qt WebEngine")
  .settings(embedQt(monacoSources, monacoResources))

lazy val terminalQtPublished = (project in file("published/terminal-qt"))
  .enablePlugins(ScalaNativePlugin)
  .dependsOn(qtWebPublished)
  .settings(published)
  .settings(name := "everyui-terminal-qt",
    description := "A terminal (xterm.js) as an EveryUI component on the Qt backend, over everyui-qt-web's Qt WebEngine")
  .settings(embedQt(terminalSources, terminalResources))

/** The core's headers beside an optional module's C++ (everyui-qt-web's, everyui-qt-media's), which Scala Native
  * compiles apart from everyui-qt's own. */
lazy val qtHeaders = Def.task {
  val from = (ThisBuild / baseDirectory).value / "qt" / "src" / "main" / "resources" / "scala-native"
  val to = (Compile / resourceManaged).value / "scala-native"
  Seq("everyui.h", "everyui_qt.h").map { h =>
    IO.copyFile(from / h, to / h)
    to / h
  }
}

// --- qt on the JVM: the same backend, its C++ layer a shared library called through FFM ---------------------------------
// Everything over the ABI is qt/src/main (and qt/web, qt/media), compiled unchanged; what differs is an edition's own
// (qt/src/jvm: the ABI over FFM bindings generated from everyui.h, and the JDK's calls; Scala Native's is qt/src/native).
// The C++ is built as shared libraries (libeveryui_qt.so, and apart libeveryui_qt_media.so, libeveryui_qt_pdf.so and libeveryui_qt_web.so)
// against Qt 6.4 in a podman container of Ubuntu 24.04 (QtFloor), so they run on every Qt from 6.4 on, and published as
// everyui-qt-jvm-natives-<os>-<arch>; an app can build them against its machine's Qt instead (EveryUIQtJvmPlugin). FFM
// is final from JDK 22, which the JVM editions need (the build runs on 27).
//
//   sbt qtJvm/run                       the example on the JVM (under xvfb-run, or with QT_QPA_PLATFORM=offscreen)
//   sbt qtJvm/test                      the backend's specs on the JVM (QtLayerSpec, PortalSpec, on buses of their own),
//                                       drawn by the quick renderer (the default) on an X display of their own
//   sbt qtJvm/rasterTest                every spec on the JVM drawn by raster, the fallback, offscreen, but those test runs under both
//   sbt qtJvm/qtSmoke                   the demos walked headless on the JVM, screenshots in qt/jvm/out-smoke
//   sbt qtJvm/scaledTest                the specs that read pixels on a screen of 1.25, 1.75 and 2 to the window's
//   sbt qtJvm/quickTest                 the same and QtQuickParitySpec drawn by the quick renderer, at 1.75
//   sbt qtJvm/qtJvmClasspath            the example's class path, for the checks (qt/check) and a native image
//   sbt qtJvmNatives/qtJvmLibraries     the libraries, built in the container, in target/qt-jvm-natives
@transient val qtJvmLibraries = taskKey[File]("Build the Qt layer's shared libraries against Qt 6.4 in a podman container of Ubuntu 24.04 (QtFloor): the directory they are in")
@transient val qtJvmCheck = taskKey[Unit]("Check the JVM is 22 or later, as FFM needs")
@transient val qtJvmClasspath = taskKey[File]("The JVM example's runtime class path, one entry a line, in qt/jvm/out/classpath.txt")
@transient val qtJvmNativeImage = taskKey[File]("A native image of the JVM example (GraalVM 25.3 or later at GRAALVM_HOME), in qt/jvm/out-image")
@transient val qtNativeImageSmoke = taskKey[Unit]("The demos walked headless on the native image of the JVM example, screenshots in qt/jvm/out-smoke-image")

def qtJvmLibrariesTask = Def.task {
  val root = (ThisBuild / baseDirectory).value
  val log = streams.value.log
  val out = root / "target" / "qt-jvm-natives" / "native" / "linux-x86_64"
  val libraries = QtFloor.libraries(root, out, root / "target" / "qt-jvm-natives-work", log.info(_))
  QtFloor.checkExports(root, libraries)
  out
}

/** The JVM's version, failing below 22 with what to do. */
lazy val qtJvmCheckTask = Def.task {
  val version = sys.props("java.specification.version").split('.').head.toInt
  if (version < 22) throw new sbt.internal.util.MessageOnlyException("The Qt backend on the JVM calls its C++ through " +
    "FFM, final from JDK 22, and this build runs on JDK " + version + ": run sbt on JDK 22 or later (27 is EveryUI's)")
}

/** The Qt backend's sources on the JVM, for a project over it: the example (`qtJvm`), the galleries, or a published
  * module. As `qtNative`, with the JVM edition of each part (qtEdition "jvm"): the desktop's tray and windows over the
  * JDK's own sockets and locks (DBusSocket, LocalLock), Spice's JDK client, and the C++ as resources, for an app that
  * builds the libraries against its machine's Qt. */
def qtJvmSources(web: Boolean, media: Boolean): Seq[Setting[?]] = {
  val root = file("qt").getAbsoluteFile
  Seq(
    Compile / unmanagedSourceDirectories ++= Seq(sharedSources, networkSources, networkBackend("jvm"),
      networkBackend("files"), networkBackend("spice"), networkBackend("fabric"), root / "src" / "main" / "scala"),
    Compile / unmanagedResourceDirectories += root / "src" / "main" / "resources",
    Compile / unmanagedSources ++= Seq("DBusConnection", "DBusMessage", "DBusPath", "DBusReader", "DBusSignature",
      "DBusSocket", "DBusStruct", "DBusVariant", "DBusWire", "DBusWriter", "SniTray", "TrayMenu", "TrayToken", "TrayHost", "TrayScreen",
      "WaitingTray", "DesktopNotices", "NoticeShown", "NoticePicture").map(n => (file("desktop") / "src" / "main" / "scala" / "everyui" / "tray" / (n + ".scala")).getAbsoluteFile),
    Compile / unmanagedSources ++= Seq("Windows", "WindowBus", "WindowLock", "Handed", "Relaunch", "LocalLock", "WindowFacts")
      .map(n => (file("desktop") / "src" / "main" / "scala" / "everyui" / "window" / (n + ".scala")).getAbsoluteFile),
    Compile / unmanagedSources ++= Seq("BrowserPasskeys", "BrowserPasskeyRequest")
      .map(n => (file("desktop") / "src" / "main" / "scala" / "everyui" / "passkey" / (n + ".scala")).getAbsoluteFile),
    // and its files in the temporary directory, named for the run (FileAccess)
    Compile / unmanagedSources += (file("desktop") / "src" / "main" / "scala" / "everyui" / "file" / "TempFiles.scala").getAbsoluteFile,
    // and its secure keys on Linux: the Secret Service over the same bus (found by its name by network/jvm's backend)
    Compile / unmanagedSources += (file("desktop") / "src" / "main" / "scala" / "everyui" / "secure" / "SecretServiceKeys.scala").getAbsoluteFile,
    // an app's own native library, found where a bundle puts it (NativeLibrary, the JavaFX backend's too)
    Compile / unmanagedSources += (file("desktop") / "src" / "main" / "scala" / "everyui" / "nativelib" / "NativeLibrary.scala").getAbsoluteFile,
    libraryDependencies ++= Seq(
      "com.outr" %% "reactify" % reactifyVersion,
      "com.outr" %% "spice-client-jvm" % spiceVersion,
      "org.typelevel" %% "fabric-io" % fabricVersion),
    excludeDependencies := Nil,
    javacOptions ++= Seq("--release", "22"),
    qtJvmMetadata := Nil,
    qtJvmCheck := qtJvmCheckTask.value,
    Compile / compile := Def.uncached((Compile / compile).dependsOn(qtJvmCheck).value)
  ) ++ qtEdition("jvm", root) ++ (if (!web) Nil else Seq(
    Compile / unmanagedSourceDirectories += root / "web" / "src" / "main" / "scala",
    Compile / unmanagedResourceDirectories += root / "web" / "src" / "main" / "resources",
    qtCallAssets
  ) ++ qtEdition("jvm", root / "web")) ++ (if (!media) Nil else Seq(
    Compile / unmanagedSourceDirectories += root / "media" / "src" / "main" / "scala",
    Compile / unmanagedResourceDirectories += root / "media" / "src" / "main" / "resources"
  ) ++ qtEdition("jvm", root / "media"))
}

/** A bundle of an app of this build's on the JVM edition with the Qt it carries (sbt-everyui's everyuiQtBundle, as an
  * app's), its Qt layer built from the C++ here rather than a jar's, and the quick renderer's shaders with it, as a jar
  * carries them (without them quick drew with no shader and crashed: a SIGSEGV in libQt6Quick as its first box was
  * drawn): `web` and `media` as the app has them. */
def qtJvmBundle(web: Boolean, media: Boolean): Seq[Setting[?]] = EveryUIQtJvmPlugin.bundleSettings ++ Seq(
  everyuiQtJvmWeb := web,
  everyuiQtJvmMedia := media,
  everyuiQtBundleJavaOptions := Seq("-XX:+UseSerialGC"),
  everyuiQtJvmCpp := Def.uncached(Seq("src", "web/src", "media/src")
    .flatMap(d => Option((file("qt").getAbsoluteFile / d / "main" / "resources" / "scala-native").listFiles()).toSeq.flatten)
    .filter(f => f.getName.endsWith(".cpp") || f.getName.endsWith(".h")) ++
    Option((file("qt").getAbsoluteFile / "src" / "main" / "resources" / everyui.sbt.QtShaders.directory).listFiles())
      .toSeq.flatten.filter(f => f.getName.endsWith(".vert") || f.getName.endsWith(".frag")))
)

/** An app of this build's on the JVM edition, run here: forked, with native access, the libraries the container built
  * (-Deveryui.qt.lib), and no bus of the desktop's (DBUS_SESSION_BUS_ADDRESS at a path that is not there). */
def qtJvmApp: Seq[Setting[?]] = Seq(
  Compile / run / fork := true,
  run / baseDirectory := (ThisBuild / baseDirectory).value,
  run / javaOptions ++= Seq("--enable-native-access=ALL-UNNAMED", "-XX:+UseSerialGC",
    "-Deveryui.qt.lib=" + (qtJvmNatives / qtJvmLibraries).value.getAbsolutePath),
  run / envVars ++= Map("DBUS_SESSION_BUS_ADDRESS" -> "unix:path=/nonexistent/everyui-qt-jvm-bus")
)

lazy val qtJvmNatives = (project in file("qt/jvm/natives"))
  .settings(
    name := "everyui-qt-jvm-natives-linux-x86_64",
    publish / skip := true,
    qtJvmLibraries := qtJvmLibrariesTask.value
  )

lazy val qtJvm = (project in file("qt/jvm"))
  .settings(qtJvmSources(web = true, media = true))
  .settings(qtJvmApp)
  .settings(qtJvmBundle(web = true, media = true))
  .settings(
    name := "everyui-qt-jvm-example",
    publish / skip := true,
    // an app's own native library in the bundle (everyuiNativeLibraries), for the bundle's check (qt/bundle/check.sh: it
    // finds what it needs in the bundle or the system, and the launcher puts lib/ on java.library.path): the system's
    // zlib under a name of its own, which needs nothing but the C library, where this machine has it
    everyuiNativeLibraries := Seq("/usr/lib/libz.so.1", "/usr/lib64/libz.so.1", "/lib/x86_64-linux-gnu/libz.so.1")
      .map(file).find(_.isFile).toSeq.map(f => NativeLib("everyui_check_z", Map(NativePlatform.LinuxX64 -> f))),
    Compile / unmanagedSourceDirectories ++= Seq(appSources, demoSources("jvm"), protocolSources,
      (file("app") / "qt" / "src" / "main" / "scala").getAbsoluteFile),
    Compile / unmanagedSources ++= Seq("TrayDemo.scala", "WindowsDemo.scala")
      .map(n => (file("app") / "desktop" / "src" / "main" / "scala" / "everyui" / "desktop" / n).getAbsoluteFile),
    Compile / mainClass := Some("everyui.qt.QtApp"),
    // the backend's specs (qt/src/test: QtLayerSpec, PortalSpec) and the shared ones of plain Scala, as on Scala Native,
    // with the JVM's setup of their environment (qt/src/test/jvm): a forked JVM, offscreen, its settings in a directory
    // of the run's own, and no bus of the desktop's
    Test / unmanagedSourceDirectories ++= Seq("scala", "jvm/scala").map(d => (file("qt") / "src" / "test" / d).getAbsoluteFile),
    // the displays and browsers the specs start, watched as the build's and the web checks' are (WatchedStart)
    Test / unmanagedSources += (file("webcheck") / "src" / "main" / "scala" / "everyui" / "webcheck" / "WatchedStart.scala").getAbsoluteFile,
    Test / unmanagedSources ++= Seq("app/PathHistorySpec.scala", "app/PresenceSpec.scala", "app/BusySpec.scala",
      // EveryUI's User-Agent, against a server of the spec's own (both editions' network clients)
      "network/UserAgentSpec.scala", "network/HeaderServer.scala",
      "log/RedactSpec.scala", "log/AnsiParserSpec.scala", "log/LogClassifierSpec.scala",
      "trickplay/BifIndexSpec.scala", "trickplay/Bifs.scala", "event/FlingSpec.scala",
      // a run's own files in the temporary directory, and what killed runs left there
      "file/TempFilesSpec.scala",
      "tray/QuietBus.scala", "tray/FakeNotify.scala", "tray/FakeNotifications.scala", "tray/FakeNotificationPortal.scala",
      "passkey/StubBrowser.scala",
      // SecureKeys on the JVM's backend, with the Secret Service found by its name, on the spec's own bus
      "secure/SecureKeysSpec.scala", "secure/FakeSecretService.scala", "secure/MemoryKeys.scala")
      .map(n => (file("desktop") / "src" / "test" / "scala" / "everyui" / n).getAbsoluteFile),
    libraryDependencies += "org.scalatest" %% "scalatest" % "3.2.20" % Test,
    Test / fork := true,
    SpecExit.forkedSpecs,
    Test / parallelExecution := false,
    // QtIdleSpec last in every run of them (QtScaled.idleLast), as on Scala Native
    Test / definedTests := QtScaled.idleLast((Test / definedTests).value)(_.name),
    Test / testForkedParallel := false,
    Test / baseDirectory := (ThisBuild / baseDirectory).value,
    Test / javaOptions ++= forkedJvm ++ Seq("--enable-native-access=ALL-UNNAMED", "-Xss8m",
      "-Deveryui.qt.lib=" + (qtJvmNatives / qtJvmLibraries).value.getAbsolutePath),
    qtSpecApps := Def.uncached {
      val home = (target.value / "everyui-qt-jvm-spec-home").getAbsolutePath
      QtXvfb.raster ++ Map("XDG_CONFIG_HOME" -> home, "XDG_DATA_HOME" -> home,
        "DBUS_SESSION_BUS_ADDRESS" -> "unix:path=/nonexistent/everyui-qt-jvm-bus",
        // the example's, the Monaco gallery's and the terminal demo's class paths, which QtAirspaceSpec, QtMonacoInputSpec
        // and QtTerminalRepliesSpec run as programs of their own (SpecApps)
        "EVERYUI_QT_EXAMPLE_CLASSPATH" -> {
          val conv = fileConverter.value
          (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString).mkString(":")
        },
        "EVERYUI_QT_MONACO_CLASSPATH" -> monacoQtJvmClasspath.value,
        "EVERYUI_QT_TERMINAL_CLASSPATH" -> terminalQtJvmClasspath.value,
        "EVERYUI_QT_TERMINAL_SITE" -> siteOf((terminalQtJvm / Compile / managedResources).value, "xterm.js"),
        "EVERYUI_QT_MONACO_SITE" -> siteOf((monacoQtJvm / Compile / managedResources).value, "require.js"),
        // the floor's image, which QtFloorAccessSpec runs the example in on Qt 6.4 (qtJvmLibraries made it)
        "EVERYUI_QT_FLOOR_IMAGE" -> QtFloor.image)
    },
    // the specs drawn by the quick renderer, the default (DESIGN.md: "The Qt layer's two renderers"), on an X display of
    // their own kept for this sbt's runs of them (QtXvfb.shared); raster's run of every spec is `rasterTest`
    Test / envVars ++= Def.uncached(qtSpecApps.value ++ QtXvfb.shared(thisProject.value.id)),
    // the example's own guest (`--demo=airspace`: QtAirspaceSpec)
    Compile / unmanagedResourceDirectories += (file("app") / "qt" / "src" / "main" / "resources").getAbsoluteFile,
    qtJvmClasspath := {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val out = baseDirectory.value / "out" / "classpath.txt"
      IO.write(out, cp.mkString("\n"))
      out
    },
    // the example's demos walked headless on the JVM, as qt/qtSmoke walks the native binary's
    qtSmoke := {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString).mkString(":")
      val java = javaHome.value.map(_ / "bin" / "java").getOrElse(file(sys.props("java.home")) / "bin" / "java")
      val command = Seq(java.getAbsolutePath, "--enable-native-access=ALL-UNNAMED", "-XX:+UseSerialGC",
        "-Deveryui.qt.lib=" + (qtJvmNatives / qtJvmLibraries).value.getAbsolutePath, "-cp", cp, "everyui.qt.QtApp")
      val log = streams.value.log
      val failed = QtSmoke.walk(command, (ThisBuild / baseDirectory).value, baseDirectory.value / "out-smoke", log.info(_))
      if (failed.nonEmpty) sys.error("the Qt smoke walk on the JVM failed: " + failed.mkString(", "))
    },
    // the specs that read the window's pixels at each QT_SCALE_FACTOR, in a JVM forked as the specs' own (QtScaled)
    scaledTest := {
      val conv = fileConverter.value
      val cp = (Test / fullClasspath).value.map(e => conv.toPath(e.data).toFile)
      val java = javaHome.value.map(_ / "bin" / "java").getOrElse(file(sys.props("java.home")) / "bin" / "java")
      val failed = QtScaled.jvm(java, (Test / javaOptions).value, cp, (Test / baseDirectory).value, qtSpecApps.value,
        streams.value.log.info(_))
      if (failed.nonEmpty) sys.error("the Qt specs on the JVM failed at a scale: " + failed.mkString(", "))
    },
    quickTest := {
      val conv = fileConverter.value
      val cp = (Test / fullClasspath).value.map(e => conv.toPath(e.data).toFile)
      val java = javaHome.value.map(_ / "bin" / "java").getOrElse(file(sys.props("java.home")) / "bin" / "java")
      val failed = QtScaled.jvm(java, (Test / javaOptions).value, cp, (Test / baseDirectory).value, qtSpecApps.value,
        streams.value.log.info(_), renderer = "quick")
      if (failed.nonEmpty) sys.error("the Qt specs on the JVM failed under the quick renderer: " + failed.mkString(", "))
    },
    // every spec drawn by raster, the fallback, offscreen and asked for by name, as `test` ran them before quick was the
    // default
    rasterTest := {
      val conv = fileConverter.value
      val cp = (Test / fullClasspath).value.map(e => conv.toPath(e.data).toFile)
      val java = javaHome.value.map(_ / "bin" / "java").getOrElse(file(sys.props("java.home")) / "bin" / "java")
      val failed = QtScaled.jvm(java, (Test / javaOptions).value, cp, (Test / baseDirectory).value, qtSpecApps.value,
        streams.value.log.info(_), every = (Test / definedTests).value.map(_.name))
      if (failed.nonEmpty) sys.error("the Qt specs on the JVM failed under the raster renderer: " + failed.mkString(", "))
    },
    // a native image of the example (GraalVM 25.3 or later, GRAALVM_HOME), the libraries in it as everyui-qt-jvm-natives
    // carries them, and the demos walked on it
    qtJvmNativeImage := {
      val conv = fileConverter.value
      val cp = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toFile) :+
        conv.toPath((qtJvmNativesPublished / Compile / packageBin).value).toFile
      val log = streams.value.log
      val graal = everyui.sbt.QtNativeImage.graalHome
      everyui.sbt.QtNativeImage.problem(graal).foreach(p => throw new sbt.internal.util.MessageOnlyException("qtJvmNativeImage: " + p))
      everyui.sbt.QtNativeImage.build(graal.get, cp, "everyui.qt.QtApp", baseDirectory.value / "out-image" / "everyui-qt-jvm",
        Nil, log.info(_))
    },
    qtNativeImageSmoke := {
      val image = qtJvmNativeImage.value
      val log = streams.value.log
      val failed = QtSmoke.walk(Seq(image.getAbsolutePath), (ThisBuild / baseDirectory).value,
        baseDirectory.value / "out-smoke-image", log.info(_))
      if (failed.nonEmpty) sys.error("the Qt smoke walk on the native image failed: " + failed.mkString(", "))
    }
  )

// --- the Monaco gallery and the terminal demo on the JVM's Qt backend, their guests in Qt WebEngine ------------------
//   sbt monacoQtJvm/run terminalQtJvm/run     (under xvfb-run; `--shot=out.png` saves a frame)
lazy val monacoQtJvm = (project in file("monaco/qt-jvm"))
  .settings(qtJvmSources(web = true, media = false))
  .settings(qtJvmApp)
  .settings(qtJvmBundle(web = true, media = false))
  .settings(
    name := "everyui-monaco-qt-jvm-gallery",
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= Seq(monacoSources, monacoGallerySources,
      (file("monaco") / "gallery" / "qt" / "src" / "main" / "scala").getAbsoluteFile),
    Compile / resourceGenerators += monacoResources.taskValue,
    Compile / mainClass := Some("everyui.monaco.gallery.GalleryQt")
  )

/** The directory of an embed's own files (xterm.js's, Monaco's) that holds `file`, from the files a module makes. */
def siteOf(files: Seq[File], file: String): String =
  files.find(_.getName == file).map(_.getParentFile.getAbsolutePath).getOrElse("")

/** The Monaco gallery's class path on the JVM, for a spec of qtJvm's that runs it as a program of its own. */
lazy val monacoQtJvmClasspath = Def.task {
  val conv = fileConverter.value
  (monacoQtJvm / Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString).mkString(":")
}

/** The terminal demo's class path on the JVM, for a spec of qtJvm's that runs it as a program of its own. */
lazy val terminalQtJvmClasspath = Def.task {
  val conv = fileConverter.value
  (terminalQtJvm / Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString).mkString(":")
}

lazy val terminalQtJvm = (project in file("terminal/qt-jvm"))
  .settings(qtJvmSources(web = true, media = false))
  .settings(qtJvmApp)
  .settings(
    name := "everyui-terminal-qt-jvm-demo",
    publish / skip := true,
    Compile / unmanagedSourceDirectories ++= Seq(terminalSources, terminalDemoSources,
      (file("terminal") / "demo" / "qt" / "src" / "main" / "scala").getAbsoluteFile),
    Compile / resourceGenerators += terminalResources.taskValue,
    Compile / mainClass := Some("everyui.terminal.demo.TerminalDemoQt")
  )

// --- qt on the JVM, published: everyui-qt-jvm (the backend over FFM, with its C++ as resources for an app that builds
// the libraries itself), everyui-qt-jvm-web and everyui-qt-jvm-media (the optional modules, found by name as on Scala
// Native), and everyui-qt-jvm-natives-linux-x86_64 (the libraries, built against Qt 6.4). Tested through the example
// (qtJvm/test, qtJvm/qtSmoke) and the galleries.
lazy val qtJvmPublished = (project in file("published/qt-jvm"))
  .settings(published)
  .settings(qtJvmSources(web = false, media = false))
  .settings(
    name := "everyui-qt-jvm",
    description := "EveryUI's UI layer over Qt 6 Widgets on the JVM (FFM), with the network module",
    Compile / resourceGenerators += fontResources.taskValue,
    Compile / resourceGenerators += sharedLicenses.taskValue
  )

def qtJvmModule(part: String): Seq[Setting[?]] = Seq(
  if (part == "web") qtCallAssets else Compile / resourceGenerators ++= Nil,
  // what the web guests' own code uses (the calls' JSON, their Vars)
  libraryDependencies ++= (if (part == "web") Seq("com.outr" %% "reactify" % reactifyVersion,
    "org.typelevel" %% "fabric-io" % fabricVersion) else Nil),
  excludeDependencies := (if (part == "web") Nil else excludeDependencies.value),   // (the published reactify)
  Compile / unmanagedSourceDirectories += (file("qt") / part / "src" / "main" / "scala").getAbsoluteFile,
  Compile / unmanagedResourceDirectories += (file("qt") / part / "src" / "main" / "resources").getAbsoluteFile,
  Compile / resourceGenerators += qtHeaders.taskValue,
  javacOptions ++= Seq("--release", "22"),
  qtJvmMetadata := Nil
) ++ qtEdition("jvm", (file("qt") / part).getAbsoluteFile)

lazy val qtJvmWebPublished = (project in file("published/qt-jvm-web"))
  .dependsOn(qtJvmPublished)
  .settings(published)
  .settings(qtJvmModule("web"))
  .settings(
    name := "everyui-qt-jvm-web",
    description := "Web guests in EveryUI's embeds on the Qt backend on the JVM, over Qt WebEngine"
  )

// --- monaco and terminal, published for the JVM's Qt backend: as monacoQtPublished and terminalQtPublished, their Scala
// compiled over everyui-qt-jvm-web (a dependency, so an app depends on either alone), with Monaco's or xterm's files as
// resources under everyui-monaco/<version>/ and everyui-terminal/<version>/ in the main jar, which qt/web reads from the
// class path and serves as everyui-embed://<site>/<path>: nothing to unpack. Tested through the gallery and the demo
// (monacoQtJvm, terminalQtJvm).
//
//   sbt monacoQtJvmPublished/publishLocal     everyui-monaco-qt-jvm
//   sbt terminalQtJvmPublished/publishLocal   everyui-terminal-qt-jvm
def embedQtJvm(sources: File, resources: Def.Initialize[Task[Seq[File]]]): Seq[Setting[?]] = Seq(
  Test / test := Def.uncached(sbt.protocol.testing.TestResult.Passed),
  Test / testFull := Def.uncached(sbt.protocol.testing.TestResult.Passed),
  excludeDependencies := Nil,   // the published reactify, as everyui-qt-jvm-web has it
  // (what their own code imports, which everyui-qt-jvm-web brings as well)
  libraryDependencies ++= Seq("com.outr" %% "reactify" % reactifyVersion, "org.typelevel" %% "fabric-io" % fabricVersion),
  Compile / unmanagedSourceDirectories += sources,
  Compile / resourceGenerators += resources.taskValue
)

lazy val monacoQtJvmPublished = (project in file("published/monaco-qt-jvm"))
  .dependsOn(qtJvmWebPublished)
  .settings(published)
  .settings(name := "everyui-monaco-qt-jvm",
    description := "Monaco as EveryUI components on the Qt backend on the JVM, over everyui-qt-jvm-web's Qt WebEngine")
  .settings(embedQtJvm(monacoSources, monacoResources))

lazy val terminalQtJvmPublished = (project in file("published/terminal-qt-jvm"))
  .dependsOn(qtJvmWebPublished)
  .settings(published)
  .settings(name := "everyui-terminal-qt-jvm",
    description := "A terminal (xterm.js) as an EveryUI component on the Qt backend on the JVM, over everyui-qt-jvm-web's Qt WebEngine")
  .settings(embedQtJvm(terminalSources, terminalResources))

lazy val qtJvmMediaPublished = (project in file("published/qt-jvm-media"))
  .dependsOn(qtJvmPublished)
  .settings(published)
  .settings(qtJvmModule("media"))
  .settings(
    name := "everyui-qt-jvm-media",
    description := "Players and voice audio in EveryUI on the Qt backend on the JVM, over Qt Multimedia"
  )

lazy val qtJvmNativesPublished = (project in file("published/qt-jvm-natives"))
  .settings(published)
  .settings(
    name := "everyui-qt-jvm-natives-linux-x86_64",
    description := "The Qt layer of EveryUI's JVM Qt backend for Linux x86-64, built against Qt 6.4: libeveryui_qt.so, " +
      "libeveryui_qt_media.so, libeveryui_qt_pdf.so and libeveryui_qt_web.so",
    crossPaths := false,
    autoScalaLibrary := false,
    // the libraries under native/linux-x86_64/, and native-image told to carry them
    Compile / resourceGenerators += Def.task {
      val from = (qtJvmNatives / qtJvmLibraries).value
      val to = (Compile / resourceManaged).value
      val libraries = (from * "*.so").get().map { so =>
        IO.copyFile(so, to / "native" / "linux-x86_64" / so.getName)
        to / "native" / "linux-x86_64" / so.getName
      }
      val metadata = to / "META-INF" / "native-image" / "com.outr" / name.value / "reachability-metadata.json"
      IO.write(metadata, "{\n  \"resources\": [\n    { \"glob\": \"native/linux-x86_64/*.so\" }\n  ]\n}\n")
      libraries :+ metadata
    }.taskValue
  )

// --- pdfPage: the web page webcheck's PdfCheck drives ------------------------------------------------------------
// The example's demo=pdf (app's PdfDemo and SamplePdf) over everyui-web, linked by sbt (the example's own web build is
// scala-cli's), laid out with pdf.js beside it as sbt-everyui's everyuiWebGuests lays it out:
//   sbt pdfPage/pdfBundle
//   java -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.PdfCheck webcheck/pdf-page/out-web
@transient val pdfBundle = taskKey[File]("The PdfCheck page in webcheck/pdf-page/out-web: main.js, index.html, the fonts and pictures, and everyui-pdfjs/")
lazy val pdfPage = (project in file("webcheck/pdf-page"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(
    name := "everyui-pdf-page",
    publish / skip := true,
    Compile / unmanagedSources ++= Seq("PdfDemo.scala", "SamplePdf.scala")
      .map(n => (file("app") / "src" / "main" / "scala" / "everyui" / "app" / n).getAbsoluteFile),
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("everyui.app.PdfPage"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    pdfBundle := {
      val root = (ThisBuild / baseDirectory).value
      val out = baseDirectory.value / "out-web"
      val linked = (Compile / fastLinkJS).value
      val dir = (Compile / fastLinkJS / scalaJSLinkerOutputDirectory).value
      val guests = (web / Compile / resources).value.filter(_.getPath.contains("everyui-pdfjs"))
      val managed = (web / Compile / resourceManaged).value
      IO.delete(out)
      IO.copyFile(dir / "main.js", out / "main.js")
      IO.copyFile(root / "memory" / "web" / "index.html", out / "index.html")
      (root / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, out / "fonts" / f.getName))
      (root / "assets" / "images" * "*").get().foreach(f => IO.copyFile(f, out / "images" / f.getName))
      guests.foreach(f => IO.copyFile(f, out / IO.relativize(managed, f).getOrElse(f.getName)))
      out
    }
  )

// --- switchPage: the web page webcheck's SwitchCheck drives ------------------------------------------------------
// A large screen shaped as Voidcraft's (a sidebar of conversations with tips, a Folders tree put back, kept tabs of
// kept conversations) switched between kept workspaces in a headless Chrome, held to budgets of main-thread time,
// reads after a write, style writes without a box and hit tests on a still page (everyui-web-switch-layout-cost.md):
//   sbt switchPage/switchCheck      fails where a switch is over a budget; the numbers in target/switch/web.md
@transient val switchBundle = taskKey[File]("The SwitchCheck page in webcheck/switch-page/out-web: main.js, index.html, the fonts and pictures")
@transient val switchCheck = taskKey[Unit]("Switch the switch page's kept workspaces in a headless Chrome, each switch held to SwitchCheck's budgets")
lazy val switchPage = (project in file("webcheck/switch-page"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(
    name := "everyui-switch-page",
    publish / skip := true,
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("everyui.switchpage.SwitchPage"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    switchBundle := {
      val root = (ThisBuild / baseDirectory).value
      val out = baseDirectory.value / "out-web"
      val linked = (Compile / fastLinkJS).value
      val dir = (Compile / fastLinkJS / scalaJSLinkerOutputDirectory).value
      IO.delete(out)
      IO.copyFile(dir / "main.js", out / "main.js")
      IO.copyFile(root / "memory" / "web" / "index.html", out / "index.html")
      (root / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, out / "fonts" / f.getName))
      (root / "assets" / "images" * "*").get().foreach(f => IO.copyFile(f, out / "images" / f.getName))
      out
    },
    switchCheck := {
      val page = switchBundle.value
      val conv = fileConverter.value
      val cp = (webcheck / Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val root = (ThisBuild / baseDirectory).value
      IO.createDirectory(root / "target" / "switch")
      val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp",
        cp.mkString(java.io.File.pathSeparator), "everyui.webcheck.SwitchCheck", page.getAbsolutePath, "--report",
        (root / "target" / "switch" / "web.md").getAbsolutePath)
      if (scala.sys.process.Process(command, root).! != 0) sys.error("a kept switch is over its budget (target/switch/web.md)")
    }
  )

// --- callPage: the web page webcheck's call checks drive ---------------------------------------------------------
// A call's pre-join step (its camera and microphone previewed and named, as Voidcraft's step names them) in a headless
// Chrome with its fake camera and microphone, LiveKit's client beside it as sbt-everyui's everyuiWebGuests lays it out:
//   sbt callPage/callCheck          fails where a device is named wrong (CallDevicesCheck) or a dialog's Return or
//                                   Escape presses the wrong button (DialogReturnCheck), or ScaleControl's − or + is no
//                                   step (ScaleClickCheck), or a drag begun on a picture is taken by the browser
//                                   (PictureDragCheck, 0.1.147), or a call encrypted end to end does not seal, open
//                                   with the same key, refuse another's or hide a sender in the clear, against a
//                                   LiveKit server of its own where there is one (CallEncryptionCheck, 0.1.99), or a
//                                   right click on a link in a transcript gives the wrong menu (LinkMenuCheck, 0.1.100), or a
//                                   highlighted passage's boxes are not where it is drawn or a change of its
//                                   wash drops the words selected (PassageCheck, 0.1.107), or a time picker's
//                                   wheel is not turned by a finger, a mouse or its wheel as it should be, or
//                                   what it is in scrolls under one (TimeWheelCheck, 0.1.108), or the
//                                   page of a WebView that has the keyboard is not said, or not given (FrameFocusCheck, 0.1.126, 0.1.140)
@transient val callBundle = taskKey[File]("The call checks' page in webcheck/call-page/out-web: main.js, index.html, the fonts and pictures, and everyui-livekit/")
@transient val callCheck = taskKey[Unit]("Run the call checks on the call page in a headless Chrome with its fake camera and microphone")
lazy val callPage = (project in file("webcheck/call-page"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(
    name := "everyui-call-page",
    publish / skip := true,
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("everyui.callpage.CallPage"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    callBundle := {
      val root = (ThisBuild / baseDirectory).value
      val out = baseDirectory.value / "out-web"
      val linked = (Compile / fastLinkJS).value
      val dir = (Compile / fastLinkJS / scalaJSLinkerOutputDirectory).value
      val guests = (web / Compile / resources).value.filter(_.getPath.contains("everyui-livekit"))
      val managed = (web / Compile / resourceManaged).value
      IO.delete(out)
      IO.copyFile(dir / "main.js", out / "main.js")
      IO.copyFile(root / "memory" / "web" / "index.html", out / "index.html")
      (root / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, out / "fonts" / f.getName))
      (root / "assets" / "images" * "*").get().foreach(f => IO.copyFile(f, out / "images" / f.getName))
      guests.foreach(f => IO.copyFile(f, out / IO.relativize(managed, f).getOrElse(f.getName)))
      out
    },
    callCheck := {
      val page = callBundle.value
      val conv = fileConverter.value
      val cp = (webcheck / Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val root = (ThisBuild / baseDirectory).value
      val failed = Seq("CallDevicesCheck", "DialogReturnCheck", "ScaleClickCheck", "PictureDragCheck", "CallEncryptionCheck",
        "LinkMenuCheck", "PassageCheck", "TimeWheelCheck", "FrameFocusCheck").filter { check =>
        val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp",
          cp.mkString(java.io.File.pathSeparator), "everyui.webcheck." + check, page.getAbsolutePath)
        scala.sys.process.Process(command, root).! != 0
      }
      if (failed.nonEmpty) sys.error("the call page's checks failed: " + failed.mkString(", "))
    }
  )

// --- richPage: the web page webcheck's RichEditCheck drives ------------------------------------------------------
// A message written in a rich-text editor inside a thread that scrolls, in a headless, muted Chrome, by the protocol's
// own keys and a paste (Matt, 2026-12-03: the caret was left out of view once the editor reached its maxHeight):
//   sbt richPage/richCheck          fails where an edit leaves the caret out of view, or a scroll moves where it shows
@transient val richBundle = taskKey[File]("The RichEditCheck page in webcheck/rich-page/out-web: main.js, index.html, the fonts and pictures")
@transient val richCheck = taskKey[Unit]("Write in the rich page's editor in a headless Chrome, the caret held in view after every edit")
lazy val richPage = (project in file("webcheck/rich-page"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(
    name := "everyui-rich-page",
    publish / skip := true,
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("everyui.richpage.RichPage"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    richBundle := {
      val root = (ThisBuild / baseDirectory).value
      val out = baseDirectory.value / "out-web"
      val linked = (Compile / fastLinkJS).value
      val dir = (Compile / fastLinkJS / scalaJSLinkerOutputDirectory).value
      IO.delete(out)
      IO.copyFile(dir / "main.js", out / "main.js")
      IO.copyFile(root / "memory" / "web" / "index.html", out / "index.html")
      (root / "assets" / "fonts" * "*.ttf").get().foreach(f => IO.copyFile(f, out / "fonts" / f.getName))
      (root / "assets" / "images" * "*").get().foreach(f => IO.copyFile(f, out / "images" / f.getName))
      out
    },
    richCheck := {
      val page = richBundle.value
      val conv = fileConverter.value
      val cp = (webcheck / Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val root = (ThisBuild / baseDirectory).value
      val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp",
        cp.mkString(java.io.File.pathSeparator), "everyui.webcheck.RichEditCheck", page.getAbsolutePath)
      if (scala.sys.process.Process(command, root).! != 0) sys.error("an edit in the rich page left the caret out of view")
    }
  )

// --- voicePage: the web page webcheck's MicrophoneCheck drives ---------------------------------------------------
// The microphone captured and a PcmPlayer played (everyui.audio), in a bundle sealed as an app's is and served with the
// headers its manifest gives, in a headless, muted Chrome with its fake microphone:
//   sbt voicePage/microphoneCheck   fails where a capture hears nothing, or a policy is broken, under BundlePolicy's page
//                                   policy or its strict one, with the capture worklet's file served, and without it
//                                   (not there, answered with HTML, never answered), when the ScriptProcessor records
@transient val voiceBundles = taskKey[Seq[File]]("The MicrophoneCheck page in webcheck/voice-page/out-web, sealed: page/ as it is, and strict/ made strict by WebStrict")
@transient val microphoneCheck = taskKey[Unit]("Capture the microphone and play PCM in a headless Chrome, under the page's policy and the strict one, with and without the capture worklet's file")
lazy val voicePage = (project in file("webcheck/voice-page"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(
    name := "everyui-voice-page",
    publish / skip := true,
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("everyui.voicepage.VoicePage"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    everyuiWebStage := WebStage.Fast,
    voiceBundles := Def.uncached {
      val out = baseDirectory.value / "out-web"
      val scripts = everyuiWebScripts.value
      val guests = everyuiWebGuests.value
      IO.delete(out)
      Seq("page", "strict").map { name =>
        val dir = out / name
        scripts.writeTo(dir, baseDirectory.value / "index.html")
        IO.copyDirectory(guests / "everyui-audio", dir / "everyui-audio")
        if (name == "strict") WebStrict.writeTo(dir)
        WebBundle.seal(dir, compress = false)
        dir
      }
    },
    microphoneCheck := Def.uncached {
      val pages = voiceBundles.value
      val conv = fileConverter.value
      val cp = (webcheck / Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val root = (ThisBuild / baseDirectory).value
      val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp",
        cp.mkString(java.io.File.pathSeparator), "everyui.webcheck.MicrophoneCheck") ++ pages.map(_.getAbsolutePath)
      if (scala.sys.process.Process(command, root).! != 0)
        sys.error("the microphone or a PcmPlayer failed under a policy of BundlePolicy's")
    }
  )

// --- workerPage: the web page webcheck's WorkerCheck drives ------------------------------------------------------
// Two dedicated workers (everyuiWebWorkers) with a .wasm each, sealed as an app's bundle is and served with the headers
// its manifest gives (BundlePolicy, cross-origin isolated), in a headless, muted Chrome:
//   sbt workerPage/workerCheck      fails where a round trip through Worker.ask, or the bundle's policy, does
//   VOIDCRAFT_MLS_WEB=<dir> sbt workerPage/workerCheck   also round trips through Voidcraft's real MLS library (voidcraftMlsWeb)
@transient val workerBundle = taskKey[File]("The WorkerCheck page in webcheck/worker-page/out-web: main.js, index.html, and its workers' files, sealed")
@transient val workerCheck = taskKey[Unit]("Ask the worker page's two workers round trips in a headless Chrome, under the bundle's own policy")
// the module the workers start, written here byte by byte (nothing builds WebAssembly in this build): a type
// (i32, i32) -> i32, one function of it, exported as "add", whose body adds its two locals
lazy val adderWasm: Array[Byte] = ("0061736d01000000" + "0107016002" + "7f7f017f" + "03020100" + "070701036164640000" +
  "0a09010700200020016a0b").grouped(2).map(h => Integer.parseInt(h, 16).toByte).toArray
// Voidcraft's real MLS library (voidcraft-mls over OpenMLS, its web build: wasm-bindgen's no-modules glue
// voidcraft_mls.js and voidcraft_mls_bg.wasm, as Voidcraft's `scripts/mls-native.sh app` writes to
// <MLS_SCRATCH>/out/app/web), read from where VOIDCRAFT_MLS_WEB names, never copied here; with it the worker page has a
// third worker, "mls", and the check a round trip through it (MlsRound). Without it that round is skipped, and said so.
lazy val voidcraftMlsWeb: Option[File] = sys.env.get("VOIDCRAFT_MLS_WEB").filter(_.trim.nonEmpty).map(file)
def voidcraftMlsComplete(dir: File): Boolean = (dir / "voidcraft_mls.js").isFile && (dir / "voidcraft_mls_bg.wasm").isFile
lazy val workerPage = (project in file("webcheck/worker-page"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(web)
  .settings(
    name := "everyui-worker-page",
    publish / skip := true,
    scalaJSUseMainModuleInitializer := true,
    Compile / mainClass := Some("everyui.workerpage.WorkerPage"),
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)
      .withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2021))),
    everyuiWebStage := WebStage.Fast,
    everyuiWebWorkers := {
      val wasm = WebAsset(target.value / "adder.wasm", "adder.wasm")
      Seq(
        WebWorker("adder", entry = Some("everyui.workerpage.AdderWorker"),
          scripts = Seq(WebAsset(baseDirectory.value / "adder-glue.js", "adder-glue.js")), wasm = Some(wasm),
          init = WasmInit.Bindgen("adder_bindgen")),
        WebWorker("plain", entry = Some("everyui.workerpage.AdderWorker"), wasm = Some(wasm), init = WasmInit.Instantiate)) ++
        voidcraftMlsWeb.filter(voidcraftMlsComplete).map { dir =>
          WebWorker("mls", entry = Some("everyui.workerpage.MlsWorker"),
            scripts = Seq(WebAsset(dir / "voidcraft_mls.js", "voidcraft_mls.js")),
            wasm = Some(WebAsset(dir / "voidcraft_mls_bg.wasm", "voidcraft_mls_bg.wasm")), init = WasmInit.Bindgen())
        }.toSeq
    },
    workerBundle := Def.uncached {
      val out = baseDirectory.value / "out-web"
      val scripts = everyuiWebScripts.value
      val workers = everyuiWebWorkerFiles.value
      IO.write(target.value / "adder.wasm", adderWasm)
      IO.delete(out)
      scripts.writeTo(out, baseDirectory.value / "index.html")
      workers.writeTo(out)
      // EveryUI's guests the check needs: the frame host, and pdf.js, whose .wasm the page's policy must not take for its own
      val guests = everyuiWebGuests.value
      Seq("everyui-frame", "everyui-pdfjs").foreach(d => IO.copyDirectory(guests / d, out / d))
      WebBundle.seal(out, compress = false)
      out
    },
    workerCheck := Def.uncached {
      val log = streams.value.log
      voidcraftMlsWeb match {
        case Some(dir) if !voidcraftMlsComplete(dir) =>
          sys.error(s"VOIDCRAFT_MLS_WEB names $dir, which has no voidcraft_mls.js and voidcraft_mls_bg.wasm (Voidcraft's scripts/mls-native.sh app builds them)")
        case Some(dir) => log.info(s"workerCheck: Voidcraft's MLS library from $dir")
        case None => log.warn("workerCheck: skipping the round trip through Voidcraft's real MLS library: VOIDCRAFT_MLS_WEB is not set " +
          "(the directory of its web build, voidcraft_mls.js and voidcraft_mls_bg.wasm)")
      }
      val page = workerBundle.value
      val conv = fileConverter.value
      val cp = (webcheck / Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toAbsolutePath.toString)
      val root = (ThisBuild / baseDirectory).value
      val command = Seq(sys.props("java.home") + "/bin/java") ++ forkedJvm ++ Seq("-cp",
        cp.mkString(java.io.File.pathSeparator), "everyui.webcheck.WorkerCheck", page.getAbsolutePath)
      if (scala.sys.process.Process(command, root).! != 0) sys.error("a round trip through a web worker failed")
    }
  )
