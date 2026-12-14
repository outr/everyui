package everyui.render

import android.graphics.Bitmap

/** A picture inside a notification as it came (`NoticeImages`): decoded at the size it is shown (`bitmap`), and kept
  * as the file `file` of type `mimeType` for the shade to read, where it could be written (None: shown as a big picture
  * only, not inside a conversation's message). */
private[render] case class FetchedImage(bitmap: Bitmap, file: Option[String], mimeType: String)
