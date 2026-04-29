package com.jandroguard.core.analysis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.core.dex.DEX;
import com.jandroguard.core.dex.ClassDefItem;
import com.jandroguard.core.dex.EncodedMethod;
import com.jandroguard.core.dex.EncodedField;
import com.jandroguard.core.dex.Instruction;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jgrapht.graph.DefaultEdge;
import org.jgrapht.graph.DefaultDirectedGraph;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * Main analysis engine.
 *
 * <p>The Analysis contains XREFs between Classes, Methods, Fields and Strings,
 * and creates BasicBlocks for each method. Multiple DEX objects can be added
 * using {@link #add(DEX)}.</p>
 *
 * <pre>
 *   DEX dex = new DEX(rawBytes);
 *   Analysis dx = new Analysis(dex);
 *   dx.createXref();
 *   // Now use dx.findClasses(), dx.findMethods(), etc.
 * </pre>
 */
public class Analysis {

    private static final Logger logger = LoggerFactory.getLogger(Analysis.class);

    private final List<DEX> vms = new ArrayList<>();
    private final Map<String, ClassAnalysis> classes = new LinkedHashMap<>();
    private final Map<String, StringAnalysis> strings = new LinkedHashMap<>();
    private final Map<EncodedMethod, MethodAnalysis> methods = new LinkedHashMap<>();
    private final Map<MethodHash, MethodAnalysis> methodHashes = new HashMap<>();

    private boolean createdXrefs = false;

    public Analysis() {
    }

    public Analysis(DEX vm) {
        if (vm != null) {
            add(vm);
        }
    }

    /**
     * Add a DEX to this Analysis.
     *
     * @param vm the DEX to add
     */
    public void add(DEX vm) {
        vms.add(vm);
        logger.info("Adding DEX file version {}", vm.getVersion());

        long tic = System.currentTimeMillis();

        int classIdx = 0;
        for (ClassDefItem currentClass : vm.getClasses()) {
            String className = currentClass.getName();
            classes.put(className, new ClassAnalysis(currentClass));
            ClassAnalysis newClass = classes.get(className);

            // Seed MethodAnalysis objects
            for (EncodedMethod method : currentClass.getMethods()) {
                MethodAnalysis ma = new MethodAnalysis(vm, method);
                methods.put(method, ma);
                newClass.addMethod(ma);

                MethodHash mHash = new MethodHash(
                        className, method.getName(), method.getDescriptor());
                methodHashes.put(mHash, ma);
            }

            // Seed FieldAnalysis objects
            for (EncodedField field : currentClass.getFields()) {
                newClass.addField(new FieldAnalysis(field));
            }

            classIdx++;
        }

        // Seed StringAnalysis
        for (String sv : vm.getStrings()) {
            strings.put(sv, new StringAnalysis(sv));
        }

        long elapsed = System.currentTimeMillis() - tic;
        logger.info("Added DEX in {}ms", elapsed);
    }

    /**
     * Create Class, Method, String and Field crossreferences for all classes.
     *
     * <p>If using multiple DEX files, call this after all DEX files have been added.</p>
     */
    public void createXref() {
        if (createdXrefs) {
            logger.error("create_xref() was already called! This will not work and may cause problems.");
            return;
        }
        createdXrefs = true;

        logger.debug("Creating Crossreferences (XREF)");
        long tic = System.currentTimeMillis();

        for (DEX vm : vms) {
            for (ClassDefItem currentClass : vm.getClasses()) {
                createXrefForClass(vm, currentClass);
            }
        }

        long elapsed = System.currentTimeMillis() - tic;
        logger.info("End of creating XREF, run time: {}ms", elapsed);
    }

    private void createXrefForClass(DEX vm, ClassDefItem currentClass) {
        String curClsName = currentClass.getName();

        for (EncodedMethod currentMethod : currentClass.getMethods()) {
            MethodAnalysis curMeth = getMethod(currentMethod);
            ClassAnalysis curCls = classes.get(curClsName);
            if (curMeth == null || curCls == null) continue;

            for (Map.Entry<Integer, Instruction> entry : currentMethod.getInstructionsIdx().entrySet()) {
                int off = entry.getKey();
                Instruction instruction = entry.getValue();
                int opValue = instruction.getOpValue();

                // 1) const-class (0x1c), new-instance (0x22)
                if (opValue == 0x1C || opValue == 0x22) {
                    int idxType = instruction.getRefIndex();
                    String typeInfo = vm.getCmType(idxType);
                    if (typeInfo == null) continue;
                    // Strip array prefix
                    while (typeInfo.startsWith("[")) {
                        typeInfo = typeInfo.substring(1);
                    }
                    if (typeInfo.isEmpty() || typeInfo.charAt(0) != 'L') continue;
                    if (typeInfo.equals(curClsName)) continue;

                    if (!classes.containsKey(typeInfo)) {
                        classes.put(typeInfo, new ClassAnalysis(new ExternalClass(typeInfo)));
                    }
                    ClassAnalysis othCls = classes.get(typeInfo);

                    curCls.addXrefTo(RefType.fromOpcode(opValue), othCls, curMeth, off);
                    othCls.addXrefFrom(RefType.fromOpcode(opValue), curCls, curMeth, off);

                    if (opValue == 0x1C) {
                        curMeth.addXrefConstClass(othCls, off);
                        othCls.addXrefConstClass(curMeth, off);
                    }
                    if (opValue == 0x22) {
                        curMeth.addXrefNewInstance(othCls, off);
                        othCls.addXrefNewInstance(curMeth, off);
                    }
                }

                // 2) invoke-* (0x6e-0x72), invoke-*/range (0x74-0x78)
                else if ((0x6E <= opValue && opValue <= 0x72) ||
                         (0x74 <= opValue && opValue <= 0x78)) {
                    int idxMeth = instruction.getRefIndex();
                    String[] methodInfo = vm.getCmMethod(idxMeth);
                    if (methodInfo == null) continue;

                    String classInfo = methodInfo[0];
                    while (classInfo.startsWith("[")) {
                        classInfo = classInfo.substring(1);
                    }
                    if (classInfo.isEmpty() || classInfo.charAt(0) != 'L') continue;

                    MethodAnalysis othMeth = resolveMethod(
                            classInfo, methodInfo[1], methodInfo[2]);
                    ClassAnalysis othCls = classes.get(classInfo);

                    curCls.addMethodXrefTo(curMeth, othCls, othMeth, off);
                    othCls.addMethodXrefFrom(othMeth, curCls, curMeth, off);

                    curCls.addXrefTo(RefType.fromOpcode(opValue), othCls, othMeth, off);
                    othCls.addXrefFrom(RefType.fromOpcode(opValue), curCls, curMeth, off);
                }

                // 3) const-string (0x1a), const-string/jumbo (0x1b)
                else if (opValue == 0x1A || opValue == 0x1B) {
                    String stringValue = vm.getCmString(instruction.getRefIndex());
                    if (stringValue == null) continue;

                    if (!strings.containsKey(stringValue)) {
                        strings.put(stringValue, new StringAnalysis(stringValue));
                    }
                    strings.get(stringValue).addXrefFrom(curCls, curMeth, off);
                }

                // 4) field access: i*op (0x52-0x5f), s*op (0x60-0x6d)
                else if (0x52 <= opValue && opValue <= 0x6D) {
                    int idxField = instruction.getRefIndex();
                    EncodedField fieldItem = vm.getEncodedFieldByIdx(idxField);
                    if (fieldItem == null) continue;

                    if ((0x52 <= opValue && opValue <= 0x58) ||
                        (0x60 <= opValue && opValue <= 0x66)) {
                        // Read access
                        curCls.addFieldXrefRead(curMeth, curCls, fieldItem, off);
                        curMeth.addXrefRead(curCls, new FieldAnalysis(fieldItem), off);
                    } else {
                        // Write access
                        curCls.addFieldXrefWrite(curMeth, curCls, fieldItem, off);
                        curMeth.addXrefWrite(curCls, new FieldAnalysis(fieldItem), off);
                    }
                }
            }
        }
    }

    // ---- Method resolution ----

    private MethodAnalysis resolveMethod(String className, String methodName, String methodDescriptor) {
        MethodHash mHash = new MethodHash(className, methodName, methodDescriptor);
        if (!methodHashes.containsKey(mHash)) {
            if (!classes.containsKey(className)) {
                classes.put(className, new ClassAnalysis(new ExternalClass(className)));
            }
            ExternalMethod meth = new ExternalMethod(className, methodName, methodDescriptor);
            MethodAnalysis ma = new MethodAnalysis(meth);
            methodHashes.put(mHash, ma);
            classes.get(className).addMethod(ma);
        }
        return methodHashes.get(mHash);
    }

    // ---- Lookup methods ----

    public MethodAnalysis getMethod(EncodedMethod method) {
        return methods.get(method);
    }

    public MethodAnalysis getMethodAnalysisByName(String className, String methodName, String descriptor) {
        MethodHash mHash = new MethodHash(className, methodName, descriptor);
        return methodHashes.get(mHash);
    }

    public boolean isClassPresent(String className) {
        return classes.containsKey(className);
    }

    public ClassAnalysis getClassAnalysis(String className) {
        return classes.get(className);
    }

    // ---- Collection getters ----

    public Collection<ClassAnalysis> getClasses() {
        return classes.values();
    }

    public Collection<MethodAnalysis> getMethods() {
        return methodHashes.values();
    }

    public Collection<FieldAnalysis> getFields() {
        List<FieldAnalysis> result = new ArrayList<>();
        for (ClassAnalysis c : classes.values()) {
            result.addAll(c.getFields());
        }
        return result;
    }

    public Collection<StringAnalysis> getStrings() {
        return strings.values();
    }

    public Map<String, StringAnalysis> getStringsAnalysis() {
        return strings;
    }

    // ---- Filtered getters ----

    public List<ClassAnalysis> getExternalClasses() {
        return classes.values().stream()
                .filter(ClassAnalysis::isExternal)
                .collect(Collectors.toList());
    }

    public List<ClassAnalysis> getInternalClasses() {
        return classes.values().stream()
                .filter(c -> !c.isExternal())
                .collect(Collectors.toList());
    }

    public List<MethodAnalysis> getInternalMethods() {
        return methodHashes.values().stream()
                .filter(m -> !m.isExternal())
                .collect(Collectors.toList());
    }

    public List<MethodAnalysis> getExternalMethods() {
        return methodHashes.values().stream()
                .filter(MethodAnalysis::isExternal)
                .collect(Collectors.toList());
    }

    // ---- Find methods (regex) ----

    public List<ClassAnalysis> findClasses(String nameRegex) {
        return findClasses(nameRegex, false);
    }

    public List<ClassAnalysis> findClasses(String nameRegex, boolean noExternal) {
        Pattern p = Pattern.compile(nameRegex);
        List<ClassAnalysis> result = new ArrayList<>();
        for (Map.Entry<String, ClassAnalysis> entry : classes.entrySet()) {
            if (noExternal && entry.getValue().isExternal()) continue;
            if (p.matcher(entry.getKey()).matches()) {
                result.add(entry.getValue());
            }
        }
        return result;
    }

    public List<MethodAnalysis> findMethods(String classname, String methodname,
                                             String descriptor, String accessflags) {
        return findMethods(classname, methodname, descriptor, accessflags, false);
    }

    public List<MethodAnalysis> findMethods(String classname, String methodname,
                                             String descriptor, String accessflags,
                                             boolean noExternal) {
        Pattern pClass = Pattern.compile(classname);
        Pattern pMethod = Pattern.compile(methodname);
        Pattern pDesc = Pattern.compile(descriptor);
        Pattern pFlags = Pattern.compile(accessflags);

        List<MethodAnalysis> result = new ArrayList<>();
        for (Map.Entry<String, ClassAnalysis> entry : classes.entrySet()) {
            if (!pClass.matcher(entry.getKey()).matches()) continue;
            for (MethodAnalysis m : entry.getValue().getMethods()) {
                if (noExternal && m.isExternal()) continue;
                if (pMethod.matcher(m.getName()).matches()
                        && pDesc.matcher(m.getDescriptor()).matches()
                        && pFlags.matcher(m.getAccessFlagsString()).matches()) {
                    result.add(m);
                }
            }
        }
        return result;
    }

    public List<StringAnalysis> findStrings(String regex) {
        Pattern p = Pattern.compile(regex);
        List<StringAnalysis> result = new ArrayList<>();
        for (Map.Entry<String, StringAnalysis> entry : strings.entrySet()) {
            if (p.matcher(entry.getKey()).matches()) {
                result.add(entry.getValue());
            }
        }
        return result;
    }

    public List<FieldAnalysis> findFields(String classname, String fieldname,
                                           String fieldtype, String accessflags) {
        Pattern pClass = Pattern.compile(classname);
        Pattern pField = Pattern.compile(fieldname);
        Pattern pType = Pattern.compile(fieldtype);
        Pattern pFlags = Pattern.compile(accessflags);

        List<FieldAnalysis> result = new ArrayList<>();
        for (Map.Entry<String, ClassAnalysis> entry : classes.entrySet()) {
            if (!pClass.matcher(entry.getKey()).matches()) continue;
            for (FieldAnalysis f : entry.getValue().getFields()) {
                EncodedField ef = f.getField();
                if (pField.matcher(ef.getName()).matches()
                        && pType.matcher(ef.getDescriptor()).matches()
                        && pFlags.matcher(ef.getAccessFlagsString()).matches()) {
                    result.add(f);
                }
            }
        }
        return result;
    }

    // ---- Android API usage ----

    public List<MethodAnalysis> getAndroidApiUsage() {
        List<MethodAnalysis> result = new ArrayList<>();
        for (ClassAnalysis cls : getExternalClasses()) {
            for (MethodAnalysis ma : cls.getMethods()) {
                if (ma.isAndroidApi()) {
                    result.add(ma);
                }
            }
        }
        return result;
    }

    // ---- Call Graph ----

    /**
     * Build a directed call graph from method cross-references.
     *
     * <p>Nodes are {@link MethodAnalysis} objects; edges represent method calls.
     * Filters can restrict which methods are included as roots.</p>
     *
     * @param classname   regex for class name filter
     * @param methodname  regex for method name filter
     * @param descriptor  regex for descriptor filter
     * @param accessflags regex for access flags filter
     * @param noIsolated  if true, skip methods with no outgoing calls
     * @param entryPoints list of class names that are entry points
     * @return directed graph of method calls
     */
    public DefaultDirectedGraph<MethodAnalysis, DefaultEdge> getCallGraph(
            String classname, String methodname, String descriptor,
            String accessflags, boolean noIsolated, List<String> entryPoints) {

        DefaultDirectedGraph<MethodAnalysis, DefaultEdge> cg =
                new DefaultDirectedGraph<>(DefaultEdge.class);

        for (MethodAnalysis m : findMethods(classname, methodname, descriptor, accessflags)) {
            if (noIsolated && m.getXrefTo().isEmpty()) {
                continue;
            }

            if (!cg.containsVertex(m)) {
                cg.addVertex(m);
            }

            for (MethodAnalysis.MethodXref xref : m.getXrefTo()) {
                MethodAnalysis callee = xref.getMethodObj();
                if (!cg.containsVertex(callee)) {
                    cg.addVertex(callee);
                }
                if (!cg.containsEdge(m, callee)) {
                    cg.addEdge(m, callee);
                }
            }
        }
        return cg;
    }

    /**
     * Build a call graph with default parameters (all methods, no filter).
     */
    public DefaultDirectedGraph<MethodAnalysis, DefaultEdge> getCallGraph() {
        return getCallGraph(".*", ".*", ".*", ".*", false, Collections.emptyList());
    }

    // ---- Permission Analysis ----

    /**
     * Load permission mapping JSON for the given API level.
     */
    private Map<String, List<String>> loadPermissionMapping(Integer apiLevel) {
        int level = (apiLevel != null) ? apiLevel : 16;

        for (int tryLevel = level; tryLevel >= 16; tryLevel--) {
            String resourcePath = "api_permission_mappings/permissions_" + tryLevel + ".json";
            try (InputStream is = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
                if (is != null) {
                    java.lang.reflect.Type type = new TypeToken<Map<String, List<String>>>() {}.getType();
                    return new Gson().fromJson(new InputStreamReader(is), type);
                }
            } catch (Exception e) {
                logger.warn("Failed to load permission mapping for level {}", tryLevel, e);
            }
        }
        return null;
    }

    /**
     * Get methods that require Android permissions.
     *
     * @param apiLevel Android API level (null for default)
     * @return list of pairs: (MethodAnalysis, list of permission strings)
     */
    public List<Map.Entry<MethodAnalysis, List<String>>> getPermissions(Integer apiLevel) {
        Map<String, List<String>> permMap = loadPermissionMapping(apiLevel);
        if (permMap == null) {
            throw new IllegalStateException("No permission mapping found for API level: " + apiLevel);
        }

        List<Map.Entry<MethodAnalysis, List<String>>> result = new ArrayList<>();
        for (ClassAnalysis cls : getExternalClasses()) {
            for (MethodAnalysis ma : cls.getMethods()) {
                if (ma.isExternal() && ma.getExternalMethod() != null) {
                    String apiName = ma.getExternalMethod().getPermissionApiName();
                    if (permMap.containsKey(apiName)) {
                        result.add(new AbstractMap.SimpleEntry<>(ma, permMap.get(apiName)));
                    }
                }
            }
        }
        return result;
    }

    /**
     * Get permissions with default API level.
     */
    public List<Map.Entry<MethodAnalysis, List<String>>> getPermissions() {
        return getPermissions(null);
    }

    /**
     * Find all methods that use a specific permission.
     *
     * @param permission the permission string (e.g. "android.permission.INTERNET")
     * @param apiLevel   Android API level (null for default)
     * @return list of MethodAnalysis objects that require the given permission
     */
    public List<MethodAnalysis> getPermissionUsage(String permission, Integer apiLevel) {
        Map<String, List<String>> permMap = loadPermissionMapping(apiLevel);
        if (permMap == null) {
            throw new IllegalStateException("No permission mapping found for API level: " + apiLevel);
        }

        Set<String> apis = new HashSet<>();
        for (Map.Entry<String, List<String>> entry : permMap.entrySet()) {
            if (entry.getValue().contains(permission)) {
                apis.add(entry.getKey());
            }
        }
        if (apis.isEmpty()) {
            throw new IllegalArgumentException("No API methods use permission: " + permission);
        }

        List<MethodAnalysis> result = new ArrayList<>();
        for (ClassAnalysis cls : getExternalClasses()) {
            for (MethodAnalysis ma : cls.getMethods()) {
                if (ma.isExternal() && ma.getExternalMethod() != null) {
                    if (apis.contains(ma.getExternalMethod().getPermissionApiName())) {
                        result.add(ma);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Find all methods that use a specific permission (default API level).
     */
    public List<MethodAnalysis> getPermissionUsage(String permission) {
        return getPermissionUsage(permission, null);
    }

    @Override
    public String toString() {
        return String.format("<Analysis VMs: %d, Classes: %d, Methods: %d, Strings: %d>",
                vms.size(), classes.size(), methods.size(), strings.size());
    }

    // ---- Internal: method hash key ----

    private static class MethodHash {
        private final String className;
        private final String methodName;
        private final String descriptor;

        MethodHash(String className, String methodName, String descriptor) {
            this.className = className;
            this.methodName = methodName;
            this.descriptor = descriptor;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MethodHash)) return false;
            MethodHash that = (MethodHash) o;
            return Objects.equals(className, that.className)
                    && Objects.equals(methodName, that.methodName)
                    && Objects.equals(descriptor, that.descriptor);
        }

        @Override
        public int hashCode() {
            return Objects.hash(className, methodName, descriptor);
        }
    }
}
