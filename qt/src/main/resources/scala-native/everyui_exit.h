// The program's exit with Qt up (everyui_exit.cpp): what the layer and its exit tell each other. Not part of the ABI
// (everyui.h). The exit asks the layer for Qt's thread and lets Qt go through the ABI's own eui_end and eui_quit; the
// layer's loop (eui_run) tells the exit as it starts, as it is over and once it has let Qt go. A program of its own may
// stand in for the layer (QtMacExitCheck's probe, which has Homebrew's Qt Widgets alone): it defines euiQtThread, eui_end
// and eui_quit, and calls the three as eui_run does.
#ifndef EVERYUI_EXIT_H
#define EVERYUI_EXIT_H

class QThread;

namespace eui {
// the layer's: Qt's thread while Qt is up (the application not yet let go), else none
QThread *euiQtThread();

// the exit's: the loop about to run (QApplication::exec)
void euiLoopStarts();
// the loop over, before Qt is let go
void euiLoopOver();
// Qt let go after the loop: where an exit asked for on another thread was handed to the loop, the process ends here,
// with that exit's status
void euiLoopLetGo();
}  // namespace eui

#endif
