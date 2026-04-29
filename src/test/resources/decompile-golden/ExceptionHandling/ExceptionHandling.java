public class LExceptionHandling {

    public ExceptionHandling()
    {
        return;
    }

    public void differentExceptions(int p3)
    {
        if (p3 != 42) {
            throw new AnotherException("must provide the answer");
        } else {
            throw new SomeException("42 is the answer");
        }
    }

    public int mightThrowSomething(int p3)
    {
        if (p3 != 42) {
            return (p3 * 2);
        } else {
            throw new AnotherException("42 was not found");
        }
    }

    public void someMethod()
    {
        throw new SomeException("This is an exception!");
    }
}
