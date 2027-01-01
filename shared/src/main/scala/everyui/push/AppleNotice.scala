package everyui.push

/** How a push and a notice of the app's own are shown on an iPhone or an iPad, and how what iOS hands back is read: the
  * plain rules, apart from anything of Apple's, so that they are checked on the JVM (AppleNoticeSpec). The Swift runtime
  * (swift/runtime/NoticeRuntime.swift) takes a `look` and shows it, and keeps the notification's keys on it, which come
  * back with a press on it; a remote push's payload comes as its keys, all text, and what its `aps` says under names of
  * their own ("aps.alert", "aps.title", "aps.body", "aps.thread"). */
private[everyui] object AppleNotice {
  /** On one the app showed itself: "push" (`Push.show`, a data push it worded) or "notice" (`Platform.showNotice`). */
  val ownKey: String = "everyui.own"
  /** What a notice of the app's own is known by in the process that showed it, for its `onClick`. */
  val clickKey: String = "everyui.click"
  /** Where the press or the button started the app (`PushAction.launched`). */
  val launchedKey: String = "everyui.launched"
  private val tapKey = "everyui.tap"
  private val staysKey = "everyui.stays"

  // --- what the runtime hands over -----------------------------------------------------------------------------------

  /** Keys and values from a list of them, each name before its value. */
  def pairs(said: List[String]): Map[String, String] = {
    var all = Map.empty[String, String]
    var left = said
    while (left.nonEmpty && left.tail.nonEmpty) {
      all = all + (left.head -> left.tail.head)
      left = left.tail.tail
    }
    all
  }

  /** `fields` as such a list. */
  def flat(fields: Map[String, String]): List[String] = fields.toList.flatMap(f => List(f._1, f._2))

  /** Whether iOS shows the push itself: it has an alert. */
  def shownBySystem(said: Map[String, String]): Boolean = said.getOrElse("aps.alert", "") == "true"

  /** The push's own keys, as the server sent them to every platform: with its alert's title and body where it says none
    * itself, and its thread as its group, and none of what is Apple's or EveryUI's on this device alone. */
  def sent(said: Map[String, String]): Map[String, String] = {
    val own = said.filter(f => !f._1.startsWith("aps.") && !f._1.startsWith("everyui."))
    // (a conversation's thread is no group of the app's naming)
    val thread = if (own.contains("noticeConversation")) Nil else List("group" -> "aps.thread")
    val filled = (List("title" -> "aps.title", "body" -> "aps.body") ++ thread)
      .filter(k => own.getOrElse(k._1, "").isEmpty && said.getOrElse(k._2, "").nonEmpty)
      .map(k => k._1 -> said(k._2))
    own ++ filled
  }

  // --- how one is shown ----------------------------------------------------------------------------------------------

  /** How `message` is shown. Its title is its sender where it is a conversation's, with the conversation's name under it
    * where that is another; its thread, which iOS stacks by, its group, else its conversation; its picture the one
    * inside the message, else the one beside it, else its sender's face, as iOS shows one. It is `quiet` (in the list,
    * with no banner and no sound) where it is silent or its channel is, and where one with its tag stands and it does not
    * say `renotify`; a conversation's sounds at each message. `sentPicture` and `hidden` are the words of a message with
    * a picture alone, and of one whose own words a locked screen is not to show. */
  def look(message: PushMessage, quiet: Boolean, sentPicture: String, hidden: String): Map[String, String] = {
    val body = if (message.body.isEmpty && message.picture.nonEmpty) sentPicture else message.shownBody
    val importance = message.channel.map(_.importance).getOrElse(NoticeImportance.Default)
    val replaces = message.conversation.isEmpty && message.shownTag.nonEmpty
    val picture = message.fetchedImage.map(_.url).orElse(message.noticePicture.filter(PushMessage.pictured))
    words(message.shownTitle, body, message.conversation) ++ having(List(
      "thread" -> message.group.orElse(message.conversation.map(_.id)).getOrElse(""),
      "picture" -> picture.orElse(face(message.conversation)).getOrElse(""),
      "buttons" -> buttons(message.actions),
      "hidden" -> covered(message.visibility, hidden),
      "onlyIfShowing" -> yes(message.onlyIfShowing),
      "once" -> yes((replaces || message.onlyIfShowing) && !message.renotify),
      "quiet" -> yes(quiet || message.silent || hushed(importance)),
      "urgent" -> yes(loud(importance))))
  }

  /** How a notice of the app's own is shown, as `look` has a push; its buttons are its actions, each by its place. */
  def look(notice: Notice, hidden: String): Map[String, String] = {
    val importance = notice.channel.map(_.importance).getOrElse(notice.importance)
    val picture = if (PushMessage.pictured(notice.icon)) Some(notice.icon) else face(notice.conversation)
    words(notice.title, notice.body, notice.conversation) ++ having(List(
      "thread" -> notice.group.orElse(notice.conversation.map(_.id)).getOrElse(""),
      "picture" -> picture.getOrElse(""),
      "buttons" -> buttons(notice.shownActions.zipWithIndex.map(a => button(a._1, a._2))),
      "hidden" -> covered(notice.visibility, hidden),
      "onlyIfShowing" -> yes(notice.onlyIfShowing),
      "once" -> yes(notice.alertOnce || notice.onlyIfShowing),
      "quiet" -> yes(hushed(importance)),
      "urgent" -> yes(loud(importance)),
      "dismissal" -> yes(notice.tellsDismissal && notice.tag.nonEmpty)))
  }

  /** What is kept on a push the app shows itself: the keys a server would have sent, so that a press on it is read as one
    * on the server's own. */
  def kept(message: PushMessage): Map[String, String] =
    (message.fields ++ message.shownTag.map(t => "tag" -> t).toList) + (ownKey -> "push")

  /** What is kept on a notice of the app's own: its tag, whom it is for (`mark`), what a press on it and on each of its
    * buttons does, and, where that opens the app at a path, the path, which the runtime starts the app at by itself. */
  def kept(notice: Notice, click: String, mark: String): Map[String, String] = {
    val actions = notice.shownActions.zipWithIndex.toList
    val path = notice.tap match {
      case Some(NoticeTap.OpenApp(p)) => p
      case _ => ""
    }
    having(List(ownKey -> "notice", clickKey -> click, "tag" -> notice.tag, "path" -> path, PushMessage.onlyForKey -> mark,
      tapKey -> notice.tap.map(t => written(t)).getOrElse(""))) ++
      actions.map(a => (tapKey + "." + a._2.toString) -> written(a._1.tap)) ++
      actions.filter(a => a._1.stays).map(a => (staysKey + "." + a._2.toString) -> "true") ++
      notice.timeoutAfter.map(t => NoticeTime.fields(t)).getOrElse(Map.empty[String, String])
  }

  // --- what a press on a notice of the app's own does ----------------------------------------------------------------

  /** What a press on the notice itself does, where it is to work with the app closed too (`Notice.tap`). */
  def tap(said: Map[String, String]): Option[NoticeTap] = said.get(tapKey).flatMap(read)

  /** What its button `id` does. */
  def tap(said: Map[String, String], id: String): Option[NoticeTap] = said.get(tapKey + "." + id).flatMap(read)

  /** Whether the notice stands on once its button `id` is pressed (`NoticeAction.stays`). */
  def stays(said: Map[String, String], id: String): Boolean = said.getOrElse(staysKey + "." + id, "") == "true"

  /** `tap` as text: a JSON array of what it does and its words. */
  def written(tap: NoticeTap): String = (tap match {
    case NoticeTap.OpenApp(path) => List("open", path)
    case NoticeTap.RunAction(name, args) => List("run", name) ++ flat(args)
  }).map(w => PushJson.quote(w)).mkString("[", ",", "]")

  /** The tap `written` wrote, None for any other text. */
  def read(text: String): Option[NoticeTap] = PushJson.parse(text) match {
    case Some(items: Vector[?]) =>
      val said = items.toList.map(i => i.toString)
      if (said.length == 2 && said.head == "open") Some(NoticeTap.OpenApp(said(1)))
      else if (said.length >= 2 && said.head == "run") Some(NoticeTap.RunAction(said(1), pairs(said.drop(2))))
      else None
    case _ => None
  }

  // -------------------------------------------------------------------------------------------------------------------

  private def words(title: String, body: String, conversation: Option[PushConversation]): Map[String, String] =
    conversation match {
      case Some(c) =>
        val from = c.sender(title)
        having(List("title" -> from, "subtitle" -> (if (c.title == from) "" else c.title), "body" -> body))
      case None => having(List("title" -> title, "body" -> body))
    }

  // the sender's face, else the conversation's picture
  private def face(conversation: Option[PushConversation]): Option[String] =
    conversation.flatMap(c => c.shownSender.orElse(c.shownPicture))

  private def buttons(actions: Vector[PushButton]): String =
    if (actions.isEmpty) "" else PushButton.json(actions.take(PushButton.most))

  // a notice's action as a push's button: one that runs, runs in the background
  private def button(action: NoticeAction, at: Int): PushButton = {
    val runs = action.tap match {
      case NoticeTap.RunAction(_, _) => true
      case NoticeTap.OpenApp(_) => false
    }
    PushButton(at.toString, action.label, background = runs, input = action.takesText, hint = action.hint,
      requiresUnlock = action.requiresUnlock)
  }

  // what a locked screen says in place of the words, where the person hides them: iOS has no way to hide one
  // notification's alone. "" leaves it to the system
  private def covered(visibility: Option[NoticeVisibility], hidden: String): String = visibility match {
    case Some(NoticeVisibility.PrivateNotice(title, body)) =>
      val said = List(title, body).flatten.filter(_.nonEmpty).mkString(": ")
      if (said.isEmpty) hidden else said
    case Some(NoticeVisibility.SecretNotice) => hidden
    case _ => ""
  }

  private def hushed(importance: NoticeImportance): Boolean =
    importance == NoticeImportance.Min || importance == NoticeImportance.Low

  private def loud(importance: NoticeImportance): Boolean =
    importance == NoticeImportance.High || importance == NoticeImportance.Urgent

  private def yes(is: Boolean): String = if (is) "true" else ""

  private def having(fields: List[(String, String)]): Map[String, String] = fields.filter(f => f._2.nonEmpty).toMap
}
