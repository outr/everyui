// The quick renderer's window: everyui_qt_quick_window.h.
#include "everyui_qt_quick_window.h"

#include <QApplication>
#include <QCloseEvent>
#include <QMouseEvent>
#include <QResizeEvent>
#include <QSurfaceFormat>
#include <QTimer>

// The widget the last press went down on, which has the pointer's moves and its release (QtWidgets' own, exported for
// QQuickWidget). Qt lets it go as the last button is released, but not for a window that is never on the screen
// (WA_DontShowOnScreen): it takes that for one shown in a QGraphicsView, whose proxy tracks the buttons itself
// (QApplicationPrivate::sendMouseEvent), and the press's widget went on having every move.
extern QWidget *qt_button_down;

namespace eui {

QObject *EuiQuickWindow::focusObject() const {
  QWindow *w = model->windowHandle();
  QObject *o = w ? w->focusObject() : nullptr;
  if (!o || (o->isWidgetType() && o->property("euiGuest").isValid())) return QQuickWindow::focusObject();
  return o;
}

bool EuiQuickWindow::handed(QEvent::Type type) {
  switch (type) {
    case QEvent::MouseButtonPress:
    case QEvent::MouseButtonRelease:
    case QEvent::MouseButtonDblClick:
    case QEvent::MouseMove:
    case QEvent::Wheel:
    case QEvent::KeyPress:
    case QEvent::KeyRelease:
    case QEvent::Enter:
    case QEvent::Leave:
    case QEvent::TouchBegin:
    case QEvent::TouchUpdate:
    case QEvent::TouchEnd:
    case QEvent::TouchCancel:
    case QEvent::TabletPress:
    case QEvent::TabletMove:
    case QEvent::TabletRelease:
    case QEvent::TabletEnterProximity:
    case QEvent::TabletLeaveProximity:
    case QEvent::NativeGesture:
    case QEvent::ContextMenu:
    case QEvent::DragEnter:
    case QEvent::DragMove:
    case QEvent::DragLeave:
    case QEvent::Drop:
      return true;
    default:
      return false;
  }
}

EuiQuickWindow::EuiQuickWindow(QWidget *model) : model(model) {
  // its swaps paced by the compositor (Qt Quick's own default, an interval of 1), whatever eui_share_gl asked of the
  // default format for raster's windows composed through the RHI (0, so that raster's painting thread never waits):
  // Qt Quick's render thread is its own and is meant to wait there. Unpaced, it drew ahead of the compositor (some 118
  // frames a second on a 60 Hz output), every buffer handed over; where the compositor went with them it waited for
  // their release for ever (nvidia's egl-wayland2: drmSyncobjTimelineWait under eglSwapBuffers), and Qt's reconnect,
  // letting EGL go, waited for it in turn: the app hung after KWin restarted (QtDisplaySpec, about one run in three)
  QSurfaceFormat paced = requestedFormat();
  paced.setSwapInterval(1);
  setFormat(paced);
  // minimised, maximised or restored, by the system or the program (which Qt tells by this alone, with no event): its
  // being away and its place may have changed (EUI_PRESENCE, EUI_PLACED)
  QObject::connect(this, &QWindow::windowStateChanged, this, [this](Qt::WindowState) {
    if (property("euiPopup").isValid()) return;
    presenceOf(winAt(this->model));
    emitEvent(rootNow(this->model), EUI_PLACED, 0, 0);
    motionsNow();
  });
}

// where it is while neither maximised nor full screen, what it is restored to: read once the system's events of the
// moment are handled, as a system that maximises a window may resize it before it says it is maximised
void EuiQuickWindow::keepNormal() {
  if (keeping) return;
  keeping = true;
  QTimer::singleShot(0, this, [this] {
    keeping = false;
    if (asked.isValid()) {   // (its own resize asked, and not yet had: kept as asked)
      if (size() != asked) return;
      asked = QSize();
    }
    if (!(windowStates() & (Qt::WindowMaximized | Qt::WindowFullScreen | Qt::WindowMinimized)))
      normal = QRect(frameGeometry().topLeft(), size());
  });
}

bool EuiQuickWindow::event(QEvent *e) {
  if (e->type() == QEvent::Show) placeModel();   // (where it was put before it was shown)
  // a person's input: the model's window's, which finds the widget under the pointer (its grab, its enter and leave,
  // its double clicks and context menu) or with the focus, as raster's window does, as the system's (spontaneous, as it
  // came: Qt's own handing on goes through notify too, QTest's included), so a wheel's turn goes up what it is over and
  // a key is no replayed one; the event's acceptance is what that window made of it (an unaccepted touch then comes
  // back as the mouse, as Qt makes it for any window). An embed's guest has it from there (Input::toGuest, `deliver`).
  if (handed(e->type()))
    if (QWindow *to = model->windowHandle()) {
      QCoreApplication::instance()->notify(to, e);
      if (e->type() == QEvent::MouseButtonRelease && !static_cast<QMouseEvent *>(e)->buttons()) {
        qt_button_down = nullptr;
        // the enter and leave a drag held back, made as it is let go, as raster's window makes them (for a window it
        // takes for a widget in a QGraphicsView, Qt makes none at a release, and they came with the next move): a move
        // with no button where it was let go, handed on as the release was, which finds what is under the pointer
        // now and makes them; the move itself goes no further (`releaseMove`: Input lets it go by)
        auto *m = static_cast<QMouseEvent *>(e);
        QMouseEvent move(QEvent::MouseMove, m->position(), m->scenePosition(), m->globalPosition(), Qt::NoButton,
                         Qt::NoButton, m->modifiers(), m->pointingDevice());
        move.setTimestamp(m->timestamp());
        releaseMove = true;
        QCoreApplication::instance()->notify(to, &move);
        releaseMove = false;
      }
      return true;
    }
  // a popup's (eui_popup): no window of the app's, told nothing of a window's; losing the focus is its node's
  // EUI_POPUP, as raster's popup is told
  if (const QVariant p = property("euiPopup"); p.isValid()) {
    if (e->type() == QEvent::UpdateRequest) frameDueNow();
    if (e->type() == QEvent::FocusOut) emitEvent(p.toULongLong(), EUI_POPUP, 0, 0);
    if (e->type() == QEvent::Close) {   // (not the app's to close: let go as the popup closes)
      e->ignore();
      return true;
    }
    if (e->type() == QEvent::Expose || e->type() == QEvent::Show || e->type() == QEvent::Hide) motionsNow();
    return QQuickWindow::event(e);
  }
  // each told with its window's root, the window it is (DESIGN.md: "Several windows in one runtime")
  switch (e->type()) {
    case QEvent::UpdateRequest:
      frameDueNow();   // the program's frame first, then the scene graph's, which draws what it changed
      break;
    case QEvent::Close:   // asked first: the program may hold it (Platform.leaveGuard); then closing for good
      if (!closingNow(model)) {
        e->ignore();
        return true;
      }
      model->hide();
      closedNow(model);   // the last window ends the app, unless something keeps it going
      break;
    case QEvent::FocusIn:
    case QEvent::FocusOut:
      emitEvent(rootNow(model), EUI_WINDOW_FOCUS, e->type() == QEvent::FocusIn ? 1 : 0, 0);
      break;
    case QEvent::ScreenChangeInternal:
      emitEvent(rootNow(model), EUI_PLACED, 0, 0);   // on another screen
      break;
    case QEvent::Expose:
    case QEvent::Show:
    case QEvent::Hide:
      motionsNow();   // shown, covered or minimised: its motions run or rest
      presenceOf(winAt(model));   // and shown or not, by its exposure
      break;
    default:
      break;
  }
  return QQuickWindow::event(e);
}

// raster's tree sized with it: its root's widget, and the program told (EuiWindow's own resize does both)
void EuiQuickWindow::resizeEvent(QResizeEvent *e) {
  QQuickWindow::resizeEvent(e);
  keepNormal();
  if (model->size() != e->size()) model->resize(e->size());
  if (property("euiPopup").isValid()) {   // (a popup's: its own root)
    const uint64_t p = property("euiPopup").toULongLong();
    if (View *v = viewOf(p)) v->touched(p);
    return;
  }
  if (const uint64_t r = rootNow(model))
    if (View *v = viewOf(r)) v->touched(r);
  emitEvent(rootNow(model), EUI_PLACED, 0, 0);
}

// the model placed where this window is on the screen, so a point of the screen is the same point of both (a popup's
// place, a widget's own reading of where the pointer is, where a screen reader is told an editor is: Qt's own editors
// say where their widgets are): its widget, and its own native window, which Qt places only as asked, as it is never shown
// (a window put somewhere before it is shown is told no move as it is shown)
void EuiQuickWindow::placeModel() {
  if (model->pos() != position()) model->move(position());
  if (QWindow *m = model->windowHandle(); m && m->position() != position()) m->setPosition(position());
}

// moved on the screen: its place changed (EUI_PLACED)
void EuiQuickWindow::moveEvent(QMoveEvent *e) {
  QQuickWindow::moveEvent(e);
  keepNormal();
  placeModel();
  if (!property("euiPopup").isValid()) emitEvent(rootNow(model), EUI_PLACED, 0, 0);
}

}  // namespace eui
