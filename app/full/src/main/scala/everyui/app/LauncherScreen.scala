package everyui.app

import everyui.Color
import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.component.{Button, ButtonStyle, Column, Component, Container, TextView}
import everyui.font.MaterialIcon
import everyui.launcher.{LauncherShortcut, LauncherShortcuts, Tiles}
import everyui.layout.FlowLayout
import everyui.net.*
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import everyui.widget.WidgetPicture
import reactify.*

/** The launcher demo's screen (LauncherDemo), at `/launcher`: three shortcuts set, one renamed, disabled, enabled and
  * pinned, all cleared as at a sign-out; and the tile "quick_chat" (the build's `everyuiTiles`) renamed, asked for and
  * put back. What came of each is said, and logged. */
class LauncherScreen extends UIScreen {
  override def manager: ScreenManager = LauncherDemo
  override def title: String = "On the launcher"
  override def path: URLPath = path"/launcher"

  private val width = math.min(720.0, ui.size.width() - 32.0)
  private val said: Var[String] = Var("")

  private def persona(id: String, name: String, icon: MaterialIcon, colour: String): LauncherShortcut =
    LauncherShortcut(id, name, Some("A short chat with " + name), WidgetPicture.Disc(icon, Color.fromHex(colour)),
      "/launcher/" + id)
  private val ada = persona("ada", "Ada", MaterialIcon.Person, "1565c0")
  private val personas = Vector(ada, persona("bo", "Bo", MaterialIcon.Home, "2e7d32"),
    persona("cy", "Cy", MaterialIcon.MailOutline, "c62828"))

  private val setAll = new Button("Set three", () => LauncherShortcuts.set(personas).map(s =>
    say(s.outcome.toString + ": " + s.ids.mkString(", ") + (if (s.left.isEmpty) "" else "; not " + s.left.mkString(", ")))
  ).start(), ButtonStyle.Filled)

  override def defaultFocus(): Component = setAll

  override def createUI(): Task[Unit] = Task {
    container.children += Column(20.0, padding = 16.0)(
      TextView("On the launcher", 22.0),
      TextView.paragraph(
        if (LauncherShortcuts.supported)
          "Up to " + LauncherShortcuts.limit.toString + " shortcuts, by a long press on the app"
        else "No shortcuts here", width, 13.0, Theme.muted()),
      buttons(
        setAll,
        new Button("Rename Ada", () =>
          LauncherShortcuts.update(ada.copy(label = "Ada L.")).map(o => say(o.toString)).start()),
        new Button("Disable Ada", () => {
          LauncherShortcuts.disable(Vector(ada.id), "Ada has gone")
          say("Ada disabled")
        }),
        new Button("Enable Ada", () => {
          LauncherShortcuts.enable(Vector(ada.id))
          say("Ada enabled")
        }),
        new Button("Pin Ada", () => LauncherShortcuts.pin(ada).map(asked =>
          say(if (asked) "The launcher asks" else "Not asked")).start()),
        new Button("Which are pinned", () => say("Pinned: " + LauncherShortcuts.pinned.mkString(", "))),
        new Button("Sign out", () => {
          LauncherShortcuts.clear("Sign in to chat")
          Tiles.reset()
          say("Cleared")
        })),
      TextView(if (Tiles.supported) "The quick settings tile" else "No quick settings tile here", 16.0),
      buttons(
        new Button("Ask for it", () => Tiles.ask("quick_chat").map(a => say(a.toString)).start()),
        new Button("Make it Ada's", () => {
          Tiles.set("quick_chat", "Chat with Ada", "A short one", ada.path)
          say("The tile is Ada's")
        }),
        new Button("As declared", () => {
          Tiles.reset()
          say("The tile is as the build has it")
        })),
      TextView.paragraph(said(), width, 13.0, Theme.muted()))
  }

  private def say(words: String): Unit = {
    said @= words
    Platform.log("launcher: " + words)
  }

  private def buttons(all: Component*): Container = new Container {
    layout @= Some(FlowLayout(10.0, 10.0))
    size.width @= width
    children ++= all
  }
}
