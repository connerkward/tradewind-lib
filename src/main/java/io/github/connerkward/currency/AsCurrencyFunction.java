package io.github.connerkward.currency;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/**
 * Loot function {@code tradewind:as_currency}. Put it after set_count on an entry that drops money (written as
 * minecraft:emerald): the entry's count is a number of units, and the stack becomes that many unit items of the
 * current currency. Loot tables then follow a currency swap with no edit.
 */
public class AsCurrencyFunction extends LootItemConditionalFunction {
    public static final MapCodec<AsCurrencyFunction> CODEC =
            RecordCodecBuilder.mapCodec(i -> commonFields(i).apply(i, AsCurrencyFunction::new));

    protected AsCurrencyFunction(List<LootItemCondition> conditions) {
        super(conditions);
    }

    @Override
    public LootItemFunctionType<AsCurrencyFunction> getType() {
        return TradewindCurrency.AS_CURRENCY.get();
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext ctx) {
        return Currency.unit(stack.getCount());
    }
}
