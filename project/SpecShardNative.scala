import scala.scalanative.testinterface.adapter.TestAdapter

import java.io.File

/** A shard of the Scala Native specs (tools/full/shard.sh), the linked test binary run through Scala Native's own
  * adapter with this process's environment, and failed where the binary ends badly after its specs (SpecExit):
  * `SpecShardNative <what: SpecRun.asked> <events: SpecRun> <binary> <a directory of the shard's>`. */
object SpecShardNative {
  def main(args: Array[String]): Unit = {
    val Array(what, events, binary, dir) = args: @unchecked
    val say = (s: String) => println(s)
    val said = scala.scalanative.build.Logger(_ => (), _ => (), say, say, say)
    val (ok, ended) = SpecExit.nativeRun(new File(binary), new File(dir)) { launcher =>
      val adapter = new TestAdapter(TestAdapter.Config().withBinaryFile(launcher).withLogger(said))
      try {
        val framework = adapter.loadFrameworks(List(List("everyui.qt.QtSpecFramework"))).head
          .getOrElse(sys.error("no QtSpecFramework in " + binary))
        new SpecRun(framework, getClass.getClassLoader, new File(events))(SpecRun.asked(new File(what)))
      } finally adapter.close()
    }
    ended.foreach(println)
    System.out.flush()
    System.exit(if (ok && ended.isEmpty) 0 else 1)
  }
}
