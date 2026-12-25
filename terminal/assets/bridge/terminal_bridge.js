// everyui-terminal: the guest's side of the terminal bridge.
//
// Loaded after xterm.js and its addons on every platform: into the app's own page on the web, and into host.html in a
// web view of its own on Android and the desktop. It talks to the app only through the embed channel
// (window.everyuiEmbed, EveryUI's EmbedGuest), in text: `name<US>id<US>payload`, US being the unit separator (\u001f),
// the payload last and taken whole, so it may hold anything. `id` is the terminal's (its embed's id, the element it
// draws into), so one page (the web's) can serve any number of terminals.
//
// From the app: create (the options as JSON), write, replay (written with no reply to its queries), options (JSON), fit, focus, blur, paste, clear, reset, selectAll,
// clearSelection, scrollToBottom, scrollLines (a count), copy, keep (the app's chords, as JSON), read, linkAt ("col,row"),
// offerPaste ("1": a paste offered to the app first, "" not), ground (a painted ground in force, as JSON, or "": none),
// dispose.
// To the app: ready and resize ("cols,rows"), input and binary (what the terminal sends), title, bell, selection (its
// text), back (the lines the view is scrolled back from the newest), link (an address clicked), copy (the text to put
// on the clipboard), read (the buffer's text), pasteOffer (the words a paste would send, for the app to send or not),
// error, painted (the colour a program painted drawn at the ground's alpha now, "#rrggbb", or "": none).
(function () {
  'use strict';
  if (window.terminalBridge) return;

  var US = '\u001f';
  var channel = window.everyuiEmbed.channel('terminal');
  // where this script was loaded from: the root is the directory above bridge/
  var script = document.currentScript;
  var base = script && script.src ? new URL('../', script.src).href : './';
  var mac = /Mac|iPhone|iPad|iPod/.test(navigator.platform || navigator.userAgent);

  var bridge = {
    terminals: Object.create(null),   // id -> entry
    emit: function (name, id, payload) {
      try { channel.send(name + US + id + US + (payload == null ? '' : String(payload))); }
      catch (e) { console.error('[terminalBridge] emit failed', e); }
    }
  };
  window.terminalBridge = bridge;

  // xterm's stylesheet, once for the page
  (function () {
    var link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href = base + 'xterm.css';
    document.head.appendChild(link);
    var own = document.createElement('link');
    own.rel = 'stylesheet';
    own.href = base + 'bridge/everyui-terminal.css';
    document.head.appendChild(own);
  })();

  channel.onMessage(function (text) {
    var first = text.indexOf(US);
    var second = first < 0 ? -1 : text.indexOf(US, first + 1);
    if (second < 0) { console.error('[terminalBridge] unreadable message'); return; }
    var name = text.substring(0, first);
    var id = text.substring(first + 1, second);
    var payload = text.substring(second + 1);
    var handler = handlers[name];
    if (!handler) { bridge.emit('error', id, 'unknown message "' + name + '"'); return; }
    try { handler(id, payload); }
    catch (e) { bridge.emit('error', id, name + ': ' + String(e && e.message || e)); }
  });

  var handlers = Object.create(null);

  // What is said to a terminal still being made waits for it.
  function withTerminal(id, f) {
    var entry = bridge.terminals[id];
    if (!entry) return;
    if (entry.term) f(entry);
    else entry.waiting.push(f);
  }

  var letter = null;
  try { letter = new RegExp('^\\p{L}', 'u'); } catch (e) { /* an engine that knows no classes of characters */ }
  function isLetter(c) { return letter ? letter.test(c) : c.toLowerCase() !== c.toUpperCase(); }

  // What the person's presses have told of their layout, each key's character by its place, for a page that is the
  // terminal's own; in the app's page the app knows it (everyuiPlainKey).
  var learnt = Object.create(null);
  function learn(e) {
    if (e.altKey || e.ctrlKey || e.metaKey || !e.code || String(e.key).length !== 1) return;
    if (!e.shiftKey || isLetter(e.key)) learnt[e.code] = e.key.toLowerCase();
  }

  // The letter or digit of `e`'s key whatever is held with it, '' for any other key, as the app has it
  // (everyui.keymap.KeyLayout).
  function plainKey(e) {
    var code = String(e.code || '');
    if (window.everyuiPlainKey) return window.everyuiPlainKey(code);
    var digit = /^Digit([0-9])$/.exec(code), place = /^Key([A-Z])$/.exec(code);
    if (digit) return digit[1];
    var us = place ? place[1].toLowerCase() : '', c = learnt[code] || us;
    if (c.length !== 1 || !isLetter(c)) return '';
    return us && c.charCodeAt(0) > 0x24f ? us : c;
  }

  // Whether `e` is one of the chords the app keeps while the keys are the terminal's (`Keymap.embed`, a command made to
  // win inside embeds): those are left to go on to the app, and never reach the shell. On a Mac one on Option and a
  // letter or a digit is kept only where it wins over the character that key types (`Keymap.optionTyping`: `option` on
  // the chord, none where the character always does).
  function kept(entry, e) {
    var key = e.key === ' ' ? 'space' : String(e.key).toLowerCase();
    var option = mac && e.altKey && !e.ctrlKey && !e.metaKey;
    var plain = option || (e.altKey && e.metaKey) ? plainKey(e) : '';
    if (plain && e.metaKey) key = plain;
    for (var i = 0; i < entry.keep.length; i++) {
      var c = entry.keep[i];
      if (!!c.ctrl !== e.ctrlKey || !!c.meta !== e.metaKey || !!c.alt !== e.altKey || !!c.shift !== e.shiftKey) continue;
      if (c.key === key) return true;
      if (option && plain && c.key === plain &&
          (c.option === 'commands' || (c.option === 'letters' && e.key !== 'Dead' && !isLetter(String(e.key))))) return true;
    }
    return false;
  }

  handlers['create'] = function (id, payload) {
    if (bridge.terminals[id]) return;
    var options = JSON.parse(payload || '{}');
    var entry = { term: null, fit: null, waiting: [], keep: options.keep || [], observer: null, disposed: false,
                  fontSize: options.fontSize, scale: uiScale(), fitFrame: 0, backFrame: 0, back: 0, resume: false, id: id, quiet: 0, live: false,
                  theme: options.theme || {}, box: null, ground: null, painted: null, paintedSaid: '', groundClass: '', groundFrame: 0, groundNow: false, groundFade: 0,
                  groundStyle: null };
    bridge.terminals[id] = entry;
    var container = window.everyuiEmbed.container(id);
    if (!container) throw new Error('no element "' + id + '"');
    container.classList.add('everyui-terminal');

    function open() {
      if (entry.disposed) return;
      var term = new window.Terminal({
        fontFamily: options.fontFamily,
        fontSize: options.fontSize * entry.scale,
        lineHeight: options.lineHeight || 1.0,
        scrollback: options.scrollback,
        cursorBlink: !!options.cursorBlink,
        cursorStyle: options.cursorStyle || 'block',
        macOptionIsMeta: !!options.optionIsMeta,
        screenReaderMode: !!options.screenReader,
        allowProposedApi: false,
        // a translucent ground kept translucent: read only by a GPU renderer, not the DOM renderer this bundle draws
        // with, so it costs nothing, opaque or not, and never needs the terminal made again
        allowTransparency: true,
        theme: options.theme || {}
      });
      var fit = new window.FitAddon.FitAddon();
      term.loadAddon(fit);
      if (options.links && window.WebLinksAddon)
        term.loadAddon(new window.WebLinksAddon.WebLinksAddon(function (event, uri) {
          event.preventDefault();
          // the address read again from the buffer at the cell clicked, as it is now: never what was drawn there, nor
          // what the addon found as the pointer came over it
          var cell = cellAt(term, event);
          var now = cell ? linkAt(term, cell[0], cell[1]) : null;
          if (now) bridge.emit('link', id, now);
        }));
      term.onData(function (data) { if (!answering(entry)) bridge.emit('input', id, data); });
      term.onBinary(function (data) { if (!answering(entry)) bridge.emit('binary', id, data); });
      term.onResize(function (size) { bridge.emit('resize', id, size.cols + ',' + size.rows); });
      term.onTitleChange(function (title) { bridge.emit('title', id, title); });
      term.onBell(function () { bridge.emit('bell', id, ''); });
      term.onSelectionChange(function () { bridge.emit('selection', id, term.getSelection()); });
      term.attachCustomKeyEventHandler(function (e) {
        if (e.type !== 'keydown') return !kept(entry, e);
        learn(e);
        if (kept(entry, e)) return false;
        var letter = String(e.key).toLowerCase();
        // copying: Ctrl+Shift+C (Cmd+C on a Mac), since Ctrl+C is the shell's; the text goes through the app, which
        // reaches the system's clipboard on every platform
        var copy = mac ? (e.metaKey && !e.ctrlKey && !e.altKey && letter === 'c')
                       : (e.ctrlKey && e.shiftKey && !e.altKey && !e.metaKey && letter === 'c');
        if (copy) {
          if (term.hasSelection()) bridge.emit('copy', id, term.getSelection());
          e.preventDefault();
          return false;
        }
        // pasting: Ctrl+Shift+V (Cmd+V on a Mac) is left to the engine, whose paste the terminal hears
        var paste = mac ? (e.metaKey && !e.ctrlKey && !e.altKey && letter === 'v')
                        : (e.ctrlKey && e.shiftKey && !e.altKey && !e.metaKey && letter === 'v');
        return !paste;
      });
      // drawn at the window's pixels inside the app's scale (everyui-terminal.css), where a pointer is read
      var box = document.createElement('div');
      box.className = 'everyui-terminal-unscaled';
      container.appendChild(box);
      term.open(box);
      installTouchScroll(entry, term);
      // a paste offered to the app first, where it asked (offerPaste): the words the engine would send, sent back by it
      // (paste) as it decides, never by the engine itself
      if (term.textarea)
        term.textarea.addEventListener('paste', function (e) {
          if (!entry.offerPaste || !e.clipboardData) return;
          e.preventDefault();
          e.stopImmediatePropagation();
          bridge.emit('pasteOffer', id, e.clipboardData.getData('text/plain'));
        }, true);
      // how far the view is scrolled back from the newest line, said once a frame where it changed: nothing while it
      // follows the output at the bottom, however much comes
      term.onScroll(function () {
        if (entry.backFrame) return;
        entry.backFrame = window.requestAnimationFrame(function () {
          entry.backFrame = 0;
          if (entry.disposed) return;
          var buffer = term.buffer.active, back = buffer.baseY - buffer.viewportY;
          if (back !== entry.back) { entry.back = back; bridge.emit('back', id, back); }
        });
      });
      // the textarea xterm types through is never a sign-in: the markers that keep the browser's autofill and the
      // password managers out of it, as an EveryUI field held `Autofill.Off` has
      if (term.textarea) {
        term.textarea.setAttribute('autocomplete', 'off');
        ['data-1p-ignore', 'data-lpignore', 'data-bwignore'].forEach(function (a) { term.textarea.setAttribute(a, 'true'); });
        term.textarea.setAttribute('data-form-type', 'other');
      }
      entry.term = term;
      entry.box = box;
      followGround(entry, term);
      entry.fit = fit;
      fitNow(entry);
      if (window.ResizeObserver) {
        entry.observer = new ResizeObserver(function () { scheduleFit(entry); });
        entry.observer.observe(box);
      }
      bridge.emit('ready', id, term.cols + ',' + term.rows);
      var waiting = entry.waiting;
      entry.waiting = [];
      for (var i = 0; i < waiting.length; i++) waiting[i](entry);
    }

    // the face measured before the grid is laid out: a web font not yet loaded would give the wrong cells
    if (document.fonts && document.fonts.load)
      document.fonts.load(options.fontSize + 'px ' + options.fontFamily).then(open, open);
    else open();
  };

  // xterm's touch viewport scrolls its local buffer. With mouse reporting enabled (tmux), history belongs to
  // the remote program instead. Translate a vertical finger drag to the same wheel reports as a touchpad.
  // Taps, long presses, multiple fingers and ordinary shell scrollback keep their existing handling.
  function installTouchScroll(entry, term) {
    var gesture = null;
    var element = term.element;
    function start(e) {
      gesture = e.touches.length === 1 && term.modes.mouseTrackingMode !== 'none' ? {
        id: e.touches[0].identifier, x: e.touches[0].clientX, y: e.touches[0].clientY,
        lastY: e.touches[0].clientY, pending: 0, dragging: false, time: Date.now()
      } : null;
    }
    function move(e) {
      if (!gesture) return;
      if (e.touches.length !== 1 || term.modes.mouseTrackingMode === 'none' || term.hasSelection()) {
        gesture = null;
        return;
      }
      var touch = e.touches[0];
      if (touch.identifier !== gesture.id) { gesture = null; return; }
      if (!gesture.dragging) {
        var dx = Math.abs(touch.clientX - gesture.x), dy = Math.abs(touch.clientY - gesture.y);
        if (Date.now() - gesture.time > 500 || (dx > 8 && dx > dy)) { gesture = null; return; }
        if (dy < 8) return;
        gesture.dragging = true;
      }
      e.preventDefault();
      e.stopPropagation();
      var screen = element.querySelector('.xterm-screen');
      var height = screen && screen.getBoundingClientRect().height / term.rows;
      if (!(height > 0)) return;
      gesture.pending += gesture.lastY - touch.clientY;
      gesture.lastY = touch.clientY;
      var lines = Math.trunc(gesture.pending / height);
      if (!lines) return;
      gesture.pending -= lines * height;
      // Dispatch on xterm itself so its protocol/coordinates and mouse encoding remain authoritative,
      // without also scrolling the inner viewport or synthesizing keyboard input into the shell.
      element.dispatchEvent(new WheelEvent('wheel', { bubbles: true, cancelable: true,
        clientX: touch.clientX, clientY: touch.clientY, deltaY: lines, deltaMode: 1 }));
    }
    function end() { gesture = null; }
    element.addEventListener('touchstart', start, { capture: true, passive: true });
    element.addEventListener('touchmove', move, { capture: true, passive: false });
    element.addEventListener('touchend', end, true);
    element.addEventListener('touchcancel', end, true);
    entry.disposeTouchScroll = function () {
      element.removeEventListener('touchstart', start, true);
      element.removeEventListener('touchmove', move, true);
      element.removeEventListener('touchend', end, true);
      element.removeEventListener('touchcancel', end, true);
    };
  }

  // The cell under a pointer's event, in the buffer's columns and lines (the scrollback's lines first), or null.
  function cellAt(term, event) {
    var screen = term.element && term.element.querySelector('.xterm-screen');
    if (!screen || !(event.clientX >= 0)) return null;
    var r = screen.getBoundingClientRect();
    if (!(r.width > 0) || !(r.height > 0)) return null;
    var col = Math.floor((event.clientX - r.left) / (r.width / term.cols));
    var row = Math.floor((event.clientY - r.top) / (r.height / term.rows));
    if (col < 0 || row < 0 || col >= term.cols || row >= term.rows) return null;
    return [col, row + term.buffer.active.viewportY];
  }

  // The web address in the buffer that holds cell `col`, `row` (a buffer line, the scrollback's first), as the
  // web-links addon finds one, over a line wrapped onto the next: its text as the buffer holds it now, or null.
  var addressPattern = /(https?|HTTPS?):[/]{2}[^\s"'!*(){}|\\\^<>`]*[^\s"':,.!?{}|\\\^~\[\]`()<>]/g;
  function linkAt(term, col, row) {
    var buffer = term.buffer.active, first = row, last = row, line;
    while (first > 0 && (line = buffer.getLine(first)) && line.isWrapped) first--;
    while ((line = buffer.getLine(last + 1)) && line.isWrapped) last++;
    // each cell's place in the text, a wide character's second cell its first's
    var text = '', places = [], cell = buffer.getNullCell();
    for (var y = first; y <= last; y++) {
      line = buffer.getLine(y);
      if (!line) break;
      for (var x = 0; x < line.length; x++) {
        line.getCell(x, cell);
        if (!cell.getWidth()) continue;
        var chars = cell.getChars() || ' ';
        places.push({ x: x, y: y, at: text.length, length: chars.length });
        text += chars;
      }
    }
    var at = -1;
    for (var i = 0; i < places.length; i++)
      if (places[i].y === row && places[i].x <= col) at = places[i].at;
    if (at < 0) return null;
    addressPattern.lastIndex = 0;
    var m;
    while ((m = addressPattern.exec(text))) {
      if (at >= m.index && at < m.index + m[0].length) return m[0];
      if (m.index > at) break;
    }
    return null;
  }

  // The size the app is drawn at (everyui.theme.UiScale), 1 in a page of its own.
  function uiScale() {
    var factor = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--everyui-ui-scale'));
    return factor > 0 ? factor : 1;
  }

  // The text sized by the size the app is drawn at, as the box it is in is drawn back at the window's pixels.
  function fitNow(entry) {
    if (entry.disposed || !entry.term || !entry.fit) return;
    var scale = uiScale();
    if (scale !== entry.scale) {
      entry.scale = scale;
      entry.term.options.fontSize = entry.fontSize * scale;
    }
    var el = entry.term.element && entry.term.element.parentElement;
    if (el && (el.clientWidth === 0 || el.clientHeight === 0)) return;
    // a selection kept where only the rows change (xterm lets it go as they do): on Android the soft keyboard comes and
    // goes as the focus leaves the terminal for its menu and comes back, which took a Select all from its menu away
    var term = entry.term, kept = term.hasSelection() ? term.getSelectionPosition() : null, cols = term.cols;
    try { entry.fit.fit(); } catch (e) { console.error('[terminalBridge] fit failed', e); }
    if (kept && !term.hasSelection() && term.cols === cols) {
      var length = (kept.end.y - kept.start.y) * cols + kept.end.x - kept.start.x;
      if (length > 0) term.select(kept.start.x, kept.start.y, length);
    }
  }

  // Whether what the terminal sends now is its reply to a query in a history being replayed (Terminal.replay), which
  // goes nowhere: sent while one is being parsed (entry.quiet), outside any event of the page's (a key, a paste, the
  // pointer: the person's, which xterm sends as it handles the event, where a reply is made as xterm parses, on a turn
  // of its own), and not what the app sends through the terminal (entry.live: a paste, an arrow).
  function answering(entry) {
    return entry.quiet > 0 && !entry.live && !window.event;
  }

  // `f` run as the app's own input, sent even while a history is being replayed
  function live(entry, f) {
    entry.live = true;
    try { f(); } finally { entry.live = false; }
  }

  // Width and height can change on separate layout turns. Measure once at the next paint rather than
  // sending both intermediate grids to a remote full-screen program, which clears and repaints on each resize.
  function scheduleFit(entry) {
    if (entry.disposed || entry.fitFrame) return;
    entry.fitFrame = window.requestAnimationFrame(function () {
      entry.fitFrame = 0;
      fitNow(entry);
      if (entry.resume) {
        entry.resume = false;
        var el = entry.term && entry.term.element;
        if (el && el.getBoundingClientRect().width > 0 && el.getBoundingClientRect().height > 0) {
          entry.term.refresh(0, entry.term.rows - 1);
          // Even an unchanged grid must be reasserted after sleep/reconnect: the remote PTY may have
          // been resized by another view while this browser was suspended.
          bridge.emit('resume', entry.id, entry.term.cols + ',' + entry.term.rows);
        }
      }
    });
  }

  function resumed() {
    if (document.hidden) return;
    for (var id in bridge.terminals) {
      var entry = bridge.terminals[id];
      if (entry.term && entry.term.element.getBoundingClientRect().width > 0) {
        entry.resume = true;
        scheduleFit(entry);
      }
    }
  }
  document.addEventListener('visibilitychange', resumed);
  window.addEventListener('focus', resumed);
  window.addEventListener('pageshow', resumed);
  // OS sleep can preserve both focus and visibility. A delayed heartbeat catches that path too.
  var lastHeartbeat = Date.now();
  window.setInterval(function () {
    var now = Date.now();
    if (now - lastHeartbeat > 30000) resumed();
    lastHeartbeat = now;
  }, 10000);

  // A change of the size the app is drawn at, which Platform.setUiScale sets on the page's root: the box need not change
  // size with it (a terminal filling a screen that grows as the app is drawn smaller), so the observer may not hear it.
  if (window.MutationObserver) {
    new MutationObserver(function () {
      for (var id in bridge.terminals) scheduleFit(bridge.terminals[id]);
    }).observe(document.documentElement, { attributes: true, attributeFilter: ['style'] });
  }

  // Where the terminal is laid out by the page itself (a web view of its own), the window's size is its.
  if (window.everyuiEmbed.hosted) {
    window.addEventListener('resize', function () {
      for (var id in bridge.terminals) scheduleFit(bridge.terminals[id]);
    });
  }

  // A program's painted ground (Terminal.paintedGround). While it is in force (entry.ground, from the app: the ground,
  // its alpha and the rule) the embed's own ground is clear and the terminal's box paints it instead: the theme's
  // ground or, while one painted background is behind most of the screen's cells (entry.painted: an RGB colour as a
  // number, or a palette index as -1 - index), that colour at the ground's alpha, with the cells painted it drawn clear
  // over it. So that colour is laid over what is behind once, never over the ground as well, and the few cells left at
  // the default background (and the room round the grid) are drawn in it too. Cells are counted by the background they
  // are drawn on, over the screen as the view shows it; reverse video counts for none. The cursor, the selection and
  // reverse video on the default colours stay solid; a reverse-video cell drawn on that very colour from two colours of
  // its own is drawn as any cell of it, the renderer drawing the two alike.
  //
  // The rule: a colour over `over` of the cells is drawn so at once (from none, or in place of another); the one drawn
  // stays while it covers `under` or more, and goes once it has been under for `settle` ms on end, or at once as the
  // screen itself changes (the alternate screen entered or left, a reset, a clear). Judged once a frame where anything
  // was written, scrolled or resized, after xterm's own drawing of that frame, so the cells and the colour under them
  // change in the same picture.
  var groundCount = 0;
  function followGround(entry, term) {
    term.onWriteParsed(function () { judgeSoon(entry, false); });
    term.onScroll(function () { judgeSoon(entry, false); });
    term.onResize(function () { judgeSoon(entry, false); });
    term.buffer.onBufferChange(function () { judgeSoon(entry, true); });
  }

  function judgeSoon(entry, now) {
    if (!entry.ground || entry.disposed || !entry.term) return;
    if (now) entry.groundNow = true;
    if (entry.groundFrame) return;
    entry.groundFrame = window.requestAnimationFrame(function () {
      entry.groundFrame = 0;
      var at = entry.groundNow;
      entry.groundNow = false;
      judge(entry, at);
    });
  }

  function judge(entry, now) {
    var g = entry.ground;
    if (!g || entry.disposed || !entry.term) return;
    var seen = cellsSeen(entry.term), current = entry.painted;
    var share = current !== null && seen.total > 0 ? (seen.counts.get(current) || 0) / seen.total : 0;
    var want = current;
    if (seen.key !== null && seen.key !== current && seen.share > g.over) want = seen.key;
    else if (current !== null && share < g.under) {
      if (now) want = null;
      else {
        // under for a moment (a program clearing its screen to draw it again): looked at again once it has settled
        if (!entry.groundFade) entry.groundFade = window.setTimeout(function () {
          entry.groundFade = 0;
          judgeSoon(entry, true);
        }, g.settle);
        return;
      }
    }
    if (entry.groundFade) {
      window.clearTimeout(entry.groundFade);
      entry.groundFade = 0;
    }
    if (want !== current) {
      entry.painted = want;
      paintGround(entry);
    }
  }

  // How many of the screen's cells (as the view shows it) are drawn on each painted background, and the one on most.
  function cellsSeen(term) {
    var buffer = term.buffer.active, cell = buffer.getNullCell(), counts = new Map();
    var key = null, most = 0, total = term.cols * term.rows;
    for (var y = 0; y < term.rows; y++) {
      var line = buffer.getLine(buffer.viewportY + y);
      if (!line) continue;
      for (var x = 0; x < term.cols; x++) {
        if (!line.getCell(x, cell)) break;
        // reverse video draws on its foreground: counted for none
        if (cell.isInverse()) continue;
        var k = cell.isBgRGB() ? (cell.getBgColor() & 0xffffff) : cell.isBgPalette() ? -1 - cell.getBgColor() : null;
        if (k === null) continue;
        var n = (counts.get(k) || 0) + 1;
        counts.set(k, n);
        if (n > most) { most = n; key = k; }
      }
    }
    return { key: key, share: total > 0 ? most / total : 0, counts: counts, total: total };
  }

  var ansiNames = ['black', 'red', 'green', 'yellow', 'blue', 'magenta', 'cyan', 'white', 'brightBlack', 'brightRed',
    'brightGreen', 'brightYellow', 'brightBlue', 'brightMagenta', 'brightCyan', 'brightWhite'];
  // xterm's own sixteen, where a theme names none
  var ansiDefault = ['#2e3436', '#cc0000', '#4e9a06', '#c4a000', '#3465a4', '#75507b', '#06989a', '#d3d7cf', '#555753',
    '#ef2929', '#8ae234', '#fce94f', '#729fcf', '#ad7fa8', '#34e2e2', '#eeeeec'];

  // A CSS colour as the theme gives it ("#rrggbb", "rgba(r, g, b, a)"), as its red, green and blue, or null.
  function rgbOf(css) {
    var m = /^#([0-9a-f]{2})([0-9a-f]{2})([0-9a-f]{2})/i.exec(css || '');
    if (m) return [parseInt(m[1], 16), parseInt(m[2], 16), parseInt(m[3], 16)];
    m = /^rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)/i.exec(css || '');
    return m ? [parseInt(m[1], 10), parseInt(m[2], 10), parseInt(m[3], 10)] : null;
  }

  // The red, green and blue of a painted background's key (cellsSeen): an RGB colour, a theme's ANSI colour, or one of
  // the 256-colour palette's (its cube, then its greys).
  function keyColor(entry, key) {
    if (key >= 0) return [(key >> 16) & 255, (key >> 8) & 255, key & 255];
    var index = -1 - key;
    if (index < 16) return rgbOf(entry.theme[ansiNames[index]]) || rgbOf(ansiDefault[index]);
    if (index < 232) {
      var levels = [0, 95, 135, 175, 215, 255], c = index - 16;
      return [levels[Math.floor(c / 36)], levels[Math.floor(c / 6) % 6], levels[c % 6]];
    }
    var grey = 8 + (index - 232) * 10;
    return [grey, grey, grey];
  }

  function hex6(n) { return ('00000' + n.toString(16)).slice(-6); }

  // The ground as it is to be drawn now (entry.ground, entry.painted), and the cells painted the colour drawn at its
  // alpha drawn clear: the renderer draws an RGB background as a style attribute ("background-color:#rrggbb;", or
  // "background-color: rgb(r, g, b)" once the span's style has been set otherwise too) and a palette one as a class.
  function paintGround(entry) {
    var box = entry.box, g = entry.ground;
    if (!box) return;
    var key = g ? entry.painted : null, rgb = key === null ? null : keyColor(entry, key);
    box.style.backgroundColor = !g ? '' : rgb ? 'rgba(' + rgb.join(', ') + ', ' + g.alpha + ')' : g.background;
    var css = '';
    if (rgb) {
      if (!entry.groundClass) {
        entry.groundClass = 'everyui-terminal-ground-' + (++groundCount);
        box.classList.add(entry.groundClass);
      }
      var cells = key >= 0
        ? ['[style*="background-color:#' + hex6(key) + ';"]', '[style*="background-color: rgb(' + rgb.join(', ') + ')"]']
        : ['.xterm-bg-' + (-1 - key)];
      css = cells.map(function (c) {
        return '.' + entry.groundClass + ' .xterm-rows span' + c +
          ':not(.xterm-cursor):not(.xterm-decoration-top):not(.xterm-fg-' + INVERTED_DEFAULT + ')';
      }).join(',\n') + ' { background-color: transparent !important; }';
    }
    if (css && !entry.groundStyle) {
      entry.groundStyle = document.createElement('style');
      document.head.appendChild(entry.groundStyle);
    }
    if (entry.groundStyle && entry.groundStyle.textContent !== css) entry.groundStyle.textContent = css;
    var said = rgb ? '#' + hex6((rgb[0] << 16) | (rgb[1] << 8) | rgb[2]) : '';
    if (said !== entry.paintedSaid) {
      entry.paintedSaid = said;
      bridge.emit('painted', entry.id, said);
    }
  }
  // the class xterm's DOM renderer gives the foreground of reverse video on the default background
  var INVERTED_DEFAULT = 257;

  handlers['ground'] = function (id, payload) {
    withTerminal(id, function (e) {
      e.ground = payload ? JSON.parse(payload) : null;
      if (e.groundFade) {
        window.clearTimeout(e.groundFade);
        e.groundFade = 0;
      }
      if (!e.ground) e.painted = null;
      paintGround(e);
      if (e.ground) judge(e, true);
    });
  };

  handlers['write'] = function (id, data) { withTerminal(id, function (e) { e.term.write(data); }); };
  // a history replayed: drawn, the replies to the queries in it dropped (answering) until xterm has parsed it
  handlers['replay'] = function (id, data) {
    withTerminal(id, function (e) {
      e.quiet++;
      e.term.write(data, function () { e.quiet--; });
    });
  };
  handlers['paste'] = function (id, text) { withTerminal(id, function (e) { live(e, function () { e.term.paste(text); }); }); };
  handlers['arrow'] = function (id, key) {
    var final = { Up: 'A', Down: 'B', Left: 'D', Right: 'C' }[key];
    if (!final) return;
    withTerminal(id, function (e) {
      live(e, function () { e.term.input('\x1b' + (e.term.modes.applicationCursorKeysMode ? 'O' : '[') + final, true); });
    });
  };
  handlers['fit'] = function (id) { withTerminal(id, scheduleFit); };
  handlers['focus'] = function (id) { withTerminal(id, function (e) { scheduleFit(e); e.term.focus(); }); };
  handlers['blur'] = function (id) { withTerminal(id, function (e) { e.term.blur(); }); };
  handlers['clear'] = function (id) { withTerminal(id, function (e) { e.term.clear(); judgeSoon(e, true); }); };
  handlers['reset'] = function (id) { withTerminal(id, function (e) { e.term.reset(); judgeSoon(e, true); }); };
  handlers['selectAll'] = function (id) { withTerminal(id, function (e) { e.term.selectAll(); }); };
  handlers['clearSelection'] = function (id) { withTerminal(id, function (e) { e.term.clearSelection(); }); };
  handlers['scrollToBottom'] = function (id) { withTerminal(id, function (e) { e.term.scrollToBottom(); }); };
  handlers['scrollLines'] = function (id, n) { withTerminal(id, function (e) { e.term.scrollLines(parseInt(n, 10) || 0); }); };
  handlers['copy'] = function (id) {
    withTerminal(id, function (e) { if (e.term.hasSelection()) bridge.emit('copy', id, e.term.getSelection()); });
  };
  // the buffer's text, the scrollback's lines then the screen's, each with its trailing blanks dropped
  handlers['read'] = function (id) {
    // (once what was written before it is parsed: xterm parses a write on a turn of its own)
    withTerminal(id, function (e) {
      e.term.write('', function () {
        var buffer = e.term.buffer.active, lines = [];
        for (var y = 0; y < buffer.length; y++) lines.push(buffer.getLine(y).translateToString(true));
        while (lines.length && lines[lines.length - 1] === '') lines.pop();
        bridge.emit('read', id, lines.join('\n'));
      });
    });
  };
  // the address at a cell ("col,row", a buffer line) as a click there would give it, if one is there
  handlers['linkAt'] = function (id, payload) {
    withTerminal(id, function (e) {
      e.term.write('', function () {
        var at = payload.split(',');
        var now = linkAt(e.term, parseInt(at[0], 10) || 0, parseInt(at[1], 10) || 0);
        if (now) bridge.emit('link', id, now);
      });
    });
  };
  handlers['offerPaste'] = function (id, payload) {
    var entry = bridge.terminals[id];
    if (entry) entry.offerPaste = payload === '1';
  };
  handlers['keep'] = function (id, payload) {
    var entry = bridge.terminals[id];
    if (entry) entry.keep = JSON.parse(payload || '[]');
  };
  handlers['options'] = function (id, payload) {
    var options = JSON.parse(payload || '{}');
    withTerminal(id, function (e) {
      if (options.theme) {
        e.term.options.theme = options.theme;
        e.theme = options.theme;
        paintGround(e);
      }
      if (options.fontSize) {
        e.fontSize = options.fontSize;
        e.term.options.fontSize = options.fontSize * e.scale;
      }
      if (options.fontFamily) e.term.options.fontFamily = options.fontFamily;
      if (options.scrollback !== undefined) e.term.options.scrollback = options.scrollback;
      scheduleFit(e);
    });
  };
  handlers['dispose'] = function (id) {
    var entry = bridge.terminals[id];
    if (!entry) return;
    entry.disposed = true;
    delete bridge.terminals[id];
    if (entry.observer) entry.observer.disconnect();
    if (entry.fitFrame) window.cancelAnimationFrame(entry.fitFrame);
    if (entry.backFrame) window.cancelAnimationFrame(entry.backFrame);
    if (entry.groundFrame) window.cancelAnimationFrame(entry.groundFrame);
    if (entry.groundFade) window.clearTimeout(entry.groundFade);
    if (entry.groundStyle) entry.groundStyle.remove();
    if (entry.disposeTouchScroll) entry.disposeTouchScroll();
    if (entry.term) entry.term.dispose();
  };
})();
