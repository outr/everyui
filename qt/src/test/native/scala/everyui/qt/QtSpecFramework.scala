package everyui.qt

import sbt.testing.{Fingerprint, Framework, Runner}

/** ScalaTest's framework for the specs on Scala Native (`Test / testFrameworks`, and QtScaled's runs), whose runs end
  * the layer as they end in the process (QtSpecRunner): Scala Native runs a program's shutdown hooks inside C's `exit`,
  * after Qt's statics have gone, so a hook was too late to let Qt go (QtLayerSpec's, which the JVM's specs use, crashed
  * there after "All tests passed"). Everything else is ScalaTest's. */
class QtSpecFramework extends Framework {
  private val scalatest = new org.scalatest.tools.Framework

  def name(): String = scalatest.name()
  def fingerprints(): Array[Fingerprint] = scalatest.fingerprints()
  def runner(args: Array[String], remoteArgs: Array[String], testClassLoader: ClassLoader): Runner =
    new QtSpecRunner(scalatest.runner(args, remoteArgs, testClassLoader))
  def slaveRunner(args: Array[String], remoteArgs: Array[String], testClassLoader: ClassLoader,
                  send: String => Unit): Runner =
    new QtSpecRunner(scalatest.slaveRunner(args, remoteArgs, testClassLoader, send))
}
