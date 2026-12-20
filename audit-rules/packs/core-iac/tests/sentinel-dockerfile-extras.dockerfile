FROM node:20.11-alpine
# ruleid: sentinel-docker-chmod-777
RUN chmod -R 777 /app
# ok: sentinel-docker-chmod-777
RUN chmod -R 755 /app
# ruleid: sentinel-docker-sudo
RUN sudo apt-get clean
# ok: sentinel-docker-sudo
RUN apt-get clean
# ruleid: sentinel-docker-segredo-em-arg
ARG DB_PASSWORD=admin123
# ok: sentinel-docker-segredo-em-arg
ARG APP_VERSION=1.0.0
# ruleid: sentinel-docker-expose-ssh
EXPOSE 22
# ok: sentinel-docker-expose-ssh
EXPOSE 8080 2222
# ruleid: sentinel-docker-apt-sem-no-recommends
RUN apt-get install -y curl
# ok: sentinel-docker-apt-sem-no-recommends
RUN apt-get install -y --no-install-recommends curl
# ruleid: sentinel-docker-apt-update-sozinho
RUN apt-get update
# ok: sentinel-docker-apt-update-sozinho
RUN apt-get update && apt-get install -y --no-install-recommends curl
# ruleid: sentinel-docker-copia-contexto-inteiro
COPY . .
# ruleid: sentinel-docker-copia-contexto-inteiro
COPY --chown=node:node . /app
# ruleid: sentinel-docker-copia-contexto-inteiro
ADD ./ /usr/src/app/
# ruleid: sentinel-docker-copia-contexto-inteiro
COPY * ./
# ruleid: sentinel-docker-copia-contexto-inteiro
COPY [".", "/app"]
# ok: sentinel-docker-copia-contexto-inteiro
COPY package*.json ./
# ok: sentinel-docker-copia-contexto-inteiro
COPY ./src /app/src
# ok: sentinel-docker-copia-contexto-inteiro
COPY .npmrc /app/
# ok: sentinel-docker-copia-contexto-inteiro
COPY --from=build . /app
# ok: sentinel-docker-copia-contexto-inteiro
COPY *.jar app.jar
# ruleid: sentinel-docker-modo-depuracao
ENV NODE_ENV development
# ruleid: sentinel-docker-modo-depuracao
ENV NODE_ENV=development
# ruleid: sentinel-docker-modo-depuracao
ENV JAVA_TOOL_OPTIONS="-agentlib:jdwp=transport=dt_socket,server=y,address=*:5005"
# ruleid: sentinel-docker-modo-depuracao
CMD ["node", "--inspect=0.0.0.0:9229", "server.js"]
# ruleid: sentinel-docker-modo-depuracao
ENTRYPOINT ["java", "-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005", "-jar", "app.jar"]
# ok: sentinel-docker-modo-depuracao
ENV NODE_ENV production
# ok: sentinel-docker-modo-depuracao
ENV NODE_ENV=production
# ok: sentinel-docker-modo-depuracao
CMD ["node", "server.js"]
# ok: sentinel-docker-modo-depuracao
ENV DEVELOPMENT_TEAM=infra
