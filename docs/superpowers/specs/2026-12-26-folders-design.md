# Carpetas de Minecraft en lugar de Prism

Estado: aprobado el 26 de diciembre de 2026. Sustituye, en el [diseño general](2026-12-26-blizzard-hub-design.md), todo lo que depende de Prism Launcher.

## Qué es y por qué

El usuario quiere elegir qué se sincroniza y no depender de un launcher concreto. En la aplicación agrega carpetas de Minecraft (`.minecraft`), y solo esas se sincronizan. Al agregar una, el mod se instala solo.

```text
Carpetas                                          [Agregar carpeta…]
 PvP           26.3 · Fabric     Al día              [SAVE] [■] [Quitar]
 C:\…\PvP\.minecraft             Mod instalado
 Survival      1.20.1 · Forge    Al día              [SAVE] [■] [Quitar]
 C:\…\.minecraft                 Sin mod: necesita Fabric 26.3
```

## Comportamiento

- **Agregar:** cualquier carpeta de Minecraft, de cualquier launcher, eligiéndola o arrastrándola a la ventana. Si se elige la carpeta que la contiene, también vale. Antes se copia su `options.txt`.
- **Con Fabric 26.3:** se instalan el mod y, si falta, Fabric API. Los dos vienen dentro de la aplicación. Al actualizar la aplicación, el mod se actualiza en cada carpeta.
- **Con otra versión o sin Fabric:** el mod no se instala, porque el juego no arrancaría. Blizzard cambia `options.txt` directamente, solo con el juego cerrado y con una copia antes. Si más adelante la carpeta pasa a Fabric 26.3, el mod se instala entonces. Si deja de serlo, el mod se retira, junto con la Fabric API que puso Blizzard. También se retiran si la carpeta pasa a tener otras versiones con mods y el usuario no lo ha aceptado, o si su Fabric Loader es demasiado antiguo.
- **Carpeta compartida por varias versiones de Fabric:** el mod impediría abrir las demás. Se pregunta antes.
- **SAVE** en cada fila guarda las opciones de esa carpeta, como el botón del mod.
- **Interruptor:** apagado, la carpeta sigue en la lista y no recibe opciones, ni comparte servidores, packs o capturas. Al encenderla se suma lo que tenga, sin borrar nada.
- **Quitar:** retira el mod y deja de sincronizar. Las capturas ya recogidas se quedan en Blizzard. Opciones, servidores, packs, mundos propios y demás mods se quedan como estén. Los mundos compartidos siguen en Blizzard, y se avisa antes: solo los ven las carpetas con el mod. Fabric API solo se retira si lo puso Blizzard y no queda ningún otro mod.
- **Segundo plano:** Blizzard se inicia con Windows y se queda junto al reloj. Cerrar la ventana no lo cierra. Se puede desactivar.
- **Prism:** desaparece la conexión. Si estaba activada, Blizzard retira su comando en cuanto Prism esté cerrado. Las instancias que ya estaban activadas aparecen en la lista.

## Lo que no puede pasar

- Que Minecraft no arranque por culpa de Blizzard.
- Escribir `options.txt` con el juego abierto.
- Tocar archivos del usuario al quitar una carpeta.

## Cómo se construye

- La lista de carpetas es el registro que ya existe (`instances/*.json`). Así todo lo que se sincroniza está a la vista, también una carpeta donde el usuario haya puesto el mod a mano.
- La versión y el loader se leen, por este orden, de: `mmc-pack.json` (Prism, MultiMC), `minecraftinstance.json` (CurseForge), `versions/` (launcher oficial y parecidos) y la primera parte de `logs/latest.log`, que Fabric, Quilt, Forge y NeoForge escriben en cada arranque.
- El juego está abierto si otro programa tiene `logs/latest.log` abierto para escribir. Sin ese archivo, si hay algún Java en marcha.
- `config/blizzard-mod.json`, en cada carpeta, recuerda qué archivos puso Blizzard. Si el usuario borra el mod, no se vuelve a instalar hasta que apague y encienda la carpeta.

## Alternativas descartadas

- **Seguir con Prism:** el usuario no quiere depender de él.
- **Solo carpetas con el mod:** deja fuera las demás versiones.
- **Sin segundo plano:** las carpetas sin mod solo se pondrían al día al abrir la aplicación.
