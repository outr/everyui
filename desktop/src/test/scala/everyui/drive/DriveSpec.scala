package everyui.drive

import everyui.component.{Button, Column, Container, Modal, TextView}
import everyui.focus.Focus
import everyui.{FxSpec, ui}

/** The drive's lines (`Drive.parse`, `answer`): verbs, numbers and quoted words taken apart; points on the screen
  * turned into the app's units; keys by their short names; a press finding the button named so (exactly, in any case,
  * a part of it), a focusable one before the words inside it, nothing for a hidden one or a name nothing has; find,
  * labels and an unknown verb's answer. (The platform's side, the touches and keys these become, is the Apple
  * runtime's, checked on the simulators with tools/apple-drive.sh.) */
class DriveSpec extends FxSpec {
  private def action(answer: String): String = answer.substring(0, answer.indexOf(Drive.Sep))
  private def reply(answer: String): String = answer.substring(answer.indexOf(Drive.Sep) + 1)

  private def screen(): (Button, Button, Button) = fx {
    while (Modal.showing) Modal.close()
    ui.children.clear()
    Focus.focused @= None
    val english = new Button("English")
    val spanish = new Button("Español")
    val hidden = new Button("Hidden one")
    hidden.visible @= false
    val column = Column(spacing = 10.0)(TextView("Choose a language"), english, spanish, hidden)
    column.position.left @= 40.0
    column.position.top @= 20.0
    ui.children += column
    (english, spanish, hidden)
  }

  "Drive.parse" should {
    "take a line apart into its verb, its numbers and its words" in {
      Drive.parse("tap 120 300") shouldBe DriveCommand("tap", Vector(120.0, 300.0), "")
      Drive.parse("  SWIPE 1 2.5 3 4 250 ") shouldBe DriveCommand("swipe", Vector(1.0, 2.5, 3.0, 4.0, 250.0), "")
      Drive.parse("press \"Sign in\"") shouldBe DriveCommand("press", Vector.empty, "Sign in")
      Drive.parse("type 'a b c'") shouldBe DriveCommand("type", Vector.empty, "a b c")
      Drive.parse("key down") shouldBe DriveCommand("key", Vector.empty, "down")
      Drive.parse("labels") shouldBe DriveCommand("labels", Vector.empty, "")
      Drive.parse("tap here") shouldBe DriveCommand("tap", Vector.empty, "here")
    }
    "name keys by the web's names" in {
      List("up", "Down", "left", "right", "select", "ok", "back", "menu", "esc", "space", "play", "F5")
        .map(Drive.keyName) shouldBe
        List("ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight", "Enter", "Enter", "Back", "Back", "Escape", " ",
          "MediaPlayPause", "F5")
    }
  }

  "Drive.answer" should {
    "turn the screen's points into the app's units, with the default times" in {
      action(Drive.answer(Drive.parse("tap 120 300"), ui)) shouldBe "tap 120 300"
      action(Drive.answer(Drive.parse("hold 5 6"), ui)) shouldBe "hold 5 6 600"
      action(Drive.answer(Drive.parse("swipe 200 600 200 200"), ui)) shouldBe "swipe 200 600 200 200 300"
      action(Drive.answer(Drive.parse("key back"), ui)) shouldBe "key Back"
      action(Drive.answer(Drive.parse("type abc"), ui)) shouldBe "type abc"
      reply(Drive.answer(Drive.parse("tap 1 2"), ui)) should startWith("ok")
    }
    "pass an input method's marked words on, and their finishing" in {
      action(Drive.answer(Drive.parse("mark にほ"), ui)) shouldBe "mark にほ"
      reply(Drive.answer(Drive.parse("mark にほ"), ui)) shouldBe "ok marked 2 characters"
      action(Drive.answer(Drive.parse("unmark"), ui)) shouldBe "unmark"
      reply(Drive.answer(Drive.parse("unmark"), ui)) shouldBe "ok unmarked"
      reply(Drive.answer(Drive.parse("mark"), ui)) shouldBe "error not a command: mark"
    }
    "press the button named so, at its middle" in {
      val (english, spanish, _) = screen()
      eventually(english.size.width() > 0.0) shouldBe true
      fx {
        Drive.find(ui, "English") shouldBe Some(english)
        Drive.find(ui, "español") shouldBe Some(spanish)
        Drive.find(ui, "Esp") shouldBe Some(spanish)
        val x = english.absoluteLeft + english.size.width() / 2.0
        val y = english.absoluteTop + english.size.height() / 2.0
        val answer = Drive.answer(Drive.parse("press English"), ui)
        val at = action(answer).split(' ').toList
        at.head shouldBe "tap"
        at(1).toDouble shouldBe x +- 0.06
        at(2).toDouble shouldBe y +- 0.06
        reply(answer) should startWith("ok pressed")
      }
    }
    "find nothing hidden or unnamed" in {
      screen()
      fx {
        Drive.find(ui, "Hidden one") shouldBe None
        Drive.find(ui, "Deutsch") shouldBe None
        reply(Drive.answer(Drive.parse("press Deutsch"), ui)) shouldBe "error nothing showing is named Deutsch"
        action(Drive.answer(Drive.parse("press Deutsch"), ui)) shouldBe "say"
      }
    }
    "list a drawer's rows opened over the screen, closed and opened again, each once, not what its scrim covers" in {
      val (english, spanish, _) = screen()
      val (drawer, home, calendar) = fx {
        val scrim = new Container {
          size.width := ui.size.width()
          size.height := ui.size.height()
        }
        scrim.event.click.attach(_ => ())
        val home = new Button("Home")
        val calendar = new Button("Calendar")
        val rail = Column(spacing = 8.0)(home, calendar)
        rail.position.left @= 400.0
        rail.position.top @= 10.0
        val drawer = new Container {
          size.width := ui.size.width()
          size.height := ui.size.height()
        }
        drawer.children ++= List(scrim, rail)
        drawer.visible @= false
        ui.children += drawer
        (drawer, home, calendar)
      }
      eventually(english.size.width() > 0.0 && calendar.size.width() > 0.0) shouldBe true
      def labels(): List[String] =
        reply(Drive.answer(Drive.parse("labels"), ui)).split("\n").toList.tail.map(_.takeWhile(_ != ' '))
      (1 to 3).foreach { _ =>
        fx {
          drawer.visible @= true
          labels() shouldBe List("Home", "Calendar")
          Drive.find(ui, "Calendar") shouldBe Some(calendar)
          Drive.find(ui, "English") shouldBe None
          val answer = Drive.answer(Drive.parse("press Calendar"), ui)
          reply(answer) should startWith("ok pressed")
          val y = calendar.absoluteTop + calendar.size.height() / 2.0
          action(answer).split(' ').toList(2).toDouble shouldBe y +- 0.06
          drawer.visible @= false
          labels() shouldBe List("English", "Español")
          Drive.find(ui, "Calendar") shouldBe None
          Drive.find(ui, "English") shouldBe Some(english)
        }
      }
      fx {
        // its scrim taken away, the screen's are reached too: the drawer's first, put on the screen after them
        drawer.visible @= true
        drawer.children -= drawer.children().head
        labels() shouldBe List("Home", "Calendar", "English", "Español")
        Drive.find(ui, "Español") shouldBe Some(spanish)
        home.focusable() shouldBe true
      }
    }
    "list what the tree holds twice once, and pass by a row its list cuts away" in {
      val (english, _, _) = screen()
      eventually(english.size.width() > 0.0) shouldBe true
      fx {
        val column = english.parent().get
        ui.children @= ui.children() :+ column
        Focus.candidates(ui).count(_ eq english) shouldBe 2
        reply(Drive.answer(Drive.parse("labels"), ui)).split("\n").toList.head shouldBe "ok 2"
      }
      val (list, rows) = fx {
        val rows = (1 to 20).map(i => new Button("Row " + i)).toList
        val column = Column(spacing = 0.0)(rows*)
        val list = new Container {
          size.width @= 200.0
          size.height @= 60.0
        }
        list.position.top @= 300.0
        list.children += column
        list.clipTo(200.0, 60.0)
        ui.children += list
        (list, rows)
      }
      eventually(rows.last.size.height() > 0.0) shouldBe true
      fx {
        Drive.find(ui, "Row 1") shouldBe Some(rows.head)
        Drive.find(ui, "Row 20") should not be Some(rows.last)
        Drive.labelled(ui).exists(_ eq rows.last) shouldBe false
        list.size.height() shouldBe 60.0
      }
    }
    "say where things are, what is focusable, and what is not a command" in {
      val (english, _, _) = screen()
      eventually(english.size.width() > 0.0) shouldBe true
      fx {
        reply(Drive.answer(Drive.parse("find English"), ui)) shouldBe "ok " + Drive.where(english)
        val labels = reply(Drive.answer(Drive.parse("labels"), ui)).split("\n").toList
        labels.head shouldBe "ok 2"
        labels.tail.map(_.takeWhile(_ != ' ')) shouldBe List("English", "Español")
        reply(Drive.answer(Drive.parse("dance"), ui)) shouldBe "error not a command: dance"
      }
    }
  }
}
