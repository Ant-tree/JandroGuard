public class LFieldsTest {
    public static String cfield;
    public String afield;
    private String bfield;

    static FieldsTest()
    {
        FieldsTest.cfield = "i am static";
        return;
    }

    public FieldsTest()
    {
        this.afield = "hello world";
        this.bfield = "sdf";
        return;
    }

    public void foonbar()
    {
        System.out.println(this.afield);
        System.out.println(this.bfield);
        this.afield = "hello mars";
        System.out.println(this.afield);
        System.out.println(FieldsTest.cfield);
        return;
    }
}
