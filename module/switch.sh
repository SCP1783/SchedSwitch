#!/system/bin/sh
M=/data/adb/modules/vm_tune
STATE=/data/adb/vm_tune_profile
DEADLINE=/data/adb/vm_tune_deadline
PUB_STATE=/data/local/tmp/sched_state
PUB_DEADLINE=/data/local/tmp/sched_deadline
. $M/profiles/common.sh
migrate_keys

case "$1" in
  performance|balance|berserk|power)
    p=$1
    if [ ! -w $CPU_ROOT/cpu0/cpufreq/scaling_max_freq ]; then
      echo "ERR:sysfs-not-writable"
      exit 1
    fi
    sh $M/profiles/$p.sh
    echo $p > $STATE
    echo $p > $PUB_STATE; chmod 644 $PUB_STATE
    if [ -n "$2" ]; then
      now=$(date +%s)
      dl=$((now + $2))
      echo $dl > $DEADLINE
      echo $dl > $PUB_DEADLINE; chmod 644 $PUB_DEADLINE
      echo "switched to $p, timer ${2}s, revert to balance"
    else
      rm -f $DEADLINE $PUB_DEADLINE
      echo "switched to $p"
    fi
    ;;
  status)
    cap_info
    echo "deadline=$(cat $DEADLINE 2>/dev/null)"
    echo "gov=$(cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_governor 2>/dev/null)"
    echo "sched0=$(cat /sys/block/mmcblk0/queue/scheduler 2>/dev/null)"
    echo "swappiness=$(cat /proc/sys/vm/swappiness 2>/dev/null)"
    echo "minfree=$(cat /sys/module/lowmemorykiller/parameters/minfree 2>/dev/null)"
    ;;
  *)
    echo "usage: switch.sh performance|balance|berserk|power [seconds] | status"
    ;;
esac
