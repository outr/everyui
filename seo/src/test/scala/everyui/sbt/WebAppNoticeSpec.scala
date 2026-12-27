package everyui.sbt

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The web app's worker and the buttons of a notice the page shows itself (`Platform.showNotice`, a `Notice`'s
  * `actions`, which the page hands the worker in the notification's data): run in Node with a page or none, each
  * click's work logged. A button that opens the app tells the window that showed the notice (else the app's window
  * most recently in front) and focuses it, or opens the app at its path; one that runs an action tells a window without
  * bringing it forward, or opens the app with what was pressed kept for it; a plain click is as it was. */
class WebAppNoticeSpec extends AnyWordSpec with Matchers {
  private val worker = WebApp.worker("abc123")

  "The worker" should {
    "hand a notice's buttons to the page that showed it, another, or a page it opens" in {
      val out = Files.createTempDirectory("webapp-notice").toFile
      Files.write(new File(out, "sw.js").toPath, worker.getBytes(UTF_8))
      Files.write(new File(out, "harness.js").toPath,
        """const handlers = {};
          |const log = [];
          |let windows = [];
          |let byId = {};
          |const page = (name, id) => ({ id, url: 'https://app.test/mail', focused: false, visibilityState: 'hidden',
          |  postMessage: d => log.push(name + ' ' + JSON.stringify(d)),
          |  focus: () => { log.push('focus ' + name); return Promise.resolve(); } });
          |global.self = {
          |  addEventListener: (kind, f) => { handlers[kind] = f; },
          |  crypto: { getRandomValues: a => a.fill(7) },
          |  indexedDB: { open: () => {
          |    const asked = { result: { close: () => {}, transaction: () => {
          |      const change = { objectStore: () => ({ openCursor: () => ({}), put: (v, k) => {
          |        delete v.pressedAt;
          |        log.push('kept ' + k + ' ' + JSON.stringify(v));
          |      } }) };
          |      setTimeout(() => change.oncomplete(), 0);
          |      return change;
          |    } } };
          |    setTimeout(() => asked.onsuccess(), 0);
          |    return asked;
          |  } },
          |  location: { origin: 'https://app.test' },
          |  registration: { scope: 'https://app.test/', getNotifications: () => Promise.resolve([]),
          |    showNotification: () => Promise.resolve() },
          |  clients: { matchAll: () => Promise.resolve(windows), get: id => Promise.resolve(byId[id]),
          |    openWindow: u => { log.push('open ' + u); return Promise.resolve(); }, claim: () => Promise.resolve() }
          |};
          |global.caches = { open: () => Promise.resolve({ add: () => Promise.resolve() }), keys: () => Promise.resolve([]) };
          |require('./sw.js');
          |const click = (data, action) => new Promise(done => {
          |  const waits = [];
          |  handlers.notificationclick({ action, notification: { data, close: () => log.push('closed') },
          |    waitUntil: p => waits.push(p) });
          |  Promise.all(waits).then(done);
          |});
          |const data = { everyui: 'notice', key: 'tag:t1', client: 'c1', tag: 't1', actions: [
          |  { id: 'a0', title: 'Open', path: '/x/1', run: false },
          |  { id: 'a1', title: 'Pause', run: true, name: 'pause', args: { n: '2' } }] };
          |(async () => {
          |  log.push('-- the page that showed it');
          |  const shower = page('shower', 'c1');
          |  const other = page('other', 'c2');
          |  byId = { c1: shower, c2: other };
          |  windows = [other, shower];
          |  await click(data, 'a0');
          |  await click(data, 'a1');
          |  await click(data, '');
          |  log.push('-- it has closed, another is open');
          |  byId = { c2: other };
          |  windows = [other];
          |  await click(data, 'a0');
          |  await click(data, 'a1');
          |  log.push('-- none is open');
          |  byId = {};
          |  windows = [];
          |  await click(data, 'a0');
          |  await click(data, 'a1');
          |  await click(data, '');
          |  log.push('-- a path elsewhere');
          |  await click(Object.assign({}, data, { actions: [{ id: 'a0', title: 'Away', path: '//evil.test/x', run: false }] }), 'a0');
          |  console.log(log.join('\n'));
          |})();
          |""".stripMargin.getBytes(UTF_8))
      val node = new ProcessBuilder("node", "harness.js").directory(out).redirectErrorStream(true).start()
      val printed = new String(node.getInputStream.readAllBytes(), UTF_8).trim
      node.waitFor() shouldBe 0
      val open = """{"everyui":"notice-act","notice":"t1","path":"/x/1","run":false,"name":"","args":{}}"""
      val run = """{"everyui":"notice-act","notice":"t1","path":"","run":true,"name":"pause","args":{"n":"2"}}"""
      val token = "07" * 16
      printed.split("\n").toList shouldBe List(
        "-- the page that showed it",
        "closed", "shower " + open, "focus shower",
        "closed", "shower " + run,
        "closed", """shower {"everyui":"notice","key":"tag:t1"}""", "focus shower",
        "-- it has closed, another is open",
        "closed", "other " + open, "focus other",
        "closed", "other " + run,
        "-- none is open",
        "closed", "open https://app.test/x/1",
        "closed", "kept everyui-notice-press:" + token + " " + run, "open https://app.test/?everyui-notice-press=" + token,
        "closed", "open https://app.test/",
        "-- a path elsewhere",
        "closed", "open https://app.test/")
    }
  }
}
