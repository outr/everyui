package everyui.terminal

import everyui.ui

/** A history replayed into a terminal (`Terminal.replay`, a shell joined after it began) is drawn without answering the
  * queries in it, before the terminal is made and after, while a query written after it is answered at once, and what
  * the app sends through the terminal meanwhile (a paste) still goes. */
class TerminalReplaySpec extends TerminalFxSpec {
  private val queries = "\u001b[c\u001b]11;?\u001b\\\u001b[6n"

  private def shown(s: StringBuilder): String =
    s.toString.map(c => if (c < ' ') "\\u%04x".format(c.toInt) else c.toString).mkString

  "A history replayed into a terminal" should {
    "draw without answering its queries, and leave a query after it answered" in {
      val sent = new StringBuilder
      val t = fx {
        val t = new Terminal()
        t.size.width @= 800.0
        t.size.height @= 480.0
        t.onInput.attach(d => sent.append(d))
        // before it is made: a history, then live output after it
        t.replay("before " + queries + "\r\n")
        ui.children += t
        t
      }
      withClue("the terminal was made: ") {
        eventually(60.0)(t.ready()) shouldBe true
      }
      // once it is made: a long history, parsed over several of xterm's turns, the queries in it near its end
      fx(t.replay((1 to 3000).map(i => "history line " + i).mkString("\r\n") + "\r\n" + queries + "after\r\n"))
      Thread.sleep(1000L)
      withClue("sent for the history " + shown(sent) + ": ") { sent.toString shouldBe "" }

      // a live query right after a replay is answered, within half a second
      val asked = System.nanoTime()
      fx {
        t.replay("more history " + queries + "\r\n")
        t.write("\u001b[c")
      }
      withClue("sent " + shown(sent) + ": ") {
        eventually(0.5)(sent.toString == "\u001b[?1;2c") shouldBe true
      }
      ((System.nanoTime() - asked) / 1000000L) should be < 500L

      // the app's own input goes while a history is parsed
      fx {
        sent.clear()
        t.replay((1 to 3000).map(i => "again " + i).mkString("\r\n") + queries)
        t.paste("pasted")
      }
      Thread.sleep(1000L)
      withClue("sent " + shown(sent) + ": ") { sent.toString shouldBe "pasted" }

      fx(t.dispose())
    }
  }
}
