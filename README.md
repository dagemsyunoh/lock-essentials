# Lock's Essentials (`lock-essentials`)

A modular, client-side quality-of-life suite for **Minecraft 26.3 (Fabric)** combining a customizable HUD overhaul, 3D
world overlays, camera zoom and fullbright tweaks, hotbar/inventory slot cycling, and a unified in-game configuration
menu into a single bundled mod.

---

## Included Modules

| Module               | ID               | Status | Config File(s)                                                                  |
|:---------------------|:-----------------|:-------|:--------------------------------------------------------------------------------|
| **Lock's Core**      | `lock-core`      | Active | `lock-core.json`                                                                |
| **Lock's HUD**       | `lock-hud`       | Active | `lock-hud.json`<br>`lock-hud-portraits.json`<br>`lock-hud-portrait-groups.json` |
| **Lock's Inventory** | `lock-inventory` | Active | `lock-inventory.json`                                                           |
| **Lock's Overlays**  | `lock-overlays`  | Active | `lock-overlays.json`                                                            |
| **Lock's Tweaks**    | `lock-tweaks`    | Active | `lock-tweaks.json`                                                              |

---

## Features Overview

### Lock's Core (`lock-core`)

* **General & Keybinds:** Unified collapsible settings screen with real-time search, separated **General** and
  **Keybinds** categories, alphabetical module/category sorting, session-persistent collapsed states, confirmation
  popups for global and per-module resets, inactive sub-option visibility modes, cross-module HUD anchor clearance, and
  shared rendering helpers.

### Lock's HUD (`lock-hud`)

* **Experience & Locator Bar:** Persistent XP bar and level display (configurable between **Custom** tiny numbers and
  **Vanilla** font), locator waypoint icons with player heads, and freezing/burning hazard outlines.
* **Health Points:** Tiered single-row health hearts with overflow multipliers, golden absorption overlays,
  status-effect heart coloring, and numeric HP readouts.
* **Hunger & Saturation:** Custom hunger bar with saturation overlays, held food restoration previews, and numeric
  hunger/saturation readouts.
* **Mount Health:** Right-to-left custom mount hearts supporting single-row multiplier stacking or multi-row display
  with numeric HP readouts.
* **Armor & Toughness:** Tiered single-row armor and toughness shields with material-based armor coloring, overflow
  multiplier badges, empty toughness hiding, and numeric values.
* **Bedrock Paperdoll:** Scalable 3D player model HUD widget with action-only visibility (sprinting, sneaking, swimming,
  gliding) and customizable screen anchor/offsets.
* **Equipment & Durability:** Live gear tracker for equipped armor, held tools, totems, and ammo with icon-only,
  percentage, or current/max modes and color-coded status.
* **Notification Warnings:** Configurable threshold alerts and repeat intervals for low equipment durability and filling
  inventory slots.
* **Held Item Tooltip:** Hotbar item detail popups with extended Shulker Box icon grids, slot fill bars, bundle
  previews, food/effect summaries, and tool-durability-tick filtering.
* **Status Effects:** Anchorable active status effect cards featuring shrinking timer bars, `MM:SS` countdown text, or
  both.
* **Item Pickup Notifier:** Customizable HUD feed of recently collected items with duplicate stacking and anchor/offset
  controls.
* **World Info Panel:** Displays block coordinates, biome, 8-point cardinal direction, world day counter, and 24-hour
  clock with optional item-carrying requirements.
* **Target Block/Entity Information:** Inspects targeted blocks (with harvest tool check) and entities (HP bar or
  hearts, hostility colors, armor, effects) alongside customizable 3D entity portrait calibration.

### Lock's Inventory (`lock-inventory`)

* **Slot Cycler (`J` / `K` / `Left Alt`):** Seamlessly rotates items between your inventory columns and hotbar with
  smooth cross-slot glide animations, single-slot or full-hotbar (`Left Alt`) cycling, an expandable 3-row whole-hotbar
  preview that lifts surrounding HUD bars, optional `Alt + Scroll` cycling, empty-slot skipping, and a compact Vertical
  or Horizontal side preview HUD.

### Lock's Overlays (`lock-overlays`)

* **Floating Entity Health Bars:** 3D world-space entity nameplates with segmented bars or hearts, hostility coloring,
  armor readouts, line-of-sight checks, full-bright cave rendering, and automatic hiding for your currently ridden
  mount.
* **Light Level Overlay (`F6`):** Asynchronous spawn-risk surface indicators with Numbers, Crosses, or Carpet display
  modes, auto-show on light sources, safe-block filtering, and configurable scan radius.
* **Redstone Overlay (`F7`):** Technical 3D power levels, repeater delays, lock states, and directional arrows on
  redstone components with auto-show when holding redstone items.

### Lock's Tweaks (`lock-tweaks`)

* **Camera Zoom (`Z`):** Smoothly zooms your camera view with `x2`–`x16` presets, dynamic `X`/`C` and scroll-wheel
  magnification controls, smooth camera movement, and a configurable tiny-number HUD multiplier badge.
* **Fullbright (`F8`):** Shader-level brightness boost for dark caves, night, and underwater with a configurable gamma
  slider (`100%–1500%`) and toggle hotkey.

---

## Configuration & Controls

* **Open Unified Settings:** Press the configured **Open Settings Key** in-game or via **Mod Menu**.
* **Default Hotkeys:** `F6` (Light Level Overlay), `F7` (Redstone Overlay), `F8` (Toggle Fullbright), `Z` (Hold to
  Zoom), `X` (Zoom Out), `C` (Zoom In), `J` (Cycle Slot Down), `K` (Cycle Slot Up), `Left Alt` (Whole Hotbar Modifier).
* **Config Files (`.minecraft/config/Lock's Configs/`):** `lock-core.json`, `lock-hud.json`, `lock-hud-portraits.json`,
  `lock-hud-portrait-groups.json`, `lock-overlays.json`, `lock-tweaks.json`, and `lock-inventory.json`. *(Legacy
  `.json` files in `.minecraft/config/` are migrated automatically.)*

---

## Requirements & Building

* **Minecraft:** `26.3` | **Mod Loader:** Fabric Loader (`>=0.20.1`) | **Java:** `25`
* **Build from Source:** Run `./gradlew build` to generate the bundled JAR in `build/libs/`.
