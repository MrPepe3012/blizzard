# Blizzard como nexo de las instancias de Prism

> La conexión con Prism Launcher se ha sustituido por carpetas de Minecraft de cualquier launcher. Todo lo que aquí se refiere a Prism queda reemplazado por el [diseño de las carpetas](2026-12-26-folders-design.md).

Estado: aprobado el 26 de diciembre de 2026.

## Qué es y por qué

El usuario cambia sus opciones constantemente y está harto de repetir el cambio en cada instancia de Prism Launcher. Blizzard será el sitio común al que acuden todas: opciones, mundos, resource packs, lista de servidores y capturas.

Son dos programas:

- **Aplicación de escritorio:** gestiona el contenido compartido y sincroniza cada instancia antes de abrirla y al cerrarla.
- **Mod:** lo que solo se puede hacer dentro del juego.

Funciona bien si, tras cambiar una opción y pulsar SAVE en una instancia, las demás arrancan con ella sin que el usuario haga nada.

## Objetivos

1. Guardar y recuperar estados de todo lo que contiene `options.txt`.
2. Compartir en vivo capturas, servidores, resource packs y los mundos elegidos.
3. Impedir de forma clara que se abra un mundo que ya está abierto en otra instancia.
4. Editar opciones y gestionar todo lo anterior desde la aplicación.

## Fuera de alcance

- Sincronizar entre varios ordenadores, cuentas y servidores propios.
- Compartir mods o la configuración de otros mods.
- Compartir los ajustes propios de Blizzard (mira y Momentum). No están en `options.txt`. Es una ampliación natural, pero no se ha pedido.

## Lo que no puede pasar

- Perder o estropear un mundo.
- Perder opciones, teclas de mods o servidores por una sincronización.
- Que una instancia no arranque por culpa de Blizzard.

## Enfoques

1. **Aplicación y mod (elegido por el usuario).** La aplicación sincroniza instancias de cualquier versión mediante los comandos de Prism y el mod añade lo de dentro del juego. A cambio, hay que conectar Prism una vez.
2. **Solo el mod sincroniza.** Más fácil de instalar, pero deja fuera las instancias sin el mod y obliga a adaptarlo a cada versión y loader.

## Comportamiento

### Opciones

Botones arriba a la derecha en la pantalla de opciones y en todas sus subpantallas, incluidas Controles y Asignación de teclas:

```text
Controles                      [SAVE] [LOAD]
```

- **SAVE** guarda un estado. Pide un nombre, con la fecha y la instancia ya escritas, y se confirma con Intro.
- **LOAD** muestra la lista de estados, del más reciente al más antiguo. El elegido se aplica al momento.
- **Al arrancar**, cada instancia carga el último SAVE si es más nuevo que el último que recibió. Si no hay uno nuevo, conserva sus cambios sin guardar. Se puede desactivar por instancia.
- Cargar un estado antiguo solo afecta a esa instancia. Para llevarlo a todas se pulsa SAVE después o «Usar en todas» en la aplicación.
- **Antes de cada carga**, manual o automática, se guarda el estado actual si tiene cambios sin guardar. Se conservan los 10 últimos por instancia. Los estados guardados por el usuario nunca se borran solos.

Reglas para combinar un estado con una instancia:

- Solo se sustituyen las opciones que el estado contiene. Las teclas de mods que no conoce se quedan como estaban.
- Al guardar, las teclas de mods que esta instancia no tiene se heredan del SAVE anterior. Así ningún SAVE las pierde.
- No se aplican `version`, `startedCleanly` ni `lastServer`, porque describen la instancia. Tampoco `resourcePacks` e `incompatibleResourcePacks`, porque cada instancia decide qué packs activa. Todas se guardan igualmente en el estado.
- Hacia una versión más nueva, Minecraft convierte los valores antiguos usando la línea `version`.
- Hacia una versión más antigua, solo se aplican las opciones que la instancia ya tiene en su archivo. La aplicación enumera las que se han omitido.
- Las versiones anteriores a 1.13 guardan las teclas como números. Hasta tener una tabla de conversión probada, sus teclas no se sincronizan y la aplicación lo indica.

### Capturas

- Cada captura aparece en Blizzard en cuanto Minecraft la guarda, clasificada por instancia. En las carpetas sin el mod lo hace la aplicación, también con el juego abierto. Solo se recogen las de las carpetas activadas.
- También se recogen las que ya existían.
- El original se queda en la instancia. Borrar uno no borra el otro. Las borradas en Blizzard quedan 30 días en su papelera.

### Servidores

- Hay una sola lista. Añadir, editar, ordenar o eliminar un servidor en una instancia vale para todas.
- El mod trae la lista al abrir la pantalla Multijugador y envía los cambios al guardarla.
- Si dos instancias cambian la lista a la vez, se combinan los cambios comparándolos con la última lista que recibió cada una. Dos cambios sobre el mismo servidor los gana el último.
- Los de Conexión directa no se comparten. Lo eliminado se guarda 30 días.
- La aplicación hace lo mismo en las carpetas sin el mod, y solo cambia su archivo con el juego cerrado.

### Resource packs

- Todas las instancias conectadas tienen los mismos packs, solo los `.zip`. Cada una decide cuáles activa.
- Los nuevos llegan con el juego abierto. Cambiar, renombrar o eliminar espera a que se cierre. Lo eliminado se guarda 30 días.
- Al conectar una instancia, sus packs pasan a la carpeta común. Los idénticos se guardan una vez. Si dos distintos se llaman igual, el segundo se renombra y se corrige en las opciones de su instancia.

### Mundos

- El usuario elige qué mundos comparte y con qué carpetas, entre las que tienen el mod. Un mundo compartido existe una sola vez en la carpeta de Blizzard, y el mod lo añade a la lista del juego. No hay enlaces.
- **En uso en otra instancia:** en la lista de mundos aparece así, con los cuatro botones desactivados.

```text
Mi supervivencia
En uso en «PvP 26.3»

[Jugar]  [Editar]  [Eliminar]  [Recrear]
```

- El estado se actualiza sin salir de la pantalla. Si el mundo se cierra en la otra instancia, o esta se cierra de golpe, se desbloquea.
- **Copia de seguridad:** se hace al compartir un mundo y antes de abrirlo con otra versión de Minecraft o sin alguno de los mods con los que se abrió la última vez. Se conservan 3 por mundo.
- En ese caso el mod también avisa: dice qué cambia y permite cancelar.
- **Eliminar** un mundo compartido ofrece quitarlo de esta instancia o eliminarlo para todas. Lo segundo lo lleva a la papelera de Blizzard, de donde se puede recuperar.

### Aplicación

Secciones: **Instancias, Opciones, Mundos, Packs, Servidores y Capturas**, con el mismo estilo que el menú del mod.

- **Instancias:** detecta las de Prism con su versión y loader, y permite conectar, desconectar y elegir qué sincroniza cada una. Antes de conectar se copia todo lo que se va a tocar, y desconectar deja la instancia con archivos normales.
- **Opciones:** lista de estados con renombrar, eliminar, comparar y cargar en una, varias o todas las instancias. El editor tiene controles, ratón, sonido y vídeo con nombres claros, y el resto en una tabla con buscador. Guardar una edición crea un estado nuevo.
- Si una instancia está abierta y tiene el mod, los cambios se aplican al momento. Si no, al abrirla la próxima vez, y la aplicación lo muestra como pendiente.
- Interfaz en español e inglés.

## Cómo se construye

El usuario ha dejado esta parte en manos de quien lo construye. Estas son las decisiones tomadas.

### Módulos

El repositorio pasa a tener tres partes:

| Parte | Contenido | Java |
|---|---|---|
| `core` | Estados, combinación, servidores, mundos en uso y copias. Sin Minecraft ni interfaz | 17 |
| `mod` | El mod actual más las pantallas y los puntos de conexión. Incluye `core` | 25 |
| `app` | Aplicación JavaFX y el comando que llama Prism. Incluye `core` | 25 |

`core` se compila para Java 17 para poder usarlo en mods de versiones anteriores. La aplicación se distribuye con su propio Java para Windows y Linux.

### Carpeta de Blizzard

Por defecto `%APPDATA%\Blizzard` en Windows y `~/.local/share/blizzard` en Linux. Se puede cambiar desde la aplicación, que deja la nueva ruta en `location.txt` dentro de la carpeta por defecto.

```text
instances/<id>.json      nombre, ruta, versión, qué sincroniza, último estado recibido, carga pendiente
options/<id>.txt|.json   estado tal como lo escribió Minecraft, y su nombre, fecha, orden e instancia
screenshots/<instancia>/
servers/servers.dat      lista común, y la última que recibió cada instancia
resourcepacks/           los packs, y .blizzard.json con sus huellas y lo que ha visto cada instancia
worlds/<id>/<mundo>/     mundo, y al lado su registro: última versión, mods y quién no lo ve
worlds/.<id>.in-use      quién lo está usando
sync.json                lo que se ha elegido no sincronizar
backups/  trash/
```

- Cada archivo se escribe aparte y se sustituye de una vez, para que un cierre inesperado no lo deje a medias. Un bloqueo evita que dos procesos escriban a la vez.
- El identificador de cada instancia se guarda en `config/blizzard-instance.json`. Prism lo duplica al copiar una instancia: si la ruta registrada es otra y aún existe, la copia recibe uno nuevo.

### Conexión con Prism

- La aplicación instala un comando previo y otro posterior a la partida. Prism les pasa la carpeta y el nombre de la instancia (`INST_MC_DIR`, `INST_NAME`).
- Los comandos globales no se usan en las instancias que tienen los suyos propios. Ahí se añade el de Blizzard sin quitar el que hubiera.
- Prism reescribe su configuración mientras está abierto, así que la aplicación solo la modifica con Prism cerrado.
- **Si el comando previo falla o no existe, Prism no abre la instancia.** Por eso siempre termina con éxito, tiene un límite de 10 segundos para todo salvo las copias de mundos, y desinstalar la aplicación retira los comandos.
- El mod funciona también sin la aplicación: guarda, carga y registra su instancia por sí mismo. Aplicar dos veces el mismo estado no tiene efecto.

### Mundos en uso

- La autoridad es un bloqueo de Blizzard, fuera de la carpeta del mundo: `worlds/.<id>.in-use`. Contiene el nombre de la carpeta que lo usa, y se libera si el proceso muere. El de Minecraft, `session.lock`, se suelta un momento al convertir un mundo antiguo; sigue puesto y también protege.
- El mod y la aplicación lo miran cada 2 segundos. Mirarlo no estorba a quien lo está abriendo.

### Enlaces

- Los mundos no se enlazan: ver lo comprobado.
- Las capturas y cada resource pack usan un enlace duro si están en el mismo disco, que no ocupa espacio extra, y una copia si no. Minecraft acepta packs así, y rechaza los que son un enlace simbólico. La carpeta de cada instancia sigue siendo suya: borrarla no afecta a las demás.

## Lo comprobado y lo que falta

| Hecho | Cómo |
|---|---|
| Minecraft reescribe `options.txt` solo con las teclas que conoce | Código de 26.3 |
| El bloqueo se libera si el proceso muere | Pruebas en Linux y Windows |
| En Windows, borrar desde el juego un mundo enlazado con una unión de carpetas **borra el mundo real** | Mismo recorrido de archivos, en Windows, con Java 11, 17, 21 y 25 |
| El enlace simbólico no tiene ese problema, pero crearlo pide modo de desarrollador o administrador | Igual |
| Al convertir un mundo antiguo, 26.3 crea la carpeta nueva al lado y sustituye la original. Con un enlace dejaría de estar compartido | Código de 26.3 |
| Minecraft 26.3 juega, guarda y borra un mundo que está fuera de `saves` si el mod le da la ruta | Juego real, en Linux |
| Dos clientes a la vez: el segundo ve quién lo usa, no puede entrar, y entra cuando el primero sale | Juego real, en Linux |
| Windows no deja mover un mundo con un archivo abierto | Pruebas en Windows |
| Prism detiene el arranque si falla el comando previo | Código de Prism |

Por eso no se usan enlaces, y los mundos solo se comparten entre carpetas con el mod, en cualquier sistema.

## Fases

Cada fase se puede usar por sí sola y tiene su propio plan.

1. **SAVE y LOAD:** `core`, los botones en el mod de Fabric 26.3 y la carga al arrancar.
2. **Aplicación:** conexión con Prism, sección Instancias y sección Opciones.
3. **Capturas.**
4. **Servidores y resource packs.**
5. **Mundos:** compartir, en uso, copias y papelera.

El mod para otras versiones o loaders se añade después de la fase 2, según las instancias que tenga el usuario. Mientras tanto, esas instancias sincronizan a través de la aplicación.

## Pruebas

- `core`: tests unitarios de la combinación de opciones y servidores, estados, identificadores duplicados y cierres a media escritura.
- Mod: en un cliente real, SAVE, LOAD y carga al arrancar; en la fase 5, dos clientes a la vez sobre el mismo mundo.
- Aplicación: carpetas de Prism de ejemplo, con instancias de varias versiones y con comandos propios.
- Windows: `core`, el comando previo y los archivos en uso se prueban en una máquina Windows de GitHub Actions.
