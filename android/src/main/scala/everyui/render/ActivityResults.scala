package everyui.render

import android.content.{ActivityNotFoundException, Intent}
import scala.collection.mutable

/** An activity started for its answer by code outside the backend's own (an optional module's: Health Connect's
  * permission screen), each request under a code of its own so any number may wait at once, and answered through the
  * activity's result (`EveryUIActivity.onActivityResult` hands each to [[answered]]). Started and answered on the
  * thread that draws. */
object ActivityResults {
  // clear of the backend's own codes (Permissions' from 7100, FileAccess's 7300 and 7301)
  private val first = 17000
  private val span = 1000
  private val waiting = mutable.Map.empty[Int, (Int, Intent) => Unit]
  private var next = 0

  /** `intent` started from the activity, and `answer` told its result code and data as it comes back; false, and
    * nothing told, where there is no activity or nothing handles the intent. */
  def start(intent: Intent)(answer: (Int, Intent) => Unit): Boolean =
    if (Host.activity == null) false
    else {
      val code = first + next
      next = (next + 1) % span
      waiting(code) = answer
      try {
        Host.activity.startActivityForResult(intent, code)
        true
      }
      catch {
        case t: ActivityNotFoundException =>
          waiting.remove(code)
          Platform.logError("ActivityResults: nothing handles " + intent.getAction, t)
          false
      }
    }

  /** The activity's result for `code`, told to whoever started it here; whether it was one of these. */
  def answered(code: Int, result: Int, data: Intent): Boolean = waiting.remove(code) match {
    case Some(answer) =>
      answer(result, data)
      true
    case None => false
  }
}
