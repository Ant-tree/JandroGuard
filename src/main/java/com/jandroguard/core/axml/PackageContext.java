package com.jandroguard.core.axml;

/**
 * Holds context for parsing a single package within an ARSC file.
 * Contains the current package, the main string pool, the type string pool,
 * and the key string pool.
 */
public class PackageContext {

    public final StringBlock stringpoolMain;
    public final StringBlock mTableStrings;
    public final StringBlock mKeyStrings;
    public final ARSCResTablePackage currentPackage;

    public PackageContext(ARSCResTablePackage currentPackage,
                          StringBlock stringpoolMain,
                          StringBlock mTableStrings,
                          StringBlock mKeyStrings) {
        this.currentPackage = currentPackage;
        this.stringpoolMain = stringpoolMain;
        this.mTableStrings = mTableStrings;
        this.mKeyStrings = mKeyStrings;
    }

    public int getMResId() {
        return currentPackage.mResId;
    }

    public void setMResId(int mResId) {
        currentPackage.mResId = mResId;
    }

    public String getPackageName() {
        return currentPackage.getName();
    }

    @Override
    public String toString() {
        return String.format("<PackageContext %s, %s, %s, %s>",
                currentPackage, stringpoolMain, mTableStrings, mKeyStrings);
    }
}
