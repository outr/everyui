package everyui.qt

import everyui.render.Platform
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** `Platform.online` on Qt follows the system's network as Qt's network information says it (Voidcraft's desktop audit:
  * it was always true, so going offline was noticed only as a socket failed): QNetworkInformation's reachability,
  * disconnected false, the local network, a site's or the internet's true, and one it does not know leaving what the
  * app had. The reachability is a spec's own here (`eui_test_reachability`, a fake backend standing in for the system's,
  * whose NetworkManager this machine's specs leave alone), told to the layer as QNetworkInformation tells it. */
class QtOnlineSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  // QNetworkInformation::Reachability
  private val Unknown = 0
  private val Disconnected = 1
  private val Local = 2
  private val Site = 3
  private val Online = 4

  "Platform.online on Qt" should {
    "follow the system's reachability, each change told once" in {
      Abi.eui_test_reachability(Online)
      Abi.eui_test_pump(50.0)
      Platform.online() shouldBe true
      Abi.eui_online() shouldBe 1
      var heard = List.empty[Boolean]
      Platform.online.attach(on => heard = heard :+ on)
      Abi.eui_test_reachability(Disconnected)
      Abi.eui_test_pump(50.0)
      Platform.online() shouldBe false
      Abi.eui_online() shouldBe 0
      Abi.eui_test_reachability(Disconnected)
      Abi.eui_test_reachability(Local)
      Abi.eui_test_pump(50.0)
      Platform.online() shouldBe true
      Abi.eui_test_reachability(Site)
      Abi.eui_test_reachability(Online)
      Abi.eui_test_pump(50.0)
      heard shouldBe List(false, true)
    }
    "keep what it had where the system does not know" in {
      Abi.eui_test_reachability(Disconnected)
      Abi.eui_test_pump(50.0)
      Platform.online() shouldBe false
      Abi.eui_test_reachability(Unknown)
      Abi.eui_test_pump(50.0)
      Platform.online() shouldBe false
      Abi.eui_online() shouldBe -1
      Abi.eui_test_reachability(Online)
      Abi.eui_test_pump(50.0)
      Platform.online() shouldBe true
    }
  }
}
