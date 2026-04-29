 class LFillArrays {
    public byte[] ba;
    public char[] ca;
    public short[] ha;
    public int[] ia;
    public String[] sa;

    FillArrays()
    {
        return;
    }

    public void someArrays()
    {
        String[] v0_0 = new byte[4];
        v0_0 = {20, 30, 40, 50};
        this.ba = v0_0;
        String[] v0_5 = new int[7];
        v0_5 = {1, 2, 3, 4, 5, 999, 10324234};
        this.ia = v0_5;
        String[] v0_7 = new char[5];
        v0_7 = {97, 98, 120, 122, 99};
        this.ca = v0_7;
        String[] v0_1 = new short[4];
        v0_1 = {5, 10, 15, 20};
        this.ha = v0_1;
        String[] v0_3 = new String[2];
        v0_3[0] = "hello";
        v0_3[1] = "world";
        this.sa = v0_3;
        return;
    }
}
