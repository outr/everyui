package reactifytest

/** A class written in a class, which reads the instance it is of: made in the outer, in a lambda of it, of a named
  * instance from outside, extended, made in another class's method, and around classes of its own. A pin of a tab group took
  * itself for the groups it was in, and nothing said so. */
object Members {
  import ReactifySuite.check

  trait Shown { def shown: String }

  class Groups(val name: String, seen: Log) {
    var size: Int = 2
    def toggle(key: String): Unit = { size = size + 1; seen.add(name + " toggles " + key) }

    /** A mixin of its own. */
    trait Named {
      def key: String
      def title: String = name + "." + key + " of " + size.toString
    }
    class Pin(val key: String, start: Boolean) extends Named {
      var on: Boolean = start
      private val hint = new Shown { def shown: String = (if (on && size > 1) "hint " else "none ") + key + " in " + name }
      val press: () => Unit = () => { on = !on; toggle(key) }
      def words: String = hint.shown
      /** One deeper, which reads both. */
      class Mark(n: Int) {
        def text: String = name + "/" + key + "/" + (n + size).toString
        def again: Mark = new Mark(n + 1)
      }
      def mark(n: Int): Mark = new Mark(n)
    }
    /** Its parent's outer and its own are one. */
    final class Bold(key: String) extends Pin(key, true) {
      override def title: String = "*" + super.title + "*" + name
    }
    final case class Row(at: Int) { def place: String = name + at.toString }
    /** One that reads nothing of it. */
    class Plain(val n: Int) { def twice: Int = n * 2 }
    object all {
      private var pins: List[Pin] = Nil
      class Count(from: Int) { def now: Int = from + pins.size + size }
      def add(key: String): Pin = { val p = new Pin(key, false); pins = pins :+ p; p }
      def count: Int = new Count(10).now
    }
    def pin(key: String): Pin = new Pin(key, true)
    def pinned(keys: List[String]): List[Pin] = keys.map(k => new Pin(k, false))
    def bold(key: String): Pin = new Bold(key)
    def row(n: Int): Row = Row(n).copy(at = n + 1)
    def plain: Plain = new Plain(size)
  }

  /** Makes a pin of other groups, with a body of its own. */
  class Other(val name: String, val groups: Groups) {
    def made(): groups.Pin = new groups.Pin("far", true) {
      override def title: String = super.title + " by " + Other.this.name
    }
  }

  def run(ok: Box, total: Box): Unit = {
    val seen = new Log(Nil)
    val a = new Groups("a", seen)
    val b = new Groups("b", seen)
    val pin = a.pin("one")
    check(ok, total, "emit.member.class", pin.words + ", " + b.pinned(List("x", "y")).map(_.words).mkString(", "), "hint one in a, none x in b, none y in b")
    pin.press()
    pin.press()
    b.pin("two").press()
    check(ok, total, "emit.member.calls", seen.show() + " " + a.size.toString + " " + b.size.toString + " " + pin.on.toString, "a toggles one,a toggles one,b toggles two 4 3 true")
    val outside = new b.Pin("out", true)
    check(ok, total, "emit.member.outside", outside.words + " " + outside.title, "hint out in b b.out of 3")
    check(ok, total, "emit.member.subclass", a.bold("k").title + " " + a.bold("k").words, "*a.k of 4*a hint k in a")
    val far = new Other("z", b).made()
    check(ok, total, "emit.member.other", far.title + " " + far.words, "b.far of 3 by z hint far in b")
    check(ok, total, "emit.member.deeper", a.pin("p").mark(1).again.text + " " + new outside.Mark(5).text, "a/p/6 b/out/8")
    a.all.add("q")
    a.all.add("r")
    check(ok, total, "emit.member.object", a.all.count.toString + " " + b.all.count.toString, "16 13")
    check(ok, total, "emit.member.case", a.row(3).place + " " + (a.row(3) == a.row(3)).toString + " " + b.Row(9).place + " " + a.plain.twice.toString, "a4 true b9 8")
  }
}
