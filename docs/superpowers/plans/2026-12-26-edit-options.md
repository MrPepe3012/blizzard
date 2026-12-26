# Opciones desde la aplicación (fase 2B)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ver, cambiar, guardar y cargar las opciones desde la aplicación, también en una instancia que está abierta.

**Architecture:** La aplicación nunca escribe en el `options.txt` de una instancia. Deja en su registro una **carga pendiente**, que aplica quien ya sabe hacerlo: el mod al momento si el juego está abierto, o el mod o `Blizzard Sync` antes del próximo arranque. Las reglas viven en `core`, la lista de opciones con nombre claro en una clase sin interfaz, y las vistas solo dibujan.

**Tech Stack:** Lo que ya hay: Java 25, JavaFX 27.0.1, Gson, JUnit 5, Fabric Loom y sus pruebas de cliente.

**Spec:** `docs/superpowers/specs/2026-12-26-blizzard-hub-design.md`, apartados «Opciones» y «Aplicación».

## Lo que verá el usuario

```text
Blizzard     │ Opciones
             │ ESTADOS             │ Mis controles          [Renombrar] [Eliminar]
 Instancias  │ ● Mis controles     │ 26 dic 2026, 14:20 · PvP 26.3
 Opciones    │   Antes del torneo  │ [Usar en todas] [Cargar en…] [Comparar…]
             │   Para grabar       │
             │                     │ Controles  Ratón  Sonido  Vídeo  Todas
             │ ▸ Automáticos (4)   │ Saltar              [ Espacio      ▾ ]
             │                     │ Agacharse           [ Mayús izq.   ▾ ]
             │                     │   También: Soltar objeto
             │                     ├───────────────────────────────────────────
             │                     │ 3 cambios    [Descartar] [Guardar como…]
```

- **●** señala el estado que reciben las instancias al arrancar: el último SAVE.
- **Usar en todas:** ese estado pasa a ser el último SAVE. Las instancias abiertas con el mod lo reciben al momento, y las demás al abrirlas.
- **Cargar en…:** lista de instancias con casillas. Solo afecta a las elegidas. Junto a cada una indica cuántas opciones omitirá por su versión, y cuáles.
- **Comparar…:** se elige otro estado o una instancia y se ven solo las diferencias.
- **Cambiar un valor** no altera el estado. Aparece la barra inferior, y **Guardar como…** crea un estado nuevo que se usa en todas, igual que un SAVE.
- **Eliminar** lleva el estado a la papelera de Blizzard y ofrece **Deshacer**.
- En **Instancias**, una carga pendiente se ve como «Al abrirla: «Mis controles»».

## Global Constraints

- La aplicación no escribe en `options.txt`. Un estado guardado nunca cambia de contenido: editarlo crea otro.
- Antes de cada carga se guardan las opciones sin guardar en un estado automático, como hasta ahora.
- **Manda la última acción del usuario.** Una carga pendiente en una instancia gana al último SAVE, salvo que se haga otro SAVE después de pedirla.
- Una carga pedida a mano se aplica una vez aunque la instancia tenga desactivada la sincronización.
- Las opciones que no se aplican (`version`, `startedCleanly`, `lastServer`, `resourcePacks`, `incompatibleResourcePacks`) no aparecen en el editor ni en las comparaciones.
- Una opción solo recibe un control propio si su valor tiene el formato esperado. Si no, aparece en **Todas** como texto. Así un estado de otra versión no se estropea.
- Los archivos se leen y escriben fuera del hilo de la ventana o del juego.
- Español (de usted) e inglés, según el idioma del sistema, y con los colores del menú del mod.
- Versión: `1.7.0+26.3`. La aplicación y el mod deben actualizarse juntos: el mod 1.6.0 no conoce las cargas pendientes y las borraría de su registro.

## Fuera de esta fase

- Convertir las teclas entre versiones anteriores y posteriores a 1.13.
- Activar resource packs desde la aplicación (fase 4).
- Cambiar la carpeta de Blizzard desde la aplicación.

## Review Focus

1. **Un SAVE posterior a una carga pendiente**, o dos cargas pedidas seguidas: se aplica solo lo último que hizo el usuario (tarea 1).
2. **El juego abierto en un momento delicado:** cargando un mundo, recargando packs o con la pantalla de teclas esperando una pulsación. La carga espera o reabre la pantalla, sin cerrar el juego ni perder la pulsación en otra tecla (tarea 2).
3. **El estado elegido se elimina desde el juego o desde otra ventana** mientras se edita o antes de aplicarse: la edición no se pierde, y la carga pendiente se descarta sin impedir el arranque (tareas 1 y 6).
4. **Teclado español:** ñ, tildes y signos ocupan posiciones que Minecraft nombra según el teclado de EE. UU. No se debe guardar una tecla distinta de la pulsada (tareas 5 y 6).
5. **Un estado de 1.8 o de una versión futura**, con opciones o formatos desconocidos: se ve y se guarda sin perder ni cambiar lo que no se entiende (tarea 5).

## Archivos

```text
core/.../hub/
  InstanceRecord.java    + pendingState, pendingOrder
  OptionsSync.java       + pedir, consultar y aplicar una carga pendiente
  StateStore.java        + usar en todas, renombrar, eliminar y recuperar
  OptionsMerge.java      + qué se omite y qué cambia
mod/.../options/PendingLoads.java       mira las cargas pendientes con el juego abierto
app/.../OptionsModel.java               lo que la sección muestra y hace
app/.../options/{OptionCatalog,Setting,KeyNames}.java   opciones conocidas y nombres de teclas
app/.../ui/{MainView,OptionsView,StateDetail,LoadDialog,CompareDialog,KeyField}.java
```

---

### Task 1: Cargas pendientes y gestión de estados en `core`

**Files:** Modify `InstanceRecord.java`, `OptionsSync.java`, `StateStore.java`, `OptionsMerge.java` y sus tests

**Interfaces:**
- Produces:
  - `OptionsSync.requestLoad(SavedState)`; `OptionsSync.next() → Optional<SavedState>`, lo que tocaría aplicar ahora (pendiente o último SAVE); `OptionsSync.pending() → Optional<SavedState>`, solo lo pedido a mano. `loadOnStart()` aplica `next()`. `load(state)` borra la carga pendiente.
  - `StateStore.useEverywhere(SavedState) → SavedState`, con orden nuevo y `automatic=false`; `rename(SavedState, String)`; `delete(SavedState)`, a `trash/options/`; `restore(String id)`.
  - `StateStore.saveEdited(String name, SavedState base, OptionsFile options) → SavedState`.
  - `OptionsMerge.omitted(OptionsFile current, OptionsFile state, int gameVersion) → List<String>`; `OptionsMerge.differences(OptionsFile, OptionsFile) → List<Difference>`, con `record Difference(String name, String left, String right)` y null si falta.

`pendingOrder` es el orden del último SAVE al pedir la carga. Si después hay un SAVE con orden mayor, `next()` devuelve ese SAVE y la carga pendiente se descarta.

- [ ] **Step 1: Escribir las pruebas que fallan:**
  - Pedir A en una instancia y arrancar aplica A; el segundo arranque no hace nada. Pedir A y luego B aplica solo B.
  - Pedir A y después hacer un SAVE C aplica C. Con la sincronización desactivada, pedir A aplica A, y C no llega.
  - Si el estado pedido ya no existe o está dañado, arranca con el último SAVE o sin cambios, sin error.
  - Una instancia nueva, sin opciones escritas por el juego, conserva la carga pendiente hasta su segundo arranque.
  - `useEverywhere` de un estado antiguo o automático lo convierte en el último SAVE, y no cambia su contenido ni su fecha.
  - `delete` y `restore` dejan los dos archivos como estaban. Borrar el último SAVE no hace que ninguna instancia cargue uno anterior.
  - `saveEdited` conserva todas las opciones que no se han editado, también las desconocidas.
  - `omitted`: de 26.3 a 1.12 incluye las teclas y excluye `fov`; entre iguales, vacía. `differences` no incluye las opciones propias de la instancia.
- [ ] **Step 2:** Run: `./gradlew :core:test --configure-on-demand`. Expected: FAIL. **Step 3:** Implementar. **Step 4:** Expected: PASS.
- [ ] **Step 5: Commit** `Let the app ask an instance to load a state`

### Task 2: El mod aplica la carga con el juego abierto

**Files:** Create `mod/.../options/PendingLoads.java`; Modify `Blizzard.java`, `lang/*.json`, pruebas de cliente

**Interfaces:**
- Consumes: `OptionsSync.pending()`, `LiveOptions.apply(Minecraft, SavedState)`, `LiveOptions.reopen(Screen)`
- Produces: `PendingLoads.register()`

Cada 2 segundos lee el registro en un hilo aparte. Si hay una carga, la aplica al final de un tick, y solo cuando no hay una pantalla de carga delante (`getOverlay() == null`) ni un mundo cargándose. Después vuelve a crear la pantalla de opciones que estuviera abierta y muestra un aviso: «Opciones cargadas: Mis controles». Un fallo se escribe en el registro del juego y no se repite para el mismo estado.

- [ ] **Step 1: Escribir las pruebas de cliente que fallan:** pedir una carga desde fuera cambia el FOV y una tecla en menos de 5 segundos, en el menú principal y dentro de un mundo; con la pantalla de teclas abierta, muestra los valores nuevos; durante una recarga de packs, espera a que termine; un estado dañado no cierra el juego.
- [ ] **Step 2:** Run: `./gradlew :mod:runClientGameTest`. Expected: FAIL en las nuevas. **Step 3:** Implementar. **Step 4:** Expected: PASS en todas.
- [ ] **Step 5: Commit** `Load the options that the app asks for while playing`

### Task 3: Sección Opciones con la lista de estados

**Files:** Create `OptionsModel.java`, `ui/MainView.java`, `ui/OptionsView.java`, `ui/StateDetail.java`; Modify `ui/App.java`, `InstancesModel.java`, textos y estilos

**Interfaces:**
- Consumes: tarea 1
- Produces: `MainView(InstancesView, OptionsView)`, con la barra lateral; `OptionsModel(HubFolder, InstancesModel)` con `read() → Snapshot(List<SavedState> saves, List<SavedState> automatic)`, `useEverywhere`, `rename`, `delete`, `restore`; `StateDetail.show(SavedState, OptionsFile)`

`useEverywhere` pide además la carga en cada instancia sincronizada, para que las abiertas la reciban al momento. En Instancias, `PENDING` pasa a usar `OptionsSync.next()`.

- [ ] **Step 1: Escribir las pruebas que fallan**, con la ventana real como en `InstancesViewTest`: la lista muestra los SAVE del más reciente al más antiguo y marca el primero; los automáticos están plegados; renombrar, eliminar y deshacer; «Usar en todas» mueve la marca y deja la carga en las instancias sincronizadas, no en las demás; sin estados, explica cómo hacer el primer SAVE; un SAVE hecho en el juego aparece solo y no cambia la selección.
- [ ] **Step 2:** Run: `xvfb-run -a ./gradlew :app:test --configure-on-demand`. Expected: FAIL. **Step 3:** Implementar. **Step 4:** Expected: PASS. Mirar las capturas con 0, 3 y 60 estados.
- [ ] **Step 5: Commit** `Manage the saved options in the app`

### Task 4: Cargar en… y Comparar…

**Files:** Create `ui/LoadDialog.java`, `ui/CompareDialog.java`; Modify `OptionsModel.java`, `ui/StateDetail.java`

**Interfaces:**
- Consumes: `OptionsMerge.omitted`, `OptionsMerge.differences`, `OptionsSync.requestLoad`
- Produces: `OptionsModel.targets(SavedState) → List<Target(PrismInstance, List<String> omitted)>`, `loadIn(SavedState, List<PrismInstance>)`, `compare(SavedState, SavedState | PrismInstance) → List<Difference>`

Solo aparecen las instancias que ya se han activado alguna vez en Instancias, porque Blizzard tiene una copia de sus opciones. Las demás se cuentan en una línea: «2 instancias sin activar».

- [ ] **Step 1: Escribir las pruebas que fallan:** cargar en dos de tres instancias deja la carga solo en esas dos; una 1.12 indica las opciones omitidas y las enumera; sin ninguna elegida, el botón está desactivado; comparar muestra solo lo distinto, y «Son iguales» si no hay nada; una instancia con las opciones ilegibles lo dice y no impide elegir otras.
- [ ] **Step 2:** Run: `:app:test`. Expected: FAIL. **Step 3:** Implementar. **Step 4:** Expected: PASS.
- [ ] **Step 5: Commit** `Load a state in some instances and compare it`

### Task 5: Opciones conocidas y nombres de teclas

**Files:** Create `app/.../options/OptionCatalog.java`, `Setting.java`, `KeyNames.java` y sus tests; Modify textos

**Interfaces:**
- Produces: `sealed interface Setting` con `Toggle`, `Slider(min, max, step, text)`, `Choice(values)` y `Key`; `OptionCatalog.settings(Section) → List<Setting>`, con `Section` = `CONTROLS, MOUSE, SOUND, VIDEO`; `Setting.supports(String value) → boolean`; `KeyNames.name(String key) → String`, `KeyNames.all() → List<String>`, `KeyNames.of(KeyCode) → Optional<String>`, `KeyNames.of(MouseButton)`

| Sección | Opciones |
|---|---|
| Controles | Las teclas `key_key.*` de 26.3, salvo las de `debug`, y `toggleCrouch`, `toggleSprint`, `toggleAttack`, `toggleUse`, `autoJump` |
| Ratón | `mouseSensitivity` (se muestra como 200 × valor %), `mouseWheelSensitivity` (escala logarítmica), `invertXMouse`, `invertYMouse`, `discrete_mouse_scroll` |
| Sonido | Las 11 `soundCategory_*`, `showSubtitles`, `directionalAudio` |
| Vídeo | `fov` (70 + 40 × valor), `gamma`, `guiScale` (0 = automático), `renderDistance`, `simulationDistance`, `maxFps` (260 = sin límite), `enableVsync`, `fullscreen`, `bobView`, `entityShadows`, `particles`, `fovEffectScale`, `screenEffectScale` |

Los nombres y rangos se toman de la pantalla de opciones de 26.3 y se escriben como textos propios, sin copiar los archivos de idioma del juego.

`KeyNames.of(KeyCode)` solo devuelve teclas cuya posición no depende del idioma del teclado: letras, números, F1–F25, flechas, teclado numérico, espacio, Intro, tabulador y similares. Mayús, Control y Alt se toman como las izquierdas, porque JavaFX no las distingue. Para ñ, signos y las derechas devuelve vacío y se eligen en la lista.

- [ ] **Step 1: Escribir las pruebas que fallan:** cada opción del catálogo existe en un `options.txt` real de 26.3 (se guarda uno como recurso de prueba) y `supports` acepta su valor; todas las teclas de ese archivo tienen nombre en los dos idiomas; `fov:0.5` se muestra como 90 y 90 se guarda como `0.5`; `mouseSensitivity:0.25` como 50 %; `supports` rechaza `57` como tecla y `true` como número; ñ y `;` devuelven vacío.
- [ ] **Step 2:** Run: `:app:test`. Expected: FAIL. **Step 3:** Implementar. **Step 4:** Expected: PASS.
- [ ] **Step 5: Commit** `Describe the options that the app can edit`

### Task 6: Editor

**Files:** Create `ui/KeyField.java`; Modify `ui/StateDetail.java`, `OptionsModel.java`

**Interfaces:**
- Consumes: `OptionCatalog`, `StateStore.saveEdited`, `OptionsModel.useEverywhere`
- Produces: `StateDetail` con pestañas, `OptionsModel.saveEdited(String name, SavedState base, Map<String, String> changes)`

`KeyField` escucha una pulsación o un botón del ratón al hacer clic, Escape cancela, y su lista permite elegir cualquier tecla o «Ninguna» (`key.keyboard.unknown`). La pestaña **Todas** es una tabla de nombre y valor con buscador, que busca también por el nombre claro.

- [ ] **Step 1: Escribir las pruebas que fallan:**
  - Mover un deslizador, cambiar una casilla y pulsar una tecla suman 3 cambios. Volver al valor original resta uno. Descartar los quita.
  - «Guardar como…» crea un estado nuevo que pasa a ser el último SAVE; el original no cambia, y las líneas no editadas son idénticas.
  - Pulsar ñ no cambia la tecla y muestra «Elija esta tecla en la lista». Un botón lateral del ratón se guarda como `key.mouse.4`.
  - Dos acciones con la misma tecla lo indican. Un valor de la tabla no admite saltos de línea.
  - Con cambios sin guardar, seleccionar otro estado, cambiar de sección o cerrar la ventana pregunta antes. Si el estado se elimina desde fuera, los cambios siguen ahí y se pueden guardar.
  - Un estado de 1.8 muestra sus teclas en **Todas**, no en Controles.
- [ ] **Step 2:** Run: `:app:test`. Expected: FAIL. **Step 3:** Implementar. **Step 4:** Expected: PASS. Mirar las capturas de cada pestaña en los dos idiomas.
- [ ] **Step 5: Commit** `Edit options in the app`

### Task 7: Comprobación completa y entrega

**Files:** Modify `InstallerTest.java`, `README.md`, `gradle.properties`, `windows.yml` si hace falta

- [ ] **Step 1:** Ampliar `InstallerTest`: pedir una carga en la instancia de ejemplo y comprobar que el comando instalado la aplica una sola vez. Añadir al test una actualización de 1.6.0 a 1.7.0 sin desinstalar, con el comando de Prism y la configuración conservados.
- [ ] **Step 2:** Con un cliente real de Minecraft abierto, cambiar una opción en la aplicación de verdad y comprobar que llega al juego.
- [ ] **Step 3:** Run: `./gradlew build`, `:mod:runClientGameTest` y el workflow de Windows. Expected: PASS.
- [ ] **Step 4:** README: sección Opciones, y que el mod y la aplicación se actualizan juntos.
- [ ] **Step 5: Commit** `Explain how to edit options in the app`

**Lo que solo se puede comprobar en el equipo del usuario:** Prism de verdad y la captura de teclas con su teclado.
