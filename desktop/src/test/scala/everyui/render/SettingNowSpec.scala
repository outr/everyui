package everyui.render

import everyui.FxSpec

/** A setting written before `Platform.saveSettingNow` returns, for what must outlive a crash a moment later (a
  * crash-loop counter): kept, read back by `setting` as `saveSetting`'s are, "" forgetting it, and said to be written. */
class SettingNowSpec extends FxSpec {
  private val name = "everyui.spec.settingNow"

  "Platform.saveSettingNow" should {
    "keep a value before it returns, and say so" in {
      try {
        Platform.saveSettingNow(name, "3") shouldBe true
        Platform.setting(name) shouldBe "3"
        Platform.saveSettingNow(name, "4") shouldBe true
        Platform.setting(name) shouldBe "4"
      } finally Platform.saveSetting(name, "")
    }
    "forget a value given \"\"" in {
      Platform.saveSetting(name, "kept")
      Platform.saveSettingNow(name, "") shouldBe true
      Platform.setting(name) shouldBe ""
    }
  }
}
