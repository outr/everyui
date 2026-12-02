package everyui.seam

import everyui.Color
import everyui.component.*
import everyui.dialog.DialogPanel
import everyui.menu.{Menu, MenuItem}
import everyui.focus.Focus
import everyui.menu.MenuRow
import everyui.render.Platform
import everyui.theme.{FocusLook, Shape, Theme, TypeScale}
import everyui.{FxSpec, ui}
import reactify.*

/** NaboTV's restyle done app-side through the tokens alone, the reason it kept about 1,000 lines of copied kit
  * (NaboButton, CheckRow, MenuRow, NaboDialog): its Flutter app rounds its cards, buttons, dialogs, chips and menus at
  * 10 px, and sets its words larger on a television. An app sets `Theme.shape` and `Theme.typeScale` once as it starts
  * and every kind it makes after follows; EveryUI changes no code. Each starts at today's look, which every other spec
  * holds it to. Its focus look, the third of the three, is FocusLookSpec's in depth; here all three at once. */
class NaboTokensSpec extends FxSpec {
  /** Made after `tokens` are set, as an app sets them as it starts; EveryUI's own tokens again after. */
  private def under[T](tokens: => Unit)(test: => T): T = {
    fx(tokens)
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Theme.shape.reset()
      Theme.typeScale.reset()
      Theme.focusLook.reset()
      Focus.focused @= None
      Focus.visible @= false
    }
  }

  private def wordsOf(c: Component): List[TextView] = c match {
    case t: TextView if !t.isInstanceOf[MaterialIconView] => List(t)
    case k: Container => k.children().toList.flatMap(wordsOf)
    case _ => Nil
  }

  private val navy = Color.fromHex("1a2a4f")
  private val cyan = Color.fromHex("00e5ff")

  private val ten = Shape(card = Some(10.0), button = Some(10.0), dialog = Some(10.0), chip = Some(10.0),
    menu = Some(10.0))

  "NaboTV's 10 px corners (`Theme.shape`)" should {
    "be today's corners where the app sets nothing" in under(()) {
      fx {
        val b = new Button("Play")
        ui.children += b
        b.radius() shouldBe b.size.height() / 2.0
        new Chip("New", Color.fromHex("00e5ff")).radius() shouldBe 12.0
        new Dialog("Sign out?").radius() shouldBe 12.0
        new DialogPanel("Sign out?", Nil, Nil).radius() shouldBe DialogPanel.textSize() * 1.1
        Menu.show(List(MenuItem("One"), MenuItem("Two"))).radius() shouldBe Menu.textSize() * 0.6
      }
    }

    "round its cards, buttons, dialogs, chips and menus at 10 with roles alone" in under(Theme.shape @= ten) {
      fx {
        val b = new Button("Play")
        ui.children += b
        b.radius() shouldBe 10.0
        new Button("Two\nlines").radius() shouldBe 10.0
        new SectionCard().radius() shouldBe 10.0
        new Chip("New", Color.fromHex("00e5ff")).radius() shouldBe 10.0
        new Choice("Movies", true, () => ()).radius() shouldBe 10.0
        new Dialog("Sign out?").radius() shouldBe 10.0
        new DialogPanel("Sign out?", Nil, Nil).radius() shouldBe 10.0
        Menu.show(List(MenuItem("One"), MenuItem("Two"))).radius() shouldBe 10.0
        // a corner of no role (a checkbox's lit plate) is left as it was
        new Checkbox("Subtitles").radius() shouldBe 6.0
      }
    }

    "follow the app's change for what is made after, and EveryUI's again after a reset" in under(()) {
      fx(Theme.shape @= ten)
      fx(new Chip("New", Color.Black).radius()) shouldBe 10.0
      fx(Theme.shape.reset())
      fx(new Chip("New", Color.Black).radius()) shouldBe 12.0
    }

    "square every corner at a scale of 0, the roles given outright kept" in under(
      Theme.shape @= Shape(scale = 0.0, button = Some(4.0))) {
      fx {
        val b = new Button("Play")
        ui.children += b
        b.radius() shouldBe 4.0
        new Chip("New", Color.Black).radius() shouldBe 0.0
        new Checkbox("Subtitles").radius() shouldBe 0.0
        new SectionCard().radius() shouldBe 0.0
      }
    }
  }

  "NaboTV's television type (`Theme.typeScale`)" should {
    "set every kind's words a quarter larger with `TypeScale.tv`" in under(Theme.typeScale @= TypeScale.tv) {
      fx {
        wordsOf(new Button("Play")).map(_.font.size()) shouldBe List(13.0 * 1.25)
        wordsOf(new Chip("New", Color.Black)).map(_.font.size()) shouldBe List(12.0 * 1.25)
        TextView("Overview").font.size() shouldBe 14.0 * 1.25
        wordsOf(new Notice("Saved", Theme.accent(), 300.0)).map(_.font.size()) shouldBe List(14.0 * 1.25)
        val menu = Menu.show(List(MenuItem("One"), MenuItem("Two")))
        wordsOf(menu.rows.head).map(_.font.size()) shouldBe List(Menu.textSize() * 1.25)
        val panel = new DialogPanel("Sign out?", Nil, Nil)
        wordsOf(panel).map(_.font.size()) shouldBe List(DialogPanel.textSize() * 1.3 * 1.25)
      }
    }

    "and a role given outright: NaboTV's 16 point body on every platform but its own sizes kept elsewhere" in under(
      Theme.typeScale @= TypeScale(body = Some(16.0))) {
      fx {
        TextView("Overview").font.size() shouldBe 16.0
        wordsOf(new Notice("Saved", Theme.accent(), 300.0)).map(_.font.size()) shouldBe List(16.0)
        // a button's words are the small role: as they were
        wordsOf(new Button("Play")).map(_.font.size()) shouldBe List(13.0)
      }
    }

    "be set by the platform the app finds itself on" in under(
      if (Platform.remoteNavigation()) Theme.typeScale @= TypeScale.tv) {
      // a desktop is not a television: its words as ever
      fx(TextView("Overview").font.size()) shouldBe (if (fx(Platform.remoteNavigation())) 17.5 else 14.0)
    }

    "keep a button's padding and pill in step with its larger words" in under(Theme.typeScale @= TypeScale.tv) {
      val (tv, words) = fx {
        val b = new Button("Play")
        ui.children += b
        (b.size.height(), wordsOf(b).head.size.height())
      }
      tv shouldBe words + 13.0 * 1.25
    }
  }

  "A button's style (`Button.defaults.style`)" should {
    "be Tonal until the app says, then the app's for every button made after, and Tonal again after a reset" in {
      try {
        fx(new Button("Play").backgroundColor()) shouldBe fx(Theme.control())
        fx(Button.defaults.style @= ButtonStyle.Outlined)
        fx(new Button("Play").borderWidth()) shouldBe 1.0
        fx(new Button("Play", style = ButtonStyle.Filled).backgroundColor()) shouldBe fx(Theme.accent())
      } finally fx(Button.defaults.style.reset())
      fx(new Button("Play").backgroundColor()) shouldBe fx(Theme.control())
    }
  }

  "NaboTV's three at once (its kit's button, menu, dialog and cards from EveryUI's, restyled by tokens alone)" should {
    "draw a focused button navy, ringed in cyan, 10 px round, its words a quarter larger" in under {
      Theme.focusLook @= FocusLook(ring = Some(cyan), ringWidth = Some(2.5), fill = Some(navy))
      Theme.shape @= ten
      Theme.typeScale @= TypeScale.tv
    } {
      val b = fx {
        val b = new Button("Play")
        ui.children += b
        Focus.visible @= true
        b.focus()
        b
      }
      fx((b.backgroundColor(), b.borderColor(), b.borderWidth(), b.radius())) shouldBe ((navy, cyan, 2.5, 10.0))
      fx(wordsOf(b).map(_.font.size())) shouldBe List(13.0 * 1.25)
      val menu = fx(Menu.show(List(MenuItem("Resume"), MenuItem("Start over"))))
      fx(menu.radius()) shouldBe 10.0
      fx(wordsOf(menu.rows.head).map(_.font.size())) shouldBe List(Menu.textSize() * 1.25)
      fx(MenuRow.fill(focused = true, active = false)) shouldBe navy
      fx(new DialogPanel("Sign out?", Nil, Nil).radius()) shouldBe 10.0
      fx(new SectionCard().radius()) shouldBe 10.0
    }
  }
}
