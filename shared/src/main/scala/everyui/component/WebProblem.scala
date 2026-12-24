package everyui.component

/** Why a WebView shows nothing of what it was given (`WebView.problem`): said in the view itself, where it has an
  * engine to say it with. */
sealed trait WebProblem {
  /** The words the view says, in the person's language. */
  def words: String
}

object WebProblem {
  /** A sound or a video of `contentType` the engine here cannot play (`Platform.canPlay(contentType, PlayIn.WebView)`):
    * an H.264 or AAC file in Qt's web engine as the bundle ships it, a WebM in Safari's. A player of the app's own may
    * (`PlayIn.VideoView`). */
  case class CannotPlay(contentType: String) extends WebProblem {
    def words: String = everyui.i18n.Words("media.cannotPlay")
  }

  /** What `source` holds is `bytes` long, more than `WebView.largestSource` lets a view take (`limit`): a `Files.source`
    * by its size (`Files.sizeOf`), a `data:` address by its length. Refused before the engine is given it, the same on
    * every platform, rather than risk the memory it would take. (0.1.94) */
  case class TooLarge(bytes: Long, limit: Long) extends WebProblem {
    def words: String = everyui.i18n.Words("media.tooLarge")
  }

  /** The page was to be shown in a profile of its own (`WebView.fresh`), and cannot be here: `why` (`WebView.whyNotFresh`,
    * or what the engine said as it was asked), in English, for a log. It is not shown in the profile the app's other pages
    * share instead. (0.1.111) */
  case class NotFresh(why: String) extends WebProblem {
    def words: String = everyui.i18n.Words("web.notFresh")
  }
}
