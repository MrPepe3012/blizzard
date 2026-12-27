# Fase 2A: conectar todas las instancias de Prism. Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que cualquier instancia de Prism en Windows, sin el mod y con cualquier versión, arranque con el último SAVE.

**Architecture:** Un módulo nuevo, `app`, lee las instancias de Prism y añade un comando previo a la partida. Ese comando usa `core` para aplicar el último SAVE a `options.txt` antes de que Minecraft arranque. La ventana tiene de momento una sola sección, Instancias.

**Tech Stack:** Java 25 (`core` para 17), JavaFX 27.0.1, `jlink` y `jpackage`, JUnit 5.13.4, GitHub Actions con `windows-latest`.

**Spec:** `docs/superpowers/specs/2026-12-26-blizzard-hub-design.md`

## Por qué se parte la fase 2

La fase 2 del diseño tiene dos piezas que sirven por separado:

- **2A, este plan:** conexión con Prism y sección Instancias.
- **2B, plan siguiente:** sección Opciones: lista de estados, comparar, editor, «Usar en todas» y aplicar cambios a una instancia abierta.

En la 2A las instancias sin el mod **reciben** el último SAVE. Guardar se sigue haciendo desde una instancia con el mod.

## Global Constraints

- El usuario usa Windows: es el único sistema para el que se crea instalador. El código también funciona en Linux, donde se ejecutan las pruebas rápidas.
- Si falta la aplicación o falla Blizzard, la instancia arranca igual. El comando de Blizzard termina siempre con código 0 y tarda como máximo 10 segundos.
- La configuración de Prism solo se modifica con Prism cerrado, y antes se copia en `backups/prism/`.
- Solo se tocan las líneas de los comandos. El resto del archivo queda idéntico, byte a byte.
- Un comando del usuario nunca se pierde, y al desconectar vuelve a quedar como estaba.
- Una instancia que el usuario no ha activado en la aplicación no se modifica. Las que tienen el mod ya están registradas y aparecen activadas.
- Interfaz en español e inglés, según el idioma del sistema. En español, de usted, como el mod.
- Versión: `1.6.0+26.3`.

## Fuera de esta fase

- Todo lo de la 2B. También el comando posterior a la partida, que no hace falta hasta las capturas (fase 3).
- Instalador para Linux y firma digital. Sin firma, Windows muestra un aviso de SmartScreen al instalar.
- MultiMC y otros launchers.

## Review Focus

1. **Se desinstala la aplicación o se borra su carpeta con el comando puesto:** Prism debe seguir abriendo las instancias (tareas 1 y 5).
2. **Rutas y nombres con espacios, tildes o ñ**, como `C:\Users\José Ángel\`: se leen y se escriben bien en el formato de Prism (tareas 4 y 5).
3. **Prism portátil o con la carpeta de instancias en otro disco** (tarea 4).
4. **Una instancia de 1.8 o 1.12:** sus teclas son números. No deben sustituirse por nombres ni al revés (tarea 3).
5. **Una instancia nunca abierta, sin `options.txt`:** no se da el SAVE por recibido si no se pudo aplicar (tarea 2).

## Archivos

```text
.github/workflows/windows.yml        pruebas e instalador en Windows
core/.../hub/
  OptionsMerge.java                  + regla de 1.13
  Instances.java, OptionsSync.java   + buscar sin crear, y los arreglos de la tarea 2
app/build.gradle
app/src/main/java/dev/blizzard/app/
  prism/IniFile.java                 leer y cambiar una clave sin tocar lo demás
  prism/PrismFolder.java             dónde está Prism y qué instancias tiene
  prism/PrismInstance.java           nombre, carpeta, versión, loader
  prism/LaunchHook.java              poner y quitar el comando
  prism/HookCommand.java             texto del comando y cómo se combina con otro
  SyncCommand.java                   programa que llama Prism
  ui/App.java, ui/InstancesView.java, ui/Texts.java, ui/blizzard.css
```

---

### Task 1: Pruebas en Windows

**Files:** Create `.github/workflows/windows.yml`, `core/src/test/java/dev/blizzard/hub/WindowsCommandTest.java`

**Interfaces:** Produces: una ejecución en Windows por cada cambio del pull request, y la forma comprobada del comando.

- [ ] **Step 1:** Workflow `Windows`, con `pull_request` y `workflow_dispatch`, permisos `contents: read`, `windows-latest`, Temurin 25 y `gradlew.bat :core:test`. Las ejecuciones anteriores del mismo pull request se cancelan.
- [ ] **Step 2: Escribir `WindowsCommandTest`** (`@EnabledOnOs(WINDOWS)`), que ejecuta con `ProcessBuilder` la forma `cmd /d /c if exist <exe> <exe> pre`:
  - con el programa en `José Ángel & Co`, sus argumentos llegan intactos;
  - si el programa no existe, el código de salida es 0;
  - `cmd /d /c call <otro> args && if exist <exe> <exe> pre`: se ejecutan los dos, y si falla el primero, se devuelve su código.
- [ ] **Step 3:** Subir y leer el resultado. Expected: pasan todas las pruebas de `core`, incluida `theFileIsNeverMissingWhileItIsReplaced`. Todo fallo de la fase 1 en Windows se corrige aquí, con su prueba.
- [ ] **Step 4: Commit** `Run the core tests on Windows`

### Task 2: Registros que comparten dos programas

**Files:** Modify `Instances.java`, `OptionsSync.java`; Test `InstancesTest.java`, `OptionsSyncTest.java`

**Interfaces:**
- Produces: `Instances.find(Path gameDir) → Optional<InstanceRecord>`, que no crea nada; `Instances.update(String id, Consumer<InstanceRecord>) → InstanceRecord`, que relee el registro dentro del bloqueo; `OptionsSync.open(HubFolder, Path gameDir) → Optional<OptionsSync>` para una instancia ya registrada, con la versión que indica su `options.txt`

- [ ] **Step 1: Escribir las pruebas que fallan:**
  - `find` en una instancia sin registrar devuelve vacío y no crea archivos.
  - Dos `OptionsSync` de la misma instancia: uno desactiva `loadOnStart`, el otro guarda, y sigue desactivado.
  - Sin `options.txt` y con versión desconocida, `loadOnStart` no crea el archivo ni avanza `lastOrder`; cuando aparece, carga el SAVE.
  - `blizzard-instance.json` con bytes inválidos cuenta como «sin identificador»; `instance.cfg` ilegible hace que se use el nombre de la carpeta.
  - Si falla el guardado de `setLoadsOnStart`, `loadsOnStart()` conserva el valor anterior.
- [ ] **Step 2:** Run: `./gradlew :core:test`. Expected: FAIL.
- [ ] **Step 3:** Implementar. **Step 4:** Mismo comando. Expected: PASS.
- [ ] **Step 5: Commit** `Let two programs share an instance record`

### Task 3: Reglas entre versiones antiguas

**Files:** Modify `OptionsMerge.java`; Test `OptionsMergeTest.java`

**Interfaces:** Produces: la misma firma `apply(current, state, gameVersion)`

Minecraft cambió las teclas de números a nombres en 1.13 (versión de datos 1519) y convierte el archivo entero según su línea `version`. Mezclar los dos formatos en un archivo estropearía las teclas. Por eso, si el estado y la instancia están a lados distintos de 1.13, solo se copian opciones cuyo formato es el mismo en ambos: `mouseSensitivity`, `invertYMouse`, `fov`, `gamma`, `renderDistance`, `guiScale`, `maxFps`, `bobView`, `chatOpacity`, `chatScale`, `chatWidth` y `soundCategory_*`. La línea `version` de la instancia no cambia.

- [ ] **Step 1: Escribir las pruebas que fallan:** estado 5023 sobre instancia 1343 con `key_key.jump:57`: la tecla sigue en `57`, `mouseSensitivity` cambia y `version` sigue en 1343. Estado 1343 sobre instancia 5023: la tecla sigue en `key.keyboard.space` y `version` en 5023. Estado 3465 sobre 5023: como hasta ahora. Instancia sin línea `version`, como 1.8: cuenta como anterior a 1.13.
- [ ] **Step 2:** Run: `./gradlew :core:test`. Expected: FAIL. **Step 3:** Implementar. **Step 4:** Expected: PASS.
- [ ] **Step 5: Commit** `Share only compatible options across Minecraft 1.13`

### Task 4: Leer las instancias de Prism

**Files:** Create `app/build.gradle`, `IniFile.java`, `PrismFolder.java`, `PrismInstance.java` y sus tests; Modify `settings.gradle`, `Instances.java` (usa la lectura de texto de Qt compartida)

**Interfaces:**
- Produces: `IniFile.read(Path)`, `get(String key) → Optional<String>`, `with(String key, String value) → IniFile`, `without(String key)`, `text()`; `PrismFolder.locate(Map<String,String> env) → Optional<PrismFolder>`, `PrismFolder(Path root)`, `instances() → List<PrismInstance>`, `config() → Path`; `record PrismInstance(Path root, Path gameDir, String name, String minecraft, String loader)`

- [ ] **Step 1: Escribir las pruebas que fallan:**
  - `IniFile` lee y escribe como Qt: `\\`, `\"`, `\xf1` para ñ, UTF-8 directo, comillas si hay `;`, `,` o `=`. Cambiar `PreLaunchCommand` deja idénticas las demás líneas, incluidos los finales de línea de Windows. Una clave que falta se añade al final de `[General]`.
  - `PrismFolder` usa `%APPDATA%\PrismLauncher`, y `InstanceDir` y `AdditionalInstanceDirs`, relativas a esa carpeta o absolutas. `PRISMLAUNCHER_DATA_DIR` tiene prioridad.
  - `PrismInstance`: carpeta `minecraft` o `.minecraft` con la misma preferencia que Prism; versión de `net.minecraft` y loader (Fabric, Quilt, Forge, NeoForge o ninguno) de `mmc-pack.json`, sin contar los componentes desactivados. Una instancia dañada se omite y las demás aparecen.
- [ ] **Step 2:** Run: `./gradlew :app:test`. Expected: FAIL. **Step 3:** Implementar. **Step 4:** Expected: PASS, también en Windows.
- [ ] **Step 5: Commit** `Read the instances of Prism Launcher`

### Task 5: El comando de Blizzard

**Files:** Create `HookCommand.java`, `LaunchHook.java`, `SyncCommand.java` y sus tests

**Interfaces:**
- Consumes: `IniFile`, `PrismFolder`, `OptionsSync.open`
- Produces: `HookCommand.add(String original, Path program) → Optional<String>`, vacío si no se puede combinar; `HookCommand.remove(String command) → String`; `LaunchHook(PrismFolder, HubFolder, Path program)` con `status() → INSTALLED | MISSING | PRISM_OPEN`, `conflicts() → List<PrismInstance>`, `install()`, `uninstall()`; `SyncCommand.main(["pre"])`

El comando global sirve para las instancias sin comandos propios. En las que tienen `OverrideCommands=true` se añade al suyo, que se ejecuta primero. Uno que contenga `& | < > ^ %` no se combina, porque `cmd` cambiaría su significado: queda como está y la aplicación nombra esa instancia.

- [ ] **Step 1: Escribir las pruebas que fallan:**
  - `remove(add(x)) = x` para vacío, un `.exe` con espacios, un `.bat` con argumentos y uno con `$INST_NAME`. `add` dos veces deja un solo comando. Uno con `&` devuelve vacío.
  - Lo escrito, separado con las reglas de Prism (`Commandline::splitArgs`, traducidas en el test), da los argumentos comprobados en la tarea 1.
  - `install` copia antes los archivos que cambia; `uninstall` los deja como estaban, salvo cambios que el usuario hiciera después. Con Prism abierto no escribe nada.
  - `SyncCommand`: con `INST_MC_DIR` de una instancia registrada aplica el SAVE; sin registrar, desactivada, con la carpeta de Blizzard inaccesible o con el bloqueo ocupado más de 10 segundos, termina con código 0 y no cambia `options.txt`.
- [ ] **Step 2:** Run: `./gradlew :app:test`. Expected: FAIL. **Step 3:** Implementar. **Step 4:** Expected: PASS, también en Windows.
- [ ] **Step 5: Commit** `Load the latest save before Prism starts any instance`

### Task 6: Ventana con la sección Instancias

**Files:** Create `App.java`, `InstancesView.java`, `Texts.java`, `blizzard.css`, textos en `es` y `en`; Test `InstancesViewTest.java`

**Interfaces:** Consumes: `PrismFolder.instances`, `Instances.find` y `update`, `LaunchHook`

```text
┌ Blizzard ────────────────────────────────────────────────┐
│ Instancias   Conectado con Prism Launcher   [Desconectar]│
│──────────────────────────────────────────────────────────│
│ PvP 26.3        26.3 · Fabric    Al día             [●─] │
│ Skyblock 1.8    1.8.9 · Forge    Al abrirla         [●─] │
│ Pruebas         1.20.1           No sincroniza      [─○] │
│──────────────────────────────────────────────────────────│
│ Al sincronizar, la instancia arranca con las opciones    │
│ del último SAVE.                                         │
└──────────────────────────────────────────────────────────┘
```

- Mismo estilo que el menú del mod: `Theme.java` da los colores.
- Sin conectar, la cabecera dice «Prism Launcher sin conectar» y el botón, «Conectar». Con Prism abierto, el botón se desactiva y se lee «Cierre Prism Launcher para continuar». Se activa solo al cerrarlo.
- Si no se encuentra Prism, un botón permite elegir su carpeta, que se recuerda en `prism.json`.
- Una instancia de otro lado de 1.13 respecto al último SAVE indica «Solo ratón, sonido y vídeo».
- Activar una instancia copia antes su `options.txt` en `backups/`.

- [ ] **Step 1: Escribir las pruebas que fallan**, con una carpeta de Prism de ejemplo y la ventana real: aparecen las instancias con su versión y loader; activar y desactivar cambia el registro; los cuatro estados de la cabecera; elegir la carpeta; textos en los dos idiomas.
- [ ] **Step 2:** Run: `xvfb-run -a ./gradlew :app:test`. Expected: FAIL. **Step 3:** Implementar. **Step 4:** Expected: PASS. Revisar capturas en español e inglés, y con 0, 3 y 40 instancias.
- [ ] **Step 5: Commit** `Add the desktop app with the instances section`

### Task 7: Instalador y prueba completa en Windows

**Files:** Modify `app/build.gradle`, `windows.yml`, `gradle.properties`; Create `README.md`

- [ ] **Step 1:** Tarea `:app:installer` con `jpackage`: MSI por usuario, sin permisos de administrador, con Java incluido, acceso en el menú Inicio, `Blizzard.exe` y `blizzard-sync.exe`, y un identificador de actualización fijo. El workflow lo publica como artefacto del pull request.
- [ ] **Step 2: Prueba completa en el workflow:** instala el MSI sin preguntas, crea una carpeta de Prism con una instancia registrada y un SAVE, instala el comando, lo ejecuta tal como quedó en `prismlauncher.cfg` y comprueba `options.txt`. Después desinstala y comprueba que el mismo comando devuelve 0.
- [ ] **Step 3:** Run: `./gradlew build` y el workflow. Expected: PASS. `blizzard-sync` tarda menos de 2 segundos en Windows.
- [ ] **Step 4:** `README.md`: qué es, cómo se instala, el aviso de SmartScreen y cómo se desinstala.
- [ ] **Step 5: Commit** `Package the desktop app for Windows`

**Lo que solo se puede comprobar en el equipo del usuario:** Prism de verdad, con sus instancias.
