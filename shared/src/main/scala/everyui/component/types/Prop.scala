package everyui.component.types

import reactify.Var

import scala.util.Success

/** youi's `Prop`, as youi has it: a reactify `Var` whose changes are written out through `setter`, plus any
  * `callbacks` (a component re-measuring itself, say). `refresh()` pulls the current value back in without
  * echoing it out again.
  *
  * Its first value is `getter` as it is, followed by nothing, as youi's ends up once it has refreshed: taken as it is,
  * rather than worked out as a function of what it reads, followed, and then let go of again by a refresh, which for
  * the dozen properties of each component was a tenth of building a screen on a television. `getter` is read where the
  * property is made, so one made from a value (the theme's family) is given it as it is (`option`), not read as a value
  * being worked out reads one, which would follow it.
  *
  * A change is heard by a reaction of its own (`PropWrite`) rather than a function attached to it: a component makes a
  * dozen of these, and each function attached cost a closure, its scope and a reaction wrapping it.
  *
  * Written while its component is at rest (`everyui.component.Activity`: a tab not in front, the window away), it keeps
  * the value and writes nothing out, and is written out once, with its latest value, as the component wakes. */
class Prop[T](getter: => T, setter: T => Unit, callbacks: (() => Unit)*) extends Var[T]() {
  // whether it is being pulled back in (`refresh`: 1), and waits to be written out as its component wakes (2): one field
  // for both, as a component has a dozen of these
  private var marks: Int = 0
  // (kept as a list, which is nothing where there are none, rather than the arguments as they were passed)
  private val after: List[() => Unit] = if (callbacks.isEmpty) Nil else callbacks.toList
  /** The component it is a property of (`Component.own`), whose rest it waits for; null for one that never waits. */
  private[everyui] var owner: everyui.component.Component = null
  /** Whether it waits to be written out as its component wakes. */
  private[everyui] def owed: Boolean = marks >= 2
  private[everyui] def markOwed(on: Boolean): Unit = if (on != owed) marks = if (on) marks + 2 else marks - 2

  start(getter)
  reactions += new PropWrite[T](this)

  /** `v` set: written out, unless it is being pulled back in (`refresh`), or its component is at rest (kept for when it
    * wakes), and the callbacks told. */
  private[types] def written(v: T): Unit =
    if (marks % 2 == 1) {
      if (after.nonEmpty) after.foreach(_())
    }
    else if (owner != null && (owner.restsUnder != null || owner.restState != null) &&
      everyui.component.Activity.restsNow(owner))
      everyui.component.Activity.defer(this)
    else writeOut(v)

  /** Its latest value written out, as its component wakes. */
  private[everyui] def writeOwed(): Unit = writeOut(get)

  private def writeOut(v: T): Unit = {
    setter(v)
    // drawn differently: the frame loop runs, if it was idle (Frames)
    everyui.task.Frames.wake()
    if (after.nonEmpty) after.foreach(_())
  }

  private def start(first: T): Unit = {
    state = Success(first)
  }

  def refresh(): Unit = {
    if (marks % 2 == 0) marks += 1
    try this @= get
    finally if (marks % 2 == 1) marks -= 1
  }
}
