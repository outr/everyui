// everyui-qt-media, the Qt backend's players and voice audio over Qt Multimedia, which an app without them leaves out
// (eui_media_install, called as the program finds them, puts them in the tree).
//
// A video or a sound (EUI_VIDEO, EUI_AUDIO): Qt Multimedia's QMediaPlayer (FFmpeg underneath: HLS, files, every
// common codec) with its audio, video and subtitle tracks; a video's frames drawn by the node's own widget, fitted or
// covering its box, and the subtitles' words handed to the program, which draws them itself (EUI_MEDIA "cues").

#include "everyui_qt.h"
#include "everyui_qt_view.h"

#include <QAudioOutput>
#include <QMediaFormat>
#include <QMediaMetaData>
#include <QMediaPlayer>
#include <QPainter>
#include <QSet>
#include <QVideoFrame>
#include <QVideoSink>
#include <cstring>

namespace eui {
void backendReady();

namespace {

// a variant's enumerator as its number, -1 where it holds none: read from the variant's bytes where it holds an enum,
// since QVariant::value<T>() checks the variant's type against the one these headers name, and a library built
// against Qt 6.4's headers (everyui-qt-jvm-natives) and run on a later Qt is told no, every codec and language reading
// as none; a number where it holds one (a backend may give it so)
long long enumerator(const QVariant &v) {
  if (!v.isValid()) return -1;
  if (v.metaType().flags() & QMetaType::IsEnumeration) {
    switch (v.metaType().sizeOf()) {
      case 1: return *static_cast<const quint8 *>(v.constData());
      case 2: return *static_cast<const quint16 *>(v.constData());
      case 8: return *static_cast<const qint64 *>(v.constData());
      default: return *static_cast<const qint32 *>(v.constData());
    }
  }
  bool ok = false;
  long long n = v.toLongLong(&ok);
  return ok ? n : -1;
}

// a codec's name, from what the player says of it: its enumerator, kept within the enum, or its words
QString codecName(const QVariant &v, bool audio) {
  if (!v.isValid()) return QString();
  if (v.metaType().id() == QMetaType::QString) return v.toString();
  long long n = enumerator(v);
  if (audio) return n < 0 || n > int(QMediaFormat::AudioCodec::LastAudioCodec) ? QString()
    : QMediaFormat::audioCodecName(static_cast<QMediaFormat::AudioCodec>(n));
  return n < 0 || n > int(QMediaFormat::VideoCodec::LastVideoCodec) ? QString()
    : QMediaFormat::videoCodecName(static_cast<QMediaFormat::VideoCodec>(n));
}

QString languageOf(const QMediaMetaData &m) {
  QVariant v = m.value(QMediaMetaData::Language);
  if (!v.isValid()) return QString();
  long long n = enumerator(v);
  if (n <= int(QLocale::AnyLanguage) || n > int(QLocale::LastLanguage)) return QString();
  return QLocale(static_cast<QLocale::Language>(n)).name().section('_', 0, 0);
}

class EuiPlayer;
// every player made and not yet let go, so the layer's end lets go of what they play first (`letGo`)
QSet<EuiPlayer *> players;

class EuiPlayer : public QWidget {
public:
  uint64_t id;
  QMediaPlayer *player;
  QAudioOutput *audio = nullptr;   // made as it is first heard (`route`): a muted player opens no stream of sound
  QVideoSink *sink = nullptr;
  QImage frame;
  QString source, cues, failure, wantAudio, wantText;
  double start = 0;
  bool cover = false, ready = false;
  bool wanted = true;   // playing once it can, as every backend's player is until told otherwise
  bool muted = false;
  float volume = 1;

  EuiPlayer(uint64_t id, bool video) : id(id) {
    backendReady();
    players.insert(this);
    player = new QMediaPlayer(this);   // (its sound routed as it opens a source: `route`)
    if (video) {
      sink = new QVideoSink(this);
      player->setVideoSink(sink);
      QObject::connect(sink, &QVideoSink::videoFrameChanged, this, [this](const QVideoFrame &f) {
        frame = f.toImage();
        update();
        viewTouched(this->id);   // (and the quick renderer's texture of it)
      });
      QObject::connect(sink, &QVideoSink::subtitleTextChanged, this, [this](const QString &t) {
        cues = t;
        tell("cues");
      });
    }
    QObject::connect(player, &QMediaPlayer::mediaStatusChanged, this, [this](QMediaPlayer::MediaStatus s) {
      if (s == QMediaPlayer::LoadedMedia || s == QMediaPlayer::BufferedMedia) {
        if (!ready) {
          ready = true;
          if (start > 0) player->setPosition(qint64(start * 1000));
          chooseTracks();
          if (wanted) player->play();
          tell("ready");
        }
      } else if (s == QMediaPlayer::EndOfMedia) {
        if (player->loops() == 1) tell(ready ? "ended" : (failure = "ended without playing", "error"));
      } else if (s == QMediaPlayer::InvalidMedia) {
        failure = "invalid media: " + player->errorString();
        tell("error");
      }
    });
    QObject::connect(player, &QMediaPlayer::errorOccurred, this, [this](QMediaPlayer::Error, const QString &said) {
      failure = said;
      tell("error");
    });
    QObject::connect(player, &QMediaPlayer::tracksChanged, this, [this] {
      chooseTracks();
      tell("tracks");
    });
  }

  // Its sound to the system's output while it is heard, and to none while muted: a muted player (a backdrop's video, a
  // preview) opens no stream on the sound server at all, so it holds no device, shows in no mixer and sounds nowhere,
  // whatever happens to its volume; Qt Multimedia plays the video by its own clock meanwhile. Unmuted, its output is
  // made the first time it is wanted (as a source opens, or the player is unmuted after) and kept.
  void route() {
    if (!player) return;
    if (muted) {
      if (player->audioOutput()) player->setAudioOutput(nullptr);
      return;
    }
    if (source.isEmpty()) return;
    if (!audio) audio = new QAudioOutput(this);
    audio->setVolume(volume);
    if (player->audioOutput() != audio) player->setAudioOutput(audio);
  }

  ~EuiPlayer() override { players.remove(this); }

  // what it plays let go, stopped first: its player, its output and its sink, as its node is let go (`free`: its widget
  // waits for its deferred deletion, which a loop pumped from outside, as the specs pump it, may never reach, and Qt
  // Multimedia's player kept a timer of its own running meanwhile) and before the window and the application go (the
  // layer's end), so none of Qt Multimedia's threads or timers runs on past them. It draws nothing more
  void letGo() {
    if (!player) return;
    players.remove(this);
    frame = QImage();
    QObject::disconnect(player, nullptr, this, nullptr);
    if (sink) QObject::disconnect(sink, nullptr, this, nullptr);
    player->stop();
    player->setSource(QUrl());
    delete player;
    delete sink;
    delete audio;
    player = nullptr;
    sink = nullptr;
    audio = nullptr;
  }

  void tell(const QString &what) { emitEvent(id, EUI_MEDIA, 0, 0, &what); }

  // the tracks in the languages asked for (setMediaLanguages): the first audio track in it, and the first subtitles
  // in it ("off" none)
  void chooseTracks() {
    auto pick = [](const QList<QMediaMetaData> &tracks, const QString &lang) {
      for (int i = 0; i < tracks.size(); i++)
        if (languageOf(tracks[i]) == lang) return i;
      return -1;
    };
    if (!wantAudio.isEmpty()) {
      int i = pick(player->audioTracks(), wantAudio);
      if (i >= 0) player->setActiveAudioTrack(i);
    }
    if (wantText == "off") player->setActiveSubtitleTrack(-1);
    else if (!wantText.isEmpty()) {
      int i = pick(player->subtitleTracks(), wantText);
      if (i >= 0) player->setActiveSubtitleTrack(i);
    }
  }

  void open(const QString &url) {
    if (url == source) return;
    // stopped first: Qt Multimedia's FFmpeg player given another source (none among them) while it plays drops what
    // it played but keeps its position's timer running, 20 times a second, and says it still plays (Qt 6.12)
    if (player->playbackState() != QMediaPlayer::StoppedState) player->stop();
    source = url;
    ready = false;
    failure.clear();
    cues.clear();
    frame = QImage();
    viewTouched(id);
    route();
    player->setSource(url.isEmpty() ? QUrl() : QUrl::fromUserInput(url));
    update();
  }

protected:
  void paintEvent(QPaintEvent *) override {
    if (frame.isNull()) return;
    QPainter p(this);
    p.setRenderHint(QPainter::SmoothPixmapTransform);
    // fitted in its node's own box, or covering it and cut to it (its widget stands on whole pixels round that box: a
    // frame fitted to the widget was a fraction of a pixel larger and off the node's box, as the quick renderer's is not)
    const Node *n = node(id);
    const QRectF own = n ? n->ownF : QRectF(rect());
    QSizeF box = own.size(), pic = frame.size();
    double k = cover ? std::max(box.width() / pic.width(), box.height() / pic.height())
                     : std::min(box.width() / pic.width(), box.height() / pic.height());
    QSizeF shown = pic * k;
    if (cover) p.setClipRect(own);
    p.drawImage(QRectF(own.topLeft() + QPointF((box.width() - shown.width()) / 2, (box.height() - shown.height()) / 2),
                       shown), frame);
  }
};

EuiPlayer *playerOf(Node &n) { return n.kind == EUI_VIDEO || n.kind == EUI_AUDIO ? static_cast<EuiPlayer *>(n.widget) : nullptr; }

QString describe(const QMediaMetaData &m) {
  QString codec;
  QVariant a = m.value(QMediaMetaData::AudioCodec), v = m.value(QMediaMetaData::VideoCodec);
  if (a.isValid()) codec = codecName(a, true);
  else if (v.isValid()) codec = codecName(v, false);
  return codec;
}

// Qt Multimedia's players in the tree (Media): a player's properties, its tracks and what it says of itself
class QtMultimedia : public Media {
public:
  QWidget *player(uint64_t id, bool video) override { return new EuiPlayer(id, video); }

  bool setF64(Node &n, int prop, double v) override {
    EuiPlayer *m = playerOf(n);
    if (!m) return false;
    switch (prop) {
      case EUI_MEDIA_VOLUME:
        m->volume = float(std::clamp(v, 0.0, 1.0));
        if (m->audio) m->audio->setVolume(m->volume);
        return true;
      case EUI_MEDIA_RATE: m->player->setPlaybackRate(v); return true;
      case EUI_MEDIA_POSITION: m->player->setPosition(qint64(v * 1000)); return true;
      case EUI_MEDIA_START: m->start = v; return true;
      default: return false;
    }
  }

  bool setI32(Node &n, int prop, int v) override {
    EuiPlayer *m = playerOf(n);
    if (!m) return false;
    switch (prop) {
      case EUI_MEDIA_PLAYING:
        m->wanted = v != 0;
        if (!m->wanted) m->player->pause();
        else if (m->ready) m->player->play();
        return true;
      case EUI_MEDIA_LOOP: m->player->setLoops(v ? QMediaPlayer::Infinite : 1); return true;
      case EUI_MEDIA_MUTED: m->muted = v != 0; m->route(); return true;
      case EUI_MEDIA_COVER: m->cover = v != 0; m->update(); viewTouched(m->id); return true;
      default: return false;
    }
  }

  bool setStr(Node &n, int prop, const QString &s) override {
    EuiPlayer *m = playerOf(n);
    if (!m) return false;
    switch (prop) {
      case EUI_MEDIA_SOURCE: m->open(s); return true;
      case EUI_MEDIA_LANGUAGES: {   // "audio text"
        m->wantAudio = s.section(' ', 0, 0);
        m->wantText = s.section(' ', 1, 1);
        if (m->ready) m->chooseTracks();
        return true;
      }
      case EUI_MEDIA_TRACK: {   // "audio 2", "text 1", "text off"
        QString kind = s.section(' ', 0, 0), id = s.section(' ', 1, 1);
        if (kind == "audio") m->player->setActiveAudioTrack(id.toInt());
        else if (kind == "text") m->player->setActiveSubtitleTrack(id == "off" ? -1 : id.toInt());
        else if (kind == "video") m->player->setActiveVideoTrack(id.toInt());
        if (kind == "text" && id == "off") {
          m->cues.clear();
          m->tell("cues");
        }
        return true;
      }
      default: return false;
    }
  }

  bool getF64(Node &n, int prop, double &out) override {
    EuiPlayer *m = playerOf(n);
    if (!m) return false;
    switch (prop) {
      case EUI_MEDIA_POSITION: out = m->player->position() / 1000.0; return true;
      case EUI_MEDIA_DURATION: out = m->player->duration() / 1000.0; return true;
      case EUI_MEDIA_WAITING: {
        auto s = m->player->mediaStatus();
        out = s == QMediaPlayer::LoadingMedia || s == QMediaPlayer::BufferingMedia || s == QMediaPlayer::StalledMedia ? 1 : 0;
        return true;
      }
      case EUI_MEDIA_VIDEO_WIDTH: out = m->sink ? m->sink->videoSize().width() : 0; return true;
      case EUI_MEDIA_VIDEO_HEIGHT: out = m->sink ? m->sink->videoSize().height() : 0; return true;
      default: return false;
    }
  }

  void free(Node &n) override {
    if (EuiPlayer *m = playerOf(n)) m->letGo();
  }

  // the tracks, a line each: "kind\tid\tlanguage\tlabel\tformat\tactive", kind audio, video or text
  QString tracks(Node &n) override {
    QString out;
    if (EuiPlayer *m = playerOf(n)) {
      auto list = [&](const char *kind, const QList<QMediaMetaData> &tracks, int active) {
        for (int i = 0; i < tracks.size(); i++)
          out += QString("%1\t%2\t%3\t%4\t%5\t%6\n").arg(kind).arg(i).arg(languageOf(tracks[i]))
                     .arg(tracks[i].stringValue(QMediaMetaData::Title).replace('\t', ' ')).arg(describe(tracks[i]))
                     .arg(i == active ? 1 : 0);
      };
      list("audio", m->player->audioTracks(), m->player->activeAudioTrack());
      list("video", m->player->videoTracks(), m->player->activeVideoTrack());
      list("text", m->player->subtitleTracks(), m->player->activeSubtitleTrack());
    }
    return out;
  }

  // field 0 the subtitles' words now, 1 the last failure, 2 the audio's codec, 3 the video's
  QString info(Node &n, int field) override {
    EuiPlayer *m = playerOf(n);
    if (!m) return QString();
    if (field == 0) return m->cues;
    if (field == 1) return m->failure;
    if (field != 2 && field != 3) return QString();
    QVariant c = m->player->metaData().value(field == 2 ? QMediaMetaData::AudioCodec : QMediaMetaData::VideoCodec);
    if (!c.isValid()) return QString();
    return codecName(c, field == 2);
  }

  QImage frame(Node &n, bool &cover) override {
    EuiPlayer *m = playerOf(n);
    cover = m && m->cover;
    return m ? m->frame : QImage();
  }
};

}  // namespace
}  // namespace eui

namespace eui {
void mediaEnded();
}

using namespace eui;

extern "C" {

// the players installed in the tree, before any is made (everyui.render.QtMultimedia, as the program finds it), and let
// go of as the layer ends, before the windows and the application (`mediaEnded`)
void eui_media_install() {
  static QtMultimedia installed;
  media = &installed;
  onQuit(mediaEnded);
}

// whether a player plays a sound or a video of `type` (a content type, its parameters aside): its container is one Qt
// Multimedia's backend (FFmpeg) decodes, and so is one of the codecs a file of that type is made with (an MP4's H.264
// or H.265 or AV1, a WebM's VP8, VP9 or AV1, an M4A's AAC...), by what the build's own FFmpeg says it decodes
// (QMediaFormat): a build whose FFmpeg has no H.264 or AAC says so. HLS is read by FFmpeg's own reader, its segments
// H.264 and AAC. 1 or 0.
int32_t eui_media_plays(const char *type) {
  backendReady();
  using F = QMediaFormat;
  const QString t = QString::fromUtf8(type).section(';', 0, 0).trimmed().toLower();
  F::FileFormat file = F::UnspecifiedFormat;
  QList<F::VideoCodec> video;
  QList<F::AudioCodec> audio;
  if (t == "video/mp4" || t == "video/x-m4v" || t == "application/vnd.apple.mpegurl" || t == "application/x-mpegurl") {
    file = F::MPEG4;
    video = {F::VideoCodec::H264, F::VideoCodec::H265, F::VideoCodec::AV1};
  } else if (t == "video/quicktime") {
    file = F::QuickTime;
    video = {F::VideoCodec::H264, F::VideoCodec::H265};
  } else if (t == "video/webm") {
    file = F::WebM;
    video = {F::VideoCodec::VP8, F::VideoCodec::VP9, F::VideoCodec::AV1};
  } else if (t == "video/x-matroska") {
    file = F::Matroska;
    video = {F::VideoCodec::H264, F::VideoCodec::VP9, F::VideoCodec::VP8, F::VideoCodec::AV1};
  } else if (t == "video/ogg") {
    file = F::Ogg;
    video = {F::VideoCodec::Theora};
  } else if (t == "audio/mp4" || t == "audio/x-m4a" || t == "audio/aac") {
    file = t == "audio/aac" ? F::AAC : F::Mpeg4Audio;
    audio = {F::AudioCodec::AAC};
  } else if (t == "audio/mpeg" || t == "audio/mp3") {
    file = F::MP3;
    audio = {F::AudioCodec::MP3};
  } else if (t == "audio/ogg" || t == "audio/opus") {
    file = F::Ogg;
    audio = {F::AudioCodec::Vorbis, F::AudioCodec::Opus};
  } else if (t == "audio/webm") {
    file = F::WebM;
    audio = {F::AudioCodec::Opus, F::AudioCodec::Vorbis};
  } else if (t == "audio/flac" || t == "audio/x-flac") {
    file = F::FLAC;
    audio = {F::AudioCodec::FLAC};
  } else if (t == "audio/wav" || t == "audio/x-wav" || t == "audio/wave") {
    file = F::Wave;
  } else {
    return 0;
  }
  F any;
  if (!any.supportedFileFormats(F::Decode).contains(file)) return 0;
  F of(file);
  auto decodes = [&](auto have, const auto &wanted) {
    if (wanted.isEmpty()) return true;
    for (const auto &c : wanted)
      if (have.contains(c)) return true;
    return false;
  };
  const bool plays = decodes(of.supportedVideoCodecs(F::Decode), video) && decodes(of.supportedAudioCodecs(F::Decode), audio);
  return plays ? 1 : 0;
}

}  // extern "C"

// ---- voice audio: 16-bit mono PCM to and from the system's default devices (QAudioSource, QAudioSink) ------------

#include <QAudioDevice>
#include <QAudioFormat>
#include <QAudioSink>
#include <QAudioSource>
#include <QMediaDevices>
#include <QTimer>
#include <QLibraryInfo>
#include <QThread>
#include <QVersionNumber>
#include <atomic>
#include <dlfcn.h>
#include <thread>

namespace eui {
namespace {

QAudioFormat mono(int rate) {
  QAudioFormat f;
  f.setSampleRate(rate);
  f.setChannelCount(1);
  f.setSampleFormat(QAudioFormat::Int16);
  return f;
}

// a capture: what the microphone gave, held until the program reads it (EUI_SOUND: a its number, b frames waiting)
struct Capture {
  QAudioSource *source = nullptr;
  QIODevice *device = nullptr;
  QByteArray held;
};

// an output: what the program wrote, fed to the device as it has room; EUI_SOUND every 20 ms while it plays, a its
// number and b the frames played since it opened or was flushed
struct Output {
  QAudioSink *sink = nullptr;
  QIODevice *device = nullptr;
  QByteArray pending;
  QTimer *timer = nullptr;
  qint64 base = 0;   // the device's microseconds at the last flush
  int rate = 0;
};

QHash<uint64_t, Capture *> captures;
QHash<uint64_t, Output *> outputs;
uint64_t lastAudio = 0;

}  // namespace

// ---- what the system records from and plays to, asked off the drawing thread ----------------------------------------
// Qt Multimedia's first question of its devices makes its backend: FFmpeg's, made, asks every hardware decoder the
// machine has (CUDA, VA-API, VDPAU, Vulkan), 0.6 to 1.8 s, and the program's first `capturable` or `playable` held the
// drawing thread all that while (Voidcraft's launch). The backend is made on a thread of its own now (`askDevices`):
// from Qt 6.5 it is made under a lock and is an object of its own, which is then handed to the application's thread, as
// though it had been made there; the devices are then asked on the drawing thread, a few milliseconds once the backend
// is there, on a turn of its own. Before Qt 6.5 (no lock), the whole of it on the drawing thread, but on a turn of its
// own. It is made once a question has been asked and the program has said it may be (`eui_audio_prepare`: the first
// window drawn, and the web engine, where the build has one, started), holding `gpuStarting` while it asks the decoders:
// started beside the window's first GPU work or the web engine's, the Vulkan loader was started from two threads at
// once and crashed. Until the devices are known, a question is answered 1: a build with everyui-qt-media records and
// plays (a capture finds out whether a microphone is there, and ends as unavailable where none is; a sound played where
// nothing plays is over at once).
std::atomic<int> heardIn{-1}, heardOut{-1};
bool devicesAsked = false, devicesWanted = false, devicesMayStart = false;
std::thread *devicesMaker = nullptr;

void devicesHeard() {
  heardOut = QMediaDevices::defaultAudioOutput().isNull() ? 0 : 1;
  heardIn = QMediaDevices::defaultAudioInput().isNull() ? 0 : 1;
}

void devicesLetGo() {
  if (!devicesMaker) return;
  devicesMaker->join();
  delete devicesMaker;
  devicesMaker = nullptr;
}

// the backend's thread done before the drawing thread makes anything of Qt Multimedia's (a player, a microphone's or the
// speakers' stream) or asks what it decodes: that thread hands the backend to this one (`moveToThread`), which must not
// run while this thread uses the backend and makes objects beside it (its children and posted events moved meanwhile).
// Nothing to wait for once it is done, the rest of the backend's own making where it is not. (The maker is the drawing
// thread's to wait for: another thread asking what plays, `Platform.canPlay` off it, waits for nothing, as before.)
void backendReady() {
  if (app && QThread::currentThread() == app->thread()) devicesLetGo();
}

void askDevices() {
  devicesWanted = true;
  if (devicesAsked || !devicesMayStart || !app) return;
  devicesAsked = true;
  if (QLibraryInfo::version() < QVersionNumber(6, 5)) {
    QTimer::singleShot(0, app, [] { devicesHeard(); });
    return;
  }
  onQuit(devicesLetGo);   // (before the application ends: its end lets the backend go)
  QThread *drawing = app->thread();
  devicesMaker = new std::thread([drawing] {
    // the backend made (and the formats it decodes with it, which `eui_media_plays` asks for), then handed to the
    // application's thread: QPlatformMediaIntegration::instance(), a QObject from Qt 6.5
    {
      std::lock_guard<std::mutex> one(gpuStarting());
      QMediaFormat().supportedFileFormats(QMediaFormat::Decode);
    }
    // (found in Qt Multimedia itself: on the JVM it is loaded where its symbols are not global)
    using Instance = QObject *(*)();
    Instance made = nullptr;
    Dl_info multimedia;
    if (dladdr(reinterpret_cast<void *>(&QMediaDevices::defaultAudioInput), &multimedia) && multimedia.dli_fname)
      if (void *lib = dlopen(multimedia.dli_fname, RTLD_LAZY | RTLD_NOLOAD)) {
        made = reinterpret_cast<Instance>(dlsym(lib, "_ZN25QPlatformMediaIntegration8instanceEv"));
        dlclose(lib);
      }
    if (made)
      if (QObject *backend = made(); backend && backend->thread() == QThread::currentThread()) backend->moveToThread(drawing);
    QMetaObject::invokeMethod(app, [] { devicesHeard(); }, Qt::QueuedConnection);
  });
}

// what the players play and the voice audio let go, the layer ending: every player's, stopped, then every capture and
// output closed
void mediaEnded() {
  for (EuiPlayer *p : QList<EuiPlayer *>(players.values())) p->letGo();
  for (Capture *c : captures) {
    c->source->stop();
    delete c->source;
    delete c;
  }
  captures.clear();
  for (Output *o : outputs) {
    o->sink->stop();
    delete o->sink;
    delete o;
  }
  outputs.clear();
}
}  // namespace eui

using namespace eui;

extern "C" {

// whether the system records and plays, never waiting on Qt Multimedia: its answers once they are in, 1 until then
// (`askDevices`)
int32_t eui_audio_capturable() {
  askDevices();
  return heardIn >= 0 ? heardIn.load() : 1;
}
int32_t eui_audio_playable() {
  askDevices();
  return heardOut >= 0 ? heardOut.load() : 1;
}
int32_t eui_audio_known() { return heardIn >= 0 ? 1 : 0; }
// the backend may be made from now (the first window drawn, the web engine started): at once where it has been asked for
void eui_audio_prepare() {
  devicesMayStart = true;
  if (devicesWanted) askDevices();
}

// the default microphone at `rate` (or the nearest it takes): its number, and the rate it runs at; 0 where none opens
uint64_t eui_audio_in(int32_t rate, int32_t *opened) {
  backendReady();
  QAudioDevice in = QMediaDevices::defaultAudioInput();
  if (in.isNull()) return 0;
  QAudioFormat f = mono(rate);
  if (!in.isFormatSupported(f)) f = mono(in.preferredFormat().sampleRate());
  auto *c = new Capture;
  c->source = new QAudioSource(in, f, app);
  c->device = c->source->start();
  if (!c->device) {
    delete c->source;
    delete c;
    return 0;
  }
  uint64_t id = ++lastAudio;
  captures[id] = c;
  QObject::connect(c->device, &QIODevice::readyRead, c->source, [id, c] {
    c->held += c->device->readAll();
    emitEvent(0, EUI_SOUND, double(id), double(c->held.size() / 2));
  });
  *opened = f.sampleRate();
  return id;
}

// up to `capacity` frames of capture `id`, as they came: how many
int32_t eui_audio_read(uint64_t id, int16_t *out, int32_t capacity) {
  Capture *c = captures.value(id);
  if (!c) return 0;
  int frames = std::min<int>(capacity, int(c->held.size() / 2));
  memcpy(out, c->held.constData(), size_t(frames) * 2);
  c->held.remove(0, frames * 2);
  return frames;
}

void eui_audio_in_stop(uint64_t id) {
  if (Capture *c = captures.take(id)) {
    c->source->stop();
    c->source->deleteLater();
    delete c;
  }
}

// an output to the default speakers at `rate`: its number, 0 where none opens
uint64_t eui_audio_out(int32_t rate) {
  backendReady();
  QAudioDevice out = QMediaDevices::defaultAudioOutput();
  if (out.isNull()) return 0;
  auto *o = new Output;
  o->rate = rate;
  o->sink = new QAudioSink(out, mono(rate), app);
  o->sink->setBufferSize(rate / 5 * 2);
  o->device = o->sink->start();
  if (!o->device) {
    delete o->sink;
    delete o;
    return 0;
  }
  uint64_t id = ++lastAudio;
  outputs[id] = o;
  o->timer = new QTimer(o->sink);
  o->timer->setInterval(20);
  QObject::connect(o->timer, &QTimer::timeout, o->sink, [id, o] {
    if (!o->pending.isEmpty()) {
      qint64 room = std::min<qint64>(o->sink->bytesFree(), o->pending.size()) & ~qint64(1);
      if (room > 0) o->pending.remove(0, o->device->write(o->pending.constData(), room));
    }
    double played = double(o->sink->processedUSecs() - o->base) * o->rate / 1e6
                    - double(o->sink->bufferSize() - o->sink->bytesFree()) / 2;
    emitEvent(0, EUI_SOUND, double(id), std::max(0.0, played));
  });
  o->timer->start();
  return id;
}

void eui_audio_write(uint64_t id, const int16_t *samples, int32_t frames, double volume) {
  Output *o = outputs.value(id);
  if (!o) return;
  QByteArray block(reinterpret_cast<const char *>(samples), qsizetype(frames) * 2);
  auto *s = reinterpret_cast<int16_t *>(block.data());
  for (int i = 0; i < frames; i++) s[i] = int16_t(std::clamp(int(s[i] * volume), -32768, 32767));
  o->pending += block;
}

// silenced at once, everything queued dropped, its count of frames played begun again
void eui_audio_flush(uint64_t id) {
  Output *o = outputs.value(id);
  if (!o) return;
  o->pending.clear();
  o->sink->reset();
  o->device = o->sink->start();
  o->base = o->sink->processedUSecs();
}

void eui_audio_close(uint64_t id) {
  if (Output *o = outputs.take(id)) {
    o->sink->stop();
    o->sink->deleteLater();
    delete o;
  }
}

}  // extern "C"
