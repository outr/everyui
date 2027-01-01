package reactifytest

import scala.util.{Failure, Success, Try}

/** What went wrong in an app without a word: a closure made above the local def it calls, a handler of one exception that
  * took every other, a type told from another by nothing, and a collection asked as a function where no name holds it. */
object Silent {
  import ReactifySuite.check

  trait Press { def press(n: Int): Unit }
  trait Ticking {
    def moving: Boolean = true
    def speed(by: Int): Int = by
  }
  trait Turning extends Ticking {
    override def moving: Boolean = !super.moving
    override def speed(by: Int): Int = super.speed(by) + 1
  }
  class Wheel extends Turning

  /** An error of the program's own, a kind of one of Java's. */
  final class Refused(val code: Int) extends IllegalStateException("refused " + code.toString)

  private def twice(f: () => Unit): Unit = { f(); f() }
  private def handed(f: Int => Int): Int = f(5)

  /** Each way a local def is carried, all made above it. */
  def later(seen: Log): Unit = {
    val made = new Log(Nil)
    twice(() => heard("a"))
    given_(size("four"), n => made.add(n.toString))
    def size(s: String): Int = s.length + depth(1)
    def depth(n: Int): Int = if (n > 3) n else depth(n + 1)
    List(1, 2).foreach(n => List("x", "y").foreach(s => if (n > 1) put(s + n.toString)))
    put(handed(n => plus(n)).toString)
    pressed(new Press { def press(n: Int): Unit = put("pressed " + n.toString + " " + made.show()) })
    class Knob { def turn(): Unit = put("turned " + plus(1).toString) }
    new Knob().turn()
    if (seen.items.nonEmpty) twice(() => around(0))
    def put(s: String): Unit = seen.add(s)
    def plus(n: Int): Int = n + more
    def more: Int = 10
    def around(n: Int): Unit = if (n < 2) back(n) else heard("round")
    def back(n: Int): Unit = around(n + 1)
    def heard(s: String): Unit = seen.add("heard " + s)
  }
  private def given_(f: => Int, to: Int => Unit): Unit = to(f)
  private def pressed(p: Press): Unit = p.press(1)

  private def caught(f: () => Int): String =
    try f().toString
    catch {
      case e: NumberFormatException => "number"
      case e: OutOfMemoryError => "memory"
      case e: java.util.concurrent.TimeoutException => "late"
      case e: java.io.IOException => "io"
      case e: IllegalArgumentException => "argument"
      case e: IndexOutOfBoundsException => "index"
      case e: Refused => "refused " + e.code.toString
      case e: IllegalStateException => "state"
      case e: RuntimeException => "runtime"
      case e: Exception => "exception"
      case e: Throwable => "other"
    }

  def exceptions(ok: Box, total: Box): Unit = {
    val all = List[() => Int](() => "x".toInt, () => throw new IllegalArgumentException("a"), () => throw new java.io.IOException("b"),
      () => throw new Refused(4), () => throw new IllegalStateException("c"), () => throw new RuntimeException("d"),
      () => throw new Exception("e"), () => 7 / "".length, () => 7)
    check(ok, total, "emit.silent.numbers", List("12", "x", "", "1.5", " 3").map(t => scala.util.Try(t.toInt).getOrElse(-1).toString + "/" +
      scala.util.Try(t.toDouble * 4).getOrElse(-1.0).toInt.toString).mkString(","), "12/48,-1/-1,-1/-1,-1/6,-1/12")
    check(ok, total, "emit.silent.halves", Map(1.0 -> "one", 1.5 -> "more", 2.0 -> "two").get(1.5).getOrElse("-") + Map(1.5 -> "a", 1.0 -> "b").size.toString, "more2")
    check(ok, total, "emit.silent.caught", all.map(caught).mkString(","), "number,argument,io,refused 4,state,runtime,exception,runtime,7")
    val t: Throwable = new Refused(1)
    val plain: Throwable = new IllegalStateException("s")
    check(ok, total, "emit.silent.caught.test", List(t.isInstanceOf[RuntimeException], t.isInstanceOf[java.io.IOException], t.isInstanceOf[Refused],
      plain.isInstanceOf[Refused], plain.isInstanceOf[Exception], plain.isInstanceOf[OutOfMemoryError]).mkString(","), "true,false,true,false,true,false")
    val missed = try { caughtOnly(() => throw new RuntimeException("past")) } catch { case e: RuntimeException => "past it" }
    check(ok, total, "emit.silent.caught.past", missed, "past it")
  }
  private def caughtOnly(f: () => String): String = try f() catch { case e: java.util.concurrent.TimeoutException => "late" }

  private def sort(x: Any): String = x match {
    case s: String => "text"
    case m: Map[?, ?] => "map"
    case xs: Iterable[?] => "many"
    case (a, b) => "two"
    case t: (?, ?, ?) => "three"
    case t: Tuple => "tuple"
    case t: Try[?] => "try"
    case e: Either[?, ?] => "either"
    case p: Press => "press"
    case p: Product => "product " + p.productArity.toString
    case _ => "other"
  }

  def types(ok: Box, total: Box): Unit = {
    val press = new Press { def press(n: Int): Unit = () }
    val all = List[Any]("a", Map("a" -> 1), List(1), Vector.empty[Int], (1, 2), (1, 2, 3), (1, 2, 3, 4), Success(1), Failure(new Refused(2)),
      Right(1), Left("l"), press, Owned.Options(None, None, "n"), 4)
    check(ok, total, "emit.silent.types", all.map(sort).mkString(","),
      "text,map,many,many,two,three,tuple,try,try,either,either,press,product 3,other")
  }

  private def allowed(kind: Int): Set[String] = if (kind == 1) Set("a", "b") else Set.empty
  private def named(kind: Int): Map[String, Int] = Map("one" -> kind, "two" -> kind * 2)
  private def listed(kind: Int): List[String] = List("zero", "first").map(_ + kind.toString)

  def asked(ok: Box, total: Box): Unit = {
    check(ok, total, "emit.silent.asked", allowed(1)("a").toString + " " + allowed(1)("c").toString + " " + allowed(2)("a").toString + " " +
      (if (allowed(1)("b")) "in" else "out") + " " + named(3)("two").toString + " " + listed(4)(1), "true false false in 6 first4")
    val some = List("pear", "fig")
    val others = Vector("plum", "fig", "date")
    val by = (if (some.size > 5) some else others).groupBy(_.length)
    check(ok, total, "emit.silent.either", by(4).mkString("/") + " " + (if (some.nonEmpty) some else others).map(_.take(1)).mkString, "plum/date pf")
  }

  def run(ok: Box, total: Box): Unit = {
    val seen = new Log(Nil)
    later(seen)
    check(ok, total, "emit.silent.later", seen.show(), "heard a,heard a,x2,y2,15,pressed 1 8,turned 11,heard round,heard round")
    val wheel = new Wheel
    check(ok, total, "emit.silent.super", wheel.moving.toString + " " + wheel.speed(2).toString, "false 3")
    exceptions(ok, total)
    types(ok, total)
    asked(ok, total)
  }
}
