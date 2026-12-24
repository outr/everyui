package everyui.app

import everyui.Color
import everyui.font.MaterialIcon
import everyui.push.{Notice, NoticeAction, NoticeImportance, NoticeTap, NoticeView, PushChannel}
import everyui.render.Platform
import everyui.widget.{WidgetColour, WidgetNode, WidgetTap, WidgetText}

/** A gathered notice whose rows open in place (`demo=notices&post=open`): the sections, then one's list, then one item,
  * each the same notice drawn again by its tag, with the app open or closed. What is shown is all in the presses
  * themselves (their args), so a process begun for a press alone draws the next. ExampleBackground hears each press
  * (`onNoticeAction`) and the reply (`onNoticeReply`) and hands them here.
  *
  * A list has Back, which leaves the notice standing, and Read all, which takes it away. An item has Reply, Archive,
  * which asks for the unlock first, and Back. What is typed decides what the reply does: "nothing" shows nothing (EveryUI
  * puts the notice back as it was), "fail" fails, "slow" answers after twelve seconds, past the ten it has; anything
  * else is shown under the item. */
object OpenNotice {
  val tag: String = "n-open"

  private val sections = Vector(
    "Email" -> Vector("Tile Barn" -> "Your order of three glazed samples is on its way and should be with you by Friday.",
      "Ana" -> "The kitchen measurements, as we wrote them down on Tuesday.", "Rowan" -> "Are you free next week?"),
    "Messages" -> Vector("Priya" -> "Are we still on for Friday?", "Theo" -> "Sent you the photos"),
    "Jobs" -> Vector("Garden app" -> "Finished in four minutes, with two warnings."))

  /** The sections, where it begins. */
  def show(): Unit = {
    val names = sections.map((name, items) => name + " " + items.size.toString).mkString(" \u00b7 ")
    post("What is new", names, "/notices", sections.zipWithIndex.map { case ((name, items), s) =>
      row(name, items.map(_._1).mkString(", "), "section", Map("section" -> s.toString))
    }, Vector.empty)
  }

  /** More numbered lines than any notification holds, over three buttons (`post=tall`): what is left out is left out
    * whole, and the last line shown is not cut by the buttons. */
  def tall(): Unit = post("As tall as it goes", "Thirty lines", "/notices",
    (1 to 30).map(n => WidgetNode.Text("Line " + n.toString, WidgetText.Caption)).toVector,
    Vector("One", "Two", "Three").map(name => NoticeAction(name, NoticeTap.RunAction("sections"), stays = true)))

  private def list(s: Int): Unit = sections.lift(s).foreach { (name, items) =>
    post(name, items.map(_._1).mkString(", "), "/notices/opened?from=" + name, items.zipWithIndex.map { case ((who, words), i) =>
      row(who, words, "item", Map("section" -> s.toString, "item" -> i.toString))
    }, Vector(NoticeAction("Back", NoticeTap.RunAction("sections"), stays = true),
      NoticeAction("Read all", NoticeTap.RunAction("read", Map("section" -> s.toString)))))
  }

  private def item(s: Int, i: Int, note: String = ""): Unit = sections.lift(s).flatMap(_._2.lift(i)).foreach { (who, words) =>
    val at = Map("section" -> s.toString, "item" -> i.toString)
    post(who, words, "/notices/opened?from=" + who, Vector(WidgetNode.Text(words, lines = 4)) ++
      (if (note.isEmpty) Vector.empty else Vector(WidgetNode.Text(note, WidgetText.Caption, WidgetColour.Accent, 2))),
      Vector(NoticeAction("Reply", NoticeTap.RunAction("reply", at), input = true, hint = "Reply to " + who, stays = true),
        NoticeAction("Archive", NoticeTap.RunAction("archive", at), stays = true, requiresUnlock = true),
        NoticeAction("Back", NoticeTap.RunAction("section", at), stays = true)))
  }

  private def row(title: String, words: String, action: String, args: Map[String, String]): WidgetNode =
    WidgetNode.Column(Vector(WidgetNode.Text(title, WidgetText.Title), WidgetNode.Text(words, colour = WidgetColour.Muted)),
      gap = 0.0, tap = Some(WidgetTap.Action(action, args)))

  // on a channel that sounds, so that an update that did would be heard
  private def post(title: String, words: String, path: String, parts: Vector[WidgetNode],
                   buttons: Vector[NoticeAction]): Unit = {
    val heading = WidgetNode.Text(title, WidgetText.Title)
    Platform.showNotice(Notice(title, words, tag = tag, onlyWhenHidden = false,
      noticeIcon = Some(MaterialIcon.Layers), noticeColor = Some(Color.fromHex("7C5CFF")),
      tap = Some(NoticeTap.OpenApp(path)), actions = buttons,
      channel = Some(PushChannel("example.open", "Opened in place", "example", "Example", NoticeImportance.Default)),
      view = Some(NoticeView(WidgetNode.Column(Vector(heading, WidgetNode.Text(words, colour = WidgetColour.Muted)), gap = 0.0),
        WidgetNode.Column(heading +: parts, gap = 4.0))),
      tellsDismissal = true, alertOnce = true), () => ())
    Platform.log("notices: open shows " + title + " (" + words + ")")
  }

  /** A press on it: the row or button `action`, with where it was. */
  def pressed(action: String, args: Map[String, String]): Unit = {
    val (s, i) = at(args)
    action match {
      case "sections" => show()
      case "section" => list(s)
      case "item" => item(s, i)
      case "archive" =>
        Platform.log("notices: open archived " + s.toString + "/" + i.toString)
        list(s)
      // the button took it away
      case "read" => Platform.log("notices: open read all of " + s.toString)
      case other => Platform.log("notices: open does nothing for " + other)
    }
  }

  /** What was typed into an item's Reply, shown under it. */
  def replied(args: Map[String, String], text: String): Unit = {
    val (s, i) = at(args)
    item(s, i, "You: " + text)
  }

  private def at(args: Map[String, String]): (Int, Int) = {
    val number = (key: String) => args.get(key).flatMap(_.toIntOption).getOrElse(-1)
    (number("section"), number("item"))
  }
}
