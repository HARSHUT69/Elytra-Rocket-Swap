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
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class ElytraSwapperClient implements ClientModInitializer {

    // ek saath kitne rocket queue me ruk sakte hain
    private static final int MAX_PENDING = 4;

    private static KeyMapping toggleKey;
    private static boolean enabled = false;
    private static boolean wasGliding = false;
    private static int chestplateSlot = -1; // inventory index jahan chestplate rakhi gayi

    // rocket queue / phases
    private static int pendingRockets = 0;
    private static int rocketPhase = 0; // 0 = idle, 1 = swap ho gaya (use baaki), 2 = use ho gaya (swap back baaki)
    private static int swapMenuSlot = -1;
    private static int swapHotbar = -1;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("elytraswapper", "main"));
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.elytraswapper.toggle", InputConstants.KEY_Y, category));

        ClientTickEvents.END_CLIENT_TICK.register(ElytraSwapperClient::tick);
    }

    private static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;

        // space ke sab clicks gin lo (tez tap bhi chhootega nahi)
        int presses = 0;
        while (mc.options.keyJump.consumeClick()) {
            presses++;
        }

        if (p == null || mc.gameMode == null) {
            enabled = false;
            wasGliding = false;
            chestplateSlot = -1;
            pendingRockets = 0;
            rocketPhase = 0;
            while (toggleKey.consumeClick()) { }
            return;
        }

        while (toggleKey.consumeClick()) {
            toggle(mc, p);
        }

        boolean gliding = p.isFallFlying();
        boolean glideStarted = gliding && !wasGliding;

        if (enabled && gliding) {
            if (glideStarted) {
                // glide shuru karne wala press rocket nahi chalata; extra press ho to chalega
                if (presses >= 2) requestRocket();
            } else if (presses > 0) {
                requestRocket();
            }
        }

        processRocketQueue(mc, p, gliding);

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
            pendingRockets = 0;
            finishRocketSwap(mc, p); // beech me swap ho raha ho to pehle wapas karo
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
        p.sendSystemMessage(Component.literal(text).withStyle(color));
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
        mc.gameMode.handleContainerInput(id, slot, 0, ContainerInput.PICKUP, p);
        mc.gameMode.handleContainerInput(id, 6, 0, ContainerInput.PICKUP, p);
        mc.gameMode.handleContainerInput(id, slot, 0, ContainerInput.PICKUP, p);
    }

    private static void requestRocket() {
        if (pendingRockets < MAX_PENDING) pendingRockets++;
    }

    // Rocket queue: swap -> use -> swap back (alag alag tick me)
    private static void processRocketQueue(Minecraft mc, LocalPlayer p, boolean gliding) {
        int id = p.inventoryMenu.containerId;

        if (rocketPhase == 1) {
            if (p.isFallFlying() && p.getInventory().getSelectedSlot() == swapHotbar) {
                mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            }
            rocketPhase = 2;
            return;
        }

        if (rocketPhase == 2) {
            mc.gameMode.handleContainerInput(id, swapMenuSlot, swapHotbar, ContainerInput.SWAP, p);
            rocketPhase = 0;
            return;
        }

        // phase 0 (idle)
        if (pendingRockets <= 0) return;
        if (!gliding) {
            pendingRockets = 0;
            return;
        }

        int found = findRocket(p);
        if (found < 0) {
            pendingRockets = 0;
            return;
        }
        pendingRockets--;

        if (found == 40) {
            mc.gameMode.useItem(p, InteractionHand.OFF_HAND);
            return;
        }

        int sel = p.getInventory().getSelectedSlot();
        if (found == sel) {
            mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            return;
        }

        // rocket ko selected hotbar slot se swap (use agle tick me)
        swapMenuSlot = menuSlot(found);
        swapHotbar = sel;
        mc.gameMode.handleContainerInput(id, swapMenuSlot, swapHotbar, ContainerInput.SWAP, p);
        rocketPhase = 1;
    }

    // swap beech me ho to turant wapas kar do
    private static void finishRocketSwap(Minecraft mc, LocalPlayer p) {
        if (rocketPhase != 0) {
            int id = p.inventoryMenu.containerId;
            mc.gameMode.handleContainerInput(id, swapMenuSlot, swapHotbar, ContainerInput.SWAP, p);
            rocketPhase = 0;
        }
    }
}
