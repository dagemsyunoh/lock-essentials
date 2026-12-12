package com.lockjinns.inventory.client.mixin;

import com.lockjinns.inventory.client.handler.AbstractContainerScreenQuickCraftAccessor;
import com.lockjinns.inventory.client.handler.InventorySortingHandler;
import com.lockjinns.inventory.client.handler.SlotLockingHandler;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenSortingMixin<T extends AbstractContainerMenu> extends Screen implements AbstractContainerScreenQuickCraftAccessor {
    @Shadow
    @Final
    protected T menu;

    @Shadow
    @Nullable
    protected Slot hoveredSlot;

    @Shadow
    @Final
    protected java.util.Set<Slot> quickCraftSlots;

    @Shadow
    protected boolean isQuickCrafting;
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Shadow
    @Final
    protected int imageWidth;
    @Shadow
    @Final
    protected int imageHeight;
    @Shadow
    private int quickCraftingButton;
    @Shadow
    private boolean skipNextRelease;

    protected AbstractContainerScreenSortingMixin(Component title) {
        super(title);
    }

    @org.spongepowered.asm.mixin.gen.Invoker("getHoveredSlot")
    protected abstract @Nullable Slot lockInventory$invokeGetHoveredSlot(double x, double y);

    @Override
    public void lockInventory$disableQuickCrafting(int button) {
        if (this.isQuickCrafting && this.quickCraftingButton == button) {
            this.isQuickCrafting = false;
            this.quickCraftSlots.clear();
            this.skipNextRelease = true;
        }
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void lockInventory$onScreenInit(CallbackInfo ci) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        SlotLockingHandler.onScreenOpened();
        InventorySortingHandler.onScreenOpened(screen);
    }

    @Inject(method = "extractSlots", at = @At("HEAD"))
    private void lockInventory$renderSlotBackgrounds(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        SlotLockingHandler.renderSlotBackgrounds(graphics, this.menu, this.hoveredSlot, 0, 0);
        InventorySortingHandler.renderSlotBackgrounds(graphics, screen, this.menu, 0, 0);
    }

    @org.spongepowered.asm.mixin.injection.Redirect(
            method = "extractSlot",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V"
            )
    )
    private void lockInventory$renderEvenDistributeSlotPreview(
            GuiGraphicsExtractor instance,
            net.minecraft.client.gui.Font font,
            net.minecraft.world.item.ItemStack itemStack,
            int x,
            int y,
            @Nullable String countText,
            GuiGraphicsExtractor graphics,
            Slot slot
    ) {
        int previewTotal = InventorySortingHandler.getEvenDistributePreviewTotal(slot, this.menu.getCarried());
        net.minecraft.world.item.ItemStack displayStack = itemStack;
        String displayCount = countText;
        if (previewTotal > 0) {
            net.minecraft.world.item.ItemStack carried = this.menu.getCarried();
            if (itemStack.isEmpty()) {
                instance.item(carried, x, y);
            }
            displayStack = carried.copyWithCount(previewTotal);
            displayCount = previewTotal > 1 ? String.valueOf(previewTotal) : "";
        }
        instance.itemDecorations(font, displayStack, x, y, displayCount);
    }

    @Inject(method = "extractSlots", at = @At("TAIL"))
    private void lockInventory$renderSortingWidgets(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        SlotLockingHandler.renderSlotForegrounds(graphics, this.menu, 0, 0);
        graphics.pose().pushMatrix();
        graphics.pose().translate(-this.leftPos, -this.topPos);
        InventorySortingHandler.renderForeground(
                graphics,
                screen,
                this.menu,
                this.font,
                this.leftPos,
                this.topPos,
                this.imageWidth,
                this.imageHeight,
                mouseX,
                mouseY,
                0.0f
        );
        graphics.pose().popMatrix();
    }

    @Inject(method = "extractTooltip", at = @At("HEAD"))
    private void lockInventory$renderSortingTooltips(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        InventorySortingHandler.renderButtonTooltips(graphics, this.menu, this.font, mouseX, mouseY);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void lockInventory$onMouseClicked(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        Slot liveSlot = this.lockInventory$invokeGetHoveredSlot(event.x(), event.y());
        if (SlotLockingHandler.handleMouseClicked(this.menu, liveSlot, event)
                || InventorySortingHandler.handleMouseClicked(screen, this.menu, liveSlot, event)) {
            this.setDragging(true);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
    private void lockInventory$onMouseDragged(MouseButtonEvent event, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        Slot liveSlot = this.lockInventory$invokeGetHoveredSlot(event.x(), event.y());
        if (InventorySortingHandler.handleMouseDragged(screen, this.menu, liveSlot)
                || SlotLockingHandler.handleMouseDragged(liveSlot)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void lockInventory$onMouseReleased(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
        SlotLockingHandler.handleMouseReleased();
        if (InventorySortingHandler.handleMouseReleased()) {
            cir.setReturnValue(true);
        }
    }

    @org.spongepowered.asm.mixin.injection.Redirect(
            method = "extractCarriedItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;getCarried()Lnet/minecraft/world/item/ItemStack;"
            )
    )
    private net.minecraft.world.item.ItemStack lockInventory$previewCarriedCount(AbstractContainerMenu menu) {
        net.minecraft.world.item.ItemStack stack = menu.getCarried();
        int remainder = InventorySortingHandler.getEvenDistributeCursorRemainder(stack);
        if (remainder >= 0 && remainder != stack.getCount()) {
            return remainder == 0 ? net.minecraft.world.item.ItemStack.EMPTY : stack.copyWithCount(remainder);
        }
        return stack;
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void lockInventory$onMouseScrolled(double x, double y, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
        if (InventorySortingHandler.handleMouseScrolled((AbstractContainerScreen<?>) (Object) this, this.menu, this.hoveredSlot, scrollY)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void lockInventory$onKeyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        if (SlotLockingHandler.handleKeyPressed(this.hoveredSlot, event)
                || InventorySortingHandler.handleKeyPressed(screen, this.menu, this.hoveredSlot, event)) {
            cir.setReturnValue(true);
        }
    }

    @Override
    public boolean charTyped(@org.jspecify.annotations.NonNull CharacterEvent event) {
        if (InventorySortingHandler.handleCharTyped((AbstractContainerScreen<?>) (Object) this, event)) {
            return true;
        }
        return super.charTyped(event);
    }
}
