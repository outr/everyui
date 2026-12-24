import java.io.{File, PrintWriter}

/** The tests of the JVM's specs named after the first argument, in it a line each, the spec, a tab and the test, in the
  * spec's order: what a spec too long for one shard is split by (tools/full/plan.awk). */
object SpecNames {
  def main(args: Array[String]): Unit = {
    val to = new PrintWriter(new File(args.head), "UTF-8")
    args.tail.foreach { suite =>
      val spec = Class.forName(suite).getDeclaredConstructor().newInstance()
      val names = spec.getClass.getMethod("testNames").invoke(spec).asInstanceOf[scala.collection.immutable.Set[String]]
      names.foreach(n => to.println(suite + "\t" + n))
    }
    to.close()
    System.exit(0)
  }
}
