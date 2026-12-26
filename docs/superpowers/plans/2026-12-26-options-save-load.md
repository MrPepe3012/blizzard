# Fase 1: SAVE, LOAD y carga al arrancar. Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Pulsar SAVE en una instancia con Fabric 26.3 y que las demás arranquen con esas opciones, con LOAD para volver a estados anteriores.

**Architecture:** El repositorio se divide en `core` (Java puro, sin Minecraft) y `mod`. `core` guarda los estados en la carpeta de Blizzard y los combina con el `options.txt` de cada instancia. El mod aplica el último SAVE antes de que Minecraft lea sus opciones y añade los botones y las dos pantallas.

**Tech Stack:** Java 25 (`core` compilado para 17), Gradle 9.8, Fabric Loom 1.18, Fabric API 0.161.0+26.3, Gson, JUnit 5.13.4, client gametests de Fabric.

**Spec:** `docs/superpowers/specs/2026-12-26-blizzard-hub-design.md`

## Global Constraints

- `core` no depende de Minecraft ni de Fabric. Solo usa Gson, que en el juego aporta Minecraft.
- Carpeta por defecto: `%APPDATA%\Blizzard` en Windows y `~/.local/share/blizzard` en Linux. `location.txt`, dentro de ella, puede indicar otra. La variable `BLIZZARD_HOME` tiene prioridad y es la que usan las pruebas.
- Cada archivo se escribe aparte y se sustituye de una vez. Un bloqueo evita dos escrituras simultáneas.
- No se aplican nunca: `version`, `startedCleanly`, `lastServer`, `resourcePacks`, `incompatibleResourcePacks`. Sí se guardan.
- Se conservan los 10 últimos estados automáticos por instancia. Los del usuario no se borran solos.
- Ningún error de Blizzard impide que Minecraft arranque: se anota en el registro y se sigue.
- Los botones dicen `SAVE` y `LOAD` en todos los idiomas. Los demás textos van en `en_us`, `es_es` y `es_mx`.
- Versión del mod: `1.5.0+26.3`.

## Fuera de esta fase

- La aplicación, y con ella renombrar, eliminar, comparar y editar estados.
- Las versiones anteriores a 1.13: el mod solo existe para 26.3, así que esa regla llega con la aplicación.

## Review Focus

1. **Valores de vídeo con un preajuste gráfico:** al cargar en vivo, `graphicsPreset` cambia otras opciones por su cuenta. Tras LOAD deben quedar exactamente las del estado (tarea 5).
2. **Instancia copiada en Prism:** lleva el identificador de la original. No debe compartir su registro (tarea 2).
3. **Estado dañado o a medio escribir en la carpeta:** se omite y los demás siguen disponibles (tarea 2).
4. **Carpeta de Blizzard sin permisos o en un disco desconectado:** Minecraft arranca con las opciones que tenía, y SAVE muestra un error en vez de cerrarse (tareas 3 y 4).
5. **Ventana pequeña o redimensionada con la pantalla abierta:** los botones siguen a la derecha y no tapan el título a 320×240 (tarea 4).

## Archivos

```text
settings.gradle, build.gradle        proyecto raíz con core y mod
core/build.gradle
core/src/main/java/dev/blizzard/hub/
  HubFolder.java                     dónde está la carpeta, escritura segura y bloqueo
  OptionsFile.java                   leer y escribir el formato de options.txt
  OptionsMerge.java                  reglas para combinar
  SavedState.java, StateStore.java   estados guardados
  InstanceRecord.java, Instances.java  registro de cada instancia
  OptionsSync.java                   SAVE, LOAD y carga al arrancar sobre archivos
mod/                                 build.gradle, libs/ y src/ actuales, movidos
mod/src/main/java/dev/blizzard/options/
  OptionsHub.java                    acceso a OptionsSync y arranque
  LiveOptions.java                   aplicar un estado con el juego abierto
  OptionsButtons.java                botones en las pantallas de opciones
  SaveStateScreen.java, LoadStateScreen.java
mod/src/gametest/                    pruebas en un cliente real
```

---

### Task 1: Dividir el proyecto y combinar opciones

**Files:**
- Modify: `settings.gradle`, `build.gradle`
- Move: `src/`, `libs/` → `mod/src/`, `mod/libs/` (con `git mv`)
- Create: `mod/build.gradle` (el `build.gradle` actual), `core/build.gradle`, `OptionsFile.java`, `OptionsMerge.java`
- Test: `core/src/test/java/dev/blizzard/hub/OptionsMergeTest.java`

**Interfaces:**
- Produces:
  - `record OptionsFile(Map<String, String> values)` con `static OptionsFile parse(String text)`, `String format()` e `int version()` (0 si falta o no es un número). Conserva el orden, separa por el primer `:` y omite las líneas sin `:`.
  - `OptionsMerge.apply(OptionsFile current, OptionsFile state, int gameVersion) → OptionsFile`
  - `OptionsMerge.inheritKeys(OptionsFile current, OptionsFile previous) → OptionsFile`

- [ ] **Step 1: Dividir el proyecto.** `core` usa el plugin `java-library`, `options.release = 17`, Gson 2.13.1 como `compileOnly` y `testImplementation`, y JUnit. `mod` añade `implementation project(':core')` e `include project(':core')`. El jar sigue llamándose `Blizzard-<versión>.jar`.
- [ ] **Step 2: Comprobar.** Run: `./gradlew build`. Expected: `BUILD SUCCESSFUL`, los 9 tests actuales pasan y `mod/build/libs/Blizzard-1.5.0+26.3.jar` contiene `META-INF/jars/core-*.jar`.
- [ ] **Step 3: Escribir los tests que fallan**

```java
private static final int GAME = 5023;

@Test void stateReplacesValuesButKeepsUnknownModKeys() {
    var result = OptionsMerge.apply(parse("version:5023\nfov:0.0\nkey_mod.zoom:key.keyboard.c\n"),
            parse("version:5023\nfov:0.5\nkey_key.jump:key.keyboard.space\n"), GAME);
    assertEquals("0.5", result.values().get("fov"));
    assertEquals("key.keyboard.c", result.values().get("key_mod.zoom"));
    assertEquals("key.keyboard.space", result.values().get("key_key.jump"));
}
@Test void instanceOnlyValuesAreNotApplied() {
    // Para cada una de las cinco claves de Global Constraints: current "mine", state "theirs" → "mine",
    // y si current no la tiene, el resultado tampoco. Para version se usan 5023 y 5023.
}
@Test void olderStateLetsTheGameUpgradeIt() {
    assertEquals(4000, OptionsMerge.apply(parse("version:5023\nfov:0.0\n"), parse("version:4000\nfov:0.5\n"), GAME).version());
}
@Test void newerStateOnlyChangesOptionsTheInstanceHas() {
    var result = OptionsMerge.apply(parse("version:5023\nfov:0.0\n"), parse("version:6000\nfov:0.5\nnuevo:1\n"), GAME);
    assertEquals(Map.of("version", "5023", "fov", "0.5"), result.values());
}
@Test void savingInheritsOnlyMissingKeys() {
    var result = OptionsMerge.inheritKeys(parse("fov:0.0\nkey_a:1\n"), parse("old:1\nkey_a:2\nkey_mod.zoom:3\n"));
    assertEquals(Map.of("fov", "0.0", "key_a", "1", "key_mod.zoom", "3"), result.values());
}
@Test void valuesMayContainColons() {
    assertEquals("a:b", parse("lastServer:a:b\n").values().get("lastServer"));
}
```

- [ ] **Step 4:** Run: `./gradlew :core:test`. Expected: FAIL, `OptionsMerge` no existe.
- [ ] **Step 5: Implementar** `OptionsFile` y `OptionsMerge`. Si `state.version() <= gameVersion`, el resultado lleva la versión del estado, para que Minecraft convierta los valores. Si es mayor, solo cambia claves existentes y conserva la versión de la instancia.
- [ ] **Step 6:** Run: `./gradlew build`. Expected: PASS.
- [ ] **Step 7: Commit** `Split the project into core and mod, and merge options files`

### Task 2: Carpeta, estados e instancias

**Files:**
- Create: `HubFolder.java`, `SavedState.java`, `StateStore.java`, `InstanceRecord.java`, `Instances.java`
- Test: `HubFolderTest.java`, `StateStoreTest.java`, `InstancesTest.java`

**Interfaces:**
- Consumes: `OptionsFile`
- Produces:
  - `record HubFolder(Path root)`: `static HubFolder locate(Map<String, String> env, String osName, Path home)`, `static void write(Path file, String text) throws IOException`, `<T> T locked(Callable<T> action) throws IOException`. El bloqueo es un `FileLock` sobre `root/.lock` más uno dentro del proceso, y espera 5 segundos como máximo.
  - `record SavedState(String id, String name, String instanceId, String instanceName, Instant time, long order, boolean automatic)`
  - `StateStore(HubFolder)`: `SavedState save(String name, InstanceRecord instance, OptionsFile options, boolean automatic)`, `List<SavedState> list()` (del más reciente al más antiguo), `Optional<SavedState> latestSave()` (ignora los automáticos), `Optional<SavedState> find(String id)`, `OptionsFile read(SavedState state)`
  - `InstanceRecord`: clase con campos `id`, `name`, `path`, `gameVersion`, `loadOnStart` (por defecto `true`), `lastState` (puede ser `null`) y `lastOrder` (por defecto 0)
  - `Instances(HubFolder)`: `InstanceRecord connect(Path gameDir, int gameVersion)`, `void save(InstanceRecord record)`
  - Los métodos que tocan el disco declaran `IOException`.

- [ ] **Step 1: Escribir los tests que fallan**, con `@TempDir`:
  - `HubFolderTest`: `BLIZZARD_HOME` gana; en `Windows 11` con `APPDATA=X` da `X/Blizzard`; en `Linux` da `<home>/.local/share/blizzard`; un `location.txt` con otra ruta la sustituye.
  - `StateStoreTest.ordersSavesEvenWithTheSameTime`: dos SAVE seguidos; `list()` devuelve primero el segundo y `order` es mayor.
  - `StateStoreTest.skipsDamagedStates`: con un `.json` cortado y otro sin su `.txt`, `list()` devuelve solo el estado sano.
  - `StateStoreTest.keepsTenAutomaticStatesPerInstance`: 12 automáticos y 1 SAVE en la instancia A, 1 automático en B; quedan 10, 1 y 1, y los borrados son los más antiguos.
  - `StateStoreTest.latestSaveIgnoresAutomaticStates`.
  - `StateStoreTest.concurrentSavesGetDifferentOrders`: 8 hilos guardan a la vez; hay 8 estados con 8 `order` distintos.
  - `InstancesTest.usesTheNameInPrism`: `<inst>/instance.cfg` con `name=PvP 26.3` y juego en `<inst>/minecraft` da `PvP 26.3`; sin ese archivo da el nombre de la carpeta de la instancia.
  - `InstancesTest.reconnectingKeepsTheRecord`: mismo `id` y `lastOrder` tras conectar dos veces; también si la carpeta se movió y la ruta anterior ya no existe.
  - `InstancesTest.copiedInstanceGetsItsOwnId`: se copia la carpeta entera y la original sigue existiendo; los `id` son distintos y la copia empieza con `lastOrder` 0.
- [ ] **Step 2:** Run: `./gradlew :core:test`. Expected: FAIL, las clases no existen.
- [ ] **Step 3: Implementar.** Estados en `options/<id>.json` y `options/<id>.txt`, con el `.txt` escrito antes. `id` es un UUID y `order` es el mayor existente más 1, calculado con el bloqueo. El identificador de la instancia va en `<gameDir>/config/blizzard-instance.json` como `{"id": "..."}`.
- [ ] **Step 4:** Run: `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `Store option states and instance records in the Blizzard folder`

### Task 3: SAVE, LOAD y carga al arrancar sobre archivos

**Files:**
- Create: `OptionsSync.java`, `mod/src/main/java/dev/blizzard/options/OptionsHub.java`
- Modify: `mod/src/main/resources/fabric.mod.json` (entrada `preLaunch`)
- Test: `core/src/test/java/dev/blizzard/hub/OptionsSyncTest.java`

**Interfaces:**
- Consumes: todo lo de las tareas 1 y 2
- Produces:
  - `static OptionsSync OptionsSync.connect(HubFolder folder, Path gameDir, int gameVersion) throws IOException`
  - `Optional<SavedState> loadOnStart()`, `SavedState save(String name)`, `void load(SavedState state)`, `List<SavedState> states()`, `String instanceName()`, `boolean loadsOnStart()`, `void setLoadsOnStart(boolean value)`; los que tocan el disco declaran `IOException`
  - `OptionsHub implements PreLaunchEntrypoint`, con `static Optional<OptionsSync> sync()`

- [ ] **Step 1: Escribir los tests que fallan.** Dos carpetas de juego, A y B, sobre la misma carpeta de Blizzard:
  - `otherInstanceStartsWithTheLatestSave`: A guarda `fov:0.5`; `B.loadOnStart()` deja `fov:0.5` en su `options.txt`; una segunda llamada devuelve vacío.
  - `unsavedChangesSurviveWithoutANewSave`: B cambia `fov` a `0.9` después de cargar; `loadOnStart()` devuelve vacío y `fov` sigue en `0.9`.
  - `unsavedChangesAreKeptBeforeLoading`: igual, pero A guarda otra vez; tras `loadOnStart()` hay un estado automático de B con `0.9`.
  - `loadingWithoutChangesAddsNoAutomaticState`.
  - `loadingAnOldStateSticks`: A guarda 1 y 2, B carga el 1 con `load`; `B.loadOnStart()` devuelve vacío. Cuando A guarda 3, B lo recibe.
  - `saveKeepsKeysOfModsMissingHere`: A guarda `key_mod.zoom`; B no la tiene y guarda; el último SAVE la contiene.
  - `freshInstanceWithoutOptionsGetsTheSave`: B no tiene `options.txt`; se crea con las opciones del estado y sin las cinco claves excluidas, salvo `version`.
  - `disabledInstanceDoesNotLoadOnStart`: tras `setLoadsOnStart(false)`; se conserva al volver a conectar.
- [ ] **Step 2:** Run: `./gradlew :core:test`. Expected: FAIL, `OptionsSync` no existe.
- [ ] **Step 3: Implementar `OptionsSync`.** Hay cambios sin guardar si aplicar `lastState` al archivo actual lo modifica, o si ese estado ya no existe. `load` y `loadOnStart` ponen `lastOrder` en el `order` del SAVE más reciente. El nombre de los automáticos es `Antes de cargar «<estado>»`.
- [ ] **Step 4: Implementar `OptionsHub`.** `onPreLaunch()` lee `world_version` de `version.json` del contenedor `minecraft`, conecta y llama a `loadOnStart()`. No carga clases de Minecraft. Captura `IOException` y `RuntimeException`, las anota y deja `sync()` vacío si no pudo conectar.
- [ ] **Step 5:** Run: `./gradlew build`. Expected: PASS.
- [ ] **Step 6: Comprobar un arranque sin acceso.** Con `BLIZZARD_HOME` apuntando a un archivo normal en vez de a una carpeta, el cliente llega a la pantalla de título y el registro contiene un aviso de Blizzard.
- [ ] **Step 7: Commit** `Load the latest saved options before the game starts`

### Task 4: Botones y pantalla SAVE

**Files:**
- Create: `OptionsButtons.java`, `SaveStateScreen.java`, `mod/src/gametest/java/dev/blizzard/test/OptionsStatesTest.java`, `mod/src/gametest/resources/fabric.mod.json`
- Modify: `Blizzard.java` (llama a `OptionsButtons.register()`), `mod/build.gradle` (`fabricApi.configureTests` y `BLIZZARD_HOME` dentro de `build/`), `fabric.mod.json` (`fabric-screen-api-v1`), los tres archivos de idioma

**Interfaces:**
- Consumes: `OptionsHub.sync()`, `OptionsSync.save(String)`
- Produces: `OptionsButtons.register()`, `OptionsButtons.applyPending(Screen screen)`, `SaveStateScreen(Screen parent)`

- [ ] **Step 1: Escribir la prueba en el cliente que falla:** abrir Controles, comprobar que hay botones `SAVE` y `LOAD` con el borde derecho a 6 píxeles o menos del borde de la pantalla, pulsar SAVE, confirmar con Intro y encontrar un estado nuevo cuyo `mouseSensitivity` sea el que se acaba de poner.
- [ ] **Step 2:** Run: `xvfb-run -a ./gradlew :mod:runClientGameTest`. Expected: FAIL, no existe el botón `SAVE`.
- [ ] **Step 3: Implementar `OptionsButtons`** con `ScreenEvents.AFTER_INIT` y `Screens.getWidgets`, para `OptionsScreen` y toda subclase de `OptionsSubScreen`. Botones de 40×16 en y=4, separados 4 píxeles. Al redimensionar, Minecraft no repite `AFTER_INIT`, así que su posición se fija en `ScreenEvents.beforeExtract`. Si `sync()` está vacío, se ven desactivados y su descripción dice que no se pudo abrir la carpeta de Blizzard.
- [ ] **Step 4: Implementar `SaveStateScreen`:** campo de texto con el nombre `<fecha y hora local> · <instancia>` seleccionado, de 64 caracteres como máximo, y botones Guardar y Cancelar. Guardar se desactiva con el nombre vacío. Antes de abrirse, `applyPending` llama a `OptionsList.applyUnsavedChanges()` y `options.save()`. Si `save` falla, la pantalla sigue abierta y muestra «No se pudo guardar. Mira el registro del juego».
- [ ] **Step 5: Añadir a la prueba:** los botones existen en Opciones, Controles, Asignación de teclas, Ratón, Vídeo, Sonido, Chat, Skin, Idioma y Accesibilidad; a 320×240 no tapan el título; tras cambiar el tamaño de la ventana siguen a la derecha; con la carpeta borrada y sustituida por un archivo, SAVE muestra el error.
- [ ] **Step 6:** Run: el mismo comando. Expected: PASS. Revisar las capturas.
- [ ] **Step 7: Commit** `Add the SAVE and LOAD buttons and the save screen`

### Task 5: LOAD con el juego abierto

**Files:**
- Create: `LiveOptions.java`, `LoadStateScreen.java`
- Modify: `OptionsButtons.java`, los tres archivos de idioma, `OptionsStatesTest.java`, `gradle.properties` (versión)

**Interfaces:**
- Consumes: `OptionsSync.load`, `states`, `loadsOnStart`, `setLoadsOnStart`; `OptionsButtons.applyPending`
- Produces: `LiveOptions.apply(Minecraft client, SavedState state) throws IOException`, `LiveOptions.reopen(Screen screen) → Screen`, `LoadStateScreen(Screen parent)`

- [ ] **Step 1: Escribir las pruebas que fallan:**
  - LOAD desde Controles aplica sensibilidad, una tecla, un volumen, una parte de la skin y el idioma. Después se vuelve a Controles y la pantalla muestra los valores nuevos.
  - **Preajuste gráfico:** se guarda un estado con `graphicsPreset` distinto de `custom`, se cambian tres opciones de vídeo y se carga. Cada valor de `options.txt` es igual al del estado, salvo las cinco claves excluidas. Lo mismo con un estado `custom`.
  - Los resource packs activos no cambian.
  - Desactivar «Cargar el último SAVE al arrancar» se conserva al reabrir la pantalla.
- [ ] **Step 2:** Run: `xvfb-run -a ./gradlew :mod:runClientGameTest`. Expected: FAIL, LOAD no abre nada.
- [ ] **Step 3: Implementar `LiveOptions.apply`:** `options.save()`, `sync.load(state)`, `options.load()`. Si algún valor de vídeo no coincide con el archivo combinado, se vuelve a escribir ese archivo y se repite `options.load()` una vez. Después, si cambió el idioma, `LanguageManager.setSelected` y `reloadResourcePacks`; si cambiaron los mipmaps o el filtrado de texturas, `updateMaxMipLevel` y `delayTextureReload`; y al final `broadcastOptions()` y `options.save()`.
- [ ] **Step 4: Implementar `reopen`:** crea de nuevo la misma pantalla con su pantalla anterior, porque Minecraft no refresca los controles ya creados. Si no reconoce la clase, por ejemplo una pantalla de otro mod, abre `OptionsScreen`.
- [ ] **Step 5: Implementar `LoadStateScreen`:** lista con nombre, instancia y fecha; los automáticos, en gris. Doble clic o Intro cargan. Abajo: la casilla «Cargar el último SAVE al arrancar», Cargar y Cancelar. Sin estados, muestra «Aún no hay estados guardados. Usa SAVE para crear el primero».
- [ ] **Step 6:** Run: `./gradlew build` y el comando del paso 2. Expected: PASS. Revisar las capturas a 320×240 y 1280×720 en español y en inglés.
- [ ] **Step 7: Prueba de extremo a extremo:** dos carpetas de juego con la misma `BLIZZARD_HOME`. Se guarda en la primera, se arranca la segunda y sus opciones coinciden sin tocar nada.
- [ ] **Step 8: Commit** `Load saved options while the game is running`
