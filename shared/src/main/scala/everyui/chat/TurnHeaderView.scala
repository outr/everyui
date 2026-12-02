package everyui.chat

import everyui.{Color, Shadow}
import everyui.component.{Container, MaterialIconView, TextView}
import everyui.component.types.{Semantics, TextDirection, TextOverflow}
import everyui.font.MaterialIcon
import everyui.kit.Mirror
import everyui.render.Platform
import everyui.theme.{FocusLook, Icons, Theme}
import everyui.tooltip.Tooltip
import reactify.*

/** A transcript's turn header (`Transcript.turnHeader`): one quiet line over the transcript's top edge naming the turn
  * the entries at the top belong to, while the entry that starts it is scrolled out of sight above. It shows the turn's
  * words (`TurnHeader.line`) after a small upward arrow, muted and cut short to fit, then a paperclip and the name of
  * a file where the turn has one, and a small spinner at the end while the turn is still running. Its tip (the pointer
  * resting on it, or a finger held on it) shows the words whole. A click, a tap, or Enter or OK with the focus on it
  * calls `press`, which takes the transcript to the entry; a screen reader hears it as a link, "Jump to message: …".
  * It is drawn over the transcript, so nothing moves as it comes and goes. */
class TurnHeaderView(press: () => Unit) extends Container {
  /** What it shows: None hides it. */
  val header: Var[Option[TurnHeader]] = own(Var(None))
  // its sizes (`Theme.density`), read as it is made
  private val tall: Double = Theme.density().of(TurnHeader.height)
  private val padX: Double = Theme.density().of(TurnHeader.padX)
  private val glyph: Double = Theme.density().of(TurnHeader.glyph)
  private val gap: Double = Theme.density().of(TurnHeader.gap)
  private val clipGap: Double = Theme.density().of(2.0)

  private val arrow: MaterialIconView = new MaterialIconView(MaterialIcon.ArrowUpward, glyph)
  /** The turn's words, on one line and cut short to fit. */
  val words: TextView = new TextView {
    content := header().map(_.line).getOrElse("")
    // the way its own words run, whichever way the app reads
    direction @= TextDirection.Auto
    font.size @= Theme.typeScale().size(Theme.typeScale().small, 13.0)
    color := Theme.muted()
    textOverflow @= TextOverflow.Ellipsis
  }
  private val clip: MaterialIconView = new MaterialIconView(Icons.attach(), glyph)
  /** The name of the file that went with the turn, cut short past `TurnHeader.fileShare` of the width. */
  val file: TextView = new TextView {
    content := header().flatMap(_.attachment).getOrElse("")
    direction @= TextDirection.Auto
    font.size @= Theme.typeScale().size(Theme.typeScale().small, 12.5)
    color := Theme.muted()
    textOverflow @= TextOverflow.Ellipsis
  }
  /** The small spinner at the end, while the turn is busy: it turns, and stands still at half strength where less
    * motion is asked for (`everyui.motion.ReduceMotion`). */
  val spinner: MaterialIconView = new MaterialIconView(MaterialIcon.Autorenew, glyph)

  /** Whether a file's name shows, and whether the spinner does. */
  val filed: Val[Boolean] = own(Val(header().exists(_.attachment.exists(_.nonEmpty))))
  val busy: Val[Boolean] = own(Val(header().exists(_.busy())))
  /** The words whole, as the tip shows them and a screen reader hears them. */
  val said: Val[String] = own(Val(header().map(_.said).getOrElse("")))

  visible := header().nonEmpty
  size.height @= tall
  radius @= Theme.shape().corner(Theme.shape().overlay, 8.0)
  backgroundColor := (if (focusShown())
    FocusLook.groundOf(Theme.controlLit(), if (event.pointer.over()) Theme.controlLit() else Theme.raised())
    else if (event.pointer.over()) Theme.controlLit() else Theme.raised())
  // its ring outside it where the app's focus look sets it off (`FocusLook.ringOffset`), its edge at rest
  private val ringOut: Boolean = FocusLook.offset && FocusLook.ringOutside(this, () => focusShown(),
    () => FocusLook.ringOf(Theme.accent()), () => FocusLook.widthOf(2.0))
  borderWidth := (if (focusShown() && !ringOut) FocusLook.widthOf(2.0) else 1.0)
  borderColor := (if (focusShown() && !ringOut) FocusLook.ringOf(Theme.accent()) else Theme.border())
  // its own shadow, or the look's glow while ringed where the app's focus look has one (`FocusLook.glow`)
  shadow @= Some(Theme.elevation().of(Shadow(0.0, 2.0, 8.0, Color.Black.withAlpha(0.18))))
  if (FocusLook.glowing) FocusLook.glow(this, () => focusShown(), shadow())
  focusable @= true
  cursor @= "pointer"
  tapSlop @= true
  tooltip := said()
  // (and, while the turn runs, that it does)
  semantics := Semantics("link", label = ChatWords.jumpToMessage(said()) +
    (if (busy()) ", " + ChatWords.running else ""))

  arrow.color := Theme.muted()
  clip.color := Theme.muted()
  clip.visible := filed()
  file.visible := filed()
  file.maxWidth := math.max(24.0, size.width() * TurnHeader.fileShare)
  spinner.color := Theme.muted()
  spinner.visible := busy()
  spinner.busy := busy()
  // the words take what the arrow, the file and the spinner leave
  words.maxWidth := math.max(16.0, size.width() - padX * 2.0 - glyph - gap -
    (if (filed()) gap + glyph + clipGap + file.size.width() else 0.0) -
    (if (busy()) gap + glyph else 0.0))
  // from the start: the arrow, the words, the paperclip and the file's name after them; the spinner at the end
  private val wordsAt: () => Double = () => padX + glyph + gap
  private val clipAt: () => Double = () => wordsAt() + words.size.width() + gap
  Mirror.place(arrow, () => size.width(), () => padX)
  Mirror.place(words, () => size.width(), wordsAt)
  Mirror.place(clip, () => size.width(), clipAt)
  Mirror.place(file, () => size.width(), () => clipAt() + glyph + clipGap)
  Mirror.place(spinner, () => size.width(), () => size.width() - padX - glyph)
  List(arrow, words, clip, file, spinner).foreach(c => c.position.middle := size.middle())
  children ++= List(arrow, words, clip, file, spinner)

  event.click.attach { e =>
    e.consume()
    Tooltip.hideFor(this)
    press()
  }
  // a finger held on it shows the words whole, for a moment, as a list's row's tip does
  private var holds = 0
  event.pointer.menu.attach { e =>
    if (e.finger) {
      e.consume()
      Tooltip.askFor(this, () => Some(said()).filter(_.nonEmpty), now = true)
      holds += 1
      val mine = holds
      Platform.after(TurnHeaderView.held,
        () => if (mine == holds && Tooltip.shownFor.exists(_ eq this)) Tooltip.hideFor(this))
    }
  }

  override def kind: String = "TurnHeaderView"
}

object TurnHeaderView {
  /** How long the tip a finger held up stays, in seconds, as Android's own does. */
  val held: Double = 2.5
}
