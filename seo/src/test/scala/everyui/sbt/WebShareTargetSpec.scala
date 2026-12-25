package everyui.sbt

import fabric.*
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files

/** A web app as a share target (WebShareTarget, WebAppManifest.shareTarget): its share_target as written for GET and
  * for POST with files, what is wrong with one failing the build, the members an app adds (`extra`) or replaces
  * (`overrides`) merged in under their rule, and the service worker's taking of a POST share, run in Node with its own
  * Request, FormData, File and Response: the words and files kept, the action opened with the token (303), and
  * nothing else touched. */
class WebShareTargetSpec extends AnyWordSpec with Matchers {
  private def line(m: WebAppManifest, key: String): String =
    m.json.linesIterator.find(_.startsWith("  \"" + key + "\"")).getOrElse(fail(key + " not written")).trim.stripSuffix(",")

  "A manifest's share target" should {
    "be written for GET with the title, text and URL under their names" in {
      line(WebAppManifest("Example", shareTarget = Some(WebShareTarget("share"))), "share_target") shouldBe
        """"share_target": {"action": "share", "method": "GET", "params": {"title": "title", "text": "text", "url": "url"}}"""
    }
    "be written for POST as multipart with its files, a name left out where it is empty" in {
      val target = WebShareTarget.files("share", WebShareFiles("media", Seq("image/*", "video/mp4")),
        WebShareFiles("docs", Seq(".pdf", ".csv"))).copy(params = WebShareParams(title = "", text = "body",
        files = Seq(WebShareFiles("media", Seq("image/*", "video/mp4")), WebShareFiles("docs", Seq(".pdf", ".csv")))))
      line(WebAppManifest("Example", shareTarget = Some(target)), "share_target") shouldBe
        """"share_target": {"action": "share", "method": "POST", "enctype": "multipart/form-data", "params": """ +
          """{"text": "body", "url": "url", "files": [{"name": "media", "accept": ["image/*", "video/mp4"]}, """ +
          """{"name": "docs", "accept": [".pdf", ".csv"]}]}}"""
    }
    "be written for POST as a plain form, words alone" in {
      val target = WebShareTarget("in/share", WebShareMethod.Post)
      line(WebAppManifest("Example", shareTarget = Some(target)), "share_target") should include(
        """"method": "POST", "enctype": "application/x-www-form-urlencoded", "params": {"title": "title",""")
    }
    "leave the rest of the manifest as it was, and write none without one" in {
      WebAppManifest("Ex \"a\"", description = "line\none", icons = Seq(WebAppIcon("icons/512.png", "512x512"))).json shouldBe
        """{
          |  "id": "./",
          |  "name": "Ex \"a\"",
          |  "short_name": "Ex \"a\"",
          |  "description": "line\none",
          |  "start_url": "./",
          |  "scope": "./",
          |  "display": "standalone",
          |  "theme_color": "#121212",
          |  "background_color": "#121212",
          |  "icons": [
          |    {"src": "icons/512.png", "sizes": "512x512", "type": "image/png", "purpose": "any"}
          |  ]
          |}
          |""".stripMargin
      WebAppManifest("Example").json should include("\"icons\": []\n}")
    }
    "take every kind the spec names: a type, a family, any, and an extension" in {
      WebShareTarget.files("share", WebShareFiles("f", Seq("image/png", "image/*", "*/*", ".csv", ".tar.gz",
        "application/vnd.ms-excel"))).problems("./") shouldBe Nil
      WebShareTarget("./share?from=sheet").problems("./") shouldBe Nil
      WebShareTarget("/app/share").problems("/app/") shouldBe Nil
    }
  }

  "A share target that a browser would not take" should {
    def wrong(target: WebShareTarget, scope: String = "./"): List[String] = target.problems(scope)

    "fail the build with every problem, saying what is wrong" in {
      val manifest = WebAppManifest("Example", shareTarget = Some(WebShareTarget("",
        params = WebShareParams("", "", "", Nil))))
      val thrown = the[IllegalArgumentException] thrownBy manifest.json
      thrown.getMessage should startWith("The web app manifest is not right:\n  WebAppManifest.shareTarget: its action is empty")
      thrown.getMessage should include("it takes nothing: name at least one of title, text, url or files")
      val out = Files.createTempDirectory("share-wrong").toFile
      an[IllegalArgumentException] should be thrownBy WebApp.write(out, manifest, "v")
      out.list() shouldBe empty
    }
    "be a page of the app, within its scope" in {
      wrong(WebShareTarget("https://other.example/share")).head should include("is another site's")
      wrong(WebShareTarget("//other.example/share")).head should include("is another site's")
      wrong(WebShareTarget("share"), "app/").head should include("is outside the app's scope \"app/\"")
      wrong(WebShareTarget("/share"), "/app/").head should include("outside the app's scope")
      wrong(WebShareTarget("share#here")).head should include("has a fragment")
      wrong(WebShareTarget("share here")).head should include("is not a URL")
    }
    "send files only by POST as multipart, and a GET target in its address" in {
      wrong(WebShareTarget("share", enctype = WebShareEnctype.Multipart)) shouldBe List("WebAppManifest.shareTarget: " +
        "a GET target is opened with the share in its address, so it has no multipart form: make it POST")
      val files = WebShareParams(files = Seq(WebShareFiles("f", Seq("image/*"))))
      wrong(WebShareTarget("share", params = files)).head should include("files are sent only by POST as multipart/form-data")
      wrong(WebShareTarget("share", WebShareMethod.Post, params = files)).head should include("files are sent only by POST")
    }
    "name its files and what they accept, each a MIME type or an extension" in {
      wrong(WebShareTarget.files("share", WebShareFiles("", Seq("image/*")))) shouldBe
        List("WebAppManifest.shareTarget: a files entry has no name: name the form field its files come in")
      wrong(WebShareTarget.files("share", WebShareFiles("f", Nil))) shouldBe
        List("WebAppManifest.shareTarget: files \"f\" accept nothing: list the MIME types or extensions it takes")
      wrong(WebShareTarget.files("share", WebShareFiles("f", Seq("images", "image/png", "csv")))) shouldBe
        List("WebAppManifest.shareTarget: files \"f\" accept \"images\", \"csv\", which is neither a MIME type " +
          "(\"image/png\", \"image/*\") nor an extension (\".csv\")")
    }
    "come under names of their own, none of them EveryUI's" in {
      wrong(WebShareTarget("share", params = WebShareParams("t", "t", "url"))) shouldBe
        List("WebAppManifest.shareTarget: \"t\" names two of what it takes: each comes under a name of its own")
      wrong(WebShareTarget.files("share", WebShareFiles("text", Seq("image/*")))).head should include("\"text\" names two")
      wrong(WebShareTarget("share", params = WebShareParams(url = "everyui-share"))) shouldBe
        List("WebAppManifest.shareTarget: \"everyui-share\" is EveryUI's own (the service worker hands the page a POST " +
          "share under it): choose another")
    }
  }

  "What an app adds to its manifest" should {
    "be written after EveryUI's members, by name, as the JSON given" in {
      val m = WebAppManifest("Example", extra = Map(
        "launch_handler" -> obj("client_mode" -> str("navigate-existing")),
        "categories" -> arr(str("productivity"), str("utilities")),
        "prefer_related_applications" -> bool(false), "orientation" -> str("any"), "version" -> num(3),
        "ratio" -> num(1.5), "note" -> Null))
      val keys = m.json.linesIterator.filter(_.startsWith("  \"")).map(_.trim.takeWhile(_ != ':')).toList
      keys.drop(10) shouldBe List("\"categories\"", "\"launch_handler\"", "\"note\"", "\"orientation\"",
        "\"prefer_related_applications\"", "\"ratio\"", "\"version\"")
      line(m, "launch_handler") shouldBe """"launch_handler": {"client_mode": "navigate-existing"}"""
      line(m, "prefer_related_applications") shouldBe """"prefer_related_applications": false"""
      line(m, "version") shouldBe """"version": 3"""
      line(m, "ratio") shouldBe """"ratio": 1.5"""
      line(m, "note") shouldBe """"note": null"""
      m.json should include("  \"categories\": [\n    \"productivity\",\n    \"utilities\"\n  ]")
    }
    "fail the build where it names a member EveryUI writes, which only `overrides` replaces" in {
      WebAppManifest("Example", extra = Map("display" -> str("fullscreen"))).problems shouldBe List(
        "WebAppManifest.extra: \"display\" is a member EveryUI writes: replace it deliberately in `overrides`")
      WebAppManifest("Example", shareTarget = Some(WebShareTarget("share")), extra = Map("share_target" -> obj()))
        .problems shouldBe List("WebAppManifest.extra: \"share_target\" is a member EveryUI writes: replace it " +
          "deliberately in `overrides`, or drop `shareTarget`")
      an[IllegalArgumentException] should be thrownBy WebAppManifest("Example", extra = Map("name" -> str("x"))).json
    }
    "replace EveryUI's own in its place with `overrides`, or leave it out for Null" in {
      val m = WebAppManifest("Example", description = "Words", overrides = Map("display" -> str("minimal-ui"),
        "description" -> Null, "icons" -> arr(obj("src" -> str("a.svg"), "sizes" -> str("any")))))
      val keys = m.json.linesIterator.filter(_.startsWith("  \"")).map(_.trim.takeWhile(_ != ':')).toList
      keys shouldBe List("\"id\"", "\"name\"", "\"short_name\"", "\"start_url\"", "\"scope\"", "\"display\"",
        "\"theme_color\"", "\"background_color\"", "\"icons\"")
      line(m, "display") shouldBe """"display": "minimal-ui""""
      m.json should include("  \"icons\": [\n    {\"src\": \"a.svg\", \"sizes\": \"any\"}\n  ]")
    }
    "fail the build for an override of nothing EveryUI writes, a key in both, or one with no name" in {
      WebAppManifest("Example", overrides = Map("categories" -> arr())).problems shouldBe List("WebAppManifest." +
        "overrides: \"categories\" is not a member EveryUI writes, so there is nothing to override: add it in `extra`")
      WebAppManifest("Example", overrides = Map("share_target" -> obj())).problems.head should include("nothing to override")
      WebAppManifest("Example", extra = Map("x" -> str("1")), overrides = Map("x" -> str("2"))).problems should contain(
        "WebAppManifest: \"x\" is in both `extra` and `overrides`: keep it in one")
      WebAppManifest("Example", extra = Map(" " -> str("1"))).problems shouldBe
        List("WebAppManifest: a member of `extra` or `overrides` has no name")
    }
    "escape what JSON must, whatever the app writes" in {
      WebAppManifest.compact(obj("a\"b" -> str("tab\there\u0001\\"))) shouldBe "{\"a\\\"b\": \"tab\\there\\u0001\\\\\"}"
    }
    "give the worker a share target given as JSON, as one typed" in {
      val raw = obj("action" -> str("in"), "method" -> str("POST"), "params" -> obj("text" -> str("t")))
      WebAppManifest("Example", extra = Map("share_target" -> raw)).shareTargetJson shouldBe Some(raw)
      WebAppManifest("Example", overrides = Map("icons" -> arr())).shareTargetJson shouldBe None
      WebAppManifest("Example", shareTarget = Some(WebShareTarget("share"))).shareTargetJson shouldBe
        Some(WebShareTarget("share").json)
    }
  }

  "The service worker" should {
    "name the share target it takes, or none, and keep what it kept across versions" in {
      WebApp.worker("v1") should include("const SHARE = null;")
      WebApp.worker("v1", Some(WebShareTarget.files("share", WebShareFiles("f", Seq("image/*"))).json)) should include(
        """const SHARE = {"action": "share", "method": "POST", "enctype": "multipart/form-data", "params": """)
      WebApp.worker("v1") should include("keys.filter(k => k !== CACHE && k !== DATED && k !== SHARED)")
    }

    "keep a POST share's words and files, open its action naming them, and touch nothing else" in {
      val out = Files.createTempDirectory("webapp-share").toFile
      Files.write(new File(out, "index.html").toPath, "<html><head></head><body></body></html>".getBytes(UTF_8))
      val target = WebShareTarget.files("share", WebShareFiles("media", Seq("image/*")),
        WebShareFiles("docs", Seq(".txt"))).copy(params = WebShareParams(title = "name", files =
        Seq(WebShareFiles("media", Seq("image/*")), WebShareFiles("docs", Seq(".txt")))))
      WebApp.write(out, WebAppManifest("Example", shareTarget = Some(target)), "abc")
      Files.write(new File(out, "harness.js").toPath, harness.getBytes(UTF_8))
      val node = new ProcessBuilder("node", "harness.js").directory(out).redirectErrorStream(true).start()
      val printed = new String(node.getInputStream.readAllBytes(), UTF_8).trim
      node.waitFor() shouldBe 0
      printed.split("\n").toList shouldBe List(
        // the share: answered 303, opening the action with the token, which names what was kept
        "share 303 https://app.test/share?everyui-share=TOKEN",
        "kept {\"title\":\"Notes\",\"text\":\"Read this\",\"url\":\"https://example.com/a\",\"files\":[" +
          "{\"name\":\"b.png\",\"type\":\"image/png\",\"size\":3},{\"name\":\"a.txt\",\"type\":\"text/plain\",\"size\":5}]}",
        "file 0 image/png 1,2,3",
        "file 1 text/plain hello",
        // words alone, sent as a plain form, a name the target takes not sent kept as null
        "plain 303 https://app.test/share?everyui-share=TOKEN",
        "kept {\"title\":null,\"text\":\"just words\",\"url\":null,\"files\":[]}",
        // an hour old and never read: let go with the next share; one newer kept
        "stale gone=true fresh kept=true",
        // a body that is no form: the action opened, naming nothing
        "broken 303 https://app.test/share",
        // the worker's own answers for the rest: a POST elsewhere, a GET to the action
        "elsewhere not taken",
        "get answered as any page")
    }
  }

  // the worker in Node: its handlers taken, Cache Storage stood in for by maps, and Node's own fetch types
  private val harness: String =
    """const handlers = {};
      |const stores = {};
      |const store = name => {
      |  const m = stores[name] = stores[name] || new Map();
      |  return {
      |    put: (k, r) => r.arrayBuffer().then(b => { m.set(String(k), { body: b, type: r.headers.get('content-type') }); }),
      |    match: k => Promise.resolve(m.has(String(k)) ? new Response(m.get(String(k)).body,
      |      { headers: { 'content-type': m.get(String(k)).type } }) : undefined),
      |    keys: () => Promise.resolve([...m.keys()].map(url => ({ url }))),
      |    delete: k => Promise.resolve(m.delete(String(k.url || k)))
      |  };
      |};
      |global.caches = { open: name => Promise.resolve(store(name)), keys: () => Promise.resolve(Object.keys(stores)),
      |  match: () => Promise.resolve(undefined), delete: () => Promise.resolve(true) };
      |global.self = { addEventListener: (kind, f) => { handlers[kind] = f; },
      |  location: { origin: 'https://app.test', href: 'https://app.test/sw.js' },
      |  registration: { scope: 'https://app.test/' }, clients: { matchAll: () => Promise.resolve([]) } };
      |require('./sw.js');
      |const fetched = request => {
      |  let answer = null;
      |  handlers.fetch({ request, respondWith: p => { answer = p; } });
      |  return answer;
      |};
      |const token = url => url.replace(/everyui-share=[0-9a-z-]+/, 'everyui-share=TOKEN');
      |const keptOf = url => stores['everyui-shared'].get('https://app.test/.everyui-share/' +
      |  new URL(url).searchParams.get('everyui-share'));
      |const text = b => Buffer.from(b).toString();
      |(async () => {
      |  const form = new FormData();
      |  form.append('name', 'Notes');
      |  form.append('text', 'Read this');
      |  form.append('url', 'https://example.com/a');
      |  form.append('media', new File([new Uint8Array([1, 2, 3])], 'b.png', { type: 'image/png' }));
      |  form.append('docs', new File(['hello'], 'a.txt', { type: 'text/plain' }));
      |  form.append('other', new File(['x'], 'x.bin'));
      |  const shared = await fetched(new Request('https://app.test/share', { method: 'POST', body: form }));
      |  const at = shared.headers.get('location');
      |  console.log('share ' + shared.status + ' ' + token(at));
      |  console.log('kept ' + text(keptOf(at).body));
      |  const base = 'https://app.test/.everyui-share/' + new URL(at).searchParams.get('everyui-share');
      |  const f0 = stores['everyui-shared'].get(base + '/0'), f1 = stores['everyui-shared'].get(base + '/1');
      |  console.log('file 0 ' + f0.type + ' ' + [...new Uint8Array(f0.body)].join(','));
      |  console.log('file 1 ' + f1.type + ' ' + text(f1.body));
      |  const plain = await fetched(new Request('https://app.test/share', { method: 'POST',
      |    body: new URLSearchParams({ text: 'just words', title: '' }) }));
      |  const plainAt = plain.headers.get('location');
      |  console.log('plain ' + plain.status + ' ' + token(plainAt));
      |  console.log('kept ' + text(keptOf(plainAt).body));
      |  const m = stores['everyui-shared'];
      |  const stale = 'https://app.test/.everyui-share/' + (Date.now() - 3700000) + '-old';
      |  const fresh = 'https://app.test/.everyui-share/' + (Date.now() - 60000) + '-new';
      |  m.set(stale, { body: new ArrayBuffer(0), type: '' });
      |  m.set(stale + '/0', { body: new ArrayBuffer(0), type: '' });
      |  m.set(fresh, { body: new ArrayBuffer(0), type: '' });
      |  await fetched(new Request('https://app.test/share', { method: 'POST', body: new URLSearchParams({ text: 'x' }) }));
      |  console.log('stale gone=' + (!m.has(stale) && !m.has(stale + '/0')) + ' fresh kept=' + m.has(fresh));
      |  const broken = await fetched(new Request('https://app.test/share', { method: 'POST', body: 'not a form',
      |    headers: { 'content-type': 'multipart/form-data; boundary=x' } }));
      |  console.log('broken ' + broken.status + ' ' + broken.headers.get('location'));
      |  console.log('elsewhere ' + (fetched(new Request('https://app.test/upload', { method: 'POST', body: 'x' })) ? 'taken' : 'not taken'));
      |  global.fetch = () => Promise.resolve(new Response('page'));
      |  console.log('get ' + (fetched(new Request('https://app.test/share?title=x')) instanceof Promise ? 'answered as any page' : 'not taken'));
      |})().catch(e => { console.log('failed ' + e.stack); process.exit(1); });
      |""".stripMargin
}
