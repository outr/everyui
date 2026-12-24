package everyui.render

import everyui.update.{UpdateSource, UpdateWhen}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** An update on its way as it is kept from one process to the next (`UpdateRecord`), and where its file comes from
  * (`UpdateOrigin`). */
class UpdateRecordSpec extends AnyWordSpec with Matchers {
  private val record = UpdateRecord(UpdateRecord.fetching, 10L, "ab", UpdateWhen.WhenUnused, unmetered = true)

  "An update's record" should {
    "be read as it was written" in {
      val all = record :: UpdateWhen.values.toList.map(w => UpdateRecord(UpdateRecord.installing, 1L << 33, "cd", w,
        unmetered = false, asked = true, session = 77, fromCode = 12L, fromName = "1.2 beta"))
      all.foreach(r => UpdateRecord.read(r.written) shouldBe Some(r))
    }
    "be none where there is none, or it is damaged" in {
      List("", "fetching", record.written.replace("10", "ten"), record.written + "\nmore")
        .foreach(UpdateRecord.read(_) shouldBe None)
    }
    "be done once a newer version than the one that handed it over runs" in {
      val handed = record.copy(phase = UpdateRecord.installing, fromCode = 7L)
      handed.installed(8L) shouldBe true
      handed.installed(7L) shouldBe false
      record.installed(8L) shouldBe false
    }
  }

  "An update's origin" should {
    "be read as it was written" in {
      val all = List(UpdateSource.FromPath("/data/local/tmp/a b.apk"), UpdateSource.FromAddress("https://a.example/x?y=1 2"),
        UpdateSource.FromAddress("https://a.example/x", Map("Authorization" -> "Bearer a b+c%", "X-Empty" -> "")))
      all.foreach(s => UpdateOrigin.read(UpdateOrigin.written(s)) shouldBe Some(s))
    }
    "be none where it could not be unsealed" in {
      UpdateOrigin.read("") shouldBe None
    }
  }
}
