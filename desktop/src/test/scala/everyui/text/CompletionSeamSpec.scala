package everyui.text

import everyui.async.Task
import everyui.chat.{Completion, CompletionPopup}
import everyui.component.*
import everyui.focus.Focus
import everyui.keymap.Chord
import everyui.{FxSpec, ui}
import reactify.*

/** A field's list of completions, its keys and its rows, for one field alone (`completionKeys`, `completionRow`,
  * derived from every field's `CompletionList.keys` and every list's `CompletionPopup.row`), on the desktop's real
  * nodes. Replays Voidcraft's command field, which completes on Tab alone and runs the command on Enter (done app-wide
  * before, every field of the app's losing Enter's choice, `FieldCompletion` being EveryUI's own), with its rows marked
  * with the command's word; the other fields of the screen choose with Enter and draw EveryUI's rows, and a mark the
  * app puts on every list shows in both. */
class CompletionSeamSpec extends FxSpec {
  private val commands = Vector("help", "history", "hide")

  private def source: CompletionSource = CompletionSource(t =>
    Task(commands.filter(_.startsWith(t.toLowerCase)).map(c => Completion(c, c))))

  private def press(key: String): Unit = fx {
    Focus.key(key, true)
    Focus.key(key, false)
  }

  private def all(c: Component): List[Component] = c :: c.childComponents.toList.flatMap(all)

  // (on the FX thread)
  private def popup: Option[CompletionPopup] = ui.children().collectFirst { case p: CompletionPopup => p }
  private def rowWords: List[String] = popup.toList.flatMap(p => all(p).collect { case t: TextView => t.content() })
    .filter(_.nonEmpty)

  private def clear(): Unit = {
    Focus.focused @= None
    while (Modal.showing) Modal.close()
    val left = ui.children().toList
    ui.children.clear()
    left.foreach(_.dispose())
  }

  private def field(top: Double): TextInput = {
    val f = new TextInput("Command", width = 400.0)
    f.position.left @= 50.0
    f.position.top @= top
    ui.children += f
    f.completions @= Some(source)
    f
  }

  private def typeIn(f: TextInput, text: String): Unit = fx {
    f.focus()
    f.value @= text
    f.field.get.moveCaret(text.length)
  }

  "Voidcraft's command field" should {
    "complete on Tab alone and run on Enter, its rows marked, the screen's other field as EveryUI made it" in {
      val (command, other) = fx {
        clear()
        (field(60.0), field(300.0))
      }
      var ran: List[String] = Nil
      try {
        fx {
          command.submitted.attach(s => ran = ran :+ s)
          command.completionKeys.rebind("completion.choose", Chord("Tab"))
          command.completionRow.decorate("word") { (ctx, drawn) =>
            val box = new Container
            box.children ++= Vector(TextView("/" + ctx.completion.label, 12.0), drawn)
            box
          }
        }
        // the command field: its rows marked, Enter running what is typed, Tab completing
        typeIn(command, "hi")
        eventually(rowWords.contains("/history")) shouldBe true
        press("Enter")
        ran shouldBe List("hi")
        fx(command.value()) shouldBe "hi"
        typeIn(command, "his")
        eventually(rowWords.contains("/history")) shouldBe true
        press("Tab")
        fx(command.value()) shouldBe "history"
        // the other field: EveryUI's rows, Enter choosing
        typeIn(other, "he")
        eventually(rowWords == List("help")) shouldBe true
        press("Enter")
        fx(other.value()) shouldBe "help"
        // a mark the app puts on every list: in both, the command field's own after it
        fx(CompletionPopup.row.decorate("all") { (ctx, drawn) =>
          val box = new Container
          box.children ++= Vector(TextView("*" + ctx.completion.label, 12.0), drawn)
          box
        })
        typeIn(other, "hid")
        eventually(rowWords == List("*hide", "hide")) shouldBe true
        typeIn(command, "hid")
        eventually(rowWords == List("/hide", "*hide", "hide")) shouldBe true
        // the command field's own keys put back: Enter chooses again there
        fx(command.completionKeys.reset("completion.choose"))
        press("Enter")
        fx(command.value()) shouldBe "hide"
        ran shouldBe List("hi")
      } finally fx {
        CompletionPopup.row.remove("all")
        clear()
      }
    }
  }
}
