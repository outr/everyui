package everyui.monaco

/** Where suggestions made of the words already written come from (`wordBasedSuggestions`): none, the document being
  * edited, every open document of its language, or every open document. */
enum MonacoWordBasedSuggestions(val wire: String) extends MonacoEnum {
  case Off extends MonacoWordBasedSuggestions("off")
  case CurrentDocument extends MonacoWordBasedSuggestions("currentDocument")
  case MatchingDocuments extends MonacoWordBasedSuggestions("matchingDocuments")
  case AllDocuments extends MonacoWordBasedSuggestions("allDocuments")
}
