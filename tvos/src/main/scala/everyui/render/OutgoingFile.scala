package everyui.render

import everyui.async.Task
import everyui.file.{FileSink, SaveResult}
import everyui.tvos.{uiFileAppend, uiFileDiscard, uiFileExport, uiFileFetch, uiFileMake}

/** A file on its way to the person (`Files.save` and its kin) on an iPhone or an iPad: written in the app's temporary
  * directory as its bytes come, then handed to the system's sheet (`hand`), which copies it where they choose. The app's
  * own copy is gone once it is saved, cancelled or failed. */
private[render] class OutgoingFile(name: String) extends FileSink {
  private val address: String = uiFileMake(name)
  private var broken: Boolean = address.isEmpty

  def write(bytes: Array[Byte]): Task[Boolean] =
    if (broken) Task.pure(false)
    else Task.async[Boolean](told => uiFileAppend(address, bytes, (in: Boolean) => {
      if (!in) broken = true
      told(in)
    }))

  /** What `url` holds, in place of what was written. */
  def fetch(url: String, done: SaveResult => Unit): Unit =
    if (broken) fail(OutgoingFile.unwritten, done)
    else uiFileFetch(url, address, (why: String) => if (why.isEmpty) hand(done) else fail(why, done))

  /** To the sheet, where all of it was written. */
  def hand(done: SaveResult => Unit): Unit =
    if (broken) fail(OutgoingFile.unwritten, done)
    else uiFileExport(address, (status: Int, words: String) => done(
      if (status == 0) SaveResult.Saved(Some(words))
      else if (status == 1) SaveResult.Cancelled
      else SaveResult.SaveFailed(words)))

  /** Never shown to the person: deleted, `done` told why. */
  def fail(why: String, done: SaveResult => Unit): Unit = {
    if (address.nonEmpty) uiFileDiscard(address)
    done(SaveResult.SaveFailed(why))
  }
}

private[render] object OutgoingFile {
  val unwritten: String = "The file could not be written"
}
