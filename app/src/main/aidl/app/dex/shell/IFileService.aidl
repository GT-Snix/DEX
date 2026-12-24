package app.dex.shell;

// Runs inside the Digix server process (shell user, uid 2000). Paths are absolute.
interface IFileService {
    void destroy() = 16777114;
    void exit() = 1;
    String[] list(String path) = 2;
    long size(String path) = 3;
    boolean exists(String path) = 4;
    boolean mkdir(String path) = 5;
    boolean rename(String from, String to) = 6;
    boolean deleteTree(String path) = 7;
    boolean copy(String from, String to) = 8;
    String diskStats() = 9;
    boolean trimCaches() = 10;
    int count(String path) = 11;
    int version() = 12;
    String report(String name) = 13;
    String appAction(String action, String pkg) = 14;
    String applyMode(String id, String spec) = 15;
    String currentMode() = 16;
    String batteryLog() = 17;
}
