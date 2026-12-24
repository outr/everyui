import java.io.File

/** The example's demos walked (QtSmoke) by a shard of its own (tools/full/shard.sh), as qt/qtSmoke and qtJvm/qtSmoke
  * walk them: `SmokeShard <the build's root> <out> <events: SpecRun> <the app's command...>`. */
object SmokeShard {
  def main(args: Array[String]): Unit = {
    val events = new java.io.PrintWriter(new File(args(2)), "UTF-8")
    val began = System.nanoTime()
    val failed = QtSmoke.walk(args.drop(3).toSeq, new File(args(0)), new File(args(1)), println(_)).toSet
    QtSmoke.demos.foreach(d => events.println(Seq("test", "smoke", if (failed(d)) "Failure" else "Success", "-1", d, "")
      .mkString("\t")))
    events.println(Seq("suite", "smoke", "done", ((System.nanoTime() - began) / 1000000L).toString).mkString("\t"))
    events.close()
    System.exit(if (failed.isEmpty) 0 else 1)
  }
}
