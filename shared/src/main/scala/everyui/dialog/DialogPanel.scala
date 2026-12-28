package everyui.dialog

import everyui.component.*
import everyui.component.types.{FontWeight, Semantics}
import everyui.event.Key
import everyui.focus.Focus
import everyui.i18n.Direction
import everyui.kit.{Mirror, TextScroll}
import everyui.layout.{FlowLayout, VerticalLayout}
import everyui.render.Platform
import everyui.seam.Policy
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** A dialog: a title, a `body` that scrolls when it is taller than the screen leaves room for (or than `tallest`), and
  * its buttons at the end of the line (the right, or the left in a right-to-left language, the title then at the
  * right), `wide` across or as wide as the screen allows. It holds the focus while it is up; Back closes it, and the
  * focus goes back where it was. Its default action (`DialogAction.default`) has the focus as it opens, and Return
  * presses it wherever the focus in the dialog is on nothing that takes Return itself (`DialogDefault`).
  * A screen reader hears a dialog open, by its title (its `semantics`, until it is given its own).
  *
  * A body of words alone that is taller than its room takes the focus itself, and Up and Down read through it, since a
  * remote has no other way to reach its end. Down from the body goes to the buttons, onto the default one, and Up from
  * the buttons back into the body.
  *
  * {{{
  *   val panel = new DialogPanel("Publish", List(summary), List(
  *     DialogAction(Words.cancel, () => panel.close()),
  *     DialogAction.async("Publish", default = true) { done =>
  *       api.publish().map { ok => if (ok) { panel.close(); done(Right(())) } else done(Left("Publishing failed")) }.start()
  *     }))
  *   panel.open()
  * }}} */
class DialogPanel(title: String, body: List[Component], actions: List[DialogAction],
                  wide: Double = DialogPanel.width, tallest: Double = 100000.0) extends Container
  with DialogDefault {
  // the sizes it is drawn at (`DialogPanel.defaults.look`), read as it is made
  private val panelLook: DialogPanelLook = DialogPanel.defaults.look()
  private val points: Double = panelLook.points
  private val margin: Double = panelLook.margin
  // as wide as it is asked to be, or as its widest part where that is wider (a field given a width of its own), and no
  // wider than the screen less a margin: what it holds is never cut at its edge; as a sheet, as wide as the screen up
  // to the widest a sheet is (`OverlaySheet.widest`)
  private val widest: Val[Double] = own(Val(body.foldLeft(0.0)((w, c) => math.max(w, c.size.width()))))
  private val across: Var[Double] = own(Var(math.min(math.max(wide, widest() + margin * 2.0 + DialogPanel.ring * 2.0),
    window.root.size.width() - panelLook.screenSides)))
  private val inner: Val[Double] = own(Val(across() - margin * 2.0))
  // (placed only where there is a title: taken apart with the panel either way)
  private val heading = ownView(new TextView {
    content @= title
    font.size @= panelLook.titlePoints
    font.weight @= FontWeight.Bold
    color := Theme.text()
    maxWidth := inner()
  })
  private val stack = new Container {
    size.width := inner()
    layout @= Some(VerticalLayout(panelLook.gap))
    children ++= body
  }
  private val plain = Focus.candidates(stack).isEmpty
  private val scroll = new TextScroll {
    content.size.height := stack.size.height() + slack * 2.0
    content.children += stack
  }
  // a body of controls has room round it inside the viewport, which clips: a focus ring stands out past a control's box
  private def slack: Double = if (plain) 0.0 else DialogPanel.ring
  scroll.focusable := plain && stack.size.height() > scroll.size.height() + 1.0
  if (plain) {
    scroll.size.width := inner() + scroll.railRoom
    scroll.position.left @= margin - scroll.railRoom
  }
  else {
    scroll.size.width := inner() + slack * 2.0
    scroll.content.position.left @= 0.0
    scroll.content.size.width := scroll.size.width()
    scroll.position.left @= margin - slack
    stack.position.left @= slack
    stack.position.top @= slack
  }

  /** The buttons, in the order of the actions. */
  val buttons: List[DialogButton] = actions.map(a => new DialogButton(a, points))
  private val row = new Container {
    layout @= Some(FlowLayout(panelLook.buttonGap, panelLook.buttonLineGap))
    children ++= buttons
  }

  // a dialog, by its title, to whatever reads the screen, until it is given its own
  semantics @= Semantics("dialog", label = title)

  size.width := across()
  backgroundColor := Theme.raised()
  radius @= panelLook.corner
  // the title where the language starts, the buttons where it ends: in a right-to-left language the title at the right
  // and the buttons at the left, whose row mirrors itself, so the default action still ends the line
  Mirror.place(heading, () => size.width(), () => margin)
  heading.position.top @= margin
  private def top: Double = margin + (if (title.isEmpty) 0.0 else heading.size.height() + panelLook.titleGap)
  private def actionsTall: Double = if (buttons.isEmpty) 0.0 else row.size.height() + margin
  scroll.position.top := top - slack
  scroll.size.height := math.min(math.min(stack.size.height(), tallest),
    window.root.size.height() - panelLook.screenEnds - top - actionsTall - margin) + slack * 2.0
  // the buttons at the right, on as few lines as they fit
  row.size.width := math.min(inner(),
    buttons.map(_.size.width()).sum + panelLook.buttonGap * math.max(0, buttons.size - 1) + 1.0)
  row.position.left := (if (Direction.rtl()) margin else margin + inner() - row.size.width())
  row.position.top := top - slack + scroll.size.height() - slack + (if (body.isEmpty) 0.0 else margin)
  size.height := row.position.top() + actionsTall
  children ++= (if (title.isEmpty) Nil else List(heading)) ++ List(scroll, row)
  scroll.exitFocus(Key.ArrowDown, row)
  row.exitFocus(Key.ArrowUp, scroll)
  defaultButton.foreach(b => row.entryFocus(b))

  // where the screen is narrower than a part given a width of its own (a phone), that part is made as wide as the room
  // it has, rather than cut at the dialog's edge
  private def fitIn(): Unit = if (!takenApart) {
    val room = inner()
    var pending: List[Component] = body
    while (pending.nonEmpty) {
      val c = pending.head
      pending = c.childComponents.toList ::: pending.tail
      val left = c.absoluteLeft - stack.absoluteLeft
      if (c.size.width.explicit && left >= 0.0 && left + c.size.width() > room + 0.5)
        c.size.width @= math.max(DialogPanel.narrowest, room - left)
    }
  }
  inner.attach(_ => Platform.later(() => fitIn()))
  Platform.later(() => fitIn())

  /** How it goes up (`OverlayForm`): as the app says (`DialogPanel.defaults.presentation`: `Centred`), until it is
    * given its own. */
  val presentation: everyui.seam.Policy[OverlayAsk => OverlayForm] =
    own(everyui.seam.Policy.follow(DialogPanel.defaults.presentation))
  // whether a finger asked for it, known as it is made (`OverlayAsk.finger`)
  private val byTouch: Boolean = OverlayAsk.finger

  /** The button of the default action, if one is. */
  def defaultButton: Option[DialogButton] = buttons.find(_.action.default)

  /** Put it up, the focus on `focus`, else on the default button, else on the first thing it holds; `after` hears it
    * close, however it closes. It goes over any dialog up (Modal.over), which is there again, whole, once it closes:
    * a confirmation from a form's button, a picker from its field. Without `over` it takes the place of the one on top
    * (Modal.show). One that is not `dismissible` stays until what put it up takes it down. Given an `anchor` (the
    * button that opened it), it drops from it where its presentation says `Drop` (`OverlayDrop`), over an undimmed
    * screen as a menu does; without one a `Drop` is put up in the middle, as ever. */
  def open(focus: Option[Component] = None, after: () => Unit = () => (), over: Boolean = true,
           dismissible: Boolean = true, anchor: Option[Component] = None): Unit = {
    val target = focus.orElse(defaultButton).orElse(Focus.candidates(this).headOption).getOrElse(this)
    // in the middle of the screen, or as its presentation says (`OverlayForm`): dropped from its anchor, where it has
    // one
    val fits = anchor.forall(a => OverlayDrop.fits(a, size.height(), window.root, 0.0))
    val form = presentation()(OverlayAsk(OverlayForm.Centred, byTouch, fits, ui.size.width()))
    val dropped = form == OverlayForm.Drop && anchor.nonEmpty
    val centre = form == OverlayForm.Centred || (form == OverlayForm.Drop && !dropped)
    if (over) Modal.over(this, target, after, dismissible, dim = !dropped, centre = centre)
    else Modal.show(this, target, after, dismissible, dim = !dropped, centre = centre)
    if (form == OverlayForm.Sheet) {
      across := math.min(window.root.size.width(), OverlaySheet.widest())
      OverlaySheet.raise(this)
    }
    else if (form == OverlayForm.Full) OverlaySheet.cover(this)
    else if (dropped) anchor.foreach(a => OverlayDrop.place(this, a))
  }

  /** Take it down, wherever it is among the dialogs up. */
  def close(): Unit = Modal.remove(this)

  /** Return presses the default button wherever the focus in it is on nothing that takes Return itself (its words,
    * nothing at all, the default button: `DialogDefault`); on another button Return presses that one. */
  def returnPress(focused: Option[Component]): Option[() => Unit] =
    defaultButton.filter(b => DialogDefault.idle(focused, this, b)).map(b => () => b.press())

  override def kind: String = "DialogPanel"
}

object DialogPanel {
  /** The app's values every dialog follows until it is given its own. */
  object defaults {
    /** The sizes every dialog is drawn at (`DialogPanelLook`): EveryUI's own, following `textSize`, under the app's
      * tokens, followed as they change, until the app gives its own. */
    val look: Policy[DialogPanelLook] = new Policy(DialogPanelLook.fromTokens)
    /** How a dialog goes up (`OverlayForm`): `Centred`, in the middle of the screen over a dimmed one. */
    val presentation: everyui.seam.Policy[OverlayAsk => OverlayForm] =
      new everyui.seam.Policy[OverlayAsk => OverlayForm](_ => OverlayForm.Centred)
  }
  /** How wide a dialog is unless it says. */
  val width: Double = 480.0
  /** The room kept round a body of controls for their focus rings, and the narrowest a part is made to fit. */
  val ring: Double = 12.0
  val narrowest: Double = 60.0
  /** How big a dialog's words are: a television's app sets it larger once, before it opens any. */
  val textSize: Var[Double] = Var(14.0)
}
