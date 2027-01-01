package reactifytest

/** Text, numbers and arrays of the JVM's library that a String's own cases (Strings) do not have: what every target
  * answers as the JVM does. What an Apple device alone has (regular expressions, BigDecimal, bytes) is in the compiler's
  * MoreTextSpec, as every line here runs on a Roku too. */
object MoreText {
  import ReactifySuite.check

  private def show(parts: Iterable[String]): String = parts.map(p => "<" + p + ">").mkString
  private def pair(p: (String, String)): String = p._1 + "|" + p._2

  def text(ok: Box, total: Box): Unit = {
    val s = "Hello, World"
    check(ok, total, "text.same.case", List("hello, world", "Hello", "HELLO, WORLD").map(o => s.equalsIgnoreCase(o).toString).mkString(","),
      "true,false,true")
    check(ok, total, "text.lines", show("a\r\nb\n\nc\rd\n".linesIterator.toList) + show("".linesIterator.toList), "<a><b><><c><d>")
    check(ok, total, "text.lines.kept", "a\nb\r\nc".linesWithSeparators.toList.map(_.length.toString).mkString(","), "2,3,1")
    val margin = "  |one\n  two\n\t|three|"
    check(ok, total, "text.margin", margin.stripMargin.replace("\n", "/"), "one/  two/three|")
    check(ok, total, "text.margin.char", margin.replace('|', '#').stripMargin('#').replace("\n", "/"), "one/  two/three#")
    check(ok, total, "text.line.end", List("a\n", "a\r\n", "a\r", "a", "").map(_.stripLineEnd.length.toString).mkString(","), "1,1,1,1,0")
    check(ok, total, "text.grouped", show("abcdefg".grouped(3).toList) + show("".grouped(3).toList), "<abc><def><g>")
    check(ok, total, "text.span", pair("k=v=w".span(_ != '=')) + " " + pair("k".span(_ != '=')) + " " + pair("=".span(_ != '=')), "k|=v=w k| |=")
    check(ok, total, "text.split.at", pair("abcd".splitAt(1)) + " " + pair("ab".splitAt(9)) + " " + pair("ab".splitAt(-1)), "a|bcd ab| |ab")
    check(ok, total, "text.partition", pair("a1b2".partition(_.isDigit)), "12|ab")
    check(ok, total, "text.take.right", List(2, 0, -1, 9).map(n => "abc".takeRight(n)).mkString(","), "bc,,,abc")
    check(ok, total, "text.last.where", List(s.lastIndexWhere(_ == 'o'), s.lastIndexWhere(_ == 'o', 7), s.lastIndexWhere(_ == 'z')).mkString(","),
      "8,4,-1")
    check(ok, total, "text.pad", "7".padTo(3, '0') + "," + "1234".padTo(3, '0'), "700,1234")
    val blank = " \t x y\n "
    check(ok, total, "text.strip", List(blank.strip, blank.stripLeading, blank.stripTrailing).map(_.length.toString).mkString(",") + blank.isBlank + " \n".isBlank,
      "3,5,6falsetrue")
    check(ok, total, "text.region", List(s.regionMatches(true, 7, "a world", 2, 5), s.regionMatches(7, "a world", 2, 5), s.regionMatches(7, "World!", 0, 9))
      .mkString(","), "true,false,false")
    check(ok, total, "text.hash", List("", "a", "hello", "voidcraft").map(_.hashCode.toString).mkString(","), "0,97,99162322,-991367924")
    check(ok, total, "text.code.points", List("aé".codePointAt(1), "abc".codePointAt(0), "abc".codePointCount(0, 3)).mkString(","), "233,97,3")
    check(ok, total, "text.boolean", "TRUE".toBoolean.toString + "x".toBooleanOption.isEmpty + "false".toBooleanOption.contains(false), "truetruetrue")
    check(ok, total, "text.value.of", String.valueOf('c') + String.valueOf(12) + String.join("-", "a", "b", "c"), "c12a-b-c")
  }

  def builder(ok: Box, total: Box): Unit = {
    val b = new StringBuilder
    b.append("ab").append('c').append(12)
    b += 'd'
    b ++= "ef"
    check(ok, total, "text.builder", b.toString + "," + b.length + "," + b.charAt(3) + "," + b.nonEmpty + "," + b.indexOf("d"), "abc12def,8,1,true,5")
    b.setLength(3)
    b.insert(1, "--")
    check(ok, total, "text.builder.set", b.result() + "," + b.isEmpty, "a--bc,false")
    val same = b
    b.clear()
    same.append("x")
    check(ok, total, "text.builder.shared", b.toString + s"$b", "xx")
    val j = new java.lang.StringBuilder("ab")
    j.append(1.5).append(true).append("cd", 1, 2).deleteCharAt(0).reverse()
    check(ok, total, "text.builder.java", j.toString, "deurt5.1b")
  }

  def format(ok: Box, total: Box): Unit = {
    val (n, d, w) = (7, 1234.5678, "é")
    check(ok, total, "text.format.whole", f"$n%d|$n%03d|$n%5d|$n%-3d|${-n}%03d|${1234567}%,d|$n%+d", "7|007|    7|7  |-07|1,234,567|+7")
    check(ok, total, "text.format.fraction", f"$d%.2f|$d%.0f|$d%10.1f|$d%,.1f|${-0.5}%.1f|${2.0}%.3f|${0.125}%.2f|${1.005}%.2f",
      "1234.57|1235|    1234.6|1,234.6|-0.5|2.000|0.13|1.01")
    check(ok, total, "text.format.carry", f"${9.996}%.2f|${0.999}%.1f|${99.5}%.0f|${0.04}%.1f", "10.00|1.0|100|0.0")
    check(ok, total, "text.format.hex", f"${255}%02x|${10}%02X|${-1}%x|${(-1).toByte}%02x|${228}%04X", "ff|0A|ffffffff|ff|00E4")
    check(ok, total, "text.format.text", f"$w%s|$w%3s|$w%-3s|$n of $w%%", "é|  é|é  |7 of é%")
    check(ok, total, "text.format.call", "%s has %d (%.1f%%) of %2$d".format("a", 3, 2.25) + String.format("%05.1f", Double.box(2.5)), "a has 3 (2.3%) of 3002.5")
  }

  def numbers(ok: Box, total: Box): Unit = {
    check(ok, total, "text.rint", List(0.5, 1.5, 2.5, -0.5, -1.5, 2.4, 2.6).map(x => math.rint(x).toInt.toString).mkString(","), "0,2,2,0,-2,2,3")
    check(ok, total, "text.floor.mod", List(math.floorMod(7, 3), math.floorMod(-7, 3), math.floorMod(7, -3), Math.floorMod(-6, 3), math.floorDiv(-7, 3)).mkString(","),
      "1,2,-2,0,-3")
    check(ok, total, "text.radians", (math.toRadians(180.0) * 1000).toInt.toString + "," + math.round(math.toDegrees(math.toRadians(90.0))), "3141,90")
    check(ok, total, "text.radix", List(Integer.parseInt("ff", 16), Integer.parseInt("-101", 2), java.lang.Long.parseLong("zz", 36)).mkString(",") + "," +
      Integer.toString(-255, 16) + "," + java.lang.Long.toString(1295L, 36) + "," + Integer.toBinaryString(10), "255,-5,1295,-ff,zz,1010")
    check(ok, total, "text.radix.wrong", List("", "-", "12x", "99999999999").count(s => scala.util.Try(Integer.parseInt(s, 16)).isFailure).toString, "4")
    check(ok, total, "text.bits", List(Integer.highestOneBit(100), Integer.lowestOneBit(100), Integer.numberOfLeadingZeros(1), Integer.numberOfTrailingZeros(8),
      Integer.bitCount(255), Integer.rotateRight(1, 1), Integer.rotateLeft(3, 2)).mkString(","), "64,4,31,3,8,-2147483648,12")
    check(ok, total, "text.char", List(Character.digit('f', 16), Character.digit('g', 16), Character.digit('7', 8), '9'.asDigit).mkString(",") +
      Character.isISOControl('\t') + 'a'.isControl + Character.charCount(97), "15,-1,7,9truefalse1")
    check(ok, total, "text.double.compare", List(java.lang.Double.compare(1.0, 2.0), java.lang.Double.compare(2.0, 2.0)).mkString(",") + (1.0 / 4).isInfinite, "-1,0false")
  }

  def arrays(ok: Box, total: Box): Unit = {
    def ints(xs: Array[Int]): String = xs.toList.mkString(",")
    val a = Array(1, 2, 3, 4, 5)
    val b = a.clone()
    b(0) = 9
    check(ok, total, "text.array.clone", ints(a) + "|" + ints(b), "1,2,3,4,5|9,2,3,4,5")
    System.arraycopy(a, 0, a, 1, 4)
    check(ok, total, "text.array.copy", ints(a), "1,1,2,3,4")
    check(ok, total, "text.array.part", ints(java.util.Arrays.copyOfRange(b, 3, 7)) + "|" + ints(java.util.Arrays.copyOf(b, 2)), "4,5,0,0|9,2")
    val none = Array.emptyByteArray
    check(ok, total, "text.array.made", ints(Array.fill(3)(7)) + "|" + ints(Array.tabulate(4)(i => i * i)) + "|" + none.length, "7,7,7|0,1,4,9|0")
    val grid = Array.ofDim[Int](2, 3)
    grid(1)(2) = 5
    check(ok, total, "text.array.dims", grid.map(ints).mkString("|"), "0,0,0|0,0,5")
    check(ok, total, "text.array.pieces", b.grouped(2).map(ints).mkString("|") + "|" + ints(b.takeRight(2)) + "|" + ints(b.take(1).padTo(3, 0)), "9,2|3,4|5|4,5|9,0,0")
    check(ok, total, "text.array.bytes", new String("xabcx".getBytes("UTF-8"), 1, 3, "UTF-8"), "abc")
    check(ok, total, "text.array.equal", java.util.Arrays.equals(a, a.clone()).toString + java.util.Arrays.equals(a, b), "truefalse")
  }
}
