package everyui.sbt

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile
import scala.sys.process.*

/** A part of the Qt layer that a Scala Native app does not link but opens by name as it first needs it (the web guests'
  * library over Qt WebEngine, QtWebLibrary; the PDFs' over Qt PDF, QtPdfLibrary): its C++ (`source`, which the module's
  * jar carries out of the way of Scala Native's own compile) built against the machine's Qt as `library`, which the
  * app's link embeds in the binary as a resource and the program opens from those bytes. So the binary links none of
  * `packages`' own libraries, and a machine without them runs the rest. The library calls the Qt layer's own functions
  * in the program, which its link exports (`QtModuleLibrary.exportOptions`). `version` is the package whose version
  * keys a build. */
final case class QtModuleLibrary(name: String, source: String, library: String, packages: Seq[String], version: String) {
  /** The library's own file name, its soname. */
  def soname: String = new File(library).getName

  /** The library built from `classpath`'s C++ with `compiler` (clang++) and the flags `pkgConfig` gives for Qt (the
    * same machine's as the compiler's, a container's where that is), into `out` (a class path directory, the library at
    * `library` under it), the work in `work`: built again only when its sources, Qt or the options have changed. None
    * where the class path carries no such C++. Throws, with the compiler's words, where it does not build. */
  def build(classpath: Seq[File], compiler: File, out: File, work: File, log: String => Unit,
            pkgConfig: Seq[String] = QtPackages.pkgConfig): Option[File] =
    QtModuleLibrary.find(classpath, source).map { cpp =>
      val include = new File(work, "include")
      include.mkdirs()
      val written = QtModuleLibrary.headers.map { h =>
        val bytes = QtModuleLibrary.find(classpath, h)
          .getOrElse(sys.error(name + ": no " + h + " on the class path (everyui-qt's)"))
        val f = new File(include, new File(h).getName)
        Files.write(f.toPath, bytes)
        bytes
      }
      val src = new File(work, new File(source).getName)
      Files.write(src.toPath, cpp)
      val so = new File(out, library)
      so.getParentFile.mkdirs()
      def run(command: Seq[String]): String = {
        val said = new StringBuilder
        val code = Process(command).!(ProcessLogger(l => said.append(l).append('\n'), l => said.append(l).append('\n')))
        if (code != 0)
          throw new IllegalStateException(name + ": " + command.mkString(" ") + " failed (" + code + "):\n" + said)
        said.toString
      }
      val cflags = QtPackages.words(run(pkgConfig ++ Seq("--cflags") ++ packages))
      val libs = QtPackages.words(run(pkgConfig ++ Seq("--libs") ++ packages))
      val command = Seq(compiler.getPath) ++ QtPackages.cppOptions ++
        Seq("-O2", "-g0", "-shared", "-I" + include.getPath) ++ cflags ++ Seq(src.getPath, "-o", so.getPath) ++ libs ++
        QtPackages.linkOptions ++ Seq("-Wl,--as-needed", "-Wl,-soname," + soname)
      val stamp = new File(work, "stamp")
      val qt = run(pkgConfig ++ Seq("--modversion", version)).trim
      val key = QtModuleLibrary.digest((cpp +: written :+ (command.mkString(" ") + qt).getBytes("UTF-8")).flatten.toArray)
      if (!(so.isFile && stamp.isFile && new String(Files.readAllBytes(stamp.toPath), "UTF-8") == key)) {
        log(name + ": building " + library + " against " + version + " " + qt)
        run(command)
        Files.write(stamp.toPath, key.getBytes("UTF-8"))
      }
      out
    }
}

object QtModuleLibrary {
  /** The headers a module's C++ needs (everyui-qt's). */
  val headers: Seq[String] = Seq("scala-native/everyui.h", "scala-native/everyui_qt.h",
    "scala-native/everyui_qt_view.h")

  /** The program's link options: the Qt layer's own functions and data (namespace eui) exported for the libraries. */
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

  private def digest(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).take(16).map(b => f"${b & 0xff}%02x").mkString
}
