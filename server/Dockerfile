FROM node:24-alpine
WORKDIR /app
COPY server.mjs ./
COPY public ./public
ENV DATA_DIR=/data PORT=8080 NODE_ENV=production
VOLUME /data
EXPOSE 8080
USER node
CMD ["node", "server.mjs"]
