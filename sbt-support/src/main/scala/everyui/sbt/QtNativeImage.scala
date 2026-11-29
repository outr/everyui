package everyui.sbt

import java.io.File
import java.nio.file.Files
import scala.sys.process.*

/** A native image of an app on the Qt backend on the JVM (everyui-qt-jvm), with GraalVM's native-image: the app, the
  * JDK and the Qt layer's libraries (carried as resources, copied out as it starts) in one binary, starting and
  * running in about Scala Native's memory. GraalVM 25.3 or later: before it a downcall either ran some hundreds of
  * times slower (25.0) or the build failed. What it is told of the bindings (their downcalls, the callback's upcall,
  * the modules found by name, `Down` made as it builds) comes in the everyui-qt-jvm jars' META-INF/native-image. */
object QtNativeImage {
  /** The oldest GraalVM that builds it, as its release file says its version. */
  val oldest: Seq[Int] = Seq(25, 3)

  /** GraalVM's version at `graal` (its release file's GRAALVM_VERSION), as numbers. */
  def version(graal: File): Option[Seq[Int]] = {
    val release = new File(graal, "release")
    if (!release.isFile) None
    else new String(Files.readAllBytes(release.toPath), "UTF-8").linesIterator
      .collectFirst { case l if l.startsWith("GRAALVM_VERSION=") => l.drop(16).replace("\"", "").trim }
      .map(_.split("[.+-]").toSeq.flatMap(_.toIntOption))
  }

  /** What is wrong with `graal` for building the image, if anything. */
  def problem(graal: Option[File]): Option[String] = graal match {
    case None => Some("no GraalVM: set GRAALVM_HOME to GraalVM 25.3 or later (sdkman: 25.3.4.r25-graal)")
    case Some(g) if !new File(g, "bin/native-image").isFile => Some("no bin/native-image in " + g + ": GRAALVM_HOME names no GraalVM")
    case Some(g) => version(g) match {
      case None => Some(g.getPath + " says no GRAALVM_VERSION in its release file: GraalVM 25.3 or later is needed")
      case Some(v) if (v ++ Seq.fill(2)(0)).take(2).zip(oldest).find(p => p._1 != p._2).exists(p => p._1 < p._2) =>
        Some("GraalVM " + v.mkString(".") + " at " + g + " is older than 25.3, which the Qt backend's native image " +
          "needs (25.0's downcalls are hundreds of times slower, or its build fails): set GRAALVM_HOME to 25.3 or later")
      case _ => None
    }
  }

  /** GraalVM as GRAALVM_HOME names it. */
  def graalHome: Option[File] = sys.env.get("GRAALVM_HOME").filter(_.nonEmpty).map(new File(_))

  /** The native image of `mainClass` over `classpath` at `out` (its name the file's), with `options` beside the jars'
    * own: built at the lowest priority, for any x86-64 (`-march=compatibility`), with the Serial collector. A jar of
    * java.time's own classes (scala-java-time's time-zone database, which Spice's and fabric's cross-built libraries
    * bring, and which the JVM never loads over java.base's) is left out, as native-image refuses it. */
  def build(graal: File, classpath: Seq[File], mainClass: String, out: File, options: Seq[String],
            log: String => Unit): File = {
    problem(Some(graal)).foreach(p => throw new IllegalStateException(p))
    out.getParentFile.mkdirs()
    val kept = classpath.filterNot(_.getName.startsWith("scala-java-time-tzdb"))
    val command = Seq("nice", "-n", "19", new File(graal, "bin/native-image").getPath, "-cp",
      kept.map(_.getAbsolutePath).mkString(File.pathSeparator), "-march=compatibility", "--gc=serial",
      "-o", out.getAbsolutePath) ++ options :+ mainClass
    log("native-image " + mainClass + " -> " + out)
    val code = Process(command, out.getParentFile).!(ProcessLogger(log, log))
    if (code != 0 || !out.isFile) throw new IllegalStateException("native-image failed (" + code + ")")
    out
  }
}
