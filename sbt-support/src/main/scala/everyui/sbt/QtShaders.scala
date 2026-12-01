package everyui.sbt

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile
import scala.jdk.CollectionConverters.*

/** The Qt layer's quick renderer's shaders (everyui-qt's resources under `everyui-qt-quick/`: GLSL 440, a `.vert` and a
  * `.frag` each), baked as the layer is built: each by Qt Shader Tools' `qsb` into a pack for OpenGL and GLES, SPIR-V,
  * HLSL and MSL (a vertex shader with the scene graph's batchable variant too), and the packs by Qt's `rcc` into one C++
  * file of Qt resources at `:/everyui/quick/`, compiled with the layer. Both tools are those of the Qt the layer is built
  * against, found by pkg-config (Qt6Core's `bindir` and `libexecdir`: Qt 6's rcc is there, and a Qt 5 rcc on the PATH
  * writes another format), so a pack is read by that Qt and every later one. EveryUIQtPlugin bakes them on the machine
  * (or in the container its pkg-config runs in) for Scala Native; QtNatives in the shell it builds the JVM edition's
  * libraries in (the floor's container, with its Qt 6.4 tools). */
object QtShaders {
  /** Where the shaders are among the resources, and the C++ file and resource set they become. */
  val directory = "everyui-qt-quick"
  val name = "everyui_qt_shaders"
  val prefix = "/everyui/quick"

  /** The shaders on `classpath` (directories and jars), by name: none where it has no everyui-qt with them. */
  def find(classpath: Seq[File]): Seq[(String, Array[Byte])] = classpath.flatMap { entry =>
    def shader(n: String) = n.endsWith(".vert") || n.endsWith(".frag")
    if (entry.isDirectory) Option(new File(entry, directory).listFiles()).toSeq.flatten.filter(f => f.isFile && shader(f.getName))
      .map(f => f.getName -> Files.readAllBytes(f.toPath))
    else if (entry.isFile && entry.getName.endsWith(".jar")) {
      val zip = new ZipFile(entry)
      try zip.entries().asScala.filter(e => !e.isDirectory && e.getName.startsWith(directory + "/") && shader(e.getName))
        .map(e => e.getName.stripPrefix(directory + "/") -> zip.getInputStream(e).readAllBytes()).toList
      finally zip.close()
    } else Nil
  }.groupBy(_._1).map(_._2.head).toSeq.sortBy(_._1)

  /** A pkg-config command (`everyuiQtPkgConfig`, or the bundled Qt's: QtSdk.pkgConfig) as the container it runs in, if
    * any (`docker exec build pkg-config`: the words before pkg-config, where they are not `env`), and the query itself,
    * so the tools are run where pkg-config is. */
  def within(pkgConfig: Seq[String]): (Seq[String], Seq[String]) = {
    val before = pkgConfig.takeWhile(w => !w.endsWith("pkg-config"))
    if (before.headOption.contains("env") || before.size == pkgConfig.size) (Nil, pkgConfig) else (before, pkgConfig.drop(before.size))
  }

  /** `qsb` and `rcc` of the Qt that `run` (a command's words, answering its exit code and what it printed) finds by
    * pkg-config (`pkgConfig`, the command and its first words): their paths, or what is missing of them. */
  def tools(run: Seq[String] => (Int, String), pkgConfig: Seq[String]): Either[String, (String, String)] = {
    def variable(v: String): Option[String] = run(pkgConfig ++ Seq("--variable=" + v, "Qt6Core")) match {
      case (0, out) if out.trim.nonEmpty => Some(out.trim)
      case _ => None
    }
    def at(dir: Option[String], tool: String): Option[String] =
      dir.map(_ + "/" + tool).filter(p => run(Seq("test", "-x", p))._1 == 0)
    val qsb = at(variable("bindir"), "qsb")
    val rcc = at(variable("libexecdir"), "rcc").orElse(at(variable("libexecdir").map(_ + "/libexec"), "rcc"))
    (qsb, rcc) match {
      case (Some(q), Some(r)) => Right((q, r))
      case _ => Left(Seq(qsb.fold(Seq("Qt Shader Tools' qsb (qt6-shadertools; Ubuntu and Debian: qt6-shader-baker)"))(_ => Nil),
        rcc.fold(Seq("Qt 6's rcc (qt6-base; Ubuntu and Debian: qt6-base-dev-tools)"))(_ => Nil)).flatten.mkString(" and "))
    }
  }

  /** The shaders baked into `work` by `qsb` and packed by `rcc` (each command run by `run`, a file here named there by
    * `paths`): the C++ file, made again only where the shaders or the tools have changed. Throws, with the tool's
    * words, where one fails. */
  def bake(shaders: Seq[(String, Array[Byte])], work: File, run: Seq[String] => (Int, String), paths: File => String,
           qsb: String, rcc: String, log: String => Unit): File = {
    val dir = new File(work, "shaders")
    dir.mkdirs()
    val cpp = new File(work, name + ".cpp")
    val stamp = new File(work, name + ".stamp")
    val key = digest((shaders.flatMap { case (n, b) => n.getBytes("UTF-8").toSeq ++ b.toSeq } ++
      (qsb + " " + rcc + " " + version(run, qsb)).getBytes("UTF-8").toSeq).toArray)
    if (cpp.isFile && stamp.isFile && new String(Files.readAllBytes(stamp.toPath), "UTF-8") == key) return cpp
    log("QtShaders: baking " + shaders.map(_._1).mkString(", ") + " with " + qsb)
    def ran(command: Seq[String]): Unit = run(command) match {
      case (0, _) => ()
      case (code, said) => throw new IllegalStateException("QtShaders: " + command.mkString(" ") + " failed (" + code + "):\n" + said)
    }
    val packs = shaders.map { case (n, bytes) =>
      val source = new File(dir, n)
      Files.write(source.toPath, bytes)
      val pack = new File(dir, n + ".qsb")
      // the targets every Qt 6 scene graph takes (what --qt6 says from Qt 6.6, spelt out for 6.4's); a vertex shader's
      // batchable variant too (-b)
      ran(Seq(qsb, "--glsl", "100 es,120,150", "--hlsl", "50", "--msl", "12") ++ (if (n.endsWith(".vert")) Seq("-b") else Nil) ++ Seq("-o", paths(pack), paths(source)))
      pack
    }
    val qrc = new File(dir, name + ".qrc")
    Files.write(qrc.toPath, ("<RCC><qresource prefix=\"" + prefix + "\">" +
      packs.map(p => "<file>" + p.getName + "</file>").mkString + "</qresource></RCC>\n").getBytes("UTF-8"))
    ran(Seq(rcc, "--name", name, "-o", paths(cpp), paths(qrc)))
    Files.write(stamp.toPath, key.getBytes("UTF-8"))
    cpp
  }

  /** The class path directory `out` with the shaders of `classpath` baked into its `scala-native/` (Scala Native compiles
    * it with the app's C++), the tools found and run by `pkgConfig`'s command (its first words: a container's, where
    * that is where Qt is). None where the class path carries no shaders. Throws where a tool is missing or fails. */
  def build(classpath: Seq[File], out: File, pkgConfig: Seq[String], log: String => Unit): Option[File] = {
    val shaders = find(classpath)
    if (shaders.isEmpty) None
    else {
      val (container, query) = within(pkgConfig)   // (the tools run where pkg-config runs)
      val run: Seq[String] => (Int, String) = command => QtNatives.local(container ++ command)
      val (qsb, rcc) = tools(run, query).fold(m => throw new IllegalStateException(
        "QtShaders: the Qt backend's quick renderer bakes its shaders as it links, and finds no " + m), identity)
      val work = new File(out, "work")
      val cpp = bake(shaders, work, run, _.getAbsolutePath, qsb, rcc, log)
      val native = new File(out, "classes/scala-native")
      native.mkdirs()
      copy(cpp, new File(native, name + ".cpp"))
      val descriptor = ("# the quick renderer's shaders, baked (QtShaders)\nproject.organization = com.outr\n" +
        "project.name = everyui-qt-shaders\n").getBytes("UTF-8")
      write(new File(native, "scala-native.properties"), descriptor)
      Some(new File(out, "classes"))
    }
  }

  private def version(run: Seq[String] => (Int, String), qsb: String): String = run(Seq(qsb, "--version"))._2.trim

  private def copy(from: File, to: File): Unit = write(to, Files.readAllBytes(from.toPath))

  private def write(f: File, bytes: Array[Byte]): Unit =
    if (!(f.isFile && java.util.Arrays.equals(Files.readAllBytes(f.toPath), bytes))) {
      f.getParentFile.mkdirs()
      Files.write(f.toPath, bytes)
    }

  private def digest(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).take(16).map(b => f"${b & 0xff}%02x").mkString
}
