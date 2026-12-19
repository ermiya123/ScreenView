# ScreenView

A lightweight inventory-screen plugin for **Paper/Folia 1.21.11**, with ExyliaLib as a required server dependency. Screens are defined in `plugins/ScreenView/config.yml`; players open them with `/screenview <name>` (aliases: `/screen`, `/screens`).

## Requirements

- Java 21
- Paper or Folia 1.21.11
- ExyliaLib installed in `plugins/` before ScreenView

ExyliaLib is declared as a hard plugin dependency and a Gradle `compileOnly` dependency. It is **not** bundled into ScreenView. ScreenView uses Paper's inventory API for its screens and Folia's global region scheduler only for configured console commands.

## Build

You do not need to install Gradle separately. With **JDK 21** installed, run the wrapper from the project directory:

```bat
gradlew.bat build
```

On Linux/macOS, run `./gradlew build`. The wrapper downloads the pinned Gradle version on its first run. The plugin jar is written to `build/libs/ScreenView-1.0.0.jar`.

## Configuration

The plugin generates `config.yml` on first startup. Example:

```yaml
screens:
  rules:
    command: rules
    title: '&8Server rules'
    rows: 3                 # 1 to 6
    permission: 'screenview.open.rules'
    items:
      rules-book:
        slot: 13             # zero-based slot
        material: BOOK
        name: '&eRead the rules'
        lore:
          - '&7Click to display the rules.'
        actions:
          - 'message:&aPlease be kind to other players.'
          - 'close'
```

Each screen needs a unique name, title, and a row count from 1 through 6. The optional `command` setting registers a standalone command for that screen (the example above gives `/rules`). Use a unique label that is not already registered by Minecraft or another plugin; conflicting labels are skipped and logged. Commands are registered at startup and updated by `/screenview reload`, and tab completion exposes them only to players who have the screen permission. Item definitions support `slot`, `material`, optional `name` and `lore`, and optional `actions`. Item names, lore, titles, and action values support `&` color codes plus `{player}` and `{screen}` substitutions.

Available actions:

- `message:<text>` — send a colored message to the player.
- `player:<command>` — run a command as the player.
- `console:<command>` — run a command as the console (scheduled on Folia's global region scheduler).
- `open:<screen>` — open another configured screen; that screen's permission is checked too.
- `close` — close the inventory.

Invalid row counts, materials, or item slots are reported or skipped safely. Top-inventory clicks and drags are cancelled so the configured GUI items cannot be taken.

## Commands and permissions

| Command | Description | Permission |
|---|---|---|
| `/screenview <screen>` | Open a configured screen | The screen's configured permission, default `screenview.open.<screen>` |
| `/<screen command>` | Open the screen directly when its optional `command` is configured | The same permission as that screen |
| `/screenview reload` | Reload `config.yml` and refresh configured commands | `screenview.admin` (default: operators) |

Tab completion only suggests screens the player can open. Setting a screen's `permission` to an empty string removes its permission check. Console senders can use `reload`, but cannot open player inventories.

## Folia and PlugMan

The plugin is marked `folia-supported: true` and does not create unmanaged threads or background tasks. Player inventory operations happen in player command/event callbacks; configured console commands are dispatched on the global region scheduler.

For PlugMan-style management, ensure ExyliaLib is loaded first, then load ScreenView. Unload ScreenView before ExyliaLib. `/screenview reload` is the preferred way to reload configuration; hot-unloading plugins is a server-management-tool feature and its behavior depends on that tool and server version.
