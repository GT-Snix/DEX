# Digix's server is started by app_process by class name, outside Android's app loader.
-keep class app.dex.digix.Server { public static void main(java.lang.String[]); }
-keep class app.dex.shell.FileService { *; }
-dontwarn javax.naming.**
-dontwarn org.bouncycastle.**
-keep class app.dex.shell.IFileService** { *; }
