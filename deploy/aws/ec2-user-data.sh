#!/bin/bash
# goBook — inicialización de la EC2 (Amazon Linux 2023), Sprint 8.
# Instala Docker y el plugin Docker Compose, prepara /opt/gobook y descarga
# el bundle de CA de RDS para la validación TLS (sslmode=verify-full).
# No contiene secretos: el archivo .env se crea después, en privado.
set -euo pipefail

dnf install -y docker
systemctl enable --now docker
usermod -aG docker ec2-user

mkdir -p /usr/libexec/docker/cli-plugins
curl -fsSL -o /usr/libexec/docker/cli-plugins/docker-compose \
  "https://github.com/docker/compose/releases/download/v2.29.7/docker-compose-linux-x86_64"
chmod 755 /usr/libexec/docker/cli-plugins/docker-compose

mkdir -p /opt/gobook/jars /opt/gobook/certs /opt/gobook/frontend
curl -fsSL -o /opt/gobook/certs/rds-global-bundle.pem \
  https://truststore.pki.rds.amazonaws.com/global/global-bundle.pem
chmod 644 /opt/gobook/certs/rds-global-bundle.pem
chown -R ec2-user:ec2-user /opt/gobook
