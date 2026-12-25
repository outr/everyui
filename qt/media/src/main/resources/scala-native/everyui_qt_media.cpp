// everyui-qt-media, the Qt backend's players and voice audio over Qt Multimedia, which an app without them leaves out
// (eui_media_install, called as the program finds them, puts them in the tree).
//
// A video or a sound (EUI_VIDEO, EUI_AUDIO): Qt Multimedia's QMediaPlayer (FFmpeg underneath: HLS, files, every
// common codec) with its audio, video and subtitle tracks; a video's frames drawn by the node's own widget, fitted or
// covering its box, and the subtitles' words handed to the program, which draws them itself (EUI_MEDIA "cues").

#include "everyui_qt.h"
#include "everyui_qt_view.h"

#include <QAudioOutput>
#include <QCoreApplication>
#include <QFile>
#include <QMediaFormat>
#include <QMediaMetaData>
#include <QMediaPlayer>
#include <QPainter>
#include <QSet>
#include <QVideoFrame>
#include <QVideoSink>
#include <algorithm>
#include <cstring>
#include <dlfcn.h>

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
        // (Qt Multimedia empties the sink as a video ends, which left its box blank: its last picture stays instead, as a
        // browser's, Android's and JavaFX's does, until another source is opened, none is, or the player is let go:
        // `open` and `letGo` clear it themselves. Pictures come from its thread, so one of the source before may still be on
        // its way as another is opened: none is taken until that one is ready, which is before its first)
        if (!ready) return;
        QImage shown = f.toImage();
        if (shown.isNull()) return;
        frame = shown;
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
    // a looping video paused as it came round: Qt Multimedia's FFmpeg player hears of the loop after the pause and starts
    // its position's timer again, 20 times a second, for as long as it rests (Qt 6.12.1, `onLoopChanged`). The loop tells
    // a new position first, so it is paused again once that is done, which stops the timer and changes nothing else
    QObject::connect(player, &QMediaPlayer::positionChanged, this, [this] {
      if (!wanted && player->playbackState() == QMediaPlayer::PausedState)
        QMetaObject::invokeMethod(this, [this] {
          if (player && !wanted && player->playbackState() == QMediaPlayer::PausedState) player->pause();
        }, Qt::QueuedConnection);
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

// FFmpeg's names of the codecs `eui_media_plays` asks for (`avcodec_descriptor_get_by_name`)
const char *ffmpegName(QMediaFormat::VideoCodec c) {
  switch (c) {
    case QMediaFormat::VideoCodec::H264: return "h264";
    case QMediaFormat::VideoCodec::H265: return "hevc";
    case QMediaFormat::VideoCodec::VP8: return "vp8";
    case QMediaFormat::VideoCodec::VP9: return "vp9";
    case QMediaFormat::VideoCodec::AV1: return "av1";
    case QMediaFormat::VideoCodec::Theora: return "theora";
    default: return "";
  }
}
const char *ffmpegName(QMediaFormat::AudioCodec c) {
  switch (c) {
    case QMediaFormat::AudioCodec::AAC: return "aac";
    case QMediaFormat::AudioCodec::MP3: return "mp3";
    case QMediaFormat::AudioCodec::Vorbis: return "vorbis";
    case QMediaFormat::AudioCodec::Opus: return "opus";
    case QMediaFormat::AudioCodec::FLAC: return "flac";
    case QMediaFormat::AudioCodec::Wave: return "pcm_s16le";
    default: return "";
  }
}

// What the FFmpeg under Qt Multimedia's players reads and decodes, asked of that very FFmpeg: its functions found
// through Qt's plugin for it (libffmpegmediaplugin, already loaded where the players play through it), whose own
// libraries they are, so nothing links FFmpeg here and no other FFmpeg in the program is asked in its place. `known`
// where they were all found; held for the one question.
class Decoding {
public:
  Decoding() {
#ifdef __APPLE__
    const QString file = "/multimedia/libffmpegmediaplugin.dylib";
#else
    const QString file = "/multimedia/libffmpegmediaplugin.so";
#endif
    for (const QString &dir : QCoreApplication::libraryPaths())
      if ((plugin = dlopen(QFile::encodeName(dir + file).constData(), RTLD_LAZY | RTLD_NOLOAD))) break;
    if (!plugin) return;
    find(reader, "av_find_input_format");
    find(described, "avcodec_descriptor_get_by_name");
    find(next, "av_codec_iterate");
    find(isDecoder, "av_codec_is_decoder");
  }
  ~Decoding() {
    if (plugin) dlclose(plugin);
  }
  Decoding(const Decoding &) = delete;
  Decoding &operator=(const Decoding &) = delete;

  bool known() const { return reader && described && next && isDecoder; }

  // whether a container is read, by FFmpeg's short name of it
  bool reads(const char *container) const { return reader(container) != nullptr; }

  // whether a codec is decoded by a decoder that decodes by itself, as Qt picks one: not an experimental one, and none
  // of a graphics card's (NVIDIA's, Intel's...), there in the build whatever the machine has. FFmpeg's own "av1" is one
  // of the latter in all but name: it reads the stream and leaves the pictures to the card
  bool decodes(const char *codec) const {
    const int *id = described(codec);   // (an AVCodecDescriptor, its codec's id first)
    if (!id) return false;
    void *at = nullptr;
    while (const Codec *c = next(&at))
      if (c->id == *id && isDecoder(c) && !(c->capabilities & (experimental | hardware | hybrid)) && strcmp(c->name, "av1"))
        return true;
    return false;
  }

private:
  // an AVCodec's first fields, the same in every FFmpeg Qt has played through (4 to 9), and AV_CODEC_CAP_EXPERIMENTAL,
  // _HARDWARE and _HYBRID
  struct Codec {
    const char *name;
    const char *longName;
    int type;
    int id;
    int capabilities;
  };
  static constexpr int experimental = 1 << 9, hardware = 1 << 18, hybrid = 1 << 19;

  template <typename T> void find(T &f, const char *name) { f = reinterpret_cast<T>(dlsym(plugin, name)); }

  void *plugin = nullptr;
  const void *(*reader)(const char *) = nullptr;
  const int *(*described)(const char *) = nullptr;
  const Codec *(*next)(void **) = nullptr;
  int (*isDecoder)(const Codec *) = nullptr;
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
// Multimedia's backend reads, and one of the codecs a file of that type is made with (an MP4's H.264 or H.265 or AV1, a
// WebM's VP8, VP9 or AV1, an M4A's AAC...) is one it decodes: a build without H.264 or H.265 says so of an MP4. HLS is
// read by FFmpeg's own reader, its segments H.264 and AAC. 1 or 0.
//
// Asked of the FFmpeg the players play through (`Decoding`), not of QMediaFormat, whose decodable formats under Qt's
// FFmpeg backend are those it can write ("we can decode what we can encode", qffmpegmediaformatinfo.cpp): the FFmpeg in
// Qt's binaries has no encoder of MP3, Vorbis, Opus or Theora, so MP3 and Ogg were told no, though they play whole, and
// of H.264, VP8 and VP9 only the graphics card's (NVENC, VA-API), so an MP4 or a WebM hung on the machine's card.
// QMediaFormat answers where that FFmpeg is not to be asked: Qt Multimedia's other backends (GStreamer's, by what it
// decodes), and an FFmpeg built into Qt's plugin with its functions hidden.
int32_t eui_media_plays(const char *type) {
  backendReady();
  using F = QMediaFormat;
  const QString t = QString::fromUtf8(type).section(';', 0, 0).trimmed().toLower();
  F::FileFormat file = F::UnspecifiedFormat;
  QList<const char *> readers;   // FFmpeg's names of what reads the container, every one of them needed
  QList<F::VideoCodec> video;
  QList<F::AudioCodec> audio;
  if (t == "video/mp4" || t == "video/x-m4v" || t == "application/vnd.apple.mpegurl" || t == "application/x-mpegurl") {
    file = F::MPEG4;
    readers = t.startsWith("video/") ? QList<const char *>{"mov"} : QList<const char *>{"hls", "mpegts", "mov"};
    video = {F::VideoCodec::H264, F::VideoCodec::H265, F::VideoCodec::AV1};
  } else if (t == "video/quicktime") {
    file = F::QuickTime;
    readers = {"mov"};
    video = {F::VideoCodec::H264, F::VideoCodec::H265};
  } else if (t == "video/webm") {
    file = F::WebM;
    readers = {"webm"};
    video = {F::VideoCodec::VP8, F::VideoCodec::VP9, F::VideoCodec::AV1};
  } else if (t == "video/x-matroska") {
    file = F::Matroska;
    readers = {"matroska"};
    video = {F::VideoCodec::H264, F::VideoCodec::VP9, F::VideoCodec::VP8, F::VideoCodec::AV1};
  } else if (t == "video/ogg") {
    file = F::Ogg;
    readers = {"ogg"};
    video = {F::VideoCodec::Theora};
  } else if (t == "audio/mp4" || t == "audio/x-m4a" || t == "audio/aac") {
    file = t == "audio/aac" ? F::AAC : F::Mpeg4Audio;
    readers = {t == "audio/aac" ? "aac" : "mov"};
    audio = {F::AudioCodec::AAC};
  } else if (t == "audio/mpeg" || t == "audio/mp3") {
    file = F::MP3;
    readers = {"mp3"};
    audio = {F::AudioCodec::MP3};
  } else if (t == "audio/ogg" || t == "audio/opus") {
    file = F::Ogg;
    readers = {"ogg"};
    audio = {F::AudioCodec::Vorbis, F::AudioCodec::Opus};
  } else if (t == "audio/webm") {
    file = F::WebM;
    readers = {"webm"};
    audio = {F::AudioCodec::Opus, F::AudioCodec::Vorbis};
  } else if (t == "audio/flac" || t == "audio/x-flac") {
    file = F::FLAC;
    readers = {"flac"};
    audio = {F::AudioCodec::FLAC};
  } else if (t == "audio/wav" || t == "audio/x-wav" || t == "audio/wave") {
    file = F::Wave;
    readers = {"wav"};
    audio = {F::AudioCodec::Wave};
  } else {
    return 0;
  }
  // (asked first either way: the backend is made by it, and Qt's plugin of it loaded)
  const bool listed = F().supportedFileFormats(F::Decode).contains(file);
  auto any = [](const auto &wanted, auto decodes) {
    return wanted.isEmpty() || std::any_of(wanted.begin(), wanted.end(), decodes);
  };
  if (const Decoding ffmpeg; ffmpeg.known()) {
    for (const char *r : readers)
      if (!ffmpeg.reads(r)) return 0;
    return any(video, [&](F::VideoCodec c) { return ffmpeg.decodes(ffmpegName(c)); }) &&
        any(audio, [&](F::AudioCodec c) { return ffmpeg.decodes(ffmpegName(c)); }) ? 1 : 0;
  }
  if (!listed) return 0;
  F of(file);
  const QList<F::VideoCodec> videos = of.supportedVideoCodecs(F::Decode);
  const QList<F::AudioCodec> audios = of.supportedAudioCodecs(F::Decode);
  // (a WAV by its container alone, as a backend may name its plain samples or not)
  return any(video, [&](F::VideoCodec c) { return videos.contains(c); }) &&
      (file == F::Wave || any(audio, [&](F::AudioCodec c) { return audios.contains(c); })) ? 1 : 0;
}

}  // extern "C"

// ==== echo cancelling ==== (to the line that ends it, a program of its own takes it: tools/qt-echo)
// Linux with PipeWire: the default microphone, what the speakers play taken out of it.
//
// PipeWire's own canceller, its echo-cancel module over WebRTC's audio processing (libpipewire-module-echo-cancel and its
// aec/libspa-aec-webrtc), loaded into this process and in its monitor mode: it records the default microphone, hears
// what the default speakers play from their monitor, and gives the one without the other, which is recorded here. Its
// streams are this process's: they end with it however it ends, and nothing is written to the system's settings.
//
// What it gives is offered as a stream (`Stream/Output/Audio`, connected to nothing by itself), not as the
// `Audio/Source` it is by default: a source would be listed beside the microphones, and would become the default one
// where the only microphone is unplugged; a stream is never a choice of the session manager's. The monitor is read by
// the module alone, inside it, and goes nowhere from there. Neither the canceller's streams' volumes nor their targets
// are kept by the session manager (state.restore-*), nor is a target of an earlier run given back to them: they follow
// the default devices.
//
// libpipewire is opened as it is first asked for, so nothing links it and a system without it has no canceller. The
// little of its ABI used is declared here (`pw`), the same since 0.3.50 and kept by its version numbers: no header of its
// is needed to build.

#include <algorithm>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <type_traits>
#include <utility>
#include <vector>
#if defined(__linux__)
#include <dlfcn.h>
#include <unistd.h>
#endif

namespace eui {
namespace {

#if defined(__linux__)

namespace pw {
struct Hook {   // spa_hook
  void *next, *previous;
  const void *functions;
  void *data;
  void (*removed)(Hook *);
  void *own;
};
struct Interface {   // spa_interface: what every proxy begins with
  const char *type;
  uint32_t version;
  const void *methods;
  void *data;
};
struct Chunk { uint32_t offset, size; int32_t stride, flags; };
struct Data { uint32_t type, flags; int64_t fd; uint32_t mapoffset, maxsize; void *data; Chunk *chunk; };
struct Buffer { uint32_t metas, count; void *meta; Data *datas; };
struct Held { Buffer *buffer; };   // pw_buffer, its first field
struct DictItem { const char *key, *value; };
struct Dict { uint32_t flags, count; const DictItem *items; };

struct StreamEvents {   // pw_stream_events, version 2
  uint32_t version = 2;
  void (*destroy)(void *) = nullptr;
  void (*state)(void *, int old, int now, const char *error) = nullptr;
  void (*control)(void *, uint32_t, const void *) = nullptr;
  void (*io)(void *, uint32_t, void *, uint32_t) = nullptr;
  void (*param)(void *, uint32_t, const void *) = nullptr;
  void (*added)(void *, Held *) = nullptr;
  void (*removed)(void *, Held *) = nullptr;
  void (*process)(void *) = nullptr;
  void (*drained)(void *) = nullptr;
  void (*command)(void *, const void *) = nullptr;
  void (*trigger)(void *) = nullptr;
};
struct CoreEvents {   // pw_core_events, version 0
  uint32_t version = 0;
  void (*info)(void *, const void *) = nullptr;
  void (*done)(void *, uint32_t id, int seq) = nullptr;
  void (*ping)(void *, uint32_t, int) = nullptr;
  void (*error)(void *, uint32_t id, int seq, int result, const char *) = nullptr;
  void (*unused[4])(void *) = {};
};
struct CoreMethods {   // pw_core_methods, as far as it is called
  uint32_t version;
  int (*listen)(void *, Hook *, const CoreEvents *, void *);
  int (*hello)(void *, uint32_t);
  int (*sync)(void *, uint32_t id, int seq);
  int (*pong)(void *, uint32_t, int);
  int (*error)(void *, uint32_t, int, int, const char *);
  Interface *(*registry)(void *, uint32_t version, size_t extra);
};
struct RegistryEvents {   // pw_registry_events, version 0
  uint32_t version = 0;
  void (*global)(void *, uint32_t id, uint32_t permissions, const char *type, uint32_t version, const Dict *) = nullptr;
  void (*gone)(void *, uint32_t id) = nullptr;
};
struct RegistryMethods {
  uint32_t version;
  int (*listen)(void *, Hook *, const RegistryEvents *, void *);
};
}  // namespace pw

// libpipewire's functions, found once; `ok` where it is here with the canceller and its WebRTC plugin
struct PipeWire {
  static const PipeWire &get() {
    static const PipeWire one;
    return one;
  }
  bool ok = false;

  void *(*loopNew)(const char *, const pw::Dict *) = nullptr;
  void *(*loopOf)(void *) = nullptr;
  int (*loopStart)(void *) = nullptr;
  void (*loopStop)(void *) = nullptr;
  void (*loopEnd)(void *) = nullptr;
  void (*lock)(void *) = nullptr;
  void (*unlock)(void *) = nullptr;
  int (*wait)(void *, int seconds) = nullptr;
  void (*signal)(void *, bool) = nullptr;
  void *(*contextNew)(void *, void *properties, size_t) = nullptr;
  void (*contextEnd)(void *) = nullptr;
  pw::Interface *(*connect)(void *, void *properties, size_t) = nullptr;
  void *(*module)(void *, const char *, const char *, void *properties) = nullptr;
  void *(*properties)(const char *) = nullptr;
  void *(*streamNew)(pw::Interface *, const char *, void *properties) = nullptr;
  void (*streamEnd)(void *) = nullptr;
  void (*proxyEnd)(void *) = nullptr;
  void (*streamListen)(void *, pw::Hook *, const pw::StreamEvents *, void *) = nullptr;
  int (*streamConnect)(void *, int direction, uint32_t target, uint32_t flags, const void **, uint32_t) = nullptr;
  pw::Held *(*take)(void *) = nullptr;
  int (*give)(void *, pw::Held *) = nullptr;

 private:
  PipeWire() {
    void *lib = dlopen("libpipewire-0.3.so.0", RTLD_LAZY | RTLD_LOCAL);
    if (!lib) return;
    bool all = true;
    auto find = [&](auto &f, const char *name) {
      f = reinterpret_cast<std::remove_reference_t<decltype(f)>>(dlsym(lib, name));
      if (!f) all = false;
    };
    void (*init)(int *, char ***) = nullptr;
    void *(*load)(const char *, const char *, const pw::Dict *, uint32_t, const void *) = nullptr;
    int (*unload)(void *) = nullptr;
    find(init, "pw_init");
    find(load, "pw_load_spa_handle");
    find(unload, "pw_unload_spa_handle");
    find(loopNew, "pw_thread_loop_new");
    find(loopOf, "pw_thread_loop_get_loop");
    find(loopStart, "pw_thread_loop_start");
    find(loopStop, "pw_thread_loop_stop");
    find(loopEnd, "pw_thread_loop_destroy");
    find(lock, "pw_thread_loop_lock");
    find(unlock, "pw_thread_loop_unlock");
    find(wait, "pw_thread_loop_timed_wait");
    find(signal, "pw_thread_loop_signal");
    find(contextNew, "pw_context_new");
    find(contextEnd, "pw_context_destroy");
    find(connect, "pw_context_connect");
    find(module, "pw_context_load_module");
    find(properties, "pw_properties_new_string");
    find(streamNew, "pw_stream_new");
    find(streamEnd, "pw_stream_destroy");
    find(proxyEnd, "pw_proxy_destroy");
    find(streamListen, "pw_stream_add_listener");
    find(streamConnect, "pw_stream_connect");
    find(take, "pw_stream_dequeue_buffer");
    find(give, "pw_stream_queue_buffer");
    if (!all) return;
    init(nullptr, nullptr);
    if (!canceller(reinterpret_cast<void *>(init))) return;
    void *webrtc = load("aec/libspa-aec-webrtc", "audio.aec", nullptr, 0, nullptr);
    if (!webrtc) return;
    unload(webrtc);
    ok = true;
  }

  // whether the module is where libpipewire looks for its modules: $PIPEWIRE_MODULE_DIR, or pipewire-0.3 beside it
  static bool canceller(void *inside) {
    std::string dirs;
    if (const char *set = getenv("PIPEWIRE_MODULE_DIR")) {
      dirs = set;
    } else {
      Dl_info at;
      if (!dladdr(inside, &at) || !at.dli_fname) return false;
      std::unique_ptr<char, void (*)(void *)> file(realpath(at.dli_fname, nullptr), free);
      dirs = file ? file.get() : at.dli_fname;
      dirs = dirs.substr(0, dirs.rfind('/')) + "/pipewire-0.3";
    }
    for (size_t from = 0; from <= dirs.size();) {
      const size_t to = std::min(dirs.find(':', from), dirs.size());
      if (access((dirs.substr(from, to - from) + "/libpipewire-module-echo-cancel.so").c_str(), R_OK) == 0) return true;
      from = to + 1;
    }
    return false;
  }
};

// a canceller at work, and the recording of what it gives: 16-bit mono at the rate asked for. `heard` is told on a
// thread of its own that there is more to `take`.
class Echo {
 public:
  // whether an echo can be cancelled here now: PipeWire with the module and its plugin, and the system's sound its own
  // (it has a microphone: beside a PulseAudio it serves the cameras and the screens, and has none).
  // Asked of the sound server, a few milliseconds.
  static bool possible() {
    if (!PipeWire::get().ok) return false;
    Echo asked([] {});
    return asked.devices();
  }

  // null where it cannot be had: nothing of it is left then
  static std::unique_ptr<Echo> open(int rate, std::function<void()> heard) {
    if (!PipeWire::get().ok) return nullptr;
    std::unique_ptr<Echo> e(new Echo(std::move(heard)));
    if (!e->devices() || !e->record(rate)) return nullptr;
    return e;
  }

  ~Echo() {
    if (!loop) return;
    p.loopStop(loop);
    if (stream) p.streamEnd(stream);
    if (links) p.proxyEnd(links);
    if (context) p.contextEnd(context);   // (its connections, and the module with its streams, with it)
    p.loopEnd(loop);
  }
  Echo(const Echo &) = delete;
  Echo &operator=(const Echo &) = delete;

  // what has been heard since it was last asked, moved out
  std::vector<int16_t> take() {
    std::lock_guard<std::mutex> one(guard);
    return std::exchange(waiting, {});
  }
  // the milliseconds since it last heard the canceller (since it opened, until it does); long ago while it is given in
  // pieces (`process`)
  int64_t quiet() const { return inPieces ? 60000 : now() - last.load(); }
  // whether the sound server has gone: this one hears nothing more, and another may be opened
  bool gone() const { return lost; }

 private:
  explicit Echo(std::function<void()> f) : heard(std::move(f)) {
    last = now();
    loop = p.loopNew("everyui-echo", nullptr);
    if (!loop) return;
    context = p.contextNew(p.loopOf(loop), nullptr, 0);
    if (!context || p.loopStart(loop) < 0) return;
    p.lock(loop);
    core = p.connect(context, nullptr, 0);
    if (core) {
      coreEvents.done = [](void *d, uint32_t, int seq) {
        auto *e = static_cast<Echo *>(d);
        if (seq == e->asked) e->answered = true;
        e->p.signal(e->loop, false);
      };
      coreEvents.error = [](void *d, uint32_t id, int, int result, const char *) {
        auto *e = static_cast<Echo *>(d);
        if (id == 0 && result == -EPIPE) e->lost = true;   // (PW_ID_CORE: the server is gone)
        e->p.signal(e->loop, false);
      };
      methods()->listen(core->data, &coreHook, &coreEvents, this);
    }
    p.unlock(loop);
  }

  const pw::CoreMethods *methods() const { return static_cast<const pw::CoreMethods *>(core->methods); }

  // whether the server has a microphone of the system's
  bool devices() {
    if (!core) return false;
    p.lock(loop);
    pw::Interface *registry = methods()->registry(core->data, 3, 0);
    if (registry) {
      globals.global = [](void *d, uint32_t, uint32_t, const char *, uint32_t, const pw::Dict *props) {
        auto *e = static_cast<Echo *>(d);
        for (uint32_t i = 0; props && i < props->count; ++i) {
          if (strcmp(props->items[i].key, "media.class") != 0) continue;
          const std::string kind = props->items[i].value ? props->items[i].value : "";
          if (kind.rfind("Audio/Source", 0) == 0 || kind == "Audio/Duplex") e->microphone = true;
        }
      };
      static_cast<const pw::RegistryMethods *>(registry->methods)->listen(registry->data, &registryHook, &globals, this);
      asked = methods()->sync(core->data, 0, 0);
      // (bounded: a server that does not answer has no canceller)
      while (!answered && !lost)
        if (p.wait(loop, 1) != 0) break;
      p.proxyEnd(registry);
    }
    const bool has = answered && microphone;
    p.unlock(loop);
    return has;
  }

  static std::string value(const pw::Dict *props, const char *key) {
    for (uint32_t i = 0; props && i < props->count; ++i)
      if (strcmp(props->items[i].key, key) == 0) return props->items[i].value ? props->items[i].value : "";
    return "";
  }

  // whether what the canceller gives comes to the recording, kept as links come and go: a stream linked to nothing is
  // given silence all the same where anything else keeps its driver going, and that is not the canceller's
  void watch() {
    links = methods()->registry(core->data, 3, 0);
    if (!links) return;
    linked.global = [](void *d, uint32_t id, uint32_t, const char *type, uint32_t, const pw::Dict *props) {
      auto *e = static_cast<Echo *>(d);
      if (strcmp(type, "PipeWire:Interface:Node") == 0) {
        if (value(props, "node.name") == e->name) e->source = std::to_string(id);
      } else if (strcmp(type, "PipeWire:Interface:Link") == 0) {
        if (!e->source.empty() && value(props, "link.output.node") == e->source) e->feeding.push_back(id);
      }
    };
    linked.gone = [](void *d, uint32_t id) {
      auto &f = static_cast<Echo *>(d)->feeding;
      f.erase(std::remove(f.begin(), f.end(), id), f.end());
    };
    static_cast<const pw::RegistryMethods *>(links->methods)->listen(links->data, &linksHook, &linked, this);
  }

  bool record(int rate) {
    static std::atomic<int> made{0};
    block = uint32_t(rate / 100 + 1);
    name = "everyui-echo-" + std::to_string(getpid()) + "-" + std::to_string(++made);
    // (kept by nobody, and given nothing an earlier run left)
    const std::string kept = " state.restore-props = false state.restore-target = false";
    // (noise suppression, transient suppression and voice detection off: with them more of what a person says over the
    // voice is lost, and the delay is longer; tools/qt-echo measures it)
    const std::string args = "{ monitor.mode = true library.name = aec/libspa-aec-webrtc"
        " audio.rate = 48000 audio.position = [ MONO ]"
        " aec.args = { webrtc.noise_suppression = false webrtc.transient_suppression = false webrtc.voice_detection = false webrtc.gain_control = false }"
        " capture.props = { node.name = " + name + "-microphone node.description = \"Echo cancelling (microphone)\"" + kept + " }"
        " sink.props = { node.name = " + name + "-speakers node.description = \"Echo cancelling (speakers)\"" + kept + " }"
        " source.props = { node.name = " + name + " node.description = \"Echo cancelling\""
        " media.class = Stream/Output/Audio" + kept + " } }";
    p.lock(loop);
    watch();
    bool done = p.module(context, "libpipewire-module-echo-cancel", args.c_str(), nullptr) != nullptr;
    if (done) {
      const std::string props = "{ media.type = Audio media.category = Capture media.class = Stream/Input/Audio"
          " node.name = " + name + "-recording node.description = \"Microphone\" target.object = " + name +
          " node.dont-fallback = true node.linger = true node.latency = 480/48000" + kept + " }";
      stream = p.streamNew(core, "Microphone", p.properties(props.c_str()));
      done = stream != nullptr;
    }
    if (done) {
      streamEvents.process = [](void *d) { static_cast<Echo *>(d)->process(); };
      p.streamListen(stream, &streamHook, &streamEvents, this);
      // the one format taken, as SPA writes it: an object of raw audio, S16LE, one channel, at `rate`
      const uint32_t format[] = {
          8 + 6 * 24, 15, 0x40003, 3,
          1, 0, 4, 3, 1, 0,                         // mediaType: audio
          2, 0, 4, 3, 1, 0,                         // mediaSubtype: raw
          0x10001, 0, 4, 3, 0x103, 0,               // format: S16_LE
          0x10003, 0, 4, 4, uint32_t(rate), 0,      // rate
          0x10004, 0, 4, 4, 1, 0,                   // channels
          0x10005, 0, 12, 13, 4, 3, 2, 0};          // position: [ MONO ]
      static_assert(sizeof(format) == 8 + 8 + 5 * 24 + 32, "a pod's sizes");
      alignas(8) uint32_t pod[sizeof(format) / 4];
      memcpy(pod, format, sizeof(format));
      pod[0] = sizeof(format) - 8;
      const void *params[] = {pod};
      // (PW_STREAM_FLAG_AUTOCONNECT and MAP_BUFFERS; heard on the loop's thread, not the real-time one)
      done = p.streamConnect(stream, 0, UINT32_MAX, 1 | 4, params, 1) >= 0;
    }
    p.unlock(loop);
    last = now();
    return done;
  }

  // The canceller works in blocks of 10 ms and hands on one a cycle of the sound server's: where a cycle is longer (a
  // quantum forced on it, or the least it allows in a virtual machine), the rest of each cycle is lost, the person heard
  // in pieces. Its cycle, asked for here at 10 ms, is as long as a buffer: a longer one is not taken for its sound.
  void process() {
    size_t got = 0;
    while (pw::Held *held = p.take(stream)) {
      const pw::Data &d = held->buffer->datas[0];
      if (held->buffer->count > 0 && d.data && !feeding.empty()) {
        const uint32_t from = std::min(d.chunk->offset, d.maxsize), size = std::min(d.chunk->size, d.maxsize - from) / 2;
        if (size > 0) inPieces = size > block;
        const auto *samples = reinterpret_cast<const int16_t *>(static_cast<const char *>(d.data) + from);
        if (!inPieces) {
          std::lock_guard<std::mutex> one(guard);
          waiting.insert(waiting.end(), samples, samples + size);
          got += size;
        }
      }
      p.give(stream, held);
    }
    if (got == 0) return;
    last = now();
    heard();
  }

  static int64_t now() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
  }

  const PipeWire &p = PipeWire::get();
  std::function<void()> heard;
  void *loop = nullptr, *context = nullptr, *stream = nullptr;
  pw::Interface *core = nullptr, *links = nullptr;
  pw::Hook coreHook{}, registryHook{}, linksHook{}, streamHook{};
  pw::CoreEvents coreEvents;
  pw::RegistryEvents globals, linked;
  std::string name, source;          // the canceller's stream: its name, and its number once it is there
  std::vector<uint32_t> feeding;     // the links from it (all of these the loop's thread's)
  pw::StreamEvents streamEvents;
  int asked = -1;
  bool answered = false, microphone = false;
  std::atomic<bool> lost{false};
  std::atomic<bool> inPieces{false};
  uint32_t block = 0;                // the most samples 10 ms are, at the rate asked for
  std::mutex guard;
  std::vector<int16_t> waiting;
  std::atomic<int64_t> last{0};
};

#else

// macOS and Windows: none yet
class Echo {
 public:
  static bool possible() { return false; }
  static std::unique_ptr<Echo> open(int, std::function<void()>) { return nullptr; }
  std::vector<int16_t> take() { return {}; }
  int64_t quiet() const { return 0; }
  bool gone() const { return false; }
};

#endif

}  // namespace
}  // namespace eui
// ==== echo cancelling ends ====

// ---- voice audio: 16-bit mono PCM to and from the system's default devices (QAudioSource, QAudioSink) ------------

#include <QAudioDevice>
#include <QAudioFormat>
#include <QAudioSink>
#include <QAudioSource>
#include <QElapsedTimer>
#include <QMediaDevices>
#include <QTimer>
#include <QLibraryInfo>
#include <QThread>
#include <QVersionNumber>
#include <atomic>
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
//
// With echo cancelling it is the canceller's (`echo`), and the microphone's own (`source`) stands in wherever the
// canceller gives nothing: where none opens, where it gives nothing in its first second (no session manager to connect
// it), and for as long as it falls silent later (its server gone), the person heard all the while. It is the
// canceller's again once that has given a tenth of a second of sound.
struct Capture {
  int asked = 0;                       // the rate asked for, the canceller's
  int rate = 0;                        // the rate it runs at
  int cancelling = -1;                 // 1 the canceller's, 0 the microphone's own, -1 not yet known
  std::unique_ptr<Echo> echo;
  std::shared_ptr<std::atomic<bool>> told;   // whether the drawing thread has been told of sound it has not taken yet
  int back = 0;                        // the frames the canceller has given since it fell silent
  int ticks = 0;
  QTimer *watch = nullptr;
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

// EUI_SOUND of a capture: b the frames waiting, or -1 as what it is changed (its rate, whether its echo is cancelled:
// eui_audio_in_now). False where the program stopped it as it heard, and it is no more.
bool heardOf(uint64_t id, double frames) {
  emitEvent(0, EUI_SOUND, double(id), frames);
  return captures.contains(id);
}

// the microphone's own sound let go, what it had last given kept; at once as the layer ends, before the backend goes
void microphoneLetGo(Capture *c, bool ending = false) {
  if (!c->source) return;
  if (c->device) c->held += c->device->readAll();
  c->source->disconnect();
  if (c->device) c->device->disconnect();
  c->source->stop();
  if (ending) delete c->source;
  else c->source->deleteLater();
  c->source = nullptr;
  c->device = nullptr;
}

// the default microphone's own sound for capture `id`, at the rate asked for or the nearest it takes: false where none
// opens
bool microphone(uint64_t id, Capture *c) {
  backendReady();
  QAudioDevice in = QMediaDevices::defaultAudioInput();
  if (in.isNull()) return false;
  QAudioFormat f = mono(c->asked);
  if (!in.isFormatSupported(f)) f = mono(in.preferredFormat().sampleRate());
  c->source = new QAudioSource(in, f, app);
  c->device = c->source->start();
  if (!c->device) {
    delete c->source;
    c->source = nullptr;
    return false;
  }
  QObject::connect(c->device, &QIODevice::readyRead, c->source, [id, c] {
    c->held += c->device->readAll();
    heardOf(id, double(c->held.size() / 2));
  });
  c->rate = f.sampleRate();
  c->cancelling = 0;
  return true;
}

std::unique_ptr<Echo> canceller(uint64_t id, Capture *c);

// the canceller's sound, on the drawing thread
void cancelled(uint64_t id) {
  Capture *c = captures.value(id);
  if (!c || !c->echo) return;
  c->told->store(false);
  const std::vector<int16_t> samples = c->echo->take();
  if (samples.empty()) return;
  if (c->source) {
    // (the microphone's own stands in: what both heard is taken from it alone)
    c->back += int(samples.size());
    if (c->back < c->asked / 10) return;
    microphoneLetGo(c);
  }
  if (c->cancelling != 1) {
    // (what is held is at the rate the microphone ran at: read before the rate changes)
    if (!c->held.isEmpty() && !heardOf(id, double(c->held.size() / 2))) return;
    c->held.clear();
    c->cancelling = 1;
    c->rate = c->asked;
    if (!heardOf(id, -1)) return;
  }
  c->held.append(reinterpret_cast<const char *>(samples.data()), qsizetype(samples.size() * sizeof(int16_t)));
  heardOf(id, double(c->held.size() / 2));
}

std::unique_ptr<Echo> canceller(uint64_t id, Capture *c) {
  auto told = std::make_shared<std::atomic<bool>>(false);
  c->told = told;
  return Echo::open(c->asked, [id, told] {
    if (!told->exchange(true)) QMetaObject::invokeMethod(app, [id] { cancelled(id); }, Qt::QueuedConnection);
  });
}

// ten times a second while a capture has a canceller: the microphone's own put in for one that has fallen silent, and
// another canceller opened for one whose server has gone (the sound server started again)
void watched(uint64_t id) {
  Capture *c = captures.value(id);
  if (!c || !c->echo) return;
  ++c->ticks;
  const int64_t quiet = c->echo->quiet();
  if (quiet > 300) c->back = 0;
  if (c->echo->gone() && c->ticks % 20 == 0)
    if (auto again = canceller(id, c)) c->echo = std::move(again);
  const int64_t late = quiet - (c->cancelling < 0 ? 1000 : 300);
  // (at once, then twice a second where no microphone opens)
  if (c->source || late < 0 || (late > 150 && c->ticks % 5 != 0)) return;
  const int rate = c->rate;
  const bool was = c->cancelling != 0;
  // (what is held is the canceller's, at its rate)
  if (!c->held.isEmpty() && !heardOf(id, double(c->held.size() / 2))) return;
  if (microphone(id, c)) {
    c->held.clear();
    if (was || c->rate != rate) heardOf(id, -1);
  }
}

// a capture's all let go
void letGo(Capture *c, bool ending = false) {
  if (c->watch) {
    c->watch->stop();
    c->watch->deleteLater();
  }
  c->echo.reset();
  microphoneLetGo(c, ending);
  delete c;
}

// what the players play and the voice audio let go, the layer ending: every player's, stopped, then every capture and
// output closed
void mediaEnded() {
  for (EuiPlayer *p : QList<EuiPlayer *>(players.values())) p->letGo();
  for (Capture *c : std::exchange(captures, {})) letGo(c, true);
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

// whether a capture's echo can be cancelled here (`Echo::possible`), asked of the sound server at most every five
// seconds: an app's words may ask as often as they are drawn
int32_t eui_audio_cancels() {
  static int known = -1;
  static QElapsedTimer since;
  if (known < 0 || since.elapsed() > 5000) {
    known = Echo::possible() ? 1 : 0;
    since.start();
  }
  return known;
}

// a capture from the default microphone at `rate` (or the nearest it takes), with `echo` what the speakers play taken
// out of it where that can be done: its number, 0 where none opens. `now` as eui_audio_in_now's: the canceller's first
// sound says that it is, as EUI_SOUND's -1, and so does the microphone's own where it stands in
uint64_t eui_audio_in(int32_t rate, int32_t echo, int32_t *now) {
  const uint64_t id = ++lastAudio;
  auto *c = new Capture;
  c->asked = c->rate = rate;
  captures[id] = c;
  if (echo) c->echo = canceller(id, c);
  if (c->echo) {
    c->watch = new QTimer(app);
    QObject::connect(c->watch, &QTimer::timeout, app, [id] { watched(id); });
    c->watch->start(100);
  } else if (!microphone(id, c)) {
    captures.remove(id);
    letGo(c);
    return 0;
  }
  eui_audio_in_now(id, now);
  return id;
}

// what capture `id` is now: now[0] the rate it runs at, now[1] whether its echo is cancelled (1, 0, or -1: not known
// yet, nothing heard)
void eui_audio_in_now(uint64_t id, int32_t *now) {
  const Capture *c = captures.value(id);
  now[0] = c ? c->rate : 0;
  now[1] = c ? c->cancelling : 0;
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
  if (Capture *c = captures.take(id)) letGo(c);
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
