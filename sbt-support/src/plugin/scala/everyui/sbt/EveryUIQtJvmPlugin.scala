package everyui.sbt

import sbt.*
import sbt.Keys.*
import sbt.internal.util.MessageOnlyException

/** An EveryUI app on the Linux desktop's Qt backend on the JVM (everyui-qt-jvm): an ordinary JVM project whose Qt layer
  * is a shared library it calls through FFM (JDK 22 or later). Enabled by a project, never by itself:
  *
  * {{{
  *   lazy val linux = project.enablePlugins(EveryUIQtJvmPlugin)
  *     .settings(libraryDependencies += "com.outr" %% "everyui-qt-jvm" % everyuiVersion.value)
  * }}}
  *
  * The layer's libraries come one of two ways (`everyuiQtNatives`). "prebuilt", the default: EveryUI's own, built
  * against Qt 6.4 so they run on any Qt from 6.4 on, from everyui-qt-jvm-natives-<os>-<arch> (this machine's, which
  * the plugin adds). "host": built here against the machine's own Qt (g++ and pkg-config) from the C++ the everyui-qt-jvm
  * jars carry, into the app's own resources, in place of the prebuilt ones: libeveryui_qt.so, and
  * libeveryui_qt_media.so with everyui-qt-jvm-media among the dependencies (`everyuiQtMedia`), libeveryui_qt_web.so
  * with everyui-qt-jvm-web or an embed over it, everyui-monaco-qt-jvm or everyui-terminal-qt-jvm (`everyuiQtJvmWeb`).
  * Either way they are on the class path at /native/<os>-<arch>/, copied out once as the app starts (or found where
  * -Deveryui.qt.lib says). `run` is forked with native access enabled.
  * `everyuiQtNativeImage` makes a native image of the app with GraalVM 25.3 or later (GRAALVM_HOME).
  * `everyuiQtBundle` lays the app out with the Qt it carries (QtBundle): its jars, and the Qt layer's libraries built
  * against that Qt, the Qt Project's official binaries of `everyuiQtVersion`, in a podman container. The app's own native
  * libraries (`everyuiNativeLibraries`, NativeLibs) go into the bundle's lib/ beside the layer's, which its launcher puts
  * on java.library.path, and `run` has a copy of its own on it, where everyui.nativelib.NativeLibrary finds them. */
object EveryUIQtJvmPlugin extends AutoPlugin {
  override def requires: Plugins = EveryUIPlugin
  override def trigger: PluginTrigger = noTrigger

  object autoImport {
    val everyuiQtNatives = settingKey[String]("Where the Qt layer's libraries come from: \"prebuilt\" (everyui-qt-jvm-natives, built against Qt 6.4; the default) or \"host\" (built here against this machine's Qt, into the app's resources)")
    val everyuiQtJvmWeb = settingKey[Boolean]("Build libeveryui_qt_web.so (Qt WebEngine) with everyuiQtNatives \"host\": true where everyui-qt-jvm-web, everyui-monaco-qt-jvm or everyui-terminal-qt-jvm is among libraryDependencies, by default")
    val everyuiQtJvmMedia = settingKey[Boolean]("Build libeveryui_qt_media.so (Qt Multimedia) with everyuiQtNatives \"host\": true where everyui-qt-jvm-media is among libraryDependencies, by default")
    @transient val everyuiQtJvmLibraries = taskKey[Seq[File]]("The Qt layer's libraries built against this machine's Qt (everyuiQtNatives \"host\"), in the app's resources under native/<os>-<arch>/; none with \"prebuilt\"")
    @transient val everyuiQtNativeImage = taskKey[File]("A native image of the app (its Compile / mainClass) with GraalVM 25.3 or later at GRAALVM_HOME, in target/native-image, the Qt layer's libraries carried in it")
    val everyuiQtNativeImageOptions = settingKey[Seq[String]]("native-image's options beside EveryUI's own (the app's own metadata, -H: options)")
    @transient val everyuiQtJvmCheck = taskKey[Unit]("Check the JVM is 22 or later (FFM), and with everyuiQtNatives \"host\" that g++ and pkg-config's Qt packages are here, naming each that is not")
    @transient val everyuiQtJvmCpp = taskKey[Seq[File]]("The Qt layer's C++ and headers a bundle (everyuiQtBundle) builds its libraries from against the Qt it carries: the everyui-qt-jvm jars', by default")
    val everyuiQtBundleJavaOptions = settingKey[Seq[String]]("The JVM options a bundle's launcher runs the app with, beside native access and the Qt layer's place: none by default")
  }
  import autoImport.*
  import EveryUIPlugin.autoImport.{everyuiNativeLibraries, everyuiVersion}

  /** The C++ and headers the everyui-qt-jvm jars carry (scala-native/ in each), and the quick renderer's shaders
    * (everyui-qt-quick/), taken out into `out`. */
  def sources(classpath: Seq[File], out: File): Seq[File] = {
    IO.delete(out)
    classpath.filter(f => f.getName.startsWith("everyui-qt-jvm") && f.getName.endsWith(".jar")).flatMap { jar =>
      val cpp = new SimpleFilter(n => (n.startsWith("scala-native/") && (n.endsWith(".cpp") || n.endsWith(".h"))) ||
        n.startsWith(QtShaders.directory + "/"))
      IO.unzip(jar, out, cpp).toSeq
    }
  }

  /** The artifacts that bring Qt WebEngine's embeds on the JVM: everyui-qt-jvm-web, and the embeds over it. */
  val webArtifacts: Set[String] = Set("everyui-qt-jvm-web", "everyui-monaco-qt-jvm", "everyui-terminal-qt-jvm")

  override def projectSettings: Seq[Setting[?]] = Seq(
    everyuiQtNatives := "prebuilt",
    everyuiQtJvmWeb := libraryDependencies.value.exists(m => webArtifacts(m.name)),
    everyuiQtJvmMedia := libraryDependencies.value.exists(_.name == "everyui-qt-jvm-media"),
    libraryDependencies ++= (if (everyuiQtNatives.value == "prebuilt" && QtNatives.published(QtNatives.platform))
      Seq("com.outr" % ("everyui-qt-jvm-natives-" + QtNatives.platform) % everyuiVersion.value) else Nil),
    everyuiQtJvmCheck := Def.uncached {
      val version = sys.props("java.specification.version").split('.').head.toInt
      if (version < 22) throw new MessageOnlyException("everyui-qt-jvm calls its Qt layer through FFM, final from JDK " +
        "22, and this build runs on JDK " + version + ": run sbt on JDK 22 or later")
      if (everyuiQtNatives.value == "prebuilt" && !QtNatives.published(QtNatives.platform))
        throw new MessageOnlyException("everyui-qt-jvm-natives is published for " + QtNatives.published.mkString(", ") +
          ", not " + QtNatives.platform + ": build the Qt layer here with everyuiQtNatives := \"host\"")
      if (everyuiQtNatives.value == "host") {
        val packages = QtPackages.qt ++ (if (everyuiQtJvmMedia.value) QtPackages.media else Nil) ++
          (if (everyuiQtJvmWeb.value) QtPackages.web else Nil)
        val absent = QtNatives.missing(packages)
        if (absent.nonEmpty) throw new MessageOnlyException("everyuiQtNatives \"host\" builds the Qt layer with g++ " +
          "against " + packages.mkString(", ") + " (pkg-config), and finds no " + absent.mkString(", ") +
          ": install g++ and their development packages (Qt 6.4 or later), or use the prebuilt libraries")
        // and with embeds the QML modules a guest stands on under the quick renderer, of the Qt the layer is built against
        if (everyuiQtJvmWeb.value)
          QtPackages.qmlDirectory().map(QtPackages.qmlMissing).filter(_.nonEmpty).foreach { m =>
            throw new MessageOnlyException(QtPackages.qmlProblem(m))
          }
      }
    },
    everyuiQtJvmLibraries := Def.uncached {
      everyuiQtJvmCheck.value
      if (everyuiQtNatives.value != "host") Nil
      else {
        val conv = fileConverter.value
        val work = target.value / "everyui-qt-jvm"
        val cpp = sources((Compile / dependencyClasspath).value.map(e => conv.toPath(e.data).toFile), work / "cpp")
        val include = work / "cpp" / "scala-native"
        if (!(include / "everyui.h").isFile) throw new MessageOnlyException("everyuiQtNatives \"host\": no C++ in the " +
          "everyui-qt-jvm jars on the class path (scala-native/everyui_qt.cpp): add everyui-qt-jvm as a dependency")
        val log = streams.value.log
        val out = (Compile / resourceManaged).value / "native" / QtNatives.platform
        QtNatives.build(QtNatives.libraries(cpp, everyuiQtJvmMedia.value, everyuiQtJvmWeb.value), include, out,
          work / "objects", QtNatives.local, _.getAbsolutePath, log.info(_))
      }
    },
    Compile / resourceGenerators += everyuiQtJvmLibraries.taskValue,
    everyuiQtNativeImageOptions := Nil,
    everyuiQtNativeImage := Def.uncached {
      val conv = fileConverter.value
      val classpath = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toFile)
      val main = (Compile / mainClass).value.getOrElse(throw new MessageOnlyException("everyuiQtNativeImage: no " +
        "Compile / mainClass"))
      QtNativeImage.problem(QtNativeImage.graalHome).foreach(p => throw new MessageOnlyException("everyuiQtNativeImage: " + p))
      val log = streams.value.log
      QtNativeImage.build(QtNativeImage.graalHome.get, classpath, main, target.value / "native-image" / name.value,
        everyuiQtNativeImageOptions.value, log.info(_))
    },
    Compile / compile := Def.uncached((Compile / compile).dependsOn(everyuiQtJvmCheck).value),
    run / fork := true,
    run / javaOptions += "--enable-native-access=ALL-UNNAMED",
    // the app's own native libraries (everyuiNativeLibraries) for this machine, on java.library.path before what the JVM
    // has without the option, where NativeLibrary.load finds them as it does in a bundle's lib/
    run / javaOptions ++= Def.uncached {
      val dir = target.value / "everyui-native-libraries"
      NativeLibs.staged(everyuiNativeLibraries.value, dir) match {
        case Left(problem) => throw new MessageOnlyException(problem)
        case Right(Nil) => Nil
        case Right(_) => Seq("-Djava.library.path=" + (dir.getAbsolutePath +: sys.props.get("java.library.path").toSeq)
          .mkString(java.io.File.pathSeparator))
      }
    }
  ) ++ bundleSettings

  import EveryUIQtPlugin.autoImport.{everyuiQtBundle, everyuiQtBundleContact, everyuiQtBundleName, everyuiQtCache,
    everyuiQtFcitx5, everyuiQtLatest, everyuiQtQsb, everyuiQtVersion}

  /** A bundle of the app with the Qt it carries (QtBundle): its jars in app/, and the Qt layer's libraries built against
    * that Qt in QtBundleImage's container (their run path $ORIGIN) in lib/ beside Qt's, which the launcher names with
    * -Deveryui.qt.lib. everyuiQtJvmWeb and everyuiQtJvmMedia say which of them, and which of Qt's modules. A build that
    * has the C++ elsewhere than in the jars (EveryUI's own) sets everyuiQtJvmCpp and adds these alone. */
  lazy val bundleSettings: Seq[Setting[?]] = Seq(
    everyuiQtVersion := QtSdk.version,
    everyuiQtCache := QtSdk.defaultCache,
    everyuiQtFcitx5 := true,
    everyuiQtBundleName := name.value,
    everyuiQtBundleContact := homepage.value.map(_.toString).orElse(organizationHomepage.value.map(_.toString))
      .getOrElse(organizationName.value),
    everyuiQtBundleJavaOptions := Nil,
    everyuiQtLatest := Def.uncached(QtSdk.newest(everyuiQtVersion.value, streams.value.log.info(_))),
    // the bundled Qt's, which the JVM edition's bundle is built against
    everyuiQtQsb := Def.uncached(QtPackages.tool("qsb", QtSdk.pkgConfig(QtSdk.fetch(everyuiQtCache.value,
      everyuiQtVersion.value, QtSdk.modules(everyuiQtJvmWeb.value, everyuiQtJvmMedia.value), streams.value.log.info(_))))),
    everyuiQtJvmCpp := Def.uncached {
      val conv = fileConverter.value
      sources((Compile / dependencyClasspath).value.map(e => conv.toPath(e.data).toFile),
        target.value / "everyui-qt-bundle-cpp")
    },
    everyuiQtBundle := Def.uncached {
      val log = streams.value.log
      val conv = fileConverter.value
      val (cache, version, web, media) =
        (everyuiQtCache.value, everyuiQtVersion.value, everyuiQtJvmWeb.value, everyuiQtJvmMedia.value)
      val sdk = QtSdk.fetch(cache, version, QtSdk.modules(web, media), log.info(_))
      val cpp = everyuiQtJvmCpp.value
      val include = cpp.find(_.getName == "everyui.h").map(_.getParentFile).getOrElse(throw new MessageOnlyException(
        "everyuiQtBundle: no C++ of the Qt layer's (scala-native/everyui.h) in everyuiQtJvmCpp: add everyui-qt-jvm"))
      val work = target.value / "everyui-qt-bundle-natives"
      val wanted = QtNatives.libraries(cpp, media, web)
      val libraries = QtBundleImage.withContainer(work, sdk +: cpp.map(_.getParentFile).distinct, Seq(work), Map.empty,
          log.info(_)) { shell =>
        // pkg-config over the bundled Qt alone
        val overSdk: QtNatives.Shell = c =>
          if (c.headOption.contains("pkg-config")) shell(QtSdk.pkgConfig(sdk) ++ c.tail) else shell(c)
        QtNatives.build(wanted, include, work / "lib", work / "objects", overSdk, _.getAbsolutePath, log.info(_),
          QtBundle.jvmRunPath)
      }
      // the app's jars, its own classes and any directory on the class path as jars of their own
      val jarsDir = work / "jars"
      IO.delete(jarsDir)
      val jars = (Runtime / fullClasspath).value.map(e => conv.toPath(e.data).toFile)
        .filterNot(f => f.getName.startsWith("everyui-qt-jvm-natives")).zipWithIndex.map { case (f, i) =>
          if (f.isDirectory) {
            val jar = jarsDir / (i.toString + "-" + f.getName + ".jar")
            IO.zip(Path.allSubpaths(f), jar, None)
            jar
          } else f
        }
      val unique = jars.groupBy(_.getName).values.flatMap(same => if (same.size == 1) same else same.zipWithIndex.map {
        case (f, 0) => f
        case (f, i) =>
          val renamed = jarsDir / (i.toString + "-" + f.getName)
          IO.copyFile(f, renamed)
          renamed
      }).toSeq
      val main = (Compile / mainClass).value.getOrElse(throw new MessageOnlyException("everyuiQtBundle: no " +
        "Compile / mainClass"))
      // the app's own native libraries for this machine, beside the Qt layer's in lib/
      val appLibraries = NativeLibs.staged(everyuiNativeLibraries.value, work / "app-native") match {
        case Left(problem) => throw new MessageOnlyException(problem)
        case Right(files) => files
      }
      val fcitx5 = if (everyuiQtFcitx5.value) Some(Fcitx5Qt.build(cache, version, sdk, log.info(_))) else None
      QtBundle.assemble(target.value / "everyui-qt-bundle" / everyuiQtBundleName.value, everyuiQtBundleName.value,
        cache, sdk, version, None, Some(QtBundleJvm(unique, libraries, main, everyuiQtBundleJavaOptions.value)), web,
        media, fcitx5, Nil, everyuiQtBundleContact.value, log.info(_), appLibraries).dir
    }
  )
}
