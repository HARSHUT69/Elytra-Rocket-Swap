package com.elytraswapper;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

public class ElytraSwapperClient implements ClientModInitializer {

    private static KeyMapping toggleKey;
    private static boolean enabled = false;
    private static boolean wasJumpDown = false;
    private static boolean wasGliding = false;
    private static int chestplateSlot = -1; // inventory index jahan chestplate rakhi gayi

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("elytraswapper", "main"));
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.elytraswapper.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, category));

        ClientTickEvents.END_CLIENT_TICK.register(ElytraSwapperClient::tick);
    }

    private static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null) {
            enabled = false;
            wasJumpDown = false;
            wasGliding = false;
            chestplateSlot = -1;
            while (toggleKey.consumeClick()) { }
            return;
        }

        while (toggleKey.consumeClick()) {
            toggle(mc, p);
        }

        boolean jump = mc.options.keyJump.isDown();
        boolean gliding = p.isFallFlying();

        if (enabled && mc.screen == null && jump && !wasJumpDown && gliding && wasGliding) {
            launchRocket(mc, p);
        }

        wasJumpDown = jump;
        wasGliding = gliding;
    }

    // ---------- toggle ----------
    private static void toggle(Minecraft mc, LocalPlayer p) {
        if (!enabled) {
            if (!wearingElytra(p)) {
                int slot = findElytra(p);
                if (slot < 0) {
                    msg(p, "Elytra Swapper: no usable elytra found!", ChatFormatting.RED);
                    return;
                }
                swapChest(mc, p, slot);
                chestplateSlot = slot; // chestplate ab isi slot me aa gayi
            } else {
                chestplateSlot = -1;
            }
            enabled = true;
            msg(p, "Elytra Swapper: ON", ChatFormatting.AQUA);
        } else {
            enabled = false;
            if (wearingElytra(p)) {
                int slot = findChestplate(p);
                if (slot >= 0) {
                    swapChest(mc, p, slot);
                } else {
                    msg(p, "Elytra Swapper: no chestplate found to swap back!", ChatFormatting.RED);
                }
            }
            chestplateSlot = -1;
            msg(p, "Elytra Swapper: OFF", ChatFormatting.AQUA);
        }
    }

    private static void msg(LocalPlayer p, String text, ChatFormatting color) {
        p.displayClientMessage(Component.literal(text).withStyle(color), false);
    }

    // ---------- item helpers ----------
    private static boolean wearingElytra(LocalPlayer p) {
        return p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
    }

    private static boolean usableElytra(ItemStack s) {
        return s.is(Items.ELYTRA) && s.getDamageValue() < s.getMaxDamage() - 1;
    }

    private static boolean isChestplate(ItemStack s) {
        if (s.isEmpty() || s.is(Items.ELYTRA)) return false;
        var eq = s.get(DataComponents.EQUIPPABLE);
        return eq != null && eq.slot() == EquipmentSlot.CHEST;
    }

    private static int findElytra(LocalPlayer p) {
        for (int i = 0; i < 36; i++) {
            if (usableElytra(p.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private static int findChestplate(LocalPlayer p) {
        if (chestplateSlot >= 0 && isChestplate(p.getInventory().getItem(chestplateSlot))) {
            return chestplateSlot;
        }
        for (int i = 0; i < 36; i++) {
            if (isChestplate(p.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private static int findRocket(LocalPlayer p) {
        if (p.getOffhandItem().is(Items.FIREWORK_ROCKET)) return 40;
        int sel = p.getInventory().getSelectedSlot();
        if (p.getInventory().getItem(sel).is(Items.FIREWORK_ROCKET)) return sel;
        for (int i = 0; i < 36; i++) {
            if (p.getInventory().getItem(i).is(Items.FIREWORK_ROCKET)) return i;
        }
        return -1;
    }

    // inventory index (0-8 hotbar, 9-35 main) -> InventoryMenu slot id
    private static int menuSlot(int invIndex) {
        return invIndex < 9 ? 36 + invIndex : invIndex;
    }

    // ---------- actions ----------
    // Armor chest slot (menu slot 6) ko inventory slot ke saath swap karta hai (3 pickup clicks)
    private static void swapChest(Minecraft mc, LocalPlayer p, int invIndex) {
        int id = p.inventoryMenu.containerId;
        int slot = menuSlot(invIndex);
        mc.gameMode.handleInventoryMouseClick(id, slot, 0, ClickType.PICKUP, p);
        mc.gameMode.handleInventoryMouseClick(id, 6, 0, ClickType.PICKUP, p);
        mc.gameMode.handleInventoryMouseClick(id, slot, 0, ClickType.PICKUP, p);
    }

    private static void launchRocket(Minecraft mc, LocalPlayer p) {
        int found = findRocket(p);
        if (found < 0) return;

        if (found == 40) {
            mc.gameMode.useItem(p, InteractionHand.OFF_HAND);
            return;
        }

        int sel = p.getInventory().getSelectedSlot();
        if (found == sel) {
            mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            return;
        }

        // rocket ko selected hotbar slot se swap -> use -> wapas swap
        int id = p.inventoryMenu.containerId;
        int slot = menuSlot(found);
        mc.gameMode.handleInventoryMouseClick(id, slot, sel, ClickType.SWAP, p);
        mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
        mc.gameMode.handleInventoryMouseClick(id, slot, sel, ClickType.SWAP, p);
    }
}
