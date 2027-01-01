package reactifytest

import scala.concurrent.{ExecutionContext, Future, Promise}
import scala.util.Try
import scala.util.control.NonFatal

/** The rest of the library the emitter translates (its `libraryCall`, `libraryRead` and `libraryPattern`): what each
  * answers here, on the JVM, a Roku and an Apple device must answer too. */
object MoreCollections {
  import ReactifySuite.check

  /** A property the program writes both sides of. */
  object Gauge {
    private var held = 0
    def level: Int = held
    def level_=(v: Int): Unit = held = v * 2
    def raise(): Unit = level = held + 1
  }

  /** An extractor of its own. */
  object Even {
    def unapply(n: Int): Option[Int] = Option.when(n % 2 == 0)(n / 2)
  }

  private def show(m: Map[String, Int]): String = m.toList.sortBy(_._1).map(t => t._1 + "=" + t._2.toString).mkString(",")
  def spaced(n: Int): String = List.fill(n)("n").mkString("", " ", " ")
  private def line(xs: Seq[Int]): String = xs.mkString(",")

  def options(ok: Box, total: Box): Unit = {
    val some: Option[Int] = Option(3)
    val none: Option[Int] = None
    val made = new Box(0)
    def value(): Int = { made.n = made.n + 1; 7 }
    val kept = Option.when(some.isDefined)(value())
    val left = Option.when(none.isDefined)(value())
    check(ok, total, "emit.more.when", kept.getOrElse(0).toString + " " + left.isEmpty.toString + " " + made.n.toString, "7 true 1")
    check(ok, total, "emit.more.when.inline", (Option.when(some.isDefined)(value()).getOrElse(0) + Option.when(none.isDefined)(value()).getOrElse(1)).toString + " " + made.n.toString, "8 2")
    check(ok, total, "emit.more.unless", Option.unless(none.isDefined)("a").getOrElse("-") + Option.unless(some.isDefined)("a").getOrElse("-"), "a-")
    check(ok, total, "emit.more.toright", some.toRight("no").fold(e => "L" + e, v => "R" + v.toString) + none.toRight("no").fold(e => "L" + e, v => "R" + v.toString), "R3Lno")
    check(ok, total, "emit.more.toleft", some.toLeft("none").fold(e => "L" + e.toString, v => "R" + v) + none.toLeft("none").fold(e => "L" + e.toString, v => "R" + v), "L3Rnone")
    check(ok, total, "emit.more.option.zip", some.zip(Option("x")).map((a, b) => a.toString + b).getOrElse("-") + none.zip(Option("x")).map((a, b) => a.toString + b).getOrElse("-"), "3x-")
    check(ok, total, "emit.more.option.collect", some.collect { case n if n > 2 => n * 2 }.getOrElse(0).toString + " " + some.collect { case n if n > 5 => n }.isEmpty.toString, "6 true")
  }

  def groups(ok: Box, total: Box): Unit = {
    val words = List("pear", "fig", "plum", "apple", "fig")
    val byLength = words.groupBy(_.length)
    check(ok, total, "emit.more.groupby", byLength.keys.toList.sorted.map(k => k.toString + ":" + byLength(k).mkString("/")).mkString(" "), "3:fig/fig 4:pear/plum 5:apple")
    val lengths = words.groupMap(_.take(1))(_.length)
    check(ok, total, "emit.more.groupmap", lengths.keys.toList.sorted.map(k => k + ":" + lengths(k).mkString("/")).mkString(" "), "a:5 f:3/3 p:4/4")
    check(ok, total, "emit.more.groupmapreduce", show(words.groupMapReduce(_.take(1))(_ => 1)(_ + _)), "a=1,f=2,p=2")
    check(ok, total, "emit.more.distinctby", words.distinctBy(_.length).mkString(","), "pear,fig,apple")
    check(ok, total, "emit.more.sorted.reverse", line(List(3, 1, 2).sorted(Ordering[Int].reverse)), "3,2,1")
    check(ok, total, "emit.more.sortby.reverse", words.sortBy(_.length)(Ordering.Int.reverse).mkString(","), "apple,pear,plum,fig,fig")
    check(ok, total, "emit.more.min.by", words.min(Ordering.by((w: String) => w.length)) + " " + words.max(Ordering.by((w: String) => w.length)), "fig apple")
  }

  def seqs(ok: Box, total: Box): Unit = {
    val xs = List(1, 2, 3, 4, 5)
    val none = List.empty[Int]
    check(ok, total, "emit.more.takeright", line(xs.takeRight(2)) + "|" + line(xs.takeRight(-1)) + "|" + line(xs.takeRight(9)), "4,5||1,2,3,4,5")
    val (a, b) = xs.splitAt(2)
    val (c, d) = xs.splitAt(9)
    check(ok, total, "emit.more.splitat", line(a) + "|" + line(b) + "|" + line(c) + "|" + line(d), "1,2|3,4,5|1,2,3,4,5|")
    val (e, f) = xs.span(_ < 3)
    val (g, h) = xs.span(_ > 3)
    check(ok, total, "emit.more.span", line(e) + "|" + line(f) + "|" + line(g) + "|" + line(h), "1,2|3,4,5||1,2,3,4,5")
    check(ok, total, "emit.more.grouped", xs.grouped(2).map(_.mkString(".")).toList.mkString("|"), "1.2|3.4|5")
    check(ok, total, "emit.more.sliding", xs.sliding(2).map(_.mkString(".")).toList.mkString("|") + " " + xs.sliding(2, 3).map(_.mkString(".")).toList.mkString("|") + " " + List(1).sliding(2).map(_.mkString(".")).toList.mkString("|"), "1.2|2.3|3.4|4.5 1.2|4.5 1")
    check(ok, total, "emit.more.diff", line(List(1, 1, 2, 3).diff(List(1, 3))) + " " + line(List(1, 1, 2, 3).intersect(List(1, 3, 1))), "1,2 1,1,3")
    check(ok, total, "emit.more.scan", line(xs.scanLeft(0)(_ + _)) + " " + xs.foldRight("")((n, s) => n.toString + s), "0,1,3,6,10,15 12345")
    check(ok, total, "emit.more.reduceoption", xs.reduceOption(_ + _).getOrElse(0).toString + " " + none.reduceOption(_ + _).isEmpty.toString, "15 true")
    check(ok, total, "emit.more.zipall", List(1, 2, 3).zipAll(List(9), 0, 7).map((p, q) => p.toString + q.toString).mkString(",") + " " + List(1).zipAll(List(8, 9), 0, 7).map((p, q) => p.toString + q.toString).mkString(","), "19,27,37 18,09")
    check(ok, total, "emit.more.padto", line(Vector(1).padTo(3, 0)) + " " + line(xs.padTo(3, 0)), "1,0,0 1,2,3,4,5")
    check(ok, total, "emit.more.slices", xs.indexOfSlice(List(3, 4)).toString + " " + xs.indexOfSlice(List(9)).toString + " " + xs.containsSlice(List(2, 4)).toString + " " + xs.startsWith(List(1, 2)).toString + " " + xs.endsWith(List(4, 5)).toString, "2 -1 false true true")
    check(ok, total, "emit.more.mkstring", xs.mkString("[", ",", "]") + none.mkString("[", ",", "]"), "[1,2,3,4,5][]")
    val (ns, ss) = List(1 -> "a", 2 -> "b").unzip
    check(ok, total, "emit.more.unzip", line(ns) + "|" + ss.mkString(","), "1,2|a,b")
    check(ok, total, "emit.more.sizeis", (xs.sizeIs > 3).toString + " " + (xs.sizeIs == 5).toString + " " + (none.sizeIs > 0).toString, "true true false")
    val grid = Array.ofDim[Int](2, 3)
    grid(1)(2) = 5
    check(ok, total, "emit.more.ofdim", grid(0).mkString(",") + "|" + grid(1).mkString(","), "0,0,0|0,0,5")
    check(ok, total, "emit.more.array", Array.fill(2)(7).mkString(",") + " " + Array.tabulate(3)(i => i * 2).mkString(","), "7,7 0,2,4")
    check(ok, total, "emit.more.lazylist", LazyList.from(3).map(_ * 2).find(_ > 9).getOrElse(0).toString + " " + LazyList.from(1).takeWhile(_ < 4).mkString(","), "10 1,2,3")
  }

  def sets(ok: Box, total: Box): Unit = {
    val s = Set(1, 2, 3)
    check(ok, total, "emit.more.set.equals", (s == Set(3, 2, 1)).toString + " " + (s == Set(1, 2)).toString + " " + (s != Set(1, 2, 4)).toString, "true false true")
    check(ok, total, "emit.more.set.map", s.map(_ % 2).size.toString, "2")
    check(ok, total, "emit.more.set.subset", Set(2, 1).subsetOf(s).toString + " " + s.subsetOf(Set(1)).toString, "true false")
  }

  def maps(ok: Box, total: Box): Unit = {
    val m = Map("a" -> 1, "b" -> 2, "c" -> 3)
    check(ok, total, "emit.more.map.collect", m.collect { case (k, v) if v > 1 => k }.toList.sorted.mkString(",") + " " + show(m.collect { case (k, v) if v > 1 => k -> v * 10 }), "b,c b=20,c=30")
    check(ok, total, "emit.more.map.collectfirst", m.collectFirst { case (k, 2) => k }.getOrElse("-"), "b")
    check(ok, total, "emit.more.map.view", show(m.view.mapValues(_ + 1).toMap) + " " + show(m.view.filterKeys(_ != "a").toMap), "a=2,b=3,c=4 b=2,c=3")
    check(ok, total, "emit.more.map.transform", show(m.transform((k, v) => if (k == "a") 0 else v)), "a=0,b=2,c=3")
    check(ok, total, "emit.more.map.fold", m.foldLeft(0)((n, t) => n + t._2).toString, "6")
    val (big, small) = m.partition(_._2 > 1)
    check(ok, total, "emit.more.map.partition", show(big) + "|" + show(small), "b=2,c=3|a=1")
    val odd = m.groupBy(_._2 % 2)
    check(ok, total, "emit.more.map.groupby", show(odd(1)) + "|" + show(odd(0)), "a=1,c=3|b=2")
  }

  def eithers(ok: Box, total: Box): Unit = {
    def side(e: Either[String, Int]): String = e.fold(l => "L" + l, r => "R" + r.toString)
    check(ok, total, "emit.more.cond", side(Either.cond(total.n > 0, 1, "no")) + side(Either.cond(total.n < 0, 1, "no")), "R1Lno")
    val bad = Try[Int](throw new RuntimeException("boom"))
    check(ok, total, "emit.more.try", Try(5).get.toString + " " + Try(1).toEither.isRight.toString + " " + bad.toEither.isLeft.toString + " " + bad.recover { case _: RuntimeException => 9 }.getOrElse(0).toString, "5 true true 9")
    check(ok, total, "emit.more.require", Try(require(total.n < 0, "why")).fold(e => e.getMessage, _ => "ok") + " " + Try(require(total.n > 0, "why")).fold(e => e.getMessage, _ => "ok"), "requirement failed: why ok")
    val caught = try { if (total.n > 0) throw new RuntimeException("boom") else "" } catch { case NonFatal(e) => e.getMessage }
    check(ok, total, "emit.more.nonfatal", caught, "boom")
  }

  def values(ok: Box, total: Box): Unit = {
    val t = (1, "a", true)
    check(ok, total, "emit.more.tuple.copy", { val u = t.copy(_2 = "b"); u._1.toString + u._2 + u._3.toString + t._2 }, "1btruea")
    check(ok, total, "emit.more.tuple.swap", { val u = (1, "a").swap; u._1 + u._2.toString }, "a1")
    val wide = (1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
    check(ok, total, "emit.more.tuple.wide", (wide._1 + wide._12).toString, "13")
    val add = (a: Int, b: Int) => a + b
    val sub = (a: Int, b: Int) => a - b
    check(ok, total, "emit.more.tupled", List((1, 2), (3, 4)).map(add.tupled).mkString(","), "3,7")
    check(ok, total, "emit.more.function.chosen", (if (total.n > 0) add else sub)(5, 3).toString, "8")
    val half: PartialFunction[Int, Int] = { case n if n % 2 == 0 => n / 2 }
    check(ok, total, "emit.more.partial", half.isDefinedAt(4).toString + " " + half.isDefinedAt(3).toString + " " + half(8).toString + " " + List(1, 2, 4).collect(half).mkString(",") + " " + half.applyOrElse(3, (n: Int) => -n).toString, "true false 4 1,2 -3")
    val whole = locally { val a = 2; a * 3 }
    check(ok, total, "emit.more.locally", whole.toString, "6")
    Gauge.level = 4
    Gauge.raise()
    check(ok, total, "emit.more.setter", Gauge.level.toString, "18")
    val made = new Spaced(3)
    val plain = new Spaced("x", 2)
    check(ok, total, "emit.more.constructor", made.text + made.wide.toString + plain.text + plain.wide.toString, "n n n 3x2")
  }

  def patterns(ok: Box, total: Box): Unit = {
    def shape(l: List[Int]): String = l match {
      case List(a) => "one" + a.toString
      case List(_, b) => "two" + b.toString
      case a +: rest => "many" + a.toString + rest.size.toString
      case _ => "none"
    }
    check(ok, total, "emit.more.pattern.list", shape(List(7)) + " " + shape(List(1, 2)) + " " + shape(List(4, 2, 3)) + " " + shape(Nil), "one7 two2 many42 none")
    check(ok, total, "emit.more.pattern.last", List(1, 2, 3) match { case front :+ z => front.size.toString + z.toString; case _ => "-" }, "23")
    def halved(n: Int): Int = n match { case Even(h) => h; case other => -other }
    check(ok, total, "emit.more.pattern.own", halved(8).toString + " " + halved(3).toString, "4 -3")
  }

  def futures(ok: Box, total: Box): Unit = {
    val p = Promise[Int]()
    val seen = new Box(0)
    p.future.flatMap(n => Future.successful(n * 2))(using ExecutionContext.parasitic).foreach(n => seen.n = n)(using ExecutionContext.parasitic)
    val first = p.trySuccess(5)
    val second = p.trySuccess(6)
    check(ok, total, "emit.more.future", seen.n.toString + " " + first.toString + " " + second.toString, "10 true false")
    val failed = new Box(0)
    Future.failed[Int](new RuntimeException("x")).onComplete(t => if (t.isFailure) failed.n = 1)(using ExecutionContext.parasitic)
    check(ok, total, "emit.more.future.failed", failed.n.toString, "1")
  }
}
