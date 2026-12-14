package everyui.sbt

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The web app's worker and a picture inside a push (WebApp.worker): "noticeImage" is the notification's image where
  * it is an http(s) URL, which Chrome and Edge show large; it and the lock screen's keys ("visibility", "publicTitle",
  * "publicBody") are handed to a window as the push's own, not its data, and change nothing else. Run in Node. */
class WebAppPictureSpec extends AnyWordSpec with Matchers {
  private val worker = WebApp.worker("abc123")

  "The worker" should {
    "show a push's noticeImage as its notification's image, and hand the window the new keys" in {
      worker should include("KEYS.push('noticeImage', 'noticeImageType', 'visibility', 'publicTitle', 'publicBody');")
      val out = Files.createTempDirectory("webapp-image").toFile
      Files.write(new File(out, "sw.js").toPath, worker.getBytes(UTF_8))
      Files.write(new File(out, "harness.js").toPath,
        """const handlers = {};
          |const log = [];
          |let windows = [];
          |global.self = {
          |  addEventListener: (kind, f) => { handlers[kind] = f; },
          |  location: { origin: 'https://app.test' },
          |  registration: { scope: 'https://app.test/', getNotifications: () => Promise.resolve([]),
          |    showNotification: (title, options) => { log.push(JSON.stringify([title, options.body, options.image || null,
          |      options.data.noticeImage, options.data.noticeImageType, options.data.visibility, options.data.data]));
          |      return Promise.resolve(); } },
          |  clients: { matchAll: () => Promise.resolve(windows), claim: () => Promise.resolve() }
          |};
          |global.caches = { open: () => Promise.resolve({ add: () => Promise.resolve() }), keys: () => Promise.resolve([]) };
          |require('./sw.js');
          |const push = payload => new Promise(done => {
          |  const waits = [];
          |  handlers.push({ data: { json: () => payload }, waitUntil: p => waits.push(p) });
          |  Promise.all(waits).then(done);
          |});
          |(async () => {
          |  await push({ title: 'Ann', body: 'Look', noticeImage: 'https://x.io/s/p.jpg?sig=1', noticeImageType: 'image/jpeg',
          |    visibility: 'private', publicTitle: 'Voidcraft', room: '7' });
          |  await push({ title: 'Ann', body: 'Look', noticeImage: 'file:///etc/passwd' });
          |  await push({ title: 'Ann', body: 'Plain' });
          |  windows = [{ focused: true, visibilityState: 'visible', postMessage: d => log.push(JSON.stringify([
          |    d.message.noticeImage, d.message.visibility, d.message.publicTitle, d.message.publicBody, d.message.data])) }];
          |  await push({ title: 'Seen', body: 'b', noticeImage: 'https://x.io/p.png', visibility: 'secret', publicBody: 'x' });
          |  console.log(log.join('\n'));
          |})();
          |""".stripMargin.getBytes(UTF_8))
      val node = new ProcessBuilder("node", "harness.js").directory(out).redirectErrorStream(true).start()
      val printed = new String(node.getInputStream.readAllBytes(), UTF_8).trim
      node.waitFor() shouldBe 0
      printed.split("\n").toList shouldBe List(
        """["Ann","Look","https://x.io/s/p.jpg?sig=1","https://x.io/s/p.jpg?sig=1","image/jpeg","private",{"room":"7"}]""",
        """["Ann","Look",null,"file:///etc/passwd",null,null,{}]""",
        """["Ann","Plain",null,null,null,null,{}]""",
        """["https://x.io/p.png","secret",null,"x",{}]""")
    }
  }
}
