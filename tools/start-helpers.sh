#!/bin/sh
# Starts the demo's helper servers next to the app, if they are not running:
#   8765  carrier tracking (MCP + REST)      tools/carrier-mcp/server.py
#   9092  the agent bus's Kafka broker       duckgraphlake (also SQL, SPARQL, OData and
#   9495  MCP at :9495/mcp, web UI at :9495)  MCP over every message on the bus)
#         Not in the repository: set DUCKGRAPHLAKE to the binary (default
#         /opt/duckgraphlake/duckgraphlake, from the release archive with its
#         extensions/ folder), or put the archive in the project root. Its data folder is .agentbus/ (git-ignored).
#         With it: the BikeFitAgent, an outside agent on the bus that answers in A2UI.
# 8443  HTTPS ingress and sign-in           duckgraphlake [landscape] and OIDC issuer
# The product graph needs no server: the runtime answers SPARQL itself
# (mdlsource/25-sparql-in-runtime.mdl).
# Logs go to /tmp/servicedesk-<name>.log. Run from the project root.
cd "$(dirname "$0")/.." || exit 1
# is something listening on 127.0.0.1:<port>? (/dev/tcp is bash-only; /bin/sh is often dash)
up() { python3 -c "import socket,sys; socket.create_connection(('127.0.0.1', int(sys.argv[1])), 1)" "$1" 2>/dev/null; }
start() { # port name command...
  port=$1; name=$2; shift 2
  if up "$port"; then echo "$name: already running on $port"; return; fi
  setsid nohup "$@" > "/tmp/servicedesk-$name.log" 2>&1 &
  echo "$name: starting on $port"
}
start 8765 carrier python3 tools/carrier-mcp/server.py
DGL="${DUCKGRAPHLAKE:-/opt/duckgraphlake/duckgraphlake}"
# Nothing there: a release archive in the project root is unpacked next to itself
# (both git-ignored), which survives a rebuild of the devcontainer.
if [ ! -x "$DGL" ] && [ -z "$DUCKGRAPHLAKE" ]; then
  case "$(uname -m)" in aarch64|arm64) arch=arm64 ;; *) arch=amd64 ;; esac
  tgz=$(ls -t duckgraphlake-*-"$(uname -s | tr A-Z a-z)_$arch".tar.gz 2>/dev/null | head -1)
  if [ -n "$tgz" ]; then
    dir="${tgz%.tar.gz}"
    [ -x "$dir/duckgraphlake" ] || tar xzf "$tgz"
    DGL="$PWD/$dir/duckgraphlake"
  fi
fi
if [ -x "$DGL" ]; then
  mkdir -p .agentbus .mxcli
  # Single sign-on (mdlsource/30-sso.mdl): the lake is the app's OpenID Connect
  # issuer and puts it behind https://frontend.servicedesk.local:8443/. The
  # client secret, the OIDC module's encryption key and the sign-in password are
  # made once, in git-ignored files; the lake gets only their SHA-256.
  secret() { [ -s ".mxcli/$1" ] || (umask 077; python3 -c "import secrets,string; print(''.join(secrets.choice(string.ascii_letters+string.digits) for _ in range($2)), end='')" > ".mxcli/$1"); }
  secret lake-oidc.secret 40; secret oidc-encryption.key 32; secret lake-sso.password 16
  sha() { sha256sum ".mxcli/$1" | cut -d' ' -f1; }
  cat > .agentbus/server.toml <<TOML
# Written by tools/start-helpers.sh on every start; edit the script, not this file.
[landscape]
domain = "servicedesk.local"
port = 8443

# name is both the host name (frontend.<domain>) and the app's OIDC client id
# (OIDC.ClientID in mdlsource/30-sso.mdl); change them together.
[[landscape.apps]]
name = "frontend"
port = 8080
label = "Service Desk Copilot"
oidc = { secret_sha256 = "$(sha lake-oidc.secret)", scopes = ["app:ServiceDeskCopilot"] }

# Who can sign in to the app through the lake (all share .mxcli/lake-sso.password).
[[oidc.users]]
name = "sam.agent"
password_sha256 = "$(sha lake-sso.password)"
claims = { email = "sam.agent@servicedesk.example", name = "Sam Agent", roles = ["SupportAgent"] }
TOML
  start 9092 duckgraphlake "$DGL" .agentbus --pg-port 5433 --config .agentbus/server.toml
  # an agent from outside the app on the bus, answering with A2UI (tools/agent-bus/fit_agent.py)
  if ! pgrep -f "tools/agent-bus/fit_agent.py" > /dev/null; then
    (for i in $(seq 1 60); do up 9495 && break; sleep 1; done
     setsid nohup python3 tools/agent-bus/fit_agent.py > /tmp/servicedesk-fit-agent.log 2>&1 &)
    echo "fit-agent: starting"
  fi
  # the lake's dashboards (tools/lake/dashboards/<id>.json), loaded once its web port answers
  (for i in $(seq 1 60); do up 9495 && break; sleep 1; done
   for f in tools/lake/dashboards/*.json; do
     curl -s --noproxy '*' -o /dev/null -X PUT -H "Authorization: Bearer duckgraphlake" -H "Content-Type: application/json" \
       --data-binary "@$f" "http://127.0.0.1:9495/api/dashboards/$(basename "$f" .json)"
   done) &
else
  echo "duckgraphlake: not found at $DGL; the agent bus stays off"
fi
for p in 8765 9092; do
  for i in $(seq 1 60); do up $p && break; sleep 2; done
  up $p && echo "port $p up" || echo "port $p DOWN"
done
