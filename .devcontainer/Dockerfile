FROM mcr.microsoft.com/devcontainers/base:bookworm

# Install Adoptium JDK 25 (the project's Settings > Model > JavaVersion, which
# 'mxcli run --local' and 'mxcli test --local' insist on), Node.js 22, and utility tools.
#
# The postgresql SERVER (not just -client) is required: the standalone runtime
# 'mxcli run --local' boots needs a real database, and 'mxcli run --local
# --ensure-db' provisions it in-container by starting the local service and
# creating the role + database through a 'sudo -u postgres' superuser. With only
# postgresql-client installed there is no service to start and no superuser, so
# --ensure-db fails on a fresh container.
RUN apt-get update && apt-get install -y --no-install-recommends wget apt-transport-https gpg ca-certificates curl && \
    wget -qO - https://packages.adoptium.net/artifactory/api/gpg/key/public | gpg --dearmor -o /etc/apt/keyrings/adoptium.gpg && \
    echo "deb [signed-by=/etc/apt/keyrings/adoptium.gpg] https://packages.adoptium.net/artifactory/deb bookworm main" > /etc/apt/sources.list.d/adoptium.list && \
    curl -fsSL https://deb.nodesource.com/setup_22.x | bash - && \
    apt-get update && \
    apt-get install -y --no-install-recommends \
       temurin-25-jdk \
       nodejs \
       postgresql \
       postgresql-client \
       file \
       kafkacat \
       python3-pip \
    && apt-get clean \
    && rm -rf /var/lib/apt/lists/*

# pgvector, for the PgVector knowledge base (README, "Policy knowledge bases").
# Debian 12 has no pgvector package, and the PGDG one requires PGDG's server
# build (postgresql-15 >> 15.20), so build it against the server installed above.
# The version of the server-dev package follows that server's major version.
RUN PG_MAJOR="$(ls /usr/lib/postgresql)" && \
    apt-get update && \
    apt-get install -y --no-install-recommends build-essential git "postgresql-server-dev-$PG_MAJOR" && \
    git clone --depth 1 --branch v0.8.7 https://github.com/pgvector/pgvector.git /tmp/pgvector && \
    make -C /tmp/pgvector OPTFLAGS="" with_llvm=no && \
    make -C /tmp/pgvector OPTFLAGS="" with_llvm=no install && \
    rm -rf /tmp/pgvector && \
    apt-get clean && rm -rf /var/lib/apt/lists/*

# The Python MCP SDK 2.x, for the demo's carrier server (tools/carrier-mcp/server.py).
# System-wide, because tools/start-helpers.sh runs it with plain python3; Debian
# marks its Python as externally managed, hence --break-system-packages.
RUN pip3 install --no-cache-dir --break-system-packages 'mcp>=2,<3'

# Install playwright-cli plus the bundled Chromium (headless shell).
# @playwright/cli ships its OWN playwright-core, so browsers must be installed
# via that bundled core (matching revision) — NOT via a transient "npx
# playwright", which resolves a different package and cache. Browsers go under a
# world-readable PLAYWRIGHT_BROWSERS_PATH so the non-root "vscode" user finds
# them (a root-owned ~/.cache/ms-playwright would be invisible to it).
#
# On Linux arm64 the chrome/msedge *channels* have no distribution and the alpha
# CLI's browserName:chromium resolution is unreliable, so we pin the bundled
# Chromium headless-shell through a stable symlink referenced by
# .playwright/cli.config.json (executablePath). The symlink keeps the config
# revision-proof as the headless-shell build number changes.
# @playwright/cli is pinned (not @latest): it is a young package whose CLI
# surface still shifts between releases, and an unexpected bump has silently
# broken browser provisioning before. Bump deliberately after re-verifying the
# flow below. NOTE: the npm package version (0.1.x) is independent of the
# playwright-core version the CLI's --version reports (e.g. 1.59.0-alpha).
ENV PLAYWRIGHT_BROWSERS_PATH=/opt/ms-playwright
RUN npm install -g @playwright/cli@0.1.15 && \
    CORE="$(npm root -g)/@playwright/cli/node_modules/playwright-core/cli.js" && \
    node "$CORE" install --with-deps chromium chromium-headless-shell && \
    chmod -R a+rX "$PLAYWRIGHT_BROWSERS_PATH" && \
    ln -sf "$PLAYWRIGHT_BROWSERS_PATH"/chromium_headless_shell-*/chrome-linux/headless_shell /usr/local/bin/mx-headless-shell
