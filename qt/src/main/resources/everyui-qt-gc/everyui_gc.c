// What Scala Native's collector left in use at its last collection, for everyui-qt's `Os.afterGc` (DebugHeap.afterGc).
//
// Scala Native's API (scala.scalanative.runtime.GC) says the heap as far as it has grown, its cap and the collections'
// count and time, and nothing of what is alive. Commix keeps, from its last sweep to its next collection, the blocks
// that sweep found free and the free lines of the blocks it recycled (`blockAllocator.sweptFreeBlockCount`,
// `recycledFreeLineCount`, which the program's allocations do not take from): the rest of the heap's blocks is what
// the collection left, to the collector's 256-byte line (a line with one live object in it counts whole, and a large
// object's block its free tail), so a little over the bytes alive. Immix's counts are taken from as the program
// allocates, so by the time anything reads them they no longer say what its collection left; under Immix, Boehm and
// none this says -1, as it does before Commix's first collection. It is read only with the collector at rest, between a
// sweep and the next collection; read during one it says the figure it read last.
//
// sbt-everyui's EveryUIQtPlugin compiles this file against the very nativelib the app links (its headers, its defines:
// `everyuiQtGcProbe`), so the structures read here are the collector's own.
#include <stdatomic.h>
#include <stdint.h>
#include <stddef.h>

#if defined(SCALANATIVE_GC_COMMIX)

#include "commix/State.h"
#include "commix/Phase.h"
#include "shared/jmx.h"

// The last figure read with the collector at rest, and the collections (sweeps done) it was read after.
static _Atomic int64_t everyui_gc_after = -1;
static atomic_size_t everyui_gc_after_at = 0;

static int everyui_gc_idle(void) { return atomic_load(&heap.gcThreads.phase) == gc_idle; }

int64_t everyui_gc_after_bytes(void) {
    size_t done = jmx_stats_get_collection_total();
    if (done == 0) return -1;
    if (done == atomic_load(&everyui_gc_after_at)) return atomic_load(&everyui_gc_after);
    // read only with the collector at rest, and the same collection done before and after: a collection begun meanwhile
    // clears the counts as its sweep starts
    if (!everyui_gc_idle()) return atomic_load(&everyui_gc_after);
    uint64_t blocks = heap.blockCount;
    uint64_t free = atomic_load(&blockAllocator.sweptFreeBlockCount);
    uint64_t freeLines = atomic_load(&blockAllocator.recycledFreeLineCount);
    if (!everyui_gc_idle() || jmx_stats_get_collection_total() != done) return atomic_load(&everyui_gc_after);
    int64_t taken = free >= blocks ? 0 : (int64_t)((blocks - free) * (uint64_t)BLOCK_TOTAL_SIZE);
    int64_t after = taken - (int64_t)(freeLines * (uint64_t)LINE_SIZE);
    if (after < 0) after = 0;
    atomic_store(&everyui_gc_after, after);
    atomic_store(&everyui_gc_after_at, done);
    return after;
}

#else

int64_t everyui_gc_after_bytes(void) { return -1; }

#endif
