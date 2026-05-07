// Tier-4 synthetic fixture: synchronized method / block patterns.
//
// Intent: catch DAD-pipeline regressions in monitor-enter / monitor-
// exit handling.  javac compiles every `synchronized` block into a
// monitor-enter + try { body } finally { monitor-exit } shape, and
// for `synchronized` methods d8 emits the same idiom around the
// whole body.  That makes these fixtures a sensitive probe for the
// writer's try-finally lowering AND the post-SSA cleanup of the
// monitor-exit register usage.
//
//   syncMethod          – instance method marked `synchronized`.  The
//                          monitor target is `this`.
//
//   syncBlock           – explicit `synchronized (lock)` block whose
//                          body computes a local; the return follows
//                          the block, NOT inside it.  An earlier
//                          draft returned from inside the block;
//                          that pattern duplicates monitor-exit on
//                          the normal and exception edges and made
//                          androguard's own decompiler hang, so we
//                          keep the return outside the monitor
//                          envelope here.
//
//   syncBlockMutating   – `synchronized` block that mutates a local
//                          across two statements before falling off,
//                          then returns AFTER the monitor-exit.  Tests
//                          that the writer doesn't fold the
//                          monitor-exit into the assignment expression.
//
// Top-level class with no package, matching the existing fixture
// style (golden filename matches simple class name).
public class Synchronized {

    private final Object lock = new Object();

    public synchronized int syncMethod(int x) {
        return x + 1;
    }

    public int syncBlock(int x) {
        int r;
        synchronized (lock) {
            r = x + 1;
        }
        return r;
    }

    public int syncBlockMutating(int x) {
        synchronized (lock) {
            x = x + 1;
            x = x * 2;
        }
        return x;
    }
}
