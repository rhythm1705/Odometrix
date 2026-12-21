# syntax=docker/dockerfile:1

FROM --platform=$BUILDPLATFORM rust:1.100.1-slim-trixie@sha256:391b75c3f92c9be38199a8c5b93a4e05394f1b33e288aac99f327706f918a578 AS api-builder
ARG TARGETARCH
ARG BUILDARCH
ARG CARGO_BUILD_JOBS
WORKDIR /build/apps/api
ENV SQLX_OFFLINE=true
RUN set -eux; \
    if [ "$TARGETARCH" = "arm64" ] && [ "$BUILDARCH" != "arm64" ]; then \
        dpkg --add-architecture arm64; \
        apt-get update; \
        apt-get install -y --no-install-recommends \
            pkg-config libssl-dev libssl-dev:arm64 \
            gcc-aarch64-linux-gnu libc6-dev-arm64-cross; \
        rustup target add aarch64-unknown-linux-gnu; \
    else \
        apt-get update; \
        apt-get install -y --no-install-recommends pkg-config libssl-dev; \
    fi; \
    rm -rf /var/lib/apt/lists/*
COPY apps/api/Cargo.toml apps/api/Cargo.lock ./
RUN --mount=type=cache,target=/usr/local/cargo/registry,sharing=locked \
    --mount=type=cache,target=/usr/local/cargo/git,sharing=locked \
    --mount=type=cache,id=odometrix-cargo-target-${TARGETARCH},target=/build/apps/api/target,sharing=locked \
    mkdir -p src/bin && printf 'fn main() {}\n' > src/main.rs \
    && printf 'fn main() {}\n' > src/bin/riviamigo-restore-agent.rs \
    && printf 'fn main() {}\n' > src/bin/odometrix-oem-dev-api.rs \
    && printf 'fn main() {}\n' > src/bin/rebaseline_db.rs \
    && printf 'pub fn __riviamigo_dummy() {}\n' > src/lib.rs \
    && target_flag='' \
    && if [ "$TARGETARCH" = "arm64" ] && [ "$BUILDARCH" != "arm64" ]; then \
        export CC_aarch64_unknown_linux_gnu=aarch64-linux-gnu-gcc \
            CXX_aarch64_unknown_linux_gnu=aarch64-linux-gnu-g++ \
            AR_aarch64_unknown_linux_gnu=aarch64-linux-gnu-ar \
            CARGO_TARGET_AARCH64_UNKNOWN_LINUX_GNU_LINKER=aarch64-linux-gnu-gcc \
            PKG_CONFIG_ALLOW_CROSS_aarch64_unknown_linux_gnu=1 \
            PKG_CONFIG_PATH_aarch64_unknown_linux_gnu=/usr/lib/aarch64-linux-gnu/pkgconfig \
            AARCH64_UNKNOWN_LINUX_GNU_OPENSSL_LIB_DIR=/usr/lib/aarch64-linux-gnu \
            AARCH64_UNKNOWN_LINUX_GNU_OPENSSL_INCLUDE_DIR=/usr/include; \
        target_flag='--target aarch64-unknown-linux-gnu'; \
    fi \
    && build_jobs="${CARGO_BUILD_JOBS:-$(nproc)}" \
    && cargo build --profile container --jobs "$build_jobs" $target_flag \
        --bin odometrix-api \
        --bin odometrix-restore-agent \
        --bin rebaseline_db \
    && rm -rf src
COPY apps/api/ ./
RUN --mount=type=cache,target=/usr/local/cargo/registry,sharing=locked \
    --mount=type=cache,target=/usr/local/cargo/git,sharing=locked \
    --mount=type=cache,id=odometrix-cargo-target-${TARGETARCH},target=/build/apps/api/target,sharing=locked \
    touch src/lib.rs src/main.rs src/bin/riviamigo-restore-agent.rs src/bin/rebaseline_db.rs migrations/0001_initial_schema.sql \
    && target_flag='' \
    && binary_path=target/container/odometrix-api \
    && if [ "$TARGETARCH" = "arm64" ] && [ "$BUILDARCH" != "arm64" ]; then \
        export CC_aarch64_unknown_linux_gnu=aarch64-linux-gnu-gcc \
            CXX_aarch64_unknown_linux_gnu=aarch64-linux-gnu-g++ \
            AR_aarch64_unknown_linux_gnu=aarch64-linux-gnu-ar \
            CARGO_TARGET_AARCH64_UNKNOWN_LINUX_GNU_LINKER=aarch64-linux-gnu-gcc \
            PKG_CONFIG_ALLOW_CROSS_aarch64_unknown_linux_gnu=1 \
            PKG_CONFIG_PATH_aarch64_unknown_linux_gnu=/usr/lib/aarch64-linux-gnu/pkgconfig \
            AARCH64_UNKNOWN_LINUX_GNU_OPENSSL_LIB_DIR=/usr/lib/aarch64-linux-gnu \
            AARCH64_UNKNOWN_LINUX_GNU_OPENSSL_INCLUDE_DIR=/usr/include; \
        target_flag='--target aarch64-unknown-linux-gnu'; \
        binary_path=target/aarch64-unknown-linux-gnu/container/odometrix-api; \
    fi \
    && build_jobs="${CARGO_BUILD_JOBS:-$(nproc)}" \
    && cargo build --profile container --jobs "$build_jobs" $target_flag \
        --bin odometrix-api \
        --bin odometrix-restore-agent \
        --bin rebaseline_db \
    && cp "$binary_path" /build/apps/api/odometrix-api \
    && restore_binary_path=target/container/odometrix-restore-agent \
    && if [ "$TARGETARCH" = "arm64" ] && [ "$BUILDARCH" != "arm64" ]; then restore_binary_path=target/aarch64-unknown-linux-gnu/container/odometrix-restore-agent; fi \
    && cp "$restore_binary_path" /build/apps/api/odometrix-restore-agent \
    && rebaseline_binary_path=target/container/rebaseline_db \
    && if [ "$TARGETARCH" = "arm64" ] && [ "$BUILDARCH" != "arm64" ]; then rebaseline_binary_path=target/aarch64-unknown-linux-gnu/container/rebaseline_db; fi \
    && cp "$rebaseline_binary_path" /build/apps/api/rebaseline_db

FROM --platform=$BUILDPLATFORM rust:1.100.1-slim-trixie@sha256:391b75c3f92c9be38199a8c5b93a4e05394f1b33e288aac99f327706f918a578 AS admin-web-builder
WORKDIR /build/apps/admin-web
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates tar gzip \
    && rm -rf /var/lib/apt/lists/* \
    && rustup target add wasm32-unknown-unknown \
    && curl -fsSL https://github.com/trunk-rs/trunk/releases/download/v0.21.14/trunk-x86_64-unknown-linux-gnu.tar.gz \
       | tar -xz -C /usr/local/bin
COPY apps/admin-web/ ./
RUN trunk build --release --public-url /admin/

FROM postgres:18.7-trixie@sha256:64c8b0d31e4ab6ea665e8426ea406a94bf52de3c05b3a4a8bf713704eefa9328 AS runtime
ARG ODOMETRIX_BUILD_VERSION=unknown
LABEL org.opencontainers.image.source="https://github.com/rhythm1705/Odometrix"
ENV TZ=UTC XDG_CACHE_HOME=/data/cache ODOMETRIX_BUILD_VERSION=${ODOMETRIX_BUILD_VERSION}

RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates curl libpcre2-8-0 libssl3t64 libzstd1 nginx tini util-linux zstd \
    && rm -rf /var/lib/apt/lists/* /etc/nginx/sites-enabled /usr/share/nginx/html \
        /usr/local/bin/gosu \
    && groupadd -r -g 1001 riviamigo \
    && useradd -r -u 1001 -g 1001 riviamigo \
    && mkdir -p /backups /data/cache \
    && chown -R 1001:1001 /backups /data/cache

WORKDIR /app
COPY --chown=1001:1001 --from=api-builder /build/apps/api/odometrix-api ./odometrix-api
COPY --chown=1001:1001 --from=api-builder /build/apps/api/odometrix-restore-agent ./odometrix-restore-agent
COPY --chown=1001:1001 --from=api-builder /build/apps/api/rebaseline_db ./rebaseline_db
COPY --chown=1001:1001 --from=api-builder /build/apps/api/migrations ./migrations
COPY --chown=1001:1001 --from=admin-web-builder /build/apps/admin-web/dist ./admin-dist
COPY compose/nginx/nginx.conf /etc/nginx/nginx.conf
COPY compose/nginx/security-headers.conf /etc/nginx/security-headers.conf
COPY --chown=1001:1001 compose/production-services.sh compose/production-healthcheck.sh ./
RUN sed -i 's/\r$//' /app/production-services.sh /app/production-healthcheck.sh \
    && chmod 0755 /app/production-services.sh /app/production-healthcheck.sh

EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
    CMD /app/production-healthcheck.sh

USER 1001:1001
ENTRYPOINT ["/usr/bin/tini", "--", "/app/production-services.sh"]
