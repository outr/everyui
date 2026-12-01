package everyui.render

import everyui.debug.{DebugHeap, DebugStack, DebugThread}
import org.scalajs.dom

import scala.scalajs.js

/** What the web tells `everyui.debug.Debug` of itself: the categories kept in the page's storage
  * (`localStorage["everyui.debug"]`, beside the page's own `?debug=`, which `Debug` reads as a launch argument);
  * where a call came from (the script's stack, its names the optimiser's in a release build); and the script heap from
  * `performance.memory` where the engine has it (Chrome's: in use and its limit, in coarse steps unless Chrome runs with
  * `--enable-precise-memory-info`), with the page's elements. A page runs on one thread and tells no collections. */
object DebugProbe {
  def asked(): String = try {
    val kept = dom.window.localStorage.getItem("everyui.debug")
    if (kept == null) "" else kept
  } catch { case _: Throwable => "" }

  /** Where the call came from: the app's frames, or EveryUI's components'. */
  def caller(): String = DebugStack.pick(new Throwable().getStackTrace.toList.map(_.toString))

  def heap(): DebugHeap = {
    val nodes = dom.document.getElementsByTagName("*").length.toString + " elements"
    val memory = dom.window.performance.asInstanceOf[js.Dynamic].memory
    if (js.isUndefined(memory) || memory == null) DebugHeap(-1.0, -1.0, nodes, -1.0, -1.0)
    else DebugHeap(memory.usedJSHeapSize.asInstanceOf[Double], memory.jsHeapSizeLimit.asInstanceOf[Double], nodes,
      memory.totalJSHeapSize.asInstanceOf[Double], -1.0)
  }

  /** No collections told: -1. */
  def collections(): Double = -1.0
  def collectedMs(): Double = -1.0
  def threads(): List[DebugThread] = Nil
  def threadCount(): Int = -1
  def threadNote(): String = "a page runs the app on its one thread"
  def loop(on: Boolean): Unit = ()
  def loopReport(): List[String] = Nil
  def handlers(): String = ""
}
