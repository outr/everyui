// The editors under the quick renderer: everyui_qt_quick_editors.h.
#include "everyui_qt_quick_editors.h"

#include <QAbstractScrollArea>
#include <QEvent>
#include <QScrollBar>
#include <QTimer>

namespace eui {

namespace {

// the node a widget of an editor's (the editor, its viewport, its thin bar) belongs to
uint64_t editorOf(QObject *o) {
  for (; o; o = o->parent())
    if (uint64_t id = o->property("eui").toULongLong()) return id;
  return 0;
}

}  // namespace

void QuickEditors::watch(uint64_t id, QWidget *w) {
  if (!w || watched.value(id) == w) return;
  watched.insert(id, w);
  // its engine's own requests to be drawn again: QLineEdit's line control (updateNeeded) and QPlainTextEdit's text
  // control (updateRequest), each a QObject child of the editor named by its class. Their signals are reached by name,
  // as their classes are Qt's own (no public header), into a timer's start, which hears each change of the event loop's
  // turn once.
  auto *relay = new QTimer(w);
  relay->setSingleShot(true);
  relay->setInterval(0);
  QObject::connect(relay, &QTimer::timeout, this, [this, id] { changed(id); });
  int engine = 0;
  for (QObject *c : w->children()) {
    if (c->inherits("QWidgetLineControl"))
      engine += QObject::connect(c, SIGNAL(updateNeeded(QRect)), relay, SLOT(start())) ? 1 : 0;
    else if (c->inherits("QWidgetTextControl"))
      engine += QObject::connect(c, SIGNAL(updateRequest(QRectF)), relay, SLOT(start())) ? 1 : 0;
  }
  engines.insert(id, engine);
  // its words scrolled (the wheel, a finger, keys, the thin bar dragged), by its own bars
  if (auto *area = qobject_cast<QAbstractScrollArea *>(w)) {
    for (QScrollBar *bar : {area->verticalScrollBar(), area->horizontalScrollBar()})
      QObject::connect(bar, &QScrollBar::valueChanged, relay, [relay] { relay->start(); });
    area->viewport()->installEventFilter(this);
  }
  // the editor, and what it holds (its thin bar shown and hidden)
  w->installEventFilter(this);
  for (QObject *c : w->children())
    if (c->isWidgetType()) c->installEventFilter(this);
  QObject::connect(w, &QObject::destroyed, this, [this, id, w] {
    if (watched.value(id) == w) {
      watched.remove(id);
      engines.remove(id);
    }
  });
}

void QuickEditors::forget(uint64_t id) {
  if (QWidget *w = watched.take(id)) {
    w->removeEventFilter(this);
    for (QObject *c : w->children())
      if (c->isWidgetType()) c->removeEventFilter(this);
  }
  engines.remove(id);
}

// what changes how it looks other than its engine's drawing: the focus (its caret, its selection's colour), the pointer
// over it and the thin bar it brings, its size, being enabled, its palette, font and style; a child shown or hidden
bool QuickEditors::eventFilter(QObject *o, QEvent *e) {
  switch (e->type()) {
    case QEvent::FocusIn:
    case QEvent::FocusOut:
    case QEvent::Enter:
    case QEvent::Leave:
    case QEvent::Show:
    case QEvent::Hide:
    case QEvent::Resize:
    case QEvent::EnabledChange:
    case QEvent::PaletteChange:
    case QEvent::FontChange:
    case QEvent::StyleChange:
    case QEvent::ReadOnlyChange:
    case QEvent::LayoutDirectionChange:
    case QEvent::ActivationChange:
    case QEvent::WindowActivate:
    case QEvent::WindowDeactivate:
      if (uint64_t id = editorOf(o)) changed(id);
      break;
    default:
      break;
  }
  return false;
}

}  // namespace eui
