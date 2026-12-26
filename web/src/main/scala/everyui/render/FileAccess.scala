package everyui.render

import everyui.async.Task
import everyui.file.{DropPoint, FileDrop, FileTypes, PickedFile, SaveResult}
import org.scalajs.dom
import org.scalajs.dom.html

import scala.scalajs.js
import scala.scalajs.js.typedarray.*

/** Files from the person (`everyui.file.Files`): the browser's file input for a pick, and the page's drag and drop.
  * A picture's `preview` is an object URL for the file itself, which the page keeps while it is open. A save goes to
  * the File System Access API's save picker where the browser has one (Chromium's), and otherwise to its downloads. */
object FileAccess {
  def pickable(): Boolean = true

  def droppable(): Boolean = true

  /** Answers, with nothing, a pick no answer has come to. */
  private var unanswered: Option[() => Unit] = None

  /** A hidden `<input type=file>` clicked, here and now, since a browser opens its picker only from a press it is still
    * handling: its `change` answers with what was chosen, its `cancel` with nothing. A browser from before that event
    * (Safari 16.3, Chrome 112, Firefox 90 and earlier) says nothing of a pick put away, and nothing tells it from one
    * still being fetched (a photo from iCloud), so there it is answered, with nothing, as the next pick opens. Safari on
    * an iPhone hands a photo from the library over as JPEG where `types` does not name HEIC. */
  def pick(types: List[String], multiple: Boolean, done: List[PickedFile] => Unit): Unit = {
    unanswered.foreach(put => put())
    val input = dom.document.createElement("input").asInstanceOf[html.Input]
    input.`type` = "file"
    if (types.nonEmpty) input.accept = types.mkString(",")
    input.multiple = multiple
    input.style.display = "none"
    var answered = false
    def answer(files: List[PickedFile]): Unit = if (!answered) {
      answered = true
      unanswered = None
      if (input.parentNode != null) input.parentNode.removeChild(input)
      done(files)
    }
    input.addEventListener("change", (_: dom.Event) => answer(list(input.files)))
    input.addEventListener("cancel", (_: dom.Event) => answer(Nil))
    dom.document.body.appendChild(input)
    unanswered = Some(() => answer(Nil))
    input.click()
  }

  /** Files dragged over the node from outside the page. Anything else dragged (words, a link, a list's own rows) is
    * not a drop here. Once a page has somewhere to drop files, a file let go anywhere else is kept from the browser,
    * which would otherwise leave the app to show it. Where they are is read off each event, in the node's own
    * coordinates (the page's pixels over the size the app is drawn at). */
  def onDrop(node: RenderNode, over: Option[DropPoint] => Unit, dropped: FileDrop => Unit): Unit = {
    guard()
    val el = node.el
    // entering a child is leaving the parent to the browser: counted, so the hover ends only when the drag has left
    var depth = 0
    def at(e: dom.DragEvent): DropPoint = {
      val box = el.getBoundingClientRect()
      val scale = RenderNode.heardAt(e)
      DropPoint((e.clientX - box.left) / scale, (e.clientY - box.top) / scale)
    }
    // (each child entered says where too: a browser need not fire dragover as the files cross into another element)
    el.addEventListener("dragenter", (e: dom.DragEvent) => if (carriesFiles(e)) {
      e.preventDefault()
      depth += 1
      over(Some(at(e)))
    })
    el.addEventListener("dragover", (e: dom.DragEvent) => if (carriesFiles(e)) {
      e.preventDefault()
      e.dataTransfer.dropEffect = dom.DataTransferDropEffectKind.copy
      if (depth > 0) over(Some(at(e)))
    })
    el.addEventListener("dragleave", (e: dom.DragEvent) => if (carriesFiles(e)) {
      depth -= 1
      if (depth <= 0) {
        depth = 0
        over(None)
      }
    })
    el.addEventListener("drop", (e: dom.DragEvent) => if (carriesFiles(e)) {
      e.preventDefault()
      e.stopPropagation()
      depth = 0
      val point = at(e)
      over(None)
      dropped(FileDrop(list(e.dataTransfer.files), point))
    })
  }

  /** Done with a picked file's `preview`, or a `source`: its object URL let go, and what it held with it. */
  def release(preview: String): Unit = if (preview.startsWith("blob:")) dom.URL.revokeObjectURL(preview)

  /** `bytes` as an object URL (`blob:`) of type `mime`, however large, held until `release`: the browser's own memory,
    * whether or not `inMemory` asks. */
  def source(bytes: Array[Byte], mime: String, inMemory: Boolean = false): String =
    dom.URL.createObjectURL(blobOf(bytes, mime))

  private var guarded = false

  private def guard(): Unit = if (!guarded) {
    guarded = true
    dom.document.addEventListener("dragover", (e: dom.DragEvent) => if (carriesFiles(e)) e.preventDefault())
    dom.document.addEventListener("drop", (e: dom.DragEvent) => if (carriesFiles(e)) e.preventDefault())
  }

  private def carriesFiles(e: dom.DragEvent): Boolean = e.dataTransfer != null && {
    val types = e.dataTransfer.types
    (0 until types.length).exists(i => types(i) == "Files")
  }

  private def list(files: dom.FileList): List[PickedFile] =
    if (files == null) Nil else (0 until files.length).toList.map(i => picked(files(i)))

  private[render] def picked(f: dom.File): PickedFile = {
    val mime = if (f.`type`.isEmpty) FileTypes.of(f.name) else f.`type`
    val bytes = Task.async[Array[Byte]] { done =>
      f.asInstanceOf[js.Dynamic].arrayBuffer().asInstanceOf[js.Promise[ArrayBuffer]]
        .`then`[Unit]((b: ArrayBuffer) => done(new Int8Array(b).toArray))
      ()
    }
    // a piece is the Blob's slice, the browser reading only those bytes of the file (`slice` takes doubles: past
    // 2 GB an Int would not do)
    val pieces = (offset: Long, length: Int) => Task.async[Array[Byte]] { done =>
      f.asInstanceOf[js.Dynamic].slice(offset.toDouble, offset.toDouble + length.toDouble).arrayBuffer()
        .asInstanceOf[js.Promise[ArrayBuffer]].`then`[Unit]((b: ArrayBuffer) => done(new Int8Array(b).toArray))
      ()
    }
    val preview = if (mime.startsWith("image/")) Some(dom.URL.createObjectURL(f)) else None
    PickedFile(f.name, f.size.toLong, mime, bytes, preview, Some(pieces))
  }

  def savable(): Boolean = true

  /** The bytes as a Blob: written to the file the picker chose, or downloaded. */
  def save(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit = {
    val blob = blobOf(bytes, mime)
    toPicked(name, mime, () => download(objectUrl(blob), name, done), done)(file => written(file, blob))
  }

  /** The bytes as a Blob, downloaded straight into the browser's downloads, without its save picker. */
  def download(bytes: Array[Byte], name: String, mime: String, done: SaveResult => Unit): Unit =
    download(objectUrl(blobOf(bytes, mime)), name, done)

  /** Fetched into the file the picker chose, as it arrives; without a picker, the browser downloads it itself. */
  def saveUrl(url: String, name: String, mime: String, done: SaveResult => Unit): Unit =
    toPicked(name, mime, () => download(url, name, done), done)(file => dom.fetch(url).`then`[Any] { (r: dom.Response) =>
      if (!r.ok) js.Promise.reject(r.status.toString + " " + r.statusText)
      else r.body.asInstanceOf[js.Dynamic].pipeTo(file).asInstanceOf[js.Promise[Any]]
    })

  /** The picker first, while the click that asked is still fresh; then the bytes made and written into the file chosen.
    * Without a picker they are made first, and downloaded. */
  def saveLater(name: String, mime: String, bytes: Task[Either[String, Array[Byte]]], done: SaveResult => Unit): Unit = {
    val downloaded = () => bytes.map {
      case Right(made) => download(objectUrl(blobOf(made, mime)), name, done)
      case Left(why) => done(SaveResult.SaveFailed(why))
    }.start()
    toPicked(name, mime, downloaded, done) { file =>
      new js.Promise[Array[Byte]]((resolve, reject) => bytes.map {
        case Right(made) => resolve(made)
        case Left(why) => reject(why)
      }.start()).`then`[Any]((made: Array[Byte]) => written(file, blobOf(made, mime)))
    }
  }

  /** The picker first, while the click that asked is still fresh; then each piece written into the file chosen as it
    * comes, the next asked for once it is in. Without a picker the browser keeps the pieces (a Blob's parts, which it
    * may keep on disk) and downloads them once `write` is done. */
  def saveStream(name: String, mime: String, write: everyui.file.FileSink => Task[Either[String, Unit]],
                 done: SaveResult => Unit): Unit = {
    val downloaded = () => {
      val parts = js.Array[dom.BlobPart]()
      val kept = new everyui.file.FileSink {
        def write(bytes: Array[Byte]): Task[Boolean] = Task {
          parts.push(bytes.toTypedArray.buffer.asInstanceOf[dom.BlobPart])
          true
        }
      }
      write(kept).map {
        case Right(_) => download(objectUrl(new dom.Blob(parts, new dom.BlobPropertyBag { `type` = mime })), name, done)
        case Left(why) => done(SaveResult.SaveFailed(why))
      }.start()
    }
    toPicked(name, mime, downloaded, done) { file =>
      var broken = false
      val sink = new everyui.file.FileSink {
        def write(bytes: Array[Byte]): Task[Boolean] = if (broken) Task.pure(false) else Task.async[Boolean](told =>
          file.write(bytes.toTypedArray).asInstanceOf[js.Promise[Any]].`then`[Unit]((_: Any) => told(true))
            .`catch`[Unit] { (_: Any) =>
              broken = true
              told(false)
            })
      }
      new js.Promise[Any]((resolve, reject) => write(sink).map {
        case Right(_) if !broken => resolve(())
        case Right(_) => reject("The file could not be written")
        case Left(why) => reject(why)
      }.start()).`then`[Any]((_: Any) => file.close().asInstanceOf[js.Promise[Any]])
    }
  }

  private def blobOf(bytes: Array[Byte], mime: String): dom.Blob =
    new dom.Blob(js.Array(bytes.toTypedArray.buffer), new dom.BlobPropertyBag { `type` = mime })

  /** `blob` written into the file chosen, which is then closed. */
  private def written(file: js.Dynamic, blob: dom.Blob): js.Promise[Any] =
    file.write(blob).asInstanceOf[js.Promise[Any]].`then`[Any]((_: Any) => file.close().asInstanceOf[js.Promise[Any]])

  /** An object URL for `blob`, kept until the browser has started its download from it. */
  private def objectUrl(blob: dom.Blob): String = {
    val url = dom.URL.createObjectURL(blob)
    dom.window.setTimeout(() => dom.URL.revokeObjectURL(url), 60000)
    url
  }

  /** `href` downloaded as `name`, which the browser says no more about. */
  private def download(href: String, name: String, done: SaveResult => Unit): Unit = {
    val a = dom.document.createElement("a").asInstanceOf[html.Anchor]
    a.href = href
    a.setAttribute("download", name)
    a.style.display = "none"
    dom.document.body.appendChild(a)
    a.click()
    dom.document.body.removeChild(a)
    done(SaveResult.Saved(None))
  }

  /** The save picker, suggesting `name`, and `write` into the file chosen (which closes it). Without a picker, or
    * where it may not open now (no click to open it from, a type it will not take), `download` instead. */
  private def toPicked(name: String, mime: String, download: () => Unit, done: SaveResult => Unit)
                      (write: js.Dynamic => js.Promise[Any]): Unit = {
    val window = dom.window.asInstanceOf[js.Dynamic]
    if (js.typeOf(window.showSaveFilePicker) != "function") download()
    else {
      val options = js.Dynamic.literal(suggestedName = name)
      val extension = FileTypes.extension(name)
      if (extension.nonEmpty && mime.contains("/"))
        options.types = js.Array(js.Dynamic.literal(accept = js.Dictionary(mime -> js.Array("." + extension))))
      var chosen: Option[js.Dynamic] = None
      var writing: Option[js.Dynamic] = None
      window.showSaveFilePicker(options).asInstanceOf[js.Promise[js.Dynamic]]
        .`then`[js.Dynamic] { (handle: js.Dynamic) =>
          chosen = Some(handle)
          handle.createWritable().asInstanceOf[js.Promise[js.Dynamic]]
        }
        .`then`[Any] { (file: js.Dynamic) =>
          writing = Some(file)
          write(file)
        }
        .`then`[Unit]((_: Any) => done(SaveResult.Saved(chosen.map(h => String.valueOf(h.name)))))
        .`catch`[Unit] { (e: Any) =>
          val kind = WebErrors.name(e)
          // what was written so far is let go: the file keeps what it had
          writing.foreach(w => w.abort())
          if (chosen.isEmpty && kind == "AbortError") done(SaveResult.Cancelled)
          else if (chosen.isEmpty && (kind == "SecurityError" || kind == "NotAllowedError" || kind == "TypeError")) download()
          else done(SaveResult.SaveFailed(WebErrors.message(e)))
        }
    }
  }
}
