package everyui.sbt

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import scala.collection.mutable
import scala.sys.process.*

/** An EveryUI app on the Qt backend laid out with the Qt it runs on (QtSdk's, the Qt Project's official binaries,
  * unmodified), for a desktop without Qt or with another:
  *
  * {{{
  *   <name>            the launcher: QT_QPA_PLATFORMTHEME=xdgdesktopportal unless the person set their own, then the
  *                     program (bin/<name>), or on the JVM java with the app's jars and the Qt layer's libraries
  *   bin/<name>        the program (Scala Native), its run path $ORIGIN/../lib; bin/qt.conf (Prefix = ..)
  *   app/              the JVM edition's jars
  *   lib/              Qt's libraries the app needs, as Qt ships them (each under its soname), and on the JVM the Qt
  *                     layer's (libeveryui_qt*.so, run path $ORIGIN); found only by following what needs what;
  *                     and the app's own native libraries (everyuiNativeLibraries, NativeLibs), on the JVM's
  *                     java.library.path, what they need of Qt carried too
  *   plugins/          platforms (wayland, xcb, offscreen) and Wayland's and xcb's own, image formats, the SVG icon
  *                     engine, the input contexts (IBus, compose, and fcitx5's, Fcitx5Qt), the portal's theme, the network
  *                     information backends (`Platform.online`), and with players Qt Multimedia's FFmpeg
  *   libexec/          with embeds QtWebEngineProcess (and its qt.conf), resources/ and translations/qtwebengine_locales/
  *   qml/              with embeds the QML modules of a guest under the quick renderer: QtWebEngine, QtQuick's and QtQml's,
  *                     Qt Quick Controls' (QtPackages.webQml)
  *   LICENSES/, SOURCE.md   QtLicences
  * }}}
  *
  * Qt is linked dynamically and found by relative paths, so a person can put another build of any library in its place
  * (the LGPL's terms). Qt finds its plugins and Qt WebEngine's files from its prefix, the directory over lib/ (its
  * libraries are relocatable, and qt.conf says the same for a program of the bundle's). The licence gate
  * (QtLicenceGate) runs on what is taken before anything else is written. */
object QtBundle {
  /** The plugins every bundle carries: a directory of Qt's plugins/ and the files of it (all where None). */
  val plugins: Seq[(String, Option[Set[String]])] = Seq(
    "platforms" -> Some(Set("libqwayland.so", "libqxcb.so", "libqoffscreen.so")),
    "wayland-shell-integration" -> None,
    "wayland-decoration-client" -> None,
    "wayland-graphics-integration-client" -> None,
    "xcbglintegrations" -> None,
    "imageformats" -> None,
    "iconengines" -> None,
    "platforminputcontexts" -> None,
    "platformthemes" -> Some(Set("libqxdgdesktopportal.so")),
    // what `Platform.online` follows (QNetworkInformation's backends: NetworkManager's, GLib's GNetworkMonitor, ConnMan's)
    "networkinformation" -> None)
  /** With players: Qt Multimedia's backend, over its FFmpeg. */
  val mediaPlugins: Seq[(String, Option[Set[String]])] = Seq("multimedia" -> Some(Set("libffmpegmediaplugin.so")))

  /** What a bundle came to: where it is, its archive (`<name>.tar.gz` beside it), their sizes in bytes, and the
    * system's libraries it needs (each of what it carries needs them, and they are not Qt's). */
  final case class Made(dir: File, archive: File, unpacked: Long, compressed: Long, system: Seq[String], taken: Seq[String])

  /** The bundle of `name` in `out` (made anew), on Qt `version` at `prefix`, with `program` (Scala Native's binary) or
    * `jvm`; `web` and `media` for Qt WebEngine and Qt Multimedia; `fcitx5` the input context built against this Qt;
    * `roots` more files whose needs are carried (the web guests' library, which the binary carries in it). `appLibraries`
    * the app's own native libraries, named as the JVM finds them (NativeLibs.stage), copied into lib/ and their needs
    * of Qt carried; on the JVM the launcher puts lib/ on java.library.path for them. */
  def assemble(out: File, name: String, cache: File, prefix: File, version: String, program: Option[File],
               jvm: Option[QtBundleJvm], web: Boolean, media: Boolean, fcitx5: Option[File], roots: Seq[File],
               contact: String, log: String => Unit, appLibraries: Seq[File] = Nil): Made = {
    QtFiles.delete(out)
    out.mkdirs()
    val lib = new File(out, "lib")
    lib.mkdirs()
    // what is taken from Qt, by its place in the prefix (as the licence gate and LICENSES/INDEX.txt name it)
    val taken = mutable.LinkedHashSet.empty[String]
    def take(relative: String, to: File): File = {
      val from = new File(prefix, relative).getCanonicalFile
      to.getParentFile.mkdirs()
      Files.copy(from.toPath, to.toPath)
      taken += prefix.getCanonicalFile.toPath.relativize(from.toPath).toString
      to
    }
    // the plugins
    val pluginFiles = (plugins ++ (if (media) mediaPlugins else Nil)).flatMap { case (dir, files) =>
      Option(new File(prefix, "plugins/" + dir).listFiles()).toSeq.flatten
        .filter(f => f.getName.endsWith(".so") && files.forall(_(f.getName))).sortBy(_.getName)
        .map(f => take("plugins/" + dir + "/" + f.getName, new File(out, "plugins/" + dir + "/" + f.getName)))
    }
    val ime = fcitx5.toSeq.map { f =>
      val to = new File(out, "plugins/platforminputcontexts/" + f.getName)
      Files.copy(f.toPath, to.toPath)
      to
    }
    // Qt WebEngine's process and data
    val webFiles = if (!web) Nil else {
      val process = take("libexec/QtWebEngineProcess", new File(out, "libexec/QtWebEngineProcess"))
      qtConf(new File(out, "libexec"))
      def tree(dir: String): Unit = Option(new File(prefix, dir).listFiles()).toSeq.flatten.sortBy(_.getName).foreach { f =>
        if (f.isDirectory) tree(dir + "/" + f.getName) else take(dir + "/" + f.getName, new File(out, dir + "/" + f.getName))
      }
      tree("resources")
      tree("translations/qtwebengine_locales")
      // the QML modules a guest is made of under the quick renderer (its WebEngineView, and its delegates' Qt Quick
      // Controls: a page's tooltips, dialogs and pickers, QtPackages.webQml), and what they stand on: their plugins
      // followed for the libraries they need. Each module's own files, and its directories that are no module of their
      // own (a style's pictures, its QML files); a module in it is taken only where it is named. Not Qt Design Studio's
      // descriptions of a module's types (`designer/`, never loaded as an app runs), nor a module's QML for a style the
      // bundle has not (Dialogs' `+Material`, `+Universal`, `+Imagine`: a file selector chooses them only under it)
      val styles = QtPackages.webQml.filter(_.startsWith("QtQuick/Controls/")).map(_.split('/').last).toSet
      def module(dir: String): Seq[File] = Option(new File(prefix, dir).listFiles()).toSeq.flatten.sortBy(_.getName)
        .flatMap { f =>
          if (f.isFile) Seq(take(dir + "/" + f.getName, new File(out, dir + "/" + f.getName)))
          else if (new File(f, "qmldir").isFile || f.getName == "designer") Nil
          else if (f.getName.startsWith("+") && !styles.contains(f.getName.drop(1))) Nil
          else module(dir + "/" + f.getName)
        }
      val modules = QtPackages.webQml.flatMap(m => module("qml/" + m))
      process +: modules.filter(_.getName.endsWith(".so"))
    }
    // the program, or the JVM's jars and libraries
    val programs = program.toSeq.map { p =>
      val to = new File(out, "bin/" + name)
      to.getParentFile.mkdirs()
      Files.copy(p.toPath, to.toPath)
      qtConf(to.getParentFile)
      to
    } ++ jvm.toSeq.flatMap { j =>
      val app = new File(out, "app")
      app.mkdirs()
      j.jars.foreach(f => Files.copy(f.toPath, new File(app, f.getName).toPath))
      j.libraries.map(f => Files.copy(f.toPath, new File(lib, f.getName).toPath).toFile)
    } ++ appLibraries.map { f =>
      // the app's own beside the Qt layer's: a name of theirs, or of Qt's, is not taken twice
      val to = new File(lib, f.getName)
      if (to.exists()) throw new IllegalStateException("QtBundle: the app's native library " + f.getName + " has the " +
        "name of one the bundle carries already")
      Files.copy(f.toPath, to.toPath).toFile
    }
    // Qt's libraries, following what needs what from each of them
    val (needed, system) = libraries(prefix, programs ++ pluginFiles ++ ime ++ webFiles ++ roots, n => new File(lib, n).isFile)
    needed.foreach(n => take("lib/" + n, new File(lib, n)))
    val problems = QtLicenceGate.problems(prefix, taken.toSeq)
    if (problems.nonEmpty) throw new IllegalStateException("The Qt bundle's licence gate failed:\n  " +
      problems.mkString("\n  "))
    // the launcher
    val launcher = new File(out, name)
    Files.write(launcher.toPath, script(name, version, program.isDefined, jvm, appLibraries.nonEmpty).getBytes("UTF-8"))
    // everything executable that should be
    (launcher +: (programs.filter(_.getParentFile.getName == "bin") ++ webFiles))
      .foreach(f => Files.setPosixFilePermissions(f.toPath, PosixFilePermissions.fromString("rwxr-xr-x")))
    QtLicences.write(out, cache, prefix, version, taken.toSeq, fcitx5.nonEmpty, name, contact, log)
    val unpacked = QtFiles.size(out)
    val archive = new File(out.getParentFile, out.getName + ".tar.gz")
    archive.delete()
    val packed = Process(Seq("tar", "-C", out.getParentFile.getAbsolutePath, "-czf", archive.getAbsolutePath, out.getName))
      .!(ProcessLogger(log, log))
    if (packed != 0) throw new IllegalStateException("QtBundle: tar failed for " + archive)
    log("QtBundle: " + out + " (Qt " + version + "): " + mb(unpacked) + " unpacked, " + mb(archive.length()) +
      " as " + archive.getName)
    log("QtBundle: what it needs of the system: " + system.mkString(" "))
    Made(out, archive, unpacked, archive.length(), system.toSeq, taken.toSeq)
  }

  /** What `roots` need of Qt's libraries at `prefix`, following what needs what from each of them: those libraries by
    * their names (sonames, in the order found), and the system's they need beside (not Qt's, nor `ours`). */
  def libraries(prefix: File, roots: Seq[File], ours: String => Boolean = _ => false): (Seq[String], Seq[String]) = {
    val qtLib = new File(prefix, "lib")
    val found = mutable.LinkedHashSet.empty[String]
    val system = mutable.TreeSet.empty[String]
    val queue = mutable.Queue.empty[File] ++ roots
    val seen = mutable.HashSet.empty[String]
    while (queue.nonEmpty) {
      Elf.dynamic(queue.dequeue()).toSeq.flatMap(_.needed).foreach { n =>
        if (!seen(n)) {
          seen += n
          if (ours(n)) ()
          else if (new File(qtLib, n).exists()) {
            found += n
            queue += new File(qtLib, n)
          }
          else system += n
        }
      }
    }
    (found.toSeq, system.toSeq)
  }

  /** A library of Qt's at `prefix` by its name there (lib/libQt6Core.so.6) as the file it is (lib/libQt6Core.so.6.12.1),
    * the place Qt's SPDX documents know it by. */
  def real(prefix: File, relative: String): String =
    prefix.getCanonicalFile.toPath.relativize(new File(prefix, relative).getCanonicalFile.toPath).toString

  /** A Scala Native binary's link options against the bundled Qt at `prefix`: it finds Qt in the bundle's lib/, beside
    * its bin/. A DT_RPATH (not RUNPATH): the web guests' library, which the binary opens from memory, finds Qt WebEngine
    * by it too. Qt's own libraries are found at the link by theirs ($ORIGIN), or by rpath-link. */
  def runPath(prefix: File): Seq[String] = Seq("-Wl,--disable-new-dtags", "-Wl,-rpath,$ORIGIN/../lib",
    "-Wl,-rpath-link," + new File(prefix, "lib").getAbsolutePath)

  /** pkg-config's --libs for the bundled Qt at `prefix` with each of its libraries named by its file (-lQt6Core as
    * <prefix>/lib/libQt6Core.so), so a -L of the system's put before them (Scala Native's own, /usr/lib) never links
    * the system's Qt in their place. */
  def byPath(prefix: File, libs: Seq[String]): Seq[String] = {
    val lib = new File(prefix, "lib")
    libs.flatMap {
      case l if l.startsWith("-l") && new File(lib, "lib" + l.drop(2) + ".so").exists() =>
        Seq(new File(lib, "lib" + l.drop(2) + ".so").getAbsolutePath)
      case l if l == "-L" + lib.getAbsolutePath => Nil
      case l => Seq(l)
    }
  }

  /** The JVM edition's libraries' link options in a bundle: each finds Qt's beside it. */
  val jvmRunPath: Seq[String] = Seq("-Wl,-rpath,$ORIGIN")

  def mb(bytes: Long): String = f"${bytes / 1048576.0}%.1f MB"

  /** qt.conf in `dir`, beside a program of the bundle's: Qt's prefix is the directory over it. */
  def qtConf(dir: File): Unit = {
    dir.mkdirs()
    Files.write(new File(dir, "qt.conf").toPath, "[Paths]\nPrefix = ..\n".getBytes("UTF-8"))
  }

  /** The JVM's java.library.path in a launcher with the app's own libraries: the bundle's lib/ first, then what the
    * JVM has without the option (LD_LIBRARY_PATH's, then HotSpot's own on Linux), so a library of the system's the
    * app loads by name is found as before. */
  val libraryPath: String = "$here/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}:/usr/java/packages/lib:/usr/lib64:/lib64:/lib:/usr/lib"

  /** The launcher; with `appLibraries`, on the JVM, the bundle's lib/ on java.library.path, where NativeLibrary.load
    * finds the app's own native libraries (a native program finds them by its run path, $ORIGIN/../lib). */
  def script(name: String, version: String, native: Boolean, jvm: Option[QtBundleJvm], appLibraries: Boolean = false): String = {
    def quote(s: String) = "'" + s.replace("'", "'\\''") + "'"
    val run = if (native) "exec \"$here/bin/" + name + "\" \"$@\"\n" else {
      val j = jvm.get
      "if [ -x \"$here/jre/bin/java\" ]; then java=\"$here/jre/bin/java\"\n" +
        "elif [ -n \"$JAVA_HOME\" ]; then java=\"$JAVA_HOME/bin/java\"\n" +
        "else java=java; fi\n" +
        "exec \"$java\" --enable-native-access=ALL-UNNAMED \"-Deveryui.qt.lib=$here/lib\" " +
        (if (appLibraries) "\"-Djava.library.path=" + libraryPath + "\" " else "") +
        j.javaOptions.map(quote).map(_ + " ").mkString + "-cp \"$here/app/*\" " + quote(j.mainClass) + " \"$@\"\n"
    }
    "#!/bin/sh\n" +
      "# " + name + " on the Qt " + version + " it carries (SOURCE.md, LICENSES/)\n" +
      "here=$(dirname \"$(readlink -f \"$0\")\")\n" +
      "# the desktop's portal for the theme, the colour scheme and the like, unless the person chose their own\n" +
      ": \"${QT_QPA_PLATFORMTHEME:=xdgdesktopportal}\"\n" +
      "export QT_QPA_PLATFORMTHEME\n" + run
  }
}
