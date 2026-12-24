import java.io.File

/** A shard of the JVM's specs (tools/full/shard.sh), run in this process as sbt's forked JVM runs them:
  * `SpecShardJvm <what: SpecRun.asked> <events: SpecRun>`. */
object SpecShardJvm {
  def main(args: Array[String]): Unit = {
    val loader = getClass.getClassLoader
    val framework = loader.loadClass("org.scalatest.tools.Framework").getDeclaredConstructor().newInstance()
      .asInstanceOf[sbt.testing.Framework]
    val ok = new SpecRun(framework, loader, new File(args(1)))(SpecRun.asked(new File(args(0))))
    System.out.flush()
    System.exit(if (ok) 0 else 1)
  }
}
