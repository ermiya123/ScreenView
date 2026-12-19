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

Screen definitions live in the `screens` section. Each entry's key is its screen ID. Its `markup` and optional `css` are ExyliaLib's markup/CSS syntax; they are parsed by the ExyliaLib screen engine. The default config includes a two-column menu and six matching top-10 pages, all styled from the supplied money theme. Each category button opens its page, and the page's Back button returns to the main menu. The money page keeps the supplied leaderboard name/value placeholders; other categories use clearly named `%SCREENVIEW_<CATEGORY>_RANK_<N>_NAME%` and `%SCREENVIEW_<CATEGORY>_RANK_<N>_VALUE%` markers for you to replace with your real placeholders. Player-head images are intentionally omitted until those name placeholders are confirmed, avoiding expensive skin lookups during screen open.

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

The example above opens with `/leaderboard` or `/screenview leaderboard`. `command` is optional; if omitted, use `/screenview <screen-id>`. Use a unique command label. Existing or duplicate commands are skipped and reported in the server log. Standard ExyliaLib markup tags, styles, and built-in actions are documented in [ExyliaLib's screen markup reference](https://github.com/DiGround-s/ExyliaLib/blob/main/docs/screens-markup.md).

## Commands and permissions

| Command | Description | Permission |
|---|---|---|
| `/screenview <screen-id> [player]` (alias `/screen`) | Open a screen for yourself; console/admin can target an online player | Screen permission for self; console/admin may target another player |
| `/<configured-command> [player]` | Open the screen with that `command` value; console can pass an online player name | Same screen permission for self; console/admin may target another player |
| `/screenview reload` | Reload markup/configuration and refresh screen commands | `screenview.admin` (default: operators) |

For example, console can run `/screen leaderboard Notch` or `/leaderboard Notch`. Targeted console/admin opens intentionally bypass the target's screen permission; direct player opens remain permission-checked. Tab completion suggests accessible screen IDs and, for console/admin, online player names. Set `permission: ''` to make a screen public. Commands and permissions are refreshed by `/screenview reload`. If another plugin supplies a placeholder such as `%player_name%`, it must resolve it to an online player's name before dispatch; ScreenView matches exact online names.

## Folia and PlugMan

ScreenView uses ExyliaLib's screen API for player-thread UI work and Folia's global region scheduler for configuration reload/command registration. On disable, ScreenView unregisters its configured commands; ExyliaLib closes screens opened by the plugin. Load ExyliaLib (and PacketEvents) before ScreenView, and unload ScreenView before either dependency.
