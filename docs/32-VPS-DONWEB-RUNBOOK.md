# Runbook del VPS de DonWeb

Bitácora operativa del cloud server de DonWeb donde se despliega Menta Dance (#380). Cada sección registra lo que se ejecutó en el servidor, con fecha y resultado, para que se pueda repetir o auditar.

## Metadata

- **Servidor**: `Menta-server-cloud`, Ubuntu 24.04, 2 vCPU, 4 GB de RAM, ~35 GB de SSD, Docker preinstalado
- **IP y puerto SSH**: se consultan en el panel de DonWeb (Cloud Servers → Software y Accesos); no se guardan en el repositorio
- **Dominios**: `mentadance.com` (BFF, con `www` como CNAME) y `api.mentadance.com` (API); los tres nombres apuntan al VPS
- **Vencimiento del plan**: 2027-10-22
- **Estado**: proyecto anterior retirado (#595); VPS aprovisionado (#590), certificado emitido (vence 2027-01-14); renovación por `webroot` aplicada el 2026-10-18 (sección 2.8); firewall del panel revisado; endurecimiento de SSH descartado por ahora. El compose de producción (#589), `deploy.sh` (#593) y `backup.sh` (#594) están instalados y en uso en el servidor: primer despliegue el 2026-10-18 (secciones 2.9, 2.10 y 2.11), y `/opt/menta/.env` ya tiene sus valores (sección 2.9, #633). Hecho en el servidor el 2026-10-17: login a Docker Hub y bucket, tokens y credenciales de R2 probados con cifrado. Lo que sigue sin ejecutar es el contenido de la demo pública (sección 2.15, #380)

> No se registran contraseñas, claves ni tokens en este documento.

---

## 1. Retiro del proyecto anterior (#595)

El VPS corría el proyecto anterior de `mentavirtual.com`. Ocupaba los puertos 80/443, la RAM y publicaba MySQL en `0.0.0.0:3306`. Decisión del dueño (2026-10-16): no tenía usuarios ni datos reales, se descarta **sin backup**.

### Inventario previo (2026-10-16, solo lectura)

| Recurso | Estado |
|---|---|
| Contenedores | `menta-app`, `menta-nginx` (80/443), `menta-db-container` (MySQL 8.0, `0.0.0.0:3306`), `menta-db-check` (detenido) |
| Imágenes | `menta-app:latest`, `mysql:8.0`, `nginx:alpine`, `nginx:latest` |
| Volúmenes | 48 (`database_menta-db-data`, `nginx_menta-app-logs`, `nginx_menta-nginx-logs` y 45 anónimos) |
| Docker | 3,9 GB en imágenes, 2,4 GB de build cache |
| Repo viejo | `/root/repos/menta-virtual-academy` |
| Tareas programadas | ninguna (`crontab` vacío) |
| Certificado | Sectigo solo para `mentavirtual.com` y `www`, vence 2026-10-23 |

### Pasos

Los comandos se corren en el VPS, en este orden.

**1. Cerrar MySQL a internet** (hecho 2026-10-16)

```bash
docker stop menta-db-container
ss -tlnp | grep ':3306' || echo "3306 cerrado"
```

> `ufw` no protege los puertos que Docker publica: Docker escribe sus propias reglas de `iptables`. Por eso se detiene el contenedor en lugar de confiar en el firewall del host.

**2. Eliminar los contenedores** (hecho 2026-10-16)

```bash
docker stop menta-nginx menta-app
docker rm menta-nginx menta-app menta-db-container menta-db-check
docker ps -a
```

Resultado: `docker ps -a` sin contenedores. `mentavirtual.com` deja de responder hasta resolver #598.

**3. Eliminar volúmenes, imágenes y build cache** (hecho 2026-10-16)

Antes de borrar se listó el contenido y se verificó que todo pertenecía al proyecto anterior:

```bash
docker volume ls
docker images
```

```bash
docker volume prune -a -f
docker image prune -a -f
docker builder prune -a -f
docker system df
```

Resultado: `docker system df` en cero (0 imágenes, 0 contenedores, 0 volúmenes, 0 B de build cache).

> Irreversible: borra también `database_menta-db-data`. Es correcto porque no hay datos que conservar.

**4. Eliminar el repo viejo** (hecho 2026-10-16)

```bash
rm -rf /root/repos/menta-virtual-academy
```

**5. Verificar** (hecho 2026-10-16)

```bash
sudo ss -tlnp | grep -E ':(80|443|3306)\b' || echo "80/443/3306 libres"
docker ps -a; docker volume ls
df -h /; free -h
```

Desde otra máquina, `nc -zv -w 5 <IP-DEL-VPS> 3306` debe fallar o dar timeout.

Resultado: en el servidor, 80/443/3306 libres; desde afuera, `nc` al 3306 dio `Operation timed out`.

### Errores comunes

- **`rg: command not found`** en el servidor: el VPS no tiene ripgrep. Usar `grep`. Ojo: con `cmd1 | rg ... || echo "ok"` el `echo` se ejecuta aunque el puerto siga abierto, porque falla `rg`.

---

## 2. Aprovisionamiento (#590)

Pasos ejecutados el 2026-10-16 en el VPS. `<PUERTO-SSH>` es el puerto SSH no estándar que figura en el panel de DonWeb.

### 2.1 Swap de 2 GB

Con 4 GB de RAM y límites de memoria por contenedor, el swap evita que el kernel mate procesos ante un pico.

```bash
fallocate -l 2G /swapfile
chmod 600 /swapfile
mkswap /swapfile
swapon /swapfile
grep -q '/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
free -h
```

### 2.2 Actualizaciones de seguridad automáticas

Ya venían activas; se verificó en lugar de reinstalar: `apt-daily-upgrade.timer` habilitado y `/etc/apt/apt.conf.d/20auto-upgrades` con las dos opciones en `"1"`.

```bash
systemctl is-enabled apt-daily-upgrade.timer
cat /etc/apt/apt.conf.d/20auto-upgrades
```

> `systemctl status unattended-upgrades` puede mostrar el servicio inactivo y aun así funcionar: lo dispara el timer.

### 2.3 Rotación de logs de Docker

Sin límite, el driver `json-file` crece sin tope y puede llenar el disco.

`/etc/docker/daemon.json`:

```json
{
  "log-driver": "json-file",
  "log-opts": { "max-size": "10m", "max-file": "3" }
}
```

```bash
python3 -m json.tool /etc/docker/daemon.json && sudo systemctl restart docker
docker info --format '{{.LoggingDriver}}'
```

Solo aplica a contenedores creados después del reinicio.

### 2.4 fail2ban sobre el puerto SSH real

El jail por defecto vigila el puerto 22, que ya no se usa; hay que fijar el puerto real. `/etc/fail2ban/jail.local`:

```ini
[DEFAULT]
bantime = 3600
findtime = 600
maxretry = 3
banaction = nftables

[sshd]
enabled = true
port = <PUERTO-SSH>
```

```bash
sudo systemctl restart fail2ban
sudo fail2ban-client status sshd
```

La tabla `inet f2b-table` de nftables se crea recién con el primer bloqueo, así que `nft list ruleset` aparece vacío antes. Prueba de que funciona, con una IP de documentación (RFC 5737):

```bash
sudo fail2ban-client set sshd banip 192.0.2.1
sudo nft list ruleset | grep 192.0.2.1
sudo fail2ban-client set sshd unbanip 192.0.2.1
```

**Baneo del operador (2026-10-18).** Al hacer el primer despliegue a mano, `ssh` probó claves de más y cayó a pedir contraseña (el usuario `deploy` no tiene, ver 2.5): tres fallos en 10 minutos bastan para que fail2ban banee la IP del operador una hora. Con `banaction = nftables` el bloqueo se ve como `Connection refused` (no como un tiempo de espera agotado), y desde SSH no se puede entrar ni como `mentaadmin`. Se resolvió desde la consola web del panel de DonWeb, como `root`:

```bash
fail2ban-client status sshd        # "Banned IP list" confirma la causa (no pegar el resultado en el repositorio)
fail2ban-client set sshd unbanip <IP-DEL-OPERADOR>
```

`fail2ban-client unban --all` **no existe** en la versión instalada (`Invalid command`); se usa `set sshd unbanip`. Mientras se opera por SSH conviene acortar el baneo sin tocar `jail.local`: `fail2ban-client set sshd bantime 900` rige solo hasta que se reinicie fail2ban, y para volver a una hora sin reiniciar es `fail2ban-client set sshd bantime 3600`. Para no caer en el baneo, siempre `-i <clave> -o IdentitiesOnly=yes` (ver 2.10) y cortar con Ctrl+C ante el primer pedido de contraseña.

### 2.5 Usuarios y accesos

| Usuario | Para qué | Acceso |
|---|---|---|
| `mentaadmin` | Administración | `sudo`, clave SSH del operador |
| `deploy` | Despliegue y operación de Compose | Clave SSH dedicada, contraseña bloqueada (`passwd -l`), grupo `docker`, dueño de `/opt/menta` |

La clave de despliegue se generó en la máquina del operador, fuera del servidor, y solo su parte pública está en `/home/deploy/.ssh/authorized_keys`. El grupo `docker` equivale a `root`: cualquiera que entre como `deploy` controla el servidor.

Una vez instalado `deploy.sh` (#593, sección 2.10), la entrada de esa clave se restringe a un comando forzado:

```
command="/opt/menta/deploy.sh",no-pty,no-port-forwarding ssh-ed25519 AAAA...
```

**Aplicado el 2026-10-18**, después del primer despliegue, como `root` en el VPS: se comprobó que `authorized_keys` tuviera una sola clave, se guardó una copia de la parte pública en `/root/authorized_keys.deploy.bak` y se antepuso `command="/opt/menta/deploy.sh",no-pty,no-port-forwarding ` a esa línea. Verificación desde la máquina del operador:

```bash
ssh -i ~/.ssh/<clave-de-deploy> -o IdentitiesOnly=yes -p <PUERTO> deploy@<HOST> "ls /"
```

No lista nada: responde `[ERROR] Digest de la API inválido…`, porque el comando pedido llega a `deploy.sh` como argumento en vez de ejecutarse. Para deshacerlo, restaurar la copia del respaldo en `authorized_keys`.

Directorios de trabajo:

```bash
install -d -o deploy -g deploy /opt/menta /opt/menta/backups
```

Archivo de secretos de la aplicación (ADR-0045). Se crea vacío, con permisos restringidos; su contenido lo define #589 con el `.env.production.example`:

```bash
sudo install -m 600 -o deploy -g deploy /dev/null /opt/menta/.env
ls -l /opt/menta/.env
# -rw------- 1 deploy deploy 0 ... /opt/menta/.env
```

Se eliminaron de `deploy` los restos de un uso anterior (`repos`, `.gradle`, `.cache`, `.docker` y una clave privada vieja). Conviene quitar también la deploy key vieja del repositorio `menta-virtual-academy` en GitHub.

### 2.6 DNS

En la zona `mentadance.com` del panel de DonWeb: registros `A` de `mentadance.com` y `api.mentadance.com` al VPS, y `www` como CNAME a `mentadance.com`. Verificación desde la máquina del operador:

```bash
dig +short mentadance.com A
dig +short www.mentadance.com
dig +short api.mentadance.com A
```

### 2.7 Lectura de imágenes desde GHCR

Token de GitHub **classic** con scope `read:packages` únicamente y vencimiento de 1 año, creado en *Settings → Developer settings → Personal access tokens → Tokens (classic)* con el nombre `menta-vps-ghcr-pull`. Como `deploy`:

```bash
read -rs -p "Token: " T; echo
echo "$T" | docker login ghcr.io -u <USUARIO-GITHUB> --password-stdin
unset T
chmod 600 ~/.docker/config.json
```

`read -rs` evita que el token quede en pantalla o en el historial. Docker avisa que guarda la credencial sin cifrar en `config.json`; es esperado y queda protegido por `chmod 600`. Resultado: `Login Succeeded`. El token vence a los 12 meses: renovarlo antes y repetir el login.

Verificado el 2026-10-18, antes del primer despliegue: como `deploy`, `grep -c 'ghcr.io' ~/.docker/config.json` dio `1`. Al desplegar, `docker compose pull` bajó las dos imágenes de GHCR sin errores de autenticación.

**Por qué hace falta el token.** Los paquetes `menta-api` y `menta-bff` no se pueden descargar sin credenciales: el 2026-11-03 el registro respondió `401` a un token anónimo de lectura, mientras que un paquete público de control respondió 200. La comprobación y su alcance (no se consultó la visibilidad exacta por la API de paquetes) están en `docs/16-CICD-PIPELINE.md`, sección "Configuración en GitHub". Si `docker compose pull` falla por autenticación, lo primero que hay que revisar es que el token siga vigente y que `~/.docker/config.json` conserve la entrada de `ghcr.io`.

#### Docker Hub (límite de descargas anónimas)

**Qué pasó (2026-10-17).** La primera descarga de `rclone/rclone` en el VPS falló con `toomanyrequests: You have reached your unauthenticated pull rate limit`. Según la documentación de Docker Hub, sin iniciar sesión el límite es de **100 descargas cada 6 horas por dirección IPv4 (o subred IPv6 /64)**, y de **200 por cuenta** gratuita autenticada. En un VPS la IP puede estar compartida o ya consumida, así que el límite se agota sin haber descargado nada. Importa más allá de `rclone`: el compose de producción baja `mysql`, `redis` y `nginx` de Docker Hub en el primer despliegue, y podría fallar igual.

**Solución.** Iniciar sesión en Docker Hub desde `deploy` con una cuenta gratuita y un **token de acceso personal de solo lectura** (*Account settings → Personal access tokens*; los nombres de los menús pueden variar). Con una cuenta creada con Google no hay contraseña para la terminal: se usa el nombre de usuario de Docker (Docker ID) y el token como contraseña.

```bash
read -rs -p "Token de Docker Hub: " T; echo
echo "$T" | docker login -u <DOCKER-ID> --password-stdin
unset T
chmod 600 ~/.docker/config.json
```

Resultado: `Login Succeeded` (con el mismo aviso de credenciales sin cifrar que GHCR). Las credenciales de Docker Hub y de GHCR conviven en el mismo `~/.docker/config.json` de `deploy`: para revocar una hay que borrar su entrada o hacer `docker logout` del registro. Se hizo el 2026-10-17; el nombre de usuario no se registra en este documento.

### 2.8 Certbot (Let's Encrypt)

Con el puerto 80 libre se usa el modo `standalone`. Instalación y prueba en seco, que valida el desafío HTTP sin emitir nada:

```bash
sudo apt install -y certbot
sudo certbot certonly --standalone --dry-run \
  -d mentadance.com -d www.mentadance.com -d api.mentadance.com \
  --register-unsafely-without-email --agree-tos
```

Resultado: `The dry run was successful`. El paquete instala `certbot.timer`, que renueva solo.

Emisión real (2026-10-16), con el mismo comando sin `--dry-run` y con el correo del operador para los avisos de vencimiento:

```bash
sudo certbot certonly --standalone \
  -d mentadance.com -d www.mentadance.com -d api.mentadance.com
```

Resultado: un único certificado para los tres nombres, en `/etc/letsencrypt/live/mentadance.com/` (`fullchain.pem` y `privkey.pem`), que vence el 2027-01-14. Let's Encrypt emite certificados de 90 días; el temporizador intenta renovar cuando faltan 30.

Verificación de la renovación automática (2026-10-16, con el puerto 80 todavía libre):

```bash
sudo certbot renew --dry-run
systemctl list-timers certbot.timer
```

Resultado: `all simulated renewals succeeded` y `certbot.timer` programado.

#### Renovación: pasar de `standalone` a `webroot` (aplicado el 2026-10-18)

`--standalone` levanta su propio servidor en el puerto 80, que a partir del primer despliegue ocupa Nginx, así que la renovación fallaría en silencio hacia el 2026-12-15 (30 días antes del vencimiento). Se eligió `webroot` porque no corta el servicio; la alternativa, `standalone` con hooks que detienen y levantan Nginx, cuesta unos segundos de caída por renovación.

Dos cambios sobre lo que hoy trae el repositorio:

- El Nginx de `infra/docker/nginx/` espera los certificados como archivos en `./certs/`. En producción se monta `/etc/letsencrypt` en solo lectura y `ssl_certificate` apunta a `/etc/letsencrypt/live/mentadance.com/`, así Nginx siempre ve el certificado vigente sin copiarlo.
- El Nginx de producción tiene que servir el desafío ACME.

Pasos de #589. Los dos primeros ya están en el repositorio (`infra/docker/prod/`); los otros se ejecutan en el VPS:

1. `infra/docker/prod/nginx/nginx.conf` tiene la `location /.well-known/acme-challenge/` en el puerto 80, con `root /var/www/certbot`.
2. `infra/docker/prod/docker-compose.prod.yml` monta `/var/www/certbot` y `/etc/letsencrypt` en solo lectura en el contenedor de Nginx.
3. El directorio del desafío y el hook de renovación, **antes del primer despliegue** (hecho el 2026-10-18). El hook recarga Nginx; si Nginx no está corriendo, no debe hacer fallar la renovación. Queda con dueño `root` y permisos `755`:

   ```bash
   sudo mkdir -p /var/www/certbot
   sudo tee /etc/letsencrypt/renewal-hooks/deploy/reload-nginx.sh >/dev/null <<'EOF'
   #!/bin/sh
   docker exec menta-nginx nginx -s reload || true
   EOF
   sudo chmod 755 /etc/letsencrypt/renewal-hooks/deploy/reload-nginx.sh
   ```

4. El cambio de `standalone` a `webroot`, **después del primer despliegue, con Nginx corriendo** (hecho el 2026-10-18). `certbot reconfigure` hace una renovación de prueba contra el entorno de staging, y esa prueba necesita que Nginx ya sirva `/var/www/certbot` en el puerto 80; antes del despliegue el puerto está libre y el desafío no tiene quién lo responda:

   ```bash
   sudo certbot reconfigure --cert-name mentadance.com \
     --authenticator webroot --webroot-path /var/www/certbot
   sudo certbot renew --dry-run
   ```

   Resultado: `Successfully updated configuration` y `all simulated renewals succeeded`.

5. El hook se prueba a mano, porque `certbot renew --dry-run` **no ejecuta los deploy hooks** (según la documentación de certbot). Resultado el 2026-10-18: `hook ok` y `menta-nginx` sigue `Up (healthy)` sin reiniciarse (solo recargó la configuración):

   ```bash
   sudo /etc/letsencrypt/renewal-hooks/deploy/reload-nginx.sh && echo "hook ok"
   docker ps --filter name=menta-nginx --format '{{.Names}} {{.Status}}'
   ```

Si el paso 4 se omite, la renovación falla sin avisar hasta que el certificado vence. Lo único que se entera es el correo de avisos de Let's Encrypt.

### 2.9 Compose de producción (#589)

Los archivos están en `infra/docker/prod/`:

| Archivo | Para qué |
|---|---|
| `docker-compose.prod.yml` | API y BFF por digest desde GHCR, MySQL 8.4.11, Redis y Nginx, con `mem_limit` en cada uno |
| `nginx/nginx.conf` | HTTPS con el certificado de Let's Encrypt, desafío ACME, host de la API y servidores por defecto |
| `production.env.example` | Nombres de las variables que van en `/opt/menta/.env` (sin valores) |

Puntos a tener en cuenta:

- `mem_limit`: API 1 GB, BFF 768 MB, MySQL 1 GB, Redis 128 MB, Nginx 128 MB. Suman unos 3 GB sobre los 4 GB del servidor, más el swap de 2.1.
- Redis tiene `--maxmemory 96mb` y `noeviction`: si se llena, responde error y la API falla cerrada, en lugar de que el kernel mate el contenedor.
- Subred de Compose fija (`172.29.250.0/24`): es la única que API y BFF aceptan como proxy de confianza para `X-Forwarded-For`. Si choca con otra red del servidor, se cambia con `MENTA_NETWORK_SUBNET`.
- El compose monta `../nginx/conf/conf.d`, así que `prod/` y `nginx/conf/conf.d/` tienen que estar juntas en el servidor. Con el despliegue automático, `deploy.sh` las recibe en cada release como un `tar.gz` y las deja en `/opt/menta/stack/` (sección 2.10); no hace falta clonar el repositorio.
- El healthcheck del contenedor de Nginx consulta `http://127.0.0.1/health`, que responde en el servidor por defecto del puerto 80. Antes consultaba `localhost`: resolvía a IPv6, donde Nginx no escucha, y por IPv4 el servidor por defecto cortaba la conexión (`return 444`), así que el contenedor habría quedado siempre `unhealthy` (corregido en #593; verificado con un Nginx real).
- Arranque a mano, solo para la primera prueba: `cd /opt/menta/stack/prod && docker compose --env-file /opt/menta/.env -f docker-compose.prod.yml up -d`. Después del primer despliegue, usar `deploy.sh`.

**Ejecutado el 2026-10-17 (VPS): `/opt/menta/.env`** (seguimiento en #610).

- `/opt/menta` es de `deploy` y `mentaadmin` no puede entrar: todo lo que esté adentro se hace con `sudo -iu deploy` (o con `sudo` puntual).
- El archivo se creó como `deploy` con `set -C` (no pisa un archivo existente) y `umask 077`, y quedó en modo `600`. Sin comillas en los valores. Los secretos se generan en el propio servidor con `openssl` y no se pegan en ningún otro lado. Formato que exige la aplicación y comando con el que se generó cada una:

  | Variable | Formato | Generación |
  |---|---|---|
  | `MYSQL_ROOT_PASSWORD`, `MYSQL_APP_PASSWORD` | arbitrario, sin comillas ni espacios | `openssl rand -hex 24` |
  | `AUTH_JWT_BASE64_SECRET` | base64, al menos 32 bytes | `openssl rand -base64 48` |
  | `AUTH_ACTIVATION_DELIVERY_KEY`, `AUTH_PASSWORD_RESET_DELIVERY_KEY` | base64 de exactamente 32 bytes (AES-256) | `openssl rand -base64 32` |
  | `BILLING_WEBHOOK_MERCADOPAGO_HMAC_SECRET`, `BILLING_BANK_TRANSFER_PROOF_TOKEN_SECRET` | arbitrario | `openssl rand -hex 32` |

  El secreto de los webhooks generado así solo sirve hasta que se conecta Mercado Pago real: la API verifica la firma `x-signature` con él, así que con pagos reales tiene que ser la clave secreta que muestra la consola de Mercado Pago para los webhooks de la aplicación (se reemplaza en `.env` y se redespliega).

- Correo: **EnvialoSimple** por SMTP, puerto **587** con `SMTP_AUTH=true` y `SMTP_STARTTLS=true`. El compose solo mapea STARTTLS (no hay variable para TLS implícito, puerto 465), así que el puerto 587 es el único que sirve.
- Quedaron vacías a propósito cinco variables: `BILLING_MERCADOPAGO_ACCESS_TOKEN` (sin ese token no hay cobros) y los cuatro datos de transferencia bancaria (CBU, alias, titular, CUIT). El token se cargó el 2026-10-20 y los datos de transferencia el 2026-11-09 (ambos abajo, #633).
- `BILLING_MERCADOPAGO_MERCHANT_ACCOUNT_ID` (#634): el ID de la cuenta vendedora de Mercado Pago. La API acepta un pago solo si coincide con el `collector_id` que devuelve Mercado Pago, así que hace falta cargarlo junto con el token. Se obtiene con ese mismo token: `curl -s -H "Authorization: Bearer <TOKEN>" https://api.mercadopago.com/users/me | jq .id`. No es el Client ID de la aplicación. No es secreto, pero tampoco se versiona.
- `API_DIGEST` y `BFF_DIGEST` no están: las escribe `deploy.sh` en cada despliegue.
- **Cómo revisar el archivo sin exponer valores:** `sed 's/=.*/=…/' /opt/menta/.env` lista los nombres, y `grep -cE '^[A-Z_]+=$' /opt/menta/.env` cuenta las vacías (eran 5; desde el 2026-10-20 eran 4, las de transferencia; desde el 2026-11-09 deben ser 0). La API no valida que los datos de transferencia estén completos (`BankAccountDetails` no comprueba que no estén en blanco): con el titular vacío arranca igual y muestra el dato en blanco, por eso este conteo es la comprobación. Ojo: una variable que **no está** en el archivo no aparece como vacía (ver el error de `set_var` abajo). No usar `grep '=$'` a secas: las claves en base64 con relleno terminan en `=` y se imprimirían enteras. Pasó ese día con las dos claves de entrega; como la API todavía no había arrancado, se regeneraron en el momento y no hubo exposición real.

**Ejecutado el 2026-10-20 (VPS): credenciales de Mercado Pago de pruebas** (#633, #634).

- **Webhooks en la consola de Mercado Pago.** La aplicación tiene dos pestañas, "Modo de prueba" y "Modo productivo", y cada una se configura por separado (URL, eventos y clave secreta). Ese día se configuró la de prueba, URL `https://api.mentadance.com/api/v1/billing/payments/mercadopago/webhook` y evento "Pagos (legacy)", pero con un vendedor de prueba **no es la que corresponde** (ver la corrección de abajo). El controlador de la API (`PaymentWebhookController`) lee `data.id` de la query y `x-request-id` y `x-signature` de los headers, y ignora el cuerpo; que "Pagos (legacy)" sea el evento correcto se confirma con la compra de prueba (#515).
- **Qué se cargó en `/opt/menta/.env`:** `BILLING_MERCADOPAGO_ACCESS_TOKEN` (el del usuario vendedor de prueba), `BILLING_MERCADOPAGO_MERCHANT_ACCOUNT_ID` (el ID de ese usuario, que se obtuvo con `GET /users/me`; el `nickname` de un usuario de prueba empieza con `TEST_USER`) y `BILLING_WEBHOOK_MERCADOPAGO_HMAC_SECRET` (la clave secreta del webhook, que reemplazó al valor aleatorio del primer arranque; se cargó la de la pestaña "Modo de prueba", suponiendo que era la que corresponde al token y al usuario de prueba; la validación contra el sandbox real (#515) mostró que no).
- **Corrección (#515, 2026-10-24): con un vendedor de prueba los pagos llegan como "Modo productivo".** En la validación local contra el sandbox real, el webhook se entregó a la URL de la pestaña "Modo productivo" y venía firmado con la clave secreta de esa pestaña, no con la de "Modo de prueba". Para que el VPS acepte pagos del vendedor de prueba hay que configurar la URL y el evento en la pestaña "Modo productivo" y cargar **su** clave en `BILLING_WEBHOOK_MERCADOPAGO_HMAC_SECRET` (con `set_var` y redespliegue, como arriba). Mientras el `.env` tenga la clave de "Modo de prueba", la API rechaza esos webhooks por firma inválida. No se verificó si la `notification_url` que la API manda en cada preferencia pisa la URL de la consola; si tras el cambio el webhook llega pero la firma falla, probar con la clave de la otra pestaña.
- **Pendiente antes de probar compras en el VPS.** El VPS corre con perfil `prod`, sin datos demo (`DemoProfileGuard` no permite combinar `demo` con `prod`), así que no hay clases ni precios. Ya existe un administrador (sección 2.14, 2026-11-09), pero la web todavía no tenía pantallas para crear ni modificar clases (#354, #367); desde #368 existen en `/gestion/cursos-presenciales` y la prueba espera a que el VPS corra una versión que las incluya.
- **Cómo se cargan sin exponer los valores**, como `deploy` y con `read -s` (no muestra lo que se escribe ni lo guarda en el historial). La función agrega la variable si no existe:

  ```bash
  set_var() { local k="$1" v="$2" tmp; tmp="$(mktemp /opt/menta/.env.XXXXXX)"
    awk -v key="$k" -v value="$v" 'index($0, key "=") == 1 { print key "=" value; done = 1; next } { print } END { if (!done) print key "=" value }' /opt/menta/.env > "$tmp"
    chmod 600 "$tmp"; mv "$tmp" /opt/menta/.env; }

  read -rsp 'Access token de pruebas: ' T; echo
  set_var BILLING_MERCADOPAGO_ACCESS_TOKEN "$T"; unset T
  ```

- **Cómo se aplican.** El contenedor lee el entorno al crearse, así que hay que redesplegar. Se usa `deploy.sh` con los digests que ya corren, que salen del propio `.env` (no son secretos): `/opt/menta/deploy.sh "$(awk -F= '/^API_DIGEST=/{print $2}' /opt/menta/.env)" "$(awk -F= '/^BFF_DIGEST=/{print $2}' /opt/menta/.env)"`. Hace el backup previo y recrea la API; con los mismos digests no cambia `previous-digests`. Ese día se hizo dos veces (backups `T173021Z` y `T173504Z`).
- **Cómo se comprueba que la API recibió los valores**, sin mostrarlos: `docker exec menta-api sh -c 'eval "val=\${BILLING_MERCADOPAGO_MERCHANT_ACCOUNT_ID}"; [ -n "$val" ] && echo con valor || echo VACÍA'` (repetir con cada variable).
- **Al pasar a cobros reales** hay que reemplazar los tres valores a la vez (token, ID de la cuenta vendedora y clave secreta, los de producción) y dar de alta el webhook en la pestaña "Modo productivo". El `.env` guarda un solo juego, no uno por modo; si hace falta tener ambos a la vez, está en análisis en #641.

**Ejecutado el 2026-11-09 (VPS): datos de transferencia, Bunny.net y SMTP** (#633).

- **Qué quedó cargado en `/opt/menta/.env`:** los cuatro datos de transferencia (`BILLING_BANK_TRANSFER_CBU`, `_ALIAS`, `_HOLDER`, `_CUIT`), los dos de Bunny.net (`APP_CDN_BUNNYNET_PULLZONEHOSTNAME`, `APP_CDN_BUNNYNET_VIDEOLIBRARYID`) y las credenciales de SMTP (`SMTP_USERNAME`, `SMTP_PASSWORD`; `SMTP_HOST`, `SMTP_PORT`, `SMTP_AUTH` y `SMTP_STARTTLS` ya estaban, ver arriba). Sin los valores de Bunny.net el compose usa `invalid-missing-config`, y sin los de transferencia la API muestra esos datos en blanco.
- **Cómo se cargaron:** editando el archivo con `nano` como `deploy`, previa copia con `cp -p /opt/menta/.env /opt/menta/.env.bak`. La copia tiene los mismos secretos, así que se borra al terminar. En ese archivo el valor va sin comillas ni espacios alrededor del `=` (Docker Compose toma las comillas como parte del valor), y `API_DIGEST` y `BFF_DIGEST` no se tocan. Para una contraseña conviene `read -s` con `set_var` (arriba), porque `nano` deja el valor en pantalla.
- **Revisión previa al despliegue:** permisos `-rw-------` con dueño `deploy`, y las variables presentes en el listado de nombres. El conteo de vacías dio 1: era `BILLING_BANK_TRANSFER_HOLDER`. Se identificó con `grep -E '^[A-Z_]+=$' /opt/menta/.env | sed 's/=$//'` (imprime solo nombres, porque la línea no tiene valor), se completó y el conteo pasó a 0.
- **Despliegue:** `deploy.sh` con los digests que ya corrían, como en la sección anterior. Backup previo `menta-20261109T231457Z`, los cinco contenedores `Healthy` y "Deploy completado".
- **Comprobación en el contenedor** (`docker exec menta-api …`, sin mostrar valores): las ocho variables llegaron con valor. Las de SMTP se miran con el nombre que les da el compose, `SPRING_MAIL_USERNAME` y `SPRING_MAIL_PASSWORD`; mirar `SMTP_USERNAME` daría "VACÍA" aunque esté bien cargada.
- **Salud:** `https://mentadance.com/` y `https://api.mentadance.com/actuator/health` devolvieron 200.
- **Qué no se comprobó:** que la variable llegue con valor prueba que está cargada, no que sea correcta. No se verificó el CBU ni el alias contra el banco, el pull zone y la librería de video contra Bunny.net (el 2026-11-29 resultó que el hostname del pull zone estaba mal cargado: ver «Incidente del 2026-11-29» más abajo), ni que las credenciales de SMTP autentiquen: no se envió ningún correo real. Esa prueba queda pendiente.
- **Mercado Pago** no cambió en este paso: sigue con las credenciales de pruebas del 2026-10-20. Pasar a cobros reales y el webhook de producción se siguen en #641 y #647.

**Antes del próximo despliegue (#840): clave de API de la biblioteca.** La API lista los videos de la biblioteca con la API de
gestión de Bunny Stream y falla cerrado igual que con la clave de firma: sin `APP_CDN_BUNNYNET_APIKEY` (la *API key* de la
página **API** de la biblioteca; **no** la *Read-only API key* ni la clave de firma, que deben ser valores distintos) **la API no
arranca**. Cargarla en `/opt/menta/.env` (valor sin comillas) **antes** de desplegar una imagen con este cambio; el compose ya la
pasa al contenedor. Solo vive en el servidor: nunca llega al BFF ni al navegador. Los supuestos sobre Bunny que siguen sin
probarse están en [ADR-0049](adr/0049-gestion-de-videos-bunny-stream.md), nota de seguimiento de #840.

**Antes del próximo despliegue (#751): clave de firma de Bunny.net.** Desde #751 la API firma las URLs de video con la
*CDN token authentication* de la biblioteca Stream y falla cerrado: sin `APP_CDN_BUNNYNET_SECURITYKEY` (la tarjeta
**Token authentication key** de **Security > General** de la biblioteca, rotulada *API key* ahí pero distinta de la API key
de la página *API*; no la resetees: esa misma clave firma los embeds y las URLs de CDN, y resetearla rompe ambos), o con el host o la biblioteca en el valor
`invalid-missing-config`, **la API no arranca**. Hay que cargarla en `/opt/menta/.env` (mismo procedimiento que las dos
variables de arriba, valor sin comillas) **antes** de desplegar una imagen con este cambio; el compose ya la pasa al
contenedor. La biblioteca debe tener *CDN token authentication* activada (en esa misma página) y *MP4 Fallback*. Si la biblioteca
restringe *Allowed domains* o activa *Block Direct URL File Access*, en producción tienen que estar los dominios reales
del sitio (se comparan con el *hostname* del `Referer`); son ajustes de Bunny.net que decide quien administra la
biblioteca. Las claves de la API y de firma se cargaron el 2026-11-29, antes del deploy de `v0.4.0`; la comprobación contra
Bunny.net se hizo ese mismo día (ver «Incidente del 2026-11-29»).

**Diagnóstico de video en producción (#751).** Si una lección no reproduce el video, la batería de Bruno
`bruno/Diagnostics/Video` pregunta, desde un equipo de desarrollo (no hace falta entrar al VPS), qué firma la API y qué
responde el CDN de Bunny.net. Es de **solo lectura** (GET/HEAD; el único POST es el login de la cuenta de diagnóstico,
que no crea datos). Manda el `Referer` del BFF (`bff_url`) como lo hace el navegador y compara contra un pedido sin `Referer`. Se corre desde `bruno/` con
`bru run "Diagnostics/Video" --env production --env-var baseUrl=... --env-var bff_url=... --env-var diagLessonId=... --env-var diagCourseId=... --env-var diagEmail=... --env-var diagPassword=...`.
Usar una cuenta de alumno dedicada al diagnóstico; las credenciales y la URL firmada son secretos (no versionarlos ni
pegar capturas de la timeline de Bruno, que muestra la URL con el token). Detalle, tabla de decisión y precauciones en la
sección "Diagnóstico de video" de [`bruno/README.md`](../bruno/README.md). Este procedimiento no se ejecutó contra
producción.

**Incidente del 2026-11-29 (#878): el video no se reproducía en producción tras el deploy de `v0.4.0`.** Eran dos errores
de configuración de `/opt/menta/.env`, cargada el 2026-11-09 (#633) y no comprobada contra Bunny.net hasta el primer uso.

- **Síntoma 1.** `/gestion/videos/{id}/ver` mostraba "la biblioteca de videos no está disponible" (503 del BFF). El log del
  BFF decía `Virtual API unavailable: preview answered without a usable URL`, y el de la API no tenía ningún WARN de
  `Bunny Stream library`: la llamada a la biblioteca funcionaba y lo que fallaba era la URL.
- **Causa 1.** `APP_CDN_BUNNYNET_PULLZONEHOSTNAME` tenía el nombre de la propiedad pegado delante del valor
  (`bunny.pull-zone-hostname=<host>`). La API firmó `https://bunny.pull-zone-hostname=<host>/…`; en esa URL Java no
  reconoce un host (`URI.getHost()` da `null`) y el BFF, que exige una URL `https` con host, la descartó. Hasta #883 la validación de
  arranque de la API no lo detectaba (rechazaba placeholders, barras y espacios, pero no un `=`); ahora exige que el
  hostname sea un nombre DNS (letras, dígitos, guiones y puntos) y la API no arranca con un valor como ese.
- **Síntoma 2.** Corregido el prefijo, la página mostraba el reproductor, pero el CDN respondía `403` al pedido del `.mp4`
  firmado. La clave de firma ya se había descartado como causa (ver abajo).
- **Causa 2.** El hostname cargado no era el del pull zone de la biblioteca. Su nombre (`menta-virtual-academy`) coincide
  con el del proyecto anterior del VPS, así que probablemente venía de esa configuración (inferencia, no verificada).
  Cada pull zone tiene su propia clave de token: firmar con la clave de la biblioteca contra otro pull zone da `403`.
- **Cómo se diagnosticó**, sin exponer ninguna clave:
  1. El log de la API, `docker logs menta-api --since 60m 2>&1 | grep "signed URL"`: la línea
     `Bunny.net signed URL: videoId=… host=… file=…` no lleva el token y muestra el host con el que se firma. Ahí se vio el
     prefijo sobrante.
  2. La clave de firma se descartó comparando una huella corta entre el `.env` local, donde funcionaba, y el del VPS:
     `grep '^APP_CDN_BUNNYNET_SECURITYKEY=' .env | cut -d= -f2- | tr -d '\n' | sha256sum | cut -c1-8` (en macOS,
     `shasum -a 256`). Las huellas coincidieron, así que la clave era la correcta.
  3. `curl -sI https://<host>/` devuelve la cabecera `cdn-pullzone`, que identifica el pull zone de un host y no es un
     secreto. Sirve para comparar el host del VPS con el de un entorno que funciona.
  4. La pestaña Red del navegador distingue un `403` de Bunny (hay código HTTP) de un error de red (`net::ERR_…`, sin
     código). La URL firmada del pedido lleva el token: no pegarla en un chat ni en un issue.
- **Arreglo.** Corregir el valor en `/opt/menta/.env` (con una copia previa, que se borra al terminar) y re-desplegar con los
  digests que ya corren, como se explica abajo en «Aplicar un cambio de `.env`». El valor correcto es el hostname del pull
  zone de la biblioteca de Bunny: conviene copiarlo del `.env` de un entorno donde la reproducción ya funcionó y comprobar
  que su `cdn-pullzone` coincida.
- **Qué se comprobó.** La vista previa de `/gestion/videos/{id}/ver` reproduce un video en producción, con el valor
  corregido y la biblioteca con *Allowed domains* `mentadance.com`, *Block Direct URL File Access* activo y *Enable direct
  play* apagado.
- **Qué no se comprobó.** Si hacía falta agregar `mentadance.com` a *Allowed domains*: se agregó durante el diagnóstico,
  antes de dar con la causa, y no se probó sin él. Tampoco la reproducción de una lección por un alumno con suscripción,
  el rol de instructor, otros navegadores ni dispositivos, ni la carga de las miniaturas del listado en producción.

**Aplicar un cambio de `.env`.** Un cambio en `/opt/menta/.env` no llega al contenedor hasta recrearlo. Se aplica
re-desplegando con los digests que ya corren, que se leen del propio archivo; como `previous-digests` solo se reescribe
cuando los digests cambian (`infra/docker/prod/deploy.sh`), el punto de rollback a la versión anterior no se pisa:

```bash
cp -p /opt/menta/.env /opt/menta/.env.bak        # antes de editar; tiene los mismos secretos
# ... editar el valor ...
API_D=$(grep '^API_DIGEST=' /opt/menta/.env | cut -d= -f2-)
BFF_D=$(grep '^BFF_DIGEST=' /opt/menta/.env | cut -d= -f2-)
echo "API=${API_D:0:19}…  BFF=${BFF_D:0:19}…"      # si alguno sale vacío, no seguir
/opt/menta/deploy.sh "$API_D" "$BFF_D"           # backup previo, recreación y health check
docker exec menta-api printenv APP_CDN_BUNNYNET_PULLZONEHOSTNAME   # el hostname no es secreto
rm /opt/menta/.env.bak
```

Para una clave, no imprimir el valor: comparar la huella de 8 caracteres de arriba. Comprobar siempre en el contenedor
(`docker exec menta-api printenv …`) y no solo en el archivo, porque el archivo cambia sin que la API lo note.

### 2.10 Despliegue con deploy.sh (#593)

`infra/docker/prod/deploy.sh` es lo único que ejecuta la clave SSH de despliegue. Lo llama el job `deploy` de `release.yml` con los digests de las imágenes y la configuración del stack (contrato y pasos en `docs/16-CICD-PIPELINE.md`, "Contrato con `deploy.sh`"). Se probó con un Docker real: el backup y su restauración (33 tablas del esquema), la lectura del health de API, BFF y Nginx, y la poda de imágenes. Las pruebas de lógica están en `infra/docker/prod/deploy.test.sh` y corren en CI.

**Archivos en el servidor:**

| Ruta | Contenido |
|---|---|
| `/opt/menta/deploy.sh` | El script (lo instala el operador; no se actualiza solo) |
| `/opt/menta/.env` | Secretos y `API_DIGEST` / `BFF_DIGEST` (los reescribe el deploy) |
| `/opt/menta/stack/` | Configuración del release: `prod/` y `nginx/conf/conf.d/` |
| `/opt/menta/previous-digests` | Digests de la versión anterior, en una línea |
| `/opt/menta/backups/` | `menta-<fecha>.sql.gz` previos a cada deploy (los últimos 14) |

**Instalación (hecha el 2026-10-17).** Como `mentaadmin`, con el `deploy.sh` del commit que se va a desplegar copiado al servidor:

```bash
sudo install -m 750 -o deploy -g deploy deploy.sh /opt/menta/deploy.sh
```

Se verificó que el instalado es idéntico al del repositorio: `sha256sum deploy.sh` en la máquina del operador y `sudo sha256sum /opt/menta/deploy.sh` en el servidor dan el mismo hash, y `sudo stat -c '%a %U:%G' /opt/menta/deploy.sh` da `750 deploy:deploy`. Con `sudo` porque `mentaadmin` no puede entrar a `/opt/menta`.

Pasos para el primer despliegue, en este orden:

1. Completar `/opt/menta/.env` (sección 2.9) y hacer el login a GHCR de `deploy` (sección 2.7).
2. Publicar un tag con sufijo (`v0.2.0-rc.N`): crea las imágenes y la pre-release sin desplegar y deja los digests en las notas.
3. Desplegar a mano esa primera vez, desde la máquina del operador y con la clave de despliegue todavía sin comando forzado. La clave se pasa explícitamente y con `IdentitiesOnly`, para que `ssh` no pruebe otras y fail2ban no banee al operador (sección 2.4). Desde macOS, `COPYFILE_DISABLE=1` y `--no-xattrs` evitan que `tar` agregue entradas `._*` (AppleDouble) que el validador del script rechaza:

   ```bash
   COPYFILE_DISABLE=1 tar --no-xattrs -czf - -C infra/docker prod nginx/conf/conf.d \
     | ssh -i ~/.ssh/<clave-de-deploy> -o IdentitiesOnly=yes -p <PUERTO> deploy@<HOST> \
       /opt/menta/deploy.sh <digest-api> <digest-bff>
   ```

4. Comprobar los servicios y completar la renovación de certbot por `webroot` (sección 2.8).
5. Recién entonces restringir la clave en `/home/deploy/.ssh/authorized_keys` al comando forzado (sección 2.5) y cargar los secretos del Environment `production` (ver `docs/16-CICD-PIPELINE.md`, "Configuración en GitHub").

Con el comando forzado, la clave de despliegue ya no abre una shell: la administración se hace como `mentaadmin` y `sudo -iu deploy`.

#### Primer despliegue (ejecutado el 2026-10-18)

Se desplegó `v0.2.0-rc.2` a mano, con los pasos 1 a 4 de arriba. El camino hasta ahí, con lo que falló:

1. **`v0.2.0-rc.1`: Trivy rechazó las imágenes.** El job `publish` de `release.yml` cortó antes de publicar nada en GHCR por CVE-2026-77214 (HIGH) en `libexpat` 2.8.5-r0, que viene en el Alpine 3.24 de la imagen base y entra por `fontconfig`. Todavía no hay una imagen de Temurin sobre Alpine 3.24 con `libexpat` 2.9.0. Se pasaron los Dockerfiles a `eclipse-temurin:21.0.12.1_1-jre-alpine-3.23` (#612, PR #613) y se volverá a 3.24 cuando Temurin publique con `libexpat` >= 2.9.0. Después, aun en 3.23, la imagen de Temurin seguía trayendo `libexpat` 2.8.5-r0 (el repositorio de Alpine ya tenía 2.9.0-r0) y los Dockerfiles pasaron a correr `apk upgrade --no-cache libexpat` (#622, ver `docs/16-CICD-PIPELINE.md`, "Imágenes de contenedor"). El tag `v0.2.0-rc.1` quedó sin imágenes ni release.
2. **`v0.2.0-rc.2`: un test intermitente.** El primer intento falló en `:api:app:test` (`PaymentExpirySweepIntegrationTest`, `a_stale_unproven_payment_expires_and_cancels_the_subscription`); al reintentar solo el job fallido (`gh run rerun --failed`) pasó con el mismo código. La causa no se investigó.
3. **El release publicó** las dos imágenes por digest y la pre-release; el job `deploy` quedó omitido porque el tag tiene sufijo.
4. **Autenticación SSH.** El primer intento no usó la clave de despliegue, `ssh` cayó a pedir contraseña (el usuario `deploy` no tiene) y fail2ban baneó la IP del operador (sección 2.4).
5. **Paquete rechazado.** `deploy.sh` respondió `Ruta inesperada en la configuración del stack: ._prod` y terminó sin tocar nada: el `tar` de macOS había agregado una entrada AppleDouble. Se resolvió con `COPYFILE_DISABLE=1` y `--no-xattrs`. Los avisos `Ignoring unknown extended header keyword 'LIBARCHIVE.xattr.com.apple.provenance'` que imprime el `tar` GNU del servidor son inofensivos.
6. **MySQL no llegó a `healthy` en la primera inicialización.** `docker compose up` terminó con `dependency failed to start: container menta-mysql is unhealthy` y `deploy.sh` con `[ERROR] docker compose up falló`. MySQL estaba bien (`oom=false`, sin errores en los logs): inicializar el directorio de datos, crear la base y el usuario y reiniciar tardó unos 70 segundos, y el healthcheck del compose (`start_period: 30s` más 5 reintentos de 10 s) se agota antes. Como el volumen quedó inicializado, el segundo arranque no repite esa inicialización.
7. **Reintento: éxito.** Mismo comando. Esta vez hizo el `mysqldump` previo (`/opt/menta/backups/menta-<fecha>.sql.gz`), bajó las imágenes, levantó el stack y terminó con `Stack saludable tras 0s` y `Deploy completado`.

Verificación desde fuera, el mismo día: `https://mentadance.com/` responde 200, `https://www.mentadance.com/` y `http://mentadance.com/` redirigen con 301 a `https://mentadance.com/`, `https://api.mentadance.com/actuator/health` responde 200 con `status: UP`, y el certificado es de Let's Encrypt y vence el 2027-01-14.

#### Comando forzado y Environment `production` (ejecutado el 2026-10-18 y 2026-10-19)

1. **Comando forzado** en la clave de despliegue, verificado (sección 2.5).
2. **Huella del servidor.** Antes de guardar `DEPLOY_KNOWN_HOSTS` se comparó la huella de la clave de host del servidor (`ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub`, en el VPS) con la que presenta el puerto real (`ssh-keyscan -p <PUERTO> -t ed25519 <HOST> | ssh-keygen -lf -`, en la máquina del operador). Coincidían. Esa línea es lo único que impide aceptar un servidor falso, porque el workflow usa `StrictHostKeyChecking=yes`.
3. **Environment `production` creado, sin reglas de protección.** Agregar al operador como *required reviewer* falló con `HTTP 422` (`Failed to create the environment protection rule. Please ensure the billing plan supports the required reviewers protection rule`): el repositorio era privado y el plan no lo permite, aunque la API reporte el plan de la organización como `team`.
4. **Cinco secretos cargados** con `gh secret set <NOMBRE> --env production` (el valor se pega en el prompt, nunca como argumento): `DEPLOY_HOST`, `DEPLOY_PORT`, `DEPLOY_USER`, `DEPLOY_SSH_KEY` y `DEPLOY_KNOWN_HOSTS`. `gh secret list --env production` los muestra con su fecha de actualización y sin los valores.
5. **Required reviewer agregado el 2026-10-19**, una vez que el repositorio pasó a ser público: `gh api -X PUT repos/<ORG>/<REPO>/environments/production -F prevent_self_review=false -F "reviewers[][type]=User" -F "reviewers[][id]=<ID-DEL-USUARIO>"`. El `PUT` reemplaza la configuración del Environment, por eso conviene mirar antes qué tiene. `prevent_self_review` queda apagado: el proyecto lo mantiene una sola persona, que publica el tag y aprueba. Desde esa fecha el job `deploy` de un tag estable espera la aprobación ("Review deployments" en la página del run).

#### Primer deploy estable: `v0.2.0` por `release.yml` (2026-10-19)

El tag `v0.2.0` se publicó desde `main` (merge del PR #620). El workflow corrió `build`, `publish` (con el gate de Trivy), `release` y `deploy` (este último esperó la aprobación del *required reviewer*). Terminó en `Success`: el job `deploy` duró 50 s y el run completo, 24 min.

- Digests desplegados (están en las notas del release): API `sha256:4e8b92742c2c4bdb3b0e8ff50c2ecc3efb39790b5affe1dcc930d92cb9ccdcb7`, BFF `sha256:ebaf51ec67d41d94b1bc68ecdd77e3b7a463153a4a2498a86159e2865be70c43`.
- El log de `deploy.sh` terminó con `Stack saludable tras 0s` y `Deploy completado`, y dejó el backup previo `menta-20261019T224918Z.sql.gz`.
- Desde fuera: `https://mentadance.com/health`, `https://mentadance.com/` y `https://api.mentadance.com/actuator/health` respondieron 200 (la API con `status: UP`, base incluida).

#### Prueba de rollback (2026-10-20)

Se probó en el servidor, como `deploy`, con `v0.2.0` corriendo y `previous-digests` apuntando a `v0.2.0-rc.2`:

1. **Ida a `rc.2`.** `/opt/menta/deploy.sh $(cat /opt/menta/previous-digests)` imprimió `Desplegando API sha256:38c299c2…` y `BFF sha256:7c946291…` (los digests de `rc.2`), hizo el backup previo (`menta-20261020T141552Z.sql.gz`), levantó el stack y terminó con `Stack saludable tras 0s` y `Deploy completado`. `docker inspect` confirmó que `menta-api` y `menta-bff` corrían esas imágenes, `/health` respondió 200 y `/actuator/health` de la API dio `UP` (base, Redis y correo incluidos). La API de `rc.2` arrancó sobre la base que ya había migrado `v0.2.0`: en este caso no hubo migración incompatible.
2. **Vuelta a `v0.2.0`.** El mismo comando, porque `deploy.sh` guarda lo que estaba corriendo en `previous-digests` antes de cada cambio. Desplegó `4e8b9274…` / `ebaf51ec…`, hizo su backup (`menta-20261020T141718Z.sql.gz`), terminó healthy y `/health` respondió 200.

En ambos tramos la API y el BFF quedaron `Healthy` a los 23 a 31 s del `up`.

Lo que conviene saber al usarlo:

- **Repetir el comando alterna entre las dos versiones**, no retrocede más. Antes de ejecutarlo hay que mirar `cat /opt/menta/previous-digests` y comprobar que son las del release al que se quiere volver.
- Si se ejecuta de más, el segundo run redesplega la versión de la que se venía. Ese día hubo antes de esta prueba dos deploys manuales más (backups `T125015Z` y `T135916Z`), cuyo detalle no quedó registrado; por eso se repitió el rollback con la salida a la vista. `docker inspect` antes y después permite saber qué quedó corriendo.
- Cada ejecución hace un `mysqldump`, así que cada rollback suma un backup (se conservan 14).

**Rollback manual.** Si el deploy termina con "no respondió UP", el script imprime el comando para volver atrás. Como `deploy`:

```bash
cat /opt/menta/previous-digests
/opt/menta/deploy.sh $(cat /opt/menta/previous-digests)
```

Las imágenes anteriores siguen en el servidor (el script conserva la actual y la anterior), así que el `pull` es corto (6 a 15 s en la prueba). Esto **no revierte la base de datos**: si la release trajo una migración de Flyway incompatible con la versión anterior, hay que restaurar antes el backup que `deploy.sh` hizo justo antes de ese deploy.

**Restaurar un backup.** El volcado se probó restaurado sobre una base con datos modificados y sobre una base borrada y recreada (que además elimina las tablas que el backup no tiene). Para dejar el esquema exactamente como estaba (incluida la historia de Flyway), se borra y se recrea la base y se restaura, con la API y el BFF detenidos:

```bash
cd /opt/menta/stack/prod
docker compose --env-file /opt/menta/.env -f docker-compose.prod.yml stop api bff
docker exec menta-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --user=root -e "DROP DATABASE menta; CREATE DATABASE menta"'
gzip -dc /opt/menta/backups/menta-<fecha>.sql.gz \
  | docker exec -i menta-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql --user=root menta'
/opt/menta/deploy.sh $(cat /opt/menta/previous-digests)
```

El usuario de la aplicación conserva sus permisos porque son sobre el nombre de la base. Este backup (el previo a cada deploy) es solo de la base y solo local; el diario con copia fuera del servidor, que incluye los comprobantes de transferencia, es el de la sección 2.11.

#### Deploy de `v0.2.1` por `release.yml` (2026-10-20)

Se publicó para llevar al VPS el compose con `BILLING_MERCADOPAGO_MERCHANT_ACCOUNT_ID` (#634, #635): un `deploy.sh` a mano con los mismos digests no trae el compose nuevo, porque sin entrada estándar usa el ya instalado; solo lo instala el `tar.gz` que manda `release.yml`.

- El PR `release/0.2.1` → `main` (#636) salió marcado como desactualizado por la regla "Require branches to be up to date" y se actualizó con el botón "Update branch" (el árbol resultante era idéntico); se mergeó con merge commit (ver `docs/16-CICD-PIPELINE.md`, "Backport de `main` a `develop`"). El tag `v0.2.1` se creó a mano sobre el merge; automatizarlo es #639.
- El job `deploy` esperó la aprobación del revisor del Environment `production` y duró 53 s. Digests desplegados: API `sha256:3160a44df6201486a85dd4940249bc15f4563fac640e41baf8920111c6e8fc50`, BFF `sha256:77543160860b0647092b5ea0344c5b21f4932e85a471f10ddbdc6f600692f0b9`.
- El log trae el backup previo (`menta-20261020T161213Z.sql.gz`), `La configuración cambió: se recrea Nginx` (el compose nuevo quedó instalado), `Stack saludable tras 0s` y `Deploy completado`. No apareció el aviso de que `deploy.sh` esté desactualizado.
- Desde fuera: `https://mentadance.com/health`, `https://mentadance.com/` y `https://api.mentadance.com/actuator/health` respondieron 200 (API `UP`, base incluida).
- Por la lógica de `deploy.sh`, `previous-digests` quedó con los digests de `v0.2.0` (no se leyó el archivo después).

#### Errores comunes del despliegue

- `No se pudieron descargar las imágenes`: venció o falta el login a GHCR del usuario `deploy` (sección 2.7; el token dura 12 meses). El estado del servidor no cambia.
- `Hay otro deploy en curso`: otro `deploy.sh` tiene el lock (`/opt/menta/deploy.lock`); el lock se libera solo cuando ese proceso termina.
- `AVISO: ... difiere del deploy.sh de este release`: hay una versión nueva del script; reinstalarlo con el `install` de arriba. El deploy continúa con la versión instalada.
- `mysqldump falló` o `backup ... incompleto`: no se despliega nada. Ver el espacio en disco (`df -h /opt/menta`) y que `menta-mysql` esté `healthy`.
- `Ruta inesperada en la configuración del stack: ._...`: el `tar` es de macOS y agregó entradas AppleDouble; usar `COPYFILE_DISABLE=1 tar --no-xattrs` (paso 3 de arriba). No se tocó nada en el servidor.
- `container menta-mysql is unhealthy` en el primer `compose up`: la inicialización del volumen nuevo tarda más que la ventana del healthcheck. Con `docker inspect menta-mysql` en `healthy` y sin errores en `docker logs menta-mysql`, alcanza con repetir el mismo comando de despliegue.
- `Permission denied` pidiendo contraseña y luego `Connection refused`: `ssh` no usó la clave de despliegue y fail2ban baneó la IP (sección 2.4). Pasar `-i <clave> -o IdentitiesOnly=yes`.
- Una variable nueva del `.env` queda **vacía en el contenedor** aunque "se cargó": la primera versión de `set_var` solo reemplazaba líneas existentes, así que con una variable que no estaba en el archivo (`BILLING_MERCADOPAGO_MERCHANT_ACCOUNT_ID`, agregada al compose después de crear el `.env`) no hacía nada y no avisaba. El chequeo de variables vacías tampoco la detecta, porque ausente no es vacía. Se vio al comprobar dentro de `menta-api`; se corrigió con la versión de arriba, que agrega la línea si falta, y un segundo deploy.

### 2.11 Backups diarios y monitoreo (#594)

Con un único VPS, un backup que vive en el mismo servidor no protege de perderlo. `infra/docker/prod/backup.sh` hace cada día un `mysqldump` y un `tar` de los comprobantes de transferencia (`payment_proofs_data`, que no se pueden regenerar), los copia **cifrados** a un almacenamiento S3-compatible fuera del VPS y avisa a un monitor externo. Las pruebas de lógica están en `infra/docker/prod/backup.test.sh` y corren en CI.

**Archivos en el servidor:**

| Ruta | Contenido |
|---|---|
| `/opt/menta/backup.sh` | El script (se instala desde `/opt/menta/stack/prod/`, que `deploy.sh` actualiza en cada release) |
| `/opt/menta/backup.env` | Credenciales del almacenamiento, claves de cifrado y retención (`chmod 600`, dueño `deploy`; los nombres están en `infra/docker/prod/backup.env.example`) |
| `/opt/menta/backups/daily/` | `menta-<fecha>.sql.gz` y `proofs-<fecha>.tar.gz`; se conservan los últimos 7 de cada uno |
| `/etc/systemd/system/menta-backup.{service,timer}` | Corre `backup.sh` todos los días a las 06:30 UTC (03:30 en Argentina), con `Persistent=true` por si el servidor estaba apagado |

**Cómo funciona.** Verifica el volcado (`gzip -t` y la línea `Dump completed`), archiva los comprobantes desde el contenedor de la API, copia ambos con `rclone` y comprueba que el almacenamiento externo tenga los dos archivos con el mismo tamaño. Recién entonces borra lo que supere los 30 días fuera del servidor, sin tocar nunca el backup que acaba de subir. `rclone` corre como la imagen oficial con versión y digest fijos (igual que Trivy), así que no hay nada que instalar. El cifrado es del lado del cliente (`rclone crypt`, incluye los nombres de archivo): el proveedor guarda solo datos ilegibles. Si algo falla, el script sale con error y llama a `BACKUP_PING_URL/fail`; si deja de correr, el monitor avisa porque no recibe el ping diario.

**Relación con la copia de seguridad del panel de DonWeb.** El plan incluye una copia semanal del servidor entero (el panel muestra las últimas cuatro, del 2026-09-24 al 2026-10-15). No reemplaza a este backup, porque cubre otra cosa:

| | Copia del panel de DonWeb | `backup.sh` |
|---|---|---|
| Frecuencia | Semanal | Diaria |
| Qué guarda | El servidor entero (sistema, Docker, configuración y datos) | Solo los datos: la base y los comprobantes |
| Dónde vive | En DonWeb, en la misma cuenta que el servidor | En otro proveedor, cifrada |
| Pérdida máxima de datos | Hasta 7 días | Hasta 24 horas |
| Sirve para | Recuperar el servidor si se rompe el sistema | Recuperar los datos aunque se pierda la cuenta o el proveedor |

Con una semana de ventana se perderían pagos y comprobantes que no se pueden regenerar, y la copia del panel comparte cuenta y proveedor con el servidor. No se sabe cómo toma DonWeb la copia, así que no se da por hecho que la base quede consistente como con un `mysqldump`. Se mantiene el backup diario: cuesta centavos y acorta la pérdida máxima de 7 días a 24 horas.

**Qué se probó (en local, sin tocar el VPS).** Con MySQL 8.4.11, la API y un servidor S3 local (el propio `rclone serve s3`) reales, `backup.sh` generó el volcado (las 33 tablas del esquema más una tabla de control creada para la prueba) y el archivo de comprobantes, ambos con modo 600, y los subió. En el almacenamiento los nombres se ven cifrados y el objeto crudo no contiene texto legible (0 apariciones de `CREATE TABLE`). Después, en una base MySQL vacía: se descargó y descifró el backup, se restauró (34 tablas, la fila de control incluida), se recuperó el comprobante y **la API arrancó contra la base restaurada con `status: UP`** y las 27 migraciones de Flyway en su historia. Falta repetir el simulacro con el almacenamiento real y el VPS (ver "Pendiente de ejecutar").

**Hallazgo corregido en este issue.** El directorio de comprobantes no existía en la imagen de la API: Docker crea el punto de montaje del volumen con dueño `root` y la API corre como `menta` (uid 1000), así que **no podía escribir ningún comprobante** (se reprodujo: `touch: Permission denied`). `Dockerfile.api` ahora crea `/var/menta-dance/payment-proofs` con dueño `menta`: un volumen nuevo hereda dueño y permisos de la ruta de la imagen. Vale para volúmenes nuevos; si ya existiera un `payment_proofs_data` creado con la imagen anterior, hay que corregir el dueño a mano (`docker exec -u root menta-api chown menta:menta /var/menta-dance/payment-proofs`).

**Puesta en marcha en el VPS** (seguimiento en #610). Los pasos 1 y 2 están hechos y probados desde el VPS (2026-10-17); del 3 al 6 falta ejecutar. Lo ejecutado y sus resultados están en "Ejecutado el 2026-10-17", más abajo.

1. **Almacenamiento externo** (hecho el 2026-10-17: Cloudflare R2). Crear un bucket en un proveedor S3-compatible y una clave de acceso limitada a ese bucket. Opción recomendada: **Cloudflare R2**; alternativa: Bunny Storage (más abajo). Cualquier otro proveedor S3-compatible también sirve, porque solo cambian las variables `RCLONE_CONFIG_OFFSITE_*`.

   **Cloudflare R2** (recomendado). Los pasos y las cifras salen de la documentación oficial de Cloudflare (consultada el 2026-10-17); los nombres de los botones del panel pueden variar.

   - **Costo.** Almacenamiento *Standard*: 10 GB-mes gratis y después $0,015/GB-mes; 1 millón de operaciones de clase A (escrituras y listados) y 10 millones de clase B (lecturas y `HEAD`) gratis al mes; salida de datos gratis; `DeleteObject` no se cobra. Una corrida del backup hace unas 20 operaciones, así que son unas 600 al mes. El almacenamiento es aproximadamente (tamaño de los comprobantes) × 30 copias: se pasa de los 10 GB gratis con unos 330 MB de comprobantes, y cada GB de más cuesta $0,015 al mes. En el panel, la suscripción a R2 se agrega a la cuenta con un método de pago y solo se cobra si se superan esos límites.
   - **Bucket.** Crear un bucket (el del proyecto se llama `menta-dance-backups`; creado el 2026-10-17 con clase *Estándar* y acceso público *Deshabilitado*) con ubicación automática y **sin acceso público** (no habilitar el dominio `r2.dev` ni un dominio personalizado). No elegir una jurisdicción (UE, EE. UU., FedRAMP) salvo que se necesite: obliga a usar otro endpoint.
   - **Token.** En *R2 object storage → Overview → API Tokens → Manage*, crear un **Account API token** (los de usuario dejan de funcionar si se quita al usuario de la cuenta) con permiso **Object Read & Write**, limitado **solo a ese bucket**. El panel muestra el *Access Key ID* y el *Secret Access Key* **una sola vez**: copiarlos directo a `/opt/menta/backup.env`, nunca al repositorio ni a un chat. Crear también un segundo token **Object Read only** para el simulacro y para restaurar desde otra máquina: no puede borrar ni pisar backups. Ver abajo "Cómo obtener el ID y el secreto" si el token se creó desde la pantalla genérica de *Tokens de API de cuenta*.
   - **Endpoint.** `https://<ACCOUNT_ID>.r2.cloudflarestorage.com`; el ID de la cuenta está en el panel de Cloudflare.
   - **Variables** de `/opt/menta/backup.env`:

     ```
     RCLONE_CONFIG_OFFSITE_PROVIDER=Cloudflare
     RCLONE_CONFIG_OFFSITE_ENDPOINT=https://<ACCOUNT_ID>.r2.cloudflarestorage.com
     RCLONE_CONFIG_OFFSITE_ACCESS_KEY_ID=<Access Key ID>
     RCLONE_CONFIG_OFFSITE_SECRET_ACCESS_KEY=<Secret Access Key>
     RCLONE_CONFIG_OFFSITE_ACL=private
     RCLONE_CONFIG_OFFSITE_NO_CHECK_BUCKET=true
     RCLONE_CONFIG_OFFSITECRYPT_REMOTE=offsite:menta-dance-backups/menta
     ```

     `NO_CHECK_BUCKET=true` es obligatorio con un token de permisos de objeto: la guía de `rclone` de Cloudflare advierte que sin él se obtienen errores. La región se deja vacía (R2 usa `auto`).
   - **Compatibilidad con `backup.sh`.** R2 implementa todas las operaciones que usa `rclone` en el script (`PutObject`, `HeadObject`, `ListObjectsV2`, `DeleteObject`, y también el borrado por lotes y el multipart). Cloudflare indica que la implementación de la API S3 sigue en progreso, así que el primer backup y el simulacro de restauración (pasos 4 y 6) siguen siendo la prueba real.

   **Alternativa: Bunny Storage**, que ya se usa para los videos. Más cara en la práctica ($0,02/GB por las dos regiones obligatorias) y con la compatibilidad S3 en *Public preview*:

   - Crear una **zona de almacenamiento nueva y propia** (por ejemplo `menta-backups`; el nombre admite letras, números y guiones, mínimo 4 caracteres), separada de la de los videos, para que la clave del backup no pueda tocar los videos ni al revés. Activar *S3 Compatibility* **al crearla**: según la documentación de Bunny no se puede activar después en una zona existente (por eso la zona de los videos no sirve).
   - **No conectarle ninguna Pull Zone (CDN)**: así los backups nunca quedan servidos por una URL pública.
   - Tier *Standard*. Bunny exige una **región principal y al menos una de réplica** (por ejemplo Los Angeles y Frankfurt); las réplicas no se pueden quitar después de crear la zona. Al crearla (2026-10-17) el panel mostraba $0,02/GB al mes con dos regiones y $0,01/GB con una; comprobar el precio vigente. Para unos pocos MB son centavos.
   - **Datos de acceso** (pestaña *Access* de la zona, según la documentación de Bunny): *Access Key ID* = nombre de la zona, *Secret Access Key* = contraseña de la zona, y endpoint `https://<región>-s3.storage.bunnycdn.com`, donde `<región>` es el código de la región **principal** (`la` para Los Angeles, `de` Frankfurt, `ny` New York, etc.). Van en `/opt/menta/backup.env`, nunca en el repositorio ni en un chat:

     ```
     RCLONE_CONFIG_OFFSITE_PROVIDER=Other
     RCLONE_CONFIG_OFFSITE_ENDPOINT=https://la-s3.storage.bunnycdn.com
     RCLONE_CONFIG_OFFSITE_REGION=la
     RCLONE_CONFIG_OFFSITE_ACCESS_KEY_ID=<nombre de la zona>
     RCLONE_CONFIG_OFFSITE_SECRET_ACCESS_KEY=<contraseña de la zona>
     RCLONE_CONFIG_OFFSITECRYPT_REMOTE=offsite:<nombre de la zona>/menta
     ```

     El nombre de la zona hace de bucket. La pestaña *Access* también ofrece una **contraseña de solo lectura**: usarla para restaurar desde otra máquina o para el simulacro, así esa máquina no puede borrar ni pisar backups.
   - **Compatibilidad con `backup.sh`.** La documentación de Bunny tiene un ejemplo con `rclone` y `provider=Other`. Se comprobó en local qué pedidos S3 hace `rclone` en las tres operaciones del script (copiar, verificar por tamaño y borrar por antigüedad): `HEAD` de objeto, `PUT` de objeto, listado y `DELETE` de un objeto. Las cuatro están en la lista de operaciones que soporta Bunny. No usa el borrado por lotes (`DeleteObjects`, que Bunny no soporta), no crea buckets ni usa operaciones de multipart para archivos chicos. Bunny no ofrece políticas de ciclo de vida ni cifrado del lado del servidor: la retención la aplica el propio script y el cifrado es el de `rclone crypt`. Tampoco guarda metadatos propios (`x-amz-meta-*`), así que la antigüedad de cada archivo sale de su fecha de subida.
   - Por ser *Public preview*, el primer backup y el simulacro de restauración con la zona real (pasos 4 y 6) son obligatorios antes de confiar en ella: lo único que no se pudo probar es la conexión con Bunny en sí (firma de las peticiones, región y comportamiento real del servicio). Si diera problemas, cambiar a otro proveedor son solo las variables `RCLONE_CONFIG_OFFSITE_*` de `backup.env`.
2. **Claves de cifrado** (hecho el 2026-10-17). Generar dos claves largas, guardarlas **en texto plano en un gestor de contraseñas fuera del servidor** (sin ellas los backups no se pueden descifrar) y ofuscarlas para `rclone`:

   ```bash
   read -rs -p "Clave: " K; echo
   docker run --rm rclone/rclone:1.75.2 obscure "$K"
   unset K
   ```

   `read -rs` evita que la clave quede en pantalla o en el historial del shell. Se repite para la segunda clave.

3. **Instalar los archivos**, como `mentaadmin` (después de un deploy que haya dejado `/opt/menta/stack/prod/` actualizado). `backup.env` ya se creó a mano el 2026-10-17, porque ese deploy todavía no se hizo; faltan `backup.sh` y las unidades de systemd:

   ```bash
   sudo install -m 750 -o deploy -g deploy /opt/menta/stack/prod/backup.sh /opt/menta/backup.sh
   sudo cp /opt/menta/stack/prod/systemd/menta-backup.service /opt/menta/stack/prod/systemd/menta-backup.timer /etc/systemd/system/
   ```

   **No volver a instalar `backup.env.example` sobre `/opt/menta/backup.env`**: `install` lo pisaría y se perderían las claves de cifrado ofuscadas. El `backup.env` se crea una sola vez (ver la tabla de abajo, 2026-10-17); `BACKUP_PING_URL` se agrega después, cuando exista el monitor *heartbeat*. Si está vacío, `backup.sh` no avisa y el backup funciona igual. El formato del archivo es el de `docker --env-file`: una variable por línea, sin comillas.

4. **Primer backup a mano**, antes de activar el timer:

   ```bash
   sudo systemctl daemon-reload
   sudo systemctl start menta-backup.service
   journalctl -u menta-backup.service -n 30 --no-pager
   ```

   Debe terminar con `Backup completado`. Los avisos `Config file ... not found` y `No common hash found` de `rclone` son normales: la configuración viene de variables de entorno y un remoto cifrado no tiene hashes comparables, por eso se compara el tamaño.
5. **Activar el timer** y comprobar la próxima ejecución:

   ```bash
   sudo systemctl enable --now menta-backup.timer
   systemctl list-timers menta-backup.timer
   ```

6. **Simulacro de restauración en el VPS** (el criterio de aceptación pide hacerlo al menos una vez): bajar el último backup del almacenamiento externo, restaurarlo en una base vacía y levantar la API contra ella, como se hizo en local. Anotar acá la fecha y el resultado.

**Ejecutado el 2026-10-17 (VPS, usuario `deploy`):**

| Paso | Resultado |
|---|---|
| Bucket `menta-dance-backups` en R2 (clase *Estándar*, acceso público *Deshabilitado*) y dos tokens de cuenta: escritura (*Workers R2 Storage Bucket Item* con Read y Edit, vence al año) y solo lectura | Creados. Los valores, en el gestor de contraseñas; el de solo lectura no va en el servidor |
| Dos claves de cifrado (`openssl rand -base64 33`) y su versión ofuscada con `rclone obscure` | Claves en el gestor de contraseñas; las ofuscadas, en `backup.env` |
| `/opt/menta/backup.env` creado a mano (`install -m 600 -o deploy -g deploy`), con las variables de R2 y del remoto cifrado | Creado |
| `rclone lsf offsite:menta-dance-backups` | Bucket vacío, sin errores: las credenciales son correctas |
| `rcat`, `lsf` y `deletefile` de un archivo de prueba en `offsite:` | Subió, listó y borró sin errores |
| Mismo ciclo por `offsitecrypt:` (más `cat` y un `lsf -R` sobre el remoto sin cifrar) | `cat` devolvió el texto original; R2 solo muestra nombres ilegibles; el aviso `--checksum ... no hashes in common` es normal en un remoto cifrado |

**Ejecutado el 2026-10-19 (VPS, como `root`):**

| Paso | Resultado |
|---|---|
| Instalar `backup.sh` y las unidades de systemd, `daemon-reload` (sin tocar `backup.env`) | Hecho |
| `systemctl start menta-backup.service` (primer backup real) | `Backup completado (20261019T133346Z)` en unos 30 s. `rclone check` posterior: `0 differences found`, `2 matching files` |
| `systemctl enable --now menta-backup.timer` | Activo. Próxima ejecución 06:30 UTC más hasta 10 min de `RandomizedDelaySec` |
| Archivos locales | Dump de 5,5 KB y tar de comprobantes de 91 bytes (vacío: aún no hay comprobantes), ambos con modo 600 y `gzip -t` OK |
| **Simulacro de restauración.** Con `lsf` y `copy` de `offsitecrypt:daily` se bajó y descifró el backup a `/root/restore` | Los dos archivos descargados son idénticos byte a byte (`cmp`) a los locales |
| Restauración del dump en una base aparte `menta_drill` dentro del MySQL de producción (el dump no trae `USE` ni `CREATE DATABASE`, así que no toca `menta`) | `menta` y `menta_drill`: 33 tablas cada una y 27 migraciones de Flyway (`installed_rank` máximo 27). El tar de comprobantes abre bien |
| Limpieza: `DROP DATABASE menta_drill` y borrado de `/root/restore` | `SHOW DATABASES` ya no lista `menta_drill` |

Alcance del simulacro: se usó el `backup.env` del servidor (token de escritura). No se probó el token de solo lectura ni la restauración desde otra máquina con las claves del gestor de contraseñas, ni se levantó la API contra la base restaurada (eso sí se probó en local, ver arriba).

**Cómo obtener el ID y el secreto.** Si el token se creó desde la pantalla genérica de *Tokens de API de cuenta* (el valor empieza con `cfat_`), `rclone` necesita dos datos que se derivan del valor: el **Access Key ID** es el `id` del token (32 caracteres, lo devuelve `tokens/verify`) y el **Secret Access Key** es el **SHA-256 del valor del token** (64 caracteres), según la documentación de Cloudflare. El valor del token no va en ninguna variable de `rclone`.

```bash
read -rs -p "Valor del token: " T; echo
curl -s "https://api.cloudflare.com/client/v4/accounts/<ACCOUNT_ID>/tokens/verify" \
  -H "Authorization: Bearer $T" | jq -r .result.id      # Access Key ID
printf '%s' "$T" | sha256sum | cut -d' ' -f1             # Secret Access Key (en macOS: shasum -a 256)
unset T
```

Para comprobar el archivo sin mostrar secretos:

```bash
sudo -u deploy awk -F= '/^RCLONE_CONFIG_OFFSITE_(ACCESS_KEY_ID|SECRET_ACCESS_KEY)=/{print $1, length($2)}' /opt/menta/backup.env
```

Deben salir 32 y 64.

**Errores encontrados al probar R2 (y su causa):**

- `toomanyrequests: You have reached your unauthenticated pull rate limit`: límite de descargas anónimas de Docker Hub; ver la sección 2.7, "Docker Hub".
- `InvalidArgument: Credential access key has length 53, should be 32`: en `ACCESS_KEY_ID` se había puesto el **valor** del token (53 caracteres) en lugar de su **ID** (32).
- `AccessDenied` al subir un archivo, con el listado funcionando: estaban cargados el ID y el hash del token de **solo lectura**. Lectura sí, escritura no. Se corrigió cargando el ID y el SHA-256 del token de escritura. Un `403` en una operación y no en otra apunta a permisos del token; si fallara todo, sería el filtro de IP o el alcance.
- Filtro de IP del token de escritura: el token de escritura tiene un filtro que solo admite la IP del VPS (confirmado el 2026-10-17), así que robar el token sin salir desde el servidor no sirve. Si el VPS cambiara de IP, hay que actualizar el filtro en Cloudflare o los backups empezarán a fallar con `403`. La IP no se registra en el repositorio.
- Cuidado con pegar tokens en chats, tickets o capturas: el valor `cfat_…` de un token se pegó por error en una conversación y hubo que rotarlo. Si un valor se expone, se invalida en el panel de Cloudflare y se vuelve a calcular el secreto.

**Restaurar desde el almacenamiento externo.** Hace falta Docker, el `backup.env` (o sus variables `RCLONE_CONFIG_*`) y las claves de cifrado en texto plano. En una máquina nueva se puede recrear el `backup.env` con las claves del gestor de contraseñas.

```bash
RCLONE=rclone/rclone:1.75.2@sha256:2687085f718d3c628f7fdfb77c52a1d344332aed543110bb88088f2c70d43eb5
# 1. Ver qué hay (los nombres salen descifrados)
docker run --rm --env-file /opt/menta/backup.env "$RCLONE" lsf offsitecrypt:daily
# 2. Bajar y descifrar un día concreto
mkdir -p ~/restore
docker run --rm --env-file /opt/menta/backup.env -v ~/restore:/restore "$RCLONE" copy offsitecrypt:daily /restore \
  --include "menta-<fecha>.sql.gz" --include "proofs-<fecha>.tar.gz"
# 3. Base de datos: igual que en la sección 2.10 (detener API y BFF, DROP/CREATE DATABASE y restaurar el .sql.gz)
# 4. Comprobantes, con la API en marcha (los archivos quedan con dueño menta)
docker exec -i menta-api tar -xzf - -C /var/menta-dance/payment-proofs < ~/restore/proofs-<fecha>.tar.gz
```

**Monitoreo externo (uptime configurado el 2026-10-19; heartbeat del backup pendiente).** Un chequeo desde afuera detecta lo que ningún script del servidor puede: que el servidor entero no responda. Se usa UptimeRobot (plan gratuito, chequeos cada 5 minutos, alerta por mail; comprobar las condiciones vigentes del plan) con estos monitores, de tipo *keyword*:

| URL | Palabra clave | Qué cubre |
|---|---|---|
| `https://mentadance.com/health` | `ok` | Nginx y el certificado de `mentadance.com` |
| `https://mentadance.com/actuator/health` | `"status":"UP"` | BFF |
| `https://mentadance.com/api/actuator/health` | `"status":"UP"` | API, por el camino que usa la web |
| `https://api.mentadance.com/actuator/health` | `"status":"UP"` | API, por el host que usa la app Android, y su certificado |

**Condición de alerta.** En cada monitor de keyword hay que elegir alertar cuando la palabra clave **no existe**. Con la opción contraria (alertar cuando existe) el monitor marca caída justo cuando el servicio está sano: pasó con el monitor de `api.mentadance.com` y se corrigió en el panel (*Edit*). Además de los cuatro de keyword hay dos monitores HTTP (`https://mentadance.com` y `https://mentadance.com/login`) que detectan caídas de la web por código de respuesta; en total son 6 de los 50 monitores del plan gratuito.

**Validación (2026-10-19).** Se apagó la API en el VPS con `docker stop menta-api`: llegaron los mails de caída y, al ejecutar `docker start menta-api`, los monitores volvieron a `Up` y llegó el aviso de recuperación. `mentadance.com/api/actuator/health` quedó mostrando `502` unos minutos después de la recuperación; un `curl` ya devolvía `200`, porque cada monitor repite su chequeo en su propio momento dentro del intervalo de 5 minutos.

Para el backup, un monitor tipo *heartbeat* (por ejemplo healthchecks.io, gratuito) con período de 1 día y unas 2 horas de gracia: su URL de ping va en `BACKUP_PING_URL`.

**Heartbeat configurado el 2026-10-19.** Check `menta-backup` en healthchecks.io (*Period* 1 día, *Grace Time* 2 horas, alerta por mail), con una descripción que dice dónde mirar cuando avise (`journalctl -u menta-backup.service`). La URL de ping es un secreto (quien la tenga puede mandar avisos falsos): se cargó en el VPS sin mostrarla y sin pisar el archivo.

```bash
read -rs -p "Ping URL: " U; echo
printf 'BACKUP_PING_URL=%s\n' "$U" >> /opt/menta/backup.env; unset U
awk -F= '/^BACKUP_PING_URL=/{print $1, length($2)}' /opt/menta/backup.env   # largo 56, sin mostrar el valor
stat -c '%a %U:%G' /opt/menta/backup.env                                     # sigue en 600 deploy:deploy
```

Un backup a mano (`systemctl start menta-backup.service`) terminó con `Backup completado` y el check pasó a verde con el último aviso de hace un minuto. **No se probó** el camino de fallo (`BACKUP_PING_URL/fail`) ni la alerta por falta de aviso a tiempo. Para probar la alerta de fallo se puede ejecutar `curl -fsS "$URL/fail"` desde una terminal que ya tenga la URL en una variable (sin escribirla en el historial).

### 2.12 Landing temporal de la membresía Full Pass (#685, #950)

Para usar `https://mentadance.com/membresia` en la propaganda de la membresía durante un evento, el BFF sirve en `/membresia` una landing de la **Membresía Full Pass Menta 2027**. Es **temporal** pero está **siempre disponible**: no hay interruptor. `/` es siempre la home del catálogo, y el pie de página del sitio tiene un link «Membresía» que lleva a la landing, con y sin sesión. El resto del sitio (login, registro, clases, planes) no cambia.

**Qué muestra.** Qué incluye la membresía, la tabla de precios y las condiciones, tal como figuran en el documento de la membresía (el PDF es la fuente de verdad). La tabla tiene 13 tramos (cuota, cantidad de cuotas y total) y se recalcula en cada request con la fecha de Argentina: el tramo vigente tiene botón de pago y cuenta regresiva, los futuros se ven bloqueados y los vencidos tachados con "Finalizado". El día límite ("Alta hasta") es inclusivo: el precio rige hasta las 23:59 de ese día y a las 00:00 pasa al siguiente. Los dos primeros tramos (asistencia perfecta 2026 y sábado 7 de noviembre) vencen el mismo día y están vigentes a la vez. Pasado el último plazo la página dice que la inscripción finalizó.

**Variables de entorno** (el BFF las lee de su entorno; valores por defecto en `bff/src/main/resources/application.yml`, `menta.landing.membership`):

| Variable | Qué hace |
|---|---|
| `MENTA_LANDING_MEMBERSHIP_PAY_URL_01` a `_13` | Opcional: pisa o agrega el link de suscripción de Mercado Pago de un tramo, en el orden de la tabla (01 = asistencia perfecta 2026, 13 = 11 de octubre de 2027). Si no se define, rige el valor por defecto de `application.yml` |

Los links de suscripción son públicos (se ven en el HTML de la página), así que los conocidos están en `application.yml` como valor por defecto de `pay-url` de cada tramo (`${MENTA_LANDING_MEMBERSHIP_PAY_URL_01:https://mpago.la/...}`): hoy los tramos 01 a 05 (hasta el 11 de enero de 2027). Para los demás hay dos caminos: pegar el link en `application.yml` y hacer un nuevo release, o definir la variable de entorno del tramo sin tocar el código. La variable, si existe, pisa al valor por defecto. Cada link debe ser `https`. El BFF aplica estas reglas al arrancar (el mensaje del error nombra el tramo y la variable):

- Un link presente que no sea `https` válido **impide arrancar**, sea de un tramo vigente o futuro.
- Un tramo **vigente hoy** sin link **impide arrancar**: la página no tendría cómo suscribirse.
- Un tramo **futuro** sin link **no impide arrancar**: se registra un `WARN` que lo nombra y, cuando le llega el turno, su fila muestra "Link de pago próximamente" en lugar del botón. Los links de los tramos siguientes se pueden cargar a medida que se acercan sus fechas, pero hay que **reiniciar el BFF** después de cargarlos.
- Un tramo vencido no necesita link.

Los precios, cuotas y fechas se cambian en `application.yml`; solo los links van por entorno.

**Despliegue en el VPS.** No hay nada que activar: con el tag desplegado la landing ya está en `/membresia`. Conviene cargar en `/opt/menta/.env` (nunca en el repositorio ni en el historial del shell) `MENTA_CONTACT_NAME` y `MENTA_CONTACT_PHONE` (el `docker-compose.prod.yml` los pasa al BFF) y reiniciar el BFF (sección 2.10). Se verifica con `curl -s https://mentadance.com/membresia | grep -c data-price-row`, que debe dar 13, y con `curl -s https://mentadance.com/ | grep -c data-price-row`, que debe dar 0 (la home es el catálogo). Un `MENTA_LANDING_MEMBERSHIP_ENABLED` que haya quedado en `/opt/menta/.env` se ignora: el compose ya no lo pasa al BFF y la aplicación no lo lee, así que no hace falta tocar el VPS. Las `MENTA_LANDING_MEMBERSHIP_PAY_URL_NN` **no** están declaradas en el compose a propósito: un valor vacío en el entorno pisaría el link que trae `application.yml`. Los links de los tramos 06 a 13 se agregan en `application.yml` (y un nuevo release) o, si se prefiere el entorno, declarando esa variable en el compose.

**Link difundido.** Quien haya guardado o compartido `https://mentadance.com/` con la landing deja de verla en la home: la URL de la membresía es ahora `https://mentadance.com/membresia`. Si ya se difundió para el evento, conviene avisar la nueva URL antes de desplegar.

**Cómo retirarla.** Sin interruptor, bajarla de urgencia implica revertir el cambio y desplegar. Cuando termine la campaña se retira borrando la ruta (`MembershipLandingController`), el link «Membresía» del pie de página (`fragments/site.html`) y la configuración de la landing (`MembershipLandingConfig`, `MembershipLandingProperties`, el bloque `menta.landing.membership` de `application.yml` y la plantilla `membership-landing.html`). No hay migraciones ni cambios en la API.

### 2.13 Marcar o desmarcar un usuario de prueba (#698)

`auth_users.demo` (migración V28) marca las cuentas de prueba: a un usuario con `demo = TRUE` no se le envía ningún correo saliente (avisos de pago de billing, activación de cuenta y recuperación de contraseña). Por defecto es `FALSE` y la migración no marca ninguna fila existente (no infiere nada del email). El perfil demo marca los usuarios que crea; una base demo local sembrada antes de V28 hay que recrearla o marcar a mano con el `UPDATE` de abajo. Un usuario de prueba creado a mano en producción **no** se marca solo: hay que hacerlo con SQL.

El correo que va al buzón de operaciones por una compra en excepción **no** depende de esta marca y se sigue enviando. Hoy la marca **solo silencia correos**; la exclusión de los reportes llegará cuando exista el primer reporte a nivel de usuario.

**Estado en el VPS (2026-11-09):** `DESCRIBE auth_users` no mostró la columna `demo`, así que la versión desplegada es anterior a V28. Es una inferencia a partir de la tabla; no se verificó el tag que corre. Esta sección se puede aplicar solo después de desplegar una versión que incluya esa migración.

```bash
# 1. Verificar la fila ANTES de tocar nada (que sea una sola y la cuenta correcta)
docker exec menta-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --user=root menta -e "SELECT email, role, status, demo FROM auth_users WHERE email = '"'"'prueba@ejemplo.com'"'"'"'

# 2. Marcar (o desmarcar con FALSE); la consulta debe informar 1 fila afectada
docker exec menta-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --user=root menta -e "UPDATE auth_users SET demo = TRUE WHERE email = '"'"'prueba@ejemplo.com'"'"'"'
```

Equivalente en SQL: `UPDATE auth_users SET demo = TRUE WHERE email = '...'`. Cuidado: una cuenta marcada tampoco recibe el correo de recuperación de contraseña, así que antes de marcarla hay que tener a mano su contraseña. Para volver atrás, `SET demo = FALSE`. El cambio rige en el siguiente envío, sin reiniciar la API.

### 2.14 Primer administrador de la aplicación (#709)

El perfil `prod` no siembra usuarios (`DemoProfileGuard` impide el perfil `demo`), ninguna migración inserta un admin, no hay una propiedad de arranque que lo cree y el registro público (`POST /api/v1/auth/register`) siempre crea alumnos (`STUDENT`). Mientras no exista el alta de staff desde la web (#378), el primer admin se crea a mano en la base.

**Ejecutado el 2026-11-09 (VPS): opción `INSERT` manual.** Como `deploy`, con el acceso a MySQL de la sección 2.13.

1. **Confirmar el esquema real:** `docker exec menta-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --user=root menta -e "DESCRIBE auth_users"'`. Obligatorias sin valor por defecto: `id` (`BINARY(16)`), `email` (único), `password_hash`, `role`, `status`, `created_at`, `updated_at`. `token_version` tiene valor por defecto 1. Admiten `NULL`: `first_name`, `last_name`, `phone`, `birth_date`.
2. **Generar el hash bcrypt** (costo 10) sin instalar nada en el servidor. `htpasswd` corre dentro de un contenedor descartable (`httpd:2.4-alpine`, `--rm`) y la contraseña entra por `stdin`, así que no queda en el historial ni en la lista de procesos. Se pega **todo el bloque junto, con la llamada a la función en la última línea**:

   ```bash
   unset E P HASH
   mk_hash() {
     read -rp 'Email del admin: ' E
     read -rsp 'Contraseña (una fuerte): ' P; echo
     [ -n "$P" ] && [[ "$E" == *@*.* && "$E" != *" "* ]] || { echo "email o contraseña inválidos"; unset E P; return 1; }
     HASH="$(printf '%s' "$P" | docker run --rm -i httpd:2.4-alpine htpasswd -niBC 10 x | cut -d: -f2)"; unset P
     case "$HASH" in '$2y$10$'*) echo "hash ok";; *) echo "hash MAL"; unset HASH;; esac
   }
   mk_hash
   ```

   **No pegar varios `read` seguidos sin la función:** el primer `read` se come las líneas pegadas como si fueran lo que se tipea, y la contraseña queda vacía. Pasó en el primer intento de ese día; `hash ok` solo comprueba el formato, no la contraseña. La guarda `[ -n "$P" ]` evita ese caso.
3. **Insertar el usuario** (con `$E` y `$HASH` de la sesión; `demo` no existe en esta versión de la tabla, ver la nota de 2.13):

   ```bash
   docker exec -i menta-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --user=root menta' <<SQL
   INSERT INTO auth_users (id, email, password_hash, role, status, created_at, updated_at)
   VALUES (UNHEX(REPLACE(UUID(),'-','')), '$E', '$HASH', 'ADMIN', 'ACTIVE', NOW(), NOW());
   SQL
   unset E HASH
   ```

   El estado tiene que ser `ACTIVE`: con otro, el inicio de sesión falla (`PENDING_ACTIVATION` da 403, `LOCKED` 423, `INACTIVE` y `SUSPENDED` 401). El email se interpola en el SQL, así que solo se usa uno tipeado por el operador.
4. **Comprobar:** iniciar sesión en `https://mentadance.com/` con ese email y la contraseña elegida.

**Qué se comprobó y qué no.**

- Se comprobó que el inicio de sesión web funciona con el usuario insertado (el hash `$2y$` lo acepta la API) y aterriza en `/dashboard`.
- El rol `ADMIN` se escribió en el `INSERT`, pero **no se comprobó desde la aplicación**: el BFF todavía no tiene pantallas de gestión y `/dashboard` es la misma vista que ve un alumno. Se podrá comprobar con las rutas `/gestion/**` de #354.
- No se probó la opción alternativa: registrar el usuario por la API (queda `STUDENT` y `PENDING_ACTIVATION`), activarlo por correo y subir el rol con `UPDATE auth_users SET role = 'ADMIN' WHERE email = '…'`. Depende del correo de activación en producción, que sigue sin probarse con un envío real (sección 2.9, #633).
- Cuando se despliegue una versión con la migración V28, la columna `demo` se agrega con valor `FALSE` para las filas existentes, así que este usuario no queda marcado como de prueba. Se puede confirmar con el `SELECT` de la sección 2.13.

Un mecanismo de arranque que cree el primer admin desde variables de entorno quedó fuera de alcance de #709.

### 2.15 Demo pública sobre producción (#380)

La demo pública **no usa el perfil `demo`**: corre sobre este mismo despliegue, con el perfil `prod` y datos de demo cargados a mano (decisión en la enmienda #380 de [ADR-0045](adr/0045-despliegue-vps-donweb.md)). Sirve para mostrar la aplicación en `https://mentadance.com` (TFM, evaluación, presentaciones) sin un segundo servidor. **Estado (2026-11-14): sin ejecutar.** Esta sección es el procedimiento; nada de lo que sigue se hizo todavía en el VPS.

**Requisitos previos.**

1. **Una versión que traiga lo necesario.** El último tag publicado es `v0.3.0` y no incluye la migración V28 (`auth_users.demo`), las pantallas `/gestion/**` (#368, #373, #378) ni `GET /api/v1/users/me` (#749); están en `develop`. Hace falta desplegar un release que las incluya (`docs/16-CICD-PIPELINE.md`, "Release a producción"). Qué tag corre en el VPS no se verificó (ver la nota de 2.13). Para confirmar la migración, el `DESCRIBE auth_users` de 2.14 (paso 1) tiene que mostrar la columna `demo`.
2. **Claves de Bunny.net.** `APP_CDN_BUNNYNET_SECURITYKEY` cargada en `/opt/menta/.env` **antes** de desplegar esa versión (2.9, "Antes del próximo despliegue (#751)"): sin ella la API no arranca. Desde #840 también hace falta `APP_CDN_BUNNYNET_APIKEY` (la *API key* de la página *API* de la biblioteca, otra clave distinta de la de firma; ver `production.env.example`) en el mismo archivo y con el mismo requisito: sin ella la API no arranca.
3. **Mercado Pago de pruebas.** El token y la cuenta del vendedor de prueba ya están cargados (2.9, 2026-10-20). Para que una compra con Mercado Pago se confirme falta el webhook de "Modo productivo" (#647); mientras tanto, la compra se prueba por transferencia.
4. **Un administrador real**, que ya existe (2.14), y un punto de retorno: anotar el nombre del backup que `deploy.sh` deja en `/opt/menta/backups/` al desplegar la versión del paso 1 (2.10), antes de cargar nada.

**Cuentas de demo.** Una por rol: `ADMIN`, `INSTRUCTOR`, `STUDENT` y `RECEPTIONIST`, con emails elegidos por quien opera. **Regla de contraseñas:** cada cuenta lleva una contraseña fuerte y única, generada por quien opera y guardada solo en su gestor de contraseñas; nunca se escribe en el repositorio, en un issue, en `/opt/menta/.env` ni en el historial del shell, y nunca se usan los valores por defecto de `application-demo.yml`. Por cada cuenta:

1. Generar el hash con `mk_hash` (2.14, paso 2).
2. Insertarla con el `INSERT` de 2.14 (paso 3), cambiando `'ADMIN'` por el rol de la cuenta. El estado tiene que ser `ACTIVE`.
3. **Solo el profesor:** cargarle nombre y apellido. El alta de cursos presenciales lee el nombre de `GET /api/v1/users/me` y, si los dos están vacíos, muestra un aviso y no crea el curso (#749). El `INSERT` de 2.14 no los carga: se completan con un `UPDATE` con el mismo patrón de 2.13 (`SET first_name = '…', last_name = '…' WHERE email = '…'`, una fila afectada).
4. Marcarla como de prueba con 2.13 (`SELECT` previo y `SET demo = TRUE`, una fila afectada). Desde ahí no recibe ningún correo, tampoco el de recuperación de contraseña.
5. Comprobar el inicio de sesión en `https://mentadance.com/`: el personal aterriza en `/gestion` y el alumno en `/dashboard`.

No se usa `/gestion/usuarios/nuevo` (#378): crea solo cuentas de personal (no alumnos) y la persona elige la contraseña desde un correo de activación, y el correo en producción sigue sin probarse con un envío real (sección 2.9, #633).

**Contenido de demo.**

- **Cursos y sesiones presenciales:** con la cuenta del profesor, en `/gestion/cursos-presenciales` ("nuevo" para el curso; en el curso, alta de una sesión o por lote).
- **Precio del curso presencial:** no tiene pantalla. Se publica con `PUT /api/v1/billing/physical/courses/{courseId}/pricing` (`monthlyPrice`, `individualSurchargePercent` y motivo; ver `docs/06-BILLING-API.md`, "Pricing presencial"), con el token del profesor dueño o de un admin. Sin precio, la cotización responde `404 PHYSICAL_COURSE_PRICING_NOT_FOUND` y no se puede comprar. No hay request de Bruno para este endpoint.
- **Cursos virtuales, módulos y lecciones:** tampoco tienen pantalla (la sección "Contenido" de `/gestion` está desactivada). Se crean con los requests de `bruno/API - Direct/virtual/admin/` (`Create Course`, `Create Module`, `Create Lesson`, `Publish Course`), con el token que deja `bruno/API - Direct/auth/Login.bru` y `baseUrl` apuntando a `https://api.mentadance.com`. La lección restringida va con `free: false` y el `videoId` de un video real de la biblioteca de Bunny.net.
- **Suscripción de demo:** `Assign Trial Subscription` (`POST /api/v1/admin/billing/subscriptions/trial`, solo admin) da al alumno una suscripción `TRIAL` sin pago, pero necesita un plan `ACTIVE`. Ninguna migración inserta planes (en `demo` los crea `DemoBillingFixture`), así que en `prod` hay que crearlo: con el request `Create Plan` de `bruno/API - Direct/billing/admin/` (`POST /api/v1/admin/billing/plans`, solo admin, #762; contrato en `docs/06-BILLING-API.md`), con el token de un admin y `baseUrl` apuntando a `https://api.mentadance.com`. Antes, mirar con `List Plans` de Bruno si la base ya tiene alguno. Hay que mandar `status` `ACTIVE`, un precio mayor que cero y al menos un medio de pago; en `courseIds` van los ids de los cursos que el plan cubre (se toman por valor: billing no comprueba que existan). Este endpoint requiere una versión desplegada que lo incluya (posterior a `v0.3.0`). Que una suscripción de ese plan abra la lección restringida del curso virtual de demo **no se verificó**: es parte del paso 4 del recorrido.

**Recorrido de validación** (de #380). **A completar y fechar por quien opera**; nada de esto se ejecutó.

1. `curl -fsS https://mentadance.com/health` responde `ok` (lo contesta Nginx, no el BFF); `curl -fsS -o /dev/null -w '%{http_code}\n' https://mentadance.com/` da 200 (el BFF) y `curl -fsS https://api.mentadance.com/actuator/health` responde `"status":"UP"`.
2. Inicio de sesión con las cuatro cuentas.
3. Catálogo: la home y `/classes` muestran los cursos cargados.
4. Lección restringida: antes de asignarle la suscripción de demo, el alumno no puede abrirla; después, sí.
5. Compra presencial: el alumno cotiza y paga en `/classes/{courseId}`. Con Mercado Pago (comprador de prueba) depende de #647. Por transferencia (`/compras/transferencia`), el alumno sube un comprobante y un admin aprueba el pago con `POST /api/v1/admin/billing/payments/{paymentId}/approve` (sin pantalla: "Facturación" está desactivada; `List Pending Verification Payments` de Bruno da el `paymentId`). El simulador de Mercado Pago no existe en el VPS.
6. Check-in: la recepcionista, en `/gestion/recepcion`, abre la sesión y registra la asistencia manual del alumno, que necesita un cupo confirmado en esa sesión.

| Paso | Fecha | Resultado | Notas |
|---|---|---|---|
| 1. Salud | | | |
| 2. Inicio de sesión | | | |
| 3. Catálogo | | | |
| 4. Lección restringida | | | |
| 5. Compra presencial | | | |
| 6. Check-in | | | |

**Limitaciones conocidas.**

- **Videos de las lecciones:** dependen de la clave real y de la configuración de la biblioteca de Bunny.net (2.9). La vista previa del personal (`/gestion/videos/{id}/ver`) se comprobó en producción el 2026-11-29, tras corregir el hostname del pull zone (2.9, «Incidente del 2026-11-29»). La reproducción de una lección por un alumno con suscripción sigue sin probarse en producción. #493 (los videos de las lecciones no se reproducen) probablemente tenía la misma causa (hipótesis, sin verificar); se cierra cuando se pruebe esa lección.
- **Webhook de Mercado Pago:** con la clave de "Modo de prueba" en el `.env`, la API rechaza los webhooks del vendedor de prueba por firma inválida (2.9, #515); el cambio a "Modo productivo" es #647.
- **Transferencia:** la pantalla muestra los datos bancarios reales cargados en 2.9. Una compra de demo no mueve dinero, pero la aprueba un admin a mano.
- **Planes:** se crean por API (`Create Plan` de Bruno, #762) y no tienen pantalla; no hay alta masiva ni edición ni baja, y la creación no queda auditada (solo una línea de log con el id del plan y del admin). Ver "Contenido de demo".
- **Misma base:** los datos de demo conviven con los reales y entran en los backups de 2.11.

**Cómo volver atrás.**

- **Cuentas:** la aplicación no borra cuentas (la auditoría de V29 apunta a ellas con una clave foránea). Para cortar el acceso, `UPDATE auth_users SET status = 'INACTIVE' WHERE email = '…'` con el patrón de 2.13 (el inicio de sesión pasa a dar 401, ver 2.14); `SET demo = FALSE` solo vuelve a habilitar los correos. No borrar filas a mano: pagos, suscripciones y asistencias dependen de ellas.
- **Cursos presenciales:** pasarlos a "Inactivo" al editarlos en `/gestion/cursos-presenciales`.
- **Cursos virtuales y suscripción:** `Unpublish Course` (o `Delete Course`) y `Cancel Subscription (Admin)` de Bruno.
- **Volver al estado anterior completo:** restaurar el backup anotado en los requisitos ("Restaurar un backup", 2.10). Se pierde todo lo que se escribió en la base después de ese backup, también lo real. Para volver a la versión anterior de la aplicación, el rollback de 2.10.

### 2.16 Telemetría de producción en Grafana Cloud (#591)

Con 4 GB de RAM no caben `otel-collector`, Loki ni Grafana en el VPS (el compose de producción no los define, y `docker-compose-validation` del CI falla si aparecen). Las trazas y los logs de la API y el BFF van por OTLP directo a Grafana Cloud (plan gratuito, stack `urrestarazualejandro`, región `sa-east-1`). Decisión de arquitectura en ADR-0013, nota «Producción».

**Cómo está armado.**

- **Agente en la imagen.** `Dockerfile.api` y `Dockerfile.bff` descargan el agente OpenTelemetry Java `v2.34.0` (release estable de `open-telemetry/opentelemetry-java-instrumentation`) en una etapa aparte, verifican su SHA-256 (`da44154c…555d`; el build falla si no coincide) y lo copian a `/app/otel/opentelemetry-javaagent.jar`, de solo lectura y con dueño `root`. No cambia ninguna dependencia de Gradle ni código de la aplicación. Para subir de versión: cambiar `OTEL_AGENT_VERSION` y `OTEL_AGENT_SHA256` en **los dos** Dockerfiles (el checksum sale del `digest` del asset `opentelemetry-javaagent.jar` en la página del release o de `gh api repos/open-telemetry/opentelemetry-java-instrumentation/releases/latest`).
- **Solo se activa en producción.** El agente corre únicamente si `JAVA_TOOL_OPTIONS=-javaagent:/app/otel/opentelemetry-javaagent.jar`, y esa variable la pone `docker-compose.prod.yml`. El compose local, `bootRun` y `docker run` de la imagen no cambian.
- **Configuración.** Solo variables `OTEL_*` estándar, en el compose: `OTEL_SERVICE_NAME` (`menta-dance-api` y `menta-dance-bff`), `OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf`, `OTEL_TRACES_EXPORTER=otlp`, `OTEL_LOGS_EXPORTER=otlp`, `OTEL_METRICS_EXPORTER=none` y `deployment.environment=production`. Las dos que dependen del stack, `OTEL_EXPORTER_OTLP_ENDPOINT` y `OTEL_EXPORTER_OTLP_HEADERS`, salen de `/opt/menta/.env` y son obligatorias: sin ellas `docker compose` se niega a arrancar (también `deploy.sh`, en el `compose pull`, antes de tocar los contenedores).

**Límites del plan gratuito** (de https://grafana.com/pricing/, leída el 2026-12-27; el plan puede cambiar, revisar la página antes de confiar en estos números): logs 50 GB al mes con retención de **14 días**; trazas 50 GB al mes con retención de **14 días**; métricas 10 000 series activas con 14 días (no se envían: `OTEL_METRICS_EXPORTER=none`); 3 usuarios activos de visualización por mes. La retención de 14 días es menor que los 90 días de ADR-0013: queda anotada como excepción en el ADR.

**Crear el token y cargarlo en el VPS.**

1. En Grafana Cloud, crear una *access policy* nueva (Cloud Portal → Access Policies, o Administration → Cloud access policies del stack) con **solo** los scopes `logs:write` y `traces:write` (no `metrics:write`, no lectura) y generar un token con vencimiento. El nombre de los scopes figura en https://grafana.com/docs/grafana-cloud/security-and-account-management/authentication-and-permissions/access-policies/.
2. El valor del header es `Authorization=Basic <base64 de "<instanceID>:<token>">`; el `instanceID` y el endpoint exacto salen del mosaico «OpenTelemetry» del stack (para `sa-east-1`: `https://otlp-gateway-prod-sa-east-1.grafana.net/otlp`). Armar el base64 en una terminal local sin dejar el token en el historial (por ejemplo con `read -rs` y `printf`), nunca en un chat, ticket, commit ni captura de pantalla. El resultado tiene que ser **una sola línea** (el `base64` de GNU parte la salida cada 76 caracteres: usar `base64 -w0` o `| tr -d '\n'`) y **conservar el `=` de relleno final**: el largo de un base64 válido es múltiplo de 4. En la puesta en producción de la 0.5.0 el valor del VPS había perdido ese `=` (no se determinó en qué paso) y Grafana respondió `401` aunque el token era válido; ver «Validar la credencial».
3. En el VPS, con la copia previa que pide «Aplicar un cambio de `.env`» (2.9), agregar a `/opt/menta/.env` (permisos `600`) las dos variables de `production.env.example` (`OTEL_EXPORTER_OTLP_ENDPOINT` y `OTEL_EXPORTER_OTLP_HEADERS`); el header va **entre comillas dobles** porque lleva un espacio. Aplicar con el re-despliegue de esa misma sección, que además descarga las imágenes con el agente.
4. Comprobar sin imprimir el secreto: `docker exec menta-api printenv OTEL_EXPORTER_OTLP_ENDPOINT` y, del header, solo que no esté vacío (`docker exec menta-api sh -c 'test -n "$OTEL_EXPORTER_OTLP_HEADERS" && echo ok'`). Que el agente arrancó se ve en `docker logs menta-api 2>&1 | grep -m1 'otel.javaagent'` (y lo mismo con `menta-bff`): debe aparecer `opentelemetry-javaagent - version: 2.34.0`. La línea `Picked up JAVA_TOOL_OPTIONS: -javaagent:…` **no alcanza**: solo prueba que la JVM leyó la opción, no que el agente se inició ni que el exportador autenticó.
5. Si el token se filtra: revocarlo en Grafana Cloud, crear otro y repetir el paso 3.

**Validar la credencial** (antes de aprobar el deploy, o ante cualquier duda). Estos comandos se corren en el VPS, leen el `.env` y **no imprimen el token**:

```bash
H=$(grep '^OTEL_EXPORTER_OTLP_HEADERS=' /opt/menta/.env | cut -d= -f2- | tr -d '"\r'); B=${H#Authorization=Basic }
echo "largo: ${#B}, resto mod 4: $((${#B}%4))"          # el resto tiene que ser 0
printf %s "$B" | base64 -d >/dev/null 2>&1 && echo "base64 ok" || echo "base64 INVALIDO"
echo "instanceID: $(printf %s "$B" | base64 -d 2>/dev/null | cut -d: -f1)"        # el del mosaico «OpenTelemetry»
echo "el token empieza con: $(printf %s "$B" | base64 -d 2>/dev/null | cut -d: -f2 | cut -c1-4)"   # glc_
curl -s -o /dev/null -w 'HTTP %{http_code}\n' -X POST -H "Authorization: ${H#Authorization=}" -H 'Content-Type: application/x-protobuf' https://otlp-gateway-prod-sa-east-1.grafana.net/otlp/v1/traces
```

Se corre en el VPS (Linux, `base64` de GNU, que rechaza un relleno faltante). El `base64 -d` de macOS **tolera** ese faltante y diría `base64 ok`: la señal que vale en cualquier sistema es `resto mod 4` igual a 0. `HTTP 200` quiere decir que Grafana aceptó la credencial; `401`, que la rechazó. El `curl` apunta al endpoint de `sa-east-1`: con otra región, cambiar el host por el del mosaico «OpenTelemetry». El `echo` del `instanceID` y de `glc_` no son secretos (el resto del token no se imprime).

**Si el exportador responde `401`.** Se ve en `docker logs menta-bff 2>&1 | grep -iE 'otlp|export|unauthor|401' | tail` como `Failed to export N spans. Server responded with HTTP status code 401`, repetido cada ~30 s, y no llega ninguna traza ni log. El `grep` imprime solo errores del exportador, no el header. Qué mirar:

| Causa | Cómo se distingue |
|---|---|
| **Falta el `=` de relleno** (el caso de la 0.5.0) | `resto mod 4` distinto de 0 y/o `base64 INVALIDO`; Grafana dice `authentication error: no credentials provided` aunque el `instanceID` y el prefijo `glc_` se vean bien, y `curl -u "<instanceID>:<token>"` (que rearma el header) devuelve `200`. Corregir el valor del `.env`, volver a correr la validación y recrear los contenedores (2.9). |
| `instanceID` de otro stack o servicio | El `instanceID` que imprime la validación no es el del mosaico «OpenTelemetry» del stack. |
| Token sin los permisos o vencido | Según la documentación de Grafana el `401` o el `403` apuntan a los scopes `logs:write` y `traces:write` o al vencimiento del token; **no se observó en este proyecto**. Crear otro token (paso 1) y repetir el paso 3. |

Un cambio en el `.env` llega al contenedor solo al recrearlo: re-desplegar con los mismos digests, como describe «Aplicar un cambio de `.env`» (2.9).

**Muestreo.** `OTEL_TRACES_SAMPLER=parentbased_traceidratio` con `OTEL_TRACES_SAMPLER_ARG` (por defecto `0.1`: el 10 % de las trazas). Para cambiarlo, agregar `OTEL_TRACES_SAMPLER_ARG=<0 a 1>` al `.env` y re-desplegar (el valor se lee al arrancar la JVM). `1` envía todas (útil para la defensa o una prueba); `0` no envía trazas. Con `1` la lista de trazas se llena de `GET /actuator/health` (el chequeo de salud de Docker cada 30 s) y, en la API, de los trabajos programados (`WebhookInboxReconciler.tick`, `OutboxBlacklistReconcilerTrigger.tick`, `HoldExpiryReconciler.tick`): para ver una petición real, filtrar como en «Cómo verificar». Al terminar la prueba hay que **borrar la línea `OTEL_TRACES_SAMPLER_ARG` del `.env`** (sin ella vale `0.1`), re-desplegar (2.9) y **borrar las copias `.env.bak*` hechas para la prueba**: guardan el token en texto plano. El muestreo de «parent based» respeta la decisión del servicio que originó la petición: el BFF decide y la API sigue su decisión, así que una traza sale completa o no sale. Los logs no se muestrean y cuentan contra los 50 GB: si la cuota se acerca, bajar el nivel de log con `LOGGING_LEVEL_COM_MENTA=INFO` y `LOGGING_LEVEL_ORG_HIBERNATE_SQL=INFO` (hoy `application.yml` los deja en `DEBUG` y el agente exporta todo lo que Logback emite).

**Cómo verificar** (una petición en producción aparece como traza y sus logs se encuentran):

1. Para la prueba, dejar `OTEL_TRACES_SAMPLER_ARG=1`; hacer una petición real, por ejemplo `curl -fsS https://mentadance.com/courses -o /dev/null` (esa página consulta a la API; con el muestreo en `1` y el cambio del `.env` aplicado, una traza tarda unos segundos en aparecer).
2. En Grafana → Explore → fuente de trazas del stack (Tempo): buscar `service.name = menta-dance-bff`; la traza debe mostrar el span del BFF y, debajo, el de la API cuando la página la consulta (las dos con el mismo `trace_id`; el agente propaga `traceparent` solo). La fuente se llama `grafanacloud-<stack>-traces`. La fila desplegable de la tabla lista solo los spans que cumplen el filtro (los del BFF), no la traza completa. Para ver las peticiones HTTP reales de la API sin los trabajos programados ni los chequeos de salud, usar TraceQL: `{ resource.service.name = "menta-dance-api" && kind = server && name != "GET /actuator/health" }`; la traza de la API tiene que tener el mismo `trace_id` que la del BFF (comprobado el 2026-12-28 con `GET /courses`).
3. En Explore → fuente de logs (Loki): `{service_name="menta-dance-api"} | trace_id="<id de la traza>"`. Los logs de una petición llevan el `trace_id` y el `span_id` de su traza (el agente los agrega a cada registro) y la vista de la traza enlaza a ellos. Comprobado el 2026-12-28 contra el stack real: la fuente de logs se llama `grafanacloud-<stack>-logs`, la etiqueta es `service_name` y el log del BFF `Calling … API … endpoint` apareció con el `trace_id` de su traza, que es el mismo de la traza de la API. La consulta que genera el enlace de la traza es `{service_name="menta-dance-bff"} | logfmt | json | drop __error__ | trace_id="<id>"`. El campo `__error_details__=Value looks like object…` que Explore muestra en algunas líneas lo agrega el parser JSON de Explore al leer el texto del log; no es un error de la aplicación.
4. **No hay `correlationId` en el código.** ADR-0013 lo menciona, pero ningún filtro lo genera ni lo pone en el MDC (se comprobó con una búsqueda en `api/` y `bff/`; el único `correlationId` es una columna de pagos). Hasta que exista, el hilo que une un log con su petición es el `trace_id`. Si se implementa el `correlationId`, el agente solo lo exporta si se lo pide: `OTEL_INSTRUMENTATION_LOGBACK_APPENDER_EXPERIMENTAL_MDC_ATTRIBUTES_INCLUDED=correlationId`.
5. Al terminar, volver `OTEL_TRACES_SAMPLER_ARG` a su valor normal: borrar esa línea del `.env`, re-desplegar (2.9) y borrar las copias `.env.bak*` (ver «Muestreo»).

**Qué llega a Grafana Cloud y qué se redacta** (ADR-0013, #501). Comprobado el 2026-12-27 con el agente `2.34.0` real contra un servidor y un cliente HTTP de prueba:

| Dato | ¿Sale? | Detalle |
|---|---|---|
| Encabezados HTTP (`Authorization`, `Cookie`, `X-Refresh-Token`) | No | El agente solo captura los que se listan en `OTEL_INSTRUMENTATION_HTTP_{CLIENT,SERVER}_CAPTURE_{REQUEST,RESPONSE}_HEADERS`; no están definidas. En la prueba no apareció ningún encabezado en los spans. |
| Cuerpos de petición y respuesta (contraseñas, tokens de `POST`) | No | El agente no captura cuerpos. |
| Parámetros de la URL (`url.query`, `url.full`) | Sí, con valores | Por defecto el agente solo reemplaza por `REDACTED` los de `AWSAccessKeyId`, `Signature`, `X-Amz-Signature`, `X-Amz-Credential`, `X-Amz-Security-Token`, `sig` y `X-Goog-Signature`. El compose agrega `token` con `OTEL_INSTRUMENTATION_SANITIZATION_URL_EXPERIMENTAL_SENSITIVE_QUERY_PARAMETERS` (la lista reemplaza a la de fábrica, por eso repite las de fábrica). Cubre `GET /api/v1/billing/payments/{id}/proof?token=…` (en el span del servidor de la API y en el de cliente del BFF). |
| **Ruta de la URL con un token** | **Sí, sin redactar** | Ver «Brecha conocida» abajo. |
| Logs | Sí | Cuerpo del mensaje de Logback tal como lo emite la aplicación. La API ya redacta la ruta de activación en su log (`ActivationRequestLoggingFilter`, `/api/v1/auth/activate/[REDACTED]`). No se exportan atributos del MDC ni del contexto de Logback salvo que se pidan. |

**Brecha conocida (sin cerrar): tokens en la ruta.** Los atributos de URL de los spans llevan la ruta completa y el agente **no documenta ninguna opción de variables de entorno para redactar rutas** (la redacción de «sensitive query parameters» alcanza solo a la consulta; `url_template_rules` de los clientes HTTP existe solo en la configuración declarativa y no quita `url.full`). Salen entonces, en claro: `GET /activar/{token}` (BFF, `url.path` del span del servidor), `GET /restablecer-contrasena/{token}` (BFF), `GET /api/v1/auth/activate/{token}` (API, `url.path`; y el span de cliente del BFF hacia la API, `url.full`). El nombre del span sí usa la ruta con plantilla (`GET /activar/{token}`). Mitigaciones que quedan fuera de este cambio, a decidir por el dueño del proyecto: (a) aceptar el riesgo: los tokens de activación duran 24 h y los de restablecimiento 1 h (`application.yml`), se consumen al usarse, los datos se borran a los 14 días y el acceso al stack está restringido (siguiente tabla); (b) una extensión del agente (`OTEL_JAVAAGENT_EXTENSIONS`, un jar con un procesador de spans que reescriba `url.path` y `url.full`), que es código nuevo y exige su propio issue; (c) un colector (Grafana Alloy) en el VPS con un procesador de atributos, que consume memoria que hoy no sobra. Fuentes: `docs/declarative-configuration-example.yaml` y `metadata.yaml` del agente `v2.34.0` en https://github.com/open-telemetry/opentelemetry-java-instrumentation, y https://opentelemetry.io/docs/zero-code/java/agent/instrumentation/http/ (solo documenta la captura de encabezados).

**Control de acceso al stack de Grafana Cloud** (plantilla para que el dueño la complete; #591). Principios: sin acceso anónimo (el stack no tiene `GF_AUTH_ANONYMOUS_ENABLED`; no se activa ningún *public dashboard* ni *snapshot* público), mínimo privilegio y autenticación de dos factores para toda cuenta con rol de administrador.

| Persona | Cuenta | Rol en el stack | Por qué lo necesita | 2FA | Fecha de alta |
|---|---|---|---|---|---|
| _(dueño)_ | _(a completar)_ | Admin | Administra el stack y los tokens | Sí, obligatoria | |
| _(quien opera)_ | _(a completar)_ | Editor | Arma dashboards y consulta | Sí | |
| _(tribunal/demo)_ | _(a completar)_ | Viewer | Solo ve el dashboard de la defensa | Recomendada | |

Revisión: al terminar la defensa y cada trimestre, quitar las cuentas que ya no hacen falta. Los datos de producción (que pueden incluir rutas con tokens aún vigentes, ver «Brecha conocida») no se comparten con nadie fuera de esta lista.

**Reglas de logs de producción que conviene saber.** `com.menta` y `org.hibernate.SQL` están en `DEBUG` en `application.yml`: con el agente todo eso viaja a Grafana (volumen y cuota). Se cambia con las variables `LOGGING_LEVEL_*` de arriba, sin tocar código.

**Memoria y arranque** (medidos el 2026-12-27 con las imágenes reales, MySQL 8.4.11 y Redis de prueba en Docker de un equipo de desarrollo, con `--memory` igual al `mem_limit` del compose, la aplicación inactiva más 20 consultas a `/actuator/health`, **una sola corrida por caso** y el endpoint OTLP inalcanzable; no son los números del VPS ni de una carga real):

| Servicio | Sin agente | Con agente | Diferencia |
|---|---|---|---|
| API (`mem_limit` 1 GB) | 408 MiB, arranque 10,2 s | 520 MiB, arranque 15,2 s | +112 MiB, +5 s |
| BFF (`mem_limit` 768 MB) | 257 MiB, arranque 5,4 s | 363 MiB, arranque 8,5 s | +106 MiB, +3 s |

El agente suma unos 110 MiB por JVM en reposo y 8 hilos más. Con `MaxRAMPercentage=75` el heap puede llegar a 768 MiB en la API (1 GB) y 576 MiB en el BFF, así que bajo carga la API queda con unos 250 MiB para todo lo demás (metaspace, código, hilos, agente): es ajustado. **No se subieron los límites** (la suma de `mem_limit` ya es 3,05 GB de 4 GB y el servidor usa swap). Antes de activarlo en el VPS: medir con `docker stats` durante el primer día y, si `docker inspect --format '{{.State.OOMKilled}}' menta-api` da `true`, bajar el heap con `API_JAVA_OPTS`/`BFF_JAVA_OPTS` (por ejemplo `-XX:MaxRAMPercentage=65.0`) antes que subir el límite. Además de la memoria, el exportador de trazas y de logs consume algo de CPU y red; con el muestreo en 0,1 es poco, pero **no se midió** bajo carga.

**Rollback.** Con el compose nuevo, volver a una imagen anterior a este cambio (sin `/app/otel/`) hace que la JVM no arranque (`Error opening zip file or JAR manifest missing`), porque `JAVA_TOOL_OPTIONS` apunta a un jar que no existe. Para ese rollback, quitar temporalmente las líneas `JAVA_TOOL_OPTIONS` de `api` y `bff` en `/opt/menta/stack/prod/docker-compose.prod.yml` (o restaurar el compose anterior) antes de correr `deploy.sh`. Una vez que el digest anterior ya incluye el agente, el rollback es normal.

**Qué no levanta producción.** `infra/docker/nginx/docker-compose.yml` (con `otel-collector`, Loki y un Grafana de acceso anónimo como `Viewer`, sin `profiles`) es el compose de desarrollo y CI: `release.yml` solo envía al VPS `infra/docker/prod` y `infra/docker/nginx/conf/conf.d` (el `tar` de «Contrato con `deploy.sh`»), `deploy.sh` usa `--file` con el compose de producción y `--remove-orphans`, y ese compose no usa `include` ni `extends`. El CI además falla si `otel-collector`, `loki`, `grafana` o `mailpit` aparecen como servicios del compose de producción.

### Decisiones diferidas

- **SSH con `root` y contraseña** (descartado por ahora, decisión del operador del 2026-10-16): sigue permitido. Endurecerlo (solo clave, sin `root`, puerto 22 cerrado en `sshd`) se descarta porque un error de configuración puede dejar al operador sin acceso al servidor, y el beneficio para esta demo no lo justifica. La defensa es fail2ban y el firewall del panel, que bloquea el 22. Si se retoma: en `/etc/ssh/sshd_config.d/` hay `custom.conf` (`PermitRootLogin yes`) y `80-step.conf` (origen desconocido, parece Smallstep); SSH arranca por socket de systemd (`ssh.socket`), así que cerrar el 22 se hace ahí y no en `sshd_config`. Antes de cambiar nada, confirmar el acceso con clave de `mentaadmin` desde otra terminal y mantener abierta la sesión actual.
- **Postfix** escucha en el puerto 25 sin necesidad conocida; el firewall del panel lo bloquea desde afuera. Revisar el MX del dominio antes de quitarlo.
- **Puerto 22**: sigue escuchando en el servidor, pero el firewall del panel lo bloquea.

### Firewall del panel de DonWeb (revisado 2026-10-16)

El firewall virtual del panel bloquea por defecto todo el tráfico entrante. Reglas vigentes, todas para `0.0.0.0/0` y `::/0`:

| Puerto | Protocolo | Observación |
|---|---|---|
| 80, 443 | TCP | Web, HTTPS y desafío ACME de Let's Encrypt. Necesarios |
| puerto SSH no estándar | TCP | SSH. Abierto a todos (ver abajo) |

Se cerraron el 2026-10-16 dos reglas heredadas del proyecto anterior:

| Puerto | Protocolo | Motivo |
|---|---|---|
| 587 | TCP | Nada escuchaba en ese puerto. El correo saliente de la app no necesita una regla de entrada |
| 443 | UDP | Solo sirve para HTTP/3 y la configuración de Nginx no lo usa |

El puerto 22 y el 3306 no tienen regla, es decir, están bloqueados desde afuera (se verificó el 3306 con `nc`).

**SSH no se limita a la IP del operador.** El despliegue (#593) entra por SSH desde GitHub Actions y los runners hospedados de GitHub usan IPs que cambian y no se pueden fijar. El puerto se protege con clave SSH, el comando forzado del usuario `deploy` y fail2ban. Limitarlo exigiría un runner propio o abrir y cerrar la regla en cada despliegue.

## 3. Pendiente de documentar

Se completa a medida que avancen los sub-issues de #380:

- Compose de producción (#589): `/opt/menta/.env` ya está completo (2026-10-17, sección 2.9), con las credenciales de Mercado Pago **de pruebas** cargadas el 2026-10-20; los datos de transferencia, Bunny.net y SMTP se cargaron el 2026-11-09 (#633); para cobros reales faltan las credenciales de producción. El primer arranque y la renovación por `webroot` están hechos y documentados (2026-10-18, secciones 2.8 y 2.10). El endurecimiento de SSH quedó descartado (ver "Decisiones diferidas").
- Mejoras al repositorio que dejó el primer despliegue, sin issue todavía: subir el `start_period` del healthcheck de MySQL en `docker-compose.prod.yml` (por ejemplo a 120 s) para que el primer despliegue en un servidor nuevo no falle, y revisar el test intermitente `PaymentExpirySweepIntegrationTest`.
- Baneo de fail2ban: el `bantime` volvió a 3600 el 2026-10-19 con `fail2ban-client set sshd bantime 3600` (sección 2.4).
- Correo (EnvialoSimple): agregar en el DNS de `mentadance.com` los registros SPF y DKIM que indica la pestaña "Registro DNS" de la cuenta, y probar un envío real (activación de cuenta). Sin esos registros los mails pueden caer en spam.
- Despliegue y rollback (#593, sección 2.10): `deploy.sh` está instalado y el primer despliegue a mano con `v0.2.0-rc.2` ya se hizo (2026-10-18). La clave de despliegue ya tiene el comando forzado y el Environment `production` de GitHub tiene los cinco secretos que usa `release.yml` (#592; 2026-10-18). El *required reviewer* del Environment se agregó el 2026-10-19 (sección 2.10). El tag estable `v0.2.0` se publicó el 2026-10-19 desde `main` y se desplegó por `release.yml` (job `deploy` de 50 s, URLs en 200). El rollback se probó el 2026-10-20 (`v0.2.0` → `rc.2` → `v0.2.0`, ambos healthy) y ese día se desplegó `v0.2.1` por `release.yml`; el detalle está en la sección 2.10. Anotar acá el resultado de cada paso.
- Backups y monitoreo (#594, sección 2.11): el bucket, los tokens, las claves de cifrado y `backup.env` ya están hechos y probados (2026-10-17). `backup.sh`, el timer, el primer backup real y el simulacro de restauración en el VPS se hicieron el 2026-10-19 (ver la tabla de la sección 2.11). El uptime externo (UptimeRobot) se configuró y se validó con la caída de la API el mismo día. El heartbeat del backup (`BACKUP_PING_URL`, healthchecks.io) también se configuró ese día; sin probar aún su camino de fallo. Anotar acá el resultado de cada paso.
- Seguimiento de todos los pasos pendientes del servidor: #610.
