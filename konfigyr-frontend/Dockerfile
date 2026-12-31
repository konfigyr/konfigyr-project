# the application to run, a folder name under apps
ARG APP=console

FROM node:26-alpine AS build-env
COPY . /app
WORKDIR /app
RUN npm ci
RUN npm run build

FROM node:26-alpine
ARG APP

RUN addgroup --system --gid 1001 nodejs
RUN adduser --system --uid 1001 tanstack
USER tanstack

# the build output contains the packages that the server needs
COPY --from=build-env /app/apps/${APP}/.output /app/

WORKDIR /app
ENV NODE_ENV=production
ENV PORT=3000
EXPOSE 3000
CMD ["node", "./server/index.mjs"]
