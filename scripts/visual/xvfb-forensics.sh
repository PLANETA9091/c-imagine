#!/usr/bin/env bash
# THE Xvfb FORENSICS (the 15-e30s instrument — the hang mode's kernel-state
# receipt): the hung server's own state, the X socket inventory, the lock,
# the outputs, the paper's boot.log tail, the machine's free/df. Never
# raises — the abort path rides it (|| true) and the receipt names whatever
# the kernel can tell.
set +e
echo "=== [forensics] the Xvfb process state ==="
for XVP in $(pgrep -f "Xvfb :99" 2>/dev/null); do
  echo "pid=$XVP stat=$(ps -o stat= -p "$XVP" 2>/dev/null) etime=$(ps -o etime= -p "$XVP" 2>/dev/null)"
  echo "wchan=$(cat "/proc/$XVP/wchan" 2>/dev/null)"
  grep -E "^(State|Threads|VmRSS|VmSize|SigBlk|voluntary)" "/proc/$XVP/status" 2>/dev/null | head -8
  echo "fds=$(ls "/proc/$XVP/fd" 2>/dev/null | wc -l)"
  ls -l "/proc/$XVP/fd" 2>/dev/null | tail -6
done
[ -n "$(pgrep -f 'Xvfb :99' 2>/dev/null)" ] || echo "(no Xvfb :99 process)"
echo "=== [forensics] the X sockets + locks ==="
ls -la /tmp/.X11-unix/ 2>/dev/null
ls -la /tmp/.X99-lock 2>/dev/null || echo "(no /tmp/.X99-lock)"
ss -l 2>/dev/null | grep -i "X99\|6000" | head -4 || echo "(no X tcp/unix listen)"
echo "=== [forensics] the Xvfb outputs (out/err/logfile) ==="
for F in /tmp/xvfb-99.out /tmp/xvfb-99.err /tmp/xvfb-99.log; do
  if [ -f "$F" ]; then
    echo "-- $F ($(wc -c < "$F") bytes):"
    tail -20 "$F" 2>/dev/null
  else
    echo "-- $F MISSING"
  fi
done
echo "=== [forensics] the paper boot.log tail ==="
tail -12 srv-wall/boot.log 2>/dev/null || tail -12 boot.log 2>/dev/null || echo "(no boot.log found)"
echo "=== [forensics] the machine ==="
free -m 2>/dev/null | head -3
df -h /tmp / 2>/dev/null | head -4
uptime 2>/dev/null
echo "=== [forensics] the java processes ==="
ps -eo pid,stat,rss,etimes,comm --sort=-rss 2>/dev/null | head -8
echo "=== [forensics] end ==="
exit 0
