package everyui.render

import androidx.media3.common.{Format, MimeTypes}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a text track says it is written in (`MediaTrack.format`), where Media3 parses subtitles as it extracts them and
  * says the track is its own cues, the type it was written in moved to its codecs. */
class TextTypeSpec extends AnyWordSpec with Matchers {
  private def track(sample: String, codecs: String = null): Format =
    new Format.Builder().setSampleMimeType(sample).setCodecs(codecs).build()

  "A text track's type" should {
    "be the one it was written in where Media3 parsed it into cues" in {
      ExoMedia.written(ExoMedia.textType(track(MimeTypes.APPLICATION_MEDIA3_CUES, MimeTypes.APPLICATION_VOBSUB))) shouldBe
        "VobSub"
      ExoMedia.written(ExoMedia.textType(track(MimeTypes.APPLICATION_MEDIA3_CUES, MimeTypes.APPLICATION_PGS))) shouldBe "PGS"
      ExoMedia.written(ExoMedia.textType(track(MimeTypes.APPLICATION_MEDIA3_CUES, MimeTypes.APPLICATION_SUBRIP))) shouldBe
        "SRT"
    }
    "be its own type where it was not parsed into cues" in {
      ExoMedia.written(ExoMedia.textType(track(MimeTypes.APPLICATION_PGS))) shouldBe "PGS"
      ExoMedia.written(ExoMedia.textType(track(MimeTypes.TEXT_VTT))) shouldBe "VTT"
    }
    "be none where cues say nothing of what they were" in {
      ExoMedia.written(ExoMedia.textType(track(MimeTypes.APPLICATION_MEDIA3_CUES))) shouldBe ""
    }
  }
}
