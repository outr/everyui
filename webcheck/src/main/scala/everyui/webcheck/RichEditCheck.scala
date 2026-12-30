package everyui.webcheck

import fabric.*
import rapid.*

import java.nio.file.Paths
import scala.concurrent.duration.*

/** A message written in a rich-text editor inside a thread that scrolls, in a headless, muted Chrome at 1000 by 757,
  * by the protocol's own keys and a paste (Matt, 2026-12-03: writing an email, the editor grew to its maxHeight of 700
  * and stopped following the caret, which went on down out of the window, its own scroll and the thread's both still
  * at 0). The rich page (webcheck/rich-page): room above, the editor, room below. After every edit the editor makes
  * itself the caret must show in the editor's own scroll, in every scroll it is in and in the window:
  *
  *  - thirty Enters, a line typed after each, and both scrolls moved on with it;
  *  - a key typed where the caret already shows moves no scroll;
  *  - forty lines pasted at the start, the caret after them;
  *  - a mark by Primary+B at the end with both scrolls away from it, and a heading made by the app's command.
  *
  * First, in the page's composer's line (a rich-text editor 40 high, growing to 360: Voidcraft's composer, 2026-12-19),
  * that its height follows its words both ways and a single line sits at its box's middle, as a field's line does:
  * empty, one line, three lines grown and deleted again, emptied by the app as a message sent is, and a suggestion of
  * four lines offered and taken away, or put away by typing. Then in two composers, a rich one and a plain one
  * (Voidcraft, 2026-12-20: a grown rich composer's last line sat 6.3 px under its controls), that the middle of the
  * field's last line is within a pixel of Send's, empty, with one, two and three lines (Shift+Enter) and emptied again,
  * the card back to its height.
  *
  * Then (Voidcraft, 2026-12-29) that the rich composer's formatting and emoji buttons leave its line for the "+" menu as
  * it is written in, the field keeping the browser's focus and its caret, and that "Formatting" there, clicked, turns the
  * toolbar over and gives both back.
  *
  * Then (Voidcraft, 2026-12-25) that a suggestion in the rich composer stands where the same words do once typed, line for
  * line, read either way; and that a tab reached back from its own close button has the browser's focus.
  *
  * Last, the app's chords of Alt and a letter while a field has the focus, the rich editor and a composer's box of lines:
  * Alt+K runs its command and is kept from the browser (Firefox opens a menu by it), Alt+J, which runs nothing, and AltGr's
  * character are left to it. And the page loaded again as a Mac's, where Option and a letter types a character: Option+K
  * ("˚") is the field's until the app lets a command win over all but letters, and Option+A ("å") still is then.
  *
  * Exits 1 where a check fails.
  *
  *   RichEditCheck <page dir> [--chrome <binary>]
  */
object RichEditCheck extends RapidApp {
  private val usage = "usage: RichEditCheck <page dir> [--chrome <binary>]"

  // the editor's words (`c`), its own scroll (`o`) and the thread it is in (`t`): the nearest scroll around it
  private val found: String = "var c = document.querySelector('.everyui-rich'), o = c.parentElement, t = o.parentElement; " +
    "while (t && !(/(auto|scroll)/.test(getComputedStyle(t).overflowY) && t.scrollHeight > t.clientHeight)) " +
    "t = t.parentElement; "

  // where the caret is drawn, as the editor finds it, and whether it shows in every scroll around it and the window:
  // [shows, its top, its bottom, the editor's scroll, the thread's]
  private val caret: String = found +
    "var s = getSelection(); if (!s.rangeCount) return [false, -1, -1, o.scrollTop, t ? t.scrollTop : -1]; " +
    "var r = document.createRange(); r.setStart(s.focusNode, s.focusOffset); r.collapse(true); " +
    "var b = r.getClientRects()[0]; " +
    "if (!b || (b.height === 0 && b.width === 0)) { var n = s.focusNode; " +
    "  var at = n.nodeType === 1 && s.focusOffset < n.childNodes.length ? n.childNodes[s.focusOffset] : n; " +
    "  var e = at.nodeType === 1 ? at : at.parentNode; b = e.getBoundingClientRect(); " +
    "  if (b.height === 0) b = e.closest('[data-b]').getBoundingClientRect(); } " +
    "var shows = b.top >= -0.5 && b.bottom <= innerHeight + 0.5; " +
    "for (var p = o; p; p = p.parentElement) { var st = getComputedStyle(p).overflowY; " +
    "  if (/(auto|scroll)/.test(st)) { var q = p.getBoundingClientRect(), top = q.top + p.clientTop; " +
    "    if (b.top < top - 0.5 || b.bottom > top + p.clientHeight + 0.5) shows = false; } } " +
    "return [shows, b.top, b.bottom, o.scrollTop, t ? t.scrollTop : -1]"

  // the composer's line (the page's last `.everyui-rich`): its height, and how far the middle of its first line is
  // from its box's: [height, off]
  private val lineNow: String = "var ls = document.querySelectorAll('.everyui-rich'), lc = ls[ls.length - 1], " +
    "lo = lc.parentElement, q = lo.getBoundingClientRect(), b = lc.querySelector('[data-b]').getBoundingClientRect(); " +
    "return [everyuiLine.height(), (b.top + b.bottom) / 2 - (q.top + q.bottom) / 2]"

  // a composer's field (the rich one's words, the page's second `.everyui-rich`, or the plain one's textarea), how far
  // the middle of its last line is from Send's beside it, and the heights of the field and its card (the nearest box
  // round the field and Send): [off, field, card]
  private def composerNow(rich: Boolean): String =
    "var f = " + (if (rich) "document.querySelectorAll('.everyui-rich')[1]" else "document.querySelector('textarea')") +
    ", card = f.parentElement, a = null; " +
    "while (card && !(a = card.querySelector('[aria-label=\"Send\"]'))) card = card.parentElement; " +
    "var cs = getComputedStyle(f), lh = parseFloat(cs.lineHeight) || parseFloat(cs.fontSize) * 1.2, " +
    "fr = f.getBoundingClientRect(), ar = a.getBoundingClientRect(), last; " +
    "if (f.tagName === 'TEXTAREA') { var pt = parseFloat(cs.paddingTop) || 0, pb = parseFloat(cs.paddingBottom) || 0, " +
    "  n = Math.max(1, Math.round((f.scrollHeight - pt - pb) / lh)); last = fr.top + pt + (n - 0.5) * lh; } " +
    "else { var bs = Array.from(f.querySelectorAll('[data-b]')).filter(function(e) { " +
    "  return e.getBoundingClientRect().height > 0; }); last = bs[bs.length - 1].getBoundingClientRect().bottom - lh / 2; } " +
    "return [last - (ar.top + ar.height / 2), fr.height, card.getBoundingClientRect().height]"

  // where the lines of `words` stand, in the rich composer's suggestion or, `written`, in its field: the first line's
  // left, right and top, the last's top, and how many there are; nothing where no such words show
  // (a space alone at a line's end, which the field keeps past the wrap, is no line's words)
  private def linesOf(words: String, written: Boolean): String =
    "var f = document.querySelectorAll('.everyui-rich')[1], w = '" + words + "', t, found = null, " +
    "it = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT); " +
    "while (t = it.nextNode()) if (t.data.trim() === w && f.contains(t) === " + written + " && " +
    "  t.parentElement.checkVisibility({visibilityProperty: true})) found = t; " +
    "if (!found) return []; var r = document.createRange(); r.selectNodeContents(found); " +
    "var rs = Array.from(r.getClientRects()).filter(function(q) { return q.width > 8; }), a = rs[0], z = rs[rs.length - 1]; " +
    "return [a.left, a.right, a.top, z.top, new Set(rs.map(function(q) { return Math.round(q.top); })).size]"

  // what holds the browser's focus, as a screen reader is told of it: its role and its words
  private val holding: String =
    "var a = document.activeElement; return a === document.body ? 'nothing' : a.getAttribute('role') + ' ' + " +
    "(a.getAttribute('aria-label') || a.textContent.trim())"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html").toUri.toString
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[richedit] ok " else "[richedit] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    DevTools.around(chrome) { browser =>
      def all(tasks: List[Task[Unit]]): Task[Unit] = tasks.foldLeft(Task.unit)((a, b) => a.flatMap(_ => b))
      case class Caret(shows: Boolean, top: Double, bottom: Double, own: Double, thread: Double) {
        override def toString: String = "caret " + math.round(top) + " to " + math.round(bottom) + ", editor at " +
          math.round(own) + ", thread at " + math.round(thread)
      }
      def where: Task[Caret] = browser.value(caret).map(_.asVector).map(v =>
        Caret(v(0).asBoolean, v(1).asDouble, v(2).asDouble, v(3).asDouble, v(4).asDouble))
      // past the editor's own drawing, its height followed and the frame after
      def settle: Task[Unit] = Task.sleep(150.millis)
      def key(name: String, code: Int, text: String = "", modifiers: Int = 0, at: String = ""): Task[Unit] = {
        val physical = if (at.nonEmpty) at else name
        for {
          _ <- browser.send("Input.dispatchKeyEvent", obj("type" -> str(if (text.isEmpty) "rawKeyDown" else "keyDown"),
            "key" -> str(name), "code" -> str(physical), "windowsVirtualKeyCode" -> num(code), "modifiers" -> num(modifiers),
            "text" -> str(text), "unmodifiedText" -> str(text)))
          _ <- browser.send("Input.dispatchKeyEvent", obj("type" -> str("keyUp"), "key" -> str(name), "code" -> str(physical),
            "windowsVirtualKeyCode" -> num(code), "modifiers" -> num(modifiers)))
          _ <- settle
        } yield ()
      }
      def enter: Task[Unit] = key("Enter", 13, "\r")
      def lineBreak: Task[Unit] = key("Enter", 13, "\r", modifiers = 8)
      // the composer's line: a line tall (40) and its first line's middle within a pixel of its box's
      case class Level(height: Double, off: Double) {
        def ok: Boolean = math.abs(height - 40.0) < 0.5 && math.abs(off) <= 1.0
        override def toString: String = "height " + height + ", its line " + (math.round(off * 10.0) / 10.0) +
          " from the middle"
      }
      def level: Task[Level] = browser.value(lineNow).map(_.asVector).map(v => Level(v(0).asDouble, v(1).asDouble))
      def typed(words: String): Task[Unit] = browser.insertText(words).flatMap(_ => settle)
      // each box from the editor's scroll out: its overflow, its heights, its scroll and its top
      def chainNow: Task[String] = browser.value(found + "var out = []; " +
        "for (var p = o; p; p = p.parentElement) { var q = p.getBoundingClientRect(); " +
        "out.push(p.className + ' ' + getComputedStyle(p).overflowY + ' sh=' + p.scrollHeight + ' ch=' + p.clientHeight + " +
        "' st=' + p.scrollTop + ' top=' + q.top); } return out.join(' | ')").map(_.toString)
      def js(body: String): Task[Unit] = browser.value(body + "; return 0").flatMap(_ => settle)
      // a composer's last line against Send, as it grows and is emptied again
      case class Beside(off: Double, field: Double, card: Double) {
        def ok: Boolean = math.abs(off) <= 1.0
        override def toString: String = "its last line " + (math.round(off * 10.0) / 10.0) + " from Send's middle, " +
          "the field " + field + " high, the card " + card
      }
      def beside(rich: Boolean): Task[Beside] = browser.value(composerNow(rich)).map(_.asVector).map(v =>
        Beside(v(0).asDouble, v(1).asDouble, v(2).asDouble))
      def composerLevel(rich: Boolean): Task[Unit] = {
        val which = if (rich) "the rich composer" else "the plain composer"
        val field = if (rich) "document.querySelectorAll('.everyui-rich')[1]" else "document.querySelector('textarea')"
        for {
          _ <- js("everyuiComposers.focus(" + rich + ")")
          _ <- Task.sleep(300.millis)
          empty <- beside(rich)
          _ = check(which + ", empty: its line level with Send (" + empty + ")", empty.ok)
          _ <- typed("one")
          one <- beside(rich)
          _ = check(which + ", one line (" + one + ")", one.ok)
          _ <- all(List(lineBreak, typed("two")))
          two <- beside(rich)
          _ = check(which + ", two lines: grown, its last line level with Send (" + two + ")",
            two.ok && two.card > one.card)
          _ <- all(List(lineBreak, typed("three")))
          three <- beside(rich)
          _ = check(which + ", three lines: grown, its last line level with Send (" + three + ")",
            three.ok && three.card > two.card)
          _ <- js(if (rich) "getSelection().selectAllChildren(" + field + ")" else field + ".select()")
          _ <- key("Backspace", 8)
          emptied <- beside(rich)
          _ = check(which + ", emptied: as tall as it was empty, its line level with Send (" + emptied + ")",
            emptied.ok && math.abs(emptied.card - empty.card) < 0.5)
        } yield ()
      }
      // a key's press as the page left it: how many commands the page has run, and whether it was kept from the browser
      // a suggestion of `words` in the empty rich composer, and the same words typed: line for line in the same place
      def suggested(words: String, way: String): Task[Unit] = for {
        _ <- js("everyuiComposers.empty()")
        _ <- js("everyuiComposers.focus(true)")
        _ <- js("everyuiComposers.suggest('" + words + "')")
        offered <- browser.value(linesOf(words, written = false)).map(_.asVector.map(_.asDouble))
        _ <- js("everyuiComposers.suggest('')")
        _ <- typed(words)
        written <- browser.value(linesOf(words, written = true)).map(_.asVector.map(_.asDouble))
        _ = check("a suggestion read " + way + " stands where its words do once typed, line for line (" +
          offered.mkString(", ") + "; " + written.mkString(", ") + ")", offered.size == 5 && written.size == 5 &&
          written(4) > 1.0 && offered.zip(written).forall((a, b) => math.abs(a - b) <= 1.0))
        _ <- js("everyuiComposers.empty()")
      } yield ()
      // a click of the mouse in the middle of the element `what` is; whether it found anything
      def click(what: String): Task[Boolean] = browser.value("var e = " + what + "; if (!e) return []; " +
        "var r = e.getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2]").map(_.asVector.map(_.asDouble))
        .flatMap { at =>
          def mouse(kind: String): Task[Unit] = browser.send("Input.dispatchMouseEvent", obj("type" -> str(kind),
            "x" -> num(at(0)), "y" -> num(at(1)), "button" -> str(if (kind == "mouseMoved") "none" else "left"),
            "clickCount" -> num(if (kind == "mouseMoved") 0 else 1))).map(_ => ())
          if (at.isEmpty) Task.pure(false)
          else all(List(mouse("mouseMoved"), mouse("mousePressed"), mouse("mouseReleased"), Task.sleep(300.millis))).map(_ => true)
        }
      // the rich composer's buttons gone into its "+" menu, and back, as it is written in
      def folded: Task[Unit] = {
        val field = "document.querySelectorAll('.everyui-rich')[1]"
        val plus = "(function() { var card = " + field + "; while (card && !card.querySelector('[aria-label=\"Send\"]')) " +
          "card = card.parentElement; return card.querySelector('[aria-label=\"Add\"]'); })()"
        val beside = "(function() { var card = " + field + "; while (card && !card.querySelector('[aria-label=\"Send\"]')) " +
          "card = card.parentElement; return card.querySelectorAll('[aria-label=\"Formatting\"]').length; })()"
        val entry = "Array.from(document.querySelectorAll('[role=menuitemcheckbox]')).find(function(e) { " +
          "return e.getAttribute('aria-label') === 'Formatting'; })"
        def now: Task[(String, Boolean, Int)] = browser.value("return [everyuiComposers.written(), " +
          field + ".contains(document.activeElement), window.everyuiLeft]").map(_.asVector)
          .map(v => (v(0).asString, v(1).asBoolean, v(2).asInt))
        for {
          _ <- js("everyuiComposers.empty()")
          _ <- js("everyuiComposers.focus(true)")
          _ <- typed("hello world")
          _ <- all((1 to 5).toList.map(_ => key("ArrowLeft", 37)))
          _ <- js("window.everyuiLeft = 0; " + field + ".addEventListener('blur', function() { window.everyuiLeft++; })")
          before <- browser.value("return " + beside).map(_.asInt)
          _ <- js("everyuiComposers.fold(true)")
          after <- browser.value("return " + beside).map(_.asInt)
          _ <- typed("big ")
          kept <- now
          _ = check("the formatting button leaves the line for the \"+\" menu as one writes, the caret and focus kept (" +
            before + " to " + after + "; " + kept + ")", before == 1 && after == 0 && kept == ("hello big world", true, 0))
          opened <- click(plus)
          off <- browser.value("var e = " + entry + "; return e ? e.getAttribute('aria-checked') : 'none'").map(_.asString)
          chosen <- click(entry)
          _ <- typed("new ")
          on <- now
          shown <- browser.value("return everyuiComposers.formatting()").map(_.asBoolean)
          _ = check("\"Formatting\" in the \"+\" menu shows the toolbar and gives the words back their caret (" + off + "; " +
            on + ")", opened && off == "false" && chosen && shown && on._1 == "hello big new world" && on._2)
          _ <- click(plus)
          ticked <- browser.value("var e = " + entry + "; return e ? e.getAttribute('aria-checked') : 'none'").map(_.asString)
          _ <- click(entry)
          _ <- typed("old ")
          put <- now
          hidden <- browser.value("return everyuiComposers.formatting()").map(b => !b.asBoolean)
          _ = check("and, ticked, puts it away again (" + ticked + "; " + put + ")",
            ticked == "true" && hidden && put._1 == "hello big new old world" && put._2)
          _ <- js("everyuiComposers.fold(false)")
          again <- browser.value("return " + beside).map(_.asInt)
          _ = check("the button is back on the line (" + again + ")", again == 1)
          _ <- js("everyuiComposers.empty()")
        } yield ()
      }
      def watchKeys: Task[Unit] = js("window.everyuiKept = null; " +
        "window.addEventListener('keydown', function(e) { window.everyuiKept = e.defaultPrevented; })")
      def pressed(name: String, code: Int, at: String, modifiers: Int): Task[(Int, Boolean)] = for {
        before <- browser.value("return everyuiRich.ran()").map(_.asInt)
        _ <- key(name, code, modifiers = modifiers, at = at)
        now <- browser.value("return [everyuiRich.ran(), window.everyuiKept === true]").map(_.asVector)
      } yield (now(0).asInt - before, now(1).asBoolean)
      val commanded = (1, true)
      val untouched = (0, false)
      def ready(times: Int): Task[Unit] = DevTools.until(
        Task(browser.lines.toArray.count(_.toString.contains("rich page ready")) >= times), 30.0)(identity).map(_ => ())
      def altKeys(where: String): Task[Unit] = for {
        bound <- pressed("k", 75, "KeyK", 1)
        _ = check("Alt+K in " + where + " runs its command and is kept from the browser " + bound, bound == commanded)
        unbound <- pressed("j", 74, "KeyJ", 1)
        _ = check("Alt+J in " + where + ", which runs nothing, is left to the browser " + unbound, unbound == untouched)
        graph <- pressed("&", 75, "KeyK", 3)
        _ = check("AltGr's character in " + where + " is left to the browser " + graph, graph == untouched)
      } yield ()
      for {
        _ <- browser.size(1000, 757)
        _ <- browser.navigate(page)
        _ <- DevTools.until(Task(browser.lines.toArray.exists(_.toString.contains("rich page ready"))), 30.0)(identity)
        // the composer's line: a line tall and level while it holds a line, grown by more, and back as they go
        _ <- js("everyuiLine.focus()")
        _ <- Task.sleep(300.millis)
        empty <- level
        _ = check("an empty composer's line is a line tall, its hint at the box's middle (" + empty + ")", empty.ok)
        _ <- typed("Hello")
        one <- level
        _ = check("a line typed sits at the box's middle (" + one + ")", one.ok)
        _ <- all(List(lineBreak, typed("two"), lineBreak, typed("three")))
        three <- level
        _ = check("three lines grow it (" + three + ")", three.height > 60.0)
        _ <- js("var ls = document.querySelectorAll('.everyui-rich'); getSelection().selectAllChildren(ls[ls.length - 1])")
        _ <- key("Backspace", 8)
        deleted <- level
        left <- browser.value("return everyuiLine.markdown()").map(_.asString)
        _ = check("its lines deleted, it is a line tall again, its hint at the middle (" + deleted + ")",
          left.trim.isEmpty && deleted.ok)
        _ <- all(List(typed("one"), lineBreak, typed("two"), lineBreak, typed("three")))
        written <- level
        _ <- js("everyuiLine.set('')")
        sent <- level
        _ = check("emptied as a message is sent, it is a line tall again (" + written + "; " + sent + ")",
          written.height > 60.0 && sent.ok)
        _ <- js("everyuiLine.suggest('Alpha\\n\\nBeta\\n\\nGamma\\n\\nDelta')")
        offered <- level
        _ <- js("everyuiLine.suggest('')")
        withdrawn <- level
        _ = check("a suggestion of four lines grows it, and taken away it is a line tall again (" + offered + "; " +
          withdrawn + ")", offered.height > 60.0 && withdrawn.ok)
        _ <- js("everyuiLine.suggest('Alpha\\n\\nBeta\\n\\nGamma\\n\\nDelta')")
        _ <- typed("x")
        overtyped <- level
        typedMd <- browser.value("return everyuiLine.markdown()").map(_.asString)
        _ = check("a suggestion put away by typing leaves a line, at the middle (" + overtyped + ")",
          typedMd == "x" && overtyped.ok)
        _ <- js("everyuiLine.set('')")
        // the composers: the last line level with Send at every height, rich and plain alike
        _ <- composerLevel(rich = true)
        _ <- composerLevel(rich = false)
        _ <- suggested("Tell me more about how the plan for the week after next was made and who asked for it and why", "left to right")
        _ <- js("everyuiComposers.rightToLeft(true)")
        _ <- suggested("ספר לי עוד על התוכנית לשבוע הבא ומי ביקש אותה ומה היא תעלה לנו אם נמשיך בה עד סוף השנה הבאה", "right to left")
        _ <- js("everyuiComposers.rightToLeft(false)")
        _ <- folded
        // to a tab's close button and back: the browser's focus on the tab again, for a reader to hear
        _ <- js("everyuiTabs.focus()")
        tab <- browser.value(holding).map(_.asString)
        _ <- key("Tab", 9)
        close <- browser.value(holding).map(_.asString)
        _ <- key("Tab", 9, modifiers = 8)
        back <- browser.value(holding).map(_.asString)
        _ = check("a tab reached back from its close button has the browser's focus (" + tab + "; " + close + "; " + back +
          ")", tab.startsWith("tab") && close != tab && close != "nothing" && back == tab)
        _ <- js("everyuiRich.focus()")
        _ <- Task.sleep(300.millis)
        _ <- typed("Line 0")
        // thirty Enters, a line after each: the caret shows after every one
        seen <- (1 to 30).toList.foldLeft(Task.pure(List.empty[(Int, Caret)])) { (acc, i) =>
          acc.flatMap(list => for {
            _ <- enter
            after <- where
            // (where it is hidden, the scrolls around it said, for whoever reads the log)
            _ <- if (after.shows) Task.unit else chainNow.map(c => println("[richedit] hidden after Enter " + i + ": " + c))
            _ <- typed("Line " + i)
            typedAt <- where
          } yield list :+ (i -> after) :+ (i -> typedAt))
        }
        hidden = seen.filterNot(_._2.shows)
        _ = check("thirty Enters keep the caret in view (" + seen.last._2 + ")" + hidden.headOption.map { case (i, c) =>
          ": hidden after Enter " + i + ", " + c }.getOrElse(""), hidden.isEmpty)
        last = seen.last._2
        md <- browser.value("return everyuiRich.markdown()").map(_.asString)
        _ = check("the thirty-one lines written (" + md.split("\n\n").length + ")", md.split("\n\n").length == 31)
        _ = check("the editor's own scroll and the thread's both moved on with it (" + last + ")",
          last.own > 0.0 && last.thread > 0.0)
        // a key where the caret shows moves nothing
        before <- where
        _ <- typed("!")
        after <- where
        _ = check("a key typed where the caret shows scrolls nothing (" + before + "; " + after + ")",
          after.shows && after.own == before.own && after.thread == before.thread)
        // forty lines pasted at the start: the caret after them, in view
        _ <- js(found + "o.scrollTop = 0; if (t) t.scrollTop = 0; var first = c.querySelector('[data-b]'); " +
          "getSelection().collapse(first, 0)")
        start <- where
        _ = check("the caret at the start shows (" + start + ")", start.shows)
        _ <- js("var d = new DataTransfer(); d.setData('text/plain', Array.from({ length: 40 }, " +
          "function(_, i) { return 'Pasted ' + i; }).join('\\n')); document.querySelector('.everyui-rich')" +
          ".dispatchEvent(new ClipboardEvent('paste', { clipboardData: d, bubbles: true, cancelable: true }))")
        pasted <- where
        md2 <- browser.value("return everyuiRich.markdown()").map(_.asString)
        _ = check("forty lines pasted at the start keep the caret, after them, in view (" + pasted + ")",
          pasted.shows && md2.contains("Pasted 39") && pasted.own > 0.0)
        // a mark at the end, both scrolls away from it
        _ <- js(found + "var blocks = c.querySelectorAll('[data-b]'), b = blocks[blocks.length - 1]; " +
          "var w = document.createTreeWalker(b, NodeFilter.SHOW_TEXT), n, l = null; while ((n = w.nextNode())) l = n; " +
          "getSelection().setBaseAndExtent(l, 0, l, l.length)")
        _ <- js(found + "o.scrollTop = 0; if (t) t.scrollTop = 0")
        away <- where
        _ = check("the caret scrolled out of view first (" + away + ")", !away.shows)
        _ <- key("b", 66, modifiers = 2, at = "KeyB")
        marked <- where
        md3 <- browser.value("return everyuiRich.markdown()").map(_.asString)
        _ = check("Primary+B brings the caret into view (" + marked + ")", marked.shows && md3.contains("**"))
        _ <- js(found + "o.scrollTop = 0; if (t) t.scrollTop = 0")
        _ <- js("everyuiRich.heading()")
        headed <- where
        md4 <- browser.value("return everyuiRich.markdown()").map(_.asString)
        _ = check("a heading made by the app's command keeps the caret in view (" + headed + ")",
          headed.shows && md4.contains("\n# "))
        // and once it shows, another format moves nothing
        held <- where
        _ <- key("i", 73, modifiers = 2, at = "KeyI")
        still <- where
        _ = check("a format where the caret shows scrolls nothing (" + held + "; " + still + ")",
          still.shows && still.own == held.own && still.thread == held.thread)
        // the app's chords of Alt and a letter, in the rich editor and in a box of lines
        _ <- watchKeys
        _ <- js("everyuiRich.focus()")
        _ <- altKeys("the rich editor")
        _ <- js("everyuiComposers.focus(false)")
        _ <- altKeys("a box of lines")
        // the page as a Mac's, where Option types a character
        _ <- browser.send("Emulation.setUserAgentOverride", obj("userAgent" -> str(
          "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36")))
        _ <- browser.navigate(page)
        _ <- ready(2)
        _ <- watchKeys
        _ <- js("everyuiRich.focus()")
        typedK <- pressed("˚", 75, "KeyK", 1)
        _ = check("on a Mac Option+K in the rich editor is its character " + typedK, typedK == untouched)
        _ <- js("everyuiRich.letters()")
        wonK <- pressed("˚", 75, "KeyK", 1)
        _ = check("and its command where only a letter comes first " + wonK, wonK == commanded)
        typedA <- pressed("å", 65, "KeyA", 1)
        _ = check("where Option+A, a letter, is still typed " + typedA, typedA == untouched)
        errors = browser.lines.toArray.map(_.toString).filter(l => l.toLowerCase.contains("uncaught") || l.contains("ERROR"))
        _ = check("no error left uncaught" + errors.headOption.map(": " + _).getOrElse(""), errors.isEmpty)
      } yield ()
    }.map { _ =>
      println(if (failed.isEmpty) "[richedit] all passed" else "[richedit] failed: " + failed.mkString("; "))
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
