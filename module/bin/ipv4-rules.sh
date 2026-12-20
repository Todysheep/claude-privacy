#!/system/bin/sh

# The owner chain always ends in REJECT. Even an allowed LAN host needs the
# verified interface and the same expiring lease as a public destination.
ipv4_rules() {
  expiry=$1 mode=$2 policy=${3:-deny}
  if [ "$mode" != block ]; then
    shift 3
    case "$policy" in
      open|deny) ;;
      deny,*) case "${policy#deny,}" in ''|*[!0-9.,]*) return 1 ;; esac ;;
      *) return 1 ;;
    esac
  fi
  printf '*filter\n-F %s\n' "$CHAIN"
  if [ "$mode" != block ] && [ "$TARGET_PACKAGE" = com.anthropic.claude ] && [ "$policy" != open ]; then
    if [ "$mode" = allow ] && [ "$policy" != deny ]; then
      hosts=${policy#deny,}
      while [ -n "$hosts" ]; do
        host=${hosts%%,*}
        printf -- '-A %s -d %s -o %s -m time --datestop %s -j RETURN\n' "$CHAIN" "$host" "$1" "$expiry"
        [ "$hosts" != "$host" ] || break
        hosts=${hosts#*,}
      done
    fi
    for range in 0.0.0.0/8 10.0.0.0/8 100.64.0.0/10 127.0.0.0/8 169.254.0.0/16 172.16.0.0/12 192.168.0.0/16 224.0.0.0/4 240.0.0.0/4; do
      printf -- '-A %s -d %s -j REJECT\n' "$CHAIN" "$range"
    done
  fi
  case "$mode" in
    probe)
      for address in "$@"; do
        printf -- '-A %s -d %s -p tcp --dport 443 -m time --datestop %s -j RETURN\n' "$CHAIN" "$address" "$expiry"
      done ;;
    allow) printf -- '-A %s -o %s -m time --datestop %s -j RETURN\n' "$CHAIN" "$1" "$expiry" ;;
    block) ;;
    *) return 1 ;;
  esac
  printf -- '-A %s -j REJECT\nCOMMIT\n' "$CHAIN"
}
