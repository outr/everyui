package everyui.monaco

/** The kinds a code action can be, as Monaco and LSP name them: dotted, each more particular than the one it starts
  * with (`refactor.extract` is a `refactor`). The quick-fix menu groups by them, and Alt+Enter's autofix takes a
  * preferred `quickfix`. */
object MonacoCodeActionKind {
  val QuickFix: String = "quickfix"
  val Refactor: String = "refactor"
  val RefactorExtract: String = "refactor.extract"
  val RefactorInline: String = "refactor.inline"
  val RefactorRewrite: String = "refactor.rewrite"
  val Source: String = "source"
  val SourceOrganizeImports: String = "source.organizeImports"
  val SourceFixAll: String = "source.fixAll"
}
