package com.jandroguard.decompiler.instruction;

import java.util.*;

/**
 * Base class for all IR (Intermediate Representation) forms.
 * Converted from androguard.decompiler.dad.instruction.IRForm.
 */
public class IRForm {
    protected final Map<Object, IRForm> varMap = new LinkedHashMap<>();
    protected String type;

    public boolean isCall() { return false; }
    public boolean isCond() { return false; }
    public boolean isConst() { return false; }
    public boolean isIdent() { return false; }
    public boolean isPropagable() { return true; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public boolean hasSideEffect() { return false; }
    public List<Object> getUsedVars() { return Collections.emptyList(); }
    public void replace(Object old, IRForm newForm) {}
    public void replaceLhs(IRForm newForm) {}
    public void replaceVar(Object old, IRForm newForm) {}
    public void removeDefinedVar() {}
    public IRForm getRhs() { return null; }
    public Object getLhs() { return null; }
    public void visit(Object visitor) {}
}
