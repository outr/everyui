package everyui.seam

import everyui.chat.{ChatEntry, MessageAction, Participant, Transcript}
import everyui.FxSpec
import everyui.font.MaterialIcon
import everyui.i18n.{Language, Strings, Words}
import everyui.markdown.{BlockAction, MarkdownBlock}
import everyui.component.IconButton
import reactify.*

/** An Action's words follow a change of language where it is given them as words to read again (`Action.worded`,
  * `words`, `said`), everywhere EveryUI shows it: its menu entry, the buttons beside a message (`MessageActions`), a
  * Markdown block's button, the composer's own; plain words stay as given (`label`, source as before). Replays
  * Voidcraft's "Quote" beside a message, worded by the app (`Words.add`), which read "Quote" after a change to German
  * until the transcript was made again. */
class ActionWordsSpec extends FxSpec {
  private def in[T](code: String)(f: => T): T = {
    val was = fx(Strings.language())
    fx(Strings.language @= Language(code, code, code))
    try f finally fx(Strings.language @= was)
  }

  "An action's words" should {
    "follow the language where they are words to read again, and stay as given where they are plain" in {
      fx(Words.add("de", Map("app.quote" -> "Zitieren")))
      fx(Words.add("en", Map("app.quote" -> "Quote")))
      try {
        val worded = Action.worded("quote", Words("app.quote"), MaterialIcon.FormatQuote)(() => ())
        val plain = Action.now("quote", "Quote")(() => ())
        worded.label shouldBe "Quote"
        in("de") {
          worded.said shouldBe "Zitieren"
          worded.toMenuItem.label shouldBe "Zitieren"
          plain.said shouldBe "Quote"
          // a message's button made from it, and a Markdown block's
          MessageAction.from(worded).said shouldBe "Zitieren"
          val provider = ActionProvider[MarkdownBlock]("quote", _ => List(worded))
          BlockAction.buttonsOf(provider, null).head.label shouldBe "Zitieren"
        }
        worded.said shouldBe "Quote"
        // EveryUI's own: Copy message
        val m = ChatEntry.message("m", Participant("u", "Ada"), self = false, "Hi")
        val copy = MessageAction.copyText(m)
        in("de")(copy.said shouldBe Words("chat.copyMessage"))
      } finally {
        fx(Words.remove("de", Set("app.quote")))
        fx(Words.remove("en", Set("app.quote")))
      }
    }

    "be redrawn beside a message as the language changes (Voidcraft's Quote)" in {
      fx(Words.add("de", Map("app.quote" -> "Zitieren")))
      fx(Words.add("en", Map("app.quote" -> "Quote")))
      val t = fx {
        val t = new Transcript(Var(Vector[ChatEntry](ChatEntry.message("m1", Participant("u", "Ada"), self = false, "Hi"))))
        t.size.width @= 800.0
        t.size.height @= 600.0
        t.messageActions @= (e => List(MessageAction.from(Action.worded("quote", Words("app.quote"),
          MaterialIcon.FormatQuote)(() => ()))))
        everyui.ui.children += t
        t
      }
      try {
        // (asked inside `eventually`, on the FX thread already)
        def tips: List[String] = {
          def under(c: everyui.component.Component): Vector[everyui.component.Component] =
            c +: c.childComponents.toVector.flatMap(under)
          under(t).collect { case b: IconButton => b.tooltip() }.filter(_.nonEmpty).toList
        }
        fx(t.list.current @= Some("m1"))
        fx(t.focus())
        eventually(tips.contains("Quote")) shouldBe true
        in("de")(eventually(tips.contains("Zitieren")) shouldBe true)
      } finally fx {
        everyui.ui.children -= t
        t.dispose()
        Words.remove("de", Set("app.quote"))
        Words.remove("en", Set("app.quote"))
      }
    }
  }
}
