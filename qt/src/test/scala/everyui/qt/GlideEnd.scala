package everyui.qt

import org.scalatest.matchers.should.Matchers

/** A wait for the wheel's turns to have glided to their end, however few frames a busy machine draws meanwhile (two in
  * 400 ms, once: a notch read as the 112.5 of its 120 they come to), and for what they scrolled to be laid out. */
trait GlideEnd extends Matchers {
  protected def glideEnds(): Unit = {
    Abi.eui_test_pump(100.0)
    val waiting = Progress.own(0.02)
    while (Host.gliding && !waiting.over(20.0)) Abi.eui_test_pump(20.0)
    withClue("the wheel's glide never ended: ")(Host.gliding shouldBe false)
    Abi.eui_test_pump(100.0)
  }
}
