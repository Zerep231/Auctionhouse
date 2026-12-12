package dev.ahs.gui;

import dev.ahs.api.AuctionHouseApi;
import dev.ahs.event.AuctionCommittedEvent;
import java.util.*;
import java.util.concurrent.CompletionStage;
import org.yaml.snakeyaml.Yaml;

public class ContractSmoke {
    static Map<String,Object> read(String name) {
        try (var file = ContractSmoke.class.getResourceAsStream("/" + name)) {
            return new Yaml().load(Objects.requireNonNull(file));
        } catch (Exception ex) { throw new AssertionError(name, ex); }
    }

    public static void main(String[] args) throws Exception {
        for (var file : List.of("config.yml","blacklist.yml","currencies.yml","lang/vi_VN.yml","lang/en_US.yml","plugin.yml"))
            if (read(file).isEmpty()) throw new AssertionError(file);
        var slots = (Map<?,?>) read("gui.yml").get("slots");
        for (var entry : slots.entrySet()) {
            var used = new HashSet<Integer>();
            int size = Set.of("preview","mine-detail").contains(entry.getKey()) ? 27 : 54;
            for (Object value : ((Map<?,?>)entry.getValue()).values()) {
                for (Object slot : value instanceof List<?> list ? list : List.of(value)) {
                    int n = (Integer)slot;
                    if (n < 0 || n >= size || !used.add(n)) throw new AssertionError(entry.getKey() + "/" + n);
                }
            }
        }
        System.out.println("PASS seven YAML files and " + slots.size() + " slot groups");
        var api = AuctionHouseApi.class;
        if (api.getMethod("countPending",UUID.class).getReturnType()!=CompletionStage.class
                || api.getMethod("countActive").getReturnType()!=CompletionStage.class
                || api.getMethod("countActive",UUID.class).getReturnType()!=CompletionStage.class)
            throw new AssertionError("API return type");
        var owner = UUID.randomUUID();
        var buyer = UUID.randomUUID();
        var event = new AuctionCommittedEvent(AuctionCommittedEvent.Action.BUY,19,0,owner,buyer);
        if (event.getListingId()!=19 || !owner.equals(event.getOwnerId()) || !buyer.equals(event.getBuyerId())
                || event.getHandlers()!=AuctionCommittedEvent.getHandlerList()) throw new AssertionError("event payload");
        System.out.println("PASS API counter signatures and BUY event contract");
    }
}
