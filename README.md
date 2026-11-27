# Template hexagonal (Spring Boot 4)

Punto de partida para una API con login, registro, recuperación de contraseña, perfil y gestión de usuarios. Java 17, Spring Boot 4.1, PostgreSQL, JWT, arquitectura hexagonal.

## Requisitos

- Java 17
- Docker (para la base de datos y para los tests, que usan Testcontainers)

## Arranque

```bash
cp .env.example .env
docker compose up -d
set -a; source .env; set +a      # exporta las variables al shell
./mvnw spring-boot:run
```

- Swagger: http://localhost:8080/swagger-ui.html
- Tests: `./mvnw test` (Docker tiene que estar corriendo).
- El esquema lo maneja Flyway (`src/main/resources/db/migration`); Hibernate solo valida.
- `APP_MAIL_MODE` es obligatoria. Con `log` (el `.env.example` la trae así) los emails se imprimen en el log: ahí está el enlace de verificación. Nunca uses `log` en producción: los tokens quedarían en los logs.

## Variables de entorno

| Variable | Por defecto | Para qué |
|---|---|---|
| `PORT` | `8080` | Puerto HTTP |
| `DB_URL` | `jdbc:postgresql://localhost:5432/fooda` | Base de datos |
| `DB_USERNAME` / `DB_PASSWORD` | `fooda` / `fooda` | Credenciales de la base |
| `APP_JWT_SECRET` | (obligatoria) | Clave HS256, al menos 32 bytes. Sin ella la app no arranca |
| `APP_JWT_ACCESS_TTL` | `15m` | Vida del access token |
| `APP_JWT_REFRESH_TTL` | `30d` | Vida del refresh token |
| `APP_ADMIN_EMAIL` / `APP_ADMIN_PASSWORD` / `APP_ADMIN_NAME` | vacías | Primer admin. Se crea solo si la tabla `app_user` está vacía; si faltan email o contraseña, se omite |
| `APP_CORS_ORIGINS` | `http://localhost:3000` | Orígenes permitidos, separados por coma |
| `APP_FRONTEND_URL` | `http://localhost:3000` | Base de los enlaces de los emails |
| `APP_MAIL_MODE` | obligatoria | `log` imprime los emails (solo desarrollo), `smtp` los envía en segundo plano |
| `APP_MAIL_FROM` | `no-reply@example.com` | Remitente |
| `SPRING_MAIL_HOST` / `SPRING_MAIL_PORT` / `SPRING_MAIL_USERNAME` / `SPRING_MAIL_PASSWORD` | — / `587` / — / — | Servidor SMTP (solo con `smtp`) |

## Endpoints

Públicos:

| Método y ruta | Respuesta |
|---|---|
| `POST /api/auth/register` | 201 (siempre, exista o no el email). Crea el usuario (sin verificar) y manda el email de verificación; si el email ya existe no crea nada y le manda un aviso (o reenvía la verificación si la cuenta no está verificada) |
| `POST /api/auth/verify-email` `{token}` | 204 |
| `POST /api/auth/resend-verification` `{email}` | 204 (siempre) |
| `POST /api/auth/login` `{email,password}` | 200 sesión `{accessToken, accessExpiresAt, refreshToken, user}`; 403 si falta verificar el email; 401 si las credenciales no sirven |
| `POST /api/auth/refresh` `{refreshToken}` | 200 sesión nueva. El refresh token usado queda revocado (rotación) |
| `POST /api/auth/forgot-password` `{email}` | 204 (siempre, exista o no la cuenta) |
| `POST /api/auth/reset-password` `{token,newPassword}` | 204. Revoca todos los refresh tokens del usuario |

Con `Authorization: Bearer <accessToken>`:

| Método y ruta | Respuesta |
|---|---|
| `POST /api/auth/logout` `{refreshToken}` | 204. Revoca ese refresh token |
| `GET /api/me` | Tu perfil, con `role` y `permissions` (para que el frontend muestre u oculte acciones) |
| `PATCH /api/me` `{fullName}` | Perfil actualizado |
| `PUT /api/me/password` `{currentPassword,newPassword}` | **200 con una sesión nueva** (no 204). Revoca los demás refresh tokens, así que el cliente tiene que guardar la sesión devuelta |

Con permiso `USERS_READ` (los `GET`) o `USERS_WRITE` (`POST` y `PATCH`); hoy solo los tiene `ADMIN`:

| Método y ruta | Respuesta |
|---|---|
| `GET /api/users?page=0&size=20` | Página de usuarios |
| `GET /api/users/{id}` | Un usuario |
| `POST /api/users` | 201, crea un usuario (con rol) |
| `PATCH /api/users/{id}` `{fullName, role, active}` | Cambia nombre, rol o estado. Un admin no puede desactivarse ni quitarse el rol a sí mismo (409). Desactivar a alguien revoca sus sesiones |

### Catálogo

Con permiso `CATALOG_READ` (los `GET`) o `CATALOG_WRITE` (`POST`, `PATCH`, `DELETE`); `PUT /api/settings` pide `SETTINGS_WRITE`. Hoy solo los tiene `ADMIN`. Los `DELETE` son borrado lógico y dan 409 si el recurso está en uso.

Los `PATCH` son parciales y aceptan un `version` opcional (el que devolvió el último `GET`): si quedó viejo, 409; sin `version` gana la última escritura. `PUT /api/settings` pide todos los campos (salvo `oilSupplyId`, que puede ser `null`) y el mismo `version` opcional. `shipping` de una sucursal, si se manda, lleva `type` y `value`.

| Recurso | Rutas |
|---|---|
| Proveedores | `/api/suppliers` (CRUD) |
| Insumos | `/api/supplies` (CRUD), `/api/supplies/{id}/prices` (historial de precios) |
| Platos | `/api/dishes` (CRUD) con receta `[{supplyId, quantity, unit, portions?}]` |
| Packs | `/api/packs` (CRUD), `/api/packs/{id}/versions` (5 menús por versión). `GET /api/packs/{id}` devuelve `cost` y `salePrice` |
| Sucursales | `/api/branches` (CRUD) |
| Fondos de reserva | `/api/reserve-funds` (CRUD) |
| Configuración | `GET`/`PUT /api/settings` |
| Listas de valores | `GET /api/lookups/{type}`, `GET`/`PATCH /api/lookups/{type}/{code}` (ver abajo) |

**Listas de valores** (`{type}`: `stock-movement-types`, `sale-types`, `payment-methods`, `units`; otro → 404 "Lista no encontrada"). Cada una es una tabla (V9, V10) con `id` y las columnas de auditoría de siempre, y la referencian por `code` (clave foránea) las tablas que la usan. Devuelven `{id, code, name, sortOrder, active, version}` ordenadas por `sortOrder`. Los `code` los usa la lógica (por ejemplo `paid_with_packs` genera un gasto), así que no hay alta ni baja: el `PATCH` (permiso `SETTINGS_WRITE`; los `GET` piden `CATALOG_READ`) cambia solo `name` (hasta 60 caracteres), `sortOrder` y `active`, con el `version` opcional de siempre (409 si quedó viejo). `active` es para que el front oculte una opción; la API no la rechaza.

Al arrancar, si `APP_ADMIN_EMAIL` está definido y no hay configuración, se siembran la configuración por defecto (pack a 45000, etc.) y la sucursal cocina "Salta", registradas a nombre del admin.

Errores: siempre JSON `{message, status, timestamp}` y, si aplica, `field` (por ejemplo 409 con `field: "email"` si un admin crea un usuario con un email que ya existe). Si dos operaciones modifican el mismo usuario a la vez, la segunda recibe 409 y tiene que reintentar.

### Producción y compras

`GET` con `PRODUCTION_READ`; el resto con `PRODUCTION_WRITE` (hoy solo `ADMIN`). El código del lote es `<n> <MES> <aa>` (por ejemplo `1 NOV 26`), el número reinicia cada mes y la fecha de negocio es la de Buenos Aires.

| Método y ruta | Qué hace |
|---|---|
| `GET /api/productions`, `GET /api/productions/{id}` | Lista paginada / detalle (costo estimado y real, sobrantes, traslados) |
| `POST /api/productions` `{lines:[{packId, planned}], start?}` | 201, planifica y genera las compras pendientes por proveedor |
| `DELETE /api/productions/{id}` | Anula la producción |
| `GET /api/productions/{id}/shopping-list`, `/recipe-book` | Lista de compras y recetario |
| `PATCH /api/productions/{id}/leftovers` `{leftovers:{supplyId: cantidad}, version?}` | Sobrantes de insumos |
| `POST /api/productions/{id}/close` `{date?, lines?:[{packId, actual}], distribution?:[{branchId, packId, quantity}]}` (cuerpo opcional) | Cierra: el stock queda en cocina menos lo repartido a cada sede. 409 si ya está cerrada |
| `POST /api/productions/{id}/reopen` | Vuelve a `planned`, revierte los movimientos de stock y regenera las compras pendientes. 409 si no está cerrada |
| `GET /api/purchases?productionId=` | Compras (pendientes o hechas) |
| `GET /api/purchases/{id}` | Una compra (404 "Compra no encontrada") |
| `POST /api/purchases` `{supplierId, date?, lines}` | 201, compra suelta |
| `POST /api/purchases/{id}/buy` `{date?, lines:[{supplyId, quantity, packagePrice}]}` | Registra la compra, genera el gasto y devuelve `alerts` si algún precio sube más de `priceRiseAlert`. `quantity` se redondea a 3 decimales y `packagePrice` a 2 |
| `DELETE /api/purchases/{id}` | Anula la compra (borra su gasto); una pendiente de producción vuelve a `pending` |
| `GET /api/packaging` | Estado de bandejas y stickers |

`sold` sale de las ventas vivas del lote.

### Stock

`GET` con `STOCK_READ`; el resto con `STOCK_WRITE` (hoy solo `ADMIN`). El stock es un libro de movimientos por sede, lote y pack; la salida es FIFO por lote. Los ids en los cuerpos aceptan número o texto numérico; las cantidades, solo números enteros.

| Método y ruta | Qué hace |
|---|---|
| `GET /api/stock?branchId=&packId=&productionId=` | `{rows:[{branchId, branch, productionId, lot, lotDate, packId, pack, quantity, price}], byBranch:[{branchId, branch, total, capacity, freeSlots, alerts}]}` |
| `GET /api/transfers` | Traslados paginados |
| `POST /api/transfers` `{date?, originBranchId, destinationBranchId, notes?, lines:[{productionId, packId, quantity}]}` | 201. 400 si no hay stock suficiente en el lote |
| `DELETE /api/transfers/{id}` | 204, anula el traslado |
| `POST /api/stock-adjustments` `{date?, branchId, packId, productionId?, quantity, reason}` | 201. `quantity` entero distinto de cero (puede ser negativa) |
| `DELETE /api/stock-adjustments/{id}` | 204, anula el ajuste |

- **Lote `INICIAL`:** un ajuste sin `productionId` usa el lote `INICIAL` (número 0, `packs` 0, ya cerrado), que se crea la primera vez y aparece en `GET /api/productions`. Nunca se anula ni se reabre.
- **Anulaciones, 409 cuando:** el traslado es el de reparto de una producción (se revierte reabriendo la producción); la sede destino ya no tiene los packs que recibió; anular un ajuste deja el stock en negativo; la fecha cae en un mes cerrado. Reabrir una producción también da 409 si hay un traslado manual vivo desde su lote.
- Las reglas viven en `core/domain/stock/StockRules`; el flujo completo está en `StockFlowTest`.

### Ventas, clientes y gastos

`GET` con `SALES_READ`; el resto con `SALES_WRITE` (hoy solo `ADMIN`). Los ids en los cuerpos aceptan número o texto numérico.

| Método y ruta | Qué hace |
|---|---|
| `GET /api/sales?branchId=&type=&customerId=&from=&to=` | Ventas paginadas |
| `GET /api/sales/{id}` | Detalle con líneas, `total`, `profit` y `payments` (404 si está anulada) |
| `POST /api/sales` `{date?, branchId, customerId?, type, method, reason?, discount?, shipping?, notes?, expenseType?, lines:[{productionId, packId, quantity, unitPrice?}]}` | 201. Descuenta stock de la sede; 400 si no alcanza (`lines`) |
| `DELETE /api/sales/{id}` | 204, anula la venta |
| `GET /api/customers`, `GET /api/customers/{id}` | Clientes paginados / detalle (`lastPurchase`, `packs`, `total`, `regular`) |
| `GET /api/customers/follow-ups` | `{followUps:[{customer, lastPurchase, daysWithoutPurchase, packs}], birthdays}` |
| `POST /api/customers`, `PATCH /api/customers/{id}` `{firstName, lastName, phone?, address?, birthday?, notes?, version}` | Alta / edición parcial |
| `DELETE /api/customers/{id}` | 204; 409 si tiene ventas vivas |
| `GET /api/expenses`, `GET /api/expenses/{id}` | Gastos paginados / detalle |
| `POST /api/expenses` `{date?, type, detail, amount \| amountPacks, method?, paid?, notes?}` | 201 |
| `PATCH /api/expenses/{id}` (mismos campos + `version`), `DELETE /api/expenses/{id}` | Edición parcial / baja |

- **Tipos de venta** (`type`): `retail`, `wholesale`, `consignment`, `internal_use`, `paid_with_packs`. Sin `unitPrice` se usa el precio del pack.
- **Cobro:** cada venta con ingreso tiene un solo cobro por el total (precio × cantidad − descuento + envío), con el medio de la venta.
- **Pago con packs** (`paid_with_packs`): exige `notes` (400 en `notes`); no cobra, y crea un gasto `packs` con la cantidad de packs y el precio promedio.
- **Uso interno** (`internal_use`): descuenta stock pero no genera cobro ni gasto.
- **Anulación:** devuelve el stock y borra el cobro y el gasto generado. 409 si la fecha cae en un mes cerrado.
- **Clientes:** `regular` marca al cliente habitual; `follow-ups` lista a quienes hace tiempo no compran y los cumpleaños del día (el 29 de febrero se muestra el 28 en años no bisiestos). 409 al borrar si tiene ventas vivas.
- **Motivos:** `reason` de una venta, si viene, tiene que estar en `settings.saleReasons` (400 en `reason`).
- **Gastos:** `type` tiene que estar en `settings.expenseTypes` (400 en `type`; también `expenseType` del pago con packs). `amount` en pesos o `amountPacks` (se convierte con el precio del pack y se guarda `packPrice`); no ambos. Los generados por una compra o una venta no se editan ni se borran (409 en `origin`); un mes cerrado también da 409.
- Las reglas viven en `core/domain/sales`; el flujo completo está en `SalesFlowTest`.

### Finanzas, análisis y dashboard

`GET` con `FINANCE_READ`; las escrituras con `FINANCE_WRITE` (hoy solo `ADMIN`).

| Método y ruta | Qué hace |
|---|---|
| `GET /api/finance/monthly` | Un objeto por mes: `{month, produced, sold, soldRatio, sales, payments, paidExpenses, cashResult, closed, closedOn, overhead:{value, provisional, reference}, profit, profitInPacks, cashResultInPacks, reserves:[{name, percentage, amount}]}` |
| `POST /api/finance/month-closes` `{month:"YYYY-MM"}` | 201 + `Location`, guarda la foto del mes. 400 en `month` si es inválido o posterior al actual; 409 "Ese mes ya está cerrado" |
| `DELETE /api/finance/month-closes/{month}` | 204, reabre el mes. 404 "Ese mes no está cerrado" |
| `GET /api/analysis/packs?from=&to=&groupBy=month\|week&branchId=` | `{from, to, groupBy, rows:[{period, packId, pack, branchId, branch, quantity, amount}], changes:[{packId, pack, validFrom, versionId}]}` de ventas por pack y sede |
| `GET /api/analysis/summary?from=&to=&branchId=` | `{from, to, previousFrom, previousTo, current, previous}`, cada uno `{packs, amount, profit, margin}`: el rango contra el período anterior de igual duración |
| `GET /api/analysis/packs/margin?from=&to=&branchId=` | `{from, to, packs:[{packId, pack, sold, avgPrice, avgCost, profitPerPack, margin}], productions:[{productionId, code, closedOn, packId, pack, costPerPack}]}` (producciones cerradas en el rango, sin el lote inicial) |
| `GET /api/analysis/events?from=&to=&groupBy=month\|week&branchId=` | `{from, to, events:[{date, kind, packId, pack, dishId, dish, supplyId, supply, productionId, production, versionId, before, after}]}` por fecha desc. `kind` (códigos de la tabla `analysis_event_kind`, ver `/event-kinds`): `composition` (versión nueva del pack), `recipe` (receta distinta a la de la producción anterior), `pack_price`, `charged_price` (precio medio cobrado que cambia ≥ 1 % contra el período anterior, también en el primer período del rango) y `supply_price` (salto ≥ `priceRiseAlert`) |
| `GET /api/analysis/event-kinds` | `[{id, code, name, description}]` de la tabla `analysis_event_kind`, en orden: el nombre y la descripción de cada `kind` de `/events` para mostrarlos |
| `GET /api/analysis/productions/{id}/cost-drivers?packId=` | `{productionId, code, previousProductionId, previousCode, packId, pack, totalBefore, totalAfter, drivers:[{supplyId, supply, priceEffect, quantityEffect, total}]}`: qué movió el costo por pack contra la producción cerrada anterior de ese pack (`supplyId` 0 = gastos fijos del mes). 400 en `packId` si el pack no está en la producción |
| `GET /api/analysis/supplies/price-changes?from=&to=` | `{from, to, supplies:[{supplyId, supply, firstPrice, lastPrice, changePct, impactPerPack:[{packId, pack, amount}]}]}`: último precio del rango contra el anterior; el impacto usa las cantidades de la última producción cerrada (las partes de un compuesto cuentan) |
| `GET /api/analysis/packs/{id}/version-at?date=` | Versión del pack vigente en esa fecha |
| `GET /api/dashboard` | `{today, month, salesPreviousMonthSamePeriod, stockByBranch, salesByPack, productions, payback, notices:{followUps, birthdays, lowPackaging, pendingPurchases}}` |

- **Foto del mes cerrado:** al cerrar se guarda el cálculo del mes como `jsonb` (`month_close`). `GET /api/finance/monthly` devuelve esa foto para los meses cerrados (`closed: true`), así que cambiar el precio del pack o los ajustes después no la altera; los meses abiertos se calculan en vivo.
- **Mes cerrado:** toda escritura con fecha en ese mes (ventas, gastos, traslados, ajustes, compras, cierre y reapertura de producciones) da 409 con `field: "date"` y "Ese mes está cerrado".
- **Rangos de análisis:** `from` por defecto es el primer día de dos meses atrás y `to` hoy; 400 en `from` si es posterior a `to`.
- **Reapertura:** `DELETE /api/finance/month-closes/{month}` borra la foto y vuelve a permitir las escrituras; el mes se recalcula en vivo.
- Las reglas viven en `core/domain/finance`; el flujo completo está en `FinanceFlowTest`.

### Cosas a tener en cuenta

- **Logout:** solo revoca el refresh token. El access token sigue valiendo hasta 15 minutos después del logout (lo que dure `APP_JWT_ACCESS_TTL`).
- **Rol y estado:** cada request autenticado lee el usuario de la base (rol y `active`), no confía en el token. Un usuario desactivado o degradado pierde el acceso en el acto, aunque su access token no haya vencido.
- **Emails:** se envían después del commit y, con `smtp`, en un hilo aparte (`applicationTaskExecutor`), así que un SMTP lento no frena la respuesta ni delata si la cuenta existe. Los fallos se registran en el log y no se devuelven al cliente; un email en cola se pierde si la app se apaga justo en ese momento.

## Roles y permisos

Los endpoints piden **permisos**, no roles. Cada rol declara los suyos en `user/domain/Role.java`:

```java
ADMIN(EnumSet.allOf(Permission.class)), // USERS_*, CATALOG_READ, CATALOG_WRITE, SETTINGS_WRITE
USER(EnumSet.noneOf(Permission.class));
```

- En cada request se lee el rol del usuario desde la base y se convierte en authorities: `ROLE_<rol>` más un authority por permiso (`USERS_READ`, `CATALOG_READ`, ...). Cambiar el rol de alguien surte efecto en el próximo request.
- En el controller: `@PreAuthorize("hasAuthority('USERS_WRITE')")`. Si falta el permiso, 403 JSON.
- **Permiso nuevo:** agregalo a `user/domain/Permission.java`, asignalo a los roles en `Role.java` y usalo en `@PreAuthorize`.
- **Rol nuevo:** agregalo a `Role.java` con sus permisos y al `CHECK` de `app_user.role` (con una migración nueva que reemplace el constraint).
- Un admin no puede quitarse a sí mismo `USERS_WRITE` (ni desactivarse), y quien ya no tiene `USERS_WRITE` no puede modificar usuarios aunque su request haya empezado antes del cambio.

## Capas

Cada módulo (`user`, `auth`) tiene la misma forma, bajo `com.fooda.api.<módulo>`:

```
domain/                          Java puro: entidades y reglas
application/port/in/             lo que la app ofrece (casos de uso)
application/port/out/            lo que la app necesita (repositorios, email, hasher)
application/service/             implementa los port/in usando los port/out
infrastructure/in/web/           controllers y DTOs
infrastructure/out/...           JPA, mail, seguridad: implementan los port/out
config/                          @Configuration que arma los services con @Bean
```

`shared` tiene lo común (errores, `Page`, `Transactions`) y `config` la seguridad y el reloj.

Reglas, comprobadas por `HexagonalArchitectureTest` (ArchUnit):

- `domain` solo depende de `java..` y de otras clases de `domain`.
- `application` no depende de `infrastructure`, `config`, Spring, Jakarta, Hibernate, Lombok ni Jackson.

Si rompés una, `./mvnw test` falla.

## Agregar un módulo

```bash
java scripts/NewModule.java Product
```

Genera el módulo `product` con la forma de `user` (dominio, ports, service, config, JPA, controller, DTOs) y la migración `V<siguiente>__product.sql`:

| Método y ruta | Respuesta |
|---|---|
| `GET /api/products?page=0&size=20` | Página, sin los borrados |
| `GET /api/products/{id}` | Uno (404 si no existe o está borrado) |
| `POST /api/products` | 201 con `Location`. `createdBy` es quien llama |
| `PATCH /api/products/{id}` | Actualiza `updatedAt` |
| `DELETE /api/products/{id}` | 204. Borrado lógico: completa `deletedAt`, la fila queda |

Cada entidad trae `id`, `createdBy` (FK a `app_user`), `createdAt`, `updatedAt`, `deletedAt` y `version` (bloqueo optimista). Los endpoints piden estar logueado, sin permisos. Nombres de varias palabras: `OrderItem` → paquete `orderitem`, tabla `order_item`, ruta `/api/order-items`. Si el módulo ya existe o el nombre es una palabra reservada, no genera nada.

A mano (buscá `TODO`): los campos de negocio (dominio, `JpaEntity`, request/response, una migración nueva), los tests y, si hace falta restringir, los permisos (paso 8 de abajo).

### Qué es cada pieza

Para entender lo que genera, o para armar un módulo distinto a mano (ejemplo: `note`). Seguí `user` archivo por archivo, en este orden. Cada paso compila y se prueba antes de pasar al siguiente.

1. **Dominio** (`note/domain/`): como `user/domain/User.java` y `UserId.java`. Un `record` que valida en el constructor y lanza `ValidationException(campo, mensaje)` de `shared.domain`. Sin Spring. Test: `UserTest`.
2. **Port out** (`note/application/port/out/NoteRepository.java`): como `UserRepository.java`. Una interfaz con lo que necesita la app, en términos del dominio. Para listar usar `shared.application.Page`.
3. **Adapter JPA + migración** (`note/infrastructure/out/persistence/`): `NoteJpaEntity`, `NoteJpaRepository` (Spring Data) y `NotePersistenceAdapter`, que implementa el port y convierte entidad <-> dominio, como `UserJpaEntity`, `UserJpaRepository`, `UserPersistenceAdapter`. Migración nueva `src/main/resources/db/migration/V2__note.sql` (nunca edites `V1__identity.sql`; Hibernate solo valida). Test con Postgres: `UserPersistenceAdapterTest`.
4. **Port in** (`note/application/port/in/`): los casos de uso como interfaces (`ProfileUseCase`, `ManageUsersUseCase`) y los objetos de entrada (`NewUser`, `UserChanges`).
5. **Service + test con fakes** (`note/application/service/NoteService.java`): implementa los port in con los port out y `Transactions` para las operaciones que escriben, como `UserService.java`. Nada de Spring ahí. Test sin Spring con repositorio en memoria: `UserServiceTest` usa `InMemoryUserRepository` y `DirectTransactions`.
6. **Config** (`note/config/NoteConfig.java`): `@Configuration` con un `@Bean` que construye el service, como `UserConfig.java`.
7. **Controller + DTOs + test** (`note/infrastructure/in/web/`): `NotesController` y los `record` de request/response, como `UsersController`, `CreateUserRequest`, `UserResponse`. Usá `Principals.userId(jwt)` para saber quién llama. Test con `@WebMvcTest` y el use case con `@MockitoBean`, importando `SecurityConfig`, `GlobalExceptionHandler` y `TimeConfig`: `UsersControllerTest`. Los errores de `shared` ya se convierten en JSON.
8. **Seguridad** (`config/SecurityConfig.java`), solo si hace falta: por defecto todo `/api/**` pide Bearer. Para abrir una ruta agregala a los `permitAll`; para restringir, agregá un permiso (`NOTES_WRITE`) a `Permission` y a los roles que correspondan, y anotá el método del controller con `@PreAuthorize("hasAuthority('NOTES_WRITE')")` (como `UsersController`). En el `@WebMvcTest`, `jwt().authorities(new SimpleGrantedAuthority("NOTES_WRITE"))`.

Al final corré `./mvnw test`: `HexagonalArchitectureTest` te avisa si una capa depende de lo que no debe.

## Pruebas contra una API levantada

Colección del Postman CLI en `postman/` (versionada, sin credenciales): `postman/collections/fooda-api` con las carpetas `smoke` y `journey`, y el environment `postman/environments/local.environment.yaml` (`baseUrl`, y `adminEmail`/`adminPassword` secretas y vacías).

1. Levantar la API: `docker compose up -d`, `set -a; source .env.local; set +a` y `./mvnw spring-boot:run`.
2. Credenciales: no van en archivos versionados ni en la línea de comandos (se verían en `ps` y en el historial). Se arma una copia local del environment, ignorada por git (`*.private.environment.yaml`), con los valores de `.env.local`:

```bash
set -a; source .env.local; set +a
python3 - <<'PY'
import os, re
s = open("postman/environments/local.environment.yaml").read()
for k, v in (("adminEmail", os.environ["APP_ADMIN_EMAIL"]), ("adminPassword", os.environ["APP_ADMIN_PASSWORD"])):
    s = re.sub(r"(key: %s\n    value: )''" % k, lambda m: m.group(1) + "'" + v.replace("'", "''") + "'", s)
open("postman/environments/local.private.environment.yaml", "w").write(s)
PY
postman collection run postman/collections/fooda-api -i smoke   -e postman/environments/local.private.environment.yaml   # solo lectura: login + GET; seguro contra cualquier entorno
postman collection run postman/collections/fooda-api -i journey -e postman/environments/local.private.environment.yaml   # escribe datos con nombres únicos
```

**Nunca correr `journey` contra producción ni contra datos reales:** crea y anula ventas, gastos y producciones, y cierra y reabre el mes actual.

`journey` planifica, compra, cierra con reparto, vende, gasta, cierra el mes, prueba el 409 y reabre el mes, y anula lo que se puede. Deja proveedor, insumo, plato, pack, sede y producción (no se pueden borrar con referencias) y, si la base no tenía, un insumo bandeja.

## Pruebas de carga (k6)

Scripts en `perf/` (manuales, nunca parte de `mvn test`). Todos hacen `setup()`: guarda + login + seed por API (catálogo, sede y una producción cerrada con 100000 packs en la sede, el máximo aceptado por `StockRules.MAX_QUANTITY`).

| Script | Qué mide |
|---|---|
| `load.js` | carga sostenida: `RATE` req/s (20) durante 5 min, 80% lecturas (`/api/stock`, `/api/dashboard`, `/api/sales`, `/api/finance/monthly`) y 20% escrituras (venta y traslado de 1 pack) |
| `breakpoint.js` | rampa de 5 hasta `MAX_RATE` req/s (300) en `DURATION` (10m), misma mezcla; busca el punto de quiebre |
| `writes.js` | igual que `breakpoint.js` pero solo escrituras de stock (venta, traslado, ajuste): contención del `StockLock` |

Variables: `BASE_URL` (`http://localhost:8080`), `ADMIN_EMAIL` y `ADMIN_PASSWORD` (solo por env), `MAX_ERROR_RATE` (0.01), `P95_MS` (500), `RATE`, `MAX_RATE`, `DURATION`, `ALLOW_REMOTE`. Con API local levantada (ver sección anterior); k6 corre en Docker y lee `perf/` montado (los scripts importan `lib.js`, no sirve por stdin):

```bash
set -a; source .env.local; set +a   # APP_ADMIN_EMAIL / APP_ADMIN_PASSWORD
docker run --rm -v "$PWD/perf:/perf" --add-host=host.docker.internal:host-gateway \
  -e BASE_URL=http://host.docker.internal:${PORT:-8080} -e ADMIN_EMAIL=$APP_ADMIN_EMAIL -e ADMIN_PASSWORD=$APP_ADMIN_PASSWORD \
  grafana/k6 run /perf/breakpoint.js            # + -e DURATION=1m -e MAX_RATE=50 para una prueba corta
```

El stock sembrado es de 100000 packs: un `MAX_RATE` o `DURATION` mayores en `writes.js` pueden agotarlo, y esos 4xx no son un punto de quiebre. El access token de `setup()` dura `APP_JWT_ACCESS_TTL` (15m por defecto): las corridas más largas reciben 401 y abortan, subí el TTL para pruebas largas. Compará corridas sobre una DB limpia: cada venta o traslado lee todos los movimientos de stock bajo el lock global, así que el costo por escritura crece con la tabla `stock_movement`.

**Escriben datos** (proveedor, pack, sede, producción, ventas, traslados) con nombres únicos: nunca contra producción ni datos reales. Si `BASE_URL` no es local (`localhost`, `127.0.0.1`, `host.docker.internal`) abortan antes de hacer cualquier request, salvo `ALLOW_REMOTE=1`.

**Medir con volumen fijo (baseline).** Cada venta o traslado lee todos los movimientos bajo el lock global, así que el costo crece con el volumen: los números solo se comparan entre corridas sobre la misma base. `seed-volume.js` arma el volumen: catálogo (2 packs), 3 sedes además de la cocina, `WEEKS` (52) producciones semanales cerradas (600 por pack, 150 por pack y sede) y `SALES` (20000) ventas `retail` de 1-2 packs con fecha entre el cierre de su lote y hoy, con un traslado cada 10 y un gasto `personal` cada 70 iteraciones. Los datos usan una semilla (`SEED`, 42) pero dependen del día (fechas relativas a hoy) y del orden en que los VUs toman las iteraciones, así que dos seeds no dan una base idéntica: por eso se siembra una vez y se restaura el mismo dump antes de cada corrida. Variables: `VUS` (10), `SALES`, `WEEKS`, `SEED`. Cada VU renueva su token cada 10 min. La falta de stock en la sede/lote elegido se cuenta como `salteadas`; cualquier otro error cuenta en `errores` y corta el seed (umbral `seed_errors` con `count==0`). Tarda cerca de una hora o más (cada venta es más lenta a medida que crece `stock_movement`) y al final imprime `SEED: producciones=... ventas=... traslados=... gastos=... salteadas=... errores=...`.

Procedimiento (desde la raíz del repo; la API se levanta con `.env.local` cargado y `$K6` es el `docker run` de arriba):

```bash
set -a; source .env.local; set +a
K6="docker run --rm -v $PWD/perf:/perf --add-host=host.docker.internal:host-gateway -e BASE_URL=http://host.docker.internal:${PORT:-8080} -e ADMIN_EMAIL=$APP_ADMIN_EMAIL -e ADMIN_PASSWORD=$APP_ADMIN_PASSWORD grafana/k6 run"

# 1. sembrar una vez
docker compose down -v && docker compose up -d     # base limpia
./mvnw spring-boot:run                             # API (otra terminal)
$K6 /perf/seed-volume.js
docker compose exec -T db psql -U fooda -c "SELECT (SELECT count(*) FROM sale) AS sales, (SELECT count(*) FROM stock_movement) AS movements"
# detener la API, y:
perf/snapshot.sh baseline                          # perf/snapshots/baseline.dump (ignorado por git)

# 2. por cada corrida: restaurar, levantar la API, medir
perf/restore.sh baseline                           # con la API detenida
./mvnw spring-boot:run                             # otra terminal
$K6 /perf/breakpoint.js
# detener la API; de nuevo restore.sh baseline -> API -> $K6 /perf/writes.js
```

Tras cambios de código se reutiliza el MISMO `baseline.dump`: Flyway aplica al arrancar las migraciones nuevas (p. ej. un índice; anotá cuánto tarda en construirse sobre el volumen). El dump congela el día de las fechas y el orden de inserción, que son lo que un seed nuevo no reproduce. `snapshot.sh` y `restore.sh` usan el servicio `db` de compose (usuario/base `fooda`; `PG_USER`, `PG_DB` los cambian, y `PG_CONTAINER=<contenedor>` usa `docker exec` en otro Postgres). Las corridas largas de `breakpoint.js` / `writes.js` siguen necesitando un `APP_JWT_ACCESS_TTL` mayor que su duración (su token sale de un único `setup()`).

Cómo leer el resultado: los umbrales `http_req_failed` (`MAX_ERROR_RATE`) y `http_req_duration` p95 (`P95_MS`) tienen `abortOnFail`; el test corta apenas se pasa alguno. La tasa a la que cortó (`http_reqs` / tiempo, o el punto de la rampa en ese instante) es el quiebre. El resumen agrupa p95 por endpoint (`{name:METHOD /ruta}`) para ver cuál se degrada primero.

## Pruebas

`./mvnw test` (Docker corriendo). Las pruebas e2e están en `src/test/java/com/fooda/api/e2e`: levantan la app en un puerto aleatorio con Postgres de Testcontainers y la prueban por HTTP real.

| Suite | Qué cubre |
|---|---|
| `ContractSmokeE2eTest` | Login, `GET /api/me` y `GET /api/packs` contra el contrato OpenAPI |
| `PermissionMatrixE2eTest` | Un test por endpoint (`MÉTODO ruta`): sin token 401, sin permiso 403, nunca 5xx |
| `ErrorContractE2eTest` | Como ADMIN: id inexistente da 404 en cada ruta con id, JSON malformado 400, y las reglas de negocio que responden 4xx |
| `FoodaJourneyE2eTest` | Un recorrido de negocio que tiene que tocar por sí solo cada operación documentada |
| `MessageCoverageTest` | Cada mensaje de error de dominio (`ValidationException`, `ConflictException`, `ResourceNotFoundException`) de `src/main` lo menciona algún test |

Qué garantiza:

- **Inventario automático:** los endpoints se leen de la app en ejecución, no de una lista a mano. Todo endpoint tiene que estar documentado en OpenAPI. Pasa por la matriz de permisos (sin permiso 403, nunca 5xx) y por las de errores (JSON malformado, tipo JSON equivocado). Excepciones: `/api/auth/**` queda fuera de la matriz de 401 porque es público, y `POST /api/productions/{id}/reopen` fuera del JSON malformado (`NO_BODY`: no lee cuerpo). Las excepciones de 404 por id inexistente viven en `NOT_404` de `ErrorContractE2eTest` y las de 2xx del recorrido en `NOT_COVERABLE` de `FoodaJourneyE2eTest`; hoy ambas están vacías.
- **Contrato:** cada respuesta 2xx se valida contra el OpenAPI publicado. Un campo no documentado o un `null` inesperado rompe el test. Los `null` reales están en `config/OpenApiNullables.java`, uno por línea con el motivo, y se publican también en el spec de producción (OpenAPI 3.1: tipo `null` o `anyOf` con `$ref`; `OpenApi31NullableTest` lo verifica). Las pruebas e2e validan contra 3.0 (`springdoc.api-docs.version=openapi_3_0`) porque el validador no valida cuerpos en 3.1.
- **Mensajes:** un mensaje de error del dominio sin test falla `MessageCoverageTest`.

Schemas renombrados en el OpenAPI (reemplazan a los `MenuResponse`, `LineResponse`, `Row` y `Change`, que se mezclaban entre módulos): `PackMenuResponse`, `ProductionMenuResponse`, `PurchaseLineResponse`, `SalesLineResponse`, `TransferLineResponse`, `StockRow`, `AnalysisRow`, `AnalysisChange` y `VersionChange`. Los clientes del front generados desde el spec tienen que regenerarse.

Para agregar un endpoint sin romper estas pruebas:

1. Documentarlo (springdoc lo publica desde el controller y los DTOs; las respuestas 201 y 204 se resuelven solas en `config/OpenApiStatuses.java`).
2. Sumarlo al recorrido de `FoodaJourneyE2eTest`. Si no puede responder un 2xx o un 404, va en la lista de excepciones de la clase con el motivo.
3. Agregar un campo a `OpenApiNullables` solo si de verdad puede venir `null`, con el motivo en un comentario.
4. Si tiene un mensaje de error nuevo, un test tiene que mencionarlo.
