# Capturas: plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** cada captura que se haga en una carpeta sincronizada aparece en Blizzard en pocos segundos, y la aplicación permite verlas, copiarlas y borrarlas.

**Architecture:** `core` recoge las capturas nuevas de una carpeta con un enlace duro o, si no se puede, una copia. Lo llaman la aplicación, que siempre está junto al reloj, y el mod, para cuando la aplicación esté cerrada. La sección Capturas solo lee la carpeta de Blizzard.

**Tech Stack:** Java 17 en `core`, Java 25 y JavaFX en `app`, Fabric 26.3 en `mod`. Sin dependencias nuevas.

**Spec:** `docs/superpowers/specs/2026-12-26-blizzard-hub-design.md` (Capturas, Carpeta de Blizzard, Enlaces) y `docs/superpowers/specs/2026-12-26-folders-design.md`.

## Qué verá el usuario

```text
Capturas                                    [Todas las carpetas ▾]
 ┌────────┐ ┌────────┐ ┌────────┐ ┌────────┐
 │        │ │        │ │        │ │        │
 └────────┘ └────────┘ └────────┘ └────────┘
 PvP        PvP        Survival   Survival
 hoy 15:01  hoy 14:32  ayer 21:10 24/12 18:05
```

Al pulsar una se ve grande, con las flechas para pasar a la siguiente y tres botones: **Copiar**, **Mostrar en la carpeta** y **Eliminar**, que se puede deshacer.

## Decisiones

Lo que el diseño no decía o ha cambiado desde entonces:

- **En vivo también sin el mod.** El diseño decía «al cerrar el juego»; ahora la aplicación está siempre abierta y no hace falta esperar.
- **El interruptor de cada carpeta vale también para sus capturas.** Apagada, no se recogen; al encenderla llegan las que falten.
- **Las capturas que ya existían también se recogen** al agregar una carpeta. En el mismo disco no ocupan espacio. En otro disco se copian y sí ocupan.
- **Borrar en Blizzard no borra el original**, y al revés tampoco. Una captura borrada en Blizzard no vuelve. Se queda 30 días en la papelera de Blizzard y después se elimina.
- **Quitar una carpeta** conserva en Blizzard las capturas ya recogidas.
- Con enlace duro, **editar** el original sin cambiarle el nombre cambia también el de Blizzard, porque es el mismo archivo.

## Global Constraints

- Versión `1.8.0+26.3`.
- Nunca se modifica, mueve ni borra nada dentro de la carpeta `screenshots` del usuario.
- Un fallo con las capturas no impide cargar las opciones ni arrancar el juego, y un fallo en una carpeta no afecta a las demás.
- Los archivos se leen y escriben fuera del hilo de la ventana. Ninguna copia se hace con el bloqueo de Blizzard tomado, porque a los 5 segundos los demás programas se rinden.
- La aplicación sigue con 256 MB de memoria.
- Español (de usted) e inglés.

## Review Focus

1. **Captura a medio escribir:** Minecraft la escribe directamente con su nombre final. No aparece hasta que está completa. (Task 1)
2. **Carpeta con miles de capturas** al agregarla: la ventana responde, y las opciones se cargan sin esperar a que termine. (Tasks 1 y 2)
3. **Borrada en Blizzard:** no vuelve tras reiniciar, ni al quitar y agregar la carpeta. (Task 1)
4. **Otro disco, disco lleno o sin permiso:** se copia; si no cabe, no queda un archivo a medias, se dice y se reintenta. (Tasks 1 y 2)
5. **Varias instancias con la misma carpeta de capturas** (enlazada), o con el mismo nombre de instancia o de archivo: ni duplicados ni una encima de otra. (Task 1)

## Tareas

### Task 1: Recoger las capturas

**Files:**
- Create: `core/src/main/java/dev/blizzard/hub/Screenshot.java`, `core/src/main/java/dev/blizzard/hub/Screenshots.java`
- Modify: `core/src/main/java/dev/blizzard/hub/HubFolder.java` (`screenshots()`, `deletedScreenshots()`)
- Test: `core/src/test/java/dev/blizzard/hub/ScreenshotsTest.java`

**Interfaces:**
- Consumes: `Instances.list()`, `HubFolder.locked`, `HubFolder.write`.
- Produces:
  - `record Screenshot(Path file, String instanceId, String instanceName, Instant time)`
  - `Screenshots(HubFolder hub)`; `boolean collect(InstanceRecord instance) throws IOException`, que recoge como mucho 50 y devuelve si quedan más; `List<Screenshot> list()`, de la más reciente a la más antigua; `void delete(Screenshot)`; `void restore(Screenshot)`; `void emptyTrash(Instant before)`

**Archivos en la carpeta de Blizzard:**

```text
screenshots/PvP/2026-12-26_15.01.02.png
screenshots/PvP/.blizzard.json      {"id": "<instancia>", "name": "PvP", "seen": ["2026-12-26_15.01.02.png|2070528"]}
trash/screenshots/PvP/…
```

La carpeta se busca por `id`; su nombre es el de la instancia sin los caracteres que Windows no admite, con ` (2)` si ya es de otra. `seen` guarda nombre y tamaño de lo ya recogido, y olvida lo que ya no está en la carpeta del juego.

- [ ] **Step 1: Pruebas que fallan**, en `ScreenshotsTest`:

| Prueba | Comprueba |
|---|---|
| `collectsEachScreenshotOnce` | dos PNG → `list()` tiene 2, el más reciente primero, con el nombre de la instancia; otra llamada no añade nada |
| `waitsUntilItIsComplete` | PNG sin su final (`IEND`) → `list()` vacía; al completarlo aparece con el contenido entero |
| `ignoresOtherFiles` | `.txt`, `.png.tmp`, un `.png` vacío y una subcarpeta → `list()` vacía |
| `takesNoSpaceOnTheSameDisk` | `Files.isSameFile(original, copia)` |
| `copiesWhenItCannotLink` | con un enlazador que lanza `UnsupportedOperationException`: mismo contenido y misma fecha |
| `leavesNothingHalfDone` | con un copiador que falla a mitad: `IOException`, ningún archivo nuevo en `screenshots/`, y la siguiente llamada lo recoge |
| `deletingOneDoesNotDeleteTheOther` | en los dos sentidos |
| `aDeletedOneDoesNotComeBack` | tras `delete`, `collect` no la trae; tampoco con un `Screenshots` nuevo ni después de `Instances.remove` y `connect`; `restore` la devuelve |
| `keepsBothWithTheSameName` | el original se sustituye por otro de distinto tamaño → 2 capturas, la segunda con ` (2)` |
| `separatesInstancesWithTheSameName` | dos instancias «PvP» → carpetas `PvP` y `PvP (2)`, cada una con las suyas |
| `aSharedFolderCountsOnce` | `screenshots` de una instancia enlazada a la de otra → solo la recoge la primera de `Instances.list()` |
| `doesAFewAtATime` | 120 capturas → `true`, `true`, `false`, y 120 en la lista |
| `emptiesTheTrash` | solo elimina lo borrado antes de la fecha indicada |

- [ ] **Step 2:** `./gradlew :core:test --configure-on-demand` → fallan por no existir `Screenshots`.
- [ ] **Step 3: Implementar.** Una captura está completa si sus últimos 12 bytes son `00 00 00 00 49 45 4E 44 AE 42 60 82`. Se enlaza o copia a un temporal fuera del bloqueo; con el bloqueo se comprueba `seen`, se pone el nombre final y se escribe `.blizzard.json`. La fecha de borrado es la de modificación de un archivo de datos junto al borrado, no la de la imagen.
- [ ] **Step 4:** el mismo comando → `BUILD SUCCESSFUL`.
- [ ] **Step 5:** commit `Collect the screenshots of every instance`.

### Task 2: En vivo, con la aplicación y con el mod

**Files:**
- Modify: `app/src/main/java/dev/blizzard/app/FoldersModel.java`, `app/src/main/java/dev/blizzard/app/ui/MainView.java`, `mod/src/main/java/dev/blizzard/options/PendingLoads.java`, `mod/src/main/java/dev/blizzard/options/OptionsHub.java`
- Create: `mod/src/main/java/dev/blizzard/options/ScreenshotWatch.java`
- Test: `FoldersModelTest`, `mod/src/gametest/java/dev/blizzard/test/PendingLoadsTest.java`

**Interfaces:**
- Consumes: `Screenshots.collect`.
- Produces: `FoldersModel.collectScreenshots() → boolean` (si quedan más), que `MainView.synchronize()` ejecuta después de `synchronize()` como otro trabajo de `FileWork`, para que los clics pasen por delante.

- [ ] **Step 1: Pruebas que fallan** en `FoldersModelTest`: `collectsScreenshotsWithTheGameOpen`; `doesNotCollectFromAFolderThatIsOff`, que las recoge al encenderla; `aFailureWithScreenshotsDoesNotStopTheOptions`: con `screenshots/` de Blizzard ocupada por un archivo, las opciones se cargan igual, `Row.error()` lo dice y se vacía al arreglarlo.
- [ ] **Step 2:** `./gradlew :app:test --configure-on-demand` → fallan las tres.
- [ ] **Step 3: Implementar.** Cada 2 s con la ventana abierta y cada 10 s sin ella, como el resto. La papelera se vacía una vez por arranque.
- [ ] **Step 4: Prueba en el juego:** con la aplicación cerrada, una captura hecha en el cliente real aparece en `screenshots/` en menos de 10 s, y con `loadOnStart` apagado no aparece. Se ve fallar, se implementa `ScreenshotWatch` en el hilo que ya busca cargas pendientes, y pasa.
- [ ] **Step 5:** commit `Collect screenshots while playing`.

### Task 3: Sección Capturas

**Files:**
- Create: `app/src/main/java/dev/blizzard/app/ScreenshotsModel.java`, `app/src/main/java/dev/blizzard/app/ui/ScreenshotsView.java`, `ScreenshotGrid.java`, `Thumbnails.java`
- Modify: `MainView.java`, `App.java`, `texts*.properties`, `blizzard.css`
- Test: `app/src/test/java/dev/blizzard/app/ui/ScreenshotsViewTest.java`

**Interfaces:**
- Consumes: `Screenshots.list/delete/restore`.
- Produces: `ScreenshotsModel(HubFolder)`; `ScreenshotsView(ScreenshotsModel, Texts, FileWork)` con `Future<?> refresh()`; `Thumbnails.load(Path, Consumer<Image>)`, con un hilo propio y las últimas 200 en memoria.

- [ ] **Step 1: Pruebas que fallan**, en la ventana real:

| Prueba | Comprueba |
|---|---|
| `showsTheLatestFirst` | orden, nombre de la carpeta y fecha, en español y en inglés |
| `aNewOneAppearsWithoutMovingTheList` | con la lista desplazada, `refresh()` conserva la posición y la selección |
| `showsOneFolder` | el filtro deja solo las de esa carpeta, también si ya se quitó de la lista |
| `onlyLoadsWhatIsOnTheScreen` | con 2.000 capturas se crean menos de 60 miniaturas |
| `aDamagedOneDoesNotStopTheOthers` | PNG con final correcto y contenido roto → hueco con su nombre; las demás se ven |
| `saysThatThereAreNone` | texto de la sección vacía |

- [ ] **Step 2:** `./gradlew :app:test --configure-on-demand` → fallan.
- [ ] **Step 3: Implementar** la cuadrícula con un `ListView` de filas, que solo crea las visibles. Miniaturas de 240 × 135 en segundo plano: medido con 256 MB, 52–77 ms cada una en 1080p y 188–194 ms en 4K, así que no hace falta guardarlas en disco.
- [ ] **Step 4:** pasan, y se miran las imágenes de `app/build/screenshots`.
- [ ] **Step 5:** commit `Show the screenshots in the app`.

### Task 4: Ver, copiar y borrar

**Files:**
- Create: `app/src/main/java/dev/blizzard/app/ui/ScreenshotViewer.java`
- Modify: `ScreenshotsView.java`, `texts*.properties`, `blizzard.css`
- Test: `ScreenshotsViewTest.java`

**Interfaces:**
- Consumes: lo anterior.
- Produces: `ScreenshotViewer(Texts, Actions)`, con `Actions {copy, showInFolder, delete, next, previous, close}`.

- [ ] **Step 1: Pruebas que fallan:** `opensOneAndMovesWithTheArrows` (Intro o clic abre, ← y → cambian, Esc cierra y deja el foco donde estaba); `copiesTheImageAndTheFile` (el portapapeles tiene las dos cosas, para pegar en un chat o en una carpeta); `deletesAndUndoes` (pasa a la siguiente, **Deshacer** la devuelve a su sitio, el original sigue en la carpeta del juego); `survivesOneThatIsGone` (borrada desde el Explorador: lo dice y sigue).
- [ ] **Step 2:** fallan. **Step 3: Implementar.** La imagen grande se carga al tamaño de la ventana, no al original. «Mostrar en la carpeta» usa `Desktop.browseFileDirectory` si el sistema lo admite y, si no, abre la carpeta.
- [ ] **Step 4:** pasan. **Step 5:** commit `View, copy and delete screenshots`.

### Task 5: Windows y entrega

**Files:**
- Modify: `app/src/test/java/dev/blizzard/app/InstallerTest.java`, `README.md`, `gradle.properties`, los dos diseños (lo indicado en Decisiones)

- [ ] **Step 1:** `InstallerTest`: con el programa instalado y el juego abierto, un PNG escrito en dos partes en `screenshots` de la carpeta aparece entero en Blizzard, es el mismo archivo en disco (`Files.isSameFile`), y sigue ahí tras desinstalar.
- [ ] **Step 2:** `./gradlew build`, pruebas en el cliente real y workflow de Windows → todo pasa.
- [ ] **Step 3:** revisión independiente de toda la rama desde el primer commit de este plan, una ronda de correcciones con su prueba, y entrega.

## Fuera de este plan

- Ver las capturas dentro de Minecraft, editarlas, subirlas a Internet o ponerles etiquetas.
- Vídeos y carpetas de otros mods de captura.
