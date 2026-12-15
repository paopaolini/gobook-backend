-- goBook — inicialización de Amazon RDS PostgreSQL 17 (Sprint 8)
--
-- Ejecutar UNA vez con el usuario maestro de RDS desde la EC2 (psql 17).
-- Las contraseñas de aplicación se leen de variables de entorno con
-- \getenv (cargadas con docker --env-file .env), nunca como argumentos.
-- psql solicita la contraseña maestra de forma interactiva.
--
-- Cada servicio es propietario de su base para que Flyway cree el esquema.
-- Ningún usuario de aplicación puede conectarse a las bases de otros servicios.

\set ON_ERROR_STOP on

\getenv users_password POSTGRES_USERS_PASSWORD
\getenv catalog_password POSTGRES_CATALOG_PASSWORD
\getenv reading_password POSTGRES_READING_PASSWORD

CREATE ROLE gobook_users_app LOGIN PASSWORD :'users_password';
CREATE ROLE gobook_catalog_app LOGIN PASSWORD :'catalog_password';
CREATE ROLE gobook_reading_app LOGIN PASSWORD :'reading_password';

-- En RDS el usuario maestro no es superusuario: necesita pertenecer al rol
-- para asignarlo como propietario de la base.
GRANT gobook_users_app TO CURRENT_USER;
GRANT gobook_catalog_app TO CURRENT_USER;
GRANT gobook_reading_app TO CURRENT_USER;

CREATE DATABASE gobook_users OWNER gobook_users_app;
CREATE DATABASE gobook_catalog OWNER gobook_catalog_app;
CREATE DATABASE gobook_reading OWNER gobook_reading_app;

REVOKE CONNECT, TEMPORARY ON DATABASE gobook_users FROM PUBLIC;
REVOKE CONNECT, TEMPORARY ON DATABASE gobook_catalog FROM PUBLIC;
REVOKE CONNECT, TEMPORARY ON DATABASE gobook_reading FROM PUBLIC;

GRANT CONNECT ON DATABASE gobook_users TO gobook_users_app;
GRANT CONNECT ON DATABASE gobook_catalog TO gobook_catalog_app;
GRANT CONNECT ON DATABASE gobook_reading TO gobook_reading_app;
