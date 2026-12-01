package everyui.sbt

import sbt.*
import sbt.Keys.*

import scala.scalanative.build.{GC, NativeConfig}
import scala.scalanative.sbtplugin.ScalaNativePlugin
import scala.scalanative.sbtplugin.ScalaNativePlugin.autoImport.*

/** An EveryUI app on the Linux desktop's Qt backend (everyui-qt): a Scala Native project whose link compiles the
  * backend's C++ (in its jar) against the system's Qt 6 (6.4 or later) and libcurl, with their flags from pkg-config.
  * Enabled by a project, never by itself:
  *
  * {{{
  *   lazy val linux = project.enablePlugins(ScalaNativePlugin, EveryUIQtPlugin)
  *     .settings(libraryDependencies += "com.outr" %% "everyui-qt" % everyuiVersion.value)
  * }}}
  *
  * A link first checks pkg-config has each package (`everyuiQtCheck`, which names those it has not). It links Qt's
  * Widgets and Svg; with everyui-qt-media among the dependencies (`everyuiQtMedia`), for players and voice audio, Qt
  * Multimedia too. With everyui-qt-web (`everyuiQtWeb`), for embeds, it builds the web guests' library against Qt
  * WebEngine (`everyuiQtWebLibrary`) and embeds it in the binary with the classpath's resources (the guests' pages and
  * scripts: `everyuiQtEmbedded`), which the program opens as its first guest is made: the binary itself links no Qt
  * WebEngine. everyui-monaco-qt and everyui-terminal-qt bring everyui-qt-web with them and count as it. An app with
  * neither (a tray, a form) links no more than Widgets, Gui, Core and Svg, and libcurl. */
object EveryUIQtPlugin extends AutoPlugin {
  override def requires: Plugins = ScalaNativePlugin && EveryUIPlugin
  override def trigger: PluginTrigger = noTrigger

  object autoImport {
    def QtPackages: everyui.sbt.QtPackages.type = everyui.sbt.QtPackages

    val everyuiQtWeb = settingKey[Boolean]("Embeds (everyui-qt-web): the web guests' library built against Qt WebEngine and embedded in the binary with the classpath's resources: true where everyui-qt-web, everyui-monaco-qt or everyui-terminal-qt is among libraryDependencies, by default")
    val everyuiQtEmbedded = settingKey[Seq[String]]("With everyuiQtWeb, the classpath's resources embedded in the binary for the embeds' pages, as Scala Native's glob patterns over a resource's path: all of them (\"**\") by default, Monaco's and xterm.js's files among them")
    val everyuiQtMedia = settingKey[Boolean]("Link Qt Multimedia, for players and voice audio (everyui-qt-media): true where everyui-qt-media is among libraryDependencies, by default")
    @transient val everyuiQtWebLibrary = taskKey[Seq[File]]("With everyuiQtWeb, the web guests' library (libeveryui_qt_web.so) built against the machine's Qt WebEngine from everyui-qt-web's C++, in a class path directory of its own that a link embeds: none without")
    @transient val everyuiQtGcProbe = taskKey[Seq[File]]("everyui-qt's look at the collector (what its last collection left in use, DebugHeap.afterGc) as a native library of its own, compiled against the headers and with the defines of the nativelib the app links, in a class path directory a link reads (QtGcProbe): none where the class path has no everyui-qt")
    val everyuiQtPkgConfig = settingKey[Seq[String]]("How pkg-config is run for Qt's and libcurl's flags and the check before a link: Seq(\"pkg-config\") by default; where nativeConfig's clang++ is not the machine's own (a container's), the same container's, e.g. Seq(\"docker\", \"exec\", \"build\", \"pkg-config\")")
    @transient val everyuiQtCheck = taskKey[Unit]("Check that pkg-config finds Qt 6 (Widgets and Svg, Multimedia with everyuiQtMedia, WebEngine with everyuiQtWeb) and libcurl, naming each it does not: run before every link")
    val everyuiQtHeapCap = settingKey[String]("The most the collector's heap may grow to, as GC_MAXIMUM_HEAP_SIZE says it (\"1g\", \"768m\"): the binary puts it in its environment as it starts unless that has GC_MAXIMUM_HEAP_SIZE already, so a launcher's or a person's own wins; \"512m\" by default, \"\" to leave it to the collector (the machine's memory)")
    val everyuiQtGcThreads = settingKey[Int]("How many threads Commix marks and sweeps with, as GC_NPROCS says it, put in the binary's environment as it starts unless that has GC_NPROCS already (at most the processors less one): 4 by default, 0 to leave it to the collector (the processors less one, at most 8)")
  }
  import autoImport.*

  /** `c` with the Qt layer's C++ options and Qt's and libcurl's flags (Qt Multimedia's with `media`), and with `web` the
    * classpath's resources `embedded` matches in the binary (everyui-qt-web's guests' files, and their library's, which
    * is always) and the Qt layer's functions exported for that library. Never WebEngine's flags: the library links it. */
  def config(c: NativeConfig, web: Boolean, media: Boolean, embedded: Seq[String] = Seq("**"),
             pkgConfig: Seq[String] = QtPackages.pkgConfig): NativeConfig = {
    val withResources =
      if (web) c.withEmbedResources(true).withResourceIncludePatterns((embedded :+ "everyui-qt-web/**").distinct) else c
    withResources.withCompileOptions(c.compileOptions ++ QtPackages.flags("--cflags", web = false, media, pkgConfig))
      .withCppOptions(c.cppOptions ++ QtPackages.cppOptions)
      .withLinkingOptions(c.linkingOptions ++ QtPackages.flags("--libs", web = false, media, pkgConfig) ++
        QtPackages.linkOptions ++ (if (web) QtWebLibrary.exportOptions else Nil))
  }

  /** `c` with Commix, Scala Native's parallel collector (it marks on several threads and sweeps beside the program, where
    * Immix does both alone with the program stopped), and the heap's cap and its threads as defaults the binary sets
    * in its own environment before its collector starts, unless that has them (the C++ layer's constructor: Scala Native
    * reads GC_* from the environment as it starts, and a value built in with GarbageCollectorConfig fails the build
    * under a collector that has no such setting). An app's own `nativeConfig ~= (_.withGC(GC.immix))` after it wins. */
  def collector(c: NativeConfig, heapCap: String, threads: Int): NativeConfig =
    c.withGC(GC.commix).withCppOptions(c.cppOptions ++
      (if (heapCap.nonEmpty) Seq("-DEVERYUI_GC_MAXIMUM_HEAP_SIZE=\"" + heapCap + "\"") else Nil) ++
      (if (threads > 0) Seq("-DEVERYUI_GC_NPROCS=" + threads.toString) else Nil))

  /** everyuiQtWebLibrary as class path entries. */
  private val webLibrary = Def.task {
    val conv = fileConverter.value
    Def.uncached(everyuiQtWebLibrary.value.map(d => Attributed.blank(conv.toVirtualFile(d.toPath): xsbti.HashedVirtualFileRef)))
  }

  /** everyuiQtGcProbe as class path entries. */
  private val gcProbe = Def.task {
    val conv = fileConverter.value
    Def.uncached(everyuiQtGcProbe.value.map(d => Attributed.blank(conv.toVirtualFile(d.toPath): xsbti.HashedVirtualFileRef)))
  }

  /** The artifacts that bring Qt WebEngine's embeds: everyui-qt-web, and the embeds over it. */
  val webArtifacts: Set[String] = Set("everyui-qt-web", "everyui-monaco-qt", "everyui-terminal-qt")

  override def projectSettings: Seq[Setting[?]] = Seq(
    everyuiQtWeb := libraryDependencies.value.exists(m => webArtifacts(m.name)),
    everyuiQtEmbedded := Seq("**"),
    everyuiQtMedia := libraryDependencies.value.exists(_.name == "everyui-qt-media"),
    everyuiQtPkgConfig := QtPackages.pkgConfig,
    everyuiQtHeapCap := "512m",
    everyuiQtGcThreads := 4,
    everyuiQtCheck := Def.uncached {
      val (web, media, pkgConfig) = (everyuiQtWeb.value, everyuiQtMedia.value, everyuiQtPkgConfig.value)
      val absent = QtPackages.missing(web, media, n => QtPackages.exists(n, pkgConfig))
      // the problem alone, without a stack trace under it
      if (absent.nonEmpty) throw new sbt.internal.util.MessageOnlyException(QtPackages.problem(web, media, absent))
    },
    // a link (the app's, a spec's) says a missing library by name before a compiler error would; compiling and
    // publishing need none of them
    Compile / nativeLink := Def.uncached((Compile / nativeLink).dependsOn(everyuiQtCheck).value),
    Test / nativeLink := Def.uncached((Test / nativeLink).dependsOn(everyuiQtCheck).value),
    // the web guests' library, on the class path a link embeds from (and nothing else: compiling and publishing need no
    // Qt WebEngine)
    everyuiQtWebLibrary := Def.uncached {
      if (!everyuiQtWeb.value) Nil
      else {
        val conv = fileConverter.value
        val classpath = ((Compile / exportedProducts).value ++ (Compile / dependencyClasspath).value)
          .map(e => conv.toPath(e.data).toFile)
        val out = target.value / "everyui-qt-web"
        // Scala Native's own clang++, which compiles the rest of the Qt layer
        val clang = Option(nativeConfig.value.clangPP).map(_.toString).filter(_.nonEmpty).getOrElse("clang++")
        QtWebLibrary.build(classpath, file(clang), out / "classes", out / "work", streams.value.log.info(_),
          everyuiQtPkgConfig.value).toSeq
      }
    },
    // the look at the collector, compiled against the nativelib on the same class path
    everyuiQtGcProbe := Def.uncached {
      val conv = fileConverter.value
      val classpath = ((Compile / exportedProducts).value ++ (Compile / dependencyClasspath).value)
        .map(e => conv.toPath(e.data).toFile)
      QtGcProbe.build(classpath, target.value / "everyui-qt-gc").toSeq
    },
    Compile / fullClasspath := Def.uncached((Compile / fullClasspath).value ++ webLibrary.value ++ gcProbe.value),
    Test / fullClasspath := Def.uncached((Test / fullClasspath).value ++ webLibrary.value ++ gcProbe.value),
    nativeConfig := collector(config(nativeConfig.value, everyuiQtWeb.value, everyuiQtMedia.value,
      everyuiQtEmbedded.value, everyuiQtPkgConfig.value), everyuiQtHeapCap.value, everyuiQtGcThreads.value)
  )
}
