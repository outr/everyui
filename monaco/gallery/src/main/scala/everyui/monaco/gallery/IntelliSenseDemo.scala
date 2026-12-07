package everyui.monaco.gallery

import everyui.component.{Button, ButtonStyle}
import everyui.monaco.*
import everyui.monaco.Monaco.uiThread

import scala.concurrent.Future

/** Completion and hover worked out by the app: each request goes to the app and back, answered asynchronously. As an
  * IDE's are: a suggestion brings its import, shows its parameters and package beside its name, has its documentation
  * filled in as it is selected, opens the parameter hints once accepted, and a deprecated one is struck through. */
object IntelliSenseDemo {
  val code: String =
    """// Try it:
      |//   Ctrl+Space: suggestions
      |//   Type `pr`, `Fu`, `for`: suggestions appear
      |//   Type `json`: jsonEncode brings its import, and its parameter hints open
      |//   Enter inserts a suggestion; Tab replaces the rest of the word after the caret too
      |//   Hover "print", "Future", "main", "Monaco": documentation appears
      |//
      |// Every answer is worked out by the app: MonacoLanguages carries the request to it and the answer back.
      |
      |import 'dart:async';
      |
      |Future<void> main() async {
      |  print('Hello from Monaco!');
      |  await Future<void>.delayed(const Duration(seconds: 1));
      |}
      |""".stripMargin

  val items: List[MonacoCompletionItem] = List(
    MonacoCompletionItem("print", MonacoCompletionKind.Function, "print(${1:value});", Some("void print(Object? value)"),
      Some("Writes the string form of `value` to stdout."), insertTextRules = MonacoInsertTextRule.InsertAsSnippet,
      labelDetail = Some("(Object? value)"), labelDescription = Some("void")),
    MonacoCompletionItem("Future.delayed", MonacoCompletionKind.Constructor,
      "Future<void>.delayed(const Duration(milliseconds: ${1:100}));", Some("Future<T>.delayed(Duration, [FutureOr<T> Function()?])"),
      Some("A future that completes after the given duration."), insertTextRules = MonacoInsertTextRule.InsertAsSnippet),
    MonacoCompletionItem("for-loop", MonacoCompletionKind.Snippet, "for (var ${1:i} = 0; $1 < ${2:length}; $1++) {\n  $0\n}",
      Some("for loop"), Some("A classic C-style for loop."), insertTextRules = MonacoInsertTextRule.InsertAsSnippet),
    MonacoCompletionItem("for-in", MonacoCompletionKind.Snippet, "for (final ${1:item} in ${2:items}) {\n  $0\n}",
      Some("for-in loop"), insertTextRules = MonacoInsertTextRule.InsertAsSnippet),
    MonacoCompletionItem("printOld", MonacoCompletionKind.Function, "printOld($0)", Some("void printOld(String s)"),
      tags = List(MonacoCompletionItemTag.Deprecated), insertTextRules = MonacoInsertTextRule.InsertAsSnippet,
      data = Some("printOld")),
    MonacoCompletionItem("everyui_monaco", MonacoCompletionKind.Module, "everyui_monaco", Some("package"),
      Some("This module: Monaco as an EveryUI component.")))

  /** jsonEncode, with its import where the file has none: the edit goes in above the first import. */
  def jsonEncode(text: String): MonacoCompletionItem = {
    val lines = text.split("\n", -1).toList
    val imported = lines.exists(_.contains("'dart:convert'"))
    val first = lines.indexWhere(_.startsWith("import")) + 1
    MonacoCompletionItem("jsonEncode", MonacoCompletionKind.Function, "jsonEncode($0)", Some("String jsonEncode(Object? object)"),
      insertTextRules = MonacoInsertTextRule.InsertAsSnippet, labelDetail = Some("(Object? object)"),
      labelDescription = Some("dart:convert"), data = Some("jsonEncode"),
      additionalTextEdits = if (imported) Nil else List(MonacoTextEdit.insert(MonacoPosition(math.max(1, first), 1),
        "import 'dart:convert';\n")),
      command = Some(MonacoCommand.triggerParameterHints))
  }

  /** What resolving a suggestion fills in: its documentation, by its `data`, as a language server gives it only then. */
  val lateDocs: Map[String, String] = Map(
    "jsonEncode" -> "Converts `object` to a JSON string.\n\n_Filled in as the suggestion was selected._",
    "printOld" -> "**Deprecated.** Use `print`.")

  val docs: Map[String, String] = Map(
    "print" -> "**print(value)**: writes the value to stdout.\n\n_From the demo's hover provider._",
    "Future" -> "**Future&lt;T&gt;**: a computation that may not have completed yet.",
    "main" -> "**main()**: where every Dart program starts.",
    "Monaco" -> "**Monaco Editor**: VS Code's editor, in EveryUI through `everyui-monaco`.")

  /** The word at `column` (1-based) of line `line` of `text`. */
  def wordAt(text: String, line: Int, column: Int): String = {
    val lines = text.split("\n", -1)
    val l = if (line - 1 < lines.length && line >= 1) lines(line - 1) else ""
    def word(i: Int): Boolean = i >= 0 && i < l.length && (l(i).isLetterOrDigit || l(i) == '_')
    var start = math.min(math.max(0, column - 1), l.length)
    var end = start
    while (word(start - 1)) start -= 1
    while (word(end)) end += 1
    l.substring(start, end)
  }

  def apply(demo: Demo): DemoPage = {
    val controller = MonacoController(initialValue = code, language = "dart",
      options = MonacoEditorOptions(quickSuggestions = Some(true), bracketPairColorization = Some(true),
        wordBasedSuggestionsByLanguage = Some(Map("dart" -> MonacoWordBasedSuggestions.CurrentDocument))))
    val registrations = Future.sequence(List(
      MonacoLanguages.registerCompletionProvider("dart", MonacoCompletionProvider.resolving(".")(p =>
        Future.successful(MonacoCompletionList(items :+ jsonEncode(p.value)))) { (item, _) =>
        Future.successful(item.data.flatMap(lateDocs.get).map(d => item.copy(documentation = Some(d))).getOrElse(item))
      }),
      MonacoLanguages.registerSignatureHelpProvider("dart", MonacoSignatureHelpProvider(List("("), List(",")) { _ =>
        val label = "String jsonEncode(Object? object, {Object? toEncodable(Object? nonEncodable)?})"
        Future.successful(Some(MonacoSignatureHelp(List(MonacoSignatureInformation(label,
          Some("Converts an object to a JSON string."), List(
            MonacoParameterInformation.at(label.indexOf("Object? object"), label.indexOf("Object? object") + 14),
            MonacoParameterInformation.at(label.indexOf("{"), label.length - 1)))))))
      }),
      MonacoLanguages.registerHoverProvider("dart", MonacoHoverProvider(p =>
        Future.successful(docs.get(wordAt(p.value, p.position.line, p.position.column)).map(d => MonacoHover(List(d))))))))
    val trigger = new Button("Trigger", () => controller.trigger("editor.action.triggerSuggest"), ButtonStyle.Tonal)
    new DemoPage(demo, new MonacoEditor(controller), List(trigger), () => {
      registrations.foreach(_.foreach(_.dispose()))
      controller.dispose()
    })
  }
}
