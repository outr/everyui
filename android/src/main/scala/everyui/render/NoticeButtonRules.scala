package everyui.render

import everyui.push.NoticeTap

/** The plain rules of what tells one press on a notice from another (`NoticeButtons`, `NoticeViews`), apart from
  * Android's classes so that they are checked on the JVM (NoticeButtonSpec). Android tells PendingIntents apart by a
  * code (and from 10 an identifier), never by what they carry, and one asked for again with the same code has what it
  * carries written over: a notice drawn again in place with another button where one was would have the press the
  * person made on the first do what the second does. So what a press does is part of its code: the same press keeps its
  * intent from one drawing to the next, and another has its own. */
private[render] object NoticeButtonRules {
  /** What `tap` does, for whoever's mark is `mark` (`Push.onlyFor`), as words no other tap has. */
  def said(tap: NoticeTap, mark: String): String = tap match {
    case NoticeTap.OpenApp(path) => joined(List("open", mark, path))
    case NoticeTap.RunAction(name, args) =>
      joined(List("run", mark, name) ++ args.toList.sorted.flatMap((k, v) => List(k, v)))
  }

  /** What a button that does `tap` says: `how` it is pressed (typed into, or opening the app to be unlocked, and where),
    * and whether the notice stays (`stays`). */
  def said(tap: NoticeTap, how: String, stays: Boolean, mark: String): String =
    joined(List(how, if (stays) "stays" else "goes", said(tap, mark)))

  /** The identifier of button `n` of the notification `key`, which does `said`: no other's, of any notice. */
  def identifier(key: String, n: Int, said: String): String =
    "everyui.notice.button:" + n.toString + ":" + joined(List(key, said))

  // each with its length before it, so that no two lists of words are the same joined
  private def joined(words: List[String]): String = words.map(w => w.length.toString + ":" + w).mkString
}
