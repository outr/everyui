package everyui.sbt

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile
import scala.sys.process.*

/** The web guests' library of a Scala Native app on the Qt backend with embeds (everyui-qt-web): its C++
  * (everyui_qt_web.cpp, which everyui-qt-web's jar carries out of the way of Scala Native's own compile) built against
  * the machine's Qt WebEngine as libeveryui_qt_web.so, which the app's link embeds in the binary as a resource, and the
  * program opens as its first guest is made (everyui.render.WebLibrary). So the binary links no Qt WebEngine, and a
  * window that never makes a guest maps none of it. The library calls the Qt layer's own functions in the program,
  * which its link exports (`exportOptions`). EveryUIQtPlugin builds it as a link asks for its class path. */
object QtWebLibrary {
  /** Where the C++ and the library are among the resources, and the headers it needs (everyui-qt's). */
  val source = "everyui-qt-web/everyui_qt_web.cpp"
  val library = "everyui-qt-web/libeveryui_qt_web.so"
  val headers: Seq[String] = Seq("scala-native/everyui.h", "scala-native/everyui_qt.h",
    "scala-native/everyui_qt_view.h")
  /** What the library links: Qt WebEngine's widgets (raster's guests) and its Quick (the quick renderer's), and Qt's
    * under them. */
  val packages: Seq[String] = Seq("Qt6Widgets") ++ QtPackages.web

  /** The program's link options: the Qt layer's own functions and data (namespace eui) exported for the library. */
  val exportOptions: Seq[String] = Seq("-Wl,--export-dynamic-symbol=_ZN3eui*")

  /** `path` from the first of `classpath` (directories and jars) that has it. */
  def find(classpath: Seq[File], path: String): Option[Array[Byte]] = classpath.iterator.map { entry =>
    if (entry.isDirectory) Some(new File(entry, path)).filter(_.isFile).map(f => Files.readAllBytes(f.toPath))
    else if (entry.isFile && entry.getName.endsWith(".jar")) {
      val zip = new ZipFile(entry)
      try Option(zip.getEntry(path)).map(e => zip.getInputStream(e).readAllBytes())
      finally zip.close()
    } else None
  }.collectFirst { case Some(bytes) => bytes }

  /** The library built from `classpath`'s C++ with `compiler` (clang++) and the flags `pkgConfig` gives for Qt (the
    * same machine's as the compiler's, a container's where that is), into `out` (a class path directory, the library at
    * `library` under it), the work in `work`: built again only when its sources, Qt or the options have changed. None
    * where the class path carries no web guests. Throws, with the compiler's words, where it does not build. */
  def build(classpath: Seq[File], compiler: File, out: File, work: File, log: String => Unit,
            pkgConfig: Seq[String] = QtPackages.pkgConfig): Option[File] =
    find(classpath, source).map { cpp =>
      val include = new File(work, "include")
      include.mkdirs()
      val written = headers.map { h =>
        val bytes = find(classpath, h)
          .getOrElse(sys.error("QtWebLibrary: no " + h + " on the class path (everyui-qt's)"))
        val f = new File(include, new File(h).getName)
        Files.write(f.toPath, bytes)
        bytes
      }
      val src = new File(work, "everyui_qt_web.cpp")
      Files.write(src.toPath, cpp)
      val so = new File(out, library)
      so.getParentFile.mkdirs()
      def run(command: Seq[String]): String = {
        val said = new StringBuilder
        val code = Process(command).!(ProcessLogger(l => said.append(l).append('\n'), l => said.append(l).append('\n')))
        if (code != 0)
          throw new IllegalStateException("QtWebLibrary: " + command.mkString(" ") + " failed (" + code + "):\n" + said)
        said.toString
      }
      val cflags = QtPackages.words(run(pkgConfig ++ Seq("--cflags") ++ packages))
      val libs = QtPackages.words(run(pkgConfig ++ Seq("--libs") ++ packages))
      val command = Seq(compiler.getPath) ++ QtPackages.cppOptions ++
        Seq("-O2", "-g0", "-shared", "-I" + include.getPath) ++ cflags ++ Seq(src.getPath, "-o", so.getPath) ++ libs ++
        QtPackages.linkOptions ++ Seq("-Wl,--as-needed", "-Wl,-soname,libeveryui_qt_web.so")
      val stamp = new File(work, "stamp")
      val version = run(pkgConfig ++ Seq("--modversion", QtPackages.webEngine)).trim
      val key = digest((cpp +: written :+ (command.mkString(" ") + version).getBytes("UTF-8")).flatten.toArray)
      if (!(so.isFile && stamp.isFile && new String(Files.readAllBytes(stamp.toPath), "UTF-8") == key)) {
        log("QtWebLibrary: building " + library + " against Qt WebEngine " + version)
        run(command)
        Files.write(stamp.toPath, key.getBytes("UTF-8"))
      }
      out
    }

  private def digest(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).take(16).map(b => f"${b & 0xff}%02x").mkString
}
