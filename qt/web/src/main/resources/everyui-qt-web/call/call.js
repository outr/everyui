// EveryUI's calls on Qt (everyui.render.QtCalls): LiveKit's browser client in a page of its own, never shown, which
// the program drives as the web's call engine is driven (everyui.render.LiveKitRoom, LiveKitPreview and CallAccess, on
// the web): the program's asks come in by `everyuiCall.go`, and what comes of them goes out through the console, each a
// line of JSON after a mark the layer looks for. Pictures are drawn in pages of this one's own origin it opens
// (`tile`), one in each box the program draws a call's picture in, so the picture is a video element of this page's
// realm's tracks, drawn by the engine where the program's box is.
(function () {
  'use strict';
  var LK = window.LivekitClient;
  var MARK = '\u0001everyui-call:';
  // LiveKit's end-to-end encryption worker, beside this page (project/LiveKitAssets.scala), started by its address
  var E2EE_WORKER = 'livekit-client.e2ee.worker.js';
  var media = navigator.mediaDevices;
  if (LK && LK.setLogLevel) LK.setLogLevel('warn');

  function say(m) { console.debug(MARK + JSON.stringify(m)); }
  function defined(v) { return v !== null && v !== undefined; }
  function error(e) {
    return { name: e && e.name ? String(e.name) : '', message: e && defined(e.message) ? String(e.message) : String(e),
      reason: e && typeof e.reason === 'number' ? e.reason : -1 };
  }

  // ---- the boxes pictures are drawn in: a page of this origin's own in each, opened as it is first wanted, once the
  // program says its box is shown (`tileShown`: a page opened into a box not shown is never drawn, under raster) ------
  var tiles = {};
  var shown = {};
  function tile(id) {
    var t = tiles[id];
    if (t) return t;
    t = tiles[id] = { win: null, ready: false, wait: [], video: null, track: null, sid: '', cover: true, mirror: false };
    if (shown[id]) open(id, t);
    return t;
  }
  function open(id, t) {
    t.win = window.open('tile.html#' + id, '_blank');
    if (!t.win) {
      say({ log: 'the picture ' + id + ' could not be opened' });
      return;
    }
    t.win.addEventListener('load', function () {
      t.ready = true;
      var w = t.wait;
      t.wait = [];
      w.forEach(function (f) { f(); });
    });
  }
  function untile(id) {
    var t = tiles[id];
    delete shown[id];
    if (!t) return;
    delete tiles[id];
    try { if (t.win) t.win.close(); } catch (e) { /* gone already */ }
  }
  // `track` (LiveKit's, `sid` its sid) drawn in box `id`, filling it or whole, turned as in a mirror; null: nothing
  function draw(id, track, sid, cover, mirror) {
    var t = tile(id);
    t.track = track;
    t.sid = sid;
    t.cover = cover;
    t.mirror = mirror;
    var go = function () {
      if (t !== tiles[id] || !t.win) return;
      var v = t.video;
      if (!v) {
        v = t.video = t.win.document.createElement('video');
        v.muted = true;
        v.autoplay = true;
        v.playsInline = true;
        t.win.document.body.appendChild(v);
      }
      v.style.cssText = 'position:fixed;left:0;top:0;width:100%;height:100%;display:block;object-fit:' +
        (t.cover ? 'cover' : 'contain') + (t.mirror ? ';transform:scaleX(-1)' : '');
      var mst = t.track ? t.track.mediaStreamTrack : null;
      var now = v.srcObject ? v.srcObject.getTracks()[0] : null;
      if (mst !== now) v.srcObject = mst ? new MediaStream([mst]) : null;
      v.style.visibility = mst ? 'visible' : 'hidden';
      if (mst) v.play().catch(function () { /* drawn as it can */ });
    };
    if (t.ready) go(); else t.wait.push(go);
  }
  // a picture that stopped (its page laid out after it was given its track, or not yet visible as it began) played again:
  // a muted video plays by itself, but not every time the engine is asked before its page is ready
  setInterval(function () {
    Object.keys(tiles).forEach(function (id) {
      var t = tiles[id];
      if (t.video && t.track && t.video.paused) t.video.play().catch(function () { /* again in a second */ });
    });
  }, 1000);

  // every box drawing `track` drawn again: a track opened again (another device, another size) has a new picture
  function redraw(track) {
    Object.keys(tiles).forEach(function (id) {
      var t = tiles[id];
      if (t.track === track) draw(id, track, t.sid, t.cover, t.mirror);
    });
  }
  var followed = new WeakSet();
  function follow(track) {
    if (!followed.has(track) && track.on) {
      followed.add(track);
      track.on('restarted', function () { redraw(track); });
    }
  }
  function shownIn(track) {
    return Object.keys(tiles).filter(function (id) { return tiles[id].track === track; });
  }

  // ---- the devices --------------------------------------------------------------------------------------------------
  function wanted(on, device) {
    if (!on) return false;
    return device ? { deviceId: { exact: device } } : true;
  }
  function stopStream(s) { s.getTracks().forEach(function (t) { t.stop(); }); }

  // an AudioContext rendering to no device (Chromium 110 on), so it runs where the system plays no sound (an older
  // engine takes no sink, and renders to the system's, or to nothing where there is none)
  function quietContext() {
    try { return new AudioContext({ sinkId: { type: 'none' } }); } catch (e) { return new AudioContext(); }
  }

  // the loudness of `stream` told to `f` at most every 50 ms, 0 to 1 (-60 dB to 0 dB), until what is answered is
  // called: measured on the audio thread's own blocks (a script processor, silenced), as this page is never shown and
  // its timers run once a second
  function analyse(stream, f) {
    var context = quietContext();
    var source = context.createMediaStreamSource(stream);
    var processor = context.createScriptProcessor(2048, 1, 1);
    var silent = context.createGain();
    silent.gain.value = 0;
    source.connect(processor);
    processor.connect(silent);
    silent.connect(context.destination);
    var told = 0;
    processor.onaudioprocess = function (e) {
      var samples = e.inputBuffer.getChannelData(0);
      var sum = 0;
      for (var i = 0; i < samples.length; i++) sum += samples[i] * samples[i];
      var rms = Math.sqrt(sum / samples.length);
      var now = Date.now();
      if (now - told >= 50) {
        told = now;
        f(rms <= 0 ? 0 : Math.max(0, Math.min(1, (20 * Math.log10(rms) + 60) / 60)));
      }
    };
    if (context.state === 'suspended') context.resume();
    // (made as the page loaded, it may start held)
    var wake = setInterval(function () { if (context.state === 'suspended') context.resume(); }, 1000);
    return function () {
      clearInterval(wake);
      processor.onaudioprocess = null;
      source.disconnect();
      processor.disconnect();
      context.close();
    };
  }

  var ops = {};
  ops.devices = function (m) {
    media.enumerateDevices().then(function (list) {
      say({ to: m.id, devices: list.map(function (d) { return { kind: d.kind, id: d.deviceId, label: d.label }; }) });
    }, function () { say({ to: m.id, devices: [] }); });
  };
  ops.ask = function (m) {
    if (!m.audio && !m.video) return say({ to: m.id });
    media.getUserMedia({ audio: wanted(m.audio, m.mic), video: wanted(m.video, m.cam) }).then(function (s) {
      stopStream(s);
      say({ to: m.id });
    }, function (e) { say({ to: m.id, error: error(e) }); });
  };
  var meters = {};
  ops.meter = function (m) {
    var state = { stopped: false, close: function () {} };
    meters[m.id] = state;
    media.getUserMedia({ audio: wanted(true, m.device) }).then(function (s) {
      if (state.stopped) return stopStream(s);
      say({ to: m.id, opened: true });
      var hearing = analyse(s, function (l) { say({ to: m.id, level: l }); });
      state.close = function () {
        hearing();
        stopStream(s);
      };
    }, function (e) { if (!state.stopped) say({ to: m.id, error: error(e) }); });
  };
  ops.unmeter = function (m) {
    var state = meters[m.id];
    if (!state) return;
    delete meters[m.id];
    state.stopped = true;
    state.close();
  };
  // a chime of three rising notes through `speaker`, as a call's sound is played
  var sounds = {};
  ops.sound = function (m) {
    var context = quietContext();
    var out = context.createMediaStreamDestination();
    var start = context.currentTime + 0.05;
    [523.25, 659.25, 783.99].forEach(function (hz, i) {
      var at = start + i * 0.18;
      var tone = context.createOscillator();
      tone.frequency.value = hz;
      var gain = context.createGain();
      gain.gain.setValueAtTime(0, at);
      gain.gain.linearRampToValueAtTime(0.2, at + 0.02);
      gain.gain.exponentialRampToValueAtTime(0.001, at + 0.6);
      tone.connect(gain);
      gain.connect(out);
      tone.start(at);
      tone.stop(at + 0.62);
    });
    var el = document.createElement('audio');
    el.srcObject = out.stream;
    document.body.appendChild(el);
    var done = false;
    var stop = function () {
      if (done) return;
      done = true;
      delete sounds[m.id];
      el.pause();
      el.srcObject = null;
      el.remove();
      context.close();
    };
    sounds[m.id] = stop;
    setTimeout(stop, 1500);
    var play = function () { el.play().catch(function () { stop(); }); };
    if (m.speaker && el.setSinkId) el.setSinkId(m.speaker).then(play, play); else play();
  };
  ops.unsound = function (m) { if (sounds[m.id]) sounds[m.id](); };
  ops.untile = function (m) { untile(m.tile); };
  ops.tileShown = function (m) {
    shown[m.tile] = true;
    var t = tiles[m.tile];
    if (t && !t.win) open(m.tile, t);
  };

  // ---- a call's settings as LiveKit takes them (everyui.render.LiveKitOptions on the web) ---------------------------
  function audioOptions(c, device) {
    var o = { noiseSuppression: c.noiseSuppression, echoCancellation: c.echoCancellation, autoGainControl: c.autoGain };
    if (device) o.deviceId = device;
    return o;
  }
  function videoOptions(c, device) {
    var o = {};
    if (device) o.deviceId = device;
    if (c.video) o.resolution = { width: c.video.width, height: c.video.height, frameRate: c.video.frameRate };
    return o;
  }
  function publishOptions(c) {
    var o = {};
    if (c.video) {
      o.videoEncoding = { maxBitrate: c.video.maxBitrate, maxFramerate: c.video.frameRate };
      o.simulcast = c.video.layers.length > 0;
      o.videoSimulcastLayers = c.video.layers.map(function (l) {
        return new LK.VideoPreset(l.width, l.height, l.maxBitrate, l.frameRate);
      });
      if (c.video.keepResolution) o.degradationPreference = 'maintain-resolution';
    }
    return o;
  }
  function deviceOf(track) {
    var id = track.mediaStreamTrack.getSettings().deviceId;
    return id ? String(id) : null;
  }
  function sameProcessing(a, b) {
    return a.noiseSuppression === b.noiseSuppression && a.echoCancellation === b.echoCancellation &&
      a.autoGain === b.autoGain;
  }
  function honoured(track, c) {
    var now = track.mediaStreamTrack.getSettings();
    var is = function (name, on) { return typeof now[name] !== 'boolean' || now[name] === on; };
    return is('noiseSuppression', c.noiseSuppression) && is('echoCancellation', c.echoCancellation) &&
      is('autoGainControl', c.autoGain);
  }
  // the microphone's processing changed in place where the engine does so, else opened again with it
  function processing(track, c, chosen) {
    var restart = function () {
      track.restartTrack(audioOptions(c, chosen || deviceOf(track))).catch(function (e) {
        say({ log: 'could not record with the new processing: ' + error(e).message });
      });
    };
    track.mediaStreamTrack.applyConstraints({ noiseSuppression: c.noiseSuppression,
      echoCancellation: c.echoCancellation, autoGainControl: c.autoGain })
      .then(function () { if (!honoured(track, c)) restart(); }, restart);
  }
  var NONE = { noiseSuppression: true, echoCancellation: true, autoGain: true, quality: 'auto', video: null };

  // ---- a preview's devices (everyui.render.LiveKitPreview on the web) -----------------------------------------------
  var previews = {};
  function Preview(id) {
    this.id = id;
    this.stopped = false;
    this.handedOver = false;
    this.serial = 0;
    this.asked = {};
    this.opening = {};
    this.tracks = {};
    this.waiting = {};
    this.views = {};
    this.hearing = function () {};
    this.chosen = NONE;
  }
  Preview.prototype.next = function (kind) { this.asked[kind] = ++this.serial; return this.serial; };
  Preview.prototype.current = function (kind, n) { return !this.stopped && this.asked[kind] === n; };
  Preview.prototype.open = function (wantedKinds) {
    var self = this;
    if (this.stopped) return;
    var mine = {};
    Object.keys(wantedKinds).forEach(function (k) {
      self.close(k);
      mine[k] = self.next(k);
      self.opening[k] = true;
    });
    this.create(wantedKinds, mine);
  };
  Preview.prototype.create = function (want, mine) {
    var self = this;
    var options = {
      audio: 'microphone' in want ? audioOptions(this.chosen, want.microphone) : false,
      video: 'camera' in want ? videoOptions(this.chosen, want.camera) : false
    };
    LK.createLocalTracks(options).then(function (made) {
      made.forEach(function (t) {
        var k = t.kind === 'video' ? 'camera' : 'microphone';
        if (k in want && self.current(k, mine[k])) {
          self.install(k, t);
          // the device it opened, by the track's own id and label: a list read before it was let has neither
          say({ to: self.id, opened: k, device: deviceOf(t) || '', label: t.mediaStreamTrack.label || '' });
        } else t.stop();
      });
      Object.keys(want).forEach(function (k) {
        var has = made.some(function (t) { return (t.kind === 'video' ? 'camera' : 'microphone') === k; });
        if (self.current(k, mine[k]) && !has) self.fail(k, { name: 'NotFoundError', message: 'no device' });
      });
    }, function (e) {
      var still = Object.keys(want).filter(function (k) { return self.current(k, mine[k]); });
      var name = e && e.name;
      var alone = name === 'NotFoundError' || name === 'DevicesNotFoundError' || name === 'OverconstrainedError' ||
        name === 'NotReadableError' || name === 'TrackStartError' || name === 'AbortError';
      // one of the two missing or held keeps the other from opening: each alone
      if (still.length > 1 && alone) {
        still.forEach(function (k) {
          var one = {};
          one[k] = want[k];
          self.create(one, mine);
        });
      } else still.forEach(function (k) { self.fail(k, e); });
    });
  };
  Preview.prototype.install = function (kind, t) {
    var self = this;
    delete this.opening[kind];
    this.tracks[kind] = t;
    // a capture that ended, opened again on its device, as LiveKit opens again one it sends: Chromium takes a capture
    // that has given nothing for 12 s as dead, which a program that did not run for a while (its machine short of
    // memory) finds as it runs again; lost only where the device cannot be had (taken out), or once a room has it
    t.on('ended', function () {
      if (self.tracks[kind] !== t) return;
      if (self.handedOver) return say({ to: self.id, lost: kind });
      t.restartTrack().then(function () { /* heard and drawn again as it says it restarted */ }, function () {
        if (self.tracks[kind] === t) say({ to: self.id, lost: kind });
      });
    });
    if (kind === 'camera') {
      follow(t);
      Object.keys(this.views).forEach(function (v) { self.paint(v); });
    } else {
      this.hear(t);
      t.on('restarted', function () { if (self.tracks[kind] === t) self.hear(t); });
    }
    this.resolve(kind, t);
  };
  Preview.prototype.hear = function (t) {
    var self = this;
    this.hearing();
    this.hearing = analyse(new MediaStream([t.mediaStreamTrack]), function (l) {
      if (self.tracks.microphone === t) say({ to: self.id, level: l });
    });
  };
  Preview.prototype.fail = function (kind, e) {
    delete this.opening[kind];
    this.resolve(kind, null);
    say({ to: this.id, failed: kind, error: error(e) });
  };
  Preview.prototype.resolve = function (kind, t) {
    var fs = this.waiting[kind];
    if (!fs) return;
    delete this.waiting[kind];
    fs.forEach(function (f) { f(t); });
  };
  Preview.prototype.whenOpen = function (kind, f) {
    if (this.tracks[kind]) f(this.tracks[kind]);
    else if (this.opening[kind]) (this.waiting[kind] = this.waiting[kind] || []).push(f);
    else f(null);
  };
  Preview.prototype.close = function (kind) {
    var self = this;
    this.next(kind);
    delete this.opening[kind];
    var t = this.tracks[kind];
    if (t) {
      delete this.tracks[kind];
      if (kind === 'camera') Object.keys(this.views).forEach(function (v) { self.paint(v); });
      else {
        this.hearing();
        this.hearing = function () {};
        say({ to: this.id, level: 0 });
      }
      t.stop();
    }
    this.resolve(kind, null);
  };
  Preview.prototype.paint = function (v) {
    var view = this.views[v];
    var t = this.tracks.camera || null;
    draw(v, t, t ? 'preview' : '', view.cover, view.mirror);
  };
  Preview.prototype.choose = function (c) {
    var was = this.chosen;
    this.chosen = c;
    if (this.stopped) return;
    if (!sameProcessing(was, c) && this.tracks.microphone) processing(this.tracks.microphone, c, c.microphone);
    var cam = this.tracks.camera;
    if (was.quality !== c.quality && c.video && cam) {
      cam.restartTrack(videoOptions(c, c.camera || deviceOf(cam))).catch(function (e) {
        say({ log: 'could not film at ' + c.quality + ': ' + error(e).message });
      });
    }
  };
  // every device let go; `sent` those a room took over and sends, which it stops itself as it is left
  Preview.prototype.stop = function (sent) {
    var self = this;
    if (this.stopped) return;
    ['camera', 'microphone'].forEach(function (k) {
      if (sent && sent[k] && self.tracks[k]) {
        delete self.tracks[k];
        self.next(k);
      } else self.close(k);
    });
    if (!sent || !sent.microphone) this.hearing();
    this.stopped = true;
    Object.keys(this.views).forEach(function (v) { draw(v, null, '', true, false); });
    this.views = {};
    delete previews[this.id];
  };
  ops.previewOpen = function (m) {
    var p = previews[m.id] || (previews[m.id] = new Preview(m.id));
    p.open(m.wanted);
  };
  ops.previewClose = function (m) { if (previews[m.id]) previews[m.id].close(m.kind); };
  ops.previewChoose = function (m) {
    var p = previews[m.id] || (previews[m.id] = new Preview(m.id));
    p.choose(m.choices);
  };
  ops.previewShow = function (m) {
    var p = previews[m.id] || (previews[m.id] = new Preview(m.id));
    p.views[m.tile] = { cover: m.cover, mirror: m.mirror };
    p.paint(m.tile);
  };
  ops.previewHide = function (m) {
    var p = previews[m.id];
    if (p && p.views[m.tile]) {
      delete p.views[m.tile];
      draw(m.tile, null, '', true, false);
    }
  };
  ops.previewStop = function (m) { if (previews[m.id]) previews[m.id].stop(null); };

  // ---- a call (everyui.render.LiveKitRoom on the web) ---------------------------------------------------------------
  var rooms = {};
  var REFRESHING = ['connected', 'participantConnected', 'participantDisconnected', 'trackPublished',
    'trackUnpublished', 'trackMuted', 'trackUnmuted', 'localTrackPublished', 'localTrackUnpublished',
    'activeSpeakersChanged', 'participantNameChanged', 'connectionQualityChanged', 'trackSubscriptionFailed'];

  // a participant as the program shows them: in a call encrypted end to end (`encrypting`), another's track sent in the
  // clear is not shown, and they are `encrypted` once every track they send says it is sealed; this person once their
  // sealing is on (`sealing`)
  function person(p, encrypting, local, sealing) {
    var track = function (source) {
      var pub = p.getTrackPublication(source);
      if (!pub || pub.isMuted || !pub.track) return null;
      if (encrypting && !local && !pub.isEncrypted) return null;
      return String(pub.trackSid);
    };
    return { identity: String(p.identity || ''), name: String(p.name || ''), speaking: !!p.isSpeaking,
      level: typeof p.audioLevel === 'number' ? p.audioLevel : 0, microphone: !!p.isMicrophoneEnabled,
      camera: track('camera'), screen: track('screen_share'), quality: String(p.connectionQuality || ''),
      encrypted: !!encrypting && (local ? !!sealing : !!p.isEncrypted) };
  }

  function Room(id) {
    this.id = id;
    this.room = null;
    this.left = false;
    this.joined = false;
    this.hearing = true;
    this.sounds = {};
    this.taken = null;
    this.handed = {};
    this.sending = {};
    this.chosen = NONE;
    this.sentQuality = 'auto';
    this.resending = false;
    this.meters = {};
    // end-to-end encryption (`roomEncrypt`): the keys' options, LiveKit's key provider and worker once made, the keys
    // handed over before then (their bytes, zeroed once imported), and the imports chained so they land in order
    this.e2ee = null;
    this.provider = null;
    this.worker = null;
    this.keys = [];
    this.imports = null;
  }
  Room.prototype.connect = function (m) {
    var self = this;
    var devices = m.devices || {};
    var options = { adaptiveStream: false, dynacast: true,
      audioCaptureDefaults: audioOptions(this.chosen, devices.microphone),
      videoCaptureDefaults: videoOptions(this.chosen, devices.camera),
      publishDefaults: publishOptions(this.chosen) };
    if (devices.speaker) options.audioOutput = { deviceId: devices.speaker };
    if (this.e2ee) {
      var why = this.sealing(options);
      if (why) return this.notEncrypted(why);
    }
    var r;
    try {
      r = this.room = new LK.Room(options);
    } catch (e) {
      // (LiveKit's own check, as the room is made: an engine that cannot reach the frames)
      if (this.e2ee) return this.notEncrypted(error(e).message);
      throw e;
    }
    REFRESHING.forEach(function (event) { r.on(event, function () { self.refresh(); }); });
    r.on('trackSubscribed', function (track, pub) {
      // (in a call encrypted end to end, nothing sent in the clear is played)
      if (!self.clearAllowed(pub)) { /* neither played nor drawn */ }
      else if (track.kind === 'audio') self.play(track);
      else self.fit(track);
      self.refresh();
    });
    r.on('trackUnsubscribed', function (track) {
      self.silence(String(track.sid), track);
      self.refresh();
    });
    r.on('reconnecting', function () { say({ to: self.id, state: 'reconnecting' }); });
    r.on('signalReconnecting', function () { say({ to: self.id, state: 'reconnecting' }); });
    r.on('reconnected', function () {
      say({ to: self.id, state: 'connected' });
      self.refresh();
    });
    r.on('disconnected', function (reason) {
      if (!self.joined) return;
      self.release();
      say({ to: self.id, ended: defined(reason) ? reason : -1 });
    });
    r.on('audioPlaybackChanged', function () { self.blocked(); });
    var join = function () {
      r.connect(m.url, m.token).then(function () {
        if (self.left) return r.disconnect();
        self.joined = true;
        say({ to: self.id, state: 'connected' });
        self.blocked();
        self.refresh();
      }, function (e) {
        if (self.left) return;
        self.release();
        say({ to: self.id, failed: error(e) });
      });
    };
    if (!this.e2ee) return join();
    r.on('participantEncryptionStatusChanged', function (on, p) {
      if (p && r.localParticipant && p.identity === r.localParticipant.identity) say({ to: self.id, encrypted: !!on });
      self.refresh();
    });
    // (its words never hold a key: the reason, the index, whose)
    r.on('encryptionError', function (e, p) {
      say({ to: self.id, decryptFailed: { participant: p && p.identity ? String(p.identity) : null,
        message: e && defined(e.message) ? String(e.message) : String(e) } });
    });
    this.keysIn();
    // sealing on before the room is joined, so nothing is ever sent in the clear
    r.setE2EEEnabled(true).then(function () { if (!self.left) join(); }, function (e) {
      if (!self.left) self.notEncrypted(error(e).message);
    });
  };
  // LiveKit's encryption in the room's options (`encryption`): its key provider with the keys' options and its worker,
  // beside this page; or why it cannot be
  Room.prototype.sealing = function (options) {
    if (!LK.isE2EESupported || !LK.isE2EESupported()) {
      return 'Qt WebEngine here cannot encrypt a call\'s media: it has neither RTCRtpScriptTransform nor ' +
        'insertable streams';
    }
    if (!LK.BaseKeyProvider || !LK.createKeyMaterialFromBuffer) {
      return 'LiveKit\'s client here has no end-to-end encryption';
    }
    try {
      this.worker = new Worker(E2EE_WORKER);
    } catch (e) {
      return 'LiveKit\'s encryption worker could not be started: ' + error(e).message;
    }
    this.provider = new LK.BaseKeyProvider({ sharedKey: !this.e2ee.perParticipant,
      ratchetWindowSize: this.e2ee.ratchetWindow, failureTolerance: this.e2ee.failureTolerance,
      keyringSize: this.e2ee.keyringSize });
    options.encryption = { keyProvider: this.provider, worker: this.worker };
    return null;
  };
  Room.prototype.notEncrypted = function (why) {
    this.release();
    say({ to: this.id, notEncrypted: why });
  };
  // a key handed over (in base64), as bytes, imported once the provider is made
  Room.prototype.setKey = function (m) {
    var text = atob(m.key);
    var bytes = new Uint8Array(text.length);
    for (var i = 0; i < text.length; i++) bytes[i] = text.charCodeAt(i);
    delete m.key;
    this.keys.push({ kind: 'key', participant: m.participant, index: m.index, bytes: bytes });
    this.keysIn();
  };
  Room.prototype.ratchet = function (m) {
    this.keys.push({ kind: 'ratchet', participant: m.participant, index: m.index });
    this.keysIn();
  };
  // the keys and ratchets held, handed to LiveKit's provider once it is made, in the order they came: each key imported
  // after the one before it, so the last set is the one sealed with
  Room.prototype.keysIn = function () {
    var self = this;
    var p = this.provider;
    if (!p || this.left) return;
    var held = this.keys;
    this.keys = [];
    held.forEach(function (k) {
      var before = self.imports || Promise.resolve();
      var who = defined(k.participant) ? k.participant : undefined;
      if (k.kind === 'ratchet') {
        self.imports = before.then(function () {
          if (!self.left && p === self.provider) p.ratchetKey(who, defined(k.index) ? k.index : undefined);
        });
        return;
      }
      self.imports = before.then(function () { return LK.createKeyMaterialFromBuffer(k.bytes.buffer); })
        .then(function (material) {
          k.bytes.fill(0);
          if (!self.left && p === self.provider) p.onSetEncryptionKey(material, who, k.index);
        }, function (e) {
          k.bytes.fill(0);
          say({ log: 'a call\'s key could not be imported: ' + error(e).message });
        });
    });
  };
  // whether a remote track of `pub` may be played or drawn: any in a call not encrypted end to end, and only one
  // LiveKit says is sealed in one that is (a server could otherwise slip a sender in the clear into the call)
  Room.prototype.clearAllowed = function (pub) { return !this.e2ee || !!(pub && pub.isEncrypted); };
  // a source sent or stopped once the last ask of the same source is answered: LiveKit's second ask while the first
  // still opens its device waits up to ten seconds for that one's track and, where its device could not be had,
  // resolves with nothing sent, which was answered as sent (a microphone refused at EveryUI's ask said as let, the
  // person turning it on as the call joined, on a loaded machine)
  Room.prototype.send = function (m) {
    var self = this;
    var before = this.sending[m.source] || Promise.resolve();
    var now = before.then(function () {
      return new Promise(function (finished) {
        self.sendNow(m, function (said) {
          say(said);
          finished();
        });
      });
    });
    this.sending[m.source] = now;
    now.then(function () { if (self.sending[m.source] === now) delete self.sending[m.source]; });
  };
  Room.prototype.sendNow = function (m, answer) {
    var self = this;
    var kind = m.source === 'microphone' ? 'microphone' : m.source === 'camera' ? 'camera' : null;
    var p = this.taken;
    // the preview's own track, the first time its kind is sent: published as it is, its device not opened again
    if (p && kind && m.on && this.room && !this.left && !this.handed[kind]) {
      this.handed[kind] = true;
      p.whenOpen(kind, function (t) {
        if (t && self.room && !self.left) {
          if (kind === 'camera') self.sentQuality = self.chosen.quality;
          var publishing = kind === 'camera' ? publishOptions(self.chosen) : {};
          self.room.localParticipant.publishTrack(t, publishing).then(function () {
            self.refresh();
            answer({ to: m.req });
          }, function (e) {
            self.refresh();
            answer({ to: m.req, error: error(e) });
          });
        } else self.enable(m, answer);
      });
    } else this.enable(m, answer);
  };
  Room.prototype.enable = function (m, answer) {
    var self = this;
    if (!this.room || this.left) return answer({ to: m.req, error: m.on ? { name: 'Unavailable', message: '' } : null });
    var local = this.room.localParticipant;
    var asked;
    if (m.source === 'microphone') asked = local.setMicrophoneEnabled(m.on, audioOptions(this.chosen, m.device));
    else if (m.source === 'camera') {
      if (m.on) this.sentQuality = this.chosen.quality;
      asked = local.setCameraEnabled(m.on, videoOptions(this.chosen, m.device), publishOptions(this.chosen));
    }
    // its sound too, where the engine offers it
    else if (m.source === 'screen') asked = local.setScreenShareEnabled(m.on, { audio: true });
    if (!asked) return answer({ to: m.req, error: { name: 'Failed', message: "a screen's sound is shared with the screen" } });
    asked.then(function (sent) {
      self.refresh();
      // (turned on, LiveKit answers the publication; nothing where it sent nothing)
      if (m.on && !sent) answer({ to: m.req, error: { name: 'NotReadableError', message: 'nothing was sent' } });
      else answer({ to: m.req });
    }, function (e) {
      self.refresh();
      answer({ to: m.req, error: error(e) });
    });
  };
  Room.prototype.device = function (m) {
    if (!this.room || this.left) return;
    var named = m.kind === 'microphone' ? 'audioinput' : m.kind === 'camera' ? 'videoinput' : 'audiooutput';
    // the system's own: the one the engine lists as "default" (a camera has none, and stays as it is)
    if (m.device || m.kind !== 'camera') {
      this.room.switchActiveDevice(named, m.device || 'default', !!m.device).catch(function (e) {
        say({ log: 'could not switch ' + named + ': ' + error(e).message });
      });
    }
  };
  Room.prototype.choose = function (c) {
    var was = this.chosen;
    this.chosen = c;
    if (this.room && !this.left && this.joined) {
      var mic = this.own('microphone');
      if (!sameProcessing(was, c) && mic) processing(mic, c, c.microphone);
      if (was.quality !== c.quality) this.resend();
    }
  };
  // the camera published again at the quality chosen, one change at a time, the last one chosen winning
  Room.prototype.resend = function () {
    var self = this;
    if (this.resending || !this.room || this.left) return;
    var local = this.room.localParticipant;
    var pub = local.getTrackPublication('camera');
    if (!pub || !pub.track || this.sentQuality === this.chosen.quality) return;
    var t = pub.track;
    var q = this.chosen;
    this.sentQuality = q.quality;
    this.resending = true;
    var done = function () {
      self.resending = false;
      self.refresh();
      self.resend();
    };
    if (!q.video || pub.isMuted) local.unpublishTrack(t, true).then(done, done);
    else {
      var failed = function (e) {
        say({ log: 'could not send the camera at ' + q.quality + ': ' + error(e).message });
        done();
      };
      local.unpublishTrack(t, false).then(function () {
        return t.restartTrack(videoOptions(q, q.camera || deviceOf(t))).then(function () {
          return local.publishTrack(t, publishOptions(q)).then(done, failed);
        }, failed);
      }, failed);
    }
  };
  Room.prototype.own = function (source) {
    if (!this.room || this.left) return null;
    var pub = this.room.localParticipant.getTrackPublication(source);
    return pub && pub.track ? pub.track : null;
  };
  // the microphone sent, heard on its own track, looked for again every half second
  Room.prototype.meter = function (m) {
    var self = this;
    var heard = null;
    var hearing = function () {};
    var look = function () {
      var t = self.own('microphone');
      var now = t ? t.mediaStreamTrack : null;
      if (now !== heard) {
        hearing();
        heard = now;
        say({ to: m.meter, level: 0 });
        hearing = now ? analyse(new MediaStream([now]), function (l) { say({ to: m.meter, level: l }); })
          : function () {};
      }
    };
    look();
    var timer = setInterval(look, 500);
    this.meters[m.meter] = function () {
      clearInterval(timer);
      hearing();
    };
  };
  Room.prototype.unmeter = function (m) {
    var stop = this.meters[m.meter];
    if (stop) {
      delete this.meters[m.meter];
      stop();
    }
  };
  Room.prototype.audible = function (on) {
    this.hearing = on;
    var sounds = this.sounds;
    Object.keys(sounds).forEach(function (sid) { sounds[sid].muted = !on; });
  };
  Room.prototype.find = function (sid) {
    if (!this.room) return null;
    var found = null;
    var look = function (p) {
      p.trackPublications.forEach(function (pub) {
        if (!found && String(pub.trackSid) === sid && pub.track) found = pub;
      });
    };
    look(this.room.localParticipant);
    this.room.remoteParticipants.forEach(look);
    return found;
  };
  // a remote picture received only while a box draws it, at the size the largest draws it (the web's adaptive stream)
  Room.prototype.fit = function (track) {
    var pub = this.find(String(track.sid));
    if (!pub || !pub.setEnabled) return;
    var boxes = shownIn(track);
    pub.setEnabled(boxes.length > 0);
    var w = 0, h = 0;
    boxes.forEach(function (id) {
      var win = tiles[id].win;
      if (win) {
        w = Math.max(w, win.innerWidth * (win.devicePixelRatio || 1));
        h = Math.max(h, win.innerHeight * (win.devicePixelRatio || 1));
      }
    });
    if (w > 0 && h > 0 && pub.setVideoDimensions) pub.setVideoDimensions({ width: Math.round(w), height: Math.round(h) });
  };
  Room.prototype.show = function (m) {
    if (!this.room || this.left) return;
    var pub = this.find(m.sid);
    if (!pub) return;
    if (!pub.isLocal && !this.clearAllowed(pub)) return;
    follow(pub.track);
    draw(m.tile, pub.track, m.sid, m.cover, m.mirror);
    if (pub.setEnabled) this.fit(pub.track);
  };
  Room.prototype.hide = function (m) {
    var t = tiles[m.tile];
    if (!t || t.sid !== m.sid) return;
    var track = t.track;
    draw(m.tile, null, '', t.cover, t.mirror);
    var pub = this.find(m.sid);
    if (pub && pub.setEnabled && track) this.fit(track);
  };
  Room.prototype.play = function (track) {
    var sid = String(track.sid);
    if (this.sounds[sid]) return;
    var el = track.attach();
    el.muted = !this.hearing;
    document.body.appendChild(el);
    this.sounds[sid] = el;
  };
  Room.prototype.silence = function (sid, track) {
    var el = this.sounds[sid];
    if (!el) return;
    track.detach(el);
    el.remove();
    delete this.sounds[sid];
  };
  Room.prototype.blocked = function () {
    if (this.room) say({ to: this.id, blocked: !this.room.canPlaybackAudio });
  };
  Room.prototype.release = function () {
    var self = this;
    // the keys not yet imported zeroed, the provider let go (what it imported was never readable), the worker stopped
    this.keys.forEach(function (k) { if (k.bytes) k.bytes.fill(0); });
    this.keys = [];
    this.provider = null;
    this.imports = null;
    if (this.worker) this.worker.terminate();
    this.worker = null;
    if (this.taken) this.taken.stop(this.handed);
    this.taken = null;
    Object.keys(this.sounds).forEach(function (sid) { self.sounds[sid].remove(); });
    this.sounds = {};
    Object.keys(this.meters).forEach(function (k) { self.meters[k](); });
    this.meters = {};
    Object.keys(tiles).forEach(function (id) {
      var t = tiles[id];
      if (t.track && t.sid && t.sid !== 'preview' && self.find(t.sid)) draw(id, null, '', t.cover, t.mirror);
    });
  };
  Room.prototype.leave = function () {
    if (this.left) return;
    this.release();
    this.left = true;
    if (this.room) this.room.disconnect();
    delete rooms[this.id];
  };
  Room.prototype.refresh = function () {
    if (!this.room || this.left) return;
    var local = this.room.localParticipant;
    var remote = [];
    var encrypting = !!this.e2ee;
    this.room.remoteParticipants.forEach(function (p) { remote.push(person(p, encrypting, false, false)); });
    say({ to: this.id, people: { local: person(local, encrypting, true, !!this.room.isE2EEEnabled), remote: remote },
      sending: { microphone: !!local.isMicrophoneEnabled, camera: !!local.isCameraEnabled,
        screen: !!local.isScreenShareEnabled } });
  };

  function room(m) { return rooms[m.id] || (rooms[m.id] = new Room(m.id)); }
  ops.roomConnect = function (m) { room(m).connect(m); };
  ops.roomTake = function (m) {
    var p = previews[m.preview];
    if (p) {
      p.handedOver = true;
      room(m).taken = p;
    }
  };
  ops.roomSend = function (m) { room(m).send(m); };
  ops.roomEncrypt = function (m) {
    room(m).e2ee = { perParticipant: !!m.perParticipant, ratchetWindow: m.ratchetWindow,
      failureTolerance: m.failureTolerance, keyringSize: m.keyringSize };
  };
  ops.roomKey = function (m) { room(m).setKey(m); };
  ops.roomRatchet = function (m) { room(m).ratchet(m); };
  ops.roomDevice = function (m) { room(m).device(m); };
  ops.roomChoose = function (m) { room(m).choose(m.choices); };
  ops.roomAudible = function (m) { room(m).audible(m.on); };
  ops.roomStartAudio = function (m) {
    var r = rooms[m.id];
    if (r && r.room && !r.left) r.room.startAudio().then(function () { r.blocked(); }, function () { r.blocked(); });
  };
  ops.roomShow = function (m) { if (rooms[m.id]) rooms[m.id].show(m); };
  ops.roomHide = function (m) { if (rooms[m.id]) rooms[m.id].hide(m); };
  ops.roomMeter = function (m) { room(m).meter(m); };
  ops.roomUnmeter = function (m) { if (rooms[m.id]) rooms[m.id].unmeter(m); };
  ops.roomLeave = function (m) { if (rooms[m.id]) rooms[m.id].leave(); };

  window.everyuiCall = {
    go: function (m) {
      var op = ops[m.op];
      if (!op) return say({ log: 'no such ask: ' + m.op });
      try { op(m); } catch (e) { say({ log: m.op + ' failed: ' + error(e).message }); }
    }
  };
  document.addEventListener('visibilitychange', function () { say({ visibility: document.visibilityState }); });
  if (media) media.addEventListener('devicechange', function () { say({ devicechange: true }); });
  window.addEventListener('error', function (e) { say({ log: 'uncaught: ' + e.message }); });
  say({ ready: !!LK && !!media, visibility: document.visibilityState,
    e2ee: !!(LK && LK.isE2EESupported && LK.isE2EESupported() && typeof Worker === 'function') });
})();
