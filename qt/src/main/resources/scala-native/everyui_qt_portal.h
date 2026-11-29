// What the desktop portal answers (org.freedesktop.portal.Request's Response), heard by a slot: QtDBus delivers a signal
// only to a slot, so this one class goes through moc (the build runs it: a resource generator in build.sbt).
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

}  // namespace eui

#endif
