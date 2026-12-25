package everyui.sbt

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What the web app's worker keeps and gives back with no network (0.1.120), by each answer's Cache-Control, run in Node
  * with Cache Storage stood in for (its Vary heeded), a server that answers what a test says, and a clock the test sets:
  * the build's own files however old, any other answer with a max-age only while fresh, none with no-store. */
class WebAppKeptSpec extends AnyWordSpec with Matchers {
  private val harness =
    """const handlers = {};
      |const log = [];
      |const start = Date.UTC(2026, 11, 1);
      |let now = start;
      |Date.now = () => now;
      |const minutes = n => { now += n * 60000; };
      |// what is under way in Cache Storage and in reading a body: `idle` waits for it, not for a time
      |let busy = 0;
      |const counted = f => function (...args) {
      |  busy += 1;
      |  return Promise.resolve().then(() => f.apply(this, args)).finally(() => { busy -= 1; });
      |};
      |const idle = async () => {
      |  for (let quiet = 0; quiet < 3; quiet = busy ? 0 : quiet + 1) await new Promise(done => setImmediate(done));
      |};
      |Response.prototype.blob = counted(Response.prototype.blob);
      |const base = 'https://app.test/app/';
      |const asked = (path, headers = {}, more = {}) => Object.assign(
      |  { url: new URL(path, base).href, method: 'GET', mode: 'cors', destination: '', headers: new Headers(headers) }, more);
      |const asRequest = r => typeof r === 'string' ? asked(r) : r;
      |let scans = 0;
      |const stores = new Map();
      |const store = name => {
      |  if (!stores.has(name)) stores.set(name, []);
      |  const kept = () => stores.get(name) || [];
      |  const matches = (entry, r) => entry.request.url === r.url && (entry.headers.get('vary') || '').split(',')
      |    .map(v => v.trim()).filter(v => v).every(v => entry.request.headers.get(v) === r.headers.get(v));
      |  const without = r => stores.set(name, kept().filter(entry => !matches(entry, r)));
      |  return {
      |    add: counted(async r => { without(asRequest(r)); kept().push({ request: asRequest(r), body: await (await fetch(asRequest(r))).text(), headers: new Headers() }); }),
      |    put: counted(async (r, response) => {
      |      const body = await response.text();
      |      without(asRequest(r));
      |      kept().push({ request: asRequest(r), body, headers: response.headers });
      |    }),
      |    match: counted(r => {
      |      const entry = kept().find(e => matches(e, asRequest(r)));
      |      return entry && new Response(entry.body, { headers: entry.headers });
      |    }),
      |    delete: counted(r => { const n = kept().length; without(asRequest(r)); return kept().length < n; }),
      |    keys: counted(() => { scans += 1; return kept().map(e => e.request); })
      |  };
      |};
      |global.caches = {
      |  open: counted(name => store(name)), has: counted(name => stores.has(name)),
      |  keys: counted(() => [...stores.keys()]), delete: counted(name => stores.delete(name)),
      |  match: counted(async (r, options) => {
      |    for (const name of options && options.cacheName ? [options.cacheName] : [...stores.keys()]) {
      |      const hit = stores.has(name) && await store(name).match(r);
      |      if (hit) return hit;
      |    }
      |    return undefined;
      |  })
      |};
      |// the server: what it answers, null where it cannot be reached
      |let server = () => new Response('page');
      |global.fetch = r => { const answer = server(r); return answer ? Promise.resolve(answer) : Promise.reject(new TypeError('no network')); };
      |const answers = (body, headers = {}, status = 200) => { server = () => new Response(body, { status, headers }); };
      |const date = (at = now) => ({ Date: new Date(at).toUTCString() });
      |const unreachable = () => { server = () => null; };
      |global.self = { addEventListener: (kind, f) => { handlers[kind] = f; }, skipWaiting: () => Promise.resolve(),
      |  location: { origin: 'https://app.test', host: 'app.test', href: base + 'sw.js' },
      |  registration: { scope: base }, clients: { matchAll: () => Promise.resolve([]), claim: () => Promise.resolve() } };
      |require('./sw.js');
      |const lived = async kind => {
      |  const waits = [];
      |  handlers[kind]({ waitUntil: p => waits.push(p) });
      |  await Promise.all(waits);
      |  await idle();
      |};
      |const get = async (path, headers, more) => {
      |  let answer = null;
      |  handlers.fetch({ request: asked(path, headers, more), waitUntil: () => {}, respondWith: p => { answer = p; } });
      |  const response = await answer;
      |  const body = response && (response.status === 200 ? await response.text() : String(response.status));
      |  await idle();
      |  return body;
      |};
      |const page = path => get(path, {}, { mode: 'navigate' });
      |const kept = () => [...stores.values()].flat().map(e => e.request.url.slice(base.length)).filter(u => u && !u.includes('tidied')).sort();
      |// `path` fetched with these headers, then asked for with no network
      |const offline = async (path, headers, after = 0, type = 'image/png') => {
      |  answers(path, Object.assign({ 'Content-Type': type }, headers));
      |  await get(path);
      |  minutes(after);
      |  unreachable();
      |  return await get(path) === path ? 'given' : 'not given';
      |};
      |const say = (...words) => log.push(words.join(' '));
      |""".stripMargin

  private val built = Seq("index.html", "main.js", "images/a b.png", "app.wasm", "a/12ab/", "docs/index.html")

  private def run(body: String, files: Option[Seq[String]] = Some(built), offline: Seq[String] = Nil): List[String] = {
    val out = Files.createTempDirectory("webapp-kept").toFile
    Files.write(new File(out, "sw.js").toPath, WebApp.worker("v1", files = files, offline = offline).getBytes(UTF_8))
    Files.write(new File(out, "harness.js").toPath, (harness + "(async () => {\n" + body +
      "\nconsole.log(log.join('\\n'));\n})().catch(e => { console.log(e.stack); process.exit(1); });\n").getBytes(UTF_8))
    val node = new ProcessBuilder("node", "harness.js").directory(out).redirectErrorStream(true).start()
    val printed = new String(node.getInputStream.readAllBytes(), UTF_8).trim
    withClue(printed) { node.waitFor() shouldBe 0 }
    printed.split("\n").toList
  }

  "The worker" should {
    "give back an answer with a max-age only while it is fresh, and let it go once it is not" in {
      run(
        """say(await offline('tile', { 'Cache-Control': 'public, max-age=3600', ...date() }, 59));
          |say(kept());
          |minutes(1);
          |say(await get('tile'), kept().length);
          |""".stripMargin) shouldBe List("given", "tile", "503 0")
    }
    "replace an answer whenever the network works, its hour starting again" in {
      run(
        """say(await offline('tile', { 'Cache-Control': 'max-age=3600' }, 90));
          |say(await offline('tile', { 'Cache-Control': 'max-age=3600' }, 30));
          |say(await offline('tile', { 'Cache-Control': 'max-age=3600' }, 59));
          |answers('newer', { 'Cache-Control': 'max-age=3600' });
          |await get('tile');
          |unreachable();
          |say(await get('tile'), kept());
          |""".stripMargin) shouldBe List("not given", "given", "given", "newer tile")
    }
    "never keep one with no-store, and let go of what it had kept of that request" in {
      run(
        """say(await offline('mine', {}));
          |say(await offline('mine', { 'Cache-Control': 'private, No-Store' }), kept().length);
          |say(await offline('mine', { 'Cache-Control': 'max-age=3600, no-store' }), kept().length);
          |say(await offline('new.js', { 'Cache-Control': 'no-store' }, 0, 'text/javascript'), kept().length);
          |""".stripMargin) shouldBe List("given", "not given 0", "not given 0", "not given 0")
    }
    "keep the app's page as it installs, whatever it is answered with after" in {
      run(
        """answers('page', { 'Cache-Control': 'no-store' });
          |await lived('install');
          |await lived('activate');
          |await page('./');
          |await page('c/1');
          |minutes(100000);
          |unreachable();
          |say(await page('./'), await page('c/1'), await get('c/1'));
          |""".stripMargin) shouldBe List("page page 503")
    }
    "give back the build's own files however old, under a query or an escape too" in {
      run(
        """const old = { 'Cache-Control': 'max-age=60', ...date() };
          |for (const path of ['main.js?v=1', 'images/a%20b.png', 'app.wasm', 'a/12ab/l10n/en.arb', 'docs/', './'])
          |  say(path, await offline(path, old, 100000));
          |for (const path of ['images/c.png', 'a/12ac/en.arb', '/main.png', 'images/%E0%A4%A']) say(path, await offline(path, old, 100000));
          |""".stripMargin) shouldBe List("main.js?v=1 given", "images/a%20b.png given", "app.wasm given",
        "a/12ab/l10n/en.arb given", "docs/ given", "./ given", "images/c.png not given", "a/12ac/en.arb not given",
        "/main.png not given", "images/%E0%A4%A not given")
    }
    "take a script, a style sheet, a font or WebAssembly for the app's own, and what the app names" in {
      run(
        """const old = { 'Cache-Control': 'max-age=60' };
          |for (const type of ['text/javascript; charset=utf-8', 'text/css', 'font/woff2', 'application/wasm', 'application/json; x=css'])
          |  say(type, await offline('x', old, 5, type));
          |for (const path of ['config.json', 'pictures/1.png', 'config.json/x']) say(path, await offline(path, old, 5));
          |""".stripMargin, offline = Seq("/config.json", "pictures/")) shouldBe List("text/javascript; charset=utf-8 given",
        "text/css given", "font/woff2 given", "application/wasm given", "application/json; x=css not given",
        "config.json given", "pictures/1.png given", "config.json/x not given")
    }
    "keep as before what names neither, s-maxage, no-cache and private among the rest" in {
      run(
        """for (const said of [null, 'no-cache', 'private', 's-maxage=1', 'must-revalidate', 'x-max-age=1'])
          |  say(said || 'nothing', await offline('x', said ? { 'Cache-Control': said } : {}, 100000));
          |for (const said of ['max-age=0', 'max-age=soon', 'max-age=-5', 'max-age', 'no-cache, max-age=0'])
          |  say(said, await offline('y', { 'Cache-Control': said }), kept());
          |for (const said of ['Max-Age = 60', 'max-age="60"', 'private, s-maxage=1, max-age=60'])
          |  say(said, await offline('z', { 'Cache-Control': said }));
          |""".stripMargin) shouldBe List("nothing", "no-cache", "private", "s-maxage=1", "must-revalidate", "x-max-age=1")
        .map((_: String) + " given") ++ List("max-age=0", "max-age=soon", "max-age=-5", "max-age", "no-cache, max-age=0")
        .map((_: String) + " not given x") ++ List("Max-Age = 60 given", "max-age=\"60\" given",
        "private, s-maxage=1, max-age=60 given")
    }
    "count an answer's age by its Date and its Age, and call it stale where the clock cannot tell" in {
      run(
        """const hour = { 'Cache-Control': 'max-age=3600' };
          |say('old by Date', await offline('x', { ...hour, ...date(now - 50 * 60000) }, 9), await offline('x', { ...hour, ...date(now - 50 * 60000) }, 10));
          |say('old by Age', await offline('x', { ...hour, Age: '3000' }, 9), await offline('x', { ...hour, Age: '3000' }, 10));
          |say('the server ahead', await offline('x', { ...hour, ...date(now + 86400000) }, 59), await offline('x', { ...hour, ...date(now + 86400000) }, 60));
          |say('no date', await offline('x', { ...hour, Date: 'then' }, 59), await offline('x', { ...hour, Date: 'then' }, 60));
          |say('the clock put back', await offline('x', hour, -5));
          |""".stripMargin) shouldBe List("old by Date given not given", "old by Age given not given",
        "the server ahead given not given", "no date given not given", "the clock put back not given")
    }
    "let the stale go about once an hour, as a page opens or another is kept, and look through them no oftener" in {
      run(
        """const tile = async (n, most) => { answers('t', { 'Cache-Control': 'max-age=' + most }); await get('t' + n); };
          |for (let n = 0; n < 20; n++) await tile(n, n < 10 ? 60 : 86400);
          |say(kept().length, scans);
          |minutes(30);
          |await tile(20, 86400);
          |say(kept().length, scans);
          |minutes(31);
          |await tile(21, 86400);
          |say(kept().length, scans);
          |minutes(3000);
          |answers('page');
          |await page('./');
          |say(kept().length, scans);
          |""".stripMargin) shouldBe List("20 1", "21 1", "12 2", "0 3")
    }
    "judge what an older worker kept by its own headers" in {
      run(
        """const old = await caches.open('everyui-v1');
          |const put = (path, headers) => old.put(path, new Response(path, { headers }));
          |const hour = 'max-age=3600';
          |await put('./', { 'Cache-Control': 'no-store' });
          |await put('main.js', { 'Cache-Control': 'max-age=1' });
          |await put('plain', {});
          |await put('fresh', { 'Cache-Control': hour, ...date() });
          |await put('aged', { 'Cache-Control': hour, ...date(), Age: '3600' });
          |await put('stale', { 'Cache-Control': hour, ...date(now - 3600000) });
          |await put('undated', { 'Cache-Control': hour });
          |await put('secret', { 'Cache-Control': 'no-store' });
          |await (await caches.open('everyui-v0')).put('gone', new Response('gone'));
          |await (await caches.open('everyui-v0-dated')).put('gone', new Response('gone'));
          |await (await caches.open('everyui-shared')).put('shared', new Response('shared'));
          |unreachable();
          |await lived('activate');
          |say(kept());
          |say(await get('fresh'), await page('./'));
          |minutes(60);
          |say(await get('fresh'), await get('plain'), kept());
          |""".stripMargin) shouldBe List("fresh,main.js,plain,shared", "fresh ./", "503 plain main.js,plain,shared")
    }
    "keep the variants of an answer apart by its Vary" in {
      run(
        """const vary = { 'Cache-Control': 'max-age=3600', Vary: 'Accept-Language' };
          |answers('hello', vary);
          |await get('words', { 'Accept-Language': 'en' });
          |minutes(30);
          |answers('hallo', vary);
          |await get('words', { 'Accept-Language': 'de' });
          |minutes(30);
          |unreachable();
          |say(await get('words', { 'Accept-Language': 'en' }), await get('words', { 'Accept-Language': 'de' }), await get('words'));
          |""".stripMargin) shouldBe List("503 hallo 503")
    }
    "leave a redirected answer as it came, a failed one unkept, and parts of a file to the browser" in {
      run(
        """const redirected = headers => { server = () => Object.defineProperty(new Response('there', { headers }), 'redirected', { value: true }); };
          |redirected({ 'Cache-Control': 'max-age=3600', ...date() });
          |await get('r');
          |say(stores.get('everyui-v1-dated').find(e => e.request.url.endsWith('/r')).headers.has('everyui-kept'));
          |unreachable();
          |minutes(59);
          |say(await get('r'));
          |minutes(1);
          |say(await get('r'));
          |answers('missing', {}, 404);
          |await get('m');
          |say(kept().length);
          |say('left', await get('x', { Range: 'bytes=0-1' }) === null, await get('v', {}, { destination: 'video' }) === null);
          |""".stripMargin) shouldBe List("false", "there", "503", "0", "left true true")
    }
    "let no max-age run out where the build named no files, and still never keep one with no-store" in {
      run(
        """say(await offline('app.data', { 'Cache-Control': 'max-age=1' }, 100000));
          |say(await offline('mine', { 'Cache-Control': 'no-store' }));
          |""".stripMargin, files = None) shouldBe List("given", "not given")
    }
  }

  "The build" should {
    def bundle(): File = {
      val out = Files.createTempDirectory("webapp-listed").toFile
      put(out, "index.html", "<html><head></head><body><script src=\"main.js\"></script></body></html>")
      put(out, "main.js", "1")
      put(out, "images/a b.png", "2")
      WebApp.write(out, WebAppManifest("Example"), "v1", offline = Seq("./config.json"))
      out
    }
    def put(out: File, path: String, text: String): Unit = {
      val file = new File(out, path)
      file.getParentFile.mkdirs()
      Files.write(file.toPath, text.getBytes(UTF_8))
    }
    def line(out: File, name: String): String = new String(Files.readAllBytes(new File(out, "sw.js").toPath), UTF_8)
      .linesIterator.filter(_.startsWith("const " + name + " = ")).mkString("\n")

    "name its files in the worker, and those added after where it is asked to" in {
      val out = bundle()
      line(out, "BUILT") shouldBe
        """const BUILT = ["images/a b.png", "index.html", "main.js", "manifest.webmanifest", "sw.js", "webapp.js"];"""
      line(out, "OFFLINE") shouldBe """const OFFLINE = ["config.json"];"""
      put(out, "l10n/en.arb", "3")
      put(out, "l10n/en.arb.br", "3")
      put(out, "sw.js.br", "of before")
      WebApp.list(out)
      line(out, "BUILT") should include(""""index.html", "l10n/en.arb", "main.js"""")
      new File(out, "sw.js.br").exists shouldBe false
    }
    "name them again as the bundle's manifest is written, which has the worker's own hash" in {
      val out = bundle()
      put(out, "l10n/en.arb", "3")
      WebBundleManifest.write(out)
      line(out, "BUILT") should (include("\"l10n/en.arb\"") and include("\"bundle-manifest.json\""))
      val before = line(out, "BUILT")
      val fingerprint = WebBundleManifest.write(out)
      line(out, "BUILT") shouldBe before
      WebBundleManifest.json(out)._2 shouldBe fingerprint
    }
    "name a sealed bundle's directory whole, and its files at the top" in {
      val out = bundle()
      put(out, "docs/one.html", "4")
      WebBundle.seal(out, keep = Seq("docs"), compress = false)
      val listed = line(out, "BUILT")
      listed should include regex """"a/[0-9a-f]+/""""
      listed should include regex """"main\.[0-9a-f]+\.js""""
      listed should (include("\"docs/one.html\"") and include("\"web-assets.json\"") and not include "a b.png")
      line(out, "OFFLINE") shouldBe """const OFFLINE = ["config.json"];"""
    }
  }
}
