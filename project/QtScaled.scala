import sbt.*
import sbt.testing.{Event, EventHandler, Logger as TestLogger, Status, Task as TestTask, TaskDef, TestSelector}

import scala.scalanative.testinterface.adapter.TestAdapter
import scala.sys.process.*

/** The Qt specs that read the window's pixels, run on a screen of 1.25, 1.75 and 2 pixels to each of the window's
  * (QT_SCALE_FACTOR), as a desktop at those scales has it (qt/scaledTest on Scala Native, qtJvm/scaledTest on the JVM):
  * a picture made at a whole pixel of the window's is between two of the screen's at 1.25 and 1.75, which a run at 1
  * never sees (`rasterTest` is raster's run of them at 1). Each spec draws with the app at its own size and 1.25, 1.75 and 2 times it as well. */
object QtScaled {
  val scales: Seq[String] = Seq("1.25", "1.75", "2")
  val specs: Seq[String] = Seq("QtLayerSpec", "QtRingSpec", "QtSpinSpec", "QtTextCentreSpec", "QtFontSizeSpec",
    "QtFontWeightSpec", "QtSelectionSpec", "QtBlockActionsSpec", "QtPaintSpec", "QtWheelSpec", "QtAreaBarSpec", "QtSvgPictureSpec",
    "QtScreenshotSpec").map("everyui.qt." + _)

  /** The quick renderer's runs at another scale (`quickTest`, DESIGN.md: "The Qt layer's two renderers"): the same
    * specs and QtQuickParitySpec, which draws each tree both ways, at 1.75, on an X display of its own (QtXvfb). Every
    * spec runs under quick at 1 in `test` and `testFull` (quick is the default renderer from 0.1.80). */
  val quickScales: Seq[String] = Seq("1.75")
  // and several windows in one runtime and popups, each drawn by it (its own Surface and View)
  // and the input and editing specs (DESIGN.md: "Input and editing on Quick"), which drive the layer's own hooks with
  // quick's window, its input glue and its editors' pictures in place; QtWindowInputSpec and QtWindowFocusSpec run both
  // renderers themselves, as programs (QtOnDisplay), in every run of the specs. (QtIdleSpec last, as in every run:
  // `idleLast`; FocusMoves asks for no timer as the focus moves.)
  val inputSpecs: Seq[String] = Seq("QtHistorySpec", "QtTextScrollSpec", "QtPasteNameSpec", "QtWordsSpec", "QtIdleSpec")
    .map("everyui.qt." + _)
  val quickSpecs: Seq[String] = idleLast(specs ++ inputSpecs ++ Seq("QtQuickParitySpec", "QtBackdropVideoSpec",
    "QtWindowsSpec", "QtWindowsProcessSpec", "QtWindowGeometrySpec", "QtPopupSpec").map("everyui.qt." + _))(identity)

  /** The specs `testFull` runs whole for raster too, so `rasterTest` leaves them out: each runs every app of its own as
    * a program, once a renderer (QtOnDisplay.renderers), and QtOnDisplay.run gives that program its display, platform
    * and renderer itself, whatever the run around it has; none looks at anything its own process draws. One that comes
    * to is to be taken off this list. */
  val bothInTest: Set[String] = Set("QtGrowSpec", "QtGuestWheelSpec", "QtCallSpec", "QtWindowInputSpec", "QtLaunchSpec",
    "QtWebChainSpec", "QtTipsSpec", "QtSuggestSpec").map("everyui.qt." + _)

  /** The specs of `rasterTest`, of `tests`: every one but those `testFull` has run under raster already (`bothInTest`),
    * which run in it still where EVERYUI_QT_ONLY names them. */
  def rasterSpecs(tests: Seq[String]): Seq[String] =
    if (sys.env.get("EVERYUI_QT_ONLY").exists(_.trim.nonEmpty)) tests else tests.filterNot(bothInTest)

  /** `tests` with QtIdleSpec last, every other in the order given: every run of the Qt specs (`testFull`, `rasterTest`,
    * `quickTest`, both editions) has it last, where it hears whatever the specs before it left running (a view left
    * showing, a timer of a component let go), so none may leave anything to wake an idle window. */
  def idleLast[T](tests: Seq[T])(name: T => String): Seq[T] = {
    val (idle, rest) = tests.partition(t => name(t).split('.').last == "QtIdleSpec")
    rest ++ idle
  }

  /** The specs a run is held to where EVERYUI_QT_ONLY names some (a worker's loop: `EVERYUI_QT_ONLY=QtWindowsSpec`),
    * by their short names, comma separated, in the order named (so two specs may be run either way round); every one
    * otherwise. */
  private def only(specs: Seq[String]): Seq[String] = sys.env.get("EVERYUI_QT_ONLY").filter(_.trim.nonEmpty) match {
    case Some(names) =>
      val wanted = names.split(',').map(_.trim).filter(_.nonEmpty).toSeq
      wanted.flatMap(w => specs.filter(_.split('.').last == w)).distinct
    case None => specs
  }

  /** Each scale's run of `renderer`: its scale, the specs it runs, and the environment it runs `f` in. `every`, where
    * it names specs, is the raster run of them (`rasterTest`, `rasterSpecs`): at 1, offscreen, raster asked for by name, in the
    * order sbt found them, as `testFull` runs them. */
  private def runs(renderer: String, every: Seq[String])(g: (String, Seq[String], Map[String, String]) => Seq[String]): Seq[String] = {
    // (a scale whose runs EVERYUI_QT_ONLY leaves nothing of is not run: an empty run reads as a failed one)
    val f = (scale: String, specs: Seq[String], env: Map[String, String]) => {
      val kept = only(specs)
      if (kept.isEmpty) Nil else g(scale, kept, env)
    }
    if (every.nonEmpty) f("1", rasterSpecs(every), QtXvfb.raster)
    else if (renderer == "quick") quickScales.flatMap(scale => QtXvfb.around(env => f(scale, quickSpecs, env)))
    else scales.flatMap(scale => f(scale, specs, QtXvfb.raster))
  }

  /** The specs in the Scala Native test `binary` (`tests` its suites, as sbt found them) at each scale: what failed,
    * each with its scale. The plugin's own adapter runs the binary, which takes the environment it is given (a test
    * run of the plugin's own runs it in sbt's), with `apps`, what names the programs some specs run. With `every`, each
    * of `tests` under raster at 1 (`rasterTest`). */
  def native(binary: File, tests: Seq[TestDefinition], log: String => Unit, renderer: String = "raster",
             apps: Map[String, String] = Map.empty, every: Boolean = false): Seq[String] =
    runs(renderer, if (every) tests.map(_.name).distinct else Nil) { (scale, specs, env) =>
      log("QT_SCALE_FACTOR=" + scale + " " + renderer)
      // what the binary says (Qt's warnings among it) to the log
      val said = scala.scalanative.build.Logger(_ => (), _ => (), log, log, log)
      // the binary run through a launcher that keeps how it ended (SpecExit): one that ends badly after its specs fails
      // the run
      val (failed, ended) = SpecExit.nativeRun(binary, binary.getParentFile / ("spec-exit-" + renderer + "-" + scale)) {
        launcher =>
          val adapter = new TestAdapter(TestAdapter.Config().withBinaryFile(launcher)
            .withEnvVars(apps ++ env + ("QT_SCALE_FACTOR" -> scale)).withLogger(said))
          try {
            // ScalaTest, through the framework that lets the layer go as the run ends (QtSpecFramework)
            val framework = adapter.loadFrameworks(List(List("everyui.qt.QtSpecFramework"))).head
              .getOrElse(sys.error("QtScaled: no QtSpecFramework in " + binary))
            val runner = framework.runner(Array.empty, Array.empty, getClass.getClassLoader)
            val failed = scala.collection.mutable.Buffer.empty[String]
            val handler: EventHandler = (e: Event) =>
              if (e.status == Status.Failure || e.status == Status.Error) failed += scale + ": " + e.fullyQualifiedName +
                (e.selector match {
                  case t: TestSelector => " " + t.testName
                  case _ => ""
                })
            val logger = new TestLogger {
              def ansiCodesSupported(): Boolean = false
              def error(msg: String): Unit = log(msg)
              def warn(msg: String): Unit = log(msg)
              def info(msg: String): Unit = log(msg)
              def debug(msg: String): Unit = ()
              def trace(t: Throwable): Unit = log(t.toString)
            }
            def run(tasks: Array[TestTask]): Unit = tasks.foreach(t => run(t.execute(handler, Array(logger))))
            // in the order `specs` gives, as the JVM's runs have them
            run(runner.tasks(specs.flatMap(s => tests.find(_.name == s))
              .map(t => new TaskDef(t.name, t.fingerprint, t.explicitlySpecified, t.selectors)).toArray))
            runner.done()
            failed.toSeq
          } finally adapter.close()
      }
      failed ++ ended.map(scale + ": " + _)
    }

  /** The specs on the JVM at each scale, a JVM forked from `java` with `options`, on `classpath`, in `dir`, with `env`
    * as the specs' own runs have it: what failed, each with its scale (ScalaTest's own runner, its summary read). With
    * `every`, those specs under raster at 1 (`rasterTest`). */
  def jvm(java: File, options: Seq[String], classpath: Seq[File], dir: File, env: Map[String, String],
          log: String => Unit, renderer: String = "raster", every: Seq[String] = Nil): Seq[String] =
    runs(renderer, every.distinct) { (scale, specs, quick) =>
    log("QT_SCALE_FACTOR=" + scale + " " + renderer)
    val lines = scala.collection.mutable.Buffer.empty[String]
    val command = Seq(java.getAbsolutePath) ++ options ++ Seq("-cp", classpath.map(_.getAbsolutePath).mkString(":"),
      "org.scalatest.tools.Runner", "-oW") ++ specs.flatMap(s => Seq("-s", s))
    val code = Process(command, dir, (env ++ quick + ("QT_SCALE_FACTOR" -> scale)).toSeq*).!(ProcessLogger({ l =>
      lines += l
      log(l)
    }, { l =>
      lines += l
      log(l)
    }))
    val failed = lines.filter(_.contains("*** FAILED ***")).map(l => scale + ": " + l.trim).toSeq
    val passed = lines.exists(_.contains("All tests passed."))
    if (code != 0 || !passed) failed ++ (if (failed.isEmpty) Seq(scale + ": exit " + code) else Nil) else failed
  }
}
