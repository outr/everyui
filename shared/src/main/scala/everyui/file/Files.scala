package everyui.file

import everyui.async.Task
import everyui.component.Component
import everyui.render.FileAccess

/** Files from the person, and files for them: chosen in the platform's own picker, dragged onto a component from
  * outside the app, or saved where they choose. The web takes them with a file input and the page's drag and drop, the
  * desktop with its file dialog and the window's, Android with the system's document picker and its drag and drop, and an
  * iPhone or an iPad with the photo library or Files, its sheet to save, and its drag and drop. A Roku and an Apple TV
  * have none of it. Each says what it lacks (`pickable`, `droppable`, `savable` false), so an app hides what would offer
  * it.
  *
  * {{{
  *   if (Files.pickable) attach.event.click.attach(_ => Files.pick(List("image/\*")).map(add).start())
  *   Files.dropTarget(panel)(over => panel.borderWidth @= (if (over) 2.0 else 0.0))(add)
  *   Files.save(csv.getBytes("UTF-8"), "report.csv", Some("text/csv")).map(said).start()
  * }}} */
object Files {
  /** Whether this platform has a picker to choose files in. */
  def pickable: Boolean = FileAccess.pickable()

  /** Whether files can be dropped on components here. */
  def droppable: Boolean = FileAccess.droppable()

  /** The files chosen in the platform's picker, which offers those of `types` (the web's `accept` words: "image/\*",
    * "text/plain", ".md"; empty for any), several at once with `multiple`. Nothing chosen, or no picker, is an empty
    * list. Start it from the press itself (`start()` in the click's handler, nothing waited for first): a browser opens
    * its picker only then. */
  def pick(types: List[String] = Nil, multiple: Boolean = true): Task[List[PickedFile]] =
    Task.async[List[PickedFile]](done => FileAccess.pick(types, multiple, done))

  /** Done with a file's `preview` address, or a `source`: the web lets its object URL (and what it holds) go, the
    * desktop, Android and Apple devices the file it was written to, or the bytes held `inMemory`; a Roku holds only those.
    * After this the address shows nothing. */
  def release(preview: String): Unit = {
    typed = typed - preview
    sized = sized - preview
    FileAccess.release(preview)
  }

  /** `bytes` as an address a picture (ImageView), a video, a sound or a page (WebView: HTML, a PDF where the engine
    * shows one) can be shown from, of type `mime` (`image/png`, `text/html`, `video/mp4`), however large, where a
    * `data:` address would be too long: an object URL on the web, a file of the app's own on the desktop, Android and
    * Apple devices (a WebView there reads it whatever its sandbox). Held until `release`, which every source wants once it is shown
    * no more. "" where the platform shows none (a Roku).
    *
    * With `inMemory` no copy is left on the device's disk (0.1.109), for a picture nobody else may read: `bytes`, held
    * as they are, are the picture, at a short address an ImageView, an Avatar and a picture in styled words draw, on a
    * Roku (in its `tmp:`, which is memory) and an Apple TV too. Only a picture's: "" for any other type, but on the web,
    * where every source is in memory. Not for a WebView, a player or another app, which read a file.
    *
    * {{{
    *   val photo = Files.source(opened, "image/jpeg", inMemory = true)
    *   view.load(photo)
    *   view.onDispose(() => Files.release(photo))
    * }}} */
  def source(bytes: Array[Byte], mime: String, inMemory: Boolean = false): String = {
    if (everyui.debug.Debug.memory) everyui.debug.Debug.held(bytes.length, "Files.source of " + mime)
    val address = FileAccess.source(bytes, mime, inMemory)
    if (address.nonEmpty) {
      typed = typed + (address -> mime)
      sized = sized + (address -> bytes.length.toLong)
    }
    address
  }

  // each source's type, as it was given (`typeOf`), and its size (`sizeOf`)
  private var typed: Map[String, String] = Map.empty
  private var sized: Map[String, Long] = Map.empty

  /** How many bytes `address` holds, where that is known without reading it: a `source`'s, until it is released;
    * None for any other address. What a WebView weighs against `WebView.largestSource`. (0.1.94) */
  def sizeOf(address: String): Option[Long] = sized.get(address)

  /** The type of what `address` holds, where it can be told without reading it: a `source`'s as it was given, a `data:`
    * address's own, or by its path's extension (`clip.mp4`, `/media/talk.webm?t=3`); None where none of them says. */
  def typeOf(address: String): Option[String] = typed.get(address).orElse {
    if (address.startsWith("data:")) {
      val kind = address.substring(5).takeWhile(c => c != ';' && c != ',').trim.toLowerCase
      if (kind.isEmpty) None else Some(kind)
    } else {
      val path = address.takeWhile(c => c != '?' && c != '#')
      val name = path.substring(path.lastIndexOf("/") + 1)
      if (FileTypes.extension(name).isEmpty) None
      else Some(FileTypes.of(name)).filter(_ != "application/octet-stream")
    }
  }

  /** Files dropped on `target` from outside the app: `hover` hears true while files are held over it and false once
    * they leave or land, and `dropped` what landed. Nothing happens where files cannot be dropped. */
  def dropTarget(target: Component)(hover: Boolean => Unit)(dropped: List[PickedFile] => Unit): Unit = {
    // (told as the files come and as they go, not at every move)
    var held = false
    dropTargetAt(target) { over =>
      if (over.nonEmpty != held) {
        held = over.nonEmpty
        hover(held)
      }
    }(drop => dropped(drop.files))
  }

  /** Files dropped on `target` from outside the app, with where they are: `over` hears the point the files are held at
    * in `target`'s own coordinates as they come and move (Some), and None once they leave or land; `dropped` what
    * landed and where. A list or a tree that takes the files into the row under them (`VirtualList.takesFiles`) is
    * this, laid over its rows. Nothing happens where files cannot be dropped.
    *
    * {{{
    *   Files.dropTargetAt(board)(over => marker.visible @= over.nonEmpty)(drop => pin(drop.files, drop.at.x, drop.at.y))
    * }}} */
  def dropTargetAt(target: Component)(over: Option[DropPoint] => Unit)(dropped: FileDrop => Unit): Unit =
    FileAccess.onDrop(target.node, over, dropped)

  /** Whether this platform can save a file where the person chooses. */
  def savable: Boolean = FileAccess.savable()

  /** `bytes` saved as a file, the platform's way: the browser's save picker where it has one (Chromium's), otherwise a
    * download; the desktop's save dialog; Android's document creator; the sheet of an iPhone or an iPad. `name` is the name suggested and `mime` its type
    * (by the name's extension when None). Best started from a click, since a browser opens its picker only for one. */
  def save(bytes: Array[Byte], name: String, mime: Option[String] = None): Task[SaveResult] = {
    if (everyui.debug.Debug.memory) everyui.debug.Debug.held(bytes.length, "Files.save of " + name)
    Task.async[SaveResult](done => FileAccess.save(bytes, name, mime.getOrElse(FileTypes.of(name)), done))
  }

  /** `bytes` handed to the person as a file at once: on the web straight into the browser's downloads (a Blob), as a
    * web app's Download does, without the save picker `save` opens; elsewhere it is `save` (the desktop's save dialog,
    * Android's document creator), there being no downloads apart from it. */
  def download(bytes: Array[Byte], name: String, mime: Option[String] = None): Task[SaveResult] = {
    if (everyui.debug.Debug.memory) everyui.debug.Debug.held(bytes.length, "Files.download of " + name)
    Task.async[SaveResult](done => FileAccess.download(bytes, name, mime.getOrElse(FileTypes.of(name)), done))
  }

  /** What `url` answers with, saved as `save` saves bytes: fetched once the person has chosen where (a browser without
    * a picker downloads it itself). A relative URL is found against `Platform.origin()`, and on the web a URL of
    * another origin must allow the page to read it (CORS), or the browser without a picker may open it instead. */
  def saveUrl(url: String, name: String, mime: Option[String] = None): Task[SaveResult] =
    Task.async[SaveResult](done => FileAccess.saveUrl(absolute(url), name, mime.getOrElse(FileTypes.of(name)), done))

  /** A file whose bytes are made once the person has chosen where it goes: the picker opens first (from the click, as a
    * browser wants it), then `bytes` runs, and what it answers is written. `Left(why)` writes nothing and answers
    * `SaveFailed(why)` (Android deletes the document it made). A browser without a picker downloads the bytes once they
    * come, and an iPhone's or an iPad's sheet opens once they have, as it takes a file that is there. For bytes from a server, `everyui.network.HttpFiles.save` runs the request this way.
    *
    * {{{
    *   Files.saveLater("export.zip")(Task.async(done => build(zip => done(Right(zip))))).map(said).start()
    * }}} */
  def saveLater(name: String, mime: Option[String] = None)(bytes: Task[Either[String, Array[Byte]]]): Task[SaveResult] =
    Task.async[SaveResult](done => FileAccess.saveLater(name, mime.getOrElse(FileTypes.of(name)), bytes, done))

  /** A file written a piece at a time, never held whole: the picker opens first (from the click, as a browser wants it),
    * then `write` is handed where the file goes and writes what it has, each piece waited for (`FileSink.write`) before
    * the next, for a file too big to make in one go (an export of every row a server has). What it answers ends the
    * file: `Right` keeps it, `Left(why)` lets it go (the desktop and Android delete it) and answers `SaveFailed(why)`.
    * Where the browser has no picker the pieces are kept by the browser as they come (a Blob's parts) and downloaded
    * once `write` is done; an iPhone or an iPad keeps them on its disk and opens its sheet then.
    *
    * {{{
    *   Files.saveStream("rows.csv")(sink => pages.foldLeft(Task.pure(true))((ok, page) =>
    *     ok.flatMap(more => if (more) sink.write(csv(page)) else Task.pure(false))).map(_ => Right(()))).start()
    * }}} */
  def saveStream(name: String, mime: Option[String] = None)(write: FileSink => Task[Either[String, Unit]]): Task[SaveResult] =
    Task.async[SaveResult](done => FileAccess.saveStream(name, mime.getOrElse(FileTypes.of(name)), write, done))

  private def absolute(url: String): String = {
    val origin = everyui.render.Platform.origin()
    if (url.contains("://") || everyui.image.Image.scheme(url) || origin.isEmpty) url
    else if (url.startsWith("//")) origin.substring(0, origin.indexOf(":") + 1) + url
    else origin.stripSuffix("/") + (if (url.startsWith("/")) url else "/" + url)
  }
}
