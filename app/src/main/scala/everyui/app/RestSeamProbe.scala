package everyui.app

import everyui.app.screen.UIScreen
import everyui.component.{Container, Switch}
import everyui.event.{Key, KeyEvent}
import everyui.focus.{Focus, FocusExit, FocusTravel}
import everyui.keymap.Chord
import everyui.seam.Keys
import everyui.slider.Slider
import everyui.text.CompletionList
import reactify.*

/** Phase 2's seams used as an app uses them (`demo=seam`, through `SeamDemo`): the rest of the kinds' keys (a slider's,
  * a switch's, a field's completions'), a screen's Back as its command, and focus travel (stated, and the app's own,
  * asked as the arrow comes). What each logs is checked in brs-engine and on an Apple TV as the rest of the probe is. */
object RestSeamProbe {
  private def press(name: String): Unit = {
    Focus.key(name, true)
    Focus.key(name, false)
  }

  def run(owner: Container, check: (String, Boolean) => Unit): Unit = {
    // a slider's keys: the arrow along it steps, rebound for every slider, unbound on one
    val v = Var(5.0)
    val slider = new Slider(v, 0.0, 10.0, step = 1.0)
    owner.children += slider
    slider.focus()
    press("ArrowRight")
    val stepped = v() == 6.0
    Slider.keys.rebind("slider.on", Chord("L"))
    press("ArrowRight")
    val passed = v() == 6.0
    slider.focus()
    press("l")
    val rebound = v() == 7.0
    Slider.keys.reset("slider.on")
    slider.keys.unbind("slider.end")
    val unbound = slider.keysFor(KeyEvent(Key.End, "End")).isEmpty
    slider.keys.reset("slider.end")
    check("slider keys", stepped && passed && rebound && unbound)
    // a switch's Space
    val sw = new Switch("Probe")
    owner.children += sw
    sw.focus()
    press(" ")
    check("switch keys", sw.on())
    // a field's completions' keys, on the app's own list
    // (a Var, not a local var: a Roku's anonymous class keeps its own copy of a local var it changes)
    val did = Var("")
    val list = new CompletionList {
      def lightNext(): Unit = did @= did() + "n"
      def lightPrevious(): Unit = did @= did() + "p"
      def chooseLit(): Unit = did @= did() + "c"
      def close(): Unit = did @= did() + "x"
      def removeLit: Option[() => Unit] = None
    }
    CompletionList.keys.find(KeyEvent(Key.ArrowDown, "ArrowDown"), list).foreach(f => f())
    CompletionList.keys.find(KeyEvent(Key.Tab, "Tab"), list).foreach(f => f())
    val none = CompletionList.keys.find(KeyEvent(Key.Delete, "Delete", shift = true), list).isEmpty
    check("completion keys", did() == "nc" && none)
    // a screen's Back: a command by Back's names, rebound and put back
    val backs = Keys.any(UIScreen.keys.chords(UIScreen.back), KeyEvent(Key.Back, "GoBack"))
    UIScreen.keys.rebind(UIScreen.back, Chord("Escape"))
    val rebacked = Keys.any(UIScreen.keys.chords(UIScreen.back), KeyEvent(Key.Escape, "Escape"))
    UIScreen.keys.reset(UIScreen.back)
    check("screen back", backs && rebacked)
    // focus travel: what a container stated, and the app's own asked as the arrow comes
    val top = new Container
    val a = new Container
    a.focusable @= true
    a.size.width @= 20.0
    a.size.height @= 20.0
    top.children += a
    val b = new Container
    b.focusable @= true
    b.size.width @= 20.0
    b.size.height @= 20.0
    b.position.top @= 40.0
    val c = new Container
    c.focusable @= true
    c.size.width @= 20.0
    c.size.height @= 20.0
    c.position.top @= 80.0
    owner.children ++= Vector(top, b, c)
    top.exitFocus(Key.ArrowDown, b)
    a.focus()
    press("ArrowDown")
    val stated = b.focused()
    var toC = true
    top.focusTravel @= FocusTravel((box, way, from) =>
      if (way == Key.ArrowDown) Some(FocusExit.To(if (toC) c else b)) else FocusTravel.stated.exit(box, way, from))
    a.focus()
    press("ArrowDown")
    val own = c.focused()
    toC = false
    a.focus()
    press("ArrowDown")
    val followed = b.focused()
    top.focusTravel.reset()
    check("focus travel", stated && own && followed && top.lastFocused.exists(_ eq a))
    // an action's words read again as they show
    val word = Var("one")
    val worded = everyui.seam.Action.worded("w", word())(() => ())
    word @= "two"
    check("action words", worded.said == "two" && worded.label == "one" && worded.toMenuItem.label == "two")
    // Markdown's blocks by kind, and a composer's geometry
    everyui.markdown.Markdown.parts.rule.render @= (_ => {
      val t = new everyui.component.TextView
      t.content @= "probe rule"
      t
    })
    val md = new everyui.markdown.MarkdownView("a\n\n---\n\nb")
    owner.children += md
    def texts(c: everyui.component.Component): List[String] = c match {
      case t: everyui.component.TextView => List(t.content())
      case box: Container => box.children().toList.flatMap(texts)
      case _ => Nil
    }
    val ruled = texts(md).contains("probe rule")
    everyui.markdown.Markdown.parts.rule.reset()
    check("markdown parts", ruled && everyui.chat.Composer.defaults.geometry().lineHeight > 0.0)
  }
}
