package reactifytest

import scala.collection.mutable

/** Scala's collections that change in place, their builders, and iterators: what a name for one sees of a change made
  * through another, what was taken from one before it changed, the order they keep, and an iterator read only as far as it
  * is asked. */
object MutableCollections {
  import ReactifySuite.check

  /** (a key and a value of its own class, compared by its fields) */
  case class Spot(x: Int, y: Int)

  private def show(m: mutable.LinkedHashMap[String, Int]): String = m.toList.map(t => t._1 + "=" + t._2).mkString(",")
  private def odd(n: Int): Option[Int] = if (n % 2 == 1) Some(n) else None

  def maps(ok: Box, total: Box): Unit = {
    val m = mutable.LinkedHashMap.empty[String, Int]
    m("b") = 1
    m += ("a" -> 2)
    m("c") = 3
    m("b") = 9
    check(ok, total, "mut.map.order", show(m), "b=9,a=2,c=3")
    check(ok, total, "mut.map.put", m.put("c", 4).getOrElse(0).toString + " " + m.put("d", 5).isEmpty + " " + show(m), "3 true b=9,a=2,c=4,d=5")
    check(ok, total, "mut.map.get", m.get("b").getOrElse(0).toString + " " + m.get("z").isEmpty + " " + m.getOrElse("z", 7) + " " + m("a") +
      " " + m.contains("a") + " " + m.contains("z"), "9 true 7 2 true false")
    val missing = try { m("z").toString } catch { case _: NoSuchElementException => "missing" }
    check(ok, total, "mut.map.missing", missing, "missing")
    val taken = m.remove("a").getOrElse(0).toString + " " + m.remove("a").isEmpty + " " + m.size
    m -= "z"
    m("a") = 1
    check(ok, total, "mut.map.remove", taken + " " + m.keys.mkString(","), "2 true 3 b,c,d,a")
    val made = new Box(0)
    val first = m.getOrElseUpdate("e", { made.n = made.n + 1; 8 })
    val second = m.getOrElseUpdate("e", { made.n = made.n + 1; 9 })
    check(ok, total, "mut.map.getorelseupdate", first.toString + " " + second + " " + made.n, "8 8 1")
    val other = m
    val kept = m.toMap
    val pairs = m.toList
    m.clear()
    check(ok, total, "mut.map.shared", other.isEmpty.toString + " " + kept.size + " " + kept.getOrElse("c", 0) + " " + pairs.size, "true 5 4 5")
    val evens = mutable.Map(1 -> "a", 2 -> "b", 3 -> "c", 4 -> "d")
    evens.filterInPlace((k, _) => k % 2 == 0)
    evens.mapValuesInPlace((k, v) => v + k)
    check(ok, total, "mut.map.inplace", evens.toList.sortBy(_._1).map(t => t._1.toString + "=" + t._2).mkString(","), "2=b2,4=d4")
    val some = mutable.Map("x" -> 1)
    some ++= List("y" -> 2, "z" -> 3)
    some --= List("x", "q")
    check(ok, total, "mut.map.many", some.keys.toList.sorted.mkString(",") + " " + some.values.sum + " " + some.nonEmpty, "y,z 5 true")
    val big = mutable.LinkedHashMap.empty[String, Int]
    for (i <- 0 until 40) big("k" + i) = i
    for (i <- 0 until 20) big.remove("k" + (i * 2))
    val left = big.size
    big("k0") = 100
    check(ok, total, "mut.map.hashed", left.toString + " " + big("k7") + " " + big.contains("k8") + " " + big("k0") + " " + big.head._1 + " " + big.last._1,
      "20 7 false 100 k1 k0")
    val spots = mutable.HashMap.empty[Spot, Int]
    for (i <- 0 until 20) spots(Spot(i, i + 1)) = i
    val byPair = mutable.Map((1, "a") -> 5)
    byPair((1, "a")) += 1
    check(ok, total, "mut.map.keys", spots.get(Spot(12, 13)).getOrElse(-1).toString + " " + spots.contains(Spot(13, 12)) + " " + byPair((1, "a")), "12 false 6")
    val few = big.filter(_._2 > 36)
    few("new") = 1
    check(ok, total, "mut.map.filter", show(few) + " " + big.contains("new"), "k37=37,k39=39,k0=100,new=1 false")
    val counts = mutable.Map.empty[String, Int]
    val one = counts.updateWith("a")(n => Some(n.getOrElse(0) + 1)).getOrElse(0)
    val two = counts.updateWith("a")(n => Some(n.getOrElse(0) + 1)).getOrElse(0)
    check(ok, total, "mut.map.updatewith", one.toString + " " + two + " " + counts.updateWith("a")(_ => None).isEmpty + " " + counts.size, "1 2 true 0")
  }

  def sets(ok: Box, total: Box): Unit = {
    val s = mutable.LinkedHashSet.empty[Int]
    val added = s.add(3).toString + " " + s.add(3)
    s += 1
    s ++= List(2, 1, 5)
    s -= 1
    check(ok, total, "mut.set.order", added + " " + s.remove(9) + " " + s.remove(2) + " " + s.mkString(","), "true false false true 3,5")
    val other = s
    val kept = s.toSet
    s.clear()
    check(ok, total, "mut.set.shared", other.isEmpty.toString + " " + kept.size + " " + kept.contains(3), "true 2 true")
    val big = mutable.Set.empty[Int]
    for (i <- 0 until 50) big += i * 3
    val had = big.contains(147).toString + " " + big.contains(1) + " " + big(3)
    big.filterInPlace(_ % 2 == 0)
    big --= List(0, 6, 7)
    check(ok, total, "mut.set.hashed", had + " " + big.size + " " + big.contains(3) + " " + big.contains(12), "true false true 23 false true")
    val from = mutable.Set("a", "b", "a")
    check(ok, total, "mut.set.made", from.size.toString + " " + (from ++ List("c")).size + " " + from.size, "2 3 2")
  }

  def sequences(ok: Box, total: Box): Unit = {
    val b = mutable.ListBuffer.empty[Int]
    b += 1
    b ++= List(2, 3)
    0 +=: b
    b.insert(2, 9)
    val before = b.mkString(",")
    val taken = b.remove(2)
    b -= 0
    b(0) = 7
    val kept = b.toList
    b.clear()
    check(ok, total, "mut.buffer", before + " " + taken + " " + kept.mkString(",") + " " + b.size, "0,1,9,2,3 9 7,2,3 0")
    val outside = try { b.remove(0).toString } catch { case _: IndexOutOfBoundsException => "outside" }
    check(ok, total, "mut.buffer.outside", outside, "outside")
    val a = mutable.ArrayBuffer(1, 2, 3, 4, 5, 6)
    a.filterInPlace(_ % 3 != 0)
    a.remove(1, 2)
    a.insertAll(1, List(8, 9))
    a.prependAll(List(0))
    check(ok, total, "mut.arraybuffer", a.mkString(",") + " " + a.map(_ * 2).mkString(","), "0,1,8,9,5 0,2,16,18,10")
    val q = mutable.Queue.empty[String]
    q.enqueue("a")
    q.enqueue("b")
    val front = q.dequeue()
    val stack = mutable.Stack.empty[Int]
    stack.push(1)
    stack.push(2)
    stack.push(3)
    check(ok, total, "mut.queue.stack", front + " " + q.size + " " + stack.pop() + " " + stack.mkString(","), "a 1 3 2,1")
    val v = Vector.newBuilder[Int]
    v += 1
    v ++= List(2, 3)
    val three = v.result()
    v += 4
    val m = Map.newBuilder[String, Int]
    m += ("a" -> 1)
    m += ("a" -> 2)
    val s = Set.newBuilder[Int]
    s ++= List(1, 1, 2)
    check(ok, total, "mut.builders", three.size.toString + " " + v.result().mkString(",") + " " + m.result().getOrElse("a", 0) + " " + s.result().size,
      "3 1,2,3,4 2 2")
  }

  def iterators(ok: Box, total: Box): Unit = {
    val it = List(1, 2, 3).iterator
    val read = it.next().toString + " " + it.hasNext + " " + it.next()
    check(ok, total, "iter.next", read + " " + it.nextOption().getOrElse(0) + " " + it.nextOption().isEmpty + " " + it.hasNext, "1 true 2 3 true false")
    val over = try { it.next().toString } catch { case _: NoSuchElementException => "over" }
    check(ok, total, "iter.over", over, "over")
    check(ok, total, "iter.from", Iterator.from(1).map(_ * 3).find(_ > 10).getOrElse(0).toString + " " + Iterator.from(0, 5).drop(2).next(), "12 10")
    check(ok, total, "iter.iterate", Iterator.iterate(1)(_ * 2).takeWhile(_ < 10).toList.mkString(",") + " " +
      Iterator.iterate(1)(_ + 1).filter(_ % 3 == 0).drop(1).take(2).mkString(","), "1,2,4,8 6,9")
    val n = new Box(0)
    val third = Iterator.continually { n.n = n.n + 1; n.n }.dropWhile(_ < 3).next()
    check(ok, total, "iter.continually", third.toString + " " + n.n, "3 3")
    val seen = new Box(0)
    val found = List(1, 2, 3).iterator.map { x => seen.n = seen.n + 1; x }.exists(_ == 2)
    check(ok, total, "iter.lazy", found.toString + " " + seen.n, "true 2")
    check(ok, total, "iter.flatmap", List(1, 2, 3).iterator.flatMap(x => List(x, x * 10)).mkString(",") + " " +
      List(1, 2, 3).iterator.flatMap(x => odd(x)).mkString(",") + " " + List(List(1), Nil, List(2, 3)).iterator.flatMap(x => x).toList.size, "1,10,2,20,3,30 1,3 3")
    check(ok, total, "iter.collect", Vector(1, 2, 3, 4).iterator.collect { case x if x > 2 => x * 2 }.toList.mkString(",") + " " +
      Vector(1, 2, 3, 4).reverseIterator.collectFirst { case x if x < 4 => x }.getOrElse(0), "6,8 3")
    check(ok, total, "iter.zip", List("a", "b").iterator.zipWithIndex.map(t => t._1 + t._2).mkString(",") + " " +
      (List(1, 2).iterator ++ List(3)).toList.mkString(",") + " " + List(1, 2, 1, 3, 2).iterator.distinct.mkString(","), "a0,b1 1,2,3 1,2,3")
    check(ok, total, "iter.scan", List(1, 2, 3).iterator.scanLeft(0)(_ + _).mkString(",") + " " + List(4, 5, 6).iterator.indexWhere(_ == 6) + " " +
      List(4, 5).iterator.forall(_ > 3) + " " + Iterator.empty[Int].isEmpty, "0,1,3,6 2 true true")
    check(ok, total, "iter.maps", Map("a" -> 1).valuesIterator.sum.toString + " " + Map("a" -> 1).iterator.map(_._1).toList.mkString(",") + " " +
      Spot(3, 4).productIterator.map(_.toString).mkString(","), "1 a 3,4")
    check(ok, total, "iter.text", "a1b".iterator.filterNot(_.isDigit).mkString + " " + Iterator(1, 2, 3).foldLeft(0)(_ + _) + " " + Iterator.range(0, 3).toList.size, "ab 6 3")
  }
}
