package me.contaria.seedqueue.mixin;

import me.contaria.seedqueue.SeedQueue;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 诊断容器点击：
 * - 始终记录“点击后槽位与光标都没变化”的异常（无需 -Dseedqueue.inventoryDebug）；
 * - -Dseedqueue.inventoryDebug=true 时额外记录每次点击的完整细节与服务端结果。
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ContainerClickDebugMixin {
   private static final ThreadLocal<ItemStack> SEEDQUEUE$CLICKED_BEFORE = ThreadLocal.withInitial(() -> ItemStack.EMPTY);
   private static final ThreadLocal<ItemStack> SEEDQUEUE$CARRIED_BEFORE = ThreadLocal.withInitial(() -> ItemStack.EMPTY);
   private static final ThreadLocal<Integer> SEEDQUEUE$SLOT = ThreadLocal.withInitial(() -> -999);

   @Inject(method = "handleContainerClick", at = @At("HEAD"))
   private void seedqueue$debugContainerClick(ServerboundContainerClickPacket packet, CallbackInfo callback) {
      try {
         ServerGamePacketListenerImpl self = (ServerGamePacketListenerImpl) (Object) this;
         var menu = self.player.containerMenu;
         int slot = packet.slotNum();

         if (menu.containerId != packet.containerId() || slot < 0 || slot >= menu.slots.size()) {
            SEEDQUEUE$SLOT.set(-999);
            return;
         }

         ItemStack clicked = menu.getSlot(slot).getItem();
         SEEDQUEUE$SLOT.set(slot);
         SEEDQUEUE$CLICKED_BEFORE.set(clicked.copy());
         SEEDQUEUE$CARRIED_BEFORE.set(menu.getCarried().copy());

         if (!Boolean.getBoolean("seedqueue.inventoryDebug")) {
            return;
         }

         SeedQueue.LOGGER.info(
            "[seedqueue] click menu={} stateId={}/{} slot={} button={} input={} carried={}x{} item={} x{} patch={}",
            menu.containerId,
            packet.stateId(),
            menu.getStateId(),
            slot,
            packet.buttonNum(),
            packet.containerInput(),
            menu.getCarried().getItem(),
            menu.getCarried().getCount(),
            clicked.getItem(),
            clicked.getCount(),
            clicked.getComponentsPatch()
         );
      } catch (Throwable error) {
         SeedQueue.LOGGER.debug("[seedqueue] container click debug failed", error);
      }
   }

   @Inject(method = "handleContainerClick", at = @At("TAIL"))
   private void seedqueue$afterContainerClick(ServerboundContainerClickPacket packet, CallbackInfo callback) {
      try {
         ServerGamePacketListenerImpl self = (ServerGamePacketListenerImpl) (Object) this;
         var menu = self.player.containerMenu;
         int slot = SEEDQUEUE$SLOT.get();

         if (slot < 0 || menu.containerId != packet.containerId() || slot >= menu.slots.size()) {
            return;
         }

         ItemStack clicked = menu.getSlot(slot).getItem();
         ItemStack carried = menu.getCarried();
         ItemStack clickedBefore = SEEDQUEUE$CLICKED_BEFORE.get();
         ItemStack carriedBefore = SEEDQUEUE$CARRIED_BEFORE.get();

         boolean ineffective = ItemStack.matches(clickedBefore, clicked) && ItemStack.matches(carriedBefore, carried)
            && (!clickedBefore.isEmpty() || !carriedBefore.isEmpty());

         if (ineffective) {
            SeedQueue.LOGGER.warn(
               "[seedqueue] ANOMALY ineffective click container={} slot={} state={} input={} clickedBefore={}x{} carriedBefore={}x{} clickedAfter={}x{} carriedAfter={}x{}",
               menu.containerId,
               slot,
               menu.getStateId(),
               packet.containerInput(),
               clickedBefore.getItem(),
               clickedBefore.getCount(),
               carriedBefore.getItem(),
               carriedBefore.getCount(),
               clicked.getItem(),
               clicked.getCount(),
               carried.getItem(),
               carried.getCount()
            );
         } else if (Boolean.getBoolean("seedqueue.inventoryDebug")) {
            SeedQueue.LOGGER.info(
               "[seedqueue] after slot={} state={} carried={}x{} clicked={}x{}",
               slot,
               menu.getStateId(),
               carried.getItem(),
               carried.getCount(),
               clicked.getItem(),
               clicked.getCount()
            );

            var inventory = self.player.getInventory();
            int shown = 0;

            for (int i = 0; i < inventory.getContainerSize() && shown < 6; i++) {
               ItemStack other = inventory.getItem(i);

               if (!other.isEmpty() && other.getItem() == clicked.getItem()) {
                  SeedQueue.LOGGER.info("[seedqueue] after invSlot={} x{}", i, other.getCount());
                  shown++;
               }
            }
         }
      } catch (Throwable error) {
         SeedQueue.LOGGER.debug("[seedqueue] container after-click debug failed", error);
      }
   }
}
