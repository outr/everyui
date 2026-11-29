// What D-Bus says back, heard by slots (the portal's Response; where the device is, from the portal's Location or from
// GeoClue): QtDBus delivers a signal only to a slot, so these classes go through moc (a resource generator in build.sbt).
#ifndef EVERYUI_QT_PORTAL_H
#define EVERYUI_QT_PORTAL_H

#include <QObject>
#include <QDBusObjectPath>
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

// where the device is, as the portal's Location session or GeoClue's client says it
class LocationListener : public QObject {
  Q_OBJECT
public:
  std::function<void(const QVariantMap &)> fix;   // the portal's: Latitude, Longitude, Accuracy, ...
  std::function<void(const QString &)> moved;       // GeoClue's: the path of its new Location
public Q_SLOTS:
  void located(const QDBusObjectPath &session, const QVariantMap &location);
  void updated(const QDBusObjectPath &was, const QDBusObjectPath &now);
};

}  // namespace eui

#endif
