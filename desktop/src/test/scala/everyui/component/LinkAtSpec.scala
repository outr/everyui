package everyui.component

import everyui.chat.{ChatEntry, Participant, Transcript}
import everyui.event.{Pointer, PointerKind}
import everyui.focus.Focus
import everyui.i18n.Words
import everyui.list.ListPoint
import everyui.markdown.MarkdownView
import everyui.menu.MenuItem
import everyui.seam.{Action, ActionProvider}
import everyui.text.{TextLink, TextRun}
import everyui.{FxSpec, ui}
import reactify.*

/** The link under the pointer: `RichText.linkAt` and `MarkdownView.linkAt` find the link whose letters are under a
  * point, all its words, on either line of one that wraps, and none between two links or beside the words; a list's
  * context menu is handed it (`ListPoint.link`), and a transcript's leads with Copy link address for it
  * (`Link.menuActions`), which the app replaces, adds to or takes away, and which is never offered for a link of the
  * app's own. What the machine's clipboard held before is put back after. */
class LinkAtSpec extends FxSpec {
  private var before: Option[java.util.Map[javafx.scene.input.DataFormat, AnyRef]] = None

  override def beforeAll(): Unit = {
    super.beforeAll()
    before = Some(fx {
      val clipboard = javafx.scene.input.Clipboard.getSystemClipboard
      val kept = new java.util.HashMap[javafx.scene.input.DataFormat, AnyRef]()
      clipboard.getContentTypes.forEach(t => Option(clipboard.getContent(t)).foreach(c => kept.put(t, c)))
      kept
    })
  }

  override def afterAll(): Unit = {
    before.foreach(kept => fx(javafx.scene.input.Clipboard.getSystemClipboard.setContent(kept)))
    super.afterAll()
  }

  private val docs = "https://docs.example.com/guide"
  private val site = "https://b.example.com"

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
    }
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      c.dispose()
      Focus.focused @= None
    }
  }

  private def paragraph(width: Double, runs: List[TextRun]): RichText = fx(RichText(runs, width))

  // every point of `c`'s box, `step` apart, with the link `at` finds there, in `c`'s own coordinates (on the FX thread)
  private def scan(c: Component, step: Int)(at: (Double, Double) => Option[TextLink]): Vector[(Double, Double, TextLink)] = {
    val w = c.size.width().toInt
    val h = c.size.height().toInt
    (for {
      y <- 0 until h by step
      x <- 0 until w by step
      l <- at(x.toDouble, y.toDouble)
    } yield (x.toDouble, y.toDouble, l)).toVector
  }

  // `xs` with each run of the same value taken as one
  private def runsOf[T](xs: Seq[T]): List[T] = xs.foldLeft(List.empty[T])((out, x) =>
    if (out.nonEmpty && out.last == x) out else out :+ x)

  "A RichText" should {
    "find each link along its line, and none before, between or after them" in {
      val text = paragraph(600.0, List(TextRun("See "), TextRun("the docs", href = docs), TextRun(" and "),
        TextRun("the site", href = site), TextRun(" today.")))
      onScreen(text) {
        eventually(text.linkAt(0.0, 0.0).isEmpty && scan(text, 4)(text.linkAt).nonEmpty) shouldBe true
        val middle = fx(text.size.height()) / 2.0
        val along = fx((0 until 600 by 2).map(x => text.linkAt(x.toDouble, middle).map(_.href)))
        runsOf(along) shouldBe List(None, Some(docs), None, Some(site), None)
        fx((0 until 600 by 2).flatMap(x => text.linkAt(x.toDouble, middle)).distinct) shouldBe
          Vector(TextLink(docs, "the docs"), TextLink(site, "the site"))
        // below its words, nothing
        fx(text.linkAt(100.0, text.size.height() + 10.0)) shouldBe None
      }
    }
    "find a link wrapped over lines on each of them, all its words at once" in {
      val words = "a link long enough to wrap over several lines of this paragraph"
      val text = paragraph(140.0, List(TextRun("Go "), TextRun(words, href = docs)))
      onScreen(text) {
        eventually(scan(text, 4)(text.linkAt).nonEmpty) shouldBe true
        val found = fx(scan(text, 3)(text.linkAt))
        found.map(_._3).distinct shouldBe Vector(TextLink(docs, words))
        // on more than one line
        (found.map(_._2).max - found.map(_._2).min) should be > 16.0
        // and not on "Go", the first line's start
        fx(text.linkAt(2.0, found.map(_._2).min)) shouldBe None
      }
    }
    "take a link drawn in runs of two looks as one, with its title" in {
      val text = paragraph(600.0, List(TextRun("Read "), TextRun("bold part", weight = 700, href = docs),
        TextRun(" plain part", href = docs, title = "The guide"), TextRun(" after.")))
      onScreen(text) {
        eventually(scan(text, 4)(text.linkAt).nonEmpty) shouldBe true
        fx(scan(text, 3)(text.linkAt)).map(_._3).distinct shouldBe
          Vector(TextLink(docs, "bold part plain part", "The guide"))
      }
    }
  }

  "A MarkdownView" should {
    "find the links of its heading, paragraphs and lists, and nothing in words with none" in {
      val view = fx {
        val v = new MarkdownView("# Guide [home](https://home.example.com)\n\nRead [the docs](" + docs + ") now.\n\n" +
          "- item [one](https://one.example.com)\n\nNo links in these words at all.")
        v.size.width @= 500.0
        v
      }
      onScreen(view) {
        eventually(scan(view, 4)(view.linkAt).map(_._3.href).toSet.size == 3) shouldBe true
        val found = fx(scan(view, 3)(view.linkAt))
        found.map(_._3.href).toSet shouldBe Set("https://home.example.com", docs, "https://one.example.com")
        found.find(_._3.href == docs).map(_._3.text) shouldBe Some("the docs")
        // the last paragraph, the bottom of the view, has none
        val bottom = fx(view.size.height())
        found.exists(_._2 > bottom - 12.0) shouldBe false
      }
    }
  }

  "A context menu over a link" should {
    "lead with Copy link address, a rule, then the menu's own, and copy the address" in {
      val items = fx(Link.menuOver(Some(TextLink(docs, "the docs")), List(MenuItem("Copy message"))))
      items.map(_.label) shouldBe List(fx(Words("link.copyAddress")), "", "Copy message")
      items(1).separator shouldBe true
      fx(Words("link.copyAddress")) shouldBe "Copy link address"
      fx(items.head.action())
      fx(Option(javafx.scene.input.Clipboard.getSystemClipboard.getString)) shouldBe Some(docs)
      // over no link, the menu as it is
      fx(Link.menuOver(None, List(MenuItem("Copy message")))).map(_.label) shouldBe List("Copy message")
    }
    "offer no address for a link of the app's own" in {
      val mention = TextLink(RichText.action + "mention:ada", "@ada")
      fx(Link.menuOver(Some(mention), List(MenuItem("Copy message")))).map(_.label) shouldBe List("Copy message")
      val gone = fx(Link.handle("file")(_ => true))
      try fx(Link.menuOver(Some(TextLink("file:/tmp/notes.md", "notes")), Nil)) shouldBe Nil
      finally fx(gone())
    }
    "follow the app's providers: one added for its links, its own copy in place of EveryUI's, or none" in {
      val was = fx(Link.menuActions.providers())
      val gone = fx(Link.handle("file")(_ => true))
      try {
        fx(Link.menuActions.add(ActionProvider("menu.link.file", (l: TextLink) =>
          if (!l.href.startsWith("file:")) Nil
          else List(Action.now("copyPath", "Copy path")(() => everyui.clipboard.Clipboard.copy(l.href.stripPrefix("file:")))))))
        fx(Link.menuOver(Some(TextLink("file:/home/notes.md", "notes")), List(MenuItem("Copy message"))))
          .map(_.label) shouldBe List("Copy path", "", "Copy message")
        fx(Link.menuOver(Some(TextLink(docs, "the docs")), Nil)).map(_.label) shouldBe
          List(fx(Words("link.copyAddress")))
        // what an address copies, the app's to say
        fx(Link.menuActions.add(ActionProvider("menu.link.copy", (l: TextLink) =>
          List(Action.now("copyMarkdown", "Copy as Markdown link")(() =>
            everyui.clipboard.Clipboard.copy("[" + l.text + "](" + l.href + ")"))))))
        val mine = fx(Link.menuOver(Some(TextLink(docs, "the docs")), Nil))
        mine.map(_.label) shouldBe List("Copy as Markdown link")
        fx(mine.head.action())
        fx(Option(javafx.scene.input.Clipboard.getSystemClipboard.getString)) shouldBe Some("[the docs](" + docs + ")")
        // and none: the menu as it is
        fx {
          Link.menuActions.remove("menu.link.copy")
          Link.menuActions.remove("menu.link.file")
        }
        fx(Link.menuOver(Some(TextLink(docs, "the docs")), List(MenuItem("Copy message")))).map(_.label) shouldBe
          List("Copy message")
      }
      finally fx {
        gone()
        Link.menuActions.providers @= was
      }
    }
  }

  "A transcript's context menu" should {
    "be handed the link under the pointer, and none off it, and lead with its entries" in {
      val ada = Participant("u-ada", "Ada")
      val (m, t) = fx {
        val m = ChatEntry.message("m1", ada, self = false, "Read [the docs](" + docs + ") before the release, please.")
        val t = new Transcript(Var(Vector[ChatEntry](m)))
        t.size.width @= 700.0
        t.size.height @= 500.0
        (m, t)
      }
      var asked: List[ListPoint[ChatEntry]] = Nil
      fx(t.list.menu.attach(p => asked = asked :+ p))
      onScreen(t) {
        (1 to 5).foreach(_ => fx(t.list.refresh()))
        val row = fx(t.list.rowAt(t.list.indexOf("m1")).get)
        // the link's place in the root, found as the menu finds it
        eventually {
          val left = row.absoluteLeft
          val top = row.absoluteTop
          (0 until row.size.height().toInt by 3).exists(y =>
            (0 until row.size.width().toInt by 3).exists(x => Link.under(row, left + x, top + y).nonEmpty))
        } shouldBe true
        val (x, y) = fx {
          val left = row.absoluteLeft
          val top = row.absoluteTop
          (for {
            dy <- 0 until row.size.height().toInt by 3
            dx <- 0 until row.size.width().toInt by 3
            if Link.under(row, left + dx, top + dy).nonEmpty
          } yield (left + dx, top + dy)).head
        }
        def rightClick(at: (Double, Double)): Unit = fx {
          Pointer.consumed = None
          t.list.event.pointer.heard(t.list.event.pointer.menu, PointerKind.Menu, at._1, at._2)
        }
        rightClick((x, y))
        asked.lastOption.flatMap(_.link) shouldBe Some(TextLink(docs, "the docs"))
        fx(Modal.showing) shouldBe true
        fx(while (Modal.showing) Modal.close())
        fx(t.menuOf(asked.last)).headOption.map(_.label) shouldBe Some(fx(Words("link.copyAddress")))
        // on the row, off the link: its menu as it was
        val off = fx((row.absoluteLeft + row.size.width() - 4.0, row.absoluteTop + row.size.height() - 4.0))
        rightClick(off)
        asked.size shouldBe 2
        asked.last.link shouldBe None
        fx(t.menuOf(asked.last)).map(_.label) shouldBe fx(t.menu()(m)).map(_.label)
      }
    }
  }
}
