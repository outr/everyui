package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import rapid.*

import java.io.File
import java.net.{InetSocketAddress, URLEncoder}
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths}
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Calls encrypted end to end on the web (`CallKeys`, LiveKit's own encryption and its worker beside the client), in
  * two real (headless, muted) Chromes with their fake cameras and microphones, against a LiveKit server of the
  * check's own on the loopback (the binary named by EVERYUI_LIVEKIT_SERVER, else
  * /data/storage/everyui-scratch/livekit/livekit-server, else livekit-server on the PATH; none, and the check says it
  * was skipped). The call page (`sbt callPage/callBundle`, `?case=e2ee`) is served at http://127.0.0.1:<port>, a page
  * of its own origin, so its worker is started by its address as a strict page starts it. Ada and Ben with the same
  * key: both say the browser can encrypt, both sealed, each sees the other sealed, and each decodes the other's
  * picture. Ben with another key: Ada is told his frames will not open, and decodes none of them. Ada encrypted and Ben
  * in the clear: Ada shows nothing of what Ben sends, nor counts him sealed. Exits 1 where a check fails. (0.1.99)
  *
  *   CallEncryptionCheck <page dir> [--chrome <binary>]
  */
object CallEncryptionCheck extends RapidApp {
  private val usage = "usage: CallEncryptionCheck <page dir> [--chrome <binary>]"
  private val flags = List("--use-fake-device-for-media-stream", "--use-fake-ui-for-media-stream",
    "--allow-loopback-in-peer-connection")
  // nothing of the desktop's: no bus, no sound server
  private val quiet = Map("DBUS_SESSION_BUS_ADDRESS" -> "unix:path=/nonexistent/everyui-call-check-bus",
    "PULSE_SERVER" -> "unix:/nonexistent/everyui-call-check-pulse", "PIPEWIRE_REMOTE" -> "/nonexistent/everyui-call-check-pipewire")
  private val apiKey = "everyuicheck"
  private val apiSecret = "everyui-check-secret-0123456789abcdefghij"
  private val key = "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"
  private val other = "f0e0d0c0b0a090807060504030201000f0e0d0c0b0a090807060504030201000"

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val dir = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[call e2ee] ok " else "[call e2ee] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    val binary = (sys.env.get("EVERYUI_LIVEKIT_SERVER").toList ++
      List("/data/storage/everyui-scratch/livekit/livekit-server") ++
      sys.env.getOrElse("PATH", "").split(':').map(_ + "/livekit-server")).find(p => p.nonEmpty && new File(p).canExecute)
    binary match {
      case None =>
        println("[call e2ee] skipped: no LiveKit server to run (EVERYUI_LIVEKIT_SERVER)")
        Task.unit
      case Some(server) =>
        // the server's config and log beside the page, not in it (/tmp is memory)
        val scratch = Files.createDirectories(dir.getParent.resolve("livekit-e2ee"))
        val (livekit, port) = started(server, scratch)
        val site = serve(dir)
        val origin = "http://127.0.0.1:" + site.getAddress.getPort.toString
        val url = "ws://127.0.0.1:" + port.toString
        // `identity` in the call page in a browser of its own, with `key` (none: in the clear), seeing `peer`
        def page(room: String, identity: String, peer: String, key: Option[String]): String =
          origin + "/index.html?case=e2ee&url=" + enc(url) + "&token=" + enc(token(room, identity)) + "&peer=" + peer +
            key.fold("")(k => "&key=" + k)
        // Ada and Ben in `room` with their keys, until `done` holds of what each logged, and then all each logged
        def both(room: String, ada: Option[String], ben: Option[String])(done: (List[String], List[String]) => Boolean)
        : Task[(List[String], List[String])] =
          DevTools.around(chrome, flags = flags, env = quiet) { a =>
            DevTools.around(chrome, flags = flags, env = quiet) { b =>
              def lines(t: DevTools): List[String] = t.lines.toArray.map(_.toString).toList
              for {
                _ <- a.size(900, 520)
                _ <- b.size(900, 520)
                _ <- b.navigate(page(room, "ben", "ada", ben))
                _ <- a.navigate(page(room, "ada", "ben", ada))
                _ <- DevTools.until(Task((lines(a), lines(b))), 90.0)(l => done(l._1, l._2))
              } yield (lines(a), lines(b))
            }
          }
        def frames(lines: List[String]): Int =
          lines.filter(_.contains("e2ee frames ")).lastOption
            .flatMap(l => l.substring(l.indexOf("e2ee frames ") + 12).trim.toIntOption).getOrElse(0)
        def said(lines: List[String], what: String): Boolean = lines.exists(_.contains(what))
        def clue(lines: List[String]): String = lines.filter(_.contains("e2ee ")).takeRight(8).mkString(" / ")

        val all = for {
          same <- both("same", Some(key), Some(key))((a, b) => frames(a) > 10 && frames(b) > 10 &&
            said(a, "e2ee sealed ada ben") && said(b, "e2ee sealed ben ada"))
          _ = {
            val (a, b) = same
            check("the browser can encrypt (" + clue(a) + ")",
              said(a, "e2ee support true -") && said(b, "e2ee support true -"))
            check("both sealed (" + clue(a) + ")", said(a, "e2ee encrypted true") && said(b, "e2ee encrypted true"))
            check("each sees the other sealed", said(a, "e2ee sealed ada ben") && said(b, "e2ee sealed ben ada"))
            check("each decodes the other's picture (" + frames(a) + " and " + frames(b) + " frames)",
              frames(a) > 10 && frames(b) > 10)
            check("no frame refused", !said(a, "e2ee decrypt ") && !said(b, "e2ee decrypt "))
            check("no key in the log", !(a ++ b).exists(l => l.contains(key.take(12)) && !l.contains("key=")))
          }
          wrong <- both("wrong", Some(key), Some(other))((a, _) => said(a, "e2ee decrypt ben InvalidKey"))
          _ = {
            val (a, _) = wrong
            check("another's key: Ada told Ben's frames will not open (" + clue(a) + ")",
              said(a, "e2ee decrypt ben InvalidKey"))
            check("another's key: none of Ben's frames decoded (" + frames(a) + ")", frames(a) == 0)
          }
          clear <- both("clear", Some(key), None)((a, _) => said(a, "e2ee people ada:cam ben") && frames(a) == 0 &&
            a.count(_.contains("e2ee frames ")) >= 5)
          _ = {
            val (a, _) = clear
            check("Ben in the clear: nothing of his shown (" + clue(a) + ")",
              said(a, "e2ee people ada:cam ben") && !said(a, "e2ee people ada:cam ben:cam") && frames(a) == 0)
            check("Ben in the clear: not counted sealed", !a.exists(_.matches(".*e2ee sealed .*ben.*")))
          }
        } yield ()
        all.guarantee(Task {
          site.stop(0)
          livekit.destroy()
          if (!livekit.waitFor(10L, TimeUnit.SECONDS)) livekit.destroyForcibly()
        }).map { _ =>
          println(if (failed.isEmpty) "[call e2ee] all passed" else "[call e2ee] failed: " + failed.size)
          if (failed.nonEmpty) sys.exit(1)
        }
    }
  }

  private def enc(s: String): String = URLEncoder.encode(s, UTF_8)

  // the page's files, as they are, with their types
  private def serve(dir: Path): HttpServer = {
    val site = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    site.createContext("/", (x: HttpExchange) => try {
      val asked = x.getRequestURI.getPath.stripPrefix("/")
      val file = dir.resolve(if (asked.isEmpty) "index.html" else asked).normalize()
      if (file.startsWith(dir) && Files.isRegularFile(file)) {
        val bytes = Files.readAllBytes(file)
        val name = file.getFileName.toString
        val kind = if (name.endsWith(".js")) "text/javascript" else if (name.endsWith(".html")) "text/html"
          else if (name.endsWith(".ttf")) "font/ttf" else "application/octet-stream"
        x.getResponseHeaders.set("Content-Type", kind)
        x.sendResponseHeaders(200, bytes.length.toLong)
        x.getResponseBody.write(bytes)
      }
      else x.sendResponseHeaders(404, -1)
    } catch { case _: java.io.IOException => () } finally x.close())
    site.start()
    site
  }

  // the LiveKit server, on the loopback alone, and its signalling port, once it answers there
  private def started(binary: String, dir: Path): (Process, Int) = {
    def free(): Int = {
      val s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress)
      try s.getLocalPort finally s.close()
    }
    def freeUdp(): Int = {
      val s = new java.net.DatagramSocket(0, java.net.InetAddress.getLoopbackAddress)
      try s.getLocalPort finally s.close()
    }
    val port = free()
    val udp = freeUdp()
    val config = dir.resolve("livekit.yaml")
    Files.write(config, s"""port: $port
       |bind_addresses:
       |  - 127.0.0.1
       |rtc:
       |  tcp_port: ${free()}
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
       |  $apiKey: $apiSecret
       |logging:
       |  level: warn
       |""".stripMargin.getBytes(UTF_8))
    val pb = new ProcessBuilder(binary, "--config", config.toString)
    pb.environment().clear()
    pb.environment().put("PATH", "/usr/bin:/bin")
    pb.environment().put("HOME", dir.toString)
    pb.redirectErrorStream(true).redirectOutput(dir.resolve("livekit.log").toFile)
    val p = pb.start()
    val until = System.nanoTime() + 60000000000L
    def up: Boolean = try {
      new java.net.Socket("127.0.0.1", port).close()
      true
    } catch { case _: java.io.IOException => false }
    while (!up && p.isAlive && System.nanoTime() < until) Thread.sleep(100)
    (p, port)
  }

  // a LiveKit access token for `identity` in `room` (a JWT, HMAC-SHA-256), to publish and subscribe for an hour
  private def token(room: String, identity: String): String = {
    val now = System.currentTimeMillis() / 1000L
    def b64(b: Array[Byte]): String = Base64.getUrlEncoder.withoutPadding.encodeToString(b)
    val header = """{"alg":"HS256","typ":"JWT"}"""
    val claims = s"""{"iss":"$apiKey","sub":"$identity","name":"$identity","nbf":${now - 10},"exp":${now + 3600},""" +
      s""""video":{"room":"$room","roomJoin":true,"canPublish":true,"canSubscribe":true}}"""
    val body = b64(header.getBytes(UTF_8)) + "." + b64(claims.getBytes(UTF_8))
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(new SecretKeySpec(apiSecret.getBytes(UTF_8), "HmacSHA256"))
    body + "." + b64(mac.doFinal(body.getBytes(UTF_8)))
  }
}
