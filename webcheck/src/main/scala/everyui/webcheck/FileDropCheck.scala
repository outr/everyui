package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.{Files, Paths}
import scala.concurrent.duration.*

/** Files dragged in from outside the page, in a real (headless, muted) Chrome: the example's `demo=filedrop`
  * (FileDropDemo: a tree of three folders that takes files into the folder under them, at (20, 20), and a box at
  * (420, 20) that hears where they are), files dragged over them and dropped by the protocol's own drag
  * (`Input.dispatchDragEvent`, as the system hands the browser a drag from a file manager). The box hears where the
  * files are held and land, in its own coordinates; the tree lights the folder under them and takes them into it, and
  * takes none where its `accepts` refuses (a folder's top edge, before it). Exits 1 where a check fails.
  *
  *   FileDropCheck <page dir> [--chrome <binary>]
  */
object FileDropCheck extends RapidApp {
  private val usage = "usage: FileDropCheck <page dir> [--chrome <binary>]"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html").toUri.toString +
      "?demo=filedrop"
    val dir = Files.createTempDirectory("file-drop-check")
    val file = dir.resolve("notes.txt")
    Files.write(file, "notes".getBytes("UTF-8"))
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[filedrop] ok " else "[filedrop] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def lines: List[String] = b.lines.toArray.map(_.toString).toList
      def said(words: String): List[String] = lines.filter(_.contains(words)).map(l => l.substring(l.indexOf(words) + words.length).trim)
      def logged(words: String): Task[Boolean] = DevTools.until(Task(said(words).nonEmpty), 30.0)(identity)
      def drag(kind: String, x: Double, y: Double): Task[Unit] =
        b.send("Input.dispatchDragEvent", obj("type" -> str(kind), "x" -> num(x), "y" -> num(y),
          "data" -> obj("items" -> arr(), "files" -> arr(str(file.toString)), "dragOperationsMask" -> num(1)))).unit
      def moved(x: Double, y: Double): Task[Unit] = b.send("Input.dispatchMouseEvent", obj("type" -> str("mouseMoved"),
        "x" -> num(x), "y" -> num(y), "button" -> str("none"))).unit
      for {
        _ <- b.size(900, 640)
        _ <- b.navigate(page)
        ready <- logged("filedrop rows ")
        rows = said("filedrop rows ").headOption.getOrElse("").split(' ').toList.flatMap(_.toIntOption)
        (left, top, row) = (rows.headOption.getOrElse(20), rows.lift(1).getOrElse(20), rows.lift(2).getOrElse(28))
        // the box: held at two points, then dropped at a third
        _ <- moved(500.0, 60.0)
        _ <- drag("dragEnter", 450.0, 50.0)
        _ <- drag("dragOver", 450.0, 50.0)
        _ <- drag("dragOver", 520.0, 110.0)
        _ <- Task.sleep(200.millis)
        _ <- drag("drop", 540.0, 130.0)
        boxDropped <- logged("filedrop box dropped ")
        // the tree: over the third folder's top edge, then the second's middle, and dropped there (a folder held into
        // opens 0.7 s on, moving the rows under it: let go in the folder it lit, however long the steps take)
        _ <- drag("dragEnter", left + 60.0, top + row * 2.0 + 2.0)
        _ <- drag("dragOver", left + 60.0, top + row * 2.0 + 2.0)
        _ <- Task.sleep(200.millis)
        overEdge = said("filedrop over ").lastOption
        _ <- drag("dragOver", left + 60.0, top + row * 1.5)
        _ <- Task.sleep(200.millis)
        overSecond = said("filedrop over ").headOption
        _ <- drag("drop", left + 60.0, top + row * 1.5)
        treeDropped <- logged("filedrop dropped ")
      } yield {
        check("the demo is up", ready && rows.size == 3)
        val overs = said("filedrop box over ")
        check("the box hears where the files are held, in its own coordinates (" + overs.mkString(", ") + ")",
          overs.contains("30 30") && overs.contains("100 90"))
        check("the box hears where they land (" + said("filedrop box dropped ").mkString + ")",
          boxDropped && said("filedrop box dropped ").contains("120 110 notes.txt"))
        check("the folder under them lit (" + overSecond.getOrElse("") + ")", overSecond.contains("/pictures Into"))
        check("nothing lit where the tree refuses them (" + overEdge.getOrElse("") + ")", overEdge.isEmpty)
        check("taken into the folder under them (" + said("filedrop dropped ").mkString + ")",
          treeDropped && said("filedrop dropped ") == List("/pictures Into notes.txt"))
        ()
      }
    }.guarantee(Task {
      Files.deleteIfExists(file)
      Files.deleteIfExists(dir)
      ()
    }).map { _ =>
      println(if (failed.isEmpty) "[filedrop] all passed" else "[filedrop] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
