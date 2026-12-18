package everyui.security

/** A breach of the page's Content-Security-Policy, as the browser reported it (`securitypolicyviolation` on the
  * document): the `directive` it broke (`script-src-elem`, `style-src-attr`, `require-trusted-types-for`), what was
  * refused (`blocked`: an address, or `inline`, `eval`, `trusted-types-sink`), where (`source`, `line` and `column`,
  * where the browser knows them), the first characters of what was refused (`sample`, where the policy asks for them)
  * and whether it was refused or only reported (`disposition`: `enforce` or `report`, a
  * `Content-Security-Policy-Report-Only` policy's). Heard through `PolicyViolations`. (0.1.97) */
case class PolicyViolation(directive: String, blocked: String, source: String, line: Int, column: Int, sample: String,
                           disposition: String) {
  /** Whether it was refused, not only reported. */
  def enforced: Boolean = disposition == "enforce"

  /** What it is, in a line: `script-src-elem refused inline at https://app/main.js:12:3 ("…")`. */
  def words: String = directive + (if (enforced) " refused " else " would refuse ") + (if (blocked.isEmpty) "inline" else blocked) +
    (if (source.isEmpty) "" else " at " + source + (if (line > 0) ":" + line.toString + ":" + column.toString else "")) +
    (if (sample.isEmpty) "" else " (\"" + sample + "\")")
}
