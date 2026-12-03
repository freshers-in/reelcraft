# Project-specific R8 rules for PhotoReel Maker.
# Media3, Compose, Coil and AndroidX ship their own consumer rules; only app-specific
# rules belong here.

# Keep line numbers for readable crash reports, but hide the original source file name.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Model enums are looked up by name when restoring saved state.
-keepclassmembers enum com.reelcraft.photoreel.data.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
