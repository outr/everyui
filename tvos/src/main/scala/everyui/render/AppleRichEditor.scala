package everyui.render

import everyui.component.{Component, ScrollContainer}
import everyui.event.{KeyEvent, Modifiers}
import everyui.focus.Focus
import everyui.font.Faces
import everyui.keymap.Keymap
import everyui.rich.{BlockKind, Mark, RichBlock, RichChange, RichDoc, RichImage, RichInline, RichInput, RichLook, RichPos,
  RichRange}
import everyui.tvos.*

/** A rich document's editing surface on an iPhone or an iPad (`Nodes.richEditor`, `everyui.rich.RichTextEditor`), as
  * `WebRichEditor` is the web's: a UITextView of the runtime's (`WritingBox`, swift/runtime/RichRuntime.swift), told the
  * blocks that changed (`RichChange`) and how they look, and saying what the person does in the document's places. */
final class AppleRichEditor(sg: SGNode) {
  private var doc: RichDoc = RichDoc.empty
  private var hearing: RichInput => Unit = _ => ()
  private var keying: KeyEvent => Boolean = _ => false
  // frames left in which the caret is brought into view after an edit, and how the window's height stops being heard
  private var revealLeft = 0
  private var heightWatch: () => Unit = null

  uiRichOnInput(sg, (kind: String, at: List[Int], words: List[String]) => heard(kind, AppleRichEditor.range(at), words))
  uiRichOnKey(sg, (name: String) => key(name))
  uiRichOnCopy(sg, (at: List[Int]) => {
    val taken = doc.slice(AppleRichEditor.range(at))
    List(taken.html, taken.plain)
  })
  uiRichOnPictures(sg, (at: List[Int], types: List[String], bytes: List[Array[Byte]]) => {
    hearing(RichInput.Pictures(AppleRichEditor.range(at), types.zip(bytes)))
    edited()
  })

  def hear(f: RichInput => Unit): Unit = hearing = f
  def keyed(f: KeyEvent => Boolean): Unit = keying = f
  def heights(f: Double => Unit): Unit = uiRichOnHeight(sg, f)
  def focusHeard(f: () => Unit): Unit = uiRichOnFocus(sg, f)

  def draw(next: RichDoc, selection: RichRange): Unit = {
    val change = RichChange.between(doc.blocks, next.blocks)
    doc = next
    val fields = change.blocks.toList.flatMap(b => AppleRichEditor.fields(b))
    if (change.blocks.exists(b => AppleRichEditor.pictured(b))) ApplePictures.lend()
    uiRichDraw(sg, change.from, change.removed, fields, AppleRichEditor.places(selection))
  }

  def look(l: RichLook, placeholder: String, readOnly: Boolean): Unit = {
    // the system's own faces where the theme names no family, as the web has them
    def file(weight: Int): String = if (l.family.isEmpty) "" else Faces(l.family, weight).file
    def slanted(weight: Int): String =
      if (l.family.isEmpty) "" else Faces.italic(l.family, weight).map(_.file).getOrElse("")
    uiRichLook(sg, List(l.size.toString, file(400), file(700), slanted(400), slanted(700), Faces("Roboto Mono", 400).file,
      Faces("Roboto Mono", 700).file, l.text.toHexAlpha, l.muted.toHexAlpha, l.accent.toHexAlpha,
      l.codeBackground.toHexAlpha, l.quoteBar.toHexAlpha, l.lineBox.toString, placeholder), readOnly)
  }

  def ghost(at: RichPos, lines: List[String]): Unit = uiRichGhost(sg, at.block, at.offset, lines)

  /** The keyboard given to it, its caret kept in view as the window grows shorter under the keyboard. */
  def focus(selection: RichRange): Unit = {
    uiRichFocus(sg, AppleRichEditor.places(selection))
    if (heightWatch == null) {
      val root = everyui.ui
      val watch = root.size.height.attach(_ => edited())
      heightWatch = () => root.size.height.reactions -= watch
    }
  }
  def blur(): Unit = {
    if (heightWatch != null) {
      heightWatch()
      heightWatch = null
    }
    uiRichBlur(sg)
  }

  def selection(): RichRange = AppleRichEditor.range(uiRichSelection(sg))

  /** For a check (the example's demo=richedit): worked as a keyboard works it, where the build is made to be driven. */
  def attempt(what: String, words: String): String = uiRichTry(sg, what, words)

  private def heard(kind: String, range: RichRange, words: List[String]): Unit = {
    val first = words.headOption.getOrElse("")
    val second = words.drop(1).headOption.getOrElse("")
    if (kind == "selected") hearing(RichInput.Selected(range))
    else if (kind == "link") hearing(RichInput.LinkPressed(first))
    else {
      // (words the person typed: no double-tap of a modifier spans them)
      Keymap.taps.typed()
      if (kind == "typed") hearing(RichInput.Typed(range, first))
      else if (kind == "deleted") hearing(RichInput.Deleted(range, first == "b", second == "w"))
      else if (kind == "split") hearing(RichInput.Split(range))
      else if (kind == "break") hearing(RichInput.LineBreak(range))
      else if (kind == "pasted") hearing(RichInput.Pasted(range, first, second))
      else if (kind == "command") hearing(RichInput.Command(first))
      edited()
    }
  }

  // a key going down in it: the editor's keys asked, Command standing for the primary modifier an iPad's keyboard has
  // it for, where the keymap takes Ctrl for it
  private def key(name: String): Boolean = {
    val held = Platform.modifiers()
    val swapped = held.meta && !held.ctrl && !Platform.commandKey()
    val as = if (swapped) Modifiers(true, false, held.alt, held.shift) else held
    keying(Keymap.event(name, as, Platform.optionKey(), "rich"))
  }

  // ---- the caret kept in view in what scrolls about it, as a field's is (InputView.showCaret) ----

  private def edited(): Unit = {
    val going = revealLeft > 0
    revealLeft = everyui.component.InputView.revealFrames
    if (!going) Platform.afterTurn(() => revealStep())
  }
  private def revealStep(): Unit = if (revealLeft > 0) {
    revealLeft -= 1
    showCaret()
    if (revealLeft > 0) Platform.nextFrame(() => revealStep())
  }
  private def showCaret(): Unit = Focus.focused().filter(c => c.node.rich eq this).foreach { surface =>
    val top = uiRichCaretTop(sg)
    val tall = uiRichCaretHeight(sg)
    if (tall > 0.0) {
      var at: Option[Component] = surface.parent()
      while (at.nonEmpty) {
        at.get match {
          case s: ScrollContainer =>
            if (s.horizontal) s.revealSpan(surface.absoluteLeft, surface.size.width())
            else s.revealSpan(surface.absoluteTop + top, tall)
          case _ => ()
        }
        at = at.get.parent()
      }
    }
  }
}

object AppleRichEditor {
  private[render] def range(at: List[Int]): RichRange =
    if (at.length < 4) RichRange.at(RichPos(0, 0)) else RichRange(RichPos(at(0), at(1)), RichPos(at(2), at(3)))
  private[render] def places(r: RichRange): List[Int] = List(r.start.block, r.start.offset, r.end.block, r.end.offset)

  private[render] def pictured(b: RichBlock): Boolean = b.kind match {
    case BlockKind.Picture(_) => true
    case _ => b.inlines.exists {
      case RichInline.Image(_, _) => true
      case _ => false
    }
  }

  /** A block as the runtime reads one (`uiRichDraw`): its kind, its depth and how many pieces it has, then seven for
    * each. */
  private[render] def fields(b: RichBlock): List[String] = b.kind match {
    case BlockKind.Rule => List("r", "0", "0")
    case BlockKind.Picture(image) => List("i", "0", "1") ++ picture(image, Set.empty[Mark])
    case kind =>
      val name = kind match {
        case BlockKind.Heading(level) => "h" + math.max(1, math.min(3, level)).toString
        case BlockKind.Bullet(_) => "b"
        case BlockKind.Numbered(_) => "n"
        case BlockKind.Quote => "q"
        case BlockKind.Code(_) => "c"
        case _ => "p"
      }
      val pieces = b.inlines.toList
      List(name, BlockKind.depth(kind).getOrElse(0).toString, pieces.length.toString) ++ pieces.flatMap {
        case RichInline.Text(words, marks) => List(words, letters(marks), Mark.link(marks).getOrElse(""), "", "", "", "")
        case RichInline.Image(image, marks) => picture(image, marks)
      }
  }

  private def letters(marks: Set[Mark]): String =
    (if (marks.contains(Mark.Bold)) "b" else "") + (if (marks.contains(Mark.Italic)) "i" else "") +
      (if (marks.contains(Mark.Underline)) "u" else "") + (if (marks.contains(Mark.Strike)) "s" else "") +
      (if (marks.contains(Mark.Code)) "c" else "")

  private def picture(image: RichImage, marks: Set[Mark]): List[String] =
    List("", letters(marks) + "p", Mark.link(marks).getOrElse(""), Platform.address(image.source), image.alt,
      image.width.map(_.toString).getOrElse(""), image.height.map(_.toString).getOrElse(""))
}
