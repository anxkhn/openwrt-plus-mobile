package com.tutpro.baresip.router.data

import com.tutpro.baresip.router.domain.VoipCredentials

object RouterScriptBuilder {

    fun unlockUiAndDebloatScript(): String = """
set -e
/usr/bin/ccctest -f /proc/self/fd/0 2>&1 <<'CCC' || true
RDMNAME config;
REQUEST;
SEL InternetGatewayDevice.DeviceInfo;
SET X_5067F0_DebugVersionFlag boolean 1;
SEND;
CCC

startup=/etc/rc.local
[ -f "${'$'}startup" ] || printf '#!/bin/sh\n\nexit 0\n' > "${'$'}startup"
if ! grep -q 'X_5067F0_DebugVersionFlag' "${'$'}startup"; then
  tmp=/tmp/rc.local.new.${'$'}${'$'}
  cat > "${'$'}tmp" <<'RCLOCAL'
#!/bin/sh
# BEGIN_UNLOCK_UI
(
  sleep 20
  /usr/bin/ccctest -f /proc/self/fd/0 <<'CCC'
RDMNAME config;
REQUEST;
SEL InternetGatewayDevice.DeviceInfo;
SET X_5067F0_DebugVersionFlag boolean 1;
SEND;
CCC
) </dev/null >/tmp/unlock-ui.log 2>&1 &
# END_UNLOCK_UI
RCLOCAL
  tail -n +2 "${'$'}startup" >> "${'$'}tmp"
  mv -f "${'$'}tmp" "${'$'}startup"
  chmod +x "${'$'}startup"
fi

if ! grep -q '# BEGIN_AIRTEL_REMOTE_BLOCK' /etc/dnsmasq.conf 2>/dev/null; then
  cat >> /etc/dnsmasq.conf <<'EOF'

# BEGIN_AIRTEL_REMOTE_BLOCK
address=/tms.airtelbroadband.in/0.0.0.0
address=/verne.corteca.airtelbroadband.in/0.0.0.0
address=/broadband-mqtt.airtel.com/0.0.0.0
# END_AIRTEL_REMOTE_BLOCK
EOF
  killall -HUP dnsmasq 2>/dev/null || true
fi
echo "UNLOCK_UI_AND_DEBLOAT_OK"
""".trimIndent()

    fun installAlpineOsScript(): String = """
set -e
mkdir -p /tmp/app/alpine /tmp/app/bin /tmp/app/shared /tmp/app/addons
if [ ! -f /tmp/app/alpine/etc/alpine-release ]; then
  BASE="https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/aarch64/"
  FILE=${'$'}(wget -qO- "${'$'}{BASE}latest-releases.yaml" | awk '/flavor: alpine-minirootfs/{f=1} f && /file:/{print ${'$'}2; exit}')
  if [ -z "${'$'}FILE" ]; then
    echo "Could not resolve latest Alpine minirootfs" >&2
    exit 1
  fi
  echo "Downloading ${'$'}{BASE}${'$'}{FILE}..."
  wget -qO- "${'$'}{BASE}${'$'}{FILE}" | tar xzf - -C /tmp/app/alpine
fi

cat > /tmp/app/bin/pi <<'EOF'
#!/bin/sh
set -e
ROOT=/tmp/app/alpine
mkdir -p "${'$'}ROOT/proc" "${'$'}ROOT/sys" "${'$'}ROOT/dev" "${'$'}ROOT/dev/pts" "${'$'}ROOT/mnt/app" "${'$'}ROOT/mnt/usb"
grep -q " ${'$'}ROOT/proc " /proc/mounts || mount -t proc proc "${'$'}ROOT/proc"
grep -q " ${'$'}ROOT/sys " /proc/mounts || mount -t sysfs sysfs "${'$'}ROOT/sys"
grep -q " ${'$'}ROOT/dev " /proc/mounts || mount --bind /dev "${'$'}ROOT/dev"
grep -q " ${'$'}ROOT/dev/pts " /proc/mounts || mount --bind /dev/pts "${'$'}ROOT/dev/pts"
grep -q " ${'$'}ROOT/mnt/app " /proc/mounts || mount --bind /tmp/app/shared "${'$'}ROOT/mnt/app"
printf "nameserver 1.1.1.1\nnameserver 8.8.8.8\n" > "${'$'}ROOT/etc/resolv.conf"
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
export HOME=/root
export TERM="${'$'}{TERM:-xterm-256color}"
if [ ${'$'}# -eq 0 ]; then
  exec /usr/sbin/chroot "${'$'}ROOT" /bin/sh -l
else
  exec /usr/sbin/chroot "${'$'}ROOT" /bin/sh -lc "${'$'}*"
fi
EOF
chmod +x /tmp/app/bin/pi
/tmp/app/bin/pi "apk update && apk add --no-cache bash python3 curl ca-certificates iptables-legacy iptables iw"
echo "ALPINE_OK:${'$'}(cat /tmp/app/alpine/etc/alpine-release)"
""".trimIndent()

    fun setupAirtelPhoneScript(creds: VoipCredentials, gatewayIp: String): String {
        val safePhone = sanitizeConfValue(creds.phoneNumber)
        val safeAuthUser = sanitizeConfValue(creds.authUserName)
        val safeAuthPass = sanitizeConfValue(creds.authPassword)
        val safeRegistrar = sanitizeConfValue(creds.registrarServer)
        val safeProxy = sanitizeConfValue(creds.outboundProxy)
        val safeStandby = sanitizeConfValue(creds.standbyOutboundProxy)
        val safeSubnet = sanitizeConfValue(creds.imsSubnet)
        val safeLanUser = sanitizeConfValue(creds.localSipUser)
        val safeLanPass = sanitizeConfValue(creds.localSipPass)
        val safeGateway = sanitizeConfValue(gatewayIp)
        val lanPort = creds.localSipPort

        val standbyMatchLine = if (safeStandby.isNotBlank()) "match=$safeStandby\n" else ""

        return """
set -e
/tmp/app/bin/pi "apk info -e asterisk >/dev/null 2>&1 || apk add --no-cache asterisk"

VOIP_IP=${'$'}(ip -4 -o addr show dev nas0_660 2>/dev/null | awk '{split(${'$'}4,a,"/"); print a[1]; exit}')
VOIP_GW=${'$'}(ip route show dev nas0_660 2>/dev/null | awk '/via/{print ${'$'}3; exit}')
if [ -z "${'$'}VOIP_GW" ]; then
  VOIP_GW=${'$'}(awk '${'$'}6=="nas0_660"{print ${'$'}1; exit}' /proc/net/arp 2>/dev/null)
fi
[ -n "${'$'}VOIP_IP" ] || VOIP_IP="0.0.0.0"

mkdir -p /tmp/app/alpine/etc/asterisk /tmp/app/bin

cat > /tmp/app/alpine/etc/asterisk/modules.conf <<'MODEOF'
[modules]
autoload=no
load=res_pjproject.so
load=res_pjsip.so
load=res_pjsip_session.so
load=res_pjsip_outbound_registration.so
load=res_pjsip_authenticator_digest.so
load=res_pjsip_endpoint_identifier_user.so
load=res_pjsip_endpoint_identifier_ip.so
load=res_pjsip_registrar.so
load=res_pjsip_caller_id.so
load=res_pjsip_sdp_rtp.so
load=res_pjsip_dtmf_info.so
load=res_pjsip_nat.so
load=res_rtp_asterisk.so
load=chan_pjsip.so
load=pbx_config.so
load=app_dial.so
load=codec_alaw.so
load=codec_ulaw.so
load=format_pcm.so
MODEOF

cat > /tmp/app/alpine/etc/asterisk/pjsip.conf <<PJEOF
[transport-ims]
type=transport
protocol=udp
bind=${'$'}{VOIP_IP}:5062

[transport-lan]
type=transport
protocol=udp
bind=$safeGateway:$lanPort

[airtel-reg]
type=registration
transport=transport-ims
outbound_auth=airtel-auth
server_uri=sip:$safeRegistrar
client_uri=sip:$safeAuthUser
outbound_proxy=sip:$safeProxy:5060\;lr
contact_user=$safePhone
retry_interval=60
expiration=1800

[airtel-auth]
type=auth
auth_type=userpass
username=$safeAuthUser
password=$safeAuthPass

[airtel-aor]
type=aor
contact=sip:$safeProxy:5060

[airtel-trunk]
type=endpoint
transport=transport-ims
context=from-airtel
disallow=all
allow=alaw
allow=ulaw
outbound_auth=airtel-auth
outbound_proxy=sip:$safeProxy:5060\;lr
aors=airtel-aor
from_user=$safePhone
from_domain=$safeRegistrar
dtmf_mode=rfc4733
rtp_symmetric=yes
force_rport=yes
rewrite_contact=yes

[airtel-identify]
type=identify
endpoint=airtel-trunk
match=$safeProxy
$standbyMatchLine
[$safeLanUser]
type=endpoint
transport=transport-lan
context=from-lan
disallow=all
allow=alaw
allow=ulaw
auth=${safeLanUser}-auth
aors=$safeLanUser
dtmf_mode=rfc4733
rtp_symmetric=yes
force_rport=yes
rewrite_contact=yes

[${safeLanUser}-auth]
type=auth
auth_type=userpass
username=$safeLanUser
password=$safeLanPass

[$safeLanUser]
type=aor
max_contacts=5
remove_existing=no
qualify_frequency=30
PJEOF

cat > /tmp/app/alpine/etc/asterisk/extensions.conf <<'EXTEOF'
[from-lan]
exten => _X.,1,NoOp(Outbound Airtel call to ${'$'}{EXTEN})
 same => n,Dial(PJSIP/${'$'}{EXTEN}@airtel-trunk,60)
 same => n,Hangup()

[from-airtel]
exten => _X.,1,NoOp(Incoming Airtel call)
 same => n,Dial(PJSIP/$safeLanUser,45)
 same => n,Hangup()

exten => s,1,Dial(PJSIP/$safeLanUser,45)
 same => n,Hangup()
EXTEOF

cat > /tmp/app/bin/voip-keepalive.sh <<'VKEOF'
#!/bin/sh
IMS_SUBNET="$safeSubnet"
VOIP_GW=${'$'}(ip route show dev nas0_660 2>/dev/null | awk '/via/{print ${'$'}3; exit}')
[ -n "${'$'}VOIP_GW" ] || VOIP_GW=${'$'}(awk '${'$'}6=="nas0_660"{print ${'$'}1; exit}' /proc/net/arp 2>/dev/null)
if [ -n "${'$'}VOIP_GW" ]; then
  ip route replace "${'$'}IMS_SUBNET" via "${'$'}VOIP_GW" dev nas0_660 2>/dev/null || true
fi
iptables -w 5 -t nat -C POSTROUTING -o nas0_660 -j MASQUERADE 2>/dev/null || iptables -w 5 -t nat -I POSTROUTING 1 -o nas0_660 -j MASQUERADE
iptables -w 5 -C FORWARD -i br0 -o nas0_660 -j ACCEPT 2>/dev/null || iptables -w 5 -I FORWARD 1 -i br0 -o nas0_660 -j ACCEPT
iptables -w 5 -C FORWARD -i nas0_660 -o br0 -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT 2>/dev/null || iptables -w 5 -I FORWARD 1 -i nas0_660 -o br0 -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT
iptables -w 5 -C INPUT -i br0 -p udp --dport $lanPort -j ACCEPT 2>/dev/null || iptables -w 5 -I INPUT 1 -i br0 -p udp --dport $lanPort -j ACCEPT
iptables -w 5 -C INPUT -i br0 -p tcp --dport $lanPort -j ACCEPT 2>/dev/null || iptables -w 5 -I INPUT 1 -i br0 -p tcp --dport $lanPort -j ACCEPT
if ! ps w | grep -q "[a]sterisk"; then
  /tmp/app/bin/pi "asterisk -U root -G root" >/tmp/asterisk-start.log 2>&1 || true
fi
VKEOF
chmod +x /tmp/app/bin/voip-keepalive.sh

pkill -f "asterisk" 2>/dev/null || true
sleep 1
/tmp/app/bin/voip-keepalive.sh
sleep 3
/tmp/app/bin/pi "asterisk -rx 'pjsip show registrations'" 2>/dev/null || true
echo "VOIP_SETUP_OK"
""".trimIndent()
    }

    fun setupAdGuardScript(): String = """
set -e
mkdir -p /tmp/app/addons/adguard /tmp/adguard-work /tmp/adguard-dl
if [ ! -x /tmp/app/addons/adguard/AdGuardHome ]; then
  /tmp/app/bin/pi "curl -fsSL https://static.adguard.com/adguardhome/release/AdGuardHome_linux_arm64.tar.gz" | tar xzf - -C /tmp/adguard-dl
  mv -f /tmp/adguard-dl/AdGuardHome/AdGuardHome /tmp/app/addons/adguard/AdGuardHome
  chmod +x /tmp/app/addons/adguard/AdGuardHome
  rm -rf /tmp/adguard-dl
fi
if [ ! -f /tmp/app/addons/adguard/AdGuardHome.yaml ]; then
  cat > /tmp/app/addons/adguard/AdGuardHome.yaml <<'YAML'
http:
  address: 0.0.0.0:3000
  session_ttl: 720h
users: []
dns:
  bind_hosts:
    - 0.0.0.0
  port: 5353
  upstream_dns:
    - https://cloudflare-dns.com/dns-query
    - tls://1dot1dot1dot1.cloudflare-dns.com
    - 1.1.1.1
    - 1.0.0.1
  bootstrap_dns:
    - 1.1.1.1
    - 1.0.0.1
  fallback_dns:
    - 1.1.1.1
    - 1.0.0.1
  cache_size: 4194304
  cache_optimistic: true
  protection_enabled: true
  filtering_enabled: true
  blocking_mode: default
filtering:
  filters_update_interval: 24
  safe_fs_patterns:
    - /tmp/app/addons/adguard/*.txt
filters:
  - enabled: true
    url: https://o0.pages.dev/Lite/adblock.txt
    name: 1Hosts (Lite)
    id: 1
querylog:
  enabled: true
  file_enabled: false
  interval: 24h
  size_memory: 1000
statistics:
  enabled: true
  interval: 24h
schema_version: 29
YAML
fi
pkill -f "/tmp/app/addons/adguard/AdGuardHome" 2>/dev/null || true
iptables -w 5 -C INPUT -i br0 -p tcp --dport 3000 -j ACCEPT 2>/dev/null || iptables -w 5 -I INPUT 1 -i br0 -p tcp --dport 3000 -j ACCEPT
iptables -w 5 -C INPUT -i br0 -p udp --dport 5353 -j ACCEPT 2>/dev/null || iptables -w 5 -I INPUT 1 -i br0 -p udp --dport 5353 -j ACCEPT
iptables -w 5 -C INPUT -i br0 -p tcp --dport 5353 -j ACCEPT 2>/dev/null || iptables -w 5 -I INPUT 1 -i br0 -p tcp --dport 5353 -j ACCEPT
(trap '' HUP; /tmp/app/addons/adguard/AdGuardHome --no-check-update -c /tmp/app/addons/adguard/AdGuardHome.yaml -w /tmp/adguard-work >/tmp/adguard.log 2>&1 </dev/null &)
sleep 2
[ -f /etc/dnsmasq.conf.bak ] || cp -p /etc/dnsmasq.conf /etc/dnsmasq.conf.bak 2>/dev/null || true
cat > /etc/dnsmasq.conf <<'DNSCONF'
no-resolv
server=127.0.0.1#5353
# BEGIN_AIRTEL_REMOTE_BLOCK
address=/tms.airtelbroadband.in/0.0.0.0
address=/verne.corteca.airtelbroadband.in/0.0.0.0
address=/broadband-mqtt.airtel.com/0.0.0.0
# END_AIRTEL_REMOTE_BLOCK
DNSCONF
killall dnsmasq 2>/dev/null || true
sleep 1
dnsmasq --interface=br0
echo "ADGUARD_OK"
""".trimIndent()

    fun setupDashboardScript(): String = """
set -e
if [ -x /tmp/app/bin/open-aot-daemon ]; then
  echo "OPEN_AOT_DAEMON_ALREADY_PRESENT"
  exit 0
fi
mkdir -p /tmp/app/addons/dashboard /tmp/app/alpine/mnt/dashboard
if [ ! -f /tmp/app/addons/dashboard/server.py ]; then
  /tmp/app/bin/pi "curl -fsSL https://raw.githubusercontent.com/anxkhn/openwrt-plus/main/addons/dashboard/server.py" > /tmp/app/addons/dashboard/server.py
  chmod +x /tmp/app/addons/dashboard/server.py
fi
grep -q " /tmp/app/alpine/mnt/dashboard " /proc/mounts || mount --bind /tmp/app/addons/dashboard /tmp/app/alpine/mnt/dashboard
touch /tmp/app/alpine/mnt/host-hosts
grep -q " /tmp/app/alpine/mnt/host-hosts " /proc/mounts || mount --bind /etc/hosts /tmp/app/alpine/mnt/host-hosts
iptables -w 5 -C INPUT -i br0 -p tcp --dport 8080 -j ACCEPT 2>/dev/null || iptables -w 5 -I INPUT 1 -i br0 -p tcp --dport 8080 -j ACCEPT
if ! ps w | grep -q "[d]ashboard/server.py"; then
  (trap '' HUP; /tmp/app/bin/pi "nohup python3 /mnt/dashboard/server.py --host 0.0.0.0 --port 8080 >/dev/null 2>&1 </dev/null &" >/tmp/dashboard.log 2>&1 </dev/null &)
  sleep 2
fi
echo "DASHBOARD_OK"
""".trimIndent()

    fun setupBootPersistenceScript(installAdGuard: Boolean, installDashboard: Boolean = true): String = """
set -e
mkdir -p /tmp/app/bin
cat > /tmp/app/bin/boot.sh <<'BOOTEOF'
#!/bin/sh
[ -x /tmp/app/bin/voip-keepalive.sh ] && /tmp/app/bin/voip-keepalive.sh
${if (installAdGuard) """
if [ -x /tmp/app/addons/adguard/AdGuardHome ] && ! ps w | grep -q "[A]dGuardHome"; then
  mkdir -p /tmp/adguard-work
  (trap '' HUP; /tmp/app/addons/adguard/AdGuardHome --no-check-update -c /tmp/app/addons/adguard/AdGuardHome.yaml -w /tmp/adguard-work >/tmp/adguard.log 2>&1 </dev/null &)
fi
""" else ""}
if [ -x /tmp/app/bin/open-aot-daemon ] && ! ps w | grep -q "[o]pen-aot-daemon"; then
  (trap '' HUP; /tmp/app/bin/pi "/mnt/bin/open-aot-daemon" >/tmp/open-aot-daemon.log 2>&1 </dev/null &)
${if (installDashboard) """
elif [ -f /tmp/app/addons/dashboard/server.py ] && ! ps w | grep -q "[d]ashboard/server.py"; then
  mkdir -p /tmp/app/alpine/mnt/dashboard
  grep -q " /tmp/app/alpine/mnt/dashboard " /proc/mounts || mount --bind /tmp/app/addons/dashboard /tmp/app/alpine/mnt/dashboard
  (trap '' HUP; /tmp/app/bin/pi "nohup python3 /mnt/dashboard/server.py --host 0.0.0.0 --port 8080 >/dev/null 2>&1 </dev/null &" >/tmp/dashboard.log 2>&1 </dev/null &)
""" else ""}
fi
BOOTEOF
chmod +x /tmp/app/bin/boot.sh

startup=/etc/rc.local
[ -f "${'$'}startup" ] || printf '#!/bin/sh\n\nexit 0\n' > "${'$'}startup"
if ! grep -q '# BEGIN_OPEN_AOT' "${'$'}startup"; then
  tmp=/tmp/rc.local.aot.${'$'}${'$'}
  sed '/^exit 0/d' "${'$'}startup" > "${'$'}tmp"
  cat >> "${'$'}tmp" <<'RCEOF'
# BEGIN_OPEN_AOT
(sleep 35; [ -x /tmp/app/bin/boot.sh ] && /tmp/app/bin/boot.sh) </dev/null >/tmp/open-aot-boot.log 2>&1 &
# END_OPEN_AOT
exit 0
RCEOF
  mv -f "${'$'}tmp" "${'$'}startup"
  chmod +x "${'$'}startup"
fi
echo "BOOT_PERSIST_OK"
""".trimIndent()

    fun rollbackScript(wipeApp: Boolean = false): String = buildString {
        appendLine("set -e")
        appendLine("for target_file in /etc/hosts /etc/dnsmasq.conf; do")
        appendLine("  if [ -f \"\$target_file\" ] && grep -q '# BEGIN_AIRTEL_REMOTE_BLOCK' \"\$target_file\"; then")
        appendLine("    awk '/# BEGIN_AIRTEL_REMOTE_BLOCK/{skip=1;next} /# END_AIRTEL_REMOTE_BLOCK/{skip=0;next} !skip{print}' \"\$target_file\" > /tmp/clean.tmp")
        appendLine("    mv -f /tmp/clean.tmp \"\$target_file\"")
        appendLine("  fi")
        appendLine("done")
        appendLine("if [ -f /etc/dnsmasq.conf.bak ]; then cp -p /etc/dnsmasq.conf.bak /etc/dnsmasq.conf; fi")
        appendLine("killall -HUP dnsmasq 2>/dev/null || true")
        appendLine("if [ -f /etc/rc.local ]; then")
        appendLine("  awk '/# BEGIN_OPEN_AOT/{skip=1;next} /# END_OPEN_AOT/{skip=0;next} !skip{print}' /etc/rc.local > /tmp/rc.local.clean")
        appendLine("  mv -f /tmp/rc.local.clean /etc/rc.local && chmod +x /etc/rc.local")
        appendLine("fi")
        if (wipeApp) {
            appendLine("pkill -f 'AdGuardHome' 2>/dev/null || true")
            appendLine("pkill -f 'asterisk' 2>/dev/null || true")
            appendLine("for m in /tmp/app/alpine/dev/pts /tmp/app/alpine/dev /tmp/app/alpine/sys /tmp/app/alpine/proc /tmp/app/alpine/mnt/app; do umount \"\$m\" 2>/dev/null || true; done")
            appendLine("rm -rf /tmp/app/alpine /tmp/app/bin /tmp/app/addons")
        }
        appendLine("echo 'ROLLBACK_OK'")
    }

    private fun sanitizeConfValue(raw: String): String =
        raw.replace("\r", "").replace("\n", "").replace("'", "").replace("\"", "").trim()
}
