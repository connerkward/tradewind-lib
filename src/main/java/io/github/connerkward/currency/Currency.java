package io.github.connerkward.currency;

import io.github.connerkward.currency.CurrencyDef.Coin;
import io.github.connerkward.currency.CurrencyDef.Denomination;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.LongConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;

/**
 * THE currency seam. Every place our code pays, charges, prices or checks money calls this class, never an item.
 * Amounts are integer units (the unit item is worth 1). Which items are money, what each is worth and what the money is
 * called is {@code data/tradewind/currency/currency.json} (a datapack overrides it; default: the emerald).
 * Server and client each hold the definition; the server syncs it on join and on /reload.
 * docs/design/2026-12-08-currency-seam.md.
 */
public final class Currency {
    private Currency() {}

    // ---- the definition ----

    public static CurrencyDef def() {
        return CurrencyDef.current();
    }

    /** Called by the loader and the sync packet; also how a test swaps the money. */
    public static void set(CurrencyDef d) {
        CurrencyDef.setCurrent(d);
    }

    /** Highest value first, e.g. emerald_block 9, emerald 1. */
    public static List<Denomination> denominations() {
        return def().denominations();
    }

    public static Item item(Denomination d) {
        return BuiltInRegistries.ITEM.get(d.id());
    }

    // ---- is it money ----

    /** Units one item of this stack is worth (0 = not money). */
    public static long valueOf(ItemStack s) {
        if (s.isEmpty()) return 0;
        return def().valueOf(BuiltInRegistries.ITEM.getKey(s.getItem()));
    }

    public static boolean isCurrency(ItemStack s) {
        return valueOf(s) > 0;
    }

    // ---- prices and merchant offers ----

    /** The item worth 1 unit. */
    public static Item unitItem() {
        return item(def().unit());
    }

    /** {@code n} units as one stack of the unit item; for trade prices and results (n up to the stack size). */
    public static ItemStack unit(long n) {
        Item i = unitItem();
        return new ItemStack(i, (int) Math.max(0, Math.min(n, i.getDefaultMaxStackSize())));
    }

    /** A villager-offer price of {@code n} units (n up to one stack of the unit item). */
    public static ItemCost cost(long n) {
        Item i = unitItem();
        return new ItemCost(i, (int) Math.max(1, Math.min(n, i.getDefaultMaxStackSize())));
    }

    /** One coin for UI (journal, GUI): the highest denomination. */
    public static ItemStack icon() {
        return new ItemStack(item(def().denominations().get(0)));
    }

    // ---- amounts ----

    /** What {@code units} is made of, as stacks of at most a stack each (highest denomination first). */
    public static List<ItemStack> stacks(long units) {
        List<ItemStack> out = new ArrayList<>();
        for (Coin c : def().coinsFor(units)) {
            Item item = item(c.denomination());
            long left = c.count();
            int max = item.getDefaultMaxStackSize();
            while (left > 0) {
                int k = (int) Math.min(max, left);
                out.add(new ItemStack(item, k));
                left -= k;
            }
        }
        return out;
    }

    /** "1 emerald", "8 emeralds" (whatever the money is called). */
    public static String format(long units) {
        return def().format(units);
    }

    /** "8 em": the short form for one-line listings. */
    public static String formatShort(long units) {
        return def().formatShort(units);
    }

    // ---- a player's money (main inventory + offhand) ----

    public static long count(Player p) {
        return count(playerStacks(p.getInventory()));
    }

    public static long count(Container c) {
        return count(containerStacks(c));
    }

    /** All or nothing. Takes smallest coins first; breaking a larger coin pays the change back. */
    public static boolean take(Player p, long units) {
        Inventory inv = p.getInventory();
        long[] change = {0};
        if (!take(playerStacks(inv), units, n -> change[0] += n)) return false;
        inv.setChanged();
        if (change[0] > 0) pay(p, change[0]);
        p.containerMenu.broadcastChanges();
        return true;
    }

    /** All or nothing, exact: a container makes no change, so false when only a larger coin could cover it. */
    public static boolean take(Container c, long units) {
        if (units <= 0) return units == 0;
        if (!canTakeExact(c, units)) return false;
        take(containerStacks(c), units, n -> { throw new IllegalStateException("change owed after an exact check"); });
        c.setChanged();
        return true;
    }

    /** True when {@code units} can be taken from {@code c} without making change. */
    public static boolean canTakeExact(Container c, long units) {
        List<ItemStack> copy = new ArrayList<>();
        for (ItemStack s : containerStacks(c)) copy.add(s.copy());
        long[] change = {0};
        return take(copy, units, n -> change[0] += n) && change[0] == 0;
    }

    /** Gives {@code units} into the inventory (dropped at the feet when full). */
    public static void pay(Player p, long units) {
        for (ItemStack s : stacks(units)) p.getInventory().placeItemBackInInventory(s);
        p.containerMenu.broadcastChanges();
    }

    // ---- the core, over plain stack lists (what the tests drive) ----

    public static long count(List<ItemStack> stacks) {
        long n = 0;
        for (ItemStack s : stacks) n += valueOf(s) * s.getCount();
        return n;
    }

    /**
     * All or nothing: shrinks {@code stacks} by {@code units}. Smallest denominations first and smallest stacks first, so
     * full stacks stay whole. If it takes a larger coin to cover the last bit, {@code onChange} gets the change owed (units).
     */
    public static boolean take(List<ItemStack> stacks, long units, LongConsumer onChange) {
        if (units <= 0) return units == 0;
        if (count(stacks) < units) return false;
        long need = units;
        List<Denomination> asc = new ArrayList<>(def().denominations());
        java.util.Collections.reverse(asc);
        for (Denomination d : asc) {
            if (need < d.value()) continue;
            for (ItemStack s : currencyStacks(stacks, d)) {
                long k = Math.min(s.getCount(), need / d.value());
                if (k <= 0) break;
                s.shrink((int) k);
                need -= k * d.value();
            }
        }
        if (need > 0) { // break the smallest coin still held; the rest of it is change
            for (Denomination d : asc) {
                for (ItemStack s : currencyStacks(stacks, d)) {
                    if (s.isEmpty()) continue;
                    s.shrink(1);
                    onChange.accept(d.value() - need);
                    return true;
                }
            }
            throw new IllegalStateException("count said enough but no coin was left to break");
        }
        return true;
    }

    private static List<ItemStack> currencyStacks(List<ItemStack> stacks, Denomination d) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : stacks) if (!s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).equals(d.id())) out.add(s);
        out.sort(Comparator.comparingInt(ItemStack::getCount));
        return out;
    }

    private static List<ItemStack> playerStacks(Inventory inv) {
        List<ItemStack> all = new ArrayList<>(inv.items);
        all.addAll(inv.offhand);
        return all;
    }

    private static List<ItemStack> containerStacks(Container c) {
        List<ItemStack> all = new ArrayList<>();
        for (int i = 0; i < c.getContainerSize(); i++) all.add(c.getItem(i));
        return all;
    }

    /** Test/diagnostic: is the unit item a real item (guards a swap to an unregistered id). */
    public static boolean resolves(CurrencyDef d) {
        for (Denomination x : d.denominations()) if (BuiltInRegistries.ITEM.get(x.id()) == Items.AIR) return false;
        return true;
    }
}
