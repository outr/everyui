package everyui.app

import everyui.async.Task
import everyui.Color
import everyui.chat.*
import everyui.component.*
import everyui.component.types.{FontWeight, TextDirection, WhiteSpace}
import everyui.font.MaterialIcon
import everyui.i18n.{DateText, Direction}
import everyui.render.Platform
import everyui.theme.{Palette, Theme}
import everyui.ui
import everyui.util.Clock
import reactify.*

/** A group room in `everyui.chat.ChatView`, under a switch across the top that draws it as bubbles, plain rows or
  * compact (`Transcript.looks`, set as `Transcript.conversationLook`), live, the rows in sight drawn again and the
  * place kept (`look=rows` or `look=compact` to open in one; `chat look <name>` logged as it changes). Its opening
  * holds every kind of row each look places: messages from several people and agents and your own, reasoning, tool
  * calls, a card of the app's (`ChatEntry.Custom`), notes with their times, the day's separator, somebody at work,
  * mentions (`ChatView.mentions`) and highlighted questions. The room: three people (one of them you, one writing in
  * Arabic) and two agents, with 2000 earlier entries to scroll back through, fetched a hundred at a time. Once it
  * opens, timers play a conversation: an agent thinks, messages The Oracle (the words it sent arriving after it starts, and failing), runs a tool that
  * succeeds and one that fails, and streams a long reply while the status bar shows who is working; another asks for
  * approval with a card of its own. Before them, tool calls led by The Oracle's portrait (with the message sent, cut
  * to three lines), a search icon and a terminal icon (with the command), and a call watching a CI run that never
  * ends. Every tool call has an aside, when it began and how long it took ("9:42:13 AM · 1.2 s"), with a hint saying
  * so in words; a running one's ticks each second until it settles. Each message runs the way its own words do,
  * the Arabic ones right to left and the English ones left to right whichever way the app reads, and a long link, path
  * and hash break inside their bubble. Messages are Markdown: the long reply has a list, a table, code and a link, and an
  * Arabic one a list whose bullets stand on its right. What is typed in the field at the bottom is sent as yours, and
  * answered. Resting the pointer on a message, or the cursor with the focus on the transcript, shows Copy message
  * beside it (`Transcript.messageActions`), where there is a clipboard. Sam has a picture, which a click on his avatar
  * or name shows whole; `author=log` logs the press (`chat author <id> <message>`) in its place. `theme=light` for
  * the light theme, `rtl=1` for right to left. `rails=1` gives every entry its topic's rail (`ChatEntry.rail`), one
  * of twelve colours by the topic's index (`topicColors`), each topic begun by its marker; a reply gets its rail once
  * it is whole. `queue=1` writes with a Composer whose messages queue while a reply comes (`afterstop=drain` to go on
  * after Stop, `seed=1` to start with a paused queue), each queued message with Send now and Stop and send of the
  * app's (`Composer.queuedActions`), logged. Helper asks you a question (`ChatEntry.Message.attention`), Ignore under it
  * (`ChatEntry.Message.actions`) setting it aside, as Scout's already is, and asks three more in a long reply,
  * each highlighted where it is (`ChatEntry.Message.highlights`), the words under it counting them and bringing each
  * into view in turn (`jump=<n>` presses them n times, a second apart). `turns=1` shows a turn header naming the
  * message of yours each reply answers (`Transcript.turnHeader`). Who is working shows in the transcript, a row each
  * (`ChatView.workingInline`: Layla from the start), the release notes' worker with a long brief, cut to three lines;
  * `working=bar` shows them over the composer instead. Helper's first message links a file shared in the room
  * (`demo-file:plan.md`), which the app answers (`Link.handle`), logging `chat file plan.md`. Last, Helper's reply to
  * another session and a message come from one say so over their words (`ChatEntry.Message.direction`), and Helper asks a question answered by a chip
  * under it (`ChatEntry.Message.replies`), and two more with a group of chips each, every press logged (`chat reply
  * <id> <label>`); `answer=1` presses the first of each group a second on, and `still=1` leaves the conversation as it
  * opens, nothing played. In `queue=1` where the message is sent from is a
  * chip after the files (`Composer.extraChips`), `place=1` to start with one. `tables=1` adds six messages after the
  * opening's, each with a table, narrow and wide in turn and a link in each, for drags and taps begun on a table.
  * `more=1` gives each message one ⋮ beside it in place of Copy message, its menu (Copy message, Ignore) the message's
  * own too, for a finger held on it or the secondary button, as Voidcraft has it; each choice is logged (`chat more
  * <label> <id>`). Logs `chat ok` once built. */
object ChatDemo {
  private def you: Participant = Participant("u-you", "You")
  private def sam: Participant = Participant("u-sam", "Sam", Some(Platform.resolvePath("/images/everyui-mark.png")))
  private def helper: Participant = Participant("agent-helper", "Helper")
  private def scout: Participant = Participant("agent-scout", "Scout")
  private def layla: Participant = Participant("u-layla", "ليلى")
  private def oracle: Participant =
    Participant("agent-oracle", "The Oracle", Some(Platform.resolvePath("/images/icon.png")))
  // the sessions elsewhere that Helper writes to and hears from
  private def elsewhere: Participant = Participant("s-everyui", "everyui")
  private def nabo: Participant = Participant("s-nabotv", "NaboTV")

  def run(): Unit = {
    if (Platform.launchArg("theme") == "light") Theme.palette @= Palette.light
    if (Platform.launchArg("rtl") == "1") Direction.set(true)
    ui.backgroundColor := Theme.background()
    val start = Clock.real()
    val entries: Var[Vector[ChatEntry]] = Var(opening(start))
    val working: Var[Vector[Working]] = Var(Vector.empty)
    val connection: Var[ConnectionState] = Var(ConnectionState.Connected)
    // the earlier history, fetched from the newest back: how many are still to come
    val left: Var[Int] = Var(ChatDemo.history)
    val older: () => Task[Vector[ChatEntry]] = () => Task.async[Vector[ChatEntry]] { done =>
      Platform.after(0.6, () => {
        val to = left()
        val from = math.max(0, to - ChatDemo.page)
        left @= from
        done((from until to).toVector.map(i => past(i, start)))
      })
    }
    topicAt = 21
    val queueing = Platform.launchArg("queue") == "1"
    val field = new TextInput("Message the room")
    val composer: Component = if (queueing) queued(entries, working) else {
      val bar = new Container {
        size.height @= 72.0
        backgroundColor := Theme.surface()
        children += field
      }
      field.position.left @= 12.0
      field.position.top @= 8.0
      field.size.width := bar.size.width() - 24.0
      bar
    }
    val chat = new ChatView(entries, Some(older), working, connection, Some(composer))
    // reactions, kept here as an app's store would keep them: the demo's two first messages reacted to, and a press
    // answered by changing the message's
    chat.reactionsEnabled @= true
    entries().foreach {
      case m: ChatEntry.Message if m.id == "o1" => m.reactions @= List(ChatReaction("\ud83d\udc4d", 2, mine = true, List("You", "Helper")))
      case m: ChatEntry.Message if m.id == "o4" => m.reactions @= List(ChatReaction("\ud83c\udf89", 1, mine = false, List("Sam")),
        ChatReaction("\ud83d\udc40", 3, mine = false, List("Sam", "Layla", "Helper")))
      case _ => ()
    }
    chat.onReact.attach { r =>
      Platform.log("chat reacted " + r.entryId + " " + r.emoji + " " + r.on.toString)
      entries().collectFirst { case m: ChatEntry.Message if m.id == r.entryId => m }.foreach { m =>
        val was = m.reactions().find(_.emoji == r.emoji)
        val count = was.map(_.count).getOrElse(0) + (if (r.on) 1 else -1)
        val rest = m.reactions().filterNot(_.emoji == r.emoji)
        m.reactions @= (if (count <= 0) rest else was match {
          case Some(x) => m.reactions().map(y => if (y.emoji == r.emoji) x.copy(count = count, mine = r.on) else y)
          case None => rest :+ ChatReaction(r.emoji, count, r.on, List("You"))
        })
      }
    }
    // a file shared in the room, linked by a scheme of the app's own: the app answers it (`Link.handle`)
    Link.handle("demo-file") { href =>
      Platform.log("chat file " + href.stripPrefix("demo-file:"))
      true
    }
    chat.rails @= railed
    chat.workingInline @= inline
    // the look the conversation is drawn in, chosen at the top: under it, the conversation
    val switch = lookSwitch(chat)
    chat.position.top := switch.size.height()
    chat.size.width := ui.size.width()
    chat.size.height := math.max(0.0, ui.size.height() - switch.size.height())
    chat.mentions @= Set("Sam", "Helper")
    // somebody at work from the start, in the transcript's own row unless `working=bar`
    working @= Vector(Working("w-layla", layla, "checking the Arabic release notes", start - 90000L))
    field.submitted.attach { text =>
      if (text.trim.nonEmpty) {
        field.value @= ""
        add(entries, now(ChatEntry.message("you-" + Clock.real().toString, you, self = true, text, Some(Clock.real()))))
        Platform.after(0.8, () => reply(entries, working, scout, "Noted: \"" + text.trim + "\". I'll fold it into the plan."))
      }
    }
    // a turn header naming the person's message each reply answers (`turns=1`), and the long reply's questions jumped
    // to that many times, a second apart, once it has settled (`jump=<n>`)
    if (Platform.launchArg("turns") == "1") chat.transcript.turnHeader @= Some((e: ChatEntry) => e match {
      case m: ChatEntry.Message if m.self => Some(TurnHeader.of(m))
      case _ => None
    })
    Platform.launchArg("jump").toIntOption.foreach(n => (1 to n).foreach(k =>
      Platform.after(2.0 + k.toDouble, () => chat.transcript.nextHighlight("q2"))))
    // tool call summaries cut to one line rather than wrapped (`oneline=1`)
    if (Platform.launchArg("oneline") == "1") chat.transcript.oneLineSummaries @= true
    if (Platform.launchArg("author") == "log")
      chat.onAuthor @= Some((p: AuthorPressed) =>
        Platform.log("chat author " + p.participant.id + " " + p.messageId.getOrElse("-")))
    if (Platform.launchArg("more") == "1") more(chat)
    ui.children += switch
    ui.children += chat
    chat.focus()
    composer match {
      case c: Composer => c.focusField()
      case _ => ()
    }
    // the conversation left as it opens (`still=1`); the first answer to each question pressed, a second on, as a tap
    // presses it (`answer=1`)
    if (Platform.launchArg("still") != "1") play(entries, working, connection, chat)
    if (Platform.launchArg("answer") == "1") Platform.after(1.0, () => answer(chat))
    if (Platform.launchArg("probe") == "1") probe(chat)
    Platform.log("chat ok " + chat.size.width().toInt.toString + "x" + chat.size.height().toInt.toString)
  }

  // `more=1`: beside each message a ⋮ (More) and nothing else, its menu (Copy message, Ignore) hung under the buttons,
  // as an app does that gathers its actions in one menu, and the same menu as the message's own (a finger held on it,
  // the secondary button); each choice logged (`chat more <label> <id>`)
  private def more(chat: ChatView): Unit = {
    def items(m: ChatEntry.Message): List[everyui.menu.MenuItem] = List("Copy message", "Ignore").map(label =>
      everyui.menu.MenuItem(label, () => Platform.log("chat more " + label + " " + m.id)))
    chat.transcript.messageActions @= { (e: ChatEntry) => e match {
      case m: ChatEntry.Message => List(MessageAction(MaterialIcon.MoreVert, "More", () =>
        chat.transcript.actions.foreach(bar =>
          everyui.menu.Menu.at(bar.absoluteLeft, bar.absoluteTop + bar.size.height() + 4.0, items(m)))))
      case _ => Nil
    } }
    chat.transcript.menu @= { (e: ChatEntry) => e match {
      case m: ChatEntry.Message => items(m)
      case _ => Nil
    } }
  }

  // `queue=1`: a Composer whose messages wait while a reply comes (Composer.queueWhileBusy), each reply streaming for
  // some seconds, so several typed meanwhile are queued and then go one reply at a time; `afterstop=drain` lets Stop
  // go on with the queue rather than pausing it. Logs `chat queue sent <words>` as each goes, `chat queue stopped`, and
  // `chat queue action stop tools` for the app's action on the paused queue (Stop tools).
  private def queued(entries: Var[Vector[ChatEntry]], working: Var[Vector[Working]]): Composer = {
    val turn: Var[Int] = Var(0)
    val busy: Var[Boolean] = Var(false)
    val composer = new Composer(d => {
      Platform.log("chat queue sent " + d.text.replace("\n", "\\n") + " files=" + d.attachments.length.toString)
      add(entries, now(ChatEntry.message("you-" + Clock.real().toString, you, self = true, d.text, Some(Clock.real()))))
      busy @= true
      turn @= turn() + 1
      val mine = turn()
      working @= working() :+ Working("w-queue", scout, "replying", Clock.real())
      Platform.after(0.6, () => if (turn() == mine) {
        val m = now(ChatEntry.message(scout.id + "-" + Clock.real().toString, scout, self = false, time = Some(Clock.real()),
          streaming = true))
        add(entries, m)
        val text = "Noted: \"" + d.text.trim + "\". " + ChatDemo.longReply
        // a few letters every 50 ms: several seconds to the end, unless Stop ends it first
        def on(at: Int): Unit = if (turn() == mine) {
          if (at >= text.length) {
            m.streaming @= false
            working @= working().filterNot(_.id == "w-queue")
            busy @= false
          }
          else Platform.after(0.05, () => {
            m.text @= text.substring(0, math.min(text.length, at + 5))
            on(at + 5)
          })
        }
        on(0)
      })
    }, onStop = () => {
      Platform.log("chat queue stopped")
      turn @= turn() + 1
      working @= working().filterNot(_.id == "w-queue")
      busy @= false
    })
    composer.queueWhileBusy @= true
    if (Platform.launchArg("afterstop") == "drain") composer.queueAfterStop @= QueueAfterStop.Drain
    composer.busy := busy()
    composer.placeholder @= "Message the room"
    // an app's own action on the paused queue's line, after the composer's
    composer.queueActions @= List(QueueAction("Stop tools", () => Platform.log("chat queue action stop tools"),
      Some(MaterialIcon.StopCircle)))
    // and its own on each queued message, before Edit and Remove: each takes the message off the queue
    composer.queuedActions @= (d => List(
      QueuedAction(MaterialIcon.Send, "Send now", () => {
        Platform.log("chat queue send now " + d.text)
        true
      }),
      QueuedAction(MaterialIcon.StopCircle, "Stop and send", () => {
        Platform.log("chat queue stop and send " + d.text)
        true
      })))
    place(composer)
    // `seed=1`: a queue kept from before a reload, paused until it is resumed, one of its messages with two files
    if (Platform.launchArg("seed") == "1") {
      composer.queue @= List(Draft("Kept from before the reload", Nil), Draft("With the two logs from last night",
        List(Attachment.pasted("build log\nok"), Attachment.pasted("test log\n1 failed"))))
      composer.queuePaused @= true
    }
    composer
  }

  // where the message is sent from, as a chip after the files (`Composer.extraChips`): pressed, a menu of places; its ×
  // takes it off, and "Add a location" in the "+" menu puts it back. Lisbon at first with `place=1`. Logs
  // `chat place <name>` as it changes.
  private def place(composer: Composer): Unit = {
    val at: Var[Option[String]] = Var(if (Platform.launchArg("place") == "1") Some("Lisbon") else None)
    val places = List("Lisbon", "Porto", "Reykjavík", "Kyoto")
    def chose(p: Option[String]): Unit = {
      at @= p
      Platform.log("chat place " + p.getOrElse("none"))
    }
    composer.extraChips := at().toList.map(p => ComposerChip("place", MaterialIcon.Place, p,
      Some("Where this message is sent from"),
      onPress = (chip: Component) => everyui.menu.Menu.below(chip, places.map(c =>
        everyui.menu.MenuItem(c, () => chose(Some(c)), MaterialIcon.Place))),
      onRemove = Some(() => chose(None))))
    composer.plusItems := (if (at().isEmpty) List(ComposerItem("Add a location", Some(MaterialIcon.Place),
      action = () => chose(Some(places.head)))) else Nil)
  }

  /** The body of a reply in `queue=1`: long enough to take several seconds to stream. */
  val longReply: String = "I'll fold it into the plan. The reconnect test comes first, since it is the one thing " +
    "holding the release; then the two TODOs, which are small; then the notes, which Sam needs by noon. If anything " +
    "else turns up while I work through them I'll say so here before I start on it, rather than after."

  // twice a second, where the transcript stands: whether it is pinned, how far down of how far, what shows first
  private def probe(chat: ChatView): Unit = Platform.after(0.5, () => {
    val t = chat.transcript
    val first = if (t.list.count == 0) -1 else t.list.indexAt(t.list.offset())
    Platform.log("chat probe pinned=" + t.pin.pinned().toString + " unseen=" + t.pin.unseen().toString +
      " offset=" + t.list.offset().toInt.toString + " furthest=" + (t.list.total - t.list.size.height()).toInt.toString +
      " entries=" + t.entries().size.toString + " loading=" + t.loading().toString +
      " first=" + (if (first < 0) "" else t.list.keyAt(first) + "@" + (t.list.top(first) - t.list.offset()).toInt.toString))
    probe(chat)
  })

  /** What was sent to The Oracle: long enough to be cut to three lines until its line is opened. */
  val toOracle: String = "Hello Oracle. Luma here. Can you help me create a new Persona? I would like one that reviews " +
    "pull requests the way our team does: it reads the diff, runs the tests, points out anything that breaks the style " +
    "guide in `CONTRIBUTING.md`, and writes its findings as **short** comments rather than one long essay. It should " +
    "also know when to stay quiet, and say so."

  /** How many earlier entries there are, and how many come at a time. */
  val history: Int = 2000
  val page: Int = 100

  private def add(entries: Var[Vector[ChatEntry]], e: ChatEntry): Unit = entries @= entries() :+ e

  /** A topic's rail colour, by its index, wrapping: twelve that read on the dark theme and the light. */
  val topicColors: Vector[Color] = Vector("#e5484d", "#f76b15", "#ffb224", "#99d52a", "#30a46c", "#12a594",
    "#05a2c2", "#0090ff", "#3e63dd", "#8e4ec6", "#d6409f", "#a18072").map(Color.fromHex)

  private def railed: Boolean = Platform.launchArg("rails") == "1"
  private def inline: Boolean = Platform.launchArg("working") != "bar"

  /** The ready-made looks the switch at the top chooses from, each in one line, and what each is called. */
  def looks: Vector[(String, ConversationLook)] = Vector(
    "Bubbles" -> Transcript.looks.bubbles,
    "Plain rows" -> Transcript.looks.plainRows,
    "Compact" -> Transcript.looks.compact)
  // the look to open in: `look=rows` or `look=compact`, else bubbles
  private def lookAtStart: Int = Platform.launchArg("look") match {
    case "rows" => 1
    case "compact" => 2
    case _ => 0
  }

  // a segmented switch across the top choosing the conversation's look (`Transcript.conversationLook`), live: the rows
  // in sight drawn again, the place scrolled to kept. The arrows go along it, and Down into the transcript. Logs
  // `chat look <name>` as it changes.
  private def lookSwitch(chat: ChatView): Container = {
    val chosen: Var[Int] = Var(lookAtStart)
    val choices = looks.zipWithIndex.map { case ((name, _), i) => new Choice(name, chosen() == i, () => chosen @= i) }
    val forward = if (Direction.rtl()) everyui.event.Key.ArrowLeft else everyui.event.Key.ArrowRight
    val back = if (Direction.rtl()) everyui.event.Key.ArrowRight else everyui.event.Key.ArrowLeft
    choices.zipWithIndex.foreach { case (c, i) =>
      if (i > 0) c.exitFocus(back, choices(i - 1))
      if (i < choices.length - 1) c.exitFocus(forward, choices(i + 1))
      c.exitFocus(everyui.event.Key.ArrowDown, chat.transcript.list)
    }
    val line = Row(6.0, middle = true)(choices*)
    line.semantics @= everyui.component.types.Semantics("radiogroup", label = "Conversation look")
    val bar = new Container {
      size.width := ui.size.width()
      size.height @= 44.0
      backgroundColor := Theme.surface()
      children += line
    }
    line.position.left := (bar.size.width() - line.size.width()) / 2.0
    line.position.top := (bar.size.height() - line.size.height()) / 2.0
    def chose(i: Int): Unit = {
      chat.transcript.conversationLook @= looks(i)._2
      Platform.log("chat look " + looks(i)._1)
    }
    if (chosen() != 0) chose(chosen())
    chosen.attach(chose)
    bar
  }

  // a card of the app's own in the conversation (`ChatEntry.Custom`): the build that is out, with a button of its own
  private def buildCard(): Component = {
    val title = new TextView {
      content @= "Release candidate 2.0.0-rc1"
      font.size @= 13.5
      font.weight @= FontWeight.SemiBold
      color := Theme.text()
    }
    val said = new TextView {
      content @= "Built 8 minutes ago · 412 of 413 tests pass"
      font.size @= 12.5
      color := Theme.muted()
    }
    val open = new Button("Open the build", () => Platform.log("chat card open"))
    val column = Column(6.0)(title, said, open)
    val card = new Container {
      size.width @= 320.0
      size.height := column.size.height() + 24.0
      radius @= 12.0
      borderWidth @= 1.0
      borderColor := Theme.border()
      backgroundColor := Theme.raised()
      children += column
    }
    column.position.left @= 12.0
    column.position.top @= 12.0
    card
  }
  // `tables=1`: messages after the opening's, each holding a table, narrow (it fits) and wide (a long path in it
  // scrolls it sideways), with a link in each, for touches that begin on a table's body
  private def tables(start: Long): Vector[ChatEntry] = if (Platform.launchArg("tables") != "1") Vector.empty else
    (0 until 6).toVector.map { i =>
      val table = if (i % 2 == 0) "| Area | Status |\n|---|---|\n| Tests | 412 passed, 1 failed |\n| TODOs | 2 open |\n" +
        "| Docs | [the plan](demo-file:plan.md) |\n| Build | green |\n"
      else "| File | Change |\n|---|---|\n| `shared/src/main/scala/everyui/component/ScrollContainer.scala` | the drag " +
        "settles once |\n| `android/src/main/scala/everyui/render/RenderNode.scala` | [the plan](demo-file:plan.md) |\n" +
        "| `shared/src/main/scala/everyui/list/VirtualList.scala` | rows follow the finger |\n"
      ChatEntry.message("tb" + i.toString, helper, self = false, "Table " + i.toString + ":\n\n" + table +
        "\nThe end of table " + i.toString + ".", Some(start - 30000L + i * 1000L))
    }
  private val notesBrief: String = "drafting the release notes · modelId: helper-large, systemPrompt: You are an expert " +
    "in release engineering who reads the whole history of a project before answering, weighs every open pull " +
    "request, and writes the notes for a release in the voice of the team, plainly, with the risks first and the " +
    "thanks last."
  // the topic the conversation is in, by its index in the topic history: the earlier history's are Sprint 0 to 20
  private var topicAt: Int = 21
  private def topicName(index: Int): String = index match {
    case 21 => "Release planning"
    case 22 => "Release 2.0 plan"
    case _ => "Sprint " + index.toString
  }

  // `e` in topic `index`, where the demo shows rails
  private def topic[E <: ChatEntry](e: E, index: Int): E = {
    if (railed) {
      e.rail @= Some(topicColors(index % topicColors.length))
      e.railLabel @= Some(topicName(index))
    }
    e
  }
  private def now[E <: ChatEntry](e: E): E = topic(e, topicAt)

  // a tool call's aside, as an app keeps it: when it began, to the second, and how long it took or has run so far
  // ("9:42:13 AM · 1.2 s"), with a hint saying so in words
  private def clockAt(time: Long): String = {
    val local = everyui.date.LocalClock.dateTime(time)
    DateText.timeWithSeconds(local.substring(11, 13).toInt, local.substring(14, 16).toInt,
      local.substring(17, 19).toInt)
  }
  private def took(millis: Long): String = {
    val tenths = math.max(0L, millis) / 100L
    if (tenths < 600L) (tenths / 10L).toString + "." + (tenths % 10L).toString + " s" else ChatTime.span(millis)
  }
  private def timed(a: ChatEntry.Activity, millis: Long): ChatEntry.Activity = {
    val began = a.time.getOrElse(Clock.real())
    a.aside @= clockAt(began) + " · " + took(millis)
    a.asideHint @= "Started at " + clockAt(began) + ", took " + took(millis)
    a
  }
  // a running call's: following the clock until it settles, then what it took. An app whose frame loop runs
  // (ScreenManager) binds it to `Clock.now`; this demo has none, so a Ticker of its own moves it on each second
  private lazy val seconds: Ticker = new Ticker()
  private def ticking(a: ChatEntry.Activity): ChatEntry.Activity = {
    val began = a.time.getOrElse(Clock.real())
    a.aside := clockAt(began) + " · " + ChatTime.span(seconds.now() - began)
    a.asideHint := "Started at " + clockAt(began) + ", running for " + ChatTime.span(seconds.now() - began)
    a.status.attach(s => if (s != ActivityStatus.Running) timed(a, Clock.real() - began))
    a
  }

  // entry `i` of the earlier history: a day's talk every few dozen entries, back over some weeks
  private def past(i: Int, start: Long): ChatEntry = topic(pastEntry(i, start), i / 97)

  private def pastEntry(i: Int, start: Long): ChatEntry = {
    val time = start - 3600000L * 3L - (history - i).toLong * 900000L
    val who = i % 4 match {
      case 0 => sam
      case 1 => helper
      case 2 => you
      case _ => scout
    }
    if (i % 97 == 0) ChatEntry.marker("h-" + i.toString, "Topic renamed: Sprint " + (i / 97).toString, Some(time))
    else if (i % 41 == 0) ChatEntry.activity("h-" + i.toString, "Ran the nightly build #" + i.toString,
      if (i % 3 == 0) ActivityStatus.Failed else ActivityStatus.Succeeded,
      Some(ChatEntry.textDetails("build --nightly " + i.toString, "exit " + (if (i % 3 == 0) "1" else "0"))), Some(time))
    else ChatEntry.message("h-" + i.toString, who, who == you,
      "Message " + i.toString + (if (i % 5 == 0) ": a longer one, so that some of the history wraps onto a second line " +
        "and the rows it is drawn in are of different heights, as a real conversation's are." else ""), Some(time))
  }

  private def opening(start: Long): Vector[ChatEntry] = (Vector[ChatEntry](
    ChatEntry.marker("topic", "Topic: Release planning", Some(start - 600000L)),
    ChatEntry.message("o1", sam, self = false, "Morning! Where are we with the release?", Some(start - 540000L)),
    ChatEntry.message("o2", sam, self = false, "I need the notes by noon.", Some(start - 530000L)),
    ChatEntry.message("o3", you, self = true, "Close. Helper, can you check what is left?", Some(start - 300000L)),
    // Helper's reasoning before it answers, done
    ChatEntry.thinking("t0", start - 295000L, "Sam needs the notes by noon. I should read the open issues and the " +
      "last test runs before I say what is left.", Some(6000L)),
    ChatEntry.message("o4", helper, self = false, "On it. I'll look through the open issues and the test runs first, as [the plan](demo-file:plan.md) says.",
      Some(start - 280000L), meta = Some("model small · 212 tokens · 1.4s")),
    timed(ChatEntry.activity("o-msg", "Message to The Oracle", ActivityStatus.Succeeded,
      Some(ChatEntry.textDetails("message_conversation \"The Oracle\"", "delivered")), Some(start - 270000L),
      ActivityLead.Person(oracle), ChatDemo.toOracle), 1200L),
    timed(ChatEntry.activity("o-look", "Looked up “Creating Custom Persona”: nothing found", ActivityStatus.Succeeded,
      time = Some(start - 265000L), lead = ActivityLead.Icon(MaterialIcon.Search)), 380L),
    timed(ChatEntry.activity("o-ls", "Ran a command", ActivityStatus.Succeeded,
      Some(ChatEntry.textDetails("ls -la backend/src", "drwxr-xr-x  main\ndrwxr-xr-x  test")), Some(start - 260000L),
      ActivityLead.Icon(MaterialIcon.Terminal), "`ls -la backend/src`"), 140L),
    // summaries in inline Markdown, as an agent writes them: code, bold and slanted words, and a long command cut
    timed(ChatEntry.activity("o-read", "Read `src/main/scala/everyui/chat/ActivityView.scala`",
      ActivityStatus.Succeeded, time = Some(start - 258000L)), 30L),
    timed(ChatEntry.activity("o-edit", "**Edited** `Transcript.scala`, *one line* changed", ActivityStatus.Succeeded,
      time = Some(start - 256000L)), 60L),
    timed(ChatEntry.activity("o-sed", "Ran `sed -i 's/^import everyui.old.{Thing, Other}/import everyui.{Thing, " +
      "Other}/' shared/src/main/scala/everyui/chat/*.scala` and 2 more", ActivityStatus.Succeeded,
      Some(ChatEntry.textDetails("sed -i …", "")), Some(start - 255000L), ActivityLead.Icon(MaterialIcon.Terminal)), 90L),
    timed(ChatEntry.activity("o-ar", "قرأت `src/A.scala` و**عدّلت** سطرًا واحدًا", ActivityStatus.Succeeded,
      time = Some(start - 254000L)), 40L),
    ticking(ChatEntry.activity("o-watch", "Watching CI run 413", time = Some(start - 250000L))),
    // a card of the app's own, among the rest
    ChatEntry.custom("o-build", () => buildCard(), Some(start - 245000L)),
    ChatEntry.message("o5", layla, self = false, "صباح الخير! هل ملاحظات الإصدار جاهزة؟", Some(start - 240000L)),
    // mentions, drawn as such (`ChatView.mentions`)
    ChatEntry.message("o6", scout, self = false, "@Sam the draft of the notes is in the plan. @Helper, can you check " +
      "its links before noon?", Some(start - 230000L)),
    setAside(ChatEntry.message("q0", scout, self = false, "Should the notes mention the old sync API, or leave it for 2.1?",
      Some(start - 200000L))),
    asks(ChatEntry.message("q1", helper, self = false,
      "Shall I cut the release candidate now, or wait for the reconnect fix?", Some(start - 120000L))),
    highlighted(asks(ChatEntry.message("q2", helper, self = false, ChatDemo.decisions, Some(start - 60000L)))),
    // a reply Helper sent to another session, one come from another, and one of its own after them, which is not
    // folded into either (`ChatEntry.Message.direction`)
    ChatEntry.message("d1", helper, self = false, "Done: the composer's chips are in. Over to you for the release notes.",
      Some(start - 50000L), direction = Some(MessageDirection.To("everyui", elsewhere))),
    ChatEntry.message("d2", helper, self = false, "Does 0.1.28 have the composer's chips yet? We'd like them for search.",
      Some(start - 45000L), direction = Some(MessageDirection.From("NaboTV", nabo))),
    ChatEntry.message("d3", helper, self = false, "I'll answer NaboTV once the build is green.", Some(start - 40000L)),
    // a question answered with a press (`ChatEntry.Message.replies`), and one asking two, each its group of answers
    answerable(asks(ChatEntry.message("r1", helper, self = false,
      "The release candidate is built and every test passes. Shall I publish it?", Some(start - 30000L))),
      List(QuickReply("Yes", () => ()), QuickReply("No", () => ()))),
    answerable(highlightedTwo(asks(ChatEntry.message("r2", helper, self = false, ChatDemo.twoQuestions,
      Some(start - 20000L)))), List(
      QuickReply("Yes", () => (), Some(ChatDemo.firstQuestion)),
      QuickReply("No", () => (), Some(ChatDemo.firstQuestion)),
      QuickReply("Start with group 2", () => (), Some(ChatDemo.firstQuestion)),
      QuickReply("Yes", () => (), Some(ChatDemo.secondQuestion)),
      QuickReply("No, I'll tell them", () => (), Some(ChatDemo.secondQuestion))))) ++
    tables(start)).map(e => topic(e, 21))

  // a question for you, with Ignore under it, which sets it aside
  private def asks(m: ChatEntry.Message): ChatEntry.Message = {
    m.attention @= Some(Attention.asking)
    m.actions @= List(MessageAction(MaterialIcon.VisibilityOff, "Ignore", () => {
      Platform.log("chat ignored " + m.id)
      setAside(m)
    }))
    m
  }
  // the first chip of each group showing, clicked
  private def answer(root: Component): Unit = {
    def chips(c: Component): Vector[QuickReplyChip] = c match {
      case q: QuickReplyChip => Vector(q)
      case _ => c.childComponents.flatMap(chips)
    }
    val all = chips(root)
    def first(c: QuickReplyChip): Boolean =
      all.find(o => o.parent().exists(p => c.parent().exists(_ eq p))).exists(_ eq c)
    all.filter(first).foreach(c =>
      c.event.click @= everyui.event.PointerEvent(everyui.event.PointerKind.Click, 0.0, 0.0))
  }
  // answers under a question, each logged as it is pressed (`chat reply <id> <label>`), cleared with Ignore
  private def answerable(m: ChatEntry.Message, replies: List[QuickReply]): ChatEntry.Message = {
    m.replies @= replies.map(r => r.copy(action = () => Platform.log("chat reply " + m.id + " " + r.label)))
    m.actions @= List(MessageAction(MaterialIcon.VisibilityOff, "Ignore", () => {
      Platform.log("chat ignored " + m.id)
      m.replies @= Nil
      setAside(m)
    }))
    m
  }
  private def highlightedTwo(m: ChatEntry.Message): ChatEntry.Message = {
    m.highlights @= Vector(ChatDemo.firstQuestion, ChatDemo.secondQuestion)
      .map(MessageHighlight(_, label = ChatWords.questionForYou))
    m
  }
  val firstQuestion: String = "Shall I start with group 1?"
  val secondQuestion: String = "Should I email the team about the schema change first?"
  /** A reply asking two questions, answered by a group of chips each. */
  val twoQuestions: String = "I grouped the 14 failures into three groups.\n\n**Group 1** is the stale cache in the " +
    "session store. " + firstQuestion + " The rest can wait until it passes.\n\n**Group 2** needs a schema change. " +
    secondQuestion + "\n\n**Group 3** fails on CI only, and only on the slow runners."

  // a long reply with its three questions highlighted where they are: in a paragraph, a list item and a table cell's
  // bold words; the code block holding the first's words is passed over
  private def highlighted(m: ChatEntry.Message): ChatEntry.Message = {
    m.highlights @= Vector("Shall I start with group 1?", "Do you want the old flag kept for one more release?",
      "**Should the changelog list internal fixes?**").map(MessageHighlight(_, label = ChatWords.questionForYou))
    m
  }
  /** A long reply with three questions in it, none of them at its end. */
  val decisions: String =
    "I went through the open issues and grouped them for the release. A note to myself first:\n\n" +
      "```scala\n// Shall I start with group 1? Ask before opening anything.\nval groups = List(sync, settings)\n```\n\n" +
      "Group 1 is the sync fixes, group 2 the new settings page. Shall I start with group 1? It is the smaller one " +
      "and unblocks the beta testers.\n\nThe reconnect fix touches three places:\n\n" +
      "- `Socket.scala` backs off on reconnect\n- `Main.scala` drops the old flag\n" +
      "- Do you want the old flag kept for one more release?\n\n" +
      "| Item | Owner | Status |\n| --- | --- | --- |\n| Release notes | Sam | Drafted |\n" +
      "| Changelog | Helper | **Should the changelog list internal fixes?** |\n\n" +
      "Once you answer, I will open the pull requests."

  private def setAside(m: ChatEntry.Message): ChatEntry.Message = {
    m.attention @= Some(Attention.SetAside)
    m.actions @= Nil
    m
  }

  // the conversation, played on timers
  private def play(entries: Var[Vector[ChatEntry]], working: Var[Vector[Working]], connection: Var[ConnectionState],
                   chat: ChatView): Unit = {
    val think = now(ChatEntry.thinking("t1", Clock.real()))
    Platform.after(1.0, () => {
      working @= working() :+ Working("w-helper", helper, "thinking", Clock.real(), Some(() => working @= working().filterNot(_.id == "w-helper")))
      add(entries, think)
      stream(think.text, "The release has two blockers in the tracker. I should check the test runs before I say it is " +
        "ready, then summarise what changed since the last one.", 0, 12, () => ())
    })
    Platform.after(5.0, () => {
      think.done @= Some(Clock.real() - think.started)
      val search = now(ticking(ChatEntry.activity("a1", "Searched the repository for open TODOs",
        details = Some(ChatEntry.textDetails("grep -rn TODO src/", "src/app/Main.scala:12: // TODO: remove the flag\n" +
          "src/net/Socket.scala:88: // TODO: back off on reconnect")), time = Some(Clock.real()))))
      add(entries, search)
      Platform.after(2.0, () => search.status @= ActivityStatus.Succeeded)
    })
    // a message to The Oracle that goes, its words arriving after it started, and fails
    Platform.after(2.0, () => {
      val ask = now(ticking(ChatEntry.activity("a0", "Message to The Oracle", lead = ActivityLead.Person(oracle),
        time = Some(Clock.real()))))
      add(entries, ask)
      Platform.after(1.0, () => ask.body @= "Are you there? The Persona needs a `name` before it can be saved.")
      Platform.after(6.0, () => ask.status @= ActivityStatus.Failed)
    })
    Platform.after(7.5, () => {
      val tests = now(ticking(ChatEntry.activity("a2", "Ran the test suite",
        details = Some(ChatEntry.textDetails("sbt test",
        "[error] SocketSpec: reconnects after a drop *** FAILED ***\n[info] 412 passed, 1 failed")),
        time = Some(Clock.real()))))
      add(entries, tests)
      Platform.after(2.0, () => tests.status @= ActivityStatus.Failed)
    })
    Platform.after(10.0, () => {
      working @= working().map(w => if (w.id == "w-helper") w.copy(what = "writing the summary") else w)
      reply(entries, working, helper, "Here is where things stand:\n\n" +
        "1. Two `TODO`s remain, both small.\n2. The test suite has **one failure**, in `SocketSpec` (reconnecting after " +
        "a drop).\n3. Everything else since 1.4 is merged.\n\n| Area | Status |\n|---|---|\n| Tests | 412 passed, 1 failed |\n" +
        "| TODOs | 2 open |\n\nThe check that fails:\n\n```scala\nsocket.drop()\nassert(socket.reconnected, \"the socket comes back within the first three tries of its back-off policy after a drop\")\n```\n\n" +
        "I'd fix the reconnect test before we cut the release; the TODOs can wait. The log is in " +
        "[run 412](https://ci.example.com/runs/412).", "w-helper")
    })
    Platform.after(13.0, () => {
      working @= working() :+ Working("w-scout", scout, "reading 14 files", Clock.real(), Some(() => working @= working().filterNot(_.id == "w-scout")))
      working @= working() :+ Working("w-sam", sam, "reviewing", Clock.real())
      working @= working() :+ Working("w-notes", helper, if (inline) notesBrief else "drafting the release notes",
        Clock.real(), Some(() => working @= working().filterNot(_.id == "w-notes")))
    })
    Platform.after(21.0, () => working @= working().filterNot(_.id == "w-notes"))
    Platform.after(16.0, () => {
      add(entries, now(ChatEntry.custom("approve-1", () => approval(chat), Some(Clock.real()))))
      working @= working().filterNot(_.id == "w-scout")
    })
    Platform.after(18.0, () => {
      add(entries, now(ChatEntry.message("s1", sam, self = false, "Nice. Let's aim for Thursday then.",
        Some(Clock.real()))))
      // a new topic, from its marker on
      topicAt = 22
      add(entries, now(ChatEntry.marker("rename", "Topic renamed: Release 2.0 plan", Some(Clock.real()))))
      working @= working().filterNot(_.id == "w-sam")
    })
    Platform.after(19.0, () => {
      add(entries, now(ChatEntry.message("l1", layla, self = false,
        "ممتاز. سأراجع SocketSpec بعد الظهر وأرسل لكم النتيجة.", Some(Clock.real()))))
      add(entries, now(ChatEntry.message("l2", layla, self = false, "الخميس مناسب لي.", Some(Clock.real()))))
      add(entries, now(ChatEntry.message("l3", layla, self = false, "قبل الإصدار:\n\n- إصلاح `SocketSpec`\n- مراجعة " +
        "**ملاحظات** الإصدار", Some(Clock.real()))))
    })
    Platform.after(20.0, () => add(entries, now(ChatEntry.message("you-log", you, self = true,
      "The failing run's log: " +
      "https://ci.example.com/builds/2026-09-29/release-2.0/artifacts/logs/socket-spec-reconnect-after-drop-full-output.log " +
      "and the fix goes in src/main/scala/everyui/network/transport/reconnect/SocketReconnectPolicyWithExponentialBackoff.scala " +
      "(a00a382f6b789870a62db369bf580a006d7f1c2e).", Some(Clock.real())))))
    if (Platform.launchArg("offline") == "1") connection @= ConnectionState.Offline(Some("the server is not answering"),
      Some(() => connection @= ConnectionState.Connecting))
  }

  /** `who` answers with `text`, streamed in a few words at a time; `job` is their work to clear once it is whole. */
  private def reply(entries: Var[Vector[ChatEntry]], working: Var[Vector[Working]], who: Participant, text: String,
                    job: String = ""): Unit = {
    val m = ChatEntry.message(who.id + "-" + Clock.real().toString, who, self = false, time = Some(Clock.real()),
      streaming = true)
    add(entries, m)
    stream(m.text, text, 0, 6, () => {
      m.streaming @= false
      m.meta @= Some("model large · " + (text.length / 4).toString + " tokens")
      // its thread known once it is whole
      now(m)
      if (job.nonEmpty) working @= working().filterNot(_.id == job)
    })
  }

  // `text` into `into`, `step` letters every 50 ms from `at`, then `done`
  private def stream(into: Var[String], text: String, at: Int, step: Int, done: () => Unit): Unit =
    if (at >= text.length) done()
    else Platform.after(0.05, () => {
      val to = math.min(text.length, at + step)
      into @= text.substring(0, to)
      stream(into, text, to, step, done)
    })

  // an agent's request, answered in place: it keeps what was chosen while it is scrolled away
  private def approval(chat: ChatView): Component = {
    val decided: Var[Option[String]] = Var(None)
    val title = new TextView {
      content @= "Scout wants to run a command"
      font.size @= 13.5
      font.weight @= FontWeight.SemiBold
      color := Theme.text()
    }
    val command = new TextView {
      content @= "git tag v2.0.0-rc1 && git push --tags"
      direction @= TextDirection.Auto
      font.size @= 12.5
      whiteSpace @= WhiteSpace.PreWrap
      color := Theme.muted()
    }
    val approve = Button.bound(decided().getOrElse("Approve"), () => if (decided().isEmpty) decided @= Some("Approved"),
      ButtonStyle.Filled)
    approve.enabled := decided().isEmpty
    val decline = new Button("Decline", () => decided @= Some("Declined"))
    decline.visible := decided().isEmpty
    val column = Column(8.0)(title, command, Row(8.0, middle = true)(approve, decline))
    val card = new Container {
      size.width := math.min(360.0, chat.transcript.widest())
      size.height := column.size.height() + 24.0
      radius @= 12.0
      borderWidth @= 1.0
      borderColor := Theme.accent()
      backgroundColor := Theme.raised()
      children += column
    }
    command.size.width := card.size.width() - 24.0
    column.position.left @= 12.0
    column.position.top @= 12.0
    card
  }
}
