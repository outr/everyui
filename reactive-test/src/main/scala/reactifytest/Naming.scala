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

  def names(ok: Box, total: Box): Unit = {
    ReactifySuite.check(ok, total, "emit.naming.imported", Till.sold("a") + Till.sold("b"), "[sold][a]1[sold][b]2")
    ReactifySuite.check(ok, total, "emit.naming.bounds", of(Hammer(2)) + "," + of(Rope(3)), "hammer 2,rope 3")
    ReactifySuite.check(ok, total, "emit.naming.pattern", worth(Hammer(2)).toString + worth(Rope(3)).toString, "44")
    ReactifySuite.check(ok, total, "emit.naming.lazy", later(List("ab", "", "c")), "ab-2,none,c-1")
  }
}
