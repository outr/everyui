package everyui.sbt

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The web app's worker with the app's push module (`WebPushModule`, 0.1.98), run in Node with the module a plain
  * script: imported as the worker starts; a data push with no window in sight handed to its `onPush` and shown in its
  * words, completed by the push's tag and path; the push's stand-in where it throws, rejects, answers too late, asks
  * for it or answers none with no window open; a hidden window handed a push it answers none for; a window in sight
  * handed the push, the module not asked; a reply and a background button handed to its `onReply` and `onAction`, the
  * window told it was handled and its answer shown in the notification's place; a push the page shows (`{everyui:
  * "show"}`); and a worker whose module fails to load showing the stand-in. */
class WebAppPushModuleSpec extends AnyWordSpec with Matchers {
  private val harness =
    """const handlers = {};
      |global.log = [];
      |let windows = [];
      |global.importScripts = function () {
      |  [].slice.call(arguments).forEach(u => { log.push('import ' + u); require('./' + u.split('?')[0]); });
      |};
      |const page = (name, visible) => ({ url: 'https://app.test/c', focused: visible,
      |  visibilityState: visible ? 'visible' : 'hidden', postMessage: d => log.push(name + ' ' + JSON.stringify(d)),
      |  focus: () => { log.push('focus ' + name); return Promise.resolve(); } });
      |global.self = {
      |  addEventListener: (kind, f) => { handlers[kind] = f; },
      |  location: { origin: 'https://app.test', href: 'https://app.test/sw.js' },
      |  registration: { scope: 'https://app.test/', getNotifications: () => Promise.resolve([]),
      |    showNotification: (title, options) => {
      |      log.push('shown ' + JSON.stringify([title, options.body, options.tag || null, options.data.path,
      |        (options.actions || []).map(a => a.action)]));
      |      return Promise.resolve();
      |    } },
      |  clients: { matchAll: () => Promise.resolve(windows), openWindow: u => { log.push('open ' + u); return Promise.resolve(); },
      |    claim: () => Promise.resolve() }
      |};
      |global.caches = { open: () => Promise.resolve({ add: () => Promise.resolve() }), keys: () => Promise.resolve([]) };
      |require('./sw.js');
      |const waited = (kind, event) => new Promise(done => {
      |  const waits = [];
      |  event.waitUntil = p => waits.push(p);
      |  handlers[kind](event);
      |  Promise.all(waits).then(done);
      |});
      |const push = payload => waited('push', { data: { json: () => payload } });
      |const click = (data, action, reply) => waited('notificationclick',
      |  { action, reply, notification: { data, close: () => log.push('closed') } });
      |const sealed = (tag, mode) => ({ dataOnly: 'true', title: 'Voidcraft', body: 'New message', tag, path: '/c/' + tag,
      |  conversationId: tag, mode });
      |(async () => {
      |  log.push('-- no window');
      |  await push(sealed('c1', 'open'));
      |  await push(sealed('c2', 'throw'));
      |  await push(sealed('c3', 'reject'));
      |  await push(sealed('c4', 'slow'));
      |  await push(sealed('c5', 'standIn'));
      |  await push({ tag: 'c6', mode: 'none', noticeStandIn: 'true' });
      |  log.push('-- a hidden window');
      |  windows = [page('hidden', false)];
      |  await push({ mode: 'none', sync: 'mail' });
      |  await push(sealed('c7', 'throw'));
      |  log.push('-- a window in sight');
      |  windows = [page('seen', true)];
      |  await push(sealed('c8', 'open'));
      |  log.push('-- a reply and Mark read');
      |  windows = [page('hidden', false)];
      |  const message = { title: 'Ann', body: 'Lunch?', path: '/c/c1', tag: 'c1', data: { conversationId: 'c1' },
      |    actions: [{ id: 'reply', label: 'Reply', input: true, background: false },
      |      { id: 'read', label: 'Mark read', background: true }, { id: 'open', label: 'Open', background: false }] };
      |  await click(message, 'reply', 'See you then');
      |  await click(message, 'read');
      |  await click(message, 'open');
      |  log.push('-- the page shows one');
      |  await waited('message', { data: { everyui: 'show', keys: { title: 'Shown', body: 'by the page', tag: 's1' } } });
      |  console.log(log.join('\n'));
      |})();
      |""".stripMargin

  private val moduleScript =
    """self.everyuiPush = {
      |  onPush: (keys, context) => {
      |    log.push('onPush ' + keys.conversationId + ' ' + keys.mode + ' windows ' + context.windows +
      |      (keys.noticeStandIn === undefined ? '' : ' with noticeStandIn'));
      |    if (keys.mode === 'throw') throw new Error('could not open it');
      |    if (keys.mode === 'reject') return Promise.reject(new Error('no key'));
      |    if (keys.mode === 'slow') return new Promise(() => {});
      |    if (keys.mode === 'standIn') return { standIn: true };
      |    if (keys.mode === 'none') return null;
      |    return { title: 'Ann', body: 'Lunch on Friday?', noticeConversation: keys.conversationId,
      |      noticeSenderName: 'Ann', actions: JSON.stringify([{ id: 'reply', label: 'Reply', input: true },
      |        { id: 'read', label: 'Mark read', background: true }]) };
      |  },
      |  onReply: (chosen, context) => {
      |    log.push('onReply ' + chosen.id + ' "' + chosen.text + '" ' + chosen.message.data.conversationId);
      |    return { title: 'Ann', body: 'You: ' + chosen.text, noticeConversation: 'c1', noticeSenderName: 'Ann' };
      |  },
      |  onAction: (chosen, context) => {
      |    log.push('onAction ' + chosen.id + ' ' + chosen.message.data.conversationId);
      |    return null;
      |  }
      |};
      |""".stripMargin

  private def run(push: WebPushModule, moduleText: Option[String]): List[String] = {
    val out = Files.createTempDirectory("webapp-push-module").toFile
    val dir = new File(out, "everyui-workers/" + push.worker.name)
    dir.mkdirs()
    moduleText.foreach(t => Files.write(new File(dir, "push.js").toPath, t.getBytes(UTF_8)))
    Files.write(new File(out, "sw.js").toPath,
      WebApp.worker("abc123", None, Some(push.json(out, "Example"))).getBytes(UTF_8))
    Files.write(new File(out, "harness.js").toPath, harness.getBytes(UTF_8))
    val node = new ProcessBuilder("node", "harness.js").directory(out).redirectErrorStream(true).start()
    val printed = new String(node.getInputStream.readAllBytes(), UTF_8).trim
    node.waitFor() shouldBe 0
    printed.split("\n").toList.filterNot(_.startsWith("[everyui]"))
  }

  private def module(at: File = new File("push.js")): WebPushModule =
    WebPushModule(WebWorker("push", scripts = Seq(WebAsset(at, "push.js"))), answerWithin = 200)

  "The worker with a push module" should {
    "word a data push with the module, else show its stand-in, and hand replies and buttons to it" in {
      val printed = run(module(), Some(moduleScript))
      printed.head should startWith("import everyui-workers/push/push.js?v=")
      val shown = (title: String, body: String, tag: String, path: String, actions: String) =>
        "shown " + s"""["$title","$body","$tag","$path",[$actions]]"""
      printed.tail shouldBe List(
        "-- no window",
        "onPush c1 open windows 0",
        shown("Ann", "Lunch on Friday?", "c1", "/c/c1", "\"reply\",\"read\""),
        "onPush c2 throw windows 0",
        shown("Voidcraft", "New message", "c2", "/c/c2", ""),
        "onPush c3 reject windows 0",
        shown("Voidcraft", "New message", "c3", "/c/c3", ""),
        "onPush c4 slow windows 0",
        shown("Voidcraft", "New message", "c4", "/c/c4", ""),
        "onPush c5 standIn windows 0",
        shown("Voidcraft", "New message", "c5", "/c/c5", ""),
        "onPush undefined none windows 0",
        """shown ["Example","New notification","c6",null,[]]""",
        "-- a hidden window",
        "onPush undefined none windows 1",
        """hidden {"everyui":"data","data":{"mode":"none","sync":"mail"}}""",
        "onPush c7 throw windows 1",
        """hidden {"everyui":"data","data":{"title":"Voidcraft","body":"New message","tag":"c7","path":"/c/c7",""" +
          """"conversationId":"c7","mode":"throw"}}""",
        shown("Voidcraft", "New message", "c7", "/c/c7", ""),
        "-- a window in sight",
        """seen {"everyui":"data","data":{"title":"Voidcraft","body":"New message","tag":"c8","path":"/c/c8",""" +
          """"conversationId":"c8","mode":"open"}}""",
        "-- a reply and Mark read",
        "closed",
        "onReply reply \"See you then\" c1",
        "hidden {\"everyui\":\"handled\",\"id\":\"reply\",\"message\":" + message + ",\"text\":\"See you then\"}",
        shown("Ann", "You: See you then", "c1", "/c/c1", ""),
        "closed",
        "onAction read c1",
        "hidden {\"everyui\":\"handled\",\"id\":\"read\",\"message\":" + message + ",\"text\":null}",
        "closed",
        "hidden {\"everyui\":\"act\",\"id\":\"open\",\"message\":" + message + ",\"text\":null}",
        "focus hidden",
        "-- the page shows one",
        """shown ["Shown","by the page","s1",null,[]]""")
    }
    "show the stand-in where the module did not load" in {
      val printed = run(module(), None)
      printed should contain("""shown ["Voidcraft","New message","c1","/c/c1",[]]""")
      printed.exists(_.startsWith("onPush")) shouldBe false
    }
    "name the module's files with their bytes, and the stand-in's words" in {
      val out = Files.createTempDirectory("webapp-push-json").toFile
      val dir = new File(out, "everyui-workers/push")
      dir.mkdirs()
      Files.write(new File(dir, "push.js").toPath, "self.everyuiPush = {};".getBytes(UTF_8))
      val json = WebAppManifest.compact(module().json(out, "Voidcraft"))
      json should include("\"scripts\": [\"everyui-workers/push/push.js?v=" +
        WebScripts.hash("self.everyuiPush = {};".getBytes(UTF_8)) + "\"]")
      json should include("\"main\": null")
      json should include("\"title\": \"Voidcraft\"")
      json should include("\"body\": \"New notification\"")
      json should include("\"wait\": 200")
      WebApp.worker("v1") should include("const PUSH = null;")
      WebApp.worker("v1", None, Some(module().json(out, "Voidcraft"))) should include(
        "typeof wasm_bindgen === 'function' ? wasm_bindgen : self[PUSH.global]")
    }
  }

  private val message =
    """{"title":"Ann","body":"Lunch?","path":"/c/c1","tag":"c1","data":{"conversationId":"c1"},""" +
      """"actions":[{"id":"reply","label":"Reply","input":true,"background":false},""" +
      """{"id":"read","label":"Mark read","background":true},{"id":"open","label":"Open","background":false}]}"""
}
