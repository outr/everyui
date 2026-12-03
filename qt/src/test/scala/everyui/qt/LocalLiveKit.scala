package everyui.qt

import java.io.File
import java.util.concurrent.TimeUnit

/** A LiveKit server of a spec's own, on the loopback alone (its signalling, its TCP and its one UDP port on ports free
  * now), never a real one: the binary named by EVERYUI_LIVEKIT_SERVER, else /data/storage/everyui-scratch/livekit's,
  * else livekit-server on the PATH, else LiveKit's image in podman (on the host's network, as it listens on the
  * loopback), where it is pulled already. None where there is none (`available`). */
class LocalLiveKit(dir: File) {
  val key = "everyuispec"
  val secret = "everyui-spec-secret-0123456789abcdefghij"
  val room = "spec"
  // its ports, chosen again where it could not have one (another program took it between its choice and its start)
  private var port = 0

  /** Where a client joins it. */
  def url: String = "ws://127.0.0.1:" + port.toString

  /** A token for `identity` named `name` in the spec's room. */
  def token(identity: String, name: String): String = LiveKitToken(key, secret, room, identity, name)

  private def config(port: Int, tcp: Int, udp: Int): String =
    s"""port: $port
       |bind_addresses:
       |  - 127.0.0.1
       |rtc:
       |  tcp_port: $tcp
       |  udp_port: $udp
       |  use_external_ip: false
       |  node_ip: 127.0.0.1
       |  enable_loopback_candidate: true
       |  interfaces:
       |    includes:
       |      - lo
       |  ips:
       |    includes:
       |      - 127.0.0.1/8
       |  stun_servers:
       |    - 127.0.0.1:$udp
       |keys:
       |  $key: $secret
       |logging:
       |  level: warn
       |""".stripMargin

  private def started(): Option[Process] = {
    dir.mkdirs()
    port = LocalLiveKit.free()
    val file = new File(dir, "livekit.yaml")
    java.nio.file.Files.write(file.toPath, config(port, LocalLiveKit.free(), LocalLiveKit.freeUdp()).getBytes("UTF-8"))
    val command = LocalLiveKit.binary.map(b => List(b, "--config", file.getAbsolutePath)).orElse(
      if (LocalLiveKit.image) Some(List("podman", "run", "--rm", "--network=host", "-v", file.getAbsolutePath +
        ":/etc/livekit.yaml:ro,Z", LocalLiveKit.Image, "--config", "/etc/livekit.yaml")) else None)
    command.map { c =>
      val pb = new ProcessBuilder(c*)
      pb.environment().clear()
      pb.environment().put("PATH", "/usr/bin:/bin")
      pb.environment().put("HOME", dir.getAbsolutePath)
      pb.redirectErrorStream(true).redirectOutput(new File(dir, "livekit.log"))
      val p = pb.start()
      // up once it answers on its port
      val until = System.nanoTime() + 60000000000L
      def up: Boolean = try {
        new java.net.Socket("127.0.0.1", port).close()
        true
      } catch { case _: java.io.IOException => false }
      while (!up && p.isAlive && System.nanoTime() < until) Thread.sleep(100)
      p
    }
  }

  private val process: Option[Process] = {
    var p = started()
    var tries = 1
    while (p.exists(!_.isAlive) && tries < 3) {
      tries += 1
      p = started()
    }
    p
  }

  /** Whether it runs. */
  def available: Boolean = process.exists(_.isAlive)

  def stop(): Unit = process.foreach { p =>
    p.destroy()
    if (!p.waitFor(10L, TimeUnit.SECONDS)) p.destroyForcibly()
  }
}

object LocalLiveKit {
  val Image = "docker.io/livekit/livekit-server:latest"

  def binary: Option[String] = (sys.env.get("EVERYUI_LIVEKIT_SERVER").toList ++
    List("/data/storage/everyui-scratch/livekit/livekit-server") ++
    sys.env.getOrElse("PATH", "").split(':').map(_ + "/livekit-server"))
    .find(p => p.nonEmpty && new File(p).canExecute)

  def image: Boolean = try {
    val p = new ProcessBuilder("podman", "image", "exists", Image).start()
    p.waitFor(30L, TimeUnit.SECONDS) && p.exitValue() == 0
  } catch { case _: java.io.IOException => false }

  /** A UDP port free on the loopback now. */
  def freeUdp(): Int = {
    val s = new java.net.DatagramSocket(0, java.net.InetAddress.getLoopbackAddress)
    try s.getLocalPort finally s.close()
  }

  /** A port free on the loopback now. */
  def free(): Int = {
    val s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress)
    try s.getLocalPort finally s.close()
  }
}
