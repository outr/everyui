package everyui.file

import everyui.FxSpec
import everyui.async.Task

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

/** Where a photo or a video was taken, blanked in its bytes (`PhotoPlace.blank`, `PickedFile.withoutPlace`): each kind of
  * file made here byte by byte, with a place in it, without one, and broken. What comes back is as long as what went in,
  * says no place, is the right way up still, and what went in is untouched. */
class PhotoPlaceSpec extends FxSpec {
  // ── bytes ──────────────────────────────────────────────────────────────

  private def latin(s: String): Array[Byte] = s.getBytes("ISO-8859-1")
  private def bytes(values: Int*): Array[Byte] = values.map(_.toByte).toArray
  private def join(parts: Array[Byte]*): Array[Byte] = {
    val out = new ByteArrayOutputStream()
    parts.foreach(p => out.write(p, 0, p.length))
    out.toByteArray
  }
  private def short(v: Int, little: Boolean = false): Array[Byte] =
    if (little) bytes(v & 255, (v >> 8) & 255) else bytes((v >> 8) & 255, v & 255)
  private def int(v: Int, little: Boolean = false): Array[Byte] = {
    val big = bytes((v >>> 24) & 255, (v >>> 16) & 255, (v >>> 8) & 255, v & 255)
    if (little) big.reverse else big
  }
  private def zeros(n: Int): Array[Byte] = new Array[Byte](n)

  private def holds(all: Array[Byte], part: Array[Byte]): Boolean = all.toSeq.indexOfSlice(part.toSeq) >= 0
  private def holds(all: Array[Byte], words: String): Boolean = holds(all, latin(words))

  // ── EXIF ───────────────────────────────────────────────────────────────

  // 40° 26' 46.51", which no other bytes here are
  private def latitude(little: Boolean): Array[Byte] =
    join(int(40, little), int(1, little), int(26, little), int(1, little), int(4651, little), int(100, little))

  private def entry(tag: Int, kind: Int, count: Int, value: Array[Byte], little: Boolean): Array[Byte] =
    join(short(tag, little), short(kind, little), int(count, little), value.padTo(4, 0.toByte))

  private val Taken = "2026:12:24 10:11:12\u0000"

  /** A TIFF: at 8 a directory of the orientation (6), the date and (with `gps`) the GPS directory, then what they name.
    * `after` is where it says the next directory is. */
  private def tiff(little: Boolean, gps: Boolean, after: Int = 0): Array[Byte] = {
    val entries = if (gps) 3 else 2
    val date = 8 + 2 + entries * 12 + 4
    val directory = date + Taken.length
    val values = directory + 2 + 3 * 12 + 4
    val head = join(latin(if (little) "II" else "MM"), short(42, little), int(8, little), short(entries, little),
      entry(0x0112, 3, 1, short(6, little), little), entry(0x0132, 2, Taken.length, int(date, little), little),
      if (gps) entry(0x8825, 4, 1, int(directory, little), little) else zeros(0), int(after, little), latin(Taken))
    if (!gps) head
    else join(head, short(3, little), entry(0, 1, 4, bytes(2, 3, 0, 0), little), entry(1, 2, 2, latin("N\u0000"), little),
      entry(2, 5, 3, int(values, little), little), int(0, little), latitude(little))
  }

  /** The orientation a reader finds in the TIFF that begins at `base`. */
  private def orientation(all: Array[Byte], base: Int): Int = {
    val little = all(base) == 'I'.toByte
    def two(at: Int): Int = {
      val a = all(base + at) & 255
      val b = all(base + at + 1) & 255
      if (little) a + b * 256 else a * 256 + b
    }
    val count = two(8)
    (0 until count).map(i => 10 + i * 12).find(at => two(at) == 0x0112).map(at => two(at + 8)).getOrElse(-1)
  }

  private def tiffAt(all: Array[Byte]): Int = {
    val little = all.toSeq.indexOfSlice(latin("II*\u0000").toSeq)
    if (little >= 0) little else all.toSeq.indexOfSlice(latin("MM\u0000*").toSeq)
  }

  // ── XMP and IPTC ───────────────────────────────────────────────────────

  private def xmp(inside: String, attributes: String = ""): String =
    "<?xpacket begin=\"\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?><x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF " +
      "xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"><rdf:Description rdf:about=\"\" " +
      "xmlns:exif=\"http://ns.adobe.com/exif/1.0/\" tiff:Orientation=\"6\"" + attributes + ">" + inside +
      "</rdf:Description></rdf:RDF></x:xmpmeta><?xpacket end=\"w\"?>"

  private val placed: String = xmp("<exif:GPSLongitude>79,58.93W</exif:GPSLongitude><dc:title>Bridge</dc:title>" +
    "<Iptc4xmpExt:LocationShown><rdf:Bag><rdf:li rdf:parseType=\"Resource\"><Iptc4xmpExt:City>Pittsburgh" +
    "</Iptc4xmpExt:City></rdf:li></rdf:Bag></Iptc4xmpExt:LocationShown>",
    " exif:GPSLatitude=\"40,26.77N\" photoshop:Country='Ruritania'")

  private def field(number: Int, words: String): Array[Byte] =
    join(bytes(0x1c, 2, number), short(words.length), latin(words))

  private val iptc: Array[Byte] = join(field(5, "Bridge"), field(90, "Pittsburgh"), field(101, "Ruritania"))

  private def resource(number: Int, held: Array[Byte]): Array[Byte] =
    join(latin("8BIM"), short(number), zeros(2), int(held.length), held, zeros(held.length % 2))

  // ── a JPEG ─────────────────────────────────────────────────────────────

  private def segment(marker: Int, held: Array[Byte]): Array[Byte] = join(bytes(0xff, marker), short(held.length + 2), held)
  private def exif(t: Array[Byte]): Array[Byte] = segment(0xe1, join(latin("Exif\u0000\u0000"), t))
  private def xmpSegment(x: String): Array[Byte] = segment(0xe1, latin("http://ns.adobe.com/xap/1.0/\u0000" + x))
  private val scan: Array[Byte] = join(segment(0xda, bytes(1, 1, 0, 0, 63, 0)), bytes(12, 0xff, 0, 34, 0xff, 0xd0, 56))

  private def jpeg(segments: Array[Byte]*): Array[Byte] =
    join(bytes(0xff, 0xd8), join(segments*), segment(0xdb, zeros(65)), scan, bytes(0xff, 0xd9))

  // ── what is expected ───────────────────────────────────────────────────

  /** `all` blanked: as long as it was, `all` itself as it was, and with nothing left to find. */
  private def cleaned(all: Array[Byte]): Array[Byte] = {
    val before = all.toList
    val clean = PhotoPlace.blank(all) match {
      case PlaceResult.PlaceRemoved(b) => b
      case other => fail("no place was removed: " + other)
    }
    all.toList shouldBe before
    clean.length shouldBe all.length
    PhotoPlace.blank(clean) shouldBe PlaceResult.NoPlace
    clean
  }

  private def none(all: Array[Byte]): Unit = {
    val before = all.toList
    PhotoPlace.blank(all) shouldBe PlaceResult.NoPlace
    all.toList shouldBe before
  }

  private def unread(all: Array[Byte]): Unit = PhotoPlace.blank(all) match {
    case PlaceResult.PlaceUnread(why) => why should not be empty
    case other => fail("read, where it cannot be: " + other)
  }

  // the XMP's place gone, and its other words there
  private def xmpGone(clean: Array[Byte]): Unit = {
    List("GPSLatitude", "40,26.77N", "GPSLongitude", "79,58.93W", "Ruritania", "Pittsburgh", "LocationShown")
      .foreach(w => withClue(w + ": ")(holds(clean, w) shouldBe false))
    List("tiff:Orientation=\"6\"", "<dc:title>Bridge</dc:title>", "</rdf:Description>")
      .foreach(w => withClue(w + ": ")(holds(clean, w) shouldBe true))
  }

  "A JPEG" should {
    "lose its GPS in either byte order, and keep its orientation, its date and its picture" in {
      List(true, false).foreach { little =>
        val photo = jpeg(exif(tiff(little, gps = true)))
        holds(photo, latitude(little)) shouldBe true
        val clean = cleaned(photo)
        holds(clean, latitude(little)) shouldBe false
        orientation(clean, tiffAt(clean)) shouldBe 6
        holds(clean, Taken) shouldBe true
        holds(clean, scan) shouldBe true
      }
    }

    "be as it was where it says no place" in {
      none(jpeg())
      none(jpeg(exif(tiff(little = true, gps = false))))
      none(jpeg(xmpSegment(xmp("<dc:title>Bridge</dc:title>"))))
    }

    "lose the place in its XMP, as attributes, elements and all an element holds" in {
      xmpGone(cleaned(jpeg(xmpSegment(placed))))
    }

    "lose the place in extended XMP, though it is cut in the middle of one" in {
      val whole = latin(placed)
      val cut = placed.indexOf("79,58") + 3
      def piece(from: Int, until: Int): Array[Byte] = segment(0xe1, join(
        latin("http://ns.adobe.com/xmp/extension/\u0000" + "0123456789ABCDEF" * 2), int(whole.length), int(from),
        whole.slice(from, until)))
      // the pieces may come in any order
      val clean = cleaned(jpeg(piece(cut, whole.length), piece(0, cut)))
      List("GPSL", "58.93W", "Ruritania", "Pittsburgh").foreach(w => holds(clean, w) shouldBe false)
      unread(jpeg(piece(0, cut)))
      unread(jpeg(piece(cut, whole.length)))
    }

    "lose the city and the country in its IPTC, though a resource runs over two segments" in {
      val held = join(resource(0x0404, iptc), resource(0x03ed, zeros(16)))
      def app13(b: Array[Byte]): Array[Byte] = segment(0xed, join(latin("Photoshop 3.0\u0000"), b))
      List(jpeg(app13(held)), jpeg(app13(held.take(40)), app13(held.drop(40)))).foreach { photo =>
        val clean = cleaned(photo)
        holds(clean, "Pittsburgh") shouldBe false
        holds(clean, "Ruritania") shouldBe false
        holds(clean, "Bridge") shouldBe true
      }
    }

    "lose the place in what a phone puts after it: a second picture, and a moving photo's video" in {
      val first = jpeg(exif(tiff(little = true, gps = false)))
      val second = cleaned(join(first, jpeg(exif(tiff(little = false, gps = true)))))
      holds(second, latitude(little = false)) shouldBe false
      val moving = cleaned(join(first, video(udta = box("\u00a9xyz", join(short(17), short(0x15c7), latin("+40.446-079.982/"))))))
      holds(moving, "+40.446") shouldBe false
      none(join(first, zeros(10)))
      unread(join(first, latin("who knows what this is")))
    }

    "not be read where it is cut short or put together wrongly" in {
      val photo = jpeg(exif(tiff(little = true, gps = true)))
      (0 until photo.length).foreach(n => withClue("the first " + n + " bytes: ")(unread(photo.take(n))))
      // a directory that leads back to itself, one outside its block, and a value outside it
      unread(jpeg(exif(tiff(little = true, gps = false, after = 8))))
      unread(jpeg(exif(tiff(little = true, gps = false, after = 5000))))
      unread(jpeg(exif(tiff(little = true, gps = true).dropRight(1))))
      unread(jpeg(exif(latin("not a TIFF at all"))))
      unread(jpeg(xmpSegment(placed.dropRight(60))))
      unread(jpeg(xmpSegment("<a b=c></a>")))
      unread(jpeg(segment(0xe1, join(latin("http://ns.adobe.com/xap/1.0/\u0000"), placed.getBytes("UTF-16LE")))))
      // a segment said to be longer than the file
      val long = photo.clone()
      long(4) = 0x7f
      unread(long)
    }
  }

  "A TIFF" should {
    "lose its GPS" in {
      List(true, false).foreach { little =>
        val clean = cleaned(tiff(little, gps = true))
        holds(clean, latitude(little)) shouldBe false
        orientation(clean, 0) shouldBe 6
      }
      none(tiff(little = true, gps = false))
    }
  }

  // ── PNG ────────────────────────────────────────────────────────────────

  private def chunk(kind: String, held: Array[Byte]): Array[Byte] = {
    val crc = new CRC32()
    crc.update(join(latin(kind), held))
    join(int(held.length), latin(kind), held, int(crc.getValue.toInt))
  }

  private def png(chunks: Array[Byte]*): Array[Byte] = join(bytes(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a),
    chunk("IHDR", join(int(1), int(1), bytes(8, 0, 0, 0, 0))), join(chunks*), chunk("IDAT", bytes(1, 2, 3)),
    chunk("IEND", zeros(0)))

  // each chunk's checksum is that of what it holds
  private def sealedRight(all: Array[Byte]): Unit = {
    var i = 8
    while (i < all.length) {
      val length = java.nio.ByteBuffer.wrap(all, i, 4).getInt
      all.slice(i, i + 12 + length).toList shouldBe chunk(new String(all, i + 4, 4, "ISO-8859-1"),
        all.slice(i + 8, i + 8 + length)).toList
      i += 12 + length
    }
  }

  "A PNG" should {
    "lose its GPS and its XMP's place, its checksums made again" in {
      val text = latin("XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000" + placed)
      val clean = cleaned(png(chunk("eXIf", tiff(little = false, gps = true)), chunk("iTXt", text)))
      holds(clean, latitude(little = false)) shouldBe false
      orientation(clean, tiffAt(clean)) shouldBe 6
      xmpGone(clean)
      sealedRight(clean)
    }

    "lose a text by the name of a place, and keep the others" in {
      val clean = cleaned(png(chunk("tEXt", latin("exif:GPSLatitude\u000040/1, 26/1")), chunk("tEXt", latin("Title\u0000Bridge"))))
      holds(clean, "40/1") shouldBe false
      holds(clean, "Bridge") shouldBe true
      sealedRight(clean)
    }

    "be as it was where it says no place" in {
      none(png())
      none(png(chunk("tEXt", latin("Title\u0000Bridge")), chunk("eXIf", tiff(little = true, gps = false))))
    }

    "not be read where its XMP is compressed, or it is cut short" in {
      unread(png(chunk("iTXt", latin("XML:com.adobe.xmp\u0000\u0001\u0000\u0000\u0000x"))))
      unread(png(chunk("zTXt", latin("Raw profile type exif\u0000\u0000x"))))
      val picture = png(chunk("eXIf", tiff(little = true, gps = true)))
      (0 until picture.length).foreach(n => withClue("the first " + n + " bytes: ")(unread(picture.take(n))))
    }
  }

  // ── WebP and GIF ───────────────────────────────────────────────────────

  private def riff(chunks: (String, Array[Byte])*): Array[Byte] = {
    val held = join(chunks.map(c => join(latin(c._1), int(c._2.length, little = true), c._2, zeros(c._2.length % 2)))*)
    join(latin("RIFF"), int(held.length + 4, little = true), latin("WEBP"), held)
  }

  "A WebP" should {
    "lose its GPS and its XMP's place" in {
      val clean = cleaned(riff("VP8 " -> bytes(1, 2, 3), "EXIF" -> tiff(little = true, gps = true), "XMP " -> latin(placed)))
      holds(clean, latitude(little = true)) shouldBe false
      orientation(clean, tiffAt(clean)) shouldBe 6
      xmpGone(clean)
    }

    "be as it was where it says no place, and not be read cut short" in {
      none(riff("VP8 " -> bytes(1, 2, 3)))
      val picture = riff("VP8 " -> bytes(1, 2, 3), "EXIF" -> tiff(little = true, gps = true))
      (0 until picture.length).foreach(n => withClue("the first " + n + " bytes: ")(unread(picture.take(n))))
    }
  }

  "A GIF" should {
    def gif(extension: Array[Byte]): Array[Byte] = join(latin("GIF89a"), short(1, little = true), short(1, little = true),
      bytes(0x80, 0, 0), zeros(6), extension, bytes(0x2c, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x44, 1, 0, 0x3b))
    def packet(x: String): Array[Byte] = join(bytes(0x21, 0xff, 11), latin("XMP DataXMP" + x), bytes(1),
      (0 to 255).map(i => (255 - i).toByte).toArray, bytes(0))

    "lose its XMP's place" in {
      xmpGone(cleaned(gif(packet(placed))))
    }

    "be as it was where it says no place, and not be read cut short" in {
      none(gif(zeros(0)))
      none(gif(packet(xmp(""))))
      unread(gif(packet(placed)).dropRight(1))
      unread(gif(packet(placed)).take(300))
    }
  }

  // ── boxes: HEIC, MP4 and MOV ───────────────────────────────────────────

  private def box(kind: String, held: Array[Byte]*): Array[Byte] = {
    val all = join(held*)
    join(int(all.length + 8), latin(kind), all)
  }

  /** A HEIC whose EXIF (cut in two in the file) and XMP are in its "mdat", or its EXIF alone in its "idat". */
  private def heic(t: Array[Byte], x: String, inside: Boolean = false, reach: Int = 0): Array[Byte] = {
    val exif = join(int(6), latin("Exif\u0000\u0000"), t)
    val packet = latin(x)
    def infe(id: Int, kind: String, rest: String): Array[Byte] =
      box("infe", bytes(2, 0, 0, 0), short(id), short(0), latin(kind), latin(rest))
    def meta(at: Int): Array[Byte] = {
      def extents(pieces: (Int, Int)*): Array[Byte] =
        join(short(pieces.length), join(pieces.map(p => join(int(p._1), int(p._2)))*))
      val places =
        if (inside) join(short(1), short(7), short(1), short(0), extents((0, exif.length + reach)))
        else join(short(2), short(7), short(0), short(0), extents((at, 20), (at + 20 + packet.length, exif.length - 20 + reach)),
          short(8), short(0), short(0), extents((at + 20, packet.length)))
      val names = if (inside) join(short(1), infe(7, "Exif", "\u0000"))
        else join(short(2), infe(7, "Exif", "\u0000"), infe(8, "mime", "\u0000application/rdf+xml\u0000"))
      box("meta", zeros(4), box("hdlr", zeros(8), latin("pict"), zeros(13)), box("iinf", zeros(4), names),
        box("iloc", bytes(1, 0, 0, 0, 0x44, 0), places), if (inside) box("idat", exif) else zeros(0))
    }
    val kind = box("ftyp", latin("heic"), zeros(4), latin("mif1heic"))
    val data = if (inside) zeros(4) else join(exif.take(20), packet, exif.drop(20))
    join(kind, meta(kind.length + meta(0).length + 8), box("mdat", data))
  }

  private def video(udta: Array[Byte] = zeros(0), meta: Array[Byte] = zeros(0), tracks: Array[Byte] = zeros(0)): Array[Byte] =
    join(box("ftyp", latin("isom"), zeros(4), latin("mp42")), box("moov", box("mvhd", zeros(100)), tracks,
      if (udta.isEmpty) zeros(0) else box("udta", udta), meta), box("mdat", bytes(1, 2, 3, 4)))

  private def track(handler: String, format: String, held: String): Array[Byte] = box("trak", box("mdia",
    box("hdlr", zeros(8), latin(handler), zeros(13)),
    box("minf", box("stbl", box("stsd", zeros(4), int(1), box(format, zeros(8), latin(held)))))))

  "A HEIC" should {
    "lose its GPS and its XMP's place, wherever its parts are" in {
      List(true, false).foreach { little =>
        val clean = cleaned(heic(tiff(little, gps = true), placed))
        holds(clean, latitude(little)) shouldBe false
        // the EXIF is in two pieces, the XMP between them: put together again, it is the right way up
        val second = clean.toSeq.indexOfSlice(latin("<?xpacket end=\"w\"?>").toSeq) + 19
        val first = second - placed.length - 20
        orientation(join(clean.slice(first + 10, first + 20), clean.drop(second)), 0) shouldBe 6
        xmpGone(clean)
        val inside = cleaned(heic(tiff(little, gps = true), "", inside = true))
        holds(inside, latitude(little)) shouldBe false
        orientation(inside, tiffAt(inside)) shouldBe 6
      }
    }

    "be as it was where it says no place" in {
      none(heic(tiff(little = false, gps = false), xmp("")))
      none(heic(tiff(little = false, gps = false), "", inside = true))
    }

    "not be read where a part is outside it, or it is cut short" in {
      unread(heic(tiff(little = false, gps = true), placed, reach = 1000))
      unread(heic(tiff(little = false, gps = true), "", inside = true, reach = 1))
      val picture = heic(tiff(little = false, gps = true), placed)
      List(8, 11, 12, 30, 100, picture.length - 1).foreach(n => unread(picture.take(n)))
    }
  }

  "A video" should {
    "lose the place Android writes" in {
      val clean = cleaned(video(udta = join(box("\u00a9xyz", short(16), short(0x15c7), latin("+40.446-079.982/")),
        box("\u00a9nam", short(6), short(0), latin("Bridge")), box("loci", zeros(6), latin("Pittsburgh\u0000"), int(1234567)))))
      List("+40.446", "Pittsburgh").foreach(w => holds(clean, w) shouldBe false)
      holds(clean, "Bridge") shouldBe true
    }

    "lose the place an iPhone writes, and keep its other keys" in {
      def key(name: String): Array[Byte] = box("mdta", latin(name))
      def item(number: Int, words: String): Array[Byte] =
        join(int(16 + 8 + words.length), int(number), box("data", int(1), int(0), latin(words)))
      val meta = box("meta", box("hdlr", zeros(8), latin("mdta"), zeros(12)),
        box("keys", zeros(4), int(3), key("com.apple.quicktime.make"), key("com.apple.quicktime.location.ISO6709"),
          key("com.apple.quicktime.creationdate")),
        box("ilst", item(1, "Apple"), item(2, "+40.4460-079.9820+223.000/"), item(3, "2026-12-24T10:11:12-0500")))
      val clean = cleaned(video(meta = meta))
      holds(clean, "+40.4460") shouldBe false
      List("Apple", "2026-12-24T10:11:12-0500").foreach(w => holds(clean, w) shouldBe true)
    }

    "be as it was where it says no place" in {
      none(video())
      none(video(tracks = join(track("vide", "hvc1", ""), track("soun", "mp4a", ""),
        track("meta", "mebx", "com.apple.quicktime.video-orientation"))))
    }

    "not be read where a track may say it, or it is cut short" in {
      unread(video(tracks = track("meta", "gpmd", "")))
      unread(video(tracks = track("meta", "mebx", "com.apple.quicktime.location.ISO6709")))
      val film = video(udta = box("\u00a9xyz", short(16), short(0), latin("+40.446-079.982/")))
      // (but where it ends with the box before its pictures, 12 bytes from its end, which is a whole file of itself)
      (0 until film.length).filter(_ != film.length - 12).foreach(n => withClue("the first " + n + " bytes: ")(unread(film.take(n))))
    }
  }

  "Anything else" should {
    "not be read, but for a BMP, which has nowhere to say it" in {
      unread(zeros(0))
      unread(zeros(100))
      unread(latin("%PDF-1.7 and the rest of a document"))
      none(join(latin("BM"), int(58, little = true), zeros(4), int(54, little = true), int(40, little = true), zeros(40)))
    }
  }

  "A picked photo" should {
    def completed[T](task: Task[T]): T = {
      var got: Option[T] = None
      fx(task.map(t => got = Some(t)).startUnit())
      eventually(got.nonEmpty) shouldBe true
      got.get
    }
    def picked(all: Array[Byte]): PickedFile =
      PickedFile("me.jpg", 0L, "image/jpeg", Task.pure(all), Some("file:/me.jpg"), Some((_, _) => Task.pure(all)))

    "be given without its place, its size and its pieces those of the blanked bytes" in {
      val photo = jpeg(exif(tiff(little = true, gps = true)))
      val clean = completed(picked(photo).withoutPlace).get
      clean.name shouldBe "me.jpg"
      clean.preview shouldBe Some("file:/me.jpg")
      clean.size shouldBe photo.length.toLong
      val whole = completed(clean.bytes)
      holds(whole, latitude(little = true)) shouldBe false
      completed(clean.read(10L, 50)).toList shouldBe whole.slice(10, 60).toList
      completed(clean.read(0L, photo.length + 5)).toList shouldBe whole.toList
    }

    "be nothing where it cannot be read, and itself where it says no place" in {
      completed(picked(latin("not a photo at all")).withoutPlace) shouldBe None
      val photo = jpeg()
      completed(completed(picked(photo).withoutPlace).get.bytes).toList shouldBe photo.toList
    }
  }
}
