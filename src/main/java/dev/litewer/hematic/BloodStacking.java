package dev.litewer.hematic;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraft.util.NonNullList;

/**
 * Keeps stackable items stackable even when their Hematic per-pixel blood NBT
 * differs. Vanilla rejects merging stacks whose NBT differs, so after a
 * failed cursor/slot swap (or a picked-up bloody stack) we finish the merge
 * ourselves and keep the blood state (blood prevails on the merged stack).
 */
public final class BloodStacking {
    private static final Map<UUID, Snapshot> SNAPSHOTS = new HashMap<UUID, Snapshot>();

    public static void tick(EntityPlayerMP player) {
        if (player == null || player.world == null || player.world.isRemote) return;
        InventoryPlayer inv = player.inventory;
        if (inv == null) return;
        NonNullList<ItemStack> main = inv.mainInventory;
        Container container = player.openContainer != null ? player.openContainer : player.inventoryContainer;
        UUID id = player.getUniqueID();
        Snapshot previous = SNAPSHOTS.get(id);
        if (previous == null || previous.slots.length != main.size()) {
            previous = new Snapshot(main.size());
            previous.container = container;
            previous.containerSlots = new ItemStack[container.inventorySlots.size()];
            SNAPSHOTS.put(id, previous);
            capture(previous, inv, container);
            return;
        }
        if (previous.container != container
                || previous.containerSlots.length != container.inventorySlots.size()) {
            previous.container = container;
            previous.containerSlots = new ItemStack[container.inventorySlots.size()];
            capture(previous, inv, container);
            return;
        }
        ItemStack cursor = inv.getItemStack();
        boolean changed = false;

        // 1. Cursor <-> slot swap caused by clicking one bloody stack onto a
        // clean stack of the same item (inventory, chest or other container).
        // Complete the merge into the slot, leaving the cursor empty/remainder.
        if (!cursor.isEmpty()) {
            for (int i = 0; i < container.inventorySlots.size(); ++i) {
                Slot slot = container.inventorySlots.get(i);
                ItemStack slotStack = slot.getStack();
                if (slotStack == null || slotStack.isEmpty()) continue;
                if (previous.cursor == slotStack && previous.containerSlots[i] == cursor
                        && ItemBlood.sameExceptBlood(slotStack, cursor)) {
                    int limit = Math.min(slotStack.getMaxStackSize(), slot.getItemStackLimit(slotStack));
                    if (mergeInto(slotStack, cursor, limit)) {
                        if (cursor.isEmpty()) inv.setItemStack(ItemStack.EMPTY);
                        try {
                            slot.onSlotChanged();
                        } catch (Throwable ignored) {
                        }
                        changed = true;
                        break;
                    }
                }
            }
        }

        // 2. A newly picked-up / shifted bloody stack landed in a separate
        // slot while a compatible stack already exists in the inventory.
        if (!changed) {
            for (int i = 0; i < main.size(); ++i) {
                ItemStack stack = main.get(i);
                if (stack == null || stack.isEmpty() || previous.slots[i] == stack) continue;
                if (!ItemBlood.hasBloodTag(stack)) continue;
                for (int j = 0; j < main.size(); ++j) {
                    if (i == j) continue;
                    ItemStack other = main.get(j);
                    if (other == null || other.isEmpty() || other == stack) continue;
                    if (previous.slots[j] != other) continue;
                    if (!ItemBlood.sameExceptBlood(other, stack)) continue;
                    if (mergeInto(other, stack, other.getMaxStackSize())) {
                        if (stack.isEmpty()) main.set(i, ItemStack.EMPTY);
                        changed = true;
                        break;
                    }
                }
                if (changed) break;
            }
        }

        if (changed) sync(player, inv);
        capture(previous, inv, container);
    }

    /** Merge src into dest; blood state is unioned so the result is bloody. */
    private static boolean mergeInto(ItemStack dest, ItemStack src, int limit) {
        if (dest == null || src == null || dest.isEmpty() || src.isEmpty()) return false;
        if (dest == src || !ItemBlood.sameExceptBlood(dest, src)) return false;
        if (limit > dest.getMaxStackSize()) limit = dest.getMaxStackSize();
        int room = limit - dest.getCount();
        if (room <= 0) return false;
        int moved = Math.min(room, src.getCount());
        if (moved <= 0) return false;
        ItemBlood.mergeBlood(dest, src);
        dest.grow(moved);
        src.shrink(moved);
        return true;
    }

    private static void sync(EntityPlayerMP player, InventoryPlayer inv) {
        try {
            inv.markDirty();
            player.inventoryContainer.detectAndSendChanges();
            if (player.openContainer != null && player.openContainer != player.inventoryContainer) {
                player.openContainer.detectAndSendChanges();
            }
        } catch (Throwable ignored) {
        }
        try {
            // windowId -1 targets the carried cursor stack on the client.
            ItemStack cursor = inv.getItemStack();
            player.connection.sendPacket(new SPacketSetSlot(-1, -1,
                    cursor == null || cursor.isEmpty() ? ItemStack.EMPTY : cursor.copy()));
        } catch (Throwable ignored) {
        }
    }

    private static void capture(Snapshot snapshot, InventoryPlayer inv, Container container) {
        NonNullList<ItemStack> main = inv.mainInventory;
        ItemStack cursor = inv.getItemStack();
        snapshot.cursor = cursor == null ? ItemStack.EMPTY : cursor;
        int n = Math.min(snapshot.slots.length, main.size());
        for (int i = 0; i < n; ++i) {
            ItemStack stack = main.get(i);
            snapshot.slots[i] = stack == null ? ItemStack.EMPTY : stack;
        }
        if (snapshot.container == container) {
            int m = Math.min(snapshot.containerSlots.length, container.inventorySlots.size());
            for (int i = 0; i < m; ++i) {
                ItemStack stack = container.inventorySlots.get(i).getStack();
                snapshot.containerSlots[i] = stack == null ? ItemStack.EMPTY : stack;
            }
        }
    }

    public static void remove(UUID id) {
        if (id != null) SNAPSHOTS.remove(id);
    }

    public static void clear() {
        SNAPSHOTS.clear();
    }

    private BloodStacking() {
    }

    private static final class Snapshot {
        final ItemStack[] slots;
        ItemStack[] containerSlots = new ItemStack[0];
        Container container;
        ItemStack cursor = ItemStack.EMPTY;

        Snapshot(int size) {
            this.slots = new ItemStack[size];
            for (int i = 0; i < size; ++i) this.slots[i] = ItemStack.EMPTY;
        }
    }
}
