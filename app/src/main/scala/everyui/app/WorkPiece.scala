package everyui.app

import everyui.markdown.Markdown
import reactify.*

/** Plain work of some seconds for `WorkDemo`, all of it its own, and what came of it in words: a long Markdown document
  * taken apart, numbers sorted, a map built and read, values of reactify's made, hung on one another and changed, errors
  * thrown and caught, and a value of this thread's alone. The same `n` gives the same words wherever it is done. */
object WorkPiece {
  private val mine: ThreadLocal[String] = new ThreadLocal[String] {
    override def initialValue(): String = "nobody"
  }

  def apply(who: String, n: Int): String = {
    mine.set(who)
    val words = List(parsed(n), sorted(n), mapped(n), reacted(n), thrown(n)).mkString(" ")
    val kept = mine.get()
    mine.remove()
    if (kept == who && mine.get() == "nobody") words else "WRONG: " + who + " found what is " + kept + "'s"
  }

  private def parsed(n: Int): String = {
    val text = (1 to n * 3).map(i => "## Part " + i.toString + "\n\nSome *words* of `part " + i.toString +
      "`, and [a link](https://example.com/" + i.toString + ") in **them**.\n\n- one\n- two\n  - three\n").mkString("\n")
    Markdown.parse(text).size.toString
  }

  private def numbers(n: Int): List[Int] = {
    var at = 7
    (1 to n * 40).toList.map { _ =>
      at = (at * 1103 + 12345) % 1000003
      at
    }
  }

  private def sorted(n: Int): String = {
    val all = numbers(n).sortBy(i => -i)
    val right = all.zip(all.drop(1)).forall(p => p._1 >= p._2)
    all.head.toString + "-" + all.last.toString + (if (right) "" else " WRONG order")
  }

  private def mapped(n: Int): String = {
    val of = numbers(n).foldLeft(Map.empty[String, Int])((m, i) => if (m.size < 400) m + ("k" + (i % 997).toString -> i) else m)
    of.keys.toList.sorted.map(k => of(k) % 7).sum.toString
  }

  private def reacted(n: Int): String = {
    var heard = 0
    (1 to n * 4).foreach { i =>
      val a = Var(i)
      val b = Var(1)
      val sum = Val(a() + b())
      val twice = Val(sum() * 2)
      twice.attach(v => heard = (heard + v) % 1000003)
      b @= 2
      a @= a() + 1
    }
    heard.toString
  }

  private def thrown(n: Int): String = {
    var caught = 0
    (1 to n * 10).foreach { i =>
      try deep(i % 9)
      catch { case t: IllegalStateException => if (t.getMessage == "deep " + (i % 9).toString) caught += 1 }
    }
    caught.toString
  }

  private def deep(n: Int, left: Int = 5): Int =
    if (left == 0) throw new IllegalStateException("deep " + n.toString) else deep(n, left - 1) + 1
}
