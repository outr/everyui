package everyui.app

import everyui.{PlatformKind, SettingsPage, SystemSettings}
import everyui.app.screen.{ScreenManager, UIScreen}
import everyui.async.Task
import everyui.background.{Work, WorkConstraints, WorkNetwork}
import everyui.clipboard.Clipboard
import everyui.component.{Button, ButtonStyle, Column, Component, Container, ScrollContainer, TextView}
import everyui.layout.FlowLayout
import everyui.location.{Geofence, Geofences, Location, VisitNotice, VisitOptions, Visits}
import everyui.net.*
import everyui.push.{NoticeImportance, Ongoing, Push, PushButton, PushChannel}
import everyui.render.Platform
import everyui.theme.Theme
import everyui.ui
import reactify.*

/** The background demo's screen (BackgroundDemo), at `/background`: work scheduled once in five seconds with a
  * network, once at once (expedited) and every 15 minutes, and cancelled; the status notice shown and cleared (its
  * Pause, Resume and Open run in ExampleBackground); each settings page opened, and whether unused-app restrictions
  * are on; a reminder and an approval pushed in three seconds (Push.deliver), whose Done, Approve and Deny run in
  * ExampleBackground with the app closed (Approve once the device is unlocked) and are heard by Push.acted with it
  * running; an agent's answer in Markdown, styled; kinds of push told apart by their icon, colour and picture
  * (noticeIcon, noticeColor, noticePicture), alone and stacked by kind; three conversations (noticeConversation),
  * one a group, with a mail among them, and closed by tag and by id; and mail for three accounts (Push.deliver),
  * each message stacked under its account's summary on its account's channel, with a Reply typed into it; three
  * channels declared up front (Push.channels) at low, default and high importance, three more made by pushes asking
  * each (channelImportance), and the loud one's settings opened (Push.openChannelSettings); a one-time code pushed in
  * three seconds, whose Copy puts it on the clipboard with the app closed, and the clipboard read; data pushes
  * (Push.deliver), heard by Push.data in front and by ExampleBackground.onPush otherwise, one slow, one handing a
  * long sync to expedited work, and one delivered from work with the app killed; sealed pushes shown in the app's own
  * words (ExampleBackground.onPushNotice) with Reply and Mark read, one whose reply is not sent, and two shown as their
  * stand-in; places, off until turned on (the
  * location with the app closed asked for, then `Visits` started, finer or with the motion sensors) and a place watched
  * (`Geofences`), and where the device is read from work. Under each, what
  * ExampleBackground has noted, read again every two seconds and as the app comes back. */
class BackgroundScreen extends UIScreen {
  override def manager: ScreenManager = BackgroundDemo
  override def title: String = "In the background"
  override def path: URLPath = path"/background"

  private val width = math.min(720.0, ui.size.width() - 32.0)
  private val worked: Var[String] = Var("")
  private val noticed: Var[String] = Var("")
  private val settled: Var[String] = Var("")
  private val restarted: Var[String] = Var("")
  private val pushed: Var[String] = Var("")
  private val channeled: Var[String] = Var("")
  private val synced: Var[String] = Var("")
  private val placed: Var[String] = Var("")
  private val coded: Var[String] = Var("Copy puts the code on the clipboard with the app closed")
  private var heard = ""
  private var answered = ""

  private val once = new Button("Once in 5 s, with a network", () => {
    Work.once("example.once", WorkConstraints(network = WorkNetwork.Connected), delay = 5.0,
      data = Map("asked" -> now()))
    read()
  }, ButtonStyle.Filled)

  override def defaultFocus(): Component = once

  override def createUI(): Task[Unit] = Task {
    val column = Column(20.0, padding = 16.0)(
      TextView("In the background", 22.0),
      TextView((if (Work.inBackground) "Work runs with the app closed here"
        else "Work runs while the app is open here") + " · " + Platform.kind.toString, 12.0, Theme.muted()),
      section("Scheduled work", worked)(
        once,
        new Button("Now, expedited", () => {
          Work.once("example.now", expedited = true, data = Map("asked" -> now()))
          read()
        }),
        new Button("Every 15 minutes", () => {
          Work.every("example.every", 15, data = Map("asked" -> now()))
          read()
        }),
        new Button("Cancel all", () => {
          ExampleBackground.workKeys.foreach(Work.cancel)
          read()
        })),
      section("The status notice", noticed)(
        new Button("Allow notices", () => Platform.askNotificationPermission()),
        new Button("Show it", () => {
          ExampleBackground.show(paused = false)
          read()
        }, ButtonStyle.Filled),
        new Button("Clear it", () => {
          ExampleBackground.clear()
          read()
        })),
      section("Settings", settled)(
        page("The app", SettingsPage.App),
        page("Notifications", SettingsPage.AppNotifications),
        page("Location", SettingsPage.AppLocation),
        page("Unused app restrictions", SettingsPage.UnusedAppRestrictions),
        page("Device location", SettingsPage.DeviceLocation),
        page("Default apps", SettingsPage.DefaultApps)),
      section("Push notifications with buttons, in 3 s", pushed)(
        new Button("A reminder", () => push(reminder)),
        new Button("An approval", () => push(approval)),
        new Button("Mail for three accounts", () => mail()),
        new Button("An answer in Markdown", () => push(answer)),
        new Button("Kinds at a glance", () => kinds()),
        new Button("Kinds, stacked", () => stacked()),
        new Button("Conversations", () => conversations()),
        new Button("Close the conversations", () => {
          List("example:team", "example:cy", "example:dee").foreach(Push.close)
          pushed @= "Team chat closed by its tag, Cy and Dee by their ids"
        })),
      section("A one-time code, in 3 s", coded)(
        new Button("A code arrived", () => push(code(dismisses = false))),
        new Button("Copy closes it", () => push(code(dismisses = true))),
        new Button("Read the clipboard", () => Clipboard.read().map { text =>
          coded @= "The clipboard holds " + text.map("\"" + _ + "\"").getOrElse("nothing readable")
        }.start())),
      section("Data pushes (sync now), in 3 s", synced)(
        new Button("Sync mail", () => push(Map("sync" -> "mail"))),
        new Button("A slow sync, 15 s", () => push(Map("sync" -> "slow"))),
        new Button("A long sync, handed to work", () => push(Map("sync" -> "long"))),
        new Button("With text, dataOnly", () => push(Map("title" -> "Synced", "body" -> "Never shown",
          "dataOnly" -> "true", "sync" -> "mail"))),
        new Button("From work in 10 s", () => {
          Work.once("example.datapush", delay = 10.0, data = Map("sync" -> "mail", "from" -> "work"))
          synced @= "Delivered from work in 10 s: kill the app (am kill) meanwhile"
        })),
      section("Sealed pushes, shown in the app's words, in 3 s", synced)(
        new Button("A sealed message", () => push(sealedPush("m1", ""))),
        new Button("Another, its reply not sent", () => push(sealedPush("m2", "") + ("after" -> "fail"))),
        new Button("One it cannot open", () => push(sealedPush("m3", "fail"))),
        new Button("One too slow to open", () => push(sealedPush("m3", "slow")))),
      section("Channels and their importance", channeled)(
        new Button("Declare quiet, normal and loud", () => declare()),
        new Button("Low, default and high pushes", () => importances()),
        new Button("Loud's settings", () => Push.openChannelSettings("example.loud").map { opened =>
          channeled @= "Loud's settings " + (if (opened) "opened, and back" else "not opened")
        }.start())),
      section("Places, with the app closed (off until turned on)", placed)(
        new Button("Turn on", () => visits(VisitOptions(minMinutes = 5, radius = 100.0))),
        new Button("Turn on, finer on the way", () => visits(VisitOptions(minMinutes = 5, radius = 100.0, fine = true))),
        new Button("Turn on, with the motion sensors", () => visits(VisitOptions(minMinutes = 5, radius = 100.0,
          notice = Some(VisitNotice("Noting places", "Listening for the phone stopping and moving off",
            path = "/background"))))),
        new Button("Turn off", () => {
          Visits.stop()
          ExampleBackground.place("turned off")
          read()
        }),
        new Button("Tell me as I come back here", () => here()),
        new Button("Where, from work in 10 s", () => {
          Work.once("example.where", delay = 10.0)
          placed @= "Asked from work in 10 s: close the app meanwhile"
        })),
      section("Restarts", restarted)())
    val scroll = new ScrollContainer {
      size.width := ui.size.width()
      size.height := ui.size.height()
    }
    scroll.content.children += column
    container.children += scroll
    Platform.onResume(() => read())
    Push.data.attach { d =>
      heard = "Push.data " + d.toList.sorted.map((k, v) => k + "=" + v).mkString(" ") + " at " + now()
      Platform.log("example background: " + heard + " with the app open")
      read()
    }
    tick()
  }

  override protected def activate(): Task[Unit] = super.activate().map { _ =>
    Platform.log("example background: at " + Platform.path())
    read()
  }

  /** Visits started as `options` say, once the location with the app closed is allowed. */
  private def visits(options: VisitOptions): Unit = Location.permitBackground().map { allowed =>
    val on = allowed && Visits.start(options)
    ExampleBackground.place("turned on: " +
      (if (on) "visits started" else "not allowed (" + allowed.toString + ")"))
    read()
  }.start()

  /** The place the device was last at watched, until it has been left and come back to (ExampleBackground.onGeofence). */
  private def here(): Unit = Location.permitBackground().flatMap(_ => Location.lastKnown()).map { last =>
    val on = last.exists(p => Geofences.add(Geofence("here", p.latitude, p.longitude, 200.0)))
    ExampleBackground.place(if (on) "watching here, 200 m around" else "not watching here")
    read()
  }.start()

  private def tick(): Unit = Platform.after(2.0, () => {
    read()
    tick()
  })

  private def page(label: String, page: SettingsPage): Button = new Button(label, () =>
    SystemSettings.open(page).map { opened =>
      answered = page.toString + (if (opened) " opened, and back" else " not opened")
      Platform.log("example background: settings " + answered)
      read()
    }.start())

  /** What ExampleBackground has noted, and what is scheduled, said again. */
  private def read(): Unit = {
    worked @= ExampleBackground.workKeys.map { k =>
      val ran = Platform.setting("example.bg.work." + k)
      k + ": " + (if (Work.pending(k)) "scheduled" else "not scheduled") + (if (ran.isEmpty) "" else "; " + ran)
    }.mkString("\n")
    val state = Platform.setting("example.bg.ongoing")
    val action = Platform.setting("example.bg.action")
    noticed @= (if (Ongoing.supported) "" else "No ongoing notices here. ") +
      (if (state.isEmpty) "Not shown" else "Shown, " + state) + (if (action.isEmpty) "" else "; last action " + action)
    SystemSettings.unusedAppRestrictions.map { on =>
      settled @= "Unused app restrictions " + (if (on) "on" else "off") +
        (if (answered.isEmpty) "" else "; " + answered)
    }.start()
    Location.backgroundPermission.map { p =>
      placed @= "Visits " + (if (Visits.running) "on" else "off") + ", the location with the app closed " +
        p.toString + "\nOn a visit: " +
        Visits.current.map(v => "since " + Platform.localDateTime(v.arrived)).getOrElse("no") +
        "; last position " + Visits.lastHeard.map(t => Platform.localDateTime(t)).getOrElse("none") +
        "; at " + Geofences.inside.map(_.id).mkString(", ") + "\n" + Platform.setting("example.bg.places")
    }.start()
    val restart = Platform.setting("example.bg.restart")
    restarted @= (if (restart.isEmpty) "None heard yet" else "Last: " + restart)
    val chosen = Platform.setting("example.bg.push")
    pushed @= (if (Platform.kind == PlatformKind.Android) "" else "Delivered only on Android. ") +
      (if (chosen.isEmpty) "No button chosen yet" else "Last: " + chosen)
    val data = Platform.setting("example.bg.data")
    val said = List(heard, data).filter(_.nonEmpty).mkString("\n")
    synced @= (if (Platform.kind == PlatformKind.Android) "" else "Delivered only on Android. ") +
      (if (said.isEmpty) "None heard yet" else said)
  }

  /** A task's reminder: Done ticks it off with the app closed, Open opens it. */
  private def reminder: Map[String, String] = Map("title" -> "Take pills", "body" -> "8:00", "path" -> "/background",
    "tag" -> "reminder-1", "task" -> "pills", "actions" -> PushButton.json(Vector(
      PushButton("done", "Done", background = true), PushButton("open", "Open", path = Some("/background/opened")))))

  /** An agent's request: Approve and Deny with the app closed, Approve only once the device is unlocked (before
    * Android 12 it opens the app instead), Look opens it. */
  private def approval: Map[String, String] = Map("title" -> "Approve the deploy?", "body" -> "An agent asks to deploy",
    "path" -> "/background", "tag" -> "approval-7", "request" -> "7", "actions" -> PushButton.json(Vector(
      PushButton("approve", "Approve", background = true, requiresUnlock = true),
      PushButton("deny", "Deny", background = true),
      PushButton("look", "Look", path = Some("/background/opened")))))

  /** An agent's answer written in Markdown ("format": "markdown"): styled on Android, its title plain words. */
  private def answer: Map[String, String] = Map("title" -> "**Agent** finished `deploy`", "path" -> "/background",
    "tag" -> "answer-3", "format" -> "markdown", "body" -> ("I ran **3 checks** on *staging*:\n\n1. `compile` passed\n" +
      "2. `test` had ~~2~~ ***0 failures***\n3. lint: see [the report](https://ci.example.com/r/9)\n\n- [x] migrations\n" +
      "- [ ] smoke test\n\n> Next: watch `api-7`."))

  /** New mail holding a one-time code, as Voidcraft finds one: Copy 430151 puts it on the clipboard with the app
    * closed, the notification staying unless `dismisses`; Open opens the app. */
  private def code(dismisses: Boolean): Map[String, String] = Map("title" -> "Sign-in code",
    "body" -> "Your code is 430151", "path" -> "/background", "tag" -> "code-1", "actions" -> PushButton.json(Vector(
      PushButton("copy", "Copy 430151", copyText = Some("430151"), copyDismisses = dismisses),
      PushButton("open", "Open", path = Some("/background/opened")))))

  /** Mail for three accounts as a mail server pushes it, from three seconds on, half a second apart: each message on
    * its account's channel (under "Mail" in the settings) and in its account's group, with Reply (typed into it, its
    * "after" saying what ExampleBackground makes of the notification then) and Archive, followed by the group's summary
    * listing its messages, newest first, which makes no sound. The third account has one message. */
  private def mail(): Unit = {
    val accounts = Vector(("ann@example.com", "a", Vector("Lunch on Friday?", "The draft, attached", "Re: tickets")),
      ("work@example.com", "w", Vector("Standup moved to 10", "Build 42 failed", "Review requested")),
      ("solo@example.com", "s", Vector("Just the one")))
    val pushes = accounts.flatMap { (account, key, subjects) =>
      val channel = Map("group" -> account, "channel" -> ("mail." + key), "channelName" -> ("Mail: " + account),
        "channelGroup" -> "mail", "channelGroupName" -> "Mail", "path" -> "/background")
      subjects.indices.toVector.flatMap { i =>
        val sender = "Sender " + (i + 1).toString
        val message = channel ++ Map("title" -> sender, "body" -> subjects(i), "tag" -> (key + "-" + i.toString),
          "after" -> (if (key == "w") "close" else if (i == 0) "update" else "show"),
          "actions" -> PushButton.json(Vector(PushButton("reply", "Reply", input = true, hint = "Reply to " + sender),
            PushButton("archive", "Archive", background = true))))
        val summary = channel ++ Map("title" -> ((i + 1).toString + " new"), "body" -> account, "groupSummary" -> "true",
          "silent" -> "true", "lines" -> subjects.take(i + 1).reverse.map(s => "\"" + s + "\"").mkString("[", ",", "]"))
        Vector(message, summary)
      }
    }
    Platform.log("example background: mail in 3 s, " + pushes.size.toString + " pushes")
    pushes.zipWithIndex.foreach((p, i) => Platform.after(3.0 + i * 0.5, () => Push.deliver(p)))
  }

  /** Mail, a conversation, an error and a plain one, from three seconds on, a second apart: the first three each with
    * its own small icon and colour (noticeIcon, noticeColor), the first two with a picture (noticePicture: the
    * launch's "picture", an http(s) URL, where it has one), so the kinds are told apart at a glance; the last names an
    * icon the font does not have and a colour that is none, and shows as a push always has. */
  private def kinds(): Unit = {
    val picture = Platform.launchArg("picture")
    val pushes = Vector(
      Map("title" -> "Ann", "body" -> "Lunch on Friday?", "noticeIcon" -> "mail", "noticeColor" -> "#1E88E5",
        "noticePicture" -> picture),
      Map("title" -> "Team chat", "body" -> "Build 42 is green", "noticeIcon" -> "forum", "noticeColor" -> "#43A047",
        "noticePicture" -> picture),
      Map("title" -> "Deploy failed", "body" -> "voidcraft#42: 2 tests", "noticeIcon" -> "error",
        "noticeColor" -> "#D32F2F"),
      Map("title" -> "Plain", "body" -> "No icon the font has", "noticeIcon" -> "not_an_icon", "noticeColor" -> "red"))
    pushed @= "Mail, a conversation, an error and a plain one, from 3 s on: leave the app"
    pushes.zipWithIndex.foreach { (p, i) =>
      val data = (p ++ Map("path" -> "/background", "tag" -> ("kind-" + i.toString))).filter((_, v) => v.nonEmpty)
      Platform.after(3.0 + i * 1.0, () => Push.deliver(data))
    }
  }

  /** Mail, a conversation and an error, from three seconds on, two of each stacked under its kind's group
    * ("example:mail" and so on, as an app groups its kinds), each child with its icon and colour and each summary
    * with neither, so it takes its latest child's; then an event alone, in no group. In the shade each shows its kind's
    * icon on a circle of its colour (its large icon), at the head of each child of an open stack on Android 16. */
  private def stacked(): Unit = {
    val kinds = Vector(("mail", "#1E88E5", "Mail"), ("forum", "#43A047", "Team chat"), ("error", "#D32F2F", "Deploys"))
    val pushes = kinds.flatMap { (icon, color, name) =>
      val group = "example:" + icon
      val children = (1 to 2).toVector.map(n => Map("title" -> (name + " " + n.toString),
        "body" -> (if (icon == "error") "voidcraft#4" + n.toString + ": 2 tests" else "Message " + n.toString),
        "noticeIcon" -> icon, "noticeColor" -> color, "group" -> group, "tag" -> (group + ":" + n.toString)))
      children :+ Map("title" -> name, "body" -> "2 new", "group" -> group, "groupSummary" -> "true",
        "lines" -> children.map(c => "\"" + c("title") + "\"").reverse.mkString("[", ",", "]"))
    } :+ Map("title" -> "Standup", "body" -> "In 10 minutes", "noticeIcon" -> "event", "noticeColor" -> "#8E24AA",
      "tag" -> "example:event")
    pushed @= "Three kinds stacked by group, and an event alone, from 3 s on: leave the app"
    pushes.zipWithIndex.foreach { (p, i) =>
      Platform.after(3.0 + i * 0.5, () => Push.deliver(p ++ Map("path" -> "/background")))
    }
  }

  /** Conversations, from three seconds on, a second apart (`PushConversation`): a group, "Team chat", under one tag,
    * with its picture and Ann's and Bob's faces; Cy, one person, with her face and a Reply typed into it, under no tag
    * (so shown under her conversation's); Dee, with no picture, so her initial; and a mail push among them, which stays
    * as it was. The pictures are the launch's "pictures" (an http(s) URL ending in "/", serving team.png, ann.png,
    * bob.png and cy.png), none where it has none. Android posts each conversation's messages as one, the newest last,
    * under Conversations on Android 11 and later. */
  private def conversations(): Unit = {
    val at = Platform.launchArg("pictures")
    val picture = (name: String) => if (at.isEmpty) "" else at + name + ".png"
    val team = (sender: String, body: String) => Map("title" -> sender, "body" -> body, "tag" -> "example:team",
      "noticeConversation" -> "example:team", "noticeConversationTitle" -> "Team chat",
      "noticeConversationPicture" -> picture("team"), "noticeSenderName" -> sender,
      "noticeSenderPicture" -> picture(sender.toLowerCase), "noticeIsGroup" -> "true",
      "noticeIcon" -> "forum", "noticeColor" -> "#43A047")
    // (its plain "conversationId" the app's own data, as Voidcraft sends one to open it on a tap: no conversation)
    val cy = (body: String) => Map("title" -> "Cy", "body" -> body, "noticeConversation" -> "example:cy",
      "noticeConversationTitle" -> "Cy", "noticeSenderName" -> "Cy", "noticeSenderPicture" -> picture("cy"),
      "conversationId" -> "cy-42", "noticeIcon" -> "chat", "noticeColor" -> "#1E88E5",
      "actions" -> PushButton.json(Vector(PushButton("reply", "Reply", input = true, hint = "Reply to Cy"))))
    val pushes = Vector(team("Ann", "Lunch on Friday?"), cy("Are you coming tonight?"), team("Bob", "I'm in"),
      Map("title" -> "Ann", "body" -> "The draft, attached", "noticeIcon" -> "mail", "noticeColor" -> "#1E88E5",
        "tag" -> "example:mail"),
      cy("Bring the cake"), team("Ann", "12:30 then"),
      Map("title" -> "Dee", "body" -> "Call me", "noticeConversation" -> "example:dee", "noticeSenderName" -> "Dee",
        "noticeColor" -> "#8E24AA"))
    pushed @= "Three conversations and a mail, from 3 s on: leave the app"
    pushes.zipWithIndex.foreach { (p, i) =>
      val data = (p + ("path" -> "/background")).filter((_, v) => v.nonEmpty)
      Platform.after(3.0 + i * 1.0, () => Push.deliver(data))
    }
  }

  /** Three channels declared before any push names them, under "Example", one at each of low, default and high. */
  private def declare(): Unit = {
    Push.channels(List(
      PushChannel("example.quiet", "Quiet", "example", "Example", NoticeImportance.Low, "Declared at low"),
      PushChannel("example.normal", "Normal", "example", "Example", NoticeImportance.Default, "Declared at default"),
      PushChannel("example.loud", "Loud", "example", "Example", NoticeImportance.High, "Declared at high")))
    channeled @= "Declared Quiet (low), Normal (default) and Loud (high)"
    Platform.log("example background: channels declared")
  }

  /** From three seconds on, a push into each of three channels under "Pushed" asking low, default and high, and then
    * one more into the high one asking low, which Android leaves high (said once, at debug). */
  private def importances(): Unit = {
    val asks = Vector("low", "default", "high", "low")
    asks.zipWithIndex.foreach { (importance, i) =>
      val into = if (i == 3) "high" else importance
      Platform.after(3.0 + i * 1.0, () => Push.deliver(Map("title" -> ("Asked " + importance),
        "body" -> ("Into the " + into + " channel"), "path" -> "/background", "tag" -> ("importance-" + i.toString),
        "channel" -> ("example.push." + into), "channelName" -> ("Pushed " + into), "channelGroup" -> "pushed",
        "channelGroupName" -> "Pushed", "channelImportance" -> importance)))
    }
    channeled @= "Pushing low, default, high, and low into high, from 3 s on"
  }

  /** A sealed message's push, as a server sends one it cannot read (`dataOnly`, its own words "New message", the
    * stand-in asked for): ExampleBackground.onPushNotice shows it in the words only the device has, or `decrypt`
    * ("fail", "slow") has it shown as its stand-in. */
  private def sealedPush(id: String, decrypt: String): Map[String, String] = Map("dataOnly" -> "true", "title" -> "Example",
    "body" -> "New message", "tag" -> "example:sealed", "path" -> "/background", "noticeStandIn" -> "true",
    "sealed" -> id, "decrypt" -> decrypt).filter((_, v) => v.nonEmpty)

  /** The approval, pushed in three seconds (`ask=1`). */
  private[app] def ask(): Unit = push(approval)

  /** A push delivered in three seconds as the push service would (Push.deliver), time to leave the app first. */
  private def push(data: Map[String, String]): Unit = {
    Platform.log("example background: a push in 3 s: " + data.getOrElse("title", ""))
    Platform.after(3.0, () => Push.deliver(data))
  }

  private def now(): String = Platform.localDateTime(System.currentTimeMillis())

  /** A section: its title, its buttons (wrapping on a narrow screen) where it has any, and what it last said. */
  private def section(title: String, answer: Var[String])(buttons: Component*): Container = {
    val row = new Container {
      layout @= Some(FlowLayout(10.0, 10.0))
      size.width @= width
      children ++= buttons
    }
    val rows = if (buttons.isEmpty) Nil else List(row)
    Column(8.0)((TextView(title, 16.0) :: rows ::: List(TextView.paragraph(answer(), width, 13.0, Theme.muted())))*)
  }
}
