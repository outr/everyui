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
  * with everyui-qt-jvm-web (`everyuiQtWeb`). Either way they are on the class path at /native/<os>-<arch>/, copied out
  * once as the app starts (or found where -Deveryui.qt.lib says). `run` is forked with native access enabled.
  * `everyuiQtNativeImage` makes a native image of the app with GraalVM 25.3 or later (GRAALVM_HOME). */
object EveryUIQtJvmPlugin extends AutoPlugin {
  override def requires: Plugins = EveryUIPlugin
  override def trigger: PluginTrigger = noTrigger

  object autoImport {
    val everyuiQtNatives = settingKey[String]("Where the Qt layer's libraries come from: \"prebuilt\" (everyui-qt-jvm-natives, built against Qt 6.4; the default) or \"host\" (built here against this machine's Qt, into the app's resources)")
    val everyuiQtJvmWeb = settingKey[Boolean]("Build libeveryui_qt_web.so (Qt WebEngine) with everyuiQtNatives \"host\": true where everyui-qt-jvm-web is among libraryDependencies, by default")
    val everyuiQtJvmMedia = settingKey[Boolean]("Build libeveryui_qt_media.so (Qt Multimedia) with everyuiQtNatives \"host\": true where everyui-qt-jvm-media is among libraryDependencies, by default")
    @transient val everyuiQtJvmLibraries = taskKey[Seq[File]]("The Qt layer's libraries built against this machine's Qt (everyuiQtNatives \"host\"), in the app's resources under native/<os>-<arch>/; none with \"prebuilt\"")
    @transient val everyuiQtNativeImage = taskKey[File]("A native image of the app (its Compile / mainClass) with GraalVM 25.3 or later at GRAALVM_HOME, in target/native-image, the Qt layer's libraries carried in it")
    val everyuiQtNativeImageOptions = settingKey[Seq[String]]("native-image's options beside EveryUI's own (the app's own metadata, -H: options)")
    @transient val everyuiQtJvmCheck = taskKey[Unit]("Check the JVM is 22 or later (FFM), and with everyuiQtNatives \"host\" that g++ and pkg-config's Qt packages are here, naming each that is not")
  }
  import autoImport.*
  import EveryUIPlugin.autoImport.everyuiVersion

  /** The C++ and headers the everyui-qt-jvm jars carry (scala-native/ in each), taken out into `out`. */
  def sources(classpath: Seq[File], out: File): Seq[File] = {
    IO.delete(out)
    classpath.filter(f => f.getName.startsWith("everyui-qt-jvm") && f.getName.endsWith(".jar")).flatMap { jar =>
      val cpp = new SimpleFilter(n => n.startsWith("scala-native/") && (n.endsWith(".cpp") || n.endsWith(".h")))
      IO.unzip(jar, out, cpp).toSeq
    }
  }

  override def projectSettings: Seq[Setting[?]] = Seq(
    everyuiQtNatives := "prebuilt",
    everyuiQtJvmWeb := libraryDependencies.value.exists(_.name == "everyui-qt-jvm-web"),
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
        val packages = QtPackages.qt ++ (if (everyuiQtJvmMedia.value) Seq(QtPackages.multimedia) else Nil) ++
          (if (everyuiQtJvmWeb.value) Seq(QtPackages.webEngine) else Nil)
        val absent = QtNatives.missing(packages)
        if (absent.nonEmpty) throw new MessageOnlyException("everyuiQtNatives \"host\" builds the Qt layer with g++ " +
          "against " + packages.mkString(", ") + " (pkg-config), and finds no " + absent.mkString(", ") +
          ": install g++ and their development packages (Qt 6.4 or later), or use the prebuilt libraries")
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
    run / javaOptions += "--enable-native-access=ALL-UNNAMED"
  )
}
