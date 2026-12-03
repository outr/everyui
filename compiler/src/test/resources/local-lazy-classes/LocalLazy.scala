package probe3

trait Shape {
  def area: Int
  def name: String = "shape"
}

abstract class Base(val tag: String) {
  def describe(): String = tag + ":" + body()
  def body(): String
}

/** Local lazy vals worked out where they are first read, and classes with names of their own made in methods: `LL
  * <label> <value>` lines, the JVM's the golden the emitted program's are held to. */
object LocalLazy {
  var log: List[String] = Nil

  def out(label: String, v: Any): Unit = println("LL " + label + " " + v)

  def note(s: String): Unit = log = log :+ s

  // a lazy val never read: its initialiser never runs
  def lazyNeverRead(): Unit = {
    log = Nil
    lazy val k = {
      note("k")
      1
    }
    note("end")
    out("lazy.never", log.mkString(","))
  }

  // read twice: worked out once, at the first read, not where it stands
  def lazyReadTwice(): Unit = {
    log = Nil
    var runs = 0
    lazy val k = {
      runs += 1
      note("k")
      40
    }
    note("before")
    val a = k
    note("between")
    val b = k
    out("lazy.twice", (a + b).toString + " runs=" + runs + " " + log.mkString(","))
  }

  // side effects whose order matters: a lazy val reading another, and a var changed after they stand
  def lazyOrder(): Unit = {
    log = Nil
    var n = 1
    lazy val a = {
      note("a" + n)
      n * 10
    }
    lazy val b = {
      note("b" + n)
      a + n
    }
    n = 5
    note("start")
    val first = b
    n = 7
    val second = b + a
    out("lazy.order", first.toString + "/" + second + " " + log.mkString(","))
  }

  // captured by a closure, read by it first; and by a local def, and by an anonymous class
  def lazyCaptured(): Unit = {
    log = Nil
    var n = 2
    lazy val k = {
      note("k" + n)
      n * 3
    }
    val f = () => k + 1
    def g(): Int = k * 2
    val s = new Shape {
      def area: Int = k
    }
    n = 4
    out("lazy.closure", f().toString + "/" + g() + "/" + s.area + " " + log.mkString(","))
  }

  // a lazy val that throws is tried again on its next read
  def lazyRetry(): Unit = {
    var tries = 0
    lazy val k: Int = {
      tries += 1
      if (tries < 2) throw new IllegalStateException("not yet")
      tries * 100
    }
    val first = try k catch case _: IllegalStateException => -1
    out("lazy.retry", first.toString + "/" + k + "/" + k + " tries=" + tries)
  }

  // a lazy val read by a lambda made before it, through a list
  def lazyInLambda(): Unit = {
    log = Nil
    lazy val base = {
      note("base")
      100
    }
    val xs = List(1, 2, 3).map(i => base + i)
    out("lazy.lambda", xs.mkString(",") + " " + log.mkString(","))
  }

  // a lazy val holding a function, which names itself
  def lazySelf(): Unit = {
    var count = 0
    lazy val tick: Int => Unit = (i: Int) => {
      count += 1
      if (i > 0) tick(i - 1)
    }
    tick(3)
    out("lazy.self", count)
  }

  // a named local class: constructor parameters, a field, methods, a captured var it changes
  def classBasic(): Unit = {
    var total = 0
    class Counter(start: Int, val step: Int) {
      var current: Int = start
      val label: String = "c" + start
      def bump(): Unit = {
        current += step
        total += step
      }
      def read: Int = current
    }
    val c = new Counter(10, 3)
    c.bump()
    c.bump()
    val d = new Counter(1, 1)
    d.bump()
    total += 100
    out("class.basic", c.read.toString + "/" + c.step + "/" + c.label + "/" + d.read + "/" + total)
  }

  // extending a trait, used as a value of the trait, in a list
  def classTrait(): Unit = {
    val scale = 2
    class Square(side: Int) extends Shape {
      def area: Int = side * side * scale
      override def name: String = "square" + side
    }
    val shapes: List[Shape] = List(new Square(1), new Square(3))
    out("class.trait", shapes.map(s => s.name + "=" + s.area).mkString(","))
  }

  // extending a class with constructor arguments, which read a local
  def classExtends(): Unit = {
    val prefix = "p"
    var calls = 0
    class Leaf(n: Int) extends Base(prefix + n) {
      def body(): String = {
        calls += 1
        "leaf" + n
      }
    }
    val l = new Leaf(7)
    out("class.extends", l.describe() + "/" + l.tag + "/" + calls)
  }

  // made inside a lambda, a local def and another local class; a local class extending another
  def classNested(): Unit = {
    var n = 0
    class Bumper(by: Int) {
      def bump(): Unit = n += by
    }
    class Twice(by: Int) extends Bumper(by) {
      def twice(): Unit = {
        bump()
        bump()
      }
    }
    class Maker {
      def make(by: Int): Bumper = new Bumper(by)
    }
    def viaDef(by: Int): Bumper = new Bumper(by)
    List(1, 2).foreach(i => new Bumper(i).bump())
    viaDef(10).bump()
    new Maker().make(100).bump()
    new Twice(1000).twice()
    // an anonymous class extending one
    new Bumper(10000) {
      override def bump(): Unit = {
        super.bump()
        n += 1
      }
    }.bump()
    out("class.nested", n)
  }

  // a recursive local class, that makes one of its own in its method
  def classRecursive(): Unit = {
    var made = 0
    class Node(depth: Int) {
      made += 1
      val child: Option[Node] = if (depth > 0) Some(new Node(depth - 1)) else None
      def size: Int = 1 + child.map(_.size).getOrElse(0)
    }
    out("class.recursive", new Node(3).size.toString + "/" + made)
  }

  // returned out of the method that made it and used later, its captured var still shared
  def classReturned(): Shape = {
    var hits = 0
    class Hit extends Shape {
      def area: Int = {
        hits += 1
        hits
      }
    }
    new Hit
  }

  // a local class in a class's method, reading the instance's field and the method's local
  class Holder(val base: Int) {
    def run(k: Int): Int = {
      class Adder {
        def add(x: Int): Int = x + base + k
      }
      new Adder().add(1)
    }
  }

  // a type test against a local class
  def classMatch(): Unit = {
    class Tagged(val t: String)
    val xs: List[Any] = List(new Tagged("x"), "y", new Tagged("z"))
    out("class.match", xs.map {
      case tg: Tagged => "T" + tg.t
      case other      => "O" + other
    }.mkString(","))
  }

  // a lazy val read by a local class
  def lazyInClass(): Unit = {
    log = Nil
    lazy val k = {
      note("k")
      9
    }
    class Reader {
      def read: Int = k + 1
    }
    val r = new Reader
    note("made")
    out("lazy.class", r.read.toString + "/" + r.read + " " + log.mkString(","))
  }

  // a local case class: made by its companion, compared, copied and taken apart
  def classCase(): Unit = {
    val base = 1
    case class P(x: Int, y: Int) {
      def sum: Int = x + y + base
    }
    val p = P(1, 2)
    val q = p.copy(y = 5)
    val parts = q match {
      case P(a, b) => a.toString + "-" + b
    }
    out("class.case", p.sum.toString + "/" + q.sum + "/" + (p == P(1, 2)) + "/" + parts + "/" + p)
  }

  // a local object, made when first named
  def localObject(): Unit = {
    log = Nil
    object Once {
      note("once")
      val v = 5
    }
    note("before")
    out("local.object", (Once.v + Once.v).toString + " " + log.mkString(","))
  }

  def run(): Unit = {
    lazyNeverRead()
    lazyReadTwice()
    lazyOrder()
    lazyCaptured()
    lazyRetry()
    lazyInLambda()
    lazySelf()
    classBasic()
    classTrait()
    classExtends()
    classNested()
    classRecursive()
    val h = classReturned()
    h.area
    h.area
    out("class.returned", h.area)
    out("class.holder", new Holder(20).run(300))
    classMatch()
    lazyInClass()
    classCase()
    localObject()
    println("LL done")
  }
}

@main def localLazyMain(): Unit = LocalLazy.run()
