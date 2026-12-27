package everyui.render

import android.app.{Notification, NotificationManager, Person}
import android.content.pm.{ShortcutInfo, ShortcutManager}
import android.content.{Context, Intent, LocusId}
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.{Build, Bundle}
import android.service.notification.StatusBarNotification
import everyui.Color
import everyui.font.MaterialIcon
import everyui.i18n.Words
import everyui.launcher.ShortcutBudget
import everyui.push.{ConversationLine, ConversationStore, LargeIcon, PushConversation}
import scala.jdk.CollectionConverters.*

/** A notification posted as a conversation's (`PushConversation`: a push's "noticeConversation", a `Notice`'s
  * `conversation`): MessagingStyle, the person using the device as its "me" and each message's sender as a person with
  * their face ("noticeSenderPicture", fetched as a push's picture is: `NoticePicture`), else the notice's icon on a
  * circle of its colour, else their initial on one (`LargeIcon.person`); and on Android 11 and later a long-lived
  * dynamic sharing shortcut for the conversation, named on it with its locus, which is what Android files under
  * Conversations and heads with the sender's face rather than the app's icon. Its recent messages stack in it, the
  * newest last (`ConversationStore`), kept in the process and on the notification, rebuilt from it in a new process;
  * one the person no longer sees starts again. Android 7 to 8.1 show the style without people's faces; before
  * Android 7, a push stays as it is. The framework's own classes, as the rest of the app's notifications are built:
  * androidx.core's NotificationCompat would want its own builder, and conversations are Android 11's, where the
  * framework has them. */
private[render] object ConversationNotices {
  private val idExtra = "everyui.push.conversationId"
  private val linesExtra = "everyui.push.conversationLines"
  private val prefix = PushConversation.shortcutId("")
  // the conversations shown, guarded by this
  private var store = ConversationStore()

  /** Whether conversations are styled here: Android 7 and later. */
  def supported: Boolean = Build.VERSION.SDK_INT >= 24

  /** The pictures a conversation's notice shows, to fetch before it is posted. */
  def pictures(c: PushConversation): List[String] = c.shownSender.toList ::: c.shownPicture.toList

  /** `builder` made conversation `c`'s notification, posted as `tag` and `id`, with `added` its newest messages and the
    * conversation's recent ones before them; `title` the notice's own, `path` where its shortcut opens the app, `group`
    * the group it names (else one of its own), `icon` and `color` the notice's look (a person's picture where they have
    * none). A message with a picture inside it (`ConversationLine.image`) carries it as its data
    * (`Message.setData`: a content URI of EveryUI's provider, read granted to the shade, `NoticeFiles`). Answers the
    * files of the pictures it shows. Its messages are kept, and its shortcut pushed once its face is there, through
    * `letting`: neither where the notice is no longer to be shown (someone who has signed out meanwhile,
    * `PushAccess.gate`). */
  def style(context: Context, notify: NotificationManager, builder: Notification.Builder, c: PushConversation,
            added: Vector[ConversationLine], tag: String, id: Int, title: String, path: Option[String],
            group: Option[String], icon: Option[MaterialIcon], color: Option[Color],
            letting: (() => Unit) => Boolean): Set[String] = {
    var kept = added
    letting(() => synchronized {
      store = added.foldLeft(previous(notify, c.id, tag, id))((s, l) => s.added(c.id, tag, l))
      kept = store.of(c.id)
    })
    val lines = kept
    val label = c.label(title, appName(context))
    Some(c.heading(title)).filter(_.nonEmpty).foreach(h => builder.setContentTitle(h))
    lines.lastOption.foreach(l => builder.setContentText(l.text))
    // in a group of its own where it names none: Android 7 to 15 bundle an app's fourth notification with no group and
    // those before it under the app, conversations among them, out of the Conversations section
    builder.setGroup(group.getOrElse(PushConversation.shortcutId(c.id)))
    // the pictures still kept, which the shade can read where the app's manifest has EveryUI's provider
    val images = if (!NoticeFiles.provided(context)) Set.empty[String]
      else lines.map(_.image).filter(n => n.nonEmpty && NoticeFiles.exists(context, n)).toSet
    if (Build.VERSION.SDK_INT >= 28) {
      val style = new Notification.MessagingStyle(new Person.Builder().setName(Words.you).setKey("everyui.me").build())
      lines.foreach(l => style.addMessage(pictured(context, images, l,
        new Notification.MessagingStyle.Message(l.text, l.time, if (l.me) null else person(context, l, icon, color)))))
      if (c.isGroup) style.setConversationTitle(label)
      style.setGroupConversation(c.isGroup)
      builder.setStyle(style)
      // a group's picture where Android has no shortcut's to head it with
      if (c.isGroup) picture(context, c.shownPicture, icon, color, label).foreach(b => builder.setLargeIcon(b))
    }
    else if (Build.VERSION.SDK_INT >= 24) {
      val style = new Notification.MessagingStyle(Words.you)
      lines.foreach(l => style.addMessage(pictured(context, images, l,
        new Notification.MessagingStyle.Message(l.text, l.time, if (l.me) null else l.sender))))
      if (c.isGroup) style.setConversationTitle(label)
      builder.setStyle(style)
      lines.filter(!_.me).lastOption
        .flatMap(l => picture(context, Some(l.picture).filter(_.nonEmpty), icon, color, l.sender))
        .foreach(b => builder.setLargeIcon(b))
    }
    if (Build.VERSION.SDK_INT >= 29) {
      builder.setShortcutId(PushConversation.shortcutId(c.id))
      builder.setLocusId(new LocusId(c.id))
    }
    if (Build.VERSION.SDK_INT >= 30) shortcut(context, c, lines, label, tag, path, icon, color, letting)
    val extras = new Bundle
    extras.putString(idExtra, c.id)
    extras.putStringArray(linesExtra, lines.map(_.encoded).toArray)
    builder.addExtras(extras)
    images
  }

  /** `message` carrying `line`'s picture where it is among `images`, the files kept that the shade can read: a content
    * URI of EveryUI's provider, read granted to the shade (Android 7 and later, as the style is). */
  private def pictured(context: Context, images: Set[String], line: ConversationLine,
                       message: Notification.MessagingStyle.Message): Notification.MessagingStyle.Message = {
    if (images.contains(line.image)) message.setData(line.imageType, NoticeFiles.uri(context, line.image))
    message
  }

  /** Conversation `id`'s messages forgotten, its newest not posted after all: what Android still shows of it is read
    * back at its next. */
  def forget(id: String): Unit = synchronized { store = store.cleared(id) }

  /** The conversations a close of `tag` takes away forgotten, and their notifications taken away. */
  def closed(notify: NotificationManager, tag: String): Unit = {
    val tags = synchronized {
      val ids = store.closing(tag)
      val shown = ids.flatMap(store.tagOf)
      store = ids.foldLeft(store)((s, i) => s.cleared(i))
      shown
    }
    tags.filter(_ != tag).foreach { t =>
      notify.cancel(t, 0)
      NoticeSets.left(t, 0)
    }
    // one shown before this process began, closed by its conversation's id
    active(notify, tag).foreach { s =>
      notify.cancel(s.getTag, s.getId)
      NoticeSets.left(Option(s.getTag).getOrElse(""), s.getId)
    }
  }

  /** Every conversation's messages forgotten, their notifications taken away already (`PushAccess.closeAll`). */
  def forget(): Unit = synchronized { store = ConversationStore() }

  /** The shortcuts of every conversation gone from Android (`PushAccess.signedOut`), those it keeps as the share sheet
    * and its own conversation lists show them too (dynamic, long-lived and cached). One the person pinned on their home
    * screen only they can remove: its name, face and person are made the app's own, and it is disabled, until a message
    * of that conversation pushes it anew. */
  def unlisted(context: Context): Unit = if (Build.VERSION.SDK_INT >= 30) try {
    val shortcuts = context.getSystemService(classOf[ShortcutManager])
    val ours = shortcuts.getShortcuts(ShortcutManager.FLAG_MATCH_DYNAMIC | ShortcutManager.FLAG_MATCH_CACHED |
      ShortcutManager.FLAG_MATCH_PINNED).asScala.toList.filter(_.getId.startsWith(prefix))
    val pinned = ours.filter(_.isPinned).map(_.getId)
    if (pinned.nonEmpty) try {
      val name = appName(context)
      val launch = Option(context.getPackageManager.getLaunchIntentForPackage(context.getPackageName))
        .getOrElse(new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName))
      val renamed = shortcuts.updateShortcuts(pinned.map(id => new ShortcutInfo.Builder(context, id)
        .setShortLabel(name).setLongLabel(name).setIntent(launch).setPersons(Array.empty[Person])
        .setIcon(Icon.createWithResource(context, NoticeIcon.of(context))).build()).asJava)
      // (Android lets an app change them only so often while it is not in front)
      if (!renamed) Platform.log("push: pinned conversations disabled, their names left as they were")
      shortcuts.disableShortcuts(pinned.asJava)
    }
    catch { case t: Throwable => Platform.logError("push: pinned conversations not made the app's own", t) }
    if (ours.nonEmpty) shortcuts.removeLongLivedShortcuts(ours.map(_.getId).asJava)
  }
  catch { case t: Throwable => Platform.logError("push: conversations' shortcuts not removed", t) }

  /** What is known of conversation `id` before its next message: its lines where Android still shows it (rebuilt from
    * the notification where the process is new), taken away where it is shown under another tag; forgotten where the
    * person no longer sees it. */
  private def previous(notify: NotificationManager, id: String, tag: String, at: Int): ConversationStore =
    active(notify, id) match {
      case None => store.cleared(id)
      case Some(shown) =>
        if (Option(shown.getTag).getOrElse("") != tag || shown.getId != at) notify.cancel(shown.getTag, shown.getId)
        if (store.of(id).nonEmpty) store
        else store.rebuilt(id, tag, Option(shown.getNotification.extras.getStringArray(linesExtra)).toVector
          .flatMap(_.toVector).flatMap(ConversationLine.decoded))
    }

  /** Whether Android shows a notification for conversation `id`, under whatever tag. */
  def shows(notify: NotificationManager, id: String): Boolean = active(notify, id).nonEmpty

  /** The notification Android shows for conversation `id`, where it shows one. */
  private def active(notify: NotificationManager, id: String): Option[StatusBarNotification] = try {
    notify.getActiveNotifications.toList.filter(s => s.getNotification.extras.getString(idExtra) == id)
      .sortBy(s => -s.getPostTime).headOption
  }
  catch { case t: Throwable =>
    Platform.logError("push: conversation " + id + " not read", t)
    None
  }

  /** The sender of `line` as a person: their name, and their picture, else the notice's icon, else their initial. */
  private def person(context: Context, line: ConversationLine, icon: Option[MaterialIcon], color: Option[Color]): Person = {
    val made = new Person.Builder().setName(line.sender).setKey(if (line.picture.nonEmpty) line.picture else line.sender)
    picture(context, Some(line.picture).filter(_.nonEmpty), icon, color, line.sender)
      .foreach(b => made.setIcon(Icon.createWithBitmap(b)))
    made.build()
  }

  private def picture(context: Context, url: Option[String], icon: Option[MaterialIcon], color: Option[Color],
                      name: String): Option[Bitmap] =
    NoticeIcon.large(context, LargeIcon.person(url, icon, color, name))

  /** Conversation `c`'s long-lived sharing shortcut pushed (Android 11 and later): named `label`, with its picture (or
    * a one-to-one conversation's sender's), the sender of a one-to-one conversation as its person, opening the app at
    * `path`. The oldest conversations' shortcuts make room for it where the app has as many as it may, and it goes
    * behind the app's own (`ShortcutBudget`), none of which it takes the place of. */
  private def shortcut(context: Context, c: PushConversation, lines: Vector[ConversationLine], label: String,
                       tag: String, path: Option[String], icon: Option[MaterialIcon], color: Option[Color],
                       letting: (() => Unit) => Boolean): Unit =
    if (Build.VERSION.SDK_INT >= 30) try {
      val shortcuts = context.getSystemService(classOf[ShortcutManager])
      val id = PushConversation.shortcutId(c.id)
      val launch = Option(context.getPackageManager.getLaunchIntentForPackage(context.getPackageName))
        .getOrElse(new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra("everyui.push", true).putExtra("everyui.push.tag", tag)
      LaunchSeal.seal(context, launch)
      path.foreach(p => launch.putExtra("path", p))
      val face = c.shownPicture.orElse(if (c.isGroup) None else c.shownSender)
      val info = new ShortcutInfo.Builder(context, id)
        .setShortLabel(label)
        .setLongLabel(label)
        .setIcon(picture(context, face, icon, color, label).map(b => Icon.createWithAdaptiveBitmap(padded(b)))
          .getOrElse(Icon.createWithResource(context, NoticeIcon.of(context))))
        .setIntent(launch)
        .setLongLived(true)
        .setLocusId(new LocusId(c.id))
        .setCategories(Set(ShortcutInfo.SHORTCUT_CATEGORY_CONVERSATION).asJava)
      if (!c.isGroup) lines.filter(!_.me).lastOption.foreach(l => info.setPerson(person(context, l, icon, color)))
      letting { () =>
        AppShortcuts.held {
          val dynamic = AppShortcuts.dynamic(shortcuts)
          val apps = ShortcutBudget.apps(dynamic)
          val room = ShortcutBudget.conversations(AppShortcuts.free(shortcuts, dynamic), dynamic)
          // (a push into a full list takes the last of it away, which may be the app's)
          if (apps > 0 && room <= 0) Platform.log("push: no room for conversation " + c.id + "'s shortcut")
          else {
            val evicted = ConversationStore.evicting(dynamic.filter((d, _) => d.startsWith(prefix)).toList, id, room)
            if (evicted.nonEmpty) shortcuts.removeDynamicShortcuts(evicted.asJava)
            // first of the conversations', as it is first of all where the app has none of its own
            if (apps > 0) info.setRank(apps)
            shortcuts.pushDynamicShortcut(info.build())
          }
        }
      }
    }
    catch { case t: Throwable => Platform.logError("push: conversation " + c.id + "'s shortcut not pushed", t) }

  /** `face` in the middle of an adaptive icon's 108 dp, its 72 dp shown: what a launcher or the shade masks to a circle
    * shows it whole. */
  def padded(face: Bitmap): Bitmap = {
    val side = math.round(face.getWidth * 1.5f)
    val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    new android.graphics.Canvas(out).drawBitmap(face, (side - face.getWidth) / 2f, (side - face.getHeight) / 2f, null)
    out
  }

  private def appName(context: Context): String =
    context.getPackageManager.getApplicationLabel(context.getApplicationInfo).toString
}
