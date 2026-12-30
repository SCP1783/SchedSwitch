#!/system/bin/sh
# sched_tune_v4
# Non-root (Shizuku / ADB shell) adaptive engine.
# Probes CPU / memory / IO writability independently (write current value back)
# and applies only the groups that are writable. Publishes results to sched_caps.
BASE=/data/local/tmp/schedswitch
STATE=$BASE/profile
DEADLINE=$BASE/deadline
PUB=/data/local/tmp/sched_state
PUB_DL=/data/local/tmp/sched_deadline
PUB_CAP=/data/local/tmp/sched_cap
PUB_CAPS=/data/local/tmp/sched_caps
VOTE=$BASE/vote
PREV=$BASE/stat
CPU_ROOT=/sys/devices/system/cpu
LMK=/sys/module/lowmemorykiller/parameters/minfree
mkdir -p $BASE 2>/dev/null

band() {
  case "$1" in
    performance) echo "80 90 0" ;;
    balance) echo "65 80 0" ;;
    berserk) echo "85 100 45" ;;
    power) echo "40 50 0" ;;
    *) echo "65 80 0" ;;
  esac
}

migrate() {
  [ -f "$BASE/keys_v2" ] && return
  for f in "$STATE" "$PUB"; do
    p=$(cat "$f" 2>/dev/null)
    case "$p" in
      conservative) echo performance > "$f" ;;
      performance) echo berserk > "$f" ;;
    esac
  done
  chmod 644 "$PUB" 2>/dev/null
  : > "$BASE/keys_v2" 2>/dev/null
}
migrate

pick() {
  avail="$1"; target="$2"; mode="$3"; best=""
  for f in $avail; do
    if [ "$mode" = "down" ]; then
      if [ "$f" -le "$target" ]; then
        if [ -z "$best" ] || [ "$f" -gt "$best" ]; then best="$f"; fi
      fi
    else
      if [ "$f" -ge "$target" ]; then
        if [ -z "$best" ] || [ "$f" -lt "$best" ]; then best="$f"; fi
      fi
    fi
  done
  echo "$best"
}

load_pct() {
  read -r tag u n s i w x y z rest < /proc/stat 2>/dev/null
  t=$((u + n + s + i + w + x + y + z)); id=$((i + w))
  pt=0; pi=0
  [ -f "$PREV" ] && read -r pt pi < "$PREV" 2>/dev/null
  { echo "$t $id" > "$PREV"; } 2>/dev/null
  dt=$((t - pt)); di=$((id - pi))
  if [ "$dt" -le 0 ]; then echo 0; return; fi
  b=$(((dt - di) * 100 / dt))
  [ "$b" -lt 0 ] && b=0; [ "$b" -gt 100 ] && b=100
  echo "$b"
}

temp_c() {
  best=35
  for z in /sys/class/thermal/thermal_zone*/temp; do
    [ -r "$z" ] || continue
    v=$(cat "$z" 2>/dev/null)
    case "$v" in *[!0-9]*) continue ;; esac
    if [ "$v" -ge 10000 ]; then c=$((v / 1000))
    elif [ "$v" -gt 100 ]; then c=$((v / 10))
    else c=$v
    fi
    [ "$c" -gt "$best" ] && best=$c
  done
  echo "$best"
}

# write-back probe: writable only if the current value can be written back unchanged
wtest() {
  f="$1"
  [ -f "$f" ] || return 1
  v=$(cat "$f" 2>/dev/null)
  [ -n "$v" ] || return 1
  { echo "$v" > "$f"; } 2>/dev/null || return 1
  return 0
}

probe_cpu() {
  any=0
  for d in $CPU_ROOT/cpu[0-9]*; do
    [ -d "$d/cpufreq" ] || continue
    if wtest "$d/cpufreq/scaling_max_freq"; then any=1; fi
  done
  echo "$any"
}

probe_mem() {
  if wtest /proc/sys/vm/swappiness; then echo 1; else echo 0; fi
}

probe_io() {
  any=0
  for b in /sys/block/*; do
    q="$b/queue"
    [ -f "$q/scheduler" ] || [ -f "$q/read_ahead_kb" ] || continue
    if wtest "$q/scheduler" || wtest "$q/read_ahead_kb"; then any=1; fi
  done
  echo "$any"
}

apply_caps() {
  p="$1"
  set -- $(band "$p")
  lo=$1; hi=$2; floor=$3
  prev=0; [ -f "$VOTE" ] && read -r prev < "$VOTE" 2>/dev/null
  load=$(load_pct); temp=$(temp_c)
  vote=0
  if [ "$temp" -ge 55 ]; then vote=0
  elif [ "$temp" -ge 48 ]; then vote=1
  elif [ "$load" -ge 65 ]; then vote=2
  elif [ "$load" -ge 35 ]; then vote=1
  fi
  pv=$prev; pc=0
  idx=$prev
  if [ "$vote" = "$pv" ]; then pc=$((pc + 1)); else pv=$vote; pc=1; fi
  if [ "$pc" -ge 2 ] && [ "$pv" != "$prev" ]; then idx=$pv; pc=0; fi
  { echo "$idx" > "$VOTE"; } 2>/dev/null
  mid=$(((lo + hi) / 2))
  if [ "$idx" -eq 0 ]; then ratio=$lo
  elif [ "$idx" -eq 2 ]; then ratio=$hi
  else ratio=$mid
  fi
  ok=0
  for d in $CPU_ROOT/cpu[0-9]*; do
    fd="$d/cpufreq"
    [ -w "$fd/scaling_max_freq" ] || continue
    fmax=$(cat "$fd/cpuinfo_max_freq" 2>/dev/null)
    fmin=$(cat "$fd/cpuinfo_min_freq" 2>/dev/null)
    avail=$(cat "$fd/scaling_available_frequencies" 2>/dev/null)
    [ -n "$fmax" ] && [ -n "$avail" ] || continue
    nm=$(pick "$avail" "$((fmax * ratio / 100))" down)
    [ -n "$nm" ] || nm=$fmax
    if [ "$floor" -gt 0 ]; then
      ni=$(pick "$avail" "$((fmax * floor / 100))" up)
      [ -n "$ni" ] || ni=$fmin
    else ni=$fmin
    fi
    [ "$ni" -le "$nm" ] || ni=$nm
    cm=$(cat "$fd/scaling_min_freq" 2>/dev/null)
    if [ "$ni" -gt "$cm" ]; then
      { echo "$nm" > "$fd/scaling_max_freq"; } 2>/dev/null
      { echo "$ni" > "$fd/scaling_min_freq"; } 2>/dev/null
    else
      { echo "$ni" > "$fd/scaling_min_freq"; } 2>/dev/null
      { echo "$nm" > "$fd/scaling_max_freq"; } 2>/dev/null
    fi
    rb=$(cat "$fd/scaling_max_freq" 2>/dev/null)
    [ "$rb" = "$nm" ] && ok=1
    [ "$d" = "/sys/devices/system/cpu/cpu0" ] && { echo "$rb" > "$PUB_CAP"; } 2>/dev/null
  done
  chmod 644 "$PUB_CAP" "$PUB" "$PUB_DL" 2>/dev/null
  [ "$ok" -eq 1 ]
}

apply_mem() {
  p="$1"
  case "$p" in
    performance) swap=80;  mf_p=7; ef_p=13; lmk="20 25 30 35 60 88" ;;
    balance)     swap=100; mf_p=9; ef_p=13; lmk="13 18 27 35 60 88" ;;
    berserk)     swap=60;  mf_p=9; ef_p=18; lmk="20 25 30 35 60 88" ;;
    power)       swap=100; mf_p=7; ef_p=9;  lmk="20 25 30 35 60 88" ;;
    *)           swap=100; mf_p=9; ef_p=13; lmk="13 18 27 35 60 88" ;;
  esac
  { echo "$swap" > /proc/sys/vm/swappiness; } 2>/dev/null
  mem_kb=$(awk '/MemTotal/{print $2}' /proc/meminfo 2>/dev/null)
  [ -n "$mem_kb" ] || mem_kb=4194304
  mem_pages=$((mem_kb / 4))
  mf=$((mem_kb * mf_p / 1000)); [ "$mf" -lt 8192 ] && mf=8192; [ "$mf" -gt 65536 ] && mf=65536
  ef=$((mem_kb * ef_p / 1000)); [ "$ef" -lt 16384 ] && ef=16384; [ "$ef" -gt 131072 ] && ef=131072
  [ -f /proc/sys/vm/min_free_kbytes ] && { echo "$mf" > /proc/sys/vm/min_free_kbytes; } 2>/dev/null
  [ -f /proc/sys/vm/extra_free_kbytes ] && { echo "$ef" > /proc/sys/vm/extra_free_kbytes; } 2>/dev/null
  if [ -f "$LMK" ]; then
    s=""
    cap=$((mem_pages * 200 / 1000))
    for perm in $lmk; do
      pg=$((mem_pages * perm / 1000))
      [ "$pg" -lt 4096 ] && pg=4096
      [ "$pg" -gt "$cap" ] && pg=$cap
      s="${s:+$s,}$pg"
    done
    [ -n "$s" ] && { echo "$s" > "$LMK"; } 2>/dev/null
  fi
  return 0
}

apply_io() {
  p="$1"
  if [ "$p" = "berserk" ]; then prefs="noop kyber mq-deadline bfq deadline"
  else prefs="bfq mq-deadline kyber noop deadline"
  fi
  for b in /sys/block/*; do
    q="$b/queue"
    sf="$q/scheduler"
    if [ -f "$sf" ]; then
      avail=$(cat "$sf" 2>/dev/null)
      for s in $prefs; do
        case " $avail " in *"[$s]"*|*" $s "*)
          { echo "$s" > "$sf"; } 2>/dev/null
          break
          ;;
        esac
      done
    fi
    if [ -f "$q/read_ahead_kb" ]; then
      ra=512
      [ "$p" = "berserk" ] && [ "$b" = "/sys/block/mmcblk0" ] && ra=1024
      { echo "$ra" > "$q/read_ahead_kb"; } 2>/dev/null
    fi
  done
  return 0
}

publish_caps() {
  { echo "cpu=$1 mem=$2 io=$3" > "$PUB_CAPS"; } 2>/dev/null
  chmod 644 "$PUB_CAPS" 2>/dev/null
  echo "cpu=$1 mem=$2 io=$3"
}

case "$1" in
  performance|balance|berserk|power)
    p=$1
    cpu_ok=0; mem_ok=0; io_ok=0
    if apply_caps "$p"; then cpu_ok=1; fi
    if [ "$(probe_mem)" = "1" ]; then mem_ok=1; apply_mem "$p"; fi
    if [ "$(probe_io)" = "1" ]; then io_ok=1; apply_io "$p"; fi
    publish_caps $cpu_ok $mem_ok $io_ok >/dev/null
    if [ "$cpu_ok" -eq 0 ] && [ "$mem_ok" -eq 0 ] && [ "$io_ok" -eq 0 ]; then
      echo "ERR:sysfs-not-writable"
      exit 1
    fi
    echo "$p" > "$STATE"; chmod 644 "$STATE" 2>/dev/null
    echo "$p" > "$PUB"; chmod 644 "$PUB" 2>/dev/null
    if [ -n "$2" ]; then
      dl=$(($(date +%s) + $2))
      echo "$dl" > "$DEADLINE"; echo "$dl" > "$PUB_DL"; chmod 644 "$PUB_DL" 2>/dev/null
    else rm -f "$DEADLINE" "$PUB_DL"; fi
    echo "switched to $p cpu=$cpu_ok mem=$mem_ok io=$io_ok"
    ;;
  caps)
    publish_caps $(probe_cpu) $(probe_mem) $(probe_io)
    ;;
  tick)
    p=$(cat "$STATE" 2>/dev/null); [ -n "$p" ] || p=balance
    c=$(cat "$PUB_CAPS" 2>/dev/null)
    apply_caps "$p" || echo "ERR:sysfs-not-writable"
    case "$c" in *mem=1*) apply_mem "$p" ;; esac
    case "$c" in *io=1*) apply_io "$p" ;; esac
    ;;
  *) echo "usage: shell_tune.sh performance|balance|berserk|power [seconds] | caps | tick" ;;
esac
