#!/bin/sh
# goBook - Inicialización idempotente de RabbitMQ (Sprint 10).
#
# Ejecución (dentro del contenedor gobook-rabbitmq):
#   <contraseña por stdin> | docker compose ... exec -T rabbitmq sh /opt/gobook/rabbitmq-init.sh [reading|notification]
#   [reading|notification|admin-service] (sin argumento: reading, compatible con la versión anterior)
#
# Permisos mínimos por usuario (vhost gobook):
# - gobook_reading_mq: configura y lee solo gobook.reports*; escribe en gobook.reports*
#   y únicamente en el exchange gobook.notifications (publicación de notificaciones).
# - gobook_notification_mq: configura, escribe y lee solo gobook.notifications*.
#
# Garantías:
# - La contraseña se recibe exclusivamente por stdin; nunca por argumentos ni variables de entorno.
# - No rota contraseñas (no usa change_password) ni elimina usuarios, vhosts, colas o datos.
# - Valida siempre la contraseña con authenticate_user antes de asignar permisos.
# - Se detiene ante recursos inesperados.
# - Solo muestra información no sensible.

set -eu

VHOST="gobook"
ADMIN_USER="gobook_mq_admin"
READING_USER="gobook_reading_mq"
NOTIFICATION_USER="gobook_notification_mq"
ADMIN_SERVICE_USER="gobook_rabbitadmin_mq"
WAIT_SECONDS=90

fail() {
  echo "ERROR: $*" >&2
  exit 1
}

APP_TAGS=""
case "${1:-reading}" in
  reading)
    APP_USER="$READING_USER"
    PERM_CONFIGURE='^gobook\.reports(\..+)?$'
    PERM_WRITE='^gobook\.(reports(\..+)?|notifications)$'
    PERM_READ='^gobook\.reports(\..+)?$'
    ;;
  notification)
    APP_USER="$NOTIFICATION_USER"
    PERM_CONFIGURE='^gobook\.notifications(\..+)?$'
    PERM_WRITE='^gobook\.notifications(\..+)?$'
    PERM_READ='^gobook\.notifications(\..+)?$'
    ;;
  admin-service)
    # Recursos gobook.* dinámicos; el broker niega los dominios esenciales (reports, notifications).
    APP_USER="$ADMIN_SERVICE_USER"
    PERM_CONFIGURE='^gobook\.(?!(reports|notifications)(\.|$)).+$'
    PERM_WRITE="$PERM_CONFIGURE"
    PERM_READ="$PERM_CONFIGURE"
    # Única etiqueta permitida: management (listados vía API HTTP del vhost propio).
    # Nunca administrator, monitoring ni policymaker.
    APP_TAGS="management"
    ;;
  *) fail "argumento no admitido (use reading, notification o admin-service)" ;;
esac

# 1. Contraseña del usuario de aplicación por stdin (variable local, no exportada).
APP_PASSWORD=""
IFS= read -r APP_PASSWORD || [ -n "$APP_PASSWORD" ] || fail "no se recibió contraseña por stdin"
[ -n "$APP_PASSWORD" ] || fail "la contraseña recibida está vacía"

# 2. Esperar al broker con tiempo límite.
elapsed=0
until rabbitmq-diagnostics -q check_running >/dev/null 2>&1; do
  elapsed=$((elapsed + 3))
  [ "$elapsed" -lt "$WAIT_SECONDS" ] || fail "broker no disponible tras ${WAIT_SECONDS}s"
  sleep 3
done
rabbitmq-diagnostics -q check_local_alarms >/dev/null || fail "el broker reporta alarmas locales"
echo "Broker disponible y sin alarmas."

# 3. Estado de usuarios (un error de consulta es un error, no ausencia de usuario).
USERS_JSON=$(rabbitmqctl -q list_users --formatter json) || fail "no se pudo consultar la lista de usuarios"
USER_NAMES=$(printf '%s\n' "$USERS_JSON" | grep -oE '"user":"[^"]*"' | sed 's/^"user":"//; s/"$//') \
  || fail "no se pudieron interpretar los usuarios"

for name in $USER_NAMES; do
  case "$name" in
    "$ADMIN_USER"|"$READING_USER"|"$NOTIFICATION_USER"|"$ADMIN_SERVICE_USER") ;;
    *) fail "usuario inesperado encontrado: $name (revisión manual requerida)" ;;
  esac
done

printf '%s\n' "$USERS_JSON" | grep -F "\"user\":\"${ADMIN_USER}\"" | grep -qF '"administrator"' \
  || fail "no existe el administrador esperado con la etiqueta administrator"

APP_EXISTS=false
if printf '%s\n' "$USER_NAMES" | grep -qxF "$APP_USER"; then
  APP_EXISTS=true
fi

# 4. Vhost.
VHOSTS_JSON=$(rabbitmqctl -q list_vhosts --formatter json) || fail "no se pudo consultar la lista de vhosts"
VHOST_NAMES=$(printf '%s\n' "$VHOSTS_JSON" | grep -oE '"name":"[^"]*"' | sed 's/^"name":"//; s/"$//') \
  || fail "no se pudieron interpretar los vhosts"

for name in $VHOST_NAMES; do
  [ "$name" = "$VHOST" ] || fail "vhost inesperado encontrado: $name (revisión manual requerida)"
done

if printf '%s\n' "$VHOST_NAMES" | grep -qxF "$VHOST"; then
  echo "Vhost '$VHOST' existente."
else
  rabbitmqctl -q add_vhost "$VHOST" >/dev/null || fail "no se pudo crear el vhost $VHOST"
  echo "Vhost '$VHOST' creado."
fi

# 5. Usuario de aplicación: se crea solo si no existe (contraseña por stdin).
if [ "$APP_EXISTS" = true ]; then
  echo "Usuario '$APP_USER' existente: se conserva sin cambios de contraseña."
else
  printf '%s\n' "$APP_PASSWORD" | rabbitmqctl -q add_user "$APP_USER" >/dev/null \
    || fail "no se pudo crear el usuario $APP_USER"
  echo "Usuario '$APP_USER' creado."
fi

# 6. Validación obligatoria de la contraseña antes de asignar permisos.
printf '%s\n' "$APP_PASSWORD" | rabbitmqctl -q authenticate_user "$APP_USER" >/dev/null 2>&1 \
  || fail "la autenticación de $APP_USER falló; no se asignan permisos"
APP_PASSWORD=""
echo "Autenticación de '$APP_USER' verificada."

# 7. Etiquetas mínimas (vacías salvo management para admin-service) y permisos de su dominio.
case "$APP_TAGS" in
  ""|management) ;;
  *) fail "etiqueta no permitida: $APP_TAGS" ;;
esac
# shellcheck disable=SC2086 # APP_TAGS vacío debe expandirse a cero argumentos
rabbitmqctl -q set_user_tags "$APP_USER" $APP_TAGS >/dev/null || fail "no se pudieron ajustar las etiquetas de $APP_USER"
rabbitmqctl -q set_permissions -p "$VHOST" "$APP_USER" "$PERM_CONFIGURE" "$PERM_WRITE" "$PERM_READ" >/dev/null \
  || fail "no se pudieron asignar los permisos de $APP_USER"

# 8. Resumen no sensible.
echo "--- Usuarios y etiquetas ---"
rabbitmqctl -q list_users
echo "--- Vhosts ---"
rabbitmqctl -q list_vhosts
echo "--- Permisos en '$VHOST' ---"
rabbitmqctl -q list_permissions -p "$VHOST"
echo "Inicialización completada."
