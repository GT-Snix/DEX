package app.dex.control

private fun c(s: String) = s.split(' ')

/**
 * The full list of things DEX can ask the phone about itself. Every command is fixed here and only reads.
 * [open] reports also work without Digix.
 */
enum class Report(val title: String, val about: String, val shell: List<List<String>>, val open: Boolean = false, val keep: Regex? = null) {
    PROPS("System properties", "Every build and boot setting Android publishes", listOf(c("getprop")), open = true),
    KERNEL("Kernel", "Kernel version and its build settings", listOf(c("uname -a"), c("cat /proc/version"), c("zcat /proc/config.gz"))),
    PARTITIONS("Partitions", "How the phone's flash storage is divided", listOf(c("ls -l /dev/block/by-name/"), c("cat /proc/partitions"))),
    MOUNTS("Mounts and free space", "What is mounted where", listOf(c("df -h"), c("mount"))),
    BATTERY("Battery", "Raw battery service state", listOf(c("dumpsys battery"))),
    THERMAL("Temperatures", "Every temperature sensor and cooling device", listOf(c("dumpsys thermalservice"))),
    CPU("CPU", "Processor details and recent use by process", listOf(c("cat /proc/cpuinfo"), c("dumpsys cpuinfo"))),
    MEMORY("Memory", "Memory use, by process and by kind", listOf(c("cat /proc/meminfo"), c("dumpsys -t 30 meminfo -c"))),
    PROCESSES("Processes", "Everything running right now", listOf(c("ps -A -o PID,USER,RSS,NAME"))),
    GPU("Graphics", "GPU driver, screen modes and layers", listOf(c("dumpsys SurfaceFlinger"))),
    DISPLAY("Display", "Panel, refresh rates and brightness", listOf(c("dumpsys display"))),
    SENSORS("Sensors", "Sensor hardware and which apps are using it", listOf(c("dumpsys sensorservice"))),
    CAMERA("Cameras", "Camera hardware and recent clients", listOf(c("dumpsys media.camera"))),
    DISK("Storage by app", "Android's last storage measurement", listOf(c("dumpsys diskstats"))),
    ALARMS("Alarms", "What wakes the phone up", listOf(c("dumpsys alarm"))),
    POWER("Power and wakelocks", "What is keeping the phone awake", listOf(c("dumpsys power"))),
    SERVICES("Running services", "Background services by app", listOf(c("dumpsys activity services"))),
    NETWORK("Connections", "Open network sockets", listOf(c("cat /proc/net/tcp /proc/net/tcp6 /proc/net/udp /proc/net/udp6"))),

    HEALTH("Battery health", "", listOf(c("dumpsys batterystats"), c("grep -H . /sys/class/power_supply/battery/charge_full /sys/class/power_supply/battery/charge_full_design /sys/class/power_supply/battery/cycle_count")),
        keep = Regex("battery capacity:|/charge_full|/cycle_count")),

    // Used by the control room's own screens rather than listed.
    TOP("Busiest processes", "", listOf(c("top -b -n 2 -d 1 -m 12 -s 4 -o PID,USER,RES,%CPU,ARGS"))),
    PRIVACY("Sensor access", "", listOf(c("dumpsys appops --op CAMERA"), c("dumpsys appops --op RECORD_AUDIO"), c("dumpsys appops --op FINE_LOCATION"), c("dumpsys appops --op COARSE_LOCATION")),
        // The full text is far too long to hand over. These are the only lines Apps.parseAccess reads.
        keep = Regex("^\\s+Package \\S+:|^\\s+(CAMERA|RECORD_AUDIO|FINE_LOCATION|COARSE_LOCATION) \\(|Access: \\["));

    companion object { val listed get() = entries.filter { it.about.isNotEmpty() } }
}
