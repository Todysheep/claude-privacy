#!/bin/sh
set -eu
. "$(dirname "$0")/../module/bin/targets.sh"
. "$(dirname "$0")/../module/bin/ipv4-rules.sh"
target_context com.anthropic.claude
expiry=2026-12-20T00:00:08
for mode in allow probe; do
  if [ "$mode" = allow ]; then arg=tun0; else arg=192.168.0.1; fi
  rules=$(ipv4_rules "$expiry" "$mode" deny "$arg")
  for range in 10.0.0.0/8 172.16.0.0/12 192.168.0.0/16 127.0.0.0/8 169.254.0.0/16 100.64.0.0/10 0.0.0.0/8 224.0.0.0/4 240.0.0.0/4; do
    printf '%s\n' "$rules" | sed '/-j RETURN/,$d' | grep -Fxq -- "-A CP_CLAUDE -d $range -j REJECT"
  done
  printf '%s\n' "$rules" | grep -q -- "--datestop $expiry -j RETURN"
  printf '%s\n' "$rules" | tail -n 2 | grep -Fxq -- '-A CP_CLAUDE -j REJECT'
  if printf '%s\n' "$rules" | grep -q '198.18.'; then exit 1; fi
done
rules=$(ipv4_rules "$expiry" allow deny,192.168.0.5,10.2.0.4 wlan0)
for host in 192.168.0.5 10.2.0.4; do
  printf '%s\n' "$rules" | sed '/-j REJECT/,$d' | grep -Fxq -- "-A CP_CLAUDE -d $host -o wlan0 -m time --datestop $expiry -j RETURN"
done
if ipv4_rules "$expiry" probe deny,10.2.0.4 8.8.4.4 | grep -Fq '10.2.0.4'; then exit 1; fi
if ipv4_rules "$expiry" allow open wlan0 | grep -q -- '-d '; then exit 1; fi
if ipv4_rules "$expiry" allow bogus wlan0; then exit 1; fi
if ipv4_rules "$expiry" allow 'deny,10.0.0.1 -j RETURN' wlan0; then exit 1; fi
if ipv4_rules '' block | grep -q RETURN; then exit 1; fi
target_context com.anthropic.aibo
if ipv4_rules "$expiry" allow deny wlan0 | grep -q -- '-d '; then exit 1; fi
echo 'LAN isolation, scoped exceptions, probe, expiry, block and Duet passed.'
