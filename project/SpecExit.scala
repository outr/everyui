import sbt.*
import sbt.Keys.*

import scala.scalanative.sbtplugin.ScalaNativePlugin.autoImport.nativeLink
import scala.scalanative.testinterface.adapter.TestAdapter

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, StandardCopyOption}
import java.util.concurrent.TimeUnit

/** How a spec process itself ended, after its specs: a run whose every spec passed fails where the process that ran
  * them then died by a signal or with any status but 0. Neither sbt 2's forked tests (ForkTests: the worker's exit is
  * heard only before its result) nor Scala Native's test adapter (TestAdapter: its process ends after the run, once the
  * adapter is closed, unheard) looks at it, so a SIGSEGV as the Qt specs' process ended ("Unhandled signal 11", or a
  * JVM's hs_err) hid behind "All tests passed" and `[success]`.
  *
  * The process is started through a launcher of the build's own (`launcher`: a script that runs the program as its
  * child, passes a TERM, INT or HUP on to it, and writes its status down as it ends), and the run waits for each
  * process it started to end once its specs are done (`ended`): Scala Native's test binary (`nativeSpecs`, qt/test,
  * qt/testFull, qt/testOnly; QtScaled's runs), and the `java` of a forked JVM's specs (`forkedSpecs`: a Java home of
  * the build's own beside the real one, in `Test / forkOptions`). */
object SpecExit {
  /** How long a spec process may take to end after its specs, before it counts as hung. */
  val endSeconds = 120L

  /** A launcher's `script` and the directory it writes in. */
  final case class Watch(dir: File, script: File)

  /** A launcher of `program` in `dir` (made afresh: what an earlier run wrote is forgotten), which writes the status of
    * each process it starts in `dir` (`started.<n>`, then `ended.<n>`). */
  def launcher(program: File, dir: File, name: String): Watch = {
    IO.delete(dir)
    IO.createDirectory(dir)
    val script = dir / name
    val quoted = "'" + program.getAbsolutePath.replace("'", "'\\''") + "'"
    val at = "'" + dir.getAbsolutePath.replace("'", "'\\''") + "'"
    // (its stdin given to the child explicitly: an asynchronous list's is /dev/null otherwise)
    IO.write(script,
      s"""#!/bin/sh
         |# Written by the build (project/SpecExit.scala): runs a spec process and writes down how it ended.
         |$quoted "$$@" 0<&0 &
         |child=$$!
         |trap 'kill -TERM $$child 2>/dev/null' TERM INT HUP
         |echo "$$child" > $at/started.$$$$
         |wait $$child
         |code=$$?
         |while kill -0 $$child 2>/dev/null; do wait $$child; code=$$?; done
         |echo "$$code" > $at/ended.$$$$.part && mv $at/ended.$$$$.part $at/ended.$$$$
         |exit $$code
         |""".stripMargin, StandardCharsets.UTF_8)
    script.setExecutable(true)
    Watch(dir, script)
  }

  /** What went wrong as the processes `watch` started ended, waited for (up to `endSeconds` each): a line for each
    * that died by a signal, ended with a status but 0, or had not ended (which is stopped). */
  def ended(watch: Watch, what: String): Seq[String] = {
    val started = Option(watch.dir.listFiles()).toList.flatten.map(_.getName).filter(_.startsWith("started."))
      .map(_.stripPrefix("started.")).sorted
    started.flatMap { n =>
      val child = read(watch.dir / ("started." + n)).flatMap(_.toLongOption)
      val status = watch.dir / ("ended." + n)
      val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(endSeconds)
      while (!status.exists && System.nanoTime() < until) Thread.sleep(50L)
      val pid = child.fold("")(" " + _)
      read(status).flatMap(_.toIntOption) match {
        case Some(0) => None
        case Some(code) if code > 128 =>
          Some(s"$what (process$pid) died by signal ${code - 128} (${signalName(code - 128)}) after its specs")
        case Some(code) =>
          Some(s"$what (process$pid) ended with status $code after its specs" + (if (code == 6 || code == 11)
            " (Scala Native's handler ends a process with the number of the signal it could not handle: " +
              signalName(code) + ")"
          else ""))
        case None =>
          child.flatMap(p => Option(ProcessHandle.of(p).orElse(null))).foreach { h =>
            h.descendants().forEach(d => { d.destroyForcibly(); () })
            h.destroyForcibly()
          }
          Some(s"$what (process$pid) had not ended ${endSeconds}s after its specs (stopped)")
      }
    }
  }

  private def signalName(n: Int): String = n match {
    case 4 => "SIGILL"
    case 6 => "SIGABRT"
    case 7 => "SIGBUS"
    case 8 => "SIGFPE"
    case 9 => "SIGKILL"
    case 11 => "SIGSEGV"
    case 15 => "SIGTERM"
    case _ => "signal " + n
  }

  private def read(f: File): Option[String] =
    if (!f.exists) None else Some(new String(Files.readAllBytes(f.toPath), StandardCharsets.UTF_8).trim)

  /** The failures `ended` found, failing the task that asks. */
  def require(failures: Seq[String]): Unit =
    if (failures.nonEmpty) throw new sbt.internal.util.MessageOnlyException(failures.mkString("\n"))

  // --- Scala Native's specs ---------------------------------------------------------------------------------------

  /** An adapter of a run's, the launcher its binary runs through, and its runs not yet done. */
  private final case class Loaded(adapter: TestAdapter, watch: Watch, runs: SpecDoneFramework.Runs)

  // each project's adapters (sbt may load the frameworks more than once in a command), until the run's cleanup closes
  // them
  private val loaded = scala.collection.concurrent.TrieMap.empty[String, List[Loaded]]

  /** Scala Native's test frameworks, as the plugin loads them (its `loadedTestFrameworks`), with the test binary run
    * through a launcher, and the run's cleanup closing the adapters and failing the run where a process they started
    * ended badly. */
  def nativeSpecs: Seq[Setting[?]] = Seq(
    Test / loadedTestFrameworks := Def.uncached {
      val conv = fileConverter.value
      val log = streams.value.log
      val frameworks = (Test / testFrameworks).value
      val binary = conv.toPath((Test / nativeLink).value).toFile
      val key = ((Test / target).value / "spec-exit").getAbsolutePath
      val adapter = loaded.synchronized {
        val before = loaded.getOrElse(key, Nil)
        if (before.isEmpty) IO.delete(new File(key))
        val watch = launcher(binary, new File(key) / ("load-" + before.size), binary.getName)
        val adapter = new TestAdapter(TestAdapter.Config().withBinaryFile(watch.script)
          .withEnvVars((Test / test / envVars).value)
          .withLogger(scala.scalanative.build.Logger(log.trace(_), log.debug(_), log.info(_), log.warn(_),
            log.error(_))))
        val l = Loaded(adapter, watch, new SpecDoneFramework.Runs)
        loaded.put(key, before :+ l)
        l
      }
      frameworks.zip(adapter.adapter.loadFrameworks(frameworks.map(_.implClassNames.toList).toList))
        .collect { case (tf, Some(f)) => (tf, new SpecDoneFramework(f, adapter.runs): sbt.testing.Framework) }.toMap
    },
    Test / testOptions += {
      val key = ((Test / target).value / "spec-exit").getAbsolutePath
      Tests.Cleanup(() => SpecExit.closeNative(key))
    }
  )

  /** The run's adapters closed, and their processes waited for as they end: the run failed where one ended badly. */
  def closeNative(key: String): Unit = {
    val all = loaded.synchronized(loaded.remove(key).getOrElse(Nil))
    // (each run ended first, which lets the layer go in its process: sbt 2 ends it only after this cleanup)
    all.foreach { l =>
      try l.runs.done() finally l.adapter.close()
    }
    require(all.flatMap(l => ended(l.watch, "the Scala Native specs' process")))
  }

  /** `f` given a Scala Native test adapter config whose binary runs through a launcher in `dir`, then what went wrong
    * as its processes ended, once `f` has closed the adapter (QtScaled's runs). */
  def nativeRun[T](binary: File, dir: File)(f: File => T): (T, Seq[String]) = {
    val watch = launcher(binary, dir, binary.getName)
    val result = f(watch.script)
    (result, ended(watch, "the Scala Native specs' process"))
  }

  // --- the forked JVM's specs -------------------------------------------------------------------------------------

  /** A Java home of the build's own in `dir` for the specs' forked JVM: the real one's `release` (which sbt reads to
    * choose how it talks to the fork) and a `bin/java` that launches the real `java` through `launcher`. */
  def javaHome(real: File, dir: File): (File, Watch) = {
    val home = dir / "java-home"
    val watch = launcher(real / "bin" / "java", dir / "status", "java")
    IO.createDirectory(home / "bin")
    val java = home / "bin" / "java"
    Files.copy(watch.script.toPath, java.toPath, StandardCopyOption.REPLACE_EXISTING)
    java.setExecutable(true)
    val release = real / "release"
    if (release.exists) IO.copyFile(release, home / "release")
    (home, watch)
  }

  /** A forked JVM's specs started through a Java home of the build's own (`javaHome`, made as the run's fork options
    * are), and the run's cleanup failing it where a JVM it started ended badly. */
  def forkedSpecs: Seq[Setting[?]] = Seq(
    Test / forkOptions := Def.uncached {
      val options = (Test / forkOptions).value
      val real = options.javaHome.getOrElse(new File(sys.props("java.home")))
      val (home, _) = javaHome(real, (Test / target).value / "spec-exit")
      options.withJavaHome(Some(home))
    },
    Test / testOptions += {
      val status = ((Test / target).value / "spec-exit" / "status").getAbsolutePath
      Tests.Cleanup(() => SpecExit.closeForked(status))
    }
  )

  /** The forked JVMs whose launcher writes in `status` waited for as they end: the run failed where one ended badly. */
  def closeForked(status: String): Unit = {
    val dir = new File(status)
    require(ended(Watch(dir, dir / "java"), "the specs' forked JVM"))
  }
}
