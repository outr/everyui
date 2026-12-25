package everyui.app

import everyui.app.screen.ScreenManager
import everyui.async.Task
import everyui.background.{BackgroundApp, RestartReason, Work, WorkResult}
import everyui.Color
import everyui.font.MaterialIcon
import everyui.location.{GeofenceEvent, Geofences, Location, LocationAnswer, Position, VisitEvent}
import everyui.push.{DataPushNotice, NoticeAction, NoticeChannel, NoticeTap, Ongoing, OngoingNotice, Push, PushAction,
  PushButton, PushConversation, PushMessage, ReplyOutcome}
import everyui.render.Platform
import everyui.update.UpdateEvent

/** What the example runs with the app closed (build.sbt names this object, `everyuiBackground`; `demo=background`
  * drives it): each run of scheduled work noted with its time, whether the app was open, and how many runs there have
  * been; an ongoing notice ("status", its small icon sync or pause) whose Pause and Resume run here and whose Open
  * opens `/background/opened`, shown again when it is swiped away and after a restart; each restart noted with its
  * reason; a push notification's button that runs in the background noted with its push; a reply typed into a mail
  * push noted with its words, the push then shown with the reply, taken away or shown as sent as its data's "after"
  * says; a data push noted with its keys, synced at once, past its ten seconds ("slow"), or handed to expedited work ("long", "example.sync"), and one
  * delivered by work ("example.datapush") in a process started for it; a sealed data push shown in its own words
  * (onPushNotice: Ann's message, with Reply and Mark read), or as its stand-in where it cannot be opened in time; the visits to places, and where the device
  * is read from work ("example.where"), with the app closed ("example.bg.places"). What it notes is in the settings
  * ("example.bg.*"), which the demo reads, and in the log ("[ui] example background: ..."). */
object ExampleBackground extends BackgroundApp {
  val channel: NoticeChannel = NoticeChannel("example.status", "Status", "What the example does in the background")
  val workKeys: Vector[String] = Vector("example.once", "example.now", "example.every")

  override def prepare(): Unit = note("prepared")

  override def onWork(key: String, data: Map[String, String]): Task[WorkResult] = key match {
    // a data push delivered from a process WorkManager started, the app killed (as Firebase starts one)
    case "example.datapush" => Task {
      note("work example.datapush: delivering " + said(data) + " with the app " + open())
      Push.deliver(data)
      WorkResult.Done
    }
    // the long sync a data push handed over: twenty seconds, which a message's ten could not hold
    case "example.sync" =>
      Task(note("work example.sync started (" + said(data) + ")")).flatMap(_ => later(20.0)).map { _ =>
        note("work example.sync done after 20 s")
        Platform.saveSetting("example.bg.data", "long sync done at " + now())
        WorkResult.Done
      }
    // where the device is, read with the app closed: the last position kept and a fresh one
    case "example.where" =>
      Location.lastKnown().flatMap { last =>
        Location.current(precise = true, timeout = 30.0).map { fresh =>
          place("from work with the app " + open() + ": last known " + last.map(at).getOrElse("none") + ", now " +
            (fresh match {
              case LocationAnswer.Located(p) => at(p)
              case other => other.toString
            }))
          WorkResult.Done
        }
      }
    case _ => ran(key, data)
  }

  override def onVisit(event: VisitEvent): Task[Unit] = Task {
    val v = event.visit
    place((event match {
      case VisitEvent.Arrived(_) => "arrived"
      case VisitEvent.Departed(_) => "departed"
    }) + " " + v.latitude.toString + "," + v.longitude.toString + " (arrived " + Platform.localDateTime(v.arrived) +
      v.departed.map(d => ", last there " + Platform.localDateTime(d)).getOrElse("") + ") with the app " + open())
  }

  override def onGeofence(event: GeofenceEvent): Task[Unit] = Task {
    val left = "example.bg.left." + event.place.id
    event match {
      case GeofenceEvent.PlaceEntered(fence, p) =>
        place("came to " + fence.id + " at " + at(p) + " with the app " + open())
        // back again: told once
        if (Platform.setting(left).nonEmpty) {
          Platform.saveSetting(left, "")
          Geofences.remove(fence.id)
        }
      case GeofenceEvent.PlaceLeft(fence, p) =>
        Platform.saveSetting(left, "1")
        place("left " + fence.id + " at " + at(p) + " with the app " + open())
    }
  }

  /** A line about places noted, the last five kept for the demo. */
  def place(words: String): Unit = {
    note("places: " + words)
    val kept = Platform.setting("example.bg.places").split('\n').toList.filter(_.nonEmpty)
    Platform.saveSetting("example.bg.places", (kept :+ (now() + " " + words)).takeRight(5).mkString("\n"))
  }

  private def at(p: Position): String = p.latitude.toString + "," + p.longitude.toString + " \u00b1" +
    p.accuracy.toInt.toString + " m at " + Platform.localDateTime(p.time)

  private def ran(key: String, data: Map[String, String]): Task[WorkResult] = Task {
    val runs = Platform.setting("example.bg.runs." + key).toIntOption.getOrElse(0) + 1
    Platform.saveSetting("example.bg.runs." + key, runs.toString)
    Platform.saveSetting("example.bg.work." + key, "run " + runs.toString + " at " + now() + " with the app " +
      (if (ScreenManager.running.nonEmpty) "open" else "closed") +
      (if (data.isEmpty) "" else ", " + data.toList.sorted.map((k, v) => k + "=" + v).mkString(" ")))
    note("work " + key + " ran (" + runs.toString + "), app " + (if (ScreenManager.running.nonEmpty) "open"
      else "closed"))
    WorkResult.Done
  }

  override def onNoticeAction(notice: String, action: String, args: Map[String, String]): Task[Unit] = Task {
    note("notice " + notice + " action " + action + " with the app " +
      (if (ScreenManager.running.nonEmpty) "open" else "closed"))
    Platform.saveSetting("example.bg.action", action + " at " + now())
  }.flatMap { _ =>
    if (notice == OpenNotice.tag) OpenNotice.pressed(action, args)
    else Task {
      if (action == "pause") show(paused = true)
      else if (action == "resume") show(paused = false)
    }
  }

  /** Words typed into the notice opened in place (OpenNotice), which decide what becomes of them. */
  override def onNoticeReply(notice: String, action: String, args: Map[String, String], text: String): Task[Unit] = {
    note("notice " + notice + " reply " + action + " \"" + text + "\" with the app " + open())
    text.trim.toLowerCase match {
      case "nothing" => Task.unit
      case "fail" => Task(throw new IllegalStateException("a reply that fails, as asked"))
      case "slow" => later(12.0).map(_ => note("notice " + notice + " reply answered after 12 s"))
      case _ => Task(OpenNotice.replied(args, text))
    }
  }

  override def onNoticeDismissed(notice: String): Task[Unit] = Task {
    // a plain notice's too (NoticesDemo's gathered one), which stays away
    if (notice != "status") note("notice " + notice + " dismissed")
    else {
      note("notice " + notice + " dismissed: shown again")
      val state = Platform.setting("example.bg.ongoing")
      if (state.nonEmpty) show(paused = state == "paused")
    }
  }

  override def onNoticeFolded(notice: String, set: String): Task[Unit] = Task(note("notice " + notice + " of " + set +
    " folded"))

  override def onPushAction(action: PushAction): Task[Unit] = Task {
    note("push action " + action.id + " on " + action.message.title + " (" +
      action.message.data.toList.sorted.map((k, v) => k + "=" + v).mkString(" ") + ") with the app closed")
    Platform.saveSetting("example.bg.push", action.id + " on \"" + action.message.title + "\" at " + now() +
      " with the app closed")
  }

  override def onPushReply(action: PushAction): Task[ReplyOutcome] = Task {
    val open = if (ScreenManager.running.nonEmpty) "open" else "closed"
    note("push reply " + action.id + " \"" + action.text.getOrElse("") + "\" on " + action.message.title + " (" +
      action.message.body + ") with the app " + open)
    Platform.saveSetting("example.bg.push", "replied \"" + action.text.getOrElse("") + "\" to \"" + action.message.body +
      "\" at " + now() + " with the app " + open)
    action.message.data.getOrElse("after", "") match {
      case "close" => ReplyOutcome.ReplyClosed
      case "update" => ReplyOutcome.ReplyUpdated(action.message.copy(body = "Sent: " + action.text.getOrElse(""),
        actions = Vector.empty))
      case "fail" => ReplyOutcome.ReplyFailed()
      case _ => ReplyOutcome.ReplyShown
    }
  }

  /** A data push with the app not in front: "sync" says what to sync. "mail" syncs at once; "slow" takes fifteen
    * seconds, past the ten a message has; "long" hands its twenty seconds to expedited work and answers. */
  override def onPush(data: Map[String, String]): Task[Unit] = {
    note("push data " + said(data) + " with the app " + open())
    Platform.saveSetting("example.bg.data", "onPush " + said(data) + " at " + now() + " with the app " + open())
    data.getOrElse("sync", "") match {
      case "slow" => later(15.0).map(_ => note("push data slow sync done after 15 s"))
      case "long" => Task {
        val scheduled = Work.once("example.sync", expedited = true, data = data)
        note("push data long sync handed to expedited work: " + scheduled.toString)
      }
      case _ => Task(note("push data synced"))
    }
  }

  /** A sealed data push ("sealed": which message, whose words only the device has, as a decrypted one's): shown
    * in its own words as Ann's message in the conversation "example:sealed", with Reply and Mark read; its "decrypt"
    * says "fail" (the stand-in asked for at once) or "slow" (no answer in its ten seconds, so the push's stand-in). Any
    * other data push goes to `onPush`. */
  // the words of each sealed message, as decrypting it on the device would give them
  private val sealedWords: Map[String, String] =
    Map("m1" -> "Lunch on Friday?", "m2" -> "12:30 at the usual place", "m3" -> "Ann mentioned you: are you in?")

  override def onPushNotice(data: Map[String, String]): Task[DataPushNotice] = data.get("sealed") match {
    case None => super.onPushNotice(data)
    case Some(message) =>
      note("push data sealed (" + data.getOrElse("decrypt", "open") + ") with the app " + open())
      Platform.saveSetting("example.bg.data", "sealed push " + data.getOrElse("decrypt", "open") + " at " + now())
      data.getOrElse("decrypt", "") match {
        case "fail" => Task.pure(DataPushNotice.StandInNotice)
        case "slow" => later(12.0).map(_ => DataPushNotice.NoNotice)
        case _ =>
          val words = sealedWords.getOrElse(message, "(a message this device cannot open)")
          Task.pure(DataPushNotice.NoticeOf(PushMessage("Ann", words, Some("/background"),
            actions = Vector(PushButton("reply", "Reply", input = true, hint = "Reply to Ann"),
              PushButton("read", "Mark read", background = true)),
            data = Map("conversationId" -> "sealed-1", "after" -> data.getOrElse("after", "")),
            noticeIcon = Some("lock"), noticeColor = Some(Color.fromHex("#5E35B1")),
            conversation = Some(PushConversation("example:sealed", "Ann", senderName = "Ann")))))
      }
  }

  /** The example's update of itself (SelfUpdateDemo). */
  override def onUpdate(event: UpdateEvent): Task[Unit] = Task {
    note("update " + event.toString + " with the app " + open())
    SelfUpdateDemo.heard(event)
  }

  /** `demo=background`'s status notice running is something under way: the update waits for it. */
  override def busyForUpdate(): Boolean = Platform.setting("example.bg.ongoing") == "running"

  override def onRestart(reason: RestartReason): Task[Unit] = Task {
    note("restart " + reason.toString)
    Platform.saveSetting("example.bg.restart", reason.toString + " at " + now())
    val state = Platform.setting("example.bg.ongoing")
    if (state.nonEmpty) show(paused = state == "paused")
  }

  /** The status notice, running or paused, shown or brought up to date; whether it shows. */
  def show(paused: Boolean): Boolean = {
    Platform.saveSetting("example.bg.ongoing", if (paused) "paused" else "running")
    val toggle = if (paused) NoticeAction("Resume", NoticeTap.RunAction("resume"))
      else NoticeAction("Pause", NoticeTap.RunAction("pause"))
    Ongoing.show(OngoingNotice("status", if (paused) "Paused" else "Running",
      (if (paused) "Paused at " else "Running since ") + now(), channel,
      Vector(toggle, NoticeAction("Open", NoticeTap.OpenApp("/background/opened"))),
      tap = Some(NoticeTap.OpenApp("/background")),
      noticeIcon = Some(if (paused) MaterialIcon.Pause else MaterialIcon.Sync),
      noticeColor = Some(Color.fromHex(if (paused) "#F57C00" else "#1E88E5"))))
  }

  /** The status notice taken away, and not shown again after a restart. */
  def clear(): Unit = {
    Platform.saveSetting("example.bg.ongoing", "")
    Ongoing.clear("status")
  }

  private def open(): String = if (ScreenManager.running.nonEmpty) "open" else "closed"

  private def said(data: Map[String, String]): String = data.toList.sorted.map((k, v) => k + "=" + v).mkString(" ")

  private def later(seconds: Double): Task[Unit] = Task.async[Unit](done => Platform.after(seconds, () => done(())))

  private def now(): String = Platform.localDateTime(System.currentTimeMillis())

  private def note(words: String): Unit = Platform.log("example background: " + words)
}
