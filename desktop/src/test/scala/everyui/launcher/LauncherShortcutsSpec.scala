package everyui.launcher

import everyui.widget.WidgetPicture
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** Shortcuts and tiles where there are none, as on the desktop: said, and nothing done. */
class LauncherShortcutsSpec extends AnyWordSpec with Matchers {
  private val ada = LauncherShortcut("ada", "Ada", Some("Chat with Ada"), WidgetPicture.Asset("ada.png"), "/chat/new/ada")

  "The desktop" should {
    "have no shortcuts, and answer so" in {
      LauncherShortcuts.supported shouldBe false
      LauncherShortcuts.limit shouldBe 0
      LauncherShortcuts.canPin shouldBe false
      LauncherShortcuts.pinned shouldBe Vector.empty
      var shown = Option.empty[ShortcutsShown]
      LauncherShortcuts.set(Vector(ada)).map(s => shown = Some(s)).start()
      shown shouldBe Some(ShortcutsShown(Vector.empty, Vector("ada"), ShortcutOutcome.Unsupported))
      var pinned = Option.empty[Boolean]
      LauncherShortcuts.pin(ada).map(p => pinned = Some(p)).start()
      pinned shouldBe Some(false)
    }
    "have no tiles, and answer so" in {
      Tiles.supported shouldBe false
      Tiles.set("quick_chat", "Ada")
      Tiles.reset()
      var answer = Option.empty[TileAnswer]
      Tiles.ask("quick_chat").map(a => answer = Some(a)).start()
      answer shouldBe Some(TileAnswer.Unsupported)
    }
  }
}
