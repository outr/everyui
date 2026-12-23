package everyui.render

import android.app.{ActivityManager, Notification, NotificationChannel, NotificationChannelGroup, NotificationManager,
  PendingIntent, RemoteInput}
import android.content.{Context, Intent}
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.{Build, Bundle, Handler, Looper}
import everyui.Permission
import everyui.activity.ServiceRuntime
import everyui.background.Background
import everyui.push.{ConversationLine, DataPushNotice, LargeIcon, NoticeTime, Push, PushAction, PushAnswer, PushButton,
  PushChannel, PushConversation, PushFormat, PushMessage, PushToken, ReplyOutcome}
import java.util.concurrent.{CountDownLatch, TimeUnit}
import scala.jdk.CollectionConverters.*

/** Push notifications (`everyui.push.Push`) through Firebase Cloud Messaging (the app adds `EveryUILibraries.firebase`
  * with its runtime, its Firebase configuration as resources, and `PushService` in its manifest: CONSUMING.md). Where
  * it has not, or on a television, which shows no notifications of this kind, there is no push.
  *
  * A message is a data message, `{"title", "body", "path"}`, which `PushService` hears whether or not the app is in
  * front: in front, it goes to `Push.received`; otherwise it is posted as a notification on the channel it names
  * (`PushChannel`, made or renamed as it is named) or EveryUI's own ("everyui.push", "Notifications"), stacked under its
  * group's summary where it has a group, whose tap opens the app with the path (`Host.path` for a launch; `tapped`, from
  * the activity's new intent, for an app already running). A notification message (with "notification") the system
  * shows itself when the app is not in front; its data's "path" still reaches the app on a tap. One with neither title
  * nor body, or with "dataOnly" "true", is a data push (`PushMessage.isData`), never posted: `Push.data` hears it in
  * front, the app's `BackgroundApp.onPush` otherwise, in a process started for it where the app was closed. Android
  * 13 and later ask the person before an app posts one (POST_NOTIFICATIONS, which the manifest declares). A posted
  * one has the small icon its "noticeIcon" names (`NoticeIcon`), the colour of its "noticeColor", and as its large icon
  * the picture of its "noticePicture" (`NoticePicture`), else its icon white on a circle of its colour (`LargeIcon`),
  * where it names them; a group's summary that names no icon looks as the latest of its group. A conversation's
  * message ("noticeConversation") is posted as the conversation's, stacked with its recent messages
  * (`ConversationNotices`). A picture inside a message ("noticeImage", `NoticeImages`) shows in its conversation's
  * message, else under its words (BigPictureStyle), kept as a file until nothing shown names it (`NoticeFiles`); its
  * "visibility" is what a locked screen shows of it (`NoticeLock`). A data push the app words itself
  * (`BackgroundApp.onPushNotice`, a decrypted message) and a push the app shows itself (`Push.show`) are posted as a
  * push the server sent with those words: the same channel, conversation, buttons and replies. (0.1.98) One that names
  * who it is for ("onlyFor") is compared with the mark the app keeps (`onlyFor`) as it is heard, before all else, and
  * again as it is posted. (0.1.107) */
object PushAccess {
  /** A notification's button that runs in the background, as `BackgroundReceiver` hears it. */
  val actionIntent = "everyui.push.ACTION"
  private val actionExtra = "everyui.push.action"
  private val messageExtra = "everyui.push.message"
  // the words of a reply, as RemoteInput hands them over
  private val replyKey = "everyui.push.reply"
  // a background button opening the app to be unlocked (PushButton.opensToUnlock), going to its path as it opens
  private val unlockExtra = "everyui.push.unlock"
  // the id every notification with a tag is shown under: its tag tells it from the others
  private val tagged = 0
  private val notifications = "android.permission.POST_NOTIFICATIONS"
  private lazy val main = new Handler(Looper.getMainLooper)
  // the channels a push asked another importance of, said once each
  private val differing = new java.util.concurrent.ConcurrentHashMap[String, String]
  // the latest child posted of each group, by group, whose look a summary naming none takes (`kindOf`)
  private val latest = new java.util.concurrent.ConcurrentHashMap[String, PushMessage]
  private val lookIcon = "everyui.push.noticeIcon"
  private val lookColor = "everyui.push.noticeColor"
  // the setting the mark of who is signed in is kept under, and what is held while it is written and while a notice is
  // compared with it and posted: once a change is answered, nothing for the mark before it is posted any more
  private val markKept = "everyui.push.onlyFor"
  private[render] val gate = new NoticeGate

  private lazy val present: Boolean = try Firebase.present() catch { case _: LinkageError => false }

  def supported(): Boolean = present && !Platform.remoteNavigation()

  def listen(): Unit = ()

  def permission(done: Permission => Unit): Unit = done(
    if (!supported()) Permission.Refused
    else if (Build.VERSION.SDK_INT >= 33) Permissions.state(notifications)
    else if (NoticeChannels.enabled(manager(Host.activity))) Permission.Granted
    else Permission.Refused)

  def permit(done: Boolean => Unit): Unit =
    if (!supported()) done(false)
    else if (Build.VERSION.SDK_INT < 33) done(NoticeChannels.enabled(manager(Host.activity)))
    else Permissions.ask(notifications)(granted => done(granted && manager(Host.activity).areNotificationsEnabled))

  /** The device's FCM token, once the person lets the app notify them. `key` is the web's; the token's project is the
    * app's Firebase configuration. */
  def subscribe(key: String, done: PushAnswer => Unit): Unit =
    if (!supported()) done(PushAnswer.PushUnsupported)
    else permit { granted =>
      if (!granted) done(PushAnswer.PushDenied)
      else Firebase.token(Host.activity) {
        case Right(token) => done(PushAnswer.Subscribed(PushToken("fcm", token)))
        case Left(why) => done(PushAnswer.PushFailed(why))
      }
    }

  def unsubscribe(done: () => Unit): Unit = if (supported()) Firebase.forget(Host.activity, done) else done()

  /** A token FCM replaced, from `PushService` on a thread of its own. */
  def renewed(token: String): Unit = main.post(() => Push.tokens @= PushToken("fcm", token))

  /** The mark of who is signed in kept (`Push.onlyFor`), "" forgetting it: written to disk off the main thread, once
    * any notice being posted is, and `done` on the main thread after. */
  def onlyFor(mark: String, done: Boolean => Unit): Unit = NoticePicture.later("push: the mark not kept", () => {
    val written = try {
      ServiceRuntime.context
      gate.hold(Platform.saveSettingNow(markKept, mark))
    }
    catch { case t: Throwable =>
      Platform.logError("push: the mark not kept", t)
      false
    }
    main.post(() => done(written))
  })

  /** Whether a push that names `mark` is for who is signed in here now (`PushMessage.isFor`). */
  private def wanted(mark: String): Boolean =
    mark.isEmpty || PushMessage.isFor(mark, gate.hold(Platform.setting(markKept)))

  // (neither its words nor the marks)
  private def dropped(): Unit = Platform.log("push: one for someone not signed in here dropped")

  /** A message, from `PushService` on a thread of its own: the app's while it is in front, else a notification. */
  private def arrived(context: Context, message: PushMessage, since: Int): Unit =
    if (inFront()) main.post(() => if (wanted(message.onlyFor)) Push.received @= message else dropped())
    else show(context, message, since)

  /** The activity's new intent: a tap on one of the app's notifications, or on one the system showed for FCM. */
  def tapped(intent: Intent): Unit =
    if (intent != null && intent.hasExtra(actionExtra)) {
      val action = actionOf(intent)
      if (opening(Host.activity, intent, action))
        Push.chose(action, go = true, opened = intent.getBooleanExtra(unlockExtra, false))
    }
    // one of the app's own: the push whole, its buttons and data with it; the pictures it showed deleted
    else if (intent != null && intent.hasExtra(messageExtra)) {
      val context = Host.activity
      if (context != null && intent.hasExtra(NoticeFileRules.extra))
        NoticePicture.later("push: pictures not deleted", () => NoticeFiles.letGo(context, intent))
      Push.tapped(actionOf(intent).message)
    }
    else if (intent != null && (intent.hasExtra("everyui.push") || intent.hasExtra("google.message_id"))) {
      val text = (names: List[String]) => names.flatMap(n => Option(intent.getStringExtra(n))).headOption.getOrElse("")
      Push.tapped(PushMessage(text(List("everyui.push.title", "gcm.notification.title")),
        text(List("everyui.push.body", "gcm.notification.body")), Option(intent.getStringExtra("path")).filter(_.nonEmpty),
        Option(intent.getStringExtra("everyui.push.tag")).orElse(Option(intent.getStringExtra("tag"))).filter(_.nonEmpty),
        onlyFor = text(List(PushMessage.onlyForKey))))
    }

  private def inFront(): Boolean = {
    val state = new ActivityManager.RunningAppProcessInfo
    ActivityManager.getMyMemoryState(state)
    state.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
  }

  private def manager(context: Context): NotificationManager = context.getSystemService(classOf[NotificationManager])

  /** The notifications shown with `tag` taken away, from a `BackgroundApp`'s handler with no activity too. */
  def close(tag: String): Unit = reached.foreach(c => withdraw(c, tag))

  /** Every notification of the app's own taken away (`Push.closeAll`): pushes, notices, downloads, their groups'
    * heads and what is known of their conversations, with no activity too. Ongoing ones stay, and a service's and a
    * player's (`NoticeSetRules.stays`). */
  def closeAll(): Unit = reached.foreach { context =>
    val notify = manager(context)
    val pictures = NoticeFiles.shown(notify, (_, _) => false).getOrElse(Set.empty)
    // none that came before is posted after, its pictures still being fetched
    gate.close {
      NoticeSets.clear(notify)
      ConversationNotices.forget()
    }
    NoticePicture.later("push: pictures not deleted", () => {
      NoticeFiles.delete(context, pictures)
      NoticeFiles.sweep(context, notify, (_, _) => true)
    })
  }

  /** What notifications hold of the person who signed out taken away (`Push.signedOut`, the mark forgotten already):
    * everything `closeAll` does, and the shortcuts Android has of their conversations, with their names and faces, the
    * faces and pictures kept, in memory and as files. Off the main thread, and `done` on it after. */
  def signedOut(done: () => Unit): Unit = NoticePicture.later("push: not all taken away", () =>
    try reached.foreach { context =>
      gate.close {
        NoticeSets.clear(manager(context))
        ConversationNotices.forget()
        ConversationNotices.unlisted(context)
        latest.clear()
      }
      NoticePicture.forget()
      NoticeImages.forget()
      NoticeFiles.empty(context)
    }
    finally main.post(() => done()))

  // the activity, or the application where there is none
  private def reached: Option[Context] =
    if (Host.activity != null) Some(Host.activity)
    else try Some(ServiceRuntime.context) catch { case _: IllegalStateException => None }

  /** The notifications shown with `tag` taken away: `Push.close`, or a message of `{"close": tag}` (`PushService`); a
    * conversation shown under it, or whose id it is, forgotten too (`ConversationNotices.closed`), and a notice the
    * app showed itself with it (`Notices`) taken away as well. */
  def withdraw(context: Context, tag: String): Unit = {
    val notify = manager(context)
    val before = NoticeFiles.shownAt(notify, tag, tagged)
    notify.cancel(tag, tagged)
    NoticeSets.left(tag, tagged)
    notify.cancel(Notices.tagOf(tag), 0)
    NoticeSets.left(Notices.tagOf(tag), 0)
    // a server's summary standing where EveryUI's own head of its group did, and the group with it, as Android has it
    NoticeGroups.summaries(notify, tag).filter(_.at != (tag -> tagged)).foreach { s =>
      notify.cancel(s.tag, s.id)
      NoticeSets.left(s.tag, s.id)
    }
    ConversationNotices.closed(notify, tag)
    NoticeGroups.settle(context)
    // the pictures it showed deleted (NoticeFiles), off the main thread
    NoticePicture.later("push: pictures not deleted", () => {
      NoticeFiles.replaced(context, notify, before, Set.empty, tag, tagged)
      NoticeFiles.sweep(context, notify, (t, i) => t == tag && i == tagged)
    })
  }

  /** `message` posted: as `at` (its tag and id) where it is posted again in its own place, else under its shown tag or
    * an id of its own; quietly where it is posted again, with `replies` under it (Android's reply history). A
    * conversation's message (`ConversationNotices`) is posted with the conversation's recent messages, `replies` among
    * them as the person's own, and itself the newest where it is `own`, a message come in (not one replied to). Off
    * the main thread where a picture is still to fetch (`NoticePicture`). `since` is when it came (`NoticeGate.now`):
    * with all closed meanwhile it is not posted. */
  private def show(context: Context, message: PushMessage, since: Int, at: Option[(String, Int)] = None,
                   replies: Vector[String] = Vector.empty, own: Boolean = true): Unit =
    if (pictures(message).forall(u => NoticePicture.ready(context, u)) &&
      (message.fetchedImage.isEmpty || NoticePicture.offMain)) post(context, message, at, replies, own, since)
    else NoticePicture.later("push: notification not posted", () => post(context, message, at, replies, own, since))

  /** The pictures `message` shows, to fetch before it is posted. */
  private def pictures(message: PushMessage): List[String] =
    message.fetchedPicture.toList ::: message.conversation.toList.flatMap(ConversationNotices.pictures)

  private def post(context: Context, sent: PushMessage, at: Option[(String, Int)],
                   replies: Vector[String], own: Boolean, since: Int): Unit =
    // whom it is for first, then whether there is one to update
    if (!wanted(sent.onlyFor)) {
      dropped()
      unposted(context, at, Set.empty)
    }
    else if (at.isEmpty && sent.onlyIfShowing && !shown(manager(context), sent))
      Platform.log("push: an update alone, and none is shown: not posted")
    else place(context, sent, at, replies, own, since)

  /** Whether the notification `message` updates is shown: its shown tag's, or its conversation's under any. */
  private def shown(notify: NotificationManager, message: PushMessage): Boolean = {
    val conversation = message.conversation.filter(_ => ConversationNotices.supported && !message.summary)
    message.shownTag.orElse(conversation.map(c => PushConversation.shortcutId(c.id)))
      .exists(t => NoticeSets.showing(notify, t, tagged) ||
        (message.summary && NoticeGroups.summaries(notify, t).nonEmpty)) ||
      conversation.exists(c => ConversationNotices.shows(notify, c.id))
  }

  /** A notice not posted after all, for someone no longer signed in here or with all closed since it came: one posted
    * again in its place (a reply's, which Android spins on) taken away, its group's head with it where it was the last,
    * and the pictures fetched for it (`files`) deleted but those another still shows. */
  private def unposted(context: Context, at: Option[(String, Int)], files: Set[String]): Unit = {
    val notify = manager(context)
    at.foreach { (tag, id) =>
      if (tag.nonEmpty) notify.cancel(tag, id) else notify.cancel(id)
      NoticeSets.left(tag, id)
      NoticeGroups.settle(context)
    }
    val others = if (files.isEmpty) files
      else NoticeFiles.shown(notify, (t, i) => at.contains((t, i))).getOrElse(Set.empty)
    NoticeFiles.delete(context, NoticeFileRules.dropped(files, others))
    NoticeFiles.sweep(context, notify)
  }

  private def place(context: Context, sent: PushMessage, at: Option[(String, Int)],
                    replies: Vector[String], own: Boolean, since: Int): Unit = {
    val notify = manager(context)
    val message = kindOf(notify, sent)
    val channel = message.channel.getOrElse(PushChannel.default.copy(name = PushCopy.word("system.notifications")))
    open(notify, channel)
    val id = (message.title + message.body + message.path.getOrElse("") + System.nanoTime().toString).hashCode
    // a conversation's message stacked with its others (not a summary, which lists its group's)
    val conversation = message.conversation.filter(_ => ConversationNotices.supported && !message.summary)
    val shownAs = at.getOrElse(message.shownTag.orElse(conversation.map(c => PushConversation.shortcutId(c.id)))
      .map(t => (t, tagged)).map(own => message.group.filter(_ => message.summary)
        // a group's summary where EveryUI's own head of the group stands, in its place: a group has one head
        .map(g => NoticeGroups.summaryAt(notify, g, own._1, own)).getOrElse(own)).getOrElse(("", id)))
    // the picture inside it begun at once, while the rest is made, and waited for no longer than the faces are
    // (NoticeImages): a conversation's message posted again with a reply (not `own`) adds no message to carry it
    val image = message.fetchedImage.filter(_ => conversation.isEmpty || own)
      .map(i => NoticeImages.begin(context, i, System.currentTimeMillis() + NoticePicture.budget))
    val launch = put(launcher(context), message, None)
    message.path.foreach(p => launch.putExtra("path", p))
    val info = context.getApplicationInfo
    // a Markdown body styled (the collapsed view its first line), its title and lines plain words: PushSpans
    val sentPicture = PushCopy.word("push.sentPicture")
    // "Sent a picture" where a message with a picture has no words of its own
    val body: CharSequence = if (message.body.isEmpty && message.picture.nonEmpty) sentPicture else PushSpans.body(message)
    val title = if (message.title.nonEmpty) message.shownTitle else context.getPackageManager.getApplicationLabel(info).toString
    val builder = NoticeChannels.builder(context, channel.id, channel.importance)
      .setSmallIcon(NoticeIcon.small(context, message.shownIcon))
      .setContentTitle(title)
      .setContentText(if (message.format == PushFormat.Markdown) PushSpans.firstLine(body) else body)
      .setStyle(new Notification.BigTextStyle().bigText(body))
      .setAutoCancel(true)
      // in place of the one shown with its tag, sounding again only where it says so; a conversation's at each message
      .setOnlyAlertOnce(at.nonEmpty || ((conversation.isEmpty && message.shownTag.nonEmpty || message.onlyIfShowing) &&
        !message.renotify))
    // taken away by Android itself after its time, and counted in its set (NoticeSets; a summary is no one of it)
    if (Build.VERSION.SDK_INT >= 26) message.timeoutAfter.flatMap(NoticeTime.millis).foreach(t => builder.setTimeoutAfter(t))
    val set = message.set.filter(_ => !message.summary)
    val told = message.shownTag.orElse(message.conversation.map(_.id)).getOrElse("")
    NoticeSets.mark(builder, set, told)
    message.noticeColor.foreach(c => builder.setColor(NoticeIcon.argb(c)))
    val fetched = image.flatMap(waiting => waiting())
    val drawn = NoticeLook.of(conversation.nonEmpty, message.summary && message.group.nonEmpty && message.lines.nonEmpty,
      fetched.nonEmpty)
    // a plain notice's picture under its words while it is open (BigPictureStyle), and beside them, cut square, while
    // it is closed, which the open view clears (bigLargeIcon(null)) so the picture shows once
    if (drawn == NoticeLook.Picture) fetched.foreach { f =>
      builder.setStyle(new Notification.BigPictureStyle().bigPicture(f.bitmap).bigLargeIcon(null.asInstanceOf[Bitmap])
        .setBigContentTitle(title).setSummaryText(body))
      builder.setLargeIcon(NoticeImages.thumbnail(context, f.bitmap))
    }
    // its picture, else its icon on a circle of its colour: Android 16 heads each notification with the app's icon,
    // so the large icon is where its kind shows in the shade
    else if (conversation.isEmpty) NoticeIcon.large(context, LargeIcon.of(message)).foreach(b => builder.setLargeIcon(b))
    // what a locked screen shows of it (PushMessage.visibility; NoticeLock): a private one's public version its public
    // words, else the app's name and "New notification", never the message's own
    NoticeCover(context, builder, message.visibility, channel.id, channel.importance, message.shownIcon,
      message.noticeColor)
    // its look kept on it, for a summary of its group posted after it (`kindOf`)
    if (!message.summary && message.noticeIcon.nonEmpty) builder.addExtras(look(message))
    message.group.foreach(g => builder.setGroup(g))
    // a conversation's of its own where it names none (ConversationNotices). Each group has a head (NoticeGroups),
    // which goes with the last of it: the delete intent says so, that of its pictures (NoticeFiles, below) where it
    // has some
    val group = message.group.orElse(conversation.map(c => PushConversation.shortcutId(c.id))).getOrElse("")
    val heads = message.summary && message.group.nonEmpty
    if (group.nonEmpty && !heads)
      NoticeGroups.leaving(context, shownAs._1, shownAs._2).foreach(i => builder.setDeleteIntent(i))
    if (heads) {
      builder.setGroupSummary(true)
      NoticeGroups.mark(builder, told)
      if (message.lines.nonEmpty) {
        val inbox = new Notification.InboxStyle().setBigContentTitle(title)
        message.shownLines.foreach(l => inbox.addLine(l))
        if (message.body.nonEmpty) inbox.setSummaryText(message.shownBody)
        builder.setStyle(inbox)
      }
      // the summary never sounds: the newest of the group does as it comes
      if (Build.VERSION.SDK_INT >= 26) builder.setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
    }
    // silenced as NotificationCompat silences one: a group's child alerting only through its summary, which it does not
    // have or which never sounds
    else if (message.silent && Build.VERSION.SDK_INT >= 26) {
      if (message.group.isEmpty) builder.setGroup("everyui.silent")
      builder.setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
    }
    // the files of the pictures it shows: a conversation's, those of its messages still kept; a plain notice's, its own
    val files = conversation.map { c =>
      val now = System.currentTimeMillis()
      // the message's words ("Sent a picture" where it has none and carries one), and the picture inside it where it
      // came in time and is kept as a file
      val line = fetched.flatMap(f => f.file.map(n => (n, f.mimeType))) match {
        case Some((n, t)) => ConversationLine.withImage(message, now, n, t, sentPicture)
        case None => ConversationLine.of(message, now).copy(text = message.pictureText(sentPicture))
      }
      val added = replies.map(r => ConversationLine.reply(r, now)) ++ (if (own) Vector(line) else Vector.empty)
      ConversationNotices.style(context, notify, builder, c, added, shownAs._1, shownAs._2, message.shownTitle,
        message.path, message.group, message.shownIcon, message.noticeColor,
        push => gate.pass(since, wanted(message.onlyFor))(push()))
    }.getOrElse(if (drawn == NoticeLook.Picture) fetched.flatMap(_.file).toSet else Set.empty[String])
    // named on it, so they are deleted once it is dismissed, tapped or posted again without them (NoticeFiles)
    NoticeFiles.named(context, builder, files, shownAs._1, shownAs._2)
    builder.setContentIntent(PendingIntent.getActivity(context, id, NoticeFiles.marked(launch, files, shownAs._1,
      shownAs._2), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
    if (conversation.isEmpty && replies.nonEmpty && Build.VERSION.SDK_INT >= 24) builder.setRemoteInputHistory(replies.toArray[CharSequence])
    // its buttons: one that runs in the background, takes a reply or copies, a broadcast to the BackgroundReceiver
    // where the app has a BackgroundApp, else (and one that opens the app) the app's launch with the button chosen;
    // one that requires an unlock waits for it from Android 12, and before opens the app, which the lock screen guards.
    // (A copy button's text stays off a locked screen that hides what notifications say: Android shows a private
    // notification there as the app's name alone, with no buttons.)
    message.actions.take(PushButton.most).zipWithIndex.foreach { (b, i) =>
      val code = (shownAs._2.toString + "#" + shownAs._1 + "#" + i.toString).hashCode
      val flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
      val unlocking = b.opensToUnlock(Build.VERSION.SDK_INT)
      val copies = b.copyText.nonEmpty
      val takes = b.input && !copies && !unlocking && Background.supported && Build.VERSION.SDK_INT >= 24
      val chosen =
        if (takes || ((b.background || copies) && !unlocking && Background.supported))
          PendingIntent.getBroadcast(context, code, chose(put(new Intent(context, classOf[BackgroundReceiver])
            .setAction(actionIntent), message, Some(b.id)), shownAs), if (takes) mutable else flags)
        else {
          val opening = chose(put(launcher(context), message, Some(b.id)), shownAs)
          if (unlocking) opening.putExtra(unlockExtra, true)
          // a copy alone opens the app where it was, copying as it opens
          if (!copies || b.background) b.path.orElse(message.path).foreach(p => opening.putExtra("path", p))
          PendingIntent.getActivity(context, code, opening, flags)
        }
      val action = new Notification.Action.Builder(Icon.createWithResource(context, NoticeIcon.of(context)), b.label, chosen)
      if (takes) action.addRemoteInput(new RemoteInput.Builder(replyKey)
        .setLabel(if (b.hint.nonEmpty) b.hint else b.label).build())
      // the unlock asked for before it runs (Android 12 on: PushButton.unlockSdk)
      if (b.requiresUnlock && Build.VERSION.SDK_INT >= 31) action.setAuthenticationRequired(true)
      builder.addAction(action.build())
    }
    val notification = builder.build()
    val before = NoticeFiles.shownAt(notify, shownAs._1, shownAs._2)
    val headed = if (heads) None else Some(NoticeGroupLook(channel.id, channel.importance, message.shownIcon,
      message.noticeColor, message.visibility))
    // who it is for compared once more, its pictures having taken their time, with the mark held until it is posted,
    // its group's head with it and the room its set makes (so none of the three is there for one that is not)
    val posted = gate.pass(since, wanted(message.onlyFor)) {
      try NoticeGroups.post(context, notify, shownAs._1, shownAs._2, set, told, group, headed) {
        if (shownAs._1.nonEmpty) notify.notify(shownAs._1, shownAs._2, notification)
        else notify.notify(shownAs._2, notification)
      }
      catch { case t: SecurityException => android.util.Log.w("everyui", "notification not posted: " + t.getMessage) }
    }
    if (posted) {
      // the pictures of the one it replaced that it no longer shows deleted, and any that nothing shows swept: a
      // conversation's message gone past the ten kept, one dismissed while the app's process was not there to hear it
      NoticeFiles.replaced(context, notify, before, files, shownAs._1, shownAs._2)
      NoticeFiles.sweep(context, notify, (t, i) => t == shownAs._1 && i == shownAs._2, files)
    }
    else {
      Platform.log("push: one no longer to be shown not posted")
      conversation.foreach(c => ConversationNotices.forget(c.id))
      unposted(context, at, files ++ fetched.flatMap(_.file))
    }
  }

  /** `message` as it is shown: a summary naming no icon of its own looks as the latest of its group does
    * (`PushMessage.lookingAs`), the last posted in this process or, where none was, the newest Android still shows;
    * a child of a group noted as its latest. */
  private def kindOf(notify: NotificationManager, message: PushMessage): PushMessage = message.group match {
    case Some(g) if message.summary && message.noticeIcon.isEmpty =>
      Option(latest.get(g)).orElse(shownLatest(notify, g)).map(message.lookingAs).getOrElse(message)
    case Some(g) if !message.summary && message.noticeIcon.nonEmpty =>
      latest.put(g, message)
      message
    case _ => message
  }

  /** The newest of `group` Android shows, as its look was kept on it (`look`). */
  private def shownLatest(notify: NotificationManager, group: String): Option[PushMessage] = try {
    notify.getActiveNotifications.toList
      .filter { s =>
        val n = s.getNotification
        n.getGroup == group && (n.flags & Notification.FLAG_GROUP_SUMMARY) == 0 && n.extras.containsKey(lookIcon)
      }
      .sortBy(s => -s.getPostTime).headOption.map(_.getNotification)
      .map(n => PushMessage.of(Map("noticeIcon" -> n.extras.getString(lookIcon, ""),
        "noticeColor" -> n.extras.getString(lookColor, ""))))
  }
  catch { case t: Throwable =>
    Platform.logError("push: the latest of " + group + " not read", t)
    None
  }

  /** The extras that keep a child's look on its notification. */
  private def look(message: PushMessage): Bundle = {
    val extras = new Bundle
    extras.putString(lookIcon, message.noticeIcon.getOrElse(""))
    extras.putString(lookColor, message.noticeColor.map(PushMessage.hex).getOrElse(""))
    extras
  }

  /** A copy button's text put on the clipboard (`PushCopy`), and its notification taken away where it says so
    * (`copyDismisses`); false, and nothing done, for any other button. */
  def copied(context: Context, intent: Intent, action: PushAction): Boolean = action.button.flatMap(_.copyText) match {
    case Some(text) =>
      PushCopy(context, text)
      if (action.button.exists(_.copyDismisses)) dismiss(context, intent)
      true
    case None => false
  }

  /** A button that opened the app, as the activity hears it: a copy button's text copied (where the app has no
    * BackgroundApp to copy it closed, or it waited for the unlock), any other's notification taken away; whether the
    * app hears it (`Push.acted`), as it does all but a copy alone. */
  private def opening(context: Context, intent: Intent, action: PushAction): Boolean =
    if (copied(context, intent, action)) action.background
    else {
      dismiss(context, intent)
      true
    }

  /** A reply's intent: the system writes the words into it, so mutable, which Android 12 must be told. */
  private def mutable: Int =
    if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
    else PendingIntent.FLAG_UPDATE_CURRENT

  /** `channel` made at its importance where it is not yet, or its name, description (or group) brought up to date
    * (Android 8 and later). Android keeps the importance it was made with, the person's to change and never the app's,
    * so one that has another than `channel` asks for is left as it is, and said once (at debug). */
  private[render] def open(notify: NotificationManager, channel: PushChannel): Unit = if (Build.VERSION.SDK_INT >= 26) {
    val had = notify.getNotificationChannel(channel.id)
    val group = Option(channel.group).filter(_.nonEmpty)
    val level = NoticeChannels.level(channel.importance)
    if (had != null && had.getImportance != level && differing.putIfAbsent(channel.id, channel.id) == null)
      android.util.Log.d("everyui", "push: channel " + channel.id + " asked " + channel.importance.word + " (" +
        level.toString + "), has importance " + had.getImportance.toString + ", as made or as the person set it: kept")
    if (had == null || had.getName.toString != channel.name || group.exists(g => had.getGroup != g) ||
      (channel.description.nonEmpty && had.getDescription != channel.description)) {
      group.foreach(g => notify.createNotificationChannelGroup(new NotificationChannelGroup(g,
        if (channel.groupName.nonEmpty) channel.groupName else g)))
      // brought up to date at the importance it has: a lower one would lower it while the person has not touched it
      val made = new NotificationChannel(channel.id, channel.name, if (had == null) level else had.getImportance)
      val description = if (channel.description.nonEmpty || had == null) channel.description else had.getDescription
      if (description != null && description.nonEmpty) made.setDescription(description)
      group.orElse(Option(had).flatMap(h => Option(h.getGroup))).foreach(g => made.setGroup(g))
      notify.createNotificationChannel(made)
    }
  }

  /** The app's channels made, or brought up to date, before a push names them (`Push.channels`). */
  def declare(channels: List[PushChannel]): Unit = if (Build.VERSION.SDK_INT >= 26) {
    try {
      val notify = manager(ServiceRuntime.context)
      channels.foreach(c => open(notify, c))
    }
    catch { case t: Throwable => Platform.logError("push: channels not declared", t) }
  }

  /** The settings page of the channel `id` (`Push.openChannelSettings`), the app's notifications where it is not made
    * yet or before Android 8. */
  def channelSettings(id: String, done: Boolean => Unit): Unit = {
    val made = Build.VERSION.SDK_INT >= 26 && Host.activity != null &&
      manager(Host.activity).getNotificationChannel(id) != null
    SettingsPages.channel(id, made, done)
  }

  private def launcher(context: Context): Intent =
    Option(context.getPackageManager.getLaunchIntentForPackage(context.getPackageName))
      .getOrElse(new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)

  /** `intent` carrying `message` whole, as the keys it was sent with (and the button chosen, where one was), for
    * `actionOf` to read back. */
  private def put(intent: Intent, message: PushMessage, button: Option[String]): Intent = {
    val fields = new Bundle
    message.fields.foreach((k, v) => fields.putString(k, v))
    intent.putExtra("everyui.push", true).putExtra(messageExtra, fields)
    button.foreach(b => intent.putExtra(actionExtra, b))
    intent
  }

  // which notification it was shown as, to take it away once a button on it is chosen
  private def chose(intent: Intent, shownAs: (String, Int)): Intent =
    intent.putExtra("everyui.push.shownTag", shownAs._1).putExtra("everyui.push.shownId", shownAs._2)

  /** The button chosen and its push, from an intent `put` wrote, with the words of a reply typed into it. */
  def actionOf(intent: Intent): PushAction = {
    val fields = Option(intent.getBundleExtra(messageExtra)).map(b =>
      b.keySet.asScala.toList.flatMap(k => Option(b.getString(k)).map(k -> _)).toMap)
      .getOrElse(Map.empty[String, String])
    val reply = Option(RemoteInput.getResultsFromIntent(intent)).flatMap(r => Option(r.getCharSequence(replyKey)))
    PushAction(Option(intent.getStringExtra(actionExtra)).getOrElse(""), PushMessage.of(fields), reply.map(_.toString))
  }

  /** What the notification a button was chosen on is shown as: its tag ("" for none) and id. */
  def shownAt(intent: Intent): (String, Int) =
    (Option(intent.getStringExtra("everyui.push.shownTag")).getOrElse(""), intent.getIntExtra("everyui.push.shownId", 0))

  /** The notification a button was chosen on taken away: Android leaves it showing. */
  def dismiss(context: Context, intent: Intent): Unit =
    if (context != null && intent.hasExtra("everyui.push.shownId")) {
      val tag = Option(intent.getStringExtra("everyui.push.shownTag")).getOrElse("")
      val id = intent.getIntExtra("everyui.push.shownId", 0)
      try {
        if (tag.nonEmpty) manager(context).cancel(tag, id) else manager(context).cancel(id)
        NoticeSets.left(tag, id)
        NoticeGroups.settle(context)
      }
      catch { case _: Throwable => () }
    }

  /** A reply handled (`BackgroundApp.onPushReply`): the notification it was typed into posted again in its place, with
    * the reply or as another, or taken away, as `outcome` says; Android spins on it until one or the other. `since` is
    * when the reply came: with all closed meanwhile it is not posted again. */
  def replied(context: Context, intent: Intent, action: PushAction, outcome: ReplyOutcome, since: Int): Unit = {
    val at = shownAt(intent)
    try outcome match {
      case ReplyOutcome.ReplyClosed => dismiss(context, intent)
      case ReplyOutcome.ReplyShown => show(context, action.message, since, Some(at), action.text.toVector, own = false)
      // a conversation's with the reply, then the message as its newest
      case ReplyOutcome.ReplyUpdated(updated) =>
        // for whom the push replied to was, where that named someone
        val message = if (action.message.onlyFor.isEmpty) updated else updated.copy(onlyFor = action.message.onlyFor)
        show(context, message, since, Some(at), if (message.conversation.nonEmpty) action.text.toVector else Vector.empty)
      // posted again as it was, the reply under it marked as not sent ("Not sent: ..."), the person's own in a
      // conversation
      case ReplyOutcome.ReplyFailed(note) =>
        val marked = action.text.map(t => ReplyOutcome.failedText(note, PushCopy.word("push.notSent"), t))
        show(context, action.message, since, Some(at), marked.toVector, own = false)
    }
    catch { case t: Throwable => Platform.logError("push: the notification replied to not updated", t) }
  }

  /** The activity started by a button that opens the app: `Push.acted` hears it once the app's `main` has run (it is
    * already at the path). */
  def launched(intent: Intent): Unit = if (intent != null && intent.hasExtra(actionExtra)) {
    val action = actionOf(intent)
    if (opening(Host.activity, intent, action)) main.post(() => Push.chose(action, go = false))
  }

  /** A message as `PushService` hears it, with what a notification message says where the data does not, and nothing at
    * all of one for someone not signed in here (`onlyFor`): a close first, then a data push (`PushMessage.isData`) to
    * the app, or a notification, unless a close is all it is.
    * `held` (`PushService`, on a thread of its own) waits for a data push's handler to answer, or for its deadline,
    * as Firebase holds the process only while `onMessageReceived` runs. */
  def handle(context: Context, data: Map[String, String], title: Option[String], body: Option[String],
             tag: Option[String], held: Boolean): Unit = {
    ServiceRuntime.init(context)
    val since = gate.now
    if (wanted(data.getOrElse(PushMessage.onlyForKey, ""))) heard(context, data, title, body, tag, held, since)
    else dropped()
  }

  private def heard(context: Context, data: Map[String, String], title: Option[String], body: Option[String],
                    tag: Option[String], held: Boolean, since: Int): Unit = {
    val closing = data.getOrElse("close", "")
    if (closing.nonEmpty) withdraw(context, closing)
    val shown = data ++ List("title" -> title, "body" -> body)
      .collect { case (k, Some(v)) if v.nonEmpty && data.getOrElse(k, "").isEmpty => k -> v }
    if (PushMessage.isData(shown)) dataArrived(context, shown, held, since)
    else {
      val sent = PushMessage.of(shown)
      val pushed = sent.copy(tag = sent.tag.orElse(tag.filter(_.nonEmpty)))
      if (pushed.title.nonEmpty || pushed.body.nonEmpty) arrived(context, pushed, since)
    }
  }

  /** A data push: `Push.data` while the app is in front, else the app's `BackgroundApp.onPushNotice` (`onPush` by
    * default), made ready in this process where it is not (a process started for the message), held to the receiver's
    * deadline. What it answers is shown once it has (`noticed`): its notice, the push's stand-in, or nothing, as
    * `DataPushNotice.shown` says; one that has not answered by the deadline shows the stand-in where the push asks for
    * one ("noticeStandIn"), else nothing. `held` (`PushService`'s own thread) posts it on that thread, before
    * `onMessageReceived` returns and Firebase lets the process go; otherwise (`deliver`, on the main thread) it is
    * posted as soon as it has answered. */
  private def dataArrived(context: Context, sent: Map[String, String], held: Boolean, since: Int): Unit = {
    val front = inFront()
    if (!front && Background.supported) BackgroundAccess.start(context)
    val heard = new CountDownLatch(1)
    val answer = new java.util.concurrent.atomic.AtomicReference[Option[DataPushNotice]](None)
    // compared again on the main thread, the app's BackgroundApp made ready meanwhile
    BackgroundAccess.run[Option[DataPushNotice]]("push data",
      if (wanted(sent.getOrElse(PushMessage.onlyForKey, ""))) Push.dataArrived(sent, front).map(a => Option(a))
      else {
        dropped()
        everyui.async.Task.pure(Option[DataPushNotice](DataPushNotice.NoNotice))
      },
      BackgroundAccess.receiverDeadline, None) { a =>
      if (held) {
        answer.set(a)
        heard.countDown()
      }
      else noticed(context, sent, a, held = false, since)
    }
    if (held) {
      heard.await(BackgroundAccess.receiverDeadline + 1000L, TimeUnit.MILLISECONDS)
      noticed(context, sent, answer.get, held = true, since)
    }
  }

  /** What the app answered for the data push `sent` shown (`DataPushNotice.shown`), as a push of those words would be:
    * on this thread where it is `PushService`'s own (`held`, its pictures fetched here within their time), else as
    * `show` posts one. */
  private def noticed(context: Context, sent: Map[String, String], answer: Option[DataPushNotice], held: Boolean,
                      since: Int): Unit =
    try {
      val name = context.getPackageManager.getApplicationLabel(context.getApplicationInfo).toString
      DataPushNotice.shown(sent, answer, name, PushCopy.word("push.newNotification")).foreach { m =>
        Platform.log("push: data push shown as " + (answer match {
          case Some(DataPushNotice.NoticeOf(n)) if DataPushNotice.worded(n) => "the app's notice"
          case _ => "its stand-in"
        }))
        if (held) post(context, m, None, Vector.empty, own = true, since) else show(context, m, since)
      }
    }
    catch { case t: Throwable => Platform.logError("push: a data push's notice not posted", t) }

  /** `message` shown as a push the server had sent (`Push.show`), from any thread, with the app open or closed, and
    * `done` on the main thread once it is posted: off the main thread, where its pictures are fetched within their
    * time (`NoticePicture`), so `done` waits for them. */
  def show(message: PushMessage, done: () => Unit): Unit =
    (try Some(ServiceRuntime.context) catch { case _: IllegalStateException => None }) match {
      case None =>
        Platform.log("push: no notification shown, the runtime not started")
        done()
      case Some(context) =>
        val since = gate.now
        NoticePicture.later("push: notification not posted", () =>
          try post(context, message, None, Vector.empty, own = true, since)
          finally main.post(() => done()))
    }

  /** `data` handled as `PushService` handles a data message (`Push.deliver`), on the main thread, so not held. */
  def deliver(data: Map[String, String]): Unit = handle(ServiceRuntime.context, data, None, None, None, held = false)
}
