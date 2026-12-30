#!/system/bin/sh
# Adaptive, normalized scheduler/VM engine (shared by profiles, switch.sh, service.sh)
# All frequency limits are percentages of each CPU cluster's cpuinfo_max_freq,
# snapped to scaling_available_frequencies; memory thresholds scale with MemTotal.
# Only root-writable sysfs/proc nodes are touched; no persist partition writes.

M=/data/adb/modules/vm_tune
CPU_ROOT=/sys/devices/system/cpu
STATE=/data/adb/vm_tune_profile
DEADLINE=/data/adb/vm_tune_deadline
PUB_STATE=/data/local/tmp/sched_state
PUB_DEADLINE=/data/local/tmp/sched_deadline
CAP_STATE=/data/adb/vm_tune_cap_idx
VOTE_STATE=/data/adb/vm_tune_cap_vote
STAT_PREV=/data/adb/vm_tune_stat_prev
DIAG=/data/local/tmp/vm_tune_diag

diag() {
  echo "$(date +%s) $1" >> "$DIAG" 2>/dev/null
  [ "$(wc -l < "$DIAG" 2>/dev/null)" -gt 40 ] && : > "$DIAG" 2>/dev/null
}

# echo "lo hi floor" percentages for a profile
band_for() {
  case "$1" in
    performance)  echo "80 90 0" ;;
    balance)      echo "65 80 0" ;;
    berserk)      echo "85 100 45" ;;
    power)        echo "40 50 0" ;;
    *)            echo "65 80 0" ;;
  esac
}

# One-time migration of legacy profile keys stored on device:
#   old conservative (A) -> performance, old performance (C) -> berserk
KEYS_MARK=/data/adb/vm_tune_keys_v2
migrate_keys() {
  [ -f "$KEYS_MARK" ] && return
  p=$(cat "$STATE" 2>/dev/null)
  case "$p" in
    conservative) echo performance > "$STATE" ;;
    performance) echo berserk > "$STATE" ;;
  esac
  p=$(cat "$PUB_STATE" 2>/dev/null)
  case "$p" in
    conservative) echo performance > "$PUB_STATE"; chmod 644 "$PUB_STATE" 2>/dev/null ;;
    performance) echo berserk > "$PUB_STATE"; chmod 644 "$PUB_STATE" 2>/dev/null ;;
  esac
  : > "$KEYS_MARK" 2>/dev/null
}

# pick_freq <space separated freqs> <target> <down|up|near>
pick_freq() {
  avail="$1"; target="$2"; mode="$3"; best=""
  for f in $avail; do
    case "$mode" in
      down)
        if [ "$f" -le "$target" ]; then
          [ -z "$best" ] || [ "$f" -gt "$best" ] && best="$f"
        fi
        ;;
      up)
        if [ "$f" -ge "$target" ]; then
          [ -z "$best" ] || [ "$f" -lt "$best" ] && best="$f"
        fi
        ;;
      *)
        if [ -z "$best" ]; then best="$f"; else
          d1=$((f - target)); [ "$d1" -lt 0 ] && d1=$((-d1))
          d2=$((best - target)); [ "$d2" -lt 0 ] && d2=$((-d2))
          [ "$d1" -lt "$d2" ] && best="$f"
        fi
        ;;
    esac
  done
  echo "$best"
}

# unique cluster max frequencies and representative cpu number
cluster_list() {
  fmaxs=""
  for d in $CPU_ROOT/cpu[0-9]*; do
    [ -d "$d/cpufreq" ] || continue
    f=$(cat "$d/cpufreq/cpuinfo_max_freq" 2>/dev/null)
    [ -n "$f" ] || continue
    case " $fmaxs " in *" $f "*) ;; *) fmaxs="$fmaxs $f" ;; esac
  done
  for f in $fmaxs; do
    for d in $CPU_ROOT/cpu[0-9]*; do
      [ -d "$d/cpufreq" ] || continue
      if [ "$(cat "$d/cpufreq/cpuinfo_max_freq" 2>/dev/null)" = "$f" ]; then
        echo "${d##*/cpu} $f"
        break
      fi
    done
  done
}

# cpu busy percentage since last call (0..100)
cpu_load_pct() {
  read -r tag u n s i w x y z rest < /proc/stat 2>/dev/null
  total=$((u + n + s + i + w + x + y + z)); idle=$((i + w))
  pt=0; pi=0
  [ -f "$STAT_PREV" ] && read -r pt pi < "$STAT_PREV" 2>/dev/null
  echo "$total $idle" > "$STAT_PREV" 2>/dev/null
  dt=$((total - pt)); di=$((idle - pi))
  if [ "$dt" -le 0 ]; then echo 0; return; fi
  busy=$(( (dt - di) * 100 / dt ))
  [ "$busy" -lt 0 ] && busy=0
  [ "$busy" -gt 100 ] && busy=100
  echo "$busy"
}

# max CPU/package temperature in Celsius (handles °C, tenths °C, milli°C)
temp_c() {
  best=-999
  for z in /sys/class/thermal/thermal_zone*/temp; do
    [ -r "$z" ] || continue
    v=$(cat "$z" 2>/dev/null)
    [ -n "$v" ] || continue
    case "$v" in *[!0-9]*) continue ;; esac
    if [ "$v" -ge 100000 ]; then c=$((v / 1000))
    elif [ "$v" -ge 10000 ]; then c=$((v / 1000))
    elif [ "$v" -ge 1000 ]; then c=$((v / 100))
    elif [ "$v" -gt 100 ]; then c=$((v / 10))
    else c=$v
    fi
    [ "$c" -gt "$best" ] && best=$c
  done
  [ "$best" -eq -999 ] && best=35
  echo "$best"
}

battery_pct() {
  v=$(dumpsys battery 2>/dev/null | sed -n 's/.*level: *\([0-9][0-9]*\).*/\1/p' | head -1)
  [ -n "$v" ] || v=100
  echo "$v"
}

# decide dynamic cap level 0=lo 1=mid 2=hi with 2-sample hysteresis
decide_idx() {
  lo="$1"; hi="$2"; load="$3"; temp="$4"; batt="$5"; prev="$6"
  vote=0
  if [ "$temp" -ge 55 ] || [ "$batt" -le 15 ]; then vote=0
  elif [ "$temp" -ge 48 ] || [ "$batt" -le 30 ]; then vote=1
  elif [ "$load" -ge 65 ]; then vote=2
  elif [ "$load" -ge 35 ]; then vote=1
  fi
  pv=$prev; pc=0
  [ -f "$VOTE_STATE" ] && read -r pv pc < "$VOTE_STATE" 2>/dev/null
  if [ "$vote" = "$pv" ]; then pc=$((pc + 1)); else pv=$vote; pc=1; fi
  if [ "$pc" -ge 2 ] && [ "$pv" != "$prev" ]; then
    new=$pv; pc=0
  else
    new=$prev
  fi
  echo "$pv $pc" > "$VOTE_STATE" 2>/dev/null
  echo "$new"
}

# apply dynamic frequency caps (called by profile scripts and service loop)
apply_freqs() {
  p="$1"
  set -- $(band_for "$p")
  lo=$1; hi=$2; floor=$3
  prev=0
  [ -f "$CAP_STATE" ] && read -r prev < "$CAP_STATE" 2>/dev/null
  case "$prev" in 0|1|2) ;; *) prev=0 ;; esac
  load=$(cpu_load_pct)
  temp=$(temp_c)
  batt=$(battery_pct)
  idx=$(decide_idx "$lo" "$hi" "$load" "$temp" "$batt" "$prev")
  echo "$idx" > "$CAP_STATE" 2>/dev/null
  mid=$(( (lo + hi) / 2 ))
  if [ "$idx" -eq 0 ]; then ratio=$lo
  elif [ "$idx" -eq 2 ]; then ratio=$hi
  else ratio=$mid
  fi

  while read -r rep fmax; do
    [ -n "$rep" ] || continue
    rdir=$CPU_ROOT/cpu$rep/cpufreq
    avail=$(cat "$rdir/scaling_available_frequencies" 2>/dev/null)
    [ -n "$avail" ] || continue
    fmin=$(cat "$rdir/cpuinfo_min_freq" 2>/dev/null)
    [ -n "$fmin" ] || fmin=0
    target_max=$(( fmax * ratio / 100 ))
    new_max=$(pick_freq "$avail" "$target_max" down)
    [ -n "$new_max" ] || new_max=$fmax
    if [ "$floor" -gt 0 ]; then
      target_min=$(( fmax * floor / 100 ))
      new_min=$(pick_freq "$avail" "$target_min" up)
      [ -n "$new_min" ] || new_min=$fmin
    else
      new_min=$fmin
    fi
    [ "$new_min" -le "$new_max" ] || new_min=$new_max
    for d in $CPU_ROOT/cpu[0-9]*; do
      [ -d "$d/cpufreq" ] || continue
      [ "$(cat "$d/cpufreq/cpuinfo_max_freq" 2>/dev/null)" = "$fmax" ] || continue
      fd="$d/cpufreq"
      [ -w "$fd/scaling_max_freq" ] || continue
      cur_min=$(cat "$fd/scaling_min_freq" 2>/dev/null)
      [ -n "$cur_min" ] || cur_min=$new_min
      if [ "$new_min" -gt "$cur_min" ]; then
        echo "$new_max" > "$fd/scaling_max_freq" 2>/dev/null
        echo "$new_min" > "$fd/scaling_min_freq" 2>/dev/null
      else
        echo "$new_min" > "$fd/scaling_min_freq" 2>/dev/null
        echo "$new_max" > "$fd/scaling_max_freq" 2>/dev/null
      fi
      rb=$(cat "$fd/scaling_max_freq" 2>/dev/null)
      [ "$rb" = "$new_max" ] || diag "cap mismatch $d want=$new_max got=$rb"
      if [ "$rep" = "0" ]; then
        echo "$new_max" > /data/local/tmp/sched_cap 2>/dev/null
        chmod 644 /data/local/tmp/sched_cap 2>/dev/null
      fi
    done
  done <<EOF
$(cluster_list)
EOF
}

pick_governor() {
  avail=$(cat "$CPU_ROOT/cpu0/cpufreq/scaling_available_governors" 2>/dev/null)
  for g in interactive schedutil ondemand performance powersave conservative; do
    case " $avail " in *" $g "*) echo "$g"; return ;; esac
  done
}

apply_io() {
  p="$1"
  if [ "$p" = "berserk" ]; then prefs="noop kyber mq-deadline bfq deadline"
  else prefs="bfq mq-deadline kyber noop deadline"
  fi
  for b in /sys/block/mmcblk0 /sys/block/mmcblk1 /sys/block/sda; do
    sf="$b/queue/scheduler"
    [ -w "$sf" ] || continue
    avail=$(cat "$sf" 2>/dev/null)
    for s in $prefs; do
      case " $avail " in *"[$s]"*|*" $s "*)
        echo "$s" > "$sf" 2>/dev/null
        break
        ;;
      esac
    done
    ra=512
    [ "$p" = "berserk" ] && [ "$b" = "/sys/block/mmcblk0" ] && ra=1024
    echo "$ra" > "$b/queue/read_ahead_kb" 2>/dev/null
  done
}

clamp() {
  v=$1; lo=$2; hi=$3
  [ "$v" -lt "$lo" ] && v=$lo
  [ "$v" -gt "$hi" ] && v=$hi
  echo "$v"
}

apply_vm() {
  p="$1"
  mem_kb=$(awk '/MemTotal/{print $2}' /proc/meminfo 2>/dev/null)
  [ -n "$mem_kb" ] || mem_kb=4194304
  mem_pages=$((mem_kb / 4))
  case "$p" in
    performance)  swap=80; mf_p=7; ef_p=13; lmk="20 25 30 35 60 88" ;;
    balance)      swap=100; mf_p=9; ef_p=13; lmk="13 18 27 35 60 88" ;;
    berserk)      swap=60; mf_p=9; ef_p=18; lmk="20 25 30 35 60 88" ;;
    power)        swap=100; mf_p=7; ef_p=9; lmk="20 25 30 35 60 88" ;;
    *)            swap=100; mf_p=9; ef_p=13; lmk="13 18 27 35 60 88" ;;
  esac
  echo "$swap" > /proc/sys/vm/swappiness 2>/dev/null
  mf=$(clamp $((mem_kb * mf_p / 1000)) 8192 65536)
  ef=$(clamp $((mem_kb * ef_p / 1000)) 16384 131072)
  echo "$mf" > /proc/sys/vm/min_free_kbytes 2>/dev/null
  echo "$ef" > /proc/sys/vm/extra_free_kbytes 2>/dev/null
  if [ -w /sys/module/lowmemorykiller/parameters/minfree ]; then
    s=""
    for perm in $lmk; do
      pg=$((mem_pages * perm / 1000))
      [ "$pg" -lt 4096 ] && pg=4096
      [ "$pg" -gt $((mem_pages * 200 / 1000)) ] && pg=$((mem_pages * 200 / 1000))
      s="${s:+$s,}$pg"
    done
    [ -n "$s" ] && echo "$s" > /sys/module/lowmemorykiller/parameters/minfree 2>/dev/null
  fi
}

# static per-profile parameters + initial dynamic cap
apply_static() {
  p="$1"
  g=$(pick_governor)
  [ -n "$g" ] && for d in $CPU_ROOT/cpu[0-9]*; do
    [ -w "$d/cpufreq/scaling_governor" ] && echo "$g" > "$d/cpufreq/scaling_governor" 2>/dev/null
  done
  apply_io "$p"
  apply_vm "$p"
  apply_freqs "$p"
}

cap_info() {
  p=$(cat "$STATE" 2>/dev/null); [ -n "$p" ] || p=balance
  set -- $(band_for "$p")
  lo=$1; hi=$2; floor=$3
  idx=0; [ -f "$CAP_STATE" ] && read -r idx < "$CAP_STATE" 2>/dev/null
  mid=$(( (lo + hi) / 2 ))
  if [ "$idx" -eq 0 ]; then ratio=$lo
  elif [ "$idx" -eq 2 ]; then ratio=$hi
  else ratio=$mid
  fi
  fmax=$(cat "$CPU_ROOT/cpu0/cpufreq/cpuinfo_max_freq" 2>/dev/null)
  cap=$(cat "$CPU_ROOT/cpu0/cpufreq/scaling_max_freq" 2>/dev/null)
  min=$(cat "$CPU_ROOT/cpu0/cpufreq/scaling_min_freq" 2>/dev/null)
  echo "profile=$p band=${lo}-${hi}% floor=${floor}% level=$idx target_ratio=${ratio}%"
  echo "fmax=$fmax cap=$cap min=$min"
  echo "load=$(cpu_load_pct)% temp=$(temp_c)C battery=$(battery_pct)%"
}
