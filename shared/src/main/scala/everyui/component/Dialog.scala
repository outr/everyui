package everyui.component

import everyui.component.types.Semantics
import everyui.layout.{HorizontalLayout, VerticalLayout}
import everyui.theme.Theme
import reactify.*

/** A dialog: a title, whatever goes in `body` (stacked; it scrolls when taller than the screen leaves room for),
  * and its `buttons` at the end of the line (the right, or the left in a right-to-left language). `open()` puts it up
  * on the modal sheet with the focus on its default button (else its cancel, else its first), `show(defaultFocus)`
  * with the focus there, over any dialog up (which is there again once it closes), and `close()` takes it down.
  *
  * Its buttons are best made with `button`: the `default` one (Allow, OK, Save) is drawn as the primary
  * (`ButtonStyle.Filled`) and Return presses it wherever the focus in the dialog is on nothing that takes Return itself
  * (`DialogDefault`); the `cancel` one (Cancel, Don't allow) is pressed by Escape, Back and a click outside the dialog
  * as they close it. Either may be set on a button of the app's own (`defaultButton`, `cancelButton`).
  * {{{
  *   val d = new Dialog("Use your camera?")
  *   d.button("Don't allow", () => refuse(), cancel = true)
  *   d.button("Allow", () => allow(), default = true)
  *   d.open()
  * }}} */
class Dialog(title: String, width: Double = 440.0) extends Container with DialogDefault {
  // its room and gaps (`Theme.density`), read as it is made
  private val gap = Theme.density().of(10.0)
  private val pad = Theme.density().of(24.0)
  // closed by one of its own buttons or by `close`: not dismissed, so its cancel is not pressed
  private var answered = false
  val body: Container = new Container {
    size.width @= width
    layout @= Some(VerticalLayout(gap))
  }
  val buttons: Container = Row(Theme.density().of(8.0))()
  /** The button Return presses (`DialogDefault`), and the one with the focus as it opens. */
  val defaultButton: Var[Option[Button]] = Var[Option[Button]](None)
  /** The button Escape, Back and a click outside the dialog press as they close it; with none they only close it. */
  val cancelButton: Var[Option[Button]] = Var[Option[Button]](None)
  private val scroll = new ScrollContainer {
    size.width @= width
    size.height := math.min(body.contentHeight(), window.root.size.height() - 220.0)
    content.size.height := body.contentHeight
    content.children += body
  }

  // the buttons sit where the line ends, on a line as wide as the body: at the right, or at the left in a right-to-left
  // language, where their row mirrors itself (the title, in the column, already starts at the right there)
  private val buttonLine = new Container {
    size.width @= width
    size.height := buttons.size.height
    buttons.position.left := (if (everyui.i18n.Direction.rtl()) 0.0 else width - buttons.size.width())
    children += buttons
  }

  // a dialog, by its title, to whatever reads the screen, until it is given its own
  semantics @= Semantics("dialog", label = title)
  layout @= Some(VerticalLayout(gap))
  padding @= pad
  size.width @= width + pad * 2.0
  backgroundColor := Theme.raised()
  radius @= Theme.shape().corner(Theme.shape().dialog, 12.0)
  children ++= List(TextView(title, Theme.typeScale().size(Theme.typeScale().title, 20.0)), scroll, buttonLine)

  /** A button at the end of its line, after those already there, that closes the dialog and then does `action`: the
    * `default` one drawn as the primary and pressed by Return (`defaultButton`), the `cancel` one pressed by Escape,
    * Back or a click outside it (`cancelButton`). */
  def button(name: String, action: () => Unit, default: Boolean = false, cancel: Boolean = false): Button = {
    val b = new Button(name, () => {
      close()
      action()
    }, if (default) ButtonStyle.Filled else Button.defaults.style())
    if (default) defaultButton @= Some(b)
    if (cancel) cancelButton @= Some(b)
    buttons.children += b
    b
  }

  /** Put it up, with the focus on its default button, else its cancel, else the first of its buttons. */
  def open(): Unit = {
    val first: Option[Component] = buttons.children().headOption
    show(defaultButton().orElse(cancelButton()).orElse(first).getOrElse(this))
  }

  /** Put it up, with the focus on `defaultFocus` (one of its buttons). Put down by Escape, Back or a click outside it,
    * its cancel is pressed. */
  def show(defaultFocus: Component): Unit = Modal.over(this, defaultFocus, after = () => if (!answered) {
    answered = true
    cancelButton().foreach(_.press())
  })

  def close(): Unit = {
    answered = true
    Modal.remove(this)
  }

  def returnPress(focused: Option[Component]): Option[() => Unit] =
    defaultButton().filter(b => DialogDefault.idle(focused, this, b)).map(b => () => b.press())
}
