# ruleid: sentinel-docker-imagem-latest
FROM node:latest
# ok: sentinel-docker-imagem-latest
FROM node:20.11-alpine
# ruleid: sentinel-docker-imagem-latest
FROM registry.exemplo.com:5000/base/app:latest AS build
# ruleid: sentinel-docker-imagem-latest
FROM --platform=linux/amd64 eclipse-temurin:latest
# ok: sentinel-docker-imagem-latest
FROM registry.exemplo.com:5000/base/app:1.4.2 AS final
# ok: sentinel-docker-imagem-latest
FROM build AS runtime

# ruleid: sentinel-docker-add-url
ADD https://exemplo.com/pacote.tar.gz /tmp/
# ok: sentinel-docker-add-url
ADD pacote.tar.gz /tmp/

# ruleid: sentinel-docker-curl-pipe-shell
RUN curl -fsSL https://exemplo.com/install.sh | sh
# ok: sentinel-docker-curl-pipe-shell
RUN curl -fsSL -o /tmp/install.sh https://exemplo.com/install.sh && sha256sum -c /tmp/install.sh.sha256

# ruleid: sentinel-docker-segredo-em-env
ENV DB_PASSWORD=SuperSecreta123
# ok: sentinel-docker-segredo-em-env
ENV NODE_ENV=production
# ruleid: sentinel-docker-segredo-em-env
ENV API_TOKEN abc123456
# ARG com segredo é da sentinel-docker-segredo-em-arg (sentinel-dockerfile-extras.yml): aqui não pode repetir o achado.
# ok: sentinel-docker-segredo-em-env
ARG DB_PASSWORD=admin123
# ok: sentinel-docker-segredo-em-env
ARG API_TOKEN=abc123456
