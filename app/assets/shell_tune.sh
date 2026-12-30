#!/system/bin/sh
# sched_tune_v3
# Non-root (Shizuku / ADB shell) adaptive engine.
# Uses only /data/local/tmp and sysfs/proc nodes writable by the shell identity.
BASE=/data/local/tmp/schedswitch
STATE=$BASE/profile
DEADLINE=$BASE/deadline
PUB=/data/local/tmp/sched_state
PUB_DL=/data/local/tmp/sched_deadline
PUB_CAP=/data/local/tmp/sched_cap
VOTE=$BASE/vote
PREV=$BASE/stat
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
  echo "$t $id" > "$PREV" 2>/dev/null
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
  echo "$idx" > "$VOTE" 2>/dev/null
  mid=$(((lo + hi) / 2))
  if [ "$idx" -eq 0 ]; then ratio=$lo
  elif [ "$idx" -eq 2 ]; then ratio=$hi
  else ratio=$mid
  fi
  ok=0
  for d in /sys/devices/system/cpu/cpu[0-9]*; do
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
      echo "$nm" > "$fd/scaling_max_freq" 2>/dev/null
      echo "$ni" > "$fd/scaling_min_freq" 2>/dev/null
    else
      echo "$ni" > "$fd/scaling_min_freq" 2>/dev/null
      echo "$nm" > "$fd/scaling_max_freq" 2>/dev/null
    fi
    rb=$(cat "$fd/scaling_max_freq" 2>/dev/null)
    [ "$rb" = "$nm" ] && ok=1
    [ "$d" = "/sys/devices/system/cpu/cpu0" ] && echo "$rb" > "$PUB_CAP" 2>/dev/null
  done
  chmod 644 "$PUB_CAP" "$PUB" "$PUB_DL" 2>/dev/null
  [ "$ok" -eq 1 ]
}

case "$1" in
  performance|balance|berserk|power)
    if apply_caps "$1"; then
      echo "$1" > "$STATE"; chmod 644 "$STATE" 2>/dev/null
      echo "$1" > "$PUB"; chmod 644 "$PUB" 2>/dev/null
      if [ -n "$2" ]; then
        dl=$(($(date +%s) + $2))
        echo "$dl" > "$DEADLINE"; echo "$dl" > "$PUB_DL"; chmod 644 "$PUB_DL" 2>/dev/null
      else rm -f "$DEADLINE" "$PUB_DL"; fi
      echo "switched to $1"
    else
      echo "ERR:sysfs-not-writable"
      exit 1
    fi
    ;;
  tick)
    p=$(cat "$STATE" 2>/dev/null); [ -n "$p" ] || p=balance
    apply_caps "$p" || echo "ERR:sysfs-not-writable"
    ;;
  *) echo "usage: shell_tune.sh performance|balance|berserk|power [seconds] | tick" ;;
esac
