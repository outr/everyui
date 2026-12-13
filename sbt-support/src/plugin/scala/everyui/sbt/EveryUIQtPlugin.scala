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
  * A link first checks pkg-config has each package (`everyuiQtCheck`, which names those it has not), and that Qt's qsb
  * and rcc are there, which bake the quick renderer's shaders into the binary (`everyuiQtShaders`). It links Qt's
  * Widgets, Svg and Quick; with everyui-qt-media among the dependencies (`everyuiQtMedia`), for players and voice audio,
  * Qt Multimedia too, and it builds the PDFs' library against Qt PDF (`everyuiQtPdfLibrary`) and embeds it in the
  * binary, which the program opens as its first PdfView needs it: the binary links no Qt PDF, so a machine without it
  * plays and a PdfView says it has no renderer. With everyui-qt-web (`everyuiQtWeb`), for embeds, it builds the web
  * guests' library against Qt WebEngine (`everyuiQtWebLibrary`) and embeds it in the binary with the classpath's
  * resources (the guests' pages and scripts: `everyuiQtEmbedded`), which the program opens as its first guest is made:
  * the binary itself links no Qt WebEngine. everyui-monaco-qt and everyui-terminal-qt bring everyui-qt-web with them and count as it. An app with
  * neither (a tray, a form) links no more than Widgets, Gui, Core, Svg and Quick, and libcurl.
  *
  * Or the app carries its Qt (`everyuiQtBundle`, QtBundle): with `everyuiQtBundled := true` the link is against the Qt
  * Project's official binaries of the current release (`everyuiQtVersion`, fetched once into `everyuiQtCache`) rather
  * than the system's, and the binary finds them in the bundle's lib/. The plain path is as it was. */
object EveryUIQtPlugin extends AutoPlugin {
  override def requires: Plugins = ScalaNativePlugin && EveryUIPlugin
  override def trigger: PluginTrigger = noTrigger

  object autoImport {
    def QtPackages: everyui.sbt.QtPackages.type = everyui.sbt.QtPackages

    val everyuiQtWeb = settingKey[Boolean]("Embeds (everyui-qt-web): the web guests' library built against Qt WebEngine and embedded in the binary with the classpath's resources: true where everyui-qt-web, everyui-monaco-qt or everyui-terminal-qt is among libraryDependencies, by default")
    val everyuiQtEmbedded = settingKey[Seq[String]]("With everyuiQtWeb, the classpath's resources embedded in the binary for the embeds' pages, as Scala Native's glob patterns over a resource's path: all of them (\"**\") by default, Monaco's and xterm.js's files among them")
    val everyuiQtMedia = settingKey[Boolean]("Link Qt Multimedia, for players and voice audio (everyui-qt-media): true where everyui-qt-media is among libraryDependencies, by default")
    @transient val everyuiQtWebLibrary = taskKey[Seq[File]]("With everyuiQtWeb, the web guests' library (libeveryui_qt_web.so) built against the machine's Qt WebEngine from everyui-qt-web's C++, in a class path directory of its own that a link embeds: none without")
    @transient val everyuiQtPdfLibrary = taskKey[Seq[File]]("With everyuiQtMedia, the PDFs' library (libeveryui_qt_pdf.so) built against the machine's Qt PDF from everyui-qt-media's C++, in a class path directory of its own that a link embeds: none without")
    @transient val everyuiQtShaders = taskKey[Seq[File]]("everyui-qt's quick renderer's shaders baked by Qt's qsb and packed by its rcc into a C++ file of Qt resources, in a class path directory a link compiles (QtShaders): none where the class path carries none")
    @transient val everyuiQtGcProbe = taskKey[Seq[File]]("everyui-qt's look at the collector (what its last collection left in use, DebugHeap.afterGc) as a native library of its own, compiled against the headers and with the defines of the nativelib the app links, in a class path directory a link reads (QtGcProbe): none where the class path has no everyui-qt")
    val everyuiQtPkgConfig = settingKey[Seq[String]]("How pkg-config is run for Qt's and libcurl's flags and the check before a link: Seq(\"pkg-config\") by default; where nativeConfig's clang++ is not the machine's own (a container's), the same container's, e.g. Seq(\"docker\", \"exec\", \"build\", \"pkg-config\")")
    @transient val everyuiQtCheck = taskKey[Unit]("Check that pkg-config finds Qt 6 (Widgets and Svg, Multimedia with everyuiQtMedia, WebEngine with everyuiQtWeb) and libcurl, naming each it does not: run before every link")
    val everyuiQtHeapCap = settingKey[String]("The most the collector's heap may grow to, as GC_MAXIMUM_HEAP_SIZE says it (\"1g\", \"768m\"): the binary puts it in its environment as it starts unless that has GC_MAXIMUM_HEAP_SIZE already, so a launcher's or a person's own wins; \"512m\" by default, \"\" to leave it to the collector (the machine's memory)")
    val everyuiQtGcThreads = settingKey[Int]("How many threads Commix marks and sweeps with, as GC_NPROCS says it, put in the binary's environment as it starts unless that has GC_NPROCS already (at most the processors less one): 4 by default, 0 to leave it to the collector (the processors less one, at most 8)")
    // a bundle: the app with the Qt it carries (QtBundle), on either edition
    val everyuiQtBundled = settingKey[Boolean]("Build the binary against the Qt it carries (the Qt Project's official binaries of everyuiQtVersion, fetched once into everyuiQtCache), not the system's, for everyuiQtBundle: false by default. Its run path is then $ORIGIN/../lib, the bundle's")
    val everyuiQtVersion = settingKey[String]("The Qt release a bundle carries: the current one when this EveryUI was released (QtSdk.version), by default")
    val everyuiQtCache = settingKey[File]("Where Qt's binaries, fcitx5-qt and the licence texts are fetched to and built, once a version: $EVERYUI_QT_CACHE, else ~/.cache/everyui/qt, by default")
    val everyuiQtFcitx5 = settingKey[Boolean]("Carry fcitx5's Qt 6 input context in a bundle, built from fcitx5-qt's sources against the bundled Qt (Fcitx5Qt): true by default")
    val everyuiQtBundleName = settingKey[String]("A bundle's directory and launcher: the project's name, by default")
    val everyuiQtBundleContact = settingKey[String]("Where the app's publisher takes a request for the sources of what a bundle carries under the LGPL and GPL (SOURCE.md's written offer): the project's homepage, else its organization's, else its organization's name, by default")
    @transient val everyuiQtSdk = taskKey[Option[File]]("With everyuiQtBundled, the bundled Qt's prefix, fetched and unpacked into everyuiQtCache unless it is there: None without")
    @transient val everyuiQtBundle = taskKey[File]("The app laid out with the Qt it carries (QtBundle) in target/everyui-qt-bundle/<everyuiQtBundleName>, and a .tar.gz of it beside: on Scala Native with everyuiQtBundled; on the JVM with the Qt layer built against that Qt in a container")
    @transient val everyuiQtQsb = taskKey[Option[File]]("Qt Shader Tools' shader compiler (qsb) of the Qt the app builds against, for shaders compiled as it builds: the bundled Qt's (bin/qsb) with everyuiQtBundled, else the system's (pkg-config's Qt6Core bindir), None where that Qt has no Shader Tools")
    @transient val everyuiQtLatest = taskKey[String]("The newest Qt release on download.qt.io, logged beside the one a bundle carries (everyuiQtVersion), for moving to it")
  }
  import autoImport.*

  /** `c` with the Qt layer's C++ options and Qt's and libcurl's flags (Qt Multimedia's with `media`), and with `web` the
    * classpath's resources `embedded` matches in the binary (everyui-qt-web's guests' files, and their library's, which
    * is always), with `media` the PDFs' library (everyui-qt-pdf/libeveryui_qt_pdf.so), and with either the Qt layer's
    * functions exported for those libraries. Never WebEngine's or Qt PDF's flags: their libraries link them. With
    * `bundled`, a bundled Qt's prefix (QtSdk), Qt's flags are that Qt's (`qtPkgConfig`) and the binary finds its
    * libraries in the bundle's lib/ (a DT_RPATH, which the libraries opened from memory are found by too). */
  def config(c: NativeConfig, web: Boolean, media: Boolean, embedded: Seq[String] = Seq("**"),
             pkgConfig: Seq[String] = QtPackages.pkgConfig, bundled: Option[File] = None): NativeConfig = {
    val qtPkgConfig = bundled.map(QtSdk.pkgConfig).getOrElse(pkgConfig)
    val patterns = (if (web) embedded :+ "everyui-qt-web/**" else Nil) ++ (if (media) Seq(QtPdfLibrary.library) else Nil)
    val withResources =
      if (patterns.nonEmpty) c.withEmbedResources(true).withResourceIncludePatterns(patterns.distinct) else c
    withResources.withCompileOptions(c.compileOptions ++
        QtPackages.flags("--cflags", web = false, media, pkgConfig, qtPkgConfig))
      .withCppOptions(c.cppOptions ++ QtPackages.cppOptions ++ QtPackages.exitCppOptions)
      .withLinkingOptions(c.linkingOptions ++ bundled.fold(QtPackages.flags("--libs", web = false, media, pkgConfig))(
          sdk => QtBundle.byPath(sdk, QtPackages.flags("--libs", web = false, media, pkgConfig, qtPkgConfig))) ++
        QtPackages.linkOptions ++ QtPackages.exitLinkOptions ++
        (if (web || media) QtModuleLibrary.exportOptions else Nil) ++ bundled.toSeq.flatMap(QtBundle.runPath))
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

  /** everyuiQtPdfLibrary as class path entries. */
  private val pdfLibrary = Def.task {
    val conv = fileConverter.value
    Def.uncached(everyuiQtPdfLibrary.value.map(d => Attributed.blank(conv.toVirtualFile(d.toPath): xsbti.HashedVirtualFileRef)))
  }

  /** everyuiQtShaders as class path entries. */
  private val shaders = Def.task {
    val conv = fileConverter.value
    Def.uncached(everyuiQtShaders.value.map(d => Attributed.blank(conv.toVirtualFile(d.toPath): xsbti.HashedVirtualFileRef)))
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
    everyuiQtBundled := false,
    everyuiQtVersion := QtSdk.version,
    everyuiQtCache := QtSdk.defaultCache,
    everyuiQtFcitx5 := true,
    everyuiQtBundleName := name.value,
    everyuiQtBundleContact := homepage.value.map(_.toString).orElse(organizationHomepage.value.map(_.toString))
      .getOrElse(organizationName.value),
    everyuiQtSdk := Def.uncached {
      if (!everyuiQtBundled.value) None
      else Some(QtSdk.fetch(everyuiQtCache.value, everyuiQtVersion.value,
        QtSdk.modules(everyuiQtWeb.value, everyuiQtMedia.value), streams.value.log.info(_)))
    },
    everyuiQtQsb := Def.uncached(QtPackages.tool("qsb",
      everyuiQtSdk.value.map(QtSdk.pkgConfig).getOrElse(everyuiQtPkgConfig.value))),
    everyuiQtLatest := Def.uncached(QtSdk.newest(everyuiQtVersion.value, streams.value.log.info(_))),
    everyuiQtBundle := Def.uncached {
      val log = streams.value.log
      val sdk = everyuiQtSdk.value.getOrElse(throw new sbt.internal.util.MessageOnlyException("everyuiQtBundle on " +
        "Scala Native links the binary against the Qt it carries: set everyuiQtBundled := true"))
      val binary = fileConverter.value.toPath((Compile / nativeLink).value).toFile
      val (cache, version) = (everyuiQtCache.value, everyuiQtVersion.value)
      val fcitx5 = if (everyuiQtFcitx5.value) Some(Fcitx5Qt.build(cache, version, sdk, log.info(_))) else None
      // (the libraries the binary carries in it: their needs are carried too)
      val carried = everyuiQtWebLibrary.value.map(_ / QtWebLibrary.library).filter(_.isFile) ++
        everyuiQtPdfLibrary.value.map(_ / QtPdfLibrary.library).filter(_.isFile)
      // the app's own native libraries in lib/, which the binary finds by its run path ($ORIGIN/../lib) where it links
      // them or opens them by that path
      val appLibraries = NativeLibs.staged(EveryUIPlugin.autoImport.everyuiNativeLibraries.value,
          target.value / "everyui-qt-bundle-app-native") match {
        case Left(problem) => throw new sbt.internal.util.MessageOnlyException(problem)
        case Right(files) => files
      }
      QtBundle.assemble(target.value / "everyui-qt-bundle" / everyuiQtBundleName.value, everyuiQtBundleName.value,
        cache, sdk, version, Some(binary), None, everyuiQtWeb.value, everyuiQtMedia.value, fcitx5, carried,
        everyuiQtBundleContact.value, log.info(_), appLibraries).dir
    },
    everyuiQtCheck := Def.uncached {
      val (web, media, pkgConfig) = (everyuiQtWeb.value, everyuiQtMedia.value, everyuiQtPkgConfig.value)
      val qt = everyuiQtSdk.value.map(QtSdk.pkgConfig).getOrElse(pkgConfig)
      val absent = QtPackages.missing(web, media, n => QtPackages.exists(n, if (n == QtPackages.curl) pkgConfig else qt))
      // the problem alone, without a stack trace under it
      if (absent.nonEmpty) throw new sbt.internal.util.MessageOnlyException(QtPackages.problem(web, media, absent))
      // and with embeds, on the system's Qt, the QML modules a guest stands on under the quick renderer (a bundle
      // carries its own), where its QML directory is found here
      if (web && everyuiQtSdk.value.isEmpty && QtShaders.within(pkgConfig)._1.isEmpty)
        QtPackages.qmlDirectory(pkgConfig).map(QtPackages.qmlMissing).filter(_.nonEmpty).foreach { m =>
          throw new sbt.internal.util.MessageOnlyException(QtPackages.qmlProblem(m))
        }
      // and the tools that bake the quick renderer's shaders, of the same Qt
      val (container, query) = QtShaders.within(qt)
      QtShaders.tools(c => QtNatives.local(container ++ c), query).left.foreach { m =>
        throw new sbt.internal.util.MessageOnlyException("The Qt backend's quick renderer bakes its shaders as it links, " +
          "with the tools of the Qt that pkg-config finds, and finds no " + m)
      }
    },
    // a link (the app's, a spec's) says a missing library by name before a compiler error would; compiling and
    // publishing need none of them
    Compile / nativeLink := Def.uncached {
      val linked = (Compile / nativeLink).dependsOn(everyuiQtCheck).value
      // and the binary needs no Qt WebEngine or Qt PDF itself: they are libraries apart, opened by name
      QtNeeded.check(fileConverter.value.toPath(linked).toFile, QtNeeded.binary, "The Qt app's binary")
      linked
    },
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
          everyuiQtSdk.value.map(QtSdk.pkgConfig).getOrElse(everyuiQtPkgConfig.value)).toSeq
      }
    },
    // the PDFs' library, as the web guests': with players (everyui-qt-media), on the class path a link embeds from
    everyuiQtPdfLibrary := Def.uncached {
      if (!everyuiQtMedia.value) Nil
      else {
        val conv = fileConverter.value
        val classpath = ((Compile / exportedProducts).value ++ (Compile / dependencyClasspath).value)
          .map(e => conv.toPath(e.data).toFile)
        val out = target.value / "everyui-qt-pdf"
        val clang = Option(nativeConfig.value.clangPP).map(_.toString).filter(_.nonEmpty).getOrElse("clang++")
        QtPdfLibrary.build(classpath, file(clang), out / "classes", out / "work", streams.value.log.info(_),
          everyuiQtSdk.value.map(QtSdk.pkgConfig).getOrElse(everyuiQtPkgConfig.value)).toSeq
      }
    },
    // the quick renderer's shaders, baked for the Qt this links against
    everyuiQtShaders := Def.uncached {
      val conv = fileConverter.value
      val classpath = ((Compile / exportedProducts).value ++ (Compile / dependencyClasspath).value)
        .map(e => conv.toPath(e.data).toFile)
      QtShaders.build(classpath, target.value / "everyui-qt-shaders",
        everyuiQtSdk.value.map(QtSdk.pkgConfig).getOrElse(everyuiQtPkgConfig.value), streams.value.log.info(_)).toSeq
    },
    // the look at the collector, compiled against the nativelib on the same class path
    everyuiQtGcProbe := Def.uncached {
      val conv = fileConverter.value
      val classpath = ((Compile / exportedProducts).value ++ (Compile / dependencyClasspath).value)
        .map(e => conv.toPath(e.data).toFile)
      QtGcProbe.build(classpath, target.value / "everyui-qt-gc").toSeq
    },
    Compile / fullClasspath := Def.uncached((Compile / fullClasspath).value ++ webLibrary.value ++ pdfLibrary.value ++
      gcProbe.value ++ shaders.value),
    Test / fullClasspath := Def.uncached((Test / fullClasspath).value ++ webLibrary.value ++ pdfLibrary.value ++
      gcProbe.value ++ shaders.value),
    // not cached: its flags are what pkg-config says of the Qt it is built against now (the system's, or the bundled
    // one, which this fetches where nothing has yet), which no input of the task's says
    nativeConfig := Def.uncached(collector(config(nativeConfig.value, everyuiQtWeb.value, everyuiQtMedia.value,
      everyuiQtEmbedded.value, everyuiQtPkgConfig.value, everyuiQtSdk.value), everyuiQtHeapCap.value,
      everyuiQtGcThreads.value))
  )
}
