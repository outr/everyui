package everyui.qt

import everyui.component.{Container, IconButton}
import everyui.font.MaterialIcon
import everyui.render.Platform
import everyui.tooltip.{RichTip, RichTipLine}
import everyui.ui

/** `--demo=tips` (the Qt example only): tips as an app's rail has them, for the check that a component with a rich tip
  * shows that tip alone (QtTipsSpec). At their places in a 900 by 640 window (`at`): a rail of three icon buttons, each
  * named "Rail 1" to "Rail 3", with its plain `tooltip` ("Rail 1, 1 unread": what a screen reader hears) and a rich
  * tip (`tipView`, a RichTip) as Voidcraft's rail has them, packed as its are, so a tip under one lies over the next,
  * and a fourth with a plain tooltip alone ("Settings"); a tile with a rich tip ("Tile, working") holding a part with a
  * plain tooltip of its own ("Child words"); and a card with a plain tooltip alone ("Plain card"), which Qt's own tip
  * shows. Logs `tips made <words>` and `tips gone <words>` as a rich tip is made and taken apart, and `tips up` once
  * drawn. */
object TipsDemo {
  /** Each part's box in the window: left, top, width, height. */
  val at: Map[String, (Double, Double, Double, Double)] = Map(
    "rail1" -> (20.0, 20.0, 40.0, 40.0),
    "rail2" -> (20.0, 64.0, 40.0, 40.0),
    "rail3" -> (20.0, 108.0, 40.0, 40.0),
    "rail4" -> (20.0, 152.0, 40.0, 40.0),
    "plain" -> (400.0, 300.0, 200.0, 80.0),
    "tile" -> (400.0, 100.0, 200.0, 80.0),
    // the tile's child, in the window
    "child" -> (410.0, 120.0, 100.0, 40.0))

  private def placed(c: everyui.component.Component, name: String): Unit = {
    val (l, t, w, h) = at(name)
    c.position.left @= l
    c.position.top @= t
    c.size.width @= w
    c.size.height @= h
  }

  def run(): Unit = {
    ui.backgroundColor @= everyui.Color.fromHex("#f4f4f4")
    def log(words: String): Unit = Platform.log("tips " + words)
    val rail = (1 to 3).toList.map { i =>
      val words = "Rail " + i
      val b = new IconButton(MaterialIcon.Folder, words)
      placed(b, "rail" + i)
      // (more than its name: what a screen reader hears after it, and what its rich tip stands for)
      b.tooltip @= words + ", " + i + " unread"
      b.tipView @= Some { _ =>
        val tip = new RichTip(words + " in full", lines = List(RichTipLine(MaterialIcon.Mail, i.toString + " unread")))
        log("made " + words)
        tip.onDispose(() => log("gone " + words))
        tip
      }
      b
    }
    // the rail's last, a plain tooltip alone
    val settings = new IconButton(MaterialIcon.Settings, "Settings")
    placed(settings, "rail4")
    // a tile with a rich tip, holding a part with a plain tooltip of its own
    val tile = new Container
    placed(tile, "tile")
    tile.backgroundColor @= everyui.Color.fromHex("#d8e4c8")
    tile.tooltip @= "Tile, working"
    tile.tipView @= Some { _ =>
      val tip = new RichTip("Tile in full")
      log("made Tile")
      tip.onDispose(() => log("gone Tile"))
      tip
    }
    val child = new Container
    child.position.left @= at("child")._1 - at("tile")._1
    child.position.top @= at("child")._2 - at("tile")._2
    child.size.width @= at("child")._3
    child.size.height @= at("child")._4
    child.backgroundColor @= everyui.Color.fromHex("#a8c498")
    child.tooltip @= "Child words"
    tile.children += child
    val plain = new Container
    placed(plain, "plain")
    plain.backgroundColor @= everyui.Color.fromHex("#c8d4e8")
    plain.tooltip @= "Plain card"
    ui.children ++= rail ++ List(settings, tile, plain)
    Platform.after(0.5, () => log("up"))
  }
}
