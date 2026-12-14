# AutoPowerOff R8 rules.
# Services, receivers and the activity are kept automatically through the manifest.
# Settings are persisted by enum name, so keep enum constant names stable.
-keepclassmembers enum com.autopoweroff.app.** {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
