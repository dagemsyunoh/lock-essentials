# Lock's Essentials (`lock-essentials`)

A modular, client-side quality-of-life suite for **Minecraft 26.3 (Fabric)** combining a customizable HUD overhaul, 3D
world overlays, camera zoom and fullbright tweaks, inventory sorting, slot locking, and mouse tweaks, hotbar/inventory
slot cycling, Armor/Elytra quickswapping, and a unified in-game configuration menu into a single bundled mod.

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

* **General:** Unified collapsible settings screen with real-time search, global and per-module reset controls with
  confirmation popups, inactive sub-option visibility modes, cross-module HUD anchor clearance, and shared rendering
  helpers.
* **Keybinds:** Centralized keybind management for opening the unified configuration screen and configuring hotkeys
  across all installed modules.

### Lock's HUD (`lock-hud`)

All HUD elements support customizable scaling, screen anchors, X/Y offsets, and automatic collision-free stacking:

* **Armor & Toughness:** Tiered single-row armor and toughness shields with material-based armor coloring, overflow
  multiplier badges, empty toughness hiding, and numeric values.
* **Bedrock Paperdoll:** Live 3D player model HUD widget with action-only visibility (sprinting, sneaking, swimming,
  gliding).
* **Equipment & Durability:** Live gear tracker for equipped armor, extra equipment slots (Trinkets, Accessories,
  Curios, and modded gear slots when damageable), held tools, totems, and ammo with horizontal `Top Center` alignment,
  split-half `Bottom Center` placement above your offhand and Slot Cycler, icon-only/percentage/current-max modes, and
  color-coded status.
* **Experience & Locator Bar:** Persistent XP bar and level display (configurable between **Custom** tiny numbers and
  **Vanilla** font), locator waypoint icons with player heads, and freezing/burning hazard outlines.
* **Health Points:** Tiered single-row health hearts with overflow multipliers, golden absorption overlays,
  status-effect heart coloring, and numeric HP readouts.
* **Held Item Tooltip:** Hotbar item detail popups with beveled container-tinted 9-column Shulker Box and Bundle icon
  grids, color-coded capacity fill bars, food/effect summaries, and tool-durability-tick filtering.
* **Hunger & Saturation:** Custom hunger bar with saturation overlays, held food restoration previews, and numeric
  hunger/saturation readouts.
* **Item Pickup Notifier:** Compact HUD feed of recently collected items with duplicate count stacking.
* **Mount Health:** Right-to-left custom mount hearts supporting single-row multiplier stacking or multi-row display
  with numeric HP readouts.
* **Notification Warnings:** Configurable threshold alerts and repeat intervals for low equipment durability and filling
  inventory slots with independent Note Block instruments, 0–24 note pitches, and 0–3 ring counts.
* **Status Effects:** Active status effect cards featuring shrinking timer bars, `MM:SS` countdown text, or both.
* **Target Block/Entity Information:** Comprehensive Jade-style block and entity inspection alongside customizable 3D
  entity portrait calibration:
  * **Containers & Machines:** Exact GUI slot layouts for Furnaces, Smokers, Blast Furnaces, and Brewing Stands (with
    live cooking and brewing progress bars when available), modded Alloy Smelters, Hoppers (with locked state),
    Crafters (with disabled slots), Dispensers/Droppers, and Campfires, plus **automatic GUI slot coordinate capture**
    for any custom modded machine, merged Large Chest/container stacks with ellipsis overflow, Lectern pages,
    Jukeboxes, Decorated/Flower Pots, Wooden Shelves, Chiseled Bookshelf slot grids (with individual slot hover and
    enchanted book names), and `"What could it be?"` indicators for unopened loot-table containers.
  * **Multiplayer Server Sync & Persistence:** Native **Jade** and
    **Bookshelf Inspector** server-protocol compatibility for live container, furnace, and bookshelf syncing without
    requiring either client mod (with a configurable `0–10` block background pre-sync radius), backed by asynchronous
    per-server/per-world NBT caching (`lock-hud-containers/`) for opened containers.
  * **Technical & World Blocks:** Optional fluid inspection (`Show Liquids`) with source and flowing level readouts,
    harvest tool and tier checks (`✔` / `✖`), crop/stem/wart/berry/cocoa/pitcher growth percentages, Beehive bee
    counts and honey levels, Composter fill levels, Redstone power/delays/comparator modes, merged Piston Heads, Mob
    Spawner entity types, Command Block stored commands, and Trial Spawner state, ominous status, and cooldown timers.
  * **Entities & Pets:** Live 3D entity portraits (with Golden Dandelion baby growth-pause badges), hostility-colored
    health bars or tiered hearts with absorption, armor values, active status effects, tamed pet `Owner: <Name>`
    resolution, Horse/Camel/Llama speed, jump height, and slot counts, Villager professions and tiers, animal love and
    breeding cooldowns, baby growth timers, Zombie Villager curing timers, Creeper ignition/TNT fuse countdowns, Item
    Frame contents, and Painting titles/artists.
* **World Info Panel:** Displays block coordinates, biome, 8-point cardinal direction, world day counter, and 24-hour
  clock with optional item-carrying requirements.

### Lock's Inventory (`lock-inventory`)

* **Armor / Elytra Quickswap (`N` / Mid-Air `Space`):** Press **Jump** (`Space`) while already airborne (double-Spacebar
  or stepping off a ledge) to automatically equip your highest-ranked **Elytra** (`Mending`, `Unbreaking`, remaining
  durability) and start gliding immediately, then automatically re-equip your highest-ranked **Chestplate** upon
  touching the ground or entering liquid (`N` toggles quickswapping on/off with an actionbar status indicator).
* **Auto Refill:** Automatically replenishes depleted or low-count hotbar and offhand slots from your main inventory,
  swaps damaged armor and tools before breaking with configurable durability thresholds (`%` or durability points),
  unenchanted/material-tier break exceptions, Loyalty-enchanted gear protection, optional dropped-item refill, any-food
  fallback with higher/lower hunger priority, and a searchable blacklist supporting `namespace:item`, `#namespace:tag`,
  and `item[component=value]` NBT predicates.
* **Inventory Sorting & Search (`Middle Click` / `Ctrl + F`):** Compact native-styled action buttons and hotkeys to
  containers or player inventory ascending (`A -> Z`) or descending (`Z -> A`) with optional hotbar toggle modifier,
  move matching stacks, move all unlocked items, or drop all unlocked items, alongside a built-in container search bar
  supporting comma-separated item names, tooltip text, and `#namespace:tag` queries with real-time slot highlighting
  and dimming.
* **Mouse Tweaks:**
  * **Smart LMB Drag, Pickup & Distribution:** Empty-slot even-split distribution (adding on top of existing matching
    stacks while keeping any remainder in hand), direct matching pickup drags up to a full stack (`64`) with automatic
    full-stack/overflow swapping so the full stack stays on your cursor, occupied-slot even-split distribution with live
    total stack count previews and cursor remainder updates, and full-stack (`64`) single-click swapping.
  * **Quick-Move, Scroll & Bundle Drag Tweaks:** Draggable `Ctrl + LMB` single-stack quick-move, `Shift + LMB`
    matching-item quick-move, `Ctrl + Shift + LMB` section-wide move, scroll-wheel single-item transfer between
    inventories, and LMB/RMB drag insertion or emptying for Bundles.
* **Slot Cycler (`J` / `K` / `Left Alt`):** Seamlessly rotates items between your inventory columns and hotbar with
  smooth cross-slot glide animations, single-slot or full-hotbar (`Left Alt`) cycling, an expandable 3-row whole-hotbar
  preview that lifts surrounding HUD bars, optional `Alt + Scroll` cycling, empty-slot skipping, and a compact Vertical
  or Horizontal side preview HUD.
* **Slot Locking:** Lock individual player inventory and hotbar slots (via hotkey or drag-locking) to protect them from
  sorting, quick-moving, dropping, and shift-click transfers.
* **Tooltip Previews:** Enhanced inventory item tooltips displaying visual food drumsticks, saturation overlays,
  absorption/heal/damage hearts, and clean item formatting across both hovered inventory items and scroll-selected
  container popups, alongside 9-column beveled container-tinted slot grids and color-coded capacity fill bars for
  Shulker Boxes, Bundles, Ender Chests (with asynchronous per-world/per-server disk caching), and modded NBT
  containers, color-coded `+` cursor insertion badges, full-range scroll-wheel slot selection (including all 64
  Bundle items and live selection sync with **Easy Shulker Boxes**), and compact floating selected-item/nested-container
  popups.

### Lock's Overlays (`lock-overlays`)

* **Floating Entity Health Bars:** 3D world-space entity nameplates with segmented bars or hearts, hostility coloring,
  armor readouts, line-of-sight checks, full-bright cave rendering, and automatic hiding for your currently ridden
  mount.
* **Light Level Overlay (`F6`):** Asynchronous spawn-risk surface indicators with Numbers, Crosses, or Carpet display
  modes, auto-show on light sources, safe-block filtering, and configurable scan radius.
* **Melee Dive & Smash Aim:** Expected landing block face or target entity hitbox highlight, distance/lock-on
  crosshair brackets (Red -> Yellow -> Green -> Flashing Cyan), Breach-swap sword mode toggle (`B`), sub-tick
  cooldown-accurate live smash/charge damage with `CRIT +<bonus>` readout in HP or Hearts, server-confirmed post-hit
  damage lingering, separate personal damage records (**Non-Crit Mace**, **Crit Mace**, **PvP / Breach Non-Crit**,
  **PvP / Breach Crit**, and **Spear Charge**) with individual reset confirmation popups, and configurable Note Block
  new-record sound alerts. *(Note: Live damage and landing predictions are client-side estimates and may differ slightly
  from server-processed hits due to network latency, tick timing, or mid-air movement changes.)*
* **Projectile Trajectory Arc:** Real-time 3D flight path and impact/blast-radius prediction for bows, crossbows
  (including Multishot), tridents, ender pearls, potions, snowballs, wind charges, and fishing rods. *(Note:
  Predictions are estimates and not 100% accurate due to random launch spread and fuse timing.)*
* **Redstone Overlay (`F7`):** Technical 3D power levels, repeater delays, lock states, and directional arrows on
  redstone components with auto-show when holding redstone items.

### Lock's Tweaks (`lock-tweaks`)

* **Boat Tweaks:** Client-side boat quality-of-life options with separate toggles for **Boat Hands Free** (attack,
  mine, use items, and interact with blocks/entities while rowing), **Boat Item View** (keep held items, shields, and
  first-person hands visible while rowing), and **Boat View 360** (full 360-degree horizontal camera rotation inside
  boats and rafts).
* **Camera Zoom (`Z`):** Smoothly zooms your camera view with `x2`–`x16` presets, dynamic `X`/`C` and scroll-wheel
  magnification controls, smooth camera movement, and a configurable tiny-number HUD multiplier badge.
* **Freecam (`F4`):** Detaches your camera into smooth 3D or horizontal-plane free flight with base/sprint speed
  sliders, scroll-wheel speed adjustment, optional block/entity interaction lock, clean Spectator-style HUD (retaining
  only the crosshair, actionbar messages, and `lock-hud` Target/World Info cards), and automatic exit on taking damage.
* **Fullbright (`F8`):** Shader-level brightness boost for dark caves, night, and underwater with selectable **Gamma**
  (adjustable `100%–1500%` slider without washing out GUI item icons) and **Night Vision** modes, plus a toggle hotkey.

---

## Configuration & Controls

* **Open Unified Settings:** Press the configured **Open Settings Key** in-game or via **Mod Menu**.
* **Configurable Keybinds & Default Bindings:**
  * **Lock's Core:** Open Settings Key.
  * **Lock's Inventory:** `J` (Cycle Slot Down), `K` (Cycle Slot Up), `Left Alt` (Whole Hotbar Modifier), `N` (Toggle
    Armor / Elytra Quickswap), `Middle Click` (Sort Inventory/Container; `Shift` reverses `Z -> A`), `Ctrl + F` (Search
    Container), `Left Alt` (Slot Lock Modifier), `Left Ctrl` (Include Hotbar Modifier), `Left Ctrl` (Quick-Move Stack
    Modifier), `Left Shift` (Quick-Move Matching Stacks Modifier), plus optional unbound hotkeys for **Move Matching
    Items**, **Move All Items**, **Drop All Items**, and **Quick-Move Everything**.
  * **Lock's Overlays:** `F6` (Light Level Overlay), `F7` (Redstone Overlay), `B` (Breach-Swap Sword Mode).
  * **Lock's Tweaks:** `F4` (Toggle Freecam), `F8` (Toggle Fullbright), `Z` (Hold to Zoom), `X` (Zoom Out), `C` (Zoom
    In).

---

## Requirements & Building

* **Minecraft:** `26.3` | **Mod Loader:** Fabric Loader (`>=0.20.1`) | **Java:** `25`
* **Build from Source:** Run `./gradlew build` to generate the bundled JAR and individual module JARs in `out/`.
