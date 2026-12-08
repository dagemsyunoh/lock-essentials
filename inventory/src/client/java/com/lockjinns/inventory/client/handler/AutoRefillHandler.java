package com.lockjinns.inventory.client.handler;

import com.lockjinns.inventory.client.config.InventoryConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.*;

public final class AutoRefillHandler {
    // 0..8 = hotbar, 9 = offhand, 10..13 = armor (FEET, LEGS, CHEST, HEAD)
    private static final int TRACKED_SLOTS = 14;
    private static final ItemStack[] PREVIOUS_STACKS = new ItemStack[TRACKED_SLOTS];
    private static final int[] ARMOR_SWAP_COOLDOWN = new int[4];
    private static LocalPlayer trackedPlayer = null;
    private static int lastSelectedSlot = -1;
    private static int suppressTicks = 0;

    static {
        Arrays.fill(PREVIOUS_STACKS, ItemStack.EMPTY);
    }

    private AutoRefillHandler() {
    }

    public static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        MultiPlayerGameMode gameMode = mc.gameMode;
        InventoryConfig cfg = InventoryConfig.INSTANCE;

        if (player == null || gameMode == null || !cfg.autoRefillEnabled || player.isCreative() || player.isSpectator()) {
            resetTracking(player);
            return;
        }

        if (trackedPlayer != player) {
            resetTracking(player);
            snapshotCurrent(player);
            return;
        }

        boolean screenOpen = mc.gui.screen() != null || !(player.containerMenu instanceof InventoryMenu);
        if (screenOpen) {
            suppressTicks = 2;
            snapshotCurrent(player);
            return;
        }

        for (int i = 0; i < ARMOR_SWAP_COOLDOWN.length; i++) {
            if (ARMOR_SWAP_COOLDOWN[i] > 0) ARMOR_SWAP_COOLDOWN[i]--;
        }

        Inventory inv = player.getInventory();
        for (int armorIdx = 0; armorIdx < 4; armorIdx++) {
            int trackedIdx = 10 + armorIdx;
            ItemStack current = getTrackedStack(player, inv, trackedIdx);
            ItemStack prev = PREVIOUS_STACKS[trackedIdx];
            if (ARMOR_SWAP_COOLDOWN[armorIdx] == 0) {
                boolean armorBroke = current.isEmpty() && !prev.isEmpty();
                boolean armorPreBreak = cfg.autoRefillBeforeBreak
                        && !current.isEmpty()
                        && current.isDamageableItem()
                        && isAtOrBelowDamageThreshold(current, cfg);
                if (armorBroke || armorPreBreak) {
                    ItemStack targetArmor = armorBroke ? prev : current;
                    if (canRefillItem(targetArmor, cfg, armorPreBreak) && !hasBindingCurse(targetArmor)) {
                        int sourceInvSlot = findArmorReplacementSlot(inv, targetArmor, armorIdx, cfg);
                        if (sourceInvSlot >= 0) {
                            performArmorSwap(gameMode, player, sourceInvSlot, armorIdx, !current.isEmpty());
                            ARMOR_SWAP_COOLDOWN[armorIdx] = 6;
                            current = getTrackedStack(player, inv, trackedIdx);
                        }
                    }
                }
            }
            PREVIOUS_STACKS[trackedIdx] = current.isEmpty() ? ItemStack.EMPTY : current.copy();
        }

        if (mc.options.keySwapOffhand.isDown()) {
            suppressTicks = 2;
            snapshotHotbarAndOffhand(player);
            return;
        }

        if (mc.options.keyDrop.isDown() && !cfg.autoRefillDroppedItems) {
            suppressTicks = 2;
            snapshotHotbarAndOffhand(player);
            return;
        }

        int selectedSlot = player.getInventory().getSelectedSlot();
        if (lastSelectedSlot != selectedSlot) {
            lastSelectedSlot = selectedSlot;
            snapshotHotbarAndOffhand(player);
            return;
        }

        if (suppressTicks > 0) {
            suppressTicks--;
            snapshotHotbarAndOffhand(player);
            return;
        }

        for (int trackedIdx = 0; trackedIdx < 10; trackedIdx++) {
            ItemStack current = getTrackedStack(player, inv, trackedIdx);
            ItemStack prev = PREVIOUS_STACKS[trackedIdx];

            if (!prev.isEmpty()) {
                boolean triggeredByPreBreak = cfg.autoRefillBeforeBreak
                        && !current.isEmpty()
                        && shouldPreBreakRefill(current, prev, cfg);
                boolean triggeredByStackThreshold = shouldStackRefill(current, prev, cfg);

                if ((triggeredByPreBreak || triggeredByStackThreshold) && canRefillItem(prev, cfg, triggeredByPreBreak)) {
                    int sourceInvSlot = findReplacementSlot(inv, prev, cfg, triggeredByPreBreak);
                    if (sourceInvSlot >= 9 && sourceInvSlot < 36) {
                        performSlotRefill(gameMode, player, sourceInvSlot, trackedIdx, !current.isEmpty());
                        current = getTrackedStack(player, inv, trackedIdx);
                    }
                }
            }

            PREVIOUS_STACKS[trackedIdx] = current.isEmpty() ? ItemStack.EMPTY : current.copy();
        }
    }

    private static boolean shouldStackRefill(ItemStack current, ItemStack prev, InventoryConfig cfg) {
        if (current.isEmpty()) {
            return true;
        }
        int threshold = Math.max(0, cfg.autoRefillStackThreshold);
        if (threshold == 0) {
            return false;
        }
        if (!ItemStack.isSameItemSameComponents(current, prev)) {
            return false;
        }
        return current.getCount() <= threshold && prev.getCount() > current.getCount() && current.getMaxStackSize() > 1;
    }

    private static boolean shouldPreBreakRefill(ItemStack current, ItemStack prev, InventoryConfig cfg) {
        if (!current.isDamageableItem() || !prev.isDamageableItem()) {
            return false;
        }
        if (!current.is(prev.getItem())) {
            return false;
        }
        if (current.getDamageValue() <= prev.getDamageValue()) {
            return false;
        }
        if (!canRefillItem(current, cfg, true)) {
            return false;
        }
        return isAtOrBelowDamageThreshold(current, cfg);
    }

    private static boolean isAtOrBelowDamageThreshold(ItemStack stack, InventoryConfig cfg) {
        int maxDamage = stack.getMaxDamage();
        if (maxDamage <= 0) return false;
        int remaining = Math.max(0, maxDamage - stack.getDamageValue());
        int threshold = Math.clamp(cfg.autoRefillDamageThreshold, 1, 100);
        if (cfg.autoRefillDamagePercentage) {
            float pct = (remaining * 100.0f) / (float) maxDamage;
            return pct <= threshold;
        }
        return remaining <= threshold;
    }

    private static ItemStack getTrackedStack(LocalPlayer player, Inventory inv, int trackedIdx) {
        if (trackedIdx < 9) {
            return inv.getItem(trackedIdx);
        }
        if (trackedIdx == 9) {
            return player.getOffhandItem();
        }
        return switch (trackedIdx - 10) {
            case 0 -> player.getItemBySlot(EquipmentSlot.FEET);
            case 1 -> player.getItemBySlot(EquipmentSlot.LEGS);
            case 2 -> player.getItemBySlot(EquipmentSlot.CHEST);
            default -> player.getItemBySlot(EquipmentSlot.HEAD);
        };
    }

    private static void performSlotRefill(
            MultiPlayerGameMode gameMode,
            LocalPlayer player,
            int sourceInvSlot,
            int trackedIdx,
            boolean swapExisting
    ) {
        int containerId = player.inventoryMenu.containerId;
        if (trackedIdx < 9) {
            // InventoryMenu: 9..35 = main inventory, 36..44 = hotbar 0..8
            gameMode.handleContainerInput(containerId, sourceInvSlot, trackedIdx, ContainerInput.SWAP, player);
        } else {
            // InventoryMenu: slot 45 = offhand
            gameMode.handleContainerInput(containerId, sourceInvSlot, 0, ContainerInput.PICKUP, player);
            gameMode.handleContainerInput(containerId, 45, 0, ContainerInput.PICKUP, player);
            if (swapExisting && !player.inventoryMenu.getCarried().isEmpty()) {
                gameMode.handleContainerInput(containerId, sourceInvSlot, 0, ContainerInput.PICKUP, player);
            }
        }
    }

    private static int findArmorReplacementSlot(Inventory inv, ItemStack targetArmor, int armorIdxFromFeet, InventoryConfig cfg) {
        EquipmentSlot expectedSlot = switch (armorIdxFromFeet) {
            case 0 -> EquipmentSlot.FEET;
            case 1 -> EquipmentSlot.LEGS;
            case 2 -> EquipmentSlot.CHEST;
            default -> EquipmentSlot.HEAD;
        };

        int exactSlot = -1;
        int sameItemSlot = -1;
        int sameSlotArmor = -1;
        int bestExactDur = -1;
        int bestSameDur = -1;
        int bestSlotDur = -1;

        for (int i = 0; i < 36; i++) {
            int slot = (i < 27) ? (i + 9) : (i - 27); // Search main inventory (9..35) first, then hotbar (0..8)
            ItemStack candidate = inv.getItem(slot);
            if (candidate.isEmpty() || candidate.has(DataComponents.GLIDER)) continue;
            if (isBlacklisted(candidate, cfg.autoRefillBlacklist)) continue;

            var equippable = candidate.get(DataComponents.EQUIPPABLE);
            if (equippable == null || equippable.slot() != expectedSlot) continue;

            if (cfg.autoRefillBeforeBreak && candidate.isDamageableItem() && isAtOrBelowDamageThreshold(candidate, cfg)) {
                continue;
            }
            int remainingDur = candidate.isDamageableItem()
                    ? (candidate.getMaxDamage() - candidate.getDamageValue())
                    : Integer.MAX_VALUE;

            if (ItemStack.isSameItemSameComponents(candidate, targetArmor)) {
                if (remainingDur > bestExactDur) {
                    bestExactDur = remainingDur;
                    exactSlot = slot;
                }
            } else if (candidate.is(targetArmor.getItem())) {
                if (remainingDur > bestSameDur) {
                    bestSameDur = remainingDur;
                    sameItemSlot = slot;
                }
            } else if (remainingDur > bestSlotDur) {
                bestSlotDur = remainingDur;
                sameSlotArmor = slot;
            }
        }

        if (exactSlot != -1) return exactSlot;
        if (sameItemSlot != -1) return sameItemSlot;
        return sameSlotArmor;
    }

    private static void performArmorSwap(
            MultiPlayerGameMode gameMode,
            LocalPlayer player,
            int sourceInvSlot,
            int armorIdxFromFeet,
            boolean hasExistingArmor
    ) {
        // Convert PlayerInventory index (0..8 hotbar, 9..35 main) to InventoryMenu slot ID
        int menuSourceSlot = (sourceInvSlot < 9) ? (sourceInvSlot + 36) : sourceInvSlot;
        // InventoryMenu armor slots: 5 = HEAD, 6 = CHEST, 7 = LEGS, 8 = FEET
        int menuArmorSlot = 8 - armorIdxFromFeet;
        int containerId = player.inventoryMenu.containerId;

        gameMode.handleContainerInput(containerId, menuSourceSlot, 0, ContainerInput.PICKUP, player);
        gameMode.handleContainerInput(containerId, menuArmorSlot, 0, ContainerInput.PICKUP, player);
        if (hasExistingArmor) {
            gameMode.handleContainerInput(containerId, menuSourceSlot, 0, ContainerInput.PICKUP, player);
        }
        player.inventoryMenu.broadcastChanges();
    }

    private static boolean hasBindingCurse(ItemStack stack) {
        var enchantments = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            if (holder.is(Enchantments.BINDING_CURSE) && enchantments.getLevel(holder) > 0) {
                return true;
            }
        }
        return false;
    }

    private static int findReplacementSlot(Inventory inv, ItemStack target, InventoryConfig cfg, boolean requireHealthyDurability) {
        int exactSlot = -1;
        int sameItemSlot = -1;
        int bestExactDurability = -1;
        int bestSameDurability = -1;

        for (int slot = 9; slot < 36; slot++) {
            ItemStack candidate = inv.getItem(slot);
            if (candidate.isEmpty()) continue;
            if (requireHealthyDurability && candidate.isDamageableItem() && isAtOrBelowDamageThreshold(candidate, cfg)) {
                continue;
            }
            int remainingDurability = candidate.isDamageableItem()
                    ? (candidate.getMaxDamage() - candidate.getDamageValue())
                    : Integer.MAX_VALUE;

            if (ItemStack.isSameItemSameComponents(candidate, target)) {
                if (remainingDurability > bestExactDurability) {
                    bestExactDurability = remainingDurability;
                    exactSlot = slot;
                }
            } else if (candidate.is(target.getItem())) {
                if (remainingDurability > bestSameDurability) {
                    bestSameDurability = remainingDurability;
                    sameItemSlot = slot;
                }
            }
        }
        if (exactSlot != -1) return exactSlot;
        if (sameItemSlot != -1) return sameItemSlot;
        if (cfg.autoRefillAnyFood && isFoodItem(target)) {
            return findBestFoodSlot(inv, cfg);
        }
        return -1;
    }

    private static boolean isFoodItem(ItemStack stack) {
        return !stack.isEmpty() && stack.has(DataComponents.FOOD);
    }

    private static int findBestFoodSlot(Inventory inv, InventoryConfig cfg) {
        int bestSlot = -1;
        int bestNutrition = cfg.autoRefillFoodHigherHungerFirst ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        float bestSaturation = cfg.autoRefillFoodHigherHungerFirst ? -Float.MAX_VALUE : Float.MAX_VALUE;
        for (int slot = 9; slot < 36; slot++) {
            ItemStack candidate = inv.getItem(slot);
            if (!isFoodItem(candidate) || isBlacklisted(candidate, cfg.autoRefillBlacklist)) continue;
            FoodProperties food = candidate.get(DataComponents.FOOD);
            if (food == null) continue;
            int nutrition = food.nutrition();
            float saturation = food.saturation();
            boolean better = cfg.autoRefillFoodHigherHungerFirst
                    ? (nutrition > bestNutrition || (nutrition == bestNutrition && saturation > bestSaturation))
                    : (nutrition < bestNutrition || (nutrition == bestNutrition && saturation < bestSaturation));
            if (better) {
                bestNutrition = nutrition;
                bestSaturation = saturation;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    private static boolean canRefillItem(ItemStack stack, InventoryConfig cfg, boolean isPreBreakCheck) {
        if (stack.isEmpty()) return false;
        if (!cfg.autoRefillAllowLoyalty && hasLoyaltyEnchantment(stack)) {
            return false;
        }
        if (isPreBreakCheck && stack.isDamageableItem()) {
            if (cfg.autoRefillAllowUnenchantedBreak && !stack.isEnchanted()) {
                return false;
            }
            if (cfg.autoRefillAllowTierBreak) {
                InventoryConfig.BreakableGearTier gearTier = resolveGearTier(stack);
                if (gearTier != null && gearTier.ordinal() <= cfg.autoRefillMaxBreakTier.ordinal()) {
                    return false;
                }
            }
        }
        return !isBlacklisted(stack, cfg.autoRefillBlacklist);
    }

    private static InventoryConfig.BreakableGearTier resolveGearTier(ItemStack stack) {
        if (stack.is(ItemTags.WOODEN_TOOL_MATERIALS) || stack.is(Items.LEATHER_HELMET) || stack.is(Items.LEATHER_CHESTPLATE)
                || stack.is(Items.LEATHER_LEGGINGS) || stack.is(Items.LEATHER_BOOTS) || stack.is(Items.WOODEN_SWORD)
                || stack.is(Items.WOODEN_PICKAXE) || stack.is(Items.WOODEN_AXE) || stack.is(Items.WOODEN_SHOVEL)
                || stack.is(Items.WOODEN_HOE)) {
            return InventoryConfig.BreakableGearTier.WOOD_LEATHER;
        }
        if (stack.is(Items.STONE_SWORD) || stack.is(Items.STONE_PICKAXE) || stack.is(Items.STONE_AXE)
                || stack.is(Items.STONE_SHOVEL) || stack.is(Items.STONE_HOE) || stack.is(Items.CHAINMAIL_HELMET)
                || stack.is(Items.CHAINMAIL_CHESTPLATE) || stack.is(Items.CHAINMAIL_LEGGINGS) || stack.is(Items.CHAINMAIL_BOOTS)) {
            return InventoryConfig.BreakableGearTier.STONE_CHAIN;
        }
        if (stack.is(Items.COPPER_SWORD) || stack.is(Items.COPPER_PICKAXE) || stack.is(Items.COPPER_AXE)
                || stack.is(Items.COPPER_SHOVEL) || stack.is(Items.COPPER_HOE) || stack.is(Items.COPPER_HELMET)
                || stack.is(Items.COPPER_CHESTPLATE) || stack.is(Items.COPPER_LEGGINGS) || stack.is(Items.COPPER_BOOTS)) {
            return InventoryConfig.BreakableGearTier.COPPER;
        }
        if (stack.is(Items.IRON_SWORD) || stack.is(Items.IRON_PICKAXE) || stack.is(Items.IRON_AXE)
                || stack.is(Items.IRON_SHOVEL) || stack.is(Items.IRON_HOE) || stack.is(Items.IRON_HELMET)
                || stack.is(Items.IRON_CHESTPLATE) || stack.is(Items.IRON_LEGGINGS) || stack.is(Items.IRON_BOOTS)) {
            return InventoryConfig.BreakableGearTier.IRON;
        }
        if (stack.is(Items.GOLDEN_SWORD) || stack.is(Items.GOLDEN_PICKAXE) || stack.is(Items.GOLDEN_AXE)
                || stack.is(Items.GOLDEN_SHOVEL) || stack.is(Items.GOLDEN_HOE) || stack.is(Items.GOLDEN_HELMET)
                || stack.is(Items.GOLDEN_CHESTPLATE) || stack.is(Items.GOLDEN_LEGGINGS) || stack.is(Items.GOLDEN_BOOTS)) {
            return InventoryConfig.BreakableGearTier.GOLD;
        }
        if (stack.is(Items.DIAMOND_SWORD) || stack.is(Items.DIAMOND_PICKAXE) || stack.is(Items.DIAMOND_AXE)
                || stack.is(Items.DIAMOND_SHOVEL) || stack.is(Items.DIAMOND_HOE) || stack.is(Items.DIAMOND_HELMET)
                || stack.is(Items.DIAMOND_CHESTPLATE) || stack.is(Items.DIAMOND_LEGGINGS) || stack.is(Items.DIAMOND_BOOTS)) {
            return InventoryConfig.BreakableGearTier.DIAMOND;
        }
        if (stack.is(Items.NETHERITE_SWORD) || stack.is(Items.NETHERITE_PICKAXE) || stack.is(Items.NETHERITE_AXE)
                || stack.is(Items.NETHERITE_SHOVEL) || stack.is(Items.NETHERITE_HOE) || stack.is(Items.NETHERITE_HELMET)
                || stack.is(Items.NETHERITE_CHESTPLATE) || stack.is(Items.NETHERITE_LEGGINGS) || stack.is(Items.NETHERITE_BOOTS)) {
            return InventoryConfig.BreakableGearTier.NETHERITE;
        }
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (path.startsWith("wooden_") || path.startsWith("leather_"))
            return InventoryConfig.BreakableGearTier.WOOD_LEATHER;
        if (path.startsWith("stone_") || path.startsWith("chainmail_"))
            return InventoryConfig.BreakableGearTier.STONE_CHAIN;
        if (path.startsWith("copper_")) return InventoryConfig.BreakableGearTier.COPPER;
        if (path.startsWith("iron_")) return InventoryConfig.BreakableGearTier.IRON;
        if (path.startsWith("golden_") || path.startsWith("gold_")) return InventoryConfig.BreakableGearTier.GOLD;
        if (path.startsWith("diamond_")) return InventoryConfig.BreakableGearTier.DIAMOND;
        if (path.startsWith("netherite_")) return InventoryConfig.BreakableGearTier.NETHERITE;
        return null;
    }

    private static boolean hasLoyaltyEnchantment(ItemStack stack) {
        var enchantments = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            if (holder.is(Enchantments.LOYALTY) && enchantments.getLevel(holder) > 0) {
                return true;
            }
        }
        return false;
    }

    public static boolean isBlacklisted(ItemStack stack, List<String> blacklist) {
        if (blacklist == null || blacklist.isEmpty() || stack.isEmpty()) return false;
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String itemIdStr = itemId.toString().toLowerCase(Locale.ROOT);
        for (String rawEntry : blacklist) {
            if (rawEntry == null) continue;
            String trimmed = rawEntry.trim();
            if (trimmed.isEmpty()) continue;

            int bracketIdx = trimmed.indexOf('[');
            String basePart = (bracketIdx >= 0 ? trimmed.substring(0, bracketIdx) : trimmed).trim().toLowerCase(Locale.ROOT);
            String nbtPredicate = (bracketIdx >= 0 && trimmed.endsWith("]"))
                    ? trimmed.substring(bracketIdx + 1, trimmed.length() - 1).trim()
                    : "";
            if (basePart.isEmpty()) continue;

            boolean explicitTag = basePart.startsWith("#");
            String body = explicitTag ? basePart.substring(1).trim() : basePart;
            if (body.isEmpty()) continue;
            if (!body.contains(":")) {
                body = "minecraft:" + body;
            }

            boolean idOrTagMatches = false;
            if (!explicitTag && itemIdStr.equals(body)) {
                idOrTagMatches = true;
            } else {
                Identifier tagId = Identifier.tryParse(body);
                if (tagId != null) {
                    TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
                    if (stack.is(tagKey)) {
                        idOrTagMatches = true;
                    }
                }
            }

            if (!idOrTagMatches) {
                continue;
            }
            if (nbtPredicate.isEmpty() || matchesComponentPredicate(stack, nbtPredicate)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesComponentPredicate(ItemStack stack, String predicateBody) {
        String componentsStr = stack.getComponents().toString();
        String[] clauses = predicateBody.split(",");
        for (String rawClause : clauses) {
            String clause = rawClause.trim();
            if (clause.isEmpty()) continue;
            int eqIdx = clause.indexOf('=');
            if (eqIdx < 0) {
                String compName = clause.contains(":") ? clause : ("minecraft:" + clause);
                if (!componentsStr.contains(compName)) {
                    return false;
                }
            } else {
                String key = clause.substring(0, eqIdx).trim();
                String expectedVal = clause.substring(eqIdx + 1).trim();
                String compName = key.contains(":") ? key : ("minecraft:" + key);
                if (!componentsStr.contains(compName) || !componentsStr.contains(expectedVal)) {
                    return false;
                }
            }
        }
        return true;
    }

    public static List<String> getAllBlacklistSuggestions() {
        List<String> results = new ArrayList<>();
        for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item != Items.AIR) {
                results.add(id.toString());
            }
        }
        Collections.sort(results);
        return results;
    }

    public static boolean isValidBlacklistEntry(String entry) {
        if (entry == null) return false;
        String trimmed = entry.trim();
        if (trimmed.isEmpty()) return false;

        int openBracket = trimmed.indexOf('[');
        int closeBracket = trimmed.lastIndexOf(']');
        String basePart;

        if (openBracket >= 0 || closeBracket >= 0) {
            if (openBracket <= 0 || closeBracket != trimmed.length() - 1 || closeBracket <= openBracket + 1) {
                return false;
            }
            basePart = trimmed.substring(0, openBracket).trim().toLowerCase(Locale.ROOT);
            String nbtPart = trimmed.substring(openBracket + 1, closeBracket).trim();
            if (nbtPart.isEmpty() || !isBalancedNbt(nbtPart) || !areValidComponentClauses(nbtPart)) {
                return false;
            }
        } else {
            basePart = trimmed.toLowerCase(Locale.ROOT);
        }

        if (basePart.startsWith("#")) {
            String tagStr = basePart.substring(1);
            Identifier tagId = Identifier.tryParse(tagStr);
            if (tagId == null || "c".equals(tagId.getNamespace())) return false;
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
            return BuiltInRegistries.ITEM.get(tagKey).isPresent();
        } else {
            Identifier itemId = Identifier.tryParse(basePart);
            return itemId != null && BuiltInRegistries.ITEM.containsKey(itemId);
        }
    }

    private static int skipQuotedSegment(String text, int openQuoteIndex) {
        char quoteChar = text.charAt(openQuoteIndex);
        for (int i = openQuoteIndex + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                i++;
            } else if (c == quoteChar) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isBalancedNbt(String text) {
        int braces = 0;
        int brackets = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\'') {
                i = skipQuotedSegment(text, i);
                if (i < 0) return false;
            } else if (c == '{') {
                braces++;
            } else if (c == '}') {
                if (--braces < 0) return false;
            } else if (c == '[') {
                brackets++;
            } else if (c == ']') {
                if (--brackets < 0) return false;
            }
        }
        return braces == 0 && brackets == 0;
    }

    private static boolean areValidComponentClauses(String nbtBody) {
        List<String> clauses = splitTopLevelCommas(nbtBody);
        if (clauses.isEmpty()) return false;
        for (String rawClause : clauses) {
            String clause = rawClause.trim();
            if (clause.isEmpty()) return false;
            int eqIdx = clause.indexOf('=');
            String keyStr;
            if (eqIdx < 0) {
                keyStr = clause;
            } else {
                keyStr = clause.substring(0, eqIdx).trim();
                String valStr = clause.substring(eqIdx + 1).trim();
                if (valStr.isEmpty()) return false;
            }
            String fullComp = keyStr.contains(":") ? keyStr : ("minecraft:" + keyStr);
            Identifier compId = Identifier.tryParse(fullComp.toLowerCase(Locale.ROOT));
            if (compId == null || !BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(compId)) {
                return false;
            }
        }
        return true;
    }

    private static List<String> splitTopLevelCommas(String text) {
        List<String> result = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\'') {
                int endQuote = skipQuotedSegment(text, i);
                if (endQuote < 0) break;
                i = endQuote;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
            } else if (c == ',' && depth == 0) {
                result.add(text.substring(start, i));
                start = i + 1;
            }
        }
        result.add(text.substring(start));
        return result;
    }

    private static void snapshotCurrent(LocalPlayer player) {
        Inventory inv = player.getInventory();
        lastSelectedSlot = inv.getSelectedSlot();
        for (int i = 0; i < TRACKED_SLOTS; i++) {
            ItemStack s = getTrackedStack(player, inv, i);
            PREVIOUS_STACKS[i] = s.isEmpty() ? ItemStack.EMPTY : s.copy();
        }
    }

    private static void snapshotHotbarAndOffhand(LocalPlayer player) {
        Inventory inv = player.getInventory();
        lastSelectedSlot = inv.getSelectedSlot();
        for (int i = 0; i < 10; i++) {
            ItemStack s = getTrackedStack(player, inv, i);
            PREVIOUS_STACKS[i] = s.isEmpty() ? ItemStack.EMPTY : s.copy();
        }
    }

    private static void resetTracking(LocalPlayer player) {
        trackedPlayer = player;
        lastSelectedSlot = player != null ? player.getInventory().getSelectedSlot() : -1;
        suppressTicks = 0;
        Arrays.fill(PREVIOUS_STACKS, ItemStack.EMPTY);
        Arrays.fill(ARMOR_SWAP_COOLDOWN, 0);
    }
}