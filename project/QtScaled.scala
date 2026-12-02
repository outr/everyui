import sbt.*
import sbt.testing.{Event, EventHandler, Logger as TestLogger, Status, Task as TestTask, TaskDef, TestSelector}

import scala.scalanative.testinterface.adapter.TestAdapter
import scala.sys.process.*

/** The Qt specs that read the window's pixels, run on a screen of 1, 1.25, 1.75 and 2 pixels to each of the window's
  * (QT_SCALE_FACTOR), as a desktop at those scales has it (qt/scaledTest on Scala Native, qtJvm/scaledTest on the JVM):
  * a picture made at a whole pixel of the window's is between two of the screen's at 1.25 and 1.75, which a run at 1
  * never sees. Each spec draws with the app at its own size and 1.25, 1.75 and 2 times it as well. */
object QtScaled {
  val scales: Seq[String] = Seq("1", "1.25", "1.75", "2")
  val specs: Seq[String] = Seq("QtLayerSpec", "QtRingSpec", "QtSpinSpec", "QtTextCentreSpec", "QtFontSizeSpec",
    "QtFontWeightSpec", "QtSelectionSpec", "QtBlockActionsSpec", "QtPaintSpec", "QtWheelSpec", "QtAreaBarSpec").map("everyui.qt." + _)

  /** The quick renderer's runs (`quickTest`, DESIGN.md: "The Qt layer's two renderers"): the same specs and
    * QtQuickParitySpec, which draws each tree both ways, at 1 and 1.75, each on an X display of its own (QtXvfb). */
  val quickScales: Seq[String] = Seq("1", "1.75")
  // (not yet QtRingSpec: a turned half ring's wedge at 11 and 16 px lit 0.05 is about a pixel column narrower than
  // raster's, which turns a whole-pixel picture of it and smooths it outward; brought to parity in the sweep, H)
  // and several windows in one runtime and popups, each drawn by it (its own Surface and View)
  // and the input and editing specs (DESIGN.md: "Input and editing on Quick"), which drive the layer's own hooks with
  // quick's window, its input glue and its editors' pictures in place; QtWindowInputSpec and QtWindowFocusSpec run both
  // renderers themselves, as programs (QtOnDisplay), in every run of the specs. (QtIdleSpec first: on the JVM, which runs
  // them in this order, a box of lines' spec before it left a timer or two of its own running into its quiet seconds.)
  val inputSpecs: Seq[String] = Seq("QtIdleSpec", "QtHistorySpec", "QtTextScrollSpec", "QtPasteNameSpec", "QtWordsSpec")
    .map("everyui.qt." + _)
  val quickSpecs: Seq[String] = specs.filterNot(_.endsWith("QtRingSpec")) ++ inputSpecs ++ Seq("QtQuickParitySpec",
    "QtWindowsSpec", "QtWindowsProcessSpec", "QtWindowGeometrySpec", "QtPopupSpec").map("everyui.qt." + _)
  /** The specs of embeds, and of what a screen reader reads, run as programs on displays of their own, each at the
    * scales it chooses (QtOnDisplay), drawn by the quick renderer: run once, with the first scale's. */
  val quickOnce: Seq[String] =
    Seq("QtAirspaceSpec", "QtMonacoInputSpec", "QtTerminalRepliesSpec", "QtAccessSpec").map("everyui.qt." + _)

  /** The specs a run is held to where EVERYUI_QT_ONLY names some (a worker's loop: `EVERYUI_QT_ONLY=QtWindowsSpec`),
    * by their short names, comma separated; every one otherwise. */
  private def only(specs: Seq[String]): Seq[String] = sys.env.get("EVERYUI_QT_ONLY").filter(_.trim.nonEmpty) match {
    case Some(names) =>
      val wanted = names.split(',').map(_.trim).toSet
      specs.filter(s => wanted.contains(s.split('.').last))
    case None => specs
  }

  /** Each scale's run of `renderer`: its scale, the specs it runs, and the environment it runs `f` in. */
  private def runs(renderer: String)(g: (String, Seq[String], Map[String, String]) => Seq[String]): Seq[String] = {
    // (a scale whose runs EVERYUI_QT_ONLY leaves nothing of is not run: an empty run reads as a failed one)
    val f = (scale: String, specs: Seq[String], env: Map[String, String]) => {
      val kept = only(specs)
      if (kept.isEmpty) Nil else g(scale, kept, env)
    }
    if (renderer == "quick") quickScales.flatMap(scale => QtXvfb.around(env =>
      f(scale, quickSpecs ++ (if (scale == quickScales.head) quickOnce else Nil), env)))
    else scales.flatMap(scale => f(scale, specs, Map.empty))
  }

  /** The specs in the Scala Native test `binary` (`tests` its suites, as sbt found them) at each scale: what failed,
    * each with its scale. The plugin's own adapter runs the binary, which takes the environment it is given (a test
    * run of the plugin's own runs it in sbt's), with `apps`, what names the programs some specs run
    * (Test / test / envVars). */
  def native(binary: File, tests: Seq[TestDefinition], log: String => Unit, renderer: String = "raster",
             apps: Map[String, String] = Map.empty): Seq[String] =
    runs(renderer) { (scale, specs, env) =>
    log("QT_SCALE_FACTOR=" + scale + " " + renderer)
    // what the binary says (Qt's warnings among it) to the log
    val said = scala.scalanative.build.Logger(_ => (), _ => (), log, log, log)
    val adapter = new TestAdapter(TestAdapter.Config().withBinaryFile(binary)
      .withEnvVars(apps ++ env + ("QT_SCALE_FACTOR" -> scale)).withLogger(said))
    try {
      val framework = adapter.loadFrameworks(List(List("org.scalatest.tools.Framework"))).head
        .getOrElse(sys.error("QtScaled: no ScalaTest in " + binary))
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
      run(runner.tasks(tests.filter(t => specs.contains(t.name))
        .map(t => new TaskDef(t.name, t.fingerprint, t.explicitlySpecified, t.selectors)).toArray))
      runner.done()
      failed.toSeq
    } finally adapter.close()
  }

  /** The specs on the JVM at each scale, a JVM forked from `java` with `options`, on `classpath`, in `dir`, with `env`
    * as the specs' own runs have it: what failed, each with its scale (ScalaTest's own runner, its summary read). */
  def jvm(java: File, options: Seq[String], classpath: Seq[File], dir: File, env: Map[String, String],
          log: String => Unit, renderer: String = "raster"): Seq[String] = runs(renderer) { (scale, specs, quick) =>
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
