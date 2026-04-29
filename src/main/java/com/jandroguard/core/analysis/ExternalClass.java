package com.jandroguard.core.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ExternalClass is used for all classes not defined in the DEX file.
 * These are classes referenced but defined externally (e.g., Android framework classes).
 */
public class ExternalClass {

    private final String name;
    private final List<ExternalMethod> methods = new ArrayList<>();

    public ExternalClass(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public List<ExternalMethod> getMethods() {
        return Collections.unmodifiableList(methods);
    }

    public void addMethod(ExternalMethod method) {
        methods.add(method);
    }

    /**
     * External classes have no interfaces.
     */
    public List<String> getInterfaces() {
        return Collections.emptyList();
    }

    /**
     * External classes always extend Object.
     */
    public String getSuperclassName() {
        return "Ljava/lang/Object;";
    }

    @Override
    public String toString() {
        return "<ExternalClass " + name + ">";
    }
}
