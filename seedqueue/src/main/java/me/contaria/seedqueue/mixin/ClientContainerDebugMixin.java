package me.contaria.seedqueue.mixin;

import me.contaria.seedqueue.SeedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 诊断容器同步：
 * - 始终记录异常（同步包不属于当前菜单 / 作用到预览玩家）；
 * - -Dseedqueue.inventoryDebug=true 时记录每次全量/增量同步。
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientContainerDebugMixin {
   @Inject(method = "handleContainerContent", at = @At("TAIL"))
   private void seedqueue$debugContent(ClientboundContainerSetContentPacket packet, CallbackInfo callback) {
      var minecraft = Minecraft.getInstance();
      var player = minecraft.player;

      if (player == null) {
         return;
      }

      var menu = packet.containerId() == 0 ? player.inventoryMenu : player.containerMenu;
      boolean mismatch = packet.containerId() != 0 && packet.containerId() != player.containerMenu.containerId;
      var preview = me.voidxwalker.worldpreview.WorldPreview.properties();
      boolean previewPlayer = preview != null && preview.player != null && preview.player == player;

      if (mismatch || previewPlayer) {
         SeedQueue.LOGGER.warn(
            "[seedqueue] ANOMALY client content id={} state={} menuState={} size={} playerId={} previewPlayer={} mismatch={}",
            packet.containerId(),
            packet.stateId(),
            menu.getStateId(),
            menu.slots.size(),
            player.getId(),
            previewPlayer,
            mismatch
         );
      }

      if (!Boolean.getBoolean("seedqueue.inventoryDebug")) {
         return;
      }

      var inventory = player.getInventory();
      StringBuilder slots = new StringBuilder();

      for (int i = 0; i < inventory.getContainerSize() && slots.length() < 200; i++) {
         ItemStack stack = inventory.getItem(i);

         if (!stack.isEmpty()) {
            slots.append(i).append('=').append(stack.getItem()).append('x').append(stack.getCount()).append(' ');
         }
      }

      SeedQueue.LOGGER.info(
         "[seedqueue] client content id={} state={} menuState={} size={} playerId={} previewPlayer={} mismatch={} inv=({})",
         packet.containerId(),
         packet.stateId(),
         menu.getStateId(),
         menu.slots.size(),
         player.getId(),
         previewPlayer,
         mismatch,
         slots
      );
   }

   @Inject(method = "handleContainerSetSlot", at = @At("TAIL"))
   private void seedqueue$debugSlot(ClientboundContainerSetSlotPacket packet, CallbackInfo callback) {
      var minecraft = Minecraft.getInstance();
      var player = minecraft.player;

      if (player == null) {
         return;
      }

      var menu = packet.getContainerId() == 0 ? player.inventoryMenu : player.containerMenu;
      boolean applies = packet.getContainerId() == 0 || packet.getContainerId() == player.containerMenu.containerId;

      if (!applies) {
         SeedQueue.LOGGER.warn(
            "[seedqueue] ANOMALY client slot not applied id={} slot={} state={} menuId={} menuState={} item={}x{}",
            packet.getContainerId(),
            packet.getSlot(),
            packet.getStateId(),
            menu.containerId,
            menu.getStateId(),
            packet.getItem().getItem(),
            packet.getItem().getCount()
         );
      }

      if (!Boolean.getBoolean("seedqueue.inventoryDebug")) {
         return;
      }

      var preview = me.voidxwalker.worldpreview.WorldPreview.properties();
      boolean previewPlayer = preview != null && preview.player != null && preview.player == player;

      SeedQueue.LOGGER.info(
         "[seedqueue] client slot id={} slot={} state={} menuState={} item={}x{} playerId={} previewPlayer={} applies={}",
         packet.getContainerId(),
         packet.getSlot(),
         packet.getStateId(),
         menu.getStateId(),
         packet.getItem().getItem(),
         packet.getItem().getCount(),
         player.getId(),
         previewPlayer,
         applies
      );
   }
}
