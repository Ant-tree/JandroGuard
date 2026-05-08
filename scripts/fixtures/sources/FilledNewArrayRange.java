// Tier-4 synthetic fixture: object-array literal initializer.
//
// Intent: catch DAD-pipeline regressions in the filled-new-array /
// filled-new-array-range opcode path.  Initialising an object array
// (most commonly String[]) with an inline literal of N elements
// compiles down to N const-string instructions plus one
// filled-new-array/range over the resulting register range.  Earlier
// dad/ versions stored only [c, n] (the range boundary registers) in
// the IR's args list and the DCE pass swept every middle const-string
// because nothing claimed it as "used" – the writer then emitted an
// empty array literal alongside zero value-source statements
// (observable on real APKs as a 16-line shell where the golden has
// 80+ lines).
//
// Coverage:
//
//   smallStringArray   – 4-element String[] inline literal.  Below
//                         d8's filled-new-array boundary on most
//                         versions; produces the F35c form rather
//                         than F3rc/range.
//
//   largeStringArray   – 7-element String[] inline literal.  Tips d8
//                         over the F3rc/range threshold so we
//                         exercise filled-new-array-range explicitly.
//
//   classArray         – Class[] literal, exercises the same opcode
//                         shape with a different element type.
//
// Top-level class with no package, matching the existing fixture
// style (golden filename matches simple class name).
public final class FilledNewArrayRange {

    public static String[] smallStringArray() {
        return new String[] { "alpha", "beta", "gamma", "delta" };
    }

    public static String[] largeStringArray() {
        return new String[] {
                "_sid",
                "item_name",
                "location_id",
                "ga_event_id",
                "_xt",
                "_eid",
                "items",
        };
    }

    public static Class<?>[] classArray() {
        return new Class<?>[] {
                String.class,
                Integer.class,
                Long.class,
                Object.class,
        };
    }
}
