# Servidores y resource packs: plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** todas las carpetas sincronizadas tienen los mismos servidores y los mismos resource packs, y la aplicación permite gestionarlos.

**Architecture:** `core` compara tres listas: la de la carpeta, la común y la última que recibió esa carpeta. Así distingue lo que se ha añadido en un sitio de lo que se ha borrado en otro. La aplicación sincroniza las carpetas con el juego cerrado; el mod lo hace con el juego abierto. Los packs se comparten con enlaces duros, como las capturas.

**Tech Stack:** Java 17 en `core`, Java 25 y JavaFX en `app`, Fabric 26.3 en `mod`. Sin dependencias nuevas.

**Spec:** `docs/superpowers/specs/2026-12-26-blizzard-hub-design.md` (Servidores, Resource packs, Carpeta de Blizzard, Enlaces) y `docs/superpowers/specs/2026-12-26-folders-design.md`.

## Qué verá el usuario

```text
Servidores                         [Eliminados]  [Agregar servidor]
 ▣  Hypixel            mc.hypixel.net          ↑ ↓  Editar  Eliminar
 ▣  Mi servidor        play.ejemplo.com        ↑ ↓  Editar  Eliminar

Packs                              [Eliminados]  [Agregar pack]
 ▣  Faithful 32x.zip   12 MB   Activo en PvP, Survival     Eliminar
 ▣  Bare Bones.zip      4 MB   No está activo              Eliminar
```

Dentro de Minecraft no hay nada nuevo que tocar. La lista llega al entrar en Multijugador, y un pack nuevo aparece en la pantalla de packs aunque ya esté abierta.

## Lo comprobado antes de escribirlo

Con Minecraft 26.3 abierto de verdad:

- Acepta los packs con enlace duro y rechaza los simbólicos.
- Con la pantalla de packs abierta, un pack que llega o se va se nota en un par de segundos.
- Un `servers.dat` estropeado cuenta como lista vacía, y el siguiente guardado lo sobrescribe. Sin cuidado, eso borraría los servidores de todas las carpetas.

En el código de 1.8.9 a 1.21.1: `hidden` (servidores de Conexión directa) existe desde 1.19. Las versiones anteriores no lo conocen y mostrarían esos servidores.

## Decisiones

**Las dos cosas**

- **El interruptor de cada carpeta vale también para esto.** Apagada, ni envía ni recibe. Al encenderla otra vez se suma lo que tenga, igual que al agregarla: nada se borra.
- **Al agregar una carpeta se suman sus servidores y packs a los de todas**, incluidos los que trajera un modpack. Si las dos listas tienen el mismo servidor, vale lo que diga la común.
- **Eliminar vale para todas las carpetas.** Lo eliminado se guarda 30 días en Blizzard y se recupera desde **Eliminados**.
- **Quitar una carpeta** la deja con los servidores y packs que tuviera en ese momento.

**Servidores**

- Se comparten nombre, dirección, orden y si se acepta su resource pack. El icono solo se copia cuando el servidor llega nuevo, y haber aceptado un código de conducta es de cada carpeta.
- Los de **Conexión directa** no se comparten.
- Dos cambios distintos sobre el mismo servidor: gana el último en llegar. Si uno lo edita y otro lo elimina, se queda.
- **Si a una carpeta le falta más de un servidor de golpe, no se toma por un borrado** y vuelven. Minecraft solo borra de uno en uno; lo otro es una actualización de modpack o un archivo perdido. No se aplica al mod, que ve cada borrado.
- **Con el juego abierto y sin el mod** (otras versiones), Blizzard recoge sus cambios pero no toca su archivo hasta que se cierre.

**Packs**

- **Solo los `.zip`.** Los que son una carpeta sin comprimir se quedan donde están. El diseño decía todos, pero no se pueden enlazar enteros, y suelen ser packs que alguien está editando.
- **Se enlaza cada pack y no la carpeta entera.** La carpeta del usuario sigue siendo suya y borrarla no arrastra a las demás. En el mismo disco no ocupan más; en otro disco se copian.
- **Mismo contenido:** se guarda una vez. Si tenía otro nombre, se le pone el común y se corrige en las opciones de su carpeta.
- **Mismo nombre, distinto contenido:** el segundo pasa a llamarse `Nombre (2).zip`, también en sus opciones. Pero si la carpeta ya tenía el común y lo cambia, es una actualización y llega a todas; el anterior va a Eliminados.
- **Con el juego abierto solo llegan packs nuevos.** Cambiar, renombrar o eliminar espera a que se cierre.
- **Si una carpeta que tenía más de un pack se queda sin ninguno**, no se toma por un borrado y vuelven.
- Qué packs están activos y en qué orden lo sigue decidiendo cada carpeta dentro del juego.

## Global Constraints

- Versión `1.9.0+26.3`.
- Ningún servidor ni pack se pierde: antes de quitarlo de una carpeta ya está en Eliminados. Antes de escribir por primera vez el `servers.dat` de una carpeta se guarda en `backups/servers/`.
- Lo que Blizzard no entiende de un servidor (campos de otras versiones o mods) se conserva en su carpeta.
- Un fallo aquí no impide arrancar el juego, abrir Multijugador ni cargar opciones, y un fallo en una carpeta no afecta a las demás. Se dice en su fila.
- Leer, copiar y calcular huellas se hace fuera del hilo de la ventana y del juego, y sin el bloqueo de Blizzard tomado. La única excepción es la lista de servidores al abrir Multijugador, que son pocos KB.
- La aplicación sigue con 256 MB de memoria: un pack nunca se lee entero en ella.
- Español (de usted) e inglés.

## Review Focus

1. **`servers.dat` que falta, vacío, cortado o de otro programa:** no borra nada en las demás y vuelve a quedar completo. (Task 1)
2. **Dos juegos abiertos a la vez** con Multijugador abierto, uno añade y el otro ordena o elimina: están los cambios de los dos. (Tasks 1 y 2)
3. **Pack en uso en Windows:** eliminarlo o cambiarlo no falla ni se queda a medias; termina al cerrar el juego. (Tasks 4 y 7)
4. **Pack a medio descargar o copiar:** no llega a ninguna carpeta hasta que está completo. (Task 4)
5. **Pack activo que cambia de nombre:** sigue activo y en el mismo orden, también en versiones que guardan el nombre sin `file/`. (Task 4)

## Tareas

### Task 1: Una sola lista de servidores

**Files:**
- Create en `core/src/main/java/dev/blizzard/hub/`: `Nbt.java`, `Server.java`, `ServerFile.java`, `ServerMerge.java`, `Servers.java`
- Modify: `HubFolder.java`
- Test: `NbtTest.java`, `ServerMergeTest.java`, `ServersTest.java`

**Interfaces:**
- Consumes: `HubFolder.locked`, `HubFolder.write`, `InstanceRecord`.
- Produces:
  - `record Server(String name, String address, Boolean acceptsPack, byte[] icon)`; `acceptsPack` es `null` si pregunta.
  - `ServerMerge.merge(List<Server> last, List<Server> local, List<Server> common) → List<Server>`
  - `Servers(HubFolder)`: `List<Server> sync(InstanceRecord, boolean open)` combina la carpeta con la común, escribe el resultado en la carpeta si no está abierta y devuelve lo que la carpeta tiene; `void send(InstanceRecord, List<Server> last)` envía lo que acaba de guardar el juego, sin tocar la carpeta; `void forget(InstanceRecord)`; `list()`, `add(Server)`, `edit(int, Server)`, `move(int from, int to)`, `delete(int)`, `deleted()`, `restore(Server)`, `emptyTrash(Instant before)`

**Archivos:** `servers/servers.dat` (lista común, con el formato de Minecraft), `servers/<id>.dat` (la última lista que se sabe que tiene cada carpeta) y `servers/deleted.dat`.

**La regla que evita perder servidores:** `<id>.dat` es siempre lo que la carpeta tiene en su archivo, no lo que tiene la común. Tras enviar, se guarda lo enviado. Así un servidor que esa carpeta aún no ha recibido no parece borrado por ella.

Dos servidores son el mismo si coincide la dirección sin mayúsculas, sin espacios alrededor y sin `:25565`. Si se repite, el primero va con el primero, el segundo con el segundo.

- [ ] **Step 1: Pruebas que fallan.**

| Prueba | Comprueba |
|---|---|
| `NbtTest.keepsWhatItDoesNotKnow` | un archivo real de 26.3 con campos añadidos de cada tipo → leer y escribir da los mismos bytes |
| `NbtTest.refusesDamagedFiles` | cortado en cada byte, texto, 512 niveles, longitudes negativas o enormes → `IOException`, sin agotar la memoria |
| `ServerMergeTest.table` | cada caso de Decisiones: añadir en los dos, eliminar en uno, editar en uno, editar en los dos (gana local), editar y eliminar (se queda), cambiar la dirección, repetidos |
| `ServerMergeTest.keepsTheOrder` | ordenar en local → su orden; lo que solo tiene la común queda detrás de su anterior; un servidor nuevo, detrás del suyo |
| `ServerMergeTest.isTheSameTheSecondTime` | con listas al azar (semilla fija, 10 000): repetir no cambia nada, y nada que esté solo en un lado desaparece sin estar en `last` |
| `ServersTest.joinsTheLists` | dos carpetas con A,B y B,C → A,B,C en las dos |
| `ServersTest.missingOrDamagedIsNotDeleted` | sin archivo, de 0 bytes, cortado → la común no cambia y la carpeta la recupera; el estropeado queda en `backups/servers/` |
| `ServersTest.manyAtOnceComeBack` | faltan 2 de 5 → vuelven; falta 1 → se elimina en todas y está en `deleted()` |
| `ServersTest.twoOpenGames` | A y B sincronizan; A envía uno nuevo; B, que no lo ha visto, envía otro orden y luego un borrado → el de A sigue |
| `ServersTest.keepsWhatIsOfEachFolder` | ocultos, `acceptedCodeOfConduct`, icono y campos desconocidos de cada carpeta intactos; un oculto que llega como compartido deja de estar oculto |
| `ServersTest.keepsWhatArrivedWhileClosed` | la carpeta gana un servidor con Blizzard cerrado → `sync` lo lleva a la común y sigue en la carpeta |
| `ServersTest.onlyWritesWhenItChanges` | fecha del archivo igual si no hay nada nuevo; con `open` nunca se escribe |
| `ServersTest.turningItOnAgainDeletesNothing` | `forget`, cambios en los dos lados, `sync` → la suma |

- [ ] **Step 2:** `./gradlew :core:test --configure-on-demand` → fallan por no existir las clases.
- [ ] **Step 3: Implementar.** NBT sin comprimir, con `readUTF`. La carpeta se lee, se combina y se escribe con el bloqueo tomado: son archivos pequeños, y así no se cuela otro cambio en medio.
- [ ] **Step 4:** el mismo comando → `BUILD SUCCESSFUL`. **Step 5:** commit `Keep one server list for every folder`.

### Task 2: Servidores en vivo

**Files:**
- Create: `mod/src/main/java/dev/blizzard/mixin/ServerListMixin.java`, `mod/src/main/java/dev/blizzard/options/ServerSync.java`
- Modify: `blizzard.mixins.json`, `app/.../FoldersModel.java`
- Test: `mod/src/gametest/java/dev/blizzard/test/ServerSyncTest.java`, `FoldersModelTest.java`

**Interfaces:**
- Consumes: `Servers.sync/send/forget`.
- Produces: `ServerSync.load(): List<Server>`, `ServerSync.saved(List<Server> loaded)`; `FoldersModel.synchronize()` sincroniza también los servidores.

- [ ] **Step 1: Pruebas que fallan.** En el juego real, con otra carpeta escrita a mano: su servidor aparece al abrir Multijugador; añadir, editar, mover y eliminar con los botones del juego llega a la lista común; uno añadido fuera con la pantalla abierta sobrevive a mover otro, y se ve tras **Actualizar**; Conexión directa no se comparte; con la carpeta de Blizzard sin permisos, Multijugador abre con la lista de siempre. En `FoldersModelTest`: cerrada, envía y recibe; abierta, envía y no escribe; apagada, nada; un fallo sale en su fila y las demás siguen.
- [ ] **Step 2:** fallan. **Step 3: Implementar.** `ServerList.load` llama a `sync(…, false)` antes de leer, y `ServerList.save` a `send` después de escribir; a veces en un hilo que no es el del juego. Cada objeto `ServerList` recuerda la lista que él leyó y la pasa como `last`, porque una pantalla abierta desde hace rato puede guardar una lista antigua.
- [ ] **Step 4:** pasan. **Step 5:** commit `Share the servers while playing`.

### Task 3: Sección Servidores

**Files:**
- Create: `app/.../ServersModel.java`, `app/.../ui/ServersView.java`, `ServerDialog.java`, `DeletedDialog.java`
- Modify: `MainView.java`, `texts*.properties`, `blizzard.css`
- Test: `ServersViewTest.java`, `MainViewTest.java`

**Interfaces:**
- Consumes: `Servers`.
- Produces: `DeletedDialog(Texts, List<Item>, Consumer<Item> restore)`, con `Item(String name, String detail, Object value)`; lo usa la Task 6.

- [ ] **Step 1: Pruebas que fallan:** `addsEditsMovesAndDeletes` (con ratón y con teclado: Intro edita, Alt+↑/↓ mueve, Supr elimina); `undoesAndRestores` (**Deshacer** lo devuelve a su sitio; desde Eliminados, al final); `refusesAnEmptyAddress` y avisa si ya está; `showsNamesAsTheyAre` (códigos `§` sin mostrar, nombres largos cortados con su texto completo al pasar el ratón); `keepsTheSelection` al llegar cambios del juego; `survivesDamagedIcons`; `saysWhenThereAreNone`.
- [ ] **Step 2:** fallan. **Step 3: Implementar.** Si la lista cambia mientras se edita, el cambio se aplica al mismo servidor y no a la misma posición. **Step 4:** pasan; mirar capturas en español e inglés. **Step 5:** commit `Add the servers section`.

### Task 4: Los mismos packs en todas las carpetas

**Files:**
- Create en `core/src/main/java/dev/blizzard/hub/`: `Pack.java`, `Packs.java`, `PackNames.java`
- Modify: `HubFolder.java`; `Screenshots.java` (enlazar o copiar y nombre libre pasan a `Transfers.java`, para usarlos en los dos)
- Test: `PacksTest.java`, `PackNamesTest.java`

**Interfaces:**
- Consumes: `HubFolder.locked`, `InstanceRecord`.
- Produces:
  - `record Pack(String name, Path file, long size)`
  - `Packs(HubFolder)`: `boolean sync(InstanceRecord, boolean open)`, que atiende como mucho 20 packs y devuelve si quedan más; `forget(InstanceRecord)`; `list()`, `add(Path zip)`, `delete(Pack)`, `deleted()`, `restore(...)`, `emptyTrash(Instant before)`
  - `PackNames.active(Path options) → List<String>`; `PackNames.rename(Path options, String from, String to)`

**Archivos:** `resourcepacks/<nombre>.zip`, `resourcepacks/.blizzard.json` (nombre, tamaño, fecha y SHA-256 de cada uno, los eliminados y lo último visto en cada carpeta) y `trash/resourcepacks/`.

| En la carpeta | En la común | Qué pasa |
|---|---|---|
| nuevo | no está | pasa a la común |
| nuevo | mismo contenido, otro nombre | toma el nombre común * |
| nuevo o cambiado | otro contenido que esta carpeta no ha visto | `Nombre (2).zip` * |
| cambiado | el que esta carpeta tenía | actualización; el anterior, a Eliminados |
| falta, y lo tenía | igual | a Eliminados |
| falta, y lo tenía | cambiado | recibe el nuevo |
| falta, y no lo tenía | está | lo recibe |
| igual que la última vez | cambiado, eliminado o con otro nombre | se cambia, se quita o se renombra * |

\* Solo con el juego cerrado.

Si la carpeta renombra un pack, se renombra en la común y en las demás; no es un borrado. Un pack repetido con otro nombre en la misma carpeta se queda ahí y no se comparte.

- [ ] **Step 1: Pruebas que fallan.** Una por fila de la tabla, con el juego abierto y cerrado, y además:

| Prueba | Comprueba |
|---|---|
| `takesNoSpaceOnTheSameDisk` / `copiesWhenItCannotLink` | `Files.isSameFile`; mismo contenido si no hay enlaces |
| `waitsUntilItIsComplete` | zip cortado → no se recoge; al completarlo, sí |
| `ignoresWhatIsNotAPack` | zip sin `pack.mcmeta` en su raíz, `.rar`, carpetas, `.crdownload` → intactos y sin compartir |
| `anEmptyFolderIsNotDeleted` | sin carpeta o vacía, tenía 3 → vuelven; tenía 3 y quedan 2 → el tercero, a Eliminados |
| `finishesLaterWhatIsInUse` | un borrado que falla por estar en uso → ya no está en `list()`, no vuelve a repartirse y termina en otra llamada |
| `leavesNothingHalfDone` | copia que falla a mitad (disco lleno) → ningún archivo nuevo y se reintenta |
| `doesNotReadThemAgain` | sin cambios, una segunda llamada no abre ningún zip |
| `aSharedFolderCountsOnce` | dos carpetas cuyo `resourcepacks` es el mismo → ni duplicados ni borrados |
| `PackNamesTest` | `["vanilla","file/A.zip"]` y `["A.zip"]`; comillas, `\u0027` y acentos; `incompatibleResourcePacks`; el orden, las demás líneas y la codificación, iguales; no cuenta como opciones sin guardar |

- [ ] **Step 2:** fallan. **Step 3: Implementar.** Está completo si se abre como zip. La huella y las copias se hacen sin el bloqueo; con él se comprueba que nada ha cambiado y se pone el nombre final. Los eliminados se apuntan antes de mover el archivo: en Windows, un pack abierto por cualquier juego puede no dejarse mover en ninguna carpeta.
- [ ] **Step 4:** pasan. **Step 5:** commit `Share the resource packs of every folder`.

### Task 5: Packs en vivo

**Files:**
- Modify: `FoldersModel.java` (`collectScreenshots()` pasa a `bringFiles()`), `MainView.java`; `mod/.../ScreenshotWatch.java` pasa a `FileWatch.java`
- Test: `FoldersModelTest.java`, `PendingLoadsTest.java`

**Interfaces:**
- Consumes: `Packs.sync/forget`.

- [ ] **Step 1: Pruebas que fallan.** En el juego real: un zip puesto en otra carpeta aparece en la pantalla de packs ya abierta, y uno arrastrado al juego llega a la común; eliminarlo fuera no lo quita del juego abierto. En `FoldersModelTest`: apagada, nada; con un pack de 200 MB en otro disco, `synchronize()` no espera; un fallo sale en su fila.
- [ ] **Step 2:** fallan. **Step 3: Implementar** en los hilos que ya traen las capturas; el mod llama siempre con `open = true`. **Step 4:** pasan. **Step 5:** commit `Bring new packs while playing`.

### Task 6: Sección Packs

**Files:**
- Create: `app/.../PacksModel.java`, `app/.../ui/PacksView.java`
- Modify: `Thumbnails.java` (también `pack.png` de un zip), `MainView.java`, `texts*.properties`, `blizzard.css`
- Test: `PacksViewTest.java`, `MainViewTest.java`

**Interfaces:**
- Consumes: `Packs`, `PackNames.active`, `DeletedDialog`, `FileExplorer.show`.

- [ ] **Step 1: Pruebas que fallan:** `listsThemWithTheirPicture` (sin `pack.png`, dañado o de 8000×8000 → imagen genérica); `saysWhereItIsActive`; `addsByDroppingOrChoosing` (varios a la vez; uno que no es un pack lo dice y no impide los demás); `warnsBeforeDeletingAnActiveOne` (dice en qué carpetas) y **Deshacer** lo devuelve; `restoresADeletedOne`; `showsItInTheFolder`; `keepsWorkingWhileItCopies`.
- [ ] **Step 2:** fallan. **Step 3: Implementar.** **Step 4:** pasan; mirar capturas en español e inglés. **Step 5:** commit `Add the packs section`.

### Task 7: Windows y entrega

**Files:**
- Modify: `InstallerTest.java`, `README.md`, `gradle.properties`, los dos diseños (lo indicado en Decisiones)
- Create: `core/src/test/java/dev/blizzard/hub/PacksInUseTest.java` (solo Windows)

- [ ] **Step 1:** `PacksInUseTest`, lo primero de esta tarea: con el pack abierto como lo abre Minecraft (`ZipFile`) por el nombre de otra carpeta, eliminarlo, cambiarlo y renombrarlo → `list()` ya lo refleja, el juego lo sigue leyendo y al cerrarlo todo termina solo.
- [ ] **Step 2:** `InstallerTest`: con dos carpetas y una abierta, un servidor y un pack de la cerrada llegan a donde deben, son el mismo archivo en disco, y tras desinstalar siguen en las dos.
- [ ] **Step 3:** `./gradlew build`, pruebas en el juego real y workflow de Windows → todo pasa.
- [ ] **Step 4:** revisión independiente de toda la rama desde el primer commit de este plan, una ronda de correcciones con su prueba, y entrega del instalador.

## Fuera de este plan

- Activar u ordenar packs desde la aplicación, o descargarlos de Internet.
- Packs sin comprimir, shaders, datapacks y los packs que envían los servidores.
- Ver desde la aplicación si un servidor está encendido o cuántos jugadores tiene.
- Mundos, que son la siguiente fase.
