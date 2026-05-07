// Tier-4 synthetic fixture: try / catch / finally control-flow patterns.
//
// Intent: catch DAD-pipeline regressions in finally / catch handler
// linearization the moment they happen, without waiting on the
// full TestAPK corpus to surface them.  Three methods, three subtly
// different patterns:
//
//   simpleFinally    – pure try-finally, no catch.  d8 emits an
//                      implicit catch-all that re-throws after the
//                      finally body, exercising the writer's
//                      synthesized handler path.
//
//   catchFinally     – try-catch-finally where the catch and the
//                      finally share a successor; trips the
//                      "two predecessors converging on a single
//                      follow node" branch of the structuring pass.
//
//   nestedFinally    – two levels of try-finally, inner finally
//                      mutates state that the outer finally observes.
//                      Forces the writer to keep two synthesized
//                      catch-all handlers ordered correctly.
//
// Note: an earlier draft included a `return` INSIDE the try body.
// That shape (return-in-protected-scope) makes androguard's own
// decompiler hang in some releases, so the golden can't be
// generated.  We keep `return` outside any protected scope.
//
// Top-level class (no package) so androguard's golden writes
// "public class LTryFinally" – matches the existing fixture style.
public class TryFinally {

    public int simpleFinally(int x) {
        int r = x;
        try {
            r = r + 1;
        } finally {
            r = r + 100;
        }
        return r;
    }

    public int catchFinally(int x) {
        int r = x;
        try {
            r = 1 / x;
        } catch (ArithmeticException e) {
            r = -1;
        } finally {
            r = r + 100;
        }
        return r;
    }

    public int nestedFinally(int x) {
        int r = x;
        try {
            try {
                r = r + 1;
            } finally {
                r = r * 2;
            }
        } finally {
            r = r + 100;
        }
        return r;
    }
}
