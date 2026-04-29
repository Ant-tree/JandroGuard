package com.jandroguard.decompiler.instruction;
import java.util.*;

public class NopExpression extends IRForm {
    @Override public List<Object> getUsedVars() { return Collections.emptyList(); }
    @Override public Object getLhs() { return null; }
}
