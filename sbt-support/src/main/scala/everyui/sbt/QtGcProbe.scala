package everyui.sbt

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
import scala.jdk.CollectionConverters.*

/** The Qt backend's look at Scala Native's collector (everyui-qt's `everyui_gc.c`, which its jar carries out of the
  * way of Scala Native's own compile): what the last collection left in use (`DebugHeap.afterGc`), which the runtime's
  * API does not say, read from the collector's own structures. It is compiled as a native library of its own, a class
  * path directory with the C, the headers of the very nativelib the app links (every header under its jar's `scala-native`) and a
  * descriptor that asks Scala Native for the collector's defines (`project.gcProject`), as the nativelib's own is: so
  * the structures it reads are laid out as the collector compiled them, whatever Scala Native the app links.
  * EveryUIQtPlugin puts it on the class path a link reads. */
object QtGcProbe {
  /** Where the C is among the resources (everyui-qt's). */
  val source = "everyui-qt-gc/everyui_gc.c"

  /** The descriptor: the collector's defines, and the nativelib's headers where it has them, as its own says. */
  val descriptor: String =
    """# everyui-qt's look at the collector, compiled with the collector's defines against its headers (QtGcProbe)
      |project.organization = com.outr
      |project.name = everyui-qt-gc
      |project.gcProject = true
      |preprocessor.defines = NDEBUG
      |compile.c.options = -std=gnu11
      |compile.include.paths = nativelib/gc, nativelib
      |""".stripMargin

  /** The class path directory `out` for `classpath`'s C and nativelib (Scala Native's), written again only where a file
    * changed (Scala Native compiles a library again when its directory does); None where the class path has either not. */
  def build(classpath: Seq[File], out: File): Option[File] = for {
    c <- QtWebLibrary.find(classpath, source)
    nativelib <- classpath.find(f => f.isFile && f.getName.startsWith("nativelib_native") && f.getName.endsWith(".jar"))
  } yield {
    val root = new File(out, "scala-native")
    val headers = new File(root, "nativelib")
    val zip = new ZipFile(nativelib)
    val wanted = try zip.entries().asScala.filter(e => !e.isDirectory && e.getName.startsWith("scala-native/") &&
      e.getName.endsWith(".h")).map(e => e.getName.stripPrefix("scala-native/") -> zip.getInputStream(e).readAllBytes()).toMap
    finally zip.close()
    // a header no longer in the nativelib is gone from here too
    if (headers.isDirectory) Files.walk(headers.toPath).iterator().asScala.toList.reverse.foreach { p =>
      val rel = headers.toPath.relativize(p).toString.replace(File.separatorChar, '/')
      if (Files.isRegularFile(p) && !wanted.contains(rel)) Files.delete(p)
    }
    wanted.foreach { case (rel, bytes) => write(new File(headers, rel), bytes) }
    write(new File(root, "everyui_gc.c"), c)
    write(new File(root, "scala-native.properties"), descriptor.getBytes("UTF-8"))
    out
  }

  private def write(f: File, bytes: Array[Byte]): Unit =
    if (!(f.isFile && java.util.Arrays.equals(Files.readAllBytes(f.toPath), bytes))) {
      f.getParentFile.mkdirs()
      Files.write(f.toPath, bytes)
    }
}
