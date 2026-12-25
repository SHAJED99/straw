# Commons Compress registers ZIP extra fields through reflective no-arg
# construction. Fresh installs use this path to unpack the bundled engine.
-keep class * implements org.apache.commons.compress.archivers.zip.ZipExtraField {
    public <init>();
}
