package com.lockjinns.client;

import com.lockjinns.client.config.HudAnchor;
import com.lockjinns.client.config.HudConfig;
import com.lockjinns.client.config.HudConfigScreen;
import com.lockjinns.client.hud.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import net.minecraft.client.gui.contextualbar.ExperienceBar;
import net.minecraft.client.gui.contextualbar.LocatorBar;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.WaypointStyle;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.waypoints.PartialTickSupplier;
import net.minecraft.world.waypoints.TrackedWaypoint;
import net.minecraft.world.waypoints.Waypoint;

public class LockSHUDClient implements ClientModInitializer {
	private static final KeyMapping.Category HUD_CATEGORY =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath("lock-hud", "general"));
	public static KeyMapping openConfigKey;

	@Override
	public void onInitializeClient() {
		HudConfig.load();

		openConfigKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.lock-hud.config",
				InputConstants.Type.KEYBOARD,
				InputConstants.KEY_H,
				HUD_CATEGORY
		));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openConfigKey.consumeClick()) {
				client.gui.setScreen(new HudConfigScreen(client.gui.screen()));
			}
			CustomHealthHud.tick();
			CustomHungerHud.tick();
			PaperdollHud.tick(client);
			PickupNotifierHud.tick(client);
			HeldItemTooltipHud.tick(client);
			DurabilityWarningHud.tick(client);
		});

		HudElementRegistry.replaceElement(VanillaHudElements.HEALTH_BAR, original -> (graphics, tickCounter) -> {
			if (HudConfig.INSTANCE.healthEnabled) {
				CustomHealthHud.render(graphics, tickCounter);
			} else {
				original.extractRenderState(graphics, tickCounter);
			}
		});

		HudElementRegistry.replaceElement(VanillaHudElements.ARMOR_BAR, original -> (graphics, tickCounter) -> {
			if (HudConfig.INSTANCE.armorEnabled) {
				CustomArmorHud.render(graphics, tickCounter);
			} else {
				original.extractRenderState(graphics, tickCounter);
			}
		});

		HudElementRegistry.replaceElement(VanillaHudElements.FOOD_BAR, original -> (graphics, tickCounter) -> {
			if (HudConfig.INSTANCE.hungerEnabled) {
				CustomHungerHud.render(graphics, tickCounter);
			} else {
				original.extractRenderState(graphics, tickCounter);
			}
		});

		HudElementRegistry.replaceElement(VanillaHudElements.MOUNT_HEALTH, original -> (graphics, tickCounter) -> {
			if (HudConfig.INSTANCE.mountHealthEnabled) {
				CustomMountHealthHud.render(graphics);
			} else if (HudConfig.INSTANCE.hungerEnabled) {
				int shiftY = HudConfig.INSTANCE.hungerNumericText ? -17 : -10;
				graphics.pose().pushMatrix();
				graphics.pose().translate(0.0f, (float) shiftY);
				original.extractRenderState(graphics, tickCounter);
				graphics.pose().popMatrix();
			} else {
				original.extractRenderState(graphics, tickCounter);
			}
		});

				HudElementRegistry.replaceElement(VanillaHudElements.MOB_EFFECTS, original -> (graphics, tickCounter) -> {
			if (HudConfig.INSTANCE.effectsEnabled) {
				StatusEffectBarsHud.render(graphics, tickCounter);
			} else {
				original.extractRenderState(graphics, tickCounter);
			}
		});

		HudElementRegistry.replaceElement(VanillaHudElements.HELD_ITEM_TOOLTIP, original -> (graphics, tickCounter) -> {
			if (!HudConfig.INSTANCE.heldItemTooltipEnabled) {
				original.extractRenderState(graphics, tickCounter);
			}
		});

		HudElementRegistry.replaceElement(VanillaHudElements.BOSS_BAR, original -> (graphics, tickCounter) -> {
			TargetInfoHud.activeBossBarBottomY = resolveBossBarBottomY(original, graphics.guiHeight());
			original.extractRenderState(graphics, tickCounter);
		});


		final ExperienceBar overlayExperienceBar = new ExperienceBar(Minecraft.getInstance());
		final LocatorBar vanillaLocatorBar = new LocatorBar(Minecraft.getInstance());

		// Stage 1: Base contextual bar (Jump Bar / Locator background / Vanilla fallback)
		HudElementRegistry.replaceElement(VanillaHudElements.INFO_BAR, original -> (graphics, tickCounter) -> {
			HudConfig cfg = HudConfig.INSTANCE;
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null || mc.gameMode == null) {
				original.extractRenderState(graphics, tickCounter);
				return;
			}

			boolean showExp = cfg.alwaysShowExpAndLevel;
			boolean showLoc = cfg.alwaysShowLocator;
			boolean hasWaypoints = mc.player.connection.getWaypointManager().hasWaypoints();
			boolean onJumpMount = mc.player.jumpableVehicle() != null;
			boolean chargingJump = onJumpMount && mc.player.getJumpRidingScale() > 0.0f;

			// Case A: Both OFF -> pure vanilla mechanics
			if (!showExp && !showLoc) {
				original.extractRenderState(graphics, tickCounter);
				return;
			}

			// Case B: Show EXP ON, Show Locator OFF -> Jump bar only while charging jump
			if (showExp && !showLoc) {
				if (chargingJump) {
					original.extractRenderState(graphics, tickCounter);
				}
				return;
			}

			// Case C: Show EXP OFF, Show Locator ON -> Vanilla bar switching (Jump -> XP on gain -> Locator -> XP)
			if (!showExp) {
				int expElapsed = mc.player.tickCount - mc.player.experienceDisplayStartTick;
				boolean vanillaShowingExp = mc.player.experienceDisplayStartTick > 0 && expElapsed >= 0 && expElapsed < 100;
				if (hasWaypoints && !chargingJump && !vanillaShowingExp && cfg.locatorPlayerHeads) {
					graphics.blitSprite(
							RenderPipelines.GUI_TEXTURED,
							Identifier.withDefaultNamespace("hud/locator_bar_background"),
							(graphics.guiWidth() - 182) / 2,
							graphics.guiHeight() - 29,
							182,
							5
					);
				} else {
					original.extractRenderState(graphics, tickCounter);
				}
				return;
			}

			// Case D: Both ON -> Jump bar renders behind when charging jump
			if (chargingJump) {
				original.extractRenderState(graphics, tickCounter);
			}
		});

		// Stage 2: Dedicated XP Bar & Locator Icons layers (attached AFTER INFO_BAR so they always render on top of the Jump Bar)
		HudElementRegistry.attachElementAfter(
				VanillaHudElements.INFO_BAR,
				Identifier.fromNamespaceAndPath("lock-hud", "exp_and_locator_overlay"),
				(graphics, tickCounter) -> {
					HudConfig cfg = HudConfig.INSTANCE;
					Minecraft mc = Minecraft.getInstance();
					if (mc.player == null || mc.gameMode == null) return;

					boolean showExp = cfg.alwaysShowExpAndLevel;
					boolean showLoc = cfg.alwaysShowLocator;
					if (!showExp && !showLoc) return;

					boolean hasWaypoints = mc.player.connection.getWaypointManager().hasWaypoints();
					boolean onJumpMount = mc.player.jumpableVehicle() != null;
					boolean chargingJump = onJumpMount && mc.player.getJumpRidingScale() > 0.0f;

					boolean shouldRenderExpBar = showExp && !(chargingJump && !showLoc);
					if (shouldRenderExpBar) {
						renderExperienceBarLayer(mc, graphics, tickCounter, overlayExperienceBar, !chargingJump);
					}

					boolean shouldRenderLocatorIcons = hasWaypoints && (showLoc || !chargingJump);
					if (shouldRenderLocatorIcons) {
						renderLocatorIconsLayer(mc, graphics, tickCounter, cfg, vanillaLocatorBar);
					}
				}
		);

		// Stage 3: Ensure XP level always uses vanilla's centered font (never tiny_numbers)
		HudElementRegistry.replaceElement(VanillaHudElements.EXPERIENCE_LEVEL, original -> (graphics, tickCounter) -> {
			HudConfig cfg = HudConfig.INSTANCE;
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null || mc.gameMode == null) {
				original.extractRenderState(graphics, tickCounter);
				return;
			}

			boolean showExp = cfg.alwaysShowExpAndLevel;
			if (!showExp) {
				original.extractRenderState(graphics, tickCounter);
				return;
			}

			if (mc.gameMode.hasExperience() && mc.player.experienceLevel > 0) {
				boolean hasWaypoints = mc.player.connection.getWaypointManager().hasWaypoints();
				int levelLiftY = hasWaypoints ? -4 : 0;
				graphics.pose().pushMatrix();
				graphics.pose().translate(0.0f, (float) levelLiftY);
				ContextualBar.extractExperienceLevel(graphics, mc.font, mc.player.experienceLevel);
				graphics.pose().popMatrix();
			}
		});

		HudElementRegistry.attachElementAfter(
				VanillaHudElements.HOTBAR,
				Identifier.fromNamespaceAndPath("lock-hud", "modular_overlays"),
				(graphics, tickCounter) -> {
					HudConfig cfg = HudConfig.INSTANCE;
					float targetScale = 0.75f * (Mth.clamp(cfg.targetInfoScale, 50, 200) / 100.0f);
					float worldInfoScale = 0.80f * (Mth.clamp(cfg.infoPanelScale, 50, 200) / 100.0f);
					float durabilityScale = Mth.clamp(cfg.durabilityScale, 50, 200) / 100.0f;
					float pickupScale = Mth.clamp(cfg.pickupScale, 50, 200) / 100.0f;

					renderScaledHud(graphics, cfg.targetInfoAnchor, targetScale, () -> TargetInfoHud.render(graphics, tickCounter));
					renderScaledHud(graphics, cfg.infoPanelAnchor, worldInfoScale, () -> WorldInfoHud.render(graphics, tickCounter));
					PaperdollHud.render(graphics, tickCounter);
					renderScaledHud(graphics, cfg.durabilityAnchor, durabilityScale, () -> EquipmentDurabilityHud.render(graphics, tickCounter));
					EquipmentDurabilityHud.renderOffhandOverlay(graphics);
					HeldItemTooltipHud.render(graphics);
					DurabilityWarningHud.render(graphics);
					renderScaledHud(graphics, cfg.pickupAnchor, pickupScale, () -> PickupNotifierHud.render(graphics, tickCounter));
				}
		);
	}

	private static void renderExperienceBarLayer(
			Minecraft mc,
			GuiGraphicsExtractor graphics,
			DeltaTracker tickCounter,
			ExperienceBar overlayExperienceBar,
			boolean drawBackground
	) {
		if (mc.player == null || mc.gameMode == null || !mc.gameMode.hasExperience()) {
			return;
		}
		if (drawBackground) {
			overlayExperienceBar.extractBackground(graphics, tickCounter);
		}
		overlayExperienceBar.extractRenderState(graphics, tickCounter);
	}

	private static void renderLocatorIconsLayer(
			Minecraft mc,
			GuiGraphicsExtractor graphics,
			DeltaTracker tickCounter,
			HudConfig cfg,
			LocatorBar vanillaLocatorBar
	) {
		if (cfg.locatorPlayerHeads) {
			renderDistanceScaledLocatorHeads(mc, graphics, tickCounter);
		} else {
			vanillaLocatorBar.extractRenderState(graphics, tickCounter);
		}
	}
	private static void renderScaledHud(
			GuiGraphicsExtractor graphics,
			HudAnchor anchor,
			float scale,
			Runnable renderCall
	) {
		if (Math.abs(scale - 1.0f) < 0.001f) {
			renderCall.run();
			return;
		}
		int w = graphics.guiWidth();
		int h = graphics.guiHeight();
		String name = anchor.name();
		float pivotX = name.contains("RIGHT") ? (float) w : (name.contains("CENTER") ? w / 2.0f : 0.0f);
		float pivotY = name.contains("BOTTOM") ? (float) h : (name.startsWith("MIDDLE") ? h / 2.0f : 0.0f);
		graphics.pose().pushMatrix();
		graphics.pose().translate(pivotX, pivotY);
		graphics.pose().scale(scale, scale);
		graphics.pose().translate(-pivotX, -pivotY);
		renderCall.run();
		graphics.pose().popMatrix();
	}
	private static void renderDistanceScaledLocatorHeads(
			Minecraft mc,
			GuiGraphicsExtractor graphics,
			DeltaTracker deltaTracker
	) {
		Entity cameraEntity = mc.getCameraEntity();
		if (cameraEntity == null || mc.player == null) {
			return;
		}
		int top = graphics.guiHeight() - 29;
		Level level = cameraEntity.level();
		TickRateManager tickRateManager = level.tickRateManager();
		PartialTickSupplier partialTickSupplier =
				(entity) -> deltaTracker.getGameTimeDeltaPartialTick(!tickRateManager.isEntityFrozen(entity));
		mc.player.connection.getWaypointManager().forEachWaypoint(cameraEntity, (waypoint) -> {
			if (waypoint.id().left().map((uuid) -> uuid.equals(cameraEntity.getUUID())).orElse(false)) {
				return;
			}
			double angle = waypoint.yawAngleToCamera(level, mc.gameRenderer.mainCamera(), partialTickSupplier);
			if (angle <= -60.0 || angle > 60.0) {
				return;
			}
			float distance = Mth.sqrt((float) waypoint.distanceSquared(cameraEntity));
// Shrink smoothly from 1.0x (<= 16 blocks) down to 0.45x (>= 250 blocks)
			float distFactor = Mth.clamp((distance - 16.0f) / 234.0f, 0.0f, 1.0f);
			float iconScale = Mth.lerp(distFactor, 1.0f, 0.45f);
			int screenMiddle = Mth.ceil((float) (graphics.guiWidth() - 9) / 2.0f);
			Waypoint.Icon icon = waypoint.icon();
			WaypointStyle style = mc.gui.hud.getWaypointStyles().get(icon.style);
			Identifier sprite = style.sprite(distance);
			int color = icon.color.orElseGet(() -> waypoint.id().map(
					(uuid) -> ARGB.setBrightness(ARGB.color(255, uuid.hashCode()), 0.9f),
					(name) -> ARGB.setBrightness(ARGB.color(255, name.hashCode()), 0.9f)
			));
			int dotPosition = Mth.floor(angle * 173.0 / 2.0 / 60.0);
			float centerX = screenMiddle + dotPosition + 4.5f;
			float centerY = top + 2.5f;
			graphics.pose().pushMatrix();
			graphics.pose().translate(centerX, centerY);
			graphics.pose().scale(iconScale, iconScale);
			graphics.blitSprite(
					RenderPipelines.GUI_TEXTURED,
					sprite,
					-4,
					-4,
					9,
					9,
					color
			);
			TrackedWaypoint.PitchDirection pitchDirection =
					waypoint.pitchDirectionToCamera(level, mc.gameRenderer, partialTickSupplier);
			if (pitchDirection != TrackedWaypoint.PitchDirection.NONE) {
				int arrowTop = (pitchDirection == TrackedWaypoint.PitchDirection.DOWN) ? 6 : -6;
				Identifier arrowSprite = (pitchDirection == TrackedWaypoint.PitchDirection.DOWN)
						? Identifier.withDefaultNamespace("hud/locator_bar_arrow_down")
						: Identifier.withDefaultNamespace("hud/locator_bar_arrow_up");
				graphics.blitSprite(
						RenderPipelines.GUI_TEXTURED,
						arrowSprite,
						-3,
						arrowTop - 2,
						7,
						5
				);
			}
			graphics.pose().popMatrix();
		});
	}

	private static java.lang.reflect.Field bossOverlayRefField = null;
	private static java.lang.reflect.Field bossEventsMapField = null;
	private static boolean bossBarFieldsChecked = false;

	private static int resolveBossBarBottomY(Object bossBarElement, int screenHeight) {
		try {
			Object hud = Minecraft.getInstance().gui.hud;
			if (hud == null) return 0;
			if (!bossBarFieldsChecked) {
				bossBarFieldsChecked = true;
				for (java.lang.reflect.Field f : hud.getClass().getDeclaredFields()) {
					if (net.minecraft.client.gui.components.BossHealthOverlay.class.isAssignableFrom(f.getType())) {
						f.setAccessible(true);
						bossOverlayRefField = f;
						Object val = f.get(hud);
						if (val != null) {
							for (java.lang.reflect.Field bf : val.getClass().getDeclaredFields()) {
								if (java.util.Map.class.isAssignableFrom(bf.getType())) {
									bf.setAccessible(true);
									bossEventsMapField = bf;
									break;
								}
							}
						}
						break;
					}
				}
			}
			if (bossOverlayRefField != null && bossEventsMapField != null) {
				Object overlay = bossOverlayRefField.get(hud);
				if (overlay != null) {
					java.util.Map<?, ?> events = (java.util.Map<?, ?>) bossEventsMapField.get(overlay);
					if (events != null && !events.isEmpty()) {
						return Math.min(12 + events.size() * 19, screenHeight / 3);
					}
				}
			}
		} catch (Exception ignored) {
		}
		return 0;
	}
}