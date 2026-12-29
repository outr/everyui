package everyui.i18n

/** Words as they are looked for: with no regard to case or accents, so "zoe" finds "Zoë" and "lodz" finds "Łódź". */
private[everyui] object Folding {
  // each letter, and those that are it with a mark: listed, as neither Scala.js nor Scala Native has java.text.Normalizer
  private val marked: Vector[(String, String)] = Vector(
    "a" -> "àáâãäåāăąǎǟǡǻȁȃȧḁạảấầẩẫậắằẳẵặ", "c" -> "çćĉċčḉ", "e" -> "èéêëēĕėęěȅȇȩḕḗḙḛḝẹẻẽếềểễệ",
    "i" -> "ìíîïĩīĭįıǐȉȋḭḯỉị", "n" -> "ñńņňǹṅṇṉṋ", "o" -> "òóôõöøōŏőơǒǫǭǿȍȏȫȭȯȱṍṏṑṓọỏốồổỗộớờởỡợ",
    "u" -> "ùúûüũūŭůűųưǔǖǘǚǜȕȗṳṵṷṹṻụủứừửữự", "y" -> "ýÿŷȳẏẙỳỵỷỹ", "d" -> "ðďđḋḍḏḑḓ", "g" -> "ĝğġģǧǵḡ",
    "h" -> "ĥħȟḣḥḧḩḫẖ", "j" -> "ĵǰ", "k" -> "ķǩḱḳḵ", "l" -> "ĺļľłḷḹḻḽ", "r" -> "ŕŗřȑȓṙṛṝṟ", "s" -> "śŝşšſșṡṣṥṧṩẛ",
    "t" -> "ţťŧțṫṭṯṱẗ", "w" -> "ŵẁẃẅẇẉẘ", "z" -> "źżžẑẓẕ", "ι" -> "ΐίϊἰἱἲἳἴἵἶἷὶίιῐῑῒΐῖῗ",
    "α" -> "άἀἁἂἃἄἅἆἇὰάᾀᾁᾂᾃᾄᾅᾆᾇᾰᾱᾲᾳᾴᾶᾷ", "ε" -> "έϵἐἑἒἓἔἕὲέ", "η" -> "ήἠἡἢἣἤἥἦἧὴήᾐᾑᾒᾓᾔᾕᾖᾗῂῃῄῆῇ",
    "υ" -> "ΰϋύὐὑὒὓὔὕὖὗὺύῠῡῢΰῦῧ", "ο" -> "όὀὁὂὃὄὅὸό", "ω" -> "ώὠὡὢὣὤὥὦὧὼώᾠᾡᾢᾣᾤᾥᾦᾧῲῳῴῶῷ", "β" -> "ϐ", "θ" -> "ϑ",
    "φ" -> "ϕ", "π" -> "ϖ", "κ" -> "ϰ", "ρ" -> "ϱῤῥ", "и" -> "йѝӣӥ", "е" -> "ѐёӗ", "г" -> "ѓ", "і" -> "ї", "к" -> "ќ",
    "у" -> "ўӯӱӳ", "ѵ" -> "ѷ", "ж" -> "ӂӝ", "а" -> "ӑӓ", "ә" -> "ӛ", "з" -> "ӟ", "о" -> "ӧ", "ө" -> "ӫ", "э" -> "ӭ",
    "ч" -> "ӵ", "ы" -> "ӹ", "b" -> "ḃḅḇ", "f" -> "ḟ", "m" -> "ḿṁṃ", "p" -> "ṕṗ", "v" -> "ṽṿ", "x" -> "ẋẍ",
    "ا" -> "آأإ", "و" -> "ؤ", "ي" -> "ئ", "ە" -> "ۀ", "ہ" -> "ۂ", "ے" -> "ۓ", "σ" -> "ςϲ", "ʒ" -> "ǯ",
    "ae" -> "æǣǽ", "oe" -> "œ", "ss" -> "ß", "th" -> "þ")
  private lazy val plain: Map[Char, String] = marked.flatMap((letter, all) => all.map(c => c -> letter)).toMap

  /** `text` in lower case, each letter without its marks. */
  def apply(text: String): String = {
    val out = new StringBuilder
    text.toLowerCase.foreach(c => if (!mark(c)) plain.get(c) match {
      case Some(letter) => out.append(letter)
      case None => out.append(c)
    })
    out.toString
  }

  /** Whether each of the words in `sought` is somewhere in `text`, in any order; so where there are none. */
  def finds(text: String, sought: String): Boolean = {
    val within = Folding(text)
    Folding(sought).split("\\s+").forall(within.contains(_))
  }

  // a mark written after its letter: the accents of Latin, Greek and Cyrillic, and the points of Hebrew and Arabic
  private def mark(c: Char): Boolean =
    (c >= '\u0300' && c <= '\u036f') || (c >= '\u0591' && c <= '\u05bd') || c == '\u05bf' || c == '\u05c1' ||
      c == '\u05c2' || (c >= '\u064b' && c <= '\u065f') || c == '\u0670'
}
