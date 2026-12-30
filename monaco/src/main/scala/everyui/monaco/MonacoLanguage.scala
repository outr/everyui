package everyui.monaco

import fabric.*

/** A language of the app's own for Monaco (`MonacoLanguages.registerLanguage`), beside those Monaco has: its colours
  * (`tokens`, a Monarch tokenizer), its brackets, comments and indentation (`configuration`), and the files it is for.
  *
  * `tokens` is Monarch's own definition as JSON (microsoft.github.io/monaco-editor/monarch.html), every pattern a
  * string (`"[a-z]+"`, as Monarch takes one beside a regex); its tokens (`keyword`, `string`, `comment`, `number`,
  * `type`, `annotation`, …) take the colours of the theme's rules. `MonacoLanguage.monarch` reads it from text.
  *
  * `extensions` (".blood"), `filenames` and `aliases` are for what looks a language up in Monaco; an editor shows a
  * language by its `id` (`MonacoController(language = "blood")`). */
case class MonacoLanguage(id: String, extensions: List[String] = Nil, tokens: Option[Json] = None,
                          configuration: MonacoLanguageConfiguration = MonacoLanguageConfiguration(),
                          filenames: List[String] = Nil, aliases: List[String] = Nil) {
  def toJson: Json = {
    def strings(list: List[String]): Json = if (list.isEmpty) Null else arr(list.map(s => str(s))*)
    Wire.obj("languageId" -> str(id), "extensions" -> strings(extensions), "filenames" -> strings(filenames),
      "aliases" -> strings(aliases), "tokens" -> tokens.getOrElse(Null), "configuration" -> configuration.toJson)
  }
}

object MonacoLanguage {
  /** A Monarch definition written as JSON. */
  def monarch(json: String): Option[Json] = Some(Wire.parse(json))
}
