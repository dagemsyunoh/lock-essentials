# Lock's HUD Mod (`lock-hud`)

A sleek, highly customizable client-side HUD overhaul for **Minecraft 26.3 (Fabric)**. Lock's HUD replaces and expands vanilla status bars with compact, informative widgets, live 3D entity portraits, AppleSkin-style food previews, and full in-game layout calibration.

---

## Features Overview

### 1. Custom Health Points
* **Tiered Single-Row Hearts:** Compresses health above 20 HP onto a single clean row instead of cluttering the screen.
* **Multiplier Badge:** Displays a `2x` (or higher) multiplier badge when total health exceeds 20 HP.
* **Absorption Hearts:** Overlays golden absorption hearts directly onto the health bar.
* **Numeric Health Readout:** Optional exact HP counter displayed above the health bar.

### 2. Hunger & Saturation
* **Saturation Overlay:** Displays your hidden saturation level directly over the hunger bar.
* **Held Food Preview:** AppleSkin-style preview showing expected hunger restoration, saturation gain, and healing while holding food.
* **Numeric Hunger & Saturation:** Optional `hunger+saturation/20` readout above the hunger bar.

### 3. Mount Health
* **Custom Mount Hearts:** Replaces vanilla mount hearts with configurable styling.
* **Single-Row Heart Stacking:** Stacks mount health above 20 HP onto one row with a `2x`/`3x` badge (or toggles back to classic multi-row hearts).
* **Numeric Mount Health:** Optional exact mount HP fraction (`current/max`) above the mount health bar.

### 4. Armor & Armor Toughness
* **Tiered Single-Row Armor:** Compresses armor values above 20 AP onto a single row with an optional `2x` multiplier badge.
* **Material-Based Colors:** Dynamically tints armor icons to match your equipped armor materials.
* **Custom Toughness Bar:** Displays armor toughness shields above the hunger bar, with an option to hide empty outlines.
* **Numeric Readouts:** Optional exact numeric values above both the Armor and Toughness bars.

### 5. Experience & Locator Bar Enhancements
* **Persistent XP Bar & Level:** Keeps your XP progress bar and level visible even when the Locator Bar is active.
* **Locator Bar Overlays:** Always overlays player waypoint icons on top of the XP and Jump bars.
* **Player Heads on Locator:** Replaces colored waypoint dots with each player's 2D skin head.
* **Hazard Outline:** Renders a frost or flame border around the XP bar while freezing or burning.

### 6. Bedrock-Style Paperdoll
* **Mini 3D Player Model:** Renders a live 3D player paperdoll on your HUD.
* **Actions-Only Mode:** Optionally displays the paperdoll only while sprinting, sneaking, swimming, or gliding.
* **Full Positioning:** Configurable scale (`50%–200%`), screen anchor, and X/Y pixel offsets.

### 7. Equipment & Durability HUD
* **Live Gear Tracker:** Displays equipped armor pieces, held tools/weapons, totems, and off-hand/ammo counts.
* **Flexible Display Modes:** Cycle between **Icon Only**, **Percentage**, or **Current/Max Durability**.
* **Color-Coded Status:** Automatically shifts durability text between green, yellow, and red based on remaining condition.
* **Low Durability Alerts:** Triggers an alert when gear drops below a configurable threshold (`5%–50%`) and repeats every configurable percentage step (`1%–50%`).

### 8. Held Item Tooltip
* **Rich Hotbar Switch Cards:** Briefly displays an elevated, chamfered info card above the hotbar when switching items or slots.
* **Visual Food & Effect Rows:** Shows hunger shanks, saturation overlays, instant heal/damage hearts, absorption hearts, and regeneration/poison/wither heart-per-second rates.
* **Configurable Text & Effects:**
  * Toggle vanilla `"When Applied:"` absorption text instead of golden absorption hearts.
  * Hide regeneration, poison, and wither `/sec` rate indicators.
  * Hide status effect lines from the held-item tooltip.
* **Customizable Layout:** Configurable scale (`50%–200%`) and X/Y offsets, with automatic clearance above survival status and contextual bars.

### 9. Status Effects HUD
* **Compact Effect Cards:** Renders active status effects on your HUD with customizable screen anchors, offsets, and scale (`50%–200%`).
* **Timer Display Modes:** Switch between a shrinking **Bar**, **MM:SS Timer** text, or **Both**.

### 10. Item Pickup Notifier
* **Recent Loot Feed:** Displays a clean feed of newly collected items on screen.
* **Duplicate Stacking:** Combines repeated pickups of the same item into a single updating row.
* **Customizable Placement:** Configurable scale (`50%–200%`), screen anchor, and X/Y offsets.

### 11. World Info Panel
* **At-a-Glance Navigation:** Displays **X/Y/Z Coordinates**, **Biome**, **8-Point Cardinal Direction** (full name like `North` or initial like `N`), **World Day Counter**, and **24-Hour In-Game Clock**.
* **No-Clock Dimension Fallback:** Displays either the current **Dimension** name or `--:--` in dimensions without a day/night cycle.
* **Immersion Mode (`Require Items`):** Optionally requires carrying a **Map**, **Compass**, or **Clock** in your inventory to reveal each corresponding row, with optional item icons beside each line.

### 12. Target Block & Entity Info HUD + Portrait Calibration
* **Block Inspection:** Shows targeted block info, required harvest tool, and a check indicating whether your held item can harvest it.
* **Entity Inspection:** Displays targeted mob/player name, health, armor, status effects, and a live 3D entity portrait.
* **Health & Hostility Styling:** Switch between a segmented **Health Bar** or **Single-Row Hearts**, and color bars either by HP percentage or customizable **Friendly / Neutral / Hostile** color presets.
* **In-Game Entity Portrait Calibration Studio (`EntityPortraitConfigScreen`):**
  * Automatically opens to the mob under your crosshair (or browse all adult and baby variants).
  * Adjust **Scale**, **Shift X**, **Shift Y**, **Bottom Drop**, **Look X**, and **Look Y** with live 3D previews (hold `SHIFT` for `5x` steps).
  * **Smart Auto-Grouped Categories:** Edit shared presets across mob families (e.g., *Horse Variants*, *Slime Variants*, *Baby Zombie Variants*) or create and manage your own custom groups.

---

## Configuration & Controls

* **In-Game Settings Menu:** Press the configured **Open HUD Config Key** (or open via **Mod Menu**) to search settings, toggle features, adjust sliders/offsets, or reset individual options to defaults.
* **Config Files:** All settings are saved automatically in `.minecraft/config/`:
  * `lock-hud.json` — Main HUD toggles, colors, scales, anchors, and offsets.
  * `lock-hud-portraits.json` — Per-entity and baby-variant 3D portrait calibration values.
  * `lock-hud-portrait-groups.json` — Custom and auto-grouped entity portrait categories.

---

## Requirements

* **Minecraft:** `26.3`
* **Mod Loader:** Fabric Loader
* **Dependencies:** Fabric API *(Mod Menu optional for config screen access from the mods list)*
