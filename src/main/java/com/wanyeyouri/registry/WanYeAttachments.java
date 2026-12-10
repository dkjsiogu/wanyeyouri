package com.wanyeyouri.registry;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.ScarChunkState;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public final class WanYeAttachments {
    public static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, WanYeYouRi.MOD_ID);
    public static final Supplier<AttachmentType<ScarChunkState>> SCAR_CHUNK_STATE =
            TYPES.register("scar_chunk_state", () -> AttachmentType.builder(() -> new ScarChunkState(0))
                    .serialize(ScarChunkState.CODEC).build());

    private WanYeAttachments() {}
}
