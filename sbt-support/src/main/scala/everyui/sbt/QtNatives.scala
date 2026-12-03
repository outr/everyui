package everyui.sbt

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import scala.sys.process.*

/** The Qt layer's C++ (everyui_qt.cpp and the rest, as everyui-qt's jars carry them) built as shared libraries, for
  * the Qt backend on the JVM (everyui-qt-jvm), which calls them through FFM: libeveryui_qt.so (Widgets and Svg), and
  * apart from it libeveryui_qt_media.so (Qt Multimedia) and libeveryui_qt_web.so (Qt WebEngine), which need it (found
  * beside them, by their $ORIGIN), so an app without players or embeds never loads those Qt libraries.
  *
  * Built with g++ and Qt's flags from pkg-config, by a `Shell` that runs each command: here, against the machine's own
  * Qt (sbt-everyui's EveryUIQtJvmPlugin, for an app that would rather), or in a container of the oldest distribution
  * supported (EveryUI's own build, for everyui-qt-jvm-natives: Qt 6.4, whose libraries run on every later Qt 6, its ABI
  * kept within a major version). Each library is built again only when what it is built from has changed. */
object QtNatives {
  /** Runs a command (its words), answering its exit code and what it printed. */
  type Shell = Seq[String] => (Int, String)

  /** Here, on this machine. */
  val local: Shell = command => {
    val out = new StringBuilder
    val code = Process(command).!(ProcessLogger(l => out.append(l).append('\n'), l => out.append(l).append('\n')))
    (code, out.toString)
  }

  /** One library: lib`name`.so from `sources` (the .cpp files), its headers in `include`, linking `packages` and the
    * libraries of ours it `needs`, and with `shaders` (the quick renderer's GLSL) baked into it (QtShaders). */
  final case class Library(name: String, sources: Seq[File], packages: Seq[String], needs: Seq[String],
                           shaders: Seq[File] = Nil)

  /** The core's library from `sources` (the layer's .cpp files, all of them as the jars carry them, and the quick
    * renderer's shaders, its .vert and .frag files), and with `media` the players' (everyui_qt_media.cpp, over Qt
    * Multimedia) and the PDFs' (everyui_qt_pdf.cpp, over Qt PDF: a library of its own, loaded as the first PdfView needs
    * it, so a machine without Qt PDF still plays), and with `web` the web guests' (everyui_qt_web.cpp), each apart. */
  def libraries(sources: Seq[File], media: Boolean, web: Boolean): Seq[Library] = {
    val cpp = sources.filter(_.getName.endsWith(".cpp")).sortBy(_.getName)
    val shaders = sources.filter(f => f.getName.endsWith(".vert") || f.getName.endsWith(".frag")).sortBy(_.getName)
    def named(n: String) = cpp.filter(_.getName == n)
    Library("everyui_qt", cpp.filterNot(f => mediaFile(f.getName) || f.getName == WebSource), QtPackages.qt, Nil,
      shaders) +:
      ((if (media) Seq(
          Library("everyui_qt_media", named(MediaSource), QtPackages.qt :+ QtPackages.multimedia, Seq("everyui_qt")),
          Library("everyui_qt_pdf", named(PdfSource), QtPackages.qt :+ QtPackages.pdf, Seq("everyui_qt")))
        else Nil) ++
        (if (web) Seq(Library("everyui_qt_web", named(WebSource), QtPackages.qt ++ QtPackages.web, Seq("everyui_qt")))
          else Nil))
  }

  val MediaSource = "everyui_qt_media.cpp"
  val PdfSource = "everyui_qt_pdf.cpp"
  /** Whether a C++ file is everyui-qt-media's: its players' or its PDFs'. */
  def mediaFile(name: String): Boolean = name == MediaSource || name == PdfSource
  val WebSource = "everyui_qt_web.cpp"

  /** The platforms EveryUI publishes the libraries for (everyui-qt-jvm-natives-<platform>). */
  val published: Set[String] = Set("linux-x86_64")

  /** This machine's directory under /native/ in a natives jar, as everyui.qt.QtLibrary names it: linux-x86_64,
    * linux-aarch64. */
  def platform: String = {
    val os = sys.props.getOrElse("os.name", "").toLowerCase
    val arch = sys.props.getOrElse("os.arch", "") match {
      case "amd64" | "x86_64" => "x86_64"
      case "aarch64" | "arm64" => "aarch64"
      case other => other
    }
    (if (os.startsWith("linux")) "linux" else os.replace(' ', '-')) + "-" + arch
  }

  /** The C++ options every file is compiled with, beside Qt's flags. */
  val cppOptions: Seq[String] = QtPackages.cppOptions ++ Seq("-O2", "-g0")

  /** `libraries` built into `out`, their objects under `work`, `include` the headers' directory: each command run by
    * `shell` with `paths` turning a file here into its path there (a container's mount). Answers the libraries;
    * throws, with the compiler's words, where one does not build. `linkOptions` go to each library's link besides (a
    * bundle's run path, QtBundle). */
  def build(libraries: Seq[Library], include: File, out: File, work: File, shell: Shell, paths: File => String,
            log: String => Unit, linkOptions: Seq[String] = Nil): Seq[File] = {
    out.mkdirs()
    work.mkdirs()
    def run(command: Seq[String]): String = {
      val (code, said) = shell(command)
      if (code != 0) throw new IllegalStateException("QtNatives: " + command.mkString(" ") + " failed (" + code + "):\n" + said)
      said
    }
    val version = run(Seq("pkg-config", "--modversion", "Qt6Core")).trim
    Files.write(new File(work, "qt-version").toPath, version.getBytes("UTF-8"))
    val made = libraries.map { lib =>
      val so = new File(out, "lib" + lib.name + ".so")
      val stamp = new File(work, lib.name + ".stamp")
      val key = this.key(lib, include, version, linkOptions)
      if (built(lib, out, work, key)) so
      else {
        log("QtNatives: building " + so.getName + " against Qt " + version)
        val cflags = QtPackages.words(run(Seq("pkg-config", "--cflags") ++ lib.packages))
        val libs = QtPackages.words(run(Seq("pkg-config", "--libs") ++ lib.packages))
        // the quick renderer's shaders, baked by the same Qt's tools, with the rest
        val baked = if (lib.shaders.isEmpty) Nil else {
          val (qsb, rcc) = QtShaders.tools(shell, Seq("pkg-config")).fold(m => throw new IllegalStateException(
            "QtNatives: the quick renderer's shaders are baked with the Qt it builds against, which has no " + m), identity)
          Seq(QtShaders.bake(lib.shaders.map(f => f.getName -> Files.readAllBytes(f.toPath)),
            new File(work, lib.name + "-shaders"), shell, paths, qsb, rcc, log))
        }
        val objects = Parallel.map(lib.sources ++ baked) { src =>
          val o = new File(work, lib.name + "-" + src.getName.stripSuffix(".cpp") + ".o")
          run(Seq("g++") ++ cppOptions ++ Seq("-I" + paths(include)) ++ cflags ++ Seq("-c", paths(src), "-o", paths(o)))
          o
        }
        val ours = if (lib.needs.isEmpty) Nil else Seq("-L" + paths(out)) ++ lib.needs.map("-l" + _) :+ "-Wl,-rpath,$ORIGIN"
        run(Seq("g++", "-shared", "-o", paths(so)) ++ objects.map(paths) ++ ours ++ libs ++ QtPackages.linkOptions ++
          linkOptions ++ Seq("-Wl,--no-undefined", "-Wl,--as-needed", "-Wl,-soname,lib" + lib.name + ".so"))
        Files.write(stamp.toPath, key.getBytes("UTF-8"))
        so
      }
    }
    checkNeeded(made)
    made
  }

  /** That none of `libraries` needs directly what it opens by name (QtNeeded: the media library no Qt PDF, the core's
    * no Qt Multimedia, WebEngine or PDF), read from their ELF headers. Throws, naming them, where one does. */
  def checkNeeded(libraries: Seq[File]): Unit = libraries.foreach { so =>
    QtNeeded.check(so, QtNeeded.forbidden(so.getName.stripPrefix("lib").stripSuffix(".so")), "The Qt layer's library")
  }

  /** What `lib` is built from, against Qt `version`, as one digest: its sources and headers, packages and options. */
  private def key(lib: Library, include: File, version: String, linkOptions: Seq[String] = Nil): String = {
    val inputs = (lib.sources ++ lib.shaders ++ Option(include.listFiles()).toSeq.flatten.filter(_.getName.endsWith(".h")).sortBy(_.getName))
      .map(f => f.getName + ":" + digest(Files.readAllBytes(f.toPath))) ++ lib.packages ++ lib.needs ++ cppOptions ++
      linkOptions :+ version
    digest(inputs.mkString("\n").getBytes("UTF-8"))
  }

  private def built(lib: Library, out: File, work: File, key: String): Boolean = {
    val stamp = new File(work, lib.name + ".stamp")
    new File(out, "lib" + lib.name + ".so").isFile && stamp.isFile &&
      new String(Files.readAllBytes(stamp.toPath), "UTF-8") == key
  }

  /** Whether `build` would find every one of `libraries` built as they are now, against the Qt it last built with,
    * without asking the shell anything: a container need not start for libraries already made. */
  def upToDate(libraries: Seq[Library], include: File, out: File, work: File): Boolean = {
    val known = new File(work, "qt-version")
    known.isFile && {
      val version = new String(Files.readAllBytes(known.toPath), "UTF-8")
      libraries.forall(lib => built(lib, out, work, key(lib, include, version)))
    }
  }

  /** The eui_ functions `so` defines, by its dynamic symbols (binutils' nm). */
  def exported(so: File): Set[String] = {
    val (code, said) = local(Seq("nm", "-D", "--defined-only", so.getPath))
    if (code != 0) throw new IllegalStateException("QtNatives: nm " + so + " failed:\n" + said)
    said.linesIterator.map(_.trim.split("\\s+")).collect { case Array(_, "T", name) if name.startsWith("eui_") => name }.toSet
  }

  /** Whether g++ and pkg-config are here, and what pkg-config does not find of `packages`. */
  def missing(packages: Seq[String]): Seq[String] =
    (if (scala.util.Try(Process(Seq("g++", "--version")).!!).isSuccess) Nil else Seq("g++")) ++
      packages.filterNot(QtPackages.exists(_))

  private def digest(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).take(16).map(b => f"${b & 0xff}%02x").mkString
}
