package everyui.sbt

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The web app's worker and a push that names who it is for ("onlyFor", 0.1.107), run in Node with an IndexedDB that
  * holds the page's mark: shown, or handed to a window, only where it is the one kept; else nothing of it shown,
  * closed, handed on or given to the push module, a browser that wants something shown for every push given a notice of
  * the app's name alone. The mark is compared again once the module has answered and once the notice is shown. */
class WebAppOnlyForSpec extends AnyWordSpec with Matchers {
  private val harness =
    """const handlers = {};
      |const log = [];
      |console.info = () => {};
      |let windows = [];
      |let kept;                // the mark kept, undefined where there is none
      |let broken = false;      // IndexedDB refused
      |let reads = 0;
      |let whileShowing = () => {};
      |let shown = [];
      |const later = (request, result) => { setTimeout(() => { request.result = result; request.onsuccess(); }, 0); return request; };
      |const page = visible => ({ url: 'https://app.test/c', focused: visible,
      |  visibilityState: visible ? 'visible' : 'hidden', postMessage: d => log.push('told ' + JSON.stringify(
      |    [d.everyui, d.everyui === 'data' ? d.data.onlyFor : d.message.onlyFor])) });
      |global.self = {
      |  addEventListener: (kind, f) => { handlers[kind] = f; },
      |  navigator: { userAgent: process.argv[2] },
      |  indexedDB: { open: (name, version) => {
      |    reads += 1;
      |    if (broken) throw new Error('refused');
      |    return later({}, { close: () => {}, transaction: () => ({ objectStore: store => ({
      |      get: key => later({}, name + version + store + key === 'everyui-push1keptonlyFor' ? kept : 'wrong') }) }) });
      |  } },
      |  location: { origin: 'https://app.test', host: 'app.test', href: 'https://app.test/sw.js' },
      |  registration: { scope: 'https://app.test/',
      |    getNotifications: f => { if (f) log.push('asked for ' + f.tag); return Promise.resolve(shown); },
      |    showNotification: (title, options) => {
      |      log.push('shown ' + JSON.stringify([title, options.body || null, options.data.onlyFor || null]));
      |      shown.push({ title, data: options.data, close: () => log.push('closed ' + title) });
      |      whileShowing();
      |      return Promise.resolve();
      |    } },
      |  clients: { matchAll: () => Promise.resolve(windows), claim: () => Promise.resolve() }
      |};
      |global.caches = { open: () => Promise.resolve({ add: () => Promise.resolve() }), keys: () => Promise.resolve([]) };
      |const asModule = f => { self.everyuiPush = { onPush: keys => { log.push('module ' + keys.sealed); return f(); } }; };
      |global.importScripts = () => {};
      |require('./sw.js');
      |const waited = (kind, event) => new Promise(done => {
      |  const waits = [];
      |  event.waitUntil = p => waits.push(p);
      |  handlers[kind](event);
      |  Promise.all(waits).then(done);
      |});
      |const push = payload => waited('push', { data: { json: () => payload } });
      |const at = async (name, f) => { log.push('-- ' + name); shown = []; await f(); };
      |const ann = { title: 'Ann', body: 'Lunch?', tag: 'c1', onlyFor: 's-1' };
      |""".stripMargin

  private val chrome = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
  private val firefox = "Mozilla/5.0 (X11; Linux x86_64; rv:143.0) Gecko/20100101 Firefox/143.0"
  private val safari =
    "Mozilla/5.0 (iPhone; CPU iPhone OS 18_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148"

  private def run(agent: String, body: String, module: Boolean = false): List[String] = {
    val out = Files.createTempDirectory("webapp-only-for").toFile
    val push = if (!module) None else Some(WebPushModule(WebWorker("push",
      scripts = Seq(WebAsset(new File("push.js"), "push.js"))), answerWithin = 5000).json(out, "Example"))
    Files.write(new File(out, "sw.js").toPath, WebApp.worker("abc123", None, push, "Example").getBytes(UTF_8))
    Files.write(new File(out, "harness.js").toPath,
      (harness + "(async () => {\n" + body + "\nconsole.log(log.join('\\n'));\n})();\n").getBytes(UTF_8))
    val node = new ProcessBuilder("node", "harness.js", agent).directory(out).redirectErrorStream(true).start()
    val printed = new String(node.getInputStream.readAllBytes(), UTF_8).trim
    withClue(printed) { node.waitFor() shouldBe 0 }
    printed.split("\n").toList
  }

  "The worker" should {
    "show a push that names who it is for only where that is exactly the mark kept" in {
      run(chrome,
        """await at('kept', async () => { kept = 's-1'; await push(ann); });
          |await at('another', async () => { kept = 's-2'; await push(ann); });
          |await at('nearly', async () => { kept = 's-1 '; await push(ann); });
          |await at('none', async () => { kept = undefined; await push(ann); });
          |await at('unreadable', async () => { broken = true; kept = 's-1'; await push(ann); broken = false; });
          |await at('a number', async () => { kept = '7'; await push({ title: 'Seven', onlyFor: 7 }); });
          |await at('names no one', async () => { reads = 0; kept = undefined;
          |  await push({ title: 'All', body: 'hi' }); await push({ title: 'All', body: 'hi', onlyFor: '' });
          |  log.push('reads ' + reads); });
          |""".stripMargin) shouldBe List(
        "-- kept", """shown ["Ann","Lunch?","s-1"]""",
        "-- another", "-- nearly", "-- none", "-- unreadable",
        "-- a number", """shown ["Seven",null,"7"]""",
        "-- names no one", """shown ["All","hi",null]""", """shown ["All","hi",null]""", "reads 0")
    }
    "close nothing and tell no window of one for someone else, and hand a window one that is not" in {
      run(chrome,
        """windows = [page(true)];
          |await at('another', async () => { kept = 's-2'; await push(ann); await push({ close: 'c1', onlyFor: 's-1' });
          |  await push({ sync: 'mail', onlyFor: 's-1' }); });
          |await at('kept', async () => { kept = 's-1'; await push(ann); await push({ close: 'c1', onlyFor: 's-1', dataOnly: 'true' }); });
          |""".stripMargin) shouldBe List(
        "-- another",
        "-- kept", """told ["push","s-1"]""", "asked for c1", """told ["data","s-1"]""")
    }
    "give Firefox and Safari the app's name alone for one dropped, but with a window in sight" in {
      List(firefox, safari).foreach { agent =>
        run(agent,
          """kept = 's-2';
            |await at('closed', async () => { await push(ann); await push({ sync: 'mail', onlyFor: 's-1' }); });
            |await at('hidden', async () => { windows = [page(false)]; await push(ann); });
            |await at('in sight', async () => { windows = [page(true)]; await push(ann); });
            |""".stripMargin) shouldBe List(
          "-- closed", """shown ["Example",null,null]""", """shown ["Example",null,null]""",
          "-- hidden", """shown ["Example",null,null]""",
          "-- in sight")
      }
    }
    "ask the push module nothing for someone else, and compare again once it has answered" in {
      run(chrome,
        """const sealed = { dataOnly: 'true', title: 'Voidcraft', body: 'New message', sealed: 'x', onlyFor: 's-1' };
          |const words = { title: 'Ann', body: 'Lunch?' };
          |await at('another', async () => { kept = 's-2'; asModule(() => words); await push(sealed); });
          |await at('kept', async () => { kept = 's-1'; await push(sealed); });
          |await at('signed out meanwhile', async () => { asModule(() => { kept = undefined; return words; }); await push(sealed); });
          |await at('and it failed', async () => { kept = 's-1'; windows = [page(false)];
          |  asModule(() => { kept = 's-2'; return { standIn: true }; }); await push(sealed); });
          |""".stripMargin, module = true) shouldBe List(
        "-- another",
        "-- kept", "module x", """shown ["Ann","Lunch?","s-1"]""",
        "-- signed out meanwhile", "module x",
        "-- and it failed", "module x")
    }
    "close one shown as the mark changed, and hold one the page shows to the mark too" in {
      run(chrome,
        """await at('changed', async () => { kept = 's-1';
          |  await push({ title: 'Older', body: 'stays', onlyFor: 's-1' });
          |  whileShowing = () => { kept = 's-2'; }; await push(ann); whileShowing = () => {}; });
          |const show = keys => waited('message', { data: { everyui: 'show', keys } });
          |await at('the page', async () => { await show(ann); kept = 's-1'; await show(ann); });
          |""".stripMargin) shouldBe List(
        "-- changed", """shown ["Older","stays","s-1"]""", """shown ["Ann","Lunch?","s-1"]""", "closed Ann",
        "-- the page", """shown ["Ann","Lunch?","s-1"]""")
    }
  }
}
