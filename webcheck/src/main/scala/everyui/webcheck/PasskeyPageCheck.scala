package everyui.webcheck

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import everyui.seo.PasskeyPage
import fabric.*
import fabric.io.JsonParser
import rapid.*

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets.UTF_8
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

/** The passkey page a desktop app hands its passkeys to (`everyui.seo.PasskeyPage`), in a real (headless, muted)
  * Chrome with a virtual authenticator of the DevTools protocol's (`WebAuthn.addVirtualAuthenticator`: no key, no
  * phone, no person): served as an app's server serves it, at http://localhost:<port>/everyui-passkey with its headers
  * (its Content-Security-Policy runs its script by its hash alone), opened with a request in its fragment as
  * `BrowserPasskeys` writes one, and answering a loopback of the check's own as the app's. Checks: a passkey made, the
  * answer carrying the request's state and the credential as `toJSON()` writes it (its clientDataJSON a
  * webauthn.create on the page's own origin, with the request's challenge, and an attestationObject); a sign-in with
  * it, an assertion (webauthn.get, the challenge, a signature); the person's Cancel answered as cancelled; a request
  * whose answer is not the loopback refused, the page answering nowhere; the request gone from the address; the
  * passkey made with a PRF (its authenticator has one: `hasPrf`), and two sign-ins with the same salt, each posted to
  * the loopback in a form's body with 32 bytes, the same both times. Exits 1 where a check fails.
  *
  *   PasskeyPageCheck [--chrome <binary>]
  */
object PasskeyPageCheck extends RapidApp {
  private def b64u(bytes: Array[Byte]): String = Base64.getUrlEncoder.withoutPadding.encodeToString(bytes)
  private def unb64u(text: String): Array[Byte] = Base64.getUrlDecoder.decode(text)

  private def quote(s: String): String = fabric.io.JsonFormatter.Compact(str(s))

  // the request in the page's fragment, as BrowserPasskeys writes it
  private def fragment(mode: String, options: String, state: String, back: String): String =
    "#everyui=" + b64u(("{\"v\":1,\"mode\":" + quote(mode) + ",\"state\":" + quote(state) + ",\"return\":" +
      quote(back) + ",\"options\":" + quote(options) + ",\"words\":{\"signIn\":\"Sign in to Check\",\"cancel\":\"Cancel\"}}")
      .getBytes(UTF_8))

  override def run(args: List[String]): Task[Unit] = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    // the app's server, serving the page
    val site = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    site.createContext("/", (x: HttpExchange) => try {
      PasskeyPage.answer(x.getRequestURI.getPath) match {
        case Some(a) =>
          val bytes = a.body.getBytes(UTF_8)
          x.getResponseHeaders.set("Content-Type", a.contentType)
          PasskeyPage.headers.foreach((k, v) => x.getResponseHeaders.set(k, v))
          x.sendResponseHeaders(a.status, bytes.length.toLong)
          x.getResponseBody.write(bytes)
        case None => x.sendResponseHeaders(404, -1)
      }
    } catch { case _: java.io.IOException => () } finally x.close())
    site.start()
    // the app's loopback, hearing each answer's query
    val answers = new CopyOnWriteArrayList[String]()
    // and how each came: a GET, or a form posted (a credential with its PRF's results), its body heard as a query
    val methods = new CopyOnWriteArrayList[String]()
    val app = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    app.createContext("/everyui-passkey", (x: HttpExchange) => try {
      methods.add(x.getRequestMethod)
      answers.add(if (x.getRequestMethod == "POST") new String(x.getRequestBody.readAllBytes(), UTF_8)
        else Option(x.getRequestURI.getRawQuery).getOrElse(""))
      val bytes = "<!doctype html><p>done</p>".getBytes(UTF_8)
      x.sendResponseHeaders(200, bytes.length.toLong)
      x.getResponseBody.write(bytes)
    } catch { case _: java.io.IOException => () } finally x.close())
    app.start()
    val page = "http://localhost:" + site.getAddress.getPort.toString + PasskeyPage.path
    val back = "http://127.0.0.1:" + app.getAddress.getPort.toString + "/everyui-passkey"
    val origin = "http://localhost:" + site.getAddress.getPort.toString

    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[passkey] ok " else "[passkey] FAILED ") + what)
      System.out.flush()
      if (!ok) failed :+= what
    }
    def query(q: String): Map[String, String] = q.split('&').toList.filter(_.nonEmpty).map { p =>
      val cut = p.indexOf('=')
      if (cut < 0) p -> "" else p.substring(0, cut) -> java.net.URLDecoder.decode(p.substring(cut + 1), "UTF-8")
    }.toMap
    def answered(count: Int): Task[Boolean] = DevTools.until(Task(answers.size >= count), 30.0)(identity)
    def credential(q: Map[String, String]): Json =
      q.get("credential").map(c => JsonParser(new String(unb64u(c), UTF_8))).getOrElse(obj())
    def client(c: Json): Json = JsonParser(new String(unb64u(c("response")("clientDataJSON").asString), UTF_8))

    val challenge = b64u("a challenge of the server's own".getBytes(UTF_8))
    val creation = "{\"publicKey\":{\"challenge\":\"" + challenge + "\",\"rp\":{\"name\":\"Check\",\"id\":\"localhost\"}," +
      "\"user\":{\"id\":\"" + b64u("user-1".getBytes(UTF_8)) + "\",\"name\":\"ada\",\"displayName\":\"Ada\"}," +
      "\"pubKeyCredParams\":[{\"type\":\"public-key\",\"alg\":-7}],\"authenticatorSelection\":" +
      "{\"residentKey\":\"preferred\",\"userVerification\":\"preferred\"},\"timeout\":60000,\"extensions\":{\"prf\":{}}}}"

    val all = DevTools.around(chrome) { b =>
      for {
        _ <- b.send("WebAuthn.enable", obj("enableUI" -> bool(false)))
        added <- b.send("WebAuthn.addVirtualAuthenticator", obj("options" -> obj("protocol" -> str("ctap2"),
          "transport" -> str("internal"), "hasResidentKey" -> bool(true), "hasUserVerification" -> bool(true),
          "hasPrf" -> bool(true),
          "isUserVerified" -> bool(true), "automaticPresenceSimulation" -> bool(true))))
        authenticator = added("authenticatorId").asString
        // a passkey made
        _ <- b.navigate(page + fragment("create", creation, "state-one", back))
        made <- answered(1)
        address <- b.value("return location.href")
        madeQuery = query(answers.get(0))
        madeCredential = credential(madeQuery)
        _ = {
          check("a passkey made answers the loopback", made)
          check("with the request's state", madeQuery.get("state").contains("state-one"))
          val c = client(madeCredential)
          check("its clientDataJSON a webauthn.create on the page's origin, with the challenge",
            c("type").asString == "webauthn.create" && c("origin").asString == origin && c("challenge").asString == challenge)
          check("an attestationObject, its id and type", madeCredential("response").get("attestationObject").nonEmpty &&
            madeCredential("type").asString == "public-key" && madeCredential("id").asString.nonEmpty)
          check("its passkey has a PRF (clientExtensionResults.prf.enabled)",
            scala.util.Try(madeCredential("clientExtensionResults")("prf")("enabled").asBoolean).getOrElse(false))
          check("the request gone from the page's address (" + address.toString + ")", !address.toString.contains("everyui="))
        }
        id = madeCredential("id").asString
        request = "{\"challenge\":\"" + challenge + "\",\"rpId\":\"localhost\",\"allowCredentials\":[{\"type\":" +
          "\"public-key\",\"id\":\"" + id + "\"}],\"userVerification\":\"preferred\",\"timeout\":60000}"
        // signed in with it
        _ <- b.navigate(page + fragment("get", request, "state-two", back))
        signed <- answered(2)
        _ = {
          val q = query(answers.get(1))
          val c = credential(q)
          check("a sign-in answers the loopback with its state", signed && q.get("state").contains("state-two"))
          val d = client(c)
          check("an assertion: webauthn.get on the page's origin, the challenge, a signature, the passkey's id",
            d("type").asString == "webauthn.get" && d("origin").asString == origin && d("challenge").asString == challenge &&
              c("response").get("signature").nonEmpty && c("id").asString == id)
        }
        // the person cancels while the authenticator waits for them
        _ <- b.send("WebAuthn.setAutomaticPresenceSimulation", obj("authenticatorId" -> str(authenticator), "enabled" -> bool(false)))
        _ <- b.navigate(page + fragment("get", request, "state-three", back))
        _ <- Task.sleep(scala.concurrent.duration.DurationInt(1).second)
        _ <- b.eval("document.getElementById('no').click()")
        cancelled <- answered(3)
        _ = check("Cancel answers the loopback as cancelled",
          cancelled && query(answers.get(2)).get("cancelled").contains("1") && query(answers.get(2)).get("state").contains("state-three"))
        // an answer elsewhere than the loopback refused
        _ <- b.navigate(page + fragment("get", request, "state-four", "https://elsewhere.example/everyui-passkey"))
        _ <- Task.sleep(scala.concurrent.duration.DurationInt(2).seconds)
        title <- b.value("return document.getElementById('title').textContent")
        _ = check("a request that answers elsewhere refused, and nothing answered (" + title.toString + ")",
          title.toString.contains("not complete") && answers.size == 3)
        // a sign-in with a PRF's salt, twice: its result posted in a form's body, 32 bytes, the same each time
        _ <- b.send("WebAuthn.setAutomaticPresenceSimulation", obj("authenticatorId" -> str(authenticator), "enabled" -> bool(true)))
        salted = "{\"challenge\":\"" + challenge + "\",\"rpId\":\"localhost\",\"allowCredentials\":[{\"type\":" +
          "\"public-key\",\"id\":\"" + id + "\"}],\"userVerification\":\"preferred\",\"timeout\":60000," +
          "\"extensions\":{\"prf\":{\"eval\":{\"first\":\"" + b64u("a salt of the app's".getBytes(UTF_8)) + "\"}}}}"
        // (a query of its own: the page is still open, its fragment gone, and a new fragment alone would not load it again)
        _ <- b.navigate(page + "?prf=1" + fragment("get", salted, "state-five", back))
        once <- answered(4)
        _ <- b.navigate(page + "?prf=2" + fragment("get", salted, "state-six", back))
        twice <- answered(5)
        _ = {
          def first(i: Int): String = scala.util.Try(
            credential(query(answers.get(i)))("clientExtensionResults")("prf")("results")("first").asString).getOrElse("")
          check("a sign-in with a PRF's salt posts its answer in a form's body, with its state",
            once && methods.get(3) == "POST" && query(answers.get(3)).get("state").contains("state-five"))
          check("its result 32 bytes, as base64url", first(3).nonEmpty && unb64u(first(3)).length == 32)
          check("the same passkey and salt give the same result",
            twice && methods.get(4) == "POST" && first(4).nonEmpty && first(4) == first(3))
        }
        _ = check("no error in the page: " + b.lines.toArray.mkString(" | "), !b.lines.toArray.exists(_.toString.contains("[uncaught]")))
      } yield ()
    }
    all.guarantee(Task {
      site.stop(0)
      app.stop(0)
    }).map { _ =>
      println(if (failed.isEmpty) "[passkey] all passed" else "[passkey] failed: " + failed.size)
      if (failed.nonEmpty) sys.exit(1)
    }
  }
}
