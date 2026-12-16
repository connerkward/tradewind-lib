package io.github.connerkward.currency;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.connerkward.currency.CurrencyDef.Denomination;
import java.io.Reader;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Loads data/tradewind/currency/currency.json on every datapack reload and syncs it to clients. */
@Mod(TradewindCurrency.MODID)
public final class TradewindCurrency {
    public static final String MODID = "tradewind_currency";
    public static final String NAMESPACE = "tradewind";
    public static final Logger LOG = LoggerFactory.getLogger(MODID);

    /** The one data file. A datapack's copy replaces ours (top pack wins). */
    public static final ResourceLocation DEF_FILE = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "currency/currency.json");
    /** Everything that is money, for recipes, JEI and other datapacks; the denominations should all be in it. */
    public static final TagKey<Item> TAG = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(NAMESPACE, "currency"));

    private static final DeferredRegister<LootItemFunctionType<?>> LOOT_FUNCTIONS =
            DeferredRegister.create(Registries.LOOT_FUNCTION_TYPE, NAMESPACE);
    /** {@code tradewind:as_currency}: a loot entry's stack (a count of units in any item, normally the emerald) becomes that many unit items. */
    public static final Supplier<LootItemFunctionType<AsCurrencyFunction>> AS_CURRENCY =
            LOOT_FUNCTIONS.register("as_currency", () -> new LootItemFunctionType<>(AsCurrencyFunction.CODEC));

    public TradewindCurrency(IEventBus modBus) {
        LOOT_FUNCTIONS.register(modBus);
        modBus.addListener(TradewindCurrency::registerPayloads);
        NeoForge.EVENT_BUS.register(new Events());
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent e) {
        e.registrar("1").playToClient(SyncPayload.TYPE, SyncPayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            try {
                Currency.set(CurrencyDef.fromJson(JsonParser.parseString(p.json()).getAsJsonObject()));
            } catch (RuntimeException ex) {
                LOG.error("bad currency from the server: {}", ex.toString());
            }
        }));
    }

    /** The definition as the server sends it. */
    public record SyncPayload(String json) implements CustomPacketPayload {
        public static final Type<SyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "currency_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncPayload> CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8, SyncPayload::json, SyncPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Reads the file (the top datapack's copy); a bad file keeps the previous money and logs why. */
    static Optional<CurrencyDef> read(ResourceManager rm) {
        var res = rm.getResource(DEF_FILE);
        if (res.isEmpty()) return Optional.empty();
        try (Reader r = res.get().openAsReader()) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            CurrencyDef d = CurrencyDef.fromJson(o);
            for (Denomination x : d.denominations())
                if (!BuiltInRegistries.ITEM.containsKey(x.id())) throw new IllegalArgumentException("unknown item " + x.id());
            return Optional.of(d);
        } catch (Exception ex) {
            LOG.error("{} is invalid, keeping the current currency: {}", DEF_FILE, ex.toString());
            return Optional.empty();
        }
    }

    public static final class Events {
        @SubscribeEvent
        public void onReload(AddReloadListenerEvent e) {
            e.addListener(new SimplePreparableReloadListener<Optional<CurrencyDef>>() {
                @Override protected Optional<CurrencyDef> prepare(ResourceManager rm, ProfilerFiller p) { return read(rm); }

                @Override protected void apply(Optional<CurrencyDef> d, ResourceManager rm, ProfilerFiller p) {
                    d.ifPresent(def -> {
                        Currency.set(def);
                        LOG.info("currency: {} ({} denominations, unit item {})", def.singular(), def.denominations().size(), def.unit().id());
                    });
                }
            });
        }

        @SubscribeEvent
        public void onSync(OnDatapackSyncEvent e) {
            String json = Currency.def().toJson().toString();
            e.getRelevantPlayers().forEach(p -> PacketDistributor.sendToPlayer(p, new SyncPayload(json)));
        }

        @SubscribeEvent
        public void onStarted(ServerStartedEvent e) {
            for (Denomination d : Currency.denominations()) {
                Item item = Currency.item(d);
                if (!item.builtInRegistryHolder().is(TAG))
                    LOG.warn("{} is a denomination but not in #{}: add it to data/tradewind/tags/item/currency.json", d.id(), TAG.location());
            }
        }
    }
}
