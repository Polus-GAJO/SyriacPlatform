FROM node:24-bookworm-slim
WORKDIR /app
COPY verify-fixture-purchase.mjs live-fixture-purchase.mjs ./
COPY cloud-run-fixture/server.mjs ./cloud-run-fixture/
COPY runtime-d1-fixture/wire.mjs runtime-d1-fixture/send.mjs ./runtime-d1-fixture/
USER node
ENV PORT=8080
EXPOSE 8080
CMD ["node", "cloud-run-fixture/server.mjs"]
