package everyui.sbt

import org.scalajs.linker.interface.{ESVersion, ModuleInitializer, ModuleKind, ModuleSplitStyle, StandardConfig}
import org.scalajs.sbtplugin.ScalaJSPlugin
import org.scalajs.sbtplugin.ScalaJSPlugin.autoImport.*
import sbt.*
import sbt.Keys.*

import scala.annotation.nowarn
import scala.concurrent.Await
import scala.concurrent.duration.Duration

/** Builds an EveryUI web app as JavaScript, WebAssembly, or both, on every Scala.js project of a build that has it
  * (`addSbtPlugin("com.outr" % "sbt-everyui" % …)`). The app chooses with one setting, and its bundle task writes
  * what that gives:
  *
  * {{{
  *   everyuiWebTarget := WebTarget.Both,
  *   webBundle := Def.uncached {
  *     val out = baseDirectory.value / "out"
  *     IO.delete(out)
  *     everyuiWebScripts.value.writeTo(out, baseDirectory.value / "index.html")
  *     everyuiWebFaceFiles.value.writeTo(out)   // fonts/<face>.woff2, cut to what the app draws, and their rules
  *     IO.copyDirectory(everyuiWebGuests.value, out)   // everyui-hls/<version>/, everyui-monaco/<version>/, ...
  *     everyuiWebWorkerFiles.value.writeTo(out)   // everyui-workers/<name>/: each worker's script, glue, .wasm, Scala.js
  *     WebAsset.writeTo(everyuiWebAssets.value, out)   // the app's own files that are not Scala.js
  *     // icons, …
  *     WebBundle.seal(out)   // for a CDN: hashed names, everything but index.html cached for good (optional)
  *     out
  *   }
  * }}}
  *
  * The JavaScript build is the project's own `fullLinkJS`, as its `scalaJSLinkerConfig` sets it. The WebAssembly build
  * links the same IR with that configuration made an ES2022 module with `useWebAssembly`, into
  * `target/everyui-wasm`. Both run Scala.js's minifier (`everyuiWebMinify`, true by default, as sbt-scalajs already
  * has it for `fullLinkJS`): it takes about 40% off main.js and 65% off main.wasm. The JavaScript build's `fullLinkJS`
  * runs Closure Compiler over that (`everyuiWebClosure`, true by default; never `fastLinkJS` or the WebAssembly build,
  * which Closure cannot read, nor an ES module, for which Scala.js refuses it): about a third more off main.js
  * over the wire.
  *
  * `everyuiWebStage := WebStage.Fast` links both builds with `fastLinkJS`'s configuration instead, unminified, for
  * development; the bundle task's log says which stage built it.
  *
  * A dedicated worker (`everyuiWebWorkers`, `WebWorker`) has Scala.js of its own: its `entry`, an object with a
  * `main`, linked from the same IR on its own (`everyuiWebWorkerLinkJS`), with the stage's configuration made a script
  * (`ModuleKind.NoModule`, one module, Closure where the page's would take it), which a classic worker loads with
  * `importScripts` after its glue and its .wasm. Nothing of the page's is linked into it but what the entry reaches. */
object EveryUIWebPlugin extends AutoPlugin {
  // EveryUIPlugin's settings (everyuiAppFonts) first
  override def requires: Plugins = ScalaJSPlugin && EveryUIPlugin
  override def trigger: PluginTrigger = allRequirements

  object autoImport {
    type WebTarget = everyui.sbt.WebTarget
    val WebTarget: everyui.sbt.WebTarget.type = everyui.sbt.WebTarget
    type WebScripts = everyui.sbt.WebScripts
    type WebStage = everyui.sbt.WebStage
    val WebStage: everyui.sbt.WebStage.type = everyui.sbt.WebStage
    val WebBundle: everyui.sbt.WebBundle.type = everyui.sbt.WebBundle
    type WebFace = everyui.sbt.WebFace
    val WebFace: everyui.sbt.WebFace.type = everyui.sbt.WebFace
    type WebGlyphs = everyui.sbt.WebGlyphs
    val WebGlyphs: everyui.sbt.WebGlyphs.type = everyui.sbt.WebGlyphs
    type WebFaces = everyui.sbt.WebFaces
    type WebAsset = everyui.sbt.WebAsset
    val WebAsset: everyui.sbt.WebAsset.type = everyui.sbt.WebAsset
    type WebWorker = everyui.sbt.WebWorker
    val WebWorker: everyui.sbt.WebWorker.type = everyui.sbt.WebWorker
    type WasmInit = everyui.sbt.WasmInit
    val WasmInit: everyui.sbt.WasmInit.type = everyui.sbt.WasmInit
    type WebWorkerFiles = everyui.sbt.WebWorkerFiles
    val WebBundleManifest: everyui.sbt.WebBundleManifest.type = everyui.sbt.WebBundleManifest
    val WebStrict: everyui.sbt.WebStrict.type = everyui.sbt.WebStrict

    val everyuiWebTarget = settingKey[WebTarget]("What the web app is built as: WebTarget.Js (the default), WebTarget.Wasm, or WebTarget.Both (WebAssembly where the browser runs it, JavaScript elsewhere)")
    val everyuiWebStage = settingKey[WebStage]("How far the web app is linked: WebStage.Full (the default, fullLinkJS, a release) or WebStage.Fast (fastLinkJS, for development), for its JavaScript and WebAssembly builds alike")
    val everyuiWebScripts = taskKey[WebScripts]("The web app linked at everyuiWebStage for everyuiWebTarget; writeTo(out, page) writes them and the page")
    val everyuiWebMinify = settingKey[Boolean]("Whether the full link runs Scala.js's minifier, on fullLinkJS and everyuiWasmLinkJS alike (true, the default)")
    val everyuiWebClosure = settingKey[Boolean]("Whether the JavaScript build's fullLinkJS runs Closure Compiler after the minifier (true, the default), where Scala.js can: a script (ModuleKind.NoModule), Longs not as BigInts. Never fastLinkJS or the WebAssembly build")
    val everyuiWasmLinkJS = taskKey[File]("The web app linked at everyuiWebStage to WebAssembly: a directory of main.js, __loader.js and main.wasm")
    val everyuiWebFonts = taskKey[File]("EveryUI's fonts, taken from the everyui-web jar on the classpath, with everyuiAppFonts: a directory for the bundle to copy as fonts/")
    val everyuiWebFaces = settingKey[Seq[WebFace]]("The faces the web app draws with, EveryUI's (WebFace.OpenSans, …) and its own (files in everyuiAppFonts), which everyuiWebFaceFiles ships as WOFF2 cut to what the app draws, with the page's @font-face rules and preloads: WebFace.bundled by default")
    val everyuiWebFaceTrueType = settingKey[Boolean]("Ship each face as TrueType too, after its WOFF2, for an engine that reads no WOFF2 of today's (webOS 3's Chromium 38): false by default")
    val everyuiWebFaceFiles = taskKey[WebFaces]("everyuiWebFaces over everyuiWebFonts: writeTo(out), once the scripts are written, writes their files into out/fonts and their rules into out/index.html")
    val everyuiWebGuests = taskKey[File]("The web guests' files (everyui-web's hls.js, everyui-monaco's editor, everyui-terminal's xterm.js), taken from their modules on the classpath: a directory whose everyui-<module>/ directories the bundle copies next to the page")
    val everyuiWebAssets = settingKey[Seq[WebAsset]]("Files the web bundle ships that are not Scala.js (a .wasm, its glue, data), each at its path under a directory, which WebAsset.writeTo(everyuiWebAssets.value, out) copies into the bundle for WebBundle.seal to fingerprint: none by default")
    val everyuiWebWorkers = settingKey[Seq[WebWorker]]("The dedicated web workers the bundle ships (WebWorker: its glue scripts, its .wasm and its Scala.js entry), each started by everyui-web's everyui.worker.Worker(name): none by default")
    val everyuiWebWorkerLinkJS = taskKey[Map[String, File]]("Each everyuiWebWorkers entry linked on its own at everyuiWebStage as a script (NoModule), by the worker's name: its main.js")
    val everyuiWebWorkerFiles = taskKey[WebWorkerFiles]("everyuiWebWorkers with their linked Scala.js: writeTo(out), once the scripts have written index.html, writes everyui-workers/<name>/ and names each worker in the page")
  }
  import autoImport.*

  override def projectSettings: Seq[Setting[?]] = Seq(
    everyuiWebTarget := WebTarget.Js,
    everyuiWebStage := WebStage.Full,
    everyuiWebMinify := true,
    everyuiWebClosure := true,
    everyuiWebFaces := WebFace.bundled,
    everyuiWebFaceTrueType := false,
    everyuiWebAssets := Nil,
    everyuiWebWorkers := Nil,
    everyuiWebFaceFiles :=
      Def.uncached(WebFaces(everyuiWebFonts.value, everyuiWebFaces.value, everyuiWebFaceTrueType.value)),
    Compile / fullLinkJS / scalaJSLinkerConfig := {
      val config = (Compile / fullLinkJS / scalaJSLinkerConfig).value.withMinify(everyuiWebMinify.value)
      closure(config, everyuiWebClosure.value && closes(config))
    },
    everyuiWasmLinkJS := Def.uncached {
      val log = streams.value.log
      val impl = (Compile / scalaJSLinkerImpl).value
      val config = closure(linkerConfig.value, on = false)
        .withModuleKind(ModuleKind.ESModule)
        .withESFeatures(_.withUseWebAssembly(true).withESVersion(ESVersion.ES2022))
      val ir = (Compile / scalaJSIR).value.data
      val initializers = (Compile / scalaJSModuleInitializers).value
      val logger = scalaJSLoggerFactory.value(log)
      val out = target.value / "everyui-wasm"
      IO.delete(out)
      IO.createDirectory(out)
      log.info(s"Linking ${name.value} to WebAssembly, ${stageName(everyuiWebStage.value)}, in $out")
      val linker = impl.clearableLinker(config)
      import scala.concurrent.ExecutionContext.Implicits.global
      Await.result(linker.link(ir, initializers, impl.outputDirectory(out.toPath), logger), Duration.Inf)
      out
    },
    everyuiWebWorkerLinkJS := Def.uncached(Def.taskDyn {
      val entries = everyuiWebWorkers.value.flatMap(w => w.entry.map(w.name -> _))
      if (entries.isEmpty) Def.task(Map.empty[String, File])
      else Def.task {
        val log = streams.value.log
        val impl = (Compile / scalaJSLinkerImpl).value
        val stage = everyuiWebStage.value
        val closing = everyuiWebClosure.value
        // a classic worker's script whatever the page is: importScripts takes no module, and a no-modules glue
        // defines its global in none
        val script = linkerConfig.value.withModuleKind(ModuleKind.NoModule).withModuleSplitStyle(ModuleSplitStyle.FewestModules)
        val config = closure(script, stage == WebStage.Full && closing && closes(script))
        val ir = (Compile / scalaJSIR).value.data
        val logger = scalaJSLoggerFactory.value(log)
        val app = name.value
        val root = target.value / "everyui-workers"
        IO.delete(root)
        import scala.concurrent.ExecutionContext.Implicits.global
        entries.map { case (worker, entry) =>
          val out = root / worker
          IO.createDirectory(out)
          log.info(s"Linking $app's web worker $worker ($entry), ${stageName(stage)}, in $out")
          val linker = impl.clearableLinker(config)
          Await.result(linker.link(ir, Seq(ModuleInitializer.mainMethodWithArgs(entry, "main")),
            impl.outputDirectory(out.toPath), logger), Duration.Inf)
          worker -> out / "main.js"
        }.toMap
      }
    }.value),
    everyuiWebWorkerFiles := Def.uncached(WebWorkerFiles(everyuiWebWorkers.value, everyuiWebWorkerLinkJS.value)),
    everyuiWebFonts := Def.uncached {
      val converter = fileConverter.value
      val jar = (Compile / dependencyClasspath).value.map(a => converter.toPath(a.data).toFile)
        .find(_.getName.startsWith("everyui-web"))
        .getOrElse(sys.error("everyui-web is not on the classpath: add \"com.outr\" %% \"everyui-web\" to libraryDependencies"))
      // not everyuiFonts' directory: a bundle task may ask for both, and they would clear each other's
      val out = target.value / "everyui-web-fonts"
      IO.delete(out)
      ModuleFiles.copy(Seq(jar), "everyui/fonts/", out)
      ModuleFiles.appFonts(EveryUIPlugin.autoImport.everyuiAppFonts.value, out / "everyui" / "fonts")
      out / "everyui" / "fonts"
    },
    everyuiWebGuests := Def.uncached {
      val converter = fileConverter.value
      val out = target.value / "everyui-guests"
      IO.delete(out)
      ModuleFiles.guests((Compile / dependencyClasspath).value.map(a => converter.toPath(a.data).toFile), out)
      out
    },
    everyuiWebScripts := Def.uncached(Def.taskDyn {
      val jsModule = linkerConfig.value.moduleKind == ModuleKind.ESModule
      val stage = everyuiWebStage.value
      streams.value.log.info(s"[sbt-everyui] web bundle: ${stageName(stage)}")
      val js = stage match {
        case WebStage.Full => Def.task((Compile / fullLinkJSOutput).value / "main.js")
        case WebStage.Fast => Def.task((Compile / fastLinkJSOutput).value / "main.js")
      }
      everyuiWebTarget.value match {
        case WebTarget.Js => Def.task(WebScripts(Some(js.value), jsModule, None))
        case WebTarget.Wasm => Def.task(WebScripts(None, jsModule, Some(everyuiWasmLinkJS.value)))
        case WebTarget.Both => Def.task(WebScripts(Some(js.value), jsModule, Some(everyuiWasmLinkJS.value)))
      }
    }.value)
  )

  /** The linker configuration of the stage everyuiWebStage names: the JavaScript build's, which the WebAssembly one
    * starts from. */
  private def linkerConfig = Def.setting {
    val full = (Compile / fullLinkJS / scalaJSLinkerConfig).value
    val fast = (Compile / fastLinkJS / scalaJSLinkerConfig).value
    everyuiWebStage.value match {
      case WebStage.Full => full
      case WebStage.Fast => fast
    }
  }

  /** Whether Scala.js's Closure pass takes `config`: a script, as a page loads one (Scala.js refuses Closure for an ES
    * module, and for anything split into modules, which needs one), with Longs not as BigInts, which it also refuses. */
  private def closes(config: StandardConfig): Boolean =
    config.moduleKind == ModuleKind.NoModule && !config.esFeatures.allowBigIntsForLongs

  // Closure turned on or off: Scala.js has it deprecated, warning of its removal
  @nowarn("cat=deprecation")
  private def closure(config: StandardConfig, on: Boolean): StandardConfig = config.withClosureCompilerIfAvailable(on)

  private def stageName(stage: WebStage): String = stage match {
    case WebStage.Full => "full link (release)"
    case WebStage.Fast => "fast link (development)"
  }
}
