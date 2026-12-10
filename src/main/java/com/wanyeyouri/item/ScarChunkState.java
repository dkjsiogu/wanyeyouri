package com.wanyeyouri.item;

import com.mojang.serialization.Codec;

public record ScarChunkState(long appliedThroughSeq) {
    public static final Codec<ScarChunkState> CODEC = Codec.LONG
            .xmap(ScarChunkState::new, ScarChunkState::appliedThroughSeq);
}
