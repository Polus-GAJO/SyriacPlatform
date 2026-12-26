FROM node:24-bookworm-slim
WORKDIR /app
COPY services/occasion-commerce/ ./services/occasion-commerce/
COPY tools/play-commerce-proof/network-library/ ./tools/play-commerce-proof/network-library/
COPY tools/play-commerce-proof/cloud-run-fixture/ ./tools/play-commerce-proof/cloud-run-fixture/
COPY tools/play-commerce-proof/runtime-d1-fixture/ ./tools/play-commerce-proof/runtime-d1-fixture/
COPY tools/play-commerce-proof/verify-fixture-purchase.mjs tools/play-commerce-proof/live-fixture-purchase.mjs ./tools/play-commerce-proof/
RUN chmod -R a=rX /app
USER node
ENV PORT=8080
EXPOSE 8080
CMD ["node","tools/play-commerce-proof/network-library/server.mjs"]
