package everyui.component

import everyui.component.feature.FontFeature
import everyui.component.types.Semantics
import everyui.font.MaterialIcon
import everyui.i18n.Direction
import everyui.render.{Nodes, Platform}
import everyui.PlatformKinds
import everyui.seam.Policy
import everyui.theme.{FocusLook, Theme}
import reactify.*

/** One of a list of `options`, chosen from a drop-down: the page's own `<select>` on the web (its keyboard, its list,
  * its accessibility), its open list drawn in the theme as a Menu is where the browser lets the page draw it
  * (Chromium's), and on the theme's colours where it draws its own; elsewhere the chosen option's words, a click, a
  * tap, OK or Enter putting its choices up as a menu (`Select.ownWay`), on a TV too, or, where the app says so
  * (`Select.inPlace`), moving to the next. Given a `presentation` of the app's, its choices go up as a menu
  * in the form it says, on the web too: the page's select is put by for the chosen option's words, as elsewhere, since
  * the browser draws its own list and no presentation reaches it; back at EveryUI's own, the page's select comes back.
  * Either way the keys reach it as they reach any control, ringed in the accent while focused. `selected` is the
  * chosen option's index. Give it a size: it is drawn in a box of its own (`boxed`), its words set in from the box's
  * edge, so it is seen to be something to choose from, and where a press puts its choices up a down chevron stands at
  * its trailing edge, as the browser's own select has (`chevron`), the words kept to the room before it. */
class Select(options: => List[String]) extends Container {
  override def kind: String = "Select"

  val selected: Var[Int] = own(Var(0))
  private val choices: Val[List[String]] = own(Val(options))
  private val native = PlatformKinds.browser(Platform.kind)
  private val field: Component = if (native) new Component(Nodes.select()) else new TextView
  /** The words' font; their colour is `color`. */
  val font: FontFeature = new FontFeature(field)

  field.color := color()
  // the theme's words, following it when it changes (a dark list on the web follows them)
  color := Theme.text()
  /** Whether it is drawn in a box of its own: an edge, rounded, on the control colour, its words set in from it. On,
    * the default; off, its words alone, for a box of the app's. */
  val boxed: Var[Boolean] = own(Var(true))
  /** What a screen reader calls it ("Microphone"), before the option chosen; "" for nothing more than the option. */
  val label: Var[String] = own(Var(""))
  // its inset and its corner while boxed (`Theme.density`, `Theme.shape`'s field), read as it is made
  private val boxInset: Double = Theme.density().of(Select.inset)
  private val corner: Double = Theme.shape().corner(Theme.shape().field, Select.radius)
  private val inset: Val[Double] = own(Val(if (boxed()) boxInset else 0.0))
  /** How its choices go up (`OverlayForm`): as the app says (`Select.defaults.presentation`: `Select.ownWay`, a menu in
    * the form a menu's presentation answers, and the page's own list on the web), until it is given its own; `Select.inPlace`, a click stepping to the next choice in place (the page's own
    * list on the web); any other goes up as a menu of the choices in the form it answers, on the web too, where the
    * page's select is put by for it. */
  val presentation: Policy[OverlayAsk => OverlayForm] = own(Policy.follow(Select.defaults.presentation))
  /** Whether a down chevron stands at its trailing edge (its leading edge right to left) where a press puts its
    * choices up, as the browser's own select has, the words wrapped in the room before it: as the app says
    * (`Select.defaults.chevron`, on), until it is given its own. Never where it steps in place (`Select.inPlace`), nor
    * over the page's own select, which draws its own. It is only drawn: a screen reader passes it by, and a press on
    * it is a press on the select. */
  val chevron: Policy[Boolean] = own(Policy.follow(Select.defaults.chevron))
  // whether a press steps in place here (the page's own select on the web), and so whether the chevron is drawn
  private val steps: Val[Boolean] = own(Val(Select.stepsHere(presentation(), native)))
  private val chevronShown: Val[Boolean] = own(Val(chevron() && !steps()))
  // the chevron's side, read as it is made (`Theme.density`), and the room it keeps from the words while drawn
  private val chevronSide: Double = Theme.density().of(Select.chevronSize)
  private val chevronRoom: Val[Double] =
    own(Val(if (chevronShown()) chevronSide + Theme.density().of(Select.chevronGap) else 0.0))
  // the focus on it a ring in the accent, as on the other controls, lit as the app's lighting says (`Theme.lighting`)
  // and drawn in its focus look (`Theme.focusLook`)
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  if (FocusLook.offset) FocusLook.ringOutside(this, () => Theme.lighting().litOn(this),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.5))
  borderWidth :=
    (if (Theme.lighting().litOn(this) && FocusLook.onEdge(this)) FocusLook.widthOf(2.5) else if (boxed()) 1.0 else 0.0)
  // glowing while ringed, where the app's focus look has a glow (`FocusLook.glow`)
  if (FocusLook.glowing) FocusLook.glow(this, () => Theme.lighting().litOn(this))
  borderColor :=
    (if (Theme.lighting().litOn(this) && FocusLook.onEdge(this)) FocusLook.ringOf(Theme.accent()) else Theme.edge())
  radius := (if (boxed()) corner else 0.0)
  backgroundColor := {
    val rest = if (boxed()) Theme.control() else everyui.Color.Clear
    if (Theme.lighting().litOn(this)) FocusLook.groundOf(rest, rest) else rest
  }
  // on the web, whether its choices go up as a menu (`list`), and the words it shows then, made the first time
  private var listed: Option[TextView] = None
  private def listing: Boolean = listed.exists(w => children().exists(_ eq w))
  // the page's select fills the box, its words set in by the browser, so a click anywhere on it opens it and its list
  // lines up with it; elsewhere the words are set in
  field.position.left := (if (native) 0.0 else wordsLeft())
  field.size.width := (if (native) size.width() else wordsWidth())
  if (native) {
    field.size.height := size.height()
    // the open list in the theme's colours, as a Menu is drawn: raised on its edge, the option under the pointer or
    // the keys lit, the chosen one in the accent; following the theme as it changes
    own(Val((Theme.raised(), Theme.text(), Theme.controlLit(), Theme.accent(), Theme.edge(), inset())))
      .attachAndFire { case (list, words, lit, chosen, edge, in) =>
        field.node.setDropDown(list.toHex, words.toHex, lit.toHex, chosen.toHex, edge.toHex, in)
      }
    choices.attachAndFire { labels =>
      field.node.setOptions(labels)
      field.node.setValue(selected().toString)
    }
    selected.attach(i => if (field.node.getValue() != i.toString) field.node.setValue(i.toString))
    field.node.onValue(v => v.toIntOption.foreach(i => if (selected() != i) selected @= i))
    field.semantics := Semantics(label = label())
    // reached by the keys as any control is, the page's select then taking them (Space opens its list, a letter
    // finds an option), and focused by a click, as a field is
    focusable @= true
    clickFocus @= true
    focused.attach(f => field.node.focusInput(f && !listing))
    // the page's list while the presentation is EveryUI's own, else the choices as a menu (`list`); asked as it is made
    // and as the presentation changes
    list(!steps())
    steps.attach(s => list(!s))
  } else {
    field match {
      case words: TextView => words.content := choices().lift(selected()).getOrElse("")
      case _ => ()
    }
    field.position.middle := size.middle()
    focusable @= true
    // a click puts the choices up as a menu in the form its presentation says (`OverlayForm`), the chosen one current;
    // or, where it steps in place (`Select.inPlace`, a remote's), it steps to the next choice
    event.click.attach(_ => if (choices().nonEmpty) {
      if (steps()) selected @= (selected() + 1) % choices().size
      else putUp()
    })
    // a button that puts the choices up (or steps through them), named by the one it shows (after its label, where it
    // has one)
    semantics := Semantics.button(named)
  }
  if (!listing) children += field

  // the down chevron where a press puts the choices up (`chevron`): at the trailing edge, set in as the words are, in
  // the theme's muted words, faded with the select while it is out of use; only drawn (passed by by a screen reader,
  // never focused, a press on it heard by the select)
  private[component] val chevronView: MaterialIconView = new MaterialIconView(MaterialIcon.ExpandMore, chevronSide) {
    color := Theme.muted()
    opacity := (if (Select.this.disabled()) Theme.dim().of(Theme.dim().disabled, 0.38) else 1.0)
    visible := chevronShown()
    size.width @= chevronSide
    size.height @= chevronSide
    position.left :=
      (if (Direction.rtl()) Select.this.inset() else Select.this.size.width() - Select.this.inset() - chevronSide)
    position.top := (Select.this.size.height() - chevronSide) / 2.0
  }
  chevronView.readerHidden @= true
  children += chevronView

  // where the words start and how wide they are, set in from the box's edges, short of the chevron's room where it
  // is drawn: after it, right to left
  private def wordsLeft(): Double = inset() + (if (Direction.rtl()) chevronRoom() else 0.0)
  private def wordsWidth(): Double = math.max(0.0, size.width() - inset() * 2.0 - chevronRoom())

  // what a screen reader calls it drawn by EveryUI: its label, then the choice it shows
  private def named: String = if (label().isEmpty) "" else label() + ", " + choices().lift(selected()).getOrElse("")

  // its choices up as a menu in the form its presentation says (`OverlayForm`), the chosen one current
  private def putUp(): Unit = {
    val items = choices().zipWithIndex.map { case (words, i) =>
      everyui.menu.MenuItem(words, () => selected @= i, active = i == selected())
    }
    everyui.menu.Menu.below(this, items, presentation = Some(presentation()))
  }

  /** On the web, its choices up as an EveryUI menu where the app gives them a presentation of its own (`on`), the
    * page's select put by for the chosen option's words, drawn as elsewhere in its font and colour: the browser draws
    * its own list, which no presentation reaches. Off, the page's select again. */
  private def list(on: Boolean): Unit = if (on != listing) {
    val words = listed.getOrElse(listedWords())
    if (on) {
      if (focused()) field.node.focusInput(false)
      children -= field
      children += words
      semantics := Semantics.button(named)
    }
    else {
      children -= words
      children += field
      semantics @= Semantics()
      if (focused()) field.node.focusInput(true)
    }
  }

  // the words a listed select shows (`list`): the chosen option's, set in from its box, in its font and colour; a
  // click (or Enter) puts its choices up
  private def listedWords(): TextView = {
    val words = new TextView
    words.content := choices().lift(selected()).getOrElse("")
    words.color := color()
    words.font.family := font.family()
    words.font.size := font.size()
    words.font.weight := font.weight()
    words.font.italic := font.italic()
    words.font.letterSpacing := font.letterSpacing()
    words.position.left := wordsLeft()
    words.size.width := wordsWidth()
    words.position.middle := size.middle()
    event.click.attach(_ => if (listing && choices().nonEmpty) putUp())
    // both taken apart with it, whichever of the two is put by
    onDispose(() => {
      field.dispose()
      words.dispose()
    })
    listed = Some(words)
    words
  }
}

object Select {
  /** A select's choices shown in place: a click stepping to the next (the page's own list on the web), with no
    * chevron. */
  val inPlace: OverlayAsk => OverlayForm = _ => OverlayForm.Drop
  /** EveryUI's own way a select shows its choices (0.1.107): a click, a tap or Enter puts them up as a menu, in the
    * form a menu's presentation answers (`Menu.defaults.presentation`: dropped from it, as a sheet for a finger where
    * it does not fit), everywhere but the web (the desktop, a phone, a tablet, and a TV, by the ruling of
    * 2026-12-23), where it is the page's own select. */
  val ownWay: OverlayAsk => OverlayForm = a => everyui.menu.Menu.defaults.presentation()(a)
  /** Whether a select of presentation `p` steps in place here (the page's own select where `native`, on the web):
    * `inPlace` everywhere, and `ownWay` on the web. */
  private[component] def stepsHere(p: OverlayAsk => OverlayForm, native: Boolean): Boolean =
    (p eq inPlace) || ((p eq ownWay) && native)
  /** The app's values every select follows until it is given its own. */
  object defaults {
    /** How a select shows its choices (`OverlayForm`): `ownWay`. */
    val presentation: Policy[OverlayAsk => OverlayForm] = new Policy[OverlayAsk => OverlayForm](Select.ownWay)
    /** Whether a select draws its down chevron where a press puts its choices up: on. */
    val chevron: Policy[Boolean] = new Policy[Boolean](true)
  }
  /** How far a boxed select's words are set in from its edge, and how round its corners are. */
  val inset: Double = 8.0
  val radius: Double = 8.0
  /** How big its chevron is, and the room between it and the words. */
  val chevronSize: Double = 20.0
  val chevronGap: Double = 4.0
}
