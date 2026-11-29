// What D-Bus says back, heard by slots (the desktop portal's Response, the notification server's signals): QtDBus
// delivers a signal only to a slot, so these classes go through moc (the build runs it: a resource generator in build.sbt).
#ifndef EVERYUI_QT_PORTAL_H
#define EVERYUI_QT_PORTAL_H

#include <QObject>
#include <QVariantMap>
#include <functional>

namespace eui {

class PortalRequest : public QObject {
  Q_OBJECT
public:
  std::function<void(uint, const QVariantMap &)> answered;
  QString path;
public Q_SLOTS:
  void response(uint code, const QVariantMap &results);
};

// what the desktop's notification server says of the notifications shown: a button chosen, one closed
class NoticeListener : public QObject {
  Q_OBJECT
public Q_SLOTS:
  void invoked(uint id, const QString &key);
  void closed(uint id, uint reason);
};

}  // namespace eui

#endif
