 class LAnalysisTest {

    AnalysisTest()
    {
        return;
    }

    public void testCast(Object p1)
    {
        ((java.math.BigInteger) p1).doubleValue();
        return;
    }

    public void testObjectCalls()
    {
        new java.math.BigDecimal(23);
        return;
    }

    public void testStaticCalls()
    {
        System.out.println("Hello world");
        return;
    }
}
