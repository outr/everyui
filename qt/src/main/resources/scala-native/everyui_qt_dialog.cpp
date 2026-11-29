// Qt's own file dialog, where there is no desktop portal (a bare X session): the portal's file chooser is the
// program's own (everyui.qt.Portal, over EveryUI's D-Bus client).

#include "everyui_qt.h"

#include <QFileDialog>
#include <QHash>

namespace eui {
namespace {

// the dialogs open, by the program's token for each
QHash<uint64_t, QFileDialog *> dialogs;

// "label\tpattern pattern ...", a line a filter, as "label (pattern pattern)"; a pattern with a "/" (a MIME type) left out
QStringList filtersOf(const QString &lines) {
  QStringList out;
  for (const QString &line : lines.split('\n', Qt::SkipEmptyParts)) {
    QStringList globs;
    for (const QString &p : line.section('\t', 1).split(' ', Qt::SkipEmptyParts))
      if (!p.contains('/')) globs << p;
    if (!globs.isEmpty()) out << line.section('\t', 0, 0) + " (" + globs.join(' ') + ")";
  }
  return out;
}

}  // namespace
}  // namespace eui

using namespace eui;

extern "C" {

// the file chooser: mode 0 a file, 1 files, 2 where to save `name`, 3 a folder. EUI_DIALOG with a = token and the
// files' paths a line each ("" where it was cancelled or closed).
int32_t eui_file_dialog(uint64_t token, int32_t mode, const char *title, const char *name, const char *filters) {
  auto *d = new QFileDialog(window, QString::fromUtf8(title ? title : ""));
  d->setOption(QFileDialog::DontUseNativeDialog, true);
  d->setFileMode(mode == 1 ? QFileDialog::ExistingFiles : mode == 2 ? QFileDialog::AnyFile
                 : mode == 3 ? QFileDialog::Directory : QFileDialog::ExistingFile);
  if (mode == 2) {
    d->setAcceptMode(QFileDialog::AcceptSave);
    d->selectFile(QString::fromUtf8(name ? name : ""));
  }
  QStringList named = filtersOf(QString::fromUtf8(filters ? filters : ""));
  if (!named.isEmpty()) d->setNameFilters(named);
  dialogs[token] = d;
  QObject::connect(d, &QFileDialog::finished, [d, token](int result) {
    dialogs.remove(token);
    QString text = result == QDialog::Accepted ? d->selectedFiles().join('\n') : QString();
    emitEvent(0, EUI_DIALOG, double(token), 0, &text);
    d->deleteLater();
  });
  d->open();
  return 0;
}

// the dialog `token` opened taken away, as cancelled
void eui_file_dialog_close(uint64_t token) {
  if (QFileDialog *d = dialogs.value(token)) d->reject();
}

}  // extern "C"
