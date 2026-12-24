package everyui.app

import everyui.async.Task
import everyui.Color
import everyui.font.MaterialIcon
import everyui.push.{Notice, NoticeAction, NoticeImportance, NoticeTap, NoticeView, PushChannel}
import everyui.render.Platform
import everyui.widget.{WidgetColour, WidgetMotion, WidgetNode, WidgetPicture, WidgetStep, WidgetTap, WidgetText}

/** A gathered notice whose rows open in place (`demo=notices&post=open`): the sections, then one's list, then one item,
  * each the same notice drawn again by its tag, with the app open or closed. What is shown is all in the presses
  * themselves (their args, the items done with among them), so a process begun for a press alone draws the next.
  * ExampleBackground hears each press (`onNoticeAction`) and the reply (`onNoticeReply`) and hands them here.
  *
  * A list has Back, which leaves the notice standing, and Read all, which takes it away. An item has Reply, Archive,
  * which asks for the unlock first, and Back. What is typed decides what the reply does: "nothing" shows nothing (EveryUI
  * puts the notice back as it was), "fail" fails, "slow" answers after twelve seconds, past the ten it has; anything
  * else is shown under the item.
  *
  * Each drawing moves in its own way (`WidgetMotion`): the sections rise from below, a list and an item come in from the
  * end side, and what is gone back to from the start side. A row's tick has a mark pop in its place under confetti (the
  * effect "example_confetti"), and an archived item's row is thrown off; a moment later the list closes up over it.
  *
  * Each row has a line over it, 62 dp from one line to the next under a heading of 44 (`under`), which the effect's own
  * lines are drawn along: at 44, 106 and 168 dp from the view's top. The log says where they are. With text so large that
  * a row needs more than its height the effect is left out (`NoticeView.effectOnRows`). */
object OpenNotice {
  val tag: String = "n-open"

  private val sections = Vector(
    "Email" -> Vector("Tile Barn" -> "Your order of three glazed samples is on its way and should be with you by Friday.",
      "Ana" -> "The kitchen measurements, as we wrote them down on Tuesday.", "Rowan" -> "Are you free next week?"),
    "Messages" -> Vector("Priya" -> "Are we still on for Friday?", "Theo" -> "Sent you the photos"),
    "Jobs" -> Vector("Garden app" -> "Finished in four minutes, with two warnings."))

  // dp: how high the heading is, and a row with the line over it
  private val headed = 44.0
  private val rowed = 62.0

  // how long a row says that it is done, or is gone, before the list closes up
  private val moment = 1.2
  // how many drawings this process has posted: one that waited its moment is left out where another came meanwhile
  @volatile private var drawings = 0

  /** The sections, where it begins. */
  def show(): Unit = start(Set.empty, WidgetMotion.FromBelow)

  private def start(gone: Set[String], motion: WidgetMotion): Unit = {
    val left = sections.indices.toVector.map(s => (s, sections(s)._1, items(s, gone))).filter(_._3.nonEmpty)
    val names = left.map((_, name, items) => name + " " + items.size.toString).mkString(" \u00b7 ")
    post("What is new", if (left.isEmpty) "Nothing more" else names, "/notices", left.map { (s, name, items) =>
      under(row(name, items.map(i => sections(s)._2(i)._1).mkString(", "), "section", args(gone, s)))
    }, Vector.empty, Some(motion))
  }

  /** More numbered lines than any notification holds, over three buttons (`post=tall`): what is left out is left out
    * whole, and the last line shown is not cut by the buttons. */
  def tall(): Unit = post("As tall as it goes", "Thirty lines", "/notices",
    (1 to 30).map(n => WidgetNode.Text("Line " + n.toString, WidgetText.Caption)).toVector,
    Vector("One", "Two", "Three").map(name => NoticeAction(name, NoticeTap.RunAction("sections"), stays = true)), None)

  // the places in section `s` of the items not done with
  private def items(s: Int, gone: Set[String]): Vector[Int] =
    sections(s)._2.indices.toVector.filterNot(i => gone.contains(key(s, i)))

  /** Section `s`, the row of item `i` as `instead` has it where that is said. */
  private def list(s: Int, gone: Set[String], motion: Option[WidgetMotion], instead: Option[(Int, WidgetNode)] = None,
                   effect: Option[String] = None): Unit = {
    val (name, all) = sections(s)
    val left = items(s, gone)
    post(name, left.map(i => all(i)._1).mkString(", "), "/notices/opened?from=" + name,
      left.map(i => under(instead.filter(_._1 == i).map(_._2).getOrElse(itemRow(s, i, gone)))),
      Vector(NoticeAction("Back", NoticeTap.RunAction("sections", args(gone, s)), stays = true),
        NoticeAction("Read all", NoticeTap.RunAction("read", args(gone, s)))), motion, effect)
  }

  // a row under its line, the two one part of the column, so that they come in, and rise as the list closes up, as one
  private def under(row: WidgetNode): WidgetNode =
    WidgetNode.Column(Vector(WidgetNode.Divider, WidgetNode.Heightened(rowed - WidgetStep.divider, row)), gap = 0.0)

  private def itemRow(s: Int, i: Int, gone: Set[String]): WidgetNode = {
    val (who, words) = sections(s)._2(i)
    val at = args(gone, s) + ("item" -> i.toString)
    val tick = WidgetNode.Row(Vector(WidgetNode.Picture(WidgetPicture.Icon(MaterialIcon.Done), 24.0, "Done with " + who)),
      tap = Some(WidgetTap.Action("done", at)))
    WidgetNode.Row(Vector(lines(who, words), tick), tap = Some(WidgetTap.Action("item", at)))
  }

  // as high as the row it stands for, being pressed as that is
  private def doneRow(s: Int, i: Int, gone: Set[String], pops: Boolean): WidgetNode = {
    val mark = WidgetNode.Picture(WidgetPicture.Disc(MaterialIcon.Done, Color.fromHex("22c55e")), 28.0)
    WidgetNode.Row(Vector(if (pops) WidgetNode.Animated(WidgetMotion.Pop, mark) else mark,
      WidgetNode.Text("Done with " + sections(s)._2(i)._1, WidgetText.Title), WidgetNode.Spacer),
      tap = Some(WidgetTap.Action("section", args(gone, s))))
  }

  /** Item `i` done with: its row says so, or goes, as `instead` has it, and a moment later the list is shown without it,
    * closing up over `ghost`, unless something else was pressed meanwhile. Android draws the first with nothing moving but
    * that row. */
  private def finish(s: Int, i: Int, gone: Set[String], instead: WidgetNode, ghost: WidgetNode,
                     effect: Option[String]): Task[Unit] = {
    val place = items(s, gone).indexOf(i)
    if (place < 0) Task(start(gone, WidgetMotion.FromStart))
    else {
      list(s, gone, None, Some(i -> instead), effect)
      val shown = drawings
      val after = gone + key(s, i)
      Task.async[Unit](go => Platform.after(moment, () => go(()))).map { _ =>
        if (drawings != shown) Platform.log("notices: open leaves the list as it is, something else shown")
        else if (items(s, after).isEmpty) start(after, WidgetMotion.FromStart)
        // the heading is the column's first part
        else list(s, after, Some(WidgetMotion.Close(place + 1, under(ghost))))
      }
    }
  }

  private def item(s: Int, i: Int, gone: Set[String], note: String = ""): Unit = {
    val (who, words) = sections(s)._2(i)
    val at = args(gone, s) + ("item" -> i.toString)
    // with something to say under it, only that moves
    post(who, words, "/notices/opened?from=" + who, Vector(under(WidgetNode.Text(words, lines = 4))) ++
      (if (note.isEmpty) Vector.empty
      else Vector(WidgetNode.Animated(WidgetMotion.Pop, WidgetNode.Text(note, WidgetText.Caption, WidgetColour.Accent, 2)))),
      Vector(NoticeAction("Reply", NoticeTap.RunAction("reply", at), input = true, hint = "Reply to " + who, stays = true),
        NoticeAction("Archive", NoticeTap.RunAction("archive", at), stays = true, requiresUnlock = true),
        NoticeAction("Back", NoticeTap.RunAction("back", at), stays = true)),
      if (note.isEmpty) Some(WidgetMotion.FromEnd) else None)
  }

  private def row(title: String, words: String, action: String, args: Map[String, String]): WidgetNode =
    lines(title, words, Some(WidgetTap.Action(action, args)))

  private def lines(title: String, words: String, tap: Option[WidgetTap] = None): WidgetNode =
    WidgetNode.Column(Vector(WidgetNode.Text(title, WidgetText.Title), WidgetNode.Text(words, colour = WidgetColour.Muted)),
      gap = 0.0, tap = tap)

  // on a channel that sounds, so that an update that did would be heard
  private def post(title: String, words: String, path: String, parts: Vector[WidgetNode], buttons: Vector[NoticeAction],
                   motion: Option[WidgetMotion], effect: Option[String] = None): Unit = {
    drawings += 1
    val heading = WidgetNode.Text(title, WidgetText.Title)
    val column = WidgetNode.Column(WidgetNode.Heightened(headed, heading) +: parts, gap = 0.0)
    Platform.showNotice(Notice(title, words, tag = tag, onlyWhenHidden = false,
      noticeIcon = Some(MaterialIcon.Layers), noticeColor = Some(Color.fromHex("7C5CFF")),
      tap = Some(NoticeTap.OpenApp(path)), actions = buttons,
      channel = Some(PushChannel("example.open", "Opened in place", "example", "Example", NoticeImportance.Default)),
      view = Some(NoticeView(WidgetNode.Column(Vector(heading, WidgetNode.Text(words, colour = WidgetColour.Muted)), gap = 0.0),
        motion.fold(column)(m => WidgetNode.Animated(m, column)), effect = effect, effectOnRows = true)),
      tellsDismissal = true, alertOnce = true), () => ())
    Platform.log("notices: open shows " + title + " (" + words + "), " + motion.fold("still")(said) +
      effect.fold("")(e => " under " + e) + ruled(parts))
  }

  // where the rows' lines are, in dp from the view's top, as long as no row needs more than its height
  private def ruled(parts: Vector[WidgetNode]): String = {
    val rows = parts.takeWhile { case WidgetNode.Column(WidgetNode.Divider +: _, _, _, _) => true; case _ => false }.size
    if (rows == 0) ""
    else (0 until rows).map(i => (headed + rowed * i).toInt.toString).mkString(", lines at ", ", ", " dp")
  }

  private def said(motion: WidgetMotion): String = motion match {
    case WidgetMotion.Close(at, _) => "closing up from place " + at.toString
    case WidgetMotion.FromStart => "from the start"
    case WidgetMotion.FromEnd => "from the end"
    case WidgetMotion.FromBelow => "from below"
    case WidgetMotion.Pop => "popping"
    case WidgetMotion.Leave => "leaving"
  }

  /** A press on it: the row or button `action`, with where it was; done once what follows it has been shown. */
  def pressed(action: String, args: Map[String, String]): Task[Unit] = {
    val (s, i) = at(args)
    val gone = done(args)
    action match {
      case "sections" => Task(start(gone, WidgetMotion.FromStart))
      case _ if !sections.isDefinedAt(s) => Task(Platform.log("notices: open has no section for " + action))
      case "section" => Task(list(s, gone, Some(WidgetMotion.FromEnd)))
      case "back" => Task(list(s, gone, Some(WidgetMotion.FromStart)))
      // the button took it away
      case "read" => Task(Platform.log("notices: open read all of " + s.toString))
      case _ if !sections(s)._2.isDefinedAt(i) => Task(Platform.log("notices: open has no item for " + action))
      case "item" => Task(item(s, i, gone))
      case "done" =>
        Platform.log("notices: open done with " + key(s, i))
        finish(s, i, gone, doneRow(s, i, gone, pops = true), doneRow(s, i, gone, pops = false), Some("example_confetti"))
      case "archive" =>
        Platform.log("notices: open archived " + key(s, i))
        finish(s, i, gone, WidgetNode.Animated(WidgetMotion.Leave, itemRow(s, i, gone)), WidgetNode.Spacer, None)
      case other => Task(Platform.log("notices: open does nothing for " + other))
    }
  }

  /** What was typed into an item's Reply, shown under it. */
  def replied(args: Map[String, String], text: String): Unit = {
    val (s, i) = at(args)
    if (sections.lift(s).exists(_._2.isDefinedAt(i)))
      item(s, i, done(args), "You: " + text)
  }

  // the items done with, among a press's args
  private def done(args: Map[String, String]): Set[String] =
    args.getOrElse("gone", "").split(",").filter(_.nonEmpty).toSet

  private def key(s: Int, i: Int): String = s.toString + "/" + i.toString

  private def args(gone: Set[String], s: Int): Map[String, String] =
    Map("section" -> s.toString, "gone" -> gone.toList.sorted.mkString(","))

  private def at(args: Map[String, String]): (Int, Int) = {
    val number = (key: String) => args.get(key).flatMap(_.toIntOption).getOrElse(-1)
    (number("section"), number("item"))
  }
}
