import everyui.sbt.{QtNatives, QtShaders}
import sbt.*
import sbt.internal.util.MessageOnlyException

import scala.sys.process.*

/** The Qt layer's libraries for everyui-qt-jvm-natives, built against the oldest Qt the backend supports, so that they
  * run on every later one (Qt keeps its ABI within a major version): in a podman container of Ubuntu 24.04 LTS (Qt
  * 6.4.2), an image of its own (qt/jvm/floor.Containerfile) made the first time and kept, each command run in one
  * container for the build, which is removed after it. The build's root is mounted at its own path, read only, and the
  * output and work directories writable, so a path means the same inside as out. */
object QtFloor {
  val image = "localhost/everyui-qt-floor:24.04-pdf"

  /** libeveryui_qt.so, libeveryui_qt_media.so, libeveryui_qt_pdf.so and libeveryui_qt_web.so in `out`, built with
    * objects in `work`. */
  def libraries(root: File, out: File, work: File, log: String => Unit): Seq[File] = {
    val qt = root / "qt"
    val sources = Seq(qt / "src", qt / "media" / "src", qt / "web" / "src")
      .flatMap(d => Option((d / "main" / "resources" / "scala-native").listFiles()).toSeq.flatten) ++
      Option((qt / "src" / "main" / "resources" / QtShaders.directory).listFiles()).toSeq.flatten   // (the quick renderer's)
    val wanted = QtNatives.libraries(sources, media = true, web = true)
    val include = qt / "src" / "main" / "resources" / "scala-native"
    // built already, from these sources against the image's Qt: no container (each run of the JVM's specs asks)
    if (QtNatives.upToDate(wanted, include, out, work)) {
      val had = wanted.map(l => out / ("lib" + l.name + ".so"))
      QtNatives.checkNeeded(had)
      return had
    }
    if (scala.util.Try(Process(Seq("podman", "--version")).!!).isFailure) {
      throw new MessageOnlyException("qtJvmNatives: podman is not installed. everyui-qt-jvm-natives' libraries are " +
        "built against Qt 6.4 in a podman container of Ubuntu 24.04 (qt/jvm/floor.Containerfile), so that they run on " +
        "every Qt from 6.4 on: install podman (rootless), or work on the Scala Native backend alone (sbt qt/...)")
    }
    if (Process(Seq("podman", "image", "exists", image)).! != 0) {
      log("qtJvmNatives: making the image " + image + " (Ubuntu 24.04, Qt 6.4.2, g++), once")
      val made = Process(Seq("nice", "-n", "19", "podman", "build", "-t", image, "-f",
        (root / "qt" / "jvm" / "floor.Containerfile").getPath, (root / "qt" / "jvm").getPath)).!(ProcessLogger(log, log))
      if (made != 0) throw new MessageOnlyException("qtJvmNatives: the image " + image + " was not made (podman build)")
    }
    out.mkdirs()
    work.mkdirs()
    val name = "everyui-qt-floor-" + ProcessHandle.current().pid() + "-" + System.nanoTime()
    val started = Process(Seq("podman", "run", "-d", "--rm", "--name", name, "--network=none",
      "-v", root.getPath + ":" + root.getPath + ":ro", "-v", out.getPath + ":" + out.getPath,
      "-v", work.getPath + ":" + work.getPath, image, "sleep", "infinity")).!(ProcessLogger(_ => (), log))
    if (started != 0) throw new MessageOnlyException("qtJvmNatives: the container " + name + " did not start")
    try {
      val shell: QtNatives.Shell = command => QtNatives.local(Seq("nice", "-n", "19", "podman", "exec", name) ++ command)
      QtNatives.build(wanted, include, out, work, shell, _.getPath, log)
    }
    finally Process(Seq("podman", "rm", "-f", "-t", "0", name)).!(ProcessLogger(_ => (), _ => ()))
  }

  /** That each library defines the functions of everyui.h its binding calls, and no others of the ABI's: a library
    * of another header's fails here rather than as the app starts. */
  def checkExports(root: File, libraries: Seq[File]): Unit = {
    val bindings = Map("libeveryui_qt.so" -> QtAbi.coreBinding, "libeveryui_qt_media.so" -> QtAbi.mediaBinding,
      "libeveryui_qt_pdf.so" -> QtAbi.pdfBinding, "libeveryui_qt_web.so" -> QtAbi.webBinding)
    libraries.foreach { so =>
      val wanted = QtAbi.names(root, bindings(so.getName))
      val has = QtNatives.exported(so)
      if (has != wanted) throw new MessageOnlyException("qtJvmNatives: " + so.getName + " does not match everyui.h: " +
        "missing " + (wanted -- has).toList.sorted.mkString(", ") + "; not in the header " + (has -- wanted).toList.sorted.mkString(", "))
    }
  }
}
