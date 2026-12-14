package everyui.secure

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What the key stores' failures and levels come to, apart from the systems that give them: the Keychain's OSStatus
  * codes in words with their numbers kept, DPAPI's errors as protect or unprotect failures (a session with no signed-in
  * profile said as such, another account's or machine's only for an unprotect that looks like one), and an Android
  * key's security level as a kind, kept for the process and only ever lowered. */
class SecureKeyWordsSpec extends AnyWordSpec with Matchers {
  "The Keychain's failures" should {
    "say a session with no one signed in at the desktop, keeping the OSStatus" in {
      val m = KeychainStatus.failure("keep the key k", -25308).getMessage
      m should include("keep the key k")
      m should include("(OSStatus -25308)")
      m should include("the Keychain can't be used from this session (no signed-in desktop session)")
    }
    "word the common codes, and keep only the number of one it does not know" in {
      KeychainStatus.words(-25300).get should include("no such item")
      KeychainStatus.words(-25293).get should include("password")
      KeychainStatus.words(-128).get should include("canceled")
      KeychainStatus.words(-25291).get should include("no keychain")
      KeychainStatus.words(-12345) shouldBe None
      KeychainStatus.failure("read the key k", -12345).getMessage shouldBe
        "The Keychain could not read the key k (OSStatus -12345)"
    }
  }

  "DPAPI's failures" should {
    "write Win32 errors in decimal and HRESULTs in hex" in {
      DpapiFailure.number(2) shouldBe "2"
      DpapiFailure.number(13) shouldBe "13"
      DpapiFailure.number(0x8009000B) shouldBe "0x8009000B"
      DpapiFailure.number(0x80090345) shouldBe "0x80090345"
    }
    "say a protect with no signed-in profile is one, keeping the error and its text" in {
      Seq(2, 0x8009000B, 0x80090345, 1312).foreach { code =>
        val m = DpapiFailure.message(protect = true, code, "The system says why.")
        m should startWith("DPAPI could not protect a key")
        m should include("the account's DPAPI keys aren't available in this session (no signed-in profile)")
        m should include("error " + DpapiFailure.number(code) + ": The system says why.")
        m should not include "another account"
      }
    }
    "never call a protect another account's or another machine's" in {
      val m = DpapiFailure.message(protect = true, 13, "The data is invalid.")
      m shouldBe "DPAPI could not protect a key (error 13: The data is invalid.)"
      DpapiFailure.message(protect = true, 87, "") shouldBe "DPAPI could not protect a key (error 87)"
    }
    "call an unprotect another account's or another machine's only where it looks like one" in {
      DpapiFailure.message(protect = false, 13, "The data is invalid.") should include(
        "protected by another account's, or another machine's, DPAPI keys")
      DpapiFailure.message(protect = false, 0x8009000B, "") should include("another machine's")
      val noProfile = DpapiFailure.message(protect = false, 2, "")
      noProfile should include("aren't available in this session (no signed-in profile)")
      noProfile should not include "another account"
      DpapiFailure.message(protect = false, 87, "") shouldBe "DPAPI could not unprotect the key (error 87)"
    }
  }

  "An Android key's level" should {
    "be Hardware in StrongBox, the trusted environment or unknown but secure, Os in software" in {
      KeystoreLevel.kind(KeystoreLevel.StrongBox) shouldBe ((SecureKeyKind.Hardware, None))
      KeystoreLevel.kind(KeystoreLevel.TrustedEnvironment) shouldBe ((SecureKeyKind.Hardware, None))
      KeystoreLevel.kind(KeystoreLevel.UnknownSecure) shouldBe ((SecureKeyKind.Hardware, None))
      KeystoreLevel.kind(KeystoreLevel.Software) shouldBe ((SecureKeyKind.Os, None))
      KeystoreLevel.kindBefore31(true) shouldBe SecureKeyKind.Hardware
      KeystoreLevel.kindBefore31(false) shouldBe SecureKeyKind.Os
    }
    "be Os with a problem where the keystore does not know it, or gives one EveryUI does not" in {
      val (unknown, why) = KeystoreLevel.kind(KeystoreLevel.Unknown)
      unknown shouldBe SecureKeyKind.Os
      why.getOrElse("") should include("unknown")
      val (other, whyOther) = KeystoreLevel.kind(7)
      other shouldBe SecureKeyKind.Os
      whyOther.getOrElse("") should include("7")
    }
    "be the first key's, then only ever lowered, and a real key's in place of Unavailable" in {
      KeystoreLevel.next(None, SecureKeyKind.Hardware) shouldBe SecureKeyKind.Hardware
      KeystoreLevel.next(None, SecureKeyKind.Os) shouldBe SecureKeyKind.Os
      KeystoreLevel.next(Some(SecureKeyKind.Hardware), SecureKeyKind.Os) shouldBe SecureKeyKind.Os
      KeystoreLevel.next(Some(SecureKeyKind.Os), SecureKeyKind.Hardware) shouldBe SecureKeyKind.Os
      KeystoreLevel.next(Some(SecureKeyKind.Hardware), SecureKeyKind.Hardware) shouldBe SecureKeyKind.Hardware
      KeystoreLevel.next(Some(SecureKeyKind.Unavailable), SecureKeyKind.Hardware) shouldBe SecureKeyKind.Hardware
    }
  }

  "The probe key's alias" should {
    "be one no key's name can give" in {
      // Android's alias is "everyui-sk-" and the name: the probe's would need the name ".probe"
      SecureKeys.valid(".probe") shouldBe false
      SecureKeys.valid("probe") shouldBe true
      SecureKeys.seal(".probe", Array[Byte](1)).attempt.sync().isFailure shouldBe true
    }
  }
}
