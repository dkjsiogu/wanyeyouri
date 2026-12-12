package com.wanyeyouri.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 修复原版 Minecraft 1.21.1 {@link ChunkMap#scheduleUnload(long, ChunkHolder)} 关服卸载活锁（MC-273558）。
 *
 * <p>当处于 {@code pendingUnloads} 的 {@link ChunkHolder} 因短时区块票据（如三界同观持剑预加载/跨界跃迁）
 * 被 {@code updateChunkScheduling} 重新拉回 {@code updatingChunkMap} 并开始生成（{@code generationRefCount > 0}）时，
 * 原先挂在 {@code unloadQueue} 中的旧卸载回调若再执行，会因 {@code !isReadyForSaving()} 在不检查
 * {@code pendingUnloads} 归属的情况下反复自递归重投 {@code unloadQueue}，并在关服 {@code Saving worlds}
 * （{@code hasMoreTime = () -> true}）阶段导致服务端线程 100% CPU 死循环。</p>
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapUnloadMixin {
    @Shadow
    @Final
    private Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads;

    @Inject(method = "scheduleUnload", at = @At("HEAD"), cancellable = true)
    private void wanyeyouri$abortStaleUnload(long chunkPos, ChunkHolder chunkHolder, CallbackInfo ci) {
        if (this.pendingUnloads.get(chunkPos) != chunkHolder) {
            ci.cancel();
        }
    }
}
