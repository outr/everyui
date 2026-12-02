// AT-SPI beyond Qt's adaptor (everyui_qt_atspi.h; DESIGN.md: "Accessibility on Quick").
#include "everyui_qt_atspi.h"

#ifdef Q_OS_LINUX

#include <QDBusArgument>
#include <QDBusConnection>
#include <QDBusMessage>
#include <QDBusMetaType>
#include <QDBusObjectPath>
#include <QDBusVariant>
#include <QDBusVirtualObject>
#include <QGuiApplication>
#include <QLibraryInfo>
#include <QMap>
#include <QPointer>
#include <QScreen>
#include <QTimer>
#include <QVersionNumber>
#include <QWindow>
#include <cmath>

// an object of an app's tree as AT-SPI names it: the app's bus name and the object's path
struct SpiRef {
  QString service;
  QDBusObjectPath path;
};
QDBusArgument &operator<<(QDBusArgument &a, const SpiRef &r) {
  a.beginStructure();
  a << r.service << r.path;
  a.endStructure();
  return a;
}
const QDBusArgument &operator>>(const QDBusArgument &a, SpiRef &r) {
  a.beginStructure();
  a >> r.service >> r.path;
  a.endStructure();
  return a;
}

// a relation: AT-SPI's type and the objects it is to
struct SpiRelation {
  uint type = 0;
  QList<SpiRef> to;
};
QDBusArgument &operator<<(QDBusArgument &a, const SpiRelation &r) {
  a.beginStructure();
  a << r.type << r.to;
  a.endStructure();
  return a;
}
const QDBusArgument &operator>>(const QDBusArgument &a, SpiRelation &r) {
  a.beginStructure();
  a >> r.type >> r.to;
  a.endStructure();
  return a;
}

namespace {

const QString Prefix = QStringLiteral("/org/a11y/atspi/accessible");
const QString Root = Prefix + QStringLiteral("/root");
const QString Null = QStringLiteral("/org/a11y/atspi/null");
const QString Accessible = QStringLiteral("org.a11y.atspi.Accessible");
const QString Component = QStringLiteral("org.a11y.atspi.Component");
const QString Text = QStringLiteral("org.a11y.atspi.Text");
const QString Table = QStringLiteral("org.a11y.atspi.Table");
const QString TableCell = QStringLiteral("org.a11y.atspi.TableCell");
const QString Properties = QStringLiteral("org.freedesktop.DBus.Properties");
// AT-SPI's coordinates: the screen's, the window's, the parent's
enum Coords : uint { OnScreen = 0, InWindow = 1, InParent = 2 };

// the object at `path` (Qt's adaptor's paths: the app's root, else an interface's unique id)
QAccessibleInterface *at(const QString &path) {
  if (path == Root) return QAccessible::queryAccessibleInterface(qApp);
  if (!path.startsWith(Prefix + QLatin1Char('/'))) return nullptr;
  bool ok = false;
  const uint id = path.mid(Prefix.size() + 1).toUInt(&ok);
  return ok ? QAccessible::accessibleInterface(id) : nullptr;
}

// the path of `i` as Qt's adaptor gives it
QString pathOf(QAccessibleInterface *i) {
  if (!i || !i->isValid()) return Null;
  if (i->role() == QAccessible::Application) return Root;
  return Prefix + QLatin1Char('/') + QString::number(QAccessible::uniqueId(i));
}

QVariant ref(const QDBusConnection &c, QAccessibleInterface *i) {
  return QVariant::fromValue(SpiRef{c.baseService(), QDBusObjectPath(pathOf(i))});
}

EuiSpiNode *spiNode(QAccessibleInterface *i) { return static_cast<EuiSpiNode *>(i->interface_cast(spiNodeType)); }

// a cell of one of the layer's tables (EuiAccessible's cell interface), where `i` is one
QAccessibleTableCellInterface *ownCell(QAccessibleInterface *i) { return spiNode(i) ? i->tableCellInterface() : nullptr; }

// whether the running Qt's adaptor has no table cell interface of its own (it came in 6.5)
bool cellless() {
  static const bool before = QLibraryInfo::version() < QVersionNumber(6, 5);
  return before;
}

// what Qt 6.4's adaptor says `i` has (its accessibleInterfaces, word for word), for a cell to say the table cell
// interface after it
QStringList floorInterfaces(QAccessibleInterface *i) {
  QStringList all{QStringLiteral("org.a11y.atspi.Accessible")};
  QObject *o = i->object();
  const QAccessible::Role r = i->role();
  if (!i->rect().isEmpty() || (o && o->isWidgetType()) || r == QAccessible::ListItem || r == QAccessible::Cell ||
      r == QAccessible::TreeItem || r == QAccessible::Row || (o && o->inherits("QSGItem")))
    all << QStringLiteral("org.a11y.atspi.Component");
  if (r == QAccessible::Application) all << QStringLiteral("org.a11y.atspi.Application");
  if (i->actionInterface() || i->valueInterface()) all << QStringLiteral("org.a11y.atspi.Action");
  if (i->textInterface()) all << QStringLiteral("org.a11y.atspi.Text");
  if (i->editableTextInterface()) all << QStringLiteral("org.a11y.atspi.EditableText");
  if (i->valueInterface()) all << QStringLiteral("org.a11y.atspi.Value");
  if (i->tableInterface()) all << QStringLiteral("org.a11y.atspi.Table");
  return all;
}

// the table cell interface as AT-SPI has it (at-spi2-core's TableCell), for an introspection that lacks it
const char *const cellIntrospection =
    "  <interface name=\"org.a11y.atspi.TableCell\">\n"
    "    <property access=\"read\" name=\"ColumnSpan\" type=\"i\"/>\n"
    "    <property access=\"read\" name=\"Position\" type=\"(ii)\"/>\n"
    "    <property access=\"read\" name=\"RowSpan\" type=\"i\"/>\n"
    "    <property access=\"read\" name=\"Table\" type=\"(so)\"/>\n"
    "    <method name=\"GetRowHeaderCells\">\n"
    "      <arg direction=\"out\" type=\"a(so)\"/>\n"
    "    </method>\n"
    "    <method name=\"GetColumnHeaderCells\">\n"
    "      <arg direction=\"out\" type=\"a(so)\"/>\n"
    "    </method>\n"
    "    <method name=\"GetRowColumnSpan\">\n"
    "      <arg direction=\"out\" name=\"row\" type=\"i\"/>\n"
    "      <arg direction=\"out\" name=\"col\" type=\"i\"/>\n"
    "      <arg direction=\"out\" name=\"row_span\" type=\"i\"/>\n"
    "      <arg direction=\"out\" name=\"col_span\" type=\"i\"/>\n"
    "    </method>\n"
    "  </interface>\n";

// where `i` is on the screen in Qt's device-independent pixels: the layer's unrounded, else Qt's
QRectF place(QAccessibleInterface *i) {
  if (EuiSpiNode *n = spiNode(i)) return n->exactRect();
  return QRectF(i->rect());
}

// the screen's pixels to Qt's for `i`, and the corner they scale about: on X11 a reader (Orca's pointer, a magnifier)
// has the X screen's own pixels, Qt's times its scale about the screen's corner (where Qt keeps a screen's place); on
// Wayland, and elsewhere, a reader has the window's own pixels, Qt's
struct Scale {
  double ratio = 1.0;
  QPointF corner;
};
Scale scaleOf(QAccessibleInterface *i) {
  static const bool x11 = QGuiApplication::platformName() == QLatin1String("xcb");
  if (!x11) return Scale();
  QWindow *w = i ? i->window() : nullptr;
  QScreen *s = w ? w->screen() : QGuiApplication::primaryScreen();
  if (!s) return Scale();
  return Scale{w ? w->devicePixelRatio() : s->devicePixelRatio(), QPointF(s->geometry().topLeft())};
}
QRectF toScreen(QAccessibleInterface *i, const QRectF &r) {
  const Scale s = scaleOf(i);
  return QRectF(s.corner + (r.topLeft() - s.corner) * s.ratio, r.size() * s.ratio);
}
QPointF fromScreen(QAccessibleInterface *i, const QPointF &p) {
  const Scale s = scaleOf(i);
  return s.corner + (p - s.corner) / s.ratio;
}
// whole pixels: each edge to the nearest
QRect whole(const QRectF &r) {
  const int l = int(std::lround(r.left())), t = int(std::lround(r.top()));
  return QRect(l, t, int(std::lround(r.right())) - l, int(std::lround(r.bottom())) - t);
}

// the window `i` is in, as Qt's adaptor finds it (a window's or a dialog's role, or a child of the app)
QAccessibleInterface *windowOf(QAccessibleInterface *i) {
  QAccessibleInterface *app = QAccessible::queryAccessibleInterface(qApp);
  while (i && i->role() != QAccessible::Dialog && i->role() != QAccessible::Window && i->parent() != app)
    i = i->parent();
  return i;
}
// the corner `coords` count from for `i`, in the screen's pixels
QPointF origin(QAccessibleInterface *i, uint coords) {
  QAccessibleInterface *upper = coords == InWindow ? windowOf(i) : coords == InParent ? i->parent() : nullptr;
  return upper ? toScreen(upper, place(upper)).topLeft() : QPointF();
}
// `r` (Qt's pixels on the screen) where `coords` have it, in the screen's pixels
QRect extents(QAccessibleInterface *i, const QRectF &r, uint coords) {
  return whole(toScreen(i, r).translated(-origin(i, coords)));
}
// a point the reader gave in `coords` as Qt has it on the screen
QPoint fromReader(QAccessibleInterface *i, int x, int y, uint coords) {
  return fromScreen(i, QPointF(x, y) + origin(i, coords)).toPoint();
}

// Qt's relation (QAccessible::RelationFlag, by its number, which Qt 6.4 has fewer of) as AT-SPI's, the other way round
uint spiRelationOf(int qt) {
  switch (qt) {
    case 0x01: return 2;    // Label: labelled by
    case 0x02: return 1;    // Labelled: label for
    case 0x04: return 4;    // Controller: controlled by
    case 0x08: return 3;    // Controlled: controller for
    case 0x10: return 18;   // DescriptionFor: described by
    case 0x20: return 17;   // Described: description for
    case 0x40: return 10;   // FlowsFrom: flows to
    case 0x80: return 11;   // FlowsTo: flows from
    default: return 0;
  }
}

class EuiSpiAdaptor : public QDBusVirtualObject {
public:
  EuiSpiAdaptor(QDBusVirtualObject *qt, QObject *parent) : QDBusVirtualObject(parent), qt(qt) {}
  // (a cell of the layer's says the table cell interface where the running Qt's adaptor does not)
  QString introspect(const QString &path) const override {
    QString xml = qt ? qt->introspect(path) : QString();
    QAccessibleInterface *i = at(path);
    if (i && i->isValid() && ownCell(i) && !xml.contains(TableCell)) xml += QLatin1String(cellIntrospection);
    return xml;
  }
  bool handleMessage(const QDBusMessage &m, const QDBusConnection &c) override {
    if (!qt) return false;
    QAccessibleInterface *i = at(m.path());
    if (i && i->isValid() && answered(i, m, c)) return true;
    return qt->handleMessage(m, c);
  }

private:
  QPointer<QDBusVirtualObject> qt;

  static int arg(const QDBusMessage &m, int n) { return m.arguments().value(n).toInt(); }
  static uint coords(const QDBusMessage &m, int n) { return m.arguments().value(n).toUInt(); }
  static void reply(const QDBusConnection &c, const QDBusMessage &m, const QVariantList &values) {
    c.send(m.createReply(values));
  }

  bool answered(QAccessibleInterface *i, const QDBusMessage &m, const QDBusConnection &c) {
    const QString &face = m.interface();
    const QString &f = m.member();
    if (face == Properties) return property(i, f, m, c);
    if (face == Component) return component(i, f, m, c);
    if (face == Text && i->textInterface()) return text(i, f, m, c);
    if (face == Accessible) return accessible(i, f, m, c);
    if (face == Table && spiNode(i) && spiNode(i)->ownTable() && i->tableInterface()) return table(i, f, m, c);
    if (face == TableCell && ownCell(i)) return cell(i, f, m, c);
    return false;
  }

  // a web guest's document under the quick renderer: its parent the item its view hangs in (EuiGuestAccessible), which
  // holds it in the view's place as raster's view holds it, where Qt WebEngine Quick says its view
  bool property(QAccessibleInterface *i, const QString &f, const QDBusMessage &m, const QDBusConnection &c) {
    if (m.arguments().value(0).toString() == TableCell && ownCell(i)) return cellProperty(i, f, m, c);
    if (f != QLatin1String("Get") || m.arguments().value(0).toString() != Accessible ||
        m.arguments().value(1).toString() != QLatin1String("Parent"))
      return false;
    QAccessibleInterface *p = i->parent();
    QObject *o = p ? p->object() : nullptr;
    if (!o || o->isWidgetType() || !o->property("euiEmbedNode").isValid()) return false;
    reply(c, m, {QVariant::fromValue(QDBusVariant(ref(c, p->parent())))});
    return true;
  }

  // a place given or asked for, in the screen's pixels
  bool component(QAccessibleInterface *i, const QString &f, const QDBusMessage &m, const QDBusConnection &c) {
    if (f == QLatin1String("GetExtents") && coords(m, 0) <= InParent) {
      reply(c, m, {QVariant::fromValue(extents(i, place(i), coords(m, 0)))});
    } else if (f == QLatin1String("GetPosition") && coords(m, 0) <= InParent) {
      const QRect r = extents(i, place(i), coords(m, 0));
      reply(c, m, {r.x(), r.y()});
    } else if (f == QLatin1String("GetSize")) {
      const QRect r = extents(i, place(i), OnScreen);
      reply(c, m, {r.width(), r.height()});
    } else if (f == QLatin1String("Contains") && coords(m, 2) <= InParent) {
      reply(c, m, {extents(i, place(i), coords(m, 2)).contains(arg(m, 0), arg(m, 1))});
    } else if (f == QLatin1String("GetAccessibleAtPoint") && coords(m, 2) <= InParent) {
      const QPoint p = fromReader(i, arg(m, 0), arg(m, 1), coords(m, 2));
      QAccessibleInterface *found = nullptr;
      for (QAccessibleInterface *k = i->childAt(p.x(), p.y()); k; k = k->childAt(p.x(), p.y())) found = k;
      reply(c, m, {ref(c, found)});
    } else {
      return false;
    }
    return true;
  }

  // where letters are, and the letter at a point
  bool text(QAccessibleInterface *i, const QString &f, const QDBusMessage &m, const QDBusConnection &c) {
    QAccessibleTextInterface *t = i->textInterface();
    auto four = [&](const QRect &r) { reply(c, m, {r.x(), r.y(), r.width(), r.height()}); };
    if (f == QLatin1String("GetCharacterExtents") && coords(m, 1) <= InParent) {
      four(extents(i, QRectF(t->characterRect(arg(m, 0))), coords(m, 1)));
    } else if (f == QLatin1String("GetRangeExtents") && coords(m, 2) <= InParent) {
      // (as Qt's adaptor: every letter's box from the first to the end, joined)
      const int start = arg(m, 0);
      const int end = arg(m, 1) == -1 ? t->characterCount() : arg(m, 1);
      if (end <= start) {
        four(QRect(-1, -1, 0, 0));
        return true;
      }
      QRect r = t->characterRect(start);
      for (int k = start + 1; k <= end; k++) r = r | t->characterRect(k);
      four(extents(i, QRectF(r), coords(m, 2)));
    } else if (f == QLatin1String("GetOffsetAtPoint") && coords(m, 2) <= InParent) {
      reply(c, m, {t->offsetAtPoint(fromReader(i, arg(m, 0), arg(m, 1), coords(m, 2)))});
    } else {
      return false;
    }
    return true;
  }

  // a node's attributes (a heading's level)
  bool accessible(QAccessibleInterface *i, const QString &f, const QDBusMessage &m, const QDBusConnection &c) {
    if (f == QLatin1String("GetInterfaces") && ownCell(i) && cellless()) {
      reply(c, m, {floorInterfaces(i) << TableCell});
    } else     if (f == QLatin1String("GetAttributes") && spiNode(i)) {
      QMap<QString, QString> all;
      const QHash<QString, QString> said = spiNode(i)->spiAttributes();
      for (auto a = said.cbegin(); a != said.cend(); ++a) all.insert(a.key(), a.value());
      reply(c, m, {QVariant::fromValue(all)});
    } else if (f == QLatin1String("GetRelationSet") && i->object() && spiOwns(i->object())) {
      // its relations, the layer's and Qt's own
      QList<SpiRelation> all;
      auto add = [&](uint type, QAccessibleInterface *to) {
        if (!type || !to) return;
        for (SpiRelation &r : all)
          if (r.type == type) {
            r.to.append(SpiRef{c.baseService(), QDBusObjectPath(pathOf(to))});
            return;
          }
        all.append(SpiRelation{type, {SpiRef{c.baseService(), QDBusObjectPath(pathOf(to))}}});
      };
      for (const auto &r : i->relations()) add(spiRelationOf(r.second.toInt()), r.first);
      for (const auto &r : spiRelations(i->object())) add(r.first, QAccessible::queryAccessibleInterface(r.second));
      reply(c, m, {QVariant::fromValue(all)});
    } else {
      return false;
    }
    return true;
  }

  // a cell's place, spans and table, as properties (TableCell's Position, RowSpan, ColumnSpan, Table), one or all
  bool cellProperty(QAccessibleInterface *i, const QString &f, const QDBusMessage &m, const QDBusConnection &c) {
    QAccessibleTableCellInterface *k = i->tableCellInterface();
    auto valueOf = [&](const QString &name) -> QVariant {
      if (name == QLatin1String("Position")) return QVariant::fromValue(QPoint(k->rowIndex(), k->columnIndex()));
      if (name == QLatin1String("RowSpan")) return k->rowExtent();
      if (name == QLatin1String("ColumnSpan")) return k->columnExtent();
      if (name == QLatin1String("Table")) {
        QAccessibleInterface *t = k->table();
        return ref(c, t && t->tableInterface() ? t : nullptr);
      }
      return QVariant();
    };
    if (f == QLatin1String("Get")) {
      const QVariant v = valueOf(m.arguments().value(1).toString());
      if (!v.isValid()) return false;
      reply(c, m, {QVariant::fromValue(QDBusVariant(v))});
    } else if (f == QLatin1String("GetAll")) {
      QVariantMap all;
      for (const char *name : {"Position", "RowSpan", "ColumnSpan", "Table"})
        all.insert(QLatin1String(name), valueOf(QLatin1String(name)));
      reply(c, m, {all});
    } else {
      return false;
    }
    return true;
  }

  // a cell's header cells and its place with its spans
  bool cell(QAccessibleInterface *i, const QString &f, const QDBusMessage &m, const QDBusConnection &c) {
    QAccessibleTableCellInterface *k = i->tableCellInterface();
    auto refs = [&](const QList<QAccessibleInterface *> &all) {
      QList<SpiRef> out;
      for (QAccessibleInterface *h : all) out.append(SpiRef{c.baseService(), QDBusObjectPath(pathOf(h))});
      return QVariant::fromValue(out);
    };
    if (f == QLatin1String("GetRowHeaderCells")) {
      reply(c, m, {refs(k->rowHeaderCells())});
    } else if (f == QLatin1String("GetColumnHeaderCells")) {
      reply(c, m, {refs(k->columnHeaderCells())});
    } else if (f == QLatin1String("GetRowColumnSpan")) {
      reply(c, m, {k->rowIndex(), k->columnIndex(), k->rowExtent(), k->columnExtent()});
    } else {
      return false;
    }
    return true;
  }

  // a layer's table: its cells numbered row by row, as Chromium numbers an ARIA table's (Qt's adaptor numbers a table's
  // own children, which here are its rows), and a column's and a row's header the header cell in it
  bool table(QAccessibleInterface *i, const QString &f, const QDBusMessage &m, const QDBusConnection &c) {
    QAccessibleTableInterface *t = i->tableInterface();
    const int columns = t->columnCount();
    auto cell = [&](int row, int column) -> QAccessibleInterface * {
      return row >= 0 && column >= 0 && row < t->rowCount() && column < columns ? t->cellAt(row, column) : nullptr;
    };
    auto byIndex = [&](int index) { return index >= 0 && columns > 0 ? cell(index / columns, index % columns) : nullptr; };
    if (f == QLatin1String("GetIndexAt")) {
      reply(c, m, {cell(arg(m, 0), arg(m, 1)) ? arg(m, 0) * columns + arg(m, 1) : -1});
    } else if (f == QLatin1String("GetRowAtIndex")) {
      reply(c, m, {byIndex(arg(m, 0)) ? arg(m, 0) / columns : -1});
    } else if (f == QLatin1String("GetColumnAtIndex")) {
      reply(c, m, {byIndex(arg(m, 0)) ? arg(m, 0) % columns : -1});
    } else if (f == QLatin1String("GetColumnHeader")) {
      QAccessibleInterface *header = nullptr;
      for (int row = 0; row < t->rowCount() && !header; row++)
        if (QAccessibleInterface *k = cell(row, arg(m, 0)); k && k->role() == QAccessible::ColumnHeader) header = k;
      reply(c, m, {ref(c, header)});
    } else if (f == QLatin1String("GetRowHeader")) {
      QAccessibleInterface *header = nullptr;
      for (int column = 0; column < columns && !header; column++)
        if (QAccessibleInterface *k = cell(arg(m, 0), column); k && k->role() == QAccessible::RowHeader) header = k;
      reply(c, m, {ref(c, header)});
    } else {
      return false;
    }
    return true;
  }
};

QPointer<EuiSpiAdaptor> wrapper;

// Qt's adaptor, on its connection to the AT-SPI bus ("a11y"), put behind the wrapper; nothing where it is not there yet
void wrap() {
  QDBusConnection bus(QStringLiteral("a11y"));
  if (!bus.isConnected()) return;
  QObject *qt = bus.objectRegisteredAt(Prefix);
  if (!qt || qt == wrapper.data()) return;
  static bool typed = false;
  if (!typed) {
    typed = true;
    qDBusRegisterMetaType<SpiRef>();
    qDBusRegisterMetaType<QList<SpiRef>>();
    qDBusRegisterMetaType<SpiRelation>();
    qDBusRegisterMetaType<QList<SpiRelation>>();
    qDBusRegisterMetaType<QMap<QString, QString>>();
  }
  // (Qt's adaptor is the only object at its path, a virtual object of Qt's: registerVirtualObject's)
  auto *adaptor = static_cast<QDBusVirtualObject *>(qt);
  wrapper = new EuiSpiAdaptor(adaptor, adaptor);
  bus.unregisterObject(Prefix);
  bus.registerVirtualObject(Prefix, wrapper, QDBusConnection::SubPath);
}

// accessibility come on: Qt's bridge registers its adaptor as it does, so it is wrapped a turn later
class SpiActivation : public QAccessible::ActivationObserver {
public:
  void accessibilityActiveChanged(bool active) override {
    if (active) QTimer::singleShot(0, qApp, wrap);
  }
};

}  // namespace

void spiStart() {
  static SpiActivation observer;
  QAccessible::installActivationObserver(&observer);
  if (QAccessible::isActive()) QTimer::singleShot(0, qApp, wrap);
}

#else

void spiStart() {}

#endif
