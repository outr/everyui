package everyui.seam

import everyui.chat.*
import everyui.component.{Component, Container, TextView}
import everyui.font.MaterialIcon
import everyui.markdown.{Markdown, MarkdownStyle, MarkdownView}
import everyui.{FxSpec, ui}
import reactify.*

/** The chat's and Markdown's seams of Phase 2 (from 1C), each with the request it answers done app-side: Parts for
  * reasoning, notes, somebody at work and the app's own components, and for the room before every row (Voidcraft's
  * thread numbers); the transcript's widths read only (Voidcraft's `Cards.width`, which copied 600, 24 and 80); one list
  * of a message's actions for the buttons beside it, its context menu and a ⋮, Add reaction among them, a transcript's
  * own; Markdown's blocks by kind and a view's style; the composer's geometry and a completion row's part. */
class ChatRestSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")

  private def under(c: Component): Vector[Component] = c +: c.childComponents.toVector.flatMap(under)
  private def words(c: Component): Vector[String] = under(c).collect { case t: TextView => t.content() }

  private def transcript(entries: Vector[ChatEntry]): Transcript = fx {
    val t = new Transcript(Var(entries))
    t.size.width @= 800.0
    t.size.height @= 600.0
    t
  }

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
    }
    try test finally fx {
      ui.children.clear()
      c.dispose()
    }
  }

  private def tagged(mark: String, drawn: Component): Component = {
    val box = new Container
    val t = new TextView
    t.content @= mark
    box.children ++= Vector(t, drawn)
    box
  }

  "A transcript's other rows" should {
    "be drawn by their parts: reasoning, a note, the app's component, and the room before each row" in {
      val card = fx {
        val c = new Container
        c.size.width @= 100.0
        c.size.height @= 30.0
        c
      }
      val t = transcript(Vector(ChatEntry.marker("n1", "Yesterday"), ChatEntry.thinking("th", 0L, "pondering"),
        ChatEntry.custom("c1", () => card), ChatEntry.message("m1", ada, self = false, "Hi")))
      fx {
        t.parts.marker.render @= (ctx => {
          val v = new TextView
          v.content @= "note: " + ctx.entry.id
          v
        })
        t.parts.thinking.decorate("badge")((ctx, drawn) => tagged("thinking!", drawn))
        t.parts.custom.decorate("frame")((ctx, drawn) => tagged("card!", drawn))
        // Voidcraft's thread numbers in the room before the rows
        t.gutterWidth @= 24.0
        t.parts.gutter.render @= (ctx => {
          val v = new TextView
          v.content @= "#" + ctx.entry.id
          v
        })
      }
      onScreen(t) {
        eventually(words(t).contains("note: n1")) shouldBe true
        eventually(words(t).contains("thinking!") && words(t).contains("card!")) shouldBe true
        eventually(words(t).contains("#m1") && words(t).contains("#n1")) shouldBe true
        // the app's component still the transcript's to keep
        fx(under(t).exists(_ eq card)) shouldBe true
        // another transcript draws as EveryUI does
        val other = transcript(Vector(ChatEntry.marker("n1", "Yesterday")))
        onScreen(other) {
          eventually(words(other).contains("Yesterday")) shouldBe true
          fx(words(other).exists(_.startsWith("#"))) shouldBe false
        }
      }
    }

    "say how wide its rows and an app's card are, read only (Voidcraft's Cards.width)" in {
      val t = transcript(Vector.empty)
      onScreen(t) {
        val look = fx(Transcript.defaults.look())
        eventually(t.rowWidth() == 800.0) shouldBe true
        fx(t.cardWidth()) shouldBe 800.0 - look.indent(800.0) - look.side
        fx(t.size.width @= 500.0)
        eventually(t.rowWidth() == 500.0) shouldBe true
        // a phone's: from the margin, with no avatars' column
        fx(t.cardWidth()) shouldBe 500.0 - look.side * 2.0
        // the room an app's gutter takes comes off both
        fx {
          t.size.width @= 800.0
          t.gutterWidth @= 30.0
        }
        eventually(t.rowWidth() == 770.0) shouldBe true
      }
    }
  }

  "A message's actions" should {
    "be one list for the buttons beside it, its context menu and a ⋮, Add reaction among them" in {
      val m = ChatEntry.message("m1", ada, self = false, "Hi")
      val t = transcript(Vector(m))
      fx(Transcript.messageActions.providers().map(_.id)) shouldBe List("copy", "react", "menu.copy", "menu.author")
      fx(t.reactionsEnabled @= true)
      // beside it: Copy message, then Add reaction; the menu as before
      fx(t.actionsFor(m).map(_.icon)).contains(MaterialIcon.AddReaction) shouldBe false
      val menu = fx(t.menuFor(m).map(_.label))
      menu should contain(ChatWords.copyMessage)
      // a transcript's own: Pin in its menu, after a rule; Star beside it, before Add reaction
      fx {
        t.entryActions.add(ActionProvider("menu.pin", c => List(Action.now("pin", "Pin")(() => ()))))
        t.entryActions.add(ActionProvider("star", c => List(Action.now("star", "Star", MaterialIcon.Star,
          placement = Placement.Hover)(() => ()))))
      }
      val items = fx(t.menuFor(m))
      items.last.label shouldBe "Pin"
      items(items.length - 2).separator shouldBe true
      fx(t.actionsFor(m).map(_.label)) shouldBe List(ChatWords.copyMessage, "Star")
      // every other transcript as it was
      val other = transcript(Vector(m))
      fx(other.menuFor(m).map(_.label)).contains("Pin") shouldBe false
      // Add reaction gone from this one alone
      fx(t.entryActions.remove("react"))
      fx(t.actionsFor(m).map(_.icon)).contains(MaterialIcon.AddReaction) shouldBe false
      // the ⋮, asked for: the buttons end with it where the menu has something
      fx(t.messageMore @= true)
      fx(t.messageMore()) shouldBe true
      fx(Transcript.messageMore()) shouldBe false
    }
  }

  "Markdown's blocks and a view's style" should {
    "draw each kind by its part, and a view again in a style set later" in {
      fx(Markdown.parts.rule.render @= (p => {
        val v = new TextView
        v.content @= "~~ rule ~~"
        v
      }))
      fx(Markdown.parts.heading.decorate("anchor")((p, drawn) => tagged("#", drawn)))
      try {
        val view = fx {
          val v = new MarkdownView("# Title\n\n---\n\nWords")
          v.size.width @= 400.0
          v
        }
        onScreen(view) {
          eventually(words(view).contains("~~ rule ~~") && words(view).contains("#")) shouldBe true
          fx(view.styled @= MarkdownStyle(points = 22.0))
          eventually(words(view).contains("~~ rule ~~")) shouldBe true
          fx(view.styled().points) shouldBe 22.0
        }
      } finally fx {
        Markdown.parts.rule.reset()
        Markdown.parts.heading.remove("anchor")
      }
    }
  }

  "The composer and a list of completions" should {
    "take the app's geometry as each is made, and draw a completion row by its part" in {
      val was = fx(Composer.defaults.geometry())
      fx(Composer.defaults.geometry @= was.copy(cornerWide = 4.0, cornerCompact = 4.0))
      try {
        val c = fx(new Composer(_ => (), touch = false))
        fx(c.cornerRadius()) shouldBe 4.0
      } finally fx(Composer.defaults.geometry.reset())
      fx(new Composer(_ => (), touch = false).cornerRadius()) should not be 4.0
      fx(CompletionPopup.row.decorate("mark")((ctx, drawn) => tagged("*" + ctx.completion.label, drawn)))
      try {
        val p = fx(new CompletionPopup(Vector(Completion("ada", "@ada")), Var(0), 200.0))
        fx(words(p.rowAt(0).get)) should contain("*ada")
      } finally fx(CompletionPopup.row.remove("mark"))
      val plain = fx(new CompletionPopup(Vector(Completion("ada", "@ada")), Var(0), 200.0))
      fx(words(plain.rowAt(0).get).exists(_.startsWith("*"))) shouldBe false
    }
  }
}
