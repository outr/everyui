package everyui.date

import everyui.component.types.Semantics
import everyui.component.{Container, IconButton, OverlayAsk, OverlayForm, TextInput, TextView}
import everyui.event.Key
import everyui.font.MaterialIcon
import everyui.i18n.Strings
import everyui.layout.{HorizontalLayout, VerticalLayout}
import everyui.render.Platform
import everyui.theme.{FocusLook, Theme}
import everyui.ui
import reactify.*

/** A time of day in a field, `width` wide: the time as the language writes it on its own clock ("3:30 PM", "15:30"),
  * what is typed read back (`ClockTime.read`: "14:30", "2:30 pm", "1430"), and a button beside it that opens a
  * `TimePicker` in a dialog, its wheels in `step` minutes. `value` is the time, both ways; the field emptied is None.
  * What is typed changes `value` once it is a time, and a field left holding anything else says so under it
  * (`error`); left holding a time, it is written again as the language writes it. Alt+Down opens the picker too.
  *
  * Where the app is worked by a remote (`Platform.remoteNavigation`, or `typing = false`), there is nothing to type:
  * the field shows the time, and OK on it opens the picker.
  *
  * {{{
  *   val arrived = Var(Option.empty[ClockTime])
  *   new TimeField("Arrived", arrived, step = 15)
  * }}} */
class TimeField(label: => String = DateWords.time, val value: Var[Option[ClockTime]] = Var(None), step: Int = 5,
                width: Double = 320.0, button: Boolean = true, typing: Boolean = !Platform.remoteNavigation())
  extends Container {
  /** What is wrong with what the field holds, if anything: it is not a time. */
  val error: Var[Option[String]] = own(Var(None))
  /** A time typed in, chosen, or the field emptied, as it changes `value`: what the person did, apart from the app. */
  val edited: Channel[Option[ClockTime]] = Channel[Option[ClockTime]]
  // the room its button and the gap before it take (`Theme.density`), read as it is made
  private val across: Double = if (button) width - Theme.density().of(44.0) else width
  /** The field typed into, where there is typing. */
  val input: Option[TextInput] = if (typing) Some(new TextInput(label, width = across) {
    override def keepsEvent(e: everyui.event.KeyEvent): Boolean =
      (e.key == Key.ArrowDown && e.alt) || super.keepsEvent(e)
  }) else None
  private val face = new Container
  private val opener = new IconButton(MaterialIcon.Schedule, DateWords.openClock, () => open())
  private val line = new Container
  private val warning =
    TextView.line(if (input.exists(_.editing())) "" else error().getOrElse(""),
      Theme.typeScale().size(Theme.typeScale().small, 12.0), Theme.dangerText())

  private def written(v: Option[ClockTime]): String = v.map(_.text()).getOrElse("")

  layout @= Some(VerticalLayout(Theme.density().of(4.0)))
  line.layout @= Some(HorizontalLayout(Theme.density().of(12.0), middle = true))
  input match {
    case Some(field) =>
      field.title := label
      field.value @= written(value())
      field.value.attach(t => read(t))
      field.editing.attach(e => if (!e) tidy())
      field.submitted.attach(_ => tidy())
      // wrong once it is left so, not while a time is half typed
      field.invalid := (if (field.editing()) "" else error().getOrElse(""))
      field.event.key.down.attach(k => if (k.key == Key.ArrowDown && k.alt) open())
      line.children += field
    case None =>
      // what a remote works: the time shown as a field shows it, and OK opens the picker
      // drawn as a text field is (its room, corner and words: `Theme.density`, `Theme.shape`, `Theme.typeScale`)
      val inset = Theme.density().of(14.0)
      val caption = TextView.bound(label, Theme.typeScale().size(Theme.typeScale().small, 12.0), Theme.muted())
      val shown = TextView.bound(written(value()), Theme.typeScale().size(Theme.typeScale().body, 16.0))
      face.focusable @= true
      face.size.width @= across
      face.size.height @= Theme.density().of(56.0)
      face.radius @= Theme.shape().corner(Theme.shape().field, 10.0)
      // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
      val faceRingOut: Boolean = FocusLook.offset && FocusLook.ringOutside(face, () => face.focusShown(),
        () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
      face.borderWidth := (if (face.focusShown() && !faceRingOut) FocusLook.widthOf(2.5) else 1.0)
      // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
      if (FocusLook.glowing) FocusLook.glow(face, () => face.focusShown())
      face.borderColor := (if (face.focusShown() && !faceRingOut) FocusLook.ringOf(Theme.accent()) else Theme.edge())
      face.backgroundColor :=
        (if (face.focusShown()) FocusLook.groundOf(Theme.controlLit(), Theme.raised()) else Theme.raised())
      face.semantics := Semantics.button(label + ", " + written(value()))
      caption.position.left @= inset
      caption.position.top @= Theme.density().of(7.0)
      shown.position.left @= inset
      shown.position.top @= Theme.density().of(26.0)
      face.children ++= List(caption, shown)
      face.event.click.attach { e =>
        e.consume()
        open()
      }
      line.children += face
  }
  if (button) line.children += opener
  children ++= List(line, warning)

  follow(value, (v: Option[ClockTime]) => input.foreach { field =>
    if (ClockTime.read(field.value()) != v) {
      field.value @= written(v)
      error @= None
    }
  })
  // written again on the clock of the language it changes to
  follow(Strings.language, (_: everyui.i18n.Language) => if (error().isEmpty) tidy())

  /** The picker, in a dialog, at the time in the field, or as its `presentation` says: dropped from the field, the
    * time set as its wheels turn, or a dialog as a sheet or covering the screen. What the button, Alt+Down and a
    * remote's OK open. */
  def open(): Unit = {
    val f = presentation()(OverlayAsk(OverlayForm.Centred, byTouch, true, ui.size.width()))
    if (f == OverlayForm.Drop) {
      val at: Var[Option[ClockTime]] =
        Var(Some(value().getOrElse(ClockTime.rounded(ClockTime.now(), math.max(1, step)))))
      val picker = new TimePicker(at, step)
      at.attach(_.foreach(t => set(t)))
      DateDialog.drop(line, picker, () => Some(picker.hours))
    }
    else TimePicker.pick(label, value(), step, form = if (f == OverlayForm.Centred) None else Some(f))
      .map(_.foreach(t => set(t))).start()
  }

  /** How its picker goes up (`OverlayForm`): as the app says (`TimeField.defaults.presentation`: in a dialog), until it
    * is given its own. */
  val presentation: everyui.seam.Policy[OverlayAsk => OverlayForm] =
    own(everyui.seam.Policy.follow(TimeField.defaults.presentation))
  // whether a finger asked for it, known as it is made (`OverlayAsk.finger`)
  private val byTouch: Boolean = OverlayAsk.finger

  private def set(t: ClockTime): Unit = {
    error @= None
    if (value().contains(t)) tidy()
    else {
      value @= Some(t)
      edited @= Some(t)
    }
  }

  // what `text` means: a time, or None; `value` and `error` follow it
  private def read(text: String): Unit =
    if (text.trim.isEmpty) {
      error @= None
      if (value().nonEmpty) {
        value @= None
        edited @= None
      }
    }
    else ClockTime.read(text) match {
      case Some(t) =>
        error @= None
        if (!value().contains(t)) {
          value @= Some(t)
          edited @= Some(t)
        }
      case None => error @= Some(DateWords.invalidTime)
    }

  // a time the field holds, written as the language writes it
  private def tidy(): Unit = input.foreach { field =>
    if (error().isEmpty) {
      val w = written(value())
      if (field.value() != w) field.value @= w
    }
  }

  override def kind: String = "TimeField(" + label + ")"
}

object TimeField {
  /** The app's values every time field follows until it is given its own. */
  object defaults {
    /** How a time field's picker goes up (`OverlayForm`): in a dialog in the middle of the screen. */
    val presentation: everyui.seam.Policy[OverlayAsk => OverlayForm] =
      new everyui.seam.Policy[OverlayAsk => OverlayForm](_ => OverlayForm.Centred)
  }
}
