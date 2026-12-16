package io.github.connerkward.currency;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The swap proof: the same calls on the default emerald money, then on a different item and a coin family. */
class CurrencyTest {
    private static final String GOLD = """
            {"name":"gold coin","plural":"gold coins","short":"gc","denominations":[
              {"item":"minecraft:gold_ingot","value":9},{"item":"minecraft:gold_nugget","value":1}]}""";
    private static final String COPPER = """
            {"name":"copper","plural":"copper","short":"cu","denominations":[{"item":"minecraft:copper_ingot","value":1}]}""";

    @AfterEach
    void back() {
        Currency.set(null);
    }

    private static void swap(String json) {
        Currency.set(CurrencyDef.fromJson(JsonParser.parseString(json).getAsJsonObject()));
    }

    private static SimpleContainer holding(ItemStack... s) {
        SimpleContainer c = new SimpleContainer(9);
        for (ItemStack x : s) c.addItem(x);
        return c;
    }

    @Test
    void defaultIsTheEmerald() {
        assertEquals(Items.EMERALD, Currency.unitItem());
        assertEquals("1 emerald", Currency.format(1));
        assertEquals("8 emeralds", Currency.format(8));
        assertEquals("8 em", Currency.formatShort(8));
        assertEquals(1, Currency.valueOf(new ItemStack(Items.EMERALD)));
        assertEquals(0, Currency.valueOf(new ItemStack(Items.GOLD_NUGGET)));
        assertTrue(Currency.isCurrency(new ItemStack(Items.EMERALD, 3)));
        assertEquals(7, Currency.count(holding(new ItemStack(Items.EMERALD, 3), new ItemStack(Items.EMERALD, 4), new ItemStack(Items.DIAMOND, 9))));
        assertEquals(List.of(64, 64, 22), counts(Currency.stacks(150)));
    }

    @Test
    void takeOnDefaultIsAllOrNothingAndSmallestStackFirst() {
        SimpleContainer c = holding(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 5));
        assertFalse(Currency.take(c, 70));
        assertEquals(69, Currency.count(c));
        assertTrue(Currency.take(c, 7));
        assertEquals(62, Currency.count(c));
        assertEquals(0, c.getItem(1).getCount());      // the small stack went first, then 2 off the full one
        assertEquals(62, c.getItem(0).getCount());
        assertTrue(Currency.take(c, 0));
    }

    @Test
    void swapToAnotherItem() {
        swap(COPPER);
        assertEquals(Items.COPPER_INGOT, Currency.unitItem());
        assertEquals("5 copper", Currency.format(5));
        assertFalse(Currency.isCurrency(new ItemStack(Items.EMERALD)));
        assertEquals(0, Currency.count(holding(new ItemStack(Items.EMERALD, 50))));
        SimpleContainer c = holding(new ItemStack(Items.COPPER_INGOT, 10), new ItemStack(Items.EMERALD, 50));
        assertEquals(10, Currency.count(c));
        assertTrue(Currency.take(c, 4));
        assertEquals(6, Currency.count(c));
        assertEquals(50, c.getItem(1).getCount());      // the old money is untouched
        assertEquals(Items.COPPER_INGOT, Currency.unit(3).getItem());
        assertEquals(3, Currency.cost(3).count());
        assertEquals(Items.COPPER_INGOT, Currency.cost(3).item().value());
        assertEquals(Items.COPPER_INGOT, Currency.icon().getItem());
    }

    @Test
    void swapToACoinFamily() {
        swap(GOLD);
        assertEquals(Items.GOLD_NUGGET, Currency.unitItem());
        assertEquals(Items.GOLD_INGOT, Currency.icon().getItem());
        assertEquals("1 gold coin", Currency.format(1));
        assertEquals("20 gold coins", Currency.format(20));
        // 20 = 2 ingots (18) + 2 nuggets, highest coin first
        List<ItemStack> s = Currency.stacks(20);
        assertEquals(2, s.size());
        assertEquals(Items.GOLD_INGOT, s.get(0).getItem());
        assertEquals(2, s.get(0).getCount());
        assertEquals(Items.GOLD_NUGGET, s.get(1).getItem());
        assertEquals(2, s.get(1).getCount());
        // 600 units: 66 ingots = a full stack of 64 + 2, plus 6 nuggets
        assertEquals(List.of(64, 2, 6), counts(Currency.stacks(600)));

        SimpleContainer c = holding(new ItemStack(Items.GOLD_INGOT, 3), new ItemStack(Items.GOLD_NUGGET, 4));
        assertEquals(31, Currency.count(c));
        assertTrue(Currency.take(c, 13));               // 4 nuggets + 1 ingot, exact
        assertEquals(18, Currency.count(c));
        assertFalse(Currency.take(c, 5), "a container makes no change: only ingots are left");
        assertEquals(18, Currency.count(c));
    }

    @Test
    void takingBreaksALargerCoinAndOwesChange() {
        swap(GOLD);
        List<ItemStack> stacks = new ArrayList<>(List.of(new ItemStack(Items.GOLD_INGOT, 2)));
        long[] change = {0};
        assertTrue(Currency.take(stacks, 5, n -> change[0] += n));
        assertEquals(1, stacks.get(0).getCount());      // one ingot broken
        assertEquals(4, change[0]);                     // 9 - 5
        assertEquals(9, Currency.count(stacks));
        // value conserved: held 18, paid 5, change 4, holds 9 + 4 = 13
        assertFalse(Currency.take(stacks, 10, n -> fail("nothing was taken")));
    }

    @Test
    void pricesAboveOneStackClampAndFormatsStayPlural() {
        assertEquals(64, Currency.cost(100).count());
        assertEquals(64, Currency.unit(100).getCount());
        assertEquals("0 emeralds", Currency.format(0));
    }

    @Test
    void definitionsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> swap("{\"name\":\"x\",\"denominations\":[]}"));
        assertThrows(IllegalArgumentException.class, () -> swap(
                "{\"name\":\"x\",\"denominations\":[{\"item\":\"minecraft:gold_ingot\",\"value\":9}]}"));   // no 1-unit coin
        assertThrows(IllegalArgumentException.class, () -> swap(
                "{\"name\":\"x\",\"denominations\":[{\"item\":\"minecraft:gold_ingot\",\"value\":0},{\"item\":\"minecraft:gold_nugget\",\"value\":1}]}"));
        assertThrows(IllegalArgumentException.class, () -> swap(
                "{\"name\":\"x\",\"denominations\":[{\"item\":\"minecraft:gold_nugget\",\"value\":1},{\"item\":\"minecraft:gold_nugget\",\"value\":2}]}"));
    }

    @Test
    void definitionRoundTripsThroughTheSyncJson() {
        swap(GOLD);
        CurrencyDef sent = Currency.def();
        CurrencyDef got = CurrencyDef.fromJson(JsonParser.parseString(sent.toJson().toString()).getAsJsonObject());
        assertEquals(sent.denominations(), got.denominations());
        assertEquals(sent.format(2), got.format(2));
    }

    @Test
    void theShippedDefaultFileIsTheBuiltInDefault() throws Exception {
        try (var in = CurrencyTest.class.getResourceAsStream("/data/tradewind/currency/currency.json")) {
            CurrencyDef file = CurrencyDef.fromJson(JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject());
            assertEquals(CurrencyDef.DEFAULT.denominations(), file.denominations());
            assertEquals(CurrencyDef.DEFAULT.format(5), file.format(5));
            assertEquals(CurrencyDef.DEFAULT.formatShort(5), file.formatShort(5));
        }
    }

    private static List<Integer> counts(List<ItemStack> s) {
        List<Integer> out = new ArrayList<>();
        for (ItemStack x : s) out.add(x.getCount());
        return out;
    }
}
