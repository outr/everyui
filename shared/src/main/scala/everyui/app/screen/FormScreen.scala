package everyui.app.screen

import everyui.async.Task
import everyui.component.*
import everyui.component.types.{FontWeight, TextAlign}
import everyui.font.MaterialIcon
import everyui.layout.VerticalLayout
import everyui.theme.Theme
import reactify.*

/** A form on a card in the middle of the screen: a `header` (its `heading`, unless a screen adds more), then what the
  * screen puts in `fields`, its error or notice, its `actions` and its `links`, scrolling when the screen is too
  * short. Sign-in screens, a settings page, a first-run choice.
  *
  * A screen fills the three in `build` (with `field`, `primary`, `secondary`, `link` and `note`, whose words follow
  * what they read, so they change with the language), names its `defaultFocus`, and sets `busy`,
  * `error` and `notice` as it works. Arriving at a screen clears its error and shows the notice the screen before it
  * left in `arriving`. */
trait FormScreen extends UIScreen {
  def heading: Val[String]
  /** How wide the card's content would be with room for it. */
  protected def wanted: Double = 364.0
  /** How wide the card's content is: what the screen asks for, or what fits where that is wider than the screen (a
    * phone), the card keeping a margin either side. */
  protected def width: Double =
    math.min(wanted, everyui.ui.size.width() - Theme.density().of(32.0) -
      (if (framed) Theme.density().of(56.0) else 0.0))
  /** A card; a screen that is its own layout goes without. */
  protected def framed: Boolean = true
  /** How round the card's corners are. */
  protected def cardRadius: Double = Theme.shape().corner(Theme.shape().card, 16.0)
  /** A 1px line round the card, in this colour, when there is one; only a framed card has it. Read reactively, so
    * `Some(Theme.border())` follows the theme. */
  protected def cardBorder: Option[everyui.Color] = None
  /** What the primary action says while `busy`. */
  protected def waiting: String = "…"

  val busy: Var[Boolean] = Var(false)
  val error: Var[Option[String]] = Var(None)
  val notice: Var[Option[String]] = Var(None)
  /** A notice carried from the screen that sent a person here. */
  var arriving: Option[String] = None

  protected val fields: Container = Column(Theme.density().of(12.0))()
  protected val actions: Container = Column(Theme.density().of(12.0))()
  protected val links: Container = Column(Theme.density().of(2.0))()

  protected def build(): Unit

  /** The top of the card: the heading, centred. A screen adds a logo above it, say. */
  protected def header(): Component = Centered(width)(new TextView {
    content := heading()
    font.size @= Theme.typeScale().size(Theme.typeScale().title, if (framed) 20.0 else 26.0)
    font.weight @= FontWeight.Medium
    color := Theme.text()
  })

  // the card, then what the screen puts on it (`build`) on a turn of its own, and what a screen adds once the form is made
  // (its `createUI` after this one) on another: in one turn they ran past a Roku's limit on a turn with a long form, and
  // the screen never showed
  override def createUI(): Task[Unit] = Task {
    val top = header()
    val errorBox = new Notice(error().getOrElse(""), Theme.dangerText(), width)
    val noticeBox = new Notice(notice().getOrElse(""), Theme.accentText(), width)
    val card = new Container {
      layout @= Some(VerticalLayout(Theme.density().of(18.0)))
      padding @= (if (framed) Theme.density().of(28.0) else 0.0)
      size.width @= width + padding() * 2.0
      radius @= cardRadius
      if (framed) backgroundColor := Theme.surface()
      // read inside the binding, so a border in the theme's colour follows a change of theme
      if (framed && cardBorder.nonEmpty) {
        borderWidth @= 1.0
        borderColor := cardBorder.getOrElse(everyui.Color.Clear)
      }
    }
    card.children.bind(
      List(top) ++ present(fields) ++ (if (error().nonEmpty) List(errorBox) else Nil) ++
        (if (notice().nonEmpty) List(noticeBox) else Nil) ++ present(actions) ++ present(links))(c => c)
    // (the boxes out of the card while they have nothing to say taken apart with it all the same)
    card.ownView(errorBox)
    card.ownView(noticeBox)
    val scroll = new ScrollContainer
    // the card's least room from the screen's edges (`Theme.density`), read as it is made
    val sideRoom = Theme.density().of(16.0)
    val endRoom = Theme.density().of(24.0)
    scroll.size.width := container.size.width
    scroll.size.height := container.size.height
    card.position.left := math.max(sideRoom, (scroll.size.width() - card.size.width()) / 2.0)
    card.position.top := math.max(endRoom, (scroll.size.height() - card.size.height()) / 2.0)
    scroll.content.size.height := card.position.top() + card.size.height() + endRoom
    scroll.content.children += card
    container.children += scroll
  }.flatMap(_ => Screen.turn(this)).map(_ => build()).flatMap(_ => Screen.turn(this))

  private def present(c: Container): List[Component] = if (c.children().nonEmpty) List(c) else Nil

  override protected def activate(): Task[Unit] = super.activate().map { _ =>
    error @= None
    notice @= arriving
    arriving = None
  }

  /** A check before asking anything failed: say so. */
  protected def refuse(problem: String): Unit = error @= Some(problem)

  /** A field as wide as the form, bound both ways to `value`; Enter in it runs `enter`. */
  protected def field(label: => String, value: Var[String], secure: Boolean = false)(enter: => Unit): TextInput =
    TextInput.bound(label, value, secure, width)(enter)

  /** The one thing to do, as wide as the form; it says `waiting` and does nothing while `busy`. */
  protected def primary(words: => String)(action: => Unit): Button = {
    val button = Button.bound(if (busy()) waiting else words, () => action, ButtonStyle.Filled,
      points = Theme.typeScale().size(Theme.typeScale().body, 15.0))
    button.enabled := !busy()
    button.minWidth @= width
    button
  }

  /** A secondary action, outlined, with its icon. */
  protected def secondary(words: => String, glyph: MaterialIcon)(action: => Unit): Button = {
    val button = Button.bound(words, () => action, ButtonStyle.Outlined, Some(glyph),
      points = Theme.typeScale().size(Theme.typeScale().body, 14.0))
    button.enabled := !busy()
    button.minWidth @= width
    button
  }

  /** A link to somewhere else, centred. */
  protected def link(words: => String)(action: => Unit): Component =
    Centered(width)(Button.bound(words, () => action, ButtonStyle.Text,
      points = Theme.typeScale().size(Theme.typeScale().body, 14.0)))

  /** Muted words, centred and wrapped. */
  protected def note(words: => String): Component =
    TextView.paragraph(words, width, Theme.typeScale().size(Theme.typeScale().small, 13.0), Theme.muted(),
      TextAlign.Center)
}
