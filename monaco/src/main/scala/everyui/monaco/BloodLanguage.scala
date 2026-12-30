package everyui.monaco

/** Blood (github.com/anomalyco/blood, `.blood`), registered in every editor as "blood": its own TextMate grammar and
  * language configuration as Monarch has them. Code blocks are coloured the same way by `Highlight`. */
object BloodLanguage {
  // `head` is a condition (or what is matched, or walked), ended by its body's `{`: `if all { … }` has a name there, where
  // `all { … }` elsewhere is a word of the language; what is in its brackets (`group`) is code as any
  private val tokens = """{
    "defaultToken": "",
    "tokenPostfix": ".blood",
    "keywords": ["fn", "struct", "enum", "trait", "impl", "service", "layer", "bundle", "type", "test", "prop",
      "namespace", "pub", "priv", "mut", "move", "view", "linear", "shareable", "extern", "default", "dyn", "if", "else",
      "match", "loop", "while", "for", "in", "continue", "return", "break", "try", "catch", "defer", "errdefer",
      "provide", "let", "const", "requires", "ensures", "needs", "fails", "where", "from", "is", "assert", "fail",
      "quote", "true", "false", "self", "Self"],
    "scalars": ["bool", "str", "u8", "u16", "u32", "u64", "i8", "i16", "i32", "i64", "f16", "f32", "f64"],
    "escape": "\\\\(?:[\"'\\\\nrt0]|x[0-9a-fA-F]{2}|u\\{\\+?[0-9a-fA-F]+\\})",
    "suffix": "(?:u8|u16|u32|u64|i8|i16|i32|i64|f32|f64)?",
    "brackets": [
      { "open": "{", "close": "}", "token": "delimiter.curly" },
      { "open": "[", "close": "]", "token": "delimiter.square" },
      { "open": "(", "close": ")", "token": "delimiter.parenthesis" }
    ],
    "tokenizer": {
      "root": [
        ["^#!.*$", "comment"],
        { "include": "@leading" },
        { "include": "@concurrency" },
        { "include": "@words" }
      ],
      "leading": [
        ["\\s+", ""],
        ["///.*$", "comment.doc"],
        ["//.*$", "comment"],
        ["@#?[A-Za-z_]\\w*(?:\\.[A-Za-z_]\\w*)*", "annotation"],
        ["r(#*)\"", "string", "@raw.$1"],
        ["r#[A-Za-z_]\\w*", "identifier"],
        ["\"\"\"\\s*$", "string", "@block"],
        ["[bc]?\"[^\"]*$", "string.invalid"],
        ["[bc]\"(?!\"\")", "string", "@bytes"],
        ["\"", "string", "@string"],
        ["'(?:@escape|[^\\\\'])'", "string"],
        { "include": "@holes" }
      ],
      "concurrency": [
        ["scope(?=\\s*(?:\\{|\\(\\s*max_concurrency\\s*=))", "keyword"],
        ["with_timeout(?=\\s*\\()", "keyword"],
        ["(?:fork|all|race_ok|race)(?=\\s*\\{)", "keyword"]
      ],
      "words": [
        ["\\.\\.[.=]?", "operator"],
        ["(\\.)([A-Z]\\w*)", ["delimiter", "type.identifier"]],
        ["(\\.)([a-z_]\\w*)", ["delimiter", "identifier"]],
        ["0[xX][0-9a-fA-F_]*[0-9a-fA-F]@suffix", "number.hex"],
        ["0[oO][0-7_]*[0-7]@suffix", "number.octal"],
        ["0[bB][01_]*[01]@suffix", "number.binary"],
        ["\\d[\\d_]*(?:\\.\\d[\\d_]*)?(?:[eE][+-]?\\d[\\d_]*)?@suffix", "number"],
        ["(?:if|while|match|for|requires|ensures)\\b", "keyword", "@head"],
        ["(?:simd|buf)(?=\\s*<)", "type"],
        ["[A-Za-z_]\\w*", { "cases": { "@keywords": "keyword", "@scalars": "type", "[A-Z].*": "type.identifier",
          "@default": "identifier" } }],
        ["[{}()\\[\\]]", "@brackets"],
        ["->|=>|==|!=|<<=|>>=|<=|>=|&&|\\|\\||\\?\\?|[+\\-*/%&|^]=|[+\\-*/%&|^!~=<>?]", "operator"],
        ["[;,:.]", "delimiter"]
      ],
      "head": [
        ["(?=[{};)\\]]|=>)", "", "@pop"],
        ["[(\\[]", "@brackets", "@group"],
        ["==|!=|<=|>=|[+\\-*/%&|^]=", "operator"],
        ["=", "operator", "@pop"],
        { "include": "@leading" },
        { "include": "@words" }
      ],
      "group": [
        ["[)\\]]", "@brackets", "@pop"],
        ["[(\\[]", "@brackets", "@push"],
        { "include": "@root" }
      ],
      "holes": [
        ["\\$\\{", "delimiter.bracket", "@embedded"],
        ["\\$\\([A-Za-z_]\\w*\\)", "variable"],
        ["\\$[A-Za-z_]\\w*", "variable"]
      ],
      "embedded": [
        ["\\}", "delimiter.bracket", "@pop"],
        ["\\{", "@brackets", "@braced"],
        { "include": "@root" }
      ],
      "braced": [
        ["\\}", "@brackets", "@pop"],
        ["\\{", "@brackets", "@push"],
        { "include": "@root" }
      ],
      "inside": [
        ["@escape", "string.escape"],
        ["\\$\\$", "string.escape"],
        { "include": "@holes" }
      ],
      "string": [
        ["\"", "string", "@pop"],
        { "include": "@inside" },
        ["[^\"\\\\$]+", "string"],
        ["[\\\\$]", "string"]
      ],
      "block": [
        ["^\\s*\"\"\"(?!\")", "string", "@pop"],
        { "include": "@inside" },
        ["[^\\\\$]+", "string"],
        ["[\\\\$]", "string"]
      ],
      "bytes": [
        ["\"", "string", "@pop"],
        ["@escape", "string.escape"],
        ["[^\"\\\\]+", "string"],
        ["\\\\", "string"]
      ],
      "raw": [
        ["\"$S2", "string", "@pop"],
        ["[^\"]+", "string"],
        ["\"", "string"]
      ]
    }
  }"""

  val language: MonacoLanguage = {
    val pairs = List(MonacoBracketPair("(", ")"), MonacoBracketPair("[", "]"), MonacoBracketPair("{", "}"))
    MonacoLanguage("blood", List(".blood"), MonacoLanguage.monarch(tokens), MonacoLanguageConfiguration(
      lineComment = Some("//"), brackets = List("(" -> ")", "[" -> "]", "{" -> "}"),
      autoClosingPairs = pairs :+ MonacoBracketPair("\"", "\"", List("string")),
      surroundingPairs = pairs :+ MonacoBracketPair("\"", "\""),
      increaseIndentPattern = Some("\\{\\s*$"), decreaseIndentPattern = Some("^\\s*\\}")), aliases = List("Blood"))
  }
}
