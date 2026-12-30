#!/system/bin/sh
M=/data/adb/modules/vm_tune
STATE=/data/adb/vm_tune_profile
DEADLINE=/data/adb/vm_tune_deadline
PUB_STATE=/data/local/tmp/sched_state
PUB_DEADLINE=/data/local/tmp/sched_deadline
. $M/profiles/common.sh
migrate_keys

apply_saved() {
  p=$(cat $STATE 2>/dev/null)
  [ -z "$p" ] && p=balance
  case "$p" in performance|balance|berserk|power) ;; *) p=balance ;; esac
  sh $M/profiles/$p.sh
  echo $p > $PUB_STATE; chmod 644 $PUB_STATE
  if [ -f $DEADLINE ]; then cat $DEADLINE > $PUB_DEADLINE; chmod 644 $PUB_DEADLINE; else rm -f $PUB_DEADLINE; fi
}

apply_saved

(
  i=0
  while [ "$(getprop sys.boot_completed)" != "1" ] && [ $i -lt 180 ]; do sleep 1; i=$((i+1)); done
  sleep 5
  apply_saved
  sleep 20
  apply_saved
) &

(
  while true; do
    sleep 5
    if [ -f $DEADLINE ]; then
      dl=$(cat $DEADLINE 2>/dev/null)
      now=$(date +%s)
      if [ -n "$dl" ] && [ "$now" -ge "$dl" ]; then
        rm -f $DEADLINE $PUB_DEADLINE
        sh $M/switch.sh balance >/dev/null 2>&1
        continue
      fi
    fi
    p=$(cat $STATE 2>/dev/null)
    case "$p" in performance|balance|berserk|power) apply_freqs "$p" ;; esac
  done
) &
