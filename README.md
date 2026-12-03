# Lock's Essentials (`lock-essentials`)

A modular, client-side quality-of-life suite for **Minecraft 26.3 (Fabric)** combining a customizable HUD overhaul, 3D world overlays, and a unified in-game configuration menu into a single bundled mod.

---

## Included Modules

| Module | ID | Status | Config File(s) |
| :--- | :--- | :--- | :--- |
| **Lock's Core** | `lock-core` | Active | `lock-core.json` |
| **Lock's HUD** | `lock-hud` | Active | `lock-hud.json`<br>`lock-hud-portraits.json`<br>`lock-hud-portrait-groups.json` |
| **Lock's Overlays** | `lock-overlays` | Active | `lock-overlays.json` |
| **Lock's Inventory** | `lock-inventory` | Included *(Placeholder — no features yet)* | — |
| **Lock's Tweaks** | `lock-tweaks` | Included *(Placeholder — no features yet)* | — |

---

## Features Overview

### Lock's Core (`lock-core`)
* **Unified Collapsible Settings Screen:** Combines settings from every active Lock's Essentials module under collapsible headers with real-time search filtering.
* **Control & Management:** Supports hidden/disabled sub-option modes, option resets/rollbacks, central keybind registry, and shared rendering/localization helpers.

### Lock's HUD (`lock-hud`)
* **Experience & Locator Bar:** Persistent XP bar/level, locator waypoint overlays, distance-scaled player heads, and hazard borders.
* **Health, Hunger & Armor:** Tiered single-row hearts with multipliers, absorption/effect heart coloring, saturation overlays, held food previews, and material-based armor styling.
* **Paperdoll & Equipment:** 3D Bedrock-style player paperdoll, live gear/durability trackers with warning alerts, and rich hotbar item tooltip/shulker previews.
* **HUD Panels & Notifiers:** Status effect cards, item pickup notifier, world info panel (coordinates, biome, clock), and target block/entity inspection with customizable 3D entity portrait calibration.

### Lock's Overlays (`lock-overlays`)
* **Floating Entity Health Bars:** 3D world-space nameplates with line-of-sight visibility and full-bright cave rendering.
* **Light Level Overlay (`F6`):** Asynchronous spawn-risk surface indicators with number, cross, or carpet display modes.
* **Redstone Overlay (`F7`):** Technical 3D power, delay, state, and orientation readouts on block faces.

### Lock's Inventory (`lock-inventory`) & Lock's Tweaks (`lock-tweaks`)
* Included as empty scaffolding modules for upcoming features.

---

## Configuration & Controls

* **Open Unified Settings:** Press the configured **Open Settings Key** in-game or via **Mod Menu**.
* **Default Hotkeys:** `F6` (Light Level Overlay), `F7` (Redstone Overlay).
* **Config Files (`.minecraft/config/`):** `lock-core.json`, `lock-hud.json`, `lock-hud-portraits.json`, `lock-hud-portrait-groups.json`, and `lock-overlays.json`.

---

## Requirements & Building

* **Minecraft:** `26.3` | **Mod Loader:** Fabric Loader (`>=0.20.1`) | **Java:** `25`
* **Build from Source:** Run `./gradlew build` to generate the bundled JAR in `build/libs/`.
