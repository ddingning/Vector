# Stop a running daemon before removing its lock and data directory.
for proc in /proc/[0-9]*/cmdline; do
    [ -r "$proc" ] || continue
    cmdline=$(tr '\0' ' ' < "$proc" 2>/dev/null)
    case "$cmdline" in
        "vectord "*|"vectord")
            pid="${proc#/proc/}"
            pid="${pid%/cmdline}"
            kill -9 "$pid" 2>/dev/null
            ;;
    esac
done
rm -rf /data/adb/lspd /data/adb/lspd.lock
