package everyui.component

import everyui.component.feature.FontFeature
import everyui.render.{Nodes, Platform}
import everyui.PlatformKinds
import everyui.theme.{FocusLook, Theme}
import everyui.component.types.Semantics
import reactify.*

/** One of a list of `options`, chosen from a drop-down: the page's own `<select>` on the web (its keyboard, its list,
  * its accessibility), its open list drawn in the theme as a Menu is where the browser lets the page draw it
  * (Chromium's), and on the theme's colours where it draws its own; elsewhere the chosen option's words, a click, a
  * tap or Enter moving to the next. Given a `presentation` of the app's, its choices go up as a menu in the form it
  * says, on the web too: the page's select is put by for the chosen option's words, as elsewhere, since the browser
  * draws its own list and no presentation reaches it; back at EveryUI's own (`Select.inPlace`), the page's select
  * comes back. Either way the keys reach it as they reach any control, ringed in the accent while
  * focused. `selected` is the chosen option's index. Give it a size: it is drawn in a box of its own (`boxed`), its
  * words set in from the box's edge, so it is seen to be something to choose from. */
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
  /** How its choices go up (`OverlayForm`): as the app says (`Select.defaults.presentation`: `Select.inPlace`, a click
    * stepping to the next choice in place, the page's own list on the web), until it is given its own; any other goes
    * up as a menu of the choices in the form it answers, on the web too, where the page's select is put by for it. */
  val presentation: everyui.seam.Policy[OverlayAsk => OverlayForm] =
    own(everyui.seam.Policy.follow(Select.defaults.presentation))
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
  field.position.left := (if (native) 0.0 else inset())
  field.size.width := (if (native) size.width() else math.max(0.0, size.width() - inset() * 2.0))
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
    list(!(presentation() eq Select.inPlace))
    presentation.attach(p => list(!(p eq Select.inPlace)))
  } else {
    field match {
      case words: TextView => words.content := choices().lift(selected()).getOrElse("")
      case _ => ()
    }
    field.position.middle := size.middle()
    focusable @= true
    // a click steps to the next choice; or, where its presentation is the app's (`OverlayForm`), the choices go up as
    // a menu in the form it says, the chosen one current
    event.click.attach(_ => if (choices().nonEmpty) {
      if (presentation() eq Select.inPlace) selected @= (selected() + 1) % choices().size
      else putUp()
    })
    // a button that steps through the choices, named by the one it shows (after its label, where it has one)
    semantics := Semantics.button(named)
  }
  if (!listing) children += field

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
    words.position.left := inset()
    words.size.width := math.max(0.0, size.width() - inset() * 2.0)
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
  /** EveryUI's own way a select shows its choices: in place, a click stepping to the next (the page's own list on the
    * web). */
  val inPlace: OverlayAsk => OverlayForm = _ => OverlayForm.Drop
  /** The app's values every select follows until it is given its own. */
  object defaults {
    /** How a select shows its choices (`OverlayForm`): `inPlace`. */
    val presentation: everyui.seam.Policy[OverlayAsk => OverlayForm] =
      new everyui.seam.Policy[OverlayAsk => OverlayForm](Select.inPlace)
  }
  /** How far a boxed select's words are set in from its edge, and how round its corners are. */
  val inset: Double = 8.0
  val radius: Double = 8.0
}
