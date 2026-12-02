package everyui.seam

import everyui.component.{Component, Container, TextView}
import everyui.event.KeyEvent
import everyui.theme.Theme
import everyui.FxSpec

/** What a seam nothing has been set on costs: asking it what to do allocates nothing, whether a Policy, a Token, the
  * lighting rule every row reads as it is drawn, a Part with no decorators, an empty Stack, Actions or Keys, a
  * component with no keys of its own (what the focus layer asks of every key), or a Signal with no intercept. */
class SeamCostSpec extends FxSpec {
  private def allocated(f: => Unit): Long = fx {
    val bean = java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
    val before = bean.getCurrentThreadAllocatedBytes
    f
    bean.getCurrentThreadAllocatedBytes - before
  }

  "A seam with nothing set" should {
    "allocate nothing as it is asked, 200,000 times each" in {
      val (policy, part, stack, actions, keys, box, signal) = fx {
        val policy = Policy.follow(Theme.density)
        val drawn: Component = new TextView
        val part = new Part[String](_ => drawn)
        val stack = new Stack[String](Nil)
        val actions = new Actions[String](Nil)
        val keys = Keys[String]()
        val box = new Container
        val signal = new Signal[String]
        (policy, part, stack, actions, keys, box, signal)
      }
      val e = KeyEvent(everyui.event.Key.Other, "B")
      val own: String => Unit = _ => ()
      var lit = false
      val asks: List[(String, () => Unit)] = List(
        "a Policy" -> (() => policy().space),
        "the lighting rule" -> (() => lit = Theme.lighting().lit(!lit, true)),
        "a Part" -> (() => part("row")),
        "a Stack" -> (() => stack.views("row")),
        "Actions" -> (() => actions("row")),
        "Keys" -> (() => keys.find(e, "row")),
        "a component's keys" -> (() => box.keysFor(e)),
        "a Signal" -> (() => signal.emit("row")(own)))
      asks.foreach { case (name, ask) =>
        def asked(): Unit = {
          var i = 0
          while (i < 200000) {
            ask()
            i += 1
          }
        }
        // warmed first, so what is made once (a class loaded, a view kept) is made; and the least of three runs. Each ask
        // must make nothing as the JVM runs it before and without the JIT's escape analysis, which takes away an object
        // that does not leave a compiled method (a by-name thunk, a closed-over var's box): on a busy machine the
        // compile comes late, and every run read 16 bytes an ask (Stack.views' box, `@=`'s thunk in Signal.emit).
        // Checked with C1 alone, which never does it: `set desktop / Test / javaOptions += "-XX:TieredStopAtLevel=1"`
        allocated(asked())
        val bytes = math.min(allocated(asked()), math.min(allocated(asked()), allocated(asked())))
        info(name + ", asked 200,000 times: " + bytes.toString + " bytes allocated")
        withClue(name + ": ")(bytes should be < 512L)
      }
    }
  }
}
