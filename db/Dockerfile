# PostgreSQL server remains the official upstream PostgreSQL 16 distribution.
# Patch Alpine's installed packages and replace the startup-only Go helper
# with Alpine's small native privilege-drop utility, not a scanner exclusion.
FROM postgres:19-alpine
RUN apk upgrade --no-cache \
    && apk add --no-cache su-exec \
    && command -v su-exec \
    && grep -q 'exec gosu postgres' /usr/local/bin/docker-entrypoint.sh \
    && sed -i 's/exec gosu postgres/exec su-exec postgres/' /usr/local/bin/docker-entrypoint.sh \
    && ! grep -q 'exec gosu postgres' /usr/local/bin/docker-entrypoint.sh \
    && rm /usr/local/bin/gosu
