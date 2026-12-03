package probe

trait Counter {
  def bump(): Unit
  def read: Int
}

trait Sink {
  def put(s: String): Unit
}

/** Local vars changed from what captures them (an anonymous class, a lambda, a local def, a by-name
  * argument, a lazy val) and read where they were made, and changed there and read by what captured them: `CV <label>
  * <value>` lines, the JVM's the golden the emitted program's are held to. */
object Captured {
  def out(label: String, v: Any): Unit = println("CV " + label + " " + v)

  def twice(f: => Unit): Unit = {
    f
    f
  }

  // an anonymous class in a val's initialiser in the object's body
  val inField: Int = {
    var n = 0
    val s = new Sink {
      def put(x: String): Unit = n += 7
    }
    s.put("")
    s.put("")
    n
  }

  def anonInBody(): Unit = {
    var n = 0
    new Sink {
      def put(s: String): Unit = n += s.length
    }.put("abc")
    out("anon.body", n)
  }

  def anonAsVal(): Unit = {
    var s = ""
    val sink = new Sink {
      def put(x: String): Unit = s = s + x
    }
    sink.put("a")
    sink.put("b")
    out("anon.val", s)
  }

  def anonShared(): Unit = {
    var n = 1
    val c = new Counter {
      def bump(): Unit = n += 1
      def read: Int = n
    }
    n = 10
    c.bump()
    out("anon.shared", n.toString + "/" + c.read)
  }

  def anonInLambda(): Unit = {
    var n = 0
    List(1, 2, 3).foreach { i =>
      new Sink {
        def put(s: String): Unit = n += i
      }.put("")
    }
    out("anon.lambda", n)
  }

  def lambdaInAnon(): Unit = {
    var n = 0
    val c = new Counter {
      def bump(): Unit = List(1, 2).foreach(i => n += i)
      def read: Int = n
    }
    c.bump()
    c.bump()
    out("lambda.anon", n)
  }

  def anonNested(): Unit = {
    var n = 0
    val outer = new Counter {
      def bump(): Unit = new Sink {
        def put(s: String): Unit = n += 1
      }.put("")
      def read: Int = n
    }
    outer.bump()
    outer.bump()
    out("anon.nested", n.toString + "/" + outer.read)
  }

  def anonList(): Unit = {
    var xs: List[Int] = Nil
    val s = new Sink {
      def put(x: String): Unit = xs = x.length :: xs
    }
    s.put("ab")
    s.put("c")
    out("anon.list", xs.mkString(","))
  }

  def anonDouble(): Unit = {
    var d = 0.5
    val c = new Counter {
      def bump(): Unit = d = d * 2
      def read: Int = (d * 10).toInt
    }
    c.bump()
    c.bump()
    out("anon.double", c.read.toString + "/" + (d * 10).toInt)
  }

  def lambda(): Unit = {
    var n = 0
    val f = () => n += 2
    f()
    f()
    out("lambda", n)
  }

  def lambdaReads(): Unit = {
    var n = 0
    val f = () => n
    n = 9
    out("lambda.reads", f())
  }

  def localDef(): Unit = {
    var n = 0
    def inc(): Unit = n += 3
    inc()
    inc()
    out("local.def", n)
  }

  def byName(): Unit = {
    var n = 0
    twice(n += 4)
    out("by.name", n)
  }

  def lazyLocal(): Unit = {
    var n = 0
    lazy val k = {
      n += 1
      n
    }
    out("lazy", (k + k + n).toString)
  }

  // made in one call, changed and read through what was made
  def maker(): Counter = {
    var n = 100
    new Counter {
      def bump(): Unit = n += 1
      def read: Int = n
    }
  }

  def run(): Unit = {
    out("anon.field", inField)
    anonInBody()
    anonAsVal()
    anonShared()
    anonInLambda()
    lambdaInAnon()
    anonNested()
    anonList()
    anonDouble()
    lambda()
    lambdaReads()
    localDef()
    byName()
    lazyLocal()
    val m = maker()
    m.bump()
    m.bump()
    out("anon.made", m.read)
    println("CV done")
  }
}

@main def capturedMain(): Unit = Captured.run()
