package everyui.monaco.gallery

import everyui.component.{Button, ButtonStyle, Container, TextView}
import everyui.keymap.Chord
import everyui.monaco.*
import everyui.monaco.Monaco.uiThread
import everyui.theme.Theme
import reactify.*

import scala.concurrent.Future

/** What a code browser needs: a model per open file (each keeping its own undo), a dirty mark and Save on
  * Primary+S (a keymap command the editor leaves to the app), go to definition, find usages, the outline, compile
  * errors, changed-line marks and blame, a range revealed and lit, and back and forward through the places jumped
  * from (the mouse's side buttons, Primary+Alt+Left and Right); and an IDE's edits: a quick fix (Alt+Enter, or the
  * lightbulb), rename across both files (F2), Format Document (Shift+Alt+F) and Format Selection, go to implementation
  * and to type definition, the edits to a file no editor holds going to the app (MonacoWorkspace.registerFileEditor). */
object NavigationDemo {
  val files: List[(String, String)] = List(
    "file:///@0/demo/Greeter.scala" ->
      """package demo
        |
        |/** Says hello. F12 on a name goes to its definition; Shift+F12 finds its usages. */
        |class Greeter(name: String) {
        |  def greeting: String = "Hello, " + name + "!"
        |
        |  def greet(): Unit = println(greeting)
        |}
        |
        |object Greeter {
        |  def world: Greeter = new Greeter("world")
        |}
        |""".stripMargin,
    "file:///demo/Main.scala" ->
      """package demo
        |
        |/** Ctrl+S (Cmd+S) saves; Ctrl+Shift+O lists the symbols. F12 on Greeter or world opens Greeter.scala. */
        |object Main {
        |  def main(args: Array[String]): Unit = {
        |    val greeter = Greeter.world
        |    greeter.greet()
        |    greeter.greet(42)
        |  }
        |}
        |""".stripMargin)

  private val declaration = """\b(def|val|var|class|object|trait)\s+([A-Za-z_][A-Za-z0-9_]*)""".r

  /** Every declaration in `text`: what it is, its name, and where the name is. */
  def declarations(text: String): List[(String, String, MonacoRange)] =
    text.split("\n", -1).toList.zipWithIndex.flatMap { case (line, i) =>
      declaration.findAllMatchIn(line).map { m =>
        (m.group(1), m.group(2), MonacoRange(i + 1, m.start(2) + 1, i + 1, m.end(2) + 1))
      }
    }

  /** `text` re-indented by its braces, `tabSize` a level, with spaces or a tab: an edit for each line whose indentation
    * changes, among the lines in `lines` (every line when it is empty). */
  def indented(text: String, tabSize: Int, insertSpaces: Boolean, lines: Range = 1 to 0): List[MonacoTextEdit] = {
    var depth = 0
    text.split("\n", -1).toList.zipWithIndex.flatMap { case (line, i) =>
      val trimmed = line.dropWhile(c => c == ' ' || c == '\t')
      val level = if (trimmed.startsWith("}")) depth - 1 else depth
      depth += trimmed.count(_ == '{') - trimmed.count(_ == '}')
      val wanted = if (trimmed.isEmpty) "" else if (insertSpaces) " " * (tabSize * math.max(0, level)) else "\t" * math.max(0, level)
      val has = line.length - trimmed.length
      if ((lines.isEmpty || lines.contains(i + 1)) && line.substring(0, has) != wanted)
        Some(MonacoTextEdit(MonacoRange(i + 1, 1, i + 1, has + 1), wanted))
      else None
    }
  }

  /** Every whole-word use of `word` in `text`. */
  def uses(text: String, word: String): List[MonacoRange] =
    if (word.isEmpty) Nil
    else text.split("\n", -1).toList.zipWithIndex.flatMap { case (line, i) =>
      ("""\b""" + java.util.regex.Pattern.quote(word) + """\b""").r.findAllMatchIn(line)
        .map(m => MonacoRange(i + 1, m.start + 1, i + 1, m.end + 1))
    }

  def apply(demo: Demo): DemoPage = {
    val controller = MonacoController(initialValue = files.head._2, language = "scala",
      options = MonacoEditorOptions(glyphMargin = Some(true)))
    val log = new EventLog("what happened", "Save, go to a definition, find usages...")
    val open = Var(files.head._1)
    // which files have been saved since they were last changed, kept per file as the editor moves between them
    val saved = scala.collection.mutable.Map.empty[String, Boolean]

    def name(uri: String): String = uri.substring(uri.lastIndexOf('/') + 1)
    // the files as the app keeps them: what one no editor has made yet is made from, and where its edits are written
    val texts = scala.collection.mutable.Map(files*)
    // every file's text, the one asked about as the editor has it (the other as the app last had it)
    def current(uri: String, value: String): List[(String, String)] =
      files.map { case (u, _) => u -> (if (u == uri) value else texts.getOrElse(u, "")) }
    // the files a model has been made for in the editor: their edits are made there, and kept here as they are made
    val made = scala.collection.mutable.Set.empty[String]
    def kept(edit: MonacoWorkspaceEdit): Unit = edit.changes.foreach { case (uri, edits) =>
      if (made.contains(uri)) MonacoTextEdit.applyTo(texts.getOrElse(uri, ""), edits).foreach(text => texts(uri) = text)
    }

    val providers = Future.sequence(List(
      MonacoLanguages.registerDefinitionProvider("scala", MonacoDefinitionProvider { p =>
        val word = IntelliSenseDemo.wordAt(p.value, p.position.line, p.position.column)
        // here first, then in the other files: a definition elsewhere opens that file (onOpenLocation below)
        val here = declarations(p.value).filter(_._2 == word).map(d => MonacoLocation(p.uri, d._3))
        val found = if (here.nonEmpty) here else files.filterNot(_._1 == p.uri).flatMap { case (uri, text) =>
          declarations(text).filter(_._2 == word).map(d => MonacoLocation(uri, d._3))
        }
        log.say(s"definition of $word: ${found.map(l => name(l.uri) + ":" + l.range.startLine).mkString(", ")}")
        Future.successful(found)
      }),
      MonacoLanguages.registerReferenceProvider("scala", MonacoReferenceProvider { p =>
        val word = IntelliSenseDemo.wordAt(p.value, p.position.line, p.position.column)
        // in every file: the peek shows the other files' lines through the model resolver below
        val found = uses(p.value, word).map(r => MonacoLocation(p.uri, r)) ++
          files.filterNot(_._1 == p.uri).flatMap { case (uri, text) => uses(text, word).map(r => MonacoLocation(uri, r)) }
        log.say(s"usages of $word: ${found.size}")
        Future.successful(found)
      }),
      MonacoLanguages.registerDocumentSymbolProvider("scala", MonacoDocumentSymbolProvider { p =>
        Future.successful(declarations(p.value).map { case (kind, word, at) =>
          val symbol = kind match {
            case "class" => MonacoSymbolKind.Class
            case "object" => MonacoSymbolKind.Module
            case "trait" => MonacoSymbolKind.Interface
            case "def" => MonacoSymbolKind.Method
            case _ => MonacoSymbolKind.Variable
          }
          MonacoDocumentSymbol(word, symbol, MonacoRange(at.startLine, 1, at.endLine, at.endColumn), Some(at))
        })
      }, "demo"),
      // Alt+Enter (or the lightbulb) on greet(42): the argument taken out here, or greet given a parameter in
      // Greeter.scala, that one's edit made only once it is chosen
      MonacoLanguages.registerCodeActionProvider("scala", MonacoCodeActionProvider.resolving(MonacoCodeActionKind.QuickFix) { p =>
        Future.successful(p.markers.filter(_.message.startsWith("too many arguments")).flatMap { m =>
          val argument = MonacoRange(m.range.startLine, m.range.endColumn + 1, m.range.startLine, m.range.endColumn + 3)
          List(
            MonacoCodeAction("Remove the argument", Some(MonacoCodeActionKind.QuickFix), isPreferred = true,
              edit = Some(MonacoWorkspaceEdit.of(p.uri -> List(MonacoTextEdit(argument, "")))), diagnostics = List(m)),
            MonacoCodeAction("Give greet a parameter (Greeter.scala)", Some(MonacoCodeActionKind.QuickFix),
              diagnostics = List(m), data = Some("parameter")))
        })
      } { (action, _) =>
        log.say("resolved " + action.title)
        val edit = MonacoWorkspaceEdit.of(files.head._1 ->
          List(MonacoTextEdit.insert(MonacoPosition(7, 13), "times: Int")))
        kept(edit)
        Future.successful(action.copy(edit = Some(edit)))
      }),
      // F2 on a name declared in these files: every use of it in both, the file not open written by the app below
      MonacoLanguages.registerRenameProvider("scala", MonacoRenameProvider.preparing { p =>
        val word = IntelliSenseDemo.wordAt(p.value, p.position.line, p.position.column)
        val declared = current(p.uri, p.value).exists { case (_, text) => declarations(text).exists(_._2 == word) }
        Future.successful(uses(p.value, word).find(r => r.startLine == p.position.line && r.startColumn <= p.position.column &&
          p.position.column <= r.endColumn) match {
          case Some(r) if declared => Right(MonacoRenameLocation(r, word))
          case _ => Left("Only a name declared in these files can be renamed")
        })
      } { p =>
        val word = IntelliSenseDemo.wordAt(p.value, p.position.line, p.position.column)
        val edit = MonacoWorkspaceEdit(current(p.uri, p.value).map { case (uri, text) =>
          uri -> uses(text, word).map(r => MonacoTextEdit(r, p.newName))
        }.filter(_._2.nonEmpty).toMap)
        kept(edit)
        log.say(s"rename $word to ${p.newName} in ${edit.changes.keys.map(name).mkString(", ")}")
        Future.successful(Some(edit))
      }),
      // Shift+Alt+F, and Format Selection: re-indented by the braces, at the editor's tab size
      MonacoLanguages.registerDocumentFormattingEditProvider("scala", MonacoFormattingProvider(p =>
        Future.successful(indented(p.value, p.tabSize, p.insertSpaces)))),
      MonacoLanguages.registerDocumentRangeFormattingEditProvider("scala", MonacoFormattingProvider(p =>
        Future.successful(indented(p.value, p.tabSize, p.insertSpaces,
          p.range.map(r => r.startLine to r.endLine).getOrElse(1 to 0))))),
      // Go to Implementations on a method's name: its body; Go to Type Definition on greeter: the class Greeter
      MonacoLanguages.registerImplementationProvider("scala", MonacoLocationProvider { p =>
        val word = IntelliSenseDemo.wordAt(p.value, p.position.line, p.position.column)
        Future.successful(current(p.uri, p.value).flatMap { case (uri, text) =>
          declarations(text).filter(d => d._1 == "def" && d._2 == word).map(d => MonacoLocation(uri, d._3))
        })
      }),
      MonacoLanguages.registerTypeDefinitionProvider("scala", MonacoLocationProvider { p =>
        val word = IntelliSenseDemo.wordAt(p.value, p.position.line, p.position.column)
        Future.successful(current(p.uri, p.value).flatMap { case (uri, text) =>
          declarations(text).filter(d => d._1 == "class" && d._2.equalsIgnoreCase(word)).map(d => MonacoLocation(uri, d._3))
        })
      }),
      // a rename's or a fix's edits to a file no editor has made yet: written to the app's own copy
      MonacoWorkspace.registerFileEditor { (uri, edits) =>
        val written = MonacoTextEdit.applyTo(texts.getOrElse(uri, ""), edits)
        written.foreach(text => texts(uri) = text)
        log.say(s"${if (written.nonEmpty) "wrote" else "could not write"} ${edits.size} edits to ${name(uri)}")
        Future.successful(written.nonEmpty)
      },
      // a file no editor has shown yet, for the peek widget and go to definition: the app's own copy
      MonacoLanguages.registerModelResolver(uri => Future.successful(texts.get(uri).map(MonacoModelSource(_, "scala"))))))

    // the compile errors, changed lines and blame of the file showing
    var marks: List[String] = Nil
    def decorate(uri: String): Unit = {
      val errors = if (uri.endsWith("Main.scala")) List(MonacoMarker(MonacoRange(8, 13, 8, 18), MonacoMarkerSeverity.Error,
        "too many arguments (found 1, expected 0) for method greet: (): Unit", Some("scalac"))) else Nil
      controller.setModelMarkers(errors, "scalac")
      controller.deltaDecorations(marks, List(
        MonacoDecoration.gutter(5, 5, "modified", Some("Changed since the last commit")),
        MonacoDecoration.gutter(7, 7, "added", Some("Added since the last commit")),
        MonacoDecoration.blame(4, "alice, 3 days ago: the greeter", Some("**alice** committed `4f2a9c1`\n\nAdd the greeter")),
        MonacoDecoration.blame(5, "bob, yesterday: greeting as a method", Some("**bob** committed `9e03b77`")))).foreach(ids => marks = ids)
    }

    controller.ready.foreach { _ =>
      // the first file only: the other is made when it is first needed, by the resolver or its tab
      controller.createModel(files.head._2, "scala", Some(files.head._1)).foreach { _ =>
        made += files.head._1
        controller.switchToModel(open()).foreach(_ => decorate(open()))
      }
    }

    lazy val tabs: Picker = new Picker(files.map(f => name(f._1)), name(files.head._1))(file => {
      val uri = files.find(f => name(f._1) == file).map(_._1).getOrElse(open())
      show(uri, None)
    })
    // a file opened as a tab: made if it has not been, shown, and the range lit
    def show(uri: String, at: Option[MonacoRange]): Unit = {
      open @= uri
      tabs.value @= name(uri)
      val text = texts.getOrElse(uri, "")
      controller.createModel(text, "scala", Some(uri)).flatMap(_ => controller.switchToModel(uri)).foreach { _ =>
        made += uri
        decorate(uri)
        at.foreach { r =>
          controller.setPosition(r.start)
          controller.revealAndHighlight(r)
        }
      }
    }
    // where the cursor has been, as IntelliJ's Navigate Back and Forward go: the place a jump left (a Ctrl+Click's
    // own place, the click having put the cursor there first), into this file (Monaco's own, "code.jump") or another
    // (the tab above), gone back to by the mouse's back button or Primary+Alt+Left, and on again by its forward one
    val backs = scala.collection.mutable.Stack.empty[(String, MonacoPosition)]
    val forwards = scala.collection.mutable.Stack.empty[(String, MonacoPosition)]
    var at: Option[(String, MonacoPosition)] = None
    def jumped(): Unit = at.foreach { here =>
      if (backs.headOption.forall(_ != here)) backs.push(here)
      forwards.clear()
    }
    // go to definition into the other file: its tab
    controller.onOpenLocation.attach { location =>
      log.say("opened " + name(location.uri) + " at line " + location.range.startLine)
      jumped()
      show(location.uri, Some(location.range))
    }
    controller.onDidChangeContent.attach(text => texts(open()) = text)
    controller.onDidChangeCursor.attach { c =>
      log.say(s"cursor ${c.position.line}:${c.position.column} by ${c.source} (${c.reason})")
      if (c.isJump) jumped()
      at = Some(open() -> c.position)
    }
    def travel(from: scala.collection.mutable.Stack[(String, MonacoPosition)],
               to: scala.collection.mutable.Stack[(String, MonacoPosition)], label: String): Unit = if (from.nonEmpty) {
      at.foreach(to.push)
      val (uri, p) = from.pop()
      log.say(s"$label to ${name(uri)}:${p.line}:${p.column}")
      val range = MonacoRange(p.line, p.column, p.line, p.column)
      if (uri == open()) controller.setPosition(p).foreach(_ => controller.revealRangeInCenter(range))
      else show(uri, Some(range))
    }
    val back = GalleryScreen.keymap.add("gallery.back", "Navigate Back", Chord("BrowserBack"),
      Chord("ArrowLeft", primary = true, alt = true))(travel(backs, forwards, "back"))
    val forward = GalleryScreen.keymap.add("gallery.forward", "Navigate Forward", Chord("BrowserForward"),
      Chord("ArrowRight", primary = true, alt = true))(travel(forwards, backs, "forward"))
    // Primary+Alt+Left and Right in the editor too (the mouse's buttons are never the editor's)
    List(back, forward).foreach(_.inEmbeds @= true)
    val dirty = TextView.bound(if (controller.dirty()) "● " + name(open()) + " has unsaved changes" else name(open()) + " saved",
      12.0, if (controller.dirty()) Theme.warning() else Theme.muted())
    val save = MonacoEditor.saveCommand(GalleryScreen.keymap, Chord("S", primary = true), "gallery.save", "Save") {
      controller.markSaved()
      log.say("saved " + name(open()))
    }
    val reveal = new Button("Reveal line 7", () => controller.revealAndHighlight(MonacoRange(7, 1, 7, 40), lines = true), ButtonStyle.Tonal)
    // the outline opens in the editor, which needs the focus back from the button
    val outline = new Button("Outline", () => controller.focus().foreach(_ => controller.trigger("editor.action.quickOutline")), ButtonStyle.Tonal)
    val format = new Button("Format", () => controller.focus().foreach(_ => controller.formatDocument()), ButtonStyle.Tonal)

    val editor = new MonacoEditor(controller)
    val body = new Container {
      editor.size.width := size.width()
      editor.size.height := size.height() - 120.0
      log.position.top := size.height() - 120.0
      log.size.width := size.width()
      log.size.height @= 120.0
      children ++= List(editor, log)
    }
    new DemoPage(demo, body, List(tabs, dirty, reveal, outline, format), () => {
      GalleryScreen.keymap.remove(save.id)
      GalleryScreen.keymap.remove(back.id)
      GalleryScreen.keymap.remove(forward.id)
      providers.foreach(_.foreach(_.dispose()))
      files.foreach { case (uri, _) => controller.disposeMonacoModel(uri) }
      controller.dispose()
    })
  }
}
