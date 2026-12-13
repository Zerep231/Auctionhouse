import org.mockbukkit.mockbukkit.MockBukkit;
import org.bukkit.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.block.ShulkerBox;
import dev.ahs.util.ShulkerContents;
public class MockCheck {
    public static void main(String[] args) throws Exception {
        var server=MockBukkit.mock();
        try {
            var player=server.addPlayer();
            var plugin=MockBukkit.load(dev.ahs.AuctionHousePlugin.class);
            System.out.println("enabled "+plugin.isEnabled());
            player.setOp(true);
            player.openInventory(Bukkit.createInventory(null,27));
            var box=new ItemStack(Material.BLUE_SHULKER_BOX);
            var meta=(BlockStateMeta) box.getItemMeta();
            var state=(ShulkerBox) meta.getBlockState();
            state.getInventory().setItem(20, new ItemStack(Material.DIAMOND, 9));
            meta.setBlockState(state);
            box.setItemMeta(meta);
            var snapshot=(ShulkerBox)((BlockStateMeta)box.getItemMeta()).getBlockState();
            if (ShulkerContents.snapshot(box)[20].getAmount()!=9) throw new AssertionError("BlockState fallback");
            System.out.println("PASS BlockState");
            System.out.println("snapshot: "+snapshot.getSnapshotInventory().getItem(20));
            System.out.println("data: "+box.getData(io.papermc.paper.datacomponent.DataComponentTypes.CONTAINER));
            var slots=new java.util.ArrayList<>(java.util.Collections.nCopies(27,new ItemStack(Material.AIR)));
            slots.set(20,new ItemStack(Material.DIAMOND,9));
            box.setData(io.papermc.paper.datacomponent.DataComponentTypes.CONTAINER, io.papermc.paper.datacomponent.item.ItemContainerContents.containerContents(slots));
            var copy=ShulkerContents.snapshot(box);
            if (copy[20].getAmount()!=9) throw new AssertionError("component");
            copy[20].setAmount(1);
            if (ShulkerContents.snapshot(box)[20].getAmount()!=9) throw new AssertionError("mutated");
            System.out.println("PASS component clone");
            plugin.guiManager().openPreview(player,new dev.ahs.model.Listing(8,java.util.UUID.randomUUID(),"test",box,
                    "diamond",4,0,System.currentTimeMillis()+600000,dev.ahs.model.ListingStatus.ACTIVE,null));
            var click = new org.bukkit.event.inventory.InventoryClickEvent(player.getOpenInventory(),
                    org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER,13,org.bukkit.event.inventory.ClickType.RIGHT,
                    org.bukkit.event.inventory.InventoryAction.PICKUP_HALF);
            server.getPluginManager().callEvent(click);
            server.getScheduler().performTicks(2);
            var menu=player.getOpenInventory().getTopInventory();
            if (!click.isCancelled() || menu.getSize()!=36 || menu.getItem(20).getAmount()!=9)
                throw new AssertionError("wrong preview");
            System.out.println("PASS preview");
            if (ShulkerContents.allowed(box, m -> m==Material.DIAMOND))
                throw new AssertionError("hidden blacklisted material");
            for (var kind : java.util.List.of(ClickType.LEFT,ClickType.RIGHT,ClickType.SHIFT_LEFT,ClickType.NUMBER_KEY,
                    ClickType.DOUBLE_CLICK,ClickType.SWAP_OFFHAND,ClickType.DROP,ClickType.MIDDLE)) {
                var attempt = new InventoryClickEvent(player.getOpenInventory(),InventoryType.SlotType.CONTAINER,
                        20,kind,InventoryAction.PICKUP_ALL,kind==ClickType.NUMBER_KEY ? 1 : -1);
                server.getPluginManager().callEvent(attempt);
                server.getScheduler().performTicks(2);
                if (!attempt.isCancelled() || menu.getItem(20).getAmount()!=9 || player.getInventory().contains(Material.DIAMOND))
                    throw new AssertionError("preview click "+kind);
            }
            var drag = new InventoryDragEvent(player.getOpenInventory(),new ItemStack(Material.STONE),
                    new ItemStack(Material.STONE,2),false,java.util.Map.of(2,new ItemStack(Material.STONE)));
            server.getPluginManager().callEvent(drag);
            if (!drag.isCancelled()) throw new AssertionError("drag");
            System.out.println("PASS 8 click types, drag, blacklist");
            var back = new InventoryClickEvent(player.getOpenInventory(),InventoryType.SlotType.CONTAINER,
                    27,ClickType.LEFT,InventoryAction.PICKUP_ALL);
            server.getPluginManager().callEvent(back);
            server.getScheduler().performTicks(2);
            if (!back.isCancelled() || player.getOpenInventory().getTopInventory().getSize()!=27
                    || ShulkerContents.snapshot(box)[20].getAmount()!=9) throw new AssertionError("back");
            System.out.println("PASS back and source stack intact");
            player.closeInventory();
            var empty = new ItemStack(Material.SHULKER_BOX);
            if (java.util.Arrays.stream(ShulkerContents.snapshot(empty)).anyMatch(i -> i!=null && !i.getType().isAir()))
                throw new AssertionError("empty box");
            player.getInventory().setItemInMainHand(box.clone());
            plugin.guiManager().sellHand(player);
            plugin.guiManager().openSellPlace(player);
            var previewSell = new InventoryClickEvent(player.getOpenInventory(),InventoryType.SlotType.CONTAINER,
                    13,ClickType.RIGHT,InventoryAction.PICKUP_HALF);
            server.getPluginManager().callEvent(previewSell);
            server.getScheduler().performTicks(2);
            if (player.getOpenInventory().getTopInventory().getSize()!=36) throw new AssertionError("sell preview");
            player.closeInventory();
            long returned=java.util.Arrays.stream(player.getInventory().getStorageContents())
                    .filter(ShulkerContents::isBox).mapToLong(ItemStack::getAmount).sum();
            if (returned!=1) throw new AssertionError("escrow returned "+returned);
            System.out.println("PASS empty box and exactly one sell escrow return");
        } catch (Throwable e) {
            e.printStackTrace();
            System.exit(1);
        } finally { MockBukkit.unmock(); }
        System.exit(0);
    }
}
