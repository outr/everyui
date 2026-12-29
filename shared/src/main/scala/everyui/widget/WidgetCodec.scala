package everyui.widget

import everyui.Color
import everyui.font.MaterialIcon

/** A widget's tree and its saved setup as text, to keep on the device between draws: each widget's last good tree is
  * drawn at once as the launcher asks, before its content answers. Words are kept as their length and themselves
  * ("5:hello"), numbers end at ";", so any words go through whole; a text that is not one of these reads as None,
  * which draws as nothing kept. */
object WidgetCodec {
  private val version = "w1|"

  def encode(node: WidgetNode): String = {
    val out = new StringBuilder(version)
    write(node, out)
    out.toString
  }

  def decode(text: String): Option[WidgetNode] = read(text, at => node(text, at))

  def encode(setup: WidgetSetup): String = {
    val out = new StringBuilder(version)
    words(setup.kind, out)
    count(setup.choices.size, out)
    setup.choices.toList.sorted.foreach(c => words(c, out))
    out.append(if (setup.countsOnly) '1' else '0')
    // after the rest, and only where it has some: a setup without settings is kept as it always was
    if (setup.settings.nonEmpty) {
      count(setup.settings.size, out)
      setup.settings.toList.sortBy(_._1).foreach { (k, v) =>
        words(k, out)
        words(v, out)
      }
    }
    out.toString
  }

  def decodeSetup(text: String): Option[WidgetSetup] = read(text, at => {
    val (kind, a) = wordsAt(text, at)
    val (n, b) = countAt(text, a)
    var next = b
    val choices = (0 until n).map { _ =>
      val (c, d) = wordsAt(text, next)
      next = d
      c
    }.toSet
    val countsOnly = flagAt(text, next)
    next += 1
    // none where the text ends there, as a setup kept before settings were offered does
    val settings =
      if (next == text.length) Map.empty[String, String]
      else {
        val (m, e) = countAt(text, next)
        next = e
        (0 until m).map { _ =>
          val (k, f) = wordsAt(text, next)
          val (v, g) = wordsAt(text, f)
          next = g
          k -> v
        }.toMap
      }
    (WidgetSetup(kind, choices, countsOnly, settings), next)
  })

  /** `body` from just past the version, the whole of `text` read by it, or None. */
  private def read[T](text: String, body: Int => (T, Int)): Option[T] =
    if (text == null || !text.startsWith(version)) None
    else try {
      val (value, end) = body(version.length)
      if (end == text.length) Some(value) else None
    }
    catch { case _: Exception => None }

  private def write(node: WidgetNode, out: StringBuilder): Unit = node match {
    case WidgetNode.Text(w, style, colour, lines, label) =>
      out.append('t')
      words(w, out)
      count(style.ordinal, out)
      coloured(colour, out)
      count(lines, out)
      words(label, out)
    case WidgetNode.Picture(source, size, label) =>
      out.append('p')
      pictured(source, out)
      number(size, out)
      words(label, out)
    case WidgetNode.Row(parts, gap, tap, ground, align) =>
      // the way its parts stand before it, only where they do not stand as they always did
      if (align != WidgetAlign.Centre) {
        out.append('y')
        count(align.ordinal, out)
      }
      // a capital where it has a ground, written after the rest: a tree without one is kept as it always was
      out.append(if (ground.isEmpty) 'r' else 'R')
      nodes(parts, out)
      number(gap, out)
      maybeTap(tap, out)
      ground.foreach(g => grounded(g, out))
    case WidgetNode.Column(parts, gap, tap, ground) =>
      out.append(if (ground.isEmpty) 'c' else 'C')
      nodes(parts, out)
      number(gap, out)
      maybeTap(tap, out)
      ground.foreach(g => grounded(g, out))
    case WidgetNode.Button(label, icon, tap) =>
      out.append('b')
      words(label, out)
      icon match {
        case Some(i) =>
          out.append('1')
          words(i.name, out)
          words(i.glyph, out)
        case None => out.append('0')
      }
      tapped(tap, out)
    case WidgetNode.Items(rows, empty) =>
      out.append('l')
      nodes(rows, out)
      words(empty, out)
    case WidgetNode.Spacer => out.append('s')
    case WidgetNode.Scaled(scale, inner) =>
      // a letter of its own, which a tree without it never has: such a tree is kept as it always was
      out.append('z')
      number(scale, out)
      write(inner, out)
    // (0.1.141, a letter of its own too)
    case WidgetNode.Shadowed(inner) =>
      out.append('x')
      write(inner, out)
    // a widget kept is drawn again with nothing moving, and the text stays one that every version reads
    case WidgetNode.Animated(_, inner) => write(inner, out)
    // letters of their own too (0.1.111). A version before them, which an app gone back to has, reads a tree with one as
    // nothing kept, and draws the widget from its content: better than rows run together or at other heights
    case WidgetNode.Divider => out.append('d')
    case WidgetNode.Heightened(least, inner) =>
      out.append('h')
      number(least, out)
      write(inner, out)
  }

  private def pictured(picture: WidgetPicture, out: StringBuilder): Unit = picture match {
    case WidgetPicture.Icon(icon) =>
      out.append('i')
      words(icon.name, out)
      words(icon.glyph, out)
    case WidgetPicture.Url(url) =>
      out.append('u')
      words(url, out)
    case WidgetPicture.Asset(path) =>
      out.append('a')
      words(path, out)
    case WidgetPicture.Disc(icon, colour) =>
      out.append('d')
      words(icon.name, out)
      words(icon.glyph, out)
      words(colour.toHexAlpha, out)
    // letters of their own (0.1.116): a version before them reads the tree as nothing kept
    case WidgetPicture.Data(base64) =>
      out.append('b')
      words(base64, out)
    case WidgetPicture.Round(inner) =>
      out.append('o')
      pictured(inner, out)
    case WidgetPicture.Letter(name, colour, ink) =>
      out.append('l')
      words(name, out)
      words(colour.toHexAlpha, out)
      out.append(if (ink.isEmpty) '0' else '1')
      ink.foreach(c => words(c.toHexAlpha, out))
  }

  // a role by its place, and an exact colour (0.1.141) with itself after it: a version before it reads the tree as
  // nothing kept
  private def coloured(colour: WidgetColour, out: StringBuilder): Unit = {
    count(colour.ordinal, out)
    colour match {
      case WidgetColour.Exact(c) => words(c.toHexAlpha, out)
      case _ => ()
    }
  }

  private def nodes(parts: Vector[WidgetNode], out: StringBuilder): Unit = {
    count(parts.size, out)
    parts.foreach(p => write(p, out))
  }

  private def grounded(ground: WidgetGround, out: StringBuilder): Unit = {
    coloured(ground.colour, out)
    number(ground.opacity, out)
    number(ground.radius, out)
    number(ground.padding, out)
    // two more flags where the sides have a room of their own, which a ground kept before them never has
    ground.exact match {
      case Some(c) =>
        out.append(if (ground.sides.isEmpty) '1' else '3')
        words(c.toHexAlpha, out)
      case None => out.append(if (ground.sides.isEmpty) '0' else '2')
    }
    ground.sides.foreach(s => number(s, out))
  }

  private def maybeTap(tap: Option[WidgetTap], out: StringBuilder): Unit = tap match {
    case Some(t) =>
      out.append('1')
      tapped(t, out)
    case None => out.append('0')
  }

  private def tapped(tap: WidgetTap, out: StringBuilder): Unit = tap match {
    case WidgetTap.Open(path) =>
      out.append('o')
      words(path, out)
    case WidgetTap.Action(name, args) =>
      out.append('a')
      words(name, out)
      count(args.size, out)
      args.toList.sortBy(_._1).foreach { (k, v) =>
        words(k, out)
        words(v, out)
      }
  }

  private def words(s: String, out: StringBuilder): Unit = out.append(s.length).append(':').append(s)
  private def count(n: Int, out: StringBuilder): Unit = out.append(n).append(';')
  private def number(d: Double, out: StringBuilder): Unit = out.append(d.toString).append(';')

  private def node(text: String, at: Int): (WidgetNode, Int) = text.charAt(at) match {
    case 't' =>
      val (w, a) = wordsAt(text, at + 1)
      val (style, b) = countAt(text, a)
      val (colour, c) = colourAt(text, b)
      val (lines, d) = countAt(text, c)
      val (label, e) = wordsAt(text, d)
      (WidgetNode.Text(w, WidgetText.fromOrdinal(style), colour, lines, label), e)
    case 'p' =>
      val (source, a) = pictureAt(text, at + 1)
      val (size, b) = numberAt(text, a)
      val (label, c) = wordsAt(text, b)
      (WidgetNode.Picture(source, size, label), c)
    case 'r' | 'R' =>
      val (parts, a) = nodesAt(text, at + 1)
      val (gap, b) = numberAt(text, a)
      val (tap, c) = maybeTapAt(text, b)
      val (ground, d) = maybeGroundAt(text, c, text.charAt(at) == 'R')
      (WidgetNode.Row(parts, gap, tap, ground), d)
    case 'y' =>
      val (align, a) = countAt(text, at + 1)
      node(text, a) match {
        case (row: WidgetNode.Row, b) => (row.copy(align = WidgetAlign.fromOrdinal(align)), b)
        case (other, _) => throw new IllegalArgumentException("no row to align: " + other)
      }
    case 'c' | 'C' =>
      val (parts, a) = nodesAt(text, at + 1)
      val (gap, b) = numberAt(text, a)
      val (tap, c) = maybeTapAt(text, b)
      val (ground, d) = maybeGroundAt(text, c, text.charAt(at) == 'C')
      (WidgetNode.Column(parts, gap, tap, ground), d)
    case 'b' =>
      val (label, a) = wordsAt(text, at + 1)
      val (icon, b) =
        if (flagAt(text, a)) {
          val (name, x) = wordsAt(text, a + 1)
          val (glyph, y) = wordsAt(text, x)
          (Some(MaterialIcon(name, glyph)), y)
        }
        else (None, a + 1)
      val (tap, c) = tapAt(text, b)
      (WidgetNode.Button(label, icon, tap), c)
    case 'l' =>
      val (rows, a) = nodesAt(text, at + 1)
      val (empty, b) = wordsAt(text, a)
      (WidgetNode.Items(rows, empty), b)
    case 's' => (WidgetNode.Spacer, at + 1)
    case 'z' =>
      val (scale, a) = numberAt(text, at + 1)
      val (inner, b) = node(text, a)
      (WidgetNode.Scaled(scale, inner), b)
    case 'x' =>
      val (inner, a) = node(text, at + 1)
      (WidgetNode.Shadowed(inner), a)
    case 'd' => (WidgetNode.Divider, at + 1)
    case 'h' =>
      val (least, a) = numberAt(text, at + 1)
      val (inner, b) = node(text, a)
      (WidgetNode.Heightened(least, inner), b)
    case other => throw new IllegalArgumentException("node " + other)
  }

  private def pictureAt(text: String, at: Int): (WidgetPicture, Int) = text.charAt(at) match {
    case 'i' =>
      val (name, x) = wordsAt(text, at + 1)
      val (glyph, y) = wordsAt(text, x)
      (WidgetPicture.Icon(MaterialIcon(name, glyph)), y)
    case 'u' =>
      val (url, x) = wordsAt(text, at + 1)
      (WidgetPicture.Url(url), x)
    case 'a' =>
      val (path, x) = wordsAt(text, at + 1)
      (WidgetPicture.Asset(path), x)
    case 'd' =>
      val (name, x) = wordsAt(text, at + 1)
      val (glyph, y) = wordsAt(text, x)
      val (hex, z) = wordsAt(text, y)
      (WidgetPicture.Disc(MaterialIcon(name, glyph), Color.fromHex(hex)), z)
    case 'b' =>
      val (base64, x) = wordsAt(text, at + 1)
      (WidgetPicture.Data(base64), x)
    case 'o' =>
      val (inner, x) = pictureAt(text, at + 1)
      (WidgetPicture.Round(inner), x)
    case 'l' =>
      val (name, x) = wordsAt(text, at + 1)
      val (colour, y) = exactAt(text, x)
      if (flagAt(text, y)) {
        val (ink, z) = exactAt(text, y + 1)
        (WidgetPicture.Letter(name, colour, Some(ink)), z)
      }
      else (WidgetPicture.Letter(name, colour), y + 1)
    case other => throw new IllegalArgumentException("picture " + other)
  }

  private def colourAt(text: String, at: Int): (WidgetColour, Int) = {
    val roles = WidgetColour.values
    val (place, a) = countAt(text, at)
    if (place == roles.length) {
      val (colour, b) = exactAt(text, a)
      (WidgetColour.Exact(colour), b)
    }
    else (roles(place), a)
  }

  private def exactAt(text: String, at: Int): (Color, Int) = {
    val (hex, a) = wordsAt(text, at)
    (Color.fromHex(hex), a)
  }

  private def nodesAt(text: String, at: Int): (Vector[WidgetNode], Int) = {
    val (n, a) = countAt(text, at)
    var next = a
    val parts = (0 until n).map { _ =>
      val (part, b) = node(text, next)
      next = b
      part
    }.toVector
    (parts, next)
  }

  private def maybeGroundAt(text: String, at: Int, has: Boolean): (Option[WidgetGround], Int) =
    if (!has) (None, at)
    else {
      val (colour, a) = colourAt(text, at)
      val (opacity, b) = numberAt(text, a)
      val (radius, c) = numberAt(text, b)
      val (padding, d) = numberAt(text, c)
      val sided = text.charAt(d) == '2' || text.charAt(d) == '3'
      val (exact, e) =
        if (text.charAt(d) == '3' || (!sided && flagAt(text, d))) {
          val (hex, x) = wordsAt(text, d + 1)
          (Some(Color.fromHex(hex)), x)
        }
        else (None, d + 1)
      val (sides, f) =
        if (sided) {
          val (s, x) = numberAt(text, e)
          (Some(s), x)
        }
        else (None, e)
      (Some(WidgetGround(colour, opacity, radius, padding, exact, sides)), f)
    }

  private def maybeTapAt(text: String, at: Int): (Option[WidgetTap], Int) =
    if (flagAt(text, at)) {
      val (tap, a) = tapAt(text, at + 1)
      (Some(tap), a)
    }
    else (None, at + 1)

  private def tapAt(text: String, at: Int): (WidgetTap, Int) = text.charAt(at) match {
    case 'o' =>
      val (path, a) = wordsAt(text, at + 1)
      (WidgetTap.Open(path), a)
    case 'a' =>
      val (name, a) = wordsAt(text, at + 1)
      val (n, b) = countAt(text, a)
      var next = b
      val args = (0 until n).map { _ =>
        val (k, c) = wordsAt(text, next)
        val (v, d) = wordsAt(text, c)
        next = d
        k -> v
      }.toMap
      (WidgetTap.Action(name, args), next)
    case other => throw new IllegalArgumentException("tap " + other)
  }

  private def wordsAt(text: String, at: Int): (String, Int) = {
    val colon = text.indexOf(':', at)
    val length = text.substring(at, colon).toInt
    if (length < 0) throw new IllegalArgumentException("length " + length)
    (text.substring(colon + 1, colon + 1 + length), colon + 1 + length)
  }

  private def countAt(text: String, at: Int): (Int, Int) = {
    val end = text.indexOf(';', at)
    (text.substring(at, end).toInt, end + 1)
  }

  private def numberAt(text: String, at: Int): (Double, Int) = {
    val end = text.indexOf(';', at)
    (text.substring(at, end).toDouble, end + 1)
  }

  private def flagAt(text: String, at: Int): Boolean = text.charAt(at) match {
    case '1' => true
    case '0' => false
    case other => throw new IllegalArgumentException("flag " + other)
  }
}
