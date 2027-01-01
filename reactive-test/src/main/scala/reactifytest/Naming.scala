package reactifytest

/** Names one part of a program shares with another, each meaning its own: what is imported from an object that is an
  * instance of something, overloads told apart by what their type parameters are held to alone, a parameter's name given
  * again by a pattern, and a lazy val read by a def written before it. */
object Naming {
  trait Stock {
    def label(name: String): String = "[" + name + "]"
  }
  object Shelf extends Stock {
    var asked: Int = 0
    def cut(name: String, n: Int = 1, between: String = "-", last: String = ""): String = name * n + between + last
    def lift(name: String)(): String = name + "^"
    def take(name: String): String = { asked += 1; label(name) + asked.toString }
  }
  sealed trait Tool
  final case class Hammer(weight: Int) extends Tool
  final case class Rope(length: Int) extends Tool

  /** An object of no instance, calling what it imports. */
  object Till {
    import Shelf.{label, take}
    def sold(name: String): String = label("sold") + take(name)
  }

  def of[T <: Hammer](h: T): String = "hammer " + h.weight.toString
  def of[T <: Rope](r: T): String = "rope " + r.length.toString

  def worth(t: Tool): Int = t match {
    case Hammer(w) => w * 2
    case t: Rope => t.length + 1
  }

  def later(names: List[String]): String = names.map { n =>
    def said(): String = n + ending
    lazy val ending: String = "-" + n.length.toString
    if (n.isEmpty) "none" else said()
  }.mkString(",")

  /** A value and a method of one name, which Scala tells apart by whether it is given anything. */
  final class Board(start: String) {
    val status: Box = new Box(1)
    lazy val kind: String = "lazy" + kind(2)
    var level: Int = 3
    private def status(n: Int): String = start + (n + status.n).toString
    def kind(n: Int): String = "kind" + n.toString
    def level(by: Int): Int = level * by
    def said: String = status(4) + status.n.toString + kind + level(5).toString + level.toString
  }
  final class Slate(start: String) {
    val status: Box = new Box(1)
    var level: Int = 3
    private def status(n: Int): String = start + (n + status.n).toString
    def level(by: Int): Int = level * by
    def said: String = status(4) + status.n.toString + level(5).toString + level.toString
  }
  class Plank(val name: String) extends Stock {
    def name(n: Int): String = name + n.toString
    private val width: Int = 7
    private def width(by: Int): Int = width * by
    def all: String = name(1) + width(2).toString + width.toString + label(name)
  }

  /** Arguments named past one left out, those before it worked out first, which Scala then holds in vals. */
  def skipped(tall: Boolean): String = {
    val room = 7.5
    def words(text: => String, points: Double = 13.0, muted: Boolean = false, wide: Double = room): String =
      text + points.toInt.toString + muted.toString + (wide * 2).toInt.toString
    words("a", if (tall) 18.0 else 15.0, wide = room + 1) + "|" + words("b", 20.0, wide = room) + "|" +
      words(if (tall) "c" else "d", wide = { val w = room; w * 2 }) + "|" + words(wide = if (tall) 1.0 else 2.0, text = "e") + "|" +
      Shelf.cut("f", if (tall) 2 else 3, last = "z")
  }

  extension (s: String) def twice(n: Int)(): String = s + s + n.toString
  class Peg(val name: String) { def hang(what: String)(): String = name + ":" + what }

  /** A last parameter list that is empty: the arguments of those before it are the call's. */
  def emptyLast(pick: Boolean): String = {
    var chosen = "-"
    def choose(what: String)(): Unit = chosen = what + pick.toString
    def both(a: String)(b: String)(): String = a + b + chosen
    val runs = List("x", "y").map(m => () => choose(m)())
    runs.foreach(_())
    val held: () => Unit = choose("z")
    val before = both("a")("b")()
    held()
    before + both("c")("d")() + Shelf.lift("e")() + "f".twice(2)() + new Peg("g").hang("h")()
  }

  /** An Option of an Option made one: nothing found is nothing, however deep. */
  def flat(asked: Boolean): String = {
    val keys = List("ab", "cd")
    def find(c: String): Option[String] = keys.find(_.startsWith(c))
    def said(o: Option[String]): String = o match { case Some(k) => k; case None => "none" }
    val ordinary = Option.when(asked)(find("a")).flatten
    val missing = Option.when(asked)(find("z")).flatten
    val mapped = Option("z").map(find).flatten
    val chained = said(Option("c").map(find).flatten) + Option.when(asked)(find("z")).flatten.isEmpty.toString
    List(ordinary, missing, mapped).map(said).mkString(",") + "," + chained + Option.unless(asked)(find("z")).flatten.getOrElse("-")
  }

  def names(ok: Box, total: Box): Unit = {
    ReactifySuite.check(ok, total, "emit.naming.imported", Till.sold("a") + Till.sold("b"), "[sold][a]1[sold][b]2")
    ReactifySuite.check(ok, total, "emit.naming.bounds", of(Hammer(2)) + "," + of(Rope(3)), "hammer 2,rope 3")
    ReactifySuite.check(ok, total, "emit.naming.pattern", worth(Hammer(2)).toString + worth(Rope(3)).toString, "44")
    val board = new Board("b")
    ReactifySuite.check(ok, total, "emit.naming.both", board.said + "|" + board.status.n.toString + board.kind(9) + board.level(2).toString, "b51lazykind2153|1kind96")
    val slate = new Slate("s")
    ReactifySuite.check(ok, total, "emit.naming.both.plain", slate.said + "|" + slate.status.n.toString + slate.level(2).toString, "s51153|16")
    val plank = new Plank("p")
    ReactifySuite.check(ok, total, "emit.naming.both.model", plank.all + plank.name + plank.name(3), "p1147[p]pp3")
    ReactifySuite.check(ok, total, "emit.naming.skipped", skipped(true) + "/" + skipped(false),
      "a18false17|b20false15|c13false30|e13false2|ff-z/a15false17|b20false15|d13false30|e13false4|fff-z")
    ReactifySuite.check(ok, total, "emit.naming.emptylast", emptyLast(true), "abytruecdztruee^ff2g:h")
    ReactifySuite.check(ok, total, "emit.naming.flatten", flat(true) + "/" + flat(false), "ab,none,none,cdtrue-/none,none,none,cdtrue-")
    ReactifySuite.check(ok, total, "emit.naming.lazy", later(List("ab", "", "c")), "ab-2,none,c-1")
  }
}
