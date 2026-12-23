// What measure.sh works out: `room <wav> <delay ms> <reverberation ms> <dB>` writes a room's impulse response;
// `run <rate> <seconds> <near.wav>` records the default microphone twice at once, as it is and with its echo cancelled
// (echo.h: everyui_qt_media.cpp's own code), and says
//
//   - the delay added: how much later the same sound came to the program with its echo cancelled than from a plain
//     recording asked for blocks of 10 ms
//   - the echo's reduction: the microphone's loudness while the voice is played alone, less the cancelled one's
//   - what of the person's speech is left, alone and with the voice played over it: STOI (Taal and others, 2010: how
//     intelligible it is beside the words as said, 0 to 1), of the microphone and of the cancelled one, and how many of
//     the 20 ms pieces with speech in them are left within 10 dB of what they were
#include "echo.h"

#include <pipewire/pipewire.h>
#include <spa/param/audio/format-utils.h>

#include <cmath>
#include <complex>
#include <random>
#include <thread>

using namespace eui;
typedef std::vector<double> Sound;
typedef std::vector<std::complex<double>> Spectrum;

static void save(const char *file, const Sound &x, int rate) {
  FILE *o = fopen(file, "wb");
  if (!o) return;
  uint32_t n = uint32_t(x.size() * 2);
  auto four = [&](uint32_t v) { fwrite(&v, 4, 1, o); };
  auto two = [&](uint16_t v) { fwrite(&v, 2, 1, o); };
  fwrite("RIFF", 4, 1, o); four(36 + n); fwrite("WAVEfmt ", 8, 1, o); four(16);
  two(1); two(1); four(uint32_t(rate)); four(uint32_t(rate * 2)); two(2); two(16);
  fwrite("data", 4, 1, o); four(n);
  for (double v : x) two(uint16_t(int16_t(std::clamp(v, -1.0, 0.99997) * 32768)));
  fclose(o);
}

// a WAV of one channel, 16 bits
static Sound load(const char *file) {
  FILE *i = fopen(file, "rb");
  Sound x;
  char head[12];
  uint32_t id, n;
  if (!i) return x;
  if (fread(head, 12, 1, i) == 1) while (fread(&id, 4, 1, i) == 1 && fread(&n, 4, 1, i) == 1) {
    if (memcmp(&id, "data", 4)) { fseek(i, n, SEEK_CUR); continue; }
    int16_t s;
    while (fread(&s, 2, 1, i) == 1) x.push_back(s / 32768.0);
    break;
  }
  fclose(i);
  return x;
}

static void transform(Spectrum &a, bool back = false) {
  size_t n = a.size();
  for (size_t i = 1, j = 0; i < n; i++) {
    size_t bit = n >> 1;
    for (; j & bit; bit >>= 1) j ^= bit;
    j ^= bit;
    if (i < j) std::swap(a[i], a[j]);
  }
  for (size_t l = 2; l <= n; l <<= 1) {
    std::complex<double> w = std::polar(1.0, 2 * M_PI / double(l) * (back ? 1 : -1));
    for (size_t i = 0; i < n; i += l) {
      std::complex<double> z(1);
      for (size_t k = 0; k < l / 2; k++, z *= w) {
        auto u = a[i + k], v = a[i + k + l / 2] * z;
        a[i + k] = u + v;
        a[i + k + l / 2] = u - v;
      }
    }
  }
  if (back) for (auto &x : a) x /= double(n);
}

// the L for which y[i + L] is most like x[i]
static long lag(const Sound &x, const Sound &y, long most) {
  size_t n = 1;
  while (n < x.size() + y.size()) n <<= 1;
  Spectrum a(n), b(n);
  std::copy(x.begin(), x.end(), a.begin());
  std::copy(y.begin(), y.end(), b.begin());
  transform(a);
  transform(b);
  for (size_t i = 0; i < n; i++) a[i] = b[i] * std::conj(a[i]);
  transform(a, true);
  long best = 0;
  double top = -1;
  for (long l = -most; l <= most; l++) {
    double v = std::abs(a[size_t(l + long(n)) % n]);
    if (v > top) { top = v; best = l; }
  }
  return best;
}

// the loudness of x from a to b, in decibels below full scale
static double decibels(const Sound &x, long a, long b) {
  double e = 0;
  for (long i = std::max(0L, a); i < std::min(b, long(x.size())); i++) e += x[size_t(i)] * x[size_t(i)];
  return 10 * log10(e / double(std::max(1L, b - a)) + 1e-12);
}

static Sound cut(const Sound &x, long from, long n) {
  Sound o(static_cast<size_t>(n));
  for (long i = 0; i < n; i++) if (from + i >= 0 && from + i < long(x.size())) o[size_t(i)] = x[size_t(from + i)];
  return o;
}

static Sound resampled(const Sound &x, int from, int to) {
  double r = double(from) / to, edge = 0.5 * std::min(1.0, 1 / r) * 0.95;
  Sound o(size_t(double(x.size()) / r));
  for (size_t i = 0; i < o.size(); i++) {
    double t = double(i) * r, sum = 0;
    for (long k = long(t) - 40; k <= long(t) + 40; k++) if (k >= 0 && k < long(x.size())) {
      double d = t - double(k), z = 2 * edge * d;
      sum += x[size_t(k)] * (0.5 + 0.5 * cos(M_PI * d / 41)) * 2 * edge * (fabs(z) < 1e-9 ? 1 : sin(M_PI * z) / (M_PI * z));
    }
    o[i] = sum;
  }
  return o;
}

// how intelligible y is beside the clean x: STOI, at 10 kHz as it is defined
static double stoi(Sound x, Sound y, int rate) {
  const size_t frame = 256, size = 512, hop = 128, bands = 15, span = 30;
  x = resampled(x, rate, 10000);
  y = resampled(y, rate, 10000);
  Sound window(frame), loud;
  for (size_t k = 0; k < frame; k++) window[k] = 0.5 - 0.5 * cos(2 * M_PI * double(k + 1) / double(frame + 1));
  for (size_t i = 0; i + frame < x.size(); i += hop) {
    double s = 0;
    for (size_t k = 0; k < frame; k++) s += pow(x[i + k] * window[k], 2);
    loud.push_back(10 * log10(s + 1e-15));
  }
  if (loud.empty()) return 0;
  // (the frames with no speech in them left out of both)
  double top = *std::max_element(loud.begin(), loud.end());
  Sound xs(x.size() + frame), ys(x.size() + frame);
  size_t count = 0;
  for (size_t f = 0; f < loud.size(); f++) if (loud[f] > top - 40) {
    for (size_t k = 0; k < frame; k++) {
      xs[count * hop + k] += x[f * hop + k] * window[k];
      ys[count * hop + k] += y[f * hop + k] * window[k];
    }
    count++;
  }
  size_t frames = count ? count - 1 : 0;
  std::vector<Sound> X(bands, Sound(frames)), Y(bands, Sound(frames));
  for (size_t m = 0; m < frames; m++) {
    Spectrum a(size), b(size);
    for (size_t k = 0; k < frame; k++) {
      a[k] = xs[m * hop + k] * window[k];
      b[k] = ys[m * hop + k] * window[k];
    }
    transform(a);
    transform(b);
    for (size_t j = 0; j < bands; j++) {
      double middle = 150 * pow(2, double(j) / 3), p = 0, q = 0;
      long low = lround(middle * pow(2, -1 / 6.0) * double(size) / 10000);
      long high = lround(middle * pow(2, 1 / 6.0) * double(size) / 10000);
      for (long k = low; k < high; k++) {
        p += std::norm(a[size_t(k)]);
        q += std::norm(b[size_t(k)]);
      }
      X[j][m] = sqrt(p);
      Y[j][m] = sqrt(q);
    }
  }
  double sum = 0;
  long n = 0;
  for (size_t m = span; m <= frames; m++) for (size_t j = 0; j < bands; j++) {
    double ex = 0, ey = 0, mu = 0, mv = 0, uv = 0, uu = 0, vv = 0;
    for (size_t k = m - span; k < m; k++) { ex += X[j][k] * X[j][k]; ey += Y[j][k] * Y[j][k]; }
    double gain = sqrt(ex / (ey + 1e-20));
    Sound u(span), v(span);
    for (size_t k = 0; k < span; k++) {
      u[k] = X[j][m - span + k];
      v[k] = std::min(gain * Y[j][m - span + k], u[k] * (1 + pow(10, 15 / 20.0)));
      mu += u[k] / double(span);
      mv += v[k] / double(span);
    }
    for (size_t k = 0; k < span; k++) {
      uv += (u[k] - mu) * (v[k] - mv);
      uu += pow(u[k] - mu, 2);
      vv += pow(v[k] - mv, 2);
    }
    sum += uv / sqrt(uu * vv + 1e-30);
    n++;
  }
  return n ? sum / double(n) : 0;
}

// how many of clean's 20 ms pieces with speech in them (within 30 dB of its loudest) are within 10 dB of it in y, percent
static double kept(const Sound &clean, const Sound &y, int rate) {
  long piece = rate / 50, speech = 0, left = 0, n = long(clean.size());
  double top = -200;
  for (long i = 0; i + piece < n; i += piece) top = std::max(top, decibels(clean, i, i + piece));
  for (long i = 0; i + piece < n; i += piece) {
    double was = decibels(clean, i, i + piece);
    if (was < top - 30) continue;
    speech++;
    if (decibels(y, i, i + piece) - was > -10) left++;
  }
  return speech ? 100.0 * double(left) / double(speech) : 0;
}

static double now() {
  return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

// what one recording heard, and when each part of it had come
struct Heard {
  std::vector<int16_t> samples;
  std::vector<std::pair<double, size_t>> came;
  std::mutex guard;
  void add(const int16_t *p, size_t n) {
    std::lock_guard<std::mutex> one(guard);
    samples.insert(samples.end(), p, p + n);
    came.push_back({now(), samples.size()});
  }
  double when(long i) const {
    for (auto &c : came) if (long(c.second) > i) return c.first;
    return came.empty() ? 0 : came.back().first;
  }
  Sound sound() const {
    Sound o;
    for (int16_t s : samples) o.push_back(s / 32768.0);
    return o;
  }
};

// the plain recording beside it, through PipeWire's own library
struct Plain {
  Heard heard;
  pw_thread_loop *loop = nullptr;
  pw_stream *stream = nullptr;
  pw_stream_events events{};
  explicit Plain(int rate) {
    pw_init(nullptr, nullptr);
    loop = pw_thread_loop_new("plain", nullptr);
    events.version = PW_VERSION_STREAM_EVENTS;
    events.process = [](void *d) {
      auto *self = static_cast<Plain *>(d);
      while (pw_buffer *b = pw_stream_dequeue_buffer(self->stream)) {
        auto &data = b->buffer->datas[0];
        self->heard.add(reinterpret_cast<const int16_t *>(static_cast<char *>(data.data) + data.chunk->offset), data.chunk->size / 2);
        pw_stream_queue_buffer(self->stream, b);
      }
    };
    stream = pw_stream_new_simple(pw_thread_loop_get_loop(loop), "plain", pw_properties_new("media.type", "Audio",
      "media.category", "Capture", "node.name", "plain", "node.latency", "480/48000", nullptr), &events, this);
    uint8_t space[1024];
    spa_pod_builder builder;
    spa_pod_builder_init(&builder, space, sizeof space);
    spa_audio_info_raw info{};
    info.format = SPA_AUDIO_FORMAT_S16;
    info.rate = uint32_t(rate);
    info.channels = 1;
    info.position[0] = SPA_AUDIO_CHANNEL_MONO;
    const spa_pod *format[1] = {spa_format_audio_raw_build(&builder, SPA_PARAM_EnumFormat, &info)};
    pw_stream_connect(stream, PW_DIRECTION_INPUT, PW_ID_ANY,
      pw_stream_flags(PW_STREAM_FLAG_AUTOCONNECT | PW_STREAM_FLAG_MAP_BUFFERS), format, 1);
    pw_thread_loop_start(loop);
  }
  void stop() { pw_thread_loop_stop(loop); }
};

static int room(const char *file, double delay, double reverberation, double level) {
  std::mt19937 random(5);
  std::normal_distribution<double> noise;
  size_t from = size_t(48 * delay);
  Sound h(size_t(48 * (delay + reverberation)));
  h[from] = 0.5;
  for (size_t i = from + 96; i < h.size(); i++) h[i] = 0.02 * noise(random) * pow(10, -3.0 * double(i - from) / (48 * reverberation));
  double energy = 0;
  for (double v : h) energy += v * v;
  for (double &v : h) v *= pow(10, level / 20) / sqrt(energy);
  save(file, h, 48000);
  return 0;
}

int main(int count, char **args) {
  if (count == 6 && std::string(args[1]) == "room") return room(args[2], atof(args[3]), atof(args[4]), atof(args[5]));
  if (count != 5) return 2;
  int rate = atoi(args[2]);
  Heard cancelled;
  std::atomic<Echo *> here{nullptr};
  Plain plain(rate);
  double asked = now();
  std::unique_ptr<Echo> echo = Echo::open(rate, [&] {
    if (Echo *e = here) {
      auto s = e->take();
      cancelled.add(s.data(), s.size());
    }
  });
  if (!echo) { puts("no canceller here"); return 1; }
  printf("opened in %.0f ms\n", now() - asked);
  here = echo.get();
  std::this_thread::sleep_for(std::chrono::milliseconds(long(atof(args[3]) * 1000)));
  echo.reset();
  plain.stop();

  Sound raw = plain.heard.sound(), out = cancelled.sound();
  save("raw.wav", raw, rate);
  save("cancelled.wav", out, rate);
  if (out.size() < raw.size() / 2) {
    puts("the canceller gave little or nothing (the sound server's cycle is longer than its 10 ms, or it is linked to nothing): "
      "a capture hears the plain microphone");
    return 0;
  }
  Sound near = resampled(load(args[4]), 48000, rate);
  // the person's words found in the microphone's sound, and that in the cancelled one's
  long s = rate, start = lag(cut(near, 26 * s, 16 * s), raw, long(raw.size())) - 26 * s;
  long later = lag(cut(raw, start + 26 * s, 16 * s), out, long(out.size())) - (start + 26 * s);
  Sound delays;
  for (long i = start + 27 * s; i < start + 40 * s; i += s / 7) delays.push_back(cancelled.when(i + later) - plain.heard.when(i));
  std::sort(delays.begin(), delays.end());
  printf("delay added: %.1f ms (%.1f to %.1f)\n", delays[delays.size() / 2], delays.front(), delays.back());
  out = cut(out, later, long(raw.size()));
  auto reduced = [&](double from, double to) {
    long a = start + long(from * double(s)), b = start + long(to * double(s));
    return decibels(raw, a, b) - decibels(out, a, b);
  };
  printf("echo: %.1f dB at the microphone; reduced by %.1f dB in its first 5 s, %.1f dB after\n",
    decibels(raw, start + 6 * s, start + 25 * s), reduced(1, 6), reduced(6, 25));
  printf("  second by second:");
  for (int t = 1; t < 25; t++) printf(" %.0f", reduced(t, t + 1));
  puts("");
  for (int both = 0; both < 2; both++) {
    long from = (both ? 42 : 26) * s;
    Sound clean = cut(near, from, 16 * s), as = cut(raw, start + from, 16 * s), left = cut(out, start + from, 16 * s);
    printf("%s: STOI %.3f at the microphone, %.3f cancelled; %.0f%% of the speech kept\n",
      both ? "the person over the voice" : "the person alone", stoi(clean, as, rate), stoi(clean, left, rate), kept(clean, left, rate));
  }
  return 0;
}
