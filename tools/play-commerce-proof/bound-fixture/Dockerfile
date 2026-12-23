FROM node:24-bookworm-slim
WORKDIR /app
COPY verify-fixture-purchase.mjs live-fixture-purchase.mjs ./
COPY cloud-run-fixture/server.mjs ./cloud-run-fixture/
COPY runtime-d1-fixture/wire.mjs runtime-d1-fixture/send.mjs ./runtime-d1-fixture/
COPY bound-fixture/ ./bound-fixture/
# Cloud Shell stages with umask 077; COPY preserves those restrictive modes.
# Only public application source is staged under /app, never a secret.
# Keep it root-owned, read-only and traversable by the non-root runtime.
RUN chmod -R a=rX /app
USER node
ENV PORT=8080
EXPOSE 8080
CMD ["node","bound-fixture/service.mjs"]
