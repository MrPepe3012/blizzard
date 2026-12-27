# Blizzard

Una sola carpeta de opciones para todos sus Minecraft. Lo que guarde en uno llega a los demás.

Tiene dos partes:

- **La aplicación**, para Windows. En ella agrega las carpetas de Minecraft (`.minecraft`) que quiera sincronizar, de cualquier launcher y versión.
- **El mod**, para Minecraft 26.3 con Fabric. Añade un menú propio y los botones **SAVE** y **LOAD** en las pantallas de opciones. La aplicación lo instala sola.

## Instalar

1. Abra la última ejecución correcta de [Actions](../../actions/workflows/windows.yml) y descargue `Blizzard-installer`.
2. Descomprima el archivo y abra el `.msi`. No pide permisos de administrador y ya incluye Java. Si tenía Blizzard abierto, el instalador lo cierra.
3. Windows puede mostrar «Windows protegió su PC», porque el instalador no está firmado. Pulse **Más información** y **Ejecutar de todas formas**.
4. Abra Blizzard con doble clic en su icono del escritorio. También está en el menú Inicio.

Desde entonces se inicia con Windows y se queda junto al reloj, aunque cierre la ventana. Puede desactivarlo en **Iniciar con Windows**.

## Carpetas

Pulse **Agregar carpeta…** o arrastre las carpetas a la ventana. Blizzard guarda antes una copia de su `options.txt`.

| La carpeta tiene | Qué hace Blizzard |
|---|---|
| Fabric y Minecraft 26.3 | Instala el mod y, si falta, Fabric API. Las opciones se cargan al abrir o cerrar el juego |
| Otra versión u otro loader | No instala el mod, porque el juego no se abriría. Cambia `options.txt` cuando Minecraft está cerrado |
| Varias versiones con mods | Pregunta antes de instalar el mod, porque las demás no se abrirían |

- **SAVE** guarda las opciones de esa carpeta. Las demás carpetas activadas las reciben.
- **El interruptor** deja de enviarle opciones sin quitarla de la lista.
- **Quitar** retira el mod. Las opciones, los mundos y los demás mods no se tocan.

Si más adelante cambia la versión de una carpeta, Blizzard retira lo que impediría abrirla y lo vuelve a poner cuando se pueda. Hágalo con Blizzard abierto, junto al reloj. En los launchers que no indican la versión en la carpeta, Blizzard la sabe después de abrir el juego una vez: si el primer intento falla por el mod, espere unos segundos y ábralo otra vez.

Si copia una instancia que ya tiene el mod, agregue también la copia para que Blizzard la mantenga al día.

Si borra el mod de una carpeta, Blizzard no lo vuelve a instalar hasta que apague y encienda su interruptor.

Las versiones anteriores a 1.13 usan otro formato. Entre ellas y las modernas solo se comparten el ratón, el sonido y el vídeo básico, no las teclas.

## Opciones

Aquí están todos los estados que ha guardado. De cada uno puede:

- **Usar en todas:** lo convierte en el que cargan las carpetas activadas.
- **Cargar en…:** lo carga solo en las carpetas que elija.
- **Comparar…:** muestra en qué se diferencia de otro estado o de una carpeta.
- **Editarlo:** cambie controles, ratón, sonido o vídeo y pulse **Guardar como…**. El original no cambia.

Un Minecraft abierto con el mod carga al momento lo que le pida desde la aplicación. Antes de cargar algo, lo que no estuviera guardado queda en **Automáticos**.

## Capturas

Las capturas de todas las carpetas activadas aparecen aquí en cuanto las hace, también las que ya tenía. Pulse una para verla en grande, copiarla o abrir su carpeta.

- Blizzard no toca las capturas originales. Si elimina una aquí, sigue en la carpeta del juego. Si la elimina allí, sigue aquí.
- Las que elimina aquí quedan 30 días en la papelera de Blizzard, en `%APPDATA%\Blizzard\trash`, y no vuelven a aparecer.
- Si el juego y Blizzard están en el mismo disco, no ocupan espacio de más. En otro disco se copian.
- Al quitar una carpeta, las capturas ya recogidas se quedan en Blizzard.

## Desinstalar

Quite antes las carpetas, para que Blizzard retire el mod de cada una. Después desinstálelo desde la configuración de Windows.

Sus opciones guardadas y sus capturas no se borran. Están en `%APPDATA%\Blizzard`, junto con las copias de seguridad en `backups`.

## Compilar

Hace falta Java 25.

```bash
./gradlew build
```

El instalador solo se puede crear en Windows:

```bash
./gradlew :app:installer
```
