package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths

/** A message's highlighted passages in a real (headless, muted) Chrome, on the call page's `?case=passage`
  * (`sbt callPage/callBundle`): each one's boxes (`MarkdownView.passageBoxes`) where the page draws its washes, a line at
  * a time; the passage under the middle of each box found by its index (`passageAt`) and none beside the words; and a
  * passage given another tone while words are selected in it and past it: the wash changes, and the selection and the
  * nodes it is held by stay, however often. Exits 1 where a check fails.
  *
  *   PassageCheck <page dir> [--chrome <binary>]
  */
object PassageCheck extends RapidApp {
  private val usage = "usage: PassageCheck <page dir> [--chrome <binary>]"
  // the spans with a passage's line under them, in the page's order
  private val spans = "Array.from(document.querySelectorAll('span')).filter(function (e) { return e.children.length === 0 && " +
    "getComputedStyle(e).boxShadow.indexOf('inset') >= 0; })"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html")
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[passage] ok " else "[passage] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { b =>
      def lines: List[String] = b.lines.toArray.map(_.toString).toList
      def said(words: String): Option[String] = lines.filter(_.contains(words)).lastOption
        .map(l => l.substring(l.indexOf(words) + words.length).trim)
      def boxes(i: Int): List[List[Double]] = said("passage boxes " + i + " ").toList
        .flatMap(_.split(' ').toList).map(_.split(',').toList.flatMap(_.toDoubleOption)).filter(_.size == 4)
      def wash: Task[String] = b.value("return getComputedStyle(window.checkSpan).backgroundColor;").map(_.asString)
      // the first passage given its other tone, and its wash waited for
      def change: Task[(String, String)] = for {
        before <- wash
        _ <- b.eval("window.passageWash(); return 1;")
        after <- DevTools.until(wash, 10.0)(_ != before)
      } yield (before, after)
      def selection: Task[String] = b.value("return getSelection().toString();").map(_.asString)
      for {
        _ <- b.size(390, 600)
        _ <- b.navigate(page.toUri.toString + "?case=passage")
        _ <- DevTools.until(Task(lines.exists(_.contains("passage page ready"))), 30.0)(identity)
        // the washes as the page draws them, each line's left, top, right and bottom
        drawn <- b.value("var out = []; " + spans + ".forEach(function (e) { Array.from(e.getClientRects()).forEach(" +
          "function (r) { if (r.width > 0) out.push(r.left, r.top, r.right, r.bottom); }); }); return out;")
          .map(_.asVector.map(_.asDouble).toList.grouped(4).toList)
        // words selected from inside the first passage to the end of its paragraph
        _ <- b.eval("var s = " + spans + "[0]; window.checkSpan = s; window.checkLast = s.parentNode.lastChild; " +
          "var t = window.checkLast.nodeType === 3 ? window.checkLast : window.checkLast.firstChild; " +
          "getSelection().setBaseAndExtent(s.firstChild, 6, t, t.nodeValue.length); return 1;")
        selected <- selection
        one <- change
        afterOne <- selection
        two <- change
        afterTwo <- selection
        kept <- b.value("return window.checkSpan === " + spans + "[0] && window.checkLast === window.checkSpan.parentNode.lastChild;")
          .map(_.asBoolean)
      } yield {
        val first = boxes(0)
        val second = boxes(1)
        check("the first passage has a box for each of its lines (" + first.size + "), the second one (" + second.size +
          ")", first.size >= 2 && second.size == 1)
        check("each box is one line below the one before", first.zip(first.drop(1)).forall(p => p._2(1) > p._1(1) + 8.0))
        // every wash drawn inside a box, and each box's edges at a wash's
        val all = first ++ second
        check("the boxes are where the washes are drawn", drawn.nonEmpty && drawn.forall(d => all.exists(x =>
          d(0) >= x(0) - 1.0 && d(2) <= x(0) + x(2) + 1.0 && d(1) >= x(1) - 3.0 && d(3) <= x(1) + x(3) + 3.0)) &&
          all.forall(x => drawn.exists(d => math.abs(d(0) - x(0)) <= 1.0) &&
            drawn.exists(d => math.abs(d(2) - x(0) - x(2)) <= 1.0)))
        List(0, 1).foreach(i => check("passage " + i + " is found in each of its boxes (" +
          said("passage at " + i + " ").getOrElse("") + ")", said("passage at " + i + " ").exists(l =>
          l.nonEmpty && l.split(' ').forall(_ == i.toString))))
        check("none beside them", said("passage beside ").contains("none"))
        check("words were selected (" + selected + ")", selected.contains("nobody is stopped"))
        check("the wash changed (" + one._1 + " to " + one._2 + ") and back (" + two._2 + ")",
          one._1 != one._2 && two._2 == one._1)
        check("the selection stayed as the wash changed, and again", afterOne == selected && afterTwo == selected)
        check("and the nodes it is held by", kept)
        println(if (failed.isEmpty) "[passage] all passed" else "[passage] failed: " + failed.size)
        if (failed.nonEmpty) sys.exit(1)
      }
    }
  }
}
