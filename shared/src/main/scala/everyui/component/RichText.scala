package everyui.component

import everyui.component.feature.FontFeature
import everyui.component.types.{Prop, Semantics, TextDirection, WhiteSpace}
import everyui.render.Nodes
import everyui.text.TextRun
import everyui.theme.Theme

/** A paragraph of styled runs, wrapped to its width: bold, italic, code, links (see [[TextRun]]). A link to a path in
  * this app is followed in place, any other opens in a new tab. The paragraph's own font and colour are the runs'
  * defaults. A run's `title`, or for a link with none what the app says of it (`Link.describe`), is what the run says
  * as the pointer rests on it. */
class RichText(node: everyui.render.RenderNode = Nodes.richText()) extends Component(node) {
  override def kind: String = "RichText(" + runs().map(_.text).mkString + ")"

  val font: FontFeature = new FontFeature(this)
  /** What a click on a link does with its `href`: by default a path in this app is shown in place, and anything else
    * opened (`Link.follow`). */
  var follow: String => Unit = href => Link.follow(href, newTab = !RichText.inApp(href))
  lazy val runs: Prop[List[TextRun]] = own(new Prop[List[TextRun]](Nil,
    r => node.setRuns(TextRun.merged(r.map(Link.titled)), href => follow(href)), () => measure.trigger()))

  /** A shadow behind the letters, as [[TextView.textShadow]] has it: a subtitle's edge over a picture. */
  lazy val textShadow: Prop[Option[everyui.Shadow]] = own(new Prop[Option[everyui.Shadow]](None, s => s match {
    case Some(sh) => node.setTextShadow(sh.x, sh.y, sh.blur, Component.css(sh.color))
    case None => node.setTextShadow(0.0, 0.0, 0.0, "")
  }))
  /** Where each line sits in the box, as [[TextView.align]] has it: it matters once the lines differ in width. */
  lazy val align: Prop[everyui.component.types.TextAlign] = own(new Prop[everyui.component.types.TextAlign](
    everyui.component.types.TextAlign.Start, a => node.setTextAlign(TextView.side(a))))

  /** Which way the words run: the app's reading direction by default (`TextDirection.Inherit`), or the words' own
    * (`Auto`, the first letter with a direction deciding) for words the app did not write, a message or a name, so an
    * English one reads left to right in an Arabic app. The start of `align` is the words' start. */
  lazy val direction: Prop[TextDirection] =
    own(new Prop[TextDirection](TextDirection.Inherit, d => node.setTextDirection(d.value)))
  /** Whether a word too long for a line (a URL, a path, a hash) is broken where it must be, rather than running past
    * the box's edge. It matters for wrapped words alone. */
  lazy val wrapAnywhere: Prop[Boolean] =
    own(new Prop[Boolean](false, on => node.setWrapAnywhere(on), () => measure.trigger()))

  whiteSpace @= WhiteSpace.Normal
  color := Theme.text()
  // measured again once a face its words wait for has loaded: code drawn in a fallback face first was narrower, and
  // the paragraph took fewer lines than it does in its own
  private val faceLoaded: () => Unit = () => if (!takenApart) measure.trigger()
  override private[everyui] def beforeRead(): Unit = {
    // (scrambled in, the real runs are what is measured: drawn scrambled again after, `afterRead`)
    if (scrambled) {
      scrambled = false
      unscrambled = true
      drawn(runs())
    }
    node.textMeasurable(faceLoaded)
  }

  // ---- scrambled in (`everyui.motion.Reveal`): `runs` stay the real ones, and the node holds the scramble only
  // between reads of its size ----
  // the run of the reveal that has these words, if one does
  private[everyui] var revealedBy: AnyRef = null
  // the scramble last drawn and the runs it was made from, whether the node holds it now, whether it was put back for
  // a read, and the name given the words for whatever reads the screen meanwhile
  private var scramble: List[TextRun] = Nil
  private var scrambledFrom: List[TextRun] = Nil
  private var scrambled = false
  private var unscrambled = false
  private var revealName = ""
  private def drawn(r: List[TextRun]): Unit = node.setRuns(TextRun.merged(r.map(Link.titled)), href => follow(href))
  /** `shown`, a scramble of `runs` letter for letter, drawn in their place, the real words kept as their name for
    * whatever reads the screen. */
  private[everyui] def drawScramble(shown: List[TextRun]): Unit = {
    scramble = shown
    scrambledFrom = runs()
    unscrambled = false
    drawn(shown)
    scrambled = true
    val real = runs().map(_.text).mkString
    if (revealName != real) {
      val ours =
        if (revealName.isEmpty) semantics() == Semantics.Plain else semantics() == Semantics(label = revealName)
      if (ours && real.nonEmpty) {
        revealName = real
        semantics @= Semantics(label = real)
      }
    }
  }
  /** The real runs drawn again, the reveal over, and their name as it was. */
  private[everyui] def settleScramble(): Unit = {
    scramble = Nil
    scrambledFrom = Nil
    unscrambled = false
    if (scrambled) {
      scrambled = false
      drawn(runs())
    }
    if (revealName.nonEmpty) {
      if (semantics() == Semantics(label = revealName)) semantics @= Semantics.Plain
      revealName = ""
    }
  }
  override private[everyui] def afterRead(): Unit = if (unscrambled) {
    unscrambled = false
    if (scramble.nonEmpty && (scrambledFrom eq runs())) {
      drawn(scramble)
      scrambled = true
    }
  }
  // wrapped to a width that changes, the words take a different number of lines
  size.width.attach(_ => if (size.width.explicit) measure.trigger())
}

object RichText {
  /** Whether `href` is a path on this site rather than somewhere else. */
  def inApp(href: String): Boolean = href.startsWith("/") && !href.startsWith("//")

  /** What a run's `href` begins with where a press on it is the app's to answer rather than an address to go to (a
    * mention, say): followed as a link is, by a click, a tap or Enter, but never opened (on the web no `<a href>`). */
  val action: String = "everyui-action:"

  /** Whether `href` is the app's to answer (`action`). */
  def acts(href: String): Boolean = href.startsWith(action)

  /** `runs` wrapped to `width` at `points`, a line `lineHeight` times the size tall (0 for the face's own). */
  def apply(runs: List[TextRun], width: Double,
            points: Double = Theme.typeScale().size(Theme.typeScale().body, 16.0), lineHeight: Double = 0.0): RichText = {
    val text = new RichText
    text.font.size @= points
    text.font.lineHeight @= lineHeight
    text.size.width @= width
    text.runs @= runs
    text
  }
}
