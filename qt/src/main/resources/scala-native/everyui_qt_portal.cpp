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

// ---- notifications: the desktop's notification server (org.freedesktop.Notifications), each with its buttons ------

void eui::NoticeListener::invoked(uint id, const QString &key) { emitEvent(0, EUI_NOTICE, double(id), 0, &key); }
void eui::NoticeListener::closed(uint id, uint) { emitEvent(0, EUI_NOTICE, double(id), 1); }

extern "C" {

// a notification, `title` over `body`, its buttons "key\tlabel" a line each ("default" its own click): its number, 0
// where none was shown. EUI_NOTICE as a button is chosen (a its number, text the key) and as it closes (b 1).
uint32_t eui_notify(const char *app, const char *title, const char *body, const char *actions) {
  static NoticeListener *listener = nullptr;
  const char *Service = "org.freedesktop.Notifications";
  QDBusConnection bus = QDBusConnection::sessionBus();
  if (!listener) {
    listener = new NoticeListener;
    bus.connect(Service, "/org/freedesktop/Notifications", Service, "ActionInvoked", listener, SLOT(invoked(uint,QString)));
    bus.connect(Service, "/org/freedesktop/Notifications", Service, "NotificationClosed", listener, SLOT(closed(uint,uint)));
  }
  QStringList pairs;
  for (const QString &line : QString::fromUtf8(actions).split('\n', Qt::SkipEmptyParts)) {
    pairs << line.section('\t', 0, 0) << line.section('\t', 1);
  }
  QDBusMessage m = QDBusMessage::createMethodCall(Service, "/org/freedesktop/Notifications", Service, "Notify");
  m << QString::fromUtf8(app) << uint(0) << QString() << QString::fromUtf8(title) << QString::fromUtf8(body) << pairs
    << QVariantMap() << int(-1);
  QDBusMessage reply = bus.call(m, QDBus::Block, 3000);
  return reply.type() == QDBusMessage::ReplyMessage && !reply.arguments().isEmpty() ? reply.arguments().first().toUInt() : 0;
}

}  // extern "C"
