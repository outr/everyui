// The desktop portal (org.freedesktop.portal.Desktop) over QtDBus: the file chooser, whose dialog the program can
// close itself (Request.Close, which Qt's own portal dialog never sends), and keeping the screen awake (Inhibit).
// Without a portal (a bare X session), Qt's own file dialog, and the session's screensaver (org.freedesktop.ScreenSaver).

#include "everyui_qt.h"
#include "everyui_qt_portal.h"

#include <QDBusArgument>
#include <QDBusConnection>
#include <QDBusConnectionInterface>
#include <QDBusMessage>
#include <QDBusMetaType>
#include <QDBusObjectPath>
#include <QDBusPendingCallWatcher>
#include <QDBusPendingReply>
#include <QFileDialog>
#include <QHash>
#include <QUrl>
#include <QUuid>

namespace eui {

void PortalRequest::response(uint code, const QVariantMap &results) {
  if (answered) answered(code, results);
  deleteLater();
}

namespace {

const char *Service = "org.freedesktop.portal.Desktop";
const char *Path = "/org/freedesktop/portal/desktop";

// a file chooser's filter, as the portal takes it: a name, and (0 a glob, 1 a MIME type) pairs
struct Pattern {
  uint kind;
  QString value;
};
struct Filter {
  QString name;
  QList<Pattern> patterns;
};

QDBusArgument &operator<<(QDBusArgument &a, const Pattern &p) {
  a.beginStructure();
  a << p.kind << p.value;
  a.endStructure();
  return a;
}
const QDBusArgument &operator>>(const QDBusArgument &a, Pattern &p) {
  a.beginStructure();
  a >> p.kind >> p.value;
  a.endStructure();
  return a;
}
QDBusArgument &operator<<(QDBusArgument &a, const Filter &f) {
  a.beginStructure();
  a << f.name << f.patterns;
  a.endStructure();
  return a;
}
const QDBusArgument &operator>>(const QDBusArgument &a, Filter &f) {
  a.beginStructure();
  a >> f.name >> f.patterns;
  a.endStructure();
  return a;
}

}  // namespace
}  // namespace eui

Q_DECLARE_METATYPE(eui::Pattern)
Q_DECLARE_METATYPE(eui::Filter)

namespace eui {
namespace {

bool portal() {
  QDBusConnectionInterface *bus = QDBusConnection::sessionBus().interface();
  return bus && bus->isServiceRegistered(Service);
}

// the requests open, by the program's token for each
QHash<uint64_t, PortalRequest *> open;
QHash<uint64_t, QFileDialog *> dialogs;

// "label\tpattern pattern ...", a line a filter; a pattern with a "/" is a MIME type
QList<Filter> filtersOf(const QString &lines) {
  QList<Filter> out;
  for (const QString &line : lines.split('\n', Qt::SkipEmptyParts)) {
    Filter f;
    f.name = line.section('\t', 0, 0);
    for (const QString &p : line.section('\t', 1).split(' ', Qt::SkipEmptyParts)) f.patterns.push_back({p.contains('/') ? 1u : 0u, p});
    if (!f.patterns.isEmpty()) out.push_back(f);
  }
  return out;
}

void answer(uint64_t token, const QStringList &files) {
  QString text = files.join('\n');
  emitEvent(0, EUI_DIALOG, double(token), 0, &text);
}

// a request to the portal, its answer heard on the path the portal will use for it (subscribed before the call, as
// the portal's documentation asks, so no answer is missed)
PortalRequest *request(const QString &handleToken, std::function<void(uint, const QVariantMap &)> answered) {
  QDBusConnection bus = QDBusConnection::sessionBus();
  QString sender = bus.baseService().mid(1).replace('.', '_');
  auto *r = new PortalRequest;
  r->answered = std::move(answered);
  r->path = QString("/org/freedesktop/portal/desktop/request/%1/%2").arg(sender, handleToken);
  bus.connect(Service, r->path, "org.freedesktop.portal.Request", "Response", r, SLOT(response(uint,QVariantMap)));
  return r;
}

void fallbackDialog(uint64_t token, int mode, const QString &title, const QString &name, const QString &filters) {
  auto *d = new QFileDialog(window, title);
  d->setOption(QFileDialog::DontUseNativeDialog, true);
  d->setFileMode(mode == 1 ? QFileDialog::ExistingFiles : mode == 2 ? QFileDialog::AnyFile
                 : mode == 3 ? QFileDialog::Directory : QFileDialog::ExistingFile);
  if (mode == 2) {
    d->setAcceptMode(QFileDialog::AcceptSave);
    d->selectFile(name);
  }
  QStringList named;
  for (const Filter &f : filtersOf(filters)) {
    QStringList globs;
    for (const Pattern &p : f.patterns) if (p.kind == 0) globs << p.value;
    if (!globs.isEmpty()) named << f.name + " (" + globs.join(' ') + ")";
  }
  if (!named.isEmpty()) d->setNameFilters(named);
  dialogs[token] = d;
  QObject::connect(d, &QFileDialog::finished, [d, token](int result) {
    dialogs.remove(token);
    answer(token, result == QDialog::Accepted ? d->selectedFiles() : QStringList{});
    d->deleteLater();
  });
  d->open();
}

}  // namespace
}  // namespace eui

using namespace eui;

extern "C" {

// the file chooser: mode 0 a file, 1 files, 2 where to save `name`, 3 a folder. EUI_DIALOG with a = token and the
// files' paths a line each ("" where it was cancelled or closed).
int32_t eui_file_dialog(uint64_t token, int32_t mode, const char *title, const char *name, const char *filters) {
  QString t = QString::fromUtf8(title), n = QString::fromUtf8(name ? name : ""), f = QString::fromUtf8(filters ? filters : "");
  if (!portal()) {
    fallbackDialog(token, mode, t, n, f);
    return 0;
  }
  qDBusRegisterMetaType<Pattern>();
  qDBusRegisterMetaType<QList<Pattern>>();
  qDBusRegisterMetaType<Filter>();
  qDBusRegisterMetaType<QList<Filter>>();
  QString handle = "everyui" + QUuid::createUuid().toString(QUuid::Id128);
  PortalRequest *r = request(handle, [token](uint code, const QVariantMap &results) {
    open.remove(token);
    QStringList files;
    if (code == 0)
      for (const QString &uri : results.value("uris").toStringList()) files << QUrl(uri).toLocalFile();
    answer(token, files);
  });
  open[token] = r;
  QVariantMap options{{"handle_token", handle}};
  if (mode == 1) options["multiple"] = true;
  if (mode == 3) options["directory"] = true;
  if (mode == 2 && !n.isEmpty()) options["current_name"] = n;
  QList<Filter> list = filtersOf(f);
  if (!list.isEmpty()) options["filters"] = QVariant::fromValue(list);
  QDBusMessage m = QDBusMessage::createMethodCall(Service, Path, "org.freedesktop.portal.FileChooser", mode == 2 ? "SaveFile" : "OpenFile");
  m << QString() << t << options;
  auto *w = new QDBusPendingCallWatcher(QDBusConnection::sessionBus().asyncCall(m), app);
  QObject::connect(w, &QDBusPendingCallWatcher::finished, [w, token, r](QDBusPendingCallWatcher *) {
    QDBusPendingReply<QDBusObjectPath> reply = *w;
    if (reply.isError()) {   // the portal refused: nothing chosen
      open.remove(token);
      r->deleteLater();
      answer(token, {});
    } else if (reply.value().path() != r->path) {   // an older portal's own path: heard there instead
      QDBusConnection bus = QDBusConnection::sessionBus();
      bus.disconnect(Service, r->path, "org.freedesktop.portal.Request", "Response", r, SLOT(response(uint,QVariantMap)));
      r->path = reply.value().path();
      bus.connect(Service, r->path, "org.freedesktop.portal.Request", "Response", r, SLOT(response(uint,QVariantMap)));
    }
    w->deleteLater();
  });
  return 0;
}

// the chooser `token` opened taken away, as cancelled
void eui_file_dialog_close(uint64_t token) {
  if (QFileDialog *d = dialogs.value(token)) {
    d->reject();
    return;
  }
  PortalRequest *r = open.take(token);
  if (!r) return;
  QDBusMessage m = QDBusMessage::createMethodCall(Service, r->path, "org.freedesktop.portal.Request", "Close");
  QDBusConnection::sessionBus().asyncCall(m);
  answer(token, {});
  r->deleteLater();
}

// the screen kept on (and the session kept from going idle) while `on`: the portal's Inhibit, else the screensaver's
void eui_keep_awake(int32_t on) {
  static QString handle;   // the portal's request, which closing ends
  static uint cookie = 0;  // the screensaver's
  QDBusConnection bus = QDBusConnection::sessionBus();
  if (on && handle.isEmpty() && cookie == 0) {
    if (portal()) {
      QDBusMessage m = QDBusMessage::createMethodCall(Service, Path, "org.freedesktop.portal.Inhibit", "Inhibit");
      m << QString() << uint(8) << QVariantMap{{"reason", QApplication::applicationName() + " is showing something"}};
      QDBusMessage reply = bus.call(m, QDBus::Block, 2000);
      if (reply.type() == QDBusMessage::ReplyMessage && !reply.arguments().isEmpty())
        handle = reply.arguments().first().value<QDBusObjectPath>().path();
    } else {
      QDBusMessage m = QDBusMessage::createMethodCall("org.freedesktop.ScreenSaver", "/org/freedesktop/ScreenSaver",
                                                      "org.freedesktop.ScreenSaver", "Inhibit");
      m << QApplication::applicationName() << QString("showing something");
      QDBusMessage reply = bus.call(m, QDBus::Block, 2000);
      if (reply.type() == QDBusMessage::ReplyMessage && !reply.arguments().isEmpty()) cookie = reply.arguments().first().toUInt();
    }
  } else if (!on) {
    if (!handle.isEmpty()) bus.asyncCall(QDBusMessage::createMethodCall(Service, handle, "org.freedesktop.portal.Request", "Close"));
    if (cookie != 0) {
      QDBusMessage m = QDBusMessage::createMethodCall("org.freedesktop.ScreenSaver", "/org/freedesktop/ScreenSaver",
                                                      "org.freedesktop.ScreenSaver", "UnInhibit");
      m << cookie;
      bus.asyncCall(m);
    }
    handle.clear();
    cookie = 0;
  }
}

}  // extern "C"

// ---- where the device is: the portal's Location (a session the person allows), else GeoClue -----------------------

void eui::LocationListener::located(const QDBusObjectPath &, const QVariantMap &location) { if (fix) fix(location); }
void eui::LocationListener::updated(const QDBusObjectPath &, const QDBusObjectPath &now) { if (moved) moved(now.path()); }

namespace eui {
namespace {

const char *GeoClue = "org.freedesktop.GeoClue2";

// a watch: its portal session or GeoClue client, and what hears it
struct Watch {
  QString session, client;
  LocationListener *listener = nullptr;
};
QHash<uint64_t, Watch> watches;

void tellFix(uint64_t token, double lat, double lon, double accuracy, double altitude, double speed, double heading, double ms) {
  QString fix = QString("%1 %2 %3 %4 %5 %6 %7").arg(lat, 0, 'f', 8).arg(lon, 0, 'f', 8).arg(accuracy).arg(altitude)
                    .arg(speed).arg(heading).arg(ms, 0, 'f', 0);
  emitEvent(0, EUI_LOCATION, double(token), 0, &fix);
}
void tellWhy(uint64_t token, const QString &why) { emitEvent(0, EUI_LOCATION, double(token), 1, &why); }

bool hasSystemService(const char *name) {
  QDBusConnectionInterface *bus = QDBusConnection::systemBus().interface();
  return bus && (bus->isServiceRegistered(name) || bus->activatableServiceNames().value().contains(name));
}

// GeoClue's client on the system bus: its desktop id told, its threshold and accuracy, started; each new Location read
void geoclue(uint64_t token, bool precise, double distance) {
  QDBusConnection bus = QDBusConnection::systemBus();
  QDBusMessage got = bus.call(QDBusMessage::createMethodCall(GeoClue, "/org/freedesktop/GeoClue2/Manager",
                                                             "org.freedesktop.GeoClue2.Manager", "GetClient"), QDBus::Block, 3000);
  if (got.type() != QDBusMessage::ReplyMessage || got.arguments().isEmpty()) return tellWhy(token, "unavailable");
  QString client = got.arguments().first().value<QDBusObjectPath>().path();
  auto set = [&](const char *name, const QVariant &v) {
    QDBusMessage m = QDBusMessage::createMethodCall(GeoClue, client, "org.freedesktop.DBus.Properties", "Set");
    m << QString("org.freedesktop.GeoClue2.Client") << QString(name) << QVariant::fromValue(QDBusVariant(v));
    bus.call(m, QDBus::Block, 3000);
  };
  set("DesktopId", QApplication::desktopFileName().isEmpty() ? QApplication::applicationName() : QApplication::desktopFileName());
  set("DistanceThreshold", uint(std::max(0.0, distance)));
  set("RequestedAccuracyLevel", uint(precise ? 8 : 4));   // exact, else street
  auto *l = new LocationListener;
  l->moved = [token](const QString &at) {
    QDBusConnection system = QDBusConnection::systemBus();
    auto get = [&](const char *name) {
      QDBusMessage m = QDBusMessage::createMethodCall(GeoClue, at, "org.freedesktop.DBus.Properties", "Get");
      m << QString("org.freedesktop.GeoClue2.Location") << QString(name);
      QDBusMessage r = system.call(m, QDBus::Block, 3000);
      return r.arguments().isEmpty() ? QVariant() : r.arguments().first().value<QDBusVariant>().variant();
    };
    const QDBusArgument stamp = get("Timestamp").value<QDBusArgument>();   // (const: read, not written)
    quint64 s = 0, us = 0;
    if (stamp.currentType() == QDBusArgument::StructureType) {
      stamp.beginStructure();
      stamp >> s >> us;
      stamp.endStructure();
    }
    tellFix(token, get("Latitude").toDouble(), get("Longitude").toDouble(), get("Accuracy").toDouble(),
            get("Altitude").toDouble(), get("Speed").toDouble(), get("Heading").toDouble(), double(s) * 1000.0 + us / 1000.0);
  };
  bus.connect(GeoClue, client, "org.freedesktop.GeoClue2.Client", "LocationUpdated", l, SLOT(updated(QDBusObjectPath,QDBusObjectPath)));
  watches[token] = {QString(), client, l};
  QDBusMessage started = bus.call(QDBusMessage::createMethodCall(GeoClue, client, "org.freedesktop.GeoClue2.Client", "Start"), QDBus::Block, 3000);
  if (started.type() == QDBusMessage::ErrorMessage) tellWhy(token, "denied");
}

}  // namespace
}  // namespace eui

extern "C" {

// whether the device can be located at all: the portal's Location, else GeoClue
int32_t eui_location_supported() {
  QDBusMessage m = QDBusMessage::createMethodCall(Service, Path, "org.freedesktop.DBus.Properties", "Get");
  m << QString("org.freedesktop.portal.Location") << QString("version");
  if (portal() && QDBusConnection::sessionBus().call(m, QDBus::Block, 2000).type() == QDBusMessage::ReplyMessage) return 1;
  return hasSystemService(GeoClue) ? 2 : 0;
}

// where the device is, told as it moves (EUI_LOCATION: a the token, text "lat lon accuracy altitude speed heading ms";
// b 1 with "denied" or "unavailable" where none comes), `distance` metres apart at least: the portal's session, which the
// person is asked to allow as it starts, else GeoClue's client. Asked only here: nothing asks for it otherwise.
void eui_location_start(uint64_t token, int32_t precise, double distance) {
  if (watches.contains(token)) return;
  if (!portal() || eui_location_supported() != 1) {
    if (hasSystemService(GeoClue)) geoclue(token, precise, distance);
    else tellWhy(token, "unsupported");
    return;
  }
  QDBusConnection bus = QDBusConnection::sessionBus();
  QString sessionToken = "everyui" + QUuid::createUuid().toString(QUuid::Id128);
  QVariantMap options{{"session_handle_token", sessionToken}, {"distance-threshold", uint(std::max(0.0, distance))},
                      {"accuracy", uint(precise ? 5 : 3)}};   // exact, else neighbourhood
  QDBusMessage create = QDBusMessage::createMethodCall(Service, Path, "org.freedesktop.portal.Location", "CreateSession");
  create << options;
  QDBusMessage made = bus.call(create, QDBus::Block, 3000);
  if (made.type() != QDBusMessage::ReplyMessage || made.arguments().isEmpty()) return tellWhy(token, "unavailable");
  QString session = made.arguments().first().value<QDBusObjectPath>().path();
  auto *l = new LocationListener;
  l->fix = [token](const QVariantMap &at) {
    QVariant stamp = at.value("Timestamp");
    double ms = QDateTime::currentMSecsSinceEpoch();
    if (stamp.canConvert<QDBusArgument>()) {
      const QDBusArgument a = stamp.value<QDBusArgument>();
      quint64 s = 0, us = 0;
      a.beginStructure();
      a >> s >> us;
      a.endStructure();
      ms = double(s) * 1000.0 + us / 1000.0;
    }
    tellFix(token, at.value("Latitude").toDouble(), at.value("Longitude").toDouble(), at.value("Accuracy").toDouble(),
            at.value("Altitude", -1.7976931348623157e308).toDouble(), at.value("Speed", -1).toDouble(),
            at.value("Heading", -1).toDouble(), ms);
  };
  bus.connect(Service, Path, "org.freedesktop.portal.Location", "LocationUpdated", l,
              SLOT(located(QDBusObjectPath,QVariantMap)));
  watches[token] = {session, QString(), l};
  QString handle = "everyui" + QUuid::createUuid().toString(QUuid::Id128);
  PortalRequest *r = request(handle, [token](uint code, const QVariantMap &) {
    if (code != 0) tellWhy(token, "denied");
  });
  QDBusMessage start = QDBusMessage::createMethodCall(Service, Path, "org.freedesktop.portal.Location", "Start");
  start << QDBusObjectPath(session) << QString() << QVariantMap{{"handle_token", handle}};
  QDBusMessage started = bus.call(start, QDBus::Block, 3000);
  if (started.type() == QDBusMessage::ErrorMessage) {
    r->deleteLater();
    tellWhy(token, "denied");
  }
}

void eui_location_stop(uint64_t token) {
  Watch w = watches.take(token);
  if (!w.session.isEmpty())
    QDBusConnection::sessionBus().asyncCall(QDBusMessage::createMethodCall(Service, w.session, "org.freedesktop.portal.Session", "Close"));
  if (!w.client.isEmpty())
    QDBusConnection::systemBus().asyncCall(QDBusMessage::createMethodCall(GeoClue, w.client, "org.freedesktop.GeoClue2.Client", "Stop"));
  if (w.listener) w.listener->deleteLater();
}

}  // extern "C"
