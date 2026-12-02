package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A table read by a screen reader on the oldest Qt the backend supports, Qt 6.4 (DESIGN.md: "Accessibility on Quick",
  * "Tables"): the example's `--demo=access` (AccessDemo) as a program in the floor's own container
  * (qt/jvm/floor.Containerfile, Ubuntu 24.04's Qt 6.4.2, the image the JVM edition's libraries are built in), on an X
  * display and an AT-SPI bus of the spec's own outside it (QtOnDisplay, AtSpiBus), read by a reader of the spec's own
  * (AtSpi). Qt's adaptor has no table cell interface before 6.5, so each cell's place, spans, table and headers are
  * the layer's own answers there (`EuiSpiAdaptor`): its interfaces say the table cell interface, and it is read as
  * the newest Qt reads it. The app runs on the spec's JVM (mounted, with the class path and the libraries, at their
  * own paths), as the person whose files they are, with no network, and the container goes with the run. */
class QtFloorAccessSpec extends AnyWordSpec with Matchers {
  private val image = sys.env.getOrElse("EVERYUI_QT_FLOOR_IMAGE",
    throw new IllegalStateException("EVERYUI_QT_FLOOR_IMAGE names no image: the build sets it (Test / envVars)"))
  private val (wx, wy, ww, wh) = (60, 40, 900, 640)
  private val name = "everyui-floor-access-" + ProcessHandle.current().pid() + "-" + System.nanoTime()

  // the directories the app reads (its JVM, its class path, the libraries, the assets), each mounted where it is: the
  // first three parts of each path and of its real one (an output kept in the build's shared cache is a link into it)
  private def mounts(paths: Seq[String]): List[String] = {
    def top(p: java.nio.file.Path): Option[String] = {
      val a = p.toAbsolutePath.normalize
      if (a.getNameCount < 3) None else Some("/" + a.subpath(0, 3).toString)
    }
    val all = paths.flatMap { s =>
      val p = java.nio.file.Paths.get(s)
      top(p).toList ++ (try top(p.toRealPath()).toList catch { case _: java.io.IOException => Nil })
    }.distinct.filterNot(_.startsWith("/tmp"))
    all.filterNot(t => all.exists(o => o != t && t.startsWith(o + "/"))).toList.sorted
  }

  // what the app's environment is given inside, from what QtOnDisplay and the bus give it outside (no AT-SPI bus
  // address: AtSpiLauncher)
  private val passed = List("DISPLAY", "QT_QPA_PLATFORM", "QT_SCALE_FACTOR", "EVERYUI_QT_RENDERER",
    "DBUS_SESSION_BUS_ADDRESS", "QT_LINUX_ACCESSIBILITY_ALWAYS_ON", "XDG_CONFIG_HOME",
    "XDG_DATA_HOME", "XDG_CACHE_HOME", "XDG_RUNTIME_DIR")

  /** The example in the floor's container: podman with the person's own storage and runtime directory (not the run's
    * settings, which the specs' environment moves), no bus of anyone's (cgroupfs, no events), no image pulled, and the
    * app's environment passed in by name. */
  private def command: Seq[String] = {
    val example = SpecApps.example
    val classpath = example.dropWhile(_ != "-cp").drop(1).headOption.getOrElse("").split(':').toSeq
    val java = new File(System.getProperty("java.home")).getCanonicalPath
    val lib = System.getProperty("everyui.qt.lib")
    val read = mounts(classpath ++ Seq(java, lib, QtOnDisplay.assets, new File(".").getAbsolutePath))
    // (the run's directory and the bus's sockets are written to; the rest is only read)
    val written = List(new File(".").getAbsoluteFile.toPath.normalize.toString, "/data/storage/everyui-scratch/tray")
    val uid = new com.sun.security.auth.module.UnixSystem().getUid
    val script = "exec env -u DBUS_SESSION_BUS_ADDRESS -u AT_SPI_BUS_ADDRESS -u XDG_CONFIG_HOME -u XDG_DATA_HOME " +
      "-u XDG_CACHE_HOME XDG_RUNTIME_DIR=/run/user/" + uid +
      " podman --cgroup-manager=cgroupfs --events-backend=none run --rm --pull=never --name " + name +
      " --userns=keep-id --network=none --shm-size=1g -e QTWEBENGINE_DISABLE_SANDBOX=1 " +
      passed.map(v => "-e " + v + "=\"$" + v + "\"").mkString(" ") + " " +
      read.map(m => "-v " + m + ":" + m + (if (written.exists(w => w == m || w.startsWith(m + "/"))) "" else ":ro"))
        .mkString(" ") + " -v /tmp:/tmp " + image + " " +
      (java + "/bin/java") + " " + example.drop(1).map(a => "'" + a.replace("'", "'\\''") + "'").mkString(" ") + " \"$@\""
    Seq("sh", "-c", script, "sh")
  }

  private case class Floor(ran: QtOnDisplay.Ran, apps: List[String], toolkit: (String, String), tree: List[AtSpiRead],
                           table: Option[AtSpiTable], spans: Map[AtSpiNode, (Int, Int, Int, Int)],
                           introspected: Map[AtSpiNode, String]) {
    def clue: String = "apps " + apps + "\ntoolkit " + toolkit + "\n" + tree.map(r => "  " * r.depth + r.role + " \"" + r.name + "\" " +
      r.interfaces.mkString(",") + r.cell.map(" " + _).getOrElse("")).mkString("\n") + "\nlog:\n" +
      ran.lines.takeRight(40).mkString("\n")
    def at(n: AtSpiNode): Option[AtSpiRead] = tree.find(_.node == n)
  }

  private lazy val floor: Floor = {
    val dir = new File("target/everyui-qt-floor-access-spec").getAbsoluteFile
    dir.mkdirs()
    val treeRead = new File(dir, "tree-read")
    treeRead.delete()
    val walk = List("until:access up:120", "activate", "wait:1", "log:tree", "await:" + treeRead.getPath + ":180", "quit")
      .mkString(";")
    var bus: Option[AtSpiBus] = None
    var launcher: Option[AtSpiLauncher] = None
    var reader: Option[AtSpi] = None
    var apps = List.empty[String]
    var toolkit = ("", "")
    var tree = List.empty[AtSpiRead]
    var table = Option.empty[AtSpiTable]
    var spans = Map.empty[AtSpiNode, (Int, Int, Int, Int)]
    var introspected = Map.empty[AtSpiNode, String]
    def logged(log: File, words: String, seconds: Double): Boolean = {
      val until = System.nanoTime() + (seconds * 1e9).toLong
      def has: Boolean = log.isFile && new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains(words)
      while (!has && System.nanoTime() < until) Thread.sleep(100L)
      has
    }
    try {
      val ran = QtOnDisplay.run(command, Seq("--demo=access", "--size=" + ww + "x" + wh, "--position=" + wx + "," + wy,
        "--assets=" + QtOnDisplay.assets), walk, "1", dir, seconds = 400, renderer = "raster",
        env = { display =>
          val b = new AtSpiBus(display, new File(dir, "bus"))
          bus = Some(b)
          val r = new AtSpi(b.path)
          reader = Some(r)
          val until = System.nanoTime() + 20000000000L
          while (!r.registryUp && b.registryAlive && System.nanoTime() < until) Thread.sleep(50L)
          r.listen("object:state-changed:", "focus:", "window:")
          launcher = Some(new AtSpiLauncher(b))
          // (found as a desktop's app finds it, through the session bus: Qt 6.4 given its address turns nothing on)
          b.env - "AT_SPI_BUS_ADDRESS"
        },
        alongside = { log =>
          if (logged(log, "[walk] log:tree", 300)) reader.foreach { r =>
            apps = r.apps.map(a => r.name(a) + " " + r.children(a).map(r.role).mkString("[", ",", "]"))
            val app = r.apps.find(a => r.children(a).exists(w => r.role(w) == "frame"))
            toolkit = app.map(r.toolkit).getOrElse(("", ""))
            val windows = app.map(r.children).getOrElse(Nil)
            tree = windows.flatMap(w => r.walk(w)).map((n, depth) => AtSpiRead.of(r, n, depth))
            table = tree.find(_.role == "table").map(t => AtSpiTable.of(r, t.node))
            val cells = tree.filter(t => Set("cell", "column header", "row header").contains(t.role))
            spans = cells.map(c => c.node -> r.rowColumnSpan(c.node)).toMap
            introspected = cells.map(c => c.node -> r.introspect(c.node)).toMap
          }
          treeRead.createNewFile()
        })
      Floor(ran, apps, toolkit, tree, table, spans, introspected)
    } finally {
      reader.foreach(_.close())
      launcher.foreach(_.close())
      bus.foreach(_.stop())
      new ProcessBuilder("podman", "rm", "-f", "-t", "0", name).redirectErrorStream(true)
        .redirectOutput(new File("/dev/null")).start().waitFor()
    }
  }

  "A table read on Qt 6.4" should {
    "be read on the floor's own Qt" in withClue(floor.clue) {
      floor.ran.code shouldBe 0
      floor.toolkit._1 shouldBe "Qt"
      floor.toolkit._2 should startWith("6.4.")
    }

    "say each cell's place, spans, table and headers through its table cell interface" in withClue(floor.clue) {
      val table = floor.tree.find(_.role == "table").get
      val read = floor.table.get
      val data = AccessDemo.table.header +: AccessDemo.table.rows
      (read.rows, read.columns) shouldBe ((data.size, data.head.size))
      def cell(row: Int, column: Int): AtSpiRead = floor.at(read.cells((row, column)).get).get
      for (row <- data.indices; column <- data(row).indices) withClue(s"($row, $column): ") {
        val c = cell(row, column)
        c.name shouldBe data(row)(column)
        c.role shouldBe (if (row == 0) "column header" else if (column == 0) "row header" else "cell")
        c.interfaces should contain("TableCell")
        floor.introspected(c.node) should include("org.a11y.atspi.TableCell")
        val at = c.cell.get
        at.position shouldBe ((row, column))
        at.spans shouldBe ((1, 1))
        at.table shouldBe Some(table.node)
        at.columnHeaders shouldBe (if (row == 0) Nil else List(cell(0, column).node))
        at.rowHeaders shouldBe (if (row == 0 || column == 0) Nil else List(cell(row, 0).node))
        floor.spans(c.node) shouldBe ((row, column, 1, 1))
      }
      // and what is not a cell says no table cell interface
      floor.tree.find(_.role == "push button").get.interfaces should not contain "TableCell"
    }
  }
}
