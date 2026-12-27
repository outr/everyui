package everyui.sbt

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files

/** Makes an EveryUI web bundle installable: a browser offers to install it, and it then runs in a window of its own.
  * From an app's build, after its bundle is written (index.html next to main.js):
  *
  * {{{
  *   WebApp.write(out, WebAppManifest("Voidcraft", icons = Seq(
  *     WebAppIcon("icons/192.png", "192x192"), WebAppIcon("icons/512.png", "512x512"),
  *     WebAppIcon("icons/maskable-512.png", "512x512", "maskable"))), version)
  * }}}
  *
  * It writes `manifest.webmanifest`, `sw.js` and `webapp.js` (which registers it) into `out`, and links them from `out/index.html`: the manifest, the theme
  * colour and an Apple touch icon in its head, the service worker's registration before its body ends. With a push
  * module (`push`: `Some(module.json(out, manifest.name))`, `WebPushModule`, 0.1.98), written after the workers' files
  * (`WebWorkerFiles.writeTo`), the worker imports the app's own code for its pushes, which words a data push with no
  * window open (a decrypted message) and takes the replies typed into its notifications. The service
  * worker is the least a browser asks for: it answers from the network, keeping what it fetched, so the app still opens
  * without one; `version` names its cache, so a new bundle starts a new one and the old is let go. A manifest with a
  * share target (`WebAppManifest.shareTarget`) has the worker take its POST shares, files and all (`worker`).
  *
  * The worker is told the files in `out` (0.1.120): those are the app's own, given back with no network however old, where
  * any other answer with a `max-age` is given back only while fresh. So it is called once the bundle is written; where
  * files are added after it, `WebApp.list(out)` names them (`WebBundle.seal` and `WebBundleManifest.write` do so
  * themselves). `offline` names what the app's server answers that the app needs with no network whatever its max-age:
  * paths ("config.json"), or everything under one ("pictures/"). Plain Scala (and fabric's JSON), for an sbt build to compile in (CONSUMING.md). */
object WebApp {
  def write(out: File, manifest: WebAppManifest, version: String, push: Option[fabric.Json] = None,
            offline: Seq[String] = Nil): Unit = {
    Files.write(new File(out, "manifest.webmanifest").toPath, manifest.json.getBytes(UTF_8))
    Files.write(new File(out, "sw.js").toPath,
      worker(version, manifest.shareTargetJson, push, manifest.name, offline = offline).getBytes(UTF_8))
    Files.write(new File(out, "webapp.js").toPath, registration.getBytes(UTF_8))
    val page = new File(out, "index.html")
    Files.write(page.toPath, link(new String(Files.readAllBytes(page.toPath), UTF_8), manifest).getBytes(UTF_8))
    list(out)
  }

  /** Names the files now in `out` in its `sw.js` as the app's own, in place of those named before; nothing where it has
    * none. `under` are directories named whole ("a/<hash>/", the one `WebBundle.seal` makes), and `also` files still to
    * be written. For files copied in after `write`. A copy compressed before (sw.js.br) is let go where the list
    * changed. (0.1.120) */
  def list(out: File, under: Seq[String] = Nil, also: Seq[String] = Nil): Unit = {
    val script = new File(out, "sw.js")
    if (script.isFile) {
      val all = paths(out, "")
      val present = all.toSet
      val files = all.filterNot(p => under.exists(u => p.startsWith(u)) ||
        Seq(".br", ".gz").exists(s => p.endsWith(s) && present(p.stripSuffix(s))))
      val line = "const BUILT = " + names((under ++ files ++ also).distinct.sorted) + ";"
      val text = new String(Files.readAllBytes(script.toPath), UTF_8)
      val listed = text.replaceFirst("(?m)^const BUILT = .*$", java.util.regex.Matcher.quoteReplacement(line))
      if (listed != text) {
        Files.write(script.toPath, listed.getBytes(UTF_8))
        Seq(".br", ".gz").foreach(s => Files.deleteIfExists(new File(out, "sw.js" + s).toPath))
      }
    }
  }

  private def paths(dir: File, at: String): Seq[String] =
    dir.listFiles().toSeq.flatMap(f => if (f.isDirectory) paths(f, at + f.getName + "/") else Seq(at + f.getName))

  private def names(paths: Seq[String]): String = WebAppManifest.compact(fabric.arr(paths.map(p => fabric.str(p))*))

  /** `html` with the manifest, the theme colour, a touch icon and the worker's registration linked in (once). */
  def link(html: String, manifest: WebAppManifest): String = if (html.contains("manifest.webmanifest")) html else {
    val touch = manifest.icons.filter(_.purpose == "any").sortBy(i => -i.sizes.takeWhile(_.isDigit).toIntOption.getOrElse(0))
      .headOption.map(i => s"""\n  <link rel="apple-touch-icon" href="${i.src}">""").getOrElse("")
    val head = s"""  <link rel="manifest" href="manifest.webmanifest">
  <meta name="theme-color" content="${manifest.themeColor}">$touch
"""
    val register = """  <script src="webapp.js"></script>
"""
    val withHead = html.replaceFirst("(?i)</head>", java.util.regex.Matcher.quoteReplacement(head + "</head>"))
    withHead.replaceFirst("(?i)</body>", java.util.regex.Matcher.quoteReplacement(register + "</body>"))
  }

  /** What registers the service worker: a file of its own, so a page whose policy allows no inline script still runs it.
    * A browser that will not have it (an extension's `worker-src 'none'`, a private window, a page framed without
    * the right) is told as one quiet warning, and as an `everyui-sw-refused` event on `window` (its `detail` what was
    * said) for an app that wants to know, rather than as an uncaught rejection, which an app's error reporting took for
    * a failure of its own. */
  val registration: String =
    """(function () {
      |  function refused(e) {
      |    var said = String((e && e.message) || e);
      |    console.warn("Service worker not registered: " + said);
      |    try { window.dispatchEvent(new CustomEvent("everyui-sw-refused", { detail: said })); } catch (ignored) {}
      |  }
      |  try {
      |    if ("serviceWorker" in navigator) navigator.serviceWorker.register("sw.js").catch(refused);
      |  } catch (e) { refused(e); }
      |})();
      |""".stripMargin

  /** The service worker: the network first, what it fetched kept in a cache named by `version` for when it is not
    * there, and older caches cleared once this one is in charge. Only whole answers (200) are kept: a video, a sound
    * and any request for part of a file (a `Range`, answered 206) are left to the browser, streamed and never kept.
    * An answer's own `Cache-Control` is heeded (0.1.120): one with `no-store` is not kept, whatever it is, and one with
    * `max-age` is given back only while fresh and then let go, unless it is the app's own: a file of the build (`list`),
    * one `offline` names, or a script, a style sheet, a font or WebAssembly by its `Content-Type`, which an app opens
    * with whoever added it. Those with a `max-age` are in a cache of their own, stamped (`everyui-kept`) with when they
    * came and when they are stale, by `Date` and `Age` where the answer has them; a clock now earlier than when one came
    * tells nothing, so it counts as stale. The stale are let go as they are asked for, and all of them about once an hour,
    * as a page opens or one more is kept. With neither directive (`no-cache`, `private` and `s-maxage` among the rest)
    * an answer is kept as before. A worker written with no list of files (`worker` by itself) lets no `max-age` run out.
    * The app's page (`./`) is kept as it installs, so a page opened at any of the app's paths while the server is away
    * (a restart) is the app's page, the first visit
    * too; what is neither fetched nor kept is answered 503, a page saying so and trying again every 3 s for a page
    * opened, never no answer at all (which the browser shows as its own error, and does not try again). And push notifications (`everyui.push.Push`): a
    * push's JSON payload, `{"title", "body", "path"}`, goes to a window of the app that is in sight, which shows it its
    * own way, and otherwise is shown as a notification, in place of the one shown with its `tag` where it has one
    * (sounding again only with `renotify`); a push of `{"close": tag}` closes those shown with that tag; a tap on one
    * focuses a window of the app and tells it (`everyui.push.Push.opened`, and the app goes to the path), or opens the
    * app at the path when none is open. Its buttons ("actions", an array or JSON text of one, `everyui.push.PushButton`)
    * are the notification's actions; one chosen tells an open window of the app (`{everyui: "act", id, message}`,
    * `everyui.push.Push.acted`), brought forward unless the button runs in the background, or opens the app at the
    * button's path (else the push's), the button and the push kept for the page under a random name, which alone goes in
    * its address (`openPressed`, 0.1.126: an address can be written by anyone; a button's `requiresUnlock` is carried
    * with it, and nothing more: a browser's notification is on no lock screen). A copy
    * button (`copy`) is not shown, a browser writing the clipboard only from a page as the person acts in it; a window
    * in sight is handed it with the rest. What else
    * the push says is its `data`. A data push (neither title nor body but more than a close, or `"dataOnly": "true"`,
    * `everyui.push.PushMessage.isData`) is never shown: its keys as sent go to a window of the app, the one in sight
    * or else any (`{everyui: "data", data}`, `everyui.push.Push.data`), and with none open to nothing, a browser
    * running no app code without a window (Chrome then may show its own "updated in the background" notice). A
    * Markdown push (`"format": "markdown"`) is shown as plain words, its title, body and lines (`WebPushText`), and
    * handed to a window as it was sent. A push's "noticePicture" (`everyui.push.PushMessage`) is its notification's
    * icon where it names none of its own under "icon", else a conversation's "noticeSenderPicture" or
    * "noticeConversationPicture"; a conversation's message ("noticeConversation") is titled with its sender and the
    * conversation ("Ann · Team chat", `everyui.push.PushConversation.heading`), and its keys handed to a window with
    * the rest; a plain "conversationId" or "senderName" is the push's data. A push's "noticeImage" (an http(s) URL) is its
    * notification's image, which Chrome and Edge show large and others leave; its "visibility", "publicTitle" and
    * "publicBody" are handed to a window and change nothing, a page having no say over a locked screen. A path off the
    * app's own origin opens the app's start instead.
    * A subscription the browser renews is subscribed again with the same key and handed to the open windows
    * (`everyui.push.Push.tokens`). A notification a page showed itself (`Platform.showNotice`) is answered by the page:
    * a click on it focuses the window that showed it, which the page learnt by asking the worker its id
    * (`{everyui: "client"}`), and hands it the click (`{everyui: "notice", key}`); where that window is not known, every
    * window of the app is told, the one most recently in front focused, and with none open the app is opened.
    * And a share target's POST (`shareTarget`, the manifest's share_target where its method is POST): the form's title,
    * text and URL, under the names its params give, and its files, kept in a cache of their own ("everyui-shared", which a
    * new version keeps), and the browser sent to the target's action with `everyui-share=<token>` (303 See Other), where
    * `everyui.share.ShareTarget.received` reads them and lets them go; a share no page read in an hour goes with the
    * next.
    *
    * And a push module (`push`, what `WebPushModule.json` says of it, 0.1.98): its scripts and its Scala.js imported
    * as the worker starts (a module that fails to load is said once and left out), its WebAssembly started at the
    * first ask (`self.everyuiPushModule.wasm()`), its handlers those it puts on `self.everyuiPush`. A data push that
    * comes with no window of the app in sight is handed to its `onPush(keys, context)` (less `dataOnly`, `close` and
    * `noticeStandIn`), whose answer, a push's keys, is shown as a push is (its tag, path and group the push's where it
    * names none); `null` hands it to an open window as before, or shows its stand-in where none is open; `{standIn:
    * true}`, a throw, a rejection or no answer within its time show the stand-in, the push's own keys as a
    * notification titled with its title (else the module's `title`) and its body (else, where it had neither, the
    * module's `body`), an open window handed the push too where it failed. A reply typed into a notification goes to
    * its `onReply({id, text, message}, context)` and a background button to its `onAction`, where it has them, an open
    * window told (`{everyui: "handled", ...}`) and nothing more sent; a notice either answers is shown in the
    * notification's place. A page's `{everyui: "show", keys}` (`Push.show`) is shown as a push is, whatever is in
    * sight. With no push module, all of it is as before.
    *
    * A push that names who it is for ("onlyFor", `everyui.push.Push.onlyFor`, 0.1.107) is compared with the mark the
    * page keeps in IndexedDB (a worker cannot read localStorage) before anything else is done with it, and again before a
    * window is handed it or it is shown; one shown as the mark changed (a browser fetches its picture first) is closed.
    * One for someone else is dropped, and a browser that ends the subscription of a site that shows nothing for a push
    * (Firefox, Safari) is shown a quiet notice of `name`, the app's, and nothing more; Chrome, which does not, none. */
  def worker(version: String, shareTarget: Option[fabric.Json] = None, push: Option[fabric.Json] = None,
             name: String = "", files: Option[Seq[String]] = None, offline: Seq[String] = Nil): String = {
    val built = files.fold("null")(names)
    val needed = names(offline.map(_.stripPrefix("./").stripPrefix("/")))
    val share = shareTarget.map(WebAppManifest.compact).getOrElse("null")
    val app = WebAppManifest.compact(fabric.str(name))
    val module = push.map(WebAppManifest.compact).getOrElse("null")
    // the glue's global, by its bare name where it is one (a top-level let is no property of self)
    val global = push.collect { case o: fabric.Obj => o.value.get("global") }.flatten
      .collect { case s: fabric.Str => s.value }.filter(_.matches("[A-Za-z_$][A-Za-z0-9_$]*"))
    val glued = global.map(g => s"typeof $g === 'function' ? $g : self[PUSH.global]").getOrElse("self[PUSH.global]")
    s"""const CACHE = 'everyui-$version';
       |self.addEventListener('install', e => e.waitUntil(
       |  caches.open(CACHE).then(c => c.add('./')).catch(() => {}).then(() => self.skipWaiting())));
       |self.addEventListener('activate', e => e.waitUntil(
       |  caches.keys().then(keys => Promise.all(keys.filter(k => k !== CACHE && k !== DATED && k !== SHARED).map(k => caches.delete(k))))
       |    .then(() => answers.sweep(CACHE)).catch(() => {}).then(() => self.clients.claim())));
       |// what is the app's own, given back however old: the files of its build (a path ending in / is all under it; null
       |// where the build named none) and what it says it needs offline
       |const BUILT = $built;
       |const OFFLINE = $needed;
       |// the answers with a max-age that are not, each with when it came and when it is stale in its KEPT header
       |const DATED = CACHE + '-dated';
       |// what is kept and given back, by each answer's Cache-Control (its names its own: a push module's scripts share the
       |// worker's)
       |const answers = (() => {
       |  const APP_TYPES = /javascript|ecmascript|css|font|wasm/i;
       |  const KEPT = 'everyui-kept';
       |  const TIDIED = self.location.origin + '/.everyui-tidied';
       |  const HOUR = 3600000;
       |  const listed = url => {
       |    const base = new URL('./', self.location.href).pathname;
       |    let at = new URL(url).pathname;
       |    if (!at.startsWith(base)) return false;
       |    try { at = decodeURIComponent(at.slice(base.length)); } catch (x) { return false; }
       |    if (at === '' || at.endsWith('/')) at += 'index.html';
       |    return at === 'index.html' || (BUILT || []).concat(OFFLINE).some(p => p.endsWith('/') ? at.startsWith(p) : at === p);
       |  };
       |  const said = response => (response.headers.get('Cache-Control') || '').split(',').map(s => s.trim().toLowerCase());
       |  const noStore = response => said(response).includes('no-store');
       |  const millis = text => Math.max(0, parseInt(text, 10) || 0) * 1000;
       |  // the ms an answer is fresh for (none where its max-age is no number), null where it is the app's own or says none
       |  const lasts = (url, response) => {
       |    if (!BUILT || listed(url) || APP_TYPES.test((response.headers.get('Content-Type') || '').split(';')[0])) return null;
       |    const age = said(response).map(s => s.split('=')).find(s => s[0].trim() === 'max-age');
       |    return age ? millis((age[1] || '').replace(/"/g, '').trim()) : null;
       |  };
       |  // whether a kept answer may be given back; one with no stamp (an older worker's, or a redirected one) by its Date
       |  const fresh = (url, response) => {
       |    if (listed(url)) return true;
       |    const now = Date.now();
       |    const kept = response.headers.get(KEPT);
       |    if (kept) { const [came, until] = kept.split(' ').map(Number); return came <= now && now < until; }
       |    if (noStore(response)) return false;
       |    const most = lasts(url, response);
       |    if (most === null) return true;
       |    const came = Date.parse(response.headers.get('Date'));
       |    return came <= now && now < came + most - millis(response.headers.get('Age'));
       |  };
       |  const letGo = async (name, request) => {
       |    if (await caches.has(name)) await (await caches.open(name)).delete(request);
       |  };
       |  const sweep = async name => {
       |    const cache = await caches.open(name);
       |    for (const key of await cache.keys()) {
       |      const kept = await cache.match(key);
       |      if (kept && !fresh(key.url, kept)) await cache.delete(key);
       |    }
       |  };
       |  // the stale let go, about once an hour however often the worker starts
       |  let tidied = 0;
       |  const tidy = async () => {
       |    const now = Date.now();
       |    if (tidied <= now && now < tidied + HOUR) return;
       |    tidied = now;
       |    if (!await caches.has(DATED)) return;
       |    const cache = await caches.open(DATED);
       |    const last = await cache.match(TIDIED);
       |    if (last && fresh(TIDIED, last)) return;
       |    await cache.put(TIDIED, new Response('', { headers: { [KEPT]: now + ' ' + (now + HOUR) } }));
       |    await sweep(DATED);
       |  };
       |  // an answer kept, or not, as it says, in place of what was kept of the same request (copied before any await, as
       |  // the page reads it next)
       |  const keep = async (request, response) => {
       |    const own = listed(request.url);
       |    const never = noStore(response);
       |    const most = never ? 0 : lasts(request.url, response);
       |    if (most === null) {
       |      const copy = response.clone();
       |      await (await caches.open(CACHE)).put(request, copy);
       |      return own ? undefined : letGo(DATED, request);
       |    }
       |    if (own) return undefined;
       |    const now = Date.now();
       |    const came = Date.parse(response.headers.get('Date'));
       |    const until = now + most - Math.max(millis(response.headers.get('Age')), now - came || 0);
       |    if (until > now) {
       |      const copy = response.clone();
       |      let kept = copy;
       |      if (!response.redirected) {
       |        const headers = new Headers(response.headers);
       |        headers.set(KEPT, now + ' ' + until);
       |        kept = new Response(await copy.blob(), { status: 200, statusText: response.statusText, headers });
       |      }
       |      await (await caches.open(DATED)).put(request, kept);
       |    } else await letGo(DATED, request);
       |    await letGo(CACHE, request);
       |    return tidy();
       |  };
       |  // what was kept for a request, the stale let go
       |  const given = async request => {
       |    for (const name of [DATED, CACHE]) {
       |      const hit = await caches.match(request, { cacheName: name });
       |      if (hit && fresh(request.url, hit)) return hit;
       |      if (hit) await letGo(name, request);
       |    }
       |    return caches.match(request);
       |  };
       |  return { keep, given, sweep, tidy };
       |})();
       |// a share target's POST (WebShareTarget): what was shared, its words and its files, kept in a cache of its own,
       |// and the target's action opened with everyui-share naming them, for the page to read and let go
       |// (everyui.share.ShareTarget); one no page read in an hour is let go with the next
       |const SHARE = $share;
       |const SHARED = 'everyui-shared';
       |const SHARED_AT = self.location.origin + '/.everyui-share/';
       |const SHARE_AT = SHARE && String(SHARE.method || 'GET').toUpperCase() === 'POST'
       |  ? new URL(SHARE.action || '.', self.location.href) : null;
       |const sharing = request => {
       |  if (!SHARE_AT || request.method !== 'POST') return false;
       |  const at = new URL(request.url);
       |  return at.origin === SHARE_AT.origin && at.pathname === SHARE_AT.pathname;
       |};
       |const share = e => {
       |  const p = SHARE.params || {};
       |  const token = Date.now() + '-' + Math.random().toString(36).slice(2);
       |  const opened = new URL(SHARE_AT.href);
       |  const word = (form, name) => {
       |    const v = name ? form.get(String(name)) : null;
       |    return typeof v === 'string' && v ? v : null;
       |  };
       |  e.respondWith(e.request.formData().then(form => caches.open(SHARED).then(cache => {
       |    const files = [];
       |    [].concat(p.files || []).filter(f => f && f.name).forEach(f =>
       |      form.getAll(String(f.name)).forEach(v => { if (typeof v !== 'string') files.push(v); }));
       |    const kept = { title: word(form, p.title), text: word(form, p.text), url: word(form, p.url),
       |      files: files.map(f => ({ name: f.name, type: f.type, size: f.size })) };
       |    const old = Date.now() - 3600000;
       |    return cache.keys().then(keys => Promise.all(keys
       |      .filter(k => Number(k.url.slice(SHARED_AT.length).split('-')[0]) < old).map(k => cache.delete(k))))
       |      .then(() => Promise.all(files.map((f, i) => cache.put(SHARED_AT + token + '/' + i,
       |        new Response(f, { headers: { 'Content-Type': f.type || 'application/octet-stream' } })))))
       |      .then(() => cache.put(SHARED_AT + token,
       |        new Response(JSON.stringify(kept), { headers: { 'Content-Type': 'application/json' } })))
       |      .then(() => opened.searchParams.set('everyui-share', token));
       |  })).catch(() => {}).then(() => Response.redirect(opened.href, 303)));
       |};
       |const unreachable = navigate => navigate
       |  ? new Response('<!doctype html><meta charset="utf-8"><meta http-equiv="refresh" content="3">' +
       |      '<title>Not reachable</title><p style="font:16px system-ui;margin:2em">The server is not reachable. ' +
       |      'Trying again…</p>', { status: 503, headers: { 'Content-Type': 'text/html; charset=utf-8' } })
       |  : new Response('', { status: 503, statusText: 'Service Unavailable' });
       |self.addEventListener('fetch', e => {
       |  const request = e.request;
       |  if (sharing(request)) return share(e);
       |  if (request.method !== 'GET' || new URL(request.url).origin !== self.location.origin) return;
       |  // a video or a sound, or any request for part of a file: the browser's own, streamed and never kept
       |  if (request.headers.has('range') || request.destination === 'video' || request.destination === 'audio') return;
       |  const navigate = request.mode === 'navigate';
       |  if (navigate) e.waitUntil(answers.tidy().catch(() => {}));
       |  e.respondWith(fetch(request).then(response => {
       |    if (response.status === 200) answers.keep(request, response).catch(() => {});
       |    return response;
       |  }).catch(() => answers.given(request).catch(() => undefined)
       |    .then(hit => hit || (navigate ? caches.match('./') : undefined))
       |    .then(hit => hit || unreachable(navigate))));
       |});
       |const windows = () => self.clients.matchAll({ type: 'window', includeUncontrolled: true });
       |const tell = (client, data) => client.postMessage(data);
       |const KEYS = ['title', 'body', 'path', 'tag', 'renotify', 'close', 'actions', 'group', 'groupSummary', 'lines',
       |  'silent', 'channel', 'channelName', 'channelGroup', 'channelGroupName', 'channelImportance', 'format',
       |  'noticeIcon', 'noticeColor', 'noticePicture', 'noticeConversation', 'noticeConversationTitle',
       |  'noticeConversationPicture', 'noticeSenderName', 'noticeSenderPicture', 'noticeIsGroup', 'dataOnly'];
       |KEYS.push('noticeImage', 'noticeImageType', 'visibility', 'publicTitle', 'publicBody');
       |KEYS.push('noticeStandIn');
       |KEYS.push('onlyFor');
       |KEYS.push('onlyIfShowing', 'noticeSet', 'noticeSetMost', 'noticeTimeoutAfter');
       |const yes = v => v === true || v === 'true';
       |${WebPushText.function}
       |// who a push is for (PushMessage.onlyFor), '' where it names no one, and whether that is who is signed in here
       |// (PushMessage.isFor), by the mark the page keeps in IndexedDB (PushMark), '' where it keeps none or it cannot be read
       |const named = m => !m || m.onlyFor === undefined || m.onlyFor === null ? ''
       |  : typeof m.onlyFor === 'string' ? m.onlyFor : JSON.stringify(m.onlyFor);
       |const isFor = (mark, kept) => mark === '' || mark === kept;
       |const keptMark = () => new Promise(done => {
       |  try {
       |    const asked = self.indexedDB.open('everyui-push', 1);
       |    asked.onupgradeneeded = () => asked.result.createObjectStore('kept');
       |    asked.onerror = () => done('');
       |    asked.onsuccess = () => {
       |      const db = asked.result;
       |      const end = mark => { db.close(); done(typeof mark === 'string' ? mark : ''); };
       |      try {
       |        const got = db.transaction('kept').objectStore('kept').get('onlyFor');
       |        got.onsuccess = () => end(got.result);
       |        got.onerror = () => end('');
       |      } catch (x) { end(''); }
       |    };
       |  } catch (x) { done(''); }
       |});
       |// a button pressed with no window of the app open (KeptPress): what was pressed kept for the page about to open under a
       |// random name, which alone goes in its address `at` as `name`, as an address can be written by anyone; those no page
       |// came for in an hour let go. Where it cannot be kept, the window opened is told instead
       |const openPressed = (at, name, press) => {
       |  const token = Array.from(self.crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, '0')).join('');
       |  return new Promise((done, failed) => {
       |    const asked = self.indexedDB.open('everyui-push', 1);
       |    asked.onupgradeneeded = () => asked.result.createObjectStore('kept');
       |    asked.onerror = () => failed(asked.error);
       |    asked.onsuccess = () => {
       |      const db = asked.result;
       |      try {
       |        const change = db.transaction('kept', 'readwrite');
       |        const kept = change.objectStore('kept');
       |        const now = Date.now();
       |        kept.openCursor().onsuccess = e => {
       |          const c = e.target.result;
       |          if (!c) return;
       |          if (c.value && c.value.pressedAt && Math.abs(now - c.value.pressedAt) > 3600000) c.delete();
       |          c.continue();
       |        };
       |        kept.put(Object.assign({ pressedAt: now }, press), name + ':' + token);
       |        change.oncomplete = () => { db.close(); done(); };
       |        change.onabort = () => { db.close(); failed(change.error); };
       |      } catch (x) { db.close(); failed(x); }
       |    };
       |  }).then(() => {
       |    at.searchParams.set(name, token);
       |    return self.clients.openWindow(at.href);
       |  }, x => {
       |    console.warn('[everyui] a press not kept, its window told: ' + String((x && x.message) || x));
       |    return self.clients.openWindow(at.href).then(c => { if (c) tell(c, press); });
       |  });
       |};
       |// `then` where the push `m` is for who is signed in here now, else `otherwise`; at once where it names no one
       |const offer = (m, then, otherwise) => named(m) === '' ? then() : keptMark().then(kept => {
       |  if (isFor(named(m), kept)) return then();
       |  console.info('[everyui] a push for someone not signed in here dropped');
       |  return otherwise ? otherwise() : undefined;
       |});
       |// a push dropped, with no window in sight: Chrome lets one that shows nothing pass, and at worst says itself that
       |// the site was updated; Firefox and Safari count it and end the subscription, the next person's too, so there a quiet
       |// notice of the app's name alone, one however many are dropped, which a tap opens the app from
       |const APP = $app;
       |const unshown = () => /Chrom(e|ium)[/]/.test((self.navigator && self.navigator.userAgent) || '') ? undefined
       |  : windows().then(list => list.some(c => c.focused || c.visibilityState === 'visible') ? undefined
       |    : self.registration.showNotification(APP || self.location.host,
       |      { tag: 'everyui-only-for', silent: true, data: { everyui: 'notice', key: '' } }));
       |// a push's keys as the worker reads them: its buttons (an array or JSON text of one), its summary's lines, and the
       |// rest of what it says as its data; what a window is handed and a notification keeps
       |const read = m => {
       |  let actions = m.actions;
       |  if (typeof actions === 'string') { try { actions = JSON.parse(actions); } catch (x) { actions = []; } }
       |  actions = (Array.isArray(actions) ? actions : []).filter(a => a && a.id).map(a => ({ id: String(a.id),
       |    label: String(a.label || a.id), background: yes(a.background),
       |    path: a.path ? String(a.path) : null, input: yes(a.input), hint: a.hint ? String(a.hint) : '',
       |    requiresUnlock: yes(a.requiresUnlock), copy: a.copy ? String(a.copy) : null,
       |    copyDismisses: yes(a.copyDismisses) }));
       |  let lines = m.lines;
       |  if (typeof lines === 'string') { try { lines = JSON.parse(lines); } catch (x) { lines = []; } }
       |  lines = (Array.isArray(lines) ? lines : []).map(String);
       |  const data = {};
       |  Object.keys(m).filter(k => !KEYS.includes(k))
       |    .forEach(k => { data[k] = typeof m[k] === 'string' ? m[k] : JSON.stringify(m[k]); });
       |  const who = named(m) === '' ? {} : { onlyFor: named(m) };
       |  return { title: String(m.title || ''), body: String(m.body || ''), path: m.path ? String(m.path) : null,
       |    tag: m.tag ? String(m.tag) : null, renotify: yes(m.renotify), actions, data, group: m.group ? String(m.group) : null,
       |    summary: yes(m.groupSummary), lines, silent: yes(m.silent),
       |    format: String(m.format || '').trim().toLowerCase() === 'markdown' ? 'markdown' : 'plain',
       |    noticeIcon: m.noticeIcon ? String(m.noticeIcon) : null, noticeColor: m.noticeColor ? String(m.noticeColor) : null,
       |    noticePicture: m.noticePicture ? String(m.noticePicture) : null,
       |    noticeConversation: m.noticeConversation ? String(m.noticeConversation) : null,
       |    noticeConversationTitle: m.noticeConversationTitle ? String(m.noticeConversationTitle) : null,
       |    noticeConversationPicture: m.noticeConversationPicture ? String(m.noticeConversationPicture) : null,
       |    noticeSenderName: m.noticeSenderName ? String(m.noticeSenderName) : null,
       |    noticeSenderPicture: m.noticeSenderPicture ? String(m.noticeSenderPicture) : null,
       |    noticeIsGroup: yes(m.noticeIsGroup),
       |    noticeImage: m.noticeImage ? String(m.noticeImage) : null,
       |    noticeImageType: m.noticeImageType ? String(m.noticeImageType) : null,
       |    visibility: m.visibility ? String(m.visibility) : null, publicTitle: m.publicTitle ? String(m.publicTitle) : null,
       |    publicBody: m.publicBody ? String(m.publicBody) : null, ...who };
       |};
       |// a push shown as a notification: one with a tag (or a group: a browser stacks nothing, so a group shows as one) in
       |// place of the one shown with it, sounding again only where it says so; a summary's lines under its body; a
       |// reply's field where the browser has one (Chrome's type "text"; elsewhere it is a plain button)
       |const display = m => {
       |  const message = read(m);
       |  // a Markdown push shown as plain words, a notification showing no styles (the window is handed it as it was sent)
       |  const plain = t => message.format === 'markdown' ? pushText(t) : t;
       |  const body = message.summary ? [message.body].concat(message.lines).map(plain).filter(l => l).join('\\n')
       |    : plain(message.body);
       |  const options = { body, data: message, silent: message.silent };
       |  const tag = message.tag || message.group;
       |  if (tag) { options.tag = tag; options.renotify = message.renotify && !message.silent; }
       |  // its picture as the notification's icon, where the push names none of its own under "icon": a conversation's
       |  // sender's face, or the conversation's, where it names none
       |  const picture = message.noticePicture || message.noticeSenderPicture || message.noticeConversationPicture;
       |  if (picture && !m.icon) options.icon = picture;
       |  // the picture inside the message (noticeImage) shown large where the browser shows one (Chrome, Edge); its
       |  // visibility on a locked screen is none of the page's, so read and left
       |  if (message.noticeImage && /^https?:[/][/][^/]/i.test(message.noticeImage)) options.image = message.noticeImage;
       |  // a copy button left out: a browser writes the clipboard only from a page, as the person acts in it
       |  const actions = message.actions;
       |  const shown = actions.filter(a => !a.copy);
       |  if (shown.length) options.actions = shown.map(a => a.input
       |    ? { action: a.id, title: a.label, type: 'text', placeholder: a.hint || a.label } : { action: a.id, title: a.label });
       |  // a conversation's message titled with its sender and the conversation's title (PushConversation.heading)
       |  const from = message.noticeSenderName || plain(message.title) || message.noticeConversationTitle || '';
       |  const about = message.noticeConversationTitle || '';
       |  const title = !message.noticeConversation ? plain(message.title)
       |    : !about || about === from ? from : from ? from + ' \\u00b7 ' + about : about;
       |  return self.registration.showNotification(title, options);
       |};
       |// `m` shown where it is for who is signed in here, and closed again where that changed while the browser fetched its
       |// picture; one that names no one simply shown
       |const displayed = (m, otherwise) => offer(m, () => named(m) === '' ? display(m) : display(m).then(() =>
       |  offer(m, () => undefined, () => {
       |    const shown = read(m);
       |    return self.registration.getNotifications().then(list => list.filter(n => n.data && n.data.onlyFor === shown.onlyFor &&
       |      n.data.title === shown.title && n.data.body === shown.body && n.data.tag === shown.tag).forEach(n => n.close()));
       |  })), otherwise);
       |// the app's push module (WebPushModule): its scripts and its Scala.js imported as the worker starts, its WebAssembly
       |// started at the first ask, its handlers those it puts on self.everyuiPush; none where the app has none
       |const PUSH = $module;
       |let pushBroken = null;
       |let pushStarted = null;
       |const pushStart = async () => {
       |  const url = new URL(PUSH.wasm, self.location.href).href;
       |  if (PUSH.init === 'bindgen') {
       |    const glued = $glued;
       |    if (typeof glued !== 'function') throw new Error('its scripts define no ' + PUSH.global + ' to start its WebAssembly');
       |    return glued({ module_or_path: url });
       |  }
       |  const response = await fetch(url);
       |  if (!response.ok) throw new Error(url + ' answered ' + response.status);
       |  const type = (response.headers.get('Content-Type') || '').split(';')[0].trim();
       |  const made = type === 'application/wasm' && typeof WebAssembly.instantiateStreaming === 'function'
       |    ? await WebAssembly.instantiateStreaming(response, {}) : await WebAssembly.instantiate(await response.arrayBuffer(), {});
       |  return made.instance.exports;
       |};
       |// the module's WebAssembly, started once (tried again at the next ask where it failed)
       |const pushWasm = () => {
       |  if (!PUSH || !PUSH.wasm) return Promise.reject(new Error('the push module has no WebAssembly'));
       |  if (!pushStarted) pushStarted = pushStart().catch(x => { pushStarted = null; throw x; });
       |  return pushStarted;
       |};
       |if (PUSH) {
       |  self.everyuiPushModule = { name: PUSH.name, wasm: pushWasm, wasmUrl: PUSH.wasm };
       |  try { importScripts.apply(self, PUSH.scripts.concat(PUSH.main ? [PUSH.main] : [])); }
       |  catch (x) {
       |    pushBroken = 'the push module did not load: ' + String((x && x.message) || x);
       |    console.warn('[everyui] ' + pushBroken);
       |  }
       |}
       |const pushSaid = x => String((x && x.message) || x);
       |const pushHook = name => {
       |  const hooks = self.everyuiPush;
       |  return PUSH && hooks && typeof hooks[name] === 'function' ? hooks[name].bind(hooks) : null;
       |};
       |// what the module's `name` answers, { answer }, or { failed: why } where it has none, throws, rejects or does not
       |// answer within its time
       |const pushAsk = (name, arg, context) => new Promise(done => {
       |  const hook = pushHook(name);
       |  if (!hook) return done({ failed: pushBroken || 'the push module has no ' + name });
       |  const timer = setTimeout(() => done({ failed: 'no answer from ' + name + ' in ' + PUSH.wait + ' ms' }), PUSH.wait);
       |  const settle = said => { clearTimeout(timer); done(said); };
       |  try { Promise.resolve(hook(arg, context)).then(answer => settle({ answer }), x => settle({ failed: pushSaid(x) })); }
       |  catch (x) { settle({ failed: pushSaid(x) }); }
       |});
       |const pushContext = ours => ({ wasm: pushWasm, windows: ours.length });
       |// the module's notice with the push's tag, path and group where it names none, for whom the push is
       |const pushCompleted = (from, notice) => {
       |  const shown = Object.assign({}, notice);
       |  ['tag', 'path', 'group'].forEach(k => { if (!shown[k] && from[k]) shown[k] = String(from[k]); });
       |  if (named(from) !== '') shown.onlyFor = named(from);
       |  return shown;
       |};
       |// the push's own keys as a notification: its title, else the module's; its body, else (where it had neither) the
       |// module's
       |const pushStandIn = sent => {
       |  const shown = {};
       |  Object.keys(sent).filter(k => k !== 'dataOnly' && k !== 'close' && k !== 'noticeStandIn')
       |    .forEach(k => { shown[k] = sent[k]; });
       |  const worded = !!(shown.title || shown.body);
       |  shown.title = shown.title || PUSH.title || '';
       |  shown.body = worded ? (shown.body || '') : (PUSH.body || '');
       |  return shown;
       |};
       |// a data push with no window in sight: the module's notice shown; for none, an open window handed it, else the
       |// stand-in; where it failed, the stand-in, and an open window handed it too
       |const pushNotice = (sent, ours, to) => {
       |  const keys = Object.assign({}, sent);
       |  delete keys.noticeStandIn;
       |  return pushAsk('onPush', keys, pushContext(ours)).then(said => {
       |    const n = said.answer;
       |    if (!said.failed && n && typeof n === 'object' && n.standIn !== true && (n.title || n.body || n.noticeImage))
       |      return displayed(pushCompleted(sent, n), unshown);
       |    return offer(sent, () => {
       |      if (!said.failed && (n === null || n === undefined) && to) return tell(to, { everyui: 'data', data: sent });
       |      if (said.failed) {
       |        console.warn('[everyui] a data push shown as its stand-in: ' + said.failed);
       |        if (to) tell(to, { everyui: 'data', data: sent });
       |      }
       |      return displayed(pushStandIn(sent), unshown);
       |    }, unshown);
       |  });
       |};
       |const arrived = m => {
       |  // those shown with a tag taken away (read elsewhere), and nothing more where that is all the push is
       |  const closing = m.close ? self.registration.getNotifications({ tag: String(m.close) })
       |    .then(shown => shown.forEach(n => n.close())) : Promise.resolve();
       |  // a data push (neither title nor body but more than a close, or dataOnly), its keys as sent, to a window of the
       |  // app, in sight or not; never shown, so with none open nothing is (and the browser may show its own notice),
       |  // unless the app has a push module, which words it with no window in sight
       |  const sent = {};
       |  Object.keys(m).filter(k => k !== 'dataOnly' && k !== 'close')
       |    .forEach(k => { sent[k] = typeof m[k] === 'string' ? m[k] : JSON.stringify(m[k]); });
       |  if (yes(m.dataOnly) || (!m.title && !m.body && (!m.close || Object.keys(sent).length)))
       |    return closing.then(() => windows()).then(list => offer(m, () => {
       |      const ours = list.filter(c => c.url.startsWith(self.registration.scope));
       |      const seen = ours.find(c => c.focused || c.visibilityState === 'visible');
       |      const to = seen || ours[0];
       |      if (!PUSH || seen) { if (to) tell(to, { everyui: 'data', data: sent }); return undefined; }
       |      return pushNotice(sent, ours, to);
       |    }, unshown));
       |  if (m.close && !m.title && !m.body) return closing;
       |  return closing.then(() => windows()).then(list => offer(m, () => {
       |    const seen = list.find(c => c.focused || c.visibilityState === 'visible');
       |    if (seen) return tell(seen, { everyui: 'push', message: read(m) });
       |    return displayed(m, unshown);
       |  }, unshown));
       |};
       |self.addEventListener('push', e => {
       |  let m = {};
       |  try { m = e.data ? e.data.json() : {}; } catch (x) { m = { body: e.data.text() }; }
       |  // who it is for, before anything of it is read, shown or handed on
       |  e.waitUntil(offer(m, () => arrived(m), unshown));
       |});
       |self.addEventListener('message', e => {
       |  if (e.data && e.data.everyui === 'client' && e.source) tell(e.source, { everyui: 'client', id: e.source.id });
       |  // a push the page shows (Push.show), its keys as sent, shown as a push is
       |  if (e.data && e.data.everyui === 'show' && e.data.keys && typeof e.data.keys === 'object') {
       |    const shown = Promise.resolve(displayed(e.data.keys)).catch(x => console.warn('[everyui] a push the page showed was not: ' + pushSaid(x)));
       |    if (typeof e.waitUntil === 'function') e.waitUntil(shown);
       |  }
       |});
       |// a notice the page showed (Platform.showNotice) clicked: the window that showed it told and focused; or one of its
       |// buttons (data.actions): one that opens the app at a path tells the window that showed it (else the app's window
       |// most recently in front) and focuses it, or opens the app at the path; one that runs the app's action
       |// (BackgroundApp.onNoticeAction) tells a window without bringing it forward, or opens the app with
       |// what was pressed kept for it (openPressed), which the page runs as it registers its BackgroundApp
       |const notice = (e, data) => {
       |  const chosen = e.action && Array.isArray(data.actions) ? data.actions.find(a => a.id === e.action) : null;
       |  return e.waitUntil(
       |  (data.client ? self.clients.get(data.client) : Promise.resolve(undefined)).then(shower => windows().then(list => {
       |    const ours = list.filter(c => c.url.startsWith(self.registration.scope));
       |    if (chosen) {
       |      const act = { everyui: 'notice-act', notice: data.tag || '', path: chosen.path || '', run: !!chosen.run,
       |        name: chosen.name || '', args: chosen.args || {} };
       |      const to = shower || ours[0];
       |      if (to) { tell(to, act); return chosen.run ? undefined : to.focus(); }
       |      let at = new URL(chosen.run ? './' : chosen.path || './', self.registration.scope);
       |      if (at.origin !== self.location.origin) at = new URL('./', self.registration.scope);
       |      return chosen.run ? openPressed(at, 'everyui-notice-press', act) : self.clients.openWindow(at.href);
       |    }
       |    if (shower) { tell(shower, { everyui: 'notice', key: data.key }); return shower.focus(); }
       |    if (!ours.length) return self.clients.openWindow(self.registration.scope);
       |    ours.forEach(c => tell(c, { everyui: 'notice', key: data.key }));
       |    return ours[0].focus();
       |  })));
       |};
       |self.addEventListener('notificationclick', e => {
       |  e.notification.close();
       |  const data = e.notification.data;
       |  if (data && data.everyui === 'notice') return notice(e, data);
       |  const message = e.notification.data || { title: e.notification.title, body: e.notification.body, path: null };
       |  // a button chosen: the open window told (and brought forward unless the button runs in the background), or the
       |  // app opened at its path, the button and the push kept for the page to read as it starts (openPressed)
       |  const chosen = e.action && Array.isArray(message.actions) ? message.actions.find(a => a.id === e.action) : null;
       |  if (chosen) {
       |    const text = chosen.input && typeof e.reply === 'string' ? e.reply : null;
       |    // a reply typed into it, or a button that runs in the background, the push module's where it takes them: run
       |    // here, an open window told it was handled, and the notice it answers shown in the notification's place
       |    const asked = text !== null ? 'onReply' : chosen.background ? 'onAction' : null;
       |    if (asked && pushHook(asked)) return e.waitUntil(windows().then(list => {
       |      const ours = list.filter(c => c.url.startsWith(self.registration.scope));
       |      return pushAsk(asked, { id: chosen.id, text, message }, pushContext(ours)).then(said => {
       |        if (ours.length) tell(ours[0], { everyui: 'handled', id: chosen.id, message, text });
       |        const n = said.answer;
       |        if (said.failed) console.warn('[everyui] ' + asked + ' of ' + chosen.id + ': ' + said.failed);
       |        else if (n && typeof n === 'object' && (n.title || n.body)) return displayed(pushCompleted(message, n));
       |        return undefined;
       |      });
       |    }));
       |    let at = new URL(chosen.path || message.path || './', self.registration.scope);
       |    if (at.origin !== self.location.origin) at = new URL('./', self.registration.scope);
       |    return e.waitUntil(windows().then(list => {
       |      const open = list.find(c => c.url.startsWith(self.registration.scope));
       |      if (open) {
       |        tell(open, { everyui: 'act', id: chosen.id, message, text });
       |        return chosen.background || text !== null ? undefined : open.focus();
       |      }
       |      return openPressed(at, 'everyui-press', { everyui: 'act', id: chosen.id, message, text });
       |    }));
       |  }
       |  let url = new URL(message.path || './', self.registration.scope);
       |  if (url.origin !== self.location.origin) url = new URL('./', self.registration.scope);
       |  e.waitUntil(windows().then(list => {
       |    const open = list.find(c => c.url.startsWith(self.registration.scope));
       |    if (!open) return self.clients.openWindow(url.href);
       |    tell(open, { everyui: 'open', message });
       |    return open.focus();
       |  }));
       |});
       |self.addEventListener('pushsubscriptionchange', e => {
       |  const renewed = e.newSubscription ? Promise.resolve(e.newSubscription) :
       |    self.registration.pushManager.subscribe(e.oldSubscription ? e.oldSubscription.options : { userVisibleOnly: true });
       |  e.waitUntil(renewed.then(s => windows().then(list =>
       |    list.forEach(c => tell(c, { everyui: 'subscription', subscription: JSON.stringify(s.toJSON()) })))));
       |});
       |""".stripMargin
  }
}
