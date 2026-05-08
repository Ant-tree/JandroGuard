public final class LFilledNewArrayRange {

    public FilledNewArrayRange()
    {
        return;
    }

    public static Class[] classArray()
    {
        Class[] v0_1 = new Class[4];
        v0_1[0] = String;
        v0_1[1] = Integer;
        v0_1[2] = Long;
        v0_1[3] = Object;
        return v0_1;
    }

    public static String[] largeStringArray()
    {
        String[] v0_1 = new String[7];
        v0_1[0] = "_sid";
        v0_1[1] = "item_name";
        v0_1[2] = "location_id";
        v0_1[3] = "ga_event_id";
        v0_1[4] = "_xt";
        v0_1[5] = "_eid";
        v0_1[6] = "items";
        return v0_1;
    }

    public static String[] smallStringArray()
    {
        String[] v0_1 = new String[4];
        v0_1[0] = "alpha";
        v0_1[1] = "beta";
        v0_1[2] = "gamma";
        v0_1[3] = "delta";
        return v0_1;
    }
}
