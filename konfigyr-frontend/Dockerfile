FROM node:26-alpine AS development-dependencies-env
COPY . /app
WORKDIR /app
RUN npm ci

FROM node:26-alpine AS production-dependencies-env
COPY package.json package-lock.json /app/
COPY apps/console/package.json /app/apps/console/package.json
WORKDIR /app
RUN npm ci --omit=dev

FROM node:26-alpine AS build-env
COPY . /app/
COPY --from=development-dependencies-env /app/node_modules /app/node_modules
COPY --from=development-dependencies-env /app/apps/console/node_modules /app/apps/console/node_modules
WORKDIR /app
RUN npm run build

FROM node:26-alpine

RUN addgroup --system --gid 1001 nodejs
RUN adduser --system --uid 1001 tanstack
USER tanstack

COPY package.json package-lock.json /app/
COPY apps/console/package.json /app/apps/console/package.json
COPY --from=production-dependencies-env /app/node_modules /app/node_modules
COPY --from=build-env /app/apps/console/.output /app/

WORKDIR /app
ENV NODE_ENV=production
ENV PORT=3000
EXPOSE 3000
CMD ["node", "./server/index.mjs"]
