# Codemon TCG

**Un juego de cartas coleccionables online, completo:** abrís sobres, juntás cartas, armás tu mazo y jugás contra un bot, contra un amigo o por el ranking.

Lo hicimos entre seis personas como trabajo práctico de Programación III (UTN FRC, 2026), en cinco semanas de desarrollo.

![Pantalla para elegir el modo de juego: contra el bot, sala privada y clasificatoria](docs/media/portada-modos.gif)

**[Ver el recorrido completo en video (1:47)](docs/videos/recorrido.mp4)**

**Java 21 · Spring Boot 3.3 · Angular 21 · WebSocket (STOMP) · PostgreSQL 16 · Redis 7 · Docker**

[El juego](#el-juego) · [Arquitectura](#arquitectura) · [Un ataque por dentro](#un-ataque-por-dentro) · [Cómo trabajamos](#cómo-trabajamos) · [Mi parte](#mi-parte) · [Levantarlo](#levantarlo)

> **In short:** a complete online trading card game: collection, deck building, booster packs, ranked matchmaking and real-time matches, built by a team of six students (UTN FRC, Argentina, 2026).
> I wrote most of the rules engine, the bots, the game board and the matchmaking.
> Run it locally with one command: `./start-demo.sh`. The rest of this page is in Spanish.

## El juego

Usa las reglas y las 146 cartas del set XY1 de Pokémon TCG. Hay tres formas de jugar:

| Modo | Cómo es |
|---|---|
| **Contra el bot** | Tres dificultades. La difícil planifica la jugada antes de hacerla |
| **Sala privada** | Creás la sala, pasás el código y juegan los dos |
| **Clasificatoria** | Te empareja con alguien de tu nivel, y el resultado mueve tu puntaje y tu liga |

Alrededor de la partida está el resto del juego:

| Colección con efecto holográfico | Armado de mazos |
|---|---|
| <img src="docs/media/coleccion.gif" width="400" alt="Se filtra la colección y se abre la carta Xerneas-EX"> | <img src="docs/media/armar-mazo.gif" width="400" alt="Se filtran cartas de fuego, se agregan al mazo y se completa solo"> |
| **Sala privada** | **KO y carta de premio** |
| <img src="docs/media/sala-privada.gif" width="400" alt="Un jugador crea la sala, el otro entra con el código y empieza la partida"> | <img src="docs/media/ko-y-premio.gif" width="400" alt="El ataque hace 120 de daño, el rival queda KO y el jugador toma una carta de premio"> |

También tiene tienda y sobres, ranking por ligas, perfil, amigos, chat y registro con código por mail.

Cada sección en un video corto: [clasificatoria](docs/videos/clasificatoria.mp4) · [sala privada](docs/videos/sala-privada.mp4) · [tienda y sobres](docs/videos/tienda.mp4) · [colección](docs/videos/coleccion.mp4) · [mazos](docs/videos/mazos.mp4) · [ranking](docs/videos/ranking.mp4) · [perfil](docs/videos/perfil.mp4) · [amigos y chat](docs/videos/amigos.mp4)

Los jugadores y resultados que se ven son datos de prueba.

## Arquitectura

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/diagramas/arquitectura-light.png">
  <img src="docs/diagramas/arquitectura-dark.png" alt="El navegador entra por Nginx, que pasa los pedidos a la API. La API usa el motor de juego, que bloquea la partida en Redis y la guarda en PostgreSQL. Las imágenes van a MinIO y el monitoreo lee las métricas de la API">
</picture>

- **El servidor decide.** El navegador pide una jugada y muestra el resultado; las reglas se validan siempre en el motor.
- **PostgreSQL guarda, Redis coordina.** Las partidas, las cartas y los usuarios quedan en la base. La cola de emparejamiento, los bloqueos y quién está conectado viven en Redis.
- **Todo corre en Docker**, incluido el monitoreo con Prometheus, Grafana y Tempo.

## Un ataque por dentro

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/diagramas/ataque-light.png">
  <img src="docs/diagramas/ataque-dark.png" alt="El jugador A ataca. El motor bloquea la partida, la lee, resuelve el ataque en 11 pasos, la guarda, les avisa a los dos jugadores por WebSocket y la libera">
</picture>

El mismo ataque, visto por los dos jugadores a la vez:

![Dos pantallas lado a lado: el ataque hace 20 de daño más 20 por debilidad y la vida del rival baja en ambas](docs/media/ataque-dos-pantallas.gif)

| Problema | Cómo lo resolvimos |
|---|---|
| Las reglas de un ataque son muchas y el orden importa | Una cadena de [11 pasos](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/pipeline/handlers) en orden fijo; cada paso se prueba por separado |
| Cada fase del turno permite cosas distintas | Una [clase por fase](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/state): la que está activa acepta o rechaza la jugada |
| Dos jugadas al mismo tiempo sobre la misma partida | Un bloqueo por partida en Redis: la segunda espera a que termine la primera |
| El bot difícil no puede hacer trampa | Solo elige entre jugadas que ya son legales, y les pone puntaje: ganar vale más que un KO, y un KO más que hacer daño |
| Los eventos llegan juntos, pero hay que verlos de a uno | El tablero los pone en [fila](FE/src/app/features/game/services/event-sequencer.service.ts) y anima cada uno en orden |
| Emparejar rápido sin que sea injusto | Se busca un rival a ±100 puntos y el margen crece hasta ±300 mientras se espera |

## Cómo trabajamos

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/diagramas/metodologia-light.png">
  <img src="docs/diagramas/metodologia-dark.png" alt="Las épicas se dividen en historias y las historias en pasos con contratos y tests. Cada tarea va en su rama, entra por pull request a develop y sale en una release">
</picture>

- **Planificación.** Partimos el juego en [11 épicas](docs/02-planificacion/03_epicas) y 57 historias de usuario con criterios de aceptación, ordenadas en un [plan de sprints](docs/02-planificacion/02_sprints/SPRINTS.md). El seguimiento fue con issues de GitHub.
- **Contratos primero.** Definimos la [API](docs/05-referencia-tecnica/CONTRATOS_API.md) y los [mensajes en tiempo real](docs/05-referencia-tecnica/PROTOCOLO_WEBSOCKET.md) antes de programar, para que el front avanzara con datos simulados mientras se hacía el back.
- **Desarrollo con IA.** Usamos agentes con un [método escrito](docs/08-desarrollo-con-ia/README.md): 81 pasos, cada uno con su alcance, los contratos que no podía cambiar, los tests obligatorios y la condición para darlo por terminado.
- **Tests.** Más de 2.500 en el backend y más de 2.100 en el frontend.

### Ramas y versiones

Trabajamos con GitFlow:

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/diagramas/gitflow-light.png">
  <img src="docs/diagramas/gitflow-dark.png" alt="Esquema de GitFlow: las feature salen de develop y vuelven a develop; la release sale de develop y se integra en main y en develop; el hotfix sale de main y se integra en main y en develop">
</picture>

| Rama | Para qué | Sale de | Vuelve a |
|---|---|---|---|
| `main` | La versión estable, con su número | | |
| `release/*` | Preparar una entrega | `develop` | `main` y `develop` |
| `hotfix/*` | Arreglar algo urgente ya publicado | `main` | `main` y `develop` |
| `develop` | Juntar el trabajo terminado | `main` | |
| `feature/*` | Desarrollar una tarea | `develop` | `develop` |

Las reglas y los nombres de las ramas están en la [guía de GitFlow](docs/02-planificacion/00_guia/GITFLOW.md).

## Mi parte

Soy [Franco Brizzio](https://github.com/Brf93). Trabajé sobre todo en la partida, de punta a punta:

| Área | Qué hice | Por dónde empezar a leer |
|---|---|---|
| Motor de reglas | Estados del turno, resolución de ataques, efectos de cartas y condiciones de victoria | [`GameEngine`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/GameEngine.java), [`AttackPipeline`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/pipeline/AttackPipeline.java) |
| Bots | Tres dificultades, cada una con su estrategia | [`BotStrategyRouter`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/BotStrategyRouter.java), [`HardTacticalPlanner`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/HardTacticalPlanner.java) |
| Tablero | Arrastrar cartas, animaciones, sonido y versión para celular | [`game-board`](FE/src/app/features/game/game-board), [`event-sequencer`](FE/src/app/features/game/services/event-sequencer.service.ts) |
| Modos de juego | Contra el bot, sala privada con código y cola clasificatoria | [`lobby`](FE/src/app/features/lobby), [`MatchmakingService`](BE/src/main/java/ar/edu/utn/frc/tup/piii/lobby/service/MatchmakingService.java) |

## Levantarlo

Hace falta Docker con Compose y conexión a internet la primera vez.

```bash
git clone https://github.com/Brf93/codemon-tcg.git
cd codemon-tcg
./start-demo.sh
```

En Windows, desde Git Bash o WSL. No hay que configurar nada: el script crea el `.env` y genera una clave propia para las sesiones.

| Qué | Dónde |
|---|---|
| Juego | <http://localhost:8088> |
| Correo de prueba | <http://localhost:8025> |
| API (Swagger) | <http://localhost:8088/swagger-ui.html> |
| Grafana (`admin` / `admin`) | <http://localhost:3000> |

**Para entrar:**

- **Con una cuenta nueva:** registrate con cualquier mail. El código llega al correo de prueba, no a tu casilla. Arranca con tres mazos listos para jugar.
- **Con `master` / `master1234`:** tiene las 146 cartas y monedas de sobra, pero hay que armarle un mazo. También pide un código que llega al correo de prueba.

Para jugar de a dos en la misma máquina, abrí una ventana normal y otra de incógnito.

Para apagarlo:

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml down
```

<details>
<summary>Qué necesita configuración propia</summary>

| Función | Variables del `.env` |
|---|---|
| Entrar con Google | `OAUTH_GOOGLE_CLIENT_ID`, `OAUTH_GOOGLE_SECRET` |
| Comprar monedas con Mercado Pago (modo de prueba) | `MP_ACCESS_TOKEN` |

Sin eso, el resto del juego funciona igual.

</details>

## Tests

```bash
cd BE && ./mvnw test     # motor, API y servicios
cd FE && npm ci && npm test   # componentes
```

## Limitaciones

- Está pensado para correr en local. Las cuentas de prueba tienen claves públicas, así que no conviene abrirlo a internet tal como está.
- No hay integración continua: los tests se corren a mano.
- `docker-compose.server.yml` queda como registro del despliegue de la entrega. Usa imágenes de MinIO que ya no se publican.

## Equipo

El historial conserva los commits de cada uno.

[Facundo Soria](https://github.com/facundosoria) · [Franco Brizzio](https://github.com/Brf93) · [Gonzalo Fernández](https://github.com/421498-1w1-Fernandez-Gonzalo) · [Joaquín Zambrano](https://github.com/zamjoaco) · [Nicolás Castelli](https://github.com/412432-Castelli-Nicolas-Francisco) · [Rafael Castro](https://github.com/Rafacastro421272)

Toda la documentación de la entrega está en [docs/](docs/INDICE.md): reglas del juego, contratos, planificación y despliegue.

---

Proyecto educativo hecho por fans, sin fines comerciales y sin relación con Nintendo, Game Freak ni The Pokémon Company. Las marcas y las ilustraciones pertenecen a sus dueños. Datos e imágenes de cartas: [pokemontcg.io](https://pokemontcg.io), set XY1. Música y efectos: Epidemic Sound.
