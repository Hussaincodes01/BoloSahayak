FROM node:20-alpine

WORKDIR /app
ENV NODE_ENV=production PORT=8080

COPY package.json ./
COPY server.js ./
COPY public ./public
COPY tests ./tests

# No npm install needed: the app has zero dependencies.
RUN node tests/run.js

USER node
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s CMD wget -qO- http://localhost:8080/api/health || exit 1
CMD ["node", "server.js"]
