# Codemon TCG

Juego de cartas coleccionables online: dos jugadores, un motor de reglas en el servidor y las dos pantallas sincronizadas en tiempo real.

![Un ataque visto desde las dos pantallas a la vez: el servidor calcula 20 de daño más 20 por debilidad y la vida del rival baja en ambas](docs/media/ataque-dos-pantallas.gif)

**Java 21 · Spring Boot 3.3 · Angular 21 · WebSocket (STOMP) · PostgreSQL 16 · Redis 7 · Docker**

> **In short:** a real-time online trading card game built by a team of six students (UTN FRC, Argentina, 2026).
> I wrote most of the rules engine, the bots, the game board and the matchmaking.
> Run it locally with one command: `./start-demo.sh`. The rest of this page is in Spanish.

## Mi parte

Soy [Franco Brizzio](https://github.com/Brf93). El juego lo hicimos entre seis; yo trabajé sobre todo en la partida, de punta a punta:

| Área | Qué hice | Por dónde empezar a leer |
|---|---|---|
| Motor de reglas | Estados del turno, resolución de ataques, efectos de cartas y condiciones de victoria | [`GameEngine`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/GameEngine.java), [`AttackPipeline`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/pipeline/AttackPipeline.java) |
| Bots | Tres dificultades, cada una con su estrategia | [`BotStrategyRouter`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/BotStrategyRouter.java), [`HardTacticalPlanner`](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/bot/HardTacticalPlanner.java) |
| Tablero | Arrastrar cartas, animaciones, sonido y versión para celular | [`game-board`](FE/src/app/features/game/game-board), [`event-sequencer`](FE/src/app/features/game/services/event-sequencer.service.ts) |
| Modos de juego | Contra el bot, sala privada con código y cola clasificatoria | [`lobby`](FE/src/app/features/lobby), [`MatchmakingService`](BE/src/main/java/ar/edu/utn/frc/tup/piii/lobby/service/MatchmakingService.java) |

## Cómo se resuelve un ataque

El navegador nunca decide nada: pide la jugada y dibuja lo que el servidor responde.

```mermaid
sequenceDiagram
    participant A as Jugador A
    participant S as Motor (servidor)
    participant B as Jugador B
    A->>S: atacar (REST)
    S->>S: bloquea la partida (Redis)
    S->>S: valida el turno y la energía
    S->>S: daño base → debilidad → resistencia → efectos → KO
    par a los dos a la vez
        S-->>A: eventos y estado nuevo (WebSocket)
    and
        S-->>B: eventos y estado nuevo (WebSocket)
    end
    S->>S: guarda la partida y la libera
```

| Problema | Cómo lo resolvimos |
|---|---|
| Las reglas de un ataque son muchas y el orden importa | Una cadena de [11 pasos](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/pipeline/handlers) en orden fijo; cada paso se prueba por separado |
| Cada fase del turno permite cosas distintas | Una [clase por fase](BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/state): la que está activa acepta o rechaza la jugada |
| Dos jugadas al mismo tiempo sobre la misma partida | Un bloqueo por partida en Redis: la segunda espera a que termine la primera |
| El bot difícil no puede hacer trampa | Solo elige entre jugadas que ya son legales, y les pone puntaje: ganar vale más que un KO, y un KO más que hacer daño |
| Los eventos llegan juntos, pero hay que verlos de a uno | El tablero los pone en [fila](FE/src/app/features/game/services/event-sequencer.service.ts) y anima cada uno en orden |
| Emparejar rápido sin que sea injusto | Se busca un rival a ±100 puntos y el margen crece hasta ±300 mientras se espera |

## El juego

| KO y carta de premio | Sala privada |
|---|---|
| ![El ataque hace 120 de daño, el rival queda KO y el jugador toma una carta de premio](docs/media/ko-y-premio.gif) | ![Un jugador crea la sala, el otro entra con el código y empieza la partida](docs/media/sala-privada.gif) |
| **Armado de mazos** | **Colección con efecto holográfico** |
| ![Se filtran cartas de fuego, se agregan al mazo y se completa solo](docs/media/armar-mazo.gif) | ![Se filtra la colección y se abre la carta Xerneas-EX](docs/media/coleccion.gif) |

Videos cortos: [clasificatoria](docs/videos/clasificatoria.mp4) · [sala privada](docs/videos/sala-privada.mp4) · [tienda y sobres](docs/videos/tienda.mp4) · [colección](docs/videos/coleccion.mp4) · [mazos](docs/videos/mazos.mp4) · [ranking](docs/videos/ranking.mp4) · [perfil](docs/videos/perfil.mp4) · [amigos y chat](docs/videos/amigos.mp4)

Los jugadores y resultados que se ven son datos de prueba.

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

Para jugar de a dos en la misma máquina, abrí una ventana normal y otra de incógnito. Para jugar con alguien de tu red, poné `BIND_ADDR=0.0.0.0` en el `.env`.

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

## Arquitectura

```mermaid
flowchart LR
    N[Navegador<br/>Angular] -->|HTTP y WebSocket| G[Nginx]
    G --> A[API<br/>Spring Boot]
    A --> P[(PostgreSQL<br/>partidas, cartas, usuarios)]
    A --> R[(Redis<br/>cola, bloqueos, presencia)]
    A --> M[(MinIO<br/>imágenes)]
    A -.-> O[Prometheus, Grafana y Tempo]
```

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

Trabajo práctico de Programación III, Tecnicatura Universitaria en Programación, UTN FRC, 2026. El historial conserva los commits de cada uno.

[Facundo Soria](https://github.com/facundosoria) · [Franco Brizzio](https://github.com/Brf93) · [Gonzalo Fernández](https://github.com/421498-1w1-Fernandez-Gonzalo) · [Joaquín Zambrano](https://github.com/zamjoaco) · [Nicolás Castelli](https://github.com/412432-Castelli-Nicolas-Francisco) · [Rafael Castro](https://github.com/Rafacastro421272)

La documentación de la entrega está en [docs/](docs/INDICE.md): reglas del juego, contratos de la API, planificación y despliegue.

---

Proyecto educativo hecho por fans, sin fines comerciales y sin relación con Nintendo, Game Freak ni The Pokémon Company. Las marcas y las ilustraciones pertenecen a sus dueños. Datos e imágenes de cartas: [pokemontcg.io](https://pokemontcg.io), set XY1. Música y efectos: Epidemic Sound.
