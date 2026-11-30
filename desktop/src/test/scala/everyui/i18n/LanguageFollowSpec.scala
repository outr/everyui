package everyui.i18n

import everyui.chat.{Composer, ComposerWords, SendButton}
import everyui.component.{Component, Container, IconButton, TextView}
import everyui.date.DateField
import everyui.font.MaterialIcon
import everyui.keymap.{Chord, Command, Keymap}
import everyui.kit.{SkipLink, TabGroups}
import everyui.menu.MenuItem
import everyui.{FxSpec, ui}

/** What EveryUI's components say in its own words follows a change of language after they are made, not only in the
  * language they were made in: a command's label (the tab menu's commands, the scale's, a composer's Send) and a menu
  * entry made of one, an icon button's tip, a composer's controls, a date field's label and a skip link's words. */
class LanguageFollowSpec extends FxSpec {
  private def all(c: Component): Vector[Component] = c +: (c match {
    case k: Container => k.children().flatMap(all)
    case _ => Vector.empty
  })

  private def to(code: String): Unit = fx(Strings.language @= Language(code, code, code))

  /** `test` from English, the language put back after. */
  private def changing[T](test: => T): T = {
    val was = fx(Strings.language())
    to("en")
    try test finally fx(Strings.language @= was)
  }

  "A command" should {
    "say its label in the language in use, as the tab menu's do, and a menu entry made of it" in changing {
      val groups = fx(new TabGroups[String](label = k => k, content = _ => new Container, id = identity))
      val keymap = new Keymap
      val commands = fx(groups.commands(keymap))
      val openRight = commands.find(_.id == "tabs.openRight").get
      fx(openRight.label) shouldBe "Open Right"
      to("de")
      fx(openRight.label) shouldBe fx(Words("tabs.openRight"))
      fx(openRight.label) should not be "Open Right"
      fx(MenuItem.command(openRight).label) shouldBe fx(Words("tabs.openRight"))
      fx(commands.map(_.label)) shouldBe fx(List("tabs.openRight", "tabs.openDown", "tabs.nextGroup",
        "tabs.previousGroup", "tabs.close", "tabs.maximize").map(Words(_)))
      // one added by its parts, and a label of the app's own, plain words, kept as given
      val larger = fx(keymap.add("ui.larger", Words.larger, Chord("=", primary = true))(()))
      val own = fx(keymap.add(new Command("app.go", "Go", Nil, () => ())))
      to("fr")
      fx(larger.label) shouldBe "Plus grand"
      fx(own.label) shouldBe "Go"
    }
  }

  "An icon button" should {
    "say its tip in the language in use, made in another" in changing {
      val b = fx(new IconButton(MaterialIcon.Close, Words.close))
      fx(b.tooltip()) shouldBe "Close"
      to("es")
      fx(b.tooltip()) shouldBe "Cerrar"
      fx(b.semantics().label) shouldBe "Cerrar"
    }
  }

  "A composer" should {
    "say its controls and its commands in the language in use, and what the app gave as it gave it" in changing {
      val c = fx(new Composer(_ => (), touch = false))
      fx {
        ui.children.clear()
        ui.children += c
      }
      try {
        val send: SendButton = fx(all(c).collectFirst { case s: SendButton => s }.get)
        fx(send.tooltip()) shouldBe "Send"
        val keymap = new Keymap
        fx(c.commands(keymap))
        def made: List[Command] = keymap.commands()
        to("it")
        fx(send.tooltip()) shouldBe "Invia"
        fx(c.words.send) shouldBe "Invia"
        fx(made.map(_.label)) shouldBe List("Invia", "Interrompi")
        fx(c.placeholder()) shouldBe "Messaggio"
        // an app's own words stay its own, what it left out following the language
        val worded = fx(new Composer(_ => (), touch = false, wordsOf = ComposerWords(send = "Go")))
        fx((worded.words.send, worded.words.stop)) shouldBe ("Go", "Interrompi")
      }
      finally fx(ui.children.clear())
    }
  }

  "A date field and a skip link" should {
    "say their words in the language in use" in changing {
      val field = fx(new DateField())
      val link = fx(new SkipLink(new Container))
      fx(field.input.get.title()) shouldBe "Date"
      def linkWords: String = fx(all(link).collectFirst { case t: TextView => t.content() }.get)
      linkWords shouldBe "Skip to content"
      to("nl")
      fx(field.input.get.title()) shouldBe fx(Words("date.date"))
      fx(field.input.get.title()) should not be "Date"
      linkWords shouldBe fx(Words.skipToContent)
      linkWords should not be "Skip to content"
      fx(link.semantics().label) shouldBe linkWords
    }
  }
}
