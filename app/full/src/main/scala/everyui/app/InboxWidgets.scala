package everyui.app

import everyui.Color
import everyui.async.Task
import everyui.chat.Participant
import everyui.font.MaterialIcon
import everyui.render.Platform
import everyui.widget.{WidgetApp, WidgetCell, WidgetChoice, WidgetColour, WidgetGround, WidgetKind, WidgetNode,
  WidgetPicture, WidgetRequest, WidgetSetting, WidgetSettingOption, WidgetSize, WidgetTap, WidgetText}

/** The example app's home-screen widgets, "inbox", "chat" and "icon" (build.sbt names this object and the kinds,
  * `everyuiWidgets`). "chat" is one cell, a persona's face over their name, chosen from three in its configure screen
  * (one of them only) or before it is placed (InboxScreen, `Widgets.pin`); a press opens the app at `/inbox/chat-<id>`,
  * with the room after it where one was chosen (a setting whose options are asked for, "Room").
  * "icon" is the same with no ground, as an app's icon is: a letter on a colour over a white name with a shadow under it,
  * one of sixty people, whom its configure screen has a search field for.
  * "inbox" is made-up mail from three made-up accounts, chosen in its configure screen. Compact, the unread count of the chosen
  * accounts; medium, a header with a Refresh (an action, which brings one more message) over the messages that fit in
  * a column, and large over a list of them that scrolls. Each message opens the app at `/inbox/<id>` (InboxDemo) and
  * has a "Mark read" tick (an action, with the message's id and sender as its args, which takes it out of the widget
  * and notes it in the log), within the row whose tap opens the message or beside the part that does, as a setting
  * chooses ("Mark read"). Counts only, the accounts and their counts, with no senders or subjects. Its ground is
  * translucent, the wallpaper showing through, with each part on a card. Its text size is chosen for each widget in
  * its configure screen (a setting, "Text size"), drawn through `WidgetNode.Scaled`. */
object InboxWidgets extends WidgetApp {
  private val group = "Mail accounts"
  private val accounts: Vector[WidgetChoice] = Vector(WidgetChoice("work", "matt@work.example", group),
    WidgetChoice("home", "matt@home.example", group), WidgetChoice("lists", "lists@example.org", group))

  // id, account, sender, subject, when
  private val mail: Vector[(String, String, String, String, String)] = Vector(
    ("m1", "work", "Ada Lovelace", "The engine's notes, with the corrections", "9:41"),
    ("m2", "home", "Grace Hopper", "Dinner on Friday?", "9:12"),
    ("m3", "lists", "Scala Users", "[scala-users] Braces or not, once more", "8:55"),
    ("m4", "work", "Alan Turing", "Re: a machine that answers questions", "8:30"),
    ("m5", "home", "Hedy Lamarr", "Photos from the weekend", "Yesterday"),
    ("m6", "lists", "Android Developers", "What's new in widgets", "Yesterday"),
    ("m7", "work", "Edsger Dijkstra", "On the cruelty of really teaching computing", "Mon"))
  // the configure screen's "Text size", each option's key and what it scales the words by
  private val textSizes: Vector[(String, String, Double)] =
    Vector(("small", "Small", 0.9), ("normal", "Normal", 1.0), ("large", "Large", 1.25))
  private val textSize = WidgetSetting("textSize", "Text size", textSizes.map((k, l, _) => WidgetSettingOption(k, l)),
    "normal", "The size of the widget's words, its rows growing with them")
  // where each message's "Mark read" tick is: within the row whose tap opens it, or beside the part that does
  private val tickPlace = WidgetSetting("tick", "Mark read", Vector(WidgetSettingOption("inside", "In the row"),
    WidgetSettingOption("beside", "Beside it")), "inside", "Where each message's tick is: within its row or beside it")
  // what each Refresh brings: one more, made up, at the top
  @volatile private var arrived = 0
  // the messages marked read from the widget, while the process lasts
  @volatile private var read = Set.empty[String]

  val inbox: WidgetKind = WidgetKind("inbox", "Inbox", "Unread mail from the accounts you choose", "images/icon.png",
    Set(WidgetSize.Compact, WidgetSize.Medium, WidgetSize.Large), () => Task.pure(accounts),
    offered => offered.map(_.key).toSet, draw, act, groundOpacity = 0.35,
    settings = Vector(textSize, tickPlace))

  // who a chat can be with: a face of each sort, an icon on a colour and one of the app's pictures cut round
  private val personas: Vector[WidgetChoice] = Vector(
    WidgetChoice("ada", "Ada", picture = Some(WidgetPicture.Disc(MaterialIcon.Star, Color.fromHex("0ea5e9")))),
    WidgetChoice("grace", "Grace", picture = Some(WidgetPicture.Disc(MaterialIcon.Favorite, Color.fromHex("db2777")))),
    WidgetChoice("example", "The example", picture = Some(WidgetPicture.Round(WidgetPicture.Asset("images/icon.png")))))
  // which room the chat is in: the person's own, asked for as the configure screen opens and half a second in coming,
  // more than chips would hold
  private val rooms: Vector[WidgetSettingOption] = (1 to 12).map(n => WidgetSettingOption("room" + n.toString,
    "Room " + n.toString, Some(WidgetPicture.Disc(MaterialIcon.Mail, Color.fromHex("0ea5e9"))))).toVector
  private val room = WidgetSetting.asked("room", "Room", () => Task.async[Vector[WidgetSettingOption]](done =>
    Platform.after(0.5, () => done(rooms))), note = "Where the chat starts: nowhere in particular until one is chosen")
  val chat: WidgetKind = WidgetKind("chat", "Chat", "Start a chat with somebody you choose", "images/icon.png",
    Set(WidgetSize.Cell), () => Task.pure(personas), _.headOption.map(_.key).toSet, face, privacy = false,
    groundOpacity = 0.6, settings = Vector(room), single = true)

  // people enough for a search field, each a letter on a colour of their own
  private val people: Vector[WidgetChoice] = Vector("Zoë", "Łukasz", "Ágnes", "Омар", "ليلى", "李雷").flatMap(name =>
    (1 to 10).map(n => name + " " + n.toString)).map(name => WidgetChoice(name, name, picture = Some(WidgetPicture.Round(
      WidgetPicture.Letter(name, Participant.colourOf(name))))))
  val icon: WidgetKind = WidgetKind("icon", "Chat icon", "Somebody to chat with, on the phone's wallpaper", "images/icon.png",
    Set(WidgetSize.Cell), () => Task.pure(people), _.headOption.map(_.key).toSet, bare, privacy = false,
    groundOpacity = 0.0, single = true)

  // each part on a card of the theme's surface, more opaque than the widget's own ground, so the words read over a
  // busy wallpaper that shows through around them
  private val card = Some(WidgetGround(WidgetColour.Surface, opacity = 0.8, radius = 12.0, padding = 8.0))

  def kinds: List[WidgetKind] = List(inbox, chat, icon)

  private def messages(choices: Set[String]): Vector[(String, String, String, String, String)] = {
    val fresh = (1 to arrived).reverse.map(n => ("n" + n.toString, "work", "Example sender " + n.toString,
      "A new message, number " + n.toString, "now")).toVector
    (fresh ++ mail).filter(m => choices.contains(m._2) && !read.contains(m._1))
  }

  private def face(request: WidgetRequest): Task[WidgetNode] = Task.pure {
    val who = personas.find(p => request.choices.contains(p.key)).getOrElse(personas.head)
    WidgetCell(request, who.picture.getOrElse(WidgetPicture.Icon(MaterialIcon.Mail)),
      "/inbox/chat-" + who.key + request.chosen.get(room.key).map("-" + _).getOrElse(""), who.label)
  }

  private def bare(request: WidgetRequest): Task[WidgetNode] = Task.pure {
    val who = people.find(p => request.choices.contains(p.key)).getOrElse(people.head)
    WidgetNode.Shadowed(WidgetCell(request, WidgetPicture.Letter(who.label, Participant.colourOf(who.key)),
      "/inbox/chat-icon", who.label, WidgetColour.Exact(Color.White)))
  }

  private def draw(request: WidgetRequest): Task[WidgetNode] = Task.pure {
    val scale = request.settings.get(textSize.key).flatMap(k => textSizes.find(_._1 == k)).map(_._3).getOrElse(1.0)
    WidgetNode.Scaled(scale, tree(request, scale))
  }

  private def tree(request: WidgetRequest, scale: Double): WidgetNode = {
    val shown = messages(request.choices)
    val count = shown.size.toString
    if (request.size == WidgetSize.Compact) {
      // the count beside the icon, at the foot, and "unread" under it where there is room (76 points: the count's
      // line, a gap and the caption's, the card's padding, with a launcher's own margin to spare),
      // the lines the taller as the words are scaled
      val number = WidgetNode.Row(Vector(
        WidgetNode.Text(count, WidgetText.Count, WidgetColour.Accent, label = count + " unread"),
        WidgetNode.Spacer,
        WidgetNode.Picture(WidgetPicture.Icon(MaterialIcon.Mail), 22.0)))
      val caption = if (request.height > 0.0 && request.height < 76.0 * scale) Vector.empty
        else Vector(WidgetNode.Text("unread", WidgetText.Caption, WidgetColour.Muted))
      // the count on a card at the foot, the wallpaper showing through above it
      WidgetNode.Column(Vector(WidgetNode.Spacer, WidgetNode.Column(Vector(number) ++ caption, ground = card)),
        tap = Some(WidgetTap.Open("/inbox")))
    }
    else {
      val header = WidgetNode.Row(Vector(
        WidgetNode.Text("Inbox", WidgetText.Title),
        WidgetNode.Text(count, WidgetText.Caption, WidgetColour.Muted, label = count + " unread"),
        WidgetNode.Spacer,
        WidgetNode.Button("Refresh", Some(MaterialIcon.Refresh), WidgetTap.Action("refresh"))),
        tap = Some(WidgetTap.Open("/inbox")), ground = card)
      val rows =
        if (request.countsOnly) accounts.filter(a => request.choices.contains(a.key)).map { a =>
          val n = shown.count(_._2 == a.key).toString
          WidgetNode.Row(Vector(WidgetNode.Text(a.label), WidgetNode.Spacer, WidgetNode.Text(n, WidgetText.Title)),
            tap = Some(WidgetTap.Open("/inbox")), ground = card)
        }
        else shown.map { (id, _, from, subject, at) =>
          val tick = WidgetNode.Row(Vector(WidgetNode.Picture(WidgetPicture.Icon(MaterialIcon.Done), 22.0,
            "Mark read")), tap = Some(WidgetTap.Action("read", Map("id" -> id, "from" -> from))))
          val words = Vector(WidgetNode.Column(Vector(WidgetNode.Text(from), WidgetNode.Text(subject,
            WidgetText.Caption, WidgetColour.Muted)), gap = 2.0), WidgetNode.Text(at, WidgetText.Caption,
            WidgetColour.Muted))
          val open = Some(WidgetTap.Open("/inbox/" + id))
          // the tick's tap within the row's, the rest of the row opening the message; or the tick and the words
          // side by side on the card, each with its own tap
          if (request.settings.get(tickPlace.key).contains("beside"))
            WidgetNode.Row(Vector(tick, WidgetNode.Row(words, tap = open)), gap = 8.0, ground = card)
          else WidgetNode.Row(words :+ tick, tap = open, ground = card)
        }
      // large, a list that scrolls; medium, the rows that fit in a column under the header (its line, 48 points,
      // and each card's two, 64), or the first row alone where the header and a row do not fit
      val fit = if (request.height <= 0.0) 2 else ((request.height - 48.0) / (64.0 * scale)).toInt
      if (request.size == WidgetSize.Large)
        WidgetNode.Column(Vector(header, WidgetNode.Items(rows, "No unread mail")), gap = 8.0)
      else if (rows.isEmpty)
        WidgetNode.Column(Vector(header, WidgetNode.Text("No unread mail", colour = WidgetColour.Muted)), gap = 8.0)
      else if (fit < 1) WidgetNode.Column(rows.take(1))
      else WidgetNode.Column(Vector(header) ++ rows.take(fit), gap = 8.0)
    }
  }

  private def act(request: WidgetRequest, name: String, args: Map[String, String]): Task[Unit] = Task {
    if (name == "refresh") arrived += 1
    if (name == "read") args.get("id").foreach { id =>
      read += id
      Platform.log("inbox widget: marked " + id + " read (from " + args.getOrElse("from", "") + ")")
    }
  }
}
