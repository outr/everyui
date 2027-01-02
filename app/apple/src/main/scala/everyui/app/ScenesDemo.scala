package everyui.app

import everyui.{Color, Window}
import everyui.component.{Button, Component, Container, TextInput, TextView}
import everyui.layout.VerticalLayout
import everyui.render.Platform
import everyui.theme.Theme
import reactify.*

/** Several windows of one app on an iPad (`--demo=windows`; the example's build says `AppleApp.windows`), every one in
  * the one process, each in a colour of its path's own: where it is, its number, its size, whether it has the focus and
  * whether it is away; a number that is the app's, added to in one and seen in all; a field of its own; New window, and
  * Close. Each logs itself as it is made, resized, focused, put away and closed (`[ui] windows 2 at /windows/2 820x1106`,
  * `[ui] windows 2 focused`, `[ui] windows 2 closed, 1 open`).
  *
  * With `--auto=1` it checks itself: a second window opened and made with its own root, path and values in the same
  * process, the app's number changed in one and heard in each in its own window, a timer told in the window it was asked
  * in, the second closed and the first still working; then `[ui] windows ok`, or `[ui] windows FAILED …` with what was
  * wrong. On an iPhone it says that no window was opened, which is right there. */
object ScenesDemo {
  private val shades = List("#e3f2fd", "#fff3e0", "#e8f5e9", "#f3e5f5", "#fffde7", "#e0f7fa")
  // the app's, once for all its windows
  private val count = Var(0)
  private var opened = 1
  private var heard: List[String] = Nil
  private var wrong: List[String] = Nil
  private var worked = false

  private def log(line: String): Unit = Platform.log("windows " + line)
  private def check(right: Boolean, what: String): Unit = if (!right) {
    wrong = wrong :+ what
    log("WRONG " + what)
  }

  private def open(): Boolean = {
    opened += 1
    val path = "/windows/" + opened.toString
    val asked = Platform.openWindow(path)
    log("asks for one at " + path + ": " + asked.toString)
    asked
  }

  def run(): Unit = {
    Window.each(() => content())
    if (Platform.launchArg("auto") == "1") Platform.after(2.0, () => first())
  }

  private def content(): Unit = {
    val here = Window.current
    val root = here.root
    val n = here.number.toString
    val at = Platform.path()
    val where = if (at.isEmpty) "/" else at
    def size(): String = root.size.width().toInt.toString + "x" + root.size.height().toInt.toString
    Platform.setTitle("Window " + n)
    log(n + " at " + where + " " + size())
    root.size.width.changes((_, _) => log(n + " resized " + size()))
    here.focused.attach(on => log(n + (if (on) " focused" else " unfocused")))
    here.away.attach(on => log(n + (if (on) " away" else " back")))
    here.onClose(() => log(n + " closed, " + (Window.all.size - 1).toString + " open"))
    // the app's number heard in this window, whichever changes it
    count.attach(c => if (here.isOpen) heard = heard :+ (n + ":" + Window.current.number.toString + ":" + c.toString))
    val ground = new Container {
      this.size.width := root.size.width()
      this.size.height := root.size.height()
      backgroundColor @= Color.fromHex(shades(here.number % shades.size))
    }
    val field = new TextInput("This window's own", width = 260.0)
    val parts: List[Component] = List(
      TextView("Window " + n + " at " + where, 24.0),
      TextView.bound(root.size.width().toInt.toString + " by " + root.size.height().toInt.toString +
        (if (here.focused()) ", focused" else "") + (if (here.away()) ", away" else ""), 15.0),
      TextView.bound("The app's number: " + count().toString, 15.0),
      field,
      new Button("Add one", () => count @= count() + 1),
      new Button("New window", () => open()),
      new Button("Close this window", () => here.close()))
    val card = new Container {
      position.left @= 24.0
      position.top @= 24.0
      padding @= 20.0
      radius @= 12.0
      backgroundColor := Theme.surface()
      layout @= Some(VerticalLayout(12.0))
      children ++= parts
    }
    root.children ++= List(ground, card)
  }

  // --- the check --------------------------------------------------------------------------------------------------------

  private def first(): Unit = {
    val one = Window.current
    Platform.saveWindowSetting("whose", "one")
    if (!open()) {
      log("ok: one window here")
    }
    else until(20, () => Window.all.size == 2, () => second(one))
  }

  private def second(one: Window): Unit = {
    val two = Window.all.last
    check(two.isOpen && !(two eq one) && !(two.root eq one.root), "the second window is the first")
    val path = two.within(Platform.path())
    check(path == "/windows/" + opened.toString, "the second window is at " + path)
    check(two.within(Platform.windowSetting("whose")).isEmpty, "the second window has the first's values")
    check(one.within(Platform.windowSetting("whose")) == "one", "the first window lost its values")
    check(two.root.size.width() > 0.0 && two.root.size.height() > 0.0, "the second window has no size")
    heard = Nil
    two.within(count @= count() + 1)
    val said = one.number.toString + ":" + one.number.toString + ":" + count().toString
    val other = two.number.toString + ":" + two.number.toString + ":" + count().toString
    check(heard.contains(said) && heard.contains(other), "the app's number was heard as " + heard.mkString(" "))
    two.within(Platform.after(0.1, () => check(Window.current eq two, "a timer of the second came in another")))
    // work put off in the second is the second's all through, whatever acts on the main thread meanwhile
    two.within(Platform.offThread { () =>
      var sum = 0L
      var i = 0
      while (i < 2000000) {
        if (i % 500000 == 0) check(Window.current eq two, "work put off by the second ran in another")
        sum += i
        i += 1
      }
      Platform.later(() => {
        check(Window.current eq two, "what the second's work asked for later came in another")
        worked = sum > 0L
      })
    })
    check(Window.current eq one, "work put off changed the window acting")
    one.within(Platform.after(0.5, () => {
      check(Window.current eq one, "a timer of the first came in another")
      until(20, () => worked, () => {
        two.close()
        until(20, () => Window.all.size == 1, () => third(one, two))
      })
    }))
  }

  private def third(one: Window, two: Window): Unit = {
    check(!two.isOpen && one.isOpen, "the wrong window closed")
    heard = Nil
    one.within(count @= count() + 1)
    check(heard == List(one.number.toString + ":" + one.number.toString + ":" + count().toString),
      "after the second closed the app's number was heard as " + heard.mkString(" "))
    check(worked, "the work the second put off never ended")
    log(if (wrong.isEmpty) "ok" else "FAILED " + wrong.mkString("; "))
  }

  // `next` once `there`, looked for twice a second, `left` times at most
  private def until(left: Int, there: () => Boolean, next: () => Unit): Unit =
    if (there()) next()
    else if (left <= 0) log("FAILED " + Window.all.size.toString + " windows open, and waited ten seconds")
    else Platform.after(0.5, () => until(left - 1, there, next))
}
