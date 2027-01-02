package reactifytest

/** Loops whose condition holds control flow, which is to be worked out again at every turn: it was worked out once, before
  * the loop, and a loop that should have ended went on. */
object Loops {
  import ReactifySuite.check

  // from `at`, up to `n` or down to 0, by way of a condition that holds an `if`, and no more than `most` turns
  private def turned(start: Int, n: Int, up: Boolean, most: Int): String = {
    var at = start
    var turns = 0
    while (turns < most && (if (up) at < n else at > 0)) {
      at += (if (up) 1 else -1)
      turns += 1
    }
    at.toString + " in " + turns.toString
  }

  // a loop that tests after its body, as `do`/`while` did
  private def after(n: Int): Int = {
    var at = 0
    while ({
      at += 1
      at < n
    }) ()
    at
  }

  // the first of `xs` that is none, by a match in the condition
  private def some(xs: List[Option[Int]]): Int = {
    var left = xs
    var sum = 0
    while (left.nonEmpty && (left.head match {
      case Some(x) =>
        sum += x
        true
      case None => false
    })) left = left.tail
    sum
  }

  // one in another, and one in a closure over the vars it changes
  private def nested(n: Int): String = {
    var out = ""
    var i = 0
    val run = () => while (if (i % 2 == 0) i < n else i < n + 1) {
      var j = 0
      while ({ val more = j < i; more }) { out = out + j.toString; j += 1 }
      i += 1
    }
    run()
    out + "/" + i.toString
  }

  def run(ok: Box, total: Box): Unit = {
    check(ok, total, "emit.loop.if", turned(0, 3, true, 9) + ", " + turned(5, 9, false, 9) + ", " + turned(0, 9, true, 4), "3 in 3, 0 in 5, 4 in 4")
    check(ok, total, "emit.loop.after", after(4).toString + " " + after(0).toString, "4 1")
    check(ok, total, "emit.loop.match", some(List(Some(1), Some(2), None, Some(4))).toString, "3")
    check(ok, total, "emit.loop.nested", nested(4), "001012/4")
  }
}
