# Extract the directory path and change directory 
MODDIR="${0%/*}"
cd "$MODDIR" || exit 1

# A KernelSU soft reboot replays this script while the daemon started by the previous one may
# still be alive (and an uninstall may also have deleted its lock file underneath it). Stop any
# existing daemon first so two instances cannot claim the same rendezvous service name.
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

# A root manager runs this script with its own busybox, but a manual bootstrap has nothing in
# front of it except Android's utilities, so this is written for toybox's unshare: it makes a
# mount namespace with -m and takes no propagation flag. The namespace therefore marks its own
# root slave before handing over, which is what keeps the daemon's dex2oat bind-mounts out of
# the global one.
unshare -m /system/bin/sh -c '
    mount -o rslave none / || echo "vector: this mount namespace stays shared" >&2
    exec "$0" "$@"
' "$MODDIR/daemon" "$@" &
