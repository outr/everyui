package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What sbt-everyui writes for an app's quick settings tiles on Android (AndroidTiles): the manifest's entries, each
  * tile's service, and the rules. */
class AndroidTilesSpec extends AnyWordSpec with Matchers {
  private val chat = AndroidTile("quick_chat", "Chat & more", "@drawable/quick_chat", "/chat/new?from=tile&short=1")
  private val noted = AndroidTile("note", "@string/note", "@drawable/note", "/note")
  private val manifest =
    """<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example">
      |  <application android:label="Example">
      |    <activity android:name="com.example.Main" />
      |  </application>
      |</manifest>
      |""".stripMargin

  "The tiles' manifest entries" should {
    "go at the end of the application, each a service only the system may bind" in {
      val written = AndroidTiles.manifest(manifest, Seq(chat, noted)).toOption.get
      written should startWith(manifest.substring(0, manifest.indexOf("  </application>")))
      written should endWith("    </service>\n  </application>\n</manifest>\n")
      written.split("<service ").length shouldBe 3
      written.split("""android:exported="true" android:permission="android.permission.BIND_QUICK_SETTINGS_TILE"""")
        .length shouldBe 3
      written.split("android.service.quicksettings.action.QS_TILE").length shouldBe 3
      written should include("""<service android:name="everyui.launcher.generated.QuickChatTile" """ +
        """android:label="Chat &amp; more" android:icon="@drawable/quick_chat"""")
      written should include("""<meta-data android:name="everyui.tile" android:value="quick_chat" />""")
      written should include(
        """<meta-data android:name="everyui.tile.path" android:value="/chat/new?from=tile&amp;short=1" />""")
      written should include("""android:label="@string/note"""")
    }
    "be well formed" in {
      val written = AndroidTiles.manifest(manifest, Seq(chat, noted)).toOption.get
      val document = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(new java.io.ByteArrayInputStream(written.getBytes("UTF-8")))
      document.getElementsByTagName("service").getLength shouldBe 2
    }
    "leave a manifest as it is with no tiles" in {
      AndroidTiles.manifest(manifest, Nil) shouldBe Right(manifest)
      AndroidTiles.manifest("<manifest/>", Nil) shouldBe Right("<manifest/>")
    }
    "go beside the widgets' and what runs with the app closed" in {
      val widgets = AndroidWidgets.manifest(manifest, "com.example.Widgets",
        Seq(AndroidWidget("inbox", "Inbox", Seq("compact")))).toOption.get
      val both = AndroidTiles.manifest(widgets, Seq(chat)).toOption.get
      both should include("everyui.widget.generated.InboxWidgetReceiver")
      both should include("everyui.launcher.generated.QuickChatTile")
    }
    "refuse a manifest with no application, or one that declares EveryUI's tiles itself" in {
      AndroidTiles.manifest("<manifest/>", Seq(chat)).isLeft shouldBe true
      val already = AndroidTiles.manifest(manifest, Seq(chat)).toOption.get
      AndroidTiles.manifest(already, Seq(noted)).isLeft shouldBe true
    }
  }

  "The services and rules" should {
    "name each tile's service after its key, and keep it" in {
      AndroidTiles.serviceClass("quick_chat") shouldBe "everyui.launcher.generated.QuickChatTile"
      val source = AndroidTiles.serviceSource(chat)
      source should startWith("package everyui.launcher.generated\n")
      source should include("class QuickChatTile extends everyui.render.LauncherTile")
      val rules = AndroidTiles.rules(Seq(chat, noted))
      rules should include("-keep class everyui.launcher.generated.QuickChatTile { *; }")
      rules should include("-keep class everyui.launcher.generated.NoteTile { *; }")
    }
  }

  "The build's tiles" should {
    "be refused where they cannot be written" in {
      AndroidTiles.problems(Nil) shouldBe Nil
      AndroidTiles.problems(Seq(chat, noted)) shouldBe Nil
      AndroidTiles.problems(Seq(chat, chat)) should have size 1
      AndroidTiles.problems(Seq(chat, chat.copy(key = "quick__chat"))) should have size 1
      AndroidTiles.problems(Seq(chat.copy(key = "QuickChat"))) should have size 1
      AndroidTiles.problems(Seq(chat.copy(label = " "))) should have size 1
      AndroidTiles.problems(Seq(chat.copy(icon = "quick_chat.png"))) should have size 1
      AndroidTiles.problems(Seq(chat.copy(path = "chat/new"))) should have size 1
    }
  }
}
