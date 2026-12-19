# ScreenView

ScreenView is a small Folia-compatible command/config wrapper around **ExyliaLib's full-screen UI API**. Screens are rendered using ExyliaLib `ScreenMarkup` (packet-drawn screens with cursor input), not Bukkit chest inventories. Define each screen's markup, optional CSS, permission, and standalone command in `plugins/ScreenView/config.yml`.

## Requirements

- Java 21
- Paper or Folia 1.21.11
- ExyliaLib **1.800.0 or newer**
- PacketEvents enabled (ExyliaLib screens require it to draw)

Install PacketEvents and ExyliaLib before ScreenView. ExyliaLib and Paper API are Maven `provided` dependencies: neither is bundled into the ScreenView jar.

## Build with Maven

With JDK 21 installed, run the Maven Wrapper from the project directory; you do not need to install Maven separately:

```bat
mvnw.cmd package
```

On Linux/macOS, run `./mvnw package`. The wrapper downloads Maven 3.9.11 on its first run. The plugin jar is written to `target/ScreenView-1.0.0.jar`.

## Configure screens

Screen definitions live in the `screens` section. Each entry's key is its screen ID. Its `markup` and optional `css` are ExyliaLib's markup/CSS syntax; they are parsed by the ExyliaLib screen engine.

```yaml
screens:
  leaderboard:
    command: leaderboard
    permission: 'screenview.open.leaderboard'
    markup: |-
      <screen size="400x225">
        <panel>
          <h1>Leaderboard</h1>
          <p>Put your ExyliaLib screen content here.</p>
          <button action="close">Close</button>
        </panel>
      </screen>
    css: |-
      panel {
        background: #17131f;
        padding: 16px;
        gap: 8px;
      }
      button {
        background: #2a2240;
        padding: 6px 12px;
      }
```

The example above opens with either `/leaderboard` or `/screenview leaderboard`. `command` is optional; if omitted, the screen remains available through `/screenview <screen-id>`. Use a unique command label. Existing or duplicate commands are skipped and reported in the server log. Standard ExyliaLib markup tags, styles, and built-in actions are documented in [ExyliaLib's screen markup reference](https://github.com/DiGround-s/ExyliaLib/blob/main/docs/screens-markup.md).

## Commands and permissions

| Command | Description | Permission |
|---|---|---|
| `/screenview <screen-id>` | Open a configured screen | That screen's permission, default `screenview.open.<screen-id>` |
| `/<configured-command>` | Open the screen with that `command` value | The same permission as the screen |
| `/screenview reload` | Reload markup/configuration and refresh screen commands | `screenview.admin` (default: operators) |

Tab completion only lists screens the player has permission to open. Set `permission: ''` to make a screen public. Commands and permissions are refreshed by `/screenview reload`.

## Folia and PlugMan

ScreenView uses ExyliaLib's screen API for player-thread UI work and Folia's global region scheduler for configuration reload/command registration. On disable, ScreenView unregisters its configured commands; ExyliaLib closes screens opened by the plugin. Load ExyliaLib (and PacketEvents) before ScreenView, and unload ScreenView before either dependency.
