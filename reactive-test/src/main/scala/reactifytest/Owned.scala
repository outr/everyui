package reactifytest

import scala.concurrent.{ExecutionContext, Future, Promise}

/** What an app of two hundred thousand lines had that no gap named: an object in a class that reads the class's
  * instance, a function of a context parameter, a constructor's parameter named like its parent's private method, and the
  * last of the library's calls it makes. */
object Owned {
  import ReactifySuite.check

  /** A screen whose objects are its own: one made for each, which reads it, writes it and names another. */
  class Desk(val title: String) {
    private var opened: List[String] = Nil
    private object tabs {
      var changes: Int = 0
      private def is(next: List[String]): Unit = if (next != opened) {
        opened = next
        changes = changes + 1
      }
      def count_=(n: Int): Unit = is(opened.take(n))
      def count: Int = opened.size
      def +=(tab: String): Unit = is(opened :+ tab)
      def -=(tab: String): Unit = is(opened.filterNot(_ == tab))
      def seed(all: List[String]): Unit = is(all.map(t => title + "/" + t))
    }
    object words {
      private val kept = new Box(0)
      def said(): String = {
        kept.n = kept.n + 1
        tabs.count.toString + " in " + title + " " + kept.n.toString
      }
    }
    def work(): String = {
      tabs.seed(List("a", "b"))
      tabs += "c"
      tabs += "d"
      tabs -= "c"
      tabs.count = 2
      opened.mkString(",") + " " + tabs.changes.toString
    }
  }

  final class Batch(val id: Int)
  /** What is done in one, given it without being told. */
  def batch(f: Batch ?=> String): String = {
    given b: Batch = new Batch(7)
    f
  }
  def inside(using b: Batch): String = "batch " + b.id.toString

  class Base(val name: String) {
    private def sized(): String = "sized " + name
    def told: String = sized()
  }
  /** Its parameter is named like a private method of its parent, which neither sees. */
  class Row(val sized: Set[Int]) extends Base("row")

  final case class Options(size: Option[Int], wrap: Option[Boolean], note: String) {
    /** These with the other's set over them, field by field. */
    def over(other: Options): Options = {
      val merged = productIterator.zip(other.productIterator).map {
        case (_, theirs) => theirs
      }.toArray
      summon[scala.deriving.Mirror.ProductOf[Options]].fromProduct(Tuple.fromArray(merged.asInstanceOf[Array[Object]]))
        .copy(size = other.size.orElse(size), wrap = other.wrap.orElse(wrap))
    }
  }

  given inline_ : ExecutionContext = ExecutionContext.parasitic

  def objects(ok: Box, total: Box): Unit = {
    val one = new Desk("one")
    val two = new Desk("two")
    check(ok, total, "emit.owned.object", one.work(), "one/a,one/b 5")
    check(ok, total, "emit.owned.object.each", one.words.said() + ", " + two.words.said() + ", " + one.words.said(), "2 in one 1, 0 in two 1, 2 in one 2")
    check(ok, total, "emit.owned.context", batch(inside) + " " + batch("n" + summon[Batch].id.toString), "batch 7 n7")
    val row = new Row(Set(1, 2))
    check(ok, total, "emit.owned.parameter", row.told + " " + row.sized.size.toString + " " + row.sized.contains(2).toString, "sized row 2 true")
  }

  def library(ok: Box, total: Box): Unit = {
    val none: Option[Int] = scala.None
    val found = List(3, 4).find(_ > 3)
    check(ok, total, "emit.owned.none", none.isEmpty.toString + " " + (!none.nonEmpty).toString + " " + (!found.nonEmpty).toString + " " + (!(!found.isDefined)).toString, "true true false true")
    val text = new StringBuilder("one\ntwo\nthree")
    check(ok, total, "emit.owned.builder", text.indexOf("\n", 4).toString + " " + text.indexOf("\n", 8).toString + " " + text.lastIndexOf("\n", 6).toString + " " + text.indexOf("o", -3).toString, "7 -1 3 0")
    check(ok, total, "emit.owned.chars", "aZ~".toCharArray.map(_.toByte).mkString(","), "97,90,126")
    val mine = Options(Some(1), Some(true), "mine").over(Options(None, Some(false), "theirs"))
    check(ok, total, "emit.owned.mirror", mine.size.getOrElse(0).toString + " " + mine.wrap.getOrElse(true).toString + " " + mine.note, "1 false theirs")
    val seen = new Log(Nil)
    val late = Promise[Int]()
    val given_ = Promise[Int]()
    given_.completeWith(late.future)
    given_.future.foreach(n => seen.add("got " + n.toString))
    late.success(4)
    given_.completeWith(Future.successful(5))
    given_.future.foreach(n => seen.add("still " + n.toString))
    val broken = Promise[Int]()
    broken.completeWith(Future.failed(new RuntimeException("gone")))
    broken.future.failed.foreach(t => seen.add(t.getMessage))
    late.future.failed.onComplete(t => seen.add("failed " + t.isFailure.toString))
    check(ok, total, "emit.owned.futures", seen.show(), "got 4,still 4,gone,failed true")
  }
}
