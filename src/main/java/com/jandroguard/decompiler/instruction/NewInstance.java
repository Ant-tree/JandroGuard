package com.jandroguard.decompiler.instruction;
import java.util.*;

public class NewInstance extends IRForm {
    public NewInstance(String insType) { this.type = insType; }
    @Override public List<Object> getUsedVars() { return Collections.emptyList(); }
    @Override public void replace(Object old, IRForm n) {}
    @Override public String toString() { return "NEW(" + type + ")"; }
}
