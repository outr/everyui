package everyui.app

import everyui.async.Task
import everyui.component.TextView
import everyui.render.Platform
import everyui.share.ShareTarget
import everyui.ui

/** What the app was opened to be shared (`ShareTarget.received`), shown and printed, then asked for again (a share is
  * read once). The web's share target check opens it as a POST share and a GET share would (a page in the app's
  * scope sends a form to the target's action, or opens it with the words in its address):
  *
  *   [ui] share title=Notes text=Read this url=https://example.com/a files=a.txt:text/plain:5:hello,b.png:image/png:3
  *   [ui] share again=none
  */
object ShareDemo {
  def run(): Unit = {
    val words = new TextView
    words.position.left @= 40.0
    words.position.top @= 40.0
    words.content @= "Waiting for a share"
    ui.children += words
    ShareTarget.received.flatMap {
      case None => Task.pure("none")
      case Some(s) =>
        s.files.foldLeft(Task.pure(List.empty[String])) { (read, f) =>
          read.flatMap(before => f.bytes.map(b => before :+ (List(f.name, f.mime, f.size.toString) ++
            (if (f.mime.startsWith("text/")) List(b.map(_.toChar).mkString) else List(b.length.toString))).mkString(":")))
        }.map { files =>
          "title=" + s.title.getOrElse("-") + " text=" + s.text.getOrElse("-") + " url=" + s.url.getOrElse("-") +
            " files=" + files.mkString(",")
        }
    }.map { said =>
      words.content @= said
      Platform.log("share " + said)
      ShareTarget.received.map(again => Platform.log("share again=" + again.fold("none")(_ => "some"))).start()
    }.start()
  }
}
