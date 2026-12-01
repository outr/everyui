package everyui.render

import org.scalajs.dom
import reactify.Var

import scala.scalajs.js

/** Whether the browser's history has an entry to go back to, or forward to again (`Platform.canGoBack`,
  * `canGoForward`), followed as the app pushes paths and the browser steps: the Navigation API's own where the browser
  * has it (`navigation.canGoBack`, heard on `currententrychange`), else a count of the app's own entries, each holding
  * its place among them in its state (`everyuiStep`, which `replaceState` keeps), the furthest pushed remembered. Begun
  * the first time anything asks. */
private[render] object BrowserSteps {
  val back: Var[Boolean] = Var(false)
  val forward: Var[Boolean] = Var(false)

  private var begun = false
  private var furthest = 0

  private def navigation: js.Dynamic = {
    val n = dom.window.asInstanceOf[js.Dynamic].navigation
    if (js.isUndefined(n) || n == null || js.isUndefined(n.canGoBack)) null else n
  }

  // the place of the entry showing among the app's own
  private def step: Int = {
    val s = dom.window.history.state.asInstanceOf[js.Dynamic]
    if (s == null || js.isUndefined(s) || js.isUndefined(s.everyuiStep)) 0 else s.everyuiStep.asInstanceOf[Int]
  }

  private def read(): Unit = {
    val n = navigation
    if (n != null) {
      back @= n.canGoBack.asInstanceOf[Boolean]
      forward @= n.canGoForward.asInstanceOf[Boolean]
    } else {
      furthest = math.max(furthest, step)
      back @= step > 0
      forward @= step < furthest
    }
  }

  /** Followed from now on. */
  def begin(): Unit = if (!begun) {
    begun = true
    val n = navigation
    if (n != null) n.addEventListener("currententrychange", ((_: js.Any) => read()): js.Function1[js.Any, Unit])
    else dom.window.addEventListener("popstate", (_: dom.Event) => read())
    read()
  }

  /** `path` pushed as a new entry, after the one showing: those gone back past are gone. */
  def push(path: String): Unit = {
    val next = step + 1
    dom.window.history.pushState(js.Dynamic.literal(everyuiStep = next), "", path)
    furthest = next
    if (begun) read()
  }
}
